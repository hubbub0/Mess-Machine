package com.tideclock.messmachine.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.FaceState
import com.tideclock.messmachine.engine.Theory
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * MM-P143: the Face, drawn in Tyler's pen (Pen.kt): a sickly paper head in shaky black ink, sunken sockets, a stitched
 * scar, bloodshot eyes, a crooked nose, a handlebar mustache, a scraggly beard strung like a guitar, and the gadgets
 * Tyler asked for (Dec 18): a mind-control rig bolted to the forehead (Rec), a brass valve with a glass dome on the
 * left temple (Play), a loupe and a servo box beside the eyes (each eye's Hold) and a silver filling at the left end of
 * each tooth row (that row's Hold). Every part you can grab carries a coloured outline (MM-P133's rule): it pulses for a
 * few seconds after the face opens or a finger lifts, then stays lit, and burns bright while held. Units are
 * FaceLayout's; everything here is read from FaceState, so the face reacts as it plays.
 */

internal fun DrawScope.drawFace(state: AppState, f: FaceState, fit: FaceLayout.Fit, n: Int, tick: Long, held: List<String>, tm: TextMeasurer, numFont: FontFamily? = null,
    zones: List<FaceLayout.Zone> = FaceLayout.zones(n), art: androidx.compose.ui.graphics.ImageBitmap? = null) {
    @Suppress("UNUSED_VARIABLE") val frame = tick  // read so the face redraws on each frame of a reaction
    // MM-P181: the other skins draw themselves (FaceSkins.kt). MM-P234: they are Tyler's drawings, so their parts carry
    // no outlines (the drawings have none, and each part lights itself as it plays): only edit mode's parts glow
    if (f.skin.isNotEmpty()) { drawSkin(f.skin, state, f, fit, n, held, tm, numFont, zones, art); drawFaceGlow(state, f, fit, held, zones, quiet = true); return }
    val now = state.nanoTime()
    val sec = (now % 600_000_000_000L) / 1e9f
    fun age(key: String): Float = f.hitAt[key]?.let { (now - it) / 1e9f } ?: 99f
    fun decay(key: String, len: Float) = (1f - age(key) / len).coerceIn(0f, 1f)
    val s = fit.s
    val pen = (s * .48f).coerceAtLeast(1.5f)
    fun p(u: Float, v: Float) = fit.p(u, v)
    fun shaky(pts: List<Offset>, seed: Int, close: Boolean = true, amt: Float = .6f) = shakyPath(pts.map { fit.p(it.x, it.y) }, pen * amt, seed, close)
    val skin = lerp(PenPaper, C.Card2, .2f)
    val skinShade = lerp(skin, PenInk, .55f)
    val hairInk = lerp(PenInk, C.Card2, .3f)
    // review fix (Dec 19): a kick (played or from the loop) dips the whole head 1 unit, springing back. Since Tyler's Dec 22
    // layout the kicks are the right cheek (pad 1) and the right nostril (Sub Drop)
    val kick = faceKick(f, now)
    val dip = sin(kick * PI.toFloat()) * 1f * s

    translate(top = dip) {
    /* ---------- ears, behind the head ---------- */
    for (e in 0..1) {
        val c = FaceLayout.EAR[e]
        val ear = shaky(ellipsePts(c.x, c.y, 5.5f, 12f, 26), 300 + e)
        drawPath(ear, skin)
        drawPath(ear, Brush.horizontalGradient(listOf(skinShade.copy(alpha = .6f), Color.Transparent), startX = fit.x(c.x + if (e == 0) -5f else 5f), endX = fit.x(c.x)))
        // the inner whorl
        val sp = (0..22).map { i -> val a = i / 22f * 5.5f + if (e == 0) 0f else PI.toFloat(); val r = 4f - i * .15f; O(c.x + (if (e == 0) .6f else -.6f) + cos(a) * r * .55f, c.y - 1f + sin(a) * r * 1.6f) }
        penInk(shaky(sp, 310 + e, false), pen * .8f)
        penInk(ear, pen * 1.1f)
        if (e == 0 && f.earRecording()) {
            val a = .55f + .4f * sin(sec * 9f)
            drawPath(ear, C.Riot.copy(alpha = .35f * a))
            drawPath(ear, C.Riot.copy(alpha = a), style = Stroke(pen * 2f))
        }
        if (e == 1 && f.earPad() >= 0) {
            // it holds a sound: little waves come off it, brighter as it plays
            val d = decay("ear-r", .8f)
            for (k in 1..3) {
                val r = (3f + k * 2.2f) * s
                drawArc(C.Teal.copy(alpha = .35f + .6f * d), -50f, 100f, false, topLeft = Offset(fit.x(c.x + 3f) - r, fit.y(c.y) - r), size = Size(r * 2, r * 2), style = Stroke(pen * .8f, cap = StrokeCap.Round))
            }
        }
        if (e == 0 && f.earPad() >= 0 && !f.earRecording()) drawCircle(C.Teal, radius = pen * 1.1f, center = p(c.x, c.y + 9.5f))
    }

    /* ---------- the scalp's fuzz, behind the head line ---------- */
    for (k in 0..46) {
        val a = PI.toFloat() + k / 46f * PI.toFloat()
        val bx = 50f + cos(a) * 41f; val by = 47f + sin(a) * 39.5f
        val len = 3f + 3f * ((k * 37 % 10) / 10f)
        val out = O(bx + cos(a) * len + penWob(k, 1.2f), by + sin(a) * len + penWob(k + 60, 1.2f))
        drawLine(hairInk, p(bx, by), p(out.x, out.y), strokeWidth = pen * .7f, cap = StrokeCap.Round)
    }

    /* ---------- the head ---------- */
    val headU = cubicPts(O(50f, 148f), O(68f, 147f), O(80f, 136f), O(84f, 124f), 8) + cubicPts(O(84f, 124f), O(90f, 110f), O(93f, 98f), O(92f, 88f), 6) +
        cubicPts(O(92f, 88f), O(93f, 72f), O(93f, 58f), O(91f, 46f), 6) + cubicPts(O(91f, 46f), O(88f, 18f), O(68f, 7f), O(50f, 7f), 10) +
        cubicPts(O(50f, 7f), O(32f, 7f), O(12f, 18f), O(9f, 46f), 10) + cubicPts(O(9f, 46f), O(7f, 58f), O(7f, 72f), O(8f, 88f), 6) +
        cubicPts(O(8f, 88f), O(7f, 98f), O(10f, 110f), O(16f, 124f), 6) + cubicPts(O(16f, 124f), O(20f, 136f), O(32f, 147f), O(50f, 148f), 8)
    val head = shaky(headU, 11)
    drawPath(head, Brush.radialGradient(listOf(skin, lerp(skin, PenInk, .12f), skinShade), center = p(44f, 66f), radius = 92f * s))
    // hatching down the right side and under the cheekbones: the light comes from the upper left
    clipPath(head) {
        var k = 0
        var x = 62f
        while (x < 104f) {
            drawLine(PenInk.copy(alpha = .22f), p(x, 30f), p(x - 16f, 150f), strokeWidth = pen * .45f)
            x += 2.4f; k++
        }
        for (side in 0..1) {
            val cx = if (side == 0) 22f else 78f
            for (j in 0..6) drawLine(PenInk.copy(alpha = .18f), p(cx - 9f + j * 2.6f, 92f), p(cx - 12f + j * 2.6f, 100f), strokeWidth = pen * .45f)
        }
    }
    penInk(head, pen * 1.4f)
    penInk(shaky(headU, 12, amt = 1.1f), pen * .5f, PenInk.copy(alpha = .55f))
    // sunken sockets
    for (e in FaceLayout.EYE) drawOval(PenInk.copy(alpha = .3f), topLeft = p(e.x - 13.5f, e.y - 10.5f), size = Size(27f * s, 20f * s))
    // forehead creases and a stitched scar
    for (j in 0..2) penInk(shaky(quadPts(O(30f + j * 2f, 36f - j * 3.4f), O(50f, 33f - j * 3.4f), O(70f - j * 2f, 36f - j * 3.4f), 8), 40 + j, false, .9f), pen * .55f, PenInk.copy(alpha = .5f))
    val scar = listOf(O(66f, 19f), O(71f, 25f), O(76f, 30f), O(80f, 36f))
    penInk(shaky(scar, 50, false), pen * .9f, lerp(PenInk, C.Riot, .35f))
    for ((i, q) in scar.withIndex()) if (i > 0) { val m = O((q.x + scar[i - 1].x) / 2f, (q.y + scar[i - 1].y) / 2f); drawLine(PenInk, p(m.x - 1.8f, m.y + 1.2f), p(m.x + 1.8f, m.y - 1.2f), strokeWidth = pen * .6f) }

    /* ---------- hair strands: flick one ---------- */
    for (k in 0 until 5) {
        val b = FaceLayout.HAIR_BASE[k]; val t = FaceLayout.HAIR_TIP[k]
        val d = decay("hair-$k", .9f)
        val ang = sin(age("hair-$k") * 22f) * 16f * d * (PI.toFloat() / 180f)
        val dx = t.x - b.x; val dy = t.y - b.y
        val tip = O(b.x + dx * cos(ang) - dy * sin(ang), b.y + dx * sin(ang) + dy * cos(ang))
        val mid = O((b.x + tip.x) / 2f - dy * .18f, (b.y + tip.y) / 2f + dx * .18f)
        val strand = shaky(quadPts(b, mid, tip, 10), 70 + k, false, .4f)
        drawPath(strand, PenInk, style = Stroke(pen * 3.4f, cap = StrokeCap.Round))
        drawPath(strand, hairInk, style = Stroke(pen * 1.6f, cap = StrokeCap.Round))
        drawPath(strand, Color.White.copy(alpha = .16f + .5f * d), style = Stroke(pen * .5f, cap = StrokeCap.Round))
        // a curl at the end
        val cs = (0..10).map { i -> val a = i / 10f * 5f; O(tip.x + cos(a) * (1.8f - i * .12f), tip.y + sin(a) * (1.8f - i * .12f)) }
        penInk(shaky(cs, 80 + k, false, .3f), pen * 1.2f)
    }

    /* ---------- the mind-control rig on the forehead: Rec ---------- */
    run {
        val rec = state.live.rec
        // wires into the scalp, electrodes, the antenna and its dish
        for (sd in listOf(-1f, 1f)) {
            val el = O(50f + sd * 11.5f, 29f)
            penInk(shaky(quadPts(el, O(50f + sd * 17f, 22f), O(50f + sd * 15f, 15f), 8), 90 + sd.toInt(), false, .3f), pen * .7f)
            penInk(shaky(quadPts(O(50f + sd * 6f, 27f), O(50f + sd * 9f, 31.5f), el, 6), 92 + sd.toInt(), false, .3f), pen * .6f)
            drawCircle(Hw.Brass, radius = 2.3f * s, center = p(el.x, el.y))
            drawCircle(PenInk, radius = 2.3f * s, center = p(el.x, el.y), style = Stroke(pen * .8f))
            drawCircle(PenInk, radius = .7f * s, center = p(el.x, el.y))
        }
        drawLine(PenInk, p(52f, 23.5f), p(57f, 13f), strokeWidth = pen * 1.1f, cap = StrokeCap.Round)
        drawOval(Hw.Metal, topLeft = p(53.5f, 12f), size = Size(7f * s, 3.2f * s))
        drawOval(PenInk, topLeft = p(53.5f, 12f), size = Size(7f * s, 3.2f * s), style = Stroke(pen * .8f))
        drawCircle(if (rec) C.Riot else lerp(C.Riot, PenInk, .7f), radius = 1.3f * s, center = p(57f, 11.4f))
        // the plate, bolted on
        drawRoundRect(Brush.verticalGradient(listOf(Hw.MetalHi, Hw.Metal, Hw.MetalLow), startY = fit.y(23f), endY = fit.y(31f)), topLeft = p(43f, 23f), size = Size(14f * s, 8f * s), cornerRadius = CornerRadius(2f * s))
        drawRoundRect(PenInk, topLeft = p(43f, 23f), size = Size(14f * s, 8f * s), cornerRadius = CornerRadius(2f * s), style = Stroke(pen))
        for (q in listOf(O(44.6f, 24.6f), O(55.4f, 24.6f), O(44.6f, 29.4f), O(55.4f, 29.4f))) drawCircle(PenInk, radius = .55f * s, center = p(q.x, q.y))
        // the lamp: pulsing red while Rec is on
        val pulse = if (rec) .6f + .4f * sin(sec * 7f) else 0f
        if (rec) drawCircle(Brush.radialGradient(listOf(C.Riot.copy(alpha = .75f * pulse), Color.Transparent), center = p(50f, 27f), radius = 7f * s), radius = 7f * s, center = p(50f, 27f))
        drawCircle(if (rec) lerp(C.Riot, Color.White, .25f * pulse) else Color(0xFF2A0E0A), radius = 2.6f * s, center = p(50f, 27f))
        drawCircle(Color.White.copy(alpha = if (rec) .7f else .2f), radius = .7f * s, center = p(49.2f, 26.2f))
        drawCircle(PenInk, radius = 2.6f * s, center = p(50f, 27f), style = Stroke(pen * .8f))
    }

    /* ---------- the valve on the left temple: Play ---------- */
    run {
        val c = FaceLayout.PLAY
        val playing = state.playing
        drawLine(Hw.MetalLow, p(c.x + 3f, c.y + .5f), p(c.x + 7f, c.y + 1.5f), strokeWidth = 1.8f * s, cap = StrokeCap.Round)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFE8C877), Hw.Brass, Color(0xFF5E4519)), center = p(c.x - 1.5f, c.y - 1.5f), radius = 7f * s), radius = 4.6f * s, center = p(c.x, c.y + 1f))
        drawCircle(PenInk, radius = 4.6f * s, center = p(c.x, c.y + 1f), style = Stroke(pen))
        // the glass dome, lit while playing
        val dome = Path().apply { addArc(androidx.compose.ui.geometry.Rect(p(c.x - 3.2f, c.y - 5.4f), Size(6.4f * s, 6.4f * s)), 180f, 180f); close() }
        if (playing) drawCircle(Brush.radialGradient(listOf(C.Lime.copy(alpha = .7f), Color.Transparent), center = p(c.x, c.y - 2.4f), radius = 8f * s), radius = 8f * s, center = p(c.x, c.y - 2.4f))
        drawPath(dome, if (playing) C.Lime.copy(alpha = .85f) else Hw.Glass.copy(alpha = .9f))
        drawPath(dome, PenInk, style = Stroke(pen * .8f))
        drawLine(Color.White.copy(alpha = .5f), p(c.x - 1.6f, c.y - 4f), p(c.x - .6f, c.y - 4.8f), strokeWidth = pen * .6f, cap = StrokeCap.Round)
        // the crank turns with the beat
        val a = if (playing) state.heardStep * (PI.toFloat() / 8f) else -PI.toFloat() * .75f
        val end = O(c.x + cos(a) * 3.6f, c.y + 1f + sin(a) * 3.6f)
        drawLine(PenInk, p(c.x, c.y + 1f), p(end.x, end.y), strokeWidth = pen * 1.2f, cap = StrokeCap.Round)
        drawCircle(Hw.Oxblood, radius = 1f * s, center = p(end.x, end.y))
    }

    /* ---------- brows ---------- */
    for (side in 0..1) {
        val v = f.brow[side].value
        val dy = if (v == null) 0f else (.5f - v) * 11f
        val a = if (side == 0) O(21f, 46f + dy) else O(79f, 46f + dy)
        val b = if (side == 0) O(41f, 42.5f + dy) else O(59f, 42.5f + dy)
        val mass = listOf(a, O((a.x + b.x) / 2f, (a.y + b.y) / 2f - 2.6f), b, O(b.x, b.y + 2.4f), O((a.x + b.x) / 2f, (a.y + b.y) / 2f + 1f), O(a.x, a.y + 1.4f))
        drawPath(shaky(mass, 120 + side), hairInk)
        for (k in 0..15) {
            val t = k / 15f
            val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t + 1f
            drawLine(PenInk, p(x, y), p(x + (if (side == 0) 2f else -2f), y - 3.2f + penWob(k + side * 20, .8f)), strokeWidth = pen * .55f, cap = StrokeCap.Round)
        }
    }

    /* ---------- eyes, bags, and the gadgets beside them ---------- */
    for (e in 0..1) {
        val c = FaceLayout.EYE[e]
        val rx = 10f; val ry = 7f
        val eye = shaky(ellipsePts(c.x, c.y, rx, ry, 30), 140 + e)
        drawPath(eye, PenPaper)
        clipPath(eye) {
            // veins
            for (k in 0 until 5) {
                val a = k * 1.25f + e
                val st = O(c.x + cos(a) * rx, c.y + sin(a) * ry)
                val en = O(c.x + cos(a) * rx * .45f, c.y + sin(a) * ry * .45f)
                penInk(shaky(listOf(st, O((st.x + en.x) / 2f + penWob(k, 1f), (st.y + en.y) / 2f), en), 150 + k + e * 10, false, .5f), pen * .4f, C.Riot.copy(alpha = .55f))
            }
            // the iris and spiral pupil: dragged by a finger, or looking at the last touch
            val (px, py) = if (f.eyeOn[e].value || "eye-${if (e == 0) "l" else "r"}" in held) f.pupil[e].value else {
                val dx = f.lookX * 100f - c.x; val dy = f.lookY * FaceLayout.H - c.y
                val nrm = hypot(dx, dy).coerceAtLeast(.01f)
                val k = (nrm / 22f).coerceAtMost(1f)
                (dx / nrm * k) to (dy / nrm * k)
            }
            val ic = O(c.x + px * (rx - 4.2f), c.y + py * (ry - 3.6f))
            val lit = f.eyeOn[e].value
            drawCircle(if (lit) lerp(C.Teal, Color.White, .15f) else lerp(C.Teal, PenInk, .5f), radius = 4.2f * s, center = p(ic.x, ic.y))
            val sp = Path()
            for (i in 0..30) {
                val a = i / 30f * 2.3f * 2f * PI.toFloat()
                val r = 3.3f * i / 30f
                val q = p(ic.x + cos(a) * r, ic.y + sin(a) * r)
                if (i == 0) sp.moveTo(q.x, q.y) else sp.lineTo(q.x, q.y)
            }
            drawPath(sp, PenInk, style = Stroke(pen * .7f, cap = StrokeCap.Round))
            drawCircle(Color.White.copy(alpha = .8f), radius = .8f * s, center = p(ic.x - 1.4f, ic.y - 1.4f))
            // Tyler (Dec 19): the eye's octave, a small number scratched on the iris (nothing at 0)
            val oc = f.eyeOct[e].intValue
            if (oc != 0) {
                val lab = tm.measure((if (oc > 0) "+" else "") + oc, TextStyle(color = C.Cream, fontSize = (4.6f * s).toSp(), fontWeight = FontWeight.Bold, fontFamily = numFont))
                val tl = Offset(fit.x(ic.x) - lab.size.width / 2f, fit.y(ic.y) - lab.size.height / 2f)
                drawCircle(PenInk.copy(alpha = .7f), radius = 3.1f * s, center = p(ic.x, ic.y))
                drawText(lab, topLeft = tl)
            }
        }
        penInk(eye, pen)
        // a blink (now and then, or the quick tap that stops a held eye): the lid shut over it for 0.15 s
        if (age("blink$e") < .15f) {
            drawPath(eye, lerp(skin, PenInk, .08f))
            val shut = quadPts(O(c.x - rx, c.y), O(c.x, c.y + ry * .7f), O(c.x + rx, c.y), 10)
            penInk(shaky(shut, 190 + e, false, .4f), pen * 1.4f)
            for (k in 1..4) { val q = shut[k * 2]; drawLine(PenInk, p(q.x, q.y), p(q.x + (q.x - c.x) * .1f, q.y + 2f), strokeWidth = pen * .55f, cap = StrokeCap.Round) }
        }
        // the heavy upper lid and its lashes; a tap on it (octave up) flicks it purple for a moment
        val lid = quadPts(O(c.x - rx - 1.5f, c.y + .5f), O(c.x, c.y - ry * 2.05f), O(c.x + rx + 1.5f, c.y + .5f), 12)
        val lidUp = decay("lidUp$e", .3f)
        if (lidUp > 0f) penInk(shaky(lid, 165 + e, false, .4f), pen * 4.5f, C.Purple.copy(alpha = .8f * lidUp))
        penInk(shaky(lid, 160 + e, false, .4f), pen * 1.8f)
        for (k in 1..5) { val q = lid[k * 2]; drawLine(PenInk, p(q.x, q.y), p(q.x + (q.x - c.x) * .12f, q.y - 2.2f), strokeWidth = pen * .55f, cap = StrokeCap.Round) }
        // the eye bags under it (tap for an octave down, hold one for a second to pick the eye's sound)
        val lidLow = decay("lidLow$e", .3f)
        for (j in 0..1) {
            val y = c.y + ry + 1.6f + j * 2.2f
            val bag = quadPts(O(c.x - 8f + j, y - 1f), O(c.x, y + 2.2f), O(c.x + 8f - j, y - 1f), 8)
            drawPath(shaky(bag, 170 + e * 2 + j, false), C.Purple.copy(alpha = .28f + .6f * lidLow), style = Stroke(pen * (1.6f + 2f * lidLow), cap = StrokeCap.Round))
            penInk(shaky(bag, 172 + e * 2 + j, false), pen * .45f, PenInk.copy(alpha = .7f))
        }
        // the gadget: a brass loupe on the left, a servo box on the right; lit while that eye holds
        val g = FaceLayout.GADGET[e]
        val on = f.eyeHold[e].value
        if (e == 0) {
            penInk(shaky(quadPts(O(g.x + 3.6f, g.y - 1f), O(g.x + 5f, g.y - 4f), O(g.x + 7f, g.y - 3.5f), 5), 180, false, .3f), pen * 1.1f, Hw.Brass)
            penInk(shaky(cubicPts(O(g.x - 2f, g.y + 3.6f), O(g.x - 4f, g.y + 7f), O(g.x - 7f, g.y + 6f), O(g.x - 8f, g.y + 9f), 8), 181, false, .3f), pen * .6f)
            if (on) drawCircle(Brush.radialGradient(listOf(C.Yellow.copy(alpha = .6f), Color.Transparent), center = p(g.x, g.y), radius = 7f * s), radius = 7f * s, center = p(g.x, g.y))
            drawCircle(if (on) C.Yellow.copy(alpha = .75f) else Hw.Glass.copy(alpha = .85f), radius = 3.3f * s, center = p(g.x, g.y))
            drawCircle(Hw.Brass, radius = 3.6f * s, center = p(g.x, g.y), style = Stroke(1.3f * s))
            drawCircle(PenInk, radius = 4.3f * s, center = p(g.x, g.y), style = Stroke(pen * .7f))
            drawLine(Color.White.copy(alpha = .6f), p(g.x - 1.6f, g.y - 1.2f), p(g.x - .6f, g.y - 2.2f), strokeWidth = pen * .6f, cap = StrokeCap.Round)
        } else {
            penInk(shaky(quadPts(O(g.x - 3.5f, g.y - 2f), O(g.x - 5f, g.y - 4f), O(g.x - 7f, g.y - 3f), 5), 182, false, .3f), pen * .8f)
            penInk(shaky(cubicPts(O(g.x + 2f, g.y + 3f), O(g.x + 4f, g.y + 7f), O(g.x + 7f, g.y + 6f), O(g.x + 8f, g.y + 9f), 8), 183, false, .3f), pen * .6f)
            drawRoundRect(Brush.verticalGradient(listOf(Hw.MetalHi, Hw.MetalLow), startY = fit.y(g.y - 3.4f), endY = fit.y(g.y + 3.4f)), topLeft = p(g.x - 3.4f, g.y - 3.4f), size = Size(6.8f * s, 6.8f * s), cornerRadius = CornerRadius(1.2f * s))
            drawRoundRect(PenInk, topLeft = p(g.x - 3.4f, g.y - 3.4f), size = Size(6.8f * s, 6.8f * s), cornerRadius = CornerRadius(1.2f * s), style = Stroke(pen * .8f))
            for (q in listOf(O(g.x - 2.5f, g.y - 2.5f), O(g.x + 2.5f, g.y - 2.5f), O(g.x - 2.5f, g.y + 2.5f), O(g.x + 2.5f, g.y + 2.5f))) drawCircle(PenInk, radius = .4f * s, center = p(q.x, q.y))
            if (on) drawCircle(Brush.radialGradient(listOf(C.Yellow.copy(alpha = .6f), Color.Transparent), center = p(g.x, g.y), radius = 7f * s), radius = 7f * s, center = p(g.x, g.y))
            drawCircle(if (on) C.Yellow else Color(0xFF2A1C08), radius = 1.8f * s, center = p(g.x, g.y))
            drawCircle(PenInk, radius = 1.8f * s, center = p(g.x, g.y), style = Stroke(pen * .6f))
        }
    }

    /* ---------- nose and cheeks ---------- */
    penInk(shaky(listOf(O(47f, 50f), O(46.2f, 62f), O(45f, 71f)), 200, false), pen * .9f)
    penInk(shaky(listOf(O(53f, 50f), O(55f, 62f), O(56.5f, 71f)), 201, false), pen * .9f)
    for (e in 0..1) {
        val c = FaceLayout.CHEEK[e]
        val d = decay(if (e == 0) "cheek-l" else "cheek-r", .55f)
        // review fix (Dec 19): the blush puffs out about 4 units on its kick, so it reads at a glance
        val r = (8.5f + 4f * d) * s
        drawCircle(Brush.radialGradient(listOf(C.Pink.copy(alpha = .3f + .6f * d), Color.Transparent), center = p(c.x, c.y), radius = r), radius = r, center = p(c.x, c.y))
        for (k in 0..2) penInk(shaky(listOf(O(c.x - 3f + k * 2.4f, c.y - 1f), O(c.x - 2f + k * 2.4f, c.y + .5f), O(c.x - 3f + k * 2.4f, c.y + 2f)), 210 + k + e * 5, false, .4f), pen * .35f, C.Riot.copy(alpha = .3f + .4f * d))
        // Dec 19 review: the left cheek is the hi-hat, so it wears a little inked hat (two cymbals on a stand) over the
        // blush; on a hit the top cymbal lifts and a quick shimmer of strokes flies off it. The right cheek stays a kick
        if (e == 0) {
            val hx = c.x - 1f; val hy = c.y - 5.5f
            val lift = 1.2f * d
            penInk(shaky(listOf(O(hx, hy + 1.4f), O(hx, hy + 6f)), 214, false, .3f), pen * .45f)
            penInk(shaky(listOf(O(hx - 1.6f, hy + 6.4f), O(hx, hy + 5.6f), O(hx + 1.6f, hy + 6.4f)), 215, false, .3f), pen * .4f)
            val low = shaky(ellipsePts(hx, hy + 1.4f, 3.4f, .8f, 16), 216)
            drawPath(low, Hw.Brass.copy(alpha = .55f)); penInk(low, pen * .55f)
            val top = shaky(ellipsePts(hx, hy - lift, 3.4f, .8f + .3f * d, 16), 217)
            drawPath(top, lerp(Hw.Brass, C.Yellow, d).copy(alpha = .6f + .3f * d)); penInk(top, pen * .55f)
            if (d > 0f) for (k in 0..4) {
                val a = (-160f + k * 35f) * PI.toFloat() / 180f
                val r0 = 4f; val r1 = 4f + 3.5f * d
                drawLine(C.Yellow.copy(alpha = .85f * d), p(hx + cos(a) * r0, hy - lift + sin(a) * r0 * .6f), p(hx + cos(a) * r1, hy - lift + sin(a) * r1 * .6f), strokeWidth = pen * .5f, cap = StrokeCap.Round)
            }
        }
    }
    run {
        val d = decay("nose", .3f)
        val c = FaceLayout.NOSE
        val bulb = shaky(ellipsePts(c.x, c.y, 6.5f + d, 5.5f - d * .8f, 24), 220)
        drawPath(bulb, Brush.radialGradient(listOf(lerp(skin, C.Pink, .25f + .3f * d), lerp(skin, PenInk, .3f)), center = p(c.x - 1.5f, c.y - 1.5f), radius = 8f * s))
        penInk(bulb, pen)
        // Dec 19 review: the nose tip is the snare, so it carries a drum's rim: a brass hoop with tension lugs round the
        // bulb, struck yellow for a moment on each hit
        val rim = shaky(ellipsePts(c.x, c.y, 7.4f + d * .6f, 6.4f + d * .4f, 28), 224, true, .3f)
        penInk(rim, pen * (1.1f + 1.4f * d), lerp(Hw.Brass, C.Yellow, d))
        penInk(shaky(ellipsePts(c.x, c.y, 8.1f, 7.1f, 28), 225, true, .3f), pen * .45f)
        for (k in 0..5) {
            val a = (k * 60f + 30f) * PI.toFloat() / 180f
            val lx = c.x + cos(a) * 7.8f; val ly = c.y + sin(a) * 6.8f
            drawRect(Hw.Metal, topLeft = p(lx - .55f, ly - .55f), size = Size(1.1f * s, 1.1f * s))
            drawRect(PenInk, topLeft = p(lx - .55f, ly - .55f), size = Size(1.1f * s, 1.1f * s), style = Stroke(pen * .35f))
        }
        drawCircle(lerp(PenInk, C.Card2, .3f), radius = .9f * s, center = p(c.x + 3.4f, c.y - 2.6f))
        if (d > 0f) drawCircle(Color.White.copy(alpha = .6f * d), radius = 1.4f * s, center = p(c.x - 2f, c.y - 2f))
        // Tyler (Dec 19): bigger nostrils, drawn about 1.4 times wider and taller to match their doubled touch area
        val nb = 1.42f
        for (e in 0..1) {
            val q = FaceLayout.NOSTRIL[e]
            val fl = decay(if (e == 0) "nostril-l" else "nostril-r", .35f)
            val g = nb * (1f + .5f * fl)
            drawOval(PenMouth, topLeft = p(q.x - 3.3f * g, q.y - 2.2f * g), size = Size(6.6f * g * s, 4.4f * g * s))
            drawOval(Color.Black.copy(alpha = .45f), topLeft = p(q.x - 2f * g, q.y - 1f * g), size = Size(4f * g * s, 2.4f * g * s))
            val wx = if (e == 0) -1f else 1f
            penInk(shaky(quadPts(O(q.x + wx * 4.5f * nb * (1f + .3f * fl), q.y - 3f * nb), O(q.x + wx * 6f * nb * (1f + .3f * fl), q.y + 1f), O(q.x, q.y + 3f * nb), 8), 230 + e, false), pen * .9f)
        }
    }

    /* ---------- the mouth: two jaws of teeth, the gold root, the silver fillings ---------- */
    val notes = f.teethNotes()
    val jaw = if (f.teethDown.isNotEmpty() || f.latchedTeeth.isNotEmpty()) 2.4f else 0f
    val tw = FaceLayout.toothW(n)
    val cavity = shaky(listOf(O(16f, 99.5f), O(50f, 99f), O(84f, 99.5f), O(81f, 112f), O(76f, 122.5f + jaw), O(50f, 125f + jaw), O(24f, 122.5f + jaw), O(19f, 112f)), 240)
    drawPath(cavity, Brush.verticalGradient(listOf(PenMouth, Color(0xFF3E0F19), PenMouth), startY = fit.y(99f), endY = fit.y(125f + jaw)))
    drawOval(lerp(C.Pink, PenMouth, .45f), topLeft = p(37f, 115f + jaw), size = Size(26f * s, 7f * s))
    val ppx = pen * .8f
    for (row in 0..1) {
        val gumY = if (row == 0) 102.4f else 120.4f + jaw
        val edgeY = if (row == 0) 110.6f else 112.2f + jaw
        for (i in 0..n) {
            val l = fit.x(FaceLayout.MOUTH_L + i * tw) + 1f
            val r = fit.x(FaceLayout.MOUTH_L + (i + 1) * tw) - 1f
            if (i == 0) {
                val hold = f.rowHold[row].value
                with(Teeth) { frontTooth(l, r, fit.y(gumY), fit.y(edgeY), Teeth.Look.Silver, if (hold) .5f else 0f, 0f, ppx, 401 + row, ring = if (hold) C.Yellow else null) }
                if (hold) drawCircle(Brush.radialGradient(listOf(C.Yellow.copy(alpha = .45f), Color.Transparent), center = Offset((l + r) / 2f, fit.y((gumY + edgeY) / 2f)), radius = tw * s), radius = tw * s, center = Offset((l + r) / 2f, fit.y((gumY + edgeY) / 2f)))
                continue
            }
            val k = row * 100 + i - 1
            // the loop's own notes sink their tooth for a moment too (review fix, Dec 19)
            val played = (f.hitAt["ptooth$k"]?.let { (now - it) / 1e9f } ?: 99f) < .18f
            val pressed = k in f.teethDown || (FaceState.TOOTH_ID + k) in f.latchedTeeth || played
            val note = notes.getOrElse(i - 1) { 0 }
            val gold = Theory.pcOf(note - state.project.root) == 0
            val ageMs = (if (played) f.hitAt["ptooth$k"] else f.hitAt["tooth$k"])?.let { (now - it) / 1_000_000L }
            with(Teeth) {
                frontTooth(l, r, fit.y(gumY), fit.y(edgeY), if (gold) Teeth.Look.Gold else Teeth.Look.Plain, if (pressed) 1f else 0f, if (pressed) wobble(ageMs) else 0f, ppx, 410 + k,
                    ring = if ((FaceState.TOOTH_ID + k) in f.latchedTeeth) C.Yellow else null)
            }
        }
        // the gum over the roots
        val gt = if (row == 0) 99.6f else 119.6f + jaw
        val gb = if (row == 0) 103.2f else 123f + jaw
        val gumPts = (0..16).map { j -> val x = FaceLayout.MOUTH_L - 1f + j * (FaceLayout.MOUTH_R - FaceLayout.MOUTH_L + 2f) / 16f; O(x, if (row == 0) (if (j % 2 == 1) gb + .8f else gb) else (if (j % 2 == 1) gt - .8f else gt)) }
        val gum = if (row == 0) shaky(listOf(O(FaceLayout.MOUTH_L - 1f, gt), O(FaceLayout.MOUTH_R + 1f, gt)) + gumPts.reversed(), 250)
            else shaky(gumPts + listOf(O(FaceLayout.MOUTH_R + 1f, gb), O(FaceLayout.MOUTH_L - 1f, gb)), 251)
        drawPath(gum, Teeth.gum)
        penInk(gum, pen * .6f)
    }
    // lips
    val upLip = shaky(cubicPts(O(15f, 99.5f), O(30f, 95.5f), O(42f, 96f), O(50f, 97.6f), 8) + cubicPts(O(50f, 97.6f), O(58f, 96f), O(70f, 95.5f), O(85f, 99.5f), 8) +
        quadPts(O(85f, 99.5f), O(50f, 101.4f), O(15f, 99.5f), 10), 260)
    drawPath(upLip, lerp(C.Pink, PenMouth, .45f))
    penInk(upLip, pen)
    val loLip = shaky(quadPts(O(17f, 122f + jaw), O(50f, 131f + jaw), O(83f, 122f + jaw), 14) + quadPts(O(83f, 122f + jaw), O(50f, 124.4f + jaw), O(17f, 122f + jaw), 10), 261)
    drawPath(loLip, Brush.verticalGradient(listOf(lerp(C.Pink, PenMouth, .25f), lerp(C.Pink, PenMouth, .6f)), startY = fit.y(122f + jaw), endY = fit.y(127f + jaw)))
    drawLine(Color.White.copy(alpha = .35f), p(40f, 125.3f + jaw), p(56f, 125.3f + jaw), strokeWidth = pen * .8f, cap = StrokeCap.Round)
    penInk(loLip, pen)

    /* ---------- the mustache: halves drop or lift the teeth an octave, the middle bends ---------- */
    run {
        val bx = f.bend * 3.5f
        val tipL = if (f.octHeld[0].value) O(23.5f, 97f) else O(25f, 87.5f)
        val tipR = if (f.octHeld[1].value) O(77f, 81.5f) else O(75f, 87.5f)
        val left = cubicPts(O(50f + bx, 89f), O(41f + bx * .6f, 87f), O(31f, 89f), tipL, 8) + cubicPts(tipL, O(31f, 96f), O(41f + bx * .6f, 96f), O(50f + bx, 93.5f), 8)
        val right = cubicPts(O(50f + bx, 89f), O(59f + bx * .6f, 87f), O(69f, 89f), tipR, 8) + cubicPts(tipR, O(69f, 96f), O(59f + bx * .6f, 96f), O(50f + bx, 93.5f), 8)
        for ((j, half) in listOf(left, right).withIndex()) {
            val path = shaky(half, 270 + j)
            drawPath(path, hairInk)
            clipPath(path) { for (k in 0..18) { val x = if (j == 0) 26f + k * 1.4f else 74f - k * 1.4f; drawLine(lerp(PenInk, C.Cream, .28f), p(x, 87f), p(x + (if (j == 0) -2f else 2f), 97f), strokeWidth = pen * .4f) } }
            penInk(path, pen * .9f)
        }
        for ((j, t) in listOf(tipL, tipR).withIndex()) {
            val cs = (0..12).map { i -> val a = i / 12f * 5.5f * (if (j == 0) -1f else 1f); O(t.x + cos(a) * (2.2f - i * .15f), t.y + sin(a) * (2.2f - i * .15f) - 1f) }
            penInk(shaky(cs, 280 + j, false, .3f), pen * 1.3f, hairInk)
        }
        val knot = shaky(ellipsePts(50f + bx, 91.3f, 3.4f, 2.8f, 16), 285)
        drawPath(knot, lerp(hairInk, C.Card2, .3f))
        penInk(knot, pen * .8f)
    }

    /* ---------- the beard, strung like a guitar: drag down through it ---------- */
    run {
        val mass = shaky(cubicPts(O(24f, 124.5f + jaw), O(26f, 136f), O(34f, 148f), O(50f, 152.5f), 10) + cubicPts(O(50f, 152.5f), O(66f, 148f), O(74f, 136f), O(76f, 124.5f + jaw), 10) +
            quadPts(O(76f, 124.5f + jaw), O(50f, 130f + jaw), O(24f, 124.5f + jaw), 8), 290)
        drawPath(mass, hairInk.copy(alpha = .92f))
        penInk(mass, pen)
        val d = decay("beard", .7f)
        for (k in 0..5) {
            val y = FaceLayout.BEARD_T + 3f + k * 4f
            val x0 = 26f + k * 2.2f; val x1 = 74f - k * 2.2f
            val amp = if (k == f.strumTier) 1.3f * d else 0f
            val pts = (0..24).map { j -> val t = j / 24f; O(x0 + (x1 - x0) * t, y + sin(t * PI.toFloat()) * amp * sin(age("beard") * 60f + j * .3f) + sin(t * 9f + k) * .35f) }
            penInk(shaky(pts, 300 + k, false, .25f), pen * .8f, lerp(PenInk, C.Cream, .4f + .4f * (if (k == f.strumTier) d else 0f)))
            for (j in 0..11) {
                val q = pts[j * 2 + 1]
                drawLine(lerp(PenInk, C.Cream, .22f), p(q.x, q.y), p(q.x + penWob(j + k * 13, .9f), q.y + 2.8f), strokeWidth = pen * .45f, cap = StrokeCap.Round)
            }
        }
    }

    }

    drawFaceGlow(state, f, fit, held, zones)
}

