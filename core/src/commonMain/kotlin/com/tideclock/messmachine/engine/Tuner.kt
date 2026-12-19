package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * MM-P114 (Dec 18, Tyler: "It needs to sit on a note and stay on it... it's completely unusable"): the tuner's reading,
 * held instead of live. It takes the middle value of the last third of a second of pitch readings, so one wild reading
 * changes nothing; a new note only shows after it has held for a moment; the needle glides; and after you stop, the
 * last note stays up so a plucked string keeps its note through the decay. A440, fixed for now.
 *
 * Feed it readings with [offer] (any source: the [Tuner] below, or the mouth mic's pitch where raw samples are not
 * passed on). Reads and writes plain numbers only, so the mic thread can feed it while the screen reads it.
 */
class TunerHold {
    /** The note shown (a MIDI number), -1 before anything was heard. */
    @Volatile @JvmField var note = -1
    /** How far off the note, in cents, glided (-50..50). */
    @Volatile @JvmField var cents = 0f
    /** A note is sounding right now (false while the last one is only being held up). */
    @Volatile @JvmField var sounding = false
    /** Seconds since the last clear reading, for dimming the held note. */
    @Volatile @JvmField var quietSec = 0f

    private val buf = DoubleArray(64)
    private val sorted = DoubleArray(64)
    private val age = FloatArray(64)
    private var n = 0
    private var head = 0
    private var cand = -1
    private var candSec = 0f

    /** One reading: [hz] (0 for no clear pitch) that covers [dtSec] seconds. */
    fun offer(hz: Float, dtSec: Float) {
        // age every kept reading and drop the ones older than a third of a second
        for (i in 0 until n) age[(head - 1 - i + 128) % 64] += dtSec
        while (n > 0 && age[(head - n + 64) % 64] > WINDOW) n--
        if (hz < 25f || hz > 2500f) {
            quietSec += dtSec
            if (quietSec > .12f) sounding = false
            return
        }
        var m = 69 + 12 * ln(hz / 440.0) / ln(2.0)
        // an octave slip (common on a decaying string) is folded back onto the note already shown
        if (note >= 0) {
            val d = m - note
            if (abs(d - 12) < .45) m -= 12 else if (abs(d + 12) < .45) m += 12
        }
        buf[head] = m; age[head] = 0f
        head = (head + 1) % 64
        if (n < 64) n++
        quietSec = 0f
        // the middle value of what is left
        for (i in 0 until n) sorted[i] = buf[(head - 1 - i + 128) % 64]
        sortN(sorted, n)
        val mid = sorted[n / 2]
        // fewer than three readings: too soon to say anything
        if (n < 3) return
        sounding = true
        val near = mid.roundToInt()
        if (note < 0) { note = near; cents = ((mid - near) * 100).toFloat(); cand = -1; return }
        if (near == note) {
            cand = -1; candSec = 0f
            val target = ((mid - note) * 100).toFloat().coerceIn(-50f, 50f)
            // the slow needle: about a quarter of the way there each reading
            cents += (target - cents) * minOf(1f, dtSec * 12f)
        } else {
            if (near != cand) { cand = near; candSec = 0f }
            candSec += dtSec
            // a new note has to hold for a moment before it shows
            if (candSec >= HOLD) { note = near; cents = ((mid - near) * 100).toFloat().coerceIn(-50f, 50f); cand = -1; candSec = 0f }
        }
    }

    fun reset() { note = -1; cents = 0f; sounding = false; quietSec = 0f; n = 0; head = 0; cand = -1; candSec = 0f }

    private fun sortN(a: DoubleArray, len: Int) {
        for (i in 1 until len) { val v = a[i]; var j = i - 1; while (j >= 0 && a[j] > v) { a[j + 1] = a[j]; j-- }; a[j + 1] = v }
    }

