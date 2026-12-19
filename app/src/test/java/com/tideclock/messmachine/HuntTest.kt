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
import com.tideclock.messmachine.engine.Hunt
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Sample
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
 * MM-P78 (Dec 13): Hunt mode as a switch in the same app. Full mode is never locked; Hunt starts on four sounds with
 * its own mess, locks tools by level, lists only owned sounds, captures mic takes as cards, and battles level you up.
 * Flipping back to Full brings back Full's mess untouched.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class HuntTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState

    @Before fun setUp() {
        UiFlags.testing = true
        val ctx = ApplicationProvider.getApplicationContext<Context>()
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
    // unmerged: the card face is one clickable, which folds the creature and stats into its own node
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    // a message can sit over the button (run 354: the capture's message covered the first keeper's Battle), so clear it first
    private fun tap(tag: String) { state.toast = null; settle(); rule.onNodeWithTag(tag).also { try { it.performScrollTo() } catch (_: AssertionError) {} }.performClick(); rule.mainClock.advanceTimeBy(400); settle() }
    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }

    @Test fun huntFlow() {
        // ---- Full mode: nothing is ever locked
        assertFalse(state.huntMode)
        assertTrue("Full mode opens every tool", Hunt.Gate.entries.all { state.huntAllows(it) })
        state.tab = Tab.Synth; settle()
        assertEquals("Full mode: Synth opens", Tab.Synth, state.tab)
        state.tab = Tab.Pads; settle()
        val fullKit = state.project.kit.toList()
        state.setBpm(133); settle()

        // ---- Hunt: its own mess on the four starter sounds
        state.switchMode(true); settle()
        assertTrue(state.huntMode)
        assertEquals("Hunt starts on the four starter sounds", Hunt.Career.STARTER, state.project.kit.take(4).toList())
        assertTrue("pads 5 to 16 start empty", state.project.kit.drop(4).take(12).all { it.isEmpty() })
        assertEquals(1, state.career.level)
        shot("hunt-01-start")

        // locks: pages, pads 5+, hold, chords, banks
        state.tab = Tab.Synth; settle()
        assertEquals("Hunt level 1: Synth stays locked", Tab.Pads, state.tab)
        state.tab = Tab.Roll; settle()
        assertEquals("Hunt level 1: Roll stays locked", Tab.Pads, state.tab)
        state.switchHold(true); assertFalse("Hold is locked", state.holdOn)
        state.pickChordMode("triad"); assertEquals("Chords are locked", "off", state.chordMode)
        state.putOnPad(5, Hunt.Career.STARTER[0]); assertTrue("pad 6 is locked at level 1", state.project.kit[5].isEmpty())
        state.putOnPad(1, "samples/servo-whine.wav"); assertEquals("a sound you don't own can't go on a pad", Hunt.Career.STARTER[1], state.project.kit[1])

        // the Sounds tab lists only owned sounds
        state.tab = Tab.Sounds; settle()
        assertTrue("Hunt's Sounds tab says it lists your cards", has("hunt-sounds"))
        state.tab = Tab.Pads; settle()

        // ---- capture: a mic take becomes a card
        val tone = FloatArray(44100) { i -> (kotlin.math.sin(i * 2 * Math.PI * 330 / 44100) * .5).toFloat() }
        state.takeArrived(Sample("capture-test", tone, 44100), -1)
        waitFor("the capture to save") { state.career.captures == 1 }
        assertEquals("a capture gives XP", Hunt.XP_CAPTURE, state.career.xp)
        assertEquals("the capture is a new card", 5, state.career.owned.size)

        // ---- the Hunt sheet and a battle (no answer: a loss)
        state.openHunt(); settle()
        assertTrue(has("hunt-sheet"))
        shot("hunt-02-sheet")
        tap("battle-0")
        assertTrue("the battle opens", has("battle"))
        rule.mainClock.advanceTimeBy(30000); settle()
        waitFor("the battle to end") { state.career.losses == 1 }
        assertTrue("a loss still gives XP", state.career.xp == Hunt.XP_CAPTURE + Hunt.XP_LOSS)
        shot("hunt-03-battle-done")
        state.overlay = null; settle()

        // ---- wins level you up and open tools; a card grows a socket
        val team = listOf(state.project.kit[0], state.project.kit[1], state.project.kit[2], state.project.kit[3])
        repeat(3) { state.huntBattleDone(0, 100, team) }
        settle()
        assertTrue("three wins reach level 3: " + state.career.level, state.career.level >= 3)
        assertTrue("the Thumper is beaten and the next keeper opens", "thumps" in state.career.beaten && Hunt.keeperOpen(1, state.career.beaten))
        assertTrue("winning took a sound from the keeper's jar", state.career.owned.size > 5)
        assertTrue("level 2 opened pads 5 to 16", state.huntAllows(Hunt.Gate.BANK_FULL))
        assertTrue("the kick reached card level 2 and grew an FX socket", state.huntVials(0) >= 1)
        state.selectPad(0, false); settle()
        state.cardFor(state.selKey())
        waitFor("the kick's card") { state.cards[state.selKey()] != null }
        if (state.sheetSize("card") == 0) state.pickSheetSize("card", 1)
        settle()
        // MM-P129 (Dec 19): the card shelf is hidden on Play until the cards are redrawn, so the level lives on in the
        // card data the Hunt uses (the shelf drew it from here)
        assertFalse("no card shelf on Play for now", has("card-shelf"))
        assertTrue("the kick's card level grew in Hunt: " + state.career.cardLevelOf(state.selKey()), state.career.cardLevelOf(state.selKey()) >= 2)

        // ---- tool cards (Dec 14): your level gives them; you bring one into battles
        state.openHunt(); settle()
        assertTrue("level 3 holds the Click tool card", Hunt.Tool.CLICK in Hunt.tools(state.career.level) && Hunt.Tool.CHORD !in Hunt.tools(state.career.level))
        tap("tool-click")
        assertEquals("a tap brings Click", Hunt.Tool.CLICK, state.battleTool())
        tap("tool-chord")
        assertEquals("Chord waits for level 6, so Click stays", Hunt.Tool.CLICK, state.battleTool())
        shot("hunt-03b-tools")
        tap("tool-click")
        assertEquals("a second tap brings none", null, state.battleTool())
        state.overlay = null; settle()

        // ---- the Hunt screen (MM-P81): a take, its card, the band by level, keep
        state.openHunt(); state.huntScreen = true; settle()
        assertTrue("the Hunt screen opens in the aRPGio sheet", has("hunt-screen"))
        val chirp = FloatArray(44100) { i -> ((kotlin.math.sin(i * 2 * Math.PI * 200 / 44100) + kotlin.math.sin(i * 2 * Math.PI * 6000 / 44100)) * .4).toFloat() }
        state.huntTakeArrived(Sample("hunt-test", chirp, 44100))
        waitFor("the take's card") { state.huntCard != null }
        shot("hunt-04-take")
        val wide = state.huntCard!!
        assertTrue("level ${state.career.level}: the low pass is open", state.huntAllows(Hunt.Gate.HUNT_LOW))
        state.huntBand(20.0, 1000.0)
        assertEquals("the top edge moves (low pass)", 1000.0, state.huntHi, .01)
        waitFor("the isolated card") { state.huntCard != null }
        assertTrue("cutting the highs moves the card down the wheel", state.huntCard!!.element.ordinal < wide.element.ordinal)
        if (!state.huntAllows(Hunt.Gate.HUNT_HIGH)) { state.huntBand(500.0, 1000.0); assertEquals("the bottom edge stays locked below its level", 20.0, state.huntLo, .01) }
        val ownedBefore = state.career.owned.size; val capsBefore = state.career.captures
        state.huntKeep()
        waitFor("the kept hunt") { state.career.captures == capsBefore + 1 }
        assertEquals("keeping makes a new card", ownedBefore + 1, state.career.owned.size)
        assertTrue("the screen clears for the next hunt", state.huntTake == null)
        state.huntScreen = false; state.overlay = null; settle()

        // ---- back to Full: Full's mess untouched, nothing locked
        state.switchMode(false); settle()
        assertFalse(state.huntMode)
        assertEquals("Full's mess comes back", fullKit, state.project.kit.toList())
        assertEquals("with its tempo", 133, state.project.bpm)
        assertTrue("Full mode is never locked, Hunt filters included", Hunt.Gate.entries.all { state.huntAllows(it) })
        state.tab = Tab.Synth; settle()
        assertEquals(Tab.Synth, state.tab)

        // and Hunt remembers its career and its mess
        val xp = state.career.xp
        state.switchMode(true); settle()
        assertEquals("the career survives a mode switch", xp, state.career.xp)
        assertEquals(Hunt.Career.STARTER[0], state.project.kit[0])
        state.switchMode(false); settle()
    }
}
