package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
import com.tideclock.messmachine.ui.barsWord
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
 * Night run, Dec 7, stage 3: MM-P22 (the bar strip on Steps and Roll, hidden-hit counts, clears that say their scope),
 * MM-P24 (the Roll header in three rows and the octopus for octave) and MM-P25 (one Notes / In key / Chords switch).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class NightStage3Test {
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
        if (label == "Roll") { rule.onNodeWithTag("tab-Steps").performClick(); settle(); rule.onNodeWithTag("seq-roll").performClick(); settle(); return }
        if (label == "Steps" && state.tab == Tab.Roll) { rule.onNodeWithTag("seq-steps").performClick(); settle(); return }
        rule.onNodeWithTag("tab-$label").performClick(); settle()
    }

    @Test fun barsOctopusAndNoteMode() {
        assertEquals("bars 3 to 4", barsWord(listOf(2, 3)))
        assertEquals("bars 1, 4", barsWord(listOf(0, 3)))
        assertEquals("bar 2", barsWord(listOf(1)))

        // ---- MM-P22: a 4-bar loop shows 4 segments; tapping segment 3 views bar 3 ----
        tab("Steps")
        rule.runOnUiThread { repeat(3) { state.addBar() } }; settle()
        assertEquals(64, state.project.pat().len)
        for (b in 0 until 4) rule.onNodeWithTag("barstrip-$b").assertExists()
        rule.onNodeWithTag("barstrip-4").assertDoesNotExist()
        at("barstrip-2").performClick(); settle()
        assertEquals("segment 3 views bar 3", 2, state.page)

        // a row with hits in other bars says how many and where
        val k = state.project.kit[0]
        val k2 = state.project.kit[1]
        rule.runOnUiThread {
            state.clearRowAll(0); state.clearRowAll(1)
            state.edit { pat().setStep(k, 4, true); pat().setStep(k, 52, true); pat().setStep(k, 56, true) }
        }
        settle()
        assertEquals(3 to listOf(0, 3), state.hiddenHits(k))
        rule.onNodeWithTag("steps-more-0").assertExists()
        rule.onNodeWithText("+3 hits in bars 1, 4").assertExists()
        shot("night3-01-steps-bar-strip")

        // Clear bar takes bar 3 only, for every sound; Undo brings it back
        rule.runOnUiThread { state.edit { pat().setStep(k, 33, true); pat().setStep(k2, 34, true) } }; settle()
        at("clear-bar").performClick(); settle()
        val pt = { state.project.pat() }
        assertFalse(pt().step(k, 33) || pt().step(k2, 34))
        assertTrue("other bars stay", pt().step(k, 4) && pt().step(k, 52))
        rule.runOnUiThread { state.undo() }; settle()
        assertTrue("undo brings bar 3 back", pt().step(k, 33) && pt().step(k2, 34))

        // a row's Clear asks: this bar or all 4
        rule.runOnUiThread { state.openStepStrip(0) }; settle()
        at("row-clear").performClick(); settle()
        rule.onNodeWithTag("row-clear-all").assertExists()
        rule.onNodeWithText("Clear all 4 bars".uppercase()).assertExists()
        shot("night3-02-row-clear-asks")
        at("row-clear-bar").performClick(); settle()
        assertFalse(pt().step(k, 33))
        assertTrue("the row's other bars stay", pt().step(k, 4) && pt().step(k2, 34))
        at("row-clear").performClick(); settle()
        at("row-clear-all").performClick(); settle()
        assertFalse("all bars of the row are clear", pt().usedBy(k))
        assertTrue("other rows stay", pt().step(k2, 34))
        rule.runOnUiThread { state.stepStrip = -1 }; settle()

        // Clear loop takes hits and notes together
        rule.runOnUiThread { state.setStepPitch(k, 40, 5) }; settle()
        at("clear-loop").performClick(); settle()
        assertFalse("Clear loop takes every hit and note", pt().used())

        // ---- MM-P24: the Roll's octopus moves an octave (tap halves, or drag) ----
        rule.runOnUiThread { state.selectPad(0, false) }
        tab("Roll")
        rule.onNodeWithTag("barstrip-3").assertExists()
        val lo = state.rollLo
        at("roll-octopus").performTouchInput { click(Offset(width / 2f, height * .2f)) }; settle()
        assertEquals("top half: an octave up", lo + 12, state.rollLo)
        at("roll-octopus").performTouchInput { click(Offset(width / 2f, height * .85f)) }; settle()
        assertEquals("bottom half: an octave down", lo, state.rollLo)
        at("roll-octopus").performTouchInput { down(Offset(width / 2f, height * .8f)); moveBy(Offset(0f, -30.dp.toPx())); up() }; settle()
        assertEquals("a drag up: an octave up", lo + 12, state.rollLo)
        rule.runOnUiThread { state.rollLo = lo }; settle()
        // the key chip opens the key panel right on the Roll
        at("roll-key").performClick(); settle()
        rule.onNodeWithTag("keys-panel").assertExists()
        rule.runOnUiThread { state.switchKeysBar(false) }; settle()

        // ---- MM-P25: In key hides the Roll's rows out of the key ----
        rule.runOnUiThread { state.setRoot(0); state.setScale("Major") }; settle()
        at("roll-mode-notes").performClick(); settle()
        val hAll = rule.onNodeWithTag("roll").fetchSemanticsNode().size.height
        at("roll-mode-inkey").performClick(); settle()
        assertTrue(state.inKeyOnly)
        val hKey = rule.onNodeWithTag("roll").fetchSemanticsNode().size.height
        assertTrue("In key shows fewer rows ($hKey < $hAll)", hKey < hAll)
        shot("night3-03-roll-header-in-key")

        // ---- the Padiano's octopus and the three-way switch ----
        tab("Pads")
        rule.runOnUiThread { state.keyboards.clear(); state.switchPadianoKeys(false); state.openPadiano(0) }; settle()
        val b0 = state.padianoBase[0] ?: 0
        at("piano-octopus-0").performTouchInput { click(Offset(width / 2f, height * .2f)) }; settle()
        assertEquals("the Padiano an octave up", b0 + 12, state.padianoBase[0] ?: 0)
        at("piano-octopus-0").performTouchInput { click(Offset(width / 2f, height * .85f)) }; settle()
        assertEquals("and back down", b0, state.padianoBase[0] ?: 0)
        assertEquals("the switch shows In key here too (one setting)", "inkey", state.noteMode)
        at("pmode-notes-0").performClick(); settle()
        assertEquals("notes", state.noteMode)
        state.pianoDown(0, 0); val one = state.lastChord; state.pianoUp(0, 0)
        assertFalse("Notes: a key plays one note ($one)", one.contains(" · "))
        at("pmode-chords-0").performClick(); settle()
        assertEquals("chords", state.noteMode)
        state.pianoDown(0, 0); val chord = state.lastChord; state.pianoUp(0, 0)
        assertTrue("Chords: the same key plays its chord ($chord)", chord.contains(" · "))
        shot("night3-04-padiano-octopus-chords")

        // leaving Chords remembers the chord set, and the Roll shows the same setting
        rule.runOnUiThread { state.pickChordMode("set:Sunday Pop") }; settle()
        at("pmode-notes-0").performClick(); settle()
        assertEquals("off", state.chordMode)
        at("pmode-chords-0").performClick(); settle()
        assertEquals("Chords comes back to the set", "set:Sunday Pop", state.chordMode)
        tab("Roll")
        rule.onNodeWithTag("roll-mode-chords").assertIsSelected()
        rule.runOnUiThread { state.pickNoteMode("notes") }; settle()
    }
}
