package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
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
 * Every pedal plays live: the rig runs its own [Pedals.Board], the same chain a take goes through (the six newer pedals
 * and the presets included). Vox plays live too: the Throat (pitch fix and Shift) on a short running shifter, then the
 * Mouth, Lungs, Breath and Skull. Order: Throat, the pedals, then the other organs. The live Throat hears each note
 * about 30 ms in and adds about 12 ms of its own, so it is looser than on a take.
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
    /**
     * MM-P228 (Dec 23): Duck, 0..1 (the engine sets it each block from the live panel's knob): the live chain's echo and
     * reverb tails sink while the mic is loud and bloom back in the gaps.
     */
    @Volatile @JvmField var duck = 0f
    /** Blocks seen, so the screen can tell it is running. */
    @Volatile @JvmField var blocks = 0L
    /**
     * MM-P214: the Mic level, as a gain on the mic before anything else (the take, the tuner and every effect hear it).
     * Set from the screen (1 = as the mic gives it).
     */
    @Volatile @JvmField var inGain = 1f
    /** MM-P214: the loudest mic sample of the last block, after the Mic level and before any effect (the input lamp). */
    @Volatile @JvmField var inPeak = 0f
    /** MM-P214: blocks where the mic, after the Mic level, reached full scale (the red input lamp lights when it grows). */
    @Volatile @JvmField var inClips = 0

    /** Bumped by [attach]: the mic was opened again, so the rig starts fresh (no stale last sample, no old echoes). */
    @Volatile private var gen = 0
    private var seenGen = -1
    private var seenSrc: LiveSource? = null

    /** Plug a mic in (or the same one again after it was closed). */
    fun attach(src: LiveSource) { source = src; gen++ }

    /*
     * A take of what the live mic hears, dry (the pedals go on afterwards, as on any Pedal Station take). The buffer is
     * made on the screen's thread, so the audio thread never makes one.
     */
    @Volatile private var capBuf: FloatArray? = null
    @Volatile private var capN = 0
    /**
     * Where the take sits against the engine's copy of what it played (Engine.tapStart): sample i of the take was read
     * from the mic in the same block as sample i + this of the copy. Int.MIN_VALUE when the copy was not running.
     */
    @Volatile @JvmField var captureTapOffset = Int.MIN_VALUE
    /** Set by the engine before each block: how many samples its copy holds after this block, -1 when it keeps none. */
    @JvmField var tapNow = -1
    /** MM-P235: the engine's jam key ear, set by the engine each block; fed the live mic while its fromLive is on. */
    @JvmField var keyEar: KeyEar? = null
    fun captureStart(seconds: Int) { capN = 0; captureTapOffset = Int.MIN_VALUE; capBuf = FloatArray(rate * seconds) }
    /** The take so far (empty when none was started); stops taking. */
    fun captureStop(): FloatArray { val b = capBuf ?: return FloatArray(0); capBuf = null; return b.copyOf(minOf(capN, b.size)) }
    val capturing: Boolean get() = capBuf != null
    /** The take is as long as it can be. */
    val captureFull: Boolean get() { val b = capBuf; return b != null && capN >= b.size }

    /*
     * The ear: the last few thousand dry mic samples, for the tuner while live play has the mic. The audio thread writes,
     * the screen reads behind it ([earRead]); nothing waits on anything.
     */
    private val ear = FloatArray(EAR)
    @Volatile private var earW = 0L

    /**
     * Copy the dry mic samples that arrived since [from] (a count from [earPos]) into dst, newest last; returns how many.
     * A reader more than half the ear behind skips ahead. Screen thread.
     */
    fun earRead(dst: FloatArray, from: Long): Int {
        val w = earW
        var r = from
        if (w - r > EAR / 2) r = w - EAR / 2
        val n = minOf((w - r).toInt(), dst.size)
        for (i in 0 until n) dst[i] = ear[((r + i) and (EAR - 1).toLong()).toInt()]
        return n
    }
    /** How many samples the ear has heard so far. */
    val earPos: Long get() = earW

    @Volatile private var p = FloatArray(NP)
    private val inBuf = FloatArray(8192)
    private var primed = false
    private var last = 0f
    /*
     * MM-P196: mic hiccups crossfade. When the mic runs ahead and the extra is dropped, the samples that would have come
     * next are kept here and the first ones after the drop fade over from them, so the jump in the stream is smooth.
     * After a gap (the mic late), the first samples back fade in from where the gap's fade left off.
     */
    private val xf = FloatArray(XF)
    private var xfN = 0
    private var fadeInFrom = 0f
    private var fadeIn = false
    private val micR = Pedals.micDcR(rate); private var micX = 0f; private var micY = 0f

    /** Every pedal, as a running chain (MM-P117). Configured from the screen's thread, run here. */
    private val board = Pedals.Board(rate)
    /** MM-P218: the reverbs' width for this block (the Verb pedal's, then the Skull's), and the Skull on the app reverb. */
    private val sideBuf = FloatArray(8192)
    private val duckBuf = FloatArray(8192) { 1f }
    private var dEnv = 0f; private var dGain = 1f
    private val dA = (1 - exp(-1.0 / (.005 * rate))).toFloat(); private val dR = (1 - exp(-1.0 / (.05 * rate))).toFloat(); private val dS = (1 - exp(-1.0 / (.01 * rate))).toFloat()
    private val skullVerb = Verb(rate)
    /*
     * Fix list F4 (Dec 23): the Skull (the organs' only tail) fades out over 30 ms when live play switches away from Vox,
     * on the Space and Mix it had, and is emptied when it comes back on after fading out, so no old tail replays. F10:
     * switching Old reverb empties the design switched to.
     */
    private var skG = 0f; private var skSpace = .45f; private var skMix = .25f; private var skStale = false
    private val skStep = 1f / (.03f * rate)
    private var skOld = Verb.useOld

    // organ state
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
    // the live Throat: its own pitch reader and a short shifter
    private val thTr = MouthTracker(rate).also { it.wantPitch = true; it.gateDb = -55f }
    private val thShift = Pedals.Shifter(rate, .025)
    private var thCur = 1.0
    private val thHop = maxOf(32, (rate * .008).toInt())
    @Volatile private var inKey = BooleanArray(12) { true }
    @Volatile private var keyRoot = 0

    /** The mess's key, for the Throat's pull. Screen thread. */
    fun setKey(root: Int, scale: String) {
        val steps = Theory.SCALES[scale] ?: Theory.SCALES["Chromatic"]!!
        inKey = BooleanArray(12) { it in steps }
        keyRoot = root
    }

    /**
     * New settings from the screen: which pedals and organs are on, their knobs (0..1, the defaults where missing), and
     * the tempo for the Delay and the Tremolo.
     */
    fun set(pedals: Collection<String>, pedalKnobs: Map<String, FloatArray>, organs: Collection<String>, organKnobs: Map<String, FloatArray>, bpm: Int, volume: Float) {
        board.configure(pedals, pedalKnobs, bpm)
        val a = FloatArray(NP)
        fun ok(id: String, i: Int, def: Float): Float = (organKnobs[id]?.getOrNull(i) ?: def).coerceIn(0f, 1f)
        if ("mouth" in organs) { a[MO] = 1f; a[MO + 1] = ok("mouth", 0, .55f); a[MO + 2] = ok("mouth", 1, 0f) }
        if ("lungs" in organs) { a[LU] = 1f; a[LU + 1] = ok("lungs", 0, .5f); a[LU + 2] = ok("lungs", 1, .5f) }
        if ("breath" in organs) { a[BR] = 1f; a[BR + 1] = ok("breath", 0, .25f); a[BR + 2] = ok("breath", 1, .4f) }
        if ("skull" in organs) { a[SK] = 1f; a[SK + 1] = ok("skull", 0, .45f); a[SK + 2] = ok("skull", 1, .25f) }
        if ("throat" in organs) {
            a[TH] = 1f; a[TH + 1] = ok("throat", 0, .8f); a[TH + 2] = ok("throat", 1, .7f)
            a[TH + 3] = 2.0.pow(Vox.shiftSemis(ok("throat", 2, .5f)) / 12.0).toFloat()
        }
        a[VOL] = volume.coerceIn(0f, 2f)
        p = a
    }

    /** Every pedal and organ plays live now (the tuner shows, it changes nothing). */
    fun plays(id: String): Boolean = Pedals.pedal(id) != null || Vox.organ(id) != null

    /** Read this block's mic samples and, when on, play them through the chain into out (interleaved stereo). */
    fun mixInto(out: FloatArray, frames: Int) {
        val src = source ?: return
        // a new mic, or the same one opened again: start fresh, so the last sample and old echoes from before are gone
        if (src !== seenSrc || gen != seenGen) {
            seenSrc = src; seenGen = gen
            primed = false; last = 0f; micX = 0f; micY = 0f
            board.reset(); resetOrgans()
        }
        blocks++
        val want = minOf(frames, inBuf.size)
        val have = src.waiting()
        waitFrames += (have - waitFrames) * .05f
        // wait until a whole block is there before starting, so the first block is not a gap
        if (!primed) { if (have < want) return; primed = true; xfN = 0; fadeIn = false }
        var got = src.read(inBuf, want)
        // MM-P214: the Mic level, before anything hears the mic
        val g = inGain
        if (g != 1f) for (i in 0 until got) inBuf[i] *= g
        // MM-P196: the samples after a drop fade over from the ones that would have come next
        if (xfN > 0 && got > 0) {
            val n = minOf(xfN, got)
            for (i in 0 until n) { val t = (i + 1f) / (n + 1f); inBuf[i] = xf[i] * (1 - t) + inBuf[i] * t }
            xfN = 0
        }
        // and after a gap, the first samples back fade in from where the gap's fade stopped
        if (fadeIn && got > 0) {
            val n = minOf(XF, got)
            for (i in 0 until n) { val t = (i + 1f) / (n + 1f); inBuf[i] = fadeInFrom * (1 - t) + inBuf[i] * t }
            fadeIn = false
        }
        if (got < want) {
            // the mic had not caught up: fade from the last sample to silence instead of a hard edge
            gaps++
            var v = if (got > 0) inBuf[got - 1] else last
            for (i in got until want) { v *= .97f; inBuf[i] = v }
            got = want
            fadeIn = true; fadeInFrom = v
        }
        // the mic ran ahead (its clock is a hair faster than the speaker's): drop the extra so the delay stays low. The
        // next few samples are read first and kept, so the stream fades over the drop instead of jumping (MM-P196).
        val left = src.waiting()
        if (left > want * 2 + 256) {
            val k = src.read(xf, XF)
            if (g != 1f) for (i in 0 until k) xf[i] *= g
            xfN = k
            src.skip(left - k - want)
            skips++
        }
        last = inBuf[got - 1]
        // MM-P214: the input lamp, before any effect
        var ip = 0f
        for (i in 0 until want) { val av = abs(inBuf[i]); if (av > ip) ip = av }
        inPeak = ip
        if (ip >= .99f) inClips++
        val cb = capBuf
        if (cb != null) {
            var c = capN; for (i in 0 until want) { if (c >= cb.size) break; cb[c++] = inBuf[i] }; capN = c
            val t = tapNow
            if (t >= 0 && c < cb.size) captureTapOffset = t - c
        }
        var ew = earW
        for (i in 0 until want) { ear[(ew and (EAR - 1).toLong()).toInt()] = inBuf[i]; ew++ }
        earW = ew
        // MM-P235: the jam key's Mic source while live play has the mic (after the Mic level, before any effect)
        val ke = keyEar
        if (ke != null && ke.fromLive) ke.feed(inBuf, 0, want)
        if (!on) { level = 0f; return }
        val a = p
        // MM-P194: a DC blocker on the mic before the chain (a phone mic's small offset fed the shimmer's runaway)
        // (only when something plays on it: with nothing on, the mic goes through untouched)
        if (a[TH] > 0 || a[MO] > 0 || a[LU] > 0 || a[BR] > 0 || a[SK] > 0 || board.anyOn())
            for (i in 0 until want) { val x = inBuf[i]; val y = x - micX + micR * micY; micX = x; micY = y; inBuf[i] = y }
        else { micX = 0f; micY = 0f }
        if (a[TH] > 0) throat(a, inBuf, want)
        // MM-P228: the duck follows the mic itself (5 ms rise, 50 ms fall), worked out for the whole block first
        val dAmt = duck
        val dOn = dAmt > .005f || dGain < .9999f
        if (dOn) for (i in 0 until want) {
            val ax = abs(inBuf[i]); dEnv += (ax - dEnv) * (if (ax > dEnv) dA else dR)
            dGain += ((1 - dAmt * .92f * ((dEnv - .003f) / .05f).coerceIn(0f, 1f)) - dGain) * dS
            duckBuf[i] = dGain
        } else { dEnv = 0f; duckBuf.fill(1f, 0, want) }
        board.process(inBuf, 0, want, sideBuf, duckBuf)
        process(a, inBuf, want)
        val vol = a[VOL]
        var pk = 0f
        for (i in 0 until want) {
            // a soft ceiling, so a shout through Fuzz never clips the whole mix
            // MM-P218: the reverbs are stereo live (left = mid + side, right = mid - side), each side under the ceiling
            val v = inBuf[i] * vol; val sd = sideBuf[i] * vol
            var l = v + sd; var r = v - sd
            if (l > .9f || l < -.9f) l = (tanh(l.toDouble()) * .95).toFloat()
            if (r > .9f || r < -.9f) r = (tanh(r.toDouble()) * .95).toFloat()
            out[i * 2] += l; out[i * 2 + 1] += r
            val av = maxOf(abs(l), abs(r)); if (av > pk) pk = av
        }
        level = pk
    }

    /** The live Throat: the pitch of the newest window, pulled toward the key, gliding at Speed, then shifted (and Shift). */
    private fun throat(a: FloatArray, x: FloatArray, n: Int) {
        thTr.feed(x, 0, n)
        val hz = thTr.hz
        var want = 1.0
        if (hz > 60f) {
            val m = 69 + 12 * ln(hz / 440.0) / ln(2.0)
            val k = inKey; val root = keyRoot
            val c = kotlin.math.round(m).toInt()
            var best = c; var bd = 99.0
            for (q in c - 2..c + 2) { if (!k[((q - root) % 12 + 12) % 12]) continue; val d = abs(q - m); if (d < bd) { bd = d; best = q } }
            want = 2.0.pow((best - m) * a[TH + 1] / 12.0)
        }
        // the take's glide is per 8 ms reading; a block may be shorter or longer than that
        val g = 1 - (1 - (.05 + .9 * a[TH + 2])).pow(n.toDouble() / thHop)
        thCur += (want - thCur) * g
        val r = thCur * a[TH + 3]
        for (i in 0 until n) x[i] = thShift.next(x[i], r)
    }

    private fun resetOrgans() {
        moLp = 0f; vz.fill(0.0); luEnv = 0f; brLp = 0f
        for (b in combs) b.fill(0f); for (b in aps) b.fill(0f); ci.fill(0); ai.fill(0); cz.fill(0f)
        thTr.reset(); thShift.reset(); thCur = 1.0; skullVerb.clear(); sideBuf.fill(0f)
        skG = if (p[SK] > 0) 1f else 0f; skStale = false
    }

    private fun process(a: FloatArray, x: FloatArray, n: Int) {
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
        val old = Verb.useOld
        if (old != skOld) { skOld = old; if (old) clearOldSkull() else skullVerb.clear() }
        val skOn = a[SK] > 0
        if (skOn) {
            skSpace = a[SK + 1]; skMix = a[SK + 2]
            if (skStale) { skullVerb.clear(); clearOldSkull(); skStale = false }
        }
        if (!skOn && skG <= 0f) return
        // the fade for this block (one line through it)
        val g0 = skG
        skG = if (skOn) minOf(1f, skG + skStep * n) else maxOf(0f, skG - skStep * n)
        if (!skOn && skG <= 0f) skStale = true
        val g1 = skG
        if (!old) {
            // MM-P218: the app reverb; Space moves its decay, never its lengths, so turning it while it rings is smooth
            val mix = skMix
            Vox.skullSet(skullVerb, skSpace)
            for (i in 0 until n) {
                val f = g0 + (g1 - g0) * (i + 1) / n
                val y = skullVerb.processMono(x[i])
                sideBuf[i] += (skullVerb.outL - skullVerb.outR) * .5f * mix * Vox.SKULL_WET * duckBuf[i] * f
                x[i] = x[i] + (x[i] * (1 - mix * .5f) + y * mix * Vox.SKULL_WET * duckBuf[i] - x[i]) * f
            }
        } else {
            val space = skSpace; val mix = skMix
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
                val f = g0 + (g1 - g0) * (i + 1) / n
                x[i] = x[i] + (x[i] * (1 - mix * .5f) + y * mix * 3f - x[i]) * f
            }
        }
    }

    private fun clearOldSkull() { for (b in combs) b.fill(0f); for (b in aps) b.fill(0f); ci.fill(0); ai.fill(0); cz.fill(0f) }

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
        private const val MO = 0; private const val LU = 3; private const val BR = 6; private const val SK = 9
        private const val TH = 12; private const val VOL = 16; private const val NP = 18
        /** The ear's length: a power of two, about a third of a second at 48 kHz. */
        private const val EAR = 16384
        /** MM-P196: how many samples a drop or a gap fades over (about 1.3 ms at 48 kHz). */
        private const val XF = 64
        private val COMB = intArrayOf(1116, 1188, 1277, 1356)
        private val AP = intArrayOf(556, 441)
        private val VOWELS = arrayOf(doubleArrayOf(730.0, 1090.0), doubleArrayOf(530.0, 1840.0), doubleArrayOf(270.0, 2290.0), doubleArrayOf(570.0, 840.0), doubleArrayOf(300.0, 870.0))
    }
}
