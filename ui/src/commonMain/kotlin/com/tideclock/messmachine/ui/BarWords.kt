package com.tideclock.messmachine.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * MM-P216 (Dec 23, Tyler's go): one word size per bar. Each word plate used to fit its own word (the top bar's words ran
 * from 7.7 to 9.5 sp, the tabs' from 6.9 to 9.5), so a bar's words came out at different sizes. Now the bar works out one
 * size from its longest word and its key width, and every plate in it uses that size. MM-P230: never under 9 sp; when
 * the longest word would need less, the letters squash a little narrower instead (down to 70% wide).
 */

/** One bar's word size (sp) and how narrow its letters are squashed (1 = as drawn). */
class BarWord(val sp: Float, val squash: Float)

/** The bar word size the plates inside a bar use; null outside a bar (a plate then sizes its own word, as before). */
val LocalBarWord = compositionLocalOf<BarWord?> { null }

/** The plates' normal word size and squash (Nov 22: block letters squashed to 86% to fill the plate). */
// MM-P251 (Dec 28): 10 sp, the floor for words on screen; a narrow key squashes the word instead of shrinking it
const val PLATE_SP = 10f
const val PLATE_SQUASH = .86f
/** MM-P230: the smallest word in a bar. */
const val BAR_WORD_MIN = 10f

/**
 * The size for a bar whose keys are each [slotDp] wide (app dp) and show [words]. [padDp] is what the plate takes out of
 * the key's width (its own padding and a hair to spare).
 */
@Composable
fun barWord(words: List<String>, slotDp: Float, padDp: Float = 8f): BarWord {
    val tm = rememberTextMeasurer()
    val face = Block
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val big = UiLook.big
    return remember(words, slotDp, padDp, big, dens.density, dens.fontScale) {
        val base = PLATE_SP * big
        val style = TextStyle(fontFamily = face, fontWeight = FontWeight.Black, fontSize = base.sp, letterSpacing = (-.02).em)
        val widest = words.maxOfOrNull { w -> with(dens) { tm.measure(w.uppercase(), style, maxLines = 1, softWrap = false).size.width.toDp().value } } ?: 0f
        // the width the word may take before its squash
        val room = (slotDp - padDp).coerceAtLeast(8f) / PLATE_SQUASH
        val sp = if (widest <= 0f) base else minOf(base, base * room / widest * .98f)
        if (sp >= BAR_WORD_MIN) BarWord(sp, PLATE_SQUASH)
        else BarWord(BAR_WORD_MIN, (PLATE_SQUASH * sp / BAR_WORD_MIN).coerceAtLeast(.7f))
    }
}

/**
 * Squashes what it holds sideways to [f] of its width and lays it out that narrow (a graphicsLayer alone would keep the
 * full width in the layout).
 */
fun Modifier.squashX(f: Float): Modifier = this.layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val w = kotlin.math.ceil(p.width * f).toInt()
    layout(w.coerceAtMost(if (c.hasBoundedWidth) maxOf(c.maxWidth, w) else w), p.height) {
        p.placeWithLayer(0, 0) { scaleX = f; transformOrigin = TransformOrigin(0f, .5f) }
    }
}
