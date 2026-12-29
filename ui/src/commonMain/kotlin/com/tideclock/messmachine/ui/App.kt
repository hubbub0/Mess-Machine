package com.tideclock.messmachine.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.composed
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.em
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.snapOn
import com.tideclock.messmachine.switchSnap
import com.tideclock.messmachine.snapGlideOn
import com.tideclock.messmachine.Overlay
import com.tideclock.messmachine.Tab
import com.tideclock.messmachine.engine.Project
import kotlinx.coroutines.delay

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun MessMachineApp(state: AppState, ticker: Boolean = true) {
    MaterialTheme(colorScheme = darkColorScheme(primary = C.Pink, secondary = C.Teal, background = C.Paper, surface = C.Card)) {
        // the bar icons on a light skin, 60 frames a second unless Smooth screen, and pinning while locked (PlatformUi)
        WindowEffects(C.skin.light, state.smoothScreen, state.locked, state.lockPin)
        // MM-P16: which controls draw swipe washes, on which edges, in which family's colour
        SwipeWash.edges = state::swipeWashFor
        SwipeMarks.emptyPad = state.emptyPads::isEmptyTag
        SwipeMarks.emptyPadWords = state.emptyPads::wordsFor
        // MM-P16: after HotKeys change, every pad shows its washes for two seconds once the Settings sheet is closed
        LaunchedEffect(state.washAll, state.overlay) { if (state.washAll && state.overlay == null) { delay(2000); state.washAll = false } }
        if (ticker) LaunchedEffect(Unit) {
            while (true) {
                val t = if (UiFlags.tickMs > 0) { delay(UiFlags.tickMs.toLong()); state.nowMs() * 1_000_000L } else withFrameNanos { it }
                state.tick(t)
            }
        }
        LaunchedEffect(state.tab) { state.songOpen = false }
        // MM-P54 (Dec 9): the top bar's own messages go away after three seconds
        LaunchedEffect(state.tapModeId) { if (state.tapMode) { delay(2000); state.tapMode = false } }
        LaunchedEffect(state.topToastId) { if (state.topToast != null) { delay(3000); state.topToast = null } }
        LaunchedEffect(state.toastId) {
            if (state.toast != null) { delay(3200); state.toast = null }
        }
        // Back closes the tray, the step sheet or a pad's menu before it ever leaves the app (a sheet over them wins: it is
        // registered after this one)
        // Nov 21 (note: things without a clear exit): every panel that opens, Back closes, top one first
        BackHandler(enabled = state.tray != null || state.stepSheet != null || state.padMenu >= 0 || state.performOpen || state.menuArmed || state.midiMapOn
                || state.keysBarOpen || state.loopStripOpen || state.movesOpen || state.stepStrip >= 0) {
            when {
                state.menuArmed -> state.menuArmed = false
                state.tray != null -> state.tray = null
                state.padMenu >= 0 -> state.padMenu = -1
                state.stepSheet != null -> state.stepSheet = null
                state.stepStrip >= 0 -> state.stepStrip = -1
                state.movesOpen -> state.movesOpen = false
                state.midiMapOn -> state.switchMidiMap(false)
                state.keysBarOpen -> state.switchKeysBar(false)
                state.loopStripOpen -> state.loopStripOpen = false
                else -> state.switchPerform(false)
            }
        }
        BackHandler(enabled = state.overlay != null) { state.overlay = null }
        // Lock: back does nothing but remind you how to unlock; the screen is pinned if you chose that
        // MM-P35 (Dec 9): Back brings the bars back after a clean screen
        BackHandler(enabled = state.cleanScreen && !state.locked) { state.setClean(false) }
        // MM-P67: in Kids mode Back does nothing (a grown-up leaves by the X in the corner)
        BackHandler(enabled = state.kidsMode) { }
        BackHandler(enabled = state.locked) { state.say(if (state.layout == "classic") "Locked. Hold the lock on the dock for a second to unlock." else "Locked. Hold the lock in the perform row for a second to unlock.") }
        // a pad asked to record: ask for the mic, then record onto it
        val micPerm = rememberAsk(Perm.MIC) { ok ->
            val pad = state.askMicFor
            state.askMicFor = -1
            if (ok && pad == com.tideclock.messmachine.MIC_FOR_NOTE) state.bugTap()
            else if (ok && pad == com.tideclock.messmachine.MIC_FOR_MOUTH) state.switchMouth(true)
            else if (ok && pad == com.tideclock.messmachine.MIC_FOR_HUNT) state.huntListen()
            else if (ok && pad == com.tideclock.messmachine.MIC_FOR_TUNER) state.startTuner()
            else if (ok && pad == com.tideclock.messmachine.MIC_FOR_JAM) state.jam.micAllowed()
            else if (ok && pad <= com.tideclock.messmachine.MIC_FOR_SING && pad >= com.tideclock.messmachine.MIC_FOR_LIVE) state.vocal.micAllowed(pad)
            // MM-P140: Rec in the Pedal Station, Vox or the live pool asked for it
            else if (pad == com.tideclock.messmachine.MIC_FOR_POOL) state.liveRoom.allowed(ok)
            else if (ok && pad >= 0) { if (state.autoAfterAsk) { state.autoAfterAsk = false; state.autoSampleTo(pad) } else state.recordToPad(pad) }
            if (!ok) state.beat.forgetNextTake()  // Fix list D6: an empty pad's swipe count is for that take only
            if (!ok) state.say("The mic needs permission. You can allow it in the phone's settings for Mess Machine.")
        }
        LaunchedEffect(state.askMicFor) { if (state.askMicFor != -1) micPerm.ask() }
        @Suppress("UNUSED_VARIABLE") val v = state.version
        val dn = LocalDensity.current
        UiLook.widthDp = screenWidthDp() / state.uiScale
        CompositionLocalProvider(LocalDensity provides Density(dn.density * state.uiScale, dn.fontScale), LocalLocked provides state.locked, LocalHelp provides state.helpOn, LocalApp provides state) {
        // MM-P67: Kids mode is the whole screen; nothing else of the app is drawn under it
        if (state.kidsMode) Box(Modifier.fillMaxSize().tagsAsIds().background(C.Paper).grit().safeDrawingPadding()) { KidsScreen(state) }
        // test tags show up as view ids, so the phone test on the emulator can find things by name
        else Box(Modifier.fillMaxSize().tagsAsIds().background(C.Paper).grit().safeDrawingPadding().watchTouches(state)) {
            PulseBackdrop(state)
            Column(Modifier.fillMaxSize()) {
                // MM-P35 (Dec 9): with the screen cleaned (a swipe down on Bail) the top bar and the bottom rows step aside
                if (!state.cleanScreen) Transport(state)
                // Dec 7 (stage 1): everything between the top bar and the tabs shares what is left, so with the loop
                // strip, the perform row and the key panel all open the tabs (and Bail, the return-to-play key) stay on
                // screen; before, they were pushed off the bottom
                Column(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                // Nov 22 review: the strip shows on every page, Perform included (Click, Count, - + 2x live only here)
                if (state.loopStripOpen) LoopStrip(state)
                // Fix list D12: on the Pads page the recording strip takes the banner's place (row 1 of the pads stays in view)
                TakeStripTop(state)
                if (state.micOn && !state.takeStrip.onPads) RecordingBanner(state)
                if (state.updater.ready && !state.updater.later || state.updater.busy) UpdateBar(state)
                if (state.cpuAsk) CpuBanner(state)
                Row(Modifier.weight(1f).fillMaxWidth().closeStripOnTap(state)) {
                // MM-P37 (Dec 9): the bottom rows can sit down an edge; the perform row goes with them as the side dock
                val side = if (state.cleanScreen) "" else state.barsSide
                // MM-P64: the perform row (and the side dock it becomes) opens at Cocoon
                if (!state.cleanScreen && (state.layout != "new" || (side == "left" && state.opens(com.tideclock.messmachine.Feat.PERFORM)))) Dock(state)
                if (side == "left") SideBars(state, "left")
                Box(Modifier.weight(1f).fillMaxHeight().tagged("screen-${state.tab.label}")) {
                    // pages change with a short fade instead of a hard cut (note #5)
                    Crossfade(targetState = state.tab, animationSpec = tween(150), label = "tab") { t ->
                        when (t) {
                            Tab.Pads -> if (state.face.on) FaceScreen(state) else PadsScreen(state)
                            Tab.Console -> ConsoleScreen(state)
                            Tab.Synth -> SynthScreen(state)
                            Tab.Steps -> StepsScreen(state)
                            Tab.Roll -> RollScreen(state)
                            Tab.Song -> SongScreen(state)
                            Tab.Perform -> PerformScreen(state)
                            Tab.Sounds -> SoundsScreen(state, null)
                            Tab.Live -> LiveScreen(state)
                        }
                    }
                }
                if (side == "right") { SideBars(state, "right"); if (state.layout == "new" && state.opens(com.tideclock.messmachine.Feat.PERFORM)) Dock(state) }
                }
                val bottom = !state.cleanScreen && state.barsSide.isEmpty()
                // build 107: the perform row swipes up from the bottom bar, on every page
                if (bottom && state.layout == "new" && state.opens(com.tideclock.messmachine.Feat.PERFORM)) PerformRow(state)
                // Edit, Hold and chords stay under whatever page you play on (build 84)
                if (bottom && (state.tab == Tab.Pads || state.tab == Tab.Console || state.tab == Tab.Synth)) BottomDock(state)
                }
                if (!state.cleanScreen && state.barsSide.isEmpty()) Tabs(state)
                if (state.cleanScreen) CleanStrip(state)
            }
            // sheets slide up a little and fade, instead of snapping in
            AnimatedContent(
                targetState = state.overlay,
                transitionSpec = { (slideInVertically(tween(150)) { it / 12 } + fadeIn(tween(150))) togetherWith fadeOut(tween(120)) },
                label = "sheet",
            ) { o ->
                when (o) {
                    is Overlay.Picker -> Sheet(state, "Sounds for pad ${o.pad + 1}", Family.Source) { SoundsScreen(state, o.pad) }
                    is Overlay.Doctor -> Sheet(state, "Sample", Family.Source) { DoctorScreen(state, o.key) }
                    is Overlay.Xy -> Sheet(state, "XY for pad ${o.pad + 1}", Family.Shape) { XyEditor(state, o.pad) }
                    Overlay.Files -> Sheet(state, "Messes", Family.Places) { FilesScreen(state) }
                    Overlay.Settings -> Sheet(state, "Settings") { SettingsScreen(state) }
                    Overlay.Tempo -> TempoDrop(state)
                    Overlay.Notes -> Sheet(state, if (state.notes.keyless) "Notes for Tyler" else "Notes for Claude") { NotesScreen(state) }
                    Overlay.Start -> Sheet(state, "Welcome to the mess", Family.Places) { StartScreen(state) }
                    Overlay.AudioCheck -> Sheet(state, "Latency") { AudioCheckScreen(state) }
                    Overlay.Packs -> Sheet(state, "Packs", Family.Source) { PacksScreen(state) }
                    Overlay.Learn -> Sheet(state, "Learn", Family.Places) { LearnScreen(state) }
                    // MM-P78 (Dec 13): Hunt mode's sheet
                    Overlay.Hunt -> Sheet(state, "aRPGio", Family.Places) { HuntScreen(state) }
                    Overlay.Mouth -> Sheet(state, "Mouth control", Family.Play) { MouthScreen(state) }
                    Overlay.Account -> Sheet(state, "Account") { AccountScreen(state) }
                    is Overlay.Share -> Sheet(state, "Share") { ShareScreen(state, o.cloudId) }
                    is Overlay.Vault -> Sheet(state, "The Vault", Family.Source) { VaultScreen(state, o.key) }
                    null -> Box(Modifier) {}
                }
            }
            SphereOverlay(state)
            // the MIDI map floats under the top bar, over the page's own header, so the pads, keys and knobs you aim at stay in view and live
            // in the new layouts the map sits low, in the space under the pads, so it never covers the pads you are teaching
            // (at the top it covered the first row: a tap on pad 1 landed on Run)
            // Nov 29: on a wide screen (tablet, PC) it docks to the right side, out of the pads' way
            if (state.midiMapOn) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                MidiMapPanel(state, when {
                    maxWidth > 700.dp -> Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).width(340.dp)
                    state.layout == "classic" -> Modifier.align(Alignment.TopCenter).padding(start = 22.dp, end = 12.dp, top = 56.dp)
                    else -> Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = 196.dp)
                })
            }
            // a lesson sits over everything, sheets included; its ring lets taps through
            TutorOverlay(state)
            SpeedGuideOverlay(state)
            // Menu, then tap: a clear layer catches the next tap and opens that control's settings
            MenuLayer(state)
            state.tray?.let { SettingsTray(state, it, Modifier.align(Alignment.BottomCenter)) }
            // MM-P19: typing a sound's short name (from the pad menu)
            if (state.shortFor != null) ShortNameDialog(state)
            // What the FAQ goes over everything: while it is on, a tap explains instead of pressing
            FaqOverlay(state)
            // MM-P65: a level that just opened, over everything
            LevelUpCard(state)
            // MM-P161, MM-P162: the words of a key's swipes, by the finger while it is on the key
            SwipeWordChip(state)
            if (state.quickText != null) QuickNoteBar(state, Modifier.align(Alignment.BottomStart))
            // over every sheet too (the Messes sheet is where a clash is most often seen)
            state.twoPhones?.let { TwoPhonesBanner(state, it, Modifier.align(Alignment.TopCenter).padding(top = 56.dp, start = 8.dp, end = 8.dp)) }
            // MM-P141: a take counting in, over every sheet too (Pedal Station and Vox takes count in there)
            if (!state.takeStrip.onPads) TakeCountBanner(state, Modifier.align(Alignment.TopCenter).padding(top = 56.dp, start = 8.dp, end = 8.dp))
            state.toast?.let { msg ->
                // above the tabs, and above the bottom dock where it shows, so a message never covers Menu or the dock's Fold
                val dockUp = state.tab == Tab.Pads || state.tab == Tab.Console || state.tab == Tab.Synth
                Box(Modifier.align(Alignment.BottomCenter).padding(start = 76.dp, end = 16.dp, bottom = if (dockUp) 136.dp else 84.dp)) {
                    Row(Modifier.sticker(Family.Tools.color, shadow = 5.dp, borderColor = C.Ink, shadowColor = C.Black).clickable { state.toast = null }.tagged("toast").padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        T(msg, color = ink(Family.Tools.color), size = 14.sp, modifier = Modifier.weight(1f, fill = false).padding(vertical = 3.dp))
                        // after a clear: Undo right here, so the clear buttons don't need to ask first
                        if (state.toastUndo) Btn("Undo", { state.undo(); state.toast = null }, small = true, tag = "toast-undo", modifier = Modifier.padding(start = 10.dp))
                        // Dec 9 (MM-P51): after an Undo, Redo right here for its few seconds
                        if (state.toastRedo) Btn("Redo", { state.redo(); state.toast = null }, small = true, tag = "toast-redo", modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            // MM-P54 (Dec 9): the count-in and the loop key speak just under the top bar, by Play
            TopToast(state, Modifier.align(Alignment.TopStart).padding(top = (58f * UiLook.big).dp))
            // locked: a yellow edge round the whole screen, so it's clear why tabs and menus don't open
            if (state.locked) Box(Modifier.fillMaxSize().border(6.dp, C.Yellow).tagged("lock-edge"))
            state.busy?.let { msg ->
                Box(Modifier.fillMaxSize().background(C.Black.copy(alpha = .65f)).clickable(enabled = true) { }, contentAlignment = Alignment.Center) {
                    Box(Modifier.sticker(C.Teal, shadow = 6.dp).padding(22.dp)) { T(msg.uppercase(), color = C.Ink, size = 18.sp, spacing = .08.em) }
                }
            }
        }
        }
    }
}

/** A full-height panel over the machine, for picking, editing and files. */
/** Build 105: a new install's first screen. Three things to try, then out of the way. */
@Composable
fun StartScreen(state: AppState) {
    ScrollPane(hPad = 16.dp, vPad = 4.dp) {
        T("Three things to try:", size = 16.sp)
        for ((n, line) in START_LINES.withIndex()) {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                T("${n + 1}", size = 26.sp, color = C.Yellow, family = Block, modifier = Modifier.padding(end = 12.dp))
                T(line, size = 15.sp)
            }
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Make a mess", { state.overlay = null; state.startFirstBeat() }, tag = "start-go")
            Btn("Take a lesson", { state.overlay = Overlay.Learn }, tag = "start-learn")
        }
    }
}

