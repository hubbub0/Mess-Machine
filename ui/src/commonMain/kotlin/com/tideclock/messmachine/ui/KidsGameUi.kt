package com.tideclock.messmachine.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Kids
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * MM-P127 (Tyler: "a game mode for the kids where it's teaching them to write a song by playing the game... four songs
 * that a kid makes... maybe a start level or something with his face on it"): the start screen and the sticker card.
 * MM-P128 (Tyler: "I think these guys should probably be in the kid mode too"): one synth creature at a time, full
 * size, drawn by the synth's own body (SynthObjects.kt) exactly as on the Synth tab.
 * Built for a small child: pictures and numbers do the work, the words are short, the FAQ guy says the song steps.
 * Dec 22 (Tyler: "make that game mode clear, that it's not just a tutorial... definitely have some rewards... leveling up
 * your account, your character"): eight levels on the path, "LEVEL 3 OF 8" in big letters, and the kid's buddy, who
 * gets one thing per level made (a star, a ghost pal, a bow tie, drumsticks, shades, a mic, horns, a crown).
 */

private val GAME_INK = Color(0xFF1A1414)
private val GAME_COLORS = listOf(Color(0xFFFF8A3D), Color(0xFF4FD8C4), Color(0xFFB98CFF), Color(0xFFFFD447))

/**
 * One level's picture: 1 a drum, 2 a ghost, 3 a chord, 4 a box to drum on, 5 a lightning bolt (FX), 6 one long note,
 * 7 a creature with horns, 8 a crown.
 */
private fun DrawScope.levelPicture(n: Int, col: Color) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f; val cy = h / 2f
    when (n) {
        1 -> songPicture(1, col)
        2 -> ghostFace(false, false, false, col)
        3 -> songPicture(3, col)
        4 -> drumTip("kick", false, false)
        5 -> {
            val bolt = Path().apply { moveTo(cx + s * .08f, cy - s * .42f); lineTo(cx - s * .22f, cy + s * .06f); lineTo(cx - s * .02f, cy + s * .06f); lineTo(cx - s * .12f, cy + s * .44f); lineTo(cx + s * .24f, cy - s * .08f); lineTo(cx + s * .04f, cy - s * .08f); close() }
            drawPath(bolt, C.Yellow); drawPath(bolt, GAME_INK, style = Stroke(s * .035f))
        }
        6 -> songPicture(2, col)
        7 -> {
            for (e in listOf(-1f, 1f)) drawPath(Path().apply { moveTo(cx + e * s * .2f, cy - s * .12f); lineTo(cx + e * s * .3f, cy - s * .44f); lineTo(cx + e * s * .06f, cy - s * .2f); close() }, GAME_INK)
            drawCircle(col, s * .3f, Offset(cx, cy + s * .08f)); drawCircle(GAME_INK, s * .3f, Offset(cx, cy + s * .08f), style = Stroke(s * .035f))
            for (e in listOf(-1f, 1f)) { drawCircle(Color.White, s * .07f, Offset(cx + e * s * .11f, cy + s * .02f)); drawCircle(GAME_INK, s * .032f, Offset(cx + e * s * .11f + s * .01f, cy + s * .03f)) }
            drawArc(GAME_INK, 0f, 180f, true, Offset(cx - s * .12f, cy + s * .14f), Size(s * .24f, s * .14f))
        }
        else -> crown(Offset(cx, cy + s * .1f), s * .8f)
    }
}

/** A gold crown, [wid] wide, its band's middle at [c]. */
private fun DrawScope.crown(c: Offset, wid: Float) {
    val s = wid
    val p = Path().apply {
        moveTo(c.x - s * .4f, c.y + s * .12f); lineTo(c.x - s * .46f, c.y - s * .3f); lineTo(c.x - s * .2f, c.y - s * .08f); lineTo(c.x, c.y - s * .38f)
        lineTo(c.x + s * .2f, c.y - s * .08f); lineTo(c.x + s * .46f, c.y - s * .3f); lineTo(c.x + s * .4f, c.y + s * .12f); close()
    }
    drawPath(p, Color(0xFFFFD447)); drawPath(p, GAME_INK, style = Stroke(s * .05f))
    for (k in -1..1) drawCircle(KID_GEMS[k + 1], s * .05f, Offset(c.x + k * s * .2f, c.y + s * .02f))
}
private val KID_GEMS = listOf(Color(0xFFFF5A5A), Color(0xFF4FD8C4), Color(0xFFB98CFF))

/** The old four song pictures (1 a drum, 2 one note, 3 a chord, 4 a creature with a crown), used by the level pictures. */
private fun DrawScope.songPicture(n: Int, col: Color) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f; val cy = h / 2f
    when (n) {
        1 -> {
            drawRect(col, Offset(cx - s * .28f, cy - s * .1f), Size(s * .56f, s * .32f))
            drawOval(androidx.compose.ui.graphics.lerp(col, Color.White, .5f), Offset(cx - s * .28f, cy - s * .2f), Size(s * .56f, s * .2f))
            drawOval(GAME_INK, Offset(cx - s * .28f, cy - s * .2f), Size(s * .56f, s * .2f), style = Stroke(s * .035f))
            drawRect(GAME_INK, Offset(cx - s * .28f, cy - s * .1f), Size(s * .56f, s * .32f), style = Stroke(s * .035f))
            for (k in 0 until 4) drawLine(GAME_INK, Offset(cx - s * .28f + k * s * .19f, cy - s * .1f), Offset(cx - s * .2f + k * s * .16f, cy + s * .22f), s * .02f)
            drawLine(GAME_INK, Offset(cx - s * .34f, cy - s * .42f), Offset(cx - s * .06f, cy - s * .16f), s * .045f, StrokeCap.Round)
            drawLine(GAME_INK, Offset(cx + s * .34f, cy - s * .42f), Offset(cx + s * .06f, cy - s * .16f), s * .045f, StrokeCap.Round)
        }
        2 -> {
            drawOval(col, Offset(cx - s * .2f, cy + s * .08f), Size(s * .28f, s * .2f))
            drawOval(GAME_INK, Offset(cx - s * .2f, cy + s * .08f), Size(s * .28f, s * .2f), style = Stroke(s * .035f))
            drawLine(GAME_INK, Offset(cx + s * .07f, cy + s * .16f), Offset(cx + s * .07f, cy - s * .36f), s * .045f)
            val flag = Path().apply { moveTo(cx + s * .07f, cy - s * .36f); quadraticTo(cx + s * .32f, cy - s * .24f, cx + s * .2f, cy - s * .04f) }
            drawPath(flag, GAME_INK, style = Stroke(s * .045f, cap = StrokeCap.Round))
        }
        3 -> {
            val stemX = cx + s * .14f
            drawLine(GAME_INK, Offset(stemX, cy - s * .38f), Offset(stemX, cy + s * .26f), s * .045f)
            for (k in 0 until 3) {
                val c = Offset(cx + (if (k == 1) -s * .08f else 0f), cy + s * (.24f - .2f * k))
                drawOval(GAME_COLORS[k], Offset(c.x - s * .16f, c.y - s * .08f), Size(s * .32f, s * .16f))
                drawOval(GAME_INK, Offset(c.x - s * .16f, c.y - s * .08f), Size(s * .32f, s * .16f), style = Stroke(s * .03f))
            }
        }
        else -> {
            drawCircle(col, s * .3f, Offset(cx, cy + s * .08f))
            drawCircle(GAME_INK, s * .3f, Offset(cx, cy + s * .08f), style = Stroke(s * .035f))
            val crown = Path().apply {
                moveTo(cx - s * .22f, cy - s * .16f); lineTo(cx - s * .26f, cy - s * .42f); lineTo(cx - s * .1f, cy - s * .28f); lineTo(cx, cy - s * .46f)
                lineTo(cx + s * .1f, cy - s * .28f); lineTo(cx + s * .26f, cy - s * .42f); lineTo(cx + s * .22f, cy - s * .16f); close()
            }
            drawPath(crown, Color(0xFFFFD447)); drawPath(crown, GAME_INK, style = Stroke(s * .03f))
            for (e in listOf(-1f, 1f)) { drawCircle(Color.White, s * .07f, Offset(cx + e * s * .11f, cy + s * .04f)); drawCircle(GAME_INK, s * .032f, Offset(cx + e * s * .11f + s * .01f, cy + s * .05f)) }
            drawArc(GAME_INK, 0f, 180f, true, Offset(cx - s * .12f, cy + s * .14f), Size(s * .24f, s * .14f))
        }
    }
}

