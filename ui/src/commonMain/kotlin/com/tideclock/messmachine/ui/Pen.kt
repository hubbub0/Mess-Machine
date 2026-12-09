package com.tideclock.messmachine.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/*
 * Tyler's pen, shared by the drawn creatures (the octopus, MM-P24; the caterpillar, inchworm and earthworm, MM-P23):
 * shaky black lines on cream paper, spiral pupils, packed teeth and purple Sharpie streaks where a value shows.
 */

internal val PenInk = Color(0xFF141215)
internal val PenPaper = Color(0xFFF3EAD6)
internal val PenMouth = Color(0xFF2A0C12)
internal val WormPink = Color(0xFFE8B9B0)
/** Dec 9 (MM-P41): the earthworm, browner and less flesh coloured; its rings a shade darker. */
internal val WormBrown = Color(0xFFA9765A)
internal val WormBand = Color(0xFF8E5E45)
/** Dec 9 (MM-P42): the caterpillar's light green, for empty loops and its head. */
internal val CaterGreen = Color(0xFFBFD9A0)

/** A small steady wobble for pen lines, the same every frame so the drawing never shimmers. */
internal fun penWob(i: Int, amt: Float): Float = (sin(i * 12.9898f + 1.7f) * 43758.5453f).let { (it - floor(it) - .5f) * 2f * amt }

/** Points around an ellipse, starting at its right edge. */
internal fun ellipsePts(cx: Float, cy: Float, rx: Float, ry: Float, n: Int = 28): List<Offset> =
    (0 until n).map { i -> val a = i / n.toFloat() * 2f * PI.toFloat(); Offset(cx + rx * cos(a), cy + ry * sin(a)) }

/** Points along a cubic curve from p0 to p3, both ends included. */
internal fun cubicPts(p0: Offset, p1: Offset, p2: Offset, p3: Offset, n: Int = 14): List<Offset> = (0..n).map { i -> cubicAt(p0, p1, p2, p3, i / n.toFloat()) }

/** One point on a cubic curve. */
internal fun cubicAt(p0: Offset, p1: Offset, p2: Offset, p3: Offset, u: Float): Offset {
    val v = 1f - u
    val a = v * v * v; val b = 3f * v * v * u; val c = 3f * v * u * u; val d = u * u * u
    return Offset(a * p0.x + b * p1.x + c * p2.x + d * p3.x, a * p0.y + b * p1.y + c * p2.y + d * p3.y)
}

/** Points along a quadratic curve from p0 to p2, both ends included. */
internal fun quadPts(p0: Offset, p1: Offset, p2: Offset, n: Int = 10): List<Offset> = (0..n).map { i ->
    val u = i / n.toFloat(); val v = 1f - u
    Offset(v * v * p0.x + 2f * v * u * p1.x + u * u * p2.x, v * v * p0.y + 2f * v * u * p1.y + u * u * p2.y)
}

/** A pen line through the points, each nudged by a steady wobble (seeded so two shapes never shake alike). */
internal fun shakyPath(pts: List<Offset>, amt: Float, seed: Int, close: Boolean = true): Path {
    val p = Path()
    pts.forEachIndexed { i, o ->
        val x = o.x + penWob(seed + i, amt)
        val y = o.y + penWob(seed + i + 500, amt)
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    if (close) p.close()
    return p
}

/** The black pen over a path. */
internal fun DrawScope.penInk(p: Path, pen: Float, color: Color = PenInk) =
    drawPath(p, color, style = Stroke(width = pen, cap = StrokeCap.Round, join = StrokeJoin.Round))

/** A Sharpie fill: the color at half strength, then dense diagonal marker streaks over it. */
internal fun DrawScope.penStreak(p: Path, color: Color, period: Float) {
    drawPath(p, color.copy(alpha = color.alpha * .55f))
    val b = p.getBounds()
    val c = b.center
    val reach = max(b.width, b.height)
    clipPath(p) {
        rotate(-32f, c) {
            var x = c.x - reach
            while (x < c.x + reach) {
                drawRect(color, topLeft = Offset(x, c.y - reach), size = Size(period * .68f, reach * 2f))
                x += period
            }
        }
    }
}

/** One eye: paper, a spiral pupil, a pen ring. */
internal fun DrawScope.penEye(x: Float, y: Float, r: Float, pen: Float) {
    drawCircle(PenPaper, radius = r, center = Offset(x, y))
    val s = Path()
    val n = 40
    val turns = 2.3f
    for (i in 0..n) {
        val a = i / n.toFloat() * turns * 2f * PI.toFloat()
        val rr = r * .78f * i / n
        val px = x + cos(a) * rr
        val py = y + sin(a) * rr
        if (i == 0) s.moveTo(px, py) else s.lineTo(px, py)
    }
    drawPath(s, PenInk, style = Stroke(width = pen * .8f, cap = StrokeCap.Round))
    drawCircle(PenInk, radius = r, center = Offset(x, y), style = Stroke(width = pen))
}

/** A packed row of n paper teeth hanging from (x, y), each w wide and h long. */
internal fun DrawScope.penTeeth(x: Float, y: Float, n: Int, w: Float, h: Float, pen: Float) {
    for (i in 0 until n) {
        val t = Path().apply { moveTo(x + i * w, y); lineTo(x + i * w + w / 2f, y + h); lineTo(x + (i + 1) * w, y); close() }
        drawPath(t, PenPaper)
        penInk(t, pen)
    }
}
