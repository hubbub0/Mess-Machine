package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.MidiTarget
import com.tideclock.messmachine.engine.Snap
import com.tideclock.messmachine.engine.Synth
import com.tideclock.messmachine.snapOn
import com.tideclock.messmachine.switchSnap
import com.tideclock.messmachine.snapGlideOn
import com.tideclock.messmachine.synthShown
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * MM-P20 (Dec 7, Tyler approved the look on a live mockup): the Analog synth's Simple view as three objects you pull
 * to fill, drawn in Tyler's own style (shaky black pen on a cream paper sticker, spiral pupils, packed teeth, drips,
 * stipple, Sharpie colour only where it shows a value).
 *  - Mouth (oscillator): the lips are Wave; the lower lip is the waveform and the lower teeth sit on it.
 *  - Eye (filter): lid Cutoff, spiral iris Resonance, hairy brow Env amount (both ways), red veins and the bag
 *    under the eye Drive.
 *  - Letter (amp envelope): left of the page Attack, right Release; the page's top edge is the envelope.
 * Each part is the same control as the knob it replaces: the same setSynth, the same knob curve and feel (the whole
 * range over about 200 dp of drag), double tap for the default, a tap aims the MIDI map at it. Geometry is the
 * mockup's, in its 160 by 150 drawing units, scaled to the object's width.
 */

private val INK = Color(0xFF141215)
private val PAPER = Color(0xFFF3EAD6)
private val GUM = Color(0xFF2A0C12)
private val TONGUE = Color(0xFFC2375A)
private val VEIN = Color(0xFFD8283A)
private val DROOL = Color(0xFFD9F2FF)
private val STAMP = Color(0xFFFFF4E2)
private val SHUT = Color(0xFF6B6255)

/** The seven Simple controls of the Analog synth, in the order the objects show them. */
val OBJ_IDS = listOf("w1", "cut", "res", "fenv", "drive", "aa", "ar")

/** A part's tagged spot, in drawing units (what a test or the FAQ finds; the touch itself goes by objHit). */
private class ObjPart(val id: String, val box: Rect)

private fun partsOf(kind: String): List<ObjPart> = when (kind) {
    "mouth" -> listOf(ObjPart("w1", Rect(8f, 22f, 152f, 138f)))
    "eye" -> listOf(
        ObjPart("fenv", Rect(40f, 6f, 120f, 42f)), ObjPart("cut", Rect(35f, 48f, 125f, 74f)),
        ObjPart("res", Rect(62f, 79f, 98f, 115f)), ObjPart("drive", Rect(40f, 120f, 120f, 138f)),
    )
    // MM-P21 (Dec 8): the Full view's second Mouth (oscillator 2), the cauldron (mixer) and the second Letter
    "mouth2" -> listOf(ObjPart("w2", Rect(8f, 22f, 152f, 138f)))
    "cauldron" -> listOf(
        ObjPart("spread", Rect(20f, 2f, 140f, 40f)), ObjPart("uni", Rect(20f, 40f, 140f, 70f)),
        ObjPart("noise", Rect(24f, 70f, 136f, 100f)), ObjPart("sub", Rect(24f, 100f, 136f, 144f)),
    )
    "letter2" -> listOf(ObjPart("fa", Rect(14f, 26f, 80f, 144f)), ObjPart("fr", Rect(80f, 26f, 146f, 144f)))
    else -> listOf(ObjPart("aa", Rect(14f, 26f, 80f, 144f)), ObjPart("ar", Rect(80f, 26f, 146f, 144f)))
}

/** Which part a touch at (x, y) in drawing units lands on. */
private fun objHit(kind: String, x: Float, y: Float): String = when (kind) {
    "mouth" -> "w1"
    "mouth2" -> "w2"
    "cauldron" -> when {
        y < 40f -> "spread"
        y < 70f -> "uni"
        y < 100f -> "noise"
        else -> "sub"
    }
    "letter2" -> if (x < 80f) "fa" else "fr"
    "eye" -> when {
        y < 44f -> "fenv"
        hypot(x - 80f, y - 97f) <= 24f -> "res"
        y < 97f -> "cut"
        else -> "drive"
    }
    else -> if (x < 80f) "aa" else "ar"
}

/** What the gestures call; rebuilt each composition and read through rememberUpdatedState. */
private class ObjCtl(
    val param: (String) -> Synth.Param?, val value: (String) -> Double,
    val put: (String, Double, Boolean) -> Unit, val aim: (String) -> Unit, val hold: (String) -> Unit,
)

/** The Simple view of the Analog synth: Mouth, Eye and Letter in a row, and the readout under them. */
@Composable
fun SynthObjects(state: AppState, pad: Int, sp: Synth.Patch) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    var held by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("cut") }
    fun param(id: String): Synth.Param? = sp.kind.params.firstOrNull { it.id == id }
    val ks = OBJ_IDS.associateWith { id -> (param(id)?.toKnob(sp.get(id)) ?: 0.0).toFloat() }
    val ctl = ObjCtl(
        param = { id -> param(id) },
        value = { id -> sp.get(id) },
        // the knob's own wiring: aim the MIDI map at it, then turn it (drags commit when the finger lifts)
        put = { id, x, c -> state.midiAim(MidiTarget("knob", pad, 0, id)); state.setSynth(pad, id, x, c) },
        aim = { id -> state.midiAim(MidiTarget("knob", pad, 0, id)) },
        hold = { id -> held = id; if (id.isNotEmpty()) last = id },
    )
    val lime = C.Lime
    val teal = C.Teal
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp, end = 4.dp)) {
        val kOf = { id: String -> ks[id] ?: 0f }; val rawOf = { id: String -> sp.get(id).toFloat() }
        val col = { id: String -> if (id == "w1") lime else teal }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ObjCell("mouth", "Mouth", "oscillator", lime, ctl, Modifier.weight(1f), held, objGlows("mouth", kOf, rawOf), col) { mouth(sp.get("w1").toFloat(), ks.getValue("w1"), lime) }
            ObjCell("eye", "Eye", "filter", teal, ctl, Modifier.weight(1f), held, objGlows("eye", kOf, rawOf), col) {
                eye(ks.getValue("cut"), ks.getValue("res"), ks.getValue("fenv"), sp.get("fenv").toFloat(), sp.get("drive").toFloat(), ks.getValue("drive"), teal)
            }
            ObjCell("letter", "Letter", "envelope", teal, ctl, Modifier.weight(1f), held, objGlows("letter", kOf, rawOf), col) { letter(ks.getValue("aa"), ks.getValue("ar"), teal) }
        }
        ObjReadout(state, pad, sp, held, last) { if (it == "w1") lime else teal }
    }
}

/** While a part is held: its name and value, the same words the knob shows; otherwise the last one, dimmed. */
@Composable
private fun ObjReadout(state: AppState, pad: Int, sp: Synth.Patch, held: String, last: String, colorOf: (String) -> Color) {
    val id = held.ifEmpty { last }
    val pm = sp.kind.params.firstOrNull { it.id == id }
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(40.dp).background(C.Well, shape).border(1.dp, C.Card2, shape)
            .padding(horizontal = 12.dp).tagged("obj-readout"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        if (pm != null) {
            val on = held.isNotEmpty()
            val here = MidiTarget("knob", pad, 0, id)
            val badge = if (!state.midiMapOn) "" else if (state.midiCursor == here) "turn a knob" else state.midiMappedTo(here)
            // MM-P154: an FM eye or drip says which operator it is, and a ratio its tone family
            val op = sp.kind == Synth.FM && pm.group.startsWith("Operator ")
            T(if (op) pm.name + " " + pm.group.removePrefix("Operator ") else pm.name, size = 14.sp, color = if (on) colorOf(id) else C.Dim, lines = 1)
            val word = if (op && pm.id.startsWith("r")) " " + fmRatioWord(sp, pm.id.drop(1).toIntOrNull() ?: 1) else ""
            if (badge.isEmpty()) T(state.synthShown(pm, sp.get(id)) + word, size = 14.sp, color = if (on) C.Cream else C.Dim, lines = 1, family = Mono, weight = FontWeight.Bold)
            else T(badge.uppercase(), size = 12.sp, color = C.Yellow, lines = 1, family = Mono)
            // MM-P157: a pitch or speed part (the kit's belly Tune, the UFO's Rate) has its Snap key by the readout
            val sk = Snap.kindOf(id)
            if (sk != 0) SnapKey(state.snapOn(sk), "readout-snap", glide = sk == 1 && state.snapGlideOn()) { state.switchSnap(sk) }
        }
    }
}

/**
 * One object: its drawing, its parts' tagged spots, its name. Drag a part up or down; double tap resets it. MM-P133:
 * [glow] outlines every part it has ([held] lights up), in [colorOf]'s colours.
 */
@Composable
private fun ObjCell(kind: String, name: String, sub: String, color: Color, ctl: ObjCtl, modifier: Modifier, held: String = "",
                    glow: List<Glow> = emptyList(), colorOf: (String) -> Color = { color }, art: DrawScope.() -> Unit) {
    val pulse = glowPulse(kind, held)
    val now by rememberUpdatedState(ctl)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(160f / 150f).tagged("obj-$kind").pointerInput(kind) {
                var tapId = ""
                var tapUp = 0L
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    val u = size.width / 160f
                    val id = objHit(kind, d.position.x / u, d.position.y / u)
                    val pm = now.param(id) ?: return@awaitEachGesture
                    now.hold(id)
                    var k = pm.toKnob(now.value(id))
                    var lastY = d.position.y
                    var moved = false
                    var lifted = false
                    var upAt = d.uptimeMillis
                    val span = 200.dp.toPx()
                    val slop = 6.dp.toPx()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) { lifted = true; upAt = c.uptimeMillis; break }
                        if (!moved && abs(c.position.y - d.position.y) + abs(c.position.x - d.position.x) < slop) continue
                        moved = true
                        k = (k + ((lastY - c.position.y) / span).toDouble()).coerceIn(0.0, 1.0)
                        lastY = c.position.y
                        now.put(id, pm.fromKnob(k), false)
                        c.consume()
                    }
                    now.hold("")
                    if (moved) now.put(id, pm.fromKnob(k), true)
                    else if (lifted) {
                        val gap = d.uptimeMillis - tapUp
                        if (id == tapId && gap in 0..viewConfiguration.doubleTapTimeoutMillis) { now.put(id, pm.def, true); tapId = "" }
                        else { now.aim(id); tapId = id; tapUp = upAt }
                    }
                }
            },
        ) {
            val s = maxWidth / 160f
            Canvas(Modifier.fillMaxSize()) {
                val k = size.width / 160f
                withTransform({ scale(k, k, Offset.Zero) }) { art() }
            }
            // MM-P133: the glows on their own layer, so a pulse redraws only them
            if (glow.isNotEmpty()) Canvas(Modifier.fillMaxSize().tagged("glow-$kind")) {
                val k = size.width / 160f
                withTransform({ scale(k, k, Offset.Zero) }) { glows(glow, held, pulse.value, colorOf) }
            }
            for (p in partsOf(kind)) Box(Modifier.offset(x = s * p.box.left, y = s * p.box.top).size(s * p.box.width, s * p.box.height).tagged("obj-${p.id}"))
        }
        T(name, size = 14.sp, color = color, lines = 1, family = Block, weight = FontWeight.Black)
        T(sub, size = 10.sp, color = C.Dim, lines = 1, weight = FontWeight.Medium)
    }
}

/* ---------------- the pen ---------------- */

/** The same pseudo-random numbers the mockup used, so the teeth and hairs land where Tyler saw them. */
private class Rnd(private var s: Long) {
    fun next(): Float { s = s * 16807 % 2147483647; return (s.toDouble() / 2147483647).toFloat() }
}

/** Smooth noise from a position: a shaky pen that never changes from frame to frame. */
private fun wob(x: Float, y: Float, k: Int): Float {
    val a = k * 2.399f
    return sin(x * .21f + y * .13f + a) * .55f + sin(x * .07f - y * .19f + a * 1.7f) * .3f + sin(x * .53f + y * .47f + a * 3.1f) * .15f
}

/** A sketch in drawing units: lines and curves flattened to points, so the pen can shake them. */
private class Sk {
    private val subs = ArrayList<MutableList<Offset>>()
    private val shut = ArrayList<Boolean>()
    private var px = 0f
    private var py = 0f

