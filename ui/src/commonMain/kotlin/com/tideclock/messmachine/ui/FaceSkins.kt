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
 * MM-P181 (Dec 22): the Face's skins. Tyler: "keep this face around but let's move to the faces that were outlined ...
 * and have each of them be a skin". Four faces from his jar drawings, in the synth monsters' pen: shaky black ink on
 * cream paper, the colour laid on in marker streaks with a shifted colour shadow like the jars.
 *
 *  Shed Head  (Your Workbench jar): thatched roof, crosshair eyes, a slatted rack for a mouth wider than his head, cables
 *             running into a collar for a beard. Classic's layout.
 *  Runny      (Bodily Functions jar): wide head, far-apart leaking eyes, the nose and nostrils in a bow-tie plate, drool.
 *  Door Mouth (the orange Neat Shit and Dye monster): one huge eye and a peephole, a spiked doorway mouth, a tongue to
 *             strum instead of a beard.
 *  Root Egg   (the green cracked lump): one eye glaring out of the broken shell and one through a crack, roots for a beard.
 *
 * Every skin has every part and every part works the same (FaceState does the playing): only where a part sits and how
 * it looks change. The touch areas are Classic's with a few moved (moved() below), so What the FAQ, the big test and
 * the touch code find each part where it is drawn.
 */
object FaceSkins {
    private fun box(id: String, l: Float, t: Float, r: Float, b: Float) = FaceLayout.Zone(id, FaceLayout.BOX, l, t, r, b)
    private fun circ(id: String, x: Float, y: Float, r: Float) = FaceLayout.Zone(id, FaceLayout.CIRCLE, x, y, r)

    /** Runny: the eyes 50 apart (Classic's are 36), their gadgets outside them, Play between them, the bow-tie nostrils. */
    private val RUNNY = listOf(
        box("eye-l", 14f, 51f, 36f, 64.5f), box("eye-r", 64f, 51f, 86f, 64.5f),
        box("lid-l", 14f, 43f, 36f, 51f), box("lid-r", 64f, 43f, 86f, 51f),
        box("bag-l", 16f, 64.5f, 34f, 74.5f), box("bag-r", 66f, 64.5f, 84f, 74.5f),
        box("brow-l", 12f, 36f, 36f, 43f), box("brow-r", 64f, 36f, 88f, 43f),
        circ("gadget-l", 6f, 48f, 5.5f), circ("gadget-r", 94f, 48f, 5.5f),
        circ("play", 50f, 46f, 6.5f),
        circ("nostril-l", 37.5f, 79f, 6.4f), circ("nostril-r", 62.5f, 79f, 6.4f),
    ).associateBy { it.id }

    /** Door Mouth and Root Egg: one huge eye on the left (the left eye), a small one on the right, Play on the right temple. */
    private val ONE_EYE = listOf(
        box("eye-l", 10f, 47f, 44f, 66f), box("lid-l", 10f, 39f, 44f, 47f), box("bag-l", 12f, 66f, 42f, 76f), box("brow-l", 10f, 32f, 44f, 39f),
        box("eye-r", 62f, 49f, 82f, 63f), box("lid-r", 62f, 41f, 82f, 49f), box("bag-r", 64f, 63f, 80f, 73f), box("brow-r", 62f, 34f, 82f, 41f),
        circ("gadget-l", 4f, 47f, 5.5f), circ("gadget-r", 91f, 56f, 5.5f),
        circ("play", 91f, 40f, 7f),
        circ("cheek-l", 18f, 84f, 8.5f),
    ).associateBy { it.id }

    fun moved(skin: String): Map<String, FaceLayout.Zone> = when (skin) {
        "runny" -> RUNNY
        "door", "root" -> ONE_EYE
        else -> emptyMap()
    }
}

/** What a skin's drawing reads: the face's state, where it sits, and the pen. */
internal class SkinCtx(val state: AppState, val f: FaceState, val fit: FaceLayout.Fit, val n: Int, val held: List<String>, val tm: TextMeasurer,
                       val numFont: FontFamily?, val zones: List<FaceLayout.Zone>) {
    val now = state.nanoTime()
    val sec = (now % 600_000_000_000L) / 1e9f
    val s = fit.s
    val pen = (s * .48f).coerceAtLeast(1.5f)
    fun p(u: Float, v: Float) = fit.p(u, v)
    fun age(key: String): Float = f.hitAt[key]?.let { (now - it) / 1e9f } ?: 99f
    fun decay(key: String, len: Float) = (1f - age(key) / len).coerceIn(0f, 1f)
    fun z(id: String): FaceLayout.Zone = zones.first { it.id == id }
    fun path(pts: List<Offset>, seed: Int, close: Boolean = true, amt: Float = .6f) = shakyPath(pts.map { fit.p(it.x, it.y) }, pen * amt, seed, close)
}

