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

/** MM-P175: is pitch Snap in its Glide mode (free while moving, settled when the finger stops or lifts)? */
fun AppState.snapGlideOn(): Boolean { @Suppress("UNUSED_VARIABLE") val v = version; return project.snapPitch && project.snapGlide }

/**
 * Flip the mess's speed (2) Snap, or step its pitch (1) Snap: MM-P175 (Dec 22, Tyler: no new button, Glide is one of the
 * Snap control's own settings) the pitch key cycles Off, Snap, Glide, Off. A value already set stays where it is; the
 * next move snaps.
 */
fun AppState.switchSnap(kind: Int) {
    edit {
        if (kind == 2) snapSpeed = !snapSpeed
        else if (!snapPitch) { snapPitch = true; snapGlide = false }
        else if (!snapGlide) snapGlide = true
        else { snapPitch = false; snapGlide = false }
    }
    if (kind == 1) snapper.idle()
    // speed Snap moves what plays at once (Snap.lockRates); pitch Snap waits for the next move
    notes.trail("snap ${if (kind == 2) "speed" else "pitch"} ${if (kind == 1 && snapGlideOn()) "glide" else if (snapOn(kind)) "on" else "off"}")
}

/**
 * MM-P175 Snap Glide for the pitch wheel and a synth's pitch knobs (Semis, Tune), one per AppState (AppState.snapper).
 * AppState.pitchWheel and setSynth ask it for the value to use; AppState.tick calls [tick] every frame, which plays the
 * settle by calling them again (marked [applying], so they take the value as it is).
 */
class SnapGlide(private val s: AppState) {
    /** The clock in ms (a test sets its own). */
    var clock: () -> Long = { s.nanoTime() / 1_000_000L }
    /** True while this class itself sets a value: the wheel and setSynth then take it as it is. */
    var applying = false
        private set
    private val wheelG = Snap.Glider()
    private var wheelHeld = false
    private val knobG = Snap.Glider()
    private var knobPad = -1
    private var knobId = ""
    private var knobHeld = false
    private var knobFree = Double.NaN

    /** Glide went off (or the mess changed): nothing settles. */
    fun idle() { wheelG.idle(); knobG.idle(); wheelHeld = false; knobHeld = false; knobPad = -1 }

    /** Where the wheel lands from v: the nearest bend whose note is in the key (MM-P176: or Force into key's way). */
    fun wheelTarget(v: Float): Float = if (s.project.forceKey) s.forcedBend(v * s.wheelRange, s.wheelRange) / s.wheelRange else s.wheelSnap(v)

    /**
     * The wheel's new place for a finger at v (on) or a lift from v. [snap]: a finger on the wheel (MIDI bends pass
     * false and stay free). Without Glide this is what the wheel always did.
     */
    fun wheel(v: Float, on: Boolean, snap: Boolean): Float {
        if (applying) return v
        val glide = s.snapGlideOn()
        val force = s.project.forceKey
        if (on) {
            // MM-P176: with Force into key the wheel never lands off the key, MIDI bends too (Glide still glides a finger)
            if (!force && (!snap || !s.project.snapPitch)) return v
            if (!glide || !snap) return wheelTarget(v)
            wheelG.move(v.toDouble(), clock()); wheelHeld = true
            return v
        }
        val held = wheelHeld
        wheelHeld = false
        if (!s.wheelStay) { wheelG.idle(); return 0f }
        if (glide && held) { wheelG.value = v.toDouble(); wheelG.release(wheelTarget(v).toDouble(), clock()); return v }
        return wheelTarget(v)
    }

    /** A synth knob's value as it goes in: free while Glide moves it, settled later by [tick]; else as Snap lands it. */
    fun synth(pad: Int, sp: Synth.Patch, id: String, v: Double, commit: Boolean): Double {
        if (applying) return v
        val pm = sp.kind.params.firstOrNull { it.id == id } ?: return v
        if (Snap.kindOf(id) != 1 || !s.snapGlideOn()) return s.snapSynth(sp, id, v)
        if (pad != knobPad || id != knobId) { knobG.idle(); knobPad = pad; knobId = id; knobFree = Double.NaN }
        // a lift right where the finger stood still: it already landed, keep the landed note
        if (commit && knobHeld && knobG.settled && kotlin.math.abs(v - knobFree) < 1e-9) { knobHeld = false; return knobG.value }
        knobG.move(v, clock()); knobFree = v
        if (commit) { knobHeld = false; knobG.release(Snap.synthValue(pm, v, s.project), clock()) } else knobHeld = true
        return v
    }

    /** One frame: plays a settle that is running, or starts one under a finger that stopped. */
    fun tick() {
        val now = clock()
        if (wheelG.settling || (wheelHeld && !wheelG.settled)) {
            val r = wheelG.tick(now, wheelTarget(wheelG.value.toFloat()).toDouble())
            if (r != 0) { applying = true; try { s.pitchWheel(wheelG.value.toFloat(), wheelHeld || r == 1) } finally { applying = false } }
        }
        if (knobPad >= 0 && (knobG.settling || (knobHeld && !knobG.settled))) {
            val sp = s.synthOn(knobPad)
            val pm = sp?.kind?.params?.firstOrNull { it.id == knobId }
            if (sp == null || pm == null) { knobG.idle(); return }
            val r = knobG.tick(now, Snap.synthValue(pm, knobG.value, s.project))
            if (r != 0) { applying = true; try { s.setSynth(knobPad, knobId, knobG.value, r == 2 && !knobHeld) } finally { applying = false } }
        }
    }
}

/** A synth knob's value in words; a snapped LFO Rate says its beat length ("1/8") at the mess's tempo. */
fun AppState.synthShown(pm: Synth.Param, v: Double): String =
    if (Snap.kindOf(pm.id) == 2 && project.snapSpeed) Snap.rateName(v, project.bpm) else pm.show(v)

/* ---------- MM-P176 (Dec 22): Force into key ---------- */

/** Is Force into key on for this mess? */
fun AppState.forceKeyOn(): Boolean { @Suppress("UNUSED_VARIABLE") val v = version; return project.forceKey }

/** Force into key's way: Snap.DIR_NEAREST, DIR_UP or DIR_DOWN. */
fun AppState.forceDir(): Int { @Suppress("UNUSED_VARIABLE") val v = version; return project.forceDir }

/** A played note (the Padiano's numbering) moved into the key when Force into key is on; else as it is. */
fun AppState.forced(p: Int): Int = if (project.forceKey) Snap.forceNote(p, project.root, project.scale, project.forceDir) else p

/** A bend in semitones (within plus or minus range) moved onto the key when Force into key is on; else as it is. */
fun AppState.forcedBend(semis: Float, range: Int): Float =
    if (project.forceKey) Snap.force(semis.toDouble(), project.root, project.scale, project.forceDir, -range, range).toFloat() else semis

/**
 * MM-P176 (Tyler's go, Dec 22: "force into key, so you can't have it out of key"; his note: a setting for which way an
 * out-of-key note goes): one switch for the whole mess, in Settings, Playing. A pitch knob already set lands on its next
 * move; a note already sounding keeps its pitch.
 */
fun AppState.switchForceKey() {
    edit { forceKey = !forceKey }
    notes.trail("force into key ${if (project.forceKey) "on" else "off"}")
}

/** Where an out-of-key note goes: nearest (0), up (1) or down (-1). */
fun AppState.setForceDir(d: Int) {
    if (project.forceDir == d) return
    edit { forceDir = d.coerceIn(-1, 1) }
    notes.trail("force into key ${when (d) { 1 -> "up"; -1 -> "down"; else -> "nearest" }}")
}
