package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * MM-P100 (Dec 16, Tyler: "a live pedal station... I'd love it to visually look like a set of pedals"): the Pedal
 * Station's stomp boxes. Phone mic first. A take goes through the pedals that are on, in chain order, and lands on a
 * pad. Every knob is 0..1; a pedal's defaults are a sound worth hearing on its own.
 *
 * MM-P117 (Dec 18, Tyler: "where's our verb... it'd be fun to have a synth pedal"): six more pedals (Verb, Chorus,
 * Tremolo, Octave, Bit crush, Synth), and the board became a running chain ([Board]) that makes all its memory when it
 * is built, so the same code runs on a take now and on the mic as you play later (MM-P119).
 */
object Pedals {
    class Pedal(
        @JvmField val id: String, @JvmField val name: String, @JvmField val knobs: Array<String>, @JvmField val defs: FloatArray,
        /** One plain line: what it does to your sound. */
        @JvmField val what: String = "",
    )

    /** The board as it is drawn: two rows of six. */
    @JvmField val ALL: List<Pedal> = listOf(
        Pedal("tuner", "Tuner", arrayOf(), floatArrayOf(), "Shows the note you play. Changes nothing."),
        Pedal("squash", "Squash", arrayOf("Squash", "Level"), floatArrayOf(.5f, .5f), "Evens out loud and quiet notes."),
        Pedal("drive", "Drive", arrayOf("Drive", "Tone"), floatArrayOf(.5f, .6f), "Warm dirt, like an amp turned up."),
        Pedal("fuzz", "Fuzz", arrayOf("Fuzz", "Octave"), floatArrayOf(.6f, 0f), "Square, buzzing, all the way broken."),
        Pedal("wah", "Wah", arrayOf("Sweep", "Follow"), floatArrayOf(.5f, .6f), "A vowel that opens when you dig in."),
        Pedal("delay", "Delay", arrayOf("Time", "Repeats", "Mix"), floatArrayOf(.4f, .4f, .35f), "Echoes in time with the beat."),
        Pedal("verb", "Verb", arrayOf("Type", "Size", "Mix"), floatArrayOf(0f, .5f, .35f), "A room, a spring tank, or shimmer."),
        Pedal("chorus", "Chorus", arrayOf("Speed", "Depth", "Mix"), floatArrayOf(.3f, .5f, .5f), "A wobbly second you, a bit out of tune."),
        Pedal("trem", "Tremolo", arrayOf("Rate", "Depth", "Chop"), floatArrayOf(.25f, .6f, .2f), "The volume pulses in time with the beat."),
        Pedal("octave", "Octave", arrayOf("Low", "Dry"), floatArrayOf(.7f, .8f), "Adds the same notes an octave below."),
        Pedal("crush", "Crush", arrayOf("Bits", "Rate", "Mix"), floatArrayOf(.5f, .35f, 1f), "Old video game grit."),
        Pedal("synth", "Synth", arrayOf("Wave", "Tone", "Mix"), floatArrayOf(0f, .5f, .7f), "Follows the note you play with a synth."),
    )

    /** The order the sound goes through them, whatever the board shows. Octave and Synth first, so dirt and space land on them too. */
    @JvmField val CHAIN: List<String> = listOf("squash", "octave", "synth", "drive", "fuzz", "wah", "crush", "chorus", "trem", "delay", "verb")

    fun pedal(id: String): Pedal? = ALL.firstOrNull { it.id == id }

    /** The delay's time in sixteenth steps for its Time knob. */
    fun delaySteps(v: Float): Int = intArrayOf(1, 2, 3, 4, 6, 8)[(v.coerceIn(0f, 1f) * 5).roundToInt()]

    /** The tremolo's cycle in sixteenth steps for its Rate knob: 1/2, 1/4, eighth triplets, 1/8, 1/16. */
    fun tremSteps(v: Float): Double = doubleArrayOf(8.0, 4.0, 8.0 / 3.0, 2.0, 1.0)[(v.coerceIn(0f, 1f) * 4).roundToInt()]

    /** 0 room, 1 spring, 2 shimmer. */
    fun verbType(v: Float): Int = (v.coerceIn(0f, 1f) * 2.99f).toInt()

    /** 0 saw, 1 square, 2 sub (an octave down), 3 fifths. */
    fun synthWave(v: Float): Int = (v.coerceIn(0f, 1f) * 3.99f).toInt()

    /** The crusher's bits for its Bits knob, 12 down to 3. */
    fun crushBits(v: Float): Int = (12 - v.coerceIn(0f, 1f) * 9).roundToInt()