    fun m(x: Float, y: Float): Sk { subs.add(mutableListOf(Offset(x, y))); shut.add(false); px = x; py = y; return this }
    fun l(x: Float, y: Float): Sk { subs.last().add(Offset(x, y)); px = x; py = y; return this }
    fun lr(dx: Float, dy: Float): Sk = l(px + dx, py + dy)
    fun q(x1: Float, y1: Float, x: Float, y: Float): Sk {
        val x0 = px; val y0 = py
        for (i in 1..10) { val t = i / 10f; val u = 1 - t; subs.last().add(Offset(u * u * x0 + 2 * u * t * x1 + t * t * x, u * u * y0 + 2 * u * t * y1 + t * t * y)) }
        px = x; py = y; return this
    }
    fun c(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float): Sk {
        val x0 = px; val y0 = py
        for (i in 1..14) {
            val t = i / 14f; val u = 1 - t
            subs.last().add(Offset(u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x, u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y))
        }
        px = x; py = y; return this
    }
    fun z(): Sk { shut[shut.size - 1] = true; return this }

    /** The path, each point pushed by the noise up to [shake] units (long lines are cut into short steps first). */
    fun path(shake: Float): Path {
        val p = Path()
        for ((n, pts) in subs.withIndex()) {
            if (pts.isEmpty()) continue
            val all = if (shut[n] && pts.size > 1) pts + pts[0] else pts
            fun put(o: Offset, first: Boolean) {
                val x = o.x + shake * wob(o.x, o.y, 1)
                val y = o.y + shake * wob(o.x, o.y, 2)
                if (first) p.moveTo(x, y) else p.lineTo(x, y)
            }
            put(all[0], true)
            for (i in 1 until all.size) {
                val a = all[i - 1]; val b = all[i]
                val steps = maxOf(1, ceil((b - a).getDistance() / 4f).toInt())
                for (j in 1..steps) { val t = j / steps.toFloat(); put(Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t), false) }
            }
            if (shut[n]) p.close()
        }
        return p
    }
}

private fun spiral(cx: Float, cy: Float, r: Float, turns: Float): Sk {
    val sk = Sk()
    val n = maxOf(2, (60 * turns).roundToInt())
    for (i in 0..n) {
        val a = i.toFloat() / n * turns * 2 * PI.toFloat(); val rr = r * i / n
        if (i == 0) sk.m(cx + cos(a) * rr, cy + sin(a) * rr) else sk.l(cx + cos(a) * rr, cy + sin(a) * rr)
    }
    return sk
}

private fun DrawScope.ink(sk: Sk, w: Float = 2.4f, color: Color = INK, dash: FloatArray? = null) =
    drawPath(sk.path(1.4f), color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash?.let { PathEffect.dashPathEffect(it, 0f) }))

private fun DrawScope.fill(sk: Sk, c: Color, alpha: Float = 1f) = drawPath(sk.path(0f), c, alpha)

/** The paper sticker under an object: the shape, grown by a fat paper edge. */
private fun DrawScope.sticker(sk: Sk, w: Float) {
    val p = sk.path(0f)
    drawPath(p, PAPER, style = Stroke(w, join = StrokeJoin.Round))
    drawPath(p, PAPER)
}

/** Sharpie streaks: diagonal stripes, a solid band and a half-strength one, tilted like the mockup's marker. */
private fun stripes(c: Color): Brush {
    val a = -32.0 * PI / 180.0
    return Brush.linearGradient(
        0f to c, .68f to c, .69f to c.copy(alpha = .5f), 1f to c.copy(alpha = .5f),
        start = Offset.Zero, end = Offset((5 * cos(a)).toFloat(), (5 * sin(a)).toFloat()), tileMode = TileMode.Repeated,
    )
}

/** The marker fill: rises from the bottom of [box] to [k] of its height, inside a wobblier copy of the shape. */
private fun DrawScope.marker(sk: Sk, box: Rect, k: Float, c: Color) {
    if (k <= 0f) return
    val top = box.top + box.height * (1 - k.coerceIn(0f, 1f))
    clipRect(box.left - 8f, top, box.right + 8f, box.bottom + 8f) {
        clipPath(sk.path(3f)) { drawRect(stripes(c), Offset(box.left - 12f, box.top - 12f), Size(box.width + 24f, box.height + 24f)) }
    }
}

/** A part: paper, then the colour rising to its value, then the ink outline. */
private fun DrawScope.part(sk: Sk, box: Rect, k: Float, c: Color, paper: Color = PAPER, outline: Boolean = true) {
    fill(sk, paper)
    marker(sk, box, k, c)
    if (outline) ink(sk)
}

private fun DrawScope.stip(vararg d: Float) { var i = 0; while (i + 2 < d.size) { drawCircle(INK, d[i + 2], Offset(d[i], d[i + 1])); i += 3 } }

/* ---------------- the Mouth ---------------- */

/** The waveform 0..1 at t (0..1) for a Wave value w (0 sine, 1 triangle, 2 saw, 3 square), morphing in between. */
private fun waveAt(t: Float, w: Float): Float {
    val sh = floatArrayOf(sin(PI.toFloat() * t), 1 - abs(2 * t - 1), .25f + .75f * ((t * 4) % 1f), if (t > .08f && t < .92f) 1f else 0f)
    val i = floor(w).toInt().coerceIn(0, 2); val f = (w - i).coerceIn(0f, 1f)
    return sh[i] * (1 - f) + sh[i + 1] * f
}

/** One lower tooth's outline, 13 points from left to right: a round nub, a V, a fang or a block. */
private fun tooth(kind: Int, h: Float): List<Offset> = List(13) { j ->
    val u = j / 12f
    when (kind) {
        0 -> Offset(-4.5f + 9 * u, -3.2f * h * u * (1 - u))
        1 -> { val up = 3.5f / 9f; Offset(-4.5f + 9 * u, -h * (if (u <= up) u / up else (1 - u) / (1 - up))) }
        2 -> Offset(-4.5f + 9 * u, -(h + 5) * (1 - abs(2 * u - 1)))
        else -> when (j) { 0 -> Offset(-4.5f, 0f); 12 -> Offset(4.5f, 0f); else -> Offset(-4.5f + 9f * (j - 1) / 10f, -h) }
    }
}

/** The Mouth's lips, in its own drawing units (also the outline its glow follows). */
private fun lipsSk(): Sk {
    val x0 = 26f; val x1 = 134f; val y0 = 60f
    return Sk().m(x0 - 12, y0 + 2).c(x0 - 6, y0 - 22, x0 + 30, y0 - 34, 80f, y0 - 28).c(x1 - 30, y0 - 34, x1 + 6, y0 - 22, x1 + 12, y0 + 2)
        .c(x1 + 18, y0 + 44, x1 - 14, y0 + 70, 80f, y0 + 72).c(x0 + 14, y0 + 70, x0 - 18, y0 + 44, x0 - 12, y0 + 2).z()
}

private fun DrawScope.mouth(w: Float, k: Float, lime: Color) {
    val rnd = Rnd(21)
    val x0 = 26f; val x1 = 134f; val y0 = 60f; val dd = 42f
    fun lipY(t: Float) = y0 + 8 + dd * waveAt(t, w)
    val open = Sk().m(x0, y0).q(80f, y0 - 12, x1, y0)
    for (i in 44 downTo 0) { val t = i / 44f; open.l(x0 + (x1 - x0) * t, lipY(t)) }
    open.z()
    val lips = lipsSk()
    val upper = ArrayList<Sk>()
    for (i in 0 until 11) {
        val a = x0 + 6 + i * 9.4f; val h = 8 + rnd.next() * 6; val yy = y0 - 5 + abs(i - 5) * .9f
        upper.add(Sk().m(a, yy).l(a, yy + h).q(a + 4, yy + h + 3, a + 8, yy + h).l(a + 8, yy))
    }
    // the lower teeth stand on the wave, and change shape with it
    val ka = floor(w).toInt().coerceIn(0, 2); val kf = (w - ka).coerceIn(0f, 1f)
    val lower = ArrayList<Sk>()
    for (i in 0 until 9) {
        val t = .08f + i * .105f; val x = x0 + (x1 - x0) * t; val y = lipY(t); val h = 7 + rnd.next() * 4
        val pa = tooth(ka, h); val pb = tooth(ka + 1, h)
        val sk = Sk()
        for (j in pa.indices) {
            val px = x + pa[j].x + (pb[j].x - pa[j].x) * kf; val py = y + pa[j].y + (pb[j].y - pa[j].y) * kf
            if (j == 0) sk.m(px, py) else sk.l(px, py)
        }
        lower.add(sk)
    }
    val tongue = Sk().m(58f, y0 + 40).c(60f, y0 + 22, 100f, y0 + 22, 104f, y0 + 40).c(100f, y0 + 52, 62f, y0 + 52, 58f, y0 + 40).z()
    val drool = Sk().m(x1 - 2, y0 + 14).c(x1 + 2, y0 + 26, x1 - 1, y0 + 40, x1 + 1, y0 + 50).c(x1 + 7, y0 + 56, x1 - 5, y0 + 60, x1 - 3, y0 + 50)
        .c(x1 - 3, y0 + 40, x1 - 6, y0 + 26, x1 - 2, y0 + 14).z()

    sticker(lips, 10f)
    part(lips, Rect(x0 - 18, y0 - 34, x1 + 18, y0 + 72), k, lime)
    fill(open, GUM)
    clipPath(open.path(0f)) {
        fill(tongue, TONGUE)
        stip(70f, y0 + 38, 1.2f, 78f, y0 + 33, 1.1f, 88f, y0 + 37, 1.3f, 95f, y0 + 42, 1f, 82f, y0 + 44, 1f)
        for (t in upper + lower) { fill(t, PAPER); ink(t, 1.6f) }
    }
    ink(open)
    fill(drool, DROOL, .85f)
    ink(drool, 1.6f)
    stip(30f, 40f, 1.1f, 40f, 34f, .9f, 118f, 34f, 1f, 128f, 42f, 1.2f, 22f, 72f, 1f, 140f, 76f, .9f, 60f, 124f, 1f, 100f, 126f, 1.1f)
}

/* ---------------- the Eye ---------------- */

// the Eye's parts, in its own drawing units, shared by the drawing and the glows (MM-P133)
private fun bagSk(): Sk { val cx = 80f; val cy = 92f; val r = 45f
    return Sk().m(cx - r * .75f, cy + r * .5f).q(cx, cy + r * .92f, cx + r * .75f, cy + r * .5f).q(cx, cy + r * 1.3f, cx - r * .75f, cy + r * .5f).z() }
private fun irisSk(): Sk = oval(80f, 97f, 20f, 20f)
private fun browSk(env: Float): Sk { val cx = 80f; val by = 24 - env * 9; val tilt = env * -6
    return Sk().m(cx - 40, by + 8 + tilt).c(cx - 24, by - 6, cx + 24, by - 6, cx + 40, by + 8 - tilt).l(cx + 38, by + 16 - tilt)
        .c(cx + 20, by + 3, cx - 20, by + 3, cx - 38, by + 16 + tilt).z() }
/** The lid's lower edge, where Cutoff leaves it. */
private fun lidEdgeSk(kCut: Float): Sk { val cx = 80f; val cy = 92f; val r = 45f; val lidE = cy - r + (1 - kCut) * r * 1.55f
    return Sk().m(cx - r + 2, lidE).q(cx, lidE + r * .42f, cx + r - 2, lidE) }

