package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/** MM-P119: where the live mic's samples come from (Android: an AAudio input stream). Mono, at the engine's rate. */
interface LiveSource {
    /** Copy up to [frames] waiting samples into buf; returns how many. Called on the audio thread: must not block. */
    fun read(buf: FloatArray, frames: Int): Int
    /** Samples waiting right now. */
    fun waiting(): Int
    /** Throw away this many waiting samples (to keep the delay low when the mic runs ahead). */
    fun skip(frames: Int)
}

/**
 * MM-P119 (Tyler: "playing in a pool with like four bars and doing it with your FX on"): the mic played live through the
 * pedals and Vox organs that are on, mixed into the engine's output on the audio thread.
 *
 * These are streaming copies of the Pedal Station's Squash, Drive, Fuzz, Wah and Delay, and Vox's Mouth, Lungs, Breath and
 * Skull, so they sound like the take does. The Throat (pitch fix) and pedals added later play on takes only: a live pitch
 * fix needs to hear a whole cycle first, which is the delay this is trying to keep down.
 *
 * Nothing is made on the audio thread: every buffer is made when the rig is built, and the settings arrive as a whole new
 * array from the screen ([set]).
 */
class LiveRig(@JvmField val rate: Int) {
    @Volatile @JvmField var source: LiveSource? = null
    /** Playing out loud, or only reading the mic (the delay test keeps the mic drained without playing it). */
    @Volatile @JvmField var on = false
    /** The loudest sample of the last block played, for the meter. */
    @Volatile @JvmField var level = 0f
    /** Blocks where the mic had not caught up (each is a tiny gap you might hear as a crackle). */
    @Volatile @JvmField var gaps = 0
    /** Times the mic ran ahead and the extra was dropped. */
    @Volatile @JvmField var skips = 0
    /** Samples that were waiting at the start of each block, smoothed: the wait between the mic and the engine. */
    @Volatile @JvmField var waitFrames = 0f
    /** Blocks seen, so the screen can tell it is running. */
    @Volatile @JvmField var blocks = 0L

    /*
     * A take of what the live mic hears, dry (the pedals go on afterwards, as on any Pedal Station take). The buffer is
     * made on the screen's thread, so the audio thread never makes one.
     */
    @Volatile private var capBuf: FloatArray? = null
    @Volatile private var capN = 0
    fun captureStart(seconds: Int) { capN = 0; capBuf = FloatArray(rate * seconds) }
    /** The take so far (empty when none was started); stops taking. */
    fun captureStop(): FloatArray { val b = capBuf ?: return FloatArray(0); capBuf = null; return b.copyOf(minOf(capN, b.size)) }
    val capturing: Boolean get() = capBuf != null
    /** The take is as long as it can be. */
    val captureFull: Boolean get() { val b = capBuf; return b != null && capN >= b.size }

    @Volatile private var p = FloatArray(NP)
    private val inBuf = FloatArray(8192)
    private var primed = false
    private var last = 0f

    // effect state
    private var sqEnv = 0f; private var drZ = 0f
    private var wEnv = 0f; private var wx1 = 0.0; private var wx2 = 0.0; private var wy1 = 0.0; private var wy2 = 0.0
    private var wb0 = 0.0; private var wb2 = 0.0; private var wa1 = 0.0; private var wa2 = 0.0; private var wCount = 0
    private val dl = FloatArray(rate * 3 + 16); private var dlW = 0; private var dlLp = 0f
    private var moLp = 0f
    private val vz = DoubleArray(8)
    private val vCoef = DoubleArray(10); private var vVowel = -1
    private var luEnv = 0f; private var brLp = 0f
    private val combMax = IntArray(4) { (intArrayOf(1116, 1188, 1277, 1356)[it] * rate / 44100.0 * 1.5).toInt() + 8 }
    private val combs = Array(4) { FloatArray(combMax[it]) }
    private val ci = IntArray(4); private val cz = FloatArray(4)
    private val apMax = IntArray(2) { (intArrayOf(556, 441)[it] * rate / 44100.0 * 1.5).toInt() + 8 }
    private val aps = Array(2) { FloatArray(apMax[it]) }
    private val ai = IntArray(2)

