package com.tideclock.messmachine.engine

import kotlin.jvm.JvmStatic
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * Dec 22 (Kids mode, the make a drum set level, Tyler: "if they make 4 noises, it'll cut those"): one take of a few
 * separate noises (tap a box, tap a pot, a clap) cut into one sound per noise, for one pad each.
 *
 * Auto chop (Sample.onsetScan) finds every hit, so a shake of keys or a rattle comes out as many slices. A kid's drum
 * noises are apart in time, so here a noise is a stretch louder than the room: it starts when the level rises 30 dB
 * under the loudest moment (and 12 dB over the room's hiss), and ends once it stays 40 dB under for 90 ms. A rattle
 * stays one noise. A fresh hit while the last noise still rings (a pot) starts a new one when it jumps 18 dB over the
 * quietest of the 40 ms before it, at least 0.4 s after the last start, and is nearly as loud as the noise it cuts.
 */
object HitChop {
    /** Each noise as {start frame, end frame}, at most [most] of them (the loudest kept, back in time order). */
    @JvmStatic
    fun find(s: Sample, most: Int): List<IntArray> {
        val hop = max(16, s.rate / 200)
        val n = s.data.size / hop
        if (n < 8 || most <= 0) return emptyList()
        val db = DoubleArray(n)
        var top = -120.0
        for (i in 0 until n) {
            var e = 0.0
            val o = i * hop
            for (j in 0 until hop) { val v = s.data[o + j]; e += v * v }
            db[i] = 10 * log10(e / hop + 1e-12)
            if (db[i] > top) top = db[i]
        }
        // nothing but quiet: no noise at all
        if (top < -50) return emptyList()
        val sorted = db.copyOf().also { it.sort() }
        val room = sorted[n / 10]
        val on = max(top - 30, room + 12)
        val off = max(top - 40, room + 6)
        val endHops = max(1, (.09 * s.rate / hop).toInt())
        val minHops = max(1, (.02 * s.rate / hop).toInt())
        val gapHops = max(1, (.4 * s.rate / hop).toInt())
        val lookHops = max(2, (.04 * s.rate / hop).toInt())
        // {start hop, end hop, peak dB * 100}
        val found = ArrayList<IntArray>()
        fun close(a: Int, b: Int, peak: Double) { if (b - a >= minHops) found.add(intArrayOf(a, b, (peak * 100).toInt())) }
        var start = -1
        var last = 0
        var quiet = 0
        var peak = -120.0
        for (i in 0 until n) {
            val d = db[i]
            if (start < 0) {
                if (d >= on) { start = i; last = i; quiet = 0; peak = d }
                continue
            }
            if (d >= on && i - start >= gapHops && d >= peak - 6) {
                var lo = db[i - 1]
                for (k in 2..lookHops) if (i - k >= start) lo = min(lo, db[i - k])
                if (d - lo >= 18) { close(start, i, peak); start = i; last = i; quiet = 0; peak = d; continue }
            }
            if (d >= off) { quiet = 0; last = i } else quiet++
            if (d > peak) peak = d
            if (quiet >= endHops) { close(start, last + 1, peak); start = -1 }
        }
        if (start >= 0) close(start, last + 1, peak)
        val kept = if (found.size <= most) found else found.sortedByDescending { it[2] }.take(most).sortedBy { it[0] }
        return kept.map { intArrayOf(it[0] * hop, min(s.data.size, it[1] * hop)) }
    }

    /**
     * Each noise as its own sound: from 3 ms before it starts (never into the noise before) to 20 ms after it ends
     * (never into the next), at most [longest] seconds, with a 1 ms fade in and a 6 ms fade out so nothing clicks.
     */
    @JvmStatic
    fun cut(s: Sample, most: Int, longest: Double): List<Sample> {
        val spans = find(s, most)
        val lead = (.003 * s.rate).toInt()
        val tail = (.02 * s.rate).toInt()
        val cap = max(1, (longest * s.rate).toInt())
        val out = ArrayList<Sample>()
        for ((k, sp) in spans.withIndex()) {
            val prevEnd = if (k > 0) spans[k - 1][1] else 0
            val nextStart = if (k + 1 < spans.size) spans[k + 1][0] else s.data.size
            val a = max(prevEnd, sp[0] - lead)
            val b = min(min(nextStart, sp[1] + tail), a + cap)
            if (b - a < 8) continue
            val d = s.data.copyOfRange(a, b)
            val fin = min(d.size / 4, max(1, s.rate / 1000))
            val fout = min(d.size / 3, max(1, s.rate * 6 / 1000))
            for (j in 0 until fin) d[j] *= j / fin.toFloat()
            for (j in 0 until fout) d[d.size - 1 - j] *= j / fout.toFloat()
            out.add(Sample(s.key + "-hit" + (k + 1), d, s.rate))
        }
        return out
    }
}