@Composable
fun Sheet(state: AppState, title: String, family: Family = Family.Tools, content: @Composable () -> Unit) {
    val page = "sheet:$title"
    androidx.compose.runtime.DisposableEffect(page) { onDispose { state.markHelpSeen(page) } }
    CompositionLocalProvider(LocalHelp provides state.helpShows(page)) { SheetBody(state, title, family, content) }
}

/** MM-P15: a sheet's heading and top rule take the colour of the family that opened it (Settings bone, Sample lime, XY teal). */
@Composable
private fun SheetBody(state: AppState, title: String, family: Family, content: @Composable () -> Unit) {
    // the dimmed backdrop only blocks taps to the page behind; it is not a button (a clickable here
    // swallowed the whole sheet into one node for screen readers and for the design check)
    Box(Modifier.fillMaxSize().background(C.Black.copy(alpha = .6f)).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().padding(top = 18.dp).background(C.Paper).grit().drawBehind {
            drawLine(family.color, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 4.dp.toPx())
        }.tagged("sheet")) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                // MM-P216 (Dec 23): a long title shrinks to fit (PICK A SOUND FOR PAD 13 was cut at 344 dp)
                // MM-DS6, DS7 (Dec 28): one title on every sheet: its emblem (the drawing that opens it), ivory stencil letters,
                // the close screw. The family keeps the rule along the sheet's top edge.
                SHEET_EMBLEMS.entries.firstOrNull { title.startsWith(it.key) }?.let { Icons.named(it.value) }?.let { InlayIcon(it, 30.dp, true, "", Modifier.padding(end = 10.dp)) }
                T(title.uppercase(), size = 21.sp, color = if (UiLook.panel) Hw.Engrave else C.Cream, lines = 1, family = Stencil, weight = FontWeight.Normal, spacing = .04.em, modifier = Modifier.weight(1f))
                CloseScrew({ state.overlay = null }, tag = "done")
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@Composable
fun Transport(state: AppState) {
    val P = state.project
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    val pulse = beatPulse(state)
    val free = !state.locked
    // MM-P205 (Dec 23, Tyler's go): under 560 dp What the FAQ moves into the Menu (its first row), so the seven keys left
    // get at least 37 dp at 344 and 38 at 369; the tempo and the loop key give up a little of their share for it
    val wide = topClick()
    val panel = state.look == "panel"
    val song = P.songLen() > 0
    // Fix list E15 (Dec 23 review): with a song the Song/Loop key makes eight, so the tempo and loop key give up a little
    // more and the keys keep about 38 dp at 369 (they fell to 36)
    val bpmW = if (panel) (if (wide) 1.5f else if (song) .9f else 1.2f) else .8f
    val loopW = if (panel) (if (wide) 2.1f else if (song) 1.1f else 1.7f) else 1.2f
    // MM-P216: one word size for the whole top bar, from its longest word and a key's width (BarWords.kt)
    val topWords = listOfNotNull(if (state.playing) "Pause" else "Play", "Stop", "Rec", "Undo", if (song) (if (P.songMode) "Song" else "Loop") else null,
        if (wide) "Click" else null, if (wide) countKeyLabel(2) else null, if (wide) "FAQ" else null, "Menu")
    val keyCount = topWords.size
    val keyW = (UiLook.widthDp - 16f - 5f * (keyCount + 1)) / (keyCount + bpmW + loopW)
    androidx.compose.runtime.CompositionLocalProvider(LocalBarWord provides barWord(topWords, keyW)) {
    Row(
        // its own layer (Nov 21, lag): the beat flash redraws the top bar only, not the screen under it
        Modifier.fillMaxWidth().graphicsLayer().rail(state).drawBehind {
            // the line under the top bar flashes on every beat, brighter on the one
            val v = pulse.value
            val down = state.heardStep >= 0 && state.heardStep % 16 < 4
            if (v > .01f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, (if (down) C.Cream else C.Yellow).copy(alpha = .35f * v)), startY = size.height * .5f, endY = size.height), topLeft = Offset(0f, size.height * .5f))
            // Nov 22 look spec: in the panel Look the frame's rule is brass, lighting up on the beat (pink is for recording)
            drawLine(lerp(if (UiLook.panel) Hw.Brass else C.Yellow, if (down) C.Cream else C.Yellow, v), Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = (if (UiLook.panel) 2 + 4 * v else 3 + 4 * v).dp.toPx())
        }.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 9.dp).tagged("topbar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // MM-P54 (Dec 9): the count-in shows on Play as a small 1 or 2 in its corner
        Box(Modifier.weight(if (state.look == "panel") 1f else 1.25f)) {
            BarBtn(state, if (state.playing) "❚❚" else "▶ Play", "Play", { state.togglePlay() }, color = C.Teal, on = state.playing, tag = "play", tier = Tier.Primary, word = if (state.playing) "Pause" else "Play", modifier = Modifier.fillMaxWidth())
            CountBadge(state, Modifier.align(Alignment.TopStart).offset(x = 2.dp, y = 2.dp))
        }
        BarBtn(state, "■", "Stop", { state.stop() }, tag = "stop", word = "Stop", modifier = Modifier.weight(if (state.look == "panel") 1f else .55f))
        // the panel Look (Nov 21): every key gets the same slot, so the caps come out one size
        RecBtn(state, Modifier.weight(if (state.look == "panel") 1f else 1.05f))
        // Dec 9 (MM-P51 to MM-P53): tap takes back what Settings says (the last change unless picked), swipe left a bar,
        // right a loop pass, up is Redo; hold and let go takes back everything since Play; hold and tap a pad takes that pad out
        Box(Modifier.weight(if (state.look == "panel") 1f else .55f).undoGestures(state, free).tagged("undo-box")) {
            BarBtn(state, "↶", "Undo", { state.undoTapAct() }, enabled = (state.canUndo || state.undoTap != "change") && free, tag = "undo", word = "Undo", modifier = Modifier.fillMaxWidth())
        }
        // tempo and where the music is; the loop letter is its own button now (Nov 18), for loops from every page
        Box(
            Modifier.weight(bpmW).height(36.dp).let { if (state.look == "panel") it.lcd() else it.sticker(C.Well, shadow = 2.dp, border = 2.dp) }
                // MM-P48 (Dec 9): drag sideways for the BPM, two quick taps for tap tempo, one tap opens Tempo + Feel
                .tempoKeyGestures(state, free).tagged("bpm"),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T(if (state.tapMode) "TAP ${P.bpm}" else "${P.bpm}", size = if (state.look == "panel") 14.sp else 12.sp, color = if (state.look == "panel") Hw.Amber else C.Cream, lines = 1, family = if (state.look == "panel") Lcd else Mono, weight = FontWeight.Bold)
                // the Pro looks show the lag here (Nov 18), so a creep is visible as it happens
                if (state.look == "classic") T("BPM", size = 9.sp, color = C.Dim, lines = 1, family = Mono, weight = FontWeight.Bold)
                else {
                    val lag by androidx.compose.runtime.produceState(state.audio.outputMs) { while (true) { value = state.audio.outputMs; if (UiFlags.testing) break; kotlinx.coroutines.delay(1000) } }
                    // Nov 21 (L7): clicks this minute beside the lag, red, so a dropout shows the moment it happens
                    val clicks by androidx.compose.runtime.produceState(0) { while (true) { value = state.audio.clicksLastMinute(); if (UiFlags.testing) break; kotlinx.coroutines.delay(1000) } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // MM-P147: red when Android has the sound on its slow path, so a jump to 100 ms says why
                        val slow = lag >= 0 && (state.audio as? com.tideclock.messmachine.platform.AudioChain)?.slowPath == true
                        T(if (lag >= 0 && state.ownerTools) "${lag.toInt()} MS" else "BPM", size = 9.sp, color = if (slow) C.Riot else if (state.look == "panel") Hw.Amber.copy(alpha = .6f) else C.Dim, lines = 1, family = if (state.look == "panel") Lcd else Mono, weight = FontWeight.Bold, modifier = Modifier.tagged("lag"))
                        if (clicks > 0 && state.ownerTools) T(" ${clicks}✕", size = 9.sp, color = C.Riot, lines = 1, family = if (state.look == "panel") Lcd else Mono, weight = FontWeight.Bold, modifier = Modifier.tagged("clicks"))
                    }
                }
            }
        }
        // Dec 9 (MM-P38): the loop key, bigger and readable: the loop's bars as a ring and its letter. Tap opens the loop
        // strip; swipe up adds a bar, down drops one, right doubles, left flips Now and Wait bar; hold then swipe right clones
        LoopKey(state, Modifier.weight(loopW), wide = false, free = free)
        // Nov 29 (Tyler's review): Play song / Play loop out of the Loop page, beside the loop chip, once there is a song
        if (P.songLen() > 0) BarBtn(state, if (P.songMode) "SONG" else "LOOP", "Song", { state.setSongMode(!P.songMode) }, on = P.songMode,
            enabled = free, tag = "play-what", word = if (P.songMode) "Song" else "Loop", modifier = Modifier.weight(if (state.look == "panel") 1f else .6f))
        // Nov 24 (Tyler's video: "the click and count-in should just be right there in all the screens"): on a wide screen
        // they sit in the top bar on every page; a narrow phone keeps them on the Play page and in Tempo
        if (topClick()) {
            BarBtn(state, "Click", "Click", { state.switchClick() }, on = state.live.click, tag = "loop-click", word = "Click", tier = Tier.Quiet, modifier = Modifier.weight(if (state.look == "panel") 1f else .55f))
            BarBtn(state, countKeyLabel(state.countInBars), "Count in", { state.cycleCountIn() }, on = state.countInBars > 0, tag = "loop-countin",
                word = if (state.countInBars == 0) "Count" else "Count ${state.countInBars}", tier = Tier.Quiet, modifier = Modifier.weight(if (state.look == "panel") 1f else .55f))
        }
        // What the FAQ (Tyler's name): tap it, then tap anything to learn what it is. Page help moved onto its card
        // MM-P205: in the top bar from 560 dp; narrower, it is the Menu's first row
        if (wide) BarBtn(state, "?", "What the FAQ", { state.switchFaq() }, on = state.faqOn, tag = "help-toggle", tier = Tier.Quiet, word = "FAQ", modifier = Modifier.weight(if (state.look == "panel") 1f else .55f))
        TopMenu(state, Modifier.weight(if (state.look == "panel") 1f else .55f))
    }
    }
}

