package com.tideclock.messmachine.ui

import com.tideclock.messmachine.Feat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Overlay
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Theory

@Composable
fun PadsScreen(state: AppState) {
    val P = state.project
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Nov 29 (Tyler's review, "more room under the keys"): with Pad size on Fit the pads shrink so the four rows and
    // whatever is open under them fit the screen, down to two thirds of their full size; Medium and Big stay fixed
    val full = minOf(maxWidth - 38.dp, 560.rdp)
    val packs = if (state.keysMode || state.stepMode) 0 else state.keyboards.count { it / Project.BANK == state.bank }
    // MM-P63 (Dec 9, Tyler: "it didn't do anything between fit and medium... small could even be a little smaller"):
    // Small, Medium and Big. Medium is a set size between the two that also shrinks to fit what is open under it (the old
    // Fit); never under the 64 real dp floor for a drum pad (Nov 22)
    // Small may go to 80% of the drum pad floor (Tyler asked for it smaller); Medium sits halfway between Small and Big
    val floor = minOf(full, Floor.PAD.rdp * 4 + 30.dp)
    val small = minOf(full, maxOf(full * .62f, Floor.PAD.rdp * 3.2f + 30.dp))
    // Medium never goes under the 64 real dp drum pad floor (only Small, by choice, does)
    val medium = maxOf(floor, (small + full) / 2)
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    // MM-P203: the bank row and the Face/Beatbox row, measured, so the pads know the room left between them
    var bankH by remember { mutableStateOf(73f) }
    var faceH by remember { mutableStateOf(60f) }
    // MM-R6: no Face and Beatbox row below Inchworm, so the pads get its height
    val faceRow = state.opens(Feat.FACE) || state.opens(Feat.BEATBOX)
    val fill = padFillSize(state, maxWidth.value, maxHeight.value, bankH, if (faceRow) faceH else 0f, packs)
    val padW = when {
        fill != null -> fill.gridW.dp
        state.padSize == "big" -> full
        state.padSize == "small" -> small
        else -> minOf(medium, (maxHeight - 84.dp - 190.dp * packs).coerceIn(minOf(medium, maxOf(full * (2f / 3f), floor)), full))
    }
    // MM-P216: one name size for all 16 pads on screen (9 sp or more, up to three lines)
    val padH = fill?.padH ?: ((padW.value - 30f) / 4f)
    val nameSp = padNameSize(state, (padW.value - 30f) / 4f, padH)
    ScrollPane {
        PlayViews(state)
        // MM-P203: when the pads cannot grow any taller (1.4 times their width), the spare room goes above them, so the
        // grid sits low by the thumbs and the band under Face and Beatbox stays small
        if (fill != null && fill.spare > 1f) Spacer(Modifier.height(fill.spare.dp))
        // the bank numbers and the picked pad's sound. Its menu, Hold and chords are on the bottom dock, which stays on
        // screen however far down the page you are (build 84, Tyler's Nov 17 note)
        Row(Modifier.onSizeChanged { bankH = it.height / dens }.fillMaxWidth().padding(bottom = 12.dp, end = if (state.stepMode) 4.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(if (state.stepMode) 6.dp else 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.stepMode) BarButtons(state) else BankButtons(state)
        }
        if (state.levelsPad >= 0) Box(Modifier.fillMaxWidth().clickable { state.switchLevels() }.tagged("levels-banner")) {
            Note("16 LEVELS: " + state.lib.titleOf(state.project.kit.getOrElse(state.levelsPad) { "" }).uppercase() + " · TAP TO STOP", color = C.Yellow)
        }
        if (state.stepMode) Note("STEP MODE · " + state.lib.titleOf(state.selKey()).ifEmpty { "the picked pad" }.uppercase() + " · BAR ${state.page + 1}",
            color = C.Yellow, modifier = Modifier.padding(bottom = 8.dp))
        // Nov 22 sizing: the pads no longer shrink a second time with View size (the density already scales them);
        // they fill the width, up to 560 real dp, so a drum pad stays well over 64 real dp on any phone
        Box(Modifier.fillMaxWidth().widthIn(max = maxOf(560.rdp, padW)).align(Alignment.CenterHorizontally)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (r in 0 until 4) {
                    Row(Modifier.align(Alignment.CenterHorizontally).widthIn(max = padW).fillMaxWidth().tagged("pad-row-$r"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (c in 0 until 4) if (state.stepMode) StepPad(state, r * 4 + c, Modifier.weight(1f))
                            else Pad(state, r * 4 + c, Modifier.weight(1f), height = fill?.padH?.dp, nameSp = nameSp)
                    }
                    // an open FannyPack drops right here, under its pad's row (one per row)
                    if (!state.keysMode && !state.stepMode) for (pad in state.keyboards.toList()) {
                        if (pad / Project.BANK == state.bank && (pad % Project.BANK) / 4 == r) FannyPack(state, pad)
                    }
                }
            }
            // MM-P166, Fix list D12: the recording strip now sits at the top of the page, where the recording banner was (App.kt)
        }
        // MM-P145: the Beatbox key sits under the pads, right where its card opens. In the bank row it squeezed the bank
        // numbers to 22 dp on a phone with the dock open (build 396; the same bug as build 80's Sample and Menu)
        // MM-P150 (Dec 19, Tyler: "I want face to be able to be accessible from in here ... maybe we put face right there"):
        // the Face key beside Beatbox; the Face's Pads key comes back. Settings, Play tab shows still picks which opens first
        // MM-P180 (Dec 22, Tyler: "face on this side and beatbox on this side"): the bottom row of the pads area, where the
        // Face screen's own Pads key sits: Face on the left, Beatbox on the right
        // MM-R6 (Dec 27): both keys open at Inchworm, so a new install's first screen has three fewer things on it
        if (!state.stepMode && (state.opens(Feat.FACE) || state.opens(Feat.BEATBOX))) Row(Modifier.onSizeChanged { faceH = it.height / dens }.align(Alignment.CenterHorizontally).widthIn(max = padW).fillMaxWidth().padding(top = 10.dp).tagged("face-beat-row"),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (state.opens(Feat.FACE)) Btn("Face", { state.face.show(true) }, small = true, tight = true, icon = "Face", tag = "face-key", modifier = Modifier.widthIn(min = Floor.KEY.rdp)) else Spacer(Modifier.width(1.dp))
            if (state.opens(Feat.BEATBOX)) BeatboxKey(state)
        }
        if (state.vocal.beatCard && !state.stepMode) BeatboxCard(state)
        if (state.showFx) FxPanel(state)
        // MM-P76 (Dec 13): the Card Shelf, in the space kept free under the pads (MM-P1); a sheet opened there takes its place
        // MM-P129: hidden for now (CARD_SHELF_SHOWN)
        if (CARD_SHELF_SHOWN && state.cardShelf && !state.keysMode && !state.stepMode && !state.showFx && state.keyboards.isEmpty()) CardShelf(state)
        if (!state.keysMode && state.keyboards.isEmpty()) {
            Help(
                "Tap a pad to play it. On an empty pad, the top corner records and the bottom corner picks a sound; or swipe it left for a synth, up for Sounds, right to record after a count, down to record now. Swipe a pad with a sound up to mute it, down for its Padiano, left for its Sample sheet, right for its FX (Edit there opens everything about it). " +
                    "The key, on the bar at the bottom, sets the scale and chords. Repeat rolls whatever you hold, and with Rec on while playing, every hit lands in the loop.",
                modifier = Modifier.padding(top = 14.dp),
            )
        }
    }
    }
}

/** Step mode's bar numbers in place of the banks: which bar of the loop the 16 pads show. */
@Composable
private fun RowScope.BarButtons(state: AppState) {
    val bars = state.project.pat().len / 16
    T("BAR", size = 11.sp, color = C.Yellow, spacing = .1.em)
    for (b in 0 until maxOf(1, minOf(bars, 8))) {
        Btn("${b + 1}", modifier = Modifier.weight(1f), onClick = { state.page = b }, on = state.page == b, small = true, onColor = C.Yellow, tag = "stepbar-$b")
    }
}

/** One step in step mode: lit when it plays, outlined when the loop is on it. */
@Composable
fun StepPad(state: AppState, d: Int, modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val vv = state.version
    val P = state.project
    val k = state.selKey()
    val j = state.page * 16 + d
    val on = k.isNotEmpty() && P.pat().step(k, j)
    val col = if (k.isEmpty()) C.Card else padColor(Color(state.lib.colorOf(k)))
    val now = state.playing && state.heardPat == P.cur && state.heardStep == j
    Box(
        modifier
            .aspectRatio(1f)
            .tagged("steppad-$d")
            .drawBehind {
                val r = CornerRadius(7.dp.toPx())
                drawRoundRect(if (on) col else if (d % 4 == 0) C.Card2 else C.Card, cornerRadius = r)
                drawRoundRect(if (now) C.Yellow else if (on) C.Cream else C.Empty, cornerRadius = r, style = Stroke(width = (if (now) 5 else 2).dp.toPx()))
            }
            .pointerInput(d, k) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    state.stepPadTap(d)
                }
            }
            .padding(8.dp),
    ) {
        T("${j + 1}", size = 12.sp, color = if (on) ink(col) else C.Dim, family = Mono, modifier = Modifier.align(Alignment.TopStart))
    }
}

