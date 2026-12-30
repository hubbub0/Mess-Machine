package com.tideclock.messmachine.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.FX_STRIP
import com.tideclock.messmachine.Overlay
import com.tideclock.messmachine.Tab
import com.tideclock.messmachine.engine.Project

/**
 * The Edit tray's five drawers, in the order the tabs show them. MM-P215 (Dec 23, Tyler's go): Keys became Padiano (Key
 * means the musical key only) and More became Pad settings (More means the bar's overflow only); the ids stay.
 */
val EDIT_TABS = listOf("sound" to "Sound", "fx" to "FX", "keys" to "Padiano", "mod" to "Mod", "more" to "Pad settings")

/** MM-P215: each drawer's picture, by id (the words changed, the pictures did not need to). */
val EDIT_TAB_ICONS = mapOf("sound" to "Sound", "fx" to "FX", "keys" to "Keys", "mod" to "Mod", "more" to "Screwdriver")

/**
 * The Edit tray (the overhaul's last build): Edit, then a pad, opens everything about that pad in one place, in five
 * drawers. Sound is the sound itself, FX its faders and filter, Padiano how it plays as notes, Mod what moves it (the
 * LFO, the XY square, lanes), Pad settings the rest (mute, solo, route, move, clear). The pad menu's list is the Classic
 * layout's way in and is still there.
 */
