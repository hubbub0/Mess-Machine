package com.tideclock.messmachine.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.CoroutineScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Kids
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * MM-P67 (Kids mode, Tyler's go Dec 13): the whole app becomes one screen. Eight big creature pads from three jars, a
 * stoplight for Play and Stop, one red key that records four bars, three speeds, eight keys that cannot hit a wrong
 * note, and Oops. MM-P69: a microphone creature records a voice while held; it stays on this phone.
 * To leave: hold the X in the corner for three seconds, then a grown-up answers a sum.
 * Dec 18 (Tyler: "This style stays though. Exactly the style of design. It's perfect"), the same board with:
 *  - MM-P123: the Music jar's basses drawn big and chunky, its pads airy and cloudy, leads with a horn, bells as bells.
 *  - MM-P124: drag a Music creature (or a ghost that recorded something) down onto the keys and they play it.
 *  - MM-P125: the ghosts take Repeat's place: tap one and it listens for up to 5 seconds.
 *  - MM-P126: the FX jar; MM-P127: the FAQ guy opens the four songs; MM-P128: the keys' head opens the creature.
 * Dec 22 (Tyler: "that FX button still needs to be like live on the screen, but like grayed out. And it can say like,
 * level 2 or level 3"): the four songs are eight levels, and the ghosts key, the FX jar and the chord key stay on the
 * board while locked, greyed with a padlock and the level that opens them. The Drums jar tapped again shows the kid's
 * own drums and the drum maker (level 4).
 */

private val KID_COLORS = listOf(
    Color(0xFFFF6FB5), Color(0xFF4FD8C4), Color(0xFFB6F04A), Color(0xFFFFD447),
    Color(0xFFFF8A3D), Color(0xFFB98CFF), Color(0xFF6FB7FF), Color(0xFFFF5A5A),
)
private val KID_INK = Color(0xFF1A1414)

/** How a creature is drawn: "face" (Drums and Silly), "music" (MM-P123), "ghost" (MM-P125, i is the ghost), "fx", "mine" (a kid's own drum). */
internal class KidLook(val kind: String, val i: Int) {
    val color: Color get() = when (kind) { "ghost" -> KID_COLORS[(i + 2) % 8]; else -> KID_COLORS[i % 8] }
}

/** The look of whatever sits on a pad: a Music creature, a ghost, or a plain face. */
internal fun kidLookOf(state: AppState, pad: Int): KidLook = when {
    pad in 0 until 8 && state.project.kit[pad] == Kids.MUSIC[pad].key -> KidLook("music", pad)
    Kids.isGhost(pad) -> KidLook("ghost", pad - Kids.GHOST0)
    Kids.isMine(pad) -> KidLook("mine", pad - Kids.MINE0)
    else -> KidLook("face", pad % 16)
}

/** Draw a look: the creature as the board shows it. */
internal fun DrawScope.drawKidLook(look: KidLook, squish: Boolean, filled: Boolean = true) {
    when (look.kind) {
        "music" -> musicFace(Kids.MUSIC[look.i].look, look.i, squish, look.color)
        "ghost" -> ghostFace(filled, false, squish, look.color)
        "fx" -> fxFace(Kids.FX[look.i].first, squish, look.color)
        "mine" -> drumTip(Kids.tipFor(look.i).first, true, squish)
        else -> creatureFace(look.i, squish)
    }
}

/** MM-P124: the creature being dragged, where it floats, and whether it may land on the keys. */
private class KidDrag {
    var look by mutableStateOf<KidLook?>(null)
    var pad by mutableIntStateOf(-1)
    var over by mutableStateOf(false)
    val pos = Animatable(Offset.Zero, Offset.VectorConverter)
    val shake = Animatable(0f)
}

@Composable
fun KidsScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val kp = state.kidsPlus
    var exiting by remember { mutableStateOf(false) }
    var rootRect by remember { mutableStateOf(Rect.Zero) }
    var pianoRect by remember { mutableStateOf(Rect.Zero) }
    val drag = remember { KidDrag() }
    val scope = rememberCoroutineScope()
    val dropper = KidDropper(state, drag, scope, { rootRect }, { pianoRect })
    Box(Modifier.fillMaxSize().onGloballyPositioned { rootRect = it.boundsInRoot() }.tagged("kids")) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // jars and speeds, the FAQ guy (the songs) and the grown-up X in the corner
            Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                for ((j, jar) in Kids.JARS.withIndex()) {
                    val mine = j == 1 && kp.onMine
                    KidJar(if (mine) "Mine" else jar.first, j, kp.view == j && !kp.creatureOpen, Modifier.weight(1f).fillMaxHeight(), glow = j == 1 && "drums" in kp.fresh, mine = mine) { kp.jarTap(j) }
                }
                // Dec 22: the FX jar is always there; until level 5 it is greyed with a padlock and its level
                if (kp.fxOpen) KidJar("FX", Kids.VIEW_FX, kp.view == Kids.VIEW_FX && !kp.creatureOpen, Modifier.weight(1f).fillMaxHeight(), glow = "fx" in kp.fresh, tag = "kids-jar-fx") {
                    kp.view = Kids.VIEW_FX; kp.creatureOpen = false; kp.touched("fx")
                } else KidJar("FX", Kids.VIEW_FX, false, Modifier.weight(1f).fillMaxHeight(), tag = "kids-lock-fx", locked = Kids.levelOf("fx")) { kp.lockedTap("fx") }
                val bpm = state.project.bpm
                for ((i, sp) in Kids.SPEEDS.withIndex()) KidSpeed(sp.first, i, Kids.SPEEDS.minByOrNull { kotlin.math.abs(it.second - bpm) } == sp, Modifier.weight(.66f).fillMaxHeight()) { state.kidsSpeed(i) }
                // MM-P127: the FAQ guy opens the songs (the start screen with his face)
                // Dec 22: with the level the kid is on, so the game is never far away
                Box(Modifier.size(40.dp).clickable { kp.openMap() }.tagged("kids-map")) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).background(C.Ink), contentAlignment = Alignment.Center) { FaqGuy("kids-map", size = 34.dp) }
                    Box(Modifier.align(Alignment.BottomEnd).size(18.dp).clip(RoundedCornerShape(9.dp)).background(if (kp.level > Kids.LEVELS) C.Lime else C.Yellow)
                        .border(1.5.dp, C.Ink, RoundedCornerShape(9.dp)).tagged("kids-level-badge"), contentAlignment = Alignment.Center) {
                        T("${kp.level.coerceAtMost(Kids.LEVELS)}", size = 11.sp, color = C.Ink, family = Stencil, lines = 1)
                    }
                }
                ExitX(Modifier.size(48.dp)) { exiting = true }
            }
            // the pad area: eight creatures, the FX jar, the ghosts, or one synth creature (MM-P128)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    kp.creatureOpen -> KidsCreature(state)
                    kp.view == Kids.VIEW_FX -> FxGrid(state)
                    kp.onMine -> MinePage(state, dropper)
                    else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (r in 0 until 2) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (c in 0 until 4) {
                                val i = r * 4 + c
                                if (kp.view == Kids.VIEW_GHOSTS) GhostCell(state, i, dropper, Modifier.weight(1f).fillMaxHeight())
                                else KidPad(state, i, dropper, Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    }
                }
            }
            // play, record, the ghosts (MM-P125, in Repeat's place), oops, the voice
            Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stoplight(state.playing, Modifier.weight(1f).fillMaxHeight()) { state.kidsPlayStop() }
                BigKey("Record", Color(0xFFE53935), state.kidsRecEnd > 0L, "kids-rec", Modifier.weight(1f).fillMaxHeight()) { state.kidsRecord() }
                if (kp.ghostsOpen) GhostKey(kp.view == Kids.VIEW_GHOSTS && !kp.creatureOpen, "ghosts" in kp.fresh || "long" in kp.fresh, (kp.ghostMs() / 1000L).toInt(), 0, Modifier.weight(1f).fillMaxHeight()) {
                    kp.touched("ghosts"); kp.touched("long")
                    if (kp.view == Kids.VIEW_GHOSTS && !kp.creatureOpen) state.kidsJar(kp.lastJar)
                    else { kp.view = Kids.VIEW_GHOSTS; kp.creatureOpen = false }
                } else GhostKey(false, false, 0, Kids.levelOf("ghosts"), Modifier.weight(1f).fillMaxHeight()) { kp.lockedTap("ghosts") }
                BigKey("Oops", Color(0xFFFFD447), false, "kids-oops", Modifier.weight(1f).fillMaxHeight()) { state.undo() }
                VoicePad(state, Modifier.weight(1f).fillMaxHeight())
            }
            // the Padiano: eight keys of a scale with no wrong notes, or (MM-P103) four big chord keys with faces. MM-P124:
            // its head shows the creature it plays; drop a Music creature or a ghost on the keys to change it
            Row(Modifier.fillMaxWidth().height(110.dp).onGloballyPositioned { pianoRect = it.boundsInRoot() }
                .then(if (drag.look != null) Modifier.border(3.dp, if (drag.over) C.Lime else C.Cream.copy(alpha = .5f), RoundedCornerShape(12.dp)) else Modifier)
                .tagged("kids-piano"), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.width(52.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PianoHead(state, Modifier.weight(1f).fillMaxWidth())
                    if (kp.chordsOpen) ChordSwitch(state.kidsChords, "chords" in kp.fresh, 0, Modifier.weight(1f).fillMaxWidth()) { kp.touched("chords"); state.kidsChordsSwitch() }
                    else ChordSwitch(false, false, Kids.levelOf("chords"), Modifier.weight(1f).fillMaxWidth()) { kp.lockedTap("chords") }
                }
                if (state.kidsChords && kp.chordsOpen) for (i in Kids.CHORDS.indices) KidChord(state, i, Modifier.weight(1f).fillMaxHeight())
                else for (i in 0 until 8) KidKey(state, i, Modifier.weight(1f).fillMaxHeight())
            }
        }
        // MM-P124: the creature under the finger
        val dl = drag.look
        if (dl != null) {
            val dens = LocalDensity.current
            val half = with(dens) { 38.dp.toPx() }
            Box(Modifier.offset { val p = drag.pos.value - rootRect.topLeft; IntOffset((p.x - half + drag.shake.value).toInt(), (p.y - half).toInt()) }.size(76.dp)
                .clip(RoundedCornerShape(18.dp)).background(dl.color).border(4.dp, if (drag.over && dropper.canDrop(drag.pad)) C.Lime else if (drag.over) Color(0xFFE53935) else C.Cream, RoundedCornerShape(18.dp))
                .tagged("kids-dragging")) {
                Canvas(Modifier.fillMaxSize().padding(8.dp)) { drawKidLook(dl, true) }
            }
        }
        if (state.toast != null) T(state.toast ?: "", size = 18.sp, color = C.Cream, modifier = Modifier.align(Alignment.TopCenter).padding(top = 84.dp, start = 12.dp, end = 12.dp)
            .background(C.Ink, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp).tagged("kids-toast"))
        // MM-P103: the kids' lesson draws on top here (Kids mode replaces the whole app, so App's overlay is not drawn)
        TutorOverlay(state)
        // MM-P127: the start screen and a song's sticker
        if (kp.mapOpen && state.tut == null) KidsMap(state)
        if (kp.yay > 0 && state.tut == null) KidsYay(state)
        if (exiting) GrownUps(state) { exiting = false }
    }
    // the first time Kids mode shows, the start screen (the four songs) opens by itself
    LaunchedEffect(Unit) { if (!UiFlags.testing && !kp.mapSeen) kp.openMap() }
}

