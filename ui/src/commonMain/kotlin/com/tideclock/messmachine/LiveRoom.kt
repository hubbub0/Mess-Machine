package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.Pedals
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.engine.Tuner
import com.tideclock.messmachine.engine.Unplay
import com.tideclock.messmachine.engine.Vox
import com.tideclock.messmachine.platform.fmt
import kotlin.concurrent.Volatile

/** askMicFor: the Live pool's Rec wants the mic (MM-P140). -11 to -13 are Vocal's (Sing, Beatbox, live play). */
const val MIC_FOR_POOL = -14

/**
 * The Live tab (MM-P140, Dec 18) and what lives in it: the Pedal Station's and Vox's takes (MM-P113), their presets
 * (MM-P118, MM-P121), the held tuner (MM-P114), the live pool, and the line every mic take gets about Unplay (MM-P122).
 * AppState owns one ([AppState.liveRoom]); the pedals' and organs' on/off and knobs stay in AppState as before.
 */
class LiveRoom(private val s: AppState, plat: com.tideclock.messmachine.platform.Platform) {
    private val main = plat.main
    private val worker = plat.worker
    private val prefs = plat.settings
    private val device = plat.device

    /** Which part of the Live tab shows: "pool", "pedals" or "vox". Remembered. */
    var view by mutableStateOf(prefs.getString("liveView", "pedals")?.takeIf { it in VIEWS } ?: "pedals")
        private set

    fun openView(v: String) {
        if (v !in VIEWS || v == view) { s.tab = Tab.Live; return }
        stopTake()
        view = v; prefs.edit().putString("liveView", v).apply(); s.notes.trail("live $v")
        s.tab = Tab.Live
    }

    /** Open the Live tab on one of its parts (the old menu entries and the tests use this). */
    fun open(v: String) { openView(v); s.overlay = null }

    /**
     * MM-P193 (Dec 23): the one chain live play runs, the same one Rec would put on the take: "pedals" while the Pedal
     * Station shows, "vox" while Vox shows, and on the Pool what THROUGH says ("pedals", "vox" or "dry" for nothing).
     * Away from the Live tab it keeps the part last shown.
     */
    fun liveChain(): String = when (view) { "pedals" -> "pedals"; "vox" -> "vox"; else -> poolChain }

    /** MM-P193: the chain in words for the Rec strip: "Pedals (Verb, Chorus)", "Vox (Skull)", "Dry (no effects)". */
    fun liveChainName(): String = when (liveChain()) {
        "pedals" -> "Pedals (" + few(s.pedalOn.filter { it != "tuner" }.mapNotNull { Pedals.pedal(it)?.name }) + ")"
        "vox" -> "Vox (" + few(Vox.ALL.filter { it.id in s.voxOn }.map { it.name }) + ")"
        else -> "Dry (no effects)"
    }
    /** Two names and how many more ("Verb, Chorus +2"), so the line stays short. */
    private fun few(names: List<String>): String = if (names.isEmpty()) "all off" else names.take(2).joinToString(", ") + if (names.size > 2) " +${names.size - 2}" else ""

    /* ---------------- MM-P113: the take stays in the station ---------------- */

    /**
     * A take kept in the station: [dry] is the take before the pedals or organs (Unplay and Dry room done as switched on
     * the Rec strip); [line] is what they did. MM-P158, MM-P159: [raw] is the untouched take and [played] what the app
     * played while it recorded, so switching Clean or Dry room on the strip makes the take again; [flags] says which
     * are in it (TakeKeep.CLEAN, TakeKeep.DRY), [trim] whether the quiet is trimmed off after Dry room learned from it.
     */
    class Take(val dry: Sample, val line: String, val n: Int, val raw: Sample = dry, val played: FloatArray = FloatArray(0), val playedRate: Int = 0,
               val flags: Int = 0, val trim: Boolean = false)

    var pedalTake by mutableStateOf<Take?>(null)
        private set
    var voxTake by mutableStateOf<Take?>(null)
        private set
    private var takeN = 0

    /** "pedals" or "vox" while a take plays through its chain; null when quiet. */
    var playing by mutableStateOf<String?>(null)
        private set
    /** The processed take that is playing (for the playhead and Vox's moving organs) and when it started. */
    var heard: Sample? = null
        private set
    var heardAt = 0L
        private set
    /** MM-P120: the note the Throat pulls to every 50 ms of the playing take (-1 where nothing clear was sung). */
    var heardNotes: IntArray? = null
        private set
    /** Bumped when a take arrives or starts playing, so the strips redraw. */
    var takeV by mutableIntStateOf(0)
        private set

    fun takeOf(which: String): Take? = if (which == "vox") voxTake else pedalTake

    /** Where the playing take is, 0..1, or -1 when nothing plays. */
    fun playPos(which: String): Float {
        val h = heard ?: return -1f
        if (playing != which) return -1f
        val sec = (s.nanoTime() - heardAt) / 1e9
        val f = (sec / maxOf(.01, h.seconds())).toFloat()
        return if (f > 1f) -1f else f
    }

    /** Seconds into the playing take, or -1. */
    fun playSec(): Double = if (heard == null || playing == null) -1.0 else (s.nanoTime() - heardAt) / 1e9

    /** The take through its chain as the knobs are now. Read the state here (main thread); the work runs on [worker]. */
    private fun chain(which: String): (Sample) -> Sample = TakeKeep.chainOf(recipeOf(which))

    /** The pedals or organs as they are set now, as a take's recipe (MM-P158: a new version of a sent take uses it). */
    private fun recipeOf(which: String, trim: Boolean = false, cutStart: Int = 0, cutLen: Int = 0): TakeKeep.Recipe =
        if (which == "vox") TakeKeep.Recipe(trim, 0.0, "vox", s.voxOn.toList(), s.voxKnobs.mapValues { it.value.copyOf() }, s.project.bpm, s.project.root, s.project.scale, cutStart, cutLen)
        else if (which == "pedals") TakeKeep.Recipe(trim, 0.0, "pedals", s.pedalOn.toList(), s.pedalKnobs.mapValues { it.value.copyOf() }, s.project.bpm, s.project.root, s.project.scale, cutStart, cutLen)
        else TakeKeep.Recipe(trim, 0.0, "", emptyList(), emptyMap(), s.project.bpm, s.project.root, s.project.scale, cutStart, cutLen)