/** The bank worm, taking whatever width the row has left, and the one Click key beside it (MM-P206). */
@Composable
private fun RowScope.BankButtons(state: AppState) {
    // Nov 23 (Tyler: "tapping Click isn't working most of the time"): the live settings are not Compose state; reading
    // liveV makes this redraw when one changes (Click toggled, but its key only showed it on the next redraw)
    @Suppress("UNUSED_VARIABLE") val lvBump = state.liveV
    // MM-P64: banks 2 to 4 open at Inchworm; before that the worm stays away and bank 1 is all there is
    if (!state.opens(com.tideclock.messmachine.Feat.BANKS)) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
    else {
    // MM-P149 (Dec 19, Tyler: "the worm should be ... a minimum of probably two or three times as big"): the BANK word went
    // and Click and Count stack in one narrow column, so the worm takes the row (each bank at least 44 dp wide at 360 dp
    // with the sidebar open)
    // MM-P23 (Dec 7): the four banks as Tyler's earthworm (Creatures.kt). Tap a ring picks, hold mutes (Nov 21), as the chips did
    Earthworm(state, "banks", { "bank-$it" }, if (state.keysMode) -1 else state.bank, !state.keysMode && !LocalLocked.current, Modifier.weight(1f).levelGlow(state, com.tideclock.messmachine.Feat.BANKS))
    }
    // Nov 22 (Tyler: "click and count should be just on the main screen"): in the room the Sample key left
    // Nov 24: on a wide screen they moved up to the top bar, on every page
    if (!topClick()) {
        // MM-P206 (Dec 23, Tyler's go): Click and Count are one key here, a whole key tall: tap the click, swipe up or
        // down the count-in (ClickCountKey.kt). MM-P149's two half keys gave the app's smallest word and a cut COUNT 1
        ClickCountKey(state, Modifier.tagged("bank-stack"))
    }
}

/**
 * One key on the bottom dock: its tag, when it goes into ⋯ (higher goes first, 0 never), its words, and how it draws.
 * MM-P208: [blank] holds a key's slot on a tab where it does nothing (Re-pitch on Synth), so every key after it keeps
 * its place.
 */
private class DockKey(val tag: String, val prio: Int, val words: List<String>, val blank: Boolean = false, val body: @Composable (Modifier) -> Unit)

/** Dec 9 (MM-P37): the bottom dock's keys, shared by the bottom dock and the side rail. */
private fun dockKeys(state: AppState): ArrayList<DockKey> {
        val keys = ArrayList<DockKey>()
        // MM-P208 (Dec 23, Tyler's go): one order on every tab. Hold, Chords, Repeat and Mute come first, in the same
        // slots on Play, My Desk and Synth; the keys only some pages use come after them (MIDI, Mixer, Re-pitch, Drop)
        val classic = state.layout == "classic"
        if (classic) {
            keys.add(DockKey("open-padmenu", 0, listOf("Menu")) { m ->
                // Menu, then tap anything: its settings. Menu twice: what you touched last (Nov 18)
                Box(m, contentAlignment = Alignment.Center) {
                    BarBtn(state, if (state.menuArmed) "Menu ●" else "Menu", "Menu", { state.menuTap() }, on = state.menuArmed || state.padMenu >= 0 || state.tray != null, onColor = C.Yellow,
                        enabled = !state.locked, tag = "open-padmenu", word = "Menu", modifier = Modifier.fillMaxWidth())
                    if (state.padMenu >= 0) PadMenu(state, state.padMenu)
                }
            })
            // the picked pad's FannyPack: one tap zips it open under its row, or shut
            if (state.opens(com.tideclock.messmachine.Feat.PAD_SWIPES)) keys.add(DockKey("pack-toggle", 6, listOf("Pack"), blank = state.tab == com.tideclock.messmachine.Tab.Synth) { m ->
                // MM-P174: the Padiano key wears Sing's badge while Sing plays a pad whose Padiano is shut
                if (state.tab == com.tideclock.messmachine.Tab.Synth) Spacer(m) else Box(m) {
                BarBtn(state, "Pack", "Pack", { state.togglePack(state.project.sel) }, on = state.project.sel in state.keyboards, onColor = C.Teal,
                    enabled = !state.locked && !state.keysMode && state.project.kit.getOrNull(state.project.sel).orEmpty().isNotEmpty(), tag = "pack-toggle", word = "Pack", modifier = Modifier.fillMaxWidth())
                SingDockBadge(state)
                }
            })
        }
        // MM-P64: before the MIDI key opens (Moth), the pad menu (a hold on a pad) hangs off Hold instead
        val menuOnHold = state.layout != "classic" && !state.opens(com.tideclock.messmachine.Feat.MIDI)
        keys.add(DockKey("hold-toggle", 3, listOf("Hold", "Last", "8/8")) { m ->
            Box(m, contentAlignment = Alignment.Center) {
                // review fix (Dec 19): on the Face, Hold is both silver fillings (face notes never use the pads' Hold)
                if (state.tab == com.tideclock.messmachine.Tab.Pads && state.face.on) BarBtn(state, if (state.face.teethHeld) "● Hold" else "○ Hold", "Hold", { state.face.holdTeeth() },
                    on = state.face.teethHeld, onColor = C.Yellow, tag = "hold-toggle", word = "Hold", modifier = Modifier.fillMaxWidth())
                else BarBtn(state, if (!state.holdOn) "○ Hold" else if (state.holdCount == 0) "● Last" else "● ${state.latched.size}/${state.holdCount}", "Hold", { state.switchHold() },
                    on = state.holdOn, onColor = C.Yellow, tag = "hold-toggle", word = if (!state.holdOn) "Hold" else if (state.holdCount == 0) "Last" else "${state.latched.size}/${state.holdCount}", modifier = Modifier.fillMaxWidth())
                if (menuOnHold && state.padMenu >= 0) PadMenu(state, state.padMenu)
            }
        })
        if (state.opens(com.tideclock.messmachine.Feat.CHORDS)) keys.add(DockKey("chords-toggle", 2, listOf("Chords")) { m ->
            BarBtn(state, if (state.chordMode == "off") "○ Chords" else "● Chords", "Chords", { state.toggleChords() }, on = state.chordMode != "off", onColor = C.Teal, tag = "chords-toggle", word = "Chords", modifier = m.levelGlow(state, com.tideclock.messmachine.Feat.CHORDS))
        })
        // the perform effects (stutter, echo throw, tape stop...), moved down from the view row (Nov 18)
        if (state.layout == "classic") { if (state.tab == com.tideclock.messmachine.Tab.Pads && state.opens(com.tideclock.messmachine.Feat.FX)) keys.add(DockKey("fx-toggle", 1, listOf("FX")) { m ->
            BarBtn(state, "FX", "FX", { state.showFx = !state.showFx }, on = state.showFx, onColor = C.Pink, tag = "fx-toggle", word = "FX", modifier = m)
        }) }
        // build 107: Repeat sits beside Hold (the throws moved into the perform row); Edit, then Repeat, for its rate
        else if (state.opens(com.tideclock.messmachine.Feat.REPEAT)) keys.add(DockKey("repeat-toggle", 1, listOf("Repeat")) { m ->
            // Dec 22 (Tyler): tap plays Arp up-down; swipes up, down, left and right and a hold are RepeatSwipes.kt's
            BarBtn(state, if (state.live.nr) "● Repeat" else "○ Repeat", "Repeat", { state.repeatKey.tap() }, on = state.live.nr, onColor = C.Pink, tag = "repeat-toggle", word = "Repeat",
                modifier = m.levelGlow(state, com.tideclock.messmachine.Feat.REPEAT).repeatKeyGestures(state, "repeat-toggle"))
        })
        // Nov 21 (second video): MUTE turns the pads into mute switches (hold it, or tap it to stay on); DROP, held,
        // leaves only the pads you touch
        if (state.opens(com.tideclock.messmachine.Feat.MUTE_DROP)) keys.add(DockKey("mute-key", 4, listOf("Mute")) { m ->
            PressKey({ down, quick -> if (down) state.muteHeld = true else { state.muteHeld = false; if (quick) state.switchMuteMode() } }, m) {
                BarBtn(state, "Mute", "Mute", {}, on = state.muting, onColor = Hw.Oxblood, enabled = !state.locked, tag = "mute-key", word = "Mute", modifier = Modifier.fillMaxWidth())
            }
        })
        if (!classic) {
            // Nov 29 (Tyler's review: "edit doesn't particularly need to exist anymore ... fanny pack doesn't really need to
            // exist anymore", the swipes do both): their places go to MIDI, Mixer and Re-pitch. The pad menu still opens
            // from a pad (hold), anchored on the MIDI key.
            if (state.opens(com.tideclock.messmachine.Feat.MIDI)) keys.add(DockKey("midi-key", 0, listOf("MIDI")) { m ->
                Box(m, contentAlignment = Alignment.Center) {
                    BarBtn(state, "MIDI", "MIDI map", { state.switchMidiMap() }, on = state.midiMapOn, onColor = C.Yellow, enabled = !state.locked, tag = "midi-key", word = "MIDI", modifier = Modifier.fillMaxWidth())
                    if (state.padMenu >= 0) PadMenu(state, state.padMenu)
                }
            })
            if (state.opens(com.tideclock.messmachine.Feat.MIXER)) keys.add(DockKey("mixer-key", 6, listOf("Mixer")) { m ->
                BarBtn(state, "Mixer", "Mixer", { state.switchMixerView() }, on = state.mixerOn && state.tab == com.tideclock.messmachine.Tab.Steps, onColor = C.Teal,
                    enabled = !state.locked, tag = "mixer-key", word = "Mixer", modifier = m)
            })
            // MM-P208: on Synth the Re-pitch slot stays, empty, so the dock is laid out the same on every tab
            if (state.opens(com.tideclock.messmachine.Feat.REPITCH)) keys.add(DockKey("repitch-key", 6, listOf("Re-pitch"), blank = state.tab == com.tideclock.messmachine.Tab.Synth) { m ->
                if (state.tab == com.tideclock.messmachine.Tab.Synth) Spacer(m) else BarBtn(state, "Re-pitch", "Tuning fork", { state.repitchPicked() }, onColor = C.Pink,
                    enabled = !state.locked && state.project.kit.getOrNull(state.project.sel).orEmpty().isNotEmpty(), tag = "repitch-key", word = "Re-pitch", modifier = m)
            })
        }
        if (state.opens(com.tideclock.messmachine.Feat.MUTE_DROP)) keys.add(DockKey("drop-key", 5, listOf("Drop")) { m ->
            PressKey({ down, _ -> state.drop(down) }, m) {
                BarBtn(state, "Drop", "Drop", {}, on = state.dropOn, onColor = C.Pink, enabled = !state.locked, tag = "drop-key", word = "Drop", modifier = Modifier.fillMaxWidth())
            }
        })
        return keys
}

