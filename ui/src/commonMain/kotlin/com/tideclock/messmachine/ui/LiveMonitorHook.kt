package com.tideclock.messmachine.ui

import androidx.compose.runtime.Composable
import com.tideclock.messmachine.AppState

/**
 * MM-P119's place in the Live tab (MM-P140 left it for it): the delay test and Hear me live (LivePlayPanel, VoiceUi.kt),
 * at the top of the pool under the click. The pool lines takes up by the test's number when Unplay cannot hear the
 * beat (LiveRoom.measuredDelayMs reads it from Vocal). While live play is on, Rec in the Pedal Station and Vox keeps
 * what you hear live.
 */
@Composable
fun LiveMonitorHook(state: AppState) {
    LivePlayPanel(state)
}
