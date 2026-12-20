package com.tideclock.messmachine.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState

/**
 * MM-P119's place in the Live tab (MM-P140 left it for it): the delay test and Hear me live (LivePlayPanel, VoiceUi.kt),
 * at the top of the pool under the click. The pool lines takes up by the test's number when Unplay cannot hear the
 * beat (LiveRoom.measuredDelayMs reads it from Vocal). While live play is on, Rec in the Pedal Station and Vox keeps
 * what you hear.
 *
 * MM-P160 (Dec 19 critical review): live play needs wired headphones, so until they are in, the panel folds to one
 * line. It opens by itself when wired (or USB) headphones go in, while live play is on or a test runs, or with a tap
 * on the line. The panel's insides are LivePlayPanel's, as they were.
 */
@Composable
fun LiveMonitorHook(state: AppState) {
    val v = state.vocal
    // where the sound goes, asked once a second while the pool shows (plugging headphones in opens the panel)
    val route by androidx.compose.runtime.produceState(v.route()) { while (true) { value = v.route(); if (UiFlags.testing) break; kotlinx.coroutines.delay(1000) } }
    val wired = route == "wired" || route == "usb"
    if (wired || v.liveOn || v.testing || state.liveRoom.liveFoldOpen) { LivePlayPanel(state); return }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp).sticker(C.Well, radius = 8.dp, shadow = 0.dp, border = 1.dp, borderColor = C.Dim)
        .clickable(onClickLabel = "Open Hear yourself live") { state.liveRoom.liveFoldOpen = true }.tagged("live-fold").padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T("Plug in wired headphones to play live", size = 13.sp, color = C.Cream, weight = FontWeight.Medium, lines = 1, modifier = Modifier.weight(1f))
        T("▸", size = 14.sp, color = C.Dim)
    }
}
