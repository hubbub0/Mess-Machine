package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * MM-P157 (Dec 19, Tyler: "auto quantizing inside of any like pitch stuff... LFO speeds and pitches"): Snap for pitch
 * and speed controls. With Snap on, a pitch lands on a note of the mess's key (an interval from the root, the way the
 * wheel's Stay already settled) and a speed lands on a beat length from 1/16 to 4 bars at the mess's tempo. Each mess
 * keeps two switches (Project.snapPitch, Project.snapSpeed). Snap off is free, as before. MM-P175 (Dec 22): pitch Snap
 * has a Glide mode (Project.snapGlide): free while the finger moves, settled onto the key note when it stops or lifts.
 */
object Snap {
    /** Beat lengths a snapped speed lands on, in quarter-note beats: 1/16, 1/8, 1/4, 1/2, 1 bar, 2 bars, 4 bars. */
    @JvmField val BEATS = doubleArrayOf(.25, .5, 1.0, 2.0, 4.0, 8.0, 16.0)
    @JvmField val BEAT_NAMES = arrayOf("1/16", "1/8", "1/4", "1/2", "1 bar", "2 bars", "4 bars")

    /** Synth knobs that are a pitch in semitones (Analog's second oscillator, the drum's Tune). */
    @JvmField val PITCH_IDS: Set<String> = setOf("semi2", "tune")
    /** Synth knobs that are a speed in Hz (every LFO's Rate). */
    @JvmField val SPEED_IDS: Set<String> = setOf("lrate")

    /** The nearest whole semitone in lo..hi whose note (root + it) is in the key; ties go down. */
    @JvmStatic
    fun pitch(semis: Double, root: Int, scale: String, lo: Int, hi: Int): Int {
        var best = 0; var bd = Double.MAX_VALUE; var found = false
        for (i in lo..hi) {
            if (scale != "Chromatic" && !Theory.inScale(root + i, scale, root)) continue
            val d = abs(i - semis)
            if (d < bd - 1e-9) { bd = d; best = i; found = true }
        }
        return if (found) best else semis.roundToInt().coerceIn(lo, hi)
    }

    /** How many times a second a beat length (in beats) comes round at bpm. */
    @JvmStatic fun hzOf(beats: Double, bpm: Int): Double = bpm / 60.0 / beats

