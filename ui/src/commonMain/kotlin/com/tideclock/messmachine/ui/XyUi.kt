package com.tideclock.messmachine.ui

import com.tideclock.messmachine.platform.fmt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.FX_NAMES
import com.tideclock.messmachine.XY_TARGETS
import com.tideclock.messmachine.XyDir
import com.tideclock.messmachine.XySetup
import com.tideclock.messmachine.xyTarget
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/* ================= perform effects you can play, slide and edit ================= */

/**
 * One perform effect: hold it (or tap, if it stays on), slide along it to set how much, tap ✎ in the
 * corner for its settings. A bar along the bottom shows the amount; a tag shows where it acts.
 */
@Composable
fun FxButton(state: AppState, id: String, label: String, modifier: Modifier, color: Color, height: Dp = 58.dp) {
    var held by remember { mutableStateOf(false) }
    val s = state.fxSet(id)
    val lit = held || id in state.fxOn
    val amt = state.fxLive[id] ?: s.amount
    Box(
        modifier
            .height(height)
            .padding(end = 4.dp, bottom = 4.dp)
            .sticker(if (lit) color else C.Ink, shadow = if (lit) 0.dp else 4.dp, shadowColor = color)
            .pointerInput(id) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    // the ✎ corner is for settings, not for playing
                    if (d.position.x > size.width - 26.dp.toPx() && d.position.y < 26.dp.toPx()) return@awaitEachGesture
                    d.consume()
                    held = true
                    val slider = state.fxSet(id).behave == "slider"
                    if (slider) state.fxPress(id, true, (d.position.x / size.width).coerceIn(0f, 1f)) else state.fxPress(id, true)
                    var slid = false
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) { c.consume(); break }
                        if (abs(c.position.x - d.position.x) > 12.dp.toPx()) slid = true
                        if (slid || slider) state.fxSlide(id, (c.position.x / size.width).coerceIn(0f, 1f))
                        c.consume()
                    }
                    held = false
                    if (!slider) state.fxPress(id, false)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(amt.coerceIn(0.02f, 1f)).height(4.dp).background(if (lit) C.Ink.copy(alpha = .5f) else color.copy(alpha = .8f)))
        // a long name (Echo throw) a size smaller, so it is not cut off in a three-across row on a narrow phone
        T(label.uppercase(), size = if (label.length >= 10) 10.5.sp else 12.sp, color = if (lit) ink(color) else C.Cream, lines = 1, spacing = .06.em)
        if (s.target >= 0 || s.behave != "held") {
            T((if (s.target >= 0) state.fxTargetName(s.target).replace("Pad ", "P").replace("Bus ", "B") else "") + (if (s.behave == "stays") " ●" else if (s.behave == "slider") " ═" else ""),
                size = 9.sp, color = if (lit) C.Ink else C.Yellow, family = Mono, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 6.dp))
        }
        Box(Modifier.align(Alignment.TopEnd).size(24.dp).clickable { state.fxEditing = if (state.fxEditing == id) null else id }.tagged("fxedit-$id"), contentAlignment = Alignment.Center) {
            T("✎", size = 11.sp, color = if (lit) C.Ink else C.Dim)
        }
    }
}

/**
 * A throw in the panel Look (Nov 21 video): a vial like the FX vials. Where your finger lands sets how much (low is a
 * touch, the top is all of it) and sliding up and down while you hold changes it. Its name under it opens its settings.
 */
