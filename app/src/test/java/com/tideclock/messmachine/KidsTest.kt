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
        assertEquals("the keys' sound", Kids.KEYS_SOUND, state.project.kit[Kids.KEYS_PAD])
        assertEquals("Major pentatonic", state.project.scale)
        waitFor("the kids' sounds to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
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

    /** MM-P103: the chord key swaps eight notes for four chord keys, Repeat steps off, eighths, sixteenths, and the kids' lesson runs on its own practice mess. */
    @Test fun kidsChordsRepeatAndLesson() {
        val grownNr = state.live.nr; val grownRate = state.live.nrRate
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
        fun render(blocks: Int) { repeat(blocks) { state.engine.render(FloatArray(512), 256) } }

        // chords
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

        // repeat
        assertEquals("Repeat starts off in Kids mode", 0, state.kidsRepeat)
        tap("kids-repeat")
        assertEquals(1, state.kidsRepeat); assertTrue(state.live.nr); assertEquals(2.0, state.live.nrRate, 1e-9)
        val t1 = state.engine.triggers
        state.kidsPadDown(1); render(320); state.kidsPadUp(1); render(2)
        assertTrue("a held creature repeats (${state.engine.triggers - t1} hits)", state.engine.triggers - t1 >= 3)
        tap("kids-repeat")
        assertEquals(2, state.kidsRepeat); assertEquals(1.0, state.live.nrRate, 1e-9)
        shot("kids-05-repeat")
        tap("kids-repeat")
        assertEquals(0, state.kidsRepeat); assertFalse(state.live.nr)

        // the lesson: on a fresh kids' mess, five steps, and the kids' own mess comes back
        state.kidsSpeed(2); settle()
        val kidsBpm = state.project.bpm
        tap("kids-lesson")
        assertEquals("kids", state.tut?.id)
        assertTrue(has("tut-card"))
        assertEquals("the practice mess is a kids' mess", Kids.JARS[0].second, state.project.kit.take(8).toList())
        waitFor("the lesson's sounds to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
        shot("kids-06-lesson")
        state.kidsPadDown(0); render(4); state.kidsPadUp(0); state.tutTick(); settle()
        assertEquals("step 1: tap a creature", 1, state.tutStep)
        tap("kids-repeat")
        state.kidsPadDown(1); render(320); state.kidsPadUp(1); state.tutTick(); settle()
        assertEquals("step 2: Repeat and hold", 2, state.tutStep)
        if (!state.kidsChords) tap("kids-chords")
        state.kidsChordDown(2); render(4); state.kidsChordUp(2); state.tutTick(); settle()
        assertEquals("step 3: a chord", 3, state.tutStep)
        tap("kids-rec"); state.tutTick()
        assertEquals("recording has not ended yet", 3, state.tutStep)
        tap("kids-rec"); state.tutTick(); settle()
        assertEquals("step 4: record", 4, state.tutStep)
        tap("kids-play"); state.tutTick()
        tap("kids-play"); state.tutTick(); settle()
        assertEquals("the lesson ends", null, state.tut)
        assertEquals("the lesson ran on the kids' own mess", kidsBpm, state.project.bpm)
        assertTrue("the song keeps playing after the lesson (CR-4)", state.playing)
        state.kidsPlayStop(); settle()
        assertTrue(state.kidsMode)
        assertFalse("the kids' lesson is not a grown-up level lesson", "kids" in state.tutsDone)

        // leaving while the lesson runs ends it and leaves
        tap("kids-lesson")
        assertEquals("kids", state.tut?.id)
        state.switchKids(false); settle()
        assertFalse(state.kidsMode)
        assertEquals(null, state.tut)
        assertEquals("the grown-up Repeat comes back", grownNr, state.live.nr)
        assertEquals(grownRate, state.live.nrRate, 1e-9)
    }

    @Test fun kidsModeSurvivesARestart() {
        state.switchKids(true); settle()
        state.saveNow(); Thread.sleep(300); settle()
        val again = AppState(ctx)
        assertTrue("a kid can't leave by closing the app", again.kidsMode)
        assertEquals(Kids.JARS[0].second, again.project.kit.take(8).toList())
    }
}
