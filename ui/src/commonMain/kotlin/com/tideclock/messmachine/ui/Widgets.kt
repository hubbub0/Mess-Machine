package com.tideclock.messmachine.ui

import androidx.compose.ui.semantics.stateDescription
import kotlin.jvm.JvmField

import com.tideclock.messmachine.ui.res.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.composed
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Set by the test suite so screens skip their endless timers. */
object UiFlags {
    @JvmField var testing = false
    /** MM-P84 (Dec 16): in tests, every key drawn without an icon, by tag (numbers as #), for the icon check. */
    @JvmField val noIcon: MutableSet<String> = LinkedHashSet()
    /** MM-P209 (Dec 23): every key nothing names a family for (it falls back to Tools), by tag (numbers as #). */
    @JvmField val noFamily: MutableSet<String> = LinkedHashSet()
    /**
     * Nov 29, the web build: the app's tick runs on a timer this many ms apart instead of every frame (0, the phones).
     * Waiting for every frame keeps a browser redrawing nonstop even when nothing moves, and on the web the screen
     * shares its thread with the sound's relay; on a timer, the screen redraws only when something changes.
     */
    @JvmField var tickMs = 0
    /**
     * Dec 8 (night bisect): stage 2's four parts, each with its own switch, to find which one took the phone test's
     * emulator down (runs 293 and 297). Swipe wash (MM-P16), chord slime (MM-P17), keys by shape (MM-P27), colour
     * families (MM-P15: the key resolver and the picked outline).
     */
    @JvmField var s2Wash = true
    @JvmField var s2Slime = true
    @JvmField var s2Shape = true
    @JvmField var s2Colors = true
}

/**
 * Colour skins (build 5 of the overhaul). A skin is only colour, grit and shadow; the Look (Classic words or the Pro
 * icon tiles) is the button skin and stays separate, so any skin works with any Look.
 */
class Skin(
    val id: String, val name: String,
    val ink: Long, val paper: Long, val card: Long, val card2: Long, val empty: Long, val cream: Long, val dim: Long,
    val pink: Long, val teal: Long, val yellow: Long, val riot: Long, val purple: Long, val lime: Long, val sky: Long, val orange: Long,
    /** how strong the grit is over the background (1 = Classic) */
    val grit: Float = 1f,
    /** sticker shadows: null keeps each sticker's own colour, otherwise this one (Stage turns them off with alpha 0) */
    val shadow: Long? = null,
    /** how a loaded pad is painted: "jar" (Classic), "glass" (Specimen, a glow), "band" (Stage, black with a colour band) */
    val pad: String = "jar",
    /** a light skin: dark words on paper, and dark icons in the phone's status bar */
    val light: Boolean = false,
)

object Skins {
    val classic = Skin("classic", "Classic", 0xFF18161A, 0xFF141215, 0xFF1E1B21, 0xFF2E2833, 0xFF3A3440, 0xFFFFF4E2, 0xFFBDB2BD,
        0xFFFF4FA3, 0xFF00BEB4, 0xFFFFD23F, 0xFFFF4A2E, 0xFFC4A1FF, 0xFFB6FF3B, 0xFF7FD1FF, 0xFFFF7A1A)
    /** Specimen: a lab notebook at night. Green black glass, bone white, colours with the shine taken off */
    val specimen = Skin("specimen", "Specimen", 0xFF151D1A, 0xFF0E0F0C, 0xFF1A2320, 0xFF24302B, 0xFF3A4440, 0xFFE6DFCB, 0xFFA39D8C,
        0xFFE0409A, 0xFF2FB8A6, 0xFFD9B54A, 0xFFC4552B, 0xFFB79CFF, 0xFFB7E23A, 0xFF6FB8D9, 0xFFD9772E, grit = 1.8f, shadow = 0xCC000000, pad = "glass")
    /** Stage: for dark rooms. Pure black, white text, loud colours, no grit and no shadows */
    val stage = Skin("stage", "Stage", 0xFF0D0D0D, 0xFF000000, 0xFF000000, 0xFF1A1A1A, 0xFF4A4A4A, 0xFFFFFFFF, 0xFFC8C8C8,
        0xFFFF2FA0, 0xFF00E5FF, 0xFFFFE600, 0xFFFF6A00, 0xFFB48CFF, 0xFFA6FF00, 0xFF5AC8FF, 0xFFFF8A00, grit = 0f, shadow = 0x00000000, pad = "band")
    // Dec 7 (stage 1, Tyler's Dec 5 cut): Classic, Specimen and Stage stay; Felt and Paper and Rust are gone. Specimen is
    // the default, and a saved skin that is gone (or unknown) comes back as Specimen
    val all = listOf(classic, specimen, stage)
    fun byId(id: String?) = all.firstOrNull { it.id == id } ?: specimen
}


/** MM-P15: a key's family hue by its words (Swap sound is Source, like Sample); null keeps a plain switch dark. */
fun capTint(label: String): Color? {
    val w = label.replace(Regex("[^A-Za-z ]"), " ").trim().replace(Regex("\\s+"), " ")
    if (w.startsWith("Swap sound", true)) return Family.Source.color
    return familyOf(w)?.color
}

/** Bakelite and worn metal, for the panel Look. */
object Hw {
    val Bake = Color(0xFF2B211C); val BakeTop = Color(0xFF3E3129); val BakeLow = Color(0xFF17110E)
    val Metal = Color(0xFF8E877D); val MetalHi = Color(0xFFC9C0B2); val MetalLow = Color(0xFF4E4943)
    val Engrave = Color(0xFFE6D8BC); val Brass = Color(0xFFC9A04A); val Oxblood = Color(0xFFA8321F)
    val Plate = Color(0xFF24211F); val PlateTop = Color(0xFF34302C)
    val Amber = Color(0xFFFFB347); val Glass = Color(0xFF10140F)
}

/** A readout window for the panel Look: dark glass sunk into a metal bezel, with a faint scanline glow. */
fun Modifier.lcd(lit: Boolean = false): Modifier = this.drawBehind {
    val r = CornerRadius(5.dp.toPx()); val bez = 2.5.dp.toPx()
    drawRoundRect(Brush.verticalGradient(listOf(Hw.MetalLow, Hw.Metal, Hw.MetalHi)), cornerRadius = r)
    drawRoundRect(if (lit) Color(0xFF1C2416) else Hw.Glass, topLeft = Offset(bez, bez), size = Size(size.width - bez * 2, size.height - bez * 2), cornerRadius = CornerRadius(3.dp.toPx()))
    var y = bez + 1f
    while (y < size.height - bez) { drawLine(Hw.Amber.copy(alpha = .035f), Offset(bez, y), Offset(size.width - bez, y), 1f); y += 3f }
    drawLine(Color.White.copy(alpha = .10f), Offset(bez + 2f, bez + 1.5f), Offset(size.width - bez - 2f, bez + 1.5f), 1.5f)
}

/**
 * A bakelite key in a worn metal bezel. Nov 21 video: the lamp sits in the metal lip under the cap, not on the cap, so
 * the word and icon stay centred; keys that only do something (no on or off) have no lamp at all.
 */
