package com.tideclock.messmachine.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import com.tideclock.messmachine.ui.FaceLayout.MOUTH_L
import com.tideclock.messmachine.ui.FaceLayout.MOUTH_R

/*
 * MM-P181: Shed Head, from the "Your Workbench" jar. A boxy plank head under a thatched roof; crosshair eyes in square
 * sockets; a hooked "7" nose ending in a tin-can snare; rivet plates for cheeks; a broom for a mustache; a slatted rack
 * for a mouth, wider than his head; his beard is cables strung across and running down into a brass collar. Rec is the
 * lamp in the roof's gable window, Play a brass tap on his left wall, the ears louvred vents. Classic's layout.
 */
internal fun DrawScope.drawShedHead(c: SkinCtx) {
    val col = Hw.Brass
    val dark = lerp(col, PenInk, .45f)
    val jaw = c.jaw()

    /* the vents (ears), behind the walls */
    val ears = listOf(c.path(listOf(O(1f, 60f), O(14f, 61f), O(14f, 85f), O(1.5f, 84f)), 300), c.path(listOf(O(86f, 61f), O(99f, 60f), O(98.5f, 84f), O(86f, 85f)), 301))
    for ((e, ear) in ears.withIndex()) {
        jarShape(c, ear, col, streak = .6f)
        for (k in 0..6) { val y = 63f + k * 3.2f; val x0 = if (e == 0) 2.5f else 87.5f; drawLine(PenInk, c.p(x0, y), c.p(x0 + 10f, y + .6f), strokeWidth = c.pen * .8f, cap = StrokeCap.Round) }
    }

    /* the head: planks */
    val head = c.path(listOf(O(13f, 33f), O(50f, 31.5f), O(87f, 31f), O(89f, 66f), O(89f, 99f), O(50f, 100.5f), O(11f, 101f), O(11.5f, 66f)), 11)
    jarShape(c, head, col)
    clipPath(head) { for (k in 0..7) { val x = 20f + k * 9.5f; penInk(c.path(listOf(O(x, 33f), O(x + .8f, 66f), O(x - .4f, 100f)), 20 + k, false, .7f), c.pen * .45f, PenInk.copy(alpha = .35f)) } }

    /* the thatched roof, the gable window (Rec) and the straw (hair) */
    val roof = c.path(cubicPts(O(1f, 40f), O(20f, 36f), O(80f, 35f), O(99f, 38f), 10) + cubicPts(O(99f, 38f), O(92f, 22f), O(86f, 10f), O(78f, 5f), 6) +
        cubicPts(O(78f, 5f), O(60f, 2f), O(40f, 3f), O(23f, 7f), 8) + cubicPts(O(23f, 7f), O(14f, 14f), O(7f, 26f), O(1f, 40f), 6), 12)
    jarShape(c, roof, lerp(col, PenInk, .15f), streak = .9f)
    clipPath(roof) {
        var y = 8f; var row = 0
        while (y < 40f) {
            var x = 2f + (row % 2) * 2f
            while (x < 99f) { penInk(c.path(listOf(O(x - 1.6f, y - 1.8f), O(x, y), O(x + 1.6f, y - 1.8f)), row * 40 + x.toInt(), false, .4f), c.pen * .55f, PenInk.copy(alpha = .75f)); x += 4f }
            y += 3.6f; row++
        }
    }
    skinStrands(c, lerp(col, C.Yellow, .45f), 1.3f) { end, k, d ->
        for (j in -1..1) drawLine(lerp(col, C.Yellow, .3f + .5f * d), c.p(end.x, end.y), c.p(end.x + j * 1.6f + penWob(k * 3 + j, .5f), end.y - 2.4f), strokeWidth = c.pen * .7f, cap = StrokeCap.Round)
    }
    val win = c.path(listOf(O(43f, 20f), O(57f, 19.5f), O(57.5f, 34f), O(42.5f, 34.5f)), 13)
    drawPath(win, PenMouth); penInk(win, c.pen * 1.1f)
    skinRec(c, ring = dark)
    skinPlay(c)

    /* square sockets, crosshair eyes, plank brows */
    for (e in 0..1) {
        val r = c.z(if (e == 0) "eye-l" else "eye-r").bounds()
        drawRect(PenInk.copy(alpha = .28f), topLeft = c.p(r.left - 1.5f, r.top - 3f), size = Size((r.width + 3f) * c.s, (r.height + 6f) * c.s))
        skinEye(c, e, C.Teal, cross = true)
        skinLids(c, e, lashes = false)
        skinGadget(c, e, square = e == 1)
    }
    skinBrows(c, dark, tilt = 1.5f)

    /* the 7 nose, its tin-can snare tip, the drilled nostrils */
    penInk(c.path(listOf(O(43f, 50f), O(57.5f, 48.5f), O(51f, 71f)), 200, false), c.pen * 2.2f)
    val can = c.path(listOf(O(43.5f, 73f), O(56.5f, 72.5f), O(56.5f, 81f), O(43.5f, 81.5f)), 220)
    jarShape(c, can, lerp(col, C.Pink, .3f + .4f * c.decay("nose", .3f)), shadow = false)
    penInk(c.path(ellipsePts(50f, 73f, 6.5f, 1.6f, 16), 221), c.pen * .8f)
    skinSnareRim(c)
    for (e in 0..1) {
        val z = c.z(if (e == 0) "nostril-l" else "nostril-r")
        drawCircle(col, radius = 4.6f * c.s, center = c.p(z.a, z.b)); drawCircle(PenInk, radius = 4.6f * c.s, center = c.p(z.a, z.b), style = Stroke(c.pen * .8f))
        skinNostril(c, e, scale = 1.05f)
    }

    /* rivet plates under the blush */
    for (e in 0..1) {
        val z = c.z(if (e == 0) "cheek-l" else "cheek-r")
        val plate = c.path(listOf(O(z.a - 6f, z.b - 5f), O(z.a + 6f, z.b - 5.5f), O(z.a + 6.5f, z.b + 6f), O(z.a - 6f, z.b + 6f)), 230 + e)
        jarShape(c, plate, lerp(col, PenPaper, .3f), streak = .5f, shadow = false, line = .9f)
        for (q in listOf(O(-4.5f, -3.8f), O(4.5f, -3.8f), O(-4.5f, 4.4f), O(4.5f, 4.4f))) drawCircle(PenInk, radius = .6f * c.s, center = c.p(z.a + q.x, z.b + q.y))
    }
    skinCheeks(c, C.Riot)

    /* the rack: wider than his head, slats at its ends, the mouth in the middle */
    val rack = c.path(listOf(O(3f, 96f), O(50f, 95f), O(97f, 96f), O(97.5f, 127f + jaw * .5f), O(50f, 128f + jaw), O(2.5f, 127f + jaw * .5f)), 240)
    jarShape(c, rack, col)
    for (k in 0..5) for (side in 0..1) { val x = if (side == 0) 4.5f + k * 2.3f else 95.5f - k * 2.3f; penInk(c.path(listOf(O(x, 97f), O(x + .3f, 126f + jaw * .5f)), 242 + k + side * 9, false, .4f), c.pen * .7f) }
    val cavity = c.path(listOf(O(MOUTH_L - 1f, 99f), O(MOUTH_R + 1f, 99f), O(MOUTH_R + 1f, 124.5f + jaw), O(MOUTH_L - 1f, 124.5f + jaw)), 244)
    drawPath(cavity, Brush.verticalGradient(listOf(PenMouth, Color(0xFF3E0F19), PenMouth), startY = c.fit.y(99f), endY = c.fit.y(125f + jaw)))
    penInk(cavity, c.pen * 1.1f)
    skinTeeth(c, jaw, lerp(col, PenMouth, .55f), tint = lerp(PenPaper, col, .2f))
    penInk(c.path(listOf(O(3f, 99f), O(97f, 99f)), 246, false), c.pen * 1.4f)
    penInk(c.path(listOf(O(3f, 124.5f + jaw), O(97f, 124.5f + jaw)), 247, false), c.pen * 1.4f)

    /* the broom */
    skinStache(c, dark, hatch = lerp(col, C.Cream, .4f), curls = false)

    /* cables strung across, running down into the collar */
    for (k in 0..5) {
        val y = FaceLayout.BEARD_T + 3f + k * 4f
        penInk(c.path(cubicPts(O(42f + k * 3.2f, y + 1f), O(42f + k * 3.2f, y + 8f), O(46f + k * 1.6f, 140f), O(45.5f + k * 1.8f, 147f), 8), 320 + k, false, .4f), c.pen * 1.4f, lerp(PenInk, Hw.Metal, .25f))
    }
    skinStrings(c, lerp(PenInk, Hw.Metal, .3f), 1.6f, sag = 1.2f, bead = col)
    val collar = c.path(ellipsePts(50f, 149f, 10f, 3.6f, 22), 330)
    drawPath(collar, col); penInk(collar, c.pen * 1.2f)
    for (k in 0 until 5) drawCircle(PenInk, radius = .7f * c.s, center = c.p(42f + k * 4f, 149f + if (k == 0 || k == 4) -.6f else .9f))

    skinEarFx(c, ears)
}
