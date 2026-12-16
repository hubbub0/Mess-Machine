package com.tideclock.messmachine.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * MM-P77 (Dec 13, Tyler accepted the design review): Sound Cards. Every sound gets a creature card measured from its
 * own audio, ported line for line from the site's specimen cards (site/index2.src.html: features() and cardOf()), so
 * the same sound gets the same card on the site, Android, the web and the iPhone.
 *
 * - Element: where most of the energy sits, Mud (under 200 Hz), Bone, Flesh, Glass, Static (above 4.5 kHz). Each beats
 *   the next two around the wheel and loses to the two before it.
 * - POW (how hard it hits), GUT (how long it lasts), SPD (how fast it lands), WRD (how noisy and changing), 1 to 99.
 * - Note: the measured pitch. Rarity: Common, Odd, Rare or Cursed, from how many stats are 72 or higher.
 * - Shape: 48 points from the spectrogram, for drawing the creature's outline.
 *
 * Pure: a sound in, a card out. Nothing on screen calls it yet (MM-P76 and MM-P78 will). Never on the audio thread:
 * a 3 s sound is about 250 FFTs of 2048 points.
 */
object SoundCards {
    enum class Element(val id: String, val title: String, val verb: String) {
        MUD("mud", "Mud", "swallows"), BONE("bone", "Bone", "cracks"), FLESH("flesh", "Flesh", "smothers"),
        GLASS("glass", "Glass", "cuts"), STATIC("static", "Static", "scrambles");

        /** The site's wheel: each element beats the next two and loses to the two before it. */
        fun beats(o: Element): Boolean { val d = (o.ordinal - ordinal + 5) % 5; return d == 1 || d == 2 }
    }

    val NOTES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** What the site measures, before it becomes stats. [spec] is one column of 72 log-spaced rows per frame. */
    class Features(
        val centroid: Double, val flat: Double, val flux: Double, val pitch: Double, val crest: Double,
        val attack: Double, val sustain: Double, val sharp: Double, val dur: Double, val spec: List<FloatArray>,
    )

    class Card(
        val element: Element, val pow: Int, val gut: Int, val spd: Int, val wrd: Int,
        val midi: Int, val note: String, val top: String, val rarity: String, val shape: FloatArray,
        /** The sound picture for the card's back: [PIC_W] columns by [PIC_H] rows (low notes at row 0), 0 to 1 on a 70 dB scale. */
        val pic: FloatArray,
        /** MM-P97: where its energy sits (Hz) and its whole length (s), for the fingerprint bar. */
        val centroid: Double = 0.0, val seconds: Double = 0.0,
    ) {
        /** The site's signature ability for the top stat: its name and what it does. */
        val ability: Pair<String, String> get() = ABILITY.getValue(top)
        fun stat(name: String): Int = when (name) { "POW" -> pow; "GUT" -> gut; "SPD" -> spd; else -> wrd }
    }

    val ABILITY = mapOf(
        "POW" to ("Smash" to "Its first hit lands twice as hard."),
        "GUT" to ("Hangs Around" to "The first knockout leaves it standing with 1 GUT."),
        "SPD" to ("First Strike" to "Always swings first."),
        "WRD" to ("Mutate" to "On its first turn its element slides one step around the wheel."),
    )

    /** JavaScript's Math.round (halves go up), so the numbers match the site's. */
    private fun jsRound(v: Double): Int = floor(v + .5).toInt()
    private fun c01(v: Double) = max(0.0, min(1.0, v))
    private fun clamp99(v: Double) = max(1, min(99, jsRound(v)))

