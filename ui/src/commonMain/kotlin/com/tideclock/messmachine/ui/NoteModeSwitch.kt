package com.tideclock.messmachine.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tideclock.messmachine.AppState

/**
 * MM-P25 (Dec 7, Tyler approved): one Notes / In key / Chords switch, the same setting on every Padiano and on the
 * Roll. Notes: every key one note, all twelve. In key: one note a key, the keys and rows out of the key hidden. Chords:
 * each key plays its chord (the chord set picked in the key panel). Play colour (pink), as a pick-one slider.
 * tags: one per stop, in the order Notes, In key, Chords.
 */
@Composable
fun NoteModeSwitch(state: AppState, tags: List<String>, modifier: Modifier = Modifier, tag: String? = null, slim: Boolean = false, icons: Boolean = true, wrap: Boolean = true) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    val modes = listOf("notes", "inkey", "chords")
    PickSlider(
        listOf("Notes" to "Notes mode", "In key" to "In key mode", "Chords" to "Chords"),
        modes.indexOf(state.noteMode).coerceAtLeast(0),
        { state.pickNoteMode(modes[it]) },
        modifier,
        tags = tags,
        tag = tag,
        onColor = C.Pink,
        slim = slim,
        icons = icons,
        wrap = wrap,
        // MM-P84 (Dec 16): the piano pictures, with and without black keys
    )
}
