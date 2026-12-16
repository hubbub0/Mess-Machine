package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Project
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * Dec 9 (Tyler's review of build 318), stage 2.
 *
 * MM-P38: one Loop key. It shows the loop as a ring of its bars (the bar playing is lit) beside a big letter, and its
 * four swipes do the loop's tools from every page: up adds a bar, down drops one, right doubles the loop, left flips Now
 * and Wait bar. A hold, then a swipe right, opens the clone picker (MM-P39). On the top bar a tap opens the loop strip;
 * in the strip the same key is wider and names its four swipes on its edges, so they are clear without a lesson.
 */

/** The loop key's swipes, shared by the top bar and the strip. Returns a modifier that reads them. */
fun Modifier.loopKeyGestures(state: AppState, free: Boolean, where: String, onTap: () -> Unit): Modifier = composed {
    val dens = LocalDensity.current
    val scope = rememberCoroutineScope()
    this.pointerInput(free) {
        if (!free) return@pointerInput
        awaitPointerEventScope {
            var start = Offset.Zero; var t0 = 0L
            var id: androidx.compose.ui.input.pointer.PointerId? = null
            var holdJob: Job? = null
            var moved = false; var heldAtMove = false
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Main)
                for (c in e.changes) {
                    if (c.pressed && !c.previousPressed && id == null) {
                        start = c.position; t0 = c.uptimeMillis; id = c.id; moved = false; heldAtMove = false
                        holdJob?.cancel()
                        // the lit key while held is only a sign; whether it was a hold is read from the touch's own times
                        holdJob = scope.launch { delay(450); if (!moved) state.loopHeld = true }
                        c.consume()
                    } else if (c.id == id && c.pressed) {
                        if (!moved && (c.position - start).getDistance() > 12.dp.toPx()) { moved = true; heldAtMove = c.uptimeMillis - t0 >= 450 }
                        c.consume()
                    } else if (!c.pressed && c.previousPressed && c.id == id) {
                        id = null; holdJob?.cancel(); holdJob = null
                        c.consume()
                        val dx = c.position.x - start.x; val dy = c.position.y - start.y
                        val far = with(dens) { 36.dp.toPx() }
                        val ax = abs(dx); val ay = abs(dy)
                        val wasHeld = heldAtMove || (!moved && c.uptimeMillis - t0 >= 450)
                        state.loopHeld = false
                        when {
                            ax > far && ay < ax / 2 && dx > 0 && wasHeld -> state.openClonePicker(where)
                            ax > far && ay < ax / 2 && dx > 0 -> state.loopKeySwipe("right")
                            ax > far && ay < ax / 2 -> state.loopKeySwipe("left")
                            ay > far && ax < ay / 2 && dy < 0 -> state.loopKeySwipe("up")
                            ay > far && ax < ay / 2 -> state.loopKeySwipe("down")
                            !moved && !wasHeld -> onTap()
                            !moved && wasHeld -> state.say("Hold, then swipe right, to clone this loop to another letter.")
                        }
                    }
                }
                if (e.changes.none { it.pressed || it.previousPressed }) { if (id == null) state.loopHeld = false }
            }
        }
    }
}

/**
 * The loop key. [wide]: the strip's version, with the four swipes named on its edges. Its tag stays "loop-open" on the
 * top bar (the tests and the FAQ know it), "loop-key" in the strip.
 */
