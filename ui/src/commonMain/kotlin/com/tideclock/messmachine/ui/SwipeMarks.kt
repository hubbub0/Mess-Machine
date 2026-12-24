package com.tideclock.messmachine.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.DOCK_FLICK
import kotlinx.coroutines.delay

/**
 * MM-P161 and MM-P162 (Dec 20, Tyler: "The undo also needs indicators that show it can be swiped"): one look for every
 * key that swipes. It is MM-P16's swipe wash (the picked pad's HotKeys edge glow, drawn by every tagged control in
 * Tagged.kt), so a key's marks and a pad's glow are the same lens in the same family colours. What is new:
 *
 *  - Keys are quiet: their marks sit at [REST] strength until a finger is on the key, then light fully (the finger's
 *    press sets `SwipeWash.live`, App.kt `watchTouches`). Pads and the synth's own pad keep MM-P16's full glow (they
 *    only show it when picked). Nothing animates at rest, so an idle screen does not redraw.
 *  - More keys carry marks ([keyMarks]): Undo (left a bar, right a loop pass, up Redo), Menu (down, a quick note),
 *    Tempo (both sides, roll the BPM), the Bars strip of a cleaned screen (up), and the Play tab (down, clean the screen;
 *    it was Bail's until MM-P207).
 *    Rec, the loop key and the dock's settings keys already had theirs (AppState.swipeWashFor).
 *  - While the finger is on a key, its swipes' words show beside the finger ([SwipeWordChip]), then only the word of
 *    the way it is going. Holding Undo fills a ring round it ([undoRing]) and the words say what letting go does.
 *
 * Marks never take a touch: they are drawn, and the word chip has no touch handler.
 */
object SwipeMarks {
    /** How strong a key's marks are while no finger is on it (1 = lit). */
    const val REST = .42f

    /** MM-P165: an empty pad's marks are fainter still, so a page of empty pads stays calm. */
    const val EMPTY_REST = .3f

    /** MM-P165: whether a tag is an empty grid pad's (set by the app to AppState.emptyPads.isEmptyTag). */
    var emptyPad: (String) -> Boolean = { false }

    /** Fix list D7: the words an empty pad's swipes show, only for the swipes it has now (set to AppState.emptyPads.wordsFor). */
    var emptyPadWords: (String) -> Map<String, String> = { com.tideclock.messmachine.EmptyPads.WORDS }

    /**
     * Pads and the synth's own pad glow fully when picked (MM-P16); every other control with marks is a quiet key. MM-P165:
     * an empty pad wears a key's quiet bars (its four swipes), fainter at rest ([EMPTY_REST]).
     */
    fun quiet(tag: String): Boolean = !(tag.startsWith("pad-") || tag == "synth-tile") || emptyPad(tag)

    /** How strong a quiet control's marks are with no finger on it. */
    fun rest(tag: String): Float = if (tag.startsWith("pad-") && emptyPad(tag)) EMPTY_REST else REST

    private val UNDO = linkedMapOf("left" to Family.Transport, "up" to Family.Transport, "right" to Family.Transport)
    private val MENU = mapOf("down" to Family.Tools)
    private val TEMPO = linkedMapOf("left" to Family.Transport, "right" to Family.Transport)
    private val BARS_UP = mapOf("up" to Family.Places)
    private val BAIL = mapOf("down" to Family.Places)

    /**
     * The marks MM-P161 and MM-P162 added, by tag, or null for a tag that has none. Undo, Tempo and the Play tab have none while
     * the screen is locked (their swipes do nothing then); Menu keeps its quick note, which works locked too.
     */
    fun keyMarks(tag: String, locked: Boolean): Map<String, Family>? = when (tag) {
        "undo" -> if (locked) null else UNDO
        "menu" -> MENU
        "bpm" -> if (locked) null else TEMPO
        "clean-strip" -> BARS_UP
        // MM-P206: the one Click key under 560 dp steps the count-in up and down
        "loop-click" -> if (locked || !clickCountFolded()) null else CLICK_COUNT_MARKS
        // MM-P207: Bail's swipe moved onto the Play tab
        "tab-Pads" -> if (locked) null else BAIL
        else -> null
    }

