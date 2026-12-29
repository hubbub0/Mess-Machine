package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.tideclock.messmachine.forceKeyOn
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Theory
import kotlin.math.floor

/** Hold-to-use effects and the filter pad, like the site's Perform tab. */
@Composable
fun FxPanel(state: AppState, xyHeight: Dp = 180.dp) {
    val names = com.tideclock.messmachine.FX_NAMES
    if (UiLook.panel) { MasterThrows(state, xyHeight); return }
    Card(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Heading("Perform", size = 18.sp) }
                AutomationKey(state)
            }
            FxEditor(state)
            for (r in 0 until (names.size + 2) / 3) {
                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (c in 0 until 3) {
                        val k = r * 3 + c
                        if (k >= names.size) { Spacer(Modifier.weight(1f)); continue }
                        val (id, label) = names[k]
                        FxButton(state, id, label, Modifier.weight(1f).tagged("fx-$id"), C.Letters[k % C.Letters.size])
                    }
                }
            }
            DuckKnob(state)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)) {
                T(if (state.xyHP) "THIN\nFILTER" else "MUD\nFILTER", size = 13.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.weight(1f))
                Btn("Low pass", { state.switchXyHP(false) }, on = !state.xyHP, small = true, onColor = C.Teal)
                Btn("High pass", { state.switchXyHP(true) }, on = state.xyHP, small = true, onColor = C.Teal)
            }
            XyPad(state, xyHeight)
        }
    }
}

/**
 * The throws in the panel Look (Nov 21 video): a brass-trimmed master plate, so it reads as the whole mix (pads get
 * their own colour), with a row of vials and the Mud filter under glass.
 */
@Composable
fun MasterThrows(state: AppState, xyHeight: Dp = 180.dp) {
    val names = com.tideclock.messmachine.FX_NAMES
    // CR-8: leaving the throws never leaves them in Edit
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { state.throwEdit = false; state.throwSmash.picking = false } }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp).masterPlate().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp).tagged("master-throws")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("MASTER · THROWS", size = 13.sp, color = Hw.Brass, spacing = .12.em, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal, modifier = Modifier.weight(1f))
            // Dec 16 (MM-P89): Edit turns the throws into settings keys until you tap it again
            Btn("Set up", { state.throwEdit = !state.throwEdit; if (!state.throwEdit) state.fxEditing = null }, on = state.throwEdit, small = true, tight = true, icon = "Screwdriver", onColor = C.Yellow, tag = "throws-edit")
            AutomationKey(state)
        }
        FxEditor(state)
        // MM-P99 (Dec 16): more throws; on a phone they sit in two rows (the second one shorter), a wide screen keeps one
        // MM-P251 (Dec 28): never so many a row that a throw's pin is under 44 dp wide (a Fold's cover gets three rows)
        val perRow = if (UiLook.widthDp > 560) names.size else minOf((names.size + 1) / 2, ((UiLook.widthDp - 28f) / 46f).toInt().coerceAtLeast(4))
        for ((r, rowItems) in names.withIndex().chunked(perRow).withIndex()) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            // MM-P190: a picked throw wears the chord Smash's lime corner
            for ((i, p) in rowItems) Box(Modifier.weight(1f)) { ThrowVial(state, p.first, p.second, C.Letters[i % C.Letters.size], Modifier.fillMaxWidth()); PickedCorner(state, p.first, Modifier.matchParentSize()) }
            // the short row keeps the same vial width as the full one
            if (r > 0) repeat(perRow - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
        // MM-P190: pick throws, then Smash them onto My Desk
        ThrowSmashRow(state)
        DuckKnob(state)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)) {
            T(if (state.xyHP) "THIN\nFILTER" else "MUD\nFILTER", size = 13.sp, color = Hw.Brass, spacing = .1.em, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal, modifier = Modifier.weight(1f))
            // Fix list E13 (MM-P209): the filter pair is a pick-one, so it is the slider
            PickRow(listOf(Triple("Low pass", "xy-lowpass") { state.switchXyHP(false) }, Triple("High pass", "xy-highpass") { state.switchXyHP(true) }),
                if (state.xyHP) 1 else 0, Modifier.weight(1.4f), tag = "xyfilter-chips", icons = listOf("Low pass", "High pass"), onColor = C.Teal)
        }
        XyPad(state, xyHeight)
    }
}

/**
 * MM-P228 (Dec 23): Duck on the master page: the reverb and echo tails sink while the pads play and bloom back in the
 * gaps. Kept in the mess (fxp "duck"); moving it is one undo step when the finger lets go.
 */
@Composable
fun DuckKnob(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val vv = state.version
    val k = com.tideclock.messmachine.engine.FxParams.DUCK
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1.5f).tagged("master-duck")) {
            SliderRow("Duck", state.fxKnob(k), 0f..1f, { if (it < .02f) "off" else "${(it * 100).toInt()}%" },
                { v -> state.setFxKnob(k, v, false) }, { state.setFxKnob(k, state.fxKnob(k), true) }, accent = C.Teal)
        }
        // Fix list E12 (Dec 23 review: the reverb A/B was buried in Settings): the same Old reverb setting, flipped here
        // while the loop plays (MM-P218, the lead's call for Tyler's A/B)
        PickRow(listOf(Triple("New verb", "verb-new") { state.engineFx.switchOldReverb(false) }, Triple("Old verb", "verb-old") { state.engineFx.switchOldReverb(true) }),
            if (state.engineFx.oldReverb) 1 else 0, Modifier.weight(1f), tag = "verbab-chips", onColor = C.Teal)
    }
}

/**
 * MM-P9 (Dec 4): the Automation switch, off by default. MM-P15 (Dec 7): a Record family key (red), and its lamp is red
 * when on, the colour that means recording: with it on, Rec writes moves into the loop.
 */
@Composable
fun AutomationKey(state: AppState) {
    // MM-P64: Automation opens at Moth
    if (state.opens(com.tideclock.messmachine.Feat.AUTOMATION)) Btn("Automation", { state.pickAutoRec(!state.autoRec) }, on = state.autoRec, small = true, onColor = C.Riot, tag = "auto-rec", family = Family.Record)
}

