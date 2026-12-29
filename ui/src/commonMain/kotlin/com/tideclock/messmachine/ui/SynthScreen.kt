package com.tideclock.messmachine.ui

import com.tideclock.messmachine.platform.fmt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.snapOn
import com.tideclock.messmachine.switchSnap
import com.tideclock.messmachine.snapGlideOn
import com.tideclock.messmachine.firstFreePad
import com.tideclock.messmachine.grainChoices
import com.tideclock.messmachine.grainScratchFrom
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.tideclock.messmachine.synthShown
import com.tideclock.messmachine.engine.Snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Synth
import com.tideclock.messmachine.engine.Theory

/**
 * The Synth tab (SE-11): the synth on the selected pad, or the scratch synth (Project.SCRATCH, a 65th pad in no
 * bank) when that pad has none. Simple shows the knobs that matter most, Full every knob in groups (Synthipad is
 * gone, Nov 22). The tile on the left is the synth's pad: tap to play it, swipe it like a grid pad
 * (HotKeys), the same swipe again closes what it opened. The keyboard is the Padiano, the same one as on the pads.
 */
@Composable
fun SynthScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val P = state.project
    val sel = P.sel
    val scratch = state.synthScratch || state.synthOn(sel) == null
    val pad = if (scratch) Project.SCRATCH else sel
    val sp = state.synthOn(pad) ?: return
    // a phone held wide or a foldable has room for To pad beside the synth's name; a narrow phone keeps its own row
    val wideSynth = screenWidthDp() >= 560
    // MM-P164 (Dec 20): the synth's controls fold to one slim line, its pad (the creature, still playable) and its readout
    // (which pad and preset); the Padiano under it stays and moves up
    val folded = state.folds.folded(com.tideclock.messmachine.Folds.SYNTH)
    ScrollPane(hPad = 12.dp, vPad = 0.dp) {
        if (folded) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp, end = 4.dp).tagged("folded-synth"), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SynthPadTile(state, pad, sp, small = true)
                Column(Modifier.weight(1f)) {
                    T((if (scratch) "Scratch" else "Pad ${pad + 1}") + " · " + kindShort(sp.kind), size = 11.sp, color = C.Dim, spacing = .06.em, lines = 1)
                    T(sp.name, size = 14.sp, color = C.Yellow, lines = 1, modifier = Modifier.tagged("folded-synth-name"))
                }
                FoldTab(state, com.tideclock.messmachine.Folds.SYNTH, "fold-synth")
            }
            if (!state.synthKeysHidden) PianoKeyboard(state, pad, close = false)
            T(" ", size = 30.sp)
            return@ScrollPane
        }
        // Nov 22 (second video, Tyler: "a ludicrous amount of space at the top"): the synth's pad plays it, and beside it
        // two short rows: which synth and its preset share one, Simple or Full and the mode slide under them
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SynthPadTile(state, pad, sp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // which synth this page shows: the scratch one or any pad's (note #12)
                    Select(
                        if (scratch) "Scratch" else "Pad ${pad + 1}",
                        // MM-P19: the short names
                        listOf(-1 to "Scratch synth") + state.synthPads().map { it to "Pad ${it + 1} · ${state.shortOf(P.kit[it])}" },
                        { if (it < 0) state.synthScratch = true else { state.synthScratch = false; state.selectPad(it, false) } },
                        // Fix list D16: on a narrow phone Scratch gets an even share, so its word is not cut to "SCRA..."
                        modifier = Modifier.weight(1f), tag = "synth-pad", tight = scratch && !wideSynth,
                    )
                    Select(
                        sp.name,
                        sp.kind.presets.map { it.name to it.name },
                        { n -> sp.kind.presets.firstOrNull { it.name == n }?.let { state.loadSynthPreset(pad, it) } },
                        modifier = Modifier.weight(if (scratch && !wideSynth) 1f else 1.5f), tag = if (scratch) "nosynth-preset" else "synth-preset", tight = scratch && !wideSynth,
                    )
                    // the same synth as a Padiano on the pad grid, next to your other pads (note #11)
                    if (!scratch) Btn("Pads", { state.padianoOnGrid(pad) }, small = true, tight = true, tag = "synth-to-pads", icon = "Keys")
                    // Nov 24 (Tyler's video: "I absolutely despise this row"): the scratch synth's To pad and Over buttons
                    // sit up here beside Scratch and the preset, not on a row of their own. MM-P178 (Dec 22, Tyler: "over six
                    // and to the other one available up there, that way we don't lose all this space"): on every phone now,
                    // the size of the Simple / Full and mode keys; the row they had on a narrow phone went to the creature
                    if (scratch) ScratchToPad(state, compact = !wideSynth)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val full = state.synthView == "full"
                    // (the fold tab ends this row: the top row is full of pickers on a phone)
                    // MM-P251 (Dec 28): Simple / Full is one switch key (lamp lit = Full), so the mode stops beside it get
                    // a thumb's width on a Fold's cover; the tags stay for the tests and MIDI
                    // (the key's tag names what a tap does: "synthview-full" while Simple shows, "synthview-simple" while Full does)
                    Box(Modifier.tagged("synthview-chips")) {
                        Btn(if (full) "Full" else "Simple", { state.synthView = if (full) "simple" else "full" }, on = full, small = true, tight = true,
                            icon = if (full) "Full" else "Simple", tag = if (full) "synthview-simple" else "synthview-full")
                    }
                    sp.kind.params.firstOrNull { it.id == "mode" }?.let { mp ->
                        val m = sp.get("mode").toInt().coerceIn(0, mp.choices.size - 1)
                        PickSlider(mp.choices.map { it to it }, m, { state.setSynth(pad, "mode", it.toDouble(), true) }, Modifier.weight(1f),
                            tags = mp.choices.indices.map { "synthmode-$it" }, tag = "synthmode-chips", onColor = C.Yellow,
                            wrap = false)  // Fix list E2: the compact row beside the tile (MM-P178) stays one row
                    }
                    FoldTab(state, com.tideclock.messmachine.Folds.SYNTH, "fold-synth")
                }
            }
        }
        // what kind of synth, as one slider (Nov 22). Switching starts from that kind's first preset; Undo brings the
        // old one back. MM-P179 (Dec 22): Grain is always there; on Scratch it first asks which sound to read
        val kinds = Synth.KINDS.toList()
        var grainAsk by remember { mutableStateOf(false) }
        if (!scratch && grainAsk) grainAsk = false
        PickSlider(kinds.map { kindShort(it) to it.name }, kinds.indexOf(sp.kind), { i -> val k = kinds[i]
                if (scratch && k == Synth.GRAIN) { if (sp.kind != k) grainAsk = true }
                else { grainAsk = false; if (sp.kind != k) state.loadSynthPreset(pad, k.presets.first()) } },
            Modifier.padding(bottom = 8.dp, end = 4.dp), tags = kinds.map { if (scratch) "scratchkind-${it.id}" else "synthkind-${it.id}" }, tag = "synthkind-chips", onColor = C.Yellow)
        if (grainAsk) GrainAsk(state, { grainAsk = false })
        // the model choice some kinds have (drums' kit, the plucked string's body)
        sp.kind.params.firstOrNull { it.id == "model" }?.let { mp ->
            Wrap(Modifier.padding(bottom = 10.dp).tagged("synthmodel-chips")) {
                for ((i, n) in mp.choices.withIndex()) Btn(n, { state.setSynth(pad, "model", i.toDouble(), true) }, on = sp.get("model").toInt() == i, onColor = C.Yellow, small = true, icon = if (n == "Hat") "Closed hat" else n, tag = "synthmodel-$i")
            }
        }
        // SE-15: a granular synth reads one of the mess's sounds
        if (sp.kind == Synth.GRAIN) {
            val srcs = state.grainChoices().map { it.first }
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T("GRAINS OF", size = 11.sp, color = C.Dim, spacing = .1.em)
                if (srcs.isEmpty()) Note("No sounds on pads yet.", modifier = Modifier.weight(1f))
                else Select(state.lib.titleOf(sp.src).ifEmpty { "Pick a sound" }, srcs.map { it to state.lib.titleOf(it) }, { k -> state.setGrainSource(pad, k) }, modifier = Modifier.weight(1f), tag = "grain-src")
            }
        }
        val keys = @Composable { if (!state.synthKeysHidden) PianoKeyboard(state, pad, close = false) }
        // Nov 29 (Tyler: "packed too loosely"): one flow of fixed-width knobs, each section's name a small cell inline,
        // so a wide screen fills its rows instead of spreading four knobs across it
        if (state.synthView == "full") {
            // MM-P21 (Dec 8): the Analog synth's Full view is the UFO over the objects; the knobs left under them are
            // the ones no object shows (the Voice keys and knobs stay as they were)
            val analog = sp.kind == Synth.ANALOG
            if (analog) SynthFullObjects(state, pad, sp)
            Wrap(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), gap = 4.dp) {
                for (g in sp.kind.params.map { it.group }.distinct()) {
                    val ps = sp.kind.params.filter { it.group == g && it.id != "mode" && it.id != "model" && !(analog && it.id in FULL_OBJ_IDS) }
                    if (ps.isEmpty()) continue
                    androidx.compose.foundation.layout.Box(Modifier.width(40.dp).height(76.dp).tagged("knobs-${g.lowercase().replace(' ', '-')}-chips"),
                        contentAlignment = Alignment.CenterStart) {
                        T(g.uppercase(), size = 10.sp, color = C.Yellow, spacing = .08.em, lines = 3)
                    }
                    for (pm in ps) KnobCell(state, pad, sp, pm)
                }
            }
        } else if (hasBody(sp.kind)) {
            // MM-P20 (Dec 7) made the Analog synth's Simple knobs objects; MM-P98 (Dec 16) joins each engine's parts into
            // one body (Grain keeps its knobs)
            SynthBody(state, pad, sp)
            // the Simple controls the body does not draw stay knobs under it (FM: Ratio, Attack, Decay, Release)
            val rest = sp.kind.params.filter { it.simple && it.id != "mode" && it.id != "model" && it.id !in bodyIds(sp) }
            if (rest.isNotEmpty()) Wrap(Modifier.fillMaxWidth().tagged("knobs-simple-chips"), gap = 4.dp) { for (pm in rest) KnobCell(state, pad, sp, pm) }
        } else Wrap(Modifier.fillMaxWidth().tagged("knobs-simple-chips"), gap = 4.dp) {
            for (pm in sp.kind.params.filter { it.simple && it.id != "mode" && it.id != "model" }) KnobCell(state, pad, sp, pm)
        }
        keys()
        T(" ", size = 30.sp)
    }
}