/**
 * The bottom dock (build 84, Tyler's Nov 17 note): Menu for the picked pad, Hold, Chords on or off and the key,
 * on a bar that stays put under the page while it scrolls. Shown on Play, My Desk and Synth. The key button opens
 * the key, chord and Hold settings just above it, so they never sit at the top of a page you have scrolled down.
 */
@Composable
fun BottomDock(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    @Suppress("UNUSED_VARIABLE") val sv = state.selV
    @Suppress("UNUSED_VARIABLE") val vv = state.version
    val P = state.project
    val dockDens = androidx.compose.ui.platform.LocalDensity.current.density
    // MM-P233: the dock's height, so the settings tray can sit right on top of it
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { TabBarRoom.dockDp = 0f } }
    Column(Modifier.fillMaxWidth().onSizeChanged { TabBarRoom.dockDp = it.height / dockDens }.rail(state).drawBehind {
        drawLine(if (UiLook.panel) Hw.Brass else C.Teal, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 2.dp.toPx())
    }.tagged("bottomdock")) {
        if (state.keysBarOpen) KeysPanel(state)
        // Nov 22 sizing (Tyler: "build it"): every key in the bar is the same width, 44 real dp sized for its widest word
        // where there is room. On a narrow screen (his folded phone) they go down to 38 real dp rather than leave the bar:
        // he needs Chords and Repeat there. Only on a screen narrower still does a key go behind More (Pack first).
        val keys = dockKeys(state)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
            val tm = androidx.compose.ui.text.rememberTextMeasurer()
            val dens = androidx.compose.ui.platform.LocalDensity.current
            val wordStyle = androidx.compose.ui.text.TextStyle(fontFamily = Block, fontWeight = FontWeight.Black, fontSize = (maxOf(9.5f * UiLook.big, TEXT_FLOOR)).sp)
            val wordW = keys.maxOf { k -> k.words.maxOf { w -> with(dens) { tm.measure(w.uppercase(), wordStyle).size.width.toDp().value } } } * .86f + 10f
            val base = maxOf(Floor.KEY.rdp.value, wordW, if (state.look == "panel") 46.rdp.value * UiLook.big else 38f)
            val gap = 5f
            val plan = BarPlan.plan(keys.map { it.prio }, maxWidth.value, base, gap, base, Floor.READOUT.rdp.value, Floor.KEY_TIGHT.rdp.value)
            // MM-P208: a blank slot (Re-pitch on Synth) never goes behind More, and never brings More up on its own
            val over = plan.overflow.filter { !keys[it].blank }.map { keys[it].tag }.toSet()
            val moreKeys = plan.overflow.filter { !keys[it].blank }
            androidx.compose.runtime.SideEffect { if (state.dockOverflow != over) state.dockOverflow = over }
            // MM-P216: one word size for the dock (BarWords.kt), from the words its keys can show and the slot width
            val dockWord = barWord(keys.filter { !it.blank }.flatMap { it.words } + "More", plan.slot)
            androidx.compose.runtime.CompositionLocalProvider(LocalBarWord provides dockWord) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                for (i in plan.shown) keys[i].body(Modifier.width(plan.slot.dp))
                if (plan.overflow.isNotEmpty() && moreKeys.isEmpty()) Spacer(Modifier.width(base.dp))
                if (moreKeys.isNotEmpty()) Box(Modifier.width(base.dp), contentAlignment = Alignment.Center) {
                    BarBtn(state, "More", "More", { state.dockMoreOpen = true }, on = state.dockMoreOpen, onColor = C.Yellow, tag = "dock-more", word = "More", modifier = Modifier.fillMaxWidth())
                    DropdownMenu(expanded = state.dockMoreOpen, onDismissRequest = { state.dockMoreOpen = false }, modifier = Modifier.background(if (UiLook.panel) Hw.Plate else C.Ink).tagged("dock-more-menu")) {
                        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                            // a key in here closes the menu when the finger lifts (after it has done its job)
                            for (i in moreKeys) Box(Modifier.pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    waitForUpOrCancellation(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                                    state.dockMoreOpen = false
                                }
                            }) { keys[i].body(Modifier.width(plan.slot.dp)) }
                        }
                    }
                }
            // Nov 21 fix: the chord shows only while Chords is on (it used to show the last one with Chords off)
            // MM-P216: the key in shorthand ("Cm"), so the readout never cuts it
            val keyText = keyShort(P.root, P.scale) + (if (state.chordMode != "off") " · " + chordName(state.chordMode).lowercase() else "") + if (state.keysBarOpen) " ▾" else " ▴"
            // MM-P235: while Listen is on, the key it hears rides the readout beside a small ear ("" until it names one)
            val jh = state.jam.heard
            val earKey = if (!state.jam.on) null else if (jh == null || jh.key.isEmpty()) "?" else keyShort(jh.root, if (jh.minor) "Minor" else "Major")
            // MM-P64: the key panel opens at Caterpillar
            if (!state.opens(com.tideclock.messmachine.Feat.KEY_PANEL)) Spacer(Modifier.weight(1f))
            else if (state.look == "classic") Btn(keyText + (if (earKey != null) " · ear $earKey" else ""), { state.switchKeysBar() }, small = true, tight = true, tier = Tier.Quiet, tag = "keysbar-open", modifier = Modifier.weight(1f))
            // Nov 21 video: in the panel Look the key reads out on an amber LCD like BPM and Loop (the pink key tile was left over)
            else if (UiLook.panel) BoxWithConstraints(Modifier.weight(1f).padding(start = 4.dp, end = 2.dp).heightIn(min = 44.dp).lcd().clickable { state.switchKeysBar() }.tagged("keysbar-open")
                .padding(horizontal = 6.dp, vertical = 4.dp), contentAlignment = Alignment.CenterStart) {
                // MM-P74 F5 (Dec 13): two lines. MM-P216 (Dec 23): the key in shorthand ("Cm") over the chord set, in the
                // longest form that fits ("TRIADS", "BASEMENT", "BM"), so it never ends in "..." at any width
                val lcd = Lcd
                val chordStyle = androidx.compose.ui.text.TextStyle(fontFamily = lcd, fontSize = 10.sp)
                val room = constraints.maxWidth
                val chord = chordLine(state.chordMode, room) { tm.measure(it, chordStyle, maxLines = 1, softWrap = false).size.width }
                Column {
                    T(keyShort(P.root, P.scale) + if (state.keysBarOpen) " ▾" else " ▴", size = 15.sp, color = Hw.Amber, lines = 1, family = Lcd, weight = androidx.compose.ui.text.font.FontWeight.Normal)
                    if (earKey != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.tagged("dock-ear")) {
                        EarMark(Hw.Amber, 11.dp)
                        T(" $earKey", size = 9.5.sp, color = Hw.Amber, lines = 1, family = Lcd, weight = androidx.compose.ui.text.font.FontWeight.Normal)
                    }
                    else if (chord.isNotEmpty()) T(chord, size = 9.5.sp, color = Hw.Amber.copy(alpha = .8f), lines = 1, family = Lcd, weight = androidx.compose.ui.text.font.FontWeight.Normal)
                }
            }
            else Row(Modifier.weight(1f).clickable { state.switchKeysBar() }.tagged("keysbar-open"), verticalAlignment = Alignment.CenterVertically) {
                PixIcon("Key and scale", 30.dp)
                T(keyText.uppercase(), size = 11.sp, color = railText(state), lines = 1, modifier = Modifier.padding(start = 6.dp))
                if (earKey != null) Row(Modifier.padding(start = 6.dp).tagged("dock-ear"), verticalAlignment = Alignment.CenterVertically) {
                    EarMark(railText(state), 12.dp)
                    T(" $earKey", size = 11.sp, color = railText(state), lines = 1)
                }
            }
            }
            }
        }
    }
}