/** A worn metal plate with a brass trim and four screws: the master section's look. */
fun Modifier.masterPlate(): Modifier = this.drawBehind {
    val r = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx())
    drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF2E2A26), Color(0xFF221F1C))), cornerRadius = r)
    drawRoundRect(Hw.Brass.copy(alpha = .85f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
    drawRoundRect(Color.Black.copy(alpha = .5f), topLeft = Offset(4.dp.toPx(), 4.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width - 8.dp.toPx(), size.height - 8.dp.toPx()), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    val sr = 3.5.dp.toPx(); val m = 9.dp.toPx()
    for (c in listOf(Offset(m, m), Offset(size.width - m, m), Offset(m, size.height - m), Offset(size.width - m, size.height - m))) {
        drawCircle(Hw.MetalLow, sr, c); drawCircle(Hw.Metal, sr * .8f, c)
        drawLine(Color(0xFF1A1613), Offset(c.x - sr * .6f, c.y - sr * .3f), Offset(c.x + sr * .6f, c.y + sr * .3f), 1.5f)
    }
}

@Composable
fun HoldButton(label: String, modifier: Modifier, color: Color, height: androidx.compose.ui.unit.Dp = 58.dp, onHold: (Boolean) -> Unit) {
    var held by remember { mutableStateOf(false) }
    Box(
        modifier
            .height(height)
            .padding(end = 4.dp, bottom = 4.dp)
            .sticker(if (held) color else C.Ink, shadow = if (held) 0.dp else 4.dp, shadowColor = color)
            .pointerInput(label) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    held = true
                    onHold(true)
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.changes.none { it.pressed }) break
                    }
                    held = false
                    onHold(false)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        T(label.uppercase(), size = 12.sp, color = if (held) ink(color) else C.Cream, lines = 1, spacing = .06.em)
    }
}

@Composable
fun XyPad(state: AppState, height: androidx.compose.ui.unit.Dp = 180.dp) {
    var dot by remember { mutableStateOf<Offset?>(null) }
    // XY hold (Dec 19): switching the master's Hold off lets a held dot go
    androidx.compose.runtime.LaunchedEffect(state.xyHold.masterLetGo) { if (!state.xyHold.master) dot = null }
    val zone = remember { HoldZone() }
    Box(Modifier.fillMaxWidth().height(height)) {
    Canvas(
        Modifier
            .fillMaxSize()
            .padding(end = if (UiLook.panel) 0.dp else 6.dp, bottom = if (UiLook.panel) 0.dp else 6.dp)
            .then(if (UiLook.panel) Modifier.lcd() else Modifier.sticker(C.Paper, shadow = 6.dp, shadowColor = C.Teal))
            .tagged("xy")
            .onGloballyPositioned { zone.origin = it.positionInRoot() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val d0 = awaitFirstDown(requireUnconsumed = false)
                    // Dec 19 review: a clean tap on the Hold key switches it; a slide that starts there plays the XY
                    val d = holdOrXy(d0, zone, viewConfiguration.touchSlop) { state.xyHold.switchMaster() } ?: return@awaitEachGesture
                    fun send(p: Offset, on: Boolean) {
                        val x = (p.x / size.width).coerceIn(0f, 1f)
                        val y = (p.y / size.height).coerceIn(0f, 1f)
                        dot = if (on) Offset(x, y) else null
                        state.xy(x, y, on)
                    }
                    send(d.position, true)
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: e.changes.first()
                        if (!c.pressed) break
                        if (c.positionChange() != Offset.Zero) send(c.position, true)
                        c.consume()
                    }
                    // held: the sound and the dot stay where the finger left them
                    if (!state.xyHold.master) send(Offset.Zero, false)
                }
            },
    ) {
        for (i in 1..3) {
            drawLine(C.Card2, Offset(size.width * i / 4, 0f), Offset(size.width * i / 4, size.height), strokeWidth = 1.5f)
            drawLine(C.Card2, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), strokeWidth = 1.5f)
        }
        dot?.let { p ->
            val c = Offset(p.x * size.width, p.y * size.height)
            drawLine(C.Pink.copy(alpha = .5f), Offset(c.x, 0f), Offset(c.x, size.height), strokeWidth = 2f)
            drawLine(C.Pink.copy(alpha = .5f), Offset(0f, c.y), Offset(size.width, c.y), strokeWidth = 2f)
            drawCircle(C.Pink, radius = 24f, center = c)
            drawCircle(C.Cream, radius = 24f, center = c, style = Stroke(width = 5f))
        }
    }
    // XY hold (Tyler, Dec 19): inside the frame, bottom left, a clean tap only
    XyHoldKey(state.xyHold.master, zone, "xyhold-xy", Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = if (UiLook.panel) 6.dp else 12.dp))
    }
}

private val BLACK_PC = intArrayOf(1, 3, 6, 8, 10)
private fun isBlack(p: Int) = Theory.pcOf(p) in BLACK_PC

/** What the Padiano shows on each note: pressed, held, chord tones, scale, root. */
/** Chord tones to light: each at its own spot when visible, else moved by octaves to the nearest visible copy. */
fun chordOnScreen(tones: Iterable<Int>, down: Set<Int>, visible: Collection<Int>): Set<Int> {
    val c = HashSet<Int>()
    for (x in tones) {
        val y = if (visible.isEmpty() || x in visible) x else visible.filter { Theory.pcOf(it - x) == 0 }.minByOrNull { kotlin.math.abs(it - x) } ?: x
        if (y !in down) c.add(y)
    }
    return c
}

internal class NoteLook(state: AppState, pad: Int, fingers: Set<Int>, visible: Collection<Int>) {
    val P = state.project
    val chromatic = P.scale == "Chromatic"
    val holding = state.heldPitches(pad)
    val down = fingers + holding
    val playsChord = state.chordPlay
    /**
     * The chord's other notes, each moved by octaves onto a note you can see when its own spot is off
     * screen (a one-row Padiano shows about an octave, so the chord of a higher note used to light
     * nothing: only the lowest note's chord fit).
     */
    val chord = chordOnScreen(down.flatMap { state.chordFor(it).asIterable() }, down, visible)
    fun inScale(p: Int) = chromatic || Theory.inScale(p, P.scale, P.root)
    fun isRoot(p: Int) = Theory.pcOf(p - P.root) == 0
}

/**
 * Multi-finger play with slides: each finger plays the note under it and changes note as it slides.
 * A finger that draws a circle snaps back to the note it started on and opens a sphere: from then on it
 * moves that note (pitch, level) and the pad's XY until it lifts.
 */
