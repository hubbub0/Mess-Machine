package com.tideclock.messmachine.ui

import kotlin.math.pow

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.FX_STRIP
import com.tideclock.messmachine.PACK_STRIPS

/**
 * The FannyPack (build 85, Tyler's idea): everything packed on one sound, dropped under its row of pads. It holds
 * only the strips you put in it (Keys, FX, LFO, XY). Pack on the dock opens and shuts it; its settings (swipe up on
 * Pack, or Menu twice) pick the strips.
 */
@Composable
fun FannyPack(state: AppState, pad: Int) {
    val P = state.project
    val k = P.kit.getOrNull(pad).orEmpty()
    if (k.isEmpty()) return
    val col = padColor(Color(state.lib.colorOf(k)))
    val packed = state.packOf(pad)
    val hidden = state.packHidden[pad] ?: emptySet()
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp).tagged("pack-$pad")) {
        // Nov 22 (second video): no zipper bar. Pack on the dock opens and shuts it; swipe up on Pack picks the strips.
        // A pack emptied of every strip shows the strip picker in its place, so it never opens blank.
        if (packed.isEmpty()) PackTray(state, pad)
        // MM-P164 (Dec 20): a pack with two strips or more folds to its row of names (a name opens it again). A pack of
        // one strip (the Padiano alone, the FX strip alone) is already one sheet and keeps no pack line; the Padiano has
        // its own fold
        val shown = packed.filter { it !in hidden }
        if (shown.size >= 2) {
            val names = shown.map { id -> id to (com.tideclock.messmachine.PACK_STRIPS.firstOrNull { it.first == id }?.second ?: id) }
            if (state.folds.folded(com.tideclock.messmachine.Folds.PACK)) {
                FoldStrip(state, com.tideclock.messmachine.Folds.PACK, "Pack ${pad + 1}", "fold-pack-$pad", Modifier.padding(end = 6.dp), accent = col, tag = "folded-pack-$pad") {
                    for ((id, name) in names) Btn(name, { state.folds.switch(com.tideclock.messmachine.Folds.PACK, false) }, small = true, tight = true,
                        icon = if (id == "xy") "XY square" else name, tag = "folded-pack-$id-$pad", modifier = Modifier.weight(1f))
                }
                return@Column
            }
            FoldStrip(state, com.tideclock.messmachine.Folds.PACK, "Pack ${pad + 1} · " + names.joinToString(" · ") { it.second }, "fold-pack-$pad",
                Modifier.padding(end = 6.dp), accent = col, tag = "pack-head-$pad")
        }
        for (id in packed) if (id !in hidden) when (id) {
            "keys" -> PianoKeyboard(state, pad, close = false, synthBtn = true)
            "fx" -> FxStrip(state, pad, col, underRow = true)
            "lfo" -> LfoStrip(state, pad, col)
            "xy" -> PadXy(state, pad, Modifier.padding(bottom = 6.dp))
        }
    }
}

/**
 * The FX strip: one fader per effect send, plus the pad's filter. They stay where you leave them; with Rec on while
 * the loop plays, every move records like an XY move. Off sends them all back to zero.
 */
