package com.tideclock.messmachine.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Kids
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * MM-P67 (Kids mode, Tyler's go Dec 13): the whole app becomes one screen. Eight big creature pads from three jars, a
 * stoplight for Play and Stop, one red key that records four bars, three speeds, eight keys that cannot hit a wrong
 * note, and Oops. MM-P69: a microphone creature records a voice while held; it stays on this phone.
 * To leave: hold the X in the corner for three seconds, then a grown-up answers a sum.
 */

private val KID_COLORS = listOf(
    Color(0xFFFF6FB5), Color(0xFF4FD8C4), Color(0xFFB6F04A), Color(0xFFFFD447),
    Color(0xFFFF8A3D), Color(0xFFB98CFF), Color(0xFF6FB7FF), Color(0xFFFF5A5A),
)

@Composable
fun KidsScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    var exiting by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().tagged("kids")) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // jars and speeds, the grown-up X in the corner
            Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for ((j, jar) in Kids.JARS.withIndex()) KidJar(jar.first, j, state.bank == j, Modifier.weight(1f).fillMaxHeight()) { state.kidsJar(j) }
                val bpm = state.project.bpm
                for ((i, sp) in Kids.SPEEDS.withIndex()) KidSpeed(sp.first, i, Kids.SPEEDS.minByOrNull { kotlin.math.abs(it.second - bpm) } == sp, Modifier.weight(.8f).fillMaxHeight()) { state.kidsSpeed(i) }
                // MM-P103: the FAQ guy starts the kids' lesson again
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).background(C.Ink).clickable { state.startKidsLesson() }.tagged("kids-lesson"), contentAlignment = Alignment.Center) {
                    FaqGuy("kids-lesson", size = 34.dp)
                }
                ExitX(Modifier.size(52.dp)) { exiting = true }
            }
            // eight big pads, two rows of four
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (r in 0 until 2) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (c in 0 until 4) { val i = r * 4 + c; KidPad(state, i, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
            // play, record, repeat, oops, the voice
            Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stoplight(state.playing, Modifier.weight(1f).fillMaxHeight()) { state.kidsPlayStop() }
                BigKey("Record", Color(0xFFE53935), state.kidsRecEnd > 0L, "kids-rec", Modifier.weight(1f).fillMaxHeight()) { state.kidsRecord() }
                RepeatKey(state.kidsRepeat, Modifier.weight(1f).fillMaxHeight()) { state.kidsRepeatNext() }
                BigKey("Oops", Color(0xFFFFD447), false, "kids-oops", Modifier.weight(1f).fillMaxHeight()) { state.undo() }
                VoicePad(state, Modifier.weight(1f).fillMaxHeight())
            }
            // the Padiano: eight keys of a scale with no wrong notes, or (MM-P103) four big chord keys with faces
            Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ChordSwitch(state.kidsChords, Modifier.width(52.dp).fillMaxHeight()) { state.kidsChordsSwitch() }
                if (state.kidsChords) for (i in Kids.CHORDS.indices) KidChord(state, i, Modifier.weight(1f).fillMaxHeight())
                else for (i in 0 until 8) KidKey(state, i, Modifier.weight(1f).fillMaxHeight())
            }
        }
        if (state.toast != null) T(state.toast ?: "", size = 18.sp, color = C.Cream, modifier = Modifier.align(Alignment.TopCenter).padding(top = 84.dp, start = 12.dp, end = 12.dp)
            .background(C.Ink, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp).tagged("kids-toast"))
        // MM-P103: the kids' lesson draws on top here (Kids mode replaces the whole app, so App's overlay is not drawn)
        TutorOverlay(state)
        if (exiting) GrownUps(state) { exiting = false }
    }
    // the first time Kids mode shows, the lesson opens by itself
    LaunchedEffect(Unit) { if (!UiFlags.testing && !state.kidsLessonSeen) state.startKidsLesson() }
}

