package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Project
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * MM-P23 (Dec 7, Tyler approved): the loop, bar and bank pickers drawn as creatures in Tyler's pen, from the
 * Sequencer Rework mockups. Each creature is one drawing with a row of plain tap targets laid over it, one per
 * segment or ring, carrying the tags and the tap and hold the old keys had. Places are purple, what plays is yellow,
 * the picked one is brighter with a cream outline.
 */

/** Centered text, drawn in a creature. */
private fun DrawScope.creatureLabel(tm: TextMeasurer, text: String, at: Offset, color: Color, size: TextUnit, family: FontFamily, weight: FontWeight = FontWeight.Bold) {
    val lay = tm.measure(text, TextStyle(color = color, fontSize = size, fontFamily = family, fontWeight = weight))
    drawText(lay, topLeft = Offset(at.x - lay.size.width / 2f, at.y - lay.size.height / 2f))
}

// ---------------------------------------------------------------- caterpillar: loops A to H

/**
 * The loops as a caterpillar: a head with spiral eyes and teeth at the left, then one segment per loop with its
 * letter. Fat and purple when the loop holds something, thin paper when empty. The loop you are in is raised with a
 * cream outline; the one playing wiggles with the beat and carries a yellow dot. Tap a segment to pick that loop (at
 * the bar line while playing, as before), hold it for the loop's menu. The segments keep the old keys' tags, loop-0
 * to loop-7.
 */
