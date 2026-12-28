package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * MM-P237 (Tyler, Dec 28): Pull apart. The splitter (Split.kt) gives each part as a whole sound; this file turns a part
 * into what the card asked for:
 *
 * - Loop: whole bars at the mess tempo. Every loop of one pull (the parts and The rest) is cut to the same window, so
 *   they play together.
 * - Sample: the best single note (bass, vocals, everything else), trimmed, with its note found so the Padiano plays it
 *   as a C; or, for the drums, the 4 best hits (kick, snare and hat told apart by sound) for the player to keep.
 */
object PullApart {
    /** a piece of a sound: samples from..to, what it is (kick, snare, hat, note, sound), its note (MIDI, 0 for none) */
    class Cut(@JvmField val from: Int, @JvmField val to: Int, @JvmField val kind: String, @JvmField val midi: Double, @JvmField val score: Double)

    /** one bar of 4 beats at bpm, in samples */
    @JvmStatic
    fun barLength(rate: Int, bpm: Double): Int = if (bpm <= 0.0) 0 else (rate * 240.0 / bpm).roundToInt()

    /**
     * The loop window, [from, to): whole bars at bpm, starting where the sound begins (5 ms before it crosses -40 dB of
     * its peak) when that is inside the first bar and still leaves a whole bar, else at 0. A sound under one bar keeps
     * its whole length.
     */
    @JvmStatic
    fun loopWindow(x: FloatArray, rate: Int, bpm: Double): IntArray {
        val bar = barLength(rate, bpm)
        if (bar <= 0 || x.size < bar) return intArrayOf(0, x.size)
        var peak = 0f
        for (v in x) peak = max(peak, abs(v))
        val floor = peak * .01f
        var start = 0
        while (start < x.size && abs(x[start]) < floor) start++
        start = max(0, start - rate / 200)
        if (start > bar || x.size - start < bar) start = 0
        val bars = (x.size - start) / bar
        return intArrayOf(start, start + bars * bar)
    }

    /** 5 ms frames of RMS */
    private fun frames(x: FloatArray, hop: Int): DoubleArray = DoubleArray(x.size / hop) { f ->
        var s = 0.0
        for (i in f * hop until (f + 1) * hop) s += x[i].toDouble() * x[i]
        sqrt(s / hop)
    }

    /** Where hits start, in samples: a 5 ms frame at least twice the last 40 ms, above -26 dB of the loudest, 50 ms apart. */
    @JvmStatic
    fun onsets(x: FloatArray, rate: Int): IntArray {
        val hop = max(1, rate / 200)
        val e = frames(x, hop)
        var peak = 0.0
        for (v in e) peak = max(peak, v)
        if (peak <= 1e-6) return IntArray(0)
        val out = ArrayList<Int>()
        var last = -1000
        for (f in e.indices) {
            var prev = 0.0; var n = 0
            for (k in max(0, f - 8) until f) { prev += e[k]; n++ }
            prev = if (n == 0) 0.0 else prev / n
            if (e[f] > peak * .05 && e[f] > 2.0 * prev + 1e-9 && f - last >= 10) { out.add(max(0, f - 1) * hop); last = f }
        }
        return out.toIntArray()
    }

    /**
     * Each hit as a cut: from its start to where it falls 30 dB under its own peak, the next hit, or maxSec. Scored by
     * how loud it is, how clean its start is (quiet just before) and whether it dies away before the next one.
     */
    @JvmStatic
    fun hits(x: FloatArray, rate: Int, maxSec: Double): List<Cut> {
        val hop = max(1, rate / 200)
        val e = frames(x, hop)
        val on = onsets(x, rate)
        val out = ArrayList<Cut>()
        for ((i, s) in on.withIndex()) {
            val f0 = s / hop
            val next = if (i + 1 < on.size) on[i + 1] / hop else e.size
            val cap = min(next, f0 + (maxSec * rate / hop).toInt())
            var pk = f0; var pv = 0.0
            for (f in f0 until min(cap, f0 + 7)) if (e[f] > pv) { pv = e[f]; pk = f }
            if (pv <= 0.0) continue
            var end = pk
            while (end < cap && e[end] > pv * .03) end++
            val died = end < cap || cap < next
            if ((end - f0) * hop < rate * .03) continue
            var pre = 0.0; var n = 0
            for (k in max(0, f0 - 4) until f0) { pre += e[k]; n++ }
            pre = if (n == 0) 0.0 else pre / n
            val clean = pv / (pre + pv * .05)
            out.add(Cut(s, min(x.size, end * hop), "sound", 0.0, pv * clean * (if (died) 1.0 else .5)))
        }
        return out
    }