fun Modifier.bakelite(on: Boolean, lamp: Color, pressed: Boolean, danger: Boolean = false, brass: Boolean = false, lamped: Boolean = true, tint: Color? = null, fill: Boolean = false,
                      /** Fix list E6: the key's own seed (its tag), so its wobble and drip are the same at every width; 0 = by size. */
                      deco: Int = 0,
                      /** Fix list E6: a drip may hang off this key (no lamp, no up or down mark, not a dock key); off unless asked. */
                      drip: Boolean = false,
                      /** Fix list E6: stitches along the cap's top (off where an up mark sits: a bar on top means swipe up). */
                      stitches: Boolean = true,
                      /** Fix list E7: a tiny screw head in the cap's top right says "hold me for settings" (MM-P210's door). */
                      doorMark: Boolean = false,
                      /** MM-DS1 (Dec 28): the key's family as a stripe of colour down the cap's left edge (a dark cap, not a filled one). */
                      stripe: Color? = null): Modifier = this.drawWithCache {
    // Nov 21 (lag): the brushes and scuffs are worked out once per size and state, not on every redraw of every key
    val r = CornerRadius(7.dp.toPx())
    val bez = 2.5.dp.toPx()
    val lip = UiLook.lip.toPx()
    val rim = Brush.verticalGradient(when { danger -> listOf(Color(0xFFC4573F), Hw.Oxblood, Color(0xFF5A1A10)); brass -> listOf(Color(0xFFE8C877), Hw.Brass, Color(0xFF6E5420)); else -> listOf(Hw.MetalHi, Hw.Metal, Hw.MetalLow) })
    // Nov 21: keys that open a thing wear their tile's colour in the bakelite (the 16-bit tiles Tyler liked); switches stay dark
    fun t(c: Color, k: Float) = if (tint == null) c else lerp(c, tint, k)
    // Nov 22 (Tyler: "why didn't you keep the colors behind all the buttons, those colors are sick"): a key with an icon
    // is filled with its tile's colour, as on the icon boards, lighter at the top and darker at the lower rim
    val cap = if (fill && tint != null) Brush.verticalGradient(if (pressed) listOf(lerp(tint, Color.Black, .35f), lerp(tint, Color.Black, .2f))
        else listOf(lerp(tint, Color.White, .18f), tint, lerp(tint, Color.Black, .32f)))
        else Brush.verticalGradient(if (pressed) listOf(t(Hw.BakeLow, .35f), t(Hw.Bake, .45f)) else listOf(t(Hw.BakeTop, .6f), t(Hw.Bake, .5f), t(Hw.BakeLow, .4f)))
    val capR = CornerRadius(5.dp.toPx())
    val capH = size.height - bez - lip
    var seed = (size.width * 31 + size.height).toInt() * 1103515245 + 12345
    fun next(): Float { seed = seed * 1103515245 + 12345; return ((seed ushr 8) and 0xFFFF) / 65535f }
    val scuffs = List(3) { val x = bez + next() * (size.width - bez * 2 - 8f); val y = bez + next() * (capH - 4f).coerceAtLeast(1f); floatArrayOf(x, y, x + 4f + next() * 14f, y + next() * 3f, .05f + next() * .05f) }
    val lr = 2.6.dp.toPx(); val lc = Offset(size.width / 2, size.height - lip / 2 - .5.dp.toPx())
    val glow = Brush.radialGradient(listOf(lamp.copy(alpha = .6f), Color.Transparent), center = lc, radius = lr * 5f)
    // MM-P209 (Dec 23, Tyler: "the buttons feel a little bit out of place ... give them the character of Mess Machine"):
    // a hard sticker shadow down and to the right (the skin's sticker shadow), and the key's own little creature detail,
    // all worked out here once per size and state, so an idle key never redraws
    val shadowOff = Offset(1.5.dp.toPx(), 2.5.dp.toPx())
    val shadowCol = C.skin.shadow?.let { Color(it) }?.takeIf { it.alpha > 0f }?.copy(alpha = .8f) ?: Color.Black.copy(alpha = .6f)
    val keySeed = if (deco != 0) deco else (size.width * 7 + size.height * 13).toInt()
    val pen = 1.3.dp.toPx()
    // the ink: a shaky pen line round the bezel, and a fainter second stroke a hair off, as the pen went round twice
    val ink = keyInkPath(size, r.x, .55.dp.toPx(), keySeed)
    val ink2 = keyInkPath(size, r.x, .8.dp.toPx(), keySeed + 77)
    val capTop = bez; val capBot = bez + capH
    // Danger: a row of small teeth biting up from the cap's lower edge (the key that takes something away bites)
    val teeth = if (danger) Path().apply {
        val n = ((size.width - bez * 2 - 8.dp.toPx()) / 7.dp.toPx()).toInt().coerceIn(3, 9)
        val tw = (size.width - bez * 2 - 8.dp.toPx()) / n; val th = minOf(5.dp.toPx(), capH * .22f); val x0 = bez + 4.dp.toPx()
        for (i in 0 until n) { moveTo(x0 + i * tw, capBot); lineTo(x0 + i * tw + tw / 2f, capBot - th - penWob(keySeed + i, .6.dp.toPx())); lineTo(x0 + (i + 1) * tw, capBot); close() }
    } else null
    // a filled action key: one slow drip of its own colour hanging off the cap over the lip, on about half the keys.
    // Fix list E6 (Dec 23 review): never on a key with a lamp or an up or down mark, never on the dock, and always in the
    // cap's left third, so it can never sit on the lamp bead or read as a swipe mark
    val drip = if (drip && fill && tint != null && !danger && !pressed && !lamped && (keySeed ushr 3) % 2 == 0) Path().apply {
        val dx = bez + 9.dp.toPx() + ((keySeed ushr 5) and 0xFF) / 255f * ((size.width - bez * 2) / 3f - 12.dp.toPx()).coerceAtLeast(0f)
        val dw = 3.2.dp.toPx(); val dl = (lip * .9f + 2.dp.toPx())
        moveTo(dx - dw, capBot - 1f)
        cubicTo(dx - dw * .6f, capBot + dl * .5f, dx - dw * .9f, capBot + dl, dx, capBot + dl)
        cubicTo(dx + dw * .9f, capBot + dl, dx + dw * .6f, capBot + dl * .5f, dx + dw, capBot - 1f)
        close()
    } else null
    val dripCol = if (tint != null) lerp(tint, Color.Black, .18f) else Color.Transparent
    // a switch: a line of stitches along the top of its cap, the lamp's cloth label sewn on
    val stitchY = capTop + 3.dp.toPx()
    val stitchFx = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
    // the main key (brass): two screws holding the cap down
    val screwR = 2.2.dp.toPx()
    onDrawBehind {
        // the sticker shadow under the key, gone while pressed
        if (!pressed) drawRoundRect(shadowCol, topLeft = shadowOff, size = size, cornerRadius = r)
        // the bezel: worn metal, brighter on the top edge, brass for the main key, oxblood for danger
        drawRoundRect(rim, cornerRadius = r)
        // the cap: bakelite, a soft dome of light from above, darker when pushed in; the lip below it stays metal
        drawRoundRect(cap, topLeft = Offset(bez, bez), size = Size(size.width - bez * 2, capH), cornerRadius = capR)
        // MM-DS1: the family stripe, enamel set into the cap's left edge
        if (stripe != null && capH > 12.dp.toPx()) {
            // (build 460: at 3.2 dp in and 2.6 dp wide it reached 7 dp, over the first letter of a tight key, whose words start at 4 dp.
            // Now it ends at 5.8 dp and a tight key's words start at 7: Btn's padding below)
            val sx = bez + 2.2.dp.toPx(); val y0 = capTop + 5.dp.toPx(); val y1 = capBot - 5.dp.toPx()
            drawLine(Color.Black.copy(alpha = .5f), Offset(sx + 1f, y0 + 1f), Offset(sx + 1f, y1 + 1f), 2.8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(if (pressed) lerp(stripe, Color.Black, .25f) else stripe, Offset(sx, y0), Offset(sx, y1), 2.2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Color.White.copy(alpha = .35f), Offset(sx - .6.dp.toPx(), y0 + 1.dp.toPx()), Offset(sx - .6.dp.toPx(), y0 + (y1 - y0) * .35f), .8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
        // wear: a few pale scuffs on the cap, the same on every redraw for a given size
        for (sc in scuffs) drawLine(Color.White.copy(alpha = sc[4]), Offset(sc[0], sc[1]), Offset(sc[2], sc[3]), strokeWidth = 1f)
        if (stitches && lamped && size.width > 40.dp.toPx()) drawLine(Color.White.copy(alpha = if (fill) .32f else .16f), Offset(bez + 7.dp.toPx(), stitchY), Offset(size.width - bez - 7.dp.toPx(), stitchY), strokeWidth = 1.dp.toPx(), pathEffect = stitchFx)
        if (teeth != null) { drawPath(teeth, PenPaper); drawPath(teeth, PenInk, style = Stroke(pen * .8f, join = androidx.compose.ui.graphics.StrokeJoin.Round)) }
        if (brass) for (sx in listOf(bez + 5.dp.toPx(), size.width - bez - 5.dp.toPx())) {
            val c = Offset(sx, capTop + 5.dp.toPx())
            drawCircle(Hw.MetalLow, screwR * 1.15f, c); drawCircle(Hw.MetalHi, screwR, c)
            drawLine(PenInk, Offset(c.x - screwR * .7f, c.y + screwR * .3f), Offset(c.x + screwR * .7f, c.y - screwR * .3f), 1.2f)
        }
        // Fix list E7: the door's screw head, small and quiet (the swipe marks' rest strength), in the cap's top right
        if (doorMark && !brass) {
            val c = Offset(size.width - bez - 5.dp.toPx(), capTop + 5.dp.toPx()); val sr = screwR * .8f
            drawCircle(Color.Black.copy(alpha = .5f * SwipeMarks.REST * 2f), sr * 1.25f, c)
            drawCircle(Hw.MetalHi.copy(alpha = SwipeMarks.REST * 1.6f), sr, c)
            drawLine(PenInk.copy(alpha = .8f), Offset(c.x - sr * .7f, c.y + sr * .3f), Offset(c.x + sr * .7f, c.y - sr * .3f), 1.1f)
        }
        // the pen line round it all, then the drip over the line, as if it ran after the ink dried
        drawPath(ink2, PenInk.copy(alpha = .35f), style = Stroke(pen * .7f))
        drawPath(ink, PenInk, style = Stroke(pen, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        if (drip != null) {
            drawPath(drip, dripCol); drawPath(drip, PenInk, style = Stroke(pen * .7f))
            val b = drip.getBounds(); drawCircle(Color.White.copy(alpha = .35f), 1.dp.toPx(), Offset(b.center.x - 1.dp.toPx(), b.bottom - 3.dp.toPx()))
        }
        // the lamp: a small glass bead set in the lip, centred under the cap, that glows when on
        if (lamped) {
            if (on) drawCircle(glow, radius = lr * 5f, center = lc)
            drawCircle(Color.Black.copy(alpha = .5f), radius = lr * 1.35f, center = lc)
            drawCircle(if (on) lamp else Color(0xFF0E0B09), radius = lr, center = lc)
            drawCircle(Color.White.copy(alpha = if (on) .55f else .18f), radius = lr * .35f, center = Offset(lc.x - lr * .3f, lc.y - lr * .35f))
        }
    }
}

/** MM-P209: a shaky pen line round a key (a rounded box), steady for a given size and seed so it never shimmers. */
internal fun keyInkPath(size: Size, corner: Float, amt: Float, seed: Int): Path {
    val w = size.width; val h = size.height; val c = corner.coerceAtMost(minOf(w, h) / 2f); val i = .6f
    val pts = ArrayList<Offset>()
    fun edge(x0: Float, y0: Float, x1: Float, y1: Float) {
        val len = kotlin.math.hypot(x1 - x0, y1 - y0); val n = (len / 14f).toInt().coerceAtLeast(1)
        for (k in 0 until n) { val u = k / n.toFloat(); pts.add(Offset(x0 + (x1 - x0) * u, y0 + (y1 - y0) * u)) }
    }
    fun corner(cx: Float, cy: Float, a0: Float) { for (k in 0..3) { val a = (a0 + k * 30f) * (kotlin.math.PI.toFloat() / 180f); pts.add(Offset(cx + kotlin.math.cos(a) * (c - i), cy + kotlin.math.sin(a) * (c - i))) } }
    edge(c, i, w - c, i); corner(w - c, c, -90f)
    edge(w - i, c, w - i, h - c); corner(w - c, h - c, 0f)
    edge(w - c, h - i, c, h - i); corner(c, h - c, 90f)
    edge(i, h - c, i, c); corner(c, c, 180f)
    return shakyPath(pts, amt, seed)
}

/**
 * The close control: a cross-head screw in the corner of the panel. Tap it and the screw turns out a quarter, and
 * the panel comes off. An X with a reason to be there.
 */
@Composable
fun CloseScrew(onClick: () -> Unit, tag: String, modifier: Modifier = Modifier, label: String = "Close", small: Boolean = false) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val turn by androidx.compose.animation.core.animateFloatAsState(if (pressed) 90f else 0f, androidx.compose.animation.core.tween(160), label = "screw")
    Box(
        // MM-P50 (Dec 9, Tyler: "very small... in different positions in different places"): one size everywhere, about a
        // fingertip, in real dp at any view size; [small] is kept for old callers but no longer shrinks it
        modifier.size((48f / UiLook.scale.coerceIn(.5f, 1.5f)).dp)
            .clickable(src, indication = null, enabled = true, onClickLabel = label) { onClick() }
            .tagged(tag)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size((32f / UiLook.scale.coerceIn(.5f, 1.5f)).dp)) {
            val c = center; val rad = size.minDimension / 2
            drawCircle(Color.Black.copy(alpha = .5f), rad, Offset(c.x + 1.5f, c.y + 2.5f))
            drawCircle(Brush.radialGradient(listOf(Hw.MetalHi, Hw.Metal, Hw.MetalLow), center = Offset(c.x - rad * .35f, c.y - rad * .4f), radius = rad * 1.6f), rad, c)
            drawCircle(Hw.MetalLow, rad, c, style = Stroke(1.5f))
            // the cross slot, set at 45 degrees so it reads as an X, turning as you press
            val a = (45f + turn).toDouble() * (kotlin.math.PI / 180.0); val len = rad * .62f; val w = rad * .26f
            for (k in 0..1) {
                val ang = a + k * kotlin.math.PI / 2
                val dx = (kotlin.math.cos(ang) * len).toFloat(); val dy = (kotlin.math.sin(ang) * len).toFloat()
                drawLine(Color(0xFF1A1613), Offset(c.x - dx, c.y - dy), Offset(c.x + dx, c.y + dy), strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Color.White.copy(alpha = .25f), Offset(c.x - dx + 1f, c.y - dy + 1.5f), Offset(c.x + dx + 1f, c.y + dy + 1.5f), strokeWidth = 1f)
            }
        }
    }
}

/** The colours of the chosen skin. Every screen reads these, so a new skin changes the whole app at once. */
object C {
    var skin by mutableStateOf(Skins.specimen)
    val Ink get() = Color(skin.ink)
    val Paper get() = Color(skin.paper)
    val Card get() = Color(skin.card)
    val Card2 get() = Color(skin.card2)
    val Empty get() = Color(skin.empty)
    val Cream get() = Color(skin.cream)
    val Dim get() = Color(skin.dim)
    val Pink get() = Color(skin.pink)
    val Teal get() = Color(skin.teal)
    val Yellow get() = Color(skin.yellow)
    val Riot get() = Color(skin.riot)
    val Purple get() = Color(skin.purple)
    val Lime get() = Color(skin.lime)
    val Black = Color(0xFF000000)
    /** The deepest panels (the BPM box, fader wells, lane strips): black on the dark skins, a darker paper on a light one */
    val Well get() = if (skin.light) Color(0xFFCFC5AE) else Black
    val Letters get() = listOf(Pink, Teal, Yellow, Purple, Color(skin.sky), Color(skin.orange), Lime, Riot)
}

val Archivo @Composable get() = FontFamily(
    org.jetbrains.compose.resources.Font(Res.font.archivo_medium, FontWeight.Medium),
    org.jetbrains.compose.resources.Font(Res.font.archivo_extrabold, FontWeight.ExtraBold),
    org.jetbrains.compose.resources.Font(Res.font.archivo_black, FontWeight.Black),
)
/** MM-P96 (Dec 16): no longer used on any screen (FontJobsTest keeps it that way); kept for old skins only. */
val Bungee @Composable get() = FontFamily(org.jetbrains.compose.resources.Font(Res.font.bungee))
val Mono @Composable get() = FontFamily(org.jetbrains.compose.resources.Font(Res.font.plexmono_400, FontWeight.Normal), org.jetbrains.compose.resources.Font(Res.font.plexmono_700, FontWeight.Bold))
/** The panel Look's type (Nov 21): worn rubber-stamp letters on the keys, a stencil for the tiny stamped words, an LCD face for readouts */
/** MM-P96: retired from labels; key words are Block now. */
val Worn @Composable get() = FontFamily(org.jetbrains.compose.resources.Font(Res.font.rubik_distressed))
val Stencil @Composable get() = FontFamily(org.jetbrains.compose.resources.Font(Res.font.black_ops_one))
/** Thick block letters for the word plates (Nov 22, from the icon review). */
val Block @Composable get() = FontFamily(org.jetbrains.compose.resources.Font(Res.font.archivo_black, FontWeight.Black))

/**
 * The word plate under a key (Nov 22, Tyler: "the same type of frame with letters in them"): a dark plate with a
 * brass rule, the word in thick block letters squashed to fill it.
 */
@Composable
fun PlateWord(word: String, on: Boolean, onColor: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.padding(top = 2.dp).drawBehind {
            val r = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
            drawRoundRect(Color(0xFF151311), cornerRadius = r)
            drawRoundRect(Hw.Brass.copy(alpha = if (on) 1f else .55f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }.padding(horizontal = 3.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        // MM-P216: inside a bar every plate uses the bar's one word size (BarWords.kt)
        val bw = LocalBarWord.current
        if (bw != null) androidx.compose.material3.Text(word.uppercase(), color = if (on) onColor else Color(0xFFE6D8BC), maxLines = 1, softWrap = false,
            style = androidx.compose.ui.text.TextStyle(fontFamily = Block, fontWeight = FontWeight.Black, fontSize = bw.sp.sp, lineHeight = (bw.sp * 1.25f).sp, letterSpacing = (-.02).em),
            modifier = Modifier.squashX(bw.squash))
        else T(word.uppercase(), size = (9.5f * UiLook.big).sp, color = if (on) onColor else Color(0xFFE6D8BC), lines = 1, spacing = (-.02).em, family = Block, weight = FontWeight.Black,
            modifier = Modifier.graphicsLayer(scaleX = .86f))
    }
}
val Lcd @Composable get() = FontFamily(org.jetbrains.compose.resources.Font(Res.font.share_tech_mono))

/** An aged enamel look for the inlaid icons: a little less colour, a little warmer, unless the key is lit. */
fun enamel(lit: Boolean): androidx.compose.ui.graphics.ColorFilter {
    val s = if (lit) 1.1f else .78f
    val lr = .2126f; val lg = .7152f; val lb = .0722f
    val m = floatArrayOf(
        lr * (1 - s) + s, lg * (1 - s), lb * (1 - s), 0f, if (lit) 10f else 6f,
        lr * (1 - s), lg * (1 - s) + s, lb * (1 - s), 0f, if (lit) 6f else 0f,
        lr * (1 - s), lg * (1 - s), lb * (1 - s) + s, 0f, if (lit) 0f else -12f,
        0f, 0f, 0f, 1f, 0f,
    )
    return androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(m))
}

/**
 * An icon from Tyler's drawings, inlaid in a key: drawn at a whole-number multiple of its 40 pixels so the pixel art
 * stays crisp (no uneven pixels), with a dark engraved shadow under it for depth.
 */
/**
 * The size an inlay icon really draws at: the nearest whole multiple of its 40 px art (a 26 dp icon on a 2.6x screen is
 * 68 px: 2x, 80 px, not 1x and half the size). Up to a fifth bigger than asked is fine (Nov 22: the art has a clear
 * margin). MM-P74 F1 (Dec 13): on a 1x screen (a desktop browser) the art can't go below 40 px, so it lands bigger than
 * asked; whoever lays out around an icon reads this instead of assuming the asked size.
 */
fun inlaySide(maxDp: androidx.compose.ui.unit.Dp, dens: androidx.compose.ui.unit.Density): androidx.compose.ui.unit.Dp {
    val px = with(dens) { maxDp.toPx() }
    var k = maxOf(1, kotlin.math.floor(px / 40f + .5f).toInt())  // Java's Math.round: halves go up
    if (k > 1 && 40f * k > px * 1.22f) k--
    return with(dens) { (40f * k).toDp() }
}

@Composable
fun InlayIcon(res: org.jetbrains.compose.resources.DrawableResource, maxDp: androidx.compose.ui.unit.Dp, lit: Boolean, label: String, modifier: Modifier = Modifier) {
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val side = inlaySide(maxDp, dens)
    val img = org.jetbrains.compose.resources.imageResource(res)
    Box(modifier.size(side)) {
        androidx.compose.foundation.Image(img, null, Modifier.size(side).offset(1.dp, 1.5.dp), filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.Black.copy(alpha = .7f), androidx.compose.ui.graphics.BlendMode.SrcIn))
        androidx.compose.foundation.Image(img, label.ifEmpty { null }, Modifier.size(side), filterQuality = androidx.compose.ui.graphics.FilterQuality.None, colorFilter = enamel(lit))
    }
}

/** Words on a colour: whichever of the skin's dark and light reads better on it (on a light skin, Cream is the dark one). */
fun ink(on: Color): Color {
    val l = on.luminance()
    val a = C.Ink; val b = C.Cream
    fun contrast(x: Color): Float { val m = x.luminance(); return (maxOf(l, m) + .05f) / (minOf(l, m) + .05f) }
    return if (contrast(a) >= contrast(b)) a else b
}

fun lerp(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

/** Jar colours sit a little darker on the machine, like the site's pads. */
fun padColor(c: Color) = lerp(c, C.Ink, .22f)

/** Roll colours by pitch class: teal to pink to yellow to riot red, like the site's paint palette. */
fun pcColor(pc: Int): Color {
    val k = ((pc % 12) + 12) % 12
    return when {
        k < 4 -> lerp(C.Teal, C.Pink, k / 4f)
        k < 8 -> lerp(C.Pink, C.Yellow, (k - 4) / 4f)
        else -> lerp(C.Yellow, C.Riot, (k - 8) / 4f)
    }
}

/** True while Lock is on: no scrolling, menus or navigation. */
val LocalLocked = compositionLocalOf { false }
/** True while the how-to text should show (? in the top bar, or the first visit to a page). */
val LocalHelp = compositionLocalOf { true }

/** The site's sticker: square, a cream outline, a hard pink shadow. */
fun Modifier.sticker(
    color: Color, radius: Dp = 0.dp, shadow: Dp = 3.dp, border: Dp = 3.dp, borderColor: Color = C.Cream, shadowColor: Color = C.Pink,
): Modifier =
    this
        .drawBehind {
            val sc = C.skin.shadow?.let { Color(it) } ?: shadowColor
            if (shadow > 0.dp && sc.alpha > 0f) drawRoundRect(sc, topLeft = Offset(shadow.toPx(), shadow.toPx()), size = size, cornerRadius = CornerRadius(radius.toPx()))
        }
        .background(color, RoundedCornerShape(radius))
        .then(if (border > 0.dp) Modifier.border(border, borderColor, RoundedCornerShape(radius)) else Modifier)

/** A fine grit over the dark background, made once. */
private var gritTile: ImageBitmap? = null
fun gritBrush(): ShaderBrush {
    val t = gritTile ?: run {
        val n = 96
        // drawn pixel by pixel through Compose's own canvas (common code), with Java's Random(7) sequence kept exactly,
        // so the grit is the same speckle it was when Android's Bitmap drew it
        val bmp = ImageBitmap(n, n)
        val cv = androidx.compose.ui.graphics.Canvas(bmp)
        val paint = androidx.compose.ui.graphics.Paint().apply { isAntiAlias = false; blendMode = androidx.compose.ui.graphics.BlendMode.Src }
        val r = JavaRandom(7)
        for (y in 0 until n) for (x in 0 until n) {
            val v = r.nextInt(100)
            val a = when { v < 6 -> 26; v < 12 -> 14; else -> 0 }
            if (a == 0) continue
            paint.color = Color(255, 244, 226, a)
            cv.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
        }
        bmp.also { gritTile = it }
    }
    return ShaderBrush(ImageShader(t, TileMode.Repeated, TileMode.Repeated))
}

fun Modifier.grit(): Modifier = this.drawBehind { val g = C.skin.grit; if (g > 0f) drawRect(gritBrush(), alpha = g.coerceAtMost(1f)); if (g > 1f) drawRect(gritBrush(), topLeft = Offset(48f, 31f), alpha = g - 1f) }

/** MM-DS2 (Dec 28): what every slider fills with (quicksilver in the slime tube). */
val SLIDER_FILL = Color(0xFFCFC9BC)

/** MM-P251 (Dec 28): the smallest words on screen, outside the pads and the step grid. */
const val TEXT_FLOOR = 10f
/** MM-P251: how far a word at the floor may be squashed sideways before it is cut. */
const val SQUASH_MIN = .72f

@Composable
fun T(
    text: String, modifier: Modifier = Modifier, color: Color = C.Cream, size: TextUnit = 14.sp,
    weight: FontWeight = FontWeight.ExtraBold, lines: Int = Int.MAX_VALUE, family: FontFamily = Archivo, spacing: TextUnit = TextUnit.Unspecified,
) {
    // MM-P251 (Dec 28): no word on a screen is under 10 sp (the pads and the step grid draw their own words, smaller on
    // purpose, with FitT or the canvas). A smaller size asked for is raised to 10, and a word that shrinks to fit stops at 10.
    @Suppress("NAME_SHADOWING") val size = if (size.isSp && size.value < TEXT_FLOOR) TEXT_FLOOR.sp else size
    if (lines == 1 && size.isSp) {
        // Nov 22 (Tyler: readouts never cut off): a one-line text that doesn't fit shrinks until it does (down to 60%),
        // instead of ending in "..."; only past that does it cut. It is drawn once it fits, so it never flickers big.
        // the scale is kept while the words change (a readout ticking never blinks) and starts over when the screen's
        // width changes (a Fold opening, a turn), so it grows back where there is room again
        val wide = screenWidthDp()
        // Dec 16 (build 380, the Fold cover froze with the song strip open): the scale is no longer thrown away when the
        // size changes. A key that sizes its word from its own width (a square key) shrank the word, got narrower, picked
        // a new size, started over at full size, grew back, and never settled
        var scale by remember(wide) { mutableFloatStateOf(1f) }
        // the smallest it may shrink to: 60 percent, and never under the 10 sp floor
        val minScale = maxOf(.62f, TEXT_FLOOR / size.value).coerceAtMost(1f)
        var fits by remember(wide) { mutableStateOf(false) }
        var squash by remember(wide) { mutableFloatStateOf(1f) }
        Text(
            text, modifier = modifier.drawWithContent { if (fits) drawContent() }, color = color, maxLines = 1, softWrap = false,
            // the kept scale never takes the word under the floor (it may have been found for a bigger size)
            overflow = if (scale <= minScale && squash <= SQUASH_MIN) TextOverflow.Ellipsis else TextOverflow.Clip,
            style = TextStyle(fontFamily = family, fontWeight = weight, fontSize = size * maxOf(scale, minScale), lineHeight = size * 1.25f, letterSpacing = spacing,
                textGeometricTransform = if (squash < 1f) androidx.compose.ui.text.style.TextGeometricTransform(scaleX = squash) else null),
            // MM-P251 (Dec 28): at the floor, a word that still does not fit is squashed sideways (to 72%, like the bar's
            // block letters) before it would ever end in "..."
            onTextLayout = { r ->
                if (!r.didOverflowWidth) fits = true
                else if (scale > minScale) scale = maxOf(minScale, scale * .9f)
                else if (squash > SQUASH_MIN) squash = maxOf(SQUASH_MIN, squash * .92f)
                else fits = true
            },
        )
        return
    }
    Text(
        text, modifier = modifier, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = family, fontWeight = weight, fontSize = size, lineHeight = size * 1.25f, letterSpacing = spacing)
    )
}

/** Nov 22 (Tyler: remove the explanation lines): how-to sentences show nowhere now. The FAQ (?) still explains every control. */
@Composable
fun Help(@Suppress("UNUSED_PARAMETER") text: String, @Suppress("UNUSED_PARAMETER") modifier: Modifier = Modifier) {}

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = C.Dim, size: TextUnit = 12.sp) {
    // MM-DS6 (Dec 28): sentences are Archivo; the LCD face is for numbers and the stencil for stamps
    T(text, modifier, color = color, size = size, weight = FontWeight.Medium, family = Archivo)
}

/** A heading in Block (MM-P96: one font per job) in yellow with a hard shadow. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier, size: TextUnit = 20.sp, color: Color = C.Yellow) {
    Text(
        text.uppercase(), modifier = modifier, maxLines = 1, overflow = TextOverflow.Ellipsis,
        // MM-P15: a hard dark shadow (pink is the Play family's now, not decoration)
        style = TextStyle(fontFamily = Block, fontSize = size, color = color, shadow = Shadow(C.Black.copy(alpha = .7f), Offset(4f, 4f), 0f))
    )
}

/** The title with a teal and pink split behind it. */
@Composable
fun GlitchTitle(text: String, size: TextUnit = 22.sp, modifier: Modifier = Modifier) {
    Box(modifier) {
        T(text.uppercase(), color = C.Teal, size = size, family = Block, weight = FontWeight.Black, lines = 1, modifier = Modifier.offset((-2).dp, 0.dp))
        T(text.uppercase(), color = C.Pink, size = size, family = Block, weight = FontWeight.Black, lines = 1, modifier = Modifier.offset(2.dp, 2.dp))
        T(text.uppercase(), color = C.Yellow, size = size, family = Block, weight = FontWeight.Black, lines = 1)
    }
}

/** The site's dashed rule between sections. */
@Composable
fun Dashed(modifier: Modifier = Modifier, color: Color = C.Empty) {
    Canvas(modifier.fillMaxWidth().height(2.dp)) {
        drawLine(color, Offset(0f, 1f), Offset(size.width, 1f), strokeWidth = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f)))
    }
}

