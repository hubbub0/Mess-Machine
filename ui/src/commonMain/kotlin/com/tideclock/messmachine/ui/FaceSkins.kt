package com.tideclock.messmachine.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.FaceState
import kotlin.math.PI
import kotlin.math.sin

/*
 * MM-P181 (Dec 22): the Face's skins, Classic plus four faces. MM-P234 (Dec 24): the four are now Tyler's approved
 * drawings, exactly: Shed Head (thatch, crosshair eyes, a slatted tooth rack wider than his head, cables into a collar),
 * Runny (leaking ringed eyes, bow-tie nose plate, black moustache, drool), Door Mouth (one huge spiral eye and a
 * peephole, a spiked door of a mouth, a striped tongue to strum) and Root Egg (cracked egg, a burst eye in the broken
 * hole, moss moustache, roots). FaceArt.kt draws them; FaceArtData.kt holds where each part sits.
 *
 * Every skin has every part and every part works the same (FaceState does the playing): only where a part sits and how
 * it looks change. Each skin keeps its own sounds (the mess's `face` maps).
 */
object FaceSkins {
    /** The touch areas of a drawn skin for n notes a row, or null for Classic. */
    fun zones(skin: String, n: Int): List<FaceLayout.Zone>? = FaceArt.zones(skin, n)
}

/** What a skin's drawing reads: the face's state, where it sits, and the pen. */
internal class SkinCtx(val state: AppState, val f: FaceState, val fit: FaceLayout.Fit, val n: Int, val held: List<String>, val tm: TextMeasurer,
                       val numFont: FontFamily?, val zones: List<FaceLayout.Zone>) {
    val now = state.nanoTime()
    val sec = (now % 600_000_000_000L) / 1e9f
    val s = fit.s
    val pen = (s * .48f).coerceAtLeast(1.5f)
    fun p(u: Float, v: Float) = fit.p(u, v)
    fun age(key: String): Float = f.hitAt[key]?.let { (now - it) / 1e9f } ?: 99f
    fun decay(key: String, len: Float) = (1f - age(key) / len).coerceIn(0f, 1f)
}

internal fun O(x: Float, y: Float) = Offset(x, y)

/** The skin on screen draws itself (the picture comes from FaceScreen, which loads it). */
internal fun DrawScope.drawSkin(skin: String, state: AppState, f: FaceState, fit: FaceLayout.Fit, n: Int, held: List<String>, tm: TextMeasurer, numFont: FontFamily?,
                                zones: List<FaceLayout.Zone>, img: ImageBitmap?) {
    val sk = FaceArt.of(skin) ?: return
    val c = SkinCtx(state, f, fit, n, held, tm, numFont, zones)
    val dip = sin(faceKick(f, c.now) * PI.toFloat()) * 1f * c.s
    translate(top = dip) { drawArtSkin(c, sk, img, skin) }
}
