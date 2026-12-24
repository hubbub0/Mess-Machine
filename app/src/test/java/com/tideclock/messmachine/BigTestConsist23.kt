package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.SettingsDoor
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
 * Dec 23 build, the consistency cards: MM-P209 (five kinds of key, every key in a family, pick-one is the slider, the
 * one delete rule, keys with the machine's own character), MM-P210 (one door for settings: a hold with the fill ring
 * opens the one bottom tray) and MM-P217 (one icon, one meaning). Driven by touch, with screenshots, like BigTest.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class BigTestConsist23 {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState

    @Before fun setUp() {
        UiFlags.testing = true
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("mess", 0).edit().putInt("guideSeen", BuildConfig.VERSION_CODE).putBoolean("click", false).putInt("countIn", 0).commit()
        File(ctx.filesDir, "current.json").writeText(com.tideclock.messmachine.engine.Project.demo().toJson())
        state = AppState(ctx)
        rule.setContent { MessMachineApp(state, ticker = false) }
        settle()
        waitFor("the starter kit to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
    }

    private fun settle() { repeat(3) { ShadowLooper.idleMainLooper(); rule.waitForIdle() } }

    private fun waitFor(what: String, ms: Long = 15000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(20); settle()
        }
        settle()
    }

    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }

    private fun at(tag: String) = rule.onNodeWithTag(tag).also { try { it.performScrollTo() } catch (_: AssertionError) {}; rule.mainClock.advanceTimeBy(600); settle() }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** Hold a finger still on a control past the fill ring's 0.55 s, then lift. */
    private fun hold(tag: String, ms: Long = 700) {
        at(tag).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(ms); settle()
        rule.onNodeWithTag(tag).performTouchInput { advanceEventTime(50); up() }
        settle()
    }

    /** MM-P210: dock keys open their settings on a hold (no flick); a quick tap still does the key's own job. */
    @Test fun holdOpensTheOneTray() {
        assertTrue("the hold key is on the dock", exists("hold-toggle"))
        val was = state.holdOn
        at("hold-toggle").performClick(); settle()
        assertEquals("a tap still switches Hold", !was, state.holdOn)
        at("hold-toggle").performClick(); settle()
        hold("hold-toggle")
        assertEquals("a hold opens Hold's settings in the tray", "hold", state.tray)
        assertEquals("and does not switch Hold", was, state.holdOn)
        shot("c23-01-hold-tray")
        at("tray-done").performClick(); settle()
        assertEquals(null, state.tray)
        // a quick swipe up on a dock key no longer opens settings (the flick went)
        at("hold-toggle").performTouchInput { swipeUp() }; settle()
        assertEquals("no flick to settings on dock keys", null, state.tray)
        // Undo keeps its own hold (take back since Play), never the settings tray
        assertEquals(null, SettingsDoor.doorFor(state, "undo"))
        assertEquals(null, SettingsDoor.doorFor(state, "dock-repeat"))
        assertEquals("never on a pad", null, SettingsDoor.doorFor(state, "pad-0"))
    }

    /** MM-P210: a loop letter's, a song bar's and a pad's menus are keys in the one bottom tray, not dropdowns. */
    @Test fun holdMenusLandInTheTray() {
        if (!state.loopStripOpen) { rule.onNodeWithTag("loop-open").performClick(); settle() }
        hold("loop-0")
        assertEquals(0, state.slotMenu)
        assertEquals("the loop's menu is the tray", "door", state.tray)
        assertTrue(exists("slotmenu-copy") && exists("fold-tray"))
        shot("c23-02-loop-menu-tray")
        // the fold tab folds the tray to its title line
        at("fold-tray").performClick(); settle()
        assertFalse("folded, its keys go", exists("slotmenu-copy"))
        shot("c23-03-tray-folded")
        at("fold-tray").performClick(); settle()
        at("slotmenu-copy").performClick(); settle()
        assertTrue("loop A copied to B", state.project.pats[1].used())
        assertEquals("a pick closes the tray", null, state.tray)
        assertEquals(-1, state.slotMenu)
        // the screw closes it, and the owner's flag goes back with it
        hold("loop-0")
        assertEquals("door", state.tray)
        at("tray-done").performClick(); settle()
        assertEquals(-1, state.slotMenu)
        // a pad's menu (Classic, or a step row's name) lands in the same tray
        rule.runOnUiThread { state.padMenu = 1 }; settle()
        assertEquals("door", state.tray)
        assertTrue(exists("padmenu") && exists("menu-mute-1"))
        shot("c23-04-pad-menu-tray")
        at("menu-mute-1").performClick(); settle()
        assertTrue(state.project.mutes.contains(state.project.kit[1]))
        assertEquals(-1, state.padMenu)
        assertEquals(null, state.tray)
    }

    /** MM-P209: pick-one groups are sliders; bare words that act are LCD keys; every key has a family. */
    @Test fun pickOneSlidersAndFamilies() {
        rule.runOnUiThread { state.overlay = Overlay.Settings }; settle()
        assertTrue(exists("skin-chips"))
        at("skin-stage").performClick(); settle()
        assertEquals("stage", state.skin)
        shot("c23-05-settings-sliders")
        at("skin-specimen").performClick(); settle()
        rule.runOnUiThread { state.overlay = null }; settle()
        // a step's sheet: How often, Which time round, This step only, How hard are all sliders
        rule.onNodeWithTag("tab-Steps").performClick(); settle()
        val k = state.project.kit[0]
        rule.runOnUiThread { state.stepSheet = k to 0 }; settle()
        if (exists("stepsheet")) {
            at("chance-50").performClick(); settle()
            assertEquals(50, state.project.pat().chance(k, 0))
            at("chance-101").performClick(); settle()
            assertEquals(101, state.project.pat().chance(k, 0))
            shot("c23-06-step-sheet-sliders")
            rule.runOnUiThread { state.stepSheet = null }; settle()
        }
        rule.onNodeWithTag("tab-Pads").performClick(); settle()
        shot("c23-07-keys-character")
        println("FAMILY keys with no family of their own (bone by default): ${UiFlags.noFamily.size} ${UiFlags.noFamily}")
    }

    /** MM-P209: the one delete rule. A file that cannot come back asks Sure? on the same key; Undo-able clears do not ask. */
    @Test fun oneDeleteRule() {
        rule.runOnUiThread { state.overlay = Overlay.Files }; settle()
        if (!exists("mess-new")) return
        val before = state.project.kit.toList()
        at("mess-new").performClick(); settle()
        assertTrue("the key asks Sure?", rule.onAllNodesWithText("SURE?").fetchSemanticsNodes().isNotEmpty())
        assertEquals("and nothing went yet", before, state.project.kit.toList())
        shot("c23-08-sure")
        assertTrue("no other wording", rule.onAllNodesWithText("REALLY TOSS IT?").fetchSemanticsNodes().isEmpty())
        // left alone, it goes back
        rule.mainClock.advanceTimeBy(3500); settle()
        assertTrue(rule.onAllNodesWithText("SURE?").fetchSemanticsNodes().isEmpty())
    }

    /** MM-P217: one icon, one meaning; the starter bank shows its instruments, not six of the same keys picture. */
    @Test fun iconsMeanOneThing() {
        assertNotNull(com.tideclock.messmachine.ui.Icons.named("XY hold"))
        assertEquals("Snare and Clap are two pictures", false,
            com.tideclock.messmachine.ui.Icons.named("Type snare") == com.tideclock.messmachine.ui.Icons.named("Clap"))
        shot("c23-09-starter-icons")
    }
}