@Composable
fun FxStrip(state: AppState, pad: Int, col: Color, underRow: Boolean = false) {
    if (UiLook.panel) { VialStrip(state, pad, underRow); return }
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).tagged("fxstrip-$pad")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 4.dp)) {
            T("FX", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.weight(1f))
            // which faders show (Nov 18): the strip keeps only the ones you play
            var pick by remember(pad) { mutableStateOf(false) }
            Box {
                Btn("Faders ▾", { pick = true }, small = true, tight = true, tag = "fxstrip-pick-$pad")
                DropdownMenu(expanded = pick, onDismissRequest = { pick = false }, modifier = Modifier.background(C.Ink).tagged("fxstrip-pickmenu")) {
                    for (name in com.tideclock.messmachine.FX_FADERS) DropdownMenuItem(
                        text = { T((if (name in state.fxShown) "✓ " else "    ") + name, size = 14.sp, weight = FontWeight.Medium) },
                        onClick = { state.toggleFxShown(name) },
                        modifier = Modifier.tagged("fxshow-$name"),
                    )
                }
            }
            Btn("Off", { state.fxSendsOff(pad); state.openPadFilter(pad) }, small = true, tight = true, tag = "fxstrip-off-$pad")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for ((t, name) in FX_STRIP) if (name in state.fxShown) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Fader(state.fxSend["$pad:$t"] ?: 0f, col, "fx-$t-$pad") { v, on -> state.fxSendTo(pad, t, v, on) }
                    T(name.uppercase(), size = 10.sp, color = C.Dim, lines = 1, modifier = Modifier.padding(top = 3.dp))
                }
            }
            // the pad's own filter: cutoff (top is open) and resonance. Build 106: where it rests, saved with the mess,
            // the same filter an LFO, XY or lane moves
            val ft = com.tideclock.messmachine.engine.Engine.T_FILTER
            val rt = com.tideclock.messmachine.engine.Engine.T_RES
            if ("Cut" in state.fxShown) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Fader(1f - (state.fxSend["$pad:$ft"] ?: 0f), C.Teal, "fx-cut-$pad") { v, on -> state.fxSendTo(pad, ft, 1f - v, on) }
                T("CUT", size = 10.sp, color = C.Teal, lines = 1, modifier = Modifier.padding(top = 3.dp))
            }
            if ("Res" in state.fxShown) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Fader(state.fxSend["$pad:$rt"] ?: 0f, C.Pink, "fx-res-$pad") { v, on -> state.fxSendTo(pad, rt, v, on) }
                T("RES", size = 10.sp, color = C.Pink, lines = 1, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

/** Each effect's liquid colour in its vial. */
private fun vialColor(t: Int): Color = when (t) {
    com.tideclock.messmachine.engine.Engine.T_RVB -> Color(0xFF6FC7C0)
    com.tideclock.messmachine.engine.Engine.T_ECHO -> Color(0xFF6F9BE0)
    com.tideclock.messmachine.engine.Engine.T_DIRT -> Color(0xFFE07A3C)
    com.tideclock.messmachine.engine.Engine.T_CRUSH -> Color(0xFFE8C547)
    com.tideclock.messmachine.engine.Engine.T_CHORUS -> Color(0xFFB08BE0)
    com.tideclock.messmachine.engine.Engine.T_PUMP -> Color(0xFFE0609A)
    com.tideclock.messmachine.engine.Engine.T_WARM -> Color(0xFFC08A52)
    com.tideclock.messmachine.engine.Engine.T_PHASER -> Color(0xFF7FD068)
    com.tideclock.messmachine.engine.Engine.T_FREEZE -> Color(0xFFBFE6F2)
    com.tideclock.messmachine.engine.Engine.T_FILTER -> Color(0xFF3FB6A8)
    else -> Color(0xFFE85A8A)
}

/**
 * The FX vials (Nov 21 video): every effect on the pad as a glass vial filled to how much of it there is. Drag up or
 * down on a vial to fill it; an empty vial is that effect off, Cut included (Nov 21, second video: full is the most
 * filtering, so an empty Cut no longer silences the pad). The lamp under a vial takes it out and puts it back; hold the
 * lamp for its Auto lane, drawn right here over the vials. Tap a name for that effect's settings. Load and Save keep
 * whole sets of levels; Bypass takes them all out at once.
 */
@Composable
fun VialStrip(state: AppState, pad: Int, underRow: Boolean = false) {
    @Suppress("UNUSED_VARIABLE") val vv = state.version
    val ft = com.tideclock.messmachine.engine.Engine.T_FILTER
    val rt = com.tideclock.messmachine.engine.Engine.T_RES
    // Dec 9 (Tyler, C1): the pad's own volume sits first among the vials, so it is right there with the effects
    val every = listOf(LEVEL_VIAL to "Level") + FX_STRIP + listOf(ft to "Cut", rt to "Res")
    // MM-P78 (Dec 13): in Hunt, the pad's Level plus one vial per socket its card has grown (FX opens at level 3)
    val room = state.huntVials(pad)
    val all = if (room >= every.size - 1) every else every.take(1 + room)
    // the vials grow with the screen (a Fold's inner screen gets tall ones) and with Large keys
    // Nov 24 (Tyler's video: "these guys are way too tall, they eat up so much space"): shorter, most of all on a wide screen
    val vialH = ((UiLook.widthDp / 5.5f).coerceIn(92f, 128f) * UiLook.big).dp
    val nameSp = if (UiLook.widthDp > 560) 10f * UiLook.big else if (underRow) 9.5f * UiLook.big else 7.5f * UiLook.big
    // MM-P232 (Dec 23, Tyler's go): under 560 dp the vials show their icons only (the words came out 5.5 to 9 sp); the
    // icon is the plate you tap for the settings, and the vial's name shows in the word chip while a finger is on it
    val iconsOnly = UiLook.widthDp <= 560
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).tagged("fxstrip-$pad")) {
        T("FX · PAD ${pad + 1}", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(bottom = 6.dp))
        if (all.size < every.size) Note(if (room == 0) "aRPGio: FX vials open at level 3, and a card grows its first socket at card level 2." else "aRPGio: this card has $room of ${every.size - 1} vials. Battle with it to grow more.",
            color = C.Purple, modifier = Modifier.padding(bottom = 6.dp).tagged("hunt-vials"))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Select("Load", state.fxPresets().map { it.first to it.first }, { state.loadFxPreset(pad, it) }, tag = "fxpreset-load", modifier = Modifier.weight(1f), icon = "Load preset")
            Btn("Save", { state.saveFxPreset(pad) }, small = true, tight = true, icon = "Save preset", tag = "fxpreset-save", modifier = Modifier.weight(1f))
            Btn("Auto", { state.laneHere = if (state.laneHere == pad) -1 else pad; if (state.laneHere == pad && state.moveLanes().none { it.startsWith("$pad:") }) state.newLane(pad, com.tideclock.messmachine.engine.Engine.T_RVB) },
                on = state.laneHere == pad, onColor = C.Teal, small = true, tight = true, tag = "fx-auto-$pad", modifier = Modifier.weight(1f))
            Btn("Bypass", { state.toggleBypass(pad) }, on = pad in state.padBypass, onColor = Hw.Oxblood, small = true, tight = true, icon = "Bypass", tag = "fxstrip-off-$pad", modifier = Modifier.weight(1f))
            // Dec 9: with swipe up now muting a pad, the pad's Edit tray (Sample, XY, Star) is one tap on from here
            // MM-P152 (Dec 19): Edit wears the screwdriver and hammer of the Dec 15 icon pass
            Btn("Edit", { state.openEditTray(pad) }, small = true, tight = true, icon = "Screwdriver", tag = "fx-edit", modifier = Modifier.weight(1f))
        }
        // Nov 21 (second video): Auto lanes in place, over the vials, not off on the Seq tab
        if (state.laneHere == pad) MovesPanel(state, onClose = { state.laneHere = -1 })
        state.fxEditing(pad)?.let { t -> FxSettingsCard(state, pad, t, all.firstOrNull { it.first == t }?.second ?: "") }
        // Nov 22 (Tyler: the strip under the row needs wider vials to stay playable): on a phone they sit in two rows
        // of six and five, about twice as wide as eleven in one row; a wide screen keeps one row
        val perRow = if (!underRow || UiLook.widthDp > 560) all.size else 6
        for (rowItems in all.chunked(perRow)) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((t, name) in rowItems) {
                if (t == LEVEL_VIAL) { LevelVial(state, pad, vialH, nameSp, Modifier.weight(1f), iconsOnly); continue }
                val v = state.fxSend["$pad:$t"] ?: 0f
                val inNow = state.fxIn(pad, t)
                val picked = state.fxEdit == "$pad:$t"
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Vial(v, vialColor(t), inNow, "fx-$t-$pad", height = vialH, chipName = vialWord(name)) { x, on -> state.fxSendTo(pad, t, x, on) }
                    // the lamp: in or out; hold it for this effect's Auto lane
                    Box(
                        Modifier.padding(top = 4.dp).size(26.dp).tagged("fxin-$t-$pad")
                            .tapOrHold(t to pad, onTap = { state.toggleFxIn(pad, t) }, onHold = { state.openLaneHere(pad, t) })
                            .semantics { selected = inNow },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(14.dp)) {
                            val r = size.minDimension / 2
                            drawCircle(Color.Black.copy(alpha = .6f), r, center)
                            if (inNow && v > .01f) drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(vialColor(t).copy(alpha = .55f), Color.Transparent), center, r * 2.2f), r * 2.2f, center)
                            drawCircle(if (inNow) (if (v > .01f) vialColor(t) else Color(0xFF3A3530)) else Hw.Oxblood.copy(alpha = .8f), r * .7f, center)
                            drawCircle(Color.White.copy(alpha = .35f), r * .22f, Offset(center.x - r * .25f, center.y - r * .25f))
                        }
                    }
                    // Nov 22: the effect's icon over its name plate (MM-P232: under 560 dp the icon sits on the plate, no word)
                    if (!iconsOnly) Icons.named(name)?.let { InlayIcon(it, 30.dp * UiLook.big, inNow, name, Modifier.padding(top = 4.dp).alpha(if (inNow) 1f else .5f)) }
                    // the name is a little plate: tap it for this effect's settings
                    Box(
                        Modifier.padding(top = 2.dp).fillMaxWidth().heightIn(min = if (iconsOnly) 30.dp * UiLook.big + 6.dp else 26.dp)
                            .drawBehind { drawRoundRect(if (picked) vialColor(t).copy(alpha = .35f) else Hw.PlateTop, cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())) }
                            .clickable { state.fxEdit = if (picked) null else "$pad:$t" }.tagged("fxname-$t-$pad")
                            .then(if (iconsOnly) Modifier.semantics { contentDescription = vialWord(name) } else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        val ic = if (iconsOnly) Icons.named(name) else null
                        if (ic != null) InlayIcon(ic, 30.dp * UiLook.big, inNow, vialWord(name), Modifier.alpha(if (inNow) 1f else .5f))
                        else T(name.uppercase(), size = (if (name.length > 4) nameSp else nameSp + 1.5f).sp, color = if (inNow) Hw.Engrave else Hw.Engrave.copy(alpha = .45f), lines = 1, spacing = (-.02).em, family = Stencil,
                            weight = FontWeight.Normal)
                    }
                }
            }
            repeat(perRow - rowItems.size) { Box(Modifier.weight(1f)) }
        }
    }
}

