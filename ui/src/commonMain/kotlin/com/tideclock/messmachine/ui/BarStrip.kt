package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState

/*
 * MM-P22 (Dec 7): the bars of the loop, as a strip right above the Steps and Roll grids. The logic (what each segment
 * shows) is barStripModel and playingStep; the drawing is BarSegment. Stage 5 redraws the drawing as Tyler's inchworm,
 * so keep the two apart.
 */

/** One segment of the strip: its bar, which of its 16 steps have a hit or a note (any sound), and whether it is viewed. */
class BarSeg(val bar: Int, val hits: BooleanArray, val viewing: Boolean)

/** The strip's segments for the current loop, one per bar. */
fun barStripModel(state: AppState): List<BarSeg> {
    val pt = state.project.pat()
    val keys = pt.steps.keys + pt.notes.keys + pt.offs.keys
    val vb = state.viewBar()
    return (0 until state.barCount()).map { b ->
        BarSeg(b, BooleanArray(16) { j -> val s = b * 16 + j; keys.any { k -> pt.step(k, s) || pt.hasNoteAt(k, s) || pt.offsIn(k, s) > 0 } }, b == vb)
    }
}

/** The step of the current loop being heard, or -1 when it is not playing. Read while drawing, so the mark moves. */
fun playingStep(state: AppState): Int = if (state.playing && state.heardPat == state.project.cur) state.heardStep else -1

/** "bar 3", "bars 1, 3" or "bars 3 to 4": runs of bars (0-based in, 1-based out). */
fun barsWord(bars: List<Int>): String {
    if (bars.isEmpty()) return ""
    val runs = ArrayList<String>()
    var a = bars[0]
    var z = bars[0]
    for (b in bars.drop(1) + listOf(Int.MIN_VALUE)) {
        if (b == z + 1) { z = b; continue }
        runs.add(if (a == z) "${a + 1}" else "${a + 1} to ${z + 1}")
        a = b; z = b
    }
    return (if (bars.size == 1) "bar " else "bars ") + runs.joinToString(", ")
}

/** The bar strip: tap a segment to view that bar. */
@Composable
fun BarStrip(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val segs = barStripModel(state)
    Row(Modifier.fillMaxWidth().height(40.dp).padding(bottom = 6.dp, end = 4.dp).tagged("barstrip"), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (s in segs) BarSegment(state, s, segs.size, Modifier.weight(1f))
    }
}

/** One bar drawn plainly: a paper tab with its hits as ticks, raised and purple (Places) when viewed, a yellow mark where it plays. */
@Composable
fun BarSegment(state: AppState, s: BarSeg, @Suppress("UNUSED_PARAMETER") bars: Int, modifier: Modifier) {
    val tm = rememberTextMeasurer()
    val monoFace = Mono  // read here: a resource font can only be loaded while composing
    Box(modifier.height(34.dp).clickable { state.pickBar(s.bar) }.tagged("barstrip-${s.bar}")) {
        Canvas(Modifier.fillMaxSize()) {
            val lift = if (s.viewing) 0f else 4.dp.toPx()
            val r = CornerRadius(5.dp.toPx())
            val top = lift
            val h = size.height - lift
            if (s.viewing) drawRoundRect(C.Black, topLeft = Offset(2.dp.toPx(), top + 2.dp.toPx()), size = Size(size.width - 2.dp.toPx(), h - 2.dp.toPx()), cornerRadius = r)
            drawRoundRect(if (s.viewing) C.Purple else C.Card2, topLeft = Offset(0f, top), size = Size(size.width - 2.dp.toPx(), h - 2.dp.toPx()), cornerRadius = r)
            drawRoundRect(if (s.viewing) C.Cream else C.Empty, topLeft = Offset(0f, top), size = Size(size.width - 2.dp.toPx(), h - 2.dp.toPx()), cornerRadius = r,
                style = Stroke(width = if (s.viewing) 2.5.dp.toPx() else 1.5.dp.toPx()))
            // the preview: a tick for every step with something on it
            val pad = 5.dp.toPx()
            val cw = (size.width - 2.dp.toPx() - pad * 2) / 16f
            for (j in 0 until 16) {
                if (!s.hits[j]) continue
                drawRect(if (s.viewing) C.Ink else C.Cream, topLeft = Offset(pad + j * cw + cw * .2f, top + h * .42f), size = Size(cw * .6f, h * .34f))
            }
            drawText(tm, "${s.bar + 1}", topLeft = Offset(pad, top + 1.dp.toPx()),
                style = TextStyle(color = if (s.viewing) C.Ink else C.Dim, fontSize = 9.sp, fontFamily = monoFace, fontWeight = FontWeight.Bold))
            // the bar that is playing: a mark that moves along it, step by step
            val now = playingStep(state)
            if (now >= 0 && now / 16 == s.bar) {
                val x = pad + (now % 16) * cw + cw / 2
                drawCircle(C.Yellow, radius = 4.dp.toPx(), center = Offset(x, top + 5.dp.toPx()))
                drawRect(C.Yellow, topLeft = Offset(x - 1.dp.toPx(), top), size = Size(2.dp.toPx(), h - 2.dp.toPx()))
            }
        }
    }
}
