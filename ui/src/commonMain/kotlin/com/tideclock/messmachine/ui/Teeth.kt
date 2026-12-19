package com.tideclock.messmachine.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.engine.Theory
import kotlin.math.sin

/*
 * MM-P142 (Dec 19): the Teeth look for the Padiano, and the teeth of the Face (MM-P143). It only changes how a key is
 * drawn, never where it is, so every hit area stays the Padiano's own. Keys: natural notes are flat front teeth in a
 * gum, sharps and flats smaller fangs set higher (inside the black keys' top 60%, where they are hit), the top row hangs
 * from an upper gum and the rows under it stand up from a lower one. Squares: each square is a molar seen from above
 * (a sharp is a fang seen from above). The root is a gold tooth, an out-of-key note a chipped grey one, and a chord is
 * drool running across the teeth it covers. A press pushes the tooth into the gum with a small wobble and a white
 * click of enamel. Drawn with the creatures' pen (Pen.kt); the gum takes the skin's pink.
 */
object Teeth {
    val Enamel = Color(0xFFEFE6CF)
    val EnamelLow = Color(0xFFCDBF9C)
    val Stain = Color(0xFF9C8A55)
    val FangEnamel = Color(0xFFE6D9B4)
    val Gold = Color(0xFFE2B84E)
    val GoldLow = Color(0xFF7A5A1E)
    val Silver = Color(0xFFDCDDE3)
    val SilverLow = Color(0xFF5E616B)
    val Grey = Color(0xFF8F8C84)
    val Spit = Color(0xFFDDEFF0)

    /** The gum: the skin's pink pushed toward a dark wet red. */
    val gum: Color get() = lerp(C.Pink, PenMouth, .52f)
    val gumLow: Color get() = lerp(C.Pink, PenMouth, .78f)

    /** How many drool drips the last drawing under each name had (the big test reads it). */
    val drawn = HashMap<String, Int>()

    enum class Look { Plain, Gold, Chipped, Silver }

    /** A press's push into the gum (0 to 1) and its wobble (degrees), from how long ago it went down (ms). */
    fun push(ageMs: Long?): Float = if (ageMs == null) 0f else 1f
    fun wobble(ageMs: Long?): Float {
        if (ageMs == null || ageMs > 320) return 0f
        val t = ageMs / 320f
        return sin(t * 18.8f) * 5f * (1f - t)
    }

    private fun fills(look: Look, base: Color): Pair<Color, Color> = when (look) {
        Look.Gold -> Gold to GoldLow
        Look.Silver -> Silver to SilverLow
        Look.Chipped -> lerp(base, Grey, .65f) to lerp(EnamelLow, Grey, .7f)
        Look.Plain -> base to lerp(base, EnamelLow, .8f)
    }

