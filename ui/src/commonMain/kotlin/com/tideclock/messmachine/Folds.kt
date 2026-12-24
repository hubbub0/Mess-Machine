package com.tideclock.messmachine

import androidx.compose.runtime.mutableStateMapOf
import com.tideclock.messmachine.platform.Settings

/**
 * MM-P163 and MM-P164 (Dec 20, Tyler: "the padiano menu and quite a few other menus could really use a fold option"):
 * which sheets are folded. Folded, a sheet is one slim line (its name and its most-used key) with the fold tab; the
 * rest of its space goes to what it sits over (the Padiano's keys, the pads, the loop). One switch per sheet, not per
 * pad: every Padiano folds together, kept on the phone. AppState owns one of these (state.folds); the tab and the
 * strip are ui/Fold.kt.
 */
class Folds(private val app: AppState, private val prefs: Settings) {
    /** The sheets that fold, by the name their pref and their tab's tag use. */
    companion object {
        const val PADIANO = "padiano"
        const val SYNTH = "synth"
        const val SAMPLE = "sample"
        const val EDIT = "edit"
        const val PEDALS = "pedals"
        const val VOX = "vox"
        const val PACK = "pack"
        /** MM-P210: the one settings tray (every hold's settings land there) */
        const val TRAY = "tray"
        val ALL = listOf(PADIANO, SYNTH, SAMPLE, EDIT, PEDALS, VOX, PACK, TRAY)
        private const val KEY = "folds"
    }

    private val on = mutableStateMapOf<String, Boolean>().apply {
        for (s in prefs.getStringSet(KEY, emptySet()).orEmpty()) if (s in ALL) put(s, true)
    }

    fun folded(sheet: String): Boolean = on[sheet] == true

    fun switch(sheet: String, v: Boolean = !folded(sheet)) {
        if (v) on[sheet] = true else on.remove(sheet)
        prefs.edit().putStringSet(KEY, on.filterValues { it }.keys.toSet()).apply()
        app.notes.trail("fold $sheet ${if (v) "folded" else "open"}")
    }
}