private fun Modifier.playNotes(state: AppState, pad: Int, key: Any, origin: Origin, hit: androidx.compose.ui.input.pointer.PointerInputScope.(Offset) -> Int?, onFingers: (Set<Int>) -> Unit): Modifier =
    this.pointerInput(pad, key) {
        awaitEachGesture {
            val active = HashMap<PointerId, Int>()
            val starts = HashMap<PointerId, Int>()
            val dets = HashMap<PointerId, CircleDetector>()
            val spheres = HashMap<PointerId, AppState.Sphere>()
            val lastXy = HashMap<PointerId, Pair<Float, Float>>()
            do {
                val ev = awaitPointerEvent()
                for (c in ev.changes) {
                    val cur = active[c.id]
                    val sp = spheres[c.id]
                    if (c.pressed && sp != null) {
                        val v = sphereXy(sp, state.xyOf(pad).four, origin.at + c.position)
                        lastXy[c.id] = v
                        state.xyMove(pad, v.first, v.second, true, note = sp.note)
                        c.consume()
                        continue
                    }
                    if (c.pressed) {
                        val p = hit(c.position)
                        if (p != cur) {
                            if (cur != null) state.pianoUp(pad, cur)
                            if (p != null) { state.pianoDown(pad, p); active[c.id] = p; if (c.id !in starts) starts[c.id] = p } else active.remove(c.id)
                        }
                        val det = dets.getOrPut(c.id) { CircleDetector(36.dp.toPx()) }
                        val start = starts[c.id]
                        if (start != null && state.opens(com.tideclock.messmachine.Feat.XY) && det.add(c.position)) {
                            val now = active[c.id]
                            if (now != start) { if (now != null) state.pianoUp(pad, now); state.pianoDown(pad, start); active[c.id] = start }
                            val cc = origin.at + det.center()
                            val sp2 = AppState.Sphere(pad, start, cc.x, cc.y, xyDp(state.xyOf(pad).size).toPx() * .5f)
                            spheres[c.id] = sp2
                            state.sphere = sp2
                        }
                        c.consume()
                    } else {
                        spheres.remove(c.id)?.let { s0 ->
                            val v = lastXy[c.id] ?: (0f to 0f)
                            // Dec 19 review: the pad's XY Hold keeps a sphere's sound where the finger left it too
                            state.xyHold.lift(pad, v.first, v.second, s0.note)
                            if (state.sphere == s0) state.sphere = null
                        }
                        if (cur != null) { state.pianoUp(pad, cur); active.remove(c.id) }
                        dets.remove(c.id); starts.remove(c.id)
                    }
                }
                onFingers(active.values.toSet())
            } while (ev.changes.any { it.pressed })
            for ((id, s0) in spheres) { val v = lastXy[id] ?: (0f to 0f); state.xyHold.lift(pad, v.first, v.second, s0.note) }
            if (spheres.isNotEmpty()) state.sphere = null
            for (p in active.values) state.pianoUp(pad, p)
            onFingers(emptySet())
        }
    }

/**
 * The Padiano: a keyboard for one pad, dropped under its row of pads. Squares (the default) is a row
 * of small squares, as many semitones as you set; Keys is a piano from C3 to C5. In key only hides
 * out-of-key notes. Slide or play with several fingers.
 */
@Composable
fun PianoKeyboard(state: AppState, pad: Int, keysHeight: Dp = 132.dp, filter: Boolean = false, close: Boolean = true, synthBtn: Boolean = close) {
    val P = state.project
    val k = P.kit[pad]
    if (k.isEmpty()) return
    val col = padColor(Color(state.lib.colorOf(k)))
    var showSet by remember(pad) { mutableStateOf(false) }
    var showXy by remember(pad) { mutableStateOf(false) }
    val squares = !state.padianoKeys || state.inKeyOnly
    // a chord set on: the Padiano shows the set's chords as named slots, Maschine style (build 84, note #18)
    val slots = state.chordMode.startsWith("set:")
    val base = state.padianoBase[pad] ?: 0
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp).tagged("piano-$pad")) {
        // MM-P151 (Dec 19, Tyler: "have notes, in key and chords be a lot denser ... sing should probably always be able to
        // fit down by the octopus ... put glide underneath the snail and sing underneath the singing guy"): two rows where
        // there were three. The name shares its line with Notes / In key / Chords, now one slim strip half as tall; under
        // them the octopus, Sing and Glide (each its picture with the word under it), Synth, XY and the settings key.
        // Hold lives on the dock and the keys bar; the pad filter is the dock's (aim it at this pad) or a desk piece.
        val isSynth = synthBtn && com.tideclock.messmachine.engine.Project.isSynth(k)
        // MM-P163 (Dec 20, Tyler: "the padiano menu ... could really use a fold option"): folded, the header is one slim
        // line, the sound's name and the fold tab; the keys take the space it gave up
        val folded = state.folds.folded(com.tideclock.messmachine.Folds.PADIANO)
        // MM-P173 (Dec 22): no leading space; the number and name share one chip of the pad's colour
        val name = if (pad == com.tideclock.messmachine.engine.Project.SCRATCH) "SCRATCH ${state.synthOn(pad)?.name?.uppercase().orEmpty()}" else "${pad + 1} ${state.shortOf(k).uppercase()}"
        if (folded) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp, end = 6.dp).tagged("folded-padiano-$pad")) {
            Box(Modifier.weight(1f)) { PadNameChip(name, col, 1, Modifier, "piano-name-$pad") }
            ForceWord(state, pad)
            FoldTab(state, com.tideclock.messmachine.Folds.PADIANO, "fold-padiano-$pad", width = 40f)
        }
        else BoxWithConstraints(Modifier.fillMaxWidth()) {
            // the key row's width: the octopus (a little narrower on a narrow phone), Sing, Glide, Synth, XY, settings and
            // close, 44 dp each
            val octW = if (maxWidth < 300.dp) 58.dp else 66.dp
            val nKeys = 4 + (if (isSynth) 1 else 0) + (if (close) 1 else 0)
            val keyRowW = (if (squares || slots) octW + 3.dp else 0.dp) + (44.dp + 3.dp) * nKeys + 6.dp
            // on a narrow phone a synth's key goes up beside its name instead of squeezing the row
            val synthUp = isSynth && keyRowW > maxWidth
            // Dec 19 review: still too wide (any pad at 360 dp with the side dock open): the close key goes up too, so it
            // keeps its 44 dp instead of being squeezed at the row's end
            val closeUp = close && (keyRowW - (if (synthUp) 47.dp else 0.dp)) > maxWidth
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp, end = 6.dp)) {
                    // MM-P19 (Dec 7): the short name, dropping a size step before it would be cut off
                    // (a little narrower since the fold tab came, so Notes / In key / Chords keeps its room)
                    // MM-P173 (Dec 22, Tyler: "rather than have the little purple dot there ... inside of a purple rectangle"):
                    // the swatch dot is gone; the chip is only as wide as its words, at most the name's old share
                    Box(Modifier.weight(.8f)) { PadNameChip(name, col, 2, Modifier, "piano-name-$pad") }
                    if (synthUp) SynthKey(state, pad)
                    if (closeUp) CloseKey(state, pad)
                    // MM-P25 (Dec 7): Notes / In key / Chords, one setting shared with the Roll and every other Padiano
                    // MM-P229 (Dec 23): a whole key tall (40 real dp, words only), not the 24 dp slim strip, so each stop is a
                    // 44 dp touch box
                    NoteModeSwitch(state, listOf("pmode-notes-$pad", "pmode-inkey-$pad", "pmode-chords-$pad"), Modifier.weight(1.45f), tag = "pmode-$pad-chips", icons = false,
                        wrap = false)  // Fix list E18: the compact header stays one row (MM-P229 made it 44 dp tall)
                    // MM-P163: the fold tab at the header's top right (40 dp: the slim strip beside it needs the room)
                    FoldTab(state, com.tideclock.messmachine.Folds.PADIANO, "fold-padiano-$pad", width = 40f)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp, end = 6.dp).tagged("piano-keyrow-$pad")) {
                    if (squares || slots) {
                        // MM-P24 (Dec 7): the octopus took over from the Oct− / Oct+ pair: drag or tap its top or bottom half
                        val span = state.padianoSpan(pad)
                        Octopus("${Theory.noteName(span.first)} to ${Theory.noteName(span.second)}", (base < 24), (base > -36), { state.padianoOctave(pad, it) },
                            Modifier.width(octW).height(46.dp), tag = "piano-octopus-$pad")
                    }
                    // MM-P144: sing into this Padiano, beside the octopus (MM-P151)
                    SingKey(state, pad)
                    PadianoExtras(state, pad)
                    // Fix list D19: Force into key (Settings, Playing) says so here, so a forgotten setting is not a mystery
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { ForceWord(state, pad) }
                    // a synth's Padiano on the grid: one tap to its knobs
                    if (isSynth && !synthUp) SynthKey(state, pad)
                    // MM-P152 (Dec 19): XY wears the XY pad icon
                    Btn("XY", { showXy = !showXy }, on = showXy, onColor = C.Pink, small = true, tight = true, icon = "XY square", tag = "piano-xy-$pad")
                    // MM-P152: the settings key wears the screwdriver and hammer of the Dec 15 icon pass
                    if (UiLook.panel) Btn("", { showSet = !showSet }, Modifier.semantics { contentDescription = "Padiano settings" }, small = true, tight = true, icon = "Screwdriver", on = showSet, tier = Tier.Quiet, tag = "piano-set-$pad")
                    else Btn("⚙", { showSet = !showSet }, small = true, tight = true, on = showSet, tier = Tier.Quiet, tag = "piano-set-$pad")
                    if (close && !closeUp) CloseKey(state, pad)
                }
            }
        }
        GlideRow(state, pad)
        if (showSet && !folded) PadianoSettings(state)
        SingLine(state, pad)
        if (slots) ChordSlots(state, pad, col, base.floorDiv(12), folded)
        else if (squares) PadianoSquares(state, pad, col, base, folded)
        else PadianoKeys(state, pad, col, (if (keysHeight != 132.dp) keysHeight else listOf(96.dp, 132.dp, 176.dp, 236.dp, 300.dp)[state.padianoSize]).let { if (folded) foldedKeys(it) else it })
        if (showXy && !folded) PadXy(state, pad, Modifier.padding(top = 8.dp))
        if (filter) PadFilterStrip(state, pad, Modifier.padding(top = 8.dp))
    }
}

