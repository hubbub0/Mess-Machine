package com.tideclock.messmachine.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.testTag

/** Where every tagged control sits on screen right now, so a lesson can ring the one it means. */
object TutHi {
    val rects = HashMap<String, Rect>()
    /** Which node last placed each tag: a node going away only clears its own record, never a newer copy's. */
    val owners = HashMap<String, Any>()
    fun forget(t: String, who: Any) { if (owners[t] === who) { owners.remove(t); rects.remove(t) } }
    /** Dec 8 (tests only): how many times each tagged control drew, so a test can catch a screen that redraws while idle. */
    val draws = HashMap<String, Int>()
}

/**
 * MM-P16 (Dec 5, reaffirmed Dec 7): the swipe wash, in place of MM-P11's brass chevrons. Each edge of a control that
 * swipes gets a very shallow lens of colour, the family of what the swipe opens: it bulges in a little at the middle of
 * the edge (about 8% of the key's width) and tapers off before the corners, so the key's own colour shows there, with a
 * thin dark rim so it reads on a gold pad. AppState says which edges and families ([edges]); every tagged control draws
 * its own, so they sit with it under sheets and in every look. While a finger swipes ([live]), the lens that way swells
 * with it and the others fade; past the swipe line it fills at most half the key.
 */
object SwipeWash {
    var edges: (String) -> Map<String, Family> = { emptyMap() }

    /** The finger swiping a control right now: its tag, how far it has gone (px, x right, y down), and the swipe line (px). */
    class Live(val tag: String, val dx: Float, val dy: Float, val line: Float)
    var live by mutableStateOf<Live?>(null)

    /** Which way a live swipe points (the longer axis), and how far along it, in swipe lines (1 = on the line). */
    fun dirOf(l: Live): Pair<String, Float> {
        val ax = kotlin.math.abs(l.dx); val ay = kotlin.math.abs(l.dy)
        val dir = if (ax >= ay) (if (l.dx < 0) "left" else "right") else (if (l.dy < 0) "up" else "down")
        return dir to (maxOf(ax, ay) / l.line.coerceAtLeast(1f))
    }

    /**
     * The lens for a swipe progress: depth into the key (fraction across it), half-length along the edge (fraction), and
     * where the solid colour ends inside it. At rest 8% deep and 40% each way of the middle (the Color System page);
     * swelling to 26% deep at the swipe line; past it growing to half the key, never more.
     */
    fun lens(progress: Float): FloatArray {
        val p = progress.coerceAtLeast(0f)
        return if (p <= 1f) floatArrayOf(.08f + .18f * p, .40f + .04f * p, .40f + .15f * p)
        else { val q = ((p - 1f) / 1.5f).coerceIn(0f, 1f); floatArrayOf(.26f + .24f * q, .44f + .05f * q, .55f + .15f * q) }
    }

    /** Draws a control's washes (at rest, or following the live swipe), clipped to the control. */
    fun DrawScope.drawWashes(tag: String) {
        val e = edges(tag)
        if (e.isEmpty() || size.width < 12f || size.height < 12f) return
        val l = live?.takeIf { it.tag == tag }
        val dl = if (l != null) dirOf(l) else null
        // MM-P161: a key's marks are dim until a finger is on it (pads keep their full glow)
        val rest = if (l == null && SwipeMarks.quiet(tag)) SwipeMarks.rest(tag) else 1f
        clipRect {
            for ((dir, fam) in e) {
                val mine = dl != null && dir == dl.first
                val fade = rest * if (dl == null || mine) 1f else (1f - dl.second).coerceIn(0f, 1f)
                if (fade <= .01f) continue
                // MM-P161: a key wears a thin bar on the edge (Tyler: "colors or the one like bar"); a pad its lens
                if (SwipeMarks.quiet(tag)) {
                    // Fix list E9: on the cap only, when the control has words under its cap
                    val below = SwipeMarks.capHeight[tag]?.let { (size.height - it.dp.toPx()).coerceAtLeast(0f) } ?: 0f
                    inset(0f, 0f, 0f, below) { with(SwipeMarks) { drawBar(dir, fam.color, if (mine) dl!!.second else 0f, fade) } }
                }
                else { val k = lens(if (mine) dl!!.second else 0f); drawLens(dir, fam.color, k[0], k[1], k[2], fade) }
            }
        }
    }

    private fun DrawScope.drawLens(dir: String, c: Color, depth: Float, along: Float, solid: Float, alpha: Float) {
        val w = size.width; val h = size.height
        val side = dir == "left" || dir == "right"
        // an ellipse centred on the edge's middle: rx across the key and ry along the edge (swapped for top and bottom)
        val rx = if (side) w * depth else w * along
        val ry = if (side) h * along else h * depth
        val center = when (dir) { "left" -> Offset(0f, h / 2); "right" -> Offset(w, h / 2); "up" -> Offset(w / 2, 0f); else -> Offset(w / 2, h) }
        if (rx < .5f || ry < .5f) return
        // Dec 8: plain filled ellipses, from the outside in, with no gradient shader and no squashing transform. The first
        // build drew a radial gradient inside a non-uniform scale on every washed key; on the phone test's emulator
        // (software graphics) that took the whole emulator down, a minute or four in (runs 293, 297, 304), while every
        // other part of stage 2 ran clean. Same stops as before, in steps: the thin dark rim at 88 to 94% of the radius,
        // the 55% band out to 86%, a 73% step halfway in, and the solid core to `solid`.
        val band = .86f
        val mid = (solid + band) / 2f
        if (!C.skin.light) {
            // the thin dark rim (none on a light skin, where the wash soaks in like ink on felt)
            val k = .91f; val sw = .06f * minOf(rx, ry)
            drawOval(Color.Black.copy(alpha = .27f * alpha), topLeft = Offset(center.x - rx * k, center.y - ry * k), size = Size(2f * rx * k, 2f * ry * k), style = Stroke(sw))
        }
        drawOval(c.copy(alpha = .55f * alpha), topLeft = Offset(center.x - rx * band, center.y - ry * band), size = Size(2f * rx * band, 2f * ry * band))
        drawOval(c.copy(alpha = .4f * alpha), topLeft = Offset(center.x - rx * mid, center.y - ry * mid), size = Size(2f * rx * mid, 2f * ry * mid))
        drawOval(c.copy(alpha = alpha), topLeft = Offset(center.x - rx * solid, center.y - ry * solid), size = Size(2f * rx * solid, 2f * ry * solid))
    }
}

private class TutNode(var t: String) : Modifier.Node(), GlobalPositionAwareModifierNode, DrawModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) { TutHi.owners[t] = this; TutHi.rects[t] = coordinates.boundsInRoot() }
    override fun ContentDrawScope.draw() {
        drawContent()
        if (UiFlags.testing) TutHi.draws[t] = (TutHi.draws[t] ?: 0) + 1
        if (UiFlags.s2Wash) with(SwipeWash) { drawWashes(t) }
    }
    override fun onDetach() { TutHi.forget(t, this) }
}

private data class TutElement(val t: String) : ModifierNodeElement<TutNode>() {
    override fun create() = TutNode(t)
    override fun update(node: TutNode) { if (node.t != t) { TutHi.forget(node.t, node); node.t = t; node.invalidateDraw() } }
}

/** A test tag that lessons can also find on screen. Every control in the app is tagged with this. */
fun Modifier.tagged(t: String): Modifier = this.testTag(t).then(TutElement(t))
