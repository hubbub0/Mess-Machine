package com.tideclock.messmachine.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/*
 * MM-DS4 (Dec 28, the design sweep): the parts that were stock Android (drop-down lists, text boxes) drawn as parts of
 * the machine. They behave as before; only the drawing changed.
 */

/** A tray along the bottom of the screen, wherever its key is: a thumb reaches it on a Fold. */
private class TrayPosition(private val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0)
        val y = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(0)
        return IntOffset(x, y)
    }
}

/**
 * A list to pick from, as a tray of panel keys that comes up from the bottom (it was the stock drop-down list). Tap
 * outside it, or Back, to close it.
 */
@Composable
fun PanelMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (!expanded) return
    val margin = with(LocalDensity.current) { 28.dp.roundToPx() }
    Popup(popupPositionProvider = remember(margin) { TrayPosition(margin) }, onDismissRequest = onDismissRequest, properties = PopupProperties(focusable = true)) {
        Column(
            modifier.widthIn(min = 240.dp, max = 440.dp).heightIn(max = 470.dp).trayFrame().padding(6.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp), content = content,
        )
    }
}

/** One key of a [PanelMenu]: its drawing if it has one, then its words. */
@Composable
fun PanelMenuItem(text: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null, enabled: Boolean = true) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    Row(
        modifier.fillMaxWidth().heightIn(min = 46.dp)
            .then(if (UiLook.panel) Modifier.bakelite(false, Hw.Amber, pressed && enabled, lamped = false, stitches = false) else Modifier.background(if (pressed) C.Card2 else Color.Transparent))
            .alpha(if (enabled) 1f else .45f)
            .clickable(src, indication = null, enabled = enabled, onClick = onClick)
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp + (if (UiLook.panel) UiLook.lip else 0.dp)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        leadingIcon?.invoke()
        text()
    }
}

/** The well a [PlateField] sits in: milled into the plate, a brass rule round it that turns amber while you type. */
fun Modifier.writingPlate(focused: Boolean): Modifier = this.drawBehind {
    val r = CornerRadius(5.dp.toPx())
    if (UiLook.panel) {
        drawRoundRect(Color(0xFF100E0C), cornerRadius = r)
        drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .6f), Color.Transparent), endY = 9.dp.toPx()), cornerRadius = r)
        drawRoundRect(if (focused) Hw.Amber else Hw.Brass.copy(alpha = .7f), cornerRadius = r, style = Stroke(1.5.dp.toPx()))
    } else {
        drawRoundRect(C.Well, cornerRadius = r)
        drawRoundRect(if (focused) C.Yellow else C.Cream, cornerRadius = r, style = Stroke(2.dp.toPx()))
    }
}

/**
 * A place to type, as a writing plate set into the panel (it was the stock outlined text box). [colors] and [shape] are
 * taken and ignored, so a screen cannot dress one field differently from the rest.
 */
@Composable
fun PlateField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, singleLine: Boolean = false,
    placeholder: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = TextStyle(color = C.Cream, fontFamily = Archivo, fontSize = 15.sp),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    @Suppress("UNUSED_PARAMETER") colors: Any? = null, @Suppress("UNUSED_PARAMETER") shape: Any? = null,
    /** a line under the plate (a knob's range) */
    supportingText: (@Composable () -> Unit)? = null,
) {
    if (supportingText != null) {
        Column(modifier) {
            PlateField(value, onValueChange, Modifier.fillMaxWidth(), singleLine, placeholder, textStyle, keyboardOptions, visualTransformation)
            Box(Modifier.padding(top = 4.dp, start = 4.dp)) { supportingText() }
        }
        return
    }
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value, onValueChange = onValueChange, singleLine = singleLine, textStyle = textStyle,
        keyboardOptions = keyboardOptions, visualTransformation = visualTransformation,
        cursorBrush = SolidColor(if (UiLook.panel) Hw.Amber else C.Yellow),
        modifier = modifier.onFocusChanged { focused = it.isFocused }.heightIn(min = 48.dp).writingPlate(focused),
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                if (value.isEmpty()) placeholder?.invoke()
                inner()
            }
        },
    )
}

/** MM-DS5 (Dec 28): a pick-one group from (value, word) pairs, drawn as the one selector bank (the milled [PickSlider]). */
@Composable
fun <V> PickOne(options: List<Pair<V, String>>, picked: V?, tagOf: (V) -> String, modifier: Modifier = Modifier, tag: String? = null,
                enabled: Boolean = true, onPick: (V) -> Unit) {
    PickSlider(options.map { it.second to null }, options.indexOfFirst { it.first == picked }, { i -> options.getOrNull(i)?.let { onPick(it.first) } }, modifier,
        tags = options.map { tagOf(it.first) }, tag = tag, enabled = enabled, icons = false)
}
