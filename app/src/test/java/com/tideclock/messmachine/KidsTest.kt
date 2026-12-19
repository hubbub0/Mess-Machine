package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.geometry.Offset
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * MM-P67 and MM-P69 (Tyler's go, Dec 13): Kids mode is one screen with its own mess. Jars on their own banks, speeds,
 * the 4-bar record key, Oops, the pentatonic keys and the voice pad; leaving takes the held X and a grown-up's sum,
 * and Leave and clear deletes the kids' mess and the voice. Your own mess comes back untouched.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class KidsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState
    private lateinit var ctx: Context

    @Before fun setUp() {
        UiFlags.testing = true
        ctx = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("mess", 0).edit().putInt("guideSeen", BuildConfig.VERSION_CODE).putBoolean("click", false).putInt("countIn", 0).commit()
        File(ctx.filesDir, "current.json").writeText(Project.demo().toJson())
        state = AppState(ctx)
        rule.setContent { MessMachineApp(state, ticker = false) }
        settle()
        waitFor("the starter kit to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
    }

    private fun settle() { repeat(3) { ShadowLooper.idleMainLooper(); rule.waitForIdle() } }
    private fun waitFor(what: String, ms: Long = 20000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) { if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what"); Thread.sleep(20); settle() }
        settle()
    }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.mainClock.advanceTimeBy(400); settle() }
    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }
    /** The kids' sounds that load from files (the Music jar's synths need no loading). */
    private fun soundsLoaded() = state.project.kit.filter { it.isNotEmpty() && !Project.isSynth(it) }.all { state.lib.loaded(it) }
    private fun render(blocks: Int) { repeat(blocks) { state.engine.render(FloatArray(512), 256) } }
    private fun textOf(tag: String): String = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().first()
        .config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString("") { it.text }

    @Test fun kidsFlow() {
        val fullKit = state.project.kit.toList()
        state.setBpm(127); settle()

        // ---- on: the whole app is one screen
        state.switchKids(true); settle()
        assertTrue(state.kidsMode)
        assertTrue(has("kids"))
        for (t in listOf("tab-Pads", "menu", "bottomdock", "loop-open")) assertFalse("$t is not in Kids mode", has(t))
        for (i in 0 until 8) assertTrue(has("kids-pad-$i"))
        for (i in 0 until 8) assertTrue(has("kids-key-$i"))
        assertEquals("the first jar's sounds are on the pads", Kids.JARS[0].second, state.project.kit.take(8).toList())
        assertEquals("every jar has its own bank", Kids.JARS[2].second, state.project.kit.drop(32).take(8).toList())
        // MM-P123: Music is eight melodic synths, two each of leads, bells, basses and pads; the keys play the first
        for (i in 0 until 8) assertNotNull("Music creature $i is a synth", state.project.synth(state.project.kit[i]))
        assertEquals(listOf("lead", "lead", "bell", "bell", "bass", "bass", "pad", "pad"), Kids.MUSIC.map { it.look })
        assertTrue("the laser zap moved to Silly", "samples/laser-zap.wav" in state.project.kit.drop(32).take(8))
        assertEquals("the keys play a Music creature", 0, state.kidsPlus.piano())
        assertEquals("Major pentatonic", state.project.scale)
        assertFalse("a new kid starts without the ghosts, the FX jar or the chord key", has("kids-ghosts") || has("kids-jar-fx") || has("kids-chords"))
        waitFor("the kids' sounds to load") { soundsLoaded() }
        shot("kids-01-screen")

        // jars, speeds, pads, keys
        tap("kids-jar-1")
        assertEquals("the Drums jar is bank 2", 1, state.bank)
        tap("kids-speed-cheetah")
        assertEquals(140, state.project.bpm)
        tap("kids-speed-snail")
        assertEquals(80, state.project.bpm)
        state.kidsPadDown(0); state.kidsPadUp(0)
        state.kidsKeyDown(4); state.kidsKeyUp(4)

        // record: plays from the top with Rec on, and the same key stops it
        tap("kids-rec")
        assertTrue("Record plays", state.playing)
        assertTrue("Record records", state.live.rec)
        assertTrue(state.kidsRecEnd > 0L)
        tap("kids-rec")
        assertFalse(state.live.rec)
        tap("kids-play")
        assertFalse("the stoplight stops", state.playing)
        tap("kids-play")
        assertTrue("the stoplight plays", state.playing)
        tap("kids-play")

        // the voice pad: a take lands on it, kept as a kids' sound
        val tone = FloatArray(22050) { i -> (kotlin.math.sin(i * 2 * Math.PI * 440 / 44100) * .5).toFloat() }
        state.takeArrived(Sample("kid-voice", tone, 44100), Kids.VOICE_PAD)
        waitFor("the voice to save") { state.project.kit[Kids.VOICE_PAD].isNotEmpty() }
        val voice = state.project.kit[Kids.VOICE_PAD]
        assertEquals("kid", state.bench.item(voice)?.kind)
        assertEquals(voice, state.kidsVoiceKey())
        shot("kids-02-played")

        // ---- leaving: hold the X, then the sum
        rule.onNodeWithTag("kids-exit").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(800); settle()
        rule.onNodeWithTag("kids-exit").performTouchInput { up() }
        settle()
        assertTrue("holding the X opens the grown-ups' sum", has("kids-grownups"))
        shot("kids-03-sum")
        val m = Regex("""(\d+) \+ (\d+)""").find(textOf("kids-sum"))
        assertNotNull(m)
        val ans = m!!.groupValues[1].toInt() + m.groupValues[2].toInt()
        // a wrong answer keeps Kids mode
        tap("kids-num-1"); tap("kids-sum-ok")
        assertFalse(has("kids-leave"))
        val m2 = Regex("""(\d+) \+ (\d+)""").find(textOf("kids-sum"))!!
        val ans2 = m2.groupValues[1].toInt() + m2.groupValues[2].toInt()
        for (c in ans2.toString()) tap("kids-num-$c")
        tap("kids-sum-ok")
        assertTrue("the right answer shows the way out", has("kids-leave"))
        assertTrue(ans in 12..18)
        tap("kids-leave-clear")
        assertFalse(state.kidsMode)
        assertEquals("your mess comes back", fullKit, state.project.kit.toList())
        assertEquals("with its tempo", 127, state.project.bpm)
        assertTrue("the kids' voice is gone", state.bench.item(voice) == null)
        assertEquals("", state.kidsVoiceKey())
        assertFalse("the kids' mess is gone", File(ctx.filesDir, "kids/current.json").exists())
        assertTrue(has("tab-Pads"))
    }

    /** MM-P103: the chord key swaps eight notes for four chord keys; leaving while a song runs ends it and leaves. */
    @Test fun kidsChordsAndLeavingASong() {
        val grownNr = state.live.nr; val grownRate = state.live.nrRate
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { soundsLoaded() }
        // the chord key is opened by the second song; a grown-up can open everything
        assertFalse(has("kids-chords"))
        state.kidsPlus.openEverything(); settle()
        assertFalse(state.kidsChords)
        tap("kids-chords")
        assertTrue(state.kidsChords)
        for (i in 0 until 4) assertTrue("chord key $i", has("kids-chord-$i"))
        assertFalse("the eight keys step aside", has("kids-key-0"))
        val t0 = state.engine.triggers
        state.kidsChordDown(0); render(4); state.kidsChordUp(0); render(2)
        assertTrue("a chord key plays (${state.engine.triggers - t0} notes)", state.engine.triggers > t0)
        shot("kids-04-chords")
        tap("kids-chords")
        assertTrue("the eight keys come back", has("kids-key-0"))
        assertFalse("Repeat made way for the ghosts (MM-P125)", has("kids-repeat"))

        // leaving while a song runs ends it and leaves
        tap("kids-map"); tap("kids-song-1")
        assertEquals("kids", state.tut?.id)
        state.switchKids(false); settle()
        assertFalse(state.kidsMode)
        assertEquals(null, state.tut)
        assertEquals("the grown-up Repeat comes back", grownNr, state.live.nr)
        assertEquals(grownRate, state.live.nrRate, 1e-9)
    }

    /**
     * MM-P124 to P126 and P128: drag a creature onto the keys (drums wiggle back), a ghost keeps only its sound (5 s at
     * most), the FX jar changes the whole song while held, and the keys' creature opens full size.
     */
    @Test fun kidsDragGhostsFxAndCreature() {
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { soundsLoaded() }
        val kp = state.kidsPlus
        fun dragTo(from: String, to: String) {
            val a = rule.onNodeWithTag(from).fetchSemanticsNode().boundsInRoot
            val b = rule.onNodeWithTag(to).fetchSemanticsNode().boundsInRoot
            rule.onNodeWithTag(from).performTouchInput {
                down(center); moveBy(Offset(0f, 50f)); moveBy(Offset(0f, 50f))
                moveTo(b.center - a.topLeft); moveTo(b.center - a.topLeft + Offset(4f, 0f)); up()
            }
            rule.mainClock.advanceTimeBy(800); settle()
        }

        // MM-P124: a bass onto the keys; the keys play it
        dragTo("kids-pad-4", "kids-piano")
        assertEquals("the bass is on the keys", 4, kp.piano())
        val t0 = state.engine.triggers
        state.kidsKeyDown(2); render(4); state.kidsKeyUp(2); render(2)
        assertTrue("the keys play the bass", state.engine.triggers > t0)
        shot("kids-07-bass-on-keys")
        // a drum wiggles back
        tap("kids-jar-1")
        dragTo("kids-pad-0", "kids-piano")
        assertEquals("drums cannot go on the keys", 4, kp.piano())
        assertFalse("the drag is over", has("kids-dragging"))

        // MM-P125: ghosts, opened by the first song
        kp.openEverything(); settle()
        tap("kids-ghosts")
        assertEquals(Kids.VIEW_GHOSTS, kp.view)
        for (i in 0 until 8) assertTrue(has("kids-ghost-$i"))
        shot("kids-08-ghosts")
        // 1 s of quiet, 7 s of tone, 1 s of quiet: the ghost keeps the sound, cut to 5 s
        val rate = 44100
        val take = FloatArray(rate * 9) { i -> if (i < rate || i >= rate * 8) 0f else (kotlin.math.sin(i * 2 * Math.PI * 330 / rate) * .5).toFloat() }
        state.takeArrived(Sample("mic", take, rate), Kids.GHOST0)
        waitFor("the ghost to come alive") { state.project.kit[Kids.GHOST0].isNotEmpty() }
        val gk = state.project.kit[Kids.GHOST0]
        assertEquals("a ghost is a kids' sound", "kid", state.bench.item(gk)?.kind)
        val g = state.lib.load(gk)
        assertNotNull(g)
        assertTrue("no more than 5 seconds (${g!!.seconds()})", g.seconds() <= 5.01)
        assertTrue("the quiet start is gone", g.data.take(rate / 10).any { kotlin.math.abs(it) > .05f })
        assertTrue(has("kids-ghost-redo-0"))
        shot("kids-09-ghost-alive")
        // a ghost that came alive can go on the keys
        dragTo("kids-ghost-0", "kids-piano")
        assertEquals("the ghost is on the keys", Kids.GHOST0, kp.piano())
        // an empty ghost tapped listens (never the sound picker); a second tap stops it
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        tap("kids-ghost-1")
        assertEquals(null, state.overlay)
        if (state.micOn) { assertEquals(Kids.GHOST0 + 1, state.micPad); assertTrue(kp.ghostRecording(1)); shot("kids-09b-ghost-listens"); tap("kids-ghost-1") }
        waitFor("the ghost to stop listening") { !state.micOn }
        waitFor("the take to settle") { state.busy == null }

        // MM-P126: the FX jar
        tap("kids-jar-fx")
        assertEquals(Kids.VIEW_FX, kp.view)
        for (i in 0 until 6) assertTrue(has("kids-fx-$i"))
        rule.onNodeWithTag("kids-fx-1").performTouchInput { down(center) }; settle()
        assertEquals("holding the robot", listOf("ring"), kp.fxHeld.toList())
        shot("kids-10-fx")
        rule.onNodeWithTag("kids-fx-1").performTouchInput { up() }; settle()
        assertTrue("let go and the song comes back", kp.fxHeld.isEmpty())
        rule.onNodeWithTag("kids-fx-2").performTouchInput { down(center) }; settle()
        assertEquals(listOf("water"), kp.fxHeld.toList())
        rule.onNodeWithTag("kids-fx-2").performTouchInput { up() }; settle()

        // MM-P128: the keys' head opens their synth creature, the arrows step through the Music creatures
        tap("kids-jar-0")
        dragTo("kids-pad-4", "kids-piano")
        tap("kids-piano-head")
        assertTrue(kp.creatureOpen)
        assertTrue("the beast (Analog) shows", has("body-beast"))
        shot("kids-11-creature")
        tap("kids-creature-next")
        assertEquals("the next Music creature is on the keys", 5, kp.piano())
        assertTrue("two mouths (FM) show", has("body-fm"))
        tap("kids-creature-close")
        assertFalse(kp.creatureOpen)
    }

    /** MM-P127: four songs, each opening a part of Kids mode, kept on the shelf, and still made after a restart. */
    @Test fun kidsFourSongsOpenKidsMode() {
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { soundsLoaded() }
        val kp = state.kidsPlus
        tap("kids-map")
        assertTrue("the start screen shows", has("kids-map-screen"))
        shot("kids-12-map")
        tap("kids-song-3")
        assertEquals("songs open in order", null, state.tut)
        fun tick() { state.tutTick(); settle() }
        // review fix (Dec 19): a song ends on its recording; no Press Stop, Press Play: the finished song plays by itself
        fun recordAndPlay() {
            tap("kids-rec"); tick()
            tap("kids-rec"); tick()
            assertTrue("the finished song plays by itself", state.playing)
        }

        // song 1: a beat
        tap("kids-song-1")
        assertEquals("kids", state.tut?.id)
        assertTrue(has("tut-card"))
        tap("kids-jar-1"); tick()
        repeat(3) { state.kidsPadDown(0); render(2); state.kidsPadUp(0) }; render(2); tick()
        assertEquals("song 1 is on its recording step", 2, state.tutStep)
        // Stop while it records ends the take too; the made song then starts playing on its own under the sticker
        tap("kids-rec"); tick()
        tap("kids-play"); tick()
        assertEquals("song 1 is made", null, state.tut)
        assertTrue("the finished song plays by itself", state.playing)
        assertEquals(1, kp.songsDone)
        assertTrue("the sticker shows", has("kids-yay") && has("kids-yay-new"))
        shot("kids-13-song-1-made")
        tap("kids-yay-ok")
        assertTrue("song 1 opened the ghosts", has("kids-ghosts"))
        assertTrue(kp.onShelf(1))

        // song 2 (review fix, Dec 19): the ghosts song 1 opened. Sing into one, drag it onto the keys, play your own voice
        kp.openMap(); settle(); tap("kids-song-2")
        assertEquals("kids-2", state.tut?.id)
        tap("kids-ghosts"); tick(); tick()
        assertEquals("song 2 points at an empty ghost", 1, state.tutStep)
        val rate = 44100
        val sung = FloatArray(rate * 2) { i -> (kotlin.math.sin(i * 2 * Math.PI * 220 / rate) * .5).toFloat() }
        state.takeArrived(Sample("mic", sung, rate), Kids.GHOST0)
        waitFor("the ghost to come alive") { state.project.kit[Kids.GHOST0].isNotEmpty() }
        tick(); tick()
        assertEquals("song 2 is on its drag step", 2, state.tutStep)
        shot("kids-13b-song-2-drag-hand")
        kp.setPiano(Kids.GHOST0); tick(); tick()
        repeat(4) { state.kidsKeyDown(it); render(2); state.kidsKeyUp(it) }; tick()
        assertEquals("song 2 is on its recording step", 4, state.tutStep)
        recordAndPlay()
        assertEquals(2, kp.songsDone)
        tap("kids-yay-ok")
        assertTrue("song 2 opened the chord key", has("kids-chords"))

        // song 3: chords
        kp.openMap(); settle(); tap("kids-song-3")
        tap("kids-chords"); tick()
        state.kidsChordDown(1); render(4); state.kidsChordUp(1); tick()
        recordAndPlay()
        assertEquals(3, kp.songsDone)
        tap("kids-yay-ok")
        assertTrue("song 3 opened the FX jar", has("kids-jar-fx"))

        // song 4: the whole song, with a change
        kp.openMap(); settle(); tap("kids-song-4")
        assertEquals("kids-4", state.tut?.id)
        if (!state.playing) tap("kids-play"); tick()
        tap("kids-jar-fx"); tick(); tick()
        rule.onNodeWithTag("kids-fx-0").performTouchInput { down(center) }; settle()
        rule.onNodeWithTag("kids-fx-0").performTouchInput { up() }; tick()
        tap("kids-jar-1"); tick()
        recordAndPlay()
        assertEquals(4, kp.songsDone)
        assertTrue(kp.creaturesOpen)
        tap("kids-yay-ok")
        kp.openMap(); settle()
        for (n in 1..4) assertTrue("song $n is on the shelf", has("kids-shelf-$n"))
        shot("kids-14-all-songs")
        // a shelf song plays, and the mess before it is kept
        tap("kids-shelf-1")
        assertTrue(state.playing)
        assertTrue(kp.onShelf(0))
        state.kidsPlayStop(); settle()

        // saved progress survives a restart
        state.saveNow(); Thread.sleep(300); settle()
        val again = AppState(ctx)
        assertEquals(4, again.kidsPlus.songsDone)
        assertTrue(again.kidsPlus.creaturesOpen && again.kidsPlus.onShelf(4))
    }

    /** MM-P123: a kids' mess made before the Music jar changed gets the eight synths, and its hits stay with the pads. */
    @Test fun anOldKidsMessGetsTheMusicSynths() {
        state.switchKids(true); settle()
        state.switchKids(false); settle()
        Thread.sleep(300); settle()  // the kids' mess finishes saving before the old one is written over it
        val kit = Array(64) { "" }
        for (i in 0 until 8) kit[i] = Kids.OLD_MUSIC[i]
        val silly = listOf("goblin-burp", "gulp", "wet-sneeze", "snore-log", "spring-doink", "bubble-pop", "robot-cough", "slime-squelch")
        for (i in 0 until 8) kit[32 + i] = "samples/${silly[i]}.wav"
        kit[Kids.KEYS_PAD] = Kids.KEYS_SOUND
        val ks = kit.joinToString(",") { "\"$it\"" }
        val old = "{\"name\":\"Kids\",\"bpm\":110,\"kit\":[$ks],\"pats\":[{\"len\":16,\"steps\":{\"samples/glass-harp.wav\":\"1000100010001000\",\"samples/gulp.wav\":\"0010001000100010\"}}]}"
        File(ctx.filesDir, "kids").mkdirs()
        File(ctx.filesDir, "kids/current.json").writeText(old)
        state.switchKids(true); settle()
        assertEquals(Kids.MUSIC.map { it.key }, state.project.kit.take(8).toList())
        assertEquals("the first creature keeps the glass harp's hits", 4, state.project.pat().steps[Kids.MUSIC[0].key]?.count { it } ?: 0)
        assertEquals("the laser zap took the gulp's pad and hits", "samples/laser-zap.wav", state.project.kit[33])
        assertEquals(4, state.project.pat().steps["samples/laser-zap.wav"]?.count { it } ?: 0)
        assertEquals("the old keys sound stays for its notes", Kids.KEYS_SOUND, state.project.kit[Kids.KEYS_PAD])
    }

    @Test fun kidsModeSurvivesARestart() {
        state.switchKids(true); settle()
        state.saveNow(); Thread.sleep(300); settle()
        val again = AppState(ctx)
        assertTrue("a kid can't leave by closing the app", again.kidsMode)
        assertEquals(Kids.JARS[0].second, again.project.kit.take(8).toList())
        assertTrue("the Music synths come back with their patches", (0 until 8).all { again.project.synth(again.project.kit[it]) != null })
    }
}