/** MM-P232: a vial's whole name for the word chip ("Chor" reads CHORUS). */
fun vialWord(name: String): String = when (name) {
    "Verb" -> "REVERB"; "Chor" -> "CHORUS"; "Phase" -> "PHASER"; "Cut" -> "FILTER CUT"; "Res" -> "RESONANCE"; "Pump" -> "PUMP"
    else -> name.uppercase()
}

/** Dec 9: the Level vial's slot in the vial list (not an effect). */
private const val LEVEL_VIAL = -900

/** Dec 9 (Tyler, C1): the pad's volume as a vial, 0 to 200% (100% half full), the same level the Mixer moves. */
@Composable
private fun LevelVial(state: AppState, pad: Int, vialH: androidx.compose.ui.unit.Dp, nameSp: Float, modifier: Modifier, iconsOnly: Boolean = false) {
    val P = state.project
    val k = P.kit.getOrNull(pad).orEmpty()
    val vol = if (k.isEmpty()) 1f else P.edit(k).vol.toFloat()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Vial(vol / 2f, Hw.Engrave, k.isNotEmpty(), "fx-level-$pad", height = vialH, chipName = "LEVEL") { x, on ->
            if (k.isEmpty()) return@Vial
            if (on) { val e = P.edit(k).copy(); e.vol = (x * 2f).toDouble().coerceIn(0.0, 2.0); state.setEdit(k, e, false) }
            else state.edit { }
        }
        // where the lamp sits on the effects: the level in percent
        Box(Modifier.padding(top = 4.dp).size(26.dp), contentAlignment = Alignment.Center) {
            T("${(vol * 100).toInt()}", size = 10.sp, color = Hw.Engrave, lines = 1, family = Mono)
        }
        Box(
            Modifier.padding(top = if (iconsOnly) 2.dp else 4.dp + 30.dp * UiLook.big + 2.dp).fillMaxWidth().heightIn(min = if (iconsOnly) 30.dp * UiLook.big + 6.dp else 26.dp)
                .drawBehind { drawRoundRect(Hw.PlateTop, cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())) }.tagged("fxname-level-$pad"),
            contentAlignment = Alignment.Center,
        ) {
            // MM-P232: under 560 dp the volume icon, the word in the chip while a finger is on the vial
            val ic = if (iconsOnly) Icons.named("Shape volume") else null
            if (ic != null) InlayIcon(ic, 30.dp * UiLook.big, true, "Level")
            else T("LEVEL", size = (nameSp).sp, color = Hw.Engrave, lines = 1, spacing = (-.02).em, family = Stencil, weight = FontWeight.Normal)
        }
    }
}