/** Key, scale, chord type, play or show, and Hold's count: opened from the bottom dock's key button. */
@Composable
fun KeysPanel(state: AppState) {
    val P = state.project
    // clear of the rail's screws at the edges (the HOLD word sat on one)
    // MM-P33 (Dec 7): the key panel has the pull bar too: strip (the key alone), half or full
    @Suppress("UNUSED_VARIABLE") val shv = state.sheetV
    val sheet = state.sheetSize("keys")
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 4.dp).tagged("keys-panel")) {
        PullBar(state, "keys", "The key")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T("THE KEY", size = 11.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.weight(1f))
            if (sheet == 0) {
                // MM-P90: no arrow keys; drag the letter
                RootDrag(state, "strip-root", small = true)
                T(P.scale.lowercase(), size = 14.sp, color = if (UiLook.panel) Hw.Amber else C.Yellow, lines = 1)
            }
            CloseScrew({ state.switchKeysBar(false) }, tag = "keys-close", label = "Close the key")
        }
        // making your own chord set needs the room: it opens the panel to full
        if (sheet > 0) Column(Modifier.heightIn(max = sheetMax(state, if (state.setDraft != null) 2 else sheet, 420.dp)).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
        // Nov 29 (Tyler's review: the chords panel looked like plain text buttons): the key as a big readout you step
        // with ‹ ›, the scale and chord set beside it, and Play / Show and Smooth as drawn switches
        // Dec 16 (MM-P95): the key panel in wells. MM-P90 (Tyler's go, Dec 16): one Key box, three rows: the root (drag
        // the letter), the scale (which notes are in the song), the chord set (which chords the Padiano offers from them)
        // while you make a set, the maker shows its own home scale, so the Key box steps aside and Save stays in reach
        // MM-P235: Listen (the jam key): the key and chords it hears, from the mix or the mic
        if (state.setDraft == null) JamListen(state)
        if (state.setDraft == null) Group("Key") {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icons.named("Root")?.let { InlayIcon(it, 28.dp, true, "Root") }
            RootDrag(state, "pick-root", small = false)
            T("drag", size = 11.sp, color = C.Dim, lines = 1)
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icons.named("Scale")?.let { InlayIcon(it, 28.dp, true, "Scale") }
            Select(P.scale, Theory.SCALES.keys.map { it to it }, { state.setScale(it) }, tag = "pick-scale", modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icons.named("Chords")?.let { InlayIcon(it, 28.dp, true, "Chord set") }
            Select(chordName(state.chordMode), chordOptions(P.scale, P.root, state.allChordSets), { if (it == "more") state.allChordSets = true else state.pickChordMode(it) }, tag = "pick-chord", modifier = Modifier.weight(1f))
        }
        }
        Group("Chords") {
        if (state.setDraft != null) SetMaker(state)
        if (state.chordMode != "off") Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PickSlider(listOf("Play" to "Chords", "Show" to "Keys"), if (state.chordPlay) 0 else 1, { state.switchChordPlay(it == 0) },
                Modifier.weight(1f), tags = listOf("chord-play", "chord-show"), onColor = C.Teal)
            // Nov 22: Smooth (the default) picks the inversion closest to the last chord; Root plays every chord from its root
            Btn(if (state.chordSmooth) "Smooth" else "From root", { state.switchChordSmooth(!state.chordSmooth) }, on = state.chordSmooth, small = true, tight = true,
                onColor = C.Teal, icon = "Glide", tag = "chord-smooth")
        }
        }
        // MM-P17: what the slime on the chord keys means: the three colours, each with its shapes
        if (state.chordMode != "off") Group("Chord colour") { Row(Modifier.fillMaxWidth().tagged("chord-families"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((i, f) in Slime.FAMS.withIndex()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                SlimeSwatch(f)
                T(Slime.NAMES[i], size = 11.sp, color = Slime.colorOf(f), lines = 1)
            }
        } }
        // MM-P90: Hold's count lives on the sidebar's Hold key now, and the key is not repeated under the box
        val readout = if (state.lastChord.isNotEmpty()) state.lastChord else if (state.keysMode) "The grid plays ${state.lib.titleOf(state.selKey()).ifEmpty { "the pad you picked" }}" else ""
        if (readout.isEmpty()) {} else if (UiLook.panel) Box(Modifier.padding(top = 8.dp).lcd().padding(horizontal = 10.dp, vertical = 6.dp)) {
            T(readout.uppercase(), size = 14.sp, color = Hw.Amber, family = Lcd, weight = androidx.compose.ui.text.font.FontWeight.Normal)
        } else Note(readout, color = C.Yellow, size = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/**
 * MM-P13 (Dec 4, Tyler: "we never got the custom chord creation editing tool in place"): your own set, in the key
 * panel. 12 slots (tap one to hear it and pick it), then its chord from the chords that stay in the set's home scale.
 * Save keeps it on this phone; the X drops the changes.
 */
@Composable
fun SetMaker(state: AppState) {
    val d = state.setDraft ?: return
    val P = state.project
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).background(C.Card2).padding(8.dp).tagged("set-maker")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.OutlinedTextField(
                value = d.name, onValueChange = { state.draftName(it) }, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = C.Cream, fontFamily = Mono, fontSize = 15.sp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Teal, unfocusedBorderColor = C.Card, cursorColor = C.Teal),
                modifier = Modifier.weight(1f).tagged("set-name"),
            )
            CloseScrew({ state.setDraft = null }, tag = "set-close", label = "Close without saving", small = true)
        }
        T("${d.home} · tap a slot, then pick its chord", size = 11.sp, color = C.Dim, modifier = Modifier.padding(vertical = 4.dp))
        for (r in 0 until 3) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (c in 0 until 4) {
                val j = r * 4 + c
                Btn(Theory.chordName(d.roots[j], d.quals[j], P.root), { state.draftSlot(j) }, on = j == d.slot, small = true, tight = true,
                    onColor = C.Teal, tag = "set-slot-$j", modifier = Modifier.weight(1f))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T("SLOT ${d.slot + 1}", size = 11.sp, color = C.Dim, spacing = .1.em)
            Select(Theory.chordName(d.roots[d.slot], d.quals[d.slot], P.root), Theory.inKeyChords(d.home).map { it to Theory.chordName(it.first, it.second, P.root) },
                { state.draftPick(it.first, it.second) }, tag = "set-chord", modifier = Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Btn("Save set", { state.saveDraft() }, small = true, onColor = C.Teal, tag = "set-save", modifier = Modifier.weight(1f))
            if (d.was != null) Btn("Delete set", { state.deleteOwnSet(d.was) }, small = true, tier = Tier.Quiet, tag = "set-delete")
        }
    }
}

fun chordName(m: String) = when {
    m == "off" -> "Chords off"
    m == "triad" -> "Triads"
    m == "seventh" -> "7ths"
    m == "sus" -> "1-4-5"
    m == "octave" -> "Octaves"
    m == "power" -> "Power"
    m.startsWith("set:") -> m.substring(4)
    else -> m
}

/**
 * MM-P90 (Tyler: "drag the letter left or right"): the root as a readout. Drag sideways, a semitone each 26 dp; a tap
 * opens the twelve notes.
 */