@Composable
fun ThrowVial(state: AppState, id: String, label: String, color: Color, modifier: Modifier = Modifier) {
    val s = state.fxSet(id)
    var held by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf(0f) }
    // MM-P190: one pick per touch while picking throws for the desk
    val pickTouch = remember { booleanArrayOf(false) }
    val lit = held || id in state.fxOn
    val shown = if (held) level else if (id in state.fxOn) (state.fxLive[id] ?: s.amount) else 0f
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // Nov 22: the throw's icon over its vial
        Icons.named(label)?.let { InlayIcon(it, 30.dp * UiLook.big, lit, label, Modifier.padding(bottom = 4.dp)) }
        Vial(shown, color, true, "fx-$id", height = 140.dp, label = if (id == "stutter" && held) state.stutterName(level) else label.uppercase()) { pos, on ->
            // Dec 16 (MM-P89): in Edit, a touch opens this throw's settings and plays nothing
            // Dec 16 (critical review CR-8): Edit is one touch: it opens this throw's settings and turns itself off, and a
            // throw already held when Edit went on still lets go
            if (state.throwEdit && !held) { if (on) { state.fxEditing = id; state.throwEdit = false }; return@Vial }
            // MM-P190: while picking throws for the desk, a touch picks this one or lets it go, and plays nothing
            if (state.throwSmash.picking && !held) { if (on && !pickTouch[0]) { pickTouch[0] = true; state.throwSmash.pick(id) } else if (!on) pickTouch[0] = false; return@Vial }
            val amt = pos.coerceIn(.05f, 1f)
            if (on && !held) {
                held = true; level = amt
                if (id == "stutter") state.fxLive[id] = amt  // the vial's height is the stutter's rate (Nov 24)
                state.fxPress(id, true, amt)
                if (s.behave != "stays") state.fxLive[id] = amt
            } else if (on) {
                level = amt
                if (s.behave != "stays" || id in state.fxOn) state.fxSlide(id, amt)
            } else {
                held = false
                if (s.behave == "held") state.fxPress(id, false)
            }
        }
        // Dec 16 (MM-P89, Tyler: "this is confusing having the edit behind a little hold button"): the lamp, and a pin
        // under it: pinned, the throw stays on after you let go; unpinned, it plays while held. Editing is the panel's Edit key.
        val pinned = s.behave != "held"
        // Fix list E2 (MM-P229): the lamp and pin are one touch box as wide as the throw's column and 44 real dp tall
        Column(Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 44.rdp).clickable { state.changeFx(id, s.copy(behave = if (pinned) "held" else "stays")) }.tagged("fxpin-$id").padding(horizontal = 2.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Canvas(Modifier.size(12.dp)) {
                val r = size.minDimension / 2
                drawCircle(Color.Black.copy(alpha = .6f), r, center)
                if (lit) drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(color.copy(alpha = .6f), Color.Transparent), center, r * 2.4f), r * 2.4f, center)
                drawCircle(if (lit) color else Color(0xFF3A3530), r * .7f, center)
            }
            Icons.named("Pin")?.let { InlayIcon(it, 22.dp, pinned, if (pinned) "Pinned" else "Pin", Modifier.padding(top = 3.dp)) }
        }
    }
}