    /**
     * Kick, snare or hat, by sound: the share of the first 80 ms below about 150 Hz and above about 4 kHz. Mostly low is
     * a kick, a third or more high a hat, the rest a snare.
     */
    @JvmStatic
    fun drumKind(x: FloatArray, rate: Int, from: Int, to: Int): String {
        val z = min(to, from + (rate * .08).toInt())
        val aLo = (1 - exp(-2 * PI * 150.0 / rate)); val aHi = (1 - exp(-2 * PI * 4000.0 / rate))
        var lo = 0.0; var mid = 0.0
        var eLo = 0.0; var eHi = 0.0; var eAll = 0.0
        for (i in from until z) {
            val v = x[i].toDouble()
            lo += aLo * (v - lo); mid += aHi * (v - mid)
            val hi = v - mid
            eLo += lo * lo; eHi += hi * hi; eAll += v * v
        }
        if (eAll <= 0.0) return "snare"
        return when {
            eLo / eAll > .5 -> "kick"
            eHi / eAll > .3 -> "hat"
            else -> "snare"
        }
    }

    /** The drums' best hits, up to n: the best kick, snare and hat first (when there is one of each), then the next best. */
    @JvmStatic
    fun drumHits(x: FloatArray, rate: Int, n: Int): List<Cut> {
        val all = hits(x, rate, 1.0).map { c -> Cut(c.from, c.to, drumKind(x, rate, c.from, c.to), 0.0, c.score) }.sortedByDescending { it.score }
        val out = ArrayList<Cut>()
        for (k in listOf("kick", "snare", "hat")) all.firstOrNull { it.kind == k }?.let { if (out.size < n) out.add(it) }
        for (c in all) { if (out.size >= n) break; if (c !in out) out.add(c) }
        return out
    }

    /**
     * The best single note: the loudest clean pieces (up to 2 s each) are asked for their note (AutoPitch), and the best
     * one that has a sure note wins. With no clear note anywhere it is the best piece, kind "sound". null for silence.
     */
    @JvmStatic
    fun bestNote(x: FloatArray, rate: Int): Cut? {
        var cands = hits(x, rate, 2.0).filter { it.to - it.from >= rate / 10 }.sortedByDescending { it.score }
        if (cands.isEmpty()) {
            // a held sound with no attacks in it: the loudest 2 seconds
            val w = min(x.size, rate * 2)
            if (w < rate / 10) return null
            var best = 0; var bv = -1.0; var s = 0.0
            for (i in 0 until x.size) {
                s += x[i].toDouble() * x[i]
                if (i >= w) s -= x[i - w].toDouble() * x[i - w]
                if (i >= w - 1 && s > bv) { bv = s; best = i - w + 1 }
            }
            if (bv <= 1e-9) return null
            cands = listOf(Cut(best, best + w, "sound", 0.0, bv))
        }
        for (c in cands.take(12)) {
            val f = AutoPitch.detect(x, rate, c.from.toDouble() / x.size, c.to.toDouble() / x.size)
            if (f != null && f.kind == "note" && f.sure) return Cut(c.from, c.to, "note", f.midi, c.score)
        }
        return cands[0]
    }

    /** The cut as its own sound, with a 2 ms fade in and a 10 ms fade out so it never clicks. */
    @JvmStatic
    fun take(x: FloatArray, rate: Int, from: Int, to: Int): FloatArray {
        val a = max(0, from); val z = min(x.size, to)
        val out = if (z > a) x.copyOfRange(a, z) else FloatArray(0)
        val fi = min(out.size / 2, max(1, rate / 500)); val fo = min(out.size / 2, max(1, rate / 100))
        for (i in 0 until fi) out[i] *= i.toFloat() / fi
        for (i in 0 until fo) out[out.size - 1 - i] *= i.toFloat() / fo
        return out
    }
}
