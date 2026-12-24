package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * MM-P235 (Dec 24, Tyler: "jam key in there or somewhere that I can tell what key is being played"): a running ear for
 * the key and the chords of what it hears, the mix as it leaves the speaker or the live mic.
 *
 * Fed on the audio or mic thread ([feed], [feedStereo]) with nothing made per block: every buffer is made here, once.
 * The sound is filtered and thinned to about 12 kHz (16 kHz mics stay as they are), and every hop (about 85 ms) the
 * newest window goes through an FFT and is folded into the 12 pitch classes the way [KeyFinder.measure] folds a whole
 * sound: only energy close to a real note counts, after the tuning drift (a circular mean of where the strongest peaks
 * sit) is taken out. Frames that are quiet (under -55 dBFS) or not notes (less than 30% of their energy in their 24
 * strongest bins: drums, hiss) are left out.
 *
 * The key: a running sum of the frames' pitch classes that fades with an 8 second time constant of heard sound, matched
 * with [KeyFinder.ranked] (the same major and minor shapes). Chords: the frames of each short window (about 0.35 s)
 * are matched against the 24 major and minor triads; a chord counts once two windows in a row agree on it, and the last
 * four different ones are kept.
 *
 * The UI calls [snapshot] about twice a second; it reads what the audio thread last published (a torn read only mixes
 * two neighbouring frames' numbers, which the readout cannot show).
 */
class KeyEar(@JvmField val rate: Int) {
    /** How many input samples make one analysed sample, and the analysed rate. */
    private val dec = maxOf(1, round(rate / 12000.0).toInt())
    private val sr = rate.toDouble() / dec
    /** FFT length: bins of 3 Hz or finer, so a bass's low notes land in their own bins. */
    @JvmField val n: Int = run { var k = 1024; while (sr / k > 3.0) k *= 2; k }
    private val hop = n / 4
    /** Seconds per analysed frame. */
    @JvmField val hopSec = hop / sr
    private val lo = maxOf(1, ceil(60.0 * n / sr).toInt())
    private val hi = minOf(n / 2 - 2, floor(2100.0 * n / sr).toInt())
    private val nb = hi - lo + 1
    private val midi = DoubleArray(nb) { 69 + 12 * ln((lo + it) * sr / n / 440.0) / ln(2.0) }
    private val win = DoubleArray(n) { .5 - .5 * cos(2 * PI * it / (n - 1)) }
    private val ring = FloatArray(n)
    private var ringW = 0
    private var sinceHop = 0
    private var decK = 0
    private var decAcc = 0.0
    private val re = DoubleArray(n)
    private val im = DoubleArray(n)
    private val cosT = DoubleArray(n / 2) { cos(-2 * PI * it / n) }
    private val sinT = DoubleArray(n / 2) { sin(-2 * PI * it / n) }
    private val rev = IntArray(n).also { r ->
        var bits = 0; while ((1 shl bits) < n) bits++
        for (i in 0 until n) { var x = i; var y = 0; for (b in 0 until bits) { y = (y shl 1) or (x and 1); x = x shr 1 }; r[i] = y }
    }
    private val mag = DoubleArray(nb)
    private val used = BooleanArray(nb)
    private val top = DoubleArray(24)
    private val fc = DoubleArray(12)

    /* two low-pass biquads (a 4th order Butterworth at 40% of the new Nyquist) before the thinning; a 16 kHz mic skips them */
    private val bq = DoubleArray(10)
    private val z = DoubleArray(4)
    init {
        if (dec > 1) {
            val f = .4 * sr / 2
            val k = tan(PI * f / rate)
            val qs = doubleArrayOf(0.5411961, 1.3065630)
            for (s in 0 until 2) {
                val q = qs[s]
                val norm = 1 / (1 + k / q + k * k)
                val b0 = k * k * norm
                bq[s * 5] = b0; bq[s * 5 + 1] = 2 * b0; bq[s * 5 + 2] = b0
                bq[s * 5 + 3] = 2 * (k * k - 1) * norm; bq[s * 5 + 4] = (1 - k / q + k * k) * norm
            }
        }
    }

    /** Set by the UI: the engine feeds its mix in at the end of each block. */
    @Volatile @JvmField var fromMix = false
    /** Set by the UI: the live rig feeds the live mic in (only while live play has the mic). */
    @Volatile @JvmField var fromLive = false
    /** The UI asks for a fresh start; the feeding thread does it at its next block, so the two never clash. */
    @Volatile private var resetAsk = true
    fun reset() { resetAsk = true }

    /* the feeding thread's own state */
    private val keyAcc = DoubleArray(12)
    private var heardSec = 0.0
    private var tuneC = 0.0
    private var tuneS = 0.0
    private val chordAcc = DoubleArray(12)
    private var chordFrames = 0
    private val chordWin = maxOf(2, round(.35 / hopSec).toInt())
    private var prevChord = -1
    private val hist = IntArray(4)
    private var histN = 0
    private var quietFrames = 0

    /* what the UI reads */
    private val pubKey = DoubleArray(12)
    private val pubHist = IntArray(4)
    @Volatile private var pubHistN = 0
    @Volatile private var pubSec = 0.0
    @Volatile private var pubQuiet = 0
    @Volatile private var pubNow = -1
    @Volatile private var pubLevel = 0f
    @Volatile private var pubTune = 0.0
    /** Frames analysed since the last reset (tests and the bug note). */
    @Volatile @JvmField var frames = 0L

    /** Interleaved stereo, as the engine renders it. */
    fun feedStereo(out: FloatArray, frames: Int) {
        if (resetAsk) doReset()
        for (i in 0 until frames) take((out[2 * i] + out[2 * i + 1]) * .5f)
    }

    /** Mono samples (the mic). */
    fun feed(x: FloatArray, off: Int, count: Int) {
        if (resetAsk) doReset()
        for (i in off until off + count) take(x[i])
    }

    private fun take(v0: Float) {
        var v = v0.toDouble()
        if (dec > 1) {
            for (s in 0 until 2) {
                val b = s * 5; val zi = s * 2
                val y = bq[b] * v + z[zi]
                z[zi] = bq[b + 1] * v - bq[b + 3] * y + z[zi + 1]
                z[zi + 1] = bq[b + 2] * v - bq[b + 4] * y
                v = y
            }
            decAcc = v
            if (++decK < dec) return
            decK = 0
            v = decAcc
        }
        ring[ringW] = v.toFloat()
        ringW = (ringW + 1) % n
        if (++sinceHop >= hop) { sinceHop = 0; frame() }
    }

    private fun doReset() {
        resetAsk = false
        keyAcc.fill(0.0); chordAcc.fill(0.0); chordFrames = 0; prevChord = -1; histN = 0
        heardSec = 0.0; tuneC = 0.0; tuneS = 0.0; quietFrames = 0
        ring.fill(0f); ringW = 0; sinceHop = 0; decK = 0; z.fill(0.0)
        pubKey.fill(0.0); pubHistN = 0; pubSec = 0.0; pubQuiet = 0; pubNow = -1; pubLevel = 0f; pubTune = 0.0
        frames = 0
    }

    private fun frame() {
        frames++
        var e = 0.0
        for (i in 0 until n) { val x = ring[(ringW + i) % n].toDouble(); e += x * x; re[i] = x * win[i]; im[i] = 0.0 }
        val rms = sqrt(e / n)
        pubLevel = rms.toFloat()
        if (rms < QUIET) { quiet(); return }
        fft()
        var sum = 0.0
        top.fill(0.0)
        for (k in 0 until nb) {
            val m = sqrt(re[lo + k] * re[lo + k] + im[lo + k] * im[lo + k])
            mag[k] = m
            val p = m * m
            sum += p
            // the 24 strongest bins without sorting (nothing made): keep them in a small array, smallest first
            if (p > top[0]) { var j = 0; while (j < 23 && top[j + 1] < p) { top[j] = top[j + 1]; j++ }; top[j] = p }
        }
        if (sum <= 1e-12) { quiet(); return }
        var peaks = 0.0
        for (v in top) peaks += v
        if (peaks / sum < TONAL) { quiet(); return }
        // tuning: where the 12 strongest peaks sit between two semitones, a slow circular mean (a wrap at half a step is fine)
        used.fill(false)
        val fade = exp(-hopSec / 4.0)
        tuneC *= fade; tuneS *= fade
        for (t in 0 until 12) {
            var b = -1
            for (k in 0 until nb) if (!used[k] && (b < 0 || mag[k] > mag[b])) b = k
            if (b < 0) break
            used[b] = true
            val l = if (b > 0) mag[b - 1] else 0.0; val r = if (b < nb - 1) mag[b + 1] else 0.0
            if (mag[b] > l && mag[b] > r && mag[b] > 0) { val d = midi[b] - round(midi[b]); tuneC += mag[b] * cos(2 * PI * d); tuneS += mag[b] * sin(2 * PI * d) }
        }
        val tune = if (tuneC == 0.0 && tuneS == 0.0) 0.0 else atan2(tuneS, tuneC) / (2 * PI)
        fc.fill(0.0)
        for (k in 0 until nb) {
            val m2 = midi[k] - tune
            val r = round(m2)
            val near = abs(m2 - r)
            if (near >= .35) continue
            fc[((r.toInt() % 12) + 12) % 12] += mag[k] * sqrt(1 - near / .35)
        }
        var all = 0.0
        for (v in fc) all += v
        if (all <= 1e-12) { quiet(); return }
        for (i in 0 until 12) fc[i] /= all
        quietFrames = 0
        val keep = exp(-hopSec / KEY_SECONDS)
        for (i in 0 until 12) { keyAcc[i] = keyAcc[i] * keep + fc[i]; chordAcc[i] += fc[i] }
        heardSec += hopSec
        if (++chordFrames >= chordWin) chordEnd(true)
        publish(tune)
    }

    private fun quiet() {
        quietFrames++
        if (chordFrames > 0 || prevChord >= 0) chordEnd(false)
        pubQuiet = quietFrames
    }

    /** A chord window ends: match it against the 24 triads (heard = false: a quiet gap, which ends the chord). */
    private fun chordEnd(heard: Boolean) {
        if (!heard || chordFrames == 0) { chordAcc.fill(0.0); chordFrames = 0; prevChord = -1; pubNow = -1; return }
        var sq = 0.0
        for (v in chordAcc) sq += v * v
        var best = -1; var bestS = 0.0; var second = 0.0
        if (sq > 0) for (c in 0 until 24) {
            val r = c / 2; val third = if (c % 2 == 1) 3 else 4
            val s = (chordAcc[r] + chordAcc[(r + third) % 12] + chordAcc[(r + 7) % 12]) / sqrt(3 * sq)
            if (s > bestS) { second = bestS; bestS = s; best = c } else if (s > second) second = s
        }
        chordAcc.fill(0.0); chordFrames = 0
        if (best < 0 || bestS < CHORD_MATCH || bestS - second < CHORD_AHEAD) { prevChord = -1; pubNow = -1; return }
        if (best == prevChord && (histN == 0 || hist[(histN - 1) % 4] != best)) { hist[histN % 4] = best; histN++ }
        prevChord = best
        pubNow = if (histN > 0 && hist[(histN - 1) % 4] == best) best else -1
    }

    private fun publish(tune: Double) {
        for (i in 0 until 12) pubKey[i] = keyAcc[i]
        val k = minOf(histN, 4)
        for (i in 0 until k) pubHist[i] = hist[(histN - k + i) % 4]
        pubHistN = k
        pubTune = tune
        pubQuiet = 0
        pubSec = heardSec
    }

    /** What it hears, for the UI (made on the reading thread; never call from the audio thread). */
    class Heard(
        /** "C major", or "" before it is sure enough to name one. */
        @JvmField val key: String,
        @JvmField val root: Int,
        @JvmField val minor: Boolean,
        /** 0..1: how sure, from the match, its lead over keys with other notes, and how much it has heard. */
        @JvmField val sure: Float,
        /** The best key with different notes ("" when none). */
        @JvmField val next: String,
        /** The last chords it heard, oldest first, at most four ("G major"). */
        @JvmField val chords: Array<String>,
        /** The newest chord is still sounding. */
        @JvmField val chordNow: Boolean,
        /** Seconds of notes heard since it started. */
        @JvmField val seconds: Double,
        /** Seconds since it last heard notes (0 while it hears them). */
        @JvmField val quietSec: Double,
        /** The tuning drift it took out, in cents (+ is sharp). */
        @JvmField val cents: Int,
        @JvmField val level: Float,
    )

    fun snapshot(): Heard {
        val c = pubKey.copyOf()
        val sec = pubSec
        val hn = pubHistN
        val chords = Array(hn) { chordName(pubHist[it]) }
        val now = pubNow >= 0 && hn > 0 && pubHist[hn - 1] == pubNow
        val q = pubQuiet * hopSec
        val cents = (pubTune * 100).toInt()
        var all = 0.0
        for (v in c) all += v
        if (all <= 1e-9 || sec < MIN_SECONDS) return Heard("", -1, false, 0f, "", chords, now, sec, q, cents, pubLevel)
        for (i in 0 until 12) c[i] /= all
        val ks = KeyFinder.ranked(c)
        val best = ks[0]
        val next = ks.firstOrNull { it.notes() != best.notes() }
        // the relative key has the same notes, so it is not in [KeyFinder.Key.ahead]; a close call between the two takes a
        // little off the bar (either name keeps a player in key, which the panel says)
        val rel = ks.firstOrNull { it.notes() == best.notes() && it !== best }
        val relGap = if (rel == null) 1.0 else ((best.match - rel.match) / .06).coerceIn(0.0, 1.0)
        val sure = (((best.match - .5) / .35).coerceIn(0.0, 1.0) * (best.ahead / .12).coerceIn(0.0, 1.0) * (sec / SURE_SECONDS).coerceIn(0.0, 1.0) * (.7 + .3 * relGap)).toFloat()
        if (best.match < NAME_MATCH) return Heard("", -1, false, sure, "", chords, now, sec, q, cents, pubLevel)
        return Heard(best.name(), best.root, best.minor, sure, next?.name() ?: "", chords, now, sec, q, cents, pubLevel)
    }

    companion object {
        /** Quieter frames than this (about -55 dBFS) are not listened to. */
        const val QUIET = .0018
        /** Share of a frame's energy in its 24 strongest bins below which it is drums or hiss, not notes (KeyFinder's own). */
        const val TONAL = KeyFinder.TONAL
        /** The key fades with this time constant of heard sound, so a new song takes over in a few seconds. */
        const val KEY_SECONDS = 8.0
        /** A key is named after this much sound with notes in it. */
        const val MIN_SECONDS = 1.0
        /** The sure bar fills over this much sound. */
        const val SURE_SECONDS = 4.0
        /** A key is named when it matches its shape at least this well (KeyFinder's 0.72 is for a whole finished sound). */
        const val NAME_MATCH = .6
        /** A window is a chord when it matches a triad this well and leads the next triad by this much. */
        const val CHORD_MATCH = .6
        const val CHORD_AHEAD = .04

        /** "G major" or "A minor" for a chord number (root times two, plus one for minor). */
        fun chordName(c: Int): String = KeyFinder.NAMES[(c / 2) % 12] + if (c % 2 == 1) " minor" else " major"
    }

    /** In place, on re and im, with the tables made at the start. */
    private fun fft() {
        for (i in 0 until n) { val j = rev[i]; if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t } }
        var size = 2
        while (size <= n) {
            val half = size / 2; val step = n / size
            var at = 0
            while (at < n) {
                for (k in 0 until half) {
                    val a = at + k; val b = a + half
                    val wr = cosT[k * step]; val wi = sinT[k * step]
                    val xr = re[b] * wr - im[b] * wi; val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr; im[b] = im[a] - xi
                    re[a] += xr; im[a] += xi
                }
                at += size
            }
            size = size shl 1
        }
    }
}
