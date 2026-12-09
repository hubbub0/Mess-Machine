package com.tideclock.messmachine.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Tutorials
import kotlinx.coroutines.delay


/**
 * The lesson on top of everything: a pulsing ring round the control the step means (taps go straight through to
 * it) and a card with the step, on the half of the screen away from the ring.
 */
@Composable
fun BoxScope.TutorOverlay(state: AppState) {
    val t = state.tut ?: return
    val step = t.steps.getOrNull(state.tutStep) ?: return
    var me by remember { mutableStateOf(Rect.Zero) }
    var ring by remember { mutableStateOf<Rect?>(null) }
    val target = remember(t.id, state.tutStep, state.version, state.tab, state.overlay) { try { step.target(state) } catch (_: Exception) { null } }
    LaunchedEffect(t.id, state.tutStep, target) {
        do {
            state.tutTick()
            ring = target?.let { TutHi.rects[it] }?.takeIf { it.width > 1f && it.height > 1f }
            if (!UiFlags.testing) delay(150)
        } while (!UiFlags.testing)
    }
    val pulse by rememberInfiniteTransition(label = "tut").animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "tutp")
    Box(Modifier.fillMaxSize().onGloballyPositioned { me = it.boundsInRoot() }) {
        val r = ring
        if (r != null) Canvas(Modifier.fillMaxSize()) {
            val pad = 6.dp.toPx() + pulse * 4.dp.toPx()
            drawRoundRect(C.Yellow, Offset(r.left - me.left - pad, r.top - me.top - pad), Size(r.width + pad * 2, r.height + pad * 2),
                CornerRadius(6.dp.toPx()), style = Stroke(3.dp.toPx() + pulse * 2.dp.toPx()))
        }
        val low = r != null && (r.center.y - me.top) > (me.height * .55f)
        // MM-P61 (Dec 9): What the FAQ says each step out loud; leaving the lesson stops him
        androidx.compose.runtime.LaunchedEffect(t.id, state.tutStep) { state.speakLine(step.text) }
        androidx.compose.runtime.DisposableEffect(t.id) { onDispose { state.stopSpeaking() } }
        Column(
            Modifier.align(if (low) Alignment.TopCenter else Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (low) 64.dp else 12.dp)
                .background(C.Ink).border(3.dp, C.Yellow).padding(12.dp).tagged("tut-card"),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FaqGuy(t.id to state.tutStep, modifier = Modifier.padding(end = 10.dp), talkMs = talkMsFor(step.text))
                T(t.title.uppercase(), size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.weight(1f))
                T("${state.tutStep + 1} of ${t.steps.size}", size = 12.sp, color = C.Dim, family = Mono)
            }
            T(step.text, size = 15.sp, color = C.Cream, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp).tagged("tut-text"))
            if (target != null && r == null) Note("It's on another page or off screen: scroll or switch to find it.", modifier = Modifier.padding(bottom = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.tutStep > 0) Btn("Back", { state.tutBack() }, small = true, tier = Tier.Quiet, tag = "tut-back")
                Btn("Skip step", { state.tutSkip() }, small = true, tier = Tier.Quiet, tag = "tut-skip")
                Btn("Stop lesson", { state.endTutorial(false) }, small = true, tag = "tut-stop")
            }
        }
    }
}

