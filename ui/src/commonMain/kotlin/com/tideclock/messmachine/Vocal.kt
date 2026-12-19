package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.DrumEar
import com.tideclock.messmachine.engine.DrumModel
import com.tideclock.messmachine.engine.LiveRig
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.SingEar
import com.tideclock.messmachine.engine.Theory
import com.tideclock.messmachine.engine.nanoTime
import com.tideclock.messmachine.platform.LiveMicIn
import com.tideclock.messmachine.platform.Platform
import com.tideclock.messmachine.platform.Settings

/** askMicFor: Sing (MM-P144), Beatbox (MM-P145) and the live mic (MM-P119) want the mic. */
const val MIC_FOR_SING = -11
const val MIC_FOR_BEATBOX = -12
const val MIC_FOR_LIVE = -13

/**
 * The voice cards of Dec 18 (Tyler's 11:37 PM message and the video review), kept out of AppState:
 *  - MM-P144 Sing: sing into the Padiano; each sung note plays the pad's sound on the nearest note of the key, and Rec
 *    writes it where it was sung (from the mic's own clock), like a key you tapped.
 *  - MM-P145 Beatbox: train kick, snare, hat (clap and one more if you like) noises, five takes each; then each mouth
 *    noise plays the pad it was trained to, and a noise it is not sure about plays nothing.
 *  - MM-P119 Live: a delay test from the phone's own audio clocks; under 30 ms on wired headphones, the mic plays live
 *    through the pedals and Vox.
 * The mic goes to one thing at a time: these, Mouth control, the tuner and recording a take never share it.
 */
class Vocal(private val s: AppState, private val plat: Platform, private val prefs: Settings) {
    private val mic get() = s.mouthMic
    private val tr get() = s.mouthMic.tracker

    /** Something here has the mic. */
    val micInUse: Boolean get() = singPad >= 0 || beatListening || liveOn || testing

    /** Why the mic cannot be had right now, or null when it is free. */
    private fun busyWhy(): String? = when {
        s.micOn -> "The mic is recording a take. Stop that first."
        else -> null
    }

    private fun hasMic(): Boolean = plat.device.hasMicPermission()

    /** The mic was allowed after one of these asked. */
    fun micAllowed(what: Int) {
        when (what) {
            MIC_FOR_SING -> if (askedPad >= 0) switchSing(askedPad)
            MIC_FOR_BEATBOX -> if (askedDrum >= 0) train(askedDrum) else switchBeat(true)
            MIC_FOR_LIVE -> if (askedLive) switchLive(true) else startTest()
        }
        askedPad = -1; askedDrum = -1; askedLive = false
    }
    private var askedPad = -1
    private var askedDrum = -1
    private var askedLive = false

    /** Another part of the app takes the mic (a take, Mouth control, a quick note): everything here lets go of it. */
    fun yieldMic() {
        if (singPad >= 0) stopSing()
        if (beatListening) stopBeat()
        if (testing) endTest(false)
        if (liveOn) switchLive(false)
    }

    /** Every frame, from AppState.tick. */
    fun tick() {
        if (singPad >= 0) singTick()
        if (beatListening) beatTick()
        if (testing) testTick()
        if (liveOn) liveTick()
        if (pendingUps.isNotEmpty()) {
            val now = nanoTime()
            var i = 0
            while (i < pendingUps.size) { if (now >= pendingAt[i]) { s.engine.up(pendingUps[i]); pendingUps.removeAt(i); pendingAt.removeAt(i) } else i++ }
        }
    }
    private val pendingUps = ArrayList<Int>()
    private val pendingAt = ArrayList<Long>()
    private var nextId = 0
    private fun newId(base: Int): Int { nextId = (nextId + 1) % 5000; return base + nextId }

    /* ================= MM-P144: Sing ================= */

    /** The pad being sung into, -1 when Sing is off. */
    var singPad by mutableIntStateOf(-1)
        private set
    /** The note it hears (the voice's own pitch, nearest semitone), "" when quiet. */
    var singHeard by mutableStateOf("")
        private set
    /** The note it plays (snapped to the key), "" when none. */
    var singPlays by mutableStateOf("")
        private set
    /** Headphones were in when Sing started (else the line over the keys asks for them). */
    var singPhones by mutableStateOf(true)
        private set
    private val singEar = SingEar()
    private var singId = -1
    private var heardInt = -1

