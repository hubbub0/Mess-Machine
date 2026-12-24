package com.tideclock.messmachine.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.tideclock.messmachine.FaceState
import com.tideclock.messmachine.engine.Theory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * MM-P234 (Dec 24): the four skins are Tyler's approved drawings ("replace the face options that you had with the face
 * options I'm uploading now"): Shed Head, Runny, Door Mouth and Root Egg, shaky black ink on cream paper with marker
 * streak colour and glows. Each drawing is one picture (composeResources drawable face_<skin>.png, made by
 * tools/faces/make.py from the very scripts that drew them), without the parts that move: the irises, the teeth and the
 * brows are drawn here in the same pen, and every reaction (a tooth lit lime while it sounds, a hit's glow, the eye's
 * octave, Hold, Rec, Play, the strum) goes on top at the part's place. Places come from the same scripts
 * (FaceArtData.kt), so each touch area sits on its drawn part.
 *
 * Coordinates: the drawings are 412 art dp wide, the Face 102 units (FaceLayout), so one unit is A art dp; the art's y at
 * unit 0 is Y0 (they were drawn on a 412 x 629 dp Face).
 */
internal object FaceArt {
    const val A = 412f / 102f
    const val Y0 = 83f + (629f - 154f * A) / 2f

    /** The drawings' own colours (the pen of the approved PNGs). */
    val Paper = PenPaper
    val Ink = PenInk
    val Mouth = PenMouth
    val Lime = Color(0xFFB8E63B)
    val Teal = Color(0xFF2BB8A8)
    val Pink = Color(0xFFF05CAD)
    val Gold = Color(0xFFD9A840)
    val Purple = Color(0xFF9978D6)
    val Silver = Color(0xFFB8BFC7)
    val Red = Color(0xFFCC2921)
    val Bolt = Color(0xFF9E998C)

    /** One tooth row: its top (art dp) and height, its curve (0 tilt, 1 wave, 2 arch, 3 a third of the arch, 4 jitter), fangs point up. */
    class Row(val yt: Float, val h: Float, val curve: Int, val up: Boolean)
    /** One eye: centre, radii, where its iris rests (art dp), the iris (0 spiral, 1 ring, 2 crosshair, 3 burst), its lid (part of the eye it covers), the ink width. */
    class Eye(val x: Float, val y: Float, val r: Float, val ry: Float, val puX: Float, val puY: Float, val iris: Int, val lid: Float, val w: Float)
    /** A pen line through points (a brow, a beard string), its width and whether it carries a paper rim. */
    class Line(val pts: List<Offset>, val w: Float, val rim: Boolean)

    class Skin(
        val img: org.jetbrains.compose.resources.DrawableResource, val imgX: Float, val imgY: Float, val imgW: Float, val imgH: Float,
        val pre: List<FaceLayout.Zone>, val post: List<FaceLayout.Zone>,
        val x0: Float, val x1: Float, val rows: List<Row>, val style: Int,
        val eyes: List<Eye>, val brows: List<Line>, val strings: List<Line>, val hair: List<Pair<Offset, Offset>>,
        val ears: List<List<Offset>>, val stache: List<Offset>,
        val nose: Offset, val noseR: Float, val nostrils: List<Offset>, val nostrilR: Offset,
        val cymbal: Offset, val cymbalR: Float, val cheek: Offset, val cheekR: Float,
        val rec: Offset, val recR: Float, val play: List<Offset>, val gadgets: List<Offset>, val gadgetR: Float,
        val split: List<Offset>?,
    )

    fun of(skin: String): Skin? = FaceArtData.skins[skin]

    /** Art dp to the Face's units. */
    fun unit(x: Float, y: Float) = Offset(x / A - 1f, (y - Y0) / A)

    /** How far a tooth row's top bends at art x (tooth i, for the jitter). */
    fun curve(kind: Int, x: Float, i: Int, row: Int): Float = when (kind) {
        0 -> -(x - 33f) * .022f
        1 -> 5f * sin((x - 40f) / 90f) - (x - 200f) * .012f
        2 -> .0011f * (x - 206f) * (x - 206f) - 2f
        3 -> .35f * (.0011f * (x - 206f) * (x - 206f) - 2f)
        else -> penWob(row * 37 + i * 11 + 5, 3f)
    }

    private fun splitAt(sk: Skin, x: Float): Float {
        val a = sk.rows[0]; val b = sk.rows[1]
        return (a.yt + curve(a.curve, x, 0, 0) + a.h + b.yt + curve(b.curve, x, 0, 1)) / 2f
    }

