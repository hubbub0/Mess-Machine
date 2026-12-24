package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Theory
import com.tideclock.messmachine.ui.C
import com.tideclock.messmachine.ui.Family
import com.tideclock.messmachine.ui.Hw
import com.tideclock.messmachine.ui.Icons
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.Slime
import com.tideclock.messmachine.ui.SwipeWash
import com.tideclock.messmachine.ui.Tier
import com.tideclock.messmachine.ui.UiFlags
import com.tideclock.messmachine.ui.familyOf
import com.tideclock.messmachine.ui.familyOfTag
import com.tideclock.messmachine.ui.keyFamily
import com.tideclock.messmachine.ui.keyShapeSide
import com.tideclock.messmachine.ui.lampFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
 * Night run, Dec 7, stage 2: MM-P15 (one meaning per colour: seven families, the lamp for on, cream for picked),
 * MM-P16 (the swipe wash on the selected pad, flooding as a finger swipes), MM-P17 (chord slime with one drip per family)
 * and MM-P27 (keys lay out by their shape).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class NightStage2Test {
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

    private fun screen(): Bitmap = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)

    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = screen()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }

    /** The colour on screen at a point given in the app's own pixels (boundsInRoot). */
    private fun pixelAt(x: Float, y: Float): Int {
        val content = rule.activity.findViewById<android.view.View>(android.R.id.content)
        val loc = IntArray(2); content.getLocationInWindow(loc)
        return screen().getPixel((loc[0] + x).toInt(), (loc[1] + y).toInt())
    }

    private fun near(px: Int, c: Color, tol: Int = 48): Boolean {
        val r = (c.red * 255).toInt(); val g = (c.green * 255).toInt(); val b = (c.blue * 255).toInt()
        return kotlin.math.abs(android.graphics.Color.red(px) - r) <= tol && kotlin.math.abs(android.graphics.Color.green(px) - g) <= tol &&
            kotlin.math.abs(android.graphics.Color.blue(px) - b) <= tol
    }

    private fun at(tag: String) = rule.onNodeWithTag(tag)
        .also { try { it.performScrollTo() } catch (_: AssertionError) {}; rule.mainClock.advanceTimeBy(600); settle() }

    private fun tab(label: String) {
        if (label == "Pads") state.pickPlayLayout(false)
        rule.onNodeWithTag("tab-$label").performClick(); settle()
    }

    @Test fun familiesWashSlimeAndShapes() {
        rule.runOnUiThread { state.pickSkin("specimen") }; settle()

        // ---- MM-P15: one meaning per colour ----
        assertEquals("Automation is Record", Family.Record, keyFamily(null, "auto-rec", null, "Automation"))
        assertEquals("Rec is Record", Family.Record, keyFamily(null, "rec", "Rec", "Rec"))
        assertEquals("a clear is Record", Family.Record, keyFamily(null, null, null, "Clear bar 2", Tier.Danger))
        assertEquals("the Padiano key is Play", Family.Play, familyOf("Keys"))
        assertEquals(Family.Play, familyOf("Glide"))
        for (n in listOf("Sample", "Analog", "FM", "Wavetable", "Drums", "Pluck", "Granular", "Sounds", "Tuning fork")) assertEquals("$n is Source", Family.Source, familyOf(n))
        for (n in listOf("Menu", "Edit", "Pack", "Settings", "Copy", "Mute", "Solo")) assertEquals("$n is Tools", Family.Tools, familyOf(n))
        for (n in listOf("FX", "Low pass", "LFO", "XY square", "Stutter", "Desk")) assertEquals("$n is Shape", Family.Shape, familyOf(n))
        assertEquals("bank chips are Places", Family.Places, familyOfTag("bank-1"))
        assertEquals("the loop readout is Transport", Family.Transport, familyOfTag("loop-open"))
        assertEquals(Family.Transport, familyOf("Tempo"))
        for ((name, v) in Icons.all) assertTrue("$name has a family", Family.byKey(v.second) != null || v.second == "content")
        assertEquals("on never borrows pink: the lamp is amber", Hw.Amber, lampFor("repeat-toggle", C.Pink, false))
        assertEquals("Rec's lamp is red", C.Riot, lampFor("rec", C.Riot, false))
        assertEquals("Automation's lamp is red", C.Riot, lampFor("auto-rec", C.Riot, false))
        val specimenLime = Family.Source.color
        rule.runOnUiThread { state.pickSkin("classic") }; settle()
        assertNotEquals("every skin keeps its own shade of a family", specimenLime, Family.Source.color)
        rule.runOnUiThread { state.pickSkin("specimen") }; settle()

        // ---- MM-P16: the swipe wash on the selected pad only ----
        tab("Pads")
        rule.runOnUiThread { state.bank = 0; state.selectPad(0, false) }; settle()
        val loaded = (0 until 16).count { state.project.kit[it].isNotEmpty() }
        assertTrue("the Play tab has several sounds ($loaded)", loaded >= 2)
        // MM-P165: empty pads wear their own four faint marks (the swipes of an empty pad), so count loaded pads here
        fun full(i: Int) = state.project.kit[i].isNotEmpty()
        val washed = (0 until 16).filter { full(it) && state.swipeWashFor("pad-$it").isNotEmpty() }
        assertEquals("only the selected pad shows its washes", listOf(0), washed)
        val w0 = state.swipeWashFor("pad-0")
        assertEquals("left: Sample, lime", Family.Source, w0["left"])
        assertEquals("right: FX, teal", Family.Shape, w0["right"])
        assertEquals("down: Padiano, pink", Family.Play, w0["down"])
        assertEquals("up: the Edit tray, bone", Family.Tools, w0["up"])
        assertEquals("Rec swipes down to Automation and left to Capture (MM-P226), red", mapOf("down" to Family.Record, "left" to Family.Record), state.swipeWashFor("rec"))
        assertEquals("the loop readout swipes both ways, yellow", Family.Transport, state.swipeWashFor("loop-open")["left"])
        // MM-P210 (Dec 23): settings open on a hold now, so a dock key with settings washes no edge
        assertEquals("a settings key no longer swipes up", emptyMap<String, Family>(), state.swipeWashFor("hold-toggle"))
        shot("n2-01-play-wash-specimen")
        // an empty pad never washes, even picked
        val empty = (0 until 16).firstOrNull { state.project.kit[it].isEmpty() }
        if (empty != null) {
            rule.runOnUiThread { state.selectPad(empty, false) }; settle()
            assertEquals("an empty pad shows its own swipes, not HotKeys (MM-P165)", setOf("left", "up", "right", "down"), state.swipeWashFor("pad-$empty").keys)
            assertEquals("its record swipes are red", Family.Record, state.swipeWashFor("pad-$empty")["down"])
            assertTrue("and no loaded pad washes", (0 until 16).none { full(it) && state.swipeWashFor("pad-$it").isNotEmpty() })
            rule.runOnUiThread { state.selectPad(0, false) }; settle()
        }
        // HotKeys changed: every loaded pad washes for two seconds, then only the picked one again
        rule.runOnUiThread { state.setSwipe("up", state.swipe["up"] ?: "edit") }; settle()
        assertEquals("all loaded pads wash after a HotKeys change", loaded, (0 until 16).count { full(it) && state.swipeWashFor("pad-$it").isNotEmpty() })
        shot("n2-02-hotkeys-flash")
        rule.mainClock.advanceTimeBy(2300); settle()
        assertFalse("the flash ends after two seconds", state.washAll)
        assertEquals(listOf(0), (0 until 16).filter { full(it) && state.swipeWashFor("pad-$it").isNotEmpty() })

        // a swipe right floods the pad teal (FX), past the line up to half the pad
        val b = rule.onNodeWithTag("pad-0").fetchSemanticsNode().boundsInRoot
        val px = b.left + b.width * .84f; val py = b.top + b.height * .5f
        assertFalse("at rest the lens is shallow: the pad shows inside it", near(pixelAt(px, py), Family.Shape.color, 30))
        rule.onNodeWithTag("pad-0").performTouchInput { down(Offset(width * .15f, height * .5f)); moveBy(Offset(260f, 0f)) }
        settle()
        assertEquals("the finger's swipe is live on pad 1", "pad-0", SwipeWash.live?.tag)
        val (dir, far) = SwipeWash.dirOf(SwipeWash.live!!)
        assertEquals("right", dir)
        assertTrue("past the swipe line", far > 1f)
        assertTrue("the right lens fills at most half the pad", SwipeWash.lens(far)[0] <= .5f)
        assertTrue("past the line the wash floods teal", near(pixelAt(px, py), Family.Shape.color))
        shot("n2-03-swipe-floods-teal")
        rule.onNodeWithTag("pad-0").performTouchInput { up() }; settle()
        assertNull("the wash settles when the finger lifts", SwipeWash.live)
        rule.runOnUiThread { state.tray = null; state.overlay = null; state.showFx = false }; settle()

        // ---- MM-P17: chord slime on a C major Padiano ----
        Slime.drawn.clear()
        rule.runOnUiThread {
            state.setRoot(0); state.setScale("Major"); state.switchPadianoKeys(false)
            state.pickChordMode("set:Plain Major"); state.setPadOpt(0, commit = false) { pack = "keys" }; state.packHidden.remove(0); if (0 !in state.keyboards) state.toggleKeyboard(0)
        }
        settle()
        val mode = state.chordMode
        // MM-P153 (Dec 19): one drip per chord (it was one per family, two or three coloured layers on a key)
        val want = (0 until Theory.setSize(mode)).count { Theory.families(0, it, mode, "Major", 0) != 0 }
        val seven = (0 until 7).sumOf { Integer.bitCount(Theory.families(0, it, mode, "Major", 0)) }
        assertEquals("Plain Major in C: C, Dm, Em, F, G, Am, B dim have 11 families between them", 11, seven)
        for (j in 0 until Theory.setSize(mode)) assertTrue("one to three drips a chord", Integer.bitCount(Theory.families(0, j, mode, "Major", 0)) in 1..3)
        at("chord-slots-0")
        // the slime is counted while it draws: the screenshot draws the screen
        shot("n2-04-chord-slots-slime")
        assertEquals("one drip per chord on the chord slots", want, Slime.drawn["chord-slots-0"])
        val plan = Slime.plan((0 until Theory.setSize(mode)).map { Slime.Cell(it * 10f, it * 10f + 10f, Theory.families(0, it, mode, "Major", 0)) })
        for (i in 1 until plan.size) if (plan[i].fam == plan[i - 1].fam) assertNotEquals("neighbours of a colour differ in shape", plan[i].shape, plan[i - 1].shape)
        assertEquals("the plan is the same every time (seeded)", plan.map { it.shape }, Slime.plan((0 until Theory.setSize(mode)).map { Slime.Cell(it * 10f, it * 10f + 10f, Theory.families(0, it, mode, "Major", 0)) }).map { it.shape })
        // ---- MM-P102, MM-P106 Smash: Pick chords, tap boxes to pick them, Smash shows only those, Unsmash all
        fun tapBox(cx: Float, cy: Float) {
            at("chord-slots-0").performTouchInput { down(androidx.compose.ui.geometry.Offset(width * cx, height * cy)); advanceEventTime(60); up() }
            settle()
        }
        fun flickUp(cx: Float, cy: Float) = tapBox(cx, cy)
        assertTrue("no picks yet", state.smashPicks(0).isEmpty())
        assertTrue("no Smash key before a pick", rule.onAllNodesWithTag("smash-0", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        state.engine.render(FloatArray(512), 256)  // anything already queued plays first, so it isn't counted
        val t0p = state.engine.triggers
        at("smash-pick-0").performClick(); settle()
        assertTrue(state.smashPicking)
        // on a phone the set is two rows (perRow boxes in the top one)
        val perRow = (Theory.setSize(mode) + 1) / 2
        val second = perRow + 1
        flickUp(.5f / perRow, .25f)        // the first box, top row
        flickUp(1.5f / perRow, .75f)       // second in the bottom row: flicked up across the top row
        assertEquals("a tap with Pick on picks the box", listOf(0, second), state.smashPicks(0))
        state.engine.render(FloatArray(512), 256)
        assertEquals("picking plays nothing", t0p, state.engine.triggers)
        assertFalse("picking does not smash yet", state.smashed(0))
        shot("n2-06-smash-picked")
        at("smash-0").performClick(); settle()
        assertTrue(state.smashed(0))
        assertFalse("Smash turns Pick off", state.smashPicking)
        assertEquals("saved on the pad", "Plain Major|0,$second|1", state.project.opt(0).smash)
        shot("n2-07-smashed")
        // smashed: two big boxes; the right one plays Am (slot 6)
        at("chord-slots-0").performTouchInput { down(androidx.compose.ui.geometry.Offset(width * .75f, height * .5f)) }; settle()
        assertTrue("the second box is slot ${second + 1} (${state.lastChord})", state.lastChord.startsWith(Theory.slotName(mode, second, 0)))
        at("chord-slots-0").performTouchInput { up() }; settle()
        // a key change keeps the picks: they are degrees of the set
        rule.runOnUiThread { state.setRoot(2) }; settle()
        assertEquals(listOf(0, second), state.smashPicks(0))
        rule.runOnUiThread { state.setRoot(0) }; settle()
        at("smash-0").performClick(); settle()
        assertFalse("Unsmash shows every box", state.smashed(0))
        at("smash-pick-0").performClick(); settle()
        flickUp(.5f / perRow, .25f); flickUp(1.5f / perRow, .75f)
        at("smash-pick-0").performClick(); settle()
        assertTrue("tapping the picks again lets them go", state.smashPicks(0).isEmpty())
        assertEquals("", state.project.opt(0).smash)
        // the squares, a chord on every key
        rule.runOnUiThread { state.pickChordMode("triad") }; settle()
        at("piano-keys-0")
        shot("n2-05-squares-slime")
        assertTrue("the squares carry slime", (Slime.drawn["piano-keys-0"] ?: 0) > 0)
        // the legend: three colours with their shapes
        rule.runOnUiThread { state.switchKeysBar(true) }; settle()
        at("chord-families").assertExists()
        shot("n2-06-slime-legend")
        rule.runOnUiThread { state.switchKeysBar(false) }; settle()

        // ---- MM-P27: keys lay out by their shape ----
        assertTrue(keyShapeSide(120f, 54f, false)); assertFalse(keyShapeSide(60f, 54f, true))
        // MM-P151 (Dec 19): Glide is now a square key, the snail over its word (it was the long-key example)
        at("glide-0")
        val gl = rule.onNodeWithTag("glide-0").fetchSemanticsNode()
        assertTrue("Glide is a square key (${gl.size})", gl.size.width < gl.size.height * 1.9f)
        val gIcon = rule.onNode(hasContentDescription("Glide") and hasAnyAncestor(hasTestTag("glide-0")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val gWord = rule.onNode(hasText("GLIDE") and hasAnyAncestor(hasTestTag("glide-0")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("a square key: the snail on top of the word", gIcon.bottom <= gWord.top + 2f)
        val dens = rule.density.density
        assertTrue("the icon shows (${gIcon.height / dens} dp)", gIcon.height / dens >= 19f)
        shot("n2-07-long-key")
        rule.runOnUiThread { if (0 in state.keyboards) state.toggleKeyboard(0) }; settle()
        // MM-P206 (Dec 23): Click and Count are one whole key by the bank worm, its icon over the word
        at("loop-click")
        val ck = rule.onNodeWithTag("loop-click").fetchSemanticsNode()
        assertTrue("Click is a whole key, at least 44 dp tall (${ck.size})", ck.size.height / dens >= 43.5f)
        val cIcon = rule.onNode(hasContentDescription("Click") and hasAnyAncestor(hasTestTag("loop-click")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val cWord = rule.onNode(hasText("CLICK") and hasAnyAncestor(hasTestTag("loop-click")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the icon over the word", cIcon.bottom <= cWord.top + 2f)
        assertTrue("the icon shows (${cIcon.height / dens} dp)", cIcon.height / dens >= 14f)
        shot("n2-08-square-key")

        // the other kept skins
        rule.runOnUiThread { state.pickSkin("classic") }; settle()
        shot("n2-09-play-classic")
        rule.runOnUiThread { if (0 !in state.keyboards) state.toggleKeyboard(0) }; settle()
        at("piano-keys-0")
        shot("n2-10-slime-classic")
        rule.runOnUiThread { state.pickSkin("stage") }; settle()
        shot("n2-11-slime-stage")
        rule.runOnUiThread { if (0 in state.keyboards) state.toggleKeyboard(0); state.pickSkin("specimen") }; settle()
    }
}
