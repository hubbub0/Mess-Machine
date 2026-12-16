package com.tideclock.messmachine.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dec 16 (MM-P104, Tyler: "eliminating background noise... if you have room sound, maybe you could remove that"):
 * Clean takes steady noise out of a take: hiss, hum, a fan. It listens to the quietest half second of the sound (or a
 * part you give it), learns how loud the noise is in each band, and turns every band down by how much of it is noise.
 * It cannot remove voices or room echo; steady noise only. Common Kotlin, no allocation in any audio callback (it runs
 * on a worker, after recording).
 */
object Clean {
    private const val N = 2048
    private const val HOP = N / 4

    /** Where the quietest [sec] seconds of [x] start, as a fraction of the sound. */
    fun quietest(x: FloatArray, rate: Int, sec: Double = .5): Double {
        val w = max(HOP, (sec * rate).toInt())
        if (x.size <= w) return 0.0
        var s = 0.0
        for (i in 0 until w) s += x[i] * x[i]
        var best = s; var at = 0
        var i = w
        while (i < x.size) { s += x[i] * x[i] - x[i - w] * x[i - w]; if (s < best) { best = s; at = i - w + 1 }; i++ }
        return at.toDouble() / x.size
    }

    /**
     * A cleaned copy of [s]. [noiseAt] and [noiseLen] (fractions) say where to learn the noise; by default the quietest
     * half second. [amount] 0..1: how far noise is turned down (1 is about 20 dB).
     */
    fun run(s: Sample, amount: Double = 1.0, noiseAt: Double = -1.0, noiseLen: Double = -1.0): Sample {
        val x = s.data
        if (x.size < N * 2) return Sample(s.key + "~clean", x.copyOf(), s.rate)
        val win = DoubleArray(N) { .5 - .5 * cos(2 * PI * it / N) }
        val bins = N / 2 + 1
        val at = if (noiseAt >= 0) noiseAt else quietest(x, s.rate)
        val len = if (noiseLen > 0) noiseLen else .5 * s.rate / x.size
        // the noise print: the average size of each band over the quiet part
        val noise = DoubleArray(bins)
        val re = DoubleArray(N); val im = DoubleArray(N)
        var frames = 0
        var o = (at * x.size).toInt()
        val end = min(x.size - N, ((at + len) * x.size).toInt())
        while (o <= max(o, end) && o + N <= x.size) {
            for (i in 0 until N) { re[i] = x[o + i] * win[i]; im[i] = 0.0 }
            fft(re, im, false)
            for (b in 0 until bins) noise[b] += sqrt(re[b] * re[b] + im[b] * im[b])
            frames++; o += HOP
            if (o > end) break
        }
        if (frames == 0) return Sample(s.key + "~clean", x.copyOf(), s.rate)
        for (b in 0 until bins) noise[b] /= frames
        // turn each band down by how much of it is noise, a little over (1.5x) so the hiss really goes; never below
        // the floor, and gains move smoothly from frame to frame so the leftovers don't twitter
        val floor = 1.0 - .9 * amount.coerceIn(0.0, 1.0)
        val gain = DoubleArray(bins) { 1.0 }
        val out = DoubleArray(x.size + N)
        val norm = DoubleArray(x.size + N)
        o = -N + HOP
        while (o < x.size) {
            for (i in 0 until N) { val j = o + i; re[i] = (if (j in x.indices) x[j].toDouble() else 0.0) * win[i]; im[i] = 0.0 }
            fft(re, im, false)
            for (b in 0 until bins) {
                val mag = sqrt(re[b] * re[b] + im[b] * im[b]) + 1e-12
                val g = max(floor, 1 - 1.5 * noise[b] / mag)
                // fast to open (attacks stay sharp), slower to close
                gain[b] = if (g > gain[b]) g else gain[b] * .7 + g * .3
                re[b] *= gain[b]; im[b] *= gain[b]
                if (b in 1 until N / 2) { re[N - b] = re[b]; im[N - b] = -im[b] }
            }
            fft(re, im, true)
            for (i in 0 until N) { val j = o + i; if (j >= 0 && j < out.size) { out[j] += re[i] * win[i]; norm[j] += win[i] * win[i] } }
            o += HOP
        }
        val y = FloatArray(x.size) { if (norm[it] > 1e-9) (out[it] / norm[it]).toFloat() else 0f }
        return Sample(s.key + "~clean", y, s.rate)
    }

    /** In place radix-2 FFT; [inverse] scales by 1/N. */
    internal fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = 2 * PI / len * (if (inverse) 1 else -1)
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                    re[i + k] += ar; im[i + k] += ai
                    val ncr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
        if (inverse) for (i in 0 until n) { re[i] /= n; im[i] /= n }
    }
}
