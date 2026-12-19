package com.tideclock.messmachine.ui

import androidx.compose.runtime.Composable
import com.tideclock.messmachine.AppState

/**
 * MM-P119's place in the Live tab (left empty on purpose by MM-P140): the delay test and the live monitoring switch
 * ("hear yourself through the pedals while you play") go here. It shows at the top of the pool, under the click, and
 * is meant to be filled by the P119 build; nothing else calls into it. When the delay test has a real number, set
 * `state.liveRoom.measuredDelayMs` so the pool can line takes up by it when Unplay cannot hear the beat (headphones).
 */
@Composable
fun LiveMonitorHook(@Suppress("UNUSED_PARAMETER") state: AppState) {
}
