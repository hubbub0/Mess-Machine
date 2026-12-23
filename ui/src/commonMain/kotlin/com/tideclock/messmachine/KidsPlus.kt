package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.platform.MFile as File

/*
 * Dec 18 kids mode cards (Tyler's go, 11:52 PM), the state and logic that are not the board's drawing:
 *  - MM-P124: the Padiano plays whichever Music creature (or recorded ghost) was dragged onto it.
 *  - MM-P125: ghosts that record up to 5 seconds and keep only the sound.
 *  - MM-P126: the FX jar, creatures that change the whole song while held.
 *  - MM-P127: the four-song game: a start screen with the FAQ guy's face, four songs, an unlock for each, a song shelf.
 *  - MM-P128: the synth creatures, opened from the Padiano's head once the fourth song is made.
 * AppState owns one of these (kidsPlus); the board is KidsScreen.kt and KidsGameUi.kt.
 */
class KidsPlus(private val s: AppState, plat: com.tideclock.messmachine.platform.Platform) {
    private val prefs = plat.settings
    private val filesDir = File(plat.filesDir)

    /** What the pad area shows: 0 to 2 the jars, VIEW_FX the FX jar, VIEW_GHOSTS the ghosts. */
    private var viewState by mutableIntStateOf(0)
    var view: Int
        get() = viewState
        set(v) { viewState = v; if (v in Kids.JARS.indices) lastJar = v }
    /** The last sound jar shown, where the ghosts key goes back to. */
    var lastJar = 0
        private set
    /** Dec 22: the Drums jar's page: 0 its eight drums, 1 the kid's own drums (once level 4 is open). */
    var page by mutableIntStateOf(0)
    /** The kid's own drums show on the pads. */
    val onMine: Boolean get() = view == 1 && page == 1 && drumsOpen

    /** A jar key tapped: the Drums jar tapped again turns to the other page (the kid's own drums). */
    fun jarTap(j: Int) {
        if (j == 1 && view == 1 && !creatureOpen && drumsOpen) {
            page = 1 - page
            touched("drums")
            s.notes.trail("kids drums page $page")
            return
        }
        s.kidsJar(j)
    }

    /* ---------------- MM-P127, Dec 22: the levels ---------------- */

    /*
     * Dec 22 (Tyler: "make that game mode clear, that it's not just a tutorial. You're earning things and leveling up"):
     * eight levels in place of the four songs. Levels made are kept as bits (level n is bit n-1), so a level made out of
     * order (an old install moved over) still counts.
     */
    private var doneBits by mutableIntStateOf(0)
    /** What an old install had opened that its new level would not open yet ("fx", "creature"): never taken away. */
    private var kept by mutableStateOf(emptySet<String>())
    /** A grown-up opened everything (the grown-ups' card). */
    var allOpen by mutableStateOf(prefs.getBoolean("kidsAllOpen", false))
        private set
    /** Kids mode had the chord key before the game (MM-P103), so an install that used it keeps it. */
    private val oldChords: Boolean
    init {
        if (prefs.getInt("kidsGameV", 0) < 1) {
            prefs.edit().putInt("kidsGameV", 1).putBoolean("kidsOldChords", prefs.getBoolean("kidsLessonSeen", false)).apply()
        }
        oldChords = prefs.getBoolean("kidsOldChords", false)
        if (prefs.getInt("kidsGameV", 0) < 2) migrateSongs()
        doneBits = prefs.getInt("kidsLevels", 0)
        kept = (prefs.getString("kidsKept", "") ?: "").split(",").filter { it.isNotEmpty() }.toSet()
    }

