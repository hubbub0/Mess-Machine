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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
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
 * Night run, Dec 7, stage 1: the ladybug on the Menu key (MM-P18). The return-to-play key went into the Play tab (MM-P207).
 */

/** The start card's three lines (MM-P4, Dec 7: they name only keys the New layout's bar has). */
val START_LINES = listOf(
    "Tap a pad. It plays. Tap a few at once.",
    // MM-P109 (Dec 16): the card names Rec, the key that makes the loop your own
    "Press Play, then tap Rec and tap pads: that is your loop.",
    // MM-R2 (Dec 27): the pad swipes line went, a new install has no pad swipes until Inchworm; Learn is where it grows
    "Take a lesson to open more: banks, swipes, the Seq tab and the rest arrive as you learn.",
)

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
fun MenuLadybug(state: AppState, modifier: Modifier = Modifier, size: Dp = 26.dp, tag: String = "notes", onTap: (() -> Unit)? = null,
                touch: Dp = size, drawX: Dp = (touch - size) / 2, drawY: Dp = (touch - size) / 2) {
    val hot = state.crash != null || state.quickText != null
    val on = !state.locked || state.quickText != null
    // MM-P229 (Dec 23): the touch box can be bigger than the drawing ([touch], 44 dp on the Menu key), with the drawing
    // at [drawX], [drawY] inside it, so the bug stays where it was and a thumb still finds it
    Box(
        // requiredSize: the key it rides on may be narrower than the box (a 41 dp Menu key)
        modifier.requiredSize(touch).clickable(enabled = on) { if (onTap != null) onTap() else state.ladybugTap() }.tagged(tag)
            .semantics { contentDescription = "Notes for Claude" },
    ) {
        Box(Modifier.offset(drawX, drawY).size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(size * .72f)) { ladybug(hot) }
        }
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