    /**
     * A front tooth in the box l..r, gum side at [gumY], biting edge at [edgeY] (hang: the gum is above). push sinks it
     * toward the gum, wob tilts it around its root. seed keeps its pen line and stains its own.
     */
    fun DrawScope.frontTooth(l: Float, r: Float, gumY: Float, edgeY: Float, look: Look, push: Float, wob: Float, pen: Float, seed: Int,
                             tint: Color? = null, ring: Color? = null) {
        val dir = if (edgeY > gumY) 1f else -1f
        val len = kotlin.math.abs(edgeY - gumY)
        val sink = len * .14f * push
        val e = edgeY - dir * sink
        val w = r - l
        val inset = w * .06f
        val root = gumY - dir * len * .08f
        val pts = ArrayList<Offset>()
        // the root is a touch narrower than the bite; the bite edge is a soft uneven curve
        pts.add(Offset(l + inset * 1.6f, root))
        pts.addAll(cubicPts(Offset(l + inset * 1.6f, root), Offset(l + inset * .6f, root + dir * len * .4f), Offset(l + inset, e - dir * len * .2f), Offset(l + inset * 1.4f, e), 6))
        pts.addAll(quadPts(Offset(l + inset * 1.4f, e), Offset(l + w * .5f, e + dir * len * .07f), Offset(r - inset * 1.4f, e), 6))
        pts.addAll(cubicPts(Offset(r - inset * 1.4f, e), Offset(r - inset, e - dir * len * .2f), Offset(r - inset * .6f, root + dir * len * .4f), Offset(r - inset * 1.6f, root), 6))
        val path = shakyPath(pts, pen * .35f, seed)
        val (hi, lo) = fills(look, Enamel)
        val pivot = Offset(l + w / 2f, gumY)
        rotate(wob, pivot) {
            drawPath(path, Brush.verticalGradient(if (dir > 0) listOf(lo, hi) else listOf(hi, lo), startY = minOf(root, e), endY = maxOf(root, e)))
            if (tint != null) drawPath(path, Brush.verticalGradient(if (dir > 0) listOf(tint.copy(alpha = .45f), Color.Transparent) else listOf(Color.Transparent, tint.copy(alpha = .45f)),
                startY = minOf(root, e), endY = maxOf(root, e)))
            // stains and a crack line, from the seed so they never shimmer
            val sx = l + w * (.3f + .4f * ((seed * 37 % 100) / 100f))
            if (look == Look.Plain) drawOval(Stain.copy(alpha = .28f), topLeft = Offset(sx - w * .1f, gumY + dir * len * .18f - len * .06f), size = Size(w * .2f, len * .12f))
            if (look == Look.Chipped) {
                // a chunk out of the bite corner
                val chip = Path().apply { moveTo(r - inset, e); lineTo(r - w * .38f, e); lineTo(r - inset * .8f, e - dir * len * .28f); close() }
                drawPath(chip, PenMouth)
                penInk(shakyPath(listOf(Offset(sx, gumY + dir * len * .2f), Offset(sx + w * .08f, gumY + dir * len * .5f), Offset(sx - w * .04f, gumY + dir * len * .75f)), pen * .3f, seed + 9, false), pen * .45f)
            }
            if (look == Look.Gold || look == Look.Silver) {
                // the glint
                drawLine(Color.White.copy(alpha = .85f), Offset(l + w * .3f, gumY + dir * len * .25f), Offset(l + w * .38f, gumY + dir * len * .7f), strokeWidth = pen * .9f, cap = StrokeCap.Round)
                drawCircle(Color.White.copy(alpha = .9f), radius = pen * .7f, center = Offset(l + w * .68f, gumY + dir * len * .35f))
            } else drawLine(Color.White.copy(alpha = .35f), Offset(l + w * .28f, gumY + dir * len * .3f), Offset(l + w * .3f, e - dir * len * .15f), strokeWidth = pen * .7f, cap = StrokeCap.Round)
            if (ring != null) drawPath(path, ring, style = Stroke(pen * 1.6f))
            penInk(path, pen)
            // the click of enamel: a white spark at the bite for a moment after a press
            if (wob != 0f && push > 0f) {
                val c = Offset(l + w * .5f, e + dir * pen * 1.5f)
                for (k in 0 until 4) {
                    val a = k * 1.57f + .4f
                    drawLine(Color.White, c, Offset(c.x + kotlin.math.cos(a) * w * .22f, c.y + kotlin.math.sin(a) * w * .22f), strokeWidth = pen * .6f, cap = StrokeCap.Round)
                }
            }
        }
    }

    /** A fang: base on [baseY], point at [tipY], centred on cx, w wide at the base. */
    fun DrawScope.fang(cx: Float, w: Float, baseY: Float, tipY: Float, look: Look, push: Float, wob: Float, pen: Float, seed: Int, ring: Color? = null) {
        val dir = if (tipY > baseY) 1f else -1f
        val len = kotlin.math.abs(tipY - baseY)
        val t = tipY - dir * len * .12f * push
        val pts = cubicPts(Offset(cx - w / 2f, baseY), Offset(cx - w * .5f, baseY + dir * len * .5f), Offset(cx - w * .08f, t - dir * len * .2f), Offset(cx + w * .06f, t), 7) +
            cubicPts(Offset(cx + w * .06f, t), Offset(cx + w * .22f, t - dir * len * .3f), Offset(cx + w * .5f, baseY + dir * len * .4f), Offset(cx + w / 2f, baseY), 7)
        val path = shakyPath(pts, pen * .3f, seed)
        val (hi, lo) = fills(look, FangEnamel)
        rotate(wob, Offset(cx, baseY)) {
            // a gum collar where it comes out
            drawOval(gum, topLeft = Offset(cx - w * .62f, baseY - w * .22f), size = Size(w * 1.24f, w * .44f))
            drawPath(path, Brush.verticalGradient(if (dir > 0) listOf(lo, hi) else listOf(hi, lo), startY = minOf(baseY, t), endY = maxOf(baseY, t)))
            drawLine(Color.White.copy(alpha = .45f), Offset(cx - w * .18f, baseY + dir * len * .2f), Offset(cx - w * .04f, t - dir * len * .25f), strokeWidth = pen * .6f, cap = StrokeCap.Round)
            if (look == Look.Chipped) drawPath(Path().apply { moveTo(cx + w * .06f, t); lineTo(cx + w * .3f, t - dir * len * .25f); lineTo(cx - w * .1f, t - dir * len * .18f); close() }, PenMouth)
            if (ring != null) drawPath(path, ring, style = Stroke(pen * 1.6f))
            penInk(path, pen)
            drawOval(PenInk, topLeft = Offset(cx - w * .62f, baseY - w * .22f), size = Size(w * 1.24f, w * .44f), style = Stroke(pen * .7f))
        }
    }

