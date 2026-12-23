package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

/**
 * MM-P144 (Tyler: "it would be flippin' sweet if you could like sing in your MIDI notes. So like do do do do"): turns the
 * Mouth tracker's pitch and level into notes. Fed once a window (every 8 ms) on the mic thread; nothing is made after it
 * is built.
 *
 *  - A note starts when your voice holds one pitch for three windows (24 ms) over the gate. Its time is the window where
 *    the voice first came over the gate, so the note is stamped when you started it, not when it was recognised.
 *  - It is snapped to the nearest note of the mess's key and scale, so a sung note can never be a wrong note. A note
 *    already playing stays put while the voice wanders less than about two thirds of a semitone from it.
 *  - It stops when the voice drops under the gate, loses its pitch for 64 ms, dips and comes back ("do do do": each
 *    "d" is a short dip), or settles on another note for four windows (a slide to a new note).
 *  - Loud singing plays louder: the velocity is the loudest of the first windows, from -50 dB (soft) to -10 dB.
 *
 * Events wait in a small ring for the screen to collect with [next]. Times are on the engine's clock ([nanoTime]).
 */
class SingEar {
    /** The mess's key: its root (0 = C) and scale name. Set from the screen. */
    @Volatile @JvmField var root = 0
    @Volatile @JvmField var scale = "Chromatic"
    /** MM-P176: with Force into key, which way an out-of-key voice goes (Snap.DIR_*): 0 nearest, as Sing always did. */
    @Volatile @JvmField var dir = 0

    /** What it hears right now, for the note name over the keys: the voice's pitch in MIDI notes (fractional), -1 when none. */
    @Volatile @JvmField var heardMidi = -1f
    /** The note playing now (MIDI), -1 when none. */
    @Volatile @JvmField var noteNow = -1

    private val n = 128
    private val evOn = BooleanArray(n); private val evNote = IntArray(n); private val evVel = FloatArray(n)
    private val evNanos = LongArray(n); private val evSample = LongArray(n)
    @Volatile private var written = 0
    private var read = 0

    /** The event [next] last took: on or off, its MIDI note, velocity 0..1, when (engine clock) and at which mic sample. */
    @JvmField var outOn = false
    @JvmField var outNote = 0
    @JvmField var outVel = 0f
    @JvmField var outNanos = 0L
    @JvmField var outSample = 0L

    /** Take the next event into the out fields; false when there is none. Call from one thread only (the screen). */
    fun next(): Boolean {
        val w = written
        if (read == w) return false
        if (w - read > n) read = w - n
        val i = read % n
        outOn = evOn[i]; outNote = evNote[i]; outVel = evVel[i]; outNanos = evNanos[i]; outSample = evSample[i]
        read++
        return true
    }

    private fun emit(on: Boolean, note: Int, vel: Float, nanos: Long, sample: Long) {
        val i = written % n
        evOn[i] = on; evNote[i] = note; evVel[i] = vel; evNanos[i] = nanos; evSample[i] = sample
        written++
    }

    // the candidate run before a note starts
    private val cand = FloatArray(8)
    private var candN = 0
    private var candDb = -120f
    private var startNanos = 0L; private var startSample = 0L; private var haveStart = false
    // the note playing
    private var active = false
    private var cur = -1
    private var vel = 0f
    private var peakDb = -120f
    private var quiet = 0; private var quietNanos = 0L; private var quietSample = 0L
    private var noPitch = 0; private var noPitchNanos = 0L; private var noPitchSample = 0L
    private var dipped = false; private var dipMin = 0f; private var dipNanos = 0L; private var dipSample = 0L
    private var chg = -1; private var chgN = 0; private var chgNanos = 0L; private var chgSample = 0L

    /** Forget everything (the mic opened again). A note that was playing is not closed: call [stop] first for that. */
    fun reset() {
        candN = 0; haveStart = false; active = false; cur = -1; quiet = 0; noPitch = 0; dipped = false; chgN = 0; chg = -1
        heardMidi = -1f; noteNow = -1
    }

    /** End the note playing now (Sing was switched off). */
    fun stop(nanos: Long, sample: Long) {
        if (active) emit(false, cur, 0f, nanos, sample)
        reset()
    }

