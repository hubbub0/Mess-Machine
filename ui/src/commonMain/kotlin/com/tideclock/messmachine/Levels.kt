package com.tideclock.messmachine

/*
 * MM-P64 to MM-P66 (Dec 9 proposals, Tyler's go Dec 13): a new install starts small and opens up in five levels as
 * lessons are done. Grub, Inchworm, Caterpillar, Cocoon, Moth. Installs from before this build start at Moth (level 5),
 * so nothing is taken from anyone. A lesson always shows the keys it teaches, so while one runs everything is open.
 * Hunt mode keeps its own gates (MM-P78); Kids mode is its own screen (MM-P67).
 */

/** Something a level opens. Hidden (never greyed out) until learnLevel reaches its level. */
enum class Feat(val level: Int) {
    // 2 Inchworm
    BANKS(2), PAD_SWIPES(2), REPEAT(2), STEPS(2), MUTE_DROP(2), REPITCH(2),
    // 3 Caterpillar
    PADIANO(3), KEY_PANEL(3), CHORDS(3), ROLL(3), LOOP_SWIPES(3), SONG(3),
    // 4 Cocoon
    SYNTH(4), XY(4), FX(4), PERFORM(4),
    // 5 Moth
    MIXER(5), AUTOMATION(5), MOUTH(5), MIDI(5), LAYOUTS(5), SKINS(5), DESK(5),
}

object Levels {
    /**
     * One level: its name, the lessons that open it (all of them), or how many lessons beyond the named ones it takes
     * (Moth: any 3 more), and What the FAQ's line when it opens.
     */
    class Level(val n: Int, val name: String, val needs: List<String>, val more: Int, val line: String)

    val ALL = listOf(
        Level(1, "Grub", emptyList(), 0, ""),
        Level(2, "Inchworm", listOf("pads", "hold"), 0,
            "Inchworm! Banks two to four, pad swipes, Repeat and the Seq tab are yours."),
        Level(3, "Caterpillar", listOf("padiano", "steps", "live"), 0,
            "Caterpillar! The Padiano, Chords, the Roll and Song mode just crawled out. The loop key swipes now too."),
        Level(4, "Cocoon", listOf("synth", "sphere", "sheet"), 0,
            "Cocoon! The Synth tab, XY spheres, FX strips and the Perform row. Go wild."),
        Level(5, "Moth", emptyList(), 3,
            "Moth! Everything is open. The Mixer, Automation, Mouth control, MIDI, layouts, skins and My Desk."),
    )
    const val TOP = 5

    fun of(n: Int): Level = ALL[(n - 1).coerceIn(0, ALL.size - 1)]

    /** Lessons named by a level (Moth's "3 more" counts lessons outside these). */
    private val named = ALL.flatMap { it.needs }.toSet()

    /** The highest level the lessons done have earned (levels open in order). speed: the Speed guide was run to its end. */
    fun earned(done: Set<String>, speed: Boolean): Int {
        var lv = 1
        for (l in ALL.drop(1)) {
            val ok = l.needs.all { it in done } && (l.more == 0 || extra(done, speed) >= l.more)
            if (!ok) break
            lv = l.n
        }
        return lv
    }

    /** Lessons done that no level names (the Speed guide counts as one). */
    fun extra(done: Set<String>, speed: Boolean): Int = done.count { it !in named } + if (speed) 1 else 0

    /** What is still missing for the level after lv, in words for the Learn page ("2 more lessons to Caterpillar"). */
    fun toNext(lv: Int, done: Set<String>, speed: Boolean, title: (String) -> String): String {
        if (lv >= TOP) return "Moth: everything is open."
        val next = of(lv + 1)
        val missing = next.needs.filter { it !in done }
        val more = if (next.more > 0) maxOf(0, next.more - extra(done, speed)) else 0
        val n = missing.size + more
        if (n == 0) return "${next.name} is ready: finish any lesson to open it."
        val which = if (missing.isNotEmpty()) ": " + missing.joinToString(", ") { title(it) } else ""
        return "$n more lesson${if (n > 1) "s" else ""} to ${next.name}$which."
    }

    /** The features a level opens (for the glow when it does). */
    fun opensAt(n: Int): List<Feat> = Feat.values().filter { it.level == n }
}

/*
 * MM-P67 (Kids mode) and MM-P69 (the voice pad). Three jars of eight sounds, all from the app's own bundled sounds.
 * The card asked for animals, drums and silly; the app has no animal sounds yet, so the first jar holds tuneful sounds
 * until Tyler picks a kid set from the Vault.
 */
object Kids {
    /** jar name to its 8 sounds; each jar lives on its own bank so everything recorded keeps playing when you switch. */
    val JARS: List<Pair<String, List<String>>> = listOf(
        "Music" to listOf("glass-harp", "singing-bowl", "wheezy-organ", "bw-bass-note", "bw-chord-stab", "elevator-ding", "laser-zap", "drip"),
        "Drums" to listOf("basement-kick", "wet-clap", "pot-lid-hat", "tom-of-doom", "bottle-rim", "dumpster-lid", "trash-can-crash", "belly-slap"),
        "Silly" to listOf("goblin-burp", "gulp", "wet-sneeze", "snore-log", "spring-doink", "bubble-pop", "robot-cough", "slime-squelch"),
    ).map { (n, l) -> n to l.map { "samples/$it.wav" } }

    /** The Padiano's sound (bank 4, pad 1; a sound sits on one pad only, so it is in no jar) and the voice pad (bank 4, pad 2). */
    const val KEYS_PAD = 48
    const val VOICE_PAD = 49
    const val KEYS_SOUND = "samples/bw-porch-pluck.wav"

    /** Eight keys of a major pentatonic scale from C: no note sounds wrong. */
    val KEY_NOTES = intArrayOf(0, 2, 4, 7, 9, 12, 14, 16)

    /** MM-P103: the four chord keys, the happy set in C (the notes sit on the Padiano's sound). */
    val CHORDS: List<Pair<String, IntArray>> = listOf(
        "C" to intArrayOf(0, 4, 7), "F" to intArrayOf(5, 9, 12), "G" to intArrayOf(7, 11, 14), "Am" to intArrayOf(9, 12, 16),
    )

    /** Snail, bunny, cheetah. */
    val SPEEDS = listOf("snail" to 80, "bunny" to 110, "cheetah" to 140)

    /** The longest a voice take runs, held or not. */
    const val VOICE_MS = 4000L

    /** A grown-up's sum: two numbers from 6 to 9, so the answer is two digits. */
    fun sum(seed: Long): Pair<Int, Int> {
        val a = 6 + ((seed / 7) % 4).toInt().let { if (it < 0) -it else it }
        val b = 6 + ((seed / 13) % 4).toInt().let { if (it < 0) -it else it }
        return a to b
    }

    /** The kids' mess: each jar on its own bank, the Padiano's sound and the voice pad on bank 4, four bars, C major pentatonic. */
    fun starterJson(voice: String): String {
        val kit = Array(64) { "" }
        for ((j, jar) in JARS.withIndex()) for ((i, k) in jar.second.withIndex()) kit[j * 16 + i] = k
        kit[KEYS_PAD] = KEYS_SOUND
        kit[VOICE_PAD] = voice
        val ks = kit.joinToString(",") { "\"" + it + "\"" }
        return "{\"name\":\"Kids\",\"bpm\":110,\"scale\":\"Major pentatonic\",\"root\":0,\"kit\":[$ks],\"pats\":[{\"len\":64,\"steps\":{}}]}"
    }
}
