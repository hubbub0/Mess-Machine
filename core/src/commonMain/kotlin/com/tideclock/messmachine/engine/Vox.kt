package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * MM-P101 (Dec 16, Tyler: "maybe it could be a medical diagram of somebody's mouth, throat, lungs, and each organ can be a
 * different unit"): Vox, a singer's body where every organ is one effect. Same rule as the Pedal Station: you record
 * and hear the organs on the take. A take goes Throat, Mouth, Lungs, Breath, Skull.
 *  - Throat: pitch fix. Each moment's pitch is read and pulled to the nearest note of the mess's key. Not studio grade.
 *  - Mouth: tone (dark to bright) and a vowel it leans toward.
 *  - Lungs: squash (a compressor), so the quiet words come up.
 *  - Breath: grit (saturation) and air (the top end).
 *  - Skull: the space, a small room to a cave, and how much of it.
 */
object Vox {
    class Organ(
        @JvmField val id: String, @JvmField val name: String, @JvmField val knobs: Array<String>, @JvmField val defs: FloatArray,
        /** MM-P120: the short label on the chart, the organ's one job. */
        @JvmField val job: String = "",
        /** MM-P120: one plain line on what it does to your voice. */
        @JvmField val what: String = "",
    )

    @JvmField val ALL: List<Organ> = listOf(
        Organ("skull", "Skull", arrayOf("Space", "Mix"), floatArrayOf(.45f, .25f), "room", "The space your voice is in: a small room, a hall, a cave."),
        Organ("mouth", "Mouth", arrayOf("Tone", "Vowel"), floatArrayOf(.55f, 0f), "tone", "Dark to bright, and a vowel your voice leans toward."),
        // MM-P121: Shift moves the whole voice down or up an octave (Demon and Chipmunk)
        Organ("throat", "Throat", arrayOf("Pull", "Speed", "Shift"), floatArrayOf(.8f, .7f, .5f), "pulls to key", "Pulls every note to the nearest note of the key. Shift drops or lifts it an octave."),
        Organ("lungs", "Lungs", arrayOf("Squash", "Level"), floatArrayOf(.5f, .5f), "squash", "Brings the quiet words up and holds the loud ones down."),
        Organ("breath", "Breath", arrayOf("Grit", "Air"), floatArrayOf(.25f, .4f), "grit and air", "Grit is dirt on the voice; Air is the breathy top."),
    )

    /** MM-P121: the Throat's Shift knob in semitones: an octave down, off, an octave up. */
    fun shiftSemis(v: Float): Int = if (v < .33f) -12 else if (v > .66f) 12 else 0

    fun organ(id: String): Organ? = ALL.firstOrNull { it.id == id }

    fun label(organ: String, knob: Int, v: Float): String = when {
        organ == "mouth" && knob == 1 -> if (v < .05f) "none" else arrayOf("A", "E", "I", "O", "U")[((v - .05f) / .95f * 4.99f).toInt().coerceIn(0, 4)]
        organ == "skull" && knob == 0 -> if (v < .33f) "small room" else if (v < .66f) "hall" else "cave"
        organ == "throat" && knob == 2 -> when (shiftSemis(v)) { -12 -> "down an octave"; 12 -> "up an octave"; else -> "off" }
        else -> "${(v * 100).roundToInt()}%"
    }

    /** A take through the organs that are on. The Skull's tail is added after the take. */
    fun run(take: Sample, on: Set<String>, knobs: Map<String, FloatArray>, root: Int, scale: String): Sample {
        fun k(id: String, i: Int): Float = knobs[id]?.getOrNull(i) ?: organ(id)!!.defs[i]
        val rate = take.rate
        val tail = if ("skull" in on) (rate * (.6 + 2.4 * k("skull", 0))).toInt() else 0
        var x = take.data.copyOf(take.data.size + tail)
        // Fix list E1: the live mic's DC blocker when an organ is on, as live play does (MM-P193, MM-P194)
        if (on.any { organ(it) != null }) Pedals.micDcBlock(x, rate)
        if ("throat" in on) x = throat(x, rate, k("throat", 0), k("throat", 1), root, scale, shiftSemis(k("throat", 2)))
        if ("mouth" in on) mouth(x, rate, k("mouth", 0), k("mouth", 1))
        if ("lungs" in on) lungs(x, rate, k("lungs", 0), k("lungs", 1))
        if ("breath" in on) breath(x, rate, k("breath", 0), k("breath", 1))
        if ("skull" in on) skull(x, rate, k("skull", 0), k("skull", 1))
        var peak = 0f
        for (v in x) peak = maxOf(peak, abs(v))
        if (peak > .98f) { val g = .98f / peak; for (i in x.indices) x[i] *= g }
        return Sample(take.key, x, rate)
    }

    /** The note of the key nearest a pitch (in MIDI notes, fractional in), for the Throat. */
    fun nearestInKey(m: Double, root: Int, scale: String): Int {
        val steps = Theory.SCALES[scale] ?: Theory.SCALES["Chromatic"]!!
        val c = m.roundToInt()
        var best = c; var bd = 99.0
        for (n in c - 2..c + 2) {
            val pc = ((n - root) % 12 + 12) % 12
            if (pc !in steps) continue
            val d = abs(n - m)
            if (d < bd) { bd = d; best = n }
        }
        return best
    }

    /**
     * Pitch fix: the pitch read every 8 ms (the Mouth tracker's own reading), each pulled toward the nearest note of the
     * key by Pull, gliding there at Speed, then the take re-pitched by two crossfaded read heads, as Harmony does.
     */
    private fun throat(x: FloatArray, rate: Int, pull: Float, speed: Float, root: Int, scale: String, shift: Int = 0): FloatArray {
        val sh = 2.0.pow(shift / 12.0)
        val tr = MouthTracker(rate)
        tr.wantPitch = true; tr.gateDb = -55f
        val hop = maxOf(32, (rate * .008).roundToInt())
        val ratios = FloatArray(x.size / hop + 2) { sh.toFloat() }
        var i = 0; var h = 0; var cur = 1.0
        val glide = .05 + .9 * speed
        while (i < x.size) {
            val n = minOf(hop, x.size - i)
            tr.feed(x, i, n)
            val hz = tr.hz
            val want = if (hz > 60f) {
                val m = 69 + 12 * ln(hz / 440.0) / ln(2.0)
                val t = nearestInKey(m, root, scale)
                2.0.pow((t - m) * pull / 12.0)
            } else 1.0
            cur += (want - cur) * glide
            ratios[h++] = (cur * sh).toFloat()
            i += n
        }
        // the shift: two read heads 40 ms apart, each faded in and out, the window walking at (1 - ratio)
        val out = FloatArray(x.size)
        val win = .04 * rate
        var ph = 0.0
        // a reading describes the window that ended there, about 16 ms back, so it is used that much earlier
        val lat = (rate * .016).toInt()
        for (j in x.indices) {
            val r = ratios[((j + lat) / hop).coerceAtMost(ratios.size - 1)].toDouble()
            ph += (1 - r) / win
            ph -= floor(ph)
            val p2 = (ph + .5) % 1.0
            val g1 = 1 - abs(2 * ph - 1); val g2 = 1 - abs(2 * p2 - 1)
            out[j] = (read(x, j - ph * win) * g1 + read(x, j - p2 * win) * g2).toFloat()
        }
        return out
    }

    /**
     * MM-P120: the note the Throat pulls to, every [hopSec] seconds of a take (-1 where nothing clear was sung), so
     * the chart can show it as the take plays.
     */
    fun noteTrack(x: FloatArray, rate: Int, root: Int, scale: String, hopSec: Double = .05): IntArray {
        val tr = MouthTracker(rate)
        tr.wantPitch = true; tr.gateDb = -55f
        val hop = maxOf(32, (rate * hopSec).roundToInt())
        val out = IntArray(x.size / hop + 1) { -1 }
        var i = 0; var h = 0
        while (i < x.size && h < out.size) {
            val n = minOf(hop, x.size - i)
            tr.feed(x, i, n)
            val hz = tr.hz
            if (hz > 60f) out[h] = nearestInKey(69 + 12 * ln(hz / 440.0) / ln(2.0), root, scale)
            h++; i += n
        }
        return out
    }

    /* ---------------- MM-P121: presets ---------------- */

    class Preset(@JvmField val name: String, @JvmField val what: String, @JvmField val on: List<String>, @JvmField val knobs: Map<String, FloatArray>)

    @JvmField val PRESETS: List<Preset> = listOf(
        Preset("Mumble rap", "A quick pitch snap that still slides a little, squashed flat, a small room.", listOf("throat", "lungs", "breath", "skull"),
            mapOf("throat" to floatArrayOf(1f, .8f, .5f), "lungs" to floatArrayOf(.9f, .62f), "breath" to floatArrayOf(.3f, .55f), "skull" to floatArrayOf(.1f, .18f))),
        Preset("Choir hall", "Soft, gently in key, an O shape, a big hall.", listOf("throat", "mouth", "lungs", "skull"),
            mapOf("throat" to floatArrayOf(.6f, .45f, .5f), "mouth" to floatArrayOf(.45f, .8f), "lungs" to floatArrayOf(.3f, .5f), "skull" to floatArrayOf(.6f, .55f))),
        Preset("Radio DJ", "Close, loud and squashed, a little grit, no room.", listOf("mouth", "lungs", "breath"),
            mapOf("mouth" to floatArrayOf(.68f, 0f), "lungs" to floatArrayOf(.88f, .72f), "breath" to floatArrayOf(.32f, .3f))),
        Preset("Robot", "Every note snapped to the key at once, heavy grit, an I shape, bone dry.", listOf("throat", "mouth", "breath"),
            mapOf("throat" to floatArrayOf(1f, 1f, .5f), "mouth" to floatArrayOf(.6f, .6f), "breath" to floatArrayOf(.9f, .2f))),
        Preset("Demon", "An octave down, dark and dirty, in a cave.", listOf("throat", "mouth", "breath", "skull"),
            mapOf("throat" to floatArrayOf(0f, .7f, 0f), "mouth" to floatArrayOf(.25f, 0f), "breath" to floatArrayOf(.55f, .1f), "skull" to floatArrayOf(.8f, .35f))),
        Preset("Chipmunk", "An octave up and bright.", listOf("throat", "mouth", "lungs"),
            mapOf("throat" to floatArrayOf(0f, .7f, 1f), "mouth" to floatArrayOf(.72f, 0f), "lungs" to floatArrayOf(.4f, .5f))),
        Preset("Whisper", "All breath and air, squashed up close.", listOf("mouth", "lungs", "breath", "skull"),
            mapOf("mouth" to floatArrayOf(.75f, 0f), "lungs" to floatArrayOf(.8f, .62f), "breath" to floatArrayOf(.1f, 1f), "skull" to floatArrayOf(.2f, .15f))),
        Preset("Arena shout", "Gritty, pushed hard, a big hall behind it.", listOf("lungs", "breath", "skull"),
            mapOf("lungs" to floatArrayOf(.9f, .7f), "breath" to floatArrayOf(.6f, .5f), "skull" to floatArrayOf(.6f, .45f))),
        Preset("Bedroom lo-fi", "Very dark and muffled, a bit dirty, a roomy hall behind it.", listOf("mouth", "lungs", "breath", "skull"),
            mapOf("mouth" to floatArrayOf(.15f, 0f), "lungs" to floatArrayOf(.5f, .5f), "breath" to floatArrayOf(.35f, .2f), "skull" to floatArrayOf(.4f, .35f))),
        Preset("Cave preacher", "A booming O in a huge cave.", listOf("mouth", "lungs", "breath", "skull"),
            mapOf("mouth" to floatArrayOf(.45f, .8f), "lungs" to floatArrayOf(.6f, .6f), "breath" to floatArrayOf(.2f, .3f), "skull" to floatArrayOf(.95f, .55f))),
    )

    private fun read(x: FloatArray, at: Double): Double {
        val i = floor(at).toInt()
        if (i < 0 || i + 1 >= x.size) return 0.0
        val f = at - i
        return x[i] * (1 - f) + x[i + 1] * f
    }

    /** Tone: a tilt (dark under half, bright over), and a vowel the voice leans toward (two band-pass peaks mixed in). */
    private fun mouth(x: FloatArray, rate: Int, tone: Float, vowel: Float) {
        val lpA = (1 - exp(-2 * PI * 1200.0 / rate)).toFloat()
        var lp = 0f
        val tilt = (tone - .5f) * 2f
        for (i in x.indices) {
            lp += (x[i] - lp) * lpA
            val hi = x[i] - lp
            x[i] = if (tilt >= 0) x[i] + hi * tilt * 1.2f else lp + hi * (1 + tilt)
        }
        if (vowel < .05f) return
        val peaks = arrayOf(doubleArrayOf(730.0, 1090.0), doubleArrayOf(530.0, 1840.0), doubleArrayOf(270.0, 2290.0), doubleArrayOf(570.0, 840.0), doubleArrayOf(300.0, 870.0))[((vowel - .05f) / .95f * 4.99f).toInt().coerceIn(0, 4)]
        val y = FloatArray(x.size)
        for (f in peaks) {
            val w = 2 * PI * f / rate; val al = sin(w) / (2 * 6.0); val a0 = 1 + al
            val b0 = al / a0; val b2 = -al / a0; val a1 = -2 * cos(w) / a0; val a2 = (1 - al) / a0
            var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
            for (i in x.indices) {
                val v = b0 * x[i] + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = x[i].toDouble(); y2 = y1; y1 = v
                y[i] += v.toFloat()
            }
        }
        for (i in x.indices) x[i] = x[i] * .6f + y[i] * 1.4f
    }

    private fun lungs(x: FloatArray, rate: Int, amt: Float, level: Float) {
        val th = 10f.pow(-(8f + 26f * amt) / 20f); val ratio = 2f + 6f * amt
        val at = (1 - exp(-1.0 / (.005 * rate))).toFloat(); val rl = (1 - exp(-1.0 / (.18 * rate))).toFloat()
        val make = 10f.pow((-6f + 20f * level) / 20f) * (1 + amt * 1.5f)
        var env = 0f
        for (i in x.indices) {
            val a = abs(x[i]); env += (a - env) * (if (a > env) at else rl)
            val g = if (env > th) (th * (env / th).pow(1f / ratio)) / env else 1f
            x[i] *= g * make
        }
    }

    private fun breath(x: FloatArray, rate: Int, grit: Float, air: Float) {
        val pre = 1f + grit * 12f; val norm = (1 / tanh(pre.toDouble())).toFloat()
        val hpA = (1 - exp(-2 * PI * 6000.0 / rate)).toFloat()
        var lp = 0f
        for (i in x.indices) {
            val d = (tanh((x[i] * pre).toDouble()) * norm).toFloat()
            var v = x[i] * (1 - grit) + d * grit * .8f
            lp += (v - lp) * hpA
            v += (v - lp) * air * 1.6f
            x[i] = v
        }
    }

    /** MM-P218: the Skull's wet level against the old space's at the same Mix. */
    internal const val SKULL_WET = 2.1f
    /** MM-P218: the Skull's settings on the app reverb: decay from Space, a little pre-delay as the room grows. */
    internal fun skullSet(v: Verb, space: Float) = v.set(Verb.t60(space, Verb.SKULL), 8400f, .003f + .012f * space, 0f)

    /**
     * The Skull: the app reverb (MM-P218, Verb.kt) with Space as its decay; Settings' Old reverb keeps the small Schroeder
     * space it was (four combs and two all-passes, its size the comb lengths and how long they ring).
     */
    private fun skull(x: FloatArray, rate: Int, space: Float, mix: Float) {
        if (!Verb.useOld) {
            val v = Verb(rate); skullSet(v, space); v.snap()
            for (i in x.indices) { val y = v.processMono(x[i]); x[i] = x[i] * (1 - mix * .5f) + y * mix * SKULL_WET }
            return
        }
        val sc = rate / 44100.0 * (.6 + space * .9)
        val combs = intArrayOf(1116, 1188, 1277, 1356).map { (it * sc).toInt().coerceAtLeast(8) }
        val aps = intArrayOf(556, 441).map { (it * sc).toInt().coerceAtLeast(8) }
        val fb = .7f + space * .26f; val damp = .3f
        val cb = combs.map { FloatArray(it) }; val ci = IntArray(4); val cz = FloatArray(4)
        val ab = aps.map { FloatArray(it) }; val ai = IntArray(2)
        for (i in x.indices) {
            val inp = x[i] * .03f
            var y = 0f
            for (c in 0 until 4) {
                val b = cb[c]; val o = b[ci[c]]
                cz[c] = o * (1 - damp) + cz[c] * damp
                b[ci[c]] = inp + cz[c] * fb
                ci[c] = (ci[c] + 1) % b.size
                y += o
            }
            for (a in 0 until 2) {
                val b = ab[a]; val o = b[ai[a]]
                b[ai[a]] = y + o * .5f
                y = o - y
                ai[a] = (ai[a] + 1) % b.size
            }
            x[i] = x[i] * (1 - mix * .5f) + y * mix * 3f
        }
    }
}