/**
 * A level's number in a round yellow badge, as on the map's stops. Fix list D9: the locked keys on the board (ghosts,
 * the FX jar, the chord key) wear the same badge beside their padlock, so a kid who cannot read matches the key to
 * the map's stop.
 */
@Composable
internal fun LevelBadge(n: Int, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, back: Color = C.Yellow, tag: String? = null) {
    val shape = RoundedCornerShape(size / 2)
    Box(modifier.size(size).clip(shape).background(back).border(if (size < 24.dp) 1.5.dp else 2.dp, C.Ink, shape).then(if (tag != null) Modifier.tagged(tag) else Modifier),
        contentAlignment = Alignment.Center) {
        T("$n", size = (size.value * .5f).sp, color = C.Ink, family = Stencil, lines = 1)
    }
}

/** A padlock, for a song not reached yet. */
internal fun DrawScope.padlock(col: Color) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f; val cy = h / 2f
    drawArc(col, 180f, 180f, false, Offset(cx - s * .16f, cy - s * .3f), Size(s * .32f, s * .36f), style = Stroke(s * .06f))
    drawRoundRect(col, Offset(cx - s * .24f, cy - s * .1f), Size(s * .48f, s * .36f), CornerRadius(s * .06f))
    drawCircle(GAME_INK, s * .05f, Offset(cx, cy + s * .06f))
}