    /**
     * What each swipe on a key does, in a word or two, for the chip by the finger. Null where the key names its swipes
     * itself (the strip's wide loop key) or is a pad (HotKeys has its own words in Settings).
     */
    fun words(tag: String): Map<String, String>? = when {
        tag == "undo" -> UNDO_WORDS
        tag == "rec" -> linkedMapOf("left" to "CAPTURE", "down" to "AUTOMATION")
        tag == "menu" -> mapOf("down" to "QUICK NOTE")
        tag == "bpm" -> mapOf("left" to "SLOWER", "right" to "FASTER")
        tag == "clean-strip" -> mapOf("up" to "BARS BACK")
        tag == "tab-Pads" -> mapOf("down" to "HIDE THE BARS")
        tag == "loop-open" -> LOOP_WORDS
        tag in DOCK_FLICK -> mapOf("up" to "SETTINGS")
        tag.startsWith("pad-") && emptyPad(tag) -> emptyPadWords(tag)
        else -> null
    }
    private val UNDO_WORDS = linkedMapOf("left" to "A BAR", "up" to "REDO", "right" to "A LOOP PASS")
    private val LOOP_WORDS = linkedMapOf("left" to "2×", "up" to "NEXT LOOP", "down" to "LOOP BACK", "right" to "CLONE")
    private val ARROW = mapOf("left" to "◀", "up" to "▲", "down" to "▼", "right" to "▶")

    /** One word with its arrow on the side it points to. */
    fun withArrow(dir: String, word: String): String = if (dir == "right") "$word ${ARROW[dir]}" else "${ARROW[dir]} $word"

    /** What the chip says for a finger on [tag]: every swipe, or the one it is heading for, or the hold's word. */
    data class Chip(val tag: String, val text: String, val going: Boolean)

    /**
     * Fix list E9: a control whose marks belong on its cap, not on the words under it (the Pads tab: its clean-screen
     * mark struck through PADS), by tag: the cap's height in dp from the top. The marks are drawn inside it.
     */
    val capHeight = HashMap<String, Float>()

    /** MM-P232: controls that show their name in the chip while held (a vial whose word is hidden on a phone), by tag. */
    val names = HashMap<String, String>()

    fun chipFor(live: SwipeWash.Live?, undoHeld: Boolean, extra: (String) -> Map<String, String>? = { null }): Chip? {
        val l = live ?: return null
        names[l.tag]?.let { return Chip(l.tag, it, true) }
        // the Repeat key's words follow its remap (RepeatKeyUi.kt), so they come from the state
        val w = extra(l.tag) ?: words(l.tag) ?: return null
        if (l.tag == "undo" && undoHeld) return Chip(l.tag, "LET GO: ALL SINCE PLAY", true)
        val (dir, far) = SwipeWash.dirOf(l)
        if (far >= .35f) w[dir]?.let { return Chip(l.tag, withArrow(dir, it), true) }
        val order = listOf("left", "up", "down", "right")
        return Chip(l.tag, order.mapNotNull { d -> w[d]?.let { withArrow(d, it) } }.joinToString("   "), false)
    }

    /**
     * A key's mark: a thin bar just inside the edge that swipes, in the family colour of what the swipe does, with a
     * dark rim so it reads on a cap of the same colour. About half the edge long and 3 dp thick at rest; while the finger
     * swipes that way it grows with it (up to 7 dp thick and two thirds of the edge past the swipe line).
     */
    fun DrawScope.drawBar(dir: String, c: androidx.compose.ui.graphics.Color, progress: Float, alpha: Float) {
        val p = progress.coerceIn(0f, 1.5f)
        val side = dir == "left" || dir == "right"
        val edge = if (side) size.height else size.width
        val across = if (side) size.width else size.height
        val t = minOf(3.dp.toPx() + 2.7f.dp.toPx() * p, across * .3f)
        val len = edge * (.46f + .14f * minOf(p, 1f))
        val inset = minOf(2.dp.toPx(), across * .08f)
        val tl = when (dir) {
            "left" -> Offset(inset, (size.height - len) / 2)
            "right" -> Offset(size.width - inset - t, (size.height - len) / 2)
            "up" -> Offset((size.width - len) / 2, inset)
            else -> Offset((size.width - len) / 2, size.height - inset - t)
        }
        val sz = if (side) Size(t, len) else Size(len, t)
        val r = androidx.compose.ui.geometry.CornerRadius(t / 2, t / 2)
        val rim = 1.dp.toPx()
        drawRoundRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = .55f * alpha), Offset(tl.x - rim, tl.y - rim), Size(sz.width + 2 * rim, sz.height + 2 * rim), androidx.compose.ui.geometry.CornerRadius(t / 2 + rim, t / 2 + rim))
        drawRoundRect(c.copy(alpha = alpha), tl, sz, r)
    }

    /** The ring a held Undo fills (0 to 1), round the key, in the Transport yellow. */
    fun DrawScope.drawHoldRing(v: Float) {
        if (v <= 0f) return
        // inside the edge bars (2 to 5 dp in), so the three lit edges show round it
        val sw = 3.dp.toPx(); val inset = minOf(sw / 2 + 7.dp.toPx(), size.minDimension * .3f)
        drawArc(Family.Transport.color.copy(alpha = .35f), 0f, 360f, false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(sw * .6f))
        drawArc(Family.Transport.color, -90f, 360f * v.coerceAtMost(1f), false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(sw, cap = StrokeCap.Round))
    }
}

