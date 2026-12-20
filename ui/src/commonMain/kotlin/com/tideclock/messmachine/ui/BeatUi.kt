package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState

/*
 * MM-P141 (Dec 19): what the visual click and the count-in look like. The pad rim is drawn by the pad itself (Pad in
 * PadsScreen.kt calls beatRim); the Live pool has its own big click (BigClick in LiveScreen.kt), and TakeCountBanner
 * says a take is counting in from over every page and sheet.
 */

/** The visual click on a pad: a rim that flashes on the beat, brighter and thicker on a bar's first. Read in drawing only. */
fun DrawScope.beatRim(state: AppState) {
    val f = state.beat.flash
    if (f <= .01f) return
    val one = state.beat.strong
    val r = CornerRadius(7.dp.toPx())
    val c = if (one) C.Cream else C.Yellow
    drawRoundRect(c.copy(alpha = f * (if (one) .22f else .12f)), cornerRadius = r)
    drawRoundRect(c.copy(alpha = f * (if (one) 1f else .8f)), cornerRadius = r, style = Stroke((if (one) 6f else 4f).dp.toPx()))
}

/**
 * The count-in key's words, the same everywhere it shows (Play's bank stack, the top bar, the Live strip). Dec 19 review:
 * short enough for the smallest of them; the FAQ says Count 1 is one bar of clicks.
 */
fun countKeyLabel(bars: Int): String = if (bars <= 0) "Count" else "Count $bars"

/** While a take counts in: the beats left, over every page and sheet. A tap stops the count. */
@Composable
fun TakeCountBanner(state: AppState, modifier: Modifier = Modifier) {
    val n = state.beat.takeCount
    if (n <= 0) return
    Box(
        modifier.fillMaxWidth().sticker(C.Yellow, shadow = 4.dp, borderColor = C.Ink, shadowColor = C.Black)
            .clickable { state.stopTakeCount() }.tagged("count-banner").padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        val pad = state.beat.takePad
        T("COUNT-IN $n" + (if (pad >= 0) " · PAD ${pad + 1}" else "") + " · TAP TO STOP", size = 14.sp, color = C.Ink, spacing = .06.em, lines = 1)
    }
}
