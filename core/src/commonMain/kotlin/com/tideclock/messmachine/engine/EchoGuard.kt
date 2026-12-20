package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/**
 * MM-P148 (Tyler, Dec 19 video: "beatbox definitely hears the sound playing ... it'll automatically re-trigger itself a
 * bunch so it like then it trains itself on its own sound"): the app's own sound, kept so the mic side can tell it from
 * yours.
 *
 * The engine writes everything it plays here (like Unplay's copy, [Engine.tapStart], but always running while someone
 * listens, and only its loudness in three bands: under 200 Hz, the middle, over 3 kHz), stamped on the engine's clock in
 * 4 ms cells. The mic side (DrumEar) asks, for each hit it hears: how loud was the app in that same stretch, one output
 * delay earlier? It also learns, from what the mic hears while the app plays, how much of the app reaches the mic in each
 * band (the speaker and room, [coupling]) and the real delay ([lagNanos]). A hit only counts when, in some band that
 * carries a real part of it, it is clearly louder than the app's sound would be at the mic ([MARGIN_DB]); for the length of
 * a sound Beatbox itself just fired, it must be louder still ([STRICT_DB]), so one hit never chains into echoes.
 *
 * Common Kotlin. [write] runs on the audio thread and makes nothing; the rest runs on the mic thread and makes nothing.
 * The two sides share plain arrays with no lock: a cell read while it is being written is off by a block at most.
 */
class EchoGuard(@JvmField val rate: Int) {
    /** The engine writes only while this is on (Beatbox listening or training). */
    @Volatile @JvmField var on = false
    /** From making a block to it leaving the speaker, in ns, from the output's own clock (AudioOut.outputMs); -1 not known. */
    @Volatile @JvmField var outDelayNanos = -1L

    /* ---------------- the app's side (audio thread) ---------------- */

    private val stamp = LongArray(CELLS) { Long.MIN_VALUE }
    private val ce = FloatArray(CELLS * BANDS)
    private val cn = IntArray(CELLS)
    private val aLo = coef(200.0, rate)
    private val aHi = coef(3000.0, rate)
    private var lpLo = 0f
    private var lpHi = 0f
    private var count = 0L
    private var base = 0.0
    private var baseSet = false
    /** The newest cell written, Long.MIN_VALUE before any. */
    @Volatile private var newest = Long.MIN_VALUE

    /**
     * One block of what the engine plays (interleaved stereo), made at [nanos] on the engine's clock. The clock of each
     * sample is a smoothed line through the blocks, so a burst of blocks made back to back is not piled into one cell.
     */
    fun write(out: FloatArray, frames: Int, nanos: Long) {
        if (!on) { baseSet = false; return }
        val step = 1e9 / rate
        val b = nanos - count * step
        if (!baseSet || abs(b - base) > 50e6) { base = b; baseSet = true } else base += (b - base) * .05
        var t = base + count * step
        var cell = cellOf(t.toLong())
        var edge = (cell + 1) * CELL_NS
        var slot = prep(cell)
        for (k in 0 until frames) {
            if (t >= edge) { cell = cellOf(t.toLong()); edge = (cell + 1) * CELL_NS; slot = prep(cell) }
            val v = (out[k * 2] + out[k * 2 + 1]) * .5f
            lpLo += (v - lpLo) * aLo
            lpHi += (v - lpHi) * aHi
            val lo = lpLo
            val mid = lpHi - lpLo
            val hi = v - lpHi
            ce[slot * 3] += lo * lo; ce[slot * 3 + 1] += mid * mid; ce[slot * 3 + 2] += hi * hi
            cn[slot]++
            t += step
        }
        count += frames
        if (cell > newest || newest == Long.MIN_VALUE) newest = cell
    }

    private fun prep(cell: Long): Int {
        val i = (cell and (CELLS - 1).toLong()).toInt()
        if (stamp[i] != cell) { ce[i * 3] = 0f; ce[i * 3 + 1] = 0f; ce[i * 3 + 2] = 0f; cn[i] = 0; stamp[i] = cell }
        return i
    }

    /**
     * The app's loudness (mean square per band) over [t0, t1) on the engine's clock, into out. False when nothing is
     * known about that stretch (not played yet, or too long ago); a stretch the app was silent in is true with zeros.
     */
    fun level(t0: Long, t1: Long, out: FloatArray): Boolean {
        out[0] = 0f; out[1] = 0f; out[2] = 0f
        val nw = newest
        if (nw == Long.MIN_VALUE || t1 <= t0) return false
        val c0 = cellOf(t0); val c1 = cellOf(t1 - 1)
        if (c0 > nw || c1 < nw - CELLS + 8) return false
        var n = 0
        var c = c0
        while (c <= c1 && c <= nw) {
            val i = (c and (CELLS - 1).toLong()).toInt()
            if (stamp[i] == c) { out[0] += ce[i * 3]; out[1] += ce[i * 3 + 1]; out[2] += ce[i * 3 + 2]; n += cn[i] }
            c++
        }
        if (n > 0) { out[0] /= n; out[1] /= n; out[2] /= n }
        return true
    }

    /* ---------------- the mic's side (mic thread) ---------------- */

