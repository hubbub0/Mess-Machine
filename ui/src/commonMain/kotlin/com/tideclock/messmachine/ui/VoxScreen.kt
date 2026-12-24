package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
import com.tideclock.messmachine.engine.Theory
import com.tideclock.messmachine.engine.Vox
import kotlin.math.sqrt

/**
 * MM-P101 (Dec 16, Tyler: "a medical diagram of somebody's mouth, throat, lungs, and each organ can be a different
 * unit"): Vox, now in the Live tab (MM-P140). MM-P120 (Dec 18, Tyler: "what is going on? ... explain what's going on,
 * please" and "it's oversimplified"): every organ carries its job on the chart, the organs move as the take plays (the
 * lungs breathe with your level, the throat shows the note it pulls to, the skull ripples with the echo, the mouth
 * opens), and the chart is drawn darker and sketchier with bone and veins. Each organ has a settings screw (MM-P115);
 * its knobs show beside the body on a wide screen, under it on a phone. Ten presets and the Throat's Shift (MM-P121).
 */
@Composable
fun VoxScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    ScrollPane(hPad = 14.dp, vPad = 0.dp, tag = "vox-screen") {
        TakeStrip(state, "vox")
        PresetBar(state, "vox")
        Note("Tap an organ to switch it on; the screw by its name opens its knobs. The Throat pulls to the mess's key (${Theory.NN[state.project.root]} ${state.project.scale.lowercase()}).",
            modifier = Modifier.padding(bottom = 8.dp).tagged("vox-note"))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 600.dp) Row {
                Box(Modifier.weight(1f)) { VoxBody(state) }
                Column(Modifier.width(300.dp).padding(start = 12.dp)) { VoxSide(state) }
            } else Column { VoxBody(state); VoxSide(state) }
        }
        // MM-P213: room under the body so the tray (StationTray) never hides the last of it
        if (state.voxOpen != null) androidx.compose.foundation.layout.Spacer(Modifier.height(TRAY_ROOM)) else T(" ", size = 30.sp)
    }
}

/** Beside or under the body: what each organ does (MM-P213: the open organ's knobs are in the bottom tray). */
@Composable
private fun VoxSide(state: AppState) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).tagged("vox-key")) {
        for (o in Vox.ALL) Row(Modifier.padding(vertical = 3.dp)) {
            T(o.name.uppercase(), size = 12.sp, color = if (o.id in state.voxOn) organColor(o.id) else C.Dim, spacing = .06.em, modifier = Modifier.width(70.dp))
            T(o.what, size = 12.sp, color = C.Cream, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
        }
    }
}

private const val VW = 320f
private const val VH = 440f

/** Where each organ is in the chart, in drawing units: what a tap or hold lands on. */
private val ORGAN_AT = linkedMapOf(
    "skull" to Rect(96f, 16f, 224f, 118f), "mouth" to Rect(124f, 120f, 196f, 158f), "throat" to Rect(136f, 160f, 184f, 234f),
    "lungs" to Rect(56f, 240f, 264f, 396f), "breath" to Rect(226f, 92f, 318f, 182f),
)

/** Where each organ's label (name, job, settings screw) sits, in drawing units, and the point its leader line reaches. */
private val LABEL_AT = linkedMapOf(
    "skull" to (Rect(2f, 14f, 96f, 58f) to Offset(118f, 60f)),
    "mouth" to (Rect(2f, 112f, 96f, 156f) to Offset(132f, 140f)),
    "throat" to (Rect(2f, 176f, 108f, 220f) to Offset(146f, 200f)),
    "breath" to (Rect(214f, 186f, 318f, 230f) to Offset(262f, 168f)),
    "lungs" to (Rect(108f, 398f, 222f, 440f) to Offset(160f, 380f)),
)

internal fun organColor(id: String): Color = when (id) {
    "skull" -> C.Purple
    "mouth" -> C.Pink
    "throat" -> Color(C.skin.sky)
    "lungs" -> C.Riot
    else -> C.Lime
}