    /** What a knob reads on screen. */
    fun label(pedal: String, knob: Int, v: Float): String = when {
        pedal == "delay" && knob == 0 -> arrayOf("1/16", "1/8", "3/16", "1/4", "3/8", "1/2")[(v.coerceIn(0f, 1f) * 5).roundToInt()]
        pedal == "fuzz" && knob == 1 -> if (v < .05f) "off" else "${(v * 100).roundToInt()}%"
        pedal == "verb" && knob == 0 -> arrayOf("room", "spring", "shimmer")[verbType(v)]
        pedal == "trem" && knob == 0 -> arrayOf("1/2", "1/4", "1/8 triplet", "1/8", "1/16")[(v.coerceIn(0f, 1f) * 4).roundToInt()]
        pedal == "synth" && knob == 0 -> arrayOf("saw", "square", "sub", "fifths")[synthWave(v)]
        pedal == "crush" && knob == 0 -> "${crushBits(v)} bits"
        pedal == "crush" && knob == 1 -> if (v < .03f) "full" else "1/${crushHold(v)}"
        else -> "${(v * 100).roundToInt()}%"
    }

    internal fun crushHold(v: Float): Int = 1 + (v.coerceIn(0f, 1f) * v.coerceIn(0f, 1f) * 40).toInt()

    /**
     * A take through the pedals that are on, in chain order. The Delay's and the Verb's tails are added after the
     * take, so the last repeats are not cut off. The tuner changes nothing.
     */
    fun run(take: Sample, on: Set<String>, knobs: Map<String, FloatArray>, bpm: Int): Sample {
        fun k(id: String, i: Int): Float = knobs[id]?.getOrNull(i) ?: pedal(id)!!.defs[i]
        val rate = take.rate
        var tail = 0
        if ("delay" in on) tail = (rate * 60.0 / maxOf(40, bpm) / 4 * delaySteps(k("delay", 0)) * (2 + 10 * k("delay", 1))).toInt()
        if ("verb" in on) tail = maxOf(tail, (rate * (if (verbType(k("verb", 0)) == 2) 2.5 + 3 * k("verb", 1) else 1.0 + 2.5 * k("verb", 1))).toInt())
        tail = tail.coerceAtMost(rate * 6)
        val x = take.data.copyOf(take.data.size + tail)
        val board = Board(rate)
        board.configure(on, knobs, bpm)
        // Fix list E1: start the take's reverb at its set Size and pre-delay, as live play does on a fresh mic (reset
        // snaps them); before, a take glided over the first 30 ms from the reverb's built-in values
        board.reset()
        // Fix list E1: the same 20 Hz DC blocker the live rig puts on the mic when a pedal is on (MM-P194), so the take
        // gets exactly the chain you heard live (MM-P193)
        if (board.anyOn()) micDcBlock(x, rate)
        board.process(x, 0, x.size)
        // keep it out of clipping without changing its shape
        var peak = 0f
        for (v in x) peak = maxOf(peak, abs(v))
        if (peak > .98f) { val g = .98f / peak; for (i in x.indices) x[i] *= g }
        return Sample(take.key, x, rate)
    }

    /**
     * MM-P194 / Fix list E1: the live mic's DC blocker (20 Hz, one pole), run over a whole take (its silent tail too).
     * The live rig runs the same filter sample by sample ([LiveRig.mixInto]); takes run it too, so live = take (MM-P193).
     */
    fun micDcBlock(x: FloatArray, rate: Int) {
        val r = micDcR(rate); var px = 0f; var py = 0f
        for (i in x.indices) { val v = x[i]; val y = v - px + r * py; px = v; py = y; x[i] = y }
    }
    /** The DC blocker's pole at this rate. */
    fun micDcR(rate: Int): Float = exp(-2 * PI * 20.0 / rate).toFloat()

    /** The note a frequency is nearest, and how many cents it is off (-50..50), for the tuner. */
    fun noteOf(hz: Float): Pair<String, Int> {
        if (hz <= 0f) return "" to 0
        val m = 69 + 12 * log2(hz / 440.0)
        val n = m.roundToInt()
        return Theory.NN[((n % 12) + 12) % 12] + (n / 12 - 1) to ((m - n) * 100).roundToInt()
    }

    /**
     * A pitch shifter that runs as it goes: two read heads walking a short ring, each faded in and out (sine squared,
     * so the two always add to one). [ratio] 0.5 is an octave down, 2 an octave up. Allocates only when built.
     */
    class Shifter(rate: Int, winSec: Double) {
        private val win = maxOf(64, (rate * winSec).toInt())
        private val buf = FloatArray(win * 2 + 8)
        private var w = 0
        private var ph = 0.0

        fun next(x: Float, ratio: Double): Float {
            buf[w] = x
            ph += (1 - ratio) / win
            ph -= floor(ph)
            var p2 = ph + .5
            if (p2 >= 1) p2 -= 1
            val s1 = sin(PI * ph); val s2 = sin(PI * p2)
            val y = read(ph * win + 1) * s1 * s1 + read(p2 * win + 1) * s2 * s2
            w++; if (w == buf.size) w = 0
            return y.toFloat()
        }

        private fun read(d: Double): Double {
            var at = w - d
            while (at < 0) at += buf.size
            val i = at.toInt(); val f = at - i
            val a = buf[i % buf.size]; val b = buf[(i + 1) % buf.size]
            return a + (b - a) * f
        }

        fun reset() { buf.fill(0f); w = 0; ph = 0.0 }
    }

