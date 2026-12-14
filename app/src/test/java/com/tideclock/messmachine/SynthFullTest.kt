package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Synth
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

/**
 * MM-P21 (Dec 8, Tyler accepted): the Analog synth's Full view. The LFO is a UFO with one beam per LFO target; dragging
 * each beam changes that target's depth (and nothing else), pulling one up to nothing takes its wobble away, the saucer
 * turns Rate and a tap on it steps the Shape. Mouth 2, the cauldron and Letter 2 turn their own values. The Voice
 * keys and the knobs no object shows stay knobs. At the folded Fold's size, on Specimen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class SynthFullTest {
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

    private fun at(tag: String) = rule.onNodeWithTag(tag).also {
        try { it.performScrollTo() } catch (_: AssertionError) {}
        rule.mainClock.advanceTimeBy(600); settle()
    }

    private fun tab(label: String) { rule.onNodeWithTag("tab-$label").performClick(); settle() }

    @Test fun ufoBeams() {
        rule.runOnUiThread { state.pickSkin("specimen") }
        tab("Synth")
        at("synth-new-empty").performClick(); settle()
        val pad = state.project.sel
        fun sp() = state.synthOn(pad)!!
        fun pm(id: String) = Synth.ANALOG.params.first { it.id == id }
        assertEquals("analog", sp().kind.id)
        at("synthview-full").performClick(); settle()
        assertEquals("full", state.synthView)
        rule.onNodeWithTag("obj-ufo").assertExists()
        // one beam per LFO target
        val beams = listOf("lpitch", "lcut", "lamp", "lpw")
        for (b in beams) rule.onNodeWithTag("obj-beam-$b").assertExists()
        for (t in listOf("obj-mouth", "obj-eye", "obj-letter", "obj-mouth2", "obj-cauldron", "obj-letter2")) rule.onNodeWithTag(t).assertExists()
        // the Voice keys and the knobs no object shows stay; the LFO's knobs are the UFO now
        for (t in listOf("synth-oct-$pad", "knob-glide", "knob-accent", "knob-level", "knob-semi2", "knob-ad", "knob-fs")) rule.onNodeWithTag(t).assertExists()
        for (t in listOf("knob-lrate", "knob-lpitch", "knob-lcut", "knob-lamp", "knob-lpw", "knob-cut", "knob-sub")) assertTrue("$t is an object now", rule.onAllNodesWithTag(t).fetchSemanticsNodes().isEmpty())
        shot("p21-01-ufo")

        // each beam drag changes its own target's depth, and nothing else the UFO holds
        val lfo = listOf("lrate", "lshape") + beams
        for (b in beams) {
            val before = lfo.associateWith { sp().get(it) }
            val deeper = pm(b).toKnob(before.getValue(b)) < .6
            at("obj-beam-$b").performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, if (deeper) 12f else -12f)) }; up() }
            settle()
            assertNotEquals("dragging the $b beam changes its depth", before.getValue(b), sp().get(b), 1e-9)
            if (deeper) assertTrue("pulling the $b beam down deepens it", sp().get(b) > before.getValue(b))
            for (o in lfo) if (o != b) assertEquals("dragging the $b beam leaves $o alone", before.getValue(o), sp().get(o), 1e-9)
        }
        shot("p21-02-four-beams")

        // no beam means no wobble: pull one all the way up and its depth is 0
        at("obj-beam-lpitch").performTouchInput { down(center); repeat(30) { moveBy(Offset(0f, -30f)) }; up() }
        settle()
        assertEquals("a beam pulled away is no wobble", 0.0, sp().get("lpitch"), 1e-9)

        // the saucer: drag up for Rate (the lights), tap for the next Shape
        val rate0 = sp().get("lrate")
        at("obj-saucer").performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, -12f)) }; up() }
        settle()
        assertTrue("dragging the saucer up speeds the LFO (${sp().get("lrate")} from $rate0)", sp().get("lrate") > rate0)
        val shape0 = sp().get("lshape").toInt()
        at("obj-saucer").performTouchInput { down(center); up() }
        rule.mainClock.advanceTimeBy(600); settle()
        assertEquals("a tap on the saucer steps the Shape", ((shape0 + 1) % 5).toDouble(), sp().get("lshape"), 0.0)
        for (s in 2..4) { rule.runOnUiThread { state.setSynth(pad, "lshape", s.toDouble(), true) }; shot("p21-03-shape-$s") }

        // the rest of the Full view: Mouth 2, the cauldron and Letter 2 turn their own values
        val parts = listOf("w2", "sub", "noise", "uni", "spread", "fa", "fr")
        for (id in parts) {
            val before = parts.associateWith { sp().get(it) }
            val dy = if (pm(id).toKnob(before.getValue(id)) > .6) 12f else -12f
            at("obj-$id").performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, dy)) }; up() }
            settle()
            assertNotEquals("dragging the $id part turns $id", before.getValue(id), sp().get(id), 1e-9)
            for (o in parts) if (o != id) assertEquals("dragging $id leaves $o alone", before.getValue(o), sp().get(o), 1e-9)
        }
        shot("p21-04-cauldron")
        rule.runOnUiThread { state.pickSkin("classic") }
        shot("p21-05-classic")
        rule.runOnUiThread { state.pickSkin("stage") }
        shot("p21-06-stage")
    }
}
