package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Vox

/**
 * MM-P101 (Dec 16, Tyler: "a medical diagram of somebody's mouth, throat, lungs, and each organ can be a different
 * unit"): Vox. A singer drawn like an anatomy chart; each organ is one effect. Tap an organ to switch it on, hold it for
 * its knobs. Rec records onto the picked pad through the organs that are on (no live monitoring, as the Pedal Station).
 */
@Composable
fun VoxScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val pad = state.project.sel
    ScrollPane(hPad = 14.dp, vPad = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(if (state.micOn) "■ Stop" else "● Rec into pad ${pad + 1}", { state.voxRec(pad) }, on = state.micOn, onColor = C.Riot, icon = "Rec", tag = "vox-rec")
            T("Sing into the phone. Rec runs the take through the organs that are on.", size = 13.sp, color = C.Cream, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
        }
        Note("The Throat pulls to the mess's key (${com.tideclock.messmachine.engine.Theory.NN[state.project.root]} ${state.project.scale.lowercase()}). You hear it all on the take.",
            modifier = Modifier.padding(bottom = 8.dp).tagged("vox-note"))
        VoxBody(state)
        state.voxOpen?.let { id -> Vox.organ(id)?.let { VoxKnobs(state, it) } }
        T(" ", size = 30.sp)
    }
}

private const val VW = 320f
private const val VH = 400f

/** Where each organ is in the chart, in drawing units: what a tap or hold lands on. */
private val ORGAN_AT = linkedMapOf(
    "skull" to Rect(90f, 14f, 230f, 120f), "mouth" to Rect(124f, 122f, 196f, 156f), "throat" to Rect(136f, 160f, 184f, 232f),
    "lungs" to Rect(56f, 236f, 264f, 392f), "breath" to Rect(232f, 92f, 318f, 180f),
)

private fun organColor(id: String): Color = when (id) {
    "skull" -> Color(0xFF9A6BE0)
    "mouth" -> Color(0xFFE84A7A)
    "throat" -> Color(0xFF3FA8D8)
    "lungs" -> Color(0xFFE2493B)
    else -> Color(0xFF7BC74D)
}

@Composable
private fun VoxBody(state: AppState) {
    val on = state.voxOn.toSet()
    BoxWithConstraints(Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(VW / VH).tagged("vox-body")) {
        val s = maxWidth / VW
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / VW
            withTransform({ scale(k, k, Offset.Zero) }) { chart(on, state.voxOpen) }
        }
        for ((id, r) in ORGAN_AT) Box(Modifier.offset(x = s * r.left, y = s * r.top).size(s * r.width, s * r.height).tagged("vox-$id")
            .tapOrHold(id, onTap = { state.voxSwitch(id) }, onHold = { state.voxOpen = if (state.voxOpen == id) null else id }))
    }
}

private val INKV = Color(0xFF141215)
private val PAPERV = Color(0xFFF3EAD6)