/** One effect's settings over the vials: how much, what else it has (reverb's space, echo's time), its Auto lane. */
@Composable
fun FxSettingsCard(state: AppState, pad: Int, t: Int, name: String) {
    val k = state.project.kit.getOrNull(pad).orEmpty()
    val e = state.project.edit(k)
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).sticker(C.Well, shadow = 0.dp, border = 2.dp, borderColor = vialColor(t)).padding(10.dp).tagged("fx-settings")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("${name.uppercase()} · PAD ${pad + 1}", size = 12.sp, color = vialColor(t), spacing = .08.em, modifier = Modifier.weight(1f))
            CloseScrew({ state.fxEdit = null }, tag = "fx-settings-close", label = "Close the settings")
        }
        SliderRow(if (t == com.tideclock.messmachine.engine.Engine.T_FILTER) "How much it cuts" else "Amount", state.fxSend["$pad:$t"] ?: 0f, 0f..1f, { "${(it * 100).toInt()}%" }, { v -> state.fxSendTo(pad, t, v, true) }, { state.fxSendTo(pad, t, state.fxSend["$pad:$t"] ?: 0f, false) }, accent = vialColor(t))
        if (k.isNotEmpty() && t == com.tideclock.messmachine.engine.Engine.T_RVB) SliderRow("Space", e.rvbSize.toFloat(), 0f..1f, { if (it < .33f) "small room" else if (it < .66f) "hall" else "cave" },
            { v -> state.setEdit(k, e.copy().also { it.rvbSize = v.toDouble() }, false) }, { state.setEdit(k, state.project.edit(k).copy(), true) }, accent = vialColor(t))
        if (k.isNotEmpty() && t == com.tideclock.messmachine.engine.Engine.T_ECHO) Wrap(Modifier.padding(top = 4.dp, bottom = 4.dp), gap = 6.dp) {
            T("TIME", size = 11.sp, color = C.Dim, spacing = .1.em)
            for ((ti, n) in listOf(0 to "1/16", 1 to "1/8", 2 to "3/16", 3 to "1/4")) Btn(n, { state.setEdit(k, e.copy().also { it.echoT = ti }, true) }, on = e.echoT == ti, small = true, tag = "fx-echo-$ti")
        }
        // MM-P99 (Dec 16): the effect's own controls, shared with its throw (the echo's time above stays this sound's own)
        val E = com.tideclock.messmachine.engine.Engine
        when (t) {
            E.T_ECHO -> FxKnobs(state, "echo", vialColor(t), skip = setOf("Time"))
            E.T_RVB -> FxKnobs(state, "verb", vialColor(t))
            E.T_DIRT -> FxKnobs(state, "dirty", vialColor(t))
            E.T_CRUSH -> FxKnobs(state, "crush", vialColor(t))
            E.T_PUMP -> FxKnobs(state, "pump", vialColor(t))
        }
        Wrap(Modifier.padding(top = 6.dp), gap = 6.dp) {
            Btn("Auto lane", { state.openLaneHere(pad, t) }, on = state.laneHere == pad && state.moveLane == "$pad:$t", onColor = C.Teal, small = true, tag = "fx-settings-lane")
        }
    }
}

