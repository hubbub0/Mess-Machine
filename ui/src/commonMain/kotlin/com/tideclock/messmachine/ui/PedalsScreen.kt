package com.tideclock.messmachine.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Pedals
import com.tideclock.messmachine.engine.TunerHold
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * MM-P100 (Dec 16, Tyler: "I'd love it to visually look like a set of pedals"): the Pedal Station, now in the Live tab
 * (MM-P140). The take stays here with Play and Send to pad (MM-P113); a tap stomps a pedal, the screw under it opens its
 * knobs (MM-P115; a hold still works); the tuner holds its note (MM-P114); twelve pedals (MM-P117) drawn as robot
 * monsters (MM-P116); presets (MM-P118). Live play (MM-P119) is switched on in the Live tab's Pool part (LiveMonitorHook):
 * while it is on, you hear the pedals as you play and Rec keeps what you hear.
 */
@Composable
fun PedalsScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    ScrollPane(hPad = 14.dp, vPad = 0.dp, tag = "pedal-station") {
        TakeStrip(state, "pedals")
        PresetBar(state, "pedals")
        if ("tuner" in state.pedalOn) TunerDisplay(state)
        // MM-P117: two rows of six where there is room; on a phone, three rows of four so every pedal stays big enough to read
        BoxWithConstraints(Modifier.fillMaxWidth().tagged("pedalboard")) {
            val cols = if (maxWidth >= 470.dp) 6 else 4
            val gap = 8.dp
            val cell = (maxWidth - gap * (cols - 1)) / cols
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in Pedals.ALL.chunked(cols)) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (p in row) StompBox(state, p, Modifier.width(cell))
                }
            }
        }
        // MM-P213: the knobs open in the tray at the bottom of the Live tab (StationTray); room under the board so its last
        // row can scroll clear of the tray
        Note(if (state.vocal.liveOn) "Live play is on: you hear the pedals while you play, and Rec keeps what you hear."
            else "You hear the pedals when you play the take back. To hear them while you play, tap Live above (it runs the delay test first).",
            modifier = Modifier.padding(top = 10.dp).tagged("pedal-monitor-note"))
        if (state.pedalOpen != null) androidx.compose.foundation.layout.Spacer(Modifier.height(TRAY_ROOM)) else T(" ", size = 30.sp)
    }
}

/** Each pedal's colour, from the skin, so a new skin repaints the board. */
internal fun pedalColor(id: String): Color = when (id) {
    "tuner", "verb" -> Color(C.skin.sky)
    "squash", "crush" -> C.Lime
    "drive" -> C.Yellow
    "fuzz" -> C.Riot
    "wah", "octave" -> C.Purple
    "chorus" -> C.Pink
    "trem" -> Color(C.skin.orange)
    else -> C.Teal
}

/** One stomp box: tap to stomp it on or off, hold (or the screw under it) for its knobs. */
@Composable
private fun StompBox(state: AppState, p: Pedals.Pedal, modifier: Modifier) {
    val on = p.id in state.pedalOn
    val col = pedalColor(p.id)
    val k0 = if (p.knobs.isNotEmpty()) state.pedalKnob(p.id, 0) else .5f
    val k1 = if (p.knobs.size > 1) state.pedalKnob(p.id, 1) else .5f
    val room = state.liveRoom
    val tuned = if (p.id == "tuner" && on) room.tunerCents to (room.tunerNote >= 0 && room.tunerSounding) else null
    fun openKnobs() { state.pedalOpen = if (state.pedalOpen == p.id) null else p.id }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(100f / 140f).tagged("pedal-${p.id}")
            .tapOrHold(p.id, onTap = { state.stomp(p.id); room.touched("pedals") }, onHold = { openKnobs() })) {
            robotPedal(p.id, col, on, k0, k1, tuned)
        }
        T(p.name.uppercase(), size = 11.sp, color = if (on) col else C.Dim, lines = 1, family = Block, weight = FontWeight.Black, spacing = .04.em)
        if (p.knobs.isNotEmpty()) SettingsScrew({ openKnobs() }, "pedal-set-${p.id}", state.pedalOpen == p.id, "${p.name} settings", color = col)
        else SettingsScrew({ openKnobs() }, "pedal-set-${p.id}", state.pedalOpen == p.id, "Tuner", color = col)
    }
}

private val GRIME = Color(0xFF15110F)
private val BONE = Color(0xFFE6D8BC)
private val SOCKET = Color(0xFF070606)