/** A pad: a creature face that squishes while held. Plays on touch, lets go on lift. */
@Composable
private fun KidPad(state: AppState, i: Int, modifier: Modifier) {
    var down by remember { mutableStateOf(false) }
    val col = KID_COLORS[i % KID_COLORS.size]
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(col.copy(alpha = if (down) 1f else .82f))
        .border(if (down) 5.dp else 3.dp, if (down) C.Cream else C.Ink, RoundedCornerShape(18.dp))
        .pointerInput(i) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                down = true; state.kidsPadDown(i)
                waitForUpOrCancellation()
                down = false; state.kidsPadUp(i)
            }
        }.tagged("kids-pad-$i"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) { creatureFace(i, down) }
    }
}

/** Faces: eye count, eye size and mouth change from pad to pad, so each pad is a creature a kid can name. */
private fun DrawScope.creatureFace(i: Int, squish: Boolean) {
    val w = size.width; val h = size.height
    val s = minOf(w, h)
    val cx = w / 2f; val cy = h / 2f
    val eyes = listOf(2, 1, 3, 2, 2, 1, 3, 2)[i % 8]
    val er = s * listOf(.11f, .18f, .08f, .14f, .1f, .2f, .09f, .12f)[i % 8]
    val ey = cy - s * .12f
    val gap = s * .26f
    for (e in 0 until eyes) {
        val ex = cx + (e - (eyes - 1) / 2f) * gap
        drawCircle(Color.White, er * (if (squish) .8f else 1f), Offset(ex, ey))
        drawCircle(Color(0xFF1A1414), er * .45f, Offset(ex + er * .15f, ey + er * .1f))
    }
    val my = cy + s * .2f
    val mw = s * (if (squish) .42f else .32f)
    when (i % 4) {
        0 -> drawArc(Color(0xFF1A1414), 0f, 180f, true, Offset(cx - mw / 2, my - mw / 4), Size(mw, mw / 2))
        1 -> drawOval(Color(0xFF1A1414), Offset(cx - mw / 4, my - mw / 4), Size(mw / 2, if (squish) mw / 2 else mw / 3))
        2 -> { val p = Path().apply { moveTo(cx - mw / 2, my); quadraticTo(cx, my + mw * .45f, cx + mw / 2, my) }; drawPath(p, Color(0xFF1A1414), style = Stroke(s * .045f, cap = StrokeCap.Round)) }
        else -> { drawArc(Color(0xFF1A1414), 0f, 180f, true, Offset(cx - mw / 2, my - mw / 4), Size(mw, mw / 2)); drawRect(Color.White, Offset(cx - mw * .2f, my), Size(mw * .14f, mw * .12f)); drawRect(Color.White, Offset(cx + mw * .06f, my), Size(mw * .14f, mw * .12f)) }
    }
}

@Composable
private fun KidJar(name: String, j: Int, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(if (on) C.Card else C.Ink).border(if (on) 4.dp else 2.dp, if (on) C.Lime else C.Dim, RoundedCornerShape(12.dp))
        .clickable { onTap() }.tagged("kids-jar-$j").padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).aspectRatio(.8f)) {
            val w = size.width; val h = size.height
            drawRoundRect(Hw.Glass, Offset(w * .1f, h * .18f), Size(w * .8f, h * .82f), CornerRadius(w * .18f))
            for (b in 0 until 3) drawCircle(KID_COLORS[(j * 3 + b) % 8], w * .14f, Offset(w * (.32f + .18f * b), h * (.78f - .14f * (b % 2))))
            drawRoundRect(Hw.Brass, Offset(w * .16f, h * .04f), Size(w * .68f, h * .14f), CornerRadius(4f))
        }
        T(name, size = 12.sp, color = if (on) C.Lime else C.Cream, lines = 1)
    }
}