    /** How much of the app reaches the mic in each band, in dB (learned; 0 to start, the careful guess). */
    @JvmField val coupling = floatArrayOf(0f, 0f, 0f)
    /** Mic frames the coupling learned from. */
    @JvmField var learned = 0
    /** The delay from making a block to the mic hearing it, learned from the app's own hits; -1 until it is sure. */
    @Volatile @JvmField var lagNanos = -1L
    /** Hits it called the app's own sound since [resetCounts]. */
    @Volatile @JvmField var echoes = 0
    /** Hits it let through since [resetCounts]. */
    @Volatile @JvmField var passed = 0
    private val acc = FloatArray(LAGS)
    private var accN = 0
    private var lastMicDb = -120f
    private var fireFrom = Long.MIN_VALUE
    private var fireUntil = Long.MIN_VALUE
    private var fireE = 0f
    private val a = FloatArray(3)
    private val mx = FloatArray(3)
    /** Dec 19 review: the mic's noise floor per band (mean square), a slow follower of the quietest frames. */
    private val floor = floatArrayOf(-1f, -1f, -1f)
    /** Dec 19 review: the output delay the learned lag belongs to; a jump past [ROUTE_NS] (reopen, new route) clears it. */
    private var lagOut = -1L

    /** The delay used now: the learned one, else the output's clock, else a guess. */
    fun delay(): Long { val l = lagNanos; if (l >= 0) return l; val o = outDelayNanos; return if (o >= 0) o else GUESS_NS }

    /**
     * Start the counts over (each time listening starts). The learned coupling stays; the delay is learned again (Dec 19
     * review: the stream may have been opened again or moved to headphones since, so an old delay can be wrong).
     */
    fun resetCounts() { echoes = 0; passed = 0; fireFrom = Long.MIN_VALUE; fireUntil = Long.MIN_VALUE; clearLag(); lagOut = -1L; floor.fill(-1f) }

    /** Forget what was learned (a new phone position, headphones in or out). */
    fun forget() { coupling.fill(0f); learned = 0; clearLag(); lastMicDb = -120f; floor.fill(-1f) }

    private fun clearLag() { lagNanos = -1L; acc.fill(0f); accN = 0 }

    /** Dec 19 review: the output's delay moved more than [ROUTE_NS] (a reopened stream, a new route): learn the lag again. */
    private fun checkRoute() {
        val o = outDelayNanos
        if (o < 0) return
        if (lagOut < 0) { lagOut = o; return }
        if (abs(o - lagOut) > ROUTE_NS) { clearLag(); lagOut = o }
    }

    /** The coupling as text for the phone to keep ("c0,c1,c2"), never over [SAVE_MAX_C]. */
    fun save(): String = (0 until 3).joinToString(",") { fixed(coupling[it].coerceAtMost(SAVE_MAX_C).toDouble(), 1) }

    /** Read what [save] wrote; anything broken leaves the careful start. */
    fun restore(s: String?) {
        val p = s?.split(',')?.mapNotNull { it.toFloatOrNull() } ?: return
        if (p.size != 3) return
        for (b in 0 until 3) coupling[b] = p[b].coerceIn(MIN_C, SAVE_MAX_C)
        learned = LEARNED
    }

    /**
     * Beatbox just fired a pad: its sound reaches the mic from [micFrom] (engine clock) for [lenNanos]. Until then a hit
     * must be [STRICT_DB] over the app's sound, or, when the app's sound is not known, 6 dB over [hitE], the hit that fired.
     */
    fun fired(micFrom: Long, lenNanos: Long, hitE: Float) { fireFrom = micFrom - 10_000_000L; fireUntil = micFrom + lenNanos; fireE = hitE }

    /**
     * Every mic frame (DrumEar's 4 ms): [tEnd] when its last sample reached the mic (engine clock), [e] its mean square per
     * band. Learns the coupling (a low share of how loud the mic is against the app, while the app plays) and the delay
     * (where the mic's onsets line up with the app's).
     */
    fun micFrame(tEnd: Long, frameNs: Long, e: FloatArray) {
        checkRoute()
        // the mic's noise floor: drops at once to a quieter frame, creeps up about half a dB a second
        for (b in 0 until 3) { val f = floor[b]; floor[b] = if (f < 0f || e[b] < f) e[b] else f * 1.0005f }
        val tot = e[0] + e[1] + e[2]
        val db = (10 * log10(maxOf(1e-12, tot.toDouble()))).toFloat()
        // the delay: an onset on the mic adds itself to every lag where the app had an onset that much earlier
        val rise = db - lastMicDb
        lastMicDb = db
        if (rise > 6f && db > -60f) {
            for (k in 0 until LAGS) {
                val t = tEnd - k * CELL_NS
                val r = appRise(t)
                if (r > 0f) acc[k] += rise * r
            }
            accN++
            if (accN >= 3) {
                var best = 0; var sum = 0f
                for (k in 0 until LAGS) { sum += acc[k]; if (acc[k] > acc[best]) best = k }
                val mean = sum / LAGS
                if (acc[best] > 0f && acc[best] > 4f * mean) lagNanos = best * CELL_NS + CELL_NS / 2
            }
            // old onsets fade, so a new place or a new route is learned again in time
            if (accN % 32 == 0) for (k in 0 until LAGS) acc[k] *= .5f
        }
        // the coupling: only while the app is playing in that band, one delay earlier
        val d = delay()
        if (!level(tEnd - frameNs - d - CELL_NS, tEnd - d + CELL_NS, a)) return
        val at = a[0] + a[1] + a[2]
        if (at < 1e-7f) return
        for (b in 0 until 3) {
            if (a[b] < 1e-6f) continue
            // Dec 19 review: only while the app is well over the mic's noise floor in this band; under that, room hiss
            // reads as the app reaching the mic and walked the coupling up to its cap. Now hiss can lift it to -30 dB at most
            if (floor[b] >= 0f && a[b] < floor[b] * OVER_FLOOR) continue
            val r = (10 * log10(maxOf(1e-12, e[b].toDouble()) / a[b])).toFloat()
            // a quarter of the frames sit under it: the app's own sound, with your noises on top pushing it up a little
            coupling[b] = (coupling[b] + if (r < coupling[b]) -.4f else .13f).coerceIn(MIN_C, MAX_C)
        }
        learned++
    }