/**
 * Nov 24 (Tyler's video): with the loop strip open, a tap anywhere on the page under it puts it away. The tap still
 * does its own job (a pad plays); a drag or a scroll leaves the strip where it is.
 */
fun Modifier.closeStripOnTap(state: AppState): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        if (!state.loopStripOpen) return@awaitEachGesture
        val slop = viewConfiguration.touchSlop
        var moved = false
        while (true) {
            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val c = e.changes.firstOrNull { it.id == down.id } ?: break
            if ((c.position - down.position).getDistance() > slop) moved = true
            if (!c.pressed) break
        }
        if (!moved) state.loopStripOpen = false
    }
}

/** Click and Count-in ride in the top bar when the screen is wide enough for them (a foldable, a phone held wide). */
@Composable
fun topClick(): Boolean = screenWidthDp() >= 560

/** ☰: messes, settings, lessons and redo, so the top bar stays one row. Notes for Claude: the ladybug on its corner (MM-P18). */
@Composable
fun TopMenu(state: AppState, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val free = !state.locked
    // MM-P18 (Dec 5): a quick swipe down on the Menu key opens a note too, like the ladybug in its corner
    Box(modifier.quickSwipeDown { if (!state.locked || state.quickText != null) state.ladybugTap() }) {
        BarBtn(state, "☰", "Settings", { open = true }, enabled = free, color = if (state.crash != null) C.Riot else C.Ink, tag = "menu", tier = if (state.crash != null) Tier.Normal else Tier.Quiet, word = "Menu", modifier = Modifier.fillMaxWidth())
        // on the cap's bottom-left corner in the panel Look (clear of the MENU plate under it), else the key's corner;
        // hung half off the edge so it never covers the key's middle, where a tap opens the menu (the key can be 38 dp wide)
        // MM-P49 (Dec 9, Tyler: "basically invisible"): about a third of the key now, still on its corner
        // MM-P74 F2 (Dec 13): it sat on the MENU plate on some screens and covered the M, so it rides the cap's top-left corner
        // MM-P229 (Dec 23): a 44 dp touch box round the same 28 dp bug: it reaches up into the rail and a little left over
        // the gap, and stops above the key's middle (where a tap opens the menu); it is nowhere near the pads
        if (state.look == "panel") MenuLadybug(state, Modifier.align(Alignment.TopStart).offset(x = (-14).dp, y = (-12).dp), size = 28.dp, tag = "notes",
            touch = 44.dp, drawX = 4.dp, drawY = 12.dp)
        else MenuLadybug(state, Modifier.align(Alignment.BottomStart).offset(x = (-9).dp, y = 14.dp), size = 26.dp, tag = "notes")
        PanelMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.tagged("topmenu")) {
            // accounts: the Account entry is there only on a build with a server (state.store is null otherwise)
            val store = state.store
            // MM-P205 (Dec 23): under 560 dp What the FAQ is the menu's first row (the top bar keeps its key from 560 dp)
            val faqHere = !topClick()
            for ((label, tag, act) in listOfNotNull(
                if (faqHere) Triple("What the FAQ", "menu-faq") { state.switchFaq(true) } else null,
                Triple("Messes", "messes") { state.refreshFiles(); state.cloudRefresh(); state.overlay = Overlay.Files },
                if (store == null) null else Triple(if (store.state == com.tideclock.messmachine.cloud.CloudStore.OUT) "Sign in to save online" else "Account", "acct-open") { state.overlay = Overlay.Account },
                Triple("Settings", "settings") { state.overlay = Overlay.Settings },
                Triple((if (state.notes.keyless) "Notes for Tyler" else "Notes for Claude") + state.waitingNotes.size.let { if (it > 0) " ($it waiting)" else "" }, "notes-open") { state.overlay = Overlay.Notes },
                Triple("Learn: lessons for every feature", "learn") { state.overlay = Overlay.Learn },
                Triple(if (state.huntMode) "aRPGio: level ${state.career.level}, hunt and battle" else "aRPGio: the game mode", "hunt-open") { state.openHunt() },
                // MM-P64: Mouth control and the MIDI map open at Moth
                if (!state.opens(com.tideclock.messmachine.Feat.MOUTH)) null else Triple("Mouth control: wub with your voice", "mouth") { state.overlay = Overlay.Mouth },
                if (!state.opens(com.tideclock.messmachine.Feat.MIDI)) null else Triple("MIDI map: teach your keyboard", "midimap-open") { state.switchMidiMap(true) },
                // MM-P140 (Dec 18): the Pedal Station and Vox left this menu for the Live tab on the bottom bar
                Triple("Redo", "redo") { state.redo() },
            )) {
                PanelMenuItem(
                    text = { T(label, size = 15.sp, weight = FontWeight.Medium) },
                    // MM-P75 (Dec 13): the app's own pixel icons, not emoji (Settings is a screwdriver: one gear in the app)
                    leadingIcon = { MENU_ICONS[tag]?.let { n -> Icons.named(n) }?.let { InlayIcon(it, 26.dp, tag != "redo" || state.canRedo, label) } },
                    onClick = { open = false; act() },
                    enabled = tag != "redo" || state.canRedo,
                    modifier = Modifier.tagged(tag),
                )
            }
        }
    }
}