/** AppState.swipeWashFor's last case: the keys MM-P161 and MM-P162 gave marks. */
fun keyMarks(state: AppState, tag: String): Map<String, Family> =
    if (tag in com.tideclock.messmachine.RepeatSwipes.TAGS) repeatKeyWords(state).mapValues { Family.Play }
    else SwipeMarks.keyMarks(tag, state.locked) ?: emptyMap()

/**
 * MM-P161: the hold ring on Undo. It fills over the 0.55 s that makes a press a hold (App.kt `undoGestures`), stays full
 * while held, and goes the moment the finger moves or lifts. [ring] is driven by the gesture; drawn over the key.
 */
fun Modifier.undoRing(ring: Animatable<Float, AnimationVector1D>): Modifier = this.drawWithContent {
    drawContent()
    with(SwipeMarks) { drawHoldRing(ring.value) }
}

/** Starts the hold ring filling (a press), from empty. */
suspend fun fillRing(ring: Animatable<Float, AnimationVector1D>, ms: Long = 550L) {
    ring.snapTo(0f); ring.animateTo(1f, tween(ms.toInt(), easing = LinearEasing))
}

/**
 * MM-P161, MM-P162: the words of a key's swipes, by the finger, while it is on the key. It shows once the finger has
 * stayed a quarter second (so a plain tap does not flash it) or has started to swipe, under a key in the top half of
 * the screen and over one in the bottom half, kept on screen. It never takes a touch.
 */
@Composable
fun BoxScope.SwipeWordChip(state: AppState) {
    val chip by remember { derivedStateOf { SwipeMarks.chipFor(SwipeWash.live, state.undoHeld) { t -> if (t in com.tideclock.messmachine.RepeatSwipes.TAGS) repeatKeyWords(state) else if (t == "loop-click" && clickCountFolded()) clickCountWords(state) else null } } }
    val tag = chip?.tag
    // keyed on the key, so a new key never borrows the last one's quarter second
    var ripe by remember(tag) { mutableStateOf(false) }
    LaunchedEffect(tag) { if (tag != null) { delay(250); ripe = true } }
    val c = chip ?: return
    if (!ripe && !c.going) return
    val key = TutHi.rects[c.tag] ?: return
    var me by remember { mutableStateOf(Rect.Zero) }
    // MM-P165: an empty pad's chip is bone (its four swipes are three families)
    val fam = if (c.tag.startsWith("pad-")) Family.Tools else (SwipeMarks.keyMarks(c.tag, false) ?: state.swipeWashFor(c.tag)).values.firstOrNull() ?: Family.Tools
    Box(Modifier.fillMaxSize().onGloballyPositioned { me = it.boundsInRoot() }) {
        Box(
            Modifier
                .layout { m, cons ->
                    val p = m.measure(Constraints(maxWidth = cons.maxWidth, maxHeight = cons.maxHeight))
                    layout(cons.maxWidth, cons.maxHeight) {
                        val gap = 6.dp.roundToPx()
                        val below = key.center.y - me.top < me.height / 2
                        val x = (key.center.x - me.left - p.width / 2f).toInt().coerceIn(0, (cons.maxWidth - p.width).coerceAtLeast(0))
                        val y = if (below) (key.bottom - me.top).toInt() + gap else (key.top - me.top).toInt() - gap - p.height
                        p.place(x, y.coerceIn(0, (cons.maxHeight - p.height).coerceAtLeast(0)))
                    }
                }
                .widthIn(max = 320.dp)
                .sticker(C.Ink, shadow = 2.dp, border = 2.dp, borderColor = fam.color, shadowColor = C.Black)
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .tagged("swipe-words"),
        ) {
            T(c.text, size = if (c.going) 15.sp else 13.sp, color = fam.color, lines = 1)
        }
    }
}