    /** MM-P218: the new reverb's wet level against the old room's at the same Mix. */
    private const val VERB_WET = 1.9f
    /** MM-P221: the Verb pedal's types level-matched at the same Mix (measured on a pink burst at Size .5). */
    private const val SHIM_TRIM = .68f
    // fix list F13 (Dec 23): the spring was trimmed level with the room on a pink burst (-24.7 dB), which left it 7 dB under
    // the room on a plucked note or a voice; this sits it within about 2 dB of the room on those (and 4.7 dB over on the burst)
    private const val SPRING_TRIM = .103f
    private const val TUNER = 0; private const val SQUASH = 1; private const val DRIVE = 2; private const val FUZZ = 3
    private const val WAH = 4; private const val DELAY = 5; private const val VERB = 6; private const val CHORUS = 7
    private const val TREM = 8; private const val OCT = 9; private const val CRUSH = 10; private const val SYNTH = 11

    /**
     * MM-P117: the pedalboard as a running chain. Every buffer is made here, so [process] allocates nothing and takes no
     * locks: it can run on the mic thread (live play, MM-P119) as well as over a whole take. [configure] is called off
     * the audio thread when a pedal is stomped or a knob turns; the new numbers are picked up on the next sample.
     */
    class Board(@JvmField val rate: Int) {
        private val on = BooleanArray(ALL.size)
        /*
         * Fix list F4 (Dec 23): each pedal fades in and out over 30 ms (live play switching chains turns every pedal off
         * at once), so a ringing Verb or Delay fades instead of cutting; a pedal that faded all the way out is emptied the
         * moment it comes back on, so no frozen old tail plays out on the new note. A board that has not run yet starts
         * with its pedals as set (a take is not faded in).
         */
        private val gv = FloatArray(ALL.size)
        private val stale = BooleanArray(ALL.size)
        private var started = false
        private val fadeStep = 1f / (.03f * rate)
        /** Fix list F10: the reverb design last run, so switching Old reverb empties the one switched to. */
        private var lastOld = Verb.useOld
        private val kn = Array(ALL.size) { ALL[it].defs.copyOf() }
        private val chain = IntArray(CHAIN.size) { i -> ALL.indexOfFirst { it.id == CHAIN[i] } }
        private val one = FloatArray(1)

        // Squash
        private var sqTh = 1f; private var sqRatio = 1f; private var sqAt = 0f; private var sqRl = 0f; private var sqMake = 1f; private var sqEnv = 0f
        // Drive
        private var drPre = 1f; private var drNorm = 1f; private var drA = 1f; private var drZ = 0f
        // Fuzz
        private var fzPre = 1f; private var fzOct = 0f
        // Wah
        private var wEnv = 0f; private var wx1 = 0.0; private var wx2 = 0.0; private var wy1 = 0.0; private var wy2 = 0.0
        private var wb0 = 0.0; private var wb2 = 0.0; private var wa1 = 0.0; private var wa2 = 0.0; private var wN = 0
        private val wEa = (1 - exp(-1.0 / (.01 * rate))).toFloat(); private val wEr = (1 - exp(-1.0 / (.15 * rate))).toFloat()
        // Delay: up to 8 sixteenths at 40 bpm
        private val dBuf = FloatArray(rate * 3 + 2); private var dW = 0; private var dD = 1; private var dFb = 0f; private var dMix = 0f; private var dLp = 0f
        // Verb: room and shimmer share four combs and two all-passes sized for the biggest room; the spring has its own tank
        private val cBase = intArrayOf(1116, 1188, 1277, 1356); private val aBase = intArrayOf(556, 441)
        private val maxSc = rate / 44100.0 * 1.7
        private val combs = Array(4) { FloatArray((cBase[it] * maxSc).toInt() + 2) }; private val cLen = IntArray(4) { 8 }; private val cI = IntArray(4); private val cZ = FloatArray(4)
        private val aps = Array(2) { FloatArray((aBase[it] * maxSc).toInt() + 2) }; private val aLen = IntArray(2) { 8 }; private val aI = IntArray(2)
        private var vType = 0; private var vFb = .8f; private var vDamp = .3f; private var vMix = 0f; private var vShimFb = 0f
        private val shimmer = Shifter(rate, .06); private var shimLp = 0f
        // MM-P218 (Dec 23): room and shimmer on the one app reverb (Verb.kt); the combs above are Settings' Old reverb
        private val rv = Verb(rate); private var side = 0f
        /** MM-P228: this sample's duck gain on the wet of the Delay and the Verb (1 = none). */
        private var dk = 1f
        // MM-P194 (Dec 23): a DC blocker (one-pole high pass at 40 Hz) on the octave-up feedback, so the loop can never
        // build a stuck offset (Shimmer at Size .8 and up used to grow into DC and pin the output)
        private val dcR = exp(-2 * PI * 40.0 / rate).toFloat(); private var shimX = 0f; private var shimY = 0f
        private var fzX = 0f; private var fzY = 0f; private var fzX2 = 0f; private var fzY2 = 0f
        private val sDisp = Array(6) { FloatArray((intArrayOf(13, 19, 29, 41, 53, 67)[it] * rate / 44100.0).toInt() + 2) }; private val sDI = IntArray(6)
        private val sLoop = FloatArray((.07 * rate).toInt() + 4); private var sW = 0; private var sLen = 1; private var sFb = 0f; private var sLp = 0f; private var sHp = 0f
        // MM-P196 (Dec 23): the spring's loop length glides to a new Size over about 30 ms (read between two samples), so
        // turning Size live bends the tail a little instead of clicking; -1 until the first sample
        private var sLenF = -1f; private val sGl = 1f / (.03f * rate)
        private val sHpA = (1 - exp(-2 * PI * 220.0 / rate)).toFloat(); private val sLpA = (1 - exp(-2 * PI * 3800.0 / rate)).toFloat()
        // Chorus
        private val chBuf = FloatArray((.06 * rate).toInt() + 4); private var chW = 0; private var chPh = 0.0; private var chInc = 0.0; private var chDepth = 0.0; private var chMix = 0f
        // Tremolo
        private var trPh = 0.0; private var trInc = 0.0; private var trDepth = 0f; private var trChop = 1f; private var trNorm = 1f
        // Octave
        private val oct = Shifter(rate, .05); private var ocLp1 = 0f; private var ocLp2 = 0f; private var ocLow = 0f; private var ocDry = 1f
        private val ocA = (1 - exp(-2 * PI * 1100.0 / rate)).toFloat()
        // Crush
        private var crQ = 2048f; private var crHold = 1; private var crN = 0; private var crHeld = 0f; private var crMix = 1f
        // Synth: it hears the pitch the way the tuner does, then plays a voice of its own on it
        private val tracker = MouthTracker(rate).also { it.wantPitch = true; it.gateDb = -50f }
        private var syHz = 0.0; private var syF = 0.0; private var syQuiet = 0; private var syEnv = 0f; private var syAmp = 0f
        private var syPh1 = 0.0; private var syPh2 = 0.0; private var syL1 = 0f; private var syL2 = 0f; private var syWave = 0; private var syCut = 1f; private var syMix = 0f
        private val syAt = (1 - exp(-1.0 / (.004 * rate))).toFloat(); private val syRl = (1 - exp(-1.0 / (.09 * rate))).toFloat()
        private val syGlide = 1 - exp(-1.0 / (.012 * rate)); private val syAmpA = (1 - exp(-1.0 / (.006 * rate))).toFloat()

