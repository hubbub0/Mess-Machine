package com.tideclock.messmachine.engine

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

/**
 * MM-P78 (Dec 13, Tyler accepted the design review): aRPGio mode's rules (named Dec 14 by Tyler; the code still says
 * Hunt for the mode, and "the Hunt screen" is its capture screen, MM-P81), as plain data and pure functions so the engine
 * test can check them. The screens live in the shared UI; nothing here touches audio.
 *
 * - You start with four plain sounds and level up by winning mimic battles and capturing sounds with the mic.
 * - Your level opens the app's tools one by one, in the order the lessons teach them ([Gate]). Only inside Hunt: in
 *   Full mode everything is open, always (AppState's lock switch checks the mode first).
 * - A card levels with use. Levels add sockets (FX vials it may use), pitch range and stats, never volume: a louder
 *   card would make a winning player's mix clip (Tyler agreed Dec 13).
 * - Mimic battle: a jar's keeper plays a one-bar phrase on its sounds; you answer it on your cards. Scored on hitting
 *   the same steps (one step either way counts) on the matching slot.
 */
object Hunt {
    /** The app's tools in the order Hunt opens them, with the player level each needs. */
    enum class Gate(val level: Int, val title: String) {
        PADS4(1, "Four pads"), STEPS(1, "Steps"), CAPTURE(1, "Capture with the mic"),
        BANK_FULL(2, "All 16 pads"), CLICK(2, "The click"), HUNT_LOW(2, "Hunt: the low pass"),
        FX(3, "FX vials"),
        HOLD_REPEAT(4, "Hold and Repeat"), HUNT_HIGH(4, "Hunt: the high pass"),
        PADIANO(5, "The Padiano"), ARP(5, "The arp (Repeat's up and down patterns)"),
        CHORDS(6, "Chords"), HUNT_BAND(6, "Hunt: the band pass"),
        BANKS(7, "Banks 2 to 4"),
        ROLL(8, "The Roll"),
        SYNTH(9, "The Synth"),
        MASTER(10, "Master throws and the Mud filter"),
        AUTO_MIXER(12, "Automation and the Mixer"),
        SYNTH_FULL_MIDI(15, "Synth Full view and MIDI"),
    }

    /** XP: a win, a loss (you still learn), a capture. */
    const val XP_WIN = 30
    const val XP_LOSS = 10
    const val XP_CAPTURE = 15
    /** A card's XP per battle it plays in, and per loop pass it plays in a mess you keep (counted by the app). */
    const val CARD_XP_BATTLE = 6

    /** Player level from XP: level 2 at 20 XP, 5 at 320, 10 at 1,620, 15 at 3,920. */
    fun level(xp: Int): Int = 1 + floor(sqrt(maxOf(0, xp) / 20.0)).toInt()
    /** XP the next level needs. */
    fun xpFor(level: Int): Int = (level - 1) * (level - 1) * 20

    /** A card's level from its XP (the site's ringLvl). */
    fun cardLevel(xp: Int): Int = 1 + floor(sqrt(maxOf(0, xp) / 12.0)).toInt()
    /** FX sockets a card of this level has: one at levels 2, 4 and 7. */
    fun sockets(level: Int): Int = listOf(2, 4, 7).count { it <= level }
    /** Pitch range in semitones each way: none at level 1, an octave from level 3, two from level 8. */
    fun pitchRange(level: Int): Int = if (level >= 8) 24 else if (level >= 3) 12 else 0
    /** A stat grown by level: 3 a level, capped at 130 (the site's rule). */
    fun grown(base: Int, level: Int): Int = min(130, base + (level - 1) * 3)

    fun unlocked(level: Int): List<Gate> = Gate.entries.filter { it.level <= level }
    fun nextUnlock(level: Int): Gate? = Gate.entries.firstOrNull { it.level > level }

    /**
     * Tool cards (Tyler, Dec 14: "utility cards like Hold, Arp, Chord"). Your level gives you the card and the card is
     * the tool: the same gate opens it in the app. You bring one into a mimic battle, where it changes what your
     * presses play. Picking the one that fits the keeper is the strategy: the Foreman plays runs (Arp answers them),
     * the Choir Director plays chords (Chord answers them). In the Ring (MM-P79, not built yet) they modify a card.
     */
    enum class Tool(val gate: Gate, val title: String, val does: String) {
        CLICK(Gate.CLICK, "Click", "Timing: two steps early or late still count."),
        HOLD(Gate.HOLD_REPEAT, "Hold", "Once a battle, hold a pad up to half a bar: every hit the keeper plays on it while you hold counts."),
        REPEAT(Gate.HOLD_REPEAT, "Repeat", "Hold a pad and it plays every other step."),
        ARP(Gate.ARP, "Arp", "Hold a pad and it climbs your pads, one a step. Answers a keeper's run."),
        CHORD(Gate.CHORDS, "Chord", "One tap on a keeper's chord counts for every note in it."),
    }
    fun tools(level: Int): List<Tool> = Tool.entries.filter { it.gate.level <= level }
    /** How far off a hit may be and still count, in steps. */
    fun window(tool: Tool?): Int = if (tool == Tool.CLICK) 2 else 1
    /** Half a bar: the longest Hold. */
    const val HOLD_MAX = 8

