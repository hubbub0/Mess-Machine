package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * MM-P24 (Dec 7, Tyler approved): the octopus that moves an octave, on the Roll and on the Padiano. Drag up or down on
 * it (one octave each finger's width), or tap its top half for up and its bottom half for down. Its forehead shows the
 * range. Drawn in Tyler's pen style: a pink-marker head, shaky black lines, two spiral eyes, wavy tentacles.
 */

private val INK = Color(0xFF141215)
private val PAPER = Color(0xFFF3EAD6)
private val MARKER = Color(0xFFFF4FA3)
private val MARKER_DARK = Color(0xFFC46A9A)

/** A small steady wobble for pen lines, the same every frame so the drawing never shimmers. */
private fun wob(i: Int, amt: Float): Float = (sin(i * 12.9898f + 1.7f) * 43758.5453f).let { (it - kotlin.math.floor(it) - .5f) * 2f * amt }

@Composable
fun Octopus(range: String, canUp: Boolean, canDown: Boolean, onMove: (Int) -> Unit, modifier: Modifier = Modifier, tag: String) {
    val move by rememberUpdatedState(onMove)
    val tm = rememberTextMeasurer()
    val monoFace = Mono  // read here: a resource font can only be loaded while composing
    Canvas(
        modifier
            .tagged(tag)
            .semantics { contentDescription = "Octave, $range" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    d.consume()
                    val step = 22.dp.toPx()
                    val slop = viewConfiguration.touchSlop
                    var anchor = d.position.y
                    var dragged = false
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) {
                            if (!dragged) move(if (d.position.y < size.height / 2f) 1 else -1)
                            break
                        }
                        if (abs(c.position.y - d.position.y) > slop) dragged = true
                        val dy = c.position.y - anchor
                        if (abs(dy) >= step) { move(if (dy < 0) 1 else -1); anchor = c.position.y }
                        c.consume()
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val pen = 1.8.dp.toPx()
        val cx = w * .46f
        val cy = h * .38f
        val rx = min(w * .36f, h * .52f)
        val ry = h * .32f
        // tentacles first, so the head sits over their roots: an ink edge with the marker inside
        for (t in 0 until 6) {
            val x0 = cx - rx * .78f + t * (rx * 1.56f / 5f)
            val y0 = cy + ry * .55f
            val p = Path()
            p.moveTo(x0, y0)
            val dir = if (t % 2 == 0) 1f else -1f
            val segs = 3
            val len = h - 3.dp.toPx() - y0
            for (s in 1..segs) {
                val y1 = y0 + len * s / segs
                val ym = y0 + len * (s - .5f) / segs
                p.quadraticBezierTo(x0 + dir * (if (s % 2 == 1) 4f else -4f).dp.toPx() + wob(t * 7 + s, 1.5f), ym, x0 + dir * (s * .8f).dp.toPx(), y1)
            }
            drawPath(p, INK, style = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(p, MARKER_DARK, style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // the head: a dome with a flatter underside, wobbled like a pen line
        val head = Path()
        val n = 36
        for (i in 0..n) {
            val a = (i % n) / n.toFloat() * 2f * PI.toFloat()
            val sy = sin(a)
            val x = cx + rx * cos(a) + wob(i, .9f)
            val y = cy + ry * sy * (if (sy > 0) .62f else 1f) + wob(i + 50, .9f)
            if (i == 0) head.moveTo(x, y) else head.lineTo(x, y)
        }
        head.close()
        drawPath(head, MARKER)
        // marker strokes across the head, the way a Sharpie fills
        clipPath(head) {
            var x = cx - rx * 1.6f
            while (x < cx + rx * 1.6f) {
                drawLine(MARKER_DARK.copy(alpha = .45f), Offset(x, cy + ry), Offset(x + ry * 1.2f, cy - ry * 1.1f), strokeWidth = 1.2.dp.toPx())
                x += 4.dp.toPx()
            }
        }
        drawPath(head, INK, style = Stroke(width = pen, join = StrokeJoin.Round))
        // two spiral eyes, the right one a little bigger
        eye(cx - rx * .36f, cy + ry * .2f, min(w, h) * .1f, pen)
        eye(cx + rx * .34f, cy + ry * .18f, min(w, h) * .12f, pen)
        // the forehead: a paper label with the range
        val lay = tm.measure(range.uppercase(), TextStyle(color = INK, fontSize = 7.5.sp, fontFamily = monoFace, fontWeight = FontWeight.Bold))
        val lw = lay.size.width + 6.dp.toPx()
        val lh = lay.size.height + 2.dp.toPx()
        val lx = cx - lw / 2
        val ly = cy - ry * .82f
        drawRoundRect(PAPER, topLeft = Offset(lx, ly), size = Size(lw, lh), cornerRadius = CornerRadius(3.dp.toPx()))
        drawRoundRect(INK, topLeft = Offset(lx, ly), size = Size(lw, lh), cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(width = 1.dp.toPx()))
        drawText(lay, topLeft = Offset(lx + 3.dp.toPx(), ly + 1.dp.toPx()))
        // up and down marks on the right: which half does what, faint at the end of the range
        val ax = w - 6.dp.toPx()
        val up = Path().apply { moveTo(ax - 4.dp.toPx(), h * .3f); lineTo(ax, h * .3f - 5.dp.toPx()); lineTo(ax + 4.dp.toPx(), h * .3f) }
        val dn = Path().apply { moveTo(ax - 4.dp.toPx(), h * .7f); lineTo(ax, h * .7f + 5.dp.toPx()); lineTo(ax + 4.dp.toPx(), h * .7f) }
        drawPath(up, C.Cream.copy(alpha = if (canUp) .9f else .25f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(dn, C.Cream.copy(alpha = if (canDown) .9f else .25f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** One eye: paper, a spiral pupil, a pen ring. */
private fun DrawScope.eye(x: Float, y: Float, r: Float, pen: Float) {
    drawCircle(PAPER, radius = r, center = Offset(x, y))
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
    drawPath(s, INK, style = Stroke(width = pen * .8f, cap = StrokeCap.Round))
    drawCircle(INK, radius = r, center = Offset(x, y), style = Stroke(width = pen))
}
