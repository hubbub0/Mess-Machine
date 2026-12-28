package com.tideclock.messmachine.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * MM-ST2 (Tyler, Dec 27): "Take the drums out" and "Take the bass out". The part splitter is Demucs (htdemucs, 4 parts:
 * drums, bass, other, vocals), with its middle (the network) exported to ONNX and run by the phone; this file is the
 * rest, in common Kotlin: the spectrogram in, the spectrogram back to sound, and the 7.8 second windows with their
 * overlap, all as htdemucs and demucs.apply_model do it (tools/split/export.py checks this against PyTorch).
 *
 * MM-P237 (Dec 28): the exported model returns all 4 parts (it returned only drums and bass on Dec 27), for Pull apart.
 * "The rest" is the sound minus the parts taken, so they always add back up to the original.
 */
object Split {
    const val RATE = 44100
    /** the model's fixed window: 7.8 s at 44100 */
    const val SEG = 343980
    const val NFFT = 4096
    const val HOP = 1024
    const val FR = 2048
    /** frames in one window: ceil(SEG / HOP) */
    const val T = 336
    /** what the exported model returns, in this order */
    val PARTS = listOf("drums", "bass", "other", "vocals")

    /** The network: mix (2 x SEG, left then right) and mag (4 x FR x T) in; spec (4 parts x 4 x FR x T) and wave (4 x 2 x SEG) out. */
    fun interface Model { fun run(mix: FloatArray, mag: FloatArray): Pair<FloatArray, FloatArray> }

    private val window = FloatArray(NFFT) { (0.5 - 0.5 * cos(2.0 * PI * it / NFFT)).toFloat() }
    private val fft = Fft(NFFT)

    /**
     * One mono sound at 44100 in; the parts asked for out (indexes into PARTS), each the same length.
     * progress gets 0 to 1 after each window.
     */
    fun separate(x: FloatArray, model: Model, parts: List<Int> = listOf(0, 1), progress: (Float) -> Unit = {}): List<FloatArray> {
        val n = x.size
        val out = List(parts.size) { FloatArray(n) }
        val sumW = FloatArray(n)
        val stride = (SEG * 0.75).toInt()
        var off = 0
        val chunks = if (n <= SEG) 1 else 1 + (n - SEG + stride - 1) / stride
        var done = 0
        while (true) {
            val len = min(SEG, n - off)
            val chunk = FloatArray(SEG); x.copyInto(chunk, 0, off, off + len)
            val mix = FloatArray(2 * SEG); chunk.copyInto(mix, 0); chunk.copyInto(mix, SEG)
            val mag = spec(chunk)
            val (spec, wave) = model.run(mix, mag)
            for ((pi, p) in parts.withIndex()) {
                val l = part(spec, wave, p, 0); val r = part(spec, wave, p, 1)
                val o = out[pi]
                for (i in 0 until len) o[off + i] += weight(i) * (l[i] + r[i]) * .5f
            }
            for (i in 0 until len) sumW[off + i] += weight(i)
            done++; progress(done.toFloat() / chunks)
            if (off + SEG >= n) break
            off += stride
        }
        for (o in out) for (i in 0 until n) if (sumW[i] > 0f) o[i] /= sumW[i]
        return out
    }

    /** demucs.apply_model's triangle: 1 up to the middle, back down to 1 at the end */
    private fun weight(i: Int): Float = if (i < SEG / 2) (i + 1).toFloat() else (SEG - i).toFloat()