internal fun O(x: Float, y: Float) = Offset(x, y)

/** The skin on screen draws itself. */
internal fun DrawScope.drawSkin(skin: String, state: AppState, f: FaceState, fit: FaceLayout.Fit, n: Int, held: List<String>, tm: TextMeasurer, numFont: FontFamily?, zones: List<FaceLayout.Zone>) {
    val c = SkinCtx(state, f, fit, n, held, tm, numFont, zones)
    val dip = sin(faceKick(f, c.now) * PI.toFloat()) * 1f * c.s
    translate(top = dip) {
        when (skin) {
            "shed" -> drawShedHead(c)
            "runny" -> drawRunny(c)
            "door" -> drawDoorMouth(c)
            "root" -> drawRootEgg(c)
        }
    }
}

/* ---------------- the jar look ---------------- */

/** A shape in the jars' look: its colour shadow shifted down right, cream paper, marker streaks, the black pen round it. */
internal fun DrawScope.jarShape(c: SkinCtx, p: Path, col: Color, streak: Float = .8f, shadow: Boolean = true, line: Float = 1.3f) {
    if (shadow) translate(1.6f * c.s, 1.1f * c.s) { drawPath(p, col.copy(alpha = .9f)) }
    drawPath(p, PenPaper)
    penStreak(p, col.copy(alpha = streak), 2.3f * c.s)
    penInk(p, c.pen * line)
}

/** Scribbled stipple dots, the pen's shading. */
internal fun DrawScope.stipple(c: SkinCtx, cx: Float, cy: Float, rx: Float, ry: Float, count: Int, seed: Int, col: Color = PenInk) {
    for (k in 0 until count) {
        val a = penWob(seed + k, PI.toFloat()); val r = (penWob(seed + k * 7, .5f) + .5f)
        drawCircle(col, radius = c.pen * .35f, center = c.p(cx + cos(a) * rx * r, cy + sin(a) * ry * r))
    }
}

/* ---------------- parts every skin shares (each skin picks colours and draws what is round them) ---------------- */

/** The two tooth rows, their silver fillings and the gum over the roots: Classic's teeth, in this skin's tint. */
internal fun DrawScope.skinTeeth(c: SkinCtx, jaw: Float, gum: Color, tint: Color? = null) {
    val f = c.f; val n = c.n; val fit = c.fit
    val notes = f.teethNotes()
    val tw = FaceLayout.toothW(n)
    val ppx = c.pen * .8f
    for (row in 0..1) {
        val gumY = if (row == 0) 102.4f else 120.4f + jaw
        val edgeY = if (row == 0) 110.6f else 112.2f + jaw
        for (i in 0..n) {
            val l = fit.x(FaceLayout.MOUTH_L + i * tw) + 1f
            val r = fit.x(FaceLayout.MOUTH_L + (i + 1) * tw) - 1f
            if (i == 0) {
                val hold = f.rowHold[row].value
                with(Teeth) { frontTooth(l, r, fit.y(gumY), fit.y(edgeY), Teeth.Look.Silver, if (hold) .5f else 0f, 0f, ppx, 401 + row, ring = if (hold) C.Yellow else null) }
                if (hold) drawCircle(Brush.radialGradient(listOf(C.Yellow.copy(alpha = .45f), Color.Transparent), center = Offset((l + r) / 2f, fit.y((gumY + edgeY) / 2f)), radius = tw * c.s),
                    radius = tw * c.s, center = Offset((l + r) / 2f, fit.y((gumY + edgeY) / 2f)))
                continue
            }
            val k = row * 100 + i - 1
            val played = c.age("ptooth$k") < .18f
            val pressed = k in f.teethDown || (FaceState.TOOTH_ID + k) in f.latchedTeeth || played
            val note = notes.getOrElse(i - 1) { 0 }
            val gold = Theory.pcOf(note - c.state.project.root) == 0
            val ageMs = (if (played) f.hitAt["ptooth$k"] else f.hitAt["tooth$k"])?.let { (c.now - it) / 1_000_000L }
            with(Teeth) {
                frontTooth(l, r, fit.y(gumY), fit.y(edgeY), if (gold) Teeth.Look.Gold else Teeth.Look.Plain, if (pressed) 1f else 0f, if (pressed) wobble(ageMs) else 0f, ppx, 410 + k,
                    tint = if (gold) null else tint, ring = if ((FaceState.TOOTH_ID + k) in f.latchedTeeth) C.Yellow else null)
            }
        }
        val gt = if (row == 0) 99.6f else 119.6f + jaw
        val gb = if (row == 0) 103.2f else 123f + jaw
        val gumPts = (0..16).map { j -> val x = FaceLayout.MOUTH_L - 1f + j * (FaceLayout.MOUTH_R - FaceLayout.MOUTH_L + 2f) / 16f; O(x, if (row == 0) (if (j % 2 == 1) gb + .8f else gb) else (if (j % 2 == 1) gt - .8f else gt)) }
        val g = if (row == 0) c.path(listOf(O(FaceLayout.MOUTH_L - 1f, gt), O(FaceLayout.MOUTH_R + 1f, gt)) + gumPts.reversed(), 250)
            else c.path(gumPts + listOf(O(FaceLayout.MOUTH_R + 1f, gb), O(FaceLayout.MOUTH_L - 1f, gb)), 251)
        drawPath(g, gum)
        penInk(g, c.pen * .6f)
    }
}

