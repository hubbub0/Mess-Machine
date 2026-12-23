package com.tideclock.messmachine.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.RepeatSwipes
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/*
 * Tyler's Repeat key (Dec 22): its swipes and hold on the key, and its remap rows in the Repeat menu. The moves
 * themselves are RepeatSwipes.kt. The key's marks and words are SwipeMarks' (keyMarks, words), like every dock key.
 */

/** How long a press is before it counts as a hold (the Undo key's 0.55 s, so the two keys feel the same). */
private const val HOLD_MS = 550L

/**
 * The Repeat key's moves, read before the key's own tap: a quick swipe (44 dp, mostly one way) runs that swipe, a hold
 * that is let go without moving opens the Repeat menu (a ring fills round the key while it is held, as on Undo), and a
 * plain tap passes through to the key, which calls [RepeatSwipes.tap]. A swipe or a hold takes the lift, so the key
 * does not also count a tap.
 */
fun Modifier.repeatKeyGestures(state: AppState, tag: String): Modifier = composed {
    val dens = LocalDensity.current
    val scope = rememberCoroutineScope()
    val ring = remember { Animatable(0f) }
    this.undoRing(ring).pointerInput(tag) {
        awaitPointerEventScope {
            var start = Offset.Zero; var t0 = 0L; var id: PointerId? = null
            var moved = false
            var job: Job? = null
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                for (c in e.changes) {
                    if (c.pressed && !c.previousPressed && id == null) {
                        start = c.position; t0 = c.uptimeMillis; id = c.id; moved = false
                        job?.cancel()
                        job = scope.launch { fillRing(ring) }
                    } else if (c.id == id && c.pressed) {
                        if (!moved && (c.position - start).getDistance() > with(dens) { 12.dp.toPx() }) { moved = true; job?.cancel(); scope.launch { ring.snapTo(0f) } }
                    } else if (!c.pressed && c.previousPressed && c.id == id) {
                        id = null
                        job?.cancel(); job = null
                        scope.launch { ring.snapTo(0f) }
                        val dx = c.position.x - start.x; val dy = c.position.y - start.y
                        val ax = abs(dx); val ay = abs(dy)
                        val far = with(dens) { 44.dp.toPx() }
                        val dir = when {
                            ax > far && ay < ax / 2 -> if (dx > 0) "right" else "left"
                            ay > far && ax < ay / 2 -> if (dy < 0) "up" else "down"
                            else -> null
                        }
                        if (dir != null) { c.consume(); state.repeatKey.swipe(dir) }
                        else if (!moved && c.uptimeMillis - t0 >= HOLD_MS) { c.consume(); state.openSettingsFor(tag) }
                    }
                }
                if (e.changes.none { it.pressed || it.previousPressed }) { id = null; if (ring.value > 0f) scope.launch { ring.snapTo(0f) } }
            }
        }
    }
}

/** The arrow and name of each move in the menu. */
private val MOVE_NAMES = mapOf("tap" to "Tap", "up" to "▲ Swipe up", "down" to "▼ Swipe down", "left" to "◀ Swipe left", "right" to "▶ Swipe right")

/**
 * The Repeat menu's remap rows: what a tap and each swipe on the Repeat key does. Every move can be any arp, plain
 * Repeat, time division down or up, or nothing. Default puts Tyler's set back.
 */
@Composable
fun RepeatKeyMap(state: AppState) {
    val rk = state.repeatKey
    val map = rk.map
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).tagged("repeat-key-map"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        T("THE REPEAT KEY", size = 11.sp, color = C.Dim, spacing = .12.em, lines = 1)
        for (m in rk.moves) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(MOVE_NAMES[m] ?: m, size = 13.sp, color = C.Cream, lines = 1, modifier = Modifier.width(118.dp))
            Select(RepeatSwipes.nameOf(map[m] ?: "off"), RepeatSwipes.ACTIONS, { rk.remap(m, it) }, tag = "repeat-map-$m", modifier = Modifier.weight(1f))
        }
        if (map != RepeatSwipes.DEFAULTS) Btn("Default", { rk.reset() }, small = true, tight = true, tier = Tier.Quiet, tag = "repeat-map-reset")
    }
}

/** What each swipe on the Repeat key does, for the marks and the words by the finger. */
fun repeatKeyWords(state: AppState): Map<String, String> {
    val map = state.repeatKey.map
    val out = LinkedHashMap<String, String>(4)
    for (d in listOf("left", "up", "down", "right")) RepeatSwipes.wordOf(map[d] ?: "off").takeIf { it.isNotEmpty() }?.let { out[d] = it }
    return out
}
