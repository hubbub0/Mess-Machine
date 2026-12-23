package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.platform.Settings
import com.tideclock.messmachine.ui.UiLook
import kotlin.math.ceil

/*
 * Dec 22 (Tyler: "we should probably start coming back to the... workstation... the custom setup"): My Desk again.
 *  - MM-P190 a Smash for the master throws, like the chord Smash: pick throws on Perform's Master plate, then Smash puts
 *    just those on the desk as one piece (the master XY beside it when the desk has none).
 *  - MM-P191 every piece can sit full width or half width (left or right), so two rows of throws fit beside the master XY.
 *  - MM-P192 the Face is a desk piece (FaceScreen, as is, at the piece's size).
 * Layouts stay on the phone with the rest of the desk (prefs `desks`): a piece's place and size were already kept there.
 */

/** Which throws a Master throws piece shows: a bitmask over FX_NAMES in the piece's pad field (0 or less = every one). */
fun throwMask(ids: Collection<String>): Int {
    var m = 0
    for ((k, f) in FX_NAMES.withIndex()) if (f.first in ids) m = m or (1 shl k)
    return m
}

/** The throws a mask stands for, in the plate's order (every throw for 0, less than 0, or a mask that matches none). */
fun throwsOf(mask: Int): List<Pair<String, String>> =
    if (mask <= 0) FX_NAMES else FX_NAMES.filterIndexed { k, _ -> mask and (1 shl k) != 0 }.ifEmpty { FX_NAMES }

/** How a piece sits across the desk: the whole width, or half on the left or the right. */
enum class DeskWidth(val x: Int, val w: Int, val label: String) { Full(0, 12, "Full"), Left(0, 6, "Half left"), Right(6, 6, "Half right") }

/** The width a piece has now, when it is one of the three (a piece resized by hand to something else has none). */
fun Module.across(): DeskWidth? = DeskWidth.values().firstOrNull { it.x == x && it.w == w }

/** A throw vial with its icon and pin is about 230 dp tall and wants about 40 dp across. */
const val VIAL_ROW_DP = 230
const val VIAL_MIN_DP = 40

/** How many vials go in a row of [n] in [widthDp], evened out so the last row is not a straggler. */
fun vialsPerRow(n: Int, widthDp: Float): Int {
    if (n <= 0) return 1
    val most = (widthDp / VIAL_MIN_DP).toInt().coerceIn(1, 8)
    val rows = (n + most - 1) / most
    return (n + rows - 1) / rows
}

/** The desk's usable width on this screen, a guess good enough to size a new piece (the grid fixes it on the next drag). */
private fun deskDp(w: Int): Float = (UiLook.widthDp - 32f).coerceAtLeast(240f) * w / 12f

/** Rows of 24 dp a Master throws piece needs to show all its vials at width [w] (in columns). */
fun throwsPieceH(m: Module, w: Int): Int {
    val n = throwsOf(m.pad).size
    val inner = deskDp(w) - 34f  // the plate's own padding and the piece's
    val per = vialsPerRow(n, inner)
    val rows = (n + per - 1) / per
    val dp = 70f + rows * VIAL_ROW_DP * UiLook.big
    return ceil(dp / 24f).toInt().coerceIn(6, 40)
}

/** Rows a Face piece starts with at width [w]: the face is about 1.5 times as tall as it is wide. */
fun facePieceH(w: Int): Int = ceil(deskDp(w) * 1.5f / 24f).toInt().coerceIn(8, 24)

/** MM-P190: the picks for the throws' Smash. AppState owns one (state.throwSmash); picks are kept on the phone. */
class ThrowSmash(private val app: AppState, private val prefs: Settings) {
    /** While on, a touch on a throw picks it or lets it go, and plays nothing. */
    var picking by mutableStateOf(false)
    val picks = mutableStateListOf<String>().also { l ->
        prefs.getString("throwPicks", null)?.split(",")?.filter { id -> FX_NAMES.any { it.first == id } }?.let { l.addAll(it.distinct()) }
    }