    /**
     * Dec 22: the four songs become levels 1, 2, 3 and 5 (Boom beat, the ghost tune, Big chords, the whole song with FX),
     * and the whole song's shelf record moves to level 5's place. What the old songs opened stays open.
     */
    private fun migrateSongs() {
        val old = prefs.getInt("kidsSongs", 0).coerceIn(0, 4)
        var bits = 0
        for ((song, level) in listOf(1 to 1, 2 to 2, 3 to 3, 4 to 5)) if (old >= song) bits = bits or (1 shl (level - 1))
        val keep = ArrayList<String>()
        if (old >= 3) keep.add("fx")
        if (old >= 4) keep.add("creature")
        try {
            val s4 = shelfFile(4); val s5 = shelfFile(5)
            if (s4.exists() && !s5.exists()) { s5.writeText(s4.readText()); s4.delete() }
        } catch (_: Exception) {}
        prefs.edit().putInt("kidsGameV", 2).putInt("kidsLevels", bits).putString("kidsKept", keep.joinToString(",")).apply()
    }

    /** Level n is made. */
    fun done(n: Int): Boolean = n in 1..Kids.LEVELS && (doneBits shr (n - 1)) and 1 == 1
    /** How many levels are made. */
    val levelsDone: Int get() = (1..Kids.LEVELS).count { done(it) }
    /** The level the kid is on: the first one not made yet (LEVELS + 1 once all are made). */
    val level: Int get() = (1..Kids.LEVELS).firstOrNull { !done(it) } ?: (Kids.LEVELS + 1)

    /** A part of Kids mode is open: the level before the one that teaches it is made (or a grown-up opened it all). */
    fun isOpen(feature: String): Boolean = allOpen || feature in kept || done(Kids.levelOf(feature) - 1)
    val ghostsOpen: Boolean get() = isOpen("ghosts")
    val chordsOpen: Boolean get() = oldChords || isOpen("chords")
    val drumsOpen: Boolean get() = isOpen("drums")
    val fxOpen: Boolean get() = isOpen("fx")
    /** Level 6 lets ghosts listen 5 seconds instead of 1. */
    val longGhosts: Boolean get() = isOpen("long")
    val creaturesOpen: Boolean get() = isOpen("creature")

    /** A locked key was tapped: say which level opens it (the key shows the number too). */
    fun lockedTap(feature: String) {
        val n = Kids.levelOf(feature)
        s.notes.trail("kids locked $feature")
        s.say("Level $n opens this! Tap the FAQ guy to play.")
    }

    /** The start screen (the FAQ guy's face, the eight levels and the shelf). */
    var mapOpen by mutableStateOf(false)
    val mapSeen: Boolean get() = prefs.getBoolean("kidsMapSeen", false)
    /** A level was just made: its number for the level card, 0 when none shows. */
    var yay by mutableIntStateOf(0)
        private set
    /** Whether that level was made for the first time (made again it gives nothing new). */
    var yayNew by mutableStateOf(false)
        private set
    /** Features opened but not touched yet: they glow until the first touch ("ghosts", "chords", "drums", "fx", "long", "creature"). */
    val fresh = mutableStateListOf<String>().also { l -> l.addAll((prefs.getString("kidsFresh", "") ?: "").split(",").filter { it.isNotEmpty() }) }

    fun openMap() {
        if (!s.kidsMode || s.tut != null) return
        mapOpen = true; creatureOpen = false
        prefs.edit().putBoolean("kidsMapSeen", true).apply()
        s.notes.trail("kids map")
    }
    fun closeMap() { mapOpen = false }

    /** Level n can be played: made already, or the one the kid is on. */
    fun canPlay(n: Int): Boolean = n in 1..Kids.LEVELS && (done(n) || n == level || allOpen)

    fun startSong(n: Int) {
        if (!s.kidsMode || !canPlay(n) || s.tut != null) return
        mapOpen = false; creatureOpen = false; yay = 0
        allFxUp()
        prefs.edit().putBoolean("kidsLessonSeen", true).apply()
        s.startTutorial(KidsSongs.songs[n - 1])
        view = 0; page = 0
    }

    /** What making level n opens (the part the next level teaches), or null. */
    fun opensAfter(n: Int): String? = Kids.OPENS.firstOrNull { it.second == n + 1 }?.first

