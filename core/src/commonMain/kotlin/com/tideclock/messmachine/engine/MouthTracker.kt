package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Mouth control (Tyler: "make wubby noises and convert it to automation"): reads the mic and turns your mouth into
 * two moving numbers, like a finger on an XY pad.
 *
 * <ul>
 *   <li><b>vowel</b>, 0 to 1: how bright the sound is. "Ooo" is dark (near 0), "aah" sits in the middle, "eee" is
 *   bright (near 1). Measured as the spectral centroid between 150 Hz and 4 kHz (pre-emphasized, as speech
 *   analysis does), on a log scale from 600 Hz to 1.8 kHz. A "wow wow" sweeps it up and down, which is the wub.</li>
 *   <li><b>level</b>, 0 to 1: how loud, from about -50 dB to -10 dB.</li>
 *   <li><b>on</b>: you're making a sound (over the gate, with a little hysteresis so it doesn't flicker).</li>
 * </ul>
 *
 * Feed it mono samples at any rate as they arrive; it analyses 32 ms windows every 8 ms. No memory is made after
 * it is built, so it can run on the mic thread without hiccups.
 */
class MouthTracker(@JvmField val rate: Int) {
    private val n: Int
    private val hop: Int
    private val ring: FloatArray
    private var at = 0; private var sinceHop = 0; private var filled = 0
    private val win: DoubleArray; private val re: DoubleArray; private val im: DoubleArray

    /** Smoothed outputs, read them any time. */
    @Volatile @JvmField var vowel = 0f
    @Volatile @JvmField var level = 0f
    @Volatile @JvmField var on = false
    /** The raw numbers of the last window, for the meter and for tests. */
    @Volatile @JvmField var centroidHz = 0f
    @Volatile @JvmField var db = -120f
    /** The gate in dB: under it you're quiet. */
    @JvmField var gateDb = -46f
    private var quietHops = 0
    /** MM-P100 (Dec 16): the Pedal Station's tuner asks for the pitch too (one more FFT a window, so only when asked). */
    @JvmField var wantPitch = false
    /** The pitch of the last window in Hz, 0 when quiet or when no clear pitch was found. */
    @Volatile @JvmField var hz = 0f
    private val ar: DoubleArray; private val ai: DoubleArray
    /** The window's own autocorrelation, so a long lag (a low string) is not marked down for the window's taper. */
    private val wac: DoubleArray

    init {
        var nn = 256
        while (nn < rate * .032) nn *= 2
        n = nn
        hop = maxOf(32, jround(rate * .008).toInt())
        ring = FloatArray(n)
        win = DoubleArray(n)
        for (i in 0 until n) win[i] = .5 - .5 * cos(2 * PI * i / (n - 1))
        re = DoubleArray(n)
        im = DoubleArray(n)
        ar = DoubleArray(n)
        ai = DoubleArray(n)
        wac = DoubleArray(n / 2)
        var w0 = 0.0
        for (i in 0 until n) w0 += win[i] * win[i]
        for (l in 0 until n / 2) { var a = 0.0; for (i in 0 until n - l) a += win[i] * win[i + l]; wac[l] = a / w0 }
    }

    /** Add samples; true when at least one new window was measured. */
    fun feed(x: FloatArray, off: Int, len: Int): Boolean {
        var any = false
        for (i in 0 until len) {
            ring[at] = x[off + i]
            at = (at + 1) % n
            if (filled < n) filled++
            if (++sinceHop >= hop && filled >= n) { sinceHop = 0; measure(); any = true }
        }
        return any
    }

    private fun measure() {
        var sq = 0.0
        for (i in 0 until n) {
            val v = ring[(at + i) % n].toDouble()
            sq += v * v
            re[i] = v * win[i]
            im[i] = 0.0
        }
        val rms = sqrt(sq / n)
        val d = (20 * log10(maxOf(1e-6, rms))).toFloat()
        db = d
        Bake.fft(re, im, false)
        val lo = 150.0; val hi = 4000.0; var num = 0.0; var den = 0.0
        val a = ceil(lo * n / rate).toInt(); val z = minOf(n / 2 - 1, floor(hi * n / rate).toInt())
        for (k in a..z) {
            // pre-emphasis (+6 dB an octave, as speech analysis does) so the upper formant that makes "eee"
            // bright counts as much as the strong low one
            val f = k * rate.toDouble() / n
            val m = sqrt(re[k] * re[k] + im[k] * im[k]) * f
            num += m * f
            den += m
        }
        val c = if (den > 0) num / den else 0.0
        centroidHz = c.toFloat()
        if (wantPitch) hz = pitch()
        // the gate: on above it, off after 80 ms under it (3 dB lower), so a word's gaps don't flicker it
        if (d > gateDb) { on = true; quietHops = 0 }
        else if (d < gateDb - 3 && ++quietHops * hop > rate * .08) on = false
        val lvl = maxOf(0.0, minOf(1.0, (d + 50) / 40.0)).toFloat()
        level += (lvl - level) * (if (lvl > level) .6f else .2f)
        if (on && c > 0) {
            val v = maxOf(0.0, minOf(1.0, ln(c / 600.0) / ln(1800.0 / 600.0))).toFloat()
            vowel += (v - vowel) * .45f
        }
    }

    /**
     * The pitch, from the autocorrelation (the inverse FFT of the power spectrum just measured): the first lag between
     * 1 kHz and 60 Hz whose match is nearly as strong as the best one, so a note is not read an octave low.
     */
    private fun pitch(): Float {
        if (db < gateDb) return 0f
        for (k in 0 until n) { ar[k] = re[k] * re[k] + im[k] * im[k]; ai[k] = 0.0 }
        Bake.fft(ar, ai, true)
        val r0 = ar[0]
        if (r0 <= 0) return 0f
        val lo = maxOf(2, rate / 1000); val hi = minOf(n / 2 - 2, rate / 60)
        // each lag's match as a share of a perfect one, the window's taper taken out
        for (l in lo - 1..hi + 1) ar[l] = ar[l] / (r0 * maxOf(.05, wac[l]))
        var best = 0.0
        for (l in lo..hi) best = maxOf(best, ar[l])
        if (best < .5) return 0f
        var lag = -1
        for (l in lo..hi) if (ar[l] >= best * .9 && ar[l] >= ar[l - 1] && ar[l] >= ar[l + 1]) { lag = l; break }
        if (lag < 0) return 0f
        // a parabola through the peak and its neighbours, for a finer lag
        val a = ar[lag - 1]; val b = ar[lag]; val cc = ar[lag + 1]; val den2 = a - 2 * b + cc
        val shift = if (den2 != 0.0) .5 * (a - cc) / den2 else 0.0
        return (rate / (lag + shift.coerceIn(-.5, .5))).toFloat()
    }

    /** Start over (when the mic opens again). */
    fun reset() {
        ring.fill(0f)
        at = 0; sinceHop = 0; filled = 0; quietHops = 0
        vowel = 0f; level = 0f; on = false; db = -120f; centroidHz = 0f; hz = 0f
    }
}