    /** A molar seen from above in the cell l,t to r,b: four cusps, or a fang's single point for a sharp. */
    fun DrawScope.molar(l: Float, t: Float, r: Float, b: Float, sharp: Boolean, look: Look, push: Float, wob: Float, pen: Float, seed: Int,
                        tint: Color? = null, ring: Color? = null) {
        val w = r - l; val h = b - t
        val ins = (if (sharp) .2f else .1f) + .06f * push
        val cx = l + w / 2f; val cy = t + h / 2f
        val rx = w * (.5f - ins); val ry = h * (.5f - ins)
        // gum around the crown
        drawRect(gumLow, topLeft = Offset(l + 1f, t + 1f), size = Size(w - 2f, h - 2f))
        drawOval(gum, topLeft = Offset(cx - rx * 1.18f, cy - ry * 1.18f), size = Size(rx * 2.36f, ry * 2.36f))
        val (hi, lo) = fills(look, if (sharp) FangEnamel else Enamel)
        rotate(wob, Offset(cx, cy)) {
            // a squarish crown with soft corners, drawn as a shaky superellipse
            val n = 28
            val pts = (0 until n).map { i ->
                val a = i / n.toFloat() * 6.2832f
                val c = kotlin.math.cos(a); val s = sin(a)
                val k = .55f
                Offset(cx + rx * kotlin.math.sign(c) * kotlin.math.abs(c).let { Math2.pow(it, k) }, cy + ry * kotlin.math.sign(s) * kotlin.math.abs(s).let { Math2.pow(it, k) })
            }
            val crown = shakyPath(pts, pen * .3f, seed)
            drawPath(crown, Brush.radialGradient(listOf(hi, lo), center = Offset(cx - rx * .3f, cy - ry * .3f), radius = maxOf(rx, ry) * 1.6f))
            if (tint != null) drawPath(crown, tint.copy(alpha = .3f))
            if (sharp) {
                // a fang from above: one point, the ridges running to it
                for (k in 0 until 4) {
                    val a = k * 1.5708f + .785f
                    drawLine(lerp(lo, PenInk, .4f), Offset(cx, cy), Offset(cx + kotlin.math.cos(a) * rx * .8f, cy + sin(a) * ry * .8f), strokeWidth = pen * .55f, cap = StrokeCap.Round)
                }
                drawCircle(PenInk, radius = pen * .9f, center = Offset(cx, cy))
            } else {
                // the groove between the four cusps, and their shine
                penInk(shakyPath(quadPts(Offset(cx - rx * .75f, cy - ry * .1f), Offset(cx, cy + ry * .25f), Offset(cx + rx * .75f, cy + ry * .05f), 6), pen * .25f, seed + 3, false), pen * .55f, lerp(lo, PenInk, .5f))
                penInk(shakyPath(quadPts(Offset(cx + rx * .05f, cy - ry * .75f), Offset(cx - ry * .2f, cy), Offset(cx - rx * .02f, cy + ry * .75f), 6), pen * .25f, seed + 5, false), pen * .55f, lerp(lo, PenInk, .5f))
                for ((dx, dy) in listOf(-.42f to -.42f, .42f to -.42f, -.42f to .42f, .42f to .42f)) drawCircle(Color.White.copy(alpha = .3f), radius = minOf(rx, ry) * .16f, center = Offset(cx + rx * dx - rx * .08f, cy + ry * dy - ry * .08f))
            }
            if (look == Look.Chipped) drawPath(Path().apply { moveTo(cx + rx, cy - ry * .2f); lineTo(cx + rx * .35f, cy - ry); lineTo(cx + rx, cy - ry); close() }, gumLow)
            if (look == Look.Gold || look == Look.Silver) drawCircle(Color.White.copy(alpha = .85f), radius = pen, center = Offset(cx - rx * .4f, cy - ry * .45f))
            if (ring != null) drawPath(crown, ring, style = Stroke(pen * 1.6f))
            penInk(crown, pen)
            if (wob != 0f && push > 0f) for (k in 0 until 4) {
                val a = k * 1.57f + .4f
                drawLine(Color.White, Offset(cx + kotlin.math.cos(a) * rx * .9f, cy + sin(a) * ry * .9f), Offset(cx + kotlin.math.cos(a) * rx * 1.3f, cy + sin(a) * ry * 1.3f), strokeWidth = pen * .6f, cap = StrokeCap.Round)
            }
        }
    }