/** Snail, bunny, cheetah: one, two or three speed lines behind a dot. */
@Composable
private fun KidSpeed(name: String, i: Int, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(if (on) C.Card else C.Ink).border(if (on) 4.dp else 2.dp, if (on) C.Yellow else C.Dim, RoundedCornerShape(12.dp))
        .clickable { onTap() }.tagged("kids-speed-$name").padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val w = size.width; val h = size.height
            drawCircle(C.Yellow, h * .22f, Offset(w * .72f, h / 2))
            for (k in 0..i) drawLine(C.Yellow, Offset(w * .15f, h * (.3f + .2f * k)), Offset(w * .48f, h * (.3f + .2f * k)), strokeWidth = h * .08f, cap = StrokeCap.Round)
        }
        // MM-P110 (Dec 16): pictures only; the words were cut off on a phone (the FAQ still names them)
    }
}

@Composable
private fun Stoplight(playing: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF26221E)).border(3.dp, C.Ink, RoundedCornerShape(16.dp))
        .clickable { onTap() }.tagged("kids-play"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val r = minOf(size.width / 2.4f, size.height / 4.6f)
            val cx = size.width / 2
            drawCircle(if (playing) Color(0xFFFF3B30) else Color(0xFF4A1A18), r, Offset(cx, size.height * .27f))
            drawCircle(if (!playing) Color(0xFF34E06A) else Color(0xFF143A20), r, Offset(cx, size.height * .73f))
        }
    }
}

/** A big key with a picture a kid can read (a red dot to record, a curled arrow for Oops) and a small word under it. */
@Composable
private fun BigKey(word: String, col: Color, lit: Boolean, tag: String, modifier: Modifier, onTap: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (lit) col else col.copy(alpha = .55f))
        .border(if (lit) 5.dp else 3.dp, if (lit) C.Cream else C.Ink, RoundedCornerShape(16.dp)).clickable { onTap() }.tagged(tag).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val s = minOf(size.width, size.height); val c = Offset(size.width / 2, size.height / 2)
            if (word == "Record") {
                drawCircle(Color(0xFF1A1414), s * .42f, c)
                drawCircle(if (lit) Color(0xFFFF3B30) else Color(0xFFB71C1C), s * .34f, c)
            } else {
                drawArc(Color(0xFF1A1414), 200f, 250f, false, Offset(c.x - s * .32f, c.y - s * .32f), Size(s * .64f, s * .64f), style = Stroke(s * .11f, cap = StrokeCap.Round))
                val tip = Offset(c.x - s * .30f, c.y - s * .12f)
                drawPath(Path().apply { moveTo(tip.x - s * .16f, tip.y - s * .06f); lineTo(tip.x + s * .12f, tip.y - s * .12f); lineTo(tip.x - s * .02f, tip.y + s * .16f); close() }, Color(0xFF1A1414))
            }
        }
        T(word.uppercase(), size = 12.sp, color = C.Ink, family = Stencil, lines = 1)
    }
}

/** MM-P69: the microphone creature. Hold it to record your voice (a few seconds), tap it to hear it. */
@Composable
private fun VoicePad(state: AppState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val rec = state.kidsVoiceRecording
    val has = state.project.kit.getOrNull(Kids.VOICE_PAD).orEmpty().isNotEmpty()
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(if (rec) Color(0xFFE53935) else Color(0xFF6FB7FF))
        .border(if (rec) 5.dp else 3.dp, if (rec) C.Cream else C.Ink, RoundedCornerShape(16.dp))
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                var held = false
                val job: Job = scope.launch { delay(350); held = true; state.kidsVoiceHold() }
                waitForUpOrCancellation()
                job.cancel()
                if (held) state.kidsVoiceLetGo() else state.kidsVoiceTap()
            }
        }.tagged("kids-voice"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            val w = size.width; val h = size.height; val s = minOf(w, h)
            // a microphone with eyes
            drawRoundRect(Color(0xFF1A1414), Offset(w / 2 - s * .18f, h * .08f), Size(s * .36f, h * .55f), CornerRadius(s * .18f))
            drawCircle(Color.White, s * .07f, Offset(w / 2 - s * .07f, h * .28f)); drawCircle(Color.White, s * .07f, Offset(w / 2 + s * .07f, h * .28f))
            drawLine(Color(0xFF1A1414), Offset(w / 2, h * .63f), Offset(w / 2, h * .85f), strokeWidth = s * .06f)
            drawLine(Color(0xFF1A1414), Offset(w / 2 - s * .18f, h * .88f), Offset(w / 2 + s * .18f, h * .88f), strokeWidth = s * .06f, cap = StrokeCap.Round)
            if (has && !rec) drawCircle(C.Lime, s * .07f, Offset(w * .88f, h * .14f))
        }
    }
}

