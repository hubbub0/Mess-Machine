package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * MM-P140 (Dec 18, Tyler: "rather than having these kind of buried in here... I'd like for there to be a live
 * section... between here and the jar"): the Live tab. Three parts, picked at the top: the live pool (record bars of
 * yourself along with the loop, through your effects, with a big click and the count-in), the Pedal Station and Vox.
 */
@Composable
fun LiveScreen(state: AppState) {
    val room = state.liveRoom
    Column(Modifier.fillMaxSize().tagged("live")) {
        // MM-P160: one Rec strip above the three parts (it records into the part showing)
        RecStrip(state)
        // MM-P164 (Dec 20): the Pedal Station and Vox fold (the Rec strip above always shows); the tab ends the row that
        // picks the part, so it stays in one place folded or open
        val sheet = when (room.view) { "pedals" -> com.tideclock.messmachine.Folds.PEDALS; "vox" -> com.tideclock.messmachine.Folds.VOX; else -> null }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PickSlider(
                listOf("Pool" to "Live", "Pedals" to "Pedal station", "Vox" to "Vox"),
                com.tideclock.messmachine.LiveRoom.VIEWS.indexOf(room.view).coerceAtLeast(0),
                { room.openView(com.tideclock.messmachine.LiveRoom.VIEWS[it]) },
                Modifier.weight(1f),
                tags = listOf("live-view-pool", "live-view-pedals", "live-view-vox"), tag = "live-views",
            )
            if (sheet != null) FoldTab(state, sheet, "fold-${room.view}", accent = if (sheet == com.tideclock.messmachine.Folds.VOX) C.Pink else C.Riot)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val folded = sheet != null && state.folds.folded(sheet)
            when {
                room.view == "pool" -> PoolView(state)
                folded -> FoldedStation(state, room.view)
                room.view == "vox" -> VoxScreen(state)
                else -> PedalsScreen(state)
            }
            // MM-P213 (Dec 23): a pedal's or an organ's knobs open in a tray at the bottom, in view (they used to open under
            // the whole board, off screen)
            if (!folded) StationTray(state, room.view, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** MM-P213: how much room the knobs tray takes, so the page under it can scroll its last row clear of it. */
internal val TRAY_ROOM = 230.dp

/**
 * MM-P213: the open pedal's or organ's knobs, in a tray along the bottom of the Live tab (the settings tray's frame:
 * title, On, the close screw, the sliders). The screw under a pedal or by an organ's name, or a hold on it, opens it;
 * the screw again or the close screw puts it away.
 */
@Composable
fun StationTray(state: AppState, which: String, modifier: Modifier = Modifier) {
    val pedal = if (which == "pedals") state.pedalOpen?.let { com.tideclock.messmachine.engine.Pedals.pedal(it) } else null
    val organ = if (which == "vox") state.voxOpen?.let { com.tideclock.messmachine.engine.Vox.organ(it) } else null
    if (pedal == null && organ == null) return
    // Fix list E16 (Dec 23 review, correctness 11): one tray at a time: the knobs opening close the settings tray
    // (and AppState.openTray closes the knobs)
    androidx.compose.runtime.LaunchedEffect(pedal?.id, organ?.id) { if (state.tray == "door") SettingsDoor.close(state) else if (state.tray != null) state.tray = null }
    Column(
        modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp).trayFrame().tagged("station-tray")
            .heightIn(max = 300.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (pedal != null) PedalKnobsBody(state, pedal) else if (organ != null) VoxKnobsBody(state, organ)
    }
}

/**
 * MM-P212 (Dec 23): the Live key and the line under the Rec strip on all three parts: a compact Live key (tap: Hear me live
 * on or off; when it cannot go on, it says why and opens the delay test in the Pool), a level meter with the input lamp,
 * what live play runs (MM-P193: "Live: Pedals (Verb, Chorus)") and four beat lamps.
 */
@Composable
fun LiveKeyRow(state: AppState) {
    val v = state.vocal
    val room = state.liveRoom
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).tagged("live-key-row"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Btn("Live", {
            if (v.liveOn) v.switchLive(false)
            else {
                val why = v.liveBlockedWhy()
                if (why != null) {
                    state.say(why)
                    // the delay test lives in the Pool: take you there with it open
                    if (v.liveCan && room.view != "pool") room.openView("pool")
                    room.liveFoldOpen = true; room.liveFoldShut = false
                } else v.switchLive(true)
            }
        }, on = v.liveOn, onColor = C.Riot, icon = "Live", small = true, tight = true, tag = "live-key", modifier = Modifier.width(76.dp))
        Column(Modifier.weight(1f)) {
            T((if (v.liveOn) "Live: " else "Live off: ") + room.liveChainName() + if (v.testMs >= 0f) " · ${v.testMs.toInt()} ms" else "",
                size = 11.sp, color = if (v.liveOn) C.Cream else C.Dim, weight = FontWeight.Medium, lines = 2, modifier = Modifier.tagged("live-chain-name"))
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                LevelBar(if (v.liveOn) v.liveLevel else 0f, Modifier.weight(1f).height(7.dp).tagged("live-key-meter"))
                InputLamp(v.liveOn && v.inClip, Modifier.size(9.dp).tagged("live-key-clip"))
            }
        }
        BeatLamps(state, Modifier.width(64.dp).height(18.dp))
    }
}

/** A plain level bar: green, red near the top. */
@Composable
fun LevelBar(level: Float, modifier: Modifier) {
    Canvas(modifier) {
        drawRoundRect(Color(0x33F3EAD6), size = size, cornerRadius = CornerRadius(3f))
        drawRoundRect(if (level > .85f) Color(0xFFE2493B) else Color(0xFF7BC74D), size = Size(size.width * level.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(3f))
    }
}

/** MM-P214: the input lamp: dark, red while the mic (after the Mic level) reaches full scale. */
@Composable
fun InputLamp(lit: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2
        if (lit) drawCircle(Color(0xFFFF3A2A).copy(alpha = .45f), r * 1.6f)
        drawCircle(Color.Black, r)
        drawCircle(if (lit) Color(0xFFFF4A3A) else Color(0xFF3A1210), r * .72f)
    }
}

/**
 * MM-P212: four small beat lamps (beat one red), lit with the loop; the pool's own big click is BigClick. During a count-in
 * or while the pool waits for the loop's top they count the beats down.
 */
@Composable
fun BeatLamps(state: AppState, modifier: Modifier = Modifier) {
    val step = state.heardStep
    val playing = state.playing
    val count = state.countNow
    val beat = if (playing && step >= 0 && count == 0) step % 16 / 4 else -1
    Canvas(modifier.tagged("beat-lamps").semantics { contentDescription = if (beat >= 0) "Beat ${beat + 1}" else "Stopped" }) {
        val n = 4
        val gap = size.width / n
        val r = minOf(gap * .36f, size.height * .42f)
        for (i in 0 until n) {
            val c = Offset(gap * i + gap / 2, size.height / 2)
            val col = if (i == 0) C.Riot else C.Yellow
            val lit = i == beat
            if (lit) drawCircle(col.copy(alpha = .35f), r * 1.5f, c)
            drawCircle(Color.Black, r + 1.5f, c)
            drawCircle(if (lit) col else androidx.compose.ui.graphics.lerp(col, Color.Black, if (playing) .78f else .6f), r, c)
        }
    }
}

/** MM-P212: the Live tab key on the bottom bar glows red while the mic is live, on every page. */
fun Modifier.liveGlow(state: AppState, t: com.tideclock.messmachine.Tab): Modifier =
    if (t != com.tideclock.messmachine.Tab.Live || !state.vocal.liveOn) this
    else this.drawBehind {
        val g = 4.dp.toPx()
        drawRoundRect(Color(0xFFE2493B).copy(alpha = .35f), Offset(-g, -g), Size(size.width + g * 2, size.height + g * 2), CornerRadius(10.dp.toPx()))
        drawRoundRect(Color(0xFFE2493B), Offset(-1f, -1f), Size(size.width + 2f, size.height + 2f), CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx()))
    }