@Composable
fun RootDrag(state: AppState, tag: String, small: Boolean) {
    val P = state.project
    var open by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.width(if (small) 40.dp else 64.dp).height(if (small) 32.dp else 44.dp)
            .then(if (UiLook.panel) Modifier.lcd() else Modifier.background(C.Well).border(2.dp, C.Yellow))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    d.consume()
                    val step = 26.dp.toPx()
                    var anchor = d.position.x
                    var dragged = false
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) break
                        val dx = c.position.x - anchor
                        if (kotlin.math.abs(c.position.x - d.position.x) > viewConfiguration.touchSlop) dragged = true
                        if (kotlin.math.abs(dx) >= step) {
                            state.setRoot(((state.project.root + if (dx > 0) 1 else -1) % 12 + 12) % 12)
                            anchor = c.position.x
                        }
                        c.consume()
                    }
                    if (!dragged) open = true
                }
            }.tagged(tag), contentAlignment = Alignment.Center) {
            T(Theory.NN[P.root], size = if (small) 15.sp else 22.sp, color = if (UiLook.panel) Hw.Amber else C.Yellow, family = if (UiLook.panel) Lcd else Mono, weight = FontWeight.Bold)
            T("‹ ›", size = 9.sp, color = C.Dim, modifier = Modifier.align(Alignment.BottomCenter))  // MM-P230: 9 sp floor
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(C.Ink)) {
            for ((i, n) in Theory.NN.withIndex()) DropdownMenuItem(text = { T(n, size = 15.sp, color = if (i == P.root) C.Yellow else C.Cream) }, onClick = { open = false; state.setRoot(i) })
        }
    }
}

fun chordOptions(scale: String, root: Int, all: Boolean = true): List<Pair<String, String>> {
    // MM-P90 (Tyler: "keep chord sets but far fewer"): the list shows the sets that fit the scale, and your own; More
    // chord sets shows the rest (and the simple kinds beyond triads and 7ths)
    val out = mutableListOf("off" to "Off", "triad" to "Triads from the scale", "seventh" to "7ths from the scale")
    if (all) out += listOf("sus" to "1-4-5 from the scale (sus)", "power" to "Power chords", "octave" to "Octaves")
    // Nov 22: twelve chords a set, all in key; a set written in another scale moves the scale to it
    var hidden = 0
    for ((name, set) in Theory.CHORDSETS) {
        val fits = Theory.setFits(set, scale)
        if (!all && fits.not() && name in Theory.BUILT_IN) { hidden++; continue }
        out += ("set:$name") to (name + (if (name in Theory.BUILT_IN) "" else " · yours") + if (fits) "" else " (moves the scale)")
    }
    if (!all && hidden > 0) out += "more" to "More chord sets ($hidden)…"
    // MM-P13: make (or change) your own set, at the bottom of the list
    out += "make" to "Make your own…"
    return out
}

/**
 * One pad of the grid. [height] (MM-P203): the pad's own height when Medium pads grow into the free room (else it is
 * square). [nameSp] (MM-P216): the one name size the grid worked out for all 16 pads (else it sizes its own name).
 */
