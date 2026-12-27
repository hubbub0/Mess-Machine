package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.ln
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** One decoded sound, mono floats at its own sample rate. */
class Sample(@JvmField val key: String, @JvmField val data: FloatArray, @JvmField val rate: Int) {
    // was a locked lazy field: now computed once and published (a rare second computation is harmless)
    @Volatile private var reversed: FloatArray? = null
    // was a HashMap behind a lock: a CowMap, read without locks
    private val peaks = CowMap<Long, Double>()

    fun seconds(): Double { return data.size / rate.toDouble() }

    /** SE-3: baked versions at other pitches with the length kept, index semitones + Bake.RANGE; null until baked. */
    @Volatile @JvmField var baked: Array<FloatArray?>? = null
    /** BCC-35: the baked versions are recordings of their own (an instrument, see Keyed), so nothing may drop or remake them. */
    @JvmField var own: Boolean = false

    /** SE-4: a loop's own tempo (0 for one-shots), so it can play at the mess's tempo. */
    @JvmField var bpm: Double = 0.0
    @JvmField var beats: Int = 0

    /** The baked version for a pitch ratio, when it lands within 3 cents of a whole semitone in range; else null. */
    fun bakedFor(ratio: Double): FloatArray? {
        val b = baked
        if (b == null || ratio <= 0) return null
        val semis = 12 * ln(ratio) / ln(2.0)
        val n = jround(semis)
        if (abs(semis - n) > .03 || n == 0L || abs(n) > Bake.RANGE) return null
        return b[n.toInt() + Bake.RANGE]
    }

    /** Loudest point inside a trim region, for normalize. Cached for the last region asked. */
    fun regionPeak(st: Double, en: Double): Double {
        val id = jround(st * 1e6) * 2_000_003L + jround(en * 1e6)
        val c = peaks[id]
        if (c != null) return c
        val a = floor(st * data.size).toInt()
        val z = ceil(en * data.size).toInt()
        var pk = 1e-4
        for (k in maxOf(0, a) until minOf(data.size, z)) { val v = abs(data[k]).toDouble(); if (v > pk) pk = v }
        if (peaks.size > 256) peaks.clear()
        peaks[id] = pk
        return pk
    }

    /** Min/max pairs for a window of the sound (fractions a..z), for a zoomed waveform. */
    fun overview(a: Double, z: Double, cols: Int): FloatArray {
        val o = FloatArray(cols * 2)
        val n = data.size
        val from = (a * n).toLong()
        val span = maxOf(1L, ((z - a) * n).toLong())
        for (c in 0 until cols) {
            val x0 = (from + span * c / cols).toInt()
            val x1 = maxOf((x0 + 1).toLong(), from + span * (c + 1) / cols).toInt()
            var lo = 0f
            var hi = 0f
            for (k in maxOf(0, x0) until minOf(n, x1)) { val v = data[k]; if (v < lo) lo = v; if (v > hi) hi = v }
            o[c * 2] = lo; o[c * 2 + 1] = hi
        }
        return o
    }

    /** The nearest zero crossing to f (a fraction) within 4 ms, for clean trims. */
    fun snapZero(f: Double): Double {
        val i0 = jround(f * data.size).toInt()
        val R = jround(rate * .004).toInt()
        for (r in 0 until R) {
            for (i in intArrayOf(i0 + r, i0 - r)) {
                if (i > 0 && i < data.size && (data[i - 1] <= 0) != (data[i] <= 0)) return i / data.size.toDouble()
            }
        }
        return f
    }

    /**
     * What auto chop heard, for drawing: [curve] is how hard each moment hits (0..1), [line] the bar a hit must clear
     * there (0..1, same scale), [cuts] the cut points as fractions of the whole sound, [gapFrac] how long each cut
     * blocks the next, as a fraction of the whole sound. [curve] and [line] cover [st] to [en] evenly.
     */
    class OnsetScan(val curve: FloatArray, val line: FloatArray, val cuts: DoubleArray, val st: Double, val en: Double, val gapFrac: Double)

    /** Where the hits are, as fractions, for auto chop. */
    fun onsets(st: Double, en: Double, sens: Double): DoubleArray = onsetScan(st, en, sens).cuts