/**
 * The synth's own pad (Nov 21 video 2): a pad tile on the Synth page. Tap plays the synth's own note; a swipe does
 * what HotKeys says, as on the grid (Edit, FX, Mute, Padiano folds the keys away), and the same swipe closes it.
 */
@Composable
private fun SynthPadTile(state: AppState, pad: Int, sp: Synth.Patch, small: Boolean = false) {
    val k = state.project.kit.getOrNull(pad).orEmpty()
    val col = padColor(Color(state.lib.colorOf(k)))
    var down by remember { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect { state.synthTilePad = pad }
    val muted = k in state.project.mutes
    Box(
        Modifier
            .size(((if (small) 48 else 76) * UiLook.big).dp)
            // MM-P168: it pulses when it sounds, like every pad
            .padPulse(state, pad)
            .bakelite(on = down, lamp = col, pressed = down, tint = col.copy(alpha = if (down) .9f else .55f))
            .tagged("synth-tile")
            // tap plays the synth's own note; a quick swipe is read by the app's touch watcher (watchTouches), the same
            // way as a grid pad's, and does what HotKeys says
            .pointerInput(pad) {
                awaitEachGesture {
                    val d = awaitFirstDown()
                    d.consume()
                    down = true
                    state.pianoDown(pad, 0)
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        c.consume()
                        if (!c.pressed) break
                    }
                    state.pianoUp(pad, 0)
                    down = false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Nov 22 (Tyler: "the scratch vowel pad can definitely come out"): the pickers beside it already say which synth
        // and which preset, so the pad shows its kind's icon, big
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icons.named(sp.kind.name)?.let { InlayIcon(it, if (small) 34.rdp else 52.rdp, true, sp.kind.name) }
            if (muted && !small) T("MUTED", size = 9.sp, color = C.Pink, lines = 1, family = Stencil)
        }
    }
}

/**
 * MM-P179: "Grain which sound?" under the kinds on the scratch synth: your pads' sounds, then your takes. A pick turns
 * the scratch synth into a Grain reading it; Cancel keeps the synth as it was.
 */
@Composable
private fun GrainAsk(state: AppState, close: () -> Unit) {
    val choices = state.grainChoices()
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp, end = 4.dp).background(C.Card, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
        .border(2.dp, C.Yellow, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(8.dp).tagged("grain-ask"),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("GRAIN WHICH SOUND?", size = 12.sp, color = C.Yellow, spacing = .08.em, lines = 1, modifier = Modifier.weight(1f))
            Btn("Cancel", close, small = true, tight = true, tier = Tier.Quiet, tag = "grain-ask-cancel")
        }
        if (choices.isEmpty()) Note("No sounds on pads and no takes yet. Put a sound on a pad or record one first.")
        else Wrap(Modifier.tagged("grain-ask-chips"), gap = 6.dp) {
            for ((i, c) in choices.withIndex()) Btn(c.second, { state.grainScratchFrom(c.first); close() }, small = true, tight = true, tag = "grain-ask-$i")
        }
    }
}

