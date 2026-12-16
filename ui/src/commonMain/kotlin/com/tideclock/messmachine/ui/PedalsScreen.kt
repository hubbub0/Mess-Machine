package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Pedals
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * MM-P100 (Dec 16, Tyler: "I'd love it to visually look like a set of pedals"): the Pedal Station. A board of stomp
 * boxes, each a creature whose knobs are its eyes. Tap a pedal to stomp it on or off; hold it for its knobs. Phone mic
 * first: Rec records onto the picked pad through the pedals that are on. Live monitoring is not built yet.
 */
@Composable
fun PedalsScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val pad = state.project.sel
    ScrollPane(hPad = 14.dp, vPad = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(if (state.micOn) "■ Stop" else "● Rec into pad ${pad + 1}", { state.pedalRec(pad) }, on = state.micOn, onColor = C.Riot, icon = "Rec", tag = "pedal-rec")
            T("Phone mic in. Rec runs the take through the pedals that are on.", size = 13.sp, color = C.Cream, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
        }
        Note("You hear the pedals on the take, not while you play: live monitoring comes after a latency test on your phone.",
            modifier = Modifier.padding(bottom = 10.dp).tagged("pedal-monitor-note"))
        Wrap(Modifier.fillMaxWidth().tagged("pedalboard"), gap = 10.dp) {
            for (p in Pedals.ALL) StompBox(state, p)
        }
        state.pedalOpen?.let { id -> Pedals.pedal(id)?.let { PedalKnobs(state, it) } }
        T(" ", size = 30.sp)
    }
}

private fun pedalColor(id: String): Color = when (id) {
    "tuner" -> Color(0xFF3FA8D8)
    "squash" -> Color(0xFF7BC74D)
    "drive" -> Color(0xFFF2B233)
    "fuzz" -> Color(0xFFE2493B)
    "wah" -> Color(0xFF9A6BE0)
    else -> Color(0xFF2DB7A3)
}

/** One stomp box: tap to stomp it on or off, hold for its knobs. */
@Composable
private fun StompBox(state: AppState, p: Pedals.Pedal) {
    val on = p.id in state.pedalOn
    val col = pedalColor(p.id)
    val k0 = if (p.knobs.isNotEmpty()) state.pedalKnob(p.id, 0) else .5f
    val k1 = if (p.knobs.size > 1) state.pedalKnob(p.id, 1) else .5f
    val tuned = if (p.id == "tuner" && on) Pedals.noteOf(state.tunerHz) else null
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.width(98.dp).height(140.dp).tagged("pedal-${p.id}")
            .tapOrHold(p.id, onTap = { state.stomp(p.id) }, onHold = { state.pedalOpen = if (state.pedalOpen == p.id) null else p.id })) {
            stomp(col, on, k0, k1, p.knobs.isNotEmpty(), tuned)
        }
        T(p.name.uppercase(), size = 12.sp, color = if (on) col else C.Dim, lines = 1, family = Block, weight = FontWeight.Black, spacing = .06.em)
    }
}