/** MM-P124: what a drag does when it lets go: on the keys it sets the Padiano or wiggles back, anywhere else it flies home. */
private class KidDropper(val state: AppState, val drag: KidDrag, val scope: CoroutineScope, val root: () -> Rect, val piano: () -> Rect) {
    fun canDrop(pad: Int): Boolean = state.kidsPlus.canPiano(pad)
    fun start(look: KidLook, pad: Int, at: Offset) {
        drag.look = look; drag.pad = pad; drag.over = false
        scope.launch { drag.shake.snapTo(0f); drag.pos.snapTo(at) }
    }
    fun move(at: Offset) {
        drag.over = piano().contains(at)
        scope.launch { drag.pos.snapTo(at) }
    }
    fun drop(home: Offset) {
        val pad = drag.pad
        val onKeys = drag.over
        scope.launch {
            if (onKeys && canDrop(pad)) {
                state.kidsPlus.setPiano(pad)
                drag.pos.animateTo(piano().let { Offset(it.left + 26f, it.center.y) }, tween(if (UiFlags.testing) 1 else 160))
            } else {
                if (onKeys) for (k in 0 until 3) { drag.shake.animateTo(18f, tween(if (UiFlags.testing) 1 else 50)); drag.shake.animateTo(-18f, tween(if (UiFlags.testing) 1 else 50)) }
                drag.shake.snapTo(0f)
                drag.pos.animateTo(home, tween(if (UiFlags.testing) 1 else 220))
            }
            drag.look = null; drag.pad = -1; drag.over = false
        }
    }
}

/**
 * The finger on a creature: down plays, up lets go. Past a short slide it becomes a drag (MM-P124): the sound stops,
 * the creature follows the finger, and letting go over the keys puts it on the Padiano.
 */
private fun Modifier.kidTouch(key: Any, dropper: KidDropper, look: () -> KidLook, pad: () -> Int, bounds: () -> Rect,
                              onDown: () -> Unit, onUp: () -> Unit, onCancel: () -> Unit, setDown: (Boolean) -> Unit): Modifier =
    this.pointerInput(key) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false)
            d.consume()
            setDown(true); onDown()
            val slop = 30.dp.toPx()
            var dragging = false
            var last = d.position
            while (true) {
                val ev = awaitPointerEvent()
                val c = ev.changes.firstOrNull { it.id == d.id } ?: break
                if (!c.pressed) break
                last = c.position
                if (!dragging && (c.position - d.position).getDistance() > slop) {
                    dragging = true
                    setDown(false); onCancel()
                    dropper.start(look(), pad(), bounds().topLeft + c.position)
                }
                if (dragging) { dropper.move(bounds().topLeft + c.position); c.consume() }
            }
            if (dragging) { dropper.move(bounds().topLeft + last); dropper.drop(bounds().center) } else { setDown(false); onUp() }
        }
    }

/** A pad: a creature face that squishes while held. Plays on touch, lets go on lift; slide it to drag it (MM-P124). */
@Composable
private fun KidPad(state: AppState, i: Int, dropper: KidDropper, modifier: Modifier) {
    var down by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val view = state.kidsPlus.view
    val pad = view * 16 + i
    val look = kidLookOf(state, pad)
    val col = look.color
    // MM-P168: the kids' pads pulse when they sound too (PadLook.kt)
    Box(modifier.padPulse(state, pad, 18.dp).clip(RoundedCornerShape(18.dp)).background(col.copy(alpha = if (down) 1f else if (look.kind == "music" && Kids.MUSIC[i].look == "pad") .62f else .82f))
        .border(if (down) 5.dp else 3.dp, if (down) C.Cream else C.Ink, RoundedCornerShape(18.dp))
        .onGloballyPositioned { bounds = it.boundsInRoot() }
        .kidTouch(i to view, dropper, { look }, { pad }, { bounds },
            onDown = { state.kidsPadDown(i) }, onUp = { state.kidsPadUp(i) }, onCancel = { state.cancelPadHit(i); state.kidsPadUp(i) }, setDown = { down = it })
        .tagged("kids-pad-$i"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) { drawKidLook(look, down) }
    }
}

/** Faces: eye count, eye size and mouth change from pad to pad, so each pad is a creature a kid can name. */
private fun DrawScope.creatureFace(i: Int, squish: Boolean) {
    val w = size.width; val h = size.height
    val s = minOf(w, h)
    val cx = w / 2f; val cy = h / 2f
    val eyes = listOf(2, 1, 3, 2, 2, 1, 3, 2)[i % 8]
    val er = s * listOf(.11f, .18f, .08f, .14f, .1f, .2f, .09f, .12f)[i % 8]
    val ey = cy - s * .12f
    val gap = s * .26f
    for (e in 0 until eyes) {
        val ex = cx + (e - (eyes - 1) / 2f) * gap
        drawCircle(Color.White, er * (if (squish) .8f else 1f), Offset(ex, ey))
        drawCircle(Color(0xFF1A1414), er * .45f, Offset(ex + er * .15f, ey + er * .1f))
    }
    val my = cy + s * .2f
    val mw = s * (if (squish) .42f else .32f)
    when (i % 4) {
        0 -> drawArc(Color(0xFF1A1414), 0f, 180f, true, Offset(cx - mw / 2, my - mw / 4), Size(mw, mw / 2))
        1 -> drawOval(Color(0xFF1A1414), Offset(cx - mw / 4, my - mw / 4), Size(mw / 2, if (squish) mw / 2 else mw / 3))
        2 -> { val p = Path().apply { moveTo(cx - mw / 2, my); quadraticTo(cx, my + mw * .45f, cx + mw / 2, my) }; drawPath(p, Color(0xFF1A1414), style = Stroke(s * .045f, cap = StrokeCap.Round)) }
        else -> { drawArc(Color(0xFF1A1414), 0f, 180f, true, Offset(cx - mw / 2, my - mw / 4), Size(mw, mw / 2)); drawRect(Color.White, Offset(cx - mw * .2f, my), Size(mw * .14f, mw * .12f)); drawRect(Color.White, Offset(cx + mw * .06f, my), Size(mw * .14f, mw * .12f)) }
    }
}

/** Two eyes (white, a dark pupil looking a little down and right), as every kids creature has them. */
private fun DrawScope.kidEyes(cx: Float, cy: Float, gap: Float, r: Float, n: Int = 2, lid: Float = 0f) {
    for (e in 0 until n) {
        val ex = cx + (e - (n - 1) / 2f) * gap
        drawCircle(Color.White, r, Offset(ex, cy))
        drawCircle(KID_INK, r * .45f, Offset(ex + r * .15f, cy + r * .12f))
        // a heavy lid for sleepy or airy creatures: the top of the eye in the creature's ink
        if (lid > 0f) drawArc(KID_INK, 180f, 180f, true, Offset(ex - r, cy - r), Size(r * 2, r * 2 * lid))
    }
}

