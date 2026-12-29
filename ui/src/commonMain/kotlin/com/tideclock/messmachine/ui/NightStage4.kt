package com.tideclock.messmachine.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Project
import org.jetbrains.compose.resources.painterResource

/* Night Dec 7, stage 4: short names that fit (MM-P19), the Perform tab's pad row (MM-P26), pull bars (MM-P33), jars (MM-P31). */

/** Names that still did not fit after their one size step, by text (the night test reads it on Play, Synth and Perform). */
object FitLog { val cut: MutableSet<String> = LinkedHashSet() }

/** Did a line end inside a word (the text wrapped in the middle of one)? */
private fun brokeWord(r: TextLayoutResult, text: String): Boolean {
    for (i in 0 until r.lineCount - 1) {
        val end = r.getLineEnd(i)
        if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) return true
    }
    return false
}

/**
 * MM-P19 (Dec 7, Tyler: names cut off on the pads): up to [lines] lines; before anything gets cut off (or a word breaks
 * in the middle) the text drops one size step. Only past that does it end in "...".
 */
@Composable
fun FitT(
    text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = C.Cream, lines: Int = 2,
    weight: FontWeight = FontWeight.ExtraBold, family: FontFamily = Archivo, spacing: TextUnit = TextUnit.Unspecified, center: Boolean = false,
    /** MM-P251: false only on a playing surface (a pad's own name), which may go under the 10 sp floor. */
    floor: Boolean = true,
) {
    var step by remember(text, size) { mutableIntStateOf(0) }
    val base = if (floor && size.isSp && size.value < TEXT_FLOOR) TEXT_FLOOR.sp else size
    val sz = if (step == 0) base else if (floor && base.isSp) maxOf(base.value * .85f, TEXT_FLOOR).sp else base * .85f
    Text(
        text, modifier = modifier, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = family, fontWeight = weight, fontSize = sz, lineHeight = sz * 1.15f, letterSpacing = spacing,
            textAlign = if (center) TextAlign.Center else TextAlign.Start,
            // MM-P251: a third step squashes the words sideways at the floor instead of cutting them
            textGeometricTransform = if (step >= 2) androidx.compose.ui.text.style.TextGeometricTransform(scaleX = .8f) else null),
        onTextLayout = { r ->
            val cut = r.hasVisualOverflow || brokeWord(r, text)
            if (cut && step == 0) step = 1
            else if (cut && step == 1 && floor) step = 2
            else if (cut) FitLog.cut.add(text)
            else FitLog.cut.remove(text)
        },
    )
}

/**
 * MM-P26: one slim row of the bank's pads along the bottom of the Perform tab, plus the scratch synth (pad 65) at the
 * end. Tap plays; hold makes it the pad on the Pad side. The pad on the Pad side has a cream rim.
 */
@Composable
fun PerformPadRow(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val sv = state.selV
    val P = state.project
    val pads = (0 until Project.BANK).map { state.bank * Project.BANK + it } + Project.SCRATCH
    val shown = state.performPad()
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp).tagged("perform-padrow"),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (pad in pads) {
            val k = P.kit.getOrElse(pad) { "" }
            val col = if (k.isEmpty()) C.Card else padColor(Color(state.lib.colorOf(k)))
            var down by remember(pad) { mutableStateOf(false) }
            val scratch = pad == Project.SCRATCH
            Box(
                Modifier.weight(if (scratch) 1.6f else 1f).height(38.dp)
                    .background(if (down) lerp(col, C.Cream, .5f) else col, RoundedCornerShape(4.dp))
                    .border(if (pad == shown) 2.dp else 1.dp, if (pad == shown) C.Cream else C.Black, RoundedCornerShape(4.dp))
                    .pointerInput(pad, k) {
                        awaitEachGesture {
                            val d = awaitFirstDown(requireUnconsumed = false)
                            d.consume()
                            if (k.isEmpty()) return@awaitEachGesture
                            down = true
                            state.perfRowDown(pad)
                            val up = withTimeoutOrNull(450) { waitForUpOrCancellation() }
                            if (up == null) {
                                state.pickPerformPad(pad)
                                waitForUpOrCancellation()
                            }
                            state.perfRowUp(pad)
                            down = false
                        }
                    }
                    .tagged("perform-padrow-$pad"),
                contentAlignment = Alignment.Center,
            ) {
                T(if (scratch) "65" else "${pad % Project.BANK + 1}", size = 10.sp, color = if (k.isEmpty()) C.Empty else ink(col), family = Mono, weight = FontWeight.Bold, lines = 1)
            }
        }
    }
}

