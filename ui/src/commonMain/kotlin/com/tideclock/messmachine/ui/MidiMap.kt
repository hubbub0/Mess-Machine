package com.tideclock.messmachine.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState

/**
 * The MIDI map: a small panel that floats over the page while you teach a controller your layout. Touch a pad, a
 * Padiano key or a synth knob, then press keys (or turn knobs) on the controller: each one lands where the panel
 * says and the place moves on, to the right and then down. The page under it stays live, tabs included.
 */
@Composable
fun MidiMapPanel(state: AppState, modifier: Modifier = Modifier) {
    val c = state.midiCursor
    val next = if (c == null) "Touch what to teach" else "Next: ${state.midiLabel(c)}"
    Column(modifier.fillMaxWidth().sticker(C.Ink, shadow = 5.dp, borderColor = C.Yellow).tagged("midimap").padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = if (state.midiMapTucked) 6.dp else 8.dp)) {
        // Nov 29 (Tyler's review): one row tall when tucked, still listening, so it never hides what you are teaching.
        // Tap the title row (or drag it down) to tuck, up to open.
        Row(
            Modifier.fillMaxWidth()
                .pointerInput(state.midiMapTucked) {
                    detectVerticalDragGestures { _, dy -> if (dy > 6) state.midiMapTucked = true else if (dy < -6) state.midiMapTucked = false }
                },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            T(if (state.midiMapTucked) "MIDI · $next" else "MIDI MAP", size = 12.sp, color = C.Yellow, spacing = .06.em, lines = 1,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp).clickable { state.midiMapTucked = !state.midiMapTucked }.tagged("midimap-tuck").wrapContentHeight())
            if (state.midiShift) T("⇧", size = 13.sp, color = C.Pink, family = Mono)
            Btn("Skip", { state.midiSkip() }, small = true, tight = true, enabled = c != null, tag = "midimap-skip")
            Btn(if (state.midiMapTucked) "▴" else "▾", { state.midiMapTucked = !state.midiMapTucked }, small = true, tight = true, tag = "midimap-fold")
            CloseScrew({ state.switchMidiMap(false) }, tag = "midimap-done")
        }
        if (!state.midiMapTucked) {
            T(
                if (c == null) "Tap a pad, a Padiano key or chord box, or touch a knob, fader, the pitch wheel or the tempo."
                else if (c.kind in listOf("knob", "fx", "wheel", "dock", "lfo", "tempo", "vol")) "$next. Turn a knob or slider."
                else "$next. Press a key or button.",
                size = 13.sp, color = C.Cream, lines = 2, modifier = Modifier.padding(top = 4.dp),
            )
            T(state.midiLast.ifEmpty { "${state.midiNotes.size} keys and ${state.midiKnobs.size} knobs mapped." }, size = 11.sp, color = C.Dim, lines = 2,
                weight = androidx.compose.ui.text.font.FontWeight.Normal, family = Mono, modifier = Modifier.padding(top = 2.dp))
            var list by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // note #19: Run moves on by itself after each key; One at a time waits for the next tap
                // small keys, not a slider: a slider made the panel taller and it covered the first row of pads in Classic
                Btn("Run", { state.switchMidiRun(true) }, on = state.midiRun, small = true, tight = true, tag = "midimap-run")
                Btn("One by one", { state.switchMidiRun(false) }, on = !state.midiRun, small = true, tight = true, tag = "midimap-one")
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                Btn(if (list) "List ▴" else "List ▾", { list = !list }, on = list, small = true, tight = true, enabled = state.midiNotes.isNotEmpty() || state.midiKnobs.isNotEmpty(), tag = "midimap-list")
                Btn("Clear", { state.midiClearAll() }, small = true, tight = true, tier = Tier.Danger, enabled = state.midiNotes.isNotEmpty() || state.midiKnobs.isNotEmpty(), tag = "midimap-clear")
            }
            // Nov 29: presets instead of pages A to D: a whole map under a name, one tap to load
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val names = state.midiPresetNames()
                Select(state.midiPresetName.ifEmpty { "Presets" }, names.map { it to it }, { state.loadMidiPreset(it) }, tag = "midimap-presets")
                Btn("Save", { state.saveMidiPreset() }, small = true, tight = true, enabled = state.midiNotes.isNotEmpty() || state.midiKnobs.isNotEmpty(), tag = "midimap-save")
                if (state.midiPresetName.isNotEmpty() && state.midiPresetName in names)
                    Btn("Delete", { state.deleteMidiPreset(state.midiPresetName) }, small = true, tight = true, tier = Tier.Danger, tag = "midimap-delete")
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                Select("Buttons", state.midiActs, { state.midiAimAct(it) }, tag = "midimap-acts")
                // a knob on the picked pad's volume (Nov 18)
                // MM-P216 (Dec 23): "Vol" (PAD VOL was cut at 344 dp); the key aims at the picked pad's volume
                Btn("Vol", { state.midiAim(com.tideclock.messmachine.MidiTarget("vol", state.project.sel)) }, small = true, tight = true, tag = "midimap-vol", modifier = Modifier.widthIn(min = 44.rdp))
            }
            if (list) MidiMapList(state)
        }
    }
}

/** Every key and knob on the map as a row: what it plays, teach it again, or take it off. */
@Composable
private fun MidiMapList(state: AppState) {
    val rows = state.midiNotes.entries.sortedBy { it.key }.map { Triple(it.key as Int?, null as Int?, it.value) } +
        state.midiKnobs.entries.sortedBy { it.key }.map { Triple(null as Int?, it.key as Int?, it.value) }
    Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(top = 6.dp).tagged("midimap-rows")) {
        for ((note, cc, t) in rows) {
            val code = note?.let { "n$it" } ?: "c$cc"
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                T(note?.let { state.midiKeyName(it, false) } ?: state.midiKeyName(cc ?: 0, true), size = 12.sp, color = C.Yellow, family = Mono, lines = 1, modifier = Modifier.width(70.dp))
                T(state.midiLabel(t), size = 12.sp, color = C.Cream, lines = 1, modifier = Modifier.weight(1f))
                Btn("Teach", { state.midiReteach(note, cc) }, small = true, tight = true, tag = "midimap-teach-$code")
                Btn("✕", { state.midiForget(note, cc) }, small = true, tight = true, tier = Tier.Danger, tag = "midimap-x-$code")
            }
        }
    }
}
