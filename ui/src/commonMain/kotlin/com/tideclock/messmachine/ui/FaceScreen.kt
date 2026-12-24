package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.FaceState
import com.tideclock.messmachine.engine.Project
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.random.Random
import kotlin.math.hypot

/**
 * MM-P143: where every part of the Face sits, in drawing units (102 across, 154 down, the face itself 0 to 100 across),
 * and the touch areas in the order they are tried (small gadgets before the big parts around them). The drawing
 * (FaceDraw.kt), the touch code below and the big test all read this, so a part is hit exactly where it is drawn.
 */
object FaceLayout {
    const val W = 102f
    const val H = 154f
    const val MOUTH_L = 18f
    const val MOUTH_R = 82f
    const val UP_T = 101f
    const val ROW_SPLIT = 111f
    const val LOW_B = 121.5f
    const val BEARD_T = 126f

    /** A touch area: a circle (a, b, r), a box (a, b, c, d = left, top, right, bottom) or a fat line (a, b to c, d, r wide). */
    class Zone(val id: String, val kind: Int, val a: Float, val b: Float, val c: Float, val d: Float = 0f, val r: Float = 0f) {
        fun contains(u: Float, v: Float): Boolean = when (kind) {
            CIRCLE -> hypot(u - a, v - b) <= c
            BOX -> u in a..c && v in b..d
            else -> segDist(u, v) <= r
        }
        private fun segDist(u: Float, v: Float): Float {
            val dx = c - a; val dy = d - b
            val t = (((u - a) * dx + (v - b) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
            return hypot(u - (a + dx * t), v - (b + dy * t))
        }
        /** The box around it, in units. */
        fun bounds(): Rect = when (kind) {
            CIRCLE -> Rect(a - c, b - c, a + c, b + c)
            BOX -> Rect(a, b, c, d)
            else -> Rect(minOf(a, c) - r, minOf(b, d) - r, maxOf(a, c) + r, maxOf(b, d) + r)
        }
        val center: Offset get() = bounds().center
    }
    const val CIRCLE = 0; const val BOX = 1; const val SEG = 2

    val HAIR_BASE = listOf(Offset(16f, 30f), Offset(30f, 14f), Offset(50f, 8f), Offset(70f, 14f), Offset(84f, 30f))
    val HAIR_TIP = listOf(Offset(4f, 15f), Offset(21f, 1.5f), Offset(45f, .5f), Offset(78f, 1.5f), Offset(96f, 15f))
    val EYE = listOf(Offset(32f, 57f), Offset(68f, 57f))
    val GADGET = listOf(Offset(13f, 58f), Offset(89f, 58f))
    val REC = Offset(50f, 27f)
    val PLAY = Offset(13f, 43f)
    val CHEEK = listOf(Offset(19f, 80f), Offset(81f, 80f))
    // Tyler (Dec 19): "Enlarge nostrils for easier striking": twice the area they had (radius 4.5 to 6.4), moved 1.5 out
    // and 0.5 up so the mustache's middle keeps its room
    val NOSTRIL = listOf(Offset(41.5f, 84.5f), Offset(58.5f, 84.5f))
    const val NOSTRIL_R = 6.4f
    val NOSE = Offset(50f, 77f)
    val EAR = listOf(Offset(4.5f, 72f), Offset(95.5f, 72f))

    /** One tooth's width for n notes (the filling takes the first place in each row). */
    fun toothW(n: Int): Float = (MOUTH_R - MOUTH_L) / (n + 1)

    /** Every touch area for a face whose rows have n notes, in the order they are tried. */
    fun zones(n: Int): List<Zone> {
        val tw = toothW(n)
        return listOf(
            Zone("rec", CIRCLE, REC.x, REC.y, 8f),
            Zone("play", CIRCLE, PLAY.x, PLAY.y, 7f),
            Zone("gadget-l", CIRCLE, GADGET[0].x, GADGET[0].y, 5.5f),
            Zone("gadget-r", CIRCLE, GADGET[1].x, GADGET[1].y, 5.5f),
            Zone("fill-up", BOX, MOUTH_L, UP_T, MOUTH_L + tw, ROW_SPLIT),
            Zone("fill-low", BOX, MOUTH_L, ROW_SPLIT, MOUTH_L + tw, LOW_B),
            Zone("teeth-up", BOX, MOUTH_L + tw, UP_T, MOUTH_R, ROW_SPLIT),
            Zone("teeth-low", BOX, MOUTH_L + tw, ROW_SPLIT, MOUTH_R, LOW_B),
            // review fix (Dec 19): the lips' hold areas are the mouth's corners, 10 units tall (37 dp on the Fold cover), where
            // nothing else plays; the thin strips along the lips stay too. The bags reach down to the cheekbone.
            Zone("lip-up", BOX, 9f, 91f, 25f, UP_T),
            Zone("lip-up-r", BOX, 75f, 91f, 91f, UP_T),
            Zone("lip-low", BOX, 8f, 116f, 24f, 126f),
            Zone("lip-low-r", BOX, 76f, 116f, 92f, 126f),
            Zone("lip-up-m", BOX, 25f, 97f, 75f, UP_T),
            Zone("lip-low-m", BOX, 24f, LOW_B, 76f, BEARD_T),
            Zone("bag-l", BOX, 23f, 64.5f, 41f, 74.5f),
            Zone("bag-r", BOX, 59f, 64.5f, 77f, 74.5f),
            // Tyler (Dec 19): octave shifting for the eyes. The heavy upper lid (between the brow and the eye) is a tap for an
            // octave up; the eye bag under it a tap for an octave down, and still a one-second hold for its sound
            // Dec 19 review: 8 units tall (it was 6, about 20 dp), the room taken from the brow above
            Zone("lid-l", BOX, 21f, 43f, 43f, 51f),
            Zone("lid-r", BOX, 57f, 43f, 79f, 51f),
            Zone("eye-l", BOX, 21f, 51f, 43f, 64.5f),
            Zone("eye-r", BOX, 57f, 51f, 79f, 64.5f),
            // Dec 19 review: the nose tip is tried before the nostrils, so their big circles (which overlap it) never cover it
            Zone("nose", CIRCLE, NOSE.x, NOSE.y, 6f),
            Zone("nostril-l", CIRCLE, NOSTRIL[0].x, NOSTRIL[0].y, NOSTRIL_R),
            Zone("nostril-r", CIRCLE, NOSTRIL[1].x, NOSTRIL[1].y, NOSTRIL_R),
            Zone("cheek-l", CIRCLE, CHEEK[0].x, CHEEK[0].y, 8.5f),
            Zone("cheek-r", CIRCLE, CHEEK[1].x, CHEEK[1].y, 8.5f),
            Zone("stache-l", BOX, 25f, 87f, 46f, 97f),
            Zone("stache-m", BOX, 46f, 87f, 54f, 97f),
            Zone("stache-r", BOX, 54f, 87f, 75f, 97f),
            Zone("brow-l", BOX, 19f, 36f, 43f, 43f),
            Zone("brow-r", BOX, 57f, 36f, 81f, 43f),
            Zone("beard", BOX, 28f, BEARD_T, 72f, 152f),
            Zone("ear-l", BOX, 0f, 59f, 9.5f, 86f),
            Zone("ear-r", BOX, 90.5f, 59f, 100f, 86f),
        ) + (0 until 5).map { k -> Zone("hair-$k", SEG, HAIR_BASE[k].x, HAIR_BASE[k].y, HAIR_TIP[k].x, HAIR_TIP[k].y, 4.5f) }
    }

    fun hit(zs: List<Zone>, u: Float, v: Float): Zone? = zs.firstOrNull { it.contains(u, v) }

    /** MM-P181: a skin's touch areas. MM-P234: a drawn skin's sit on its drawing's parts (FaceArtData.kt); Classic's are these. */
    fun zonesFor(skin: String, n: Int): List<Zone> = FaceSkins.zones(skin, n) ?: zones(n)

    /**
     * MM-P181 edit mode: the sound a tap on a touch area changes (the teeth and their filling and lips change the row's
     * sound, an eye, its lid, bag and gadget the eye's, the beard the upper teeth's, which it strums); null for parts
     * with no sound of their own (Rec, Play, brows, mustache, ears).
     */
    fun editFor(zone: String): String? = soundFor(zone) ?: when (zone) {
        "teeth-up", "fill-up", "beard" -> "teeth-up"
        "teeth-low", "fill-low" -> "teeth-low"
        "eye-l", "lid-l", "gadget-l" -> "eye-l"
        "eye-r", "lid-r", "gadget-r" -> "eye-r"
        else -> null
    }

    /** How the face fits a box w by h (px): s px per unit, centred across, centred down when there is room. */
    class Fit(val s: Float, val ox: Float, val oy: Float) {
        fun x(u: Float) = ox + (u + 1f) * s
        fun y(v: Float) = oy + v * s
        fun p(u: Float, v: Float) = Offset(x(u), y(v))
        fun u(px: Float) = (px - ox) / s - 1f
        fun v(py: Float) = (py - oy) / s
        fun rect(r: Rect) = Rect(x(r.left), y(r.top), x(r.right), y(r.bottom))
    }
    fun fit(w: Float, h: Float): Fit {
        val s = minOf(w / W, h / H)
        return Fit(s, (w - W * s) / 2f, maxOf(0f, (h - H * s) / 2f))
    }

    /** Which sound a one-second hold on a touch area picks (null where a hold does nothing). */
    fun soundFor(zone: String): String? = when (zone) {
        "bag-l" -> "eye-l"; "bag-r" -> "eye-r"
        "cheek-l", "cheek-r", "nostril-l", "nostril-r", "nose" -> zone
        else -> when {
            zone.startsWith("lip-up") -> "teeth-up"
            zone.startsWith("lip-low") -> "teeth-low"
            zone.startsWith("hair-") -> zone
            else -> null
        }
    }

    /** The beard's strings: tier k sits at 127 + 4k, six of them. */
    fun tierOf(v: Float): Int = floor((v - (BEARD_T + 1f)) / 4f).toInt().coerceIn(0, 5)
}

/** One finger on the face: the part it landed on and what it is doing there. */
private class FaceTouch(val zone: String, val su: Float, val sv: Float, val t0: Long) {
    var eid = -1
    var tooth = -1
    var tier = -1
    var hair = -1
    var moved = false
    var dead = false
    /** On an eye that was already holding a note: the touch waits to see if it is a quick tap (which stops the eye). */
    var wasHeld = false
    var applied = false
    /** The one-second hold fired (its sound picker opened), so the lift is not a tap. */
    var holdFired = false
    val longOk = FaceLayout.soundFor(zone) != null
}

/**
 * MM-P143: the Face. One big face in Tyler's pen: every feature plays (FaceLayout), several at once (two hands on the
 * drums and the teeth). A clear tagged box over each part lets What the FAQ explain it and the big test find it; the
 * boxes take no touches, so every touch reaches the face underneath.
 */
@Composable
fun FaceScreen(state: AppState, piece: Boolean = false) {
    val f = state.face
    LaunchedEffect(state.project) { f.ensure() }
    // Fix list D4: edit mode ends when the Face leaves the screen, so the next Face (Play tab or desk piece) plays
    DisposableEffect(Unit) { f.wake(4000); onDispose { f.letGoAll(); if (f.editing) f.switchEdit(false) } }
    // Fix list D5: a library pick that never landed lets its pad go once the library closes
    LaunchedEffect(state.overlay) { f.libraryClosed() }
    val n = f.teethNotes().size
    val skin = f.skin
    val zones = remember(n, skin) { FaceLayout.zonesFor(skin, n) }
    // a new skin may name sounds the mess does not have yet: they go on free pads
    LaunchedEffect(skin) { f.ensure() }
    var tick by remember { mutableLongStateOf(0L) }
    // the frame clock runs a moment after each touch (blush, flare, sway, the glow's pulse), never while idle
    LaunchedEffect(f.wakeN) { while (true) { val t = withFrameNanos { it }; tick = t; if (state.nanoTime() > f.awakeUntil) break } }
    // Rec's light pulses and Play's crank turns while recording or playing
    val looping = (state.live.rec || state.playing) && !UiFlags.testing
    // (about 30 frames a second is plenty for a pulsing light; the face is a big drawing)
    LaunchedEffect(looping) { if (looping) { var last = 0L; while (true) withFrameNanos { if (it - last > 33_000_000L) { tick = it; last = it } } } }
    // review fix (Dec 19): the loop's own hits move the face as it plays back (blush, flare, the teeth sink)
    LaunchedEffect(Unit) { snapshotFlow { state.heardStep }.collect { st -> if (st >= 0) f.onStep(state.heardPat, st) } }
    // and the face blinks now and then, every 3 to 6 seconds, while it is on screen (not in the test: its pictures stay put)
    LaunchedEffect(Unit) { if (!UiFlags.testing) while (true) { delay(Random.nextLong(3000L, 6000L)); f.blink() } }
    val held = remember { mutableStateListOf<String>() }
    var skinsOpen by remember { mutableStateOf(false) }
    val tm = rememberTextMeasurer()
    val monoFace = Mono  // read here: a resource font can only be loaded while composing
    // MM-P234: a drawn skin's picture (loaded here for the same reason)
    val artImg = FaceArt.of(skin)?.let { org.jetbrains.compose.resources.imageResource(it.img) }
    @Suppress("UNUSED_VARIABLE") val v = state.version
    BoxWithConstraints(Modifier.fillMaxSize().background(C.Paper).tagged("face-page")) {
        val dens = LocalDensity.current
        val wpx = with(dens) { maxWidth.toPx() }
        val hpx = with(dens) { maxHeight.toPx() }
        val fit = remember(wpx, hpx) { FaceLayout.fit(wpx, hpx) }
        Canvas(
            Modifier.fillMaxSize().tagged("face").pointerInput(zones, fit) {
                awaitEachGesture {
                    val ts = HashMap<PointerId, FaceTouch>()
                    var lastT = 0L
                    fun eyeXY(e: Int, u: Float, vv: Float): Pair<Float, Float> { val z = zones.first { it.id == if (e == 0) "eye-l" else "eye-r" }; return ((u - z.a) / (z.c - z.a)).coerceIn(0f, 1f) to ((vv - z.b) / (z.d - z.b)).coerceIn(0f, 1f) }
                    fun eyeUp(t: FaceTouch, e: Int, at: Long) {
                        if (t.wasHeld && !t.applied) {
                            // a quick tap (under 250 ms, no slide) on a held eye stops it; a longer still touch moves it there
                            if (at - t.t0 < 250L) { f.eyeTapStop(e); return }
                            val (x, y) = eyeXY(e, t.su, t.sv); f.eyeMove(e, x, y, false)
                        }
                        f.eyeLift(e)
                    }
                    fun up(t: FaceTouch, at: Long) {
                        held.remove(t.zone)
                        if (t.dead) return
                        when (t.zone) {
                            "teeth-up", "teeth-low" -> if (t.tooth >= 0) f.toothUp(t.tooth / 100, t.tooth % 100)
                            "eye-l" -> eyeUp(t, 0, at)
                            "eye-r" -> eyeUp(t, 1, at)
                            "stache-l" -> f.octave(0, false)
                            "stache-r" -> f.octave(1, false)
                            "stache-m" -> f.bendTo(0f, false)
                            "brow-l" -> f.browTo(0, null)
                            "brow-r" -> f.browTo(1, null)
                            "beard" -> f.strumLetGo()
                            "ear-l" -> f.earUp()
                            "ear-r" -> f.earLift()
                            // a quick tap on the eye bag is an octave down; a one-second hold picks its sound
                            "bag-l" -> if (!t.moved && !t.holdFired) f.eyeOctave(0, -1)
                            "bag-r" -> if (!t.moved && !t.holdFired) f.eyeOctave(1, -1)
                            // Dec 19 review: the upper lid too, on a clean lift (a finger sliding off it does nothing)
                            "lid-l" -> if (!t.moved) f.eyeOctave(0, 1)
                            "lid-r" -> if (!t.moved) f.eyeOctave(1, 1)
                            else -> f.lift(t.eid)
                        }
                    }
                    fun toothAt(u: Float, vv: Float): Int {
                        if (skin.isNotEmpty()) return FaceArt.toothAt(skin, n, u, vv)
                        if (u < FaceLayout.MOUTH_L || u > FaceLayout.MOUTH_R || vv < FaceLayout.UP_T - 1f || vv > FaceLayout.LOW_B + 1f) return -1
                        val i = floor((u - FaceLayout.MOUTH_L) / FaceLayout.toothW(n)).toInt()
                        if (i < 1 || i > n) return -1
                        return (if (vv < FaceLayout.ROW_SPLIT) 0 else 100) + i - 1
                    }
                    // MM-P234: a drawn skin's strings run where they are drawn (down the cables, drool and roots, across the tongue)
                    val beardBox = zones.first { it.id == "beard" }.bounds()
                    fun tierAt(u: Float, vv: Float) = if (skin.isNotEmpty()) FaceArt.tierAt(skin, u, vv) else FaceLayout.tierOf(vv)
                    fun onBeard(u: Float, vv: Float) = if (skin.isNotEmpty()) u in beardBox.left - 4f..beardBox.right + 4f && vv in beardBox.top - 4f..beardBox.bottom + 4f else u in 24f..76f
                    fun browV(zone: String, vv: Float) = (1f - (vv - (zones.firstOrNull { it.id == zone }?.b ?: 36f)) / 13.5f).coerceIn(0f, 1f)
                    fun down(id: PointerId, u: Float, vv: Float, t: Long) {
                        val z = FaceLayout.hit(zones, u, vv) ?: return
                        val ft = FaceTouch(z.id, u, vv, t)
                        ts[id] = ft
                        held.add(z.id)
                        f.lookX = u / 100f; f.lookY = vv / FaceLayout.H
                        // MM-P181 edit mode: a tap picks what the part plays instead of playing it
                        if (f.editing) {
                            ft.dead = true
                            val part = FaceLayout.editFor(z.id)
                            if (part != null) f.picking = part else state.say("That part has no sound of its own: it plays the others or works the mix.")
                            f.wake()
                            return
                        }
                        when (z.id) {
                            "rec" -> { f.rec(); ft.dead = true }
                            "play" -> { f.play(); ft.dead = true }
                            "gadget-l" -> { f.toggleEyeHold(0); ft.dead = true }
                            "gadget-r" -> { f.toggleEyeHold(1); ft.dead = true }
                            "fill-up" -> { f.toggleRowHold(0); ft.dead = true }
                            "fill-low" -> { f.toggleRowHold(1); ft.dead = true }
                            "lid-l", "lid-r" -> { f.wake() }
                            "teeth-up", "teeth-low" -> { val k = toothAt(u, vv); ft.tooth = k; if (k >= 0) f.toothDown(k / 100, k % 100) }
                            "eye-l", "eye-r" -> {
                                val e = if (z.id == "eye-l") 0 else 1
                                if (f.eyeHeldOn(e)) ft.wasHeld = true
                                else { val (x, y) = eyeXY(e, u, vv); f.eyeMove(e, x, y, true) }
                            }
                            "stache-l" -> f.octave(0, true)
                            "stache-r" -> f.octave(1, true)
                            "stache-m" -> f.bendTo(0f, true)
                            "brow-l" -> f.browTo(0, browV("brow-l", vv))
                            "brow-r" -> f.browTo(1, browV("brow-r", vv))
                            "beard" -> { ft.tier = tierAt(u, vv); f.strum(ft.tier) }
                            "ear-l" -> f.earDown()
                            "ear-r" -> { if (!f.earPlay()) ft.dead = true }
                            "bag-l", "bag-r" -> { f.wake() }
                            else -> if (z.id.startsWith("lip-")) f.wake() else { ft.eid = f.hit(z.id); if (z.id.startsWith("hair-")) ft.hair = z.id.removePrefix("hair-").toInt() }
                        }
                    }
                    fun move(ft: FaceTouch, u: Float, vv: Float, at: Long) {
                        if (!ft.moved && hypot(u - ft.su, vv - ft.sv) > 2.5f) ft.moved = true
                        f.lookX = u / 100f; f.lookY = vv / FaceLayout.H
                        if (ft.dead) return
                        when (ft.zone) {
                            "teeth-up", "teeth-low" -> {
                                val k = toothAt(u, vv)
                                if (k != ft.tooth) { if (ft.tooth >= 0) f.toothUp(ft.tooth / 100, ft.tooth % 100); if (k >= 0) f.toothDown(k / 100, k % 100); ft.tooth = k }
                            }
                            "eye-l", "eye-r" -> {
                                val e = if (ft.zone == "eye-l") 0 else 1
                                // a held eye touched again moves only once the finger slides or stays past a quick tap
                                if (ft.wasHeld && !ft.applied && !ft.moved && at - ft.t0 < 250L) return
                                ft.applied = true
                                val (x, y) = eyeXY(e, u, vv); f.eyeMove(e, x, y, false)
                            }
                            "stache-m" -> f.bendTo((u - ft.su) / 10f, true)
                            "brow-l" -> f.browTo(0, browV("brow-l", vv))
                            "brow-r" -> f.browTo(1, browV("brow-r", vv))
                            "beard" -> {
                                val k = tierAt(u, vv)
                                if (k != ft.tier && onBeard(u, vv)) {
                                    // every string crossed sounds, in the order the finger crossed them
                                    val step = if (k > ft.tier) 1 else -1
                                    var j = ft.tier + step
                                    while (true) { f.strum(j); if (j == k) break; j += step }
                                    ft.tier = k
                                }
                            }
                            "ear-r" -> f.earPitch(-(vv - ft.sv) / 13f * 12f)
                            else -> if (ft.hair >= 0) {
                                // a flick: each strand the finger crosses plays
                                val z = FaceLayout.hit(zones, u, vv)
                                val k = if (z != null && z.id.startsWith("hair-")) z.id.removePrefix("hair-").toInt() else -1
                                if (k >= 0 && k != ft.hair) { f.hit("hair-$k"); ft.hair = k }
                            }
                        }
                    }
                    fun fireHold(ft: FaceTouch) {
                        val s = FaceLayout.soundFor(ft.zone) ?: return
                        ft.holdFired = true
                        up(ft, lastT); ft.dead = true
                        f.picking = s
                    }
                    try {
                        while (true) {
                            val pend = ts.values.filter { it.longOk && !it.moved && !it.dead }
                            val wait = pend.minOfOrNull { it.t0 + FaceState.HOLD_MS - lastT }
                            val ev = if (wait != null) withTimeoutOrNull(wait.coerceAtLeast(1L)) { awaitPointerEvent() } else awaitPointerEvent()
                            if (ev == null) {
                                lastT += wait!!.coerceAtLeast(1L)
                                for (t in pend) if (lastT - t.t0 >= FaceState.HOLD_MS) fireHold(t)
                                continue
                            }
                            for (c in ev.changes) {
                                lastT = c.uptimeMillis
                                val u = fit.u(c.position.x); val vv = fit.v(c.position.y)
                                val ft = ts[c.id]
                                if (c.pressed && ft == null && !c.previousPressed) down(c.id, u, vv, c.uptimeMillis)
                                else if (c.pressed && ft != null) { if (c.position != c.previousPosition) move(ft, u, vv, c.uptimeMillis) }
                                else if (!c.pressed && ft != null) { up(ft, c.uptimeMillis); ts.remove(c.id) }
                                c.consume()
                            }
                            if (ev.changes.none { it.pressed }) break
                        }
                    } finally {
                        // a touch cut off (not lifted) is never a tap
                        for (t in ts.values) { t.moved = true; up(t, lastT) }
                        ts.clear()
                        f.wake(4000)
                    }
                }
            },
        ) {
            drawFace(state, f, fit, n, tick, held, tm, monoFace, zones, artImg)
        }
        // the tagged parts, for What the FAQ and the big test (they take no touches)
        for (z in zones) {
            val r = fit.rect(z.bounds())
            Box(Modifier.offset(with(dens) { r.left.toDp() }, with(dens) { r.top.toDp() }).size(with(dens) { r.width.toDp() }, with(dens) { r.height.toDp() }).tagged("face-${z.id}"))
        }
        // review fix (Dec 19): a small key back to the pads (it was only in Settings), in the empty corner beside the beard
        // MM-P181: the Skin key above it; Edit in the other corner (both corners are empty beside the beard on every skin)
        // Fix list D10: in a desk piece the corner keys shrink with the piece (a half-width face is about half a phone wide),
        // so they stay in the corners and off the cheeks; the Pads key is left out there (it only leaves the Play tab's Face)
        val k = if (piece) (maxWidth.value / 360f).coerceIn(.55f, 1f) else 1f
        fun Modifier.corner(o: androidx.compose.ui.graphics.TransformOrigin) = if (k < 1f) this.graphicsLayer { scaleX = k; scaleY = k; transformOrigin = o } else this
        Column(Modifier.align(Alignment.BottomStart).corner(androidx.compose.ui.graphics.TransformOrigin(0f, 1f)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Btn("Skin", { skinsOpen = true }, small = true, tight = true, tag = "face-skin", modifier = Modifier.widthIn(min = Floor.KEY.rdp))
            if (!piece) Btn("Pads", { f.show(false) }, small = true, tight = true, icon = "Pads", tag = "face-pads")
        }
        Btn(if (f.editing) "Done" else "Edit", { f.switchEdit() }, on = f.editing, onColor = C.Yellow, small = true, tight = true, tag = "face-edit",
            modifier = Modifier.align(Alignment.BottomEnd).corner(androidx.compose.ui.graphics.TransformOrigin(1f, 1f)).padding(6.dp).widthIn(min = Floor.KEY.rdp))
        if (f.editing) Box(Modifier.align(Alignment.TopCenter).padding(top = 4.dp).background(C.Ink.copy(alpha = .85f)).border(2.dp, C.Yellow).padding(horizontal = 10.dp, vertical = 4.dp).tagged("face-edit-banner")) {
            T("EDIT: TAP A PART TO PICK ITS SOUND", size = 11.sp, color = C.Yellow, spacing = .06.em, lines = 1)
        }
        f.picking?.let { FacePicker(state, it) }
        if (skinsOpen) FaceSkinPicker(state) { skinsOpen = false }
    }
}

/**
 * The sound picker (a one-second hold on a part, or a tap on it in edit mode): first your pads, one bank at a time,
 * then a Library key for any sound in the library, and the part's own sound. Saved with the skin on screen.
 */
@Composable
private fun FacePicker(state: AppState, id: String) {
    val f = state.face
    val s = FaceState.sound(id) ?: return
    val now = f.padOf(id)
    var bank by remember(id) { mutableStateOf(if (now >= 0) now / Project.BANK else state.bank) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable(MutableInteractionSource(), indication = null) { f.picking = null }.tagged("face-pick-scrim"),
        contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).padding(12.dp).background(C.Ink).border(3.dp, C.Teal).clickable(MutableInteractionSource(), indication = null) { }.padding(10.dp)
            .verticalScroll(rememberScrollState()).tagged("face-pick")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(f.partName(id).uppercase(), size = 14.sp, color = C.Teal, spacing = .08.em, lines = 1)
                    T(FaceState.skinName(f.skin), size = 11.sp, color = C.Dim, lines = 1)
                }
                CloseScrew({ f.picking = null }, tag = "face-pick-close")
            }
            val nowName = if (now >= 0) "pad ${now + 1}, " + state.shortOf(state.project.kit[now]).ifEmpty { state.lib.titleOf(state.project.kit[now]) } else s.start
            Note("Plays $nowName now." + (if (id == "teeth-up") " The ${f.partName("beard").lowercase()} strums it too." else "") + " Pick one of your pads:", modifier = Modifier.padding(bottom = 6.dp), color = C.Cream)
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (b in 0 until Project.NPADS / Project.BANK) Btn("${b + 1}", { bank = b }, on = bank == b, onColor = C.Teal, small = true, tag = "face-pick-bank-$b", modifier = Modifier.weight(1f))
            }
            for (r in 0 until 4) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0 until 4) {
                    val pad = bank * Project.BANK + r * 4 + c
                    val k = state.project.kit[pad]
                    val name = if (k.isEmpty()) "empty" else state.shortOf(k).ifEmpty { state.lib.titleOf(k) }
                    val on = now == pad
                    Column(Modifier.weight(1f).heightIn(min = 44.dp).background(if (k.isEmpty()) C.Ink else C.Card).border(if (on) 3.dp else 1.dp, if (on) C.Teal else C.Dim.copy(alpha = .5f))
                        .then(if (k.isEmpty()) Modifier else Modifier.clickable { f.pickSound(id, pad) }).padding(4.dp).tagged("face-pick-$pad")) {
                        T("${pad + 1}", size = 11.sp, color = if (on) C.Teal else C.Dim, lines = 1)
                        T(name, size = 10.sp, color = if (k.isEmpty()) C.Dim else C.Cream, lines = 1)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("Sounds", { f.pickFromLibrary(id) }, small = true, icon = "Sounds", tag = "face-pick-lib", modifier = Modifier.weight(1f))
                Btn("Its own: ${s.start}", { f.resetSound(id) }, small = true, tag = "face-pick-reset", modifier = Modifier.weight(1f))
            }
        }
    }
}

/** MM-P181: the Skin key's card: the five faces. Each keeps its own sounds, so a skin is a saved setup too. */
@Composable
private fun FaceSkinPicker(state: AppState, close: () -> Unit) {
    val f = state.face
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable(MutableInteractionSource(), indication = null) { close() }.tagged("face-skin-scrim"),
        contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).padding(12.dp).background(C.Ink).border(3.dp, C.Yellow).clickable(MutableInteractionSource(), indication = null) { }.padding(10.dp).tagged("face-skins")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("SKINS", size = 14.sp, color = C.Yellow, spacing = .08.em, modifier = Modifier.weight(1f), lines = 1)
                CloseScrew(close, tag = "face-skin-close")
            }
            Note("Each face keeps its own sounds: set one up in Edit, and switching faces switches the setup.", modifier = Modifier.padding(bottom = 8.dp), color = C.Cream)
            for ((id, name) in FaceState.SKINS) {
                val custom = !state.project.face.maps[id].isNullOrEmpty()
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Btn(name + if (custom) "  (your sounds)" else "", { f.pickSkin(id); close() }, on = f.skin == id, onColor = C.Yellow, small = true, tag = "face-skin-${id.ifEmpty { "classic" }}", modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