/**
 * MM-P164: a folded station, one slim line under the part picker. The Pedal Station keeps its tuner (the note it hears and
 * the key that stomps it); Vox keeps the Throat's Shift (an octave down, off, an octave up). The Rec strip stays above.
 */
@Composable
private fun FoldedStation(state: AppState, which: String) {
    val room = state.liveRoom
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).tagged("folded-$which")) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (which == "vox") {
                val on = state.voxOn.size
                T("VOX · " + (if (on == 0) "all off" else "$on on"), size = 12.sp, color = C.Pink, spacing = .06.em, lines = 1, modifier = Modifier.weight(1f))
                val sh = com.tideclock.messmachine.engine.Vox.shiftSemis(state.voxKnob("throat", 2))
                Btn(when (sh) { -12 -> "Shift: down"; 12 -> "Shift: up"; else -> "Shift: off" }, {
                    // steps down, off, up and round again; Shift needs the Throat on to be heard, so it switches the Throat on
                    val next = when (sh) { 0 -> .99f; 12 -> .01f; else -> .5f }
                    state.setVoxKnob("throat", 2, next)
                    if (next != .5f && "throat" !in state.voxOn) state.voxSwitch("throat")
                    room.touched("vox")
                }, on = sh != 0, onColor = C.Pink, small = true, icon = if (sh < 0) "Octave down" else "Octave up", tag = "folded-vox-shift")
            } else {
                val tunerOn = "tuner" in state.pedalOn
                val note = room.tunerNote
                val on = state.pedalOn.count { it != "tuner" }
                T("PEDALS · " + (if (on == 0) "all off" else "$on on"), size = 12.sp, color = C.Riot, spacing = .06.em, lines = 1, modifier = Modifier.weight(1f))
                if (tunerOn) T(if (note < 0) "-" else com.tideclock.messmachine.engine.TunerHold.name(note) +
                    (if (room.tunerSounding) " " + (if (room.tunerCents > 0) "+" else "") + room.tunerCents.toInt() else ""),
                    size = 16.sp, color = C.Cream, family = Lcd, lines = 1, modifier = Modifier.tagged("folded-tuner-note"))
                Btn("Tuner", { state.stomp("tuner"); room.touched("pedals") }, on = tunerOn, onColor = Color(C.skin.sky), small = true, icon = "Tuning fork", tag = "folded-pedals-tuner")
            }
        }
    }
}

