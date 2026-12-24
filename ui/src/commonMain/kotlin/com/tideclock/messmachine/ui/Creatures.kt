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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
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
    // MM-P136 (Dec 18): a bit bigger, with bristles on every segment
    Box(modifier.fillMaxWidth().height(62.dp).tagged("caterpillar")) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val head = headW.toPx()
            val slot = (w - head) / n
            val pen = 1.6.dp.toPx()
            val baseY = h * .58f
            // read while drawing, so the wiggle and the dot move without recomposing
            val playSlot = if (state.playing) state.heardPat else -1
            val beat = state.heardStep
            fun cyOf(i: Int): Float = baseY - (if (i == cur) 5.dp.toPx() else 0f) + (if (i == playSlot) (if ((beat / 2) % 2 == 0) -1.5f else 1.5f).dp.toPx() else 0f)
            // Dec 9 (MM-P42, Tyler: "he needs to be a full-blown caterpillar"): each loop is a group of three chunky
            // segments with an open gap before the next group, all the same size; a loop with notes is purple, an empty
            // one keeps a light green hue. The letter sits in the middle segment.
            val gapW = slot * .1f
            val segR = min((slot - gapW) / 4.2f, h * .3f)
            fun segFill(i: Int) = if (used[i]) null else CaterGreen
            for (i in n - 1 downTo 0) {
                val gx0 = head + slot * i + gapW / 2f
                val cy = cyOf(i)
                for (k in 2 downTo 0) {
                    val cx = gx0 + segR * (1.2f + k * 1.4f)
                    val ry = segR * (if (k == 1) 1.08f else .98f)
                    val legs = Path().apply {
                        moveTo(cx - segR * .3f, cy + ry * .8f); lineTo(cx - segR * .42f, min(h - 1.dp.toPx(), cy + ry + 4.dp.toPx()))
                        moveTo(cx + segR * .3f, cy + ry * .8f); lineTo(cx + segR * .42f, min(h - 1.dp.toPx(), cy + ry + 4.dp.toPx()))
                    }
                    penInk(legs, pen)
                    val seg = shakyPath(ellipsePts(cx, cy, segR * .92f, ry, 22), .5.dp.toPx(), i * 31 + k * 7)
                    val fill = segFill(i)
                    if (fill == null) penStreak(seg, Family.Places.color, 4.dp.toPx()) else drawPath(seg, fill)
                    penInk(seg, pen)
                    // two short bristles on top of each segment, leaning back like a real caterpillar's
                    for (b in 0 until 2) {
                        val bx = cx + segR * (b - .5f) * .7f
                        val by = cy - ry * .9f
                        val hair = Path().apply { moveTo(bx, by); quadraticBezierTo(bx - segR * .1f, by - segR * .4f, bx - segR * .32f, by - segR * .62f) }
                        penInk(hair, pen * .7f)
                    }
                }
                creatureLabel(tm, Project.LETTERS[i].toString(), Offset(gx0 + segR * 2.6f, cy), PenInk, 14.sp, letterFace, FontWeight.Black)
            }
            fun groupBox(i: Int, grow: Float): Pair<Offset, androidx.compose.ui.geometry.Size> {
                val gx0 = head + slot * i + gapW / 2f
                return Offset(gx0 + segR * .2f - grow, cyOf(i) - segR * 1.1f - grow) to androidx.compose.ui.geometry.Size(segR * 4.8f + grow * 2, segR * 2.2f + grow * 2)
            }
            // the loop you are in: a cream outline round its whole group
            if (cur in 0 until n) {
                val (tl, sz) = groupBox(cur, 3.dp.toPx())
                penInk(shakyPath(ellipsePts(tl.x + sz.width / 2f, tl.y + sz.height / 2f, sz.width / 2f, sz.height / 2f, 34), .5.dp.toPx(), 900), 2.5.dp.toPx(), C.Cream)
            }
            // the loop waiting for the bar line: a dashed yellow ring
            if (wait in 0 until n && wait != cur) {
                val (tl, sz) = groupBox(wait, 3.dp.toPx())
                drawOval(Family.Transport.color, topLeft = tl, size = sz,
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
            }
            // the loop playing: a small yellow dot riding on it
            if (playSlot in 0 until n) {
                val cx = head + slot * playSlot + gapW / 2f + segR * 2.6f
                val dy = cyOf(playSlot) - segR * 1.1f - 4.dp.toPx()
                drawCircle(Family.Transport.color, radius = 3.2.dp.toPx(), center = Offset(cx, maxOf(3.5.dp.toPx(), dy)))
                drawCircle(PenInk, radius = 3.2.dp.toPx(), center = Offset(cx, maxOf(3.5.dp.toPx(), dy)), style = Stroke(width = 1.dp.toPx()))
            }
            // the head: a round green head, antennae, two plain eyes and three simple teeth (MM-P42: simpler at this size)
            val hx = head * .5f
            val hy = baseY - 1.dp.toPx()
            val hrx = head * .48f
            val hry = min(h * .38f, 20.dp.toPx())
            val ant = Path().apply {
                moveTo(hx - hrx * .3f, hy - hry * .85f); quadraticBezierTo(hx - hrx * .45f, hy - hry * 1.3f, hx - hrx * .85f, 2.dp.toPx())
                moveTo(hx + hrx * .3f, hy - hry * .85f); quadraticBezierTo(hx + hrx * .45f, hy - hry * 1.3f, hx + hrx * .9f, 3.dp.toPx())
            }
            penInk(ant, pen)
            drawCircle(PenInk, 2.dp.toPx(), Offset(hx - hrx * .85f, 2.dp.toPx())); drawCircle(PenInk, 2.dp.toPx(), Offset(hx + hrx * .9f, 3.dp.toPx()))
            val face = shakyPath(ellipsePts(hx, hy, hrx, hry, 30), .6.dp.toPx(), 700)
            drawPath(face, CaterGreen)
            penInk(face, pen)
            for ((ex, er) in listOf(-.34f to .24f, .34f to .24f)) {
                drawCircle(PenPaper, hrx * er, Offset(hx + hrx * ex, hy - hry * .25f))
                drawCircle(PenInk, hrx * er, Offset(hx + hrx * ex, hy - hry * .25f), style = Stroke(pen * .8f))
                drawCircle(PenInk, hrx * er * .42f, Offset(hx + hrx * ex + hrx * er * .2f, hy - hry * .22f))
            }
            val mx0 = hx - hrx * .5f
            val mx1 = hx + hrx * .5f
            val my = hy + hry * .3f
            val mouth = Path().apply { moveTo(mx0, my); quadraticBezierTo(hx, hy + hry * .95f, mx1, my); close() }
            drawPath(mouth, PenMouth)
            penTeeth(mx0, my, 3, (mx1 - mx0) / 3f, hry * .2f, .8.dp.toPx())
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
                    ), Family.Transport)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- inchworm: bars