/** A star sticker: a fat five-point star with a face. */
private fun DrawScope.starSticker(c: Offset, r: Float) {
    val p = Path()
    for (k in 0 until 10) {
        val a = -PI.toFloat() / 2 + k * PI.toFloat() / 5
        val rr = if (k % 2 == 0) r else r * .5f
        val pt = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr)
        if (k == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
    }
    p.close()
    drawPath(p, Color(0xFFFFD447)); drawPath(p, GAME_INK, style = Stroke(r * .12f))
    drawCircle(GAME_INK, r * .09f, Offset(c.x - r * .18f, c.y - r * .05f)); drawCircle(GAME_INK, r * .09f, Offset(c.x + r * .18f, c.y - r * .05f))
    drawArc(GAME_INK, 0f, 180f, false, Offset(c.x - r * .18f, c.y + r * .02f), Size(r * .36f, r * .24f), style = Stroke(r * .08f))
}

/** A record on the shelf: grooves round a coloured label with the song's number. */
private fun DrawScope.record(col: Color, back: Boolean) {
    val s = size.minDimension; val c = Offset(size.width / 2, size.height / 2)
    drawCircle(Color(0xFF0E0C0D), s / 2, c)
    for (k in 1..3) drawCircle(Color.White.copy(alpha = .12f), s / 2 * (1f - k * .14f), c, style = Stroke(1.5f))
    drawCircle(col, s * .2f, c)
    if (back) {
        // the mess from before a shelf song was opened: a curled arrow on the label
        drawArc(GAME_INK, 200f, 250f, false, Offset(c.x - s * .11f, c.y - s * .11f), Size(s * .22f, s * .22f), style = Stroke(s * .04f, cap = StrokeCap.Round))
        drawPath(Path().apply { moveTo(c.x - s * .16f, c.y - s * .06f); lineTo(c.x - s * .04f, c.y - s * .08f); lineTo(c.x - s * .11f, c.y + s * .03f); close() }, GAME_INK)
    } else drawCircle(GAME_INK, s * .03f, c)
}

/**
 * The kid's buddy: a round creature who wears one thing for each level made (Kids.REWARDS): 1 a star on its chest, 2 a
 * ghost pal, 3 a bow tie, 4 drumsticks, 5 shades, 6 a mic, 7 horns, 8 a crown. [has] says which levels are made.
 */