/**
 * Redraws every frame while [active] (a playhead, a level meter), and not at all otherwise. [more] is asked every
 * frame and ends the loop on its own (a take that has played to its end), so the redraw never outlives what it
 * draws, even before the app's tick has noticed (build 396: the take strip redrew forever without it).
 */
@Composable
fun frameTick(active: Boolean, more: () -> Boolean = { true }): Long {
    var t by remember { mutableLongStateOf(0L) }
    val keepOn by androidx.compose.runtime.rememberUpdatedState(more)
    LaunchedEffect(active) { while (active && keepOn()) withFrameNanos { t = it } }
    return t
}

/* ---------------- MM-P160: the one Rec strip ---------------- */

/**
 * MM-P160 (Dec 19 critical review: "Rec, Clean (Unplay), Count and Dry room are repeated on Pool, Pedals and Vox"):
 * one strip above the three parts. Rec records into the part showing (the pool's bars, or a take kept in the Pedal
 * Station or Vox); Clean (Unplay) and Dry room are switches for the next takes, and also make the station's kept take
 * again from its untouched copy; Count is the count-in, the same as Play's.
 */
@Composable
fun RecStrip(state: AppState) {
    val room = state.liveRoom
    val which = room.view
    val recording = if (which == "pool") room.want == "pool" && state.micOn else room.want == which && (state.micOn || state.beat.counting)
    // Dec 19 review: at 360 dp each key is about 75 dp, so the words are short ("Clean", "Count 2"); Rec says what it
    // records into; Clean and Dry room sit together with "next takes" under them (on the Sample sheet they act on that take)
    @Suppress("UNUSED_VARIABLE") val lv = room.layerV
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp).tagged("live-strip")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val layering = which == "pool" && room.layering && state.micOn
            Btn(if (recording && !layering) "■ Stop" else "● Rec", { if (which == "pool") room.poolRec() else room.rec(which) }, on = recording && !layering, onColor = C.Riot, icon = if (recording && !layering) "Stop" else "Mic",
                tag = "live-rec", modifier = Modifier.weight(1.25f))
            // MM-P227 (Dec 23): Layer beside Rec on the Pool adds the next pass onto the last pool pad; the count is its layers
            if (which == "pool") {
                val n = room.layerCount()
                Btn(if (layering) "■ Stop" else if (n > 0) "Layer $n" else "Layer", { room.layerRec() }, on = layering, onColor = C.Riot, icon = "Join",
                    enabled = true, tag = "live-layer", small = true, tight = true, modifier = Modifier.weight(1f))
            }
            Btn(countKeyLabel(state.countInBars), { state.cycleCountIn() }, on = state.countInBars > 0, icon = "Count in", tag = "live-count", small = true, tight = true, modifier = Modifier.weight(1f))
            Btn("Clean", { room.switchClean() }, on = state.unplay, onColor = C.Teal, icon = "Ghost", tag = "live-clean", small = true, tight = true, modifier = Modifier.weight(1f))
            Btn("Dry room", { room.switchDry() }, on = room.dryRoom, onColor = C.Teal, icon = "Dry room", tag = "live-dry", small = true, tight = true, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.foundation.layout.Spacer(Modifier.weight(if (which == "pool") 3.25f else 2.25f))
            Box(Modifier.weight(2f).tagged("live-next"), contentAlignment = Alignment.Center) { T("next takes", size = 10.sp, color = C.Dim, lines = 1) }
        }
        LiveKeyRow(state)
    }
}

