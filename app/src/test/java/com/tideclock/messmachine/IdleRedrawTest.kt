package com.tideclock.messmachine

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.TutHi
import com.tideclock.messmachine.ui.UiFlags
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Dec 8 (phone test runs 293 and 297: with night stage 2 the emulator hung and then vanished): a screen with nothing
 * playing, held or moving must stop drawing. The clock is paused, two seconds go by frame by frame, and every tagged
 * control's draws are counted (TutHi.draws). A key that measures itself and never settles, an animation that never
 * ends, or a draw that writes state would all show here as a climbing count.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class IdleRedrawTest {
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

    private fun settle() {
        repeat(3) { ShadowLooper.idleMainLooper(); rule.waitForIdle() }
    }

    private fun waitFor(what: String, ms: Long = 15000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(20)
            settle()
        }
        settle()
    }

    /**
     * Lets the screen finish whatever it started (a second of frames), then counts the draws over two more idle seconds
     * with the clock paused. Returns the total and the busiest tags for the message.
     */
    private fun idleDraws(where: String, limit: Int = 30): Int {
        rule.mainClock.autoAdvance = false
        repeat(60) { frame() }
        TutHi.draws.clear()
        repeat(120) { frame() }
        val total = TutHi.draws.values.sum()
        val top = TutHi.draws.entries.sortedByDescending { it.value }.take(8).joinToString { "${it.key}=${it.value}" }
        println("IDLE $where: $total draws in 2 s ($top)")
        rule.mainClock.autoAdvance = true
        settle()
        assertTrue("$where keeps redrawing while idle: $total draws of tagged controls in 2 s ($top)", total <= limit)
        return total
    }

    /** One frame: Compose's clock and Android's own (the view draws on Android's frame, which runs on its clock). */
    private fun frame() {
        rule.mainClock.advanceTimeByFrame()
        ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    /** The control: the same counting sees draws when something does change (a pad picked back and forth). */
    private fun busyDraws(): Int {
        rule.mainClock.autoAdvance = false
        TutHi.draws.clear()
        repeat(120) { i -> if (i % 10 == 0) rule.runOnUiThread { state.selectPad(if (i % 20 == 0) 1 else 0, false) }; frame() }
        val total = TutHi.draws.values.sum()
        println("BUSY control: $total draws in 2 s")
        rule.mainClock.autoAdvance = true
        settle()
        return total
    }

    private fun tab(label: String) {
        if (label == "Pads") state.pickPlayLayout(false)
        rule.onNodeWithTag("tab-$label").performClick(); settle()
    }

    // Dec 8 (run 314): the busy control counted 0 draws, so this test environment never runs the draw pass and a
    // zero here proves nothing. Kept off until it can count real draws; the phone test's 20 s sampler (frames drawn,
    // host-mem.txt) is the real check for a screen that keeps redrawing.
    @Ignore("Robolectric here does not run the draw pass (busy control: 0 draws)")
    @Test fun idleScreensStopDrawing() {
        rule.runOnUiThread { state.pickSkin("specimen") }; settle()

        // the Play tab with a loaded pad picked (it wears its swipe washes) and Rec and the loop readout washed
        tab("Pads")
        rule.runOnUiThread { state.bank = 0; state.selectPad(0, false) }; settle()
        assertTrue("pad 1 wears its washes", state.swipeWashFor("pad-0").isNotEmpty())
        idleDraws("the Play tab")
        assertTrue("the draw count works: picking pads back and forth draws", busyDraws() > 10)
        rule.runOnUiThread { state.selectPad(0, false) }; settle()

        // the Padiano open with chords on: slime on the squares and the chord slots, nothing held
        rule.runOnUiThread {
            state.setRoot(0); state.setScale("Major"); state.switchPadianoKeys(false)
            state.pickChordMode("set:Plain Major"); state.setPadOpt(0, commit = false) { pack = "keys" }; state.packHidden.remove(0)
            if (0 !in state.keyboards) state.toggleKeyboard(0)
        }
        settle()
        idleDraws("the Padiano with chord slime")
        rule.runOnUiThread { state.pickChordMode("triad") }; settle()
        idleDraws("the Padiano squares with chords on every key")
        rule.runOnUiThread { if (0 in state.keyboards) state.toggleKeyboard(0) }; settle()

        // the other pages, each idle
        for (t in listOf("Synth", "Steps", "Perform", "Sounds")) {
            if (rule.onAllNodesWithTagCount("tab-$t") == 0) continue
            tab(t)
            idleDraws("the $t tab")
        }
        // and the other kept skins on the Play tab
        for (sk in listOf("classic", "stage")) {
            rule.runOnUiThread { state.pickSkin(sk) }; settle()
            tab("Pads")
            idleDraws("the Play tab in $sk")
        }
        rule.runOnUiThread { state.pickSkin("specimen") }; settle()
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTagCount(tag: String): Int =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
}