/** Short names so every kind fits in one row (Nov 22). */
fun kindShort(k: Synth.Kind): String = when (k.name.lowercase()) { "wavetable" -> "Wave"; "granular" -> "Grain"; "drums" -> "Drum"; else -> k.name }

/** Knobs four to a row; choice knobs show as a knob too, stepping through their choices. */
@Composable
private fun KnobCell(state: AppState, pad: Int, sp: Synth.Patch, pm: Synth.Param) {
    // Nov 29: the octave is a step, not a dial. Dec 19 review (CI 403's design check, 14 controls on Synth Full): the
    // octopus, as on the Padiano (tap or drag its top half for up, bottom half for down), in place of the Oct− / Oct+ pair
    if (pm.id == "oct") {
        val v = sp.get("oct").toInt()
        Column(Modifier.width(68.dp).height(76.dp).tagged("synth-oct-$pad"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
            Octopus("octave ${if (v > 0) "+$v" else "$v"}", v < pm.max.toInt(), v > pm.min.toInt(),
                { d -> val n = (v + d).coerceIn(pm.min.toInt(), pm.max.toInt()); if (n != v) state.setSynth(pad, "oct", n.toDouble(), true) },
                Modifier.width(60.dp).height(54.dp), tag = "synth-octopus-$pad")
            T(if (v > 0) "OCT +$v" else "OCT $v", size = 10.sp, color = C.Cream, family = Mono, lines = 1)
        }
        return
    }
    // Nov 29: Glide gets the same drawn switch as the keys' Glide (on at a short slide, off at none), beside its dial
    if (pm.id == "glide") {
        val on = sp.get("glide") > pm.min * 2
        Column(Modifier.width(68.dp).height(76.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Btn("Glide", { state.setSynth(pad, "glide", if (on) pm.min else .06, true) }, on = on, onColor = C.Teal, small = true, tight = true,
                icon = "Glide", tag = "synth-glide-$pad")
        }
    }
    // the MIDI map is up: touching a knob aims the next controller knob at it, and it shows what it has
    val here = com.tideclock.messmachine.MidiTarget("knob", pad, 0, pm.id)
    val badge = if (!state.midiMapOn) "" else if (state.midiCursor == here) "turn a knob" else state.midiMappedTo(here)
    // MM-P157: a pitch or speed knob carries a small Snap key under its value (the mess's pitch or speed Snap)
    val sk = Snap.kindOf(pm.id)
    Knob(pm, sp.get(pm.id), { x, c -> state.midiAim(here); state.setSynth(pad, pm.id, x, c) }, Modifier.width(68.dp), "knob-${pm.id}",
        onTap = { state.midiAim(here) }, badge = badge, shown = state.synthShown(pm, sp.get(pm.id)),
        snap = if (sk == 0) null else state.snapOn(sk), onSnap = { state.switchSnap(sk) }, glide = sk == 1 && state.snapGlideOn())
}

/**
 * MM-P157: the small Snap key next to a pitch or speed readout: lit yellow while Snap is on. Dec 19 review: the one Snap
 * key everywhere (the knobs, the readouts, the dock's pitch wheel, the wheel's settings), always the word "Snap".
 */
@Composable
fun SnapKey(on: Boolean, tag: String, modifier: Modifier = Modifier, glide: Boolean = false, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
    // MM-P175 (Dec 22): a pitch Snap key steps Off, Snap, Glide; Glide reads "Glide", lit teal
    val lit = if (on && glide) C.Teal else C.Yellow
    Box(
        modifier.heightIn(min = 24.dp).widthIn(min = 44.dp)
            .background(if (on) lit.copy(alpha = .22f) else Color.Transparent, shape)
            .border(1.dp, if (on) lit else C.Card2, shape)
            .clickable { onClick() }.tagged(tag).padding(horizontal = 4.dp)
            .semantics { stateDescription = if (!on) "off" else if (glide) "glide" else "snap" },
        contentAlignment = Alignment.Center,
    ) { T(if (on && glide) "Glide" else "Snap", size = 10.sp, color = if (on) lit else C.Dim, family = Mono, lines = 1) }
}

/**
 * A knob: drag up or right to turn it up (slow near the finger, the whole range over about 200 dp), double tap
 * for its default, hold to type a value. The arc shows where it is; the label under it says the value in words.
 */
@Composable
fun Knob(pm: Synth.Param, value: Double, set: (Double, Boolean) -> Unit, modifier: Modifier = Modifier, tag: String, onTap: () -> Unit = {}, badge: String = "",
         shown: String = pm.show(value), snap: Boolean? = null, onSnap: () -> Unit = {}, glide: Boolean = false) {
    var typing by remember { mutableStateOf(false) }
    val pos = pm.toKnob(value).toFloat()
    // the gestures are set up once per knob; these keep them reading today's value and pad
    val cur by rememberUpdatedState(value)
    val setNow by rememberUpdatedState(set)
    val tapNow by rememberUpdatedState(onTap)
    Column(modifier.tagged(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier.size(54.dp)
                .pointerInput(pm.id) {
                    detectTapGestures(onTap = { tapNow() }, onDoubleTap = { setNow(pm.def, true) }, onLongPress = { typing = true })
                }
                .pointerInput(pm.id, "drag") {
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        var k0 = pm.toKnob(cur)
                        var last = d.position
                        var moved = false
                        val span = 200.dp.toPx()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == d.id } ?: break
                            if (!c.pressed) break
                            val dx = c.position.x - last.x
                            val dy = last.y - c.position.y
                            if (!moved && kotlin.math.abs(c.position.y - d.position.y) + kotlin.math.abs(c.position.x - d.position.x) < 6.dp.toPx()) continue
                            moved = true
                            last = c.position
                            k0 = (k0 + (dx + dy) / span).coerceIn(0.0, 1.0)
                            setNow(pm.fromKnob(k0), false)
                            c.consume()
                        }
                        if (moved) setNow(pm.fromKnob(k0), true)
                    }
                },
        ) {
            val sw = 5.dp.toPx()
            val r = size.minDimension / 2 - sw
            val tl = Offset(center.x - r, center.y - r)
            drawArc(C.Card2, 135f, 270f, false, tl, Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round))
            val bipolar = pm.min < 0 && pm.max > 0 && pm.curve != Synth.CHOICE
            if (bipolar) {
                val mid = pm.toKnob(0.0).toFloat()
                val a0 = 135f + 270f * minOf(mid, pos)
                drawArc(C.Teal, a0, 270f * kotlin.math.abs(pos - mid), false, tl, Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round))
            } else drawArc(C.Teal, 135f, 270f * pos, false, tl, Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round))
            val a = (135.0 + 270.0 * pos) * (kotlin.math.PI / 180.0)
            drawLine(C.Cream, center, Offset(center.x + (r * .7f * kotlin.math.cos(a)).toFloat(), center.y + (r * .7f * kotlin.math.sin(a)).toFloat()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
        T(pm.name.uppercase(), size = 10.sp, color = C.Dim, spacing = .04.em, lines = 1)
        // while the MIDI map is up: the controller knob mapped here, in place of the value
        if (badge.isEmpty()) T(shown, size = 11.sp, color = C.Cream, lines = 1)
        else T(badge.uppercase(), size = 10.sp, color = C.Yellow, lines = 1, family = Mono)
        // Dec 19 review (CI 403's design check: the Synth screen had 14 controls, and SNAP keys on every pitch or speed
        // knob): the knob only shows its Snap, lit while on; hold the knob and its card has the Snap key
        if (snap != null) Box(Modifier.padding(top = 2.dp).heightIn(min = 16.dp).tagged("snap-${pm.id}"), contentAlignment = Alignment.Center) {
            T(if (snap && glide) "Glide" else "Snap", size = 10.sp, color = if (snap && glide) C.Teal else if (snap) C.Yellow else C.Dim.copy(alpha = .45f), family = Mono, lines = 1)
        }
    }
    if (typing) {
        var text by remember { mutableStateOf(if (pm.curve == Synth.CHOICE) "" else fmt(value.toDouble(), 3).trimEnd('0').trimEnd('.')) } // format-ok: number only
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(pm.name) },
            text = {
                Column {
                    if (pm.curve == Synth.CHOICE) for ((i, n) in pm.choices.withIndex()) TextButton({ set(pm.min + i, true); typing = false }) { Text(n) }
                    else OutlinedTextField(text, { text = it }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        supportingText = { Text("From ${pm.show(pm.min)} to ${pm.show(pm.max)}" + if (pm.unit == "%") ", as 0 to 1" else "") })
                    // a pitch or speed knob: its Snap (the mess's pitch or speed Snap) lives here
                    // (a plain dialog key like the card's others: the fitted SnapKey words never settle in a dialog's measure)
                    if (snap != null) TextButton(onSnap, Modifier.padding(top = 8.dp).tagged("snap-dlg-${pm.id}")) { Text(if (pm.id in Snap.PITCH_IDS) (if (!snap) "Snap: off (tap for Snap)" else if (glide) "Snap: Glide (tap for off)" else "Snap: on (tap for Glide)") else if (snap) "Snap: on (tap for off)" else "Snap: off (tap for on)") }
                }
            },
            confirmButton = { if (pm.curve != Synth.CHOICE) TextButton({ text.toDoubleOrNull()?.let { set(pm.clamp(it), true) }; typing = false }) { Text("Set") } },
            dismissButton = { TextButton({ typing = false }) { Text("Cancel") } },
        )
    }
}

