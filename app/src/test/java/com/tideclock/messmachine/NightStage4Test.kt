package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Library
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.ui.FitLog
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
import org.junit.Assert.assertEquals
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
import kotlin.math.abs

/**
 * Night Dec 7, stage 4, at the folded Fold's size (368 dp): the Perform tab's Master and Pad sides with the pad row
 * (MM-P26), short names that never get cut off (MM-P19), the scratch synth as pad 65 (MM-P32), jars shaped like jars
 * (MM-P31) and pull bars on the sheets (MM-P33).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class NightStage4Test {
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

    private fun waitFor(what: String, ms: Long = 15000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(20); settle()
        }
        settle()
    }

    private fun loudest(frames: Int = 8192): Float {
        val buf = FloatArray(512 * 2)
        var pk = 0f
        repeat(frames / 512) { state.engine.render(buf, 512); for (v in buf) pk = maxOf(pk, abs(v)) }
        return pk
    }

    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }

    private fun at(tag: String) = rule.onNodeWithTag(tag).also { try { it.performScrollTo() } catch (_: AssertionError) {}; rule.mainClock.advanceTimeBy(600); settle() }

    private fun go(t: Tab) { rule.runOnUiThread { state.tab = t }; settle() }

    private fun hold(tag: String) {
        rule.onNodeWithTag(tag).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600); settle()
        rule.onNodeWithTag(tag).performTouchInput { up() }; settle()
    }

    private fun px(d: Float) = with(rule.density) { d.dp.toPx() }

    /** Show a page and check no name on it was cut off after its one size step. */
    private fun noCutNames(t: Tab, shotName: String) {
        FitLog.cut.clear()
        go(t)
        rule.mainClock.advanceTimeBy(600); settle()
        shot(shotName)
        assertTrue("names cut off on ${t.label} at 368 dp: ${FitLog.cut}", FitLog.cut.isEmpty())
    }

    @Test fun stage4Cards() {
        val P = state.project
        // ---- MM-P19: short names ----
        assertEquals("Wobble Chord", state.lib.shortOf("samples/tape-wobble-chord.wav"))
        assertEquals("Lid Hat", state.shortOf("samples/pot-lid-hat.wav"))
        assertEquals("a sound with no short name keeps its title", "Basement Kick", state.shortOf("samples/basement-kick.wav"))
        assertEquals("take day", Library.autoShort("Pad 3 take of the day"))
        val wob = P.kit[7]
        assertEquals("samples/tape-wobble-chord.wav", wob)
        rule.onNodeWithText("WOBBLE CHORD", useUnmergedTree = true).assertExists()
        // the pad menu's Short name: yours, saved in the mess, and back again
        rule.runOnUiThread { state.renameShort(wob, "Wub") }; settle()
        assertEquals("Wub", state.shortOf(wob))
        assertEquals("the short name rides in the mess", "Wub", Project.fromJson(state.project.toJson(), null).project.shorts[wob])
        rule.onNodeWithText("WUB", useUnmergedTree = true).assertExists()
        rule.runOnUiThread { state.shortFor = wob }; settle()
        rule.onNodeWithTag("short-name").assertExists()
        shot("s4-short-name")
        rule.onNodeWithTag("short-reset").performClick(); settle()
        assertEquals("Wobble Chord", state.shortOf(wob))
        assertTrue("no override left", state.project.shorts.isEmpty())
        // no cut-off names on Play, Synth and Perform at 368 dp
        noCutNames(Tab.Pads, "s4-play-368")
        noCutNames(Tab.Synth, "s4-synth-368")
        noCutNames(Tab.Perform, "s4-perform-368")

        // ---- MM-P26: Perform, Master and Pad ----
        assertEquals("Master first", 0, state.performSide)
        rule.onNodeWithTag("master-throws").assertExists()
        rule.onNodeWithTag("auto-rec").assertExists()
        rule.onNodeWithTag("perform-padrow").assertExists()
        shot("s4-perform-master")
        at("perform-pad").performClick(); settle()
        assertEquals(1, state.performSide)
        rule.onNodeWithTag("master-throws").assertDoesNotExist()
        rule.onNodeWithTag("perform-xy").assertExists()
        // a tap on the row plays the pad
        val sel0 = state.project.sel
        loudest(2048)
        rule.onNodeWithTag("perform-padrow-$sel0").performTouchInput { down(center) }; settle()
        assertTrue("a tap on the pad row plays", loudest(4096) > 1e-3f)
        rule.onNodeWithTag("perform-padrow-$sel0").performTouchInput { up() }; settle()
        // a hold makes it the Pad side's pad
        hold("perform-padrow-1")
        assertEquals("held pad 2 is on the Pad side", 1, state.performPad())
        assertEquals(1, state.project.sel)
        shot("s4-perform-pad")
        at("perform-master").performClick(); settle()
        rule.onNodeWithTag("master-throws").assertExists()

        // ---- MM-P32: the scratch synth as pad 65 ----
        val sc = Project.SCRATCH
        val sk = state.scratchKey()
        assertTrue("the scratch slot holds a synth", Project.isSynth(sk))
        hold("perform-padrow-$sc")
        assertEquals("the scratch synth on the Pad side", sc, state.performPad())
        assertEquals(1, state.performSide)
        rule.onNodeWithTag("perform-xy").assertExists()
        at("fxstrip-$sc").assertExists()
        assertEquals("the picked pad stays a real pad", 1, state.project.sel)
        shot("s4-perform-scratch")
        // a row on Steps; a hit there saves with the mess
        go(Tab.Steps)
        at("steps-name-$sc").assertExists()
        rule.runOnUiThread { state.toggleStep(sk, 0) }; settle()
        assertTrue(state.project.pat().step(sk, 0))
        val back = Project.fromJson(state.project.toJson(), null).project
        assertTrue("the scratch synth's steps survive a save", back.pat().step(back.kit[sc], 0))
        shot("s4-steps-scratch")
        // a fader and a mute in the Mixer
        rule.runOnUiThread { state.mixerOn = true }; settle()
        at("mixer-$sc").assertExists()
        at("mixer-scratch-mute").performClick(); settle()
        assertTrue("pad 65 mutes", sk in state.project.mutes)
        at("mixer-scratch-mute").performClick(); settle()
        assertTrue(sk !in state.project.mutes)
        shot("s4-mixer-scratch")
        rule.runOnUiThread { state.mixerOn = false }; settle()
        // a pad on the Roll
        go(Tab.Roll)
        rule.runOnUiThread { state.pickRollPad(sc) }; settle()
        assertEquals(sk, state.rollKey())
        rule.runOnUiThread { state.rollTap(state.rollLo + 12, 2) }; settle()
        assertTrue("the Roll writes the scratch synth's notes", state.project.pat().notes(sk).isNotEmpty())
        shot("s4-roll-scratch")
        // picking a real pad hands the Roll back
        rule.runOnUiThread { state.selectPad(0, false) }; settle()
        assertEquals(P.kit[0], state.rollKey())
        // To pad still moves it onto a real pad, notes and all
        val empty = state.emptyPadInBank()
        assertTrue(empty >= 0)
        rule.runOnUiThread { state.scratchToPad(empty) }; settle()
        assertEquals(sk, state.project.kit[empty])
        assertTrue(state.project.pat().notes(sk).isNotEmpty())
        assertNotEquals("a fresh scratch synth stays", sk, state.project.kit[sc])

        // ---- MM-P31: jars, all one size ----
        go(Tab.Sounds)
        rule.runOnUiThread { state.soundsMode = "jar" }; settle()
        val cabs = state.lib.cabs.take(2)
        val boxes = cabs.map { rule.onNodeWithTag("jar-${it.id}").fetchSemanticsNode().boundsInRoot }
        for (b in boxes) {
            assertEquals("every jar is as wide", boxes[0].width, b.width, 1.5f)
            assertEquals("every jar is as tall", boxes[0].height, b.height, 1.5f)
        }
        assertEquals("a third bigger than the old 104 dp box", px(138f), boxes[0].width, 2f)
        shot("s4-jars")

        // ---- MM-P33: the FX sheet's pull bar ----
        go(Tab.Pads)
        rule.runOnUiThread { state.openTray("fx:0") }; settle()
        assertEquals("half by default", 1, state.sheetSize("fx"))
        val halfH = rule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot.height
        rule.runOnUiThread { state.toast = null }; settle()
        rule.onNodeWithTag("pull-fx").performTouchInput { swipe(center, center + Offset(0f, px(48f)), 200) }; settle()
        assertEquals("dragged down: the strip", 0, state.sheetSize("fx"))
        rule.onNodeWithTag("strip-fx-off").assertExists()
        val trayBox = rule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot
        assertTrue("the strip is short (${trayBox.height} vs half $halfH)", trayBox.height < halfH)
        shot("s4-fx-strip")
        // the pads stay playable above the strip
        val padBox = rule.onNodeWithTag("pad-4").fetchSemanticsNode().boundsInRoot
        assertTrue("pad 5 sits above the strip (${padBox.bottom} vs ${trayBox.top})", padBox.bottom < trayBox.top)
        rule.onNodeWithTag("pad-4").performTouchInput { down(center) }; settle()
        rule.onNodeWithTag("pad-4").performTouchInput { up() }; settle()
        assertEquals("the tap reached pad 5", 4, state.project.sel)
        rule.runOnUiThread { state.toast = null }; settle()
        rule.onNodeWithTag("pull-fx").performTouchInput { swipe(center, center - Offset(0f, px(48f)), 200) }; settle()
        assertEquals("dragged up: half", 1, state.sheetSize("fx"))
        rule.runOnUiThread { state.toast = null }; settle()
        rule.onNodeWithTag("pull-fx").performTouchInput { swipe(center, center - Offset(0f, px(48f)), 200) }; settle()
        assertEquals("dragged up again: full", 2, state.sheetSize("fx"))
        shot("s4-fx-full")
        // it remembers its size
        rule.runOnUiThread { state.tray = null }; settle()
        rule.runOnUiThread { state.openTray("fx:0") }; settle()
        assertEquals(2, state.sheetSize("fx"))
        rule.onNodeWithTag("pull-fx").assertExists()
        rule.runOnUiThread { state.tray = null }; settle()
        // the key panel and the Edit tray have their bars too
        rule.runOnUiThread { state.switchKeysBar(true) }; settle()
        rule.onNodeWithTag("pull-keys").assertExists()
        rule.runOnUiThread { state.switchKeysBar(false); state.openTray("edit:0") }; settle()
        rule.onNodeWithTag("pull-edit").assertExists()
        rule.runOnUiThread { state.tray = null }; settle()
    }
}
