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

    /* ---------------- MM-P127: the game ---------------- */

    /** Songs made, 0 to 4, in order. Kept on the phone, so it survives a restart. */
    var songsDone by mutableIntStateOf(prefs.getInt("kidsSongs", 0).coerceIn(0, 4))
        private set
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
    }

    /** What each song opens: 1 the ghosts, 2 the chord key, 3 the FX jar, 4 the synth creatures. */
    val ghostsOpen: Boolean get() = allOpen || songsDone >= 1
    val chordsOpen: Boolean get() = allOpen || oldChords || songsDone >= 2
    val fxOpen: Boolean get() = allOpen || songsDone >= 3
    val creaturesOpen: Boolean get() = allOpen || songsDone >= 4

    /** The start screen (the FAQ guy's face, the four songs and the shelf). */
    var mapOpen by mutableStateOf(false)
    val mapSeen: Boolean get() = prefs.getBoolean("kidsMapSeen", false)
    /** A song was just made: its number (1 to 4) for the sticker card, 0 when none shows. */
    var yay by mutableIntStateOf(0)
        private set
    /** Whether that song opened something new (a song made again opens nothing). */
    var yayNew by mutableStateOf(false)
        private set
    /** Features opened but not touched yet: they glow until the first touch ("ghosts", "chords", "fx", "creature"). */
    val fresh = mutableStateListOf<String>().also { l -> l.addAll((prefs.getString("kidsFresh", "") ?: "").split(",").filter { it.isNotEmpty() }) }

    fun openMap() {
        if (!s.kidsMode || s.tut != null) return
        mapOpen = true; creatureOpen = false
        prefs.edit().putBoolean("kidsMapSeen", true).apply()
        s.notes.trail("kids map")
    }
    fun closeMap() { mapOpen = false }

    /** Song n (1 to 4) can be played: made already, or the next one. */
    fun canPlay(n: Int): Boolean = n in 1..4 && (n <= songsDone + 1 || allOpen)

    fun startSong(n: Int) {
        if (!s.kidsMode || !canPlay(n) || s.tut != null) return
        mapOpen = false; creatureOpen = false; yay = 0
        allFxUp()
        prefs.edit().putBoolean("kidsLessonSeen", true).apply()
        s.startTutorial(KidsSongs.songs[n - 1])
        view = 0
    }

    /** A song's lesson ended (AppState.endKidsLesson): keep the song on the shelf, open what it opens, show the sticker. */
    fun songEnded(id: String, finished: Boolean) {
        val n = KidsSongs.number(id)
        if (!finished || n == 0) { s.say("Stopped. Your song is still here."); s.saveNow(); return }
        try { File(filesDir, "kids").mkdirs(); shelfFile(n).writeText(s.project.toJson()); shelved(n) } catch (_: Exception) {}
        yayNew = n == songsDone + 1
        if (yayNew) {
            songsDone = n
            prefs.edit().putInt("kidsSongs", n).apply()
            markFresh(KidsSongs.opens[n - 1])
        }
        yay = n
        // review fix (Dec 19): no Press Stop, Press Play at the end; the finished song plays by itself under the sticker
        if (!s.playing) s.togglePlay()
        s.notes.trail("kids song $n made")
        s.say("You made song $n! It is on your shelf.")
        s.saveNow()
    }
    fun closeYay() { yay = 0 }

    private fun markFresh(f: String) { if (f !in fresh) { fresh.add(f); saveFresh() } }
    /** The kid touched a new feature: it stops glowing. */
    fun touched(f: String) { if (fresh.remove(f)) saveFresh() }
    private fun saveFresh() { prefs.edit().putString("kidsFresh", fresh.joinToString(",")).apply() }

    /** The grown-ups' card: everything in Kids mode opens at once (the songs stay to play). */
    fun openEverything() {
        allOpen = true
        prefs.edit().putBoolean("kidsAllOpen", true).apply()
        s.notes.trail("kids all open")
        s.say("Everything in Kids mode is open.")
    }

    /* ---------------- the song shelf ---------------- */

    private fun shelfFile(n: Int) = File(filesDir, if (n == 0) "kids/shelf-back.json" else "kids/shelf-$n.json")
    /** What is on the shelf: songs 1 to 4, and 0 for the mess kept from before a shelf song was opened. */
    private val shelf = mutableStateListOf<Int>().also { l -> for (n in 0..4) if (try { shelfFile(n).exists() } catch (_: Exception) { false }) l.add(n) }
    fun onShelf(n: Int): Boolean = n in shelf
    /** A sound some song on the shelf (or the mess kept from before one) still plays. */
    private fun shelfUses(key: String): Boolean = (0..4).any { n -> try { shelfFile(n).exists() && shelfFile(n).readText().contains("\"" + key + "\"") } catch (_: Exception) { true } }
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
    fun ghostRecording(i: Int): Boolean = s.micOn && s.micPad == ghostPad(i)

    /**
     * An empty ghost (or a creature's small red dot): listen for up to 5 seconds. A tap while it listens stops it. The
     * mic does one thing at a time: if something else is using it, the tap waits (the same as the voice pad).
     */
    fun ghostRecord(i: Int) {
        val pad = ghostPad(i)
        touched("ghosts")
        if (s.micOn) { if (s.micPad == pad) s.stopAnyTake() else s.say(s.micBusy(s.micHolder())); return }
        s.notes.trail("kids ghost ${i + 1} listens")
        s.askRecord(pad)
    }

    /** AppState.takeArrived: keep only the sound (quiet cut off both ends), never more than 5 seconds. */
    fun chop(take: Sample): Sample? {
        val t = s.bench.trimSilence(take) ?: return null
        val most = (t.rate * Kids.GHOST_MS / 1000L).toInt()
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
    fun leave() { allFxUp(); creatureOpen = false; mapOpen = false; yay = 0; keyPad.clear(); view = 0 }

    /** Leave and clear: the game starts over too (the shelf went with the kids' folder). */
    fun clear() {
        leave()
        songsDone = 0; allOpen = false; pianoPad = 0; fresh.clear(); shelf.clear()
        prefs.edit().putInt("kidsSongs", 0).putBoolean("kidsAllOpen", false).putInt("kidsPiano", 0).putString("kidsFresh", "")
            .putBoolean("kidsMapSeen", false).putBoolean("kidsOldChords", false).apply()
    }
}

