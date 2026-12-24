package com.tideclock.messmachine.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Vocal

/* MM-P144 Sing, MM-P145 Beatbox and MM-P119 live play: their keys and cards (the state is in Vocal.kt). */

/** MM-P144: the Sing key on a Padiano's header, beside its other keys: sing and the pad plays your notes in the key. */
@Composable
fun SingKey(state: AppState, pad: Int) {
    val on = state.vocal.singPad == pad
    // MM-P151 (Dec 19): beside the octopus, the singing face with "Sing" under it
    Btn(if (on) "Singing" else "Sing", { state.vocal.switchSing(pad) }, on = on, onColor = C.Pink, small = true, tight = true, icon = "Type voice", tag = "piano-sing-$pad")
}

/** MM-P144: over the keys while singing: the note it hears and the note it plays, so a wrong guess shows from a wrong note. */
@Composable
fun SingLine(state: AppState, pad: Int) {
    val v = state.vocal
    if (v.singPad != pad) return
    val heard = v.singHeard
    val plays = v.singPlays
    val text = when {
        heard.isEmpty() && plays.isEmpty() && v.singQuiet -> "Too quiet: sing louder or get closer"
        heard.isEmpty() && plays.isEmpty() -> "Sing: listening..."
        plays.isEmpty() -> "Hears $heard"
        heard.isEmpty() || heard == plays -> "Plays $plays"
        else -> "Hears $heard, plays $plays (in key)"
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).tagged("sing-heard-$pad"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Dec 19 review: a sliver of how loud you are, the gate a tick on it, so a voice under the gate shows why it is not heard
        val lv = v.singLevel; val gate = v.singGate
        Canvas(Modifier.width(34.dp).height(8.dp).tagged("sing-level-$pad")) {
            drawRect(Color(0x33F3EAD6), size = size)
            drawRect(if (lv >= gate) C.Pink else C.Dim, size = Size(size.width * lv, size.height))
            drawLine(C.Cream, Offset(size.width * gate, -2f), Offset(size.width * gate, size.height + 2f), 2f)
        }
        T(text.uppercase(), size = 12.sp, color = if (plays.isEmpty()) (if (v.singQuiet && heard.isEmpty()) C.Yellow else C.Dim) else C.Pink, family = Mono, lines = 1, modifier = Modifier.weight(1f))
        if (!v.singPhones) T("HEADPHONES ON", size = 10.sp, color = C.Yellow, family = Mono, lines = 1)
    }
}

/** MM-P145: the Beatbox key by the bank numbers: opens the card where you train your mouth drums and switch them on. */
@Composable
fun BeatboxKey(state: AppState) {
    val v = state.vocal
    // Dec 19 review: a hit it was not sure of plays nothing, but its best guess flashes here ("kick?") so you see it heard you
    var guess by remember { mutableStateOf("") }
    LaunchedEffect(v.lastHitAt) {
        val h = v.lastHit
        if (v.beatOn && h.length > 1 && h.endsWith("?")) { guess = h; kotlinx.coroutines.delay(700); guess = "" } else guess = ""
    }
    Btn(guess.ifEmpty { "Beatbox" }, { v.beatKey() }, on = v.beatOn || v.beatCard, onColor = if (v.beatOn) C.Pink else C.Yellow, small = true, tight = true, icon = "Kick", tag = "beatbox-key",
        modifier = Modifier.widthIn(min = Floor.KEY.rdp))
}

/**
 * MM-P145: the Beatbox card under the pads. A mouth that snaps on every hit, Listen, and one row per drum: Train (five
 * takes, the dots fill), how often it knew that drum, and the pad it plays.
 */
@Composable
fun BeatboxCard(state: AppState) {
    val v = state.vocal
    Card(Modifier.fillMaxWidth().padding(top = 10.dp).tagged("beatbox-card")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BeatMouth(v.lastHit, v.lastHitAt, v.beatOn, Modifier.width(74.dp).height(62.dp).tagged("beatbox-mouth"))
                Column(Modifier.weight(1f)) {
                    PanelHeading("Beatbox")
                    val acc = v.accuracy
                    T(when {
                        v.training >= 0 -> "Make your ${v.drumNames[v.training].lowercase()} noise: ${v.trainCount} of ${Vocal.TAKES}"
                        !v.trained -> "Train kick, snare and hi-hat: five noises each."
                        acc.isNaN() -> "Trained."
                        else -> "Knew your noises ${(acc * 100).toInt()}% of the time in training." + if (acc < .8f) " Train the weak ones again." else ""
                    }, size = 12.sp, color = C.Cream, weight = FontWeight.Medium, modifier = Modifier.tagged("beatbox-score"))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (v.beatOn) "Listening" else "Listen", { v.switchBeat() }, on = v.beatOn, onColor = C.Pink, enabled = v.trained, small = true, icon = "Mouth", tag = "beatbox-listen")
                // MM-P148: plain about the speaker
                Note("Works on the speaker, but headphones are best. It ignores the app's own sound. Training is silent: the pad lights. Not sure plays nothing (its guess flashes on the Beatbox key).", modifier = Modifier.weight(1f).tagged("beatbox-note"))
            }
            for (d in v.drumNames.indices) DrumRow(state, d)
        }
    }
}