    /** A level's lesson ended (AppState.endKidsLesson): keep the song on the shelf, open what it opens, show the level card. */
    fun songEnded(id: String, finished: Boolean) {
        val n = KidsSongs.number(id)
        if (!finished || n == 0) { s.say("Stopped. Your song is still here."); s.saveNow(); return }
        try { File(filesDir, "kids").mkdirs(); shelfFile(n).writeText(s.project.toJson()); shelved(n) } catch (_: Exception) {}
        yayNew = !done(n)
        if (yayNew) {
            doneBits = doneBits or (1 shl (n - 1))
            prefs.edit().putInt("kidsLevels", doneBits).apply()
            opensAfter(n)?.let { markFresh(it) }
        }
        yay = n
        // review fix (Dec 19): no Press Stop, Press Play at the end; the finished song plays by itself under the card
        if (!s.playing) s.togglePlay()
        s.notes.trail("kids level $n made")
        // Fix list D18: the level card says it, so no message lingers behind the card (and into the next level)
        s.toast = null
        s.saveNow()
    }
    fun closeYay() { yay = 0 }

    private fun markFresh(f: String) { if (f !in fresh) { fresh.add(f); saveFresh() } }
    /** The kid touched a new feature: it stops glowing. */
    fun touched(f: String) { if (fresh.remove(f)) saveFresh() }
    private fun saveFresh() { prefs.edit().putString("kidsFresh", fresh.joinToString(",")).apply() }

    /** The grown-ups' card: everything in Kids mode opens at once (the levels stay to play). */
    fun openEverything() {
        allOpen = true
        prefs.edit().putBoolean("kidsAllOpen", true).apply()
        s.notes.trail("kids all open")
        s.say("Everything in Kids mode is open.")
    }

    /* ---------------- the song shelf ---------------- */

    private fun shelfFile(n: Int) = File(filesDir, if (n == 0) "kids/shelf-back.json" else "kids/shelf-$n.json")
    /** What is on the shelf: levels 1 to 8, and 0 for the mess kept from before a shelf song was opened. */
    private val shelf = mutableStateListOf<Int>().also { l -> for (n in 0..Kids.LEVELS) if (try { shelfFile(n).exists() } catch (_: Exception) { false }) l.add(n) }
    fun onShelf(n: Int): Boolean = n in shelf
    /** A sound some song on the shelf (or the mess kept from before one) still plays. */
    private fun shelfUses(key: String): Boolean = (0..Kids.LEVELS).any { n -> try { shelfFile(n).exists() && shelfFile(n).readText().contains("\"" + key + "\"") } catch (_: Exception) { true } }
    private fun shelved(n: Int) { if (n !in shelf) shelf.add(n) }

    /** Play a song from the shelf: the mess on the board is kept first (the curled arrow brings it back). */
    fun playShelf(n: Int) {
        if (!onShelf(n) || s.tut != null) return
        val json = try { shelfFile(n).readText() } catch (_: Exception) { return }
        if (n != 0) try { shelfFile(0).writeText(s.project.toJson()); shelved(0) } catch (_: Exception) {}
        if (s.playing) s.stop()
        allFxUp()
        s.kidsLoad(json)
        mapOpen = false
        s.notes.trail("kids shelf $n")
        s.togglePlay()
    }

    /* ---------------- MM-P124: the Padiano plays a creature ---------------- */

    /** The pad the Padiano plays (a Music creature or a ghost). Kept on the phone. */
    var pianoPad by mutableIntStateOf(prefs.getInt("kidsPiano", 0))
        private set
    /** Creatures dropped on the Padiano since the app started (the second song watches it). */
    var pianoSets by mutableIntStateOf(0)
        private set
    /** Padiano keys pressed since the app started (the second song watches it). */
    var keyTaps = 0
        private set

    /** Only the Music creatures and recorded ghosts may go on the Padiano; drums and Silly wiggle back. */
    fun canPiano(pad: Int): Boolean = (pad in 0 until 8 || Kids.isGhost(pad)) && s.project.kit.getOrNull(pad).orEmpty().isNotEmpty()

