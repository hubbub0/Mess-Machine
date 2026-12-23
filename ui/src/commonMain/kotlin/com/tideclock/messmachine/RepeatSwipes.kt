package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.Hunt

/**
 * Tyler's Repeat key (Dec 22, approved with MM-P165 to P181): one key, five moves.
 *
 *  - Tap: Arp up-down, the new default (tap again, or tap while any Repeat is on, turns it off).
 *  - Swipe up: today's Repeat (every held note repeats). Swipe down: Arp up-down. Left: Arp up. Right: Arp down.
 *    A swipe turns Repeat on in that mode; the same swipe again while that mode is on turns it off.
 *  - Hold and let go: the Repeat menu (its rate, style and pattern; RepeatKeyUi.kt).
 *  - Every move can be remapped in the Repeat menu, to any arp, plain Repeat, nothing, or "time division down" (each
 *    repeat twice as long, 1/16 to 1/8) and "time division up" (twice as fast, 1/16 to 1/32). Tyler: "let's not go with
 *    that, but let's make that possible in the settings", so they are choices, not defaults. Kept on this phone.
 *
 * One owner line in AppState (`val repeatKey`). Main thread only.
 */
class RepeatSwipes internal constructor(private val s: AppState, private val prefs: com.tideclock.messmachine.platform.Settings) {
    /** The moves, in the order the menu lists them. */
    val moves = listOf("tap", "up", "down", "left", "right")

    /** What each move does, by move. Snapshot state, so the key's marks and words follow a remap. */
    var map by mutableStateOf(load())
        private set

    private fun load(): Map<String, String> = moves.associateWith { m -> prefs.getString("repeatKey.$m", null)?.takeIf { a -> ACTIONS.any { it.first == a } } ?: DEFAULTS.getValue(m) }

    fun actionOf(move: String): String = map[move] ?: DEFAULTS[move] ?: "off"

    /** Remap one move (from the Repeat menu). */
    fun remap(move: String, action: String) {
        if (move !in moves || ACTIONS.none { it.first == action }) return
        map = map + (move to action)
        prefs.edit().putString("repeatKey.$move", action).apply()
        s.notes.trail("repeat key $move = $action")
    }

    /** Every move back to Tyler's defaults. */
    fun reset() {
        map = DEFAULTS
        val e = prefs.edit()
        for (m in moves) e.remove("repeatKey.$m")
        e.apply()
    }

    /**
     * A tap on the Repeat key: the tap's move (Arp up-down out of the box). For an arp or Repeat, a tap while any Repeat
     * is on turns it off. Fix list D3: a tap remapped to Time division down or up, or to Nothing, does just that, Repeat
     * on or off.
     */
    fun tap() {
        val a = actionOf("tap")
        if (a in NOT_MODES) { act(a, toggle = false); return }
        if (s.live.nr) { s.setLive { nr = false }; s.notes.trail("repeat off"); return }
        act(a, toggle = false)
    }

    /** A swipe on the Repeat key, "up", "down", "left" or "right". */
    fun swipe(dir: String) {
        if (dir !in moves) return
        s.notes.trail("repeat key swipe $dir")
        act(actionOf(dir), toggle = true)
    }

    private fun act(a: String, toggle: Boolean) {
        when (a) {
            "off" -> {}
            "slower" -> rate(+1)
            "faster" -> rate(-1)
            else -> {
                // the same mode again turns it off (a swipe only; a tap that reaches here found Repeat off)
                if (toggle && s.live.nr && s.live.arp == a) { s.setLive { nr = false }; s.sayTop("Repeat off."); return }
                if (!s.live.nr && s.huntLocked(Hunt.Gate.HOLD_REPEAT)) return
                // in aRPGio, arps wait for their level: plain Repeat until then
                val arp = if (a != "rep" && !s.huntAllows(Hunt.Gate.ARP)) "rep" else a
                s.setLive { this.arp = arp; nr = true }
                s.sayTop(nameOf(arp) + " on.")
            }
        }
    }

    /** One step along 1/4, 1/8, 1/16, 1/32, keeping a triplet or a dot. +1 is slower (longer repeats). */
    private fun rate(by: Int) {
        val r = s.live.nrRate
        var base = 1.0; var mul = 1.0
        for (b in BASES) for (m in MULS) if (kotlin.math.abs(b * m - r) < 1e-6) { base = b; mul = m }
        val i = BASES.indexOf(base)
        val j = (i - by).coerceIn(0, BASES.size - 1)
        if (j == i) { s.sayTop(if (by > 0) "Repeat is as slow as it goes (1/4)." else "Repeat is as fast as it goes (1/32)."); return }
        val nr = BASES[j] * mul
        s.setLive { nrRate = nr }
        s.sayTop("Repeat every " + RATE_NAMES[j] + (if (mul < 1.0) " triplet" else if (mul > 1.0) " dotted" else "") + ".")
    }

    companion object {
        /** What a move can do: the action's code and its name in the menu. */
        val ACTIONS = listOf(
            "updown" to "Arp up-down", "rep" to "Repeat (all)", "up" to "Arp up", "down" to "Arp down", "rand" to "Arp random",
            "slower" to "Time division down", "faster" to "Time division up", "off" to "Nothing",
        )
        /** Actions that are not a Repeat mode: they never turn Repeat on or off (Fix list D3). */
        val NOT_MODES = setOf("slower", "faster", "off")
        val DEFAULTS = mapOf("tap" to "updown", "up" to "rep", "down" to "updown", "left" to "up", "right" to "down")
        private val BASES = listOf(4.0, 2.0, 1.0, .5)
        private val MULS = listOf(1.0, 2.0 / 3, 1.5)
        private val RATE_NAMES = listOf("1/4", "1/8", "1/16", "1/32")

        fun nameOf(action: String): String = ACTIONS.firstOrNull { it.first == action }?.second ?: action

        /** The short word a swipe shows by the finger (SwipeMarks), in capitals. */
        fun wordOf(action: String): String = when (action) {
            "updown" -> "ARP UP-DOWN"; "rep" -> "REPEAT"; "up" -> "ARP UP"; "down" -> "ARP DOWN"; "rand" -> "ARP RANDOM"
            "slower" -> "SLOWER"; "faster" -> "FASTER"; else -> ""
        }

        /** The keys that are the Repeat key: the bottom bar's and Classic's side dock RPT. */
        val TAGS = setOf("repeat-toggle", "dock-repeat")
    }
}