    /** One press on a battle pad: which pad, the step it went down and the step it came up (a tap: up = down + 1). */
    data class Press(val slot: Int, val down: Int, val up: Int)

    /**
     * What your presses play with the tool you brought, as hits to score against the call. Without a tool (or with
     * Click) each press is one hit where it went down.
     */
    fun answer(presses: List<Press>, tool: Tool?, call: List<Hit>, slots: Int = 4): List<Hit> {
        val out = ArrayList<Hit>()
        val w = window(tool)
        // Hold holds once a battle: the longest press, up to half a bar
        val held = if (tool == Tool.HOLD) presses.maxByOrNull { it.up - it.down } else null
        for (p in presses) {
            out.add(Hit(p.down, p.slot))
            val end = minOf(16, maxOf(p.up, p.down + 1))
            when (tool) {
                Tool.HOLD -> if (p === held) {
                    val stop = minOf(end, p.down + HOLD_MAX)
                    // the hit the press itself answers is not added twice
                    val first = call.filter { it.slot == p.slot && abs(it.step - p.down) <= w }.minByOrNull { abs(it.step - p.down) }
                    for (c in call) if (c.slot == p.slot && c != first && c.step > p.down && c.step < stop) out.add(Hit(c.step, p.slot))
                }
                Tool.REPEAT -> { var st = p.down + 2; while (st < end) { out.add(Hit(st, p.slot)); st += 2 } }
                Tool.ARP -> for (st in p.down + 1 until end) out.add(Hit(st, (p.slot + st - p.down) % maxOf(1, slots)))
                Tool.CHORD -> {
                    // the call's step this tap lands on, when the keeper plays this pad there with others
                    val at = call.filter { it.slot == p.slot && abs(it.step - p.down) <= w }.minByOrNull { abs(it.step - p.down) }?.step
                    if (at != null) for (c in call) if (c.step == at && c.slot != p.slot) out.add(Hit(p.down, c.slot))
                }
                else -> {}
            }
        }
        return out
    }

    /** The jar keepers you battle, easiest first (the site's KEEPERS). The heap waits for every seal. */
    class Keeper(val cab: String, val name: String, val level: Int, val hi: String, val lo: String)
    val KEEPERS = listOf(
        Keeper("thumps", "The Thumper", 0, "Hit me. Harder. That one did not count.", "Okay. That one counted."),
        Keeper("goo", "Mother of Goo", 2, "Come here, sweetie. Into the jar.", "You are dripping on my floor."),
        Keeper("bodily", "The Gas Giant", 3, "Something in here is about to happen.", "Excuse me."),
        Keeper("machines", "The Foreman", 4, "Clock in. You will not be clocking out.", "Shift is over."),
        Keeper("tones", "The Choir Director", 5, "You are flat. All of you. Flat.", "Fine. You were in tune."),
        Keeper("bw", "The Garage Band", 6, "One, two, one two three four.", "We will be back. We are always back."),
    )
    /** From the Foreman on, keepers play a run (an arpeggio) up their four sounds; from the Choir Director, chords. */
    fun playsRuns(keeperIndex: Int): Boolean = keeperIndex >= 3
    fun playsChords(keeperIndex: Int): Boolean = keeperIndex >= 4

    /** A keeper is open once the one before it is beaten (the first always is). */
    fun keeperOpen(i: Int, beaten: Set<String>): Boolean = i == 0 || KEEPERS.getOrNull(i - 1)?.cab in beaten

    /** One hit of a phrase: which of the four slots and which 16th step of the bar. */
    data class Hit(val step: Int, val slot: Int)