/** A glass vial with a metal cap, filled from the bottom: drag anywhere on it. Out (bypassed): the liquid goes grey. */
@Composable
fun Vial(value: Float, color: Color, live: Boolean, tag: String, height: androidx.compose.ui.unit.Dp = 112.dp, label: String? = null, chipName: String? = null, onChange: (Float, Boolean) -> Unit) {
    val tm = androidx.compose.ui.text.rememberTextMeasurer()
    val stencilFace = Stencil  // read here: a resource font can only be loaded while composing
    Canvas(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 44.dp)
            .height(height)
            .tagged(tag)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .pointerInput(tag) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    val top = 14.dp.toPx(); val bot = 6.dp.toPx()
                    fun at(y: Float) = (1f - (y - top) / (size.height - top - bot)).coerceIn(0f, 1f)
                    d.consume()
                    // MM-P232: the vial's name in the word chip by the finger while it is held
                    if (chipName != null) { SwipeMarks.names[tag] = chipName; SwipeWash.live = SwipeWash.Live(tag, 0f, 0f, 44.dp.toPx()) }
                    var last = at(d.position.y)
                    onChange(last, true)
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) { c.consume(); break }
                        last = at(c.position.y)
                        onChange(last, true)
                        c.consume()
                    }
                    if (chipName != null && SwipeWash.live?.tag == tag) SwipeWash.live = null
                    onChange(last, false)
                }
            },
    ) {
        val w = size.width.coerceAtMost(30.dp.toPx()); val x0 = (size.width - w) / 2
        val capH = 10.dp.toPx(); val neck = 4.dp.toPx(); val bot = 6.dp.toPx()
        val glassTop = capH + neck; val glassH = size.height - glassTop - bot
        val r = w / 2
        // the cap: worn metal, with a groove
        drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Hw.MetalHi, Hw.Metal, Hw.MetalLow)), topLeft = Offset(x0 - 2f, 0f), size = Size(w + 4f, capH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        drawLine(Color.Black.copy(alpha = .35f), Offset(x0, capH * .55f), Offset(x0 + w, capH * .55f), 1.5f)
        // the glass: a tube with a round bottom
        val tube = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(x0, capH, x0 + w, size.height - bot + r * .2f, topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(3f), topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(3f),
                bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(r), bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(r)))
        }
        drawPath(tube, Color(0xFF0D0B0A).copy(alpha = .85f))
        // the liquid, to the level, with a bright meniscus line
        val liq = if (live) color else Color(0xFF6A6560)
        val lvl = glassH * value.coerceIn(0f, 1f)
        if (value > .005f) clipPath(tube) {
            val y = glassTop + glassH - lvl
            drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(liq.copy(alpha = .75f), liq, liq.copy(alpha = .6f)), startX = x0, endX = x0 + w), topLeft = Offset(x0, y), size = Size(w, size.height - y))
            drawLine(Color.White.copy(alpha = if (live) .55f else .25f), Offset(x0 + 2f, y + 1f), Offset(x0 + w - 2f, y + 1f), 2f)
            // a few bubbles
            if (live) for (i in 0 until 3) { val by = y + (size.height - y) * (.25f + i * .22f); if (by < size.height - bot) drawCircle(Color.White.copy(alpha = .22f), 1.6.dp.toPx() - i * .3f, Offset(x0 + w * (.3f + i * .2f), by)) }
        }
        // marks on the glass, and its shine
        for (i in 1..4) { val y = glassTop + glassH * (1f - i / 5f); drawLine(Hw.Engrave.copy(alpha = .3f), Offset(x0 + 2f, y), Offset(x0 + w * .3f, y), 1f) }
        drawPath(tube, Hw.Engrave.copy(alpha = .55f), style = Stroke(1.5.dp.toPx()))
        drawLine(Color.White.copy(alpha = .22f), Offset(x0 + w * .72f, glassTop + 4f), Offset(x0 + w * .72f, size.height - bot - r), 2.5f)
        // a name written up the glass, like a specimen label (the throws: their names are too long to sit under a vial)
        if (label != null) {
            val lay = tm.measure(label, androidx.compose.ui.text.TextStyle(fontFamily = stencilFace, fontSize = 10.sp, color = Hw.Engrave.copy(alpha = .9f), letterSpacing = .08.em))
            val mid = Offset(size.width / 2, glassTop + glassH / 2)
            rotate(-90f, mid) {
                drawText(lay, topLeft = Offset(mid.x - lay.size.width / 2f, mid.y - lay.size.height / 2f))
            }
        }
    }
}

