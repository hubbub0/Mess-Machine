package com.tideclock.messmachine.ui

import com.tideclock.messmachine.platform.fmt

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.Overlay
import kotlinx.coroutines.delay

/**
 * Latency (MM-1, SE-3): what the phone adds between a tap and the sound. The live numbers, a pad to tap,
 * a speaker test that times clicks with the mic, and what live grain costs with a way to bake it away.
 * Every note carries the same numbers.
 */
@Composable
fun AudioCheckScreen(state: AppState) {
    var live by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var taps by remember { mutableIntStateOf(0) }
    var chain by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        do {
            val a = state.audio
            // MM-P202: the whole chain line (what the notes carry), read here so the sheet shows the same words
            chain = (a as? com.tideclock.messmachine.platform.AudioChain)?.chainText() ?: ""
            live = rightNowRows(state)
            if (!UiFlags.testing) delay(500)
        } while (!UiFlags.testing)
    }
    val mic = rememberAsk(Perm.MIC) { ok ->
        if (ok) state.runSpeakerTest() else state.say("The speaker test needs the mic. You can allow it in the phone's settings for Mess Machine.")
    }
    ScrollPane(hPad = 14.dp, vPad = 0.dp) {
        Card(Modifier.fillMaxWidth().padding(bottom = 14.dp).tagged("check-live")) {
            Column {
                PanelHeading("RIGHT NOW")
                // MM-DS10 (Dec 29): in the panel look each line is a row in this well, the label in the plain face on the left
                // and the value in amber LCD digits on the right (the outlined amber box is gone). Classic keeps its text.
                if (UiLook.panel) Column(Modifier.padding(top = 6.dp).fillMaxWidth().testTag("check-live-rows")) {
                    for ((k, v) in live) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("check-live-row"), verticalAlignment = Alignment.CenterVertically) {
                        T(k.substringBefore(" ("), size = 13.sp, weight = FontWeight.Medium, lines = 1, modifier = Modifier.padding(end = 12.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            T(v, size = 13.sp, color = Hw.Amber, family = Lcd, weight = FontWeight.Normal)
                        }
                    }
                } else T(rightNowText(live), size = 14.sp, weight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
            }
        }
        ChainCard(state, chain)
        Card(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
            Column {
                PanelHeading("1. TAP")
                Box(
                    Modifier.fillMaxWidth().height(110.dp).let { if (UiLook.panel) it.bakelite(false, Hw.Amber, false, lamped = false) else it.sticker(C.Card2) }.tagged("check-pad")
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val d = awaitFirstDown(requireUnconsumed = false)
                                d.consume()
                                state.noteTouch(d.uptimeMillis)
                                state.checkClick()
                                taps++
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { T(if (taps == 0) "TAP HERE" else "$taps", size = 22.sp, color = if (UiLook.panel) Hw.Engrave else C.Cream, family = if (UiLook.panel) Stencil else Archivo) }
                val t = state.touchMs()
                if (taps > 0) T("Touch to app: ${if (t >= 0) "$t ms" else "no taps yet"}. Last click waited ${fmt(state.engine.lastHitWaitNanos / 1e6, 1)} ms for the next block.",
                    size = 15.sp, weight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
            }
        }
        TapAlongCard(state)
        Card(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
            Column {
                PanelHeading("3. SPEAKER TEST")
                Btn("Run the speaker test", {
                    if (mic.granted) state.runSpeakerTest()
                    else mic.ask()
                }, small = true, tag = "check-speaker", enabled = state.speakerNote != "Listening...")
                if (state.speakerNote.isNotEmpty()) T(state.speakerNote, size = 15.sp, weight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                // MM-P201: a good result is kept for the route it ran on, and the pool lines takes up by it
                if (state.speakerMs > 0 && state.speakerNote != "Listening...") Note("Kept for " + state.latency.lastSpeakerRoute.ifEmpty { "this output" } + ": the pool lines takes up by it.", modifier = Modifier.padding(top = 4.dp))
                val t = state.touchMs()
                if (state.speakerMs >= 0 && t >= 0) T("Tap to sound, about ${t + state.speakerMs.toInt()} ms (plus the screen's own scan, which no app can see).",
                    size = 15.sp, color = C.Teal, weight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Card(Modifier.fillMaxWidth().padding(bottom = 14.dp).tagged("check-light")) {
            Column {
                PanelHeading("4. KEEP IT LIGHT")
                val toBake = state.grainPadsToBake()
                val baked = state.project.kit.filter { it.isNotEmpty() }.toSet().count { state.project.edit(it).bake }
                T("Live grain voices now: ${state.engine.grainVoices()}. Sounds baked: $baked" + if (state.baking.isNotEmpty()) " (baking ${state.baking.size})" else "",
                    size = 15.sp, weight = FontWeight.Medium)
                if (toBake.isEmpty()) Note("No pad has needed live grain yet this session.", modifier = Modifier.padding(top = 6.dp))
                else {
                    T("Played with live grain: " + toBake.joinToString(", ") { "pad ${it + 1} (${state.lib.titleOf(state.project.kit[it])})" }, size = 15.sp, weight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
                    Btn("Bake them", { state.bakePads(toBake) }, small = true, tag = "check-bake")
                }
            }
        }
        // MM-P242 (Dec 28): one tap runs the speaker test and 60 seconds of play, then sends the numbers as a note
        Card(Modifier.fillMaxWidth().padding(bottom = 14.dp).tagged("check-phone")) {
            Column {
                PanelHeading("PHONE CHECK")
                Btn("Run the phone check", {
                    if (mic.granted) state.phoneCheck() else mic.ask()
                }, small = true, tag = "check-phone-run", enabled = !state.phoneCheckRunning)
                if (state.phoneCheckLine.isNotEmpty()) T(state.phoneCheckLine, size = 15.sp, weight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
            }
        }
        Btn("Save as a note", {
            state.saveNote("tuning", "audio check", state.audioCheckSummary(), false)
            state.overlay = Overlay.Notes
        }, tag = "check-save")
        T(" ", size = 30.sp)
    }
}

/**
 * Tap along (Nov 29): eight clicks, one every 0.6 s; tap with each one as you hear it. Each tap is matched to the click
 * it follows, the first two are left out (finding the beat), and the middle of the rest is how long a tap takes to be
 * heard. Needs no mic, so it works where the speaker test cannot (the web build in a locked frame).
 */
@Composable
private fun TapAlongCard(state: AppState) {
    var run by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var beat by remember { mutableIntStateOf(-1) }
    val sent = remember { ArrayList<Long>() }
    val lags = remember { ArrayList<Long>() }
    LaunchedEffect(run) {
        if (run == 0) return@LaunchedEffect
        running = true; sent.clear(); lags.clear()
        for (k in 0 until 8) {
            sent += state.nowMs()
            state.checkClick()
            beat = k
            delay(600)
        }
        delay(400)
        running = false; beat = -1
        val use = lags.drop(2).sorted()
        state.tapAlongMs = if (use.size >= 3) use[use.size / 2].toInt() else -1
        state.say(if (use.size >= 3) "Tap along: about ${state.tapAlongMs} ms from tap to sound." else "Tap along: tap with at least five of the eight clicks, then try again.")
    }
    Card(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Column {
            PanelHeading("2. TAP ALONG")
            T("Eight clicks. Tap the box with each one, as you hear it.", size = 15.sp, weight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            Box(
                Modifier.fillMaxWidth().height(90.dp).let { if (UiLook.panel) it.bakelite(running, Hw.Amber, false, lamped = running) else it.sticker(if (running) C.Card2 else C.Card) }.tagged("check-along")
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val d = awaitFirstDown(requireUnconsumed = false)
                            d.consume()
                            if (!running) { run++; return@awaitEachGesture }
                            val now = state.nowMs()
                            // the click this tap follows: the last one sent before it, if it was within half a second
                            val last = sent.lastOrNull { it <= now }
                            if (last != null && now - last < 500) lags += now - last
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { T(if (running) "TAP  ${beat + 1} / 8" else if (state.tapAlongMs >= 0) "AGAIN" else "START", size = 22.sp, color = if (UiLook.panel) Hw.Engrave else C.Cream, family = if (UiLook.panel) Stencil else Archivo) }
            if (state.tapAlongMs >= 0) T("Tap to sound: about ${state.tapAlongMs} ms. Under 50 feels instant; over 100 feels late.",
                size = 15.sp, color = C.Teal, weight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
            // MM-P201: offered as the Rec trim (Settings, Sound and speed)
            state.latency.suggestedTrim()?.let { sug ->
                if (sug != state.latency.trimMs) Btn("Use $sug ms as the Rec trim", { state.latency.setTrim(sug); state.say("Rec trim set to $sug ms. Change it in Settings, Sound and speed.") }, small = true, tag = "check-trim")
                else Note("Rec trim is $sug ms (Settings, Sound and speed).", modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/**
 * MM-DS10 (Dec 29): Latency's Right now as (label, value) pairs, nine of them. [rightNowText] joins them back into the
 * same nine "label: value" lines the box showed before, word for word.
 */
fun rightNowRows(state: AppState): List<Pair<String, String>> {
    val a = state.audio
    return listOf(
        "Buffer" to "${a.bufferFrames} frames, ${fmt(a.ms(a.bufferFrames), 1)} ms at ${state.rate} Hz", // format-ok: numbers only
        "Output (Android's clock)" to (if (a.outputMs >= 0) "${fmt(a.outputMs, 0)} ms" else "measuring"),
        "Sound engine" to a.loadText(),
        "Dropouts" to "${a.underruns}, buffer grown ${a.grown}, given back ${a.shrunk}",
        "Steady CPU" to "${a.cpuHint}",
        "Sound out through" to "${a.path}",
        "Fast audio path" to "${a.fastPath}",
        "Screen" to state.uiPerf.ifEmpty { "measuring" },
        "Long blocks" to a.longBlocksText(3),
    )
}

fun rightNowText(rows: List<Pair<String, String>>): String = rows.joinToString("\n") { (k, v) -> "$k: $v" }