private fun DrawScope.eye(kCut: Float, kRes: Float, kEnv: Float, env: Float, drv: Float, kDrive: Float, teal: Color) {
    val cx = 80f; val cy = 92f; val r = 45f
    val ball = Sk().m(cx - r, cy).c(cx - r, cy - r * .6f, cx - r * .55f, cy - r - 2, cx + 2, cy - r).c(cx + r * .6f, cy - r + 1, cx + r + 2, cy - r * .5f, cx + r, cy + 2)
        .c(cx + r - 1, cy + r * .6f, cx + r * .5f, cy + r + 1, cx - 1, cy + r).c(cx - r * .6f, cy + r, cx - r - 1, cy + r * .5f, cx - r, cy).z()
    // the lid: shut is low and dark, wide open is a thin fold at the top
    val lidE = cy - r + (1 - kCut) * r * 1.55f
    val lid = Sk().m(cx - r - 6, lidE).q(cx, lidE + r * .42f, cx + r + 6, lidE).l(cx + r + 6, cy - r - 8).l(cx - r - 6, cy - r - 8).z()
    val lashes = Sk(); val r1 = Rnd(33)
    for (i in 0 until 9) {
        val t = i / 8f; val x = cx - r + 4 + t * (2 * r - 8); val y = lidE + r * .42f * (1 - (2 * t - 1) * (2 * t - 1)) * .5f
        lashes.m(x, y).lr((t - .5f) * 10, 7 + r1.next() * 5)
    }
    // red veins: more of them, the dirtier it gets
    val veins = Sk(); val r2 = Rnd(34); val nv = (drv * 8).roundToInt()
    for (i in 0 until 8) {
        val j1 = r2.next() * 6 - 3; val j2 = r2.next() * 6 - 3
        if (i >= nv) continue
        val a = i / 8f * 2 * PI.toFloat() + .4f
        veins.m(cx + cos(a) * r * .95f, cy + sin(a) * r * .95f).q(cx + cos(a + .25f) * r * .62f, cy + sin(a + .25f) * r * .62f, cx + cos(a) * r * .5f, cy + sin(a) * r * .5f).lr(j1, j2)
    }
    // the bag under the eye, which fills with Drive
    val bag = bagSk()
    val ix = cx; val iy = cy + 5; val ir = 20f
    val iris = irisSk()
    // the brow: raised for plus, furrowed for minus
    val by = 24 - env * 9; val tilt = env * -6
    val brow = browSk(env)
    val hair = Sk(); val r3 = Rnd(35)
    for (i in 0 until 26) {
        val t = i / 25f; val x = cx - 38 + t * 76; val yb = by + 10 + tilt * (1 - 2 * t) - sin(PI.toFloat() * t) * 10
        hair.m(x, yb + 4).lr(2 + r3.next() * 4, -8 - r3.next() * 6)
    }

    sticker(ball, 11f)
    fill(ball, PAPER)
    ink(veins, 1.4f, VEIN)
    part(iris, Rect(ix - ir, iy - ir, ix + ir, iy + ir), kRes, teal)
    ink(spiral(ix, iy, ir * .8f, 1.4f + kRes * 3.6f), 2.2f)
    drawCircle(Color.White, 3f, Offset(ix + 6, iy - 7))
    clipPath(ball.path(0f)) {
        part(bag, Rect(cx - r * .75f, cy + r * .5f, cx + r * .75f, cy + r * .9f), kDrive, teal, outline = false)
        part(lid, Rect(cx - r, cy - r, cx + r, cy + r * .7f), kCut, teal, paper = lerp(PAPER, SHUT, (1 - kCut) * .75f))
    }
    ink(ball)
    ink(lashes)
    ink(Sk().m(cx - r * .75f, cy + r * .5f).q(cx, cy + r * .92f, cx + r * .75f, cy + r * .5f))
    // the brow and its hairs sit off the ball, so they get their own scrap of paper (black pen on a dark skin vanishes)
    sticker(Sk().m(cx - 45, by + 19 + tilt).c(cx - 26, by - 24, cx + 26, by - 24, cx + 45, by + 19 - tilt).q(cx, by + 12, cx - 45, by + 19 + tilt).z(), 8f)
    part(brow, Rect(cx - 40, by - 8, cx + 40, by + 18), kEnv, teal)
    ink(hair, 1.5f)
    stip(30f, 120f, 1f, 132f, 118f, 1.1f, 120f, 56f, .9f)
}

/* ---------------- the Letter ---------------- */

/** The page's left half (Attack) and right half (Release), in the Letter's drawing units. */
private fun letterHalves(a: Float, rel: Float): Pair<Sk, Sk> {
    val l = 26f; val rr = 134f; val top = 30f; val base = 98f; val sus = 48f
    val ax = l + 4 + a * 44; val rx = rr - 4 - rel * 44
    return Sk().m(l, base).l(l, base - 4).l(ax, top + 4).q(ax + 4, top, ax + 10, sus).l(80f, sus).l(80f, base).z() to
        Sk().m(80f, base).l(80f, sus).l(rx, sus).q(rx + 6, sus + 2, rr, base - 6).l(rr, base).z()
}

private fun DrawScope.letter(a: Float, rel: Float, teal: Color, stamp: Int = 0) {
    val rnd = Rnd(55)
    val l = 26f; val rr = 134f; val top = 30f; val base = 98f; val sus = 48f
    val ax = l + 4 + a * 44; val rx = rr - 4 - rel * 44
    // the page's top edge is the envelope: up for Attack, down to the hold, down again for Release
    val page = Sk().m(l, base).l(l, base - 4).l(ax, top + 4).q(ax + 4, top, ax + 10, sus).l(rx, sus).q(rx + 6, sus + 2, rr, base - 6).l(rr, base).z()
    val (left, right) = letterHalves(a, rel)
    val writing = Sk()
    for (i in 0 until 4) {
        val y = sus + 10 + i * 8
        writing.m(l + 12, y)
        var x = l + 12
        while (x < rr - 14) { writing.q(x + 3, y + rnd.next() * 4 - 2, x + 6, y); x += 6 }
    }
    val body = Sk().m(16f, 92f).l(144f, 90f).l(146f, 142f).l(14f, 141f).z()
    val teeth = ArrayList<Sk>()
    for (i in 0 until 10) {
        val t = (i + .5f) / 10; val x = 16 + t * 128; val y = 92 + (if (t < .5f) t * 2 else 2 - t * 2) * 30
        teeth.add(Sk().m(x - 5, y - 2).l(x, y + 6).l(x + 5, y - 2))
    }
    val seal = Sk().m(74f, 120f).c(70f, 112f, 90f, 112f, 86f, 120f).c(88f, 126f, 84f, 128f, 83f, 134f).c(82f, 140f, 79f, 140f, 79f, 134f).c(78f, 129f, 72f, 126f, 74f, 120f).z()

    sticker(page, 9f)
    sticker(body, 10f)
    part(left, Rect(l, top, 80f, base), a, teal, outline = false)
    part(right, Rect(80f, top, rr, base), rel, teal, outline = false)
    ink(page)
    ink(Sk().m(80f, sus + 4).l(80f, base - 2), 1.4f, dash = floatArrayOf(3f, 4f))
    ink(writing, 1.2f)
    fill(body, PAPER)
    for (t in teeth) { fill(t, PAPER); ink(t, 1.6f) }
    ink(body)
    ink(Sk().m(16f, 92f).l(80f, 122f).l(144f, 90f))
    ink(Sk().m(14f, 141f).l(62f, 114f).m(146f, 142f).l(98f, 114f))
    drawRect(STAMP, Offset(112f, 98f), Size(22f, 24f))
    // MM-P21: the filter envelope's Letter wears a different stamp, a lightning bolt, so the two never get mixed up
    if (stamp == 1) {
        val bolt = Sk().m(126f, 101f).l(117f, 111f).l(123f, 111f).l(118f, 120f).l(129f, 108f).l(123f, 108f).z()
        fill(bolt, VEIN)
        ink(bolt, 1.2f)
    } else ink(spiral(123f, 110f, 7f, 2.4f), 1.4f)
    ink(Sk().m(112f, 98f).l(134f, 98f).l(134f, 122f).l(112f, 122f).z(), 1.4f, dash = floatArrayOf(2f, 2f))
    fill(seal, VEIN)
    ink(seal, 1.4f)
}

/* ---------------- MM-P21: the Full view ---------------- */

/*
 * MM-P21 (Dec 8, Tyler accepted): in the Analog synth's Full view the LFO is a UFO. Its lights fill for Rate (drag the
 * saucer up or down); a tap on the saucer steps the Shape, and the beams take that wave. Each beam aims at what it
 * wobbles: the Mouth for pitch, the Eye for the filter, the Letter for volume and the Mouth's corner for width.
 * Pulling a beam down fills and thickens it (its depth); no beam means no wobble. Under them: a second, smaller Mouth
 * for oscillator 2, a cauldron for the mixer (sludge Sub, fizz Noise, floating eyeballs Unison, steam width Spread)
 * and a second Letter with a lightning stamp for the filter envelope. Every other knob (and the Voice keys) stays a
 * knob under the objects. The same pen, paper and marker as MM-P20, flat shapes only (no soft gradients, build 318).
 */

/** The Full view's object parts, in the order the readout falls back through. */
val FULL_OBJ_IDS = listOf("lrate", "lshape", "lpitch", "lcut", "lamp", "lpw", "w1", "cut", "res", "fenv", "drive", "aa", "ar",
    "w2", "sub", "noise", "uni", "spread", "fa", "fr")

/** A beam: the LFO depth it is, where it leaves the saucer and where it lands, in stage units (320 wide). */
private class Beam(val id: String, val sx: Float, val sy: Float, val tx: Float, val ty: Float, val lime: Boolean) {
    /** The beam's x where it crosses height y (its straight line, before the wave). */
    fun xAt(y: Float): Float { val t = ((y - sy) / (ty - sy)).coerceIn(0f, 1f); return sx + (tx - sx) * t }
}

// the stage: the UFO up top, then the Mouth, Eye and Letter, each 100 units wide (their 160 drawing units * .625)
private const val STAGE_W = 320f
private const val UFO_H = 92f
private const val OBJ_W = 100f
private val OBJ_X = floatArrayOf(4f, 110f, 216f)
private const val SAUCER_X = 160f
private const val SAUCER_Y = 34f
private const val TAG_Y = 70f

/** Where each beam lands: on the objects as the row below draws them (drawing units * .625 + the object's corner). */
private val BEAMS = listOf(
    Beam("lpitch", 136f, 46f, OBJ_X[0] + 80f * .625f, UFO_H + 33f * .625f, true),  // the Mouth's upper lip
    Beam("lpw", 150f, 47f, OBJ_X[0] + 146f * .625f, UFO_H + 62f * .625f, true),  // the Mouth's right corner
    Beam("lcut", 170f, 47f, OBJ_X[1] + 80f * .625f, UFO_H + 48f * .625f, false),  // the top of the Eye
    Beam("lamp", 184f, 46f, OBJ_X[2] + 80f * .625f, UFO_H + 30f * .625f, false),  // the Letter's page
)

/** Which part of the UFO a touch at (x, y) in stage units lands on: "lrate" (the saucer), a beam's id, or "". */
private fun ufoHit(x: Float, y: Float): String {
    if (y < 50f && abs(x - SAUCER_X) < 74f) return "lrate"
    if (y < 40f) return ""
    var best = ""; var bd = 22f
    for (b in BEAMS) { val d = abs(b.xAt(y) - x); if (d < bd) { bd = d; best = b.id } }
    return best
}

/** The LFO's wave, -1..1 at phase p (cycles), for Shape s: sine, triangle, saw, square, random (a step a cycle). */
private fun lfoWave(p: Float, s: Int): Float {
    val f = p - floor(p)
    return when (s) {
        0 -> sin(2 * PI.toFloat() * f)
        1 -> 1 - 4 * abs(f - .5f)
        2 -> 2 * f - 1
        3 -> if (f < .5f) 1f else -1f
        else -> { val n = floor(p).toInt(); val r = ((n * 7919 + 104729) % 1000 + 1000) % 1000; r / 500f - 1 }
    }
}

