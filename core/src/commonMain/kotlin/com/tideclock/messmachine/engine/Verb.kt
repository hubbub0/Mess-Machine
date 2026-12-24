package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * MM-P218 (Dec 23, Tyler: "reverb has been sounding weird in live"): one reverb for the whole app. The pad Verb, the
 * Verb pedal's room and shimmer, and the Vox Skull (takes and live) all use this.
 *
 * Design: a stereo pre-delay, six all-pass diffusers a side, then an 8-line feedback delay network mixed by an 8 x 8
 * Hadamard matrix (it keeps every bit of energy, so the decay is set only by each line's own gain), with a short
 * all-pass inside each line. Four lines move very
 * slowly (under 1 Hz, a few samples), which breaks up the fixed notes a plain network rings at. Each line has a one-pole
 * damping filter set in Hz, so the tail sounds the same at 44.1, 48 and 96 kHz. Left and right are two orthogonal mixes of
 * the eight lines (low correlation, wide).
 *
 * The delay lengths never change once built: Size moves the decay time (each line's gain) and the damping, so turning a
 * knob while it rings is smooth (the old design jumped its comb lengths and clicked). Shimmer feeds an octave-up copy of
 * the tail back in, through a DC blocker and a soft limit, so it rises and can never run away. Freeze stops the input
 * and lets the lines keep everything (gain 1, no damping); let go and it fades from there.
 *
 * Every buffer is made here; [process] allocates nothing and takes no locks.
 */
class Verb(@JvmField val rate: Int) {
    companion object {
        /** Settings "Old reverb" (MM-P218, the lead's call for an A/B): true plays the old four-comb design everywhere. */
        @Volatile @JvmField var useOld = false

        // the network's lines and the diffusers, in samples at 48 kHz (all prime, none a simple ratio of another)
        private val LINES = intArrayOf(1009, 1301, 1601, 1907, 2213, 2551, 2903, 3251)
        // a short all-pass inside each line: every pass round the network smears a little more (denser, fewer notes)
        private val LINE_AP = intArrayOf(131, 173, 229, 281, 331, 383, 439, 491)
        private const val LINE_AP_G = .55f
        private val DIFF_L = intArrayOf(149, 113, 397, 293, 89, 199)
        private val DIFF_R = intArrayOf(157, 107, 409, 281, 95, 207)
        private val DIFF_G = floatArrayOf(.72f, .72f, .62f, .62f, .7f, .7f)
        // four lines move slowly, each at its own rate (tuned Dec 23 against the audit's harness)
        private val MOD_LINE = intArrayOf(1, 6, 3, 4)
        private val MOD_HZ = doubleArrayOf(.53, .77, .61, .89)
        // left and right read the lines through two orthogonal sign patterns (rows of the Hadamard matrix)
        private val OUT_L = floatArrayOf(1f, 1f, -1f, -1f, 1f, 1f, -1f, -1f)
        private val OUT_R = floatArrayOf(1f, -1f, 1f, -1f, 1f, -1f, 1f, -1f)
        private const val MAX_PRE = .12

        /** A Damp knob (0..1, the old per-sample damping) as a corner in Hz: .25 is about 9.7 kHz, as before. */
        fun dampHz(v: Float): Float = (-ln(v.coerceIn(.02f, .98f).toDouble()) * 44100 / (2 * PI)).toFloat().coerceIn(300f, 20000f)

        /** Decay time for a Size, from a table of (size, seconds) pairs, so each place keeps the lengths it had. */
        fun t60(size: Float, table: FloatArray): Float {
            val s = size.coerceIn(0f, 1f)
            var i = 0
            while (i + 3 < table.size && table[i + 2] < s) i += 2
            val x0 = table[i]; val y0 = table[i + 1]; val x1 = table[i + 2]; val y1 = table[i + 3]
            val f = if (x1 > x0) (s - x0) / (x1 - x0) else 0f
            // between points the time moves on a log scale (a decay heard as even steps)
            return exp(ln(y0) + (ln(y1) - ln(y0)) * f)
        }
        /** The pad Verb's Size: the decay the old shared space had (0.65 s at .2, 1 s at .5, 3.6 s at .9). */
        @JvmField val PAD = floatArrayOf(0f, .45f, .2f, .65f, .5f, 1.03f, .9f, 3.6f, 1f, 5f)
        /** The Verb pedal's room. */
        @JvmField val ROOM = floatArrayOf(0f, .3f, .2f, .42f, .5f, .93f, .85f, 2.7f, 1f, 4f)
        /** The Verb pedal's shimmer: longer, it is meant to hang. */
        @JvmField val SHIMMER = floatArrayOf(0f, .6f, .2f, .92f, .5f, 2.2f, .85f, 3.6f, 1f, 4.5f)
        /** The Vox Skull's Space: a small room to a cave. */
        @JvmField val SKULL = floatArrayOf(0f, .28f, .1f, .35f, .45f, .84f, .8f, 2.3f, .95f, 4.5f, 1f, 5.5f)
    }

    private val sc = rate / 48000.0
    private val len = IntArray(8) { maxOf(16, (LINES[it] * sc).toInt()) }
    private val modDepth = .0005 * rate
    // one buffer size for all eight lines, so one write head serves them all
    private val bufN = len[7] + (modDepth * 2).toInt() + 8
    private val lines = Array(8) { FloatArray(bufN) }
    private var w = 0
    private val nd = DIFF_L.size
    private val dl = Array(nd) { FloatArray(maxOf(4, (DIFF_L[it] * sc).toInt())) }
    private val dr = Array(nd) { FloatArray(maxOf(4, (DIFF_R[it] * sc).toInt())) }
    private val dli = IntArray(nd); private val dri = IntArray(nd)
    private val lap = Array(8) { FloatArray(maxOf(4, (LINE_AP[it] * sc).toInt())) }
    private val lapi = IntArray(8)
    // which of the four slow movers a line follows (-1 = it stays still)
    private val modOf = IntArray(8) { i -> MOD_LINE.indexOf(i) }
    private val ph = DoubleArray(4) { it * 1.7 }
    private val inc = DoubleArray(4) { 2 * PI * MOD_HZ[it] / rate }
    private val mm = DoubleArray(4)
    private val preL = FloatArray((MAX_PRE * rate).toInt() + 4); private val preR = FloatArray(preL.size); private var pw = 0
    private val z = FloatArray(8)
    private val g = FloatArray(8); private val gT = FloatArray(8)
    private val y = FloatArray(8)
    private var damp = .25f; private var dampT = .25f
    private var inG = 1f; private var inT = 1f
    private var pre = .008f * rate; private var preT = pre
    private var shim = 0f; private var shimT = 0f
    private val shifter = Pedals.Shifter(rate, .06)
    private val dcR = exp(-2 * PI * 40.0 / rate).toFloat()
    private var shX = 0f; private var shY = 0f; private var shLp = 0f; private var shBack = 0f
    private var frozen = false
    private var t60Now = 1f
    /** What came out of the last [process] or [processMono]. */
    @JvmField var outL = 0f
    @JvmField var outR = 0f
    /** The wet level: the network's sum is scaled so a held note's tail sits about where the old design's did. */
    private val outG = .525f / sqrt(8f)

    init { set(1f, 9700f, .008f, 0f); snap() }

    /**
     * Decay time in seconds (to -60 dB), damping corner in Hz, pre-delay in seconds, shimmer 0..1 (0 = none). Glides
     * there over about 20 ms, so it may be called every block, even every sample, while the tail rings.
     */
    fun set(t60: Float, dampHz: Float, preSec: Float, shimmer: Float) {
        t60Now = t60.coerceIn(.1f, 30f)
        for (i in 0 until 8) gT[i] = 10.0.pow(-3.0 * len[i] / (t60Now * rate)).toFloat()
        dampT = exp(-2 * PI * dampHz.coerceIn(200f, rate * .45f) / rate).toFloat()
        preT = (preSec.coerceIn(0f, MAX_PRE.toFloat()) * rate)
        shimT = shimmer.coerceIn(0f, 1f)
    }

    /** Jump straight to the set values (a new take, a fresh space). */
    fun snap() { for (i in 0 until 8) g[i] = gT[i]; damp = dampT; pre = preT; shim = shimT; inG = inT }

    /** Freeze: the tail keeps ringing what it has (no new input, no loss); false lets it fade from there. */
    fun freeze(on: Boolean) { frozen = on; inT = if (on) 0f else 1f }
    val isFrozen: Boolean get() = frozen

    /** Frames it takes for something sent in to come back out and settle: the longest line plus the pre-delay. */
    fun longest(): Int = len[7] + preL.size

    /** One stereo frame in; the result is in [outL] and [outR]. */
    fun process(inL: Float, inR: Float) {
        // the knobs glide (about 20 ms), so nothing jumps
        val k = .0025f * 48000f / rate
        for (i in 0 until 8) { val tg = if (frozen) 1f else gT[i]; g[i] += (tg - g[i]) * k }
        val dT = if (frozen) 0f else dampT
        damp += (dT - damp) * k
        inG += (inT - inG) * k
        shim += ((if (frozen) 0f else shimT) - shim) * k
        // the pre-delay moves at most a sample per 4 samples (a slight bend, never a click)
        val dp = preT - pre; pre += if (dp > .25f) .25f else if (dp < -.25f) -.25f else dp
        preL[pw] = inL * inG + shBack; preR[pw] = inR * inG + shBack
        var a = pw - pre; if (a < 0) a += preL.size
        var ai = a.toInt(); val af = a - ai; if (ai >= preL.size) ai -= preL.size
        val ai2 = if (ai + 1 >= preL.size) 0 else ai + 1
        var xl = preL[ai] + (preL[ai2] - preL[ai]) * af
        var xr = preR[ai] + (preR[ai2] - preR[ai]) * af
        pw++; if (pw >= preL.size) pw = 0
        // diffusers: the first echoes smear into a wash within a few milliseconds
        for (d in 0 until nd) {
            val bl = dl[d]; val il = dli[d]; val ol = bl[il]; val gd = DIFF_G[d]
            val vl = xl + ol * gd; bl[il] = vl; xl = ol - vl * gd
            dli[d] = if (il + 1 >= bl.size) 0 else il + 1
            val br = dr[d]; val ir = dri[d]; val or = br[ir]
            val vr = xr + or * gd; br[ir] = vr; xr = or - vr * gd
            dri[d] = if (ir + 1 >= br.size) 0 else ir + 1
        }
        // read the eight lines (four of them move slowly)
        for (q in 0 until 4) { mm[q] = modDepth * (1 + sin(ph[q])); ph[q] += inc[q]; if (ph[q] > 2 * PI) ph[q] -= 2 * PI }
        var ol = 0f; var or = 0f
        for (i in 0 until 8) {
            val b = lines[i]
            var o: Float
            val mq = modOf[i]
            if (mq >= 0) {
                var r = w - len[i] - mm[mq]; while (r < 0) r += b.size
                var ri = r.toInt(); val rf = (r - ri).toFloat(); if (ri >= b.size) ri -= b.size
                val ri2 = if (ri + 1 >= b.size) 0 else ri + 1
                o = b[ri] + (b[ri2] - b[ri]) * rf
            } else { var r = w - len[i]; if (r < 0) r += b.size; o = b[r] }
            run { val lb = lap[i]; val li = lapi[i]; val lo = lb[li]; val lv = o + lo * LINE_AP_G; lb[li] = lv; o = lo - lv * LINE_AP_G; lapi[i] = if (li + 1 >= lb.size) 0 else li + 1 }
            z[i] = o * (1 - damp) + z[i] * damp
            y[i] = z[i] * g[i]
            ol += o * OUT_L[i]; or += o * OUT_R[i]
        }
        // the 8 x 8 Hadamard mix, in three butterfly passes, scaled to keep the energy
        var h = 1
        while (h < 8) {
            var i = 0
            while (i < 8) {
                for (j in i until i + h) { val p = y[j]; val q = y[j + h]; y[j] = p + q; y[j + h] = p - q }
                i += h * 2
            }
            h *= 2
        }
        val n = .35355339f
        for (i in 0 until 8) {
            val b = lines[i]
            val inj = if (i and 1 == 0) xl else xr
            b[w] = y[i] * n + inj * (if (i and 2 == 0) .5f else -.5f)
        }
        w++; if (w >= bufN) w = 0
        outL = ol * outG; outR = or * outG
        // shimmer: an octave up of the tail, without DC, softly limited, back into the input
        if (shim > 1e-4f || shBack != 0f) {
            val up = shifter.next((outL + outR) * .5f, 2.0)
            val hp = up - shX + dcR * shY; shX = up; shY = hp
            shLp += (hp - shLp) * .35f
            // small-signal loop gain shim x 0.6 (0.36 at the pedal's .6): it rises with every pass, and always dies away
            val fb = shLp * shim * .6f
            shBack = (tanh(fb * 4.0) * .25).toFloat()
            if (shim <= 1e-4f && kotlin.math.abs(shBack) < 1e-7f) shBack = 0f
        }
    }

    /** Mono in, mono out (the mid); [outR] - [outL] is still there for a caller that wants the width. */
    fun processMono(x: Float): Float { process(x, x); return (outL + outR) * .7071f }

    /** Empty every line (a new take). */
    fun clear() {
        for (b in lines) b.fill(0f); for (b in dl) b.fill(0f); for (b in dr) b.fill(0f); for (b in lap) b.fill(0f); lapi.fill(0)
        dli.fill(0); dri.fill(0); preL.fill(0f); preR.fill(0f); z.fill(0f); y.fill(0f)
        shifter.reset(); shX = 0f; shY = 0f; shLp = 0f; shBack = 0f; outL = 0f; outR = 0f; frozen = false; inT = 1f; snap()
    }
}