/**
 * How loud a button looks. Primary: the few you reach for while playing (Play, Rec). Normal: the
 * sticker look. Quiet: openers and settings (?, ☰, ⚙), thin and dim. Danger: clears, red text.
 */
enum class Tier { Primary, Normal, Quiet, Danger }

/**
 * Square, uppercase, cream outline; it sinks into its shadow when pressed.
 *
 * MM-P15 (Dec 7): the key wears its family's hue ([familyOf]: the family given here, else its tag's, else its icon's
 * or words', else Record for a danger key). The lamp under it says on or off; neither changes the hue.
 * MM-P27 (Dec 7): the key measures itself. Roughly square: the icon on top and the word under it. At least about twice
 * as wide as tall: the icon on the left and the word beside it. Both grow to fill the key.
 */
@Composable
fun Btn(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = C.Ink, on: Boolean? = null,
    onColor: Color = C.Yellow, enabled: Boolean = true, small: Boolean = false, tag: String? = null, tier: Tier = Tier.Normal,
    tight: Boolean = false,
    /** Nov 22: an icon by name (short names like "Verb" or "Lo" work too). */
    icon: String? = null,
    /** MM-P15: the key's family, only where neither its tag nor its icon says it. */
    family: Family? = null,
    /** MM-DS9 (Dec 30): a cell of a [KeyGrid]: 44 real dp tall with its lip, always the drawing over the word, sized to fit. */
    grid: Boolean = false,
) {
    // on given (even false): a switch, with a lamp in the panel Look. Left out: a key that only does something, no lamp
    val lamped = on != null
    @Suppress("NAME_SHADOWING") val on = on == true
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val fam = keyFamily(family, tag, icon, text, tier)
    // MM-P210: a key whose tag has settings opens them on a hold, with the fill ring; a tap still does its job
    val app = LocalApp.current
    val door = SettingsDoor.doorFor(app, tag)
    // Fix list E6: the key's swipe marks, so its decoration keeps clear of them
    val marks = if (tag != null && app != null) app.swipeWashFor(tag).keys else emptySet()
    val touch = if (door != null) Modifier.doorPress(src, enabled, onClick, door) else Modifier.clickable(src, indication = null, enabled = enabled) { onClick() }
    if (UiLook.panel) {
        // the hardware panel: a bakelite key, engraved words, a lamp under it for on. At least 40 real dp tall at any view size.
        // Nov 22 sizing: one key size in real dp everywhere (it used to grow with the screen: huge on a tablet)
        val minH = if (grid) KEY_GRID_H.rdp.value * UiLook.big else (if (small) 40f else 46f).rdp.value * UiLook.big + UiLook.lip.value
        val minW = (if (tight || grid) Floor.KEY else if (small) 56f else 64f).rdp.value * UiLook.big
        // the lamp: amber for on, red while recording (lampFor)
        val lamp = lampFor(tag, onColor, tier == Tier.Danger)
        val keyTile = fam?.color
        // MM-DS1 (Dec 28): the cap is dark and the family is a stripe, unless Settings, Buttons says Filled
        val filled = keyTile != null && UiLook.fill
        val striped = keyTile != null && !filled && tier != Tier.Danger
        val dens = androidx.compose.ui.platform.LocalDensity.current
        // MM-P27: the key's own width, measured after it is placed (0 until then: a tight key starts stacked, others side by side)
        var keyW by remember { mutableFloatStateOf(0f) }
        // MM-DS3 (Dec 28): a key that names no drawing gets the one its tag has (Icons.byTag)
        val iconRes = if (icon != null) Icons.named(icon) else Icons.forTag(tag) ?: if (tight) null else Icons.forLabel(text)
        if (UiFlags.testing && iconRes == null && tag != null) UiFlags.noIcon.add(tag.replace(Regex("[0-9]+"), "#"))
        val side = !grid && keyShapeSide(keyW, minH, tight)
        // a long key with an icon has no padding above and below: the icon fills the cap to its edges without making the key taller
        val padV = if (grid) 1.dp else if (iconRes != null) (if (side) 0.dp else 3.dp) else if (small) 5.dp else 7.dp
        Box(
            modifier
                .heightIn(min = minH.dp)
                .widthIn(min = minW.dp)
                .then(if (UiFlags.s2Shape) Modifier.onSizeChanged { keyW = it.width / dens.density } else Modifier)
                .offset(0.dp, if (pressed && enabled) 2.dp else 0.dp)
                .bakelite(on, lamp, pressed && enabled, danger = tier == Tier.Danger, brass = tier == Tier.Primary, lamped = lamped,
                    tint = if (filled) keyTile else null, fill = filled, deco = (tag ?: text).hashCode(), drip = marks.none { it == "up" || it == "down" },
                    stitches = "up" !in marks, doorMark = door != null, stripe = if (striped) keyTile else null)
                .alpha(if (enabled) 1f else .4f)
                .then(touch)
                .then(if (tag != null) Modifier.tagged(tag) else Modifier)
                .semantics { selected = on }
                // MM-DS1: a tight key with a stripe moves its words clear of it (7 and 2 instead of 4 and 4: one dp wider)
                .padding(start = if (tight || grid) (if (striped) 7.dp else 4.dp) else 10.dp, end = if (tight || grid) (if (striped) 2.dp else 4.dp) else 10.dp, top = padV, bottom = padV + UiLook.lip),
            contentAlignment = Alignment.Center,
        ) {
            // with the icon showing, the little symbol in the words (✂, ☆, •) goes: the icon says it better
            // (in the panel Look the old symbols go anyway: the worn letters have no ● or ✂, and the lamp says on)
            val words = text.replace(Regex("^[^A-Za-z0-9\\s]+\\s+"), "").ifEmpty { text }
            val wordColor = when { filled && keyTile != null -> capInk(keyTile); tier == Tier.Quiet -> Hw.Engrave.copy(alpha = .6f); on -> lerp(Hw.Engrave, lamp, .35f); else -> Hw.Engrave }
            val inner = minH - UiLook.lip.value - padV.value * 2
            if (grid) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // MM-DS9 (Dec 30): a key grid's cell is 44 dp tall, so the drawing takes what the word (10 sp) leaves
                val wordSp = TEXT_FLOOR * UiLook.big
                if (iconRes != null) InlayIcon(iconRes, (inner - wordSp * 1.25f - 1f).coerceAtLeast(12f).dp, true, text)
                if (words.isNotBlank()) T(words.uppercase(), color = wordColor, size = wordSp.sp, lines = 1, spacing = 0.em,
                    family = Block, weight = FontWeight.Black)
            } else if (iconRes != null && !side) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // square: the icon on top, as big as the key's own height leaves room for over the word (never smaller
                // than the old 30), the word under it. The icon keeps whole pixels, so it only steps up when the key has
                // room for the next whole size: a square key does not grow taller for it (the loop strip's loops stay
                // taller than its keys)
                val w = if (keyW > 0f) keyW - 8f else minW - 8f
                val fitH = (minH - UiLook.lip.value - padV.value * 2 - 14f) * 1.2f
                InlayIcon(iconRes, minOf(w, fitH).coerceAtLeast(30f.rdp.value).dp * UiLook.big, true, text)
                if (words.isNotBlank()) T(words.uppercase(), color = wordColor, size = (w / 6f).coerceIn(10f, 13f * UiLook.big).sp, lines = 1, spacing = 0.em,
                    family = Block, weight = FontWeight.Black, modifier = Modifier.padding(top = 1.dp))
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                // long: the icon on the left as tall as the key, the word beside it
                if (iconRes != null) InlayIcon(iconRes, inner.dp, true, text, Modifier.padding(end = 6.dp))
                T(words.uppercase(), color = wordColor, size = ((if (small) 13f else 15f) * UiLook.big).sp, lines = 1,
                    spacing = if (tight) 0.em else .03.em, family = Block, weight = FontWeight.Black)
            }
        }
        return
    }
    // Classic keys: a key with a family is its hue, dimmed while off and full while on (picked = brighter); a key
    // without one keeps its colour. "On" never borrows pink: a pink onColor lights the key yellow, as every other switch.
    // MM-P209: the family always wins over a colour given by hand (hand colours bypassed the families)
    val famBg = fam?.color
    val bg = when {
        famBg != null -> if (on) famBg else lerp(famBg, C.Ink, .55f)
        // MM-P252 (Dec 28): one picked look; a meaning colour (teal, pink, lime, purple...) lights yellow like every
        // other switch. Red stays for recording, and a sound's own colour (a loop letter, a pad) is content and stays.
        on -> if (onColor == C.Riot || !isMeaningColor(onColor)) onColor else C.Yellow
        else -> color
    }
    val sh = when (tier) { Tier.Primary -> if (small) 4.dp else 5.dp; Tier.Quiet -> 0.dp; else -> if (small) 3.dp else 4.dp }
    val sink = if (pressed && enabled) (if (tier == Tier.Quiet) 1.dp else sh) else if (on && tier != Tier.Quiet) 1.dp else 0.dp
    val edge = when (tier) { Tier.Primary -> if (small) 3.dp else 3.5.dp; Tier.Quiet -> 1.5.dp; else -> if (small) 2.5.dp else 3.dp }
    val edgeColor = when { on -> C.Cream; tier == Tier.Quiet && famBg == null -> C.Empty; tier == Tier.Danger && famBg == null -> C.Riot; else -> C.Cream }
    Box(
        modifier
            .heightIn(min = if (small) 34.dp else 44.dp)
            .offset(sink, sink)
            .sticker(bg, shadow = sh - sink, border = edge, borderColor = edgeColor, shadowColor = C.Black)
            .alpha(if (enabled) 1f else .38f)
            .then(touch)
            .then(if (tag != null) Modifier.tagged(tag) else Modifier)
            .semantics { selected = on }
            // tight: for buttons that share a row by weight, where 10 dp of padding each side cut the words short on narrow phones
            .padding(horizontal = if (tight) 4.dp else if (small) 10.dp else 14.dp, vertical = if (small) 6.dp else 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        T(text.uppercase(), color = if (on || famBg != null) ink(bg) else when (tier) { Tier.Quiet -> C.Dim; Tier.Danger -> C.Riot; else -> ink(bg) },
            size = if (small) 12.sp else 13.sp, lines = 1, spacing = .08.em, weight = if (tier == Tier.Primary) FontWeight.Black else FontWeight.ExtraBold)
    }
}