/** An upright fader, 0 at the bottom: drag anywhere on it. It reports the value and whether the finger is still down. */
@Composable
fun Fader(value: Float, color: Color, tag: String, height: androidx.compose.ui.unit.Dp = 104.dp, onChange: (Float, Boolean) -> Unit) {
    Canvas(
        Modifier
            .size(width = 30.dp, height = height)
            .background(C.Well)
            .tagged(tag)
            .pointerInput(tag) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    fun at(y: Float) = (1f - y / size.height).coerceIn(0f, 1f)
                    d.consume()
                    var last = at(d.position.y)
                    onChange(last, true)
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) { c.consume(); break }
                        last = at(c.position.y)
                        onChange(last, true)
                        c.consume()
                    }
                    onChange(last, false)
                }
            },
    ) {
        val h = size.height * value
        drawRect(color.copy(alpha = .85f), topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
        drawRect(C.Cream, topLeft = Offset(0f, size.height - h - 2.dp.toPx()), size = Size(size.width, 4.dp.toPx()))
        drawRect(C.Cream, style = Stroke(2.dp.toPx()))
    }
}

/** What an LFO can move (Engine targets). */
val LFO_TARGETS = listOf(
    com.tideclock.messmachine.engine.Engine.T_FILTER to "Filter", com.tideclock.messmachine.engine.Engine.T_RES to "Resonance",
    com.tideclock.messmachine.engine.Engine.T_VOL to "Volume", com.tideclock.messmachine.engine.Engine.T_PAN to "Pan",
    com.tideclock.messmachine.engine.Engine.T_PITCH to "Pitch", com.tideclock.messmachine.engine.Engine.T_RVB to "Reverb",
    com.tideclock.messmachine.engine.Engine.T_ECHO to "Echo", com.tideclock.messmachine.engine.Engine.T_DIRT to "Dirty",
    com.tideclock.messmachine.engine.Engine.T_CRUSH to "Crush", com.tideclock.messmachine.engine.Engine.T_CHORUS to "Chorus",
    com.tideclock.messmachine.engine.Engine.T_PUMP to "Pump", com.tideclock.messmachine.engine.Engine.T_WARM to "Tape", com.tideclock.messmachine.engine.Engine.T_PHASER to "Phaser",
)

/**
 * The LFO strip (Tyler's spec): a wave (sine, triangle, saw up and down, square, random), a rate strip in the middle
 * from 2 bars to 1/32 that snaps at its marks (T and dot make the stop triplet or dotted), what it moves, how far, and
 * the strip's own filter: Lo, Hi or Band with cutoff and resonance. It runs with the loop, or restarts on every hit.
 */