    /** The pad the Padiano really plays: the one picked, or the first Music creature, or the old keys sound. */
    fun piano(): Int {
        val k = s.project.kit
        if (canPiano(pianoPad)) return pianoPad
        return (0 until 8).firstOrNull { k[it].isNotEmpty() } ?: Kids.KEYS_PAD
    }

    fun setPiano(pad: Int): Boolean {
        if (!canPiano(pad)) return false
        pianoPad = pad
        pianoSets++
        prefs.edit().putInt("kidsPiano", pad).apply()
        s.notes.trail("kids piano pad ${pad + 1}")
        return true
    }

    /** A key or chord key went down: the pad it plays is kept, so its note lets go on the same pad. */
    private val keyPad = HashMap<Int, Int>()
    fun pressKey(i: Int): Int { val p = piano(); keyPad[i] = p; keyTaps++; return p }
    fun letKey(i: Int): Int = keyPad.remove(i) ?: piano()

    /* ---------------- MM-P128: the synth creatures ---------------- */

    var creatureOpen by mutableStateOf(false)

    /** The Music creatures that have a body to play with. */
    private fun bodyPads(): List<Int> = (0 until 8).filter { s.project.synth(s.project.kit[it])?.let { p -> com.tideclock.messmachine.ui.hasBody(p.kind) } == true }

    /** Open or close the creature: it shows the Padiano's synth, or the first Music synth goes on the Padiano. */
    fun switchCreature() {
        if (!creaturesOpen) return
        if (creatureOpen) { creatureOpen = false; return }
        val bp = bodyPads()
        if (bp.isEmpty()) return
        if (piano() !in bp) setPiano(bp.first())
        creatureOpen = true; mapOpen = false
        touched("creature")
        s.notes.trail("kids creature open")
    }

    /** The arrows: the next Music synth goes on the Padiano and its creature shows. */
    fun nextCreature(step: Int) {
        val bp = bodyPads()
        if (bp.isEmpty()) return
        val at = bp.indexOf(piano())
        setPiano(bp[((if (at < 0) 0 else at + step) % bp.size + bp.size) % bp.size])
    }

    /* ---------------- MM-P126: the FX jar ---------------- */

    /** FX creatures held right now. */
    val fxHeld = mutableStateListOf<String>()
    /** FX creatures pressed since the app started (the fourth song watches it). */
    var fxPresses = 0
        private set

    fun fxDown(id: String) {
        if (id in fxHeld) return
        fxHeld.add(id); fxPresses++
        touched("fx")
        s.notes.trail("kids fx $id")
        if (id == "water") {
            // underwater: the mix's filter, low and a little round (back to high pass afterwards if that was set)
            if (s.xyHP) s.engine.xyHighPass(false)
            s.engine.xy(.16f, .8f, true)
        } else {
            s.engine.fxAmount(id, 1f)
            s.engine.fx(id, true)
        }
    }

    fun fxUp(id: String) {
        if (!fxHeld.remove(id)) return
        if (id == "water") {
            s.engine.xy(1f, 1f, false)
            if (s.xyHP) s.engine.xyHighPass(true)
        } else s.engine.fx(id, false)
    }

    fun allFxUp() { for (id in fxHeld.toList()) fxUp(id) }

    /* ---------------- MM-P125: ghosts ---------------- */

    /** Ghosts that became creatures since the app started. */
    var ghostsMade by mutableIntStateOf(0)
        private set

    fun ghostPad(i: Int) = Kids.GHOST0 + i
    /** The most sound a ghost keeps: 1 second until level 6 opens long ghosts, then 5. */
    fun ghostMs(): Long = if (longGhosts) Kids.GHOST_MS else Kids.GHOST_SHORT_MS
    /** How long a ghost listens: its limit and a little more, so a late start still gets the whole noise. */
    fun ghostListenMs(): Long = ghostMs() + Kids.GHOST_LEAD_MS
    fun ghostRecording(i: Int): Boolean = s.micOn && s.micPad == ghostPad(i)