internal fun DrawScope.buddy(has: (Int) -> Boolean) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f
    val c = Offset(cx, h * .6f); val r = s * .3f
    if (has(4)) for (e in listOf(-1f, 1f)) {
        // light wood, so they show on the dark page
        drawLine(C.Cream, Offset(cx + e * s * .44f, h * .14f), Offset(cx - e * s * .16f, h * .7f), s * .045f, StrokeCap.Round)
        drawCircle(C.Cream, s * .045f, Offset(cx + e * s * .44f, h * .14f))
    }
    if (has(7)) for (e in listOf(-1f, 1f)) {
        val horn = Path().apply { moveTo(c.x + e * r * .5f, c.y - r * .7f); lineTo(c.x + e * r * .95f, c.y - r * 1.5f); lineTo(c.x + e * r * .1f, c.y - r * .9f); close() }
        drawPath(horn, Color(0xFFFF8A3D)); drawPath(horn, GAME_INK, style = Stroke(s * .025f))
    }
    drawCircle(Color(0xFFB6F04A), r, c)
    drawCircle(GAME_INK, r, c, style = Stroke(s * .03f))
    val ey = c.y - r * .22f
    for (e in listOf(-1f, 1f)) { drawCircle(Color.White, r * .2f, Offset(c.x + e * r * .36f, ey)); drawCircle(GAME_INK, r * .09f, Offset(c.x + e * r * .36f + r * .04f, ey + r * .03f)) }
    if (has(5)) {
        for (e in listOf(-1f, 1f)) drawRoundRect(GAME_INK, Offset(c.x + e * r * .36f - r * .26f, ey - r * .17f), Size(r * .52f, r * .32f), CornerRadius(r * .1f))
        drawLine(GAME_INK, Offset(c.x - r * .12f, ey - r * .06f), Offset(c.x + r * .12f, ey - r * .06f), r * .08f)
    }
    drawArc(GAME_INK, 0f, 180f, true, Offset(c.x - r * .3f, c.y + r * .12f), Size(r * .6f, r * .36f))
    if (has(3)) {
        val by = c.y + r * .82f
        drawPath(Path().apply { moveTo(c.x, by); lineTo(c.x - r * .4f, by - r * .2f); lineTo(c.x - r * .4f, by + r * .2f); close() }, Color(0xFFFF5A5A))
        drawPath(Path().apply { moveTo(c.x, by); lineTo(c.x + r * .4f, by - r * .2f); lineTo(c.x + r * .4f, by + r * .2f); close() }, Color(0xFFFF5A5A))
        drawCircle(GAME_INK, r * .09f, Offset(c.x, by))
    }
    if (has(1)) starSticker(Offset(c.x + r * .55f, c.y + r * .5f), r * .26f)
    if (has(6)) {
        drawLine(GAME_INK, Offset(c.x - r * 1.1f, c.y + r * .5f), Offset(c.x - r * .95f, c.y + r * .05f), s * .03f)
        drawRoundRect(GAME_INK, Offset(c.x - r * 1.08f, c.y - r * .4f), Size(r * .3f, r * .48f), CornerRadius(r * .15f))
    }
    if (has(8)) crown(Offset(c.x, c.y - r * 1.12f), r * 1.2f)
    if (has(2)) inset(w * .74f, h * .02f, 0f, h * .6f) { ghostFace(true, false, false, Color(0xFFB98CFF)) }
}

/**
 * One level's reward: only the thing the buddy gets (index 0 to 7), no body, so it reads at any size (the map's reward
 * squares, Fix list D18, and the level card's prize, Fix list D14).
 */