/**
 * MM-P123 (Tyler: "make these guys big and chunky for the bass ones... for the pads make them feel airy and nebulous"):
 * the Music creatures in the board's own style. Basses are a low heavy block with a wide toothy jaw and stumpy legs;
 * pads float in a cloud with sleepy eyes; leads have one tall horn and sing; bells are bells with a clapper.
 */
private fun DrawScope.musicFace(look: String, i: Int, squish: Boolean, col: Color) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f; val cy = h / 2f
    when (look) {
        "bass" -> {
            val bw = w * (if (squish) .96f else .9f); val bh = h * (if (squish) .5f else .58f); val top = h - bh - h * .1f
            val body = androidx.compose.ui.graphics.lerp(col, KID_INK, .28f)
            // stumpy legs, then the block, then a thick ink outline
            drawRoundRect(KID_INK, Offset(cx - bw * .34f, h * .86f), Size(bw * .16f, h * .12f), CornerRadius(s * .04f))
            drawRoundRect(KID_INK, Offset(cx + bw * .18f, h * .86f), Size(bw * .16f, h * .12f), CornerRadius(s * .04f))
            drawRoundRect(body, Offset(cx - bw / 2, top), Size(bw, bh), CornerRadius(s * .14f))
            drawRoundRect(KID_INK, Offset(cx - bw / 2, top), Size(bw, bh), CornerRadius(s * .14f), style = Stroke(s * .06f))
            kidEyes(cx, top + bh * .26f, s * .24f, s * .075f)
            // the wide jaw with square teeth
            val jw = bw * .7f; val jy = top + bh * .5f; val jh = bh * (if (squish) .4f else .32f)
            drawRoundRect(KID_INK, Offset(cx - jw / 2, jy), Size(jw, jh), CornerRadius(s * .05f))
            val n = 5; val tw = jw / (n * 1.6f)
            for (t in 0 until n) drawRect(Color.White, Offset(cx - jw / 2 + jw * (t + .5f) / n - tw / 2, jy), Size(tw, jh * .32f))
            if (i % 2 == 1) for (t in 0 until n - 1) drawRect(Color.White, Offset(cx - jw / 2 + jw * (t + 1f) / n - tw / 2, jy + jh * .68f), Size(tw, jh * .32f))
        }
        "pad" -> {
            // a cloud of soft puffs round a small dreamy face, with motes floating off it
            val puff = Color.White.copy(alpha = .3f)
            for ((dx, dy, r) in listOf(Triple(-.28f, .05f, .2f), Triple(.28f, .05f, .2f), Triple(0f, -.12f, .26f), Triple(-.14f, .18f, .2f), Triple(.16f, .18f, .2f), Triple(0f, .08f, .24f)))
                drawCircle(puff, s * r * (if (squish) 1.12f else 1f), Offset(cx + s * dx, cy + s * dy))
            for ((k, m) in listOf(.12f to .1f, .82f to .16f, .9f to .7f, .08f to .78f).withIndex())
                drawCircle(Color.White.copy(alpha = .55f - k * .08f), s * .03f, Offset(w * m.first, h * m.second))
            kidEyes(cx, cy - s * .02f, s * .22f, s * .085f, lid = if (squish) .3f else .55f)
            drawOval(KID_INK, Offset(cx - s * .06f, cy + s * .14f), Size(s * .12f, s * (if (squish) .12f else .08f)))
        }
        "lead" -> {
            // one tall horn with a ball on top, and a mouth open singing
            val hx = cx + (if (i % 2 == 0) -s * .08f else s * .1f)
            val horn = Path().apply { moveTo(hx - s * .08f, cy - s * .2f); lineTo(hx, cy - s * .48f); lineTo(hx + s * .08f, cy - s * .2f); close() }
            drawPath(horn, KID_INK)
            drawCircle(Color.White, s * .05f, Offset(hx, cy - s * .48f))
            drawCircle(KID_INK, s * .05f, Offset(hx, cy - s * .48f), style = Stroke(s * .025f))
            kidEyes(cx, cy - s * .06f, s * .26f, s * .1f, n = if (i % 2 == 0) 2 else 3)
            val mh = s * (if (squish) .2f else .14f)
            drawOval(KID_INK, Offset(cx - s * .09f, cy + s * .14f), Size(s * .18f, mh))
            drawOval(Color(0xFFFF5A5A), Offset(cx - s * .05f, cy + s * .14f + mh * .5f), Size(s * .1f, mh * .4f))
        }
        else -> {
            // a bell: a dome flaring to a lip, a face on it and a clapper that swings when it is hit
            val top = cy - s * .42f; val lip = cy + s * .26f
            val bell = Path().apply {
                moveTo(cx - s * .1f, top)
                cubicTo(cx - s * .34f, top + s * .04f, cx - s * .28f, lip - s * .2f, cx - s * .42f, lip)
                lineTo(cx + s * .42f, lip)
                cubicTo(cx + s * .28f, lip - s * .2f, cx + s * .34f, top + s * .04f, cx + s * .1f, top)
                close()
            }
            drawPath(bell, androidx.compose.ui.graphics.lerp(col, Color.White, .35f))
            drawPath(bell, KID_INK, style = Stroke(s * .05f))
            drawRoundRect(KID_INK, Offset(cx - s * .05f, top - s * .06f), Size(s * .1f, s * .07f), CornerRadius(s * .03f))
            kidEyes(cx, cy - s * .06f, s * .22f, s * .08f)
            drawArc(KID_INK, 0f, 180f, true, Offset(cx - s * .1f, cy + s * .06f), Size(s * .2f, s * .12f))
            drawCircle(KID_INK, s * .07f, Offset(cx + (if (squish) s * .12f else 0f), lip + s * .1f))
        }
    }
}

/** MM-P125: a ghost. Empty it is a pale sheet with hollow eyes; listening, its mouth is wide; alive it has a creature's eyes. */
internal fun DrawScope.ghostFace(filled: Boolean, listening: Boolean, squish: Boolean, col: Color) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f
    val gw = s * .66f; val top = h * .1f; val bot = h * .9f
    val body = Path().apply {
        moveTo(cx - gw / 2, bot)
        lineTo(cx - gw / 2, top + gw / 2)
        arcTo(androidx.compose.ui.geometry.Rect(cx - gw / 2, top, cx + gw / 2, top + gw), 180f, 180f, false)
        lineTo(cx + gw / 2, bot)
        // the wavy hem: three scallops
        val n = 3; val sw = gw / n
        for (k in 0 until n) { val x0 = cx + gw / 2 - k * sw; quadraticTo(x0 - sw / 2, bot - s * (if (squish) .02f else .1f), x0 - sw, bot) }
        close()
    }
    val fill = if (filled) androidx.compose.ui.graphics.lerp(col, Color.White, .45f) else Color.White.copy(alpha = if (listening) .95f else .7f)
    drawPath(body, fill)
    drawPath(body, KID_INK, style = Stroke(s * .04f))
    val ey = top + gw * .5f
    if (filled) kidEyes(cx, ey, s * .2f, s * .075f)
    else for (e in listOf(-1f, 1f)) drawOval(KID_INK, Offset(cx + e * s * .1f - s * .05f, ey - s * .07f), Size(s * .1f, s * .14f))
    val my = ey + s * .16f
    if (listening) drawOval(KID_INK, Offset(cx - s * .08f, my - s * .02f), Size(s * .16f, s * .16f))
    else if (filled) drawArc(KID_INK, 0f, 180f, true, Offset(cx - s * .1f, my - s * .04f), Size(s * .2f, s * .12f))
    else drawOval(KID_INK, Offset(cx - s * .04f, my), Size(s * .08f, s * .08f))
}

/**
 * MM-P126: the FX creatures, each with the thing it does in its face: echo is three faces fading off, the robot a
 * square head with an antenna, underwater a face in bubbles, tape stop has two tape reels for eyes, wobble a wavy
 * outline, the giant a heavy brow and a huge jaw.
 */