    /** Play the kept take through the pedals (or organs) as they are now: turn a knob, press Play, hear the change. */
    fun playTake(which: String) {
        val t = takeOf(which) ?: run { s.say(if (which == "vox") "Sing a take first: tap Rec." else "Record a take first: tap Rec."); return }
        if (playing == which) { stopTake(); return }
        val f = chain(which)
        val root = s.project.root; val scale = s.project.scale
        s.notes.trail("live play $which")
        worker.execute {
            val out = try { f(t.dry) } catch (_: Throwable) { t.dry }
            val notes = if (which == "vox") try { Vox.noteTrack(t.dry.data, t.dry.rate, root, scale) } catch (_: Throwable) { null } else null
            main.post {
                s.engine.stopPreviews()
                s.engine.preview(out, null, 0)
                heard = out; heardAt = s.nanoTime(); heardNotes = notes
                playing = which; takeV++
            }
        }
    }

    fun stopTake() {
        if (playing == null) return
        s.engine.stopPreviews(); playing = null; takeV++
    }

    /** Bake the take through the pedals (or organs) as they are now, and put it on a pad (and in Your Workbench). */
    fun sendTake(which: String, pad: Int) {
        val t = takeOf(which) ?: return
        val r = recipeOf(which, t.trim)
        val f = TakeKeep.chainOf(r)
        val bpm = s.project.bpm.toDouble()
        s.busy = "Saving the take…"
        s.notes.trail("live send $which pad ${pad + 1}")
        worker.execute {
            val out = try { f(t.dry) } catch (_: Throwable) { t.dry }
            val title = (if (which == "vox") "Vox take " else "Pedal take ") + t.n
            val key = s.bench.addSample("mic", title, out, bpm, 0)
            rememberLine(key, t.line)
            // MM-P158: the untouched take and the app's copy go with it, so its Sample sheet can redo Clean and Dry room
            takes.adopt(key, t.raw, t.played, t.playedRate, t.flags, r, title, bpm, 0)
            main.post {
                s.busy = null
                val had = s.project.kit.getOrElse(pad) { "" }.isNotEmpty()
                s.putOnPad(pad, key)
                s.say("Sent to pad ${pad + 1}${if (had) ", in place of its old sound (Undo brings it back)" else ""}, as you hear it now. It is in Your Workbench too.")
            }
        }
    }

    /** Keep a dry take in a station ("pedals" or "vox"), with what Unplay did. Main thread (the tests call it too). */
    fun keep(which: String, dry: Sample, line: String) = keep(which, Take(dry, line, ++takeN))

    private fun keep(which: String, t: Take) {
        // a new take stops what this station was playing (the old take, or a preset's demo)
        if (playing == which) stopTake()
        if (which == "vox") voxTake = t else pedalTake = t
        sendPicked = -1
        takeV++
    }

    /*
     * Dec 19 review: Send goes to the first empty pad (it used to replace the picked pad, often the kick). The key says
     * which; the pad key next to it steps to the next pad.
     */
    private var sendPicked by mutableIntStateOf(-1)

    /** The pad Send puts the take on: the one you stepped to, or the first empty pad (this bank first), or the picked pad. */
    fun sendPad(): Int {
        val kit = s.project.kit
        if (sendPicked in kit.indices) return sendPicked
        return s.emptyPadInBank().takeIf { it >= 0 } ?: kit.indexOfFirst { it.isEmpty() }.takeIf { it >= 0 } ?: s.project.sel
    }

    /** The pad key: step Send to the next pad (empty ones and full ones alike; a full one says it will be replaced). */
    fun nextSendPad() {
        val n = s.project.kit.size
        if (n == 0) return
        sendPicked = (sendPad() + 1) % n
    }

    /** Throw the kept take away. */
    fun dropTake(which: String) {
        if (playing == which) stopTake()
        if (which == "vox") voxTake = null else pedalTake = null
        takeV++
    }

    /* ---------------- recording into the room ---------------- */

    /** The next mic take is the room's: "pedals", "vox" or "pool". null: an ordinary take. */
    var want by mutableStateOf<String?>(null)
        private set
    fun claims(): Boolean = want != null
    /** Room takes keep their silence for the pool (its timing counts); the stations trim like any take. */
    fun trims(): Boolean = want != "pool" && s.autoTrim && !dryRoom

    /** The mic's level while a room take records (0..1), for the meters and Vox's breathing lungs. */
    @Volatile var micLevel = 0f
        private set

    /** Rec in the Pedal Station or Vox: record a take that stays here. Tap again to stop. */
    fun rec(which: String) {
        // MM-P119: with live play on, the take is what you are hearing live (the live mic, dry; the chain goes on at Play
        // and Send like any take). Tap once to start, again to stop; it comes back through AppState.liveTakeDone.
        if (s.vocal.liveOn) {
            if (!s.vocal.liveTaking) {
                if (s.micOn) { s.stopAnyTake(); return }
                stopTake()
                s.stopTunerNow()
                want = which
                trimAfter = false
                s.liveTakeStarted()
            }
            s.vocal.liveTake(-1)
            return
        }
        if (s.micOn) { s.stopAnyTake(); return }
        if (!device.hasMicPermission()) { askFor = which; s.askMicFor = MIC_FOR_POOL; return }
        stopTake()
        s.stopTunerNow()
        want = which
        // MM-P159: with Dry room on, the quiet before you play stays in for it to learn the room from, and is trimmed after
        trimAfter = dryRoom && s.autoTrim
        listenLevel()
        s.roomMic(trims())
    }

