package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.tanh

/**
 * MM-P100 (Dec 16, Tyler: "a live pedal station... I'd love it to visually look like a set of pedals"): the Pedal
 * Station's stomp boxes. Phone mic first. A take goes through the pedals that are on, in board order, and lands on a
 * pad. Live monitoring waits for the latency test: until then you hear the pedals on the take, not while you play.
 * Every knob is 0..1; a pedal's defaults are a sound worth hearing on its own.
 */
object Pedals {
    class Pedal(@JvmField val id: String, @JvmField val name: String, @JvmField val knobs: Array<String>, @JvmField val defs: FloatArray)

    @JvmField val ALL: List<Pedal> = listOf(
        Pedal("tuner", "Tuner", arrayOf(), floatArrayOf()),
        Pedal("squash", "Squash", arrayOf("Squash", "Level"), floatArrayOf(.5f, .5f)),
        Pedal("drive", "Drive", arrayOf("Drive", "Tone"), floatArrayOf(.5f, .6f)),
        Pedal("fuzz", "Fuzz", arrayOf("Fuzz", "Octave"), floatArrayOf(.6f, 0f)),
        Pedal("wah", "Wah", arrayOf("Sweep", "Follow"), floatArrayOf(.5f, .6f)),
        Pedal("delay", "Delay", arrayOf("Time", "Repeats", "Mix"), floatArrayOf(.4f, .4f, .35f)),
    )

    fun pedal(id: String): Pedal? = ALL.firstOrNull { it.id == id }

    /** The delay's time in sixteenth steps for its Time knob. */
    fun delaySteps(v: Float): Int = intArrayOf(1, 2, 3, 4, 6, 8)[(v.coerceIn(0f, 1f) * 5).roundToInt()]

    /** What a knob reads on screen. */
    fun label(pedal: String, knob: Int, v: Float): String = when {
        pedal == "delay" && knob == 0 -> arrayOf("1/16", "1/8", "3/16", "1/4", "3/8", "1/2")[(v.coerceIn(0f, 1f) * 5).roundToInt()]
        pedal == "fuzz" && knob == 1 -> if (v < .05f) "off" else "${(v * 100).roundToInt()}%"
        else -> "${(v * 100).roundToInt()}%"
    }

    /**
     * A take through the pedals that are on, in board order (Squash, Drive, Fuzz, Wah, Delay). The Delay's tail is
     * added after the take, so the last repeats are not cut off. The tuner changes nothing.
     */
    fun run(take: Sample, on: Set<String>, knobs: Map<String, FloatArray>, bpm: Int): Sample {
        fun k(id: String, i: Int): Float = knobs[id]?.getOrNull(i) ?: pedal(id)!!.defs[i]
        val rate = take.rate
        val tail = if ("delay" in on) (rate * 60.0 / maxOf(40, bpm) / 4 * delaySteps(k("delay", 0)) * (2 + 10 * k("delay", 1))).toInt().coerceAtMost(rate * 6) else 0
        val x = take.data.copyOf(take.data.size + tail)
        if ("squash" in on) squash(x, rate, k("squash", 0), k("squash", 1))
        if ("drive" in on) drive(x, rate, k("drive", 0), k("drive", 1))
        if ("fuzz" in on) fuzz(x, k("fuzz", 0), k("fuzz", 1))
        if ("wah" in on) wah(x, rate, k("wah", 0), k("wah", 1))
        if ("delay" in on) delay(x, rate, bpm, k("delay", 0), k("delay", 1), k("delay", 2))
        // keep it out of clipping without changing its shape
        var peak = 0f
        for (v in x) peak = maxOf(peak, abs(v))
        if (peak > .98f) { val g = .98f / peak; for (i in x.indices) x[i] *= g }
        return Sample(take.key, x, rate)
    }