/** MM-P15: a key's family. Stated by hand first, then by its tag, then by its icon or words; a danger key is Record. */
fun keyFamily(family: Family?, tag: String?, icon: String?, text: String, tier: Tier = Tier.Normal): Family? =
    if (!UiFlags.s2Colors) null else if (tier == Tier.Danger) (family ?: Family.Record)
    // MM-P209 (Dec 23): every key has a family. After its tag, icon and words, the words' first verb decides
    // (Hear and Swap are Source, Share and Save are Tools...), and a key nothing names is Tools (bone)
    else family ?: familyOfTag(tag) ?: familyOf(icon) ?: familyOf(text) ?: familyOfWords(text) ?: run {
        if (UiFlags.testing && tag != null) UiFlags.noFamily.add(tag.replace(Regex("[0-9]+"), "#"))
        Family.Tools
    }

/**
 * MM-P27: whether a key lays out side by side (icon left, word right) rather than stacked (icon on top). Measured width
 * against the key's own height: about twice as wide as tall or more is side by side. Before it is measured, a tight key
 * (one sharing a row) starts stacked and any other side by side.
 */
fun keyShapeSide(widthDp: Float, heightDp: Float, tight: Boolean): Boolean =
    if (widthDp <= 0f) !tight else widthDp >= heightDp * 1.9f