/** How far the lower jaw drops while teeth play (Classic's 2.4 units). */
internal fun SkinCtx.jaw(): Float = if (f.teethDown.isNotEmpty() || f.latchedTeeth.isNotEmpty()) 2.4f else 0f

/**
 * One eye in its touch box: paper, red veins, a spiral pupil that follows the finger (or looks at the last touch), the
 * octave scratched on the iris, and the blink. cross: Shed Head's crosshair sight over it. grow: drawn this much past
 * its box (the big eyes).
 */
internal fun DrawScope.skinEye(c: SkinCtx, e: Int, iris: Color, round: Boolean = false, cross: Boolean = false, grow: Float = 0f, lid: Color = PenInk) {
    val f = c.f
    val zr = c.z(if (e == 0) "eye-l" else "eye-r").bounds()
    val cx = zr.center.x; val cy = zr.center.y
    var rx = zr.width / 2f - 1f + grow; var ry = zr.height / 2f - .4f + grow
    if (round) { val m = minOf(rx, ry + 2f); rx = m; ry = m }
    val eye = c.path(ellipsePts(cx, cy, rx, ry, 32), 140 + e)
    drawPath(eye, PenPaper)
    val ir = minOf(rx, ry) * .58f
    clipPath(eye) {
        for (k in 0 until 5) {
            val a = k * 1.25f + e
            val st = O(cx + cos(a) * rx, cy + sin(a) * ry)
            val en = O(cx + cos(a) * rx * .45f, cy + sin(a) * ry * .45f)
            penInk(c.path(listOf(st, O((st.x + en.x) / 2f + penWob(k, 1f), (st.y + en.y) / 2f), en), 150 + k + e * 10, false, .5f), c.pen * .4f, C.Riot.copy(alpha = .55f))
        }
        val (px, py) = if (f.eyeOn[e].value || "eye-${if (e == 0) "l" else "r"}" in c.held) f.pupil[e].value else {
            val dx = f.lookX * 100f - cx; val dy = f.lookY * FaceLayout.H - cy
            val nrm = hypot(dx, dy).coerceAtLeast(.01f)
            val k = (nrm / 22f).coerceAtMost(1f)
            (dx / nrm * k) to (dy / nrm * k)
        }
        val ic = O(cx + px * (rx - ir), cy + py * (ry - ir * .85f).coerceAtLeast(.5f))
        val lit = f.eyeOn[e].value
        drawCircle(if (lit) lerp(iris, Color.White, .15f) else lerp(iris, PenInk, .45f), radius = ir * c.s, center = c.p(ic.x, ic.y))
        val sp = Path()
        for (i in 0..30) {
            val a = i / 30f * 2.3f * 2f * PI.toFloat()
            val r = ir * .78f * i / 30f
            val q = c.p(ic.x + cos(a) * r, ic.y + sin(a) * r)
            if (i == 0) sp.moveTo(q.x, q.y) else sp.lineTo(q.x, q.y)
        }
        drawPath(sp, PenInk, style = Stroke(c.pen * .7f, cap = StrokeCap.Round))
        drawCircle(Color.White.copy(alpha = .8f), radius = ir * .2f * c.s, center = c.p(ic.x - ir * .33f, ic.y - ir * .33f))
        if (cross) {
            // Shed Head's sight: a ring and a cross through the pupil, the whole eye wide
            drawLine(PenInk.copy(alpha = .8f), c.p(cx - rx, ic.y), c.p(cx + rx, ic.y), strokeWidth = c.pen * .6f)
            drawLine(PenInk.copy(alpha = .8f), c.p(ic.x, cy - ry), c.p(ic.x, cy + ry), strokeWidth = c.pen * .6f)
            drawCircle(PenInk, radius = ir * 1.35f * c.s, center = c.p(ic.x, ic.y), style = Stroke(c.pen * .6f))
        }
        val oc = f.eyeOct[e].intValue
        if (oc != 0) {
            val lab = c.tm.measure((if (oc > 0) "+" else "") + oc, TextStyle(color = C.Cream, fontSize = (4.6f * c.s).toSp(), fontWeight = FontWeight.Bold, fontFamily = c.numFont))
            drawCircle(PenInk.copy(alpha = .7f), radius = 3.1f * c.s, center = c.p(ic.x, ic.y))
            drawText(lab, topLeft = Offset(c.fit.x(ic.x) - lab.size.width / 2f, c.fit.y(ic.y) - lab.size.height / 2f))
        }
    }
    penInk(eye, c.pen * 1.1f, lid)
    if (c.age("blink$e") < .15f) {
        drawPath(eye, lerp(PenPaper, PenInk, .12f))
        val shut = quadPts(O(cx - rx, cy), O(cx, cy + ry * .7f), O(cx + rx, cy), 10)
        penInk(c.path(shut, 190 + e, false, .4f), c.pen * 1.4f)
        for (k in 1..4) { val q = shut[k * 2]; drawLine(PenInk, c.p(q.x, q.y), c.p(q.x + (q.x - cx) * .1f, q.y + 2f), strokeWidth = c.pen * .55f, cap = StrokeCap.Round) }
    }
}

