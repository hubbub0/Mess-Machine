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
    Canvas(modifier.fillMaxWidth().height(4.dp)) { drawPrint(p.first, p.second) }
}

/** The bar's fractions: length 0..1 from 0.05 s to 8 s, place 0..1 from 60 Hz to 8 kHz (both on a log scale). */
fun printFractions(seconds: Double, centroid: Double): Pair<Float, Float> {
    val lenF = (ln(seconds.coerceIn(.05, 8.0) / .05) / ln(160.0)).toFloat()
    val cenF = (ln(centroid.coerceIn(60.0, 8000.0) / 60.0) / ln(8000.0 / 60.0)).toFloat()
    return lenF to cenF
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPrint(seconds: Double, centroid: Double) {
    val (lenF, cenF) = printFractions(seconds, centroid)
    val w = size.width * (.12f + .5f * lenF)
    val x0 = (size.width * cenF - w / 2).coerceIn(0f, size.width - w)
    val r = CornerRadius(size.height / 2)
    drawRoundRect(Color.Black.copy(alpha = .35f), cornerRadius = r)
    drawRoundRect(lerp(Color(0xFFFF4A2E), Color(0xFFB6FF3B), lenF), topLeft = Offset(x0, 0f), size = Size(w, size.height), cornerRadius = r)
}