/** The Padiano: eight tall keys, a rainbow left to right, low to high. */
@Composable
private fun KidKey(state: AppState, i: Int, modifier: Modifier) {
    var down by remember { mutableStateOf(false) }
    val col = KID_COLORS[i % KID_COLORS.size]
    Box(modifier.clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)).background(if (down) col else col.copy(alpha = .7f))
        .border(if (down) 4.dp else 2.dp, if (down) C.Cream else C.Ink, RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
        .pointerInput(i) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                down = true; state.kidsKeyDown(i)
                waitForUpOrCancellation()
                down = false; state.kidsKeyUp(i)
            }
        }.tagged("kids-key-$i"))
}

/** MM-P103, MM-P110: a chord drawn as music, three note heads stacked on one stem (dots read as the stoplight). */
@Composable
private fun ChordSwitch(on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(if (on) C.Card else C.Ink).border(if (on) 4.dp else 2.dp, if (on) C.Lime else C.Dim, RoundedCornerShape(12.dp))
        .clickable { onTap() }.tagged("kids-chords"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val w = size.width; val h = size.height
            val rx = w * .26f; val ry = h * .07f
            val stemX = w * .5f + rx * .85f
            drawLine(if (on) C.Cream else C.Dim, Offset(stemX, h * .1f), Offset(stemX, h * .78f), strokeWidth = w * .07f, cap = StrokeCap.Round)
            for (k in 0 until 3) {
                val c = Offset(w * .5f + (if (k == 1) -rx * .5f else 0f), h * (.78f - .2f * k))
                drawOval(if (on) KID_COLORS[k * 2] else C.Dim, Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2))
                drawOval(C.Ink, Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2), style = Stroke(w * .04f))
            }
        }
    }
}

/** MM-P103: a chord key with a creature face. Its three notes play while it is held. */
@Composable
private fun KidChord(state: AppState, i: Int, modifier: Modifier) {
    var down by remember { mutableStateOf(false) }
    val col = KID_COLORS[(i * 2 + 1) % KID_COLORS.size]
    Column(modifier.clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)).background(if (down) col else col.copy(alpha = .75f))
        .border(if (down) 4.dp else 2.dp, if (down) C.Cream else C.Ink, RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
        .pointerInput(i) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                down = true; state.kidsChordDown(i)
                waitForUpOrCancellation()
                down = false; state.kidsChordUp(i)
            }
        }.tagged("kids-chord-$i").padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) { creatureFace(listOf(0, 3, 4, 6)[i % 4], down) }
        T(Kids.CHORDS[i].first, size = 14.sp, color = C.Ink, family = Stencil, lines = 1)
    }
}