/* ---------------- the pool ---------------- */

/**
 * The live pool: pick 1, 2 or 4 bars and what it records through, then Rec. The loop starts from the top with the
 * count-in; the mic records exactly those bars from bar 1; the take lands on an empty pad playing from bar 1, in time.
 */
@Composable
fun PoolView(state: AppState) {
    val room = state.liveRoom
    val recording = room.want == "pool"
    ScrollPane(hPad = 14.dp, vPad = 0.dp, tag = "pool") {
        // MM-P160: one line
        T(if (state.playing) "Rec waits for the loop's top and records ${room.poolBars} bar${if (room.poolBars > 1) "s" else ""} through your effects onto an empty pad."
            else "Rec counts in and records ${room.poolBars} bar${if (room.poolBars > 1) "s" else ""} through your effects onto an empty pad.",
            size = 13.sp, color = C.Cream, weight = FontWeight.Medium, lines = 2, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp).tagged("pool-text"))
        BigClick(state, Modifier.fillMaxWidth().height(110.dp))
        LiveMonitorHook(state)
        T(when (room.poolPhase) {
            "count" -> if (room.poolRolling) "Starts at the top of the loop…" else "Counting in…"
            "rec" -> "Recording: ${com.tideclock.messmachine.platform.fmt(room.poolDone.toDouble(), 1)} s of ${com.tideclock.messmachine.platform.fmt(room.poolBars * 240.0 / state.project.bpm, 1)} s"
            "save" -> "Lining it up with the beat…"
            else -> (if (state.unplay) "Clean is on: the loop's own sound comes out of the take." else "Clean is off: the loop's sound stays in the take (use headphones).") +
                if (room.dryRoom) " Dry room is on." else ""
        }, size = 13.sp, color = if (room.poolPhase.isNotEmpty()) C.Riot else C.Dim, weight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp).tagged("pool-status"))
        // MM-P227: the last pool pad's layers, and Undo layer
        @Suppress("UNUSED_VARIABLE") val lv = room.layerV
        val layers = room.layerCount()
        if (layers > 0) Row(Modifier.fillMaxWidth().padding(top = 6.dp).tagged("pool-layers"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T("Pad ${room.layerPad() + 1}: $layers layer${if (layers > 1) "s" else ""}. Layer adds your next pass onto it.", size = 12.sp, color = C.Teal, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (layers > 1) Btn("Undo layer", { room.undoLayer() }, icon = "Undo", small = true, tag = "pool-undo-layer")
        }
        SetLabel("BARS")
        PickSlider(listOf("1 bar" to null, "2 bars" to null, "4 bars" to null), when (room.poolBars) { 1 -> 0; 2 -> 1; else -> 2 }, { room.pickPoolBars(intArrayOf(1, 2, 4)[it]) },
            tags = listOf("pool-bars-1", "pool-bars-2", "pool-bars-4"), tag = "pool-bars", icons = false, enabled = !recording)
        SetLabel("THROUGH")
        PickSlider(listOf("Pedals" to "Pedal station", "Vox" to "Vox", "Dry" to "Bypass"), when (room.poolChain) { "pedals" -> 0; "vox" -> 1; else -> 2 },
            { room.pickPoolChain(listOf("pedals", "vox", "dry")[it]) }, tags = listOf("pool-via-pedals", "pool-via-vox", "pool-via-dry"), tag = "pool-via", enabled = !recording)
        val via = when (room.poolChain) {
            "pedals" -> state.pedalOn.filter { it != "tuner" }.mapNotNull { com.tideclock.messmachine.engine.Pedals.pedal(it)?.name }.ifEmpty { listOf("no pedals on yet") }.joinToString(", ")
            "vox" -> state.voxOn.mapNotNull { com.tideclock.messmachine.engine.Vox.organ(it)?.name }.ifEmpty { listOf("no organs on yet") }.joinToString(", ")
            else -> "nothing: the take as it is"
        }
        Note("It goes through: $via. Set them up in Pedals or Vox above.", modifier = Modifier.padding(top = 4.dp).tagged("pool-via-note"))
        T(" ", size = 30.sp)
    }
}

