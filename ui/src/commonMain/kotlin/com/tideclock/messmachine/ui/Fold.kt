package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState

/** The fold tab's touch box, in real dp at any view size (a thumb target: AuditTest's 32 dp floor at 70 percent view). */
private const val TAB_W = 46f
private const val TAB_H = 34f

/**
 * MM-P163, MM-P164 (Dec 20): the fold tab, one look on every sheet that folds. A small ink tab with a hooked chevron:
 * pointing up while the sheet is open (tap to fold it away), down while it is folded (tap to open it). It sits at the
 * right end of the sheet's top line. Its label is always "Fold" (the design check counts it once per screen); whether it
 * is folded is its state.
 */
@Composable
fun FoldTab(state: AppState, sheet: String, tag: String, modifier: Modifier = Modifier, accent: Color = C.Yellow, width: Float = TAB_W) {
    val folded = state.folds.folded(sheet)
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    // MM-P251 (Dec 28): the touch box is 44 real dp each way; the tab is drawn at its old size at the top of it
    Box(
        modifier.size(width.coerceAtLeast(44f).rdp, 44f.rdp)
            .clickable(src, indication = null, onClickLabel = if (folded) "Unfold" else "Fold") { state.folds.switch(sheet) }
            .tagged(tag)
            .semantics { contentDescription = "Fold"; stateDescription = if (folded) "folded" else "open" },
        contentAlignment = Alignment.TopCenter,
    ) {
        Canvas(Modifier.size(width.coerceAtLeast(36f).rdp, TAB_H.rdp).padding(horizontal = 3.dp)) {
            val w = size.width; val h = size.height * .86f
            val sk = 1.2.dp.toPx()
            // the tab: a slanted lip hanging off the sheet's top edge, like the tab of a folder, drawn twice for the ink look
            val lip = Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w - w * .14f, h); lineTo(w * .14f, h); close()
            }
            drawPath(lip, if (pressed) lerp(C.Ink, accent, .35f) else C.Ink)
            drawPath(lip, if (folded) accent else accent.copy(alpha = .75f), style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
            drawLine(C.Black.copy(alpha = .6f), Offset(w * .16f + sk, h + sk), Offset(w * .84f + sk, h + sk), 1.5.dp.toPx())
            // the chevron: up while open (fold it away), down while folded (bring it back)
            val cx = w / 2; val cy = h * .5f; val dx = w * .2f; val dy = h * .17f
            val s = if (folded) 1f else -1f
            val ink = if (folded) accent else C.Cream
            drawLine(ink, Offset(cx - dx, cy - s * dy), Offset(cx, cy + s * dy), 3.dp.toPx(), cap = StrokeCap.Round)
            drawLine(ink, Offset(cx, cy + s * dy), Offset(cx + dx, cy - s * dy), 3.dp.toPx(), cap = StrokeCap.Round)
            // a stray second stroke, slightly off, as the pen drew it
            drawLine(ink.copy(alpha = .35f), Offset(cx - dx + sk, cy - s * dy + sk * 1.5f), Offset(cx + sk, cy + s * dy + sk * 1.5f), 1.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

/**
 * A folded sheet: one slim line with its name, its most-used key (in [key]) and the fold tab. [tag] names the line
 * (folded-<sheet>) and [tabTag] the tab, so the open sheet's tab and the folded one's are the same tag.
 */
@Composable
fun FoldStrip(state: AppState, sheet: String, title: String, tabTag: String, modifier: Modifier = Modifier, accent: Color = C.Yellow,
              tag: String = "folded-$sheet", key: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = TAB_H.rdp).tagged(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        T(title.uppercase(), size = 12.sp, color = accent, spacing = .06.em, lines = 1, modifier = Modifier.weight(1f))
        key()
        FoldTab(state, sheet, tabTag, accent = accent)
    }
}
