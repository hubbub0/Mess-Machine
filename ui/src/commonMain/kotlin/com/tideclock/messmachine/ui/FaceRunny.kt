package com.tideclock.messmachine.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp

/*
 * MM-P181: Runny, from the "Bodily Functions" jar. A wide lumpy head; ringed eyes set far apart that leak (a drop runs
 * down while an eye sounds); the nose and both nostrils sit in a bow-tie plate (the knot is the snare); a wet mustache;
 * a wide grin of yellowed teeth; his beard is drool, strings of spit you strum. Rec is a boil on his forehead, Play a
 * brass plug between the eyes, the ears floppy flaps.
 */
internal fun DrawScope.drawRunny(c: SkinCtx) {
    val col = C.Pink
    val spit = lerp(PenPaper, C.Teal, .22f)
    val jaw = c.jaw()

    /* floppy ears */
    val ears = listOf(c.path(ellipsePts(5f, 73f, 5.5f, 11.5f, 24), 300), c.path(ellipsePts(95f, 73f, 5.5f, 11.5f, 24), 301))
    for ((e, ear) in ears.withIndex()) {
        jarShape(c, ear, col, streak = .7f)
        penInk(c.path(quadPts(O(if (e == 0) 4f else 96f, 65f), O(if (e == 0) 7f else 93f, 73f), O(if (e == 0) 4.5f else 95.5f, 81f), 8), 302 + e, false), c.pen * .7f)
    }

    /* the wide head */
    val head = c.path(cubicPts(O(10f, 20f), O(28f, 6f), O(42f, 16f), O(52f, 13f), 10) + cubicPts(O(52f, 13f), O(64f, 8f), O(86f, 6f), O(93f, 22f), 10) +
        cubicPts(O(93f, 22f), O(99f, 45f), O(98f, 80f), O(93f, 104f), 10) + cubicPts(O(93f, 104f), O(88f, 122f), O(74f, 133f), O(56f, 134f), 10) +
        cubicPts(O(56f, 134f), O(36f, 135f), O(16f, 128f), O(9f, 108f), 10) + cubicPts(O(9f, 108f), O(2f, 80f), O(2f, 45f), O(10f, 20f), 10), 11)
    jarShape(c, head, col)
    for (j in 0..2) penInk(c.path(quadPts(O(38f + j * 2f, 33f - j * 3f), O(50f, 30.5f - j * 3f), O(62f - j * 2f, 33f - j * 3f), 8), 40 + j, false, .9f), c.pen * .55f, PenInk.copy(alpha = .5f))
    stipple(c, 86f, 90f, 6f, 10f, 14, 60); stipple(c, 14f, 92f, 5f, 9f, 12, 80)

    /* wisps of hair, the boil (Rec), the plug (Play) */
    skinStrands(c, lerp(PenInk, col, .3f), .6f) { end, k, _ -> penInk(c.path(ellipsePts(end.x, end.y, 1.2f, 1.2f, 8), 90 + k, false, .3f), c.pen * .6f) }
    val boil = c.path(ellipsePts(50f, 27.5f, 7.5f, 6.5f, 20), 95)
    jarShape(c, boil, lerp(col, C.Riot, .4f), shadow = false)
    skinRec(c, ring = lerp(col, PenInk, .25f))
    skinPlay(c)

    /* ringed, leaking eyes */
    for (e in 0..1) {
        val r = c.z(if (e == 0) "eye-l" else "eye-r").bounds()
        for (k in 1..2) penInk(c.path(ellipsePts(r.center.x, r.center.y, r.width / 2f + k * 2.2f, r.height / 2f + k * 2.2f, 30), 130 + e * 3 + k), c.pen * .8f)
        // the leaks: two runs down the cheek from the bag, a drop sliding down one while the eye sounds
        for (j in 0..1) {
            val x = r.center.x + (if (j == 0) -4f else 5f)
            val y0 = r.bottom + 9f; val y1 = y0 + 7f + j * 4f
            penInk(c.path(listOf(O(x, y0), O(x + .4f, (y0 + y1) / 2f), O(x - .2f, y1)), 134 + e * 4 + j, false, .3f), c.pen * 1.6f, spit)
            penInk(c.path(listOf(O(x, y0), O(x + .4f, (y0 + y1) / 2f), O(x - .2f, y1)), 136 + e * 4 + j, false, .3f), c.pen * .5f)
            drawCircle(spit, radius = 1.1f * c.s, center = c.p(x - .2f, y1 + .8f)); drawCircle(PenInk, radius = 1.1f * c.s, center = c.p(x - .2f, y1 + .8f), style = Stroke(c.pen * .5f))
        }
        if (c.f.eyeOn[e].value) {
            val t = (c.sec * .9f) % 1f
            val y = r.bottom + 9f + t * 14f
            drawCircle(spit, radius = 1.3f * c.s, center = c.p(r.center.x - 4f, y)); drawCircle(PenInk, radius = 1.3f * c.s, center = c.p(r.center.x - 4f, y), style = Stroke(c.pen * .5f))
        }
        skinEye(c, e, C.Teal)
        skinLids(c, e)
        skinGadget(c, e)
    }
    skinBrows(c, lerp(PenInk, col, .25f))

    /* the bow-tie plate: the knot is the nose tip (snare), the wings hold the nostrils */
    val wings = listOf(c.path(listOf(O(28f, 70f), O(45f, 76f), O(45f, 79f), O(28f, 88f), O(29.5f, 79f)), 220), c.path(listOf(O(72f, 70f), O(55f, 76f), O(55f, 79f), O(72f, 88f), O(70.5f, 79f)), 221))
    for (w in wings) jarShape(c, w, lerp(col, C.Purple, .45f), line = 1.1f)
    for (e in 0..1) skinNostril(c, e, scale = 1.1f)
    val knot = c.path(ellipsePts(50f, 77f, 5.6f, 6.2f, 20), 222)
    jarShape(c, knot, lerp(col, C.Purple, .25f + .5f * c.decay("nose", .3f)), shadow = false)
    penInk(c.path(listOf(O(47f, 73f), O(48f, 77f), O(47f, 81f)), 223, false, .3f), c.pen * .5f)
    penInk(c.path(listOf(O(53f, 73f), O(52f, 77f), O(53f, 81f)), 224, false, .3f), c.pen * .5f)
    skinSnareRim(c, rx = 6.6f, ry = 7f)
    skinCheeks(c, C.Riot)

    /* the grin */
    val cavity = c.path(listOf(O(15f, 99.5f), O(50f, 98f), O(85f, 99.5f), O(83f, 112f), O(78f, 123f + jaw), O(50f, 126f + jaw), O(22f, 123f + jaw), O(17f, 112f)), 240)
    drawPath(cavity, Brush.verticalGradient(listOf(PenMouth, Color(0xFF3E0F19), PenMouth), startY = c.fit.y(98f), endY = c.fit.y(126f + jaw)))
    skinTeeth(c, jaw, Teeth.gum, tint = lerp(PenPaper, C.Yellow, .3f))
    val lipU = c.path(cubicPts(O(13f, 99.5f), O(30f, 95f), O(70f, 95f), O(87f, 99.5f), 14) + quadPts(O(87f, 99.5f), O(50f, 101.6f), O(13f, 99.5f), 10), 260)
    drawPath(lipU, lerp(col, PenMouth, .35f)); penInk(lipU, c.pen)
    val lipL = c.path(quadPts(O(16f, 122f + jaw), O(50f, 132f + jaw), O(84f, 122f + jaw), 14) + quadPts(O(84f, 122f + jaw), O(50f, 124.6f + jaw), O(16f, 122f + jaw), 10), 261)
    drawPath(lipL, lerp(col, PenMouth, .3f)); penInk(lipL, c.pen)

    /* the wet mustache */
    skinStache(c, lerp(C.Lime, PenPaper, .35f), hatch = lerp(C.Lime, PenInk, .35f))
    drawLine(Color.White.copy(alpha = .6f), c.p(34f, 89.5f), c.p(43f, 88.8f), strokeWidth = c.pen * .7f, cap = StrokeCap.Round)

    /* drool: runs off the lip, spit strings across them */
    for ((k, x) in listOf(31f, 40.5f, 50f, 59.5f, 69f).withIndex()) {
        val len = 146f + penWob(k, 4f)
        val run = c.path(listOf(O(x, 125f + jaw), O(x + penWob(k + 9, 1f), (125f + len) / 2f), O(x + penWob(k + 19, 1f), len)), 340 + k, false, .4f)
        drawPath(run, spit, style = Stroke(c.pen * 2.6f, cap = StrokeCap.Round))
        penInk(run, c.pen * .45f)
        drawCircle(spit, radius = 1.8f * c.s, center = c.p(x, len + 1.2f)); drawCircle(PenInk, radius = 1.8f * c.s, center = c.p(x, len + 1.2f), style = Stroke(c.pen * .55f))
    }
    skinStrings(c, lerp(spit, PenInk, .35f), 1.2f, sag = 1.6f, x0 = { 30f + it * .4f }, x1 = { 70f - it * .4f })

    skinEarFx(c, ears)
}
