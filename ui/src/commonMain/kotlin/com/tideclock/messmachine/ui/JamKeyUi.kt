package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.KeyFinder

/**
 * MM-P235: the key panel's Listen group. Listen (on or off) and where it listens (What's playing or Mic); while on, the
 * key it hears in big letters with the other name for the same notes, a sure bar, the next best key, the last four
 * chords (the one still sounding lit), Use this key and Keep on (keep listening after the panel closes).
 */
@Composable
fun JamListen(state: AppState) {
    val j = state.jam
    Group("Listen", tag = "jam-group") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Btn("Listen", { j.switch() }, on = j.on, onColor = C.Teal, small = true, tight = true, icon = "Ear", tag = "jam-listen")
            PickSlider(listOf("What's playing" to null, "Mic" to null), if (j.source == "mic") 1 else 0, { j.pick(if (it == 1) "mic" else "mix") },
                Modifier.weight(1f), tags = listOf("jam-src-mix", "jam-src-mic"), onColor = C.Teal, icons = false)
        }
        if (j.on) {
            val h = j.heard
            if (j.waits.isNotEmpty()) Note(j.waits, color = C.Yellow, modifier = Modifier.padding(top = 6.dp).tagged("jam-waits"))
            val named = h != null && h.key.isNotEmpty()
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).tagged("jam-readout")) {
                if (!named) T(if (h == null || h.seconds < .3) "Listening. Play a few notes." else "Not sure yet. Keep playing.", size = 15.sp, color = C.Dim, modifier = Modifier.tagged("jam-key"))
                else {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(h!!.key, size = 24.sp, color = if (UiLook.panel) Hw.Amber else C.Yellow, lines = 1, modifier = Modifier.tagged("jam-key"))
                        val rel = KeyFinder.relative(h.key)
                        if (rel.isNotEmpty()) Note("same notes as $rel", size = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
                    }
                }
                if (h != null) {
                    // the sure bar: how well it matches, how far it leads, how much it has heard
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Note("Sure", size = 11.sp)
                        SureBar(h.sure, Modifier.weight(1f).height(10.dp).tagged("jam-sure"))
                        Note("${(h.sure * 100).toInt()}%", size = 11.sp)
                    }
                    if (named && h.next.isNotEmpty()) Note("Next best: ${h.next}", size = 11.sp, modifier = Modifier.padding(top = 2.dp).tagged("jam-next"))
                    if (kotlin.math.abs(h.cents) >= 10) Note("Tuned ${kotlin.math.abs(h.cents)} cents ${if (h.cents > 0) "sharp" else "flat"}, taken out", size = 11.sp)
                    if (named && h.quietSec > 3) Note("Quiet now: this is the last key it heard.", size = 11.sp)
                    // the last four chords, oldest first; the one still sounding is lit
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp).tagged("jam-chords"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Note("Chords", size = 11.sp, modifier = Modifier.width(48.dp))
                        if (h.chords.isEmpty()) Note("none yet", size = 11.sp)
                        for ((i, c) in h.chords.withIndex()) {
                            val lit = i == h.chords.size - 1 && h.chordNow
                            ChordChip(c, lit, Modifier.weight(1f).tagged("jam-chord-$i"))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("Use this key", { j.useKey() }, enabled = named && !j.messFits(), small = true, tight = true, icon = "Key and scale", tag = "jam-use", modifier = Modifier.weight(1f))
                Btn("Keep on", { j.switchStay() }, on = j.stay, onColor = C.Teal, small = true, tight = true, icon = "Stay", tag = "jam-stay")
            }
        }
    }
}

/** A chord the ear heard: its name in a dark box, lit while it still sounds. Words never cut: the name shrinks to fit. */
@Composable
private fun ChordChip(name: String, lit: Boolean, modifier: Modifier) {
    Box(modifier.height(30.dp).padding(0.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drawRoundRect(if (lit) C.Teal.copy(alpha = .35f) else C.Black.copy(alpha = .35f), cornerRadius = CornerRadius(6.dp.toPx()))
            drawRoundRect(if (lit) C.Teal else C.Cream.copy(alpha = .25f), cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(1.5.dp.toPx()))
        }
        // "G major" to "G maj" to "G" when a box is narrow (four chips on a folded phone)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
            val short = when {
                maxWidth >= 58.dp -> name
                maxWidth >= 38.dp -> name.replace(" major", " maj").replace(" minor", " min")
                else -> name.replace(" major", "").replace(" minor", "m")
            }
            T(short, size = 11.sp, color = if (lit) C.Cream else C.Cream.copy(alpha = .8f), lines = 1)
        }
    }
}

@Composable
private fun SureBar(v: Float, modifier: Modifier) {
    Canvas(modifier) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(C.Black.copy(alpha = .45f), cornerRadius = r)
        val w = size.width * v.coerceIn(0f, 1f)
        if (w > 1f) drawRoundRect(if (v >= .6f) C.Teal else C.Yellow, size = Size(w, size.height), cornerRadius = r)
        drawRoundRect(C.Cream.copy(alpha = .2f), cornerRadius = r, style = Stroke(1.dp.toPx()))
    }
}

/** MM-P235: the small ear on the dock's key readout while Listen is on, drawn in the pen style (a shaky curl and a hole). */
@Composable
fun EarMark(color: Color, size: Dp = 12.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width; val hgt = this.size.height
        val p = Path().apply {
            moveTo(w * .30f, hgt * .40f)
            cubicTo(w * .25f, hgt * .05f, w * .85f, hgt * .00f, w * .82f, hgt * .42f)
            cubicTo(w * .80f, hgt * .62f, w * .58f, hgt * .66f, w * .56f, hgt * .82f)
            cubicTo(w * .54f, hgt * .98f, w * .30f, hgt * 1.0f, w * .28f, hgt * .84f)
        }
        drawPath(p, color, style = Stroke(w * .14f, cap = StrokeCap.Round))
        drawCircle(color, w * .09f, Offset(w * .55f, hgt * .40f))
    }
}
