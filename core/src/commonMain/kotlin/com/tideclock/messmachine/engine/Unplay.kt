package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Dec 16 (MM-P105, Tyler: "Is there a way to get the phone to reject its own sound for recording?"): Unplay takes the
 * app's own sound out of a mic take. The app knows exactly what it played while the mic listened (the engine keeps a
 * copy, [Engine.tapStart]), so after the take it finds where that sound sits in the take, learns how the speaker and
 * the room changed it (band by band, over the whole take, so a voice on top averages out), subtracts it, and turns down
 * what is left of it. Steady sound the app did not play (a voice, a guitar) stays. Common Kotlin; runs on a worker.
 */
object Unplay {
    private const val N = 2048
    private const val HOP = N / 4
    private const val DOWN = 8

    /**
     * The take with the backing taken out. [out] is the new take, [delay] the samples between the copy's start and the
     * take's start (speaker and mic lag plus any trimmed start), [match] how strongly the backing was found in the take
     * (0..1; under about .1 it barely reached the mic), [removedDb] how much quieter the take got.
     */
    class Result(@JvmField val out: Sample, @JvmField val delay: Int, @JvmField val match: Double, @JvmField val removedDb: Double)

    fun run(mic: Sample, played: FloatArray, playedRate: Int): Result {
        val x = mic.data
        val ref = if (playedRate == mic.rate) played else resample(played, playedRate, mic.rate)
        if (x.size < N * 2 || ref.size < N * 2) return Result(Sample(mic.key + "~unplay", x.copyOf(), mic.rate), 0, 0.0, 0.0)
        val d = delayOf(x, ref, mic.rate)
        val r = FloatArray(x.size) { val j = it + d; if (j in ref.indices) ref[j] else 0f }
        val match = matchOf(x, r)

        val win = DoubleArray(N) { .5 - .5 * cos(2 * PI * it / N) }
        val bins = N / 2 + 1
        val mr = DoubleArray(N); val mi = DoubleArray(N); val rr = DoubleArray(N); val ri = DoubleArray(N)
        // pass 1: how the speaker and room shape the backing, band by band: H = sum(M conj R) / sum(|R|^2)
        val hr = DoubleArray(bins); val hi = DoubleArray(bins); val pw = DoubleArray(bins)
        var o = 0
        while (o + N <= x.size) {
            frame(x, o, win, mr, mi); frame(r, o, win, rr, ri)
            for (b in 0 until bins) {
                hr[b] += mr[b] * rr[b] + mi[b] * ri[b]
                hi[b] += mi[b] * rr[b] - mr[b] * ri[b]
                pw[b] += rr[b] * rr[b] + ri[b] * ri[b]
            }
            o += HOP
        }
        var pmax = 0.0
        for (b in 0 until bins) pmax = max(pmax, pw[b])
        for (b in 0 until bins) { val den = pw[b] + pmax * 1e-6 + 1e-12; hr[b] /= den; hi[b] /= den }
        // pass 2: subtract the shaped backing, then turn down bands where what is left is mostly backing
        val out = DoubleArray(x.size + N); val norm = DoubleArray(x.size + N)
        o = -N + HOP
        while (o < x.size) {
            frame(x, o, win, mr, mi); frame(r, o, win, rr, ri)
            for (b in 0 until bins) {
                val er = hr[b] * rr[b] - hi[b] * ri[b]
                val ei = hr[b] * ri[b] + hi[b] * rr[b]
                val sr = mr[b] - er; val si = mi[b] - ei
                val p = er * er + ei * ei
                val q = sr * sr + si * si
                val g = max(.1, q / (q + .5 * p + 1e-18))
                mr[b] = sr * g; mi[b] = si * g
                if (b in 1 until N / 2) { mr[N - b] = mr[b]; mi[N - b] = -mi[b] }
            }
            Clean.fft(mr, mi, true)
            for (i in 0 until N) { val j = o + i; if (j >= 0 && j < out.size) { out[j] += mr[i] * win[i]; norm[j] += win[i] * win[i] } }
            o += HOP
        }
        val y = FloatArray(x.size) { if (norm[it] > 1e-9) (out[it] / norm[it]).toFloat() else 0f }
        var ex = 0.0; var ey = 0.0
        for (i in x.indices) { ex += x[i] * x[i]; ey += y[i] * y[i] }
        val removed = if (ey > 1e-12) 10 * log10(ex / ey) else 60.0
        return Result(Sample(mic.key + "~unplay", y, mic.rate), d, match, removed)
    }