@Composable
fun Caterpillar(state: AppState, modifier: Modifier = Modifier) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val P = state.project
    val n = Project.NSLOTS
    val used = BooleanArray(n) { P.pats[it].used() }
    val cur = P.cur
    val wait = state.pendingSlot
    val tm = rememberTextMeasurer()
    val letterFace = Archivo  // read here: a resource font can only be loaded while composing
    val headW = 34.dp
    Box(modifier.fillMaxWidth().height(54.dp).tagged("caterpillar")) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val head = headW.toPx()
            val slot = (w - head) / n
            val pen = 1.6.dp.toPx()
            val baseY = h * .58f
            val rxFull = min(slot * .6f, 22.dp.toPx())
            val ryFull = min(h * .3f, 16.dp.toPx())
            // read while drawing, so the wiggle and the dot move without recomposing
            val playSlot = if (state.playing) state.heardPat else -1
            val beat = state.heardStep
            fun cyOf(i: Int): Float = baseY - (if (i == cur) 5.dp.toPx() else 0f) + (if (i == playSlot) (if ((beat / 2) % 2 == 0) -1.5f else 1.5f).dp.toPx() else 0f)
            fun rxOf(i: Int) = if (used[i]) rxFull else rxFull * .66f
            fun ryOf(i: Int) = if (used[i]) ryFull else ryFull * .66f
            // the body, tail first, so each segment overlaps the one behind it
            for (i in n - 1 downTo 0) {
                val cx = head + slot * (i + .5f)
                val cy = cyOf(i)
                val rx = rxOf(i)
                val ry = ryOf(i)
                // two little legs
                val legs = Path().apply {
                    moveTo(cx - rx * .35f, cy + ry * .8f); lineTo(cx - rx * .5f, min(h - 1.dp.toPx(), cy + ry + 5.dp.toPx()))
                    moveTo(cx + rx * .35f, cy + ry * .8f); lineTo(cx + rx * .5f, min(h - 1.dp.toPx(), cy + ry + 5.dp.toPx()))
                }
                penInk(legs, pen)
                val body = shakyPath(ellipsePts(cx, cy, rx, ry, 26), .6.dp.toPx(), i * 31)
                if (used[i]) penStreak(body, Family.Places.color, 4.dp.toPx()) else drawPath(body, PenPaper.copy(alpha = .92f))
                penInk(body, pen)
                creatureLabel(tm, Project.LETTERS[i].toString(), Offset(cx, cy), PenInk, if (used[i]) 14.sp else 11.sp, letterFace, FontWeight.Black)
            }
            // the loop you are in: a cream outline, drawn over its neighbours
            if (cur in 0 until n) {
                val cx = head + slot * (cur + .5f)
                penInk(shakyPath(ellipsePts(cx, cyOf(cur), rxOf(cur) + 3.5.dp.toPx(), ryOf(cur) + 3.dp.toPx(), 30), .5.dp.toPx(), 900), 2.5.dp.toPx(), C.Cream)
            }
            // the loop waiting for the bar line: a dashed yellow ring
            if (wait in 0 until n && wait != cur) {
                val cx = head + slot * (wait + .5f)
                drawOval(Family.Transport.color, topLeft = Offset(cx - rxOf(wait) - 3.dp.toPx(), cyOf(wait) - ryOf(wait) - 3.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size((rxOf(wait) + 3.dp.toPx()) * 2f, (ryOf(wait) + 3.dp.toPx()) * 2f),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
            }
            // the loop playing: a small yellow dot riding on it
            if (playSlot in 0 until n) {
                val cx = head + slot * (playSlot + .5f)
                val dy = cyOf(playSlot) - ryOf(playSlot) - 5.dp.toPx()
                drawCircle(Family.Transport.color, radius = 3.2.dp.toPx(), center = Offset(cx, maxOf(3.5.dp.toPx(), dy)))
                drawCircle(PenInk, radius = 3.2.dp.toPx(), center = Offset(cx, maxOf(3.5.dp.toPx(), dy)), style = Stroke(width = 1.dp.toPx()))
            }
            // the head: paper, antennae, two spiral eyes, a mouth full of teeth
            val hx = head * .5f
            val hy = baseY - 1.dp.toPx()
            val hrx = head * .46f
            val hry = min(h * .36f, 19.dp.toPx())
            val ant = Path().apply {
                moveTo(hx - hrx * .3f, hy - hry * .85f); quadraticBezierTo(hx - hrx * .45f, hy - hry * 1.3f, hx - hrx * .85f, 2.dp.toPx())
                moveTo(hx + hrx * .3f, hy - hry * .85f); quadraticBezierTo(hx + hrx * .45f, hy - hry * 1.3f, hx + hrx * .9f, 3.dp.toPx())
            }
            penInk(ant, pen)
            val face = shakyPath(ellipsePts(hx, hy, hrx, hry, 30), .6.dp.toPx(), 700)
            drawPath(face, PenPaper)
            penInk(face, pen)
            penEye(hx - hrx * .34f, hy - hry * .22f, hrx * .3f, pen * .8f)
            penEye(hx + hrx * .36f, hy - hry * .26f, hrx * .25f, pen * .8f)
            val mx0 = hx - hrx * .62f
            val mx1 = hx + hrx * .62f
            val my = hy + hry * .3f
            val mouth = Path().apply { moveTo(mx0, my); quadraticBezierTo(hx, hy + hry * 1.05f, mx1, my); close() }
            drawPath(mouth, PenMouth)
            penTeeth(mx0, my, 5, (mx1 - mx0) / 5f, hry * .22f, .8.dp.toPx())
            penInk(mouth, pen * .8f)
        }
        Row(Modifier.fillMaxSize()) {
            Spacer(Modifier.width(headW).fillMaxHeight())
            for (i in 0 until n) {
                val L = Project.LETTERS[i]
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .tapOrHold(i, { state.pickLoop(i) }, { if (!state.locked) state.slotMenu = i })
                        .tagged("loop-$i")
                        .semantics { contentDescription = "$L" },  // the letter alone, as the old key read (the design check groups short labels)
                ) {
                    HoldMenu(state.slotMenu == i, "Loop $L", { state.slotMenu = -1 }, listOfNotNull(
                        Triple("Play loop $L", "slotmenu-pick") { state.selectSlot(i) },
                        Triple("Copy to the next empty loop", "slotmenu-copy") { state.copySlotToNextEmpty(i) },
                        Triple("Clear loop $L", "slotmenu-clear") { state.clearSlotAt(i) },
                        if (P.pats[i].hasMotion()) Triple("Clear its auto", "slotmenu-moves") { state.edit { pats[i].motion.clear() } } else null,
                    ))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- inchworm: bars

/**
 * The bars of the loop as an inchworm (MM-P22's bar strip, redrawn): a small head at the left, then one segment per
 * bar with a dot for every step that has something on it. The viewed bar is purple with a cream outline; the worm
 * arches over the bar that is playing, with a yellow dot that moves step by step. Tap a segment to view that bar.
 */
@Composable
fun Inchworm(state: AppState, segs: List<BarSeg>, rootTag: String, tagFor: (Int) -> String, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val tm = rememberTextMeasurer()
    val monoFace = Mono  // read here: a resource font can only be loaded while composing
    val headW = 22.dp
    val tailW = 8.dp
    val n = maxOf(1, segs.size)
    Box(modifier.fillMaxWidth().height(48.dp).tagged(rootTag)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val head = headW.toPx()
            val slot = (w - head - tailW.toPx()) / n
            val pen = 1.6.dp.toPx()
            val base = h - 13.dp.toPx()
            val bh = 14.dp.toPx()
            val now = playingStep(state)  // read while drawing, so the arch and its dot move as the loop plays
            for (s in segs) {
                val i = s.bar
                val x = head + i * slot + 1.dp.toPx()
                val sw = slot - 2.dp.toPx()
                val playing = now >= 0 && now / 16 == i
                val pad = 4.dp.toPx()
                val dotR = min((sw - pad * 2) / 16f * .38f, 1.8.dp.toPx())
                val mid: (Float) -> Offset
                val body: Path
                if (playing) {
                    // the arch: an outer and an inner curve, legs t wide
                    val t = min(sw * .2f, 11.dp.toPx())
                    val co = (base - 2.dp.toPx()) / .75f
                    val ci = (base - 2.dp.toPx() - bh) / .75f
                    val outer = cubicPts(Offset(x, base), Offset(x + 2.dp.toPx(), base - co), Offset(x + sw - 2.dp.toPx(), base - co), Offset(x + sw, base), 18)
                    val inner = cubicPts(Offset(x + sw - t, base), Offset(x + sw - t - 2.dp.toPx(), base - ci), Offset(x + t + 2.dp.toPx(), base - ci), Offset(x + t, base), 14)
                    body = shakyPath(outer + inner, .5.dp.toPx(), i * 41)
                    val cm = (co + ci) / 2f
                    val a0 = Offset(x + t / 2f, base); val a3 = Offset(x + sw - t / 2f, base)
                    val a1 = Offset(x + t / 2f + 2.dp.toPx(), base - cm); val a2 = Offset(x + sw - t / 2f - 2.dp.toPx(), base - cm)
                    mid = { u -> cubicAt(a0, a1, a2, a3, .08f + u * .84f) }
                } else {
                    // a flat segment with a plump dome, standing on two stubby legs
                    val stub = Path().apply {
                        moveTo(x + sw * .2f, base); lineTo(x + sw * .17f, base + 3.dp.toPx())
                        moveTo(x + sw * .8f, base); lineTo(x + sw * .83f, base + 3.dp.toPx())
                    }
                    penInk(stub, pen)
                    val pts = listOf(Offset(x, base), Offset(x + sw, base), Offset(x + sw, base - bh * .8f)) +
                        quadPts(Offset(x + sw, base - bh * .8f), Offset(x + sw / 2f, base - bh - 10.dp.toPx()), Offset(x, base - bh * .8f), 12)
                    body = shakyPath(pts, .5.dp.toPx(), i * 41)
                    mid = { u -> Offset(x + pad + u * (sw - pad * 2), base - bh * .45f) }
                }
                if (s.viewing) penStreak(body, Family.Places.color, 4.dp.toPx()) else drawPath(body, PenPaper)
                if (s.viewing) penInk(body, 4.dp.toPx(), C.Cream)
                penInk(body, pen)
                for (j in 0 until 16) if (s.hits[j]) drawCircle(PenInk, radius = dotR, center = mid((j + .5f) / 16f))
                if (playing) {
                    val at = mid((now % 16 + .5f) / 16f)
                    drawCircle(Family.Transport.color, radius = 3.4.dp.toPx(), center = at)
                    drawCircle(PenInk, radius = 3.4.dp.toPx(), center = at, style = Stroke(width = 1.dp.toPx()))
                }
                creatureLabel(tm, "${i + 1}", Offset(x + sw / 2f, base + 6.5.dp.toPx()), if (s.viewing) C.Cream else C.Dim, 9.sp, monoFace)
            }
            // the head: a paper ball with one spiral eye and a toothy grin
            val r = min(head * .48f, bh * .8f)
            val hx = head - r * .75f
            val hy = base - bh * .55f
            val face = shakyPath(ellipsePts(hx, hy, r, r, 24), .5.dp.toPx(), 333)
            drawPath(face, PenPaper)
            penInk(face, pen)
            penEye(hx - r * .2f, hy - r * .28f, r * .4f, pen * .8f)
            val mouth = Path().apply { moveTo(hx - r * .75f, hy + r * .3f); quadraticBezierTo(hx - r * .1f, hy + r * 1.05f, hx + r * .55f, hy + r * .3f); close() }
            drawPath(mouth, PenMouth)
            penTeeth(hx - r * .75f, hy + r * .3f, 4, r * 1.3f / 4f, r * .25f, .7.dp.toPx())
            // the tail: a little curl after the last bar
            val tx = head + n * slot
            penInk(Path().apply { moveTo(tx - 2.dp.toPx(), base - bh * .5f); quadraticBezierTo(tx + 5.dp.toPx(), base - bh * .6f, tx + 5.dp.toPx(), base) }, pen, PenInk)
        }
        Row(Modifier.fillMaxSize()) {
            Spacer(Modifier.width(headW).fillMaxHeight())
            for (s in segs) {
                Box(Modifier.weight(1f).fillMaxHeight().clickable { onPick(s.bar) }.tagged(tagFor(s.bar)).semantics { contentDescription = "${s.bar + 1}" })
            }
            Spacer(Modifier.width(tailW).fillMaxHeight())
        }
    }
}

// ---------------------------------------------------------------- earthworm: banks 1 to 4

/**
 * The four banks as a small pink earthworm with four rings. The picked bank's ring is purple with a cream outline, a
 * ring whose bank holds sounds has a few freckles, a muted bank is dimmed and crossed out. Tap a ring to pick its
 * bank; hold it to mute the whole bank or bring it back (Nov 21, as the numbers did). [tagFor] keeps each screen's old
 * bank key tags. [picked] is -1 when no bank shows as picked.
 */
@Composable
fun Earthworm(state: AppState, rootTag: String, tagFor: (Int) -> String, picked: Int, enabled: Boolean, modifier: Modifier = Modifier, onPick: (Int) -> Unit = { state.bank = it }) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val kit = state.project.kit
    val loaded = BooleanArray(4) { b -> (0 until Project.BANK).any { kit.getOrElse(b * Project.BANK + it) { "" }.isNotEmpty() } }
    val muted = BooleanArray(4) { state.bankMuted(it) }
    val tm = rememberTextMeasurer()
    val monoFace = Mono  // read here: a resource font can only be loaded while composing
    val headW = 18.dp
    val tailW = 6.dp
    Box(modifier.height(36.dp).tagged(rootTag)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val head = headW.toPx()
            val slot = (w - head - tailW.toPx()) / 4f
            val pen = 1.5.dp.toPx()
            val amp = 1.6.dp.toPx()
            fun cyAt(x: Float): Float = h / 2f + amp * sin((x - head) / slot * PI.toFloat() * .9f + .6f)
            // the body: a pink band along the wave, a round head end, a thin tail
            val bt = h * .26f
            val x0 = 2.dp.toPx()
            val x1 = w - 1.dp.toPx()
            fun taper(x: Float): Float {
                val left = if (x < x0 + bt) sqrt(maxOf(0f, 1f - ((x0 + bt - x) / bt).let { it * it })) else 1f
                val tailStart = x1 - tailW.toPx() - 6.dp.toPx()
                val right = if (x > tailStart) 1f - .7f * ((x - tailStart) / (x1 - tailStart)) else 1f
                return maxOf(.12f, left * right)
            }
            val steps = 40
            val top = (0..steps).map { k -> val x = x0 + (x1 - x0) * k / steps; Offset(x, cyAt(x) - bt * taper(x)) }
            val bottom = (steps downTo 0).map { k -> val x = x0 + (x1 - x0) * k / steps; Offset(x, cyAt(x) + bt * taper(x)) }
            val body = shakyPath(top + bottom, .5.dp.toPx(), 77)
            drawPath(body, WormPink)
            penInk(body, pen)
            // the rings
            for (b in 0 until 4) {
                val cx = head + slot * (b + .5f)
                val cy = cyAt(cx)
                val rx = min(slot * .4f, 20.dp.toPx())
                val ry = h * .33f
                val dim = if (muted[b]) .45f else 1f
                val ring = shakyPath(ellipsePts(cx, cy, rx, ry, 26), .5.dp.toPx(), 200 + b * 37)
                if (b == picked) penStreak(ring, Family.Places.color.copy(alpha = dim), 3.5.dp.toPx()) else drawPath(ring, PenPaper.copy(alpha = .95f * dim))
                penInk(ring, pen, PenInk.copy(alpha = dim))
                if (b == picked) penInk(shakyPath(ellipsePts(cx, cy, rx + 3.dp.toPx(), ry + 2.5.dp.toPx(), 28), .4.dp.toPx(), 260 + b), 2.2.dp.toPx(), C.Cream)
                if (loaded[b]) for ((fx, fy) in listOf(-.58f to -.42f, .62f to .3f, .42f to -.55f)) {
                    drawCircle(PenInk.copy(alpha = dim), radius = 1.2.dp.toPx(), center = Offset(cx + rx * fx, cy + ry * fy))
                }
                creatureLabel(tm, "${b + 1}", Offset(cx, cy), PenInk.copy(alpha = if (muted[b]) .55f else 1f), 12.sp, monoFace)
                if (muted[b]) {
                    // crossed out: two marker strokes in the Record red, as the struck number was
                    val k = .62f
                    drawLine(C.Riot, Offset(cx - rx * k, cy - ry * k), Offset(cx + rx * k, cy + ry * k), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(C.Riot, Offset(cx - rx * k, cy + ry * k), Offset(cx + rx * k, cy - ry * k), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            // one spiral eye on the head end
            penEye(x0 + bt * .9f, cyAt(x0 + bt) - bt * .15f, bt * .55f, pen * .8f)
        }
        Row(Modifier.fillMaxSize()) {
            Spacer(Modifier.width(headW).fillMaxHeight())
            for (b in 0 until 4) {
                // hold a ring: the whole bank muted, or back in (Nov 21, as the bank numbers did)
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .holdFor(b) { state.toggleBankMute(b) }
                        .clickable(enabled = enabled) { onPick(b) }
                        .tagged(tagFor(b))
                        .semantics { contentDescription = "${b + 1}" },  // the number alone, as the old key read (the design check groups short labels)
                )
            }
            Spacer(Modifier.width(tailW).fillMaxHeight())
        }
    }
}