/** MM-P75: the Menu sheet's icons, by item tag. */
/** MM-DS7 (Dec 28): each sheet's emblem, by how its title starts: the same drawing as the key that opens it. */
private val SHEET_EMBLEMS = mapOf("Sounds" to "Sounds", "Sample" to "Sample", "XY" to "XY square", "Messes" to "Messes", "Settings" to "Screwdriver",
    "Welcome" to "What the FAQ", "Latency" to "Stopwatch", "Packs" to "Packs", "Learn" to "Learn", "Mouth" to "Mouth", "Account" to "Account",
    "Share" to "Share", "Notes" to "Notes (bug)", "Tempo" to "Tempo", "The Vault" to "Bottle it", "MIDI" to "MIDI map", "aRPGio" to "Dice")

private val MENU_ICONS = mapOf("menu-faq" to "What the FAQ", "pedals-open" to "Pedal station", "vox-open" to "Vox", "messes" to "Messes", "acct-open" to "Account", "settings" to "Screwdriver", "notes-open" to "Notes (bug)",
    "learn" to "Learn", "hunt-open" to "Star", "mouth" to "Mouth", "midimap-open" to "MIDI map", "redo" to "Redo")

/** SE-6: how each repeat treats a held note. Cut stops it at the next repeat, Ring lets it play out, Flow holds it and pulses its volume. */
val REPEAT_STYLES = listOf("cut" to "Cut each repeat", "ring" to "Let repeats ring", "flow" to "Flow (hold and pulse)")

fun styleShort(s: String): String = when (s) { "ring" -> " RNG"; "flow" -> " FLO"; else -> "" }

/** Note repeat on or off, and its rate or arp. */
@Composable
fun RepeatControls(state: AppState, tag: String = "repeat") {
    // Nov 23 (Tyler: "tapping Click isn't working most of the time"): the live settings are not Compose state; reading
    // liveV makes this redraw when one changes (Click toggled, but its key only showed it on the next redraw)
    @Suppress("UNUSED_VARIABLE") val lvBump = state.liveV
    Btn("Repeat", { state.switchRepeat() }, on = state.live.nr, small = true, tag = tag)
    // Nov 21 note: the rate and the pattern are two choices, not one list
    Select(
        "Rate " + rateName(state.live.nrRate) + styleShort(state.live.nrStyle),
        listOf(4.0, 2.0, 1.0, .5).flatMap { b -> listOf(1.0, 2.0 / 3, 1.5).map { m -> "r${b * m}" to "Every " + rateName(b * m) } } +
            REPEAT_STYLES.map { (s, n) -> "s$s" to (if (state.live.nrStyle == s) "✓ " else "") + n },
        { v -> if (v.startsWith("s")) state.setLive { nrStyle = v.substring(1) } else state.setLive { nrRate = v.substring(1).toDouble() } },
        tag = "$tag-rate",
    )
    Select(
        "Pattern " + repeatPatternWord(state),
        listOf("rep", "up", "down", "updown", "rand").map { "a$it" to arpName(it) } + REPEAT_PATTERNS.map { (p, n) -> "p$p" to "Rests: $n" },
        { v -> if (v.startsWith("a")) { val a = v.substring(1); if (a == "rep" || !state.huntLocked(com.tideclock.messmachine.engine.Hunt.Gate.ARP)) state.setLive { arp = a; if (a != "rep") nr = true } } else { val p = v.substring(1); state.setLive { nrPat = p; if (p.isNotEmpty()) nr = true } } },
        tag = "$tag-pattern",
    )
}

/** SE-3: the phone has stayed busy with live grain playing; offer to bake those pads, once a session. */
@Composable
fun CpuBanner(state: AppState) {
    val pads = state.grainPadsToBake()
    Column(Modifier.fillMaxWidth().background(C.Card2).tagged("cpu-banner").padding(horizontal = 14.dp, vertical = 10.dp)) {
        T("THE PHONE IS WORKING HARD (${(state.audio.load() * 100).toInt()}%)", size = 13.sp, color = C.Yellow, spacing = .06.em, lines = 1)
        T("Live grain on " + (if (pads.size == 1) "pad ${pads[0] + 1}" else "${pads.size} pads") + " costs three times a plain sound. Baking keeps the lag low and sounds cleaner.",
            size = 13.sp, weight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Bake them", { state.bakePads(pads); state.cpuAsk = false }, on = true, small = true, tag = "cpu-bake")
            Btn("Latency", { state.cpuAsk = false; state.overlay = Overlay.AudioCheck }, small = true, tag = "cpu-latency")
            Btn("Not now", { state.cpuAsk = false }, small = true, tag = "cpu-no")
        }
    }
}

/**
 * Tyler's answer 7 (Nov 24): the same mess changed on two of his phones. Both are kept until he picks: merge them,
 * keep this phone's as the main one, or keep both.
 */
@Composable
fun TwoPhonesBanner(state: AppState, t: com.tideclock.messmachine.cloud.TwoPhones, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().trayFrame().tagged("two-banner").padding(horizontal = 14.dp, vertical = 10.dp)) {
        T("\"${t.name.uppercase()}\" CHANGED ON TWO OF YOUR PHONES", size = 13.sp, color = C.Yellow, spacing = .06.em, lines = 2)
        T(if (t.canMerge) "Merge them, keep this phone's as the main one, or keep both." else "Keep this phone's as the main one, or keep both.",
            size = 13.sp, weight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        Wrap(gap = 8.dp) {
            if (t.canMerge) Btn("Merge", { state.answerTwo(com.tideclock.messmachine.cloud.CloudStore.TWO_MERGE) }, on = true, small = true, tag = "two-merge")
            Btn("Keep this phone's", { state.answerTwo(com.tideclock.messmachine.cloud.CloudStore.TWO_THIS_ONE) }, small = true, tag = "two-this")
            Btn("Keep both", { state.answerTwo(com.tideclock.messmachine.cloud.CloudStore.TWO_KEEP_BOTH) }, small = true, tag = "two-both")
        }
    }
}

/** While the mic records: a red bar you can see from any page, tap to stop. */
@Composable
fun RecordingBanner(state: AppState) {
    val pulse = beatPulse(state)
    Box(
        Modifier.fillMaxWidth().background(lerp(C.Riot, C.Cream, pulse.value * .3f)).clickable { if (state.vocal.liveTaking) state.vocal.liveTake(-1) else if (state.micPad >= 0) state.recordToPad(state.micPad) else state.toggleMic() }
            .tagged("rec-banner").padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        T("● RECORDING" + (if (state.micPad >= 0) " ONTO PAD ${state.micPad + 1}" else "") + " · TAP TO STOP", size = 14.sp, color = C.Cream, spacing = .06.em, lines = 1)
    }
}