/** A button that opens a short list. */
@Composable
fun <V> Select(
    label: String, options: List<Pair<V, String>>, onPick: (V) -> Unit, modifier: Modifier = Modifier,
    small: Boolean = true, color: Color = C.Ink, tag: String? = null,
    /** MM-P84 (Dec 16): the key's own icon, and each row's (Tyler: "have these in the drop down actually have their icons"). */
    icon: String? = null, rowIcon: ((V) -> org.jetbrains.compose.resources.DrawableResource?)? = null,
    /** Fix list D16: a key sharing a crowded row by weight, with Btn's slim side padding. */
    tight: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier, propagateMinConstraints = true) {
        Btn("$label ▾", { open = true }, small = small, color = color, enabled = !LocalLocked.current, tag = tag, icon = icon, tight = tight)
        PanelMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier) {
            for ((v, name) in options) {
                val res = rowIcon?.invoke(v)
                PanelMenuItem(
                    text = { T(name, size = 14.sp, weight = FontWeight.Medium) },
                    leadingIcon = if (res == null) null else ({ InlayIcon(res, 24.dp, true, name) }),
                    onClick = { open = false; onPick(v) },
                )
            }
        }
    }
}

/** MM-DS6: a recessed part of a sheet: darker than the plate, a shadow under its top edge, a hair of light along its bottom. */
fun Modifier.sectionWell(): Modifier = this.drawBehind {
    val r = CornerRadius(6.dp.toPx())
    drawRoundRect(Color.Black.copy(alpha = .28f), cornerRadius = r)
    drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .45f), Color.Transparent), endY = 10.dp.toPx()), cornerRadius = r)
    drawLine(Color.White.copy(alpha = .08f), Offset(4.dp.toPx(), size.height - .5f), Offset(size.width - 4.dp.toPx(), size.height - .5f), 1f)
}

/** A panel: ink, cream outline, big pink shadow. */
@Composable
fun Card(modifier: Modifier = Modifier, color: Color = C.Ink, content: @Composable () -> Unit) {
    // MM-P57 (Dec 9, Tyler: the old screens "have that old-school feel... it's not right"): in the panel Look a card is a
    // dark plate with a brass rule, like the trays, instead of a cream-edged sticker
    // MM-DS6 (Dec 28): no gold frame round every group: a part of the sheet is a well milled into the plate
    if (UiLook.panel && color == C.Ink) Box(modifier.padding(bottom = 8.dp).sectionWell().padding(12.dp)) { content() }
    else Box(modifier.padding(end = 6.dp, bottom = 6.dp).sticker(color, shadow = 6.dp).padding(12.dp)) { content() }
}

/**
 * MM-DS6 (Dec 28): the one section legend: gold stencil letters stamped on a small recessed plate (Classic keeps
 * yellow caps). It replaces the yellow inline headings, the panel headings and the titles of the settings groups.
 */
@Composable
fun SectionPlate(text: String, modifier: Modifier = Modifier, lines: Int = 1) {
    if (!UiLook.panel) { T(text.uppercase(), size = 12.sp, color = C.Yellow, spacing = .1.em, lines = lines, modifier = modifier); return }
    Box(modifier) {
        Box(Modifier.drawBehind {
            val r = CornerRadius(3.dp.toPx())
            drawRoundRect(Color(0xFF14110F), cornerRadius = r)
            drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .55f), Color.Transparent), endY = 6.dp.toPx()), cornerRadius = r)
            drawLine(Color.White.copy(alpha = .09f), Offset(2.dp.toPx(), size.height - .5f), Offset(size.width - 2.dp.toPx(), size.height - .5f), 1f)
        }.padding(horizontal = 8.dp, vertical = 3.dp)) {
            T(text.uppercase(), size = 12.sp, color = SECTION_GOLD, spacing = .08.em, family = Stencil, weight = FontWeight.Normal, lines = lines)
        }
    }
}
val SECTION_GOLD = Color(0xFFD9B766)