/** MM-P103: Repeat. A dot and its echoes: none off, one for eighths, two for sixteenths. */
@Composable
private fun RepeatKey(level: Int, modifier: Modifier, onTap: () -> Unit) {
    val col = Color(0xFF4FD8C4)
    val lit = level > 0
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (lit) col else col.copy(alpha = .55f))
        .border(if (lit) 5.dp else 3.dp, if (lit) C.Cream else C.Ink, RoundedCornerShape(16.dp)).clickable { onTap() }.tagged("kids-repeat").padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val s = minOf(size.width, size.height); val cy = size.height / 2
            val x0 = size.width / 2 - s * .22f * level
            drawCircle(Color(0xFF1A1414), s * .2f, Offset(x0, cy))
            for (k in 1..level) drawCircle(Color(0xFF1A1414).copy(alpha = 1f - .3f * k), s * (.2f - .04f * k), Offset(x0 + s * .4f * k, cy))
            if (level == 0) drawCircle(Color(0xFF1A1414), s * .3f, Offset(x0, cy), style = Stroke(s * .05f))
        }
        T("REPEAT", size = 12.sp, color = C.Ink, family = Stencil, lines = 1)
    }
}

/** The X in the corner: held for three seconds it opens the grown-ups' sum. A ring fills while it is held. */
@Composable
private fun ExitX(modifier: Modifier, onOpen: () -> Unit) {
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    Box(modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false).consume()
            val job = scope.launch {
                fill.snapTo(0f)
                fill.animateTo(1f, tween(if (UiFlags.testing) 30 else 3000, easing = LinearEasing))
                onOpen()
            }
            waitForUpOrCancellation()
            if (fill.value < 1f) { job.cancel(); scope.launch { fill.snapTo(0f) } }
        }
    }.tagged("kids-exit"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension
            drawCircle(C.Ink, s / 2)
            drawArc(C.Lime, -90f, 360f * fill.value, false, Offset(3f, 3f), Size(s - 6f, s - 6f), style = Stroke(5.dp.toPx()))
            val a = s * .3f; val c = s / 2
            drawLine(C.Dim, Offset(c - a / 2, c - a / 2), Offset(c + a / 2, c + a / 2), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            drawLine(C.Dim, Offset(c + a / 2, c - a / 2), Offset(c - a / 2, c + a / 2), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

/** The grown-ups' sum, then Back to Mess Machine, Leave and clear, or Stay. */
@Composable
private fun BoxScope.GrownUps(state: AppState, onStay: () -> Unit) {
    var seed by remember { mutableStateOf(state.nowMs()) }
    val (a, b) = Kids.sum(seed)
    var typed by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .75f)).pointerInput(Unit) { detectTapGestures { } }.tagged("kids-grownups"), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 380.dp).padding(16.dp).background(C.Ink).border(3.dp, C.Yellow).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!ok) {
                T("GROWN-UPS", size = 12.sp, color = C.Yellow)
                T("What is $a + $b?", size = 24.sp, color = C.Cream, modifier = Modifier.tagged("kids-sum"))
                T(typed.ifEmpty { " " }, size = 28.sp, color = C.Lime, family = Mono, modifier = Modifier.tagged("kids-typed"))
                for (row in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "OK"))) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (k in row) Btn(k, {
                            when (k) {
                                "C" -> typed = ""
                                "OK" -> if (typed.toIntOrNull() == a + b) ok = true else { typed = ""; seed = state.nowMs() + 977 }
                                else -> if (typed.length < 2) typed += k
                            }
                        }, tag = if (k == "OK") "kids-sum-ok" else if (k == "C") "kids-sum-clear" else "kids-num-$k", modifier = Modifier.weight(1f))
                    }
                }
                Btn("Stay in Kids mode", { onStay() }, small = true, tag = "kids-stay", modifier = Modifier.fillMaxWidth())
            } else {
                T("GROWN-UPS", size = 12.sp, color = C.Yellow)
                Btn("Back to Mess Machine", { state.switchKids(false) }, on = true, onColor = C.Lime, tag = "kids-leave", modifier = Modifier.fillMaxWidth())
                Btn("Leave and clear Kids mode", { state.clearKids() }, tier = Tier.Danger, tag = "kids-leave-clear", modifier = Modifier.fillMaxWidth())
                Btn("Stay in Kids mode", { onStay() }, small = true, tag = "kids-stay", modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
