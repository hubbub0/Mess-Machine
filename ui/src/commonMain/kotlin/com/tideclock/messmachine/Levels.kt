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
    // MM-R6 (Tyler, Dec 27): Face and Beatbox wait for Inchworm, the Live tab for Cocoon, so level 1 is truly small
    FACE(2), BEATBOX(2),
    // 3 Caterpillar
    PADIANO(3), KEY_PANEL(3), CHORDS(3), ROLL(3), LOOP_SWIPES(3), SONG(3),
    // 4 Cocoon
    SYNTH(4), XY(4), FX(4), PERFORM(4), LIVE(4),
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
 * MM-P123 (Dec 18, Tyler: "this should all be bass and synth and bells, just good melodic"): the Music jar is eight
 * melodic synths in pairs, leads and bells on the top row, basses and pads on the bottom one. The two sounds that were
 * not melodic (the laser zap and the drip) moved to Silly in place of the gulp and the snore.
 */
object Kids {
    /** MM-P123: one Music creature: its synth kind and preset, and how it is drawn (lead, bell, bass, pad). */
    class Voice(val key: String, val kind: String, val preset: String, val look: String)

    /** The Music jar, pad by pad: 0 and 1 leads, 2 and 3 bells (top row), 4 and 5 basses, 6 and 7 pads (bottom row). */
    val MUSIC: List<Voice> = listOf(
        Voice("synth:kids-lead-1", "wave", "Sweep lead", "lead"), Voice("synth:kids-lead-2", "analog", "Sync lead", "lead"),
        Voice("synth:kids-bell-1", "fm", "Bell", "bell"), Voice("synth:kids-bell-2", "analog", "Glass bell", "bell"),
        Voice("synth:kids-bass-1", "analog", "Mono bass", "bass"), Voice("synth:kids-bass-2", "fm", "FM bass", "bass"),
        Voice("synth:kids-pad-1", "analog", "Warm pad", "pad"), Voice("synth:kids-pad-2", "wave", "Vowel pad", "pad"),
    )

    /** A Music creature's synth: the preset, played poly so the chord keys sound all three notes. */
    fun musicPatch(i: Int): com.tideclock.messmachine.engine.Synth.Patch {
        val v = MUSIC[i]
        val k = com.tideclock.messmachine.engine.Synth.kind(v.kind)
        val p = (k.presets.firstOrNull { it.name == v.preset } ?: com.tideclock.messmachine.engine.Synth.Patch(k, v.preset)).copy()
        p.set("mode", 0.0)
        return p
    }

    /** jar name to its 8 sounds; each jar lives on its own bank so everything recorded keeps playing when you switch. */
    val JARS: List<Pair<String, List<String>>> = listOf(
        "Music" to MUSIC.map { it.key },
        "Drums" to listOf("basement-kick", "wet-clap", "pot-lid-hat", "tom-of-doom", "bottle-rim", "dumpster-lid", "trash-can-crash", "belly-slap").map { "samples/$it.wav" },
        "Silly" to listOf("goblin-burp", "laser-zap", "wet-sneeze", "drip", "spring-doink", "bubble-pop", "robot-cough", "slime-squelch").map { "samples/$it.wav" },
    )

    /** The Music and Silly jars before MM-P123, so a kids' mess made before it is brought up to date once. */
    val OLD_MUSIC = listOf("glass-harp", "singing-bowl", "wheezy-organ", "bw-bass-note", "bw-chord-stab", "elevator-ding", "laser-zap", "drip").map { "samples/$it.wav" }

    /**
     * MM-P126: the FX jar. Each creature changes the whole song while it is held, like the throws: echo, robot (ring
     * mod), underwater (a low filter), tape stop, wobble (the gate) and giant (an octave down).
     */
    val FX: List<Pair<String, String>> = listOf("echo" to "Echo", "ring" to "Robot", "water" to "Underwater", "tape" to "Tape stop", "gate" to "Wobble", "oct" to "Giant")

    /** What the board shows: the three jars, then the FX jar and the ghosts. */
    const val VIEW_FX = 3
    const val VIEW_GHOSTS = 4

    /**
     * MM-P125: the eight ghosts are pads 9 to 16 of bank 4; the longest a ghost keeps. Dec 22 (Tyler: "kids really like
     * to just talk a lot into the mic, so maybe lower the record duration to like 1 second"): 1 second of sound until
     * level 6 opens long ghosts (5 seconds). A ghost listens 0.4 s past its limit so a late start still gets the noise.
     */
    const val GHOST0 = 56
    const val GHOSTS = 8
    const val GHOST_MS = 5000L
    const val GHOST_SHORT_MS = 1000L
    const val GHOST_LEAD_MS = 400L
    fun isGhost(pad: Int): Boolean = pad in GHOST0 until GHOST0 + GHOSTS

