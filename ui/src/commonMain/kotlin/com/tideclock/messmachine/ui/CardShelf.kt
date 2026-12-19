package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.SoundCards
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * MM-P76 (Dec 13, Tyler accepted the design review): the Card Shelf. On the Play page only, the space under the pads
 * (kept free in MM-P1) shows the picked pad's Sound Card: a creature drawn in Tyler's pen from the sound's own shape,
 * its element, note, rarity and four stats. Tap it to flip to the sound picture. Its pull bar shrinks it to one line.
 * A sheet opened there (the FX panel, a Padiano) takes its place; it comes back when that closes. It only shows: no
 * control lives on it.
 */

/**
 * MM-P129 (Dec 19, Tyler: "the design is too kitty... for now, let's hide the sound cards"): the shelf is off on Play
 * and its Settings switch is hidden until the cards are redrawn (that redesign goes to Tyler as a proposal first). The
 * cards themselves are still measured and kept, so the Hunt and aRPGio keep working. Turn this back on to bring it back.
 */
const val CARD_SHELF_SHOWN = false

/** The site's element colours (content, so they sit outside the key families). */
fun elementColor(e: SoundCards.Element): Color = when (e) {
    SoundCards.Element.MUD -> Color(0xFFFF4A2E)
    SoundCards.Element.BONE -> Color(0xFFFFF4E2)
    SoundCards.Element.FLESH -> Color(0xFFFF4FA3)
    SoundCards.Element.GLASS -> Color(0xFF00BEB4)
    SoundCards.Element.STATIC -> Color(0xFFFFD23F)
}

