package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * MM-P99 (Dec 16, Tyler: "right now there's just an amount and then just routing, so I'd like to see some actual
 * control over that"): each effect's own controls. One set per mess, stored as "fxp", every value 0..1. The same
 * values act on the throws and on the pad FX vials. Every default is where that effect already sat, so an older mess
 * sounds exactly as it did.
 */
object FxParams {
    /** One control. stops: the names of its steps when it clicks between a few settings, else null (a slider). */
    class Knob(@JvmField val effect: String, @JvmField val name: String, @JvmField val def: Float, @JvmField val stops: Array<String>? = null)

    const val ECHO_TIME = 0
    const val ECHO_FB = 1
    const val ECHO_TONE = 2
    const val GATE_RATE = 3
    const val GATE_SMOOTH = 4
    const val STUT_LEN = 5
    const val STUT_REP = 6
    const val PUMP_DEPTH = 7
    const val PUMP_RATE = 8
    const val PUMP_REL = 9
    const val CRUSH_BITS = 10
    const val CRUSH_RATE = 11
    const val DIRT_DRIVE = 12
    const val DIRT_TONE = 13
    const val VERB_DAMP = 14
    const val FLANGE_RATE = 15
    const val FLANGE_DEPTH = 16
    const val FLANGE_FB = 17
    const val PAN_RATE = 18
    const val PAN_WIDTH = 19
    const val FORM_VOWEL = 20
    const val FORM_Q = 21
    const val HARM_INT = 22
    const val HARM_BLEND = 23
    const val PUNCH_ATK = 24
    const val PUNCH_SUS = 25
    const val RADIO_BAND = 26
    const val RADIO_HISS = 27
    /** MM-P219 (Dec 23): the shared reverb's Size, one per mess (it was each sound's own, and the last hit won). */
    const val VERB_SIZE = 28
    /** MM-P228 (Dec 23): Duck, how far the reverb and echo tails sink while the pads play. */
    const val DUCK = 29
    const val N = 30

    @JvmField val ALL: Array<Knob> = arrayOf(
        Knob("echo", "Time", .4f, arrayOf("1/16", "1/8", "3/16", "1/4", "3/8", "1/2")),
        Knob("echo", "Feedback", .6f),
        Knob("echo", "Tone", 1f),
        Knob("gate", "Rate", 1f / 3, arrayOf("1/32", "1/16", "1/8", "1/4")),
        Knob("gate", "Smooth", .18f),
        Knob("stutter", "Length", 2f / 3, arrayOf("1/32", "1/16", "1/8", "1/4")),
        Knob("stutter", "Repeats", 0f, arrayOf("Held", "2", "4", "8")),
        Knob("pump", "Depth", 1f),
        Knob("pump", "Rate", .5f, arrayOf("1/2 beat", "1 beat", "2 beats")),
        Knob("pump", "Release", .6f),
        Knob("crush", "Bits", .5f),
        Knob("crush", "Rate", .5f),
        Knob("dirty", "Drive", .5f),
        Knob("dirty", "Tone", 1f),
        Knob("verb", "Damp", .25f),
        // round 2: the new throws
        Knob("flange", "Rate", .35f),
        Knob("flange", "Depth", .7f),
        Knob("flange", "Feedback", .5f),
        Knob("pan", "Rate", 1f / 3, arrayOf("1/8", "1/4", "1/2", "1 bar")),
        Knob("pan", "Width", .8f),
        // round 3
        Knob("formant", "Vowel", 0f, arrayOf("A", "E", "I", "O", "U")),
        Knob("formant", "Focus", .4f),
        Knob("harm", "Interval", 1f, arrayOf("Oct down", "5th up", "Oct up")),
        Knob("harm", "Blend", .5f),
        // round 4
        Knob("punch", "Attack", .7f),
        Knob("punch", "Sustain", .5f),
        Knob("radio", "Band", .35f),
        Knob("radio", "Hiss", .3f),
        // Dec 23 sweep
        Knob("verb", "Size", .5f),
        Knob("duck", "Duck", 0f),
    )

    /** The effects that have controls, in the order "fxp" writes them. */
    @JvmField val EFFECTS: List<String> = ALL.map { it.effect }.distinct()

    fun defaults(): FloatArray = FloatArray(N) { ALL[it].def }

    /** The indexes of one effect's controls, in order. */
    fun of(effect: String): IntArray = ALL.indices.filter { ALL[it].effect == effect }.toIntArray()

    /** Which step a stepped control is on. */
    fun stop(k: Int, v: Float): Int { val s = ALL[k].stops ?: return 0; return (v.coerceIn(0f, 1f) * (s.size - 1)).roundToInt() }
    /** The value that puts a stepped control on step i. */
    fun atStop(k: Int, i: Int): Float { val s = ALL[k].stops ?: return 0f; return if (s.size < 2) 0f else i.coerceIn(0, s.size - 1).toFloat() / (s.size - 1) }

    /** What a control reads on screen. */
    fun label(k: Int, v: Float): String {
        ALL[k].stops?.let { return it[stop(k, v)] }
        return when (k) {
            CRUSH_BITS -> "${crushBits(v).roundToInt()} bits"
            CRUSH_RATE -> "x${fmt(crushHold(v))}"
            DIRT_DRIVE -> "x${fmt(driveMul(v))}"
            ECHO_TONE, DIRT_TONE -> if (v > .97f) "open" else "${(toneHz(v) / 1000f).let { if (it >= 1) "${fmt(it)} kHz" else "${(it * 1000).roundToInt()} Hz" }}"
            GATE_SMOOTH -> "${(smoothSec(v) * 1000).roundToInt()} ms"
            FLANGE_RATE -> "${fmt(flangeHz(v).toFloat())} Hz"
            VERB_SIZE -> "${fmt(Verb.t60(v, Verb.PAD))} s"
            PUNCH_ATK, PUNCH_SUS -> { val x = ((v - .5f) * 200).roundToInt(); if (x == 0) "as is" else if (x > 0) "+$x" else "$x" }
            else -> "${(v * 100).roundToInt()}%"
        }
    }

    private fun fmt(x: Float): String = ((x * 10).roundToInt() / 10f).toString().removeSuffix(".0")

    /* ---- what each value means to the engine ---- */

    // MM-P197 (Dec 23): every table is made once here; the audio thread used to build a new one each block
    private val ECHO_STEPS = doubleArrayOf(1.0, 2.0, 3.0, 4.0, 6.0, 8.0)
    private val GATE_STEPS = doubleArrayOf(.5, 1.0, 2.0, 4.0)
    private val STUT_STEPS = floatArrayOf(.5f, 1f, 2f, 4f)
    private val STUT_REPS = intArrayOf(0, 2, 4, 8)
    private val PUMP_STEPS = doubleArrayOf(2.0, 4.0, 8.0)
    private val PAN_STEPS = doubleArrayOf(2.0, 4.0, 8.0, 16.0)
    private val VOWEL_F1 = doubleArrayOf(730.0, 530.0, 270.0, 570.0, 300.0)
    private val VOWEL_F2 = doubleArrayOf(1090.0, 1840.0, 2290.0, 840.0, 870.0)
    private val HARM_SEMIS = intArrayOf(-12, 7, 12)

    /** Echo time in sixteenth steps. */
    fun echoSteps(v: Float): Double = ECHO_STEPS[stop(ECHO_TIME, v)]
    /** How much louder or quieter each repeat is than before (1 = as it was). */
    fun echoFbMul(v: Float): Float = v.coerceIn(0f, 1f) / .6f
    /** The low-pass corner for a Tone control, 300 Hz to about 19 kHz; 1 is open. */
    fun toneHz(v: Float): Float = 300f * 2f.pow(v.coerceIn(0f, 1f) * 6f)
    /** Gate length in sixteenth steps. */
    fun gateSteps(v: Float): Double = GATE_STEPS[stop(GATE_RATE, v)]
    /** The gate's edge, in seconds: 1 ms to about 60 ms (3 ms as it was). */
    fun smoothSec(v: Float): Double = .001 + v.toDouble().coerceIn(0.0, 1.0).pow(2.0) * .06
    /** The stutter's length in sixteenth steps when no finger picks one. */
    fun stutSteps(v: Float): Float = STUT_STEPS[stop(STUT_LEN, v)]
    /** How many times the stutter repeats before it lets go by itself; 0 = for as long as it is held. */
    fun stutRepeats(v: Float): Int = STUT_REPS[stop(STUT_REP, v)]
    /** Pump: the duck's length in sixteenth steps. */
    fun pumpSteps(v: Float): Double = PUMP_STEPS[stop(PUMP_RATE, v)]
    /** Pump: how fast it comes back up (the curve's power): 6 is quick, 1 is slow (3 as it was). */
    fun pumpPow(v: Float): Double = 6.0 - v.coerceIn(0f, 1f) * 5.0
    /** Crush: bits left at full amount, 1 to 7 (3 as it was). */
    fun crushBits(v: Float): Float = (3f + (v.coerceIn(0f, 1f) - .5f) * 8f).coerceAtLeast(1f)
    /** Crush: how much longer each sample is held, a quarter to 4 times (1 as it was). */
    fun crushHold(v: Float): Float = 2f.pow((v.coerceIn(0f, 1f) - .5f) * 4f)
    /** Dirty: drive times this (1 as it was). */
    fun driveMul(v: Float): Float = 2f.pow((v.coerceIn(0f, 1f) - .5f) * 3f)

    /** Flanger: how fast the sweep goes, 0.05 to about 6 Hz. */
    fun flangeHz(v: Float): Double = .05 * 2.0.pow(v.toDouble().coerceIn(0.0, 1.0) * 7)
    /** Auto-pan: one swing left and back, in sixteenth steps. */
    fun panSteps(v: Float): Double = PAN_STEPS[stop(PAN_RATE, v)]

    /** Formant: the two vowel peaks in Hz (a low voice's). */
    fun vowel(v: Float): DoubleArray = doubleArrayOf(vowelF1(v), vowelF2(v))
    /** MM-P197: the same two peaks one at a time, so the audio thread makes no array. */
    fun vowelF1(v: Float): Double = VOWEL_F1[stop(FORM_VOWEL, v)]
    fun vowelF2(v: Float): Double = VOWEL_F2[stop(FORM_VOWEL, v)]
    /** Formant: how narrow the peaks are (Q 2 to 12). */
    fun formQ(v: Float): Double = 2.0 + v.toDouble().coerceIn(0.0, 1.0) * 10
    /** Octave harmony: the added voice, in semitones. */
    fun harmSemis(v: Float): Int = HARM_SEMIS[stop(HARM_INT, v)]

    /** Punch: how hard the start of each hit is pushed (+) or softened (-), and the same for what rings after: -1.5 to 1.5. */
    fun punchAmt(v: Float): Float = (v.coerceIn(0f, 1f) - .5f) * 3f
    /** Radio: the band it lets through, low and high edges in Hz (narrow, a phone, to wide, a car radio). */
    fun radioBand(v: Float): DoubleArray = doubleArrayOf(radioLo(v), radioHi(v))
    /** MM-P197: the band's edges one at a time (no array on the audio thread). */
    fun radioLo(v: Float): Double = 900 - 650 * v.toDouble().coerceIn(0.0, 1.0)
    fun radioHi(v: Float): Double = 2200 + 3800 * v.toDouble().coerceIn(0.0, 1.0)

    /* ---- the mess ---- */

    /** "fxp" for the mess: only effects moved off their defaults, each as a list of its controls. */
    fun toMap(a: FloatArray): Map<String, Any?> = toMap(a, false)
    /** Fix list F2: [verb] true writes `verb` even at its defaults (the mess needs it to keep its Size, see Project.oldVerbSize). */
    fun toMap(a: FloatArray, verb: Boolean): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        for (e in EFFECTS) {
            val ks = of(e)
            if ((verb && e == "verb") || ks.any { kotlin.math.abs(a[it] - ALL[it].def) > 1e-4f }) m[e] = ks.map { (a[it] * 1000).roundToInt() / 1000.0 }
        }
        return m
    }

    /** Reads "fxp"; anything missing or broken keeps its default. */
    fun fromMap(m: Map<String, Any?>?): FloatArray {
        val a = defaults()
        if (m == null) return a
        for (e in EFFECTS) {
            val l = m[e] as? List<*> ?: continue
            val ks = of(e)
            for (i in ks.indices) { val x = l.getOrNull(i); if (x is Number) { val d = x.toDouble(); if (!d.isNaN()) a[ks[i]] = d.toFloat().coerceIn(0f, 1f) } }
        }
        return a
    }
}