@Composable
fun LoopKey(state: AppState, modifier: Modifier, wide: Boolean, free: Boolean = !state.locked) {
    val P = state.project
    val bars = (P.pat().len / 16).coerceAtLeast(1)
    val panel = state.look == "panel"
    val lit = state.loopStripOpen || state.pendingSlot >= 0 || state.loopHeld
    val playingBar = if (state.playing && state.heardStep >= 0 && (state.heardPat == P.cur || P.songMode)) state.heardStep / 16 else -1
    val text = when {
        state.countNow > 0 -> "COUNT ${state.countNow}"
        state.pendingSlot >= 0 -> "→ " + Project.LETTERS[state.pendingSlot]
        P.songMode && state.playing -> "SONG ${state.heardSong + 1}"
        else -> if (state.playingLetter() >= 0) Project.LETTERS[state.playingLetter()].toString() else Project.LETTERS[P.cur].toString()
    }
    val amber = if (panel) Hw.Amber else C.Yellow
    Box(
        modifier.height(if (wide) 64.dp else 44.dp)
            .let { if (panel) it.lcd(lit = lit) else it.background(if (lit) C.Card2 else C.Black).border(2.dp, if (state.pendingSlot >= 0) C.Yellow else C.Cream) }
            .loopKeyGestures(state, free, if (wide) "strip" else "top") { if (wide) state.say("Swipe up adds a bar, down drops one, right doubles the loop, left switches Now and Wait bar. Hold, then swipe right, to clone it.") else state.loopStripOpen = !state.loopStripOpen }
            .tagged(if (wide) "loop-key" else "loop-open"),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.padding(horizontal = if (wide) 10.dp else 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (wide) 8.dp else 4.dp)) {
            // the loop as a ring of its bars
            Canvas(Modifier.size(if (wide) 40.dp else 26.dp).tagged("loop-ring")) { loopRing(bars, playingBar, amber, state.loopAtBar) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T(text, size = if (text.length > 2) (if (wide) 15 else 12).sp else (if (wide) 26 else 20).sp, color = amber, lines = 1, family = if (panel) Lcd else Mono, weight = FontWeight.Bold,
                    modifier = Modifier.tagged("position"))
                // MM-P109 (Dec 16): on the top bar the bars alone, so they fit at a size you can read; the ring and the strip show Wait
                T("$bars BAR${if (bars > 1) "S" else ""}" + if (state.loopAtBar && wide) " · WAIT" else "", size = if (wide) 11.sp else 10.sp, color = amber.copy(alpha = .7f), lines = 1,
                    family = if (panel) Lcd else Mono, weight = FontWeight.Bold, modifier = Modifier.tagged("loop-bars"))
            }
        }
        // the strip's key names its swipes on its edges (Tyler: "as long as there's good clarity given to the users")
        if (wide) {
            val dim = amber.copy(alpha = .55f)
            T("+ BAR", size = 9.sp, color = dim, lines = 1, family = Mono, modifier = Modifier.align(Alignment.TopCenter).padding(top = 1.dp))
            T("− BAR", size = 9.sp, color = dim, lines = 1, family = Mono, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp))
            T(if (state.loopAtBar) "NOW" else "WAIT", size = 9.sp, color = dim, lines = 1, family = Mono, modifier = Modifier.align(Alignment.CenterStart).padding(start = 3.dp))
            T("2×", size = 10.sp, color = dim, lines = 1, family = Mono, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp))
        }
        ClonePicker(state, if (wide) "strip" else "top")
    }
}

/** The loop's bars round a ring: each bar an arc, the one playing filled. A notch at the top is where the loop starts. */
private fun DrawScope.loopRing(bars: Int, playing: Int, col: Color, wait: Boolean) {
    val r = size.minDimension / 2f * .82f
    val c = center
    val w = size.minDimension * .16f
    val gap = if (bars > 1) 14f else 0f
    val each = 360f / bars
    for (b in 0 until bars) {
        val startA = -90f + b * each + gap / 2f
        drawArc(col.copy(alpha = if (b == playing) 1f else .35f), startA, each - gap, false, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(w, cap = StrokeCap.Butt))
    }
    // the arrow head where the loop comes round again
    val a = (-90f - 4f) * PI.toFloat() / 180f
    val tip = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
    val head = Path().apply { moveTo(tip.x + w * 1.1f, tip.y - w * .9f); lineTo(tip.x + w * 1.1f, tip.y + w * .9f); lineTo(tip.x - w * .3f, tip.y); close() }
    drawPath(head, col)
    // Wait bar: a small hourglass in the middle; Now: a dot
    if (wait) {
        val h = r * .5f
        val g = Path().apply { moveTo(c.x - h * .5f, c.y - h * .5f); lineTo(c.x + h * .5f, c.y - h * .5f); lineTo(c.x - h * .5f, c.y + h * .5f); lineTo(c.x + h * .5f, c.y + h * .5f); close() }
        drawPath(g, col.copy(alpha = .8f))
    } else drawCircle(col.copy(alpha = .8f), r * .18f, c)
}