/** Settings for the effect being edited: amount, how it behaves, where it acts, and the gate's length. */
@Composable
fun FxEditor(state: AppState) {
    val id = state.fxEditing ?: return
    val name = FX_NAMES.firstOrNull { it.first == id }?.second ?: id
    val s = state.fxSet(id)
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).sticker(C.Well, shadow = 0.dp, border = 2.dp, borderColor = C.Yellow).padding(10.dp).tagged("fx-editor")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionPlate("EDIT ${name.uppercase()}", modifier = Modifier.weight(1f))
            CloseScrew({ state.fxEditing = null }, tag = "fx-editor-done")
        }
        SliderRow("Amount", s.amount, 0f..1f, { "${(it * 100).toInt()}%" }, { v -> state.changeFx(id, s.copy(amount = v)) }, {})
        Note("How it plays", modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
        PickOne(listOf("held" to "While held", "stays" to "Stays on", "slider" to "Slider"), s.behave, { "fxb-$id-$it" }) { b -> state.changeFx(id, s.copy(behave = b)) }
        // MM-P99: Formant, Harmony, Punch and Radio work on the whole mix only
        if (id in com.tideclock.messmachine.MIX_ONLY) Note("Works on the whole mix.", modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
        else Note("Where it acts", modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
        if (id !in com.tideclock.messmachine.MIX_ONLY) Wrap(gap = 6.dp) {
            Btn("Mix", { state.changeFx(id, s.copy(target = -1)) }, on = s.target < 0, small = true, tag = "fxt-$id-mix")
            for (b in 1..4) Btn("Bus $b", { state.changeFx(id, s.copy(target = 64 + b)) }, on = s.target == 64 + b, small = true, tag = "fxt-$id-bus$b")
            val sel = state.project.sel
            Btn("Pad ${sel + 1}", { state.changeFx(id, s.copy(target = sel)) }, on = s.target == sel, small = true, tag = "fxt-$id-pad")
            if (s.target in 0..63 && s.target != sel) Btn("Pad ${s.target + 1}", {}, on = true, small = true)
        }
        // MM-P99 (Dec 16): the effect's own controls, the same ones its pad vial shows
        FxKnobs(state, id, C.Yellow)
    }
}

/**
 * MM-P99 (Dec 16): one effect's own controls (FxParams), kept in the mess. A control with a few settings is a row of
 * keys; the rest are sliders. Shown on the throw's Set up sheet and on the pad vial's settings, so both act the same.
 */
@Composable
fun FxKnobs(state: AppState, effect: String, accent: androidx.compose.ui.graphics.Color, skip: Set<String> = emptySet()) {
    @Suppress("UNUSED_VARIABLE") val vv = state.version
    val P = com.tideclock.messmachine.engine.FxParams
    for (k in P.of(effect)) {
        val kn = P.ALL[k]
        if (kn.name in skip) continue
        val v = state.fxKnob(k)
        val stops = kn.stops
        if (stops != null) {
            Wrap(Modifier.padding(top = 6.dp).tagged("fxk-$k"), gap = 6.dp) {
                T(kn.name.uppercase(), size = 11.sp, color = C.Dim, spacing = .1.em)
                val at = P.stop(k, v)
                for (i in stops.indices) Btn(stops[i], { state.setFxKnob(k, P.atStop(k, i), true) }, on = at == i, onColor = accent, small = true, tag = "fxk-$k-$i")
            }
        } else SliderRow(kn.name, v, 0f..1f, { P.label(k, it) }, { x -> state.setFxKnob(k, x, false) }, { state.setFxKnob(k, state.fxKnob(k), true) })
    }
}

/* ================= a pad's XY ================= */

/** The size of a pad's XY in each place, S M L. */
fun xyDp(size: Int): Dp = listOf(130.dp, 190.dp, 260.dp)[size.coerceIn(0, 2)]

/**
 * A pad's own XY surface, square or ring. Two-way: zero at the bottom left. Four-way: zero in the middle
 * with a small dead zone. Springs back on lift unless the setup stays.
 */
@Composable
fun PadXy(state: AppState, pad: Int, modifier: Modifier = Modifier, tag: String = "xyp-$pad", edge: Dp? = null) {
    val x = state.xyOf(pad)
    val live = state.xyLive[pad]
    val k = state.project.kit.getOrElse(pad) { "" }
    val col = if (k.isEmpty()) C.Teal else padColor(Color(state.lib.colorOf(k)))
    val side = edge ?: xyDp(x.size)
    val zone = remember { HoldZone() }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
            SectionPlate("XY ${pad + 1} · ${x.name.uppercase()}", lines = 1, modifier = Modifier.weight(1f))
        }
        Box(Modifier.fillMaxWidth().widthIn(max = side * 1.6f)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .widthIn(max = side * 1.6f)
                .height(side)
                .padding(end = 6.dp, bottom = 6.dp)
                .then(if (x.ring) Modifier else Modifier.sticker(C.Paper, shadow = 5.dp, shadowColor = col))
                .tagged(tag)
                .onGloballyPositioned { zone.origin = it.positionInRoot() }
                .pointerInput(pad, x) {
                    awaitEachGesture {
                        val d0 = awaitFirstDown(requireUnconsumed = false)
                        // Dec 19 review: a touch on the Hold key: a clean tap switches Hold, a slide plays the XY from there
                        val d = holdOrXy(d0, zone, viewConfiguration.touchSlop) { state.xyHold.switchPad(pad) } ?: return@awaitEachGesture
                        if (state.midiMapOn) state.midiAim(com.tideclock.messmachine.MidiTarget("xy", pad, 0, "x"))
                        fun map(p: Offset): Pair<Float, Float> {
                            val w = size.width.toFloat(); val h = size.height.toFloat()
                            return if (x.four) ((p.x - w / 2) / (w / 2)).coerceIn(-1f, 1f) to ((h / 2 - p.y) / (h / 2)).coerceIn(-1f, 1f)
                            else (p.x / w).coerceIn(0f, 1f) to (1f - p.y / h).coerceIn(0f, 1f)
                        }
                        d.consume()
                        var last = map(d.position)
                        state.xyMove(pad, last.first, last.second, true)
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == d.id } ?: break
                            if (!c.pressed) { c.consume(); break }
                            last = map(c.position)
                            state.xyMove(pad, last.first, last.second, true)
                            c.consume()
                        }
                        // XY hold (Dec 19): held, the lift leaves the sound and the dot where they are
                        state.xyHold.lift(pad, last.first, last.second)
                    }
                },
        ) {
            val cx = size.width / 2; val cy = size.height / 2
            if (x.ring) {
                val r = minOf(cx, cy)
                drawCircle(C.Paper, radius = r, center = Offset(cx, cy))
                drawCircle(col, radius = r, center = Offset(cx, cy), style = Stroke(4.dp.toPx()))
            }
            for (i in 1..3) {
                drawLine(C.Card2, Offset(size.width * i / 4, 0f), Offset(size.width * i / 4, size.height), strokeWidth = 1.5f)
                drawLine(C.Card2, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), strokeWidth = 1.5f)
            }
            if (x.four) drawCircle(C.Empty, radius = minOf(cx, cy) * .12f, center = Offset(cx, cy), style = Stroke(2f))
            live?.let { (fx, fy) ->
                val px = if (x.four) cx + fx * cx else fx * size.width
                val py = if (x.four) cy - fy * cy else (1 - fy) * size.height
                drawLine(C.Pink.copy(alpha = .5f), Offset(px, 0f), Offset(px, size.height), strokeWidth = 2f)
                drawLine(C.Pink.copy(alpha = .5f), Offset(0f, py), Offset(size.width, py), strokeWidth = 2f)
                drawCircle(C.Pink, radius = 20f, center = Offset(px, py))
                drawCircle(C.Cream, radius = 20f, center = Offset(px, py), style = Stroke(4f))
            }
        }
        // Dec 16 (Tyler's icon review: "the filter icon or the resonance icon on the right bottom to indicate X and Y axis
        // and what's actually in them"): what X moves sits at the far end of X (bottom right), what Y moves at the top of Y
        if (!x.four) {
            xyTargetIcon(x.dirs[0].target)?.let { InlayIcon(it, 26.dp, true, xyTarget(x.dirs[0].target).name, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp)) }
            xyTargetIcon(x.dirs[1].target)?.let { InlayIcon(it, 26.dp, true, xyTarget(x.dirs[1].target).name, Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 6.dp)) }
        }
        // XY hold (Tyler, Dec 19): inside the frame, bottom left, a clean tap only
        XyHoldKey(state.xyHold.isOn(pad), zone, "xyhold-$tag", Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 12.dp))
        }
        // Dec 16 (MM-P92, Tyler: "a box that represents what's on the x-axis... if you click that box, it allows you to
        // select what you're modifying"): two-way XYs get a box per axis; four-way keep the arrows line
        if (x.four) Note(xyLegend(x), size = 10.sp)
        else Row(Modifier.fillMaxWidth().padding(top = 2.dp, end = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (axis in 0..1) XyAxisBox(state, pad, x, axis, Modifier.weight(1f))
        }
    }
}

