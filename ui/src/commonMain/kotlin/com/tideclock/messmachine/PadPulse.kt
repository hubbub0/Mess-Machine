package com.tideclock.messmachine

import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import com.tideclock.messmachine.engine.Project

/**
 * MM-P168 (Tyler's go, Dec 22: "there's no indication when something is being played... a slight pulse on the things as
 * they play"): every pad swells about 4% and brightens for a moment each time it sounds, from a tap or from the loop.
 *
 *  - A tap (AppState.padDown, and the Padiano and Hold through melodicDown) calls [hit] with the pad.
 *  - The loop: nothing new is read from the audio thread. Each frame AppState.tick already copies the step the engine
 *    is playing into `heardStep` and `heardPat`; when that step changes, [tick] looks in that loop for the pads with a
 *    hit on that step (steps, notes and off-grid hits) and pulses them. Muted and dropped pads stay still.
 *  - [level] is 0 at rest, 1 the moment a pad sounds, and falls back over [FALL_NS]. It is snapshot state written only
 *    while a pulse is falling, so a still screen writes nothing and draws nothing (IdleRedrawTest's rule). Pad tiles read
 *    it in their draw and layer blocks only, so a pulse redraws that one pad and never recomposes the grid.
 *
 * One owner line in AppState (`val pulse`), one call in AppState.tick. Main thread only.
 */
class PadPulse internal constructor(private val s: AppState) {
    private val at = LongArray(Project.SLOTS)
    private val lv: Array<MutableFloatState> = Array(Project.SLOTS) { mutableFloatStateOf(0f) }
    /** Pads still falling: [tick] has work only while this is above zero. */
    private var live = 0
    private var lastStep = -1
    private var lastPat = -1

    /** How lit pad [pad] is (0 to 1). Read it in a draw or graphicsLayer block, not in composition. */
    fun level(pad: Int): Float = if (pad in 0 until Project.SLOTS) lv[pad].floatValue else 0f

    /** Pad [pad] sounded now. */
    fun hit(pad: Int) {
        if (pad !in 0 until Project.SLOTS) return
        if (at[pad] == 0L) live++
        at[pad] = s.nanoTime()
        if (lv[pad].floatValue != 1f) lv[pad].floatValue = 1f
    }

    /**
     * Fix list D22: pad [pad]'s hit was taken back (the press became a swipe): its pulse goes at once, so the swipe's
     * colour wash is not under a white flash.
     */
    fun clear(pad: Int) {
        if (pad !in 0 until Project.SLOTS || at[pad] == 0L) return
        at[pad] = 0L; live--
        if (lv[pad].floatValue != 0f) lv[pad].floatValue = 0f
    }

    /** Every frame, from AppState.tick, after heardStep and heardPat are read. */
    fun tick(now: Long) {
        val st = s.heardStep
        val pat = s.heardPat
        if (st >= 0 && (st != lastStep || pat != lastPat)) loopHits(pat, st)
        lastStep = st; lastPat = pat
        if (live == 0) return
        for (i in 0 until Project.SLOTS) {
            val t = at[i]
            if (t == 0L) continue
            val f = (1f - (now - t).toFloat() / FALL_NS).coerceIn(0f, 1f)
            if (f <= 0f) { at[i] = 0L; live--; if (lv[i].floatValue != 0f) lv[i].floatValue = 0f }
            else if (lv[i].floatValue - f > .04f) lv[i].floatValue = f
        }
    }

    /** The pads with a hit on step [step] of loop [pat]: each pulses. */
    private fun loopHits(pat: Int, step: Int) {
        val P = s.project
        val p = P.pats.getOrNull(pat) ?: return
        val j = if (p.len > 0) step % p.len else step
        for (i in 0 until Project.NPADS) {
            val k = P.kit[i]
            if (k.isEmpty() || !P.audible(k)) continue
            if (p.step(k, j) || p.hasNoteAt(k, j) || p.offsIn(k, j) > 0) hit(i)
        }
    }

    companion object {
        /** How long a pulse takes to fall back: a fifth of a second. */
        const val FALL_NS = 200_000_000f
    }
}