/**
 * The pool's big visual click (Tyler: "a strong visual click"): one lamp per beat of the bar, beat one bigger and
 * brighter, the bar you are on under it. During the count-in, the beats left count down in big numbers.
 */
@Composable
fun BigClick(state: AppState, modifier: Modifier = Modifier) {
    val step = state.heardStep
    val playing = state.playing
    val len = maxOf(16, state.project.pat().len)
    // MM-P211: while the pool waits for the loop's top it counts the last bar's beats down, like a count-in
    val rollLeft = if (state.liveRoom.poolRolling && state.liveRoom.poolPhase == "count" && playing && step >= 0) (len - step % len + 3) / 4 else 0
    val count = if (state.countNow > 0) state.countNow else if (rollLeft in 1..4) rollLeft else 0
    val bars = maxOf(1, len / 16)
    Box(modifier.sticker(C.Well, radius = 10.dp, shadow = 0.dp, border = 2.dp, borderColor = if (count > 0) C.Yellow else C.Dim).tagged("pool-click")
        .semantics { contentDescription = if (count > 0) "Count in, $count" else if (playing && step >= 0) "Beat ${step % 16 / 4 + 1} of bar ${step / 16 + 1}" else "Stopped" }) {
        val beat = if (playing && step >= 0 && count == 0) step % 16 / 4 else -1
        Canvas(Modifier.fillMaxSize()) {
            // MM-P160: four lamps across the whole width, dimly lit when stopped (so they read as lamps), the beat's lamp
            // bright while the loop plays, beat one red
            val n = 4
            val gap = size.width / n
            val pad = 5.dp.toPx()
            val top = size.height * .1f
            val h = size.height * .62f
            val stopped = !playing && count == 0
            for (i in 0 until n) {
                val big = i == 0
                val lit = i == beat
                val col = if (big) C.Riot else C.Yellow
                val tl = Offset(gap * i + pad, top)
                val sz = Size(gap - pad * 2, h)
                val rad = CornerRadius(10.dp.toPx())
                if (lit) drawRoundRect(col.copy(alpha = .35f), Offset(tl.x - pad * .8f, tl.y - pad * .8f), Size(sz.width + pad * 1.6f, sz.height + pad * 1.6f), CornerRadius(14.dp.toPx()))
                drawRoundRect(Color.Black, Offset(tl.x - 3f, tl.y - 3f), Size(sz.width + 6f, sz.height + 6f), rad)
                val fill = when { lit -> col; stopped -> androidx.compose.ui.graphics.lerp(col, Color.Black, .55f); else -> androidx.compose.ui.graphics.lerp(col, Color.Black, .8f) }
                drawRoundRect(fill, tl, sz, rad)
                // a glint on the glass, brighter when lit
                drawRoundRect(Color.White.copy(alpha = if (lit) .45f else .12f), Offset(tl.x + sz.width * .12f, tl.y + sz.height * .12f), Size(sz.width * .3f, sz.height * .14f), CornerRadius(6f))
            }
            // the bars of the loop, the one playing lit
            val bw = size.width * .7f / bars
            for (b in 0 until bars) {
                val on = playing && step >= 0 && count == 0 && step / 16 == b
                drawRoundRect(if (on) C.Teal else C.Dim.copy(alpha = .35f), Offset(size.width * .15f + b * bw + 2f, size.height * .82f), Size(bw - 4f, size.height * .08f), CornerRadius(4f))
            }
        }
        if (count > 0) T("$count", size = 56.sp, color = C.Yellow, family = Block, modifier = Modifier.align(Alignment.Center).tagged("pool-count"))
        else if (!playing) T("STOPPED", size = 12.sp, color = C.Cream, spacing = .1.em, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp))
    }
}