    private fun frame(x: FloatArray, o: Int, win: DoubleArray, re: DoubleArray, im: DoubleArray) {
        for (i in 0 until N) { val j = o + i; re[i] = (if (j >= 0 && j < x.size) x[j].toDouble() else 0.0) * win[i]; im[i] = 0.0 }
        Clean.fft(re, im, false)
    }

    /**
     * Where the take starts inside the copy of what was played: x[n] is about ref[n + delay]. A coarse search on an
     * eighth of the samples over every lag (FFT correlation), then the exact sample around it.
     */
    fun delayOf(x: FloatArray, ref: FloatArray, rate: Int): Int {
        val xs = shrink(x); val rs = shrink(ref)
        var n = 1
        while (n < xs.size + rs.size) n = n shl 1
        val ar = DoubleArray(n); val ai = DoubleArray(n); val br = DoubleArray(n); val bi = DoubleArray(n)
        for (i in xs.indices) ar[i] = xs[i]
        for (i in rs.indices) br[i] = rs[i]
        Clean.fft(ar, ai, false); Clean.fft(br, bi, false)
        // conj(X) * R: its inverse at lag k is sum x[i] ref[i + k]
        for (i in 0 until n) { val re = ar[i] * br[i] + ai[i] * bi[i]; val im = ar[i] * bi[i] - ai[i] * br[i]; ar[i] = re; ai[i] = im }
        Clean.fft(ar, ai, true)
        var best = 0; var bv = -1.0
        for (k in 0 until rs.size) { val v = abs(ar[k]); if (v > bv) { bv = v; best = k } }
        // the exact sample: around the coarse lag, over at most four seconds of the take
        val c = best * DOWN
        val len = min(x.size, rate * 4)
        var fine = c; var fv = -1.0
        for (k in max(0, c - DOWN * 2)..(c + DOWN * 2)) {
            var s = 0.0
            for (i in 0 until len) { val j = i + k; if (j >= ref.size) break; s += x[i] * ref[j] }
            if (abs(s) > fv) { fv = abs(s); fine = k }
        }
        return fine
    }

    /** How alike the take and the lined-up copy are, 0..1 (the size of their correlation). */
    private fun matchOf(x: FloatArray, r: FloatArray): Double {
        var xy = 0.0; var xx = 0.0; var yy = 0.0
        for (i in x.indices) { xy += x[i] * r[i]; xx += x[i] * x[i]; yy += r[i] * r[i] }
        return if (xx < 1e-12 || yy < 1e-12) 0.0 else abs(xy) / sqrt(xx * yy)
    }

    private fun shrink(x: FloatArray): DoubleArray {
        val m = x.size / DOWN
        return DoubleArray(m) { var s = 0.0; for (k in 0 until DOWN) s += x[it * DOWN + k]; s / DOWN }
    }

    /** Straight-line resampling: plenty for lining up and subtracting (the error is far below the room's). */
    fun resample(x: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || x.isEmpty()) return x
        val n = (x.size.toLong() * to / from).toInt()
        val step = from.toDouble() / to
        return FloatArray(n) { val p = it * step; val i = p.toInt(); val f = (p - i).toFloat(); val a = x[min(i, x.size - 1)]; val b = x[min(i + 1, x.size - 1)]; a + (b - a) * f }
    }
}