@Composable
fun EditTray(state: AppState, pad: Int) {
    val P = state.project
    val k = P.kit.getOrNull(pad).orEmpty()
    if (k.isEmpty()) { T("This pad is empty.", size = 13.sp, color = C.Dim); return }
    val col = padColor(Color(state.lib.colorOf(k)))
    val scratch = pad == Project.SCRATCH
    // accounts: someone else has this pad's Edit tray open right now. One line, in their colour, no question.
    state.shapingToo(pad)?.let { who ->
        T(who.name.ifEmpty { "Someone" } + " is shaping this too", size = 12.sp, color = personColor(who.colour), weight = androidx.compose.ui.text.font.FontWeight.Medium,
            lines = 1, modifier = Modifier.padding(bottom = 6.dp))
    }
    // MM-P164 (Dec 20): the Edit tray folds to its drawer names; a name opens the tray again at that drawer
    val folded = state.folds.folded(com.tideclock.messmachine.Folds.EDIT)
    fun pick(id: String) { state.pickEditTab(id); if (folded) state.folds.switch(com.tideclock.messmachine.Folds.EDIT, false) }
    Row(Modifier.fillMaxWidth().tagged(if (folded) "folded-edit" else "edit-tabs"), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((id, name) in EDIT_TABS) {
            if (UiLook.panel) {
                // the panel Look: five drawer keys, the open drawer's lamp lit in the pad's colour; narrow words, so a Fold's cover fits them
                val on = state.editTab == id
                androidx.compose.foundation.layout.Box(
                    // MM-P251 (Dec 28): 44 real dp tall; MM-P252: the open drawer's lamp is the one amber lamp
                    Modifier.weight(1f).heightIn(min = 44.rdp)
                        .bakelite(on, Hw.Amber, false).clickable { pick(id) }.tagged("edit-tab-$id")
                        .semantics { selected = on }.padding(start = 2.dp, end = 2.dp, bottom = UiLook.lip),
                    contentAlignment = Alignment.Center,
                ) {
                    // Nov 22: each drawer key carries its icon over its word
                    androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Nov 24: a smaller icon, so the drawer keys are shorter
                        Icons.named(EDIT_TAB_ICONS[id] ?: name)?.let { InlayIcon(it, 22.dp * UiLook.big, on, name) }
                        // MM-P215: a two-word drawer name (PAD SETTINGS) stacks one word a line, so each keeps its size
                        for (w in name.uppercase().split(' '))
                            T(w, size = 11.sp, color = pickWord(on).copy(alpha = 1f), lines = 1, spacing = 0.em, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal)
                    }
                }
            } else Btn(name, { pick(id) }, on = state.editTab == id, onColor = col, small = true, tight = true,
                tag = "edit-tab-$id", modifier = Modifier.weight(1f))
        }
        FoldTab(state, com.tideclock.messmachine.Folds.EDIT, "fold-edit", accent = col)
    }
    if (folded) return
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).tagged("edit-${state.editTab}")) {
        when (state.editTab) {
            "sound" -> {
                val recHere = state.micOn && state.micPad == pad
                Wrap(gap = 6.dp) {
                    Btn("Hear it", { state.preview(k) }, tag = "menu-hear")
                    if (Project.isSynth(k)) Btn("◎ Synth", { state.closeEdit(); state.tab = Tab.Synth }, tag = "menu-synth")
                    else Btn("✂ Sample", { state.closeEdit(); state.overlay = Overlay.Doctor(k) }, tag = "menu-doctor")
                    // the scratch synth (no bank, no grid square) keeps only what makes sense off the grid
                    if (!scratch) {
                        Btn("Swap sound", { state.closeEdit(); state.overlay = Overlay.Picker(pad) }, tag = "menu-swap")
                        Btn(if (recHere) "■ Stop recording" else "● Record onto it", { state.closeEdit(); state.askRecord(pad) }, enabled = !state.micOn || recHere, tag = "menu-record")
                        if (!recHere) Btn("◉ Auto sample", { state.closeEdit(); state.askAutoSample(pad) }, enabled = !state.micOn, tag = "menu-autosample")
                        Btn(if (k in state.favs) "★ Starred" else "☆ Star", { state.toggleFav(k) }, on = k in state.favs, tag = "menu-star")
                        Btn("Keep in Workbench", { state.keepInBench(pad) }, tag = "menu-keep")
                        Btn("Share this sound", { state.shareSoundWav(k) }, tag = "menu-share")
                    }
                }
                // MM-P235: the sound's key (or a one-shot's note) where you edit it
                if (!Project.isSynth(k)) state.soundKeys.label(k).takeIf { it.isNotEmpty() }?.let { Note("Key: $it", color = C.Dim, size = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
            }
            "fx" -> {
                FxStrip(state, pad, col)
                // the panel Look's vials carry their own lamps (in, out, hold for Auto): no rows of chips under them
                if (!UiLook.panel) FxTray(state, pad)
                else Help("Drag a vial to fill it. Its lamp takes the effect out and back; hold the lamp for its Auto lane.", Modifier.padding(top = 4.dp))
            }
            "keys" -> {
                Wrap(gap = 6.dp) {
                    if (!scratch) Btn(if (pad in state.keyboards) "Padiano: hide" else "Padiano under this row", { state.togglePack(pad) }, on = pad in state.keyboards, onColor = col, tag = "menu-piano")
                    Btn(if (state.levelsPad == pad) "16 Levels: off" else "16 Levels: soft to hard", { state.switchLevels(pad) }, on = state.levelsPad == pad, tag = "menu-levels")
                }
                T("GLIDE", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                GlideTray(state, pad)
            }
            "mod" -> {
                // the XY square first: one tap, where the thumb lands; the LFO below it fills the drawer
                Wrap(Modifier.padding(bottom = 8.dp), gap = 6.dp) {
                    // MM-P152 (Dec 19): the XY pad icon on every XY key
                    Btn("XY square: ${state.xyOf(pad).name}", { state.closeEdit(); state.overlay = Overlay.Xy(pad) }, icon = "XY square", tag = "menu-xy")
                }
                LfoStrip(state, pad, col)
                LfoTray(state, pad)
                T("RECORD A LANE FOR", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                Wrap(gap = 6.dp) {
                    for ((t, name) in FX_STRIP) Btn(name, { state.openLaneHere(pad, t) }, small = true, tight = true, tag = "edit-lane-$t", icon = name)
                }
            }
            else -> {
                // MM-DS9 (Dec 30): Mute, Solo and Route share one row (KeyGrid), and the two Clear keys come up under Move so
                // they stay in view (they sat under the FannyPack strips, below the tray's edge)
                KeyGrid(3, tag = "menu-keys") { i, m ->
                    when (i) {
                        0 -> Btn(if (P.mutes.contains(k)) "Unmute" else "Mute", { state.toggleMute(k) }, m, on = P.mutes.contains(k), onColor = C.Riot, grid = true, icon = "Mute", tag = "menu-mute-$pad")
                        1 -> Btn(if (P.solos.contains(k)) "Unsolo" else "Solo", { state.toggleSolo(k) }, m, on = P.solos.contains(k), grid = true, icon = "Solo", tag = "menu-solo-$pad")
                        else -> Btn("Route: " + (if (P.opt(pad).route == 0) "mix" else "bus ${P.opt(pad).route}"), { state.cycleRoute(pad) }, m, grid = true, icon = "Route", tag = "menu-route")
                    }
                }
                if (!scratch) Btn("Move to another pad", { state.closeEdit(); state.armSwap(pad) }, Modifier.padding(top = 6.dp), tag = "menu-move")
                // a Wrap, so on a 344 dp phone Clear pad goes under Clear from loop instead of being cut
                if (!scratch) Wrap(Modifier.padding(top = 6.dp), gap = 6.dp) {
                    if (P.pat().usedBy(k)) Btn("Clear from loop ${Project.LETTERS[P.cur]}", { state.clearSoundInLoop(pad) }, tier = Tier.Danger, tag = "menu-clearloop")
                    Btn("Clear pad", { state.closeEdit(); state.clearPad(pad) }, tier = Tier.Danger, tag = "menu-clear")
                }
                if (!scratch) T("FANNYPACK STRIPS", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                if (!scratch) PackTray(state, pad)
            }
        }
    }
}