    /** The take being recorded is trimmed after Dry room (it was recorded with its front quiet). */
    private var trimAfter = false

    /** A station take's count-in was stopped before the mic opened: nothing is waiting for a take any more. */
    fun cancelWant() {
        want = null
        s.bench.listen(null); micLevel = 0f
        poolPhase = ""
    }

    /** Which Rec asked for the mic (MIC_FOR_POOL covers all three). */
    private var askFor = ""
    fun allowed(ok: Boolean) { val a = askFor; askFor = ""; if (ok) when (a) { "pool" -> poolRec(); "layer" -> layerRec(); "pedals", "vox" -> rec(a) } }

    private fun listenLevel() {
        micLevel = 0f
        s.bench.listen { x ->
            var e = 0.0
            for (v in x) e += v * v
            val rms = kotlin.math.sqrt(e / maxOf(1, x.size))
            val l = ((20 * kotlin.math.log10(maxOf(1e-5, rms)) + 50) / 44).toFloat().coerceIn(0f, 1f)
            micLevel += (l - micLevel) * (if (l > micLevel) .6f else .25f)
        }
    }

    /** A room take is in (from AppState.takeArrived): Unplay, then keep it in its station, or line it up in the pool. */
    fun arrived(take0: Sample?, played: FloatArray) {
        val w = want ?: return
        want = null
        s.bench.listen(null); micLevel = 0f
        if (take0 == null) { poolPhase = ""; s.say("Nothing came through the mic."); return }
        if (w == "pool") { poolArrived(take0, played); return }
        s.busy = "Saving the take…"
        val engRate = s.engine.rate()
        val want0 = (if (s.unplay) TakeKeep.CLEAN else 0) or (if (dryRoom) TakeKeep.DRY else 0)
        val trim = trimAfter
        trimAfter = false
        worker.execute {
            val m = try { takes.render(take0, played, engRate, want0, TakeKeep.Recipe(trim = trim)) } catch (_: Throwable) { null }
            val dry = m?.take ?: take0
            val line = m?.line ?: unplayOffLine(played)
            main.post {
                s.busy = null
                keep(w, Take(dry, line, ++takeN, take0, played, engRate, m?.flags ?: 0, trim))
                s.say("Got it, ${fmt(dry.seconds(), 1)} seconds. $line Play hears it through the ${if (w == "vox") "organs" else "pedals"}; Send puts it on a pad.")
                playTake(w)
            }
        }
    }

    private fun unplayOffLine(played: FloatArray): String =
        if (played.isEmpty()) "Unplay is off (Settings, Playing)." else "Unplay is off (Settings, Playing), so the beat is still in the take."

    /* ---------------- MM-P158, MM-P159: Clean and Dry room on the Rec strip ---------------- */

    /** Every mic take's untouched copy and the app's sound while it recorded, for redoing Clean and Dry room. */
    val takes = TakeKeep(s, plat)

    /** Dry room on the Rec strip: Live takes (the stations and the pool) lose the room's hum and echo. Remembered. */
    var dryRoom by mutableStateOf(prefs.getBoolean("dryRoom", false))
        private set

    /**
     * The Rec strip's Dry room key: on or off for the next takes, and the take kept in this station is made again with
     * it (its untouched copy is kept, so this is also the undo).
     */
    fun switchDry() {
        dryRoom = !dryRoom
        prefs.edit().putBoolean("dryRoom", dryRoom).apply()
        s.notes.trail("dry room ${if (dryRoom) "on" else "off"}")
        if (!remake(TakeKeep.DRY, dryRoom)) s.say(if (dryRoom) "Dry room on: Live takes lose the room's hum and echo. Tap again to keep the room." else "Dry room off: Live takes keep the room.")
    }

    /**
     * The take in the station showing, made again from its untouched copy with [bit] set to [on]. False when there is
     * no take there (or nothing to change).
     */
    private fun remake(bit: Int, on: Boolean): Boolean {
        val which = view.takeIf { it != "pool" } ?: return false
        val t = takeOf(which) ?: return false
        if ((t.flags and bit != 0) == on) return false
        if (bit == TakeKeep.CLEAN && on && t.played.isEmpty()) return false
        val want = if (on) t.flags or bit else t.flags and bit.inv()
        s.busy = if (bit == TakeKeep.DRY) "Drying the room…" else "Cleaning…"
        worker.execute {
            val m = try { takes.render(t.raw, t.played, t.playedRate, want, TakeKeep.Recipe(trim = t.trim)) } catch (_: Throwable) { null }
            main.post {
                s.busy = null
                if (m == null) { s.say("That take was too long to redo on this phone."); return@post }
                if (takeOf(which) !== t) return@post
                keep(which, Take(m.take, m.line, t.n, t.raw, t.played, t.playedRate, m.flags, t.trim))
                s.say((if (bit == TakeKeep.DRY) (if (on) "Dry room on. " else "Dry room off: the room is back in take ${t.n}. ") else (if (on) "" else "Clean off: the app's sound is back in take ${t.n}. ")) +
                    (if (on) m.line else "") + " The next takes too.")
                playTake(which)
            }
        }
        return true
    }

    /* ---------------- MM-P122: what Unplay did, on every mic take ---------------- */

    /** A take after Unplay: the take, the line that says what happened, and the alignment Unplay found. */
    class Unplayed(val take: Sample, val line: String, val delay: Int, val matched: Boolean)