    /**
     * An empty ghost (or a creature's small red dot): listen (1 second, or 5 once long ghosts open). A tap while it listens stops it. The
     * mic does one thing at a time: if something else is using it, the tap waits (the same as the voice pad).
     */
    fun ghostRecord(i: Int) {
        val pad = ghostPad(i)
        touched("ghosts")
        if (s.micOn) { if (s.micPad == pad) s.stopAnyTake() else s.say(s.micBusy(s.micHolder())); return }
        s.notes.trail("kids ghost ${i + 1} listens")
        s.askRecord(pad)
    }

    /**
     * AppState.takeArrived: keep only the sound, never more than the ghost's limit. Dec 22 (Tyler: "make sure that auto
     * chop is on there"): this cut is always on for ghosts, with no switch: the quiet goes off both ends (the
     * Workbench's trimSilence), then it is cut to 1 second (5 with long ghosts).
     */
    fun chop(take: Sample): Sample? {
        val t = s.bench.trimSilence(take) ?: return null
        val most = (t.rate * ghostMs() / 1000L).toInt()
        return if (t.data.size <= most) t else Sample(t.key, t.data.copyOf(most), t.rate)
    }

    /** The ghost that came alive last (the second song drags it onto the keys). */
    var lastGhost = 0
        private set

    /**
     * A ghost's take is saved: it goes on the ghost's pad and the old take goes, unless something still uses it
     * (review fix, Dec 19): a song on the shelf, or the board's Undo (Oops brings the old ghost back).
     */
    fun ghostIn(pad: Int, key: String) {
        val old = s.project.kit.getOrNull(pad).orEmpty()
        s.putOnPad(pad, key)
        if (old.isNotEmpty() && old != key && s.bench.item(old)?.kind == "kid" && !shelfUses(old) && !s.undoUses(old)) try { s.bench.remove(old) } catch (_: Exception) {}
        lastGhost = pad - Kids.GHOST0
        ghostsMade++
        s.say("Your ghost came alive! Tap it to hear it.")
    }

    /** A creature on the board: the jar's bank, so its hits land in the song like any pad's. */
    fun ghostDown(i: Int) { s.bank = Kids.GHOST0 / Project.BANK; s.padDown(Kids.GHOST0 % Project.BANK + i) }
    fun ghostUp(i: Int) { s.padUp(Kids.GHOST0 % Project.BANK + i) }

    /* ---------------- Dec 22: make a drum set ---------------- */

    /** Drum sets made since the app started (the drum set level watches it). */
    var drumSets by mutableIntStateOf(0)
        private set
    /** Fix list D11: the drum maker's noise slots (KidsDrums.kt). */
    val drums = KidsDrums(s, plat.main)
    fun drumRecording(): Boolean = s.micOn && s.micPad == Kids.DRUM_MAKER

    /**
     * The drum maker: listen for each noise in turn (one slot each, KidsDrums); it stops after the last one, and a tap
     * stops it sooner. [only] (one of the kid's drums, 0 until Kids.MINE) listens for that drum's noise alone.
     */
    fun drumMaker(only: Int = -1) {
        touched("drums")
        if (s.micOn) { if (s.micPad == Kids.DRUM_MAKER) s.stopAnyTake() else s.say(s.micBusy(s.micHolder())); return }
        s.notes.trail(if (only >= 0) "kids drum maker listens for drum ${only + 1}" else "kids drum maker listens")
        drums.want = only
        s.askRecord(Kids.DRUM_MAKER)
    }

