package com.tideclock.messmachine.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.testTag

/** Where every tagged control sits on screen right now, so a lesson can ring the one it means. */
object TutHi {
    val rects = HashMap<String, Rect>()
    /** Which node last placed each tag: a node going away only clears its own record, never a newer copy's. */
    val owners = HashMap<String, Any>()
    fun forget(t: String, who: Any) { if (owners[t] === who) { owners.remove(t); rects.remove(t) } }
}

/**
 * MM-P11 (Dec 4, Tyler: "some type of visual for things that swipe ... and in what directions"): a small brass chevron
 * on each edge of a control that does something when swiped that way. AppState says which tags swipe where (dirs);
 * every tagged control draws its own marks, so they sit with it under sheets and in every look.
 */
object SwipeMarks {
    var dirs: (String) -> Set<String> = { emptySet() }
}

private class TutNode(var t: String) : Modifier.Node(), GlobalPositionAwareModifierNode, DrawModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) { TutHi.owners[t] = this; TutHi.rects[t] = coordinates.boundsInRoot() }
    override fun ContentDrawScope.draw() {
        drawContent()
        val d = SwipeMarks.dirs(t)
        if (d.isEmpty() || size.width < 12f || size.height < 12f) return
        // tight to the edge (1.5 dp in, 3 dp deep, 7 dp wide) so it stays clear of a pad's words (build 255 had them
        // 3 dp in and they sat on the first letter of small pads' names)
        val inset = 1.5f * density; val h = minOf(3f * density, size.minDimension / 6f); val w = minOf(7f * density, size.minDimension / 3f)
        val col = Hw.Brass.copy(alpha = .9f); val shade = androidx.compose.ui.graphics.Color.Black.copy(alpha = .45f)
        val cx = size.width / 2; val cy = size.height / 2
        for (dir in d) {
            val pts = when (dir) {
                "up" -> listOf(Offset(cx - w / 2, inset + h), Offset(cx, inset), Offset(cx + w / 2, inset + h))
                "down" -> listOf(Offset(cx - w / 2, size.height - inset - h), Offset(cx, size.height - inset), Offset(cx + w / 2, size.height - inset - h))
                "left" -> listOf(Offset(inset + h, cy - w / 2), Offset(inset, cy), Offset(inset + h, cy + w / 2))
                "right" -> listOf(Offset(size.width - inset - h, cy - w / 2), Offset(size.width - inset, cy), Offset(size.width - inset - h, cy + w / 2))
                else -> continue
            }
            val path = Path().apply { moveTo(pts[0].x, pts[0].y); lineTo(pts[1].x, pts[1].y); lineTo(pts[2].x, pts[2].y) }
            drawPath(path, shade, style = Stroke(2.6f * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, col, style = Stroke(1.5f * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
    override fun onDetach() { TutHi.forget(t, this) }
}

private data class TutElement(val t: String) : ModifierNodeElement<TutNode>() {
    override fun create() = TutNode(t)
    override fun update(node: TutNode) { if (node.t != t) { TutHi.forget(node.t, node); node.t = t; node.invalidateDraw() } }
}

/** A test tag that lessons can also find on screen. Every control in the app is tagged with this. */
fun Modifier.tagged(t: String): Modifier = this.testTag(t).then(TutElement(t))