internal fun DrawScope.rewardIcon(i: Int) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f; val cy = h / 2f
    when (i) {
        0 -> starSticker(Offset(cx, cy), s * .45f)
        1 -> ghostFace(true, false, false, Color(0xFFB98CFF))
        2 -> {
            // a bow tie
            for (e in listOf(-1f, 1f)) {
                val p = Path().apply { moveTo(cx, cy); lineTo(cx + e * s * .44f, cy - s * .24f); lineTo(cx + e * s * .44f, cy + s * .24f); close() }
                drawPath(p, Color(0xFFFF5A5A)); drawPath(p, GAME_INK, style = Stroke(s * .05f))
            }
            drawCircle(GAME_INK, s * .1f, Offset(cx, cy))
        }
        3 -> for (e in listOf(-1f, 1f)) {
            // drumsticks, crossed
            drawLine(GAME_INK, Offset(cx + e * s * .4f, cy - s * .4f), Offset(cx - e * s * .34f, cy + s * .4f), s * .14f, StrokeCap.Round)
            drawLine(C.Cream, Offset(cx + e * s * .4f, cy - s * .4f), Offset(cx - e * s * .34f, cy + s * .4f), s * .08f, StrokeCap.Round)
            drawCircle(C.Cream, s * .08f, Offset(cx + e * s * .4f, cy - s * .4f)); drawCircle(GAME_INK, s * .08f, Offset(cx + e * s * .4f, cy - s * .4f), style = Stroke(s * .03f))
        }
        4 -> {
            // shades
            for (e in listOf(-1f, 1f)) drawRoundRect(GAME_INK, Offset(cx + e * s * .24f - s * .2f, cy - s * .13f), Size(s * .4f, s * .28f), CornerRadius(s * .08f))
            drawLine(GAME_INK, Offset(cx - s * .08f, cy - s * .05f), Offset(cx + s * .08f, cy - s * .05f), s * .07f)
            for (e in listOf(-1f, 1f)) drawLine(Color.White.copy(alpha = .5f), Offset(cx + e * s * .24f - s * .1f, cy - s * .06f), Offset(cx + e * s * .24f - s * .02f, cy - s * .1f), s * .04f, StrokeCap.Round)
        }
        5 -> {
            // a mic on its stand
            drawLine(GAME_INK, Offset(cx, cy + s * .08f), Offset(cx, cy + s * .42f), s * .07f)
            drawLine(GAME_INK, Offset(cx - s * .2f, cy + s * .42f), Offset(cx + s * .2f, cy + s * .42f), s * .07f, StrokeCap.Round)
            drawRoundRect(Color(0xFF9A9A9A), Offset(cx - s * .15f, cy - s * .42f), Size(s * .3f, s * .5f), CornerRadius(s * .15f))
            drawRoundRect(GAME_INK, Offset(cx - s * .15f, cy - s * .42f), Size(s * .3f, s * .5f), CornerRadius(s * .15f), style = Stroke(s * .05f))
            for (k in 1..3) drawLine(GAME_INK, Offset(cx - s * .1f, cy - s * .42f + k * s * .1f), Offset(cx + s * .1f, cy - s * .42f + k * s * .1f), s * .025f)
        }
        6 -> for (e in listOf(-1f, 1f)) {
            // horns
            val horn = Path().apply { moveTo(cx + e * s * .1f, cy + s * .3f); lineTo(cx + e * s * .44f, cy - s * .42f); lineTo(cx + e * s * .4f, cy + s * .3f); close() }
            drawPath(horn, Color(0xFFFF8A3D)); drawPath(horn, GAME_INK, style = Stroke(s * .05f))
        }
        else -> crown(Offset(cx, h * .58f), s * .9f)
    }
}

/**
 * MM-P127, Dec 22: the start screen. The FAQ guy and the kid's buddy, LEVEL n OF 8 and the eight rewards, eight levels
 * on a winding path (made ones wear a star, the next one breathes, later ones are locked, each with its number), and
 * the shelf of songs made so far. A level made already can be played again.
 */
