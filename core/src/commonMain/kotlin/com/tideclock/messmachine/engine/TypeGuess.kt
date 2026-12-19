package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic
import kotlin.math.ln
import kotlin.math.max

/**
 * MM-P139 (Tyler's go, Dec 18: "an automated system that actually applies these when we can tell which it is"): a
 * guess at a new sound's type (Library.TYPES ids: kick, snare, hat, perc, bass, keys, pad, voice, fx, chop) from three
 * things you can hear: how long it rings, where its sound sits (low to high), and how sharp its start is. Claps count
 * as snares, as in the Sounds list ("Snares + claps").
 *
 * Used for your own sounds (mic takes, imports, resamples) and pack sounds with no type. Library sounds keep the type
 * they ship with. Pure: a sound in, a type out. Never on the audio thread (it runs the Sound Cards measuring, about
 * 250 FFTs for a 3 s sound).
 */
object TypeGuess {

    /** What the guess reads, kept so a test or the notes can say why. */
    class Measures(
        /** The whole sound's length (s). */
        @JvmField val seconds: Double,
        /** How long it stays loud: time above 18% of its loudest moment (s). */
        @JvmField val ring: Double,
        /** Where most of its energy sits (Hz). */
        @JvmField val centre: Double,
        /** 10% to 90% rise of the start (s). */
        @JvmField val attack: Double,
        /** Share of the energy under 150 Hz and over 5 kHz (0 to 1), read from the sound picture. */
        @JvmField val low: Double,
        @JvmField val high: Double,
        /** How noisy it is, 0 (a pure tone) to 1 (white noise). */
        @JvmField val noise: Double,
        /** How much the picture changes frame to frame (busy loops and phrases are high). */
        @JvmField val busy: Double,
    )

    @JvmStatic
    fun measure(s: Sample): Measures = measure(SoundCards.features(s.data, s.rate), s.seconds())

    @JvmStatic
    fun measure(f: SoundCards.Features, seconds: Double): Measures {
        // the picture's 72 rows run 40 Hz to 16 kHz on a log scale: row r starts at 40 * 400^(r / 72)
        val rows = f.spec.firstOrNull()?.size ?: 72
        val top = 16000.0 / 40.0
        val lowRow = (ln(150.0 / 40.0) / ln(top) * rows).toInt()
        val highRow = (ln(5000.0 / 40.0) / ln(top) * rows).toInt()
        var lo = 0.0; var hi = 0.0; var all = 0.0
        for (col in f.spec) for (r in col.indices) {
            val e = col[r].toDouble() * col[r]
            all += e
            if (r < lowRow) lo += e else if (r >= highRow) hi += e
        }
        return Measures(
            seconds = seconds, ring = f.sustain, centre = f.centroid, attack = f.attack,
            low = if (all > 0) lo / all else 0.0, high = if (all > 0) hi / all else 0.0,
            noise = f.flat, busy = f.flux,
        )
    }

    /** The type for a sound. */
    @JvmStatic
    fun of(s: Sample): String = pick(measure(s))

    /**
     * The rules, plain on purpose so they can be read and tuned (numbers set Dec 19 on the library's 43 typed one-shots):
     * - a long, busy sound is a chop (a loop or a phrase);
     * - kick: the bottom (under 150 Hz) carries it, and it starts fast or rings short;
     * - hat: the top (over 5 kHz) carries a fast start, or a bright fast start rings on (a cymbal or a crash);
     * - snare (and clap): a fast, short, busy crack in the middle (0.9 to 6 kHz), under 0.6 s;
     * - percussion: any other fast, short hit;
     * - held sounds: bass when low, keys in the middle, pad when slow and long, fx when busy and high, voice for the
     *   rest (a mic take of someone talking or singing lands here).
     */
    @JvmStatic
    fun pick(m: Measures): String {
        val fast = m.attack < .03
        val short = m.ring < .45
        if (m.seconds > 3.0 && m.ring > 1.5 && m.busy > .12) return "chop"
        if ((m.low > .45 || m.centre < 150) && (fast || short)) return "kick"
        if (fast && (m.high > .3 || (m.centre > 3000 && m.seconds > 1.0))) return "hat"
        if (fast && short && m.seconds < .6 && m.centre in 900.0..6000.0 && m.busy > .1) return "snare"
        if (fast && short) return "perc"
        return when {
            m.centre < 260 -> "bass"
            m.ring > 3.0 && m.attack > .08 -> "pad"
            m.centre < 900 && m.noise < .01 -> "keys"
            m.busy > .2 || m.noise > .08 -> "fx"
            else -> "voice"
        }
    }

    /** For tests: the share of [got] that match [want]. */
    @JvmStatic
    fun agreement(want: List<String>, got: List<String>): Double {
        if (want.isEmpty()) return 0.0
        var n = 0
        for (i in want.indices) if (want[i] == got.getOrNull(i)) n++
        return n / max(1, want.size).toDouble()
    }
}
