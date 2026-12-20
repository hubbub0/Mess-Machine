package com.tideclock.messmachine.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.tideclock.messmachine.engine.Theory

/**
 * MM-P17 (Dec 5, reaffirmed Dec 7): chord slime, in place of MM-P12's stripes. One continuous run across a row of chord
 * keys: an even top band whose colour shifts key to key with each chord's families (Theory.families), and drips hanging
 * from it, one per family the chord belongs to (one to three). Home lime, Moody sky blue, Pull orange (the skin's own
 * shades). No flat bottoms: the band's underside and every drip are rounded. Three shapes per colour, picked so
 * neighbours differ, from a fixed seed (never per frame). Sky drips are short so they stay clear of the chord name. Drips
 * sway a little while their chord sounds and are still otherwise. Content: only on Padiano keys, chord slots and pads.
 */
object Slime {
    /** The three families in drawing order, with their bit in Theory.families. */
    val FAMS = intArrayOf(Theory.FAM_HOME, Theory.FAM_MOODY, Theory.FAM_PULL)
    val NAMES = listOf("Home", "Moody", "Pull")

    fun colorOf(fam: Int): Color = when (fam) {
        Theory.FAM_HOME -> C.Lime
        Theory.FAM_MOODY -> Color(C.skin.sky)
        else -> Color(C.skin.orange)
    }

    /** One key in a run: its left and right edge (px), the chord's family bits, and whether it sounds now. */
    class Cell(val left: Float, val right: Float, val mask: Int, val sounding: Boolean = false)

    /** One drip: which family, which of its three shapes, its x, its size, and the key it hangs from. */
    class Drip(val fam: Int, val shape: Int, val x: Float, val k: Float, val cell: Int)

    /** How many drips the last run drawn under each name had (the test reads it). */
    val drawn = HashMap<String, Int>()

    private class Rnd(var seed: Int) { fun next(): Float { seed = ((seed.toLong() * 16807L) % 2147483647L).toInt(); return seed / 2147483647f } }

    /**
     * Where the drips go: one per family per key, each family's slice of the key, and for each family a shape that is
     * never the one its last drip used, so neighbours never repeat. Fixed by the seed: the same every frame.
     */
    fun plan(cells: List<Cell>, seed: Int = 7, one: Boolean = false): List<Drip> {
        val rnd = Rnd(seed.coerceAtLeast(1))
        val used = intArrayOf(-1, -1, -1)
        val out = ArrayList<Drip>()
        for ((i, c) in cells.withIndex()) {
            val fams = FAMS.filter { c.mask and it != 0 }.let { if (one) it.take(1) else it }
            val n = fams.size
            for ((j, f) in fams.withIndex()) {
                val a = c.left + (c.right - c.left) * j / n; val b = c.left + (c.right - c.left) * (j + 1) / n
                val fi = FAMS.indexOf(f)
                val pick = (used[fi] + 1 + (rnd.next() * 2).toInt()) % 3
                used[fi] = pick
                val x = (a + b) / 2 + (rnd.next() - .5f) * (b - a) * .25f
                out.add(Drip(f, pick, x, .85f + rnd.next() * .3f, i))
            }
        }
        return out
    }