/** The Full view of the Analog synth: the UFO over the Mouth, Eye and Letter; then Mouth 2, the cauldron, Letter 2. */
@Composable
fun SynthFullObjects(state: AppState, pad: Int, sp: Synth.Patch) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    var held by remember { mutableStateOf("") }
    // Dec 19 review (CI 403's design check): the readout starts on the cutoff, so the Rate's Snap key shows in it only once
    // you touch the UFO, folded into the readout like every part's own value
    var last by remember { mutableStateOf("cut") }
    fun param(id: String): Synth.Param? = sp.kind.params.firstOrNull { it.id == id }
    val ks = FULL_OBJ_IDS.associateWith { id -> (param(id)?.toKnob(sp.get(id)) ?: 0.0).toFloat() }
    val ctl = ObjCtl(
        param = { id -> param(id) },
        value = { id -> sp.get(id) },
        put = { id, x, c -> state.midiAim(MidiTarget("knob", pad, 0, id)); state.setSynth(pad, id, x, c) },
        aim = { id -> state.midiAim(MidiTarget("knob", pad, 0, id)) },
        hold = { id -> held = id; if (id.isNotEmpty()) last = id },
    )
    val lime = C.Lime
    val teal = C.Teal
    val now by rememberUpdatedState(ctl)
    val shapeNow by rememberUpdatedState(sp.get("lshape").toInt())
    // MM-P133: what the glows need: each part's value and colour (the readout's colours)
    val kOf = { id: String -> ks[id] ?: 0f }; val rawOf = { id: String -> sp.get(id).toFloat() }
    val fullCol = { id: String -> if (id in setOf("w1", "w2", "lpitch", "lpw", "sub", "noise", "uni", "spread")) lime else teal }
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp, end = 4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val u = maxWidth / STAGE_W
            // the row of objects is drawn the same way as on the Simple view, just placed where the beams aim
            val objH = u * OBJ_W * 150f / 160f
            Box(Modifier.fillMaxWidth().height(u * UFO_H + objH + 40.dp)) {
                ObjCell("mouth", "Mouth", "oscillator", lime, ctl, Modifier.offset(x = u * OBJ_X[0], y = u * UFO_H).width(u * OBJ_W), held, objGlows("mouth", kOf, rawOf), fullCol) {
                    mouth(sp.get("w1").toFloat(), ks.getValue("w1"), lime)
                }
                ObjCell("eye", "Eye", "filter", teal, ctl, Modifier.offset(x = u * OBJ_X[1], y = u * UFO_H).width(u * OBJ_W), held, objGlows("eye", kOf, rawOf), fullCol) {
                    eye(ks.getValue("cut"), ks.getValue("res"), ks.getValue("fenv"), sp.get("fenv").toFloat(), sp.get("drive").toFloat(), ks.getValue("drive"), teal)
                }
                ObjCell("letter", "Letter", "envelope", teal, ctl, Modifier.offset(x = u * OBJ_X[2], y = u * UFO_H).width(u * OBJ_W), held, objGlows("letter", kOf, rawOf), fullCol) {
                    letter(ks.getValue("aa"), ks.getValue("ar"), teal)
                }
                // the UFO's own touch area: the saucer (drag for Rate, tap for Shape) and the beams under it (pull down)
                Box(
                    Modifier.fillMaxWidth().height(u * UFO_H).tagged("obj-ufo").pointerInput(Unit) {
                        awaitEachGesture {
                            val d = awaitFirstDown(requireUnconsumed = false)
                            val k0 = size.width / STAGE_W
                            val id = ufoHit(d.position.x / k0, d.position.y / k0)
                            if (id.isEmpty()) return@awaitEachGesture
                            val pm = now.param(id) ?: return@awaitEachGesture
                            now.hold(id)
                            var k = pm.toKnob(now.value(id))
                            var lastY = d.position.y
                            var moved = false
                            var lifted = false
                            val span = 200.dp.toPx()
                            val slop = 6.dp.toPx()
                            while (true) {
                                val ev = awaitPointerEvent()
                                val c = ev.changes.firstOrNull { it.id == d.id } ?: break
                                if (!c.pressed) { lifted = true; break }
                                if (!moved && abs(c.position.y - d.position.y) + abs(c.position.x - d.position.x) < slop) continue
                                moved = true
                                // the saucer turns up like every object (drag up); a beam is pulled down out of the saucer
                                val dy = (c.position.y - lastY) / span
                                k = (k + (if (id == "lrate") -dy else dy).toDouble()).coerceIn(0.0, 1.0)
                                lastY = c.position.y
                                now.put(id, pm.fromKnob(k), false)
                                c.consume()
                            }
                            if (moved) now.put(id, pm.fromKnob(k), true)
                            else if (lifted) {
                                if (id == "lrate") {
                                    // a tap on the saucer steps the Shape; the readout says which
                                    val sh = now.param("lshape")
                                    if (sh != null) { now.hold("lshape"); now.put("lshape", ((shapeNow + 1) % sh.choices.size).toDouble(), true) }
                                } else now.aim(id)
                            }
                            now.hold("")
                        }
                    },
                ) {
                    // each beam's grab spot, where a test (or the FAQ) finds it
                    for (b in BEAMS) Box(Modifier.offset(x = u * (b.xAt(TAG_Y) - 12f), y = u * (TAG_Y - 12f)).size(u * 24f, u * 24f).tagged("obj-beam-${b.id}"))
                    Box(Modifier.offset(x = u * (SAUCER_X - 60f), y = u * 14f).size(u * 120f, u * 34f).tagged("obj-saucer"))
                }
                // the UFO and its beams over everything (it takes no touches; the box above does)
                Canvas(Modifier.fillMaxWidth().height(u * UFO_H + objH)) {
                    val k = size.width / STAGE_W
                    withTransform({ scale(k, k, Offset.Zero) }) {
                        ufo(ks.getValue("lrate"), sp.get("lshape").toInt(), BEAMS.map { it to ks.getValue(it.id) }, lime, teal)
                    }
                }
                // MM-P133: the saucer and each beam glow too, on their own layer
                val ufoPulse = glowPulse("ufo", held)
                val ufoGlows = listOf(Glow("lrate", Sk().m(SAUCER_X - 64, SAUCER_Y + 2).c(SAUCER_X - 60, SAUCER_Y - 10, SAUCER_X + 60, SAUCER_Y - 10, SAUCER_X + 64, SAUCER_Y + 2)
                    .c(SAUCER_X + 58, SAUCER_Y + 16, SAUCER_X - 58, SAUCER_Y + 16, SAUCER_X - 64, SAUCER_Y + 2).z())) +
                    BEAMS.map { b -> Glow(b.id, Sk().m(b.sx, b.sy).l(b.tx, b.ty), w = 1.2f + 4.5f * ks.getValue(b.id)) }
                Canvas(Modifier.fillMaxWidth().height(u * UFO_H + objH).tagged("glow-ufo")) {
                    val k = size.width / STAGE_W
                    withTransform({ scale(k, k, Offset.Zero) }) { glows(ufoGlows, held, ufoPulse.value, fullCol) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            ObjCell("mouth2", "Mouth 2", "oscillator 2", lime, ctl, Modifier.weight(.8f), held, objGlows("mouth2", kOf, rawOf), fullCol) { mouth(sp.get("w2").toFloat(), ks.getValue("w2"), lime) }
            ObjCell("cauldron", "Cauldron", "mixer", lime, ctl, Modifier.weight(1.2f), held, objGlows("cauldron", kOf, rawOf), fullCol) {
                cauldron(ks.getValue("sub"), ks.getValue("noise"), sp.get("uni").toInt(), ks.getValue("spread"), lime)
            }
            ObjCell("letter2", "Letter 2", "filter envelope", teal, ctl, Modifier.weight(1f), held, objGlows("letter2", kOf, rawOf), fullCol) { letter(ks.getValue("fa"), ks.getValue("fr"), teal, stamp = 1) }
        }
        ObjReadout(state, pad, sp, held, last, fullCol)
    }
}

