package com.tideclock.messmachine.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * MM-P226: Rec's quick swipe left is Capture (the last 8 bars of hits into the loop). The same quick swipe as Rec's swipe
 * down (44 dp within 300 ms, mostly sideways), read before the key so a swipe never also counts as a tap.
 */
fun Modifier.quickSwipeLeft(onShort: () -> Unit = {}, onSwipe: () -> Unit): Modifier = composed {
    val dens = LocalDensity.current
    this.pointerInput(Unit) {
        awaitPointerEventScope {
            var start: Offset? = null; var t0 = 0L; var id: androidx.compose.ui.input.pointer.PointerId? = null
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                for (c in e.changes) {
                    if (c.pressed && !c.previousPressed && id == null) { start = c.position; t0 = c.uptimeMillis; id = c.id }
                    else if (!c.pressed && c.previousPressed && c.id == id) {
                        val s0 = start!!; id = null
                        val dx = s0.x - c.position.x; val dy = kotlin.math.abs(c.position.y - s0.y)
                        if (c.uptimeMillis - t0 < 300 && dx > with(dens) { 44.dp.toPx() } && dy < dx / 2) { c.consume(); onSwipe() }
                        // Fix list E11 (Dec 23 review: a short flick left armed Rec): any clear move left past the touch slop
                        // means Capture, never a tap on the key; too short or too slow says how to do it
                        else if (dx > viewConfiguration.touchSlop && dy < dx) { c.consume(); onShort() }
                    }
                }
                if (e.changes.none { it.pressed || it.previousPressed }) id = null
            }
        }
    }
}