/** The heavy upper lid over an eye (it flicks purple on its octave-up tap) and the eye bag under it (purple on the down tap). */
internal fun DrawScope.skinLids(c: SkinCtx, e: Int, lashes: Boolean = true) {
    val zr = c.z(if (e == 0) "eye-l" else "eye-r").bounds()
    val cx = zr.center.x; val cy = zr.center.y
    val rx = zr.width / 2f; val ry = zr.height / 2f
    val lid = quadPts(O(cx - rx - .5f, cy + .5f), O(cx, cy - ry * 2.05f), O(cx + rx + .5f, cy + .5f), 12)
    val up = c.decay("lidUp$e", .3f)
    if (up > 0f) penInk(c.path(lid, 165 + e, false, .4f), c.pen * 4.5f, C.Purple.copy(alpha = .8f * up))
    penInk(c.path(lid, 160 + e, false, .4f), c.pen * 1.8f)
    if (lashes) for (k in 1..5) { val q = lid[k * 2]; drawLine(PenInk, c.p(q.x, q.y), c.p(q.x + (q.x - cx) * .12f, q.y - 2.2f), strokeWidth = c.pen * .55f, cap = StrokeCap.Round) }
    val bz = c.z(if (e == 0) "bag-l" else "bag-r").bounds()
    val low = c.decay("lidLow$e", .3f)
    for (j in 0..1) {
        val y = bz.top + 1.6f + j * 2.2f
        val half = bz.width / 2f - 1f
        val bag = quadPts(O(bz.center.x - half + j, y - 1f), O(bz.center.x, y + 2.2f), O(bz.center.x + half - j, y - 1f), 8)
        drawPath(c.path(bag, 170 + e * 2 + j, false), C.Purple.copy(alpha = .28f + .6f * low), style = Stroke(c.pen * (1.6f + 2f * low), cap = StrokeCap.Round))
        penInk(c.path(bag, 172 + e * 2 + j, false), c.pen * .45f, PenInk.copy(alpha = .7f))
    }
}