        /** Which pedals are on, every knob, and the tempo (for Delay and Tremolo). Not for the audio thread. */
        fun configure(onIds: Collection<String>, knobs: Map<String, FloatArray>, bpm: Int) {
            for (i in ALL.indices) {
                val p = ALL[i]
                on[i] = p.id in onIds
                val src = knobs[p.id]
                // F4: a pedal turned off with no knobs sent keeps its own while it fades out
                if (src != null || on[i]) for (j in p.defs.indices) kn[i][j] = (src?.getOrNull(j) ?: p.defs[j]).coerceIn(0f, 1f)
                if (!started) gv[i] = if (on[i]) 1f else 0f
            }
            val b = maxOf(40, bpm)
            // Squash: fast attack, a quarter-second release, ratio up to 10 to 1, then make-up gain from Level
            run { val amt = kn[SQUASH][0]; val level = kn[SQUASH][1]
                sqTh = 10f.pow(-(6f + 30f * amt) / 20f); sqRatio = 1.5f + 8.5f * amt
                sqAt = (1 - exp(-1.0 / (.003 * rate))).toFloat(); sqRl = (1 - exp(-1.0 / (.25 * rate))).toFloat()
                sqMake = 10f.pow((-6f + 24f * level) / 20f) * (1 + amt * 2) }
            run { val amt = kn[DRIVE][0]; val tone = kn[DRIVE][1]
                drPre = 1f + amt * 30f; drNorm = (1 / tanh(drPre.toDouble())).toFloat()
                drA = (1 - exp(-2 * PI * (600.0 * 2.0.pow(tone * 4.5)) / rate)).toFloat() }
            fzPre = 4f + kn[FUZZ][0] * 80f; fzOct = kn[FUZZ][1]
            dD = (rate * 60.0 / b / 4 * delaySteps(kn[DELAY][0])).toInt().coerceIn(1, dBuf.size - 1)
            dFb = .15f + .7f * kn[DELAY][1]; dMix = kn[DELAY][2]
            // Verb
            vType = verbType(kn[VERB][0])
            val size = kn[VERB][1]
            val sc = rate / 44100.0 * (.5 + size * 1.15)
            for (c in 0 until 4) cLen[c] = (cBase[c] * sc).toInt().coerceIn(8, combs[c].size - 1)
            for (a in 0 until 2) aLen[a] = (aBase[a] * sc).toInt().coerceIn(8, aps[a].size - 1)
            vFb = if (vType == 2) (.84f + size * .12f).coerceAtMost(.955f) else (.7f + size * .25f).coerceAtMost(.95f)
            vDamp = if (vType == 2) .18f else .32f
            vMix = kn[VERB][2]
            // MM-P194: the shimmer's own loop gain (4 combs x 1 / (1 - feedback) x 0.03 x this) kept under 0.6 at every Size
            vShimFb = if (vType == 2) minOf(.55f, .6f * (1 - vFb) / .12f) else 0f
            run { val sh = vType == 2; rv.set(Verb.t60(size, if (sh) Verb.SHIMMER else Verb.ROOM), if (sh) 12000f else 8000f, .004f + .02f * size, if (sh) .6f else 0f); if (!started) rv.snap() }
            sLen = ((.03 + size * .035) * rate).toInt().coerceIn(8, sLoop.size - 2)
            sFb = .6f + size * .3f
            // Chorus: 0.1 to 3 wobbles a second, the delay swinging up to 12 ms either side of 14 ms
            chInc = (.1 + kn[CHORUS][0] * 2.9) / rate; chDepth = kn[CHORUS][1] * .011 * rate; chMix = kn[CHORUS][2]
            // Tremolo: in time with the beat; Chop turns the smooth wave into a square one
            trInc = 1.0 / (rate * 60.0 / b / 4 * tremSteps(kn[TREM][0])); trDepth = kn[TREM][1]
            trChop = 1f + kn[TREM][2] * 9f; trNorm = (1 / tanh(trChop.toDouble())).toFloat()
            ocLow = kn[OCT][0]; ocDry = kn[OCT][1]
            crQ = 2f.pow(crushBits(kn[CRUSH][0]) - 1); crHold = crushHold(kn[CRUSH][1]); crMix = kn[CRUSH][2]
            syWave = synthWave(kn[SYNTH][0])
            syCut = (1 - exp(-2 * PI * (180.0 * 2.0.pow(kn[SYNTH][1] * 5.4)) / rate)).toFloat()
            syMix = kn[SYNTH][2]
        }