/** The beat glow behind everything: a soft wash from the middle, pink on the one, yellow on the other beats. */
@Composable
fun PulseBackdrop(state: AppState) {
    if (state.pulseLevel == 0) return
    val pulse = beatPulse(state)
    val strength = if (state.pulseLevel == 2) .30f else .14f
    // Nov 21 (lag): the glow lives in its own layer and only its see-through changes each frame. Drawn the old way, every
    // frame of every beat redrew the whole screen behind it (every key, pad and vial), 120 times a second on a Fold
    Box(Modifier.fillMaxSize().tagged("pulse").graphicsLayer { alpha = pulse.value.coerceIn(0f, 1f) }.drawBehind {
        val down = state.heardStep >= 0 && state.heardStep % 16 < 4
        val c = if (down) C.Cream else C.Yellow
        drawRect(c.copy(alpha = strength * .35f))
        drawRect(Brush.radialGradient(listOf(c.copy(alpha = strength), Color.Transparent), center = center, radius = size.maxDimension * .7f))
    })
}

/** Repeat's rate split into its note and its feel: 1 straight, 2/3 triplet, 1.5 dotted (note #18). */
fun repeatParts(r: Double): Pair<Double, Double> {
    for (b in listOf(4.0, 2.0, 1.0, .5)) for (m in listOf(1.0, 2.0 / 3, 1.5)) if (kotlin.math.abs(b * m - r) < 1e-6) return b to m
    return 1.0 to 1.0
}

/** Repeat's rate as a note length: steps between repeats (4 is a quarter note); T is a triplet, a dot is dotted. */
fun rateName(r: Double): String {
    val (b, m) = repeatParts(r)
    return (when (b) { 4.0 -> "1/4"; 2.0 -> "1/8"; 0.5 -> "1/32"; else -> "1/16" }) + (if (m < 1.0) "T" else if (m > 1.0) "." else "")
}

fun arpShort(a: String) = when (a) { "up" -> "UP"; "down" -> "DN"; "updown" -> "UD"; "rand" -> "RND"; else -> "" }

/** 1 on each beat while playing, falling back to 0 before the next. */
@Composable
fun beatPulse(state: AppState): Animatable<Float, AnimationVector1D> {
    val pulse = remember { Animatable(0f) }
    val beat = if (state.playing && state.heardStep >= 0) state.heardStep / 4 else -1
    LaunchedEffect(beat) {
        if (beat >= 0) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween((60000f / state.project.bpm * .8f).toInt(), easing = LinearOutSlowInEasing))
        } else pulse.snapTo(0f)
    }
    return pulse
}

/** A round light that thumps with the beat: pink on the one, yellow on the others. */
@Composable
fun BeatLight(state: AppState, pulse: Animatable<Float, AnimationVector1D>) {
    Canvas(Modifier.size(26.dp).graphicsLayer().tagged("beatlight")) {
        val v = pulse.value
        val down = state.heardStep >= 0 && state.heardStep % 16 < 4
        val c = if (down) C.Cream else C.Yellow
        val r = size.minDimension / 2
        if (v > .01f) drawCircle(c.copy(alpha = .35f * v), radius = r)
        drawCircle(lerp(C.Card2, c, v), radius = r * (.55f + .2f * v))
        drawCircle(C.Cream, radius = r * (.55f + .2f * v), style = Stroke(2.dp.toPx()))
    }
}

/** Rec blinks on the beat while it is armed and the loop plays. */
@Composable
fun RecBtn(state: AppState, modifier: Modifier = Modifier) {
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    val pulse = beatPulse(state)
    // MM-P10 (Dec 4, Tyler: "a downswipe to the record button that basically turns on and off all automation recording"):
    // a quick swipe down flips Automation; the small red lamp in Rec's corner shows it is on (MM-P15: red, the Record family)
    // MM-P226: a quick swipe left is Capture: the last 8 bars of pad and Padiano hits into the loop, Rec or not
    Box(modifier.quickSwipeDown { state.pickAutoRec(!state.autoRec) }.quickSwipeLeft(onShort = { state.say("Swipe further left to Capture.") }) { state.capture.capture() }.tagged("rec-box")) {
        BarBtn(state, "● Rec", "Rec", { state.setLive { rec = !rec } }, on = state.live.rec, onColor = C.Riot, tag = "rec", tier = Tier.Primary, word = "Rec", modifier = Modifier.fillMaxWidth().recGlow(state, pulse))
        if (state.autoRec) Box(Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 3.dp).size(7.dp).background(Family.Record.color, androidx.compose.foundation.shape.CircleShape).tagged("rec-auto-lamp"))
    }
}

/**
 * Dec 9 (MM-P51): the Undo key's swipes and hold, read before the key sees them. A quick swipe (44 dp, under 400 ms,
 * mostly one way) left takes back a bar, right a loop pass, up is Redo; down does nothing (Tyler: too easy to hit).
 * Held still for 0.55 s: a pad tapped while it is held takes that pad out of the last take; letting go with no pad
 * tapped takes back everything since Play. A swipe or a hold takes the lift, so the key does not also count a tap.
 */
fun Modifier.undoGestures(state: AppState, free: Boolean): Modifier = composed {
    val dens = LocalDensity.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // MM-P161: the hold ring fills over the 0.55 s that makes a press a hold
    val ring = remember { Animatable(0f) }
    this.undoRing(ring).pointerInput(free) {
        if (!free) return@pointerInput
        awaitPointerEventScope {
            var start: Offset? = null; var t0 = 0L; var id: androidx.compose.ui.input.pointer.PointerId? = null
            var holdJob: kotlinx.coroutines.Job? = null
            var held = false; var moved = false
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                for (c in e.changes) {
                    if (c.pressed && !c.previousPressed && id == null) {
                        start = c.position; t0 = c.uptimeMillis; id = c.id; held = false; moved = false
                        holdJob?.cancel()
                        scope.launch { fillRing(ring) }
                        holdJob = scope.launch { kotlinx.coroutines.delay(550); if (!moved) { held = true; state.undoPadUsed = false; state.undoHeld = true; state.notes.trail("undo hold") } }
                    } else if (c.id == id && c.pressed) {
                        val s0 = start ?: continue
                        if (!moved && (c.position - s0).getDistance() > with(dens) { 12.dp.toPx() }) { moved = true; if (!held) scope.launch { ring.snapTo(0f) } }
                        if (held) c.consume()
                    } else if (!c.pressed && c.previousPressed && c.id == id) {
                        val s0 = start!!; id = null
                        holdJob?.cancel(); holdJob = null
                        scope.launch { ring.snapTo(0f) }
                        // a hold is read from the touch's own times too (the timer only lights it while held)
                        if (!held && !moved && c.uptimeMillis - t0 >= 550) held = true
                        if (held) {
                            c.consume()
                            state.undoHeld = false
                            if (!state.undoPadUsed) state.undoSession()
                            held = false
                            continue
                        }
                        val dx = c.position.x - s0.x; val dy = c.position.y - s0.y
                        val far = with(dens) { 44.dp.toPx() }
                        if (c.uptimeMillis - t0 < 400) {
                            val ax = kotlin.math.abs(dx); val ay = kotlin.math.abs(dy)
                            when {
                                ax > far && ay < ax / 2 -> { c.consume(); if (dx < 0) state.undoBar() else state.undoLoopPass() }
                                -dy > far && ax < ay / 2 -> { c.consume(); state.redo() }
                                dy > far && ax < ay / 2 -> c.consume()
                            }
                        }
                    }
                }
                if (e.changes.none { it.pressed || it.previousPressed }) { id = null; if (state.undoHeld && !held) state.undoHeld = false; if (ring.value > 0f && !held) scope.launch { ring.snapTo(0f) } }
            }
        }
    }
}

/**
 * A quick swipe down (44 dp or more, under 300 ms, mostly straight down) runs onSwipe, and the lift is taken so the
 * key under it does not also count a tap. Anything else passes through untouched.
 */
fun Modifier.quickSwipeDown(onSwipe: () -> Unit): Modifier = composed {
    val dens = LocalDensity.current
    this.pointerInput(Unit) {
        awaitPointerEventScope {
            var start: Offset? = null; var t0 = 0L; var id: androidx.compose.ui.input.pointer.PointerId? = null
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                for (c in e.changes) {
                    if (c.pressed && !c.previousPressed && id == null) { start = c.position; t0 = c.uptimeMillis; id = c.id }
                    else if (!c.pressed && c.previousPressed && c.id == id) {
                        val s0 = start!!; id = null
                        val dy = c.position.y - s0.y; val dx = kotlin.math.abs(c.position.x - s0.x)
                        if (c.uptimeMillis - t0 < 300 && dy > with(dens) { 44.dp.toPx() } && dx < dy / 2) { c.consume(); onSwipe() }
                    }
                }
                if (e.changes.none { it.pressed || it.previousPressed }) id = null
            }
        }
    }
}

/**
 * Rec's light (note #10): armed, it stays red; while the loop plays it flares on every beat at the same
 * moment as the beat light and the glow (brighter on the one), with a red halo around it.
 */
fun Modifier.recGlow(state: AppState, pulse: Animatable<Float, AnimationVector1D>): Modifier = this
    .graphicsLayer()
    .drawBehind {
        if (!state.live.rec) return@drawBehind
        val v = if (state.playing) pulse.value else .35f
        if (v < .01f) return@drawBehind
        val r = size.maxDimension * (.7f + .25f * v)
        drawCircle(Brush.radialGradient(listOf(C.Riot.copy(alpha = .55f * v), Color.Transparent), center = center, radius = r), radius = r, center = center)
    }
    .drawWithContent {
        drawContent()
        if (!state.live.rec || !state.playing) return@drawWithContent
        val v = pulse.value
        val one = state.heardStep >= 0 && state.heardStep % 16 < 4
        if (v > .01f) drawRect(Color.White.copy(alpha = (if (one) .42f else .26f) * v))
    }

@Composable
fun PositionText(state: AppState) {
    Box(Modifier.width(80.dp).height(34.dp).background(C.Well).border(2.dp, C.Cream), contentAlignment = Alignment.Center) {
        T(position(state), size = 13.sp, color = C.Yellow, lines = 1, family = Mono, weight = FontWeight.Bold)
    }
}

