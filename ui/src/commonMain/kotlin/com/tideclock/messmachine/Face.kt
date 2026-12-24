package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.FaceSetup
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.SoundEdit
import com.tideclock.messmachine.engine.Synth
import com.tideclock.messmachine.engine.Theory
import com.tideclock.messmachine.platform.MainThread
import com.tideclock.messmachine.platform.Settings

/**
 * MM-P143 (Dec 19): the Face, a playing surface picked where the Play tab offers Pads or My Desk, and MM-P142's Teeth
 * switch for the Padiano. Everything it plays goes through parts the app already has: the drums are pad hits, the teeth
 * and eyes synth notes in key, the brows the master Mud filter and the Echo throw, the mustache the pitch bend, so Rec
 * records the face like any pad. Its sounds sit on free pads (bank 4 first, never bank 1), placed the first time the
 * face shows in a mess. AppState owns one of these (state.face); the screen is ui/FaceScreen.kt.
 */
class FaceState(private val app: AppState, private val prefs: Settings, private val main: MainThread) {

    /** A feature that plays a sound: its name, what it starts as, and how that sound is made. */
    class Sound(val id: String, val name: String, val start: String, val sample: String? = null, val reverse: Boolean = false, val synth: (() -> Synth.Patch)? = null, val pad: Int = -1)

    companion object {
        private fun preset(kind: Synth.Kind, name: String, as_: String, tweak: Synth.Patch.() -> Unit = {}): () -> Synth.Patch = {
            (kind.presets.firstOrNull { it.name == name } ?: kind.presets.first()).copy().also { it.name = as_; it.tweak() }
        }
        val SOUNDS = listOf(
            Sound("teeth-up", "Upper teeth", "E Piano", synth = preset(Synth.FM, "E piano", "E Piano")),
            Sound("teeth-low", "Lower teeth", "Analog bass", synth = preset(Synth.ANALOG, "Mono bass", "Analog bass")),
            // Tyler (Dec 22, finger drumming): the kick on the RIGHT cheek playing pad 1's sound (the usual kick pad), the
            // hi-hat on the LEFT cheek playing pad 3's (the starter bank's hat), the snare on the nose tip (pad 4, the
            // starter snare). The other two drums moved to the nostrils: the clap left, the deep Sub Drop right, under the
            // kick hand. A part whose pad is empty falls back to its own sample, put on a free pad as before; the sounds
            // an older mess already placed are found again by their sample under the new parts
            Sound("cheek-l", "Left cheek", "Lid Hat", "samples/pot-lid-hat.wav", pad = 2),
            Sound("cheek-r", "Right cheek", "Basement Kick", "samples/basement-kick.wav", pad = 0),
            Sound("nostril-l", "Left nostril", "Wet Clap", "samples/wet-clap.wav"),
            Sound("nostril-r", "Right nostril", "Sub Drop", "samples/sub-drop.wav"),
            Sound("nose", "Nose tip", "Garage Snare", "samples/bw-snare.wav", pad = 3),
            Sound("eye-l", "Left eye", "Vowel Pad", synth = preset(Synth.WAVE, "Vowel pad", "Vowel Pad")),
            Sound("eye-r", "Right eye", "FM lead", synth = preset(Synth.FM, "Brass", "FM lead") { set("mode", 1.0); set("glide", .05); set("lpitch", .04); set("lrate", 5.5) }),
            Sound("hair-0", "Hair strand 1", "Crash", "samples/trash-can-crash.wav"),
            // Review fix (Dec 19): not Servo Whine, the sound Tyler cut ("Servo one needs to go"). The library has no riser, so
            // the Hydraulic Sigh played backwards rises into the hit
            Sound("hair-1", "Hair strand 2", "Riser", "samples/hydraulic-sigh.wav", reverse = true),
            Sound("hair-2", "Hair strand 3", "Reverse cymbal", "samples/bw-cymbal-wash.wav", reverse = true),
            Sound("hair-3", "Hair strand 4", "Laser", "samples/laser-zap.wav"),
            Sound("hair-4", "Hair strand 5", "Vocal chop", "samples/bw-voice-ish.wav"),
        )
        fun sound(id: String): Sound? = SOUNDS.firstOrNull { it.id == id }

        const val TOOTH_ID = 70000
        const val EYE_ID = 75000
        const val STRUM_ID = 80000
        const val EAR_ID = 85000
        const val HIT_ID = 60000
        /** A one-second hold on a sound feature opens its sound picker (Tyler's card: "holding any feature for a second"). */
        const val HOLD_MS = 1000L
        /** How far each eye's octave goes, down and up (Tyler, Dec 19: "octave shifting for the eyes"). */
        const val EYE_OCT_MAX = 2

        /**
         * Tyler's Dec 19 swap, for sounds picked by a hold before it: a pick follows its drum to the drum's new part.
         * What the left cheek played (the kick) goes to the left nostril, the left nostril's (the snare) to the nose tip,
         * and the nose tip's (the hat) to the left cheek. Every other part keeps its pick.
         */
        fun swapPicks(old: Map<String, String>): Map<String, String> = movePicks(old, mapOf("cheek-l" to "nostril-l", "nostril-l" to "nose", "nose" to "cheek-l"))

        /**
         * Tyler's Dec 22 drum layout, for picks made before it: each pick follows its drum. The left nostril's kick goes to
         * the right cheek, the right cheek's Sub Drop to the right nostril, the right nostril's clap to the left nostril.
         * The left cheek (hat) and the nose tip (snare) keep theirs.
         */
        fun swapPicks1222(old: Map<String, String>): Map<String, String> = movePicks(old, mapOf("nostril-l" to "cheek-r", "cheek-r" to "nostril-r", "nostril-r" to "nostril-l"))

        private fun movePicks(old: Map<String, String>, moved: Map<String, String>): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for ((k, v) in old) out[moved[k] ?: k] = v
            return out
        }