/** The box: a painted metal case, two knob eyes (the first two knobs), a grin, the lamp and the footswitch. */
private fun DrawScope.stomp(col: Color, on: Boolean, k0: Float, k1: Float, knobs: Boolean, tuned: Pair<String, Int>?) {
    val w = size.width; val h = size.height; val r = CornerRadius(12.dp.toPx())
    drawRoundRect(Color.Black.copy(alpha = .45f), Offset(3.dp.toPx(), 4.dp.toPx()), Size(w - 3.dp.toPx(), h - 3.dp.toPx()), r)
    drawRoundRect(if (on) col else androidx.compose.ui.graphics.lerp(col, Color(0xFF2A2622), .55f), Offset.Zero, Size(w - 4.dp.toPx(), h - 5.dp.toPx()), r)
    drawRoundRect(Color.Black, Offset.Zero, Size(w - 4.dp.toPx(), h - 5.dp.toPx()), r, style = Stroke(2.5.dp.toPx()))
    val bw = w - 4.dp.toPx()
    // the lamp: lit when stomped on
    val lamp = Offset(bw / 2, 10.dp.toPx())
    if (on) drawCircle(Color(0xFFFF4A3A).copy(alpha = .35f), 9.dp.toPx(), lamp)
    drawCircle(Color.Black, 5.dp.toPx(), lamp); drawCircle(if (on) Color(0xFFFF4A3A) else Color(0xFF4A1A16), 3.6.dp.toPx(), lamp)
    if (tuned != null) {
        // the tuner's face is its display: the note, and a needle for the cents
        val box = Offset(10.dp.toPx(), 22.dp.toPx()); val bs = Size(bw - 20.dp.toPx(), 46.dp.toPx())
        drawRoundRect(Color(0xFF101418), box, bs, CornerRadius(6.dp.toPx()))
        val cx = bw / 2; val base = box.y + bs.height - 4.dp.toPx()
        val a = (tuned.second.coerceIn(-50, 50) / 50f) * .9f
        val ok = kotlin.math.abs(tuned.second) <= 5 && tuned.first.isNotEmpty()
        drawLine(if (ok) Color(0xFF7CFF7A) else Color(0xFFFFC24A), Offset(cx, base), Offset(cx + sin(a) * 34.dp.toPx(), base - cos(a) * 34.dp.toPx()), 3.dp.toPx(), cap = StrokeCap.Round)
        drawLine(Color.White.copy(alpha = .4f), Offset(cx, box.y + 4.dp.toPx()), Offset(cx, box.y + 10.dp.toPx()), 2.dp.toPx())
    } else if (knobs) {
        // the knob eyes: each knob's pointer is its pupil
        for ((i, kk) in listOf(k0, k1).withIndex()) {
            val c = Offset(bw * (if (i == 0) .3f else .7f), 40.dp.toPx())
            val rr = 15.dp.toPx()
            drawCircle(Color.Black, rr + 2.dp.toPx(), c); drawCircle(Color(0xFFF3EAD6), rr, c)
            val ang = (-225f + 270f * kk) * PI.toFloat() / 180f
            drawLine(Color.Black, c, Offset(c.x + cos(ang) * rr * .85f, c.y + sin(ang) * rr * .85f), 3.5.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color.Black, 4.dp.toPx(), c)
        }
        // the brows: angry when on
        val by = 20.dp.toPx()
        for (s in listOf(-1f, 1f)) drawLine(Color.Black, Offset(bw / 2 + s * 8.dp.toPx(), by + (if (on) 4.dp.toPx() else 0f)), Offset(bw / 2 + s * 34.dp.toPx(), by - (if (on) 2.dp.toPx() else 0f)), 3.dp.toPx(), cap = StrokeCap.Round)
    }
    // the grin
    val gy = 76.dp.toPx()
    drawRoundRect(Color.Black, Offset(bw * .22f, gy), Size(bw * .56f, 12.dp.toPx()), CornerRadius(6.dp.toPx()))
    for (i in 0 until 5) drawLine(Color(0xFFF3EAD6), Offset(bw * .26f + i * bw * .12f, gy + 1.dp.toPx()), Offset(bw * .26f + i * bw * .12f, gy + 6.dp.toPx()), 3.dp.toPx())
    // the footswitch
    val fs = Offset(bw / 2, h - 28.dp.toPx())
    drawCircle(Color.Black, 15.dp.toPx(), fs)
    drawCircle(Color(0xFFB9B4AE), 13.dp.toPx(), fs)
    drawCircle(Color(0xFF6E6862), 8.dp.toPx(), fs)
}

/** A pedal's knobs, opened by a hold on it. */
@Composable
private fun PedalKnobs(state: AppState, p: Pedals.Pedal) {
    val col = pedalColor(p.id)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).sticker(C.Well, shadow = 0.dp, border = 2.dp, borderColor = col).padding(10.dp).tagged("pedal-knobs")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(p.name.uppercase(), size = 12.sp, color = col, spacing = .08.em, modifier = Modifier.weight(1f))
            CloseScrew({ state.pedalOpen = null }, tag = "pedal-knobs-close")
        }
        if (p.id == "tuner") {
            val (n, c) = Pedals.noteOf(state.tunerHz)
            T(if (p.id !in state.pedalOn) "Stomp the Tuner on and play a string." else if (n.isEmpty()) "Play a string…" else "$n  ${if (c > 0) "+" else ""}$c cents",
                size = 18.sp, color = C.Cream, family = Lcd, modifier = Modifier.padding(top = 6.dp).tagged("tuner-readout"))
        }
        for ((i, name) in p.knobs.withIndex()) {
            SliderRow(name, state.pedalKnob(p.id, i), 0f..1f, { Pedals.label(p.id, i, it) }, { x -> state.setPedalKnob(p.id, i, x) }, {}, accent = col)
        }
    }
}