fun arpName(a: String) = when (a) { "up" -> "Arp up"; "down" -> "Arp down"; "updown" -> "Arp up-down"; "rand" -> "Arp random"; else -> "Plain repeat" }

fun position(state: AppState): String {
    val s = state.heardStep
    if (!state.playing || s < 0) {
        val p = state.project
        return if (p.songMode) "SONG ${p.songLen()}" else "LOOP ${Project.LETTERS[p.cur]}"
    }
    val pat = state.heardPat
    val pre = if (state.project.songMode) "${state.heardSong + 1}·" else ""
    return "$pre${if (pat >= 0) Project.LETTERS[pat].toString() else "-"} ${s / 16 + 1}.${s % 16 / 4 + 1}.${s % 4 + 1}"
}

@Composable
fun Tabs(state: AppState) {
    // MM-P216: one word size for the tab bar (BarWords.kt); the slot's tabs share its width, less its edges
    val tabWords = state.barTabs.map { t -> if (t == Tab.Pads) "Play" else if (t == Tab.Steps) "Seq" else t.label }
    val tabW = (UiLook.widthDp - 8f - 14f - 2f * (tabWords.size - 1)) / tabWords.size.coerceAtLeast(1)
    androidx.compose.runtime.CompositionLocalProvider(LocalBarWord provides barWord(tabWords, tabW)) { TabsRow(state) }
}

/** MM-P233: how tall the tab bar is (app dp), so the settings tray can end right on it and cover the dock. 0 until laid out. */
object TabBarRoom {
    var heightDp by androidx.compose.runtime.mutableFloatStateOf(0f)
    /** The bottom dock's height (app dp) while it shows. */
    var dockDp by androidx.compose.runtime.mutableFloatStateOf(0f)
}

@Composable
private fun TabsRow(state: AppState) {
    val dens = LocalDensity.current.density
    Row(Modifier.fillMaxWidth().onSizeChanged { TabBarRoom.heightDp = it.height / dens }.rail(state).drawBehind {
        if (UiLook.panel) drawLine(Hw.Brass, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 2.dp.toPx())
        else drawLine(Family.Places.color, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 3.dp.toPx())
    }.padding(horizontal = 4.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        // MM-P18 (Dec 5, stage 1 Dec 7): NOTE left the bar for everyone (the ladybug on the Menu key opens notes now), so
        // Play is the first key. MM-P207 (Dec 23, Tyler's go): Bail folded into the Play tab (playTabTap, playTabGestures)
        if (state.look == "panel" && state.tabSlot) {
            TabSlot(state, Modifier.weight(1f))
            return@Row
        }
        if (state.look != "classic") {
            for (t in state.barTabs) {
                val play = t == Tab.Pads
                val on = state.tab == t || (play && state.tab == Tab.Console) || (t == Tab.Steps && state.tab == Tab.Roll)
                val icon = when (t) { Tab.Pads -> "Play tab"; Tab.Synth -> "Synth"; Tab.Steps -> "Steps"; Tab.Roll -> "Roll"; Tab.Song -> "Song"; Tab.Perform -> "FX"; Tab.Live -> "Live"; else -> "Sounds" }
                BarBtn(state, t.label, icon, { if (play) playTabTap(state) else state.tab = t }, on = on, enabled = !state.locked, tag = "tab-${t.label}", word = if (play) "Pads" else if (t == Tab.Steps) "Seq" else t.label,
                    modifier = Modifier.weight(1f).levelGlow(state, tabFeat(t)).liveGlow(state, t).let { if (play) it.playTabGestures(state) else it })
            }
            return@Row
        }
        // Pads and Desk share one Play tab: its views (Pads, Keys, My Desk) switch at the top of the page
        for (t in state.barTabs) {
            val play = t == Tab.Pads
            val on = state.tab == t || (play && state.tab == Tab.Console) || (t == Tab.Steps && state.tab == Tab.Roll)
            Box(
                Modifier
                    .weight(1f)
                    .levelGlow(state, tabFeat(t))
                    .liveGlow(state, t)
                    .height(34.dp)
                    .background(if (on) C.Yellow else C.Ink)
                    .border(if (on) 3.dp else 0.dp, C.Cream)
                    .let { if (play) it.playTabGestures(state) else it }
                    .clickable(enabled = !state.locked) { if (play) playTabTap(state) else state.tab = t }
                    .tagged("tab-${t.label}"),
                contentAlignment = Alignment.Center,
            ) {
                T(if (play) "PADS" else if (t == Tab.Steps) "SEQ" else t.label.uppercase(), size = 11.sp, color = if (on) C.Ink else if (state.locked) C.Empty else C.Dim, spacing = .02.em, lines = 1)
            }
        }
    }
}

/**
 * MM-P207 (Dec 23, Tyler's go): Bail folded into the Play tab. A tap on it does what Bail did: closes every panel,
 * sheet, tray and menu and the perform row and lands on Play, keeping the Padiano, the music, Rec and a running lesson
 * (AppState.homeToPlay). Locked, the tabs do nothing.
 */
fun playTabTap(state: AppState) { if (!state.locked) state.homeToPlay() }

/** MM-P207: a quick swipe down on the Play tab hides the top bar and the bottom rows (Bail's swipe, the clean screen). */
fun Modifier.playTabGestures(state: AppState): Modifier = this.quickSwipeDown { if (!state.locked) state.setClean(true) }


/**
 * Nov 22 (Tyler, from the look review): the page tabs sit in one milled slot cut into the rail; the page you are on is
 * the one raised block, the others are engraved flat into the slot. Settings, Look has "Tabs: keys" to go back.
 */
@Composable
fun TabSlot(state: AppState, modifier: Modifier) {
    Row(
        modifier.padding(start = 4.dp).drawBehind {
            val r = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx())
            // the slot: cut into the plate, dark at the top edge where the light can't reach
            drawRoundRect(Color(0xFF14110F), cornerRadius = r)
            drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .55f), Color.Transparent), endY = 10.dp.toPx()), cornerRadius = r)
            drawRoundRect(Color.White.copy(alpha = .08f), topLeft = Offset(0f, size.height - 1.5f), size = androidx.compose.ui.geometry.Size(size.width, 1.5f))
        }.padding(horizontal = 3.dp, vertical = 3.dp).tagged("tab-slot"),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        for (t in state.barTabs) {
            val play = t == Tab.Pads
            val on = state.tab == t || (play && state.tab == Tab.Console) || (t == Tab.Steps && state.tab == Tab.Roll)
            val icon = when (t) { Tab.Pads -> "Play tab"; Tab.Synth -> "Synth"; Tab.Steps -> "Steps"; Tab.Roll -> "Roll"; Tab.Song -> "Song"; Tab.Perform -> "FX"; Tab.Live -> "Live"; else -> "Sounds" }
            val word = if (play) "Pads" else if (t == Tab.Steps) "Seq" else t.label
            val res = Icons.all[icon]?.first
            Column(
                Modifier.weight(1f).levelGlow(state, tabFeat(t)).liveGlow(state, t).let { if (play) it.playTabGestures(state) else it }
                    .clickable(enabled = !state.locked) { if (play) playTabTap(state) else state.tab = t }.tagged("tab-${t.label}")
                    .semantics { selected = on }.alpha(if (state.locked) .45f else 1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val capH = 40.rdp.value * UiLook.big  // Nov 22 sizing: one size in real dp, not grown with the screen
                if (play) SwipeMarks.capHeight["tab-${t.label}"] = capH
                Box(
                    Modifier.fillMaxWidth().height(capH.dp).let { if (on) it.bakelite(true, Hw.Amber, true, lamped = true).pickedOutline().padding(bottom = UiLook.lip) else it /* MM-P252: the one picked look */ },
                    contentAlignment = Alignment.Center,
                ) {
                    if (res != null) Box(Modifier.alpha(if (on) 1f else .7f)) { InlayIcon(res, (capH - 6f).dp, true, word) }
                    else T(word.uppercase(), size = 10.sp, color = Hw.Engrave, lines = 1, family = Stencil)
                }
                if (state.proWords) { if (state.wordPlate) PlateWord(word, on, C.Cream) else T(word.uppercase(), size = (8f * UiLook.big).sp, color = if (on) C.Cream else Hw.Engrave.copy(alpha = .55f), lines = 1, family = Stencil, weight = FontWeight.Normal, modifier = Modifier.padding(top = 2.dp)) }
            }
        }
    }
}

/** Note #20: while the bug button listens, what it heard so far, with Keep and Drop. Sits just above the tabs. */
@Composable
fun QuickNoteBar(state: AppState, modifier: Modifier = Modifier) {
    val heard = state.quickText.orEmpty()
    // above the bottom bar where it shows, so Menu, Hold and Chords stay in reach while you talk
    val dockUp = state.tab == Tab.Pads || state.tab == Tab.Console || state.tab == Tab.Synth
    Row(
        modifier.padding(start = 6.dp, end = 12.dp, bottom = if (dockUp) 100.dp else 52.dp).sticker(C.Riot, shadow = 5.dp).tagged("quick-note").padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(if (heard.isEmpty()) "● Listening. Talk, then tap the bug." else "● " + heard.takeLast(90), color = C.Cream, size = 13.sp, lines = 2, modifier = Modifier.weight(1f, fill = false))
        Btn("Keep", { state.quickStop() }, small = true, tag = "quick-save", modifier = Modifier.padding(start = 8.dp))
        Btn("Drop", { state.quickDrop() }, small = true, tier = Tier.Quiet, tag = "quick-drop", modifier = Modifier.padding(start = 4.dp))
    }
}

