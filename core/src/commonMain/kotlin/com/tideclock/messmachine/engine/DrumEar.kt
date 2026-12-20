package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.jvm.JvmField
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * MM-P145 (Tyler: "if you could train some drum notes in, so that a kick noise, a snare noise, a hi-hat noise, etc.
 * allowed you to play a drum piece"): hears mouth drum hits on the mic and measures each one. Fed every sample on the
 * mic thread; nothing is made after it is built.
 *
 * A hit starts when a 4 ms slice comes over the gate and is at least 9 dB louder than the 12 ms before it (so a hit
 * right after another still counts), at most one every 70 ms. 50 ms of it (plus 4 ms before) is measured:
 *  0 low: share of the sound under 200 Hz (a kick is mostly low)
 *  1 centre: where the sound sits, 100 Hz to 8 kHz on a log scale (a hat sits high)
 *  2 noise: how flat the spectrum is, 0 a pure tone to 1 white noise (a snare and a hat are noisy)
 *  3 high: share over 3 kHz
 *  4 length: how much is left at the end of the 50 ms against the start (a "tss" rings, a "k" stops)
 * When a [model] is set, the hit is matched to the nearest trained drum; a hit it is not sure about gets -1 (play nothing).
 */
class DrumEar(@JvmField val rate: Int) {
    @JvmField var gateDb = -46f
    /** The trained drums, or null while training (hits are measured but not named). */
    @Volatile @JvmField var model: DrumModel? = null
    /**
     * MM-P148: the app's own sound (the engine's [EchoGuard]); when set, a hit that is only the app heard through the
     * speaker is marked [outEcho], and Beatbox ignores it. Every 4 ms slice also teaches it how the app reaches the mic.
     */
    @Volatile @JvmField var echo: EchoGuard? = null
    // three bands, like the guard's: under 200 Hz, the middle, over 3 kHz (one-pole splits)
    private val aLo = (1 - exp(-2 * kotlin.math.PI * 200.0 / rate)).toFloat()
    private val aHi = (1 - exp(-2 * kotlin.math.PI * minOf(3000.0, rate * .4) / rate)).toFloat()
    private var lpLo = 0f; private var lpHi = 0f
    private val fb = FloatArray(3)
    private val fe = FloatArray(3)
    private val hb = FloatArray(3)
    private val he = FloatArray(3)
    private var hbN = 0

    private val frame = maxOf(32, (rate * .004).toInt())
    private val pre = frame
    private val capLen = (rate * .05).toInt()
    private val refractory = (rate * .07).toLong()
    private val ringN: Int
    private val ring: FloatArray
    private val fftN: Int
    private val re: DoubleArray; private val im: DoubleArray
    private var w = 0L
    private var acc = 0.0; private var fc = 0
    private val prevDb = FloatArray(3) { -120f }
    private var lastHit = -1_000_000L
    private var capturing = false; private var capLeft = 0; private var capStart = 0L; private var capPeak = 0f
    private var capNanos = 0L
    private val feat = FloatArray(NF)
    private val res = FloatArray(3)

    init {
        var r = 256
        while (r < capLen + pre + frame * 4) r *= 2
        ringN = r; ring = FloatArray(r)
        var f = 256
        while (f < capLen + pre) f *= 2
        fftN = f; re = DoubleArray(f); im = DoubleArray(f)
    }

    // the hits, for the screen to collect with next()
    private val n = 64
    private val evDrum = IntArray(n); private val evBest = IntArray(n); private val evConf = FloatArray(n); private val evVel = FloatArray(n)
    private val evNanos = LongArray(n); private val evSample = LongArray(n); private val evFeat = FloatArray(n * NF)
    private val evEcho = BooleanArray(n); private val evE = FloatArray(n)
    @Volatile private var written = 0
    private var read = 0
    /** The hit [next] last took: the drum (index in the model, -1 unsure or no model), how sure (0..1), velocity, when. */
    @JvmField var outDrum = -1
    /** The nearest drum even when it was not sure enough to name it (-1 with no model): the "kick?" hint. */
    @JvmField var outBest = -1
    @JvmField var outConf = 0f
    @JvmField var outVel = 0f
    @JvmField var outNanos = 0L
    @JvmField var outSample = 0L
    /** MM-P148: the hit was only the app's own sound coming back through the speaker (ignore it). */
    @JvmField var outEcho = false
    /** MM-P148: how loud the hit was (mean square over its 54 ms, all bands). */
    @JvmField var outEnergy = 0f
    /** Its measures (copy them to keep them). */
    @JvmField val outFeat = FloatArray(NF)

    fun next(): Boolean {
        val wr = written
        if (read == wr) return false
        if (wr - read > n) read = wr - n
        val i = read % n
        outDrum = evDrum[i]; outBest = evBest[i]; outConf = evConf[i]; outVel = evVel[i]; outNanos = evNanos[i]; outSample = evSample[i]
        outEcho = evEcho[i]; outEnergy = evE[i]
        for (k in 0 until NF) outFeat[k] = evFeat[i * NF + k]
        read++
        return true
    }

    /** Throw away hits not collected yet (training starts a new drum). */
    fun clear() { read = written }

    fun reset() { capturing = false; acc = 0.0; fc = 0; prevDb.fill(-120f); fb.fill(0f); hbN = 0; clear() }

    /**
     * One sample. [nanos] is when the current feed's first sample reached the mic and [first] its sample number, so a hit
     * can be stamped with the moment it began.
     */
    fun push(v: Float, sample: Long, nanos: Long, first: Long) {
        ring[(w and (ringN - 1).toLong()).toInt()] = v
        w++
        lpLo += (v - lpLo) * aLo
        lpHi += (v - lpHi) * aHi
        val lo = lpLo; val mid = lpHi - lpLo; val hi = v - lpHi
        fb[0] += lo * lo; fb[1] += mid * mid; fb[2] += hi * hi
        if (capturing) {
            val a = if (v < 0) -v else v
            if (a > capPeak) capPeak = a
            hb[0] += lo * lo; hb[1] += mid * mid; hb[2] += hi * hi; hbN++
            if (--capLeft <= 0) { capturing = false; analyse() }
        }
        acc += v * v
        if (++fc < frame) return
        val db = (10 * log10(maxOf(1e-12, acc / frame))).toFloat()
        acc = 0.0; fc = 0
        val g = echo
        if (g != null) {
            for (b in 0 until 3) fe[b] = fb[b] / frame
            val tEnd = nanos + ((sample - first) * 1e9 / rate).toLong()
            g.micFrame(tEnd, (frame * 1e9 / rate).toLong(), fe)
        }
        val fb0 = fb[0]; val fb1 = fb[1]; val fb2 = fb[2]
        fb[0] = 0f; fb[1] = 0f; fb[2] = 0f
        val before = maxOf(prevDb[0], maxOf(prevDb[1], prevDb[2]))
        prevDb[0] = prevDb[1]; prevDb[1] = prevDb[2]; prevDb[2] = db
        if (!capturing && db > gateDb && db > before + 9f && sample - lastHit >= refractory) {
            lastHit = sample
            capturing = true
            capStart = w - frame - pre
            capLeft = capLen - frame
            capPeak = 0f
            // the hit's bands start with this slice (the one that crossed the gate)
            hb[0] = fb0; hb[1] = fb1; hb[2] = fb2; hbN = frame
            val s0 = sample + 1 - frame
            capNanos = nanos + ((s0 - first) * 1e9 / rate).toLong()
        }
    }

    private fun analyse() {
        val len = capLen + pre
        val ramp = maxOf(4, (rate * .002).toInt())
        var e1 = 0.0; var e3 = 0.0
        val third = len / 3
        for (i in 0 until fftN) {
            if (i < len) {
                val v = ring[((capStart + i) and (ringN - 1).toLong()).toInt()].toDouble()
                val t = if (i < ramp) i / ramp.toDouble() else if (i >= len - ramp) (len - 1 - i) / ramp.toDouble() else 1.0
                re[i] = v * t
                if (i in pre until pre + third) e1 += v * v
                if (i >= len - third) e3 += v * v
            } else re[i] = 0.0
            im[i] = 0.0
        }
        Bake.fft(re, im, false)
        var tot = 0.0; var low = 0.0; var high = 0.0; var cn = 0.0
        var lnSum = 0.0; var pSum = 0.0; var fl = 0
        val half = fftN / 2
        val fLo = 150.0; val fHi = minOf(7000.0, rate * .45)
        for (k in 1 until half) {
            val f = k * rate.toDouble() / fftN
            val p = re[k] * re[k] + im[k] * im[k]
            tot += p
            if (f < 200) low += p
            if (f > 3000) high += p
            cn += p * f
            if (f >= fLo && f <= fHi) { lnSum += ln(p + 1e-12); pSum += p; fl++ }
        }
        if (tot <= 0) return
        val cen = cn / tot
        feat[0] = (low / tot).toFloat()
        feat[1] = (ln(maxOf(100.0, cen) / 100.0) / ln(80.0)).toFloat().coerceIn(0f, 1f)
        feat[2] = if (fl > 0 && pSum > 0) (exp(lnSum / fl) / (pSum / fl)).toFloat().coerceIn(0f, 1f) else 0f
        feat[3] = (high / tot).toFloat()
        val dd = 10 * log10(maxOf(1e-12, e3) / maxOf(1e-12, e1))
        feat[4] = ((dd + 40) / 40).toFloat().coerceIn(0f, 1f)
        val m = model
        if (m != null) m.classify(feat, res, -1) else { res[0] = -1f; res[1] = 0f; res[2] = -1f }
        val vdb = (20 * log10(maxOf(1e-6, capPeak.toDouble()))).toFloat()
        val i = written % n
        evDrum[i] = res[0].toInt(); evConf[i] = res[1]; evBest[i] = res[2].toInt(); evVel[i] = ((vdb + 40f) / 34f).coerceIn(.2f, 1f)
        evNanos[i] = capNanos; evSample[i] = capStart + pre
        val hn = maxOf(1, hbN)
        for (b in 0 until 3) he[b] = hb[b] / hn
        evE[i] = he[0] + he[1] + he[2]
        val g = echo
        evEcho[i] = g != null && g.isEcho(capNanos, capNanos + (hn * 1e9 / rate).toLong(), he)
        for (k in 0 until NF) evFeat[i * NF + k] = feat[k]
        written++
    }

    companion object {
        /** How many measures each hit has. */
        const val NF = 5
    }
}

/**
 * The trained drums: a few measured hits for each, matched by nearest neighbour. Each measure is scaled by how much it
 * varies across all the hits, so no one measure drowns the rest. A hit is named only when its nearest drum is clearly
 * nearer than the next one and not far from anything trained; otherwise it is "not sure" and plays nothing.
 * Built once on the screen's thread and then only read, so the mic thread can use it while a new one is trained.
 */
class DrumModel(@JvmField val names: List<String>, takes: List<Pair<Int, FloatArray>>) {
    private val nf = DrumEar.NF
    private val lab: IntArray = IntArray(takes.size) { takes[it].first }
    private val x: FloatArray = FloatArray(takes.size * nf).also { a -> for ((i, t) in takes.withIndex()) for (k in 0 until nf) a[i * nf + k] = t.second.getOrElse(k) { 0f } }
    private val sc = FloatArray(nf)
    private val best = FloatArray(names.size)
    /** How far from everything trained a hit may be and still be named (in scaled units). */
    @JvmField var reach = 3f

    /** How many takes there are. */
    val size: Int get() = lab.size

    init {
        val cnt = lab.size
        for (k in 0 until nf) {
            var mean = 0.0
            for (i in 0 until cnt) mean += x[i * nf + k]
            mean /= maxOf(1, cnt)
            var v = 0.0
            for (i in 0 until cnt) { val d = x[i * nf + k] - mean; v += d * d }
            sc[k] = maxOf(.04f, sqrt(v / maxOf(1, cnt)).toFloat())
        }
        // the reach: three times the usual distance from a take to its nearest same-drum take (at least 1.5)
        val nn = ArrayList<Float>()
        for (i in 0 until cnt) {
            var b = Float.MAX_VALUE
            for (j in 0 until cnt) if (j != i && lab[j] == lab[i]) b = minOf(b, dist(i, x, j * nf))
            if (b < Float.MAX_VALUE) nn.add(b)
        }
        nn.sort()
        reach = if (nn.isEmpty()) 3f else maxOf(1.5f, 3f * nn[nn.size / 2])
    }

    private fun dist(i: Int, f: FloatArray, off: Int): Float {
        var s = 0f
        for (k in 0 until nf) { val d = (x[i * nf + k] - f[off + k]) / sc[k]; s += d * d }
        return sqrt(s)
    }

    /**
     * Name a hit's measures: out[0] the drum (-1 not sure), out[1] how sure (0..1), and out[2] (when out has room) the
     * nearest drum even when not sure. skip leaves one take out (for the training score). Makes nothing, so the mic
     * thread can call it.
     */
    fun classify(f: FloatArray, out: FloatArray, skip: Int) {
        best.fill(Float.MAX_VALUE)
        for (i in lab.indices) {
            if (i == skip) continue
            val l = lab[i]
            if (l < 0 || l >= best.size) continue
            var s = 0f
            for (k in 0 until nf) { val d = (x[i * nf + k] - f[k]) / sc[k]; s += d * d }
            val d = sqrt(s)
            if (d < best[l]) best[l] = d
        }
        var b = -1; var b2 = Float.MAX_VALUE
        for (l in best.indices) {
            if (best[l] == Float.MAX_VALUE) continue
            if (b < 0 || best[l] < best[b]) { if (b >= 0) b2 = minOf(b2, best[b]); b = l } else b2 = minOf(b2, best[l])
        }
        if (out.size > 2) out[2] = b.toFloat()
        if (b < 0) { out[0] = -1f; out[1] = 0f; return }
        val conf = if (b2 == Float.MAX_VALUE) 1f else (1f - best[b] / maxOf(1e-6f, b2)).coerceIn(0f, 1f)
        out[1] = conf
        out[0] = if (conf < SURE || best[b] > reach) -1f else b.toFloat()
    }

    /** How often each take is named right when it is left out of the training: overall, and per drum (NaN with no takes). */
    fun accuracy(): Pair<Float, FloatArray> {
        val ok = IntArray(names.size); val all = IntArray(names.size)
        val out = FloatArray(2); val f = FloatArray(nf)
        for (i in lab.indices) {
            for (k in 0 until nf) f[k] = x[i * nf + k]
            classify(f, out, i)
            all[lab[i]]++
            if (out[0].toInt() == lab[i]) ok[lab[i]]++
        }
        val per = FloatArray(names.size) { if (all[it] == 0) Float.NaN else ok[it].toFloat() / all[it] }
        val tot = all.sum()
        return (if (tot == 0) Float.NaN else ok.sum().toFloat() / tot) to per
    }

    companion object {
        /** How much nearer the best drum must be than the next (as a share of the next's distance) to be named. */
        const val SURE = .15f

        /** Saved as text on the phone: "kick,snare,hat|0:f,f,f,f,f;1:...". */
        fun save(names: List<String>, takes: List<Pair<Int, FloatArray>>): String =
            names.joinToString(",") + "|" + takes.joinToString(";") { (l, f) -> "$l:" + f.joinToString(",") { v -> ((v * 10000).toInt() / 10000f).toString() } }

        /** Read what [save] wrote; null when it is not there or broken. */
        fun load(s: String?): Pair<List<String>, List<Pair<Int, FloatArray>>>? {
            if (s.isNullOrBlank() || '|' !in s) return null
            val names = s.substringBefore('|').split(',').filter { it.isNotBlank() }
            val takes = ArrayList<Pair<Int, FloatArray>>()
            for (p in s.substringAfter('|').split(';')) {
                if (':' !in p) continue
                val l = p.substringBefore(':').toIntOrNull() ?: continue
                val f = p.substringAfter(':').split(',').mapNotNull { it.toFloatOrNull() }
                if (l in names.indices && f.size == DrumEar.NF) takes.add(l to f.toFloatArray())
            }
            return names to takes
        }
    }
}