/** The saucer, its Rate lights, the Shape in its dome and the four beams, in stage units. */
private fun DrawScope.ufo(rate: Float, shape: Int, beams: List<Pair<Beam, Float>>, lime: Color, teal: Color) {
    // beams first, so they come out from under the saucer
    for ((b, k) in beams) {
        val c = if (b.lime) lime else teal
        val len = hypot(b.tx - b.sx, b.ty - b.sy)
        val nx = -(b.ty - b.sy) / len; val ny = (b.tx - b.sx) / len
        if (k <= 0.001f) {
            // no beam, no wobble: a faint dotted line shows where one would be
            ink(Sk().m(b.sx, b.sy).l(b.tx, b.ty), 1f, c.copy(alpha = .55f), floatArrayOf(2f, 4f))
            continue
        }
        // the cone of light widens with depth
        val half = 2f + 9f * k
        val cone = Sk().m(b.sx - 3f * nx, b.sy - 3f * ny).l(b.sx + 3f * nx, b.sy + 3f * ny).l(b.tx + half * nx, b.ty + half * ny).l(b.tx - half * nx, b.ty - half * ny).z()
        fill(cone, c, .18f + .3f * k)
        // the beam itself takes the LFO's wave; Rate sets how many waves fit along it
        val cycles = 2f + 6f * rate
        val amp = 1.5f + 4.5f * k
        val wave = Sk()
        val n = 90
        for (i in 0..n) {
            val t = i / n.toFloat()
            val o = amp * lfoWave(t * cycles, shape) * minOf(1f, t * 6f)
            val x = b.sx + (b.tx - b.sx) * t + nx * o; val y = b.sy + (b.ty - b.sy) * t + ny * o
            if (i == 0) wave.m(x, y) else wave.l(x, y)
        }
        val w = 1.2f + 4.5f * k
        drawPath(wave.path(.6f), INK, style = Stroke(w + 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(wave.path(.6f), c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(INK, 2.2f + 1.5f * k, Offset(b.tx, b.ty))
        drawCircle(c, 1.2f + 1.5f * k, Offset(b.tx, b.ty))
    }
    val cx = SAUCER_X; val cy = SAUCER_Y
    val dome = Sk().m(cx - 26, cy - 2).c(cx - 24, cy - 26, cx + 24, cy - 26, cx + 26, cy - 2).z()
    val disc = Sk().m(cx - 64, cy + 2).c(cx - 60, cy - 10, cx + 60, cy - 10, cx + 64, cy + 2).c(cx + 58, cy + 16, cx - 58, cy + 16, cx - 64, cy + 2).z()
    sticker(dome, 8f)
    sticker(disc, 8f)
    fill(dome, PAPER)
    // the Shape, drawn small in the dome
    val g = Sk()
    for (i in 0..40) { val t = i / 40f; val x = cx - 15 + 30 * t; val y = cy - 12 - 6 * lfoWave(t * 1.5f, shape); if (i == 0) g.m(x, y) else g.l(x, y) }
    ink(g, 1.6f, teal)
    ink(dome)
    fill(disc, PAPER)
    ink(disc)
    // the Rate lights along the rim: they fill left to right as Rate goes up, the last one part way
    val n = 7
    for (i in 0 until n) {
        val x = cx - 48 + i * 16f; val y = cy + 4 + abs(i - 3) * -.6f
        val f = (rate * n - i).coerceIn(0f, 1f)
        drawCircle(PAPER, 4.6f, Offset(x, y))
        if (f > 0f) drawCircle(teal, 4.6f * (.35f + .65f * f), Offset(x, y))
        drawCircle(INK, 4.6f, Offset(x, y), style = Stroke(1.4f))
    }
    stip(cx - 40, cy - 6, .9f, cx + 38, cy - 5, 1f, cx + 30, cy + 11, .8f)
}

/* ---------------- the cauldron ---------------- */

private fun DrawScope.cauldron(kSub: Float, kNoise: Float, uni: Int, kSpread: Float, lime: Color) {
    val rnd = Rnd(77)
    val l = 24f; val r = 136f; val rim = 74f; val bot = 140f
    val pot = Sk().m(l, rim).c(l - 6, rim + 40, l + 20, bot, 80f, bot).c(r - 20, bot, r + 6, rim + 40, r, rim).z()
    val lip = Sk().m(l - 6, rim - 4).c(l, rim - 12, r, rim - 12, r + 6, rim - 4).c(r, rim + 6, l, rim + 6, l - 6, rim - 4).z()
    // steam: puffs rising from the pot, spread out as wide as Spread says
    val steam = Sk()
    val spread = 6f + 52f * kSpread
    for (i in 0 until 5) {
        val x0 = 80f + (i - 2) * spread / 2f; val y0 = rim - 12
        steam.m(x0, y0)
        var y = y0; var x = x0
        while (y > 6f) { steam.q(x - 5 + (i - 2) * kSpread * 3, y - 5, x + (i - 2) * kSpread * 2.2f, y - 10); y -= 10; x += (i - 2) * kSpread * 2.2f }
    }
    sticker(pot, 9f)
    sticker(lip, 6f)
    // the sludge (Sub) fills the pot from the bottom
    part(pot, Rect(l, rim, r, bot), kSub, lime, outline = false)
    clipPath(pot.path(0f)) {
        // fizz (Noise): bubbles in the brew, more the noisier
        val nb = (kNoise * 14).roundToInt()
        for (i in 0 until 14) {
            val x = l + 10 + rnd.next() * (r - l - 20); val y = rim + 8 + rnd.next() * 36; val rr = 1.6f + rnd.next() * 2.4f
            if (i >= nb) continue
            drawCircle(PAPER, rr, Offset(x, y))
            drawCircle(INK, rr, Offset(x, y), style = Stroke(1.1f))
        }
    }
    ink(pot)
    fill(lip, GUM)
    ink(lip)
    // floating eyeballs (Unison): one per voice, bobbing on the surface
    for (i in 0 until uni.coerceIn(1, 5)) {
        val x = 80f + (i - (uni - 1) / 2f) * 18f; val y = rim - 8 + (if (i % 2 == 0) 0f else 3f)
        drawCircle(PAPER, 6.5f, Offset(x, y))
        drawCircle(INK, 6.5f, Offset(x, y), style = Stroke(1.6f))
        drawCircle(lime, 3f, Offset(x + 1, y + 1))
        drawCircle(INK, 1.4f, Offset(x + 1, y + 1))
    }
    ink(steam, 1.6f)
    // stubby legs
    ink(Sk().m(42f, 132f).l(36f, 146f).m(118f, 132f).l(124f, 146f), 2.4f)
    stip(30f, 90f, 1f, 130f, 96f, 1.1f, 60f, 128f, .9f)
}

/* ---------------- MM-P98: one body per engine ---------------- */

/*
 * MM-P98 (Dec 16, Tyler: "right now they're disparate pieces... I want to figure out a way to bring them together"):
 * each engine's Simple view is one creature that holds its parts, drawn with the same pen, paper and marker.
 *  - Analog: the beast. The Eye sits on its head, the Mouth is its jaw, the Letter is clutched in its claws.
 *  - FM: two mouths on one long neck. The top mouth is Feedback, the bottom one Brightness, the neck's rings Algorithm.
 *  - Wave: a worm whose body is the wave (Position morphs it), its head the Table, its feelers Cutoff, its tail Env to
 *    pos, and it is eating the Letter (Attack and Release).
 *  - Drum: the kit is the creature: the hi-hat is its hat (Snap), the snare its head (Tone), the kick its belly (Tune),
 *    and its arms hold the sticks (Decay: longer sticks ring longer).
 *  - Pluck: a guitar body with a face; the sound hole is Body, the three string whiskers are Decay, Bright and Damp.
 * Every part is the knob it replaces: drag up or down, double tap for the default, a tap aims the MIDI map.
 */

private const val BW = 320f
private const val BH = 220f

/** Where one of the Analog objects sits inside a body: its corner and scale (its own drawing is 160 by 150). */
private class Inset(val kind: String, val x: Float, val y: Float, val s: Float) {
    val box: Rect get() = Rect(x, y, x + 160 * s, y + 150 * s)
    fun has(px: Float, py: Float) = box.contains(Offset(px, py))
    fun hit(px: Float, py: Float) = objHit(kind, (px - x) / s, (py - y) / s)
    fun parts(): List<ObjPart> = partsOf(kind).map { ObjPart(it.id, Rect(x + it.box.left * s, y + it.box.top * s, x + it.box.right * s, y + it.box.bottom * s)) }
}

private fun DrawScope.inset(i: Inset, art: DrawScope.() -> Unit) = withTransform({ translate(i.x, i.y); scale(i.s, i.s, Offset.Zero) }) { art() }

private fun oval(cx: Float, cy: Float, rx: Float, ry: Float): Sk = Sk().m(cx - rx, cy)
    .c(cx - rx, cy - ry * .55f, cx - rx * .55f, cy - ry, cx, cy - ry).c(cx + rx * .55f, cy - ry, cx + rx, cy - ry * .55f, cx + rx, cy)
    .c(cx + rx, cy + ry * .55f, cx + rx * .55f, cy + ry, cx, cy + ry).c(cx - rx * .55f, cy + ry, cx - rx, cy + ry * .55f, cx - rx, cy).z()

/** The Simple controls a body draws; any other Simple control stays a knob under it (FM's attack and release). */
fun bodyIds(sp: Synth.Patch): Set<String> = when (sp.kind) {
    Synth.ANALOG -> OBJ_IDS.toSet()
    // MM-P154: the eyes and the drip follow the algorithm (fmEyes)
    Synth.FM -> fmEyes(sp.get("algo").toInt()).let { (t, l, d) -> setOf("fb", "bright", "algo", t, l, d) }
    Synth.WAVE -> setOf("table", "pos", "penv", "cut", "aa", "ar")
    Synth.DRUM -> setOf("tune", "decay", "tone", "snap")
    Synth.PLUCK -> setOf("decay", "bright", "damp", "body")
    else -> emptySet()
}

/** Which engines have a body (Grain keeps its knobs). */
fun hasBody(k: Synth.Kind): Boolean = k == Synth.ANALOG || k == Synth.FM || k == Synth.WAVE || k == Synth.DRUM || k == Synth.PLUCK

/** The engine's one body, with the readout under it. */
@Composable
fun SynthBody(state: AppState, pad: Int, sp: Synth.Patch) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    var held by remember { mutableStateOf("") }
    var last by remember(sp.kind) { mutableStateOf(sp.kind.params.firstOrNull { it.simple && it.id != "mode" && it.id != "model" }?.id ?: "") }
    fun param(id: String): Synth.Param? = sp.kind.params.firstOrNull { it.id == id }
    fun k(id: String): Float = (param(id)?.toKnob(sp.get(id)) ?: 0.0).toFloat()
    val ctl = ObjCtl(
        param = { id -> param(id) },
        value = { id -> sp.get(id) },
        put = { id, x, c -> state.midiAim(MidiTarget("knob", pad, 0, id)); state.setSynth(pad, id, x, c) },
        aim = { id -> state.midiAim(MidiTarget("knob", pad, 0, id)) },
        hold = { id -> held = id; if (id.isNotEmpty()) last = id },
    )
    val lime = C.Lime
    val teal = C.Teal
    val col = { id: String -> if (id in setOf("w1", "fb", "bright", "pos", "body", "tune", "r1", "r2", "r3", "r4")) lime else teal }
    val kOf = { id: String -> k(id) }; val rawOf = { id: String -> sp.get(id).toFloat() }
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp, end = 4.dp)) {
        when (sp.kind) {
            Synth.ANALOG -> {
                val iEye = Inset("eye", 112f, 0f, .62f); val iMouth = Inset("mouth", 56f, 80f, .92f); val iLet = Inset("letter", 210f, 110f, .62f)
                BodyCell("beast", "The beast", "mouth, eye and letter", lime, ctl,
                    hit = { x, y -> when { iLet.has(x, y) -> iLet.hit(x, y); iEye.has(x, y) -> iEye.hit(x, y); iMouth.has(x, y) -> iMouth.hit(x, y); else -> "" } },
                    regions = listOf("mouth" to iMouth.box, "eye" to iEye.box, "letter" to iLet.box), parts = iMouth.parts() + iEye.parts() + iLet.parts(),
                    frame = Rect(18f, 0f, 312f, 224f), held = held, colorOf = col,
                    glow = objGlows("mouth", kOf, rawOf, iMouth) + objGlows("eye", kOf, rawOf, iEye) + objGlows("letter", kOf, rawOf, iLet)) {
                    beastBack(lime)
                    inset(iMouth) { mouth(sp.get("w1").toFloat(), k("w1"), lime) }
                    inset(iEye) { eye(k("cut"), k("res"), k("fenv"), sp.get("fenv").toFloat(), sp.get("drive").toFloat(), k("drive"), teal) }
                    inset(iLet) { letter(k("aa"), k("ar"), teal) }
                    claws()
                }
            }
            Synth.FM -> {
                // MM-P133: both mouths bigger, the neck (Tyler's "troll tube") thicker, with the clearest glow
                val iTop = Inset("mouth", 172f, 0f, .8f); val iLow = Inset("mouth", 6f, 86f, .9f)
                // MM-P154 (Tyler: "the eyes could have some more functions"): the top stalk eye and the low eyes are two
                // operator ratios, the drip off the low jaw the main modulator's decay; which ones follows the algorithm
                val (rTop, rLow, dDrip) = fmEyes(sp.get("algo").toInt())
                val kDrip = k(dDrip)
                BodyCell("fm", "Two mouths", "one neck, stalk eyes and a drip", lime, ctl,
                    hit = { x, y -> when {
                        hypot(x - FM_EYE_T.x, y - FM_EYE_T.y) <= 24f -> rTop
                        hypot(x - FM_EYE_L.x, y - FM_EYE_L.y) <= 22f || hypot(x - FM_EYE_L2.x, y - FM_EYE_L2.y) <= 16f -> rLow
                        abs(x - FM_DRIP.x) <= 20f && y >= FM_DRIP.y + 2f -> dDrip
                        iTop.has(x, y) -> "fb"; iLow.has(x, y) -> "bright"; else -> "algo"
                    } },
                    regions = emptyList(), parts = listOf(ObjPart("fb", iTop.box), ObjPart("bright", iLow.box), ObjPart("algo", Rect(138f, 78f, 176f, 118f)),
                        ObjPart(rTop, Rect(FM_EYE_T.x - 16f, FM_EYE_T.y - 14f, FM_EYE_T.x + 14f, FM_EYE_T.y + 16f)),
                        ObjPart(rLow, Rect(FM_EYE_L.x - 14f, FM_EYE_L.y - 14f, FM_EYE_L.x + 14f, FM_EYE_L.y + 14f)),
                        ObjPart(dDrip, Rect(FM_DRIP.x - 14f, FM_DRIP.y + 6f, FM_DRIP.x + 14f, FM_DRIP.y + 44f))),
                    frame = Rect(2f, 0f, 308f, 254f), held = held, colorOf = col,
                    glow = listOf(Glow("algo", NECK, w = NECK_W, strong = true), Glow("fb", lipsSk(), at = iTop), Glow("bright", lipsSk(), at = iLow),
                        Glow(rTop, oval(FM_EYE_T.x, FM_EYE_T.y, FM_EYE_TR, FM_EYE_TR)), Glow(rLow, oval(FM_EYE_L.x, FM_EYE_L.y, FM_EYE_LR, FM_EYE_LR)),
                        Glow(rLow, oval(FM_EYE_L2.x, FM_EYE_L2.y, FM_EYE_L2R, FM_EYE_L2R)), Glow(dDrip, fmDripSk(kDrip)))) {
                    neck(sp.get("algo").toInt(), k("algo"), teal)
                    inset(iLow) { mouth(sp.get("bright").toFloat().coerceIn(0f, 2f), k("bright"), lime) }
                    inset(iTop) { mouth(sp.get("fb").toFloat() * 2f, k("fb"), lime) }
                    fmHeads(iLow, iTop, k(rTop), k(rLow), kDrip, lime, teal)
                }
            }
            Synth.WAVE -> {
                val iWl = Inset("letter", 240f, 124f, .5f)
                // MM-P155 (Tyler: "envelope a little bit larger up in here"): the envelope grip is the fin on its back
                val wPos = sp.get("pos").toFloat().coerceIn(0f, 1f) * 3f
                val finMid = finBase(105f, wPos)
                BodyCell("worm", "Wave worm", "its body is the wave", lime, ctl,
                    hit = { x, y -> when {
                        iWl.has(x, y) -> iWl.hit(x, y)
                        hypot(x - WORM_HX, y - WORM_HY) <= 38f -> "table"
                        y < 80f && x in 164f..256f -> "cut"
                        x in FIN_X0 - 8f..FIN_X1 + 14f && y < finBase(x, wPos) + 2f -> "penv"
                        else -> "pos"
                    } },
                    regions = emptyList(), parts = iWl.parts() + listOf(ObjPart("table", Rect(190f, 96f, 230f, 136f)), ObjPart("cut", Rect(176f, 14f, 244f, 74f)),
                        ObjPart("penv", Rect(80f, finMid - 50f, 130f, finMid - 6f)), ObjPart("pos", Rect(80f, finMid + 12f, 150f, finMid + 56f))),
                    frame = Rect(0f, -4f, 320f, 206f), held = held, colorOf = col,
                    glow = wormGlows(sp.get("pos").toFloat(), sp.get("penv").toFloat(), k("cut")) + objGlows("letter", kOf, rawOf, iWl)) {
                    worm(sp.get("pos").toFloat(), k("pos"), sp.get("penv").toFloat(), k("penv"), k("cut"), sp.get("table").toInt(), lime, teal)
                    inset(iWl) { letter(k("aa"), k("ar"), teal) }
                    wormJaw()
                }
            }
            // the Kit creature stays exactly as Tyler liked it (MM-P133): only its glows are new
            Synth.DRUM -> BodyCell("kit", "Kit creature", "hat, head, belly and sticks", lime, ctl,
                hit = { x, y -> when {
                    y < 46f && x in 80f..240f -> "snap"
                    y < 104f && x in 96f..224f -> "tone"
                    x < 100f || x > 220f -> "decay"
                    else -> "tune"
                } },
                regions = emptyList(), parts = listOf(ObjPart("snap", Rect(110f, 18f, 210f, 44f)), ObjPart("tone", Rect(112f, 60f, 208f, 98f)),
                    ObjPart("tune", Rect(124f, 124f, 196f, 196f)), ObjPart("decay", Rect(12f, 60f, 92f, 140f))),
                frame = Rect(0f, 0f, BW, BH), held = held, colorOf = col, glow = kitGlows(k("decay"))) {
                kit(k("snap"), k("tone"), k("tune"), k("decay"), lime, teal)
            }
            else -> BodyCell("pluck", "String creature", "body and whiskers", lime, ctl,
                hit = { x, y -> if (x > 184f) (if (y < WHISK_Y[0] + 24f) "decay" else if (y < WHISK_Y[1] + 30f) "bright" else "damp") else "body" },
                regions = emptyList(), parts = listOf(ObjPart("decay", Rect(204f, WHISK_Y[0] - 16f, 304f, WHISK_Y[0] + 16f)), ObjPart("bright", Rect(204f, WHISK_Y[1] - 16f, 304f, WHISK_Y[1] + 16f)),
                    ObjPart("damp", Rect(204f, WHISK_Y[2] - 16f, 304f, WHISK_Y[2] + 16f)), ObjPart("body", Rect(72f, 120f, 172f, 206f))),
                frame = Rect(34f, -8f, 314f, 228f), held = held, colorOf = col, glow = pluckGlows(k("bright"))) {
                pluckBody(k("body"), k("decay"), k("bright"), k("damp"), lime, teal)
            }
        }
        ObjReadout(state, pad, sp, held, last, col)
    }
}