/** A kick on the face (the right cheek or the right nostril, played or from the loop), 1 at the hit fading to 0 in 0.22 s. */
internal fun faceKick(f: FaceState, now: Long): Float {
    fun d(k: String) = f.hitAt[k]?.let { (1f - (now - it) / 1e9f / .22f).coerceIn(0f, 1f) } ?: 0f
    return maxOf(d("cheek-r"), d("nostril-r"))
}

/** The glow on every part you can grab (MM-P133), on any skin; in edit mode the parts with a sound glow yellow. */
internal fun DrawScope.drawFaceGlow(state: AppState, f: FaceState, fit: FaceLayout.Fit, held: List<String>, zones: List<FaceLayout.Zone>, quiet: Boolean = false) {
    val now = state.nanoTime()
    val sec = (now % 600_000_000_000L) / 1e9f
    val s = fit.s
    val pen = (s * .48f).coerceAtLeast(1.5f)
    fun p(u: Float, v: Float) = fit.p(u, v)
    val pulsing = now < f.awakeUntil && held.isEmpty()
    val base = if (pulsing) .38f + .28f * sin(sec * 4.5f) else .42f
    for (z in zones) {
        if (z.id.startsWith("lip-")) continue
        val isHeld = z.id in held
        if (quiet && !f.editing) continue
        val (col, a) = when {
            f.editing -> if (FaceLayout.editFor(z.id) != null) C.Yellow to (if (z.id.startsWith("lip-") || z.id.startsWith("fill-") || z.id.startsWith("gadget-") || z.id.startsWith("lid-")) 0f else base + .2f) else C.Dim to .18f
            z.id == "rec" -> C.Riot to (if (state.live.rec) 1f else base)
            z.id == "play" -> C.Lime to (if (state.playing) 1f else base)
            z.id.startsWith("gadget-") -> C.Yellow to (if (f.eyeHold[if (z.id == "gadget-l") 0 else 1].value) .95f else base)
            z.id.startsWith("fill-") -> C.Yellow to (if (f.rowHold[if (z.id == "fill-up") 0 else 1].value) .95f else base)
            z.id.startsWith("stache") || z.id.startsWith("brow") || z.id == "beard" || z.id.startsWith("ear") || z.id.startsWith("lid-") || z.id.startsWith("bag-") -> C.Purple to base
            else -> C.Teal to base
        }
        val aa = if (isHeld) 1f else a
        val w = if (isHeld) pen * 1.4f else pen * .7f
        val r = z.bounds()
        when (z.kind) {
            FaceLayout.CIRCLE -> {
                drawCircle(col.copy(alpha = aa * .22f), radius = z.c * s, center = p(z.a, z.b), style = Stroke(w * 4f))
                drawCircle(col.copy(alpha = aa), radius = z.c * s, center = p(z.a, z.b), style = Stroke(w))
            }
            FaceLayout.BOX -> {
                val tl = p(r.left, r.top); val sz = Size(r.width * s, r.height * s)
                drawRoundRect(col.copy(alpha = aa * .22f), topLeft = tl, size = sz, cornerRadius = CornerRadius(2.5f * s), style = Stroke(w * 4f))
                drawRoundRect(col.copy(alpha = aa), topLeft = tl, size = sz, cornerRadius = CornerRadius(2.5f * s), style = Stroke(w))
            }
            else -> drawLine(col.copy(alpha = aa * .28f), p(z.a, z.b), p(z.c, z.d), strokeWidth = z.r * s * 1.6f, cap = StrokeCap.Round)
        }
    }
}
