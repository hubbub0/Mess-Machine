package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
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
 * Night run, Dec 7, stage 5: MM-P23, the loop, bar and bank pickers drawn as creatures in Tyler's pen. The
 * caterpillar switches loops, the inchworm switches the viewed bar (on Steps and in the loop strip), the earthworm
 * switches banks (Play, Steps, Mixer) and a hold on one of its rings mutes the bank.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class NightStage5Test {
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

    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }

    private fun at(tag: String) = rule.onNodeWithTag(tag)
        .also { try { it.performScrollTo() } catch (_: AssertionError) {}; rule.mainClock.advanceTimeBy(600); settle() }

    private fun tab(label: String) {
        if (label == "Pads") state.pickPlayLayout(false)
        if (label == "Steps" && state.tab == Tab.Roll) { rule.onNodeWithTag("seq-steps").performClick(); settle(); return }
        rule.onNodeWithTag("tab-$label").performClick(); settle()
    }

    /** The node with this tag sits inside the screen's width (no creature overflows at 368 dp). */
    private fun fits(tag: String) {
        val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val w = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        assertTrue("$tag fits the screen (${b.left} to ${b.right} of $w)", b.left >= -1f && b.right <= w + 1f)
    }

    private fun hold(tag: String) {
        at(tag)
        rule.onNodeWithTag(tag).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700); settle()
        rule.onNodeWithTag(tag).performTouchInput { up() }; settle()
    }

    @Test fun creaturesPickLoopsBarsAndBanks() {
        // ---- the caterpillar: loops A to H in the loop strip ----
        rule.onNodeWithTag("loop-open").performClick(); settle()
        rule.onNodeWithTag("caterpillar").assertExists()
        fits("caterpillar")
        at("loop-2").performClick(); settle()
        assertEquals("segment C picks loop C", 2, state.project.cur)
        at("loop-0").performClick(); settle()
        assertEquals("segment A picks loop A", 0, state.project.cur)

        // ---- the inchworm in the loop strip: a 4-bar loop, tap bar 3 ----
        rule.runOnUiThread { while (state.barCount() < 4) state.addBar() }; settle()
        rule.onNodeWithTag("loopstrip-bars").assertExists()
        fits("loopstrip-bars")
        at("page-3").performClick(); settle()
        assertEquals("the strip's inchworm views bar 3", 2, state.page)
        shot("s5-01-caterpillar-and-inchworm")
        rule.onNodeWithTag("loop-open").performClick(); settle()

        // ---- the inchworm over Steps ----
        tab("Steps")
        fits("barstrip")
        at("barstrip-1").performClick(); settle()
        assertEquals("segment 2 views bar 2", 1, state.page)

        // ---- the earthworm on Steps ----
        fits("steps-banks")
        at("steps-bank-1").performClick(); settle()
        assertEquals("ring 2 picks bank 2", 1, state.bank)
        at("steps-bank-0").performClick(); settle()
        assertEquals(0, state.bank)

        // playing: the inchworm arches over the playing bar, which moves with the loop
        state.togglePlay()
        var n = 0
        while (n < 6000 && state.heardStep < 18) {
            state.engine.render(FloatArray(512), 256)
            if (n % 20 == 0) state.tick(System.nanoTime())
            n++
        }
        state.tick(System.nanoTime()); settle()
        assertTrue(state.playing)
        shot("s5-02-steps-inchworm-playing")
        state.togglePlay(); state.engine.render(FloatArray(512), 256); state.tick(System.nanoTime()); settle()

        // ---- the earthworm in the Mixer ----
        rule.onNodeWithTag("seq-mixer").performClick(); settle()
        fits("mixer-banks")
        at("mixer-bank-1").performClick(); settle()
        assertEquals("the Mixer's ring 2 picks bank 2", 1, state.bank)
        at("mixer-bank-0").performClick(); settle()
        rule.onNodeWithTag("seq-steps").performClick(); settle()

        // ---- the earthworm on Play: tap picks, hold mutes ----
        tab("Pads")
        fits("banks")
        at("bank-1").performClick(); settle()
        assertEquals("ring 2 picks bank 2", 1, state.bank)
        at("bank-0").performClick(); settle()
        assertEquals(0, state.bank)
        assertFalse(state.bankMuted(0))
        hold("bank-0")
        assertTrue("holding ring 1 mutes bank 1", state.bankMuted(0))
        shot("s5-03-play-earthworm-muted")
        hold("bank-0")
        assertFalse("holding it again brings bank 1 back", state.bankMuted(0))
    }
}
