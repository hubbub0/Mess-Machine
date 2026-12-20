package com.tideclock.messmachine

import com.tideclock.messmachine.engine.Snap
import com.tideclock.messmachine.engine.Synth

/*
 * MM-P157 (Dec 19): Snap on pitch and speed controls. The mess keeps two switches (Project.snapPitch, snapSpeed); every
 * Snap key flips the one for its kind, so the wheel's Snap and a synth's Semis Snap are the same switch. With pitch on,
 * the wheel (while a finger is on it) and a synth's Semis and Tune land on the mess's key; with speed on, every LFO
 * Rate lands on a beat length from 1/16 to 4 bars, and stays on the beat when the tempo changes (Snap.lockRates).
 */

/** A synth knob's new value as Snap lands it (the value itself when its Snap is off or it is no pitch or speed). */
fun AppState.snapSynth(sp: Synth.Patch, id: String, v: Double): Double {
    val pm = sp.kind.params.firstOrNull { it.id == id } ?: return v
    return Snap.synthValue(pm, v, project)
}

/** Is Snap on for this kind (1 pitch, 2 speed)? */
fun AppState.snapOn(kind: Int): Boolean { @Suppress("UNUSED_VARIABLE") val v = version; return if (kind == 2) project.snapSpeed else project.snapPitch }

/** Flip the mess's pitch (1) or speed (2) Snap. A value already set stays where it is; the next move snaps. */
fun AppState.switchSnap(kind: Int) {
    edit { if (kind == 2) snapSpeed = !snapSpeed else snapPitch = !snapPitch }
    // speed Snap moves what plays at once (Snap.lockRates); pitch Snap waits for the next move
    notes.trail("snap ${if (kind == 2) "speed" else "pitch"} ${if (snapOn(kind)) "on" else "off"}")
}

/** A synth knob's value in words; a snapped LFO Rate says its beat length ("1/8") at the mess's tempo. */
fun AppState.synthShown(pm: Synth.Param, v: Double): String =
    if (Snap.kindOf(pm.id) == 2 && project.snapSpeed) Snap.rateName(v, project.bpm) else pm.show(v)