/**
 * The scratch synth onto a pad (Nov 22). MM-P177 (Dec 22, Tyler: "I almost never want to replace a pad ... if there aren't
 * any free pads it won't go forward to the next one"): To pad takes the first free pad in the bank on screen, then the
 * next banks round to it ("To pad 23"), in one tap. Over replaces the picked pad, two taps ("Over 6", then "Replace 6?");
 * it shows while the picked pad has a sound, and it is the only key once every pad is full. [compact]: a narrow phone's
 * top row, where the words stack in two short lines.
 */
@Composable
fun ScratchToPad(state: AppState, compact: Boolean = false) {
    val P = state.project
    val sel = P.sel
    val free = state.firstFreePad()
    if (free >= 0) ToPadKey(if (compact) "TO PAD\n${free + 1}" else "To pad ${free + 1}", { state.scratchToPad(free) }, "synth-new-empty", compact)
    val selFull = P.kit.getOrNull(sel).orEmpty().isNotEmpty()
    val armed = state.replaceArmed == sel
    if (selFull) ToPadKey(if (armed) (if (compact) "REPLACE\n${sel + 1}?" else "Replace ${sel + 1}?") else (if (compact) "OVER\n${sel + 1}" else "Over ${sel + 1}"),
        { if (armed) { if (state.replaceReady()) { state.replaceArmed = -1; state.scratchToPad(sel) } } else state.armReplace(sel) }, "synth-new-here", compact, on = armed)
}

