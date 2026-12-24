package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.ceil

/**
 * MM-P141 (Dec 19, Tyler: "if it's not playing, then I don't see anything... it'd be cool if this was tied to the
 * tempo" and "you could have the count-in option. It'd be nice to have that option inside of standard samples as
 * well"): the visual click and the count-in for every recording.
 *
 *  - The visual click: while the loop plays (or a count-in counts), [flash] jumps to 1 on every beat and falls back
 *    over three quarters of a beat, [strong] on each bar's first beat. The picked pad's rim draws it (and any screen
 *    can, with the Live pool's BigClick in ui/LiveScreen.kt). Settings can turn it off; on out of the box.
 *  - The count-in: AppState's Count-in (off, 1 bar, 2 bars) already counted in the loop with Rec on. Now a mic take
 *    counts in too: pad takes, Pedal Station and Vox takes, anything through AppState.startMic, and the Live pool can
 *    call [countIn] with its own start. With the loop stopped the engine clicks the bars on its own (Engine.countIn)
 *    and the take starts on the downbeat after them; with the loop playing the take waits for the bar line after the
 *    count, so it starts on the beat of what is playing. A counted take keeps its start (no trim at the front) and is
 *    cut to whole beats at the tempo it was played at, so it lands in time and follows the tempo like a loop.
 *
 * One owner line in AppState (`val beat`), one call in AppState.tick. Main thread only.
 */
class Beat internal constructor(private val s: AppState, private val prefs: com.tideclock.messmachine.platform.Settings) {
    /** The visual click on the picked pad. On out of the box, remembered. */
    var visual by mutableStateOf(prefs.getBoolean("visualClick", true))
        private set

    fun switchVisual(on: Boolean = !visual) {
        visual = on
        prefs.edit().putBoolean("visualClick", on).apply()
        if (!on) flash = 0f
        s.notes.trail("visual click $on")
    }

    /** 0..1, how bright the beat light is now. Read it only while drawing, so only the light redraws each frame. */
    var flash by mutableFloatStateOf(0f)
        private set

    /** The beat flashing now is a bar's first. */
    var strong by mutableStateOf(false)
        private set

    /** Beats left before a counted take starts (4, 3, 2, 1); 0 when no take is counting in. */
    var takeCount by mutableIntStateOf(0)
        private set

    /** The pad a counting take goes onto; -1 when none is counting (or the take has no pad). */
    var takePad by mutableIntStateOf(-1)
        private set

    /** A take is counting in. */
    val counting: Boolean get() = mode != NONE

    /** The take that just started came after a count-in: it keeps its front and is cut to whole beats (see [fitTake]). */
    var lastTakeCounted = false
        internal set
    /** MM-P201: that count rode the playing loop (the take starts on the bar line heard), and the delay then, in frames. */
    var lastTakeRide = false
        internal set
    var lastTakeLatency = 0
        internal set

    private var mode = NONE
    private var go: (() -> Unit)? = null
    private var seenCount = false
    private var deadline = 0L
    private var waitNs = 0L
    private var need = 0
    private var bars = 0
    private var lastStep = -1
    private var lastBeat = Int.MIN_VALUE
    private var flashAt = 0L

    /**
     * Count in before a recording, then call [start]. False (and nothing happens) when Count-in is off: the caller starts
     * at once. [pad] is the pad the take goes onto, for the pad's own count (-1 for none).
     */
    fun countIn(pad: Int, start: () -> Unit): Boolean {
        val n = if (nextPad >= 0 && nextPad == pad && s.nowMillis() - nextAt < NEXT_KEEP_MS) nextBars else s.countInBars
        nextPad = -1
        if (n <= 0) return false
        cancel()
        go = start; takePad = pad; seenCount = false; deadline = 0L
        if (s.playing && s.heardStep >= 0) {
            // ride the loop: start on the bar line after the count; starting late in a bar adds that bar, so the count
            // is never shorter than half a bar more than asked
            mode = RIDE; bars = 0; lastStep = s.heardStep
            need = n + (if (s.heardStep % 16 >= 8) 1 else 0)
            takeCount = beatsLeft(s.heardStep)
        } else {
            mode = ENGINE
            s.engine.countIn(n * 16)
            takeCount = n * 4
            // if the engine never answers (no sound running), the take starts anyway after the count's time and a bit
            waitNs = ((n * 4 * 60.0 / s.project.bpm.coerceAtLeast(20) + 1.5) * 1e9).toLong()
        }
        s.notes.trail("count-in $n bar${if (n > 1) "s" else ""}" + (if (pad >= 0) " onto pad ${pad + 1}" else ""))
        return true
    }