/** MM-P39: the clone picker, opened by a hold and a swipe right on the loop key, or by Clone to in the strip. */
@Composable
fun ClonePicker(state: AppState, where: String) {
    val P = state.project
    // one picker at a time: the one under whatever opened it
    DropdownMenu(expanded = state.clonePickerOpen && state.clonePickerAt == where, onDismissRequest = { state.clonePickerOpen = false }, modifier = Modifier.background(C.Ink).border(3.dp, C.Cream).tagged("clone-menu")) {
        T("CLONE LOOP ${Project.LETTERS[P.cur]} TO", size = 11.sp, color = C.Dim, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        for (i in 0 until Project.NSLOTS) if (i != P.cur) DropdownMenuItem(
            text = { T("Loop ${Project.LETTERS[i]}" + if (P.pats.getOrNull(i)?.used() == true) "  (has notes: replaces them)" else "", size = 14.sp, weight = FontWeight.Medium) },
            onClick = { state.clonePickerOpen = false; state.copySlotTo(i) },
            modifier = Modifier.tagged("clone-to-$i"),
        )
    }
}

/** MM-P39: Clone to as a full key in the strip: the sheep over the word. Opens the clone picker. */
@Composable
fun CloneKey(state: AppState) {
    Box {
        Btn("Clone to", { state.openClonePicker("key") }, small = true, tight = true, tag = "loop-clone", icon = "Clone to")
        ClonePicker(state, "key")
    }
}

/** MM-P54: the count-in on the Play key: a small 1 or 2 in its top-left corner while a count-in is set. */
@Composable
fun CountBadge(state: AppState, modifier: Modifier) {
    if (state.countInBars <= 0) return
    Box(modifier.size(15.dp).background(Hw.Amber, androidx.compose.foundation.shape.CircleShape).border(1.dp, C.Ink, androidx.compose.foundation.shape.CircleShape).tagged("count-badge"),
        contentAlignment = Alignment.Center) {
        T("${state.countInBars}", size = 10.sp, color = C.Ink, lines = 1, family = Mono, weight = FontWeight.Bold)
    }
}

/** MM-P54: a message that belongs to the top bar (the count-in), shown just under it, by Play. */
@Composable
fun TopToast(state: AppState, modifier: Modifier) {
    val msg = state.topToast ?: return
    Row(modifier.padding(start = 8.dp, top = 4.dp).background(Family.Transport.color).border(2.dp, C.Ink).clickable { state.topToast = null }.tagged("top-toast").padding(horizontal = 12.dp, vertical = 6.dp)) {
        T(msg, color = ink(Family.Transport.color), size = 13.sp, lines = 2)
    }
}

/**
 * MM-P48 (Dec 9): the tempo readout. Drag sideways and the BPM rolls, one step every 7 dp, like the octopus. Two quick
 * taps start tap tempo: each further tap sets the beat, and it ends 2 seconds after the last tap. One tap opens Tempo +
 * Feel after a short pause (about a third of a second), to tell it from a double tap. With the MIDI map on, a tap aims it.
 */
fun Modifier.tempoKeyGestures(state: AppState, free: Boolean): Modifier = composed {
    val dens = LocalDensity.current
    val scope = rememberCoroutineScope()
    this.pointerInput(free) {
        if (!free) return@pointerInput
        awaitPointerEventScope {
            var id: androidx.compose.ui.input.pointer.PointerId? = null
            var start = Offset.Zero; var lastX = 0f; var dragging = false; var acc = 0f
            var lastUp = 0L
            var tapJob: Job? = null
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Main)
                for (c in e.changes) {
                    if (c.pressed && !c.previousPressed && id == null) {
                        id = c.id; start = c.position; lastX = c.position.x; dragging = false; acc = 0f
                        c.consume()
                        if (state.tapMode) { state.tapTempo(); state.tapModeId++ }
                    } else if (c.id == id && c.pressed) {
                        val step = with(dens) { 7.dp.toPx() }
                        if (!dragging && abs(c.position.x - start.x) > with(dens) { 10.dp.toPx() }) { dragging = true; tapJob?.cancel() }
                        if (dragging) {
                            acc += c.position.x - lastX; lastX = c.position.x
                            while (acc > step) { state.nudgeBpm(1, false); acc -= step }
                            while (acc < -step) { state.nudgeBpm(-1, false); acc += step }
                        }
                        c.consume()
                    } else if (!c.pressed && c.previousPressed && c.id == id) {
                        id = null; c.consume()
                        if (dragging) { state.nudgeBpm(0, true); continue }
                        if (state.tapMode) continue
                        if (state.midiMapOn) { state.midiAim(com.tideclock.messmachine.MidiTarget("tempo", 0)); continue }
                        val now = c.uptimeMillis
                        if (tapJob?.isActive == true && now - lastUp < 330) {
                            tapJob?.cancel(); state.startTapMode()
                        } else {
                            lastUp = now
                            // the test clock does not run delays: open at once there
                            if (UiFlags.testing) state.overlay = com.tideclock.messmachine.Overlay.Tempo
                            else tapJob = scope.launch { delay(330); state.overlay = com.tideclock.messmachine.Overlay.Tempo }
                        }
                    }
                }
            }
        }
    }
}

/** MM-P35 (Dec 9): with the screen cleaned, a thin strip along the bottom: tap it or swipe up from it for the bars. */
@Composable
fun CleanStrip(state: AppState) {
    Box(
        Modifier.fillMaxWidth().height(22.dp).background(if (UiLook.panel) Hw.Plate else C.Ink)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull() ?: continue
                        if (!c.pressed && c.previousPressed) { c.consume(); state.setClean(false) }
                        else if (c.pressed && c.position.y < -8.dp.toPx()) { c.consume(); state.setClean(false) }
                    }
                }
            }
            .tagged("clean-strip"),
        contentAlignment = Alignment.Center,
    ) {
        T("▴ BARS", size = 10.sp, color = C.Dim, lines = 1, family = Mono)
    }
}
