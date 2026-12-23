package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField

/**
 * MM-P167 (Dec 22, Tyler: "sometimes a sound will be doubled when I'm recording in... not usually the first note, and
 * it's only occasionally"): why, and the fix.
 *
 * Why: with Rec on, a hit lands on the nearest step. A hit played a little before a step (up to half a step early) is
 * rounded forward onto that step. The hit sounds at once, live; the screen puts it in the loop within a frame or two
 * and the engine gets the new loop right away; and when the loop reaches that step a moment later it plays the hit
 * again. Most often it happened at the top of the loop (a hit just before the loop starts over lands on step 1 of the
 * next pass), but any step could do it, and only when the hit was early by more than the phone's sound delay, which is
 * why it came and went.
 *
 * The fix: each live hit that was rounded onto a step remembers it here (pad's sound, loop, step, when). When the loop
 * plays that step within one step of the hit, that one sound is skipped: the live hit already played it. The next pass
 * plays it as normal. The same goes for the finer grid (Rec set to exact) and for Padiano notes, which are written when
 * the key lets go.
 *
 * The check: any pad that sounds twice within [WINDOW_SEC] (a live hit then the loop, or the loop then a live hit) is
 * counted with its context (which pad, which step of which loop, how far apart, Rec on or off), and the last few go
 * under the next bug note ([text]).
 *
 * Audio thread only, except [count], [text] and [reset], which read plain numbers. Nothing is allocated while playing.
 */
class DoubleGuard(rate: Int) {
    private val window = (rate * WINDOW_SEC).toLong()
    private val rateF = rate.toDouble()

    // live hits rounded onto a step, waiting for the loop to reach it
    private val gKey = arrayOfNulls<String>(N_GUARD)
    private val gPat = IntArray(N_GUARD)
    /** the step, or for the finer grid the tick (step x Project.TICKS + tick) */
    private val gAt = IntArray(N_GUARD)
    private val gFine = BooleanArray(N_GUARD)
    /** a note's pitch, or [ANY] for a drum hit */
    private val gPitch = IntArray(N_GUARD)
    private val gFrame = LongArray(N_GUARD)
    private var gHead = 0

    // when each pad last sounded live and from the loop (frames), for the check
    private val lastLive = LongArray(Project.SLOTS) { NEVER }
    private val lastLoop = LongArray(Project.SLOTS) { NEVER }
    private val lastLoopStep = IntArray(Project.SLOTS)
    private val lastLoopPat = IntArray(Project.SLOTS)

    // the last few doubles heard: pad, kind, step, loop, gap (frames), Rec
    private val rPad = IntArray(N_REPORT)
    private val rKind = IntArray(N_REPORT)
    private val rStep = IntArray(N_REPORT)
    private val rPat = IntArray(N_REPORT)
    private val rGap = LongArray(N_REPORT)
    private val rRec = BooleanArray(N_REPORT)
    /** Doubles heard since the last [reset]. */
    @Volatile @JvmField var count = 0
    /** Loop hits skipped because the live hit already played them (the fix at work). */
    @Volatile @JvmField var skipped = 0

    /** A live hit was rounded onto [at] (a step, or a tick when [fine]) of loop [pat] at [frame]. */
    fun armed(key: String, pat: Int, at: Int, fine: Boolean, pitch: Int, frame: Long) {
        val i = gHead
        gKey[i] = key; gPat[i] = pat; gAt[i] = at; gFine[i] = fine; gPitch[i] = pitch; gFrame[i] = frame
        gHead = (i + 1) % N_GUARD
    }

    /**
     * Fix list D1 (Dec 22 review): the live hit on [at] of loop [pat] was taken back (a pad hit that became a swipe), so
     * the loop must play its own sound there after all. Forgets every guard for that sound at that place.
     */
    fun disarm(key: String, pat: Int, at: Int, fine: Boolean) {
        for (i in 0 until N_GUARD) if (gKey[i] == key && gPat[i] == pat && gAt[i] == at && gFine[i] == fine) gKey[i] = null
    }

