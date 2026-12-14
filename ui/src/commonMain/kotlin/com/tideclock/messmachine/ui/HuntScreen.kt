package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Hunt
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

/*
 * MM-P78 (Dec 13, Tyler accepted the design review): the Hunt sheet. Your level and what it opens next, capture,
 * your cards, and the jar keepers. A mimic battle: the keeper plays a one-bar phrase on its jar's sounds, four beats
 * count you in, and you answer on four big pads holding your cards. Scored on the same steps on the same pad (one step
 * either way counts); 60 wins. Hunt's rules are in core/engine/Hunt.kt.
 */

/** The four sounds a keeper plays: the first four of its jar, in a fixed order. */
fun keeperTeam(state: AppState, keeper: Int): List<String> {
    val cab = Hunt.KEEPERS[keeper].cab
    return state.lib.inCab(cab).map { it.key }.sortedBy { (it.hashCode() * 31 + keeper) and 0x7fffffff }.take(4)
}

/** Your four battle cards: what sits on pads 1 to 4 when you own it, else your first owned cards. */
fun huntTeam(state: AppState): List<String> {
    val owned = state.career.owned
    val fromPads = (0 until 4).map { state.project.kit.getOrElse(it) { "" } }.filter { it.isNotEmpty() && it in owned }
    return (fromPads + owned.filter { it !in fromPads }).take(4)
}

@Composable
fun HuntScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val cv = state.careerV
    var battle by remember { mutableStateOf(-1) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).tagged("hunt-sheet")) {
        if (battle >= 0) { MimicBattle(state, battle) { battle = -1 }; return@Column }
        val c = state.career
        val lvl = c.level
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("LEVEL $lvl", size = 22.sp, color = C.Yellow, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal, modifier = Modifier.weight(1f).tagged("hunt-level"))
            Btn(if (state.huntMode) "Full mode" else "Play Hunt", { state.switchMode(!state.huntMode) }, small = true, onColor = C.Purple, tag = "hunt-mode")
        }
        // XP to the next level
        val lo = Hunt.xpFor(lvl); val hi = Hunt.xpFor(lvl + 1)
        Canvas(Modifier.fillMaxWidth().height(10.dp).padding(top = 2.dp)) {
            drawRect(Color.White.copy(alpha = .1f))
            drawRect(C.Yellow, size = Size(size.width * ((c.xp - lo).toFloat() / (hi - lo)).coerceIn(0f, 1f), size.height))
        }
        T("${c.xp} XP · ${hi - c.xp} to level ${lvl + 1} · ${c.wins} won, ${c.losses} lost, ${c.captures} captured", size = 11.sp, color = C.Dim, lines = 2, modifier = Modifier.padding(top = 4.dp))
        Hunt.nextUnlock(lvl)?.let { g -> T("NEXT: ${g.title.uppercase()} AT LEVEL ${g.level}", size = 11.sp, color = C.Cream, spacing = .06.em, modifier = Modifier.padding(top = 6.dp).tagged("hunt-next")) }
        if (!state.huntMode) Note("You're in Full mode, where everything is open. Play Hunt switches to your career: its own messes, your cards, and tools that open as you level.", modifier = Modifier.padding(top = 8.dp))

        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(if (state.micOn) "Stop" else "Capture", { if (!state.huntMode) state.switchMode(true); state.toggleMic() }, small = true, on = state.micOn, onColor = C.Riot, tag = "hunt-capture", modifier = Modifier.weight(1f))
        }
        Note("Capture records a sound with the mic. Whatever you catch becomes a card, with its own element and stats.", modifier = Modifier.padding(top = 4.dp))

        T("YOUR CARDS (${c.owned.size})", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
        for (row in c.owned.chunked(4)) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in row) MiniCard(state, k, Modifier.weight(1f))
            repeat(4 - row.size) { Box(Modifier.weight(1f)) }
        }

        T("KEEPERS", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
        for ((i, k) in Hunt.KEEPERS.withIndex()) {
            val open = Hunt.keeperOpen(i, c.beaten)
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).tagged("keeper-$i"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(k.name.uppercase() + if (k.cab in c.beaten) " · BEATEN" else "", size = 13.sp, color = if (open) C.Cream else C.Dim, lines = 1)
                    T(state.lib.cab(k.cab).name, size = 10.sp, color = C.Dim, lines = 1)
                }
                Btn(if (open) "Battle" else "Locked", { if (!state.huntMode) state.switchMode(true); battle = i }, small = true, enabled = open && c.owned.isNotEmpty(), onColor = C.Pink, tag = "battle-$i")
            }
        }
    }
}