/** The words for a sheet's three sizes. */
private val SHEET_SIZES = listOf("STRIP", "HALF", "FULL")

/**
 * MM-P33 (Dec 7, Tyler: menus that shrink): the pull bar every sheet shares, the same handle the Perform row has. Drag
 * up or down to snap the sheet to a one-line strip, half height or full; a tap steps to the next size. It sits a
 * finger's width in from the screen's edges, where a swipe would be Android's Back.
 */
@Composable
fun PullBar(state: AppState, id: String, name: String) {
    @Suppress("UNUSED_VARIABLE") val v = state.sheetV
    val now = state.sheetSize(id)
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 28.dp)
            .pointerInput(id) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    d.consume()
                    var dy = 0f
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == d.id } ?: break
                        dy = c.position.y - d.position.y
                        c.consume()
                        if (!c.pressed) break
                    }
                    val small = 12.dp.toPx(); val far = 160.dp.toPx()
                    val at = state.sheetSize(id)
                    val to = when {
                        dy < -far -> 2
                        dy < -small -> at + 1
                        dy > far -> 0
                        dy > small -> at - 1
                        else -> (at + 1) % 3
                    }
                    state.pickSheetSize(id, to)
                }
            }
            .tagged("pull-$id"),
        contentAlignment = Alignment.Center,
    ) {
        // MM-P15: the grip and the word take the colour of the family the sheet belongs to (FX teal, the Edit tray bone, Padiano and the key pink)
        val fam = when (id) { "fx" -> Family.Shape; "edit" -> Family.Tools; else -> Family.Play }
        Box(Modifier.align(Alignment.TopCenter).padding(top = 4.dp).width(44.dp).height(4.dp).background(fam.color, RoundedCornerShape(2.dp)))
        // MM-P210 (Dec 23, the audit's rule 7): the bar keeps its drag and its grip but loses its caption; the tray's
        // own title says what it is, and the size shows in the tray itself. TalkBack still hears it.
        Box(Modifier.padding(top = 8.dp).height(12.dp).width(120.dp).semantics { contentDescription = name + " " + SHEET_SIZES[now].lowercase() })
    }
}

/** The most a sheet may take at a size (strip has no body). */
@Composable
fun sheetMax(state: AppState, size: Int, half: Dp): Dp {
    val screen = (screenHeightDp() / state.uiScale).dp
    return if (size >= 2) screen * .78f else minOf(half, screen * .45f)
}