/**
 * The bars of the loop as an inchworm (MM-P22's bar strip, redrawn): a small head at the left, then one segment per
 * bar with four belly plates, one per beat, inked where the beat has something (MM-P136). The viewed bar is purple with a cream outline; the worm
 * arches over the bar that is playing, with a yellow dot that moves step by step. Tap a segment to view that bar.
 */
@Composable
fun Inchworm(state: AppState, segs: List<BarSeg>, rootTag: String, tagFor: (Int) -> String, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val tm = rememberTextMeasurer()
    val monoFace = Mono  // read here: a resource font can only be loaded while composing
    // MM-P43 (Dec 9): a bigger head, a thicker body rounded underneath, the bar numbers inside it
    val headW = 32.dp
    val tailW = 8.dp
    val n = maxOf(1, segs.size)
    // MM-P136 (Dec 18, Tyler: "these guys can get a little bit bigger... all the dots in him seem a little bit weird"):
    // taller, and the body shows the bar's four beats as four belly plates (dark where the beat has something) in place
    // of sixteen tiny step dots
    Box(modifier.fillMaxWidth().height(60.dp).tagged(rootTag)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val head = headW.toPx()
            val slot = (w - head - tailW.toPx()) / n
            val pen = 1.6.dp.toPx()
            val base = h - 5.dp.toPx()
            val bh = 25.dp.toPx()
            val now = playingStep(state)  // read while drawing, so the arch and its dot move as the loop plays
            for (s in segs) {
                val i = s.bar
                val x = head + i * slot + 1.dp.toPx()
                val sw = slot - 2.dp.toPx()
                val playing = now >= 0 && now / 16 == i
                val pad = 4.dp.toPx()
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
                    // a plump capsule, rounded top and bottom
                    val cyB = base - bh * .55f
                    val pts = quadPts(Offset(x + bh * .4f, base - bh * .05f), Offset(x, cyB), Offset(x + bh * .4f, base - bh * 1.05f), 6) +
                        quadPts(Offset(x + bh * .4f, base - bh * 1.05f), Offset(x + sw / 2f, base - bh - 6.dp.toPx()), Offset(x + sw - bh * .4f, base - bh * 1.05f), 10) +
                        quadPts(Offset(x + sw - bh * .4f, base - bh * 1.05f), Offset(x + sw, cyB), Offset(x + sw - bh * .4f, base - bh * .05f), 6) +
                        quadPts(Offset(x + sw - bh * .4f, base - bh * .05f), Offset(x + sw / 2f, base + 3.dp.toPx()), Offset(x + bh * .4f, base - bh * .05f), 10)
                    body = shakyPath(pts, .5.dp.toPx(), i * 41)
                    mid = { u -> Offset(x + pad + u * (sw - pad * 2), base - bh * .24f) }
                }
                if (s.viewing) penStreak(body, Family.Places.color, 4.dp.toPx()) else drawPath(body, PenPaper)
                if (s.viewing) penInk(body, 4.dp.toPx(), C.Cream)
                penInk(body, pen)
                // the four beats as belly plates: inked where the beat has a hit or a note, an empty outline where not
                val plW = min((sw - pad * 2) / 4f * .62f, 16.dp.toPx())
                val plH = min(bh * .36f, 9.dp.toPx())
                for (q in 0 until 4) {
                    val c = mid((q + .5f) / 4f)
                    val any = (0 until 4).any { s.hits[q * 4 + it] }
                    val plate = shakyPath(ellipsePts(c.x, c.y, plW / 2f, plH / 2f, 16), .35.dp.toPx(), i * 53 + q * 11)
                    if (any) { drawPath(plate, PenInk); penInk(plate, pen * .6f, if (s.viewing) C.Cream else PenInk) }
                    else penInk(plate, pen * .6f, PenInk.copy(alpha = .35f))
                }
                if (playing) {
                    val at = mid((now % 16 + .5f) / 16f)
                    drawCircle(Family.Transport.color, radius = 3.4.dp.toPx(), center = at)
                    drawCircle(PenInk, radius = 3.4.dp.toPx(), center = at, style = Stroke(width = 1.dp.toPx()))
                }
                // the number inside the body, like the earthworm's and the caterpillar's
                creatureLabel(tm, "${i + 1}", Offset(x + sw / 2f, if (playing) base - bh * 1.6f else base - bh * .74f), if (s.viewing) C.Cream else PenInk, 14.sp, monoFace, FontWeight.Black)
            }
            // the head: a paper ball with one spiral eye and a toothy grin
            val r = min(head * .5f, bh * 1.05f)
            val hx = head - r * .85f
            val hy = base - bh * .6f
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
 * The four banks as an earthworm whose body is one joined bar, split into four bands by thin light lines (MM-P134).
 * The picked bank's band is purple with a cream edge, a band whose bank holds sounds has a few freckles, a muted bank
 * is dimmed and crossed out. Tap a band to pick its bank; hold it to mute the whole bank or bring it back (Nov 21, as the numbers did). [tagFor] keeps each screen's old
 * bank key tags. [picked] is -1 when no bank shows as picked.
 */
@Composable
fun Earthworm(state: AppState, rootTag: String, tagFor: (Int) -> String, picked: Int, enabled: Boolean, modifier: Modifier = Modifier, onPick: (Int) -> Unit = { if (it == 0 || !state.huntLocked(com.tideclock.messmachine.engine.Hunt.Gate.BANKS)) state.bank = it }) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val kit = state.project.kit
    val loaded = BooleanArray(4) { b -> (0 until Project.BANK).any { kit.getOrElse(b * Project.BANK + it) { "" }.isNotEmpty() } }
    val muted = BooleanArray(4) { state.bankMuted(it) }
    val tm = rememberTextMeasurer()
    val monoFace = Mono  // read here: a resource font can only be loaded while composing
    val headW = 18.dp
    val tailW = 6.dp
    Box(modifier.height(44.dp).tagged(rootTag)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val head = headW.toPx()
            val slot = (w - head - tailW.toPx()) / 4f
            val pen = 1.5.dp.toPx()
            val amp = 1.6.dp.toPx()
            fun cyAt(x: Float): Float = h / 2f + amp * sin((x - head) / slot * PI.toFloat() * .9f + .6f)
            // MM-P134 (Tyler's go, Dec 18: "rather than all be separated... connected without the dark lines in between
            // them, made a little bit taller... a slight line between them"): one taller joined body, the four banks
            // split by thin light lines instead of four inked rings
            val bt = h * .4f
            val x0 = 2.dp.toPx()
            val x1 = w - 1.dp.toPx()
            fun taper(x: Float): Float {
                val left = if (x < x0 + bt) sqrt(maxOf(0f, 1f - ((x0 + bt - x) / bt).let { it * it })) else 1f
                val tailStart = x1 - tailW.toPx() - 6.dp.toPx()
                val right = if (x > tailStart) 1f - .7f * ((x - tailStart) / (x1 - tailStart)) else 1f
                return maxOf(.12f, left * right)
            }
            val steps = 48
            val top = (0..steps).map { k -> val x = x0 + (x1 - x0) * k / steps; Offset(x, cyAt(x) - bt * taper(x)) }
            val bottom = (steps downTo 0).map { k -> val x = x0 + (x1 - x0) * k / steps; Offset(x, cyAt(x) + bt * taper(x)) }
            val body = shakyPath(top + bottom, .5.dp.toPx(), 77)
            drawPath(body, WormBrown)
            clipPath(body) {
                for (b in 0 until 4) {
                    val sx = head + slot * b
                    val seg = Path().apply { addRect(androidx.compose.ui.geometry.Rect(sx, 0f, sx + slot, h)) }
                    val dim = if (muted[b]) .45f else 1f
                    if (b == picked) penStreak(seg, Family.Places.color.copy(alpha = dim), 3.5.dp.toPx())
                    else drawPath(seg, WormBand.copy(alpha = .55f * dim))
                    if (muted[b]) drawPath(seg, PenInk.copy(alpha = .4f))
                    // a few soft creases across each band, so it still reads as a worm
                    for (k in 1..3) {
                        val cx = sx + slot * k / 4f
                        val cy = cyAt(cx)
                        drawLine(PenInk.copy(alpha = .16f * dim), Offset(cx, cy - bt * .7f), Offset(cx + 1.dp.toPx(), cy + bt * .7f), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                // the slight light lines between the banks
                for (b in 1 until 4) {
                    val dx = head + slot * b
                    val cy = cyAt(dx)
                    drawLine(PenPaper.copy(alpha = .55f), Offset(dx, cy - bt * 1.1f), Offset(dx, cy + bt * 1.1f), strokeWidth = 1.2.dp.toPx())
                }
            }
            penInk(body, pen)
            for (b in 0 until 4) {
                val cx = head + slot * (b + .5f)
                val cy = cyAt(cx)
                val dim = if (muted[b]) .45f else 1f
                if (b == picked) {
                    // the picked bank: a cream edge round its own stretch of the body
                    clipRect(head + slot * b - 1.dp.toPx(), 0f, head + slot * (b + 1) + 1.dp.toPx(), h) { penInk(body, 3.dp.toPx(), C.Cream) }
                    for (ex in listOf(head + slot * b, head + slot * (b + 1))) {
                        val ey = cyAt(ex); val half = bt * taper(ex) * .92f
                        drawLine(C.Cream, Offset(ex, ey - half), Offset(ex, ey + half), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                if (loaded[b]) for ((fx, fy) in listOf(-.62f to -.45f, .66f to .35f, .46f to -.58f)) {
                    drawCircle(PenInk.copy(alpha = dim), radius = 1.2.dp.toPx(), center = Offset(cx + slot * .42f * fx, cy + bt * fy))
                }
                creatureLabel(tm, "${b + 1}", Offset(cx, cy), (if (b == picked) C.Cream else PenInk).copy(alpha = if (muted[b]) .55f else 1f), 16.sp, monoFace, FontWeight.Black)
                if (muted[b]) {
                    // crossed out: two marker strokes in the Record red, as the struck number was
                    val kx = slot * .26f; val ky = bt * .62f
                    drawLine(C.Riot, Offset(cx - kx, cy - ky), Offset(cx + kx, cy + ky), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(C.Riot, Offset(cx - kx, cy + ky), Offset(cx + kx, cy - ky), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            // one plain eye on the head end (MM-P41: the spiral was too fine at this size)
            val er = minOf(bt * .36f, head * .3f)
            val ex = x0 + er * 1.5f; val ey = cyAt(x0 + bt) - bt * .2f
            drawCircle(PenPaper, er, Offset(ex, ey)); drawCircle(PenInk, er, Offset(ex, ey), style = Stroke(pen * .8f)); drawCircle(PenInk, er * .45f, Offset(ex + er * .15f, ey))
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