/** One body: the drawing, its regions' and parts' tagged spots, its name. Drag a part up or down; double tap resets it. */
@Composable
private fun BodyCell(kind: String, name: String, sub: String, color: Color, ctl: ObjCtl, hit: (Float, Float) -> String,
                     regions: List<Pair<String, Rect>>, parts: List<ObjPart>, frame: Rect = Rect(0f, 0f, BW, BH), held: String = "",
                     glow: List<Glow> = emptyList(), colorOf: (String) -> Color = { color }, art: DrawScope.() -> Unit) {
    val now by rememberUpdatedState(ctl)
    val hitNow by rememberUpdatedState(hit)
    val pulse = glowPulse(kind, held)
    // MM-P133: the body shows only its frame (where its drawing is), so the creature fills the width it is given
    val fr by rememberUpdatedState(frame)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(frame.width / frame.height).tagged("body-$kind").pointerInput(kind) {
                var tapId = ""
                var tapUp = 0L
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    val u = size.width / fr.width
                    val id = hitNow(fr.left + d.position.x / u, fr.top + d.position.y / u)
                    val pm = now.param(id) ?: return@awaitEachGesture
                    now.hold(id)
                    var k = pm.toKnob(now.value(id))
                    var lastY = d.position.y
                    var moved = false
                    var lifted = false
                    var upAt = d.uptimeMillis
                    val span = 200.dp.toPx()
                    val slop = 6.dp.toPx()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == d.id } ?: break
                        if (!c.pressed) { lifted = true; upAt = c.uptimeMillis; break }
                        if (!moved && abs(c.position.y - d.position.y) + abs(c.position.x - d.position.x) < slop) continue
                        moved = true
                        k = (k + ((lastY - c.position.y) / span).toDouble()).coerceIn(0.0, 1.0)
                        lastY = c.position.y
                        now.put(id, pm.fromKnob(k), false)
                        c.consume()
                    }
                    now.hold("")
                    if (moved) now.put(id, pm.fromKnob(k), true)
                    else if (lifted) {
                        val gap = d.uptimeMillis - tapUp
                        if (id == tapId && gap in 0..viewConfiguration.doubleTapTimeoutMillis) { now.put(id, pm.def, true); tapId = "" }
                        else { now.aim(id); tapId = id; tapUp = upAt }
                    }
                }
            },
        ) {
            val s = maxWidth / frame.width
            Canvas(Modifier.fillMaxSize()) {
                val k = size.width / frame.width
                withTransform({ scale(k, k, Offset.Zero); translate(-frame.left, -frame.top) }) { art() }
            }
            // MM-P133: the glows on their own layer over the drawing, so a pulse redraws only them
            if (glow.isNotEmpty()) Canvas(Modifier.fillMaxSize().tagged("glow-$kind")) {
                val k = size.width / frame.width
                withTransform({ scale(k, k, Offset.Zero); translate(-frame.left, -frame.top) }) { glows(glow, held, pulse.value, colorOf) }
            }
            for ((n, r) in regions) Box(Modifier.offset(x = s * (r.left - frame.left), y = s * (r.top - frame.top)).size(s * r.width, s * r.height).tagged("obj-$n"))
            for (p in parts) Box(Modifier.offset(x = s * (p.box.left - frame.left), y = s * (p.box.top - frame.top)).size(s * p.box.width, s * p.box.height).tagged("obj-${p.id}"))
        }
        T(name, size = 14.sp, color = color, lines = 1, family = Block, weight = FontWeight.Black)
        T(sub, size = 10.sp, color = C.Dim, lines = 1, weight = FontWeight.Medium)
    }
}

/* the Analog beast's back, horns and claws: the head the Eye sits on, the Mouth below as its jaw */
private fun DrawScope.beastBack(lime: Color) {
    val body = Sk().m(66f, 78f).c(58f, 24f, 128f, 30f, 150f, 36f).c(190f, 24f, 262f, 22f, 262f, 84f)
        .c(300f, 126f, 286f, 206f, 226f, 214f).c(168f, 222f, 74f, 222f, 50f, 190f).c(28f, 154f, 36f, 106f, 66f, 78f).z()
    sticker(body, 12f)
    fill(body, PAPER)
    marker(body, Rect(30f, 22f, 300f, 222f), .18f, lime)
    ink(body, 2.8f)
    // two stubby horns either side of the eye
    for (h in listOf(Sk().m(104f, 40f).q(84f, 18f, 92f, 4f).q(108f, 20f, 120f, 36f).z(), Sk().m(214f, 36f).q(232f, 16f, 226f, 2f).q(208f, 18f, 198f, 34f).z())) {
        sticker(h, 6f); fill(h, PAPER); ink(h)
    }
    // shaggy fur along the back
    val fur = Sk(); val r = Rnd(77)
    for (i in 0 until 18) { val t = i / 17f; val x = 40f + t * 30f; val y = 110f + t * 70f; fur.m(x, y).lr(-6 - r.next() * 6, 2 + r.next() * 4) }
    ink(fur, 1.5f)
    stip(80f, 190f, 1.2f, 96f, 204f, 1f, 250f, 92f, 1.1f, 268f, 110f, .9f, 60f, 140f, 1f)
}

private fun DrawScope.claws() {
    // an arm reaching round to the Letter, three claws over its left edge and one over its top
    val arm = Sk().m(248f, 120f).c(236f, 112f, 224f, 116f, 214f, 124f).l(208f, 140f).c(222f, 136f, 236f, 136f, 250f, 140f).z()
    sticker(arm, 6f); fill(arm, PAPER); ink(arm)
    for (i in 0 until 3) { val y = 126f + i * 9; val c = Sk().m(214f, y).q(206f, y + 2, 210f, y + 9).q(214f, y + 5, 218f, y + 6); fill(c, PAPER); ink(c, 1.8f) }
    val c2 = Sk().m(272f, 118f).q(276f, 106f, 286f, 110f).q(282f, 114f, 282f, 122f); fill(c2, PAPER); ink(c2, 1.8f)
}

/* FM: the neck between the two mouths; one ring for each step of the algorithm */
private val NECK: Sk = Sk().m(82f, 118f).c(112f, 20f, 200f, 170f, 236f, 100f)
private const val NECK_W = 44f
private fun neckAt(t: Float): Offset {
    val u = 1 - t
    return Offset(u * u * u * 82f + 3 * u * u * t * 112f + 3 * u * t * t * 200f + t * t * t * 236f,
        u * u * u * 118f + 3 * u * u * t * 20f + 3 * u * t * t * 170f + t * t * t * 100f)
}

private fun DrawScope.neck(algo: Int, kAlgo: Float, teal: Color) {
    val p = NECK.path(0f)
    // MM-P133: a fatter neck (it was 36), scaled like a gullet, with stitches where it was sewn on
    drawPath(p, INK, style = Stroke(NECK_W, cap = StrokeCap.Round))
    drawPath(p, PAPER, style = Stroke(NECK_W - 8f, cap = StrokeCap.Round))
    drawPath(p, stripes(teal), alpha = .35f + .65f * kAlgo, style = Stroke((NECK_W - 8f) * (.25f + .75f * kAlgo), cap = StrokeCap.Round))
    // a seam down the neck's middle, and the stitches across it
    ink(NECK, 1.3f, dash = floatArrayOf(5f, 4f))
    for (i in 1 until 12) {
        val a = neckAt(i / 12f); val b = neckAt(i / 12f + .01f)
        val nx = -(b.y - a.y); val ny = b.x - a.x; val l = hypot(nx, ny).coerceAtLeast(.01f)
        val ox = nx / l * 6f; val oy = ny / l * 6f
        ink(Sk().m(a.x - ox, a.y - oy).l(a.x + ox, a.y + oy), 1.4f)
    }
    // the rings: one per algorithm step, spread along the neck
    val n = (algo + 1).coerceIn(1, 8)
    for (i in 0 until n) {
        val c = neckAt((i + 1f) / (n + 1f))
        ink(oval(c.x, c.y, 7f, 19f), 2.2f)
    }
}

/**
 * MM-P154 (Dec 19): which operators the FM creature's top eye, low eyes and drip move, for an algorithm: the ratio of the
 * modulator that bends a carrier the most, a second ratio, and that first modulator's decay. Ratios are the tone family
 * (whole numbers like a piano, 1.41 and 3.5 a bell, the high ones metal, 0.5 a growl); the decay is how fast the bend dies
 * away (plucky bell to long pad). Two stacks: each stack's own modulator. One drives three: its one modulator, then the
 * second carrier's pitch. Organ (all carriers): the second and third drawbars.
 */
fun fmEyes(algo: Int): Triple<String, String, String> = when (algo) {
    3 -> Triple("r2", "r4", "d2")
    4 -> Triple("r4", "r2", "d4")
    else -> Triple("r2", "r3", "d2")
}

/**
 * A ratio's tone family, for the readout: growl, piano, bell or metal. Dec 19 review: from operator [op] (1 to 4) against
 * the operator it bends under this patch's algorithm, not its own ratio alone (Synth.toneWord).
 */
internal fun fmRatioWord(sp: Synth.Patch, op: Int): String =
    Synth.toneWord(sp.get("algo").toInt(), op - 1) { sp.get("r${it + 1}").toInt() }

// the eyes, in body units: the top head's one big stalk eye, the low head's big eye and its little one
private val FM_EYE_T = Offset(288f, 17f)
private const val FM_EYE_TR = 13f
private val FM_EYE_L = Offset(22f, 70f)
private const val FM_EYE_LR = 12f
private val FM_EYE_L2 = Offset(48f, 58f)
private const val FM_EYE_L2R = 8f
/** Where the drip leaves the low jaw. */
private val FM_DRIP = Offset(6f + 104f * .9f, 86f + 128f * .9f)

/** The drip: longer the slower the bend dies away (10 to 50 units). */
private fun fmDripSk(k: Float): Sk {
    val dx = FM_DRIP.x; val dy = FM_DRIP.y; val l = 10f + 40f * k.coerceIn(0f, 1f)
    return Sk().m(dx - 5f, dy).c(dx - 5f, dy + l * .5f, dx - 8f, dy + l * .8f, dx - 7f, dy + l)
        .c(dx - 6f, dy + l + 8f, dx + 6f, dy + l + 8f, dx + 7f, dy + l).c(dx + 8f, dy + l * .8f, dx + 5f, dy + l * .5f, dx + 5f, dy).z()
}

