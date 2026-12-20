package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Dec 19 (MM-P159, Tyler: "we also had like remove room sound"): Dry room takes the room out of a mic take, after the
 * take (never live). Two parts, on one pass over the take's bands:
 *
 *  - the room's steady sound (hum, a fridge, a fan, hiss): learned from the quiet before you play (the take's first
 *    quiet stretch, up to 2 s), or the quietest tenth of the take when it starts straight away; every band is turned
 *    down by how much of it is that sound (a spectral gate).
 *  - the room's echo tail: how long the room rings is measured from the take itself (how fast the sound dies after
 *    each hit or word); each moment, the part of a band that can only be the room still ringing from 80 ms earlier is
 *    turned down (late reverb suppression). The first 80 ms (the sound itself and its nearest walls) stay.
 *
 * Common Kotlin, runs on a worker. The untouched take is kept by the caller, so Dry room can be undone.
 */
object DryRoom {
    /**
     * [out] the dry take. [rt60] how long the room rang (seconds for the tail to fall 60 dB; 0 when no tail could be
     * measured, so no echo was taken out). [quietSec] how much quiet the room's sound was learned from (0: none found,
     * so the steady sound was left). [fromStart] true when that quiet was before you played.
     */
    class Result(@JvmField val out: Sample, @JvmField val rt60: Double, @JvmField val quietSec: Double, @JvmField val fromStart: Boolean)

    /** Turn each band down by at most this (about 24 dB), so what is left never sounds like it is under water. */
    private const val FLOOR = .06
    /** The longest ring taken for a room (seconds to fall 60 dB); a longer fall is a note dying on its own. */
    const val MAX_RING = 1.2
    /** The early part of the room that stays: the sound itself and its nearest walls. */
    private const val EARLY_SEC = .08

    fun run(s: Sample, amount: Double = 1.0): Result {
        val x = s.data
        val rate = s.rate
        val n = if (rate >= 32000) 2048 else 1024
        val hop = n / 4
        if (x.size < n * 4) return Result(Sample(s.key + "~dry", x.copyOf(), rate), 0.0, 0.0, false)
        val win = DoubleArray(n) { .5 - .5 * cos(2 * PI * it / n) }
        val bins = n / 2 + 1
        val re = DoubleArray(n); val im = DoubleArray(n)
        fun frame(o: Int) {
            for (i in 0 until n) { val j = o + i; re[i] = (if (j >= 0 && j < x.size) x[j].toDouble() else 0.0) * win[i]; im[i] = 0.0 }
            Clean.fft(re, im, false)
        }

        // pass 1: how loud each frame is, over all bands and above 300 Hz (the tail is measured there, clear of hum)
        val frames = (x.size - n) / hop + 1
        val e = DoubleArray(frames); val eh = DoubleArray(frames)
        val lo = max(1, (300.0 * n / rate).toInt())
        for (t in 0 until frames) {
            frame(t * hop)
            var a = 0.0; var h = 0.0
            for (b in 0 until bins) { val p = re[b] * re[b] + im[b] * im[b]; a += p; if (b >= lo) h += p }
            e[t] = a; eh[t] = h
        }

        // the quiet to learn the room's steady sound from
        val sorted = e.sortedArray()
        val loud = sorted[(frames * .9).toInt().coerceAtMost(frames - 1)]
        val q10 = sorted[(frames * .1).toInt()]
        val maxLead = (2.0 * rate / hop).toInt()
        var lead = 0
        while (lead < frames && lead < maxLead && e[lead] < loud * 1e-2) lead++
        val minLead = (.15 * rate / hop).toInt()
        val quiet = BooleanArray(frames)
        var fromStart = false
        if (lead >= minLead) {
            // the frames just before you start can already hold the first sound's front: leave two out
            for (t in 0 until lead - 2) quiet[t] = true
            fromStart = true
        } else if (q10 < loud * .1) {
            // no quiet at the start: the quietest tenth, but only when it is clearly quieter than the playing (10 dB),
            // or a steady drone would be taken for the room
            for (t in 0 until frames) if (e[t] <= q10) quiet[t] = true
        }
        val noise = DoubleArray(bins)
        var nq = 0
        for (t in 0 until frames) {
            if (!quiet[t]) continue
            frame(t * hop)
            for (b in 0 until bins) noise[b] += re[b] * re[b] + im[b] * im[b]
            nq++
        }
        if (nq > 0) for (b in 0 until bins) noise[b] /= nq.toDouble()
        val quietSec = if (nq > 0) (nq * hop).toDouble() / rate else 0.0

        val rt60 = ringTime(eh, rate, hop)

        // pass 2: each band down by the room's steady sound and by the room still ringing
        val td = max(1, round(EARLY_SEC * rate / hop).toInt())
        val late = if (rt60 > 0) exp(-2 * (3 * ln(10.0) / rt60) * td * hop / rate) else 0.0
        val past = Array(td + 1) { DoubleArray(bins) }
        val g = DoubleArray(bins); val gs = DoubleArray(bins) { 1.0 }
        val ps = DoubleArray(bins)
        val amt = amount.coerceIn(0.0, 1.0)
        val out = DoubleArray(x.size + n); val norm = DoubleArray(x.size + n)
        var o = -n + hop
        var k = 0
        while (o < x.size) {
            frame(o)
            val then = past[(k + 1) % (td + 1)]   // td frames ago (zeros until there were that many)
            val now = past[k % (td + 1)]
            for (b in 0 until bins) {
                val p = re[b] * re[b] + im[b] * im[b]
                // each band's level smoothed over a few frames (a room's tail flutters as its echoes come round; the
                // smoothing keeps that from opening the gate on every flutter), and the same 80 ms before
                ps[b] = .6 * ps[b] + .4 * p
                val pl = late * then[b]
                g[b] = max(FLOOR, 1 - 2.0 * noise[b] / (p + 1e-18) - pl / (ps[b] + 1e-18))
            }
            for (b in 0 until bins) {
                // a little smoothing across bands and in time, so what is left does not twitter: a gain may open at once
                // but closes by at most half each frame (6 dB)
                val sm = if (b in 1 until bins - 1) (g[b - 1] + 2 * g[b] + g[b + 1]) / 4 else g[b]
                val gg = max(sm, gs[b] * .5)
                gs[b] = gg
                val f = 1 - amt * (1 - gg)
                re[b] *= f; im[b] *= f
                if (b in 1 until n / 2) { re[n - b] = re[b]; im[n - b] = -im[b] }
            }
            ps.copyInto(now)
            Clean.fft(re, im, true)
            for (i in 0 until n) { val j = o + i; if (j >= 0 && j < out.size) { out[j] += re[i] * win[i]; norm[j] += win[i] * win[i] } }
            o += hop; k++
        }
        val y = FloatArray(x.size) { if (norm[it] > 1e-9) (out[it] / norm[it]).toFloat() else 0f }
        return Result(Sample(s.key + "~dry", y, rate), rt60, quietSec, fromStart)
    }

