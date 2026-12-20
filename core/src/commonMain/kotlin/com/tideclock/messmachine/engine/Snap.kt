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
 * keeps two switches (Project.snapPitch, Project.snapSpeed). Snap off is free, as before.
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

    /** A synth knob's value as Snap would land it, or the value itself when that kind of Snap is off. */
    @JvmStatic
    fun synthValue(pm: Synth.Param, v: Double, p: Project): Double = when (kindOf(pm.id)) {
        1 -> if (p.snapPitch) pitch(v, p.root, p.scale, pm.min.toInt(), pm.max.toInt()).toDouble() else v
        2 -> if (p.snapSpeed) pm.clamp(rate(v, p.bpm)) else v
        else -> v
    }

    /** The copy the engine plays: with speed Snap on, its LFO stays on the beat at the mess's tempo (a tempo change too). */
    @JvmStatic
    fun lockRates(sp: Synth.Patch, p: Project) {
        if (!p.snapSpeed) return
        for (id in SPEED_IDS) { val i = sp.kind.at(id); if (i >= 0) sp.v[i] = sp.kind.params[i].clamp(rate(sp.v[i], p.bpm)) }
    }
}