/** Fix list D19: a small FORCE in the Padiano header while Force into key is on (Settings, Playing). */
@Composable
fun ForceWord(state: AppState, pad: Int) {
    if (!state.forceKeyOn()) return
    T("FORCE", size = 10.sp, color = C.Yellow, family = Mono, weight = FontWeight.Black, lines = 1, spacing = .06.em, modifier = Modifier.tagged("piano-force-$pad"))
}

/**
 * MM-P173 (Dec 22): the Padiano's pad number and name ("8 WOBBLE CHORD") in one rounded rectangle filled with the pad's
 * colour, words in whichever of the skin's dark or light reads on it. Replaces the small swatch and the gap before the
 * number. As wide as its words (a long name wraps to [lines] lines, dropping a size step before it is cut).
 */
@Composable
fun PadNameChip(text: String, col: Color, lines: Int, modifier: Modifier, tag: String) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
    Box(modifier.background(col, shape).border(1.dp, C.Black.copy(alpha = .45f), shape).padding(horizontal = 6.dp, vertical = 2.dp).tagged(tag),
        contentAlignment = Alignment.CenterStart) {
        FitT(text, size = 11.sp, color = ink(col), lines = lines, spacing = .04.em)
    }
}

/**
 * MM-P163: how tall the keys are with the header folded. The header gives up about 56 dp (two rows down to one slim
 * line) and the keys take it, and never less than a quarter more than they were (the card's "done when").
 */
fun foldedKeys(h: Dp): Dp = maxOf(h + 56.dp, h * 1.25f)

/** Glide on the Padiano header: tap to switch it on; its time and Legato show underneath. MM-P151: the snail with "Glide" under it. */
@Composable
fun PadianoExtras(state: AppState, pad: Int) {
    val o = state.project.opt(pad)
    Btn("Glide", { state.setPadOpt(pad) { glide = !glide } }, on = o.glide, onColor = C.Teal, small = true, tight = true, icon = "Glide", tag = "glide-$pad")
}

/** The Padiano's close key. */
@Composable
private fun CloseKey(state: AppState, pad: Int) {
    Btn("✕", { state.toggleKeyboard(pad) }, small = true, tight = true, tag = "piano-close-$pad", tier = Tier.Quiet)
}

/** The Padiano's key to its synth's knobs (MM-P28: the drawn Synth icon). */
@Composable
private fun SynthKey(state: AppState, pad: Int) {
    if (UiLook.panel) Btn("", { state.selectPad(pad, false); state.tab = com.tideclock.messmachine.Tab.Synth }, Modifier.semantics { contentDescription = "Synth" }, small = true, tight = true, icon = "Synth", tag = "piano-synth-$pad")
    else Btn("◎", { state.selectPad(pad, false); state.tab = com.tideclock.messmachine.Tab.Synth }, small = true, tight = true, tag = "piano-synth-$pad")
}

/** Nov 18: Glide's tap only switches it; its time and Legato live in the settings tray (Menu, then tap Glide). */
@Composable
fun GlideRow(state: AppState, pad: Int) {}

@Composable
fun GlideTray(state: AppState, pad: Int) {
    val o = state.project.opt(pad)
    Column(Modifier.fillMaxWidth()) {
        SliderRow("Glide time", o.glideT.toFloat(), 0f..1f, { "${(it * 1000).toInt()} ms" }, { v -> state.setPadOpt(pad, commit = false) { glideT = v.toDouble() } }, { state.setPadOpt(pad) {} }, accent = C.Teal)
        // MM-P209 (Dec 23): pick-one groups are sliders
        PickRow(listOf(Triple("Always", "glide-always-$pad") { state.setPadOpt(pad) { legato = false } }, Triple("Legato only", "glide-legato-$pad") { state.setPadOpt(pad) { legato = true } }),
            if (o.legato) 1 else 0, onColor = C.Pink)
    }
}