    // the shapes, from the Color System page, in design units around (x, y) at the band's underside:
    // a path (start, then cubic triplets) and extra blobs (cx, cy, rx, ry) and a shine (cx, cy, r)
    private class Shape(val path: FloatArray, val blobs: FloatArray = FloatArray(0), val shine: FloatArray? = null)
    private val SHAPES: Array<Array<Shape>> = arrayOf(
        arrayOf( // Home: a fat drop, a double drop, a short drop with a bead
            Shape(floatArrayOf(-14f, 0f, -15f, 14f, -10f, 26f, 0f, 27f, 10f, 26f, 15f, 14f, 14f, 0f), shine = floatArrayOf(-5f, 9f, 2.2f)),
            Shape(floatArrayOf(-16f, 0f, -17f, 12f, -12f, 21f, -6f, 20f, -2f, 19f, -1f, 13f, 0f, 13f, 1f, 17f, 4f, 25f, 9f, 24f, 15f, 23f, 17f, 10f, 16f, 0f), shine = floatArrayOf(8f, 12f, 1.8f)),
            Shape(floatArrayOf(-13f, 0f, -13f, 10f, -7f, 16f, 0f, 16f, 7f, 16f, 13f, 10f, 13f, 0f), blobs = floatArrayOf(3f, 24f, 4f, 4f)),
        ),
        arrayOf( // Moody: a thin drip, a drip with a falling drop, a kinked drip
            Shape(floatArrayOf(-6f, 0f, -6f, 16f, -5f, 27f, 0f, 30f, 5f, 27f, 6f, 16f, 6f, 0f), shine = floatArrayOf(-2f, 8f, 1.5f)),
            Shape(floatArrayOf(-6f, 0f, -6f, 12f, -4f, 19f, 0f, 21f, 4f, 19f, 6f, 12f, 6f, 0f), blobs = floatArrayOf(0f, 30f, 4f, 5f)),
            Shape(floatArrayOf(-5f, 0f, -4f, 12f, -1f, 17f, -4f, 24f, -7f, 31f, 7f, 33f, 5f, 24f, 3f, 18f, 5f, 10f, 5f, 0f)),
        ),
        arrayOf( // Pull: a drip leaning back, a splash of beads, a drip with a flung bead
            Shape(floatArrayOf(-9f, 0f, -9f, 12f, -2f, 22f, 9f, 23f, 15f, 22f, 11f, 10f, 9f, 0f)),
            Shape(floatArrayOf(-9f, 0f, -9f, 11f, 9f, 11f, 9f, 0f), blobs = floatArrayOf(14f, 15f, 3f, 3f, 20f, 8f, 2f, 2f, 9f, 22f, 2.2f, 2.2f)),
            Shape(floatArrayOf(-8f, 0f, -10f, 10f, -14f, 18f, -8f, 22f, -2f, 25f, 6f, 12f, 8f, 0f), blobs = floatArrayOf(-15f, 27f, 2.5f, 2.5f)),
        ),
    )
    /** Sky drips are drawn shorter (Dec 5: so they stay clear of the chord name). */
    private const val SKY_SHORT = .62f

    /** The design unit for a row of keys this tall and this wide (px): drips reach under half the key. */
    fun unitFor(rowH: Float, keyW: Float): Float = minOf(rowH / 82f, keyW / 34f).coerceAtLeast(.5f)

