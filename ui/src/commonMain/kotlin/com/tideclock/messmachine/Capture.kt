package com.tideclock.messmachine

import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.Project

/**
 * MM-P226 (Dec 23): Capture. The engine keeps the last presses of every pad and Padiano key whether Rec is on or not
 * (core HitLog.kt). A quick swipe left on Rec drops the last 8 bars of them into the loop showing, exactly where Rec would
 * have put them, as one change: one Undo takes them all back. Hits Rec already wrote are not written twice. Played while
 * the loop was stopped, the first hit lands on step 1 and the rest follow at the tempo.
 */
class Capture(private val s: AppState) {
    private var waiting = 0

    /** Rec's swipe left. */
    fun capture() {
        if (s.engine.relayed) { s.say("Capture keeps its hits on the phone that makes the sound, so it does not work here yet."); return }
        s.notes.trail("capture")
        s.engine.capture()
        waiting = 1
    }

    /** Every frame, from AppState.tick: the engine's answer, once it comes. */
    fun tick() {
        if (waiting == 0) return
        val got = s.engine.takeCaptured()
        if (got == null) {
            // no sound running (a test, a stopped output): give up after about a second
            if (++waiting > 60) { waiting = 0; s.say("Capture got no answer from the sound. Play a pad and try again.") }
            return
        }
        waiting = 0
        // a sound no longer on any pad (the mess changed since) is left out
        val kit = s.project.kit.toHashSet()
        val use = got.filter { it.key in kit && it.pat >= 0 && it.pat < Project.NSLOTS }
        if (use.isEmpty()) {
            s.say(if (s.live.rec) "Nothing new to capture: Rec already kept what you played." else "Nothing to capture yet. Play some pads or keys, then swipe left on Rec: it keeps the last 8 bars.")
            return
        }
        val pat = use[0].pat
        s.edit { for (ev in use) s.applyRec(ev) }
        val hits = use.count { it.type != Engine.RecEvent.NOTES }
        val notes = use.sumOf { if (it.type == Engine.RecEvent.NOTES) it.pitches?.size ?: 0 else 0 }
        val what = listOfNotNull(if (hits > 0) "$hits hit${if (hits == 1) "" else "s"}" else null, if (notes > 0) "$notes note${if (notes == 1) "" else "s"}" else null).joinToString(" and ")
        s.say("Captured $what into loop ${Project.LETTERS[pat]}. Undo takes them back.")
        s.notes.trail("captured $hits hits, $notes notes")
    }
}