    /**
     * MM-P165: the next take onto [pad] counts in [bars] bars whatever Count-in says (0: none). An empty pad's swipe
     * right records after a count, its swipe down at once.
     */
    fun nextTake(pad: Int, bars: Int) { nextPad = pad; nextBars = bars.coerceAtLeast(0); nextAt = s.nowMillis() }
    private var nextPad = -1
    private var nextBars = 0
    private var nextAt = 0L

    /**
     * Fix list D6: the take [nextTake] was for never started (the mic was refused), so a later take onto that pad uses
     * Count-in as set. A one-shot older than [NEXT_KEEP_MS] is ignored too.
     */
    fun forgetNextTake() { nextPad = -1 }

    /** Stop a take's count-in; the take does not start. */
    fun cancel() {
        if (mode == NONE) return
        if (mode == ENGINE && !s.playing) s.engine.pause()  // a count on its own just stops (a paused loop keeps its place)
        clear()
        s.notes.trail("count-in stopped")
    }

    private fun clear() { mode = NONE; go = null; takeCount = 0; takePad = -1 }

    private fun start() {
        val g = go
        lastTakeRide = mode == RIDE
        lastTakeLatency = s.engine.latencyFrames()
        clear()
        lastTakeCounted = true
        g?.invoke()
    }

    private fun beatsLeft(step: Int): Int = ceil(((need - bars - 1) * 16 + (16 - step % 16)) / 4.0).toInt().coerceAtLeast(1)

    /** Every frame, from AppState.tick. */
    fun tick(now: Long) {
        when (mode) {
            ENGINE -> {
                if (deadline == 0L) deadline = now + waitNs
                val c = s.countNow
                if (s.playing) { clear(); s.say("Count-in stopped: the loop started.") }
                else if (c > 0) { seenCount = true; if (c != takeCount) takeCount = c }
                else if (seenCount || now > deadline) start()
            }
            RIDE -> {
                val st = s.heardStep
                if (!s.playing || st < 0) { clear(); s.say("Count-in stopped: the loop stopped.") }
                else if (st != lastStep) {
                    if (st / 16 != lastStep / 16 || st < lastStep) bars++
                    lastStep = st
                    if (bars >= need) start() else beatsLeft(st).let { if (it != takeCount) takeCount = it }
                }
            }
        }
        // the visual click: which beat is sounding (a count's beats, or the loop's), and how long ago it started
        val beat: Int
        val one: Boolean
        if (s.countNow > 0) { beat = -1000 - s.countNow; one = s.countNow % 4 == 0 }
        else if (s.playing && s.heardStep >= 0) { beat = s.heardStep / 4; one = s.heardStep % 16 < 4 }
        else { beat = Int.MIN_VALUE; one = false }
        if (beat != Int.MIN_VALUE && beat != lastBeat) { flashAt = now; if (strong != one) strong = one }
        lastBeat = beat
        val f = if (!visual || beat == Int.MIN_VALUE) 0f
            else (1f - ((now - flashAt) / (60e9 / s.project.bpm.coerceAtLeast(20) * .75)).toFloat()).coerceIn(0f, 1f)
        if (abs(f - flash) > .03f || (f == 0f && flash != 0f) || (f == 1f && flash != 1f)) flash = f
    }

    companion object {
        private const val NONE = 0
        private const val ENGINE = 1
        private const val RIDE = 2
        /** Fix list D6: an empty pad's one-shot count waits this long at most (a mic prompt left open, a take never started). */
        const val NEXT_KEEP_MS = 60_000L

        /**
         * A counted take, made to land in time: cut (or padded with quiet) to a whole number of beats at [bpm], at least
         * one. Returns the take and its beats; a take under half a beat comes back as it was, with 0 beats.
         */
        fun fitTake(take: com.tideclock.messmachine.engine.Sample, bpm: Double): Pair<com.tideclock.messmachine.engine.Sample, Int> {
            if (bpm <= 0) return take to 0
            val perBeat = take.rate * 60.0 / bpm
            val beats = kotlin.math.round(take.data.size / perBeat).toInt()
            if (beats < 1) return take to 0
            val n = kotlin.math.round(beats * perBeat).toInt()
            val out = FloatArray(n)
            take.data.copyInto(out, 0, 0, minOf(n, take.data.size))
            // a short fade at the cut, so the end never clicks
            val fade = minOf(n, (take.rate * .005).toInt())
            for (i in 0 until fade) out[n - 1 - i] *= i / fade.toFloat()
            return com.tideclock.messmachine.engine.Sample(take.key, out, take.rate) to beats
        }
    }
}
