package com.tideclock.messmachine.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Overlay

/**
 * MM-P201 (Dec 23): Settings, Sound and speed. Rec trim: hits are written this much earlier than their touch reached the
 * app (the screen's own delay and how you play against what you hear). Five steps a tap; Tap along's result is offered
 * as the trim once it has run.
 */
@Composable
fun RecTrimRow(state: AppState) {
    val lat = state.latency
    Column(Modifier.fillMaxWidth().tagged("set-rectrim")) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            val t = lat.trimMs
            T("Rec trim: " + (if (t == 0) "none" else if (t > 0) "$t ms earlier" else "${-t} ms later"), size = 14.sp, color = C.Cream, lines = 1, modifier = Modifier.weight(1f))
            Btn("Later", { lat.setTrim(lat.trimMs - 5) }, small = true, tight = true, tag = "rectrim-later", enabled = lat.trimMs > com.tideclock.messmachine.Latency.TRIM_MIN)
            Btn("Earlier", { lat.setTrim(lat.trimMs + 5) }, small = true, tight = true, tag = "rectrim-earlier", enabled = lat.trimMs < com.tideclock.messmachine.Latency.TRIM_MAX)
        }
        val sug = lat.suggestedTrim()
        if (sug != null && sug != lat.trimMs) {
            Btn("Use tap along: $sug ms", { lat.setTrim(sug); state.say("Rec trim set to $sug ms from Tap along.") }, small = true, tag = "rectrim-along")
        } else if (sug == null) {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Note("Run Tap along in Latency to get a number for it.", modifier = Modifier.weight(1f))
                Btn("Latency", { state.overlay = Overlay.AudioCheck }, small = true, tight = true, tag = "rectrim-test")
            }
        }
    }
}

/**
 * MM-P201, MM-P202: the Latency sheet's chain card: where the output delay goes (ring, AAudio's buffer, the phone), how the
 * buffers started and grew, how the writer woke, what Rec goes by, and the speaker tests kept per route.
 */
@Composable
fun ChainCard(state: AppState, chain: String) {
    Card(Modifier.fillMaxWidth().padding(bottom = 14.dp).tagged("check-chain")) {
        // MM-DS6 (Dec 28): the readouts stay shut until asked for (they read as a wall of debug text on the sheet)
        DetailsDrawer("Where the time goes", "check-chain") {
            Column {
                if (chain.isNotEmpty()) T(chain, size = 13.sp, weight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
                // Fix list E4: one readout a line (the Nov 22 rule: no explanation sentences on a sheet)
                for ((i, l) in state.latency.lines().withIndex()) T(l, size = 13.sp, color = C.Cream, weight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.padding(top = if (i == 0) 6.dp else 2.dp))
            }
        }
    }
}