    /**
     * Unplay on a mic take, and one plain line saying what it did. [align]: work out where the app's sound sits in the
     * take even with Unplay off (the pool needs it to line the take up). Runs on the worker.
     */
    fun unplay(take0: Sample, played: FloatArray, playedRate: Int, align: Boolean, on: Boolean = s.unplay): Unplayed {
        var e = 0.0
        for (v in played) e += v * v
        val loud = played.size > 4096 && e / played.size > 1e-5
        if (!loud) return Unplayed(take0, if (on) "Unplay: the app was quiet, so there was nothing to take out." else "Unplay is off (Settings, Playing).", 0, false)
        if (!on && !align) return Unplayed(take0, "Unplay is off (Settings, Playing), so the beat is still in the take.", 0, false)
        return try {
            val u = Unplay.run(take0, played, playedRate)
            s.notes.trail("unplay delay ${u.delay} match ${fmt(u.match, 2)} removed ${fmt(u.removedDb, 1)} dB")
            val matched = u.match > .08
            when {
                !on -> Unplayed(take0, "Unplay is off (Settings, Playing), so the beat is still in the take.", u.delay, matched)
                matched -> Unplayed(u.out, "Unplay took out the beat (${kotlin.math.round(u.removedDb).toInt()} dB).", u.delay, true)
                else -> Unplayed(take0, "Unplay: the beat barely reached the mic, so nothing was taken out.", u.delay, false)
            }
        } catch (_: Throwable) { Unplayed(take0, "Unplay could not run on this take (it was too long), so it is as the mic heard it.", 0, false) }
    }

    /** Main thread only. */
    private val lines = LinkedHashMap<String, String>().also { m ->
        for (row in (prefs.getString("takeLines", "") ?: "").split("\n")) { val k = row.substringBefore("\t"); if (k.isNotEmpty() && "\t" in row) m[k] = row.substringAfter("\t") }
    }
    /** Bumped when a line is kept, so a screen showing one redraws. */
    var linesV by mutableIntStateOf(0)
        private set

    /** What Unplay did on this sound's take, if it was a mic take made since these lines began. Main thread. */
    fun takeLine(key: String): String? = lines[key]

