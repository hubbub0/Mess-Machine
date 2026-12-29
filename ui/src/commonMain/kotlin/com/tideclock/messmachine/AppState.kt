package com.tideclock.messmachine

import kotlin.jvm.JvmField

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.Bake
import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.Hunt
import com.tideclock.messmachine.engine.Json
import com.tideclock.messmachine.engine.Library
import com.tideclock.messmachine.engine.MessPack
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Rack
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.engine.SoundEdit
import com.tideclock.messmachine.engine.Synth
import com.tideclock.messmachine.engine.Theory
import com.tideclock.messmachine.engine.Wav
import kotlin.math.roundToInt
import com.tideclock.messmachine.platform.MFile as File
import com.tideclock.messmachine.platform.fmt
import com.tideclock.messmachine.platform.jround

enum class Tab(val label: String) { Pads("Pads"), Console("Console"), Synth("Synth"), Steps("Steps"), Roll("Roll"), Song("Song"), Perform("Perform"), Sounds("Sounds"),
    /** MM-P140 (Dec 18): the Live tab, the Pedal Station, Vox and the live pool (LiveRoom). */
    Live("Live") }

/** The tabs on the bar (Nov 21): Steps and Roll share one Sequence tab, and Perform sits next to Song. */
// Nov 22: Song moved into the loop strip (Tyler: the bars are managed there), so it has no tab of its own
// MM-P140 (Dec 18, Tyler: "between here and the jar, we could have like a live sign"): Live sits between Sounds and Bail
val BAR_TABS = listOf(Tab.Pads, Tab.Synth, Tab.Steps, Tab.Perform, Tab.Sounds, Tab.Live)

/**
 * One piece of Your Console. type picks what it is, pad which pad it plays (pianos, filters, a pad
 * row, one effect), size how tall (0 small, 1 medium, 2 large), half = half the width.
 */
data class Module(
    val type: String, val pad: Int = -1, val size: Int = 1, val half: Boolean = false,
    /** Where it sits on the desk grid: 12 columns across, rows of 24 dp. x < 0 = not placed yet. */
    val x: Int = -1, val y: Int = 0, val w: Int = 12, val h: Int = 4, val pinned: Boolean = false,
) {
    fun code() = "$type,$pad,$size,${if (half) 1 else 0},$x,$y,$w,$h,${if (pinned) 1 else 0}"
    companion object {
        fun parse(c: String): Module? = try {
            val f = c.split(",")
            if (f[0] !in CONSOLE_TYPES.map { it.first }) null
            else if (f.size >= 9) Module(f[0], f[1].toInt(), f[2].toInt().coerceIn(0, 2), f[3] == "1", f[4].toInt(), f[5].toInt(), f[6].toInt().coerceIn(1, 12), f[7].toInt().coerceIn(1, 60), f[8] == "1")
            else Module(f[0], f[1].toInt(), f[2].toInt().coerceIn(0, 2), f[3] == "1")
        } catch (_: Exception) { null }
    }
}

/** What a FannyPack can hold, in the order the strips stack. */
val PACK_STRIPS = listOf("keys" to "Keys", "fx" to "FX", "lfo" to "LFO", "xy" to "XY")

/** HotKeys: swipe directions off a pad, with what each does out of the box (Nov 21 video). */
/** Dec 9 (Tyler, C1): swipe up on a pad mutes it by default; the Edit tray stays a choice in HotKeys. */
val SWIPE_DEFAULTS = listOf("up" to "mute", "down" to "padiano", "left" to "sample", "right" to "fx")
val SWIPE_ACTIONS = listOf("edit" to "Edit tray", "padiano" to "Padiano", "sample" to "Sample", "fx" to "FX", "pack" to "FannyPack", "mute" to "Mute", "off" to "Nothing")

/** The FX strip's faders: live sends on the pad, the same targets XY and recorded moves use. */
val FX_STRIP = listOf(
    Engine.T_RVB to "Verb", Engine.T_ECHO to "Echo", Engine.T_DIRT to "Dirt", Engine.T_CRUSH to "Crush",
    Engine.T_CHORUS to "Chor", Engine.T_PUMP to "Pump", Engine.T_WARM to "Tape", Engine.T_PHASER to "Phase", Engine.T_FREEZE to "Freeze",
)

/** Every fader the FX strip can show; you pick which (Nov 18). Wobble moved into the LFO strip as a preset. */
val FX_FADERS = FX_STRIP.map { it.second } + listOf("Cut", "Res")

/** Every target the FX vials set, the filter's two included. */
val FX_ALL_T = FX_STRIP.map { it.first } + listOf(Engine.T_FILTER, Engine.T_RES)

/** A chord-set slot's place in the note ids (pianoId): above every real note (the highest is about 84). */
const val SLOT_P = 92

/** What can sit on the side dock. */
val DOCK_TYPES = listOf(
    "lock" to "Lock", "hold" to "Hold", "filter" to "Filter + resonance", "repeat" to "Repeat",
    "rec" to "Rec", "beat" to "Beat light", "stutter" to "Stutter", "echo" to "Echo throw", "xy" to "XY setup for the picked pad", "desk" to "Desk layouts",
    "mouth" to "Mouth control", "pitch" to "Pitch wheel", "throws" to "All the throws (perform effects)",
)

/** Build 107: Hold and Rec are already on the bottom bar and the transport, so the perform row does not offer them.
 *  Nov 22 (second video): the beat light ("what is that dot even") is gone from it too. */
// MM-P5 (Dec 7): Repeat is on the bottom bar in the New and Side layouts, so the perform row and its picker leave it out too
val PERFORM_SKIP = setOf("hold", "rec", "beat", "repeat")

/**
 * MM-P210 (Dec 23): the keys whose settings a quick swipe up opens: only the Perform Row's sideways pitch wheel and
 * filter, which are held while playing, so a hold cannot be their door. Every other key's settings are a hold with the
 * fill ring (ui/SettingsDoor.kt); the dock keys' flick up is gone. Upright (the side dock) they slide up, so no swipe.
 */
val DOCK_FLICK = setOf("dock-pitch", "dock-cut", "dock-res")

/** Every module you can add, with its name. */
val CONSOLE_TYPES = listOf(
    "transport" to "Transport", "pads" to "Pads (4 x 4)", "row" to "One row of pads", "piano" to "Padiano for a pad",
    "pfilt" to "Filter for a pad", "hold" to "Hold", "fx" to "Effects (all nine)", "fx1" to "One effect", "xy" to "Master XY (filter pad)",
    "repeat" to "Repeat + arp", "loops" to "Loops A to H", "scale" to "Scale + chords", "beat" to "Beat light", "xyp" to "XY for a pad",
    // MM-P190, MM-P192 (Dec 22)
    "mfx" to "Master throws", "face" to "Face",
)

/** The site's perform effects, in the order the panels show them. */
val FX_NAMES = listOf(
    "stutter" to "Stutter", "echo" to "Echo throw", "crush" to "Crush",
    "tape" to "Tape stop", "gate" to "Gate", "dirty" to "Dirty",
    "ring" to "Ring mod", "oct" to "Oct down", "rev" to "Reverse",
    // MM-P99 round 2 (Dec 16): new throws
    "flange" to "Flanger", "pan" to "Auto-pan", "formant" to "Formant", "harm" to "Harmony",
    "punch" to "Punch", "radio" to "Radio",
    // MM-P224 (Dec 23): hold and the reverb keeps ringing what it has
    "freeze" to "Freeze",
)

/** MM-P99 (Dec 16): throws that only work on the whole mix (no pad or bus target). */
val MIX_ONLY = setOf("formant", "harm", "punch", "radio", "freeze")

/**
 * What a key or knob on a MIDI controller is mapped to (the MIDI map). kind "pad": a is the pad's place in the bank
 * on screen, 0 to 15. kind "key": a is the pad, b the pitch of one Padiano key. kind "knob": a is the pad, id the
 * synth knob.
 */
data class MidiTarget(val kind: String, val a: Int, val b: Int = 0, val id: String = "") {
    fun code() = "$kind,$a,$b,$id"
    companion object {
        fun parse(s: String): MidiTarget? {
            val p = s.split(",")
            if (p.size < 4) return null
            return MidiTarget(p[0], p[1].toIntOrNull() ?: return null, p[2].toIntOrNull() ?: return null, p[3])
        }
    }
}

sealed class Overlay {
    data class Picker(val pad: Int) : Overlay()
    data class Doctor(val key: String) : Overlay()
    data object Files : Overlay()
    data object Settings : Overlay()
    data object Tempo : Overlay()
    data object Notes : Overlay()
    /** Build 105: what a brand new install opens on, three steps instead of the build notes. */
    data object Start : Overlay()
    data object AudioCheck : Overlay()
    data object Packs : Overlay()
    data object Learn : Overlay()
    data object Mouth : Overlay()
    data class Xy(val pad: Int) : Overlay()
    /** Accounts: sign in, the terms, and your account. Only ever opened when a server is configured. */
    data object Account : Overlay()
    /** Accounts, Slice B: who is on an online mess, invites, and (later slices) its share link and history. */
    data class Share(val cloudId: String) : Overlay()
    /** Accounts, Slice F: give one of your Workbench sounds to the Vault. */
    data class Vault(val key: String) : Overlay()
    /** MM-P78: the Hunt sheet (level, cards, keepers) and a mimic battle against a keeper. */
    data object Hunt : Overlay()
}

/** A saved mess in the list. colors and grid draw its little picture: bank 1's pads, and its first loop with something in it. */
data class MessFile(
    val id: String, val name: String, val bpm: Int, val at: String, val pads: Int, val loops: Int, val songBars: Int,
    val colors: List<Int> = emptyList(), val grid: List<String> = emptyList(),
)

/**
 * Everything the screens read and every change they make. Edits go through edit { }, which
 * rebuilds what the engine plays, records an undo step and autosaves.
 */
class AppState(
    /** the phone (CMP step 4): Android passes AndroidPlatform, made by AppState(context) in AndroidPlatform.kt */
    private val plat: com.tideclock.messmachine.platform.Platform,
    /** Accounts (docs/ACCOUNTS-API.md s5): the server, or null for a build without one. Tests pass a FakeCloud phone. */
    cloudApi: com.tideclock.messmachine.cloud.CloudApi? = null,
    /** The store's clock; tests pass FakeCloud's, so the phone and the pretend server move together. */
    cloudClock: com.tideclock.messmachine.cloud.Clock? = null,
) {
    // CMP step 4: the phone itself (assets, speaker, clock, share sheet, mic, screen, network, clipboard)
    private val device: com.tideclock.messmachine.platform.Device = plat.device
    /** the timing clock, for screens that time things (the Sample sheet's lazy cuts) */
    fun nanoTime(): Long = device.nanoTime()
    /** the wall clock, for screens that stamp things */
    fun nowMillis(): Long = device.nowMillis()
    init { File.store = plat.files }
    val lib = Library({ path -> if (path.startsWith("/")) File(path).readBytes() else device.readAsset(path) }, "sounds/")
    val rate: Int = device.outputRate ?: 48000
    private val burst: Int = device.outputBurst ?: 256
    val engine = Engine(rate)
    val audio: com.tideclock.messmachine.platform.AudioOut = plat.audioOut(engine, rate, burst)
    val live = Engine.Live()
    // CMP step 4: the screen's thread and the one background thread, through common interfaces
    private val main: com.tideclock.messmachine.platform.MainThread = plat.main
    private val worker: com.tideclock.messmachine.platform.Worker = plat.worker
    // CMP step 4: through the common Settings interface; on Android it is the same SharedPreferences file
    private val prefs: com.tideclock.messmachine.platform.Settings = plat.settings
    // the metronome is on out of the box (Tyler, Nov 22) and remembered
    init { live.click = prefs.getBoolean("click", true) }
    // CMP step 4: files go through MFile (imported as File); Android's store is java.io.File underneath (set above)
    private val filesDir = File(plat.filesDir)
    private val cacheDir = File(plat.cacheDir)
    /** MM-P123 to P128 (Dec 18): Kids mode's game, Padiano creature, ghosts and FX jar (KidsPlus.kt). */
    val kidsPlus = KidsPlus(this, plat)
    /**
     * MM-P78 (Dec 13, Tyler: a switch, Full mode available whenever): Full or Hunt. Hunt keeps its own working mess,
     * saved messes and career under hunt/, so flipping back to Full finds your messes untouched.
     */
    var huntMode by mutableStateOf(prefs.getString("mode", "full") == "hunt")
        private set
    private val careerFile = File(filesDir, "hunt/career.json")
    /** Hunt's career: level, owned cards, card XP, keepers beaten. Kept whichever mode is on. */
    var career: Hunt.Career = try { if (careerFile.exists()) Hunt.Career.fromJson(careerFile.readText()) else Hunt.Career.fresh() } catch (_: Exception) { Hunt.Career.fresh() }
        private set
    /** Bumped whenever the career changes, so its screens redraw. */
    var careerV by mutableIntStateOf(0)
        private set
    /**
     * MM-P67 (Dec 9 proposal, Tyler's go Dec 13): Kids mode replaces the whole app with one screen. It keeps its own
     * mess under kids/ (apart from yours), and it stays on across restarts until a grown-up leaves it.
     */
    var kidsMode by mutableStateOf(prefs.getBoolean("kidsMode", false))
        private set
    private val modeDir get() = if (kidsMode) "kids/" else if (huntMode) "hunt/" else ""
    private val messDir get() = File(filesDir, modeDir + "messes").also { it.mkdirs() }
    private val currentFile get() = File(filesDir, modeDir + "current.json")
    /** Built before the mess loads, so pads that use your own sounds find them. */
    val bench: Bench = plat.bench(lib)
    /** MM-P139: types for your own sounds, guessed or set by hand (SoundTypes.kt). */
    val types = SoundTypes(lib, prefs, worker, main) { version++ }.also { it.apply() }
    /** MM-P235: every sound's key where you pick or edit one (measured once in the background where it was missing). */
    val soundKeys by lazy { SoundKeys(lib, bench, prefs, worker, main) }

    var project: Project = loadCurrent()
        private set
    /** Accounts, Slice B: the open mess's session when it is edited by ops (docs/ACCOUNTS-HOST-B.md). null otherwise, always null without a server. */
    @JvmField var sync: com.tideclock.messmachine.cloud.SyncSession? = null
    /** The local id of the mess the session belongs to. */
    private var syncLocal: String? = null
    /** How many snapshots this phone has built: Snapshot.seq. */
    private var snapSeq = 0
    /** A rebuild happened (or someone's edit is held): arm the next loop's snapshot at the next frame. */
    private var armDue = false
    /** Cloud ids this phone edits by ops: kept, so a mess that was shared once stays that way here. */
    private val opsIds: MutableSet<String> = HashSet(prefs.getStringSet("cloudOps", emptySet())!!)
    /** Messes I was removed from (or that went away) this run: never opened by ops again. */
    private val goneIds = HashSet<String>()
    var version by mutableIntStateOf(0)
        private set
    var liveV by mutableIntStateOf(0)
        private set

    val notes: NoteBook = plat.notes()
    var favs by mutableStateOf(prefs.getStringSet("favs", emptySet())!!.toSet())
        private set
    /** Piano keyboards dropped below the pads, by pad number, oldest first. Up to four. */
    val keyboards = mutableStateListOf<Int>()
    var showFx by mutableStateOf(false)
    /** Which jar the Sounds tab shows. */
    var soundsCab by mutableStateOf("thumps")
    /** How the jars are browsed: by instrument type, by jar, or just favorites. */
    var soundsMode by mutableStateOf("type")
    var soundsType by mutableStateOf("")
    var soundsTags by mutableStateOf(setOf<String>())

    fun openWorkbench() { soundsMode = "jar"; soundsCab = "mine"; tab = Tab.Sounds }
    var xyHP by mutableStateOf(false)
        private set
    var micOn by mutableStateOf(false)
        private set
    /** ? in the top bar: show the how-to text on every page. Each page also shows it once, the first time. */
    // Nov 22 (Tyler: no flavor text anywhere): help lines start off for everyone once, even if Explain was on
    var helpOn by mutableStateOf(run { if (!prefs.getBoolean("helpOff22", false)) prefs.edit().putBoolean("helpOff22", true).putBoolean("helpOn", false).apply(); prefs.getBoolean("helpOn", false) })
        private set
    val helpSeen = mutableStateListOf<String>().also { it.addAll((prefs.getString("helpSeen", "") ?: "").split(",").filter { x -> x.isNotEmpty() }) }
    /** What the FAQ is on: the next tap on a control explains it instead of pressing it. */
    var faqOn by mutableStateOf(false)
    /** The control What the FAQ is explaining, by its tag. */
    var faqTag by mutableStateOf<String?>(null)

    fun switchFaq(v: Boolean = !faqOn) { faqOn = v; faqTag = null; notes.trail("faq ${if (v) "on" else "off"}") }

    /** The speed guide: which stop it is on, or -1 when it is not running. */
    var speedStop by mutableIntStateOf(-1)
    var speedPaused by mutableStateOf(false)

    /* ---- MM-P61 (Dec 9): What the FAQ speaks each lesson step and Speed guide line ---- */
    private val voicePlayer by lazy { plat.voice() }
    /** Voice in lessons: on unless switched off in Settings. Remembered. */
    var voiceOn by mutableStateOf(prefs.getBoolean("voiceOn", true))
    fun switchVoice() { voiceOn = !voiceOn; prefs.edit().putBoolean("voiceOn", voiceOn).apply(); notes.trail("voice $voiceOn"); if (!voiceOn) voicePlayer.stop() }
    /** Says a line if it has been voiced; a line that has not is left quiet. */
    fun speakLine(text: String) {
        if (!voiceOn || com.tideclock.messmachine.ui.UiFlags.testing) return
        val c = VOICE_LINES[text] ?: return
        voicePlayer.play(c.file)
    }
    fun stopSpeaking() = voicePlayer.stop()

    /** MM-P59 (Dec 9): the Speed guide counts as a lesson for the lesson jars once it has run to its end. */
    var speedGuideDone by mutableStateOf(prefs.getBoolean("speedGuideDone", false))
    fun markSpeedGuideDone() { if (!speedGuideDone) { speedGuideDone = true; prefs.edit().putBoolean("speedGuideDone", true).apply(); checkLevelUp() } }

    /*
     * MM-P64 to MM-P66 (Tyler's go, Dec 13): five levels opened by lessons (Levels.kt). 0 until the first start decides:
     * a brand new install starts at 1, everyone else at 5 (nothing taken away).
     */
    var learnLevel by mutableIntStateOf(prefs.getInt("learnLevel", 0))
        private set
    /** A level just opened: What the FAQ's card shows it (0: none). */
    var levelUpShow by mutableIntStateOf(0)
    /** What the last level opened, glowing once its card closes. */
    var glowFeats by mutableStateOf<Set<Feat>>(emptySet())
        private set

    /** The tab bar's tabs at this level: Seq opens at Inchworm, Synth, Perform and Live (MM-R6) at Cocoon. */
    val barTabs: List<Tab> get() = BAR_TABS.filter { when (it) { Tab.Steps -> opens(Feat.STEPS); Tab.Synth -> opens(Feat.SYNTH); Tab.Perform -> opens(Feat.PERFORM); Tab.Live -> opens(Feat.LIVE); else -> true } }

    /** Is this showing? Hunt keeps its own gates, and a lesson shows everything it might teach. */
    fun opens(f: Feat): Boolean = learnLevel >= f.level || huntMode || tut != null || lessonStarting
    /** True while a lesson sets itself up (before tut is set), so its setup can open what it teaches. */
    private var lessonStarting = false

    private fun moveToLevel(n: Int, announce: Boolean) {
        val lv = n.coerceIn(1, Levels.TOP)
        if (lv == learnLevel) return
        val up = lv > learnLevel
        learnLevel = lv
        prefs.edit().putInt("learnLevel", lv).apply()
        notes.trail("level $lv ${Levels.of(lv).name}")
        if (up && announce) {
            glowFeats = emptySet()
            levelUpShow = lv
            speakLine(Levels.of(lv).line)
        }
    }

    /** After a lesson ends: did it open the next level (or more)? Each level that opens gets its own card, highest last. */
    fun checkLevelUp() {
        val e = Levels.earned(tutsDone, speedGuideDone)
        if (e > learnLevel && learnLevel > 0) moveToLevel(e, true)
    }

    /** The level-up card closes: what that level opened glows for a few seconds. */
    fun closeLevelUp() {
        val lv = levelUpShow
        levelUpShow = 0
        stopSpeaking()
        if (lv <= 1) return
        glowFeats = Levels.opensAt(lv).toSet()
        main.postDelayed({ glowFeats = emptySet() }, 6000)
    }

    /** MM-P66: Skip ahead on the Learn page opens the next level at once. */
    fun skipAhead() { if (learnLevel < Levels.TOP) moveToLevel(learnLevel + 1, true) }

    /** MM-P66: Settings' Everything on: every level open in one tap. Off goes back to what the lessons earned. */
    fun switchEverything(on: Boolean) {
        if (on) moveToLevel(Levels.TOP, false)
        else moveToLevel(Levels.earned(tutsDone, speedGuideDone), false)
        notes.trail("everything ${if (on) "on" else "off"}")
    }
    /** How many bonus packs the lesson jars have opened: one per full jar of three. */
    fun rewardPacksOpen(done: Int): Int = done / 3
    fun startSpeedGuide() { overlay = null; tab = Tab.Pads; keysMode = false; stepMode = false; speedPaused = false; speedStop = 0; notes.trail("speed guide") }

    fun switchHelp(v: Boolean = !helpOn) { helpOn = v; prefs.edit().putBoolean("helpOn", v).apply() }
    /** Is the how-to text showing on this page or sheet right now. */
    // Nov 22 (Tyler: no flavor text): the help lines show only with Explain on in Settings, not on a first visit
    fun helpShows(@Suppress("UNUSED_PARAMETER") page: String): Boolean = helpOn
    fun markHelpSeen(page: String) {
        if (page in helpSeen) return
        helpSeen.add(page); prefs.edit().putString("helpSeen", helpSeen.joinToString(",")).apply()
    }
    /** The Play tab shows the pad grid (Pads or Keys) or My Desk; it opens on the one you used last. */
    var playDesk by mutableStateOf(prefs.getBoolean("playDesk", false))
        private set
    /** MM-P142, MM-P143: the Face surface and the Padiano's Teeth look (Face.kt). */
    val face = FaceState(this, plat.settings, plat.main)
    /** MM-P190: the picks for Smashing master throws onto the desk (DeskPieces.kt). */
    val throwSmash = ThrowSmash(this, plat.settings)
    val xyHold = XyHold(this)
    /** MM-P203: Medium pads grow into the free room (PadFill.kt). */
    val padFill = PadFill(this, plat.settings)
    /** MM-P174: a tap on a pad's Sing badge turns Sing off instead of playing the pad. */
    val singBadge = com.tideclock.messmachine.ui.SingBadgeTap()
    /** MM-P175: Snap Glide's settles for the wheel and synth pitch knobs (SnapState.kt). */
    val snapper = SnapGlide(this)
    /** MM-P163, MM-P164: which sheets are folded (Folds.kt). */
    val folds = Folds(this, plat.settings)
    private val tabState = mutableStateOf(Tab.Pads)
    var tab: Tab
        get() = tabState.value
        set(v) {
            // Nov 24 (Tyler's video): going to another page puts the loop strip away
            // MM-P78: in Hunt, a page opens once your level reaches it (never in Full)
            val gate = when (v) { Tab.Synth -> Hunt.Gate.SYNTH; Tab.Roll -> Hunt.Gate.ROLL; Tab.Perform -> Hunt.Gate.MASTER; else -> null }
            if (gate != null && huntLocked(gate)) return
            // MM-P64: a page whose level has not opened stays shut (its tab is hidden too)
            val feat = when (v) { Tab.Steps -> Feat.STEPS; Tab.Roll -> Feat.ROLL; Tab.Synth -> Feat.SYNTH; Tab.Perform -> Feat.PERFORM; Tab.Console -> Feat.DESK; else -> null }
            if (feat != null && !opens(feat)) return
            if (v != tabState.value) { notes.trail("tab ${v.label}"); markHelpSeen(tabState.value.label); loopStripOpen = false }
            if (v == Tab.Pads || v == Tab.Console) { playDesk = v == Tab.Console; prefs.edit().putBoolean("playDesk", playDesk).apply() }
            tabState.value = v
        }
    /** The Play tab in the tab bar: back to whichever view of it you had. */
    fun openPlay() { tab = if (playDesk) Tab.Console else Tab.Pads }
    /** Settings, Play layout (Nov 18): the Play tab shows the pads or your desk. */
    val playView get() = if (playDesk) Tab.Console else Tab.Pads
    fun pickPlayLayout(desk: Boolean) {
        playDesk = desk; prefs.edit().putBoolean("playDesk", desk).apply()
        if (tab == Tab.Pads || tab == Tab.Console) tab = playView
        notes.trail("play layout ${if (desk) "desk" else "pads"}")
    }
    var bank by mutableIntStateOf(project.sel / Project.BANK)
    /** Nov 24 (Tyler's video): the Seq tab shows the Mixer instead of Steps. */
    var mixerOn by mutableStateOf(false)
    var keysMode by mutableStateOf(false)
    /**
     * Step mode (Maschine and the drum machines): the 16 pads are the picked sound's 16 steps of the bar on screen.
     * The bank numbers become bar numbers. Lit pads are steps that play.
     */
    var stepMode by mutableStateOf(false)
    /** MM-P13: the names of your own chord sets, kept on this phone and registered with Theory before anything plays. */
    val ownSets = androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(loadOwnSets()) }
    var chordMode by mutableStateOf(prefs.getString("chord", "off") ?: "off")
    var noteLen by mutableIntStateOf(2)
    var page by mutableIntStateOf(0)
    var brush by mutableIntStateOf(0)
    /**
     * Lock: the page stays put (no scrolling, tabs, menus, sheets); playing still works. Declared before
     * the overlay because opening the start guide at launch checks it (build 41 crashed on launch).
     */
    var locked by mutableStateOf(false)
        private set
    private val overlayState = mutableStateOf<Overlay?>(null)
    var overlay: Overlay?
        get() = overlayState.value
        set(v) { if (v != null && locked) return; if (v != overlayState.value) notes.trail(if (v == null) "close panel" else "open ${overlayName(v)}"); overlayState.value = v }
    /** A crash from last time, waiting to become a bug note. */
    var crash by mutableStateOf<String?>(null)
    var guide: Map<String, Any?> = emptyMap()
        private set
    var guideOn by mutableStateOf(prefs.getBoolean("guideOn", true))
        private set
    var toast by mutableStateOf<String?>(null)
    var toastId by mutableIntStateOf(0)
    var busy by mutableStateOf<String?>(null)
    var playOnTap by mutableStateOf(prefs.getBoolean("poc", true))
    /** A short buzz when a pad is hit (Settings, off to start). */
    var buzz by mutableStateOf(prefs.getBoolean("buzz", false))
        private set
    fun switchBuzz(v: Boolean) { buzz = v; prefs.edit().putBoolean("buzz", v).apply() }

    /**
     * Nov 21 (lag): the screen at 60 frames a second by default. A Fold redraws at 120, and every frame of drawing is
     * time the sound thread has to share; Smooth puts it back to the phone's fastest.
     */
    var smoothScreen by mutableStateOf(prefs.getBoolean("smoothScreen", false))
        private set
    /** Nov 21 (L5): Tight lets the buffer grow 3 steps at most after clicks (low lag); Steady 8 (fewer clicks, more lag). */
    var steadyBuffer by mutableStateOf(prefs.getBoolean("steadyBuffer", false))
        private set
    init { audio.growCap = if (steadyBuffer) 8 else 3 }
    /** Nov 21 (L4): the sound goes out through AAudio; off is the older AudioTrack, for a phone where AAudio misbehaves. */
    var aaudio by mutableStateOf(prefs.getBoolean("aaudio", true))
        private set
    init { audio.useAAudio = aaudio }
    fun switchAAudio(v: Boolean) { aaudio = v; audio.useAAudio = v; prefs.edit().putBoolean("aaudio", v).apply(); notes.trail("audio ${if (v) "aaudio" else "audiotrack"}"); audio.restart() }
    fun switchSteadyBuffer(v: Boolean) { steadyBuffer = v; audio.growCap = if (v) 8 else 3; prefs.edit().putBoolean("steadyBuffer", v).apply(); notes.trail("buffer ${if (v) "steady" else "tight"}") }
    fun switchSmoothScreen(v: Boolean) { smoothScreen = v; prefs.edit().putBoolean("smoothScreen", v).apply(); notes.trail("screen ${if (v) "smooth" else "60"}") }
    /** Keep playing when you leave the app (MM-10). Off: leaving pauses the music. */
    var bgPlay by mutableStateOf(prefs.getBoolean("bgPlay", true))
        private set
    fun switchBgPlay(v: Boolean) { bgPlay = v; prefs.edit().putBoolean("bgPlay", v).apply(); backgroundPlay(playing) }
    private var fgOn = false
    /** The background-play notification runs while the music plays, so leaving the app never cuts it off. */
    fun backgroundPlay(on: Boolean) {
        val want = on && bgPlay
        if (want == fgOn) return
        fgOn = want
        if (!device.backgroundPlay(want)) fgOn = false
    }
    /** What the notification says: the loop or the song, and the tempo. */
    fun playingLine(): String = (if (project.songMode) "Song, ${project.songLen()} bars" else "Loop ${Project.LETTERS[project.cur]}") + " at ${project.bpm} BPM"
    /** Stop pressed in the notification: stop the music, and the sound output too if the app is not on screen. */
    fun stopFromNotification() {
        engine.stop(); playing = false; fgOn = false
        notes.trail("stop from the notification")
        if (!onScreen) audio.stop()
    }
    /** Set by MainActivity: whether the app is on screen. MM-P235: leaving the screen stops the jam key's Listen. */
    var onScreen = false
        set(v) { field = v; if (!v) jam.stop("left the app") }
    var lastChord by mutableStateOf("")
    /** Bumped when the selected pad changes from the grid, so only the pads redraw. */
    var selV by mutableIntStateOf(0)
        private set
    var follow = true

    var playing by mutableStateOf(false)
        private set
    var heardPat by mutableIntStateOf(-1)
        private set
    var heardStep by mutableIntStateOf(-1)
    /** Beats of count-in left (4, 3, 2, 1), shown in the loop readout; 0 when the loop runs. */
    var countNow by mutableIntStateOf(0)
        private set
    var heardSong by mutableIntStateOf(0)
        private set

    var fileId: String? = prefs.getString("fileId", null)
        private set
    val files = mutableStateListOf<MessFile>()

    private val hist = ArrayList<String>()
    private var hi = -1
    /** Review fix (Dec 19): a sound some Undo step still points at (a kid's old ghost take must not be deleted under it). */
    fun undoUses(key: String): Boolean { val q = "\"" + key + "\""; return hist.any { it.contains(q) } }
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private val downIds = IntArray(16) { -1 }

    /* ---------------- tutorials (MM-T) ---------------- */

    /** The lesson running now, and its step. */
    var tut by mutableStateOf<Tutorial?>(null)
        private set
    var tutStep by mutableIntStateOf(0)
        private set
    private val tutCtx = TutCtx()
    /** Lessons finished at least once. */
    var tutsDone by mutableStateOf(prefs.getStringSet("tutsDone", emptySet())!!.toSet())
        private set
    private var tutBackup: String? = null
    private var tutBackupFile: String? = null
    /** Repeat and chords from before the lesson: lessons start with them off and put them back at the end. */
    private var tutLive: Engine.Live? = null
    private var tutChord: String? = null
    /** After Back, the step waits for you to do it again, even if what it asks for is already so (note #19). */
    private var tutWaitFresh = false
    private val tutFile get() = File(filesDir, "before-lesson.json")

    /** Start a lesson on a practice mess. Your mess is kept in a file until the lesson ends (even if the app is closed). */
    fun startTutorial(t: Tutorial) {
        lessonStarting = true
        try { startTutorialNow(t) } finally { lessonStarting = false }
    }

    private fun startTutorialNow(t: Tutorial) {
        if (tut == null) {
            val j = project.toJson()
            tutBackup = j
            tutBackupFile = fileId
            try { tutFile.writeText(j); File(filesDir, "before-lesson.id").writeText(fileId.orEmpty()) } catch (_: Exception) {}
        }
        if (playing) togglePlay()
        if (holdOn) switchHold()
        // every lesson starts from the same place: Repeat, Rec and chords off (note #19: the Repeat lesson skipped its
        // first step, "Tap RPT", because Repeat was already on)
        if (tut == null) { tutLive = live.copy(); tutChord = chordMode }
        tutCtx.seen.clear()
        setLive { nr = false; rec = false; arp = "rep"; nrStyle = "cut"; nrPat = "" }
        if (chordMode != "off") { chordMode = "off"; version++ }
        keyboards.clear()
        keysMode = false
        stepMode = false
        keysBarOpen = false
        swapFrom = -1
        rollLo = -12
        overlay = null
        padMenu = -1
        tab = Tab.Pads
        synthView = "simple"
        // lessons point at H, RPT and the rate in the dock, so it opens for them (just this once, not saved)
        dockOpen = true
        replaceProjectQuiet(Project.starter())
        t.setup(this)
        tut = t
        tutStep = 0
        tutWaitFresh = false
        markStep()
        notes.trail("lesson ${t.id}")
    }

    /** Check the current step; called a few times a second while a lesson runs. */
    fun tutTick() {
        val t = tut ?: return
        val s = t.steps.getOrNull(tutStep) ?: return
        val done = try { s.done(this, tutCtx) } catch (_: Exception) { false }
        if (tutWaitFresh) { if (!done) tutWaitFresh = false; return }
        if (done) {
            if (tutStep + 1 >= t.steps.size) endTutorial(true) else { tutStep++; markStep() }
        }
    }

    /** Back to the step before. It waits for you to do it again (or Skip step), instead of bouncing forward. */
    fun tutBack() { if (tutStep > 0) { tutStep--; markStep(); tutWaitFresh = true } }
    fun tutSkip() { val t = tut ?: return; tutWaitFresh = false; if (tutStep + 1 >= t.steps.size) endTutorial(true) else { tutStep++; markStep() } }

    /** End the lesson and put your own mess back exactly as it was. */
    fun endTutorial(finished: Boolean) {
        val t = tut ?: return
        if (t.id.startsWith("kids")) { endKidsLesson(finished, t.id); return }
        tut = null
        tutWaitFresh = false
        if (playing) togglePlay()
        if (holdOn) switchHold()
        keyboards.clear()
        keysMode = false
        overlay = null
        restoreAfterLesson()
        tutLive?.let { b -> setLive { nr = b.nr; rec = b.rec; arp = b.arp; nrStyle = b.nrStyle; nrPat = b.nrPat; nrRate = b.nrRate } }
        tutChord?.let { if (it != chordMode) { chordMode = it; version++ } }
        tutLive = null; tutChord = null
        // MM-P64: back from a lesson, nothing its level has not opened stays out
        if (!opens(Feat.PERFORM) && performOpen) performOpen = false
        val shut = when (tab) { Tab.Steps -> Feat.STEPS; Tab.Roll -> Feat.ROLL; Tab.Synth -> Feat.SYNTH; Tab.Perform -> Feat.PERFORM; else -> null }
        if (shut != null && !opens(shut)) tabState.value = Tab.Pads
        if (!opens(Feat.BANKS)) bank = 0
        if (finished) {
            tutsDone = tutsDone + t.id
            prefs.edit().putStringSet("tutsDone", tutsDone).apply()
            say("${t.title}: done. Your mess is back.")
            checkLevelUp()
        } else say("Lesson stopped. Your mess is back.")
    }

    /** Dec 16 (CR-4): the kids' lesson ends with the song still playing and kept: nothing is put back. */
    private fun endKidsLesson(finished: Boolean, id: String) {
        tut = null
        tutWaitFresh = false
        tutBackup = null; tutBackupFile = null
        try { tutFile.delete(); File(filesDir, "before-lesson.id").delete() } catch (_: Exception) {}
        if (live.rec) setLive { rec = false }
        tutLive = null; tutChord = null
        version++
        // MM-P127: the song goes on the shelf and opens what it opens
        kidsPlus.songEnded(id, finished)
    }

    private fun restoreAfterLesson() {
        val j = tutBackup ?: (if (tutFile.exists()) tutFile.readText() else null) ?: return
        val id = tutBackupFile ?: File(filesDir, "before-lesson.id").takeIf { it.exists() }?.readText()?.ifEmpty { null }
        replaceProject(Project.fromJson(j, lib::has).project, id)
        tutBackup = null; tutBackupFile = null
        tutFile.delete(); File(filesDir, "before-lesson.id").delete()
    }

    private fun markStep() {
        tutCtx.trig0 = engine.triggers
        tutCtx.v0 = version
        tutCtx.bpm0 = project.bpm
        tutCtx.kit0 = project.kit.count { it.isNotEmpty() }
        tutCtx.con0 = console.size
        tutCtx.fav0 = favs.size
        tutCtx.taps0 = kidsChordTaps
    }

    /** The practice mess goes in without touching your file choice. */
    private fun replaceProjectQuiet(p: Project) {
        syncClose()
        if (playing) engine.stop()
        project = p
        bank = 0; page = 0
        hist.clear(); hi = -1
        commitUndo()
        version++
        rebuild()
        restFx()
        loadKit()
    }

    /* ---------------- packs (SE-17) ---------------- */

    val packs: Packs = plat.packs(lib)
    /** What the packs release offers, once fetched; null until asked. */
    var packOffers by mutableStateOf<List<Packs.Offer>?>(null)
    var packNote by mutableStateOf("")
    var packBusy by mutableStateOf("")

    fun refreshPacks() {
        packNote = "Looking for packs…"
        worker.execute {
            try { val l = packs.fetchOffers(); main.post { packOffers = l; packNote = if (l.isEmpty()) "No packs have been sent yet." else "" } }
            catch (e: Exception) { main.post { packNote = "Could not reach the packs: ${e.message ?: "no connection"}" } }
        }
    }

    fun installPack(o: Packs.Offer) {
        if (packBusy.isNotEmpty()) return
        packBusy = o.id
        notes.trail("install pack ${o.id} v${o.version}")
        worker.execute {
            try { packs.install(o); main.post { packBusy = ""; version++; say("${o.name} is in Sounds, in its own jar") } }
            catch (e: Exception) { main.post { packBusy = ""; say("${o.name} did not install: ${e.message ?: "unknown"}") } }
        }
    }

    fun removePack(id: String) {
        packs.remove(id)
        version++
        rebuild()
    }

    init {
        keepOldMesses()
        try { packs.loadInstalled() } catch (_: Exception) {}
        // the app closed in the middle of a lesson: put the mess from before it back
        if (tutFile.exists()) main.post { try { restoreAfterLesson(); say("Your mess from before the lesson is back.") } catch (_: Exception) {} }
        try {
            val f = File(filesDir, "last_crash.txt")
            if (f.exists()) { crash = f.readText(); f.delete() }
        } catch (_: Exception) {}
        try { guide = Json.map(Json.parse(device.readAsset("guide.json").decodeToString())) } catch (_: Exception) {}
        val seen = prefs.getInt("guideSeen", 0)
        // a brand new install (never saw a guide, no working mess yet) gets the start card; people updating get the build notes
        val newInstall = seen == 0 && !currentFile.exists() && !File(currentFile.path + ".bak").exists()
        // MM-P64: a brand new install starts at Grub; a phone that already had the app starts with everything open
        if (learnLevel == 0) {
            learnLevel = if (newInstall && !com.tideclock.messmachine.ui.UiFlags.testing) 1 else Levels.TOP
            prefs.edit().putInt("learnLevel", learnLevel).apply()
        }
        if (crash != null) overlay = Overlay.Notes
        else if (newInstall) overlay = Overlay.Start
        else if (guideOn && seen != device.buildCode && guide.isNotEmpty()) overlay = Overlay.Notes
        prefs.edit().putInt("guideSeen", device.buildCode).apply()
        commitUndo()
        rebuild()
        // the saved FX faders go back on once every field below this block exists
        main.post { restFx() }
        loadKit()
        refreshFiles()
        // a few seconds after start, ask GitHub quietly whether a newer build is out (the Update bar shows if so)
        if (!com.tideclock.messmachine.ui.UiFlags.testing) main.postDelayed({ updater.check(true) }, 4000)
    }

    /**
     * Build 106 changes how a mess saves its filter and LFO. Once, before anything is saved the new way, every mess on
     * the phone is copied as it was into kept-before-106, so a rolled-back app can still open them all.
     */
    private fun keepOldMesses() {
        if (prefs.getInt("fmtKept", 0) >= 106) return
        try {
            val keep = File(filesDir, "kept-before-106").also { it.mkdirs() }
            if (currentFile.exists()) currentFile.copyTo(File(keep, "current.json"), overwrite = true)
            val md = File(keep, "messes").also { it.mkdirs() }
            messDir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }?.forEach { it.copyTo(File(md, it.name), overwrite = true) }
            prefs.edit().putInt("fmtKept", 106).apply()
        } catch (_: Exception) {}
    }

    /* ---------------- loading and saving the working mess ---------------- */

    private fun loadCurrent(): Project {
        // build 105: the working mess is written to a new file and swapped in, so a crash mid-save leaves the last good
        // copy (current.json, or current.json.bak from the save before) instead of half a file
        for (f in listOf(currentFile, File(currentFile.path + ".bak"))) {
            try { if (f.exists()) return kidsPlus.upgrade(Project.fromJson(f.readText(), lib::has).project) } catch (_: Exception) {}
        }
        // MM-P67: Kids mode starts on its three jars, the Padiano's sound and the voice pad
        if (kidsMode) return Project.fromJson(Kids.starterJson(kidsVoiceKey()), lib::has).project
        // MM-P78: a new Hunt career starts on its four plain sounds, one empty bar
        if (huntMode) return huntStarter()
        return Project.fourBars(Project.fullBank(Project.demo()))
    }

    /** Writes a file whole or not at all: a new file next to it, the old one kept as .bak, then a rename. */
    private fun writeSafe(f: File, text: String) {
        val tmp = File(f.path + ".new")
        tmp.writeText(text)
        if (f.exists()) { val bak = File(f.path + ".bak"); bak.delete(); f.renameTo(bak) }
        if (!tmp.renameTo(f)) { tmp.copyTo(f, overwrite = true); tmp.delete() }
    }

    private val saveRun: () -> Unit = { saveNow() }

    private fun scheduleSave() {
        main.cancel(saveRun)
        main.postDelayed(saveRun, 700)
    }

    fun saveNow() {
        main.cancel(saveRun)
        // a lesson's practice mess is never saved over yours
        if (tut != null) return
        val json = project.toJson()
        // accounts: a mess edited together has no unsaved state, so its file in Messes follows the screen too
        val sid = if (sync != null) syncLocal else null
        // MM-P78: the file is picked now, so a save queued just before a mode switch lands in the mode it came from
        val cur = currentFile
        worker.execute {
            try { writeSafe(cur, json) } catch (_: Exception) {}
            if (sid != null) try { if (messFile(sid).exists()) writeSafe(messFile(sid), json) } catch (_: Exception) {}
        }
    }

    /**
     * MM-P3 (Dec 8): the web page shows the app once the starter mess's sounds are in and fetches the rest behind it.
     * Each batch that lands calls this, so a pad whose sound was not there yet loads it and plays from then on.
     * Android has every sound from the start and never calls it.
     */
    fun soundsArrived() { loadKit() }

    /** Decode any pad sounds that are not ready yet, then let the engine hear them. */
    private fun loadKit() {
        // SE-15: granular synths' sources load like pad sounds
        val need = (project.kit.toList() + project.synths.values.map { it.src }).filter { it.isNotEmpty() && !lib.loaded(it) && lib.has(it) }.distinct()
        if (need.isEmpty()) return
        worker.execute {
            for (k in need) try { lib.load(k) } catch (_: Exception) {}
            main.post { rebuild(); version++ }
        }
    }

    private fun rebuild() {
        ensureScratch()
        // SE-11: the mess's synths show in the Synths jar under their names, so every screen can name them
        for ((k, sp) in project.synths) lib.addSynth(k, sp.name)
        // the wavetables are made once, off the audio thread, as soon as a mess has a wavetable synth
        if (!tablesMade && project.synths.values.any { it.kind == Synth.WAVE }) { tablesMade = true; worker.execute { Synth.warm() } }
        // accounts: every snapshot carries the count of local rebuilds, so a snapshot armed for the next loop only goes
        // in while it was built on the one playing (docs/ACCOUNTS-HOST-B.md)
        val snap = Engine.Snapshot.build(project, lib, live)
        snap.seq = ++snapSeq
        engine.setSnapshot(snap)
        if (sync != null) armDue = true
        syncBakes()
    }

    /* ---------------- synths (SE-11) ---------------- */

    private var tablesMade = false

    /** Simple, Full or Synthipad, for this session. */
    var synthView by mutableStateOf("simple")
    /** Nov 22: a pad with a sound on it takes a second tap before the scratch synth replaces it. -1 = not armed. */
    var replaceArmed by mutableIntStateOf(-1)
    private var armedAt = 0L
    /** A second tap counts only after half a second, so a quick double tap can't overwrite the pad. */
    fun replaceReady(): Boolean = guardClock() - armedAt >= 500
    /** The clock the replace guard reads (a test sets its own). */
    var guardClock: () -> Long = { device.uptimeMillis() }
    fun armReplace(pad: Int) {
        replaceArmed = pad; armedAt = guardClock()
        val token = armedAt
        say("Tap again to replace ${lib.titleOf(project.kit.getOrNull(pad).orEmpty()).ifEmpty { "pad ${pad + 1}" }} with this synth.")
        val me = pad
        main.postDelayed({ if (replaceArmed == me && armedAt == token) replaceArmed = -1 }, 4000)
    }

    /*
     * The Synth tab's own synth (Nov 21 video), on its own pad since the second video (S3): Project.SCRATCH, a slot past
     * the 64 pads in no bank. It plays like any pad (Padiano, Chords, Glide, Hold, Repeat, FX vials, swipes, recording
     * into the loop), and Put on pad moves it, notes and all, onto a real pad, with a fresh copy left to keep playing.
     */
    /** Show the scratch synth even when the picked pad has a synth of its own. */
    var synthScratch by mutableStateOf(false)
    /** Which synth the Synth page's pad tile plays right now (the scratch slot or a pad). */
    var synthTilePad = Project.SCRATCH
    /** The Synth page's keyboard, folded away by the tile's Padiano swipe. */
    var synthKeysHidden by mutableStateOf(false)
    /** The scratch slot always holds a synth: a mess without one gets the first Analog preset. */
    private fun ensureScratch() {
        val k = project.kit[Project.SCRATCH]
        if (k.isNotEmpty() && Project.isSynth(k) && project.synths.containsKey(k)) return
        val key = project.newSynthKey()
        project.synths[key] = Synth.ANALOG.presets.first().copy()
        project.kit[Project.SCRATCH] = key
    }
    fun loadScratch(p: Synth.Patch) { loadSynthPreset(Project.SCRATCH, p) }
    /** The scratch synth onto a pad: its key moves there (recorded notes go with it); a copy stays here to keep playing. */
    fun scratchToPad(pad: Int) {
        if (pad !in 0 until Project.NPADS) return
        val key = project.kit[Project.SCRATCH]
        val sp = project.synths[key] ?: return
        val old = project.kit[pad]
        sync?.hint(com.tideclock.messmachine.cloud.Ops.padPut(pad))
        edit {
            kit[pad] = key
            opts[pad] = opts[Project.SCRATCH]?.copy()
            if (old.isNotEmpty() && Project.isSynth(old) && kit.none { it == old }) synths.remove(old)
            val nk = newSynthKey()
            synths[nk] = sp.copy()
            kit[Project.SCRATCH] = nk
            sel = pad
        }
        synthScratch = false
        notes.trail("scratch synth to pad ${pad + 1}")
        say("${sp.name} is on pad ${pad + 1}. Its knobs are here; Steps and the Padiano play it.")
    }

    /** The synth on a pad, or null. */
    fun synthOn(pad: Int): Synth.Patch? = project.synth(project.kit.getOrNull(pad))

    /** A granular synth's first source: the sound on this pad, else the first sound in the mess, else a long one we ship. */
    private fun defaultGrainSource(pad: Int): String {
        val here = project.kit.getOrNull(pad).orEmpty()
        if (here.isNotEmpty() && !Project.isSynth(here)) return here
        return project.kit.firstOrNull { it.isNotEmpty() && !Project.isSynth(it) } ?: listOf("samples/glass-harp.wav", "samples/tape-wobble-chord.wav").firstOrNull { lib.has(it) }.orEmpty()
    }

    /** The sounds a granular synth can read: every sound on a pad in this mess. */
    fun grainSources(): List<String> = project.kit.filter { it.isNotEmpty() && !Project.isSynth(it) }.distinct()

    /** Point a granular synth at another sound. */
    fun setGrainSource(pad: Int, key: String) {
        val sp = synthOn(pad) ?: return
        edit { sp.src = key }
    }

    /** Put a new synth on a pad (replacing what was there) from a preset, and select it. */
    fun newSynth(pad: Int, preset: Synth.Patch) {
        if (pad !in 0 until Project.NPADS) return
        val key = project.newSynthKey()
        val old = project.kit[pad]
        val made = preset.copy().also { if (it.kind == Synth.GRAIN && it.src.isEmpty()) it.src = defaultGrainSource(pad) }
        sync?.hint(com.tideclock.messmachine.cloud.Ops.padPut(pad))
        edit {
            synths[key] = made
            kit[pad] = key
            if (old.isNotEmpty() && Project.isSynth(old) && kit.none { it == old }) synths.remove(old)
            sel = pad
        }
        notes.trail("synth on pad ${pad + 1}: ${preset.name}")
    }

    /** Turn a knob. Drags pass commit = false until the finger lifts, so one drag is one undo. */
    fun setSynth(pad: Int, id: String, value: Double, commit: Boolean) {
        val sp = synthOn(pad) ?: return
        val old = sp.get(id)
        sp.set(id, snapper.synth(pad, sp, id, value, commit))  // MM-P157: Snap lands pitch on the key and LFO speeds on beat lengths (MM-P175: or glides there)
        if (old != sp.get(id) || commit) changed(commit)
    }

    /** Load a preset's knobs into a pad's synth (the synth keeps its key, so steps and notes stay). */
    fun loadSynthPreset(pad: Int, preset: Synth.Patch) {
        val k = project.kit.getOrNull(pad) ?: return
        if (!Project.isSynth(k)) return
        val keep = project.synths[k]?.src.orEmpty()
        val made = preset.copy().also { if (it.kind == Synth.GRAIN && it.src.isEmpty()) it.src = keep.ifEmpty { defaultGrainSource(pad) } }
        edit { synths[k] = made }
        notes.trail("synth preset ${preset.name}")
    }

    /** The first empty pad in the bank on screen, or -1. */
    fun emptyPadInBank(): Int = (bank * Project.BANK until (bank + 1) * Project.BANK).firstOrNull { project.kit[it].isEmpty() } ?: -1

    /* ---------------- bake (SE-3) ---------------- */

    // its own low-priority thread, so a bake never holds up loading a sound or the audio
    private val baker = device.lowWorker("mess-bake")
    /** Sounds being baked right now. */
    var baking by mutableStateOf<Set<String>>(emptySet())
        private set

    /** "off", "baking", "baked", "too long" or "loading", for the Sample sheet and the Latency screen. */
    fun bakeState(key: String): String {
        if (!project.edit(key).bake) return "off"
        val s = lib.get(key) ?: return "loading"
        return when { key in baking -> "baking"; s.baked != null -> "baked"; s.seconds() > Bake.MAX_SECONDS -> "too long"; bakedBytes() + bakeBytes(s) > BAKE_BUDGET -> "full"; else -> "baking" }
    }

    /** Memory all bakes together may take: 96 MB, a third or less of what Android gives the app on most phones. */
    private val BAKE_BUDGET = 96L shl 20
    private fun bakeBytes(s: Sample): Long = s.data.size.toLong() * 4 * 2 * Bake.RANGE
    private fun bakedBytes(): Long = project.kit.toSet().sumOf { k -> lib.get(k)?.takeIf { it.baked != null }?.let { bakeBytes(it) } ?: 0L }

    /** Bake what is asked for and not baked yet; drop bakes nobody wants, so their memory comes back. */
    private fun syncBakes() {
        for (k in project.kit.toSet()) {
            if (k.isEmpty()) continue
            val s = lib.get(k) ?: continue
            if (s.own) continue // an instrument's keys are its own recordings
            if (!project.edit(k).bake) { if (s.baked != null && k !in baking) s.baked = null; continue }
            if (s.baked != null || k in baking || s.seconds() > Bake.MAX_SECONDS || bakedBytes() + bakeBytes(s) > BAKE_BUDGET) continue
            baking = baking + k
            baker.execute {
                val t0 = device.nanoTime()
                val out = try { Bake.all(s.data, null) } catch (_: Throwable) { null }
                val ms = (device.nanoTime() - t0) / 1_000_000
                main.post {
                    baking = baking - k
                    if (out != null && project.edit(k).bake) { s.baked = out; notes.trail("baked ${lib.titleOf(k)} in $ms ms") }
                    version++
                }
            }
        }
    }

    /** Pads that needed live grain this session and are not baked: what the Latency screen and the CPU pop-up offer. */
    fun grainPadsToBake(): List<Int> = (0 until Project.NPADS).filter { i ->
        val k = project.kit[i]
        k.isNotEmpty() && engine.grainUsed.getOrElse(i) { false } && !project.edit(k).bake && (lib.get(k)?.seconds() ?: 99.0) <= Bake.MAX_SECONDS
    }

    /** Turn bake on for these pads' sounds. */
    fun bakePads(pads: List<Int>) {
        val keys = pads.map { project.kit[it] }.filter { it.isNotEmpty() }.toSet()
        if (keys.isEmpty()) return
        edit { for (k in keys) setEdit(k, edit(k).copy().also { it.bake = true }) }
        say(if (keys.size == 1) "Baking ${lib.titleOf(keys.first())}" else "Baking ${keys.size} sounds")
    }

    /** SE-3: asked once a session when the phone stays busy and live grain is part of why. */
    var cpuAsk by mutableStateOf(false)
    private var cpuAsked = false
    private var busySince = 0L

    /** Make a change to the mess. */
    fun edit(commit: Boolean = true, block: Project.() -> Unit) {
        project.block()
        changed(commit)
    }

    private fun changed(commit: Boolean) {
        version++
        rebuild()
        if (commit) commitUndo()
        scheduleSave()
        loadKit()
        syncChanged(commit)
    }

    /** Changes that should not land in undo: which pad or loop you are looking at. */
    fun view(block: Project.() -> Unit) {
        project.block()
        version++
        rebuild()
        scheduleSave()
    }

    fun setLive(block: Engine.Live.() -> Unit) {
        live.block()
        notes.trail("live rec=${live.rec} click=${live.click} repeat=${live.nr} ${live.arp} ${live.nrRate}")
        liveV++
        rebuild()
    }

    fun say(msg: String) { toast = msg; toastUndo = false; toastRedo = false; toastId++ }
    /** The message after a clear carries an Undo button for its few seconds on screen. */
    var toastUndo by mutableStateOf(false)
    fun sayUndo(msg: String) { toast = msg; toastUndo = true; toastRedo = false; toastId++ }

    /* ---------------- undo ---------------- */

    private fun commitUndo(force: Boolean = false) {
        // Dec 9 (MM-P51): while a take records, any change (a knob, a pad pick) joins the take instead of splitting it,
        // so one Undo always takes back the whole take
        if (!force && taking()) { if (!takeOpen) takeBefore = hist.getOrNull(hi); takeOpen = true; return }
        val j = project.toJson(false)
        if (hi >= 0 && hist[hi] == j) return
        while (hist.size > hi + 1) hist.removeAt(hist.size - 1)
        hist.add(j)
        if (hist.size > 80) hist.removeAt(0)
        hi = hist.size - 1
        undoFlags()
    }

    private fun undoFlags() {
        // accounts: in a mess edited together, Undo takes back your own changes only, and there is no Redo
        val s = sync
        if (s != null && s.shared()) { canUndo = s.canUndo(); canRedo = false; return }
        canUndo = hi > 0; canRedo = hi < hist.size - 1
    }

    fun undo() {
        notes.trail("undo")
        // a take still open (Rec just stopped, or still going) closes first, so Undo takes the whole take back
        if (takeOpen) { takeOpen = false; commitUndo(true); sync?.localChanged(true) }
        val s = sync
        if (s != null && s.shared()) { s.undo(); undoFlags(); return }
        if (hi > 0) { hi--; restore(hist[hi]) }
    }
    /* ---- Dec 9: Undo by the bar, the loop pass, the session and the pad (MM-P51, MM-P52, MM-P53) ---- */

    /** The last saved state before the take now recording (or the last one) began: what a pad's Undo goes back to. */
    private var takeBefore: String? = null
    private var lastTakeBefore: String? = null
    /** The mess at each bar line and each loop top while recording, newest last (since Play was last pressed). */
    private val barMarks = ArrayList<String>()
    private val loopMarks = ArrayList<String>()
    /** The mess when Play was last pressed: what the session Undo (hold) goes back to. */
    private var sessionBefore: String? = null
    /** Undo is being held: a pad tapped now takes back its own hits. Set by the Undo key (App.kt). */
    var undoHeld by mutableStateOf(false)
    /** A pad was taken back during this hold, so letting go does not also take back the session. */
    var undoPadUsed = false

    /** What one tap on Undo takes back (Settings, Playing): change, bar, loop or session. Remembered. */
    var undoTap by mutableStateOf(prefs.getString("undoTap", "change") ?: "change")
    fun pickUndoTap(v: String) { undoTap = v; prefs.edit().putString("undoTap", v).apply(); notes.trail("undo tap $v") }

    /** The Undo key's tap: whatever Settings says a tap takes back. */
    fun undoTapAct() = when (undoTap) { "bar" -> undoBar(); "loop" -> undoLoopPass(); "session" -> undoSession(); else -> { undo(); sayTook("the last change") } }

    private fun undoSessionStart() {
        if (sync?.shared() == true) return
        if (takeOpen) { takeOpen = false; commitUndo(true) }
        sessionBefore = hist.getOrNull(hi) ?: project.toJson(false)
        barMarks.clear(); loopMarks.clear()
    }

    /** Called when the heard step changes: keeps a mark at each bar line and each loop top while recording. */
    private fun undoMarkStep(st: Int) {
        if (st < 0 || !taking() || sync?.shared() == true) return
        if (st % 16 != 0) return
        val j = project.toJson(false)
        barMarks.add(j); if (barMarks.size > 32) barMarks.removeAt(0)
        if (st == 0) { loopMarks.add(j); if (loopMarks.size > 8) loopMarks.removeAt(0) }
    }

    private fun sayTook(what: String) = sayRedo("Took back $what.")

    /** Puts the mess back to a saved state as one new Undo step (a plain Undo puts it back again). */
    private fun backTo(j: String) {
        if (takeOpen) { takeOpen = false; commitUndo(true) }
        project = Project.fromJson(j, lib::has).project
        version++
        rebuild(); restFx(); scheduleSave()
        commitUndo(true)
        syncChanged(true)
    }

    private fun sharedNo(): Boolean {
        if (sync?.shared() != true) return false
        say("In a mess you share, Undo takes back your last change only."); undo(); return true
    }

    /** Swipe left on Undo: the last bar recorded (each swipe goes one bar further back). */
    fun undoBar() {
        notes.trail("undo bar")
        if (sharedNo()) return
        val j = barMarks.removeLastOrNull()
        if (j == null) { say("Nothing recorded by the bar since Play. A tap on Undo takes back the last change."); return }
        backTo(j); sayTook("1 bar")
    }

    /** Swipe right on Undo: the last full loop pass recorded. */
    fun undoLoopPass() {
        notes.trail("undo loop")
        if (sharedNo()) return
        val j = loopMarks.removeLastOrNull()
        if (j == null) { say("No loop pass recorded since Play. A tap on Undo takes back the last change."); return }
        // the bar marks inside that pass go with it
        while (barMarks.isNotEmpty() && barMarks.last() != j) barMarks.removeAt(barMarks.size - 1)
        barMarks.removeLastOrNull()
        backTo(j); sayTook("1 loop pass")
    }

    /** Hold Undo and let go: everything since Play was last pressed, across takes, up to Stop. */
    fun undoSession() {
        notes.trail("undo session")
        if (sharedNo()) return
        val j = sessionBefore
        if (j == null) { say("Nothing since Play to take back."); return }
        barMarks.clear(); loopMarks.clear(); sessionBefore = null
        backTo(j); sayTook("everything since Play")
    }

    /** Hold Undo and tap a pad: that pad's hits from the last take come out; everything else stays. */
    fun undoPad(pad: Int) {
        undoPadUsed = true
        val k = project.kit.getOrNull(pad).orEmpty()
        if (k.isEmpty()) return
        notes.trail("undo pad ${pad + 1}")
        if (sync?.shared() == true) { say("In a mess you share, Undo takes back your last change only."); return }
        val before = (if (takeOpen) takeBefore else lastTakeBefore) ?: takeBefore
        if (before == null) { say("No take to take pad ${pad + 1} out of yet."); return }
        val old = Project.fromJson(before, lib::has).project
        if (takeOpen) { takeOpen = false; commitUndo(true) }
        edit {
            for ((i, P) in pats.withIndex()) {
                val O = old.pats.getOrNull(i)
                fun <T> put(m: MutableMap<String, T>, o: Map<String, T>?) { val v = o?.get(k); if (v == null) m.remove(k) else m[k] = v }
                put(P.steps, O?.steps); put(P.notes, O?.notes); put(P.offs, O?.offs); put(P.acc, O?.acc); put(P.chance, O?.chance); put(P.locks, O?.locks)
            }
        }
        sayRedo("Took pad ${pad + 1} out of the last take.")
    }

    /* ---- Dec 9, stage 2: the loop key (MM-P38), clone (MM-P39), count-in on Play (MM-P54) ---- */

    /** Dec 9: the pad's Edit tray from its FX strip (swipe up mutes now, so this is the way in on the new layout). */
    fun openEditTray(pad: Int) { notes.trail("edit tray from fx ${pad + 1}"); padMenu = -1; if (pad < Project.NPADS && project.sel != pad) selectPad(pad, false); openTray("edit:$pad") }

    /** The loop key is held (a swipe right now clones instead of doubling). */
    var loopHeld by mutableStateOf(false)
    /** The clone picker under the loop key or Clone to. */
    var clonePickerOpen by mutableStateOf(false)
    /** Which control the clone picker hangs under: the top bar's loop key, the strip's, or Clone to. */
    var clonePickerAt by mutableStateOf("key")
    fun openClonePicker(at: String = "key") { if (!opens(Feat.LOOP_SWIPES)) return; notes.trail("clone picker $at"); clonePickerAt = at; clonePickerOpen = true }

    /**
     * The loop key's swipes, from any page: up the next loop, down the one before (MM-P172), left doubles, right clones this loop into the
     * next one and moves you there (MM-P135, Dec 18). Now and Wait moved to a tap on the strip's loop key.
     */
    fun loopKeySwipe(dir: String) {
        if (locked || !opens(Feat.LOOP_SWIPES)) return
        notes.trail("loop key $dir")
        when (dir) {
            // MM-P172 (Dec 22): up and down step through the loops; + bar and - bar stay in the loop sheet
            "up" -> loopKeyStep(1)
            "down" -> loopKeyStep(-1)
            "left" -> { val n = project.pat().len; doubleLoop(); if (project.pat().len != n) sayTop("Doubled: ${project.pat().len / 16} bars, the first half copied.") }
            "right" -> cloneToNext()
        }
    }

    /**
     * MM-P172 (Tyler, Dec 22: "up rather than plus bar and down rather than minus bar should be move forward one, move
     * back one"): the next or the last loop, from the one you are on (or the one waiting for the bar line). Wait and Now
     * work as for a tap on a loop.
     */
    fun loopKeyStep(by: Int) {
        val from = if (pendingSlot >= 0) pendingSlot else project.cur
        val to = from + by
        if (to !in 0 until Project.NSLOTS) { sayTop(if (by > 0) "Loop ${Project.LETTERS[from]} is the last loop." else "Loop A is the first loop."); return }
        pickLoop(to)
        sayTop("Loop ${Project.LETTERS[to]}" + (if (pendingSlot == to) ": it plays at the bar line." else if (project.pats[to].used()) "." else ": empty."))
    }

    /** MM-P135 (Tyler: "pushes you over to the right one loop and clones what you have"): loop A onto B, and you are on B. */
    fun cloneToNext() {
        val from = if (pendingSlot >= 0) pendingSlot else project.cur
        val to = from + 1
        if (to >= Project.NSLOTS) { sayTop("Loop ${Project.LETTERS[from]} is the last loop: nothing to clone it into."); return }
        val had = project.pats[to].used()
        sync?.hint(com.tideclock.messmachine.cloud.Ops.loopCopy(from, to))
        edit { pats[to] = pats[from].copy() }
        pickLoop(to)
        sayTop("Loop ${Project.LETTERS[from]} cloned into ${Project.LETTERS[to]}" + (if (had) " (its old notes replaced: Undo brings them back)." else ".") +
            if (pendingSlot == to) " It plays at the bar line." else "")
    }

    /** MM-P135: a tap on the strip's loop key switches Now and Wait (the old left swipe). */
    fun tapLoopWhen() {
        if (locked) return
        switchLoopAtBar(); notes.trail("loop when ${if (loopAtBar) "wait" else "now"}")
        sayTop(if (loopAtBar) "Wait: a loop you pick starts at the next bar line." else "Now: a loop you pick starts at once.")
    }

    /* ---- Dec 9, stage 3: screen space (MM-P35, MM-P37) ---- */

    /** MM-P35: a swipe down on Bail hides the top bar and the bottom rows; a thin strip at the bottom brings them back. */
    var cleanScreen by mutableStateOf(false)
    fun setClean(on: Boolean) { cleanScreen = on; notes.trail("clean screen $on"); if (on) { loopStripOpen = false; keysBarOpen = false } }

    /** MM-P37: the perform row and the two bottom rows can sit down the left or right edge ("" = the bottom). Remembered. */
    var barsSide by mutableStateOf(prefs.getString("barsSide", "") ?: "")
    fun pickBarsSide(v: String) {
        val side = if (v == "left" || v == "right") v else ""
        barsSide = side; prefs.edit().putString("barsSide", side).apply(); notes.trail("bars side ${side.ifEmpty { "bottom" }}")
        if (side.isNotEmpty() && !dockOpen) switchDockOpen(true)
    }

    /* MM-P48 (Dec 9): the tempo readout's drag and tap tempo */
    /** Tap tempo is listening: each tap on the tempo readout sets the beat. Ends 2 seconds after the last tap (App.kt). */
    var tapMode by mutableStateOf(false)
    var tapModeId by mutableIntStateOf(0)
    fun startTapMode() { taps.clear(); tapMode = true; tapModeId++; notes.trail("tap tempo"); sayTop("Tap tempo: tap the beat on the tempo key.") }
    /** The tempo dragged by d steps; commit at the end of the drag so the whole drag is one Undo. */
    fun nudgeBpm(d: Int, commit: Boolean) = edit(commit) { bpm = (bpm + d).coerceIn(60, 180) }

    /** The loop letter the music is in right now (-1 when stopped). */
    fun playingLetter(): Int = if (playing && heardPat >= 0) heardPat else -1

    /** A message that belongs to the top bar (the count-in, the loop key): shown just under it, for a few seconds. */
    var topToast by mutableStateOf<String?>(null)
    var topToastId by mutableIntStateOf(0)
    fun sayTop(msg: String) { topToast = msg; topToastId++ }

    /** A message with Redo on it for its few seconds (the toast's button reads Undo or Redo). */
    var toastRedo by mutableStateOf(false)
    private fun sayRedo(msg: String) {
        // after a plain Undo the message offers Redo; after a bar, loop, session or pad Undo (a new step) it offers Undo
        val shared = sync?.shared() == true
        toast = msg; toastRedo = canRedo && !shared; toastUndo = !toastRedo && canUndo && !shared; toastId++
    }

    fun redo() {
        notes.trail("redo")
        if (sync?.shared() == true) return
        if (hi < hist.size - 1) { hi++; restore(hist[hi]) }
    }

    private fun restore(j: String) {
        project = Project.fromJson(j, lib::has).project
        version++
        rebuild()
        restFx()
        scheduleSave()
        undoFlags()
        syncChanged(true)
    }

    private fun replaceProject(p: Project, id: String?) {
        syncClose()
        sharedView = false
        if (playing) engine.stop()
        project = p
        fileId = id
        prefs.edit().putString("fileId", id).apply()
        // MM-P14: sets the mess carries join your chord list (said after the open's own message)
        adoptCarriedSets(p).takeIf { it.isNotEmpty() }?.let { msg -> main.postDelayed({ say(msg.trim()) }, 1800) }
        bank = p.sel / Project.BANK
        page = 0
        hist.clear(); hi = -1
        commitUndo()
        version++
        rebuild()
        restFx()
        scheduleSave()
        loadKit()
    }

    /* ---------------- the playhead, recorded hits ---------------- */

    /** Called every frame by the UI. */
    private var lastFrame = 0L
    private var winStart = 0L
    private var frames = 0
    private var slow = 0
    private var worst = 0L
    /** Screen smoothness over the last 10 seconds: frames, slow frames (over 33 ms), worst gap. */
    var uiPerf = "measuring"
        private set

    fun tick(now: Long) {
        phoneCheckTick(now)
        if (lastFrame != 0L) {
            val dt = now - lastFrame
            frames++
            if (dt > 33_000_000L) slow++
            if (dt > 50_000_000L) audio.lastSlowFrameNanos = device.nanoTime()
            if (dt > worst) worst = dt
        }
        lastFrame = now
        engine.countUi.let { if (it != countNow) countNow = it }
        mouthTick()
        vocal.tick()
        jam.tick(now)
        pedalTick()
        if (kidsMode) kidsTick()
        if (winStart == 0L) winStart = now
        if (now - winStart > 10_000_000_000L) {
            val secs = (now - winStart) / 1e9
            uiPerf = "${fmt(frames / secs, 0)} fps, $slow slow frames, worst ${worst / 1_000_000} ms"
            // the CPU pop-up: over 70% of each block's time for 20 seconds, with live grain playing and pads to bake
            if (audio.load() > .7 && engine.grainVoices() > 0) { if (busySince == 0L) busySince = now } else busySince = 0L
            if (!cpuAsked && busySince != 0L && now - busySince >= 20_000_000_000L && grainPadsToBake().isNotEmpty()) { cpuAsked = true; cpuAsk = true; notes.trail("cpu pop-up at ${(audio.load() * 100).toInt()}%") }
            winStart = now; frames = 0; slow = 0; worst = 0
        }
        val p = engine.heard()
        if (playing != p.playing) playing = p.playing
        backgroundPlay(playing)
        val st = if (p.playing) p.step else -1
        if (heardStep != st) { heardStep = st; if (recHold.isNotEmpty() && st != recStep) { writeMoves(); if (sync != null) changed(false) else rebuild() }; undoMarkStep(st) }
        if (heardPat != p.pat) heardPat = p.pat
        beat.tick(now)  // MM-P141: the visual click and a take's count-in
        pulse.tick(now)  // MM-P168: pads pulse as the loop plays them
        snapper.tick()  // MM-P175: Snap Glide settles
        // a loop picked while playing changes on the last step of the bar, so the next bar starts on it
        if (pendingSlot >= 0 && (!p.playing || (st >= 0 && st % 16 == 15))) { val k = pendingSlot; pendingSlot = -1; selectSlot(k) }
        if (heardSong != p.songPos) heardSong = p.songPos
        if (p.playing && project.songMode && follow && p.pat >= 0 && p.pat != project.cur) {
            project.cur = p.pat
            version++
        }
        var any = false
        capture.tick()  // MM-P226: a Capture's hits land here, as one change
        while (true) {
            val ev = engine.pollRec() ?: break
            applyRec(ev)
            any = true
        }
        if (hitNew.size > 64) hitNew.keys.take(32).toList().forEach { hitNew.remove(it) }
        if (any) { if (taking()) { changed(false); if (!takeOpen) takeBefore = hist.getOrNull(hi); takeOpen = true } else changed(true) }
        if (takeOpen && !taking()) { takeOpen = false; lastTakeBefore = takeBefore; commitUndo(true); sync?.localChanged(true); undoFlags() }
        syncTick()
    }

    /** One recorded hit or note into the mess, as Rec writes it (MM-P226: Capture writes its hits through here too). */
    internal fun applyRec(ev: Engine.RecEvent) {
        val P = project.pats[ev.pat]
        if (ev.type == Engine.RecEvent.STEP) {
            // remember, per hit, whether it turned the step on, so a swipe takes back only its own hit
            if (ev.hit != 0) hitNew[ev.hit] = !P.step(ev.key, ev.step)
            P.setStep(ev.key, ev.step, true); P.setStrength(ev.key, ev.step, ev.strength())
        }
        else if (ev.type == Engine.RecEvent.OFF) {
            val t = ev.step.mod(P.len * Project.TICKS)
            if (ev.hit != 0) hitNew[ev.hit] = !(if (t % Project.TICKS == 0) P.step(ev.key, t / Project.TICKS) else P.hasOff(ev.key, ev.step))
            P.addOff(ev.key, ev.step)
        }
        else if (ev.type == Engine.RecEvent.CANCEL) {
            if (hitNew.remove(ev.hit) == true) {
                if (ev.len == 1) { val t = ev.step.mod(P.len * Project.TICKS); if (t % Project.TICKS == 0) P.setStep(ev.key, t / Project.TICKS, false) else P.removeOff(ev.key, ev.step) }
                else P.setStep(ev.key, ev.step, false)
            }
        }
        else {
            val notes = P.notes(ev.key)
            for (q in ev.pitches!!) {
                notes.removeAll { it.s == ev.step && it.p == q }
                notes.add(Project.Note(ev.step, q, ev.len))
            }
        }
    }

    /** Build 105: while Rec plays, everything recorded is one take, and one Undo takes the whole take back. */
    private var takeOpen = false
    /** Recorded hits by press, and whether each turned its step on (for a swipe taking it back). Main thread only. */
    private val hitNew = LinkedHashMap<Int, Boolean>()
    private fun taking() = live.rec && playing

    /* ---------------- transport ---------------- */

    fun togglePlay() {
        notes.trail(if (playing) "pause" else "play")
        if (playing) { engine.pause(); playing = false }
        else {
            if (project.songMode && project.songLen() == 0) view { songMode = false }
            follow = true
            undoSessionStart()
            // Nov 22 (Tyler: a count-in): with Rec on, a start from the top clicks in first (a paused loop just goes on)
            engine.play(if (live.rec) countInBars * 16 else 0); playing = true
        }
    }

    /** Count-in before a recording starts: off, 1 or 2 bars. Remembered. MM-P141: mic takes count in too (Beat.kt). */
    var countInBars by mutableStateOf(prefs.getInt("countIn", 1))
    fun cycleCountIn() { countInBars = (countInBars + 1) % 3; prefs.edit().putInt("countIn", countInBars).apply()
        sayTop(if (countInBars == 0) "No count-in." else "Recordings count in ${countInBars} bar${if (countInBars > 1) "s" else ""} first: the loop with Rec on, and mic takes.") }
    /** MM-P141: the visual click and the count-in for every recording. */
    val beat by lazy { Beat(this, prefs) }
    /** MM-P168: pads pulse when they sound (PadPulse.kt). */
    val pulse by lazy { PadPulse(this) }
    /** Tyler's Repeat key, Dec 22: tap, four swipes and a hold, each remappable (RepeatSwipes.kt). */
    val repeatKey by lazy { RepeatSwipes(this, prefs) }
    /** The metronome. On out of the box (Tyler, Nov 22) and remembered. */
    fun switchClick() { if (!live.click && huntLocked(Hunt.Gate.CLICK)) return; setLive { click = !click }; prefs.edit().putBoolean("click", live.click).apply() }

    /** Stop; pressed again while already stopped it hushes everything (the Hush button is gone). */
    fun stop() {
        if (!playing) { engine.stop(); hush("Stopped and hushed: held notes, effects and filters all let go."); return }
        notes.trail("stop"); engine.stop(); playing = false
    }

    fun setBpm(v: Int) = edit { bpm = v.coerceIn(60, 180) }

    private val taps = ArrayList<Long>()
    fun tapTempo() {
        val now = device.nowMillis()
        if (taps.isNotEmpty() && now - taps.last() > 2000) taps.clear()
        taps.add(now)
        if (taps.size > 5) taps.removeAt(0)
        if (taps.size >= 2) {
            val avg = (taps.last() - taps.first()) / (taps.size - 1).toDouble()
            setBpm(jround(60000 / avg).toInt())
        }
    }

    /* ---------------- pads and keys ---------------- */

    fun selKey(): String = project.kit[project.sel]

    /**
     * Does this pad's sound last as long as the finger stays down (a synth, Sustain, gate, a looped sound)?
     * On such a pad a long press is playing, not asking for the menu, so holding it never opens the menu:
     * the bank row's button reads Menu for it instead.
     */
    fun soundsWhileHeld(pad: Int): Boolean {
        val k = project.kit.getOrNull(pad).orEmpty()
        if (k.isEmpty()) return false
        return Project.isSynth(k) || project.edit(k).holds()
    }

    /**
     * Menu's Move: the next pad you tap takes this pad's sound (a pad with a sound trades places). It replaced
     * hold-and-slide, which went with the hold menu (build 84).
     */
    var swapFrom by mutableIntStateOf(-1)

    fun armSwap(pad: Int) {
        swapFrom = pad
        say("Tap the pad to move it to. A pad with a sound trades places with it.")
    }

    /** Step mode: a pad flips its step of the bar on screen, for the picked sound. */
    fun stepPadTap(d: Int) {
        val k = selKey()
        if (k.isEmpty()) { say("Pick a pad with a sound first (Pads), then Step."); return }
        toggleStep(k, page * 16 + d)
    }

    /** emptyTop: on an empty pad, whether the touch was above the slash (record) or below it (pick a sound). */
    fun padDown(d: Int, emptyTop: Boolean? = null) {
        // MM-P78: in Hunt, pads 5 to 16 open at level 2
        if (!keysMode && bank * Project.BANK + d >= 4 && huntLocked(Hunt.Gate.BANK_FULL)) { downIds[d] = -1; return }
        if (!keysMode && singBadge.take(this, bank * Project.BANK + d)) { downIds[d] = -1; return }
        // Dec 9 (MM-P52): with Undo held, a pad takes back its own hits from the last take
        if (undoHeld && !keysMode) { undoPad(bank * Project.BANK + d); downIds[d] = -1; return }
        if (midiMapOn) midiAim(MidiTarget("pad", d))
        if (swapFrom >= 0 && !keysMode) {
            val from = swapFrom
            val to = bank * Project.BANK + d
            swapFrom = -1
            if (from != to) swapPads(from, to) else say("Move cancelled.")
            downIds[d] = -1
            return
        }
        if (keysMode) {
            val pad = project.sel
            if (project.kit[pad].isEmpty()) { say("Pick a pad with a sound first. The keys play whichever pad you picked last."); return }
            val p = Theory.keyNote(d, project.scale, project.root)
            val ps = voiced(pad, Theory.chordOf(p, keyIdx(d), chordMode, project.scale, project.root))
            lastChord = if (ps.size > 1) Theory.chordLabel(p, keyIdx(d), chordMode, project.scale, project.root) + " · " + Theory.chordNotes(ps) else Theory.noteName(p)
            val kid = 2000 + pad * 32 + (p + 12)
            downIds[d] = kid
            notes.trail("key ${Theory.noteName(p)}")
            melodicDown(kid, pad, ps)
            return
        }
        if (stepMode) { stepPadTap(d); downIds[d] = -1; return }
        // Mute mode (Nov 21): the pads are mute switches while MUTE is held or on
        if (muting) { togglePadMute(bank * Project.BANK + d); downIds[d] = -1; return }
        if (levelsPad >= 0) {
            val id = 4000 + d
            downIds[d] = id
            engine.down(id, levelsPad, intArrayOf(0), false, false, if (hitVel >= 0) hitVel else (d + 1) / 16f)
            return
        }
        val i = bank * Project.BANK + d
        if (project.sel != i) { project.sel = i; selV++; scheduleSave() }
        if (project.kit[i].isEmpty()) {
            // note #14: the slash. Above it records (tap again to stop, or hold to record); below it picks a sound.
            // A pad recording right now stops from either side
            if ((micOn && micPad == i) || emptyTop == true) {
                if (!micOn || micPad == i) { askRecord(i); holdRecPad = if (recordHold && micOn) i else -1 }
                return
            }
            overlay = Overlay.Picker(i); return
        }
        notes.trail("pad ${i + 1}")
        // Drop held: a pad you hit now stays in
        project.dropKeep?.let { keep -> if (keep.add(project.kit[i])) rebuild() }
        // Hold latches grid pads too, under their own ids (1000 + pad), so a latch survives a bank switch
        if (holdOn) { val id = 1000 + i; downIds[d] = id; melodicDown(id, i, intArrayOf(0), mel = false); return }
        downIds[d] = d
        pulse.hit(i)
        engine.down(d, i, intArrayOf(0), false, false, hitVel)
    }

    /** Build 108: how hard the hit being handled was (a MIDI key's velocity), or -1 for a plain tap. */
    private var hitVel = -1f

    /**
     * Build 108: 16 Levels. One pad's sound fills all 16 pads, softest on pad 1, hardest on pad 16, so a touch
     * screen can play dynamics; recorded hits keep their level as ghost, normal or accent steps. -1 = off.
     */
    var levelsPad by mutableIntStateOf(-1)
        private set
    fun switchLevels(pad: Int = project.sel) {
        if (levelsPad >= 0) { levelsPad = -1; say("16 Levels off: your pads are back."); return }
        if (project.kit.getOrNull(pad).isNullOrEmpty()) { say("Pick a pad with a sound first."); return }
        keysMode = false; stepMode = false
        levelsPad = pad
        notes.trail("16 levels on pad ${pad + 1}")
        say("16 Levels: pad 1 is softest, pad 16 hits hardest.")
    }

    /** An empty pad waits for a still tap's lift (Nov 21), unless a mode uses the touch itself or a take is running on it. */
    fun emptyActsOnLift(d: Int): Boolean {
        val i = bank * Project.BANK + d
        return project.kit[i].isEmpty() && !keysMode && !stepMode && levelsPad < 0 && swapFrom < 0 && !midiMapOn && !recordHold && !(micOn && micPad == i)
    }

    /**
     * Nov 22 (Tyler: a swipe cancels its own hit, without adding latency): the hit still sounds the moment the finger
     * lands; once the finger has travelled far enough to be a swipe, its sound fades out in a few milliseconds and a
     * recorded hit is taken back. Only plain pad hits: keys, levels and held pads are left alone.
     */
    fun cancelPadHit(d: Int) {
        if (d !in 0 until 16) return
        val id = downIds[d]
        if (id !in 0 until 16) return
        engine.cancel(id)
        downIds[d] = -1
        pulse.clear(bank * Project.BANK + d)  // Fix list D22: no white pulse over the swipe's wash
        notes.trail("swipe cancelled pad ${bank * Project.BANK + d + 1}")
    }

    fun padUp(d: Int) {
        val i = bank * Project.BANK + d
        if (recordHold && holdRecPad == i && micOn && micPad == i) { holdRecPad = -1; bench.stopMic() }
        val id = downIds[d]
        if (id >= 4000) engine.up(id) else if (id >= 1000) melodicUp(id) else if (id >= 0) engine.up(id)
        downIds[d] = -1
    }

    fun keyLabel(d: Int): String {
        val p = Theory.keyNote(d, project.scale, project.root)
        return Theory.chordLabel(p, keyIdx(d), chordMode, project.scale, project.root)
    }

    /**
     * A Keys-mode pad's place counted from the bottom left (the lowest note), the way the notes run. With a chord
     * set on, pads 1 to 8 are its slots and the top two rows the same slots an octave up (build 84, note #18).
     */
    fun keyIdx(d: Int): Int = (3 - d / 4) * 4 + d % 4

    fun keyOffset(d: Int): Int = Theory.keyNote(d, project.scale, project.root)

    // ---- MIDI in (MM-12): notes 36 to 51 are pads 1 to 16 of this bank, the rest play the selected pad as keys ----
    private val midiHeld = HashMap<Int, Int>()
    private val midiHeldT = HashMap<Int, MidiTarget>()
    /** Build 108: a MIDI key's velocity (1..127) plays and records how hard it was hit. */
    fun midiDown(note: Int, vel: Int) {
        hitVel = (vel.coerceIn(1, 127) / 127f)
        // fix list F6: MIDI has no touch screen delay, so the Rec trim leaves its presses alone
        engine.trimOff = true
        try { midiDown(note) } finally { hitVel = -1f; engine.trimOff = false }
    }

    fun midiDown(note: Int) {
        phoneCheckMidi(note, true)
        if (midiMapOn) {
            // a key already taught Shift still works as Shift while mapping, so second jobs can be taught with it held
            val ex = midiNotes[pageKey(note)]
            if (ex != null && ex.kind == "act" && ex.id == "shift" && midiCursor?.kind != "act") { midiShift = true; midiHeldT[note] = ex; return }
            midiLearnNote(note); return
        }
        val t = midiNotes[layerKey(note)] ?: midiNotes[pageKey(note)]
        if (t != null) { midiPlay(note, t); return }
        if (midiPage != 0) return
        if (note in 36..51) { if (midiPadSounds(note - 36)) padDown(note - 36); return }
        val pad = project.sel
        if (project.kit[pad].isEmpty()) { say("MIDI: pick a pad with a sound first; keys play the selected pad."); return }
        val p = (note - 60).coerceIn(-36, 36)
        val kid = 3000 + note
        midiHeld[note] = kid
        melodicDown(kid, pad, intArrayOf(p))
    }
    fun midiUp(note: Int) { phoneCheckMidi(note, false); engine.trimOff = true; try { midiUpNow(note) } finally { engine.trimOff = false } }
    private fun midiUpNow(note: Int) {
        val t = midiHeldT.remove(note)
        if (t != null) {
            when (t.kind) { "pad" -> padUp(t.a); "key" -> pianoUp(t.a, t.b); "slot" -> slotUp(t.a, t.b); "act" -> if (t.id == "shift") midiShift = false }
            return
        }
        val kid = midiHeld.remove(note)
        if (kid != null) { melodicUp(kid); return }
        if (midiMapOn || midiNotes.containsKey(layerKey(note)) || midiNotes.containsKey(pageKey(note)) || midiPage != 0) return
        if (note in 36..51) padUp(note - 36)
    }

    /**
     * A controller key only plays pads that have a sound: a finger on an empty pad opens the jars (or starts the
     * mic), and a stray key on the controller should never pop a sheet open in the middle of playing.
     */
    private fun midiPadSounds(d: Int): Boolean = keysMode || levelsPad >= 0 || project.kit[bank * Project.BANK + d].isNotEmpty()

    /** A mapped key plays what it was taught: a pad like a finger on it, or one Padiano key (chords and Hold included). */
    private fun midiPlay(note: Int, t: MidiTarget) {
        when (t.kind) {
            "pad" -> if (midiPadSounds(t.a)) { midiHeldT[note] = t; padDown(t.a) }
            "key" -> if (project.kit.getOrNull(t.a).orEmpty().isNotEmpty()) { midiHeldT[note] = t; pianoDown(t.a, t.b) }
            "slot" -> if (project.kit.getOrNull(t.a).orEmpty().isNotEmpty()) { midiHeldT[note] = t; slotDown(t.a, t.b, (padianoBase[t.a] ?: 0).floorDiv(12)) }
            "act" -> { midiHeldT[note] = t; midiAct(t.id) }
        }
    }

    /* ---------------- MIDI round two: buttons, pages, Shift, and knobs for more than synths ---------------- */

    /** MIDI map pages A to D (Tyler's banks): the same controller keys and knobs do other things on each page. */
    var midiPage by mutableIntStateOf(0)
        private set
    /** A controller button taught Shift is down: keys and knobs play their second job (or their first, if none). */
    var midiShift by mutableStateOf(false)
        private set
    private fun pageKey(n: Int) = midiPage * 2 * 128 + n
    private fun layerKey(n: Int) = (midiPage * 2 + (if (midiShift) 1 else 0)) * 128 + n

    fun midiPageTo(p: Int) { midiPage = p.coerceIn(0, 3); midiLast = "Page ${"ABCD"[midiPage]}."; if (!midiMapOn) say("MIDI page ${"ABCD"[midiPage]}") }

    /** What a key's or knob's place on the map reads as: "C5", "B·C5" on page B, "C5 ⇧" with Shift. */
    fun midiKeyName(k: Int, cc: Boolean): String {
        val layer = k / 128
        val n = k % 128
        return (if (layer / 2 > 0) "${"ABCD"[layer / 2]}·" else "") + (if (cc) "CC $n" else Theory.noteName(n - 60)) + if (layer % 2 == 1) " ⇧" else ""
    }

    /** The buttons a controller key or button can press. */
    val midiActs = listOf(
        "play" to "Play / pause", "stop" to "Stop", "rec" to "Rec", "undo" to "Undo", "hold" to "Hold", "repeat" to "Repeat",
        "chords" to "Chords on or off", "pack" to "Pack (the picked pad)", "bank0" to "Bank 1", "bank1" to "Bank 2", "bank2" to "Bank 3",
        "bank3" to "Bank 4", "nextloop" to "Next loop", "pageA" to "Map page A", "pageB" to "Map page B", "pageC" to "Map page C",
        "pageD" to "Map page D", "shift" to "Shift (held)", "octup" to "Padiano octave up", "octdown" to "Padiano octave down",
    )

    /** A mapped button pressed. */
    fun midiAct(id: String) {
        notes.trail("midi act $id")
        when (id) {
            "play" -> togglePlay()
            "stop" -> stop()
            "rec" -> setLive { rec = !rec }
            "undo" -> undo()
            "hold" -> switchHold()
            "repeat" -> setLive { nr = !nr }
            "chords" -> toggleChords()
            "pack" -> togglePack(project.sel)
            "nextloop" -> selectSlot((project.cur + 1) % Project.LETTERS.length)
            "shift" -> midiShift = true
            "octup" -> shiftPadiano(project.sel, 12)
            "octdown" -> shiftPadiano(project.sel, -12)
            else -> when {
                id.startsWith("bank") -> id.removePrefix("bank").toIntOrNull()?.let { bank = it.coerceIn(0, 3) }
                id.startsWith("page") -> midiPageTo("ABCD".indexOf(id.removePrefix("page")))
            }
        }
    }

    /** The map's Buttons picker: the next controller key or button presses this. */
    fun midiAimAct(id: String) { if (midiMapOn) { midiCursor = MidiTarget("act", 0, 0, id); midiLastCc = -1 } }

    /** Pitch bend from the controller's wheel moves the dock's pitch wheel (no mapping needed). */
    fun midiBend(v: Float) = pitchWheel(v, kotlin.math.abs(v) > .01f)

    private val midiCcLast = HashMap<Int, Int>()

    /* ---------------- MIDI map: teach a controller which pad, key or knob each of its keys and knobs plays ---------------- */

    /** Controller key (MIDI note number) to a pad or a Padiano key. */
    val midiNotes = mutableStateMapOf<Int, MidiTarget>()
    /** Controller knob or slider (MIDI CC number) to a synth knob. */
    val midiKnobs = mutableStateMapOf<Int, MidiTarget>()
    /** The MIDI map panel is up: what you touch on screen is aimed at, and the next key or knob on the controller lands there. */
    var midiMapOn by mutableStateOf(false)
        private set
    /** Where the next key or knob from the controller lands; null when there is nowhere left to go. */
    var midiCursor by mutableStateOf<MidiTarget?>(null)
        private set
    /** The panel's last line: what was just mapped, or what to do. */
    var midiLast by mutableStateOf("")
        private set
    private var midiLastCc = -1
    /**
     * Run: a key lands and the place moves on by itself (the first way). One at a time: a key lands and the map waits
     * for you to tap the next target (note #19).
     */
    var midiRun by mutableStateOf(prefs.getBoolean("midiRun", true))
        private set

    fun switchMidiRun(v: Boolean) { midiRun = v; prefs.edit().putBoolean("midiRun", v).apply() }

    /** Take one key or knob off the map (the MIDI map list, note #19). */
    fun midiForget(note: Int?, cc: Int?) {
        if (note != null) midiNotes.remove(note)
        if (cc != null) midiKnobs.remove(cc)
        saveMidiMap()
        midiLast = if (note != null) "${midiKeyName(note, false)} is off the map." else "${midiKeyName(cc ?: 0, true)} is off the map."
    }

    /** Teach one target again: it comes off the map and the next key or knob lands on it. */
    fun midiReteach(note: Int?, cc: Int?) {
        val t = (if (note != null) midiNotes[note] else null) ?: (if (cc != null) midiKnobs[cc] else null) ?: return
        midiForget(note, cc)
        midiCursor = t
        midiLastCc = -1
        midiLast = if (cc != null) "Turn the knob for ${midiLabel(t).replaceFirstChar { it.lowercase() }}." else "Press the key for ${midiLabel(t).replaceFirstChar { it.lowercase() }}."
    }

    init {
        for (part in (prefs.getString("midiNotes", "") ?: "").split(";")) {
            val kv = part.split("=")
            if (kv.size == 2) { val n = kv[0].toIntOrNull(); val t = MidiTarget.parse(kv[1]); if (n != null && t != null) midiNotes[n] = t }
        }
        for (part in (prefs.getString("midiKnobs", "") ?: "").split(";")) {
            val kv = part.split("=")
            if (kv.size == 2) { val n = kv[0].toIntOrNull(); val t = MidiTarget.parse(kv[1]); if (n != null && t != null) midiKnobs[n] = t }
        }
    }

    private fun saveMidiMap() {
        prefs.edit()
            .putString("midiNotes", midiNotes.entries.joinToString(";") { "${it.key}=${it.value.code()}" })
            .putString("midiKnobs", midiKnobs.entries.joinToString(";") { "${it.key}=${it.value.code()}" })
            .apply()
    }

    /*
     * Nov 29 (Tyler's review: "these pages I think are different setups ... I think it should just be like presets"):
     * a whole map saved under a name, loaded with one tap. Kept on the phone (prefs "midiPresets": name to the same
     * note and knob codes the live map saves).
     */
    var midiPresetName by mutableStateOf(prefs.getString("midiPresetName", "") ?: "")
        private set
    /** Folded down to one row (Nov 29: "go down but still be active so I can press buttons that it's hiding"). */
    var midiMapTucked by mutableStateOf(false)
    private fun midiPresetsRaw(): MutableMap<String, Any?> = try {
        LinkedHashMap(Json.map(Json.parse(prefs.getString("midiPresets", "") ?: "")))
    } catch (_: Exception) { LinkedHashMap() }
    fun midiPresetNames(): List<String> = midiPresetsRaw().keys.toList()
    private fun midiCodes(): Map<String, Any?> = mapOf(
        "notes" to midiNotes.entries.joinToString(";") { "${it.key}=${it.value.code()}" },
        "knobs" to midiKnobs.entries.joinToString(";") { "${it.key}=${it.value.code()}" })
    /** Saves the map as it is under a new name (Setup 1, 2...; a controller's name when the app knows it). */
    fun saveMidiPreset(base: String = "") {
        val all = midiPresetsRaw()
        val stem = base.ifEmpty { "Setup" }
        var n = 1; while ("$stem $n" in all) n++
        val name = "$stem $n"
        all[name] = midiCodes()
        prefs.edit().putString("midiPresets", Json.write(all)).putString("midiPresetName", name).apply()
        midiPresetName = name
        midiLast = "Saved as $name."
        notes.trail("midi preset save")
    }
    fun loadMidiPreset(name: String) {
        val p = midiPresetsRaw()[name] as? Map<*, *> ?: return
        midiNotes.clear(); midiKnobs.clear()
        for (part in (p["notes"] as? String ?: "").split(";")) { val kv = part.split("="); if (kv.size == 2) { val n = kv[0].toIntOrNull(); val t = MidiTarget.parse(kv[1]); if (n != null && t != null) midiNotes[n] = t } }
        for (part in (p["knobs"] as? String ?: "").split(";")) { val kv = part.split("="); if (kv.size == 2) { val n = kv[0].toIntOrNull(); val t = MidiTarget.parse(kv[1]); if (n != null && t != null) midiKnobs[n] = t } }
        saveMidiMap()
        midiPresetName = name
        prefs.edit().putString("midiPresetName", name).apply()
        midiLast = "$name: ${midiNotes.size} keys and ${midiKnobs.size} knobs."
        notes.trail("midi preset load")
    }
    fun deleteMidiPreset(name: String) {
        val all = midiPresetsRaw(); all.remove(name)
        prefs.edit().putString("midiPresets", Json.write(all)).apply()
        if (midiPresetName == name) { midiPresetName = ""; prefs.edit().putString("midiPresetName", "").apply() }
        midiLast = "$name deleted."
    }

    /**
     * Nov 29 (Tyler: "if you can auto map as much as possible ... the Akai MPK Mini"): a controller the app knows gets
     * a ready map the first time it plugs in, while nothing is mapped yet. The MPK Mini's pads already hit pads 1 to 8
     * (notes 36 to 43, the app's default); its eight knobs (CC 70 to 77 on the mk3) become pads 1 to 8's volumes.
     * Saved as a preset named after it. Returns what to tell the player, or null for a controller it does not know.
     */
    fun midiDeviceConnected(name: String): String? {
        val n = name.lowercase()
        if (!(n.contains("mpk") && n.contains("mini"))) return null
        if (midiNotes.isNotEmpty() || midiKnobs.isNotEmpty()) return null
        for (i in 0 until 8) midiKnobs[70 + i] = MidiTarget("vol", i)
        saveMidiMap()
        saveMidiPreset("MPK Mini")
        notes.trail("midi auto-map mpk mini")
        return "MPK Mini found: its pads play pads 1 to 8 and its knobs are their volumes. Change it in the MIDI map."
    }

    fun switchMidiMap(v: Boolean = !midiMapOn) {
        if (v && huntLocked(Hunt.Gate.SYNTH_FULL_MIDI)) return
        if (v && !opens(Feat.MIDI)) return
        midiMapOn = v
        midiLastCc = -1
        notes.trail("midi map ${if (v) "on" else "off"}")
        if (v) {
            midiMapTucked = false
            // starts on the first pad, so sixteen keys in a row map the whole bank; touch anything else to start there
            midiCursor = MidiTarget("pad", 0)
            midiLast = "Each key lands on the next pad: right, then down. Touch anything to start there."
        } else midiCursor = null
    }

    /** Touching a pad, a Padiano key or a synth knob while the map is up: the next key or knob lands here. */
    fun midiAim(t: MidiTarget) {
        if (!midiMapOn) return
        midiCursor = t
        midiLastCc = -1
    }

    /** What a target is called on the panel. */
    fun midiLabel(t: MidiTarget): String = when (t.kind) {
        "pad" -> "Pad ${bank * Project.BANK + t.a + 1}"
        "key" -> "Pad ${t.a + 1}, key ${Theory.noteName(t.b)}"
        "slot" -> "Pad ${t.a + 1}, chord ${t.b + 1}"
        "act" -> midiActs.firstOrNull { it.first == t.id }?.second ?: t.id
        "fx" -> "Pad ${t.a + 1}, ${FX_STRIP.firstOrNull { it.first == t.b }?.second ?: "FX"} fader"
        "wheel" -> "the pitch wheel"
        "dock" -> "the dock's " + (if (t.id == "res") "resonance" else "filter")
        "lfo" -> "Pad ${t.a + 1}, LFO " + (if (t.id == "rate") "rate" else "depth")
        "tempo" -> "the tempo"
        "xy" -> "Pad ${t.a + 1}, XY " + (if (t.id == "y") "up and down" else "across")
        "vol" -> "Pad ${t.a + 1}, volume"
        else -> "Pad ${t.a + 1}, ${synthOn(t.a)?.kind?.params?.firstOrNull { it.id == t.id }?.name ?: t.id} knob"
    }

    /** The controller key or knob mapped to a target, as text ("C5", "CC 74"), or "" when nothing is. */
    fun midiMappedTo(t: MidiTarget): String =
        midiNotes.entries.firstOrNull { it.value == t }?.let { midiKeyName(it.key, false) }
            ?: midiKnobs.entries.firstOrNull { it.value == t }?.let { midiKeyName(it.key, true) } ?: ""

    /** The synth knobs of a pad in the order the Synth tab shows them (Simple shows fewer). */
    private fun midiKnobOrder(pad: Int): List<String> {
        val sp = synthOn(pad) ?: return emptyList()
        val all = sp.kind.params.filter { it.id != "mode" && it.id != "model" }
        if (synthView != "full") return all.filter { it.simple }.map { it.id }
        return all.map { it.group }.distinct().flatMap { g -> all.filter { it.group == g } }.map { it.id }
    }

    /** One step on: the pad to the right (then the next row down), the next key up, the next knob. */
    private fun midiNext(c: MidiTarget): MidiTarget? = when (c.kind) {
        "act", "fx", "wheel", "dock", "lfo", "tempo", "vol" -> null
        // XY takes two knobs: across first, then up and down
        "xy" -> if (c.id != "y") c.copy(id = "y") else null
        "slot" -> if (c.b + 1 < Theory.setSize(chordMode)) c.copy(b = c.b + 1) else null
        "pad" -> if (c.a < Project.BANK - 1) c.copy(a = c.a + 1) else null
        "key" -> {
            var p = c.b + 1
            if (inKeyOnly && project.scale != "Chromatic") while (p <= 48 && !Theory.inScale(p, project.scale, project.root)) p++
            if (p > 48) null else c.copy(b = p)
        }
        else -> { val o = midiKnobOrder(c.a); val i = o.indexOf(c.id); if (i < 0 || i + 1 >= o.size) null else c.copy(id = o[i + 1]) }
    }

    fun midiSkip() { midiCursor = midiCursor?.let { midiNext(it) }; midiLastCc = -1 }

    private fun midiLearnNote(note: Int) {
        val c = midiCursor
        if (c == null) { midiLast = "Tap a pad, a Padiano key or a synth knob first."; return }
        if (c.kind == "knob") { midiLast = "A knob wants a knob or slider. For keys, tap a pad or a Padiano key."; return }
        if (c.kind != "pad" && c.kind != "key" && c.kind != "slot" && c.kind != "act") { midiLast = "That one wants a knob or slider. For keys, tap a pad, a Padiano key or a chord box."; return }
        // one job per controller key (per page, and per Shift): the newest wins
        midiNotes[layerKey(note)] = c
        saveMidiMap()
        midiLast = "${Theory.noteName(note - 60)} now plays ${midiLabel(c).replaceFirstChar { it.lowercase() }}."
        notes.trail("midi map note $note to ${c.code()}")
        // hear what it landed on (an empty pad would open the jars, so that one stays quiet; a button is not pressed)
        if (c.kind != "act") midiPlay(note, c)
        midiCursor = if (midiRun) midiNext(c) else null
        if (!midiRun) midiLast += " Tap the next one."
        else if (midiCursor == null) midiLast += " That was the last one: tap somewhere else to go on."
    }

    /** A knob or slider on the controller moved (MIDI control change). */
    fun midiCc(cc: Int, value: Int) {
        if (midiMapOn) {
            // the knob just mapped keeps sending as it turns: that moves its synth knob, it does not map the next one
            if (cc == midiLastCc) { midiKnobs[layerKey(cc)]?.let { midiTurn(it, value, cc) }; return }
            val c = midiCursor
            if (c == null || c.kind == "pad" || c.kind == "key" || c.kind == "slot") { midiLast = "To map a knob or slider, touch what it should turn first: a synth knob, an FX fader, an XY, the pitch wheel, the dock's filter, the LFO's rate or depth, the tempo, or Pad volume on this panel."; return }
            midiKnobs[layerKey(cc)] = c
            saveMidiMap()
            midiLastCc = cc
            midiLast = "CC $cc now turns ${midiLabel(c).replaceFirstChar { it.lowercase() }}."
            notes.trail("midi map cc $cc to ${c.code()}")
            midiTurn(c, value, cc)
            midiCursor = if (midiRun) midiNext(c) else null
            return
        }
        (midiKnobs[layerKey(cc)] ?: midiKnobs[pageKey(cc)])?.let { midiTurn(it, value, cc) }
    }

    /** A mapped knob or slider moved: what it turns (CC roll out, note #19 and Tyler's Nov 16 answer). */
    /** Where each pad's XY sits when knobs move it, across and up. */
    private val midiXy = HashMap<Int, Pair<Float, Float>>()

    private fun midiTurn(t: MidiTarget, value: Int, cc: Int = -1) {
        val v = value.coerceIn(0, 127) / 127f
        when (t.kind) {
            "fx" -> { fxSend["${t.a}:${t.b}"] = v; engine.home(t.a, t.b, v); keepFxSoon() }
            "wheel" -> pitchWheel((value - 64) / 63f, value != 64)
            "dock" -> { if (t.id == "res") dockRes = v else dockCut = v; dockFilter(true) }
            "lfo" -> if (t.id == "rate") {
                val stops = com.tideclock.messmachine.ui.LFO_STOPS
                val st = stops[(v * stops.size).toInt().coerceIn(0, stops.size - 1)].first
                val feel = com.tideclock.messmachine.ui.lfoParts(project.opt(t.a).lfoRate).second
                setPadOpt(t.a, false) { lfoRate = st * feel; lfoOn = true }
            } else setPadOpt(t.a, false) { lfoDepth = v.toDouble() }
            "tempo" -> edit(false) { bpm = 60 + jround(v * 120) }
            "xy" -> {
                val four = xyOf(t.a).four
                val a = if (four) v * 2f - 1f else v
                val cur = midiXy[t.a] ?: (if (four) 0f to 0f else 0f to 0f)
                val n = if (t.id == "y") cur.first to a else a to cur.second
                midiXy[t.a] = n
                xyMove(t.a, n.first, n.second, true)
            }
            // pad volume: two thirds of the way up is the pad as it is, the top is half again louder
            "vol" -> engine.mod(t.a, Engine.T_VOL, (v * 1.5f - 1f).coerceIn(-1f, .5f))
            "act" -> {
                val last = midiCcLast[cc] ?: 0
                midiCcLast[cc] = value
                if (t.id == "shift") midiShift = value >= 64
                else if (value >= 64 && last < 64) midiAct(t.id)
            }
            else -> {
                val sp = synthOn(t.a) ?: return
                val pm = sp.kind.params.firstOrNull { it.id == t.id } ?: return
                setSynth(t.a, t.id, pm.fromKnob(v.toDouble()), false)
            }
        }
    }

    fun midiClearAll() {
        midiNotes.clear(); midiKnobs.clear(); saveMidiMap()
        midiLastCc = -1
        midiLast = "Cleared. Back to the usual: notes 36 to 51 hit the pads, the rest play the picked pad."
    }

    /* ---------------- MM-P13 / MM-P14: your own chord sets ---------------- */

    /** A set being made in the key panel: 12 slots (root semitones, quality) in a home scale, and the slot picked. */
    class SetDraft(val name: String, val home: String, val roots: IntArray, val quals: Array<String>, val slot: Int, val was: String?)
    var setDraft by mutableStateOf<SetDraft?>(null)

    private fun loadOwnSets(): List<String> {
        val out = ArrayList<String>()
        try {
            for (x in Json.list(Json.parse(prefs.getString("ownSets", "[]") ?: "[]"))) {
                val m = Json.map(x); val n = Json.str(m["name"], "")
                if (Theory.putOwnSet(n, Json.str(m["home"], ""), Json.str(m["chords"], ""))) out.add(n.trim())
            }
        } catch (_: Exception) {}
        return out
    }

    private fun storeOwnSets() {
        val l = ownSets.mapNotNull { n -> Theory.CHORDSETS[n]?.let { linkedMapOf<String, Any?>("name" to n, "home" to it.home, "chords" to Theory.specOf(it)) } }
        prefs.edit().putString("ownSets", Json.write(l)).apply()
    }

    /** "Make your own": starts from the set you are on (or the plain set for the scale) and opens the maker in the key panel. */
    fun openSetMaker() {
        val cur = if (chordMode.startsWith("set:")) Theory.CHORDSETS[chordMode.substring(4)] else null
        val base = cur ?: Theory.CHORDSETS.values.firstOrNull { it.home == project.scale } ?: Theory.CHORDSETS[if (project.scale.contains("inor") || project.scale == "Blues") "Plain Minor" else "Plain Major"]!!
        val mine = cur != null && cur.name in ownSets
        var n = 1; while ("My set $n" in Theory.CHORDSETS) n++
        setDraft = SetDraft(if (mine) cur!!.name else "My set $n", base.home, base.roots.copyOf(), base.quals.copyOf(), 0, if (mine) cur!!.name else null)
        // the maker lives in the key panel, which shows on Play, My Desk and Synth
        if (tab == Tab.Roll || tab == Tab.Steps) tab = Tab.Pads
        keysBarOpen = true
        notes.trail("set maker open")
    }

    fun draftSlot(j: Int) {
        val d = setDraft ?: return
        setDraft = SetDraft(d.name, d.home, d.roots, d.quals, j, d.was)
        audition(draftChord(j))
    }

    fun draftPick(rootSemis: Int, qual: String) {
        val d = setDraft ?: return
        val r = d.roots.copyOf(); val q = d.quals.copyOf(); r[d.slot] = rootSemis; q[d.slot] = qual
        setDraft = SetDraft(d.name, d.home, r, q, d.slot, d.was)
        audition(draftChord(d.slot))
    }

    fun draftName(n: String) { val d = setDraft ?: return; setDraft = SetDraft(n.take(32), d.home, d.roots, d.quals, d.slot, d.was) }

    private fun draftChord(j: Int): IntArray {
        val d = setDraft ?: return IntArray(0)
        val base = Theory.rootBase(project.root) + d.roots[j]
        return Theory.QUAL[d.quals[j]]!!.map { base + it }.toIntArray()
    }

    fun saveDraft() {
        val d = setDraft ?: return
        val name = d.name.trim()
        if (name.isEmpty()) { say("Give the set a name first."); return }
        if (name in Theory.BUILT_IN || (name in Theory.CHORDSETS && name != d.was)) { say("There is already a set called $name. Pick another name."); return }
        val spec = (0 until 12).joinToString(", ") { "${d.roots[it]} ${d.quals[it]}" }
        if (d.was != null && d.was != name) { Theory.dropOwnSet(d.was); ownSets.remove(d.was) }
        if (!Theory.putOwnSet(name, d.home, spec)) { say("That set has a chord outside ${d.home.lowercase()}, so it was not saved."); return }
        if (name !in ownSets) ownSets.add(name)
        storeOwnSets()
        setDraft = null
        notes.trail("own set saved")
        pickChordMode("set:$name")
        say("$name is saved. It is in the chord list under the built-in sets.")
    }

    fun deleteOwnSet(name: String) {
        if (name !in ownSets) return
        Theory.dropOwnSet(name); ownSets.remove(name); storeOwnSets()
        if (chordMode == "set:$name") { chordMode = "off"; prefs.edit().putString("chord", "off").apply() }
        setDraft = null
        version++
        notes.trail("own set deleted")
        say("$name is deleted from this phone. Messes that carry it still have it.")
    }

    /**
     * MM-P14: a mess you open brings the chord sets it carries. One you don't have joins your list; one with the same
     * name but other chords comes in as "<name> (shared)", so yours is never replaced.
     */
    private fun adoptCarriedSets(p: Project): String {
        val added = ArrayList<String>()
        for (c in p.chordSets.values) {
            val have = Theory.CHORDSETS[c.name]
            if (have != null && have.home == c.home && Theory.specOf(have).replace(" ", "") == c.chords.replace(" ", "")) continue
            val n = if (have == null) c.name else "${c.name} (shared)".take(32)
            if (Theory.putOwnSet(n, c.home, c.chords)) { if (n !in ownSets) ownSets.add(n); added.add(n) }
        }
        if (added.isNotEmpty()) storeOwnSets()
        return if (added.isEmpty()) "" else " It brought the chord set${if (added.size > 1) "s" else ""} ${added.joinToString(", ")}, now in your chord list."
    }

    fun pickChordMode(m: String) {
        if (m != "off" && huntLocked(Hunt.Gate.CHORDS)) return
        if (m == "make") { openSetMaker(); return }
        // MM-P14: a mess played with one of your own sets carries it, so it travels when the mess is shared
        if (m.startsWith("set:") && m.substring(4) in ownSets) {
            val set = Theory.CHORDSETS[m.substring(4)]
            if (set != null) project.chordSets[set.name] = Project.OwnSet(set.name, set.home, Theory.specOf(set))
        }
        // Nov 22 (Tyler: chord sets stay in key): a set written in another scale moves the scale to it
        if (m.startsWith("set:")) {
            val set = Theory.CHORDSETS[m.substring(4)]
            if (set != null && !Theory.setFits(set, project.scale)) {
                edit { scale = set.home }
                say("${m.substring(4)} was written in ${set.home.lowercase()}, so the scale moved to ${Theory.NN[project.root]} ${set.home.lowercase()}.")
            }
        }
        notes.trail("chords $m")
        chordMode = m
        prefs.edit().putString("chord", m).apply()
        version++
        keyChanged(false)
    }

    fun switchPlayOnTap(v: Boolean) { playOnTap = v; prefs.edit().putBoolean("poc", v).apply() }

    /** Hear a sound on its own, with its doctor settings. */
    fun preview(key: String, semis: Int = 0) {
        if (key.isEmpty()) return
        val s = lib.get(key)
        if (s != null) { engine.preview(s, project.edit(key), semis); return }
        worker.execute {
            val loaded = try { lib.load(key) } catch (_: Exception) { null }
            if (loaded != null) main.post { engine.preview(loaded, project.edit(key), semis) }
        }
    }

    /** A chord or note from the roll: play it like a held key for a moment. */
    fun audition(pitches: IntArray) {
        if (rollKey().isEmpty()) return
        engine.down(300, rollPad(), pitches, true)
        main.postDelayed({ engine.up(300) }, 320)
    }

    /* ---------------- sounds on pads ---------------- */

    fun putOnPad(pad: Int, key: String) {
        // MM-P78: in Hunt, only sounds you own go on pads, and pads 5 to 16 wait for level 2
        if (huntMode && !huntOwns(key)) { say("In aRPGio you play the sounds you own. Hunt it with the mic or win it in a battle first."); return }
        if (pad >= 4 && huntLocked(Hunt.Gate.BANK_FULL)) return
        bench.item(key)?.let { b -> if (b.kind == "chop" && !project.edits.containsKey(key)) project.setEdit(key, SoundEdit().also { it.st = b.st; it.en = b.en }) }
        notes.trail("put ${lib.titleOf(key)} on pad ${pad + 1}")
        sync?.hint(com.tideclock.messmachine.cloud.Ops.padPut(pad))
        edit { this.assign(pad, key) }
        cloudSoundUsed(key)
        if (autoPitch) autoRepitch(key)
        bank = pad / Project.BANK
        preview(key)
        say("${lib.titleOf(key)} is on pad ${pad + 1}.")
    }

    fun clearPad(pad: Int) {
        keyboards.remove(pad)
        notes.trail("clear pad ${pad + 1}")
        val t = lib.titleOf(project.kit[pad])
        sync?.hint(com.tideclock.messmachine.cloud.Ops.padPut(pad))
        edit { this.clearPad(pad) }
        restFx()
        sayUndo("Pad ${pad + 1} is empty again${if (t.isNotEmpty()) " ($t is back in its jar)" else ""}.")
    }

    fun setEdit(key: String, e: SoundEdit, commit: Boolean) = edit(commit) { this.setEdit(key, e) }

    /* ---------------- steps ---------------- */

    fun toggleStep(key: String, j: Int) {
        notes.trail("step ${lib.titleOf(key)} ${j + 1}")
        val P = project.pat()
        // a step with a pitch or roll notes on it (a dot) clears on tap, note #9
        if (P.hasNoteAt(key, j)) {
            edit { P.notes(key).removeAll { it.s == j }; P.setStep(key, j, false) }
            return
        }
        // build 108: a lit step cycles normal, accent (loud), ghost (quiet), then off
        if (P.step(key, j)) {
            when (P.strength(key, j)) {
                1 -> edit { P.setStrength(key, j, 2) }
                2 -> edit { P.setStrength(key, j, 0) }
                else -> edit { P.setStep(key, j, false); P.setStrength(key, j, 1) }
            }
            return
        }
        edit { P.setStep(key, j, true); P.setStrength(key, j, 1) }
        if (playOnTap && !playing) preview(key)
    }

    /**
     * Drag to paint (note #16): a finger sliding along a row of steps gives every step it crosses the state the first
     * step took. commit is false while the finger moves and true once it lifts, so the whole drag is one undo.
     */
    /** Build 6 of the overhaul: the step sheet (hold a step): its chance, loop condition and strength. */
    var stepSheet by mutableStateOf<Pair<String, Int>?>(null)
    fun openStepSheet(key: String, j: Int) {
        val P = project.pat()
        if (j < 0 || j >= P.len) return
        notes.trail("step sheet ${lib.titleOf(key)} ${j + 1}")
        if (!P.step(key, j)) edit { P.setStep(key, j, true) }
        stepSheet = key to j
    }
    fun setStepChance(key: String, j: Int, v: Int) { notes.trail("chance ${j + 1} $v"); edit { project.pat().setChance(key, j, v) } }
    fun setStepStrength(key: String, j: Int, v: Int) { edit { project.pat().setStrength(key, j, v) } }
    /** Step locks: a control's value for this step only (NaN takes the lock off). */
    fun setStepLock(key: String, j: Int, t: Int, v: Float) { notes.trail("lock ${j + 1} t$t ${if (v.isNaN()) "off" else v}"); edit { project.pat().setLock(key, t, j, v) } }
    /** The master bus: squash and level, saved with the mess. Moving a slider is not an undo step until it is let go. */
    fun setMaster(squash: Double? = null, level: Double? = null, commit: Boolean = true) {
        edit(commit) { if (squash != null) this.squash = squash.coerceIn(0.0, 1.0); if (level != null) this.level = level.coerceIn(0.0, 1.6) }
    }

    /** Nov 29 (Tyler): a bank's own volume on the Mixer, apart from its pads' levels (moving one never moves the other). */
    fun setBankVol(b: Int, v: Double, commit: Boolean = true) {
        if (b !in 0..3) return
        edit(commit) { bankVol[b] = v.coerceIn(0.0, 2.0) }
        if (commit) notes.trail("bank ${b + 1} volume ${(v * 100).toInt()}")
    }

    fun paintStep(key: String, j: Int, on: Boolean, commit: Boolean) {
        val P = project.pat()
        if (j < 0 || j >= P.len) return
        if (P.step(key, j) == on && !(!on && P.hasNoteAt(key, j))) { if (commit) edit { } ; return }
        edit(commit) { if (!on) P.notes(key).removeAll { it.s == j }; P.setStep(key, j, on); P.setStrength(key, j, 1) }
    }

    /* ---------------- the automation view (note #17) ---------------- */

    /** The Moves panel on the Steps page is open, and which lane ("pad:target") it shows. */
    var movesOpen by mutableStateOf(false)
    var moveLane by mutableStateOf("")

    fun moveLanes(): List<String> = project.pat().motion.keys.sortedBy { it.substringBefore(":").toIntOrNull() ?: 0 }

    fun laneLabel(key: String): String {
        val pad = key.substringBefore(":").toIntOrNull() ?: 0
        val t = key.substringAfter(":").toIntOrNull() ?: -1
        return "Pad ${pad + 1} · ${xyTarget(t).name}"
    }

    private fun laneRange(key: String): Pair<Float, Float> {
        val t = xyTarget(key.substringAfter(":").toIntOrNull() ?: -1)
        return t.lo to t.hi
    }

    /** Straight to a control's automation: the Steps tab with Auto open on that lane (Nov 18: Auto from any fader). */
    fun openAutoLane(pad: Int, target: Int) { tab = Tab.Steps; movesOpen = true; newLane(pad, target) }

    /** Nov 21 (second video): Auto lanes drawn in place over the pad's vials (the Seq tab keeps the whole view). */
    var laneHere by mutableIntStateOf(-1)
    fun openLaneHere(pad: Int, target: Int) {
        newLane(pad, target)
        laneHere = pad
        // the vials live in the Edit tray's FX drawer (new layouts) or the FannyPack (Classic)
        if (layout != "classic") { pickEditTab("fx"); if (tray != "edit:$pad") openTray("edit:$pad") }
        else { if ("fx" !in packOf(pad)) togglePackStrip(pad, "fx"); packHidden[pad] = (packHidden[pad] ?: emptySet()) - "fx"; if (pad !in keyboards) toggleKeyboard(pad) }
        notes.trail("lane here $pad:$target")
    }

    /** Which vial's settings card is open, as "pad:target". */
    var fxEdit by mutableStateOf<String?>(null)
    fun fxEditing(pad: Int): Int? = fxEdit?.takeIf { it.startsWith("$pad:") }?.substringAfter(':')?.toIntOrNull()

    /** The Sample sheet opens on this tab once (the vials' "the sound's own FX"). */
    var doctorTab: String? = null

    /*
     * Saved FX (Nov 21): a whole set of vial levels under a name, for any pad. Five come with the app; yours are kept on
     * the phone, not in the mess.
     */
    private val builtInFx = listOf(
        "Wash" to mapOf(Engine.T_RVB to .7f, Engine.T_ECHO to .3f, Engine.T_CHORUS to .2f),
        "Grit" to mapOf(Engine.T_DIRT to .6f, Engine.T_CRUSH to .3f, Engine.T_FILTER to .2f),
        "Tape" to mapOf(Engine.T_WARM to .6f, Engine.T_CHORUS to .3f, Engine.T_FILTER to .15f),
        "Space" to mapOf(Engine.T_RVB to .5f, Engine.T_ECHO to .5f, Engine.T_PHASER to .3f),
        "Dry" to emptyMap(),
    )
    var myFx by mutableStateOf(parseFx(prefs.getString("myFx", "") ?: ""))
        private set
    private fun parseFx(s: String): List<Pair<String, Map<Int, Float>>> = s.split("\n").filter { it.contains('=') }.mapNotNull { line ->
        val name = line.substringBefore('=')
        val m = line.substringAfter('=').split(',').filter { it.contains(':') }.associate { it.substringBefore(':').toInt() to it.substringAfter(':').toFloat() }
        if (name.isEmpty()) null else name to m
    }
    fun fxPresets(): List<Pair<String, Map<Int, Float>>> = builtInFx + myFx
    fun loadFxPreset(pad: Int, name: String) {
        val m = fxPresets().firstOrNull { it.first == name }?.second ?: return
        padBypass.remove(pad); for (t in FX_ALL_T) fxOut.remove("$pad:$t")
        for (t in FX_ALL_T) fxSendTo(pad, t, m[t] ?: 0f, false)
        notes.trail("fx preset $name on ${pad + 1}")
        say("$name on pad ${pad + 1}.")
    }
    fun saveFxPreset(pad: Int) {
        val m = FX_ALL_T.associateWith { fxSend["$pad:$it"] ?: 0f }.filterValues { it > 0f }
        var n = 1; while (fxPresets().any { it.first == "Mine $n" }) n++
        myFx = myFx + ("Mine $n" to m)
        prefs.edit().putString("myFx", myFx.joinToString("\n") { (k, v) -> k + "=" + v.entries.joinToString(",") { "${it.key}:${it.value}" } }).apply()
        notes.trail("fx preset saved Mine $n")
        say("Saved as Mine $n. Load lists it on every pad.")
    }

    fun newLane(pad: Int, target: Int) { moveLane = "$pad:$target"; edit { pat().lane(moveLane) } }

    /** Draw on a lane: norm 0..1 is bottom to top of its range, or null to erase the step. commit when the finger lifts. */
    fun drawLane(key: String, step: Int, norm: Float?, commit: Boolean) {
        val (lo, hi) = laneRange(key)
        edit(commit) { val a = pat().lane(key); if (step in a.indices) a[step] = if (norm == null) Float.NaN else lo + (hi - lo) * norm.coerceIn(0f, 1f) }
    }

    fun smoothLane(key: String) = edit { pat().laneSmooth(key, .6f) }

    fun stampLane(key: String, shape: Int, span: Int, strength: Float) {
        val (lo, hi) = laneRange(key)
        edit { pat().laneStamp(key, shape, span, lo, hi, strength) }
    }

    fun clearLane(key: String) { edit { pat().laneClear(key) }; moveLane = ""; sayUndo("That lane is cleared.") }

    /** Every pitch and roll note in the current loop, for every sound (plain hits stay). */
    fun clearAllNotes() {
        notes.trail("clear all notes")
        edit { for (l in pat().notes.values) l.clear() }
        sayUndo("Pitches and roll notes cleared from loop ${Project.LETTERS[project.cur]}.")
    }

    /** One sound's hits and notes in the current loop. */
    fun clearSoundInLoop(pad: Int) {
        val k = project.kit[pad]
        padMenu = -1
        edit { pat().forget(k) }
        sayUndo("Pad ${pad + 1} is out of loop ${Project.LETTERS[project.cur]}.")
    }

    fun toggleMute(key: String) = edit { if (!mutes.remove(key)) mutes.add(key) }

    /*
     * Mute mode (Nov 21, second video): MUTE on the dock turns the pads into mute switches. Hold it and tap pads, let go
     * and they play again; tap it and it stays on until tapped again. Muted pads go dark with a slash. Hold a bank
     * number to mute or unmute the whole bank. Drop: hold it and everything goes quiet but the pads you touch.
     */
    var muteMode by mutableStateOf(false)
        private set
    var muteHeld by mutableStateOf(false)
    val muting: Boolean get() = muteMode || muteHeld
    fun switchMuteMode(v: Boolean = !muteMode) {
        muteMode = v; notes.trail("mute mode $v")
        if (v) say("Mute: tap pads to mute or unmute them. Tap MUTE again to play.")
    }
    fun padAudible(pad: Int): Boolean { val k = project.kit.getOrNull(pad).orEmpty(); return k.isNotEmpty() && project.audible(k) }
    fun togglePadMute(pad: Int) {
        val k = project.kit.getOrNull(pad).orEmpty(); if (k.isEmpty()) return
        toggleMute(k); notes.trail("mute pad ${pad + 1} ${k in project.mutes}")
    }
    private fun bankKeys(b: Int): List<String> = (b * Project.BANK until (b + 1) * Project.BANK).map { project.kit[it] }.filter { it.isNotEmpty() }.distinct()
    fun bankMuted(b: Int): Boolean { val ks = bankKeys(b); return ks.isNotEmpty() && ks.all { it in project.mutes } }
    fun toggleBankMute(b: Int) {
        val ks = bankKeys(b); if (ks.isEmpty()) return
        val all = ks.all { it in project.mutes }
        edit { if (all) mutes.removeAll(ks.toSet()) else mutes.addAll(ks) }
        notes.trail("mute bank ${b + 1} ${!all}")
        say(if (all) "Bank ${b + 1} is back in." else "Bank ${b + 1} muted. Hold its number again to bring it back.")
    }

    var dropOn by mutableStateOf(false)
        private set
    /** Drop: on, only the pads under a finger (and holding) stay in; off, everything comes back as it was. */
    fun drop(on: Boolean) {
        if (on == dropOn) return
        dropOn = on
        if (on) {
            val keep = HashSet<String>()
            for (d in 0 until 16) if (downIds[d] >= 0) project.kit[bank * Project.BANK + d].takeIf { it.isNotEmpty() }?.let { keep.add(it) }
            for (id in latched) { val pad = if (id in 1000 until 2000) id - 1000 else if (id >= 2000) (id - 2000) / 32 else -1; project.kit.getOrNull(pad)?.takeIf { it.isNotEmpty() }?.let { keep.add(it) } }
            project.dropKeep = keep
        } else project.dropKeep = null
        rebuild(); version++
        notes.trail("drop $on")
    }

    /** Where each pad of the bank sits on screen, for carrying a sound onto another pad. */
    val padRects = HashMap<Int, androidx.compose.ui.geometry.Rect>()

    /** Swap two pads' sounds (a held pad carried onto another). The pads keep their own XY, glide and route. */
    fun swapPads(a: Int, b: Int) {
        if (a == b || a !in 0 until Project.NPADS || b !in 0 until Project.NPADS) return
        notes.trail("swap pads ${a + 1} ${b + 1}")
        sync?.hint(com.tideclock.messmachine.cloud.Ops.padSwap(a, b))
        edit { this.swapPads(a, b) }
        restFx()
        if (project.sel == a) selectPad(b, false)
        sayUndo("Pads ${a + 1} and ${b + 1} swapped sounds.")
    }
    fun toggleSolo(key: String) = edit { if (!solos.remove(key)) solos.add(key) }

    fun selectPad(i: Int, hear: Boolean) {
        if (i !in 0 until Project.NPADS) return
        // MM-P32 (night stage 4): a real pad picked anywhere takes the Roll and the Perform tab back from the scratch synth
        if (rollScratch) rollScratch = false
        if (perfScratch) perfScratch = false
        // a synth pad picked anywhere: the Synth tab shows it, not the scratch synth
        if (Project.isSynth(project.kit[i])) synthScratch = false
        view { sel = i }
        if (hear) preview(project.kit[i])
    }

    /* ---------------- roll ---------------- */

    fun rollTap(p: Int, st: Int) {
        notes.trail("roll ${Theory.noteName(p)} step ${st + 1}")
        val k = rollKey()
        if (k.isEmpty()) { say("Pick a pad with a sound on it first."); return }
        val P = project.pat()
        val notes = P.notes(k)
        val hit = notes.firstOrNull { it.p == p && st >= it.s && st < it.s + it.l }
        if (hit != null) { edit { notes.remove(hit) }; return }
        val ps = chordFor(p)
        val l = noteLen.coerceAtMost(P.len - st).coerceAtLeast(1)
        edit {
            for (q in ps) {
                notes.removeAll { it.s == st && it.p == q }
                notes.add(Project.Note(st, q, l))
            }
        }
        if (!playing) audition(ps)
    }

    // MM-P34 (Dec 7): keyChanged clears the stale chord readout and keeps a chord set in the new scale
    fun setScale(name: String) { edit { scale = name }; refitKeys(); keyChanged(true) }
    fun setRoot(r: Int) { edit { root = r }; refitKeys(); keyChanged(false) }
    /** MM-P235: root and scale in one edit (one Undo step), for the jam key's Use this key. */
    fun setKey(r: Int, sc: String) { edit { root = r; scale = sc }; refitKeys(); keyChanged(true) }

    /* ---------------- loops and the song ---------------- */

    /** The loop row under the top bar (Nov 18: loops from every page). */
    var loopStripOpen by mutableStateOf(false)
    /** A loop waiting for the bar line, or -1. */
    var pendingSlot by mutableIntStateOf(-1)
    /**
     * While playing, a picked loop waits for the bar line (Wait) or changes at once (Now). MM-P146 (Dec 18): it belongs
     * to the mess, and new messes start on Wait; an older mess that never said uses the app's last setting, as before.
     */
    private var loopAtBarPref by mutableStateOf(prefs.getBoolean("loopAtBar", true))
    val loopAtBar: Boolean get() { @Suppress("UNUSED_VARIABLE") val v = version; return project.wait ?: loopAtBarPref }
    fun switchLoopAtBar() { val now = !loopAtBar; loopAtBarPref = now; prefs.edit().putBoolean("loopAtBar", now).apply(); view { wait = now } }

    fun pickLoop(i: Int) {
        if (i == project.cur && pendingSlot < 0) return
        if (playing && loopAtBar && i != project.cur) { pendingSlot = i; notes.trail("loop ${Project.LETTERS[i]} at the bar") }
        else { pendingSlot = -1; selectSlot(i) }
    }

    fun selectSlot(i: Int) {
        notes.trail("loop ${Project.LETTERS[i]}")
        if (playing && project.songMode) follow = false
        view { cur = i }
        page = 0
    }

    /** Nov 22 (Tyler): + adds an empty bar, - drops the last one, 2x doubles the loop with a copy (up to 8 bars). */
    fun addBar() { val n = project.pat().len; if (n >= 128) say("8 bars is the most a loop holds.") else { setLen(n + 16, fill = false); page = (n + 16) / 16 - 1 } }
    fun dropBar() { val n = project.pat().len; if (n <= 16) say("One bar is the least.") else setLen(n - 16) }
    fun doubleLoop() { val n = project.pat().len; if (n * 2 > 128) say("Doubled it would pass 8 bars.") else setLen(n * 2) }
    /** Swipe the loop readout: the next or previous loop, waiting for the bar line like a tap in the strip. */
    fun stepLoop(by: Int) { val n = com.tideclock.messmachine.engine.Project.NSLOTS; pickLoop(((if (pendingSlot >= 0) pendingSlot else project.cur) + by).mod(n)) }
    /** The song painter lives in the loop strip now (Nov 22); this opens it there. */
    var songOpen by mutableStateOf(false)
    /** Nov 22 sizing: the bottom dock's keys that don't fit sit behind ⋯ (set by the dock as it lays out). */
    var dockOverflow by mutableStateOf(setOf<String>())
    var dockMoreOpen by mutableStateOf(false)
    fun openSong() { loopStripOpen = true; songOpen = true }

    /** Loop length button: 1, 2, 4, 8 bars, then back to 1. */
    fun toggleLen() = setLen(when (project.pat().len) { 16 -> 32; 32 -> 64; 64 -> 128; else -> 16 })

    /**
     * Loops of 1, 2, 4 or 8 bars. Longer copies what is there to fill the new bars (like the site's
     * one to two); shorter drops the bars past the end.
     */
    fun setLen(n: Int, fill: Boolean = true) {
        val P = project.pat()
        val L = Project.LETTERS[project.cur]
        val old = P.len
        if (n == old || n < 16 || n > 128 || n % 16 != 0) return
        sync?.hint(com.tideclock.messmachine.cloud.Ops.loopLen(project.cur, n, fill))
        edit {
            if (n > old && !fill) {
                // + : an empty bar at the end
            } else if (n > old) {
                for (a in P.steps.values) for (j in old until n) a[j] = a[j % old]
                for (l in P.notes.values) {
                    val base = l.filter { it.s < old }
                    // fix list F11: a length that is not a whole number of copies (3 bars to 4) fills its last part too
                    for (rep in 1 until (n + old - 1) / old) l.addAll(base.filter { it.s + rep * old < n }.map { Project.Note(it.s + rep * old, it.p, minOf(it.l, n - it.s - rep * old)) })
                }
                for (a in P.motion.values) for (j in old until n) a[j] = a[j % old]
            } else {
                for (a in P.steps.values) for (j in n until a.size) a[j] = false
                for (l in P.notes.values) { l.removeAll { it.s >= n }; for (x in l) x.l = minOf(x.l, n - x.s) }
                for (a in P.motion.values) for (j in n until a.size) a[j] = Float.NaN
            }
            P.extrasFor(minOf(old, n), maxOf(old, n), n > old && fill)
            P.len = n
        }
        page = page.coerceIn(0, n / 16 - 1)
        val bars = n / 16
        say(if (n > old && fill) "Loop $L is $bars bars now. What was there got copied into the new bars." else if (n > old) "Loop $L is $bars bars now; bar $bars is empty." else "Loop $L is $bars bar${if (bars == 1) "" else "s"} now.")
    }

    /** Clear the roll notes for the picked pad in this loop. */
    fun clearNotes() {
        val k = rollKey()
        if (k.isEmpty()) return
        edit { pat().notes.remove(k) }
    }

    /** The site's Hush: everything quiet now, the loop pauses where it is. */
    fun hush(msg: String = "Hushed. Everything is quiet. Play picks up where it paused.") {
        notes.trail("hush")
        if (playing) { engine.pause(); playing = false }
        engine.panic()
        latched.clear()
        fxOn.clear(); fxLive.clear(); xyLive.clear(); sphere = null
        for (p in padFilt.keys.toList()) openPadFilter(p)
        for (d in 0 until 16) downIds[d] = -1
        say(msg)
    }

    /** The site's Bottle it: the loop to four bars (or the song), as a WAV. */
    /** Bottle it (build 105): the loop becomes one sound on a free pad, as its FAQ line and lesson always said. */
    fun bottleIt() = resampleLoop()

    fun clearSlot() { sync?.hint(com.tideclock.messmachine.cloud.Ops.loopClear(project.cur)); edit { pat().clear() }; sayUndo("Loop ${Project.LETTERS[project.cur]} cleared.") }

    /** Random drums' dice. Under the big test (Robolectric) it is seeded, so the same taps draw the same beat every run. */
    var dice: kotlin.random.Random =
        if (device.isTestRun) kotlin.random.Random(25) else kotlin.random.Random.Default

    /** The site's Random drums: fresh steps for every pad in this bank, busier on the first row. */
    fun randomDrums() {
        val rows = (0 until Project.BANK).map { bank * Project.BANK + it }.filter { project.kit[it].isNotEmpty() }
        if (rows.isEmpty()) { say("Bank ${bank + 1} is empty."); return }
        notes.trail("random drums")
        edit {
            val P = pat()
            rows.forEachIndexed { n, i ->
                val k = kit[i]
                for (j in 0 until P.len) P.setStep(k, j, dice.nextDouble() < (if (n == 0) .3 else .14))
            }
        }
    }

    fun copySlotTo(to: Int) {
        if (to == project.cur) return
        val from = project.cur
        sync?.hint(com.tideclock.messmachine.cloud.Ops.loopCopy(from, to))
        edit { pats[to] = pats[from].copy() }
        say("Loop ${Project.LETTERS[from]} copied onto ${Project.LETTERS[to]}.")
    }

    fun setSongMode(on: Boolean) {
        if (on && project.songLen() == 0) { say("Paint some loops into the song lane first."); return }
        view { songMode = on }
    }

    /** Song bar menu: clear it, or put a bar in or take one out (the rest shuffle along). */
    var barMenu by mutableIntStateOf(-1)
    fun clearBar(i: Int) = edit { song[i] = -1 }
    fun insertBar(i: Int) = edit { for (k in song.size - 1 downTo i + 1) song[k] = song[k - 1]; song[i] = -1 }
    fun deleteBar(i: Int) { edit { for (k in i until song.size - 1) song[k] = song[k + 1]; song[song.size - 1] = -1 }; sayUndo("Bar ${i + 1} deleted.") }

    /** Loop letter menu. */
    var slotMenu by mutableIntStateOf(-1)
    fun copySlotToNextEmpty(i: Int) {
        val to = (0 until Project.NSLOTS).firstOrNull { it != i && !project.pats[it].used() } ?: run { say("Every loop is in use."); return }
        sync?.hint(com.tideclock.messmachine.cloud.Ops.loopCopy(i, to))
        edit { pats[to] = pats[i].copy() }
        say("Loop ${Project.LETTERS[i]} copied to ${Project.LETTERS[to]}.")
    }
    fun clearSlotAt(i: Int) { sync?.hint(com.tideclock.messmachine.cloud.Ops.loopClear(i)); edit { pats[i].clear() }; sayUndo("Loop ${Project.LETTERS[i]} cleared.") }

    /** Steps: the pitch strip under one sound's row, and the step it is setting. */
    var stepStrip by mutableIntStateOf(-1)
    var stepPick by mutableIntStateOf(-1)
    fun openStepStrip(pad: Int) { stepStrip = if (stepStrip == pad) -1 else pad; stepPick = -1; selectPad(pad, false) }

    /** Give one step a pitch (it becomes a one-step roll note), or make it a plain hit again. */
    fun setStepPitch(key: String, j: Int, p: Int?) {
        edit {
            val pt = pat()
            pt.notes(key).removeAll { it.s == j }
            if (p == null) pt.setStep(key, j, true)
            else { pt.setStep(key, j, false); pt.notes(key).add(Project.Note(j, p, 1)) }
        }
        if (p != null) preview(key, p)
        notes.trail("step ${j + 1} pitch ${p?.let { Theory.noteName(it) } ?: "plain"}")
    }

    fun paintSong(i: Int) = edit { song[i] = if (song[i] == brush) -1 else brush }

    fun clearSong() { edit { song.fill(-1); songMode = false }; sayUndo("Song cleared.") }

    /** Chain every loop that has something in it, in order. */
    fun songFromLoops() {
        val used = (0 until Project.NSLOTS).filter { project.pats[it].used() }
        if (used.isEmpty()) { say("Make a loop first."); return }
        // like the site's Rough it in: every used loop twice, in order
        edit {
            song.fill(-1)
            for (i in 0 until minOf(Project.MAXSONG, used.size * 2)) song[i] = used[i / 2]
        }
    }

    /* ---------------- files ---------------- */

    fun refreshFiles() {
        worker.execute {
            val list = (messDir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".json") }.mapNotNull { f ->
                try {
                    val m = Json.map(Json.parse(f.readText()))
                    val pats = Json.list(m["pats"])
                    val loops = pats.count { x ->
                        val pm = Json.map(x)
                        Json.map(pm["steps"]).values.any { (it as? String)?.contains('1') == true } ||
                            Json.map(pm["notes"]).values.any { (it as? String)?.isNotEmpty() == true }
                    }
                    // the picture: bank 1's 16 pad colours, and up to 8 rows of its first loop with steps in it
                    val kit = Json.list(m["kit"]).map { (it as? String) ?: "" }
                    val colors = (0 until 16).map { k -> kit.getOrNull(k)?.takeIf { it.isNotEmpty() }?.let { lib.colorOf(it) } ?: 0 }
                    val first = pats.map { Json.map(it) }.firstOrNull { pm -> Json.map(pm["steps"]).values.any { (it as? String)?.contains('1') == true } }
                    val grid = first?.let { pm -> Json.map(pm["steps"]).values.mapNotNull { it as? String }.filter { it.contains('1') }.take(8).map { it.take(16) } } ?: emptyList()
                    MessFile(
                        f.name.removeSuffix(".json"), Json.str(m["name"], "Untitled mess"), Json.num(m["bpm"], 112.0).toInt(),
                        Json.str(m["at"], ""), kit.count { it.isNotEmpty() }, loops,
                        Json.str(m["song"], "").trimEnd('-').length, colors, grid,
                    )
                } catch (_: Exception) { null }
            }.sortedByDescending { it.at }
            main.post { files.clear(); files.addAll(list) }
        }
    }

    fun saveMess(name: String, asNew: Boolean) {
        notes.trail("save mess")
        // accounts: a mess shared to look at (a View link) is not copied onto this phone
        if (sharedView) { say("This mess was shared to listen to, not to copy. Ask its maker for a copy link."); return }
        val nm = name.trim().ifEmpty { project.name.ifEmpty { "Untitled mess" } }
        // accounts: Save as new leaves a mess edited together as it is; its session ends before the name changes
        if (asNew) syncClose()
        project.name = nm
        if (!asNew) syncChanged(true)
        val id = if (asNew || fileId == null) device.nowMillis().toString(36) else fileId!!
        val json = project.toJson()
        fileId = id
        prefs.edit().putString("fileId", id).apply()
        version++
        scheduleSave()
        worker.execute {
            try { writeSafe(File(messDir, "$id.json"), json) } catch (_: Exception) {}
            // accounts: signed in and not kept off the cloud, the saved file goes online a few seconds later
            main.post {
                refreshFiles(); say("Saved \"$nm\"."); store?.saved(id, nm)
                // accounts: in a mess edited together, Save keeps a named version online
                if (syncLocal == id) sync?.saveVersion("Saved")
            }
        }
    }

    fun openMess(id: String) {
        notes.trail("open mess")
        worker.execute {
            try {
                val p = Project.fromJson(File(messDir, "$id.json").readText(), lib::has).project
                main.post { replaceProject(p, id); overlay = null; say("Loaded \"${p.name.ifEmpty { "Untitled mess" }}\".") }
            } catch (e: Exception) { main.post { say("That mess would not open.") } }
        }
    }

    fun deleteMess(id: String) {
        worker.execute {
            File(messDir, "$id.json").delete()
            main.post { if (fileId == id) fileId = null; refreshFiles() }
        }
    }

    fun newMess() {
        replaceProject(Project.fourBars(Project.fullBank(Project.starter())), null)
        overlay = null
        say("A clean mess. All sixteen pads of bank 1 are loaded.")
    }

    /** A mess in the site's JSON, from a file or a share. */
    fun importText(text: String) {
        notes.trail("import mess")
        try {
            val l = Project.fromJson(text.trim(), lib::has)
            replaceProject(l.project, null)
            overlay = null
            say("Imported \"${l.project.name.ifEmpty { "Untitled mess" }}\"." +
                (if (l.missing > 0) " ${l.missing} pad${if (l.missing > 1) "s use sounds" else " uses a sound"} this phone does not have. They show as Missing and stay in the mess." else "") +
                (if (l.newer) " It was made by a newer version, so a few parts may not show here." else ""))
        } catch (e: Exception) {
            say("That does not look like a Mess Machine file.")
        }
    }

    /** a file the person picked or another app shared: a mess, a pack from the Brotherwife station, or a sound */
    /** A link the station made for one pack: the app fetches that one file and nothing else. true: it was one. */
    fun stationId(text: String): String? = STATION.find(text.trim())?.groupValues?.get(1)
    fun stationLink(text: String): Boolean {
        val id = stationId(text) ?: return false
        notes.trail("station link"); say("Getting it from the station…"); importUri("https://universe-canon.netlify.app/media/$id"); return true
    }
    fun pasteStation() = device.clipboardText { t -> if (!stationLink(t)) say("Copy the link in the station first: Send to Mess Machine, then Copy link.") }

    fun importUri(uri: String) {
        // MM-ST3: the web fetches a station link itself and answers later on the page's thread
        if (uri.startsWith("https://") && device.fetchLink(uri) { b -> main.post { imported(uri, b) } }) return
        worker.execute {
            val b = try { device.readUri(uri) } catch (_: Throwable) { null }
            main.post { imported(uri, b) }
        }
    }

    private fun imported(uri: String, b: ByteArray?) {
        when {
            b == null || b.isEmpty() -> say(if (uri.startsWith("https://")) "Could not get that from the station. Check the connection and try the link again." else "Could not read that file.")
            MessPack.isZip(b) -> importPack(b)
            b.decodeToString(0, minOf(b.size, 64)).trimStart().startsWith("{") -> importText(b.decodeToString())
            else -> importSounds(listOf(uri))
        }
    }

    /**
     * Dec 27: a pack from the station (or a zip of WAVs). Every sound goes to Your Workbench with its effects printed on,
     * and onto the free pads while there are any. Chains join your own on the sample sheet.
     */
    fun importPack(b: ByteArray) {
        if (busy != null) { say("One moment: still busy with the last job."); return }
        busy = "Unpacking…"; notes.trail("import pack ${b.size / 1024} KB")
        worker.execute {
            var err = ""; val keys = ArrayList<String>(); var pack: MessPack.Pack? = null; var inst = ""
            try {
                val p = MessPack.read(b); pack = p
                // BCC-35: notes that belong together land as one instrument, not a pad each
                val sets = p.items.filter { it.type == "note" && it.note >= 0 }.groupBy { it.set }.filter { it.value.size >= 3 }
                for ((set, l) in sets) try {
                    val got = l.mapNotNull { n -> try { val s = Wav.read("pack", n.wav); val x = if (n.chain.isEmpty()) s.data else Rack.mono(s.data, s.rate, project.bpm.toDouble().roundToInt(), n.chain, false, roomFor(n.chain, s.rate)); Triple(n.note.roundToInt(), x, s.rate) } catch (_: Throwable) { null } }
                    val rate = got.first().third; val title = set.ifEmpty { p.name.removeSuffix(" notes") }.ifEmpty { "Instrument" }
                    val s = com.tideclock.messmachine.engine.Keyed.from("pack", got.filter { it.third == rate }.map { it.first to it.second }, rate) ?: throw IllegalStateException("too few notes")
                    keys.add(bench.addSample("imp", title, s).also { k -> inst = k })
                } catch (e: Throwable) { err = e.message ?: "that instrument would not open" }
                for (it in p.items) if (sets.values.none { l -> it in l }) try {
                    val s0 = Wav.read("pack", it.wav); val tempo = if (it.bpm > 0) it.bpm else if (p.bpm > 0) p.bpm else project.bpm.toDouble()
                    val round = it.type == "loop" || it.type == "stem"
                    val s = if (it.chain.isEmpty()) s0 else Sample("pack", Rack.mono(s0.data, s0.rate, tempo.roundToInt(), it.chain, round, roomFor(it.chain, s0.rate)), s0.rate)
                    keys.add(bench.addSample("imp", it.name, s, if (round) tempo else 0.0, it.bars * 4).also { k -> types.guessNow(k, s) })
                } catch (e: Throwable) { err = e.message ?: "one sound would not open" }
            } catch (e: Throwable) { err = e.message ?: "that pack would not open" }
            main.post {
                busy = null; val p = pack
                if (p == null || (keys.isEmpty() && p.chains.isEmpty())) { say("That would not open: $err"); return@post }
                for (c in p.chains) rackKeep(c.name, c.chain, quiet = true)
                if (inst.isNotEmpty()) types.fix(inst, "keys")
                val free = freePads(); val on = minOf(free.size, keys.size)
                if (on > 0) edit { for (i in 0 until on) this.assign(free[i], keys[i]) }
                if (on > 0) { bank = free[0] / Project.BANK; loadKit() }
                overlay = null
                val parts = ArrayList<String>()
                val pad = if (inst.isEmpty()) -1 else project.kit.indexOf(inst)
                if (pad >= 0) { edit { sel = pad }; if (pad !in keyboards) toggleKeyboard(pad) }
                if (pad >= 0 && keys.size == 1) { say("\"${lib.titleOf(inst)}\" is on pad ${pad + 1} as one instrument. Play it on the Padiano."); return@post }
                if (keys.isNotEmpty()) parts.add("${keys.size} sound${if (keys.size == 1) "" else "s"}" + (if (on == keys.size) " on pads" else if (on == 0) " in Your Workbench (every pad is full)" else ", $on on pads, the rest in Your Workbench"))
                if (p.chains.isNotEmpty()) parts.add("${p.chains.size} effect chain${if (p.chains.size == 1) "" else "s"}")
                say((if (p.name.isEmpty()) "In: " else "\"${p.name}\" is in: ") + parts.joinToString(" and ") + ".")
            }
        }
    }

    /** The recorded room a chain's Space plays in, at [rate], or null when it has none. Kept once read. */
    private val rooms = HashMap<String, FloatArray>()
    private fun roomFor(chain: String, rate: Int): FloatArray? {
        val i = Rack.room(chain); if (i < 0) return null
        val id = "${Rack.ROOM_FILES[i]}@$rate"; rooms[id]?.let { return it }
        return try {
            val s = com.tideclock.messmachine.engine.Flac.read("room", device.readAsset("rooms/${Rack.ROOM_FILES[i]}.flac"))
            (if (s.rate == rate) s.data else FloatArray((s.data.size.toLong() * rate / s.rate).toInt()) { k -> val t = k * s.rate.toDouble() / rate; val j = t.toInt(); val f = (t - j).toFloat(); val a = s.data[minOf(j, s.data.size - 1)]; a + (s.data[minOf(j + 1, s.data.size - 1)] - a) * f }).also { rooms[id] = it }
        } catch (_: Throwable) { null }
    }

    /** Effect chains kept from packs or by hand: name and chain, a line each. */
    val rackMine = androidx.compose.runtime.mutableStateListOf<Pair<String, String>>().also { l -> for (r in (prefs.getString("rackMine", "") ?: "").split("\n")) if ("\t" in r) l.add(r.substringBefore("\t") to r.substringAfter("\t")) }
    fun rackKeep(name: String, chain: String, quiet: Boolean = false) {
        val n = name.replace(Regex("[\\n\\t]"), " ").take(40).ifEmpty { "Chain" }
        rackMine.removeAll { it.first == n }; rackMine.add(0, n to chain); while (rackMine.size > 40) rackMine.removeAt(rackMine.size - 1)
        prefs.edit().putString("rackMine", rackMine.joinToString("\n") { it.first + "\t" + it.second }).apply()
        if (!quiet) say("Kept \"$n\".")
    }
    fun rackToss(name: String) { rackMine.removeAll { it.first == name }; prefs.edit().putString("rackMine", rackMine.joinToString("\n") { it.first + "\t" + it.second }).apply() }

    /** Print a chain of effects on a sound. Like De-hiss: a new sound takes its place on the pads, and Undo brings the old one back. */
    fun rackSound(key: String, name: String, chain: String, after: (String) -> Unit = {}) {
        if (busy != null) { say("One moment: still busy with the last job."); return }
        busy = "Printing $name…"
        val title = lib.titleOf(key).ifEmpty { "Sound" } + ", " + name.lowercase(); val ed = project.edits[key]; val round = ed?.loop == true; val tempo = project.bpm
        // the effect goes on what you hear: the trim (and Reverse) are printed first, so a ring is not cut off by the old trim
        val st = ed?.st ?: 0.0; val en = ed?.en ?: 1.0; val rev = ed?.rev == true
        worker.execute {
            val nk = try { lib.load(key)?.let { s ->
                if (s.seconds() > 100) return@let ""
                val cut = s.data.copyOfRange((st * s.data.size).toInt().coerceIn(0, s.data.size), (en * s.data.size).toInt().coerceIn(0, s.data.size)); if (cut.size < 32) return@let ""
                if (rev) cut.reverse()
                val o = Sample("rack", Rack.mono(cut, s.rate, tempo.toDouble().roundToInt(), chain, round, roomFor(chain, s.rate)), s.rate); bench.addSample("take", title, o, tempo.toDouble(), 0).also { k -> types.guessNow(k, o) } } ?: "" } catch (_: Throwable) { "" }
            main.post {
                busy = null
                if (nk.isEmpty()) { say("That sound would not take the effects."); return@post }
                notes.trail("rack $title")
                if (project.kit.any { it == key }) { edit { replaceSound(key, nk); this.edits[nk]?.let { it.st = 0.0; it.en = 1.0; it.rev = false } }; loadKit() }
                say("\"$name\" is on it. Undo brings the plain one back."); after(nk)
            }
        }
    }

    /**
     * Send to the Brotherwife station: one sound, this loop as one recording, or its stems. Loops come out in whole bars
     * with their ring laid over the start, so the station can lay them end to end.
     */
    /**
     * MM-ST1 (Tyler, Dec 27): with a station key pasted in, the five SEND TO COMMAND CENTER keys upload the pack straight
     * into the Hubbub Library of the brotherwife-command-center project (tagged mess-machine-pack), so the station finds it
     * with no file picked. Without one they share the zip as before. The key is a Hubbub worker key limited to that project.
     */
    var stationKey by mutableStateOf(prefs.getString("stationKey", "") ?: "")
        private set
    /** The keys upload rather than share: a key is set and this platform can send (Android). */
    val stationDirect: Boolean get() = stationKey.isNotEmpty() && device.canHttpSend
    /** The station key line shows only where the phone can send (Android). */
    val canSendToStation: Boolean get() = device.canHttpSend
    fun pasteStationKey() = device.clipboardText { t ->
        val k = t.trim()
        if (k.length < 20 || k.contains(' ') || k.contains('\n')) say("Copy the Command Center key first: Hubbub, Keys, the key made for Mess Machine.")
        else { stationKey = k; prefs.edit().putString("stationKey", k).apply(); notes.trail("station key set"); say("Key saved. The keys above now send straight to Command Center.") }
    }
    fun forgetStationKey() { stationKey = ""; prefs.edit().putString("stationKey", "").apply(); notes.trail("station key forgotten"); say("Key removed. The keys share a file again.") }

    /** Upload [bytes] as one Library file; the error in words, or null when it landed. On the worker thread. */
    private fun uploadToStation(title: String, fileName: String, bytes: ByteArray): String? {
        val base = "https://universe-canon.netlify.app/api/media"
        val auth = mapOf("authorization" to "Bearer $stationKey")
        fun enc(s: String) = s.encodeToByteArray().joinToString("") { b -> val c = b.toInt() and 0xff; if (c in 0x30..0x39 || c in 0x41..0x5a || c in 0x61..0x7a || c == 0x2d || c == 0x2e || c == 0x5f) c.toChar().toString() else "%" + c.toString(16).padStart(2, '0').uppercase() }
        fun said(r: Pair<Int, String>?): String? = when {
            r == null -> "this phone cannot send it"
            r.first == 0 -> "no connection"
            r.first == 401 -> "the Command Center key is not valid any more (paste a new one)"
            r.first == 403 -> "the Command Center key cannot add files to its project"
            r.first !in 200..299 -> (Regex("\"error\"\\s*:\\s*\"([^\"]+)\"").find(r.second)?.groupValues?.get(1) ?: "Hubbub said ${r.first}")
            else -> null
        }
        if (bytes.size <= 4_000_000) {
            val h = auth + mapOf("content-type" to "application/zip", "x-project" to STATION_PROJECT, "x-title" to enc(title), "x-dept" to "audio", "x-tags" to "mess-machine-pack", "x-file-name" to enc(fileName), "x-notes" to enc("Sent from Mess Machine"))
            return said(device.httpSend("POST", base, h, bytes))
        }
        val start = "{\"project\":\"$STATION_PROJECT\",\"title\":${jsonStr(title)},\"type\":\"application/zip\",\"size\":${bytes.size},\"dept\":\"audio\",\"tags\":[\"mess-machine-pack\"],\"name\":${jsonStr(fileName)},\"notes\":\"Sent from Mess Machine\"}"
        val r = device.httpSend("POST", "$base/start", auth + mapOf("content-type" to "application/json"), start.encodeToByteArray())
        said(r)?.let { return it }
        val id = Regex("\"upload\"\\s*:\\s*\"([^\"]+)\"").find(r!!.second)?.groupValues?.get(1) ?: return "Hubbub gave no upload"
        val partBytes = Regex("\"part_bytes\"\\s*:\\s*(\\d+)").find(r.second)?.groupValues?.get(1)?.toIntOrNull() ?: return "Hubbub gave no part size"
        var n = 0; var at = 0
        while (at < bytes.size) {
            val end = minOf(bytes.size, at + partBytes)
            said(device.httpSend("PUT", "$base/part/$id/$n", auth + mapOf("content-type" to "application/octet-stream"), bytes.copyOfRange(at, end)))?.let { return it }
            at = end; n++
        }
        return said(device.httpSend("POST", "$base/finish/$id", auth, ByteArray(0)))
    }
    private fun jsonStr(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""

    fun sendPack(what: String) {
        val song = what == "song"
        if (song && project.songLen() == 0) { say("The song lane is empty."); return }
        if ((what == "loop" || what == "stems") && !project.pat().used()) { say("Loop ${Project.LETTERS[project.cur]} is empty."); return }
        val one = project.kit.getOrNull(project.sel) ?: ""
        if (what == "sound" && one.isEmpty()) { say("Pick a pad with a sound first."); return }
        if (what == "kit" && project.kit.none { it.isNotEmpty() }) { say("There is no kit yet: every pad is empty."); return }
        busy = "Packing…"; notes.trail("send pack $what"); val p = project.copy(); val name = project.name.ifEmpty { "Untitled mess" }; val L = Project.LETTERS[p.cur]
        worker.execute {
            try {
                for (k in p.kit) if (k.isNotEmpty()) try { lib.load(k) } catch (_: Exception) {}
                val steps = if (song) (0 until p.songLen()).sumOf { if (p.song[it] >= 0) p.pats[p.song[it]].len else 16 } else p.pat().len
                val frames = (steps * 15.0 / p.bpm.toDouble() * 44100).roundToInt(); val bars = maxOf(1, (steps / 16.0).roundToInt())
                fun role(k: String) = when (types.typeOf(k)) { "kick", "snare" -> "drums"; "hat", "perc" -> "perc"; "bass" -> "bass"; "pad" -> "pad"; "keys" -> "keys"; "voice" -> "vocal"; else -> "fx" }
                val items = when (what) {
                    "sound" -> { val s = lib.load(one) ?: throw IllegalStateException("that sound could not be read"); val n = com.tideclock.messmachine.engine.AutoPitch.noteOf(s.data, s.rate, 0, s.data.size); listOf(MessPack.Item(lib.titleOf(one).ifEmpty { "Sound" }, "sound", role(one), n ?: -1.0, wav = Wav.writeMono16(s.data, s.rate))) }
                    // BCC-47: the whole kit, one item a pad, pad order; a sound on two pads goes once
                    "kit" -> p.kit.filter { it.isNotEmpty() }.distinct().mapNotNull { k -> lib.load(k)?.let { s -> val n = com.tideclock.messmachine.engine.AutoPitch.noteOf(s.data, s.rate, 0, s.data.size); MessPack.Item(lib.titleOf(k).ifEmpty { "Sound" }, "sound", role(k), n ?: -1.0, wav = Wav.writeMono16(s.data, s.rate)) } }
                    "loop" -> listOf(MessPack.Item("$name, loop $L", "loop", "fx", -1.0, p.bpm.toDouble(), bars, "", Wav.writeStereo16(MessPack.loopExact(Engine.bounce(p, lib, 44100, false, 1), frames), 44100)))
                    else -> Engine.bounceStems(p, lib, 44100, song, 1).map { (k, w) -> MessPack.Item(lib.titleOf(k).ifEmpty { "Sound" }, "stem", role(k), -1.0, p.bpm.toDouble(), bars, "", Wav.writeStereo16(MessPack.loopExact(w, frames), 44100)) }
                }
                if (items.isEmpty()) { main.post { busy = null; say("Nothing to send: every sound is muted or silent.") }; return@execute }
                val title = when (what) { "sound" -> items[0].name; "loop" -> "$name loop $L"; "kit" -> "$name kit"; "stems" -> "$name loop $L stems"; else -> "$name stems" }
                val f = File(sharedDir(), slug(title) + "-mess-pack.zip")
                val zip = MessPack.zip(MessPack.Pack(title, p.bpm.toDouble(), "", items, emptyList()))
                f.writeBytes(zip)
                // MM-ST1: straight into the station's Library when a station key is set
                if (stationDirect) {
                    main.post { busy = "Sending to Command Center…" }
                    val err = uploadToStation(title, f.name, zip)
                    main.post { busy = null; if (err == null) { notes.trail("sent to station ${zip.size / 1024} KB"); say("Sent \"$title\" to Command Center. It is in the Bucket, under From Mess Machine.") } else say("Could not send it: $err. Sharing the file instead."); if (err != null) share(f, "application/zip", "Send to Command Center") }
                } else main.post { busy = null; share(f, "application/zip", "Send to Command Center") }
            } catch (e: Throwable) { main.post { busy = null; say("The pack failed: ${e.message}") } }
        }
    }

    private fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "mess" }

    private fun share(file: File, mime: String, title: String) = device.shareFile(file, mime, title, subject = true)

    private fun sharedDir() = File(cacheDir, "shared").also { it.mkdirs() }

    fun shareMess() {
        val name = project.name.ifEmpty { "Untitled mess" }
        val f = File(sharedDir(), slug(name) + ".json")
        f.writeText(project.toJson())
        share(f, "application/json", "Share \"$name\"")
    }

    fun bounce(song: Boolean, loops: Int) {
        notes.trail("bounce ${if (song) "song" else "loop x$loops"}")
        if (song && project.songLen() == 0) { say("The song lane is empty."); return }
        if (!song && !project.pat().used()) { say("Loop ${Project.LETTERS[project.cur]} is empty."); return }
        busy = "Bouncing…"
        val p = project.copy()
        val name = project.name.ifEmpty { "Untitled mess" }
        worker.execute {
            try {
                for (k in p.kit) if (k.isNotEmpty()) try { lib.load(k) } catch (_: Exception) {}
                val w = Engine.bounce(p, lib, 44100, song, loops)
                val f = File(sharedDir(), slug(name) + (if (song) "-song" else "-loop-" + Project.LETTERS[p.cur].lowercase()) + ".wav")
                f.writeBytes(Wav.writeStereo16(w, 44100))
                main.post { busy = null; share(f, "audio/wav", "Share the bounce") }
            } catch (e: Exception) {
                main.post { busy = null; say("The bounce failed: ${e.message}") }
            }
        }
    }

    /** Build 7 of the overhaul: every sound as its own WAV, lined up from zero, in one zip for a DAW. */
    fun shareStems(song: Boolean, loops: Int) {
        notes.trail("stems ${if (song) "song" else "loop x$loops"}")
        if (song && project.songLen() == 0) { say("The song lane is empty."); return }
        if (!song && !project.pat().used()) { say("Loop ${Project.LETTERS[project.cur]} is empty."); return }
        busy = "Bouncing stems…"
        val p = project.copy()
        val name = project.name.ifEmpty { "Untitled mess" }
        worker.execute {
            try {
                for (k in p.kit) if (k.isNotEmpty()) try { lib.load(k) } catch (_: Exception) {}
                val stems = Engine.bounceStems(p, lib, 44100, song, loops)
                if (stems.isEmpty()) { main.post { busy = null; say("Nothing to bounce: every sound is muted or silent.") }; return@execute }
                val f = File(sharedDir(), slug(name) + (if (song) "-song" else "-loop-" + Project.LETTERS[p.cur].lowercase()) + "-stems.zip")
                val used = HashSet<String>()
                val entries = stems.map { (k, w) ->
                    val pad = p.kit.indexOf(k)
                    var n = (pad + 1).toString().padStart(2, '0') + "-" + slug(lib.titleOf(k).ifEmpty { "sound" })
                    while (!used.add(n)) n += "-2"
                    "$n.wav" to Wav.writeStereo16(w, 44100)
                }
                device.writeZip(f, entries)
                main.post { busy = null; share(f, "application/zip", "Share the stems") }
            } catch (e: Exception) {
                main.post { busy = null; say("The stems failed: ${e.message}") }
            }
        }
    }

    /** Build 7 of the overhaul: the notes as a MIDI file, one track per sound. */
    fun shareMidi(song: Boolean) {
        notes.trail("midi file ${if (song) "song" else "loop"}")
        if (song && project.songLen() == 0) { say("The song lane is empty."); return }
        if (!song && !project.pat().used()) { say("Loop ${Project.LETTERS[project.cur]} is empty."); return }
        val name = project.name.ifEmpty { "Untitled mess" }
        try {
            val f = File(sharedDir(), slug(name) + (if (song) "-song" else "-loop-" + Project.LETTERS[project.cur].lowercase()) + ".mid")
            val names = project.kit.filter { it.isNotEmpty() }.associateWith { lib.titleOf(it) }
            f.writeBytes(com.tideclock.messmachine.engine.MidiOut.write(project, song, 1, names))
            share(f, "audio/midi", "Share the MIDI file")
        } catch (e: Exception) { say("The MIDI file failed: ${e.message}") }
    }

    /* ---------------- notes for Claude ---------------- */

    val buildName: String get() = "${device.buildVersion} (${device.gitSha})"

    fun screenName(): String = tab.label + (overlay?.let { " > " + overlayName(it) } ?: "")

    private fun overlayName(o: Overlay): String = when (o) {
        is Overlay.Picker -> "sound picker (pad ${o.pad + 1})"
        is Overlay.Xy -> "XY setup (pad ${o.pad + 1})"
        is Overlay.Doctor -> "doctor (${lib.titleOf(o.key)})"
        Overlay.Files -> "messes"
        Overlay.Settings -> "settings"
        Overlay.Tempo -> "tempo"
        Overlay.Notes -> "notes"
        Overlay.Packs -> "packs"
        Overlay.Learn -> "learn"
        Overlay.Hunt -> "hunt"
        Overlay.Mouth -> "mouth control"
        Overlay.AudioCheck -> "latency"
        Overlay.Start -> "start card"
        Overlay.Account -> "account"
        is Overlay.Share -> "share"
        is Overlay.Vault -> "vault"
    }

    // ---- Audio check (MM-1): where the time goes between a tap and the sound ----
    private val touchLags = IntArray(32)
    private var touchN = 0
    /** Result of the speaker test in ms (median of the clicks heard), or -1. */
    var speakerMs by mutableStateOf(-1.0)
    var speakerNote by mutableStateOf("")
    /**
     * Tap along (Nov 29, the web build's latency test, on every platform): the middle of how late taps land after the
     * clicks they follow, in ms, or -1 before a run. No mic needed: a tap lands when the click is heard, plus the touch.
     */
    var tapAlongMs by mutableStateOf(-1)
    fun nowMs(): Long = device.uptimeMillis()

    /** A pad or the check's tap pad was touched: how long the touch took to reach the app. */
    fun noteTouch(eventUptimeMs: Long) {
        val d = device.uptimeMillis() - eventUptimeMs
        if (d in 0..1000) { touchLags[touchN and 31] = d.toInt(); touchN++ }
    }

    /** Middle of the last touches, in ms, or -1 before any. */
    fun touchMs(): Int {
        val n = minOf(touchN, 32)
        if (n == 0) return -1
        return touchLags.copyOf(n).sorted()[n / 2]
    }

    fun lagText(): String {
        val out = if (audio.outputMs >= 0) "${fmt(audio.outputMs, 0)} ms" else "not known yet"
        val wait = if (engine.hits > 0) "${fmt(engine.lastHitWaitNanos / 1e6, 1)} ms" else "no hits yet"
        val touch = touchMs().let { if (it >= 0) "$it ms (${minOf(touchN, 32)} taps)" else "no taps yet" }
        val spk = if (speakerMs >= 0) "${fmt(speakerMs, 0)} ms" else "not run"
        val along = if (tapAlongMs >= 0) "$tapAlongMs ms" else "not run"
        val buf = fmt(audio.ms(audio.bufferFrames), 1)
        return "output $out by Android's clock, buffer $buf ms, last hit waited $wait for a block, touch to app $touch, speaker test $spk, tap along $along, buffer grown ${audio.grown} and given back ${audio.shrunk}, ${latency.line()}" + (if (audio.grown > 0) " (up to ${audio.growVoices} voices sounding at a growth)" else "") + ", voices cut at the limit ${engine.stolen}, steady CPU ${audio.cpuHint}, out through ${audio.path}, fast path ${audio.fastPath}, screen ${if (smoothScreen) "smooth" else "60"}"
    }

    /** A short click for the tap pad and the speaker test: 3 ms of 2 kHz, loud enough for the mic. */
    val clickSample: com.tideclock.messmachine.engine.Sample by lazy {
        val n = rate * 3 / 1000
        val d = FloatArray(n) { k -> (kotlin.math.sin(2 * kotlin.math.PI * 2000.0 * k / rate) * .9 * (1 - k.toDouble() / n)).toFloat() }
        com.tideclock.messmachine.engine.Sample("check-click", d, rate)
    }

    fun checkClick() { engine.preview(clickSample, null, 0, false) }

    fun runSpeakerTest() {
        if (speakerNote == "Listening...") return
        speakerNote = "Listening..."
        device.thread("speaker-test") {
            val r = device.speakerTest(engine, rate, clickSample)
            main.post {
                speakerMs = r.first
                speakerNote = r.second
                latency.speakerDone(r.first)
                notes.trail("speaker test ${r.second}")
            }
        }
    }

    /**
     * MM-P242 (Dec 28): Phone check. One tap: the speaker test, then the loop plays for 60 seconds while the app counts
     * dropouts, the slowest sound blocks and screen stutters (and MIDI notes in, if a keyboard is plugged in), then the
     * numbers go out as a note by themselves. "" before a run; the line under the key while it runs and after.
     */
    var phoneCheckLine by mutableStateOf("")
        private set
    private var pcOn = false; private var pcFrames = 0; private var pcSlow = 0; private var pcWorst = 0L; private var pcLast = 0L
    private var pcMidiDown = 0; private val pcMidiHeld = HashSet<Int>()
    val phoneCheckRunning: Boolean get() = pcOn || phoneCheckLine.startsWith("Speaker") || phoneCheckLine.startsWith("Playing")
    fun phoneCheck(seconds: Int = 60) {
        if (phoneCheckRunning) return
        if (!project.pat().used() && project.songLen() == 0) { say("Phone check plays your loop: put a beat on this loop first (the first mess has one)."); return }
        notes.trail("phone check")
        phoneCheckLine = "Speaker test..."
        device.thread("phone-check") {
            val sp = try { device.speakerTest(engine, rate, clickSample) } catch (_: Throwable) { -1.0 to "the speaker test could not run" }
            main.post {
                speakerMs = sp.first; speakerNote = sp.second; latency.speakerDone(sp.first)
                val u0 = audio.underruns
                pcFrames = 0; pcSlow = 0; pcWorst = 0L; pcLast = 0L; pcMidiDown = 0; pcMidiHeld.clear(); pcOn = true
                if (!playing) togglePlay()
                phoneCheckLine = "Playing for $seconds seconds. Leave the phone be."
                main.postDelayed({ phoneCheckDone(sp, audio.underruns - u0, seconds) }, seconds * 1000L)
            }
        }
    }
    private fun phoneCheckTick(now: Long) {
        if (!pcOn) return
        if (pcLast != 0L) { val dt = now - pcLast; pcFrames++; if (dt > 33_000_000L) pcSlow++; if (dt > pcWorst) pcWorst = dt }
        pcLast = now
    }
    private fun phoneCheckMidi(note: Int, down: Boolean) {
        if (!pcOn) return
        if (down) { pcMidiDown++; pcMidiHeld.add(note) } else pcMidiHeld.remove(note)
    }
    private fun phoneCheckDone(sp: Pair<Double, String>, underruns: Int, seconds: Int) {
        pcOn = false
        if (playing) togglePlay()
        val stuck = pcMidiHeld.size
        val text = "Phone check on build $buildName: speaker ${if (sp.first > 0) "${sp.first.toInt()} ms" else "not measured (${sp.second})"}. " +
            "${lagText()}. In $seconds s of play: $underruns dropouts, slowest sound blocks ${audio.longBlocksText()}, engine ${audio.loadText()}, " +
            "screen ${pcFrames} frames, $pcSlow stutters, worst ${pcWorst / 1_000_000} ms" +
            (if (pcMidiDown > 0 || stuck > 0) ". MIDI: $pcMidiDown notes in, $stuck stuck" else ". MIDI: no notes in") + "."
        phoneCheckLine = "Sent: $underruns dropouts, $pcSlow stutters, speaker ${if (sp.first > 0) "${sp.first.toInt()} ms" else "not measured"}."
        saveNote("tuning", "phone check", text, true)
    }

    fun audioCheckSummary(): String = "Audio check on build $buildName. ${lagText()}. Long blocks: ${audio.longBlocksText()}. Engine ${audio.loadText()}, ${audio.underruns} underruns."

    fun switchGuide(v: Boolean) { guideOn = v; prefs.edit().putBoolean("guideOn", v).apply() }

    /**
     * Device, audio and mess facts that go under a note. The repo is public (MM-18): the mess summary goes only
     * with bug notes and crashes, and never the mess's name. Device and audio stay, since lag depends on them.
     */
    fun noteDetails(cat: String = "bug", crashed: Boolean = false): String {
        val p = project
        val loops = (0 until Project.NSLOTS).count { p.pats[it].used() }
        val (wDp, hDp) = device.screenDp()
        val shape = "$wDp x $hDp dp, view size ${(uiScale * 100).toInt()}%, dock ${if (dockOpen) "open" else "folded"}"
        return "**Device:** ${device.describe()}, screen $shape\n" +
            "**Audio:** ${rate} Hz, buffer ${audio.bufferFrames} frames, burst ${burst}, underruns ${audio.underruns}, engine load ${audio.loadText()}" + ((audio as? com.tideclock.messmachine.platform.AudioChain)?.let { "; delay chain: ${it.chainText()}" } ?: "") + "\n" +
            "**Lag:** ${lagText()}\n" +
            "**Long audio blocks:** ${audio.longBlocksText()}\n" +
            "**Screen:** $uiPerf\n" +
            (if (cat != "bug" && !crashed) "" else "**Mess:** ${p.bpm} BPM, swing ${p.swing}%, ${p.loadedCount()} pads, $loops loops, " +
            (if (p.songMode) "song mode (${p.songLen()} bars)" else "loop ${Project.LETTERS[p.cur]}") +
            ", keys ${if (keysMode) "on" else "off"}, chords $chordMode, repeat ${if (live.nr) "on (${live.arp})" else "off"}\n") +
            sampleNoteLine() + doubleHitLine()
    }

    fun saveNote(cat: String, topic: String, text: String, send: Boolean) {
        val (c, tp, tx) = notes.parsePrefix(text, cat, topic)
        if (tx.isBlank() && crash == null) { say("Write or say something first."); return }
        val n = MNote(newNoteId(device.nowMillis()), c, tp.trim(), tx, device.nowMillis(), buildName, screenName(), extra = crash ?: "")
        crash = null
        notes.add(n)
        notes.trail("note ${catLabel(c)}")
        noteCat = c
        prefs.edit().putString("noteCat", c).apply()
        if (send) notes.send(n, noteDetails(n.cat, n.extra.isNotEmpty())) { say(it) } else say("Saved on the phone. Send it when you are ready.")
    }

    fun sendNote(n: MNote) = notes.send(n, noteDetails(n.cat, n.extra.isNotEmpty())) { say(it) }

    /** Notes still on the phone (quick notes wait here until you send them). */
    val waitingNotes get() = notes.notes.filter { it.issue == 0 && !it.sent && it.status != "sending" }

    /** Send all: with the key every waiting note goes; without it, GitHub's page opens for the oldest one. */
    fun sendAllNotes() {
        val w = waitingNotes
        if (w.isEmpty()) { say("Nothing waiting."); return }
        if (!notes.hasKey) {
            val k = notes.openBundle(w, noteDetails("bug", false))
            say(if (k < w.size) "$k notes are on the GitHub page, newest first. Tap Submit there, then Send all again for the other ${w.size - k}." else "All $k notes are on one GitHub page, newest first. Tap Submit there.")
            return
        }
        for (n in w.reversed()) sendNote(n)
    }

    /* ---------------- the quick note (note #20): tap the bug, talk, tap it again ---------------- */

    /** null while not listening; what was heard so far while listening. */
    var quickText by mutableStateOf<String?>(null)
        private set
    private var quickCtx = ""
    private var quickTrail = ""
    private var quickScreen = ""
    /** For the tests: what the quick note "hears" (no recognizer under Robolectric). */
    var fakeVoice: String? = null
    private val voice: com.tideclock.messmachine.platform.SpeechIn = plat.speech({ t -> if (quickText != null) quickText = t }) { t, problem -> quickDone(t, problem) }

    fun bugTap() {
        if (crash != null) { overlay = Overlay.Notes; return }
        if (quickText != null) { quickStop(); return }
        val fake = fakeVoice != null
        // no speech service on this phone: the note box, as before
        if (!fake && !voice.available()) { overlay = Overlay.Notes; notes.trail("quick note: no speech service"); say("The phone's speech service is not reachable, so the note box opened. The keyboard's mic key works in it."); return }
        if (micOn || mouthOn || vocal.micInUse) { say(micBusy(micHolder())); return }
        val ok = fake || device.hasMicPermission()
        if (!ok) { askMicFor = MIC_FOR_NOTE; return }
        // what was on screen and what you just did, from the moment you started talking
        quickScreen = screenName()
        quickCtx = noteDetails("bug")
        quickTrail = notes.trailText()
        quickText = ""
        if (fake) quickText = fakeVoice else if (!voice.start()) { quickText = null; overlay = Overlay.Notes }
    }

    /** Quick notes go to Claude as soon as you stop talking, when the key is in (Nov 18); otherwise they wait. */
    var quickSendNow by mutableStateOf(prefs.getBoolean("quickSendNow", false))
        private set
    fun switchQuickSendNow() { quickSendNow = !quickSendNow; prefs.edit().putBoolean("quickSendNow", quickSendNow).apply() }

    fun quickStop() {
        if (quickText == null) return
        if (fakeVoice != null) quickDone(quickText.orEmpty(), null) else voice.stop()
    }

    fun quickDrop() {
        if (quickText == null) return
        voice.cancel()
        quickText = null
        say("Note dropped.")
    }

    private fun quickDone(t: String, problem: String?) {
        quickText = null
        if (t.isBlank()) { say(problem ?: "Heard nothing, so no note was kept."); return }
        val (c, tp, tx) = notes.parsePrefix(t, noteCat, "")
        notes.add(MNote(newNoteId(device.nowMillis()), c, tp.trim(), tx, device.nowMillis(), buildName, quickScreen, ctx = quickCtx, ctxTrail = quickTrail))
        notes.trail("quick note ${catLabel(c)}")
        if (quickSendNow && notes.hasKey) { notes.notes.firstOrNull()?.let { sendNote(it) }; return }
        say("${catLabel(c)} note kept (${waitingNotes.size} waiting). Send them from Notes in the ☰ menu." + (problem?.let { " $it" } ?: ""))
    }

    /* ---------------- update from inside the app ---------------- */

    val updater: com.tideclock.messmachine.platform.AppUpdater = plat.updater()

    fun installUpdate() {
        if (!updater.ready) { updater.check(false); return }
        if (!updater.allowed()) { say("Turn on \"Allow from this source\" for Mess Machine, then come back and tap Update. Android asks this once."); return }
        updater.download { saveNow(); notes.trail("update to build ${updater.latest}") }
    }

    /** Check for Claude's replies, and send any note that waited for a connection. */
    fun checkNotes() {
        notes.sendWaiting({ noteDetails(it.cat, it.extra.isNotEmpty()) }) { say(it) }
        notes.checkReplies { say(it) }
    }

    /** The note box opens on the kind of note you sent last (note #16: everything arrived as Bug). */
    var noteCat by mutableStateOf(prefs.getString("noteCat", "bug") ?: "bug")
        private set

    /* ---------------- favorites ---------------- */

    fun toggleFav(key: String) {
        favs = if (key in favs) favs - key else favs + key
        prefs.edit().putStringSet("favs", favs).apply()
    }

    /* ---------------- piano keyboards under the pads ---------------- */

    /** Which pad's hold menu is open, or -1. */
    var padMenu by mutableIntStateOf(-1)

    /* ---------------- Menu, then tap (Nov 18, Tyler) ---------------- */

    /** Menu was tapped: the next thing you touch opens its settings instead of playing. */
    /** The look (Nov 18): "classic" (today's), "dark" or "light" (the Pro looks: icon tiles on printed rails). */
    // Nov 21: the hardware panel is the Look for everyone, once (Tyler's call); after that, whatever is picked stays
    var look by mutableStateOf(run {
        if (!prefs.getBoolean("panelLook", false)) prefs.edit().putBoolean("panelLook", true).putString("look", "panel").apply()
        // Dec 7 (stage 1): the button looks are Panel and Classic; a saved Pro dark or Pro light comes back as Panel
        keptLook(prefs.getString("look", "panel"))
    })
        private set
    init { com.tideclock.messmachine.ui.UiLook.id = look }
    fun pickLook(v: String) { val k = keptLook(v); look = k; com.tideclock.messmachine.ui.UiLook.id = k; prefs.edit().putString("look", k).apply(); notes.trail("look $k") }
    /** Large keys (Nov 21): every key about a quarter bigger, for playing at 70 to 80 percent view size */
    var largeKeys by mutableStateOf(prefs.getBoolean("largeKeys", false))
        private set
    init { com.tideclock.messmachine.ui.UiLook.large = largeKeys }
    fun switchLargeKeys(v: Boolean) { largeKeys = v; com.tideclock.messmachine.ui.UiLook.large = v; prefs.edit().putBoolean("largeKeys", v).apply(); notes.trail("large keys $v") }
    /** build 5 of the overhaul: the colour skin, separate from the Look (the button skin) */
    var skin by mutableStateOf(com.tideclock.messmachine.ui.Skins.byId(prefs.getString("skin", "specimen")).id)
    init { com.tideclock.messmachine.ui.C.skin = com.tideclock.messmachine.ui.Skins.byId(skin) }
    fun pickSkin(v: String) {
        val k = com.tideclock.messmachine.ui.Skins.byId(v)
        skin = k.id; com.tideclock.messmachine.ui.C.skin = k
        prefs.edit().putString("skin", k.id).apply(); notes.trail("skin ${k.id}")
    }
    /** In the Pro looks, a small word under each bar icon (on until you know them). */
    var proWords by mutableStateOf(prefs.getBoolean("proWords", true))
        private set
    fun switchProWords() { proWords = !proWords; prefs.edit().putBoolean("proWords", proWords).apply() }
    /** Nov 22 (Tyler): the tabs sit in one milled slot and the page you are on is the raised block. Off = keys as before. */
    /** Nov 22: the words under the keys sit on little plates in block letters (off: the stamped words as before). */
    var wordPlate by mutableStateOf(prefs.getBoolean("wordPlate", true))
        private set
    fun switchWordPlate() { wordPlate = !wordPlate; prefs.edit().putBoolean("wordPlate", wordPlate).apply() }
    var tabSlot by mutableStateOf(prefs.getBoolean("tabSlot", true))
        private set
    fun switchTabSlot() { tabSlot = !tabSlot; prefs.edit().putBoolean("tabSlot", tabSlot).apply(); notes.trail("tab slot $tabSlot") }

    var menuArmed by mutableStateOf(false)
    /** The settings tray above the bottom bar: what it shows ("lfo:3", "glide:3", "hold"...), or null. */
    var tray by mutableStateOf<String?>(null)
    /** The last control touched that has settings, for Menu twice. */
    var lastTouch: String? = null
    /** Flick up off a button to open its settings (off until you turn it on in Settings). */
    var flickOn by mutableStateOf(prefs.getBoolean("flickOn", false))
        private set
    fun switchFlick() { flickOn = !flickOn; prefs.edit().putBoolean("flickOn", flickOn).apply() }
    /** Flick up off a pad: its Edit tray. On by default (Nov 21 note: pressing Edit every time felt limiting). */
    var padFlick by mutableStateOf(prefs.getBoolean("padFlick", true))
    fun switchPadFlick() { padFlick = !padFlick; prefs.edit().putBoolean("padFlick", padFlick).apply() }

    /**
     * HotKeys (Nov 21 video): what a quick swipe off a pad does, one action per direction, set in Settings. padFlick
     * above is the on and off for all four. Up opens the Edit tray, down the Padiano, left Sample, right FX.
     */
    val swipe = mutableStateMapOf<String, String>().apply { for ((d, def) in SWIPE_DEFAULTS) put(d, prefs.getString("swipe-$d", def) ?: def) }
    init {
        // Dec 9 (C1): once, a phone still on the old default (up opens the Edit tray) moves to mute
        if (!prefs.getBoolean("dec9-mute-up", false)) {
            if ((swipe["up"] ?: "edit") == "edit") { swipe["up"] = "mute"; prefs.edit().putString("swipe-up", "mute").apply() }
            prefs.edit().putBoolean("dec9-mute-up", true).apply()
        }
    }
    fun setSwipe(dir: String, act: String) { swipe[dir] = act; prefs.edit().putString("swipe-$dir", act).apply(); notes.trail("hotkey $dir $act"); washAll = true }

    /** Whether a swipe this way does anything (HotKeys), so only a real swipe cancels the hit under it. */
    fun swipeDoes(dir: String): Boolean = padFlick && sphere == null && !locked && (swipe[dir] ?: "off").let { it != "off" && swipeOpens(it) }

    /** MM-P64: pad swipes open at Inchworm; the Padiano swipe at Caterpillar, the FX strip at Cocoon. */
    fun swipeOpens(act: String): Boolean = when (act) {
        "padiano" -> opens(Feat.PADIANO)
        "fx" -> opens(Feat.FX)
        "off" -> false
        else -> opens(Feat.PAD_SWIPES)
    }

    /** A swipe off pad d (on screen) toward dir: does whatever HotKeys says. */
    fun padSwipe(tag: String, dir: String) {
        val d = tag.substringAfterLast('-').toIntOrNull() ?: return
        if (emptyPads.swipe(d, dir)) return
        padSwipeAt(bank * Project.BANK + d, dir, tag)
    }

    /** A swipe off any pad, the Synth tab's pad tile included (tag: the grid pad's tag, or null off the grid). */
    fun padSwipeAt(pad: Int, dir: String, tag: String?) {
        if (!padFlick || sphere != null || locked) return
        val act = swipe[dir] ?: "off"
        if (act == "off" || !swipeOpens(act)) return
        val k = project.kit.getOrNull(pad).orEmpty()
        if (k.isEmpty() && act != "edit") return
        if (pad < Project.NPADS && project.sel != pad) selectPad(pad, false)
        // the scratch synth's tile: Edit and FX open its tray; Sample and Padiano are the Synth page it sits on
        if (pad == Project.SCRATCH) {
            notes.trail("swipe $dir $act scratch")
            when (act) {
                "edit", "pack" -> if (tray == "edit:$pad") tray = null else openTray("edit:$pad")
                "fx" -> if (tray == "edit:$pad" && editTab == "fx") tray = null else { pickEditTab("fx"); openTray("edit:$pad") }
                "mute" -> toggleMute(k)
                "padiano" -> synthKeysHidden = !synthKeysHidden
                else -> {}
            }
            return
        }
        notes.trail("swipe $dir $act ${pad + 1}")
        // Nov 21: the same swipe again closes what it opened
        val packShows = { strip: String -> pad in keyboards && strip in packOf(pad) && strip !in (packHidden[pad] ?: emptySet()) }
        when (act) {
            "edit" -> if (tray == "edit:$pad") tray = null else if (tag != null) openSettingsFor(tag) else openTray("edit:$pad")
            "padiano" -> { tray = null; padMenu = -1; if (packShows("keys")) toggleKeyboard(pad) else openPadiano(pad) }
            "pack" -> { tray = null; padMenu = -1; togglePack(pad) }
            "sample" -> { tray = null; padMenu = -1; if (Project.isSynth(k)) tab = Tab.Synth else overlay = Overlay.Doctor(k) }
            "mute" -> togglePadMute(pad)
            // Nov 22 (Tyler): in every layout, swipe right opens the pad's FX as a strip under its row (the pads, the
            // dock and the tabs stay live); the same swipe again closes it
            "fx" -> {
                padMenu = -1
                // off the Synth page's tile there is no row to open under: the tray, as before
                if (tag == null) { if (tray == "edit:$pad" && editTab == "fx") tray = null else { pickEditTab("fx"); openTray("edit:$pad") }; return }
                tray = null
                // Nov 29 (Tyler): swipe right is the FX strip alone, without the keys, so it is not the same as swipe down
                // (the Padiano); swipe down brings the keys back
                if (packShows("fx") && PACK_STRIPS.none { it.first != "fx" && packShows(it.first) }) toggleKeyboard(pad)
                else {
                    if ("fx" !in packOf(pad)) togglePackStrip(pad, "fx")
                    packHidden[pad] = PACK_STRIPS.map { it.first }.filter { it != "fx" }.toSet()
                    if (pad !in keyboards) toggleKeyboard(pad)
                }
            }
        }
    }

    /** Out from under the pad's row: its FannyPack with the Padiano in it (adds the Padiano when the pack has none). */
    fun openPadiano(pad: Int) {
        if (project.kit.getOrNull(pad).isNullOrEmpty()) { say("Put a sound on pad ${pad + 1} first."); return }
        if ("keys" !in packOf(pad)) setPadOpt(pad, commit = false) { pack = (packOf(pad) + "keys").let { now -> PACK_STRIPS.map { it.first }.filter { it in now } }.joinToString(",") }
        packHidden[pad] = (packHidden[pad] ?: emptySet()) - "keys"
        if (pad !in keyboards) toggleKeyboard(pad)
    }

    /** Is any Padiano showing right now (chords come out of a Padiano). */
    fun padianoOut(): Boolean = keyboards.any { "keys" in packOf(it) && "keys" !in (packHidden[it] ?: emptySet()) }

    /** The Edit tray's open drawer (sound, fx, keys, mod, more); it stays where you left it. */
    var editTab by mutableStateOf(prefs.getString("editTab", "sound") ?: "sound")
    fun pickEditTab(t: String) { editTab = t; prefs.edit().putString("editTab", t).apply() }
    fun closeEdit() { if (tray?.startsWith("edit:") == true) tray = null }

    /** MM-P210: the pitch wheel and filter lie on their sides (the Perform Row), so a swipe up is free for their settings. */
    fun sidewaysSliders(): Boolean = layout == "new" && barsSide.isEmpty()

    fun openTray(kind: String?) { tray = kind; menuArmed = false; if (kind != null) { pedalOpen = null; voxOpen = null; notes.trail("settings $kind") } }  // Fix list E16: one tray

    /** The Menu button: the first tap arms it, the second opens what you touched last (the picked pad when nothing). */
    fun menuTap() {
        if (padMenu >= 0 || tray != null) { padMenu = -1; tray = null; menuArmed = false; return }
        if (!menuArmed) { menuArmed = true; return }
        menuArmed = false
        if (!openSettingsFor(lastTouch ?: "pad-${project.sel % Project.BANK}")) openSettingsFor("pad-${project.sel % Project.BANK}")
    }

    /** Pad tags carry the place in the bank; every other tag ends in the pad it belongs to. */
    private fun tagPad(tag: String): Int = tag.substringAfterLast('-').toIntOrNull() ?: project.sel

    /** What settings a control has, as a tray kind, or null when it has none. */
    fun settingsKind(tag: String): String? {
        fun p() = tagPad(tag)
        return when {
            Regex("^pad-(pick-)?\\d+$").matches(tag) -> "pad"
            tag.startsWith("glide-") && !tag.startsWith("glide-always") && !tag.startsWith("glide-legato") -> "glide:${p()}"
            tag.startsWith("lfo") -> "lfo:${p()}"
            tag.startsWith("fx-") && tag != "fx-toggle" || tag.startsWith("fxstrip-") -> "fx:${p()}"
            tag.startsWith("xyp-") || tag.startsWith("piano-xy-") || tag == "dock-xy" -> "xy:${if (tag == "dock-xy") project.sel else p()}"
            tag.startsWith("piano-keys-") || tag.startsWith("piano-set-") || tag.startsWith("chord-slots-") -> "padiano:${tag.substringAfterLast('-').toIntOrNull() ?: project.sel}"
            tag.startsWith("pack-") -> "pack:${p()}"
            tag == "hold-toggle" || tag.startsWith("dock-hold") -> "hold"
            tag == "chords-toggle" || tag == "keysbar-open" -> "keys"
            tag == "dock-repeat" || tag == "dock-rate" || tag == "repeat-toggle" || tag.startsWith("rate-") -> "repeat"
            tag.startsWith("dock-pitch") -> "wheel"
            tag == "dock-mouth" -> "mouth"
            tag == "dock-cut" || tag == "dock-res" || tag == "dock-target" || tag == "dock-stay" -> "dockfilter"
            tag == "bpm" -> "tempo"
            tag == "loop-open" || tag == "position" -> "loops"
            // the Synth tab's pad tile: its Edit tray (Edit, then tap; and how its swipes are found)
            tag == "synth-tile" -> "edit:$synthTilePad"
            else -> null
        }
    }

    /** Open the settings for a control. False when it has none. */
    fun openSettingsFor(tag: String): Boolean {
        val k = settingsKind(tag) ?: return false
        menuArmed = false
        when {
            k == "pad" -> {
                val d = tag.substringAfterLast('-').toInt()
                val pad = bank * Project.BANK + d
                if (project.sel != pad) selectPad(pad, false)
                // the overhaul's last build: in the new layouts a loaded pad opens the Edit tray; Classic keeps the menu
                if (layout != "classic" && project.kit[pad].isNotEmpty()) { padMenu = -1; openTray("edit:$pad") }
                else { tray = null; padMenu = pad }
            }
            k.startsWith("xy:") -> { tray = null; overlay = Overlay.Xy(k.substringAfter(':').toInt()) }
            k == "keys" -> { tray = null; switchKeysBar(true) }
            k == "tempo" -> { tray = null; overlay = Overlay.Tempo }
            k == "mouth" -> { tray = null; overlay = Overlay.Mouth }
            k == "loops" -> { tray = null; loopStripOpen = true }
            else -> openTray(k)
        }
        return true
    }

    /** A touch anywhere (seen before the control gets it): remembered for Menu twice. */
    fun noteTouch(tag: String?) { if (tag != null && tag != "open-padmenu" && settingsKind(tag) != null) lastTouch = tag }

    /** One piano per row of pads: it drops right under the row its pad sits in. */
    fun toggleKeyboard(pad: Int) {
        if (pad in keyboards) { keyboards.remove(pad); return }
        if (huntLocked(Hunt.Gate.PADIANO)) return
        if (!opens(Feat.PADIANO)) return
        if (project.kit[pad].isEmpty()) { say("Put a sound on pad ${pad + 1} first."); return }
        val b = pad / Project.BANK
        val row = (pad % Project.BANK) / 4
        keyboards.removeAll { it / Project.BANK == b && (it % Project.BANK) / 4 == row }
        keyboards.add(pad)
        // a pack opened with nothing in it starts with Keys (the Padiano), as the Padiano always did (build 85)
        if (packOf(pad).isEmpty()) setPadOpt(pad, commit = false) { pack = "keys" }
        // Hold and Chords are on the bottom dock with every Padiano (build 84); the key panel opens from its button
        if (bank != b) bank = b
        notes.trail("piano pad ${pad + 1}")
    }

    /**
     * The key, chords and Hold bar on the Play tab and the Synth tab: shut, it is one slim row (Hold, and what is set);
     * open, it has everything. Keys mode always shows it open.
     */
    /** The lowest note the Roll shows; it shows two octaves up from here (C3 to C5 to start). */
    var rollLo by mutableIntStateOf(-12)

    var keysBarOpen by mutableStateOf(false)
        private set
    fun switchKeysBar(v: Boolean = !keysBarOpen) { keysBarOpen = v; notes.trail("keys bar ${if (v) "open" else "shut"}"); if (!v) jam.panelClosed() }

    private var heldHintSaid = false
    /** A hold on a pad that sounds while held opens no menu: say where its menu is, once. */
    fun heldPadHint(pad: Int) {
        if (heldHintSaid) return
        heldHintSaid = true
        say("Pad ${pad + 1} plays for as long as you hold it, so a hold opens no menu. Flick it up for its settings.")
    }

    /** Pads with a synth on them, for the Synth tab's pad picker (note #12). */
    fun synthPads(): List<Int> = (0 until Project.NPADS).filter { Project.isSynth(project.kit[it]) }

    /** From the Synth tab: this pad's Padiano opens under its row on the pad grid, and the grid shows (note #11). */
    fun padianoOnGrid(pad: Int) {
        if (project.kit[pad].isEmpty()) return
        keysMode = false
        if (pad !in keyboards) toggleKeyboard(pad) else bank = pad / Project.BANK
        tab = Tab.Pads
    }

    /** View size, so more fits on the screen. 1 = normal. */
    var uiScale by mutableFloatStateOf(prefs.getFloat("uiScale", 1f))
        private set
    init { com.tideclock.messmachine.ui.UiLook.scale = uiScale }

    /** Nov 29 (Tyler's review): pads shrink to fit what is open under them ("fit"), or stay fixed ("medium", "big"). */
    // MM-P63 (Dec 9): Small, Medium (does what Fit did) and Big; a saved Fit or old Medium is Medium now
    var padSize by mutableStateOf((prefs.getString("padFit", "medium") ?: "medium").let { if (it == "fit") "medium" else it })
        private set
    fun pickPadSize(v: String) { padSize = v; prefs.edit().putString("padFit", v).apply(); notes.trail("pad size $v") }

    fun setViewSize(v: Float) {
        // MM-P62 (Dec 9): one slider from 50% to 120%
        uiScale = v.coerceIn(.5f, 1.3f)
        com.tideclock.messmachine.ui.UiLook.scale = uiScale
        prefs.edit().putFloat("uiScale", uiScale).apply()
    }

    /** Padiano note ids: 10000 + pad * 200 + (pitch + 96), so pitch -96..103 never collide (extra rows reach high). */
    fun pianoId(pad: Int, p: Int) = 10000 + pad * 200 + (p + 96)

    /* ---------------- Padiano settings ---------------- */

    /** Squares (one row of small squares, the default) or the Keys piano. */
    var padianoKeys by mutableStateOf(prefs.getBoolean("padKeys", false))
        private set
    /** How many semitones the Squares show, 7 to 36. */
    var padianoN by mutableIntStateOf(prefs.getInt("padN", 13).coerceIn(7, 36))
        private set
    /** Height: 0 small, 1 medium, 2 large, 3 extra large (taller, and the squares a bit wider). */
    var padianoSize by mutableIntStateOf(prefs.getInt("padSize", 1).coerceIn(0, 4))
        private set
    /** Rows of notes on each Padiano, 1 to 3: each row up is the same notes an octave higher. */
    var padianoRows by mutableIntStateOf(prefs.getInt("padRows", 1).coerceIn(1, 3))
        private set
    /** Lowest note shown on each pad's Padiano (moved an octave at a time with ◀ ▶). */
    val padianoBase = mutableStateMapOf<Int, Int>()

    fun switchPadianoKeys(v: Boolean) { padianoKeys = v; prefs.edit().putBoolean("padKeys", v).apply() }
    fun changePadianoN(n: Int) { padianoN = n.coerceIn(7, 36); prefs.edit().putInt("padN", padianoN).apply() }
    fun changePadianoSize(n: Int) { padianoSize = n.coerceIn(0, 4); prefs.edit().putInt("padSize", padianoSize).apply() }
    fun changePadianoRows(n: Int) { padianoRows = n.coerceIn(1, 3); prefs.edit().putInt("padRows", padianoRows).apply(); notes.trail("padiano rows $padianoRows") }
    fun shiftPadiano(pad: Int, by: Int) { padianoBase[pad] = ((padianoBase[pad] ?: 0) + by).coerceIn(-36, 24) }

    /** Chords can play, or just show their notes on the piano so you can play them yourself. */
    var chordPlay by mutableStateOf(prefs.getBoolean("chordPlay", true))
        private set

    fun switchChordPlay(v: Boolean) { chordPlay = v; prefs.edit().putBoolean("chordPlay", v).apply() }

    /** Nov 22 (Tyler: smooth chord changes as the default): each chord takes the inversion nearest the last one. */
    var chordSmooth by mutableStateOf(prefs.getBoolean("chordSmooth", true))
        private set
    fun switchChordSmooth(v: Boolean) { chordSmooth = v; prefs.edit().putBoolean("chordSmooth", v).apply(); lastVoiced.clear(); notes.trail("chords ${if (v) "smooth" else "root"}") }
    /** The last chord each pad played, for smooth changes. */
    private val lastVoiced = HashMap<Int, IntArray>()
    /** A chord as played live: smoothed against the pad's last chord when Smooth is on. */
    fun voiced(pad: Int, ps: IntArray): IntArray {
        if (!chordSmooth || ps.size < 3) return ps
        return Theory.smooth(ps, lastVoiced[pad]).also { lastVoiced[pad] = it }
    }

    /**
     * The notes the chord mode builds on a key: root on the bottom, never folded note by note (build 84, note #18).
     * With a chord set (Nov 22): a key in the scale plays its degree's chord, a key outside it a colour chord, all in
     * key. Live playing smooths it (voiced); the Roll writes it as is.
     */
    fun chordFor(p: Int): IntArray {
        if (chordMode == "off") return intArrayOf(p)
        val idx = chordIdx(p)
        return if (idx == Int.MIN_VALUE) intArrayOf(p) else Theory.chordOf(p, idx, chordMode, project.scale, project.root)
    }

    /** The chord-set slot (plus octaves) a key plays, or 0 for the other chord types; MIN_VALUE when it plays a single note. */
    fun chordIdx(p: Int): Int = if (chordMode.startsWith("set:")) Theory.setIndexOfKey(p, chordMode, project.scale, project.root) else 0

    /** The chord mode to come back to when Chords is switched on again from the bottom bar. */
    var lastChordMode by mutableStateOf(prefs.getString("chordLast", "triad") ?: "triad")
        private set

    /** One tap between chords and single notes (Tyler, Nov 17): Off remembers what was on. */
    fun toggleChords() {
        if (chordMode == "off" && !opens(Feat.CHORDS)) return
        if (chordMode != "off") { lastChordMode = chordMode; prefs.edit().putString("chordLast", chordMode).apply(); pickChordMode("off") }
        else {
            pickChordMode(lastChordMode)
            // Nov 21 video: chords come out of a Padiano, so turning them on with none out opens the picked pad's
            if (!keysMode && !padianoOut() && tab == Tab.Pads && project.kit.getOrNull(project.sel).orEmpty().isNotEmpty()) {
                openPadiano(project.sel); say("Chords play from the Padiano: pad ${project.sel + 1}'s is out.")
            }
        }
    }

    /** A chord set's slot played from the Padiano's slot row. j is the slot, oct whole octaves from the Padiano. */
    fun slotDown(pad: Int, j: Int, oct: Int) {
        if (project.kit[pad].isEmpty()) return
        if (midiMapOn) midiAim(MidiTarget("slot", pad, j))
        val n = Theory.setSize(chordMode)
        if (n == 0 || j !in 0 until n) return
        val idx = j + n * oct
        val ps = if (chordPlay) voiced(pad, Theory.chordOf(0, idx, chordMode, project.scale, project.root)) else Theory.chordOf(0, idx, chordMode, project.scale, project.root)
        lastChord = Theory.slotName(chordMode, j, project.root) + " · " + Theory.chordNotes(ps) + (if (!chordPlay) " (showing)" else "")
        notes.trail("slot ${pad + 1} ${j + 1}")
        melodicDown(pianoId(pad, SLOT_P + j), pad, if (chordPlay) ps else intArrayOf(ps.first()))
    }

    fun slotUp(pad: Int, j: Int) = melodicUp(pianoId(pad, SLOT_P + j))

    /*
     * MM-P102 Smash (Tyler's go, Dec 15: "you always see all of the options in the beginning... then you smash it
     * down"): flick a chord box up off the top to pick it; Smash shows only the picks, Unsmash all of them again. Kept
     * per pad with the mess, for one chord set at a time. Slots are degrees of the set, so picks follow the key.
     */

    /** The chord boxes picked on this pad under the chord set that is on (none under another set or no set). */
    fun smashPicks(pad: Int): List<Int> {
        if (!chordMode.startsWith("set:")) return emptyList()
        val o = project.opt(pad)
        // MM-P112: a "|" in a set name is stored as "/", so compare the same way
        if (o.smashSet() != chordMode.removePrefix("set:").replace("|", "/")) return emptyList()
        val n = Theory.setSize(chordMode)
        return o.smashPicks().filter { it < n }
    }
    /** The Padiano shows only the picked boxes. */
    fun smashed(pad: Int): Boolean = smashPicks(pad).isNotEmpty() && project.opt(pad).smashOn()
    /** MM-P90: the chord set list shows every set (More chord sets), not only those that fit the scale. */
    var allChordSets by mutableStateOf(false)
    /** MM-P106: taps on the chord boxes pick them instead of playing (the Pick key under them). */
    var smashPicking by mutableStateOf(false)
    /** A tap on a box with Pick on: picks it, or lets it go if it was picked. Letting go of the last pick shows every box again. */
    fun smashPick(pad: Int, j: Int) {
        if (!chordMode.startsWith("set:") || j !in 0 until Theory.setSize(chordMode)) return
        val picks = smashPicks(pad).toMutableSet()
        val on = smashed(pad)
        val added = picks.add(j)
        if (!added) picks.remove(j)
        setPadOpt(pad) { smashWith(chordMode.removePrefix("set:"), picks, on && picks.isNotEmpty()) }
        notes.trail("smash ${pad + 1} ${if (added) "pick" else "drop"} ${j + 1}")
        // MM-P106: no message (it sat over the Smash key); the lime corners show the picks
    }
    /** Smash down to the picks, or Unsmash back to every box. */
    fun switchSmash(pad: Int) {
        val picks = smashPicks(pad)
        if (picks.isEmpty()) { say("Tap Pick chords, then the chord boxes you want, then Smash."); return }
        val on = !smashed(pad)
        if (on) smashPicking = false
        setPadOpt(pad) { smashWith(chordMode.removePrefix("set:"), picks, on) }
        notes.trail("smash ${pad + 1} ${if (on) "down" else "up"}")
    }

    /* ---------------- mouth control: the mic as a hands-free XY ---------------- */

    val mouthMic: com.tideclock.messmachine.platform.MouthIn = plat.mouthIn()
    /** MM-P144 Sing, MM-P145 Beatbox and MM-P119 live play (Vocal.kt): they share the mic above, one at a time. */
    val vocal = Vocal(this, plat, prefs)
    /** Dec 23 sweep: Old reverb, Throws reach my voice, live Duck (EngineFx.kt). */
    val engineFx = EngineFx(this, prefs)
    /** MM-P119: a take kept from the live mic lands like any take (Rec set micOn when it started). */
    fun liveTakeDone(take: Sample?, pad: Int) = takeArrived(take, pad)
    /** MM-P119 with MM-P113: a Live room Rec started keeping the live mic (the take banner shows, a second Rec stops it). */
    fun liveTakeStarted() { micOn = true; micPad = -1 }
    /**
     * Dec 19 review: stop the take that is recording, whichever mic has it: the Bench's, or a take kept from the live mic
     * (MM-P119, where the Bench has nothing to stop). Every "tap again to stop" path uses this.
     */
    fun stopAnyTake() { if (vocal.liveTaking) vocal.liveTake(-1) else bench.stopMic() }
    /** Who has the mic right now, in a word or two, or null when it is free. */
    fun micHolder(): String? = when {
        micOn -> if (vocal.liveTaking) "a live take" else "a take"
        mouthOn -> "Mouth control"
        tunerMic -> "the tuner"
        else -> vocal.holder()
    }
    /** The one line for a busy mic, the same words everywhere. */
    fun micBusy(who: String?): String = "The mic is busy: ${who ?: "something"} has it. Stop that first."
    /** Mouth control is listening. */
    var mouthOn by mutableStateOf(false)
        private set
    /** What the vowel moves (dark "ooo" to bright "eee"), and what loudness moves; -1 is nothing. */
    var mouthVowelTo by mutableIntStateOf(prefs.getInt("mouthX", Engine.T_FILTER))
        private set
    var mouthLevelTo by mutableIntStateOf(prefs.getInt("mouthY", -1))
        private set
    /** When you go quiet: true keeps the last place (like Stay), false lets go (springs back). */
    var mouthStay by mutableStateOf(prefs.getBoolean("mouthStay", true))
        private set
    /** The gate in dB: quieter than this is not you. */
    var mouthGate by mutableFloatStateOf(prefs.getFloat("mouthGate", -46f))
        private set
    /** What the meter shows: vowel 0..1, level 0..1, and whether you are making a sound. */
    var mouthNow by mutableStateOf(Triple(0f, 0f, false))
        private set
    /** You are making a sound right now (its own state, so the dock doesn't redraw for every wobble of the meter). */
    var mouthHeard by mutableStateOf(false)
        private set
    private var mouthPadNow = -1
    private var mouthLast = 0f to 0f

    /** The mouth's own two-way XY: X is the vowel, Y the loudness. Filter (and anything set to turn down) closes as
     * you go dark or quiet, so "ooo" is a closed filter and "eee" an open one, the way a wah sounds. */
    private fun mouthSetup(): XySetup {
        fun dir(t: Int) = if (t < 0) XyDir() else XyDir(t, xyTarget(t).def)
        return XySetup("Mouth", false, listOf(dir(mouthVowelTo), dir(mouthLevelTo), XyDir(), XyDir()), spring = !mouthStay)
    }
    private fun mouthAmount(t: Int, v: Float): Float = if (t == Engine.T_FILTER || xyTarget(t).def < 0) 1f - v else v

    fun switchMouth(v: Boolean = !mouthOn) {
        if (v == mouthOn) return
        if (!v) {
            mouthMic.stop()
            mouthOn = false
            mouthHeard = false
            mouthRelease()
            notes.trail("mouth off")
            return
        }
        if (micOn) { say(micBusy(micHolder())); return }
        val ok = device.hasMicPermission()
        if (!ok) { askMicFor = MIC_FOR_MOUTH; return }
        stopTuner()
        vocal.yieldMic()
        mouthMic.tracker.gateDb = mouthGate
        if (!mouthMic.start()) { say("The mic would not open. Another app may be using it."); return }
        mouthOn = true
        notes.trail("mouth on, vowel moves ${xyTarget(mouthVowelTo).name}, loudness moves ${xyTarget(mouthLevelTo).name}")
        if (project.kit[project.sel].isEmpty()) say("Mouth control moves the pad you picked. Pick a pad with a sound.")
    }

    fun pickMouthVowel(t: Int) { mouthRelease(); mouthVowelTo = t; prefs.edit().putInt("mouthX", t).apply() }
    fun pickMouthLevel(t: Int) { mouthRelease(); mouthLevelTo = t; prefs.edit().putInt("mouthY", t).apply() }
    fun switchMouthStay(v: Boolean) { mouthStay = v; prefs.edit().putBoolean("mouthStay", v).apply(); if (!v) mouthRelease() }
    fun changeMouthGate(db: Float) { mouthGate = db.coerceIn(-70f, -20f); mouthMic.tracker.gateDb = mouthGate; prefs.edit().putFloat("mouthGate", mouthGate).apply() }

    /** Let go of the pad the mouth was moving (it springs back, or keeps the last place with Stay). */
    private fun mouthRelease() {
        val pad = mouthPadNow
        if (pad < 0) return
        mouthPadNow = -1
        xyMove(pad, mouthLast.first, mouthLast.second, false, setup = mouthSetup().copy(spring = true))
    }

    /** Every frame while listening: the mouth moves the picked pad (and Rec, while playing, records it). */
    private fun mouthTick() {
        if (!mouthOn) return
        val t = mouthMic.tracker
        if (!mouthMic.running) { mouthOn = false; mouthRelease(); say("The mic stopped."); return }
        mouthApply(t.vowel, t.level, t.on)
    }

    /** One reading of the mouth (vowel 0..1, level 0..1, making a sound or not) moves the picked pad. Tests call it too. */
    fun mouthApply(vw: Float, lv: Float, heard: Boolean) {
        if (overlay == Overlay.Mouth && (mouthNow.first != vw || mouthNow.second != lv || mouthNow.third != heard)) mouthNow = Triple(vw, lv, heard)
        if (mouthHeard != heard) mouthHeard = heard
        val pad = project.sel
        if (mouthPadNow >= 0 && mouthPadNow != pad) mouthRelease()
        if (project.kit.getOrNull(pad).isNullOrEmpty()) return
        if (heard) {
            val fx = if (mouthVowelTo < 0) 0f else mouthAmount(mouthVowelTo, vw)
            val fy = if (mouthLevelTo < 0) 0f else mouthAmount(mouthLevelTo, lv)
            mouthLast = fx to fy
            mouthPadNow = pad
            xyMove(pad, fx, fy, true, setup = mouthSetup())
        } else if (mouthPadNow >= 0 && !mouthStay) mouthRelease()
    }

    /* ---------------- repeat patterns: which repeats play ---------------- */

    /** Your own pattern, kept for next time (x plays, . rests), 2 to 16 long. */
    var ownPattern by mutableStateOf(prefs.getString("nrPatOwn", "xx.x..x.")!!.filter { it == 'x' || it == '.' }.take(16).ifEmpty { "xx." })
        private set

    init { live.nrPat = prefs.getString("nrPat", "")!!.filter { it == 'x' || it == '.' }.take(16); live.recExact = prefs.getBoolean("recExact", false) }

    /** Rec: snap live hits to the 16ths (as always), or record them exactly where played on the finer grid (Nov 18). */
    fun switchRecExact() { val v = !live.recExact; prefs.edit().putBoolean("recExact", v).apply(); setLive { recExact = v } }

    /** Pick repeat's pattern ("" plays every repeat). Turns Repeat on, since a pattern is for hearing. */
    fun setRepeatPattern(p: String) {
        val clean = p.filter { it == 'x' || it == '.' }.take(16)
        prefs.edit().putString("nrPat", clean).apply()
        notes.trail("repeat pattern ${clean.ifEmpty { "all" }}")
        setLive { nrPat = clean; if (clean.isNotEmpty()) nr = true }
    }

    /** Change your own pattern: tap a step to flip it, or make it longer or shorter. It plays as you change it. */
    fun editOwnPattern(p: String) {
        val clean = p.filter { it == 'x' || it == '.' }.take(16)
        if (clean.length < 2) return
        ownPattern = clean
        prefs.edit().putString("nrPatOwn", clean).apply()
        setRepeatPattern(clean)
    }

    /* ---------------- hold: the first N notes keep sounding ---------------- */

    /** Hold on or off: one tap, from the hold bar or any piano. */
    var holdOn by mutableStateOf(prefs.getBoolean("holdOn", false))
        private set
    /** How many notes hold after you lift your finger, 1 to 8, or 0 = Last: only the newest note holds. */
    var holdCount by mutableIntStateOf(prefs.getInt("holdN", 3).coerceIn(0, 8))
        private set
    /** Notes that can hold right now: 0 when Hold is off, 1 in Last mode. */
    val holdSlots: Int get() = if (!holdOn) 0 else if (holdCount == 0) 1 else holdCount
    val holdLast: Boolean get() = holdOn && holdCount == 0
    /** Notes holding right now, as engine ids (piano ids carry their pad and pitch). */
    val latched = mutableStateListOf<Int>()
    private val swallowUp = HashSet<Int>()

    fun changeHoldCount(n: Int) {
        holdCount = n.coerceIn(0, 8)
        prefs.edit().putInt("holdN", holdCount).apply()
        while (latched.size > holdSlots) { engine.unlatch(latched.removeAt(0)) }
    }

    fun switchHold(v: Boolean = !holdOn) {
        if (v && huntLocked(Hunt.Gate.HOLD_REPEAT)) return
        holdOn = v
        prefs.edit().putBoolean("holdOn", v).apply()
        notes.trail("hold ${if (v) "on" else "off"}")
        if (!v) releaseHolds()
    }

    fun releaseHolds() {
        for (id in latched) engine.unlatch(id)
        latched.clear()
    }

    /** Pitches holding on one pad's piano, for drawing. */
    fun heldPitches(pad: Int): Set<Int> = latched.filter { it >= 10000 && (it - 10000) / 200 == pad }.map { (it - 10000) % 200 - 96 }.toSet()

    /** A melodic press with hold rules: a held note pressed again lets go; a free slot holds; otherwise it plays normally. */
    private fun melodicDown(id: Int, pad: Int, ps: IntArray, mel: Boolean = true) {
        if (id in latched) {
            latched.remove(id)
            engine.unlatch(id)
            swallowUp.add(id)
            return
        }
        if (holdLast) {
            // Last: the newest note takes over the hold
            for (o in latched) engine.unlatch(o)
            latched.clear()
            latched.add(id)
            pulse.hit(pad)
            engine.down(id, pad, ps, mel, true, hitVel)
            return
        }
        val latch = latched.size < holdSlots
        if (latch) latched.add(id)
        pulse.hit(pad)
        engine.down(id, pad, ps, mel, latch, hitVel)
    }

    private fun melodicUp(id: Int) {
        if (swallowUp.remove(id)) return
        engine.up(id)
    }

    fun pianoDown(pad: Int, key: Int) {
        if (project.kit[pad].isEmpty()) return
        if (midiMapOn) midiAim(MidiTarget("key", pad, key))
        val p = forced(key)  // MM-P176: Force into key moves an out-of-key key's note into the key (the key keeps its own id)
        val ps = if (chordPlay) voiced(pad, chordFor(p)) else chordFor(p)
        val idx = chordIdx(p)
        lastChord = if (ps.size > 1) Theory.chordLabel(p, idx, chordMode, project.scale, project.root) + " · " + Theory.chordNotes(ps) +
            (if (!chordPlay) " (showing)" else "") else Theory.noteName(p)
        notes.trail("piano ${pad + 1} ${Theory.noteName(p)}")
        melodicDown(pianoId(pad, key), pad, if (chordPlay) ps else intArrayOf(p))
    }

    fun pianoUp(pad: Int, p: Int) = melodicUp(pianoId(pad, p))

    /* ---------------- perform FX ---------------- */

    fun fx(name: String, on: Boolean) = fxPress(name, on)

    fun xy(x: Float, y: Float, on: Boolean) = engine.xy(x, y, on)

    /* ---------------- M(ess)(y) Desk: layouts you arrange freely ---------------- */

    /** One saved desk layout. */
    data class Desk(val name: String, val mods: List<Module>)

    /** Every saved layout; the one showing is deskIdx, and its pieces are in console. */
    val desks = mutableStateListOf<Desk>()
    var deskIdx by mutableIntStateOf(0)
        private set

    /** The pieces on the desk showing now, back to front (declared after project and lib: the presets read them). */
    val console = mutableStateListOf<Module>().also { l ->
        val saved = prefs.getString("desks", null)
        if (saved != null) {
            for (part in saved.split("##")) {
                val name = part.substringBefore("~")
                val mods = part.substringAfter("~", "").split(";").mapNotNull { Module.parse(it) }
                desks.add(Desk(name, layoutStack(mods)))
            }
        }
        if (desks.isEmpty()) {
            // the first desk keeps the console you already built
            val old = prefs.getString("console", null)?.split(";")?.mapNotNull { Module.parse(it) }
            desks.add(Desk("Perform", layoutStack(if (old.isNullOrEmpty()) performPreset() else old)))
            desks.add(Desk("Beats", layoutStack(beatsPreset())))
            desks.add(Desk("Sampling", layoutStack(samplingPreset())))
        }
        deskIdx = prefs.getInt("deskIdx", 0).coerceIn(0, desks.size - 1)
        l.addAll(desks[deskIdx].mods)
    }
    var consoleEdit by mutableStateOf(false)

    /** A first melodic pad for the presets' Padiano and filter. */
    private fun firstTonalPad(): Int {
        val tonal = setOf("bass", "keys", "lead", "pad")
        val i = (0 until Project.NPADS).firstOrNull { project.kit[it].isNotEmpty() && lib.sound(project.kit[it])?.type in tonal }
        return i ?: (0 until 8).lastOrNull { project.kit[it].isNotEmpty() } ?: 0
    }

    /** The Perform layout: pads, Hold, a Padiano with its filter, the effects, the filter pad, repeat, loops. */
    fun performPreset(): List<Module> {
        val t = firstTonalPad()
        return listOf(
            Module("pads"), Module("hold"), Module("piano", t), Module("pfilt", t),
            Module("fx"), Module("xy", size = 0, half = true), Module("repeat", half = true), Module("loops"),
        )
    }

    fun beatsPreset(): List<Module> = listOf(
        Module("loops"), Module("pads"), Module("repeat", half = true), Module("beat", half = true),
        Module("fx1", 0, half = true), Module("fx1", 3, half = true), Module("xy", size = 0),
    )

    fun samplingPreset(): List<Module> {
        val t = firstTonalPad()
        return listOf(Module("pads"), Module("piano", t), Module("xyp", t, half = true), Module("pfilt", t, half = true), Module("hold"))
    }

    /** How tall a piece starts, in desk rows (24 dp each). */
    fun defaultH(m: Module, w: Int): Int = when (m.type) {
        "pads" -> if (w >= 9) 16 else 10
        "row" -> 4
        "piano" -> 12
        "pfilt" -> 4
        "hold" -> if (w >= 9) 4 else 6
        "fx" -> if (w >= 9) 10 else 14
        "fx1" -> listOf(3, 4, 6)[m.size]
        "xy", "xyp" -> listOf(8, 10, 13)[m.size]
        "repeat", "loops", "beat" -> 2
        "scale" -> 4
        "transport" -> 3
        // MM-P190, MM-P192 (DeskPieces.kt)
        "mfx" -> throwsPieceH(m, w)
        "face" -> facePieceH(w)
        else -> 4
    }

    /** Pieces without a place get stacked top to bottom, half-width ones in pairs. */
    private fun layoutStack(mods: List<Module>): List<Module> {
        var y = mods.filter { it.x >= 0 }.maxOfOrNull { it.y + it.h } ?: 0
        val out = ArrayList<Module>()
        var halfAt = -1
        var halfH = 0
        for (m in mods) {
            if (m.x >= 0) { out.add(m); continue }
            val w = if (m.half) 6 else 12
            val h = defaultH(m, w)
            if (m.half && halfAt >= 0) {
                out.add(m.copy(x = 6, y = halfAt, w = w, h = h))
                y = halfAt + maxOf(halfH, h); halfAt = -1
            } else if (m.half) {
                out.add(m.copy(x = 0, y = y, w = w, h = h)); halfAt = y; halfH = h; y += h
            } else {
                if (halfAt >= 0) halfAt = -1
                out.add(m.copy(x = 0, y = y, w = w, h = h)); y += h
            }
        }
        return out
    }

    internal fun saveConsole() {
        if (deskIdx in desks.indices) desks[deskIdx] = desks[deskIdx].copy(mods = console.toList())
        prefs.edit().putString("desks", desks.joinToString("##") { d -> d.name.replace("~", " ").replace("#", " ") + "~" + d.mods.joinToString(";") { it.code() } })
            .putInt("deskIdx", deskIdx).apply()
    }

    fun switchDesk(i: Int) {
        if (i !in desks.indices) return
        saveConsole()
        deskIdx = i
        console.clear(); console.addAll(desks[i].mods)
        saveConsole()
        notes.trail("desk ${desks[i].name}")
    }

    /** From the dock: the next layout, and the Desk page if you are somewhere else (and not locked). */
    fun nextDesk() { switchDesk((deskIdx + 1) % desks.size); if (!locked) tab = Tab.Console }

    /** Keep the desk you have as a new saved desk, so you can change this one and still go back. */
    fun copyDesk() {
        saveConsole()
        val d = desks[deskIdx]
        desks.add(Desk((d.name + " copy").take(24), console.toList()))
        switchDesk(desks.size - 1)
        say("Saved a copy: ${desks[deskIdx].name}. Rename it while arranging.")
    }

    fun renameDesk(name: String) {
        if (deskIdx !in desks.indices) return
        val n = name.replace("~", " ").replace("#", " ").replace(";", " ").trim().take(24)
        if (n.isEmpty()) return
        desks[deskIdx] = desks[deskIdx].copy(name = n)
        saveConsole()
    }

    /** Throw a saved desk away (the last one always stays). */
    fun deleteDesk() {
        if (desks.size <= 1) return
        val gone = desks[deskIdx].name
        desks.removeAt(deskIdx)
        deskIdx = (deskIdx - 1).coerceAtLeast(0)
        console.clear(); console.addAll(desks[deskIdx].mods)
        saveConsole()
        say("Desk $gone is gone.")
    }

    fun newDesk() {
        saveConsole()
        desks.add(Desk("Desk ${desks.size + 1}", layoutStack(performPreset())))
        switchDesk(desks.size - 1)
    }

    fun addModule(type: String) {
        val pad = when (type) {
            "piano", "pfilt", "xyp" -> project.sel.takeIf { project.kit[it].isNotEmpty() } ?: firstTonalPad()
            "row", "fx1" -> 0
            else -> -1
        }
        val m = Module(type, pad)
        val y = console.maxOfOrNull { it.y + it.h } ?: 0
        console.add(m.copy(x = 0, y = y, w = 12, h = defaultH(m, 12)))
        saveConsole()
        notes.trail("desk add $type")
    }

    fun changeModule(i: Int, m: Module) { if (i in console.indices) { console[i] = m; saveConsole() } }

    /** Arrange mode: drop a piece at a grid spot (it comes to the front). */
    fun placeModule(i: Int, x: Int, y: Int) {
        if (i !in console.indices) return
        val m = console.removeAt(i)
        console.add(m.copy(x = x.coerceIn(0, 12 - m.w), y = y.coerceAtLeast(0)))
        saveConsole()
    }

    fun resizeModule(i: Int, w: Int, h: Int) {
        if (i !in console.indices) return
        val m = console[i]
        console[i] = m.copy(w = w.coerceIn(2, 12 - m.x), h = h.coerceIn(2, 40))
        saveConsole()
    }

    fun pinModule(i: Int) { if (i in console.indices) changeModule(i, console[i].copy(pinned = !console[i].pinned)) }

    fun moveModule(i: Int, by: Int) {
        val j = i + by
        if (i !in console.indices || j !in console.indices) return
        val m = console.removeAt(i)
        console.add(j, m)
        saveConsole()
    }

    fun removeModule(i: Int) { if (i in console.indices) { console.removeAt(i); saveConsole() } }

    fun resetConsole() {
        val name = desks.getOrNull(deskIdx)?.name ?: "Perform"
        val mods = when (name) { "Beats" -> beatsPreset(); "Sampling" -> samplingPreset(); else -> performPreset() }
        console.clear(); console.addAll(layoutStack(mods)); saveConsole()
        say("$name is back to how it started.")
    }

    /* ---------------- motion recording ---------------- */

    /** XY values held by a finger while Rec is on, written into the loop on every step. */
    private val recHold = HashMap<Pair<Int, Int>, Float>()
    private var recStep = -1

    /**
     * MM-P9 (Dec 4, Tyler: "it should default to not on but we should be able to tick Automation and have that record"):
     * off, Rec records hits and notes and every move (XY, pad FX, filter, pitch wheel, mouth) plays live only; on, the
     * moves are written into the loop as before. Saved on the phone. MM-P10: a swipe down on Rec flips it too.
     */
    var autoRec by mutableStateOf(prefs.getBoolean("autoRec", false)); private set
    fun pickAutoRec(on: Boolean) {
        if (on && huntLocked(Hunt.Gate.AUTO_MIXER)) return
        if (on && !opens(Feat.AUTOMATION)) return
        autoRec = on
        prefs.edit().putBoolean("autoRec", on).apply()
        notes.trail("automation ${if (on) "on" else "off"}")
        if (!on) recHold.clear()
        say(if (on) "Automation on: Rec writes your moves into the loop." else "Automation off: Rec records hits and notes, moves play live only.")
    }

    private fun recordMoves(pad: Int, vals: Map<Int, Float>, used: Set<Int>, on: Boolean) {
        if (!live.rec || !playing || heardPat < 0 || !autoRec) return
        for (t in used) recHold[pad to t] = vals[t] ?: 0f
        writeMoves()
        if (!on) {
            for (t in used) recHold.remove(pad to t)
            if (taking()) { changed(false); if (!takeOpen) takeBefore = hist.getOrNull(hi); takeOpen = true } else changed(true)
        }
    }

    private fun writeMoves() {
        if (recHold.isEmpty() || heardStep < 0 || heardPat < 0) return
        val P = project.pats[heardPat]
        for ((k, v) in recHold) P.setMotion(k.first, k.second, heardStep, v)
        recStep = heardStep
    }

    fun clearMoves() { edit { pat().motion.clear() }; sayUndo("XY moves cleared from loop ${Project.LETTERS[project.cur]}.") }


    /* ---------------- a live filter on one pad ---------------- */

    /** Where each pad's filter sits (cut 0..1, res 0..1) while it is closed; absent = open. */
    val padFilt = mutableStateMapOf<Int, Pair<Float, Float>>()
    /** Pads whose filter stays put after the finger lifts. */
    val padFiltStay = mutableStateListOf<Int>()

    fun padFilter(pad: Int, cut: Float, res: Float, on: Boolean) {
        if (on) {
            padFilt[pad] = cut to res
            engine.padFilter(pad, cut, res, true)
        } else if (pad !in padFiltStay) {
            padFilt.remove(pad)
            engine.padFilter(pad, 1f, 0f, false)
        }
    }

    /** The FX strip's filter faders: the pad's filter set and kept where it is (Stay), 1 / 0 opens it again. */
    fun keepPadFilter(pad: Int, cut: Float, res: Float) {
        if (pad !in padFiltStay) padFiltStay.add(pad)
        if (cut >= .999f && res <= .001f) { padFilt.remove(pad); engine.padFilter(pad, 1f, 0f, false) }
        else { padFilt[pad] = cut to res; engine.padFilter(pad, cut, res, true) }
    }

    fun switchFiltStay(pad: Int) {
        if (pad in padFiltStay) { padFiltStay.remove(pad); padFilt.remove(pad); engine.padFilter(pad, 1f, 0f, false) }
        else padFiltStay.add(pad)
    }

    fun openPadFilter(pad: Int) { padFiltStay.remove(pad); padFilt.remove(pad); engine.padFilter(pad, 1f, 0f, false) }

    fun switchXyHP(v: Boolean) { xyHP = v; engine.xyHighPass(v) }

    /* ---------------- your Workbench ---------------- */

    /** Empty pads, the current bank first. */
    fun freePads(): List<Int> {
        val order = (0 until Project.BANK).map { bank * Project.BANK + it } + (0 until Project.NPADS).filter { it / Project.BANK != bank }
        return order.filter { project.kit[it].isEmpty() }
    }

    private fun placeNew(key: String, msg: String) {
        val pad = freePads().firstOrNull() ?: project.sel
        putOnPad(pad, key)
        say(msg + " It is on pad ${pad + 1} and in Your Workbench.")
    }

    fun importSounds(uris: List<String>) {
        if (uris.isEmpty()) return
        busy = "Bringing it in…"
        notes.trail("import ${uris.size} sound(s)")
        worker.execute {
            var ok = 0
            val keys = ArrayList<String>()
            var err = ""
            for (u in uris.take(16)) {
                try {
                    val s = bench.decode(u)
                    val name = queryName(u).substringBeforeLast('.').ifEmpty { "Import ${bench.count("imp") + 1}" }
                    keys.add(bench.addSample("imp", name, s).also { types.guessNow(it, s) }); ok++
                } catch (e: Exception) { err = e.message ?: "unknown" }
            }
            main.post {
                busy = null
                for ((i, k) in keys.withIndex()) {
                    val pad = freePads().firstOrNull() ?: project.sel
                    edit { this.assign(pad, k) }
                    if (autoPitch) autoRepitch(k)
                    if (i == 0) bank = pad / Project.BANK
                }
                say(when {
                    ok == 0 -> "That would not open as sound ($err)."
                    ok == 1 -> "Imported. It is on a pad and in Your Workbench."
                    else -> "$ok sounds imported onto pads."
                })
            }
        }
    }

    private fun queryName(u: String): String = try { device.displayName(u) } catch (_: Exception) { "" }

    /** Lock also pins the screen through Android (it asks each time). */
    var lockPin by mutableStateOf(prefs.getBoolean("lockPin", true))
        private set

    fun lock() {
        overlay = null
        padMenu = -1
        consoleEdit = false
        locked = true
        notes.trail("lock")
        say("Locked. Playing still works. Hold the lock for a second to unlock.")
    }

    /** Nov 29 (Tyler's review): hold the open lock to jump to the pads first, then lock there. */
    fun lockToPads() {
        if (mixerOn) mixerOn = false
        tab = Tab.Pads
        lock()
        say("Locked on the pads. Hold the lock for a second to unlock.")
    }

    fun unlock() { locked = false; notes.trail("unlock") }
    fun switchLockPin(v: Boolean) { lockPin = v; prefs.edit().putBoolean("lockPin", v).apply() }

    /* ---------------- the side dock ---------------- */

    /** What sits on the dock, top to bottom. */
    val dockItems = mutableStateListOf<String>().also { l ->
        l.addAll((prefs.getString("dock", null) ?: "lock,hold,pitch,filter,repeat").split(",").filter { x -> DOCK_TYPES.any { it.first == x } })
        // build 85: the pitch wheel joins the dock once, left of the filter (Tyler, note #16); after that it is yours to remove
        if (!prefs.getBoolean("dockPitch", false)) {
            if ("pitch" !in l) l.add(maxOf(0, l.indexOf("filter")).coerceAtMost(l.size), "pitch")
            prefs.edit().putBoolean("dockPitch", true).putString("dock", l.joinToString(",")).apply()
        }
        // build 107: the throws (the old FX button) join the perform row once; after that they are yours to remove
        if (!prefs.getBoolean("dockThrows", false)) {
            if ("throws" !in l) l.add("throws")
            prefs.edit().putBoolean("dockThrows", true).putString("dock", l.joinToString(",")).apply()
        }
    }
    var dockOpen by mutableStateOf(prefs.getBoolean("dockOpen2", false))
        private set
    /** The dock's filter acts on the whole mix (-1) or on one pad. */
    var dockTarget by mutableIntStateOf(-1)
    var dockStay by mutableStateOf(false)
    var dockCut by mutableFloatStateOf(1f)
    var dockRes by mutableFloatStateOf(0f)

    fun switchDockOpen(v: Boolean) { dockOpen = v; prefs.edit().putBoolean("dockOpen2", v).apply() }

    /**
     * Build 107: where things live. "new" = Edit on the bottom bar, Repeat beside Hold, and the side dock's controls in
     * a perform row that swipes up from the bottom bar; "side" = the same with that row on the left edge as before;
     * "classic" = everything as it was in build 104 (Menu, FX, the side dock), so the change can be tried and undone.
     */
    var layout by mutableStateOf(prefs.getString("layout", "new")!!.let { if (it in listOf("new", "side", "classic")) it else "new" })
        private set
    fun pickLayout(v: String) { layout = v; prefs.edit().putString("layout", v).apply(); notes.trail("layout $v") }
    /** The perform row is up (new layout). */
    var performOpen by mutableStateOf(prefs.getBoolean("performOpen", false))
        private set
    fun switchPerform(v: Boolean) { if (v && !opens(Feat.PERFORM)) return; performOpen = v; prefs.edit().putBoolean("performOpen", v).apply() }
    fun switchRepeat() { if (!live.nr && huntLocked(Hunt.Gate.HOLD_REPEAT)) return; setLive { nr = !nr }; notes.trail("repeat ${if (live.nr) "on" else "off"}") }
    fun toggleDockItem(t: String) {
        if (!dockItems.remove(t)) dockItems.add(t)
        prefs.edit().putString("dock", dockItems.joinToString(",")).apply()
    }

    /** The dock's filter sliders moved (on) or were let go (off: springs open unless Stay). */
    fun dockFilter(on: Boolean) {
        if (!on && !dockStay) { dockCut = 1f; dockRes = 0f }
        val live = on || dockStay
        if (dockTarget < 0) engine.xy(dockCut, 1f - dockRes, live && (dockCut < .995f || dockRes > .005f))
        else if (live) padFilter(dockTarget, dockCut, dockRes, true) else openPadFilter(dockTarget)
    }

    fun cycleDockTarget() {
        val t = dockTarget
        if (t >= 0) { if (t !in padFiltStay) openPadFilter(t) } else engine.xy(1f, 1f, false)
        dockTarget = if (t < 0 && project.kit[project.sel].isNotEmpty()) project.sel else -1
        dockCut = 1f; dockRes = 0f
    }

    /* ---------------- perform effects you can edit ---------------- */

    /** How one perform effect behaves: amount 0..1, held / stays / slider, where it acts, and the gate's length in steps. */
    data class FxSet(val amount: Float = 1f, val behave: String = "held", val target: Int = -1, val steps: Int = 1)

    val fxSets = mutableStateMapOf<String, FxSet>().also { m ->
        for (part in (prefs.getString("fxsets", "") ?: "").split(";")) {
            val f = part.split(":")
            if (f.size == 5) try { m[f[0]] = FxSet(f[1].toFloat(), f[2], f[3].toInt(), f[4].toInt()) } catch (_: Exception) {}
        }
    }
    /** Effects switched on and staying on (behave = stays or slider), and the one being edited. */
    val fxOn = mutableStateListOf<String>()
    var fxEditing by mutableStateOf<String?>(null)
    /** Dec 16 (MM-P89): with the throws' Edit key on, touching a throw opens its settings instead of playing it. */
    var throwEdit by mutableStateOf(false)
    /** Live amount while a finger slides along an effect. */
    val fxLive = mutableStateMapOf<String, Float>()

    fun fxSet(name: String): FxSet = fxSets[name] ?: FxSet()

    /** MM-P99 (Dec 16): one of an effect's own controls (FxParams), kept in the mess. commit = the finger let go. */
    fun fxKnob(k: Int): Float = project.fxp.getOrElse(k) { 0f }
    fun setFxKnob(k: Int, v: Float, commit: Boolean) = edit(commit) { fxp = fxp.copyOf().also { it[k] = v.coerceIn(0f, 1f) } }

    fun changeFx(name: String, s: FxSet) {
        val was = fxSet(name)
        // Dec 16 (critical review CR-7): a change of target, or of how it plays (unpinning), lets a throw that is on go
        if (name in fxOn && (was.target != s.target || was.behave != s.behave)) { sendFx(name, was, false, 0f); fxOn.remove(name); fxLive.remove(name) }
        fxSets[name] = s
        prefs.edit().putString("fxsets", fxSets.entries.joinToString(";") { (k, v) -> "$k:${v.amount}:${v.behave}:${v.target}:${v.steps}" }).apply()
    }

    /**
     * Nov 24 (Tyler's video): where a finger sits on the Stutter vial picks its rate, and it holds that rate, locked to
     * the grid. Four quarters of the vial, bottom up (Tyler, Nov 24 evening): quarter, eighth, 16th and 32nd notes.
     * A plain held Stutter button keeps eighth notes.
     */
    fun stutterSteps(pos: Float?): Float = when {
        pos == null -> com.tideclock.messmachine.engine.FxParams.stutSteps(project.fxp[com.tideclock.messmachine.engine.FxParams.STUT_LEN])
        pos < .25f -> 4f
        pos < .5f -> 2f
        pos < .75f -> 1f
        else -> .5f
    }
    fun stutterName(pos: Float?): String = when (stutterSteps(pos)) { 4f -> "1/4"; 2f -> "1/8"; 1f -> "1/16"; else -> "1/32" }

    private fun sendFx(name: String, s: FxSet, on: Boolean, amt: Float) {
        if (name == "stutter" && on) engine.stutterLength(stutterSteps(fxLive[name]))
        if (s.target < 0 || name in MIX_ONLY) {
            engine.fxAmount(name, amt)
            engine.fx(name, on)
        } else engine.fxTo(name, s.target, if (on) amt.coerceAtLeast(.01f) else 0f)
    }

    /** A finger on an effect: on = down/up, amount = where the finger is (null = the set amount). */
    fun fxPress(name: String, on: Boolean, amount: Float? = null) {
        val s = fxSet(name)
        // fix list F9 (Dec 23): Tape stop works stopped too (it slows whatever is still ringing); Stutter needs the step clock
        if (on && name == "stutter" && !playing && s.target < 0) { say("Stutter works while the loop plays."); return }
        val amt = amount ?: s.amount
        when (s.behave) {
            "stays" -> if (on) {
                if (name in fxOn) { fxOn.remove(name); sendFx(name, s, false, 0f) }
                else { fxOn.add(name); sendFx(name, s, true, amt); notes.trail("fx $name on") }
            }
            "slider" -> {
                if (amount != null) {
                    fxLive[name] = amount
                    if (amount > .02f) { if (name !in fxOn) fxOn.add(name); sendFx(name, s, true, amount) }
                    else { fxOn.remove(name); sendFx(name, s, false, 0f) }
                }
            }
            else -> {
                if (on) notes.trail("fx $name")
                sendFx(name, s, on, amt)
                if (!on) fxLive.remove(name)
            }
        }
    }

    /** The finger slid along a held effect: change how much it does, live. */
    fun fxSlide(name: String, amount: Float) {
        val s = fxSet(name)
        fxLive[name] = amount
        if (s.behave == "slider") { fxPress(name, true, amount); return }
        sendFx(name, s, true, amount)
    }

    fun fxTargetName(t: Int): String = when { t < 0 -> "Mix"; t >= 65 -> "Bus ${t - 64}"; else -> "Pad ${t + 1}" }

    /* ---------------- routing ---------------- */

    fun routeOf(pad: Int): Int = project.opt(pad).route
    fun cycleRoute(pad: Int) { padMenu = -1; setPadOpt(pad) { route = (route + 1) % 5 }; say("Pad ${pad + 1} goes to " + (if (routeOf(pad) == 0) "the mix." else "bus ${routeOf(pad)}.")) }

    /* ---------------- XY: a pad's own control surface ---------------- */

    fun xyOf(pad: Int): XySetup = XySetup.parse(project.opt(pad).xy) ?: XySetup.PRESETS[0]
    fun setXy(pad: Int, x: XySetup) = setPadOpt(pad) { xy = x.code() }

    /** Your own saved setups. */
    val myXy = mutableStateListOf<XySetup>().also { l -> (prefs.getString("myxy", "") ?: "").split(";;").mapNotNull { XySetup.parse(it) }.forEach { l.add(it) } }
    fun saveMyXy(x: XySetup) {
        val named = x.copy(name = "Mine ${myXy.size + 1}")
        myXy.add(named)
        prefs.edit().putString("myxy", myXy.joinToString(";;") { it.code() }).apply()
        say("Saved as ${named.name}.")
    }
    fun allXy(): List<XySetup> = XySetup.PRESETS + myXy

    /** Next setup in the list, for the dock's XY button. */
    fun cycleXy(pad: Int) {
        val all = allXy()
        val i = all.indexOfFirst { it.name == xyOf(pad).name }
        setXy(pad, all[(i + 1) % all.size])
    }

    private val xyUsed = HashMap<Int, Set<Int>>()

    /**
     * A finger on a pad's XY: fx, fy are two-way 0..1 from the bottom left, or four-way -1..1 from the
     * middle. on = false: the finger lifted (spring back unless the setup stays). note >= 0 moves one
     * Padiano note's pitch and level instead of the whole pad's.
     */
    fun xyMove(pad: Int, fx: Float, fy: Float, on: Boolean, note: Int = Int.MIN_VALUE, setup: XySetup? = null) {
        val x = setup ?: xyOf(pad)
        val vals = if (on || !x.spring) x.values(fx, fy) else emptyMap()
        val used = x.targets() + (xyUsed[pad] ?: emptySet())
        for (t in used) {
            // build 106: a sphere on spring lets go, so the control goes back to its lane or where it rests
            if (vals[t] == null && note == Int.MIN_VALUE && t != Engine.T_FILTER && t != Engine.T_RES) { engine.release(pad, t); continue }
            var v = vals[t] ?: 0f
            when (t) {
                Engine.T_FILTER, Engine.T_RES -> {}
                Engine.T_PITCH -> {
                    if (x.steps && v != 0f) v = snapToScale(v)
                    if (note != Int.MIN_VALUE) engine.noteMod(pianoId(pad, note), v, 1f + (vals[Engine.T_VOL] ?: 0f))
                    else engine.mod(pad, t, v)
                }
                Engine.T_VOL -> if (note == Int.MIN_VALUE) engine.mod(pad, t, v)
                else -> engine.mod(pad, t, v)
            }
        }
        val cut = vals[Engine.T_FILTER] ?: 0f
        val res = vals[Engine.T_RES] ?: 0f
        if (cut > 0f || res > 0f) { padFilt[pad] = (1f - cut).coerceIn(0f, 1f) to res.coerceIn(0f, 1f); engine.padFilter(pad, (1f - cut).coerceIn(0f, 1f), res.coerceIn(0f, 1f), true) }
        else if (Engine.T_FILTER in used || Engine.T_RES in used) { if (pad !in padFiltStay) { padFilt.remove(pad); engine.padFilter(pad, 1f, 0f, false) } }
        recordMoves(pad, vals, used, on)
        xyUsed[pad] = if (on || !x.spring) x.targets() else emptySet()
        xyLive[pad] = if (on) fx to fy else if (x.spring) null else fx to fy
    }

    /** Where each pad's XY finger is, for drawing. */
    val xyLive = mutableStateMapOf<Int, Pair<Float, Float>?>()

    /** Round a bend to the nearest step of the scale (counted from the root). */
    private fun snapToScale(semis: Float): Float {
        if (project.scale == "Chromatic") return jround(semis).toFloat()
        var best = 0; var bd = 99f
        for (c in -36..36) if (Theory.inScale(c + project.root, project.scale, project.root)) { val d = kotlin.math.abs(c - semis); if (d < bd) { bd = d; best = c } }
        return best.toFloat()
    }

    /** A circle drawn on a pad or a Padiano key: the sphere it opened, in screen pixels. */
    data class Sphere(val pad: Int, val note: Int, val cx: Float, val cy: Float, val r: Float)
    var sphere by mutableStateOf<Sphere?>(null)

    /* ---------------- per-pad settings: glide, routing, XY ---------------- */

    /* ---------------- the FannyPack (build 85) ---------------- */

    /** The strips packed on a pad's sound, in order. Only what you add is in it (Tyler, Nov 17). */
    fun packOf(pad: Int): List<String> = project.opt(pad).pack.split(",").filter { it in PACK_STRIPS.map { s -> s.first } }

    /** Strips hidden inside an open pack (tap a name on the zipper). Not saved: a pack opens with everything showing. */
    val packHidden = mutableStateMapOf<Int, Set<String>>()

    /** Add a strip to the pack, or take it out. */
    fun togglePackStrip(pad: Int, strip: String) {
        val now = packOf(pad)
        val next = if (strip in now) now - strip else PACK_STRIPS.map { it.first }.filter { it in now || it == strip }
        setPadOpt(pad) { pack = next.joinToString(",") }
        packHidden[pad] = (packHidden[pad] ?: emptySet()) - strip
        notes.trail("pack ${pad + 1} ${next.joinToString("+")}")
        if (next.isNotEmpty() && pad !in keyboards) toggleKeyboard(pad)
    }

    fun togglePackHidden(pad: Int, strip: String) {
        val h = packHidden[pad] ?: emptySet()
        packHidden[pad] = if (strip in h) h - strip else h + strip
    }

    /** Zip or unzip a pad's pack (one per row, like the Padiano). An empty pack starts with Keys in it. */
    fun togglePack(pad: Int) {
        if (project.kit.getOrNull(pad).isNullOrEmpty()) { say("Put a sound on pad ${pad + 1} first."); return }
        toggleKeyboard(pad)
    }

    /* ---------------- the FX strip: live sends on one pad, they stay where you leave them ---------------- */

    /**
     * Where each FX strip fader sits, "pad:target" to 0..1; recorded as moves while Rec plays.
     * Build 105: saved in the mess (the pad's options), so what you hear is what reloads and what a bounce renders.
     */
    val fxSend = mutableStateMapOf<String, Float>()

    fun fxSendTo(pad: Int, t: Int, v: Float, on: Boolean) {
        if (midiMapOn && on) midiAim(MidiTarget("fx", pad, t))
        val x = v.coerceIn(0f, 1f)
        fxSend["$pad:$t"] = x
        // moving a bypassed vial brings that one effect back in; the rest stay out
        if (!fxIn(pad, t)) {
            if (pad in padBypass) { padBypass.remove(pad); for (o in FX_ALL_T) if (o != t) fxOut["$pad:$o"] = true }
            fxOut.remove("$pad:$t")
        }
        engine.home(pad, t, x)
        recordMoves(pad, mapOf(t to x), setOf(t), on)
        keepFxSoon()
    }

    /*
     * Bypass (Nov 21 video): Off used to zero every fader. Now each vial's lamp takes its effect out and puts it back
     * where it was, and Bypass takes them all out at once and brings back exactly what was in. Not saved: a reload
     * comes back with everything in.
     */
    val fxOut = mutableStateMapOf<String, Boolean>()
    val padBypass = mutableStateListOf<Int>()
    fun fxIn(pad: Int, t: Int): Boolean = pad !in padBypass && fxOut["$pad:$t"] != true
    private fun fxApply(pad: Int, t: Int) { engine.home(pad, t, if (fxIn(pad, t)) fxSend["$pad:$t"] ?: 0f else 0f) }
    fun toggleFxIn(pad: Int, t: Int) {
        if (pad in padBypass) { padBypass.remove(pad); for (o in FX_ALL_T) fxOut["$pad:$o"] = o != t || fxOut["$pad:$o"] == true; fxOut.remove("$pad:$t") }
        else if (fxOut["$pad:$t"] == true) fxOut.remove("$pad:$t") else fxOut["$pad:$t"] = true
        for (o in FX_ALL_T) fxApply(pad, o)
        notes.trail("fx ${if (fxIn(pad, t)) "in" else "out"} $pad:$t")
    }
    fun toggleBypass(pad: Int) {
        if (pad in padBypass) padBypass.remove(pad) else padBypass.add(pad)
        for (o in FX_ALL_T) fxApply(pad, o)
        notes.trail("fx bypass ${pad + 1} ${pad in padBypass}")
    }

    /** Every FX strip fader on a pad back to zero. */
    fun fxSendsOff(pad: Int) {
        for (t in FX_STRIP.map { it.first } + listOf(Engine.T_FILTER, Engine.T_RES)) if ((fxSend["$pad:$t"] ?: 0f) > 0f) { fxSend.remove("$pad:$t"); engine.home(pad, t, 0f) }
        keepFxSoon()
    }

    /** A fader move lands in the mess once the hand settles: one undo step per gesture, not one per frame. */
    private val keepFxRun: () -> Unit = { keepFx() }
    fun keepFxSoon() { main.cancel(keepFxRun); main.postDelayed(keepFxRun, 450) }

    private fun keepFx() {
        val want = HashMap<Int, Map<Int, Double>>()
        for ((k, v) in fxSend) {
            val pad = k.substringBefore(":").toIntOrNull() ?: continue
            val t = k.substringAfter(":").toIntOrNull() ?: continue
            if (v > 0f) want[pad] = (want[pad] ?: emptyMap()) + (t to v.toDouble())
        }
        val pads = (0 until Project.SLOTS).filter { p -> (want[p] ?: emptyMap()) != project.opt(p).fxMap().toMap() }
        if (pads.isEmpty()) return
        edit {
            for (p in pads) { val o = opt(p).copy(); o.fxSet(want[p] ?: emptyMap()); setOpt(p, o) }
        }
    }

    /** After a mess loads, or Undo: the faders and the sound go back to where that mess keeps them. */
    private fun restFx() {
        val old = fxSend.keys.toList()
        fxSend.clear()
        for (p in 0 until Project.SLOTS) for ((t, v) in project.opt(p).fxMap()) { fxSend["$p:$t"] = v.toFloat(); engine.home(p, t, v.toFloat()) }
        for (k in old) if (k !in fxSend) {
            val p = k.substringBefore(":").toIntOrNull() ?: continue
            val t = k.substringAfter(":").toIntOrNull() ?: continue
            engine.home(p, t, 0f)
        }
    }

    /* ---------------- Steps row tools (build 85) ---------------- */

    /** The copied row (Copy, then Paste on another sound). */
    var rowClip by mutableStateOf<Pair<BooleanArray, List<Project.Note>>?>(null)
        private set

    fun rowTool(pad: Int, what: String) {
        val k = project.kit.getOrNull(pad).orEmpty()
        if (k.isEmpty()) return
        val P = project.pat()
        notes.trail("row ${pad + 1} $what")
        when (what) {
            "every2" -> edit { P.rowEvery(k, 2) }
            "every4" -> edit { P.rowEvery(k, 4) }
            "every8" -> edit { P.rowEvery(k, 8) }
            "rep4" -> edit { P.rowRepeat(k, 4) }
            "rep8" -> edit { P.rowRepeat(k, 8) }
            "repbar" -> edit { P.rowRepeat(k, 16) }
            "left" -> edit { P.rowNudge(k, -1) }
            "right" -> edit { P.rowNudge(k, 1) }
            "clear" -> { edit { P.rowClear(k) }; sayUndo("Row cleared.") }
            "copy" -> { rowClip = BooleanArray(P.len) { P.step(k, it) } to P.notes(k).map { it.copy() }; say("Row copied. Tap Paste on another sound's row.") }
            "paste" -> rowClip?.let { (st, ns) ->
                edit {
                    P.rowClear(k)
                    for (j in 0 until P.len) if (st.getOrElse(j % maxOf(1, st.size)) { false }) P.setStep(k, j, true)
                    for (n in ns) if (n.s < P.len) P.notes(k).add(n.copy())
                }
            }
            else -> if (what.startsWith("spread")) what.removePrefix("spread").toIntOrNull()?.let { h -> edit { P.rowSpread(k, h) } }
        }
    }

    /* ---------------- the pitch wheel on the dock (build 85) ---------------- */

    /** The wheel's range in semitones: 2, 7 or 12. */
    var wheelRange by mutableIntStateOf(prefs.getInt("wheelRange", 2))
        private set
    /** The wheel bends every pad (true) or the picked one. */
    var wheelAll by mutableStateOf(prefs.getBoolean("wheelAll", false))
        private set
    /** Where the wheel sits, -1..1 (0 = no bend). */
    var wheelAt by mutableFloatStateOf(0f)
        private set

    fun cycleWheelRange() { wheelRange = when (wheelRange) { 2 -> 7; 7 -> 12; else -> 2 }; prefs.edit().putInt("wheelRange", wheelRange).apply() }
    /** Which faders the FX strip shows, for every pad. */
    var fxShown by mutableStateOf(prefs.getStringSet("fxShown", null)?.toSet() ?: (FX_FADERS.toSet() - setOf("Tape", "Phase", "Freeze")))
        private set

    fun toggleFxShown(name: String) {
        val n = if (name in fxShown) fxShown - name else fxShown + name
        if (n.isEmpty()) return
        fxShown = n
        prefs.edit().putStringSet("fxShown", n).apply()
    }

    fun switchWheelAll() { wheelAll = !wheelAll; prefs.edit().putBoolean("wheelAll", wheelAll).apply() }

    /** Bend with the wheel: v -1..1 while the finger is on it; on lift it springs back to 0. Recorded like XY pitch. */
    /** Stay (Nov 18): the wheel stays where you let go, settled on the nearest note in the key. Spring goes back to 0. */
    var wheelStay by mutableStateOf(prefs.getBoolean("wheelStay", false))
        private set
    fun switchWheelStay() { wheelStay = !wheelStay; prefs.edit().putBoolean("wheelStay", wheelStay).apply(); if (!wheelStay && wheelAt != 0f) pitchWheel(0f, false) }

    /** The nearest bend, in whole semitones within the range, that lands on a note of the mess's key. */
    fun wheelSnap(v: Float): Float {
        val r = wheelRange
        val semis = v * r
        val inKey = (-r..r).filter { project.scale == "Chromatic" || Theory.inScale(project.root + it, project.scale, project.root) }
        val n = inKey.minByOrNull { kotlin.math.abs(it - semis) } ?: 0
        return n.toFloat() / r
    }

    /** [snap]: a finger on the wheel (MM-P157: with the mess's pitch Snap on it lands on key notes while held). */
    fun pitchWheel(v: Float, on: Boolean, snap: Boolean = false) {
        if (midiMapOn && on) midiAim(MidiTarget("wheel", 0))
        wheelAt = snapper.wheel(v.coerceIn(-1f, 1f), on, snap)  // MM-P175: Snap, Glide or free (SnapState.kt)
        val semis = wheelAt * wheelRange
        val pads = if (wheelAll) (0 until Project.NPADS).filter { project.kit[it].isNotEmpty() } else listOf(project.sel)
        for (pad in pads) {
            if (!on && !wheelStay) engine.release(pad, Engine.T_PITCH) else engine.mod(pad, Engine.T_PITCH, semis)
            recordMoves(pad, mapOf(Engine.T_PITCH to semis), setOf(Engine.T_PITCH), on)
        }
    }

    fun setPadOpt(pad: Int, commit: Boolean = true, f: com.tideclock.messmachine.engine.PadOpts.() -> Unit) {
        val o = project.opt(pad).copy()
        o.f()
        edit(commit) { setOpt(pad, o) }
    }

    /** Settings for playing: empty pads record, hold-to-record, the beat glow, in key only. */
    // Nov 24 (Tyler: "we just do tap, then tap to stop"): the hold-to-record choice is gone from Settings; tap start, tap stop always
    var recordHold by mutableStateOf(false)
        private set
    /** Nov 24 (Tyler's video): trim the quiet off both ends of every new mic take. On unless switched off. */
    var autoTrim by mutableStateOf(prefs.getBoolean("autoTrim", true))
    fun switchAutoTrim(v: Boolean) { autoTrim = v; prefs.edit().putBoolean("autoTrim", v).apply() }
    /**
     * MM-P105 Unplay (Tyler's go, Dec 15): after a mic take, what the app itself played while it recorded is taken out
     * (core Unplay, from the engine's copy of its own output). On unless switched off.
     */
    var unplay by mutableStateOf(prefs.getBoolean("unplay", true))
        private set
    fun switchUnplay(v: Boolean) { unplay = v; prefs.edit().putBoolean("unplay", v).apply(); notes.trail("unplay ${if (v) "on" else "off"}") }
    /** MM-P105: the phone's own echo cancelling while recording (voice-call mic). Works on some phones; off by default. */
    var ignoreSpeaker by mutableStateOf(prefs.getBoolean("ignoreSpeaker", false))
        private set
    fun switchIgnoreSpeaker(v: Boolean) { ignoreSpeaker = v; prefs.edit().putBoolean("ignoreSpeaker", v).apply(); bench.echoCancel = v; notes.trail("ignore speaker ${if (v) "on" else "off"}") }
    /** Start keeping a copy of what the app plays, for Unplay; every mic take calls it just before the mic opens. */
    // MM-P158: kept on every take (Unplay on or off), so Clean can be switched on later from the take's Sample sheet
    private fun tapForTake() { bench.echoCancel = ignoreSpeaker; if (!engine.relayed) engine.tapStart(31) }
    private var holdRecPad = -1
    /** The beat glow behind the whole screen: 0 off, 1 soft, 2 full. */
    var pulseLevel by mutableIntStateOf(prefs.getInt("pulse", 1))
        private set
    /** Pianos show only the scale's notes. */
    var inKeyOnly by mutableStateOf(prefs.getBoolean("inKey", false))
        private set

    fun switchRecordHold(v: Boolean) { recordHold = v; prefs.edit().putBoolean("recHold", v).apply() }
    fun setPulse(v: Int) { pulseLevel = v.coerceIn(0, 2); prefs.edit().putInt("pulse", pulseLevel).apply() }
    fun switchInKey(v: Boolean) { inKeyOnly = v; prefs.edit().putBoolean("inKey", v).apply(); notes.trail("in key only ${if (v) "on" else "off"}") }

    /** The pad a mic take lands on, or -1 for the first empty pad. */
    var micPad by mutableIntStateOf(-1)
        private set
    /** A pad asked to record but the mic needs permission first; the screen asks, then calls recordToPad. */
    var askMicFor by mutableIntStateOf(-1)

    /** From the pad menu: record now if the mic is allowed, or ask first (the screen asks, then records). */
    fun askRecord(pad: Int) {
        padMenu = -1
        if (micOn) { stopAnyTake(); return }
        val ok = device.hasMicPermission()
        if (ok) recordToPad(pad) else askMicFor = pad
    }

    /** Record from the mic straight onto one pad (it replaces what was there; undo brings it back). */
    fun recordToPad(pad: Int) {
        padMenu = -1
        if (micOn) { stopAnyTake(); return }
        micPad = pad
        startMic()
        // Fix list D2: each timer belongs to this take only (kids takes never count in, so startMicNow has run and
        // takeGen is this take's); an old timer must not stop a newer take on the same pad
        val gen = takeGen
        // MM-P69: the voice pad's take is a few seconds at most, held or not (the mic may have just been allowed)
        if (kidsMode && pad == Kids.VOICE_PAD) main.postDelayed({ if (gen == takeGen && kidsVoiceRecording) bench.stopMic() }, Kids.VOICE_MS)
        // MM-P125: a ghost listens for its limit at most (Dec 22: 1 s until level 6, then 5 s); the drum maker its own way
        if (kidsMode && Kids.isGhost(pad)) main.postDelayed({ if (gen == takeGen && micOn && micPad == pad) bench.stopMic() }, kidsPlus.ghostListenMs())
        if (kidsMode && pad == Kids.DRUM_MAKER) main.postDelayed({ if (gen == takeGen && micOn && micPad == pad) bench.stopMic() }, kidsPlus.drums.maxMs())
    }

    /** Fix list D2: counts mic takes, so a take's timers can tell it from a later one. */
    var takeGen = 0
        private set

    /* ---------------- MM-P100: the Pedal Station ---------------- */

    /** Pedals stomped on, in board order, and every pedal's knobs (0..1). Kept on the phone, like a real pedalboard. */
    val pedalOn = mutableStateListOf<String>().also { l ->
        for (id in (prefs.getString("pedalsOn", "") ?: "").split(",")) if (com.tideclock.messmachine.engine.Pedals.pedal(id) != null) l.add(id)
    }
    val pedalKnobs = mutableStateMapOf<String, FloatArray>().also { m ->
        for (part in (prefs.getString("pedalKnobs", "") ?: "").split(";")) {
            val id = part.substringBefore(":"); val pd = com.tideclock.messmachine.engine.Pedals.pedal(id) ?: continue
            val vs = part.substringAfter(":").split(",").mapNotNull { it.toFloatOrNull() }
            m[id] = FloatArray(pd.defs.size) { vs.getOrNull(it)?.coerceIn(0f, 1f) ?: pd.defs[it] }
        }
    }
    /** The pedal whose knobs are open (a hold on it), or null. */
    var pedalOpen by mutableStateOf<String?>(null)
    /** What the tuner hears, in Hz (0 when quiet). */
    var tunerHz by mutableFloatStateOf(0f)
        private set
    private var tunerMic = false
    private var tunerAsked = false

    fun pedalKnob(id: String, i: Int): Float = pedalKnobs[id]?.getOrNull(i) ?: com.tideclock.messmachine.engine.Pedals.pedal(id)?.defs?.getOrNull(i) ?: 0f

    fun stomp(id: String) {
        if (id == "tuner") tunerAsked = false
        if (id in pedalOn) pedalOn.remove(id) else {
            // keep board order, so the chain always runs Squash, Drive, Fuzz, Wah, Delay
            val order = com.tideclock.messmachine.engine.Pedals.ALL.map { it.id }
            pedalOn.add(id); pedalOn.sortBy { order.indexOf(it) }
        }
        prefs.edit().putString("pedalsOn", pedalOn.joinToString(",")).apply()
        notes.trail("pedal $id ${if (id in pedalOn) "on" else "off"}")
    }

    fun setPedalKnob(id: String, i: Int, v: Float) {
        val pd = com.tideclock.messmachine.engine.Pedals.pedal(id) ?: return
        val a = (pedalKnobs[id] ?: pd.defs.copyOf()).copyOf()
        if (i !in a.indices) return
        a[i] = v.coerceIn(0f, 1f)
        pedalKnobs[id] = a
        prefs.edit().putString("pedalKnobs", pedalKnobs.entries.joinToString(";") { (k, x) -> "$k:" + x.joinToString(",") }).apply()
    }

    /**
     * MM-P113: Rec in the Pedal Station records a take that stays in the station (LiveRoom), not straight onto a pad.
     * MM-P119: with live play on, LiveRoom takes it from the live mic you are hearing instead.
     */
    fun pedalRec() = liveRoom.rec("pedals")

    /** Every frame: the tuner listens while the Pedal Station shows and the Tuner is stomped on; the Live tab's ticks. */
    private fun pedalTick() {
        val shows = tab == Tab.Live && liveRoom.view == "pedals" && overlay == null && "tuner" in pedalOn
        // Dec 19 review: live play has the mic, so the tuner reads the live stream instead of waiting for it
        val viaLive = shows && vocal.liveOn
        val want = shows && !viaLive && !micOn && !mouthOn && !vocal.micInUse && !beat.counting
        if (want && !tunerMic) startTuner()
        else if (!want && tunerMic) stopTuner()
        if (tunerMic) { val h = mouthMic.tracker.hz; if (kotlin.math.abs(h - tunerHz) > .05f) tunerHz = h }
        liveRoom.liveTuner(viaLive)
        if (viaLive) { val h = liveRoom.liveHz; if (kotlin.math.abs(h - tunerHz) > .05f) tunerHz = h }
        // otherwise, when something else holds the mic, the tuner says who instead of sitting there blank
        val who = if (!shows || viaLive || tunerMic) null else micHolder() ?: if (beat.counting) "the count-in" else null
        val w = if (who == null) "" else "Tuner waits: $who has the mic."
        if (w != liveRoom.tunerWaits) liveRoom.tunerWaits = w
        liveRoom.tick()
    }

    /** The Live room stops the tuner before it records. */
    fun stopTunerNow() = stopTuner()

    /**
     * MM-P113 and MM-P140: a mic take for the Live room (its station takes and the pool). [trim]: trim the quiet ends
     * (off for the pool, whose timing counts). The take comes back through takeArrived to LiveRoom.arrived.
     */
    fun roomMic(trim: Boolean) {
        // MM-P141 with MM-P140: one count-in system, Count-in's bars. A station take counts in through Beat like any mic
        // take; the pool counts in with the loop itself (playCounting, the engine's count), so Beat never clicks over it.
        // A second Rec while a station take counts in stops the count.
        if (beat.counting) {
            beat.cancel()
            if (liveRoom.want != "pool") { liveRoom.cancelWant(); say("Count-in stopped."); return }
        }
        beat.lastTakeCounted = false
        if (liveRoom.want != "pool" && !kidsMode && beat.countIn(-1) { roomMicNow(false) }) return
        roomMicNow(trim)
    }

    private fun roomMicNow(trim: Boolean) {
        // one mic at a time: Mouth control, the tuner, Sing, Beatbox and live play let go of it
        if (mouthOn) switchMouth(false)
        stopTuner()
        vocal.yieldMic()
        micOn = true; micPad = -1
        notes.trail("live take ${liveRoom.want}")
        tapForTake()
        bench.startMic(trim) { take -> main.post { takeArrived(take, -1) } }
    }

    /** MM-P140: start from the top of the loop with [bars] of count-in (the Live pool's Rec). */
    fun playCounting(bars: Int) {
        notes.trail("play counting $bars")
        if (playing) engine.stop()
        follow = true
        undoSessionStart()
        engine.play(bars * 16); playing = true
    }

    fun startTuner() {
        if (tunerMic || micOn || mouthOn || vocal.micInUse) return
        // asked once per stomp: a no is not asked again every frame
        if (!device.hasMicPermission()) { if (!tunerAsked && askMicFor == -1) { tunerAsked = true; askMicFor = MIC_FOR_TUNER }; return }
        mouthMic.tracker.wantPitch = true
        if (!mouthMic.start()) { mouthMic.tracker.wantPitch = false; say("The mic would not open. Another app may be using it."); return }
        tunerMic = true
        liveRoom.tunerStarted()
    }

    private fun stopTuner() {
        if (!tunerMic) return
        tunerMic = false
        liveRoom.tunerStopped()
        // MM-P144: Sing keeps the pitch and the mic it may have taken over from the tuner
        if (vocal.singPad < 0) mouthMic.tracker.wantPitch = false
        if (!mouthOn && !vocal.micInUse) mouthMic.stop()
        tunerHz = 0f
    }

    /* ---------------- MM-P101: Vox ---------------- */

    /** Organs switched on, and every organ's knobs (0..1). Kept on the phone, like the pedals. */
    val voxOn = mutableStateListOf<String>().also { l ->
        for (id in (prefs.getString("voxOn", "") ?: "").split(",")) if (com.tideclock.messmachine.engine.Vox.organ(id) != null) l.add(id)
    }
    val voxKnobs = mutableStateMapOf<String, FloatArray>().also { m ->
        for (part in (prefs.getString("voxKnobs", "") ?: "").split(";")) {
            val id = part.substringBefore(":"); val o = com.tideclock.messmachine.engine.Vox.organ(id) ?: continue
            val vs = part.substringAfter(":").split(",").mapNotNull { it.toFloatOrNull() }
            m[id] = FloatArray(o.defs.size) { vs.getOrNull(it)?.coerceIn(0f, 1f) ?: o.defs[it] }
        }
    }
    /** The organ whose knobs are open (a hold on it), or null. */
    var voxOpen by mutableStateOf<String?>(null)

    fun voxKnob(id: String, i: Int): Float = voxKnobs[id]?.getOrNull(i) ?: com.tideclock.messmachine.engine.Vox.organ(id)?.defs?.getOrNull(i) ?: 0f

    fun voxSwitch(id: String) {
        if (id in voxOn) voxOn.remove(id) else voxOn.add(id)
        prefs.edit().putString("voxOn", voxOn.joinToString(",")).apply()
        notes.trail("vox $id ${if (id in voxOn) "on" else "off"}")
    }

    fun setVoxKnob(id: String, i: Int, v: Float) {
        val o = com.tideclock.messmachine.engine.Vox.organ(id) ?: return
        val a = (voxKnobs[id] ?: o.defs.copyOf()).copyOf()
        if (i !in a.indices) return
        a[i] = v.coerceIn(0f, 1f)
        voxKnobs[id] = a
        prefs.edit().putString("voxKnobs", voxKnobs.entries.joinToString(";") { (k, x) -> "$k:" + x.joinToString(",") }).apply()
    }

    /** MM-P113: Rec in Vox records a take that stays in Vox (LiveRoom), like the Pedal Station's. */
    fun voxRec() = liveRoom.rec("vox")

    /** MM-P140: the Live tab's state: the stations' takes, presets, the held tuner, the pool, Unplay's lines. */
    val liveRoom = LiveRoom(this, plat)
    /** MM-P226: Capture, the last 8 bars of pad and Padiano hits into the loop, Rec or not (Capture.kt). */
    val capture = Capture(this)
    /** MM-P201: the measured delays kept per route, the Rec trim, and what each recording lines up by (Latency.kt). */
    val latency = Latency(this, prefs)
    /** MM-P166: the recording strip's ears (level, peak, note, key) for pad takes. MM-P165: an empty pad's four swipes. */
    val takeStrip = TakeStrip(this, plat)
    /** MM-P235: the key panel's Listen (the jam key): the key and chords it hears from the mix or the mic. */
    val jam = JamKey(this, plat)
    val emptyPads = EmptyPads(this)

    /** Auto sample (Nov 24, Tyler's video): the mic waits on this pad and the next sound it hears lands on it. */
    var micAuto by mutableStateOf(false)
        private set
    fun askAutoSample(pad: Int) {
        padMenu = -1
        if (micOn) { stopAnyTake(); return }
        val ok = device.hasMicPermission()
        if (!ok) { askMicFor = pad; autoAfterAsk = true; return }
        autoSampleTo(pad)
    }
    /** The mic was allowed after an Auto sample asked: listen, not record. */
    var autoAfterAsk = false
    fun autoSampleTo(pad: Int) {
        if (micOn) { stopAnyTake(); return }
        if (mouthOn) switchMouth(false)
        stopTuner()
        vocal.yieldMic()
        micPad = pad; micOn = true; micAuto = true
        notes.trail("auto sample pad ${pad + 1}")
        say("Listening on pad ${pad + 1}: make a sound.")
        tapForTake()
        takeStrip.begin()
        bench.startMic(autoTrim, auto = true) { take -> main.post { micAuto = false; takeArrived(take, pad) } }
    }

    fun toggleMic() {
        if (micOn) { stopAnyTake(); return }
        micPad = -1
        startMic()
    }

    private fun startMic() {
        // MM-P141: a second press while a take counts in stops the count; with Count-in on, a take clicks in first
        if (beat.counting) { beat.cancel(); micPad = -1; say("Count-in stopped."); return }
        beat.lastTakeCounted = false
        if (!kidsMode && beat.countIn(micPad) { startMicNow() }) return
        startMicNow()
    }

    /** MM-P141: the count-in banner's tap: stop a take's count-in. */
    fun stopTakeCount() { if (beat.counting) startMic() }

    private fun startMicNow() {
        // one mic at a time: recording onto a pad stops mouth control (and Sing, Beatbox and live play)
        if (mouthOn) switchMouth(false)
        stopTuner()
        vocal.yieldMic()
        micOn = true
        takeGen++
        val pad = micPad
        notes.trail(if (pad >= 0) "record onto pad ${pad + 1}" else "mic on")
        tapForTake()
        if (!kidsMode) takeStrip.begin()
        // Fix list D11: the drum maker listens in noise slots, cut by where they start in the take (so nothing is trimmed)
        val drumSlots = kidsMode && pad == Kids.DRUM_MAKER
        if (drumSlots) kidsPlus.drums.begin()
        // MM-P141: a counted take keeps its front, which is the downbeat (trimming the quiet there would move it off the beat)
        bench.startMic(autoTrim && !beat.lastTakeCounted && !drumSlots) { take -> main.post { takeArrived(take, pad) } }
    }

    /** A mic take is in: keep it in Your Workbench and put it on its pad (or the first empty one). */
    fun takeArrived(take0: Sample?, pad: Int) {
        micOn = false
        micPad = -1
        val heard = takeStrip.end()
        val drumPlan = if (kidsMode && pad == Kids.DRUM_MAKER) kidsPlus.drums.end() else null
        // MM-P141: a counted take (the count-in ended on its downbeat) is cut to whole beats below
        val counted = beat.lastTakeCounted
        beat.lastTakeCounted = false
        val ride = beat.lastTakeRide; val latAtStart = beat.lastTakeLatency
        // MM-P105: what the app played while the mic listened (empty when Unplay is off or nothing was kept)
        val played = engine.tapStop()
        // MM-P113, MM-P140: the Pedal Station's, Vox's and the pool's takes are the Live room's
        if (liveRoom.claims()) { liveRoom.arrived(take0, played); return }
        if (take0 == null) { say("Nothing came through the mic."); return }
        busy = "Saving the take…"
        val engRate = engine.rate()
        worker.execute {
            // MM-P122: Unplay, and one line on what it did, for every mic take (shown now and kept with the sound)
            val un = liveRoom.unplay(take0, played, engRate, counted && !kidsMode)
            var take: Sample = un.take
            val unplayed = " " + un.line
            // MM-P141: a counted take started on the beat: cut to whole beats at this tempo, it lands in time and follows
            // the tempo like a loop (Beat.fitTake); other takes keep their length and do not follow tempo
            var beats = 0
            // MM-P201: first moved so its front is the beat you heard (Unplay's match, else the measured delay)
            if (counted && !kidsMode) { take = Latency.shiftFront(take, latency.countedShift(ride, latAtStart, engRate, take.rate, un.matched, un.delay)); val f = Beat.fitTake(take, project.bpm.toDouble()); take = f.first; beats = f.second }
            // a take remembers the tempo the mess was at (shown with the sound; it does not make the take follow tempo)
            // MM-P69: a take in Kids mode is the voice pad's, kept apart (kind "kid") and deleted when Kids mode is cleared
            val kid = kidsMode
            // MM-P125: a ghost keeps only the sound, 5 seconds at most
            val ghost = kid && Kids.isGhost(pad)
            if (ghost) take = kidsPlus.chop(take) ?: run { main.post { busy = null; say("No sound came in. Tap the ghost and make a noise!") }; return@execute }
            // Dec 22: the drum maker's take is cut into one drum per noise (HitChop), on the kid's own page
            if (kid && pad == Kids.DRUM_MAKER) { val keys = kidsPlus.drumTake(take, drumPlan); main.post { busy = null; kidsPlus.drumSetIn(keys) }; return@execute }
            val key = if (kid) bench.addSample("kid", if (ghost) "Kids ghost" else "Kids voice", take, project.bpm.toDouble(), 0)
                else bench.addSample("mic", "Mic take ${bench.count("mic") + 1}", take, project.bpm.toDouble(), beats)
            if (!kid) { types.guessNow(key, take); liveRoom.rememberLine(key, un.line); takeStrip.keep(key, heard) }
            // MM-P158, MM-P159: the untouched take and the app's copy, for Clean and Dry room in its Sample sheet
            if (!kid) liveRoom.takes.adopt(key, take0, played, engRate, if (un.take !== take0) TakeKeep.CLEAN else 0, TakeKeep.Recipe(fitBpm = if (beats > 0) project.bpm.toDouble() else 0.0), bench.item(key)?.title ?: "Mic take", project.bpm.toDouble(), beats)
            main.post {
                busy = null
                if (ghost) { kidsPlus.ghostIn(pad, key); return@post }
                if (kid) {
                    val old = kidsVoiceKey()
                    prefs.edit().putString("kidsVoice", key).apply()
                    putOnPad(Kids.VOICE_PAD, key)
                    if (old.isNotEmpty() && old != key) try { bench.remove(old) } catch (_: Exception) {}
                    say("Got your voice! Tap the microphone to hear it.")
                    return@post
                }
                huntCapture(key)
                if (pad >= 0) {
                    putOnPad(pad, key)
                    say("Got it, ${fmt(take.seconds(), 1)} seconds. It is on pad ${pad + 1} and in Your Workbench.$unplayed") // format-ok: only a pad number goes in
                } else placeNew(key, "Got it, ${fmt(take.seconds(), 1)} seconds.$unplayed")
            }
        }
    }

    /** The site's resample: the current loop becomes one sound. */
    fun resampleLoop() {
        if (!project.pat().used()) { say("Loop ${Project.LETTERS[project.cur]} is empty."); return }
        busy = "Resampling…"
        val p = project.copy()
        val letter = Project.LETTERS[p.cur]
        notes.trail("resample $letter")
        worker.execute {
            try {
                for (k in p.kit) if (k.isNotEmpty()) try { lib.load(k) } catch (_: Exception) {}
                val lr = Engine.bounce(p, lib, 44100, false, 1, true)
                // the resample knows its tempo and its length in beats, so it follows the mess's tempo like a built-in loop
                val steps = p.pat().len
                val key = bench.addSample("rs", "Resample $letter ${bench.count("rs") + 1}", Sample.fromStereo("rs", lr, 44100), p.bpm.toDouble(), if (steps % 4 == 0) steps / 4 else 0)
                main.post { busy = null; placeNew(key, "Loop $letter is now one sound.") }
            } catch (e: Exception) { main.post { busy = null; say("The resample broke: ${e.message}") } }
        }
    }

    /** Keep a pad's sound, as you have it set, in Your Workbench (and leave the pad as it is). */
    fun keepInBench(pad: Int) {
        padMenu = -1
        val key = project.kit[pad]
        val s = lib.get(key) ?: run { say("Nothing on pad ${pad + 1} to keep."); return }
        val e = project.edit(key).copy()
        busy = "Saving…"
        notes.trail("keep pad ${pad + 1}")
        worker.execute {
            val r = Engine.renderOne("take", s, e)
            val k = bench.addSample("take", lib.titleOf(key).take(30), r)
            main.post { busy = null; version++; say("Kept in Your Workbench as \"${lib.titleOf(k)}\". Share it from there or from the pad menu.") }
        }
    }

    /** Bake the doctor's settings into a new sound. */
    fun saveEditAsNew(key: String) {
        val s = lib.get(key) ?: return
        val e = project.edit(key).copy()
        busy = "Saving…"
        worker.execute {
            val r = Engine.renderOne("take", s, e)
            val k = bench.addSample("take", lib.titleOf(key).take(30) + " edit", r)
            main.post { busy = null; placeNew(k, "Saved as a new sound.") }
        }
    }

    fun shareSoundWav(key: String) {
        val s = lib.get(key) ?: return
        val e = project.edit(key).copy()
        worker.execute {
            val r = Engine.renderOne("take", s, e)
            val f = File(File(cacheDir, "shared").also { it.mkdirs() }, lib.titleOf(key).lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "sound" } + ".wav")
            f.writeBytes(Wav.writeMono16(r.data, r.rate))
            main.post { shareFile(f, "audio/wav", "Share the sound") }
        }
    }

    /**
     * Re-pitch (Nov 26, Tyler: "a button that sets it to C for C"). A sound with one clear note moves so the note is a C,
     * the note keys, chords and the Roll treat as home; a sound with a key moves into the mess's key by the fewest
     * semitones. Either way its own tuning drift comes out. It sits on top of Tune and Fine (SoundEdit.ap), so it can be
     * undone without touching them. Auto-pitch (a setting) does it to every new sound on a pad and keeps key-matched
     * sounds in the mess's key when the key changes.
     */
    var autoPitch by mutableStateOf(prefs.getBoolean("autoPitch", false))
    fun switchAutoPitch(v: Boolean) {
        autoPitch = v; prefs.edit().putBoolean("autoPitch", v).apply(); notes.trail("auto-pitch ${if (v) "on" else "off"}")
        if (v) refitKeys()
    }
    /** What Re-pitch heard in each sound (null: nothing clear), so a key change refits without listening again. */
    private val pitchFound = HashMap<String, com.tideclock.messmachine.engine.AutoPitch.Found?>()
    /** What the Sample sheet shows under Re-pitch: what the sound plays, or null before it was listened to. */
    fun pitchHeard(key: String): String? = if (!pitchFound.containsKey(key)) null else pitchFound[key]?.label() ?: "no clear note or key"

    fun repitch(key: String, done: () -> Unit = {}) = listenPitch(key, false, done)
    /** Nov 29 (Tyler): Re-pitch on the bottom bar, for the picked pad's sound. */
    fun repitchPicked() {
        val k = project.kit.getOrNull(project.sel).orEmpty()
        if (k.isEmpty() || Project.isSynth(k)) { say("Pick a pad with a sound to re-pitch."); return }
        repitch(k)
    }
    /** Nov 29 (Tyler): Mixer on the bottom bar: opens the Mixer view, or goes back to the pads from it. */
    fun switchMixerView() {
        if (mixerOn && tab == Tab.Steps) { mixerOn = false; tab = Tab.Pads }
        else { if (huntLocked(Hunt.Gate.AUTO_MIXER) || !opens(Feat.MIXER)) return; mixerOn = true; tab = Tab.Steps }
        notes.trail("mixer ${mixerOn}")
    }
    fun unpitch(key: String) {
        val e = project.edit(key).copy(); e.ap = 0.0; e.apKind = ""
        setEdit(key, e, true)
        notes.trail("re-pitch undone on ${lib.titleOf(key)}")
        say("Back to how it was recorded.")
    }

    /** Auto-pitch on a new sound: only one nobody has tuned yet, and quietly. */
    private fun autoRepitch(key: String) {
        val e = project.edit(key)
        if (e.apKind.isEmpty() && e.tune == 0.0 && e.fine == 0.0 && !key.startsWith("syn:")) listenPitch(key, true) {}
    }

    private fun listenPitch(key: String, quiet: Boolean, done: () -> Unit) {
        val e0 = project.edit(key)
        val st = e0.st; val en = e0.en
        val known = lib.sound(key)?.mkey ?: ""
        if (!quiet) busy = "Listening for its note…"
        worker.execute {
            val f = try {
                val s = lib.get(key) ?: lib.load(key)
                if (s == null) null else com.tideclock.messmachine.engine.AutoPitch.detect(s.data, s.rate, st, en, known)
            } catch (_: Exception) { null }
            main.post {
                if (!quiet) busy = null
                pitchFound[key] = f
                if (f == null) {
                    if (!quiet) say("No clear note or key in that sound (drums and noise have none), so it stays as it is.")
                    done(); return@post
                }
                // MM-P29 (Dec 7): not sure, it says so and leaves the sound alone
                if (!f.sure) {
                    notes.trail("re-pitch ${lib.titleOf(key)}: ${f.label()} not sure, left alone")
                    if (!quiet) say("${com.tideclock.messmachine.engine.AutoPitch.heardLine(f)}. It stays as it is.")
                    done(); return@post
                }
                val e = project.edit(key).copy()
                e.ap = kotlin.math.round(com.tideclock.messmachine.engine.AutoPitch.shift(f, project.root, project.scale) * 100) / 100
                e.apKind = f.kind
                setEdit(key, e, true)
                notes.trail("re-pitch ${lib.titleOf(key)}: ${f.label()} ${fmt(e.ap, 2)}")
                val move = if (kotlin.math.abs(e.ap) < .005) "It was already there" else "Moved it ${if (e.ap > 0) "up" else "down"} ${fmt(kotlin.math.abs(e.ap), 2)} semitones"
                if (!quiet) say(if (f.kind == "note") "It plays ${f.label()}. $move to C, so keys and chords play the notes they say."
                    else "It is in ${f.label()}. $move into ${Theory.NN[project.root]} ${project.scale.lowercase()}.")
                done()
            }
        }
    }

    /** Auto-pitch: sounds re-pitched by key follow the mess's key. Ones not listened to since the app opened are listened to again. */
    private fun refitKeys() {
        if (!autoPitch) return
        val keys = project.kit.filter { it.isNotEmpty() && project.edit(it).apKind == "key" }.distinct()
        val moved = ArrayList<Pair<String, SoundEdit>>()
        for (k in keys) {
            if (!pitchFound.containsKey(k)) { listenPitch(k, true) {}; continue }
            val f = pitchFound[k] ?: continue
            val e = project.edit(k).copy()
            e.ap = kotlin.math.round(com.tideclock.messmachine.engine.AutoPitch.shift(f, project.root, project.scale) * 100) / 100
            if (e.ap != project.edit(k).ap) moved.add(k to e)
        }
        if (moved.isNotEmpty()) edit { for ((k, e) in moved) this.setEdit(k, e) }
    }

    /** Re-pitch so the trimmed sound fills a length at the current tempo. */
    fun fitToTempo(key: String, bars: Double) {
        val s = lib.get(key) ?: return
        val e = project.edit(key).copy()
        val len = (e.en - e.st) * s.seconds()
        val target = bars * 16 * 60.0 / project.bpm / 4
        val semis = 12 * kotlin.math.ln(len / target) / kotlin.math.ln(2.0)
        if (kotlin.math.abs(semis) > 24.5) { say("That would take more than two octaves of re-pitching. Trim closer to the length first."); return }
        e.tune = jround(semis).toDouble()
        e.fine = jround((semis - e.tune) * 100).toDouble()
        setEdit(key, e, true)
        say("Re-pitched ${if (semis > 0) "up" else "down"} ${fmt(kotlin.math.abs(semis), 2)} semitones to fill it at ${project.bpm} BPM.")
    }

    /**
     * Chop by note (Nov 28, Tyler: "chop to pitch ... ensuring each sample chopped is properly pitchable"): the cuts
     * where the notes change in the trimmed part, worked out off the main thread (a long sound takes a moment).
     */
    fun findNoteCuts(key: String, st: Double, en: Double, done: (List<Double>) -> Unit) {
        busy = "Listening for the notes…"
        worker.execute {
            val c = try {
                val s = lib.get(key) ?: lib.load(key)
                if (s == null) emptyList() else com.tideclock.messmachine.engine.AutoPitch.noteCuts(s.data, s.rate, st, en).toList()
            } catch (_: Exception) { emptyList() }
            main.post {
                busy = null
                notes.trail("note cuts ${c.size}")
                if (c.isEmpty()) say("No note changes in that stretch: it sounds like one note (or none).")
                done(c)
            }
        }
    }

    /** Slice a sound at the cuts and put each slice on an empty pad. toC: then move each slice's note to C (chop by note). */
    fun chopToPads(key: String, cuts: List<Double>, toC: Boolean = false) {
        val e = project.edit(key)
        val bounds = listOf(e.st) + cuts.filter { it > e.st && it < e.en }.sorted() + listOf(e.en)
        if (bounds.size < 3) { say("No cuts yet. Pick Equal or Auto, or tap out some cuts."); return }
        val base = lib.chopOf(key) ?: key
        val root = lib.titleOf(key).replace(Regex(" chop \\d+$"), "").take(22)
        val free = freePads()
        var placed = 0
        val keys = ArrayList<String>()
        for (i in 0 until bounds.size - 1) keys.add(bench.addChop(base, "$root chop ${i + 1}", bounds[i], bounds[i + 1]))
        edit {
            for ((i, k) in keys.withIndex()) {
                setEdit(k, e.copy().also { it.st = bounds[i]; it.en = bounds[i + 1] })
                if (i < free.size) { kit[free[i]] = k; placed++ }
            }
        }
        if (placed > 0) bank = free[0] / Project.BANK
        notes.trail("chop ${keys.size}" + if (toC) " by note" else "")
        val where = if (placed < keys.size) "$placed on pads (no more empty pads)" else "all on pads"
        if (toC) pitchSlices(keys, where) else say("${keys.size} slices in Your Workbench, $where.")
    }

    /** Chop by note: each new slice with one clear note is re-pitched so the note is a C (one message for all of them). */
    private fun pitchSlices(keys: List<String>, where: String) {
        val jobs = keys.map { k -> val e = project.edit(k); Triple(k, e.st, e.en) }
        busy = "Moving each slice to C…"
        worker.execute {
            val found = jobs.map { (k, st, en) ->
                k to try {
                    val s = lib.get(k) ?: lib.load(k)
                    if (s == null) null else com.tideclock.messmachine.engine.AutoPitch.detect(s.data, s.rate, st, en, "")?.takeIf { it.kind == "note" }
                } catch (_: Exception) { null }
            }
            main.post {
                busy = null
                val moved = ArrayList<Pair<String, SoundEdit>>()
                for ((k, f) in found) {
                    pitchFound[k] = f
                    if (f == null) continue
                    val e = project.edit(k).copy()
                    e.ap = kotlin.math.round(com.tideclock.messmachine.engine.AutoPitch.shift(f, project.root, project.scale) * 100) / 100
                    e.apKind = "note"
                    moved.add(k to e)
                }
                if (moved.isNotEmpty()) edit { for ((k, e) in moved) this.setEdit(k, e) }
                notes.trail("chop by note: ${moved.size} of ${keys.size} to C")
                val none = keys.size - moved.size
                say("${keys.size} slices, $where. " + when {
                    none == 0 -> "Each moved to C, so it plays its real note on the keys."
                    moved.isEmpty() -> "None had one clear note, so they stay as they are."
                    else -> "${moved.size} moved to C; $none had no clear note and stay as they are."
                })
            }
        }
    }

    /** How many slices of this sound (or of the sound it was chopped from) sit on pads: what Join would glue. */
    fun slicesOnPads(key: String): List<String> {
        val base = lib.chopOf(key) ?: key
        return project.kit.filter { it.isNotEmpty() && lib.chopOf(it) == base }.distinct()
    }

    /**
     * Join (Nov 28, Tyler: "a final tool ... returning pitch separated samples into a single sample again"): every slice
     * of the sound on a pad, in pad order, rendered as it plays now (its pitch, trim, shape and effects) and laid end to
     * end, each one's tail running under the next, as one new sound in Your Workbench.
     */
    fun joinSlices(key: String) {
        val keys = slicesOnPads(key)
        if (keys.size < 2) { say("Join needs two or more slices of this sound on pads. Chop it to pads first."); return }
        val parts = keys.map { k -> Triple(k, lib.get(k), project.edit(k).copy()) }
        if (parts.any { it.second == null }) { say("A slice is still loading. Try again in a moment."); return }
        val root = lib.titleOf(lib.chopOf(key) ?: key).replace(Regex(" chop \\d+$"), "").take(24)
        busy = "Joining ${keys.size} slices…"
        notes.trail("join ${keys.size}")
        worker.execute {
            try {
                val rate = parts[0].second!!.rate
                val laid = ArrayList<Pair<Int, FloatArray>>()
                var at = 0
                var end = 0
                for ((k, s, e) in parts) {
                    val r = Engine.renderOne(k, s!!, e)
                    val d = r.data // slices of one sound share its rate
                    laid.add(at to d)
                    end = maxOf(end, at + d.size)
                    // the next slice starts where this one's body ends (its tail keeps ringing under the next)
                    val semis = e.tune + e.fine / 100 + (if (e.apKind == "key") 0.0 else e.ap)
                    val speed = if (e.pitch == "grain") 1.0 else kotlin.math.exp(semis / 12 * kotlin.math.ln(2.0))
                    at += maxOf(1, ((e.en - e.st) * s.data.size / speed).toInt())
                }
                val out = FloatArray(maxOf(end, at))
                for ((o, d) in laid) for (i in d.indices) out[o + i] += d[i]
                var peak = 0f
                for (v in out) if (kotlin.math.abs(v) > peak) peak = kotlin.math.abs(v)
                if (peak > .99f) { val g = .99f / peak; for (i in out.indices) out[i] *= g }
                val k = bench.addSample("take", "$root joined", Sample("take", out, rate))
                main.post { busy = null; placeNew(k, "Joined ${keys.size} slices, in pad order, into one sound.") }
            } catch (e: Exception) { main.post { busy = null; say("The join broke: ${e.message}") } }
        }
    }

    fun removeFromBench(key: String) {
        val pads = (0 until Project.NPADS).filter { project.kit[it] == key || lib.chopOf(project.kit[it]) == key }
        edit { for (p in pads) this.clearPad(p) }
        bench.remove(key)
        types.forget(key)
        liveRoom.takes.sweep()
        version++
        say("Tossed from Your Workbench.")
    }

    private fun shareFile(f: File, mime: String, title: String) {
        device.shareFile(f, mime, title, subject = false)
    }

    /* ---------------- accounts, Slice A (docs/ACCOUNTS-API.md s4.4 and s5) ---------------- */
    // Everything below is a no-op when cloud is null (a build without a server): nothing account-related is composed,
    // no network call is made, and the app behaves as it always did.

    /** The server, when this build has one. */
    @JvmField val cloud: com.tideclock.messmachine.cloud.CloudApi? = cloudApi?.takeIf { it.configured() }
    private val cloudClk: com.tideclock.messmachine.cloud.Clock = cloudClock ?: com.tideclock.messmachine.cloud.Clock { device.nowMillis() }
    /** My messes online: account, list and whole-mess sync. Built only when cloud is not null. */
    val store: com.tideclock.messmachine.cloud.CloudStore? = cloud?.let {
        com.tideclock.messmachine.cloud.CloudStore(StoreApi(it), device.cloudTokens(), device.cloudCache(), cloudClk, CloudHost(this))
    }
    /** Bumped whenever the account, the online list or a cloud mark changes, so the sheets redraw. */
    var cloudV by mutableIntStateOf(0)
        private set
    /** The last thing the store had to say (kept both, sound space full, ...), shown in the Messes sheet. */
    var cloudNotice by mutableStateOf("")
    /** Tyler's answer 7: a mess of mine changed on two of my phones; the banner asks what to keep. */
    var twoPhones by mutableStateOf<com.tideclock.messmachine.cloud.TwoPhones?>(null)
    private var twoMain: String? = null
    fun answerTwo(choice: Int) {
        val t = twoPhones ?: return
        twoMain = t.localId
        notes.trail("two phones $choice")
        store?.settleTwo(choice)
        twoPhones = null
        twoMain = null
        say(when (choice) {
            com.tideclock.messmachine.cloud.CloudStore.TWO_MERGE -> "Merged: both phones' changes are in \"${t.name}\"."
            com.tideclock.messmachine.cloud.CloudStore.TWO_THIS_ONE -> "This phone's \"${t.name}\" is the main one now."
            else -> "Both kept. This phone's is the one marked (this phone)."
        })
    }
    /** The copy that was not kept: its file goes, and if it was on screen, the main one opens. */
    fun cloudDropLocal(id: String) {
        try { File(messDir, "$id.json").delete() } catch (_: Exception) {}
        val main = twoMain
        if (fileId == id) { if (main != null) openMess(main) else fileId = null }
        refreshFiles()
    }
    /** acct-data: "Use mobile data for sounds". Off out of the box: sounds go up and down on Wi-Fi only. */
    var cloudData by mutableStateOf(prefs.getBoolean("cloudData", false))
        private set
    /** Tests: whether the phone is on Wi-Fi (null: ask Android). */
    var wifiOverride: Boolean? = null
    /** The site that holds the terms and privacy pages, "" when this build has none. */
    val siteHost: String get() = device.siteHost
    /** Asked once on this phone: the name others see, and "Put your messes online?". */
    var nameAsked by mutableStateOf(prefs.getBoolean("cloudNameAsked", false))
        private set
    var moveAsked by mutableStateOf(prefs.getBoolean("cloudMoveAsked", false))
        private set

    fun cloudRedraw() { cloudV++ }
    fun cloudSay(text: String) { cloudNotice = text; say(text) }

    private val cloudTimer: () -> Unit = object : () -> Unit {
        override fun invoke() { cloudTick(); main.postDelayed(this, 1000) }
    }

    init {
        if (store != null) {
            store.byOps = { cid -> cloudByOps(cid) }
            store.start()
            main.postDelayed(cloudTimer, 1000)
        }
    }

    /** Once a second (and from tests): Wi-Fi or not, whether the Messes sheet is open, then the store's own clock. */
    fun cloudTick() {
        val s = store ?: return
        s.dataOk = cloudData || onWifi()
        s.listOpen = overlay == Overlay.Files
        s.tick()
        syncTick()
        cloudWaits()
    }

    /** The app left the screen: whatever waits goes up now. */
    fun cloudBackground() {
        val s = store ?: return
        s.dataOk = cloudData || onWifi()
        s.background()
        sync?.background()
    }

    private fun onWifi(): Boolean {
        wifiOverride?.let { return it }
        return try {
            device.unmeteredNetwork()
        } catch (_: Exception) { false }
    }

    fun switchCloudData(v: Boolean) {
        cloudData = v; prefs.edit().putBoolean("cloudData", v).apply()
        notes.trail("cloud mobile data ${if (v) "on" else "off"}")
        cloudTick()
    }

    fun markNameAsked() { if (!nameAsked) { nameAsked = true; prefs.edit().putBoolean("cloudNameAsked", true).apply() } }
    fun markMoveAsked() { if (!moveAsked) { moveAsked = true; prefs.edit().putBoolean("cloudMoveAsked", true).apply() } }

    /** The Messes sheet opened: ask for the online list again. */
    fun cloudRefresh() { store?.let { if (it.state == com.tideclock.messmachine.cloud.CloudStore.IN) it.refresh() } }

    /** Plain words for a cloud error. */
    fun cloudErrText(e: com.tideclock.messmachine.cloud.CloudErr?): String = when (e?.code ?: "") {
        "net" -> "No connection. Try again when you are online."
        "code_wrong" -> "That code is wrong or too old. Check it, or send a new code."
        "code_wait" -> "Too many tries. Wait a minute, then try again."
        "rate_limited" -> "Too many saves in a minute. It goes up shortly by itself."
        "not_found" -> "That mess is not online any more."
        "forbidden" -> "Only the person who made it can do that."
        "client_too_old" -> "Update Mess Machine to open this mess."
        "bad_input", "bad_name" -> "That name cannot be used. Try another."
        "auth" -> "You were signed out. Sign in again."
        else -> "Something went wrong (${e?.code ?: "unknown"}). Try again."
    }

    /** The online messes that are not on this phone (or whose file was tossed here). */
    fun cloudOnlyRows(): List<com.tideclock.messmachine.cloud.MessRow> {
        val s = store ?: return emptyList()
        return s.rows.filter { r -> val lid = s.localId(r.id); lid.isEmpty() || !messFile(lid).exists() }
    }

    /** omess-<cid>: bring an online mess onto this phone and open it. */
    fun openCloudMess(cloudId: String) {
        val s = store ?: return
        notes.trail("open online mess")
        say("Opening…")
        s.open(cloudId) { local, err -> if (local != null) openMess(local) else say(cloudErrText(err)) }
    }

    /** omess-dup-<cid>: a copy of an online mess, yours, on this phone and online. */
    fun dupCloudMess(cloudId: String) {
        val s = store ?: return
        notes.trail("duplicate online mess")
        s.open(cloudId) { local, err ->
            val doc = if (local != null) localMessDoc(local) else null
            if (doc == null) { say(cloudErrText(err)); return@open }
            val name = ((try { Json.str(Json.map(Json.parse(doc))["name"], "") } catch (_: Exception) { "" }).ifEmpty { "Untitled mess" }.take(43)) + " copy"
            val id = newMessId()
            try { writeSafe(messFile(id), withMessName(doc, name)) } catch (_: Exception) {}
            refreshFiles()
            s.saved(id, name)
            say("Copied as \"$name\".")
        }
    }

    /** omess-del-<cid>: delete an online mess (yours). Copies on phones stay. */
    fun deleteCloudMess(cloudId: String) {
        val s = store ?: return
        notes.trail("delete online mess")
        s.deleteCloud(cloudId) { ok, err -> say(if (ok != null) "Deleted online. Copies on your phones stay." else cloudErrText(err)) }
    }

    /** mess-offcloud-<id>: keep a mess off the cloud (deletes its online copy), or put it online again. */
    fun keepOffCloud(id: String, off: Boolean) {
        val s = store ?: return
        notes.trail(if (off) "keep off the cloud" else "put online")
        if (off) { s.keepOff(id, true); say("Kept on this phone only.") }
        else {
            s.keepOff(id, false)
            if (s.mark(id) == com.tideclock.messmachine.cloud.CloudStore.M_PHONE) s.saved(id, files.firstOrNull { it.id == id }?.name ?: "")
            say("Going online.")
        }
    }

    /** cloud-move-all: every mess on this phone goes online (except those kept off). */
    fun cloudMoveAll() {
        val s = store ?: return
        notes.trail("put all messes online")
        for (f in files) s.saved(f.id, f.name)
        markMoveAsked()
        say(if (files.size == 1) "Your mess is going online." else "Your ${files.size} messes are going online.")
    }

    /** sounds-get: fetch the open mess's missing sounds now, Wi-Fi or not. */
    fun cloudGetSounds() { val id = fileId ?: return; notes.trail("get sounds now"); store?.getSounds(id) }

    /* the StoreHost side (CloudHost.kt): the store never touches the mess files itself */

    fun messFile(id: String) = File(messDir, "$id.json")
    fun localMessDoc(id: String): String? = try { messFile(id).takeIf { it.isFile }?.readText() } catch (_: Exception) { null }

    fun newMessId(): String {
        var t = device.nowMillis()
        while (messFile(t.toString(36)).exists()) t++
        return t.toString(36)
    }

    /** The doc with its name set to name (as it is when the name already matches). */
    fun withMessName(doc: String, name: String): String {
        if (name.isEmpty()) return doc
        return try {
            val m = Json.map(Json.parse(doc))
            if (Json.str(m["name"], "") == name) doc else { m["name"] = name; Json.write(m) }
        } catch (_: Exception) { doc }
    }

    /** The bn: keys a saved mess plays: pads, granular sources, and the sounds its chops cut from. */
    fun cloudNeeds(id: String): List<String> {
        // a mess open in a session: the screen is the mess (its file follows a moment later)
        val p = if (sync != null && syncLocal == id) project else {
            val doc = localMessDoc(id) ?: return emptyList()
            try { Project.fromJson(doc, lib::has).project } catch (_: Exception) { return emptyList() }
        }
        val out = LinkedHashSet<String>()
        for (k in p.kit.toList() + p.synths.values.map { it.src }) {
            if (k.startsWith("bn:")) out.add(k)
            else lib.chopOf(k)?.let { b -> if (b.startsWith("bn:")) out.add(b) }
        }
        return out.toList()
    }

    fun cloudAdopt(name: String, doc: String): String {
        val id = newMessId()
        try { writeSafe(messFile(id), withMessName(doc, name)) } catch (_: Exception) {}
        refreshFiles()
        return id
    }

    /** The server's doc replaces the file, and the screen when this mess is open. Unsaved work on screen is never lost. */
    fun cloudTakeServer(id: String, name: String, doc: String) {
        if (sync != null && syncLocal == id) return      // the session owns this mess
        val f = messFile(id)
        val text = withMessName(doc, name)
        val before = localMessDoc(id)
        try { writeSafe(f, text) } catch (_: Exception) {}
        refreshFiles()
        if (fileId != id || tut != null) return
        val nm = name.ifEmpty { "This mess" }
        val screen = project.toJson(false)
        val unsaved = before != null && (try { Project.fromJson(before, lib::has).project.toJson(false) } catch (_: Exception) { "" }) != screen
        if (unsaved) {
            // the other phone saved a newer one, and this screen has changes not saved yet: they stay, as a new mess
            fileId = null; prefs.edit().putString("fileId", null).apply(); version++
            cloudSay("$nm changed on your other phone. What is on screen stays as a new mess: Save keeps it.")
            return
        }
        val np = try { Project.fromJson(text, lib::has).project } catch (_: Exception) { return }
        val newName = np.name
        np.name = project.name
        if (np.toJson(false) == screen) { project.name = newName; version++; scheduleSave(); return }   // only the name changed
        np.name = newName
        replaceProject(np, id)
        say("$nm was updated from your other phone.")
    }

    /** A clash: my file goes to a new mess named copyName (the screen follows it), the server's doc goes into id. */
    fun cloudKeepBoth(id: String, copyName: String, serverName: String, serverDoc: String): String {
        val mine = localMessDoc(id) ?: project.toJson()
        val copy = newMessId()
        try { writeSafe(messFile(copy), withMessName(mine, copyName)) } catch (_: Exception) {}
        try { writeSafe(messFile(id), withMessName(serverDoc, serverName)) } catch (_: Exception) {}
        if (fileId == id) {
            fileId = copy; prefs.edit().putString("fileId", copy).apply()
            project.name = copyName
            version++
            scheduleSave()
        }
        refreshFiles()
        return copy
    }

    fun cloudSoundArrived(s: com.tideclock.messmachine.cloud.Sound, path: String) {
        val have = lib.sound(s.key)
        if (have != null && have.cab != "shared") { cloudSoundsChanged(); return }   // on this phone already
        val mine = s.owner.isNotEmpty() && s.owner == store?.userId()
        if (mine && s.key.startsWith("bn:")) {
            // one of your own, made on your other phone: into the Workbench, under the same key
            worker.execute {
                try { bench.adoptCloud(s.key.substring(3), s.kind, s.title, File(path), s.bpm, s.beats, s.mkey) } catch (_: Exception) {}
                main.post { cloudSoundsChanged() }
            }
            return
        }
        if (have != null) { cloudSoundsChanged(); return }
        lib.addCab("shared", "From shared messes", 0xFF7FB2E0.toInt())
        val snd = Library.Sound(s.key, s.title.ifEmpty { "Shared sound" }, "shared", path, 0.0, 0.0, "From shared messes", "")
        if (s.bpm > 0 && s.beats > 0) { snd.bpm = s.bpm; snd.beats = s.beats }
        snd.mkey = s.mkey
        lib.addUser(snd, null)
        cloudSoundsChanged()
    }

    fun cloudSoundGone(s: com.tideclock.messmachine.cloud.Sound) {
        if (lib.sound(s.key)?.cab != "shared") return
        lib.removeUser(s.key)
        rebuild(); version++
    }

    fun cloudSoundInfo(key: String): com.tideclock.messmachine.cloud.Sound? {
        val b = bench.item(key) ?: return null
        return com.tideclock.messmachine.cloud.Sound(key, "", "user", "", "wav", 0L, 0.0, 0, b.kind, b.title, b.bpm, b.beats, b.mkey ?: "", "ready")
    }

    /** A sound arrived or went: the pads that use it load (or read Missing). */
    private fun cloudSoundsChanged() { loadKit(); rebuild(); version++ }

    /* ---------------- accounts, Slice B: two people in one mess (docs/ACCOUNTS-API.md s4.6, docs/ACCOUNTS-HOST-B.md) ---------------- */
    // A mess that more than one person is on (or that has an invite out) is edited by ops through a SyncSession:
    // every change goes up as it is made, and other people's changes come in at the top of the next loop while
    // playing, at once when stopped. Everything here is a no-op without a server.

    private val cloudCache by lazy { device.cloudCache() }
    private var armToken = 0
    private val armRevs = HashMap<Int, Long>()
    private var seenSwap = 0
    private var syncPlaying = false
    private var syncShared = false
    private var syncPend = 0
    private var syncFresh = false
    private var syncFreshCanon: String? = null
    private var syncGoneDue = false
    private var soundCheckAt = 0L
    private var soundCheckDue = false
    /** The session's state (SyncSession.OPENING ...), -1 with no session. Compose reads it through cloudV. */
    var syncState = -1
        private set
    /** sync-newer: someone on this mess has a newer app. */
    var syncNewer by mutableStateOf(false)
        private set
    /** The people on the open shared mess, owner first (from the server; names and colours never come from presence). */
    var syncPeople by mutableStateOf<List<com.tideclock.messmachine.cloud.Member>>(emptyList())
        private set

    fun cloudByOps(cid: String): Boolean {
        if (goneIds.contains(cid)) return false
        if (opsIds.contains(cid)) return true
        val st = store ?: return false
        for (r in st.rows) if (r.id == cid) return r.members > 1
        return false
    }
    private fun markOps(cid: String) { if (opsIds.add(cid)) prefs.edit().putStringSet("cloudOps", HashSet(opsIds)).apply() }
    private fun unmarkOps(cid: String) { if (opsIds.remove(cid)) prefs.edit().putStringSet("cloudOps", HashSet(opsIds)).apply() }

    /** True while the open mess is edited together with someone (more than one member). */
    fun sharedNow(): Boolean = sync?.shared() == true

    /** After every change to the mess (ACCOUNTS-HOST-B): the session hears of it, then the next loop is armed again. */
    private fun syncChanged(commit: Boolean) {
        val s = sync ?: return
        s.localChanged(commit)
        armDue = true
        if (s.shared()) undoFlags()
    }

    /** Every frame (and once a second from the cloud timer, so it also runs with the screen off). */
    fun syncTick() {
        val st = store ?: return
        val id = fileId
        val cid = if (tut == null && id != null && st.state == com.tideclock.messmachine.cloud.CloudStore.IN) st.cloudId(id) else ""
        val want = cid.isNotEmpty() && cloudByOps(cid)
        val s0 = sync
        if (s0 != null && (!want || s0.messId != cid || syncLocal != id)) syncClose()
        if (sync == null && want && id != null) syncOpen(id, cid)
        val s = sync ?: return
        if (syncGoneDue) {
            syncGoneDue = false
            val gone = s.messId
            syncClose()
            goneIds.add(gone); unmarkOps(gone)
            st.refresh()
            cloudSay("You are not on this mess any more. It stays on this phone as your own copy.")
            return
        }
        if (playing != syncPlaying) { syncPlaying = playing; s.setPlaying(playing) }
        s.setRecording(live.rec)
        s.setPerPass(taking())
        s.tick()
        val tok = engine.swapToken
        if (tok != seenSwap) {
            seenSwap = tok
            val r = armRevs[tok]
            armRevs.keys.removeAll { it <= tok }
            if (r != null) s.loopTop(r)
        }
        if (armDue) syncArm()
        val sh = s.shared()
        if (sh != syncShared) { syncShared = sh; undoFlags(); cloudRedraw() }
        val pend = s.pending()
        if (pend != syncPend) { syncPend = pend; if (overlay != null) cloudRedraw() }
        // a pad whose sound is not on this phone yet: ask the mess's sounds list again every few seconds
        val now = cloudClk.nowMs()
        if (soundCheckDue || now - soundCheckAt >= 5000L) {
            soundCheckDue = false; soundCheckAt = now
            if (project.kit.any { it.startsWith("bn:") && !lib.has(it) }) st.soundsChanged(id ?: "")
        }
        rtTick()
    }

    /** arm(), at most once a frame: the mess as it will be once everything held is let in, set to go in at the top of the loop. */
    private fun syncArm() {
        armDue = false
        val s = sync ?: return
        if (!playing) return
        val p = s.preview() ?: return
        val snap = Engine.Snapshot.build(p, lib, live)
        snap.seq = snapSeq
        armToken++
        armRevs[armToken] = s.previewRev
        engine.setSnapshotAtWrap(snap, armToken)
    }

    private fun syncOpen(local: String, cid: String) {
        val st = store ?: return
        val api = cloud ?: return
        markOps(cid)
        // a first open shows the mess as the server has it: what is on screen and was never saved is kept as a copy first
        syncFresh = cloudCache.load("$cid.base.json") == null
        syncFreshCanon = if (!syncFresh) null else try {
            localMessDoc(local)?.let { com.tideclock.messmachine.cloud.Ops.canon(Project.fromJson(it, lib::has).project) }
        } catch (_: Exception) { null }
        val s = com.tideclock.messmachine.cloud.SyncSession(SyncApi(api), cloudCache, cloudClk, SyncSide(), cid, st.userId())
        sync = s; syncLocal = local
        syncPlaying = false; syncShared = false; syncGoneDue = false; syncNewer = false
        armRevs.clear(); seenSwap = engine.swapToken
        soundCheckDue = true
        notes.trail("shared mess session open")
        s.open()
        syncShared = s.shared()
        undoFlags()
        cloudRedraw()
    }

    /** Ends the session (the mess on screen is still its mess when this runs). */
    private fun syncClose() {
        val s = sync ?: return
        val local = syncLocal
        try { s.close() } catch (_: Exception) {}
        sync = null; syncLocal = null; syncState = -1
        rtLeave()
        armRevs.clear()
        armDue = false
        engine.setSnapshotAtWrap(null, ++armToken)
        syncPeople = emptyList(); syncNewer = false
        // the file in Messes holds the screen as the session last saw it, so the next open has nothing new to send
        if (local != null) {
            val json = project.toJson()
            worker.execute { try { if (messFile(local).exists()) writeSafe(messFile(local), json) } catch (_: Exception) {} }
        }
        syncShared = false
        undoFlags()
        cloudRedraw()
    }

    /** The screen's mess as a new mess on this phone only. Answers its name. */
    private fun keepCopyNow(): String {
        val name = project.name.ifEmpty { "Untitled mess" }.take(38) + " (my copy)"
        val id = newMessId()
        try { writeSafe(messFile(id), withMessName(project.toJson(), name)) } catch (_: Exception) {}
        refreshFiles()
        return name
    }

    /** The app side of the session: it owns the mess the screens draw. */
    private inner class SyncSide : com.tideclock.messmachine.cloud.SyncHost {
        override fun project(): Project = project
        override fun replace(p: Project) {
            if (syncFresh) {
                syncFresh = false
                val was = syncFreshCanon
                syncFreshCanon = null
                if (was != null && com.tideclock.messmachine.cloud.Ops.canon(project) != was) {
                    val n = keepCopyNow()
                    cloudSay("This mess is edited together now. What you had not saved is kept as \"$n\".")
                }
            }
            project = p
            version++
            rebuild()
            scheduleSave()
            loadKit()
            if (sync?.shared() != true) { hist.clear(); hi = -1; commitUndo() }
            undoFlags()
            soundCheckDue = true
        }
        override fun patched() {
            version++
            rebuild()
            scheduleSave()
            loadKit()
            undoFlags()
        }
        override fun onState(state: Int) {
            syncState = state
            if (state == com.tideclock.messmachine.cloud.SyncSession.GONE) syncGoneDue = true
            cloudRedraw()
        }
        override fun onNotice(kind: Int, n: Int, who: String) {
            val w = who.ifEmpty { "Someone" }
            when (kind) {
                com.tideclock.messmachine.cloud.SyncSession.N_REPLACED -> cloudSay("$w changed some of the same things while you were away. Theirs stayed.")
                com.tideclock.messmachine.cloud.SyncSession.N_UNDO_SKIPPED -> say("Undo left alone what $w changed after you.")
                com.tideclock.messmachine.cloud.SyncSession.N_JOINED -> { say("Someone joined this mess."); cloudRedraw() }
                com.tideclock.messmachine.cloud.SyncSession.N_LEFT -> { say("Someone left this mess."); cloudRedraw() }
                com.tideclock.messmachine.cloud.SyncSession.N_NEWER -> { syncNewer = true; cloudRedraw() }
                com.tideclock.messmachine.cloud.SyncSession.N_FULL -> cloudSay("Four people are editing this mess already. You can listen; your changes wait for a free seat.")
                com.tideclock.messmachine.cloud.SyncSession.N_KEPT_COPY -> {}     // keepCopy said it
            }
        }
        override fun onSound(s: com.tideclock.messmachine.cloud.Sound) { soundCheckDue = true }
        override fun onHeld() { armDue = true }
        override fun keepCopy(why: Int) {
            val n = keepCopyNow()
            cloudSay(
                if (why == com.tideclock.messmachine.cloud.SyncSession.W_GONE) "Your last changes are kept as \"$n\"."
                else "Some of your changes could not go into the shared mess. They are kept as \"$n\"."
            )
        }
        override fun onPeers(peers: List<com.tideclock.messmachine.cloud.Peer>) {}
    }

    /** The server as the session sees it: the same calls, with the app listening in for the members and the live topic. */
    private inner class SyncApi(private val c: com.tideclock.messmachine.cloud.CloudApi) : com.tideclock.messmachine.cloud.CloudApi by c {
        override fun openMess(messId: String, cb: com.tideclock.messmachine.cloud.Done<com.tideclock.messmachine.cloud.Opened>) {
            c.openMess(messId) { o, e ->
                if (o != null && sync?.messId == messId) { syncPeople = o.members; rtTopic(o.topic) }
                cb.done(o, e)
            }
        }
        override fun opsSince(messId: String, from: Long, cb: com.tideclock.messmachine.cloud.Done<com.tideclock.messmachine.cloud.Since>) {
            c.opsSince(messId, from) { v, e ->
                if (v != null && sync?.messId == messId) rtTopic(v.topic)
                cb.done(v, e)
            }
        }
        override fun members(messId: String, cb: com.tideclock.messmachine.cloud.Done<List<com.tideclock.messmachine.cloud.Member>>) {
            c.members(messId) { v, e ->
                if (v != null && sync?.messId == messId) { syncPeople = v; rtPeers() }
                cb.done(v, e)
            }
        }
    }

    /** A sound of your own went onto a pad: in a mess edited together it goes online now, not at the next Save. */
    private fun cloudSoundUsed(key: String) {
        if (sync == null || !key.startsWith("bn:")) return
        val id = syncLocal ?: return
        store?.saved(id, project.name)
    }

    /* ---- the Share sheet: invite, members, leave, remove, block ---- */

    var shareMembers by mutableStateOf<List<com.tideclock.messmachine.cloud.Member>>(emptyList())
        private set
    var shareInvites by mutableStateOf<List<com.tideclock.messmachine.cloud.InviteRow>>(emptyList())
        private set
    var shareBusy by mutableStateOf(false)
        private set
    var shareNote by mutableStateOf("")
    /** The invite link just made (shown once, and handed to the phone's share sheet). */
    var inviteLink by mutableStateOf("")
    /** The same invite as a code to type on another screen (Nov 28), "ABCDE-FGHJK", or "" before one is made. */
    var inviteCode by mutableStateOf("")
        private set
    /** Tests read what was last handed to the phone's share sheet. */
    var lastShared = ""
        private set
    private var inviteWait: String? = null
    private var inviteWaitUntil = 0L

    fun cloudRow(cid: String): com.tideclock.messmachine.cloud.MessRow? = store?.rows?.firstOrNull { it.id == cid }
    fun cloudMine(cid: String): Boolean = (cloudRow(cid)?.role ?: "owner") == "owner"
    fun myUserId(): String = store?.userId() ?: ""

    /** omess-share-<cid>: the Share sheet of an online mess. */
    fun openShare(cid: String) {
        notes.trail("open share sheet")
        shareMembers = emptyList(); shareInvites = emptyList(); shareNote = ""; inviteLink = ""; inviteCode = ""
        shareLink = null; versions = null; reportFor = null
        overlay = Overlay.Share(cid)
        shareLoad(cid)
        shareLinkLoad(cid)
    }

    fun shareLoad(cid: String) {
        val api = cloud ?: return
        api.members(cid) { v, e ->
            if (v != null) { shareMembers = v; if (sync?.messId == cid) { syncPeople = v; rtPeers() } }
            else if (e != null && e.code != "net") shareNote = cloudErrText(e)
        }
        if (cloudMine(cid)) api.listInvites(cid) { v, _ -> if (v != null) shareInvites = v.filter { !it.revoked && it.uses_left > 0 } }
    }

    /**
     * Where share and invite links open while no site of our own is set: the web version on GitHub Pages, rebuilt on
     * every push to main, so anyone can tap a link and land in the mess, app or no app, signed in to nothing. The web
     * build reads ?m= and ?join= on load. Was Hubbub's play page (Nov 29), which strangers saw as "not shared"
     * (MM-R1, Tyler Dec 27).
     */
    val playPage = "https://hubbub0.github.io/Mess-Machine/"
    fun inviteUrl(token: String): String = if (siteHost.isNotEmpty()) "https://$siteHost/join/$token" else "$playPage?join=$token"
    fun shareUrl(token: String): String = if (siteHost.isNotEmpty()) "https://$siteHost/m/$token" else "$playPage?m=$token"

    /** share-invite: a 7 day link that lets one person join and edit. What is on screen goes online first. */
    fun inviteToEdit(cid: String) {
        val st = store ?: return
        if (shareBusy) return
        notes.trail("invite to edit")
        shareBusy = true; shareNote = ""
        val local = st.localId(cid)
        if (local.isNotEmpty() && local == fileId && sync == null && tut == null) {
            // the friend must get the mess as it is on screen, not as it was last saved
            val file = try { localMessDoc(local)?.let { Project.fromJson(it, lib::has).project.toJson(false) } } catch (_: Exception) { null }
            if (file != project.toJson(false)) {
                try { writeSafe(messFile(local), project.toJson()) } catch (_: Exception) {}
                st.saved(local, project.name)
                cloudBackground()
            }
        }
        inviteWait = cid
        inviteWaitUntil = cloudClk.nowMs() + 20000L
        cloudWaits()
    }

    /** Things that wait on the store (once a second, and right after they are asked for). */
    private fun cloudWaits() {
        val st = store ?: return
        restoreWaits()
        val cid = inviteWait ?: return
        val local = st.localId(cid)
        val ready = local.isEmpty() || st.mark(local) == com.tideclock.messmachine.cloud.CloudStore.M_SYNCED
        if (!ready && cloudClk.nowMs() < inviteWaitUntil) return
        inviteWait = null
        if (!ready) { shareBusy = false; shareNote = "This mess could not go online just now. Try again in a moment."; return }
        val api = cloud ?: return
        api.makeInvite(cid, 7) { inv, e ->
            shareBusy = false
            if (inv == null) { shareNote = if (e?.code == "too_many_invites") "There are 20 unused invites already. Cancel one first." else cloudErrText(e); return@makeInvite }
            markOps(cid)
            inviteLink = inviteUrl(inv.token)
            inviteCode = if (inv.code.length == 10) inv.code.substring(0, 5) + "-" + inv.code.substring(5) else ""
            shareLoad(cid)
            shareText(inviteLink + (if (inviteCode.isNotEmpty()) "\nOr type this code in Mess Machine (Settings, Account): $inviteCode" else ""),
                "Invite to " + (cloudRow(cid)?.name ?: "a mess"))
        }
    }

    /** The phone's own share sheet, with a line of text. */
    fun shareText(text: String, title: String) {
        lastShared = text
        try {
            device.shareText(text, title)
        } catch (_: Exception) { say("No app on this phone took the link. It is shown here to copy.") }
    }

    /** inv-revoke-<iid>: an unused invite stops working. */
    fun revokeInvite(cid: String, inviteId: String) {
        val api = cloud ?: return
        notes.trail("cancel invite")
        api.revokeInvite(inviteId) { ok, e -> if (ok != null) { say("That invite is cancelled."); shareLoad(cid) } else shareNote = cloudErrText(e) }
    }

    /** mem-remove-go, mem-remove-block: the owner takes someone off the mess (and, when asked, blocks them). */
    fun removeMember(cid: String, userId: String, block: Boolean) {
        val api = cloud ?: return
        notes.trail(if (block) "remove and block member" else "remove member")
        api.removeMember(cid, userId, block) { ok, e ->
            if (ok != null) { say(if (block) "Removed and blocked. They keep their own copy." else "Removed. They keep their own copy."); shareLoad(cid); sync?.nudge() }
            else shareNote = cloudErrText(e)
        }
    }

    /** mem-leave: you leave a mess someone else made. Your copy on this phone stays. */
    fun leaveMess(cid: String) {
        val api = cloud ?: return
        val st = store ?: return
        notes.trail("leave mess")
        if (sync?.messId == cid) syncClose()
        goneIds.add(cid); unmarkOps(cid)
        api.leaveMess(cid) { ok, e ->
            if (ok != null || e?.code == "not_found") {
                overlay = Overlay.Files
                st.refresh()
                cloudSay("You left. The mess stays on this phone as your own copy.")
            } else { goneIds.remove(cid); shareNote = if (e?.code == "owner_cannot_leave") "You made this mess. Delete it online instead." else cloudErrText(e) }
        }
    }

    /* ---- people you blocked (the Account page) ---- */

    var blocks by mutableStateOf<List<com.tideclock.messmachine.cloud.Blocked>?>(null)
        private set
    /** acct-blocks: load (or hide) the list. */
    fun toggleBlocks() {
        if (blocks != null) { blocks = null; return }
        loadBlocks()
    }
    private fun loadBlocks() {
        val api = cloud ?: return
        api.myBlocks { v, e -> if (v != null) blocks = v else say(cloudErrText(e)) }
    }
    /** block-undo-<uid> */
    fun unblock(userId: String) {
        val api = cloud ?: return
        notes.trail("unblock")
        api.unblockUser(userId) { ok, e -> if (ok != null) { say("Unblocked."); loadBlocks() } else say(cloudErrText(e)) }
    }

    /* ---- links: an invite (j) or a share link (m), from a tap outside the app or pasted ---- */

    /** The invite token waiting for Join. Kept in settings, so it survives signing in, the terms and a restart. */
    var pendingInvite by mutableStateOf(prefs.getString("cloudInvite", "") ?: "")
        private set
    /** The share link token being looked at (Slice D). */
    var pendingShare by mutableStateOf("")
        private set
    var inviteInfo by mutableStateOf<com.tideclock.messmachine.cloud.InviteInfo?>(null)
        private set
    var inviteNote by mutableStateOf("")
        private set
    var inviteBusy by mutableStateOf(false)
        private set

    // ours: messmachine://m/<token>, https://<site>/join/<token>, and (Nov 29) the play page's ?m=<token> and ?join=<token>
    private val STATION_PROJECT = "brotherwife-command-center"
    private val STATION = Regex("(?:messmachine://pack/|https://universe-canon\\.netlify\\.app/media/)(med-[A-Za-z0-9-]{6,60})\\b")
    private val linkRe = Regex("(?:messmachine://|https?://[^/\\s]+/|https?://\\S*[?&])(j|join|m)[/=]([A-Za-z0-9_-]{16,80})")

    /** A link came in. true: it was one of ours. */
    fun cloudLink(text: String): Boolean {
        if (store == null) return false
        val m = linkRe.find(text.trim())
        if (m == null) {
            // Nov 28: an invite code typed or pasted on its own (10 letters and digits; dashes and spaces are fine)
            val code = text.filter { it.isLetterOrDigit() }.uppercase()
            if (code.length != 10 || text.contains('/') || text.trim().length > 14) return false
            notes.trail("invite code typed")
            setInvite(code); inviteInfo = null; inviteNote = ""; loadInvite()
            overlay = Overlay.Account
            return true
        }
        val kind = m.groupValues[1]; val token = m.groupValues[2]
        notes.trail("link opened: " + (if (kind == "m") "share" else "invite"))
        if (kind == "m") { pendingShare = token; sharedMess = null; sharedNote = ""; loadShared() }
        else { setInvite(token); inviteInfo = null; inviteNote = ""; loadInvite() }
        overlay = Overlay.Account
        return true
    }

    /** link-paste: the link on the phone's clipboard. */
    fun pasteLink() {
        device.clipboardText { text -> if (!cloudLink(text)) say("Nothing to paste here. Paste the link or type the code in the box instead.") }
    }

    /** link-open: the link or code typed or pasted into the box on the Account page. */
    fun openLinkText(text: String): Boolean {
        val ok = cloudLink(text)
        if (!ok) say("That is not a Mess Machine link or code. A code is 10 letters, like ABCDE-FGHJK.")
        return ok
    }

    private fun setInvite(token: String) { pendingInvite = token; prefs.edit().putString("cloudInvite", token).apply() }

    /** "Join Basement jam?": who made the invite and for which mess. Works signed out. */
    fun loadInvite() {
        val api = cloud ?: return
        val token = pendingInvite
        if (token.isEmpty()) return
        api.inviteInfo(token) { v, e ->
            if (token != pendingInvite) return@inviteInfo
            if (v != null) { inviteInfo = v; inviteNote = "" }
            else inviteNote = if (e?.code == "invite_invalid") "This invite has been used or has run out. Ask for a new one." else cloudErrText(e)
        }
    }

    /** A link is waiting for its answer on the Account sheet. */
    fun linkWaiting(): Boolean = pendingInvite.isNotEmpty() || pendingShare.isNotEmpty()

    /** invite-no */
    fun dropInvite() { setInvite(""); inviteInfo = null; inviteNote = "" }

    /** invite-join: join the mess and open it. */
    fun joinInvite() {
        val api = cloud ?: return
        val st = store ?: return
        val token = pendingInvite
        if (token.isEmpty() || inviteBusy) return
        notes.trail("join by invite")
        inviteBusy = true
        api.redeemInvite(token) { j, e ->
            inviteBusy = false
            if (j == null) {
                inviteNote = when (e?.code) {
                    "invite_invalid" -> "This invite has been used or has run out. Ask for a new one."
                    "mess_full" -> "That mess has 8 people already."
                    "blocked" -> "You cannot join this mess."
                    else -> cloudErrText(e)
                }
                return@redeemInvite
            }
            dropInvite()
            goneIds.remove(j.mess_id)
            markOps(j.mess_id)
            st.refresh()
            openCloudMess(j.mess_id)
        }
    }

    /* ---------------- accounts, Slice C: live feel (docs/ACCOUNTS-API.md s2, Realtime) ---------------- */
    // The live socket only makes things arrive sooner: a broadcast says "the mess changed", and the session asks the
    // server at once instead of at its next 2 s poll. With no socket (or a server without one) the poll carries
    // everything. Presence is who is here and what they are on; names and colours always come from the members list.

    private var rtWant = ""            // the topic the open mess should be joined to ("" on a server without the socket)
    private var rtNow = ""             // the topic joined or being joined
    private var rtJoined = false
    private var rtRetryAt = 0L
    private var rtTries = 0
    private var rtTrackAt = 0L
    private var rtSent = ""
    private var rtPresence: List<com.tideclock.messmachine.cloud.Presence> = emptyList()
    /** here-chip: the other people who have this mess open right now, with what each is on. */
    var here by mutableStateOf<List<com.tideclock.messmachine.cloud.Peer>>(emptyList())
        private set
    /** True while the live socket is joined for the open mess. */
    var liveSocket by mutableStateOf(false)
        private set

    private fun rtTopic(topic: String) { rtWant = topic }

    private fun rtDropped(now: Long, again: Boolean) {
        rtNow = ""; rtJoined = false; liveSocket = false
        sync?.socketJoined = false
        rtPresence = emptyList(); rtSent = ""
        rtPeers()
        val wait = longArrayOf(1000L, 2000L, 5000L, 10000L)
        rtRetryAt = if (again) now + wait[minOf(rtTries, wait.size - 1)] else Long.MAX_VALUE
        rtTries++
    }

    private fun rtLeave() {
        if (rtNow.isNotEmpty()) try { cloud?.leave(rtNow) } catch (_: Exception) {}
        rtNow = ""; rtWant = ""; rtJoined = false; liveSocket = false; rtRetryAt = 0L; rtTries = 0; rtSent = ""
        rtPresence = emptyList()
        if (here.isNotEmpty()) here = emptyList()
    }

    private val rtListener = object : com.tideclock.messmachine.cloud.RealtimeListener {
        override fun onJoin(topic: String, ok: Boolean, reason: String) {
            if (topic != rtNow) return
            if (ok) {
                rtJoined = true; liveSocket = true; rtTries = 0
                sync?.socketJoined = true
                sync?.nudge()                      // whatever happened while the socket was away
                rtTrackAt = 0L; rtSent = ""
                cloudRedraw()
            } else rtDropped(cloudClk.nowMs(), reason != "unbuilt")
        }
        override fun onOps(topic: String, b: com.tideclock.messmachine.cloud.Batch) { if (topic == rtNow) sync?.nudge() }
        override fun onMeta(topic: String, kind: String, gone: String, sha256: String) {
            if (topic != rtNow) return
            when (kind) {
                "sound" -> soundCheckDue = true
                "members" -> { sync?.nudge(); val id = sync?.messId; if (id != null) shareLoad(id) }
                else -> sync?.nudge()              // deleted, blocked: the next look says so and the session ends
            }
        }
        override fun onPresence(topic: String, peers: List<com.tideclock.messmachine.cloud.Presence>) {
            if (topic != rtNow) return
            rtPresence = peers
            rtPeers()
        }
        override fun onDrop(topic: String) { if (topic == rtNow) rtDropped(cloudClk.nowMs(), true) }
    }

    /** Who is here: presence joined with the members list. A `u` that is not a member is dropped; I am left out. */
    private fun rtPeers() {
        val me = myUserId()
        val out = ArrayList<com.tideclock.messmachine.cloud.Peer>()
        for (p in rtPresence) {
            if (p.u == me || out.any { it.id == p.u }) continue
            val m = syncPeople.firstOrNull { it.id == p.u } ?: continue
            out.add(com.tideclock.messmachine.cloud.Peer(m.id, m.name, m.colour, m.role, p.page, p.loop, p.pad, p.playing, p.rec))
        }
        val same = out.size == here.size && out.indices.all { i ->
            val a = out[i]; val b = here[i]
            a.id == b.id && a.name == b.name && a.page == b.page && a.loop == b.loop && a.pad == b.pad && a.playing == b.playing && a.rec == b.rec
        }
        if (!same) { here = out; cloudRedraw() }
    }

    /** The page and pad I am on, as presence says it: "edit" while a pad's Edit tray is open, else the tab's name. */
    private fun myPresence(): com.tideclock.messmachine.cloud.Presence {
        val t = tray
        val editPad = if (t != null && t.startsWith("edit:")) t.substring(5).toIntOrNull() else null
        return com.tideclock.messmachine.cloud.Presence(
            myUserId(), if (editPad != null) "edit" else tab.label.take(12), project.cur.coerceIn(0, 7),
            (editPad ?: project.sel).coerceIn(-1, 63), playing, live.rec,
        )
    }

    /** The name of someone else whose Edit tray is open on this pad right now, or null. The Edit tray says so in one line. */
    fun shapingToo(pad: Int): com.tideclock.messmachine.cloud.Peer? = here.firstOrNull { it.page == "edit" && it.pad == pad }

    private fun rtTick() {
        val api = cloud ?: return
        val s = sync ?: return
        val now = cloudClk.nowMs()
        if (rtNow.isNotEmpty() && rtNow != rtWant) {
            // the key turned (someone was removed) or the mess changed: leave the old channel
            try { api.leave(rtNow) } catch (_: Exception) {}
            rtNow = ""; rtJoined = false; liveSocket = false; s.socketJoined = false; rtRetryAt = 0L
            rtPresence = emptyList(); rtPeers()
        }
        if (rtNow.isEmpty() && rtWant.isNotEmpty() && now >= rtRetryAt) { rtNow = rtWant; api.join(rtWant, rtListener) }
        if (rtJoined && now - rtTrackAt >= 2000L) {
            val p = myPresence()
            val sig = p.page + "|" + p.loop + "|" + p.pad + "|" + p.playing + "|" + p.rec
            if (sig != rtSent) { rtSent = sig; rtTrackAt = now; api.track(rtNow, p) }
        }
    }

    /* ---------------- accounts, Slice D: share links (view and copy) and History ---------------- */

    /** The open Share sheet's link: its mode (off, view, copy) and token. Only the mess's maker has one. */
    var shareLink by mutableStateOf<com.tideclock.messmachine.cloud.Share?>(null)
        private set
    /** History of the open Share sheet's mess, newest first; null while closed. */
    var versions by mutableStateOf<List<com.tideclock.messmachine.cloud.VersionRow>?>(null)
        private set
    /** The mess a share link points at (asked without signing in). */
    var sharedMess by mutableStateOf<com.tideclock.messmachine.cloud.Shared?>(null)
        private set
    var sharedNote by mutableStateOf("")
        private set
    var sharedBusy by mutableStateOf(false)
        private set
    /** The mess on screen came from a View link: it plays, and Save is off. */
    private var sharedView = false

    private fun shareLinkLoad(cid: String) {
        val api = cloud ?: return
        if (!cloudMine(cid)) return
        api.openMess(cid) { o, _ -> if (o != null && (overlay as? Overlay.Share)?.cloudId == cid) shareLink = com.tideclock.messmachine.cloud.Share(o.share_mode.ifEmpty { "off" }, o.share_token) }
    }

    /** share-link-off, share-link-view, share-link-copy, share-link-new: who the link lets in. A new link kills the old one. */
    fun setShare(cid: String, mode: String, fresh: Boolean) {
        val api = cloud ?: return
        notes.trail("share link $mode" + (if (fresh) " new" else ""))
        api.setShare(cid, mode, fresh) { v, e ->
            if (v != null) {
                shareLink = v
                say(when { mode == "off" -> "The link is off. Nobody can open it now."; fresh -> "A new link. The old one stopped working."; mode == "copy" -> "Anyone with the link can listen and make a copy."; else -> "Anyone with the link can listen." })
            } else shareNote = cloudErrText(e)
        }
    }

    /** share-link-send: the link goes to the phone's share sheet. */
    fun sendShareLink(cid: String) {
        val t = shareLink?.share_token ?: ""
        if (t.isEmpty()) return
        notes.trail("send share link")
        shareText(shareUrl(t), "Share " + (cloudRow(cid)?.name ?: "a mess"))
    }

    fun loadShared() {
        val api = cloud ?: return
        val token = pendingShare
        if (token.isEmpty()) return
        api.openShared(token) { v, e ->
            if (token != pendingShare) return@openShared
            if (v != null) { sharedMess = v; sharedNote = "" }
            else sharedNote = if (e?.code == "not_found") "This link is switched off, or the mess is gone." else cloudErrText(e)
        }
    }

    /** shared-no */
    fun dropShared() { pendingShare = ""; sharedMess = null; sharedNote = "" }

    /** The shared mess as it stands now: its last snapshot with the edits since. */
    private fun sharedProject(v: com.tideclock.messmachine.cloud.Shared): Project {
        val p = Project.fromJson(v.doc, lib::has).project
        for (b in v.ops) { val ops = b.ops; if (ops != null && b.v <= com.tideclock.messmachine.cloud.Ops.V) com.tideclock.messmachine.cloud.Ops.apply(p, com.tideclock.messmachine.cloud.Ops.fromList(ops)) }
        if (v.name.isNotEmpty()) p.name = v.name
        return p
    }

    /** shared-open: listen to a shared mess. It is not saved here; a View link keeps Save off. */
    fun openShared() {
        val v = sharedMess ?: return
        val token = pendingShare
        notes.trail("open shared mess")
        val p = try { sharedProject(v) } catch (_: Exception) { sharedNote = "That mess would not open."; return }
        replaceProject(p, null)
        sharedView = v.mode != "copy"
        dropShared()
        overlay = null
        say("\"" + p.name.ifEmpty { "Untitled mess" } + "\" is open to listen to." + (if (v.mode == "copy") " Save keeps a copy." else ""))
        fetchShared(token, v.sounds)
    }

    /** The sounds of a shared mess, fetched with the link itself (no sign-in). */
    private fun fetchShared(token: String, sounds: List<com.tideclock.messmachine.cloud.Sound>) {
        val api = cloud ?: return
        val need = sounds.filter { it.src != "gone" && it.state == "ready" && !lib.has(it.key) }
        if (need.isEmpty()) return
        api.soundUrls("", token) { urls, _ ->
            if (urls != null) for (snd in need) {
                val u = urls.firstOrNull { it.sha256 == snd.sha256 } ?: continue
                api.fetchSound(u.url, snd.sha256, u.bytes) { path, _ -> if (path != null) cloudSoundArrived(snd, path) }
            }
        }
    }

    /** shared-mine: "Make it mine". A copy of the shared mess becomes a mess of yours, online and on this phone. */
    fun makeSharedMine() {
        val api = cloud ?: return
        val st = store ?: return
        val v = sharedMess ?: return
        val token = pendingShare
        if (sharedBusy) return
        if (st.state != com.tideclock.messmachine.cloud.CloudStore.IN) { sharedNote = "Sign in below first. Then Make it mine."; return }
        notes.trail("make shared mess mine")
        val p = try { sharedProject(v) } catch (_: Exception) { sharedNote = "That mess would not open."; return }
        val name = p.name.ifEmpty { "Untitled mess" }.take(43) + " copy"
        p.name = name
        sharedBusy = true
        val id = api.newId()
        api.forkMess(id, "", token, name, com.tideclock.messmachine.cloud.Ops.uploadDoc(p, false)) { r, e ->
            sharedBusy = false
            if (r == null) {
                sharedNote = when (e?.code) {
                    "no_copy" -> "This link is for listening only."
                    "too_many_messes" -> "You have 200 messes online. Delete one first."
                    else -> cloudErrText(e)
                }
                return@forkMess
            }
            dropShared()
            st.refresh()
            openCloudMess(id)
        }
    }

    /** hist-open: the saved versions of this mess (or hide them). */
    fun toggleHistory(cid: String) {
        if (versions != null) { versions = null; return }
        val api = cloud ?: return
        notes.trail("open history")
        api.versions(cid) { v, e -> if (v != null) versions = v else shareNote = cloudErrText(e) }
    }

    private var restoreCid = ""
    private var restoreVid = ""
    private var restoreAt = 0L
    private var restoreTries = 0

    /** hist-restore-<n>: the mess goes back to this version, for everyone on it. What it was is kept as "Before restore". */
    fun restoreVersion(cid: String, versionId: String) {
        notes.trail("restore version")
        restoreCid = cid; restoreVid = versionId; restoreTries = 0; restoreAt = 0L
        shareNote = ""
        restoreWaits()
    }

    private fun restoreWaits() {
        val api = cloud ?: return
        if (restoreCid.isEmpty() || cloudClk.nowMs() < restoreAt) return
        val cid = restoreCid; val vid = restoreVid
        restoreAt = Long.MAX_VALUE
        api.restoreVersion(cid, vid) { r, e ->
            if (r != null) {
                restoreCid = ""
                versions = null
                say("Restored. The mess as it was is in History as Before restore.")
                sync?.nudge()
                store?.refresh()
            } else if (e?.code == "snapshot_first" && restoreTries < 6 && sync?.messId == cid) {
                // the newest edits are not in a snapshot yet: save one, then ask again
                restoreTries++
                sync?.saveVersion("")
                restoreAt = cloudClk.nowMs() + 1000L
            } else { restoreCid = ""; shareNote = cloudErrText(e) }
        }
    }

    /* ---------------- accounts, Slice E: report, block, delete account, the review account ---------------- */

    /** The report being written on the Share sheet (or on a shared link): null closed, "" this mess, else a person's id. */
    var reportFor by mutableStateOf<String?>(null)
        private set
    var reportReason by mutableStateOf("")
    val reportReasons = listOf("sexual" to "Sexual", "hate" to "Hate", "harassment" to "Harassment", "copyright" to "Someone else's music", "spam" to "Spam", "other" to "Something else")

    /** report-mess, report-user-<uid> */
    fun openReport(about: String) { reportFor = if (reportFor == about) null else about; reportReason = "" }
    /** report-no */
    fun closeReport() { reportFor = null; reportReason = "" }

    /** report-send, report-send-block: we look at every report within 24 hours. Block also keeps that person out of your messes. */
    fun sendReport(cid: String, token: String, block: Boolean) {
        val api = cloud ?: return
        val about = reportFor ?: return
        val reason = reportReason
        if (reason.isEmpty()) return
        notes.trail("report " + (if (about.isEmpty()) "mess" else "person") + " $reason")
        api.reportMess(cid, token, reason, "", about) { ok, e ->
            if (ok == null) {
                val t = if (e?.code == "rate_limited") "You have sent as many reports as a day allows. We have them." else cloudErrText(e)
                if (token.isEmpty()) shareNote = t else sharedNote = t
                return@reportMess
            }
            closeReport()
            say("Reported. We look at every report within 24 hours.")
            if (block && about.isNotEmpty()) api.blockUser(about) { b, _ -> if (b != null) { say("Reported and blocked."); if (cid.isNotEmpty()) shareLoad(cid) } }
        }
    }

    /** Deleting the account: 0 closed, 1 what goes and what stays, 2 a fresh code was mailed. Kept here, since the page behind it reloads. */
    var delStep by mutableIntStateOf(0)
        private set
    var delNote by mutableStateOf("")
        private set
    var delBusy by mutableStateOf(false)
        private set

    /** acct-delete */
    fun deleteStart() { delStep = 1; delNote = "" }
    /** del-no */
    fun deleteCancel() { delStep = 0; delNote = ""; delBusy = false }
    /** del-send: deleting needs a sign-in under 10 minutes old, so a fresh code is mailed. */
    fun deleteSendCode() {
        val st = store ?: return
        delBusy = true; delNote = ""
        st.requestCode(st.email()) { ok, e -> delBusy = false; if (ok != null) delStep = 2 else delNote = cloudErrText(e) }
    }
    /** del-go: the code is checked, then the account and everything of yours online is deleted. The phone's files stay. */
    fun deleteGo(code: String) {
        val st = store ?: return
        val api = cloud ?: return
        if (delBusy) return
        notes.trail("delete account")
        delBusy = true; delNote = ""
        st.verify(st.email(), code) { m, e ->
            if (m == null) { delBusy = false; delNote = cloudErrText(e); return@verify }
            api.deleteAccount { ok, e2 ->
                delBusy = false
                if (ok == null) { delNote = if (e2?.code == "stale_login") "That took too long. Send a new code and try again." else cloudErrText(e2); return@deleteAccount }
                syncClose()
                opsIds.clear(); prefs.edit().putStringSet("cloudOps", HashSet<String>()).apply()
                delStep = 0
                st.signOut()
                overlay = Overlay.Account
                cloudSay("Your account is deleted. The messes and sounds on this phone stay.")
            }
        }
    }

    /** The store's server: the same calls, with the review account's password going where a code would (contract s1.2). */
    private class StoreApi(private val c: com.tideclock.messmachine.cloud.CloudApi) : com.tideclock.messmachine.cloud.CloudApi by c {
        override fun verifyCode(email: String, code: String, cb: com.tideclock.messmachine.cloud.Done<com.tideclock.messmachine.cloud.Session>) {
            if (code.startsWith(REVIEW_MARK)) c.signInPassword(email, code.substring(REVIEW_MARK.length), cb) else c.verifyCode(email, code, cb)
        }
    }

    /* ---------------- accounts, Slice F: the Vault ---------------- */

    /** The words you agree to when you give a sound (the newest grant on the server). */
    var vaultGrant by mutableStateOf<com.tideclock.messmachine.cloud.Grant?>(null)
        private set
    var vaultNote by mutableStateOf("")
        private set
    var vaultBusy by mutableStateOf(false)
        private set
    /** Workbench key to where that sound stands with the Vault: pending, approved, declined, withdrawn. */
    var vaultStates by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    /** Workbench key to the hash it was sent under (kept, so its status can be asked for later). */
    private val vaultSent: MutableMap<String, String> = HashMap<String, String>().also { m ->
        try { for ((k, v) in Json.map(Json.parse(prefs.getString("vaultSent", "{}") ?: "{}"))) if (v is String) m[k] = v } catch (_: Exception) {}
    }

    /** A plain line for where a Workbench sound stands with the Vault, or null when it was never sent. */
    fun vaultLine(key: String): String? = when (vaultStates[key]) {
        "pending" -> "Vault: waiting for a listen"
        "approved" -> "In the Vault"
        "declined" -> "Vault: not taken"
        "withdrawn" -> "Vault: taken back"
        else -> null
    }

    /** vault-give: open the sheet for one of your Workbench sounds. */
    fun vaultOpen(key: String) {
        val api = cloud ?: return
        val st = store ?: return
        if (st.state != com.tideclock.messmachine.cloud.CloudStore.IN) { say("Sign in first (the menu, Account). Then you can give sounds to the Vault."); return }
        notes.trail("vault sheet")
        vaultNote = ""; vaultBusy = false
        overlay = Overlay.Vault(key)
        api.vaultGrant { g, e -> if (g != null) vaultGrant = g else vaultNote = cloudErrText(e) }
        vaultRefresh()
    }

    /** Where my sent sounds stand (my_sounds tells, by hash). */
    fun vaultRefresh() {
        val api = cloud ?: return
        if (vaultSent.isEmpty() || store?.state != com.tideclock.messmachine.cloud.CloudStore.IN) return
        api.mySounds { list, _ ->
            if (list != null) {
                val by = HashMap<String, String>()
                for (x in list) if (x.vault.isNotEmpty()) by[x.sha256] = x.vault
                val out = HashMap<String, String>()
                for ((k, sha) in vaultSent) by[sha]?.let { out[k] = it }
                vaultStates = out
            }
        }
    }

    private fun vaultFail(e: com.tideclock.messmachine.cloud.CloudErr?) {
        vaultBusy = false
        vaultNote = when (e?.code) {
            "too_long" -> "The Vault takes sounds up to 100 seconds."
            "too_big" -> "That sound is over 20 MB."
            "quota" -> "Your online sound space is full."
            "not_found" -> "That sound is not on this phone any more."
            "already_submitted" -> "This sound is with the Vault already."
            "too_many_pending" -> "10 of your sounds are waiting for a listen already. Send more once some are through."
            "bad_name" -> "That credit name cannot be used. Try another."
            "grant_outdated" -> "The words above changed. Read them again, then agree."
            "not_ready" -> "The sound did not finish going up. Try again."
            else -> cloudErrText(e)
        }
        if (e?.code == "grant_outdated") cloud?.vaultGrant { g, _ -> if (g != null) vaultGrant = g }
    }

    /** vault-send: the sound goes up (when it is not online yet), then it is offered to the Vault under your credit name. */
    fun vaultSend(key: String, credit: String) {
        val api = cloud ?: return
        val g = vaultGrant ?: return
        if (vaultBusy) return
        notes.trail("vault send")
        vaultBusy = true; vaultNote = ""
        api.prepareUpload(key) { pr, e ->
            if (pr == null) { vaultFail(e); return@prepareUpload }
            val info = cloudSoundInfo(key)
            var kind = info?.kind ?: ""
            if (!(kind == "imp" || kind == "mic" || kind == "rs" || kind == "take")) kind = "imp"
            val submit = {
                api.vaultSubmit(pr.sha256, credit.trim(), g.version, "") { ok, e4 ->
                    if (ok == null) vaultFail(e4)
                    else {
                        vaultBusy = false
                        vaultSent[key] = pr.sha256
                        try { prefs.edit().putString("vaultSent", Json.write(LinkedHashMap<String, Any?>(vaultSent))).apply() } catch (_: Exception) {}
                        vaultStates = vaultStates + (key to "pending")
                        overlay = null
                        say("Sent to the Vault. We listen to every sound before it goes in.")
                    }
                }
            }
            api.registerSound(pr, kind, key, (info?.title ?: "").ifEmpty { key.removePrefix("bn:") }, info?.bpm ?: 0.0, info?.beats ?: 0, info?.mkey ?: "") { r, e2 ->
                if (r == null) vaultFail(e2)
                else if (r.state == "ready") submit()
                else api.upload(r.path, pr.path, pr.bytes) { up, e3 ->
                    if (up == null) vaultFail(e3)
                    else api.finishUpload(pr.sha256) { u, e5 -> if (u == null) vaultFail(e5) else submit() }
                }
            }
        }
    }

    // ---- Night Dec 7, stage 3 ----

    /* MM-P22: the bars of a loop on Steps and Roll, and clears that say their scope */

    /** How many bars the current loop has (1 to 8). */
    fun barCount(): Int = maxOf(1, project.pat().len / 16)

    /** The bar Steps and Roll show, kept inside the loop. */
    fun viewBar(): Int = page.coerceIn(0, barCount() - 1)

    /** View bar b on Steps and Roll (not a change to the mess, so no undo). */
    fun pickBar(b: Int) { page = b.coerceIn(0, barCount() - 1); notes.trail("bar ${page + 1}") }

    /** One sound's hits, off-grid hits, roll notes and per-step extras in steps a until z, off. */
    private fun wipeRange(pt: Project.Pattern, k: String, a: Int, z: Int) {
        val st = pt.steps[k]
        if (st != null) for (j in a until minOf(z, st.size)) st[j] = false
        pt.notes[k]?.removeAll { it.s in a until z }
        pt.offs[k]?.removeAll { (it / Project.TICKS) in a until z }
        pt.acc[k]?.let { x -> for (j in a until minOf(z, x.size)) x[j] = 1.toByte() }
        pt.chance[k]?.let { x -> for (j in a until minOf(z, x.size)) x[j] = 100.toByte() }
        for (e in pt.locks.entries) if (e.key.startsWith("$k@")) for (j in a until minOf(z, e.value.size)) e.value[j] = Float.NaN
    }

    /** Every sound this loop has anything for. */
    private fun soundKeys(pt: Project.Pattern): Set<String> = pt.steps.keys + pt.notes.keys + pt.offs.keys

    /** A row's Clear, one bar: that sound's hits and notes in bar b only. One undo. */
    fun clearRowBar(pad: Int, b: Int) {
        val k = project.kit.getOrNull(pad).orEmpty()
        if (k.isEmpty()) return
        notes.trail("row ${pad + 1} clear bar ${b + 1}")
        edit { wipeRange(pat(), k, b * 16, b * 16 + 16) }
        sayUndo("Pad ${pad + 1} cleared from bar ${b + 1}.")
    }

    /** A row's Clear, the whole loop: that sound's hits and notes in every bar. One undo. */
    fun clearRowAll(pad: Int) {
        val k = project.kit.getOrNull(pad).orEmpty()
        if (k.isEmpty()) return
        val n = barCount()
        notes.trail("row ${pad + 1} clear all")
        edit { wipeRange(pat(), k, 0, pat().len) }
        sayUndo(if (n > 1) "Pad ${pad + 1} cleared from all $n bars." else "Row cleared.")
    }

    /** The top Clear bar: every sound's hits and notes in bar b of this loop. Moves (Auto) stay. One undo. */
    fun clearLoopBar(b: Int) {
        notes.trail("clear bar ${b + 1}")
        edit { val pt = pat(); for (k in soundKeys(pt)) wipeRange(pt, k, b * 16, b * 16 + 16) }
        sayUndo("Bar ${b + 1} of loop ${Project.LETTERS[project.cur]} cleared.")
    }

    /** The top Clear loop: every hit and note in this loop, all bars. Moves (Auto) stay. One undo. */
    fun clearLoopHits() {
        notes.trail("clear loop hits")
        edit { val pt = pat(); for (k in soundKeys(pt)) wipeRange(pt, k, 0, pt.len) }
        sayUndo("Hits and notes cleared from loop ${Project.LETTERS[project.cur]}.")
    }

    /** Does bar b have any hit or note at all (every sound)? */
    fun barUsed(b: Int): Boolean {
        val pt = project.pat()
        for (k in soundKeys(pt)) for (j in b * 16 until b * 16 + 16) if (pt.step(k, j) || pt.hasNoteAt(k, j) || pt.offsIn(k, j) > 0) return true
        return false
    }

    /** One sound's hits (steps, notes and off-grid hits) outside the bar being viewed: how many, and in which bars. */
    fun hiddenHits(k: String): Pair<Int, List<Int>> {
        val pt = project.pat()
        val vb = viewBar()
        var n = 0
        val bars = ArrayList<Int>()
        for (b in 0 until barCount()) {
            if (b == vb) continue
            var here = 0
            for (j in b * 16 until b * 16 + 16) {
                if (pt.step(k, j) || pt.hasNoteAt(k, j)) here++
                here += pt.offsIn(k, j)
            }
            if (here > 0) { n += here; bars.add(b) }
        }
        return n to bars
    }

    /* MM-P24: the octopus moves an octave */

    /** The Roll an octave up (+1) or down (-1), two octaves on screen, C1 to C6. */
    fun rollOctave(dir: Int) {
        val v = (rollLo + 12 * dir).coerceIn(Theory.ROLL_LO, Theory.ROLL_HI - 24)
        if (v == rollLo) { say(if (dir > 0) "The Roll is as high as it goes." else "The Roll is as low as it goes."); return }
        rollLo = v
        notes.trail("roll octave ${Theory.noteName(v)}")
    }

    /** The lowest and highest note a Padiano shows now (squares and rows, In key counted), for the octopus. */
    fun padianoSpan(pad: Int): Pair<Int, Int> {
        val base = padianoBase[pad] ?: 0
        if (chordMode.startsWith("set:")) return base to base + 12
        fun shows(p: Int) = !inKeyOnly || project.scale == "Chromatic" || Theory.inScale(p, project.scale, project.root)
        val one = (base until base + padianoN).count { shows(it) }
        if (one == 0) return base to base
        val want = one * padianoRows
        var n = base
        var got = 0
        var first = Int.MIN_VALUE
        var last = base
        while (got < want && n <= Theory.ROLL_HI) {
            if (shows(n)) { if (first == Int.MIN_VALUE) first = n; last = n; got++ }
            n++
        }
        return (if (first == Int.MIN_VALUE) base else first) to last
    }

    /** The Padiano an octave up (+1) or down (-1); says so when it is already at the end. */
    fun padianoOctave(pad: Int, dir: Int) {
        val base = padianoBase[pad] ?: 0
        if ((dir > 0 && base >= 24) || (dir < 0 && base <= -36)) { say(if (dir > 0) "The Padiano is as high as it goes." else "The Padiano is as low as it goes."); return }
        shiftPadiano(pad, 12 * dir)
        notes.trail("padiano ${pad + 1} octave ${if (dir > 0) "up" else "down"}")
    }

    /* MM-P25: one Notes / In key / Chords switch for the Padiano and the Roll */

    /**
     * "notes" (every key one note, all 12), "inkey" (one note a key, out-of-key keys and Roll rows hidden) or "chords"
     * (each key plays its chord). One setting, read from the two it rides on (chordMode and inKeyOnly), so the bottom
     * bar's Chords key and the key panel stay in step with it, and both are saved already.
     */
    val noteMode: String get() = if (chordMode != "off") "chords" else if (inKeyOnly) "inkey" else "notes"

    fun pickNoteMode(m: String) {
        notes.trail("note mode $m")
        when (m) {
            "notes", "inkey" -> {
                // leaving Chords remembers the chord set, so Chords comes back to it
                if (chordMode != "off") { lastChordMode = chordMode; prefs.edit().putString("chordLast", chordMode).apply(); pickChordMode("off") }
                if (inKeyOnly != (m == "inkey")) switchInKey(m == "inkey")
            }
            "chords" -> {
                if (inKeyOnly) switchInKey(false)
                if (!chordPlay) switchChordPlay(true)
                if (chordMode == "off") pickChordMode(if (lastChordMode == "off" || lastChordMode == "make") "triad" else lastChordMode)
            }
        }
        version++
    }

    // ---- Night Dec 7, stage 2 ----

    /**
     * MM-P16 (Dec 7): when HotKeys change, every loaded pad shows its washes for two seconds (counted once the Settings
     * sheet is closed, App.kt), so the new map is seen once. Then only the selected pad shows them again.
     */
    var washAll by mutableStateOf(false)

    /**
     * MM-P16: the edges of a control that swipe, each with the family of what the swipe opens, for its wash (Tagged.kt).
     * Replaces MM-P11's brass marks. The bottom bar's and the perform row's settings keys swipe up (Tools), Rec swipes
     * down (Automation, Record), the loop readout both ways (Transport). A pad shows its HotKeys only when it is the
     * selected pad and has a sound (or while washAll is on); empty pads never.
     */
    fun swipeWashFor(tag: String): Map<String, com.tideclock.messmachine.ui.Family> = when {
        tag in DOCK_FLICK -> if (opens(Feat.PERFORM) && sidewaysSliders()) mapOf("up" to com.tideclock.messmachine.ui.Family.Tools) else emptyMap()
        tag == "rec" -> mapOf("down" to com.tideclock.messmachine.ui.Family.Record, "left" to com.tideclock.messmachine.ui.Family.Record)
        // Dec 9 (MM-P38): the loop key swipes all four ways
        (tag == "loop-open" || tag == "loop-key") && !opens(Feat.LOOP_SWIPES) -> emptyMap()
        tag == "loop-open" || tag == "loop-key" -> com.tideclock.messmachine.ui.Family.Transport.let { f -> mapOf("up" to f, "down" to f, "left" to f, "right" to f) }
        tag == "synth-tile" -> padWash(synthTilePad, true)
        tag.startsWith("pad-") -> {
            // read here so the wash redraws when the pick, the bank or a pad's sound changes
            val bump = selV + version + bank
            val d = tag.substring(4).toIntOrNull()
            if (d == null || bump < 0) emptyMap() else {
                val pad = bank * Project.BANK + d
                emptyPads.marks(pad) ?: padWash(pad, washAll || pad == project.sel)
            }
        }
        else -> com.tideclock.messmachine.ui.keyMarks(this, tag)
    }

    private fun padWash(pad: Int, show: Boolean): Map<String, com.tideclock.messmachine.ui.Family> {
        if (!show || project.kit.getOrNull(pad).isNullOrEmpty()) return emptyMap()
        val out = LinkedHashMap<String, com.tideclock.messmachine.ui.Family>(4)
        for (d in WASH_DIRS) if (swipeDoes(d)) swipeFamily(swipe[d] ?: "off")?.let { out[d] = it }
        return out
    }

    /** The family of what a HotKeys action opens: Sample lime, FX teal, Padiano pink; the Edit tray, FannyPack and Mute bone. */
    fun swipeFamily(act: String): com.tideclock.messmachine.ui.Family? = when (act) {
        "sample" -> com.tideclock.messmachine.ui.Family.Source
        "fx" -> com.tideclock.messmachine.ui.Family.Shape
        "padiano" -> com.tideclock.messmachine.ui.Family.Play
        "edit", "pack", "mute" -> com.tideclock.messmachine.ui.Family.Tools
        else -> null
    }
    private val WASH_DIRS = listOf("up", "down", "left", "right")

    // ---- Night Dec 7, stage 4 ----

    /*
     * MM-P19: short names. Pads, the pad readouts, the Synth page and the Mixer show a sound's short name; the sound
     * picker and the Sample sheet keep the full one. Yours (from the pad menu) is saved in the mess ("shorts"), else the
     * library's hand-picked one, else your own recordings' title without filler words and pad numbers.
     */
    fun shortOf(key: String?): String {
        if (key.isNullOrEmpty()) return ""
        val own = project.shorts[key]
        if (!own.isNullOrEmpty()) return own
        return lib.shortOf(key)
    }
    /** The sound key whose short name is being typed (the pad menu's Short name), or null. */
    var shortFor by mutableStateOf<String?>(null)
    fun renameShort(key: String, name: String) {
        val n = name.trim().take(24)
        shortFor = null
        if (key.isEmpty()) return
        val base = lib.shortOf(key)
        edit {
            shorts.remove(key)
            if (n.isNotEmpty() && n != base) shorts[key] = n
        }
        say(if (n.isEmpty() || n == base) "Short name back to $base." else "Pads call it $n now.")
    }

    /* MM-P26: the Perform tab's two sides: 0 Master (the throws, the Mud filter, Automation), 1 Pad (one pad's XY and FX). */
    var performSide by mutableIntStateOf(0)
    fun pickPerformSide(s: Int) { performSide = s.coerceIn(0, 1); notes.trail("perform side ${if (performSide == 0) "master" else "pad"}") }

    /*
     * MM-P32: the scratch synth as pad 65. It stays off the pad grid and out of project.sel (the Synth page and To pad
     * read sel); the Roll and the Perform tab's Pad side can show it instead of the picked pad. Plain fields with a selV
     * bump, so selectPad can clear them however early it runs.
     */
    var rollScratch: Boolean = false
        set(v) { field = v; selV++ }
    var perfScratch: Boolean = false
        set(v) { field = v; selV++ }
    fun rollPad(): Int = if (rollScratch) Project.SCRATCH else project.sel
    fun rollKey(): String = project.kit.getOrElse(rollPad()) { "" }
    fun performPad(): Int = if (perfScratch) Project.SCRATCH else project.sel
    fun pickRollPad(pad: Int) {
        if (pad == Project.SCRATCH) { ensureScratchNow(); rollScratch = true; notes.trail("roll scratch synth") }
        else { selectPad(pad, true); bank = pad / Project.BANK }
    }
    /** Hold a key in the Perform tab's pad row: that pad (or the scratch synth) is the one on the Pad side. */
    fun pickPerformPad(pad: Int) {
        if (pad == Project.SCRATCH) { ensureScratchNow(); perfScratch = true }
        else if (pad in 0 until Project.NPADS && project.kit[pad].isNotEmpty()) selectPad(pad, false)
        else return
        performSide = 1
        notes.trail("perform pad ${if (pad == Project.SCRATCH) "scratch" else "${pad + 1}"}")
    }
    private fun ensureScratchNow() { if (project.kit[Project.SCRATCH].isEmpty()) rebuild() }
    /** The pads the scratch synth is counted with: the four banks' loaded pads plus slot 64. */
    fun scratchKey(): String = project.kit[Project.SCRATCH]

    /** A tap on the Perform tab's pad row plays the pad without picking it (ids 6000 + pad, clear of the grid's). */
    fun perfRowDown(pad: Int) {
        val k = project.kit.getOrElse(pad) { "" }
        if (k.isEmpty()) return
        notes.trail("perform row ${if (pad == Project.SCRATCH) "scratch" else "${pad + 1}"}")
        project.dropKeep?.let { keep -> if (keep.add(k)) rebuild() }
        engine.down(6000 + pad, pad, intArrayOf(0), false, false, -1f)
    }
    fun perfRowUp(pad: Int) { engine.up(6000 + pad) }

    /* MM-P33: pull bars on sheets. Each sheet snaps to 0 a one-line strip, 1 half height, 2 full, and remembers it. */
    private var sheetSizes: HashMap<String, Int>? = null
    var sheetV by mutableIntStateOf(0)
    fun sheetSize(id: String): Int {
        val m = sheetSizes ?: HashMap<String, Int>().also { sheetSizes = it }
        return m.getOrPut(id) { prefs.getInt("sheet-$id", 1).coerceIn(0, 2) }
    }
    fun pickSheetSize(id: String, size: Int) {
        val v = size.coerceIn(0, 2)
        val m = sheetSizes ?: HashMap<String, Int>().also { sheetSizes = it }
        m[id] = v
        sheetV++
        prefs.edit().putInt("sheet-$id", v).apply()
        notes.trail("sheet $id ${listOf("strip", "half", "full")[v]}")
    }

    // ---- Night Dec 7, stage 1 ----

    /**
     * The return-to-play key (home-play, decided Dec 5, reaffirmed Dec 7): one tap closes everything that is open and
     * lands on the Play surface. It closes every panel, sheet, tray and menu (the same layers Back closes one at a time),
     * the perform row, the MIDI map, the loop strip, the step sheet and strip, Moves, the key panel, the set maker, the
     * pad and loop menus, the throws panel, What the FAQ, and every full sheet. It keeps the Padiano, playback, Rec,
     * whichever Play view was showing, and a running lesson. Locked, it does nothing.
     */
    fun homeToPlay() {
        if (locked) return
        menuArmed = false
        tray = null
        padMenu = -1
        slotMenu = -1
        barMenu = -1
        stepSheet = null
        stepStrip = -1
        stepPick = -1
        movesOpen = false
        if (midiMapOn) switchMidiMap(false)
        setDraft = null
        if (keysBarOpen) switchKeysBar(false)
        jam.stop("Bail")
        loopStripOpen = false
        songOpen = false
        if (performOpen) switchPerform(false)
        dockMoreOpen = false
        showFx = false
        if (faqOn) switchFaq(false)
        overlay = null
        openPlay()
        notes.trail("home to play")
    }

    /** MM-P18: the ladybug on the Menu key (and a swipe down on Menu) does what the old NOTE key did. */
    fun ladybugTap() {
        if (locked && quickText == null) return
        bugTap()
    }

    /** MM-P34: the names the Padiano's chord slots draw, slot by slot (empty with no chord set on). */
    fun padianoChordNames(): List<String> = (0 until Theory.setSize(chordMode)).map { Theory.slotName(chordMode, it, project.root) }

    /**
     * MM-P34 (Dec 7, Tyler: "chords aren't always changing ... it'll just show the same ones in the piano"): after the
     * root, the scale or the chord type changes, the key readout stops showing the last chord played (it kept it until
     * the next key, so a change looked like nothing), smooth voicing starts fresh, and a chord set that no longer fits
     * the new scale gives way to one that does (a set is twelve fixed chords: kept on, it showed and played the same
     * chords in every scale, some of them out of key). The set picked is the first built-in one written in the new
     * scale, else any set that fits it, else Triads, which follow every scale.
     */
    fun keyChanged(scaleMoved: Boolean) {
        lastChord = ""
        lastVoiced.clear()
        if (scaleMoved && chordMode.startsWith("set:")) {
            val set = Theory.CHORDSETS[chordMode.substring(4)]
            if (set != null && !Theory.setFits(set, project.scale)) {
                val home = Theory.CHORDSETS.values.firstOrNull { it.name in Theory.BUILT_IN && it.home == project.scale }
                    ?: Theory.CHORDSETS.values.firstOrNull { Theory.setFits(it, project.scale) }
                val to = if (home != null) "set:" + home.name else "triad"
                chordMode = to
                prefs.edit().putString("chord", to).apply()
                notes.trail("chords " + to + " (scale " + project.scale + ")")
                say(set.name + " has chords outside " + Theory.NN[project.root] + " " + project.scale.lowercase() + ", so the chords moved to " + com.tideclock.messmachine.ui.chordName(to) + ".")
            }
        }
        version++
    }

    /** MM-P29: the one line the Sample sheet shows after Re-pitch ("Heard A3, sure"), or null before it listened. */
    fun repitchLine(key: String): String? = if (!pitchFound.containsKey(key)) null else com.tideclock.messmachine.engine.AutoPitch.heardLine(pitchFound[key])

    /** MM-P29: the sound a note was started from on the Sample sheet, so the note carries its name and Re-pitch line. */
    var sampleNoteKey: String? = null

    /** MM-P29: a note from the Sample sheet's ladybug: a quick note (or the note box) that carries the sound and its line. */
    fun noteFromSample(key: String) {
        sampleNoteKey = key
        bugTap()
        // a quick note took the line into its details as it started (noteDetails, with this sheet open); the note box
        // keeps the key until it closes
        if (quickText != null) sampleNoteKey = null
    }

    /** The line a note from the Sample sheet carries: the sound's name and what Re-pitch heard. Empty elsewhere. */
    fun sampleNoteLine(): String {
        val k = (overlay as? Overlay.Doctor)?.key ?: sampleNoteKey?.takeIf { overlay == Overlay.Notes || quickText != null } ?: return ""
        return "**Sample:** " + lib.titleOf(k) + " (" + k + "), re-pitch: " + (repitchLine(k) ?: "not run") + "\n"
    }

    // ---- Dec 13: Sound Cards (MM-P77 measures, MM-P76 shows) ----

    /** Cards measured so far, by sound key. Filled on the worker, read by the Card Shelf. */
    val cards = androidx.compose.runtime.mutableStateMapOf<String, com.tideclock.messmachine.engine.SoundCards.Card>()
    private val cardsPending = HashSet<String>()

    /**
     * The card for a sound, or null while it is being measured (it is measured once, off the screen thread, and kept).
     * Synth pads and empty pads have none.
     */
    fun cardFor(key: String?): com.tideclock.messmachine.engine.SoundCards.Card? {
        if (key.isNullOrEmpty() || Project.isSynth(key)) return null
        cards[key]?.let { return it }
        if (cardsPending.add(key)) worker.execute {
            val c = try { (lib.get(key) ?: lib.load(key))?.let { com.tideclock.messmachine.engine.SoundCards.of(it) } } catch (_: Exception) { null }
            main.post { cardsPending.remove(key); if (c != null) cards[key] = c }
        }
        return null
    }

    /**
     * MM-P97 (Dec 16): a sound's fingerprint, its length (s) and where its energy sits (Hz). Bundled sounds carry it in
     * library.json; your own are measured with their card. Null for synths, empty pads and until measured.
     */
    fun printOf(key: String?): Pair<Double, Double>? {
        if (key.isNullOrEmpty() || Project.isSynth(key)) return null
        lib.sound(key)?.let { if (it.len > 0) return it.len to it.cen }
        return cardFor(key)?.let { if (it.seconds > 0) it.seconds to it.centroid else null }
    }

    /** MM-P76: the Card Shelf under the pads on Play. Settings can turn it off; on to start. */
    var cardShelf by mutableStateOf(prefs.getBoolean("card-shelf", true))
        private set
    fun switchCardShelf(v: Boolean) { cardShelf = v; prefs.edit().putBoolean("card-shelf", v).apply(); notes.trail("card shelf $v") }

    /** The card on the shelf shows its front (the creature) or its back (the sound picture). */
    var cardBack by mutableStateOf(false)
    fun flipCard() { cardBack = !cardBack; notes.trail("card flipped ${if (cardBack) "back" else "front"}") }

    // ---- Dec 13: Hunt mode (MM-P78) ----

    /** In Hunt, whether a tool is open yet. Always true in Full mode. */
    fun huntAllows(g: Hunt.Gate): Boolean = !huntMode || career.level >= g.level

    /**
     * The lock switch every Hunt lock goes through. Full mode: never locked. Hunt: locked until your level reaches the
     * tool; a locked tap says which level opens it, and does nothing else.
     */
    fun huntLocked(g: Hunt.Gate): Boolean {
        if (huntAllows(g)) return false
        say("${g.title} opens at aRPGio level ${g.level}. You are level ${career.level}: win battles and hunt sounds to level up.")
        notes.trail("hunt locked ${g.name}")
        return true
    }

    /** A new career's mess: the four starter sounds on pads 1 to 4, one empty bar. */
    private fun huntStarter(): Project {
        val kit = Hunt.Career.STARTER.joinToString(",") { "\"" + it + "\"" }
        return Project.fromJson("{\"kit\":[$kit],\"pats\":[{\"steps\":{}}]}", lib::has).project
    }

    private fun saveCareer() {
        val json = career.toJson(); careerV++
        worker.execute { try { File(filesDir, "hunt").mkdirs(); writeSafe(careerFile, json) } catch (_: Exception) {} }
    }

    /**
     * Settings, Mode: Full or Hunt, any time. Playback stops, the open mess saves where it belongs, then the other
     * mode's working mess opens. Full mode's messes and settings are never touched by Hunt.
     */
    fun switchMode(hunt: Boolean) {
        if (hunt == huntMode || tut != null) return
        if (playing) stop()
        saveNow()
        prefs.edit().putString(if (huntMode) "fileId-hunt" else "fileId-full", fileId).apply()
        huntMode = hunt
        prefs.edit().putString("mode", if (hunt) "hunt" else "full").apply()
        keyboards.clear(); showFx = false; holdOn = false; mixerOn = false
        if (tab != Tab.Pads && tab != Tab.Sounds && tab != Tab.Steps) tabState.value = Tab.Pads
        replaceProject(loadCurrent(), prefs.getString(if (hunt) "fileId-hunt" else "fileId-full", null))
        notes.trail("mode ${if (hunt) "hunt" else "full"}")
        say(if (hunt) "aRPGio mode, level ${career.level}. Your Full mode messes wait where you left them."
            else "Full mode: everything is open. Your aRPGio career waits where you left it.")
        careerV++
    }

    /* ---------------- MM-P67 Kids mode and MM-P69 the voice pad ---------------- */

    /** The voice take kept for the voice pad (a Workbench key, kind "kid"), or empty. It never leaves the phone. */
    fun kidsVoiceKey(): String = prefs.getString("kidsVoice", "") ?: ""

    /** Turn Kids mode on (Settings) or off (only after the grown-up sum). Its mess lives under kids/, apart from yours. */
    fun switchKids(on: Boolean) {
        if (on == kidsMode) return
        // MM-P103: leaving while the kids' lesson runs ends the lesson first (its practice mess goes, the kids' comes back)
        if (tut != null) { if (kidsMode && tut?.id?.startsWith("kids") == true) endTutorial(false) else return }
        if (on && huntMode) { say("Kids mode starts from Full mode. Switch Mode to Full first."); return }
        if (playing) stop()
        if (micOn) stopAnyTake()
        kidsPlus.leave()
        syncClose()
        saveNow()
        if (on) prefs.edit().putString("fileId-full", fileId).apply()
        kidsMode = on
        prefs.edit().putBoolean("kidsMode", on).apply()
        File(filesDir, "kids").mkdirs()
        keyboards.clear(); showFx = false; holdOn = false; mixerOn = false; keysMode = false; stepMode = false
        overlay = null; tray = null; padMenu = -1; loopStripOpen = false; performOpen = false; keysBarOpen = false
        if (on) { if (chordMode != "off") pickChordMode("off"); kidsRecEnd = 0L }
        // MM-P103: Repeat starts off in Kids mode, and the grown-up Repeat comes back as it was on the way out
        // Dec 16 (critical review CR-17): the whole grown-up Repeat (style, pattern, arp) is kept on the phone on the way
        // in, so a restart in Kids mode still brings it back on the way out
        if (on) { prefs.edit().putString("kidsLive0", live.wire()).apply(); if (live.nr) setLive { nr = false } }
        else {
            val w = prefs.getString("kidsLive0", "") ?: ""
            val b = Engine.Live.fromWire(w)
            if (w.isNotEmpty()) setLive { nr = b.nr; nrRate = b.nrRate; arp = b.arp; nrStyle = b.nrStyle; nrPat = b.nrPat }
        }
        tabState.value = Tab.Pads
        replaceProject(loadCurrent(), if (on) null else prefs.getString("fileId-full", null))
        bank = 0
        notes.trail("kids ${if (on) "on" else "off"}")
        if (!on) say("Back to Mess Machine. The kids' mess waits for next time.")
    }

    /** Leave and clear (after the sum): the kids' mess and the voice take are deleted from the phone. */
    fun clearKids() {
        if (kidsMode) switchKids(false)
        val v = kidsVoiceKey()
        try { wipe(File(filesDir, "kids")) } catch (_: Exception) {}
        for (b in bench.items.filter { it.kind == "kid" }.toList()) try { bench.remove(bench.keyOf(b)) } catch (_: Exception) {}
        if (v.isNotEmpty() && bench.item(v) != null) try { bench.remove(v) } catch (_: Exception) {}
        prefs.edit().putString("kidsVoice", "").apply()
        kidsPlus.clear()
        notes.trail("kids cleared")
        say("Kids mode cleared: the kids' loops and the voice are gone from this phone.")
    }

    private fun wipe(f: File) { f.listFiles()?.forEach { wipe(it) }; f.delete() }

    /** A jar: its eight sounds are their own bank, so a loop made with another jar keeps playing. */
    fun kidsJar(j: Int) { if (kidsMode && j in Kids.JARS.indices) { bank = j; kidsPlus.view = j; kidsPlus.creatureOpen = false; notes.trail("kids jar ${Kids.JARS[j].first}") } }

    /** Snail, bunny or cheetah. */
    fun kidsSpeed(i: Int) { Kids.SPEEDS.getOrNull(i)?.let { setBpm(it.second); notes.trail("kids speed ${it.first}") } }

    /** When the 4-bar take ends (device millis), 0 when none runs. */
    var kidsRecEnd by mutableLongStateOf(0L)
        private set

    /** The big red key: plays from the top and records four bars of taps, then stops recording by itself. */
    fun kidsRecord() {
        if (kidsRecEnd > 0L) { kidsRecEnd = 0L; setLive { rec = false }; return }
        setLive { rec = true }
        if (!playing) { follow = true; undoSessionStart(); engine.play(0); playing = true }
        kidsRecEnd = device.nowMillis() + 4L * 4L * 60_000L / project.bpm.coerceAtLeast(60)
        notes.trail("kids record")
    }

    /** Called with every frame: the 4-bar take ends on time. */
    private fun kidsTick() {
        if (kidsRecEnd > 0L && (device.nowMillis() >= kidsRecEnd || !playing)) { kidsRecEnd = 0L; setLive { rec = false } }
    }

    /** The stoplight: green plays, red stops. */
    fun kidsPlayStop() { if (playing) { stop(); if (kidsRecEnd > 0L) { kidsRecEnd = 0L; setLive { rec = false } } } else togglePlay() }

    /** A kid pad (0 to 7) on the jar showing. */
    fun kidsPadDown(i: Int) { val j = kidsPlus.view; bank = if (j in Kids.JARS.indices) j else 0; padDown(i) }
    fun kidsPadUp(i: Int) = padUp(i)

    /** The eight Padiano keys: a pentatonic scale on the creature dropped on it (MM-P124), so no note sounds wrong. */
    fun kidsKeyDown(i: Int) { Kids.KEY_NOTES.getOrNull(i)?.let { pianoDown(kidsPlus.pressKey(i), it) } }
    fun kidsKeyUp(i: Int) { Kids.KEY_NOTES.getOrNull(i)?.let { pianoUp(kidsPlus.letKey(i), it) } }

    /* MM-P103 (Tyler's go, Dec 15): simple chords, Repeat and a lesson of their own for Kids mode */

    /** The Padiano shows four big chord keys (C, F, G, A minor) instead of eight notes. */
    var kidsChords by mutableStateOf(prefs.getBoolean("kidsChords", false))
        private set
    fun kidsChordsSwitch() { kidsChords = !kidsChords; prefs.edit().putBoolean("kidsChords", kidsChords).apply(); notes.trail("kids chords ${if (kidsChords) "on" else "off"}") }
    /** Chord keys pressed since the app started (the lesson watches it). */
    var kidsChordTaps = 0
        private set
    /** A chord key: its three notes go down together on the keys sound, recorded like any other notes. */
    fun kidsChordDown(i: Int) {
        val c = Kids.CHORDS.getOrNull(i) ?: return
        val pad = kidsPlus.pressKey(100 + i)
        if (project.kit[pad].isEmpty()) return
        kidsChordTaps++
        notes.trail("kids chord ${c.first}")
        melodicDown(pianoId(pad, 60 + i), pad, c.second)
    }
    fun kidsChordUp(i: Int) = melodicUp(pianoId(kidsPlus.letKey(100 + i), 60 + i))

    /** MM-P127: a song from the kids' shelf becomes the kids' mess on the board. */
    fun kidsLoad(json: String) { if (kidsMode) replaceProject(Project.fromJson(json, lib::has).project, null) }

    /** The grown-up Repeat, put back when Kids mode closes. */
    /** The Repeat key: 0 off, 1 eighths, 2 sixteenths. */
    val kidsRepeat: Int get() = if (!live.nr) 0 else if (live.nrRate <= 1.0) 2 else 1
    /** Each tap: off, then eighths, then sixteenths, then off. While it is on, a held creature or key plays over and over. */
    fun kidsRepeatNext() {
        when (kidsRepeat) {
            0 -> setLive { nr = true; nrRate = 2.0; arp = "rep"; nrStyle = "cut"; nrPat = "" }
            1 -> setLive { nrRate = 1.0 }
            else -> setLive { nr = false; nrRate = 2.0 }
        }
        notes.trail("kids repeat $kidsRepeat")
    }

    /** The lesson ran once already (it opens by itself the first time Kids mode shows). */
    val kidsLessonSeen: Boolean get() = prefs.getBoolean("kidsLessonSeen", false)
    fun startKidsLesson() {
        if (!kidsMode || tut != null) return
        prefs.edit().putBoolean("kidsLessonSeen", true).apply()
        startTutorial(Tutorials.kids)
    }
    /** The lesson's practice mess: a fresh kids' mess (with the voice), not the grown-up starter. */
    fun kidsLessonSetup() {
        // Dec 16 (critical review CR-4): the lesson runs on the kids' own mess, and what it makes stays
        replaceProjectQuiet(Project.fromJson(tutBackup ?: Kids.starterJson(kidsVoiceKey()), lib::has).project)
    }

    /** True while the voice pad records. */
    val kidsVoiceRecording get() = micOn && micPad == Kids.VOICE_PAD

    /** The voice pad, tapped: play the voice (or say how to make one). */
    fun kidsVoiceTap() {
        if (project.kit.getOrNull(Kids.VOICE_PAD).isNullOrEmpty()) { say("Hold the microphone to record your voice."); return }
        engine.down(4100, Kids.VOICE_PAD, intArrayOf(0), false, false, -1f)
        main.postDelayed({ engine.up(4100) }, 60)
    }

    /** The voice pad, held: record a few seconds (it stops on its own after four). Kept on this phone only. */
    fun kidsVoiceHold() {
        if (micOn) return
        if (!device.hasMicPermission()) { askMicFor = Kids.VOICE_PAD; return }
        recordToPad(Kids.VOICE_PAD)
    }
    fun kidsVoiceLetGo() { if (kidsVoiceRecording) bench.stopMic() }

    /** In Hunt, the sounds you may put on pads: the ones you own. Full mode: all of them. */
    fun huntOwns(key: String): Boolean = !huntMode || key in career.owned || Project.isSynth(key)

    /** FX vials a pad's card may use in Hunt: one per socket its card has grown, none before FX opens (level 3). */
    fun huntVials(pad: Int): Int {
        if (!huntMode) return Int.MAX_VALUE
        if (!huntAllows(Hunt.Gate.FX)) return 0
        val k = project.kit.getOrNull(pad).orEmpty()
        return Hunt.sockets(career.cardLevelOf(k))
    }

    /** A mic take made in Hunt is a capture: it becomes one of your cards, and you get XP. */
    private fun huntCapture(key: String) {
        if (!huntMode) return
        if (career.own(key)) {
            career.captures++
            val before = career.level
            career.xp += Hunt.XP_CAPTURE
            saveCareer()
            val c = cardFor(key)
            val what = if (c != null) "a ${c.rarity.lowercase()} ${c.element.title} creature" else "a new creature"
            main.postDelayed({ say("Captured $what! +${Hunt.XP_CAPTURE} XP." + levelUpLine(before)) }, 1200)
        }
    }

    private fun levelUpLine(before: Int): String {
        val now = career.level
        if (now <= before) return ""
        val opened = Hunt.Gate.entries.filter { it.level in (before + 1)..now }.joinToString(", ") { it.title }
        val tools = Hunt.Tool.entries.filter { it.gate.level in (before + 1)..now }.joinToString(", ") { it.title }
        return " Level $now!" + (if (opened.isNotEmpty()) " Open now: $opened." else "") + (if (tools.isNotEmpty()) " New tool card: $tools." else "")
    }

    /** The tool card you bring into mimic battles (Dec 14, Tyler's utility cards), saved; null brings none. */
    var huntTool by mutableStateOf(Hunt.Tool.entries.firstOrNull { it.name == prefs.getString("hunt-tool", "") })
        private set

    /** Picks the tool card for battles; a tap on the one you bring puts it back. A card above your level says when it comes. */
    fun pickHuntTool(t: Hunt.Tool?) {
        if (t != null && career.level < t.gate.level) { say("${t.title} is a tool card you get at aRPGio level ${t.gate.level}. ${t.does}"); return }
        huntTool = if (huntTool == t) null else t
        prefs.edit().putString("hunt-tool", huntTool?.name ?: "").apply()
        notes.trail("hunt tool ${huntTool?.name}")
        huntTool?.let { say("Bringing ${it.title}: ${it.does}") }
    }

    /** The tool a battle uses: the one you picked, when your level still has it. */
    fun battleTool(): Hunt.Tool? = huntTool?.takeIf { career.level >= it.gate.level }

    /**
     * A mimic battle ended: [score] 0 to 100 against [keeper] with the four cards on [team]. A win gives XP, a seal
     * from the keeper (the next keeper opens) and one of its jar's sounds as a new card; a loss still gives some XP.
     * Each card that played gains XP. Returns the line to show.
     */
    fun huntBattleDone(keeper: Int, score: Int, team: List<String>): String {
        val k = Hunt.KEEPERS[keeper]
        val won = score >= Hunt.WIN_AT
        val before = career.level
        career.xp += if (won) Hunt.XP_WIN else Hunt.XP_LOSS
        if (won) career.wins++ else career.losses++
        for (t in team.distinct()) if (t.isNotEmpty()) career.cardXp[t] = (career.cardXp[t] ?: 0) + Hunt.CARD_XP_BATTLE
        var prize = ""
        if (won) {
            career.beaten.add(k.cab)
            val pool = lib.inCab(k.cab).map { it.key }.filter { it !in career.owned }
            if (pool.isNotEmpty()) {
                val pick = pool[(score * 7 + career.wins * 13 + keeper) % pool.size]
                career.own(pick); prize = " You won ${lib.titleOf(pick)}."
            }
        }
        saveCareer()
        notes.trail("hunt battle ${k.cab} $score ${if (won) "won" else "lost"}")
        return (if (won) "${k.name}: \"${k.lo}\" You win, $score out of 100." else "${k.name} wins, $score out of 100. ${Hunt.WIN_AT} wins.") +
            " +${if (won) Hunt.XP_WIN else Hunt.XP_LOSS} XP." + prize + levelUpLine(before)
    }

    // ---- Dec 14: the Hunt screen (MM-P81), aRPGio's capture screen ----

    /** The Hunt screen is open inside the aRPGio sheet. */
    var huntScreen by mutableStateOf(false)
    /** Live spectrogram columns while the mic listens, newest last (at most 96). */
    val huntCols = androidx.compose.runtime.mutableStateListOf<FloatArray>()
    var huntListening by mutableStateOf(false)
        private set
    /** The take on the Hunt screen, before you keep or toss it. */
    var huntTake by mutableStateOf<Sample?>(null)
        private set
    /** The part of the take you isolate, in Hz: a high pass at [huntLo], a low pass at [huntHi]. */
    var huntLo by mutableStateOf(20.0)
        private set
    var huntHi by mutableStateOf(20000.0)
        private set
    /** The card the isolated take makes, or null while it is measured. */
    var huntCard by mutableStateOf<com.tideclock.messmachine.engine.SoundCards.Card?>(null)
        private set
    private var huntGen = 0

    /** Listen or stop: the mic records a take (up to 30 s) while the spectrogram rolls; stopping brings the take in. */
    fun huntListen() {
        if (huntListening) { bench.stopMic(); return }
        if (micOn) { say(micBusy(micHolder())); return }
        if (!device.hasMicPermission()) { askMicFor = MIC_FOR_HUNT; return }
        if (mouthOn) switchMouth(false)
        vocal.yieldMic()
        huntCols.clear(); huntTake = null; huntCard = null
        huntListening = true
        notes.trail("hunt listen")
        val rate = 44100
        val ring = FloatArray(2048); var filled = 0
        bench.listen { chunk ->
            // keep the newest 2048 samples, then post one column for the picture
            if (chunk.size >= ring.size) chunk.copyInto(ring, 0, chunk.size - ring.size)
            else { ring.copyInto(ring, 0, chunk.size); chunk.copyInto(ring, ring.size - chunk.size); }
            filled += chunk.size
            val col = com.tideclock.messmachine.engine.SoundCards.column(ring, rate)
            main.post { huntCols.add(col); while (huntCols.size > 96) huntCols.removeAt(0) }
        }
        bench.startMic(true) { take -> main.post { bench.listen(null); huntListening = false; huntTakeArrived(take) } }
    }

    /** A take reached the Hunt screen (the mic, or a test): the band opens wide and its card is measured. */
    fun huntTakeArrived(take: Sample?) {
        if (take == null || take.data.isEmpty()) { say("Nothing came through the mic."); return }
        huntTake = take
        huntLo = 20.0; huntHi = take.rate / 2.0
        notes.trail("hunt take ${fmt(take.seconds(), 1)} s")
        huntMeasure()
    }

    /**
     * Move the isolated band. Each edge opens with your level: the low pass (the top edge) at the level that opens
     * Hunt: the low pass, the high pass (the bottom edge) later, and dragging the whole band (the band pass) last.
     */
    fun huntBand(lo: Double, hi: Double, wholeBand: Boolean = false) {
        val take = huntTake ?: return
        val nyq = take.rate / 2.0
        var l = lo.coerceIn(20.0, nyq); var h = hi.coerceIn(20.0, nyq)
        if (wholeBand) { if (huntLocked(Hunt.Gate.HUNT_BAND)) return }
        else {
            if (h != huntHi && huntLocked(Hunt.Gate.HUNT_LOW)) h = huntHi
            if (l != huntLo && huntLocked(Hunt.Gate.HUNT_HIGH)) l = huntLo
        }
        if (h < l * 1.25) return
        if (l == huntLo && h == huntHi) return
        huntLo = l; huntHi = h
        huntMeasure()
    }

    private fun huntMeasure() {
        val take = huntTake ?: return
        val g = ++huntGen; val lo = huntLo; val hi = huntHi
        huntCard = null
        worker.execute {
            val c = try { com.tideclock.messmachine.engine.SoundCards.of(com.tideclock.messmachine.engine.SoundCards.isolate(take, lo, hi)) } catch (_: Exception) { null }
            main.post { if (g == huntGen) huntCard = c }
        }
    }

    /** Hear the isolated take. */
    fun huntHear() {
        val take = huntTake ?: return
        val iso = com.tideclock.messmachine.engine.SoundCards.isolate(take, huntLo, huntHi)
        engine.preview(iso, SoundEdit(), 0)
    }

    /** Toss the take and listen again. */
    fun huntToss() { huntTake = null; huntCard = null; huntCols.clear(); notes.trail("hunt toss") }

    /**
     * Keep it: the isolated take is saved to your Workbench, becomes one of your cards (in aRPGio mode, with the XP a
     * capture gives) and the Hunt screen clears for the next one.
     */
    /**
     * Dec 16 (MM-P104): Clean a sound's steady room noise (hiss, hum, fan). The cleaned copy goes to Your Workbench and
     * onto every pad that held the sound, so Undo brings the old one back; the original stays in the Workbench too.
     */
    /**
     * MM-P237 (Tyler, Dec 28): Pull apart, one key on the sample sheet that replaced Take the drums out and Take the bass
     * out (MM-ST2, Dec 27; same model, same download). The card picks parts (Split.PARTS indexes: 0 drums, 1 bass,
     * 2 everything else, 3 vocals), each as a Loop, a Sample or Both, and The rest (everything not picked, as one loop).
     * Go makes one pad per output on free pads and says how long it took. Drums as a Sample offers the 4 best hits
     * (pullHits) to keep. The splitter's model is a one-time download: the first Go says how big it is, a second Go within
     * 15 seconds starts it.
     */
    val splitter: com.tideclock.messmachine.platform.Splitter? get() { if (!splitterSet) { splitterV = try { plat.splitter() } catch (_: Throwable) { null }; splitterSet = true }; return splitterV }
    private var splitterV: com.tideclock.messmachine.platform.Splitter? = null
    private var splitterSet = false
    /** the big test's stand-in network (the phone's comes from the Platform) */
    fun useSplitter(sp: com.tideclock.messmachine.platform.Splitter?) { splitterV = sp; splitterSet = true }
    private var splitAskAt = 0L
    var splitLast by mutableStateOf("")
        private set
    /** Pull apart's ways for one part */
    enum class PullWay { LOOP, SAMPLE, BOTH }
    /** the drum hits a pull offered, waiting for Keep: (Workbench key, kick / snare / hat / hit) */
    var pullHits by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set

    fun pullApart(key: String, ways: Map<Int, PullWay>, rest: Boolean, after: (List<String>) -> Unit = {}) {
        val sp = splitter ?: run { say("Pull apart needs the phone app."); return }
        if (busy != null) { say("One moment: still busy with the last job."); return }
        val picked = ways.keys.sorted()
        val wantRest = rest && picked.size < com.tideclock.messmachine.engine.Split.PARTS.size
        if (picked.isEmpty() && !wantRest) { say("Pick a part to pull out first."); return }
        if (!sp.ready) {
            val now = device.uptimeMillis()
            if (now - splitAskAt > 15_000) {
                splitAskAt = now
                val wifi = try { device.unmeteredNetwork() } catch (_: Exception) { true }
                say("Pull apart needs a one-time ${sp.downloadMb} MB download." + (if (wifi) "" else " You are not on Wi-Fi.") + " Tap Go again to download it.")
                return
            }
            splitAskAt = 0L
            busy = "Downloading the part splitter…"; notes.trail("split download")
            worker.execute {
                val err = try { sp.download { f -> main.post { busy = "Downloading the part splitter… ${(f * 100).roundToInt()}%" } } } catch (e: Throwable) { e.message ?: "it stopped" }
                main.post { busy = null; if (err != null) say("The download did not finish: $err.") else { notes.trail("split model in"); pullApart(key, ways, rest, after) } }
            }
            return
        }
        val title = lib.titleOf(key).ifEmpty { "Sound" }
        fun name(p: Int) = when (p) { 0 -> "drums"; 1 -> "bass"; 2 -> "everything else"; else -> "vocals" }
        pullHits = emptyList()
        busy = "Pulling it apart…"; notes.trail("pull apart $title: ${picked.joinToString(" ") { "${name(it)}=${ways[it]!!.name.lowercase()}" }}${if (wantRest) " +rest" else ""}")
        worker.execute {
            var err = ""; val keys = ArrayList<String>(); val notesToFind = ArrayList<String>(); val hits = ArrayList<Pair<String, String>>()
            var secs = 0.0; var len = 0.0
            try {
                val src = lib.load(key) ?: throw IllegalStateException("that sound could not be read")
                len = src.data.size.toDouble() / src.rate
                if (len < 1.0) throw IllegalStateException("the sound is under a second long")
                if (len > 120.0) throw IllegalStateException("the sound is over two minutes long")
                val PA = com.tideclock.messmachine.engine.PullApart
                val R = com.tideclock.messmachine.engine.Split.RATE
                fun resample(x: FloatArray, from: Int, to: Int): FloatArray = if (from == to) x else FloatArray((x.size.toLong() * to / from).toInt()) { k -> val t = k * from.toDouble() / to; val j = t.toInt(); val f = (t - j).toFloat(); val a = x[minOf(j, x.size - 1)]; a + (x[minOf(j + 1, x.size - 1)] - a) * f }
                val x = resample(src.data, src.rate, R)
                val t0 = device.uptimeMillis()
                val got = if (picked.isEmpty()) emptyList<FloatArray>() else {
                    val session = sp.open()
                    try { com.tideclock.messmachine.engine.Split.separate(x, session, picked) { f -> main.post { busy = "Pulling it apart… ${(f * 100).roundToInt()}%" } } } finally { session.close() }
                }
                val bpm = project.bpm.toDouble()
                val win = PA.loopWindow(x, R, bpm)
                val beats = ((win[1] - win[0]).toDouble() / R * bpm / 60.0).roundToInt()
                fun add(what: String, y: FloatArray): String = bench.addSample("split", "$title $what", Sample("split", resample(y, R, src.rate), src.rate), bpm, beats)
                fun addCut(what: String, y: FloatArray): String = bench.addSample("split", "$title $what", Sample("split", resample(y, R, src.rate), src.rate), 0.0, 0)
                for ((i, p) in picked.withIndex()) {
                    val y = got[i]; val w = ways[p]!!
                    if (w != PullWay.SAMPLE) keys.add(add("${name(p)} loop", PA.take(y, R, win[0], win[1])))
                    if (w == PullWay.LOOP) continue
                    if (p == 0) {
                        for (c in PA.drumHits(y, R, 4)) hits.add(addCut("${if (c.kind == "sound") "hit" else c.kind}", PA.take(y, R, c.from, c.to)) to (if (c.kind == "sound") "hit" else c.kind))
                    } else {
                        val c = PA.bestNote(y, R) ?: continue
                        val k = addCut("${name(p)} ${if (c.kind == "note") "note" else "sample"}", PA.take(y, R, c.from, c.to))
                        keys.add(k); if (c.kind == "note") notesToFind.add(k)
                    }
                }
                if (wantRest) {
                    val r = x.copyOf()
                    for (y in got) for (j in r.indices) r[j] -= y[j]
                    keys.add(add(if (picked.isEmpty()) "loop" else "the rest", PA.take(r, R, win[0], win[1])))
                }
                secs = (device.uptimeMillis() - t0) / 1000.0
            } catch (e: OutOfMemoryError) { err = "the phone ran out of memory"
            } catch (e: Throwable) { err = e.message ?: "it stopped" }
            main.post {
                busy = null
                if (keys.isEmpty() && hits.isEmpty()) { say("Could not pull it apart: ${err.ifEmpty { "nothing came out" }}."); return@post }
                val line = "Pulled apart ${(len * 10).roundToInt() / 10.0} s of sound in ${(secs * 10).roundToInt() / 10.0} s"
                splitLast = line; notes.trail("pull apart ${(len * 10).roundToInt() / 10.0}s took ${(secs * 10).roundToInt() / 10.0}s, ${keys.size} out, ${hits.size} hits")
                val free = freePads(); val on = minOf(free.size, keys.size)
                if (on > 0) { edit { for (i in 0 until on) this.assign(free[i], keys[i]) }; bank = free[0] / Project.BANK; loadKit() }
                // the notes are found so the Padiano plays each as a C
                for (k in notesToFind) listenPitch(k, true) {}
                pullHits = hits
                val placed = when {
                    keys.isEmpty() -> ""
                    on == keys.size -> " ${if (on == 1) "It is on pad ${free[0] + 1}" else "They are on pads ${free.take(on).joinToString(", ") { "${it + 1}" }}"}."
                    on == 0 -> " Every pad is full, so they are in Your Workbench."
                    else -> " $on on pads ${free.take(on).joinToString(", ") { "${it + 1}" }}, the rest in Your Workbench."
                }
                say("$line.$placed" + (if (hits.isNotEmpty()) " Pick the drum hits to keep." else "") + (if (err.isNotEmpty()) " Some of it failed: $err." else ""))
                after(keys)
            }
        }
    }

    /** Keep the picked drum hits from the last pull: each goes on a free pad (the others stay in Your Workbench). */
    fun keepPullHits(keep: List<String>) {
        val ks = pullHits.map { it.first }.filter { it in keep }
        pullHits = emptyList()
        if (ks.isEmpty()) { say("No hits kept. They are still in Your Workbench."); return }
        val free = freePads(); val on = minOf(free.size, ks.size)
        if (on > 0) { edit { for (i in 0 until on) this.assign(free[i], ks[i]) }; bank = free[0] / Project.BANK; loadKit() }
        notes.trail("pull apart kept ${ks.size} hits")
        say(if (on == 0) "Every pad is full, so the hits are in Your Workbench." else "Kept ${ks.size} hit${if (ks.size == 1) "" else "s"} on pad${if (on == 1) "" else "s"} ${free.take(on).joinToString(", ") { "${it + 1}" }}.")
    }

    fun cleanSound(key: String, after: (String) -> Unit = {}) {
        if (busy != null) { say("One moment: still busy with the last job."); return }
        // Dec 16 (critical review CR-6): a short sound has no quiet stretch, so Clean would learn its own tail as noise
        val len = lib.get(key)?.seconds() ?: 0.0
        if (len in 0.0..1.5) { say("De-hiss is for takes with a quiet moment in them: this sound is too short (under 1.5 seconds)."); return }
        busy = "De-hissing…"
        val title = lib.titleOf(key).ifEmpty { "Sound" } + " de-hissed"
        worker.execute {
            // CR-5: running out of memory on a long sound is an answer, not a crash
            val out = try { lib.load(key)?.let { com.tideclock.messmachine.engine.Clean.run(it) } } catch (_: Throwable) { null }
            val nk = if (out == null) "" else try { bench.addSample("clean", title, out, project.bpm.toDouble(), 0) } catch (_: Throwable) { "" }
            main.post {
                busy = null
                if (nk.isEmpty()) { say("De-hiss could not finish that sound."); return@post }
                notes.trail("clean $title")
                val pads = project.kit.indices.filter { project.kit[it] == key }
                // CR-1: the clean copy takes the old sound's place in every loop, with its trim and tune
                if (pads.isNotEmpty()) { edit { replaceSound(key, nk) }; loadKit() }
                say(if (pads.isEmpty()) "De-hissed: \"$title\" is in Your Workbench." else "De-hissed: the room noise is out. Undo brings the old take back.")
                after(nk)
            }
        }
    }

    fun huntKeep() {
        val take = huntTake ?: return
        val c = huntCard
        val lo = huntLo; val hi = huntHi
        val title = (c?.let { "${it.element.title} ${it.rarity}" } ?: "Hunted") + " ${bench.count("hunt") + 1}"
        busy = "Keeping it…"
        worker.execute {
            val iso = com.tideclock.messmachine.engine.SoundCards.isolate(take, lo, hi)
            val key = try { bench.addSample("hunt", title, iso, project.bpm.toDouble(), 0) } catch (_: Exception) { "" }
            main.post {
                busy = null
                if (key.isEmpty()) { say("That one got away: it could not be saved."); return@post }
                huntTake = null; huntCard = null; huntCols.clear()
                notes.trail("hunt keep $title")
                if (huntMode) huntCapture(key) else say("Kept as \"$title\" in Your Workbench.")
            }
        }
    }

    /** The Hunt sheet: your level, the next tool, your cards and the keepers. */
    fun openHunt() { overlay = Overlay.Hunt; notes.trail("hunt sheet") }

    companion object {
        /** How the review account's password travels through the store's code step (never typed by anyone else). */
        const val REVIEW_MARK = "pw:"
    }
}
