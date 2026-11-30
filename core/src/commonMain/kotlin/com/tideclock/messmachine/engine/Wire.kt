package com.tideclock.messmachine.engine

/*
 * Web (Nov 29): how one engine talks to a copy of itself on another thread (Engine.Relay). The web build plays its
 * sound from a copy in a browser worker, so the screen thread can no longer cause gaps; the engine on the screen
 * thread only relays. Everything goes as text, the one thing a browser moves between threads cheaply from Kotlin.
 *
 * A command is its fields joined by \u0001, each with a one-letter type. Sounds go once each, by a number the
 * relaying side gives every sound object it sends ([Sounds]); a snapshot goes as the mess's own save text plus the
 * few things a save leaves out. Longs in commands are nanoTime() stamps, moved to the playing side's clock.
 */
object Wire {
    private const val SEP = '\u0001'
    private const val SNAP = '\u0002'

    /** The relaying side's numbers for sound objects: the same object always gets the same number. */
    class Sounds {
        private val ids = HashMap<Sample, Int>()
        private var next = 1
        fun id(s: Sample): Int = ids.getOrPut(s) { next++ }
        fun known(s: Sample) = ids.containsKey(s)
        fun forget(s: Sample) { ids.remove(s) }
        fun all(): Set<Sample> = ids.keys
    }

    /** One command as text. shift is added to every time stamp; sound(s) sends a sound first and gives its number. */
    fun command(c: Array<Any?>, shift: Long, sound: (Sample) -> Int, snapshot: (Engine.Snapshot) -> String): String {
        val b = StringBuilder()
        for ((i, v) in c.withIndex()) {
            if (i > 0) b.append(SEP)
            when (v) {
                null -> b.append('n')
                is String -> b.append('s').append(v)
                is Int -> b.append('i').append(v)
                is Long -> b.append('l').append(v + shift)
                is Float -> b.append('f').append(v.toBits())
                is Double -> b.append('d').append(v.toBits())
                is Boolean -> b.append(if (v) "b1" else "b0")
                is IntArray -> b.append('I').append(v.joinToString(","))
                is Sample -> b.append('S').append(sound(v))
                is SoundEdit -> b.append('E').append(Json.write(v.toMap()))
                is Engine.Snapshot -> b.append('P').append(snapshot(v))
                else -> b.append('n')
            }
        }
        return b.toString()
    }

    /** The command back from text, on the playing side. sound(n) is the sound sent under that number. */
    fun command(t: String, sound: (Int) -> Sample?, snapshot: (String) -> Engine.Snapshot?): Array<Any?> {
        val f = t.split(SEP)
        return Array(f.size) { i ->
            val v = f[i]
            val r = if (v.length > 1) v.substring(1) else ""
            when (v.firstOrNull()) {
                's' -> r
                'i' -> r.toInt()
                'l' -> r.toLong()
                'f' -> Float.fromBits(r.toInt())
                'd' -> Double.fromBits(r.toLong())
                'b' -> r == "1"
                'I' -> if (r.isEmpty()) IntArray(0) else r.split(',').map { it.toInt() }.toIntArray()
                'S' -> sound(r.toInt())
                'E' -> SoundEdit.fromMap(Json.map(Json.parse(r)))
                'P' -> snapshot(r)
                else -> null
            }
        }
    }

    /**
     * A snapshot as text: its number (seq), the transport toggles, the sounds it plays by key and number, Drop's keep
     * list (never saved), and the mess's save text. null when it was not built from a mess (no relay needed).
     */
    fun snapshot(s: Engine.Snapshot, sound: (Sample) -> Int): String? {
        val p = s.from ?: return null
        val keys = s.sounds().entries.joinToString(",") { it.key.replace(",", "%2C").replace("=", "%3D") + "=" + sound(it.value) }
        val dk = p.dropKeep
        return listOf(s.seq.toString(), s.live().wire(), keys, if (dk == null) "~" else dk.joinToString("\u0003"), p.toJson(false)).joinToString(SNAP.toString())
    }

    /** The snapshot back, built on the playing side from the mess and the sounds it already has. */
    fun snapshot(t: String, sound: (Int) -> Sample?): Engine.Snapshot? {
        val f = t.split(SNAP, limit = 5)
        if (f.size < 5) return null
        val byKey = HashMap<String, Sample>()
        if (f[2].isNotEmpty()) for (kv in f[2].split(',')) {
            val e = kv.lastIndexOf('='); if (e < 0) continue
            val s = sound(kv.substring(e + 1).toIntOrNull() ?: continue) ?: continue
            byKey[kv.substring(0, e).replace("%3D", "=").replace("%2C", ",")] = s
        }
        val p = Project.fromJson(f[4], Project.Known { true }).project
        p.dropKeep = if (f[3] == "~") null else (if (f[3].isEmpty()) LinkedHashSet() else f[3].split('\u0003').toMutableSet())
        val sn = Engine.Snapshot.build(p, Engine.SampleSource { byKey[it] }, Engine.Live.fromWire(f[1]))
        sn.seq = f[0].toIntOrNull() ?: 0
        return sn
    }

    /** A recorded hit as text, for pollRec on the relaying side. */
    fun rec(e: Engine.RecEvent): String =
        listOf(e.type, e.pat, e.key, e.step, e.pitches?.joinToString(",") ?: "~", e.len, e.vel.toBits(), e.hit).joinToString(SEP.toString())

    fun rec(t: String): Engine.RecEvent? {
        val f = t.split(SEP)
        if (f.size < 8) return null
        return try {
            val p = if (f[4] == "~") null else if (f[4].isEmpty()) IntArray(0) else f[4].split(',').map { it.toInt() }.toIntArray()
            val e = Engine.RecEvent(f[0].toInt(), f[1].toInt(), f[2], f[3].toInt(), p, f[5].toInt(), Float.fromBits(f[6].toInt()))
            e.hit = f[7].toInt(); e
        } catch (x: Exception) { null }
    }

    /**
     * A sound's samples as text, two characters a sample (the float's bits), so a long sound crosses between threads
     * in one piece. The sound's tempo and beats go in front.
     */
    fun samples(d: FloatArray, from: Int = 0, to: Int = d.size): String {
        val c = CharArray((to - from) * 2)
        var q = 0
        for (k in from until to) { val b = d[k].toRawBits(); c[q++] = (b ushr 16).toChar(); c[q++] = (b and 0xffff).toChar() }
        return c.concatToString()
    }

    fun samples(t: String): FloatArray {
        val d = FloatArray(t.length / 2)
        for (k in d.indices) d[k] = Float.fromBits((t[2 * k].code shl 16) or t[2 * k + 1].code)
        return d
    }
}