    /**
     * Drool: a wet strand sagging from tooth to tooth across [spans] (each a left and right edge) at y, with drips
     * hanging under it (gravity is always down). Each span may carry a tint (a chord family's colour) and whether it
     * sounds now (its drip runs longer and sways). Returns how many drips it drew.
     */
    fun DrawScope.drool(spans: List<Span>, y: Float, u: Float, sway: Float, name: String? = null): Int {
        if (spans.isEmpty()) { if (name != null) drawn[name] = 0; return 0 }
        val strand = Path()
        val cs = spans.map { (it.l + it.r) / 2f }
        strand.moveTo(spans.first().l + 2f, y)
        for ((i, s) in spans.withIndex()) {
            if (i > 0) {
                // a sag between neighbours, deeper the further apart they are
                val gap = cs[i] - cs[i - 1]
                strand.quadraticBezierTo((cs[i] + cs[i - 1]) / 2f, y + minOf(gap * .35f, 16f * u), s.l + 1f, y)
            }
            strand.lineTo(s.r - 1f, y)
        }
        drawPath(strand, Spit.copy(alpha = .55f), style = Stroke(4.5f * u, cap = StrokeCap.Round))
        drawPath(strand, Color.White.copy(alpha = .45f), style = Stroke(1.2f * u, cap = StrokeCap.Round))
        var n = 0
        for ((i, s) in spans.withIndex()) {
            val col = if (s.tint != null) lerp(Spit, s.tint, .35f) else Spit
            val len = (if (s.sounding) 22f else 12f) * u * (.8f + .4f * ((i * 53 % 10) / 10f))
            val x = cs[i] + (((i * 29) % 7) - 3) * u
            val ang = if (s.sounding) sin(sway + i * .9f) * 9f else 0f
            rotate(ang, Offset(x, y)) {
                val d = Path().apply {
                    moveTo(x - 2.2f * u, y)
                    cubicTo(x - 2.4f * u, y + len * .5f, x - 1.4f * u, y + len * .8f, x, y + len)
                    cubicTo(x + 1.4f * u, y + len * .8f, x + 2.4f * u, y + len * .5f, x + 2.2f * u, y)
                    close()
                }
                drawPath(d, col.copy(alpha = .78f))
                drawCircle(col.copy(alpha = .85f), radius = 2.6f * u, center = Offset(x, y + len))
                drawCircle(Color.White.copy(alpha = .7f), radius = .9f * u, center = Offset(x - .8f * u, y + len - .9f * u))
            }
            n++
        }
        if (name != null) drawn[name] = n
        return n
    }

    class Span(val l: Float, val r: Float, val tint: Color? = null, val sounding: Boolean = false)

    /** The family colour a drip takes (the slime's home, moody, pull). */
    fun famTint(mask: Int): Color? = Slime.FAMS.firstOrNull { mask and it != 0 }?.let { Slime.colorOf(it) }

    fun DrawScope.noteName(tm: TextMeasurer, font: FontFamily, p: Int, x: Float, y: Float, color: Color = PenInk) {
        drawText(tm, Theory.noteName(p), topLeft = Offset(x, y), style = TextStyle(color = color, fontSize = 9.sp, fontFamily = font, fontWeight = FontWeight.Bold))
    }
}

