package com.tideclock.messmachine.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.snapOn
import com.tideclock.messmachine.switchSnap
import com.tideclock.messmachine.snapGlideOn
import com.tideclock.messmachine.DOCK_TYPES
import kotlinx.coroutines.launch

/**
 * Build 107: the perform row. The side dock's controls (wheel, filter, Lock, mouth, throws...) in one row that swipes
 * up from the bottom bar, where the thumbs are. Tap or swipe up the handle to open it, swipe down or tap to close.
 * ⋯ picks what lives in it, from the same list the side dock used (Hold and Rec are left out: they are on screen already).
 */
@Composable
fun PerformRow(state: AppState) {
    Column(Modifier.fillMaxWidth().plate(top = true).tagged("performrow")) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 26.dp)
                .pointerInput(state.performOpen) {
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        d.consume()
                        var dy = 0f; var dx = 0f
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == d.id } ?: break
                            dy = c.position.y - d.position.y
                            dx = c.position.x - d.position.x
                            c.consume()
                            if (!c.pressed) break
                        }
                        // MM-P37 (Dec 9): a drag sideways takes the perform row and the bottom rows to that edge
                        if (kotlin.math.abs(dx) > 70.dp.toPx() && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f) { state.pickBarsSide(if (dx < 0) "left" else "right"); return@awaitEachGesture }
                        // a tap flips it; a swipe opens (up) or closes (down)
                        state.switchPerform(if (dy < -12.dp.toPx()) true else if (dy > 12.dp.toPx()) false else !state.performOpen)
                    }
                }
                .tagged("perform-handle"),
            contentAlignment = Alignment.Center,
        ) {
            // MM-P74 F3 (Dec 13): the side arrows are drawn, not typed: the web's Mono font has no ◂ ▸ and showed two empty boxes
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(if (state.performOpen) "▾ PERFORM ROW" else "▴ PERFORM ROW", size = 10.sp, color = C.Dim, family = Mono, spacing = .12.em)
                androidx.compose.foundation.Canvas(Modifier.padding(start = 10.dp).size(18.dp, 8.dp)) {
                    val h = size.height; val w = h * .8f
                    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(w, 0f); lineTo(0f, h / 2); lineTo(w, h); close() }, C.Dim)
                    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(size.width - w, 0f); lineTo(size.width, h / 2); lineTo(size.width - w, h); close() }, C.Dim)
                }
            }
        }
        // an early return inside Column breaks Compose's bookkeeping when the row closes (a crash on switching layouts): wrap instead
        if (state.performOpen) PerformBody(state)
    }
}

/**
 * Nov 22 (second video, Tyler: "turn these on their sides, make this way more dense", and the dot nobody could read):
 * the perform row as one short panel. Its keys share one row; the pitch wheel and the filter lie on their sides under
 * them, with their words beside them. A key's settings are a swipe up on it (or Edit, then the key).
 */
@Composable
private fun PerformBody(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    val items = state.dockItems.toList().filter { it !in com.tideclock.messmachine.PERFORM_SKIP }
    // Fix list E13: the row's picker tray goes with the row
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (SettingsDoor.panel?.key == "perform-pick") SettingsDoor.close(state) } }
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            // Nov 24 (Tyler's video: "repeat and toss can be made a little bit shorter, a little bit smaller"): keys share the
            // row but stop at a key's width, so on a wide screen they do not stretch into long bars
            for (t in items) if (t != "pitch" && t != "filter") Box(Modifier.weight(1f, fill = false).widthIn(max = 104.dp)) { PerformKey(state, t) }
            Spacer(Modifier.weight(.01f))
            // Fix list E13 (MM-P210: no settings in dropdowns): what the row holds opens in the one bottom tray, as switches
            Btn("⋯", { state.openDoorTray("perform-pick", "In the Perform Row", Family.Play) { PerformPickBody(state) } }, small = true, tight = true, tag = "perform-edit",
                enabled = !state.locked, modifier = Modifier.width(44.dp))
        }
        if ("pitch" in items) SidePitch(state)
        if ("filter" in items) SideFilter(state)
    }
}

/** Fix list E13: the Perform Row's keys to show, one switch each, in the door tray (it stays open while you pick). */
@Composable
private fun PerformPickBody(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    Wrap(gap = 6.dp) {
        for ((id, name) in DOCK_TYPES) if (id !in com.tideclock.messmachine.PERFORM_SKIP)
            Btn(name, { state.toggleDockItem(id) }, on = id in state.dockItems, small = true, tag = "perform-pick-$id")
    }
}