@Composable
private fun DrumRow(state: AppState, d: Int) {
    val v = state.vocal
    val n = v.takesOf(d)
    val now = v.training == d
    val pad = v.padOf(d)
    Row(Modifier.fillMaxWidth().tagged("beatbox-drum-$d"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        T(v.drumNames[d].uppercase() + if (d >= 3) " +" else "", size = 12.sp, color = if (n >= Vocal.TAKES) C.Yellow else C.Dim, family = Block, weight = FontWeight.Black, spacing = .05.em, lines = 1,
            modifier = Modifier.width(64.dp))
        // five dots: the takes in
        Canvas(Modifier.width(54.dp).height(14.dp)) {
            val got = if (now) v.trainCount else n
            for (i in 0 until Vocal.TAKES) {
                val c = Offset(size.width * (i + .5f) / Vocal.TAKES, size.height / 2)
                if (i < got) drawCircle(if (now) Color(0xFFE2493B) else PenPaper, radius = size.height * .36f, center = c)
                drawCircle(PenPaper.copy(alpha = .6f), radius = size.height * .36f, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f))
            }
        }
        val a = v.drumAccuracy.getOrNull(d)
        T(if (a == null || a.isNaN()) "" else "${(a * 100).toInt()}%", size = 11.sp, color = C.Dim, family = Mono, lines = 1, modifier = Modifier.width(36.dp))
        Btn(if (now) "Stop" else if (n > 0) "Retrain" else "Train", { v.train(d) }, on = now, onColor = C.Riot, small = true, tight = true, icon = "Rec", tag = "beatbox-train-$d")
        Btn("Pad ${pad + 1}", { v.nextPad(d) }, small = true, tight = true, icon = "Pads", tag = "beatbox-pad-$d")
    }
}

