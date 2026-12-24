package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.KeyEar

/** MM-P235: the key panel's Listen asked for the mic first (the screen asks, then [JamKey.micAllowed]). */
const val MIC_FOR_JAM = -15

/**
 * MM-P235 (Dec 24, Tyler: "jam key in there or somewhere that I can tell what key is being played in samples or just
 * generally"; Dec 22: no formal music training, wants a key and chord readout for live sampling and playing ukulele
 * into the app). The key panel's Listen: the key it hears with a sure bar, the next best key and the last four chords.
 *
 * Two sources. What's playing: the engine's own [KeyEar] on the mix (Engine.render feeds it). Mic: the mouth mic's raw
 * samples (the path the Live tab's tuner uses, [com.tideclock.messmachine.platform.MouthIn.listen]) into an ear at
 * the mic's rate; while live play has the mic, the engine's ear hears the live mic through the rig instead.
 *
 * The mic goes to one thing at a time: a take, live play's own takes and the tuner's listener come first, and Listen
 * waits (and says who has it) until the mic is free again. It shares a running mouth mic with Mouth control, Sing and
 * Beatbox (they only read the tracker). Listening stops when the key panel closes unless Keep on is on, and always on
 * Bail and when the app leaves the screen.
 *
 * One owner line in AppState (`val jam`); [tick] from AppState.tick.
 */
class JamKey internal constructor(private val s: AppState, plat: com.tideclock.messmachine.platform.Platform) {
    private val prefs = plat.settings
    private val device = plat.device

    /** Listen is on. */
    var on by mutableStateOf(false)
        private set
    /** "mix" (What's playing) or "mic". Kept on the phone. */
    var source by mutableStateOf(if (prefs.getString("jamSource", "mix") == "mic") "mic" else "mix")
        private set
    /** Keep listening after the key panel closes. Kept on the phone. */
    var stay by mutableStateOf(prefs.getBoolean("jamStay", false))
        private set
    /** What it hears, refreshed about twice a second while on; null before the first reading. */
    var heard by mutableStateOf<KeyEar.Heard?>(null)
        private set
    /** One plain line when the mic cannot be had right now ("" when it can). */
    var waits by mutableStateOf("")
        private set

    /** The mouth mic's own ear (made the first time Mic is used, at the mic's rate). */
    private val micEar: KeyEar by lazy { KeyEar(s.mouthMic.tracker.rate) }
    private val feedMic: (FloatArray, Int) -> Unit = { x, n -> micEar.feed(x, 0, n) }
    /** Which ear is listening now: null, "mix", "live" (the engine's ear on the live mic) or "mouth". */
    private var path: String? = null
    private var startedMouth = false
    private var lastRead = 0L
    private var pathAt = 0L

    /** Tests only: the mic's path is checked as if the mouth mic were running and passing samples on. */
    var testMic: Boolean = false

    /** The ear that answers now. */
    private fun ear(): KeyEar? = when (path) { "mix", "live" -> s.engine.keyEar; "mouth" -> micEar; else -> null }

    fun switch(v: Boolean = !on) {
        if (v == on) return
        if (!v) { stop(""); return }
        if (source == "mic" && !device.hasMicPermission() && !testMic) { s.askMicFor = MIC_FOR_JAM; return }
        on = true
        heard = null; waits = ""
        s.notes.trail("jam key listen on, $source")
        route()
    }

    /** The mic was allowed after Listen asked. */
    fun micAllowed() { if (!on) switch(true) }

    fun pick(src: String) {
        val v = if (src == "mic") "mic" else "mix"
        if (v == source) return
        source = v
        prefs.edit().putString("jamSource", v).apply()
        if (!on) return
        if (v == "mic" && !device.hasMicPermission() && !testMic) { stop(""); s.askMicFor = MIC_FOR_JAM; return }
        heard = null
        s.notes.trail("jam key source $v")
        route()
    }

    fun switchStay(v: Boolean = !stay) { stay = v; prefs.edit().putBoolean("jamStay", v).apply() }

    /** Listening stops (why: "" for the Listen key itself, else a word for the trail). */
    fun stop(why: String) {
        if (!on) return
        on = false
        leave()
        waits = ""
        s.notes.trail("jam key listen off" + if (why.isNotEmpty()) " ($why)" else "")
    }

