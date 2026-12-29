package com.tideclock.messmachine

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.tideclock.messmachine.engine.Project

/**
 * Dec 28 (MM-P246): one frame of Share as a clip. A 720 x 1280 picture: one of Tyler's monster drawings on the app's dark
 * ground, gently breathing on the beat, and a 4 x 4 grid of the bank's pads underneath that light up as their hits play,
 * with a thin bar for where the loop is. Drawn in common code, so every platform that can encode video gets the same clip.
 */
class ClipDraw(private val art: ImageBitmap, private val p: Project, bank: Int, private val stepSec: Double) {
    companion object { const val W = 720; const val H = 1280 }
    private val bmp = ImageBitmap(W, H)
    private val canvas = Canvas(bmp)
    private val scope = CanvasDrawScope()
    private val pat = p.pat()
    private val pads = (0 until 16).map { bank * 16 + it }
    private val keys = pads.map { p.kit.getOrNull(it) ?: "" }
    private val ground = Color(0xFF15121A)
    private val padOff = Color(0xFF2B2533)
    private val lit = listOf(Color(0xFFB6F04A), Color(0xFFFF5AA8), Color(0xFF41D9C5), Color(0xFFFFC23D))

    /** How bright pad [i] is at step [step] with [frac] of the step gone: 1 on its hit, fading over about a quarter note. */
    private fun glow(i: Int, step: Int): Float {
        val k = keys[i]; if (k.isEmpty()) return 0f
        for (back in 0..3) { val j = ((step - back) % pat.len + pat.len) % pat.len; if (pat.step(k, j) || pat.hasNoteAt(k, j)) return 1f - back * .28f }
        return 0f
    }

    fun frame(t: Double, out: IntArray) {
        val stepF = t / stepSec
        val step = stepF.toInt() % pat.len
        val beat = (stepF % 4.0) / 4.0
        scope.draw(Density(1f), LayoutDirection.Ltr, canvas, Size(W.toFloat(), H.toFloat())) {
            drawRect(ground)
            // the drawing: top 62% of the frame, swelling 2% on each beat
            val pulse = 1f + .02f * (1f - beat.toFloat()) * (1f - beat.toFloat())
            val box = H * .62f
            val sc = minOf(W * .86f / art.width, box * .92f / art.height) * pulse
            val aw = (art.width * sc).toInt(); val ah = (art.height * sc).toInt()
            drawImage(art, IntOffset.Zero, IntSize(art.width, art.height), IntOffset((W - aw) / 2, ((box - ah) / 2).toInt() + 30), IntSize(aw, ah))
            // the pads
            val gap = 14f; val top = box + 40f; val side = (W - 80f - gap * 3) / 4f
            for (i in 0 until 16) {
                val x = 40f + (i % 4) * (side + gap); val y = top + (i / 4) * (side * .62f + gap)
                val g = glow(i, step)
                drawRoundRect(padOff, Offset(x, y), Size(side, side * .62f), CornerRadius(14f))
                if (g > 0f) drawRoundRect(lit[i / 4].copy(alpha = g.coerceIn(0f, 1f)), Offset(x, y), Size(side, side * .62f), CornerRadius(14f))
            }
            // where the loop is
            val f = ((stepF % pat.len) / pat.len).toFloat()
            drawRect(Color(0xFF3A3343), Offset(40f, H - 60f), Size(W - 80f, 8f))
            drawRect(Color(0xFFFFC23D), Offset(40f, H - 60f), Size((W - 80f) * f, 8f))
        }
        bmp.readPixels(out, 0, 0, W, H)
    }
}