@Composable
private fun VoxBody(state: AppState) {
    val room = state.liveRoom
    val on = state.voxOn.toSet()
    val recording = room.want == "vox" && state.micOn
    val playing = room.playing == "vox"
    val tick = frameTick(recording || playing) { recording || room.playPos("vox") >= 0f }
    // how loud right now: the mic while it records, the take where it is playing
    val level = if (recording) room.micLevel else if (playing) heardLevel(room) else 0f
    val sec = room.playSec()
    val note = if (playing && sec >= 0) room.heardNotes?.let { it.getOrNull((sec / .05).toInt()) } ?: -1 else -1
    val t = (tick / 1e9).toFloat()
    BoxWithConstraints(Modifier.fillMaxWidth().widthIn(max = 460.dp).aspectRatio(VW / VH).tagged("vox-body")) {
        val s = maxWidth / VW
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / VW
            withTransform({ scale(k, k, Offset.Zero) }) {
                chart(on, state.voxOpen, level, if (recording || playing) t else 0f, state.voxKnob("skull", 1), note >= 0)
            }
        }
        for ((id, r) in ORGAN_AT) Box(Modifier.offset(x = s * r.left, y = s * r.top).size(s * r.width, s * r.height).tagged("vox-$id")
            .tapOrHold(id, onTap = { state.voxSwitch(id); room.touched("vox") }, onHold = { state.voxOpen = if (state.voxOpen == id) null else id }))
        // the labels: name and job, and the settings screw
        for ((id, at) in LABEL_AT) {
            val o = Vox.organ(id) ?: continue
            val r = at.first
            val col = organColor(id)
            Row(Modifier.offset(x = s * r.left, y = s * r.top).size(s * r.width, s * r.height).tagged("vox-label-$id"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(o.name.uppercase(), size = 11.sp, color = if (id in on) col else Color(0xFFBFB29A), lines = 1, family = Block, spacing = .05.em)
                    T(o.job, size = 10.sp, color = Color(0xFFBFB29A), lines = 1, weight = FontWeight.Medium)
                }
                SettingsScrew({ state.voxOpen = if (state.voxOpen == id) null else id }, "vox-set-$id", state.voxOpen == id, "${o.name} settings", color = col)
            }
        }
        // the Throat shows the note it pulls to as the take plays
        if (note >= 0) T("→ " + Theory.NN[((note % 12) + 12) % 12] + (note / 12 - 1), size = 12.sp, color = organColor("throat"), lines = 1,
            modifier = Modifier.offset(x = s * 188f, y = s * 186f).tagged("vox-throat-note"))
    }
}

/** The playing take's loudness at the playhead (0..1). */
private fun heardLevel(room: com.tideclock.messmachine.LiveRoom): Float {
    val h = room.heard ?: return 0f
    val sec = room.playSec()
    if (sec < 0) return 0f
    val at = (sec * h.rate).toInt()
    val n = 1024
    var e = 0.0
    for (i in at until minOf(h.data.size, at + n)) e += h.data[i] * h.data[i]
    val rms = sqrt(e / n)
    return ((20 * kotlin.math.log10(maxOf(1e-5, rms)) + 48) / 40).toFloat().coerceIn(0f, 1f)
}

private val PAGE = Color(0xFF1B1411)
private val BONEV = Color(0xFFD9CBAA)
private val FLESH = Color(0xFF2B1A18)
private val VEINV = Color(0xFF9E1C2A)
private val HOLE = Color(0xFF090605)

/**
 * The anatomy chart in Tyler's pen: a dark stained page, the body in bone-white ink, the skull with its sutures and
 * sockets, ribs and spine behind the lungs, veins up the neck. An organ fills with its colour while it is on.
 * [level] (0..1) moves it: the lungs swell, the mouth opens, breath drifts out, the skull's ripples spread by its Mix.
 */