    fun switchSing(pad: Int) {
        if (singPad == pad) { stopSing(); return }
        if (singPad >= 0) stopSing()
        if (pad < 0 || pad >= s.project.kit.size || s.project.kit[pad].isEmpty()) { s.say("Sing plays a pad's sound. Pick a pad with a sound first."); return }
        busyWhy()?.let { s.say(it); return }
        if (!hasMic()) { askedPad = pad; s.askMicFor = MIC_FOR_SING; return }
        if (beatListening) stopBeat()
        if (testing) endTest(false)
        if (liveOn) switchLive(false)
        if (s.mouthOn) s.switchMouth(false)
        singEar.reset()
        singEar.root = s.project.root; singEar.scale = s.project.scale
        tr.gateDb = s.mouthGate
        tr.wantPitch = true
        tr.singEar = singEar
        if (!mic.start()) { tr.singEar = null; tr.wantPitch = false; s.say("The mic would not open. Another app may be using it."); return }
        singPad = pad
        singPhones = headphones()
        s.notes.trail("sing on pad ${pad + 1}")
        s.say(if (singPhones) "Sing: each note plays pad ${pad + 1} in the key. Rec writes them where you sang them."
            else "Sing is listening. Put on headphones, or the mic hears the app and plays along with it.")
    }

    fun stopSing() {
        if (singPad < 0) return
        if (singId >= 0) { s.engine.up(singId); singId = -1 }
        tr.singEar = null
        tr.wantPitch = false
        if (!s.mouthOn) mic.stop()
        s.notes.trail("sing off")
        singPad = -1; singHeard = ""; singPlays = ""; heardInt = -1
    }

    private fun singTick() {
        if (!mic.running) { stopSing(); s.say("The mic stopped."); return }
        val pad = singPad
        singEar.root = s.project.root; singEar.scale = s.project.scale
        while (singEar.next()) {
            if (singEar.outOn) {
                if (singId >= 0) s.engine.up(singId)
                val p = Theory.foldP(singEar.outNote - 60)
                singId = newId(SING_ID)
                s.engine.downAt(singId, pad, intArrayOf(p), true, singEar.outVel, singEar.outNanos)
                singPlays = Theory.noteName(p)
            } else if (singId >= 0) {
                s.engine.upAt(singId, singEar.outNanos)
                singId = -1
                singPlays = ""
            }
        }
        val h = singEar.heardMidi
        val hi = if (h < 0) -1 else kotlin.math.round(h).toInt()
        if (hi != heardInt) { heardInt = hi; singHeard = if (hi < 0) "" else SingEar.name(hi) }
    }

    /** Tests: a sung note as if the ear had heard it, started at atNanos (on) or ended there (off). */
    fun singNote(pad: Int, midi: Int, on: Boolean, atNanos: Long, vel: Float = .8f) {
        if (on) {
            if (singId >= 0) s.engine.up(singId)
            singId = newId(SING_ID)
            s.engine.downAt(singId, pad, intArrayOf(Theory.foldP(midi - 60)), true, vel, atNanos)
        } else if (singId >= 0) { s.engine.upAt(singId, atNanos); singId = -1 }
    }

    /* ================= MM-P145: Beatbox ================= */

    /** The drums you can train: the first three are asked for, the last two are yours if you want them. */
    val drumNames = listOf("Kick", "Snare", "Hi-hat", "Clap", "Other")
    /** The trained takes: (drum, its five measures). */
    val takes = mutableStateListOf<Pair<Int, FloatArray>>()
    /** The pad each drum plays. */
    val drumPads = mutableStateListOf<Int>()
    /** The Beatbox card is open under the pads. */
    var beatCard by mutableStateOf(false)
    /** Beatbox is listening and playing. */
    var beatOn by mutableStateOf(false)
        private set
    /** The drum being trained now, -1 when none; and how many of its five takes are in. */
    var training by mutableIntStateOf(-1)
        private set
    var trainCount by mutableIntStateOf(0)
        private set
    /** The last hit it heard: a drum's name, or "?" when it was not sure. */
    var lastHit by mutableStateOf("")
        private set
    var lastHitAt by mutableStateOf(0L)
        private set
    /** How often a take is named right when it is left out of the training (NaN before there is any). */
    var accuracy by mutableFloatStateOf(Float.NaN)
        private set
    val drumAccuracy = mutableStateListOf<Float>()
    private var model: DrumModel? = null
    private val drumEar by lazy { DrumEar(tr.rate) }
    private val beatListening: Boolean get() = beatOn || training >= 0