@Composable
fun Pad(state: AppState, d: Int, modifier: Modifier, height: Dp? = null, nameSp: Float? = null) {
    @Suppress("UNUSED_VARIABLE") val sv = state.selV
    val P = state.project
    var pressed by remember { mutableStateOf(false) }
    val origin = remember { Origin() }
    val buzz = rememberTapBuzz()
    // the pad's own width in dp once it is laid out, so its name is sized to fit this pad on this screen
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    var padDp by remember { mutableStateOf(0f) }
    val keys = state.keysMode
    val i = state.bank * Project.BANK + d
    // build 108: 16 Levels shows one sound on every pad, darker for soft and brighter for hard
    val lv = !keys && state.levelsPad >= 0
    val key = if (keys) state.selKey() else if (lv) P.kit.getOrElse(state.levelsPad) { "" } else P.kit[i]
    val empty = key.isEmpty()
    val base = if (empty) C.Card else if (lv) lerp(C.Black, padColor(Color(state.lib.colorOf(key))), .3f + .7f * (d + 1) / 16f) else padColor(Color(state.lib.colorOf(key)))
    val sel = !keys && i == P.sel
    val hasKeys = !keys && i in state.keyboards
    val top: String
    val main: String
    if (keys) {
        val off = state.keyOffset(d)
        top = if (off == 0) "ROOT" else (if (off > 0) "+$off" else "$off")
        main = state.keyLabel(d)
    } else if (lv) {
        top = "LEVEL"
        main = "${d + 1}"
    } else {
        top = if (empty) "${i + 1} ●" else "${i + 1}"
        // MM-P19 (Dec 7): the short name ("Tape Wobble Chord" reads WOBBLE CHORD)
        main = if (empty) "+" else state.shortOf(key).uppercase()
    }
    // MM-P137 (Dec 18): a mic take shows a little mic and its number, not the words MIC TAKE (a short name you gave wins)
    val take = if (!keys && !lv && !empty && P.shorts[key].isNullOrEmpty()) micTakeOf(state.lib.titleOf(key)) else null
    // MM-P138 (Dec 18): the fingerprint is the pad's bottom band, drawn with the pad
    val print = if (!keys && !empty) state.printOf(key) else null
    val fill = if (pressed) lerp(base, C.Cream, .55f) else base
    // words on the pad: on the jar they take the pad's colour; on Specimen glass and the Stage body they are light
    // MM-P230 (Dec 23): the name in ink on a light pad, cream on a dark one, and a shade under it where neither reads
    // at 4.5:1 (PadLayout.kt)
    val nameInk = if (empty || keys) null else padNameInk(base, C.skin.pad)
    val onPad = nameInk?.color ?: if (C.skin.pad == "jar") ink(fill) else C.Cream
    val onTop = if (C.skin.pad == "band") ink(fill) else onPad
    val namesUp = state.keysBarOpen || state.tray != null
    // Nov 21: muted (or left out by Drop) pads go dark with a slash; in Mute mode every loaded pad gets a red rim
    val muted = !keys && !lv && !empty && !state.padAudible(i)
    val muteRim = !keys && !lv && !empty && state.muting
    val keyFam = if (keys && state.chordMode != "off") com.tideclock.messmachine.engine.Theory.families(com.tideclock.messmachine.engine.Theory.keyNote(d, P.scale, P.root), state.keyIdx(d), state.chordMode, P.scale, P.root) else 0
    Box(
        modifier
            .then(if (height != null) Modifier.height(height) else Modifier.aspectRatio(1f))
            // MM-P168: a pad swells and brightens for a moment each time it sounds (PadLook.kt)
            .then(if (!keys && !lv && !empty) Modifier.padPulse(state, i) else Modifier)
            .scale(if (pressed) .93f else 1f)
            .drawWithContent {
                drawContent()
                if (muted) {
                    drawRect(Color.Black.copy(alpha = .6f))
                    drawLine(Hw.Oxblood, Offset(size.width * .12f, size.height * .88f), Offset(size.width * .88f, size.height * .12f), strokeWidth = 5.dp.toPx())
                }
                if (muteRim) drawRect(Hw.Oxblood, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
                // MM-P141: the visual click. The picked pad's rim (and a pad counting in a take) flashes on every beat,
                // brighter on a bar's first; the flash is read only here, so only that pad redraws
                if ((sel && state.beat.visual) || state.beat.takePad == i) beatRim(state)
                // MM-P148: Beatbox lights the pad a training noise (silent) or a hit went to
                beatboxLit(state, i)
                // MM-P17: in Keys mode with chords on, each pad wears its chord's slime along its top
                if (keyFam != 0) with(Slime) { slimeRun(listOf(Slime.Cell(size.width * .1f, size.width * .9f, keyFam, pressed)), 0f, Slime.unitFor(size.height, size.width * .8f), seed = 7 + d) }
            }
            .tagged("pad-$d")
            .drawBehind {
                val r = CornerRadius(7.dp.toPx())
                if (empty && state.micOn && state.micPad == i) {
                    drawRoundRect(C.Riot, cornerRadius = r)
                } else if (empty) {
                    drawRoundRect(C.Empty, cornerRadius = r, style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))))
                    // note #14: a slash splits an empty pad. Top left records onto it, bottom right picks a sound
                    if (!keys) {
                        if (pressed) drawRoundRect(C.Empty.copy(alpha = .25f), cornerRadius = r)
                        drawLine(C.Empty, Offset(size.width * .08f, size.height * .92f), Offset(size.width * .92f, size.height * .08f), strokeWidth = 2.dp.toPx())
                    }
                } else {
                    val sh = if (pressed) 0f else 4.dp.toPx()
                    when (C.skin.pad) {
                        // Specimen: dark glass with the sound's colour glowing up from inside
                        "glass" -> {
                            drawRoundRect(C.Black.copy(alpha = .7f), topLeft = Offset(sh * .6f, sh * .6f), size = size, cornerRadius = r)
                            drawRoundRect(lerp(fill, C.Ink, .78f), cornerRadius = r)
                            drawRoundRect(Brush.radialGradient(listOf(fill.copy(alpha = if (pressed) .95f else .7f), fill.copy(alpha = 0f)),
                                center = Offset(size.width * .5f, size.height * .62f), radius = size.minDimension * .62f), cornerRadius = r)
                            drawRoundRect(Color.White.copy(alpha = .08f), topLeft = Offset(4.dp.toPx(), 3.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width - 8.dp.toPx(), size.height * .34f), cornerRadius = CornerRadius(5.dp.toPx()))
                        }
                        // Stage: black, with a thick band of the sound's colour on top, readable from across a room
                        "band" -> {
                            drawRoundRect(if (pressed) fill.copy(alpha = .35f) else C.Paper, cornerRadius = r)
                            drawRoundRect(fill, size = androidx.compose.ui.geometry.Size(size.width, size.height * .22f), cornerRadius = r)
                            drawRect(fill, topLeft = Offset(0f, size.height * .11f), size = androidx.compose.ui.geometry.Size(size.width, size.height * .11f))
                            // an edge in the sound's colour, or the pad vanishes into the black page
                            drawRoundRect(fill.copy(alpha = .7f), cornerRadius = r, style = Stroke(width = 2.dp.toPx()))
                        }
                        else -> {
                            // MM-P15: the selected pad's edge is cream, not pink (pink is the Play family's)
                            drawRoundRect(if (sel) C.Cream.copy(alpha = .8f) else C.Black, topLeft = Offset(sh, sh), size = size, cornerRadius = r)
                            drawRoundRect(Brush.verticalGradient(listOf(lerp(fill, C.Cream, .12f), lerp(fill, C.Ink, .18f))), cornerRadius = r)
                            // a hard highlight along the top, the "oomph"
                            drawRoundRect(Color.White.copy(alpha = .16f), topLeft = Offset(5.dp.toPx(), 4.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width - 10.dp.toPx(), 4.dp.toPx()), cornerRadius = CornerRadius(2.dp.toPx()))
                        }
                    }
                    // MM-P230: the shade under the name, where the pad is too light for cream and too dark for ink
                    val shade = nameInk?.shade ?: 0f
                    if (shade > 0f) drawRoundRect(Brush.verticalGradient(*(
                        if (namesUp) arrayOf(0f to Color.Black.copy(alpha = shade), .5f to Color.Black.copy(alpha = shade), .75f to Color.Transparent, 1f to Color.Transparent)
                        else arrayOf(0f to Color.Transparent, .38f to Color.Transparent, .62f to Color.Black.copy(alpha = shade), 1f to Color.Black.copy(alpha = shade)))), cornerRadius = r)
                    if (print != null && !hasKeys) drawPrintBand(print.first, print.second, 8.dp.toPx(), r)
                    if (pressed) drawRoundRect(C.Cream, cornerRadius = r, style = Stroke(width = 6.dp.toPx()))
                    if (state.swapFrom == i) drawRoundRect(C.Yellow, cornerRadius = r, style = Stroke(width = 5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f))))
                    if (!hasKeys && P.opt(i).pack.isNotEmpty()) {
                        // something is packed on this pad (zipped shut): a little zipper along its bottom edge
                        drawLine(C.Yellow.copy(alpha = .8f), Offset(10.dp.toPx(), size.height - 5.dp.toPx()), Offset(size.width * .45f, size.height - 5.dp.toPx()),
                            strokeWidth = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f)))
                    }
                    if (!empty && !keys) {
                        // build 107: what moves this pad, one dot each down its right edge: yellow, a wave (LFO);
                        // teal, a lane in this loop; red, an FX fader resting above zero
                        val o = P.opt(i)
                        val rr = 3.5.dp.toPx(); val x = size.width - 8.dp.toPx(); var y = size.height * .36f
                        fun mark(c: Color) { drawCircle(C.Black, rr + 1.5.dp.toPx(), Offset(x, y)); drawCircle(c, rr, Offset(x, y)); y += 11.dp.toPx() }
                        if (o.lfoOn) mark(C.Yellow)
                        if (P.pat().motion.keys.any { it.startsWith("$i:") }) mark(C.Teal)
                        if (o.fx.isNotEmpty()) mark(C.Riot)
                    }
                    if (hasKeys) {
                        // the pad lights along its bottom edge: its piano is open below this row
                        val h = 7.dp.toPx()
                        drawRoundRect(C.Yellow, topLeft = Offset(0f, size.height - h), size = androidx.compose.ui.geometry.Size(size.width, h), cornerRadius = CornerRadius(3.dp.toPx()))
                        drawRect(C.Pink.copy(alpha = .55f), topLeft = Offset(0f, size.height), size = androidx.compose.ui.geometry.Size(size.width, 6.dp.toPx()))
                    }
                }
            }
            .then(if (!empty) Modifier.border(if (sel) 3.dp else 2.dp, if (sel) C.Cream else C.Black, RoundedCornerShape(7.dp)) else Modifier)
            .trackOrigin(origin)
            .onGloballyPositioned { state.padRects[d] = androidx.compose.ui.geometry.Rect(it.positionInRoot(), it.size.toSize()); padDp = it.size.width / dens }
            .pointerInput(d) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // a pad you play never scrolls the page: its touches are used up here
                    down.consume()
                    pressed = true
                    state.noteTouch(down.uptimeMillis)
                    // on an empty pad, which side of the slash: clearly above it records, the rest picks a sound (note #14).
                    // A touch on the slash itself picks: a stray tap should never start the mic
                    val top = down.position.y < size.height * (.92f - down.position.x / size.width.coerceAtLeast(1))
                    // Nov 21 fix: an empty pad acts on lift, and only for a still tap, so a brushed or scrolled pad never
                    // starts the mic or throws the picker over the page (hold-to-record and stopping a take stay on touch)
                    val deferEmpty = state.emptyActsOnLift(d)
                    var movedFar = false
                    if (!deferEmpty) state.padDown(d, emptyTop = top)
                    if (state.buzz && state.project.kit[state.bank * Project.BANK + d].isNotEmpty()) buzz()
                    val pi = state.bank * Project.BANK + d
                    val det = CircleDetector(40.dp.toPx())
                    var sph: AppState.Sphere? = null
                    var lastXy = 0f to 0f
                    // a hold is always playing now (build 84): the pad's menu is Menu on the bottom dock. A circle
                    // still opens the pad's XY as a sphere over it until the finger lifts
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) movedFar = true
                        if (!c.pressed) { c.consume(); break }
                        val s0 = sph
                        if (s0 != null) {
                            lastXy = sphereXy(s0, state.xyOf(pi).four, origin.at + c.position)
                            state.xyMove(pi, lastXy.first, lastXy.second, true)
                        } else if (!state.keysMode && state.project.kit[pi].isNotEmpty() && state.opens(com.tideclock.messmachine.Feat.XY) && det.add(c.position)) {
                            val cc = origin.at + det.center()
                            val s1 = AppState.Sphere(pi, Int.MIN_VALUE, cc.x, cc.y, xyDp(state.xyOf(pi).size).toPx() * .5f)
                            sph = s1
                            state.sphere = s1
                        }
                        c.consume()
                    }
                    pressed = false
                    if (deferEmpty) { if (!movedFar) state.padDown(d, emptyTop = top) }
                    else state.padUp(d)
                    // Dec 19 review: the pad's XY Hold keeps a sphere where the finger left it
                    sph?.let { s0 -> state.xyHold.lift(pi, lastXy.first, lastXy.second); if (state.sphere == s0) state.sphere = null }
                }
            }
            .padding(8.dp),
    ) {
        // MM-P139 (Dec 18): the sound's type icon beside its number (kick, snare, hat...), guessed for your own sounds
        // MM-P169: a red dot on a ring round the number when the pad has hits in the playing loop; MM-P170: the icon with
        // no green square, as big as the corner allows (PadLook.kt)
        Row(Modifier.align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PadNumber(state, top, if (empty) C.Empty else onTop.copy(alpha = .75f), key, marks = !keys && !lv && !empty)
            val iconDp = singFitIcon(padIconSize(padDp, state.keysBarOpen || state.tray != null), padDp, top, !keys && !lv && state.singBadgeOn(i))
            if (!keys && !lv && !empty && padDp >= 56f && iconDp > 0.dp) TypeBadge(state, key, iconDp, bare = true)
        }
        if (state.midiMapOn) {
            // the MIDI map is up: the controller key on this pad, and a ? on the pad the next key lands on
            val here = com.tideclock.messmachine.MidiTarget("pad", d)
            val txt = if (state.midiCursor == here) "♪ ?" else state.midiMappedTo(here).let { if (it.isEmpty()) "" else "♪ $it" }
            if (txt.isNotEmpty()) T(txt, size = 11.sp, color = if (empty) C.Yellow else onTop, family = Mono, weight = FontWeight.Black, modifier = Modifier.align(Alignment.TopEnd))
        // Fix list D15: while Sing's badge holds the corner the chop mark steps aside (under the badge it ran into the
        // name on a 360 dp phone); it is back as soon as Sing stops
        } else if (!keys && !empty && P.edits.containsKey(key) && !(!lv && state.singBadgeOn(i))) T("✂", size = 12.sp, color = onTop, modifier = Modifier.align(Alignment.TopEnd).tagged("pad-chop-$d"))
        if (!keys && !empty && P.opt(i).route > 0) T("B${P.opt(i).route}", size = 10.sp, color = onTop, family = Mono, modifier = Modifier.align(Alignment.TopCenter))
        // held by Hold: an H in the corner, so you can see what is still playing on its own
        // MM-P141: a take counting in onto this pad shows the beats left, big
        if (!keys && state.beat.takePad == i && state.beat.takeCount > 0) T("${state.beat.takeCount}", size = 34.sp, color = C.Yellow, family = Mono, weight = FontWeight.Black,
            modifier = Modifier.align(Alignment.Center).tagged("pad-count-$d"))
        // MM-P174: Sing's badge, inside the pad's top right corner while Sing plays it with its Padiano shut
        if (!keys && !lv) SingPadBadge(state, i)
        if (!keys && (1000 + i) in state.latched) T("H", size = 12.sp, color = onPad, family = Mono, weight = FontWeight.Black, modifier = Modifier.align(Alignment.BottomEnd))
        if (empty && !keys) T("+", size = 22.sp, color = C.Empty, weight = FontWeight.Black, modifier = Modifier.align(Alignment.BottomEnd).tagged("pad-pick-$d"))
        // Nov 21 video: with a sheet over the bottom of the grid (the key, a tray) the names go to the top, where they still show
        // MM-P19: two short lines; a name that would be cut off drops one size step first
        else if (keys) T(main, size = 18.sp, color = onPad, weight = FontWeight.Black, lines = 3, modifier = Modifier.align(Alignment.BottomStart))
        else if (take != null) Row(
            if (state.keysBarOpen || state.tray != null) Modifier.align(Alignment.TopStart).padding(top = 18.dp) else Modifier.align(Alignment.BottomStart),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            MicGlyph(onPad, if (padDp >= 64f) 22.dp else 17.dp)
            if (nameSp != null) T(take, size = nameSp.sp, color = onPad, weight = FontWeight.Black, lines = 1, modifier = Modifier.tagged("pad-take-$d"))
            else FitT(take, size = padFont(take, state.dockOpen, padDp), color = onPad, weight = FontWeight.Black, lines = 1, floor = false, modifier = Modifier.tagged("pad-take-$d"))
        }
        // MM-P216 (Dec 23): every pad's name at the grid's one size, up to three lines, never cut
        // (a pad without the grid's size, on My Desk, sizes its own name the same way, up to three lines)
        else if (!empty) PadName(main, nameSp ?: padFont(main, state.dockOpen, padDp).value, onPad, if (namesUp) Modifier.align(Alignment.TopStart).padding(top = 18.dp) else Modifier.align(Alignment.BottomStart), up = namesUp)
        else FitT(main, size = padFont(main, state.dockOpen, padDp), color = C.Empty, weight = FontWeight.Black, lines = 2, floor = false, modifier = Modifier.align(Alignment.BottomStart))
    }
}

