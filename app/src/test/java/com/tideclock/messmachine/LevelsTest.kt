package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * MM-P64 to MM-P66 (Tyler's go, Dec 13): a new install starts at Grub with a small Play page; lessons open the levels
 * one by one, each with What the FAQ's card and a glow; Skip ahead and Everything on open them without lessons; a
 * lesson shows what it teaches even before its level.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class LevelsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState

    @Before fun setUp() {
        UiFlags.testing = true
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // a brand new install: level 1 (the test flag alone would start everyone at Moth)
        ctx.getSharedPreferences("mess", 0).edit().putInt("guideSeen", BuildConfig.VERSION_CODE).putBoolean("click", false)
            .putInt("countIn", 0).putInt("learnLevel", 1).commit()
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
    private fun tap(tag: String) { rule.onNodeWithTag(tag).also { try { it.performScrollTo() } catch (_: AssertionError) {} }.performClick(); rule.mainClock.advanceTimeBy(400); settle() }
    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }
    private fun finish(id: String) { state.startTutorial(Tutorials.all.first { it.id == id }); settle(); state.endTutorial(true); settle() }

    @Test fun levelsFlow() {
        // ---- Grub: the small Play page
        assertEquals(1, state.learnLevel)
        shot("levels-01-grub")
        assertTrue("Play is there", has("tab-Pads"))
        assertTrue("Sounds is there", has("tab-Sounds"))
        assertTrue("Hold is there", has("hold-toggle"))
        assertTrue("the loop key is there", has("loop-open"))
        for (t in listOf("tab-Synth", "tab-Steps", "tab-Perform", "chords-toggle", "repeat-toggle", "mute-key", "midi-key", "mixer-key", "banks", "performrow", "keysbar-open", "face-key", "beatbox-key", "face-beat-row", "tab-Live"))
            assertFalse("$t waits for its level", has(t))
        state.tab = Tab.Synth; settle()
        assertEquals("a page whose level is shut stays shut", Tab.Pads, state.tab)
        assertFalse("pad swipes wait for Inchworm", state.swipeDoes("up"))
        state.loopKeySwipe("up"); settle()
        state.toggleChords(); assertEquals("Chords wait for Caterpillar", "off", state.chordMode)

        // ---- a lesson shows what it teaches, before its level
        state.startTutorial(Tutorials.all.first { it.id == "synth" }); settle()
        assertTrue("the Synth lesson opens the Synth", state.opens(Feat.SYNTH))
        state.endTutorial(false); settle()
        assertFalse("after the lesson the Synth is shut again", state.opens(Feat.SYNTH))
        assertEquals(Tab.Pads, state.tab)

        // ---- Inchworm: Pads and banks, then Hold
        finish("pads")
        assertEquals("one lesson is not enough", 1, state.learnLevel)
        finish("hold")
        assertEquals(2, state.learnLevel)
        assertEquals("What the FAQ announces Inchworm", 2, state.levelUpShow)
        assertTrue(has("levelup"))
        shot("levels-02-inchworm-card")
        tap("levelup-ok")
        assertEquals(0, state.levelUpShow)
        assertTrue("what Inchworm opened glows", Feat.STEPS in state.glowFeats)
        assertTrue("the Seq tab is out", has("tab-Steps"))
        assertTrue("the banks are out", has("banks"))
        assertTrue("Repeat is out", has("repeat-toggle"))
        assertTrue("pad swipes work", state.swipeDoes("up"))
        assertFalse("the Synth still waits", has("tab-Synth"))
        // MM-R6 (Dec 27): Face and Beatbox open at Inchworm, Live waits for Cocoon
        assertTrue("Face is out", has("face-key"))
        assertTrue("Beatbox is out", has("beatbox-key"))
        assertFalse("Live still waits", has("tab-Live"))
        // Fix list D7: an empty pad's word chip offers no SYNTH before Cocoon (the left swipe does nothing yet)
        run {
            val d = (0 until 16).firstOrNull { state.project.kit[state.bank * 16 + it].isEmpty() }
            if (d != null) {
                val w = state.emptyPads.wordsFor("pad-$d")
                assertTrue("an empty pad's words at Inchworm: $w", "left" !in w && "up" in w && com.tideclock.messmachine.ui.SwipeMarks.words("pad-$d") == w)
            }
        }
        shot("levels-03-inchworm")

        // ---- the Learn page: the level jars and Skip ahead
        state.overlay = Overlay.Learn; settle()
        assertTrue(has("learn-levels"))
        shot("levels-04-learn")
        tap("learn-skip")
        assertEquals("Skip ahead opens Caterpillar", 3, state.learnLevel)
        assertEquals(3, state.levelUpShow)
        tap("levelup-ok")
        state.overlay = null; settle()
        assertTrue("Chords are out", has("chords-toggle"))
        assertTrue("the key panel is out", has("keysbar-open"))

        // ---- Settings: Everything on, then off again
        state.switchEverything(true); settle()
        assertEquals(Levels.TOP, state.learnLevel)
        assertEquals("Everything on needs no card", 0, state.levelUpShow)
        assertTrue(has("tab-Synth")); assertTrue(has("tab-Perform")); assertTrue(has("midi-key")); assertTrue("MM-R6: Live is out", has("tab-Live"))
        state.tab = Tab.Synth; settle()
        assertEquals(Tab.Synth, state.tab)
        state.tab = Tab.Pads; settle()
        state.switchEverything(false); settle()
        assertEquals("off goes back to what the lessons earned", 2, state.learnLevel)

        // ---- Moth needs any three more lessons once Cocoon is reached
        assertEquals(1, Levels.earned(setOf("pads"), false))
        assertEquals(4, Levels.earned(setOf("pads", "hold", "padiano", "steps", "live", "synth", "sphere", "sheet"), false))
        assertEquals(4, Levels.earned(setOf("pads", "hold", "padiano", "steps", "live", "synth", "sphere", "sheet", "roll", "bake"), false))
        assertEquals(5, Levels.earned(setOf("pads", "hold", "padiano", "steps", "live", "synth", "sphere", "sheet", "roll", "bake"), true))
    }

    @Test fun anUpdateKeepsEverything() {
        // a phone that had the app before this build: Moth, nothing hidden
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("mess", 0).edit().remove("learnLevel").commit()
        val old = AppState(ctx)
        assertEquals(Levels.TOP, old.learnLevel)
        assertTrue(old.opens(Feat.DESK))
    }
}
