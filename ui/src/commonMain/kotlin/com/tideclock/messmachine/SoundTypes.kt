package com.tideclock.messmachine

import androidx.compose.runtime.mutableStateMapOf
import com.tideclock.messmachine.engine.Json
import com.tideclock.messmachine.engine.Library
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.engine.TypeGuess
import com.tideclock.messmachine.platform.MainThread
import com.tideclock.messmachine.platform.Settings
import com.tideclock.messmachine.platform.Worker

/**
 * MM-P139 (Tyler's go, Dec 18): every sound shows its type icon (kick, snare, hat, bass and so on). Library sounds keep
 * the type they ship with. Your own sounds (mic takes, imports, resamples, pack sounds with no type) get a guess from
 * TypeGuess when they land, or the first time they show; one tap on the icon in Sounds (or the pad menu) puts it right.
 *
 * Kept on the phone as one small JSON map in the settings ("soundTypes": key to type, and which ones you set by hand),
 * not in the mess: the type belongs to the sound, wherever it is used. The Bench files and their twins on iPhone and
 * the web are not touched.
 */
class SoundTypes(
    private val lib: Library,
    private val prefs: Settings,
    private val worker: Worker,
    private val main: MainThread,
    private val changed: () -> Unit,
) {
    /** Guessed or hand-set types for sounds that did not come with one. Compose reads it, so icons appear when ready. */
    val types = mutableStateMapOf<String, String>()
    /** The keys whose type you picked yourself (a later guess never overwrites them). */
    private val byHand = HashSet<String>()
    private val pending = HashSet<String>()
    /** Keys already tried and not measurable (a missing file): not tried again this run. */
    private val failed = HashSet<String>()

    init {
        try {
            for (e in Json.map(Json.parse(prefs.getString("soundTypes", "{}") ?: "{}")).entries) {
                val m = Json.map(e.value)
                val t = Json.str(m["t"], "")
                if (t.isEmpty() || Library.TYPES.none { it[0] == t }) continue
                types[e.key] = t
                if (Json.bool(m["h"], false)) byHand.add(e.key)
            }
        } catch (_: Exception) {}
    }

    /** Put the kept types on the Library's sounds (at start, and after your own sounds are registered). */
    fun apply() {
        for ((k, t) in types) lib.sound(k)?.let { if (it.type.isEmpty() || it.cab == "mine") it.type = t }
    }

    /** True for a sound the app guessed (not one from the library, not one you set). */
    fun guessed(key: String): Boolean = key in types && key !in byHand

    /** Whether the type can be changed by hand: your own and pack sounds, never a library sound's set type. */
    fun canFix(key: String?): Boolean = !key.isNullOrEmpty() && !key.startsWith("synth:") && (key in types || lib.sound(key)?.let { it.cab == "mine" || it.file.startsWith("/") } == true)

    /**
     * The type to show for a sound, or "" while it is being guessed (or cannot be). Starts a guess for an own sound
     * with no type yet. Safe to call while composing.
     */
    fun typeOf(key: String?): String {
        if (key.isNullOrEmpty() || key.startsWith("synth:")) return if (key?.startsWith("synth:") == true) "keys" else ""
        val s = lib.sound(key)
        types[key]?.let { t -> if (s != null && s.type.isEmpty()) s.type = t; return t }
        if (s == null) return ""
        if (s.type.isNotEmpty()) return s.type
        if (key in failed || !pending.add(key)) return ""
        worker.execute {
            val t = try { (lib.get(key) ?: lib.load(key))?.let { TypeGuess.of(it) } } catch (_: Throwable) { null }
            main.post {
                pending.remove(key)
                if (t == null) failed.add(key) else if (key !in byHand) set(key, t, false)
            }
        }
        return ""
    }

    /** A sound just made (a take, an import, a resample): guess now, on this worker thread, while the sound is at hand. */
    fun guessNow(key: String, s: Sample) {
        val t = try { TypeGuess.of(s) } catch (_: Throwable) { return }
        main.post { if (key !in byHand) set(key, t, false) }
    }

    /** One tap put it right: this sound is [type] from now on. */
    fun fix(key: String, type: String) { if (Library.TYPES.any { it[0] == type }) set(key, type, true) }

    /** A sound left the Workbench: forget its type. */
    fun forget(key: String) { if (types.remove(key) != null) { byHand.remove(key); save() } }

    private fun set(key: String, t: String, hand: Boolean) {
        types[key] = t
        if (hand) byHand.add(key)
        lib.sound(key)?.type = t
        save()
        changed()
    }

    private fun save() {
        val m = LinkedHashMap<String, Any?>()
        for ((k, t) in types) m[k] = if (k in byHand) linkedMapOf<String, Any?>("t" to t, "h" to true) else linkedMapOf<String, Any?>("t" to t)
        prefs.edit().putString("soundTypes", Json.write(m)).apply()
    }

    companion object {
        /** The type's name for a menu ("Snares + claps"). */
        fun title(type: String): String = Library.TYPES.firstOrNull { it[0] == type }?.get(1) ?: "Other"
        /** The pixel icon for a type (Icons.kt "Type kick" and so on); null for none. */
        fun icon(type: String): String? = if (type.isEmpty()) null else "Type $type"

        /**
         * MM-P217 (Dec 23): the icon for one sound: its type's, made sharper by its name where a drawn instrument exists
         * (a clap is not a snare, a tom and a crash have their own), and a synth pad shows its synth's kind (Analog, FM,
         * Wavetable...), since "keys" said nothing. [synthKind] is the kind's name for a synth pad.
         */
        fun iconFor(type: String, key: String?, synthKind: String? = null): String? {
            if (synthKind != null) return synthKind
            val n = key.orEmpty().substringAfterLast('/').lowercase()
            return when {
                type == "snare" && "clap" in n -> "Clap"
                type == "perc" && "tom" in n -> "Tom"
                type == "perc" && "cowbell" in n -> "Cowbell"
                type == "hat" && ("crash" in n || "open" in n || "ride" in n || "cymbal" in n) -> "Open hat"
                else -> icon(type)
            }
        }
    }
}