/** A tiny pow for floats (common Kotlin has no Float.pow on every target we build). */
internal object Math2 { fun pow(x: Float, k: Float): Float = if (x <= 0f) 0f else kotlin.math.exp(k * kotlin.math.ln(x)) }

/**
 * When each note on a Teeth row went down (for its wobble), and a frame clock that runs only for the wobble's third of
 * a second after a press, so an idle Padiano draws nothing.
 */
class TeethAnim {
    val downAt = HashMap<Int, Long>()
    val clock: MutableLongState = mutableLongStateOf(0L)
    fun age(p: Int): Long? = downAt[p]?.let { clock.longValue - it }
}

@Composable
fun rememberTeethAnim(fingers: Set<Int>): TeethAnim {
    val a = remember { TeethAnim() }
    LaunchedEffect(fingers) {
        val now = withFrameMillis { it }
        a.clock.longValue = now
        val fresh = fingers.filter { it !in a.downAt }
        a.downAt.keys.retainAll(fingers)
        for (p in fresh) a.downAt[p] = now
        if (fresh.isEmpty()) return@LaunchedEffect
        val end = now + 340
        while (true) { val t = withFrameMillis { it }; a.clock.longValue = t; if (t > end) break }
    }
    return a
}

private val BLACK_PCS = intArrayOf(1, 3, 6, 8, 10)
private fun blackKey(p: Int) = Theory.pcOf(p) in BLACK_PCS

private fun lookOf(L: NoteLook, p: Int): Teeth.Look = when {
    L.isRoot(p) -> Teeth.Look.Gold
    !L.chromatic && !L.inScale(p) -> Teeth.Look.Chipped
    else -> Teeth.Look.Plain
}

/**
 * MM-P142: one row of the Padiano's Keys drawn as a jaw, in place of the piano keys (same hit areas). upper: the row
 * hangs from a gum at the top; otherwise it stands up from a gum at the bottom.
 */
internal fun DrawScope.teethKeysRow(state: com.tideclock.messmachine.AppState, L: NoteLook, shown: List<Int>, visible: Int, ww: Float, bh: Float, bw: Float,
                                    upper: Boolean, col: Color, anim: TeethAnim, tm: TextMeasurer, font: FontFamily, name: String) {
    val h = size.height
    val g = h * .17f
    val pen = (ww * .05f).coerceIn(1.5f, 3.5f)
    drawRect(PenMouth)
    // the throat: a little lighter deep in the middle, so the jaw reads as an open mouth
    drawRect(Brush.verticalGradient(listOf(Color(0xFF3A0F18), PenMouth), startY = if (upper) h else 0f, endY = if (upper) 0f else h))
    val gumY = if (upper) g * .7f else h - g * .7f
    val edgeY = if (upper) h - pen * 1.5f else pen * 1.5f
    shown.forEachIndexed { i, p ->
        val down = p in L.down
        val inS = L.inScale(p)
        val tint = if (down) col else if (!L.chromatic && inS) col.copy(alpha = .5f) else null
        with(Teeth) { frontTooth(i * ww + 1f, (i + 1) * ww - 1f, gumY, edgeY, lookOf(L, p), if (down) 1f else 0f, if (down) wobble(anim.age(p)) else 0f, pen, p * 7 + 3,
            tint = tint, ring = if (p in L.chord) C.Pink else null) }
        if (p in L.holding) drawRect(C.Yellow, topLeft = Offset(i * ww + 4f, if (upper) g + 2f else h - g - 8f), size = Size(ww - 8f, 6f))
        if (Theory.pcOf(p) == 0 || L.isRoot(p)) with(Teeth) { noteName(tm, font, p, i * ww + 5f, if (upper) h - 34f else 8f) }
    }
    // the gum over the roots, with a ragged wet edge
    val edge = (0..(shown.size * 3)).map { k -> val x = k * size.width / (shown.size * 3f); Offset(x, if (upper) g + (if (k % 3 == 1) g * .35f else 0f) else h - g - (if (k % 3 == 1) g * .35f else 0f)) }
    val gumPath = Path().apply {
        if (upper) { moveTo(0f, 0f); lineTo(size.width, 0f) } else { moveTo(0f, h); lineTo(size.width, h) }
        for (o in edge.reversed()) lineTo(o.x + penWob(o.x.toInt(), pen * .4f), o.y)
        close()
    }
    drawPath(gumPath, Teeth.gum)
    drawPath(gumPath, Brush.verticalGradient(listOf(Color.Transparent, Teeth.gumLow.copy(alpha = .7f)), startY = if (upper) g * 1.3f else h - g * 1.3f, endY = if (upper) 0f else h))
    penInk(gumPath, pen * .8f)
    // the fangs, where the black keys are hit (their top 60%)
    for (i in 0 until minOf(visible, shown.size) - 1) {
        val b = shown[i] + 1
        if (!blackKey(b)) continue
        val down = b in L.down
        with(Teeth) { fang((i + 1) * ww, bw * .8f, if (upper) g * .8f else bh, if (upper) bh else pen * 2f, lookOf(L, b), if (down) 1f else 0f,
            if (down) wobble(anim.age(b)) else 0f, pen, b * 11 + 5, ring = if (b in L.chord) C.Pink else null) }
        if (b in L.holding) drawRect(C.Yellow, topLeft = Offset((i + 1) * ww - bw * .3f, if (upper) g + 2f else bh - 10f), size = Size(bw * .6f, 5f))
    }
    // chords: drool across the teeth of the chord
    if (state.chordMode != "off" && L.chord.isNotEmpty()) {
        val spans = ArrayList<Teeth.Span>()
        shown.forEachIndexed { i, p -> if (p in L.chord || p in L.down) spans.add(Teeth.Span(i * ww + 2f, (i + 1) * ww - 2f, null, p in L.down)) }
        for (i in 0 until minOf(visible, shown.size) - 1) { val b = shown[i] + 1; if (blackKey(b) && (b in L.chord || b in L.down)) spans.add(Teeth.Span((i + 1) * ww - bw * .35f, (i + 1) * ww + bw * .35f, null, b in L.down)) }
        spans.sortBy { it.l }
        val u = Slime.unitFor(h, ww)
        with(Teeth) { drool(spans, if (upper) h * .62f else h * .16f, u, (anim.clock.longValue % 6283L) / 1000f, name) }
    } else Teeth.drawn[name] = 0
}

