package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.tideclock.messmachine.AppState
import kotlin.math.ln

/**
 * MM-P97 (Tyler's go, Dec 16: "indicates duration... and what spectrum the sound is in"): a sound's fingerprint, a thin
 * bar. Its length is the sound's length (short and red to long and green), and where it sits runs low (left) to high
 * (right) by where most of the sound's energy is. On pads, mixer strips and Sounds rows. Nothing while unmeasured.
 */
@Composable
fun Fingerprint(state: AppState, key: String?, modifier: Modifier = Modifier) {
    val p = state.printOf(key) ?: return
    // MM-P138 (Dec 18): 6 dp, up from 4, so it reads in the mixer and the Sounds list too
    Canvas(modifier.fillMaxWidth().height(6.dp)) { drawPrint(p.first, p.second) }
}

/** The bar's fractions: length 0..1 from 0.05 s to 8 s, place 0..1 from 60 Hz to 8 kHz (both on a log scale). */
fun printFractions(seconds: Double, centroid: Double): Pair<Float, Float> {
    val lenF = (ln(seconds.coerceIn(.05, 8.0) / .05) / ln(160.0)).toFloat()
    val cenF = (ln(centroid.coerceIn(60.0, 8000.0) / 60.0) / ln(8000.0 / 60.0)).toFloat()
    return lenF to cenF
}

/** The length colour: red for a short sound to green for a long one. */
fun printColor(lenF: Float): Color = lerp(Color(0xFFFF4A2E), Color(0xFFB6FF3B), lenF)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPrint(seconds: Double, centroid: Double) {
    val (lenF, cenF) = printFractions(seconds, centroid)
    val w = size.width * (.12f + .5f * lenF)
    val x0 = (size.width * cenF - w / 2).coerceIn(0f, size.width - w)
    val r = CornerRadius(size.height / 2)
    drawRoundRect(Color.Black.copy(alpha = .35f), cornerRadius = r)
    drawRoundRect(printColor(lenF), topLeft = Offset(x0, 0f), size = Size(w, size.height), cornerRadius = r)
}

/**
 * MM-P138 (Tyler's go, Dec 18: "coloration to indicate length and... what spectrum"): on a pad the fingerprint is the
 * pad's whole bottom band, not a hairline. The band takes the length colour (red short to green long); inside it a solid
 * bar as long as the sound is long (a short sound, a short bar), sitting low left to high right by where its sound sits.
 * [band] is the band's height; [corner] the pad's own corner, so the band follows the pad's rounded bottom.
 */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPrintBand(seconds: Double, centroid: Double, band: Float, corner: CornerRadius) {
    val (lenF, cenF) = printFractions(seconds, centroid)
    val col = printColor(lenF)
    val top = size.height - band
    val pad = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, corner)) }
    clipPath(pad) {
        drawRect(Color.Black.copy(alpha = .55f), topLeft = Offset(0f, top), size = Size(size.width, band))
        drawRect(col.copy(alpha = .3f), topLeft = Offset(0f, top), size = Size(size.width, band))
        // a hairline above it, so the band reads as its own strip on any pad colour
        drawRect(Color.Black.copy(alpha = .7f), topLeft = Offset(0f, top - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
        val inset = band * .2f
        val w = (size.width - inset * 2) * (.14f + .56f * lenF)
        val x0 = (inset + (size.width - inset * 2) * cenF - w / 2).coerceIn(inset, size.width - inset - w)
        drawRoundRect(col, topLeft = Offset(x0, top + inset), size = Size(w, band - inset * 2), cornerRadius = CornerRadius((band - inset * 2) / 2))
    }
}