/**
 * MM-P116 (Tyler: "way, way darker... really, really terrifying... use some robot monsters as inspiration... give him a
 * little bit of depth"): a stomp box as a robot monster in the pen style. Dark painted metal with a side wall and a lid
 * for depth, rivets and scratches, a jack cable, knob eyes that glare in the pedal's colour when it is on (each pointer
 * is a slit pupil), a grille of teeth with a glow behind, and a heavy footswitch. Same layout as before: lamp on top,
 * two knob eyes, the mouth, the footswitch. Drawn in a 100 by 140 box.
 */
private fun DrawScope.robotPedal(id: String, col: Color, on: Boolean, k0: Float, k1: Float, tuned: Pair<Float, Boolean>?) {
    val k = size.width / 100f
    val seed = id.hashCode()
    withTransform({ scale(k, k, Offset.Zero) }) {
        val metal = lerp(col, GRIME, if (on) .5f else .74f)
        val dark = lerp(metal, Color.Black, .55f)
        val ink = Color(0xFF0A0808)
        // the shadow it casts
        drawRoundRect(Color.Black.copy(alpha = .5f), Offset(6f, 16f), Size(92f, 124f), CornerRadius(10f))
        // review fix (Dec 19): the roach legs under the box (its body hides their hips)
        critterLegs(seed, ink, lerp(metal, Color.White, .12f))
        // depth: the lid and the side wall, then the face
        val lid = Pen().m(4f, 14f).l(14f, 5f).l(96f, 5f).l(86f, 14f).z()
        val side = Pen().m(86f, 14f).l(96f, 5f).l(96f, 124f).l(86f, 134f).z()
        val face = Pen().m(4f, 14f).l(86f, 14f).l(86f, 134f).l(4f, 134f).z()
        fillPen(lid, lerp(metal, Color.White, .1f)); fillPen(side, dark)
        drawPath(face.path(0f), Brush.verticalGradient(listOf(metal, lerp(metal, Color.Black, .35f)), 14f, 134f))
        // scratches and grime, the same every time
        for (i in 0 until 6) {
            val x = 10f + hash01(seed + i * 7) * 70f; val y = 20f + hash01(seed + i * 13) * 100f
            val len = 5f + hash01(seed + i * 3) * 9f
            drawLine(Color.White.copy(alpha = .16f), Offset(x, y), Offset(x + len, y + len * (hash01(seed + i) - .5f)), .8f)
        }
        drawCircle(Color.Black.copy(alpha = .22f), 9f + hash01(seed) * 6f, Offset(18f + hash01(seed + 5) * 50f, 108f))
        inkPen(lid, 2.2f, ink); inkPen(side, 2.2f, ink); inkPen(face, 2.6f, ink)
        // rivets
        for ((x, y) in listOf(9f to 19f, 81f to 19f, 9f to 129f, 81f to 129f, 91f to 14f, 91f to 120f)) {
            drawCircle(Color.Black, 2.7f, Offset(x, y)); drawCircle(lerp(metal, Color.White, .35f), 1.9f, Offset(x, y)); drawCircle(Color.White.copy(alpha = .6f), .7f, Offset(x - .6f, y - .6f))
        }
        // the jack cable out of the side grown into a rat's tail, and roach antennae off the lid (LiveInk.kt)
        critterParts(seed, ink, lerp(metal, Color.White, .2f), lerp(C.Pink, Color.Black, .5f))
        drawRect(Color(0xFF9A948C), Offset(92f, 31f), Size(5f, 6f))
        extras(id, metal, ink, col, on)
        // the lamp: a red eye on the lid, lit when stomped on
        val lamp = Offset(45f, 24f)
        if (on) drawCircle(Brush.radialGradient(listOf(Color(0xFFFF3A2A).copy(alpha = .7f), Color.Transparent), lamp, 11f), 11f, lamp)
        drawCircle(ink, 5.2f, lamp); drawCircle(if (on) Color(0xFFFF4A3A) else Color(0xFF3A1210), 3.8f, lamp)
        if (tuned != null) tunerFace(tuned.first, tuned.second, ink)
        else if (id == "tuner") tunerFace(0f, false, ink)
        else eyes(col, on, k0, k1, ink, metal)
        mouth(col, on, ink, seed)
        // the footswitch: a hex nut and a worn dome
        val fs = Offset(45f, 118f)
        val hex = Pen(); for (i in 0..6) { val a = i / 6f * 6.2832f + .3f; val x = fs.x + cos(a) * 12f; val y = fs.y + sin(a) * 12f; if (i == 0) hex.m(x, y) else hex.l(x, y) }
        fillPen(hex.z(), Color(0xFF5E5953)); inkPen(hex, 2f, ink)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFD9D3CB), Color(0xFF6E6862)), Offset(fs.x - 3f, fs.y - 3f), 10f), 7.5f, fs)
        drawCircle(ink, 7.5f, fs, style = Stroke(1.6f))
    }
}

