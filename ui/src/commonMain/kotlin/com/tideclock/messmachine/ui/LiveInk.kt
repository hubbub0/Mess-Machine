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