@Composable
fun CardShelf(state: AppState) {
    val key = state.selKey()
    if (key.isEmpty() || com.tideclock.messmachine.engine.Project.isSynth(key)) return
    @Suppress("UNUSED_VARIABLE") val v = state.sheetV
    @Suppress("UNUSED_VARIABLE") val cv = state.careerV
    val card = state.cardFor(key)
    val name = state.shortOf(key).ifEmpty { state.lib.titleOf(key) }
    Column(Modifier.fillMaxWidth().widthIn(max = 560.rdp).padding(top = 14.dp).tagged("card-shelf")) {
        PullBar(state, "card", "Sound card")
        if (card == null) { Note("MEASURING ${name.uppercase()}…", color = C.Dim, modifier = Modifier.padding(start = 16.dp, top = 4.dp)); return@Column }
        val col = elementColor(card.element)
        if (state.sheetSize("card") == 0) {
            // the strip: one line
            T("${name.uppercase()} · ${card.element.title.uppercase()} · ${card.note} · POW ${card.pow} GUT ${card.gut} SPD ${card.spd} WRD ${card.wrd}",
                size = 11.sp, color = col, lines = 1, family = Mono, spacing = .04.em, modifier = Modifier.padding(horizontal = 16.dp).tagged("card-strip"))
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).sticker(PenPaper, shadow = 3.dp, border = 2.dp, borderColor = PenInk)
                .clickable { state.flipCard() }.tagged("card-face").semantics { contentDescription = "Sound card for $name, tap to flip" }
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(118.dp)) {
                if (state.cardBack) Canvas(Modifier.size(118.dp).tagged("card-back")) { soundPicture(card) }
                else Canvas(Modifier.size(118.dp).tagged("card-front")) { creature(card, col) }
            }
            Column(Modifier.weight(1f)) {
                T(name.uppercase(), size = 14.sp, color = PenInk, lines = 2, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal)
                T("${card.element.title.uppercase()} · ${card.note} · ${card.rarity.uppercase()}", size = 10.sp, color = PenInk.copy(alpha = .75f), lines = 1, family = Mono,
                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp).tagged("card-kind"))
                // MM-P78: in Hunt, stats grow 3 a card level (capped at 130) and the card shows its level and sockets
                val cl = if (state.huntMode) state.career.cardLevelOf(key) else 1
                if (state.huntMode) T("CARD LEVEL $cl · ${com.tideclock.messmachine.engine.Hunt.sockets(cl)} FX SOCKETS", size = 9.5.sp, color = Color(0xFF6A3DB0), lines = 1, family = Mono, modifier = Modifier.padding(bottom = 4.dp).tagged("card-level"))
                for ((stat, n) in listOf("POW" to card.pow, "GUT" to card.gut, "SPD" to card.spd, "WRD" to card.wrd)) StatBar(stat, com.tideclock.messmachine.engine.Hunt.grown(n, cl).coerceAtMost(99), col, stat == card.top)
                T(card.ability.first.uppercase() + ": " + card.ability.second, size = 9.5.sp, color = PenInk, lines = 2, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun StatBar(stat: String, n: Int, col: Color, top: Boolean) {
    Row(Modifier.fillMaxWidth().height(16.dp).tagged("card-stat-$stat"), verticalAlignment = Alignment.CenterVertically) {
        T(stat, size = 9.5.sp, color = PenInk, lines = 1, family = Mono, modifier = Modifier.width(30.dp))
        Canvas(Modifier.weight(1f).height(9.dp)) {
            drawRect(PenInk.copy(alpha = .12f))
            drawRect(if (top) col else col.copy(alpha = .7f), size = Size(size.width * n / 99f, size.height))
            drawRect(PenInk, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        T("$n", size = 9.5.sp, color = PenInk, lines = 1, family = Mono, modifier = Modifier.padding(start = 6.dp).width(22.dp))
    }
}

/**
 * The creature, in Tyler's pen: a body whose outline bulges where the sound is loud (the card's 48-point shape), filled
 * with its element's colour, eyes by how weird it is (WRD), teeth by how hard it hits (POW). Flat fills and pen lines
 * only: the smooth gradient glow crashed the test phone (runs 293, 297, 304).
 */
fun DrawScope.creature(card: SoundCards.Card, col: Color) {
    val cx = size.width / 2; val cy = size.height / 2; val r = size.minDimension * .44f
    val pen = size.minDimension * .028f
    val seed = card.midi * 31 + card.pow
    val pts = (0 until 48).map { i ->
        val a = i / 48f * 2f * PI.toFloat() - PI.toFloat() / 2
        val k = .58f + .42f * card.shape[i]
        Offset(cx + cos(a) * r * k, cy + sin(a) * r * k)
    }
    val body = shakyPath(pts, pen * .6f, seed)
    drawPath(body, col)
    penInk(body, pen)
    // eyes: one plain, two odd, three weird
    val eyes = when { card.wrd >= 67 -> 3; card.wrd >= 34 -> 2; else -> 1 }
    val er = r * .17f
    for (e in 0 until eyes) {
        val ex = cx + (e - (eyes - 1) / 2f) * er * 2.3f; val ey = cy - r * .2f
        val ring = shakyPath(ellipsePts(ex, ey, er, er, 16), pen * .3f, seed + 40 + e)
        drawPath(ring, PenPaper); penInk(ring, pen * .8f)
        drawCircle(PenInk, er * .42f, Offset(ex + er * .15f, ey + er * .1f))
    }
    // the mouth: a dark grin with teeth by POW
    val mw = r * .9f; val my = cy + r * .32f
    val mouth = Path().apply { moveTo(cx - mw / 2, my); quadraticTo(cx, my + r * .42f, cx + mw / 2, my); close() }
    drawPath(mouth, PenMouth); penInk(mouth, pen * .8f)
    val teeth = 2 + card.pow / 20
    for (t in 0 until teeth) {
        val tx = cx - mw / 2 + mw * (t + .5f) / teeth; val tw = mw / teeth * .36f
        drawPath(Path().apply { moveTo(tx - tw, my); lineTo(tx + tw, my); lineTo(tx, my + r * .13f); close() }, PenPaper)
    }
}

/** The card's back: the sound picture, low notes at the bottom, in the site's spectrogram colours. */
fun DrawScope.soundPicture(card: SoundCards.Card) {
    val w = SoundCards.PIC_W; val h = SoundCards.PIC_H
    val cw = size.width / w; val ch = size.height / h
    drawRect(Color(0xFF18161A))
    val pal = listOf(Color(0xFF18161A), Color(0xFF461E6E), Color(0xFFFF4FA3), Color(0xFFFFD23F), Color(0xFFFFFAEB))
    for (x in 0 until w) for (y in 0 until h) {
        val t = card.pic[y * w + x]; if (t < .02f) continue
        val u = (t.coerceIn(0f, .9999f) * 4f); val i = u.toInt(); val f = u - i
        drawRect(lerp(pal[i], pal[i + 1], f), Offset(x * cw, size.height - (y + 1) * ch), Size(cw + .5f, ch + .5f))
    }
    drawRect(PenInk, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
}
