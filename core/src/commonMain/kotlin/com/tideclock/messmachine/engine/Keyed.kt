package com.tideclock.messmachine.engine

import kotlin.jvm.JvmStatic
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * An instrument (BCC-35, Dec 27, Tyler: the station's 25 notes should land "on the Padiano as one playable instrument
 * instead of 25 pads"). One sound that carries its own recording for every key, an octave either way: the same slots Bake
 * fills, but real notes, so the engine needs nothing new. Key 0 is always a C, so the Padiano's C plays a C.
 *
 * On the phone it is one WAV: the C first, then the other 24 in order, all one length, with a small chunk ("mmky") that says
 * so. An older app reads the same file and plays the C.
 */
object Keyed {
    const val KEYS = 2 * Bake.RANGE + 1
    private const val TAG = "mmky"

    /** Build one from notes (MIDI number to sound), or null when there are too few. Keys with no note of their own borrow the nearest. */
    @JvmStatic
    fun from(key: String, notes: List<Pair<Int, FloatArray>>, rate: Int): Sample? {
        val by = notes.filter { it.second.isNotEmpty() }.associate { it.first to it.second }
        if (by.size < 3) return null
        val mid = (by.keys.minOrNull()!! + by.keys.maxOrNull()!!) / 2.0
        val c = (0..10).map { it * 12 }.minByOrNull { abs(it - mid) }!!
        val most = (Bake.MAX_SECONDS * rate).toInt(); val n = by.values.maxOf { minOf(it.size, most) }
        fun slot(m: Int): FloatArray {
            val near = by.keys.minByOrNull { abs(it - m) * 2 + (if (it > m) 1 else 0) }!!; val s = by[near]!!
            val x = if (near == m) s else Bake.shift(s, 2.0.pow((m - near) / 12.0))
            val o = x.copyOf(n); val f = minOf(rate / 100, x.size); if (x.size > n) for (i in 0 until f) o[n - 1 - i] *= i / f.toFloat()
            return o
        }
        val out = Sample(key, slot(c), rate)
        out.baked = Array(KEYS) { i -> if (i == Bake.RANGE) null else slot(c + i - Bake.RANGE) }
        out.own = true
        return out
    }

    /** What goes on disk for any sound: an instrument keeps all its keys, everything else is a plain mono WAV. */
    @JvmStatic
    fun write(s: Sample): ByteArray {
        val b = s.baked; val n = s.data.size
        if (!s.own || b == null || b.size != KEYS || b.withIndex().any { (i, v) -> i != Bake.RANGE && (v == null || v.size != n) }) return Wav.writeMono16(s.data, s.rate)
        val all = FloatArray(n * KEYS); s.data.copyInto(all); var at = n
        for ((i, v) in b.withIndex()) if (i != Bake.RANGE) { v!!.copyInto(all, at); at += n }
        val w = Wav.writeMono16(all, s.rate); val o = ByteArray(w.size + 16)
        w.copyInto(o, 0, 0, 36); for (i in 0 until 4) o[36 + i] = TAG[i].code.toByte(); le(o, 40, 8); le(o, 44, KEYS); le(o, 48, n)
        w.copyInto(o, 52, 36); le(o, 4, o.size - 8)
        return o
    }

    /** Read a WAV; one with the chunk comes back with its keys in place. */
    @JvmStatic
    fun read(key: String, b: ByteArray): Sample {
        val s = Wav.read(key, b)
        if (b.size < 60 || (0 until 4).any { b[36 + it].toInt() != TAG[it].code } || at(b, 44) != KEYS) return s
        val n = at(b, 48); if (n <= 0 || n.toLong() * KEYS != s.data.size.toLong()) return s
        val o = Sample(key, s.data.copyOfRange(0, n), s.rate); var q = n
        o.baked = Array(KEYS) { i -> if (i == Bake.RANGE) null else s.data.copyOfRange(q, q + n).also { q += n } }; o.own = true
        return o
    }

    private fun le(b: ByteArray, o: Int, v: Int) { for (i in 0 until 4) b[o + i] = (v shr (8 * i)).toByte() }
    private fun at(b: ByteArray, o: Int): Int { var v = 0; for (i in 0 until 4) v = v or ((b[o + i].toInt() and 0xff) shl (8 * i)); return v }
    /** The note number an item in a pack was made for. */
    internal fun near(note: Double): Int = note.roundToInt()
}