/** MM-P133, MM-P154: more of the FM creature: stalk eyes that are ratios, warts and bristles, the drip that is decay. */
private fun DrawScope.fmHeads(low: Inset, top: Inset, kTop: Float, kLow: Float, kDrip: Float, lime: Color, teal: Color) {
    fun stalk(from: Offset, to: Offset, r: Float, k: Float) {
        val st = Sk().m(from.x, from.y).q((from.x + to.x) / 2 - 6f, (from.y + to.y) / 2, to.x, to.y)
        ink(st, 7f, PAPER); ink(st, 2.4f)
        val ball = oval(to.x, to.y, r, r)
        sticker(ball, 4f)
        // the eye fills with colour as the ratio climbs, the spiral iris drawn over it
        part(ball, Rect(to.x - r, to.y - r, to.x + r, to.y + r), k, lime, outline = false)
        ink(ball, 2f); ink(spiral(to.x, to.y, r * .7f, 2f), 1.3f)
        drawCircle(INK, r * .22f, to)
    }
    // the low mouth's two eyes stand up on its left, out of the neck's way
    stalk(Offset(low.x + 30f * low.s, low.y + 34f * low.s), FM_EYE_L, FM_EYE_LR, kLow)
    stalk(Offset(low.x + 44f * low.s, low.y + 30f * low.s), FM_EYE_L2, FM_EYE_L2R, kLow)
    // the top mouth's one big eye leans out to the right
    stalk(Offset(top.x + 126f * top.s, top.y + 34f * top.s), FM_EYE_T, FM_EYE_TR, kTop)
    // bristles along each top lip
    for (ins in listOf(low, top)) {
        val br = Sk(); val r = Rnd(91)
        for (i in 0 until 9) {
            val t = i / 8f; val x = ins.x + (40f + 80f * t) * ins.s; val y = ins.y + (30f - 6f * sin(PI.toFloat() * t)) * ins.s
            br.m(x, y).lr(-2f + r.next() * 4f, -5f - r.next() * 5f)
        }
        ink(br, 1.3f)
        stip(ins.x + 30f * ins.s, ins.y + 110f * ins.s, 1.1f, ins.x + 120f * ins.s, ins.y + 112f * ins.s, 1f, ins.x + 140f * ins.s, ins.y + 84f * ins.s, .9f)
    }
    // the drip of drool off the low jaw: as long as the decay, filled with colour to it, a bead at its tip
    val drip = fmDripSk(kDrip)
    val l = 10f + 40f * kDrip.coerceIn(0f, 1f)
    part(drip, Rect(FM_DRIP.x - 8f, FM_DRIP.y, FM_DRIP.x + 8f, FM_DRIP.y + l + 8f), kDrip, teal, paper = DROOL.copy(alpha = .9f), outline = false)
    ink(drip, 1.6f)
    drawCircle(PAPER, 2f, Offset(FM_DRIP.x - 2f, FM_DRIP.y + l - 2f))
}

/* Wave: the worm; its body follows the wave, Position morphs it */
// MM-P133 (Tyler: "the worm... could get beefed up"): a fatter body (it was 34 thick), a bigger head, legs and bristles
private const val WORM_X0 = 42f
private const val WORM_X1 = 186f
private const val WORM_W = 46f
private const val WORM_HX = 210f
private const val WORM_HY = 116f
private fun wormY(t: Float, w: Float): Float = 148f - 50f * (waveAt((t * 2f) % 1f, w) - .5f)
private fun wormSpine(pos: Float): Sk {
    val w = pos.coerceIn(0f, 1f) * 3f
    val spine = Sk()
    for (i in 0..60) { val t = i / 60f; val x = WORM_X0 + (WORM_X1 - WORM_X0) * t; val y = wormY(t, w); if (i == 0) spine.m(x, y) else spine.l(x, y) }
    return spine
}
private fun wormTail(penv: Float): Sk {
    val tc = penv * 30f
    return Sk().m(44f, 138f).c(26f, 140f - tc, 12f, 150f - tc, 8f, 132f - tc * 1.4f).c(18f, 148f - tc * .4f, 30f, 162f, 46f, 160f).z()
}
/*
 * MM-P155 (Dec 19): the envelope grip (Env to pos) is a spiny fin standing on the worm's back, about twice the old tail's
 * size: it leans forward for plus and back for minus, and fills with colour to its value. The tail is only a tail now.
 */
private const val FIN_X0 = 60f
private const val FIN_X1 = 150f
/** The top of the worm's back at x, for its shape w (0 sine .. 3 square): where the fin stands. */
private fun finBase(x: Float, w: Float): Float = wormY(((x - WORM_X0) / (WORM_X1 - WORM_X0)).coerceIn(0f, 1f), w) - WORM_W / 2 + 5f
private fun finH(t: Float): Float = 26f + 54f * sin(PI.toFloat() * (.12f + .76f * t))
private fun finSk(pos: Float, penv: Float): Sk {
    val w = pos.coerceIn(0f, 1f) * 3f
    val lean = penv.coerceIn(-1f, 1f) * 24f
    val sk = Sk()
    for (i in 0..12) { val x = FIN_X0 + (FIN_X1 - FIN_X0) * i / 12f; val y = finBase(x, w); if (i == 0) sk.m(x, y) else sk.l(x, y) }
    // back along the top: a spine's tip, then the skin sagging to the next one
    var px = 0f; var py = 0f
    for (j in 5 downTo 0) {
        val t = j / 5f; val x = FIN_X0 + (FIN_X1 - FIN_X0) * t; val h = finH(t); val tx = x + lean * h / 80f; val ty = finBase(x, w) - h
        if (j == 5) sk.l(tx, ty) else sk.q((px + tx) / 2f, (py + ty) / 2f + 9f, tx, ty)
        px = tx; py = ty
    }
    return sk.z()
}
private fun feeler(dx: Float, kCut: Float): Sk { val fl = 20f + 54f * kCut
    return Sk().m(WORM_HX + dx, 84f).q(WORM_HX + dx * 2.6f, 82f - fl * .6f, WORM_HX + dx * 2f, 82f - fl) }

/** The worm's glows: its body (the clearest), its tail, its head and both feelers. */
private fun wormGlows(pos: Float, penv: Float, kCut: Float): List<Glow> = listOf(
    Glow("pos", wormSpine(pos), w = WORM_W, strong = true), Glow("penv", finSk(pos, penv)), Glow("table", oval(WORM_HX, WORM_HY, 38f, 35f)),
    Glow("cut", feeler(-10f, kCut), w = 2.4f), Glow("cut", feeler(10f, kCut), w = 2.4f),
)

