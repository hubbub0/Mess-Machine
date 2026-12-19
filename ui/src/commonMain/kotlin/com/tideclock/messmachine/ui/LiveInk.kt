package com.tideclock.messmachine.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tyler's sketchy pen for the Live tab's drawings (the pedals, Vox): the same shaky-ink idea as the synth bodies
 * (SynthObjects.kt keeps its own private copy). Shapes are built in drawing units, flattened to points, and each point
 * is pushed by smooth noise that never changes from frame to frame, so a line wobbles like ink but does not crawl.
 */
internal class Pen {
    private val subs = ArrayList<MutableList<Offset>>()
    private val shut = ArrayList<Boolean>()
    private var px = 0f
    private var py = 0f

    fun m(x: Float, y: Float): Pen { subs.add(mutableListOf(Offset(x, y))); shut.add(false); px = x; py = y; return this }
    fun l(x: Float, y: Float): Pen { subs.last().add(Offset(x, y)); px = x; py = y; return this }
    fun q(x1: Float, y1: Float, x: Float, y: Float): Pen {
        val x0 = px; val y0 = py
        for (i in 1..10) { val t = i / 10f; val u = 1 - t; subs.last().add(Offset(u * u * x0 + 2 * u * t * x1 + t * t * x, u * u * y0 + 2 * u * t * y1 + t * t * y)) }
        px = x; py = y; return this
    }
    fun c(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float): Pen {
        val x0 = px; val y0 = py
        for (i in 1..14) {
            val t = i / 14f; val u = 1 - t
            subs.last().add(Offset(u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x, u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y))
        }
        px = x; py = y; return this
    }
    fun z(): Pen { shut[shut.size - 1] = true; return this }

    /** An oval as one closed stroke. */
    fun oval(cx: Float, cy: Float, rx: Float, ry: Float): Pen {
        for (i in 0..24) { val a = i / 24f * 6.2832f; val x = cx + cos(a) * rx; val y = cy + sin(a) * ry; if (i == 0) m(x, y) else l(x, y) }
        return z()
    }

    /** The path, each point pushed by the noise up to [shake] units (long lines are cut into short steps first). */
    fun path(shake: Float, seed: Int = 1): Path {
        val p = Path()
        for ((n, pts) in subs.withIndex()) {
            if (pts.isEmpty()) continue
            val all = if (shut[n] && pts.size > 1) pts + pts[0] else pts
            fun put(o: Offset, first: Boolean) {
                val x = o.x + shake * wobble(o.x, o.y, seed)
                val y = o.y + shake * wobble(o.x, o.y, seed + 1)
                if (first) p.moveTo(x, y) else p.lineTo(x, y)
            }
            put(all[0], true)
            for (i in 1 until all.size) {
                val a = all[i - 1]; val b = all[i]
                val steps = maxOf(1, ceil((b - a).getDistance() / 4f).toInt())
                for (j in 1..steps) { val t = j / steps.toFloat(); put(Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t), false) }
            }
            if (shut[n]) p.close()
        }
        return p
    }
}

/** Smooth noise from a position: the shaky pen's push. */
internal fun wobble(x: Float, y: Float, k: Int): Float {
    val a = k * 2.399f
    return sin(x * .21f + y * .13f + a) * .55f + sin(x * .07f - y * .19f + a * 1.7f) * .3f + sin(x * .53f + y * .47f + a * 3.1f) * .15f
}