/** MM-P57 (Dec 9): a section heading on a panel screen. MM-DS6: it is the one [SectionPlate] now. */
@Composable
fun PanelHeading(text: String, modifier: Modifier = Modifier) = SectionPlate(text, modifier)

/**
 * MM-DS6 (Dec 28): a part of a sheet that most days stays shut (readouts, what a note carries): its legend is a key
 * that opens and shuts it.
 */
@Composable
fun DetailsDrawer(title: String, tag: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var open by remember(tag) { mutableStateOf(false) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = if (44.rdp > 44.dp) 44.rdp else 44.dp).clickable { open = !open }.tagged("$tag-open").semantics { stateDescription = if (open) "open" else "shut" },
            verticalAlignment = Alignment.CenterVertically) {
            SectionPlate(title, Modifier.weight(1f))
            T(if (open) "▴" else "▾", size = 16.sp, color = if (UiLook.panel) SECTION_GOLD else C.Yellow, lines = 1, modifier = Modifier.padding(horizontal = 10.dp))
        }
        if (open) content()
    }
}

@Composable
fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String,
              onChange: (Float) -> Unit, onDone: () -> Unit, steps: Int = 0, icon: String? = null) {
    // MM-DS2 (Dec 28): every slider fills the same pale metal; colour says a key's family and nothing else
    val accent = SLIDER_FILL
    // Dec 16 (MM-P93, Tyler: "the icons need to go to the left of sideways bars... to keep it dense"): an icon beside the bar
    val res = icon?.let { Icons.named(it) }
    if (res != null) Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        InlayIcon(res, 30.dp, true, label, Modifier.padding(end = 8.dp))
        Box(Modifier.weight(1f)) { SliderRow(label, value, range, show, onChange, onDone, steps, null) }
    } else Column(Modifier.padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(label.uppercase(), size = 12.sp, spacing = .08.em, modifier = Modifier.weight(1f))
            // MM-DS6: a value is a readout: LCD digits, amber on the panel
            T(show(value), size = 13.sp, lines = 1, weight = FontWeight.Normal, family = if (UiLook.panel) Lcd else Mono, color = if (UiLook.panel) Hw.Amber else C.Yellow)
        }
        // MM-P47 (Dec 9, Claude's pick): in the panel Look a slider is a slime tube, filled in its colour to the value
        // MM-DS4 (Dec 28): a stepped slider is a slime tube too, landing on its steps (it was the stock slider)
        if (UiLook.panel) SlimeTube(value, range, accent, if (steps == 0) onChange else { v ->
            val step = (range.endInclusive - range.start) / (steps + 1)
            onChange(if (step > 0f) range.start + kotlin.math.round((v - range.start) / step) * step else v)
        }, onDone, label)
        else Slider(
            value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range,
            onValueChangeFinished = onDone, steps = steps,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = C.Card2, activeTickColor = C.Ink, inactiveTickColor = C.Empty),
        )
    }
}

/**
 * Dec 16 (MM-P95, Tyler: "depth behind each individual box... something that can separate things in a meaningful way
 * and is scalable up and down"): the middle of three levels of box. The panel is the frame, a Group is a sunken well a
 * shade darker with a soft shadow along its top and its name in small stamped capitals, and the keys sit raised in it.
 * No new colours: depth does the separating, so each colour still means one thing.
 */
@Composable
fun Group(title: String?, modifier: Modifier = Modifier, tag: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    Column(
        modifier.fillMaxWidth().padding(bottom = 8.dp).clip(shape).background(C.Black.copy(alpha = .3f))
            .drawBehind {
                val sh = 7.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(C.Black.copy(alpha = .55f), Color.Transparent), startY = 0f, endY = sh), size = Size(size.width, sh))
                drawLine(C.Cream.copy(alpha = .07f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), strokeWidth = 1.5f)
            }
            .padding(start = 8.dp, end = 8.dp, top = if (title != null) 4.dp else 8.dp, bottom = 8.dp)
            .then(if (tag != null) Modifier.tagged(tag) else Modifier),
    ) {
        if (title != null) T(title.uppercase(), size = 9.sp, color = C.Dim, spacing = .14.em, family = Stencil, lines = 1, modifier = Modifier.padding(bottom = 4.dp))
        content()
    }
}

/**
 * MM-P47 (Dec 9): the slime tube. A dark glass tube in a metal sleeve; the slime fills it from the left to the value,
 * with a bulging, dripping front edge. Drag anywhere along it, or tap to jump. Reads as a slider to TalkBack.
 */
