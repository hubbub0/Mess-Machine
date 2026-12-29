package com.tideclock.messmachine.ui

import androidx.compose.ui.graphics.lerp
import com.tideclock.messmachine.ui.res.Res
import com.tideclock.messmachine.ui.res.face_door
import com.tideclock.messmachine.ui.res.face_root
import com.tideclock.messmachine.ui.res.face_shed
import com.tideclock.messmachine.ui.res.face_runny
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.SWIPE_ACTIONS
import com.tideclock.messmachine.forceDir
import com.tideclock.messmachine.forceKeyOn
import com.tideclock.messmachine.setForceDir
import com.tideclock.messmachine.switchForceKey
import com.tideclock.messmachine.engine.Project
import kotlin.math.roundToInt

@Composable
fun FilesScreen(state: AppState) {
    val P = state.project
    var name by remember { mutableStateOf(P.name) }
    var sureNew by remember { mutableStateOf(false) }
    var sureDel by remember { mutableStateOf<String?>(null) }
    var sureOff by remember { mutableStateOf<String?>(null) }
    val pick = rememberPicker(false) { uris -> state.importUri(uris.first()) }
    ScrollPane(hPad = 14.dp, vPad = 0.dp) {
        // accounts: only on a build with a server (state.store is null otherwise, and the sheet is as it was)
        if (state.store != null) AccountRow(state)
        Card(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp)) {
            Column {
                T("THIS MESS", size = 12.sp, color = C.Yellow, spacing = .1.em)
                // accounts: who else has this mess open right now (only in a mess edited together; never on the pads)
                if (state.store != null) HereChips(state)
                PlateField(
                    value = name, onValueChange = { name = it.take(48) }, singleLine = true,
                    placeholder = { T("Untitled mess", color = C.Dim, weight = FontWeight.Medium) },
                    textStyle = TextStyle(color = C.Cream, fontFamily = Archivo, fontSize = 16.sp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                )
                Wrap(Modifier) {
                    Btn(if (state.fileId == null) "Save" else "Save changes", { state.saveMess(name, false) }, small = true, tag = "mess-save")
                    if (state.fileId != null) Btn("Save as new", { state.saveMess(name, true) }, small = true)
                    // MM-P209: the one delete rule (a new mess throws away what is not saved: two taps, "Sure?")
                    DangerKey("New mess", { sureNew = false; state.newMess() }, tag = "mess-new")
                }
            }
        }
        Card(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
            Column {
                T("POUR IT OUT", size = 12.sp, color = C.Yellow, spacing = .1.em)
                // MM-P245 (Dec 28): a small M4A to share with people; MM-P253: keys say what they do; MM-P246: a clip
                Wrap(Modifier.tagged("pour-chips")) {
                    val L = Project.LETTERS[P.cur]
                    Btn("Share loop $L once", { state.bounce(false, 1) }, small = true, tag = "pour-once")
                    Btn("Share loop $L ×4", { state.bounce(false, 4) }, small = true, tag = "pour-x4")
                    Btn("Share the song", { state.bounce(true, 1) }, small = true, enabled = P.songLen() > 0, tag = "pour-song")
                    if (state.exports.canClip) {
                        val art = org.jetbrains.compose.resources.imageResource(clipArt(state))
                        Btn(if (state.exports.clipProgress >= 0f) "Making the clip ${(state.exports.clipProgress * 100).toInt()}%" else "Share as a clip",
                            { state.exports.shareClip(art) }, small = true, enabled = state.exports.clipProgress < 0f, tag = "pour-clip")
                    }
                }
                // build 7 of the overhaul, MM-P245: for music software. Full-quality WAV, each sound alone, the notes as MIDI
                T("FOR MUSIC SOFTWARE", size = 10.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 10.dp))
                Wrap(Modifier.padding(top = 4.dp).tagged("daw-chips")) {
                    val L = Project.LETTERS[P.cur]
                    Btn("WAV: loop $L", { state.bounce(false, 1, wav = true) }, small = true, tag = "wav-loop")
                    Btn("WAV: the song", { state.bounce(true, 1, wav = true) }, small = true, enabled = P.songLen() > 0, tag = "wav-song")
                    Btn("Stems: loop $L", { state.shareStems(false, 1) }, small = true, tag = "stems-loop")
                    Btn("Stems: the song", { state.shareStems(true, 1) }, small = true, enabled = P.songLen() > 0, tag = "stems-song")
                    Btn("MIDI: loop $L", { state.shareMidi(false) }, small = true, tag = "midi-loop")
                    Btn("MIDI: the song", { state.shareMidi(true) }, small = true, enabled = P.songLen() > 0, tag = "midi-song")
                }
            }
        }
        // MM-P247 (Dec 28): Command Center is Tyler's own hub, so its card shows only on his sideload build
        if (state.ownerTools) {
        // Dec 27: straight into the Brotherwife station's Bucket, or a new song there
        Card(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
            Column {
                // MM-ST1: with a station key the keys upload straight into the station; the heading says which
                T(if (state.stationDirect) "SEND TO COMMAND CENTER (STRAIGHT IN)" else "SEND TO COMMAND CENTER", size = 12.sp, color = C.Yellow, spacing = .1.em)
                Wrap(Modifier.padding(top = 6.dp).tagged("station-chips")) {
                    val L = Project.LETTERS[P.cur]
                    Btn("This pad", { state.sendPack("sound") }, small = true, enabled = (P.kit.getOrNull(P.sel) ?: "").isNotEmpty(), tag = "station-sound")
                    Btn("Loop $L", { state.sendPack("loop") }, small = true, tag = "station-loop")
                    Btn("The whole kit", { state.sendPack("kit") }, small = true, enabled = P.kit.any { it.isNotEmpty() }, tag = "station-kit")
                    Btn("Loop $L in stems", { state.sendPack("stems") }, small = true, tag = "station-stems")
                    Btn("The song in stems", { state.sendPack("song") }, small = true, enabled = P.songLen() > 0, tag = "station-song")
                }
                T("FROM COMMAND CENTER", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(top = 10.dp))
                // MM-ST1 (Dec 27): beside it, the key that lets the keys above send straight in (Android only); one row of
                // chips, so the Messes sheet keeps its 12 controls
                Wrap(Modifier.padding(top = 6.dp).tagged("station-from-chips")) {
                    Btn("Paste its link", { state.pasteStation() }, small = true, tag = "station-paste")
                    if (state.canSendToStation) {
                        if (state.stationKey.isEmpty()) Btn("Paste its key", { state.pasteStationKey() }, small = true, tag = "station-key-paste")
                        else Btn("Remove its key", { state.forgetStationKey() }, small = true, tag = "station-key-forget")
                    }
                }
            }
        }
        }
        Card(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
            Column {
                T("SITE AND PHONE", size = 12.sp, color = C.Yellow, spacing = .1.em)
                androidx.compose.foundation.layout.Spacer(Modifier.size(1.dp, 6.dp))
                // MM-P244 (Dec 28): Share this mess carries its own sounds; MM-P255: Save everything and Open a backup
                Wrap(Modifier.tagged("site-chips")) {
                    Btn("Open a mess or a pack", { pick(arrayOf("application/json", "text/plain", "application/zip", "application/octet-stream", "audio/*")) }, small = true, tag = "mess-open")
                    Btn("Share this mess", { state.shareMess() }, small = true, tag = "mess-share")
                    Btn("Save everything", { state.saveEverything() }, small = true, tag = "backup-save")
                    Btn("Open a backup", { pick(arrayOf("application/zip", "application/octet-stream")) }, small = true, tag = "backup-open")
                }
            }
        }
        Heading("Lab logbook", size = 16.sp, modifier = Modifier.padding(bottom = 8.dp))
        if (state.files.isEmpty()) T("Nothing saved yet. Name the mess and hit Save.", size = 13.sp, color = C.Dim, weight = FontWeight.Medium)
        for (f in state.files) {
            Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), color = if (f.id == state.fileId) C.Card2 else C.Card) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MessPicture(f, Modifier.padding(end = 10.dp))
                        T(f.name, size = 16.sp, lines = 1, modifier = Modifier.weight(1f))
                    }
                    T(
                        "${f.bpm} BPM · ${f.pads} pads · ${f.loops} loop${if (f.loops == 1) "" else "s"}" + (if (f.songBars > 0) " · ${f.songBars} bar song" else "") +
                            (if (f.at.length >= 10) " · ${f.at.substring(0, 10)}" else ""),
                        size = 12.sp, color = C.Dim, weight = FontWeight.Medium,
                    )
                    if (state.store != null) CloudMark(state, f)
                    val rowButtons: @Composable () -> Unit = {
                        Btn("Open", { state.openMess(f.id) }, small = true)
                        DangerKey("Toss", { sureDel = null; state.deleteMess(f.id) }, tag = "mess-toss-${f.id}")
                    }
                    if (state.store == null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { rowButtons() }
                    else Wrap(Modifier.padding(top = 8.dp)) {
                        rowButtons()
                        CloudRowButton(state, f, sureOff == f.id) { sureOff = if (it) f.id else null }
                    }
                }
            }
        }
        if (state.store != null) OnlineOnly(state)
        T(" ", size = 30.sp)
    }
}