    /**
     * AppState.takeArrived, on the worker: one sound per slot that heard a noise (its loudest, HitChop), each kept as a
     * kids' sound (kind "kid", deleted with Leave and clear), with the drum it goes on. With no [plan] (a take that did
     * not come through the drum maker's slots) the take's noises go on the five noises' drums in time order.
     */
    fun drumTake(take: Sample, plan: KidsDrums.Plan?): List<Pair<Int, String>> {
        val parts = ArrayList<Pair<Int, Sample>>()
        if (plan == null) {
            for ((k, p) in com.tideclock.messmachine.engine.HitChop.cut(take, Kids.DRUM_TIPS.size, Kids.DRUM_LONGEST).withIndex()) parts.add(k to p)
        } else {
            val n = take.data.size
            for (k in plan.pads.indices) {
                val st = plan.starts[k]
                if (st < 0) continue
                val a = (st.toLong() * take.rate / plan.rate).toInt().coerceIn(0, n)
                val nx = (k + 1 until plan.pads.size).map { plan.starts[it] }.firstOrNull { it >= 0 }
                val b = if (nx == null) n else (nx.toLong() * take.rate / plan.rate).toInt().coerceIn(a, n)
                if (b - a < take.rate / 20) continue
                val sub = Sample(take.key, take.data.copyOfRange(a, b), take.rate)
                com.tideclock.messmachine.engine.HitChop.cut(sub, 1, Kids.DRUM_LONGEST).firstOrNull()?.let { parts.add(plan.pads[k] to it) }
            }
        }
        return parts.map { (i, p) -> i to s.bench.addSample("kid", "Kids drum ${i + 1}", p, s.project.bpm.toDouble(), 0) }
    }

    /**
     * On the main thread: each new drum goes on its own pad (the one whose noise was made in its slot); a pad whose slot
     * heard nothing keeps what it had. Oops brings the old drums back.
     */
    fun drumSetIn(keys: List<Pair<Int, String>>) {
        if (keys.isEmpty()) { s.say("No noises came in. Tap the drum maker and make some noises!"); return }
        val old = keys.map { s.project.kit[Kids.MINE0 + it.first] }
        val new = keys.map { it.second }
        s.edit { for ((i, k) in keys) kit[Kids.MINE0 + i] = k }
        for (o in old) if (o.isNotEmpty() && o !in new && s.bench.item(o)?.kind == "kid" && !shelfUses(o) && !s.undoUses(o)) try { s.bench.remove(o) } catch (_: Exception) {}
        drumSets++
        view = 1; page = 1; s.bank = 1; creatureOpen = false
        s.notes.trail("kids drum set ${keys.joinToString(",") { "${it.first + 1}" }}")
        s.say(if (keys.size == 1) "A new drum! Tap it." else "${keys.size} drums! Tap them.")
    }

    /** One of the kid's own drums: Drums jar's bank, so its hits land in the song like any pad's. */
    fun mineDown(i: Int) { s.bank = Kids.MINE0 / Project.BANK; s.padDown(Kids.MINE0 % Project.BANK + i) }
    fun mineUp(i: Int) { s.padUp(Kids.MINE0 % Project.BANK + i) }

    /* ---------------- MM-P123: kids' messes made before the Music jar changed ---------------- */

    /**
     * A kids' mess whose Music jar is still the old eight sounds gets the eight melodic synths; their hits stay with
     * the pads. The laser zap and the drip take the gulp's and the snore's pads in Silly. Anything else is left alone.
     */
    fun upgrade(p: Project): Project {
        if (!s.kidsMode) return p
        if ((0 until 8).any { p.kit[it] != Kids.OLD_MUSIC[it] }) return p
        val moved = setOf("samples/laser-zap.wav", "samples/drip.wav")
        for (i in 0 until 8) {
            val v = Kids.MUSIC[i]
            p.synths[v.key] = Kids.musicPatch(i)
            if (Kids.OLD_MUSIC[i] in moved) p.kit[i] = v.key else p.replaceSound(Kids.OLD_MUSIC[i], v.key)
        }
        p.replaceSound("samples/gulp.wav", "samples/laser-zap.wav")
        p.replaceSound("samples/snore-log.wav", "samples/drip.wav")
        return p
    }

    /* ---------------- leaving ---------------- */

