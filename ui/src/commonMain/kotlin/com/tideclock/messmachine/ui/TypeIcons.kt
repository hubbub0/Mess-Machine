package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.SoundTypes
import com.tideclock.messmachine.engine.Library

/*
 * MM-P139 (type icons) and MM-P137 (the mic on takes), Tyler's go Dec 18.
 */

/**
 * A sound's type icon (kick, snare, hat...). [fixable]: a tap opens the list of types, and the pick sticks for that
 * sound (only for your own and pack sounds; library sounds keep their set type). A guessed type wears a small "?".
 */
@Composable
fun TypeBadge(state: AppState, key: String?, size: Dp, modifier: Modifier = Modifier, fixable: Boolean = false, bare: Boolean = false) {
    val t = state.types.typeOf(key)
    // MM-P217: a synth pad shows its synth's kind; a clap, a tom or a crash its own instrument
    val icon = SoundTypes.iconFor(t, key, if (key != null && com.tideclock.messmachine.engine.Project.isSynth(key)) state.project.synths[key]?.kind?.name else null)
    val canFix = fixable && state.types.canFix(key)
    var open by remember(key) { mutableStateOf(false) }
    if (icon == null && !canFix) return
    Box(modifier.size(size).then(if (canFix) Modifier.clickable { open = true }.tagged("type-fix-$key") else Modifier.tagged("type-icon")), contentAlignment = Alignment.Center) {
        // MM-P170: on a pad the icon is bare, with no family tile behind it
        if (icon != null) PixIcon(icon, size, tile = if (bare) Color.Transparent else null)
        else T("?", size = (size.value * .6f).sp, color = C.Dim, lines = 1, family = Mono)
        if (icon != null && key != null && state.types.guessed(key)) {
            // a guess: a little ? in the corner, so you know one tap can put it right
            Box(Modifier.align(Alignment.BottomEnd).size(size * .42f).background(C.Ink, androidx.compose.foundation.shape.CircleShape).border(1.dp, C.Cream, androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center) {
                T("?", size = (size.value * .28f).sp, color = C.Cream, lines = 1, family = Mono, weight = FontWeight.Bold)
            }
        }
        if (canFix && key != null) DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(C.Ink).border(3.dp, C.Cream).tagged("type-menu")) {
            T("WHAT IS IT?", size = 12.sp, color = C.Yellow, lines = 1, spacing = .06.em, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            for (ty in Library.TYPES) DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PixIcon("Type ${ty[0]}", 22.dp)
                        T(ty[1].uppercase(), size = 13.sp, color = if (ty[0] == t) C.Yellow else C.Cream, spacing = .06.em, lines = 1)
                    }
                },
                onClick = { open = false; state.types.fix(key, ty[0]); state.say("${state.lib.titleOf(key)} is in ${ty[1]} now.") },
                modifier = Modifier.tagged("type-pick-${ty[0]}"),
            )
        }
    }
}

/**
 * MM-P137 (Tyler: "I don't like the mic take... maybe a little microphone"): a take's title as the mic and its number.
 * "Mic take 3" reads as the mic and "3"; "Pedal take 2" as the mic and "PEDAL 2"; "Vox take 4" as the mic and "VOX 4".
 * Null for anything else.
 */
fun micTakeOf(title: String): String? {
    // MM-P227: a layered pool pad ("Live take 3 x2") shows its layer count on the badge
    val m = Regex("^(Mic|Pedal|Vox|Live) take (\\d+)( x(\\d+))?$").find(title.trim()) ?: return null
    val kind = m.groupValues[1]; val n = m.groupValues[2]; val layers = m.groupValues[4]
    return (if (kind == "Mic") n else "${kind.uppercase()} $n") + if (layers.isNotEmpty()) " x$layers" else ""
}

/** A small hand-drawn microphone (pen lines): a grille head on a fork, a stem and a foot. */
@Composable
fun MicGlyph(color: Color, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).tagged("mic-icon")) {
        val w = this.size.width; val h = this.size.height
        val pen = maxOf(1.2f, w * .09f)
        val hw = w * .34f; val hx = w / 2f - hw / 2f; val ht = h * .04f; val hh = h * .5f
        // the head, filled, with the grille cut across it
        drawRoundRect(color, topLeft = Offset(hx, ht), size = Size(hw, hh), cornerRadius = CornerRadius(hw / 2f))
        for (k in 1..3) {
            val y = ht + hh * k / 4.2f
            drawLine(C.Ink.copy(alpha = .7f), Offset(hx + hw * .2f, y), Offset(hx + hw * .8f, y), strokeWidth = pen * .6f, cap = StrokeCap.Round)
        }
        // the fork round it, the stem and the foot
        val fork = Path().apply {
            moveTo(w * .2f, h * .3f)
            quadraticBezierTo(w * .2f, h * .74f, w * .5f, h * .74f)
            quadraticBezierTo(w * .8f, h * .74f, w * .8f, h * .3f)
        }
        drawPath(fork, color, style = Stroke(pen, cap = StrokeCap.Round))
        drawLine(color, Offset(w * .5f, h * .74f), Offset(w * .5f, h * .92f), strokeWidth = pen, cap = StrokeCap.Round)
        drawLine(color, Offset(w * .3f, h * .94f), Offset(w * .7f, h * .94f), strokeWidth = pen, cap = StrokeCap.Round)
    }
}