@Composable
fun LfoStrip(state: AppState, pad: Int, col: Color) {
    val o = state.project.opt(pad)
    val (base, feel) = lfoParts(o.lfoRate)
    fun set(commit: Boolean = true, f: com.tideclock.messmachine.engine.PadOpts.() -> Unit) = state.setPadOpt(pad, commit, f)
    // Nov 18 (Tyler): what you change live sits on the strip (rate, depth, cutoff, res); the wave, filter type, target and
    // restart moved into the settings tray (Menu, then tap the strip, or the wave button here)
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).sticker(C.Well, shadow = 0.dp, border = 2.dp, borderColor = col).padding(8.dp).tagged("lfostrip-$pad")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T("LFO", size = 12.sp, color = C.Yellow, spacing = .1.em)
            Btn(if (o.lfoOn) "On" else "Off", { set { lfoOn = !lfoOn } }, on = o.lfoOn, onColor = C.Teal, small = true, tight = true, tag = "lfo-on-$pad", icon = "On / off")
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            val wave = LFO_WAVES.firstOrNull { it.first == o.lfoWave }?.second ?: "Sine"
            Btn("$wave · " + (LFO_TARGETS.firstOrNull { it.first == o.lfoTarget }?.second ?: "Filter") + " ▾", { state.openTray("lfo:$pad") }, small = true, tight = true, tier = Tier.Quiet, tag = "lfo-more-$pad")
        }
        // the rate strip: drag along it and it snaps at each mark; T and dot change the stop's feel
        RateStrip(base, col, "lfo-rate-$pad") { b, done ->
            state.midiAim(com.tideclock.messmachine.MidiTarget("lfo", pad, 0, "rate"))
            set(done) { lfoRate = b * feel; lfoOn = true }
        }
        // straight, triplet or dotted: one pick, so a slider (Nov 22, second video)
        PickSlider(listOf("Straight" to "Straight", "Triplet" to "Triplet", "Dotted" to "Dotted"), if (feel < 1.0) 1 else if (feel > 1.0) 2 else 0,
            { i -> set { lfoRate = base * when (i) { 1 -> 2.0 / 3; 2 -> 1.5; else -> 1.0 } } }, Modifier.padding(top = 4.dp),
            tags = listOf("lfo-straight-$pad", "lfo-trip-$pad", "lfo-dot-$pad"), tag = "lfofeel-chips")
        SliderRow("Depth", o.lfoDepth.toFloat(), 0f..1f, { "${(it * 100).toInt()}%" }, { v -> state.midiAim(com.tideclock.messmachine.MidiTarget("lfo", pad, 0, "depth")); set(false) { lfoDepth = v.toDouble() } }, { set { } }, accent = col, icon = "LFO depth")
        // build 106: the LFO has no filter of its own; aimed at the filter it moves the pad filter, and these set where
        // that filter rests (the same as the FX strip's Cut and Res)
        val ft = com.tideclock.messmachine.engine.Engine.T_FILTER
        val rt = com.tideclock.messmachine.engine.Engine.T_RES
        if (o.lfoTarget == ft || o.lfoTarget == rt) {
            SliderRow("Cutoff", 1f - (state.fxSend["$pad:$ft"] ?: 0f), 0f..1f, { "${(90 * (20000.0 / 90).pow(it.toDouble())).toInt()} Hz" }, { v -> state.fxSendTo(pad, ft, 1f - v, true) }, { state.fxSendTo(pad, ft, 1f - (state.fxSend["$pad:$ft"] ?: 0f), false) }, accent = C.Teal)
            SliderRow("Res", state.fxSend["$pad:$rt"] ?: 0f, 0f..1f, { "${(it * 100).toInt()}%" }, { v -> state.fxSendTo(pad, rt, v, true) }, { state.fxSendTo(pad, rt, state.fxSend["$pad:$rt"] ?: 0f, false) }, accent = C.Pink)
        }
    }
}

val LFO_WAVES = listOf(0 to "Sine", 1 to "Tri", 2 to "Saw ↑", 3 to "Saw ↓", 4 to "Square", 5 to "Random")

