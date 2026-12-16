package com.tideclock.messmachine.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import kotlin.math.roundToInt
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Tab

/**
 * The Perform tab. MM-P26 (Dec 7, Tyler): a switch at the top. Master is the mix: the throws (vials), the Mud filter
 * and Automation. Pad is one pad: its XY sphere and its own FX. Each side gets the full height, and one slim row of
 * the bank's pads stays along the bottom to play (tap plays, hold makes it the pad on the Pad side).
 */
@Composable
fun PerformScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val sv = state.selV
    @Suppress("UNUSED_VARIABLE") val v = state.version
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 26.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T("PERFORM", size = 11.sp, color = C.Dim, spacing = .12.em)
            PickSlider(listOf("Master" to "FX", "Pad" to "XY square"), state.performSide, { state.pickPerformSide(it) }, Modifier.weight(1f),
                tags = listOf("perform-master", "perform-pad"), tag = "perform-switch", onColor = C.Pink)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Nov 22 (second video): no row of loops here; the loop readout and the strip it pulls down are on every page
            val room = maxHeight
            if (state.performSide == 0) ScrollPane(vPad = 4.dp, tag = "perform-master-page") {
                FxPanel(state, xyHeight = (room - 290.dp).coerceIn(180.dp, 460.dp))
            } else ScrollPane(vPad = 4.dp, tag = "perform-pad-page") {
                PerformPadSide(state, room)
            }
        }
        PerformPadRow(state)
    }
}

/** The Pad side: the pad's name, its XY sphere as big as the page allows, then its FX. */
@Composable
private fun PerformPadSide(state: AppState, room: androidx.compose.ui.unit.Dp) {
    val P = state.project
    val pad = state.performPad()
    val k = P.kit.getOrNull(pad).orEmpty()
    val scratch = pad == com.tideclock.messmachine.engine.Project.SCRATCH
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).tagged("perform-padname")) {
        T(if (scratch) "SYNTH 65" else "PAD ${pad + 1}", size = 12.sp, color = C.Yellow, spacing = .1.em, lines = 1, modifier = Modifier.padding(end = 8.dp))
        FitT(state.shortOf(k).uppercase().ifEmpty { "EMPTY" }, size = 16.sp, color = C.Cream, lines = 2, modifier = Modifier.weight(1f))
    }
    if (k.isEmpty()) { Note("This pad is empty. Hold a pad in the row below to bring it here."); return }
    val col = padColor(Color(state.lib.colorOf(k)))
    // Dec 16 (MM-P92, Tyler: "take away XY sweep and just have XY 19 sweep, and take away the FX"): one header each,
    // carried by the XY and the FX strip themselves
    PadXy(state, pad, Modifier.fillMaxWidth(), tag = "perform-xy", edge = (room - 300.dp).coerceIn(160.dp, 420.dp))
    Box(Modifier.padding(top = 12.dp)) { FxStrip(state, pad, col) }
}

/** Steps and Roll are one Sequence tab (Nov 21 note): two views of the same loop, switched at the top. */
@Composable
fun SeqSwitch(state: AppState) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).tagged("seq-switch"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        T("SEQUENCE", size = 11.sp, color = C.Dim, spacing = .12.em)
        // Nov 22: two views, one pick, so a slider
        // Nov 24 (Tyler's video): a third view, the Mixer, for each pad's level and each bank's
        PickSlider(listOf("Steps" to "Steps", "Roll" to "Roll", "Mixer" to "Mixer"), if (state.mixerOn) 2 else if (state.tab == Tab.Roll) 1 else 0,
            { state.mixerOn = it == 2; state.tab = if (it == 1) Tab.Roll else Tab.Steps },
            Modifier.weight(1f), tags = listOf("seq-steps", "seq-roll", "seq-mixer"), tag = "seqview-chips")
    }
}

/**
 * The Mixer (Nov 24, Tyler's video: "a way to control volume on a per pad, per bank basis"): the bank's sixteen pads
 * as faders, each its sound's level (the same Volume as the Sample sheet's Shape), and one fader that moves the whole
 * bank together, keeping the pads' balance. Hold a bank number to mute it, as on the Play page.
 */