    companion object {
        const val WINDOW = .33f
        const val HOLD = .16f
        /** The note's name with its octave, like "E2". */
        fun name(note: Int): String = if (note < 0) "" else Theory.NN[((note % 12) + 12) % 12] + (note / 12 - 1)
        /** Green: within 5 cents. */
        fun inTune(c: Float): Boolean = abs(c) <= 5f
    }
}

/**
 * MM-P114: the tuner's own pitch reader, with a window long enough for a bass's low E (41 Hz): about 128 ms, read every
 * 20 ms. It uses the normalised square difference (McLeod's method), which picks the true note over its octave better
 * than a plain autocorrelation. All memory is made when it is built, so it can run on the mic thread.
 */
class Tuner(@JvmField val rate: Int) {
    @JvmField val hold = TunerHold()
    /** The last raw reading in Hz (0 when there was no clear pitch). */
    @Volatile @JvmField var hz = 0f
    /** Samples fed so far (the screen checks this to know raw samples are arriving). */
    @Volatile @JvmField var fed = 0L

    private val n: Int
    private val hop: Int
    private val ring: FloatArray
    private var at = 0; private var filled = 0; private var since = 0
    private val re: DoubleArray; private val im: DoubleArray; private val win: DoubleArray; private val nsdf: DoubleArray

    init {
        var nn = 512
        while (nn < rate * .12) nn *= 2
        n = nn
        hop = maxOf(64, (rate * .02).toInt())
        ring = FloatArray(n)
        re = DoubleArray(n * 2); im = DoubleArray(n * 2); win = DoubleArray(n); nsdf = DoubleArray(n / 2)
    }

    fun feed(x: FloatArray, off: Int, len: Int) {
        for (i in 0 until len) {
            ring[at] = x[off + i]
            at++; if (at == n) at = 0
            if (filled < n) filled++
            if (++since >= hop && filled >= n) { since = 0; hz = measure(); hold.offer(hz, hop.toFloat() / rate) }
        }
        fed += len
    }

    private fun measure(): Float {
        var sq = 0.0
        for (i in 0 until n) { val v = ring[(at + i) % n].toDouble(); win[i] = v; sq += v * v }
        // quieter than about -50 dB: nothing to read
        if (sqrt(sq / n) < .003) return 0f
        for (i in 0 until n * 2) { re[i] = if (i < n) win[i] else 0.0; im[i] = 0.0 }
        Bake.fft(re, im, false)
        for (i in 0 until n * 2) { re[i] = re[i] * re[i] + im[i] * im[i]; im[i] = 0.0 }
        Bake.fft(re, im, true)
        // m(t) = sum of x[j]^2 + x[j+t]^2 over the overlap, built down from t = 0
        var m = 2 * sq
        val lo = maxOf(2, rate / 1500); val hi = minOf(n / 2 - 2, rate / 30)
        for (t in 0 until hi + 2) {
            nsdf[t] = if (m > 1e-12) 2 * re[t] / m else 0.0
            m -= win[t] * win[t] + win[n - 1 - t] * win[n - 1 - t]
        }
        // the first peak (after the curve dips below zero) that is nearly as high as the highest
        var best = 0.0
        var t = lo
        while (t < hi && nsdf[t] > 0) t++
        val start = t
        for (k in start until hi) best = maxOf(best, nsdf[k])
        if (best < .6) return 0f
        var lag = -1
        for (k in start + 1 until hi) if (nsdf[k] >= best * .88 && nsdf[k] >= nsdf[k - 1] && nsdf[k] >= nsdf[k + 1]) { lag = k; break }
        if (lag < 0) return 0f
        val a = nsdf[lag - 1]; val b = nsdf[lag]; val c = nsdf[lag + 1]; val den = a - 2 * b + c
        val shift = if (den != 0.0) (.5 * (a - c) / den).coerceIn(-.5, .5) else 0.0
        return (rate / (lag + shift)).toFloat()
    }

    fun reset() { ring.fill(0f); at = 0; filled = 0; since = 0; hz = 0f; fed = 0L; hold.reset() }
}