internal fun DrawScope.fxFace(id: String, held: Boolean, col: Color) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f; val cy = h / 2f
    when (id) {
        "echo" -> {
            for (k in 2 downTo 0) {
                val x = cx - s * .16f + k * s * (if (held) .2f else .14f)
                val a = 1f - k * .36f
                drawCircle(KID_INK.copy(alpha = .9f * a), s * .2f, Offset(x, cy), style = Stroke(s * .03f))
                drawCircle(Color.White.copy(alpha = a), s * .06f, Offset(x - s * .07f, cy - s * .04f)); drawCircle(Color.White.copy(alpha = a), s * .06f, Offset(x + s * .07f, cy - s * .04f))
                drawCircle(KID_INK.copy(alpha = a), s * .028f, Offset(x - s * .06f, cy - s * .03f)); drawCircle(KID_INK.copy(alpha = a), s * .028f, Offset(x + s * .08f, cy - s * .03f))
                drawOval(KID_INK.copy(alpha = a), Offset(x - s * .05f, cy + s * .07f), Size(s * .1f, s * .06f))
            }
        }
        "ring" -> {
            val hw = s * .62f; val top = cy - s * .26f
            drawLine(KID_INK, Offset(cx, top), Offset(cx, top - s * .16f), s * .04f)
            drawCircle(if (held) Color(0xFFFF3B30) else Color.White, s * .055f, Offset(cx, top - s * .18f))
            drawRoundRect(androidx.compose.ui.graphics.lerp(col, Color(0xFF8E877D), .5f), Offset(cx - hw / 2, top), Size(hw, s * .56f), CornerRadius(s * .05f))
            drawRoundRect(KID_INK, Offset(cx - hw / 2, top), Size(hw, s * .56f), CornerRadius(s * .05f), style = Stroke(s * .045f))
            for (e in listOf(-1f, 1f)) {
                drawRect(Color.White, Offset(cx + e * s * .14f - s * .07f, top + s * .1f), Size(s * .14f, s * .12f))
                drawRect(KID_INK, Offset(cx + e * s * .14f - s * .03f, top + s * .13f), Size(s * .06f, s * .06f))
                drawCircle(KID_INK, s * .03f, Offset(cx + e * hw / 2, top + s * .3f))
            }
            val gy = top + s * .34f
            drawRect(KID_INK, Offset(cx - s * .16f, gy), Size(s * .32f, s * .12f))
            for (k in 1..4) drawLine(Color.White, Offset(cx - s * .16f + k * s * .064f, gy), Offset(cx - s * .16f + k * s * .064f, gy + s * .12f), s * .015f)
        }
        "water" -> {
            for (k in 0 until 3) {
                val y = h * (.2f + k * .3f)
                val p = Path().apply { moveTo(0f, y); var x = 0f; while (x < w) { quadraticTo(x + w * .06f, y - s * .04f, x + w * .12f, y); quadraticTo(x + w * .18f, y + s * .04f, x + w * .24f, y); x += w * .24f } }
                drawPath(p, Color.White.copy(alpha = .4f), style = Stroke(s * .02f))
            }
            for ((bx, by, br) in listOf(Triple(.78f, .2f, .05f), Triple(.86f, .38f, .03f), Triple(.18f, .3f, .04f)))
                drawCircle(Color.White, s * br * (if (held) 1.4f else 1f), Offset(w * bx, h * by), style = Stroke(s * .02f))
            // goggles: two big round eyes with a strap
            drawLine(KID_INK, Offset(cx - s * .34f, cy - s * .04f), Offset(cx + s * .34f, cy - s * .04f), s * .04f)
            for (e in listOf(-1f, 1f)) {
                drawCircle(Color.White, s * .13f, Offset(cx + e * s * .14f, cy - s * .04f))
                drawCircle(KID_INK, s * .13f, Offset(cx + e * s * .14f, cy - s * .04f), style = Stroke(s * .035f))
                drawCircle(KID_INK, s * .05f, Offset(cx + e * s * .14f, cy - s * .02f))
            }
            drawOval(KID_INK, Offset(cx - s * .05f, cy + s * .16f), Size(s * .1f, s * .1f))
        }
        "tape" -> {
            // two tape reels for eyes, the tape sagging between them as the mouth
            for (e in listOf(-1f, 1f)) {
                val c = Offset(cx + e * s * .18f, cy - s * .08f)
                drawCircle(Color.White, s * .14f, c)
                drawCircle(KID_INK, s * .14f, c, style = Stroke(s * .03f))
                drawCircle(KID_INK, s * .04f, c)
                for (k in 0 until 3) {
                    val a = (k * 120f + (if (held) 40f else 0f)) * (kotlin.math.PI.toFloat() / 180f)
                    drawLine(KID_INK, c, Offset(c.x + kotlin.math.cos(a) * s * .11f, c.y + kotlin.math.sin(a) * s * .11f), s * .025f)
                }
            }
            val sag = if (held) s * .3f else s * .16f
            val p = Path().apply { moveTo(cx - s * .18f, cy + s * .06f); quadraticTo(cx, cy + s * .06f + sag, cx + s * .18f, cy + s * .06f) }
            drawPath(p, Color(0xFF4A2A1A), style = Stroke(s * .06f, cap = StrokeCap.Round))
        }
        "gate" -> {
            // a wavy outline round the face: the sound chopping on and off
            val n = 10; val r0 = s * .38f
            val p = Path()
            for (k in 0..72) {
                val a = k / 72f * 2f * kotlin.math.PI.toFloat()
                val r = r0 + s * (if (held) .05f else .03f) * kotlin.math.sin(a * n)
                val pt = Offset(cx + kotlin.math.cos(a) * r, cy + kotlin.math.sin(a) * r)
                if (k == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
            }
            p.close()
            drawPath(p, KID_INK, style = Stroke(s * .035f))
            kidEyes(cx, cy - s * .08f, s * .22f, s * .08f)
            val z = Path().apply { moveTo(cx - s * .16f, cy + s * .14f); for (k in 1..6) lineTo(cx - s * .16f + k * s * .053f, cy + s * (if (k % 2 == 1) .2f else .14f)) }
            drawPath(z, KID_INK, style = Stroke(s * .03f, cap = StrokeCap.Round))
        }
        else -> {
            // the giant: a heavy brow, small deep eyes, a huge jaw, filling the whole tile
            drawRoundRect(KID_INK, Offset(cx - s * .4f, cy - s * .3f), Size(s * .8f, s * .1f), CornerRadius(s * .04f))
            kidEyes(cx, cy - s * .12f, s * .3f, s * .07f)
            val jw = s * (if (held) .8f else .7f); val jy = cy + s * .02f
            drawRoundRect(KID_INK, Offset(cx - jw / 2, jy), Size(jw, s * .34f), CornerRadius(s * .06f))
            for (t in 0 until 4) {
                val tx = cx - jw / 2 + jw * (t + .5f) / 4
                drawPath(Path().apply { moveTo(tx - s * .05f, jy); lineTo(tx, jy + s * .1f); lineTo(tx + s * .05f, jy); close() }, Color.White)
                drawPath(Path().apply { moveTo(tx - s * .05f, jy + s * .34f); lineTo(tx, jy + s * .24f); lineTo(tx + s * .05f, jy + s * .34f); close() }, Color.White)
            }
        }
    }
}

@Composable
private fun KidJar(name: String, j: Int, on: Boolean, modifier: Modifier, glow: Boolean = false, tag: String = "kids-jar-$j", locked: Int = 0, mine: Boolean = false, onTap: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(if (on) C.Card else C.Ink).border(if (on) 4.dp else 2.dp, if (on) C.Lime else C.Dim, RoundedCornerShape(12.dp))
        .freshGlow(glow, 12.dp).clickable { onTap() }.tagged(tag).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).aspectRatio(.8f)) { jarPicture(j, locked > 0, mine) }
        // Fix list D9: the level that opens it in the map's round number badge (the jar is too narrow for "LEVEL 5")
        if (locked > 0) LevelBadge(locked, 17.dp, tag = "kids-lock-level-$locked")
        else T(name, size = 12.sp, color = if (on) C.Lime else C.Cream, lines = 1)
    }
}

/** A jar key's picture (the jar, what is in it, its lid), as the board draws it; the level card's NEW! tile draws the same. */
internal fun DrawScope.jarPicture(j: Int, locked: Boolean, mine: Boolean) {
    val w = size.width; val h = size.height
    drawRoundRect(Hw.Glass.copy(alpha = if (locked) Hw.Glass.alpha * .35f else Hw.Glass.alpha), Offset(w * .1f, h * .18f), Size(w * .8f, h * .82f), CornerRadius(w * .18f))
    if (locked) {
        // Dec 22: locked, greyed: a padlock in the jar (its level is the badge under it)
        padlock(C.Dim)
    } else if (mine) {
        // Dec 22: the kid's own drums: a box and a pot in the jar
        drumTip("kick", false, false)
    } else if (j == Kids.VIEW_FX) {
        // MM-P126: the FX jar holds a little storm: a lightning bolt and sparks instead of creatures
        val bolt = Path().apply { moveTo(w * .56f, h * .3f); lineTo(w * .36f, h * .62f); lineTo(w * .5f, h * .62f); lineTo(w * .42f, h * .92f); lineTo(w * .68f, h * .54f); lineTo(w * .53f, h * .54f); close() }
        drawPath(bolt, C.Yellow)
        for ((k, sp) in listOf(.24f to .4f, .76f to .34f, .74f to .82f).withIndex()) drawCircle(KID_COLORS[(k * 3 + 1) % 8], w * .06f, Offset(w * sp.first, h * sp.second))
    } else for (b in 0 until 3) drawCircle(KID_COLORS[(j * 3 + b) % 8], w * .14f, Offset(w * (.32f + .18f * b), h * (.78f - .14f * (b % 2))))
    drawRoundRect(if (locked) C.Dim else Hw.Brass, Offset(w * .16f, h * .04f), Size(w * .68f, h * .14f), CornerRadius(4f))
}

/** The ghosts key's colour (its ghost and its plate). */
internal val GHOST_KEY = Color(0xFFB98CFF)

