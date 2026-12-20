package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
 * Night Dec 7, stage 6 (MM-P20): the Analog synth's Simple view is a Mouth, an Eye and a Letter. Each of the seven
 * parts is dragged and turns its synth value; a double tap resets one; a tap aims the MIDI map at one. At the folded
 * Fold's size, on Specimen, with shots of Classic and Stage too.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class NightStage6Test {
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

    @Test fun synthObjects() {
        rule.runOnUiThread { state.pickSkin("specimen") }
        tab("Synth")
        at("synth-new-empty").performClick(); settle()
        val pad = state.project.sel
        fun sp() = state.synthOn(pad)!!
        assertEquals("analog", sp().kind.id)
        assertEquals("simple", state.synthView)
        for (t in listOf("obj-mouth", "obj-eye", "obj-letter")) rule.onNodeWithTag(t).assertExists()
        assertTrue("the Simple view has no knobs now", rule.onAllNodesWithTag("knob-cut").fetchSemanticsNodes().isEmpty())
        shot("n6-01-synth-objects")

        // every part turns its own synth value, and only that one
        val ids = listOf("w1", "cut", "res", "fenv", "drive", "aa", "ar")
        for (id in ids) {
            val pm = Synth.ANALOG.params.first { it.id == id }
            val before = ids.associateWith { sp().get(it) }
            val dy = if (pm.toKnob(before.getValue(id)) > .6) 12f else -12f
            at("obj-$id").performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, dy)) }; up() }
            settle()
            assertNotEquals("dragging the $id part turns $id", before.getValue(id), sp().get(id), 1e-9)
            for (o in ids) if (o != id) assertEquals("dragging $id leaves $o alone", before.getValue(o), sp().get(o), 1e-9)
        }

        // while held, the readout says the part's name and value, the same words the knob shows
        at("obj-res").performTouchInput { down(center); repeat(4) { moveBy(Offset(0f, -12f)) } }
        settle()
        val res = Synth.ANALOG.params.first { it.id == "res" }
        assertTrue("the readout names the part", rule.onAllNodesWithText("Resonance").fetchSemanticsNodes().isNotEmpty())
        assertTrue("and shows its value", rule.onAllNodesWithText(res.show(sp().get("res"))).fetchSemanticsNodes().isNotEmpty())
        shot("n6-02-holding-resonance")
        rule.onNodeWithTag("obj-res").performTouchInput { up() }
        settle()

        // double tap puts a part back to its default
        assertNotEquals(res.def, sp().get("res"), 1e-6)
        at("obj-res").performTouchInput { doubleClick(center) }
        settle()
        assertEquals("double tap resets Resonance", res.def, sp().get("res"), 1e-9)

        // the Mouth's teeth follow the wave: sine and square
        rule.runOnUiThread { state.setSynth(pad, "w1", 0.0, true); state.setSynth(pad, "cut", 200.0, true); state.setSynth(pad, "fenv", -.8, true) }
        shot("n6-03-sine-shut-furrowed")
        rule.runOnUiThread { state.setSynth(pad, "w1", 3.0, true); state.setSynth(pad, "cut", 16000.0, true); state.setSynth(pad, "res", .9, true); state.setSynth(pad, "drive", .9, true); state.setSynth(pad, "fenv", .9, true) }
        shot("n6-04-square-open-driven")
        rule.runOnUiThread { state.setSynth(pad, "w1", 1.5, true); state.setSynth(pad, "aa", 2.0, true); state.setSynth(pad, "ar", .01, true) }
        shot("n6-05-morph-slow-attack")

        // a tap on a part aims the MIDI map at it, like a knob
        state.switchMidiMap(true); settle()
        at("obj-fenv").performTouchInput { down(center); up() }
        rule.mainClock.advanceTimeBy(600); settle()
        assertEquals("a tap on the brow aims at Env amount", MidiTarget("knob", pad, 0, "fenv"), state.midiCursor)
        state.midiCc(21, 127); state.midiCc(21, 100); settle()
        assertEquals(MidiTarget("knob", pad, 0, "fenv"), state.midiKnobs[21])
        shot("n6-06-midi-learn-brow")
        state.switchMidiMap(false); settle()
        val fenv = Synth.ANALOG.params.first { it.id == "fenv" }
        state.midiCc(21, 0); settle()
        val low = fenv.toKnob(sp().get("fenv"))
        state.midiCc(21, 127); settle()
        val high = fenv.toKnob(sp().get("fenv"))
        assertTrue("the controller knob turns the brow ($low to $high)", low < .1 && high > .9)
        state.midiClearAll()

        // the paper stickers read on the other kept skins
        rule.runOnUiThread { state.pickSkin("stage") }
        shot("n6-07-stage")
        rule.runOnUiThread { state.pickSkin("classic") }
        shot("n6-08-classic")
        rule.runOnUiThread { state.pickSkin("specimen") }
        // MM-P21 (Dec 8): the Full view shows the objects too, under the UFO; the knobs no object shows stay knobs
        at("synthview-full").performClick(); settle()
        rule.onNodeWithTag("knob-track").assertExists()
        rule.onNodeWithTag("obj-ufo").assertExists()
        assertTrue("Cutoff is the Eye's lid on Full too", rule.onAllNodesWithTag("knob-cut").fetchSemanticsNodes().isEmpty())
        at("synthview-simple").performClick(); settle()
        // and other kinds keep theirs on Simple
        rule.onNodeWithTag("glow-beast").assertExists()
        at("synthkind-fm").performClick(); settle()
        assertTrue("FM has its own body, not the Analog beast", rule.onAllNodesWithTag("obj-mouth").fetchSemanticsNodes().isEmpty())
        // MM-P133: a held part lights up (the neck, held still mid-touch)
        at("obj-algo").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300); settle()
        shot("n6-09b-fm-neck-held")
        rule.onNodeWithTag("obj-algo").performTouchInput { up() }
        settle()
        shot("n6-09-fm-body")
        // MM-P98 (Dec 16): every engine but Grain is one body, and each of its parts turns its own value
        for (kind in listOf("fm", "wave", "drum", "pluck")) {
            at("synthkind-$kind").performClick(); settle()
            val bodyTag = mapOf("fm" to "fm", "wave" to "worm", "drum" to "kit", "pluck" to "pluck").getValue(kind)
            rule.onNodeWithTag("body-$bodyTag").assertExists()
            // MM-P133: every body wears its glow layer (an outline on each part you can grab)
            rule.onNodeWithTag("glow-$bodyTag").assertExists()
            val k = state.synthOn(state.project.sel)!!.kind
            // MM-P154: which ratios and decay the FM creature draws follows its algorithm, so the body's ids come from the patch
            val drawn = com.tideclock.messmachine.ui.bodyIds(state.synthOn(state.project.sel)!!)
            // the neck (Algorithm) last: it changes which eyes FM draws
            val ids = k.params.filter { it.id != "mode" && it.id != "model" && it.id in drawn }.map { it.id }.sortedBy { if (it == "algo") 1 else 0 }
            // what the body does not draw stays a knob under it
            for (pm in k.params.filter { it.simple && it.id != "mode" && it.id != "model" && it.id !in drawn }) rule.onNodeWithTag("knob-${pm.id}").assertExists()
            for (id in ids) {
                val pm = k.params.first { it.id == id }
                val before = ids.associateWith { state.synthOn(state.project.sel)!!.get(it) }
                val dy = if (pm.toKnob(before.getValue(id)) > .6) 14f else -14f
                at("obj-$id").performTouchInput { down(center); repeat(12) { moveBy(Offset(0f, dy)) }; up() }
                settle()
                assertNotEquals("$kind: dragging the $id part turns $id", before.getValue(id), state.synthOn(state.project.sel)!!.get(id), 1e-9)
                for (o in ids) if (o != id) assertEquals("$kind: dragging $id leaves $o alone", before.getValue(o), state.synthOn(state.project.sel)!!.get(o), 1e-9)
            }
            shot("n6-10-body-$kind")
        }
        // MM-P154: on FM's Two stacks the top stalk eye is operator 2's ratio, the low eyes operator 4's, the drip operator 2's
        // decay; on One drives three the top eye moves to operator 4 (its only modulator)
        at("synthkind-fm").performClick(); settle()
        rule.runOnUiThread { state.setSynth(state.project.sel, "algo", 3.0, true) }; settle()
        for (id in listOf("r2", "r4", "d2")) rule.onNodeWithTag("obj-$id").assertExists()
        rule.runOnUiThread { state.setSynth(state.project.sel, "algo", 4.0, true) }; settle()
        assertEquals(com.tideclock.messmachine.ui.fmEyes(4).first, "r4")
        rule.onNodeWithTag("obj-d4").assertExists()
        val r4 = state.synthOn(state.project.sel)!!.get("r4")
        at("obj-r4").performTouchInput { down(center); repeat(12) { moveBy(Offset(0f, if (r4 > 8) 14f else -14f)) }; up() }
        settle()
        assertNotEquals("One drives three: the top eye turns operator 4's ratio", r4, state.synthOn(state.project.sel)!!.get("r4"), 1e-9)
        at("obj-r4").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300); settle()
        shot("n6-13-fm-eye-held")
        rule.onNodeWithTag("obj-r4").performTouchInput { up() }; settle()
        // MM-P155: the worm's envelope grip is the fin on its back (it was the tail, at the far left)
        at("synthkind-wave").performClick(); settle()
        val fin = rule.onNodeWithTag("obj-penv").fetchSemanticsNode().boundsInRoot
        val worm = rule.onNodeWithTag("body-worm").fetchSemanticsNode().boundsInRoot
        val body = rule.onNodeWithTag("obj-pos").fetchSemanticsNode().boundsInRoot
        assertTrue("the fin is on the worm's back, not its tail (${fin.left} in ${worm.left}..${worm.right})", fin.left > worm.left + worm.width * .2f)
        assertTrue("and above its body (${fin.bottom} over ${body.top})", fin.bottom <= body.top)
        // MM-P156: the String creature's belly fill is Body: dragging the belly moves it
        at("synthkind-pluck").performClick(); settle()
        val b0 = state.synthOn(state.project.sel)!!.get("body")
        at("obj-body").performTouchInput { down(center); repeat(12) { moveBy(Offset(0f, -14f)) }; up() }
        settle()
        assertTrue("dragging the belly up fills it: more Body (${state.synthOn(state.project.sel)!!.get("body")} from $b0)", state.synthOn(state.project.sel)!!.get("body") > b0)
        shot("n6-14-pluck-belly")
    }

    /** MM-P100 (Dec 16): the Pedal Station (in the Live tab since MM-P140), a tap stomps a pedal, a hold opens its knobs. */
    @Test fun pedalStation() {
        at("tab-Live").performClick(); settle()
        at("live-view-pedals").performClick(); settle()
        assertEquals(Tab.Live, state.tab)
        assertEquals("pedals", state.liveRoom.view)
        rule.onNodeWithTag("pedalboard").assertExists()
        for (p in com.tideclock.messmachine.engine.Pedals.ALL) rule.onNodeWithTag("pedal-${p.id}").assertExists()
        at("pedal-drive").performTouchInput { down(center); up() }
        rule.mainClock.advanceTimeBy(400); settle()
        assertTrue("a tap stomps Drive on", "drive" in state.pedalOn)
        at("pedal-delay").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(900); settle()
        rule.onNodeWithTag("pedal-delay").performTouchInput { up() }
        settle()
        assertEquals("a hold opens Delay's knobs", "delay", state.pedalOpen)
        assertTrue("and does not stomp it", "delay" !in state.pedalOn)
        rule.onNodeWithTag("pedal-knobs").assertExists()
        rule.runOnUiThread { state.setPedalKnob("delay", 2, .8f) }; settle()
        assertEquals(.8f, state.pedalKnob("delay", 2), 1e-6f)
        shot("n6-11-pedal-station")
        at("pedal-drive").performTouchInput { down(center); up() }
        rule.mainClock.advanceTimeBy(400); settle()
        assertTrue("a second tap stomps it off", "drive" !in state.pedalOn)
    }

    /** MM-P101 (Dec 16): Vox (in the Live tab since MM-P140), a tap switches an organ, a hold opens its knobs. */
    @Test fun voxBody() {
        at("tab-Live").performClick(); settle()
        at("live-view-vox").performClick(); settle()
        assertEquals("vox", state.liveRoom.view)
        for (o in com.tideclock.messmachine.engine.Vox.ALL) rule.onNodeWithTag("vox-${o.id}").assertExists()
        at("vox-throat").performTouchInput { down(center); up() }
        rule.mainClock.advanceTimeBy(400); settle()
        assertTrue("a tap switches the Throat on", "throat" in state.voxOn)
        at("vox-skull").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(900); settle()
        rule.onNodeWithTag("vox-skull").performTouchInput { up() }
        settle()
        assertEquals("a hold opens the Skull's knobs", "skull", state.voxOpen)
        rule.onNodeWithTag("vox-knobs").assertExists()
        shot("n6-12-vox")
    }
}