/** The knob eyes: deep sockets, an iris that glows in the pedal's colour, the knob's pointer as a slit pupil, and brow plates. */
private fun DrawScope.eyes(col: Color, on: Boolean, k0: Float, k1: Float, ink: Color, metal: Color) {
    for ((i, kk) in listOf(k0, k1).withIndex()) {
        val c = Offset(if (i == 0) 25f else 65f, 50f)
        val r = 13f
        drawCircle(ink, r + 2.5f, c)
        drawCircle(SOCKET, r, c)
        if (on) drawCircle(Brush.radialGradient(listOf(col, col.copy(alpha = .35f), Color.Transparent), c, r * 1.25f), r, c)
        else drawCircle(lerp(col, Color.Black, .82f), r * .82f, c)
        val ang = (-225f + 270f * kk) * PI.toFloat() / 180f
        // the slit pupil points where the knob is turned
        drawLine(ink, Offset(c.x - cos(ang) * r * .25f, c.y - sin(ang) * r * .25f), Offset(c.x + cos(ang) * r * .82f, c.y + sin(ang) * r * .82f), 3.6f, cap = StrokeCap.Round)
        drawCircle(Color.White.copy(alpha = if (on) .8f else .35f), 1.8f, Offset(c.x - r * .38f, c.y - r * .4f))
        // brow plates: bolted on, angry when on
        val s = if (i == 0) 1f else -1f
        val inner = c.x + s * 10f; val outer = c.x - s * 15f
        val drop = if (on) 7f else 2f
        val brow = Pen().m(outer, 34f).l(inner, 34f + drop).l(inner, 38f + drop).l(outer, 39f).z()
        fillPen(brow, lerp(metal, Color.White, .18f)); inkPen(brow, 1.8f, ink)
        drawCircle(ink, 1.3f, Offset((inner + outer) / 2, 36.5f + drop / 2))
    }
}

/** The mouth: a dark grille of uneven fangs top and bottom, a red gum line, and a glow behind them when on. */
private fun DrawScope.mouth(col: Color, on: Boolean, ink: Color, seed: Int) {
    val l = 14f; val r = 76f; val t = 72f; val b = 96f
    val hole = Pen().m(l, t + 3f).q(45f, t - 3f, r, t + 3f).l(r - 2f, b - 2f).q(45f, b + 4f, l + 2f, b - 2f).z()
    fillPen(hole, SOCKET)
    if (on) drawPath(hole.path(0f), Brush.radialGradient(listOf(col.copy(alpha = .75f), Color.Transparent), Offset(45f, 84f), 30f))
    drawLine(Color(0xFF7A1420), Offset(l + 2f, t + 3.5f), Offset(r - 2f, t + 3.5f), 2.4f)
    drawLine(Color(0xFF7A1420), Offset(l + 3f, b - 2.5f), Offset(r - 3f, b - 2.5f), 2.4f)
    val n = 7; val w = (r - l) / n
    for (i in 0 until n) {
        val x = l + i * w
        val long = 7f + hash01(seed + i * 11) * 6f
        val up = Pen().m(x + 1f, t + 3f).l(x + w / 2, t + 3f + long).l(x + w - 1f, t + 3f).z()
        fillPen(up, BONE); inkPen(up, 1.1f, ink, .5f)
        val lx = x + w / 2
        val short = 5f + hash01(seed + i * 17) * 5f
        if (i < n - 1) { val dn = Pen().m(lx + 1f, b - 2f).l(lx + w / 2, b - 2f - short).l(lx + w - 1f, b - 2f).z(); fillPen(dn, BONE); inkPen(dn, 1.1f, ink, .5f) }
    }
    inkPen(hole, 2.2f, ink)
}