    /** Kids mode closes: nothing stays held. */
    fun leave() { allFxUp(); creatureOpen = false; mapOpen = false; yay = 0; keyPad.clear(); view = 0; page = 0 }

    /** Leave and clear: the game starts over too (the shelf went with the kids' folder). */
    fun clear() {
        leave()
        doneBits = 0; kept = emptySet(); allOpen = false; pianoPad = 0; fresh.clear(); shelf.clear()
        prefs.edit().putInt("kidsSongs", 0).putInt("kidsLevels", 0).putString("kidsKept", "").putBoolean("kidsAllOpen", false).putInt("kidsPiano", 0)
            .putString("kidsFresh", "").putBoolean("kidsMapSeen", false).putBoolean("kidsOldChords", false).apply()
    }
}

/**
 * MM-P127, Dec 22: the eight levels. Each is a lesson on the kids' own mess, so one song grows level by level: a beat,
 * a ghost tune, chords, the kid's own drums, FX, a longer ghost tune, the creature, then the big show. Every level ends
 * on its recording. Lines the FAQ guy already says out loud are used where they fit ("Press Play.", "Tap a few
 * pads.", "Play a few keys."); the others show as text, and the yellow ring shows a kid who cannot read where to touch.
 * Level 1 is the old Make a song lesson, so it keeps the id "kids"; the others are "kids-<n>".
 */
object KidsSongs {
    private fun t(tag: String): (AppState) -> String? = { tag }
    private fun played(s: AppState, c: TutCtx, n: Int) = s.engine.triggers >= c.trig0 + n
    /** A count read the moment a step starts (kept in seen under the step's own key). */
    private fun since(c: TutCtx, key: String, now: Int): Int {
        val mark = c.seen.firstOrNull { it.startsWith("$key=") }
        if (mark == null) { c.seen.add("$key=$now"); return 0 }
        return now - (mark.substringAfter('=').toIntOrNull() ?: now)
    }
    private fun record(key: String) = TutStep("Tap the big red key, then play! It records four bars.", t("kids-rec")) { s, c ->
        if (s.kidsRecEnd > 0L) c.seen.add(key); key in c.seen && s.kidsRecEnd == 0L
    }
    /** Review fix (Dec 19): the ghost to sing into: the first empty one, or the first one's red dot. */
    private fun singGhost(s: AppState): String {
        val e = (0 until Kids.GHOSTS).firstOrNull { s.project.kit[Kids.GHOST0 + it].isEmpty() }
        return if (e != null) "kids-ghost-$e" else "kids-ghost-redo-0"
    }
    private fun ghostsStep() = TutStep("Tap the ghosts.", t("kids-ghosts")) { s, _ -> s.kidsPlus.view == Kids.VIEW_GHOSTS }
    private fun drumJar() = TutStep("Tap the drum jar.", t("kids-jar-1")) { s, _ -> s.kidsPlus.view == 1 }
    private fun fxHold(key: String) = TutStep("Hold a creature: the whole song changes!", { s -> if (s.kidsPlus.view == Kids.VIEW_FX) "kids-fx-0" else "kids-jar-fx" }) { s, c ->
        since(c, key, s.kidsPlus.fxPresses) > 0 && s.kidsPlus.fxHeld.isEmpty()
    }
    private fun level(n: Int, title: String, blurb: String, steps: List<TutStep>) =
        Tutorial(if (n == 1) "kids" else "kids-$n", "Kids", title, blurb, steps, setup = { s -> s.kidsLessonSetup() })

