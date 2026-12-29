package com.tideclock.messmachine.engine

/**
 * Dec 28 (MM-P244, P248, P255): stored zips written a piece at a time and read by ranges, so a whole kit, a song in
 * stems or a backup of every sound never has to sit in memory at once. Same layout as [MessPack.zip] (stored, UTF-8
 * names), so MessPack.unzip and every unzip tool read what this writes.
 */
object ZipKit {
    private val table = IntArray(256) { n -> var c = n; repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }; c }

    fun crc(b: ByteArray): Int { var c = -1; for (y in b) c = table[(c xor y.toInt()) and 0xff] xor (c ushr 8); return c.inv() }

    /** Writes entries one at a time through [sink]; only the names and offsets stay in memory until [finish]. */
    class Writer(private val sink: (ByteArray) -> Unit) {
        private class E(val name: ByteArray, val crc: Int, val size: Int, val at: Long)
        private val done = ArrayList<E>()
        private var w = 0L
        var count: Int = 0; private set
        private fun le(vararg parts: Pair<Int, Int>): ByteArray {
            val o = ByteArray(parts.sumOf { it.second }); var i = 0
            for ((v, n) in parts) for (k in 0 until n) o[i++] = (v ushr (8 * k)).toByte()
            return o
        }
        fun add(name: String, data: ByteArray) {
            val nb = name.encodeToByteArray(); val c = crc(data)
            val head = le(0x04034b50 to 4, 20 to 2, 0x800 to 2, 0 to 2, 0 to 2, 0x21 to 2, c to 4, data.size to 4, data.size to 4, nb.size to 2, 0 to 2)
            done.add(E(nb, c, data.size, w))
            sink(head); sink(nb); sink(data); w += head.size + nb.size + data.size; count++
        }
        fun finish() {
            val cd = w
            for (e in done) {
                val h = le(0x02014b50 to 4, 20 to 2, 20 to 2, 0x800 to 2, 0 to 2, 0 to 2, 0x21 to 2, e.crc to 4, e.size to 4, e.size to 4, e.name.size to 2, 0 to 2, 0 to 2, 0 to 2, 0 to 2, 0 to 4, e.at.toInt() to 4)
                sink(h); sink(e.name); w += h.size + e.name.size
            }
            sink(le(0x06054b50 to 4, 0 to 2, 0 to 2, done.size to 2, done.size to 2, (w - cd).toInt() to 4, cd.toInt() to 4, 0 to 2))
        }
    }

    class Entry(val name: String, val size: Int, val dataAt: Long)

    /**
     * The entries of a stored zip of [length] bytes, read with [range] (offset, count) so only the directory is loaded.
     * Squeezed entries are left out. Throws [EngineIOException] on a damaged file.
     */
    fun index(length: Long, range: (Long, Int) -> ByteArray): List<Entry> {
        val tailLen = minOf(length, 66000L).toInt()
        val tail = range(length - tailLen, tailLen)
        fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8)
        fun u32(b: ByteArray, o: Int) = u16(b, o).toLong() or (u16(b, o + 2).toLong() shl 16)
        var e = tail.size - 22; while (e >= 0 && u32(tail, e) != 0x06054b50L) e--
        if (e < 0) throw EngineIOException("That zip is cut short.")
        val n = u16(tail, e + 10); val cdLen = u32(tail, e + 12).toInt(); val cdAt = u32(tail, e + 16)
        val cd = range(cdAt, cdLen)
        val out = ArrayList<Entry>(); var c = 0
        for (k in 0 until n) {
            if (c + 46 > cd.size || u32(cd, c) != 0x02014b50L) throw EngineIOException("That zip is damaged.")
            val how = u16(cd, c + 10); val size = u32(cd, c + 20).toInt(); val nl = u16(cd, c + 28)
            val name = cd.decodeToString(c + 46, c + 46 + nl); val at = u32(cd, c + 42)
            c += 46 + nl + u16(cd, c + 30) + u16(cd, c + 32)
            if (name.endsWith("/") || how != 0) continue
            val lh = range(at, 30)
            out.add(Entry(name, size, at + 30 + u16(lh, 26) + u16(lh, 28)))
        }
        return out
    }
}
