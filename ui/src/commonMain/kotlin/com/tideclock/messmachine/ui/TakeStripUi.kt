package com.tideclock.messmachine.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.TunerHold

/**
 * MM-P166: the recording strip. While a pad take records (or counts in) it slides down at the top of the Pads page, and
 * folds back up when the take ends. Left to right: a dot pulsing on the beat at the song's tempo (with the loop's own
 * beat while the loop plays or a count clicks), REC (or COUNT n), the level meter (teal, yellow when hot, red on a
 * clip, with a hair at the take's peak so far), the note the mic hears (the Pedal Station tuner's reading), and the
 * key once enough notes have held. It takes no touch: the pads under it still play, and the recording pad still
 * stops the take. Only drawn while it shows, so an idle screen never redraws for it.
 */
@Composable
fun TakeStripTop(state: AppState) {
    // Fix list D12: in the old recording banner's place at the top of the page (that banner and the count-in banner hide
    // while it shows), so the count shows once and the first row of pads stays in view
    AnimatedVisibility(
        state.takeStrip.onPads,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) { TakeStripBody(state) }
}

@Composable
private fun TakeStripBody(state: AppState) {
    val t = state.takeStrip
    // one clock for the strip: the meter and the dot redraw each frame; the words only when they change
    var now by remember { mutableLongStateOf(0L) }
    var first by remember { mutableLongStateOf(0L) }
    var note by remember { mutableStateOf("") }
    var sounding by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    // only while the strip shows (it ends on its own as the take ends); tests draw it still, read as it is now, since a
    // loop on every frame would keep the test's clock from ever going idle
    LaunchedEffect(Unit) {
        if (UiFlags.testing) return@LaunchedEffect
        while (t.onPads) withFrameNanos { ns ->
            if (first == 0L) first = ns
            now = ns
            val h = t.hold
            val nn = TunerHold.name(h.note)
            if (nn != note) note = nn
            if (h.sounding != sounding) sounding = h.sounding
            if (t.key != key) key = t.key
        }
    }
    val still = UiFlags.testing
    val noteNow = if (still) TunerHold.name(t.hold.note) else note
    val soundingNow = if (still) t.hold.sounding else sounding
    val keyNow = if (still) t.key else key
    val counting = state.beat.counting && !state.micOn
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp).height(44.dp)
            .sticker(C.Ink.copy(alpha = .94f), radius = 10.dp, shadow = 3.dp, border = 2.dp, borderColor = C.Riot, shadowColor = C.Black)
            .padding(horizontal = 10.dp).tagged("take-strip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.size(18.dp).tagged("take-strip-dot")) {
            // the loop's (or the count's) beat when there is one; else the song's tempo, counted from when the strip came
            val f: Float; val strong: Boolean
            if (state.playing || state.beat.counting) { f = state.beat.flash; strong = state.beat.strong }
            else {
                val beats = (now - first) / 1e9 * state.project.bpm.coerceAtLeast(20) / 60.0
                val ph = (beats - kotlin.math.floor(beats)).toFloat()
                f = (1f - ph / .75f).coerceIn(0f, 1f); strong = beats.toInt() % 4 == 0
            }
            val r = size.minDimension / 2
            drawCircle(C.Riot.copy(alpha = .25f), r)
            drawCircle((if (strong) C.Cream else C.Riot).copy(alpha = .35f + .65f * f), r * (.55f + .45f * f))
        }
        // Fix list D12: the old banner's words live here now (the pad it records onto; tapping that pad stops it)
        val onto = if (counting) state.beat.takePad else state.micPad
        T((if (counting) "COUNT ${state.beat.takeCount}" else "REC") + (if (onto >= 0) " · PAD ${onto + 1}" else ""), size = 13.sp,
            color = if (counting) C.Yellow else C.Riot, family = Mono, weight = FontWeight.Black, lines = 1, modifier = Modifier.tagged("take-strip-words"))
        Canvas(Modifier.weight(1f).height(14.dp).tagged("take-strip-meter")) {
            @Suppress("UNUSED_VARIABLE") val tick = now
            val rr = CornerRadius(4.dp.toPx())
            drawRoundRect(C.Card, cornerRadius = rr)
            val lv = t.level.coerceIn(0f, 1f)
            val hot = t.clipHold > 0
            val c = if (hot) C.Riot else if (lv > .86f) C.Yellow else C.Teal
            if (lv > 0f) drawRoundRect(c, size = Size(size.width * lv, size.height), cornerRadius = rr)
            // the take's loudest moment so far, on the same scale as the meter (dB)
            val pk = t.peak
            if (pk > 0f) {
                val pl = ((20 * kotlin.math.log10(pk.toDouble()) + 50) / 44).toFloat().coerceIn(0f, 1f)
                val x = size.width * pl
                drawLine(if (t.peak >= com.tideclock.messmachine.TakeStrip.CLIP) C.Riot else C.Cream, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
            }
            drawRoundRect(if (hot) C.Riot else C.Dim, cornerRadius = rr, style = Stroke(1.dp.toPx()))
        }
        Box(Modifier.widthIn(min = 36.dp).tagged("take-strip-note"), contentAlignment = Alignment.Center) {
            T(noteNow.ifEmpty { "··" }, size = 16.sp, color = if (soundingNow) C.Cream else C.Dim, family = Mono, weight = FontWeight.Black, lines = 1)
        }
        if (keyNow.isNotEmpty()) T(keyNow.uppercase(), size = 11.sp, color = C.Lime, lines = 1, modifier = Modifier.tagged("take-strip-key"))
    }
}
