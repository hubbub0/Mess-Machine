package com.tideclock.messmachine

import com.tideclock.messmachine.engine.Split
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/**
 * MM-ST2: the splitter's spectrogram in and out, without the network. A stand-in network that hands back the input
 * spectrogram as "drums" (and nothing in the wave branch) must give back the input sound, over several windows.
 * MM-P237: the model returns all 4 parts now, so the stand-in does too, and the empty part checked is the last (vocals).
 * (tools/split/export.py's check against PyTorch matched to 1e-6 on Dec 27; this keeps it from drifting.)
 */
class SplitTest {
    @Test fun spectrogramRoundTrip() {
        val n = Split.SEG * 2 + 12345
        val x = FloatArray(n) { i -> (0.3 * sin(i * 0.0157) + 0.2 * sin(i * 0.31) * (if ((i / 11025) % 2 == 0) 1 else 0)).toFloat() }
        val echo = Split.Model { _, mag ->
            val spec = FloatArray(4 * 4 * Split.FR * Split.T); mag.copyInto(spec, 0)
            spec to FloatArray(4 * 2 * Split.SEG)
        }
        val out = Split.separate(x, echo, listOf(0, 3))
        // the first and last 4096 samples are left out: htdemucs drops the edge frames of its spectrogram there and its
        // wave branch makes up for it, which this stand-in does not do
        var worst = 0.0; for (i in 4096 until n - 4096) worst = maxOf(worst, abs((out[0][i] - x[i]).toDouble()))
        var bass = 0.0; for (i in 0 until n) bass = maxOf(bass, abs(out[1][i].toDouble()))
        println("SPLIT round trip worst $worst, empty part peak $bass")
        assertTrue("the spectrogram round trip gives the sound back (worst $worst)", worst < 1e-3)
        assertTrue("a part the network left empty stays silent ($bass)", bass < 1e-6)
    }
}