/** A saved mess's little picture: its pads (left) and its first loop's steps (right). */
@Composable
fun MessPicture(f: com.tideclock.messmachine.MessFile, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(width = 92.dp, height = 40.dp).tagged("mess-pic-${f.id}")) {
        val cell = size.height / 4
        for (k in 0 until 16) {
            val c = f.colors.getOrNull(k) ?: 0
            val x = (k % 4) * cell
            val y = (k / 4) * cell
            drawRect(if (c == 0) C.Card2 else padColor(androidx.compose.ui.graphics.Color(c)), topLeft = androidx.compose.ui.geometry.Offset(x + 1f, y + 1f), size = androidx.compose.ui.geometry.Size(cell - 2f, cell - 2f))
        }
        val gx = 4 * cell + 6f
        val gw = size.width - gx
        val rows = maxOf(1, f.grid.size)
        val sw = gw / 16
        val sh = size.height / rows
        drawRect(C.Black, topLeft = androidx.compose.ui.geometry.Offset(gx, 0f), size = androidx.compose.ui.geometry.Size(gw, size.height))
        f.grid.forEachIndexed { r, line ->
            for (j in line.indices) if (line[j] == '1') drawRect(C.Yellow, topLeft = androidx.compose.ui.geometry.Offset(gx + j * sw + .5f, r * sh + .5f), size = androidx.compose.ui.geometry.Size(maxOf(1f, sw - 1f), maxOf(1f, sh - 1f)))
        }
    }
}