    /**
     * New settings from the screen: which pedals and organs are on, their knobs (0..1, the defaults where missing), and
     * the tempo for the Delay. Ids the rig does not have are left out (they play on takes only).
     */
    fun set(pedals: Collection<String>, pedalKnobs: Map<String, FloatArray>, organs: Collection<String>, organKnobs: Map<String, FloatArray>, bpm: Int, volume: Float) {
        val a = FloatArray(NP)
        fun pk(id: String, i: Int, def: Float): Float = pedalKnobs[id]?.getOrNull(i) ?: def
        fun ok(id: String, i: Int, def: Float): Float = organKnobs[id]?.getOrNull(i) ?: def
        if ("squash" in pedals) { a[SQ] = 1f; a[SQ + 1] = pk("squash", 0, .5f); a[SQ + 2] = pk("squash", 1, .5f) }
        if ("drive" in pedals) { a[DR] = 1f; a[DR + 1] = pk("drive", 0, .5f); a[DR + 2] = pk("drive", 1, .6f) }
        if ("fuzz" in pedals) { a[FZ] = 1f; a[FZ + 1] = pk("fuzz", 0, .6f); a[FZ + 2] = pk("fuzz", 1, 0f) }
        if ("wah" in pedals) { a[WA] = 1f; a[WA + 1] = pk("wah", 0, .5f); a[WA + 2] = pk("wah", 1, .6f) }
        if ("delay" in pedals) {
            a[DL] = 1f
            val steps = Pedals.delaySteps(pk("delay", 0, .4f))
            a[DL + 1] = (rate * 60.0 / maxOf(40, bpm) / 4 * steps).toFloat().coerceIn(1f, (dl.size - 1).toFloat())
            a[DL + 2] = pk("delay", 1, .4f); a[DL + 3] = pk("delay", 2, .35f)
        }
        if ("mouth" in organs) { a[MO] = 1f; a[MO + 1] = ok("mouth", 0, .55f); a[MO + 2] = ok("mouth", 1, 0f) }
        if ("lungs" in organs) { a[LU] = 1f; a[LU + 1] = ok("lungs", 0, .5f); a[LU + 2] = ok("lungs", 1, .5f) }
        if ("breath" in organs) { a[BR] = 1f; a[BR + 1] = ok("breath", 0, .25f); a[BR + 2] = ok("breath", 1, .4f) }
        if ("skull" in organs) { a[SK] = 1f; a[SK + 1] = ok("skull", 0, .45f); a[SK + 2] = ok("skull", 1, .25f) }
        a[VOL] = volume.coerceIn(0f, 2f)
        p = a
    }

    /** The ids [set] can play live; anything else that is on plays on takes only. */
    fun plays(id: String): Boolean = id in LIVE_IDS

    /** Read this block's mic samples and, when on, play them through the chain into out (interleaved stereo). */
    fun mixInto(out: FloatArray, frames: Int) {
        val src = source ?: return
        blocks++
        val want = minOf(frames, inBuf.size)
        val have = src.waiting()
        waitFrames += (have - waitFrames) * .05f
        // wait until a whole block is there before starting, so the first block is not a gap
        if (!primed) { if (have < want) return; primed = true }
        var got = src.read(inBuf, want)
        if (got < want) {
            // the mic had not caught up: fade from the last sample to silence instead of a hard edge
            gaps++
            var v = if (got > 0) inBuf[got - 1] else last
            for (i in got until want) { v *= .97f; inBuf[i] = v }
            got = want
        }
        // the mic ran ahead (its clock is a hair faster than the speaker's): drop the extra so the delay stays low
        val left = src.waiting()
        if (left > want * 2 + 256) { src.skip(left - want); skips++ }
        last = inBuf[got - 1]
        val cb = capBuf
        if (cb != null) { var c = capN; for (i in 0 until want) { if (c >= cb.size) break; cb[c++] = inBuf[i] }; capN = c }
        if (!on) { level = 0f; return }
        val a = p
        process(a, inBuf, want)
        val vol = a[VOL]
        var pk = 0f
        for (i in 0 until want) {
            // a soft ceiling, so a shout through Fuzz never clips the whole mix
            var v = inBuf[i] * vol
            if (v > .9f || v < -.9f) v = (tanh(v.toDouble()) * .95).toFloat()
            out[i * 2] += v; out[i * 2 + 1] += v
            val av = abs(v); if (av > pk) pk = av
        }
        level = pk
    }

