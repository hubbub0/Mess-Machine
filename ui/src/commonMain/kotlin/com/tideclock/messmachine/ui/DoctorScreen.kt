package com.tideclock.messmachine.ui

import kotlin.math.pow

import com.tideclock.messmachine.platform.jround

import com.tideclock.messmachine.platform.fmt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.engine.SoundEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** The doctor's table: trim, zoom, snap, tune, shape, tone, fit to tempo, chop to pads, save as new. Non-destructive, like the site. */
@Composable
fun DoctorScreen(state: AppState, key: String) {
    var e by remember(key) { mutableStateOf(state.project.edit(key).copy()) }
    var smp by remember(key) { mutableStateOf<Sample?>(state.lib.get(key)) }
    var v0 by remember(key) { mutableStateOf(0.0) }
    var v1 by remember(key) { mutableStateOf(1.0) }
    var snap by remember { mutableStateOf(true) }
    var looping by remember { mutableStateOf(false) }
    var cuts by remember(key) { mutableStateOf(listOf<Double>()) }
    var chopMode by remember { mutableStateOf("equal") }
    var fxOpen by remember { mutableStateOf(false) }
    // MM-P237: the Pull apart card (parts picked, each one's way, The rest)
    var pullOpen by remember { mutableStateOf(state.pullHits.isNotEmpty()) }
    var pullWays by remember { mutableStateOf(mapOf<Int, AppState.PullWay>()) }
    var pullRest by remember { mutableStateOf(true) }
    var chopN by remember { mutableStateOf(4) }
    var sens by remember { mutableStateOf(.5f) }
    // Dec 15 (MM-P83): how long auto chop waits after a cut before it may cut again, and what it heard (drawn on the wave)
    var gapMs by remember { mutableStateOf(80f) }
    var scan by remember { mutableStateOf<com.tideclock.messmachine.engine.Sample.OnsetScan?>(null) }
    var fitBars by remember { mutableStateOf(1.0) }
    // the sample's settings in five tabs under a waveform that always stays on screen; Play first (how it plays when held and pitched)
    var dtab by remember { mutableStateOf(state.doctorTab ?: "play").also { state.doctorTab = null } }
    LaunchedEffect(key) {
        if (smp == null) smp = withContext(Dispatchers.Default) { try { state.lib.load(key) } catch (_: Exception) { null } }
    }
    DisposableEffect(key) { onDispose { state.engine.stopPreviews() } }
    val wave = remember(smp, v0, v1) { smp?.overview(v0, v1, 260) }
    val seconds = smp?.seconds() ?: 0.0
    fun upd(commit: Boolean, f: SoundEdit.() -> Unit) {
        val n = e.copy()
        n.f()
        e = n
        state.setEdit(key, n, commit)
        if (commit && !looping) state.preview(key)
        if (commit && looping) smp?.let { state.engine.preview(it, n, 0, true) }
    }
    fun equalCuts(n: Int): List<Double> = (1 until n).map { e.st + (e.en - e.st) * it / n }
    fun refreshCuts() {
        // chop by note listens off the main thread and fills the cuts in when it is done
        if (chopMode == "note") { state.findNoteCuts(key, e.st, e.en) { cuts = it }; return }
        cuts = when (chopMode) {
            "equal" -> equalCuts(chopN)
            "auto" -> smp?.onsetScan(e.st, e.en, sens.toDouble(), gapMs / 1000.0)?.also { scan = it }?.cuts?.toList() ?: emptyList()
            else -> cuts
        }
    }
    val col = Color(state.lib.colorOf(key))
    val inBench = state.bench.item(key) != null
    // MM-P164 (Dec 20): the Sample sheet folds to its name, Play and the waveform (the trim handles still drag)
    val folded = state.folds.folded(com.tideclock.messmachine.Folds.SAMPLE)
    // MM-DS9 (Dec 30): 11 dp sides (was 14) so the seven keys under the wave get 44 dp cells on one row at 369 dp
    ScrollPane(hPad = 11.dp, vPad = 0.dp) {
        Row(Modifier.fillMaxWidth().tagged(if (folded) "folded-sample" else "sample-head"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T(state.lib.titleOf(key), size = 18.sp, lines = if (folded) 1 else Int.MAX_VALUE, modifier = Modifier.weight(1f))
            if (folded) Btn(if (looping) "■ Stop" else "Play", {
                if (looping) { looping = false; state.engine.stopPreviews() } else { state.engine.stopPreviews(); state.preview(key) }
            }, small = true, tight = true, icon = "Play", tag = "folded-sample-play")
            FoldTab(state, com.tideclock.messmachine.Folds.SAMPLE, "fold-sample")
        }
        if (!folded) {
        // a loop also says its tempo, and any sound its key when that could be measured for sure
        val info = state.lib.sound(key)
        val madeAt = state.bench.item(key)?.bpm ?: 0.0
        val facts = listOfNotNull(
            if (info != null && info.bpm > 0) "${info.beats} beats at ${jround(info.bpm)} bpm" else if (madeAt > 0) "made at ${jround(madeAt)} bpm" else null,
            // MM-P235: the key (or a one-shot's note), measured once where the sound had none
            state.soundKeys.label(key).takeIf { it.isNotEmpty() },
        ).joinToString("") { " · $it" }
        T(
            "${fmt(seconds, 2)} s · plays ${fmt(seconds * (e.en - e.st) / (if (e.pitch == "grain") 1.0 else 2.0.pow(tapeSemis(e) / 12)), 2)} s" + facts,
            size = 12.sp, color = C.Dim, weight = FontWeight.Medium, modifier = Modifier.padding(bottom = 8.dp),
        )
        // MM-P122: a mic take says what Unplay did to it
        @Suppress("UNUSED_VARIABLE") val lv = state.liveRoom.linesV
        state.liveRoom.takeLine(key)?.let { T(it, size = 12.sp, color = C.Teal, weight = FontWeight.Medium, modifier = Modifier.padding(bottom = 8.dp).tagged("doc-unplay")) }
        // MM-P166: what the recording strip heard while this take recorded (key, peak, notes)
        @Suppress("UNUSED_VARIABLE") val hv = state.takeStrip.keptV
        state.takeStrip.heardLine(key)?.let { T(it, size = 12.sp, color = C.Lime, weight = FontWeight.Medium, modifier = Modifier.padding(bottom = 8.dp).tagged("doc-heard")) }
        } else androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
        var dragging by remember { mutableStateOf(0) }
        fun toFrac(x: Float, w: Int) = (v0 + (x / w) * (v1 - v0)).coerceIn(0.0, 1.0)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .sticker(C.Ink, radius = 12.dp)
                .pointerInput(key, v0, v1, chopMode) {
                    detectTapGestures { o ->
                        if (chopMode != "tap") return@detectTapGestures
                        val f = toFrac(o.x, size.width)
                        val near = cuts.firstOrNull { abs(it - f) * size.width / (v1 - v0) < 28 }
                        cuts = if (near != null) cuts - near else (cuts + f).sorted()
                    }
                }
                .pointerInput(key, v0, v1, snap) {
                    detectDragGestures(
                        onDragStart = { o ->
                            val f = toFrac(o.x, size.width)
                            dragging = if (abs(f - e.st) <= abs(f - e.en)) 1 else 2
                        },
                        onDragEnd = { dragging = 0; upd(true) {}; if (chopMode == "equal" || chopMode == "auto") refreshCuts() },
                        onDragCancel = { dragging = 0 },
                    ) { change, _ ->
                        var f = toFrac(change.position.x, size.width)
                        if (snap) f = smp?.snapZero(f) ?: f
                        if (dragging == 1) upd(false) { st = minOf(f, en - .002) }
                        else if (dragging == 2) upd(false) { en = maxOf(f, st + .002) }
                    }
                },
        ) {
            val w = wave
            val mid = size.height / 2
            fun xOf(f: Double) = ((f - v0) / (v1 - v0) * size.width).toFloat()
            if (w != null) {
                val n = w.size / 2
                val bw = size.width / n
                for (c in 0 until n) {
                    val f = v0 + (v1 - v0) * c / n
                    val inside = f >= e.st && f <= e.en
                    val lo = w[c * 2]
                    val hi = w[c * 2 + 1]
                    drawRect(if (inside) col else C.Card2, topLeft = Offset(c * bw, mid - hi * mid * .92f), size = Size(maxOf(1f, bw - .5f), maxOf(1f, (hi - lo) * mid * .92f)))
                }
            }
            val xs = xOf(e.st).coerceIn(0f, size.width)
            val xe = xOf(e.en).coerceIn(0f, size.width)
            drawRect(C.Black.copy(alpha = .55f), topLeft = Offset(0f, 0f), size = Size(xs, size.height))
            drawRect(C.Black.copy(alpha = .55f), topLeft = Offset(xe, 0f), size = Size(size.width - xe, size.height))
            // Dec 15 (MM-P83, Tyler: "a visualization showing the sensitivity... how far that reset window is"): in Auto, the
            // shaded wait after each cut, how hard each moment hits (pink) and the line a hit must clear (yellow)
            val sc = scan
            if (chopMode == "auto" && sc != null && sc.curve.size > 1) {
                for (cut in cuts) { val x0 = xOf(cut); val x1 = xOf(cut + sc.gapFrac); if (x1 > 0f && x0 < size.width) drawRect(C.Teal.copy(alpha = .22f), Offset(maxOf(0f, x0), 0f), Size(minOf(size.width, x1) - maxOf(0f, x0), size.height)) }
                val m = sc.curve.size
                fun px(i: Int) = xOf(sc.st + (sc.en - sc.st) * i / (m - 1))
                for (i in 1 until m) {
                    drawLine(C.Pink, Offset(px(i - 1), size.height * (1 - sc.curve[i - 1] * .9f)), Offset(px(i), size.height * (1 - sc.curve[i] * .9f)), strokeWidth = 2f)
                    drawLine(C.Yellow.copy(alpha = .8f), Offset(px(i - 1), size.height * (1 - sc.line[i - 1] * .9f)), Offset(px(i), size.height * (1 - sc.line[i] * .9f)), strokeWidth = 1.5f)
                }
            }
            for (cut in cuts) { val x = xOf(cut); if (x in 0f..size.width) drawLine(C.Cream, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f) }
            drawLine(C.Yellow, Offset(xs, 0f), Offset(xs, size.height), strokeWidth = 6f)
            drawLine(C.Pink, Offset(xe, 0f), Offset(xe, size.height), strokeWidth = 6f)
        }
        if (folded) { T(" ", size = 30.sp); return@ScrollPane }
        // Nov 29 (Tyler's review): the sheet's own keys under the wave, drawn: hear, loop the trim, zoom, snap, and keeping it
        var sureToss by remember(key) { mutableStateOf(false) }
        var sureReset by remember(key) { mutableStateOf(false) }
        val zoomed = v0 > 0 || v1 < 1
        // MM-DS9 (Dec 30): one row of equal cells (KeyGrid), Reset no longer alone on a second row; under 44 dp a cell they wrap
        val docKeys = listOfNotNull("hear", "loop", "zoom", "snap", "keep", "share", if (inBench) "toss" else null, "reset")
        KeyGrid(docKeys.size, Modifier.padding(top = 8.dp, bottom = 10.dp), tag = "doc-keys") { i, m ->
            when (docKeys[i]) {
                "hear" -> Btn("Hear", { looping = false; state.engine.stopPreviews(); state.preview(key) }, m, grid = true, icon = "Ear", tag = "dk-hear")
                "loop" -> Btn("Loop", {
                    looping = !looping
                    if (looping) smp?.let { state.engine.preview(it, e, 0, true) } else state.engine.stopPreviews()
                }, m, on = looping, grid = true, icon = "Snake", tag = "dk-loop")
                "zoom" -> Btn("Zoom", {
                    if (zoomed) { v0 = 0.0; v1 = 1.0 }
                    else { val pad = (e.en - e.st) * .08; v0 = (e.st - pad).coerceAtLeast(0.0); v1 = (e.en + pad).coerceAtMost(1.0) }
                }, m, on = zoomed, grid = true, icon = "Magnifier", tag = "dk-zoom")
                "snap" -> Btn("Snap", { snap = !snap }, m, on = snap, grid = true, icon = "Magnet", tag = "dk-snap")
                "keep" -> Btn("Keep", { state.saveEditAsNew(key) }, m, grid = true, icon = "Bottle it", tag = "dk-keep")
                "share" -> Btn("Share", { state.shareSoundWav(key) }, m, grid = true, icon = "Share", tag = "dk-share")
                // MM-P209: the one delete rule; tossing a Workbench sound cannot be undone (two taps), Reset can (one tap, Undo)
                "toss" -> DangerKey("Toss", { state.overlay = null; state.removeFromBench(key) }, m, grid = true, icon = "Toss", tag = "dk-toss")
                else -> DangerKey("Reset", { val n = SoundEdit(); e = n; state.setEdit(key, n, true); state.preview(key) }, m, undoable = true, grid = true, icon = "Skull", tag = "dk-reset")
            }
        }
        // three tabs (Nov 29): Play (how it plays), Chop, Shape. The FX are the pad's (its vial strip); Trim and Tools are gone,
        // their keys are under the wave or in these three
        val tabs = listOf("play" to ("Play" to "Play tab"), "chop" to ("Chop" to "Cleaver"), "shape" to ("Shape" to "Clay"))
        if (tabs.none { it.first == dtab }) dtab = "play"
        PickSlider(tabs.map { it.second }, tabs.indexOfFirst { it.first == dtab }, { dtab = tabs[it].first },
            Modifier.padding(bottom = 12.dp), tags = tabs.map { "dtab-${it.first}" }, tag = "dtab-chips")
        if (dtab == "chop") {
            // Nov 29: Lazy (cut while it plays) is gone; Tap the wave does the same and shows where
            LaunchedEffect(key) { if (chopMode == "equal" && cuts.isEmpty()) cuts = equalCuts(chopN) }
            val modes = listOf("equal" to ("Equal" to "Pizza 4"), "note" to ("By pitch" to "By pitch"), "auto" to ("Auto" to "Cleaver"), "tap" to ("Tap" to "Finger"))
            if (modes.none { it.first == chopMode }) chopMode = "equal"
            PickSlider(modes.map { it.second }, modes.indexOfFirst { it.first == chopMode }, { chopMode = modes[it].first; cuts = emptyList(); refreshCuts() },
                tags = modes.map { "chop-${it.first}" }, tag = "chop-chips")
            if (chopMode == "equal") {
                val ns = listOf(2, 4, 8, 16)
                PickSlider(ns.map { "$it" to "Pizza $it" }, ns.indexOf(chopN).coerceAtLeast(0), { chopN = ns[it]; cuts = equalCuts(ns[it]) },
                    Modifier.padding(top = 8.dp), tags = ns.map { "slices-$it" }, tag = "slice-chips")
            }
            if (chopMode == "auto") SliderRow("Sensitivity", sens, 0f..1f, { "${(it * 100).roundToInt()}" }, { sens = it }, { refreshCuts() }, icon = "Threshold")
            if (chopMode == "auto") SliderRow("Gap", gapMs, 20f..500f, { "${it.roundToInt()} ms" }, { gapMs = it }, { refreshCuts() }, icon = "Chop gap")
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                T("${cuts.count { it > e.st && it < e.en } + 1} slices", size = 13.sp, color = C.Yellow, modifier = Modifier.weight(1f))
                Btn("Clear", { cuts = emptyList() }, small = true, tight = true, tier = Tier.Danger, tag = "chop-clear")
                Btn("Chop to pads", { state.chopToPads(key, cuts, chopMode == "note"); state.overlay = null }, small = true, icon = "Chop to pads", tag = "chop-go")
            }
            // Nov 28 (Tyler): the slices back into one sound, as they play now
            val slices = state.slicesOnPads(key)
            if (slices.size >= 2) Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                Btn("Join ${slices.size} slices", { state.joinSlices(key); state.overlay = null }, small = true, icon = "Join", tag = "join-slices")
            }
        }
        if (dtab == "play") {
            // Nov 26 (Tyler): Re-pitch, the sound's one note to C (keys then play the notes they say) or its key into the mess's key
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (e.apKind.isEmpty()) "Re-pitch" else "Again", { state.repitch(key) { e = state.project.edit(key).copy() } }, small = true, icon = "Tuning fork", tag = "repitch")
                if (e.apKind.isNotEmpty()) Btn("Undo", { state.unpitch(key); e = state.project.edit(key).copy() }, small = true, tight = true, icon = "Undo", tag = "unpitch")
                // MM-P29 (Dec 7, Tyler): one line, the note it heard and whether it is sure ("Heard A3, sure"); a sound it
                // was not sure of stays as it was. Before it listened this session, the move that is on the sound.
                val said = state.repitchLine(key) ?: if (e.apKind.isNotEmpty()) "${if (e.apKind == "note") "Its note" else "Its key"} · ${if (e.ap > 0) "+" else ""}${fmt(e.ap, 2)} st" else ""
                if (said.isNotEmpty()) T(said, size = 12.sp, color = C.Dim, lines = 2, modifier = Modifier.weight(1f).tagged("repitch-heard"))
                else androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                // a note from here carries this line and the sound's name
                // MM-P253 (Dec 28): the bug says what it is, "Notes", on both builds, with a 44 dp touch area
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MenuLadybug(state, size = 32.dp, tag = "sample-note", onTap = { state.noteFromSample(key) }, touch = 44.dp)
                    T("NOTES", size = 10.sp, color = C.Cream, weight = FontWeight.Bold, lines = 1, modifier = Modifier.offset(y = (-4).dp))
                }
            }
            // MM-P158, MM-P159 (Dec 19): a mic take switches Clean (Unplay) and Dry room here, made again from the untouched
            // take kept beside it; the other version takes this one's place on the pads and the sheet follows it
            @Suppress("UNUSED_VARIABLE") val fv = state.liveRoom.takes.famV
            state.liveRoom.takes.flags(key)?.let { fl ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).tagged("doc-take"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Btn("Clean", { state.liveRoom.takes.toggle(key, com.tideclock.messmachine.TakeKeep.CLEAN) { nk -> state.overlay = com.tideclock.messmachine.Overlay.Doctor(nk) } },
                        on = fl and com.tideclock.messmachine.TakeKeep.CLEAN != 0, small = true, icon = "Ghost", tag = "doc-take-clean", modifier = Modifier.weight(1f))
                    Btn("Dry room", { state.liveRoom.takes.toggle(key, com.tideclock.messmachine.TakeKeep.DRY) { nk -> state.overlay = com.tideclock.messmachine.Overlay.Doctor(nk) } },
                        on = fl and com.tideclock.messmachine.TakeKeep.DRY != 0, small = true, icon = "Dry room", tag = "doc-take-dry", modifier = Modifier.weight(1f))
                }
            }
            // SE-1: Stretch or Grain
            val pitches = listOf("auto" to ("Auto" to "Auto"), "stretch" to ("Stretch" to "Taffy"), "grain" to ("Grain" to "Granular"))
            PickSlider(pitches.map { it.second }, pitches.indexOfFirst { it.first == e.pitch }.coerceAtLeast(0), { i -> upd(true) { pitch = pitches[i].first } },
                Modifier.padding(top = 10.dp), tags = pitches.map { "pitch-${it.first}" }, tag = "pitch-chips")
            // SE-3: bake, for anything that is not plain Stretch
            if (e.pitch != "stretch") Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (e.bake) "Baked" else "Bake it", { upd(true) { bake = !bake } }, on = e.bake, small = true, icon = "Bake", tag = "bake-it")
                val bs = state.bakeState(key)
                if (bs == "baking" || bs == "too long" || bs == "full") T(when (bs) { "baking" -> "Baking"; "too long" -> "Over 6 s: too long to bake"; else -> "Bake memory full" },
                    size = 12.sp, color = C.Dim, modifier = Modifier.padding(start = 10.dp))
            }
            // Re-pitch to fit (was in Tools): a loop to a length in bars at the mess's tempo
            T("FIT TO", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val bars = listOf(.25 to "1 beat", .5 to "2 beats", 1.0 to "1 bar", 2.0 to "2 bars", 4.0 to "4 bars")
                PickSlider(bars.map { it.second to (if (it.first < 1.0) "Fit beat" else "Fit bar") }, bars.indexOfFirst { it.first == fitBars }.coerceAtLeast(0), { fitBars = bars[it].first },
                    Modifier.weight(1f), tag = "fit-chips")
                Btn("Fit", { state.fitToTempo(key, fitBars); e = state.project.edit(key).copy() }, small = true, tight = true, icon = "Coffin", tag = "fit-go")
            }
            // SE-5, SE-7: what Hold (and a finger, for Sustain) does with it
            T("WHEN IT IS HELD", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            val held = listOf("loop" to ("Loop" to "Snake"), "tail" to ("Tail" to "Rat tail"), "once" to ("Once" to "Match"), "sustain" to ("Sustain" to "Ghost"), "beat" to ("Beat" to "Click"))
            PickSlider(held.map { it.second }, held.indexOfFirst { it.first == e.held }.coerceAtLeast(0), { i -> upd(true) { this.held = held[i].first } },
                tags = held.map { "held-${it.first}" }, tag = "held-chips")
            if (e.held == "beat") {
                val beats = listOf(1 to "Every beat", 2 to "2 beats", 4 to "1 bar")
                PickSlider(beats.map { it.second to null }, beats.indexOfFirst { it.first == e.beatN }.coerceAtLeast(0), { i -> upd(true) { beatN = beats[i].first } },
                    Modifier.padding(top = 8.dp), tags = beats.map { "beat-${it.first}" }, tag = "beat-chips")
            }
            // how it plays from a tap: backwards, round and round, or only while the finger is down (was in Trim)
            Wrap(Modifier.padding(top = 12.dp), gap = 6.dp) {
                Btn("Reverse", { upd(true) { rev = !rev } }, on = e.rev, small = true, icon = "Reverse", tag = "doc-rev")
                Btn("Loop always", { upd(true) { loop = !loop } }, on = e.loop, small = true, icon = "Repeat", tag = "doc-loop")
                Btn("Stop on let go", { upd(true) { mode = if (mode == "gate") "one" else "gate" } }, on = e.mode == "gate", small = true, icon = "Gate", tag = "doc-gate")
            }
        }
        if (dtab == "shape") {
            SliderRow("Volume", e.vol.toFloat(), 0f..2f, { "${(it * 100).roundToInt()}%" }, { v -> upd(false) { vol = v.toDouble() } }, { upd(true) {} }, icon = "Shape volume")
            SliderRow("Tune", e.tune.toFloat(), -24f..24f, { "${if (it > 0) "+" else ""}${it.roundToInt()} st" }, { v -> upd(false) { tune = v.roundToInt().toDouble() } }, { upd(true) {} }, steps = 47, icon = "Shape pitch")
            SliderRow("Fine", e.fine.toFloat(), -100f..100f, { "${it.roundToInt()} ct" }, { v -> upd(false) { fine = v.roundToInt().toDouble() } }, { upd(true) {} }, icon = "Shape fine")
            SliderRow("Pan", e.pan.toFloat(), -1f..1f, { if (abs(it) < .02f) "center" else if (it < 0) "${(-it * 100).roundToInt()}% left" else "${(it * 100).roundToInt()}% right" }, { v -> upd(false) { pan = v.toDouble() } }, { upd(true) {} }, icon = "Shape pan")
            SliderRow("Tone", e.tone.toFloat(), -1f..1f, { if (abs(it) < .02f) "open" else if (it < 0) "darker ${(-it * 100).roundToInt()}" else "thinner ${(it * 100).roundToInt()}" }, { v -> upd(false) { tone = v.toDouble() } }, { upd(true) {} }, icon = "Shape tone")
            SliderRow("Attack", e.att.toFloat(), 0f..1f, { "${(it * 1000).roundToInt()} ms" }, { v -> upd(false) { att = v.toDouble() } }, { upd(true) {} }, icon = "Shape attack")
            SliderRow("Release", e.rel.toFloat(), 0f..1.5f, { "${(it * 1000).roundToInt()} ms" }, { v -> upd(false) { rel = v.toDouble() } }, { upd(true) {} }, icon = "Shape release")
            // MM-DS3 (Dec 28): with a drawing on each key the three no longer fit one line at 369 dp, so they wrap
            Wrap(Modifier.padding(top = 10.dp), gap = 8.dp) {
                Btn("Normalize", { upd(true) { norm = !norm } }, on = e.norm, small = true, icon = "Steamroller", tag = "doc-norm")
                // Dec 16 (MM-P104): steady room noise out (hiss, hum, fan), learned from the take's quietest half second
                // MM-P108 (Dec 16): "Clean" also named the clean screen, so the noise tool is De-hiss
                Btn("De-hiss", { state.cleanSound(key) { state.overlay = null } }, small = true, tag = "doc-clean")
                Btn("Effects", { fxOpen = !fxOpen }, on = fxOpen, small = true, tag = "doc-rack")
            }
            // MM-P237 (Tyler, Dec 28): one key, Pull apart, opens one card (it replaced Take the drums out and Take the bass
            // out). The splitter is a one-time download, sideload app only.
            if (state.splitter != null) {
                Btn("Pull apart", { pullOpen = !pullOpen }, on = pullOpen, small = true, tag = "doc-pull", modifier = Modifier.padding(top = 8.dp))
                if (pullOpen) PullCard(state, key, pullWays, { pullWays = it }, pullRest, { pullRest = it })
                if (state.splitLast.isNotEmpty()) Note(state.splitLast)
            }
            // Dec 27: whole chains printed on the sound (the station's own effects). One tap, and Undo takes it back
            if (fxOpen) Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                if (state.rackMine.isNotEmpty()) {
                    T("YOURS", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(bottom = 4.dp))
                    Wrap(Modifier.padding(bottom = 10.dp), gap = 6.dp) { for ((i, m) in state.rackMine.withIndex()) Btn(m.first, { state.rackSound(key, m.first, m.second) { state.overlay = null } }, small = true, tag = "rack-mine-$i") }
                }
                T("READY MADE", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(bottom = 4.dp))
                Wrap(Modifier.tagged("rack-house"), gap = 6.dp) { for ((i, m) in com.tideclock.messmachine.engine.Rack.HOUSE.withIndex()) Btn(m.first, { state.rackSound(key, m.first, m.second) { state.overlay = null } }, small = true, tag = "rack-house-$i") }
            }
            // choke group: a sound in a group cuts off the others in it
            // MM-P93 (Tyler: "Choke's gotta have an icon")
            Row(Modifier.padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icons.named("Choke")?.let { InlayIcon(it, 30.dp, true, "Choke", Modifier.padding(end = 8.dp)) }
                T("CHOKE", size = 11.sp, color = C.Dim, spacing = .1.em)
            }
            PickSlider((0..6).map { (if (it == 0) "Off" else "$it") to null }, e.choke.coerceIn(0, 6), { g -> upd(true) { choke = g } },
                tags = (0..6).map { "choke-$it" }, tag = "choke-chips")
            // Nov 29: the FX tab is gone (the pad's vial strip does it). A sound that already has its own FX can let them go.
            if (e.hasFx()) Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                T("Its own FX are on", size = 12.sp, color = C.Dim, modifier = Modifier.weight(1f))
                Btn("Clear its FX", { upd(true) { rvb = 0.0; echo = 0.0; dirt = 0.0; crush = 0.0; chorus = 0.0; wob = 0.0 } }, small = true, tier = Tier.Danger, tag = "dfx-clear")
            }
        }
        T(" ", size = 24.sp)
    }
}


