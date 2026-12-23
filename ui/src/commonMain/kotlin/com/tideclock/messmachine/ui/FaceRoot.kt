package com.tideclock.messmachine.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * MM-P181: Root Egg, from the green cracked lump with the eye in the hole. A big cracked egg; one eye glares out of a
 * hole broken in the shell (the left eye, hatched round like the jar) and another peers through a crack (the right);
 * his mouth is a jagged split full of shell-white teeth; a knot in the shell is the nose tip (snare), two little holes
 * the nostrils, moss the mustache, lichen the cheeks; sprouts for hair and roots for a beard. Rec is a red berry, Play a
 * brass valve driven into the shell, the ears broken flakes.
 */
internal fun DrawScope.drawRootEgg(c: SkinCtx) {
    val col = C.Lime
    val dark = lerp(col, PenInk, .55f)
    val brown = lerp(Hw.Brass, PenInk, .5f)
    val jaw = c.jaw()

    /* shell flakes (ears) */
    val ears = listOf(c.path(listOf(O(9f, 61f), O(1f, 64f), O(3.5f, 71f), O(0.5f, 77f), O(4f, 85f), O(9.5f, 84f)), 300),
        c.path(listOf(O(91f, 61f), O(99f, 64f), O(96.5f, 71f), O(99.5f, 77f), O(96f, 85f), O(90.5f, 84f)), 301))
    for (ear in ears) jarShape(c, ear, col, streak = .7f)

    /* sprouts (hair), then the egg over their roots */
    skinStrands(c, lerp(col, PenInk, .3f), 1.1f) { end, k, d ->
        for (side in listOf(-1f, 1f)) {
            val leaf = c.path(ellipsePts(end.x + side * 1.8f, end.y + .4f, 1.9f, 1f + .3f * d, 12), 84 + k * 2 + side.toInt())
            drawPath(leaf, lerp(col, PenPaper, .2f)); penInk(leaf, c.pen * .55f)
        }
    }
    val egg = c.path(ellipsePts(50f, 80f, 46f, 72f, 56), 11)
    jarShape(c, egg, col)
    clipPath(egg) {
        // the cracks, and the jar's hatching
        for ((k, cr) in listOf(
            listOf(O(48f, 8f), O(45f, 19f), O(52f, 29f), O(47f, 38f)), listOf(O(70f, 11f), O(66f, 25f), O(74f, 35f), O(70f, 46f), O(76f, 52f)),
            listOf(O(28f, 14f), O(34f, 24f), O(27f, 33f)), listOf(O(92f, 66f), O(84f, 78f), O(90f, 90f), O(84f, 100f)), listOf(O(9f, 98f), O(16f, 106f), O(11f, 116f)),
        ).withIndex()) penInk(c.path(cr, 20 + k * 7, false, .5f), c.pen * .8f)
        for (k in 0..9) penInk(c.path(listOf(O(58f + k * 3.6f, 108f + k * .6f), O(54f + k * 3.6f, 150f)), 60 + k, false, .6f), c.pen * .35f, PenInk.copy(alpha = .3f))
    }
    for (k in 0 until 4) {
        val x = 30f + k * 13f
        penInk(c.path(listOf(O(x, 150f), O(x + .3f, 153.5f)), 70 + k, false, .2f), c.pen * 1.4f, col)
    }

    /* the berry (Rec), the valve (Play) */
    skinRec(c, ring = lerp(col, PenInk, .3f))
    skinPlay(c)

    /* the hole with the glaring eye, the crack with the other */
    run {
        val r = c.z("eye-l").bounds()
        val cx = r.center.x; val cy = r.center.y
        val hole = c.path((0 until 18).map { i ->
            val a = i / 18f * 2f * PI.toFloat(); val j = if (i % 2 == 0) 1f else .8f
            O(cx + cos(a) * (r.width / 2f + 3.5f) * j, cy + sin(a) * (r.height / 2f + 4f) * j)
        }, 128)
        for (i in 0 until 24) {
            val a = i / 24f * 2f * PI.toFloat()
            drawLine(PenInk.copy(alpha = .55f), c.p(cx + cos(a) * (r.width / 2f + 3f), cy + sin(a) * (r.height / 2f + 3.5f)), c.p(cx + cos(a) * (r.width / 2f + 6.5f), cy + sin(a) * (r.height / 2f + 7f)),
                strokeWidth = c.pen * .5f, cap = StrokeCap.Round)
        }
        drawPath(hole, PenMouth); penInk(hole, c.pen * 1.3f)
        skinEye(c, 0, C.Yellow, grow = .8f)
        val p = c.z("eye-r").bounds()
        val slit = c.path(listOf(O(p.left - 2f, p.center.y), O(p.left + 4f, p.top - 1.5f), O(p.center.x, p.top - .5f), O(p.right - 3f, p.top - 2f), O(p.right + 2f, p.center.y),
            O(p.right - 4f, p.bottom + 1.5f), O(p.center.x, p.bottom + .5f), O(p.left + 3f, p.bottom + 2f)), 129)
        drawPath(slit, PenMouth); penInk(slit, c.pen * 1.1f)
        skinEye(c, 1, C.Yellow)
    }
    for (e in 0..1) { skinLids(c, e, lashes = false); skinGadget(c, e) }
    skinBrows(c, dark)

    /* the knot (nose tip), the holes (nostrils), lichen (cheeks) */
    run {
        val z = c.z("nose")
        val d = c.decay("nose", .3f)
        for (k in 0..2) penInk(c.path(ellipsePts(z.a, z.b, 5.5f - k * 1.7f + d, 4.6f - k * 1.4f, 18), 220 + k), c.pen * (.9f - k * .2f), if (k == 0) PenInk else brown)
        skinSnareRim(c)
    }
    for (e in 0..1) skinNostril(c, e, scale = 1f)
    for (e in 0..1) { val z = c.z(if (e == 0) "cheek-l" else "cheek-r"); stipple(c, z.a, z.b, 6f, 5f, 18, 230 + e * 40, dark) }
    skinCheeks(c, C.Pink)

    /* the split: jagged shell edges, the teeth in it */
    val top = (0..14).map { i -> O(15f + i * 5f, if (i % 2 == 0) 99f else 101.5f) }
    val bot = (0..14).map { i -> O(85f - i * 5f, (if (i % 2 == 0) 124.5f else 122f) + jaw) }
    val split = c.path(top + bot, 240)
    drawPath(split, Brush.verticalGradient(listOf(PenMouth, Color(0xFF1C2410), PenMouth), startY = c.fit.y(99f), endY = c.fit.y(125f + jaw)))
    skinTeeth(c, jaw, lerp(col, PenMouth, .6f), tint = lerp(PenPaper, col, .25f))
    penInk(c.path(top, 241, false), c.pen * 1.3f)
    penInk(c.path(bot, 242, false), c.pen * 1.3f)

    /* moss (the mustache) */
    skinStache(c, lerp(col, PenInk, .4f), hatch = lerp(col, PenPaper, .25f))

    /* roots: hanging from the base, runners across them to strum */
    for (k in 0 until 7) {
        val x = 31f + k * 6.3f
        val run = c.path(cubicPts(O(x, 126f + jaw), O(x + penWob(k, 3f), 134f), O(x + penWob(k + 4, 4f), 144f), O(x + penWob(k + 8, 3f), 153.5f), 8), 340 + k, false, .5f)
        penInk(run, c.pen * 1.9f, brown); penInk(run, c.pen * .5f)
        val sub = c.path(listOf(O(x, 140f), O(x + (if (k % 2 == 0) 3f else -3f), 146f)), 350 + k, false, .4f)
        penInk(sub, c.pen * .6f)
    }
    skinStrings(c, brown, 1.3f, sag = 1.4f, x0 = { 29f + it * .8f }, x1 = { 71f - it * .8f })

    skinEarFx(c, ears)
}