/** MM-P148: a pad Beatbox lit (a silent training noise, or a hit it played): a pink rim for a moment. Drawn by the pad tile. */
fun DrawScope.beatboxLit(state: AppState, pad: Int) {
    if (state.vocal.litPad != pad) return
    val w = 5.dp.toPx()
    drawRoundRect(C.Pink, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
}

/** A mouth in Tyler's pen: it snaps open, teeth and all, on every hit, red-streaked for a drum and grey for "not sure". */
@Composable
private fun BeatMouth(hit: String, at: Long, on: Boolean, modifier: Modifier) {
    val flash = remember(at) { Animatable(if (at == 0L) 0f else 1f) }
    LaunchedEffect(at) { if (at != 0L) flash.animateTo(0f, tween(260)) }
    Canvas(modifier) { mouth(flash.value, hit.endsWith("?"), on) }
}

private fun DrawScope.mouth(open: Float, unsure: Boolean, on: Boolean) {
    val w = size.width; val h = size.height; val pen = 2.2f
    val cx = w / 2; val cy = h * .58f
    val gape = h * (.08f + .26f * open)
    // lips: a ragged ellipse, its inside dark
    val lips = shakyPath(ellipsePts(cx, cy, w * .44f, gape + h * .06f, 26), 1.6f, 31)
    drawPath(lips, PenMouth)
    if (open > .05f) penStreak(lips, if (unsure) Color(0xFF8A8A8A) else Color(0xFFE2493B), 5f)
    penTeeth(cx - w * .32f, cy - gape - h * .02f, 6, w * .64f / 6, h * .12f + gape * .25f, pen * .7f)
    penInk(lips, pen)
    penEye(cx, h * .17f, h * .14f, pen * .8f)
    if (!on) drawLine(PenPaper.copy(alpha = .5f), Offset(cx - w * .3f, h * .17f), Offset(cx + w * .3f, h * .17f), strokeWidth = pen)
}

/**
 * MM-P119: the delay test and Hear me live, in the Live tab's pool (through LiveMonitorHook). The test says the round
 * trip and its three parts; live play switches on only after a pass on wired headphones.
 */
@Composable
fun LivePlayPanel(state: AppState) {
    val v = state.vocal
    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp).tagged("live-panel")) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PanelHeading("Hear yourself live")
            if (!v.liveCan) {
                Note("This phone has no fast audio input: you hear the pedals on the take.", modifier = Modifier.tagged("live-none"))
                return@Column
            }
            // Fix list E5: the two keys wrap onto two lines when the row is too narrow (HEAR ME LIVE was cut to "..." at 344 dp)
            Wrap(gap = 8.dp) {
                Btn(if (v.testing) "Testing..." else "Delay test", { v.startTest() }, on = v.testing, onColor = C.Yellow, small = true, icon = "Stopwatch", tag = "live-test")
                // MM-P212 (Dec 23): the key shows the measured delay and always answers a tap: on, or a line saying why not
                val ms = if (v.testMs >= 0f) " · ${v.testMs.toInt()} ms" else ""
                Btn((if (v.liveOn) "Live on" else "Hear me live") + ms, { v.switchLive() }, on = v.liveOn, onColor = C.Pink, small = true, icon = "Headphones", tag = "live-switch")
            }
            val ms = v.testMs
            T(if (v.testing) "Listening for two seconds..." else if (ms < 0 && v.testVerdict.isEmpty()) "Plug in wired headphones, then run the delay test."
                else if (ms < 0) v.testVerdict else "${ms.toInt()} ms round trip (${v.testParts}) on ${routeName(v.testRoute)}. ${v.testVerdict}",
                size = 12.sp, color = if (v.testLate) C.Yellow else if (v.testPassed) C.Teal else C.Cream, weight = FontWeight.Medium, modifier = Modifier.tagged("live-result"))
            // MM-P147: where the out part goes, so a 100 ms reading says which part grew
            if (!v.testing && v.testChain.isNotEmpty()) Note("Where the delay goes: " + v.testChain, modifier = Modifier.tagged("live-chain"))
            // MM-P214 (Dec 23): the Mic level (a gain before every effect, -12 to +18 dB) and the input lamp beside it, red when
            // the mic itself reaches full scale (before the effects, so a loud Fuzz never lights it)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).tagged("live-mic-level")) {
                    SliderRow("Mic level", v.micDb, com.tideclock.messmachine.Vocal.MIC_DB_MIN..com.tideclock.messmachine.Vocal.MIC_DB_MAX,
                        { (if (it > 0f) "+" else "") + com.tideclock.messmachine.platform.fmt(it.toDouble(), 1) + " dB" }, { v.setMicLevel(it) }, {}, accent = C.Pink)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    InputLamp(v.liveOn && v.inClip, Modifier.size(16.dp).tagged("live-clip"))
                    T("IN", size = 10.sp, color = C.Dim, family = Mono, lines = 1)
                }
            }
            // MM-P228 (Dec 23): Duck for the live chain: its reverb and echo tails sink while you play or sing
            Box(Modifier.fillMaxWidth().tagged("live-duck")) {
                SliderRow("Duck", state.engineFx.liveDuck, 0f..1f, { if (it < .02f) "off" else "${(it * 100).toInt()}%" },
                    { state.engineFx.moveLiveDuck(it, false) }, { state.engineFx.moveLiveDuck(state.engineFx.liveDuck, true) }, accent = C.Pink)
            }
            if (v.liveOn) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LevelBar(v.liveLevel, Modifier.weight(1f).height(10.dp).tagged("live-meter"))
                    T(if (v.liveGaps == 0 && v.liveSkips == 0) "NO CRACKLES" else "${v.liveGaps} GAPS · ${v.liveSkips} DROPS", size = 10.sp, color = if (v.liveGaps == 0) C.Dim else C.Yellow, family = Mono, lines = 1)
                }
                if (v.liveNote.isNotEmpty()) Note(v.liveNote, modifier = Modifier.tagged("live-note"))
                Note(if (v.liveTaking) "Rec is keeping what you hear live." else "Rec in Pedals or Vox keeps what you hear live.")
            }
        }
    }
}

private fun routeName(r: String): String = when (r) {
    "wired" -> "wired headphones"; "usb" -> "USB headphones"; "bluetooth" -> "Bluetooth"; "speaker" -> "the speaker"; else -> "this phone"
}