private fun DrawScope.worm(pos: Float, kPos: Float, penv: Float, kPenv: Float, kCut: Float, table: Int, lime: Color, teal: Color) {
    val w = pos.coerceIn(0f, 1f) * 3f
    val spine = wormSpine(pos)
    val p = spine.path(.8f)
    // MM-P155: the fin on its back (Env to pos), drawn first so the body covers its root
    val fin = finSk(pos, penv)
    var lo = 999f; var hi = 0f
    for (i in 0..12) { val b = finBase(FIN_X0 + (FIN_X1 - FIN_X0) * i / 12f, w); lo = minOf(lo, b); hi = maxOf(hi, b) }
    sticker(fin, 6f)
    part(fin, Rect(FIN_X0 - 30f, lo - 84f, FIN_X1 + 30f, hi), kPenv, teal)
    val lean = penv.coerceIn(-1f, 1f) * 24f
    for (j in 0..5) {
        val t = j / 5f; val x = FIN_X0 + (FIN_X1 - FIN_X0) * t; val h = finH(t); val b = finBase(x, w)
        // each spine runs up the fin and pokes out past its skin
        ink(Sk().m(x, b).q(x + lean * .3f, b - h * .5f, x + lean * (h + 7f) / 80f, b - h - 7f), 1.6f)
    }
    // little legs under each ring, two to a segment, like a caterpillar's
    for (i in 1 until 14) {
        val t = i / 14f; val x = WORM_X0 + (WORM_X1 - WORM_X0) * t; val y = wormY(t, w)
        for (lx in listOf(-3f, 4f)) { val leg = Sk().m(x + lx, y + WORM_W / 2 - 4f).l(x + lx - 2f, y + WORM_W / 2 + 6f).l(x + lx + 2f, y + WORM_W / 2 + 7f); ink(leg, 4.5f, PAPER); ink(leg, 1.8f) }
    }
    drawPath(p, INK, style = Stroke(WORM_W, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(p, PAPER, style = Stroke(WORM_W - 8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    if (kPos > 0f) drawPath(p, stripes(lime), style = Stroke((WORM_W - 8f) * kPos, cap = StrokeCap.Round, join = StrokeJoin.Round))
    // the rings round its body, a spot in every other one, and bristles along its back
    val bristle = Sk(); val r = Rnd(63)
    for (i in 1 until 14) {
        val t = i / 14f; val x = WORM_X0 + (WORM_X1 - WORM_X0) * t; val y = wormY(t, w)
        ink(Sk().m(x, y - 16f).q(x + 4f, y, x + 2f, y + 16f), 1.5f)
        if (i % 2 == 0) { drawCircle(INK, 2.6f, Offset(x + 5f, y - 4f)); drawCircle(PAPER, 1f, Offset(x + 4.4f, y - 4.6f)) }
        bristle.m(x + 3f, y - WORM_W / 2 + 3f).lr(-2f + r.next() * 4f, -5f - r.next() * 4f)
    }
    ink(bristle, 1.3f)
    // the tail (MM-P155: no longer a grip; the fin on its back is Env to pos), with a slime drip
    val tail = wormTail(0f)
    fill(tail, PAPER); ink(tail)
    val drip = Sk().m(14f, 150f).c(12f, 162f, 20f, 166f, 20f, 158f).z(); fill(drip, DROOL, .85f); ink(drip, 1.2f)
    // feelers: as long as the filter is open
    val fl = 20f + 54f * kCut
    for (dx in listOf(-10f, 10f)) {
        val f = feeler(dx, kCut)
        // a paper edge under the pen, or black on the dark screen vanishes
        ink(f, 7f, PAPER); ink(f, 2.4f)
        val tip = Offset(WORM_HX + dx * 2f, 82f - fl)
        drawCircle(PAPER, 9.5f, tip); drawCircle(INK, 7f, tip); drawCircle(teal, 5.2f * (.3f + .7f * kCut), tip)
    }
    // the head: one spot for each table
    val head = oval(WORM_HX, WORM_HY, 38f, 35f)
    sticker(head, 9f); fill(head, PAPER); ink(head, 2.8f)
    for (i in 0..table.coerceIn(0, 5)) drawCircle(lime, 3.8f, Offset(WORM_HX - 22f + i * 9f, WORM_HY + 24f))
    for (ex in listOf(WORM_HX - 12f, WORM_HX + 12f)) { fill(oval(ex, WORM_HY - 12f, 9f, 10f), PAPER); ink(oval(ex, WORM_HY - 12f, 9f, 10f), 2f); ink(spiral(ex, WORM_HY - 12f, 6.5f, 2.2f), 1.4f) }
    // a brow of wrinkles over the eyes
    ink(Sk().m(WORM_HX - 22f, WORM_HY - 28f).q(WORM_HX, WORM_HY - 34f, WORM_HX + 22f, WORM_HY - 28f), 1.4f)
    stip(WORM_HX - 26f, WORM_HY + 4f, 1f, WORM_HX + 28f, WORM_HY + 6f, 1.1f, 70f, 186f, 1f, 150f, 190f, 1f)
}

/** The worm's jaw over the Letter it is eating: a row of jagged teeth biting into the page's corner. */
private fun DrawScope.wormJaw() {
    val jaw = Sk().m(WORM_HX + 16f, WORM_HY + 4f).q(WORM_HX + 36f, WORM_HY + 2f, WORM_HX + 44f, WORM_HY + 16f)
    ink(jaw, 6f, PAPER); ink(jaw, 2.2f)
    for (i in 0 until 4) {
        val x = WORM_HX + 22f + i * 6f; val y = WORM_HY + 5f + i * 2.4f
        val t = Sk().m(x - 2.5f, y).l(x, y + 7f).l(x + 2.5f, y).z(); fill(t, PAPER); ink(t, 1.2f)
    }
}

/** MM-P133: the Kit creature's glows (the kit itself stays as Tyler liked it): hat, skin, belly and both sticks. */
private fun kitGlows(kDecay: Float): List<Glow> {
    val sl = 40f + 56f * kDecay
    val sticks = listOf(-1f, 1f).map { side ->
        val hx = 160f + side * 92f
        Glow("decay", Sk().m(hx, 118f).l(hx + side * sl * .55f, 118f - sl * .83f), w = 9f)
    }
    return listOf(Glow("snap", oval(160f, 30f, 66f, 10f)), Glow("tone", oval(160f, 78f, 56f, 16f)), Glow("tune", oval(160f, 160f, 60f, 56f))) + sticks
}

/* Drum: the kit as a creature */
private fun DrawScope.kit(kSnap: Float, kTone: Float, kTune: Float, kDecay: Float, lime: Color, teal: Color) {
    // the arms and sticks: longer sticks for a longer ring
    val sl = 40f + 56f * kDecay
    for (side in listOf(-1f, 1f)) {
        val sx = 160f + side * 52f; val hx = 160f + side * 92f
        val arm = Sk().m(sx, 150f).q(160f + side * 82f, 150f, hx, 118f)
        ink(arm, 7f); ink(arm, 4f, PAPER)
        val tip = Offset(hx + side * sl * .55f, 118f - sl * .83f)
        drawLine(INK, Offset(hx, 118f), tip, 9f, cap = StrokeCap.Round)
        drawLine(lerp(PAPER, Color(0xFFC89A5A), .6f), Offset(hx, 118f), tip, 5f, cap = StrokeCap.Round)
        if (kDecay > 0f) drawLine(lime, Offset(hx, 118f), Offset(hx + (tip.x - hx) * kDecay, 118f + (tip.y - 118f) * kDecay), 3f, cap = StrokeCap.Round)
        drawCircle(INK, 6f, tip); drawCircle(PAPER, 3.6f, tip)
    }
    // the kick: its belly, with a face
    val kick = oval(160f, 160f, 60f, 56f)
    sticker(kick, 10f)
    part(kick, Rect(100f, 104f, 220f, 216f), kTune, lime)
    ink(oval(160f, 160f, 46f, 42f), 1.6f, dash = floatArrayOf(3f, 4f))
    for (ex in listOf(142f, 178f)) { fill(oval(ex, 150f, 9f, 10f), PAPER); ink(oval(ex, 150f, 9f, 10f), 2f); ink(spiral(ex, 150f, 6.5f, 2.2f), 1.4f) }
    val grin = Sk().m(136f, 176f).q(160f, 192f, 184f, 176f)
    ink(grin, 2.4f)
    for (i in 0 until 5) { val x = 142f + i * 9f; ink(Sk().m(x, 178f + (if (i in 1..3) 4f else 0f)).l(x + 3f, 186f).l(x + 6f, 179f + (if (i in 1..3) 4f else 0f)), 1.4f) }
    // the snare: its head, the drum skin is Tone
    val shell = Sk().m(104f, 78f).l(104f, 98f).q(160f, 116f, 216f, 98f).l(216f, 78f).z()
    sticker(shell, 7f); fill(shell, PAPER); ink(shell)
    for (i in 0 until 6) { val x = 112f + i * 19f; ink(Sk().m(x, 84f).l(x + 6f, 104f), 1.4f) }
    val skin = oval(160f, 78f, 56f, 16f)
    part(skin, Rect(104f, 62f, 216f, 94f), kTone, teal)
    // the hi-hat: its hat, Snap
    ink(Sk().m(160f, 62f).l(160f, 30f), 3f)
    val hat = oval(160f, 30f, 66f, 10f)
    sticker(hat, 6f)
    part(hat, Rect(94f, 20f, 226f, 40f), kSnap, Color(0xFFE8C14A))
    ink(oval(160f, 26f, 8f, 3f), 1.6f)
    stip(110f, 204f, 1f, 212f, 196f, 1.1f, 96f, 70f, .9f, 226f, 60f, 1f)
}

/* Pluck: a guitar body with a face; its whiskers are strings */
// MM-P133 (Tyler: "this guy could use a little bit more... these could be a little bit wider"): a bigger body with a
// neck and tuning-peg horns, feet and teeth; the whiskers spread wider and drawn thicker
private val WHISK_Y = floatArrayOf(40f, 108f, 176f)
private fun whisker(i: Int, kBright: Float, upTo: Float = 1f): Sk {
    val from = Offset(176f, 92f + i * 18f)
    val str = Sk().m(from.x, from.y)
    val n = maxOf(1, (30 * upTo).roundToInt())
    for (j in 1..n) { val t = j / 30f; str.l(from.x + (306f - from.x) * t, from.y + (WHISK_Y[i] - from.y) * t + sin(t * 20f) * (1.8f + 3.4f * kBright)) }
    return str
}
private fun pluckHole(): Sk = oval(132f, 160f, 34f, 34f)
/** The guitar body: its belly's fill is Body (MM-P156). */
private fun pluckGuitar(): Sk = Sk().m(132f, 34f).c(180f, 34f, 188f, 88f, 166f, 104f).c(214f, 118f, 212f, 214f, 132f, 216f)
    .c(52f, 214f, 50f, 118f, 98f, 104f).c(76f, 88f, 84f, 34f, 132f, 34f).z()
/** MM-P156: the whiskers are 1.5 times as thick as MM-P133's (4.4 units, now 6.6). */
private const val WHISK_W = 6.6f

/** The String creature's glows: its whole belly (Body, the clearest) and its three whiskers. */
private fun pluckGlows(kBright: Float): List<Glow> =
    listOf(Glow("body", pluckGuitar(), strong = true)) + listOf("decay", "bright", "damp").mapIndexed { i, id -> Glow(id, whisker(i, kBright), w = WHISK_W) }

private fun DrawScope.pluckBody(kBody: Float, kDecay: Float, kBright: Float, kDamp: Float, lime: Color, teal: Color) {
    // the neck and its head, with tuning pegs sticking out like horns
    val neckS = Sk().m(122f, 40f).l(120f, 10f).l(144f, 10f).l(142f, 40f).z()
    sticker(neckS, 6f); fill(neckS, PAPER); ink(neckS, 2.2f)
    for (y in listOf(18f, 28f)) ink(Sk().m(121f, y).l(143f, y), 1.2f)
    val headS = Sk().m(114f, 12f).l(116f, -2f).l(148f, -2f).l(150f, 12f).z()
    sticker(headS, 5f); fill(headS, PAPER); ink(headS, 2f)
    for ((px, py) in listOf(108f to 2f, 156f to 2f, 108f to 10f, 156f to 10f)) {
        ink(Sk().m(if (px < 132f) 116f else 148f, py).l(px, py - 3f), 4f, PAPER); ink(Sk().m(if (px < 132f) 116f else 148f, py).l(px, py - 3f), 1.8f)
        drawCircle(INK, 3.4f, Offset(px, py - 3f)); drawCircle(PAPER, 1.8f, Offset(px, py - 3f))
    }
    // two stubby feet
    for (fx in listOf(104f, 160f)) { val ft = oval(fx, 218f, 15f, 6f); sticker(ft, 4f); fill(ft, PAPER); ink(ft, 1.8f) }
    val g = pluckGuitar()
    sticker(g, 12f)
    fill(g, PAPER)
    // MM-P156 (Tyler: "the color in the bottom of him... maybe that is his whole body"): the belly's fill is Body, from
    // empty to brim full; drag anywhere on him to raise or lower it
    marker(g, Rect(52f, 30f, 212f, 218f), kBody, lime)
    ink(g, 2.8f)
    // wood grain down the body
    ink(Sk().m(80f, 132f).q(76f, 170f, 92f, 200f), 1.1f); ink(Sk().m(186f, 132f).q(190f, 170f, 174f, 200f), 1.1f)
    // the sound hole, with its rosette (MM-P156: a plain dark hole; the belly's fill shows Body)
    val hole = pluckHole()
    fill(hole, GUM); ink(hole)
    ink(oval(132f, 160f, 41f, 41f), 1.4f, dash = floatArrayOf(2f, 3f))
    ink(oval(132f, 160f, 45f, 45f), 1f, dash = floatArrayOf(1f, 4f))
    // the face on the top bout
    for (ex in listOf(114f, 150f)) { fill(oval(ex, 66f, 10f, 11f), PAPER); ink(oval(ex, 66f, 10f, 11f), 2f); ink(spiral(ex, 66f, 7f, 2f), 1.3f) }
    val grin = Sk().m(114f, 88f).q(132f, 100f, 150f, 88f)
    ink(grin, 2.2f)
    for (i in 0 until 4) { val x = 120f + i * 8f; val y = 91f + (if (i in 1..2) 3f else 0f); val t = Sk().m(x - 3f, y).l(x, y + 6f).l(x + 3f, y).z(); fill(t, PAPER); ink(t, 1.2f) }
    // the whiskers: three strings from its cheek; each is drawn as far as its value and wobbles more the brighter it is
    val ks = listOf(kDecay, kBright, kDamp)
    for (i in 0 until 3) {
        val str = whisker(i, kBright)
        ink(str, WHISK_W + 8.4f, PAPER); ink(str, WHISK_W)
        if (ks[i] > 0f) ink(whisker(i, kBright, ks[i]), WHISK_W * .68f, if (i == 0) lime else teal)
        drawCircle(INK, 7.5f, Offset(306f, WHISK_Y[i])); drawCircle(PAPER, 4.5f, Offset(306f, WHISK_Y[i]))
    }
    stip(76f, 196f, 1f, 190f, 200f, 1.1f, 96f, 44f, .9f, 172f, 50f, 1f)
}

/* ---------------- MM-P133: a glow on every part you can grab ---------------- */

/*
 * MM-P133 (Dec 19, Tyler: "there needs to be a glow around each object that you can manipulate... I don't know how to
 * trigger the beast"): every part you can drag wears a coloured outline, in the colour its readout uses. While nothing
 * is held the outlines pulse softly for a few seconds (after the body shows and after each let go), then rest at a
 * steady glow, so a still screen stops drawing; the part you hold lights up full. The FM neck, the Pluck sound hole and
 * the worm's body are the ones Tyler could not find, so theirs are the strongest. The glow is drawn as a ring outside
 * the part (its inside is cut back out), so it never covers the drawing or the colour that shows the value.
 */

/** One grabbable part's glow: a closed shape, or a line [w] thick (a neck, a body, a string), maybe inside an Inset. */
private class Glow(val id: String, val sk: Sk, val w: Float = 0f, val at: Inset? = null, val strong: Boolean = false)

/** The glows of one Analog object (Mouth, Eye, Letter, their Full view twins and the cauldron), in its drawing units. */
private fun objGlows(kind: String, ks: (String) -> Float, raw: (String) -> Float, at: Inset? = null): List<Glow> = when (kind) {
    "mouth" -> listOf(Glow("w1", lipsSk(), at = at))
    "mouth2" -> listOf(Glow("w2", lipsSk(), at = at))
    "eye" -> listOf(Glow("fenv", browSk(raw("fenv")), at = at), Glow("cut", lidEdgeSk(ks("cut")), w = 2.4f, at = at),
        Glow("res", irisSk(), at = at), Glow("drive", bagSk(), at = at))
    "letter", "letter2" -> {
        val (a, r) = if (kind == "letter") "aa" to "ar" else "fa" to "fr"
        val (l, rt) = letterHalves(ks(a), ks(r))
        listOf(Glow(a, l, at = at), Glow(r, rt, at = at))
    }
    "cauldron" -> listOf(Glow("spread", oval(80f, 34f, 36f, 26f), at = at),
        Glow("uni", Sk().m(18f, 70f).c(24f, 62f, 136f, 62f, 142f, 70f).c(136f, 80f, 24f, 80f, 18f, 70f).z(), at = at),
        Glow("noise", oval(80f, 92f, 46f, 11f), at = at),
        Glow("sub", Sk().m(24f, 100f).l(136f, 100f).c(130f, 126f, 110f, 140f, 80f, 140f).c(50f, 140f, 30f, 126f, 24f, 100f).z(), at = at))
    else -> emptyList()
}

/** Pulses a few times while nothing is held, then rests at 0 (no more frames); 1 while a part is held. */
@Composable
private fun glowPulse(key: Any, held: String): androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val pulse = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(key, held.isEmpty()) {
        if (held.isNotEmpty()) { pulse.snapTo(1f); return@LaunchedEffect }
        pulse.snapTo(0f)
        repeat(GLOW_PULSES) {
            pulse.animateTo(1f, androidx.compose.animation.core.tween(650))
            pulse.animateTo(0f, androidx.compose.animation.core.tween(950))
        }
    }
    return pulse
}

/** How many soft pulses the glows give before they rest (about 1.6 s each). */
internal const val GLOW_PULSES = 4

/** The glows as rings outside each part; the held part's lights up full. Called inside the object's own scale. */
private fun DrawScope.glows(list: List<Glow>, held: String, pulse: Float, colorOf: (String) -> Color) {
    for (g in list) {
        val on = g.id == held
        val c = colorOf(g.id)
        val s = g.at?.s ?: 1f
        val a = if (on) 1f else (if (g.strong) .62f else .42f) + (if (g.strong) .38f else .4f) * pulse
        val edge = (if (on) 4.2f else if (g.strong) 3.6f else 2.6f) / s
        val draw: DrawScope.() -> Unit = {
            val p = g.sk.path(0f)
            drawIntoCanvas { cv ->
                cv.saveLayer(Rect(-40f, -40f, 400f, 300f), androidx.compose.ui.graphics.Paint())
                if (g.w > 0f) {
                    drawPath(p, c.copy(alpha = a * .4f), style = Stroke(g.w + edge * 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(p, c.copy(alpha = a), style = Stroke(g.w + edge * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(p, Color.Black, style = Stroke(g.w, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                } else {
                    drawPath(p, c.copy(alpha = a * .4f), style = Stroke(edge * 5f, join = StrokeJoin.Round))
                    drawPath(p, c.copy(alpha = a), style = Stroke(edge * 2f, join = StrokeJoin.Round))
                    drawPath(p, Color.Black, blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                }
                cv.restore()
            }
        }
        val i = g.at
        if (i != null) inset(i, draw) else draw()
    }
}