    /** The key panel closed: stop unless Keep on. */
    fun panelClosed() { if (on && !stay) stop("panel closed") }

    /** Another part of the app takes the mic (a take, Mouth control): let go of it; [tick] picks it up again once free. */
    fun yieldMic() { if (path == "mouth") leave() }

    /** Set the mess's key to the one it hears (one Undo step). */
    fun useKey() {
        val h = heard ?: return
        if (h.key.isEmpty() || h.root < 0) return
        val scale = if (h.minor) "Minor" else "Major"
        if (s.project.root == h.root && s.project.scale == scale) { s.say("The mess is already in ${h.key}."); return }
        s.setKey(h.root, scale)
        s.notes.trail("use jam key ${h.key}")
        s.sayUndo("The mess is in ${h.key} now: the Padiano, chords and Roll follow it.")
    }

    /** True while the mess's key already has the notes of the key it hears (Use this key would change nothing). */
    fun messFits(): Boolean {
        val h = heard ?: return false
        if (h.key.isEmpty()) return false
        return s.project.root == h.root && s.project.scale == (if (h.minor) "Minor" else "Major")
    }

    /** Tests: route and read at once, without waiting for the half second. */
    fun readNow() { if (!on) return; route(); ear()?.let { heard = it.snapshot() } }

    /** Every frame, from AppState.tick. */
    fun tick(now: Long) {
        if (!on) return
        route()
        if (now - lastRead >= 480_000_000L) {
            lastRead = now
            val e = ear()
            if (e != null) heard = e.snapshot()
            // a phone that does not pass the mic's samples on (the web, iPhone before it is wired) says so
            if (path == "mouth" && micEar.frames == 0L && now - pathAt > 2_500_000_000L && waits.isEmpty())
                waits = "This phone does not pass the mic on to Listen yet. Use What's playing, or live play's mic."
        }
    }

    /** Point the right ear at the right sound for the source and who has the mic. */
    private fun route() {
        val want: String? = when {
            source == "mix" -> "mix"
            s.vocal.liveOn -> "live"
            s.micOn -> null
            else -> "mouth"
        }
        if (want == null) {
            if (path != null) leave()
            val w = "Waiting: ${s.micHolder() ?: "a take"} has the mic."
            if (waits != w) waits = w
            return
        }
        if (want != path) {
            leave()
            path = want
            pathAt = s.nanoTime()
            if (waits.startsWith("Waiting")) waits = ""
            when (want) {
                "mix" -> { s.engine.keyEar.reset(); s.engine.keyEar.fromMix = true }
                "live" -> { s.engine.keyEar.reset(); s.engine.keyEar.fromLive = true }
                "mouth" -> micEar.reset()
            }
        }
        if (want == "mouth") holdMouth()
    }

    /** Keep the mouth mic open with this ear on its listener (the tuner's listener comes first). */
    private fun holdMouth() {
        val m = s.mouthMic
        if (!m.running && !testMic) {
            if (!m.start()) { val w = "The mic would not open. Another app may be using it."; if (waits != w) waits = w; return }
            startedMouth = true
        }
        val l = m.listen
        if (l == null) m.listen = feedMic
        else if (l !== feedMic) { val w = "Waiting: the tuner has the mic."; if (waits != w) waits = w; return }
        if (waits.startsWith("Waiting")) waits = ""
    }

    /** Stop feeding whatever ear was listening; close the mouth mic if Listen opened it and nothing else uses it. */
    private fun leave() {
        when (path) {
            "mix" -> s.engine.keyEar.fromMix = false
            "live" -> s.engine.keyEar.fromLive = false
            "mouth" -> {
                val m = s.mouthMic
                if (m.listen === feedMic) m.listen = null
                if (startedMouth && !s.mouthOn && !s.vocal.micInUse && m.listen == null) m.stop()
                startedMouth = false
            }
        }
        path = null
    }

    /** For the bug note: what Listen is doing, in a line ("" when off). */
    fun line(): String {
        if (!on) return ""
        val h = heard
        return "jam key: $source via ${path ?: "waiting"}, " + (if (h == null || h.key.isEmpty()) "no key yet" else "${h.key} ${(h.sure * 100).toInt()}%") +
            (if (h != null && h.chords.isNotEmpty()) ", chords ${h.chords.joinToString(" ")}" else "")
    }
}
