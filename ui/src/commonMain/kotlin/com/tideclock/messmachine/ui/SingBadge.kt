package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tideclock.messmachine.AppState

/**
 * MM-P174 (Dec 22, Tyler: "sing can be on even if the Padiano is closed ... it should have somehow an indicator"; his
 * note: the badge sits INSIDE the pad and never takes space outside it or opens a gap between rows of pads): while Sing
 * listens and that pad's Padiano is shut, a small singing face glows in the pad's top right corner (and on the dock's
 * Pack key, the Padiano key of the Classic dock). It glows brighter the louder the voice it hears. A tap on it turns
 * Sing off; the pad under it does not play (AppState.padDown asks [SingBadgeTap.take] first).
 */
class SingBadgeTap {
    /** The pad whose badge a finger just went down on (-1: none). Set before the pad's own touch handler runs. */
    var pending = -1

    /** Was this pad's touch a tap on its Sing badge? Then Sing goes off and the pad must not play. */
    fun take(state: AppState, pad: Int): Boolean {
        if (pending != pad) return false
        pending = -1
        if (state.vocal.singPad == pad) { state.vocal.stopSing(); state.say("Sing is off.") }
        return true
    }
}

/** Is the badge up for this pad: Sing listening on it, its Padiano shut. */
fun AppState.singBadgeOn(pad: Int): Boolean = vocal.singPad == pad && pad !in keyboards

/**
 * Fix list D15 (Tyler: the badge sits inside the pad and takes no room outside it): on the pad that wears Sing's badge,
 * the type icon beside the number gives way so it never runs under the badge. The badge starts 22 dp in from the
 * content box's right edge; the number takes about 10 dp a digit and 5 dp of gap, and 3 dp are kept clear. The icon
 * keeps its size when it fits, shrinks to fit down to 12 dp, and below that steps aside (0: not drawn) until Sing stops;
 * the singing face is that pad's sign meanwhile. Nothing about the pad's size or the rows' gap changes.
 */
fun singFitIcon(size: Dp, padDp: Float, number: String, badge: Boolean): Dp {
    if (!badge) return size
    val room = padDp - 16f - 22f - number.length * 10f - 5f - 3f
    return if (room < 12f) 0.dp else minOf(size.value, room).dp
}

/** Is the badge up anywhere (the dock key wears it then). */
fun AppState.singBadgeAny(): Boolean = vocal.singPad >= 0 && vocal.singPad !in keyboards

/**
 * The hook the pad tile calls once, inside its content box: draws nothing unless the badge is up. 26 dp in the top right
 * corner, pulled 4 dp into the tile's own padding, so it always stays within the pad's edges and never changes the
 * pad's size.
 */
@Composable
fun BoxScope.SingPadBadge(state: AppState, pad: Int) {
    if (!state.singBadgeOn(pad)) return
    SingBadgeFace(state, 26.dp, Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp).tagged("sing-badge-$pad")
        .pointerInput(pad) {
            awaitEachGesture {
                // seen in the first pass, before the pad's own handler (which plays on its down) asks for it
                val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (d.pressed) state.singBadge.pending = pad
            }
        })
}

/** The dock key's badge (top right of the key); a tap turns Sing off. */
@Composable
fun BoxScope.SingDockBadge(state: AppState) {
    if (!state.singBadgeAny()) return
    SingBadgeFace(state, 20.dp, Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp).tagged("sing-badge-dock")
        .pointerInput(Unit) {
            awaitEachGesture {
                val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                d.consume()
                val up = waitForUpOrCancellation(PointerEventPass.Initial)
                if (up != null) { up.consume(); state.vocal.stopSing(); state.say("Sing is off.") }
            }
        })
}

/** The singing face on a dark disc, its ring lit pink: brighter while a voice comes over the gate. */
@Composable
private fun SingBadgeFace(state: AppState, size: Dp, modifier: Modifier) {
    val v = state.vocal
    val heard = v.singLevel >= v.singGate
    val glow = if (heard) .55f + .45f * ((v.singLevel - v.singGate) / (1f - v.singGate).coerceAtLeast(.05f)).coerceIn(0f, 1f) else .35f
    Box(modifier.size(size).semantics { contentDescription = "Sing is on: tap to turn it off" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val r = this.size.minDimension / 2f
            drawCircle(C.Pink.copy(alpha = .30f * glow), r)
            drawCircle(C.Ink, r * .78f)
            drawCircle(C.Pink.copy(alpha = glow), r * .78f, style = Stroke(2.dp.toPx()))
        }
        Icons.named("Type voice")?.let { InlayIcon(it, size * .58f, true, "Sing") }
    }
}
