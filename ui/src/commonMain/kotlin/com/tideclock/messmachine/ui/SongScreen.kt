package com.tideclock.messmachine.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Project

@Composable
fun SongScreen(state: AppState) {
    ScrollPane { SongBody(state) }
}

/** The song painter. Since Nov 22 it lives in the loop strip under the top bar (Tyler: bars are managed there). */
@Composable
fun SongBody(state: AppState) {
    val P = state.project
    val len = P.songLen()
    var steps = 0
    for (k in 0 until len) steps += if (P.song[k] >= 0) P.pats[P.song[k]].len else 16
    val secs = (steps * 60.0 / P.bpm / 4).toInt()
    Column(Modifier.tagged("song-body")) {
        // MM-P44 (Dec 9): Play loop and Play song moved to the strip's top right (SongPlayKeys, App.kt)
        Note(
            if (len == 0) "No bars yet"
            else "$len bars, about ${secs / 60}:${(secs % 60).toString().padStart(2, '0')} at ${P.bpm} BPM.",
            color = C.Yellow, modifier = Modifier.padding(bottom = 8.dp),
        )
        T("PAINT WITH", size = 12.sp, color = C.Dim, spacing = .1.em)
        // one row: the eight loops and Rest share the width (Nov 22: they used to wrap onto a second row)
        // MM-P251 (Dec 28): under 560 dp two rows (A to E, then F to H and Rest), so every brush is a thumb wide
        val brushRows = if (UiLook.widthDp < 560) listOf(0 until 5, 5 until Project.NSLOTS + 1) else listOf(0 until Project.NSLOTS + 1)
        Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in brushRows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in r) {
                    if (i < Project.NSLOTS) Btn(
                        Project.LETTERS[i].toString() + if (P.pats[i].used()) "" else "·", { state.brush = i },
                        on = state.brush == i, onColor = C.Letters[i], small = true, tight = true, modifier = Modifier.weight(1f),
                        icon = "Loop " + Project.LETTERS[i],
                    )
                    else Btn("Rest", { state.brush = -1 }, on = state.brush == -1, onColor = C.Cream, small = true, tight = true, modifier = Modifier.weight(if (brushRows.size > 1) 1f else 1.4f), icon = "Rest")
                }
                if (brushRows.size > 1 && r.count() < 5) Spacer(Modifier.weight((5 - r.count()).toFloat()))
            }
        }
        val playBar = if (state.playing && P.songMode) state.heardSong else -1
        val shown = minOf(Project.MAXSONG, maxOf(16, ((len + 8) / 8) * 8))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in 0 until shown / 8) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0 until 8) {
                        val i = r * 8 + c
                        val v = P.song[i]
                        val bg = if (v >= 0) C.Letters[v] else if (i < len) C.Card2 else C.Card
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .sticker(bg, shadow = if (i == playBar) 4.dp else 0.dp, border = if (i == playBar) 3.dp else 2.dp, borderColor = if (i == playBar) C.Cream else if (v >= 0) C.Black else C.Empty)
                                .tagged("bar-$i")
                                .tapOrHold(i, { state.paintSong(i) }, { if (!state.locked) state.barMenu = i }),
                            contentAlignment = Alignment.Center,
                        ) {
                            HoldMenu(state.barMenu == i, "Bar ${i + 1}", { state.barMenu = -1 }, listOf(
                                Triple("Clear this bar", "barmenu-clear") { state.clearBar(i) },
                                Triple("Put a bar in here", "barmenu-insert") { state.insertBar(i) },
                                Triple("Take this bar out", "barmenu-delete") { state.deleteBar(i) },
                            ), Family.Places)
                            if (v >= 0) T(Project.LETTERS[v].toString(), size = 16.sp, color = C.Ink, weight = FontWeight.Black)
                            else Note("${i + 1}", color = C.Empty, size = 10.sp)
                        }
                    }
                }
            }
        }
        Wrap(Modifier.padding(top = 14.dp)) {
            Btn("Rough it in", { state.songFromLoops() }, small = true, tag = "rough")
            Btn("Share the song", { state.bounce(true, 1) }, small = true, enabled = len > 0, tag = "share-song")
            Btn("Clear the song", { state.clearSong() }, small = true, enabled = len > 0, tier = Tier.Danger, icon = "Clear song")
        }
    }
}


/** MM-P44 (Dec 9): Play loop (a snake on its own tail) and Play song (a centipede), top right of Song mode. */
@Composable
fun SongPlayKeys(state: AppState) {
    val P = state.project
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn("Play loop", { state.setSongMode(false) }, on = !P.songMode, onColor = C.Teal, small = true, tight = true, tag = "song-play-loop", icon = "Play loop")
        Btn("Play song", { state.setSongMode(true) }, on = P.songMode, onColor = C.Pink, small = true, tight = true, tag = "song-play-song", icon = "Play song")
    }
}