/** One key in the perform row: a word and its icon, as wide as its share of the row. */
@Composable
private fun PerformKey(state: AppState, t: String) {
    // Nov 23 (Tyler: "tapping Click isn't working most of the time"): the live settings are not Compose state; reading
    // liveV makes this redraw when one changes (Click toggled, but its key only showed it on the next redraw)
    @Suppress("UNUSED_VARIABLE") val lvBump = state.liveV
    val pad = state.project.sel
    when (t) {
        "lock" -> Column(horizontalAlignment = Alignment.CenterHorizontally) { LockButton(state) }
        "repeat" -> Btn("Repeat", { state.repeatKey.tap() }, small = true, tight = true, on = state.live.nr, onColor = C.Pink, tag = "dock-repeat", icon = "Repeat", modifier = Modifier.fillMaxWidth().repeatKeyGestures(state, "dock-repeat"))
        "throws" -> Btn("Throws", { state.showFx = !state.showFx }, small = true, tight = true, on = state.showFx, onColor = C.Pink, tag = "dock-throws", icon = "FX", modifier = Modifier.fillMaxWidth())
        "mouth" -> Btn(if (state.mouthOn && state.mouthHeard) "Wub" else "Mouth", { state.switchMouth() }, small = true, tight = true, on = state.mouthOn, onColor = C.Pink, tag = "dock-mouth", icon = "Mouth", modifier = Modifier.fillMaxWidth())
        "xy" -> Btn(state.xyOf(pad).name.take(7), { if (state.project.kit[pad].isNotEmpty()) state.cycleXy(pad) }, small = true, tight = true, tag = "dock-xy", icon = "XY square", modifier = Modifier.fillMaxWidth())
        "desk" -> Btn(state.desks.getOrNull(state.deskIdx)?.name?.take(7) ?: "Desk", { state.nextDesk() }, small = true, tight = true, tag = "dock-desk", icon = "Desk", modifier = Modifier.fillMaxWidth())
        "stutter", "echo" -> FxButton(state, t, if (t == "echo") "ECHO" else "STUT", Modifier.fillMaxWidth().tagged("dock-$t"), if (t == "echo") C.Teal else C.Pink, height = 46.dp)
        else -> {}
    }
}

/**
 * A readout beside a sideways slider that is a key itself (the wheel's range, the filter's target): 34 dp tall.
 * MM-P209 (Dec 23): no longer a bare word; a small LCD readout in its bezel, so it reads as a thing you can press.
 * MM-P210: a hold opens its slider's settings (the wheel's or the filter's tray).
 */
@Composable
private fun SideWord(text: String, color: androidx.compose.ui.graphics.Color, tag: String, onClick: () -> Unit) {
    // MM-P229 (Dec 23): 44 dp each way
    LcdKey(text, color, tag, Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp), onClick)
}

/** A slider lying on its side: drag along it. From the middle out when [centred] (the pitch wheel), else from the left. */
@Composable
private fun SideSlider(value: Float, color: androidx.compose.ui.graphics.Color, tag: String, label: String, modifier: Modifier, centred: Boolean = false, onChange: (Float?, Boolean) -> Unit) {
    Box(modifier.height(36.dp), contentAlignment = Alignment.CenterStart) {
        Canvas(
            Modifier.fillMaxSize().background(C.Well).tagged(tag)
                .pointerInput(tag) {
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).let { if (centred) it * 2f - 1f else it }
                        d.consume()
                        onChange(at(d.position.x), true)
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == d.id } ?: break
                            if (!c.pressed) { c.consume(); break }
                            onChange(at(c.position.x), true)
                            c.consume()
                        }
                        onChange(null, false)
                    }
                },
        ) {
            if (centred) {
                val mid = size.width / 2
                drawLine(C.Dim, Offset(mid, 0f), Offset(mid, size.height), strokeWidth = 2.dp.toPx())
                val x = mid + value * mid
                drawRect(color.copy(alpha = .85f), topLeft = Offset(minOf(x, mid), 0f), size = Size(kotlin.math.abs(x - mid), size.height))
                drawRect(C.Cream, topLeft = Offset(x - 5.dp.toPx(), 2f), size = Size(10.dp.toPx(), size.height - 4f))
            } else drawRect(color.copy(alpha = .85f), size = Size(size.width * value, size.height))
            drawRect(C.Cream, style = Stroke(2.dp.toPx()))
        }
        T(label, size = 10.sp, color = C.Cream.copy(alpha = .7f), family = Mono, lines = 1, modifier = Modifier.padding(start = 8.dp))
    }
}

