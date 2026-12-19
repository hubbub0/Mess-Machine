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
import org.junit.Assert.assertNotEquals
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
 * MM-P129 (Dec 19): the shelf is hidden on Play and in Settings until the cards are redrawn; the cards are still measured.
 * The shelf itself is drawn on its own below, so it keeps working for when it comes back.
 *
 * MM-P76 (Dec 13): the Card Shelf. On Play, under the pads, the picked pad's Sound Card: it measures, shows the
 * creature, flips to the sound picture, swaps when another pad is picked, pulls down to a one-line strip, gives way to
 * the FX panel, and Settings turns it off. Fold cover size, like the other flows.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class CardShelfTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState

    @Before fun setUp() {
        UiFlags.testing = true
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("mess", 0).edit().putInt("guideSeen", BuildConfig.VERSION_CODE).putBoolean("click", false).putInt("countIn", 0).commit()
        File(ctx.filesDir, "current.json").writeText(Project.demo().toJson())
        state = AppState(ctx)
    }

    private fun show(alone: Boolean) {
        // alone, it reads the mess version the way PadsScreen does around it, so a newly picked pad redraws it
        rule.setContent { if (alone) androidx.compose.foundation.layout.Column { @Suppress("UNUSED_VARIABLE") val v = state.version; com.tideclock.messmachine.ui.CardShelf(state) } else MessMachineApp(state, ticker = false) }
        settle()
        waitFor("the starter kit to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
    }

    /** MM-P129: no shelf under the pads and no switch in Settings, but the picked pad's card is still measured. */
    @Test fun cardShelfIsHidden() {
        show(false)
        assertFalse("the shelf is hidden for now", com.tideclock.messmachine.ui.CARD_SHELF_SHOWN)
        state.selectPad(0, false); settle()
        val k0 = state.selKey()
        state.cardFor(k0)
        waitFor("the card to be measured (the Hunt uses it)") { state.cards[k0] != null }
        assertFalse("no shelf under the pads on Play", has("card-shelf"))
        shot("cards-00-hidden")
        state.overlay = Overlay.Settings; settle()
        rule.onAllNodesWithTag("set-bgplay").fetchSemanticsNodes().let { if (it.isNotEmpty()) rule.onNodeWithTag("set-bgplay").performScrollTo() }
        assertTrue("Settings is open (its Playing group shows)", has("set-bgplay"))
        assertFalse("no shelf switch in Settings", has("set-card-shelf"))
    }

    private fun settle() { repeat(3) { ShadowLooper.idleMainLooper(); rule.waitForIdle() } }
    private fun waitFor(what: String, ms: Long = 20000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) { if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what"); Thread.sleep(20); settle() }
        settle()
    }
    // unmerged: the card face is one clickable, which folds the creature and stats into its own node
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(tag: String) { rule.onNodeWithTag(tag).also { try { it.performScrollTo() } catch (_: AssertionError) {} }.performClick(); rule.mainClock.advanceTimeBy(400); settle() }
    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }

    @Test fun cardShelfFlow() {
        show(true)
        assertTrue("the shelf is on to start", state.cardShelf)
        state.selectPad(0, false); settle()
        val k0 = state.selKey()
        waitFor("the picked pad's card") { state.cards[k0] != null }
        assertTrue("the shelf shows under the pads on Play", has("card-shelf"))
        if (state.sheetSize("card") == 0) state.pickSheetSize("card", 1)
        settle()
        assertTrue("the card shows its creature", has("card-front"))
        assertTrue("the card shows four stats", listOf("POW", "GUT", "SPD", "WRD").all { has("card-stat-$it") })
        rule.onNodeWithTag("card-face").also { try { it.performScrollTo() } catch (_: AssertionError) {} }
        shot("cards-01-front")
        tap("card-face")
        assertTrue("a tap flips it to the sound picture", has("card-back") && !has("card-front"))
        shot("cards-02-back")
        tap("card-face")
        assertTrue("a second tap flips it back", has("card-front"))

        // another pad: the card swaps
        val i2 = (1 until 16).first { state.project.kit[it].isNotEmpty() && !Project.isSynth(state.project.kit[it]) && state.project.kit[it] != k0 }
        state.selectPad(i2, false); settle()
        val k2 = state.selKey()
        assertNotEquals(k0, k2)
        waitFor("the second pad's card") { state.cards[k2] != null }
        assertTrue("the shelf follows the picked pad", has("card-front"))

        // the pull bar's strip: one line
        state.pickSheetSize("card", 0); settle()
        assertTrue("pulled down, it is one line", has("card-strip") && !has("card-face"))
        shot("cards-03-strip")
        state.pickSheetSize("card", 1); settle()

        assertEquals("cards are measured once and kept", state.cards[k0], state.cardFor(k0))
    }
}