    fun switchPicking() {
        picking = !picking
        app.notes.trail("throws pick ${if (picking) "on" else "off"}")
    }

    fun pick(id: String) {
        val added = id !in picks
        if (added) picks.add(id) else picks.remove(id)
        prefs.edit().putString("throwPicks", picks.joinToString(",")).apply()
        app.notes.trail("throws ${if (added) "pick" else "drop"} $id")
    }

    /** Smash: the picked throws go onto the desk showing now. False (with a hint) when nothing is picked. */
    fun smash(): Boolean {
        if (picks.isEmpty()) { app.say("Tap Pick throws, then the throws you want, then Smash."); return false }
        picking = false
        val xy = app.smashThrowsOntoDesk(throwMask(picks))
        val desk = app.desks.getOrNull(app.deskIdx)?.name ?: "your desk"
        app.say("${picks.size} throws are on $desk" + (if (xy) ", with the master XY beside them." else "."))
        return true
    }
}

/**
 * MM-P190: puts a Master throws piece (the [mask]'s throws) under everything on the desk showing now, half width on the
 * left; when that desk has no master XY yet, one goes beside it on the right. True when the XY was added.
 */
fun AppState.smashThrowsOntoDesk(mask: Int): Boolean {
    val y = console.maxOfOrNull { it.y + it.h } ?: 0
    val t = Module("mfx", mask, half = true)
    console.add(t.copy(x = 0, y = y, w = 6, h = defaultH(t, 6)))
    val addXy = console.none { it.type == "xy" }
    if (addXy) {
        val xy = Module("xy", size = 2, half = true)
        // Fix list D17: as tall as the throws beside it, so the two halves end on one line (the pad fills its piece)
        console.add(xy.copy(x = 6, y = y, w = 6, h = maxOf(defaultH(xy, 6), console.last().h)))
    }
    saveConsole()
    notes.trail("desk smash throws ${throwsOf(mask).size}${if (addXy) " + xy" else ""}")
    return addXy
}

/**
 * MM-P191: a piece goes full width or half (left or right). Throws and the Face take the height their new width needs;
 * pieces it now covers move down under it (pinned ones stay put).
 */
fun AppState.setPieceWidth(i: Int, k: DeskWidth) {
    val m = console.getOrNull(i) ?: return
    var n = m.copy(x = k.x, w = k.w, half = k != DeskWidth.Full)
    if (m.type == "mfx" || m.type == "face") n = n.copy(h = defaultH(n, k.w))
    console[i] = n
    makeRoomUnder(i)
    saveConsole()
    notes.trail("desk piece ${m.type} ${k.name.lowercase()}")
}

/** MM-P190: which throws a Master throws piece shows; the last one always stays. */
fun AppState.switchPieceThrow(i: Int, id: String) {
    val m = console.getOrNull(i) ?: return
    if (m.type != "mfx") return
    val have = throwsOf(m.pad).map { it.first }.toMutableSet()
    if (id in have) { if (have.size == 1) return; have.remove(id) } else have.add(id)
    val mask = if (have.size == FX_NAMES.size) -1 else throwMask(have)
    val n = m.copy(pad = mask)
    console[i] = n.copy(h = maxOf(m.h, defaultH(n, m.w)))
    makeRoomUnder(i)
    saveConsole()
}

private fun overlaps(a: Module, b: Module) = a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h

/** Pieces that [i] covers go down under it, and the ones they then cover after them (each moves once). */
private fun AppState.makeRoomUnder(i: Int) {
    val settled = arrayListOf(i)
    while (true) {
        val j = console.indices.firstOrNull { j -> j !in settled && !console[j].pinned && settled.any { overlaps(console[it], console[j]) } } ?: break
        val below = settled.filter { overlaps(console[it], console[j]) }.maxOf { console[it].y + console[it].h }
        console[j] = console[j].copy(y = below)
        settled.add(j)
    }
}