/**
 * Dec 19 review: where an XY's Hold key sits and where the XY itself starts, both in root coordinates. The key has no
 * touch handling of its own: the XY under it owns every touch, so one that starts on the key can still become a slide.
 */
class HoldZone {
    var rect = androidx.compose.ui.geometry.Rect.Zero
    var origin = Offset.Zero
}

/**
 * A touch [d] went down on an XY. Not on the Hold key: returns [d], play the XY as before. On the key: a clean tap (it
 * lifts without passing touch slop) calls [toggle] and returns null; a slide past touch slop returns that move, and the
 * XY plays from there (Dec 19 review: before, the key took the whole touch, so a drag could not start in that corner).
 */
suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.holdOrXy(
    d: androidx.compose.ui.input.pointer.PointerInputChange, zone: HoldZone, slop: Float, toggle: () -> Unit,
): androidx.compose.ui.input.pointer.PointerInputChange? {
    if (!zone.rect.contains(zone.origin + d.position)) return d
    d.consume()
    while (true) {
        val e = awaitPointerEvent()
        val c = e.changes.firstOrNull { it.id == d.id } ?: return null
        if (!c.pressed) { c.consume(); toggle(); return null }
        if ((c.position - d.position).getDistance() > slop) return c
        c.consume()
    }
}