        /** MM-P181: the skins, in the order the Skin picker shows them. "" is the first face (Classic). */
        val SKINS = listOf("" to "Classic", "shed" to "Shed Head", "runny" to "Runny", "door" to "Door Mouth", "root" to "Root Egg")
        fun skinName(id: String): String = SKINS.firstOrNull { it.first == id }?.second ?: "Classic"
        /** The parts that play a sound of their own (what edit mode and a one-second hold can change). */
        val SOUND_PARTS: List<String> get() = SOUNDS.map { it.id }
    }

    /* ---------- which surface the Play tab shows, and the Padiano's Teeth look ---------- */

    /** The Play tab shows the Face (instead of the pads). Picked in Settings beside Pads and My Desk. */
    var on by mutableStateOf(prefs.getBoolean("playFace", false))
        private set
    /** Settings' pick: the Play tab starts on the Face. [on] can differ for now (the Face key, the Face's Pads key). */
    var saved by mutableStateOf(on)
        private set
    /** Settings, Play tab shows: picks the Face (or not) and keeps it on the phone. */
    fun pick(v: Boolean) {
        saved = v; prefs.edit().putBoolean("playFace", v).apply()
        show(v)
    }
    /**
     * Dec 19 review: the Face key under the pads and the Face's Pads key switch for now, leaving Settings' pick alone
     * (the Face key had changed what the Play tab starts on).
     */
    fun show(v: Boolean) {
        on = v
        if (!v) letGoAll()
        app.notes.trail("play face ${if (v) "on" else "off"}")
    }

    /** MM-P142: the Padiano drawn as teeth. Off by default, kept on the phone. */
    var teeth by mutableStateOf(prefs.getBoolean("padTeeth", false))
        private set
    fun switchTeeth(v: Boolean = !teeth) { teeth = v; prefs.edit().putBoolean("padTeeth", v).apply(); app.notes.trail("padiano teeth ${if (v) "on" else "off"}") }

    /* ---------- holds: the silver fillings (per tooth row, off) and the eye gadgets (per eye, on) ---------- */

    val rowHold = arrayOf(mutableStateOf(prefs.getBoolean("faceHoldUp", false)), mutableStateOf(prefs.getBoolean("faceHoldLow", false)))
    val eyeHold = arrayOf(mutableStateOf(prefs.getBoolean("faceHoldEyeL", true)), mutableStateOf(prefs.getBoolean("faceHoldEyeR", true)))

    fun toggleRowHold(row: Int) {
        val v = !rowHold[row].value
        rowHold[row].value = v
        prefs.edit().putBoolean(if (row == 0) "faceHoldUp" else "faceHoldLow", v).apply()
        if (!v) for (id in latchedTeeth.filter { (it - TOOTH_ID) / 100 == row }) { app.engine.unlatch(id); latchedTeeth.remove(id) }
        app.notes.trail("face ${if (row == 0) "upper" else "lower"} teeth hold ${if (v) "on" else "off"}")
        wake()
    }

    /** Both tooth rows held (the dock's Hold key shows this while the Face is up). */
    val teethHeld: Boolean get() = rowHold[0].value && rowHold[1].value

    /** The dock's Hold on the Face: both silver fillings at once (Tyler: "a hold on all of your melodics"). */
    fun holdTeeth() { val v = !teethHeld; for (r in 0..1) if (rowHold[r].value != v) toggleRowHold(r) }

    fun toggleEyeHold(e: Int) {
        val v = !eyeHold[e].value
        eyeHold[e].value = v
        prefs.edit().putBoolean(if (e == 0) "faceHoldEyeL" else "faceHoldEyeR", v).apply()
        if (!v && eyeSounding[e] && !eyeTouched[e]) eyeStop(e)
        app.notes.trail("face ${if (e == 0) "left" else "right"} eye hold ${if (v) "on" else "off"}")
        wake()
    }

    /* ---------- the sounds, and the pads they sit on ---------- */

    /**
     * Sounds picked by a one-second hold before Dec 22, by feature, kept on the phone (a sound key). Since MM-P181 each
     * mess keeps its own mapping per skin (Project.face); these still play on the Classic face of a mess that has no
     * Classic mapping yet, and are copied into the mess the first time one of its parts is changed.
     */
    val picks = mutableStateMapOf<String, String>().also { m ->
        for (part in (prefs.getString("facePicks", "") ?: "").split("\u0001")) { val i = part.indexOf('='); if (i > 0) m[part.substring(0, i)] = part.substring(i + 1) }
    }
    private fun savePicks() { prefs.edit().putString("facePicks", picks.entries.joinToString("\u0001") { "${it.key}=${it.value}" }).apply() }

    init {
        // Tyler's Dec 19 swap (hat to the left cheek, snare to the nose tip, kick to the left nostril): picks made before
        // it move with their drum, once
        if (!prefs.getBoolean("faceSwap1219", false)) {
            if (picks.isNotEmpty()) { val m = swapPicks(picks.toMap()); picks.clear(); picks.putAll(m); savePicks() }
            prefs.edit().putBoolean("faceSwap1219", true).apply()
        }
        // and Tyler's Dec 22 layout (kick to the right cheek, Sub Drop to the right nostril, clap to the left nostril)
        if (!prefs.getBoolean("faceSwap1222", false)) {
            if (picks.isNotEmpty()) { val m = swapPicks1222(picks.toMap()); picks.clear(); picks.putAll(m); savePicks() }
            prefs.edit().putBoolean("faceSwap1222", true).apply()
        }
    }

    /** The feature whose sound picker is open (a one-second hold on it, or a tap in edit mode), or null. */
    var picking by mutableStateOf<String?>(null)

    /* ---------- MM-P181: skins, each a template with its own mapping, and the edit mode ---------- */

    /** The skin on screen, from the mess ("" = Classic). */
    val skin: String get() { @Suppress("UNUSED_VARIABLE") val v = app.version; return app.project.face.skin.takeIf { id -> SKINS.any { it.first == id } } ?: "" }

    /** Wears another skin: its own mapping comes with it. Saved in the mess (and undoable). */
    fun pickSkin(id: String) {
        if (id == skin || SKINS.none { it.first == id }) return
        letGoAll()
        app.edit { face.skin = id }
        app.notes.trail("face skin ${id.ifEmpty { "classic" }}")
        ensure()
        wake(4000)
    }

    /** Edit mode (the Face's Edit key): a tap on any part opens its sound picker instead of playing it. */
    var editing by mutableStateOf(false)
        private set
    fun switchEdit(v: Boolean = !editing) { editing = v; if (v) letGoAll(); picking = null; app.notes.trail("face edit ${if (v) "on" else "off"}"); wake(4000) }

    /** What a part is set to play on the skin on screen: "pad:N", a sound key, or null for its own sound. */
    fun binding(id: String): String? {
        val f = app.project.face
        f.get(skin, id)?.let { return it }
        // a mess from before Dec 22: the phone's old picks still play on the Classic face
        if (skin.isEmpty() && f.maps[""].isNullOrEmpty()) picks[id]?.let { return it }
        return null
    }

    /** Before the first change to the Classic face of a mess, the phone's old picks move into the mess. */
    private fun Project.adoptPicks() {
        if (face.skin.isNotEmpty() || !face.maps[""].isNullOrEmpty() || picks.isEmpty()) return
        for ((k, v) in picks) if (sound(k) != null) face.put("", k, v)
    }

    /** Pads a skin's mapping names (kept free when the face places its own sounds). */
    private fun boundPads(): Set<Int> = app.project.face.maps.values.flatMap { m -> m.values.map { FaceSetup.padIn(it) } }.filter { it >= 0 }.toSet()

    private fun slot(k: String): Int { if (k.isEmpty()) return -1; for (i in 0 until Project.NPADS) if (app.project.kit[i] == k) return i; return -1 }

    /** The pad a feature plays right now, or -1 when its sound is not on a pad in this mess. */
    fun padOf(id: String): Int {
        val kit = app.project.kit
        binding(id)?.let { b ->
            val bp = FaceSetup.padIn(b)
            if (bp >= 0) { if (kit[bp].isNotEmpty()) return bp } else { val p = slot(b); if (p >= 0) return p }
        }
        val s = sound(id) ?: return -1
        // Tyler's Dec 22 drums: the kick, hat and snare play pads 1, 3 and 4 while those pads hold a sound
        if (s.pad >= 0 && kit[s.pad].isNotEmpty()) return s.pad
        if (s.sample != null) return slot(s.sample)
        for (i in 0 until Project.NPADS) { val k = kit[i]; if (Project.isSynth(k) && app.project.synths[k]?.name == s.start) return i }
        return -1
    }

    /** The name of what a feature plays now. */
    fun soundName(id: String): String {
        val p = padOf(id)
        return if (p >= 0) app.shortOf(app.project.kit[p]).ifEmpty { app.lib.titleOf(app.project.kit[p]) } else sound(id)?.start.orEmpty()
    }

    private var warned = false

    /** Puts every face sound that is missing from the mess on a free pad (bank 4 first, never bank 1), in one change. */
    fun ensure() {
        libraryClosed()
        val missing = SOUNDS.filter { padOf(it.id) < 0 && (it.sample == null || app.lib.has(it.sample)) }
        if (missing.isEmpty()) return
        val bound = boundPads()
        val free = (Project.NPADS - 1 downTo Project.BANK).filter { app.project.kit[it].isEmpty() && it != earPadNow && it !in bound }.toMutableList()
        val plan = ArrayList<Pair<Int, Sound>>()
        for (s in missing) { val pad = free.removeFirstOrNull() ?: break; plan.add(pad to s) }
        if (plan.size < missing.size && !warned) {
            warned = true
            app.say("The Face needs ${missing.size - plan.size} more free pads for its sounds. Clear a few pads in bank 4.")
        }
        if (plan.isEmpty()) return
        for ((pad, _) in plan) app.sync?.hint(com.tideclock.messmachine.cloud.Ops.padPut(pad))
        app.edit {
            for ((pad, s) in plan) {
                if (s.sample != null) {
                    kit[pad] = s.sample
                    if (s.reverse && !edits.containsKey(s.sample)) setEdit(s.sample, SoundEdit().also { it.rev = true })
                } else {
                    val key = newSynthKey()
                    synths[key] = s.synth!!()
                    kit[pad] = key
                }
            }
        }
        app.notes.trail("face placed ${plan.size} sounds on pads ${plan.joinToString(",") { "${it.first + 1}" }}")
    }

    /** The picker (a one-second hold, or a tap in edit mode): this part plays whatever sits on that pad, on this skin. */
    fun pickSound(id: String, pad: Int) {
        val k = app.project.kit.getOrNull(pad).orEmpty()
        if (k.isEmpty()) return
        val sk = skin
        app.edit { adoptPicks(); face.put(sk, id, "pad:$pad") }
        picking = null
        app.notes.trail("face ${sk.ifEmpty { "classic" }} $id plays pad ${pad + 1}")
        app.say("${partName(id)} plays pad ${pad + 1} (${app.shortOf(k).ifEmpty { app.lib.titleOf(k) }}) now.")
    }

    /**
     * The picker's Library key: the part gets the first free pad (bank 4 first, never bank 1) and the library opens to
     * fill it. Left empty, the part keeps playing its own sound.
     */
    fun pickFromLibrary(id: String) {
        val bound = boundPads()
        val pad = (Project.NPADS - 1 downTo Project.BANK).firstOrNull { app.project.kit[it].isEmpty() && it != earPadNow && it !in bound }
        if (pad == null) { app.say("No free pad for a sound from Sounds. Clear a pad in bank 4, or pick one of your pads."); return }
        val sk = skin
        app.edit { adoptPicks(); face.put(sk, id, "pad:$pad") }
        picking = null
        app.notes.trail("face ${sk.ifEmpty { "classic" }} $id library onto pad ${pad + 1}")
        libWait = Triple(sk, id, pad)
        app.overlay = com.tideclock.messmachine.Overlay.Picker(pad)
    }

    /** Fix list D5: the library pick waiting to land (skin, part, pad), or null. */
    private var libWait: Triple<String, String, Int>? = null

    /**
     * Fix list D5: once the library is closed, a pick that never landed lets its pad go: the binding is dropped (not an
     * Undo step of its own), so the empty pad is free again for later picks and the skin is not marked "(your sounds)".
     */
    fun libraryClosed() {
        val w = libWait ?: return
        if (app.overlay is com.tideclock.messmachine.Overlay.Picker) return
        libWait = null
        val (sk, id, pad) = w
        if (app.project.kit.getOrNull(pad).isNullOrEmpty() && app.project.face.get(sk, id) == "pad:$pad") {
            app.view { face.put(sk, id, null) }
            app.notes.trail("face library closed with pad ${pad + 1} empty: ${sk.ifEmpty { "classic" }} $id keeps its own sound")
        }
    }

    /** Back to the sound the part started with, on this skin. */
    fun resetSound(id: String) {
        val sk = skin
        if (binding(id) != null) app.edit { adoptPicks(); face.put(sk, id, null) }
        picking = null
        ensure()
    }

    /** A part's name on the skin on screen (the beard is cables, drool, a tongue or roots on the other faces). */
    fun partName(id: String): String {
        if (id == "beard") return when (skin) { "shed" -> "Cables"; "runny" -> "Drool"; "door" -> "Tongue"; "root" -> "Roots"; else -> "Beard" }
        return sound(id)?.name ?: id
    }

    /* ---------- what the face shows as it plays (read by the drawing) ---------- */

    /** When each feature last played (app.nanoTime), for the blush, the flare, a strand's sway. */
    val hitAt = mutableStateMapOf<String, Long>()
    /** Bumped on every touch; the screen's frame clock runs for a moment after each bump. */
    var wakeN by mutableIntStateOf(0)
        private set
    var awakeUntil = 0L
        private set
    // MM-P200 (Dec 23): in the big test the wake is cut to a tenth (at most 120 ms). The frame clock runs on the wall clock
    // here, so every touch cost the test about a second of redrawing (4 s for Edit): 430 of the big test's 966 s.
    fun wake(ms: Long = 900) { val w = if (com.tideclock.messmachine.ui.UiFlags.testing) minOf(ms / 10, 120L) else ms; awakeUntil = maxOf(awakeUntil, app.nanoTime() + w * 1_000_000L); wakeN++ }

    /** Where the last finger touched, as a fraction of the face (the pupils look there). */
    var lookX by mutableFloatStateOf(.5f)
    var lookY by mutableFloatStateOf(.4f)
    /** Teeth under a finger now (row * 100 + tooth), and teeth held by a filling. */
    val teethDown = mutableStateListOf<Int>()
    val latchedTeeth = mutableStateListOf<Int>()
    /** Each eye's pupil, -1..1 across and up and down, and whether its voice sounds. */
    val pupil = arrayOf(mutableStateOf(0f to 0f), mutableStateOf(0f to 0f))
    private val eyeSounding = BooleanArray(2)
    private val eyeTouched = BooleanArray(2)
    private val eyeBase = IntArray(2)
    val eyeOn = arrayOf(mutableStateOf(false), mutableStateOf(false))
    /** The mustache's middle: the bend, -1..1. The halves: an octave down or up while pressed. */
    var bend by mutableFloatStateOf(0f)
        private set
    val octHeld = arrayOf(mutableStateOf(false), mutableStateOf(false))
    /** The brows: how far up each one is, 0 (down) to 1 (up); null when nobody holds it. */
    val brow = arrayOf(mutableStateOf<Float?>(null), mutableStateOf<Float?>(null))
    /** The beard tier last strummed and when. */
    var strumTier by mutableIntStateOf(-1)

    /* ---------- playing ---------- */

    private var hitSeq = 0

    /** A drum or one-shot feature: a pad hit, like a finger on the pad. Returns the engine id for the lift. */
    fun hit(id: String): Int {
        val pad = padOf(id)
        if (pad < 0) { ensure(); return -1 }
        val eid = HIT_ID + (hitSeq++ % 4000)
        app.engine.down(eid, pad, intArrayOf(0), false, false, -1f)
        hitAt[id] = app.nanoTime()
        wake()
        return eid
    }
    fun lift(eid: Int) { if (eid >= 0) app.engine.up(eid) }

    /** One note per note of the key from the root up (an octave and its top root), at most nine. */
    fun teethNotes(): IntArray {
        val sc = Theory.scale(app.project.scale)
        val base = Theory.rootBase(app.project.root)
        val n = minOf(sc.size + 1, 9)
        return IntArray(n) { i -> if (i < sc.size) base + sc[i] else base + 12 }
    }

    private fun octave(): Int = (if (octHeld[1].value) 12 else 0) - (if (octHeld[0].value) 12 else 0)

    /** The last tooth played on the upper row (the beard strums its chord). */
    private var lastUpper = Int.MIN_VALUE
    private val swallow = HashSet<Int>()

    fun toothDown(row: Int, i: Int) {
        val notes = teethNotes()
        if (i !in notes.indices) return
        val pad = padOf(if (row == 0) "teeth-up" else "teeth-low")
        if (pad < 0) { ensure(); return }
        val id = TOOTH_ID + row * 100 + i
        val p = notes[i] + octave()
        if (row == 0) lastUpper = p
        teethDown.add(row * 100 + i)
        hitAt["tooth${row * 100 + i}"] = app.nanoTime()
        if (id in latchedTeeth) { latchedTeeth.remove(id); app.engine.unlatch(id); swallow.add(id); wake(); return }
        val hold = rowHold[row].value
        if (hold) latchedTeeth.add(id)
        app.engine.down(id, pad, intArrayOf(p), true, hold, -1f)
        app.notes.trail("face tooth ${if (row == 0) "up" else "low"} ${Theory.noteName(p)}")
        wake()
    }

    fun toothUp(row: Int, i: Int) {
        teethDown.remove(row * 100 + i)
        val id = TOOTH_ID + row * 100 + i
        if (swallow.remove(id)) return
        if (id !in latchedTeeth) app.engine.up(id)
        wake()
    }

    /** Each eye's octave, -2 to +2: tap its upper eyelid for up, its eye bag for down. Kept on the phone. */
    val eyeOct = arrayOf(mutableIntStateOf(prefs.getInt("faceEyeOctL", 0)), mutableIntStateOf(prefs.getInt("faceEyeOctR", 0)))

    /** Moves an eye an octave up (d = 1) or down (-1), at most two each way; a sounding eye moves at once. */
    fun eyeOctave(e: Int, d: Int) {
        val was = eyeOct[e].intValue
        val v = (was + d).coerceIn(-EYE_OCT_MAX, EYE_OCT_MAX)
        hitAt[if (d > 0) "lidUp$e" else "lidLow$e"] = app.nanoTime()
        wake()
        if (v == was) return
        eyeOct[e].intValue = v
        prefs.edit().putInt(if (e == 0) "faceEyeOctL" else "faceEyeOctR", v).apply()
        if (eyeSounding[e] && eyeNote[e] != Int.MIN_VALUE) {
            val p = eyeNote[e] + 12 * (v - was)
            app.engine.noteMod(EYE_ID + e, (p - eyeBase[e]).toFloat(), 1f)
            eyeNote[e] = p
        }
        app.notes.trail("face eye ${if (e == 0) "left" else "right"} octave ${if (v > 0) "+" else ""}$v")
    }

    /** The notes an eye can land on: every note of the key over one octave, root to root (review fix: two octaves was about 3.7 dp a note). */
    fun eyeNotes(): List<Int> {
        val P = app.project
        val base = Theory.rootBase(P.root)
        return (base..base + 12).filter { P.scale == "Chromatic" || Theory.inScale(it, P.scale, P.root) }
    }

    /** The note an eye plays at this height (y 0 = top of the eye, 1 = bottom): always a note of the key. */
    fun eyePitch(y: Float): Int { val ns = eyeNotes(); return ns[((1f - y.coerceIn(0f, 1f)) * (ns.size - 1) + .5f).toInt().coerceIn(0, ns.size - 1)] }
    /** What each eye plays now (for the test and the drawing). */
    val eyeNote = IntArray(2) { Int.MIN_VALUE }

    /** A finger on an eye: x is the eye's filter (left muffles), y its pitch, snapped to the key. */
    fun eyeMove(e: Int, x: Float, y: Float, down: Boolean) {
        val pad = padOf(if (e == 0) "eye-l" else "eye-r")
        if (pad < 0) { if (down) ensure(); return }
        pupil[e].value = (x * 2f - 1f).coerceIn(-1f, 1f) to (y * 2f - 1f).coerceIn(-1f, 1f)
        val p = eyePitch(y) + 12 * eyeOct[e].intValue
        val id = EYE_ID + e
        eyeTouched[e] = true
        if (!eyeSounding[e]) {
            eyeBase[e] = p
            app.engine.down(id, pad, intArrayOf(p), true, eyeHold[e].value, -1f)
            eyeSounding[e] = true; eyeOn[e].value = true
            app.notes.trail("face eye ${if (e == 0) "left" else "right"} ${Theory.noteName(p)}")
        } else if (p != eyeNote[e]) app.engine.noteMod(id, (p - eyeBase[e]).toFloat(), 1f)
        eyeNote[e] = p
        app.engine.padFilter(pad, .08f + .92f * x.coerceIn(0f, 1f), .3f, true)
        wake()
    }

    fun eyeLift(e: Int) {
        eyeTouched[e] = false
        if (!eyeHold[e].value) eyeStop(e) else wake()
    }

    /** The eye sounds on its own, held after the finger left (a quick tap on it then stops it). */
    fun eyeHeldOn(e: Int): Boolean = eyeSounding[e] && eyeHold[e].value && !eyeTouched[e]

    /** Review fix (Dec 19): a quick tap on a held, sounding eye stops it, and its lid snaps shut for a moment. */
    fun eyeTapStop(e: Int) {
        eyeTouched[e] = false
        eyeStop(e)
        blink(e)
        app.notes.trail("face eye ${if (e == 0) "left" else "right"} stopped by a tap")
    }

    /** Shuts an eye's lid for 0.15 s (both eyes when e is -1): the tap that stops it, or the random blink. */
    fun blink(e: Int = -1) {
        val now = app.nanoTime()
        if (e != 1) hitAt["blink0"] = now
        if (e != 0) hitAt["blink1"] = now
        wake(300)
    }

    private fun eyeStop(e: Int) {
        val pad = padOf(if (e == 0) "eye-l" else "eye-r")
        val id = EYE_ID + e
        if (eyeSounding[e]) { app.engine.up(id); app.engine.unlatch(id) }
        if (pad >= 0) app.engine.padFilter(pad, 1f, 0f, false)
        eyeSounding[e] = false; eyeOn[e].value = false; eyeNote[e] = Int.MIN_VALUE
        pupil[e].value = 0f to 0f
        wake()
    }

    fun octave(side: Int, held: Boolean) { octHeld[side].value = held; wake() }

    /** The mustache's middle: v -1..1 bends both tooth rows by the pitch wheel's range; let go and it springs back. */
    fun bendTo(v: Float, on: Boolean) {
        bend = if (on) v.coerceIn(-1f, 1f) else 0f
        for (id in listOf("teeth-up", "teeth-low")) {
            val pad = padOf(id); if (pad < 0) continue
            if (on) app.engine.mod(pad, Engine.T_PITCH, app.forcedBend(bend * app.wheelRange, app.wheelRange)) else app.engine.release(pad, Engine.T_PITCH)
        }
        wake()
    }

    /** Left brow: the whole mix's Mud filter, down muffles and up opens. Right brow: an echo throw, as much as it is raised. */
    fun browTo(side: Int, v: Float?) {
        val was = brow[side].value
        brow[side].value = v
        if (side == 0) {
            if (v != null) app.xy(.04f + .96f * v.coerceIn(0f, 1f), .85f, true) else app.xy(0f, 0f, false)
        } else {
            val amt = if (v == null) 0f else ((v - .45f) / .55f).coerceIn(0f, 1f)
            if (v != null && was == null) app.fxPress("echo", true, amt.coerceAtLeast(.01f))
            else if (v != null) app.fxSlide("echo", amt.coerceAtLeast(.01f))
            else if (was != null) app.fxPress("echo", false)
        }
        wake()
    }

    /** The beard: crossing tier k plays the k-th note of the chord on the upper teeth's sound, like a strummed string. */
    fun strum(k: Int) {
        val pad = padOf("teeth-up")
        if (pad < 0) return
        val root = if (lastUpper != Int.MIN_VALUE) lastUpper else teethNotes()[0]
        val c = app.chordFor(root).let { if (it.size > 1) it else Theory.chordOf(root, 0, "triad", app.project.scale, app.project.root) }
        val p = c[k % c.size] + 12 * (k / c.size)
        app.engine.down(STRUM_ID + k, pad, intArrayOf(p), true, false, .75f)
        strumTier = k
        hitAt["beard"] = app.nanoTime()
        wake()
    }
    fun strumLetGo() { for (k in 0 until 8) app.engine.up(STRUM_ID + k) }

    /* ---------- the loop playing back: recorded hits move the face too (review fix, Dec 19) ---------- */

    /**
     * Called on each new step while the loop plays: each recorded drum moves its own part (the hat blushes the left
     * cheek, the kicks flare the left nostril and blush the right cheek, the clap flares the right nostril, the snare
     * squashes the nose), a strand sways, and a recorded note on a tooth row sinks that tooth.
     */
    fun onStep(pat: Int, st: Int) {
        if (st < 0) return
        val P = app.project
        val pt = P.pats.getOrNull(pat) ?: return
        val now = app.nanoTime()
        var any = false
        for (s in SOUNDS) {
            if (s.synth != null) continue
            val pad = padOf(s.id); if (pad < 0) continue
            if (pt.step(P.kit[pad], st)) { hitAt[s.id] = now; any = true }
        }
        val notes = teethNotes()
        for (row in 0..1) {
            val pad = padOf(if (row == 0) "teeth-up" else "teeth-low"); if (pad < 0) continue
            val ns = pt.notes[P.kit[pad]] ?: continue
            for (n in ns) {
                if (n.s != st) continue
                // the tooth with the same note name, or the nearest one when the note is out of the key
                var best = 0; var bd = 99
                for ((i, t) in notes.withIndex()) { val d = Theory.pcOf(n.p - t).let { minOf(it, 12 - it) }; if (d < bd) { bd = d; best = i } }
                hitAt["ptooth${row * 100 + best}"] = now; any = true
            }
        }
        if (any) wake(400)
    }

    /* ---------- the ears: hold the left to record up to 5 s, the right plays it back, a slide repitches it ---------- */

    private var earKey: String = prefs.getString("faceEar", "") ?: ""
    /** The pad the left ear is recording onto (or waiting to), -1 when none. */
    var earPadNow = -1
        private set
    private var earBefore = ""
    private var bankBefore = 0
    private var earStarted = 0L

    fun earPad(): Int = slot(earKey)
    fun earRecording(): Boolean = app.micOn && earPadNow >= 0 && app.micPad == earPadNow

    fun earDown() {
        if (app.micOn) { app.stopAnyTake(); return }
        val pad = earPad().takeIf { it >= 0 } ?: (Project.NPADS - 1 downTo Project.BANK).firstOrNull { app.project.kit[it].isEmpty() }
        if (pad == null) { app.say("The left ear needs one free pad to record onto. Clear a pad in bank 4."); return }
        earPadNow = pad
        earBefore = app.project.kit[pad]
        bankBefore = app.bank
        earStarted = 0L
        app.notes.trail("face ear records onto pad ${pad + 1}")
        app.askRecord(pad)
        main.postDelayed(::earWatch, 200)
        wake()
    }

    fun earUp() { if (earRecording()) app.bench.stopMic() }

    /** While the take runs: stop it at 5 s (the mic may have been asked for first). When it lands, the right ear has it. */
    private fun earWatch() {
        val pad = earPadNow
        if (pad < 0) return
        if (earRecording()) {
            val now = app.nowMillis()
            if (earStarted == 0L) earStarted = now
            if (now - earStarted >= 5000) app.bench.stopMic()
            main.postDelayed(::earWatch, 200); wake(400); return
        }
        val k = app.project.kit[pad]
        if (k.isNotEmpty() && k != earBefore) {
            earKey = k; prefs.edit().putString("faceEar", k).apply()
            app.bank = bankBefore
            earPadNow = -1
            hitAt["ear-l"] = app.nanoTime(); wake()
            return
        }
        // still asking for the mic or saving the take: look again, for up to half a minute
        if (app.askMicFor == pad || app.busy != null || earStarted == 0L && app.askMicFor != -1) { main.postDelayed(::earWatch, 250); return }
        if (earStarted != 0L) { main.postDelayed(::earWatch, 250); if (app.nowMillis() - earStarted > 30000) earPadNow = -1; return }
        earPadNow = -1
    }

    private var earId = -1
    fun earPlay(): Boolean {
        val pad = earPad()
        if (pad < 0) { app.say("Hold the left ear and make a sound first: the right ear plays it back."); return false }
        earId = EAR_ID + (hitSeq++ % 100)
        app.engine.down(earId, pad, intArrayOf(0), false, false, -1f)
        hitAt["ear-r"] = app.nanoTime(); wake()
        return true
    }
    /** Only the ear's own snippet changes pitch (Tyler: never the song). */
    fun earPitch(semis: Float) { if (earId >= 0) app.engine.noteMod(earId, app.forcedBend(semis, 12), 1f); wake() }
    fun earLift() { if (earId >= 0) app.engine.up(earId); earId = -1 }

    /* ---------- the head gadgets: Rec and Play are the app's own ---------- */

    fun rec() { app.setLive { rec = !rec }; app.notes.trail("face rec ${if (app.live.rec) "on" else "off"}"); wake() }
    fun play() { app.togglePlay(); wake() }

    /** Lets every held face sound go (leaving the face, or a new mess). */
    fun letGoAll() {
        for (id in latchedTeeth) app.engine.unlatch(id)
        latchedTeeth.clear(); teethDown.clear()
        for (e in 0..1) if (eyeSounding[e]) eyeStop(e)
        if (bend != 0f) bendTo(0f, false)
        for (s in 0..1) if (brow[s].value != null) browTo(s, null)
        strumLetGo()
    }
}