/**
 * Fix list D14: what a level opens, drawn exactly as its key on the board (for the level card's NEW! tile): the key's
 * own plate colour and picture, so a kid can match the prize to where to tap next. "long" is the ghosts key with 5s.
 */
@Composable
internal fun BoardKeyPicture(f: String, modifier: Modifier) {
    val back = when (f) { "ghosts", "long" -> GHOST_KEY; "chords", "drums", "fx" -> C.Card; else -> C.Ink }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(back), contentAlignment = Alignment.Center) {
        when (f) {
            "ghosts", "long" -> Canvas(Modifier.fillMaxSize().padding(10.dp)) { ghostFace(false, false, false, GHOST_KEY) }
            "chords" -> Canvas(Modifier.fillMaxSize().padding(10.dp)) { chordPicture(true) }
            "drums" -> Canvas(Modifier.fillMaxHeight().aspectRatio(.8f).padding(8.dp)) { jarPicture(1, false, true) }
            "fx" -> Canvas(Modifier.fillMaxHeight().aspectRatio(.8f).padding(8.dp)) { jarPicture(Kids.VIEW_FX, false, false) }
            else -> Canvas(Modifier.fillMaxSize().padding(10.dp)) { drawKidLook(KidLook("music", 4), false) }
        }
        if (f == "long") T("5s", size = 13.sp, color = C.Cream, family = Stencil, lines = 1,
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(C.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp))
    }
}

/** Snail, bunny, cheetah: one, two or three speed lines behind a dot. */
@Composable
private fun KidSpeed(name: String, i: Int, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(if (on) C.Card else C.Ink).border(if (on) 4.dp else 2.dp, if (on) C.Yellow else C.Dim, RoundedCornerShape(12.dp))
        .clickable { onTap() }.tagged("kids-speed-$name").padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val w = size.width; val h = size.height
            drawCircle(C.Yellow, h * .22f, Offset(w * .72f, h / 2))
            for (k in 0..i) drawLine(C.Yellow, Offset(w * .15f, h * (.3f + .2f * k)), Offset(w * .48f, h * (.3f + .2f * k)), strokeWidth = h * .08f, cap = StrokeCap.Round)
        }
        // MM-P110 (Dec 16): pictures only; the words were cut off on a phone (the FAQ still names them)
    }
}

@Composable
private fun Stoplight(playing: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF26221E)).border(3.dp, C.Ink, RoundedCornerShape(16.dp))
        .clickable { onTap() }.tagged("kids-play"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val r = minOf(size.width / 2.4f, size.height / 4.6f)
            val cx = size.width / 2
            drawCircle(if (playing) Color(0xFFFF3B30) else Color(0xFF4A1A18), r, Offset(cx, size.height * .27f))
            drawCircle(if (!playing) Color(0xFF34E06A) else Color(0xFF143A20), r, Offset(cx, size.height * .73f))
        }
    }
}

/** A big key with a picture a kid can read (a red dot to record, a curled arrow for Oops) and a small word under it. */
@Composable
private fun BigKey(word: String, col: Color, lit: Boolean, tag: String, modifier: Modifier, onTap: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (lit) col else col.copy(alpha = .55f))
        .border(if (lit) 5.dp else 3.dp, if (lit) C.Cream else C.Ink, RoundedCornerShape(16.dp)).clickable { onTap() }.tagged(tag).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val s = minOf(size.width, size.height); val c = Offset(size.width / 2, size.height / 2)
            if (word == "Record") {
                drawCircle(Color(0xFF1A1414), s * .42f, c)
                drawCircle(if (lit) Color(0xFFFF3B30) else Color(0xFFB71C1C), s * .34f, c)
            } else {
                drawArc(Color(0xFF1A1414), 200f, 250f, false, Offset(c.x - s * .32f, c.y - s * .32f), Size(s * .64f, s * .64f), style = Stroke(s * .11f, cap = StrokeCap.Round))
                val tip = Offset(c.x - s * .30f, c.y - s * .12f)
                drawPath(Path().apply { moveTo(tip.x - s * .16f, tip.y - s * .06f); lineTo(tip.x + s * .12f, tip.y - s * .12f); lineTo(tip.x - s * .02f, tip.y + s * .16f); close() }, Color(0xFF1A1414))
            }
        }
        T(word.uppercase(), size = 12.sp, color = C.Ink, family = Stencil, lines = 1)
    }
}

/** MM-P69: the microphone creature. Hold it to record your voice (a few seconds), tap it to hear it. */
@Composable
private fun VoicePad(state: AppState, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val rec = state.kidsVoiceRecording
    val has = state.project.kit.getOrNull(Kids.VOICE_PAD).orEmpty().isNotEmpty()
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(if (rec) Color(0xFFE53935) else Color(0xFF6FB7FF))
        .border(if (rec) 5.dp else 3.dp, if (rec) C.Cream else C.Ink, RoundedCornerShape(16.dp))
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                var held = false
                val job: Job = scope.launch { delay(350); held = true; state.kidsVoiceHold() }
                waitForUpOrCancellation()
                job.cancel()
                if (held) state.kidsVoiceLetGo() else state.kidsVoiceTap()
            }
        }.tagged("kids-voice"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            val w = size.width; val h = size.height; val s = minOf(w, h)
            // a microphone with eyes
            drawRoundRect(Color(0xFF1A1414), Offset(w / 2 - s * .18f, h * .08f), Size(s * .36f, h * .55f), CornerRadius(s * .18f))
            drawCircle(Color.White, s * .07f, Offset(w / 2 - s * .07f, h * .28f)); drawCircle(Color.White, s * .07f, Offset(w / 2 + s * .07f, h * .28f))
            drawLine(Color(0xFF1A1414), Offset(w / 2, h * .63f), Offset(w / 2, h * .85f), strokeWidth = s * .06f)
            drawLine(Color(0xFF1A1414), Offset(w / 2 - s * .18f, h * .88f), Offset(w / 2 + s * .18f, h * .88f), strokeWidth = s * .06f, cap = StrokeCap.Round)
            if (has && !rec) drawCircle(C.Lime, s * .07f, Offset(w * .88f, h * .14f))
        }
    }
}

/** The Padiano: eight tall keys, a rainbow left to right, low to high. */
@Composable
private fun KidKey(state: AppState, i: Int, modifier: Modifier) {
    var down by remember { mutableStateOf(false) }
    val col = KID_COLORS[i % KID_COLORS.size]
    Box(modifier.clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)).background(if (down) col else col.copy(alpha = .7f))
        .border(if (down) 4.dp else 2.dp, if (down) C.Cream else C.Ink, RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
        .pointerInput(i) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                down = true; state.kidsKeyDown(i)
                waitForUpOrCancellation()
                down = false; state.kidsKeyUp(i)
            }
        }.tagged("kids-key-$i"))
}

/** MM-P103, MM-P110: a chord drawn as music, three note heads stacked on one stem (dots read as the stoplight). */
@Composable
private fun ChordSwitch(on: Boolean, glow: Boolean, locked: Int, modifier: Modifier, onTap: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(if (on) C.Card else C.Ink).border(if (on) 4.dp else 2.dp, if (on) C.Lime else C.Dim, RoundedCornerShape(12.dp))
        .freshGlow(glow, 12.dp).clickable { onTap() }.tagged(if (locked > 0) "kids-lock-chords" else "kids-chords"), contentAlignment = Alignment.Center) {
        // Dec 22: locked, the chord shows faint with a padlock and its level
        if (locked > 0) {
            Canvas(Modifier.fillMaxSize().padding(10.dp).graphicsLayer { alpha = .3f }) { chordPicture(false) }
            Canvas(Modifier.size(26.dp).align(Alignment.TopCenter).padding(top = 2.dp)) { padlock(C.Cream) }
            LevelBadge(locked, 20.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp), tag = "kids-lock-level-$locked")
        } else Canvas(Modifier.fillMaxSize().padding(8.dp)) { chordPicture(on) }
    }
}

/** Three note heads stacked on one stem: lit in the creature colours when the chord key is on. */
internal fun DrawScope.chordPicture(on: Boolean) {
    val w = size.width; val h = size.height
    val rx = w * .26f; val ry = h * .07f
    val stemX = w * .5f + rx * .85f
    drawLine(if (on) C.Cream else C.Dim, Offset(stemX, h * .1f), Offset(stemX, h * .78f), strokeWidth = w * .07f, cap = StrokeCap.Round)
    for (k in 0 until 3) {
        val c = Offset(w * .5f + (if (k == 1) -rx * .5f else 0f), h * (.78f - .2f * k))
        drawOval(if (on) KID_COLORS[k * 2] else C.Dim, Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2))
        drawOval(C.Ink, Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2), style = Stroke(w * .04f))
    }
}

/** MM-P103: a chord key with a creature face. Its three notes play while it is held. */
@Composable
private fun KidChord(state: AppState, i: Int, modifier: Modifier) {
    var down by remember { mutableStateOf(false) }
    val col = KID_COLORS[(i * 2 + 1) % KID_COLORS.size]
    Column(modifier.clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)).background(if (down) col else col.copy(alpha = .75f))
        .border(if (down) 4.dp else 2.dp, if (down) C.Cream else C.Ink, RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
        .pointerInput(i) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                down = true; state.kidsChordDown(i)
                waitForUpOrCancellation()
                down = false; state.kidsChordUp(i)
            }
        }.tagged("kids-chord-$i").padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) { creatureFace(listOf(0, 3, 4, 6)[i % 4], down) }
        T(Kids.CHORDS[i].first, size = 14.sp, color = C.Ink, family = Stencil, lines = 1)
    }
}

