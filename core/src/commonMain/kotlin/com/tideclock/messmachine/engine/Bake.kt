package com.tideclock.messmachine.engine

import kotlin.jvm.JvmStatic
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Bake (SE-3): renders a sound at another pitch with its length kept, ahead of time, so playing it costs what
 * Stretch costs. BCC-34 (Dec 27, Tyler: "pitch properly"): the sound is stretched in time by the pitch ratio with a long
 * window, so chords and low notes keep their own partials apart, then read back at that ratio through a sharp filter:
 * same length, new pitch. Every partial moves as one piece with the bins around it (identity phase locking, Laroche and
 * Dolson). Each hit starts again from the sound's own phases and keeps the original's rise, so drums stay sharp.
 * Measured beside Signalsmith Stretch; the code here is our own.
 * Plain Java with no allocation per sample, run on a background thread, never on the audio thread.
 */
object Bake {
    /** Semitones baked either side of the sound's own pitch (25 versions with the original). */
    const val RANGE = 12
    /** Longest sound that bakes: 25 versions of 6 s is about 26 MB of floats at 44.1 kHz. */
    const val MAX_SECONDS = 6.0

    private const val N = 4096
    private const val HOP = N / 8
    /** Taps of the read-back filter, and how finely its table is cut. */
    private const val TAPS = 32
    private const val PHASES = 256

    /**
     * All the versions, index semis + RANGE; the centre slot stays null (the sound itself).
     * stop was a JVM BooleanSupplier; now a plain function (null for never).
     */
    @JvmStatic
    fun all(x: FloatArray, stop: (() -> Boolean)?): Array<FloatArray?>? {
        val out = arrayOfNulls<FloatArray>(2 * RANGE + 1)
        for (s in -RANGE..RANGE) {
            if (s == 0) continue
            if (stop != null && stop()) return null
            out[s + RANGE] = shift(x, 2.0.pow(s / 12.0))
        }
        return out
    }

    /** x at pitch ratio p, the same length as x. */
    @JvmStatic
    fun shift(x: FloatArray, p: Double): FloatArray {
        if (x.isEmpty() || p <= 0 || p == 1.0) return x.copyOf()
        val hits = hits(x)
        val y = read(stretch(x, p, hits), p, x.size)
        rise(x, y, hits)
        return y
    }

    private fun at(a: FloatArray, i: Int): Float { return if (i < 0 || i >= a.size) 0f else a[i] }

    /** [st] read [p] times as fast, n samples of it. The filter's edge comes down with p, so nothing folds back. */
    private fun read(st: FloatArray, p: Double, n: Int): FloatArray {
        val fc = .5 * .95 / maxOf(1.0, p); val half = TAPS / 2
        val tab = FloatArray((PHASES + 1) * TAPS)
        for (q in 0..PHASES) {
            val f = q / PHASES.toDouble(); var s = 0.0
            for (i in 0 until TAPS) {
                val d = i - half + 1 - f; val a = 2 * PI * fc * d
                val w = d / half; val v = (if (abs(d) < 1e-9) 2 * fc else sin(a) / (PI * d)) * (if (abs(w) >= 1) 0.0 else .42 + .5 * cos(PI * w) + .08 * cos(2 * PI * w))
                tab[q * TAPS + i] = v.toFloat(); s += v
            }
            for (i in 0 until TAPS) tab[q * TAPS + i] = (tab[q * TAPS + i] / s).toFloat()
        }
        val y = FloatArray(n)
        for (i in 0 until n) {
            val t = i * p; val k = t.toInt(); val g = (t - k) * PHASES; val q = minOf(PHASES - 1, g.toInt()); val f = (g - q).toFloat()
            var o = q * TAPS; var v = 0f; var j = k - half + 1
            if (j >= 0 && j + TAPS <= st.size) for (m in 0 until TAPS) { v += st[j++] * (tab[o] + (tab[o + TAPS] - tab[o]) * f); o++ }
            else for (m in 0 until TAPS) { v += at(st, j++) * (tab[o] + (tab[o + TAPS] - tab[o]) * f); o++ }
            y[i] = v
        }
        return y
    }