/**
 * The top of the Play tab: what the page shows. Pads and Keys are the pad grid's two modes, My Desk is
 * your own layout. FX opens the effects under the grid.
 */
@Composable
fun PlayViews(state: AppState) {
    // Nov 18 (Tyler): the view row is gone. Step and Keys modes are retired (the Padiano's Full size has Keys mode's big
    // targets), FX moved to the bottom bar, and My Desk is a layout picked in Settings, next to View size.
    if (state.keysMode || state.stepMode) { state.keysMode = false; state.stepMode = false }
}


/** Hold: one tap on or off. The first N notes you play keep sounding; press one again to let it go. */
@Composable
fun HoldBar(state: AppState, modifier: Modifier = Modifier) {
    // Nov 22 (second video, Tyler: "we just really need these three things"): how many, and Let go, in one short row
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn("−", { state.changeHoldCount(state.holdCount - 1) }, small = true, tight = true, enabled = state.holdCount > 0, tag = "hold-down", modifier = Modifier.widthIn(min = 44.dp))
        Box(Modifier.size(width = 64.dp, height = if (UiLook.panel) 42.dp else 34.dp).then(if (UiLook.panel) Modifier.lcd() else Modifier.background(C.Well).border(2.dp, if (state.holdOn) C.Yellow else C.Cream)).tagged("hold-count"), contentAlignment = Alignment.Center) {
            val n = if (state.holdCount == 0) "LAST" else "${state.holdCount}"
            T(if (state.holdOn && state.holdCount > 0) "${state.latched.size}/$n" else n, size = if (UiLook.panel) 16.sp else 13.sp,
                color = if (UiLook.panel) Hw.Amber.copy(alpha = if (state.holdOn) 1f else .6f) else if (state.holdOn) C.Yellow else C.Dim,
                family = if (UiLook.panel) Lcd else Mono, weight = if (UiLook.panel) FontWeight.Normal else FontWeight.Bold, lines = 1)
        }
        Btn("+", { state.changeHoldCount(state.holdCount + 1) }, small = true, tight = true, enabled = state.holdCount < 8, tag = "hold-up", modifier = Modifier.widthIn(min = 44.dp))
        Btn("Let go", { state.releaseHolds() }, small = true, tight = true, enabled = state.latched.isNotEmpty(), tag = "hold-release")
    }
}

/** The big Hold switch: yellow when on, with how many notes are holding. */
@Composable
fun HoldToggle(state: AppState, tag: String, modifier: Modifier = Modifier) {
    Btn(if (!state.holdOn) "○ Hold" else if (state.holdCount == 0) "● Hold last" else "● Hold ${state.latched.size}/${state.holdCount}", { state.switchHold() }, modifier = modifier.widthIn(min = 92.dp),
        on = state.holdOn, onColor = C.Yellow, small = true, tag = tag)
}

/**
 * Hold a pad: its own menu, like a right click. MM-P210 (Dec 23): its lines are keys in the one bottom settings tray, in
 * groups (playing it, the sound itself, clears last); padMenu follows the tray.
 */
@Composable
fun PadMenu(state: AppState, i: Int) {
    val P = state.project
    val k = P.kit[i]
    if (state.padMenu != i) return
    val items = ArrayList<DoorItem>()
    fun item(label: String, tag: String, enabled: Boolean = true, danger: Boolean = false, group: String? = null, icon: String? = null, onClick: () -> Unit) {
        items.add(DoorItem(label, tag, enabled, danger, group, icon, onClick))
    }
    val recHere = state.micOn && state.micPad == i
    if (k.isEmpty()) {
        item(if (recHere) "Stop recording" else "Record onto this pad", "menu-record", enabled = !state.micOn || recHere) { state.askRecord(i) }
        if (!recHere) item("Auto sample", "menu-autosample", enabled = !state.micOn) { state.askAutoSample(i) }
        item("Pick a sound", "menu-pick") { state.selectPad(i, false); state.overlay = Overlay.Picker(i) }
    } else {
        val g1 = "Play"; val g2 = "Sound"; val g3 = "Clear"
        item(if (i in state.keyboards) "Zip the FannyPack" else if (state.packOf(i).isEmpty()) "FannyPack" else "Open the FannyPack (${state.packOf(i).size})", "menu-piano", group = g1) { state.selectPad(i, false); state.togglePack(i) }
        item("Hear it", "menu-hear", group = g1) { state.preview(k) }
        // MM-P19: what pads, faders and the Synth page call it
        item("Short name: ${state.shortOf(k)}", "menu-short", group = g1) { state.shortFor = k }
        item(if (state.levelsPad == i) "16 Levels: off" else "16 Levels", "menu-levels", group = g1) { state.switchLevels(i) }
        item(if (P.mutes.contains(k)) "Unmute" else "Mute", "menu-mute-$i", group = g1) { state.toggleMute(k) }
        item(if (P.solos.contains(k)) "Unsolo" else "Solo", "menu-solo-$i", group = g1) { state.toggleSolo(k) }
        item("XY: ${state.xyOf(i).name}", "menu-xy", group = g1, icon = "XY square") { state.selectPad(i, false); state.overlay = Overlay.Xy(i) }
        item("Route: " + (if (P.opt(i).route == 0) "mix" else "bus ${P.opt(i).route}"), "menu-route", group = g1) { state.cycleRoute(i) }
        item(if (recHere) "Stop recording" else "Record onto it", "menu-record", enabled = !state.micOn || recHere, group = g2) { state.askRecord(i) }
        if (!recHere) item("Auto sample", "menu-autosample", enabled = !state.micOn, group = g2) { state.askAutoSample(i) }
        if (com.tideclock.messmachine.engine.Project.isSynth(k)) item("Synth", "menu-synth", group = g2) { state.selectPad(i, false); state.padMenu = -1; state.tab = com.tideclock.messmachine.Tab.Synth }
        else item("Sample", "menu-doctor", group = g2) { state.selectPad(i, false); state.overlay = Overlay.Doctor(k) }
        item("Swap sound", "menu-swap", group = g2) { state.selectPad(i, false); state.overlay = Overlay.Picker(i) }
        item("Move to another pad", "menu-move", group = g2) { state.armSwap(i) }
        item(if (k in state.favs) "Unstar" else "Star", "menu-star", group = g2) { state.toggleFav(k) }
        item("Keep in Workbench", "menu-keep", group = g2) { state.keepInBench(i) }
        item("Share this sound", "menu-share", group = g2) { state.shareSoundWav(k) }
        if (P.pat().usedBy(k)) item("Clear from loop ${com.tideclock.messmachine.engine.Project.LETTERS[P.cur]}", "menu-clearloop", danger = true, group = g3) { state.clearSoundInLoop(i) }
        item("Clear pad", "menu-clear", danger = true, group = g3) { state.clearPad(i) }
    }
    DoorOpen(state, "padmenu-$i", "Pad ${i + 1}" + if (k.isNotEmpty()) " · ${state.lib.titleOf(k)}" else "", Family.Tools, items, { if (state.padMenu == i) state.padMenu = -1 }, tag = "padmenu")
}