/* ---------------- shared by the Pedal Station and Vox ---------------- */

/**
 * MM-P113 (Tyler: "it needs to have a sample that occurs inside of it that you can then push over to a pad"): Rec,
 * Clean, and the take kept in the station as a waveform with Play (through the pedals or organs as they are now) and
 * Send to pad. The take stays dry, so turning a knob changes the next Play.
 */
@Composable
fun TakeStrip(state: AppState, which: String) {
    val room = state.liveRoom
    @Suppress("UNUSED_VARIABLE") val tv = room.takeV
    val take = room.takeOf(which)
    // MM-P141: a station take counts in first (the banner counts the beats); Stop stops the count too
    val counting = room.want == which && state.beat.counting
    val recording = room.want == which && (state.micOn || counting)
    val playingHere = room.playing == which
    @Suppress("UNUSED_VARIABLE") val tick = frameTick(recording || playingHere) { recording || room.playPos(which) >= 0f }
    val pad = state.project.sel
    val col = if (which == "vox") C.Pink else C.Riot
    // MM-P160: Rec, Clean and Dry room are on the one strip above the parts now
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp).sticker(C.Ink, radius = 10.dp, shadow = 0.dp, border = 2.dp, borderColor = col).padding(if (take == null && !recording) 6.dp else 8.dp).tagged("$which-take")) {
        // the take: its wave, the playhead while it plays, a level meter while it records. MM-P213: until there is a take
        // (or one records) the box is one line, so the board and its knobs stay up the page
        if (recording || take != null) Canvas(Modifier.fillMaxWidth().height(54.dp).tagged("$which-wave")) {
            drawRoundRect(Color.Black, cornerRadius = CornerRadius(6.dp.toPx()))
            val mid = size.height / 2
            if (recording) {
                val l = room.micLevel
                drawRoundRect(C.Riot.copy(alpha = .8f), Offset(0f, mid - size.height * .4f * l), Size(size.width * l, size.height * .8f * l + 2f), CornerRadius(4f))
                return@Canvas
            }
            val t = take ?: return@Canvas
            val ov = t.dry.overview(120)
            var peak = .001f
            for (v in ov) peak = maxOf(peak, v)
            val bw = size.width / ov.size
            for ((i, v) in ov.withIndex()) {
                val h = (v / peak) * size.height * .44f
                drawLine(col, Offset(i * bw + bw / 2, mid - h), Offset(i * bw + bw / 2, mid + h), maxOf(1f, bw * .7f))
            }
            val pos = room.playPos(which)
            if (pos >= 0f) drawLine(C.Yellow, Offset(size.width * pos, 0f), Offset(size.width * pos, size.height), 3.dp.toPx())
        }
        if (recording) T(if (counting) "Counting in. Start on the one." else if (which == "vox") "Recording. Sing, then tap Stop." else "Recording. Play, then tap Stop.", size = 12.sp, color = C.Riot, modifier = Modifier.padding(top = 4.dp))
        else if (take == null) T(if (which == "vox") "Tap Rec and sing: the take waits here." else "Tap Rec and play: the take waits here.",
            size = 12.sp, color = C.Dim, weight = FontWeight.Medium, lines = 1, modifier = Modifier.tagged("$which-take-hint"))
        // MM-P250 (Dec 28): while a pedal's or organ's knobs are open, the take folds to one line with Play, so the knobs keep the room
        else if ((which == "pedals" && state.pedalOpen != null) || (which == "vox" && state.voxOpen != null)) {
            Row(Modifier.padding(top = 2.dp).tagged("$which-take-folded"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                T("Take ${take.n} · ${com.tideclock.messmachine.platform.fmt(take.dry.seconds(), 1)} s", size = 12.sp, color = C.Teal, weight = FontWeight.Medium, lines = 1, modifier = Modifier.weight(1f))
                Btn(if (playingHere) "■ Stop" else "▶ Play", { room.playTake(which) }, on = playingHere, icon = if (playingHere) "Stop" else "Play", tag = "$which-play", small = true)
            }
        }
        else {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn(if (playingHere) "■ Stop" else "▶ Play", { room.playTake(which) }, on = playingHere, icon = if (playingHere) "Stop" else "Play", tag = "$which-play", small = true, modifier = Modifier.weight(1f))
                // Dec 19 review: Send goes to the first empty pad, not the picked one; the pad key steps to the next pad
                val pad = room.sendPad()
                // MM-P216 (Dec 23): "Send" (it was cut to SEND T...); the pad it goes to is on the Pad key beside it
                Btn("Send", { room.sendTake(which, pad) }, icon = "Record to pad", tag = "$which-send", small = true, modifier = Modifier.weight(1.4f))
                Btn("Pad ${pad + 1}", { room.nextSendPad() }, icon = "Pads", tag = "$which-send-pad", small = true, tight = true)
                // MM-P253 (Dec 28): "Toss", so it is never confused with the perform row's Drop
                Btn("Toss", { room.dropTake(which) }, icon = "Clear", tier = Tier.Danger, tag = "$which-drop", small = true)
            }
            if (state.project.kit.getOrElse(room.sendPad()) { "" }.isNotEmpty())
                T("Pad ${room.sendPad() + 1} has a sound: Send replaces it (Undo brings it back).", size = 11.sp, color = C.Yellow, modifier = Modifier.padding(top = 2.dp).tagged("$which-send-full"))
            T("Take ${take.n} · ${com.tideclock.messmachine.platform.fmt(take.dry.seconds(), 1)} s. ${take.line}", size = 12.sp, color = C.Teal, weight = FontWeight.Medium,
                modifier = Modifier.padding(top = 4.dp).tagged("$which-unplay"))
        }
    }
}