    private fun process(a: FloatArray, x: FloatArray, n: Int) {
        if (a[SQ] > 0) {
            val amt = a[SQ + 1]; val th = 10f.pow(-(6f + 30f * amt) / 20f); val ratio = 1.5f + 8.5f * amt
            val at = (1 - exp(-1.0 / (.003 * rate))).toFloat(); val rl = (1 - exp(-1.0 / (.25 * rate))).toFloat()
            val make = 10f.pow((-6f + 24f * a[SQ + 2]) / 20f) * (1 + amt * 2)
            for (i in 0 until n) { val v = abs(x[i]); sqEnv += (v - sqEnv) * (if (v > sqEnv) at else rl); val g = if (sqEnv > th) (th * (sqEnv / th).pow(1f / ratio)) / sqEnv else 1f; x[i] *= g * make }
        }
        if (a[DR] > 0) {
            val pre = 1f + a[DR + 1] * 30f; val norm = (1 / tanh(pre.toDouble())).toFloat()
            val c = (1 - exp(-2 * PI * (600.0 * 2.0.pow(a[DR + 2] * 4.5)) / rate)).toFloat()
            for (i in 0 until n) { val y = (tanh((x[i] * pre).toDouble()) * norm * .6).toFloat(); drZ += (y - drZ) * c; x[i] = drZ }
        }
        if (a[FZ] > 0) {
            val pre = 4f + a[FZ + 1] * 80f; val oct = a[FZ + 2]
            for (i in 0 until n) { var v = x[i]; if (oct > .05f) v = v * (1 - oct) + abs(v) * 2 * oct; x[i] = (v * pre).coerceIn(-1f, 1f) * .5f }
        }
        if (a[WA] > 0) {
            val sweep = a[WA + 1]; val follow = a[WA + 2]
            val ea = (1 - exp(-1.0 / (.01 * rate))).toFloat(); val er = (1 - exp(-1.0 / (.15 * rate))).toFloat()
            for (i in 0 until n) {
                val v = abs(x[i]); wEnv += (v - wEnv) * (if (v > wEnv) ea else er)
                if (wCount++ % 32 == 0) {
                    val pos = (sweep + follow * minOf(1f, wEnv * 6f)).coerceIn(0f, 1f)
                    val f = 350.0 * 2.0.pow(pos * 3.0); val w = 2 * PI * f / rate; val al = sin(w) / (2 * 5.0); val a0 = 1 + al
                    wb0 = al / a0; wb2 = -al / a0; wa1 = -2 * cos(w) / a0; wa2 = (1 - al) / a0
                }
                val y = wb0 * x[i] + wb2 * wx2 - wa1 * wy1 - wa2 * wy2
                wx2 = wx1; wx1 = x[i].toDouble(); wy2 = wy1; wy1 = y
                x[i] = (y * 3).toFloat()
            }
        }
        if (a[DL] > 0) {
            val d = a[DL + 1].toInt(); val fb = .15f + .7f * a[DL + 2]; val mix = a[DL + 3]
            val size = dl.size
            for (i in 0 until n) {
                var r = dlW - d; if (r < 0) r += size
                val e = dl[r]
                dlLp += (e - dlLp) * .5f
                dl[dlW] = x[i] + dlLp * fb
                x[i] = x[i] + e * mix
                if (++dlW >= size) dlW = 0
            }
        }
        if (a[MO] > 0) {
            val lpA = (1 - exp(-2 * PI * 1200.0 / rate)).toFloat(); val tilt = (a[MO + 1] - .5f) * 2f
            for (i in 0 until n) { moLp += (x[i] - moLp) * lpA; val hi = x[i] - moLp; x[i] = if (tilt >= 0) x[i] + hi * tilt * 1.2f else moLp + hi * (1 + tilt) }
            val vw = a[MO + 2]
            if (vw >= .05f) {
                val vi = ((vw - .05f) / .95f * 4.99f).toInt().coerceIn(0, 4)
                if (vi != vVowel) { vVowel = vi; vowelCoefs(vi) }
                val c = vCoef
                for (i in 0 until n) {
                    val xin = x[i].toDouble()
                    var y = 0.0
                    for (b in 0 until 2) {
                        val o = b * 5; val z = b * 4
                        val v = c[o] * xin + c[o + 1] * vz[z + 1] - c[o + 2] * vz[z + 2] - c[o + 3] * vz[z + 3]
                        vz[z + 1] = vz[z]; vz[z] = xin; vz[z + 3] = vz[z + 2]; vz[z + 2] = v
                        y += v
                    }
                    x[i] = (xin * .6 + y * 1.4).toFloat()
                }
            }
        }
        if (a[LU] > 0) {
            val amt = a[LU + 1]; val th = 10f.pow(-(8f + 26f * amt) / 20f); val ratio = 2f + 6f * amt
            val at = (1 - exp(-1.0 / (.005 * rate))).toFloat(); val rl = (1 - exp(-1.0 / (.18 * rate))).toFloat()
            val make = 10f.pow((-6f + 20f * a[LU + 2]) / 20f) * (1 + amt * 1.5f)
            for (i in 0 until n) { val v = abs(x[i]); luEnv += (v - luEnv) * (if (v > luEnv) at else rl); val g = if (luEnv > th) (th * (luEnv / th).pow(1f / ratio)) / luEnv else 1f; x[i] *= g * make }
        }
        if (a[BR] > 0) {
            val grit = a[BR + 1]; val air = a[BR + 2]
            val pre = 1f + grit * 12f; val norm = (1 / tanh(pre.toDouble())).toFloat()
            val hpA = (1 - exp(-2 * PI * 6000.0 / rate)).toFloat()
            for (i in 0 until n) {
                val d = (tanh((x[i] * pre).toDouble()) * norm).toFloat()
                var v = x[i] * (1 - grit) + d * grit * .8f
                brLp += (v - brLp) * hpA
                v += (v - brLp) * air * 1.6f
                x[i] = v
            }
        }
        if (a[SK] > 0) {
            val space = a[SK + 1]; val mix = a[SK + 2]
            val sc = rate / 44100.0 * (.6 + space * .9)
            val fb = .7f + space * .26f; val damp = .3f
            for (i in 0 until n) {
                val inp = x[i] * .03f
                var y = 0f
                for (c in 0 until 4) {
                    val len = minOf(combMax[c], maxOf(8, (COMB[c] * sc).toInt()))
                    val b = combs[c]; if (ci[c] >= len) ci[c] = 0
                    val o = b[ci[c]]
                    cz[c] = o * (1 - damp) + cz[c] * damp
                    b[ci[c]] = inp + cz[c] * fb
                    ci[c]++
                    y += o
                }
                for (q in 0 until 2) {
                    val len = minOf(apMax[q], maxOf(8, (AP[q] * sc).toInt()))
                    val b = aps[q]; if (ai[q] >= len) ai[q] = 0
                    val o = b[ai[q]]
                    b[ai[q]] = y + o * .5f
                    y = o - y
                    ai[q]++
                }
                x[i] = x[i] * (1 - mix * .5f) + y * mix * 3f
            }
        }
    }

