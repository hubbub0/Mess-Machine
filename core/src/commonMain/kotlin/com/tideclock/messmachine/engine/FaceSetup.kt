package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic

/**
 * MM-P181 (Dec 22, Tyler: "skins are templates: each skin saves its own mapping of sounds"): the Face's setup in a mess.
 * [skin] is the face on screen ("" is the first one, Classic); [maps] holds, for each skin, what each part of that face
 * plays: a part id ("cheek-r", "teeth-up", "eye-l") to "pad:N" (whatever sits on pad N, 0 based) or a sound key (the
 * pad holding that sound). A part with no entry plays its own sound. Saved as "face" only when something is set.
 */
class FaceSetup {
    @JvmField var skin: String = ""
    @JvmField val maps: MutableMap<String, MutableMap<String, String>> = LinkedHashMap()

    fun isDefault(): Boolean = skin.isEmpty() && maps.values.all { it.isEmpty() }

    /** What [part] plays on [skin], or null for its own sound. */
    fun get(skin: String, part: String): String? = maps[skin]?.get(part)

    fun put(skin: String, part: String, v: String?) {
        if (v == null) { maps[skin]?.remove(part); if (maps[skin]?.isEmpty() == true) maps.remove(skin); return }
        maps.getOrPut(skin) { LinkedHashMap() }[part] = v
    }

    fun toMap(): Map<String, Any?> {
        val o = LinkedHashMap<String, Any?>()
        if (skin.isNotEmpty()) o["skin"] = skin
        val m = LinkedHashMap<String, Any?>()
        for ((k, v) in maps) if (v.isNotEmpty()) m[k] = LinkedHashMap<String, Any?>(v)
        if (m.isNotEmpty()) o["maps"] = m
        return o
    }

    companion object {
        const val MAX_NAME = 24
        const val MAX_SKINS = 16
        const val MAX_PARTS = 64
        const val MAX_VALUE = 200

        /** The pad a "pad:N" value names (0..63), or -1 when it is a sound key or broken. */
        @JvmStatic
        fun padIn(v: String?): Int {
            if (v == null || !v.startsWith("pad:")) return -1
            val n = v.substring(4).toIntOrNull() ?: return -1
            return if (n in 0 until Project.NPADS) n else -1
        }

        /** Reads "face": names and values cut to their limits, anything not a string skipped. */
        @JvmStatic
        fun fromMap(q: Map<String, Any?>): FaceSetup {
            val f = FaceSetup()
            f.skin = Json.str(q["skin"], "").trim().take(MAX_NAME)
            for ((sk, pm) in Json.map(q["maps"])) {
                if (f.maps.size >= MAX_SKINS) break
                val name = sk.trim().take(MAX_NAME)
                if (pm !is Map<*, *>) continue
                val out = LinkedHashMap<String, String>()
                for ((part, v) in pm) {
                    if (out.size >= MAX_PARTS) break
                    if (part !is String || v !is String || part.isEmpty() || v.isEmpty() || v.length > MAX_VALUE) continue
                    out[part.take(MAX_NAME)] = v
                }
                if (out.isNotEmpty()) f.maps[name] = out
            }
            return f
        }
    }
}