/**
 * XY hold (Tyler, Dec 19: "inside the frame ideally, bottom left, works on click only so gliding over it doesn't
 * trigger"): the small Hold key in an XY's corner. Only a clean tap on it switches it ([holdOrXy], run by the XY under
 * it): a slide that starts on it plays the XY, and a finger gliding over it from the XY stays the XY's.
 */
@Composable
fun XyHoldKey(on: Boolean, zone: HoldZone, tag: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(30.dp)
            .background(if (on) C.Yellow else C.Ink.copy(alpha = .78f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .border(2.dp, if (on) C.Cream else C.Yellow.copy(alpha = .7f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .onGloballyPositioned { zone.rect = it.boundsInRoot() }
            .tagged(tag)
            .semantics { selected = on; contentDescription = "XY hold" }
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // MM-P217 (Dec 23): the XY's Hold is a clamp (it holds the dot where you let go), not the note Hold's open hand
        Icons.named("XY hold")?.let { InlayIcon(it, 20.dp, true, "Hold") }
        T("HOLD", size = 9.sp, color = if (on) C.Ink else C.Cream, lines = 1, spacing = 0.em)
    }
}

/** One axis of a two-way XY: its icon and what it moves; tap to pick a target from the list. */
@Composable
private fun XyAxisBox(state: AppState, pad: Int, x: XySetup, axis: Int, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val d = x.dirs[axis]
    Box(modifier) {
        Row(Modifier.fillMaxWidth().sticker(C.Card2, shadow = 2.dp).clickable { open = true }.tagged("xy-axis-$axis-$pad").padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            xyTargetIcon(d.target)?.let { InlayIcon(it, 24.dp, true, xyTarget(d.target).name, Modifier.padding(end = 6.dp)) }
            T(if (axis == 0) "X" else "Y", size = 11.sp, color = C.Yellow, family = Mono, modifier = Modifier.padding(end = 6.dp))
            T(xyTarget(d.target).name.uppercase(), size = 11.sp, color = C.Cream, lines = 1, modifier = Modifier.weight(1f))
            T("▾", size = 11.sp, color = C.Dim)
        }
        PanelMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.tagged("xy-axis-menu")) {
            for (t in XY_TARGETS) PanelMenuItem(text = { T(t.name, size = 14.sp, color = if (t.id == d.target) C.Yellow else C.Cream) }, onClick = {
                open = false
                val dirs = x.dirs.toMutableList(); dirs[axis] = XyDir(t.id, t.def, 0f)
                state.setXy(pad, x.copy(dirs = dirs))
            })
        }
    }
}

/** Dec 16: the icon of what an XY direction moves (the Shape set where it has one), or null. */
private val XY_ICON = mapOf("Pitch" to "Shape pitch", "Volume" to "Shape volume", "Pan" to "Shape pan", "Attack" to "Shape attack",
    "Release" to "Shape release", "Tape warmth" to "Tape", "Glide time" to "Glide", "Repeat roll" to "Repeat")
fun xyTargetIcon(target: Int): org.jetbrains.compose.resources.DrawableResource? =
    if (target < 0) null else xyTarget(target).name.let { Icons.named(XY_ICON[it] ?: it) }

/** MM-DS11 (Dec 30): the drawing of a built-in XY preset by its name; null for one saved with Save as mine. */
fun xyPresetIcon(name: String): String? =
    if (XySetup.PRESETS.any { it.name == name }) "XY ${name.lowercase()}".takeIf { Icons.named(it) != null } else null

fun xyLegend(x: XySetup): String {
    fun n(d: XyDir) = if (d.target < 0) "nothing" else xyTarget(d.target).name.lowercase()
    return if (x.four) "→ ${n(x.dirs[0])} · ↑ ${n(x.dirs[1])} · ← ${n(x.dirs[2])} · ↓ ${n(x.dirs[3])}"
    else "→ ${n(x.dirs[0])} · ↑ ${n(x.dirs[1])}"
}

/** The XY setup sheet for one pad: presets, two-way or four-way, what each direction moves and how far. */
@Composable
fun XyEditor(state: AppState, pad: Int) {
    val x = state.xyOf(pad)
    ScrollPane(hPad = 14.dp, vPad = 0.dp, tag = "xy-editor") {
        Help("Pad ${pad + 1}'s XY. It belongs to the pad, so it stays when you swap sounds. Draw a circle on the pad or one of its Padiano notes to play it anywhere.",
            modifier = Modifier.padding(bottom = 10.dp))
        SectionPlate("PRESETS")
        // MM-DS11 (Dec 30): the presets are one recessed selector bank, like Two-way / Four-way under it. A built-in one
        // has its drawing over its word; one saved with Save as mine shows its name only, in the same bank. A setup
        // changed by hand ("Custom") lights none.
        val presets = state.allXy()
        PickRow(presets.map { p -> Triple(p.name, "xy-preset-${p.name}") { state.setXy(pad, p) } }, presets.indexOfFirst { it.name == x.name },
            Modifier.padding(top = 6.dp, bottom = 12.dp), tag = "xy-presets", icons = presets.map { xyPresetIcon(it.name) })
        // MM-P209 (Dec 23): Two-way or Four-way, and the size, are pick-one sliders above the switches
        PickRow(listOf(Triple("Two-way", "xy-two") { state.setXy(pad, x.copy(four = false)) }, Triple("Four-way", "xy-four") { state.setXy(pad, x.copy(four = true, size = maxOf(1, x.size))) }),
            if (x.four) 1 else 0, Modifier.padding(bottom = 6.dp))
        val sizes = (if (x.four) 1 else 0)..2
        PickRow(sizes.map { z -> Triple(listOf("Small", "Medium", "Large")[z], "xy-size-$z") { state.setXy(pad, x.copy(size = z)) } }, sizes.indexOf(x.size), Modifier.padding(bottom = 6.dp))
        Wrap(Modifier.padding(bottom = 10.dp), gap = 6.dp) {
            Btn(if (x.spring) "Springs back" else "Stays put", { state.setXy(pad, x.copy(spring = !x.spring)) }, small = true, tag = "xy-spring")
            Btn(if (x.ring) "Ring" else "Square", { state.setXy(pad, x.copy(ring = !x.ring)) }, small = true, tag = "xy-shape")
            Btn(if (x.steps) "Pitch: scale steps" else "Pitch: smooth", { state.setXy(pad, x.copy(steps = !x.steps)) }, small = true, tag = "xy-steps")
        }
        val labels = if (x.four) listOf("Right →", "Up ↑", "Left ←", "Down ↓") else listOf("Across →", "Up ↑")
        for ((i, label) in labels.withIndex()) {
            val d = x.dirs[i]
            val t = xyTarget(d.target)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                T(label.uppercase(), size = 11.sp, color = C.Dim, spacing = .08.em, modifier = Modifier.weight(1f))
                Select(t.name, XY_TARGETS.map { it.id to it.name }, { id ->
                    val nd = x.dirs.toMutableList(); nd[i] = XyDir(id, xyTarget(id).def)
                    state.setXy(pad, x.copy(dirs = nd, name = "Custom"))
                }, modifier = Modifier.tagged("xy-dir-$i"), rowIcon = { id -> xyTargetIcon(id) })
            }
            // min and max (Nov 18): squeeze the whole square into the part of the range you perform with
            if (d.target >= 0) SliderRow("At the start", d.from, t.lo..t.hi, { v -> "${fmt(v.toDouble(), 2)} ${t.unit}".trim() }, { v -> // format-ok: units are letters only (Xy.kt)
                val nd = x.dirs.toMutableList(); nd[i] = d.copy(from = v)
                state.setXy(pad, x.copy(dirs = nd, name = "Custom"))
            }, {})
            if (d.target >= 0) SliderRow("At the edge", d.to, t.lo..t.hi, { v -> "${fmt(v.toDouble(), 2)} ${t.unit}".trim() }, { v -> // format-ok: units are letters only (Xy.kt)
                val nd = x.dirs.toMutableList(); nd[i] = d.copy(to = v)
                state.setXy(pad, x.copy(dirs = nd, name = "Custom"))
            }, {})
        }
        Wrap(Modifier.padding(top = 10.dp, bottom = 12.dp), gap = 6.dp) {
            Btn("Save as mine", { state.saveMyXy(x) }, small = true, tag = "xy-save")
        }
        PadXy(state, pad, Modifier.padding(bottom = 20.dp), tag = "xy-try")
    }
}

/* ================= circles drawn on pads and Padiano notes ================= */

/** Watches a finger's path and says when it has gone round in a circle (most of a turn, long enough). */
class CircleDetector(private val minPath: Float) {
    private var last: Offset? = null
    private var lastDir = Float.NaN
    private var turn = 0f
    private var path = 0f
    private val pts = ArrayList<Offset>()

    fun add(p: Offset): Boolean {
        val l = last
        if (l == null) { last = p; pts.add(p); return false }
        val dx = p.x - l.x; val dy = p.y - l.y
        val len = hypot(dx, dy)
        if (len < 3f) return false
        val dir = atan2(dy, dx)
        if (!lastDir.isNaN()) {
            var dd = dir - lastDir
            while (dd > PI) dd -= (2 * PI).toFloat()
            while (dd < -PI) dd += (2 * PI).toFloat()
            turn += dd
        }
        lastDir = dir; path += len; last = p; pts.add(p)
        return abs(turn) > 5.0f && path > minPath
    }

    fun center(): Offset {
        var sx = 0f; var sy = 0f
        for (p in pts) { sx += p.x; sy += p.y }
        return Offset(sx / pts.size, sy / pts.size)
    }
}

/** Where a node sits on the screen, kept outside of Compose state so it never redraws anything. */
class Origin { var at = Offset.Zero }

fun Modifier.trackOrigin(o: Origin): Modifier = this.onGloballyPositioned { o.at = it.positionInRoot() }

/** A finger at a screen position inside a sphere: the XY values it gives. */
fun sphereXy(s: AppState.Sphere, four: Boolean, at: Offset): Pair<Float, Float> =
    if (four) ((at.x - s.cx) / s.r).coerceIn(-1f, 1f) to ((s.cy - at.y) / s.r).coerceIn(-1f, 1f)
    else ((at.x - (s.cx - s.r)) / (2 * s.r)).coerceIn(0f, 1f) to (((s.cy + s.r) - at.y) / (2 * s.r)).coerceIn(0f, 1f)

/** The mostly clear sphere drawn over the screen while a circled pad or note is being played. */
@Composable
fun SphereOverlay(state: AppState) {
    val s = state.sphere ?: return
    val x = state.xyOf(s.pad)
    val live = state.xyLive[s.pad]
    val me = remember { Origin() }
    val k = state.project.kit.getOrElse(s.pad) { "" }
    val col = if (k.isEmpty()) C.Teal else padColor(Color(state.lib.colorOf(k)))
    Canvas(Modifier.fillMaxSize().trackOrigin(me).tagged("sphere")) {
        val c = Offset(s.cx - me.at.x, s.cy - me.at.y)
        drawCircle(col.copy(alpha = .16f), radius = s.r, center = c)
        drawCircle(C.Cream.copy(alpha = .7f), radius = s.r, center = c, style = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
        if (x.four) {
            drawLine(C.Cream.copy(alpha = .25f), Offset(c.x - s.r, c.y), Offset(c.x + s.r, c.y), strokeWidth = 2f)
            drawLine(C.Cream.copy(alpha = .25f), Offset(c.x, c.y - s.r), Offset(c.x, c.y + s.r), strokeWidth = 2f)
        }
        live?.let { (fx, fy) ->
            val p = if (x.four) Offset(c.x + fx * s.r, c.y - fy * s.r) else Offset(c.x - s.r + fx * 2 * s.r, c.y + s.r - fy * 2 * s.r)
            drawCircle(C.Pink, radius = 16f, center = p)
        }
    }
}
