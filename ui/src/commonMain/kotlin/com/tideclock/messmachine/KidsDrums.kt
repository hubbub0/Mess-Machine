package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.Volatile
import kotlin.math.log10
import kotlin.math.max

/**
 * Fix list D11 (Dec 22 usability review): the kids' drum maker listens in slots, one per noise.
 *
 * Before, the big picture moved on every 1.5 seconds and the take was cut into the seven loudest hits, so a kid still
 * fetching the pot was already told to clap, the soft hi-hat taps were thrown away for louder box thumps, and pad 2 could
 * show a pot and play a box. Now the drum maker shows one noise (one slot) at a time and waits for it: once a hit is
 * heard the picture moves on to the next noise a moment later ([Kids.DRUM_SETTLE_MS], so the noise rings out in its own
 * slot); if nothing is heard for [Kids.DRUM_WAIT_MS] it moves on anyway. After the last slot it stops by itself (a tap on
 * the maker still stops it sooner). Each slot keeps one noise, its loudest, so a soft tap in its own slot is kept, and
 * slot n goes on pad n, which wears noise n's picture: the picture is always the noise made there.
 *
 * The drum maker fills the five noises' pads (kick, hi-hat, snare, shaker, clap). A tap on an empty one of the kid's
 * drums listens for that one noise only (the last two pads take any noise). A pad whose slot heard nothing keeps what it
 * had. On a platform whose mic cannot be listened to while it records (Bench.listen does nothing), nothing is heard
 * live and each slot moves on after its wait.
 *
 * One owner line in KidsPlus (`val drums`); AppState starts it when the mic starts and takes the plan when the take
 * lands. Main thread, except [Ear.hear] (the mic thread).
 */
class KidsDrums internal constructor(private val s: AppState, private val main: com.tideclock.messmachine.platform.MainThread) {

    /** Where each slot starts in the take (frames at [rate]; -1 for a slot never reached) and the pad each one fills. */
    class Plan(val pads: IntArray, val starts: IntArray, val rate: Int)

    /** The kid's drums (0 until Kids.MINE) this listen fills, one slot each, in order. */
    var pads by mutableStateOf(IntArray(0))
        private set
    /** The slot showing now. */
    var slot by mutableIntStateOf(0)
        private set
    /** The noise of the slot showing now has been heard (the picture flashes, then the next one shows). */
    var heard by mutableStateOf(false)
        private set

    /** The pad a tap asked for (-1: the drum maker, every noise), read when the mic starts. */
    var want = -1
    private var on = false
    private var starts = IntArray(0)
    private var hitAt = 0L
    private var t0 = 0L
    private var gen = 0
    val ear = Ear(RATE)

    /** The noise slot [k] asks for: an index into Kids.DRUM_TIPS, or the "any noise" tip past them. */
    fun tipOf(k: Int): Int = pads.getOrElse(k) { 0 }

    /** The mic started for the drum maker (AppState.startMicNow): listen in slots. [poll] off is for tests. */
    fun begin(poll: Boolean = true) {
        pads = if (want in 0 until Kids.MINE) intArrayOf(want) else IntArray(Kids.DRUM_TIPS.size) { it }
        want = -1
        starts = IntArray(pads.size) { -1 }.also { it[0] = 0 }
        slot = 0; heard = false; hitAt = 0L
        ear.reset()
        t0 = s.nowMs()
        on = true
        s.bench.listen { x -> ear.hear(x) }
        s.notes.trail("kids drum maker slots ${pads.joinToString(",") { "${it + 1}" }}")
        if (poll) { val g = ++gen; main.postDelayed({ tick(g) }, POLL_MS) }
    }

    /** The longest this listen may run (the take's own stop timer), in ms. */
    fun maxMs(): Long = pads.size * (Kids.DRUM_WAIT_MS + Kids.DRUM_SETTLE_MS) + 1500L

    private fun tick(g: Int) {
        if (!on || g != gen) return
        if (!(s.micOn && s.micPad == Kids.DRUM_MAKER)) return
        step(nowFrame())
        if (on) main.postDelayed({ tick(g) }, POLL_MS)
    }

    /** Frames heard so far, or the time since the start when the mic cannot be listened to. */
    private fun nowFrame(): Long = if (ear.frames > 0) ear.frames else (s.nowMs() - t0) * RATE / 1000

    /** One look at the ear at frame [f]: mark the slot heard, or move on (after its noise, or after the wait). */
    fun step(f: Long) {
        if (!on) return
        val ss = starts[slot].toLong()
        val h = ear.lastHit
        if (!heard && h >= ss) { heard = true; hitAt = h }
        val next = if (heard) f >= hitAt + Kids.DRUM_SETTLE_MS * RATE / 1000 else f - ss >= Kids.DRUM_WAIT_MS * RATE / 1000
        if (!next) return
        if (slot + 1 >= pads.size) {
            s.notes.trail("kids drum maker heard every slot")
            if (s.micOn && s.micPad == Kids.DRUM_MAKER) s.bench.stopMic()
            return
        }
        slot++
        starts[slot] = f.toInt()
        heard = false
    }

    /** The take is in (AppState.takeArrived, main thread): stop listening and hand over where each slot started. */
    fun end(): Plan? {
        if (!on) return null
        on = false; gen++
        s.bench.listen(null)
        return Plan(pads, starts.copyOf(), RATE)
    }

    /**
     * Hears hits as the mic records (the mic thread): the level every 10 ms, the room's hiss (the quietest level, rising
     * slowly), and a hit where the level jumps 9 dB over the last 40 ms and stands 14 dB over the room (and over -50 dB
     * of full scale), at least 0.15 s after the last one.
     */
    class Ear(private val rate: Int) {
        @Volatile var frames = 0L
            private set
        /** The frame of the last hit heard, or -1. */
        @Volatile var lastHit = -1L
            private set
        private val hop = rate / 100
        private var acc = 0.0
        private var n = 0
        private var room = -60.0
        private val recent = DoubleArray(4) { -120.0 }
        private var ri = 0

        fun reset() { frames = 0L; lastHit = -1L; acc = 0.0; n = 0; room = -60.0; recent.fill(-120.0); ri = 0 }

        fun hear(x: FloatArray) {
            var f = frames
            for (v in x) {
                acc += v * v; n++; f++
                if (n < hop) continue
                val db = 10 * log10(acc / n + 1e-12)
                acc = 0.0; n = 0
                var lo = recent[0]; for (r in recent) if (r < lo) lo = r
                if (db >= max(room + 14, -50.0) && db - lo >= 9 && (lastHit < 0 || f - lastHit > rate * .15)) lastHit = f - hop
                recent[ri] = db; ri = (ri + 1) % recent.size
                room = if (db < room) db else room + .01
            }
            frames = f
        }
    }

    companion object {
        /** The mic takes at 44.1 kHz (Workbench, IosBench). */
        const val RATE = 44100
        private const val POLL_MS = 50L
    }
}