/** MM-P19: the pad menu's Short name: type what pads, faders and the Synth page call this sound. */
@Composable
fun ShortNameDialog(state: AppState) {
    val key = state.shortFor ?: return
    var text by remember(key) { mutableStateOf(state.shortOf(key)) }
    // a card over the page (not a separate dialog window), a dim layer behind it that closes it
    Box(Modifier.fillMaxSize().background(C.Black.copy(alpha = .55f)).clickable { state.shortFor = null }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(horizontal = 24.dp).fillMaxWidth().background(C.Ink, RoundedCornerShape(8.dp)).border(2.dp, C.Cream, RoundedCornerShape(8.dp))
                .clickable { }.padding(14.dp).tagged("short-card"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            T("SHORT NAME", size = 13.sp, color = C.Yellow, spacing = .1.em, lines = 1)
            T(state.lib.titleOf(key), size = 12.sp, color = C.Dim, lines = 2)
            androidx.compose.material3.OutlinedTextField(
                value = text, onValueChange = { text = it.take(24) }, singleLine = true,
                textStyle = TextStyle(color = C.Cream, fontFamily = Archivo, fontSize = 15.sp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Pink, unfocusedBorderColor = C.Cream, cursorColor = C.Pink),
                modifier = Modifier.fillMaxWidth().tagged("short-name"),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Keep it", { state.renameShort(key, text) }, small = true, onColor = C.Lime, tag = "short-keep", modifier = Modifier.weight(1f))
                Btn("Reset", { state.renameShort(key, "") }, small = true, tier = Tier.Quiet, tag = "short-reset", modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * MM-P31 (Dec 7, Tyler: "actually be jars and be the same size, not like varying sizes of boxes"): a jar key. A lid, a
 * glass body with the jar's art inside, and a paper label with its name. Every jar is the same size; the picked one
 * glows in its own colour.
 */
@Composable
fun JarKey(id: String, name: String, col: Color, on: Boolean, art: org.jetbrains.compose.resources.DrawableResource?, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 4.dp, bottom = 4.dp)
            .size(138.dp, 172.dp)
            .drawBehind {
                val w = size.width; val h = size.height
                val px = 1.dp.toPx()
                val bodyTop = 30 * px; val side = 8 * px
                // the glow behind the picked jar, in its own colour
                if (on) {
                    drawRoundRect(Brush.radialGradient(listOf(col.copy(alpha = .75f), col.copy(alpha = 0f)), center = Offset(w / 2, h * .55f), radius = w * .75f),
                        cornerRadius = CornerRadius(24 * px))
                }
                // the glass: a rounded body, tinted by the jar's colour, with a pale shine down its left side
                val bodySize = Size(w - side * 2, h - bodyTop - 6 * px)
                drawRoundRect(lerp(C.Black, col, if (on) .42f else .2f).copy(alpha = .92f), topLeft = Offset(side, bodyTop), size = bodySize, cornerRadius = CornerRadius(18 * px))
                drawRoundRect(Color.White.copy(alpha = .13f), topLeft = Offset(side + 9 * px, bodyTop + 12 * px), size = Size(9 * px, bodySize.height - 30 * px), cornerRadius = CornerRadius(5 * px))
                drawRoundRect(if (on) C.Cream else C.Black, topLeft = Offset(side, bodyTop), size = bodySize, cornerRadius = CornerRadius(18 * px), style = Stroke(if (on) 3 * px else 2.5f * px))
                // the neck and the lid, with its ridges
                drawRect(lerp(C.Black, col, .25f), topLeft = Offset(w * .26f, bodyTop - 6 * px), size = Size(w * .48f, 8 * px))
                val lid = Size(w * .62f, 20 * px)
                val lidAt = Offset((w - lid.width) / 2, 6 * px)
                drawRoundRect(if (on) lerp(Hw.Metal, col, .45f) else Hw.Metal, topLeft = lidAt, size = lid, cornerRadius = CornerRadius(5 * px))
                for (i in 1..5) {
                    val x = lidAt.x + lid.width * i / 6f
                    drawLine(Hw.MetalLow, Offset(x, lidAt.y + 3 * px), Offset(x, lidAt.y + lid.height - 3 * px), 1.5f * px)
                }
                drawRoundRect(C.Black, topLeft = lidAt, size = lid, cornerRadius = CornerRadius(5 * px), style = Stroke(2 * px))
            }
            .clickable { onClick() }
            .tagged("jar-$id"),
    ) {
        // the art sits inside the glass
        Box(Modifier.align(Alignment.TopCenter).padding(top = 38.dp).size(86.dp, 78.dp), contentAlignment = Alignment.Center) {
            if (art != null) Image(painterResource(art), contentDescription = null, modifier = Modifier.size(86.dp, 78.dp), contentScale = ContentScale.Fit)
            else T("★", size = 46.sp, color = C.Yellow)
        }
        // the paper label with the jar's name
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).width(112.dp).height(38.dp)
                .background(C.Cream.copy(alpha = if (on) 1f else .9f), RoundedCornerShape(3.dp))
                .border(1.5.dp, C.Black, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            FitT(name.uppercase(), size = 10.sp, color = Color(0xFF1A1613), lines = 2, spacing = .02.em, center = true)
        }
    }
}