        /** True when any pedal that changes the sound is on. */
        fun anyOn(): Boolean { for (i in 1 until on.size) if (on[i]) return true; return false }
        /** F4: on, or still fading out. */
        private fun anyRunning(): Boolean { for (i in 1 until on.size) if (on[i] || gv[i] > 0f) return true; return false }

        /** Run [n] samples of [x] from [off] through the chain, in place. Allocates nothing. */
        fun process(x: FloatArray, off: Int, n: Int) = process(x, off, n, null, null)

        /**
         * MM-P218: the same, and the reverb's width into [sideOut] (sample i - off; left = x + side, right = x - side) for
         * live play, which is stereo. A take stays mono.
         */
        fun process(x: FloatArray, off: Int, n: Int, sideOut: FloatArray?) = process(x, off, n, sideOut, null)

        /** MM-P228: and a duck gain per sample (sample i - off) on the Delay's and the Verb's wet (live play's Duck). */
        fun process(x: FloatArray, off: Int, n: Int, sideOut: FloatArray?, duck: FloatArray?) {
            started = true
            val old = Verb.useOld
            if (old != lastOld) { lastOld = old; if (old) clearOldVerb() else rv.clear() }
            if (!anyRunning()) { if (sideOut != null) sideOut.fill(0f, 0, n); return }
            for (i in off until off + n) {
                side = 0f
                dk = if (duck != null) duck[i - off] else 1f
                var v = x[i]
                for (c in chain) {
                    var g = gv[c]
                    if (on[c]) {
                        if (stale[c]) { clearPedal(c); stale[c] = false }
                        if (g < 1f) { g += fadeStep; if (g > 1f) g = 1f; gv[c] = g }
                    } else {
                        if (g <= 0f) continue
                        g -= fadeStep; if (g <= 0f) { g = 0f; stale[c] = true }; gv[c] = g
                    }
                    val y = when (c) {
                        SQUASH -> squash(v); OCT -> octave(v); SYNTH -> synth(v); DRIVE -> drive(v); FUZZ -> fuzz(v); WAH -> wah(v)
                        CRUSH -> crush(v); CHORUS -> chorus(v); TREM -> trem(v); DELAY -> delay(v); VERB -> verb(v); else -> v
                    }
                    if (g >= 1f) v = y else { v += (y - v) * g; if (c == VERB) side *= g }
                }
                x[i] = v
                if (sideOut != null) sideOut[i - off] = side
            }
        }

        private fun squash(v: Float): Float {
            val a = abs(v); sqEnv += (a - sqEnv) * (if (a > sqEnv) sqAt else sqRl)
            val g = if (sqEnv > sqTh) (sqTh * (sqEnv / sqTh).pow(1f / sqRatio)) / sqEnv else 1f
            return v * g * sqMake
        }

        /** Clipping makes overtones past what a phone can play, which fold back as wrong notes. Clipped at 4x, they are gone. */
        private val drOver = Over(); private val fzOver = Over()
        /** A soft clip into a tone filter: an overdrive. */
        private fun drive(v: Float): Float {
            val y = drOver.run(v) { (tanh((it * drPre).toDouble()) * drNorm * .6).toFloat() }
            drZ += (y - drZ) * drA
            return drZ
        }