@Composable
fun BoxScope.KidsMap(state: AppState) {
    val kp = state.kidsPlus
    val pulse by rememberInfiniteTransition(label = "map").animateFloat(0f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "mapp")
    val lv = kp.level
    Box(Modifier.fillMaxSize().background(C.Paper).pointerInput(Unit) { detectTapGestures { } }.tagged("kids-map-screen")) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // back to the board: a little board of pads
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(C.Ink).border(3.dp, C.Lime, RoundedCornerShape(16.dp))
                    .clickable { kp.closeMap() }.tagged("kids-map-close"), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(40.dp)) {
                        val c = size.width / 4
                        for (r in 0 until 2) for (k in 0 until 4) drawRoundRect(GAME_COLORS[(r * 4 + k) % 4], Offset(k * c + 2f, r * c * 1.6f + size.height * .14f), Size(c - 4f, c * 1.4f), CornerRadius(4f))
                    }
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FaqGuy(lv, size = 64.dp)
                        Canvas(Modifier.size(104.dp).tagged("kids-buddy")) { buddy { kp.done(it) } }
                    }
                    T(if (lv > Kids.LEVELS) "ALL 8 DONE!" else "LEVEL $lv OF ${Kids.LEVELS}", size = 22.sp, color = C.Yellow, family = Stencil, lines = 1, modifier = Modifier.tagged("kids-level-count"))
                    // the eight rewards: lit when won, a padlock until then. Fix list D18: 32 dp squares in two rows of four,
                    // each drawing only its prize, so a kid can tell the shades from the mic
                    for (row in 0 until 2) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in row * 4 until row * 4 + 4) Box(Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)).background(if (kp.done(i + 1)) C.Card else C.Ink).tagged("kids-reward-$i")) {
                            Canvas(Modifier.fillMaxSize().padding(3.dp)) { if (kp.done(i + 1)) rewardIcon(i) else padlock(C.Dim) }
                        }
                    }
                }
                Box(Modifier.size(64.dp))
            }
            // the path: eight stops winding down the page
            BoxWithConstraints(Modifier.fillMaxWidth().height(780.dp)) {
                val stop = 84.dp
                val xs = listOf(.22f, .72f, .3f, .78f, .24f, .7f, .32f, .74f)
                val ys = List(Kids.LEVELS) { (it + .5f) / Kids.LEVELS }
                val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
                Canvas(Modifier.fillMaxSize()) {
                    val pts = xs.indices.map { Offset(wPx * xs[it], hPx * ys[it]) }
                    val p = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (k in 1 until pts.size) { val a = pts[k - 1]; val b = pts[k]; cubicTo(a.x, (a.y + b.y) / 2, b.x, (a.y + b.y) / 2, b.x, b.y) }
                    }
                    drawPath(p, C.Dim, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f))))
                }
                for (k in 0 until Kids.LEVELS) {
                    val n = k + 1
                    val done = kp.done(n)
                    val next = !done && kp.canPlay(n)
                    val col = GAME_COLORS[k % GAME_COLORS.size]
                    Box(Modifier.offset(x = maxWidth * xs[k] - stop / 2, y = maxHeight * ys[k] - stop / 2).size(stop)) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(42.dp)).background(if (done || next) col else C.Ink)
                            .border(if (next) (4f + pulse * 4f).dp else 3.dp, if (next) C.Lime else C.Ink, RoundedCornerShape(42.dp))
                            .clickable { kp.startSong(n) }.tagged("kids-song-$n"), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize().padding(14.dp)) { if (done || next) levelPicture(n, androidx.compose.ui.graphics.lerp(col, Color.White, .4f)) else padlock(C.Dim) }
                            if (done) Canvas(Modifier.fillMaxSize()) { starSticker(Offset(size.width * .8f, size.height * .2f), size.minDimension * .2f) }
                        }
                        // the level's number, always, so "level 4" is something a kid can point at
                        LevelBadge(n, 28.dp, Modifier.align(Alignment.TopStart), if (done || next) C.Yellow else C.Dim)
                    }
                }
            }
            // the shelf: each level's song is kept; tap one to hear it
            if ((0..Kids.LEVELS).any { kp.onShelf(it) }) {
                T("YOUR SONGS", size = 14.sp, color = C.Cream, family = Stencil, lines = 1)
                for (row in listOf(1..4, 5..8)) if (row.any { kp.onShelf(it) }) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (n in row) if (kp.onShelf(n)) Box(Modifier.size(64.dp).clickable { kp.playShelf(n) }.tagged("kids-shelf-$n")) {
                        Canvas(Modifier.fillMaxSize()) { record(GAME_COLORS[(n - 1) % GAME_COLORS.size], false) }
                        T("$n", size = 12.sp, color = GAME_INK, modifier = Modifier.align(Alignment.Center))
                    }
                }
                if (kp.onShelf(0)) Box(Modifier.size(52.dp).clickable { kp.playShelf(0) }.tagged("kids-shelf-back")) {
                    Canvas(Modifier.fillMaxSize()) { record(C.Cream, true) }
                }
            }
            T(" ", size = 20.sp)
        }
    }
}

/**
 * MM-P127, Dec 22: a level is made. A star with the level's number, the buddy wearing what it just got, what the level
 * opened (glowing, it glows on the board too until touched), and which level is next.
 */