@Composable
fun PadianoSettings(state: AppState) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).sticker(C.Well, shadow = 0.dp, border = 2.dp, borderColor = C.Teal).padding(8.dp)) {
        // MM-P209 (Dec 23): Squares or Keyboard is a pick-one slider; Teeth stays a switch beside it
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) {
                PickRow(listOf(Triple("Squares", "pset-squares") { state.switchPadianoKeys(false) }, Triple("Keyboard", "pset-keys") { state.switchPadianoKeys(true) }),
                    if (state.padianoKeys) 1 else 0, onColor = C.Pink)
            }
            // MM-P142: Teeth changes how the keys look, never where they are, so it works with both
            Btn("Teeth", { state.face.switchTeeth() }, on = state.face.teeth, onColor = C.Pink, small = true, tag = "pset-teeth")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
            T("NOTES", size = 11.sp, color = C.Dim, spacing = .1.em)
            Btn("−", { state.changePadianoN(state.padianoN - 1) }, small = true, enabled = state.padianoN > 7, tag = "pset-n-down", modifier = Modifier.widthIn(min = 40.dp))
            T("${state.padianoN}", size = 14.sp, color = C.Yellow, family = Mono)
            Btn("+", { state.changePadianoN(state.padianoN + 1) }, small = true, enabled = state.padianoN < 36, tag = "pset-n-up", modifier = Modifier.widthIn(min = 40.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
            T("SIZE", size = 11.sp, color = C.Dim, spacing = .1.em)
            Box(Modifier.weight(1f)) { PickRow(listOf("S", "M", "L", "XL", "Full").mapIndexed { z, n -> Triple(n, "pset-size-$z") { state.changePadianoSize(z) } }, state.padianoSize, onColor = C.Pink) }
        }
        // its own line: beside Size the third button ran off the edge on a phone
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
            T("ROWS", size = 11.sp, color = C.Dim, spacing = .1.em)
            Box(Modifier.weight(1f)) { PickRow((1..3).map { r -> Triple("$r", "pset-rows-$r") { state.changePadianoRows(r) } }, state.padianoRows - 1, onColor = C.Pink) }
        }
    }
}

/**
 * A chord set's slots: one box per chord, named, always in the same order (slot 3 of Sunday Pop is always Am). The
 * octave buttons move the whole set. Several fingers play several slots; a finger sliding across changes chord.
 * MM-P102, MM-P106: with Pick on, a tap picks or drops a box (a lime corner) and plays nothing; Smash shows only the picks.
 */
@Composable
fun ChordSlots(state: AppState, pad: Int, col: Color, oct: Int, folded: Boolean = false) {
    val P = state.project
    val n = Theory.setSize(state.chordMode)
    if (n == 0) return
    var fingers by remember(pad) { mutableStateOf(setOf<Int>()) }
    val held = state.heldPitches(pad).filter { it >= com.tideclock.messmachine.SLOT_P }.map { it - com.tideclock.messmachine.SLOT_P }.toSet()
    val tm = rememberTextMeasurer()
    // MM-P34: the slot names come from the state, read here so a change of key, scale or set redraws them
    val names = state.padianoChordNames()
    val picks = state.smashPicks(pad)
    val smashed = state.smashed(pad)
    // MM-P102: smashed, only the picked boxes show, in the set's order
    val shown = if (smashed) picks else (0 until n).toList()
    val m = shown.size
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // two rows of four on a phone, one row of eight when there is room for 56 dp boxes
        val perRow = if (maxWidth >= 56.dp * m) m else (m + 1) / 2
        val rows = (m + perRow - 1) / perRow
        val rowH = listOf(52.dp, 68.dp, 88.dp, 120.dp, 150.dp)[state.padianoSize]
        val monoFace = Mono  // read here: a resource font can only be loaded while composing
        // MM-P17: the slime's drips sway while a slot sounds
        val sway = slimeSway(fingers.isNotEmpty() || held.isNotEmpty())
        Canvas(
            Modifier
                .fillMaxWidth()
                .padding(end = 6.dp, bottom = 6.dp)
                .height((rowH * rows).let { if (folded) foldedKeys(it) else it })
                .sticker(C.Ink, shadow = 5.dp, shadowColor = col)
                .tagged("chord-slots-$pad")
                .pointerInput(pad, n, oct, perRow, shown) {
                    fun at(o: Offset): Int? {
                        if (o.x < 0 || o.y < 0 || o.x > size.width || o.y > size.height) return null
                        val r = (o.y / (size.height / rows.toFloat())).toInt().coerceIn(0, rows - 1)
                        val c = (o.x / (size.width / perRow.toFloat())).toInt().coerceIn(0, perRow - 1)
                        val d = r * perRow + c
                        return shown.getOrNull(d)
                    }
                    awaitEachGesture {
                        val active = HashMap<PointerId, Int>()
                        // MM-P106 (Dec 16, the review found the flick fired while playing): picking is its own mode
                        if (state.smashPicking) {
                            val d0 = awaitFirstDown(requireUnconsumed = false)
                            d0.consume()
                            at(d0.position)?.let { state.smashPick(pad, it) }
                            waitForUpOrCancellation()
                            return@awaitEachGesture
                        }
                        // Dec 16 (critical review CR-3): if the boxes change under a held chord (Smash, the octave),
                        // this gesture is cancelled; the finally still lets every held chord go
                        try {
                        do {
                            val ev = awaitPointerEvent()
                            for (c in ev.changes) {
                                val cur = active[c.id]
                                val j = if (c.pressed) at(c.position) else null
                                if (j != cur) {
                                    if (cur != null) state.slotUp(pad, cur)
                                    if (j != null) { state.slotDown(pad, j, oct); active[c.id] = j } else active.remove(c.id)
                                }
                                c.consume()
                            }
                            fingers = active.values.toSet()
                        } while (ev.changes.any { it.pressed })
                        } finally {
                            for (j in active.values) state.slotUp(pad, j)
                            fingers = emptySet()
                        }
                    }
                },
        ) {
            val w = size.width / perRow
            val h = size.height / rows
            val u = Slime.unitFor(h, w)
            val band = Slime.bandDepth(u)
            for ((d, j) in shown.withIndex()) {
                val x = (d % perRow) * w
                val y = (d / perRow) * h
                val down = j in fingers || j in held
                drawRect(if (down) col else lerp(C.Card2, col, .22f), topLeft = Offset(x + 3f, y + 3f), size = Size(w - 6f, h - 6f))
                if (j in held) drawRect(C.Yellow, topLeft = Offset(x + 5f, y + h - 13f), size = Size(w - 10f, 8f))
                drawRect(C.Black, topLeft = Offset(x + 2f, y + 2f), size = Size(w - 4f, h - 4f), style = Stroke(width = 3f))
                // the chord's name and number sit under the slime's band, in the lower half where the drips stay clear
                drawText(tm, names.getOrElse(j) { "" }, topLeft = Offset(x + 8f, y + maxOf(h * .5f, band + 14f)),
                    style = TextStyle(color = if (down) ink(col) else C.Cream, fontSize = 15.sp, fontWeight = FontWeight.Black))
                drawText(tm, "${j + 1}", topLeft = Offset(x + w - 18f, y + band + 2f), style = TextStyle(color = C.Dim, fontSize = 9.sp, fontFamily = monoFace))
                // MM-P102: a picked box wears a lime corner while every box shows
                if (!smashed && j in picks) drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x + 3f, y + h - 3f); lineTo(x + 3f + h * .28f, y + h - 3f); lineTo(x + 3f, y + h - 3f - h * .28f); close() }, C.Lime)
            }
            // MM-P17: one run of slime along the top of each row of slots (the count of drips is for every row)
            var drips = 0
            for (r in 0 until rows) {
                val cells = (r * perRow until minOf(m, (r + 1) * perRow)).map { d ->
                    val j = shown[d]
                    val x = (d % perRow) * w
                    Slime.Cell(x + 3f, x + w - 3f, Theory.families(0, j, state.chordMode, P.scale, P.root), j in fingers || j in held)
                }
                // MM-P153: one drip per chord, one layer
                drips += with(Slime) { slimeRun(cells, r * h + 3f, u, seed = 7 + r, sway = sway.value, one = true) }
            }
            Slime.drawn["chord-slots-$pad"] = drips
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp, end = 6.dp)) {
        Note("${state.chordMode.substring(4)} in ${Theory.NN[P.root]}" + (if (oct != 0) ", ${if (oct > 0) "+" else ""}$oct octave" else "") +
            (if (!state.chordPlay) " · showing" else "") +
            (if (state.smashPicking) " · tap boxes to pick them" else if (picks.isEmpty()) "" else if (smashed) " · ${picks.size} of $n" else " · ${picks.size} picked"), modifier = Modifier.weight(1f))
        // MM-P106: Pick turns taps into picking; MM-P102: Smash down to the picks, Unsmash back to every box
        Btn("Pick chords", { state.smashPicking = !state.smashPicking }, on = state.smashPicking, onColor = C.Lime, small = true, tag = "smash-pick-$pad")
        if (picks.isNotEmpty()) Btn(if (smashed) "Unsmash" else "Smash", { state.switchSmash(pad) }, on = smashed, onColor = C.Lime, small = true, tag = "smash-$pad")
    }
}