/** The anatomy chart: paper body, ink lines, each organ filled with its colour while it is on. */
private fun DrawScope.chart(on: Set<String>, open: String?) {
    fun fillOrgan(id: String): Color = if (id in on) organColor(id) else PAPERV
    fun stroke(id: String) = Stroke(if (id == open) 4.5f else 2.6f, cap = StrokeCap.Round)
    // the body's outline: head, neck, shoulders, chest
    val body = Path().apply {
        moveTo(160f, 12f)
        cubicTo(230f, 12f, 238f, 110f, 196f, 150f); lineTo(188f, 236f)
        cubicTo(250f, 240f, 300f, 262f, 304f, 320f); lineTo(304f, 398f); lineTo(16f, 398f); lineTo(16f, 320f)
        cubicTo(20f, 262f, 70f, 240f, 132f, 236f); lineTo(124f, 150f)
        cubicTo(82f, 110f, 90f, 12f, 160f, 12f); close()
    }
    drawPath(body, PAPERV)
    drawPath(body, INKV, style = Stroke(3f))
    // Skull: the dotted bone inside the head
    val skull = Path().apply { moveTo(160f, 24f); cubicTo(220f, 24f, 224f, 96f, 196f, 116f); lineTo(124f, 116f); cubicTo(96f, 96f, 100f, 24f, 160f, 24f); close() }
    drawPath(skull, fillOrgan("skull"), alpha = if ("skull" in on) .55f else 1f)
    drawPath(skull, INKV, style = Stroke(stroke("skull").width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), 0f)))
    // the eye socket and the ear: small reference lines, like a chart
    drawCircle(INKV, 9f, Offset(186f, 70f), style = Stroke(2f))
    drawLine(INKV, Offset(110f, 64f), Offset(110f, 86f), 2f)
    // Mouth: the lips
    val lips = Path().apply { moveTo(130f, 138f); cubicTo(146f, 124f, 174f, 124f, 190f, 138f); cubicTo(174f, 154f, 146f, 154f, 130f, 138f); close() }
    drawPath(lips, fillOrgan("mouth")); drawPath(lips, INKV, style = stroke("mouth"))
    drawLine(INKV, Offset(134f, 138f), Offset(186f, 138f), 2f)
    // Throat: the windpipe, its rings
    drawRoundRect(fillOrgan("throat"), Offset(146f, 158f), Size(28f, 80f), androidx.compose.ui.geometry.CornerRadius(10f))
    drawRoundRect(INKV, Offset(146f, 158f), Size(28f, 80f), androidx.compose.ui.geometry.CornerRadius(10f), style = stroke("throat"))
    for (i in 0 until 6) drawLine(INKV, Offset(148f, 168f + i * 12f), Offset(172f, 168f + i * 12f), 1.6f)
    // Lungs: two lobes off the windpipe
    for (sx in listOf(-1f, 1f)) {
        val cx = 160f + sx * 54f
        val lobe = Path().apply {
            moveTo(160f + sx * 10f, 244f)
            cubicTo(cx + sx * 10f, 236f, cx + sx * 52f, 270f, cx + sx * 44f, 340f)
            cubicTo(cx + sx * 38f, 392f, cx - sx * 30f, 392f, 160f + sx * 14f, 360f)
            close()
        }
        drawPath(lobe, fillOrgan("lungs")); drawPath(lobe, INKV, style = stroke("lungs"))
        for (b in 0 until 3) drawLine(INKV, Offset(160f + sx * 14f, 262f + b * 26f), Offset(cx + sx * (6f + b * 6f), 286f + b * 26f), 1.4f)
    }
    drawLine(INKV, Offset(160f, 238f), Offset(160f, 252f), 2.4f)
    // Breath: puffs out of the mouth
    for ((i, c) in listOf(Offset(248f, 138f), Offset(278f, 124f), Offset(300f, 150f)).withIndex()) {
        val r = 16f + i * 3f
        drawCircle(fillOrgan("breath"), r, c); drawCircle(INKV, r, c, style = stroke("breath"))
    }
    drawLine(INKV, Offset(196f, 140f), Offset(232f, 138f), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f))
}

/** An organ's knobs, opened by a hold on it. */
@Composable
private fun VoxKnobs(state: AppState, o: Vox.Organ) {
    val col = organColor(o.id)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).sticker(C.Well, shadow = 0.dp, border = 2.dp, borderColor = col).padding(10.dp).tagged("vox-knobs")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(o.name.uppercase() + if (o.id in state.voxOn) " · ON" else " · OFF", size = 12.sp, color = col, spacing = .08.em, modifier = Modifier.weight(1f))
            CloseScrew({ state.voxOpen = null }, tag = "vox-knobs-close")
        }
        for ((i, name) in o.knobs.withIndex()) {
            SliderRow(name, state.voxKnob(o.id, i), 0f..1f, { Vox.label(o.id, i, it) }, { x -> state.setVoxKnob(o.id, i, x) }, {}, accent = col)
        }
    }
}
