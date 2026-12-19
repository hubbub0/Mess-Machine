package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.platform.MainThread
import com.tideclock.messmachine.platform.Settings

/** MM-P142 (Dec 19): the Padiano's Teeth look. AppState owns one of these (state.face). */
class FaceState(private val app: AppState, private val prefs: Settings, @Suppress("unused") private val main: MainThread) {
    /** MM-P142: the Padiano drawn as teeth. Off by default, kept on the phone. */
    var teeth by mutableStateOf(prefs.getBoolean("padTeeth", false))
        private set
    fun switchTeeth(v: Boolean = !teeth) { teeth = v; prefs.edit().putBoolean("padTeeth", v).apply(); app.notes.trail("padiano teeth ${if (v) "on" else "off"}") }
}