    val songs: List<Tutorial> = listOf(
        level(1, "Boom beat", "A beat on the drums.", listOf(
            drumJar(),
            TutStep("Tap a few pads.", t("kids-pad-0")) { s, c -> played(s, c, 3) },
            record("l1rec"),
        )),
        // Dec 22 (Tyler: "these work best if you make a short noise, like a melodic single note, and then you can put
        // them on the piano and play them"): said in the level itself; ghosts keep 1 second until level 6
        level(2, "Ghost note", "One short sound on the keys.", listOf(
            ghostsStep(),
            TutStep("Tap a ghost. Sing one short note, like ooo!", { s -> singGhost(s) }) { s, c -> since(c, "l2ghost", s.kidsPlus.ghostsMade) > 0 },
            TutStep("Drag your ghost onto the keys.", t("kids-piano")) { s, c ->
                since(c, "l2drag", s.kidsPlus.pianoSets) > 0 && Kids.isGhost(s.kidsPlus.pianoPad)
            },
            TutStep("Play the keys: that's you singing!", t("kids-key-2")) { s, c -> since(c, "l2keys", s.kidsPlus.keyTaps) >= 4 },
            record("l2rec"),
        )),
        level(3, "Big chords", "Three notes at once.", listOf(
            TutStep("Tap the chord key.", t("kids-chords")) { s, _ -> s.kidsChords },
            TutStep("Hold a big key: three notes at once!", t("kids-chord-0")) { s, c -> s.kidsChordTaps > c.taps0 },
            record("l3rec"),
        )),
        // Dec 22 (Tyler: "make a drum set... it'll cut those, and so we kind of teach them to make a bass noise")
        level(4, "Drum set", "Make your own drums.", listOf(
            drumJar(),
            TutStep("Tap it again: your own drums!", t("kids-jar-1")) { s, _ -> s.kidsPlus.onMine },
            TutStep("Tap the drum maker. Make each noise in the pictures!", t("kids-drum-maker")) { s, c -> since(c, "l4set", s.kidsPlus.drumSets) > 0 },
            TutStep("Tap your drums!", t("kids-mine-0")) { s, c -> played(s, c, 3) },
            record("l4rec"),
        )),
        level(5, "Wild FX", "Play it and change it.", listOf(
            TutStep("Press Play.", t("kids-play")) { s, _ -> s.playing },
            TutStep("Tap the FX jar.", t("kids-jar-fx")) { s, _ -> s.kidsPlus.view == Kids.VIEW_FX },
            fxHold("l5fx"),
            drumJar(),
            record("l5rec"),
        )),
        // Dec 22 (Tyler: "until they do some melodies with that, and then they can eventually unlock... 5 second")
        level(6, "Long ghost", "Sing a little tune.", listOf(
            ghostsStep(),
            TutStep("Ghosts listen longer now. Sing a little tune!", { s -> singGhost(s) }) { s, c -> since(c, "l6ghost", s.kidsPlus.ghostsMade) > 0 },
            TutStep("Drag your ghost onto the keys.", t("kids-piano")) { s, c ->
                since(c, "l6drag", s.kidsPlus.pianoSets) > 0 && Kids.isGhost(s.kidsPlus.pianoPad)
            },
            TutStep("Play a few keys.", t("kids-key-0")) { s, c -> since(c, "l6keys", s.kidsPlus.keyTaps) >= 4 },
            record("l6rec"),
        )),
        level(7, "Creature", "Change the keys' creature.", listOf(
            TutStep("Tap the keys' creature.", t("kids-piano-head")) { s, _ -> s.kidsPlus.creatureOpen },
            TutStep("Drag a part. Then play the keys!", t("kids-creature")) { s, c -> since(c, "l7keys", s.kidsPlus.keyTaps) >= 4 },
            record("l7rec"),
        )),
        level(8, "Big show", "Everything at once!", listOf(
            TutStep("Press Play.", t("kids-play")) { s, _ -> s.playing },
            drumJar(),
            TutStep("Tap a few pads.", { s -> if (s.kidsPlus.onMine) "kids-mine-0" else "kids-pad-0" }) { s, c -> played(s, c, 4) },
            fxHold("l8fx"),
            record("l8rec"),
        )),
    )

    /** A level's number (1 to 8) from its lesson id, 0 for anything else. */
    fun number(id: String): Int = songs.indexOfFirst { it.id == id } + 1
}