/** Ink a shape twice, a little apart, the way a hurried pen goes over a line. */
internal fun DrawScope.inkPen(pen: Pen, w: Float, color: Color, shake: Float = 1.2f) {
    drawPath(pen.path(shake, 1), color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(pen.path(shake * 1.6f, 7), color.copy(alpha = color.alpha * .45f), style = Stroke(w * .55f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

internal fun DrawScope.fillPen(pen: Pen, color: Color) = drawPath(pen.path(0f), color)

/** A cheap repeatable random number from a seed, for scratches and stains that stay put. */
internal fun hash01(seed: Int): Float {
    var x = seed * 374761393 + 668265263
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0xFFFFFF) / 16777216f
}

/*
 * Review fix (Dec 19, MM-P116): Tyler's robot monsters are factory robots spliced with cockroaches, rats and other
 * animals. These are the animal parts every pedal box gets, in the same ink and in the box's 100 by 140 units: little
 * jointed roach legs under it (drawn first, so the box hides their hips), and over it a pair of long roach antennae
 * off the lid and the jack cable grown into a rat's tail, ringed and tapering to a point. Each pedal's seed bends them
 * its own way, the same every time.
 */
internal fun DrawScope.critterLegs(seed: Int, ink: Color, shell: Color) {
    for (i in 0 until 6) {
        val x = 12f + i * 14.4f
        val s = if (i < 3) -1f else 1f
        val bend = .7f + hash01(seed + i * 5) * .6f
        val knee = Offset(x + s * 6f * bend, 136f + hash01(seed + i * 9) * 1.5f)
        val foot = Offset(knee.x + s * 4f * bend, 140f)
        val leg = Pen().m(x, 131f).l(knee.x, knee.y).l(foot.x, foot.y)
        drawPath(leg.path(.35f, seed + i), ink, style = Stroke(3.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(leg.path(.35f, seed + i), shell, style = Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // the little spines on the shin
        for (j in 1..2) {
            val t = j / 3f
            val px = knee.x + (foot.x - knee.x) * t; val py = knee.y + (foot.y - knee.y) * t
            drawLine(ink, Offset(px, py), Offset(px - s * 1.8f, py - 1.4f), .8f, cap = StrokeCap.Round)
        }
    }
}

internal fun DrawScope.critterParts(seed: Int, ink: Color, shell: Color, tail: Color) {
    // roach antennae: long, thin, sweeping back off the lid's front corners, a little kink in each
    for (s in listOf(-1f, 1f)) {
        val x0 = 45f + s * 9f
        val sway = hash01(seed + (s * 3).toInt() + 11) * 6f
        val a = Pen().m(x0, 6f).c(x0 + s * 6f, -4f - sway, x0 + s * 24f, -8f, x0 + s * (42f + sway), -2f + sway * .5f)
        drawPath(a.path(.4f, seed + 40), ink, style = Stroke(1.9f, cap = StrokeCap.Round))
        drawPath(a.path(.4f, seed + 40), shell.copy(alpha = .8f), style = Stroke(.7f, cap = StrokeCap.Round))
        drawCircle(ink, 1.7f, Offset(x0, 6f))
    }
    // the rat's tail: out of the jack on the side wall, curling down past the box, ringed, thick to a point
    val bend = hash01(seed + 23) * 8f
    val pts = ArrayList<Offset>()
    val p0 = Offset(96f, 34f); val p1 = Offset(108f, 40f + bend); val p2 = Offset(92f, 66f); val p3 = Offset(103f, 86f + bend)
    val p4 = Offset(110f, 100f); val p5 = Offset(98f, 112f - bend * .5f); val p6 = Offset(104f, 124f)
    fun cub(a: Offset, b: Offset, c: Offset, d: Offset) { for (i in 1..16) { val t = i / 16f; val u = 1 - t; pts.add(a * (u * u * u) + b * (3 * u * u * t) + c * (3 * u * t * t) + d * (t * t * t)) } }
    pts.add(p0); cub(p0, p1, p2, p3); cub(p3, p4, p5, p6)
    val n = pts.size
    for (pass in 0..1) for (i in 1 until n) {
        val t = i / (n - 1f)
        val w = 4.6f * (1f - t) + .7f
        val a = pts[i - 1]; val b = pts[i]
        val wob = Offset(wobble(b.x, b.y, seed) * .5f, wobble(b.x, b.y, seed + 1) * .5f)
        if (pass == 0) drawLine(ink, a, b + wob, w + 1.6f, cap = StrokeCap.Round)
        else drawLine(tail, a, b + wob, w, cap = StrokeCap.Round)
    }
    // the rings across it
    var i = 3
    while (i < n - 2) {
        val t = i / (n - 1f)
        val w = (4.6f * (1f - t) + .7f) * .55f
        val d = pts[i + 1] - pts[i - 1]
        val len = d.getDistance().coerceAtLeast(.01f)
        val nx = -d.y / len * w; val ny = d.x / len * w
        drawLine(ink.copy(alpha = .7f), Offset(pts[i].x - nx, pts[i].y - ny), Offset(pts[i].x + nx, pts[i].y + ny), .7f)
        i += 2
    }
}