        /** A hard clip: a fuzz. Octave folds the wave over itself, an octave up. */
        private fun fuzz(v0: Float): Float {
            var v = v0
            if (fzOct > .05f) {
                v = v * (1 - fzOct) + abs(v) * 2 * fzOct
                // MM-P194: folding the wave (abs) leaves an offset; take it out before the clip
                val y = v - fzX + dcR * fzY; fzX = v; fzY = y; v = y
            }
            // MM-P194: and after the clip, which leaves an offset of its own on an uneven wave
            val c = fzOver.run(v) { (it * fzPre).coerceIn(-1f, 1f) * .5f }
            val y = c - fzX2 + dcR * fzY2; fzX2 = c; fzY2 = y
            return y
        }

        /** A swept band-pass: Sweep is where the pedal sits, Follow how far your playing pushes it (an auto-wah). */
        private fun wah(v: Float): Float {
            val a = abs(v); wEnv += (a - wEnv) * (if (a > wEnv) wEa else wEr)
            if (wN++ % 32 == 0) {
                val pos = (kn[WAH][0] + kn[WAH][1] * minOf(1f, wEnv * 6f)).coerceIn(0f, 1f)
                val f = 350.0 * 2.0.pow(pos * 3.0); val w = 2 * PI * f / rate; val al = sin(w) / (2 * 5.0); val a0 = 1 + al
                wb0 = al / a0; wb2 = -al / a0; wa1 = -2 * cos(w) / a0; wa2 = (1 - al) / a0
            }
            val y = wb0 * v + wb2 * wx2 - wa1 * wy1 - wa2 * wy2
            wx2 = wx1; wx1 = v.toDouble(); wy2 = wy1; wy1 = y
            return (y * 3).toFloat()
        }

        /** A tempo delay, a little darker each repeat. */
        private fun delay(v: Float): Float {
            var r = dW - dD; if (r < 0) r += dBuf.size
            val e = dBuf[r]
            dLp += (e - dLp) * .5f
            dBuf[dW] = v + dLp * dFb
            dW++; if (dW == dBuf.size) dW = 0
            return v + e * dMix * dk
        }

        /** Room and shimmer: a Schroeder space (shimmer feeds an octave up back in); spring: a dispersive drippy tank. */
        private fun verb(v: Float): Float {
            if (vType == 1) {
                sHp += (v - sHp) * sHpA
                var s = v - sHp
                for (k in 0 until 6) {
                    val b = sDisp[k]; val len = b.size - 1; val o = b[sDI[k]]
                    b[sDI[k]] = s + o * .65f
                    s = o - s * .65f
                    sDI[k]++; if (sDI[k] >= len) sDI[k] = 0
                }
                sLenF = if (sLenF < 0f) sLen.toFloat() else sLenF + (sLen - sLenF) * sGl
                var rf = sW - sLenF; if (rf < 0f) rf += sLoop.size
                val ri = rf.toInt(); val fr = rf - ri; val r2 = if (ri + 1 >= sLoop.size) 0 else ri + 1
                val back = sLoop[ri] + (sLoop[r2] - sLoop[ri]) * fr
                sLp += (back - sLp) * sLpA
                sLoop[sW] = s * .5f + sLp * sFb
                sW++; if (sW == sLoop.size) sW = 0
                // MM-P221: trimmed to sit level with the room at the same Mix (its tuned loop ran about 25 dB hotter)
                return v * (1 - vMix * .4f) + (sLp * 1.8f + back * .4f) * vMix * SPRING_TRIM
            }
            if (!Verb.useOld) {
                val y = rv.processMono(v)
                side = (rv.outL - rv.outR) * .5f * vMix * VERB_WET * dk * (if (vType == 2) SHIM_TRIM else 1f)
                return v * (1 - vMix * .5f) + y * vMix * VERB_WET * dk * (if (vType == 2) SHIM_TRIM else 1f)
            }
            val inp = v * .03f + shimLp * vShimFb * .03f
            var y = 0f
            for (c in 0 until 4) {
                val b = combs[c]; val o = b[cI[c]]
                cZ[c] = o * (1 - vDamp) + cZ[c] * vDamp
                b[cI[c]] = inp + cZ[c] * vFb
                cI[c]++; if (cI[c] >= cLen[c]) cI[c] = 0
                y += o
            }
            for (a in 0 until 2) {
                val b = aps[a]; val o = b[aI[a]]
                b[aI[a]] = y + o * .5f
                y = o - y
                aI[a]++; if (aI[a] >= aLen[a]) aI[a] = 0
            }
            if (vShimFb > 0f) { val up = shimmer.next(y, 2.0); val hp = up - shimX + dcR * shimY; shimX = up; shimY = hp; shimLp += (hp - shimLp) * .35f }
            return v * (1 - vMix * .5f) + y * vMix * 3f
        }