/** The brows: a ragged inked mass along each brow box, raised or lowered as a finger holds it. */
internal fun DrawScope.skinBrows(c: SkinCtx, col: Color, tilt: Float = 3.5f) {
    for (side in 0..1) {
        val zr = c.z(if (side == 0) "brow-l" else "brow-r").bounds()
        val v = c.f.brow[side].value
        val dy = if (v == null) 0f else (.5f - v) * 11f
        val inner = if (side == 0) zr.right - 2f else zr.left + 2f
        val outer = if (side == 0) zr.left + 2f else zr.right - 2f
        val a = O(outer, zr.bottom - 1f + dy); val b = O(inner, zr.bottom - 1f - tilt + dy)
        val mass = listOf(a, O((a.x + b.x) / 2f, (a.y + b.y) / 2f - 2.6f), b, O(b.x, b.y + 2.4f), O((a.x + b.x) / 2f, (a.y + b.y) / 2f + 1f), O(a.x, a.y + 1.4f))
        drawPath(c.path(mass, 120 + side), col)
        for (k in 0..13) {
            val t = k / 13f
            val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t + 1f
            drawLine(PenInk, c.p(x, y), c.p(x + (if (side == 0) 2f else -2f), y - 3.2f + penWob(k + side * 20, .8f)), strokeWidth = c.pen * .55f, cap = StrokeCap.Round)
        }
        penInk(c.path(mass, 124 + side), c.pen * .6f)
    }
}

/** Rec: a red lamp in a bolted ring, pulsing while Rec is on. */
internal fun DrawScope.skinRec(c: SkinCtx, ring: Color = Hw.Metal) {
    val z = c.z("rec"); val x = z.a; val y = z.b
    val rec = c.state.live.rec
    val pulse = if (rec) .6f + .4f * sin(c.sec * 7f) else 0f
    drawCircle(ring, radius = 5f * c.s, center = c.p(x, y))
    drawCircle(PenInk, radius = 5f * c.s, center = c.p(x, y), style = Stroke(c.pen))
    for (k in 0 until 4) { val a = k * PI.toFloat() / 2f + .6f; drawCircle(PenInk, radius = .55f * c.s, center = c.p(x + cos(a) * 4f, y + sin(a) * 4f)) }
    if (rec) drawCircle(Brush.radialGradient(listOf(C.Riot.copy(alpha = .75f * pulse), Color.Transparent), center = c.p(x, y), radius = 8f * c.s), radius = 8f * c.s, center = c.p(x, y))
    drawCircle(if (rec) lerp(C.Riot, Color.White, .25f * pulse) else Color(0xFF2A0E0A), radius = 2.8f * c.s, center = c.p(x, y))
    drawCircle(Color.White.copy(alpha = if (rec) .7f else .2f), radius = .7f * c.s, center = c.p(x - .8f, y - .8f))
    drawCircle(PenInk, radius = 2.8f * c.s, center = c.p(x, y), style = Stroke(c.pen * .8f))
}

/** Play: a brass valve wheel with a glass dome that glows green while the loop plays; its spoke turns with the beat. */
internal fun DrawScope.skinPlay(c: SkinCtx) {
    val z = c.z("play"); val x = z.a; val y = z.b
    val playing = c.state.playing
    if (playing) drawCircle(Brush.radialGradient(listOf(C.Lime.copy(alpha = .6f), Color.Transparent), center = c.p(x, y), radius = 8f * c.s), radius = 8f * c.s, center = c.p(x, y))
    drawCircle(Hw.Brass, radius = 4.6f * c.s, center = c.p(x, y))
    drawCircle(PenInk, radius = 4.6f * c.s, center = c.p(x, y), style = Stroke(c.pen))
    drawCircle(if (playing) C.Lime.copy(alpha = .9f) else Hw.Glass.copy(alpha = .9f), radius = 2.6f * c.s, center = c.p(x, y))
    drawCircle(PenInk, radius = 2.6f * c.s, center = c.p(x, y), style = Stroke(c.pen * .7f))
    val a = if (playing) c.state.heardStep * (PI.toFloat() / 8f) else -PI.toFloat() * .75f
    drawLine(PenInk, c.p(x, y), c.p(x + cos(a) * 4.4f, y + sin(a) * 4.4f), strokeWidth = c.pen * 1.1f, cap = StrokeCap.Round)
    drawCircle(Hw.Oxblood, radius = .9f * c.s, center = c.p(x + cos(a) * 4.4f, y + sin(a) * 4.4f))
    // a little sideways triangle on the dome: it reads as play
    val t = Path().apply { moveTo(c.fit.x(x - .9f), c.fit.y(y - 1.3f)); lineTo(c.fit.x(x + 1.3f), c.fit.y(y)); lineTo(c.fit.x(x - .9f), c.fit.y(y + 1.3f)); close() }
    drawPath(t, if (playing) PenInk else C.Lime.copy(alpha = .7f))
}