@Composable
fun MixerScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val P = state.project
    ScrollPane {
        SeqSwitch(state)
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            T("BANK", size = 11.sp, color = C.Dim, spacing = .1.em)
            // MM-P23 (Dec 7): the banks as the earthworm, as on the Play page (tap picks, hold mutes)
            Earthworm(state, "mixer-banks", { "mixer-bank-$it" }, state.bank, !LocalLocked.current, Modifier.weight(1f))
        }
        val pads = (state.bank * 16 until state.bank * 16 + 16).filter { P.kit.getOrNull(it).orEmpty().isNotEmpty() }
        if (pads.isEmpty()) Note("Bank ${state.bank + 1} has no sounds yet.")
        else MixerFaders(state, pads)
        // MM-P32: the scratch synth (pad 65) has its own fader, in no bank
        ScratchFader(state)
    }
}

/** MM-P32: the scratch synth's fader and mute, under the bank's faders. */
@Composable
private fun ScratchFader(state: AppState) {
    val P = state.project
    val sc = com.tideclock.messmachine.engine.Project.SCRATCH
    val k = P.kit.getOrNull(sc).orEmpty()
    if (k.isEmpty()) return
    val col = padColor(Color(state.lib.colorOf(k)))
    val vol = P.edit(k).vol.toFloat()
    val muted = P.mutes.contains(k)
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).tagged("mixer-scratch"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T("${(vol * 100).roundToInt()}", size = 10.sp, color = C.Dim, family = Mono, lines = 1)
            Vial(vol / 2f, col, true, "mixer-$sc", height = 112.dp) { x, on ->
                if (on) { val e = P.edit(k).copy(); e.vol = (x * 2f).toDouble().coerceIn(0.0, 2.0); state.setEdit(k, e, false) }
                else state.edit { }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T("SYNTH 65", size = 11.sp, color = C.Cream, spacing = .1.em, lines = 1)
            FitT(state.shortOf(k).uppercase(), size = 10.sp, color = C.Dim, lines = 2)
            Btn(if (muted) "Unmute" else "Mute", { state.toggleMute(k) }, on = muted, onColor = C.Riot, small = true, tight = true, tag = "mixer-scratch-mute")
        }
    }
}

@Composable
private fun MixerFaders(state: AppState, pads: List<Int>) {
    val P = state.project
    Column {
        // the bank fader (Nov 29, Tyler: "two separate things ... they shouldn't be interconnected"): the bank's own
        // volume on top of the pads' levels; moving it leaves every pad fader where it is, and the other way round
        var bankLvl by remember(state.bank, state.version) { mutableStateOf(P.bankVol[state.bank].toFloat()) }
        androidx.compose.foundation.layout.Box(Modifier.tagged("mixer-bank")) { SliderRow("Bank ${state.bank + 1}", bankLvl, 0f..2f, { "${(it * 100).roundToInt()}%" }, { nv ->
            bankLvl = nv
            state.setBankVol(state.bank, nv.toDouble(), false)
        }, { state.setBankVol(state.bank, bankLvl.toDouble()) }, accent = C.Yellow) }
        // MM-P6 (Dec 4, Tyler: "the mixers only showing up to eight different channels"): two rows of 8 that fit the
        // width. It was one sideways-scrolling row, but a Vial takes every touch on landing, so the row never scrolled
        // and pads past the first screen could not be reached.
        Column(Modifier.fillMaxWidth().padding(top = 8.dp).tagged("mixer-pads"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          for (row in pads.chunked(8)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (pd in row) {
                val k = P.kit[pd]
                val col = padColor(Color(state.lib.colorOf(k)))
                val vol = P.edit(k).vol.toFloat()
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    T("${(vol * 100).roundToInt()}", size = 10.sp, color = C.Dim, family = Mono, lines = 1)
                    Vial(vol / 2f, col, true, "mixer-$pd", height = 112.dp) { x, on ->
                        if (on) { val e = P.edit(k).copy(); e.vol = (x * 2f).toDouble().coerceIn(0.0, 2.0); state.setEdit(k, e, false) }
                        else state.edit { }
                    }
                    T("${pd + 1}", size = 11.sp, color = C.Cream, lines = 1, modifier = Modifier.padding(top = 2.dp))
                    // MM-P19: the short name, on two lines
                    FitT(state.shortOf(k).uppercase(), size = 8.sp, color = C.Dim, lines = 2, center = true)
                    Fingerprint(state, k, Modifier.padding(top = 2.dp, start = 3.dp, end = 3.dp))
                }
            }
            // a short row keeps the same fader width as a full one
            repeat(8 - row.size) { androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) }
          }
        }
    }
}