    private const val STEP = 176                 // about 4 ms: how closely hits are found
    /** Where hits land, in samples: a sudden rise over what was playing, mostly up high. */
    private fun hits(x: FloatArray): IntArray {
        val n = x.size / STEP; val e = FloatArray(n); var last = 0f; var top = 0f
        for (i in 0 until n) { var a = 0.0; var b = 0.0; for (j in i * STEP until (i + 1) * STEP) { val v = x[j]; val d = v - last; last = v; a += d * d; b += v * v }; e[i] = (sqrt(a / STEP) + .2 * sqrt(b / STEP)).toFloat(); if (e[i] > top) top = e[i] }
        val out = ArrayList<Int>()
        for (i in 1 until n) {
            var b = 0f; val f = maxOf(0, i - 6); for (j in f until i) b += e[j]; b /= (i - f)
            if (e[i] > 2.2f * b && e[i] > .05f * top && (out.isEmpty() || i * STEP - out.last() > 2200)) out.add(i * STEP)
        }
        return out.toIntArray()
    }

    /** Round each hit, y follows how x got loud: no smear before it, no soft start. */
    private fun rise(x: FloatArray, y: FloatArray, hits: IntArray) {
        if (hits.isEmpty()) return
        val before = 1984; val after = 1323; val w = 132; val n = x.size; var from = 0
        for (h in hits) {
            val i0 = maxOf(from, h - before); val i1 = minOf(n, h + after); if (i1 <= i0) continue
            var a = 0.0; var b = 0.0; val g = FloatArray(i1 - i0)
            for (j in i0 - w / 2 until i0 + w / 2) { val p = at(x, j); val q = at(y, j); a += p * p; b += q * q }
            for (i in i0 until i1) {
                g[i - i0] = sqrt((maxOf(0.0, a) / w + 1e-10) / (maxOf(0.0, b) / w + 1e-10)).coerceIn(.03, 4.0).toFloat()
                val p1 = at(x, i + w / 2); val q1 = at(y, i + w / 2); val p0 = at(x, i - w / 2); val q0 = at(y, i - w / 2)
                a += p1 * p1 - p0 * p0; b += q1 * q1 - q0 * q0
            }
            for (i in i0 until i1) {
                val m = if (i < h) minOf(1f, (i - i0) / 441f) else 1f - (i - h) / after.toFloat()
                y[i] *= 1f + (g[i - i0] - 1f) * m
            }
            from = i1
        }
    }

    /** x stretched in time by r (length about x.length * r), pitch kept. */
    @JvmStatic
    fun stretch(x: FloatArray, r: Double): FloatArray = stretch(x, r, hits(x))

    private fun stretch(x: FloatArray, r: Double, hits: IntArray): FloatArray {
        val outLen = ceil(x.size * r).toInt() + N
        val y = FloatArray(outLen + N)
        val win = DoubleArray(N); var sum = 0.0
        for (i in 0 until N) { win[i] = .5 - .5 * cos(2 * PI * i / N); sum += win[i] * win[i] }
        val norm = HOP / sum
        val H = N / 2 + 1; val h = N / 2
        val f = RealFft(N); val t = DoubleArray(N)
        val mag = DoubleArray(H); val ph = DoubleArray(H); val prevPh = DoubleArray(H); val outPh = DoubleArray(H); val adv = DoubleArray(H)
        val peak = IntArray(H)
        val ha = HOP / r                       // analysis hop
        var first = true; var nh = 0
        val frames = ceil((x.size + N / 2.0) / ha).toInt() + 1
        for (fi in 0 until frames) {
            val ap = fi * ha - h               // analysis position, fractional
            val a0 = floor(ap).toInt(); val af = ap - a0; var any = false
            // centred on sample 0, so phases measure from the frame's middle
            for (i in 0 until N) { val j = a0 + i; val v = ((1 - af) * at(x, j) + af * at(x, j + 1)) * win[i]; t[if (i < h) i + h else i - h] = v; if (v != 0.0) any = true }
            var hit = false; while (nh < hits.size && hits[nh] < fi * ha + ha / 2) { nh++; hit = true }
            if (!any) { first = true; continue }
            f.forward(t)
            for (k in 0 until H) { mag[k] = hypot(f.re[k], f.im[k]); ph[k] = atan2(f.im[k], f.re[k]) }
            if (first || hit) ph.copyInto(outPh)
            else {
                var np = 0
                for (k in 2 until H - 2) if (mag[k] > mag[k - 1] && mag[k] >= mag[k + 1] && mag[k] > mag[k - 2] && mag[k] >= mag[k + 2]) peak[np++] = k
                fun go(k: Int): Double { val om = 2 * PI * k / N; var dp = ph[k] - prevPh[k] - om * ha; dp -= 2 * PI * round(dp / (2 * PI)); return outPh[k] + (om + dp / ha) * HOP }
                if (np == 0) for (k in 0 until H) adv[k] = go(k)
                else for (q in 0 until np) {
                    // each peak carries every bin up to halfway to the next one
                    val p = peak[q]; val from = if (q == 0) 0 else (peak[q - 1] + p) / 2 + 1; val to = if (q == np - 1) H - 1 else (p + peak[q + 1]) / 2
                    val turn = go(p) - ph[p]; for (k in from..to) adv[k] = ph[k] + turn
                }
                adv.copyInto(outPh)
            }
            first = false; ph.copyInto(prevPh)
            for (k in 0 until H) { outPh[k] = wrap(outPh[k]); f.re[k] = mag[k] * cos(outPh[k]); f.im[k] = mag[k] * sin(outPh[k]) }
            f.back(t)
            val sp = fi * HOP - h
            for (i in 0 until N) { val j = sp + i; if (j >= 0 && j < y.size) y[j] += (t[if (i < h) i + h else i - h] * win[i] * norm).toFloat() }
        }
        return y.copyOf(minOf(y.size, jround(x.size * r).toInt()))
    }