    /**
     * The keeper's phrase for a battle: deterministic from the seed, more hits for later keepers. Always a hit on step
     * 0 so the answer has a downbeat to lock to.
     */
    fun phrase(seed: Int, keeperIndex: Int, slots: Int = 4): List<Hit> {
        var h = (seed.toLong() * 2654435761L + keeperIndex * 40503L) and 0x7fffffffL
        fun next(n: Int): Int { h = (h * 1103515245L + 12345L) and 0x7fffffffL; return ((h shr 8) % n).toInt() }
        val count = min(12, 4 + keeperIndex + next(2))
        val on = BooleanArray(16); on[0] = true
        var n = 1; var guard = 0
        while (n < count && guard++ < 200) { val st = if (next(3) == 0) next(16) else next(8) * 2; if (!on[st]) { on[st] = true; n++ } }
        val hits = (0 until 16).filter { on[it] }.map { Hit(it, if (it == 0) 0 else next(slots)) }.toMutableList()
        val runAt = HashSet<Int>()
        if (slots >= 2 && playsRuns(keeperIndex)) {
            // a run up the pads: four steps in a row starting on beat 2 or 3
            val r = if (next(2) == 0) 4 else 8
            val s0 = next(slots)
            hits.removeAll { it.step in r until r + 4 }
            for (i in 0 until 4) { hits.add(Hit(r + i, (s0 + i) % slots)); runAt.add(r + i) }
        }
        if (slots >= 2 && playsChords(keeperIndex)) {
            // one or two chords: a second pad on a hit outside the run
            val free = hits.filter { it.step !in runAt && it.step != 0 }
            val want = if (keeperIndex >= 5) 2 else 1
            for (h in free.take(want)) hits.add(Hit(h.step, (h.slot + 1 + next(slots - 1)) % slots))
        }
        return hits.distinct().sortedWith(compareBy({ it.step }, { it.slot }))
    }

    /**
     * How well an answer mimics the call, 0 to 100: each call hit matched at most once by an answer hit on the same slot
     * within one step; extra hits count against you.
     */
    @kotlin.jvm.JvmOverloads
    fun score(call: List<Hit>, answer: List<Hit>, window: Int = 1): Int {
        if (call.isEmpty()) return 0
        val used = BooleanArray(answer.size)
        var matched = 0
        for (c in call) {
            var best = -1; var bestD = window + 1
            for ((i, a) in answer.withIndex()) if (!used[i] && a.slot == c.slot) { val d = abs(a.step - c.step); if (d < bestD && d <= window) { bestD = d; best = i } }
            if (best >= 0) { used[best] = true; matched++ }
        }
        return (100.0 * matched / maxOf(call.size, answer.size)).toInt()
    }
    /** A win needs 60 out of 100. */
    const val WIN_AT = 60

    /** Hunt's saved career: one file, separate from messes and from Full mode's settings. */
    class Career {
        var xp = 0
        /** Sound keys you own: the starter four, captures and cards won. */
        val owned = ArrayList<String>()
        /** XP per card, by sound key. */
        val cardXp = LinkedHashMap<String, Int>()
        /** Keepers beaten, by jar id. */
        val beaten = LinkedHashSet<String>()
        var wins = 0
        var losses = 0
        var captures = 0

        val level: Int get() = level(xp)
        fun cardLevelOf(key: String): Int = cardLevel(cardXp[key] ?: 0)
        fun own(key: String): Boolean { if (key in owned) return false; owned.add(key); return true }

        fun toJson(): String = Json.write(linkedMapOf(
            "v" to 1, "xp" to xp, "owned" to owned.toList(), "cardXp" to cardXp.toMap(), "beaten" to beaten.toList(),
            "wins" to wins, "losses" to losses, "captures" to captures,
        ))

        companion object {
            /** The four plain sounds a new career starts with: a kick, a clap, a hat and one tone. */
            val STARTER = listOf("samples/basement-kick.wav", "samples/wet-clap.wav", "samples/pot-lid-hat.wav", "samples/tape-wobble-chord.wav")

            fun fresh(): Career = Career().also { it.owned.addAll(STARTER) }

            fun fromJson(text: String): Career {
                val m = Json.map(Json.parse(text))
                val c = Career()
                c.xp = Json.num(m["xp"], 0.0).toInt()
                for (k in Json.list(m["owned"])) if (k is String) c.owned.add(k)
                for ((k, v) in Json.map(m["cardXp"])) c.cardXp[k] = Json.num(v, 0.0).toInt()
                for (k in Json.list(m["beaten"])) if (k is String) c.beaten.add(k)
                c.wins = Json.num(m["wins"], 0.0).toInt(); c.losses = Json.num(m["losses"], 0.0).toInt(); c.captures = Json.num(m["captures"], 0.0).toInt()
                if (c.owned.isEmpty()) c.owned.addAll(STARTER)
                return c
            }
        }
    }
}