    private fun appRise(t: Long): Float {
        val c = cellOf(t)
        val e1 = cellE(c); val e0 = cellE(c - 1)
        if (e1 < 0f || e0 < 0f || e1 < 1e-7f) return 0f
        val r = (10 * log10(e1.toDouble() / maxOf(1e-9f, e0))).toFloat()
        return if (r > 3f) r else 0f
    }

    private fun cellE(c: Long): Float {
        val nw = newest
        if (nw == Long.MIN_VALUE || c > nw || c < nw - CELLS + 8) return -1f
        val i = (c and (CELLS - 1).toLong()).toInt()
        if (stamp[i] != c || cn[i] == 0) return 0f
        return (ce[i * 3] + ce[i * 3 + 1] + ce[i * 3 + 2]) / cn[i]
    }

    /**
     * A hit heard on the mic over [t0, t1) (engine clock), [mic] its mean square per band: is it only the app's own sound?
     * Counts it (and returns false) when in a band holding at least a quarter of the hit it is clearly louder than the app's sound
     * one delay earlier would be at the mic. The app's side is read a little either side of the delay (8 ms once the delay
     * is learned, 40 ms before), the loudest.
     */
    fun isEcho(t0: Long, t1: Long, mic: FloatArray): Boolean {
        val r = judge(t0, t1, mic)
        if (r) echoes++ else passed++
        return r
    }

    private fun judge(t0: Long, t1: Long, mic: FloatArray): Boolean {
        val d = delay()
        val strict = t0 in fireFrom..fireUntil
        val micTot = mic[0] + mic[1] + mic[2]
        var have = false
        mx[0] = 0f; mx[1] = 0f; mx[2] = 0f
        // the delay is known to a cell or two once learned; before that, look 40 ms either side
        val w = if (lagNanos >= 0) 2 else 10
        for (s in -w..w) {
            if (level(t0 - d + s * CELL_NS, t1 - d + s * CELL_NS, a)) { have = true; for (b in 0 until 3) if (a[b] > mx[b]) mx[b] = a[b] }
        }
        val appTot = mx[0] + mx[1] + mx[2]
        if (!have || appTot < 1e-9f) return strict && micTot < fireE * 4f
        val margin = 10.0.pow((if (strict) STRICT_DB else MARGIN_DB) / 10.0).toFloat()
        for (b in 0 until 3) {
            if (mic[b] < micTot * .25f) continue
            val heard = mx[b] * 10.0.pow(coupling[b] / 10.0).toFloat()
            if (mic[b] > heard * margin) return false
        }
        return true
    }

    companion object {
        /** One cell of the app's loudness: 4 ms. */
        const val CELL_NS = 4_000_000L
        /** Cells kept: about 4 seconds. */
        const val CELLS = 1024
        const val BANDS = 3
        /** Lags tried when learning the delay: 0 to 400 ms. */
        const val LAGS = 100
        /** How much louder than the app's sound at the mic a hit must be to count. */
        const val MARGIN_DB = 9f
        /** The same while a sound Beatbox fired is still playing. */
        const val STRICT_DB = 15f
        /** The delay when nothing says it (no output clock yet). */
        const val GUESS_NS = 60_000_000L
        private const val MIN_C = -60f
        private const val MAX_C = 12f
        /** Dec 19 review: the most the phone keeps between sessions, so one noisy session cannot leave it deaf. */
        const val SAVE_MAX_C = 6f
        /** The app must be 30 dB over the mic's noise floor in a band for that band to learn the coupling. */
        private const val OVER_FLOOR = 1000f
        /** An output delay jump that means a new stream or route (15 ms). */
        const val ROUTE_NS = 15_000_000L
        private const val LEARNED = 200
        private fun cellOf(t: Long): Long = t.floorDiv(CELL_NS)
        private fun coef(hz: Double, rate: Int): Float = (1 - exp(-2 * PI * hz / rate)).toFloat()
    }
}