/** Squares: one row of small squares; light for white-key notes, dark for black-key ones. */
@Composable
fun PadianoSquares(state: AppState, pad: Int, col: Color, base: Int, folded: Boolean = false) {
    val P = state.project
    var fingers by remember(pad) { mutableStateOf(setOf<Int>()) }
    val origin = remember { Origin() }
    val one = (base until base + state.padianoN).filter { !state.inKeyOnly || P.scale == "Chromatic" || Theory.inScale(it, P.scale, P.root) }
    if (one.isEmpty()) return
    // extra rows carry on up from where the row below ends, the highest on top (note #20: no notes repeated across rows)
    val octs = state.padianoRows
    val run = run {
        val want = one.size * octs
        val out = ArrayList<Int>(want)
        var n = one.first()
        while (out.size < want && n <= Theory.ROLL_HI) { if (!state.inKeyOnly || P.scale == "Chromatic" || Theory.inScale(n, P.scale, P.root)) out.add(n); n++ }
        out
    }
    val blocks = (octs - 1 downTo 0).map { o -> run.subList(minOf(o * one.size, run.size), minOf((o + 1) * one.size, run.size)) }.filter { it.isNotEmpty() }
    val notes = blocks.flatten()
    val tm = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val avail = maxWidth - 6.dp
        // as many squares in a row as fit at 22 dp or wider (XL: 30 dp); wrapped rows share the notes evenly
        val fit = maxOf(1, floor(avail / (if (state.padianoSize >= 3) 30.dp else 22.dp)).toInt())
        val sub = (one.size + fit - 1) / fit
        val perRow = (one.size + sub - 1) / sub
        val rows = sub * octs
        // Full (Nov 18): Keys mode's big targets, now a Padiano size
        val rowH = listOf(48.dp, 64.dp, 86.dp, 124.dp, 170.dp)[state.padianoSize]
        // the note at row r, column c: block r / sub, wrapped line r % sub of it
        fun noteAt(r: Int, c: Int): Int? {
            val b = blocks.getOrNull(r / sub) ?: return null
            val line = r % sub
            val inRow = if (line == sub - 1) one.size - line * perRow else perRow
            return if (c < 0 || c >= inRow) null else b.getOrNull(line * perRow + c)
        }
        val monoFace = Mono  // read here: a resource font can only be loaded while composing
        // MM-P17: the slime's drips sway while a chord sounds
        val sway = slimeSway(fingers.isNotEmpty() && state.chordMode != "off")
        val tAnim = if (state.face.teeth) rememberTeethAnim(fingers) else null  // MM-P142
        Canvas(
            Modifier
                .fillMaxWidth()
                .padding(end = 6.dp, bottom = 6.dp)
                .height((rowH * rows).let { if (folded) foldedKeys(it) else it })
                .sticker(C.Ink, shadow = 5.dp, shadowColor = col)
                .tagged("piano-keys-$pad")
                .trackOrigin(origin)
                .playNotes(state, pad, listOf(notes, perRow, sub), origin, { o ->
                    if (o.x < 0 || o.x > size.width || o.y < 0 || o.y > size.height) null
                    else {
                        val r = (o.y / (size.height / rows.toFloat())).toInt().coerceIn(0, rows - 1)
                        val c = (o.x / (size.width / perRow.toFloat())).toInt()
                        noteAt(r, c)
                    }
                }) { fingers = it },
        ) {
            val L = NoteLook(state, pad, fingers, notes)
            val w = size.width / perRow
            val h = size.height / rows
            // MM-P17: with chords on, each row of keys carries one run of slime along its top; the words sit below its band
            val slimeOn = state.chordMode != "off"
            val u = Slime.unitFor(h, w)
            val nameY = if (slimeOn) Slime.bandDepth(u) + 2f else 5f
            if (tAnim != null) { teethSquares(state, L, rows, perRow, sub, { r, c -> noteAt(r, c) }, col, tAnim, tm, monoFace, "piano-keys-$pad", sway.value); return@Canvas }
            for (r in 0 until rows) for (c in 0 until perRow) {
                val p = noteAt(r, c) ?: continue
                val i = (r % sub) * perRow + c
                val x = c * w
                val y = r * h
                val blk = isBlack(p)
                val inS = L.inScale(p)
                val fill = when {
                    p in L.down -> col
                    p in L.chord && L.playsChord -> lerp(col, C.Cream, .25f)
                    blk -> if (inS) lerp(C.Card2, col, .35f) else lerp(C.Ink, C.Paper, .5f)
                    else -> if (inS) lerp(C.Cream, col, .18f) else lerp(C.Cream, C.Ink, .5f)
                }
                drawRect(fill, topLeft = Offset(x + 2f, y + 2f), size = Size(w - 4f, h - 4f))
                // the in-scale bar along the bottom (with chords on the slime above says the chord's families instead)
                if (!slimeOn && !L.chromatic && inS && p !in L.down) drawRect(col, topLeft = Offset(x + 4f, y + h - 9f), size = Size(w - 8f, 5f))
                if (L.isRoot(p)) drawCircle(C.Pink, radius = minOf(w, h) * .11f, center = Offset(x + w / 2, y + h * .62f))
                // MM-P25: a held chord's other notes get the pink ring in Chords too (as Show did), so single notes can be picked out
                if (p in L.chord) drawRect(C.Pink, topLeft = Offset(x + 3f, y + 3f), size = Size(w - 6f, h - 6f), style = Stroke(width = 5f))
                if (p in L.holding) drawRect(C.Yellow, topLeft = Offset(x + 4f, y + 4f), size = Size(w - 8f, 8f))
                drawRect(C.Black, topLeft = Offset(x + 1f, y + 1f), size = Size(w - 2f, h - 2f), style = Stroke(width = 2.5f))
                if (Theory.pcOf(p) == 0 || L.isRoot(p) || i == 0) {
                    drawText(tm, Theory.noteName(p), topLeft = Offset(x + 4f, y + nameY),
                        style = TextStyle(color = if (blk && p !in L.down) C.Cream else C.Ink, fontSize = 9.sp, fontFamily = monoFace, fontWeight = FontWeight.Bold))
                }
            }
            if (slimeOn) for (r in 0 until rows) {
                val cells = ArrayList<Slime.Cell>()
                for (c in 0 until perRow) {
                    val p = noteAt(r, c) ?: continue
                    val fam = Theory.families(p, Theory.setIndexOfKey(p, state.chordMode, P.scale, P.root), state.chordMode, P.scale, P.root)
                    cells.add(Slime.Cell(c * w + 2f, (c + 1) * w - 2f, fam, p in L.down))
                }
                // MM-P153: one drip per chord key, one layer
                if (cells.isNotEmpty()) with(Slime) { slimeRun(cells, r * h + 2f, u, seed = 7 + r, sway = sway.value, name = if (r == rows - 1) "piano-keys-$pad" else null, one = true) }
            }
        }
    }
    Note(
        "${Theory.NN[P.root]} ${P.scale.lowercase()} · " + (if (state.chordMode == "off") "single notes" else chordName(state.chordMode).lowercase() + if (state.chordPlay) ", playing" else ", showing") +
            " · ${Theory.noteName(run.first())} to ${Theory.noteName(run.last())}" + (if (octs > 1) " · $octs rows" else "") + if (state.inKeyOnly) " · in key" else "",
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** Keys: the piano, two octaves around the sound's own pitch, about an octave and a half on screen. */
@Composable
fun PadianoKeys(state: AppState, pad: Int, col: Color, keysHeight: Dp) {
    val P = state.project
    val whites = (Theory.ROLL_LO..Theory.ROLL_HI).filter { !isBlack(it) }
    var start by remember(pad) { mutableIntStateOf(-1) }
    // one canvas per row (rows up are an octave higher each), each with its own fingers and place on screen
    val fingersBy = remember(pad) { androidx.compose.runtime.mutableStateMapOf<Int, Set<Int>>() }
    val origins = remember { List(3) { Origin() } }
    val octs = state.padianoRows
    val tm = rememberTextMeasurer()
    // Nov 21 video 2: one keyboard everywhere. In the panel Look the keys are the synth's: engraved cream whites,
    // bakelite blacks, amber under a finger; the pad's color still marks the key's notes.
    val panel = UiLook.panel
    val wc = if (panel) Hw.Engrave else C.Cream
    val bc = if (panel) Hw.Bake else C.Ink
    val wDown = if (panel) Hw.Amber else col
    val bDown = if (panel) Hw.Brass else col
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val avail = maxWidth - 6.dp
        val wk = maxOf(if (state.padianoSize >= 3) 44.dp else 34.dp, avail / whites.size)
        val visible = floor(avail / wk).toInt().coerceIn(1, whites.size)
        val maxStart = whites.size - visible
        val first = if (start < 0) (whites.indexOf(0) - 2).coerceIn(0, maxStart) else start.coerceIn(0, maxStart)
        val shown0 = whites.subList(first, first + visible)
        Column {
            Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("Oct−", { start = (first - 7).coerceAtLeast(0) }, small = true, tight = true, enabled = first > 0, tag = "pkeys-octdown-$pad")
                Btn("◀", { start = (first - 3).coerceAtLeast(0) }, small = true, enabled = first > 0)
                Btn("▶", { start = (first + 3).coerceAtMost(maxStart) }, small = true, enabled = first < maxStart)
                Btn("Oct+", { start = (first + 7).coerceAtMost(maxStart) }, small = true, tight = true, enabled = first < maxStart, tag = "pkeys-octup-$pad")
            }
            for (o in octs - 1 downTo 0) {
                // each row up starts on the white key after the row below ends (note #20)
                val from = (first + o * visible).coerceAtMost(whites.size - 1)
                val shown = whites.subList(from, minOf(from + visible, whites.size))
                val monoFace = Mono  // read here: a resource font can only be loaded while composing
                val tAnim = if (state.face.teeth) rememberTeethAnim(fingersBy[o] ?: emptySet()) else null  // MM-P142
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp, bottom = 6.dp)
                        .height(keysHeight)
                        .sticker(C.Ink, shadow = 6.dp, shadowColor = col)
                        .tagged(if (o == 0) "piano-keys-$pad" else "piano-keys-$pad-r$o")
                        .trackOrigin(origins[o])
                        .playNotes(state, pad, listOf(first, visible, o), origins[o], { at ->
                            val ww = size.width / visible.toFloat()
                            val bh = size.height * .6f
                            if (at.x < 0 || at.x > size.width || at.y < 0 || at.y > size.height) null
                            else {
                                // the top row can be shorter than the others near the highest note: never reach past its end
                                val wi = floor(at.x / ww).toInt().coerceIn(0, shown.size - 1)
                                val edge = (at.x / ww) - wi
                                val left = shown[wi] - 1
                                val right = shown[wi] + 1
                                when {
                                    at.y < bh && edge < .3f && wi > 0 && isBlack(left) -> left
                                    at.y < bh && edge > .7f && wi < shown.size - 1 && isBlack(right) -> right
                                    else -> shown[wi]
                                }
                            }
                        }) { fingersBy[o] = it },
                ) {
                    val L = NoteLook(state, pad, fingersBy[o] ?: emptySet(), (shown.first()..shown.last() + 1).toList())
                    val ww = size.width / visible
                    val bh = size.height * .6f
                    val bw = ww * .6f
                    if (tAnim != null) { teethKeysRow(state, L, shown, visible, ww, bh, bw, octs > 1 && o == octs - 1, col, tAnim, tm, monoFace, if (o == 0) "piano-keys-$pad" else "piano-keys-$pad-r$o"); return@Canvas }
                    shown.forEachIndexed { i, p ->
                        val x = i * ww
                        val inS = L.inScale(p)
                        val root = L.isRoot(p)
                        val fill = when {
                            p in L.down -> wDown
                            p in L.chord && L.playsChord -> lerp(col, wc, .25f)
                            root -> lerp(wc, col, .5f)
                            L.chromatic -> wc
                            inS -> lerp(wc, col, .14f)
                            else -> lerp(wc, bc, .5f)
                        }
                        drawRect(fill, topLeft = Offset(x, 0f), size = Size(ww, size.height))
                        if (panel) drawRect(Color.Black.copy(alpha = .3f), topLeft = Offset(x, size.height - 5.dp.toPx()), size = Size(ww, 5.dp.toPx()))
                        if (!L.chromatic && inS && p !in L.down) drawRect(Brush.verticalGradient(listOf(Color.Transparent, col.copy(alpha = .55f)), startY = size.height * .55f, endY = size.height), topLeft = Offset(x, size.height * .55f), size = Size(ww, size.height * .45f))
                        if (root) drawCircle(C.Pink, radius = ww * .13f, center = Offset(x + ww / 2, size.height - ww * .55f))
                        if (p in L.chord) {
                            if (!L.playsChord) drawRect(C.Pink.copy(alpha = .28f), topLeft = Offset(x, 0f), size = Size(ww, size.height))
                            drawRect(C.Pink, topLeft = Offset(x + 3f, 3f), size = Size(ww - 6f, size.height - 6f), style = Stroke(width = 5f))
                        }
                        if (p in L.holding) drawRect(C.Yellow, topLeft = Offset(x + 3f, 3f), size = Size(ww - 6f, 10f))
                        drawRect(C.Black, topLeft = Offset(x, 0f), size = Size(ww, size.height), style = Stroke(width = 3f))
                        if (Theory.pcOf(p) == 0 || root) {
                            drawText(tm, Theory.noteName(p), topLeft = Offset(x + 4f, size.height - 34f),
                                style = TextStyle(color = C.Ink, fontSize = 10.sp, fontFamily = monoFace, fontWeight = FontWeight.Bold))
                        }
                    }
                    for (i in 0 until visible - 1) {
                        val b = shown[i] + 1
                        if (!isBlack(b)) continue
                        val x = (i + 1) * ww - bw / 2
                        val inS = L.inScale(b)
                        val fill = when {
                            b in L.down -> bDown
                            b in L.chord && L.playsChord -> lerp(col, bc, .2f)
                            L.isRoot(b) -> lerp(bc, col, .65f)
                            L.chromatic -> bc
                            inS -> lerp(bc, col, .3f)
                            else -> lerp(bc, C.Paper, .6f)
                        }
                        drawRect(C.Black, topLeft = Offset(x + 3f, 3f), size = Size(bw, bh))
                        drawRect(fill, topLeft = Offset(x, 0f), size = Size(bw, bh))
                        if (b in L.holding) drawRect(C.Yellow, topLeft = Offset(x + 3f, 3f), size = Size(bw - 6f, 10f))
                        if (!L.chromatic && inS && b !in L.down) drawRect(col, topLeft = Offset(x + 3f, bh - 8f), size = Size(bw - 6f, 5f))
                        if (L.isRoot(b)) drawCircle(C.Pink, radius = bw * .16f, center = Offset(x + bw / 2, bh - bw * .45f))
                        if (b in L.chord) drawRect(C.Pink, topLeft = Offset(x + 2f, 2f), size = Size(bw - 4f, bh - 4f), style = Stroke(width = 5f))
                        drawRect(if (!L.chromatic && !inS) C.Empty else C.Black, topLeft = Offset(x, 0f), size = Size(bw, bh), style = Stroke(width = 3f))
                    }
                }
            }
            Note(
                "${Theory.NN[P.root]} ${P.scale.lowercase()} · " + (if (state.chordMode == "off") "single notes" else chordName(state.chordMode).lowercase() + if (state.chordPlay) ", playing" else ", showing") +
                    " · ${Theory.noteName(shown0.first())} to ${Theory.noteName(whites[minOf(first + octs * visible, whites.size) - 1])}" + if (octs > 1) " · $octs rows" else "",
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * A filter and resonance for one pad only, to play while you play: slide left to close the cutoff,
 * up for more resonance. Lift and it opens again, unless Stay is on.
 */
@Composable
fun PadFilterStrip(state: AppState, pad: Int, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 58.dp) {
    val k = state.project.kit[pad]
    val col = if (k.isEmpty()) C.Teal else padColor(Color(state.lib.colorOf(k)))
    val at = state.padFilt[pad]
    val stay = pad in state.padFiltStay
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            T("FILTER", size = 12.sp, color = if (at != null) C.Yellow else C.Dim, spacing = .1.em)
            Note(if (at == null) "open · pad ${pad + 1} ${state.lib.titleOf(k).lowercase()} only" else "cut ${(at.first * 100).toInt()} · res ${(at.second * 100).toInt()}", color = if (at != null) C.Cream else C.Dim, modifier = Modifier.weight(1f))
            Btn(if (stay) "Stay on" else "Stay", { state.switchFiltStay(pad) }, on = stay, onColor = C.Teal, small = true, tag = "pfilt-stay-$pad")
            if (stay && at != null) Btn("Open", { state.openPadFilter(pad) }, small = true, tag = "pfilt-open-$pad")
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .padding(end = 6.dp, bottom = 5.dp)
                .sticker(C.Well, shadow = 5.dp, shadowColor = col)
                .tagged("pfilt-$pad")
                .pointerInput(pad) {
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        fun send(p: Offset, on: Boolean) {
                            val x = (p.x / size.width).coerceIn(0f, 1f)
                            val y = 1f - (p.y / size.height).coerceIn(0f, 1f)
                            state.padFilter(pad, x, y, on)
                        }
                        send(d.position, true)
                        d.consume()
                        var last = d.position
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == d.id } ?: e.changes.first()
                            if (!c.pressed) break
                            if (c.positionChange() != Offset.Zero) { last = c.position; send(c.position, true) }
                            c.consume()
                        }
                        send(last, false)
                    }
                },
        ) {
            // a dark-to-bright ramp: left is muffled, right is open
            drawRect(Brush.horizontalGradient(listOf(lerp(C.Ink, col, .15f), lerp(C.Ink, col, .55f))))
            for (i in 1..7) drawLine(C.Card2, Offset(size.width * i / 8, 0f), Offset(size.width * i / 8, size.height), strokeWidth = 1.5f)
            if (at != null) {
                val cx = at.first * size.width
                val cy = (1f - at.second) * size.height
                drawRect(C.Black.copy(alpha = .45f), topLeft = Offset(cx, 0f), size = Size(size.width - cx, size.height))
                drawLine(C.Pink, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 4f)
                drawCircle(C.Pink, radius = 16f, center = Offset(cx, cy))
                drawCircle(C.Cream, radius = 16f, center = Offset(cx, cy), style = Stroke(width = 4f))
            }
        }
    }
}
