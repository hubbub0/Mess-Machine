package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState

/*
 * Night run, Dec 7, stage 1: the return-to-play key (home-play) and the ladybug on the Menu key (MM-P18).
 */

/** The start card's three lines (MM-P4, Dec 7: they name only keys the New layout's bar has). */
val START_LINES = listOf(
    "Tap a pad. It plays. Tap a few at once.",
    "Press Play. The beat starts looping.",
    "Flick a pad up for its settings.",
)

/** The word under the return-to-play key. Tyler asked for something that reads as escape and play at once. */
const val HOME_WORD = "Bail"

/**
 * The return-to-play glyph (Dec 5, Tyler: "a button that looks like both escape and play at the same time, like stop
 * and go"): an X whose right arms run into a play triangle, one shape. Drawn in [ink] with a pale edge for the panel's
 * engraved look.
 */
fun DrawScope.homePlayGlyph(ink: Color, edge: Color?) {
    val w = size.minDimension
    val ox = (size.width - w) / 2f; val oy = (size.height - w) / 2f
    fun p(x: Float, y: Float) = Offset(ox + x * w, oy + y * w)
    val stroke = w * .15f
    // the play triangle, its flat side where the X's arms land
    val tri = Path().apply { moveTo(p(.44f, .2f).x, p(.44f, .2f).y); lineTo(p(.94f, .5f).x, p(.94f, .5f).y); lineTo(p(.44f, .8f).x, p(.44f, .8f).y); close() }
    if (edge != null) {
        drawPath(tri, edge, style = Stroke(width = stroke * .5f))
        drawLine(edge, p(.07f, .22f), p(.47f, .78f), strokeWidth = stroke * 1.3f, cap = StrokeCap.Round)
        drawLine(edge, p(.07f, .78f), p(.47f, .22f), strokeWidth = stroke * 1.3f, cap = StrokeCap.Round)
    }
    drawPath(tri, ink)
    // the X: its right ends meet the triangle's two back corners, so the escape and the go are one mark
    drawLine(ink, p(.07f, .22f), p(.47f, .78f), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(ink, p(.07f, .78f), p(.47f, .22f), strokeWidth = stroke, cap = StrokeCap.Round)
}

/**
 * The return-to-play key at the far right of the bottom bar, right of Sounds (decided Dec 5, reaffirmed Dec 7). One
 * tap closes everything open and lands on the Play surface (AppState.homeToPlay). It does nothing while locked.
 */
@Composable
fun HomePlayKey(state: AppState, modifier: Modifier = Modifier) {
    val free = !state.locked
    val desc = Modifier.semantics { contentDescription = "Back to Play" }
    when {
        state.look == "classic" -> Column(
            modifier.width(44.dp).height(34.dp).background(C.Ink).border(2.dp, C.Card2)
                .clickable(enabled = free) { state.homeToPlay() }.tagged("home-play").then(desc).alpha(if (free) 1f else .45f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Canvas(Modifier.padding(top = 3.dp).size(16.dp)) { homePlayGlyph(Family.Places.color, null) }
            T(HOME_WORD.uppercase(), size = 8.sp, color = C.Dim, lines = 1, spacing = .04.em)
        }
        else -> Column(
            modifier.widthIn(min = 44.dp).clickable(enabled = free) { state.homeToPlay() }.tagged("home-play").then(desc).alpha(if (free) 1f else .45f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val capH = 40.rdp.value * UiLook.big
            Box(
                Modifier.widthIn(max = (64.rdp.value * UiLook.big).dp).fillMaxWidth().height(capH.dp + UiLook.lip)
                    .bakelite(false, Family.Places.color, false, lamped = false, tint = Family.Places.color, fill = true).padding(bottom = UiLook.lip),
                contentAlignment = Alignment.Center,
            ) {
                // dark ink with a pale edge: cream on the light purple cap was too faint (first screenshot)
                Canvas(Modifier.size((capH * .62f).dp)) { homePlayGlyph(Color(0xFF1A1613), Color.White.copy(alpha = .35f)) }
            }
            if (state.proWords) {
                if (state.wordPlate) PlateWord(HOME_WORD, false, Family.Places.color)
                else T(HOME_WORD.uppercase(), size = (8f * UiLook.big).sp, color = Hw.Engrave.copy(alpha = .8f), lines = 1, spacing = 0.em, family = Stencil,
                    weight = FontWeight.Normal, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** A small, simple ladybug: red shell, black head, a centre line and four spots. [hot] rings it while listening. */
fun DrawScope.ladybug(hot: Boolean) {
    val r = size.minDimension / 2f
    val c = Offset(size.width / 2f, size.height / 2f + r * .12f)
    if (hot) drawCircle(C.Riot, radius = r * 1.0f, center = c, style = Stroke(width = r * .22f))  // MM-P15: listening is recording, red
    // head and feelers
    drawCircle(Color(0xFF151311), radius = r * .34f, center = Offset(c.x, c.y - r * .62f))
    drawLine(Color(0xFF151311), Offset(c.x - r * .12f, c.y - r * .85f), Offset(c.x - r * .38f, c.y - r * 1.1f), strokeWidth = r * .1f, cap = StrokeCap.Round)
    drawLine(Color(0xFF151311), Offset(c.x + r * .12f, c.y - r * .85f), Offset(c.x + r * .38f, c.y - r * 1.1f), strokeWidth = r * .1f, cap = StrokeCap.Round)
    // the shell, outlined in ink like a sticker
    drawCircle(Color(0xFFD8342A), radius = r * .66f, center = c)
    drawCircle(Color(0xFF151311), radius = r * .66f, center = c, style = Stroke(width = r * .12f))
    drawLine(Color(0xFF151311), Offset(c.x, c.y - r * .62f), Offset(c.x, c.y + r * .64f), strokeWidth = r * .1f)
    for ((dx, dy) in listOf(-.3f to -.18f, .3f to -.18f, -.28f to .26f, .28f to .26f)) drawCircle(Color(0xFF151311), radius = r * .13f, center = Offset(c.x + dx * r, c.y + dy * r))
    drawCircle(Color.White.copy(alpha = .45f), radius = r * .1f, center = Offset(c.x - r * .38f, c.y - r * .36f))
}

/**
 * MM-P18 (decided Dec 5): Notes for Claude open from a small ladybug at the bottom-left corner of the Menu key. Tap it
 * for a quick note (as the old NOTE key did: tap, talk, tap again). Red-ringed while listening or when a crash waits.
 */
@Composable
fun MenuLadybug(state: AppState, modifier: Modifier = Modifier, size: Dp = 26.dp, tag: String = "notes", onTap: (() -> Unit)? = null) {
    val hot = state.crash != null || state.quickText != null
    val on = !state.locked || state.quickText != null
    Box(
        modifier.size(size).clickable(enabled = on) { if (onTap != null) onTap() else state.ladybugTap() }.tagged(tag)
            .semantics { contentDescription = "Notes for Claude" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * .72f)) { ladybug(hot) }
    }
}

/**
 * MM-P28 (Dec 7): a key on the strip above a Padiano that wears one of the app's drawn icons (the same Synth and gear
 * as the bottom bar and Menu), sized like the Oct, Glide and XY keys beside it. The Classic look keeps its glyph.
 */
@Composable
fun StripIconKey(glyph: String, icon: String, onClick: () -> Unit, tag: String, on: Boolean? = null, tier: Tier = Tier.Normal) {
    if (UiLook.panel) Btn("", onClick, Modifier.semantics { contentDescription = icon }, small = true, icon = icon, on = on, tier = tier, tag = tag)
    else Btn(glyph, onClick, small = true, on = on, tier = tier, tag = tag)
}

/**
 * MM-P30 (Dec 7): a bank number on Steps, Roll and the Mixer. Tap picks it; holding it mutes or unmutes every sound in
 * the bank, as on the Play page. A muted bank is crossed out and dimmed, the same everywhere.
 */
@Composable
fun BankKey(state: AppState, b: Int, tag: String, modifier: Modifier = Modifier, on: Boolean = state.bank == b, onTap: () -> Unit = { state.bank = b }) {
    val muted = state.bankMuted(b)
    Box(modifier.holdFor(b) { if (!state.locked) state.toggleBankMute(b) }, contentAlignment = Alignment.Center) {
        Btn("${b + 1}", onTap, Modifier.fillMaxWidth().alpha(if (muted) .45f else 1f), on = on, small = true, tight = true, tag = tag, family = Family.Places)
        if (muted) Canvas(Modifier.matchParentSize()) { mutedCross() }
    }
}

/** The mark of a muted bank: a red line struck through it. */
fun DrawScope.mutedCross() {
    drawLine(C.Riot, Offset(size.width * .18f, size.height * .5f), Offset(size.width * .82f, size.height * .5f), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
}