/** MM-P142: the Padiano's Squares as molars seen from above, with drool where the slime ran. */
internal fun DrawScope.teethSquares(state: com.tideclock.messmachine.AppState, L: NoteLook, rows: Int, perRow: Int, sub: Int, noteAt: (Int, Int) -> Int?,
                                    col: Color, anim: TeethAnim, tm: TextMeasurer, font: FontFamily, name: String, sway: Float) {
    val P = state.project
    drawRect(Teeth.gumLow)
    val w = size.width / perRow
    val h = size.height / rows
    val pen = (minOf(w, h) * .05f).coerceIn(1.2f, 3f)
    for (r in 0 until rows) for (c in 0 until perRow) {
        val p = noteAt(r, c) ?: continue
        val i = (r % sub) * perRow + c
        val down = p in L.down
        val inS = L.inScale(p)
        with(Teeth) { molar(c * w, r * h, (c + 1) * w, (r + 1) * h, blackKey(p), lookOf(L, p), if (down) 1f else 0f, if (down) wobble(anim.age(p)) else 0f, pen, p * 13 + r,
            tint = if (down) col else if (!L.chromatic && inS) col.copy(alpha = .35f) else null, ring = if (p in L.chord) C.Pink else null) }
        if (p in L.holding) drawRect(C.Yellow, topLeft = Offset(c * w + 4f, r * h + h - 10f), size = Size(w - 8f, 6f))
        if (Theory.pcOf(p) == 0 || L.isRoot(p) || i == 0) with(Teeth) { noteName(tm, font, p, c * w + 4f, r * h + h - 24f, C.Cream) }
    }
    var drips = 0
    if (state.chordMode != "off") for (r in 0 until rows) {
        val spans = ArrayList<Teeth.Span>()
        for (c in 0 until perRow) {
            val p = noteAt(r, c) ?: continue
            val fam = Theory.families(p, Theory.setIndexOfKey(p, state.chordMode, P.scale, P.root), state.chordMode, P.scale, P.root)
            if (fam != 0) spans.add(Teeth.Span(c * w + 3f, (c + 1) * w - 3f, Teeth.famTint(fam), p in L.down))
        }
        drips += with(Teeth) { drool(spans, r * h + 4f, Slime.unitFor(h, w), sway) }
    }
    Teeth.drawn[name] = drips
}