    /** The two vowel peaks of the Mouth, as band-pass filters (the same vowels as Vox). Called only when the vowel changes. */
    private fun vowelCoefs(vi: Int) {
        val peaks = VOWELS[vi]
        val c = vCoef
        for (b in 0 until 2) {
            val w = 2 * PI * peaks[b] / rate; val al = sin(w) / (2 * 6.0); val a0 = 1 + al
            c[b * 5] = al / a0; c[b * 5 + 1] = -al / a0; c[b * 5 + 2] = -2 * cos(w) / a0; c[b * 5 + 3] = (1 - al) / a0
        }
        vz.fill(0.0)
    }

    companion object {
        private const val SQ = 0; private const val DR = 3; private const val FZ = 6; private const val WA = 9
        private const val DL = 12; private const val MO = 16; private const val LU = 19; private const val BR = 22
        private const val SK = 25; private const val VOL = 28; private const val NP = 30
        private val COMB = intArrayOf(1116, 1188, 1277, 1356)
        private val AP = intArrayOf(556, 441)
        private val VOWELS = arrayOf(doubleArrayOf(730.0, 1090.0), doubleArrayOf(530.0, 1840.0), doubleArrayOf(270.0, 2290.0), doubleArrayOf(570.0, 840.0), doubleArrayOf(300.0, 870.0))
        @JvmField val LIVE_IDS = setOf("tuner", "squash", "drive", "fuzz", "wah", "delay", "mouth", "lungs", "breath", "skull")
    }
}