/** The pitch wheel on its side: bends the picked pad (or all) while held; Spring goes home, Stay keeps the note. */
@Composable
private fun SidePitch(state: AppState) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        SideSlider(state.wheelAt, C.Yellow, "dock-pitch", "BEND", Modifier.weight(1f), centred = true) { v, on ->
            if (v != null) state.pitchWheel(v, true, snap = true) else if (!on) state.pitchWheel(state.wheelAt, false)
        }
        SideWord("±${state.wheelRange}", C.Yellow, "dock-pitch-range") { state.cycleWheelRange() }
        // MM-P157: Snap beside the range: lit, the bend lands on notes of the key while you hold it
        SnapKey(state.snapOn(1), "dock-pitch-snap", Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp), glide = state.snapGlideOn()) { state.switchSnap(1) }
        SideIconWord(if (state.wheelAll) "All pads" else "One pad", if (state.wheelAll) "All" else "Pad", "dock-pitch-what") { state.switchWheelAll() }
        SideIconWord(if (state.wheelStay) "Stay" else "Spring", if (state.wheelStay) "Stay" else "Spring", "dock-pitch-stay") { state.switchWheelStay() }
    }
}

/** Cut and resonance side by side on their sides, then what they filter and Stay or Spring. */
@Composable
private fun SideFilter(state: AppState) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SideSlider(state.dockCut, C.Teal, "dock-cut", "CUT", Modifier.weight(1f)) { v, on -> if (on) state.midiAim(com.tideclock.messmachine.MidiTarget("dock", 0, 0, "cut")); if (v != null) state.dockCut = v; state.dockFilter(on) }
        SideSlider(state.dockRes, C.Pink, "dock-res", "RES", Modifier.weight(1f)) { v, on -> if (on) state.midiAim(com.tideclock.messmachine.MidiTarget("dock", 0, 0, "res")); if (v != null) state.dockRes = v; state.dockFilter(on) }
        SideWord(if (state.dockTarget < 0) "MIX" else "P${state.dockTarget + 1}", C.Yellow, "dock-target") { state.cycleDockTarget() }
        SideIconWord(if (state.dockStay) "Stay" else "Spring", if (state.dockStay) "Stay" else "Spring", "dock-stay") { state.dockStay = !state.dockStay; if (!state.dockStay) state.dockFilter(false) }
    }
}

/** MM-P132: the size the sidebar's pictures ask for (whole pixels may take them a little up or down). */
internal val SIDE_ICON_KEY = 40.dp
internal val SIDE_ICON_WORD = 34.dp

/**
 * MM-P88: a picture key beside a sideways slider (Pad/All, Spring/Stay), 34 dp tall. MM-P132 (Dec 19, Tyler: "bring
 * these sizes back up"): the picture asks for the key's whole height (it was 24 dp, which the whole-pixel snap took
 * down to 15 dp on his phone).
 */
@Composable
private fun SideIconWord(icon: String, word: String, tag: String, onClick: () -> Unit) {
    // MM-P229 (Dec 23): a 44 dp touch box (the picture stays 34)
    Box(Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp).clickable { onClick() }.tagged(tag).padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
        Icons.named(icon)?.let { InlayIcon(it, SIDE_ICON_WORD, true, word) }
    }
}

/**
 * MM-P88 (Tyler: "I would do like the vials like we have for everything"): a glass tube with a metal cap, the liquid
 * from the bottom, or from the middle out for the pitch wheel (centred, value -1..1).
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.glassTube(value: Float, color: androidx.compose.ui.graphics.Color, centred: Boolean) {
    val w = size.width; val capH = 8.dp.toPx(); val r = w / 2
    drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Hw.MetalHi, Hw.Metal, Hw.MetalLow)), topLeft = Offset(-1f, 0f), size = Size(w + 2f, capH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
    val tube = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, capH, w, size.height, topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(3f), topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(3f),
            bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(r), bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(r)))
    }
    drawPath(tube, androidx.compose.ui.graphics.Color(0xFF0D0B0A).copy(alpha = .85f))
    val top = capH + 2f; val h = size.height - top - 2f
    clipPath(tube) {
        val brush = androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(color.copy(alpha = .75f), color, color.copy(alpha = .6f)), startX = 0f, endX = w)
        if (centred) {
            val mid = top + h / 2; val y = mid - value.coerceIn(-1f, 1f) * h / 2
            drawRect(brush, topLeft = Offset(0f, minOf(y, mid)), size = Size(w, kotlin.math.abs(y - mid)))
            drawLine(androidx.compose.ui.graphics.Color.White.copy(alpha = .6f), Offset(2f, y), Offset(w - 2f, y), 3f)
            drawLine(Hw.Engrave.copy(alpha = .6f), Offset(0f, mid), Offset(w, mid), 1.5f)
        } else {
            val y = top + h * (1f - value.coerceIn(0f, 1f))
            drawRect(brush, topLeft = Offset(0f, y), size = Size(w, size.height - y))
            drawLine(androidx.compose.ui.graphics.Color.White.copy(alpha = .55f), Offset(2f, y + 1f), Offset(w - 2f, y + 1f), 2f)
        }
    }
    for (i in 1..4) { val y = top + h * (1f - i / 5f); drawLine(Hw.Engrave.copy(alpha = .3f), Offset(2f, y), Offset(w * .3f, y), 1f) }
    drawPath(tube, Hw.Engrave.copy(alpha = .55f), style = Stroke(1.5.dp.toPx()))
    drawLine(androidx.compose.ui.graphics.Color.White.copy(alpha = .22f), Offset(w * .72f, top + 4f), Offset(w * .72f, size.height - r), 2.5f)
}

/**
 * The side dock: a slim column on the left edge of every page with the controls you want while
 * playing. Folds to a thin tab. ⋯ picks what sits on it.
 */