@Composable
fun SlimeTube(value: Float, range: ClosedFloatingPointRange<Float>, color: Color, onChange: (Float) -> Unit, onDone: () -> Unit, label: String = "") {
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val f = ((value - range.start) / span).coerceIn(0f, 1f)
    fun at(x: Float, w: Float) = range.start + ((x / w).coerceIn(0f, 1f)) * span
    Canvas(
        Modifier.fillMaxWidth().height(30.dp).padding(vertical = 3.dp)
            .pointerInput(range) { detectTapGestures { o -> onChange(at(o.x, size.width.toFloat())); onDone() } }
            .pointerInput(range) {
                detectHorizontalDragGestures(onDragEnd = { onDone() }, onDragCancel = { onDone() }) { ch, _ ->
                    ch.consume(); onChange(at(ch.position.x, size.width.toFloat()))
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = label
                progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(value.coerceIn(range.start, range.endInclusive), range)
                setProgress { v -> onChange(v.coerceIn(range.start, range.endInclusive)); onDone(); true }
            },
    ) {
        val h = size.height; val w = size.width
        val r = CornerRadius(h / 2f)
        // the sleeve and the glass
        drawRoundRect(Brush.verticalGradient(listOf(Hw.MetalLow, Hw.Metal, Hw.MetalLow)), cornerRadius = r)
        val pad = 2.5.dp.toPx()
        drawRoundRect(Hw.Glass, topLeft = Offset(pad, pad), size = Size(w - pad * 2, h - pad * 2), cornerRadius = CornerRadius((h - pad * 2) / 2f))
        // the slime, with a rounded bulge at its front and a drip hanging under it
        val inner = w - pad * 2
        val fx = pad + inner * f
        if (f > .005f) {
            val top = pad + 1f; val bot = h - pad - 1f; val mid = (top + bot) / 2f
            val bulge = ((bot - top) * .55f).coerceAtMost(fx - pad)
            val slime = Path().apply {
                moveTo(pad + (bot - top) / 2f, top)
                lineTo(fx - bulge, top)
                quadraticTo(fx + bulge * .6f, mid - (bot - top) * .1f, fx - bulge * .2f, bot)
                lineTo(pad + (bot - top) / 2f, bot)
                quadraticTo(pad, mid, pad + (bot - top) / 2f, top)
                close()
            }
            drawPath(slime, color.copy(alpha = .85f))
            // a lighter skin along the top of the slime, and a few bubbles in it
            drawLine(Color.White.copy(alpha = .28f), Offset(pad + (bot - top) * .6f, top + 2.dp.toPx()), Offset((fx - bulge).coerceAtLeast(pad + (bot - top) * .6f), top + 2.dp.toPx()), strokeWidth = 1.5.dp.toPx())
            var bx = pad + 10.dp.toPx(); var i = 0
            while (bx < fx - bulge - 4.dp.toPx()) { drawCircle(Color.White.copy(alpha = .18f), (1.2f + (i % 3)).dp.toPx() * .7f, Offset(bx, mid + (if (i % 2 == 0) 2f else -3f).dp.toPx())); bx += (17 + (i * 7) % 11).dp.toPx(); i++ }
            // the drip, hanging from the front
            val dx = (fx - bulge * .5f).coerceAtLeast(pad + 4.dp.toPx())
            drawLine(color, Offset(dx, mid), Offset(dx, bot + 1.5.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
        // the glint along the glass
        drawLine(Color.White.copy(alpha = .12f), Offset(pad + h / 2f, pad + 1.5.dp.toPx()), Offset(w - pad - h / 2f, pad + 1.5.dp.toPx()), strokeWidth = 1.dp.toPx())
    }
}

/**
 * A scrolling page with a scroll bar you can grab on the right: drag the pink thumb, or tap the
 * track to jump. The content keeps clear of the bar.
 */
@Composable
fun ScrollPane(modifier: Modifier = Modifier, hPad: Dp = 12.dp, vPad: Dp = 12.dp, tag: String = "scrollpane", content: @Composable ColumnScope.() -> Unit) {
    val ss = rememberScrollState()
    val locked = LocalLocked.current
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(ss, enabled = !locked).tagged(tag).padding(start = hPad, top = vPad, bottom = vPad + 24.dp, end = hPad + 14.dp), content = content)
        if (!locked) ScrollBar(ss, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
fun ScrollBar(ss: ScrollState, modifier: Modifier = Modifier) {
    val max = ss.maxValue
    if (max <= 0 || max == Int.MAX_VALUE) return
    val scope = rememberCoroutineScope()
    Canvas(
        modifier
            .fillMaxHeight()
            .width(24.dp)
            .tagged("scrollbar")
            .pointerInput(max) {
                detectTapGestures { o ->
                    val track = size.height.toFloat()
                    val thumb = maxOf(56.dp.toPx(), track * track / (track + max))
                    val f = ((o.y - thumb / 2) / (track - thumb)).coerceIn(0f, 1f)
                    scope.launch { ss.animateScrollTo((f * max).toInt()) }
                }
            }
            .pointerInput(max) {
                detectVerticalDragGestures { change, dy ->
                    change.consume()
                    val track = size.height.toFloat()
                    val thumb = maxOf(56.dp.toPx(), track * track / (track + max))
                    scope.launch { ss.scrollBy(dy * max / maxOf(1f, track - thumb)) }
                }
            },
    ) {
        val track = size.height
        val thumb = maxOf(56.dp.toPx(), track * track / (track + max))
        val y = (track - thumb) * ss.value / max
        val x = size.width - 10.dp.toPx()
        drawLine(C.Empty, Offset(x + 3.dp.toPx(), 6f), Offset(x + 3.dp.toPx(), track - 6f), strokeWidth = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        drawRect(C.Black, topLeft = Offset(x + 2.dp.toPx(), y + 2.dp.toPx()), size = androidx.compose.ui.geometry.Size(6.dp.toPx(), thumb))
        drawRect(C.Pink, topLeft = Offset(x, y), size = androidx.compose.ui.geometry.Size(6.dp.toPx(), thumb))
        drawRect(C.Cream, topLeft = Offset(x, y), size = androidx.compose.ui.geometry.Size(6.dp.toPx(), thumb), style = Stroke(1.5.dp.toPx()))
    }
}

/** The same bar for long lists (the jars). */
@Composable
fun LazyScrollBar(ls: LazyListState, count: Int, modifier: Modifier = Modifier) {
    if (count <= 1) return
    val scope = rememberCoroutineScope()
    val visible = ls.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
    if (visible >= count) return
    Canvas(
        modifier
            .fillMaxHeight()
            .width(24.dp)
            .tagged("scrollbar")
            .pointerInput(count) {
                detectTapGestures { o -> scope.launch { ls.scrollToItem(((o.y / size.height) * count).toInt().coerceIn(0, count - 1)) } }
            }
            .pointerInput(count) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    scope.launch { ls.scrollToItem(((change.position.y / size.height) * count).toInt().coerceIn(0, count - 1)) }
                }
            },
    ) {
        val track = size.height
        val thumb = maxOf(56.dp.toPx(), track * visible / count)
        val y = (track - thumb) * (ls.firstVisibleItemIndex.toFloat() / maxOf(1, count - visible)).coerceIn(0f, 1f)
        val x = size.width - 10.dp.toPx()
        drawLine(C.Empty, Offset(x + 3.dp.toPx(), 6f), Offset(x + 3.dp.toPx(), track - 6f), strokeWidth = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        drawRect(C.Black, topLeft = Offset(x + 2.dp.toPx(), y + 2.dp.toPx()), size = androidx.compose.ui.geometry.Size(6.dp.toPx(), thumb))
        drawRect(C.Pink, topLeft = Offset(x, y), size = androidx.compose.ui.geometry.Size(6.dp.toPx(), thumb))
        drawRect(C.Cream, topLeft = Offset(x, y), size = androidx.compose.ui.geometry.Size(6.dp.toPx(), thumb), style = Stroke(1.5.dp.toPx()))
    }
}

/** Buttons that wrap onto a new line instead of hiding off the right edge. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Wrap(modifier: Modifier = Modifier, gap: Dp = 8.dp, content: @Composable () -> Unit) {
    FlowRow(modifier.padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) { content() }
}

@Composable
fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

/**
 * Tap, or hold still for a menu (like a right click). Any slide cancels both, so a page still scrolls under it.
 * MM-P210 (Dec 23): the hold shows the fill ring Undo and Repeat use, and opens the moment the ring is full (0.55 s),
 * while the finger is still down; the lift then does nothing more.
 */
fun Modifier.tapOrHold(key: Any?, onTap: () -> Unit, onHold: () -> Unit): Modifier = composed {
    val ring = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = rememberCoroutineScope()
    val tap by androidx.compose.runtime.rememberUpdatedState(onTap)
    val hold by androidx.compose.runtime.rememberUpdatedState(onHold)
    this.undoRing(ring).pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val slop = viewConfiguration.touchSlop
            var moved = false
            val fill = scope.launch { fillRing(ring) }
            suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.follow(): Boolean {
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull { it.id == down.id } ?: return false
                    if (c.isConsumed) moved = true
                    if (!c.pressed) return true
                    if ((c.position - down.position).getDistance() > slop) moved = true
                    if (moved) { fill.cancel(); scope.launch { ring.snapTo(0f) } }
                }
            }
            val early = withTimeoutOrNull(SettingsDoor.HOLD_MS) { follow() }
            if (early == null && !moved) { hold(); follow() }
            else if (early == true && !moved) tap()
            fill.cancel(); scope.launch { ring.snapTo(0f) }
        }
    }
}

/**
 * A thing's own short menu, opened by a hold. MM-P210 (Dec 23): no longer a dropdown: its lines are keys in the one
 * bottom settings tray (its title, the fold tab, the close screw), and [open] follows the tray.
 */
@Composable
fun HoldMenu(open: Boolean, title: String, onClose: () -> Unit, items: List<Triple<String, String, () -> Unit>>, family: Family = Family.Tools) {
    val state = LocalApp.current ?: return
    if (open) DoorOpen(state, "hold:$title", title, family, items.map { (label, tag, act) -> DoorItem(label, tag, danger = tag.contains("clear") || tag.contains("delete"), act = act) }, onClose)
}

/** A sideways scroller whose right edge fades out while there is more to see, so a cut-off row reads as "scroll me". */
fun Modifier.fadeScroll(scroll: ScrollState): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        if (scroll.canScrollForward) {
            val f = 56.dp.toPx().coerceAtMost(size.width / 3)  // MM-P74 F6 (Dec 13): wider, so the cut reads as "more this way"
            drawRect(
                Brush.horizontalGradient(0f to Color.Black, ((size.width - f) / size.width) to Color.Black, 1f to Color.Transparent),
                blendMode = BlendMode.DstIn,
            )
        }
    }
    .horizontalScroll(scroll)

/**
 * Nov 22 (second video, Tyler: "for anything that you can only pick one, a slider instead of buttons"): a pick-one
 * group as one milled track with a raised block on the pick. Tap a stop, or drag along the track and let go on one.
 * Each stop keeps its own tag, so tests, lessons and the FAQ still find it by name.
 */
@Composable
fun PickSlider(
    stops: List<Pair<String, String?>>, picked: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier,
    tags: List<String?> = List(stops.size) { null }, tag: String? = null, onColor: Color = C.Yellow, enabled: Boolean = true,
    icons: Boolean = true,
    /** MM-P151 (Dec 19): half as tall, each stop's small icon beside its word (the word alone when a stop is narrow). */
    slim: Boolean = false,
    /** Fix list E2: wrap into rows when a stop would be under 44 dp wide; false keeps one row (a compact header row). */
    wrap: Boolean = true,
    /** MM-DS8 (Dec 29): the stops that mean "off" (picked, they get the pewter rim and a dark lamp). Null: found by word ([isOffWord]). */
    offStops: Set<Int>? = null,
) {
    val n = stops.size.coerceAtLeast(1)
    val offs = offStops ?: stops.indices.filter { isOffWord(stops[it].first) }.toSet()
    var drag by remember { mutableStateOf(-1) }
    val pick by androidx.compose.runtime.rememberUpdatedState(onPick)
    val shown = if (drag >= 0) drag else picked
    val hasIcon = icons && stops.any { it.second?.let { s -> Icons.named(s) } != null }
    val iconDp = 30.rdp * UiLook.big
    // MM-P74 F1: room for the icon as it really draws (bigger than asked on a 1x screen), so the picked stop's label
    // clears its block's lip instead of being cut off
    val drawn = maxOf(iconDp, inlaySide(iconDp, androidx.compose.ui.platform.LocalDensity.current))
    // Fix list E2 (MM-P229): a stop is a 44 real dp touch box at least (it was 40, under the audit's line)
    val h = if (slim) 24.dp else if (hasIcon) drawn + 26.dp else maxOf(44f, 40f * UiLook.big).rdp
    val pad = if (slim) 2.dp else 3.dp
    // Fix list E2 (MM-P229): a stop is never under 44 real dp wide either. When the row cannot give every stop 44 dp
    // (8 stops in a tray on a folded phone), the track wraps into even rows (8 = 4 + 4) and the block moves on the grid.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
    val fits = if (slim || !wrap) n else ((maxWidth - pad * 2) / 44.rdp).toInt().coerceIn(1, n)
    val rows = (n + fits - 1) / fits
    val cols = (n + rows - 1) / rows
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().height(h * rows + pad * 2).alpha(if (enabled) 1f else .45f)
            .drawBehind {
                val r = CornerRadius(7.dp.toPx())
                // the track: milled into the plate like the tab slot, dark under its top edge
                drawRoundRect(if (UiLook.panel) Color(0xFF14110F) else C.Card2, cornerRadius = r)
                drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .55f), Color.Transparent), endY = 10.dp.toPx()), cornerRadius = r)
                drawRoundRect(Color.White.copy(alpha = .08f), topLeft = Offset(0f, size.height - 1.5f), size = Size(size.width, 1.5f))
                // a notch between stops, so the track reads as a row of places to land (and a line between wrapped rows)
                val rowH = size.height / rows
                for (rw in 0 until rows) for (i in 1 until cols) { val x = size.width * i / cols; drawLine(Color.White.copy(alpha = .07f), Offset(x, rw * rowH + 8.dp.toPx()), Offset(x, (rw + 1) * rowH - 8.dp.toPx()), 1.dp.toPx()) }
                for (rw in 1 until rows) drawLine(Color.White.copy(alpha = .07f), Offset(8.dp.toPx(), rw * rowH), Offset(size.width - 8.dp.toPx(), rw * rowH), 1.dp.toPx())
            }
            .then(if (enabled) Modifier.pointerInput(n, picked, cols) {
                fun at(o: Offset) = ((o.y / size.height * rows).toInt().coerceIn(0, rows - 1) * cols + (o.x / size.width * cols).toInt().coerceIn(0, cols - 1)).coerceIn(0, n - 1)
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = at(o) },
                    onDragEnd = { val d = drag; drag = -1; if (d >= 0 && d != picked) pick(d) },
                    onDragCancel = { drag = -1 },
                ) { ch, _ -> drag = at(ch.position) }
            } else Modifier)
            .then(if (tag != null) Modifier.tagged(tag) else Modifier)
            .padding(pad),
    ) {
        val w = maxWidth / cols
        // slim: the icons only when each stop has room for one beside its word
        val slimIcons = slim && w >= 64.dp
        val x by androidx.compose.animation.core.animateDpAsState(w * (shown.coerceIn(0, n - 1) % cols), androidx.compose.animation.core.tween(140), label = "pick")
        val y by androidx.compose.animation.core.animateDpAsState(h * (shown.coerceIn(0, n - 1) / cols), androidx.compose.animation.core.tween(140), label = "pickRow")
        // the raised block that slides to the pick
        val shownOff = shown in offs
        if (shown in 0 until n) Box(
            Modifier.offset(x = x, y = y).size(w, h).let {
                // MM-P252 (Dec 28, one picked look): the pick is the same on every row, whatever its colour: pressed in, a cream
                // outline and the amber lamp lit. It no longer wears its family's hue (bottom tabs were purple, Sample chips
                // lime or teal), so colour only says the family and the lamp says picked.
                // MM-DS8 (Dec 29, Tyler: "give the border a different color for the off position as well"): a picked Off,
                // None or Nothing is pressed in with a pewter rim and its lamp dark, so the lamp still only says on.
                if (UiLook.panel) (if (shownOff) it.bakelite(false, Hw.Amber, true, lamped = true).pickedOutline(OFF_RIM)
                    else it.bakelite(true, Hw.Amber, true, lamped = true).pickedOutline())
                else if (shownOff) it.sticker(C.Card, shadow = 2.dp, border = 2.dp, borderColor = OFF_RIM)
                else it.sticker(C.Yellow, shadow = 2.dp, border = 2.dp, borderColor = C.Cream)
            },
        )
        Column(Modifier.fillMaxWidth()) {
        for (rw in 0 until rows) Row(Modifier.fillMaxWidth().height(h)) {
            for (i in rw * cols until minOf(n, (rw + 1) * cols)) {
                val st = stops.getOrElse(i) { "" to null }
                val on = i == shown
                val res = if (icons && (!slim || slimIcons)) st.second?.let { Icons.named(it) } else null
                if (slim) {
                    val wc = pickWord(on, off = i in offs)
                    Row(
                        Modifier.width(w).fillMaxHeight()
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled) { if (i != picked) pick(i) }
                            .then(tags.getOrNull(i)?.let { Modifier.tagged(it) } ?: Modifier)
                            .semantics { selected = i == picked; if (i == picked) lampLit = i !in offs },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                    ) {
                        if (res != null) Box(Modifier.alpha(if (on) 1f else .8f)) { InlayIcon(res, 16.dp, true, st.first) }
                        T(st.first.uppercase(), size = (10f * UiLook.big).sp, color = wc, lines = 1, spacing = 0.em,
                            family = if (UiLook.panel) Block else Archivo, weight = if (UiLook.panel) FontWeight.Black else FontWeight.ExtraBold)
                    }
                } else Column(
                    Modifier.width(w).fillMaxHeight()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled) { if (i != picked) pick(i) }
                        .then(tags.getOrNull(i)?.let { Modifier.tagged(it) } ?: Modifier)
                        .semantics { selected = i == picked; if (i == picked) lampLit = i !in offs }
                        .padding(bottom = if (UiLook.panel && on) UiLook.lip else 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    if (res != null) Box(Modifier.alpha(if (on) 1f else .8f)) { InlayIcon(res, iconDp, true, st.first) }
                    val wc = pickWord(on, off = i in offs)
                    T(st.first.uppercase(), size = (if (res != null) 9.5f else 12f).let { (it * UiLook.big).sp }, color = wc, lines = 1, spacing = 0.em,
                        family = if (UiLook.panel) Block else Archivo, weight = if (UiLook.panel) FontWeight.Black else FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = if (res != null) 1.dp else 0.dp))
                }
            }
        }
        }
    }
    }
}