/** The lessons, by group. Each runs on a practice mess; yours comes back when it ends. */
@Composable
fun LearnScreen(state: AppState) {
    val total = Tutorials.all.size
    val done = Tutorials.all.count { it.id in state.tutsDone } + if (state.speedGuideDone) 1 else 0
    ScrollPane(hPad = 14.dp, vPad = 0.dp) {
        Btn("Speed guide: the whole app in a minute", { state.startSpeedGuide() }, small = true, color = C.Teal, tag = "learn-speed", modifier = Modifier.padding(bottom = 12.dp))
        // MM-P59 (Dec 9, Tyler: "somehow incentivize doing the tutorial"): every lesson done drops a sound into a jar;
        // a full jar (3 lessons, the Speed guide counting as one) unlocks a bonus pack
        LessonJars(state, done, total)
        for (g in Tutorials.all.map { it.group }.distinct()) {
            PanelHeading(g, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
            for (t in Tutorials.all.filter { it.group == g }) {
                val isDone = t.id in state.tutsDone
                // MM-P57: the panel's plate with a brass rule (Card), body text at the normal size
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            T((if (isDone) "✓ " else "") + t.title, size = 17.sp, color = if (isDone) C.Teal else C.Cream)
                            T(t.blurb + " " + t.steps.size + " steps.", size = 14.sp, color = C.Dim, weight = androidx.compose.ui.text.font.FontWeight.Medium)
                        }
                        // MM-P58 (Dec 9, Tyler: "make those something fun... a stoplight with a green light"): GO with its
                        // green lamp lit; a lesson already done reads Again, lamp off
                        if (isDone) Btn("Again", { state.startTutorial(t) }, small = true, on = false, tag = "learn-${t.id}")
                        else Btn("Go", { state.startTutorial(t) }, small = true, on = true, onColor = C.Lime, tag = "learn-${t.id}", icon = "Go")
                    }
                }
            }
        }
        T(" ", size = 30.sp)
    }
}

/** MM-P59 (Dec 9): the lesson jars: one sound drops in per lesson done; three fill a jar, and a full jar opens a bonus pack. */
@Composable
fun LessonJars(state: AppState, done: Int, total: Int) {
    val jars = (total + 1 + 2) / 3
    Card(Modifier.fillMaxWidth().tagged("learn-jars")) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PanelHeading("Lesson jars", modifier = Modifier.weight(1f))
                T("$done of ${total + 1}", size = 13.sp, color = C.Dim, family = Mono)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (j in 0 until jars) {
                    val fill = (done - j * 3).coerceIn(0, 3)
                    Canvas(Modifier.weight(1f).height(44.dp)) { lessonJar(fill) }
                }
            }
            val packs = state.rewardPacksOpen(done)
            T(when {
                REWARD_PACKS.isEmpty() -> "Fill a jar: bonus packs are on their way."
                packs >= REWARD_PACKS.size -> "Every bonus pack is yours."
                else -> "${3 - done % 3} more to open ${REWARD_PACKS[packs]}."
            }, size = 14.sp, color = C.Cream, weight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** One lesson jar: glass, a lid, and up to three sound blobs settled in it. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.lessonJar(fill: Int) {
    val w = size.width; val h = size.height
    val jw = minOf(w * .8f, h * .8f)
    val x0 = (w - jw) / 2f
    val glass = androidx.compose.ui.geometry.Size(jw, h * .78f)
    drawRoundRect(Hw.Glass, topLeft = Offset(x0, h * .2f), size = glass, cornerRadius = CornerRadius(jw * .2f))
    val blob = listOf(C.Pink, C.Teal, C.Lime)
    for (i in 0 until fill) {
        val r = jw * .17f
        drawCircle(blob[i], r, Offset(x0 + jw * (.3f + .2f * i), h * .2f + glass.height - r * (1.2f + (i % 2) * 1.1f)))
    }
    drawRoundRect(Hw.MetalHi, topLeft = Offset(x0, h * .2f), size = glass, cornerRadius = CornerRadius(jw * .2f), style = Stroke(1.5.dp.toPx()))
    drawRoundRect(Hw.Brass, topLeft = Offset(x0 + jw * .1f, h * .06f), size = androidx.compose.ui.geometry.Size(jw * .8f, h * .14f), cornerRadius = CornerRadius(3.dp.toPx()))
}

/**
 * MM-P59: the bonus packs lesson jars open, in order. Empty until Tyler picks which new packs are rewards (packs that
 * installs have today stay unlocked for everyone).
 */
val REWARD_PACKS: List<String> = emptyList()
