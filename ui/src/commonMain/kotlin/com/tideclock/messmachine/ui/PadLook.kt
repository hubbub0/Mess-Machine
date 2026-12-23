package com.tideclock.messmachine.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import kotlin.math.max

/*
 * The pad tile's own marks (Dec 22, MM-P168 to MM-P171), kept here in named pieces so the grid pad (PadsScreen.kt
 * `Pad`), the Synth page's pad and the kids' pads share them, and other work on the tile (the Sing badge, the empty
 * pad swipes) can sit beside them without touching them. Everything here draws inside the pad: nothing takes space
 * outside it, so rows of pads never move.
 */

/**
 * MM-P168: the pad swells about 4% and brightens for a moment each time it sounds (PadPulse.kt). The level is read only
 * in the layer and draw blocks, so a pulse redraws this pad alone, and a still pad never redraws.
 */
fun Modifier.padPulse(state: AppState, pad: Int, corner: Dp = 7.dp): Modifier = this
    .graphicsLayer {
        val v = state.pulse.level(pad)
        val s = 1f + PULSE_SWELL * v
        scaleX = s; scaleY = s
    }
    .drawWithContent {
        drawContent()
        val v = state.pulse.level(pad)
        if (v > 0f) drawRoundRect(Color.White.copy(alpha = PULSE_LIGHT * v), cornerRadius = CornerRadius(corner.toPx()))
    }

/** How much a pulse swells a pad (4%) and how much white it lays over it at its height. */
const val PULSE_SWELL = .04f
const val PULSE_LIGHT = .28f

/**
 * MM-P169: does pad [pad]'s sound have anything recorded in the loop that is playing (or the loop you are on, when
 * stopped)? Steps, notes and off-grid hits count. Reads the change counter, so a draw that calls it redraws on edits.
 */
fun padRecorded(state: AppState, key: String): Boolean {
    if (key.isEmpty()) return false
    @Suppress("UNUSED_VARIABLE") val bump = state.version
    val P = state.project
    val hp = state.heardPat
    val pat = if (state.playing && hp >= 0) P.pats.getOrNull(hp) ?: P.pat() else P.pat()
    return pat.usedBy(key)
}

/**
 * MM-P169 (Tyler: "a little red dot... there can be something around the number"): the pad's number, top left. When
 * the pad has anything recorded in the playing loop a thin ring goes round the number with a small red dot sitting on
 * it, up and to the right; cleared, both go. Drawn behind the number's own space, so the row never grows.
 */
@Composable
fun PadNumber(state: AppState, text: String, color: Color, key: String, marks: Boolean) {
    T(text, size = 11.sp, color = color, modifier = if (!marks) Modifier else Modifier.drawBehind {
        if (!padRecorded(state, key)) return@drawBehind
        val r = max(size.width, size.height) / 2f + 2.5.dp.toPx()
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color.copy(alpha = .55f), r, c, style = Stroke(1.4.dp.toPx()))
        // the dot on the ring at about one o'clock and a half, with a dark rim so it reads on a red pad too
        val d = Offset(c.x + r * .72f, c.y - r * .72f)
        drawCircle(Color.Black.copy(alpha = .8f), 4.2.dp.toPx(), d)
        drawCircle(Family.Record.color, 3.dp.toPx(), d)
    })
}

/**
 * MM-P170 (Tyler: "pull the green out of the icons and just scale the icons up as big as they can go"): the type
 * icon's size on a pad [padDp] wide: about twice the old 15 dp on a phone, up to 30 dp, never past a third of the pad.
 * With the name moved up beside it (a sheet over the grid) it keeps the old small size so the two never meet.
 */
fun padIconSize(padDp: Float, nameAtTop: Boolean): Dp =
    if (nameAtTop) 15.dp else (padDp * .3f).coerceIn(15f, 30f).dp