/** The tuner's face is a cracked screen: a scale, the green band, and a needle that glides. */
private fun DrawScope.tunerFace(cents: Float, sounding: Boolean, ink: Color) {
    val box = Pen().m(12f, 34f).l(78f, 34f).l(78f, 66f).l(12f, 66f).z()
    fillPen(box, Color(0xFF081012)); inkPen(box, 2.2f, ink)
    val cx = 45f; val base = 64f
    drawArc(Color(0xFF2FAF5A).copy(alpha = .6f), -90f - 9f, 18f, false, Offset(cx - 26f, base - 26f), Size(52f, 52f), style = Stroke(5f))
    for (i in -4..4) { val a = (i / 4f) * .9f; drawLine(Color.White.copy(alpha = .3f), Offset(cx + sin(a) * 22f, base - cos(a) * 22f), Offset(cx + sin(a) * 26f, base - cos(a) * 26f), 1f) }
    val a = (cents.coerceIn(-50f, 50f) / 50f) * .9f
    val ok = sounding && TunerHold.inTune(cents)
    drawLine(if (!sounding) Color(0xFF555555) else if (ok) Color(0xFF7CFF7A) else Color(0xFFFFC24A), Offset(cx, base), Offset(cx + sin(a) * 25f, base - cos(a) * 25f), 2.4f, cap = StrokeCap.Round)
    // the crack across the glass
    drawLine(Color.White.copy(alpha = .25f), Offset(60f, 35f), Offset(70f, 52f), .8f); drawLine(Color.White.copy(alpha = .2f), Offset(70f, 52f), Offset(66f, 64f), .8f)
}

/** What makes each monster its own: horns, an antenna, bolts, a dish ear, spikes, tusks. */
private fun DrawScope.extras(id: String, metal: Color, ink: Color, col: Color, on: Boolean) {
    when (id) {
        "fuzz", "drive" -> for (s in listOf(-1f, 1f)) {
            val x = 45f + s * 30f
            val horn = Pen().m(x - 5f, 12f).q(x + s * 4f, 2f, x + s * 12f, -2f).q(x + s * 2f, 4f, x + 5f, 11f).z()
            fillPen(horn, lerp(BONE, Color.Black, .25f)); inkPen(horn, 1.6f, ink)
        }
        "synth", "tuner" -> {
            drawLine(ink, Offset(70f, 9f), Offset(78f, -6f), 2.2f)
            drawCircle(ink, 4f, Offset(78f, -6f)); drawCircle(if (on) col else lerp(col, Color.Black, .6f), 2.8f, Offset(78f, -6f))
        }
        "verb", "chorus" -> {
            val dish = Pen().m(88f, 70f).q(100f, 78f, 88f, 92f).z()
            fillPen(dish, lerp(metal, Color.White, .2f)); inkPen(dish, 1.6f, ink)
        }
        "crush", "squash" -> for (i in 0 until 4) {
            val x = 20f + i * 18f
            val sp = Pen().m(x - 4f, 10f).l(x, 0f).l(x + 4f, 9f).z()
            fillPen(sp, lerp(metal, Color.White, .25f)); inkPen(sp, 1.3f, ink)
        }
        "octave", "wah" -> for (s in listOf(-1f, 1f)) {
            val x = 45f + s * 26f
            val tusk = Pen().m(x - 3f, 96f).q(x + s * 6f, 106f, x + s * 2f, 112f).q(x + s * 1f, 104f, x + 3f, 96f).z()
            fillPen(tusk, BONE); inkPen(tusk, 1.3f, ink)
        }
        "delay", "trem" -> {
            // a bolt through the head
            drawRect(Color(0xFF8E887F), Offset(-1f, 40f), Size(8f, 5f)); drawRect(ink, Offset(-1f, 40f), Size(8f, 5f), style = Stroke(1.2f))
            drawCircle(Color(0xFF8E887F), 3.5f, Offset(2f, 42.5f)); drawCircle(ink, 3.5f, Offset(2f, 42.5f), style = Stroke(1.2f))
        }
    }
}

/**
 * MM-P114 (Tyler: "it needs to sit on a note and stay on it"): the tuner's big display. The note in the middle, held
 * until a new one has sounded for a moment; a slow needle; a green band for within 5 cents. The last note stays up,
 * dimmed, as a string dies away.
 */