    /**
     * One window: its pitch in Hz (0 = none), its level in dB, the gate, and when it was (engine clock and mic sample) for
     * the window's newest sample and for the moment a voice would have started to show in it.
     */
    fun hop(hz: Float, db: Float, gateDb: Float, nanos: Long, sample: Long, onsetNanos: Long, onsetSample: Long) {
        val m = if (hz > 0f) (69 + 12 * log2(hz / 440.0)).toFloat() else Float.NaN
        heardMidi = if (m.isNaN() || db < gateDb) -1f else m
        val loud = db > gateDb
        val isQuiet = db < gateDb - 3
        if (!active) {
            if (!loud) { candN = 0; haveStart = false; return }
            if (!haveStart) { haveStart = true; startNanos = onsetNanos; startSample = onsetSample; candDb = db }
            if (db > candDb) candDb = db
            if (m.isNaN()) return
            if (candN == cand.size) { for (k in 1 until cand.size) cand[k - 1] = cand[k]; candN-- }
            cand[candN++] = m
            // the newest three agree within a semitone: a note
            if (candN >= STABLE) {
                var lo = 999f; var hi = -999f; var sum = 0f
                for (k in candN - STABLE until candN) { lo = minOf(lo, cand[k]); hi = maxOf(hi, cand[k]); sum += cand[k] }
                if (hi - lo <= 1f) {
                    val note = snap(sum / STABLE, -1)
                    vel = velOf(candDb)
                    begin(note, startNanos, startSample, db)
                }
            }
            return
        }
        // a note is playing
        if (isQuiet) {
            if (quiet == 0) { quietNanos = onsetNanos; quietSample = onsetSample }
            if (++quiet >= 2) { end(quietNanos, quietSample); return }
        } else quiet = 0
        if (m.isNaN()) {
            if (noPitch == 0) { noPitchNanos = nanos; noPitchSample = sample }
            if (++noPitch >= 8) { end(noPitchNanos, noPitchSample); return }
        } else noPitch = 0
        // "do do do": the level dips well under the note's peak, then comes back up: a new note
        peakDb = maxOf(peakDb - .15f, db)
        if (db < peakDb - 9f) {
            if (!dipped) { dipped = true; dipMin = db; dipNanos = onsetNanos; dipSample = onsetSample } else if (db < dipMin) dipMin = db
        } else if (dipped && db > dipMin + 7f) {
            end(dipNanos, dipSample)
            haveStart = true; startNanos = onsetNanos; startSample = onsetSample; candDb = db
            if (!m.isNaN()) cand[candN++] = m
            return
        } else if (dipped && db >= peakDb - 4f) dipped = false
        // a slide to another note of the key
        if (!m.isNaN() && !dipped) {
            val s = snap(m, cur)
            if (s != cur && !octaveSlip(m)) {
                if (s == chg) chgN++ else { chg = s; chgN = 1; chgNanos = nanos; chgSample = sample }
                if (chgN >= CHANGE) {
                    val v = vel
                    end(chgNanos, chgSample)
                    vel = v
                    begin(s, chgNanos, chgSample, db)
                }
            } else chgN = 0
        }
    }

    private fun begin(note: Int, nanos: Long, sample: Long, db: Float) {
        active = true; cur = note; noteNow = note; peakDb = db
        quiet = 0; noPitch = 0; dipped = false; chgN = 0; chg = -1; candN = 0; haveStart = false
        emit(true, note, vel, nanos, sample)
    }

    private fun end(nanos: Long, sample: Long) {
        emit(false, cur, 0f, nanos, sample)
        active = false; cur = -1; noteNow = -1; candN = 0; haveStart = false; quiet = 0; noPitch = 0; dipped = false; chgN = 0
    }

    /** A pitch an octave off the note playing is the pitch reader slipping, not a new note. */
    private fun octaveSlip(m: Float): Boolean = cur >= 0 && (abs(m - (cur + 12)) < .6f || abs(m - (cur - 12)) < .6f)

    /** The nearest note of the key; the note already playing wins while the voice is within about two thirds of a semitone. */
    fun snap(m: Float, keep: Int): Int {
        if (keep >= 0 && abs(m - keep) < .65f) return keep
        // MM-P176: Force into key's up or down: the semitone sung stays if it is in the key, else the next key note that way
        if (dir != 0) return Snap.forceNote(m.roundToInt(), root, scale, dir)
        val steps = Theory.scale(scale)
        val c = m.roundToInt()
        var best = c; var bd = 99f
        for (x in c - 2..c + 2) {
            val pc = ((x - root) % 12 + 12) % 12
            if (!Theory.contains(steps, pc)) continue
            val d = abs(x - m)
            if (d < bd) { bd = d; best = x }
        }
        return best
    }

    companion object {
        /** Windows a pitch must hold before it is a note (3 x 8 ms). */
        const val STABLE = 3
        /** Windows a new note must hold before a held note slides to it. */
        const val CHANGE = 4
        /** Velocity from a level in dB. */
        fun velOf(db: Float): Float = ((db + 50f) / 40f).coerceIn(.15f, 1f)
        /** A MIDI note's name, like "E4". */
        fun name(midi: Int): String = Theory.NN[((midi % 12) + 12) % 12] + (midi / 12 - 1)
    }
}
