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
    private fun busyWhy(): String? = if (s.micOn) s.micBusy(s.micHolder()) else null

    /** Which of these has the mic, in a word or two (for the one busy line), or null. */
    fun holder(): String? = when {
        singPad >= 0 -> "Sing"
        beatListening -> "Beatbox"
        testing -> "the delay test"
        liveOn -> "live play"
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
        s.jam.yieldMic()  // MM-P235
        if (singPad >= 0) stopSing()
        if (beatListening) stopBeat()
        if (testing) endTest(false)
        if (liveOn) switchLive(false)
    }

    /** Every frame, from AppState.tick. */
    fun tick() {
        if (singPad >= 0) singTick()
        if (beatListening) beatTick()
        if (litPad >= 0 && nanoTime() > litUntil) litPad = -1
        if (testing) testTick()
        if (liveOn) liveTick()
        if (pendingUps.isNotEmpty()) {
            val now = nanoTime()
            var i = 0
            while (i < pendingUps.size) { if (now >= pendingAt[i]) { s.engine.upAt(pendingUps[i], now); pendingUps.removeAt(i); pendingAt.removeAt(i) } else i++ }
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
        s.stopTunerNow()
        singEar.reset()
        singEar.root = s.project.root; singEar.scale = s.project.scale
        tr.gateDb = s.mouthGate
        tr.wantPitch = true
        tr.singEar = singEar
        if (!mic.start()) { tr.singEar = null; tr.wantPitch = false; s.say("The mic would not open. Another app may be using it."); return }
        singPad = pad
        singQuietFrom = nanoTime(); singQuiet = false; singLevel = 0f
        singPhones = headphones()
        s.notes.trail("sing on pad ${pad + 1}")
        s.say(if (singPhones) "Sing: each note plays pad ${pad + 1} in the key. Rec writes them where you sang them."
            else "Sing is listening. Put on headphones, or the mic hears the app and plays along with it.")
    }

    fun stopSing() {
        if (singPad < 0) return
        // fix list F6: Sing's note ends go by the clock like its starts (the Rec trim is the touch screen's, not the mic's)
        if (singId >= 0) { s.engine.upAt(singId, nanoTime()); singId = -1 }
        tr.singEar = null
        tr.wantPitch = false
        if (!s.mouthOn) mic.stop()
        s.notes.trail("sing off")
        singPad = -1; singHeard = ""; singPlays = ""; heardInt = -1; singQuiet = false; singLevel = 0f
    }

    /** MM-P144 (Dec 19 review): how loud the voice is, 0..1 on the same scale as [singGate], for the sliver over the keys. */
    var singLevel by mutableFloatStateOf(0f)
        private set
    /** Where the gate sits on that scale: under it, Sing does not hear you. */
    val singGate: Float get() = levelOf(tr.gateDb)
    /** Two seconds under the gate: the line says to sing louder or come closer. */
    var singQuiet by mutableStateOf(false)
        private set
    private var singQuietFrom = 0L
    private fun levelOf(db: Float): Float = ((db + 70f) / 60f).coerceIn(0f, 1f)

    private fun singTick() {
        if (!mic.running) { stopSing(); s.say("The mic stopped."); return }
        val pad = singPad
        singEar.root = s.project.root; singEar.scale = s.project.scale
        singEar.dir = if (s.project.forceKey) s.project.forceDir else 0  // MM-P176: Force into key's way
        while (singEar.next()) {
            if (singEar.outOn) {
                if (singId >= 0) s.engine.upAt(singId, singEar.outNanos)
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
        val d = tr.db
        val lv = levelOf(d)
        if (kotlin.math.abs(lv - singLevel) > .02f) singLevel = lv
        val now = nanoTime()
        if (d > tr.gateDb) { singQuietFrom = now; if (singQuiet) singQuiet = false }
        else if (!singQuiet && now - singQuietFrom > 2_000_000_000L) singQuiet = true
        val h = singEar.heardMidi
        val hi = if (h < 0) -1 else kotlin.math.round(h).toInt()
        if (hi != heardInt) { heardInt = hi; singHeard = if (hi < 0) "" else SingEar.name(hi) }
    }

    /** Tests (MM-P174): Sing marked as listening on a pad with no mic opened (the test machine has none). */
    fun singPretend(pad: Int) { singPad = pad }

    /** Tests: a sung note as if the ear had heard it, started at atNanos (on) or ended there (off). */
    fun singNote(pad: Int, midi: Int, on: Boolean, atNanos: Long, vel: Float = .8f) {
        if (on) {
            if (singId >= 0) s.engine.upAt(singId, atNanos)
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

    /**
     * The pad a drum plays: the one you set, or the first pad whose sound is that kind: by its name first (a clap is
     * filed with the snares), then by its type, the library's or the one the app guessed for a mic take or an import
     * (SoundTypes), so a kick you recorded yourself is found too.
     */
    fun padOf(d: Int): Int {
        val set = drumPads.getOrElse(d) { -1 }
        if (set >= 0 && s.project.kit.getOrElse(set) { "" }.isNotEmpty()) return set
        val kit = s.project.kit
        val word = when (d) { 0 -> "kick"; 1 -> "snare"; 2 -> "hat"; 3 -> "clap"; else -> "perc" }
        val type = when (d) { 0 -> "kick"; 1, 3 -> "snare"; 2 -> "hat"; else -> "perc" }
        for (i in kit.indices) { val k = kit[i]; if (k.isNotEmpty() && s.lib.titleOf(k).lowercase().contains(word)) return i }
        // a clap with no pad named for it takes the second snare-type pad, so it does not land on the snare's
        var skip = if (d == 3) 1 else 0
        for (i in kit.indices) {
            val k = kit[i]; if (k.isEmpty()) continue
            if (s.types.typeOf(k) == type) { if (skip-- <= 0) return i }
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
        if (!beatCard && training >= 0) { cancelTraining(); if (!beatOn) stopBeatMic() }
    }

    /** Listen and play the trained drums, or stop. */
    fun switchBeat(v: Boolean = !beatOn) {
        if (!v) { stopBeat(); return }
        if (!trained) { beatCard = true; s.say("Train your kick, snare and hi-hat first: five of each."); return }
        if (!startBeatMic()) { if (!hasMic()) askedDrum = -1; return }
        beatOn = true
        s.notes.trail("beatbox on")
        if (!headphones()) s.say("Beatbox is listening. It works on the speaker and ignores the app's own sound, but headphones are best.")
    }

    fun stopBeat() {
        beatOn = false
        if (training >= 0) cancelTraining()
        stopBeatMic()
    }

    /**
     * A retrain stopped before its fifth noise: the drum keeps the takes it had (they are only replaced once all five new
     * ones are in), and the ear goes back to naming hits.
     */
    private fun cancelTraining() {
        training = -1; newTakes.clear()
        drumEar.model = model
    }

    private fun startBeatMic(): Boolean {
        if (tr.drumEar != null && mic.running) return true
        busyWhy()?.let { s.say(it); return false }
        if (!hasMic()) { s.askMicFor = MIC_FOR_BEATBOX; return false }
        if (singPad >= 0) stopSing()
        if (testing) endTest(false)
        if (liveOn) switchLive(false)
        if (s.mouthOn) s.switchMouth(false)
        s.stopTunerNow()
        val g = wireEar()
        if (!mic.start()) { tr.drumEar = null; drumEar.echo = null; g.on = false; s.say("The mic would not open. Another app may be using it."); return false }
        drumEar.clear()
        return true
    }

    /** The ear wired to the mic tracker and the engine's echo guard (the mic itself is opened by the caller). */
    private fun wireEar(): com.tideclock.messmachine.engine.EchoGuard {
        drumEar.gateDb = s.mouthGate
        drumEar.model = if (training >= 0) null else model
        // MM-P148: the engine keeps the app's own sound while Beatbox listens, so the speaker playing back never counts
        val g = s.engine.echo
        g.restore(prefs.getString("beatEcho", null))
        g.resetCounts()
        g.outDelayNanos = outDelayNanos()
        g.on = true
        drumEar.echo = g
        tr.drumEar = drumEar
        return g
    }

    /**
     * Tests (the test phone has no mic): Beatbox listening, or training drum [train], with the ear wired exactly as for the
     * mic. The test feeds the mic tracker itself and calls [takeHits], as each frame does.
     */
    fun listenForTest(train: Int = -1) {
        training = train; trainCount = 0; newTakes.clear()
        if (train < 0) beatOn = true
        wireEar()
        drumEar.clear()
    }

    private fun stopBeatMic() {
        tr.drumEar = null
        val g = s.engine.echo
        if (g.on) {
            g.on = false
            if (g.learned > 50) prefs.edit().putString("beatEcho", g.save()).apply()
            s.notes.trail("beatbox ignored ${g.echoes} of the app's own sounds, let ${g.passed} through")
        }
        drumEar.echo = null
        if (!s.mouthOn && singPad < 0) mic.stop()
    }

    /** MM-P148: the output's delay from its own clock, for the echo guard (-1 when not known yet). */
    private fun outDelayNanos(): Long = s.audio.outputMs.let { if (it >= 0) (it * 1e6).toLong() else -1L }

    /** MM-P148: the pad a training noise (or a hit) lights for a moment; -1 when none. Training plays no sound. */
    var litPad by mutableIntStateOf(-1)
        private set
    private var litUntil = 0L
    private fun lightPad(pad: Int) { litPad = pad; litUntil = nanoTime() + 180_000_000L }

    /** The new takes of the drum being trained; they replace its old ones only when all five are in. */
    private val newTakes = ArrayList<FloatArray>()

    /** Train one drum: the next five noises are its new takes (the old ones stay until the fifth is in). The others keep theirs. */
    fun train(d: Int) {
        if (d !in drumNames.indices) return
        if (training == d) { cancelTraining(); if (!beatOn) stopBeatMic(); return }
        if (!hasMic()) { askedDrum = d; s.askMicFor = MIC_FOR_BEATBOX; return }
        val wasOn = beatOn
        training = d
        trainCount = 0
        newTakes.clear()
        if (!startBeatMic()) { training = -1; return }
        if (wasOn) beatOn = true
        drumEar.model = null
        drumEar.clear()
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
        s.engine.echo.outDelayNanos = outDelayNanos()
        takeHits()
    }

    /**
     * The hits the ear heard since the last frame: the app's own sound is dropped, a training noise is kept silently, a
     * named drum plays its pad. Each frame while Beatbox listens (tests call it after feeding the tracker).
     */
    fun takeHits() {
        while (drumEar.next()) {
            // MM-P148: only the app's own sound coming back through the speaker: never a take, never a hit
            if (drumEar.outEcho) continue
            val t = training
            if (t >= 0) {
                if (trainingNoise(t, drumEar.outFeat)) return
                continue
            }
            if (!beatOn) continue
            val d = drumEar.outDrum
            lastHitAt = nanoTime()
            // not sure: it plays nothing (the card's rule), but its best guess flashes by the Beatbox key ("kick?")
            if (d < 0) { val b = drumEar.outBest; lastHit = if (b in drumNames.indices) drumNames[b].lowercase() + "?" else "?"; continue }
            lastHit = drumNames.getOrElse(d) { "?" }
            val pad = padOf(d)
            hitPad(pad, drumEar.outVel, drumEar.outNanos, true)
            // MM-P148: until that sound has played out, a mic hit must be clearly louder than it to count (no echo chains)
            s.engine.echo.fired(nanoTime() + s.engine.echo.delay(), soundNanos(pad), drumEar.outEnergy)
        }
    }

    /**
     * MM-P148: a training noise for drum t. Silent (Tyler: "it should trigger but not make a sound"): its pad lights and
     * the mouth snaps, nothing plays, nothing is written. True when that was the fifth and listening stopped with it.
     * Tests call it directly.
     */
    fun trainingNoise(t: Int, feat: FloatArray): Boolean {
        newTakes.add(feat.copyOf())
        trainCount++
        lightPad(padOf(t))
        lastHit = drumNames[t]; lastHitAt = nanoTime()
        if (trainCount >= TAKES) {
            training = -1
            takes.removeAll { it.first == t }
            for (f in newTakes) takes.add(t to f)
            newTakes.clear()
            save(); rebuild()
            drumEar.model = model
            val a = drumAccuracy.getOrNull(t)
            s.say("${drumNames[t]} trained." + (if (a != null && !a.isNaN()) " It knew it ${(a * 100).toInt()}% of the time." else ""))
            if (!beatOn) { stopBeatMic(); return true }
        }
        return false
    }

    /** How long a pad's sound lasts, for the echo rule (a synth or a sound not loaded yet: half a second; at most 2 s). */
    private fun soundNanos(pad: Int): Long {
        val smp = s.lib.get(s.project.kit.getOrElse(pad) { "" })
        val sec = smp?.seconds() ?: .5
        return (sec.coerceIn(.05, 2.0) * 1e9).toLong()
    }

    /** A drum heard on the mic plays its pad now; with Rec on, it is written where you made the noise. */
    fun hitPad(pad: Int, vel: Float, atNanos: Long, rec: Boolean) {
        if (pad < 0 || pad >= s.project.kit.size || s.project.kit[pad].isEmpty()) return
        val id = newId(DRUM_ID)
        lightPad(pad)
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

    private val realLive: LiveMicIn? by lazy { plat.liveMic(s.rate) }
    /** Tests only: a stand-in live mic (the big test has no real one). Set before live play or the delay test starts. */
    var liveMicFake: LiveMicIn? = null
    private val live: LiveMicIn? get() = liveMicFake ?: realLive
    private val rig: LiveRig by lazy { LiveRig(s.rate) }
    /** This phone can try live play at all. */
    val liveCan: Boolean get() = live != null

    /*
     * MM-P214: the Mic level (dB, -12 to +18) and the input lamp. The level is a gain on the live mic before every effect;
     * the lamp lights red for a moment when the mic, after the level, reaches full scale (before any effect).
     */
    var micDb by mutableFloatStateOf(prefs.getFloat("liveMicDb", 0f).coerceIn(MIC_DB_MIN, MIC_DB_MAX))
        private set
    fun setMicLevel(db: Float) {
        micDb = (kotlin.math.round(db * 2f) / 2f).coerceIn(MIC_DB_MIN, MIC_DB_MAX)
        prefs.edit().putFloat("liveMicDb", micDb).apply()
        rig.inGain = gainOf(micDb)
    }
    private fun gainOf(db: Float): Float = kotlin.math.exp(db / 20.0 * kotlin.math.ln(10.0)).toFloat()
    /** The mic's peak before the effects (0..1+), for the input lamp. */
    var inPeak by mutableFloatStateOf(0f)
        private set
    /** The input lamp is red (the mic reached full scale in the last third of a second). */
    var inClip by mutableStateOf(false)
        private set
    private var clipsSeen = 0
    private var clipUntil = 0L

    /** The delay test is listening. */
    var testing by mutableStateOf(false)
        private set
    /** The last test's numbers in ms (round trip, mic, waiting, out), -1 before there is one. */
    var testMs by mutableFloatStateOf(prefs.getFloat("liveTestMs", -1f))
        private set
    var testParts by mutableStateOf(prefs.getString("liveTestParts", "") ?: "")
        private set
    /**
     * MM-P147: where the output delay went during the last test (the phone's own part, the app's ring and device buffer,
     * growth, sharing and performance mode of the output and the mic, reopens), "" where the platform cannot say.
     */
    var testChain by mutableStateOf(prefs.getString("liveTestChain", "") ?: "")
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
    /** A line about live play's limits for what is on (the live Throat is looser than on a take), "" when none. */
    var liveNote by mutableStateOf("")
        private set
    /** A take is being kept from the live mic (Rec in the Pedal Station or Vox while live play is on). */
    val liveTaking: Boolean get() = liveOn && rig.capturing
    private var takeTo = -1

    /**
     * The last test lets live play on: under [LIVE_MAX_MS] on wired or USB headphones. MM-P212: up to [LIVE_LIMIT_MS] is
     * a clean pass; from there to [LIVE_MAX_MS] it works with one plain warning ([testLate]).
     */
    val testPassed: Boolean get() = testMs in 0f..LIVE_MAX_MS && (testRoute == "wired" || testRoute == "usb")
    /** MM-P212: the test passed, but late enough that fast rhythm will feel loose. */
    val testLate: Boolean get() = testPassed && testMs > LIVE_LIMIT_MS
    /** MM-P212: why Hear me live will not switch on right now, in one plain line; null when it can. */
    fun liveBlockedWhy(): String? {
        if (liveOn) return null
        if (live == null) return "This phone has no fast audio input, so live play stays record-then-hear."
        val ms = testMs.toInt()
        return when {
            testMs < 0f -> "Run the delay test first (Pool, Hear yourself live), with wired headphones in."
            testRoute == "bluetooth" -> "The last delay test was on Bluetooth, which is too slow to play live. Plug in wired headphones and test again."
            testRoute == "speaker" -> "The last delay test was on the speaker. Plug in wired headphones and test again."
            testRoute != "wired" && testRoute != "usb" -> "Run the delay test with wired headphones in."
            testMs > LIVE_MAX_MS -> "The last delay test read $ms ms. Over ${LIVE_MAX_MS.toInt()} ms you would hear yourself too late. Record, then hear, stays the way."
            else -> null
        }
    }
    /** MM-P212: what a test result means, in a line. */
    private fun verdictFor(total: Float, route: String): String = when {
        route == "bluetooth" -> "Bluetooth adds a delay you can hear. Plug in wired headphones for live play."
        route == "speaker" -> "On the speaker the mic hears itself. Plug in wired headphones and test again."
        total <= LIVE_LIMIT_MS -> "Fast enough. Switch on Hear me live."
        total <= LIVE_MAX_MS -> "You will hear yourself about ${total.toInt()} ms late: fine for pads and sound, tight for fast rhythm."
        else -> "Over ${LIVE_MAX_MS.toInt()} ms: you would hear yourself late. Record, then hear, stays the way."
    }
    init {
        // MM-P212: a result kept from before the 60 ms band gets today's wording (it used to say over 30 ms is too slow)
        if (testMs >= 0f && (testRoute == "wired" || testRoute == "usb")) testVerdict = verdictFor(testMs, testRoute)
    }
    /** Tests only, and the delay test's end: keep a result as if a test had just measured it. */
    fun keepTestResult(ms: Float, route: String, parts: String = "") {
        testMs = ms; testRoute = route; testParts = parts
        testVerdict = if (ms < 0f) testVerdict else verdictFor(ms, route)
        prefs.edit().putFloat("liveTestMs", testMs).putString("liveTestParts", testParts).putString("liveTestRoute", testRoute).putString("liveTestVerdict", testVerdict).apply()
    }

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
        s.stopTunerNow()
        val keepLive = liveOn
        if (!lm.isOpen && !lm.open()) { s.say("The mic would not open. Another app may be using it."); return }
        if (!keepLive) rig.attach(lm)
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
                testVerdict = verdictFor(total, route)
            }
            // MM-P147: the whole chain, read while the mic is still open (the moment the out part was measured)
            testChain = (s.audio as? com.tideclock.messmachine.platform.AudioChain)?.chainText() ?: ""
            prefs.edit().putFloat("liveTestMs", testMs).putString("liveTestParts", testParts).putString("liveTestRoute", testRoute).putString("liveTestVerdict", testVerdict).putString("liveTestChain", testChain).apply()
            s.notes.trail("delay test ${testMs.toInt()} ms ($testParts) on $route, ${lm.mode}" + if (testChain.isNotEmpty()) "; $testChain" else "")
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
        liveBlockedWhy()?.let { s.say(it); return }
        val route = lm.route()
        if (route != testRoute) { s.say("The headphones changed since the test. Run it again."); return }
        busyWhy()?.let { s.say(it); return }
        if (!hasMic()) { askedLive = true; s.askMicFor = MIC_FOR_LIVE; return }
        if (singPad >= 0) stopSing()
        if (beatListening) stopBeat()
        if (s.mouthOn) s.switchMouth(false)
        s.stopTunerNow()
        val wasOpen = lm.isOpen
        if (!lm.isOpen && !lm.open()) { s.say("The mic would not open. Another app may be using it."); return }
        pushSettings(true)
        rig.inGain = gainOf(micDb)
        // straight after the delay test the mic is already running: keep its place; otherwise the rig starts fresh
        if (!wasOpen || rig.source !== lm) rig.attach(lm)
        rig.gaps = 0
        rig.on = true
        s.engine.live = rig
        liveOn = true
        gapsAtStart = 0
        clipsSeen = rig.inClips
        s.notes.trail("live on, ${lm.mode}, ${testMs.toInt()} ms")
        // MM-P212: between 30 and 60 ms it works, with one plain warning
        if (testLate) s.say("Live on. You hear yourself about ${testMs.toInt()} ms late: fine for pads and sound, tight for fast rhythm.")
    }
    private var gapsAtStart = 0
    private var settingsHash = 0
    private var liveFrames = 0

    private fun liveTick() {
        val lm = live ?: return
        liveFrames++
        // MM-P196: a knob change reaches live play on the next frame (it used to wait up to six); unchanged, nothing is sent
        pushSettings(false)
        if (kotlin.math.abs(rig.level - liveLevel) > .02f) liveLevel = rig.level
        if (rig.gaps != liveGaps) liveGaps = rig.gaps
        if (rig.skips != liveSkips) liveSkips = rig.skips
        // MM-P214: the input lamp: red for a third of a second after the mic reaches full scale
        val now = nanoTime()
        if (rig.inClips != clipsSeen) { clipsSeen = rig.inClips; clipUntil = now + 330_000_000L }
        val clip = now < clipUntil
        if (clip != inClip) inClip = clip
        if (kotlin.math.abs(rig.inPeak - inPeak) > .02f) inPeak = rig.inPeak
        if (rig.capturing && rig.captureFull) finishTake()
        // every second: the headphones came out, or the mic stopped
        if (liveFrames % 60 == 0) {
            val r = lm.route()
            if (r == "speaker" || r == "bluetooth") { switchLive(false); s.say("Live play stopped: the headphones came out."); return }
            if (lm.trouble() >= 1000) { switchLive(false); s.say("Live play stopped: the mic stopped."); return }
        }
    }

    /** Live play's mic drops so far (the mic ran ahead and the extra was faded over), for the panel. */
    var liveSkips by mutableIntStateOf(0)
        private set

    /**
     * What live play runs, sent to the rig when it changed. MM-P193 (Dec 23): only the chain you would record: the
     * Pedal Station's pedals while Pedals shows, Vox's organs while Vox shows, the pool's THROUGH while the Pool shows
     * (Dry: nothing). It used to run every pedal and every organ that was on, in series (two reverbs, the Throat).
     */
    private fun pushSettings(force: Boolean) {
        val chain = s.liveRoom.liveChain()
        // a cheap fingerprint of everything that matters (no strings built every frame)
        var h = chain.hashCode()
        if (chain == "pedals") for (id in s.pedalOn) { h = h * 31 + id.hashCode(); s.pedalKnobs[id]?.let { for (v in it) h = h * 31 + v.toBits() } }
        if (chain == "vox") for (id in s.voxOn) { h = h * 31 + id.hashCode(); s.voxKnobs[id]?.let { for (v in it) h = h * 31 + v.toBits() } }
        h = h * 31 + s.project.bpm; h = h * 31 + s.project.root; h = h * 31 + s.project.scale.hashCode()
        if (!force && h == settingsHash) return
        settingsHash = h
        rig.setKey(s.project.root, s.project.scale)
        val ped = if (chain == "pedals") s.pedalOn.toList() else emptyList()
        val org = if (chain == "vox") s.voxOn.toList() else emptyList()
        rig.set(ped, if (chain == "pedals") s.pedalKnobs.toMap() else emptyMap(), org, if (chain == "vox") s.voxKnobs.toMap() else emptyMap(), s.project.bpm, 1f)
        liveNote = when {
            // MM-P196 with P193: the live Throat adds about 12 ms of its own and pulls looser than on a take
            "throat" in org -> "The Throat live adds about 12 ms and hears each note a moment late, so it pulls looser than on a take."
            "octave" in ped -> "The Octave pedal adds about 25 ms of its own while live."
            else -> ""
        }
        // MM-P228: the live Duck amount reaches the rig through Engine.liveDuck (EngineFx), not these settings
    }

    /**
     * Rec in the Pedal Station or Vox while live play is on: the take comes from the live mic you are hearing (dry; the
     * pedals or organs go on it as on any take). Tap once to start, again to stop. True when it handled the tap.
     */
    fun liveTake(pad: Int, seconds: Int = 30): Boolean {
        if (!liveOn) return false
        if (rig.capturing) { finishTake(); return true }
        takeTo = pad
        rig.captureStart(seconds)
        s.notes.trail("live take onto pad ${pad + 1}")
        return true
    }

    /**
     * The last live take against the engine's copy of what it played: sample i of the take sat beside sample i + this of
     * the copy (Int.MIN_VALUE when the copy was not running). The pool lines its take up with it.
     */
    var lastTakeTapOffset = Int.MIN_VALUE
        private set

    /** MM-P119 with MM-P114: the dry live mic, for the tuner while live play has the mic. */
    fun earPos(): Long = if (liveOn) rig.earPos else 0L
    fun earRead(dst: FloatArray, from: Long): Int = if (liveOn) rig.earRead(dst, from) else 0

    private fun finishTake() {
        lastTakeTapOffset = rig.captureTapOffset
        val data = rig.captureStop()
        val pad = takeTo
        takeTo = -1
        s.liveTakeDone(if (data.size < s.rate / 20) null else com.tideclock.messmachine.engine.Sample("mic", data, s.rate), pad)
    }

    /** Is something plugged in that the mic will not hear (wired, USB or Bluetooth headphones)? */
    fun headphones(): Boolean { val r = live?.route() ?: return false; return r == "wired" || r == "usb" || r == "bluetooth" }
    /** MM-P160: where the sound comes out now ("wired", "usb", "bluetooth", "speaker", or "" when it cannot tell). */
    fun route(): String = try { live?.route() ?: "" } catch (_: Throwable) { "" }

    companion object {
        /** The round trip that passes cleanly, in ms (the card's "under about 30 ms"). */
        const val LIVE_LIMIT_MS = 30f
        /** MM-P212: the most live play allows, with a warning past [LIVE_LIMIT_MS]. */
        const val LIVE_MAX_MS = 60f
        /** MM-P214: the Mic level's range in dB (30 dB). */
        const val MIC_DB_MIN = -12f
        const val MIC_DB_MAX = 18f
        /** Takes each drum needs. */
        const val TAKES = 5
        private const val SING_ID = 900_000
        private const val DRUM_ID = 910_000
    }
}