    /**
     * htdemucs _spec and _magnitude (cac) for one channel, copied to both: 4 x FR x T, real and imaginary as channels
     * (left real, left imaginary, right real, right imaginary).
     */
    fun spec(x: FloatArray): FloatArray {
        val pad = HOP / 2 * 3
        val p1len = T * HOP + 2 * pad
        // reflect pad (pad, pad + T*HOP - SEG), then torch.stft's own center reflect pad of NFFT / 2
        val p1 = FloatArray(p1len) { i -> val j = i - pad; when { j < 0 -> x[-j]; j < x.size -> x[j]; else -> x[2 * x.size - 2 - j] } }
        val half = NFFT / 2
        fun p2(i: Int): Float { val j = i - half; return when { j < 0 -> p1[-j]; j < p1len -> p1[j]; else -> p1[2 * p1len - 2 - j] } }
        val mag = FloatArray(4 * FR * T)
        val re = DoubleArray(NFFT); val im = DoubleArray(NFFT)
        val norm = 1.0 / sqrt(NFFT.toDouble())
        for (t in 0 until T) {
            val start = (t + 2) * HOP
            for (k in 0 until NFFT) { re[k] = (p2(start + k) * window[k]).toDouble(); im[k] = 0.0 }
            fft.run(re, im, false)
            for (f in 0 until FR) {
                val r = (re[f] * norm).toFloat(); val m = (im[f] * norm).toFloat()
                mag[(0 * FR + f) * T + t] = r; mag[(1 * FR + f) * T + t] = m
                mag[(2 * FR + f) * T + t] = r; mag[(3 * FR + f) * T + t] = m
            }
        }
        return mag
    }

    /** One part's sound for one channel of one window: the spectrogram branch back to sound (htdemucs _ispec) plus the wave branch. */
    fun part(spec: FloatArray, wave: FloatArray, p: Int, c: Int): FloatArray {
        val pad = HOP / 2 * 3
        val frames = T + 4
        val fullLen = NFFT + HOP * (frames - 1)
        val acc = DoubleArray(fullLen); val env = DoubleArray(fullLen)
        val re = DoubleArray(NFFT); val im = DoubleArray(NFFT)
        val scale = sqrt(NFFT.toDouble()) / NFFT
        val base = p * 4 + c * 2
        for (t in 0 until frames) {
            val tt = t - 2
            re.fill(0.0); im.fill(0.0)
            if (tt in 0 until T) for (f in 0 until FR) {
                re[f] = spec[((base) * FR + f) * T + tt].toDouble(); im[f] = spec[((base + 1) * FR + f) * T + tt].toDouble()
            }
            // a real signal: the upper half mirrors the lower (bin FR, the top one, is zero, as htdemucs pads it)
            for (f in 1 until FR) { re[NFFT - f] = re[f]; im[NFFT - f] = -im[f] }
            im[0] = 0.0
            fft.run(re, im, true)
            val at = t * HOP
            for (k in 0 until NFFT) { val w = window[k].toDouble(); acc[at + k] += re[k] * scale * w; env[at + k] += w * w }
        }
        val out = FloatArray(SEG)
        val from = NFFT / 2 + pad
        val wv = (p * 2 + c) * SEG
        for (i in 0 until SEG) { val j = from + i; val e = env[j]; out[i] = ((if (e > 1e-11) acc[j] / e else 0.0) + wave[wv + i]).toFloat() }
        return out
    }

    /** A plain radix-2 complex FFT of one size, in place. inverse: no 1/N (the caller scales). */
    class Fft(private val n: Int) {
        private val cosT = DoubleArray(n / 2) { cos(2.0 * PI * it / n) }
        private val sinT = DoubleArray(n / 2) { sin(2.0 * PI * it / n) }
        private val rev = IntArray(n).also { r -> var bits = 0; while ((1 shl bits) < n) bits++; for (i in 0 until n) { var x = i; var y = 0; repeat(bits) { y = (y shl 1) or (x and 1); x = x shr 1 }; r[i] = y } }
        fun run(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
            for (i in 0 until n) { val j = rev[i]; if (j > i) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t } }
            var size = 2
            val sign = if (inverse) 1.0 else -1.0
            while (size <= n) {
                val halfSize = size / 2; val step = n / size
                var i = 0
                while (i < n) {
                    var k = 0
                    for (j in i until i + halfSize) {
                        val wr = cosT[k]; val wi = sign * sinT[k]
                        val l = j + halfSize
                        val tr = re[l] * wr - im[l] * wi; val ti = re[l] * wi + im[l] * wr
                        re[l] = re[j] - tr; im[l] = im[j] - ti
                        re[j] += tr; im[j] += ti
                        k += step
                    }
                    i += size
                }
                size *= 2
            }
        }
    }
}