    /** Keep a take's Unplay line (any thread; it is stored on the main thread). The last 80 are kept. */
    fun rememberLine(key: String, line: String) {
        main.post {
            lines.remove(key); lines[key] = line
            while (lines.size > 80) lines.remove(lines.keys.first())
            prefs.edit().putString("takeLines", lines.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
            linesV++
        }
    }

    /** The Clean switch beside every Rec in the Live tab: Unplay on or off (the same setting as in Settings). */
    fun switchClean() {
        s.switchUnplay(!s.unplay)
        // MM-P160: the strip's Clean also makes the station's kept take again (from its untouched copy)
        if (!remake(TakeKeep.CLEAN, s.unplay)) s.say(if (s.unplay) "Clean (Unplay) on: the app's own sound comes out of the next take." else "Clean (Unplay) off: takes keep the app's sound in them.")
    }

    /** MM-P160: Hear yourself live was opened by hand while no wired headphones are in (this session). */
    var liveFoldOpen by mutableStateOf(false)
    /** Dec 19 review: folded again by hand with its chevron, even with headphones in or live play on (this session). */
    var liveFoldShut by mutableStateOf(false)

    /* ---------------- MM-P114: the held tuner ---------------- */

    /** The tuner's pitch reader, at the mouth mic's rate. */
    val tuner = Tuner(s.mouthMic.tracker.rate)
    /** The tuner's note and cents for the screen, refreshed every frame while it listens. */
    var tunerNote by mutableIntStateOf(-1)
        private set
    var tunerCents by mutableFloatStateOf(0f)
        private set
    var tunerSounding by mutableStateOf(false)
        private set
    private var tunerStartNanos = 0L
    private var tunerOn = false
    private var lastTick = 0L

    /** The mic opened for the tuner: raw samples go to the tuner's own reader where the phone passes them on. */
    fun tunerStarted() {
        tuner.reset(); tunerStartNanos = s.nanoTime(); tunerOn = true
        s.mouthMic.listen = { x, n -> tuner.feed(x, 0, n) }
    }

    fun tunerStopped() { s.mouthMic.listen = null; tunerOn = false; tunerSounding = false }

    /** Every frame while the tuner listens. */
    private fun tunerTick(dt: Float) {
        // a phone that does not pass raw samples on (iPhone, the web): hold the mouth mic's own pitch reading instead
        if (tuner.fed == 0L && s.nanoTime() - tunerStartNanos > 400_000_000L) tuner.hold.offer(s.mouthMic.tracker.hz, dt)
        show(tuner.hold)
    }

    private fun show(h: com.tideclock.messmachine.engine.TunerHold) {
        if (h.note != tunerNote) tunerNote = h.note
        if (kotlin.math.abs(h.cents - tunerCents) > .05f) tunerCents = h.cents
        if (h.sounding != tunerSounding) tunerSounding = h.sounding
    }

    /** "Tuner waits: Sing has the mic." while something else holds the mic and the tuner cannot listen; "" otherwise. */
    var tunerWaits by mutableStateOf("")

    /*
     * Dec 19 review: while live play has the mic, the tuner hears the live stream (the rig's dry ear), at a third of the
     * engine's rate (each three samples averaged), on the screen's thread.
     */
    private var earTuner: Tuner? = null
    private var earFrom = -1L
    private var viaLive = false
    private val earBuf = FloatArray(4096)
    private val earDec = FloatArray(4096 / 3 + 2)
    private var earAcc = 0f
    private var earK = 0

    /** The live tuner's last raw reading in Hz (0 when quiet). */
    val liveHz: Float get() = earTuner?.hz ?: 0f

    /** Every frame from AppState.pedalTick: on, the tuner reads the live mic; off, it lets go. */
    fun liveTuner(on: Boolean) {
        if (!on) { if (viaLive) { viaLive = false; tunerSounding = false }; return }
        val t = earTuner ?: Tuner(maxOf(8000, s.rate / 3)).also { earTuner = it }
        if (!viaLive) { viaLive = true; t.reset(); earFrom = -1L; earAcc = 0f; earK = 0 }
        val pos = s.vocal.earPos()
        if (earFrom < 0 || pos - earFrom > 4096) earFrom = maxOf(0L, pos - 2048)
        while (earFrom < pos) {
            val n = s.vocal.earRead(earBuf, earFrom)
            if (n <= 0) break
            earFrom += n
            var m = 0
            for (i in 0 until n) { earAcc += earBuf[i]; if (++earK == 3) { earDec[m++] = earAcc / 3f; earAcc = 0f; earK = 0 } }
            if (m > 0) t.feed(earDec, 0, m)
        }
        show(t.hold)
    }

    /* ---------------- MM-P118 and MM-P121: presets ---------------- */

    /** The preset last loaded (shown on the Presets key), per station. Turning a knob after keeps the name with a star. */
    var pedalPreset by mutableStateOf(prefs.getString("pedalPreset", "") ?: "")
        private set
    var voxPreset by mutableStateOf(prefs.getString("voxPreset", "") ?: "")
        private set
    /** The presets list is open, per station. */
    var presetsOpen by mutableStateOf("")

    /** Your own presets: name, what is on, every knob. */
    class Mine(val name: String, val on: List<String>, val knobs: Map<String, FloatArray>)
    val pedalMine = mutableStateListOf<Mine>().also { it.addAll(readMine("pedalMine")) }
    val voxMine = mutableStateListOf<Mine>().also { it.addAll(readMine("voxMine")) }

    private fun readMine(k: String): List<Mine> = (prefs.getString(k, "") ?: "").split("\n").mapNotNull { row ->
        val parts = row.split("|")
        if (parts.size < 3 || parts[0].isEmpty()) return@mapNotNull null
        val kn = HashMap<String, FloatArray>()
        for (p in parts[2].split(";")) { val id = p.substringBefore(":"); if (id.isNotEmpty()) kn[id] = p.substringAfter(":").split(",").mapNotNull { it.toFloatOrNull() }.toFloatArray() }
        Mine(parts[0], parts[1].split(",").filter { it.isNotEmpty() }, kn)
    }

    private fun writeMine(k: String, l: List<Mine>) {
        prefs.edit().putString(k, l.joinToString("\n") { m -> m.name + "|" + m.on.joinToString(",") + "|" + m.knobs.entries.joinToString(";") { (id, v) -> id + ":" + v.joinToString(",") } }).apply()
    }

    fun loadPedals(name: String, on: List<String>, knobs: Map<String, FloatArray>) {
        stopTake()
        val order = Pedals.ALL.map { it.id }
        // the tuner stays as it was: it changes nothing in the sound
        val tunerOn = "tuner" in s.pedalOn
        s.pedalOn.clear()
        for (id in order) if (id in on || (id == "tuner" && tunerOn)) s.pedalOn.add(id)
        prefs.edit().putString("pedalsOn", s.pedalOn.joinToString(",")).apply()
        for (p in Pedals.ALL) { val v = knobs[p.id] ?: continue; for (i in p.defs.indices) s.setPedalKnob(p.id, i, v.getOrNull(i) ?: p.defs[i]) }
        pedalPreset = name; prefs.edit().putString("pedalPreset", name).apply()
        presetsOpen = ""
        s.notes.trail("pedal preset $name")
        if (pedalTake != null) playTake("pedals") else playDemo("pedals", name)
    }

    fun loadVox(name: String, on: List<String>, knobs: Map<String, FloatArray>) {
        stopTake()
        s.voxOn.clear()
        for (o in Vox.ALL) if (o.id in on) s.voxOn.add(o.id)
        prefs.edit().putString("voxOn", s.voxOn.joinToString(",")).apply()
        // a preset sets every organ's knobs: the ones it leaves off go back to their defaults, so Shift is never left down
        for (o in Vox.ALL) { val v = knobs[o.id]; for (i in o.defs.indices) s.setVoxKnob(o.id, i, v?.getOrNull(i) ?: o.defs[i]) }
        voxPreset = name; prefs.edit().putString("voxPreset", name).apply()
        presetsOpen = ""
        s.notes.trail("vox preset $name")
        if (voxTake != null) playTake("vox") else playDemo("vox", name)
    }

    /**
     * Dec 19 review: a preset with no take yet plays on a built-in four seconds, so flipping through presets is instant:
     * a pluck phrase from the library through the pedals, a voice-ish phrase through Vox. Record a take to hear yourself.
     */
    private fun playDemo(which: String, name: String) {
        val vox = which == "vox"
        val key = demoKey(vox) ?: run { s.say("$name is set. ${if (vox) "Sing" else "Record"} a take to hear it."); return }
        val f = chain(which)
        s.notes.trail("live demo $which $name")
        worker.execute {
            val src = try { s.lib.get(key) ?: s.lib.load(key) } catch (_: Throwable) { null }
            if (src == null || src.data.isEmpty()) { main.post { s.say("$name is set. ${if (vox) "Sing" else "Record"} a take to hear it.") }; return@execute }
            val demo = demoPhrase(src, vox)
            val out = try { f(demo) } catch (_: Throwable) { demo }
            main.post {
                s.engine.stopPreviews()
                s.engine.preview(out, null, 0)
                heard = out; heardAt = s.nanoTime(); heardNotes = null
                playing = which; takeV++
                s.say("$name, on a ${if (vox) "voice" else "pluck"} from the library. Record a take to hear it on you.")
            }
        }
    }

    /** The library sound the demo plays: the porch pluck (or any pluck, or any keys) for the pedals, a voice for Vox. */
    private fun demoKey(vox: Boolean): String? {
        val all = s.lib.sounds
        val first = if (vox) "samples/bw-voice-ish.wav" else "samples/bw-porch-pluck.wav"
        if (s.lib.has(first)) return first
        return (if (vox) all.firstOrNull { it.type == "voice" && it.title.contains("voice", true) } ?: all.firstOrNull { it.type == "voice" }
            else all.firstOrNull { it.title.contains("pluck", true) } ?: all.firstOrNull { it.type == "keys" })?.key
    }

    /** Four seconds of the sound played as a little phrase: eight notes for the pluck, four for the voice. */
    private fun demoPhrase(src: Sample, vox: Boolean): Sample {
        val r = src.rate
        val out = FloatArray(r * 4)
        val notes = if (vox) intArrayOf(0, 3, -2, 0) else intArrayOf(0, 3, 7, 10, 12, 7, 3, 0)
        val gap = out.size / notes.size
        val x = src.data
        for ((k, semis) in notes.withIndex()) {
            val step = kotlin.math.exp(semis * kotlin.math.ln(2.0) / 12)
            val at = k * gap
            var pos = 0.0
            var i = 0
            while (at + i < out.size && i < gap && pos < x.size - 1) {
                val j = pos.toInt(); val fr = (pos - j).toFloat()
                out[at + i] += (x[j] * (1 - fr) + x[j + 1] * fr) * .8f
                pos += step; i++
            }
            // a short fade where the note is cut, so it never clicks
            val fade = minOf(i, r / 100)
            for (q in 0 until fade) out[at + i - 1 - q] *= q.toFloat() / fade
        }
        return Sample("demo", out, r)
    }

    /** Save the board as it is now as one of your own ("Mine 1", "Mine 2"...). */
    fun saveMine(which: String) {
        val vox = which == "vox"
        val list = if (vox) voxMine else pedalMine
        var n = list.size + 1
        while (list.any { it.name == "Mine $n" }) n++
        val name = "Mine $n"
        val m = if (vox) Mine(name, s.voxOn.toList(), Vox.ALL.associate { o -> o.id to FloatArray(o.defs.size) { s.voxKnob(o.id, it) } })
            else Mine(name, s.pedalOn.filter { it != "tuner" }, Pedals.ALL.associate { p -> p.id to FloatArray(p.defs.size) { s.pedalKnob(p.id, it) } })
        list.add(m)
        writeMine(if (vox) "voxMine" else "pedalMine", list)
        if (vox) { voxPreset = name; prefs.edit().putString("voxPreset", name).apply() } else { pedalPreset = name; prefs.edit().putString("pedalPreset", name).apply() }
        s.say("Saved as $name. Hold it in the list to delete it.")
    }

    fun deleteMine(which: String, name: String) {
        val vox = which == "vox"
        val list = if (vox) voxMine else pedalMine
        list.removeAll { it.name == name }
        writeMine(if (vox) "voxMine" else "pedalMine", list)
        s.say("$name deleted.")
    }

    /** A knob or switch moved by hand: the preset name gets a star (it is no longer exactly the preset). */
    fun touched(which: String) {
        if (which == "vox") { if (voxPreset.isNotEmpty() && !voxPreset.endsWith("*")) voxPreset += "*" }
        else if (pedalPreset.isNotEmpty() && !pedalPreset.endsWith("*")) pedalPreset += "*"
    }

    /* ---------------- MM-P140: the live pool ---------------- */

    /** How long the pool's loop is, in bars (1, 2 or 4). Remembered. */
    var poolBars by mutableIntStateOf(prefs.getInt("poolBars", 4).takeIf { it == 1 || it == 2 || it == 4 } ?: 4)
        private set
    /** What the pool records through: "pedals", "vox" or "dry". Remembered. */
    var poolChain by mutableStateOf(prefs.getString("poolChain", "pedals")?.takeIf { it in listOf("pedals", "vox", "dry") } ?: "pedals")
        private set
    /** "" idle, "count" waiting for bar 1, "rec" recording, "save" lining it up. */
    var poolPhase by mutableStateOf("")
        private set
    /** Seconds of the pool recorded so far (for its bar), while it records. */
    var poolDone by mutableFloatStateOf(0f)
        private set

    fun pickPoolBars(n: Int) { if (n == 1 || n == 2 || n == 4) { poolBars = n; prefs.edit().putInt("poolBars", n).apply() } }
    fun pickPoolChain(c: String) { poolChain = c; prefs.edit().putString("poolChain", c).apply() }

    /**
     * MM-P211 (Dec 23): Rec was tapped while the loop played, so the loop keeps going and the take starts at the next top
     * of the loop (no stop, no count-in). False when Rec started the loop from stopped (with the count-in).
     */
    var poolRolling by mutableStateOf(false)
        private set

    /**
     * Rec in the pool: the loop grows to the pool's length if it is shorter and the mic records exactly that many bars
     * from bar 1. From stopped the loop starts from the top with the count-in; MM-P211: while it plays it keeps playing
     * and the take starts at its next top. The take is lined up against what the app played, run through the pedals or
     * Vox, and put on an empty pad playing from step 1 of the loop (MM-P227: or layered onto the last pool pad).
     */
    fun poolRec() {
        if (s.micOn) { s.stopAnyTake(); return }
        layerNext = false
        poolStart()
    }

    private fun poolStart() {
        if (!device.hasMicPermission()) { askFor = if (layerNext) "layer" else "pool"; s.askMicFor = MIC_FOR_POOL; return }
        if (s.engine.relayed) { s.say("The pool records on this phone's own sound, not while another phone plays it."); return }
        stopTake()
        s.stopTunerNow()
        val need = poolBars * 16
        var guard = 0
        // fix list F11 (Dec 23): with the loop playing it grows with copies of what plays (P211 keeps it playing, so
        // empty bars would drop the beat out mid-groove) and the Steps page stays put; stopped, it adds empty bars as before
        if (s.playing && s.project.pat().len < need) s.setLen(need, fill = true)
        while (s.project.pat().len < need && guard++ < 8) s.addBar()
        if (s.project.pat().len < need) { s.say("This loop cannot grow to $poolBars bars."); return }
        val spStep = 60.0 / s.project.bpm / 4
        val poolSec = poolBars * 16 * spStep
        // MM-P211: playing, the take waits for the loop's next top; how long that is decides whether it fits in a mic take
        val len = s.project.pat().len
        val waitSec = if (s.playing && s.heardStep >= 0) (len - s.heardStep % len) * spStep else Double.MAX_VALUE
        val rolling = s.playing && waitSec + poolSec + 1.0 < MAX_TAKE_SEC
        poolRolling = rolling
        want = "pool"
        poolPhase = "count"; poolDone = 0f
        // the copy of what the app plays is the pool's clock: its mark says where bar 1 landed (the first loop top after
        // the copy started: from stopped, the top after the count-in; playing, the next top)
        s.engine.tapStart(40)
        if (s.vocal.liveOn) {
            // Dec 19 review: with Hear me live on, the pool records the live mic you are hearing (live play stays on),
            // lined up against the copy sample for sample, then moved by your phone's measured delay
            poolLive = true
            micLevel = 0f
            s.liveTakeStarted()
            val before = if (rolling) waitSec else s.countInBars * 16 * spStep
            val secs = kotlin.math.ceil(before + poolSec + 2).toInt().coerceIn(4, 40)
            s.vocal.liveTake(-1, secs)
        } else {
            poolLive = false
            listenLevel()
            s.roomMic(false)
        }
        if (!rolling) s.playCounting(s.countInBars)
        s.notes.trail("pool ${if (layerNext) "layer" else "rec"} $poolBars bars via $poolChain${if (rolling) ", rolling" else ""}")
    }

    /* ---------------- MM-P227: layers on the last pool pad ---------------- */

    /**
     * The last pool pad and its layers (Dec 23): every version of the pad's sound, oldest first (one key per layer, each
     * the mix of all the layers so far, saved like any take); Undo layer puts the one before back. In memory only.
     */
    private class PoolStack(val pad: Int, val keys: MutableList<String>, val mix: MutableList<Sample>)
    private var stack: PoolStack? = null
    /** Bumped when the stack changes, so the Layer key and its count redraw. */
    var layerV by mutableIntStateOf(0)
        private set
    /** The next pool take goes onto the last pool pad as a new layer. */
    private var layerNext = false
    /** A layer is being recorded (for the Layer key's Stop). */
    val layering: Boolean get() = layerNext && want == "pool"

    /** The last pool pad, while it still holds the pool's sound; -1 otherwise. */
    fun layerPad(): Int {
        val st = stack ?: return -1
        return if (s.project.kit.getOrNull(st.pad) == st.keys.last()) st.pad else -1
    }
    /** How many layers the last pool pad has (1 = the first take only); 0 when there is no pool pad to add to. */
    fun layerCount(): Int = if (layerPad() >= 0) stack!!.keys.size else 0

    /** The Layer key beside Rec on the Pool: the next pass adds onto the last pool pad. Tap again to stop. */
    fun layerRec() {
        if (s.micOn) { s.stopAnyTake(); return }
        if (layerPad() < 0) {
            s.say(if (stack == null) "Record a pool take first with Rec: Layer adds your next pass onto it." else "Pad ${stack!!.pad + 1} has another sound now, so there is nothing to layer onto. Rec starts a new pool pad.")
            return
        }
        layerNext = true
        poolStart()
    }

    /** Undo layer: the last pool pad goes back to how it was before its last layer. */
    fun undoLayer() {
        val st = stack ?: return
        if (layerPad() < 0 || st.keys.size < 2) { s.say("No layer to take off."); return }
        val gone = st.keys.removeAt(st.keys.size - 1); st.mix.removeAt(st.mix.size - 1)
        // the version before takes its place everywhere (the pad, its steps and settings), and Undo can bring it back
        s.edit { replaceSound(gone, st.keys.last()) }
        layerV++
        s.notes.trail("undo layer pad ${st.pad + 1}")
        s.say("Took the last layer off pad ${st.pad + 1}: ${st.keys.size} layer${if (st.keys.size > 1) "s" else ""} now.")
    }

    /** Two loops summed, each repeated to the longer one's length, kept under full scale. */
    private fun mixLoops(a: Sample, b: Sample): Sample {
        val n = maxOf(a.data.size, b.data.size)
        val out = FloatArray(n)
        val x = a.data; val y = b.data
        var peak = 0f
        for (i in 0 until n) { val v = (if (x.isEmpty()) 0f else x[i % x.size]) + (if (y.isEmpty()) 0f else y[i % y.size]); out[i] = v; val av = kotlin.math.abs(v); if (av > peak) peak = av }
        if (peak > .98f) { val g = .98f / peak; for (i in out.indices) out[i] *= g }
        return Sample("live", out, a.rate)
    }

    /** The pool's take is coming from the live mic (Hear me live was on when Rec was tapped). */
    private var poolLive = false

    private fun poolSamples(rate: Int): Int = (poolBars * 4 * 60.0 / s.project.bpm * rate).toInt()

    /** Every frame: the pool stops the mic once its bars are in (plus a little for the sound to come back). */
    private fun poolTick() {
        if (want != "pool") return
        if (!s.micOn) return
        val rate = s.engine.rate()
        val mark = s.engine.tapMarkAt()
        if (poolLive) micLevel = s.vocal.liveLevel
        if (mark < 0) { if (!s.playing) { s.stopAnyTake() }; return }
        if (poolPhase == "count") poolPhase = "rec"
        val got = s.engine.tapCount() - mark
        poolDone = (got.toFloat() / rate).coerceAtLeast(0f)
        if (got >= poolSamples(rate) + rate * 4 / 10) s.stopAnyTake()
    }

    /**
     * MM-P119: the measured delay from the mic to the speaker and back, in ms, once the delay test (Vocal) has run on
     * this phone; null before. The pool uses it to line a take up when Unplay cannot find the beat in it (on headphones).
     */
    val measuredDelayMs: Int? get() = s.vocal.testMs.takeIf { it >= 0f }?.let { kotlin.math.round(it).toInt() }

    private fun poolArrived(take0: Sample, played: FloatArray) {
        val mark = s.engine.tapMarkAt()
        val layer = layerNext && layerPad() >= 0
        layerNext = false; poolRolling = false
        if (mark < 0) { poolPhase = ""; s.say("The loop never reached bar 1, so nothing was kept. Tap Rec in the pool to try again."); return }
        poolPhase = "save"
        s.busy = "Lining up the take…"
        val engRate = s.engine.rate()
        val bpm = s.project.bpm
        val bars = poolBars
        val recipe0 = recipeOf(poolChain)
        // a live take knows where it sat against the copy, sample for sample (Vocal.lastTakeTapOffset)
        val liveOff = if (poolLive) s.vocal.lastTakeTapOffset else Int.MIN_VALUE
        // MM-P201: what lines it up when Unplay cannot hear the beat: the delay test (live), the speaker test saved for
        // this route, the phone's own clock, and a plain guess only when nothing is measured (was a fixed 120 ms)
        val pd = s.latency.poolDelay(liveOff != Int.MIN_VALUE)
        poolLive = false
        val clean = s.unplay
        val dry = dryRoom
        worker.execute {
            val u = unplay(take0, played, engRate, true)
            val r = take0.rate
            val start = if (liveOff != Int.MIN_VALUE) {
                // the live mic: bar 1 left the speaker at the mark, and your playing on it reached the mic one measured
                // round trip later (the delay test's number; live play only runs once it has one)
                ((mark - liveOff).toLong() * r / engRate).toInt() + pd.ms * r / 1000
            } else {
                // where bar 1 is in the take: the mark (in the copy) moved by how far the take lags the copy
                val lag = if (u.matched) -u.delay else (pd.ms * r / 1000)
                (mark.toLong() * r / engRate).toInt() + lag
            }
            val len = (bars * 4 * 60.0 / bpm * r).toInt()
            // MM-P158, MM-P159: the loop is made like any version of it would be (TakeKeep.render), so its Sample sheet
            // can switch Clean and Dry room later from the untouched take
            val recipe = recipe0.let { TakeKeep.Recipe(false, 0.0, it.chain, it.on, it.knobs, it.bpm, it.root, it.scale, start, len) }
            val m = try { takes.render(take0, played, engRate, (if (clean) TakeKeep.CLEAN else 0) or (if (dry) TakeKeep.DRY else 0), recipe, u) } catch (_: Throwable) { null }
            val loop = m?.take ?: TakeKeep.poolLoop(u.take, start, len, TakeKeep.chainOf(recipe))
            val line = (m?.line ?: u.line) + if (liveOff != Int.MIN_VALUE || !u.matched) " Lined up by ${pd.how} (${pd.ms} ms)." else ""
            // MM-P227: a layer goes onto the last pool pad, summed with what it holds
            val st = if (layer) stack else null
            if (st != null) {
                val mixed = mixLoops(st.mix.last(), Sample("live", loop.data, r))
                val n = st.keys.size + 1
                val title = (s.lib.titleOf(st.keys.first()).substringBefore(" x").ifEmpty { "Live take" }) + " x$n"
                val key = s.bench.addSample("mic", title, mixed, bpm.toDouble(), (mixed.data.size.toLong() * bpm / 60 / r).toInt())
                rememberLine(key, "Layer $n: $line")
                main.post {
                    s.busy = null
                    poolPhase = ""
                    if (stack !== st || s.project.kit.getOrNull(st.pad) != st.keys.last()) { s.say("Pad ${st.pad + 1} changed while that layer was saved, so it is in Your Workbench."); return@post }
                    val was = st.keys.last()
                    st.keys.add(key); st.mix.add(mixed)
                    // the mix takes the pad's place everywhere (its steps, volume and edits stay), Undo brings it back
                    s.edit { replaceSound(was, key) }
                    layerV++
                    s.say("Layer $n on pad ${st.pad + 1}. Undo layer takes it off. $line")
                }
                return@execute
            }
            val title = "Live take ${s.bench.count("mic") + 1}"
            val key = s.bench.addSample("mic", title, Sample("live", loop.data, r), bpm.toDouble(), bars * 4)
            if (m != null) takes.adopt(key, take0, played, engRate, m.flags, recipe, title, bpm.toDouble(), bars * 4)
            rememberLine(key, line)
            main.post {
                s.busy = null
                poolPhase = ""
                val pad = s.emptyPadInBank().takeIf { it >= 0 } ?: s.project.kit.indexOfFirst { it.isEmpty() }
                if (pad < 0) { s.say("No empty pad for it, so the take is in Your Workbench. $line"); return@post }
                s.putOnPad(pad, key)
                s.edit { pat().setStep(key, 0, true) }
                // MM-P227: the new pool pad is the one Layer adds to
                stack = PoolStack(pad, mutableListOf(key), mutableListOf(Sample("live", loop.data, r)))
                layerV++
                s.say("$bars bar${if (bars > 1) "s" else ""} in the pool, on pad ${pad + 1}, playing from bar 1. Layer adds your next pass onto it. $line")
            }
        }
    }

    /* ---------------- every frame ---------------- */

    fun tick() {
        val now = s.nanoTime()
        val dt = if (lastTick == 0L) .016f else ((now - lastTick) / 1e9f).coerceIn(0f, .2f)
        lastTick = now
        if (tunerOn) tunerTick(dt)
        poolTick()
        // a take that has played to its end
        val h = heard
        if (playing != null && h != null && (now - heardAt) / 1e9 > h.seconds() + .05) { playing = null; takeV++ }
    }

    companion object {
        val VIEWS = listOf("pool", "pedals", "vox")
        /** A room mic take stops itself at 30 s (Workbench); a rolling pool take must fit inside it. */
        const val MAX_TAKE_SEC = 29.0
    }
}
