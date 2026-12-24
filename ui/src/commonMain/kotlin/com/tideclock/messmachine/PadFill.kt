package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.platform.Settings

/**
 * MM-P203 (Dec 23, Tyler: "approved as a setting ... if you are trying to have things lower below and they get very wide,
 * you can lose that vertical access ... have a setting to turn it off"): Medium pads grow into the free room under them.
 * On out of the box; Settings, Look, "Pads grow into free room" turns it off. AppState owns one (state.padFill); the
 * sizes are worked out in ui/PadsScreen.kt `padFillSize`.
 */
class PadFill(private val app: AppState, private val prefs: Settings) {
    var on by mutableStateOf(prefs.getBoolean(KEY, true))
        private set

    fun switch(v: Boolean = !on) {
        on = v
        prefs.edit().putBoolean(KEY, v).apply()
        app.notes.trail("pads fill ${if (v) "on" else "off"}")
    }

    companion object {
        private const val KEY = "padFill"
        /** How much taller than wide a pad may grow (Tyler's card: "up to about 1.4 x width"). */
        const val TALL = 1.4f
        /** On a wide screen (the open Fold) the grid stops at this share of the width, so the middle stays in reach. */
        const val WIDE_SHARE = .88f
        /** And never wider than this many real dp. */
        const val WIDE_MAX = 640f
    }
}
