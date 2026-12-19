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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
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
    var from by remember { mutableStateOf<Rect?>(null) }
    val target = remember(t.id, state.tutStep, state.version, state.tab, state.overlay) { try { step.target(state) } catch (_: Exception) { null } }
    val dragTag = remember(t.id, state.tutStep, state.version) { try { step.drag?.invoke(state) } catch (_: Exception) { null } }
    LaunchedEffect(t.id, state.tutStep, target, dragTag) {
        do {
            state.tutTick()
            ring = target?.let { TutHi.rects[it] }?.takeIf { it.width > 1f && it.height > 1f }
            from = dragTag?.let { TutHi.rects[it] }?.takeIf { it.width > 1f && it.height > 1f }
            if (!UiFlags.testing) delay(150)
        } while (!UiFlags.testing)
    }
    val pulse by rememberInfiniteTransition(label = "tut").animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "tutp")
    // review fix (Dec 19): a drag step shows a dashed ghost hand going from the thing to drag to where it goes, every 1.2 s
    val slide by rememberInfiniteTransition(label = "tutd").animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "tutdp")
    Box(Modifier.fillMaxSize().onGloballyPositioned { me = it.boundsInRoot() }) {
        val r = ring
        if (r != null) Canvas(Modifier.fillMaxSize()) {
            val pad = 6.dp.toPx() + pulse * 4.dp.toPx()
            drawRoundRect(C.Yellow, Offset(r.left - me.left - pad, r.top - me.top - pad), Size(r.width + pad * 2, r.height + pad * 2),
                CornerRadius(6.dp.toPx()), style = Stroke(3.dp.toPx() + pulse * 2.dp.toPx()))
            val fr = from
            if (fr != null) ghostHand(fr.center - me.topLeft, r.center - me.topLeft, slide)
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

/**
 * A dashed ghost hand dragging from [a] to [b]: it fades in at [a], slides with an easing, and fades out on [b], the path
 * it takes dashed behind it. [t] runs 0 to 1 and starts over.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.ghostHand(a: Offset, b: Offset, t: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
    drawLine(C.Cream.copy(alpha = .55f), a, b, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash)
    val e = FastOutSlowInEasing.transform((t / .8f).coerceIn(0f, 1f))
    val alpha = when { t < .12f -> t / .12f; t > .85f -> (1f - t) / .15f; else -> 1f }.coerceIn(0f, 1f)
    val tip = a + (b - a) * e
    val u = 1.dp.toPx()
    // a pointing finger (its tip on the path) and the palm under it, white and see-through, with a dashed outline
    val hand = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(tip.x - 6f * u, tip.y - 2f * u, tip.x + 6f * u, tip.y + 22f * u, 6f * u, 6f * u))
        addOval(Rect(tip.x - 14f * u, tip.y + 14f * u, tip.x + 16f * u, tip.y + 40f * u))
    }
    drawPath(hand, Color.White.copy(alpha = .35f * alpha))
    drawPath(hand, C.Cream.copy(alpha = alpha), style = Stroke(2.5f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * u, 4f * u))))
}

/** The lessons, by group. Each runs on a practice mess; yours comes back when it ends. */
@Composable
fun LearnScreen(state: AppState) {
    ScrollPane(hPad = 14.dp, vPad = 0.dp) {
        Btn("Speed guide: the whole app in a minute", { state.startSpeedGuide() }, small = true, color = C.Teal, tag = "learn-speed", modifier = Modifier.padding(bottom = 12.dp))
        // MM-P66 (Tyler's go, Dec 13): the lesson jars are the level meter now, one jar per level, Skip ahead under them
        // (MM-P59's bonus packs wait, Tyler, Dec 9)
        LevelJars(state)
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

/**
 * MM-P59: the bonus packs lesson jars open, in order. Empty until Tyler picks which new packs are rewards (packs that
 * installs have today stay unlocked for everyone).
 */
val REWARD_PACKS: List<String> = emptyList()
