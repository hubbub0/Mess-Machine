package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.em
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Theory

@Composable
fun RollScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val sv = state.selV
    val P = state.project
    val pat = P.pat()
    // MM-P32 (Dec 7): the Roll can show the scratch synth (pad 65) instead of the picked pad
    val pad = state.rollPad()
    val k = state.rollKey()
    val loaded = (0 until Project.NPADS).filter { P.kit[it].isNotEmpty() } + (if (P.kit[Project.SCRATCH].isNotEmpty()) listOf(Project.SCRATCH) else emptyList())
    fun padName(i: Int) = (if (i == Project.SCRATCH) "Synth 65" else "Pad ${i + 1}") + " · " + state.shortOf(P.kit[i])
    ScrollPane {
        SeqSwitch(state)
        SlotBar(state)
        // MM-P24 (Dec 7, Tyler approved): the header in three rows. Row 1: the pad (its colour and name, once) and Sample
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (k.isNotEmpty()) Swatch(padColor(Color(state.lib.colorOf(k))))
            Select(
                if (k.isEmpty()) "Pick a pad" else padName(pad),
                loaded.map { it to padName(it) },
                { state.pickRollPad(it) },
                color = C.Teal, modifier = Modifier.weight(1f), tag = "roll-pad",
            )
            if (k.isNotEmpty() && pad < Project.NPADS) Box { PadMenu(state, pad) }
            Btn("Sample", { state.overlay = com.tideclock.messmachine.Overlay.Doctor(k) }, small = true, tight = true, icon = "Sample", enabled = k.isNotEmpty(), tag = "roll-sample")
        }
        // MM-P30 (Dec 7): the banks on the Roll too, as the earthworm (stage 5). Tap a ring for its first sound; hold it to mute the bank
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Earthworm(state, "roll-banks", { "roll-bank-$it" }, if (pad < Project.NPADS) pad / Project.BANK else -1, !LocalLocked.current, Modifier.weight(1f)) { b ->
                state.bank = b
                loaded.firstOrNull { it / Project.BANK == b }?.let { state.pickRollPad(it) }
            }
        }
        // Row 2: one key chip that opens the key panel, the octopus for octave, and Clear
        val lo = state.rollLo.coerceIn(Theory.ROLL_LO, Theory.ROLL_HI - 24)
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val keyText = "${Theory.NN[P.root]} ${P.scale.lowercase()}" + (if (state.chordMode != "off") " · " + chordName(state.chordMode) else "") + if (state.keysBarOpen) " ▴" else " ▾"
            Btn(keyText, { state.switchKeysBar() }, on = state.keysBarOpen, onColor = C.Pink, small = true, tight = true, tag = "roll-key", modifier = Modifier.weight(1f))
            Octopus("${Theory.noteName(lo)} to ${Theory.noteName(lo + 24)}", (lo + 24 < Theory.ROLL_HI), (lo > Theory.ROLL_LO), { state.rollOctave(it) },
                Modifier.width(78.dp).height(54.dp), tag = "roll-octopus")
            Btn("Clear", { state.clearNotes() }, small = true, tight = true, icon = "Clear", tier = Tier.Danger, enabled = k.isNotEmpty() && pat.notes(k).isNotEmpty(), tag = "roll-clear")
        }
        // the key panel opens right here on the Roll (the bottom bar it lives on is not shown on Seq)
        if (state.keysBarOpen) KeysPanel(state)
        // Row 3: Notes / In key / Chords (MM-P25), and the note length as drawn note values
        val lens = listOf(1 to "Note 16th", 2 to "Note 8th", 4 to "Note quarter", 8 to "Note half", 16 to "Note whole")
        // MM-P229 (Dec 23): the note lengths get the whole width on a phone (each stop 44 dp or more; half a row gave
        // them 31 dp); a wide screen keeps the two side by side
        val rollWide = UiLook.widthDp >= 560
        if (!rollWide) NoteModeSwitch(state, listOf("roll-mode-notes", "roll-mode-inkey", "roll-mode-chords"), Modifier.fillMaxWidth().padding(bottom = 6.dp), tag = "roll-mode-chips")
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (rollWide) NoteModeSwitch(state, listOf("roll-mode-notes", "roll-mode-inkey", "roll-mode-chords"), Modifier.weight(1f), tag = "roll-mode-chips")
            PickSlider(listOf("1 step" to "Note 16th", "2 steps" to "Note 8th", "Beat" to "Note quarter", "Half" to "Note half", "Bar" to "Note whole"),
                lens.indexOfFirst { it.first == state.noteLen }.coerceAtLeast(0), { state.noteLen = lens[it].first },
                Modifier.weight(1f), tags = lens.map { "notelen-${it.first}" }, tag = "notelen-chips", onColor = C.Teal)
        }
        if (k.isEmpty()) {
            Note("Pick a pad with a sound.", color = C.Yellow)
        } else {
            // MM-P22: every bar of the loop, right above the grid
            BarStrip(state)
            Roll(state)
            val above = pat.notes(k).count { it.p > lo + 24 }
            val below = pat.notes(k).count { it.p < lo }
            val (more, inBars) = state.hiddenHits(k)
            Note("${Theory.noteName(lo)} to ${Theory.noteName(lo + 24)}" + (if (above > 0) " · $above notes higher up" else "") + (if (below > 0) " · $below notes lower down" else "") +
                if (more > 0) " · +$more in ${barsWord(inBars)}" else "",
                color = if (above + below + more > 0) C.Yellow else C.Dim, modifier = Modifier.padding(top = 6.dp).tagged("roll-range"))
            Help(
                "Tap a square to drop a note, tap it again to pull it. With Chords on, one tap drops the whole chord. Tap a note name to hear it.",
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
fun Roll(state: AppState) {
    val P = state.project
    val pat = P.pat()
    val k = state.rollKey()
    val lo = state.rollLo.coerceIn(Theory.ROLL_LO, Theory.ROLL_HI - 24)
    // MM-P25: In key (the shared Notes / In key / Chords switch) hides the rows out of the key; it took over from Fold
    val folded = state.noteMode == "inkey" && P.scale != "Chromatic"
    val rows = (lo + 24 downTo lo).filter { !folded || Theory.inScale(it, P.scale, P.root) }
    val off = state.page.coerceIn(0, pat.len / 16 - 1) * 16
    val notes = pat.notes(k).map { Triple(it.s, it.p, it.l) }
    val tm = rememberTextMeasurer()
    val rowH = 30.dp
    val keyW = 46.dp
    val archivoFace = Archivo  // read here: a resource font can only be loaded while composing
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(rowH * rows.size)
            .tagged("roll")
            .pointerInput(rows, off, k, P.cur) {
                detectTapGestures { o ->
                    val kw = keyW.toPx()
                    val r = (o.y / rowH.toPx()).toInt().coerceIn(0, rows.size - 1)
                    val p = rows[r]
                    if (o.x < kw) { state.audition(intArrayOf(p)); return@detectTapGestures }
                    val cw = (size.width - kw) / 16f
                    val st = off + ((o.x - kw) / cw).toInt().coerceIn(0, 15)
                    state.rollTap(p, st)
                }
            },
    ) {
        val kw = keyW.toPx()
        val rh = rowH.toPx()
        val cw = (size.width - kw) / 16f
        val col0 = Color(state.lib.colorOf(k))
        rows.forEachIndexed { r, p ->
            val y = r * rh
            val ins = Theory.inScale(p, P.scale, P.root)
            val black = Theory.pcOf(p) in intArrayOf(1, 3, 6, 8, 10)
            val bg = when {
                p == 0 -> lerp(C.Ink, C.Yellow, .22f)
                !ins -> C.Paper
                else -> lerp(C.Ink, pcColor(p - P.root), if (black) .07f else .13f)
            }
            drawRect(bg, topLeft = Offset(kw, y), size = Size(size.width - kw, rh))
            drawRect(if (black) C.Ink else lerp(C.Cream, pcColor(p - P.root), .25f), topLeft = Offset(0f, y), size = Size(kw - 2, rh - 1))
            if (Theory.pcOf(p) == 0 || p == lo + 24 || folded) {
                drawText(tm, Theory.noteName(p), topLeft = Offset(5f, y + rh * .22f),
                    style = TextStyle(color = if (black) C.Cream else C.Ink, fontSize = 11.sp, fontFamily = archivoFace, fontWeight = FontWeight.ExtraBold))
            }
            drawLine(C.Black, Offset(0f, y + rh), Offset(size.width, y + rh), strokeWidth = 1f)
        }
        for (c in 0..16) {
            val x = kw + c * cw
            drawLine(if (c % 4 == 0) C.Black else C.Black.copy(alpha = .45f), Offset(x, 0f), Offset(x, size.height), strokeWidth = if (c % 4 == 0) 3f else 1f)
        }
        val playStep = if (state.playing && state.heardPat == P.cur) state.heardStep else -1
        if (playStep in off until off + 16) {
            drawRect(C.Pink.copy(alpha = .22f), topLeft = Offset(kw + (playStep - off) * cw, 0f), size = Size(cw, size.height))
            drawRect(C.Yellow, topLeft = Offset(kw + (playStep - off) * cw, 0f), size = Size(3f, size.height))
        }
        for ((s, p, l) in notes) {
            val r = rows.indexOf(p)
            if (r < 0) continue
            val a = maxOf(s, off) - off
            val z = minOf(s + l, off + 16) - off
            if (z <= 0 || a >= 16) continue
            val c = lerp(pcColor(p - P.root), col0, .15f)
            val tl = Offset(kw + a * cw + 2, r * rh + 3)
            val sz = Size((z - a) * cw - 4, rh - 6)
            drawRoundRect(c, topLeft = tl, size = sz, cornerRadius = CornerRadius(8f))
            drawRoundRect(C.Cream, topLeft = tl, size = sz, cornerRadius = CornerRadius(8f), style = Stroke(width = 3f))
        }
    }
}