/** An eye's Hold gadget: a brass bolt with a glass lens, lit yellow while that eye holds. */
internal fun DrawScope.skinGadget(c: SkinCtx, e: Int, square: Boolean = false) {
    val z = c.z(if (e == 0) "gadget-l" else "gadget-r"); val x = z.a; val y = z.b
    val on = c.f.eyeHold[e].value
    if (on) drawCircle(Brush.radialGradient(listOf(C.Yellow.copy(alpha = .6f), Color.Transparent), center = c.p(x, y), radius = 7f * c.s), radius = 7f * c.s, center = c.p(x, y))
    if (square) {
        drawRoundRect(Hw.Metal, topLeft = c.p(x - 3.4f, y - 3.4f), size = Size(6.8f * c.s, 6.8f * c.s), cornerRadius = CornerRadius(1.2f * c.s))
        drawRoundRect(PenInk, topLeft = c.p(x - 3.4f, y - 3.4f), size = Size(6.8f * c.s, 6.8f * c.s), cornerRadius = CornerRadius(1.2f * c.s), style = Stroke(c.pen * .8f))
    } else {
        drawCircle(Hw.Brass, radius = 3.8f * c.s, center = c.p(x, y))
        drawCircle(PenInk, radius = 3.8f * c.s, center = c.p(x, y), style = Stroke(c.pen * .8f))
    }
    drawCircle(if (on) C.Yellow else Color(0xFF2A1C08), radius = 2f * c.s, center = c.p(x, y))
    drawCircle(PenInk, radius = 2f * c.s, center = c.p(x, y), style = Stroke(c.pen * .6f))
    drawLine(Color.White.copy(alpha = .55f), c.p(x - 1f, y - .7f), c.p(x - .3f, y - 1.4f), strokeWidth = c.pen * .5f, cap = StrokeCap.Round)
}

/** The ears' reactions on any skin: the left glows red while it records, the right sends little waves when it holds a sound. */
internal fun DrawScope.skinEarFx(c: SkinCtx, earPaths: List<Path>) {
    val f = c.f
    if (f.earRecording()) {
        val a = .55f + .4f * sin(c.sec * 9f)
        drawPath(earPaths[0], C.Riot.copy(alpha = .35f * a))
        drawPath(earPaths[0], C.Riot.copy(alpha = a), style = Stroke(c.pen * 2f))
    }
    if (f.earPad() >= 0) {
        val zr = c.z("ear-r").bounds()
        val d = c.decay("ear-r", .8f)
        for (k in 1..3) {
            val r = (3f + k * 2.2f) * c.s
            drawArc(C.Teal.copy(alpha = .35f + .6f * d), -50f, 100f, false, topLeft = Offset(c.fit.x(zr.center.x + 2f) - r, c.fit.y(zr.center.y) - r), size = Size(r * 2, r * 2), style = Stroke(c.pen * .8f, cap = StrokeCap.Round))
        }
        if (!f.earRecording()) { val zl = c.z("ear-l").bounds(); drawCircle(C.Teal, radius = c.pen * 1.1f, center = c.p(zl.center.x, zl.bottom - 2f)) }
    }
}