/**
 * ⚙ Settings: how the app looks and plays (split from the Messes sheet, which keeps files only).
 * Nov 24 (Tyler's video: "way too much empty space", "these can be converted into the switch mode"): two groups, Look
 * and Playing, side by side when the screen is wide; every on/off is a switch on one short line; Build sits in the header.
 */
@Composable
fun SettingsScreen(state: AppState) {
    // Nov 23 (Tyler: "tapping Click isn't working most of the time"): the live settings are not Compose state; reading
    // liveV makes this redraw when one changes (Click toggled, but its key only showed it on the next redraw)
    @Suppress("UNUSED_VARIABLE") val lvBump = state.liveV
    val wide = screenWidthDp() >= 560
    ScrollPane(hPad = 14.dp, vPad = 0.dp) {
        // update from inside the app (Tyler, Nov 17), as one line
        Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                T("BUILD ${state.updater.current}", size = 12.sp, color = C.Yellow, spacing = .1.em)
                if (state.updater.status.isNotEmpty()) Note(state.updater.status)
            }
            // MM-P72A: the Google Play build is updated by Play, so there is nothing to check here
            if (!state.updater.selfUpdates) Note("Updates come from Google Play.")
            else if (state.updater.ready) Btn("Update to build ${state.updater.latest}", { state.installUpdate() }, small = true, enabled = !state.updater.busy, tag = "update-go")
            else Btn("Check for updates", { state.updater.check(false) }, small = true, enabled = !state.updater.busy, tag = "update-check")
        }
        // MM-P78 (Dec 13, Tyler: a switch, Full mode available whenever): Full has everything open; Hunt is the game
        SetGroup("MODE") {
            PickSlider(listOf("Full" to null, "aRPGio" to null), if (state.huntMode) 1 else 0, { state.switchMode(it == 1) }, tags = listOf("set-mode-full", "set-mode-hunt"), tag = "set-mode", icons = false)
            // MM-P66 (Tyler's go, Dec 13): every level open in one tap; MM-P67: Kids mode, one screen for small hands
            if (!state.huntMode) {
                SwitchLine("Everything on", state.learnLevel >= com.tideclock.messmachine.Levels.TOP, { state.switchEverything(state.learnLevel < com.tideclock.messmachine.Levels.TOP) }, "set-everything")
                SwitchLine("Kids mode", state.kidsMode, { state.switchKids(true) }, "set-kids")
            }
            // what the two modes mean is in the FAQ (set-mode*): Settings carries no explanation sentences
        }
        if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { LookSettings(state) }
            Column(Modifier.weight(1f)) { PlaySettings(state); HotkeySettings(state) }
        } else { LookSettings(state); PlaySettings(state); HotkeySettings(state) }
        T(" ", size = 30.sp)
    }
}