/**
 * MM-P118 and MM-P121: the Presets key and the list it opens. Built-in presets first (name, what it aims at in
 * brackets, one line on the sound), then yours; Save keeps the board as it is now. Hold one of yours to delete it.
 */
@Composable
fun PresetBar(state: AppState, which: String) {
    val room = state.liveRoom
    val vox = which == "vox"
    val current = if (vox) room.voxPreset else room.pedalPreset
    val open = room.presetsOpen == which
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Btn(if (current.isEmpty()) "Presets" else "Presets: $current", { room.presetsOpen = if (open) "" else which }, on = open, icon = "Load preset", tag = "$which-presets", modifier = Modifier.weight(1f))
        Btn("Save mine", { room.saveMine(which) }, icon = "Save preset", tag = "$which-save-mine", small = true)
    }
    if (!open) return
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).sticker(C.Well, radius = 8.dp, shadow = 0.dp, border = 2.dp, borderColor = C.Yellow).padding(8.dp).tagged("$which-preset-list")) {
        if (vox) for ((i, p) in com.tideclock.messmachine.engine.Vox.PRESETS.withIndex())
            PresetRow(p.name, "", p.what, current.removeSuffix("*") == p.name, "vox-preset-$i") { room.loadVox(p.name, p.on, p.knobs) }
        else for ((i, p) in com.tideclock.messmachine.engine.Pedals.PRESETS.withIndex())
            PresetRow(p.name, p.aim, p.what, current.removeSuffix("*") == p.name, "pedals-preset-$i") { room.loadPedals(p.name, p.on, p.knobs) }
        val mine = if (vox) room.voxMine else room.pedalMine
        if (mine.isNotEmpty()) SetLabel("YOURS")
        for (m in mine.toList()) Box(Modifier.fillMaxWidth().tapOrHold(m.name, onTap = { if (vox) room.loadVox(m.name, m.on, m.knobs) else room.loadPedals(m.name, m.on, m.knobs) },
            onHold = { room.deleteMine(which, m.name) }).tagged("$which-mine-${m.name.substringAfter(' ')}")) {
            T(m.name + "  ·  " + m.on.joinToString(", ").ifEmpty { "all off" }, size = 14.sp, color = if (current.removeSuffix("*") == m.name) C.Yellow else C.Cream, modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun PresetRow(name: String, aim: String, what: String, picked: Boolean, tag: String, onPick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onPick() }.tagged(tag).padding(vertical = 6.dp)) {
        T(name + if (aim.isNotEmpty()) " ($aim)" else "", size = 15.sp, color = if (picked) C.Yellow else C.Cream, lines = 1)
        T(what, size = 12.sp, color = C.Dim, weight = FontWeight.Medium)
    }
}

/**
 * MM-P115 (Tyler: "let's just have a button that you press to enter the settings"): the settings key under every
 * pedal and organ, a slotted screw (the close key is a cross-head one). Tap it for the knobs.
 */
@Composable
fun SettingsScrew(onClick: () -> Unit, tag: String, open: Boolean, label: String, modifier: Modifier = Modifier, color: Color = C.Yellow) {
    // Fix list E2 (MM-P229): a 44 real dp touch box round the 26 dp screw, kept 44 dp even where its label row is
    // shorter (the Vox chart's labels at 344 dp; it then reaches 1 or 2 dp past the row, over empty chart)
    Box(modifier.requiredSize(44.rdp).clickable(onClickLabel = label) { onClick() }.tagged(tag).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(26.dp)) {
            val c = center; val r = size.minDimension / 2
            if (open) drawCircle(color.copy(alpha = .45f), r * 1.35f, c)
            drawCircle(Color.Black.copy(alpha = .5f), r, Offset(c.x + 1.5f, c.y + 2f))
            drawCircle(Brush.radialGradient(listOf(Hw.MetalHi, Hw.Metal, Hw.MetalLow), center = Offset(c.x - r * .35f, c.y - r * .4f), radius = r * 1.6f), r, c)
            drawCircle(if (open) color else Hw.MetalLow, r, c, style = Stroke(if (open) 2.5f else 1.5f))
            // one slot, turned a little when open
            val a = if (open) PI / 2.6 else PI / 6
            val dx = (cos(a) * r * .66f).toFloat(); val dy = (sin(a) * r * .66f).toFloat()
            drawLine(Color(0xFF1A1613), Offset(c.x - dx, c.y - dy), Offset(c.x + dx, c.y + dy), r * .3f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
