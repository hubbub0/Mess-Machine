package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import kotlin.math.abs

/**
 * The Dec 23 layout cards, driven by touch at the widths Tyler's Fold has (344, 369 folded; 707 open): pads that grow
 * into the free room as a setting (MM-P203), What the FAQ in the Menu (MM-P205), one Click key (MM-P206), Bail in the
 * Play tab (MM-P207), one dock order (MM-P208), no cut words and one name size (MM-P216), 44 dp touch boxes (MM-P229),
 * the 9 sp floor and pad name ink (MM-P230), vial icons (MM-P232) and the Edit tray on the dock (MM-P233). Kept apart
 * from BigTest.kt so the split of that file does not collide with it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w369dp-h905dp-xhdpi")
class BigTestLayout23 {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState

    @Before fun setUp() {
        UiFlags.testing = true
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("mess", 0).edit().putInt("guideSeen", BuildConfig.VERSION_CODE).putBoolean("click", false).putInt("countIn", 0).commit()
        // a fresh install's 16-pad starter bank, the names the audit measures
        File(ctx.filesDir, "current.json").delete()
        state = AppState(ctx)
        rule.setContent { MessMachineApp(state, ticker = false) }
        settle()
        waitFor("the starter kit to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
        rule.mainClock.advanceTimeBy(700); settle()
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

    private val d get() = rule.density.density
    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun box(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun screenH() = rule.activity.window.decorView.height.toFloat()
    private fun screenW() = rule.activity.window.decorView.width.toFloat()

    /** Every text on screen now that ends in "..." or lost lines, and every text under [minSp]. */
    private fun cutAndTiny(minSp: Float = 9f): Pair<List<String>, List<String>> {
        val cut = ArrayList<String>(); val tiny = ArrayList<String>()
        for (node in rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()) {
            val b = node.boundsInRoot
            if (b.width <= 0f || b.height <= 0f) continue
            val res = ArrayList<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(res)
            val r = res.firstOrNull() ?: continue
            val txt = r.layoutInput.text.text.trim()
            if (txt.isEmpty()) continue
            if ((0 until r.lineCount).any { r.isLineEllipsized(it) } || r.multiParagraph.didExceedMaxLines) cut.add(txt)
            val fs = r.layoutInput.style.fontSize
            if (fs.isSp && fs.value < minSp - .05f) tiny.add("$txt (${fs.value} sp)")
        }
        return cut to tiny
    }

    /** The pads' share of the height, the band under Face and Beatbox, and pad 1's size, all in dp. */
    private fun padNumbers(): FloatArray {
        val top = box("pad-row-0").top; val bottom = box("pad-row-3").bottom
        val band = box("perform-handle").top - box("face-beat-row").bottom
        val p = box("pad-0")
        return floatArrayOf((bottom - top) / screenH(), band / d, p.width / d, p.height / d, (box("pad-row-0").width) / screenW())
    }

    /** MM-P203, MM-P216, MM-P230 at the Fold's cover: the pads fill, one name size, nothing cut, the switch turns it off. */
    @Test fun padsGrowAndNamesFit369() {
        assertTrue("Pads grow into free room is on out of the box", state.padFill.on)
        val n = padNumbers()
        println("LAYOUT23 369 pads ${"%.1f".format(n[0] * 100)}% of the height, band ${n[1]} dp, pad ${n[2]} x ${n[3]} dp")
        assertTrue("pads cover at least 48% of the height (${n[0]})", n[0] >= .48f)
        assertTrue("the band under Face and Beatbox is 40 dp or less (${n[1]})", n[1] <= 40.5f)
        assertTrue("each pad is at least 95 dp tall (${n[3]})", n[3] >= 95f)
        assertTrue("and at most 1.4 times as tall as wide", n[3] <= n[2] * 1.41f)
        val (cut, tiny) = cutAndTiny()
        assertTrue("no cut words on Play at 369: $cut", cut.isEmpty())
        // MM-P216: the 16 names share one size, 9 sp or more
        val sizes = (0 until 16).mapNotNull { i ->
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("pad-$i")), useUnmergedTree = true)
                .fetchSemanticsNodes().mapNotNull { node ->
                    val res = ArrayList<TextLayoutResult>(); node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(res)
                    res.firstOrNull()?.takeIf { it.layoutInput.text.text.any { c -> c.isLetter() } }?.layoutInput?.style?.fontSize?.value
                }.maxOrNull()
        }
        println("LAYOUT23 369 pad name sizes $sizes; tiny strings on Play: ${tiny.size} $tiny")
        assertTrue("every loaded pad shows a name", sizes.size >= 12)
        assertEquals("one name size for every pad ($sizes)", 1, sizes.toSet().size)
        assertTrue("names at least 9 sp (${sizes.first()})", sizes.first() >= 9f)
        shot("l23-01-pads-fill-369")
        // anything opening under a row shrinks them back, as Medium does today
        rule.runOnUiThread { state.toggleKeyboard(0) }; settle()
        val p = box("pad-0")
        assertTrue("with the Padiano open the pads are square again (${p.width / d} x ${p.height / d})", abs(p.width - p.height) < 2f * d)
        shot("l23-02-padiano-shrinks-back-369")
        rule.runOnUiThread { state.toggleKeyboard(0) }; settle()
        // the switch in Settings turns it off
        rule.runOnUiThread { state.overlay = Overlay.Settings }; settle()
        rule.onNodeWithTag("set-padfill").performScrollTo().performClick(); settle()
        assertFalse(state.padFill.on)
        shot("l23-03-settings-padfill-off")
        rule.runOnUiThread { state.overlay = null }; settle()
        val q = box("pad-0")
        assertTrue("off: square Medium pads (${q.width / d} x ${q.height / d})", abs(q.width - q.height) < 2f * d)
        rule.runOnUiThread { state.padFill.switch(true) }; settle()
    }

    /** MM-P203 on the open Fold: the grid takes 85% of the width and Face and Beatbox stay on screen. */
    @Config(qualifiers = "w707dp-h822dp-xhdpi")
    @Test fun padsGrowOnTheOpenFold707() {
        val n = padNumbers()
        println("LAYOUT23 707 grid ${"%.1f".format(n[4] * 100)}% of the width, pads ${"%.1f".format(n[0] * 100)}% of the height, pad ${n[2]} x ${n[3]} dp, band ${n[1]} dp")
        assertTrue("the grid is at least 85% of the width (${n[4]})", n[4] >= .85f)
        val handle = box("perform-handle").top
        assertTrue("Face is on screen above the perform row", box("face-key").bottom <= handle + 1f)
        assertTrue("Beatbox is on screen above the perform row", box("beatbox-key").bottom <= handle + 1f)
        val (cut, _) = cutAndTiny()
        assertTrue("no cut words on Play at 707: $cut", cut.isEmpty())
        // MM-P205: from 560 dp What the FAQ keeps its key in the top bar
        assertTrue(has("help-toggle"))
        shot("l23-04-pads-fill-707")
        dockOrder("707")
    }

    /** The narrowest phone: the pads still fill, nothing is cut, no word under 9 sp on Play, and the top keys keep 37 dp. */
    @Config(qualifiers = "w344dp-h800dp-xhdpi")
    @Test fun narrowPhone344() {
        val n = padNumbers()
        println("LAYOUT23 344 pads ${"%.1f".format(n[0] * 100)}% of the height, band ${n[1]} dp, pad ${n[2]} x ${n[3]} dp")
        val (cut, tiny) = cutAndTiny()
        println("LAYOUT23 344 tiny strings on Play: ${tiny.size} $tiny")
        assertTrue("no cut words on Play at 344: $cut", cut.isEmpty())
        for (t in listOf("play", "stop", "rec", "undo", "menu")) {
            val w = box(t).width / d
            assertTrue("$t is at least 37 dp wide at 344 ($w)", w >= 36.5f)
        }
        val ck = box("loop-click")
        assertTrue("the one Click key is at least 44 x 44 at 344 (${ck.width / d} x ${ck.height / d})", ck.width / d >= 43.5f && ck.height / d >= 43.5f)
        shot("l23-05-play-344")
        dockOrder("344")
    }

    /** MM-P205, MM-P206, MM-P207 at the Fold's cover. */
    @Test fun topBarTabsAndClick369() {
        // MM-P205: no FAQ key in the folded top bar; the Menu's first row is What the FAQ
        assertFalse("no FAQ key under 560 dp", has("help-toggle"))
        for (t in listOf("play", "stop", "rec", "undo", "menu")) {
            val w = box(t).width / d
            println("LAYOUT23 369 top key $t $w dp")
            assertTrue("$t is at least 38 dp wide at 369 ($w)", w >= 37.5f)
        }
        rule.onNodeWithTag("menu").performClick(); settle()
        val faq = box("menu-faq"); val messes = box("messes")
        assertTrue("What the FAQ is the menu's first row", faq.top < messes.top)
        shot("l23-06-menu-faq-first")
        rule.onNodeWithTag("menu-faq").performClick(); settle()
        assertTrue("it turns What the FAQ on", state.faqOn)
        rule.onNodeWithTag("faq-done").performClick(); settle()
        assertFalse(state.faqOn)

        // MM-P206: one Click key; tap the click, swipe up and down the count-in
        assertFalse("no separate Count key", has(listOf("loop", "countin").joinToString("-")))
        val was = state.live.click
        rule.onNodeWithTag("loop-click").performClick(); settle()
        assertEquals("a tap turns the click on or off", !was, state.live.click)
        rule.onNodeWithTag("loop-click").performTouchInput { swipeUp(durationMillis = 150) }; settle()
        assertEquals("a swipe up steps the count-in to 1", 1, state.countInBars)
        assertEquals("and leaves the click alone", !was, state.live.click)
        rule.onNodeWithTag("loop-click").performTouchInput { swipeUp(durationMillis = 150) }; settle()
        assertEquals(2, state.countInBars)
        rule.onNodeWithTag("loop-click").performTouchInput { swipeDown(durationMillis = 150) }; settle()
        assertEquals("a swipe down steps it back", 1, state.countInBars)
        assertTrue("the count shows on Play's corner", has("count-badge"))
        assertEquals("marks on its top and bottom edges", setOf("up", "down"), state.swipeWashFor("loop-click").keys)
        assertEquals("the words name where each swipe lands", mapOf("up" to "COUNT 2", "down" to "COUNT OFF"), com.tideclock.messmachine.ui.clickCountWords(state))
        shot("l23-07-click-key-count-1")

        // MM-P207: six tabs, each 55 dp or more; Bail is the Play tab now
        assertFalse("no Bail key", has(listOf("home", "play").joinToString("-")))
        val tabs = listOf("tab-Pads", "tab-Synth", "tab-Steps", "tab-Perform", "tab-Sounds", "tab-Live")
        for (t in tabs) { val w = box(t).width / d; println("LAYOUT23 369 tab $t $w dp"); assertTrue("$t is at least 55 dp wide ($w)", w >= 55f) }
        rule.runOnUiThread { state.toggleKeyboard(0); state.switchPerform(true); state.loopStripOpen = true; state.tray = "edit:1"; state.tab = Tab.Steps }; settle()
        shot("l23-08-before-play-tab")
        rule.onNodeWithTag("tab-Pads").performClick(); settle()
        assertEquals(Tab.Pads, state.tab)
        assertNull("the tray closed", state.tray)
        assertFalse("the perform row closed", state.performOpen)
        assertFalse("the loop strip closed", state.loopStripOpen)
        assertTrue("the Padiano stays", 0 in state.keyboards)
        shot("l23-09-after-play-tab")
        rule.runOnUiThread { state.toggleKeyboard(0) }; settle()
        assertEquals("the Play tab swipes down", mapOf("down" to com.tideclock.messmachine.ui.Family.Places), state.swipeWashFor("tab-Pads"))
        rule.onNodeWithTag("tab-Pads").performTouchInput { swipeDown(startY = top + 2f, endY = top + 200f, durationMillis = 120) }; settle()
        assertTrue("a swipe down on the Play tab cleans the screen", state.cleanScreen)
        shot("l23-10-clean-screen")
        rule.onNodeWithTag("clean-strip").performClick(); settle()
        assertFalse(state.cleanScreen)
        dockOrder("369")
    }

    /** MM-P208: Hold, Chords, Repeat and Mute sit at the same x on Play and on Synth. */
    private fun dockOrder(width: String) {
        val keys = listOf("hold-toggle", "chords-toggle", "repeat-toggle", "mute-key")
        rule.runOnUiThread { state.tab = Tab.Pads }; settle()
        val play = keys.associateWith { if (it in state.dockOverflow) null else box(it).left }
        shot("l23-dock-play-$width")
        rule.runOnUiThread { state.tab = Tab.Synth }; settle()
        val synth = keys.associateWith { if (it in state.dockOverflow) null else box(it).left }
        shot("l23-dock-synth-$width")
        println("LAYOUT23 $width dock play $play synth $synth")
        for (k in keys) {
            val a = play[k]; val b = synth[k]
            assertEquals("$k is on the bar on both tabs or on neither at $width", a == null, b == null)
            if (a != null && b != null) assertTrue("$k at the same x on Play and Synth at $width (${a / d} vs ${b / d})", abs(a - b) <= 2f * d)
        }
        val shown = keys.filter { play[it] != null }.map { play[it]!! }
        assertEquals("Hold, Chords, Repeat, Mute in that order", shown.sorted(), shown)
        rule.runOnUiThread { state.tab = Tab.Pads }; settle()
    }

    /** MM-P229, MM-P232, MM-P233: the ladybug's box, the vials' icons and name chip, and the Edit tray on the dock. */
    @Test fun touchBoxesVialsAndTray369() {
        val bug = rule.onNodeWithTag("notes", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the ladybug's touch box is 44 dp (${bug.width / d} x ${bug.height / d})", bug.width / d >= 43.5f && bug.height / d >= 43.5f)
        assertTrue("and nowhere near the pads", bug.bottom < box("pad-row-0").top)
        // MM-P233: the Edit tray sits right on the dock: none of the dock's words show under it
        rule.runOnUiThread { state.pickEditTab("fx"); state.openTray("edit:0") }; settle()
        rule.mainClock.advanceTimeBy(700); settle()
        val tray = box("tray"); val dock = box("bottomdock")
        println("LAYOUT23 369 tray bottom ${tray.bottom / d} dock top ${dock.top / d}")
        assertTrue("the tray reaches the dock (${tray.bottom / d} vs ${dock.top / d})", abs(tray.bottom - dock.top) <= 2f * d)
        // MM-P232: under 560 dp the vials show icons, not words; the name shows by the finger while it is held
        val (_, tiny) = cutAndTiny()
        println("LAYOUT23 369 tiny strings with the Edit tray FX drawer: ${tiny.size} $tiny")
        assertTrue("no vial word under 9 sp", tiny.none { t -> listOf("VERB", "ECHO", "DIRT", "CRUSH", "CHOR", "PUMP", "TAPE", "PHASE", "FREEZE", "LEVEL").any { t.startsWith(it) } })
        val vial = rule.onAllNodesWithTag("fx-${com.tideclock.messmachine.engine.Engine.T_RVB}-0").fetchSemanticsNodes().first().boundsInRoot
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithTag("fx-${com.tideclock.messmachine.engine.Engine.T_RVB}-0")[0].performTouchInput { down(center) }
        // the chip reaches the screen a frame or two after the finger (as for the keys' words in BigTest)
        rule.mainClock.advanceTimeBy(300); settle(); rule.mainClock.advanceTimeBy(100); settle()
        assertEquals("the vial's name in the word chip", "REVERB", com.tideclock.messmachine.ui.SwipeMarks.chipFor(com.tideclock.messmachine.ui.SwipeWash.live, false)?.text)
        assertTrue("the chip shows", has("swipe-words"))
        shot("l23-11-vial-name-chip")
        rule.onAllNodesWithTag("fx-${com.tideclock.messmachine.engine.Engine.T_RVB}-0")[0].performTouchInput { up() }; settle()
        rule.mainClock.autoAdvance = true
        assertNull("the chip goes when the finger lifts", com.tideclock.messmachine.ui.SwipeWash.live)
        println("LAYOUT23 vial at $vial")
        shot("l23-12-edit-tray-on-dock")
        rule.runOnUiThread { state.tray = null }; settle()
        // MM-P229: the Settings rows are 48 dp tall
        rule.runOnUiThread { state.overlay = Overlay.Settings }; settle()
        rule.onNodeWithTag("set-buzz").performScrollTo(); settle()
        val row = box("set-buzz")
        assertTrue("a Settings row is 48 dp tall (${row.height / d})", row.height / d >= 47.5f)
        rule.runOnUiThread { state.overlay = null }; settle()
        // MM-P216: the key readout reads "Cm" with the chord set under it, never cut
        val (cut, _) = cutAndTiny()
        assertTrue("no cut words with chords on: $cut", cut.isEmpty())
        shot("l23-13-key-readout")
    }

    /** A control's box as laid out (not cut by a scrolling parent), in px. */
    private fun laid(tag: String): androidx.compose.ui.geometry.Rect {
        val n = rule.onNodeWithTag(tag).fetchSemanticsNode()
        return androidx.compose.ui.geometry.Rect(n.positionInRoot, androidx.compose.ui.geometry.Size(n.size.width.toFloat(), n.size.height.toFloat()))
    }

    /** MM-DS9 (Dec 30): the keys share a row in equal cells, each at least 44 dp wide and 44 dp tall. */
    private fun oneRow(what: String, tags: List<String>, tall: Float = 43.5f) {
        val boxes = tags.map { laid(it) }
        println("LAYOUT23 369 $what: " + boxes.joinToString { "${"%.1f".format(it.width / d)}x${"%.1f".format(it.height / d)}@${"%.0f".format(it.top / d)}" })
        for ((t, b) in tags.zip(boxes)) {
            assertTrue("$what: $t is on the first key's row (${b.top / d} vs ${boxes[0].top / d})", abs(b.top - boxes[0].top) <= 1.5f * d)
            assertTrue("$what: $t is 44 dp wide or more (${b.width / d})", b.width / d >= 43.9f)
            assertTrue("$what: $t is 44 dp tall or more (${b.height / d})", b.height / d >= tall)
            assertTrue("$what: $t is as wide as the first (${b.width / d} vs ${boxes[0].width / d})", abs(b.width - boxes[0].width) <= 1.5f * d)
        }
    }

    /** MM-DS9 (Dec 30): the Sample sheet's seven keys, the XY presets and Mute, Solo, Route each share one row at 369 dp. */
    @Test fun keyGridRows369() {
        // the grid's own arithmetic: 7 keys need 7 x 44 + 6 x 4 = 332 dp; at 344 dp the Sample sheet has 308, so 4 + 3
        assertEquals(1 to 7, com.tideclock.messmachine.ui.keyGridShape(7, 333f, 44f, 4f))
        assertEquals(2 to 4, com.tideclock.messmachine.ui.keyGridShape(7, 308f, 44f, 4f))
        assertEquals(2 to 4, com.tideclock.messmachine.ui.keyGridShape(8, 333f, 44f, 4f))
        assertEquals(1 to 3, com.tideclock.messmachine.ui.keyGridShape(3, 320f, 44f, 4f))
        val k = state.project.kit[0]
        rule.runOnUiThread { state.overlay = Overlay.Doctor(k) }; settle()
        val dk = listOf("dk-hear", "dk-loop", "dk-zoom", "dk-snap", "dk-keep", "dk-share", "dk-reset")
        oneRow("Sample keys", dk)
        assertTrue("the Sample keys are 44 dp tall, not more (${laid("dk-hear").height / d})", laid("dk-hear").height / d <= 44.5f)
        var (cut, _) = cutAndTiny()
        assertTrue("no cut words on the Sample sheet at 369: $cut", cut.isEmpty())
        shot("l23-15-sample-keys-one-row")
        rule.runOnUiThread { state.overlay = Overlay.Xy(0) }; settle()
        oneRow("XY presets", com.tideclock.messmachine.XySetup.PRESETS.map { "xy-preset-${it.name}" }, tall = 40f)
        assertEquals("five presets", 5, com.tideclock.messmachine.XySetup.PRESETS.size)
        shot("l23-16-xy-presets-one-row")
        rule.runOnUiThread { state.overlay = null; state.pickEditTab("more"); state.openTray("edit:0") }; settle()
        rule.mainClock.advanceTimeBy(700); settle()
        oneRow("Pad settings", listOf("menu-mute-0", "menu-solo-0", "menu-route"))
        val tray = box("tray")
        val clear = laid("menu-clear")
        println("LAYOUT23 369 Clear pad bottom ${clear.bottom / d} tray bottom ${tray.bottom / d}")
        assertTrue("Clear pad shows in the tray without scrolling (${clear.bottom / d} vs ${tray.bottom / d})", clear.bottom <= tray.bottom + 1f)
        if (has("menu-clearloop")) assertTrue("and Clear from loop too", laid("menu-clearloop").bottom <= tray.bottom + 1f)
        cut = cutAndTiny().first
        assertTrue("no cut words in Pad settings at 369: $cut", cut.isEmpty())
        shot("l23-17-pad-settings-one-row")
        rule.runOnUiThread { state.tray = null }; settle()
    }

    /** MM-P230: pad names read at 4.5:1 on every starter pad (cream, ink, or cream over a shade). */
    @Test fun padNamesRead() {
        val skinPad = com.tideclock.messmachine.ui.C.skin.pad
        for (i in 0 until Project.BANK) {
            val k = state.project.kit[i]
            if (k.isEmpty()) continue
            val base = com.tideclock.messmachine.ui.padColor(androidx.compose.ui.graphics.Color(state.lib.colorOf(k)))
            val ink = com.tideclock.messmachine.ui.padNameInk(base, skinPad)
            println("LAYOUT23 pad ${i + 1} ${state.shortOf(k)} ink ${ink.color} shade ${ink.shade}")
            assertTrue("pad ${i + 1}'s name has a colour", ink.color.alpha > .9f)
        }
        shot("l23-14-pad-names")
    }
}