@Composable
fun BoxScope.KidsYay(state: AppState) {
    val kp = state.kidsPlus
    val n = kp.yay
    val pulse by rememberInfiniteTransition(label = "yay").animateFloat(0f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "yayp")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .78f)).pointerInput(Unit) { detectTapGestures { } }.tagged("kids-yay"), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 380.dp).padding(16.dp).background(C.Ink, RoundedCornerShape(20.dp)).border(4.dp, C.Yellow, RoundedCornerShape(20.dp)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { starSticker(Offset(size.width / 2, size.height / 2), size.minDimension * (.44f + pulse * .04f)) }
                    T("$n", size = 24.sp, color = GAME_INK, modifier = Modifier.padding(top = 38.dp))
                }
                // the buddy wearing everything won so far
                Canvas(Modifier.size(104.dp).tagged("kids-yay-buddy")) { buddy { kp.done(it) } }
                // Fix list D14: what was just won, big and breathing, so "you got drumsticks" is plain without words
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)).background(C.Card).border((3f + pulse * 4f).dp, C.Lime, RoundedCornerShape(20.dp))
                    .tagged("kids-yay-prize"), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding((12f - pulse * 4f).dp)) { rewardIcon(n - 1) }
                }
            }
            T(if (n == Kids.LEVELS) "ALL 8 LEVELS!" else "LEVEL $n DONE!", size = 26.sp, color = C.Yellow, family = Stencil, lines = 1)
            val opened = kp.opensAfter(n)
            if (kp.yayNew && opened != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Fix list D14: the NEW! tile is the key as the board draws it (BoardKeyPicture), so the kid knows where to tap
                Box(Modifier.size(88.dp).border((4f + pulse * 4f).dp, C.Lime, RoundedCornerShape(20.dp)).padding(4.dp).tagged("kids-yay-new-$opened")) {
                    BoardKeyPicture(opened, Modifier.fillMaxSize().tagged("kids-yay-new"))
                }
                T("NEW!", size = 26.sp, color = C.Lime, family = Stencil, lines = 1)
            }
            if (n < Kids.LEVELS) T("NEXT: LEVEL ${n + 1}", size = 14.sp, color = C.Cream, family = Stencil, lines = 1, modifier = Modifier.tagged("kids-yay-next"))
            FaqGuy("yay$n", size = 56.dp)
            // OK: a big green tick
            Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF34E06A)).border(3.dp, GAME_INK, RoundedCornerShape(18.dp))
                .clickable { kp.closeYay() }.tagged("kids-yay-ok"), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(48.dp)) {
                    val p = Path().apply { moveTo(size.width * .14f, size.height * .54f); lineTo(size.width * .42f, size.height * .8f); lineTo(size.width * .88f, size.height * .2f) }
                    drawPath(p, GAME_INK, style = Stroke(size.width * .14f, cap = StrokeCap.Round))
                }
            }
        }
    }
}

/**
 * MM-P128: one synth creature, full size, in the pad area. Its body is the Synth tab's own (drag a part up or down to
 * change the sound) and the keys under it play it. The arrows step to the next Music creature; the X goes back.
 */
@Composable
fun KidsCreature(state: AppState) {
    val kp = state.kidsPlus
    val pad = kp.piano()
    val sp = state.project.synth(state.project.kit.getOrNull(pad))
    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(C.Paper).border(3.dp, C.Lime, RoundedCornerShape(18.dp)).padding(6.dp).tagged("kids-creature"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ArrowKey(true, Modifier.width(64.dp).fillMaxHeight()) { kp.nextCreature(-1) }
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(kidLookOf(state, pad).color), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(44.dp)) { drawKidLook(kidLookOf(state, pad), false) }
            }
            ArrowKey(false, Modifier.width(64.dp).fillMaxHeight()) { kp.nextCreature(1) }
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)).background(C.Ink).clickable { kp.switchCreature() }.tagged("kids-creature-close"), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(22.dp)) {
                    drawLine(C.Cream, Offset.Zero, Offset(size.width, size.height), 5f, StrokeCap.Round)
                    drawLine(C.Cream, Offset(size.width, 0f), Offset(0f, size.height), 5f, StrokeCap.Round)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (sp != null && hasBody(sp.kind)) SynthBody(state, pad, sp)
        }
    }
}

/** A big arrow key: left or right. */
@Composable
private fun ArrowKey(left: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(C.Ink).border(2.dp, C.Lime, RoundedCornerShape(12.dp)).clickable { onTap() }
        .tagged(if (left) "kids-creature-prev" else "kids-creature-next"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(28.dp)) {
            val w = size.width; val h = size.height
            val p = if (left) Path().apply { moveTo(w * .7f, h * .1f); lineTo(w * .25f, h * .5f); lineTo(w * .7f, h * .9f) }
            else Path().apply { moveTo(w * .3f, h * .1f); lineTo(w * .75f, h * .5f); lineTo(w * .3f, h * .9f) }
            drawPath(p, C.Lime, style = Stroke(w * .16f, cap = StrokeCap.Round))
        }
    }
}
