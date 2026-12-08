package com.tideclock.messmachine.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tideclock.messmachine.AppState

/*
 * MM-P22 (Dec 7): the bars of the loop, as a strip right above the Steps and Roll grids. The logic (what each segment
 * shows) is barStripModel and playingStep. The drawing is Tyler's inchworm (MM-P23, Inchworm in Creatures.kt).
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

/** The bar strip, drawn as the inchworm: tap a segment to view that bar. */
@Composable
fun BarStrip(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    Inchworm(state, barStripModel(state), "barstrip", { "barstrip-$it" }, { state.pickBar(it) }, Modifier.padding(bottom = 6.dp, end = 4.dp))
}