/**
 * MM-P15 (Dec 7): the lamp under a key says on or off, and nothing else. Amber: on. Red (the Record family's): recording
 * (Rec, Automation, Record to pad). Oxblood: on, for a key that takes sound away (mute, drop, a danger key). "On" never
 * borrows pink or a family's hue. A sound's own colour (a loop letter, a pad) is kept: that is content.
 */
fun isMeaningColor(c: Color): Boolean = c == C.Yellow || c == C.Teal || c == C.Pink || c == C.Riot || c == C.Cream || c == Hw.Oxblood ||
    c == C.Lime || c == C.Purple || c == Hw.Amber

fun lampFor(tag: String?, onColor: Color, danger: Boolean): Color {
    val t = tag.orEmpty()
    val meaning = isMeaningColor(onColor)
    return when {
        RECORDING.containsMatchIn(t) || t == "auto-rec" -> C.Riot
        danger || onColor == Hw.Oxblood || t == "mute-key" || t == "drop-key" -> Hw.Oxblood
        !meaning -> onColor
        else -> Hw.Amber
    }
}
private val RECORDING = Regex("(^|-)(rec|record)($|-|hold|tap|exact)")

/** Nov 22 look spec: every bar and tray is the same plate, edged by one brass rule. Classic keeps its ink. */
fun Modifier.plate(top: Boolean = false, bottom: Boolean = false): Modifier =
    if (!UiLook.panel) this.background(C.Ink) else this.drawBehind {
        drawRect(Hw.Plate)
        val w = 1.5.dp.toPx()
        if (top) drawLine(Hw.Brass, Offset(0f, w / 2), Offset(size.width, w / 2), w)
        if (bottom) drawLine(Hw.Brass, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
    }

/** A tray's frame: the plate, a brass rule all round (panel); ink with a yellow edge (Classic). */
fun Modifier.trayFrame(): Modifier =
    if (UiLook.panel) this.sticker(Hw.Plate, shadow = 5.dp, border = 2.dp, borderColor = Hw.Brass, shadowColor = Color.Black.copy(alpha = .6f))
    else this.sticker(C.Ink, shadow = 5.dp, border = 3.dp, borderColor = C.Yellow)

/** MM-P15: an icon group's fill, the family's shade in the chosen skin (content, like the loop letters, sits on bakelite). */
fun tileFill(group: String): Color = tileColor(group)

/**
 * MM-P15: the hue a pick-one group's raised block wears when its stops have no icon: the family colour the group was
 * given (pink for the note mode switch, purple for a place switch...). Yellow is the old "on" colour, not Transport, so it
 * gives none: the block stays bakelite and the cream outline says picked.
 */
fun pickHue(onColor: Color): Color? = when (onColor) {
    C.Pink, C.Lime, C.Teal, C.Purple, C.Riot -> onColor
    else -> null
}

/** MM-P252: a pick-one stop's word: amber-tinted engraving when picked, plain engraving when not (ink on yellow in Classic). */
fun pickWord(on: Boolean, off: Boolean = false): Color = if (on && off) (if (UiLook.panel) Hw.Engrave else C.Cream)
    else if (UiLook.panel) (if (on) lerp(Hw.Engrave, Hw.Amber, .45f) else Hw.Engrave.copy(alpha = .75f)) else if (on) ink(C.Yellow) else C.Cream

/**
 * MM-DS8 (Dec 29): the rim of a picked stop that means off. Pewter (the bezel metal, Hw.Metal), not cream: it reads
 * "this is the pick" without the cream that goes with a lit lamp.
 */
val OFF_RIM = Hw.Metal

/** MM-DS8: the words that mean a pick-one stop is the off choice. */
private val OFF_WORDS = setOf("off", "none", "nothing", "no", "shut", "bypass")
fun isOffWord(word: String): Boolean = word.trim().lowercase() in OFF_WORDS

/** MM-DS8: whether a picked stop's lamp is lit, for the big test (a picked Off keeps its lamp dark). */
val LampLit = androidx.compose.ui.semantics.SemanticsPropertyKey<Boolean>("LampLit")
var androidx.compose.ui.semantics.SemanticsPropertyReceiver.lampLit by LampLit

/** MM-P15: picked is brighter and raised with a cream outline (never a coloured one). */
fun Modifier.pickedOutline(rim: Color = C.Cream): Modifier = if (!UiFlags.s2Colors) this else this.drawWithContent {
    drawContent()
    val w = 2.dp.toPx()
    drawRoundRect(rim, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(7.dp.toPx()), style = Stroke(w))
}

/** Words on a filled tile cap: dark on yellow and teal, cream on the darker tiles. */
fun capInk(tile: Color): Color = if (tile.luminance() > .45f) Color(0xFF1A1613) else Color(0xFFF6EBD6)

/**
 * MM-P209 (Dec 23): a pick-one group as the one milled slider (the Nov 22 rule "pick-one groups are sliders", never a
 * row of keys with lamps). Each stop is its word, its tag and what picking it does; [picked] is -1 when none is.
 */
@Composable
fun PickRow(stops: List<Triple<String, String, () -> Unit>>, picked: Int, modifier: Modifier = Modifier, tag: String? = null,
            icons: List<String?>? = null, onColor: Color = C.Yellow, enabled: Boolean = true, slim: Boolean = false) {
    PickSlider(stops.mapIndexed { i, s -> s.first to icons?.getOrNull(i) }, picked, { i -> stops.getOrNull(i)?.third?.invoke() }, modifier,
        tags = stops.map { it.second }, tag = tag, onColor = onColor, enabled = enabled, icons = icons != null, slim = slim)
}

/**
 * MM-P209 (Dec 23): the one delete rule. A danger key (Record red, it bites) says what goes. When Undo can bring it back
 * ([undoable]) one tap does it and the Undo toast follows, no question. When nothing can bring it back (a mess file, a
 * Workbench sound, a note, an online mess) the first tap turns the same key into "Sure?" and the second does it; left
 * alone for three seconds it goes back. No other wording ("Really toss it?" is gone).
 */
@Composable
fun DangerKey(text: String, onConfirm: () -> Unit, modifier: Modifier = Modifier, undoable: Boolean = false, tag: String? = null,
              small: Boolean = true, tight: Boolean = false, icon: String? = null, enabled: Boolean = true, grid: Boolean = false) {
    var sure by remember(tag ?: text) { mutableStateOf(false) }
    if (sure) androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(3000); sure = false }
    Btn(if (sure) "Sure?" else text, { if (undoable || sure) { sure = false; onConfirm() } else sure = true }, modifier, small = small, tight = tight,
        tier = Tier.Danger, tag = tag, icon = icon, enabled = enabled, grid = grid)
}

/** MM-DS9 (Dec 30): a [KeyGrid] cell's height in real dp, its lip included. */
const val KEY_GRID_H = 44f
/** MM-DS9: the gap between [KeyGrid] cells, both ways. */
val KEY_GRID_GAP = 4.dp

/**
 * MM-DS9 (Dec 30): a row of keys in equal cells, the drawing over the word, 44 real dp tall, 4 dp apart (the Sample
 * sheet's keys under the wave, the Edit tray's Mute, Solo and Route). Each key is drawn by [key] with the modifier its
 * cell gives it (pass it to the key, and `grid = true`). A cell is never under the 44 dp key floor: when the row cannot
 * give every key 44 dp the keys wrap into even rows (7 on a 344 dp phone: 4 and 3), the cells keeping one width.
 */
@Composable
fun KeyGrid(count: Int, modifier: Modifier = Modifier, tag: String? = null, key: @Composable (Int, Modifier) -> Unit) {
    if (count <= 0) return
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth().then(if (tag != null) Modifier.tagged(tag) else Modifier)) {
        val (rows, cols) = keyGridShape(count, maxWidth.value, (Floor.KEY * UiLook.big).rdp.value, KEY_GRID_GAP.value)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KEY_GRID_GAP)) {
            for (r in 0 until rows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KEY_GRID_GAP)) {
                for (c in 0 until cols) {
                    val i = r * cols + c
                    val cell = Modifier.weight(1f).height((KEY_GRID_H * UiLook.big).rdp)
                    if (i < count) key(i, cell) else Spacer(cell)
                }
            }
        }
    }
}

/** MM-DS9: rows and columns for [count] keys in [width] dp with cells of at least [floor] dp and [gap] dp between (even rows). */
fun keyGridShape(count: Int, width: Float, floor: Float, gap: Float): Pair<Int, Int> {
    val fits = ((width + gap + .01f) / (floor + gap)).toInt().coerceIn(1, maxOf(1, count))
    val rows = (count + fits - 1) / fits
    return rows to (count + rows - 1) / rows
}