/** One group of settings: a heading and its lines, in a box only as tall as they are. */
@Composable
fun SetGroup(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Column {
            T(title, size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(bottom = 2.dp))
            content()
        }
    }
}

/** A small label over a row of choices inside a group. */
@Composable
fun SetLabel(text: String) = T(text, size = 11.sp, color = C.Dim, spacing = .1.em, lines = 1, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))

/** An on/off setting as one line: its name, and a switch. The whole line is the switch. */
@Composable
fun SwitchLine(label: String, on: Boolean, onToggle: () -> Unit, tag: String) {
    Row(
        // MM-P229 (Dec 23): every Settings row is 48 dp tall
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onToggle() }.tagged(tag)
            .semantics { role = androidx.compose.ui.semantics.Role.Switch; stateDescription = if (on) "on" else "off" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(label, size = 14.sp, color = C.Cream, modifier = Modifier.weight(1f))
        // MM-DS4 (Dec 28): a switch is a latch key with the lamp every picked key has (it was a phone-settings pill);
        // Classic keeps its pill, lit yellow
        if (UiLook.panel) Box(
            Modifier.size(width = 54.dp, height = 28.dp + UiLook.lip).offset(y = if (on) 1.5.dp else 0.dp)
                .bakelite(on, Hw.Amber, pressed = on, lamped = true, stitches = false),
            contentAlignment = Alignment.Center,
        ) {
            T(if (on) "ON" else "OFF", size = 10.sp, lines = 1, family = Block, weight = FontWeight.Black, spacing = .04.em,
                color = if (on) lerp(Hw.Engrave, Hw.Amber, .45f) else Hw.Engrave.copy(alpha = .6f), modifier = Modifier.padding(bottom = UiLook.lip))
        } else Box(Modifier.size(width = 44.dp, height = 24.dp).background(if (on) C.Yellow else C.Well, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .border(2.dp, if (on) C.Yellow else C.Dim, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(3.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(18.dp).background(if (on) C.Ink else C.Dim, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

@Composable
fun LookSettings(state: AppState) {
    SetGroup("LOOK") {
        // MM-P62 (Dec 9): View size is one slider, 50% to 120% in steps of 5; it takes effect when the finger lifts, so
        // the page does not jump under the finger
        var zoom by remember(state.uiScale) { mutableStateOf(state.uiScale) }
        Box(Modifier.tagged("zoom-chips")) {
            SliderRow("View size", zoom, .5f..1.2f, { "${(kotlin.math.round(it * 20f) * 5).toInt()}%" }, { zoom = it }, { state.setViewSize(kotlin.math.round(zoom * 20f) / 20f) })
        }
        // MM-P63 (Dec 9): Small, Medium (shrinks to fit what is open under the pads, as Fit did) and Big
        SetLabel("PAD SIZE")
        PickSlider(listOf("Small" to null, "Medium" to null, "Big" to null), listOf("small", "medium", "big").indexOf(state.padSize).coerceAtLeast(1),
            { state.pickPadSize(listOf("small", "medium", "big")[it]) }, tags = listOf("padsize-small", "padsize-medium", "padsize-big"), tag = "padsize-chips")
        // MM-P203 (Dec 23, Tyler: "approved as a setting"): Medium pads grow into the free room; off keeps them square
        SwitchLine("Pads grow into free room (Medium)", state.padFill.on, { state.padFill.switch() }, "set-padfill")
        // MM-P64: skins and the button looks open at Moth
        val skins = state.opens(com.tideclock.messmachine.Feat.SKINS)
        // build 5 of the overhaul: colour skins. The Look below is the button skin; any skin goes with any Look
        if (skins) {
        SetLabel("SKIN")
        // MM-P209 (Dec 23): pick-one groups are sliders
        PickRow(Skins.all.map { k -> Triple(k.name, "skin-${k.id}") { state.pickSkin(k.id) } }, Skins.all.indexOfFirst { it.id == state.skin }, tag = "skin-chips")
        // the looks: Panel (the hardware keys) or Classic (Dec 7: the two Pro looks are gone)
        SetLabel("BUTTONS")
        // MM-DS1 (Dec 28): Panel is the dark key with a family stripe; Filled keeps the colour-filled caps (Nov 22)
        PickRow(listOf(Triple("Panel", "look-panel") { state.pickLook("panel"); state.pickKeyFill(false) },
            Triple("Filled", "look-filled") { state.pickLook("panel"); state.pickKeyFill(true) },
            Triple("Classic", "look-classic") { state.pickLook("classic") }),
            if (state.look == "classic") 2 else if (state.keyFill) 1 else 0, tag = "look-chips")
        }
        if (state.look != "classic") SwitchLine("Words under icons", state.proWords, { state.switchProWords() }, "look-words")
        if (state.look == "panel") SwitchLine("Tabs in a slot (off: keys)", state.tabSlot, { state.switchTabSlot() }, "look-tabslot")
        if (state.look == "panel" && state.proWords) SwitchLine("Words on plates (off: stamped)", state.wordPlate, { state.switchWordPlate() }, "look-wordplate")
        // Nov 21: a quarter bigger everywhere, for playing at 70 to 80 percent view size
        SwitchLine("Large keys", state.largeKeys, { state.switchLargeKeys(!state.largeKeys) }, "look-large")
        // build 107: where things live. New is the default; Classic puts back build 104's Menu, FX and side dock
        // MM-P64: layouts and My Desk open at Moth
        if (state.opens(com.tideclock.messmachine.Feat.LAYOUTS)) {
        SetLabel("LAYOUT")
        PickRow(listOf(Triple("New", "layout-new") { state.pickLayout("new") }, Triple("Row on the side", "layout-side") { state.pickLayout("side") },
            Triple("Classic", "layout-classic") { state.pickLayout("classic") }), listOf("new", "side", "classic").indexOf(state.layout), tag = "layout-chips")
        // My Desk is a way of seeing the machine, so it lives here (Tyler, Nov 18): the Play tab shows the pads or your desk
        SetLabel("PADS TAB SHOWS")
        run {
            val desk = state.playView == com.tideclock.messmachine.Tab.Console
            // MM-P143: the Face is a third surface for the Play tab
            val face = !desk && state.face.saved
            PickRow(listOf(Triple("Pads", "layout-pads") { state.face.pick(false); state.pickPlayLayout(false) },
                Triple("My Desk", "layout-desk") { state.face.pick(false); state.pickPlayLayout(true) },
                Triple("Face", "layout-face") { state.face.pick(true); state.pickPlayLayout(false) }),
                if (desk) 1 else if (face) 2 else 0, tag = "playlayout-chips")
        }
        }
    }
}

@Composable
fun PlaySettings(state: AppState) {
    // Android 13 and up ask before an app shows notifications; without it the music still plays, the Stop notification just stays hidden
    val notif = rememberAsk(Perm.NOTIFICATIONS) { }
    SetGroup("PLAYING") {
        SwitchLine("Keep playing when I leave", state.bgPlay, {
            val on = !state.bgPlay
            state.switchBgPlay(on)
            if (on && !notif.granted) notif.ask()
        }, "set-bgplay")
        SwitchLine("Pad buzz", state.buzz, { state.switchBuzz(!state.buzz) }, "set-buzz")
        // MM-P76 (Dec 13): the picked pad's Sound Card under the pads on Play
        // MM-P141 (Dec 19): the visual click on the picked pad
        SwitchLine("Visual click: the picked pad flashes on the beat", state.beat.visual, { state.beat.switchVisual() }, "set-visualclick")
        // MM-P129 (Dec 19): hidden with the shelf until the cards are redrawn
        if (CARD_SHELF_SHOWN) SwitchLine("Sound card under the pads", state.cardShelf, { state.switchCardShelf(!state.cardShelf) }, "set-card-shelf")
        // Nov 18: the finer time grid lets live hits record exactly where they were played
        SwitchLine("Record exactly where I hit (off: snap to 16ths)", state.live.recExact, { state.switchRecExact() }, "set-recexact")
        // Nov 24 (Tyler's video): trim the quiet off both ends of a new recording
        SwitchLine("Auto trim new recordings", state.autoTrim, { state.switchAutoTrim(!state.autoTrim) }, "set-autotrim")
        // MM-P105 (Dec 16): the app's own sound out of mic takes, after the take and (some phones) while it records
        // MM-P111 (Dec 16): Unplay only where the engine plays here (not the web's worker, which keeps no copy yet)
        if (!state.engine.relayed) SwitchLine("Clean: take the app's own sound out of mic takes", state.unplay, { state.switchUnplay(!state.unplay) }, "set-unplay")
        SwitchLine("Ignore the speaker while recording (experimental: phone echo cancel, can sound thinner)", state.ignoreSpeaker, { state.switchIgnoreSpeaker(!state.ignoreSpeaker) }, "set-ignore-speaker")
        // MM-P176 (Dec 22): Force into key, for this mess; with it on, which way a note outside the key goes
        SwitchLine("Force into key: no notes outside the key", state.forceKeyOn(), { state.switchForceKey() }, "set-forcekey")
        if (state.forceKeyOn()) {
            SetLabel("A NOTE OUTSIDE THE KEY GOES")
            val dirs = listOf(com.tideclock.messmachine.engine.Snap.DIR_NEAREST, com.tideclock.messmachine.engine.Snap.DIR_UP, com.tideclock.messmachine.engine.Snap.DIR_DOWN)
            PickSlider(listOf("Nearest" to null, "Up" to null, "Down" to null), dirs.indexOf(state.forceDir()).coerceAtLeast(0), { state.setForceDir(dirs[it]) },
                tags = listOf("set-forcedir-nearest", "set-forcedir-up", "set-forcedir-down"), tag = "set-forcedir", icons = false)
        }
        // Nov 26 (Tyler): every new sound on a pad re-pitched (one note to C, a key into the mess's key), key ones following the key
        SwitchLine("Auto-pitch new sounds", state.autoPitch, { state.switchAutoPitch(!state.autoPitch) }, "set-autopitch")
        // Nov 18 / 21: a quick flick up off a button opens its settings
        SwitchLine("Flick up off a button for its settings", state.flickOn, { state.switchFlick() }, "set-flick")
        // Dec 9 (MM-P53): what one tap on Undo takes back. The swipes stay the same whatever is picked
        SetLabel("A TAP ON UNDO TAKES BACK")
        Wrap(Modifier.tagged("undotap-chips"), gap = 6.dp) {
            for ((v, n) in listOf("change" to "Last change", "bar" to "Last bar", "loop" to "Last loop pass", "session" to "Since Play")) {
                Btn(n, { state.pickUndoTap(v) }, on = state.undoTap == v, small = true, tight = true, tag = "undotap-$v")
            }
        }
    }
    SetGroup("SOUND AND SPEED") {
        // MM-P61 (Dec 9): What the FAQ speaks the lessons and the Speed guide; this mutes him
        SwitchLine("What the FAQ talks in lessons", state.voiceOn, { state.switchVoice() }, "set-voice")
        // MM-P56 (Dec 9): Latency moved here from the notes menu: today's number, and Test for the full check
        val lagNow by androidx.compose.runtime.produceState(state.audio.outputMs) { while (true) { value = state.audio.outputMs; if (UiFlags.testing) break; kotlinx.coroutines.delay(1000) } }
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).tagged("set-latency"), verticalAlignment = Alignment.CenterVertically) {
            T("Latency" + if (lagNow >= 0) ": ${lagNow.toInt()} ms out" else "", size = 14.sp, color = C.Cream, modifier = Modifier.weight(1f))
            Btn("Test", { state.overlay = com.tideclock.messmachine.Overlay.AudioCheck }, small = true, tight = true, tag = "audio-check")
        }
        RecTrimRow(state)  // MM-P201: Tap along's result as the Rec trim
        // MM-P247 (Dec 28): the engineering switches show only on Tyler's own sideload build
        if (state.ownerTools) {
        // Nov 21 (lag): the screen at 60 a second leaves more time for the sound
        SwitchLine("Smooth screen (off: 60 a second, more time for sound)", state.smoothScreen, { state.switchSmoothScreen(!state.smoothScreen) }, "set-smooth")
        SwitchLine("Steady buffer (off: tight, lower latency)", state.steadyBuffer, { state.switchSteadyBuffer(!state.steadyBuffer) }, "set-buffer")
        // Nov 21 (L4): AAudio is Android's fast path; the older one is there for a phone where it misbehaves
        SwitchLine("Fast sound path, AAudio (now: ${state.audio.path})", state.aaudio, { state.switchAAudio(!state.aaudio) }, "set-aaudio")
        // MM-P218 (Dec 23): the old reverb back, for an A/B until Tyler picks one
        SwitchLine("Old reverb (as it was before Dec 23)", state.engineFx.oldReverb, { state.engineFx.switchOldReverb(!state.engineFx.oldReverb) }, "set-oldverb")
        }
        // MM-P225 (Dec 23): off by default; on, the live mic goes through the master throws and Squash too
        SwitchLine("Throws reach my voice (live mic through the master throws)", state.engineFx.throwsReachVoice, { state.engineFx.switchThrowsReachVoice(!state.engineFx.throwsReachVoice) }, "set-throwsvoice")
        SetLabel("BEAT GLOW")
        // MM-DS5 (Dec 28): a pick-one group is the one selector bank
        PickOne(listOf(0 to "Off", 1 to "Soft", 2 to "Full"), state.pulseLevel, { "set-pulse-$it" }, tag = "glow-chips") { state.setPulse(it) }
    }
}

/** Nov 21 video: HotKeys, what a quick swipe off a pad does in each direction. */
@Composable
fun HotkeySettings(state: AppState) {
    SetGroup("HOTKEYS", Modifier.tagged("hotkeys")) {
        SwitchLine("Pad swipes", state.padFlick, { state.switchPadFlick() }, "set-padflick")
        for ((dir, word) in listOf("up" to "Up", "down" to "Down", "left" to "Left", "right" to "Right")) {
            val now = SWIPE_ACTIONS.firstOrNull { it.first == state.swipe[dir] }?.second ?: "Nothing"
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                T(word.uppercase(), size = 12.sp, spacing = .08.em, color = if (state.padFlick) C.Cream else C.Dim, modifier = Modifier.width(64.dp))
                Select(now, SWIPE_ACTIONS, { state.setSwipe(dir, it) }, tag = "swipe-$dir")
            }
        }
    }
}

/**
 * Tempo + feel as a drop-down under the tempo readout (Nov 24, Tyler's video: "unnecessary to load out into its own
 * whole screen"). The page stays in view; a tap outside or the screw puts it away.
 */
@Composable
fun TempoDrop(state: AppState) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.overlay = null } }) {
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 60.dp, start = 8.dp, end = 8.dp).widthIn(max = 420.dp).fillMaxWidth()
                .heightIn(max = 400.dp).trayFrame().pointerInput(Unit) { detectTapGestures { } }.tagged("sheet").padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("TEMPO + FEEL", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.weight(1f))
                // MM-P50: 8 + 12 dp of padding here; nudged out to sit 14 dp in from the edge like every sheet's X
                CloseScrew({ state.overlay = null }, tag = "done", small = true, modifier = Modifier.offset(x = 6.dp))
            }
            TempoScreen(state)
        }
    }
}

