package com.tideclock.messmachine

import androidx.compose.runtime.mutableStateMapOf
import com.tideclock.messmachine.engine.AutoPitch
import com.tideclock.messmachine.engine.Json
import com.tideclock.messmachine.engine.KeyFinder
import com.tideclock.messmachine.engine.Library
import com.tideclock.messmachine.platform.MainThread
import com.tideclock.messmachine.platform.Settings
import com.tideclock.messmachine.platform.Worker
import kotlin.math.round

/**
 * MM-P235 (Dec 24, Tyler: "somewhere that I can tell what key is being played in samples"): every sound's key where you
 * pick or edit one (Sounds, a pad's Sounds door, the Sample sheet).
 *
 * The built-in loops and your own sounds already carry a key measured when they were made (Library.Sound.mkey). The
 * gaps were the 180 hits and the other built-in one-shots (never measured: tools/LoopKeys.java only does loops), chops
 * of your own sounds and pack sounds. Those are measured here once, in the background, the first time they show, one at
 * a time on the worker: [KeyFinder.find] for a key, else a clear single note ([AutoPitch.detect], sure only) shown as
 * "note G". Drums are not measured. Kept on the phone (prefs "soundKeys": key to "C major", "note:G" or "" for nothing).
 */
class SoundKeys(
    private val lib: Library,
    private val bench: Bench,
    private val prefs: Settings,
    private val worker: Worker,
    private val main: MainThread,
) {
    /** Measured here: key to "C major", "note:G" or "". Compose reads it, so a line appears once it is measured. */
    private val found = mutableStateMapOf<String, String>()
    private val queue = ArrayDeque<String>()
    private val asked = HashSet<String>()
    private var running = false

    init {
        try { for (e in Json.map(Json.parse(prefs.getString("soundKeys", "{}") ?: "{}")).entries) found[e.key] = Json.str(e.value, "") } catch (_: Exception) {}
    }

    /** The key line for a sound ("C major / A minor", "note G"), or "" (none, or still being measured). Starts a measure. */
    fun label(key: String?): String {
        val k = known(key)
        if (k != null) return k
        if (key != null && wants(key) && asked.add(key)) { queue.addLast(key); next() }
        return ""
    }

    /** The line when it is known already, without measuring; null when it would need a measure. */
    fun known(key: String?): String? {
        if (key.isNullOrEmpty()) return ""
        val s = lib.sound(key) ?: return ""
        if (s.mkey.isNotEmpty()) return KeyFinder.both(s.mkey)
        val f = found[key] ?: return if (wants(key)) null else ""
        return show(f)
    }

    private fun show(f: String): String = if (f.startsWith("note:")) "note " + f.removePrefix("note:") else KeyFinder.both(f)

    /** Worth measuring: a sound with no key yet that is not a synth, drum or a loop the library already judged. */
    private fun wants(key: String): Boolean {
        if (key.startsWith("synth:") || key in found) return false
        val s = lib.sound(key) ?: return false
        if (s.mkey.isNotEmpty()) return false
        if (s.type in DRUMS) return false
        val own = s.cab == "mine"
        val b = if (own) bench.item(key) else null
        // the built-in loops were judged by tools/LoopKeys.java (song by song), your own sounds when they were made
        if (!own && s.bpm > 0 && !s.file.startsWith("/")) return false
        if (b != null && b.kind != "chop" && b.mkey != null) return false
        return true
    }

    private fun next() {
        if (running) return
        val key = queue.removeFirstOrNull() ?: return
        running = true
        val b = bench.item(key)
        worker.execute {
            val r = try {
                val smp = lib.get(key) ?: lib.load(key)
                if (smp == null) null else {
                    // a chop is a stretch of its sound
                    val st = if (b != null && b.kind == "chop") b.st else 0.0
                    val en = if (b != null && b.kind == "chop") b.en else 1.0
                    val a = (st.coerceIn(0.0, 1.0) * smp.data.size).toInt(); val z = (en.coerceIn(0.0, 1.0) * smp.data.size).toInt()
                    val part = if (a == 0 && z == smp.data.size) smp.data else smp.data.copyOfRange(a, maxOf(a, z))
                    val k = KeyFinder.find(part, smp.rate)
                    if (k.isNotEmpty()) k else {
                        val f = AutoPitch.detect(part, smp.rate, 0.0, 1.0)
                        if (f != null && f.sure && f.kind == "note") "note:" + KeyFinder.NAMES[((round(f.midi).toInt() % 12) + 12) % 12] else ""
                    }
                }
            } catch (_: Throwable) { null }
            main.post {
                running = false
                if (r != null) { found[key] = r; save() }
                next()
            }
        }
    }

    /** A sound left the Workbench: forget it. */
    fun forget(key: String) { if (found.remove(key) != null) save() }

    private fun save() {
        val m = LinkedHashMap<String, Any?>()
        for ((k, v) in found) m[k] = v
        prefs.edit().putString("soundKeys", Json.write(m)).apply()
    }

    companion object {
        /** Drum types: no key to find. */
        val DRUMS = setOf("kick", "snare", "hat", "perc")
    }
}