        private fun chorus(v: Float): Float {
            chBuf[chW] = v
            chPh += chInc; if (chPh >= 1) chPh -= 1
            val base = .014 * rate
            val d1 = base + chDepth * sin(2 * PI * chPh)
            val d2 = base + chDepth * sin(2 * PI * (chPh + .33))
            val wet = (tap(chBuf, chW, d1) + tap(chBuf, chW, d2)) * .5
            chW++; if (chW == chBuf.size) chW = 0
            return (v * (1 - chMix * .5f) + wet * chMix).toFloat()
        }

        private fun tap(b: FloatArray, w: Int, d: Double): Double {
            var at = w - d
            while (at < 0) at += b.size
            val i = at.toInt(); val f = at - i
            val a = b[i % b.size]; val c = b[(i + 1) % b.size]
            return a + (c - a) * f
        }

        private fun trem(v: Float): Float {
            trPh += trInc; if (trPh >= 1) trPh -= 1
            val s = (tanh(sin(2 * PI * trPh) * trChop) * trNorm).toFloat()
            return v * (1 - trDepth * (.5f - .5f * s))
        }

        /** The octave below: the shifter at half speed, smoothed so it sits under the note like a bass. */
        private fun octave(v: Float): Float {
            val lo = oct.next(v, .5)
            ocLp1 += (lo - ocLp1) * ocA; ocLp2 += (ocLp1 - ocLp2) * ocA
            return v * ocDry + ocLp2 * ocLow * 1.6f
        }

        private fun crush(v: Float): Float {
            if (crN <= 0) { crHeld = v; crN = crHold }
            crN--
            val c = kotlin.math.round(crHeld * crQ) / crQ
            return v * (1 - crMix) + c * crMix
        }

        /** The synth: the pitch you play (read every 8 ms), a voice on it that rises and falls with how hard you play. */
        private fun synth(v: Float): Float {
            one[0] = v
            tracker.feed(one, 0, 1)
            val hz = tracker.hz
            if (hz > 40f) { syHz = hz.toDouble(); syQuiet = 0 } else syQuiet++
            if (syF <= 0.0) syF = syHz
            syF += (syHz - syF) * syGlide
            val a = abs(v); syEnv += (a - syEnv) * (if (a > syEnv) syAt else syRl)
            val target = if (syHz > 0 && syQuiet < rate / 8) syEnv else 0f
            syAmp += (target - syAmp) * syAmpA
            val f = when (syWave) { 2 -> syF * .5; else -> syF }
            syPh1 += f / rate; if (syPh1 >= 1) syPh1 -= 1
            syPh2 += f * 1.5 / rate; if (syPh2 >= 1) syPh2 -= 1
            val o = when (syWave) {
                0 -> 2 * syPh1 - 1
                1 -> if (syPh1 < .5) .8 else -.8
                2 -> (2 * syPh1 - 1) * .7 + (if (syPh1 < .5) .35 else -.35)
                else -> (2 * syPh1 - 1) * .6 + (2 * syPh2 - 1) * .45
            }.toFloat()
            syL1 += (o - syL1) * syCut; syL2 += (syL1 - syL2) * syCut
            return v * (1 - syMix) + syL2 * syAmp * syMix * 2.2f
        }

        /** Empty every tank and echo (a new take). */
        /** F4: empty one pedal (it faded all the way out and is coming back on). Audio thread; makes nothing. */
        private fun clearPedal(c: Int) {
            when (c) {
                SQUASH -> sqEnv = 0f
                DRIVE -> drZ = 0f
                FUZZ -> { fzX = 0f; fzY = 0f; fzX2 = 0f; fzY2 = 0f }
                WAH -> { wEnv = 0f; wx1 = 0.0; wx2 = 0.0; wy1 = 0.0; wy2 = 0.0; wN = 0 }
                DELAY -> { dBuf.fill(0f); dW = 0; dLp = 0f }
                VERB -> { clearOldVerb(); rv.clear(); side = 0f; for (b in sDisp) b.fill(0f); sDI.fill(0); sLoop.fill(0f); sW = 0; sLp = 0f; sHp = 0f; sLenF = -1f }
                CHORUS -> { chBuf.fill(0f); chW = 0 }
                OCT -> { oct.reset(); ocLp1 = 0f; ocLp2 = 0f }
                CRUSH -> { crN = 0; crHeld = 0f }
                SYNTH -> { tracker.reset(); syHz = 0.0; syF = 0.0; syQuiet = 0; syEnv = 0f; syAmp = 0f; syL1 = 0f; syL2 = 0f }
            }
        }
        /** The old room and shimmer (Settings' Old reverb): every comb and all-pass emptied. */
        private fun clearOldVerb() { for (b in combs) b.fill(0f); for (b in aps) b.fill(0f); cI.fill(0); aI.fill(0); cZ.fill(0f); shimmer.reset(); shimLp = 0f; shimX = 0f; shimY = 0f }