/** A soft lime ring that breathes round something a song just opened, until the kid first touches it. */
internal fun Modifier.freshGlow(on: Boolean, corner: androidx.compose.ui.unit.Dp): Modifier = if (!on) this else this.composed {
    val pulse by rememberInfiniteTransition(label = "fresh").animateFloat(0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "freshp")
    this.border((3f + pulse * 3f).dp, C.Lime.copy(alpha = .55f + pulse * .45f), RoundedCornerShape(corner))
}

/** MM-P125: the ghosts key, in Repeat's old place: a ghost, lit while the ghosts show. */
@Composable
private fun GhostKey(lit: Boolean, glow: Boolean, secs: Int, locked: Int, modifier: Modifier, onTap: () -> Unit) {
    val col = GHOST_KEY
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(if (locked > 0) C.Ink else if (lit) col else col.copy(alpha = .55f))
        .border(if (lit) 5.dp else 3.dp, if (lit) C.Cream else if (locked > 0) C.Dim else C.Ink, RoundedCornerShape(16.dp)).freshGlow(glow, 16.dp).clickable { onTap() }
        .tagged(if (locked > 0) "kids-lock-ghosts" else "kids-ghosts")) {
        Column(Modifier.fillMaxSize().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.weight(1f).fillMaxWidth().graphicsLayer { alpha = if (locked > 0) .3f else 1f }) { ghostFace(false, false, false, col) }
            // Dec 22: locked, the level that opens it; open, how long a ghost listens (1 s, then 5 s from level 6)
            // Fix list D9: the same round number badge as the FX jar, the chord key and the map's stops
            if (locked > 0) LevelBadge(locked, 20.dp, tag = "kids-lock-level-$locked")
            else T("GHOSTS", size = 12.sp, color = C.Ink, family = Stencil, lines = 1)
        }
        if (locked > 0) Canvas(Modifier.size(28.dp).align(Alignment.Center)) { padlock(C.Cream) }
        else if (secs > 0) T("${secs}s", size = 11.sp, color = C.Cream, family = Stencil, lines = 1,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 7.dp).background(C.Ink, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp).tagged("kids-ghost-secs"))
    }
}

/**
 * MM-P125: a ghost. Empty, a tap makes it listen (1 second, 5 from level 6; a ring counting down; a tap stops it sooner) and it
 * keeps only the sound. Alive, it is a creature: tap to play, slide it onto the keys (MM-P124), and its small red dot
 * listens again.
 */
@Composable
private fun GhostCell(state: AppState, i: Int, dropper: KidDropper, modifier: Modifier) {
    val kp = state.kidsPlus
    val pad = kp.ghostPad(i)
    val filled = state.project.kit[pad].isNotEmpty()
    val rec = kp.ghostRecording(i)
    var down by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var prog by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(rec) {
        prog = 0f
        if (!rec || UiFlags.testing) return@LaunchedEffect
        val t0 = state.nowMs()
        val span = kp.ghostListenMs().toFloat()
        while (prog < 1f) { prog = ((state.nowMs() - t0) / span).coerceIn(0f, 1f); delay(50) }
    }
    val look = KidLook("ghost", i)
    val bg = when { rec -> Color(0xFFE53935); filled -> look.color.copy(alpha = if (down) 1f else .82f); else -> C.Ink }
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(bg)
        .border(if (down || rec) 5.dp else 3.dp, if (down || rec) C.Cream else if (filled) C.Ink else C.Dim, RoundedCornerShape(18.dp))
        .onGloballyPositioned { bounds = it.boundsInRoot() }
        .then(if (filled && !rec) Modifier.kidTouch("g$i", dropper, { look }, { pad }, { bounds },
            onDown = { kp.ghostDown(i) }, onUp = { kp.ghostUp(i) }, onCancel = { state.cancelPadHit(pad % 16); kp.ghostUp(i) }, setDown = { down = it })
            else Modifier.clickable { kp.ghostRecord(i) })
        .tagged("kids-ghost-$i"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            ghostFace(filled && !rec, rec, down, look.color)
            if (rec) drawArc(C.Cream, -90f, 360f * (1f - prog), false, Offset(4f, 4f), Size(size.width - 8f, size.height - 8f), style = Stroke(6f, cap = StrokeCap.Round))
        }
        // a creature's red dot: listen again
        if (filled && !rec) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(30.dp).clip(RoundedCornerShape(15.dp)).background(C.Ink)
            .clickable { kp.ghostRecord(i) }.tagged("kids-ghost-redo-$i"), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(16.dp)) { drawCircle(Color(0xFFE53935), size.minDimension / 2) }
        }
    }
}

/** MM-P126: the FX jar, six creatures in two rows of three. Hold one and the whole song changes; let go and it comes back. */
@Composable
private fun FxGrid(state: AppState) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (r in 0 until 2) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (c in 0 until 3) FxCell(state, r * 3 + c, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun FxCell(state: AppState, i: Int, modifier: Modifier) {
    val kp = state.kidsPlus
    val id = Kids.FX[i].first
    val held = id in kp.fxHeld
    val col = KID_COLORS[(i * 3 + 2) % 8]
    // a held creature shivers, so a kid sees it is the one doing it
    val shiver by rememberInfiniteTransition(label = "fx$i").animateFloat(-1f, 1f, infiniteRepeatable(tween(90), RepeatMode.Reverse), label = "fxs$i")
    Box(modifier.graphicsLayer { translationX = if (held && !UiFlags.testing) shiver * 3.dp.toPx() else 0f }
        .clip(RoundedCornerShape(18.dp)).background(col.copy(alpha = if (held) 1f else .82f))
        .border(if (held) 5.dp else 3.dp, if (held) C.Cream else C.Ink, RoundedCornerShape(18.dp))
        .pointerInput(id) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                kp.fxDown(id)
                waitForUpOrCancellation()
                kp.fxUp(id)
            }
        }.tagged("kids-fx-$i"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) { fxFace(id, held, col) }
    }
}

/**
 * MM-P124: the keys' head, the creature the Padiano plays. MM-P128: once the fourth song is made, a tap on it opens that
 * creature full size (it glows to say so).
 */
@Composable
private fun PianoHead(state: AppState, modifier: Modifier) {
    val kp = state.kidsPlus
    val pad = kp.piano()
    val look = kidLookOf(state, pad)
    val body = kp.creaturesOpen && state.project.synth(state.project.kit.getOrNull(pad))?.let { hasBody(it.kind) } == true
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(look.color)
        .border(if (kp.creatureOpen) 4.dp else 2.dp, if (kp.creatureOpen) C.Cream else if (body) C.Lime else C.Ink, RoundedCornerShape(12.dp))
        .freshGlow("creature" in kp.fresh, 12.dp)
        .clickable { kp.switchCreature() }.tagged("kids-piano-head"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(4.dp)) { drawKidLook(look, false) }
    }
}