@Composable
private fun TunerDisplay(state: AppState) {
    val room = state.liveRoom
    val note = room.tunerNote
    val sounding = room.tunerSounding
    val cents by animateFloatAsState(room.tunerCents, spring(dampingRatio = 1f, stiffness = 60f), label = "needle")
    val ok = sounding && note >= 0 && TunerHold.inTune(cents)
    Box(Modifier.fillMaxWidth().height(132.dp).padding(bottom = 8.dp).sticker(Color(0xFF081012), radius = 10.dp, shadow = 0.dp, border = 2.dp, borderColor = if (ok) Color(0xFF7CFF7A) else C.Dim)
        .tagged("tuner-readout")) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2; val base = size.height * .92f; val r = minOf(size.width * .42f, size.height * .8f)
            drawArc(Color(0xFF2FAF5A).copy(alpha = .5f), -90f - 5.4f, 10.8f, false, Offset(cx - r, base - r), Size(r * 2, r * 2), style = Stroke(10.dp.toPx()))
            for (i in -10..10) {
                val a = (i / 10f) * 1f
                val long = i % 5 == 0
                drawLine(Color.White.copy(alpha = if (long) .55f else .25f), Offset(cx + sin(a) * (r - if (long) 14f else 8f), base - cos(a) * (r - if (long) 14f else 8f)), Offset(cx + sin(a) * r, base - cos(a) * r), if (long) 2f else 1f)
            }
            val a = (cents.coerceIn(-50f, 50f) / 50f)
            val nc = if (!sounding || note < 0) Color(0xFF666666) else if (ok) Color(0xFF7CFF7A) else Color(0xFFFFC24A)
            drawLine(nc, Offset(cx, base), Offset(cx + sin(a) * (r - 4f), base - cos(a) * (r - 4f)), 4.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(nc, 6.dp.toPx(), Offset(cx, base))
        }
        Column(Modifier.align(Alignment.TopCenter).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T(if (note < 0) "-" else TunerHold.name(note), size = 40.sp, family = Lcd, lines = 1,
                color = if (note < 0) C.Dim else if (!sounding) C.Dim else if (ok) Color(0xFF7CFF7A) else C.Cream, modifier = Modifier.tagged("tuner-note"))
            T(when {
                room.tunerWaits.isNotEmpty() -> room.tunerWaits
                note < 0 -> "Play a string"
                !sounding -> "held"
                ok -> "in tune"
                cents > 0 -> "+${cents.toInt()} cents, a bit sharp"
                else -> "${cents.toInt()} cents, a bit flat"
            }, size = 12.sp, color = C.Dim, lines = 1, modifier = Modifier.tagged("tuner-cents"))
        }
    }
}

/** A pedal's knobs, opened by the screw under it (or a hold on it); MM-P213: shown in the Live tab's bottom tray. */
@Composable
internal fun PedalKnobsBody(state: AppState, p: Pedals.Pedal) {
    val col = pedalColor(p.id)
    val on = p.id in state.pedalOn
    Column(Modifier.fillMaxWidth().tagged("pedal-knobs")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(p.name.uppercase(), size = 13.sp, color = col, spacing = .08.em, modifier = Modifier.weight(1f))
            Btn(if (on) "On" else "Off", { state.stomp(p.id); state.liveRoom.touched("pedals") }, on = on, onColor = col, icon = "On / off", small = true, tag = "pedal-knobs-onoff")
            CloseScrew({ state.pedalOpen = null }, tag = "pedal-knobs-close")
        }
        if (p.what.isNotEmpty()) T(p.what, size = 12.sp, color = C.Dim, weight = FontWeight.Medium, modifier = Modifier.padding(bottom = 4.dp).tagged("pedal-what"))
        if (p.id == "tuner") T("A440. It listens while the Pedal Station is open and the Tuner is on. It changes nothing in the sound.", size = 12.sp, color = C.Cream, weight = FontWeight.Medium)
        for ((i, name) in p.knobs.withIndex()) {
            // Fix list E13 (MM-P209): the Verb's type is a pick-one (room, spring, shimmer), so it is the slider of stops
            if (p.id == "verb" && i == 0) {
                val stops = listOf(0f, .5f, 1f)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(name.uppercase(), size = 11.sp, color = C.Dim, spacing = .1.em)
                    PickRow(stops.mapIndexed { k, v -> Triple(Pedals.label(p.id, 0, v), "pedal-verb-type-$k") { state.setPedalKnob(p.id, 0, v); state.liveRoom.touched("pedals") } },
                        Pedals.verbType(state.pedalKnob(p.id, 0)), Modifier.weight(1f), tag = "pedal-verb-type", onColor = col)
                }
            } else SliderRow(name, state.pedalKnob(p.id, i), 0f..1f, { Pedals.label(p.id, i, it) }, { x -> state.setPedalKnob(p.id, i, x); state.liveRoom.touched("pedals") }, {}, accent = col)
        }
    }
}