    init {
        DrumModel.load(prefs.getString("beatTakes", null))?.let { (names, t) -> if (names.size == drumNames.size) takes.addAll(t) }
        val pads = (prefs.getString("beatPads", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }
        for (d in drumNames.indices) drumPads.add(pads.getOrNull(d)?.takeIf { it in 0 until Project.NPADS } ?: -1)
        rebuild()
    }

    /** Takes in for a drum. */
    fun takesOf(d: Int): Int = takes.count { it.first == d }
    /** Kick, snare and hat each have their five takes. */
    val trained: Boolean get() = (0..2).all { takesOf(it) >= TAKES }

    /** The pad a drum plays: the one you set, or the first pad whose sound is that kind. */
    fun padOf(d: Int): Int {
        val set = drumPads.getOrElse(d) { -1 }
        if (set >= 0 && s.project.kit.getOrElse(set) { "" }.isNotEmpty()) return set
        val kit = s.project.kit
        val want = when (d) { 0 -> "kick"; 1 -> "snare"; 2 -> "hat"; 3 -> "clap"; else -> "perc" }
        for (i in kit.indices) {
            val k = kit[i]; if (k.isEmpty()) continue
            val snd = s.lib.sound(k)
            if (snd?.type == want || s.lib.titleOf(k).lowercase().contains(if (d == 2) "hat" else want)) return i
        }
        val start = s.bank * Project.BANK
        return (start + d).coerceAtMost(kit.size - 1)
    }

    /** Step a drum's pad to the next pad with a sound. */
    fun nextPad(d: Int) {
        val kit = s.project.kit
        var p = padOf(d)
        for (n in 1..kit.size) { val q = (p + n) % kit.size; if (kit[q].isNotEmpty()) { p = q; break } }
        drumPads[d] = p
        prefs.edit().putString("beatPads", drumPads.joinToString(",")).apply()
    }

    /** The Beatbox key: opens the card (and closes it again). */
    fun beatKey() {
        beatCard = !beatCard
        s.notes.trail("beatbox card ${if (beatCard) "open" else "shut"}")
        if (!beatCard && training >= 0) { training = -1; if (!beatOn) stopBeatMic() }
    }

    /** Listen and play the trained drums, or stop. */
    fun switchBeat(v: Boolean = !beatOn) {
        if (!v) { stopBeat(); return }
        if (!trained) { beatCard = true; s.say("Train your kick, snare and hi-hat first: five of each."); return }
        if (!startBeatMic()) { if (!hasMic()) askedDrum = -1; return }
        beatOn = true
        s.notes.trail("beatbox on")
        if (!headphones()) s.say("Beatbox is listening. Headphones help: then it never hears the pads it plays.")
    }

    fun stopBeat() {
        beatOn = false; training = -1
        stopBeatMic()
    }

    private fun startBeatMic(): Boolean {
        if (tr.drumEar != null && mic.running) return true
        busyWhy()?.let { s.say(it); return false }
        if (!hasMic()) { s.askMicFor = MIC_FOR_BEATBOX; return false }
        if (singPad >= 0) stopSing()
        if (testing) endTest(false)
        if (liveOn) switchLive(false)
        if (s.mouthOn) s.switchMouth(false)
        drumEar.gateDb = s.mouthGate
        drumEar.model = if (training >= 0) null else model
        tr.drumEar = drumEar
        if (!mic.start()) { tr.drumEar = null; s.say("The mic would not open. Another app may be using it."); return false }
        drumEar.clear()
        return true
    }

    private fun stopBeatMic() {
        tr.drumEar = null
        if (!s.mouthOn && singPad < 0) mic.stop()
    }

    /** Train one drum: its old takes go and the next five noises are its new ones. The others keep theirs. */
    fun train(d: Int) {
        if (d !in drumNames.indices) return
        if (training == d) { training = -1; if (!beatOn) stopBeatMic(); return }
        if (!hasMic()) { askedDrum = d; s.askMicFor = MIC_FOR_BEATBOX; return }
        val wasOn = beatOn
        training = d
        trainCount = 0
        if (!startBeatMic()) { training = -1; return }
        if (wasOn) beatOn = true
        drumEar.model = null
        drumEar.clear()
        takes.removeAll { it.first == d }
        s.notes.trail("beatbox train ${drumNames[d]}")
        s.say("Make your ${drumNames[d].lowercase()} noise five times.")
    }

    /** Tests: a drum trained from measures made elsewhere (the engine test makes them from synthetic noises). */
    fun trainWith(d: Int, feats: List<FloatArray>) {
        takes.removeAll { it.first == d }
        for (f in feats) takes.add(d to f.copyOf())
        save(); rebuild()
    }

    /** Clear one drum's takes. */
    fun forget(d: Int) {
        takes.removeAll { it.first == d }
        save(); rebuild()
    }

    private fun beatTick() {
        if (!mic.running) { stopBeat(); s.say("The mic stopped."); return }
        while (drumEar.next()) {
            val t = training
            if (t >= 0) {
                takes.add(t to drumEar.outFeat.copyOf())
                trainCount++
                hitPad(padOf(t), drumEar.outVel, drumEar.outNanos, false)
                lastHit = drumNames[t]; lastHitAt = nanoTime()
                if (trainCount >= TAKES) {
                    training = -1
                    save(); rebuild()
                    drumEar.model = model
                    val a = drumAccuracy.getOrNull(t)
                    s.say("${drumNames[t]} trained." + (if (a != null && !a.isNaN()) " It knew it ${(a * 100).toInt()}% of the time." else ""))
                    if (!beatOn) { stopBeatMic(); return }
                }
                continue
            }
            if (!beatOn) continue
            val d = drumEar.outDrum
            lastHitAt = nanoTime()
            if (d < 0) { lastHit = "?"; continue }
            lastHit = drumNames.getOrElse(d) { "?" }
            hitPad(padOf(d), drumEar.outVel, drumEar.outNanos, true)
        }
    }

    /** A drum heard on the mic plays its pad now; with Rec on, it is written where you made the noise. */
    fun hitPad(pad: Int, vel: Float, atNanos: Long, rec: Boolean) {
        if (pad < 0 || pad >= s.project.kit.size || s.project.kit[pad].isEmpty()) return
        val id = newId(DRUM_ID)
        s.engine.downAt(id, pad, intArrayOf(0), false, vel, if (rec) atNanos else nanoTime())
        pendingUps.add(id); pendingAt.add(nanoTime() + 150_000_000L)
    }

    private fun save() { prefs.edit().putString("beatTakes", DrumModel.save(drumNames, takes.toList())).apply() }

    private fun rebuild() {
        val m = if (takes.isEmpty()) null else DrumModel(drumNames, takes.toList())
        model = m
        if (m == null) { accuracy = Float.NaN; drumAccuracy.clear(); return }
        val (all, per) = m.accuracy()
        accuracy = all
        drumAccuracy.clear(); drumAccuracy.addAll(per.toList())
    }

    /* ================= MM-P119: the delay test and live play ================= */

    private val live: LiveMicIn? by lazy { plat.liveMic(s.rate) }
    private val rig: LiveRig by lazy { LiveRig(s.rate) }
    /** This phone can try live play at all. */
    val liveCan: Boolean get() = live != null

    /** The delay test is listening. */
    var testing by mutableStateOf(false)
        private set
    /** The last test's numbers in ms (round trip, mic, waiting, out), -1 before there is one. */
    var testMs by mutableFloatStateOf(prefs.getFloat("liveTestMs", -1f))
        private set
    var testParts by mutableStateOf(prefs.getString("liveTestParts", "") ?: "")
        private set
    /** Where the sound came out during the last test: "wired", "usb", "bluetooth", "speaker" or "". */
    var testRoute by mutableStateOf(prefs.getString("liveTestRoute", "") ?: "")
        private set
    /** What the last test means, in a line. */
    var testVerdict by mutableStateOf(prefs.getString("liveTestVerdict", "") ?: "")
        private set
    /** Live play is on: the mic is playing through the pedals and Vox. */
    var liveOn by mutableStateOf(false)
        private set
    /** Live play's meter, 0..1, and the little gaps counted since it started. */
    var liveLevel by mutableFloatStateOf(0f)
        private set
    var liveGaps by mutableIntStateOf(0)
        private set
    /** Pedals and organs that are on but only play on takes. */
    var liveSkips by mutableStateOf("")
        private set
    /** A take is being kept from the live mic (Rec in the Pedal Station or Vox while live play is on). */
    val liveTaking: Boolean get() = liveOn && rig.capturing
    private var takeTo = -1

    /** The last test passed: under the limit on wired or USB headphones. */
    val testPassed: Boolean get() = testMs in 0f..LIVE_LIMIT_MS && (testRoute == "wired" || testRoute == "usb")

    private var testStart = 0L
    private val inSamples = ArrayList<Double>()
    private val waitSamples = ArrayList<Double>()
    private val outSamples = ArrayList<Double>()

    /** Run the delay test: two seconds of the mic open, timed by the phone's own audio clocks. */
    fun startTest() {
        if (testing) { endTest(false); return }
        val lm = live ?: run { s.say("This phone has no fast audio input, so live play stays record-then-hear."); return }
        busyWhy()?.let { s.say(it); return }
        if (!hasMic()) { askedLive = false; s.askMicFor = MIC_FOR_LIVE; return }
        if (singPad >= 0) stopSing()
        if (beatListening) stopBeat()
        if (s.mouthOn) s.switchMouth(false)
        val keepLive = liveOn
        if (!lm.isOpen && !lm.open()) { s.say("The mic would not open. Another app may be using it."); return }
        rig.source = lm
        if (!keepLive) rig.on = false
        s.engine.live = rig
        inSamples.clear(); waitSamples.clear(); outSamples.clear()
        testStart = nanoTime()
        testing = true
        s.notes.trail("delay test")
    }

    private fun testTick() {
        val lm = live ?: return endTest(false)
        val inMs = lm.inputMs()
        if (inMs >= 0) inSamples.add(inMs)
        if (rig.blocks > 10) waitSamples.add(rig.waitFrames * 1000.0 / s.rate)
        val o = s.audio.outputMs
        if (o >= 0) outSamples.add(o)
        if (nanoTime() - testStart > 2_000_000_000L) endTest(true)
    }

    private fun median(a: List<Double>): Double = if (a.isEmpty()) -1.0 else a.sorted()[a.size / 2]

    private fun endTest(done: Boolean) {
        testing = false
        val lm = live
        if (done && lm != null) {
            val inMs = median(inSamples); val wait = median(waitSamples); val out = median(outSamples)
            val route = lm.route()
            testRoute = route
            if (inMs < 0 || out < 0) {
                testMs = -1f
                testParts = ""
                testVerdict = if (inMs < 0) "The mic gave no clock times on this phone, so there is no real number. Live play stays off." else "The speaker gave no clock times yet. Play something and run it again."
            } else {
                val total = (inMs + maxOf(0.0, wait) + out).toFloat()
                testMs = total
                testParts = "mic ${inMs.toInt()} + waiting ${maxOf(0.0, wait).toInt()} + out ${out.toInt()} ms"
                testVerdict = when {
                    route == "bluetooth" -> "Bluetooth adds a delay you can hear. Plug in wired headphones for live play."
                    route == "speaker" -> "On the speaker the mic hears itself. Plug in wired headphones and test again."
                    total <= LIVE_LIMIT_MS -> "Fast enough. Switch on Hear me live."
                    else -> "Over ${LIVE_LIMIT_MS.toInt()} ms: you would hear yourself late. Record, then hear, stays the way."
                }
            }
            prefs.edit().putFloat("liveTestMs", testMs).putString("liveTestParts", testParts).putString("liveTestRoute", testRoute).putString("liveTestVerdict", testVerdict).apply()
            s.notes.trail("delay test ${testMs.toInt()} ms ($testParts) on $route, ${lm.mode}")
        }
        if (!liveOn) closeLive()
    }

    private fun closeLive() {
        s.engine.live = null
        rig.on = false
        live?.close()
    }

    /** Hear me live: the mic through the pedals and Vox, once the delay test has passed on these headphones. */
    fun switchLive(v: Boolean = !liveOn) {
        if (!v) {
            if (!liveOn) return
            if (rig.capturing) finishTake()
            liveOn = false
            closeLive()
            s.notes.trail("live off")
            return
        }
        if (liveOn) return
        val lm = live ?: run { s.say("This phone has no fast audio input, so live play stays record-then-hear."); return }
        if (!testPassed) { s.say("Run the delay test first, with wired headphones in."); return }
        val route = lm.route()
        if (route != testRoute) { s.say("The headphones changed since the test. Run it again."); return }
        busyWhy()?.let { s.say(it); return }
        if (!hasMic()) { askedLive = true; s.askMicFor = MIC_FOR_LIVE; return }
        if (singPad >= 0) stopSing()
        if (beatListening) stopBeat()
        if (s.mouthOn) s.switchMouth(false)
        if (!lm.isOpen && !lm.open()) { s.say("The mic would not open. Another app may be using it."); return }
        pushSettings(true)
        rig.source = lm
        rig.gaps = 0
        rig.on = true
        s.engine.live = rig
        liveOn = true
        gapsAtStart = 0
        s.notes.trail("live on, ${lm.mode}")
    }
    private var gapsAtStart = 0
    private var settingsKey = ""
    private var liveFrames = 0

    private fun liveTick() {
        val lm = live ?: return
        liveFrames++
        if (liveFrames % 6 == 0) pushSettings(false)
        if (kotlin.math.abs(rig.level - liveLevel) > .02f) liveLevel = rig.level
        if (rig.gaps != liveGaps) liveGaps = rig.gaps
        if (rig.capturing && rig.captureFull) finishTake()
        // every second: the headphones came out, or the mic stopped
        if (liveFrames % 60 == 0) {
            val r = lm.route()
            if (r == "speaker" || r == "bluetooth") { switchLive(false); s.say("Live play stopped: the headphones came out."); return }
            if (lm.trouble() >= 1000) { switchLive(false); s.say("Live play stopped: the mic stopped."); return }
        }
    }

    private fun pushSettings(force: Boolean) {
        val key = s.pedalOn.joinToString(",") + "|" + s.pedalKnobs.entries.joinToString(";") { (k, v) -> k + v.joinToString(",") } + "|" +
            s.voxOn.joinToString(",") + "|" + s.voxKnobs.entries.joinToString(";") { (k, v) -> k + v.joinToString(",") } + "|" + s.project.bpm
        if (!force && key == settingsKey) return
        settingsKey = key
        rig.set(s.pedalOn.toList(), s.pedalKnobs.toMap(), s.voxOn.toList(), s.voxKnobs.toMap(), s.project.bpm, 1f)
        val skipped = (s.pedalOn + s.voxOn).filter { !rig.plays(it) }
        val names = skipped.map { id -> com.tideclock.messmachine.engine.Pedals.pedal(id)?.name ?: com.tideclock.messmachine.engine.Vox.organ(id)?.name ?: id }
        liveSkips = names.joinToString(", ")
    }

    /**
     * Rec in the Pedal Station or Vox while live play is on: the take comes from the live mic you are hearing (dry; the
     * pedals or organs go on it as on any take). Tap once to start, again to stop. True when it handled the tap.
     */
    fun liveTake(pad: Int): Boolean {
        if (!liveOn) return false
        if (rig.capturing) { finishTake(); return true }
        takeTo = pad
        rig.captureStart(30)
        s.notes.trail("live take onto pad ${pad + 1}")
        return true
    }

    private fun finishTake() {
        val data = rig.captureStop()
        val pad = takeTo
        takeTo = -1
        s.liveTakeDone(if (data.size < s.rate / 20) null else com.tideclock.messmachine.engine.Sample("mic", data, s.rate), pad)
    }

    /** Is something plugged in that the mic will not hear (wired, USB or Bluetooth headphones)? */
    fun headphones(): Boolean { val r = live?.route() ?: return false; return r == "wired" || r == "usb" || r == "bluetooth" }

    companion object {
        /** The round trip live play allows, in ms (the card's "under about 30 ms"). */
        const val LIVE_LIMIT_MS = 30f
        /** Takes each drum needs. */
        const val TAKES = 5
        private const val SING_ID = 900_000
        private const val DRUM_ID = 910_000
    }
}