/** The LFO's settings in the tray: wave, the Wobble preset, what it moves, its filter type, and how it restarts. */
@Composable
fun LfoTray(state: AppState, pad: Int) {
    val o = state.project.opt(pad)
    fun set(f: com.tideclock.messmachine.engine.PadOpts.() -> Unit) = state.setPadOpt(pad, true, f)
    // the wave is one pick, so a slider of its shapes (Nov 22); teal is the colour of shapes
    PickSlider(LFO_WAVES.map { it.second to it.second }, LFO_WAVES.indexOfFirst { it.first == o.lfoWave }, { i -> set { lfoWave = LFO_WAVES[i].first; lfoOn = true } },
        Modifier.padding(bottom = 6.dp), tags = LFO_WAVES.map { "lfo-wave-${it.first}-$pad" }, tag = "lfowave-chips", onColor = C.Teal)
    Wrap(gap = 6.dp) {
        // the old Wobble effect, folded in as a preset (Nov 18): a gentle pitch sway on a quarter-note sine
        Btn("Wobble", { set { lfoOn = true; lfoWave = 0; lfoRate = 4.0; lfoTarget = com.tideclock.messmachine.engine.Engine.T_PITCH; lfoDepth = .03; lfoRetrig = false } },
            on = o.lfoOn && o.lfoTarget == com.tideclock.messmachine.engine.Engine.T_PITCH && o.lfoDepth <= .05, onColor = C.Yellow, small = true, tight = true, tag = "lfo-wobble-$pad", icon = "Wobble")
    }
    // build 106: the pad filter's kind (everything that moves the filter moves this one); one pick, a slider
    T("PAD FILTER", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    PickSlider(listOf("Lo" to "Lo", "Hi" to "Hi", "Band" to "Band"), o.ftype - 1, { i -> set { ftype = i + 1 } },
        tags = (1..3).map { "lfo-type-$it-$pad" }, tag = "lfotype-chips", onColor = C.Teal)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Select("Target: " + (LFO_TARGETS.firstOrNull { it.first == o.lfoTarget }?.second ?: "Filter"), LFO_TARGETS, { t -> set { lfoTarget = t; lfoOn = true } }, tag = "lfo-target-$pad",
            rowIcon = { t -> xyTargetIcon(t) ?: LFO_TARGETS.firstOrNull { it.first == t }?.second?.let { Icons.named(it) } })
        Btn(if (o.lfoRetrig) "Each hit" else "With loop", { set { lfoRetrig = !lfoRetrig } }, small = true, tight = true, tier = Tier.Quiet, tag = "lfo-retrig-$pad")
    }
}

/**
 * The rate strip in the middle of the LFO: seven marks from 2 bars (left) to 1/32 (right). A finger dragged along it
 * snaps to the nearest mark, so it is quantized however fast you move. onPick gets the stop and whether the finger is up.
 */
@Composable
fun RateStrip(stop: Double, col: Color, tag: String, onPick: (Double, Boolean) -> Unit) {
    val tm = androidx.compose.ui.text.rememberTextMeasurer()
    val idx = LFO_STOPS.indexOfFirst { it.first == stop }.coerceAtLeast(0)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .padding(top = 6.dp)
            .background(C.Ink)
            .tagged(tag)
            .pointerInput(tag) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    fun at(x: Float) = LFO_STOPS[((x / size.width) * LFO_STOPS.size).toInt().coerceIn(0, LFO_STOPS.size - 1)].first
                    d.consume()
                    var last = at(d.position.x)
                    onPick(last, false)
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) { c.consume(); break }
                        val now = at(c.position.x)
                        if (now != last) { last = now; onPick(now, false) }
                        c.consume()
                    }
                    onPick(last, true)
                }
            },
    ) {
        val w = size.width / LFO_STOPS.size
        for ((i, s) in LFO_STOPS.withIndex()) {
            val on = i == idx
            drawRect(if (on) col else C.Card2, topLeft = Offset(i * w + 2f, 2f), size = Size(w - 4f, size.height - 4f))
            drawText(tm, s.second, topLeft = Offset(i * w + 5f, size.height * .3f),
                style = androidx.compose.ui.text.TextStyle(color = if (on) ink(col) else C.Cream, fontSize = 10.sp, fontWeight = FontWeight.Bold))
        }
    }
}


/** The FX strip's settings in the tray: which faders show, and straight to a fader's automation lane (Auto). */
@Composable
fun FxTray(state: AppState, pad: Int) {
    // the vials (panel Look) show every effect, so there is nothing to pick
    if (!UiLook.panel) {
        T("SHOW", size = 11.sp, color = C.Dim, spacing = .1.em)
        Wrap(Modifier.padding(top = 4.dp), gap = 6.dp) {
            for (name in com.tideclock.messmachine.FX_FADERS) Btn(name, { state.toggleFxShown(name) }, on = name in state.fxShown, onColor = C.Teal, small = true, tight = true, tag = "fxshow-$name")
        }
    }
    T("AUTO LANE", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 10.dp))
    Wrap(Modifier.padding(top = 4.dp), gap = 6.dp) {
        for ((t, name) in FX_STRIP) Btn(name, { state.tray = null; state.openAutoLane(pad, t) }, small = true, tight = true, tag = "fxauto-$t")
    }
}

/** The pack's settings in the tray: which strips are packed. */
@Composable
fun PackTray(state: AppState, pad: Int) {
    val packed = state.packOf(pad)
    Wrap(gap = 6.dp) {
        // MM-P152 (Dec 19): the XY strip's key wears the XY pad icon
        for ((id, name) in PACK_STRIPS) Btn(name, { state.togglePackStrip(pad, id) }, on = id in packed, onColor = C.Teal, small = true, icon = if (id == "xy") "XY square" else null, tag = "packtray-$id")
    }
}