/** A newer build is on GitHub: one tap downloads and installs it (Tyler, Nov 17). */
@Composable
fun UpdateBar(state: AppState) {
    val u = state.updater
    Row(Modifier.fillMaxWidth().background(C.Teal).tagged("update-bar").padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        T(if (u.busy) u.status else "Build ${u.latest} is ready.", color = C.Ink, size = 13.sp, lines = 2, modifier = Modifier.weight(1f))
        if (!u.busy) {
            Btn("Update", { state.installUpdate() }, small = true, tag = "update-go", modifier = Modifier.padding(start = 8.dp))
            Btn("Later", { u.later = true }, small = true, tier = Tier.Quiet, tag = "update-later", modifier = Modifier.padding(start = 4.dp))
        }
    }
}


/**
 * The loop strip (Nov 22, Tyler's video): the one place for loops. Two sides, Loop and Song (second video: with Song
 * open it read as one long page). Loop: pad-sized loops A to H, when a pick lands, the click and the count-in, the
 * loop's bars and its tools. Song: the song painter. Keys are only as wide as what is on them.
 */
@Composable
fun LoopStrip(state: AppState) {
    val P = state.project
    val bars = P.pat().len / 16
    // Nov 22 review: at most half the screen, so a row of pads stays in view even with the song open
    val tall = (screenHeightDp() / state.uiScale * .5f).dp
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    Column(
        Modifier.fillMaxWidth().plate(bottom = true).tagged("loopstrip").heightIn(max = tall)
            .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            // Nov 24 (Tyler's video: "song feels a little bit too big"): the Loop and Song switch is only as wide as its words
            // MM-P64: Song mode opens at Caterpillar
            if (state.opens(com.tideclock.messmachine.Feat.SONG)) PickSlider(listOf("Loop" to null, (if (P.songMode) "Song on" else "Song") to null), if (state.songOpen) 1 else 0, { state.songOpen = it == 1 },
                Modifier.width(if (state.songOpen && UiLook.widthDp < 560) 132.dp else 190.dp), tags = listOf("loop-tab-loop", "loop-song"), tag = "loopside-chips", icons = false)
            // Fix list E15 (Dec 23 review): the song's keys share what is left, so the close screw keeps its 48 dp (it was
            // squeezed to 5 dp wide with a song open)
            // (on a phone the Loop and Song slider gives up some width for them, so the strip stays one row tall)
            if (state.songOpen) Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { SongPlayKeys(state) } else Spacer(Modifier.weight(1f))
            // MM-P50: the strip's 8 dp plus 6 puts the X where every sheet's is (14 dp in from the edge)
            CloseScrew({ state.loopStripOpen = false }, tag = "loop-close", label = "Close the loops", small = true, modifier = Modifier.padding(end = 6.dp))
        }
        // no early return here: inside a Column it breaks Compose's bookkeeping (see the perform row)
        if (state.songOpen) SongBody(state) else LoopSide(state, bars)
    }
}

/**
 * The Loop side of the strip. Nov 24 (Tyler's video: "hopefully all of these things could fit in this one bar"): the
 * loops, then one bar of keys (when a pick lands, the length, copy, clear, Auto, Bottle it), wrapping only on a narrow phone.
 */
@Composable
private fun LoopSide(state: AppState, bars: Int) {
    val P = state.project
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // MM-P23 (Dec 7): the loops A to H as Tyler's caterpillar (Creatures.kt), same taps, holds and tags as the old keys
        Caterpillar(state)
        Wrap(gap = 4.dp, modifier = Modifier.tagged("loop-keys")) {
            // Dec 9 (MM-P38, MM-P39): the wide loop key (its four swipes named on its edges) in place of Now, the bars, -, + and 2x;
            // Clone to is a full key with the two sheep
            LoopKey(state, Modifier.widthIn(min = 250.dp), wide = true)
            CloneKey(state)
            // MM-P172: + bar and - bar left the loop key's swipes and live here, in the loop sheet
            Btn("− Bar", { state.dropBar() }, small = true, tight = true, enabled = P.pat().len > 16, tag = "loop-bar-drop", icon = "Bar minus")
            Btn("+ Bar", { state.addBar() }, small = true, tight = true, enabled = P.pat().len < 128, tag = "loop-bar-add", icon = "Bar plus")
            Btn("Clear loop", { state.clearSlot() }, small = true, tight = true, enabled = P.pat().used(), tier = Tier.Danger, tag = "loop-clear", icon = "Clear loop")
            Btn("Auto", { state.movesOpen = !state.movesOpen }, on = state.movesOpen, small = true, tight = true, tag = "moves-open", icon = "Auto")
            if (P.pat().hasMotion()) Btn("Clear auto", { state.clearMoves() }, small = true, tight = true, tier = Tier.Danger, icon = "Clear auto", tag = "clear-moves")
            Btn("Bottle it", { state.bottleIt() }, small = true, tight = true, enabled = P.pat().used(), tag = "bottle", icon = "Bottle it")
        }
        // the bars of this loop: pick the one Steps and Roll show. MM-P23: drawn as the inchworm, keeping the old keys' tags
        if (bars > 1) Inchworm(state, barStripModel(state), "loopstrip-bars", { b -> if (b == 1) "page2" else "page-${b + 1}" }, { state.pickBar(it) })
        if (state.movesOpen) MovesPanel(state)
    }
}



/**
 * Every touch, seen before the control under it gets it (nothing is consumed): remembers the last control with
 * settings for Menu twice, and, with Flick on, a quick flick up off a button opens that button's settings.
 */
fun Modifier.watchTouches(state: AppState): Modifier = composed {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val dens = LocalDensity.current
    this.onGloballyPositioned { origin = it.boundsInRoot().topLeft }.pointerInput(Unit) {
        awaitPointerEventScope {
            // Nov 22 review: each finger keeps its own start, so one finger moving never reads as another one's swipe
            class Touch(val at: Offset, val t: Long, val tag: String?, val wash: String?) { var cancelled = false }
            val touches = HashMap<androidx.compose.ui.input.pointer.PointerId, Touch>()
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val far = with(dens) { 44.dp.toPx() }
                // Nov 22 (Tyler: a swipe still plays): the hit is taken back as soon as the finger has clearly gone 24 dp one
                // way, not 44, so the blip before it fades is about half as long. The swipe's job still needs 44 dp.
                val near = with(dens) { 24.dp.toPx() }
                fun dirOf(from: Offset, to: Offset, dist: Float = far): String? {
                    val dy = from.y - to.y; val sx = to.x - from.x
                    val dx = kotlin.math.abs(sx); val ady = kotlin.math.abs(dy)
                    return when {
                        dy > dist && dx < dy / 2 -> "up"
                        -dy > dist && dx < ady / 2 -> "down"
                        sx < -dist && ady < dx / 2 -> "left"
                        sx > dist && ady < dx / 2 -> "right"
                        else -> null
                    }
                }
                // a gesture cancelled without an up (the system took it) leaves no finger behind
                if (e.changes.none { it.pressed || it.previousPressed }) { touches.clear(); if (SwipeWash.live != null) SwipeWash.live = null }
                for (c in e.changes) {
                    if (c.pressed && !c.previousPressed) {
                        // Nov 22 (Tyler: scrolling the notes sheet set off the pad under it): nothing under a sheet, or under
                        // the settings tray, counts as touched, so a scroll there is never a pad swipe
                        val at = c.position + origin
                        val covered = state.overlay != null || state.dockMoreOpen || (state.tray != null && TutHi.rects["tray"]?.contains(at) == true)
                        val tag = if (covered) null else settingsTagAt(at, state)
                        val wash = if (covered) null else washTagAt(at)
                        touches[c.id] = Touch(c.position, c.uptimeMillis, tag, wash)
                        // MM-P161: a key's swipe marks light the moment a finger is on it
                        if (wash != null && UiFlags.s2Wash && SwipeMarks.quiet(wash)) SwipeWash.live = SwipeWash.Live(wash, 0f, 0f, far)
                        state.noteTouch(tag)
                        continue
                    }
                    val t = touches[c.id] ?: continue
                    if (c.pressed && c.previousPressed && t.wash != null && UiFlags.s2Wash) {
                        // MM-P16: the wash on this control follows the finger (only one finger's swipe shows at a time)
                        val d = c.position - t.at
                        SwipeWash.live = SwipeWash.Live(t.wash, d.x, d.y, far)
                    }
                    if (!c.pressed && c.previousPressed && t.wash != null && SwipeWash.live?.tag == t.wash) SwipeWash.live = null
                    if (c.pressed && c.previousPressed) {
                        // Nov 22 (Tyler): a swipe cancels its own hit. The hit already sounded on touch (no added
                        // latency); the moment this finger has gone far enough to be a swipe, its hit fades out and
                        // a recorded hit is taken back
                        if (t.cancelled || !state.padFlick || t.tag?.startsWith("pad-") != true || c.uptimeMillis - t.t >= 300) continue
                        val dir = dirOf(t.at, c.position, near)
                        if (dir != null && state.swipeDoes(dir)) { t.cancelled = true; t.tag!!.substringAfterLast('-').toIntOrNull()?.let { state.cancelPadHit(it) } }
                    } else if (!c.pressed && c.previousPressed) {
                        touches.remove(c.id)
                        // only a quick swipe does its job: a slow drag is a scroll (a slow-lift swipe here opened trays
                        // under the phone test's page scrolls and hid the tabs)
                        val quick = c.uptimeMillis - t.t < 300
                        val dir = dirOf(t.at, c.position)
                        // Nov 22 (second video, Tyler: "I would just swipe up on these and they would give me my settings"): the bottom
                        // bar's and the perform row's keys always flick up; other buttons only with the Settings switch
                        if ((state.flickOn || (t.tag in com.tideclock.messmachine.DOCK_FLICK && state.sidewaysSliders())) && t.tag != null && !t.tag.startsWith("pad-") && t.tag !in com.tideclock.messmachine.RepeatSwipes.TAGS && quick && dir == "up") state.openSettingsFor(t.tag)
                        // Nov 21: a quick swipe off a pad does what HotKeys (Settings) says for that direction:
                        // up the Edit tray, down the Padiano, left Sample, right FX, out of the box
                        // MM-P165: an empty pad's own four swipes work with HotKeys off too
                        else if ((state.padFlick || state.emptyPads.isEmptyTag(t.tag)) && (t.tag?.startsWith("pad-") == true || t.tag == "synth-tile") && quick && dir != null) {
                            if (t.tag == "synth-tile") state.padSwipeAt(state.synthTilePad, dir, null)
                            else state.padSwipe(t.tag!!, dir)
                        }
                    }
                }
            }
        }
    }
}

