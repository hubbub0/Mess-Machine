package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.DeskWidth
import com.tideclock.messmachine.FX_NAMES
import com.tideclock.messmachine.Feat
import com.tideclock.messmachine.Module
import com.tideclock.messmachine.across
import com.tideclock.messmachine.setPieceWidth
import com.tideclock.messmachine.switchPieceThrow
import com.tideclock.messmachine.throwsOf
import com.tideclock.messmachine.vialsPerRow

/*
 * Dec 22: the desk's new pieces and the throws' Smash keys. The pieces embed the app's own parts as they are: the
 * master throw vials (ThrowVial on the brass master plate) and the Face (FaceScreen), so they look and play the same.
 */

/** MM-P190: a Master throws piece: its throws as vials on the master plate, in as many rows as its width needs. */
@Composable
internal fun DeskThrows(state: AppState, m: Module) {
    val shown = throwsOf(m.pad)
    // leaving the desk never leaves the throws in Set up (as on Perform)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { state.throwEdit = false } }
    Column(Modifier.fillMaxWidth().masterPlate().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 10.dp).tagged("cthrows")) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 200.dp
            val title = @Composable { mod: Modifier -> T("THROWS", size = 13.sp, color = Hw.Brass, spacing = .12.em, family = Stencil, weight = FontWeight.Normal, lines = 1, modifier = mod.tagged("cthrows-title")) }
            val setUp = @Composable { Btn("Set up", { state.throwEdit = !state.throwEdit; if (!state.throwEdit) state.fxEditing = null }, on = state.throwEdit, small = true, tight = true, icon = "Screwdriver", onColor = C.Yellow, tag = "cthrows-edit") }
            if (narrow) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { title(Modifier); setUp() }
            else Row(verticalAlignment = Alignment.CenterVertically) { title(Modifier.weight(1f)); setUp() }
        }
        Spacer(Modifier.height(6.dp))
        FxEditor(state)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val per = vialsPerRow(shown.size, maxWidth.value)
            Column {
                for ((r, row) in shown.chunked(per).withIndex()) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for ((id, label) in row) {
                        val k = FX_NAMES.indexOfFirst { it.first == id }
                        ThrowVial(state, id, label, C.Letters[k.coerceAtLeast(0) % C.Letters.size], Modifier.weight(1f))
                    }
                    // a short last row keeps the same vial width as a full one
                    if (r > 0) repeat(per - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** MM-P192: the Face as a desk piece, as big as the piece (the Face fits itself inside). */
@Composable
internal fun DeskFace(state: AppState, m: Module) {
    Box(Modifier.fillMaxWidth().height((m.h * 24 - 6).dp.coerceAtLeast(120.dp)).tagged("cface")) { FaceScreen(state, piece = true) }
}

/** MM-P191: the piece settings' width keys, and a Master throws piece's choice of throws. */
@Composable
internal fun DeskPieceControls(state: AppState, i: Int, m: Module) {
    T("ACROSS", size = 10.sp, color = C.Dim, spacing = .08.em)
    Wrap(Modifier.padding(top = 4.dp, bottom = 8.dp), gap = 6.dp) {
        val now = m.across()
        for (k in DeskWidth.values()) Btn(k.label, { state.setPieceWidth(i, k) }, on = now == k, small = true, onColor = C.Teal, tag = "mod-${k.name.lowercase()}-$i")
    }
    if (m.type == "mfx") {
        T("THROWS IT SHOWS", size = 10.sp, color = C.Dim, spacing = .08.em)
        val have = throwsOf(m.pad).map { it.first }.toSet()
        Wrap(Modifier.padding(top = 4.dp, bottom = 8.dp), gap = 6.dp) {
            for ((id, label) in FX_NAMES) Btn(label, { state.switchPieceThrow(i, id) }, on = id in have, small = true, onColor = C.Lime, tag = "mod-throw-$i-$id")
        }
    }
}

/**
 * MM-P190: under the master throws, Pick throws (while on, a touch on a throw picks it and plays nothing) and Smash to
 * Desk (the picks go onto My Desk as one piece). Only once My Desk is open.
 */
@Composable
internal fun ThrowSmashRow(state: AppState) {
    if (!state.opens(Feat.DESK)) return
    val s = state.throwSmash
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        T(if (s.picking) "TAP THROWS TO PICK" else if (s.picks.isEmpty()) "FOR MY DESK" else "${s.picks.size} PICKED",
            size = 10.sp, color = if (s.picking) C.Lime else Hw.Brass, spacing = .08.em, modifier = Modifier.weight(1f))
        Btn("Pick throws", { s.switchPicking() }, on = s.picking, onColor = C.Lime, small = true, tight = true, tag = "throws-pick")
        if (s.picks.isNotEmpty()) Btn("Smash to Desk", { s.smash() }, small = true, tight = true, onColor = C.Lime, tag = "throws-smash")
    }
}

/** MM-P190: a lime corner on a picked throw (the chord Smash's mark), drawn over its icon. */
@Composable
internal fun PickedCorner(state: AppState, id: String, modifier: Modifier) {
    if (id !in state.throwSmash.picks) return
    Canvas(modifier) {
        val h = 16.dp.toPx()
        drawPath(Path().apply { moveTo(0f, 0f); lineTo(h, 0f); lineTo(0f, h); close() }, C.Lime)
    }
}