@Composable
fun Dock(state: AppState) {
    if (!state.dockOpen) {
        // folded (the default): a thin edge strip; tap it or swipe right from it to open the dock
        Box(
            Modifier.width(14.dp).fillMaxHeight().background(C.Ink)
                .drawBehind { drawLine(C.Pink, Offset(size.width, 0f), Offset(size.width, size.height), strokeWidth = 2.dp.toPx()) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        d.consume()
                        var dx = 0f
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == d.id } ?: break
                            dx = c.position.x - d.position.x
                            c.consume()
                            if (!c.pressed) break
                            if (dx > 24.dp.toPx()) break
                        }
                        state.switchDockOpen(true)
                    }
                }
                .tagged("dock-open"),
            contentAlignment = Alignment.Center,
        ) { T("›", size = 14.sp, color = C.Pink, weight = FontWeight.Bold) }
        return
    }
    Column(
        Modifier.width(62.dp).fillMaxHeight().background(C.Ink).drawBehind {
            drawLine(C.Pink, Offset(size.width, 0f), Offset(size.width, size.height), strokeWidth = 3.dp.toPx())
        }.verticalScroll(rememberScrollState()).padding(start = 5.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).tagged("dock"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // MM-P5 (Dec 7): in the Side layout Repeat is on the bottom bar, so the side row and its picker leave it out
        // (a saved row that has it keeps it for Classic, where this dock is the only Repeat besides the tray)
        val sideSkip = if (state.layout == "side") setOf("repeat") else emptySet()
        for (t in state.dockItems.toList()) if (t !in sideSkip) DockItem(state, t)
        var pick by remember { mutableStateOf(false) }
        Box {
            DockBtn("⋯", { pick = true }, tag = "dock-edit", enabled = !state.locked)
            DropdownMenu(expanded = pick, onDismissRequest = { pick = false }, modifier = Modifier.background(C.Ink)) {
                T("ON THE DOCK", size = 11.sp, color = C.Yellow, spacing = .08.em, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                for ((id, name) in DOCK_TYPES) if (id !in sideSkip) {
                    DropdownMenuItem(
                        text = { T((if (id in state.dockItems) "✓ " else "    ") + name, size = 14.sp, weight = FontWeight.Medium) },
                        onClick = { state.toggleDockItem(id) },
                        modifier = Modifier.tagged("dock-pick-$id"),
                    )
                }
                DropdownMenuItem(
                    text = { T((if (state.lockPin) "✓ " else "    ") + "Lock pins the screen", size = 14.sp, weight = FontWeight.Medium) },
                    onClick = { state.switchLockPin(!state.lockPin) },
                )
            }
        }
        DockBtn("◀", { state.switchDockOpen(false) }, tag = "dock-fold", enabled = !state.locked)
    }
}

@Composable
private fun DockBtn(label: String, onClick: () -> Unit, tag: String, on: Boolean? = null, color: androidx.compose.ui.graphics.Color = C.Ink, onColor: androidx.compose.ui.graphics.Color = C.Yellow, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Btn(label, onClick, modifier = modifier.fillMaxWidth(), small = true, on = on, color = color, onColor = onColor, enabled = enabled, tag = tag)
}

/**
 * A small word under a dock button that is a button itself (Repeat's rate, Hold's count, the filter's target):
 * the dock's whole width and 32 dp tall. As bare text they were about 24 by 13 dp, too small to hit while playing.
 */
@Composable
private fun DockWord(text: String, color: androidx.compose.ui.graphics.Color, tag: String, onClick: () -> Unit) {
    // MM-P209 (Dec 23): a small LCD readout, not a bare word (a bare word is never a button)
    LcdKey(text, color, tag, Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(top = 2.dp), onClick)
}

@Composable
private fun DockItem(state: AppState, t: String) {
    // Repeat and Rec live outside the mess: read their change counter so the dock lights up with them (note #7)
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    when (t) {
        "lock" -> LockButton(state)
        // review fix (Dec 19): on the Face, Hold is both silver fillings
        "hold" -> if (state.tab == com.tideclock.messmachine.Tab.Pads && state.face.on) Btn("Teeth", { state.face.holdTeeth() }, modifier = Modifier.fillMaxWidth(), small = true, tight = true, on = state.face.teethHeld, icon = "Hold", tag = "dock-hold")
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // MM-P88 (Tyler's go, Dec 16): the hold count on the key itself. MM-P131 (Dec 19): its picture is an open hand, palm up, holding a note
            Btn(if (state.holdCount == 0) "Last" else if (state.holdOn) "${state.latched.size}/${state.holdCount}" else "${state.holdCount}", { state.switchHold() }, modifier = Modifier.fillMaxWidth(), small = true, tight = true, on = state.holdOn, icon = "Hold", tag = "dock-hold")
            DockWord("COUNT", C.Dim, "dock-hold-n") {
                state.changeHoldCount(if (state.holdCount >= 8) 0 else state.holdCount + 1)
            }
        }
        "filter" -> DockFilter(state)
        "repeat" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Repeat's one home: tap RPT to turn it on, tap the rate under it for 1/8, 1/16, 1/32 or an arp
            var rates by remember { mutableStateOf(false) }
            var pats by remember { mutableStateOf(false) }
            DockBtn("RPT", { state.repeatKey.tap() }, tag = "dock-repeat", on = state.live.nr, onColor = C.Pink, modifier = Modifier.repeatKeyGestures(state, "dock-repeat"))
            // two words under RPT: the rate (how fast) and the pattern (up, down, gallop...), each its own menu
            Box {
                DockWord(rateName(state.live.nrRate) + styleShort(state.live.nrStyle), if (state.live.nr) C.Pink else C.Dim, "dock-rate") { rates = true }
                RepeatMenu(state, rates, "rate") { rates = false }
            }
            Box {
                DockWord(repeatPatternWord(state), if (state.live.nr && (state.live.arp != "rep" || state.live.nrPat.isNotEmpty())) C.Teal else C.Dim, "dock-pattern") { pats = true }
                RepeatMenu(state, pats, "pattern") { pats = false }
            }
        }
        "rec" -> { val pulse = beatPulse(state); Btn("Rec", { state.setLive { rec = !rec } }, modifier = Modifier.fillMaxWidth().recGlow(state, pulse), small = true, tight = true, on = state.live.rec, onColor = C.Riot, icon = "Rec", tag = "dock-rec") }
        "beat" -> BeatLight(state, beatPulse(state))
        "stutter", "echo" -> FxButton(state, t, if (t == "echo") "ECHO" else "STUT", Modifier.fillMaxWidth().tagged("dock-$t"), if (t == "echo") C.Teal else C.Pink, height = 46.dp)
        "desk" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DockBtn("DSK", { state.nextDesk() }, tag = "dock-desk", onColor = C.Teal)
            T(state.desks.getOrNull(state.deskIdx)?.name?.uppercase()?.take(6) ?: "", size = 9.sp, color = C.Teal, family = Mono, modifier = Modifier.padding(top = 3.dp))
        }
        "mouth" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // mouth control: tap to listen; the word under it opens its settings
            Btn("Mouth", { state.switchMouth() }, modifier = Modifier.fillMaxWidth(), small = true, tight = true, on = state.mouthOn, onColor = C.Pink, icon = "Mouth", tag = "dock-mouth")
            DockWord(if (state.mouthOn && state.mouthHeard) "WUB" else "SET", if (state.mouthOn) C.Pink else C.Dim, "dock-mouth-set") { state.overlay = com.tideclock.messmachine.Overlay.Mouth }
        }
        "pitch" -> PitchWheel(state)
        // build 107: the perform effects panel (stutter, echo throw, tape stop...) moved here from the bottom bar's FX
        "throws" -> DockBtn("THROWS", { state.showFx = !state.showFx }, tag = "dock-throws", on = state.showFx, onColor = C.Pink)
        "xy" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val pad = state.project.sel
            DockBtn("XY", { if (state.project.kit[pad].isNotEmpty()) state.cycleXy(pad) }, tag = "dock-xy", onColor = C.Pink)
            T(state.xyOf(pad).name.uppercase().take(6), size = 9.sp, color = C.Yellow, family = Mono, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

/** Lock: tap to lock the page, hold to lock on the pads; when locked, hold for a second to unlock, with a ring that fills. */
@Composable
private fun LockButton(state: AppState) {
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val locked = state.locked
    Box(
        Modifier
            .fillMaxWidth()
            // MM-P132: a little taller, so the padlock can fill it
            .height(52.dp)
            .sticker(if (locked) C.Card2 else C.Ink, shadow = if (locked) 0.dp else 3.dp, border = 2.5.dp, shadowColor = Family.Tools.color)
            .tagged("dock-lock")
            .pointerInput(locked) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    if (!locked) {
                        // tap: lock this page; hold (Nov 29): jump to the pads, then lock there
                        var held = true
                        val up = withTimeoutOrNull(600) { waitForUpOrCancellation().also { held = false } }
                        if (up != null) state.lock() else if (held) { state.lockToPads(); waitForUpOrCancellation() }
                    } else {
                        scope.launch { fill.snapTo(0f); fill.animateTo(1f, tween(1000, easing = LinearEasing)) }
                        val up = withTimeoutOrNull(1000) { waitForUpOrCancellation() }
                        if (up == null) { state.unlock(); waitForUpOrCancellation() }
                        scope.launch { fill.snapTo(0f) }
                    }
                }
            }
            .drawBehind {
                val v = fill.value
                if (v > 0f) drawArc(C.Yellow, -90f, 360f * v, false, topLeft = Offset(6f, 6f), size = Size(size.width - 12f, size.height - 12f), style = Stroke(5.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        // MM-P88: the padlock icons, open or shut, like every other key
        Icons.named(if (locked) "Lock shut" else "Lock")?.let { InlayIcon(it, SIDE_ICON_KEY, locked, if (locked) "Locked" else "Lock") }
    }
    if (locked) T("HOLD", size = 9.sp, color = C.Pink, family = Mono)
}

/**
 * The pitch wheel (build 85, note #16): an upright strip that bends the picked pad (or every pad) up or down and
 * springs back to the middle when you let go. With Rec on while the loop plays, the bend records like XY pitch.
 * The words under it pick the range (2, 7 or 12 semitones) and what it bends.
 */
@Composable
private fun PitchWheel(state: AppState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val v = state.wheelAt
        Canvas(
            Modifier
                .size(width = 26.dp, height = 130.dp)
                .tagged("dock-pitch")
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        fun at(y: Float) = (1f - 2f * y / size.height).coerceIn(-1f, 1f)
                        d.consume()
                        state.pitchWheel(at(d.position.y), true, snap = true)
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == d.id } ?: break
                            if (!c.pressed) { c.consume(); break }
                            state.pitchWheel(at(c.position.y), true, snap = true)
                            c.consume()
                        }
                        // Spring goes home; Stay settles on the nearest note in the key from where you let go
                        state.pitchWheel(state.wheelAt, false)
                    }
                },
        ) {
            glassTube(v, C.Yellow, centred = true)
        }
        DockWord("±${state.wheelRange}", C.Yellow, "dock-pitch-range") { state.cycleWheelRange() }
        SnapKey(state.snapOn(1), "dock-pitch-snap", Modifier.fillMaxWidth().heightIn(min = 32.dp), glide = state.snapGlideOn()) { state.switchSnap(1) }
        // MM-P88: one icon key each, the same under the wheel and under the filter
        SideIconKey(if (state.wheelAll) "All pads" else "One pad", if (state.wheelAll) "All" else "Pad", "dock-pitch-what") { state.switchWheelAll() }
        SideIconKey(if (state.wheelStay) "Stay" else "Spring", if (state.wheelStay) "Stay" else "Spring", "dock-pitch-stay") { state.switchWheelStay() }
    }
}