    private fun fft(re: DoubleArray, im: DoubleArray) {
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
            val a = -2 * PI / len; val wr = cos(a); val wi = sin(a)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val p = i + k; val q = p + len / 2
                    val tr = re[q] * cr - im[q] * ci; val ti = re[q] * ci + im[q] * cr
                    re[q] = re[p] - tr; im[q] = im[p] - ti; re[p] += tr; im[p] += ti
                    val nc = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nc
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** The site's features(): the first 3 s of a mono sound at [rate]. */
    fun features(mono: FloatArray, rate: Int): Features {
        val sr = rate.toDouble()
        val len = min(mono.size, floor(sr * 3).toInt())
        val x = mono
        val nFft = 2048; val hop = 512
        val win = DoubleArray(nFft) { .5 - .5 * cos(2 * PI * it / (nFft - 1)) }
        val frames = max(1, floor((len - nFft).toDouble() / hop).toInt() + 1)
        val half = nFft / 2; val binHz = sr / nFft
        val rows = 72; val fLo = 40.0; val fHi = min(16000.0, sr / 2)
        val rowOf = IntArray(half) { k -> val f = k * binHz; if (f < fLo) -1 else min(rows - 1, floor(ln(f / fLo) / ln(fHi / fLo) * rows).toInt()) }
        val spec = ArrayList<FloatArray>(frames); val rmsF = DoubleArray(frames)
        var cenW = 0.0; var cenE = 0.0; var flatW = 0.0; var fluxS = 0.0; var pitchW = 0.0; var pitchE = 0.0
        var prev: DoubleArray? = null
        val re = DoubleArray(nFft); val im = DoubleArray(nFft)
        for (f in 0 until frames) {
            var e = 0.0
            for (i in 0 until nFft) { val idx = f * hop + i; val v = if (idx < len) x[idx].toDouble() else 0.0; re[i] = v * win[i]; im[i] = 0.0; e += v * v }
            rmsF[f] = sqrt(e / nFft); fft(re, im)
            val mag = DoubleArray(half); val col = FloatArray(rows)
            var sp = 0.0; var sl = 0.0; var num = 0.0; var den = 0.0; var pk = 1; var pv = 0.0
            for (k in 1 until half) {
                val m = hypot(re[k], im[k]); mag[k] = m; val p = m * m + 1e-12; sp += p; sl += ln(p)
                num += k * binHz * p; den += p
                if (m > pv && k * binHz > 30) { pv = m; pk = k }
                val r = rowOf[k]; if (r >= 0 && m > col[r]) col[r] = m.toFloat()
            }
            val flat = exp(sl / (half - 1)) / (sp / (half - 1))
            cenW += (num / den) * e; cenE += e; flatW += flat * e; pitchW += pk * binHz * e; pitchE += e
            val pr = prev
            if (pr != null) {
                var fl = 0.0; var tot = 0.0
                for (k in 1 until half) { val d = mag[k] - pr[k]; if (d > 0) fl += d; tot += mag[k] }
                fluxS += if (tot != 0.0) fl / tot else 0.0
            }
            prev = mag; spec.add(col)
        }
        var peak = 0.0; var sq = 0.0
        for (i in 0 until len) { val a = abs(x[i].toDouble()); if (a > peak) peak = a; sq += x[i].toDouble() * x[i] }
        val rms = sqrt(sq / max(1, len)) + 1e-9
        var maxR = 1e-9; for (r in rmsF) if (r > maxR) maxR = r
        var sharp = rmsF[0] / maxR
        for (f in 1 until frames) sharp = max(sharp, (rmsF[f] - rmsF[f - 1]) / maxR)
        // sample-level attack: 10% to 90% of the smoothed envelope's peak
        val wN = max(1, jsRound(sr * .002)); var acc = 0.0; val env = DoubleArray(len)
        for (i in 0 until len) { acc += abs(x[i].toDouble()) - (if (i >= wN) abs(x[i - wN].toDouble()) else 0.0); env[i] = acc / wN }
        var eMax = 0.0; var eI = 0
        for (i in 0 until len) if (env[i] > eMax) { eMax = env[i]; eI = i }
        var a10 = 0; while (a10 < eI && env[a10] < eMax * .1) a10++
        var a90 = a10; while (a90 < eI && env[a90] < eMax * .9) a90++
        val rise = max(.0004, (a90 - a10) / sr)
        val sustain = rmsF.count { it > maxR * .18 } * hop / sr
        val silent = cenE <= 0.0
        return Features(
            centroid = if (silent) 0.0 else cenW / cenE, flat = if (silent) 0.0 else flatW / cenE,
            flux = fluxS / max(1, frames - 1), pitch = if (silent) 0.0 else pitchW / pitchE,
            crest = peak / rms, attack = rise, sustain = sustain, sharp = sharp, dur = len / sr, spec = spec,
        )
    }

    /** The site's cardOf(): features to element, stats, note, top stat and rarity. */
    fun card(f: Features, seconds: Double = f.dur): Card {
        val el = when { f.centroid < 200 -> Element.MUD; f.centroid < 700 -> Element.BONE; f.centroid < 2000 -> Element.FLESH; f.centroid < 4500 -> Element.GLASS; else -> Element.STATIC }
        val pow = clamp99(50 * c01((f.crest - 2) / 12) + 49 * c01(f.sharp))
        val gut = clamp99(10 + 89 * c01(ln(max(f.sustain, .04) / .04) / ln(50.0)))
        val spd = clamp99(99 - 88 * c01(ln(max(f.attack, .0014) / .0014) / ln(500.0)))
        val wrd = clamp99(50 * c01(sqrt(f.flat / .15)) + 49 * c01(f.flux / .3))
        val midi = jsRound(69 + 12 * log2(max(20.0, f.pitch) / 440))
        // the site sorts the four stats high to low; a stable sort keeps POW, GUT, SPD, WRD order on a tie
        val top = listOf("POW" to pow, "GUT" to gut, "SPD" to spd, "WRD" to wrd).sortedByDescending { it.second }.first().first
        val hi = listOf(pow, gut, spd, wrd).count { it >= 72 }
        val rarity = if (hi >= 3 || (wrd >= 80 && hi >= 2)) "Cursed" else if (hi == 2) "Rare" else if (hi == 1) "Odd" else "Common"
        return Card(el, pow, gut, spd, wrd, midi, NOTES[((midi % 12) + 12) % 12], top, rarity, shape(f.spec), picture(f.spec), f.centroid, seconds)
    }

    const val PIC_W = 48
    const val PIC_H = 24

    /** The site's drawSpec, shrunk to a small grid: each cell the loudest bin it covers, in dB under the loudest, 0 to 1. */
    fun picture(spec: List<FloatArray>): FloatArray {
        val out = FloatArray(PIC_W * PIC_H)
        if (spec.isEmpty()) return out
        var mx = 1e-9f; for (c in spec) for (v in c) if (v > mx) mx = v
        val rows = spec[0].size
        for (x in 0 until PIC_W) {
            val c0 = x * spec.size / PIC_W; val c1 = max(c0 + 1, (x + 1) * spec.size / PIC_W)
            for (y in 0 until PIC_H) {
                val r0 = y * rows / PIC_H; val r1 = max(r0 + 1, (y + 1) * rows / PIC_H)
                var m = 0f
                for (ci in c0 until min(c1, spec.size)) for (ri in r0 until min(r1, rows)) if (spec[ci][ri] > m) m = spec[ci][ri]
                val db = 20 * kotlin.math.log10(m / mx + 1e-9f)
                out[y * PIC_W + x] = max(0f, (db + 70f) / 70f)
            }
        }
        return out
    }

    fun of(s: Sample): Card = card(features(s.data, s.rate), s.data.size.toDouble() / maxOf(1, s.rate))

    /**
     * MM-P81 (Dec 14): one live column for the Hunt screen's spectrogram: the newest 2048 samples (zero-padded),
     * Hann-windowed, as [rows] log-spaced bands from 40 Hz up, each 0 to 1 on a 70 dB scale under [ref] (512 is a
     * full-scale sine through this window, so quiet stays dark).
     */
    fun column(x: FloatArray, rate: Int, ref: Double = 512.0, rows: Int = 48): FloatArray {
        val n = 2048; val re = DoubleArray(n); val im = DoubleArray(n)
        val off = x.size - n
        for (i in 0 until n) { val j = off + i; val v = if (j >= 0 && j < x.size) x[j].toDouble() else 0.0; re[i] = v * (.5 - .5 * cos(2 * PI * i / (n - 1))) }
        fft(re, im)
        val half = n / 2; val binHz = rate.toDouble() / n; val fLo = 40.0; val fHi = min(16000.0, rate / 2.0)
        val col = DoubleArray(rows)
        for (k in 1 until half) {
            val f = k * binHz; if (f < fLo) continue
            val r = min(rows - 1, floor(ln(f / fLo) / ln(fHi / fLo) * rows).toInt()); val m = hypot(re[k], im[k])
            if (m > col[r]) col[r] = m
        }
        val mx = max(1e-9, ref)
        return FloatArray(rows) { max(0.0, (20 * kotlin.math.log10(col[it] / mx + 1e-9) + 70) / 70).toFloat() }
    }

    /**
     * MM-P81: isolate part of a sound, the Hunt screen's filters. A high pass at [loHz] and a low pass at [hiHz], each two
     * Butterworth biquads (24 dB an octave); a cut at the edge (loHz <= 20, hiHz >= half the rate) is left off. Both
     * together are the band pass. The result is normalised back to the original's peak, so isolating never just makes
     * a sound quieter.
     */
    fun isolate(s: Sample, loHz: Double, hiHz: Double): Sample {
        var y = s.data.copyOf()
        val nyq = s.rate / 2.0
        if (loHz > 20 && loHz < nyq * .98) repeat(2) { y = biquad(y, s.rate, loHz, high = true) }
        if (hiHz < nyq * .98 && hiHz > 20) repeat(2) { y = biquad(y, s.rate, hiHz, high = false) }
        var p0 = 0f; for (v in s.data) p0 = max(p0, abs(v))
        var p1 = 0f; for (v in y) p1 = max(p1, abs(v))
        if (p1 > 1e-6f && p0 > 0f) { val g = p0 / p1; for (i in y.indices) y[i] *= g }
        return Sample(s.key + "~iso", y, s.rate)
    }

    /** One RBJ Butterworth biquad (Q 0.7071), low or high pass. */
    private fun biquad(x: FloatArray, rate: Int, hz: Double, high: Boolean): FloatArray {
        val w = 2 * PI * hz / rate; val cw = cos(w); val alpha = sin(w) / (2 * 0.70710678)
        val b0 = if (high) (1 + cw) / 2 else (1 - cw) / 2; val b1 = if (high) -(1 + cw) else 1 - cw; val b2 = b0
        val a0 = 1 + alpha; val a1 = -2 * cw; val a2 = 1 - alpha
        val out = FloatArray(x.size)
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        for (i in x.indices) {
            val xi = x[i].toDouble()
            val yi = (b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0
            x2 = x1; x1 = xi; y2 = y1; y1 = yi; out[i] = yi.toFloat()
        }
        return out
    }

    /** The site's ringShape: 48 points of how loud each slice of the sound is, smoothed, 0 to 1. */
    fun shape(spec: List<FloatArray>): FloatArray {
        val n = 48; val out = FloatArray(n) { .5f }
        if (spec.size > 3) {
            val cols = spec.map { c -> c.sum() }; val mx = cols.maxOrNull()?.takeIf { it > 0f } ?: 1f
            for (i in 0 until n) out[i] = cols[floor(i.toDouble() / n * cols.size).toInt()] / mx
        }
        return FloatArray(n) { i -> (out[(i + n - 1) % n] + out[i] * 2 + out[(i + 1) % n]) / 4 }
    }
}