    /** The touch areas for a skin whose rows have n notes: the drawing's parts, with the teeth in between (their widths follow the key). */
    fun zones(skin: String, n: Int): List<FaceLayout.Zone>? {
        val sk = of(skin) ?: return null
        val w = (sk.x1 - sk.x0) / (n + 1)
        val xs = (0..40).map { sk.x0 + it * (sk.x1 - sk.x0) / 40f }
        val top = xs.minOf { sk.rows[0].yt + curve(sk.rows[0].curve, it, 0, 0) } - 2f
        val bot = xs.maxOf { sk.rows[1].yt + curve(sk.rows[1].curve, it, 0, 1) + sk.rows[1].h } + 2f
        val spl = xs.map { splitAt(sk, it) }
        val fs = splitAt(sk, sk.x0 + w / 2f)
        fun u(x: Float) = x / A - 1f
        fun v(y: Float) = (y - Y0) / A
        val teeth = listOf(
            FaceLayout.Zone("fill-up", FaceLayout.BOX, u(sk.x0), v(top), u(sk.x0 + w), v(fs)),
            FaceLayout.Zone("fill-low", FaceLayout.BOX, u(sk.x0), v(fs), u(sk.x0 + w), v(bot)),
            FaceLayout.Zone("teeth-up", FaceLayout.BOX, u(sk.x0 + w), v(top), u(sk.x1), v(spl.max())),
            FaceLayout.Zone("teeth-low", FaceLayout.BOX, u(sk.x0 + w), v(spl.min()), u(sk.x1), v(bot)),
        )
        return sk.pre + teeth + sk.post
    }

    /** The tooth under (u, v) on a drawn skin (row * 100 + note), or -1. */
    fun toothAt(skin: String, n: Int, u: Float, v: Float): Int {
        val sk = of(skin) ?: return -1
        val x = (u + 1f) * A; val y = v * A + Y0
        if (x < sk.x0 || x > sk.x1) return -1
        val i = floor((x - sk.x0) / ((sk.x1 - sk.x0) / (n + 1))).toInt()
        if (i < 1 || i > n) return -1
        val top = sk.rows[0].yt + curve(sk.rows[0].curve, x, 0, 0) - 6f
        val bot = sk.rows[1].yt + curve(sk.rows[1].curve, x, 0, 1) + sk.rows[1].h + 6f
        if (y < top || y > bot) return -1
        return (if (y < splitAt(sk, x)) 0 else 100) + i - 1
    }