/** The X in the corner: held for three seconds it opens the grown-ups' sum. A ring fills while it is held. */
@Composable
private fun ExitX(modifier: Modifier, onOpen: () -> Unit) {
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    Box(modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false).consume()
            val job = scope.launch {
                fill.snapTo(0f)
                fill.animateTo(1f, tween(if (UiFlags.testing) 30 else 3000, easing = LinearEasing))
                onOpen()
            }
            waitForUpOrCancellation()
            if (fill.value < 1f) { job.cancel(); scope.launch { fill.snapTo(0f) } }
        }
    }.tagged("kids-exit"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension
            drawCircle(C.Ink, s / 2)
            drawArc(C.Lime, -90f, 360f * fill.value, false, Offset(3f, 3f), Size(s - 6f, s - 6f), style = Stroke(5.dp.toPx()))
            val a = s * .3f; val c = s / 2
            drawLine(C.Dim, Offset(c - a / 2, c - a / 2), Offset(c + a / 2, c + a / 2), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            drawLine(C.Dim, Offset(c + a / 2, c - a / 2), Offset(c - a / 2, c + a / 2), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

/** The grown-ups' sum, then Back to Mess Machine, Leave and clear, or Stay. */
@Composable
private fun BoxScope.GrownUps(state: AppState, onStay: () -> Unit) {
    var seed by remember { mutableStateOf(state.nowMs()) }
    val (a, b) = Kids.sum(seed)
    var typed by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .75f)).pointerInput(Unit) { detectTapGestures { } }.tagged("kids-grownups"), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 380.dp).padding(16.dp).background(C.Ink).border(3.dp, C.Yellow).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!ok) {
                T("GROWN-UPS", size = 12.sp, color = C.Yellow)
                T("What is $a + $b?", size = 24.sp, color = C.Cream, modifier = Modifier.tagged("kids-sum"))
                T(typed.ifEmpty { " " }, size = 28.sp, color = C.Lime, family = Mono, modifier = Modifier.tagged("kids-typed"))
                for (row in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "OK"))) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (k in row) Btn(k, {
                            when (k) {
                                "C" -> typed = ""
                                "OK" -> if (typed.toIntOrNull() == a + b) ok = true else { typed = ""; seed = state.nowMs() + 977 }
                                else -> if (typed.length < 2) typed += k
                            }
                        }, tag = if (k == "OK") "kids-sum-ok" else if (k == "C") "kids-sum-clear" else "kids-num-$k", modifier = Modifier.weight(1f))
                    }
                }
                Btn("Stay in Kids mode", { onStay() }, small = true, tag = "kids-stay", modifier = Modifier.fillMaxWidth())
            } else {
                T("GROWN-UPS", size = 12.sp, color = C.Yellow)
                Btn("Back to Mess Machine", { state.switchKids(false) }, on = true, onColor = C.Lime, tag = "kids-leave", modifier = Modifier.fillMaxWidth())
                Btn("Leave and clear Kids mode", { state.clearKids() }, tier = Tier.Danger, tag = "kids-leave-clear", modifier = Modifier.fillMaxWidth())
                // MM-P127: the four songs open Kids mode bit by bit; a grown-up can open it all at once
                if (!state.kidsPlus.allOpen) Btn("Open everything in Kids mode", { state.kidsPlus.openEverything(); onStay() }, tag = "kids-open-all", modifier = Modifier.fillMaxWidth())
                Btn("Stay in Kids mode", { onStay() }, small = true, tag = "kids-stay", modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/*
 * Dec 22, the make a drum set level (Tyler: "teach them to make like a bass noise, like, oh, tap on a box that's kind
 * of hollow and it'll make a kick drum noise... gently tap on something metal... a shaker sound with like keys... a
 * clap by clapping"): the Drums jar's second page. Seven of the kid's own drums and the drum maker, which listens
 * once for several noises and cuts them onto the seven pads (HitChop). While it listens it shows each noise to make,
 * one picture after another, big, with a short word under it.
 */
@Composable
private fun MinePage(state: AppState, dropper: KidDropper) {
    val kp = state.kidsPlus
    if (kp.drumRecording()) { DrumListening(state); return }
    Column(Modifier.fillMaxSize().tagged("kids-mine"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (r in 0 until 2) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (c in 0 until 4) {
                val i = r * 4 + c
                if (i < Kids.MINE) MineCell(state, i, dropper, Modifier.weight(1f).fillMaxHeight())
                else DrumMakerKey(state, false, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** One of the kid's own drums: the noise's picture with eyes. Empty, it shows faintly what to make, and a tap starts the drum maker. */
@Composable
private fun MineCell(state: AppState, i: Int, dropper: KidDropper, modifier: Modifier) {
    val kp = state.kidsPlus
    val pad = Kids.MINE0 + i
    val filled = state.project.kit[pad].isNotEmpty()
    var down by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val look = KidLook("mine", i)
    val col = KID_COLORS[(i + 5) % 8]
    // Fix list D8: the kid's own drums pulse when they sound, like every other pad (MM-P168)
    // Fix list D18: an empty drum shows clearly what to make (its picture at 60%, a dashed cream edge)
    Box(modifier.padPulse(state, pad, 18.dp).clip(RoundedCornerShape(18.dp)).background(if (filled) col.copy(alpha = if (down) 1f else .82f) else C.Ink)
        .then(if (filled) Modifier.border(if (down) 5.dp else 3.dp, if (down) C.Cream else C.Ink, RoundedCornerShape(18.dp)) else Modifier.drawBehind {
            val w = 3.dp.toPx()
            drawRoundRect(C.Cream.copy(alpha = .7f), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(18.dp.toPx()),
                style = Stroke(w, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx()))))
        })
        .onGloballyPositioned { bounds = it.boundsInRoot() }
        .then(if (filled) Modifier.kidTouch("m$i", dropper, { look }, { pad }, { bounds },
            onDown = { kp.mineDown(i) }, onUp = { kp.mineUp(i) }, onCancel = { state.cancelPadHit(pad % 16); kp.mineUp(i) }, setDown = { down = it })
            else Modifier.clickable { kp.drumMaker(i) })
        .tagged("kids-mine-$i"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp).graphicsLayer { alpha = if (filled) 1f else .6f }) {
            drumTip(Kids.tipFor(i).first, filled, down)
        }
    }
}

/** The drum maker: a microphone over a drum. Tap to listen for each noise in turn, tap again to stop sooner. */
@Composable
private fun DrumMakerKey(state: AppState, listening: Boolean, modifier: Modifier) {
    val kp = state.kidsPlus
    // Fix list D11: the ring shows how many noise slots are left
    val d = kp.drums
    val prog = if (listening && d.pads.isNotEmpty()) d.slot.toFloat() / d.pads.size else 0f
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(if (listening) Color(0xFFE53935) else Color(0xFFFF8A3D))
        .border(if (listening) 5.dp else 3.dp, if (listening) C.Cream else C.Ink, RoundedCornerShape(18.dp))
        .freshGlow(!listening && "drums" in kp.fresh, 18.dp)
        .clickable { kp.drumMaker() }.tagged("kids-drum-maker"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f; val top = h / 2f - s * .5f
            // a drum: a short barrel with a light head (drawn in a square in the middle, so a tall key does not stretch it)
            drawRect(KID_INK, Offset(cx - s * .34f, top + s * .62f), Size(s * .68f, s * .26f))
            drawOval(androidx.compose.ui.graphics.lerp(Color(0xFFFF8A3D), Color.White, .6f), Offset(cx - s * .34f, top + s * .54f), Size(s * .68f, s * .16f))
            drawOval(KID_INK, Offset(cx - s * .34f, top + s * .54f), Size(s * .68f, s * .16f), style = Stroke(s * .04f))
            // a microphone with eyes over it
            drawRoundRect(KID_INK, Offset(cx - s * .13f, top + s * .06f), Size(s * .26f, s * .38f), CornerRadius(s * .13f))
            drawCircle(Color.White, s * .05f, Offset(cx - s * .05f, top + s * .2f)); drawCircle(Color.White, s * .05f, Offset(cx + s * .05f, top + s * .2f))
            drawLine(KID_INK, Offset(cx, top + s * .44f), Offset(cx, top + s * .54f), s * .05f)
            if (listening) drawArc(C.Cream, -90f, 360f * (1f - prog), false, Offset(4f, 4f), Size(w - 8f, h - 8f), style = Stroke(6f, cap = StrokeCap.Round))
        }
    }
}

/**
 * While the drum maker listens: the noise to make now, big, with its word (Fix list D11: it waits for that noise, flashes
 * when it is heard, then shows the next), the slots in a row under it (done ones ticked), and the key to stop.
 */
@Composable
private fun DrumListening(state: AppState) {
    val kp = state.kidsPlus
    val d = kp.drums
    val pads = d.pads
    if (pads.isEmpty()) return
    val cue = d.slot.coerceIn(0, pads.size - 1)
    val tip = Kids.tipFor(pads[cue])
    Column(Modifier.fillMaxSize().tagged("kids-drum-cues"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(KID_COLORS[(pads[cue] + 5) % 8])
                .border(if (d.heard) 9.dp else 5.dp, if (d.heard) C.Cream else C.Lime, RoundedCornerShape(18.dp)).padding(8.dp).tagged("kids-drum-cue-${pads[cue]}"),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.weight(1f).fillMaxWidth()) { drumTip(tip.first, d.heard, false) }
                T(if (d.heard) "YES!" else tip.second.uppercase(), size = 18.sp, color = KID_INK, family = Stencil, lines = 1, modifier = Modifier.tagged("kids-drum-word"))
            }
            DrumMakerKey(state, true, Modifier.width(96.dp).fillMaxHeight())
        }
        if (pads.size > 1) Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((k, p) in pads.withIndex()) Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                .background(if (k == cue) KID_COLORS[(p + 5) % 8] else C.Ink).border(if (k == cue) 3.dp else 2.dp, if (k == cue) C.Cream else C.Dim, RoundedCornerShape(12.dp))) {
                Canvas(Modifier.fillMaxSize().padding(6.dp).graphicsLayer { alpha = if (k < cue) .45f else 1f }) { drumTip(Kids.tipFor(p).first, false, false) }
            }
        }
    }
}

/**
 * A noise to make, drawn as the thing that makes it: a cardboard box (kick), a pot and a spoon (hi-hat), a tub of rice
 * under a flat hand (snare), a ring of keys (shaker), two hands (clap). With eyes it is one of the kid's own drums.
 */