@Composable
private fun MiniCard(state: AppState, key: String, modifier: Modifier) {
    val card = state.cardFor(key)
    val lvl = state.career.cardLevelOf(key)
    Column(modifier.clickable { state.preview(key) }.tagged("hunt-card"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).sticker(PenPaper, shadow = 2.dp, border = 2.dp, borderColor = PenInk)) {
            if (card != null) Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) { creature(card, elementColor(card.element)) }
        }
        T(state.shortOf(key).ifEmpty { state.lib.titleOf(key) }.uppercase(), size = 9.sp, color = C.Cream, lines = 2, modifier = Modifier.padding(top = 3.dp))
        T("LV $lvl · ${Hunt.sockets(lvl)} FX", size = 8.5.sp, color = C.Dim, lines = 1, family = Mono)
    }
}

/** The battle's steps: the keeper plays, four beats count you in, you answer, the score. */
private enum class Phase { Listen, Count, Answer, Done }

@Composable
private fun MimicBattle(state: AppState, keeper: Int, onClose: () -> Unit) {
    val k = Hunt.KEEPERS[keeper]
    val foe = remember(keeper) { keeperTeam(state, keeper) }
    val team = remember(keeper) { huntTeam(state) }
    val seed = remember(keeper) { state.career.wins * 31 + state.career.losses * 7 + keeper + 1 }
    val call = remember(keeper, seed) { Hunt.phrase(seed, keeper, minOf(4, team.size).coerceAtLeast(1)) }
    val bpm = state.project.bpm.coerceIn(70, 120)
    val stepMs = 60000L / bpm / 4
    var phase by remember { mutableStateOf(Phase.Listen) }
    var lit by remember { mutableIntStateOf(-1) }
    var beat by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf("") }
    val answer = remember { mutableStateListOf<Hunt.Hit>() }
    var start by remember { mutableStateOf(TimeSource.Monotonic.markNow()) }

    LaunchedEffect(keeper) {
        state.say("${k.name}: \"${k.hi}\"")
        delay(900)
        // the keeper's phrase, step by step
        for (st in 0 until 16) {
            for (h in call.filter { it.step == st }) { foe.getOrNull(h.slot)?.let { state.preview(it) }; lit = h.slot }
            delay(stepMs); lit = -1
        }
        phase = Phase.Count
        for (b in 4 downTo 1) { beat = b; delay(stepMs * 4) }
        answer.clear(); start = TimeSource.Monotonic.markNow(); phase = Phase.Answer
        delay(stepMs * 16 + stepMs / 2)
        phase = Phase.Done
        val score = Hunt.score(call, answer.toList())
        result = state.huntBattleDone(keeper, score, team)
        state.say(result)
    }

    Column(Modifier.fillMaxWidth().tagged("battle")) {
        T(k.name.uppercase(), size = 18.sp, color = C.Pink, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal)
        T(when (phase) {
            Phase.Listen -> "LISTEN: ${k.name} plays a bar."
            Phase.Count -> "YOUR TURN IN $beat"
            Phase.Answer -> "PLAY IT BACK on your pads."
            Phase.Done -> result
        }, size = 13.sp, color = C.Cream, lines = 4, modifier = Modifier.padding(vertical = 8.dp).tagged("battle-phase"))
        // the keeper's four sounds light as it plays
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0 until 4) Box(Modifier.weight(1f).height(26.dp).background(if (lit == i) C.Pink else Color.White.copy(alpha = .08f)))
        }
        // your four cards as big pads
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0 until 4) {
                val key = team.getOrNull(i)
                val card = key?.let { state.cardFor(it) }
                Box(
                    Modifier.weight(1f).aspectRatio(1f).sticker(card?.let { elementColor(it.element) } ?: C.Card2, shadow = 2.dp, border = 2.dp, borderColor = PenInk)
                        .tagged("battle-pad-$i")
                        .pointerInput(key, phase) {
                            awaitEachGesture {
                                awaitFirstDown()
                                if (key != null) {
                                    state.preview(key)
                                    if (phase == Phase.Answer) {
                                        val ms = start.elapsedNow().inWholeMilliseconds
                                        val st = ((ms + stepMs / 2) / stepMs).toInt()
                                        if (st in 0..15) answer.add(Hunt.Hit(st, i))
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (card != null) Canvas(Modifier.size(56.dp)) { creature(card, PenPaper) }
                }
            }
        }
        if (phase == Phase.Done) Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Back to the Hunt", onClose, small = true, tag = "battle-back", modifier = Modifier.weight(1f))
        }
    }
}