    /**
     * The loop is about to play [key] at step [step] (or at tick [tick] of the finer grid, -1 for the step itself) of
     * loop [pat], heard at frame [at]. True when a live hit already played it within [spb] frames: skip it.
     */
    fun skip(key: String, pat: Int, step: Int, tick: Int, pitch: Int, at: Long, spb: Double): Boolean {
        for (i in 0 until N_GUARD) {
            val k = gKey[i] ?: continue
            if (gPat[i] != pat || gPitch[i] != pitch || k != key) continue
            val d = at - gFrame[i]
            if (d < 0 || d > spb) continue
            val hit = if (tick < 0) (if (gFine[i]) gAt[i] == step * Project.TICKS else gAt[i] == step) else gFine[i] && gAt[i] == tick
            if (!hit) continue
            skipped++
            return true
        }
        return false
    }

    /** Pad [pad] sounded live at [frame]. [playing], [rec]: the loop's state, for the report. */
    fun live(pad: Int, frame: Long, rec: Boolean) {
        if (pad < 0 || pad >= lastLive.size) return
        lastLive[pad] = frame
        val lp = lastLoop[pad]
        if (lp != NEVER && kotlin.math.abs(frame - lp) < window) report(pad, LOOP_THEN_LIVE, lastLoopStep[pad], lastLoopPat[pad], kotlin.math.abs(frame - lp), rec)
    }

    /** Pad [pad] sounded from the loop at [at] (step [step] of loop [pat]). */
    fun loop(pad: Int, at: Long, step: Int, pat: Int, rec: Boolean) {
        if (pad < 0 || pad >= lastLoop.size) return
        lastLoop[pad] = at; lastLoopStep[pad] = step; lastLoopPat[pad] = pat
        val lv = lastLive[pad]
        if (lv != NEVER && at - lv in 0 until window) report(pad, LIVE_THEN_LOOP, step, pat, at - lv, rec)
    }

    private fun report(pad: Int, kind: Int, step: Int, pat: Int, gap: Long, rec: Boolean) {
        val i = count % N_REPORT
        rPad[i] = pad; rKind[i] = kind; rStep[i] = step; rPat[i] = pat; rGap[i] = gap; rRec[i] = rec
        count++
    }

    /** Forget the report (after it went with a note). */
    fun reset() { count = 0; skipped = 0 }

    /**
     * The report for a bug note, newest first, or "" when no pad sounded twice. [name] turns a pad number into words.
     * Main thread; it may read a double being written, which only makes one line of context stale.
     */
    fun text(name: (Int) -> String): String {
        val n = count
        if (n == 0) return ""
        val sb = StringBuilder()
        sb.append(n).append(if (n == 1) " time" else " times")
        val shown = minOf(n, N_REPORT)
        for (j in 0 until shown) {
            val i = (n - 1 - j) % N_REPORT
            val ms = (rGap[i] * 1000.0 / rateF).toLong()
            sb.append(if (j == 0) ": " else "; ")
            sb.append(name(rPad[i])).append(", ")
            sb.append(if (rKind[i] == LIVE_THEN_LOOP) "live hit then the loop " else "the loop then a live hit ")
            sb.append(ms).append(" ms apart, step ").append(rStep[i] + 1)
            if (rPat[i] >= 0 && rPat[i] < Project.LETTERS.length) sb.append(" of loop ").append(Project.LETTERS[rPat[i]])
            sb.append(if (rRec[i]) ", Rec on" else ", Rec off")
        }
        if (skipped > 0) sb.append(". Loop hits skipped because the live hit played them: ").append(skipped)
        return sb.toString()
    }

    companion object {
        /** Two sounds of one pad closer than this read as one doubled sound. */
        const val WINDOW_SEC = .06
        const val ANY = Int.MIN_VALUE
        const val LIVE_THEN_LOOP = 1
        const val LOOP_THEN_LIVE = 2
        private const val N_GUARD = 16
        private const val N_REPORT = 4
        private const val NEVER = Long.MIN_VALUE
    }
}