/** A cheek's blush, puffing out on its hit; the left cheek (the hat) wears a little inked hi-hat whose top cymbal lifts. */
internal fun DrawScope.skinCheeks(c: SkinCtx, blush: Color = C.Pink) {
    for (e in 0..1) {
        val z = c.z(if (e == 0) "cheek-l" else "cheek-r")
        val d = c.decay(z.id, .55f)
        val r = (z.c + 4f * d) * c.s
        drawCircle(Brush.radialGradient(listOf(blush.copy(alpha = .3f + .6f * d), Color.Transparent), center = c.p(z.a, z.b), radius = r), radius = r, center = c.p(z.a, z.b))
        for (k in 0..2) penInk(c.path(listOf(O(z.a - 3f + k * 2.4f, z.b - 1f), O(z.a - 2f + k * 2.4f, z.b + .5f), O(z.a - 3f + k * 2.4f, z.b + 2f)), 210 + k + e * 5, false, .4f), c.pen * .35f, C.Riot.copy(alpha = .3f + .4f * d))
        if (e == 0) {
            val hx = z.a - 1f; val hy = z.b - 5.5f
            val lift = 1.2f * d
            penInk(c.path(listOf(O(hx, hy + 1.4f), O(hx, hy + 6f)), 214, false, .3f), c.pen * .45f)
            val low = c.path(ellipsePts(hx, hy + 1.4f, 3.4f, .8f, 16), 216)
            drawPath(low, Hw.Brass.copy(alpha = .55f)); penInk(low, c.pen * .55f)
            val top = c.path(ellipsePts(hx, hy - lift, 3.4f, .8f + .3f * d, 16), 217)
            drawPath(top, lerp(Hw.Brass, C.Yellow, d).copy(alpha = .6f + .3f * d)); penInk(top, c.pen * .55f)
            if (d > 0f) for (k in 0..4) {
                val a = (-160f + k * 35f) * PI.toFloat() / 180f
                val r0 = 4f; val r1 = 4f + 3.5f * d
                drawLine(C.Yellow.copy(alpha = .85f * d), c.p(hx + cos(a) * r0, hy - lift + sin(a) * r0 * .6f), c.p(hx + cos(a) * r1, hy - lift + sin(a) * r1 * .6f), strokeWidth = c.pen * .5f, cap = StrokeCap.Round)
            }
        } else {
            // the right cheek is the kick: a small inked drum head that thumps
            val k = c.decay(z.id, .3f)
            val dr = c.path(ellipsePts(z.a + 1f, z.b - 5f, 3f + .6f * k, 3f + .6f * k, 18), 218)
            drawPath(dr, lerp(PenPaper, C.Yellow, .2f + .6f * k).copy(alpha = .85f)); penInk(dr, c.pen * .6f)
            drawCircle(PenInk, radius = .7f * c.s, center = c.p(z.a + 1f, z.b - 5f))
        }
    }
}

/** The nose tip is the snare on every skin: a brass rim with six lugs round it, struck yellow on each hit. */
internal fun DrawScope.skinSnareRim(c: SkinCtx, rx: Float = 7.4f, ry: Float = 6.4f) {
    val z = c.z("nose"); val d = c.decay("nose", .3f)
    penInk(c.path(ellipsePts(z.a, z.b, rx + d * .6f, ry + d * .4f, 28), 224, true, .3f), c.pen * (1.1f + 1.4f * d), lerp(Hw.Brass, C.Yellow, d))
    for (k in 0..5) {
        val a = (k * 60f + 30f) * PI.toFloat() / 180f
        val lx = z.a + cos(a) * (rx + .4f); val ly = z.b + sin(a) * (ry + .4f)
        drawRect(Hw.Metal, topLeft = c.p(lx - .55f, ly - .55f), size = Size(1.1f * c.s, 1.1f * c.s))
        drawRect(PenInk, topLeft = c.p(lx - .55f, ly - .55f), size = Size(1.1f * c.s, 1.1f * c.s), style = Stroke(c.pen * .35f))
    }
    if (d > 0f) drawCircle(Color.White.copy(alpha = .6f * d), radius = 1.4f * c.s, center = c.p(z.a - 2f, z.b - 2f))
}

/** A nostril hole that flares on its hit. */
internal fun DrawScope.skinNostril(c: SkinCtx, e: Int, scale: Float = 1.42f) {
    val z = c.z(if (e == 0) "nostril-l" else "nostril-r")
    val g = scale * (1f + .5f * c.decay(z.id, .35f))
    drawOval(PenMouth, topLeft = c.p(z.a - 3.3f * g, z.b - 2.2f * g), size = Size(6.6f * g * c.s, 4.4f * g * c.s))
    drawOval(Color.Black.copy(alpha = .45f), topLeft = c.p(z.a - 2f * g, z.b - 1f * g), size = Size(4f * g * c.s, 2.4f * g * c.s))
    penInk(c.path(ellipsePts(z.a, z.b, 3.3f * g, 2.2f * g, 16), 232 + e, true, .3f), c.pen * .7f)
}