@Composable
fun TempoScreen(state: AppState) {
    val P = state.project
    var bpm by remember { mutableStateOf(P.bpm.toFloat()) }
    var swing by remember { mutableStateOf(P.swing.toFloat()) }
    @Suppress("UNUSED_VARIABLE") val lv = state.liveV
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("−", { state.setBpm(P.bpm - 1); bpm = state.project.bpm.toFloat() })
            // MM-P46 (Dec 9): smaller, so the sheet covers less of the pads
            T("${state.project.bpm}", size = 32.sp, family = Lcd)
            T("BPM", size = 14.sp, color = C.Dim)
            Btn("+", { state.setBpm(P.bpm + 1); bpm = state.project.bpm.toFloat() })
            Btn("Tap", { state.tapTempo(); bpm = state.project.bpm.toFloat() })
        }
        // the tempo follows the slider as it moves; letting go makes it one undo step
        SliderRow("Tempo", bpm, 60f..180f, { "${it.roundToInt()} BPM" },
            { bpm = it; val v = it.roundToInt().coerceIn(60, 180); if (v != state.project.bpm) state.edit(commit = false) { this.bpm = v } },
            { state.setBpm(bpm.roundToInt()) })
        SliderRow("Swing", swing, 0f..100f, { "${it.roundToInt()}%" }, { swing = it }, { state.edit { this.swing = swing.roundToInt() } })
        // the last build of the overhaul: the master bus, the last thing every sound goes through
        var squash by remember { mutableStateOf(P.squash.toFloat()) }
        var level by remember { mutableStateOf(P.level.toFloat()) }
        T("THE MASTER BUS", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(top = 4.dp).tagged("master-bus"))
        SliderRow("Squash", squash, 0f..1f, { v -> when { v < .05f -> "off"; v < .35f -> "light"; v < .65f -> "medium"; v < .85f -> "pressed"; else -> "flattened" } },
            { squash = it; state.setMaster(squash = it.toDouble(), commit = false) }, { state.setMaster(squash = squash.toDouble()) })
        SliderRow("Level", level, 0f..1.6f, { "${(it * 100).roundToInt()}%" },
            { level = it; state.setMaster(level = it.toDouble(), commit = false) }, { state.setMaster(level = level.toDouble()) })
        // MM-P46 (Dec 9): As it was is gone (it only reset Squash and Level, and read as a bypass)
        Wrap(gap = 6.dp) {
            Btn("Click", { state.switchClick() }, on = state.live.click, small = true, tight = true, icon = "Click", tag = "tempo-click")
            Btn(if (state.countInBars == 0) "Count-in: off" else "Count-in: ${state.countInBars} bar${if (state.countInBars > 1) "s" else ""}", { state.cycleCountIn() }, small = true, tight = true, on = state.countInBars > 0, icon = "Count in", tag = "tempo-countin")
            Btn("Hear steps on tap", { state.switchPlayOnTap(!state.playOnTap) }, on = state.playOnTap, small = true)
        }
    }
}

/** MM-P246: the clip's drawing: the Face skin in use when it is one of Tyler's drawings, else the runny one. */
private fun clipArt(state: AppState): org.jetbrains.compose.resources.DrawableResource = when (state.project.face.skin) {
    "door" -> Res.drawable.face_door
    "root" -> Res.drawable.face_root
    "shed" -> Res.drawable.face_shed
    else -> Res.drawable.face_runny
}