/** MM-P16: the smallest tagged control under a point that has a swipe wash, so the wash can follow the finger. */
fun washTagAt(p: Offset): String? =
    TutHi.rects.entries.filter { it.value.contains(p) && it.value.width > 1f && SwipeWash.edges(it.key).isNotEmpty() }
        .minByOrNull { it.value.width * it.value.height }?.key

/** The smallest tagged control under a point that has settings. */
fun settingsTagAt(p: Offset, state: AppState): String? =
    TutHi.rects.entries.filter { it.value.contains(p) && it.value.width > 1f && state.settingsKind(it.key) != null }
        .minByOrNull { it.value.width * it.value.height }?.key

/** While Menu is armed: a clear layer over the page. The next tap opens what is under it; Menu again opens the last thing. */
@Composable
fun BoxScope.MenuLayer(state: AppState) {
    if (!state.menuArmed) return
    var me by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    Box(
        Modifier.fillMaxSize().onGloballyPositioned { me = it.boundsInRoot() }.tagged("menu-layer")
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val p = o + me.topLeft
                    val menu = TutHi.rects["open-padmenu"]
                    if (menu != null && menu.contains(p)) { state.menuTap(); return@detectTapGestures }
                    val tag = settingsTagAt(p, state)
                    if (tag == null || !state.openSettingsFor(tag)) { state.menuArmed = false; state.say("That has no settings. Try a pad, a strip, a fader or a perform row key.") }
                }
            },
    ) {
        Box(Modifier.align(Alignment.TopCenter).padding(top = 60.dp).sticker(C.Yellow, shadow = 4.dp).padding(horizontal = 14.dp, vertical = 8.dp)) {
            T("Tap anything for its settings", color = C.Ink, size = 14.sp)
        }
    }
}

/** The settings tray (the light layer): what you change about a control, just above the bottom bar. */
@Composable
fun SettingsTray(state: AppState, kind: String, modifier: Modifier = Modifier) {
    val dockUp = state.tab == Tab.Pads || state.tab == Tab.Console || state.tab == Tab.Synth
    val pad = kind.substringAfter(':', "").toIntOrNull() ?: state.project.sel
    // MM-P210 (Dec 23): a door tray (a hold's settings, a hold menu's keys, the Live knobs) says its own title and family
    val door = if (kind == "door") SettingsDoor.panel else null
    if (kind == "door" && door == null) { androidx.compose.runtime.SideEffect { if (state.tray == "door") state.tray = null }; return }
    val title = door?.title?.uppercase() ?: when (kind.substringBefore(':')) {
        "glide" -> "GLIDE · PAD ${pad + 1}"; "lfo" -> "LFO · PAD ${pad + 1}"; "fx" -> "FX · PAD ${pad + 1}"; "padiano" -> "PADIANO · PAD ${pad + 1}"
        "pack" -> "FANNYPACK · PAD ${pad + 1}"; "edit" -> (if (pad == com.tideclock.messmachine.engine.Project.SCRATCH) "EDIT · SCRATCH SYNTH · " else "EDIT · PAD ${pad + 1} · ") + state.lib.titleOf(state.project.kit.getOrNull(pad).orEmpty()).uppercase(); "hold" -> "HOLD"; "repeat" -> "REPEAT"; "wheel" -> "PITCH WHEEL"; "dockfilter" -> "DOCK FILTER"; else -> kind.uppercase()
    }
    // MM-P210: the title in its family's colour, the same family the key that opened it wears
    val fam = door?.family ?: trayFamily(kind)
    fun shut() { if (door != null) SettingsDoor.close(state) else state.tray = null }
    // Nov 22 (second video): Hold's settings are three things, so its tray is one short bar, no title
    if (kind == "hold") {
        Row(
            modifier.padding(start = 8.dp, end = 8.dp, bottom = if (dockUp) 100.dp else 52.dp).trayFrame()
                .padding(horizontal = 8.dp, vertical = 6.dp).tagged("tray"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HoldBar(state)
            CloseScrew({ shut() }, tag = "tray-done", small = true)
        }
        return
    }
    // MM-P33 (Dec 7): the FX sheet, the Edit tray and the Padiano settings get the pull bar: strip, half or full
    val sheet = when (kind.substringBefore(':')) { "fx" -> "fx"; "edit" -> "edit"; "padiano" -> "padiano"; else -> null }
    @Suppress("UNUSED_VARIABLE") val shv = state.sheetV
    // MM-P210: the fold tab folds any tray to its title line (the Edit tray keeps its own drawer fold)
    val trayFolded = sheet == null && state.folds.folded(com.tideclock.messmachine.Folds.TRAY)
    val size = if (sheet != null) state.sheetSize(sheet) else if (trayFolded) 0 else 1
    val halfCap = if (kind.startsWith("edit:")) 470.dp else 380.dp
    // MM-P233 (Dec 23): the tray's bottom edge sits right on the dock's top, so the dock stays whole and usable under it
    // and none of its words peek out below the tray (at a fixed 100 dp up it overlapped the keys and stopped short of
    // their word plates)
    val onDock = TabBarRoom.heightDp + TabBarRoom.dockDp
    val measured = dockUp && TabBarRoom.heightDp > 0f && TabBarRoom.dockDp > 0f && !state.cleanScreen && state.barsSide.isEmpty()
    Column(
        modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = if (measured) onDock.dp else if (dockUp) 100.dp else 52.dp).trayFrame().tagged("tray"),
    ) {
        if (sheet != null) PullBar(state, sheet, when (sheet) { "fx" -> "FX"; "edit" -> "Edit"; else -> "Padiano" })
        Column((if (size == 0) Modifier else Modifier.heightIn(max = if (sheet != null) sheetMax(state, size, halfCap) else halfCap).verticalScroll(rememberScrollState()))
            .padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(title, size = 12.sp, color = fam.color, spacing = .1.em, lines = 1, modifier = Modifier.weight(1f))
            // the strip: the sheet's name and its main control, on one line
            if (size == 0 && !trayFolded) TrayStripControl(state, kind.substringBefore(':'), pad)
            // the deep layer: the sound's own Sample sheet (its FX page and the rest)
            else if (kind.startsWith("fx:") && state.project.kit.getOrNull(pad).orEmpty().isNotEmpty()) Btn("Sample sheet", {  // Nov 24: "More" read as a stray button; say where it goes
                state.tray = null; state.overlay = Overlay.Doctor(state.project.kit[pad])
            }, small = true, tight = true, tier = Tier.Quiet, tag = "tray-more")
            if (sheet == null) FoldTab(state, com.tideclock.messmachine.Folds.TRAY, "fold-tray", accent = fam.color)
            CloseScrew({ shut() }, tag = "tray-done", modifier = Modifier.padding(start = 6.dp))
        }
        if (size > 0) Column(Modifier.padding(top = 8.dp)) {
            when (kind.substringBefore(':')) {
                "glide" -> GlideTray(state, pad)
                "lfo" -> LfoTray(state, pad)
                "fx" -> FxTray(state, pad)
                "padiano" -> PadianoSettings(state)
                "pack" -> PackTray(state, pad)
                "edit" -> EditTray(state, pad)
                "hold" -> HoldBar(state)
                "repeat" -> Column {
                    Wrap(gap = 6.dp) { RepeatControls(state, "tray-repeat") }
                    // Dec 22: what a tap and each swipe on the Repeat key does, remappable
                    RepeatKeyMap(state)
                }
                "wheel" -> Wrap(gap = 6.dp) {
                    Btn("Range ±${state.wheelRange}", { state.cycleWheelRange() }, small = true, tag = "tray-wheel-range")
                    Btn(if (state.wheelAll) "Bends every pad" else "Bends the picked pad", { state.switchWheelAll() }, small = true, tag = "tray-wheel-what")
                    Btn(if (state.wheelStay) "Stay" else "Spring", { state.switchWheelStay() }, on = state.wheelStay, small = true, tag = "tray-wheel-stay")
                    SnapKey(state.snapOn(1), "tray-wheel-snap", Modifier.heightIn(min = 36.dp), glide = state.snapGlideOn()) { state.switchSnap(1) }
                }
                "dockfilter" -> DockFilterTray(state)
                "door" -> door?.let { DoorBody(state, it) }
                else -> T("Nothing to set here yet.", size = 13.sp, color = C.Dim)
            }
        }
        }
    }
}

/** MM-P33: the one control a sheet keeps when it is pulled down to a strip. */
@Composable
private fun TrayStripControl(state: AppState, base: String, pad: Int) {
    val k = state.project.kit.getOrNull(pad).orEmpty()
    when (base) {
        "fx" -> if (k.isNotEmpty()) Btn("FX off", { state.fxSendsOff(pad); state.openPadFilter(pad) }, small = true, tight = true, tag = "strip-fx-off")
        "edit" -> if (k.isNotEmpty()) Btn("Hear it", { state.preview(k) }, small = true, tight = true, tag = "strip-edit-hear")
        "padiano" -> Btn(if (state.padianoKeys) "Keyboard" else "Squares", { state.switchPadianoKeys(!state.padianoKeys) }, small = true, tight = true, tag = "strip-padiano-keys")
        else -> {}
    }
}