/** The mustache (or what stands for it): the halves tip down or up while their octave is held, the middle slides with the bend. */
internal fun DrawScope.skinStache(c: SkinCtx, col: Color, hatch: Color = lerp(PenInk, C.Cream, .28f), curls: Boolean = true) {
    val f = c.f
    val bx = f.bend * 3.5f
    val tipL = if (f.octHeld[0].value) O(23.5f, 97f) else O(25f, 87.5f)
    val tipR = if (f.octHeld[1].value) O(77f, 81.5f) else O(75f, 87.5f)
    val left = cubicPts(O(50f + bx, 89f), O(41f + bx * .6f, 87f), O(31f, 89f), tipL, 8) + cubicPts(tipL, O(31f, 96f), O(41f + bx * .6f, 96f), O(50f + bx, 93.5f), 8)
    val right = cubicPts(O(50f + bx, 89f), O(59f + bx * .6f, 87f), O(69f, 89f), tipR, 8) + cubicPts(tipR, O(69f, 96f), O(59f + bx * .6f, 96f), O(50f + bx, 93.5f), 8)
    for ((j, half) in listOf(left, right).withIndex()) {
        val path = c.path(half, 270 + j)
        drawPath(path, col)
        clipPath(path) { for (k in 0..18) { val x = if (j == 0) 26f + k * 1.4f else 74f - k * 1.4f; drawLine(hatch, c.p(x, 87f), c.p(x + (if (j == 0) -2f else 2f), 97f), strokeWidth = c.pen * .4f) } }
        penInk(path, c.pen * .9f)
    }
    if (curls) for ((j, t) in listOf(tipL, tipR).withIndex()) {
        val cs = (0..12).map { i -> val a = i / 12f * 5.5f * (if (j == 0) -1f else 1f); O(t.x + cos(a) * (2.2f - i * .15f), t.y + sin(a) * (2.2f - i * .15f) - 1f) }
        penInk(c.path(cs, 280 + j, false, .3f), c.pen * 1.3f, col)
    }
    val knot = c.path(ellipsePts(50f + bx, 91.3f, 3.4f, 2.8f, 16), 285)
    drawPath(knot, lerp(col, PenPaper, .25f))
    penInk(knot, c.pen * .8f)
}

/**
 * The strummed strings (Classic's beard): six across the beard's box, tier k at 129 + 4k, the one last crossed shaking.
 * x0 and x1 give each tier's ends; sag bows them down.
 */
internal fun DrawScope.skinStrings(c: SkinCtx, col: Color, width: Float, sag: Float = 0f, x0: (Int) -> Float = { 26f + it * 2.2f }, x1: (Int) -> Float = { 74f - it * 2.2f },
                                   bead: Color? = null) {
    val f = c.f
    val d = c.decay("beard", .7f)
    for (k in 0..5) {
        val y = FaceLayout.BEARD_T + 3f + k * 4f
        val a = x0(k); val b = x1(k)
        val amp = if (k == f.strumTier) 1.3f * d else 0f
        val pts = (0..24).map { j -> val t = j / 24f; O(a + (b - a) * t, y + sin(t * PI.toFloat()) * (sag + amp * sin(c.age("beard") * 60f + j * .3f)) + sin(t * 9f + k) * .3f) }
        val lit = if (k == f.strumTier) d else 0f
        penInk(c.path(pts, 300 + k, false, .25f), c.pen * width, lerp(col, C.Cream, .35f * lit))
        if (bead != null) for (j in listOf(6, 12, 18)) drawCircle(bead, radius = c.pen * .9f, center = c.p(pts[j].x, pts[j].y))
    }
}

/** The five strands (or straws, spines, sprouts): each sways when flicked. tip draws what sits at its end. */
internal fun DrawScope.skinStrands(c: SkinCtx, col: Color, width: Float, tip: DrawScope.(Offset, Int, Float) -> Unit = { _, _, _ -> }) {
    for (k in 0 until 5) {
        val b = FaceLayout.HAIR_BASE[k]; val t = FaceLayout.HAIR_TIP[k]
        val d = c.decay("hair-$k", .9f)
        val ang = sin(c.age("hair-$k") * 22f) * 16f * d * (PI.toFloat() / 180f)
        val dx = t.x - b.x; val dy = t.y - b.y
        val end = O(b.x + dx * cos(ang) - dy * sin(ang), b.y + dx * sin(ang) + dy * cos(ang))
        val mid = O((b.x + end.x) / 2f - dy * .18f, (b.y + end.y) / 2f + dx * .18f)
        val strand = c.path(quadPts(b, mid, end, 10), 70 + k, false, .4f)
        drawPath(strand, PenInk, style = Stroke(c.pen * (width + 1.8f), cap = StrokeCap.Round))
        drawPath(strand, col, style = Stroke(c.pen * width, cap = StrokeCap.Round))
        drawPath(strand, Color.White.copy(alpha = .16f + .5f * d), style = Stroke(c.pen * .5f, cap = StrokeCap.Round))
        tip(end, k, d)
    }
}
