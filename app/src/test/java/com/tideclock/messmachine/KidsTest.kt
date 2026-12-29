package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import org.junit.Assert.assertNull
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
    // MM-DS6 (Dec 28): a legend's tag sits on its plate and the words on the text inside, so read the node and what it holds
    private fun textOf(tag: String): String {
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): String =
            n.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString("") { it.text } + n.children.joinToString("") { walk(it) }
        return walk(rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().first())
    }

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
        // Dec 22: a new kid's ghosts, FX jar and chord key are on the board, greyed and locked, with their level
        assertFalse("a new kid cannot use the ghosts, the FX jar or the chord key yet", has("kids-ghosts") || has("kids-jar-fx") || has("kids-chords"))
        assertTrue("the locked keys still show", has("kids-lock-ghosts") && has("kids-lock-fx") && has("kids-lock-chords"))
        // Fix list D9: each locked key wears its level in the map's round number badge, the same on all three
        for ((lv, key) in listOf(5 to "fx", 2 to "ghosts", 3 to "chords")) {
            assertTrue("the $key key wears level $lv's badge", has("kids-lock-level-$lv") &&
                rule.onAllNodes(androidx.compose.ui.test.hasText("$lv") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("kids-lock-level-$lv")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
            assertEquals("its level is the one the game opens it at", lv, Kids.levelOf(key))
        }
        assertTrue("no short LV spelling is left", rule.onAllNodesWithText("LV", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        waitFor("the kids' sounds to load") { soundsLoaded() }
        shot("kids-01-screen")
        tap("kids-lock-fx")
        assertEquals("a locked key says which level opens it", null, state.tut)
        assertTrue(state.toast?.contains("Level 5") == true)
        assertEquals("a locked key opens nothing", 0, state.kidsPlus.view)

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

        // MM-P125: ghosts, opened by level 1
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

    /**
     * MM-P127, Dec 22: eight levels, each opening a part of Kids mode and giving the buddy a reward, each card saying
     * LEVEL n OF 8, every song kept on the shelf, and all of it still made after a restart.
     */
    @Test fun kidsEightLevels() {
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { soundsLoaded() }
        val kp = state.kidsPlus
        assertEquals(1, kp.level)
        tap("kids-map")
        assertTrue("the start screen shows", has("kids-map-screen"))
        assertEquals("LEVEL 1 OF 8", textOf("kids-level-count"))
        for (n in 1..8) assertTrue("level $n is on the path", has("kids-song-$n"))
        // Fix list D18: the reward squares are big enough to read (32 dp), in two rows of four
        val rw = (0 until 8).map { rule.onNodeWithTag("kids-reward-$it").fetchSemanticsNode().boundsInRoot }
        assertTrue("reward squares are 32 dp", rw.all { it.width / rule.density.density >= 31f })
        assertEquals("two rows", 2, rw.map { it.top.toInt() }.distinct().size)
        shot("kids-12-map")
        tap("kids-song-3")
        assertEquals("levels open in order", null, state.tut)
        fun tick() { state.tutTick(); settle() }
        // review fix (Dec 19): a level ends on its recording and the finished song plays by itself
        fun recordAndPlay() {
            tap("kids-rec"); tick()
            tap("kids-rec"); tick()
            assertTrue("the finished song plays by itself", state.playing)
        }
        fun start(n: Int) {
            if (kp.yay > 0) tap("kids-yay-ok")
            // the map scrolls (its reward rows grew with Fix list D18): bring the stop into view first
            kp.openMap(); settle(); rule.onNodeWithTag("kids-song-$n").performScrollTo(); settle(); tap("kids-song-$n")
            assertEquals("level $n runs", if (n == 1) "kids" else "kids-$n", state.tut?.id)
            assertEquals("the card says which level", "LEVEL $n OF 8: " + state.tut!!.title.uppercase(), textOf("tut-title"))
            // Fix list D13: game words on a kids card, and the steps as dots (no second count in words)
            assertTrue("the steps show as dots", has("tut-dots"))
            assertTrue("no \"1 of 3\" beside the level", rule.onAllNodesWithText("1 of ${state.tut!!.steps.size}", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
            assertTrue("Skip and Stop, not lesson words", rule.onAllNodesWithText("Stop lesson", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("Skip step", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
            shot("kids-lv$n-start")
        }
        fun made(n: Int, opens: String?) {
            assertEquals("level $n is made", null, state.tut)
            assertTrue(kp.done(n))
            assertEquals(n + 1, kp.level)
            assertTrue("the level card shows", has("kids-yay") && has("kids-yay-buddy"))
            // Fix list D14: the prize just won shows on its own beside the buddy, and NEW! is the key as the board draws it
            assertTrue("the level card shows the prize just won", has("kids-yay-prize"))
            if (opens != null) { assertTrue("level $n opened $opens", kp.isOpen(opens) && has("kids-yay-new") && has("kids-yay-new-$opens")); assertTrue(opens in kp.fresh) }
            if (n < 8) assertEquals("NEXT: LEVEL ${n + 1}", textOf("kids-yay-next"))
            assertNull("Fix list D18: no level message lingers behind the card", state.toast)
            shot("kids-lv$n-made")
            assertTrue(kp.onShelf(n))
        }
        val rate = 44100
        fun sing(secs: Double): FloatArray = FloatArray((rate * secs).toInt()) { i -> (kotlin.math.sin(i * 2 * Math.PI * 220 / rate) * .5).toFloat() }

        // level 1: a beat. Stop while it records ends the take too
        start(1)
        tap("kids-jar-1"); tick()
        repeat(3) { state.kidsPadDown(0); render(2); state.kidsPadUp(0) }; render(2); tick()
        assertEquals("level 1 is on its recording step", 2, state.tutStep)
        tap("kids-rec"); tick()
        tap("kids-play"); tick()
        assertTrue(state.playing)
        made(1, "ghosts")
        tap("kids-yay-ok")
        assertTrue("level 1 opened the ghosts", has("kids-ghosts") && !has("kids-lock-ghosts"))

        // level 2: one short note in a ghost (1 second at most), onto the keys
        start(2)
        tap("kids-ghosts"); tick(); tick()
        assertEquals("level 2 points at an empty ghost", 1, state.tutStep)
        assertTrue("the level says short sounds work best", state.tut!!.steps[1].text.contains("short"))
        assertEquals("ghosts keep 1 second until level 6", 1000L, kp.ghostMs())
        state.takeArrived(Sample("mic", sing(3.0), rate), Kids.GHOST0)
        waitFor("the ghost to come alive") { state.project.kit[Kids.GHOST0].isNotEmpty() }
        assertTrue("a short ghost keeps 1 second", state.lib.load(state.project.kit[Kids.GHOST0])!!.seconds() <= 1.01)
        tick(); tick()
        assertEquals("level 2 is on its drag step", 2, state.tutStep)
        shot("kids-lv2-drag")
        kp.setPiano(Kids.GHOST0); tick(); tick()
        repeat(4) { state.kidsKeyDown(it); render(2); state.kidsKeyUp(it) }; tick()
        assertEquals("level 2 is on its recording step", 4, state.tutStep)
        recordAndPlay()
        made(2, "chords")

        // level 3: chords
        start(3)
        tap("kids-chords"); tick()
        state.kidsChordDown(1); render(4); state.kidsChordUp(1); tick()
        recordAndPlay()
        made(3, "drums")

        // level 4: make a drum set. The drum maker's take is four noises; they land on four of the kid's own pads
        start(4)
        tap("kids-jar-1"); tick()
        tap("kids-jar-1"); tick()
        assertTrue("the Drums jar tapped again shows your own drums", kp.onMine && has("kids-drum-maker"))
        assertEquals(2, state.tutStep)
        tick()
        state.takeArrived(Sample("mic", fourHits(rate), rate), Kids.DRUM_MAKER)
        waitFor("the drum set to land") { kp.drumSets > 0 }
        tick(); tick()
        assertEquals("level 4 is on its drums step", 3, state.tutStep)
        repeat(3) { kp.mineDown(it); render(2); kp.mineUp(it) }; render(2); tick()
        recordAndPlay()
        made(4, "fx")

        // level 5: the FX jar
        start(5)
        if (!state.playing) tap("kids-play"); tick()
        tap("kids-jar-fx"); tick(); tick()
        rule.onNodeWithTag("kids-fx-0").performTouchInput { down(center) }; settle()
        rule.onNodeWithTag("kids-fx-0").performTouchInput { up() }; tick()
        tap("kids-jar-1"); tick()
        recordAndPlay()
        made(5, "long")
        assertEquals("level 5 made: ghosts keep 5 seconds", 5000L, kp.ghostMs())

        // level 6: a longer ghost tune
        start(6)
        tap("kids-ghosts"); tick(); tick()
        state.takeArrived(Sample("mic", sing(3.0), rate), Kids.GHOST0 + 1)
        waitFor("the long ghost to come alive") { state.project.kit[Kids.GHOST0 + 1].isNotEmpty() }
        assertTrue("a long ghost keeps its 3 seconds", state.lib.load(state.project.kit[Kids.GHOST0 + 1])!!.seconds() > 2.5)
        tick(); tick()
        kp.setPiano(Kids.GHOST0 + 1); tick(); tick()
        repeat(4) { state.kidsKeyDown(it); render(2); state.kidsKeyUp(it) }; tick()
        recordAndPlay()
        made(6, "creature")

        // level 7: the keys' creature
        start(7)
        tap("kids-piano-head"); tick(); tick()
        assertTrue(kp.creatureOpen)
        repeat(4) { state.kidsKeyDown(it); render(2); state.kidsKeyUp(it) }; tick()
        recordAndPlay()
        made(7, null)

        // level 8: the big show
        start(8)
        if (!state.playing) tap("kids-play"); tick()
        tap("kids-jar-1"); tick()
        repeat(4) { state.kidsPadDown(0); render(2); state.kidsPadUp(0) }; render(2); tick()
        tap("kids-jar-fx"); tick()
        rule.onNodeWithTag("kids-fx-1").performTouchInput { down(center) }; settle()
        rule.onNodeWithTag("kids-fx-1").performTouchInput { up() }; tick()
        recordAndPlay()
        made(8, null)
        assertEquals(9, kp.level)
        tap("kids-yay-ok")
        kp.openMap(); settle()
        assertEquals("ALL 8 DONE!", textOf("kids-level-count"))
        for (n in 1..8) assertTrue("level $n's song is on the shelf", has("kids-shelf-$n"))
        for (i in 0 until 8) assertTrue("reward $i is won", kp.done(i + 1))
        shot("kids-14-all-levels")
        // a shelf song plays, and the mess before it is kept
        // the shelf sits under the eight levels: scroll down to it
        rule.onNodeWithTag("kids-shelf-1").performScrollTo().performClick(); rule.mainClock.advanceTimeBy(400); settle()
        shot("kids-14b-shelf")
        assertTrue(state.playing)
        assertTrue(kp.onShelf(0))
        state.kidsPlayStop(); settle()

        // saved progress survives a restart
        state.saveNow(); Thread.sleep(300); settle()
        val again = AppState(ctx)
        assertEquals(8, again.kidsPlus.levelsDone)
        assertTrue(again.kidsPlus.creaturesOpen && again.kidsPlus.longGhosts && again.kidsPlus.onShelf(8))
    }

    /** Four noises (a thud, a ringing pot, a snap, a soft tap) in one 4 second take over a little room hiss. */
    private fun fourHits(rate: Int): FloatArray {
        val r = java.util.Random(4)
        val take = FloatArray(rate * 4) { ((r.nextDouble() * 2 - 1) * .002).toFloat() }
        val at = doubleArrayOf(.4, 1.3, 2.2, 3.1); val amp = doubleArrayOf(.9, .3, .6, .15)
        for (h in 0 until 4) {
            val a = (at[h] * rate).toInt()
            for (k in 0 until rate / 2) {
                if (a + k >= take.size) break
                val t = k / rate.toDouble()
                val v = when (h) { 0 -> kotlin.math.sin(2 * Math.PI * 70 * t) * kotlin.math.exp(-t / .05); 1 -> kotlin.math.sin(2 * Math.PI * 2200 * t) * kotlin.math.exp(-t / .12); else -> (r.nextDouble() * 2 - 1) * kotlin.math.exp(-t / .03) }
                take[a + k] += (amp[h] * v).toFloat()
            }
        }
        return take
    }

    /**
     * Dec 22, make a drum set: the drum maker cuts one take of four noises onto four of the kid's own pads (the Drums
     * jar's second page), each a kids' sound that plays; a new set takes the old one's place and Oops brings it back.
     */
    @Test fun kidsDrumSet() {
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { soundsLoaded() }
        val kp = state.kidsPlus
        tap("kids-jar-1"); tap("kids-jar-1")
        assertFalse("the Drums jar has no second page before level 4", kp.onMine)
        kp.openEverything(); settle()
        tap("kids-jar-1")
        assertTrue("now it does", kp.onMine)
        for (i in 0 until Kids.MINE) assertTrue(has("kids-mine-$i"))
        assertTrue(has("kids-drum-maker"))
        // Fix list D18: five noises' pictures and then two plain "+" pads (no picture repeats)
        assertEquals(listOf("kick", "hat", "snare", "shaker", "clap", "any", "any"), (0 until Kids.MINE).map { Kids.tipFor(it).first })
        // the ghosts key's 1s / 5s chip sits inside the key's edge
        rule.onAllNodesWithTag("kids-ghost-secs", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.let { chip ->
            val key = rule.onNodeWithTag("kids-ghosts").fetchSemanticsNode().boundsInRoot
            assertTrue("the ghosts key's chip is inside its border", chip.boundsInRoot.top >= key.top + 4f * rule.density.density && chip.boundsInRoot.right <= key.right - 4f * rule.density.density)
        }
        shot("kids-15-drums-empty")
        val rate = 44100
        state.takeArrived(Sample("mic", fourHits(rate), rate), Kids.DRUM_MAKER)
        waitFor("the drum set to land") { kp.drumSets > 0 }
        val mine = (0 until Kids.MINE).map { state.project.kit[Kids.MINE0 + it] }
        assertEquals("four noises, four pads: $mine", 4, mine.count { it.isNotEmpty() })
        assertTrue("in order from the first pad", mine.take(4).all { it.isNotEmpty() })
        for (k in mine.take(4)) assertEquals("a kids' sound", "kid", state.bench.item(k)?.kind)
        assertTrue("each drum is short", mine.take(4).all { state.lib.load(it)!!.seconds() <= Kids.DRUM_LONGEST + .01 })
        assertEquals("nothing goes on the drum maker's pad", "", state.project.kit[Kids.DRUM_MAKER])
        val t0 = state.engine.triggers
        kp.mineDown(1); render(4)
        assertTrue("your drum pulses as it sounds (Fix list D8)", state.pulse.level(Kids.MINE0 + 1) > 0f)
        kp.mineUp(1); render(2)
        assertTrue("your drum plays", state.engine.triggers > t0)
        shot("kids-16-drums-made")
        // a drum cannot go on the keys (it wiggles back)
        assertFalse(kp.canPiano(Kids.MINE0))
        // a second set of two noises takes the first one's place; Oops brings the four back
        val two = FloatArray(rate * 2); val r = java.util.Random(9)
        for (h in 0 until 2) { val a = (.3 + h * .9) * rate; for (k in 0 until rate / 10) two[a.toInt() + k] += (.6 * (r.nextDouble() * 2 - 1) * kotlin.math.exp(-k / (rate * .02))).toFloat() }
        state.takeArrived(Sample("mic", two, rate), Kids.DRUM_MAKER)
        waitFor("the second set to land") { kp.drumSets > 1 }
        // Fix list D11: each new drum takes its own pad's place; the drums it made no noise for stay
        val after = (0 until Kids.MINE).map { state.project.kit[Kids.MINE0 + it] }
        assertTrue("two new drums on the first two pads: $after", after[0] != mine[0] && after[1] != mine[1] && after[0].isNotEmpty() && after[1].isNotEmpty())
        assertEquals("the others stay", mine.drop(2), after.drop(2))
        tap("kids-oops")
        assertEquals("Oops brings the four back", mine, (0 until Kids.MINE).map { state.project.kit[Kids.MINE0 + it] })
        // a quiet take makes nothing and says so
        state.takeArrived(Sample("mic", FloatArray(rate), rate), Kids.DRUM_MAKER)
        waitFor("the quiet take to settle") { state.busy == null }
        assertEquals(mine, (0 until Kids.MINE).map { state.project.kit[Kids.MINE0 + it] })
    }

    /**
     * Fix list D11 (Dec 22 usability review): the drum maker listens in slots, one per noise. A heard hit moves the picture
     * on (a moment later); a slot that hears nothing moves on after its wait. Each slot keeps one noise, so the soft
     * hi-hat is not thrown away for louder ones, and slot n's noise lands on pad n, which wears noise n's picture.
     */
    @Test fun kidsDrumMakerSlots() {
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { soundsLoaded() }
        val kp = state.kidsPlus
        kp.openEverything(); settle()
        val d = kp.drums
        val rate = com.tideclock.messmachine.KidsDrums.RATE
        val rnd = java.util.Random(7)
        // the noise for each slot: a box thud, a very soft pot tap, a rice slap, nothing for the keys, a loud clap
        val amp = doubleArrayOf(.9, .02, .5, 0.0, .95)
        fun noise(k: Int, t: Int): Float {
            val tt = t / rate.toDouble()
            return (amp[k] * when (k) {
                0 -> Math.sin(2 * Math.PI * 70 * tt) * Math.exp(-tt / .05)
                1 -> Math.sin(2 * Math.PI * 2400 * tt) * Math.exp(-tt / .08)
                else -> (rnd.nextDouble() * 2 - 1) * Math.exp(-tt / .03)
            }).toFloat()
        }
        rule.runOnUiThread { d.want = -1; d.begin(poll = false) }
        assertEquals("the drum maker asks for the five noises", 5, d.pads.size)
        val take = ArrayList<Float>()
        val slotAt = IntArray(5) { -1 }; slotAt[0] = 0
        val heardAt = IntArray(5) { -1 }
        var noiseAt = (.4 * rate).toInt()
        var lastSlot = 0
        while (take.size < rate * 40) {
            val chunk = FloatArray(2048) { j ->
                val t = take.size + j
                ((rnd.nextDouble() * 2 - 1) * .001).toFloat() + (if (t >= noiseAt && t - noiseAt < rate / 2) noise(lastSlot, t - noiseAt) else 0f)
            }
            for (v in chunk) take.add(v)
            d.ear.hear(chunk)
            rule.runOnUiThread { d.step(take.size.toLong()) }
            if (d.heard && heardAt[d.slot] < 0) heardAt[d.slot] = take.size
            if (d.slot != lastSlot) { lastSlot = d.slot; slotAt[lastSlot] = take.size; noiseAt = take.size + (.5 * rate).toInt() }
            if (lastSlot == 4 && (d.heard && take.size > heardAt[4] + rate * Kids.DRUM_SETTLE_MS / 1000 + 4096)) break
        }
        println("D11 slots start at ${slotAt.toList()} heard at ${heardAt.toList()}")
        assertTrue("every slot was reached", slotAt.all { it >= 0 })
        assertTrue("the box was heard and the next picture came a moment later", heardAt[0] in 0 until rate && slotAt[1] - heardAt[0] < rate * 1.3)
        assertTrue("the soft pot tap was heard too", heardAt[1] >= 0)
        assertTrue("the keys' slot heard nothing and moved on after its wait", heardAt[3] < 0 && slotAt[4] - slotAt[3] >= rate * Kids.DRUM_WAIT_MS / 1000 - 4096)
        // the take lands: one drum per slot that heard a noise, on its own pad
        val before = (0 until Kids.MINE).map { state.project.kit[Kids.MINE0 + it] }
        state.takeArrived(Sample("mic", take.toFloatArray(), rate), Kids.DRUM_MAKER)
        waitFor("the drums to land") { kp.drumSets > 0 }
        val mine = (0 until Kids.MINE).map { state.project.kit[Kids.MINE0 + it] }
        for (i in listOf(0, 1, 2, 4)) assertTrue("pad ${i + 1} (${Kids.tipFor(i).first}) has its noise: $mine", mine[i].isNotEmpty() && mine[i] != before[i])
        assertEquals("the shaker pad heard nothing and keeps what it had", before[3], mine[3])
        assertEquals("the last two pads are not the drum maker's", before.drop(5), mine.drop(5))
        // the soft hi-hat kept its own slot: its drum is the quiet pot, not a louder neighbour
        fun peak(k: String) = state.lib.load(k)!!.data.maxOf { Math.abs(it) }
        val hat = peak(mine[1])
        assertTrue("the hi-hat pad holds the soft tap (peak $hat), the clap pad the clap (${peak(mine[4])})", hat < .05f && peak(mine[4]) > .3f)
        assertEquals("the pad's picture is its slot's noise", "hat", Kids.tipFor(1).first)
        // a tap on an empty drum listens for that one noise only
        rule.runOnUiThread { state.edit { kit[Kids.MINE0 + 6] = "" }; d.want = 6; d.begin(poll = false) }
        assertEquals("one slot, pad 7 (any noise)", listOf(6), d.pads.toList())
        assertEquals("any", Kids.tipFor(6).first)
        rule.runOnUiThread { d.end() }
    }

    /** Dec 22: the four songs an install made before become levels 1, 2, 3 and 5; what they opened stays open. */
    @Test fun oldSongProgressMovesToLevels() {
        state.switchKids(true); settle()
        state.saveNow(); Thread.sleep(300); settle()
        File(ctx.filesDir, "kids").mkdirs()
        File(ctx.filesDir, "kids/shelf-4.json").writeText(state.project.toJson())
        ctx.getSharedPreferences("mess", 0).edit().putInt("kidsGameV", 1).putInt("kidsSongs", 4).remove("kidsLevels").commit()
        val again = AppState(ctx)
        val kp = again.kidsPlus
        assertEquals("songs 1 to 4 are levels 1, 2, 3 and 5", listOf(1, 2, 3, 5), (1..8).filter { kp.done(it) })
        assertEquals("the kid is on the new drum set level", 4, kp.level)
        assertTrue("the FX jar and the creatures stay open", kp.fxOpen && kp.creaturesOpen && kp.ghostsOpen && kp.chordsOpen)
        assertTrue("the whole song's record moved to level 5", kp.onShelf(5) && !kp.onShelf(4))
        assertTrue(File(ctx.filesDir, "kids/shelf-5.json").exists())
        // two songs made: levels 1 and 2, nothing more open
        ctx.getSharedPreferences("mess", 0).edit().putInt("kidsGameV", 1).putInt("kidsSongs", 2).commit()
        val two = AppState(ctx).kidsPlus
        assertEquals(listOf(1, 2), (1..8).filter { two.done(it) })
        assertTrue(two.chordsOpen)
        assertFalse(two.fxOpen || two.drumsOpen || two.creaturesOpen)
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
