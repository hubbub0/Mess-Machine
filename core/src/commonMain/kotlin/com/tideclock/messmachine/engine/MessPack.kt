package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.jvm.JvmOverloads
import kotlin.jvm.JvmStatic

/**
 * A pack (Dec 27): one zip that carries sounds, loops or stems and their effect chains between Mess Machine and the
 * Brotherwife station. pack.json lists them; the sounds are plain WAVs under sounds/, so a pack also opens anywhere else.
 * The same file goes both ways. A zip without pack.json is read as plain sounds.
 */
object MessPack {
    const val LIST = "pack.json"
    /** [type]: sound, loop, stem, note (one key of an instrument) or place. [note]: MIDI, or below 0 for none. [chain]: see Rack.read. */
    class Item @JvmOverloads constructor(
        @JvmField val name: String, @JvmField val type: String, @JvmField val role: String = "", @JvmField val note: Double = -1.0,
        @JvmField val bpm: Double = 0.0, @JvmField val bars: Int = 0, @JvmField val chain: String = "", @JvmField val wav: ByteArray = ByteArray(0),
        /** The instrument or kit this belongs to, or empty. */
        @JvmField val set: String = "",
    )
    class Chain(@JvmField val name: String, @JvmField val chain: String)
    class Pack(@JvmField val name: String, @JvmField val bpm: Double, @JvmField val key: String, @JvmField val items: List<Item>, @JvmField val chains: List<Chain>)

    /** Whether these bytes start like a zip. */
    @JvmStatic fun isZip(b: ByteArray): Boolean = b.size > 4 && b[0].toInt() == 0x50 && b[1].toInt() == 0x4B && b[2].toInt() == 3 && b[3].toInt() == 4

    /** What goes in the zip, in order: the list first. */
    @JvmStatic
    fun entries(p: Pack): List<Pair<String, ByteArray>> {
        val used = HashSet<String>(); val out = ArrayList<Pair<String, ByteArray>>(); val list = ArrayList<Any?>()
        for ((i, it) in p.items.withIndex()) {
            var f = "sounds/" + (i + 1).toString().padStart(2, '0') + " " + it.name.replace(Regex("[^A-Za-z0-9 #._-]+"), "-").trim().take(60).ifEmpty { "sound" }
            while (!used.add(f)) f += "-2"
            val m = LinkedHashMap<String, Any?>(); m["file"] = "$f.wav"; m["name"] = it.name; m["type"] = it.type
            if (it.role.isNotEmpty()) m["role"] = it.role; if (it.note >= 0) m["note"] = it.note; if (it.bpm > 0) m["bpm"] = it.bpm
            if (it.bars > 0) m["bars"] = it.bars.toDouble(); if (it.chain.isNotEmpty()) m["chain"] = it.chain
            if (it.set.isNotEmpty()) m["set"] = it.set
            list.add(m); out.add("$f.wav" to it.wav)
        }
        val top = LinkedHashMap<String, Any?>(); top["kind"] = "mess-pack"; top["v"] = 1.0; top["from"] = "mess"; top["name"] = p.name
        if (p.bpm > 0) top["bpm"] = p.bpm; if (p.key.isNotEmpty()) top["key"] = p.key
        top["sounds"] = list; top["chains"] = p.chains.map { c -> LinkedHashMap<String, Any?>().also { it["name"] = c.name; it["chain"] = c.chain } }
        out.add(0, LIST to Json.write(top).encodeToByteArray())
        return out
    }

    /** Read a pack, or a zip of plain WAVs. Throws with words a person can read. At most [most] sounds. */
    @JvmStatic
    fun read(zip: ByteArray, most: Int = 64): Pack {
        val files = unzip(zip); val listed = files.entries.firstOrNull { it.key == LIST || it.key.endsWith("/$LIST") }
        if (listed == null) {
            val w = files.filter { it.key.lowercase().endsWith(".wav") }
            if (w.isEmpty()) throw EngineIOException("There are no sounds in that zip.")
            return Pack("", 0.0, "", w.entries.take(most).map { Item(it.key.substringAfterLast('/').substringBeforeLast('.'), "sound", wav = it.value) }, emptyList())
        }
        val m = try { Json.parse(listed.value.decodeToString()) as? Map<*, *> } catch (_: Exception) { null } ?: throw EngineIOException("That pack is damaged: its list could not be read.")
        fun num(v: Any?): Double = (v as? Double)?.takeIf { !it.isNaN() } ?: 0.0
        fun str(v: Any?, n: Int): String = (v as? String ?: "").replace(Regex("[\\n\\t\\r]"), " ").take(n)
        val items = (m["sounds"] as? List<*> ?: emptyList<Any?>()).mapNotNull { x ->
            val o = x as? Map<*, *> ?: return@mapNotNull null; val wav = files[o["file"] as? String ?: ""] ?: return@mapNotNull null
            Item(str(o["name"], 60).ifEmpty { "Sound" }, str(o["type"], 12).ifEmpty { "sound" }, str(o["role"], 12), if (o["note"] is Double) num(o["note"]) else -1.0,
                num(o["bpm"]).coerceIn(0.0, 400.0), num(o["bars"]).toInt().coerceIn(0, 512), Rack.write(Rack.read(str(o["chain"], 2000))), wav, str(o["set"], 60))
        }.take(most)
        val chains = (m["chains"] as? List<*> ?: emptyList<Any?>()).mapNotNull { x -> val o = x as? Map<*, *> ?: return@mapNotNull null; val c = Rack.write(Rack.read(str(o["chain"], 2000))); if (c.isEmpty()) null else Chain(str(o["name"], 60).ifEmpty { "Chain" }, c) }.take(40)
        if (items.isEmpty() && chains.isEmpty()) throw EngineIOException("There are no sounds in that pack.")
        return Pack(str(m["name"], 60), num(m["bpm"]).coerceIn(0.0, 400.0), str(m["key"], 20), items, chains)
    }