private fun DrawScope.chart(on: Set<String>, open: String?, level: Float, t: Float, skullMix: Float, pulling: Boolean) {
    fun w(id: String) = if (id == open) 3.6f else 2.2f
    fun tint(id: String, base: Color) = if (id in on) lerp(base, organColor(id), .7f) else base
    // the page: stained, darker at the edges
    drawRect(PAGE)
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .55f)), Offset(VW / 2, VH / 2), VW * .9f))
    for (i in 0 until 7) drawCircle(Color.Black.copy(alpha = .16f), 14f + hash01(i * 31) * 30f, Offset(hash01(i * 7 + 1) * VW, hash01(i * 13 + 2) * VH))
    // the body
    val body = Pen().m(160f, 12f)
        .c(232f, 12f, 240f, 110f, 196f, 150f).l(188f, 238f)
        .c(250f, 242f, 300f, 262f, 304f, 320f).l(304f, 398f).l(16f, 398f).l(16f, 320f)
        .c(20f, 262f, 70f, 242f, 132f, 238f).l(124f, 150f)
        .c(82f, 110f, 88f, 12f, 160f, 12f).z()
    drawPath(body.path(0f), Brush.verticalGradient(listOf(FLESH, lerp(FLESH, Color.Black, .4f)), 0f, VH))
    // the spine and the ribs, behind everything in the chest
    for (i in 0 until 12) { val y = 244f + i * 13f; drawRoundRect(BONEV.copy(alpha = .22f), Offset(154f, y), Size(12f, 9f), androidx.compose.ui.geometry.CornerRadius(3f)) }
    for (i in 0 until 6) for (sx in listOf(-1f, 1f)) {
        val y = 256f + i * 22f
        val rib = Pen().m(160f + sx * 8f, y).q(160f + sx * 90f, y - 6f, 160f + sx * 118f, y + 22f)
        drawPath(rib.path(.8f, i), BONEV.copy(alpha = .18f), style = Stroke(3f, cap = StrokeCap.Round))
    }
    // veins up the neck and over the shoulders
    for ((n, v) in listOf(
        Pen().m(150f, 236f).q(140f, 210f, 146f, 182f).q(150f, 170f, 142f, 156f),
        Pen().m(172f, 236f).q(182f, 214f, 176f, 190f).q(172f, 176f, 180f, 160f),
        Pen().m(120f, 246f).q(90f, 252f, 60f, 276f), Pen().m(200f, 246f).q(232f, 254f, 262f, 280f),
    ).withIndex()) drawPath(v.path(1.4f, n + 3), VEINV.copy(alpha = .75f), style = Stroke(1.4f, cap = StrokeCap.Round))
    inkPen(body, 2.6f, BONEV)

    // Lungs: two lobes that swell with the level, bronchi branching inside
    val swell = 1f + level * .07f
    for (sx in listOf(-1f, 1f)) withTransform({ scale(swell, swell, Offset(160f, 250f)) }) {
        val cx = 160f + sx * 54f
        val lobe = Pen().m(160f + sx * 10f, 246f)
            .c(cx + sx * 10f, 236f, cx + sx * 54f, 272f, cx + sx * 46f, 340f)
            .c(cx + sx * 40f, 394f, cx - sx * 32f, 394f, 160f + sx * 14f, 362f).z()
        fillPen(lobe, tint("lungs", Color(0xFF3A1F1F)))
        // bronchi: a trunk and two levels of branches
        for (b in 0 until 3) {
            val y0 = 262f + b * 30f
            val tip = Offset(cx + sx * (8f + b * 8f), y0 + 26f)
            drawLine(VEINV, Offset(160f + sx * 14f, y0), tip, 1.6f)
            drawLine(VEINV.copy(alpha = .8f), tip, Offset(tip.x + sx * 12f, tip.y + 10f), 1.1f)
            drawLine(VEINV.copy(alpha = .8f), tip, Offset(tip.x - sx * 4f, tip.y + 14f), 1.1f)
        }
        inkPen(lobe, w("lungs"), BONEV)
    }
    drawLine(BONEV, Offset(160f, 236f), Offset(160f, 254f), 2.4f)

    // Throat: the windpipe and its rings; it glows while it is pulling a note
    val pipe = Pen().m(148f, 158f).l(172f, 158f).l(174f, 238f).l(146f, 238f).z()
    fillPen(pipe, tint("throat", Color(0xFF332220)))
    if (pulling && "throat" in on) drawRect(Brush.verticalGradient(listOf(organColor("throat").copy(alpha = .6f), Color.Transparent)), Offset(146f, 158f), Size(28f, 80f))
    for (i in 0 until 7) drawLine(BONEV.copy(alpha = .7f), Offset(149f, 166f + i * 10.5f), Offset(171f, 166f + i * 10.5f), 1.3f)
    inkPen(pipe, w("throat"), BONEV)

    // Skull: bone inside the head, sockets, a cheekbone, the sutures; ripples spread from it with the echo
    val skull = Pen().m(160f, 22f).c(222f, 22f, 228f, 98f, 198f, 116f).l(122f, 116f).c(92f, 98f, 98f, 22f, 160f, 22f).z()
    fillPen(skull, tint("skull", Color(0xFF4A3E33)))
    drawCircle(HOLE, 11f, Offset(186f, 70f)); drawCircle(HOLE, 8f, Offset(136f, 72f))
    if ("skull" in on) { drawCircle(organColor("skull").copy(alpha = .8f), 3f, Offset(186f, 70f)); drawCircle(organColor("skull").copy(alpha = .8f), 2.2f, Offset(136f, 72f)) }
    val suture = Pen().m(124f, 42f); for (i in 1..10) suture.l(124f + i * 7.5f, if (i % 2 == 0) 42f else 36f)
    drawPath(suture.path(.8f), BONEV.copy(alpha = .55f), style = Stroke(1.2f))
    drawLine(BONEV.copy(alpha = .55f), Offset(150f, 92f), Offset(168f, 96f), 1.4f)
    inkPen(skull, w("skull"), BONEV)
    if ("skull" in on && level > .02f) for (i in 0 until 3) {
        val ph = ((t * .9f + i / 3f) % 1f)
        val rr = 60f + ph * 50f
        drawArc(organColor("skull").copy(alpha = (1 - ph) * .7f * (.3f + skullMix) * level.coerceAtLeast(.25f)), 200f, 140f, false,
            Offset(160f - rr, 70f - rr), Size(rr * 2, rr * 2), style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)))
    }

    // Mouth: lips that part with the level, a row of teeth behind
    val gap = 2f + level * 12f
    val upper = Pen().m(130f, 138f).c(146f, 124f, 174f, 124f, 190f, 138f).c(174f, 140f, 146f, 140f, 130f, 138f).z()
    val lower = Pen().m(130f, 138f + gap * .3f).c(146f, 138f + gap, 174f, 138f + gap, 190f, 138f + gap * .3f).c(174f, 154f + gap, 146f, 154f + gap, 130f, 138f + gap * .3f).z()
    drawRect(HOLE, Offset(134f, 137f), Size(52f, gap + 2f))
    for (i in 0 until 6) drawRect(BONEV.copy(alpha = .9f), Offset(137f + i * 8f, 138f), Size(5.5f, minOf(4f, gap)))
    fillPen(upper, tint("mouth", Color(0xFF5A2A2E))); fillPen(lower, tint("mouth", Color(0xFF5A2A2E)))
    inkPen(upper, w("mouth"), BONEV); inkPen(lower, w("mouth"), BONEV)

    // Breath: puffs out of the mouth, drifting further out the louder you are
    drawLine(BONEV.copy(alpha = .6f), Offset(196f, 140f), Offset(228f, 138f), 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f))
    for ((i, c0) in listOf(Offset(248f, 138f), Offset(278f, 124f), Offset(300f, 152f)).withIndex()) {
        val drift = if (level > .02f) ((t * 18f + i * 7f) % 10f) * level else 0f
        val c = Offset(c0.x + drift, c0.y - drift * .4f)
        val r = 16f + i * 3f
        val puff = Pen().oval(c.x, c.y, r, r * .85f)
        fillPen(puff, tint("breath", Color(0xFF2E2826)).copy(alpha = .95f))
        if ("breath" in on) for (g in 0 until 4) drawCircle(BONEV.copy(alpha = .5f), .9f, Offset(c.x - r * .4f + hash01(i * 9 + g) * r * .8f, c.y - r * .3f + hash01(i * 5 + g * 3) * r * .6f))
        inkPen(puff, w("breath"), BONEV)
    }

    // the label leader lines
    for ((id, at) in LABEL_AT) {
        val r = at.first; val p = at.second
        val from = Offset(if (p.x > r.right) r.right - 2f else if (p.x < r.left) r.left + 2f else (r.left + r.right) / 2, if (p.y > r.bottom) r.bottom else if (p.y < r.top) r.top else (r.top + r.bottom) / 2)
        drawLine(BONEV.copy(alpha = if (id in on) .8f else .4f), from, p, 1.1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 3f), 0f))
        drawCircle(if (id in on) organColor(id) else BONEV.copy(alpha = .6f), 2.4f, p)
    }
}

/** An organ's knobs, opened by its screw (or a hold on it). */
@Composable
internal fun VoxKnobsBody(state: AppState, o: Vox.Organ) {
    val col = organColor(o.id)
    val on = o.id in state.voxOn
    Column(Modifier.fillMaxWidth().tagged("vox-knobs")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(o.name.uppercase() + " · " + o.job, size = 12.sp, color = col, spacing = .06.em, lines = 1, modifier = Modifier.weight(1f))
            Btn(if (on) "On" else "Off", { state.voxSwitch(o.id); state.liveRoom.touched("vox") }, on = on, onColor = col, icon = "On / off", small = true, tag = "vox-knobs-onoff")
            CloseScrew({ state.voxOpen = null }, tag = "vox-knobs-close")
        }
        T(o.what, size = 12.sp, color = C.Dim, weight = FontWeight.Medium, modifier = Modifier.padding(bottom = 4.dp).tagged("vox-what"))
        for ((i, name) in o.knobs.withIndex()) {
            SliderRow(name, state.voxKnob(o.id, i), 0f..1f, { Vox.label(o.id, i, it) }, { x -> state.setVoxKnob(o.id, i, x); state.liveRoom.touched("vox") }, {}, accent = col)
        }
    }
}
