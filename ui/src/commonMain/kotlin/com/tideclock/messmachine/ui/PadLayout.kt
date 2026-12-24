package com.tideclock.messmachine.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.PadFill
import com.tideclock.messmachine.engine.Project

/*
 * Dec 23 layout cards: how big the pads are when they grow into the free room (MM-P203), the one name size for all 16
 * pads (MM-P216), and which ink a pad's name wears (MM-P230).
 */

/** MM-P203: the grid's width, each pad's height, and the room left over above the grid (all app dp). */
class PadFillSize(val gridW: Float, val padH: Float, val spare: Float)

/**
 * MM-P203 (Dec 23, Tyler's go, as a setting): with Pad size Medium and nothing open under a row (no Padiano or FannyPack
 * in this bank, no FX panel, no Beatbox card, no 16 Levels), the pads take the full width (on a screen 560 dp or wider:
 * up to 88% of it and 640 real dp, so the middle columns stay in reach) and grow taller into the free height, up to 1.4
 * times their width. They never grow past the room between the bank row and the Face/Beatbox row, so Face and Beatbox
 * stay on screen (Tyler's worry: pads so big that what sits under them goes out of reach). Null means today's Medium
 * (square, shrinking to fit what is open): the setting is off, something is open under a row, or a pad would come out
 * under the 64 real dp floor. [maxW] and [maxH] are the Play page's size; [bankH] and [faceH] the two rows, measured.
 */
fun padFillSize(state: AppState, maxW: Float, maxH: Float, bankH: Float, faceH: Float, packs: Int): PadFillSize? {
    if (!state.padFill.on || state.padSize != "medium") return null
    if (packs > 0 || state.showFx || state.vocal.beatCard || state.levelsPad >= 0 || state.keysMode || state.stepMode) return null
    // ScrollPane: 12 dp at the start, 26 at the end; 12 at the top and 36 at the bottom
    val contentW = maxW - 38f
    val gridW = if (maxW >= 560f) minOf(contentW, maxW * PadFill.WIDE_SHARE, PadFill.WIDE_MAX.rdp.value) else minOf(contentW, 560f.rdp.value)
    val padW = (gridW - 30f) / 4f
    val avail = maxH - 48f - bankH - faceH - 30f
    val row = avail / 4f
    if (row < Floor.PAD.rdp.value || padW < Floor.PAD.rdp.value) return null
    // whole half dp, so four rows and their gaps never come out a hair taller than the room
    val padH = kotlin.math.floor(minOf(padW * PadFill.TALL, row) * 2f) / 2f
    return PadFillSize(gridW, padH, (avail - padH * 4f).coerceAtLeast(0f))
}

/** MM-P216: the smallest a pad's name may be (MM-P230: 9 sp, the floor at every width). */
const val PAD_NAME_MIN = 9f

/**
 * MM-P216 (Dec 23, Tyler's go): one name size for all 16 pads on screen: the largest (up to 15 sp) at which every
 * name fits its pad in up to three lines without a word breaking in the middle, never under 9 sp. [padW] and [padH] are
 * one pad's size in app dp.
 */
@Composable
fun padNameSize(state: AppState, padW: Float, padH: Float): Float {
    val tm = rememberTextMeasurer()
    val face = Archivo
    val names = (0 until Project.BANK).mapNotNull { d ->
        val k = state.project.kit.getOrElse(state.bank * Project.BANK + d) { "" }
        if (k.isEmpty()) null else state.shortOf(k).uppercase()
    }
    val dens = androidx.compose.ui.platform.LocalDensity.current
    return remember(names, padW, padH, dens.density, dens.fontScale) {
        // inside the pad's 8 dp padding; the number and type icon take the top 22 dp
        val roomW = padW - 16f
        val roomH = padH - 16f - 22f
        val cap = (roomW / 6f).coerceIn(11.5f, 15f)
        // a name with a word too wide for the pad even at the floor does not drag the other fifteen down with it
        val fitting = names.filter { n -> wordsFit(tm, n, PAD_NAME_MIN, face, roomW, dens) }
        var sz = cap
        while (sz > PAD_NAME_MIN) {
            val ok = fitting.all { n -> nameFits(tm, n, sz, face, roomW, roomH, dens) }
            if (ok) break
            sz -= .5f
        }
        sz.coerceAtLeast(PAD_NAME_MIN)
    }
}

/** Every piece of [text] between spaces and hyphens fits one line [roomW] wide at [sz]. */
private fun wordsFit(tm: androidx.compose.ui.text.TextMeasurer, text: String, sz: Float, face: androidx.compose.ui.text.font.FontFamily, roomW: Float, dens: androidx.compose.ui.unit.Density): Boolean {
    val style = TextStyle(fontFamily = face, fontWeight = FontWeight.Black, fontSize = sz.sp, lineHeight = (sz * 1.15f).sp)
    val wPx = with(dens) { androidx.compose.ui.unit.Dp(roomW).roundToPx() }.coerceAtLeast(1)
    return text.split(" ", "-").all { w -> w.isEmpty() || tm.measure(w, style, maxLines = 1, softWrap = false).size.width <= wPx }
}