    /** The beard string nearest (u, v) on a drawn skin (0 to 5: the strings as drawn, low notes first). */
    fun tierAt(skin: String, u: Float, v: Float): Int {
        val sk = of(skin) ?: return 0
        val x = (u + 1f) * A; val y = v * A + Y0
        var best = 0; var bd = Float.MAX_VALUE
        for ((k, s) in sk.strings.withIndex()) {
            for (j in 0 until s.pts.size - 1) {
                val a = s.pts[j]; val b = s.pts[j + 1]
                val dx = b.x - a.x; val dy = b.y - a.y
                val t = (((x - a.x) * dx + (y - a.y) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
                val d = hypot(x - a.x - dx * t, y - a.y - dy * t)
                if (d < bd) { bd = d; best = k }
            }
        }
        return best
    }
}

/** Drawing in art dp on the Face's fit. */
internal class ArtPen(val c: SkinCtx, val sk: FaceArt.Skin) {
    /** Screen px per art dp. */
    val k = c.s / FaceArt.A
    fun p(x: Float, y: Float) = c.fit.p(x / FaceArt.A - 1f, (y - FaceArt.Y0) / FaceArt.A)
    fun p(o: Offset) = p(o.x, o.y)
    /** A pen outline through art points: the edges cut into short steps, each nudged by the steady wobble (amt art dp). */
    fun path(pts: List<Offset>, seed: Int, close: Boolean = true, amt: Float = .6f, step: Float = 9f): Path {
        val q = ArrayList<Offset>()
        val m = if (close) pts.size else pts.size - 1
        for (i in 0 until m) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            val n = maxOf(1, (hypot(b.x - a.x, b.y - a.y) / step).toInt())
            for (j in 0 until n) q.add(Offset(a.x + (b.x - a.x) * j / n, a.y + (b.y - a.y) * j / n))
        }
        if (!close) q.add(pts.last())
        val out = Path()
        q.forEachIndexed { i, o ->
            val s = p(o.x + penWob(seed + i, amt), o.y + penWob(seed + i + 500, amt))
            if (i == 0) out.moveTo(s.x, s.y) else out.lineTo(s.x, s.y)
        }
        if (close) out.close()
        return out
    }
    fun ell(x: Float, y: Float, rx: Float, ry: Float, n: Int = 18) = (0 until n).map { i -> val a = i / n.toFloat() * 2f * PI.toFloat(); Offset(x + rx * cos(a), y + ry * sin(a)) }
    /** A smooth curve through three or more points (a brow, a cable). */
    fun curvePts(pts: List<Offset>, n: Int = 8): List<Offset> {
        if (pts.size < 3) return pts
        val out = ArrayList<Offset>()
        for (i in 0 until pts.size - 1) {
            val a = pts[maxOf(0, i - 1)]; val b = pts[i]; val cc = pts[i + 1]; val d = pts[minOf(pts.size - 1, i + 2)]
            for (j in 0 until n) {
                val t = j / n.toFloat(); val t2 = t * t; val t3 = t2 * t
                fun cr(p0: Float, p1: Float, p2: Float, p3: Float) = .5f * (2f * p1 + (-p0 + p2) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 + (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
                out.add(Offset(cr(a.x, b.x, cc.x, d.x), cr(a.y, b.y, cc.y, d.y)))
            }
        }
        out.add(pts.last())
        return out
    }
}

internal fun DrawScope.artInk(a: ArtPen, p: Path, w: Float, col: Color = FaceArt.Ink) = penInk(p, w * a.k, col)
internal fun DrawScope.artShape(a: ArtPen, p: Path, fill: Color?, streak: Color?, per: Float, w: Float) {
    if (fill != null) drawPath(p, fill)
    if (streak != null) penStreak(p, streak, per * a.k)
    if (w > 0f) artInk(a, p, w)
}
internal fun DrawScope.artGlow(a: ArtPen, p: Path, col: Color, amt: Float) {
    if (amt <= 0f) return
    for ((gw, al) in listOf(22f to .12f, 14f to .2f, 8f to .32f)) drawPath(p, col.copy(alpha = al * amt), style = Stroke(gw * a.k, cap = StrokeCap.Round))
}

/** A drawn skin: its picture, then everything that moves or lights, in the same pen. */
internal fun DrawScope.drawArtSkin(c: SkinCtx, sk: FaceArt.Skin, img: ImageBitmap?, skin: String) {
    val a = ArtPen(c, sk)
    if (img != null && img.width > 1) {
        val tl = a.p(sk.imgX, sk.imgY)
        drawImage(img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height), dstOffset = IntOffset(tl.x.roundToInt(), tl.y.roundToInt()),
            dstSize = IntSize((sk.imgW * a.k).roundToInt(), (sk.imgH * a.k).roundToInt()), filterQuality = FilterQuality.High)
    }
    artEars(a)
    artHair(a)
    artStrings(a, skin)
    artBrows(a)
    for (e in 0..1) { artEye(a, e); artGadget(a, e) }
    artRecPlay(a)
    artDrums(a)
    artStache(a, open = skin == "door")
    artTeeth(a)
}

/* ---------------- the moving parts ---------------- */

private fun DrawScope.artEye(a: ArtPen, e: Int) {
    val c = a.c; val f = c.f; val eye = a.sk.eyes[e]
    val r = eye.r
    val irisR = r * when (eye.iris) { 1 -> .62f; 3 -> .46f; else -> .56f }
    val reach = (r - irisR - eye.w * .5f - 1f).coerceAtLeast(1f) * if (eye.iris == 3) .6f else 1f
    val id = if (e == 0) "eye-l" else "eye-r"
    val (dx, dy) = if (f.eyeOn[e].value || id in c.held) f.pupil[e].value.let { it.first * reach to it.second * reach }
    else if (abs(f.lookX - .5f) < .001f && abs(f.lookY - .4f) < .001f) eye.puX to eye.puY
    else {
        val me = FaceArt.unit(eye.x, eye.y)
        val lx = f.lookX * 100f - me.x; val ly = f.lookY * FaceLayout.H - me.y
        val nrm = hypot(lx, ly).coerceAtLeast(.01f); val m = (nrm / 22f).coerceAtMost(1f) * reach * .75f
        lx / nrm * m to ly / nrm * m
    }
    val px = eye.x + dx; val py = eye.y + dy
    val lit = f.eyeOn[e].value
    val inside = a.path(a.ell(eye.x, eye.y, r - eye.w * .45f, eye.ry - eye.w * .45f, 28), 900 + e * 40, amt = .3f)
    if (lit) drawPath(a.path(a.ell(eye.x, eye.y, r + 3f, eye.ry + 3f, 28), 960 + e), FaceArt.Teal.copy(alpha = .55f), style = Stroke(9f * a.k))
    val iris = if (lit) lerp(FaceArt.Teal, Color.White, .2f) else FaceArt.Teal
    val lidTop = if (eye.lid > 0f) eye.y - eye.ry + 2f * eye.ry * eye.lid + 3.5f else -1e6f
    clipPath(inside) {
        clipRect(top = a.p(0f, lidTop).y) {
            when (eye.iris) {
                0 -> {
                    val disc = a.path(a.ell(px, py, irisR, irisR, 16), 910 + e, amt = .5f)
                    artShape(a, disc, iris, null, 0f, 2.2f)
                    val sp = (0..48).map { i -> val t = i * .33f; val rr = irisR * .84f * t / (2.6f * 2f * PI.toFloat()); Offset(px + cos(t) * rr, py + sin(t) * rr) }
                    artInk(a, a.path(sp, 0, close = false, amt = 0f, step = 99f), 2.2f)
                }
                1 -> {
                    artShape(a, a.path(a.ell(px, py, irisR, irisR, 16), 912 + e, amt = .8f), FaceArt.Paper, iris, 5f, 2.6f)
                    artShape(a, a.path(a.ell(px, py, r * .36f, r * .36f, 14), 914 + e, amt = .6f), FaceArt.Paper, null, 0f, 2.6f)
                    drawPath(a.path(a.ell(px + 1f, py, r * .19f, r * .19f, 9), 916 + e, amt = .4f), FaceArt.Ink)
                }
                2 -> {
                    artShape(a, a.path(a.ell(px, py, r * .56f, r * .52f, 14), 918 + e, amt = .8f), FaceArt.Paper, iris, 5f, 3f)
                    artInk(a, a.path(listOf(Offset(px - r * .56f, py), Offset(px + r * .56f, py + 1f)), 920 + e, close = false, amt = .5f), 3f)
                    artInk(a, a.path(listOf(Offset(px + 1f, py - r * .52f), Offset(px, py + r * .52f)), 922 + e, close = false, amt = .5f), 3f)
                }
                else -> {
                    for (i in 0 until 26) {
                        val t = i / 26f * 2f * PI.toFloat()
                        artInk(a, a.path(listOf(Offset(px + cos(t) * r * .30f, py + sin(t) * r * .30f), Offset(px + cos(t) * r * .80f, py + sin(t) * r * .80f)), 930 + i, close = false, amt = .3f), 1.6f)
                    }
                    artShape(a, a.path(a.ell(px, py, r * .46f, r * .46f, 14), 924 + e, amt = .6f), FaceArt.Paper, iris, 4f, 2.4f)
                    drawPath(a.path(a.ell(px, py, r * .22f, r * .22f, 9), 926 + e, amt = .4f), FaceArt.Ink)
                }
            }
            drawCircle(Color.White, radius = r * .085f * a.k, center = a.p(px - r * .18f, py - r * .2f))
            val oc = f.eyeOct[e].intValue
            if (oc != 0) {
                val lab = c.tm.measure((if (oc > 0) "+" else "") + oc, TextStyle(color = C.Cream, fontSize = (4.6f * c.s).toSp(), fontWeight = FontWeight.Bold, fontFamily = c.numFont))
                val ctr = a.p(px, py)
                drawCircle(FaceArt.Ink.copy(alpha = .75f), radius = 3.1f * c.s, center = ctr)
                drawText(lab, topLeft = Offset(ctr.x - lab.size.width / 2f, ctr.y - lab.size.height / 2f))
            }
        }
    }
    // the octave taps: the lid above flicks purple (up), the bag below (down)
    val up = c.decay("lidUp$e", .3f)
    if (up > 0f) {
        val arc = (0..12).map { i -> val t = PI.toFloat() * (1.08f + .84f * i / 12f); Offset(eye.x + (r + 5f) * cos(t), eye.y + (eye.ry + 5f) * sin(t)) }
        drawPath(a.path(arc, 970 + e, close = false), FaceArt.Purple.copy(alpha = .85f * up), style = Stroke(7f * a.k, cap = StrokeCap.Round))
    }
    val low = c.decay("lidLow$e", .3f)
    if (low > 0f) for (j in 0..1) {
        val y = eye.y + eye.ry + 6f + j * 6f
        drawPath(a.path(listOf(Offset(eye.x - r * (.75f - .1f * j), y), Offset(eye.x, y + 7f), Offset(eye.x + r * (.72f - .1f * j), y)), 975 + e * 2 + j, close = false),
            FaceArt.Purple.copy(alpha = .85f * low), style = Stroke(5f * a.k, cap = StrokeCap.Round))
    }
    if (c.age("blink$e") < .15f) {
        drawPath(inside, lerp(FaceArt.Paper, FaceArt.Ink, .1f))
        val shut = (0..10).map { i -> val t = i / 10f; Offset(eye.x - r + 2f * r * t, eye.y + eye.ry * .45f * sin(t * PI.toFloat())) }
        artInk(a, a.path(shut, 980 + e, close = false), 4f)
        for (q in listOf(2, 4, 6, 8)) { val o = shut[q]; artInk(a, a.path(listOf(o, Offset(o.x + (o.x - eye.x) * .08f, o.y + 6f)), 985 + q, close = false, amt = .2f), 1.8f) }
    }
}

/** An eye's Hold: a bolt with a glass lens beside the eye, lit yellow while that eye holds. */
private fun DrawScope.artGadget(a: ArtPen, e: Int) {
    val c = a.c
    val g = a.sk.gadgets[e]
    val ctr = c.p(g.x, g.y)
    val x = (g.x + 1f) * FaceArt.A; val y = g.y * FaceArt.A + FaceArt.Y0
    val r = a.sk.gadgetR * FaceArt.A * .66f
    val on = c.f.eyeHold[e].value
    if (on) drawCircle(Brush.radialGradient(listOf(C.Yellow.copy(alpha = .65f), Color.Transparent), center = ctr, radius = r * 2.3f * a.k), radius = r * 2.3f * a.k, center = ctr)
    artShape(a, a.path(a.ell(x, y, r, r, 12), 1000 + e, amt = .5f), FaceArt.Paper, FaceArt.Bolt, 4f, 2.4f)
    artShape(a, a.path(a.ell(x, y, r * .56f, r * .56f, 10), 1004 + e, amt = .3f), if (on) C.Yellow else Color(0xFF2A1C08), null, 0f, 1.8f)
    drawCircle(Color.White.copy(alpha = .7f), radius = r * .14f * a.k, center = a.p(x - r * .2f, y - r * .22f))
}

private fun DrawScope.artBrows(a: ArtPen) {
    val c = a.c
    for ((side, b) in a.sk.brows.withIndex()) {
        val v = c.f.brow[side].value
        val dy = if (v == null) 0f else (.5f - v) * 22f
        val pts = a.curvePts(b.pts.map { Offset(it.x, it.y + dy) })
        val p = a.path(pts, 1100 + side * 50, close = false, amt = .5f, step = 99f)
        if (v != null) artGlow(a, p, FaceArt.Purple, 1f)
        if (b.rim) drawPath(p, FaceArt.Paper, style = Stroke((b.w + 5.5f) * a.k, cap = StrokeCap.Round))
        artInk(a, p, b.w)
    }
}

private fun DrawScope.artRecPlay(a: ArtPen) {
    val c = a.c
    if (c.state.live.rec) {
        val pulse = .6f + .4f * sin(c.sec * 7f)
        val ctr = a.p(a.sk.rec)
        drawCircle(Brush.radialGradient(listOf(FaceArt.Red.copy(alpha = .8f * pulse), Color.Transparent), center = ctr, radius = 34f * a.k), radius = 34f * a.k, center = ctr)
        drawCircle(lerp(FaceArt.Red, Color.White, .35f * pulse), radius = a.sk.recR * .7f * a.k, center = ctr)
        drawCircle(Color.White.copy(alpha = .8f), radius = 3.4f * a.k, center = a.p(a.sk.rec.x - 3f, a.sk.rec.y - 3f))
    }
    if (c.state.playing) {
        val beat = c.state.heardStep.let { if (it >= 0 && it % 4 == 0) 1f else .55f }
        val pl = a.sk.play
        val ctr = a.p(pl.sumOf { it.x.toDouble() }.toFloat() / pl.size, pl.sumOf { it.y.toDouble() }.toFloat() / pl.size)
        drawCircle(Brush.radialGradient(listOf(FaceArt.Lime.copy(alpha = .85f * beat), Color.Transparent), center = ctr, radius = 36f * a.k), radius = 36f * a.k, center = ctr)
        val tag = a.path(pl, 1200, amt = .4f)
        drawPath(tag, FaceArt.Lime.copy(alpha = .5f * beat))
        artInk(a, tag, 2.8f)
    }
}

/** The drums: the cymbal (left cheek, the hat), the pink spiral cheek (the kick), the snare nose and the nostrils. */
private fun DrawScope.artDrums(a: ArtPen) {
    val c = a.c; val sk = a.sk
    val hat = c.decay("cheek-l", .55f)
    if (hat > 0f) {
        val x = sk.cymbal.x; val y = sk.cymbal.y; val r = sk.cymbalR
        val top = a.path(a.ell(x - 1f, y - 3f - 4f * hat, r, 5.5f, 12), 1300, amt = .4f)
        drawPath(top, C.Yellow.copy(alpha = .55f * hat))
        artGlow(a, top, FaceArt.Gold, hat)
        for (i in 0..4) {
            val t = (-160f + i * 35f) * PI.toFloat() / 180f
            artInk(a, a.path(listOf(Offset(x + cos(t) * (r + 2f), y - 6f + sin(t) * 7f), Offset(x + cos(t) * (r + 2f + 12f * hat), y - 6f + sin(t) * (7f + 8f * hat))), 1310 + i, close = false, amt = .2f), 2f, C.Yellow.copy(alpha = hat))
        }
    }
    val kick = c.decay("cheek-r", .55f)
    if (kick > 0f) {
        val ctr = a.p(sk.cheek); val rr = (sk.cheekR + 12f * kick) * a.k
        drawCircle(Brush.radialGradient(listOf(FaceArt.Pink.copy(alpha = .75f * kick), Color.Transparent), center = ctr, radius = rr * 1.4f), radius = rr * 1.4f, center = ctr)
    }
    val sn = c.decay("nose", .3f)
    if (sn > 0f) {
        val ring = a.path(a.ell(sk.nose.x, sk.nose.y, sk.noseR + 2f, sk.noseR * .95f + 2f, 20), 1320, amt = .4f)
        artGlow(a, ring, C.Yellow, sn)
        drawPath(ring, C.Yellow.copy(alpha = sn), style = Stroke((3f + 4f * sn) * a.k))
        drawCircle(Color.White.copy(alpha = .7f * sn), radius = 5f * a.k, center = a.p(sk.nose.x - 6f, sk.nose.y - 6f))
    }
    for ((e, n) in sk.nostrils.withIndex()) {
        val d = c.decay(if (e == 0) "nostril-l" else "nostril-r", .35f)
        if (d <= 0f) continue
        val g = 1f + .45f * d
        val hole = a.path(a.ell(n.x, n.y, sk.nostrilR.x * g, sk.nostrilR.y * g, 12), 1330 + e, amt = .5f)
        artGlow(a, hole, FaceArt.Pink, d)
        drawPath(hole, FaceArt.Mouth)
        artInk(a, hole, 3f)
    }
}

/** The mustache (or the lip lines over Door Mouth's mouth): each half glows while its octave is held, the middle while it bends. */
private fun DrawScope.artStache(a: ArtPen, open: Boolean) {
    val c = a.c; val f = c.f
    val pts = a.sk.stache
    val p = a.path(pts, 1400, close = !open, amt = .3f)
    val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }; val mid = (minX + maxX) / 2f
    val half = 4.5f * FaceArt.A
    fun glowPart(x0: Float, x1: Float, amt: Float) {
        if (amt <= 0f) return
        clipRect(left = a.p(x0, 0f).x, right = a.p(x1, 0f).x) {
            drawPath(p, FaceArt.Purple.copy(alpha = .38f * amt), style = Stroke(16f * a.k, cap = StrokeCap.Round))
            if (!open) drawPath(p, FaceArt.Purple.copy(alpha = .3f * amt))
        }
    }
    glowPart(minX - 20f, mid - half, if (f.octHeld[0].value) 1f else 0f)
    glowPart(mid + half, maxX + 20f, if (f.octHeld[1].value) 1f else 0f)
    val bend = f.bend
    if ("stache-m" in c.held || abs(bend) > .01f) {
        val sh = bend * 10f
        glowPart(mid - half + sh, mid + half + sh, 1f)
    }
}

/** A beard string just strummed shakes and glows lime. */
private fun DrawScope.artStrings(a: ArtPen, skin: String) {
    val c = a.c; val f = c.f
    val d = c.decay("beard", .7f)
    val k = f.strumTier
    if (d <= 0f || k !in a.sk.strings.indices) return
    val s = a.sk.strings[k]
    val pts = a.curvePts(s.pts, 6)
    val amp = 3.5f * d
    val ph = c.age("beard") * 60f
    val wob = pts.mapIndexed { i, o ->
        val q = pts[minOf(i + 1, pts.size - 1)]; val pq = pts[maxOf(i - 1, 0)]
        val tx = q.x - pq.x; val ty = q.y - pq.y; val n = sqrt(tx * tx + ty * ty).coerceAtLeast(.01f)
        val t = i / (pts.size - 1f)
        val m = amp * sin(t * PI.toFloat()) * sin(ph + i * .5f)
        Offset(o.x - ty / n * m, o.y + tx / n * m)
    }
    val p = a.path(wob, 1500 + k, close = false, amt = .2f, step = 99f)
    artGlow(a, p, FaceArt.Lime, d)
    when (skin) {
        "shed" -> { drawPath(p, FaceArt.Paper, style = Stroke(13.5f * a.k, cap = StrokeCap.Round)); artInk(a, p, 8f); artInk(a, p, 3.6f, lerp(FaceArt.Purple, FaceArt.Lime, d)) }
        "root" -> { drawPath(p, FaceArt.Paper, style = Stroke(18.5f * a.k, cap = StrokeCap.Round)); artInk(a, p, 13f); artInk(a, p, 8f, lerp(FaceArt.Purple, FaceArt.Lime, d)) }
        "door" -> artInk(a, p, 3.6f, lerp(FaceArt.Purple, FaceArt.Lime, d))
        else -> artInk(a, p, 4f, lerp(FaceArt.Purple, FaceArt.Lime, d))
    }
}

/** A strand (straw, tuft, horn, grass) flicked glows lime, with two flick marks at its tip. */
private fun DrawScope.artHair(a: ArtPen) {
    val c = a.c
    for ((k, h) in a.sk.hair.withIndex()) {
        val d = c.decay("hair-$k", .9f)
        if (d <= 0f) continue
        val b = c.p(h.first.x, h.first.y); val t = c.p(h.second.x, h.second.y)
        val line = Path().apply { moveTo(b.x, b.y); lineTo(t.x, t.y) }
        artGlow(a, line, FaceArt.Lime, d)
        val sw = sin(c.age("hair-$k") * 22f) * d
        val dx = t.x - b.x; val dy = t.y - b.y; val n = hypot(dx, dy).coerceAtLeast(1f)
        for (j in 1..2) {
            val o = 6f * j * a.k
            val m = Offset(t.x - dy / n * o * sw, t.y + dx / n * o * sw)
            drawLine(FaceArt.Lime.copy(alpha = d), Offset(m.x - dx / n * 6f * a.k, m.y - dy / n * 6f * a.k), Offset(m.x + dx / n * 4f * a.k, m.y + dy / n * 4f * a.k), strokeWidth = 2.4f * a.k, cap = StrokeCap.Round)
        }
    }
}

/** The ears: the left glows red while it records, the right sends waves while it holds a sound. */
private fun DrawScope.artEars(a: ArtPen) {
    val c = a.c; val f = c.f
    if (f.earRecording()) {
        val pulse = .55f + .4f * sin(c.sec * 9f)
        val ear = a.path(a.sk.ears[0], 1600, amt = .3f)
        drawPath(ear, FaceArt.Red.copy(alpha = .35f * pulse))
        artGlow(a, ear, FaceArt.Red, pulse)
    }
    if (f.earPad() >= 0) {
        val e = a.sk.ears[1]; val d = c.decay("ear-r", .8f)
        val cx = e.maxOf { it.x }; val cy = (e.minOf { it.y } + e.maxOf { it.y }) / 2f
        for (j in 1..3) {
            val rr = (6f + j * 7f) * a.k; val ctr = a.p(cx - 4f, cy)
            drawArc(FaceArt.Teal.copy(alpha = .4f + .55f * d), -50f, 100f, false, topLeft = Offset(ctr.x - rr, ctr.y - rr), size = Size(rr * 2f, rr * 2f), style = Stroke(3f * a.k, cap = StrokeCap.Round))
        }
        if (!f.earRecording()) { val l = a.sk.ears[0]; drawCircle(FaceArt.Teal, radius = 4f * a.k, center = a.p((l.minOf { it.x } + l.maxOf { it.x }) / 2f, l.maxOf { it.y } - 6f)) }
    }
}

/** Both tooth rows in the drawing's style, as many teeth as the key has notes; the silver filling first (that row's Hold). */
private fun DrawScope.artTeeth(a: ArtPen) {
    val c = a.c; val f = c.f; val sk = a.sk
    val n = c.n
    val notes = f.teethNotes()
    val total = n + 1
    val w = (sk.x1 - sk.x0) / total
    for ((row, rw) in sk.rows.withIndex()) {
        for (i in 0 until total) {
            val seed = 2000 + row * 300 + i * 17
            fun j(s: Int, amt: Float) = penWob(seed + s, amt)
            val x = sk.x0 + i * w
            val kk = rw.yt + FaceArt.curve(rw.curve, x + w / 2f, i, row)
            val hh = rw.h * (.97f + j(1, .07f))
            val kidx = row * 100 + i - 1
            val pressed = i > 0 && (kidx in f.teethDown || (FaceState.TOOTH_ID + kidx) in f.latchedTeeth || c.age("ptooth$kidx") < .18f)
            // a sounding tooth sinks into its gum a little
            val k = kk + (if (pressed) (if (row == 0) -2.5f else 2.5f) else 0f)
            val g = 1.2f
            val pts = when (sk.style) {
                0 -> listOf(Offset(x + g + j(2, 1f), k + j(3, 1f)), Offset(x + w - g + j(4, 1f), k + j(5, 1f)), Offset(x + w - g + j(6, 1.5f) - .5f, k + hh), Offset(x + w * .5f, k + hh + j(7, 2f)), Offset(x + g + j(8, 1.5f) + .5f, k + hh + j(9, 1.5f) - .5f))
                1 -> listOf(Offset(x + g + 2f, k), Offset(x + w - g - 2f, k), Offset(x + w - g, k + hh * .55f), Offset(x + w * .62f, k + hh), Offset(x + w * .35f, k + hh), Offset(x + g, k + hh * .55f))
                else -> if (rw.up) listOf(Offset(x + g, k), Offset(x + w - g, k), Offset(x + w - g - 1f, k + hh * .62f), Offset(x + w * .5f, k + hh), Offset(x + g + 1f, k + hh * .62f))
                    else listOf(Offset(x + g, k + hh), Offset(x + w - g, k + hh), Offset(x + w - g - 1f, k + hh * .38f), Offset(x + w * .5f, k), Offset(x + g + 1f, k + hh * .38f))
            }
            val path = a.path(pts, seed + 40, amt = .55f)
            if (i == 0) {
                val hold = f.rowHold[row].value
                if (hold) artGlow(a, path, C.Yellow, 1f)
                artShape(a, path, FaceArt.Paper, FaceArt.Silver, 5f, 2.7f)
                drawPath(a.path(a.ell(x + w / 2f, k + hh / 2f, 4f, 4f, 7), seed + 60, amt = .3f), if (hold) C.Yellow else Color(0xFF403D42))
                artInk(a, a.path(a.ell(x + w / 2f, k + hh / 2f, 4f, 4f, 7), seed + 60, amt = .3f), 1.4f)
                if (hold) drawPath(path, C.Yellow, style = Stroke(3f * a.k))
                continue
            }
            val note = notes.getOrElse(i - 1) { 0 }
            val gold = Theory.pcOf(note - c.state.project.root) == 0
            val streak = when { pressed -> FaceArt.Lime; gold -> FaceArt.Gold; else -> null }
            if (pressed) artGlow(a, path, FaceArt.Lime, .8f)
            artShape(a, path, FaceArt.Paper, streak, 5f, 2.7f)
            if ((FaceState.TOOTH_ID + kidx) in f.latchedTeeth) drawPath(path, C.Yellow, style = Stroke(3f * a.k))
            if (!pressed && j(11, .5f) + .5f < .35f) {
                val u = .3f + (j(12, .5f) + .5f) * .35f
                val v = listOf(.06f, .12f, .45f)[((j(13, .5f) + .5f) * 2.99f).toInt()]
                val dd = listOf(-.13f, .13f, .08f)[((j(14, .5f) + .5f) * 2.99f).toInt()]
                artInk(a, a.path(listOf(Offset(x + w * u, k + hh * v), Offset(x + w * (u + dd), k + hh * (v + .16f)), Offset(x + w * (u + dd * .3f), k + hh * (v + .27f)), Offset(x + w * (u + dd * 1.4f), k + hh * (v + .42f))), seed + 80, close = false, amt = .5f), 1.1f)
            }
        }
    }
    sk.split?.let { artInk(a, a.path(it, 2900, close = false, amt = .8f), 3f) }
}