/** Two upright sliders: cutoff (top is open) and resonance (top is most). They spring back unless Stay. */
@Composable
private fun DockFilter(state: AppState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UpSlider(state.dockCut, C.Teal, "dock-cut") { v, on -> if (on) state.midiAim(com.tideclock.messmachine.MidiTarget("dock", 0, 0, "cut")); if (v != null) state.dockCut = v; state.dockFilter(on) }
            UpSlider(state.dockRes, C.Pink, "dock-res") { v, on -> if (on) state.midiAim(com.tideclock.messmachine.MidiTarget("dock", 0, 0, "res")); if (v != null) state.dockRes = v; state.dockFilter(on) }
        }
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T("C", size = 9.sp, color = C.Teal, family = Mono)
            T("R", size = 9.sp, color = C.Pink, family = Mono)
        }
        DockWord(if (state.dockTarget < 0) "MIX" else "P${state.dockTarget + 1}", C.Yellow, "dock-target") { state.cycleDockTarget() }
        SideIconKey(if (state.dockStay) "Stay" else "Spring", if (state.dockStay) "Stay" else "Spring", "dock-stay") { state.dockStay = !state.dockStay; if (!state.dockStay) state.dockFilter(false) }
    }
}

/**
 * MM-P88: a dock-wide picture key with its word under it (the wheel's and filter's Pad/All and Spring/Stay). MM-P132:
 * the picture fills the dock's width (49 dp inside its padding) again; the word under it stays small.
 */