    /** A real signal's FFT through a complex one half the size, with its turns worked out once. */
    private class RealFft(val n: Int) {
        val m = n / 2; val re = DoubleArray(m + 1); val im = DoubleArray(m + 1)
        private val c = DoubleArray(m) { cos(2 * PI * it / n) }; private val s = DoubleArray(m) { sin(2 * PI * it / n) }
        private val rev = IntArray(m); private val a = DoubleArray(m); private val b = DoubleArray(m)
        init { var j = 0; for (i in 1 until m) { var bit = m shr 1; while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }; j = j xor bit; rev[i] = j } }
        private fun run(dir: Int) {
            for (i in 1 until m) { val j = rev[i]; if (i < j) { var t = a[i]; a[i] = a[j]; a[j] = t; t = b[i]; b[i] = b[j]; b[j] = t } }
            var len = 2
            while (len <= m) {
                val hf = len / 2; val st = n / len
                var i = 0
                while (i < m) { var w = 0; for (k in i until i + hf) { val cr = c[w]; val ci = -dir * s[w]; val v = k + hf; val xr = a[v] * cr - b[v] * ci; val xi = a[v] * ci + b[v] * cr; a[v] = a[k] - xr; b[v] = b[k] - xi; a[k] += xr; b[k] += xi; w += st }; i += len }
                len = len shl 1
            }
        }
        fun forward(x: DoubleArray) {
            for (i in 0 until m) { a[i] = x[2 * i]; b[i] = x[2 * i + 1] }
            run(1)
            for (k in 0..m) {
                val i = if (k == m) 0 else k; val j = if (k == 0 || k == m) 0 else m - k
                val er = .5 * (a[i] + a[j]); val ei = .5 * (b[i] - b[j]); val or = .5 * (b[i] + b[j]); val oi = -.5 * (a[i] - a[j])
                val cr = if (k == m) -1.0 else c[k]; val ci = if (k == m) 0.0 else -s[k]
                re[k] = er + or * cr - oi * ci; im[k] = ei + or * ci + oi * cr
            }
        }
        fun back(x: DoubleArray) {
            for (k in 0 until m) {
                val j = m - k; val er = .5 * (re[k] + re[j]); val ei = .5 * (im[k] - im[j]); val dr = .5 * (re[k] - re[j]); val di = .5 * (im[k] + im[j])
                val or = dr * c[k] - di * s[k]; val oi = dr * s[k] + di * c[k]
                a[k] = er - oi; b[k] = ei + or
            }
            run(-1)
            for (i in 0 until m) { x[2 * i] = a[i] / m; x[2 * i + 1] = b[i] / m }
        }
    }

    private fun wrap(a: Double): Double { return a - 2 * PI * round(a / (2 * PI)) }

    /** In-place radix-2 complex FFT; inverse scales by 1/n. */
    // public (was package-private): MouthTracker and Synth use it
    @JvmStatic
    fun fft(re: DoubleArray, im: DoubleArray, inv: Boolean) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = 2 * PI / len * (if (inv) 1 else -1)
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val u = i + k
                    val v = i + k + len / 2
                    val xr = re[v] * cr - im[v] * ci
                    val xi = re[v] * ci + im[v] * cr
                    re[v] = re[u] - xr; im[v] = im[u] - xi
                    re[u] += xr; im[u] += xi
                    val t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t
                }
                i += len
            }
            len = len shl 1
        }
        if (inv) for (i in 0 until n) { re[i] /= n; im[i] /= n }
    }

    /** Rounds like the Java engine did (half up): roundToLong, but NaN gives 0 instead of throwing. */
    private fun jround(d: Double): Long = if (d.isNaN()) 0L else d.roundToLong()
}