/**
 * MM-P178: To pad and Over as keys the height of the Simple / Full keys beside them (40 dp), never under 44 dp wide.
 * Fix list D16: they are keys, drawn like every key (the bakelite cap of the panel Look, Btn's sticker in Classic): To pad
 * in the Places purple (it sends the synth to a pad, like the Synth tab's own colour), Over quiet until armed, then lit
 * red. On a narrow phone the words stack in two short lines on the same cap.
 */
@Composable
private fun ToPadKey(text: String, onClick: () -> Unit, tag: String, compact: Boolean, on: Boolean = false) {
    val over = tag == "synth-new-here"
    val fam = if (over) null else Family.Places
    val tier = if (over && !on) Tier.Quiet else Tier.Normal
    if (!compact || !UiLook.panel) {
        Btn(text.replace("\n", " "), onClick, Modifier.heightIn(min = 40.dp).widthIn(min = 44.dp), on = if (over) on else null, onColor = C.Riot, small = true, tight = true, tag = tag,
            family = fam, tier = tier)
        return
    }
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val tint = fam?.color
    val ink = if (tint != null) capInk(tint) else if (tier == Tier.Quiet) Hw.Engrave.copy(alpha = .6f) else Hw.Engrave
    Box(Modifier.heightIn(min = (40f.rdp.value * UiLook.big + UiLook.lip.value).dp).widthIn(min = 44.dp)
        .offset(0.dp, if (pressed) 2.dp else 0.dp)
        .bakelite(on, lampFor(tag, C.Riot, false), pressed, lamped = over, tint = tint, fill = tint != null)
        .clickable(src, indication = null) { onClick() }.tagged(tag)
        .padding(start = 4.dp, end = 4.dp, top = 3.dp, bottom = 3.dp + UiLook.lip),
        contentAlignment = Alignment.Center) {
        FitT(text, size = 11.sp, color = ink, family = Block, weight = androidx.compose.ui.text.font.FontWeight.Black, lines = 2, center = true)
    }
}