internal fun DrawScope.drumTip(id: String, eyes: Boolean, squish: Boolean) {
    val w = size.width; val h = size.height; val s = minOf(w, h); val cx = w / 2f; val cy = h / 2f
    val sq = if (squish) .94f else 1f
    val st = Stroke(s * .04f)
    // little lines where the noise comes from
    fun bang(x: Float, y: Float) { for (a in listOf(-40f, 0f, 40f)) { val r = a * (kotlin.math.PI.toFloat() / 180f); drawLine(KID_INK, Offset(x + kotlin.math.sin(r) * s * .06f, y - kotlin.math.cos(r) * s * .06f), Offset(x + kotlin.math.sin(r) * s * .13f, y - kotlin.math.cos(r) * s * .13f), s * .03f, StrokeCap.Round) } }
    var ex = cx; var ey = cy
    when (id) {
        "kick" -> {
            val bw = s * .7f; val bh = s * .46f * sq; val top = cy - bh * .3f
            val box = androidx.compose.ui.graphics.lerp(KID_COLORS[4], KID_INK, .25f)
            drawRect(box, Offset(cx - bw / 2, top), Size(bw, bh)); drawRect(KID_INK, Offset(cx - bw / 2, top), Size(bw, bh), style = st)
            // open flaps
            drawPath(Path().apply { moveTo(cx - bw / 2, top); lineTo(cx - bw * .62f, top - s * .14f); lineTo(cx - bw * .1f, top - s * .1f); lineTo(cx, top); close() }, box)
            drawPath(Path().apply { moveTo(cx + bw / 2, top); lineTo(cx + bw * .62f, top - s * .14f); lineTo(cx + bw * .1f, top - s * .1f); lineTo(cx, top); close() }, box)
            drawLine(KID_INK, Offset(cx - bw / 2, top), Offset(cx + bw / 2, top), s * .03f)
            bang(cx, top - s * .16f)
            ex = cx; ey = top + bh * .45f
        }
        "hat" -> {
            val pw = s * .64f; val ph = s * .34f * sq; val top = cy - ph * .1f
            val metal = androidx.compose.ui.graphics.lerp(Color.White, KID_INK, .35f)
            drawRoundRect(metal, Offset(cx - pw / 2, top), Size(pw, ph), CornerRadius(s * .06f)); drawRoundRect(KID_INK, Offset(cx - pw / 2, top), Size(pw, ph), CornerRadius(s * .06f), style = st)
            drawRoundRect(KID_INK, Offset(cx - pw * .58f, top - s * .03f), Size(pw * 1.16f, s * .06f), CornerRadius(s * .03f))
            drawLine(KID_INK, Offset(cx - pw / 2, top + ph * .3f), Offset(cx - pw * .68f, top + ph * .3f), s * .05f, StrokeCap.Round)
            drawLine(KID_INK, Offset(cx + pw / 2, top + ph * .3f), Offset(cx + pw * .68f, top + ph * .3f), s * .05f, StrokeCap.Round)
            // a spoon touching the rim
            drawLine(KID_INK, Offset(cx + s * .3f, cy - s * .4f), Offset(cx + s * .08f, top - s * .06f), s * .04f, StrokeCap.Round)
            drawOval(metal, Offset(cx + s * .01f, top - s * .13f), Size(s * .14f, s * .1f)); drawOval(KID_INK, Offset(cx + s * .01f, top - s * .13f), Size(s * .14f, s * .1f), style = Stroke(s * .03f))
            bang(cx - s * .18f, top - s * .06f)
            ex = cx; ey = top + ph * .5f
        }
        "snare" -> {
            val tw = s * .6f; val th = s * .36f * sq; val top = cy - th * .05f
            val tub = KID_COLORS[6].copy(alpha = .75f)
            drawPath(Path().apply { moveTo(cx - tw / 2, top); lineTo(cx + tw / 2, top); lineTo(cx + tw * .4f, top + th); lineTo(cx - tw * .4f, top + th); close() }, tub)
            for (k in 0 until 9) drawOval(Color.White, Offset(cx - tw * .32f + (k % 5) * tw * .15f, top + th * (.55f + (k / 5) * .2f)), Size(s * .05f, s * .03f))
            drawPath(Path().apply { moveTo(cx - tw / 2, top); lineTo(cx + tw / 2, top); lineTo(cx + tw * .4f, top + th); lineTo(cx - tw * .4f, top + th); close() }, KID_INK, style = st)
            drawRoundRect(androidx.compose.ui.graphics.lerp(KID_COLORS[6], KID_INK, .3f), Offset(cx - tw * .56f, top - s * .07f), Size(tw * 1.12f, s * .07f), CornerRadius(s * .03f))
            // a flat hand coming down on the lid
            drawRoundRect(KID_COLORS[0], Offset(cx - s * .16f, top - s * .3f), Size(s * .32f, s * .14f), CornerRadius(s * .07f))
            drawRoundRect(KID_INK, Offset(cx - s * .16f, top - s * .3f), Size(s * .32f, s * .14f), CornerRadius(s * .07f), style = Stroke(s * .03f))
            bang(cx + s * .3f, top - s * .08f)
            ex = cx; ey = top + th * .28f
        }
        "shaker" -> {
            val ring = Offset(cx - s * .12f, cy - s * .16f)
            drawCircle(KID_INK, s * .12f, ring, style = Stroke(s * .04f))
            val gold = KID_COLORS[3]
            for ((k, a) in listOf(25f, 70f).withIndex()) {
                val r = a * (kotlin.math.PI.toFloat() / 180f)
                val head = Offset(ring.x + kotlin.math.cos(r) * s * .24f, ring.y + kotlin.math.sin(r) * s * .24f)
                val tip = Offset(ring.x + kotlin.math.cos(r) * s * .5f, ring.y + kotlin.math.sin(r) * s * .5f)
                drawLine(gold, head, tip, s * .07f, StrokeCap.Round); drawLine(KID_INK, head, tip, s * .015f)
                drawCircle(gold, s * .1f, head); drawCircle(KID_INK, s * .1f, head, style = Stroke(s * .03f))
                if (k == 0) { ex = head.x; ey = head.y }
            }
            // shake lines
            for (k in 0 until 3) drawLine(KID_INK, Offset(w * .12f, cy + (k - 1) * s * .12f), Offset(w * .22f, cy + (k - 1) * s * .12f - s * .04f), s * .03f, StrokeCap.Round)
        }
        "any" -> {
            // Fix list D11: any noise. Empty, a plain plus; made, a splash with eyes
            if (!eyes) {
                drawLine(KID_INK, Offset(cx - s * .26f, cy), Offset(cx + s * .26f, cy), s * .1f, StrokeCap.Round)
                drawLine(KID_INK, Offset(cx, cy - s * .26f), Offset(cx, cy + s * .26f), s * .1f, StrokeCap.Round)
                drawLine(C.Cream, Offset(cx - s * .26f, cy), Offset(cx + s * .26f, cy), s * .06f, StrokeCap.Round)
                drawLine(C.Cream, Offset(cx, cy - s * .26f), Offset(cx, cy + s * .26f), s * .06f, StrokeCap.Round)
                return
            }
            val p = Path()
            for (k in 0 until 16) {
                val a = k * kotlin.math.PI.toFloat() / 8
                val r = (if (k % 2 == 0) .4f else .24f) * s * sq
                val pt = Offset(cx + kotlin.math.cos(a) * r, cy + kotlin.math.sin(a) * r)
                if (k == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
            }
            p.close()
            drawPath(p, KID_COLORS[3]); drawPath(p, KID_INK, style = st)
        }
        else -> {
            // Fix list D18: two open hands, fingers up, palms toward each other, the clap's bang lines between them
            val skin = KID_COLORS[0]
            for (side in listOf(-1f, 1f)) {
                val hx = cx + side * s * (if (squish) .16f else .22f)
                val palmTop = cy - s * .06f
                // four fingers, leaning in a little toward the clap
                for (f in 0 until 4) {
                    val fx = hx - side * s * .02f + (f - 1.5f) * s * .055f
                    val lean = -side * s * .02f
                    val top = palmTop - s * (if (f == 1 || f == 2) .22f else .18f)
                    drawLine(KID_INK, Offset(fx, palmTop + s * .02f), Offset(fx + lean, top), s * .065f, StrokeCap.Round)
                    drawLine(skin, Offset(fx, palmTop + s * .02f), Offset(fx + lean, top), s * .04f, StrokeCap.Round)
                }
                // the thumb, toward the middle
                drawLine(KID_INK, Offset(hx - side * s * .08f, palmTop + s * .1f), Offset(hx - side * s * .17f, palmTop - s * .02f), s * .065f, StrokeCap.Round)
                drawLine(skin, Offset(hx - side * s * .08f, palmTop + s * .1f), Offset(hx - side * s * .17f, palmTop - s * .02f), s * .04f, StrokeCap.Round)
                // the palm and the wrist
                drawRoundRect(skin, Offset(hx - s * .11f, palmTop), Size(s * .22f, s * .22f), CornerRadius(s * .07f))
                drawRoundRect(KID_INK, Offset(hx - s * .11f, palmTop), Size(s * .22f, s * .22f), CornerRadius(s * .07f), style = Stroke(s * .025f))
                drawLine(KID_INK, Offset(hx, palmTop + s * .22f), Offset(hx, palmTop + s * .36f), s * .09f, StrokeCap.Round)
                drawLine(skin, Offset(hx, palmTop + s * .22f), Offset(hx, palmTop + s * .36f), s * .06f, StrokeCap.Round)
            }
            bang(cx, cy - s * .1f)
            ex = cx; ey = cy + s * .1f
        }
    }
    if (eyes) kidEyes(ex, ey, s * .16f, s * .055f)
}