@Composable
private fun SideIconKey(icon: String, word: String, tag: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { onClick() }.tagged(tag).padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icons.named(icon)?.let { InlayIcon(it, SIDE_ICON_KEY, true, word) }
        T(word.uppercase(), size = 9.sp, color = C.Dim, family = Stencil, lines = 1)
    }
}

@Composable
private fun UpSlider(value: Float, color: androidx.compose.ui.graphics.Color, tag: String, onChange: (Float?, Boolean) -> Unit) {
    Canvas(
        Modifier
            .size(width = 20.dp, height = 150.dp)
            .tagged(tag)
            .pointerInput(tag) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    fun at(y: Float) = (1f - y / size.height).coerceIn(0f, 1f)
                    d.consume()
                    onChange(at(d.position.y), true)
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) { c.consume(); break }
                        onChange(at(c.position.y), true)
                        c.consume()
                    }
                    onChange(null, false)
                }
            },
    ) {
        glassTube(value, color, centred = false)
    }
}

/**
 * Repeat's settings as one small panel: three rows of choices (how often, what it plays, how the repeats
 * sound) in place of a list of eleven rows. Picking one closes it, as before.
 */
@Composable
private fun RepeatMenu(state: AppState, open: Boolean, part: String = "rate", onClose: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    DropdownMenu(expanded = open, onDismissRequest = onClose, modifier = Modifier.background(C.Ink)) {
        Column(Modifier.width(268.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
          // Nov 21 note: how fast (the rate) and what pattern are two separate controls, each with its own menu
          if (part == "pattern") {
            T("REPEAT PATTERN", size = 12.sp, color = C.Yellow, lines = 1, spacing = .06.em, modifier = Modifier.padding(bottom = 8.dp))
            T("PLAYS", size = 10.sp, color = C.Dim, spacing = .12.em, modifier = Modifier.padding(bottom = 4.dp))
            Wrap(Modifier.padding(bottom = 10.dp).testTag("arp-chips"), gap = 6.dp) {
                for ((a, n) in listOf("rep" to "Repeat", "up" to "Up", "down" to "Down", "updown" to "Up-down", "rand" to "Random")) {
                    Btn(n, { onClose(); if (a == "rep" || !state.huntLocked(com.tideclock.messmachine.engine.Hunt.Gate.ARP)) state.setLive { arp = a; if (a != "rep") nr = true } }, on = state.live.arp == a, onColor = C.Teal, small = true, tag = "rate-a$a")
                }
            }
            RepeatPatternPicker(state)
          } else {
            T("REPEAT RATE", size = 12.sp, color = C.Yellow, lines = 1, spacing = .06.em, modifier = Modifier.padding(bottom = 8.dp))
            T("EVERY", size = 10.sp, color = C.Dim, spacing = .12.em, modifier = Modifier.padding(bottom = 4.dp))
            Wrap(Modifier.padding(bottom = 10.dp).testTag("rate-chips"), gap = 6.dp) {
                val (rb, rm) = repeatParts(state.live.nrRate)
                for ((r, n, tag) in listOf(Triple(4.0, "1/4", "rate-r4"), Triple(2.0, "1/8", "rate-r2"), Triple(1.0, "1/16", "rate-r1"), Triple(.5, "1/32", "rate-r.5"))) {
                    Btn(n, { onClose(); state.setLive { nrRate = r * rm } }, on = rb == r, onColor = C.Pink, small = true, tag = tag)
                }
            }
            // straight, triplet or dotted (note #18): the same note, a different feel
            Wrap(Modifier.padding(bottom = 10.dp).testTag("feel-chips"), gap = 6.dp) {
                val (rb, rm) = repeatParts(state.live.nrRate)
                for ((m, n, tag) in listOf(Triple(1.0, "Straight", "feel-straight"), Triple(2.0 / 3, "Triplet", "feel-trip"), Triple(1.5, "Dotted", "feel-dot"))) {
                    Btn(n, { onClose(); state.setLive { nrRate = rb * m } }, on = kotlin.math.abs(rm - m) < 1e-6, onColor = C.Yellow, small = true, tag = tag)
                }
            }
            T("EACH REPEAT", size = 10.sp, color = C.Dim, spacing = .12.em, modifier = Modifier.padding(bottom = 4.dp))
            Wrap(Modifier.padding(bottom = 6.dp).testTag("style-chips"), gap = 6.dp) {
                for ((st, n) in listOf("cut" to "Cut", "ring" to "Ring", "flow" to "Flow")) {
                    Btn(n, { onClose(); state.setLive { nrStyle = st } }, on = state.live.nrStyle == st, onColor = C.Yellow, small = true, tag = "rate-s$st")
                }
            }
          }
        }
    }
}

/** The pattern word under RPT: the arp order, or the rest pattern's name, or EVEN when it is plain repeats. */
fun repeatPatternWord(state: AppState): String = when {
    state.live.arp != "rep" -> arpShort(state.live.arp)
    state.live.nrPat.isNotEmpty() -> (REPEAT_PATTERNS.firstOrNull { it.first == state.live.nrPat }?.second ?: "pattern").uppercase().take(7)
    else -> "EVEN"
}

/** Ready patterns for Repeat: x plays, . rests. */
val REPEAT_PATTERNS = listOf(
    "" to "Every one", "xx." to "2 on, 1 off", "x." to "On, off", "xxx." to "3 on, 1 off",
    "x.." to "1 on, 2 off", "x.xx" to "Gallop", "x..x..x." to "Tresillo", "x..x..x...x.x..." to "Clave",
)

/**
 * Repeat's pattern: which repeats play and which rest, so Repeat (and anything Hold keeps going) can go
 * hit, hit, skip. Tap a step in the strip to flip it; that makes it your own pattern, kept for next time.
 */
@Composable
fun RepeatPatternPicker(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    val cur = state.live.nrPat
    T("PATTERN", size = 10.sp, color = C.Dim, spacing = .12.em, modifier = Modifier.padding(bottom = 4.dp))
    Wrap(Modifier.padding(bottom = 8.dp).testTag("pattern-chips"), gap = 6.dp) {
        for ((pt, n) in REPEAT_PATTERNS) {
            val code = pt.replace('.', 'o').ifEmpty { "all" }
            Btn(n, { state.setRepeatPattern(pt) }, on = cur == pt, onColor = C.Teal, small = true, tag = "pat-$code")
        }
        if (REPEAT_PATTERNS.none { it.first == state.ownPattern }) Btn("Mine", { state.setRepeatPattern(state.ownPattern) }, on = cur == state.ownPattern, onColor = C.Teal, small = true, tag = "pat-mine")
    }
    // the strip shows the pattern playing (or yours, when every repeat plays); tap a step to flip it
    val shown = cur.ifEmpty { state.ownPattern }
    Canvas(
        Modifier.fillMaxWidth().height(30.dp).background(C.Well).tagged("pattern-strip")
            .pointerInput(shown) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    d.consume()
                    val i = (d.position.x / (size.width / shown.length.toFloat())).toInt().coerceIn(0, shown.length - 1)
                    val flipped = shown.toCharArray().also { it[i] = if (it[i] == 'x') '.' else 'x' }.concatToString()
                    state.editOwnPattern(flipped)
                }
            },
    ) {
        val w = size.width / shown.length
        for ((i, ch) in shown.withIndex()) {
            val on = ch == 'x'
            val c = if (cur.isEmpty()) C.Dim else if (on) C.Teal else C.Card2
            drawRect(c, topLeft = Offset(i * w + 2f, if (on) 3f else size.height * .55f), size = Size(w - 4f, if (on) size.height - 6f else size.height * .45f - 3f))
        }
    }
    Row(Modifier.padding(top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Btn("−", { state.editOwnPattern(shown.dropLast(1)) }, small = true, enabled = shown.length > 2, tag = "pat-shorter")
        T("${shown.length} STEPS", size = 10.sp, color = C.Dim, family = Mono)
        Btn("+", { state.editOwnPattern(shown + "x") }, small = true, enabled = shown.length < 16, tag = "pat-longer")
    }
}


/** The dock filter's settings in the tray: what it filters, and Stay or Spring. */
@Composable
fun DockFilterTray(state: AppState) {
    Wrap(gap = 6.dp) {
        Btn(if (state.dockTarget < 0) "Filters the mix" else "Filters pad ${state.dockTarget + 1}", { state.cycleDockTarget() }, small = true, tag = "tray-dock-target")
        Btn(if (state.dockStay) "Stay" else "Spring", { state.dockStay = !state.dockStay; if (!state.dockStay) state.dockFilter(false) }, on = state.dockStay, onColor = C.Teal, small = true, tag = "tray-dock-stay")
    }
}