/**
 * MM-P127: the four songs. Each is a lesson on the kids' own mess, so the song grows: a beat, a tune on top, chords,
 * then the whole song with changes. Lines the FAQ guy already says out loud are used where they fit ("Press Play.",
 * "Tap a few pads.", "Play a few keys."); the ring round the control shows a kid who cannot read where to touch.
 * The first song is the old Make a song lesson, so it keeps the id "kids".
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
    /** Review fix (Dec 19): the second song's ghost to sing into: the first empty one, or the first one's red dot. */
    private fun singGhost(s: AppState): String {
        val e = (0 until Kids.GHOSTS).firstOrNull { s.project.kit[Kids.GHOST0 + it].isEmpty() }
        return if (e != null) "kids-ghost-$e" else "kids-ghost-redo-0"
    }

    val songs: List<Tutorial> = listOf(
        Tutorial("kids", "Kids", "Boom beat", "A beat on the drums.", listOf(
            TutStep("Tap the drum jar.", t("kids-jar-1")) { s, _ -> s.kidsPlus.view == 1 },
            TutStep("Tap a few pads.", t("kids-pad-0")) { s, c -> played(s, c, 3) },
            record("s1rec"),
        ), setup = { s -> s.kidsLessonSetup() }),
        // review fix (Dec 19): the ghosts open after song 1, so song 2 uses them: the kid's own noise becomes the tune
        Tutorial("kids-2", "Kids", "Hum a tune", "Your own voice on the keys.", listOf(
            TutStep("Tap the ghosts.", t("kids-ghosts")) { s, _ -> s.kidsPlus.view == Kids.VIEW_GHOSTS },
            TutStep("Tap a ghost and sing!", { s -> singGhost(s) }) { s, c -> since(c, "s2ghost", s.kidsPlus.ghostsMade) > 0 },
            TutStep("Drag your ghost onto the keys.", t("kids-piano"), drag = { s -> "kids-ghost-${s.kidsPlus.lastGhost}" }) { s, c ->
                since(c, "s2drag", s.kidsPlus.pianoSets) > 0 && Kids.isGhost(s.kidsPlus.pianoPad)
            },
            TutStep("Play the keys: that's you singing!", t("kids-key-2")) { s, c -> since(c, "s2keys", s.kidsPlus.keyTaps) >= 4 },
            record("s2rec"),
        ), setup = { s -> s.kidsLessonSetup() }),
        Tutorial("kids-3", "Kids", "Big chords", "Three notes at once.", listOf(
            TutStep("Tap the chord key.", t("kids-chords")) { s, _ -> s.kidsChords },
            TutStep("Hold a big key: three notes at once!", t("kids-chord-0")) { s, c -> s.kidsChordTaps > c.taps0 },
            record("s3rec"),
        ), setup = { s -> s.kidsLessonSetup() }),
        Tutorial("kids-4", "Kids", "The whole song", "Play it and change it.", listOf(
            TutStep("Press Play.", t("kids-play")) { s, _ -> s.playing },
            TutStep("Tap the FX jar.", t("kids-jar-fx")) { s, _ -> s.kidsPlus.view == Kids.VIEW_FX },
            TutStep("Hold a creature: the whole song changes!", t("kids-fx-0")) { s, c -> since(c, "s4fx", s.kidsPlus.fxPresses) > 0 && s.kidsPlus.fxHeld.isEmpty() },
            TutStep("Tap the drum jar.", t("kids-jar-1")) { s, _ -> s.kidsPlus.view == 1 },
            record("s4rec"),
        ), setup = { s -> s.kidsLessonSetup() }),
    )

    /** What each song opens, in order. */
    val opens = listOf("ghosts", "chords", "fx", "creature")

    /** A song's number (1 to 4) from its lesson id, 0 for anything else. */
    fun number(id: String): Int = songs.indexOfFirst { it.id == id } + 1
}