    /**
     * Dec 15 (MM-P83, Tyler: "it will focus only in the beginning of a sound"): the old way (the site's) compared raw
     * loudness jumps with the whole sound's average, so one loud first hit hid every quieter one. Now loudness is in
     * decibels, each jump is compared with the jumps around it (a quarter second either side), a cut must be a local
     * peak, and [gapSec] (Tyler's "how long it's forced to wait in between") blocks cuts right after one.
     */
    fun onsetScan(st: Double, en: Double, sens: Double, gapSec: Double = .08): OnsetScan {
        val hop = 256
        val a = maxOf(0, floor(st * data.size).toInt())
        val z = minOf(data.size, floor(en * data.size).toInt())
        val n = (z - a) / hop
        if (n < 4) return OnsetScan(FloatArray(0), FloatArray(0), DoubleArray(0), st, en, 0.0)
        val db = DoubleArray(n)
        var top = -120.0
        for (i in 0 until n) {
            var s = 0.0; val o = a + i * hop
            for (j in 0 until hop) s += data[o + j] * data[o + j]
            db[i] = 10 * log10(s / hop + 1e-12); if (db[i] > top) top = db[i]
        }
        // a hit: how far this moment rises over the quietest of the three before it, ignoring the noise floor
        val floorDb = top - 50
        val fl = DoubleArray(n)
        for (i in 1 until n) {
            var prev = db[i - 1]
            for (b in 2..3) if (i - b >= 0) prev = minOf(prev, db[i - b])
            fl[i] = if (db[i] < floorDb) 0.0 else maxOf(0.0, db[i] - maxOf(prev, floorDb))
        }
        // the bar: the jumps around this moment, plus 3 dB (keen) to 15 dB (fussy)
        val w = maxOf(2, jround(.25 * rate / hop).toInt())
        val bar = DoubleArray(n)
        val win = DoubleArray(2 * w + 1)
        for (i in 0 until n) {
            var m = 0
            for (k in maxOf(0, i - w)..minOf(n - 1, i + w)) win[m++] = fl[k]
            win.sort(0, m)
            bar[i] = win[m / 2] + 3 + (1 - sens.coerceIn(0.0, 1.0)) * 12
        }
        val gap = maxOf(1, jround(gapSec * rate / hop).toInt())
        val hits = ArrayList<Int>()
        var last = -1_000_000
        for (i in 1 until n - 1) {
            if (fl[i] <= bar[i] || fl[i] < fl[i - 1] || fl[i] < fl[i + 1] || i - last < gap) continue
            hits.add(i); last = i
        }
        // Dec 16 (critical review CR-22): more than 63 hits keeps the 63 that jump hardest, back in time order (it used
        // to keep the first 63, so a long break was only cut near its start)
        val kept = if (hits.size <= 63) hits else hits.sortedByDescending { fl[it] - bar[it] }.take(63).sorted()
        val out = kept.map { (a + it * hop.toDouble()) / data.size }
        var peak = 1e-9
        for (v in fl) if (v > peak) peak = v
        for (v in bar) if (v > peak) peak = v
        val curve = FloatArray(n) { (fl[it] / peak).toFloat() }
        val line = FloatArray(n) { (bar[it] / peak).toFloat() }
        return OnsetScan(curve, line, out.toDoubleArray(), a.toDouble() / data.size, (a + n * hop).toDouble() / data.size, gapSec * rate / data.size)
    }

    fun reversedData(): FloatArray {
        val have = reversed
        if (have != null) return have
        val n = data.size
        val r = FloatArray(n)
        for (k in 0 until n) r[k] = data[n - 1 - k]
        reversed = r
        return r
    }

    /** Min/max pairs for drawing a waveform with the given number of columns. */
    fun overview(cols: Int): FloatArray {
        val o = FloatArray(cols * 2)
        val n = data.size
        for (c in 0 until cols) {
            val a = (c.toLong() * n / cols).toInt()
            val z = maxOf((a + 1).toLong(), (c + 1).toLong() * n / cols).toInt()
            var lo = 0f
            var hi = 0f
            for (k in a until minOf(n, z)) { val v = data[k]; if (v < lo) lo = v; if (v > hi) hi = v }
            o[c * 2] = lo; o[c * 2 + 1] = hi
        }
        return o
    }

    companion object {
        /** Mix interleaved stereo down to one sound. */
        @JvmStatic
        fun fromStereo(key: String, lr: FloatArray, rate: Int): Sample {
            val d = FloatArray(lr.size / 2)
            for (k in d.indices) d[k] = (lr[k * 2] + lr[k * 2 + 1]) * .5f
            return Sample(key, d, rate)
        }

        /** A slice of a longer sprite file, start and length in seconds. */
        @JvmStatic
        fun slice(key: String, sprite: Sample, start: Double, dur: Double): Sample {
            val a = maxOf(0L, jround(start * sprite.rate)).toInt()
            val z = minOf(sprite.data.size.toLong(), jround((start + dur) * sprite.rate)).toInt()
            val d = FloatArray(maxOf(1, z - a))
            sprite.data.copyInto(d, 0, a, a + maxOf(0, z - a))
            return Sample(key, d, sprite.rate)
        }

        /** Rounds like the Java engine did (half up): roundToLong, but NaN gives 0 instead of throwing. */
        private fun jround(d: Double): Long = if (d.isNaN()) 0L else d.roundToLong()
    }
}