    private val table = IntArray(256) { n -> var c = n; repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }; c }

    /** The pack as one stored zip, sizes up front, so both readers can walk it. */
    @JvmStatic
    fun zip(p: Pack): ByteArray {
        val e = entries(p); val names = e.map { it.first.encodeToByteArray() }
        var total = 22; for ((i, x) in e.withIndex()) total += 76 + names[i].size * 2 + x.second.size
        val o = ByteArray(total); var w = 0
        fun u16(v: Int) { o[w++] = v.toByte(); o[w++] = (v ushr 8).toByte() }
        fun u32(v: Int) { u16(v and 0xffff); u16(v ushr 16) }
        fun put(b: ByteArray) { b.copyInto(o, w); w += b.size }
        val at = IntArray(e.size); val crc = IntArray(e.size)
        for ((i, x) in e.withIndex()) {
            var c = -1; for (y in x.second) c = table[(c xor y.toInt()) and 0xff] xor (c ushr 8)
            crc[i] = c.inv(); at[i] = w
            u32(0x04034b50); u16(20); u16(0x800); u16(0); u16(0); u16(0x21); u32(crc[i]); u32(x.second.size); u32(x.second.size); u16(names[i].size); u16(0); put(names[i]); put(x.second)
        }
        val cd = w
        for ((i, x) in e.withIndex()) { u32(0x02014b50); u16(20); u16(20); u16(0x800); u16(0); u16(0); u16(0x21); u32(crc[i]); u32(x.second.size); u32(x.second.size); u16(names[i].size); u16(0); u16(0); u16(0); u16(0); u32(0); u32(at[i]); put(names[i]) }
        val n = w - cd; u32(0x06054b50); u16(0); u16(0); u16(e.size); u16(e.size); u32(n); u32(cd); u16(0)
        return o
    }

    /** Dec 28 (MM-P248): the same zip written a piece at a time through [sink], so a big pack never sits in memory twice. */
    fun zipTo(p: Pack, sink: (ByteArray) -> Unit) {
        val z = ZipKit.Writer(sink)
        for ((n, b) in entries(p)) z.add(n, b)
        z.finish()
    }

    /** Files stored without squeezing, which is how both apps write packs (sound doesn't squeeze). */
    @JvmStatic
    fun unzip(b: ByteArray): Map<String, ByteArray> {
        fun u16(o: Int) = (b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8)
        fun u32(o: Int) = u16(o).toLong() or (u16(o + 2).toLong() shl 16)
        var e = b.size - 22; val low = maxOf(0, b.size - 66000); while (e >= low && u32(e) != 0x06054b50L) e--
        if (e < low) throw EngineIOException("That zip is cut short.")
        val out = LinkedHashMap<String, ByteArray>(); var c = u32(e + 16).toInt(); var squeezed = 0
        for (k in 0 until u16(e + 10)) {
            if (c < 0 || c + 46 > b.size || u32(c) != 0x02014b50L) throw EngineIOException("That zip is damaged.")
            val how = u16(c + 10); val size = u32(c + 20); val nl = u16(c + 28); val name = b.decodeToString(c + 46, minOf(b.size, c + 46 + nl)); val at = u32(c + 42).toInt()
            c += 46 + nl + u16(c + 30) + u16(c + 32)
            if (name.endsWith("/")) continue
            if (how != 0) { squeezed++; continue }
            if (at < 0 || at + 30 > b.size) throw EngineIOException("That zip is damaged.")
            val d = at + 30 + u16(at + 26) + u16(at + 28); if (d + size > b.size) throw EngineIOException("That zip is damaged.")
            out[name] = b.copyOfRange(d, d + size.toInt())
        }
        if (out.isEmpty() && squeezed > 0) throw EngineIOException("That zip is squeezed. Packs from the station and from here open; for others, unzip it and import the sounds.")
        return out
    }

    /** Interleaved stereo cut to whole bars: what rings past the end is laid over the start, so it loops like the original. */
    @JvmStatic
    fun loopExact(lr: FloatArray, frames: Int): FloatArray {
        val out = FloatArray(frames * 2); if (frames <= 0) return out
        for (i in lr.indices) out[i % out.size] += lr[i]
        return out
    }
}