    /** A compressor: fast attack, a quarter-second release, ratio up to 10 to 1, then make-up gain from Level. */
    private fun squash(x: FloatArray, rate: Int, amt: Float, level: Float) {
        val th = (10f).pow(-(6f + 30f * amt) / 20f); val ratio = 1.5f + 8.5f * amt
        val at = (1 - exp(-1.0 / (.003 * rate))).toFloat(); val rl = (1 - exp(-1.0 / (.25 * rate))).toFloat()
        val make = (10f).pow((-6f + 24f * level) / 20f) * (1 + amt * 2)
        var env = 0f
        for (i in x.indices) {
            val a = abs(x[i]); env += (a - env) * (if (a > env) at else rl)
            val g = if (env > th) (th * (env / th).pow(1f / ratio)) / env else 1f
            x[i] *= g * make
        }
    }

    /** A soft clip into a tone filter: an overdrive. */
    private fun drive(x: FloatArray, rate: Int, amt: Float, tone: Float) {
        val pre = 1f + amt * 30f; val norm = (1 / tanh(pre.toDouble())).toFloat()
        val a = (1 - exp(-2 * PI * (600.0 * 2.0.pow(tone * 4.5)) / rate)).toFloat()
        var z = 0f
        for (i in x.indices) { val y = (tanh((x[i] * pre).toDouble()) * norm * .6).toFloat(); z += (y - z) * a; x[i] = z }
    }

    /** A hard clip with a gate: a fuzz. Octave folds the wave over itself, an octave up. */
    private fun fuzz(x: FloatArray, amt: Float, oct: Float) {
        val pre = 4f + amt * 80f
        for (i in x.indices) {
            var v = x[i]
            if (oct > .05f) v = v * (1 - oct) + abs(v) * 2 * oct
            v = (v * pre).coerceIn(-1f, 1f)
            x[i] = v * .5f
        }
    }

    /** A swept band-pass: Sweep is where the pedal sits, Follow how far your playing pushes it (an auto-wah). */
    private fun wah(x: FloatArray, rate: Int, sweep: Float, follow: Float) {
        var env = 0f; var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        val ea = (1 - exp(-1.0 / (.01 * rate))).toFloat(); val er = (1 - exp(-1.0 / (.15 * rate))).toFloat()
        var b0 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
        for (i in x.indices) {
            val a = abs(x[i]); env += (a - env) * (if (a > env) ea else er)
            if (i % 32 == 0) {
                val pos = (sweep + follow * minOf(1f, env * 6f)).coerceIn(0f, 1f)
                val f = 350.0 * 2.0.pow(pos * 3.0); val w = 2 * PI * f / rate; val al = sin(w) / (2 * 5.0); val a0 = 1 + al
                b0 = al / a0; b2 = -al / a0; a1 = -2 * cos(w) / a0; a2 = (1 - al) / a0
            }
            val y = b0 * x[i] + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x[i].toDouble(); y2 = y1; y1 = y
            x[i] = (y * 3).toFloat()
        }
    }

    /** A tempo delay, a little darker each repeat. */
    private fun delay(x: FloatArray, rate: Int, bpm: Int, time: Float, repeats: Float, mix: Float) {
        val d = (rate * 60.0 / maxOf(40, bpm) / 4 * delaySteps(time)).toInt().coerceAtLeast(1)
        val fb = .15f + .7f * repeats
        val buf = FloatArray(d); var w = 0; var lp = 0f
        for (i in x.indices) {
            val e = buf[w]
            lp += (e - lp) * .5f
            buf[w] = x[i] + lp * fb
            x[i] = x[i] + e * mix
            w = (w + 1) % d
        }
    }

    /** The note a frequency is nearest, and how many cents it is off (-50..50), for the tuner. */
    fun noteOf(hz: Float): Pair<String, Int> {
        if (hz <= 0f) return "" to 0
        val m = 69 + 12 * log2(hz / 440.0)
        val n = m.roundToInt()
        return Theory.NN[((n % 12) + 12) % 12] + (n / 12 - 1) to ((m - n) * 100).roundToInt()
    }
}