    /** Which of BEATS a rate is nearest to at bpm (nearest by ratio, so 1/8 and 1/4 are as far apart as 1 and 2 bars). */
    @JvmStatic
    fun beatIndex(hz: Double, bpm: Int): Int {
        var best = 0; var bd = Double.MAX_VALUE
        for (i in BEATS.indices) {
            val d = abs(ln(maxOf(1e-6, hz) / hzOf(BEATS[i], bpm)))
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    /** A rate snapped to the nearest beat length at bpm. */
    @JvmStatic fun rate(hz: Double, bpm: Int): Double = hzOf(BEATS[beatIndex(hz, bpm)], bpm)

    /** A snapped rate in words: "1/8", "2 bars". */
    @JvmStatic fun rateName(hz: Double, bpm: Int): String = BEAT_NAMES[beatIndex(hz, bpm)]

    /** 1 for a pitch knob, 2 for a speed knob, 0 for any other. */
    @JvmStatic fun kindOf(id: String): Int = if (id in PITCH_IDS) 1 else if (id in SPEED_IDS) 2 else 0

    /* ---------- MM-P176 (Dec 22): Force into key ---------- */

    /** Which way Force into key moves an out-of-key note: the nearest key note (ties go down), always up, always down. */
    const val DIR_NEAREST = 0
    const val DIR_UP = 1
    const val DIR_DOWN = -1

    private fun inKey(p: Int, root: Int, scale: String): Boolean = scale == "Chromatic" || Theory.inScale(p, scale, root)

    /**
     * A note (any numbering with pitch class 0 = C: the Padiano's, MIDI) forced into the key: a note in the key stays; one
     * outside goes to the nearest key note (ties down), or the next one up or down.
     */
    @JvmStatic
    fun forceNote(p: Int, root: Int, scale: String, dir: Int): Int {
        if (inKey(p, root, scale)) return p
        for (d in 1..12) {
            if (dir <= 0 && inKey(p - d, root, scale)) return p - d
            if (dir >= 0 && inKey(p + d, root, scale)) return p + d
        }
        return p
    }

    /**
     * A pitch in semitones from the root (a bend, a synth's Semis) forced onto the key, within lo..hi. Nearest: the nearest
     * key note ([pitch]). Up or down: the whole semitone it is on stays if it is in the key, else the next key note that
     * way (the other way if that one would leave lo..hi).
     */
    @JvmStatic
    fun force(semis: Double, root: Int, scale: String, dir: Int, lo: Int, hi: Int): Int {
        if (dir == DIR_NEAREST) return pitch(semis, root, scale, lo, hi)
        val n = semis.roundToInt().coerceIn(lo, hi)
        if (inKey(root + n, root, scale)) return n
        var i = n + dir
        while (i in lo..hi) { if (inKey(root + i, root, scale)) return i; i += dir }
        i = n - dir
        while (i in lo..hi) { if (inKey(root + i, root, scale)) return i; i -= dir }
        return n
    }

    /** A synth knob's value as Snap (or Force into key) would land it, or the value itself when that kind of Snap is off. */
    @JvmStatic
    fun synthValue(pm: Synth.Param, v: Double, p: Project): Double = when (kindOf(pm.id)) {
        // MM-P176: Force into key lands a pitch knob on the key even with Snap off, the way its setting says
        1 -> if (p.forceKey) force(v, p.root, p.scale, p.forceDir, pm.min.toInt(), pm.max.toInt()).toDouble()
             else if (p.snapPitch) pitch(v, p.root, p.scale, pm.min.toInt(), pm.max.toInt()).toDouble() else v
        2 -> if (p.snapSpeed) pm.clamp(rate(v, p.bpm)) else v
        else -> v
    }

    /* ---------- MM-P175 (Dec 22): Snap Glide ---------- */

    /** How long a Glide settle takes onto the key note, in ms (Tyler: "settles ... in about a tenth of a second"). */
    const val GLIDE_MS = 100.0
    /** A finger that has not moved for this long has stopped: Glide settles under it. */
    const val STILL_MS = 120L

    /**
     * Where a settle from [from] to [to] stands [ms] after it started: an ease-out (fast first, gentle landing) that is
     * exactly [to] from GLIDE_MS on and never passes it.
     */
    @JvmStatic
    fun settle(from: Double, to: Double, ms: Double): Double {
        if (ms >= GLIDE_MS) return to
        if (ms <= 0.0) return from
        val x = 1.0 - ms / GLIDE_MS
        return from + (to - from) * (1.0 - x * x * x)
    }

    /**
     * MM-P175: one control under Glide (the pitch wheel, a synth's Semis or Tune). While the finger moves the value is
     * free ([move]); once it has stood still STILL_MS, or the finger lifts ([release]), it settles onto the target over
     * GLIDE_MS. The screen calls [tick] every frame with the target for the value it has now (the nearest key note).
     * Times are in ms on any clock that only goes forward.
     */
    class Glider {
        /** The value now: the finger's while it moves, then the settle's. */
        @JvmField var value = 0.0
        /** A settle is running. */
        @JvmField var settling = false
        /** It has landed (or there is nothing to settle). */
        @JvmField var settled = true
        private var lastMove = 0L
        private var from = 0.0
        private var to = 0.0
        private var start = 0L

        /** The finger moved the control to v (free). */
        fun move(v: Double, now: Long) { value = v; lastMove = now; settling = false; settled = false }

        /** The finger lifted: settle onto target from now. */
        fun release(target: Double, now: Long) { begin(target, now) }

        /** Nothing to settle (the control went home on its own, or Glide went off). */
        fun idle() { settling = false; settled = true }

        private fun begin(target: Double, now: Long) { from = value; to = target; start = now; settling = true; settled = false }

        /** One frame: 0 nothing changed, 1 the value moved, 2 it landed on the target this frame. */
        fun tick(now: Long, target: Double): Int {
            if (!settling) {
                if (settled || now - lastMove < STILL_MS) return 0
                begin(target, now)
            }
            val t = (now - start).toDouble()
            value = settle(from, to, t)
            if (t >= GLIDE_MS) { settling = false; settled = true; return 2 }
            return 1
        }
    }

    /** The copy the engine plays: with speed Snap on, its LFO stays on the beat at the mess's tempo (a tempo change too). */
    @JvmStatic
    fun lockRates(sp: Synth.Patch, p: Project) {
        if (!p.snapSpeed) return
        for (id in SPEED_IDS) { val i = sp.kind.at(id); if (i >= 0) sp.v[i] = sp.kind.params[i].clamp(rate(sp.v[i], p.bpm)) }
    }
}
