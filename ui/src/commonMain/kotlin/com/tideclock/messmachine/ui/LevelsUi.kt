package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Feat
import com.tideclock.messmachine.Levels
import com.tideclock.messmachine.Tab
import com.tideclock.messmachine.Tutorials

/*
 * MM-P65 and MM-P66 (Tyler's go, Dec 13): the level-up moment, the glow on what a level opened, and the level jars on
 * the Learn page with Skip ahead.
 */

/** The feature a tab belongs to (null: always open). */
fun tabFeat(t: Tab): Feat? = when (t) { Tab.Steps -> Feat.STEPS; Tab.Synth -> Feat.SYNTH; Tab.Perform -> Feat.PERFORM; else -> null }

/**
 * MM-P65: a key a level just opened glows for a few seconds once its card closes, in the swipe glow's lime. Only
 * draws while it glows, so a still screen stays still.
 */
fun Modifier.levelGlow(state: AppState, f: Feat?): Modifier {
    if (f == null || f !in state.glowFeats) return this
    return this.drawWithContent {
        drawContent()
        val r = CornerRadius(8.dp.toPx())
        drawRoundRect(C.Lime.copy(alpha = .22f), cornerRadius = r)
        drawRoundRect(C.Lime, cornerRadius = r, style = Stroke(3.dp.toPx()))
    }
}

/** MM-P65: What the FAQ pops up and says what the new level opened. Nothing behind it takes a tap until it closes. */
@Composable
fun LevelUpCard(state: AppState) {
    val lv = state.levelUpShow
    if (lv <= 1) return
    val l = Levels.of(lv)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).pointerInput(Unit) { detectTapGestures { } }.tagged("levelup"),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 460.dp).padding(16.dp).background(C.Ink).border(3.dp, C.Lime).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FaqGuy(lv, size = 80.dp, talkMs = talkMsFor(l.line))
                Column(Modifier.weight(1f)) {
                    T("LEVEL $lv OF ${Levels.TOP}", size = 12.sp, color = C.Yellow, spacing = .1.em)
                    T(l.name.uppercase(), size = 26.sp, color = C.Lime, family = Stencil)
                }
            }
            T(l.line, size = 17.sp, color = C.Cream, weight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.padding(top = 10.dp, bottom = 12.dp))
            Btn("Show me", { state.closeLevelUp() }, on = true, onColor = C.Lime, tag = "levelup-ok", icon = "Go", modifier = Modifier.fillMaxWidth())
        }
    }
}

/** MM-P66: the lesson jars become the level meter: one jar per level, Skip ahead under them. */
@Composable
fun LevelJars(state: AppState) {
    val lv = state.learnLevel.coerceIn(1, Levels.TOP)
    val title = { id: String -> Tutorials.all.firstOrNull { it.id == id }?.title ?: id }
    Card(Modifier.fillMaxWidth().tagged("learn-levels")) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PanelHeading("Level $lv: ${Levels.of(lv).name}", modifier = Modifier.weight(1f))
                T("$lv of ${Levels.TOP}", size = 13.sp, color = C.Dim, family = Mono)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (l in Levels.ALL) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.fillMaxWidth().height(46.dp)) { levelJar(l.n <= lv, l.n == lv) }
                    T(l.name, size = 11.sp, color = if (l.n <= lv) C.Lime else C.Dim, lines = 1)
                }
            }
            T(Levels.toNext(lv, state.tutsDone, state.speedGuideDone, title), size = 14.sp, color = C.Cream,
                weight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
            if (lv < Levels.TOP && !state.huntMode)
                Btn("Skip ahead", { state.skipAhead() }, small = true, tag = "learn-skip", modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** One level jar: glass and a lid, full of slime once its level is open (the level you are on glows). */
private fun DrawScope.levelJar(full: Boolean, here: Boolean) {
    val w = size.width; val h = size.height
    val jw = minOf(w * .8f, h * .8f)
    val x0 = (w - jw) / 2f
    val glass = Size(jw, h * .78f)
    val r = CornerRadius(jw * .2f)
    drawRoundRect(Hw.Glass, topLeft = Offset(x0, h * .2f), size = glass, cornerRadius = r)
    if (full) drawRoundRect(if (here) C.Lime else C.Teal, topLeft = Offset(x0 + 2f, h * .2f + glass.height * .25f), size = Size(jw - 4f, glass.height * .75f - 2f), cornerRadius = r)
    drawRoundRect(Hw.MetalHi, topLeft = Offset(x0, h * .2f), size = glass, cornerRadius = r, style = Stroke(1.5.dp.toPx()))
    drawRoundRect(Hw.Brass, topLeft = Offset(x0 + jw * .1f, h * .06f), size = Size(jw * .8f, h * .14f), cornerRadius = CornerRadius(3.dp.toPx()))
}