private fun nameFits(tm: androidx.compose.ui.text.TextMeasurer, text: String, sz: Float, face: androidx.compose.ui.text.font.FontFamily, roomW: Float, roomH: Float,
                     dens: androidx.compose.ui.unit.Density): Boolean {
    val style = TextStyle(fontFamily = face, fontWeight = FontWeight.Black, fontSize = sz.sp, lineHeight = (sz * 1.15f).sp)
    val wPx = with(dens) { androidx.compose.ui.unit.Dp(roomW).roundToPx() }.coerceAtLeast(1)
    // a word wider than the pad would break in the middle
    // a line may break after a hyphen ("NETHER-ETHER-EAL"), so the pieces between spaces and hyphens must fit
    for (w in text.split(" ", "-")) if (w.isNotEmpty() && tm.measure(w, style, maxLines = 1, softWrap = false).size.width > wPx) return false
    val r = tm.measure(text, style, constraints = Constraints(maxWidth = wPx))
    if (r.lineCount > 3) return false
    return with(dens) { r.size.height.toDp().value } <= roomH + 1f
}

/** WCAG contrast between two colours (1 to 21). */
fun contrast(a: Color, b: Color): Float {
    val la = a.luminance(); val lb = b.luminance()
    return (maxOf(la, lb) + .05f) / (minOf(la, lb) + .05f)
}

/** The dark ink pad names wear on light pads. */
val PAD_INK = Color(0xFF1A1613)

/** MM-P230: a pad name's colour and how dark a shade goes under it (0 = none). */
class NameInk(val color: Color, val shade: Float)

/**
 * MM-P230 (Dec 23): pad names read at 4.5:1 or better. Cream when it reads on what the pad shows under the name; ink
 * when ink reads (the light pads); when neither does, cream over a shade that darkens the pad's lower part just
 * enough, like sediment at the bottom of the jar. Measured again at the name's own spot (the lower left, where the
 * glow is faint), cream reads 5.6:1 or better on every Specimen starter pad, so there no shade is drawn. [fill] is the
 * pad's colour, [skinPad] the skin's pad style. The
 * Classic jar keeps its own ink rule, and Stage's names sit on black.
 */
fun padNameInk(fill: Color, skinPad: String): NameInk {
    if (skinPad == "jar") return NameInk(ink(fill), 0f)
    if (skinPad == "band") return NameInk(C.Cream, 0f)
    // what shows under the name: Specimen's dark glass with the sound's glow coming up through it, or the plain
    // gradient's lower half
    // (Specimen: measured at the name's spot in the build's screenshot, olive came out about (93, 84, 37): the glow is
    // faint down there, so about a third of the colour comes through)
    val under = if (skinPad == "glass") lerp(lerp(fill, C.Ink, .78f), fill, .38f) else lerp(fill, C.Ink, .12f)
    if (contrast(C.Cream, under) >= 4.5f) return NameInk(C.Cream, 0f)
    if (contrast(PAD_INK, under) >= 4.5f) return NameInk(PAD_INK, 0f)
    var a = .05f
    while (a < .6f && contrast(C.Cream, lerp(under, Color.Black, a)) < 4.6f) a += .05f
    return NameInk(C.Cream, a)
}

/**
 * MM-P216 (Dec 23): the key in music shorthand, so the readout never cuts it: "Cm", "C", "C dor", "Cm pent".
 */
fun keyShort(root: Int, scale: String): String {
    val r = com.tideclock.messmachine.engine.Theory.NN.getOrElse(root) { "C" }
    return when (scale) {
        "Major" -> r
        "Minor" -> r + "m"
        "Harmonic minor" -> "${r}m harm"
        "Dorian" -> "$r dor"
        "Phrygian" -> "$r phr"
        "Mixolydian" -> "$r mix"
        "Major pentatonic" -> "$r pent"
        "Minor pentatonic" -> "${r}m pent"
        "Blues" -> "$r blues"
        "Chromatic" -> "$r chrom"
        else -> "$r " + scale.lowercase().take(4)
    }
}

/**
 * MM-P216: the chord set for the line under the key, in the longest form that fits [roomPx] at [style]: the whole name,
 * its first word, or its first letters. Never ends in "...".
 */
fun chordLine(mode: String, roomPx: Int, measure: (String) -> Int): String {
    if (mode == "off") return ""
    val full = chordName(mode).uppercase()
    if (measure(full) <= roomPx) return full
    val first = full.split(" ").first()
    if (measure(first) <= roomPx) return first
    val initials = full.split(" ").filter { it.isNotEmpty() }.joinToString("") { it.take(1) }
    return if (measure(initials) <= roomPx) initials else initials.take(2)
}