    /**
     * Draws one run along the top of a row of keys at y = top. sway is the phase (radians) for keys that sound; name
     * records how many drips it drew (also returned). Keys with no family carry the band on in the last colour.
     * MM-P153 (Dec 19, Tyler: "there's two layers of drips there"): with [one], each key gets a single drip, and its stretch
     * of the band is that one colour too (the chord's first family: Home, then Moody, then Pull), so a key's slime reads
     * as one layer instead of two or three coloured layers side by side.
     */
    fun DrawScope.slimeRun(cells: List<Cell>, top: Float, u: Float, seed: Int = 7, sway: Float = 0f, name: String? = null, one: Boolean = false): Int {
        if (!UiFlags.s2Slime) return 0
        if (cells.none { it.mask != 0 }) { if (name != null) drawn[name] = 0; return 0 }
        val x0 = cells.first().left; val x1 = cells.last().right
        if (x1 - x0 < 4f) return 0
        val bandB = top + 10f * u
        // the band's colour: each family's slice of each key, hard edges between them, as poured
        val stops = ArrayList<Pair<Float, Color>>()
        for (c in cells) {
            val fams = FAMS.filter { c.mask and it != 0 }.let { if (one) it.take(1) else it }
            for ((j, f) in fams.withIndex()) {
                val a = c.left + (c.right - c.left) * j / fams.size; val b = c.left + (c.right - c.left) * (j + 1) / fams.size
                val col = colorOf(f)
                stops.add(((a - x0) / (x1 - x0)).coerceIn(0f, 1f) to col); stops.add(((b - x0) / (x1 - x0)).coerceIn(0f, 1f) to col)
            }
        }
        if (stops.size == 1) stops.add(1f to stops[0].second)
        val brush = Brush.horizontalGradient(*stops.toTypedArray(), startX = x0, endX = x1)
        // the band: a flat even top and a rounded, gently wavy underside (no flat bottom anywhere)
        val rnd = Rnd(seed + 101)
        val band = Path().apply {
            moveTo(x0, top); lineTo(x1, top); lineTo(x1, bandB)
            var x = x1
            val step = 9f * u
            while (x > x0) {
                val nx = maxOf(x0, x - step)
                quadraticBezierTo((x + nx) / 2, bandB + 3f * u + rnd.next() * 3f * u, nx, bandB + rnd.next() * 2f * u)
                x = nx
            }
            close()
        }
        drawPath(band, brush)
        val drips = plan(cells, seed, one)
        for (d in drips) {
            val sh = SHAPES[FAMS.indexOf(d.fam)][d.shape]
            val k = u * d.k
            val sy = if (d.fam == Theory.FAM_MOODY) SKY_SHORT else 1f
            val y = bandB - 2f * u
            val col = colorOf(d.fam)
            val sounding = cells.getOrNull(d.cell)?.sounding == true
            val ang = if (sounding) (kotlin.math.sin(sway + d.x * .05f) * 7f) else 0f
            rotate(ang, pivot = Offset(d.x, y)) {
                val p = Path()
                val a = sh.path
                p.moveTo(d.x + a[0] * k, y + a[1] * k * sy)
                var i = 2
                while (i + 5 < a.size) { p.cubicTo(d.x + a[i] * k, y + a[i + 1] * k * sy, d.x + a[i + 2] * k, y + a[i + 3] * k * sy, d.x + a[i + 4] * k, y + a[i + 5] * k * sy); i += 6 }
                p.close()
                drawPath(p, col)
                var b = 0
                while (b + 3 < sh.blobs.size) {
                    val rx = sh.blobs[b + 2] * k; val ry = sh.blobs[b + 3] * k * sy
                    drawOval(col, topLeft = Offset(d.x + sh.blobs[b] * k - rx, y + sh.blobs[b + 1] * k * sy - ry), size = Size(rx * 2, ry * 2))
                    b += 4
                }
                sh.shine?.let { s -> val r = s[2] * k; drawOval(Color.White.copy(alpha = .45f), topLeft = Offset(d.x + s[0] * k - r, y + s[1] * k * sy - r * 1.4f), size = Size(r * 2, r * 2.8f)) }
            }
        }
        // a wet highlight along the top of the band
        drawRect(Color.White.copy(alpha = .25f), topLeft = Offset(x0, top + 2f * u * .5f), size = Size(x1 - x0, 1.5f * u))
        if (name != null) drawn[name] = drips.size
        return drips.size
    }

    /** How deep the band is for a unit (keep the key's own words below it). */
    fun bandDepth(u: Float): Float = 13f * u
}

/** MM-P17: the sway phase for slime while something sounds (still otherwise). Read it inside the draw, not in composition. */
@Composable
fun slimeSway(active: Boolean): State<Float> {
    if (!active || !UiFlags.s2Slime) return remember { mutableFloatStateOf(0f) }
    val tr = rememberInfiniteTransition(label = "slime")
    return tr.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "sway")
}

/** MM-P17: one legend entry for the key panel: the family's colour as a band with its three shapes. */
@Composable
fun SlimeSwatch(fam: Int, modifier: Modifier = Modifier) {
    Canvas(modifier.size(46.dp, 20.dp)) {
        val u = size.height / 30f
        val third = size.width / 3
        val cells = List(3) { Slime.Cell(it * third, (it + 1) * third, fam) }
        with(Slime) { slimeRun(cells, 0f, u, seed = 3 + fam) }
    }
}
