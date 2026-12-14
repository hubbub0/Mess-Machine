package com.tideclock.messmachine.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.ui.geometry.Offset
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
 * MM-P78 (Dec 13, Tyler accepted the design review): the aRPGio sheet (Tyler named the mode Dec 14; the code calls
 * it Hunt). The Hunt screen inside it (MM-P81, Dec 14) is where you capture sounds. Your level and what it opens next, capture,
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
    // Dec 14 (run 353: the keepers sat below the screen once tool cards were added): the sheet scrolls, except in a
    // battle or on the Hunt screen, where a drag belongs to the pads and the band
    val scroll = androidx.compose.foundation.rememberScrollState()
    val scrolls = battle < 0 && !state.huntScreen
    Column(Modifier.fillMaxWidth().then(if (scrolls) Modifier.verticalScroll(scroll) else Modifier).padding(horizontal = 16.dp, vertical = 8.dp).tagged("hunt-sheet")) {
        if (battle >= 0) { MimicBattle(state, battle) { battle = -1 }; return@Column }
        if (state.huntScreen) { HuntCapture(state); return@Column }
        val c = state.career
        val lvl = c.level
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("LEVEL $lvl", size = 22.sp, color = C.Yellow, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal, modifier = Modifier.weight(1f).tagged("hunt-level"))
            Btn(if (state.huntMode) "Full mode" else "Play aRPGio", { state.switchMode(!state.huntMode) }, small = true, onColor = C.Purple, tag = "hunt-mode")
        }
        // XP to the next level
        val lo = Hunt.xpFor(lvl); val hi = Hunt.xpFor(lvl + 1)
        Canvas(Modifier.fillMaxWidth().height(10.dp).padding(top = 2.dp)) {
            drawRect(Color.White.copy(alpha = .1f))
            drawRect(C.Yellow, size = Size(size.width * ((c.xp - lo).toFloat() / (hi - lo)).coerceIn(0f, 1f), size.height))
        }
        T("${c.xp} XP · ${hi - c.xp} to level ${lvl + 1} · ${c.wins} won, ${c.losses} lost, ${c.captures} captured", size = 11.sp, color = C.Dim, lines = 2, modifier = Modifier.padding(top = 4.dp))
        Hunt.nextUnlock(lvl)?.let { g -> T("NEXT: ${g.title.uppercase()} AT LEVEL ${g.level}", size = 11.sp, color = C.Cream, spacing = .06.em, modifier = Modifier.padding(top = 6.dp).tagged("hunt-next")) }
        if (!state.huntMode) Note("You're in Full mode, where everything is open. Play aRPGio switches to your career: its own messes, your cards, and tools that open as you level.", modifier = Modifier.padding(top = 8.dp))

        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Hunt", { if (!state.huntMode) state.switchMode(true); state.huntScreen = true }, small = true, onColor = C.Riot, tag = "hunt-capture", modifier = Modifier.weight(1f))
        }
        Note("Hunt: record a sound, see what it is made of, isolate the part you want, and keep it as a card.", modifier = Modifier.padding(top = 4.dp))

        T("YOUR CARDS (${c.owned.size})", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
        for (row in c.owned.chunked(4)) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in row) MiniCard(state, k, Modifier.weight(1f))
            repeat(4 - row.size) { Box(Modifier.weight(1f)) }
        }

        // Dec 14 (Tyler's utility cards): your level gives you tool cards; bring one into a battle
        T("TOOL CARDS · BRING ONE TO A BATTLE", size = 12.sp, color = C.Yellow, spacing = .1.em, lines = 1, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (t in Hunt.Tool.entries) ToolCard(state, t, Modifier.weight(1f))
        }
        Note(state.battleTool()?.let { "${it.title}: ${it.does}" } ?: "No tool: each tap is one hit.", modifier = Modifier.padding(top = 4.dp).tagged("tool-does"))

        T("KEEPERS", size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
        for ((i, k) in Hunt.KEEPERS.withIndex()) {
            val open = Hunt.keeperOpen(i, c.beaten)
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).tagged("keeper-$i"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(k.name.uppercase() + if (k.cab in c.beaten) " · BEATEN" else "", size = 13.sp, color = if (open) C.Cream else C.Dim, lines = 1)
                    T(state.lib.cab(k.cab).name + when { Hunt.playsChords(i) && Hunt.playsRuns(i) -> " · plays runs and chords"; Hunt.playsRuns(i) -> " · plays runs"; else -> "" }, size = 10.sp, color = C.Dim, lines = 1)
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

/** A tool card: its picture, name and the level that gives it; lit when you bring it. */
@Composable
private fun ToolCard(state: AppState, t: Hunt.Tool, modifier: Modifier) {
    val have = state.career.level >= t.gate.level
    val bring = state.battleTool() == t
    Column(modifier.clickable { state.pickHuntTool(t) }.tagged("tool-${t.name.lowercase()}"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(.8f).sticker(if (bring) C.Teal else if (have) PenPaper else C.Card2, shadow = 2.dp, border = 2.dp, borderColor = if (bring) C.Yellow else PenInk),
            contentAlignment = Alignment.Center,
        ) {
            val icon = when (t) { Hunt.Tool.CLICK -> "Click"; Hunt.Tool.HOLD -> "Hold"; Hunt.Tool.REPEAT -> "Repeat"; Hunt.Tool.CHORD -> "Chords"; Hunt.Tool.ARP -> null }
            if (icon != null) Icons.named(icon)?.let { InlayIcon(it, 40.dp, have, t.title) }
            else Canvas(Modifier.size(40.dp)) {
                // the arp: four steps climbing
                val w = size.width / 4
                for (i in 0 until 4) drawRect(if (have) PenInk else C.Dim, Offset(i * w + 1, size.height * (1 - (i + 1) / 4f)), Size(w - 2, size.height * (i + 1) / 4f))
            }
        }
        T(t.title.uppercase(), size = 9.sp, color = if (have) C.Cream else C.Dim, lines = 1, modifier = Modifier.padding(top = 3.dp))
        T(if (have) (if (bring) "BRINGING" else "TAP TO BRING") else "LV ${t.gate.level}", size = 7.5.sp, color = if (bring) C.Teal else C.Dim, lines = 1, family = Mono)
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
    val tool = remember(keeper) { state.battleTool() }
    var phase by remember { mutableStateOf(Phase.Listen) }
    var lit by remember { mutableIntStateOf(-1) }
    var beat by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf("") }
    val presses = remember { mutableStateListOf<Hunt.Press>() }
    // the step each pad went down on while it is held, -1 when up
    val down = remember { IntArray(4) { -1 } }
    var start by remember { mutableStateOf(TimeSource.Monotonic.markNow()) }
    fun stepNow(): Int = ((start.elapsedNow().inWholeMilliseconds + stepMs / 2) / stepMs).toInt()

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
        presses.clear(); down.fill(-1); start = TimeSource.Monotonic.markNow(); phase = Phase.Answer
        // a held pad sounds what the tool plays: Repeat every other step, Arp climbing the pads
        for (st in 0 until 16) {
            for (i in 0 until 4) { val d = down[i]; val n = st - d
                if (d < 0 || n <= 0) continue
                if (tool == Hunt.Tool.REPEAT && n % 2 == 0) team.getOrNull(i)?.let { state.preview(it) }
                if (tool == Hunt.Tool.ARP && team.isNotEmpty()) team.getOrNull((i + n) % minOf(4, team.size))?.let { state.preview(it) }
            }
            delay(stepMs)
        }
        delay(stepMs / 2)
        // pads still held when the bar ends come up at its end
        for (i in 0 until 4) if (down[i] in 0..15) { presses.add(Hunt.Press(i, down[i], 16)); down[i] = -1 }
        phase = Phase.Done
        val slots = minOf(4, team.size).coerceAtLeast(1)
        val score = Hunt.score(call, Hunt.answer(presses.toList(), tool, call, slots), Hunt.window(tool))
        result = state.huntBattleDone(keeper, score, team)
        state.say(result)
    }

    Column(Modifier.fillMaxWidth().tagged("battle")) {
        T(k.name.uppercase(), size = 18.sp, color = C.Pink, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal)
        T(when (phase) {
            Phase.Listen -> "LISTEN: ${k.name} plays a bar." + (tool?.let { " You bring ${it.title}: ${it.does}" } ?: "")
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
                                    val st = stepNow()
                                    val live = phase == Phase.Answer && st in 0..15
                                    if (live) down[i] = st
                                    waitForUpOrCancellation()
                                    // the press counts from the step it went down to the step it came up (a tap: one step)
                                    if (live && down[i] == st) { presses.add(Hunt.Press(i, st, maxOf(st + 1, minOf(16, stepNow())))); down[i] = -1 }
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


/**
 * MM-P81 (Dec 14, Tyler: "a screen just for capturing sounds that shows spectrographic analysis... as you unlock
 * things, you can isolate... band pass and low pass and high pass"): the Hunt screen. Listen rolls a live spectrogram
 * (Android; other platforms show the take's picture once it is in). The take shows as its sound picture with the band
 * you keep: drag the top edge down (low pass), the bottom edge up (high pass), or the middle to slide the band (band
 * pass), each opening with your aRPGio level (Full mode: all open). The card it would make updates as you go. Keep
 * saves the isolated sound to Your Workbench and, in aRPGio, makes it one of your cards.
 */
@Composable
fun HuntCapture(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val cv = state.careerV
    val take = state.huntTake
    val card = state.huntCard
    val fLo = 40.0; val fHi = 16000.0
    fun yOf(f: Double, h: Float): Float = (h * (1 - (kotlin.math.ln(f.coerceIn(fLo, fHi) / fLo) / kotlin.math.ln(fHi / fLo)))).toFloat()
    fun fOf(y: Float, h: Float): Double = fLo * kotlin.math.exp((1 - y / h).coerceIn(0f, 1f) * kotlin.math.ln(fHi / fLo))
    var dragLo by remember { mutableStateOf(-1.0) }
    var dragHi by remember { mutableStateOf(-1.0) }
    val lo = if (dragLo > 0) dragLo else state.huntLo
    val hi = if (dragHi > 0) dragHi else state.huntHi
    Column(Modifier.fillMaxWidth().tagged("hunt-screen")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("HUNT", size = 22.sp, color = C.Riot, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal, modifier = Modifier.weight(1f))
            Btn("Back", { if (state.huntListening) state.huntListen(); state.huntScreen = false }, small = true, tag = "hunt-back")
        }
        // the picture: live while listening, then the take's sound picture with the kept band
        Box(Modifier.fillMaxWidth().height(180.dp).padding(top = 8.dp).background(Color(0xFF18161A)).tagged("hunt-picture")
            .pointerInput(take != null) {
                if (take == null) return@pointerInput
                var mode = 0  // 1 top edge, 2 bottom edge, 3 whole band
                var startY = 0f; var lo0 = 0.0; var hi0 = 0.0
                detectVerticalDragGestures(
                    onDragStart = { o ->
                        val h = size.height.toFloat()
                        val yt = yOf(state.huntHi, h); val yb = yOf(state.huntLo, h)
                        startY = o.y; lo0 = state.huntLo; hi0 = state.huntHi
                        mode = when { kotlin.math.abs(o.y - yt) < 40f -> 1; kotlin.math.abs(o.y - yb) < 40f -> 2; o.y > yt && o.y < yb -> 3; else -> 0 }
                    },
                    onDragEnd = {
                        if (dragLo > 0 || dragHi > 0) state.huntBand(if (dragLo > 0) dragLo else lo0, if (dragHi > 0) dragHi else hi0, wholeBand = mode == 3)
                        dragLo = -1.0; dragHi = -1.0; mode = 0
                    },
                    onDragCancel = { dragLo = -1.0; dragHi = -1.0; mode = 0 },
                ) { ch, _ ->
                    val h = size.height.toFloat()
                    when (mode) {
                        1 -> dragHi = fOf(ch.position.y, h)
                        2 -> dragLo = fOf(ch.position.y, h)
                        3 -> { val k = fOf(ch.position.y, h) / fOf(startY, h); dragLo = lo0 * k; dragHi = hi0 * k }
                    }
                }
            },
        ) {
            Canvas(Modifier.fillMaxWidth().height(172.dp)) {
                val pal = listOf(Color(0xFF18161A), Color(0xFF461E6E), Color(0xFFFF4FA3), Color(0xFFFFD23F), Color(0xFFFFFAEB))
                fun shade(t: Float): Color { val u = t.coerceIn(0f, .9999f) * 4f; val i = u.toInt(); return lerp(pal[i], pal[i + 1], u - i) }
                if (take == null) {
                    // live columns, newest at the right
                    val cols = state.huntCols.toList(); val w = size.width / 96f
                    for ((x, col) in cols.withIndex()) { val ch = size.height / col.size
                        for (y in col.indices) if (col[y] > .03f) drawRect(shade(col[y]), Offset(size.width - (cols.size - x) * w, size.height - (y + 1) * ch), Size(w + .5f, ch + .5f)) }
                } else if (card != null) {
                    val pw = com.tideclock.messmachine.engine.SoundCards.PIC_W; val ph = com.tideclock.messmachine.engine.SoundCards.PIC_H
                    val cw = size.width / pw; val ch = size.height / ph
                    for (x in 0 until pw) for (y in 0 until ph) { val t = card.pic[y * pw + x]; if (t > .02f) drawRect(shade(t), Offset(x * cw, size.height - (y + 1) * ch), Size(cw + .5f, ch + .5f)) }
                }
                if (take != null) {
                    // the band you keep: dimmed outside, brass edges
                    val yt = yOf(hi, size.height); val yb = yOf(lo, size.height)
                    drawRect(Color.Black.copy(alpha = .55f), Offset.Zero, Size(size.width, yt))
                    drawRect(Color.Black.copy(alpha = .55f), Offset(0f, yb), Size(size.width, size.height - yb))
                    drawLine(Hw.Brass, Offset(0f, yt), Offset(size.width, yt), 3.dp.toPx())
                    drawLine(Hw.Brass, Offset(0f, yb), Offset(size.width, yb), 3.dp.toPx())
                }
            }
        }
        T(when {
            state.huntListening -> "LISTENING. MAKE A SOUND, THEN STOP."
            take == null -> "LISTEN TO START A HUNT."
            else -> "KEEPING ${fmtHz(lo)} TO ${fmtHz(hi)}"
        }, size = 10.sp, color = C.Dim, family = Mono, lines = 1, modifier = Modifier.padding(top = 4.dp).tagged("hunt-band"))
        if (take != null) {
            // what each edge needs, while it is still locked
            val need = listOf(com.tideclock.messmachine.engine.Hunt.Gate.HUNT_LOW to "TOP EDGE", com.tideclock.messmachine.engine.Hunt.Gate.HUNT_HIGH to "BOTTOM EDGE", com.tideclock.messmachine.engine.Hunt.Gate.HUNT_BAND to "SLIDING THE BAND")
                .filter { !state.huntAllows(it.first) }.joinToString(" · ") { "${it.second} AT LEVEL ${it.first.level}" }
            if (need.isNotEmpty()) T(need, size = 9.5.sp, color = C.Purple, lines = 2, modifier = Modifier.padding(top = 2.dp).tagged("hunt-locks"))
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(72.dp).sticker(PenPaper, shadow = 2.dp, border = 2.dp, borderColor = PenInk)) {
                    if (card != null) Canvas(Modifier.size(72.dp)) { creature(card, elementColor(card.element)) }
                }
                Column(Modifier.weight(1f).tagged("hunt-card-preview")) {
                    if (card == null) T("MEASURING…", size = 12.sp, color = C.Dim)
                    else {
                        T("${card.element.title.uppercase()} · ${card.rarity.uppercase()} · ${card.note}", size = 13.sp, color = elementColor(card.element), lines = 1)
                        T("POW ${card.pow}  GUT ${card.gut}  SPD ${card.spd}  WRD ${card.wrd}", size = 11.sp, color = C.Cream, family = Mono, lines = 1)
                        T(card.ability.first, size = 10.sp, color = C.Dim, lines = 1)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (take == null) Btn(if (state.huntListening) "Stop" else "Listen", { state.huntListen() }, small = true, on = state.huntListening, onColor = C.Riot, tag = "hunt-listen", modifier = Modifier.weight(1f))
            else {
                Btn("Hear", { state.huntHear() }, small = true, tag = "hunt-hear", modifier = Modifier.weight(1f))
                Btn("Keep", { state.huntKeep() }, small = true, enabled = card != null, onColor = C.Lime, tag = "hunt-keep", modifier = Modifier.weight(1f))
                Btn("Toss", { state.huntToss() }, small = true, tag = "hunt-toss", modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun fmtHz(f: Double): String = if (f >= 1000) "${(f / 100).toInt() / 10.0} KHZ" else "${f.toInt()} HZ"