    /*
     * Dec 22, Kids levels (Tyler: "it'd be fun to get up to like 8 levels for the kid mode... earning things and leveling
     * up your character"). Each level teaches one thing and the next level's thing opens when it is made.
     */
    const val LEVELS = 8
    /** What opens, and the level that teaches it (a locked key shows that number). */
    val OPENS: List<Pair<String, Int>> = listOf("ghosts" to 2, "chords" to 3, "drums" to 4, "fx" to 5, "long" to 6, "creature" to 7)
    fun levelOf(feature: String): Int = OPENS.firstOrNull { it.first == feature }?.second ?: 1
    /** What each level gives the kid's buddy, in order (drawn on the buddy in KidsGameUi). */
    val REWARDS: List<String> = listOf("star", "ghost pal", "bow tie", "drumsticks", "shades", "mic", "horns", "crown")

    /**
     * Dec 22, make a drum set: the kid's own drums are the Drums jar's second page (bank 2, pads 9 to 15), made by the drum
     * maker from one take of several noises (HitChop). DRUM_MAKER is the pad number the take is recorded for; nothing is
     * ever put on it.
     */
    const val MINE0 = 24
    const val MINE = 7
    const val DRUM_MAKER = 50
    /** Fix list D11: a noise slot moves on this long after its hit is heard, or after DRUM_WAIT_MS with nothing heard. */
    const val DRUM_SETTLE_MS = 900L
    const val DRUM_WAIT_MS = 4000L
    /** The longest one drum can be, in seconds. */
    const val DRUM_LONGEST = 1.5
    fun isMine(pad: Int): Boolean = pad in MINE0 until MINE0 + MINE
    /**
     * The noises the drum maker shows, one slot each while it listens (KidsDrums, Fix list D11): kick, hi-hat, snare,
     * shaker, clap. The snare (Tyler: "if you can dream up the right kind of objects to make a snare noise"): a plastic
     * tub with a little dry rice in it, slapped on the lid: the lid thumps like a drum head and the rice buzzes like
     * snare wires.
     */
    val DRUM_TIPS: List<Pair<String, String>> = listOf(
        "kick" to "Tap a box", "hat" to "Tap metal softly", "snare" to "Slap a rice tub", "shaker" to "Shake keys", "clap" to "Clap!",
    )
    /** Fix list D11: the kid's last two drums take any noise (a plain "+" until they have one). */
    val ANY_TIP: Pair<String, String> = "any" to "Any noise!"
    /** The noise the kid's drum [i] (0 until MINE) stands for: its slot's picture and word. */
    fun tipFor(i: Int): Pair<String, String> = DRUM_TIPS.getOrElse(i) { ANY_TIP }

    /**
     * The Padiano's old sound (bank 4, pad 1, still there in kids' messes made before MM-P124, so their notes keep
     * playing) and the voice pad (bank 4, pad 2).
     */
    const val KEYS_PAD = 48
    const val VOICE_PAD = 49
    const val KEYS_SOUND = "samples/bw-porch-pluck.wav"

    /** Eight keys of a major pentatonic scale from C: no note sounds wrong. */
    val KEY_NOTES = intArrayOf(0, 2, 4, 7, 9, 12, 14, 16)

    /** MM-P103: the four chord keys, the happy set in C (the notes sit on the creature the Padiano plays). */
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

    /**
     * The kids' mess: each jar on its own bank, the voice pad on bank 4, four bars, C major pentatonic. MM-P123: the
     * Music jar's synths go in after the rest (a synth needs its patch). The Padiano plays a Music creature now
     * (KidsPlus.piano), so the old keys sound is not put in a new mess.
     */
    fun starterJson(voice: String): String {
        val kit = Array(64) { "" }
        for ((j, jar) in JARS.withIndex()) if (j > 0) for ((i, k) in jar.second.withIndex()) kit[j * 16 + i] = k
        kit[VOICE_PAD] = voice
        val ks = kit.joinToString(",") { "\"" + it + "\"" }
        val base = "{\"name\":\"Kids\",\"bpm\":110,\"scale\":\"Major pentatonic\",\"root\":0,\"kit\":[$ks],\"pats\":[{\"len\":64,\"steps\":{}}]}"
        val p = com.tideclock.messmachine.engine.Project.fromJson(base, null).project
        for (i in MUSIC.indices) { p.synths[MUSIC[i].key] = musicPatch(i); p.kit[i] = MUSIC[i].key }
        p.sel = 0
        return p.toJson()
    }
}