/** The semitones that change a sound's speed in auto mode: Tune, Fine and a Re-pitch by note (a Re-pitch by key keeps the length). */
private fun tapeSemis(e: SoundEdit): Double = e.tune + e.fine / 100 + if (e.apKind == "key") 0.0 else e.ap

/**
 * MM-P237 (Tyler, Dec 28): the Pull apart card. Top: the parts as chips (Drums, Bass, Vocals, Everything else), any mix.
 * Each picked part gets one switch, Loop, Sample or Both. The rest (on by default) is everything not picked, as one
 * loop. Go makes one pad per output. Drums as a Sample then offers its 4 best hits here to keep.
 */
@Composable
private fun PullCard(
    state: AppState, key: String, ways: Map<Int, AppState.PullWay>, setWays: (Map<Int, AppState.PullWay>) -> Unit,
    rest: Boolean, setRest: (Boolean) -> Unit,
) {
    // chip order as Tyler named them; the numbers are the splitter's parts (Split.PARTS)
    val parts = listOf(0 to "Drums", 1 to "Bass", 3 to "Vocals", 2 to "Everything else")
    val wayNames = listOf(AppState.PullWay.LOOP to "Loop", AppState.PullWay.SAMPLE to "Sample", AppState.PullWay.BOTH to "Both")
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).tagged("pull-card")) {
        T("PARTS", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(bottom = 4.dp))
        Wrap(gap = 6.dp) {
            for ((p, n) in parts) Btn(n, { setWays(if (p in ways) ways - p else ways + (p to AppState.PullWay.LOOP)) }, on = p in ways, small = true, tag = "pull-part-$p")
        }
        Note("Guitar and keys stay inside Everything else: no model pulls them apart cleanly yet.", Modifier.padding(top = 6.dp))
        for ((p, n) in parts) {
            val w = ways[p] ?: continue
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                T(n, size = 13.sp, lines = 1, modifier = Modifier.widthIn(min = 64.dp, max = 120.dp))
                PickSlider(wayNames.map { it.second to null }, wayNames.indexOfFirst { it.first == w }, { i -> setWays(ways + (p to wayNames[i].first)) },
                    Modifier.weight(1f), tags = wayNames.map { "pull-way-$p-${it.first.name.lowercase()}" }, tag = "pull-way-$p", icons = false)
            }
        }
        if (ways.size < parts.size) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("The rest", { setRest(!rest) }, on = rest, small = true, tag = "pull-rest")
            Note(if (ways.isEmpty()) "the whole sound, as one loop" else "everything not picked, as one loop", Modifier.weight(1f))
        }
        Btn("Go", { state.pullApart(key, ways, rest) { if (state.pullHits.isEmpty()) state.overlay = null } }, small = true, tag = "pull-go", modifier = Modifier.padding(top = 10.dp))
        // Drums, Sample: the 4 best hits, to hear and keep
        val hits = state.pullHits
        if (hits.isNotEmpty()) {
            var keep by remember(hits) { mutableStateOf(hits.map { it.first }.toSet()) }
            T("DRUM HITS TO KEEP", size = 11.sp, color = C.Dim, spacing = .1.em, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            for ((i, h) in hits.withIndex()) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn("Hear", { state.preview(h.first) }, small = true, tight = true, tag = "pull-hit-hear-$i")
                Btn(h.second.replaceFirstChar { it.uppercase() }, { keep = if (h.first in keep) keep - h.first else keep + h.first }, on = h.first in keep, small = true, tag = "pull-hit-keep-$i")
            }
            Btn("Keep", { state.keepPullHits(keep.toList()); state.overlay = null }, small = true, tag = "pull-keep")
        }
    }
}