        fun reset() {
            for (i in ALL.indices) { gv[i] = if (on[i]) 1f else 0f; stale[i] = false }
            sqEnv = 0f; drZ = 0f; wEnv = 0f; wx1 = 0.0; wx2 = 0.0; wy1 = 0.0; wy2 = 0.0; wN = 0
            dBuf.fill(0f); dW = 0; dLp = 0f
            for (b in combs) b.fill(0f); for (b in aps) b.fill(0f); rv.clear(); side = 0f; cI.fill(0); aI.fill(0); cZ.fill(0f); shimmer.reset(); shimLp = 0f; shimX = 0f; shimY = 0f; fzX = 0f; fzY = 0f; fzX2 = 0f; fzY2 = 0f; drOver.reset(); fzOver.reset()
            for (b in sDisp) b.fill(0f); sDI.fill(0); sLoop.fill(0f); sW = 0; sLp = 0f; sHp = 0f
            chBuf.fill(0f); chW = 0; chPh = 0.0; trPh = 0.0
            oct.reset(); ocLp1 = 0f; ocLp2 = 0f; crN = 0; crHeld = 0f
            sLenF = -1f
            tracker.reset(); syHz = 0.0; syF = 0.0; syQuiet = 0; syEnv = 0f; syAmp = 0f; syPh1 = 0.0; syPh2 = 0.0; syL1 = 0f; syL2 = 0f
        }
    }

    /* ---------------- MM-P118: presets ---------------- */

    /**
     * A preset: which pedals are on and their knobs. [aim] is the band or style it is aiming at (shown in brackets), so
     * the name says what it sounds like without claiming to be anyone.
     */
    class Preset(@JvmField val name: String, @JvmField val aim: String, @JvmField val what: String, @JvmField val on: List<String>, @JvmField val knobs: Map<String, FloatArray>)

    @JvmField val PRESETS: List<Preset> = listOf(
        Preset("Funk clean", "Chili Peppers", "Squashed, bright and dry, a small room: single notes that pop.",
            listOf("squash", "chorus", "verb"), mapOf("squash" to floatArrayOf(.62f, .55f), "chorus" to floatArrayOf(.2f, .2f, .2f), "verb" to floatArrayOf(0f, .2f, .16f))),
        Preset("Dry slapback", "Cake", "One quick echo right behind each note, no reverb, a little bite.",
            listOf("drive", "delay"), mapOf("drive" to floatArrayOf(.14f, .75f), "delay" to floatArrayOf(0f, 0f, .45f))),
        Preset("Grunge wall", "Nirvana", "Thick broken chords, loud and soft at once.",
            listOf("drive", "fuzz", "verb"), mapOf("drive" to floatArrayOf(.7f, .45f), "fuzz" to floatArrayOf(.42f, 0f), "verb" to floatArrayOf(0f, .3f, .12f))),
        Preset("Doom fuzz", "Black Sabbath", "Slow, dark and huge, with a growl an octave down.",
            listOf("octave", "drive", "fuzz", "verb"), mapOf("octave" to floatArrayOf(.45f, .9f), "drive" to floatArrayOf(.3f, .12f), "fuzz" to floatArrayOf(.9f, 0f), "verb" to floatArrayOf(0f, .7f, .2f))),
        Preset("Shoegaze haze", "My Bloody Valentine", "A blur of fuzz, wobble and shimmer that never quite stops.",
            listOf("fuzz", "chorus", "delay", "verb"), mapOf("fuzz" to floatArrayOf(.5f, .3f), "chorus" to floatArrayOf(.25f, .8f, .6f), "delay" to floatArrayOf(.4f, .5f, .35f), "verb" to floatArrayOf(1f, .85f, .6f))),
        Preset("Surf spring", "Dick Dale", "Drippy spring reverb and a fast pulse.",
            listOf("drive", "trem", "verb"), mapOf("drive" to floatArrayOf(.1f, .85f), "trem" to floatArrayOf(.75f, .45f, .15f), "verb" to floatArrayOf(.5f, .6f, .9f))),
        Preset("Lo-fi tape", "bedroom pop", "Worn, warbly and small, like a cassette left in the sun.",
            listOf("drive", "crush", "chorus", "verb"), mapOf("drive" to floatArrayOf(.2f, .2f), "crush" to floatArrayOf(.35f, .3f, .6f), "chorus" to floatArrayOf(.12f, .35f, .45f), "verb" to floatArrayOf(0f, .15f, .2f))),
        Preset("Wah funk", "70s funk", "A quacking wah that opens every time you hit the strings.",
            listOf("squash", "wah"), mapOf("squash" to floatArrayOf(.5f, .5f), "wah" to floatArrayOf(.28f, .9f))),
        Preset("Octave bass", "Jack White", "A guitar that hits like a bass: the octave below, squashed and dirty.",
            listOf("squash", "octave", "drive"), mapOf("squash" to floatArrayOf(.6f, .5f), "octave" to floatArrayOf(1f, .35f), "drive" to floatArrayOf(.3f, .2f))),
        Preset("Synth lead", "synth solo", "Your guitar line comes out as a synth, with an echo behind it.",
            listOf("synth", "chorus", "delay", "verb"), mapOf("synth" to floatArrayOf(0f, .55f, .85f), "chorus" to floatArrayOf(.3f, .3f, .3f), "delay" to floatArrayOf(.4f, .35f, .3f), "verb" to floatArrayOf(0f, .4f, .2f))),
    )
}