    /**
     * How long the room rings, from the take itself: after each loud moment, how fast the level above 300 Hz falls
     * (skipping its first 5 dB, the sound's own end). The room's tail is the slowest anything can die out in it, and
     * notes that fade on their own die slower still, so a low pick (the quickest quarter) is the room. 0 when there was
     * no clear fall to measure, only one, or the pick is longer than [MAX_RING] (a ringing guitar note fades like a big
     * hall; no room a phone records in rings that long, so a long fall is taken for the note and left alone).
     */
    fun ringTime(eh: DoubleArray, rate: Int, hop: Int): Double {
        val m = eh.size
        if (m < 16) return 0.0
        val db = DoubleArray(m) { 10 * log10(eh[it] + 1e-20) }
        val srt = db.sortedArray()
        val floor = srt[(m * .1).toInt()]
        val maxRun = (2.5 * rate / hop).toInt()
        val got = ArrayList<Double>()
        var t = 3
        while (t < m - 6) {
            var peak = true
            for (d in -3..3) if (d != 0 && db[t + d] > db[t]) { peak = false; break }
            if (!peak || db[t] < floor + 20) { t++; continue }
            // follow the fall while it keeps falling (bumps of 1 dB allowed) and stays clear of the floor
            var kk = t + 1
            var low = db[t]
            while (kk < m && kk - t < maxRun && db[kk] < low + 1.0 && db[kk] > floor + 6) { low = min(low, db[kk]); kk++ }
            // fit a line from 5 dB down to the end
            var a = t
            while (a < kk && db[a] > db[t] - 5) a++
            val cnt = kk - a
            if (cnt >= 5 && db[a] - db[kk - 1] >= 10) {
                var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
                for (i in a until kk) { val xx = (i - a).toDouble(); sx += xx; sy += db[i]; sxx += xx * xx; sxy += xx * db[i] }
                val slope = (cnt * sxy - sx * sy) / (cnt * sxx - sx * sx)
                if (slope < 0) got.add(-60.0 / slope * hop / rate)
            }
            t = max(t + 1, kk)
        }
        if (got.size < 2) return 0.0
        got.sort()
        val rt = got[(got.size * .25).toInt()]
        return if (rt < .12 || rt > MAX_RING) 0.0 else rt
    }
}
