package com.tideclock.messmachine.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp

/*
 * MM-P181: Door Mouth, from the orange Neat Shit and Dye monster. A tall slab of a head with spines along the top (the
 * strands); one huge eye (the left eye) and a brass peephole (the right); his mouth is a spiked doorway with the teeth
 * in its top and a long tongue rolled out down the step: strum the tongue (the beard on the other faces). The arch's
 * carved lintel is the mustache, a door knocker the nose tip (snare) between two brass studs (the nostrils). Rec is a
 * porch lamp on his forehead, Play a doorbell on his right temple, the ears knobby horns.
 */
internal fun DrawScope.drawDoorMouth(c: SkinCtx) {
    val col = C.Letters[5]
    val dark = lerp(col, PenInk, .45f)
    val jaw = c.jaw()

    /* knobby horns (ears) */
    val ears = listOf(c.path(ellipsePts(5.5f, 72f, 5.5f, 9f, 20), 300), c.path(ellipsePts(94.5f, 72f, 5.5f, 9f, 20), 301))
    for (ear in ears) jarShape(c, ear, col, streak = .7f)

    /* the head */
    val head = c.path(cubicPts(O(6f, 40f), O(6f, 12f), O(30f, 4f), O(54f, 5f), 12) + cubicPts(O(54f, 5f), O(80f, 6f), O(97f, 16f), O(97f, 44f), 10) +
        cubicPts(O(97f, 44f), O(99f, 80f), O(98f, 120f), O(95f, 152f), 12) + listOf(O(50f, 153f)) + cubicPts(O(5f, 152f), O(2f, 110f), O(3f, 70f), O(6f, 40f), 12), 11)
    jarShape(c, head, col)
    // spines along the top: the strands
    skinStrands(c, dark, 2.2f) { end, k, _ ->
        val sp = c.path(listOf(O(end.x - 1.6f, end.y + 1.4f), O(end.x, end.y - 2.2f), O(end.x + 1.6f, end.y + 1.4f)), 80 + k)
        drawPath(sp, col); penInk(sp, c.pen * .8f)
    }
    for (k in 0 until 3) drawCircle(PenInk, radius = (1.2f - k * .2f) * c.s, center = c.p(8f, 118f + k * 7f), style = Stroke(c.pen * .7f))
    // a couple of the jar's zigzag marks
    penInk(c.path(listOf(O(88f, 92f), O(90f, 95f), O(88f, 98f), O(90f, 101f), O(88f, 104f)), 30, false, .3f), c.pen * .8f, lerp(col, C.Yellow, .4f))

    /* the porch lamp (Rec), the doorbell (Play) */
    penInk(c.path(listOf(O(50f, 14f), O(50f, 20f)), 31, false, .3f), c.pen * .9f)
    skinRec(c, ring = Hw.Brass)
    skinPlay(c)

    /* the huge eye, the peephole */
    run {
        val r = c.z("eye-l").bounds()
        val ring = c.path(ellipsePts(r.center.x, r.center.y, r.width / 2f + 3.5f, r.height / 2f + 4.5f, 32), 128)
        jarShape(c, ring, lerp(col, PenInk, .15f), streak = .9f)
        skinEye(c, 0, C.Teal, grow = 1.5f)
        val p = c.z("eye-r").bounds()
        drawCircle(Hw.Brass, radius = (p.height / 2f + 2.6f) * c.s, center = c.p(p.center.x, p.center.y))
        drawCircle(PenInk, radius = (p.height / 2f + 2.6f) * c.s, center = c.p(p.center.x, p.center.y), style = Stroke(c.pen))
        skinEye(c, 1, C.Purple)
    }
    for (e in 0..1) { skinLids(c, e, lashes = e == 0); skinGadget(c, e, square = e == 1) }
    skinBrows(c, dark)

    /* the doorway: dark inside, spikes round its frame, the teeth in its top */
    val door = c.path(listOf(O(16f, 153f)) + cubicPts(O(16f, 100f), O(16f, 84f), O(84f, 84f), O(84f, 100f), 16) + listOf(O(84f, 153f)), 240)
    drawPath(door, Brush.verticalGradient(listOf(PenMouth, Color(0xFF3E0F19), PenMouth), startY = c.fit.y(88f), endY = c.fit.y(153f)))
    drawPath(door, dark, style = Stroke(3.2f * c.s))
    penInk(door, c.pen * 1.3f)
    for (side in 0..1) for (k in 0 until 9) {
        val y = 124f + k * 3.3f
        val x = if (side == 0) 17.6f else 82.4f
        val dir = if (side == 0) 1f else -1f
        val sp = Path().apply { moveTo(c.fit.x(x), c.fit.y(y - 1.3f)); lineTo(c.fit.x(x + dir * 3.6f), c.fit.y(y)); lineTo(c.fit.x(x), c.fit.y(y + 1.3f)); close() }
        drawPath(sp, PenPaper); penInk(sp, c.pen * .5f)
    }
    skinTeeth(c, jaw, lerp(col, PenMouth, .55f))

    /* the tongue, rolled out down the step: strum its ridges */
    val tongue = c.path(cubicPts(O(30f, 124f + jaw), O(30f, 140f), O(28f, 150f), O(36f, 152.5f), 8) + cubicPts(O(36f, 152.5f), O(46f, 154f), O(56f, 154f), O(64f, 152.5f), 6) +
        cubicPts(O(64f, 152.5f), O(72f, 150f), O(70f, 140f), O(70f, 124f + jaw), 8), 250)
    jarShape(c, tongue, C.Pink, streak = .75f, shadow = false)
    penInk(c.path(listOf(O(50f, 126f + jaw), O(50.5f, 138f), O(49.6f, 150f)), 251, false), c.pen * .6f, PenInk.copy(alpha = .6f))
    skinStrings(c, lerp(C.Pink, PenMouth, .55f), 1f, sag = .9f, x0 = { 31f + it * .2f }, x1 = { 69f - it * .2f })

    /* the carved lintel over the arch (the mustache) */
    skinStache(c, lerp(col, PenInk, .35f), hatch = lerp(col, C.Cream, .35f), curls = false)

    /* the knocker (nose tip) and its studs (nostrils) */
    for (e in 0..1) {
        val z = c.z(if (e == 0) "nostril-l" else "nostril-r")
        val d = c.decay(z.id, .35f)
        drawCircle(lerp(Hw.Brass, C.Yellow, d), radius = (4.4f + .8f * d) * c.s, center = c.p(z.a, z.b))
        drawCircle(PenInk, radius = (4.4f + .8f * d) * c.s, center = c.p(z.a, z.b), style = Stroke(c.pen))
        skinNostril(c, e, scale = .8f)
    }
    run {
        val z = c.z("nose")
        val d = c.decay("nose", .3f)
        drawCircle(Hw.Metal, radius = 2.4f * c.s, center = c.p(z.a, z.b - 4.6f)); drawCircle(PenInk, radius = 2.4f * c.s, center = c.p(z.a, z.b - 4.6f), style = Stroke(c.pen * .8f))
        val ring = c.path(ellipsePts(z.a, z.b + 1f + d, 4.6f, 4.2f, 20), 222)
        drawPath(ring, lerp(Hw.Brass, C.Yellow, d), style = Stroke(1.6f * c.s)); penInk(ring, c.pen * .7f)
        skinSnareRim(c, rx = 6.6f, ry = 6.6f)
    }
    skinCheeks(c, C.Riot)

    skinEarFx(c, ears)
}
