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
 * PadsScreen.kt calls beatRim); BigBeat and ClickKeys are for any screen that wants a strong click and its settings
 * (the Live tab's pool), and TakeCountBanner says a take is counting in from over every page and sheet.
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
 * A big round light for the beat, for a screen built to play along (the Live pool): it thumps on every beat while the
 * loop plays or a count-in counts, and shows the beats left while a take counts in. It takes no touches.
 */
@Composable
fun BigBeat(state: AppState, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    Box(modifier.size(size).tagged("big-beat"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val f = state.beat.flash
            val one = state.beat.strong
            val c = if (one) C.Cream else C.Yellow
            val r = this.size.minDimension / 2
            drawCircle(C.Card2, r * .78f)
            if (f > .01f) {
                drawCircle(c.copy(alpha = .3f * f), r)
                drawCircle(c.copy(alpha = f), r * (.6f + .18f * f))
            }
            drawCircle(C.Cream, r * .78f, style = Stroke(3.dp.toPx()))
            drawCircle(C.Ink, r * .78f + 3.dp.toPx(), center = Offset(this.size.width / 2, this.size.height / 2), style = Stroke(2.dp.toPx()))
        }
        val n = if (state.beat.takeCount > 0) state.beat.takeCount else state.countNow
        if (n > 0) T("$n", size = (size.value * .42f).sp, color = C.Ink, family = Mono, weight = FontWeight.Black, lines = 1)
    }
}

/** The click's settings in one row: the metronome you hear, the visual click, and Count-in (off, 1 bar, 2 bars). */
@Composable
fun ClickKeys(state: AppState, modifier: Modifier = Modifier) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn("Click", { state.switchClick() }, small = true, tight = true, on = state.live.click, onColor = C.Yellow, tag = "click-sound")
        Btn("Flash", { state.beat.switchVisual() }, small = true, tight = true, on = state.beat.visual, onColor = C.Yellow, tag = "click-visual")
        Btn(if (state.countInBars == 0) "Count off" else "Count ${state.countInBars}", { state.cycleCountIn() }, small = true, tight = true,
            on = state.countInBars > 0, onColor = C.Yellow, icon = "Count in", tag = "click-countin")
    }
}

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
