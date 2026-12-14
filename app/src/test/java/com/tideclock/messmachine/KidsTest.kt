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

    @Test fun kidsModeSurvivesARestart() {
        state.switchKids(true); settle()
        state.saveNow(); Thread.sleep(300); settle()
        val again = AppState(ctx)
        assertTrue("a kid can't leave by closing the app", again.kidsMode)
        assertEquals(Kids.JARS[0].second, again.project.kit.take(8).toList())
    }
}
