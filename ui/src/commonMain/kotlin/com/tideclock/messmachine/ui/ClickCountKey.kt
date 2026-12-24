package com.tideclock.messmachine.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState

/*
 * MM-P206 (Dec 23, Tyler's go): under 560 dp Click and Count are one key by the bank worm, a whole key tall. A tap turns
 * the click on and off; a quick swipe up steps the count-in on (Off, 1, 2, then Off again), a swipe down steps it back.
 * Its marks sit on the top and bottom edges (the Transport yellow), the words by the finger name the count it lands on,
 * and the count still shows as the badge on Play (MM-P54) and on this key's corner. From 560 dp Click and Count keep their
 * two keys in the top bar.
 */

/** The swipes' marks on the one Click key (both in the Transport yellow). */
val CLICK_COUNT_MARKS: Map<String, Family> = linkedMapOf("up" to Family.Transport, "down" to Family.Transport)

/** True under 560 real dp, where Click and Count share one key (the same line [topClick] draws). */
fun clickCountFolded(): Boolean = UiLook.widthDp * UiLook.scale.coerceAtLeast(.01f) < 560f

/** What each swipe on the one key lands on, for the words by the finger. */
fun clickCountWords(state: AppState): Map<String, String> {
    val up = (state.countInBars + 1) % 3
    val down = (state.countInBars + 2) % 3
    fun w(n: Int) = if (n == 0) "COUNT OFF" else "COUNT $n"
    return linkedMapOf("up" to w(up), "down" to w(down))
}

/** Steps the count-in one way: up Off, 1, 2, Off; down the other way round. */
fun stepCountIn(state: AppState, up: Boolean) {
    // cycleCountIn speaks the new count; down is two steps forward round the three
    state.cycleCountIn()
    if (!up) state.cycleCountIn()
}

/** The swipe part of the one key: a quick vertical swipe (30 dp within 400 ms) steps the count and is not a tap. */
fun Modifier.countSwipes(state: AppState): Modifier = composed {
    val dens = LocalDensity.current
    this.pointerInput(Unit) {
        awaitPointerEventScope {
            var startY = 0f; var startX = 0f; var t0 = 0L
            var id: androidx.compose.ui.input.pointer.PointerId? = null
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                for (c in e.changes) {
                    if (c.pressed && !c.previousPressed && id == null) { startY = c.position.y; startX = c.position.x; t0 = c.uptimeMillis; id = c.id }
                    else if (!c.pressed && c.previousPressed && c.id == id) {
                        id = null
                        val dy = c.position.y - startY
                        val dx = kotlin.math.abs(c.position.x - startX)
                        val far = with(dens) { 30.dp.toPx() }
                        if (!state.locked && c.uptimeMillis - t0 < 400 && kotlin.math.abs(dy) > far && dx < kotlin.math.abs(dy) / 2) {
                            // used up here, so the key's own tap does not also turn the click on or off
                            c.consume()
                            stepCountIn(state, up = dy < 0)
                        }
                    }
                }
                if (e.changes.none { it.pressed || it.previousPressed }) id = null
            }
        }
    }
}

/**
 * The one Click key: the click's icon over its word, lit while the click is on, the count-in's number in its corner.
 * 54 by 48 real dp, so it keeps the 44 dp floor at every view size.
 */
@Composable
fun ClickCountKey(state: AppState, modifier: Modifier = Modifier) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    val on = state.live.click
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val tag = "loop-click"
    val fam = keyFamily(null, tag, "Click", "Click")
    val tile = fam?.color
    val panel = UiLook.panel
    val bg = if (on) C.Yellow else C.Ink
    val look = if (panel) Modifier.bakelite(on, lampFor(tag, C.Yellow, false), pressed, tint = tile, fill = tile != null, lamped = false)
        else Modifier.sticker(bg, shadow = 2.dp, border = 2.dp, borderColor = C.Cream, shadowColor = C.Black)
    val wordColor = if (panel) (if (tile != null) capInk(tile) else if (on) lerp(Hw.Engrave, C.Yellow, .35f) else Hw.Engrave) else ink(bg)
    Box(modifier.width(CLICK_KEY_W).height(CLICK_KEY_H)) {
        Column(
            Modifier.width(CLICK_KEY_W).height(CLICK_KEY_H)
                .offset(0.dp, if (pressed) 1.dp else 0.dp)
                .then(look)
                .then(if (on) Modifier.drawBehind { drawRoundRect(C.Yellow, cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(2.dp.toPx())) } else Modifier)
                .countSwipes(state)
                .clickable(src, indication = null, enabled = !state.locked) { state.switchClick() }
                .tagged(tag)
                .semantics { selected = on }
                .padding(start = 3.dp, end = 3.dp, top = 3.dp, bottom = if (panel) 5.dp else 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icons.named("Click")?.let { InlayIcon(it, 20.dp, true, "Click") }
            T("CLICK", size = 9.5.sp, color = wordColor, lines = 1, spacing = 0.em, family = Block, weight = FontWeight.Black)
        }
        // the count-in, as on Play's corner (MM-P54); its own tag, so Play's count-badge stays one of a kind
        if (state.countInBars > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(15.dp)
            .background(Hw.Amber, androidx.compose.foundation.shape.CircleShape).border(1.dp, C.Ink, androidx.compose.foundation.shape.CircleShape).tagged("click-count-badge"),
            contentAlignment = Alignment.Center) {
            T("${state.countInBars}", size = 10.sp, color = C.Ink, lines = 1, family = Mono, weight = FontWeight.Bold)
        }
    }
}

/** The one key's size, in real dp so it keeps the floor at any view size. */
val CLICK_KEY_W get() = 54f.rdp
val CLICK_KEY_H get() = 48f.rdp