/** MM-P216: a pad's name at the grid's one size, up to three lines (the line height [padNameSize] measured with). */
@Composable
private fun PadName(text: String, sp: Float, color: Color, modifier: Modifier, up: Boolean = false) {
    // Fix list E10 (Dec 23 review: "BASEME / NT KICK" at 344 dp and with a row open): a name breaks only at a space. Its
    // longest word shrinks first (to the 9 sp floor), then its letters squash sideways (to 60%) until the word fits the pad
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.wrapContentHeight(if (up) Alignment.Top else Alignment.Bottom, unbounded = true)) {
        val tm = androidx.compose.ui.text.rememberTextMeasurer()
        val wPx = constraints.maxWidth
        val face = Archivo
        val fit = remember(text, sp, wPx, face) {
            fun style(z: Float) = androidx.compose.ui.text.TextStyle(fontFamily = face, fontWeight = FontWeight.Black, fontSize = z.sp, lineHeight = (z * 1.15f).sp)
            fun widest(z: Float) = text.split(" ").maxOfOrNull { w -> if (w.isEmpty()) 0 else tm.measure(w, style(z), maxLines = 1, softWrap = false).size.width } ?: 0
            var z = sp
            if (wPx != androidx.compose.ui.unit.Constraints.Infinity) while (z > PAD_NAME_MIN && widest(z) > wPx) z -= .5f
            z = z.coerceAtLeast(minOf(sp, PAD_NAME_MIN))
            val w = widest(z)
            z to (if (wPx != androidx.compose.ui.unit.Constraints.Infinity && w > wPx) (wPx / w.toFloat()).coerceAtLeast(.6f) else 1f)
        }
        val (z, f) = fit
        androidx.compose.material3.Text(
            // its own height, even past a small pad's edge, so a third line is never dropped for an ellipsis (with the key
            // panel open the names sit at the top of pads only about 64 dp tall)
            text, modifier = if (f < 1f) Modifier.squashToWidth(f) else Modifier, color = color, maxLines = 3,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            style = androidx.compose.ui.text.TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Black, fontSize = z.sp, lineHeight = (z * 1.15f).sp),
        )
    }
}

/**
 * Fix list E10: lays the text out [f] times wider than the room (so its lines wrap as if the room were that wide), then
 * squashes it sideways to fit the room. The layout keeps the room's width.
 */
private fun Modifier.squashToWidth(f: Float): Modifier = this.layout { m, c ->
    val inner = if (c.hasBoundedWidth) (c.maxWidth / f).toInt() else androidx.compose.ui.unit.Constraints.Infinity
    val p = m.measure(c.copy(minWidth = 0, maxWidth = inner))
    val w = kotlin.math.ceil(p.width * f).toInt().let { if (c.hasBoundedWidth) it.coerceAtMost(c.maxWidth) else it }
    layout(w, p.height) { p.placeWithLayer(0, 0) { scaleX = f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f) } }
}

/** A pad's name size: smaller for long words, so a word never breaks in the middle. */
fun padFont(title: String, narrow: Boolean, padDp: Float = 0f): androidx.compose.ui.unit.TextUnit {
    val longest = title.split(" ").maxOfOrNull { it.length } ?: 1
    if (padDp > 0f) {
        // sized from the pad itself: a small phone's pads are narrower than the guess below (words broke in the
        // middle there), and a Fold opened has room for bigger names
        val room = padDp - 16f
        val cap = (room / 6f).coerceIn(11.5f, 15f)
        return minOf(cap, room * 1.13f / maxOf(1, longest)).coerceAtLeast(PAD_NAME_MIN).sp
    }
    val base = if (narrow) 10f else 11.5f
    return minOf(base, (if (narrow) 66f else 78f) / maxOf(1, longest)).coerceAtLeast(PAD_NAME_MIN).sp
}

/** The shared look of a small coloured square used in lists. */
@Composable
fun Swatch(c: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(14.dp)) { drawRect(c); drawRect(C.Cream, style = Stroke(2.dp.toPx())) }
}


/** A key that knows when it goes down and comes up: quick is a tap under 300 ms. The key inside still draws as pressed. */
@Composable
fun PressKey(onPress: (down: Boolean, quick: Boolean) -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val cb by androidx.compose.runtime.rememberUpdatedState(onPress)
    Box(modifier.pointerInput(Unit) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            cb(true, false)
            val up = waitForUpOrCancellation(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            cb(false, up != null && up.uptimeMillis - d.uptimeMillis < 300)
        }
    }, contentAlignment = Alignment.Center) { content() }
}

/** Hold for half a second: onHold (the tap underneath still happens when the finger lifts). */
fun Modifier.holdFor(key: Any?, ms: Long = 500, onHold: () -> Unit): Modifier = this.pointerInput(key) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        val up = withTimeoutOrNull(ms) { waitForUpOrCancellation(androidx.compose.ui.input.pointer.PointerEventPass.Initial) }
        if (up == null) onHold()
    }
}

/**
 * MM-P37 (Dec 9): the bottom rows down the left or right edge: a handle (tap it, or drag it toward the middle, to put
 * the rows back at the bottom), the bottom dock's keys where the page has them, then the tabs, all stacked.
 */
@Composable
fun SideBars(state: AppState, side: String) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    @Suppress("UNUSED_VARIABLE") val sv = state.selV
    val w = (64f * UiLook.big).dp
    Column(
        Modifier.width(w).fillMaxHeight().rail(state).drawBehind {
            val x = if (side == "left") size.width else 0f
            drawLine(if (UiLook.panel) Hw.Brass else C.Teal, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
        }.tagged("sidebars"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(28.dp).pointerInput(side) {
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
                    }
                    // a tap, or a drag toward the middle of the screen, puts the rows back at the bottom
                    val inward = if (side == "left") dx > 40.dp.toPx() else dx < -40.dp.toPx()
                    if (inward || kotlin.math.abs(dx) < 10.dp.toPx()) state.pickBarsSide("")
                }
            }.tagged("sidebars-handle"),
            contentAlignment = Alignment.Center,
        ) { T(if (side == "left") "▸ ROWS" else "◂ ROWS", size = 9.sp, color = C.Dim, family = Mono, lines = 1) }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.tab == com.tideclock.messmachine.Tab.Pads || state.tab == com.tideclock.messmachine.Tab.Console || state.tab == com.tideclock.messmachine.Tab.Synth) {
                for (k in dockKeys(state)) if (!k.blank) k.body(Modifier.fillMaxWidth())
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (UiLook.panel) Hw.Brass.copy(alpha = .5f) else C.Card2))
            }
            for (t in state.barTabs) {
                val play = t == com.tideclock.messmachine.Tab.Pads
                val on = state.tab == t || (play && state.tab == com.tideclock.messmachine.Tab.Console) || (t == com.tideclock.messmachine.Tab.Steps && state.tab == com.tideclock.messmachine.Tab.Roll)
                val icon = when (t) { com.tideclock.messmachine.Tab.Pads -> "Play tab"; com.tideclock.messmachine.Tab.Synth -> "Synth"; com.tideclock.messmachine.Tab.Steps -> "Steps"; com.tideclock.messmachine.Tab.Roll -> "Roll"; com.tideclock.messmachine.Tab.Song -> "Song"; com.tideclock.messmachine.Tab.Perform -> "FX"; com.tideclock.messmachine.Tab.Live -> "Live"; else -> "Sounds" }
                BarBtn(state, t.label, icon, { if (play) playTabTap(state) else state.tab = t }, on = on, enabled = !state.locked, tag = "tab-${t.label}",
                    word = if (play) "Pads" else if (t == com.tideclock.messmachine.Tab.Steps) "Seq" else t.label, modifier = Modifier.fillMaxWidth().liveGlow(state, t).let { if (play) it.playTabGestures(state) else it })
            }
        }
    }
}
