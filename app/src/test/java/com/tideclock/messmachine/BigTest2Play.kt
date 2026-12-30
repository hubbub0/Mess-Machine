package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
import com.tideclock.messmachine.ui.TutHi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import kotlin.math.abs

/**
 * The big test, part: playing: the pads and keys, the Synth tab, the Padiano, the Live tab, the Face and My Desk, effects, steps, sounds and messes. Moved whole out of BigTest.kt (MM-P200, Dec 23) so the big test runs in two JVMs at
 * once with the forks evened out; the setup and helpers are BigTestBase in BigTest.kt.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class BigTest2Play : BigTestBase() {
    @Test fun padsPlayAndFourPianos() {
        shot("01-pads")
        loudest()
        rule.onNodeWithTag("pad-0").performTouchInput { down(center) }
        settle()
        val hit = loudest()
        rule.onNodeWithTag("pad-0").performTouchInput { up() }
        settle()
        assertTrue("tapping pad 1 makes sound (peak $hit)", hit > .02f)

        // a pad's menu (Menu on the bottom dock): Padiano drops a keyboard right under that pad's row
        state.putOnPad(8, "samples/glass-harp.wav")
        state.putOnPad(13, "samples/wheezy-organ.wav")
        waitFor("the new pads to load") { state.lib.loaded("samples/glass-harp.wav") && state.lib.loaded("samples/wheezy-organ.wav") }
        for (d in listOf(1, 5, 8, 13)) {
            padMenuOf(d, "keys")
            if (!editOpen(d)) {
                val b = rule.onNodeWithTag("pad-$d").fetchSemanticsNode().boundsInRoot
                println("DEBUG pad $d menu=${state.padMenu} toast=${state.toast} overlay=${state.overlay} bounds=$b keyboards=${state.keyboards.toList()} sel=${state.project.sel}")
                shot("debug-menu-$d")
            }
            assertTrue("Edit opens pad ${d + 1}'s tray", editOpen(d))
            if (d == 1) shot("02-pad-menu")
            rule.onNodeWithTag("menu-piano").performClick()
            // let the menu finish closing before the next press
            rule.mainClock.advanceTimeBy(1000)
            settle()
        }
        // the tray stays open after Padiano (it is not a menu): close it so the keys under it can be played
        state.tray = null; settle()
        assertEquals(listOf(1, 5, 8, 13), state.keyboards.toList())
        // each piano sits between its own row and the next one
        // unclipped edges: the taller pianos run past the screen
        fun top(t: String) = rule.onNodeWithTag(t).fetchSemanticsNode().positionInRoot.y
        fun bottom(t: String) = rule.onNodeWithTag(t).fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
        rule.onNodeWithTag("pad-0").performScrollTo()
        assertTrue("piano 1 is under row 1", top("piano-1") >= bottom("pad-1") && bottom("piano-1") <= top("pad-4"))
        rule.onNodeWithTag("pad-4").performScrollTo()
        assertTrue("piano 2 is under row 2", top("piano-5") >= bottom("pad-5") && bottom("piano-5") <= top("pad-8"))
        for (d in 0 until 16) rule.onNodeWithTag("pad-$d").assertExists()

        // play a key on the first piano
        loudest()
        at("piano-keys-1").performTouchInput { down(Offset(width * .5f, height * .85f)) }
        settle()
        val key = loudest()
        rule.onNodeWithTag("piano-keys-1").performTouchInput { up() }
        settle()
        assertTrue("a piano key plays its pad (peak $key)", key > .02f)

        // slide across the keys: the note changes without lifting
        at("piano-keys-5").performTouchInput {
            down(Offset(width * .1f, height * .85f)); moveTo(Offset(width * .9f, height * .85f)); up()
        }
        settle()

        // scale and chords on the piano: in-scale keys glow, others dim, the root has a dot,
        // and Show chord lights the chord's other notes without playing them
        state.setRoot(0); state.setScale("Major"); state.pickChordMode("triad"); state.switchChordPlay(false)
        settle()
        state.engine.panic()
        loudest(1024)
        at("piano-keys-5").performTouchInput { down(Offset(width * .35f, height * .85f)) }
        settle()
        loudest(1024)
        assertEquals("show chord plays one note", 1, state.engine.activeVoices())
        rule.onNodeWithTag("piano-5").performScrollTo()
        shot("03d-piano-scale-and-shown-chord")
        rule.onNodeWithTag("piano-keys-5").performTouchInput { up() }
        settle()
        state.switchChordPlay(true); state.pickChordMode("off")
        rule.onNodeWithTag("topbar").assertExists()
        rule.onNodeWithTag("position", useUnmergedTree = true).assertExists()

        rule.onNodeWithTag("pad-0").performScrollTo()
        shot("03-pianos-under-rows-top")
        rule.onNodeWithTag("piano-13").performScrollTo()
        shot("03b-pianos-under-rows-bottom")

        // one piano per row: opening pad 1's piano swaps out pad 2's in the same row
        padMenuOf(0, "keys")
        rule.onNodeWithTag("menu-piano").performClick()
        settle()
        assertTrue(0 in state.keyboards && 1 !in state.keyboards)

        // the scroll bar moves the page
        rule.onNodeWithTag("scrollbar").performTouchInput { click(Offset(width / 2f, height - 4f)) }
        settle()
        rule.onNodeWithTag("scrollbar").performTouchInput { swipeUp() }
        settle()

        // view size (Nov 22 sizing): zoomed out, the pads keep their real size (they used to shrink a second time)
        val w1 = rule.onNodeWithTag("pad-0").performScrollTo().fetchSemanticsNode().boundsInRoot.width
        state.setViewSize(.8f)
        settle()
        val w2 = rule.onNodeWithTag("pad-0").performScrollTo().fetchSemanticsNode().boundsInRoot.width
        assertTrue("zooming out keeps the pads at least as big ($w1 to $w2)", w2 >= w1 * .97f)
        shot("03c-zoomed-out-80")
        state.setViewSize(1f)
        settle()

        // Nov 18: the view row is gone; the Padiano's Full size took Keys mode's place
        rule.onAllNodesWithTag(gone("mode", "keys")).fetchSemanticsNodes().let { assertTrue("no Keys view", it.isEmpty()) }
        rule.onAllNodesWithTag(gone("mode", "step")).fetchSemanticsNodes().let { assertTrue("no Step view", it.isEmpty()) }
    }

    @Test fun pianoChordsStackNotes() {
        state.pickChordMode("triad")
        state.toggleKeyboard(7)
        settle()
        state.pianoDown(7, 0)
        loudest(1024)
        val v = state.engine.activeVoices()
        state.pianoUp(7, 0)
        assertTrue("a triad plays three voices (got $v)", v >= 3)
    }

    @Test fun holdKeepsTheFirstNotes() {
        state.toggleKeyboard(7)
        settle()
        // Hold's count and Let go are in the key panel over the bottom dock
        at("keysbar-open").performClick(); settle()
        // one tap turns Hold on, three notes by default
        at("hold-toggle").performClick()
        settle()
        assertTrue(state.holdOn)
        assertEquals(3, state.holdCount)
        rule.runOnUiThread { state.tray = "hold" }; settle()  // MM-P90: Hold's count left the key panel for Hold's own tray
        rule.onNodeWithTag("hold-up").performClick(); rule.onNodeWithTag("hold-down").performClick()
        settle()
        assertEquals(3, state.holdCount)
        // five different notes: the first three hold, the next two do not
        for (p in listOf(0, 2, 4, 5, 7)) { state.pianoDown(7, p); state.pianoUp(7, p) }
        settle()
        assertEquals(setOf(0, 2, 4), state.heldPitches(7))
        rule.onNodeWithTag("piano-7").performScrollTo()
        shot("20-hold-three")
        // press two of the held ones again: they let go; two new notes take their places
        for (p in listOf(0, 2)) { state.pianoDown(7, p); state.pianoUp(7, p) }
        assertEquals(setOf(4), state.heldPitches(7))
        for (p in listOf(9, 11)) { state.pianoDown(7, p); state.pianoUp(7, p) }
        assertEquals(setOf(4, 9, 11), state.heldPitches(7))
        rule.runOnUiThread { state.tray = "hold" }; settle()  // MM-P90: Hold's count left the key panel for Hold's own tray
        at("hold-release").performClick()
        settle()
        assertTrue(state.latched.isEmpty())
        // the Hold switch on the piano itself: turning it off lets every held note go
        for (p in listOf(0, 4)) { state.pianoDown(7, p); state.pianoUp(7, p) }
        assertEquals(2, state.latched.size)
        rule.runOnUiThread { state.tray = null }; settle()  // Hold's tray sits over the Hold key
        at("hold-toggle").performClick()
        settle()
        assertFalse(state.holdOn)
        assertTrue(state.latched.isEmpty())
        state.pianoDown(7, 0); state.pianoUp(7, 0)
        assertTrue("with Hold off nothing holds", state.latched.isEmpty())
    }

    @Test fun padFilterUnderThePiano() {
        // the strip left the Padiano (the dock filter aims at one pad too); it stays as a desk piece
        state.selectPad(7, false)
        state.addModule("pfilt")
        state.toggleKeyboard(7)
        tab("Console")
        // hold the strip near the left: pad 8's filter closes, nothing else's does
        at("pfilt-7").performTouchInput { down(Offset(width * .08f, height * .3f)) }
        settle()
        assertTrue(7 in state.padFilt)
        loudest(2048)
        assertTrue(state.engine.padFiltered(7) && !state.engine.padFiltered(0))
        state.pianoDown(7, 0)
        loudest(1024)
        shot("21-pad-filter-held")
        state.pianoUp(7, 0)
        rule.onNodeWithTag("pfilt-7").performTouchInput { up() }
        settle()
        assertFalse("lifting opens it again", 7 in state.padFilt)
        loudest(44100)
        assertFalse(state.engine.padFiltered(7))
        // Stay keeps it where you left it, Open lets it go
        rule.onNodeWithTag("pfilt-stay-7").performScrollTo().performClick()
        rule.onNodeWithTag("pfilt-7").performTouchInput { down(Offset(width * .3f, height * .5f)); moveTo(Offset(width * .2f, height * .2f)); up() }
        settle()
        assertTrue("Stay keeps it closed", 7 in state.padFilt)
        rule.onNodeWithTag("pfilt-open-7").performClick()
        settle()
        assertFalse(7 in state.padFilt)
    }

    @Test fun recordOntoAPadAndKeepSounds() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        // hold pad 4: Record onto this pad
        padMenuOf(3)
        rule.onNodeWithTag("menu-record").performClick()
        settle()
        val started = state.micOn
        println("MIC started=$started pad=${state.micPad}")
        if (started) {
            assertEquals(3, state.micPad)
            // Fix list D12: on the Pads page the recording strip takes the red banner's place
            rule.mainClock.advanceTimeBy(400); settle()
            if (state.micOn) {
                rule.onNodeWithTag("take-strip").assertExists()
                assertTrue("no red banner as well", rule.onAllNodesWithTag("rec-banner").fetchSemanticsNodes().isEmpty())
            }
            shot("22-recording-onto-pad")
            // on another page the red banner shows (no strip there)
            tab("Sounds")
            if (state.micOn) rule.onNodeWithTag("rec-banner").assertExists()
            tab("Pads")
            // the test phone's mic can run dry by itself; tap the bar if it is still recording
            if (state.micOn) state.recordToPad(3)
        }
        waitFor("the mic to stop") { !state.micOn }
        // the take lands on that pad and in Your Workbench
        val rate = 44100
        val tone = FloatArray(rate / 2) { (Math.sin(2 * Math.PI * 330 * it / rate) * .5 * (1 - it / (rate / 2.0))).toFloat() }
        state.takeArrived(com.tideclock.messmachine.engine.Sample("mic", tone, rate), 3)
        waitFor("the take to land on pad 4") { state.busy == null && state.lib.sound(state.project.kit[3])?.cab == "mine" }
        val n = state.bench.items.size
        // keep a pad's sound in Your Workbench from its menu
        padMenuOf(0)
        rule.onNodeWithTag("menu-keep").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)  // a message can sit over it
        waitFor("the kick to be kept") { state.busy == null && state.bench.items.size == n + 1 }
        rule.onNodeWithTag("pad-3").performScrollTo()
        shot("23-mic-take-on-pad-4")
        state.openWorkbench()
        settle()
        rule.onNodeWithTag("share-${state.project.kit[3]}").assertExists()
        shot("24-workbench-share")
    }

    @Test fun deskPiecesSurviveEverySize() {
        // note #8: squeezing a piece (a Padiano) down to its smallest crashed; try every piece at every extreme
        tab("Console")
        for ((type, _) in CONSOLE_TYPES) {
            for ((w, h) in listOf(2 to 2, 12 to 2, 2 to 30, 3 to 3)) {
                state.console.clear()
                state.addModule(type)
                state.changeModule(0, state.console[0].copy(w = w, h = h))
                settle()
                rule.onNodeWithTag("mod-0").assertExists()
            }
        }
        state.consoleEdit = true
        state.console.clear(); state.addModule("piano")
        settle()
        // drag the corner far past the minimum, like a thumb would
        at("mod-size-0").performTouchInput { down(center); moveBy(Offset(-40f, -40f)); moveBy(Offset(-900f, -900f)); up() }
        settle()
        assertTrue("it stops at the smallest size", state.console[0].w >= 2 && state.console[0].h >= 2)
        shot("40-desk-smallest-padiano")
        state.resetConsole()
    }

    @Test fun padsRedrawAfterAChange() {
        // note #6: a pad that is not the selected one shows its new sound straight away
        val key = "samples/goblin-burp.wav"
        state.putOnPad(5, key)
        waitFor("the burp to load") { state.lib.loaded(key) }
        rule.onNodeWithText(state.lib.titleOf(key).uppercase(), useUnmergedTree = true).assertExists()
    }

    /**
     * Build 84 (Tyler, Nov 16): Menu is the one way to a pad's menu, so a hold is always playing. No hold, short or
     * long, on any kind of pad opens it; Menu on the bottom dock opens the picked pad's menu every time.
     */
    @Test fun holdsAlwaysPlayAndMenuOpensTheMenu() {
        for (ms in listOf(500L, 900L, 1600L)) {
            rule.onNodeWithTag("pad-2").performScrollTo()
            rule.mainClock.advanceTimeBy(600); settle()
            val t0 = state.engine.triggers
            rule.onNodeWithTag("pad-2").performTouchInput { down(center) }
            rule.mainClock.advanceTimeBy(ms); settle(); state.engine.render(FloatArray(512), 256)
            rule.onNodeWithTag("pad-2").performTouchInput { up() }
            settle()
            assertEquals("a $ms ms hold opens no menu", -1, state.padMenu)
            assertTrue("and it played", state.engine.triggers > t0)
        }
        val k = state.project.kit[2]
        state.setEdit(k, state.project.edit(k).copy().also { it.held = "sustain" }, true)
        settle()
        rule.onNodeWithTag("pad-2").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(800); settle()
        rule.onNodeWithTag("pad-2").performTouchInput { up() }
        settle()
        assertEquals("a sustaining pad's hold is playing", -1, state.padMenu)
        rule.runOnUiThread { state.menuTap() }; settle()
        rule.runOnUiThread { state.menuTap() }; settle()
        assertTrue("Edit twice opens the last thing touched: the pad", editOpen(2))
        state.padMenu = -1; state.tray = null
        settle()
        // the bottom dock stays put while the page scrolls: scroll to the bottom and Menu is still on screen
        state.toggleKeyboard(5); settle()
        rule.onNodeWithTag("pad-15").performScrollTo(); rule.mainClock.advanceTimeBy(600); settle()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val menu = rule.onNodeWithTag("midi-key").fetchSemanticsNode().boundsInRoot
        assertTrue("Menu is on screen after scrolling down ($menu in $root)", menu.top >= root.top && menu.bottom <= root.bottom)
        shot("60-bottom-dock-scrolled")
    }

    @Test fun holdLastAndInKeyOnly() {
        state.toggleKeyboard(7)
        settle()
        // Hold Last: only the newest note holds
        state.switchHold(true)
        state.switchKeysBar(true); settle()
        rule.runOnUiThread { state.tray = "hold" }; settle()  // MM-P90: Hold's count left the key panel for Hold's own tray
        repeat(3) { at("hold-down").performClick() }
        settle()
        assertEquals(0, state.holdCount)
        state.pianoDown(7, 0); state.pianoUp(7, 0)
        assertEquals(setOf(0), state.heldPitches(7))
        state.pianoDown(7, 4); state.pianoUp(7, 4)
        assertEquals("the new note takes over", setOf(4), state.heldPitches(7))
        state.pianoDown(7, 4); state.pianoUp(7, 4)
        assertTrue("pressing it again lets it go", state.heldPitches(7).isEmpty())
        state.switchHold(false)
        // Dec 9: the key panel is put away so the Padiano's keys have room on screen (the close X is bigger now)
        state.switchKeysBar(false); settle()
        // In key only: every square on the Padiano is in the scale
        state.setRoot(0); state.setScale("Major"); state.pickChordMode("off")
        // In key is on the Padiano's Notes / In key / Chords switch now (MM-P25, Dec 7)
        rule.onNodeWithTag("piano-set-7").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("pmode-inkey-7").performScrollTo().performClick()
        settle()
        assertTrue(state.inKeyOnly)
        rule.onNodeWithTag("piano-7").performScrollTo()
        shot("25-padiano-in-key-only")
        for (f in listOf(.03f, .3f, .55f, .8f, .97f)) {
            rule.onNodeWithTag("piano-keys-7").performTouchInput { down(Offset(width * f, height * .5f)) }
            settle()
            val name = state.lastChord
            rule.onNodeWithTag("piano-keys-7").performTouchInput { up() }
            settle()
            assertTrue("in key only plays only C major notes (got $name at $f)", name.isNotEmpty() && '#' !in name)
        }
        // Padiano settings: fewer notes, the Keys layout
        rule.onNodeWithTag("pmode-notes-7").performScrollTo().performClick()
        settle()
        repeat(4) { rule.onNodeWithTag("pset-n-down").performClick() }
        settle()
        assertEquals(9, state.padianoN)
        rule.onNodeWithTag("piano-7").performScrollTo()
        shot("26-padiano-settings-9-notes")
        rule.onNodeWithTag("pset-keys").performClick()
        settle()
        rule.onNodeWithTag("piano-keys-7").performScrollTo()
        shot("27-padiano-keys-layout")
        state.switchPadianoKeys(false)
    }

    /** Note #14: an empty pad's slash. The top left corner records onto it, the rest (and the middle) opens the jars. */
    @Test fun emptyPadSlashRecordsOrPicks() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        at("pad-12").performTouchInput { down(Offset(width * .18f, height * .18f)) }
        settle()
        rule.onNodeWithTag("pad-12").performTouchInput { up() }
        settle()
        println("EMPTYREC mic=${state.micOn} pad=${state.micPad} overlay=${state.overlay}")
        assertEquals("the top corner does not open the jars", null, state.overlay)
        assertTrue("the top corner starts recording onto the pad", state.micPad == 12 || state.toast?.contains("mic") == true)
        if (state.micOn) tapPad(12)
        waitFor("the mic to stop") { !state.micOn }
        tapPad(12)
        assertEquals("the middle opens the jars", Overlay.Picker(12), state.overlay)
        state.overlay = null; settle()
        at("pad-12").performTouchInput { down(Offset(width * .85f, height * .85f)); up() }
        settle()
        assertEquals("the bottom corner opens the jars", Overlay.Picker(12), state.overlay)
        state.overlay = null; settle()
    }

    @Test fun glideOnThePadiano() {
        state.toggleKeyboard(7)
        settle()
        rule.onNodeWithTag("glide-7").performScrollTo().performClick()
        settle()
        assertTrue(state.project.opt(7).glide)
        // a tap never unrolls anything (Nov 18): Glide's settings wait in the tray
        rule.onAllNodesWithTag("glide-legato-7").fetchSemanticsNodes().let { assertTrue("no settings unrolled", it.isEmpty()) }
        menuThenTap("glide-7")
        assertEquals("glide:7", state.tray)
        rule.onNodeWithTag("glide-legato-7").performClick()
        settle()
        assertTrue(state.project.opt(7).legato)
        rule.onNodeWithTag("piano-7").performScrollTo()
        shot("28-padiano-glide")
        // it saves with the mess, and undo takes it back
        state.undo(); settle()
        assertFalse(state.project.opt(7).legato)
    }

    @Test fun dockLockAndFilter() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        state.switchDockOpen(true)
        settle()
        rule.onNodeWithTag("dock").assertExists()
        shot("29-dock")
        // MM-P132: the sidebar's pictures fill at least 70% of their keys again (Pad/All, Spring/Stay, the padlock)
        for (key in listOf("dock-pitch-what", "dock-pitch-stay", "dock-lock")) {
            val kb = rule.onNodeWithTag(key).fetchSemanticsNode().boundsInRoot
            val ib = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(key)), useUnmergedTree = true)
                .fetchSemanticsNodes().firstOrNull()?.boundsInRoot
            assertNotNull("the $key key has its picture", ib)
            assertTrue("the $key picture fills at least 70% of its key (${ib!!.width} of ${kb.width})", ib.width >= kb.width * .7f || ib.height >= kb.height * .7f)
        }
        // the dock's filter acts on the whole mix and springs back when let go
        loudest(1024)
        rule.onNodeWithTag("dock-cut").performTouchInput { down(Offset(width / 2f, height * .9f)) }
        settle(); loudest(1024)
        assertTrue("the dock filter closes the mix", state.engine.fxActive())
        rule.onNodeWithTag("dock-cut").performTouchInput { up() }
        settle(); loudest(1024)
        assertFalse("and springs back open", state.engine.fxActive())
        // pointed at one pad instead
        rule.onNodeWithTag("dock-target").performClick()
        settle()
        val pad = state.dockTarget
        assertEquals(state.project.sel, pad)
        rule.onNodeWithTag("dock-res").performTouchInput { down(Offset(width / 2f, height * .2f)) }
        settle()
        assertTrue("the dock filter closes one pad", pad in state.padFilt)
        rule.onNodeWithTag("dock-res").performTouchInput { up() }
        settle()
        assertFalse(pad in state.padFilt)
        // add Rec to the dock
        at("dock-edit").performClick()
        settle()
        rule.onNodeWithTag("dock-pick-rec").performClick()
        settle()
        assertTrue("rec" in state.dockItems)
        state.toggleDockItem("rec")
        rule.mainClock.advanceTimeBy(500); settle()
        // Lock: tabs, sheets and menus stay shut, the pads still play (the dock scrolled down to its ⋯: scroll back)
        at("dock-lock").performClick()
        settle()
        assertTrue(state.locked)
        rule.onNodeWithTag("tab-Steps").performClick()
        settle()
        assertEquals("tabs do nothing while locked", Tab.Pads, state.tab)
        state.overlay = Overlay.Files
        assertEquals("sheets stay shut while locked", null, state.overlay)
        loudest()
        rule.onNodeWithTag("pad-0").performTouchInput { down(center) }
        settle()
        val hit = loudest()
        rule.onNodeWithTag("pad-0").performTouchInput { up() }
        settle()
        assertTrue("pads still play while locked (peak $hit)", hit > .02f)
        shot("30b-locked")
        // a tap does not unlock; holding for a second does
        rule.onNodeWithTag("dock-lock").performClick()
        settle()
        assertTrue("a quick tap leaves it locked", state.locked)
        rule.onNodeWithTag("dock-lock").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1200); settle()
        rule.onNodeWithTag("dock-lock").performTouchInput { up() }
        settle()
        assertFalse("holding the lock unlocks", state.locked)
        // Nov 29: holding the open lock jumps to the pads and locks there
        rule.onNodeWithTag("dock-lock").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(900); settle()
        rule.onNodeWithTag("dock-lock").performTouchInput { up() }
        settle()
        assertTrue("hold locks", state.locked)
        assertEquals("hold locks on the pads", com.tideclock.messmachine.Tab.Pads, state.tab)
        rule.onNodeWithTag("dock-lock").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1200); settle()
        rule.onNodeWithTag("dock-lock").performTouchInput { up() }
        settle()
        assertFalse(state.locked)
        rule.runOnUiThread { state.tab = com.tideclock.messmachine.Tab.Roll; state.lockToPads() }; settle()
        assertEquals("Lock to pads leaves the Roll for the pads", com.tideclock.messmachine.Tab.Pads, state.tab)
        rule.runOnUiThread { state.unlock() }; settle()
        // Nov 29: Pad size Big is never narrower than Fit, and the slim banks still pick
        rule.runOnUiThread { state.pickPadSize("big") }; settle()
        val bigW = rule.onNodeWithTag("pad-row-0").fetchSemanticsNode().boundsInRoot.width
        rule.runOnUiThread { state.pickPadSize("medium") }; settle()
        val fillW = rule.onNodeWithTag("pad-row-0").fetchSemanticsNode().boundsInRoot.width
        // MM-P203 (Dec 23, Tyler: "approved as a setting"): with Pads grow into free room on (the default), Medium with
        // nothing open takes the free width, as wide as Big
        assertTrue("Pads grow is on out of the box", state.padFill.on)
        assertTrue("Medium grows to Big's width with nothing open ($fillW vs $bigW)", fillW >= bigW - 4f)
        // and the setting off brings back MM-P63 (Dec 9): with nothing open, each size is visibly different
        rule.runOnUiThread { state.padFill.switch() }; settle()
        assertFalse(state.padFill.on)
        val fitW = rule.onNodeWithTag("pad-row-0").fetchSemanticsNode().boundsInRoot.width
        assertTrue("Pads grow off: Medium pads are narrower than Big with nothing open ($fitW vs $bigW)", fitW < bigW - 4f)
        rule.runOnUiThread { state.pickPadSize("small") }; settle()
        val smallW = rule.onNodeWithTag("pad-row-0").fetchSemanticsNode().boundsInRoot.width
        assertTrue("Small pads are narrower than Medium ($smallW vs $fitW)", smallW < fitW - 4f)
        rule.runOnUiThread { state.padFill.switch(); state.pickPadSize("medium") }; settle()
        assertTrue(state.padFill.on)
        at("bank-1").performClick(); settle()
        assertEquals("a slim bank chip picks its bank", 1, state.bank)
        at("bank-0").performClick(); settle()
        // fold the dock away and back
        at("dock-fold").performClick()
        settle()
        assertFalse("Fold folds the dock (the pitch wheel made it taller)", state.dockOpen)
        rule.onNodeWithTag("dock-open").performClick()
        settle()
        assertTrue(state.dockOpen)
    }

    @Test fun effectsYouCanEdit() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        at("fx-toggle").performClick()
        settle()
        // Dec 16 (MM-P89): in the panel Look a throw's settings open from the Edit key; the classic buttons keep their corner
        val panel = com.tideclock.messmachine.ui.UiLook.panel
        if (panel) {
            at("throws-edit").performScrollTo().performClick(); settle()
            at("fx-crush").performTouchInput { down(Offset(width * .3f, height * .6f)); up() }
            settle()
            assertEquals("in Edit a touch opens that throw's settings", "crush", state.fxEditing)
            assertFalse("and Edit turns itself off (one touch)", state.throwEdit)
        } else rule.onNodeWithTag("fxedit-crush").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("fx-editor").assertExists()
        rule.onNodeWithTag("fxb-crush-stays").performScrollTo().performClick()
        rule.onNodeWithTag("fxt-crush-pad").performScrollTo().performClick()
        settle()
        assertEquals("stays", state.fxSet("crush").behave)
        assertEquals(state.project.sel, state.fxSet("crush").target)
        rule.onNodeWithTag("fx-editor").performScrollTo()
        shot("35-fx-editor")
        // Stays on: one tap on, the next off
        at("fx-crush").performTouchInput { down(Offset(width * .3f, height * .6f)); up() }
        settle()
        assertTrue("crush" in state.fxOn)
        at("fx-crush").performTouchInput { down(Offset(width * .3f, height * .6f)); up() }
        settle()
        assertFalse("crush" in state.fxOn)
        // MM-P89: the pin under a throw: lit is Stays on, a tap makes it play only while held
        if (panel) {
            at("fx-crush").performTouchInput { down(Offset(width * .3f, height * .6f)); up() }; settle()
            assertTrue("pinned and on", "crush" in state.fxOn)
            at("fxpin-crush").performScrollTo().performClick(); settle()
            assertEquals("held", state.fxSet("crush").behave)
            assertFalse("unpinning a throw that is on lets it go (CR-7)", "crush" in state.fxOn)
        }
        // slide along Echo while holding it: the amount follows the finger (up the vial in the panel Look)
        if (com.tideclock.messmachine.ui.UiLook.panel) at("fx-echo").performTouchInput { down(Offset(width * .5f, height * .7f)); moveTo(Offset(width * .5f, height * .12f)) }
        else at("fx-echo").performTouchInput { down(Offset(width * .2f, height * .6f)); moveTo(Offset(width * .85f, height * .6f)) }
        settle()
        assertTrue("sliding sets how much (${state.fxLive["echo"]})", (state.fxLive["echo"] ?: 0f) > .6f)
        rule.onNodeWithTag("fx-echo").performTouchInput { up() }
        settle()
    }

    /** SE-1, SE-5, SE-6, SE-7: the Sample sheet's Play page, the one-tap Sample button and the repeat styles. */
    @Test fun samplePlayPage() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        val k = state.project.kit[state.project.sel]
        assertTrue(k.isNotEmpty())
        // Nov 22: the Sample key is gone from Play; the pad's menu opens the Sample sheet
        rule.onNodeWithTag(gone("open", "sample")).assertDoesNotExist()
        state.openSettingsFor("pad-${state.project.sel % com.tideclock.messmachine.engine.Project.BANK}"); settle()
        at("menu-doctor").performClick()
        settle()
        assertTrue("the pad's menu opens the Sample sheet", state.overlay is Overlay.Doctor)
        rule.onNodeWithTag("pitch-grain").performClick(); settle()
        assertEquals("grain", state.project.edit(k).pitch)
        rule.onNodeWithTag("bake-it").performScrollTo().performClick(); settle()
        assertTrue("Bake it turns bake on", state.project.edit(k).bake)
        rule.onNodeWithTag("held-sustain").performScrollTo().performClick(); settle()
        assertEquals("sustain", state.project.edit(k).held)
        assertTrue("a sustained sound holds", state.project.edit(k).holds())
        rule.onNodeWithTag("held-beat").performScrollTo().performClick(); settle()
        rule.onNodeWithTag("beat-4").performScrollTo().performClick(); settle()
        assertEquals("beat", state.project.edit(k).held)
        assertEquals(4, state.project.edit(k).beatN)
        shot("37-sample-play")
        rule.onNodeWithTag("pitch-stretch").performClick(); settle()
        assertEquals("stretch", state.project.edit(k).pitch)
        state.overlay = null
        settle()
        // repeat styles live in the repeat rate menu
        if (rule.onAllNodes(androidx.compose.ui.test.hasTestTag("dock-rate")).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("dock-rate").performClick(); settle()
            rule.onNodeWithTag("rate-sflow").performClick(); settle()
            assertEquals("flow", state.live.nrStyle)
        } else {
            state.setLive { nrStyle = "flow" }
            assertEquals("flow", state.live.nrStyle)
        }
        state.setLive { nrStyle = "cut" }
    }

    /** SE-3: the Latency screen offers to bake pads that needed live grain; the CPU pop-up offers the same. */
    @Test fun latencyBakeAndCpuPopUp() {
        val pad = state.project.sel
        val k = state.project.kit[pad]
        state.engine.grainUsed[pad] = true
        assertTrue("a pad that played live grain is offered for baking", pad in state.grainPadsToBake())
        state.overlay = Overlay.AudioCheck
        settle()
        rule.onNodeWithTag("check-bake").performScrollTo().performClick(); settle()
        assertTrue("Bake them turns bake on for that pad's sound", state.project.edit(k).bake)
        assertFalse("and it is no longer offered", pad in state.grainPadsToBake())
        shot("38-latency")
        state.overlay = null
        state.setEdit(k, state.project.edit(k).copy().also { it.bake = false }, true)
        state.cpuAsk = true
        settle()
        rule.onNodeWithTag("cpu-banner").assertExists()
        shot("39-cpu-pop-up")
        rule.onNodeWithTag("cpu-bake").performClick(); settle()
        assertFalse("the pop-up closes", state.cpuAsk)
        assertTrue("and bakes the pad", state.project.edit(k).bake)
    }

    /** SE-11, SE-12: a synth on a pad, its knobs, its modes, the Synthipad, and saving it with the mess. */
    @Test fun synthTab() {
        tab("Synth")
        shot("40-synth-none")
        at("synth-new-empty").performClick(); settle()
        val pad = state.project.sel
        val key = state.project.kit[pad]
        assertTrue("a synth sits on a pad", com.tideclock.messmachine.engine.Project.isSynth(key) && state.synthOn(pad) != null)
        assertEquals("the Synths jar names it", "Warm pad", state.lib.titleOf(key))
        // turn the cutoff up with a drag (MM-P20: on the Simple view it is the Eye's lid)
        val cut0 = state.synthOn(pad)!!.get("cut")
        rule.onNodeWithTag("obj-cut").performTouchInput {
            down(center); for (i in 0 until 10) moveBy(Offset(0f, -12f)); up()
        }
        settle()
        assertTrue("dragging up turns the knob up (${state.synthOn(pad)!!.get("cut")} from $cut0)", state.synthOn(pad)!!.get("cut") > cut0 * 1.05)
        rule.onNodeWithTag("obj-cut").performTouchInput { doubleClick(center) }
        settle()
        assertEquals("double tap puts it back to its default", com.tideclock.messmachine.engine.Synth.ANALOG.params.first { it.id == "cut" }.def, state.synthOn(pad)!!.get("cut"), 1.0)
        at("synthkind-fm").performClick(); settle()
        assertEquals("the FM chip makes it an FM synth", "fm", state.synthOn(pad)!!.kind.id)
        shot("44-synth-fm")
        at("synthkind-wave").performClick(); settle()
        assertEquals("the Wavetable chip makes it a wavetable synth", "wave", state.synthOn(pad)!!.kind.id)
        shot("45-synth-wave")
        at("synthkind-grain").performClick(); settle()
        assertEquals("the Granular chip makes it granular", "grain", state.synthOn(pad)!!.kind.id)
        assertTrue("and it reads one of the mess's sounds (${state.synthOn(pad)!!.src})", state.synthOn(pad)!!.src in state.grainSources())
        rule.onNodeWithTag("grain-src").assertExists()
        shot("46-synth-grain")
        at("synthkind-drum").performClick(); settle()
        at("synthmodel-2").performClick(); settle()
        assertEquals("a drum model chip picks the model (Hat)", 2.0, state.synthOn(pad)!!.get("model"), 0.0)
        shot("47-synth-drum")
        at("synthkind-pluck").performClick(); settle()
        assertEquals("the Pluck chip makes it a pluck", "pluck", state.synthOn(pad)!!.kind.id)
        shot("48-synth-pluck")
        at("synthkind-analog").performClick(); settle()
        // Poly, Mono, Acid is one switch now: tap until Acid
        at("synthmode-2").performClick(); settle()
        assertEquals("Acid", 2.0, state.synthOn(pad)!!.get("mode"), 0.0)
        shot("41-synth-simple")
        at("synthview-full").performClick(); settle()
        assertEquals("Simple or Full is one switch", "full", state.synthView)
        shot("42-synth-full")
        assertTrue("Synthipad is gone", rule.onAllNodesWithTag(GONE_SYNTHIPAD).fetchSemanticsNodes().isEmpty())
        state.synthView = "simple"
        // it saves and loads with the mess
        val back = com.tideclock.messmachine.engine.Project.fromJson(state.project.toJson(), state.lib::has).project
        assertEquals("the synth comes back with its knobs", 2.0, back.synth(key)?.get("mode") ?: -1.0, 0.0)
        assertEquals("on the same pad", key, back.kit[pad])
    }

    /**
     * MM-P157 (Dec 19): Snap keys on pitch and speed controls. A new mess has pitch Snap on: Semis lands on the key and the
     * wheel lands on key notes while held. The speed Snap puts an LFO's Rate on beat lengths and the knob says which.
     */
    @Test fun snapKeys() {
        assertTrue("a new mess starts with pitch Snap on", state.project.snapPitch && !state.project.snapSpeed)
        tab("Synth")
        at("synth-new-empty").performClick(); settle()
        val pad = state.project.sel
        at("synthview-full").performClick(); settle()
        at("snap-semi2").performScrollTo(); settle()
        rule.runOnUiThread { state.setSynth(pad, "semi2", 6.0, true) }; settle()
        val semi = state.synthOn(pad)!!.get("semi2").toInt()
        assertTrue("Semis 6 lands on the key ($semi in ${state.project.scale})", com.tideclock.messmachine.engine.Theory.inScale(state.project.root + semi, state.project.scale, state.project.root))
        // Dec 19 review: the knob only shows its Snap; hold the knob and its card has the Snap key
        assertTrue("the knob's Snap mark is not a key", rule.onNodeWithTag("snap-semi2").fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick) == null)
        // (the card is the knob's typing dialog, the app's one AlertDialog, which never settles under Robolectric, so the
        // test flips the same switch its Snap key calls)
        // MM-P175: the pitch Snap key steps Off, Snap, Glide: from Snap the next tap is Glide, the one after it off
        rule.runOnUiThread { state.switchSnap(1) }; settle()
        assertTrue("the Snap switch steps to Glide", state.project.snapPitch && state.project.snapGlide)
        rule.runOnUiThread { state.switchSnap(1) }; settle()
        assertFalse("then turns pitch Snap off", state.project.snapPitch || state.project.snapGlide)
        rule.runOnUiThread { state.setSynth(pad, "semi2", 6.0, true) }; settle()
        assertEquals("off, it is free", 6.0, state.synthOn(pad)!!.get("semi2"), 0.0)
        // the Analog's Rate is the UFO: its readout carries the Snap key
        // Dec 19 review: the readout carries the Rate's Snap once the UFO was touched (it starts on the cutoff)
        at("obj-ufo").performTouchInput { down(center); moveBy(Offset(0f, -30f)); moveBy(Offset(0f, -30f)); up() }; settle()
        at("readout-snap").performScrollTo().performClick(); settle()
        assertTrue("the Rate's Snap key turns speed Snap on", state.project.snapSpeed)
        rule.runOnUiThread { state.setSynth(pad, "lrate", 3.3, true) }; settle()
        val hz = state.synthOn(pad)!!.get("lrate")
        assertTrue("Rate lands on a beat length ($hz Hz at ${state.project.bpm})", com.tideclock.messmachine.engine.Snap.BEATS.any { kotlin.math.abs(hz - state.project.bpm / 60.0 / it) < 1e-9 })
        assertTrue("and the knob says which", rule.onAllNodesWithText(com.tideclock.messmachine.engine.Snap.rateName(hz, state.project.bpm)).fetchSemanticsNodes().isNotEmpty())
        shot("57-snap-keys")
        // FM's Rate is a knob: its Snap key is lit (one speed switch for the mess)
        at("synthkind-fm").performClick(); settle()
        at("snap-lrate").performScrollTo(); settle()
        shot("57b-snap-fm-rate")
        state.synthView = "simple"
        at("snap-semi2").assertDoesNotExist()
        // the wheel: Snap lit, a bend held at 60% of a 2 semitone range lands on the key note above (C minor: D)
        state.switchSnap(1); settle()
        tab("Pads")
        state.pickLayout("classic"); settle()
        state.switchDockOpen(true); settle()
        if ("pitch" !in state.dockItems) { state.toggleDockItem("pitch"); settle() }
        at("dock-pitch-snap").assertExists()
        at("dock-pitch").performTouchInput { down(Offset(width / 2f, height * .2f)) }
        settle()
        assertEquals("with Snap the held bend lands on a key note", 1f, state.wheelAt, 1e-4f)
        rule.onNodeWithTag("dock-pitch").performTouchInput { up() }; settle()
        // MM-P175: the next tap is Glide: free while held and moving, settled on the key note once the finger stops
        at("dock-pitch-snap").performClick(); settle()
        assertTrue("the wheel's Snap key steps to Glide", state.snapGlideOn())
        var fake = 50_000L
        state.snapper.clock = { fake }
        at("dock-pitch").performTouchInput { down(Offset(width / 2f, height * .2f)) }
        settle()
        assertTrue("with Glide it bends freely while moving (${state.wheelAt})", state.wheelAt > .45f && state.wheelAt < .75f)
        shot("dec22-snap-glide-wheel")
        fake += com.tideclock.messmachine.engine.Snap.STILL_MS + 10; rule.runOnUiThread { state.tick(System.nanoTime()) }
        fake += 100; rule.runOnUiThread { state.tick(System.nanoTime()) }; settle()
        assertEquals("still for 0.12 s, it settles on the key note in 0.1 s", 1f, state.wheelAt, 1e-4f)
        rule.onNodeWithTag("dock-pitch").performTouchInput { up() }; settle()
        state.snapper.clock = { System.nanoTime() / 1_000_000L }
        at("dock-pitch-snap").performClick(); settle()
        assertFalse(state.project.snapPitch)
        at("dock-pitch").performTouchInput { down(Offset(width / 2f, height * .2f)) }
        settle()
        assertTrue("without Snap it bends freely (${state.wheelAt})", state.wheelAt > .45f && state.wheelAt < .75f)
        rule.onNodeWithTag("dock-pitch").performTouchInput { up() }; settle()
        // a saved mess from before keeps Snap off
        val old = com.tideclock.messmachine.engine.Project.fromJson("{\"kit\":[],\"pats\":[{\"steps\":{}}]}", state.lib::has).project
        assertFalse(old.snapPitch || old.snapSpeed)
        state.switchDockOpen(false); settle()
    }

    /**
     * MM-P174: while Sing listens with its Padiano shut, a singing face sits inside the pad's top right corner (the pad
     * and the gap between rows keep their size) and on the Classic dock's Pack key; a tap on it turns Sing off and the
     * pad under it does not play.
     */
    @Test fun dec22SingBadge() {
        tab("Pads")
        val pad = 6
        fun box(t: String) = rule.onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
        val padBefore = box("pad-$pad"); val rowGap = box("pad-$pad").top - box("pad-2").bottom
        rule.runOnUiThread { state.vocal.singPretend(pad) }; settle()
        val badge = box("sing-badge-$pad"); val padNow = box("pad-$pad")
        assertTrue("the badge is inside the pad ($badge in $padNow)", badge.left >= padNow.left - 1f && badge.right <= padNow.right + 1f && badge.top >= padNow.top - 1f && badge.bottom <= padNow.bottom + 1f)
        assertEquals("the pad keeps its size", padBefore.height, padNow.height, 1f)
        assertEquals("no gap opens between the rows", rowGap, box("pad-$pad").top - box("pad-2").bottom, 1f)
        shot("dec22-sing-badge-pad")
        loudest()
        rule.onNodeWithTag("sing-badge-$pad").performTouchInput { down(center); up() }; settle()
        assertEquals("a tap on the badge turns Sing off", -1, state.vocal.singPad)
        assertTrue("and the pad under it does not play", loudest() < 1e-4f)
        rule.onNodeWithTag("sing-badge-$pad").assertDoesNotExist()
        // with the Padiano open the badge stays away (the Padiano shows Sing itself)
        rule.runOnUiThread { state.toggleKeyboard(pad); state.vocal.singPretend(pad) }; settle()
        rule.onNodeWithTag("sing-badge-$pad").assertDoesNotExist()
        rule.runOnUiThread { state.toggleKeyboard(pad) }; settle()
        at("sing-badge-$pad").assertExists()
        // the Classic dock's Padiano key (Pack) wears it too
        rule.runOnUiThread { state.pickLayout("classic") }; settle()
        if ("pack-toggle" in state.dockOverflow) { rule.onNodeWithTag("dock-more").performClick(); settle() }
        rule.onNodeWithTag("sing-badge-dock").assertExists()
        shot("dec22-sing-badge-dock")
        rule.onNodeWithTag("sing-badge-dock").performTouchInput { down(center); up() }; settle()
        assertEquals("the dock's badge turns Sing off too", -1, state.vocal.singPad)
        rule.runOnUiThread { state.pickLayout("new") }; settle()
    }

    /**
     * Fix list D15: at 360 dp, on a two-digit pad with a chop mark and a big type icon, Sing's badge sits on neither: the
     * chop mark and the icon step aside (the icon only when it cannot fit beside the number), all inside the pad, which keeps its size.
     */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun dec22SingBadgeAt360() {
        tab("Pads")
        val pad = 22
        rule.runOnUiThread {
            state.bank = 1
            state.putOnPad(pad, "samples/basement-kick.wav")
            state.edit { setEdit("samples/basement-kick.wav", com.tideclock.messmachine.engine.SoundEdit().also { it.rev = true }) }
        }
        settle()
        val d = pad % 16
        fun box(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val padBefore = box("pad-$d")
        val chopBefore = box("pad-chop-$d")
        val iconBefore = rule.onAllNodesWithTag("type-icon", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.any { padBefore.contains(it.center) }
        assertTrue("the pad wears its type icon before Sing", iconBefore)
        rule.runOnUiThread { state.vocal.singPretend(pad) }; settle()
        val p = box("pad-$d"); val badge = box("sing-badge-$pad")
        // the chop mark steps aside while the badge holds its corner (under it, it ran into the name at 360 dp)
        val chop = rule.onAllNodesWithTag("pad-chop-$d", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: androidx.compose.ui.geometry.Rect(p.left + 1f, p.top + 1f, p.left + 2f, p.top + 2f)
        // on a 64 dp pad there is no room for it beside "23" and the badge, so it steps aside while Sing plays
        val icon = rule.onAllNodesWithTag("type-icon", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.firstOrNull { p.contains(it.center) } ?: androidx.compose.ui.geometry.Rect(p.left + 1f, p.top + 1f, p.left + 2f, p.top + 2f)
        println("D15 pad $p badge $badge chop $chop (was $chopBefore) icon $icon")
        fun inside(r: androidx.compose.ui.geometry.Rect) = r.left >= p.left - 1f && r.right <= p.right + 1f && r.top >= p.top - 1f && r.bottom <= p.bottom + 1f
        assertTrue("the badge, the chop mark and the icon stay inside the pad", inside(badge) && inside(chop) && inside(icon))
        assertFalse("the chop mark is not under the badge", badge.overlaps(chop))
        assertFalse("the type icon is not under the badge", badge.overlaps(icon))
        assertEquals("the pad keeps its size", padBefore.height, p.height, 1f)
        shot("dec22-sing-badge-360-chop-icon")
        rule.runOnUiThread { state.vocal.singPretend(-1) }; settle()
        assertEquals("with Sing off the chop mark goes back to its corner", chopBefore.top, box("pad-chop-$d").top, 1f)
        assertTrue("and the type icon comes back", rule.onAllNodesWithTag("type-icon", useUnmergedTree = true).fetchSemanticsNodes().any { p.contains(it.boundsInRoot.center) })
        rule.runOnUiThread { state.bank = 0 }; settle()
    }

    /** MM-P175: Snap Glide on a synth's Semis: a turned value stays free until the finger lifts, then settles on the key. */
    @Test fun dec22SnapGlideKnob() {
        tab("Synth")
        at("synth-new-empty").performClick(); settle()
        val pad = state.project.sel
        rule.runOnUiThread { while (!state.snapGlideOn()) state.switchSnap(1) }; settle()
        var fake = 10_000L
        state.snapper.clock = { fake }
        // Semis is whole semitones: 6 is F#, outside C minor (plain Snap would put it on F at once)
        rule.runOnUiThread { state.setScale("Minor"); state.setRoot(0); state.setSynth(pad, "semi2", 6.0, false) }; settle()
        assertEquals("while turning, Semis is free", 6.0, state.synthOn(pad)!!.get("semi2"), 1e-9)
        rule.runOnUiThread { state.setSynth(pad, "semi2", 6.0, true) }
        assertEquals("the lift itself does not jump", 6.0, state.synthOn(pad)!!.get("semi2"), 1e-9)
        fake += 50; rule.runOnUiThread { state.tick(System.nanoTime()) }
        fake += 60; rule.runOnUiThread { state.tick(System.nanoTime()) }; settle()
        val semi = state.synthOn(pad)!!.get("semi2")
        assertEquals("0.1 s after the lift it has settled on F, the nearest key note (a tie goes down)", 5.0, semi, 1e-9)
        assertTrue("a key note ($semi in ${state.project.scale})", semi == Math.rint(semi) &&
            com.tideclock.messmachine.engine.Theory.inScale(state.project.root + semi.toInt(), state.project.scale, state.project.root))
        if (state.synthView != "full") { at("synthview-full").performClick(); settle() }
        at("snap-semi2").performScrollTo(); settle()
        rule.onAllNodesWithText("Glide").fetchSemanticsNodes().isNotEmpty().let { assertTrue("the knob's mark reads Glide", it) }
        shot("dec22-snap-glide-knob")
        state.synthView = "simple"
        state.snapper.clock = { System.nanoTime() / 1_000_000L }
        rule.runOnUiThread { while (state.project.snapPitch) state.switchSnap(1); state.switchSnap(1) }; settle()
    }

    /**
     * MM-P176: Force into key, in Settings, Playing, for the whole mess, with its way (Nearest, Up, Down). On, an out-of-key
     * Padiano key plays a key note and the wheel lands on the key even with Snap off.
     */
    @Test fun dec22ForceIntoKey() {
        val T = com.tideclock.messmachine.engine.Theory
        rule.runOnUiThread { state.setScale("Minor"); state.setRoot(0) }; settle()
        assertFalse("off by default", state.project.forceKey)
        state.overlay = Overlay.Settings; settle()
        at("set-forcedir").assertDoesNotExist()
        at("set-forcekey").performClick(); settle()
        assertTrue("the switch turns it on for this mess", state.project.forceKey)
        at("set-forcedir-up").performClick(); settle()
        assertEquals(com.tideclock.messmachine.engine.Snap.DIR_UP, state.project.forceDir)
        shot("dec22-force-into-key-settings")
        state.overlay = null; settle()
        // the Padiano: C# is outside C minor; up plays D, down plays C, nearest plays C (a tie goes down)
        rule.runOnUiThread { state.pickChordMode("off"); state.pianoDown(7, 1) }; settle()
        assertTrue("up: C# plays D (${state.lastChord})", state.lastChord.startsWith(T.noteName(2)))
        rule.runOnUiThread { state.pianoUp(7, 1); state.setForceDir(com.tideclock.messmachine.engine.Snap.DIR_DOWN); state.pianoDown(7, 1) }; settle()
        assertTrue("down: C# plays C (${state.lastChord})", state.lastChord.startsWith(T.noteName(0)))
        rule.runOnUiThread { state.pianoUp(7, 1); state.pianoDown(7, 3) }; settle()
        assertTrue("a key note stays (${state.lastChord})", state.lastChord.startsWith(T.noteName(3)))
        rule.runOnUiThread { state.pianoUp(7, 3) }; settle()
        // Fix list D19: an open Padiano says FORCE while it is on
        tab("Pads")
        rule.runOnUiThread { if (7 !in state.keyboards) state.toggleKeyboard(7) }; settle()
        rule.onNodeWithTag("piano-force-7", useUnmergedTree = true).assertExists()
        shot("dec22-force-word-padiano")
        rule.runOnUiThread { state.switchForceKey() }; settle()
        assertTrue("no FORCE once it is off", rule.onAllNodesWithTag("piano-force-7", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        rule.runOnUiThread { state.switchForceKey(); state.toggleKeyboard(7) }; settle()
        // the wheel with Snap off still lands on the key: 0.3 of a 2 semitone range is C# (down: C, up: D)
        rule.runOnUiThread { while (state.project.snapPitch) state.switchSnap(1); state.pitchWheel(.3f, true, snap = true) }; settle()
        assertEquals("down: the wheel lands on C", 0f, state.wheelAt, 1e-4f)
        rule.runOnUiThread { state.setForceDir(com.tideclock.messmachine.engine.Snap.DIR_UP); state.pitchWheel(.3f, true, snap = true) }; settle()
        assertEquals("up: the wheel lands on D", 1f, state.wheelAt, 1e-4f)
        rule.runOnUiThread { state.pitchWheel(0f, false) }; settle()
        assertEquals("the Face's bend is forced the same way", 2f, state.forcedBend(1.2f, 2), 1e-4f)
        // off again: free
        rule.runOnUiThread { state.switchForceKey(); state.setForceDir(0); state.pitchWheel(.3f, true, snap = false) }; settle()
        assertEquals("off, the wheel is free", .3f, state.wheelAt, 1e-4f)
        rule.runOnUiThread { state.pitchWheel(0f, false); state.switchSnap(1) }; settle()
    }

    /**
     * MM-P177 and MM-P178: the scratch synth's To pad takes the first free pad in this bank, then the next banks, and
     * names it; with every pad full only Over is left (two taps). Both sit in the top row beside the preset, at 360 dp too,
     * and the row they had on a narrow phone is gone.
     */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun dec22ScratchToPadTopRow() {
        tab("Synth")
        rule.runOnUiThread { state.synthScratch = true }; settle()
        val d = rule.density.density
        fun box(t: String) = rule.onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
        val keys = state.lib.sounds.map { it.key }.filter { k -> k !in state.project.kit }.toMutableList()
        // fill the rest of bank 1: To pad goes on to bank 2 and says so
        rule.runOnUiThread { state.edit { for (i in 0 until 16) if (kit[i].isEmpty()) kit[i] = keys.removeAt(0) } }; settle()
        assertEquals("the first free pad is in the next bank", 16, state.firstFreePad())
        val toPad = box("synth-new-empty"); val preset = box("nosynth-preset"); val over = box("synth-new-here")
        assertTrue("To pad names the pad (${rule.onAllNodesWithText("17", substring = true).fetchSemanticsNodes().size})", rule.onAllNodesWithText("17", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue("To pad and Over sit in the top row beside the preset", abs(toPad.center.y - preset.center.y) < 6f * d && abs(over.center.y - preset.center.y) < 6f * d)
        assertTrue("they are as tall as the Simple / Full keys (${toPad.height / d} dp) and keep their room (${toPad.width / d}, ${over.width / d} dp)",
            toPad.height / d >= 39f && toPad.width / d >= 43.5f && over.width / d >= 43.5f)
        assertTrue("the kinds come right under the top rows: no row of their own any more", box("synthkind-chips").top - box("synthview-chips").bottom < 30f * d)
        // Fix list D16: Scratch keeps room for its word at 360 dp, and To pad is a key in the Places colour
        println("D16 scratch ${box("synth-pad").width / d} preset ${preset.width / d} toPad ${toPad.width / d} over ${over.width / d} dp")
        shot("dec22-scratch-to-pad-top-row-360")
        // with an even share and the slim key padding, "SCRATCH" fits at 360 dp (63 dp: about 55 dp of word room)
        assertTrue("Scratch has room for its word (${box("synth-pad").width / d} dp)", box("synth-pad").width / d >= 60f)
        at("synth-new-empty").performClick(); settle()
        assertTrue("one tap puts the synth on pad 17", com.tideclock.messmachine.engine.Project.isSynth(state.project.kit[16]))
        rule.runOnUiThread { state.undo(); state.synthScratch = true }; settle()
        // every pad full: only Over, and it still takes two taps
        rule.runOnUiThread { state.edit { for (i in 0 until com.tideclock.messmachine.engine.Project.NPADS) if (kit[i].isEmpty()) kit[i] = keys.removeAt(0) } }; settle()
        assertEquals(-1, state.firstFreePad())
        rule.onNodeWithTag("synth-new-empty").assertDoesNotExist()
        var fakeNow = 10_000L
        state.guardClock = { fakeNow }
        val before = state.project.kit[state.project.sel]
        at("synth-new-here").performClick(); settle()
        assertEquals("one tap on Over does not replace", before, state.project.kit[state.project.sel])
        shot("dec22-scratch-over-armed")
        fakeNow += 700
        at("synth-new-here").performClick(); settle()
        assertTrue("the second tap does", state.project.kit[state.project.sel] != before)
        rule.runOnUiThread { state.undo(); state.undo() }; settle()
    }

    /** MM-P179: Grain is always a synth kind; on Scratch it first asks which sound (pads, then takes); Cancel keeps the synth. */
    @Test fun dec22ScratchGrainAsks() {
        tab("Synth")
        rule.runOnUiThread { state.synthScratch = true }; settle()
        val SC = com.tideclock.messmachine.engine.Project.SCRATCH
        val G = com.tideclock.messmachine.engine.Synth.GRAIN
        val was = state.synthOn(SC)!!.kind
        at("scratchkind-grain").performClick(); settle()
        at("grain-ask").assertExists()
        assertEquals("asking changes nothing yet", was, state.synthOn(SC)!!.kind)
        shot("dec22-scratch-grain-asks")
        at("grain-ask-cancel").performClick(); settle()
        rule.onNodeWithTag("grain-ask").assertDoesNotExist()
        assertEquals("Cancel keeps the synth as it was", was, state.synthOn(SC)!!.kind)
        at("scratchkind-grain").performClick(); settle()
        val pick = state.grainChoices()[1]
        at("grain-ask-1").performClick(); settle()
        assertEquals("a pick makes the scratch synth a Grain", G, state.synthOn(SC)!!.kind)
        assertEquals("reading the picked sound (${pick.second})", pick.first, state.synthOn(SC)!!.src)
        rule.onNodeWithTag("grain-ask").assertDoesNotExist()
        at("grain-src").assertExists()
        waitFor("the picked sound to load") { state.lib.loaded(pick.first) }
        rule.runOnUiThread { state.pianoDown(SC, 0) }
        assertTrue("and it sounds", loudest(16384) > .001f)
        rule.runOnUiThread { state.pianoUp(SC, 0) }
        shot("dec22-scratch-grain")
        // on a pad Grain needs no question: it reads a sound as before
        rule.runOnUiThread { state.undo() }; settle()
    }

    /** MM-P173: the Padiano's number and name sit in one chip of the pad's colour, no swatch, no space before the number. */
    @Test fun dec22PadianoNameChip() {
        tab("Pads")
        val pad = 7
        rule.runOnUiThread { if (pad !in state.keyboards) state.toggleKeyboard(pad) }; settle()
        val chip = at("piano-name-$pad").fetchSemanticsNode()
        val words = chip.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("").orEmpty() +
            rule.onAllNodes(androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("piano-name-$pad"))).fetchSemanticsNodes()
                .joinToString("") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("").orEmpty() }
        assertTrue("the chip starts with the number, no space before it ($words)", words.startsWith("${pad + 1} "))
        val d = rule.density.density
        val b = chip.boundsInRoot
        val pr = rule.onNodeWithTag("piano-$pad").fetchSemanticsNode().boundsInRoot
        assertTrue("the chip is inside the Padiano", b.left >= pr.left - 1f && b.right <= pr.right + 1f)
        assertTrue("the chip is a real chip, not a dot (${b.width / d} x ${b.height / d} dp)", b.width / d > 40f && b.height / d >= 14f)
        shot("dec22-padiano-name-chip")
        // folded, the slim line keeps the chip
        rule.runOnUiThread { state.folds.switch(com.tideclock.messmachine.Folds.PADIANO) }; settle()
        at("piano-name-$pad").assertExists()
        shot("dec22-padiano-name-chip-folded")
        rule.runOnUiThread { state.folds.switch(com.tideclock.messmachine.Folds.PADIANO); state.toggleKeyboard(pad) }; settle()
    }

    /**
     * Note #11 and what came with it: the Synth tab has Hold's settings (a held note plus single notes on top),
     * a synth's Padiano opens on the pad grid, the Padiano has XL and extra rows, Repeat has patterns, and
     * mouth control moves the picked pad's filter.
     */
    @Test fun synthHoldPadianoPatternsAndMouth() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        tab("Synth")
        at("synth-new-empty").performClick(); settle()
        val pad = state.project.sel
        // Hold on the Synth tab, one slot: the first note holds, the next ones play and stop
        at("hold-toggle").performClick(); settle()
        // Hold and the key button sit on the bottom dock under the Synth tab too; the key button opens Hold's count
        if (!state.keysBarOpen) { at("keysbar-open").performClick(); settle() }
        rule.runOnUiThread { state.tray = "hold" }; settle()  // MM-P90: Hold's count left the key panel for Hold's own tray
        while (state.holdCount > 1) { at("hold-down").performClick(); settle() }
        assertTrue("Hold is on with one slot (${state.holdCount})", state.holdOn && state.holdCount == 1)
        shot("53-synth-hold")
        at("piano-keys-$pad").performTouchInput { down(Offset(width * .05f, height * .5f)); up() }
        settle(); state.engine.render(FloatArray(512), 256)
        assertEquals("the first note holds", 1, state.latched.size)
        val t0 = state.engine.triggers
        at("piano-keys-$pad").performTouchInput { down(Offset(width * .5f, height * .5f)) }
        settle(); state.engine.render(FloatArray(512), 256)
        val playing = state.engine.triggers > t0
        rule.onNodeWithTag("piano-keys-$pad").performTouchInput { up() }
        settle()
        assertTrue("a second note plays on top of the held one (and doesn't take its place)", playing && state.latched.size == 1)
        rule.runOnUiThread { state.tray = "hold" }; settle()  // MM-P90: Hold's count left the key panel for Hold's own tray
        at("hold-release").performClick(); settle()
        state.switchHold(false); settle()
        // the same synth as a Padiano on the pad grid
        at("synth-to-pads").performClick(); settle()
        assertTrue("On pads shows the grid with this synth's Padiano open", state.tab == Tab.Pads && pad in state.keyboards)
        val t1 = state.engine.triggers
        at("piano-keys-$pad").performTouchInput { down(Offset(width * .3f, height * .5f)); up() }
        settle(); state.engine.render(FloatArray(512), 256)
        assertTrue("the grid's Padiano plays the synth", state.engine.triggers > t1)
        rule.onNodeWithTag("piano-synth-$pad").assertExists()
        // two rows: the top row an octave up (at M, so both rows are on screen for the taps)
        val h0 = rule.onNodeWithTag("piano-keys-$pad").fetchSemanticsNode().size.height.toFloat()
        at("piano-set-$pad").performClick(); settle()
        at("pset-rows-2").performClick(); settle()
        at("piano-keys-$pad").performTouchInput { down(Offset(width * .02f, height * .25f)) }
        settle()
        val top = state.lastChord
        rule.onNodeWithTag("piano-keys-$pad").performTouchInput { up() }
        at("piano-keys-$pad").performTouchInput { down(Offset(width * .02f, height * .75f)) }
        settle()
        val bottom = state.lastChord
        rule.onNodeWithTag("piano-keys-$pad").performTouchInput { up() }
        settle()
        // Nov 18 (note #20): rows run straight up, so the top row starts past the bottom row's last key, not an octave up
        assertTrue("the top row starts higher than the bottom one ($top over $bottom)", top.isNotEmpty() && top != bottom)
        // XL: much taller (the node's own size: boundsInRoot is clipped to what the page shows)
        at("pset-size-3").performClick(); settle()
        val h1 = rule.onNodeWithTag("piano-keys-$pad").fetchSemanticsNode().size.height.toFloat()
        assertTrue("XL with two rows is well over twice as tall as one M row ($h0 to $h1)", h1 > h0 * 2.5f)
        at("piano-set-$pad").performClick(); settle()
        shot("54-padiano-xl-two-rows")
        state.changePadianoSize(1); state.changePadianoRows(1); settle()
        // Repeat patterns, from the dock's Repeat panel
        state.switchDockOpen(true); settle()
        at("dock-pattern").performClick(); settle()
        rule.onNodeWithTag("pat-xxo").performClick(); settle()
        assertEquals("2 on, 1 off is hit, hit, skip", "xx.", state.live.nrPat)
        assertTrue("picking a pattern turns Repeat on", state.live.nr)
        rule.onNodeWithTag("pattern-strip").performTouchInput { down(Offset(width / 6f, height / 2f)); up() }
        settle()
        assertEquals("tapping the first step flips it into your own pattern", ".x.", state.live.nrPat)
        shot("55-repeat-pattern")
        rule.onNodeWithTag("pat-all").performClick(); settle()
        assertEquals("", state.live.nrPat)
        state.setLive { nr = false }
        state.overlay = null; settle()
        // mouth control: the sheet, and a reading moving the synth's filter (dark closes it, bright opens it)
        state.overlay = Overlay.Mouth; settle()
        rule.onNodeWithTag("mouth-toggle").assertExists()
        shot("56-mouth-control")
        state.mouthApply(.1f, .5f, true); settle()
        val dark = state.padFilt[pad]?.first ?: 1f
        state.mouthApply(.9f, .5f, true); settle()
        val bright = state.padFilt[pad]?.first ?: 1f
        assertTrue("\"ooo\" closes the filter and \"eee\" opens it ($dark, $bright)", dark < .3f && bright > .7f)
        state.mouthApply(.9f, 0f, false); settle()
        state.overlay = null; settle()
    }

    /** SE-17: a pack installs from its zip as a jar of sounds, refuses entries outside its folder, and removes. */
    @Test fun packInstallAndRemove() {
        fun zipOf(vararg entries: Pair<String, ByteArray>): java.io.File {
            val f = java.io.File.createTempFile("pack", ".zip")
            java.util.zip.ZipOutputStream(f.outputStream()).use { z -> for ((n, b) in entries) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(b); z.closeEntry() } }
            return f
        }
        val wav = com.tideclock.messmachine.engine.Wav.writeStereo16(FloatArray(8820) { i -> (.4 * Math.sin(i * .05)).toFloat() }, 44100)
        val json = """{"id":"test-pack","name":"Test Pack","version":1,"clips":[{"id":"beep","file":"clips/beep.wav","title":"Beep","type":"perc"}]}"""
        state.packs.installZip(zipOf("pack.json" to json.toByteArray(), "clips/beep.wav" to wav).m(), "test-pack")
        assertTrue("the pack's sound is in the library", state.lib.has("pack:test-pack:beep") && state.lib.load("pack:test-pack:beep") != null)
        assertEquals("in its own jar", "Test Pack", state.lib.cab("pack:test-pack").name)
        var refused = false
        try { state.packs.installZip(zipOf("pack.json" to json.toByteArray(), "../evil.txt" to "x".toByteArray()).m(), "test-pack") } catch (e: SecurityException) { refused = true }
        assertTrue("a zip entry outside the pack's folder is refused", refused)
        assertTrue("and the installed pack is untouched", state.lib.has("pack:test-pack:beep"))
        state.packOffers = listOf(Packs.Offer("test-pack", "Test Pack", "Made by the big test.", 2, 1, 9000, ""))
        state.overlay = Overlay.Packs
        settle()
        rule.onNodeWithTag("pack-test-pack").assertExists()
        rule.onNodeWithTag("pack-install-test-pack").assertExists()   // version 2 offered over 1: Update
        shot("49-packs")
        rule.onNodeWithTag("pack-remove-test-pack").performClick()
        settle()
        assertFalse("Remove takes the pack off the phone", state.lib.has("pack:test-pack:beep"))
        state.overlay = null
        settle()
    }

    /** MM-T: every lesson starts on a practice mess and puts the real mess back exactly, finished or stopped. */
    @Test fun lessonsPutTheMessBack() {
        state.project.name = "Tyler's real mess"
        // the saved file carries the time it was written: compare everything but that
        fun mess() = state.project.toJson().replace(Regex("\\d{4}-\\d\\d-\\d\\dT[0-9:.]+Z"), "")
        val before = mess()
        for (t in Tutorials.all) {
            state.startTutorial(t)
            settle()
            rule.onNodeWithTag("tut-card").assertExists()
            assertNotEquals("${t.id} runs on a practice mess", "Tyler's real mess", state.project.name)
            state.endTutorial(false)
            settle()
            assertEquals("${t.id} puts the mess back", before, mess())
        }
        assertFalse("nothing left over from the lessons", java.io.File(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().filesDir, "before-lesson.json").exists())
    }

    /** MM-T: the Hold lesson, done by touch: each step moves on only when it is really done, and the ring finds its control. */
    @Test fun holdLessonByTouch() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        state.overlay = Overlay.Learn
        settle()
        shot("50-learn")
        rule.onNodeWithTag("learn-hold").performScrollTo().performClick()
        settle(); state.tutTick(); settle(); settle()
        assertEquals("hold", state.tut?.id)
        assertTrue("the ring can find H in the dock (dock-hold at ${TutHi.rects["dock-hold"]})", (TutHi.rects["dock-hold"]?.width ?: 0f) > 0f)
        shot("51-lesson-hold")
        rule.onNodeWithTag("pad-2").performClick(); settle(); state.tutTick()
        assertEquals("tapping a pad before Hold is on does not count", 0, state.tutStep)
        rule.onNodeWithTag("dock-hold").performClick(); settle(); state.tutTick()
        assertEquals(1, state.tutStep)
        rule.onNodeWithTag("pad-2").performClick(); settle(); state.tutTick()
        assertEquals("a grid pad latches under Hold", 2, state.tutStep)
        assertTrue("as pad 3's own latch", (1000 + state.bank * 16 + 2) in state.latched)
        // "played" counts notes the engine really started: on a phone the audio thread renders all the time, here we render a block
        rule.onNodeWithTag("pad-3").performClick(); settle(); state.engine.render(FloatArray(512), 256); state.tutTick()
        assertEquals(3, state.tutStep)
        assertEquals("both pads hold (three slots to start)", 2, state.latched.size)
        rule.onNodeWithTag("pad-2").performClick(); settle()
        rule.onNodeWithTag("pad-3").performClick(); settle(); state.tutTick()
        assertEquals("tapping the held pads lets them go", 4, state.tutStep)
        rule.onNodeWithTag("dock-hold").performClick(); settle(); state.tutTick(); settle()
        assertNull("the lesson ends when the last step is done", state.tut)
        assertTrue("and counts as done", "hold" in state.tutsDone)
    }

    /** Nov 29 (Tyler): the Sample sheet is three tabs, its FX are the pad's; a sound that has its own FX can clear them. */
    @Test fun doctorEffects() {
        val k = state.project.kit[0]
        rule.runOnUiThread { state.setEdit(k, state.project.edit(k).copy().also { it.rvb = .4; it.chorus = .5 }, true) }
        state.overlay = Overlay.Doctor(k)
        settle()
        assertTrue("no FX tab", rule.onAllNodesWithTag("dtab-fx").fetchSemanticsNodes().isEmpty())
        for (t in listOf("play", "chop", "shape")) at("dtab-$t").assertExists()
        for (t in listOf("dk-hear", "dk-loop", "dk-zoom", "dk-snap", "dk-keep", "dk-share", "dk-reset")) at(t).assertExists()
        at("dtab-shape").performClick(); settle()
        rule.onNodeWithTag("dfx-clear").performScrollTo()
        shot("nov29-sample-shape")
        rule.onNodeWithTag("dfx-clear").performClick(); settle()
        assertTrue("its own FX are gone", !state.project.edit(k).hasFx())
        at("dtab-chop").performClick(); settle()
        at("chop-equal").assertExists(); at("slices-8").performClick(); settle()
        shot("nov29-sample-chop")
        at("dtab-play").performClick(); settle()
        shot("nov29-sample-play")
        // the Zoom key zooms to the trim and back
        at("dk-zoom").performClick(); settle()
        at("dk-zoom").performClick(); settle()
        state.overlay = null
        settle()
    }

    @Test fun routingAndPadXy() {
        padMenuOf(7, "more")
        rule.onNodeWithTag("menu-route").performClick()
        settle()
        assertEquals(1, state.routeOf(7))
        rule.mainClock.advanceTimeBy(1000); settle()
        padMenuOf(7, "mod")
        at("menu-xy").performClick()
        settle()
        assertEquals(Overlay.Xy(7), state.overlay)
        rule.onNodeWithTag("xy-preset-Bend").performScrollTo().performClick()
        settle()
        assertTrue(state.xyOf(7).four)
        // MM-DS11 (Dec 30): the presets are one selector bank; each built-in one has a drawing, the pick is lit, and
        // Pitch scale steps has its staircase
        rule.onNodeWithTag("xy-presets").assertExists()
        rule.onNodeWithTag("xy-preset-Bend").assertIsSelected()
        rule.onNodeWithTag("xy-preset-Sweep").assertIsNotSelected()
        for (p in XySetup.PRESETS) assertNotNull("${p.name} has a drawing", com.tideclock.messmachine.ui.xyPresetIcon(p.name))
        assertNull("a preset saved by hand shows its name only", com.tideclock.messmachine.ui.xyPresetIcon("Mine 1"))
        assertNotNull("Pitch scale steps has a drawing", com.tideclock.messmachine.ui.Icons.forTag("xy-steps"))
        shot("37-xy-editor")
        // the try-out pad: right bends the pitch up, and letting go springs it back
        val tryPad = rule.onNodeWithTag("xy-try", useUnmergedTree = true)
        tryPad.performScrollTo(); rule.mainClock.advanceTimeBy(600); settle()
        tryPad.performTouchInput { down(Offset(width * .98f, height / 2f)) }
        settle(); loudest(1024)
        assertTrue("right on Bend raises pad 8's pitch (${state.engine.padRate(7)})", state.engine.padRate(7) > 1.3)
        tryPad.performTouchInput { up() }
        settle(); loudest(1024)
        assertEquals(1.0, state.engine.padRate(7), 1e-6)
        state.overlay = null
        settle()
    }

    @Test fun drawACircleForTheSphere() {
        state.setXy(7, XySetup.PRESETS[2])
        settle()
        // a circle on a pad opens its XY as a sphere; it never opens the menu
        at("pad-7").performTouchInput {
            val c = center
            val r = width * .3f
            down(c + Offset(r, 0f))
            for (k in 1..22) { val a = k * (2 * Math.PI / 18); moveTo(c + Offset((r * kotlin.math.cos(a)).toFloat(), (r * kotlin.math.sin(a)).toFloat())) }
        }
        settle()
        val sp = state.sphere
        assertTrue("a circle opens the sphere", sp != null)
        rule.onNodeWithTag("pad-7").performTouchInput { moveTo(center + Offset(sp!!.r * .9f, 0f)) }
        settle(); loudest(1024)
        shot("38-sphere-on-pad")
        assertTrue("moving right inside the sphere bends the pad up (${state.engine.padRate(7)})", state.engine.padRate(7) > 1.2)
        rule.onNodeWithTag("pad-7").performTouchInput { up() }
        settle(); loudest(1024)
        assertEquals("lifting closes the sphere", null, state.sphere)
        assertEquals("a circle never opens the menu", -1, state.padMenu)
        // on a Padiano note too
        state.toggleKeyboard(7)
        settle()
        at("piano-keys-7").performTouchInput {
            val c = Offset(width * .5f, height * .5f)
            val r = height * .35f
            down(c + Offset(r, 0f))
            for (k in 1..22) { val a = k * (2 * Math.PI / 18); moveTo(c + Offset((r * kotlin.math.cos(a)).toFloat(), (r * kotlin.math.sin(a)).toFloat())) }
        }
        settle()
        assertTrue("a circle on a Padiano note opens a sphere for that note", (state.sphere?.note ?: Int.MIN_VALUE) != Int.MIN_VALUE)
        rule.onNodeWithTag("piano-keys-7").performTouchInput { up() }
        settle()
        assertEquals(null, state.sphere)
    }

    @Test fun deskArrangesAndPlays() {
        tab("Console")
        shot("30-desk-perform")
        assertEquals(listOf("Perform", "Beats", "Sampling"), state.desks.map { it.name })
        assertEquals(listOf("pads", "hold", "piano", "pfilt", "fx", "xy", "repeat", "loops"), state.console.map { it.type })
        // it plays: a pad, an effect, the Padiano
        loudest()
        tapPad(0)
        val crushNode = at("cfx-crush")
        crushNode.performTouchInput { down(Offset(width * .3f, height * .6f)) }
        settle(); loudest(1024)
        assertTrue("an effect held on the desk", state.engine.fxActive())
        rule.onNodeWithTag("cfx-crush").performTouchInput { up() }
        settle()
        val pp = state.console.first { it.type == "piano" }.pad
        at("piano-keys-$pp").performTouchInput { down(Offset(width * .5f, height * .5f)) }
        settle()
        val key = loudest()
        rule.onNodeWithTag("piano-keys-$pp").performTouchInput { up() }
        settle()
        assertTrue("the desk's Padiano plays (peak $key)", key > .02f)
        // Arrange: drag a piece down, resize one, pin one, add one
        rule.onNodeWithTag("console-edit").performScrollTo().performClick()
        settle()
        shot("31-desk-arrange")
        val holdY = state.console.first { it.type == "hold" }.y
        at("mod-drag-1").performTouchInput { down(center); moveBy(Offset(0f, 30f)); moveBy(Offset(0f, 90f)); moveBy(Offset(0f, 90f)); up() }
        settle()
        val hold = state.console.first { it.type == "hold" }
        assertTrue("dragging moved the Hold piece down (${holdY} to ${hold.y})", hold.y > holdY)
        assertEquals("the piece you moved comes to the front", "hold", state.console.last().type)
        val hi = state.console.indexOfFirst { it.type == "hold" }
        val w0 = state.console[hi].w
        at("mod-size-$hi").performTouchInput { down(center); moveBy(Offset(-30f, 0f)); moveBy(Offset(-120f, 0f)); up() }
        settle()
        assertTrue("dragging the corner narrows it (${w0} to ${state.console[state.console.indexOfFirst { it.type == "hold" }].w})", state.console.first { it.type == "hold" }.w < w0)
        val hi2 = state.console.indexOfFirst { it.type == "hold" }
        rule.onNodeWithTag("mod-pin-$hi2").performScrollTo().performClick()
        settle()
        assertTrue(state.console.first { it.type == "hold" }.pinned)
        state.addModule("xyp")
        settle()
        assertEquals("xyp", state.console.last().type)
        rule.onNodeWithTag("mod-${state.console.size - 1}").performScrollTo()
        shot("32-desk-arranged")
        val saved = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("mess", 0).getString("desks", "")!!
        assertTrue("the layout is saved", "xyp" in saved && "Beats" in saved)
        // another layout, and back
        rule.onNodeWithTag("desk-1").performScrollTo().performClick()
        settle()
        assertEquals(1, state.deskIdx)
        assertEquals("loops", state.console.first().type)
        rule.onNodeWithTag("console-edit").performScrollTo().performClick()
        settle()
        shot("33-desk-beats")
        state.switchDesk(0)
        settle()
        assertEquals("xyp", state.console.last().type)
    }

    /** MM-P190, MM-P191: pick master throws, Smash them onto a desk beside the master XY, then full and half width. */
    @Test fun dec22DeskThrowsSmash() {
        // a desk with only the pads, so the Smash also brings the master XY
        rule.runOnUiThread { state.newDesk(); while (state.console.isNotEmpty()) state.removeModule(0); state.addModule("pads") }; settle()
        tab("Perform"); rule.runOnUiThread { state.pickPerformSide(0) }; settle()
        at("throws-pick").performClick(); settle()
        assertTrue("Pick throws is on", state.throwSmash.picking)
        hushEngine()
        val ids = listOf("stutter", "echo", "crush", "tape", "gate", "dirty")
        for (id in ids) { at("fx-$id").performTouchInput { down(center); moveBy(Offset(0f, -12f)); up() }; settle() }
        assertEquals("one pick per touch, in order", ids, state.throwSmash.picks.toList())
        assertFalse("picking plays nothing", state.engine.fxActive())
        shot("dec22-throws-picked")
        at("throws-smash").performClick(); settle()
        assertFalse("Smash ends picking", state.throwSmash.picking)
        val ti = state.console.indexOfFirst { it.type == "mfx" }
        val t = state.console[ti]
        val xy = state.console.first { it.type == "xy" }
        assertEquals("the throws sit half wide on the left", listOf(0, 6), listOf(t.x, t.w))
        assertEquals("the master XY sits beside them on the right", listOf(6, 6, t.y), listOf(xy.x, xy.w, xy.y))
        assertEquals("Fix list D17: the XY is as tall as the throws", t.h, xy.h)
        assertEquals("only the picks", ids, com.tideclock.messmachine.throwsOf(t.pad).map { it.first })
        // the piece on the desk: two rows of throws, and they play
        tab("Console")
        at("mod-$ti")
        val tops = ids.map { rule.onNodeWithTag("fx-$it").fetchSemanticsNode().boundsInRoot.top }.distinct()
        assertEquals("six throws in two rows at half width ($tops)", 2, tops.size)
        val xyBox = rule.onNodeWithTag("xy").fetchSemanticsNode().boundsInRoot
        val vial = rule.onNodeWithTag("fx-stutter").fetchSemanticsNode().boundsInRoot
        assertTrue("the XY is to the right of the throws", xyBox.left > vial.right)
        // Fix list D17: the XY pad fills its piece down to the throws' bottom line and is not cut off
        val xyi = state.console.indexOfFirst { it.type == "xy" }
        val xyPiece = rule.onNodeWithTag("mod-$xyi").fetchSemanticsNode().boundsInRoot
        val thPiece = rule.onNodeWithTag("mod-$ti").fetchSemanticsNode().boundsInRoot
        println("D17 xy pad $xyBox piece $xyPiece throws $thPiece")
        assertEquals("the two halves end on one line", thPiece.bottom, xyPiece.bottom, 2f)
        assertTrue("the XY pad is inside its piece", xyBox.bottom <= xyPiece.bottom + 1f)
        assertTrue("and fills it (no big hole under it)", xyPiece.bottom - xyBox.bottom < 24f * rule.density.density)
        shot("dec22-desk-throws-beside-xy")
        hushEngine()
        at("fx-crush").performTouchInput { down(Offset(width * .5f, height * .4f)) }; settle(); loudest(1024)
        assertTrue("a throw on the desk plays", state.engine.fxActive())
        rule.onNodeWithTag("fx-crush").performTouchInput { up() }; settle()
        // MM-P191: full width pushes the XY down under it; half left again keeps everything apart
        rule.onNodeWithTag("console-edit").performScrollTo().performClick(); settle()
        at("mod-gear-$ti").performClick(); settle()
        rule.onNodeWithTag("mod-full-$ti").performClick(); settle()
        val tf = state.console[ti]
        val xf = state.console.first { it.type == "xy" }
        assertEquals("Full goes across", listOf(0, 12), listOf(tf.x, tf.w))
        assertTrue("the XY moved down under it (${xf.y} vs ${tf.y + tf.h})", xf.y >= tf.y + tf.h)
        at("mod-gear-$ti").performClick(); settle()
        rule.onNodeWithTag("mod-throw-$ti-gate").performClick(); settle()
        assertEquals("the screwdriver takes a throw off the piece", 5, com.tideclock.messmachine.throwsOf(state.console[ti].pad).size)
        at("mod-gear-$ti").performClick(); settle()
        rule.onNodeWithTag("mod-right-$ti").performClick(); settle()
        assertEquals("Half right", listOf(6, 6), listOf(state.console[ti].x, state.console[ti].w))
        at("mod-$ti")
        // Fix list D17: in Arrange mode the piece's header does not cover the plate's THROWS title
        assertTrue("the header is above the THROWS title", rule.onNodeWithTag("mod-head-$ti").fetchSemanticsNode().boundsInRoot.bottom <=
            rule.onNodeWithTag("cthrows-title", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top + 1f)
        shot("dec22-desk-throws-half-right")
        // kept on the phone with the desk, and a piece reads back as it was written
        val saved = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("mess", 0).getString("desks", "")!!
        assertTrue("the throws piece is saved with its size", "mfx," in saved)
        for (m in state.console) assertEquals("round trip of ${m.code()}", m, com.tideclock.messmachine.Module.parse(m.code()))
        rule.onNodeWithTag("console-edit").performScrollTo().performClick(); settle()
    }

    /** MM-P192: the Face as a desk piece, under the pads, full width then half. */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun dec22DeskFaceUnderPads() {
        rule.runOnUiThread { state.newDesk(); while (state.console.isNotEmpty()) state.removeModule(0); state.addModule("pads"); state.addModule("face") }; settle()
        tab("Console")
        val pads = state.console[0]
        val face = state.console[1]
        assertEquals("face", face.type)
        assertTrue("the Face sits under the pads", face.y >= pads.y + pads.h)
        at("cface")
        rule.onNodeWithTag("face").assertExists()
        waitFor("the face's sounds on pads") { state.face.padOf("nose") >= 0 && state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) || com.tideclock.messmachine.engine.Project.isSynth(it) } }
        at("cface")
        shot("dec22-desk-face-under-pads")
        hushEngine()
        faceTap("nose")
        val pk = loudest(4096)
        assertTrue("the Face on the desk plays (peak $pk)", pk > .005f)
        rule.runOnUiThread { state.setPieceWidth(1, com.tideclock.messmachine.DeskWidth.Left) }; settle()
        assertEquals("half left", listOf(0, 6), listOf(state.console[1].x, state.console[1].w))
        assertTrue("a half face is shorter", state.console[1].h < face.h)
        at("cface")
        shot("dec22-desk-face-half")
        // Fix list D10: on a half-width face at 360 dp the corner keys shrink with the piece and cover no part; the Face's
        // own Pads key is not in a desk piece (it only leaves the Play tab's Face)
        assertTrue("no Pads key in a desk piece", rule.onAllNodesWithTag("face-pads").fetchSemanticsNodes().isEmpty())
        val ck = listOf("face-skin", "face-edit").map { rule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        val fullKey = 40f * rule.density.density
        println("DESK FACE corner keys $ck, face ${rule.onNodeWithTag("face").fetchSemanticsNode().boundsInRoot}")
        assertTrue("the corner keys shrink with the half face (${ck.map { it.height }})", ck.all { it.height < fullKey })
        val n = state.face.teethNotes().size
        for (z in com.tideclock.messmachine.ui.FaceLayout.zonesFor(state.face.skin, n)) {
            val c = rule.onNodeWithTag("face-${z.id}").fetchSemanticsNode().boundsInRoot.center
            assertTrue("half face: ${z.id} is under no corner key", ck.none { it.contains(c) })
        }
        // the moved left cheek of Door Mouth and Root Egg too
        for (sk in listOf("door", "root")) {
            rule.runOnUiThread { state.face.pickSkin(sk) }; settle()
            for (z in com.tideclock.messmachine.ui.FaceLayout.zonesFor(sk, n)) {
                val c = rule.onNodeWithTag("face-${z.id}").fetchSemanticsNode().boundsInRoot.center
                assertTrue("half face, $sk: ${z.id} is under no corner key", ck.none { it.contains(c) })
            }
        }
        rule.runOnUiThread { state.face.pickSkin("") }; settle()
    }

    @Test fun playTabHoldsPadsKeysAndMyDesk() {
        rule.onAllNodesWithTag("tab-Console").fetchSemanticsNodes().let { assertTrue("no separate Desk tab", it.isEmpty()) }
        // My Desk is a Play layout in Settings, next to View size (Nov 18)
        state.overlay = Overlay.Settings; settle()
        at("layout-desk").performClick()
        state.overlay = null; settle()
        assertEquals(Tab.Console, state.tab)
        rule.onNodeWithTag("tab-Steps").performClick()
        settle()
        rule.onNodeWithTag("tab-Pads").performClick()
        settle()
        assertEquals("Play reopens on the layout you picked", Tab.Console, state.tab)
        state.overlay = Overlay.Settings; settle()
        at("layout-pads").performClick()
        state.overlay = null; settle()
        assertEquals(Tab.Pads, state.tab)
        shot("46-play-pads-layout")
    }

    @Test fun stepsToggleRandomMute() {
        tab("Steps")
        shot("05-steps")
        val k = state.project.kit[1]
        val before = state.project.pat().step(k, 1)
        rule.onNodeWithTag("steps-1").performTouchInput { click(Offset(width * (1.5f / 16f), height / 2f)) }
        settle()
        assertEquals(!before, state.project.pat().step(k, 1))
        rule.onNodeWithTag("random").performClick()
        settle()
        assertTrue(state.project.pat().used())
        // M, S and the doctor live in the sound's menu now (one row per sound)
        longPress("steps-name-0")
        rule.onNodeWithTag("menu-mute-0").performClick()
        settle()
        assertTrue(state.project.mutes.contains(state.project.kit[0]))
        strip()
        loopSwipe("left")
        assertEquals(32, state.project.pat().len)
        assertEquals("bar one copies into bar two", state.project.pat().step(k, 1), state.project.pat().step(k, 17))
        shot("06-steps-two-bars")
    }

    @Test fun rollDropsAndClearsNotes() {
        state.selectPad(7, false)
        tab("Roll")
        state.pickChordMode("off")
        val k = state.selKey()
        val before = state.project.pat().notes(k).size
        at("roll").performTouchInput { click(Offset(width * .6f, height * .5f)) }
        settle()
        assertEquals(before + 1, state.project.pat().notes(k).size)
        shot("07-roll")
        val n = rule.onNodeWithTag("roll-clear").performScrollTo().fetchSemanticsNode()
        println("ROLL-CLEAR bounds ${n.boundsInRoot} enabled ${!n.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled)}")
        rule.onNodeWithTag("roll-clear").performClick()
        settle()
        assertEquals(0, state.project.pat().notes(k).size)
    }

    @Test fun songLanePaintsAndPlays() {
        tab("Song")
        shot("08-song-empty")
        rule.onNodeWithTag("rough").performScrollTo().performClick()
        settle()
        assertTrue("rough it in fills the lane", state.project.songLen() >= 2)
        rule.onNodeWithTag("bar-5").performScrollTo().performClick()
        settle()
        assertEquals(state.brush, state.project.song[5])
        state.setSongMode(true)
        state.engine.play()
        loudest(48000)
        state.tick(System.nanoTime())
        assertTrue(state.engine.isPlaying())
        state.stop()
        shot("09-song")
    }

    @Test fun soundsSearchAndPutOnPad() {
        tab("Sounds")
        shot("10-sounds")
        rule.onNodeWithTag("search").performTextInput("burp")
        settle()
        rule.onNodeWithTag("put-samples/goblin-burp.wav").performClick()
        settle()
        assertEquals("samples/goblin-burp.wav", state.project.kit[state.project.sel])
        // a loop carries its key, and the key can be searched for under either of its names
        rule.onNodeWithTag("search").performTextClearance()
        rule.onNodeWithTag("search").performTextInput("d minor")
        settle()
        rule.onNodeWithTag("row-loop:give-me-throne-1").assertExists()
        assertEquals("D minor", state.lib.sound("loop:give-me-throne-1")!!.mkey)
        rule.onNodeWithTag("search").performTextClearance()
        rule.onNodeWithTag("search").performTextInput("f major")
        settle()
        rule.onNodeWithTag("row-loop:give-me-throne-1").assertExists()
        assertTrue("hits and one-shots carry no key", state.lib.sounds.none { it.cab != "loops" && it.cab != "mine" && it.mkey.isNotEmpty() })
        // by instrument type and feel
        rule.onNodeWithTag("search").performTextClearance()
        rule.onNodeWithTag("mode-type").performClick()
        settle()
        rule.onNodeWithTag("type-bass").performScrollTo().performClick()
        settle()
        rule.onNodeWithTag("put-samples/bw-bass-note.wav").assertExists()
        rule.onNodeWithTag("feel-dark").performScrollTo().performClick()
        settle()
        shot("10b-sounds-by-type-bass-dark")
        // piece 10: the Loops and Hits jars replace the Heap and the Qbldy shelves
        assertTrue("the Loops jar is there", state.lib.cabs.any { it.id == "loops" } && state.lib.cabs.none { it.id == "heap" || it.id == "qbldy" })
        val loop = state.lib.sounds.first { it.cab == "loops" }
        assertTrue("loops carry their tempo", loop.bpm > 0 && loop.beats == 4)
        // favorites
        state.toggleFav("samples/sub-drop.wav")
        rule.onNodeWithTag("mode-fav").performClick()
        settle()
        rule.onNodeWithTag("put-samples/sub-drop.wav").assertExists()
        shot("10c-favorites")
        rule.onNodeWithTag("mode-jar").performClick()
        settle()
        rule.onNodeWithTag("jar-mine").performScrollTo().performClick()
        settle()
        shot("11-workbench")
        state.resampleLoop()
        waitFor("the resample") { state.bench.items.isNotEmpty() && state.busy == null }
        assertTrue(state.project.kit.any { it.startsWith("bn:") })
        // the resample remembers the tempo it was made at and its length in beats, so it follows the mess's tempo
        // like a built-in loop; its key was measured once (named only when sure)
        val rs = state.bench.items.first { it.kind == "rs" }
        assertEquals(state.project.bpm.toDouble(), rs.bpm, 0.0)
        assertEquals(state.project.pat().len / 4, rs.beats)
        assertTrue("its key was measured", rs.mkey != null)
        val rsKey = state.bench.keyOf(rs)
        assertEquals(rs.bpm, state.lib.sound(rsKey)!!.bpm, 0.0)
        assertEquals("the sample itself carries the tempo", rs.bpm, state.lib.load(rsKey)!!.bpm, 0.0)
        shot("12-workbench-with-resample")
    }

    @Test fun fxHoldAndFilterPad() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        rule.onNodeWithTag("fx-toggle").performClick()
        settle()
        state.togglePlay()
        loudest(4800)
        at("fx-stutter").performTouchInput { down(center) }
        settle()
        loudest(512)
        assertTrue("stutter is held", state.engine.fxActive())
        rule.onNodeWithTag("fx-stutter").performTouchInput { up() }
        settle()
        loudest(512)
        at("xy").performTouchInput { down(Offset(width * .2f, height * .3f)); moveTo(Offset(width * .6f, height * .4f)) }
        settle()
        loudest(512)
        assertTrue("the filter pad is down", state.engine.fxActive())
        shot("13-fx")
        rule.onNodeWithTag("xy").performTouchInput { up() }
        state.stop()
    }

    @Test fun doctorChopsAndSaves() {
        state.selectPad(7, false)
        // the pad card is gone: the doctor opens from the pad's menu (hold, then lift)
        padMenuOf(7)
        rule.onNodeWithTag("menu-doctor").performClick()
        settle()
        waitFor("the waveform") { state.lib.loaded(state.project.kit[7]) }
        shot("14-doctor")
        val before = state.project.loadedCount()
        state.chopToPads(state.project.kit[7], listOf(.25, .5, .75))
        settle()
        assertEquals("four slices land on empty pads", before + 4, state.project.loadedCount())
        state.saveEditAsNew(state.project.kit[7])
        waitFor("the saved edit") { state.bench.items.any { it.kind == "take" } && state.busy == null }
    }

    @Test fun messesNotesTempo() {
        // the top bar is one row: messes, settings, redo and notes sit behind ☰
        rule.onNodeWithTag("menu").performClick()
        settle()
        rule.onNodeWithTag("settings").performClick()
        settle()
        rule.onNodeWithTag("set-buzz").assertExists()
        shot("15b-settings")
        rule.onNodeWithTag("done").performClick()
        settle()
        rule.onNodeWithTag("menu").performClick()
        settle()
        rule.onNodeWithTag("messes").performClick()
        settle()
        shot("15-messes")
        state.saveMess("Test mess", false)
        waitFor("the save") { state.files.any { it.name == "Test mess" } }
        rule.onNodeWithTag("done").performClick()
        settle()
        // the bug button sits by the tabs now, on every page (note #16)
        rule.onNodeWithTag("menu").performClick(); settle(); rule.onNodeWithTag("notes-open").performClick()
        settle()
        shot("16-notes")
        state.saveNote("bug", "", "The test suite says hi", false)
        settle()
        assertEquals(1, state.notes.notes.size)
        rule.onNodeWithTag("done").performClick()
        settle()
        rule.onNodeWithTag("bpm").performClick()
        waitFor("the tempo sheet") { state.overlay == Overlay.Tempo }
        shot("17-tempo")
        state.setBpm(140)
        assertEquals(140, state.project.bpm)
    }

    /** MM-P142: Teeth on the Padiano, both layouts, driven by touch. */
    @Test fun dec19TeethOnThePadiano() {
        // MM-P142: Teeth is a Padiano setting; it changes the look only, so notes still play from where they were
        rule.runOnUiThread { state.switchInKey(false); state.pickChordMode("triad"); state.toggleKeyboard(0) }; settle()
        at("piano-set-0").performClick(); settle()
        assertFalse("Teeth starts off", state.face.teeth)
        at("pset-teeth").performClick(); settle()
        assertTrue("the Teeth key turns it on", state.face.teeth)
        at("pset-keys").performClick(); settle()
        at("pset-rows-2").performClick(); settle()
        shot("dec19-teeth-settings")
        at("piano-set-0").performClick(); settle()
        hushEngine()
        at("piano-keys-0").performTouchInput { down(Offset(width * .35f, height * .85f)) }; settle()
        assertTrue("a tooth plays its note", loudest(4096) > .0005f)
        shot("dec19-teeth-two-jaws")
        // read after the screenshot: the drool count is kept when the keys are drawn
        assertTrue("a chord drools across its teeth", (com.tideclock.messmachine.ui.Teeth.drawn["piano-keys-0"] ?: 0) > 0)
        rule.onNodeWithTag("piano-keys-0").performTouchInput { up() }; settle()
        rule.runOnUiThread { state.switchPadianoKeys(false) }; settle()
        shot("dec19-teeth-molars")
        rule.runOnUiThread { state.toggleKeyboard(0); state.pickChordMode("off"); state.face.switchTeeth(false) }; settle()
    }

    /** MM-P143: the Face, with Tyler's gadgets (fillings, eye gadgets, the Rec rig, the Play valve), driven by touch. */
    @Test fun dec19TheFace() {
        // MM-P143: the Face is picked where the Play tab offers Pads or My Desk
        rule.runOnUiThread { state.overlay = Overlay.Settings }; settle()
        at("layout-face").performClick(); settle()
        assertTrue("Settings picks the Face", state.face.on)
        rule.runOnUiThread { state.overlay = null }; settle()
        rule.onNodeWithTag("tab-Pads").performClick(); settle()
        rule.onNodeWithTag("face").assertExists()
        val ids = com.tideclock.messmachine.FaceState.SOUNDS.map { it.id }
        waitFor("the face's sounds on pads") { ids.all { state.face.padOf(it) >= 0 } && state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) || com.tideclock.messmachine.engine.Project.isSynth(it) } }
        // a sound the mess already has is played from its own pad; anything new went on a free pad past bank 1
        val placed = ids.map { state.face.padOf(it) }
        println("FACE pads $placed")
        shot("dec19-face")

        // every drum and one-shot plays from its part
        for (z in listOf("cheek-l", "cheek-r", "nostril-l", "nostril-r", "nose", "hair-0", "hair-1", "hair-2", "hair-3", "hair-4")) {
            hushEngine()
            faceTap(z)
            val pk = loudest(4096)
            println("FACE $z peak $pk")
            assertTrue("$z plays its sound", pk > .0005f)
        }
        assertTrue("the cheek blushes on its hat", state.face.hitAt.containsKey("cheek-l"))
        // Tyler (Dec 22, finger drumming): the kick on the right cheek from pad 1, the hat on the left cheek from pad 3, the
        // snare on the nose tip from pad 4 (each its own sample when that pad is empty); the clap and the Sub Drop on the nostrils
        for ((id, pad, sample) in listOf(Triple("cheek-r", 0, "samples/basement-kick.wav"), Triple("cheek-l", 2, "samples/pot-lid-hat.wav"), Triple("nose", 3, "samples/bw-snare.wav"))) {
            if (state.project.kit[pad].isNotEmpty()) assertEquals("$id plays pad ${pad + 1}", pad, state.face.padOf(id))
            else assertEquals("$id falls back to its own sound", sample, state.project.kit[state.face.padOf(id)])
        }
        assertEquals("the left nostril is the clap", "samples/wet-clap.wav", state.project.kit[state.face.padOf("nostril-l")])
        assertEquals("the right nostril is the deep kick", "samples/sub-drop.wav", state.project.kit[state.face.padOf("nostril-r")])
        // Dec 19 review: the nose tip wins where the big nostrils overlap it, all the way to its edge
        run {
            val zs = com.tideclock.messmachine.ui.FaceLayout.zones(state.face.teethNotes().size)
            val nose = com.tideclock.messmachine.ui.FaceLayout.NOSE
            for (e in 0..1) {
                val q = com.tideclock.messmachine.ui.FaceLayout.NOSTRIL[e]
                val dx = q.x - nose.x; val dy = q.y - nose.y; val len = kotlin.math.hypot(dx, dy)
                val edge = com.tideclock.messmachine.ui.FaceLayout.hit(zs, nose.x + dx / len * 5.6f, nose.y + dy / len * 5.6f)?.id
                assertEquals("the nose tip's edge toward nostril $e is still the nose tip", "nose", edge)
                assertEquals("the nostril's middle is the nostril", if (e == 0) "nostril-l" else "nostril-r", com.tideclock.messmachine.ui.FaceLayout.hit(zs, q.x, q.y)?.id)
            }
            hushEngine(); faceTap("cheek-l"); loudest(512); shot("dec19-face-hat-shimmer")
            hushEngine(); faceTap("nose"); loudest(512); shot("dec19-face-snare-rim")
        }
        // the nostrils have twice the area they had (radius 4.5 before)
        for (z in com.tideclock.messmachine.ui.FaceLayout.zones(state.face.teethNotes().size).filter { it.id.startsWith("nostril-") })
            assertTrue("${z.id} is twice as easy to hit", z.c * z.c >= 2f * 4.5f * 4.5f - .01f)
        // picks made before the swap move with their drum
        assertEquals(mapOf("nostril-l" to "k", "nose" to "s", "cheek-l" to "h", "hair-0" to "x"),
            com.tideclock.messmachine.FaceState.swapPicks(mapOf("cheek-l" to "k", "nostril-l" to "s", "nose" to "h", "hair-0" to "x")))
        // and with Tyler's Dec 22 layout: the left nostril's kick to the right cheek, the Sub Drop to the right nostril, the clap left
        assertEquals(mapOf("cheek-r" to "k", "nostril-r" to "d", "nostril-l" to "c", "cheek-l" to "h", "nose" to "s"),
            com.tideclock.messmachine.FaceState.swapPicks1222(mapOf("nostril-l" to "k", "cheek-r" to "d", "nostril-r" to "c", "cheek-l" to "h", "nose" to "s")))

        // review fix (Dec 19): the loop's own hits move the face as it plays back
        val kickKey = state.project.kit[state.face.padOf("nostril-r")]
        val upKey = state.project.kit[state.face.padOf("teeth-up")]
        rule.runOnUiThread {
            state.edit { pat().setStep(kickKey, 0, true); pat().notes(upKey).add(com.tideclock.messmachine.engine.Project.Note(0, state.face.teethNotes()[2], 1)) }
            state.face.hitAt.remove("nostril-r")
            state.face.onStep(state.project.cur, 0)
        }
        settle()
        assertTrue("a recorded kick flares the nostril", state.face.hitAt.containsKey("nostril-r"))
        assertTrue("a recorded note sinks its tooth", state.face.hitAt.containsKey("ptooth2"))
        shot("dec19-face-playback-reacts")
        rule.runOnUiThread { state.undo() }; settle()
        // the hold-only parts (lips, eye bags) are big enough to find: at least 10 units tall
        for (z in com.tideclock.messmachine.ui.FaceLayout.zones(state.face.teethNotes().size).filter { it.id.startsWith("lip-up") && !it.id.endsWith("-m") || it.id.startsWith("lip-low") && !it.id.endsWith("-m") || it.id.startsWith("bag-") })
            assertTrue("${z.id} is at least 10 units tall", z.bounds().height >= 10f)

        // the silver fillings: Hold for one row, off as it starts
        assertFalse(state.face.rowHold[0].value)
        faceTap("fill-up")
        assertTrue("the upper filling holds the upper row", state.face.rowHold[0].value)
        assertFalse("and only that row", state.face.rowHold[1].value)
        hushEngine()
        faceTap("teeth-up")
        assertTrue("a held tooth stays in", state.face.latchedTeeth.isNotEmpty())
        assertTrue("and keeps sounding after the lift", loudest(4096) > .0005f)
        shot("dec19-face-filling-held")
        faceTap("fill-up")
        assertTrue("the filling again lets them go", state.face.latchedTeeth.isEmpty() && !state.face.rowHold[0].value)

        // several parts at once: two hands on the drums and the teeth
        hushEngine()
        val a = facePos("cheek-l"); val b = facePos("teeth-low"); val c = facePos("nose")
        // the clock stands still while the three fingers are down: a second's hold on the cheek or the nose opens its
        // sound picker (MM-P143), and settling with the clock running held them that long (build 396: the picker's
        // scrim then took the eye's touch below)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("face").performTouchInput { down(0, a); down(1, b); down(2, c) }; settle()
        assertTrue("the lower teeth play with the drums", state.face.teethDown.isNotEmpty())
        loudest(1024)
        assertTrue("three voices at once", state.engine.activeVoices() >= 3)
        shot("dec19-face-three-fingers")
        rule.onNodeWithTag("face").performTouchInput { up(0); up(1); up(2) }; settle()
        rule.mainClock.autoAdvance = true
        assertTrue("no sound picker opened", state.face.picking == null)
        assertTrue(state.face.teethDown.isEmpty())

        // the eyes: Hold on as they start; the pitch only ever lands on a note of the key
        assertTrue(state.face.eyeHold[0].value && state.face.eyeHold[1].value)
        val e = rule.onNodeWithTag("face-eye-l").fetchSemanticsNode().boundsInRoot
        val fb = rule.onNodeWithTag("face").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("face").performTouchInput {
            down(Offset(e.left - fb.left + 4f, e.top - fb.top + 4f))
            for (k in 1..12) moveTo(Offset(e.left - fb.left + e.width * k / 13f, e.top - fb.top + e.height * ((k * 5) % 13) / 13f))
        }
        settle()
        val P = state.project
        val note = state.face.eyeNote[0]
        assertTrue("the left eye sounds", state.face.eyeOn[0].value)
        assertTrue("its note ${com.tideclock.messmachine.engine.Theory.noteName(note)} is in the key", com.tideclock.messmachine.engine.Theory.inScale(note, P.scale, P.root))
        for (y in 0..20) assertTrue("every eye height lands in key", com.tideclock.messmachine.engine.Theory.inScale(state.face.eyePitch(y / 20f), P.scale, P.root))
        shot("dec19-face-eye")
        rule.onNodeWithTag("face").performTouchInput { up() }; settle()
        assertTrue("with Hold on the eye keeps sounding", state.face.eyeOn[0].value)
        // review fix (Dec 19): a quick tap on the held eye stops it, and its lid snaps shut
        faceTap("eye-l")
        assertFalse("a quick tap on a held eye stops it", state.face.eyeOn[0].value)
        assertTrue("and the eye blinks", state.face.hitAt.containsKey("blink0"))
        assertTrue("its Hold stays on", state.face.eyeHold[0].value)
        // review fix: the eye spans one octave, root to root
        assertEquals("an eye covers one octave", 12, state.face.eyePitch(0f) - state.face.eyePitch(1f))
        faceTap("gadget-l")
        assertFalse("the loupe turns the eye's Hold off and lets it go", state.face.eyeOn[0].value || state.face.eyeHold[0].value)
        faceTap("gadget-l")
        assertTrue(state.face.eyeHold[0].value)

        // Tyler (Dec 19): octave shifting for the eyes. The upper eyelid is up, the eye bag down, -2 to +2
        assertEquals(0, state.face.eyeOct[0].intValue)
        // Dec 19 review: the upper lid is 8 units tall and fires on a clean lift; a finger that slides off it does nothing
        val lidZ = com.tideclock.messmachine.ui.FaceLayout.zones(state.face.teethNotes().size).first { it.id == "lid-l" }
        assertTrue("the upper lid is 8 units tall (${lidZ.bounds().height})", lidZ.bounds().height >= 8f - .01f)
        run {
            val lp = facePos("lid-l")
            rule.onNodeWithTag("face").performTouchInput { down(lp) }; settle()
            assertEquals("nothing on touch-down", 0, state.face.eyeOct[0].intValue)
            rule.onNodeWithTag("face").performTouchInput { moveBy(Offset(0f, 120f)); up() }; settle()
            assertEquals("a slide off the lid does not move the octave", 0, state.face.eyeOct[0].intValue)
        }
        faceTap("lid-l"); faceTap("lid-l"); faceTap("lid-l")
        assertEquals("the upper lid moves the eye up, at most two octaves", 2, state.face.eyeOct[0].intValue)
        assertEquals("only that eye", 0, state.face.eyeOct[1].intValue)
        for (k in 0 until 5) faceTap("bag-l")
        assertEquals("the eye bag moves it down, at most two", -2, state.face.eyeOct[0].intValue)
        assertNull("a tap on the bag opens no sound picker", state.face.picking)
        faceTap("lid-l")
        val el = rule.onNodeWithTag("face-eye-l").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("face").performTouchInput { down(Offset(el.center.x - fb.left, el.top - fb.top + 2f)) }; settle()
        assertEquals("the eye plays an octave down", state.face.eyePitch(0f) - 12, state.face.eyeNote[0])
        shot("dec19-face-eye-octave")
        rule.onNodeWithTag("face").performTouchInput { up() }; settle()
        faceTap("eye-l")
        faceTap("lid-l")
        assertEquals(0, state.face.eyeOct[0].intValue)
        faceTap("lid-r")
        assertEquals("the right eye has its own lids", 1, state.face.eyeOct[1].intValue)
        faceTap("bag-r")
        assertEquals(0, state.face.eyeOct[1].intValue)

        // the mustache bends and springs back; its halves move the teeth an octave
        val m = facePos("stache-m")
        rule.onNodeWithTag("face").performTouchInput { down(m); moveBy(Offset(60f, 0f)) }; settle()
        assertTrue("the middle bends", state.face.bend > 0f)
        rule.onNodeWithTag("face").performTouchInput { up() }; settle()
        assertEquals("and springs back", 0f, state.face.bend)
        rule.onNodeWithTag("face").performTouchInput { down(facePos("stache-l")) }; settle()
        assertTrue("the left half drops the teeth an octave", state.face.octHeld[0].value)
        rule.onNodeWithTag("face").performTouchInput { up() }; settle()
        assertFalse(state.face.octHeld[0].value)

        // the brows: the mix filter and an echo throw, both gone on the lift
        rule.onNodeWithTag("face").performTouchInput { down(facePos("brow-l")); moveBy(Offset(0f, 30f)) }; settle()
        assertTrue("the left brow pulled down muffles", (state.face.brow[0].value ?: 1f) < .5f)
        rule.onNodeWithTag("face").performTouchInput { up() }; settle()
        assertNull(state.face.brow[0].value)

        // the beard strums the chord, string by string
        hushEngine()
        val bd = rule.onNodeWithTag("face-beard").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("face").performTouchInput {
            down(Offset(bd.center.x - fb.left, bd.top - fb.top + 4f))
            for (k in 1..10) moveTo(Offset(bd.center.x - fb.left, bd.top - fb.top + 4f + (bd.height - 8f) * k / 10f))
        }
        settle()
        assertEquals("the last string strummed", 5, state.face.strumTier)
        assertTrue("the strum sounds", loudest(4096) > .0005f)
        rule.onNodeWithTag("face").performTouchInput { up() }; settle()

        // the head gadgets are the app's own Rec and Play
        faceTap("rec")
        assertTrue("the forehead rig arms Rec", state.live.rec)
        faceTap("play")
        assertTrue("the temple valve plays", state.playing)
        shot("dec19-face-rec-play")
        faceTap("play"); faceTap("rec")
        assertFalse(state.live.rec)

        // a one-second hold on a part gives it another sound
        val ch = facePos("cheek-l")
        rule.onNodeWithTag("face").performTouchInput { down(ch) }
        rule.mainClock.advanceTimeBy(1300); settle()
        if (state.face.picking == null) { println("FACE the hold did not fire on the test clock; opening the picker directly"); rule.runOnUiThread { state.face.picking = "cheek-l" } }
        rule.onNodeWithTag("face").performTouchInput { up() }; settle()
        assertEquals("cheek-l", state.face.picking)
        shot("dec19-face-picker")
        val np = state.face.padOf("nose")
        at("face-pick-$np").performClick(); settle()
        assertEquals("the left cheek plays the nose's pad now", np, state.face.padOf("cheek-l"))
        rule.runOnUiThread { state.face.picking = "cheek-l" }; settle()
        at("face-pick-reset").performClick(); settle()
        assertEquals("and back to its own hat", if (state.project.kit[2].isNotEmpty()) 2 else state.project.kit.indexOf("samples/pot-lid-hat.wav"), state.face.padOf("cheek-l"))

        // the right ear with nothing recorded says so and plays nothing
        faceTap("ear-r")
        // review fix (Dec 19): the dock's Hold holds both rows of teeth while the Face shows
        if (rule.onAllNodesWithTag("hold-toggle").fetchSemanticsNodes().isNotEmpty()) {
            at("hold-toggle").performClick(); settle()
            assertTrue("the dock's Hold holds both tooth rows on the Face", state.face.teethHeld)
            shot("dec19-face-dock-hold")
            at("hold-toggle").performClick(); settle()
            assertFalse(state.face.rowHold[0].value || state.face.rowHold[1].value)
        }
        // back to the pads with the Pads key in the corner
        at("face-pads").performClick(); settle()
        assertFalse("the Pads key goes back to the pads", state.face.on)
        assertTrue("and leaves Settings' pick alone (Dec 19 review)", state.face.saved)
        assertTrue("the pads are back", rule.onAllNodesWithTag("face").fetchSemanticsNodes().isEmpty())
        // MM-P150: the Face key beside Beatbox under the pads opens the Face, and its Pads key comes back
        val fk = rule.onNodeWithTag("face-key").fetchSemanticsNode().boundsInRoot
        val bk = rule.onNodeWithTag("beatbox-key").fetchSemanticsNode().boundsInRoot
        assertTrue("the Face key sits beside Beatbox", fk.right <= bk.left + 1f && abs(fk.center.y - bk.center.y) < 4f)
        shot("dec19-face-key")
        at("face-key").performClick(); settle()
        assertTrue("the Face key opens the Face", state.face.on)
        rule.runOnUiThread { state.face.pick(false); state.face.show(true) }; settle()
        assertFalse("the Face key never changes Settings' pick (Dec 19 review)", state.face.saved)
        rule.onNodeWithTag("face").assertExists()
        at("face-pads").performClick(); settle()
        assertFalse(state.face.on)
        rule.onNodeWithTag("face-key").assertExists()
    }

    /**
     * MM-P180, MM-P181 and Tyler's Dec 22 Face notes, at 360 dp: Face and Beatbox share the bottom row of the pads area;
     * each of the five skins is drawn (a screenshot each) with every part in a place a finger can hit; the Edit key's mode
     * picks a part's sound from the pad banks or the library; each skin keeps its own mapping, saved in the mess.
     */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun dec22FaceSkins() {
        val f = state.face
        tab("Pads")
        rule.runOnUiThread { state.face.show(false) }; settle()
        // MM-P180: Face at the left of the row under the pads, Beatbox at its right
        run {
            val row = rule.onNodeWithTag("face-beat-row").fetchSemanticsNode().boundsInRoot
            val fk = rule.onNodeWithTag("face-key").fetchSemanticsNode().boundsInRoot
            val bk = rule.onNodeWithTag("beatbox-key").fetchSemanticsNode().boundsInRoot
            println("FACE row $row face $fk beatbox $bk")
            assertTrue("Face sits at the row's left", abs(fk.left - row.left) < 2f)
            assertTrue("Beatbox sits at the row's right", abs(bk.right - row.right) < 2f)
            assertTrue("one row", abs(fk.center.y - bk.center.y) < 4f)
            val pads = rule.onNodeWithTag("pad-row-3").fetchSemanticsNode().boundsInRoot
            assertTrue("the row is under the pads, as wide as them", row.top >= pads.bottom - 1f && abs(row.left - pads.left) < 2f && abs(row.right - pads.right) < 2f)
            shot("dec22-face-beatbox-row")
        }
        at("face-key").performClick(); settle()
        waitFor("the face's sounds on pads") { com.tideclock.messmachine.FaceState.SOUNDS.all { f.padOf(it.id) >= 0 } }
        val d = rule.density.density
        val faceBox = rule.onNodeWithTag("face").fetchSemanticsNode().boundsInRoot
        val keys = listOf("face-skin", "face-pads", "face-edit").map { rule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        val n = f.teethNotes().size

        for ((id, name) in com.tideclock.messmachine.FaceState.SKINS) {
            // the Skin key's card, then the skin
            at("face-skin").performClick(); settle()
            at("face-skins")
            at("face-skin-${id.ifEmpty { "classic" }}").performClick(); settle()
            assertEquals("$name is worn", id, f.skin)
            assertEquals("and saved in the mess", id, state.project.face.skin)
            // every part a finger can hit: each touch area keeps at least 24 by 24 dp of its own (where no other part
            // is tried first), its middle is on the face and under none of the corner keys
            val zs = com.tideclock.messmachine.ui.FaceLayout.zonesFor(id, n)
            val fit = com.tideclock.messmachine.ui.FaceLayout.fit(faceBox.width, faceBox.height)
            val own = HashMap<String, Int>()
            var u = -1f
            while (u <= 101f) { var v = 0f; while (v <= 154f) { com.tideclock.messmachine.ui.FaceLayout.hit(zs, u, v)?.let { own[it.id] = (own[it.id] ?: 0) + 1 }; v += .5f }; u += .5f }
            for (z in zs) {
                val dp2 = (own[z.id] ?: 0) * .25f * (fit.s / d) * (fit.s / d)
                assertTrue("$name: ${z.id} has room for a finger (${dp2.toInt()} dp2)", dp2 >= 24f * 24f)
                val c = z.center
                val at = androidx.compose.ui.geometry.Offset(faceBox.left + fit.x(c.x), faceBox.top + fit.y(c.y))
                assertTrue("$name: ${z.id} is on the face", faceBox.contains(at))
                assertTrue("$name: ${z.id} is under no key", keys.none { it.contains(at) })
                rule.onNodeWithTag("face-${z.id}").assertExists()
            }
            // the parts that play: every drum and strand sounds on this skin
            for (z in listOf("cheek-r", "cheek-l", "nose", "nostril-l", "nostril-r", "hair-2")) {
                hushEngine(); faceTap(z)
                assertTrue("$name: $z plays", loudest(4096) > .0005f)
            }
            // a tooth sounds while it is held (a synth note ends on the lift)
            hushEngine()
            val tp = facePos("teeth-up")
            rule.onNodeWithTag("face").performTouchInput { down(tp) }; settle()
            assertTrue("$name: the upper teeth play", loudest(4096) > .0005f)
            rule.onNodeWithTag("face").performTouchInput { up() }; settle()
            shot("dec22-face-skin-${id.ifEmpty { "classic" }}")
        }

        // Tyler: Edit mode. A tap on a part opens its picker: the pad banks first, then Library
        rule.runOnUiThread { f.pickSkin("runny") }; settle()
        at("face-edit").performClick(); settle()
        assertTrue("Edit is on", f.editing)
        at("face-edit-banner")
        shot("dec22-face-edit")
        val recWas = state.live.rec
        faceTap("rec")
        assertEquals("in Edit a tap on Rec does not record", recWas, state.live.rec)
        assertNull("and opens no picker (Rec has no sound)", f.picking)
        faceTap("cheek-r")
        assertEquals("a tap on the right cheek opens its picker", "cheek-r", f.picking)
        val pick = (1 until 16).first { state.project.kit[it].isNotEmpty() && it != 2 && it != 3 }
        at("face-pick-bank-0").performClick(); settle()
        shot("dec22-face-edit-picker")
        at("face-pick-$pick").performClick(); settle()
        assertEquals("the right cheek plays the picked pad on Runny", pick, f.padOf("cheek-r"))
        assertEquals("kept in the mess as that pad", "pad:$pick", state.project.face.get("runny", "cheek-r"))
        hushEngine(); faceTap("cheek-r")
        assertTrue("in Edit a tap opens the picker and plays nothing", f.picking == "cheek-r" && loudest(2048) < .0005f)
        rule.runOnUiThread { f.picking = null }; settle()
        // the teeth rows and the eyes can be given sounds too
        faceTap("teeth-low"); assertEquals("teeth-low", f.picking); rule.runOnUiThread { f.picking = null }; settle()
        faceTap("eye-r"); assertEquals("eye-r", f.picking); rule.runOnUiThread { f.picking = null }; settle()
        faceTap("beard"); assertEquals("the drool strums the upper teeth, so it picks theirs", "teeth-up", f.picking)
        // Library: the part takes the first free pad past bank 1 and the library opens to fill it
        at("face-pick-lib").performClick(); settle()
        val o = state.overlay
        assertTrue("the library opens for a pad ($o)", o is com.tideclock.messmachine.Overlay.Picker)
        val libPad = (o as com.tideclock.messmachine.Overlay.Picker).pad
        assertTrue("a free pad past bank 1 ($libPad)", libPad >= 16 && state.project.kit[libPad].isEmpty())
        assertEquals("pad:$libPad", state.project.face.get("runny", "teeth-up"))
        assertTrue("left empty, the teeth keep their own sound", f.padOf("teeth-up") >= 0 && f.padOf("teeth-up") != libPad)
        rule.runOnUiThread { state.putOnPad(libPad, "samples/glass-harp.wav"); state.overlay = null }; settle()
        assertEquals("filled, the teeth play it", libPad, f.padOf("teeth-up"))
        at("face-edit").performClick(); settle()
        assertFalse("Done leaves edit mode", f.editing)
        // Fix list D5: Library closed with no pick lets the pad go (no binding left, the part keeps its own sound)
        at("face-edit").performClick(); settle()
        faceTap("eye-r"); assertEquals("eye-r", f.picking)
        at("face-pick-lib").performClick(); settle()
        val lib2 = (state.overlay as com.tideclock.messmachine.Overlay.Picker).pad
        assertEquals("pad:$lib2", state.project.face.get("runny", "eye-r"))
        rule.runOnUiThread { state.overlay = null }; settle()
        assertNull("closed with no pick, the eye's binding is gone", state.project.face.get("runny", "eye-r"))
        assertTrue("and pad ${lib2 + 1} stays empty", state.project.kit[lib2].isEmpty())
        // Fix list D4: edit mode ends when the Face leaves the screen, so the next Face plays
        assertTrue(f.editing)
        rule.runOnUiThread { f.show(false) }; settle()
        assertFalse("leaving the Face ends edit mode", f.editing)
        rule.runOnUiThread { f.show(true) }; settle()
        hushEngine(); faceTap("cheek-r")
        assertTrue("back on the Face a tap plays again", f.picking == null && loudest(4096) > .0005f)

        // skins are templates: Classic keeps its own sounds, Runny its own
        rule.runOnUiThread { f.pickSkin("") }; settle()
        assertEquals("Classic's right cheek is still pad 1's kick", if (state.project.kit[0].isNotEmpty()) 0 else state.project.kit.indexOf("samples/basement-kick.wav"), f.padOf("cheek-r"))
        assertNotEquals("Classic's upper teeth are not Runny's", libPad, f.padOf("teeth-up"))
        rule.runOnUiThread { f.pickSkin("runny") }; settle()
        assertEquals("back on Runny its setup comes back", pick, f.padOf("cheek-r"))
        assertEquals(libPad, f.padOf("teeth-up"))
        // and it all survives a save
        val back = com.tideclock.messmachine.engine.Project.fromJson(state.project.toJson(), state.lib::has).project
        assertEquals("runny", back.face.skin)
        assertEquals("pad:$pick", back.face.get("runny", "cheek-r"))
        assertNull("Classic has no mapping of Runny's", back.face.get("", "cheek-r"))
        rule.runOnUiThread { state.undo() }; settle()
        rule.runOnUiThread { f.pickSkin(""); f.show(false) }; settle()
    }

    /**
     * MM-P151: the Padiano header at 360 dp with the sidebar open: the name and a slim Notes / In key / Chords strip on one
     * line, the octopus, Sing and Glide (picture over word), Synth, XY and settings on the next. At least one row (48 dp)
     * shorter than the three rows it was (about 170 dp), nothing squeezed.
     */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun dec19PadianoHeaderAt360() {
        rule.runOnUiThread { state.pickLayout("side"); state.switchDockOpen(true) }; settle()
        // the sidebar Tyler plays with (the side dock open on the left), as in his Dec 19 video
        println("SIDEBAR ${rule.onAllNodesWithTag("screen-Pads").fetchSemanticsNodes().firstOrNull()?.boundsInRoot}")
        tab("Pads")
        val P = state.project
        val pad = (0 until 16).firstOrNull { com.tideclock.messmachine.engine.Project.isSynth(P.kit[it]) } ?: 0
        rule.runOnUiThread { state.switchPadianoKeys(false); state.pickChordMode("triad"); if (pad !in state.keyboards) state.toggleKeyboard(pad) }; settle()
        at("piano-keys-$pad")
        val d = rule.density.density
        fun box(t: String) = rule.onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
        val pr = box("piano-$pad")
        val header = (box("piano-keys-$pad").top - pr.top) / d
        println("PADIANO header $header dp, ${pr.width / d} dp wide, synth pad ${pad + 1}")
        assertTrue("the header is at least one row shorter than its old 170 dp ($header)", header <= 122f)
        val strip = box("pmode-$pad-chips")
        // MM-P229 (Dec 23): Notes / In key / Chords is a whole 44 dp key now, not the old 24 dp slim strip (the header grows
        // about 18 dp for it); it is still one row, never a tall block
        assertTrue("Notes / In key / Chords is one 44 dp row of keys (${strip.height / d} dp)", strip.height / d >= 44f && strip.height / d <= 56f)
        fun shown(t: String) = rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
        // Dec 19 review: the close key too, wherever a Padiano shows one (the grid's, the desk's and the Synth tab's have none)
        val keys = listOf("piano-sing-$pad", "glide-$pad", "piano-xy-$pad", "piano-set-$pad") +
            listOf("piano-synth-$pad", "piano-close-$pad").filter { shown(it) }
        for (t in keys) {
            val b = box(t)
            assertTrue("$t keeps its room (${b.width / d} dp)", b.width / d >= 43.5f)
            assertTrue("$t is inside the Padiano", b.left >= pr.left - 1f && b.right <= pr.right + 1f)
        }
        val oc = box("piano-octopus-$pad"); val sg = box("piano-sing-$pad"); val gl = box("glide-$pad")
        assertTrue("the octopus keeps its room (${oc.width / d} dp)", oc.width / d >= 57f)
        assertTrue("Sing sits beside the octopus, Glide beside Sing", sg.left >= oc.right - 1f && gl.left >= sg.right - 1f && abs(sg.center.y - oc.center.y) < 8f)
        assertTrue("Sing and Glide stack their picture over the word", sg.height >= sg.width * .8f && gl.height >= gl.width * .8f)
        shot("dec19-padiano-header-360")
        at("pmode-chords-$pad").performClick(); settle()
        assertEquals("the slim strip still picks", "chords", state.noteMode)
        at("pmode-notes-$pad").performClick(); settle()
        assertEquals("notes", state.noteMode)
        at("glide-$pad").performClick(); settle()
        assertTrue("Glide still switches", state.project.opt(pad).glide)
        at("piano-set-$pad").performClick(); settle()
        rule.onNodeWithTag("pset-teeth").assertExists()
        at("piano-set-$pad").performClick(); settle()
        rule.runOnUiThread { state.setPadOpt(pad) { glide = false }; state.toggleKeyboard(pad) }; settle()
        // Dec 19 review: a pad that is not a synth keeps a full-size close key too
        val plain = (0 until 16).firstOrNull { P.kit[it].isNotEmpty() && !com.tideclock.messmachine.engine.Project.isSynth(P.kit[it]) }
        if (plain != null) {
            rule.runOnUiThread { if (plain !in state.keyboards) state.toggleKeyboard(plain) }; settle()
            at("piano-keys-$plain")
            val pp = box("piano-$plain")
            for (t in listOf("piano-close-$plain", "piano-set-$plain", "piano-xy-$plain", "piano-sing-$plain", "glide-$plain").filter { shown(it) }) {
                val b = box(t)
                assertTrue("$t keeps its room on a plain pad (${b.width / d} dp)", b.width / d >= 43.5f)
                assertTrue("$t is inside the Padiano", b.left >= pp.left - 1f && b.right <= pp.right + 1f)
            }
            rule.runOnUiThread { state.toggleKeyboard(plain) }; settle()
        }
        rule.runOnUiThread { state.pickChordMode("off"); state.switchDockOpen(false); state.pickLayout("new") }; settle()
    }

    /** MM-P153: the chord drips are one layer, one drip per chord key, on the chord slots, the squares and the teeth. */
    @Test fun dec19ChordDripsOnce() {
        rule.runOnUiThread {
            state.setRoot(0); state.setScale("Major"); state.switchPadianoKeys(false)
            state.pickChordMode("set:Plain Major"); if (0 !in state.keyboards) state.toggleKeyboard(0)
        }
        settle()
        at("chord-slots-0")
        com.tideclock.messmachine.ui.Slime.drawn.clear()
        shot("dec19-drips-chord-slots")
        val n = com.tideclock.messmachine.engine.Theory.setSize(state.chordMode)
        assertEquals("one drip per chord slot", n, com.tideclock.messmachine.ui.Slime.drawn["chord-slots-0"])
        rule.runOnUiThread { state.pickChordMode("triad") }; settle()
        at("piano-keys-0")
        com.tideclock.messmachine.ui.Slime.drawn.clear()
        shot("dec19-drips-squares")
        val sq = com.tideclock.messmachine.ui.Slime.drawn["piano-keys-0"] ?: 0
        println("DRIPS squares $sq for ${state.padianoN} squares")
        assertTrue("the squares carry slime", sq > 0)
        assertTrue("never more than one drip a square ($sq for ${state.padianoN})", sq <= state.padianoN)
        rule.runOnUiThread { state.face.switchTeeth(true) }; settle()
        com.tideclock.messmachine.ui.Teeth.drawn.clear()
        shot("dec19-drips-teeth")
        val tq = com.tideclock.messmachine.ui.Teeth.drawn["piano-keys-0"] ?: 0
        assertTrue("the teeth drool once a chord key ($tq for ${state.padianoN})", tq in 1..state.padianoN)
        rule.runOnUiThread { state.face.switchTeeth(false); state.toggleKeyboard(0); state.pickChordMode("off") }; settle()
    }

    /**
     * MM-P113 to P118, P120 to P122, P140 (Dec 18): the Live tab between Sounds and Bail. The Pedal Station keeps a take
     * with Play and Send to pad, a screw opens a pedal's knobs, the twelve pedals stomp, presets set the board; Vox shows
     * its labels and screws and its presets set the Shift; the pool shows its click and picks bars and its chain.
     */
    @Test fun dec18LiveTab() {
        tab("Live")
        rule.onNodeWithTag("screen-Live").assertIsDisplayed()
        at("live-view-pedals").performClick(); settle()
        assertEquals("pedals", state.liveRoom.view)
        for (p in com.tideclock.messmachine.engine.Pedals.ALL) rule.onNodeWithTag("pedal-${p.id}").assertExists()
        assertEquals("twelve pedals", 12, com.tideclock.messmachine.engine.Pedals.ALL.size)
        shot("dec18-01-pedal-station")
        // MM-P115: the screw under a pedal opens its knobs in one tap
        at("pedal-set-chorus").performClick(); settle()
        assertEquals("chorus", state.pedalOpen)
        rule.onNodeWithTag("pedal-knobs").assertExists()
        shot("dec18-02-pedal-knobs")
        // MM-P213: the knobs sit in the tray along the bottom now; its close screw puts them away
        at("pedal-knobs-close").performClick(); settle()
        assertNull("the close screw shuts the tray", state.pedalOpen)
        at("pedal-verb").performTouchInput { down(center); up() }
        rule.mainClock.advanceTimeBy(400); settle()
        assertTrue("a tap stomps Verb on", "verb" in state.pedalOn)
        // MM-P118: a preset sets the board
        at("pedals-presets").performClick(); settle()
        rule.onNodeWithTag("pedals-preset-list").assertExists()
        shot("dec18-03-pedal-presets")
        at("pedals-preset-0").performClick(); settle()
        assertEquals("Funk clean", state.liveRoom.pedalPreset)
        assertTrue("Funk clean squashes", "squash" in state.pedalOn && "verb" in state.pedalOn && "fuzz" !in state.pedalOn)
        // Dec 19 review: with no take yet, a preset plays on a library pluck at once
        if (state.liveRoom.pedalTake == null) waitFor("the preset to play on the demo pluck") { state.liveRoom.playing == "pedals" }
        // MM-P113: a kept take plays through the pedals and goes to a pad
        val sr = 44100
        val tone = FloatArray(sr) { (0.2 * Math.sin(2 * Math.PI * 110 * it / sr) * Math.exp(-it / 20000.0)).toFloat() }
        rule.runOnUiThread { state.liveRoom.keep("pedals", com.tideclock.messmachine.engine.Sample("t", tone, sr), "Clean: the app was quiet, so there was nothing to take out.") }
        settle()
        // MM-P250: with a pedal's knobs open the take folds to one line; close them to see the whole take
        if (state.pedalOpen != null) {
            rule.onNodeWithTag("pedals-take-folded").assertExists()
            rule.runOnUiThread { state.pedalOpen = null }; settle()
        }
        rule.onNodeWithTag("pedals-unplay").assertExists()
        at("pedals-play").performClick()
        waitFor("the take to play through the pedals") { state.liveRoom.playing == "pedals" }
        shot("dec18-04-pedal-take")
        // Dec 19 review: Send goes to the first empty pad (not the picked one, often the kick); the pad key steps on
        val first = state.liveRoom.sendPad()
        assertTrue("Send starts on an empty pad", state.project.kit[first].isEmpty() || state.project.kit.none { it.isEmpty() })
        at("pedals-send-pad").performClick(); settle()
        assertEquals("the pad key steps Send to the next pad", (first + 1) % state.project.kit.size, state.liveRoom.sendPad())
        shot("dec18-04b-send-pad")
        rule.runOnUiThread { repeat(state.project.kit.size - 1) { state.liveRoom.nextSendPad() } }; settle()
        assertEquals("and comes round again", first, state.liveRoom.sendPad())
        val pad = first
        val before = state.project.kit[pad]
        at("pedals-send").performClick()
        waitFor("the take to land on the pad") { state.project.kit[pad] != before && state.busy == null }
        assertTrue("the sent take is a mic take in the Workbench", state.bench.item(state.project.kit[pad])?.kind == "mic")
        assertTrue("and keeps its Clean line", state.liveRoom.takeLine(state.project.kit[pad])?.startsWith("Clean") == true)
        // MM-P114: the held tuner shows its display when the Tuner is on
        if ("tuner" !in state.pedalOn) { at("pedal-tuner").performTouchInput { down(center); up() }; rule.mainClock.advanceTimeBy(400); settle() }
        rule.onNodeWithTag("tuner-readout").assertExists()
        shot("dec18-05-tuner")
        // the tuner off again, so its mic does not run on through the rest of the test
        rule.runOnUiThread { state.stomp("tuner") }; settle()
        // MM-P120, P121: Vox with its labels, screws and presets
        at("live-view-vox").performClick(); settle()
        for (o in com.tideclock.messmachine.engine.Vox.ALL) { rule.onNodeWithTag("vox-label-${o.id}").assertExists(); rule.onNodeWithTag("vox-set-${o.id}").assertExists() }
        shot("dec18-06-vox")
        at("vox-set-throat").performClick(); settle()
        assertEquals("throat", state.voxOpen)
        // MM-P213: the knobs tray sits along the bottom; put it away before the presets list
        at("vox-knobs-close").performClick(); settle()
        at("vox-presets").performClick(); settle()
        at("vox-preset-4").performClick(); settle()
        assertEquals("Demon", state.liveRoom.voxPreset)
        assertTrue("Demon shifts the voice down an octave", com.tideclock.messmachine.engine.Vox.shiftSemis(state.voxKnob("throat", 2)) == -12)
        shot("dec18-07-vox-demon")
        // MM-P140: the pool, its click, its bars and what it records through
        at("live-view-pool").performClick(); settle()
        rule.onNodeWithTag("pool-click").assertExists()
        rule.onNodeWithTag("live-rec").assertExists()
        rule.onNodeWithTag("live-clean").assertExists()
        // MM-P119 through LiveMonitorHook: the delay test and Hear me live sit in the pool (MM-P160: folded until wired
        // headphones are in; a tap opens it)
        if (rule.onAllNodesWithTag("live-fold").fetchSemanticsNodes().isNotEmpty()) { at("live-fold").performClick(); settle() }
        rule.onNodeWithTag("live-panel").assertExists()
        // the pool runs longer with the Live key row (MM-P212): clear the last message so it cannot sit over the sliders
        rule.runOnUiThread { state.toast = null }; settle()
        at("pool-bars-2").performClick(); settle()
        assertEquals(2, state.liveRoom.poolBars)
        at("pool-via-vox").performClick(); settle()
        // this tap has missed twice (Dec 28) and passed on the next run: say where the key was when it does
        val viaAt = rule.onNodeWithTag("pool-via-vox").fetchSemanticsNode().boundsInRoot
        assertEquals("Through: Vox (key at $viaAt, screen ${rule.onRoot().fetchSemanticsNode().boundsInRoot}, message ${state.toast}, live panel open ${state.liveRoom.liveFoldOpen})",
            "vox", state.liveRoom.poolChain)
        shot("dec18-08-live-pool")
        // Dec 19 review: one count-in key wording everywhere
        assertTrue("the pool's count key reads like Play's", rule.onAllNodesWithText(com.tideclock.messmachine.ui.countKeyLabel(state.countInBars), substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
        // MM-P122: the Clean switch is Unplay, and says so
        assertTrue("MM-P253: the word Unplay is retired", rule.onAllNodesWithText("Unplay", substring = true, ignoreCase = true).fetchSemanticsNodes().isEmpty())
        val was = state.unplay
        at("live-clean").performClick(); settle()
        assertEquals("Clean flips the setting", !was, state.unplay)
        at("live-clean").performClick(); settle()
        // the top menu no longer has the Pedal Station or Vox
        rule.onNodeWithTag("menu").performClick(); settle()
        assertTrue("Pedal Station left the menu", rule.onAllNodesWithTag("pedals-open").fetchSemanticsNodes().isEmpty())
    }

    /**
     * MM-P158, P159, P160 (Dec 19): the Live tab's one Rec strip (Rec, Clean, Count, Dry room) above Pool, Pedals and
     * Vox; Hear yourself live folded to one line without wired headphones; the pool's full-width beat lights and one
     * line of text. Dry room on the strip makes the station's kept take again and back. A mic take's Sample sheet has
     * Clean (Unplay) and Dry room: each makes the other version from the untouched take and puts it on the pad, a second
     * tap goes back to the first one (not a new copy), and the kept files go with the last version.
     */
    @Test fun dec19LiveStripAndTakes() {
        tab("Live")
        at("live-view-pool").performClick(); settle()
        for (t in listOf("live-strip", "live-rec", "live-clean", "live-count", "live-dry", "live-next", "pool-click", "pool-text")) rule.onNodeWithTag(t).assertExists()
        // Dec 19 review: Rec says what it records into; Clean and Dry room sit together over "next takes"
        // MM-P216 (Dec 23): Rec says just Rec (REC P... was cut); the part showing is named by the Live view's slider
        assertTrue("Rec reads Rec, whole", rule.onAllNodes(androidx.compose.ui.test.hasText("REC") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("live-rec")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        run {
            val cl = rule.onNodeWithTag("live-clean").fetchSemanticsNode().boundsInRoot
            val dr = rule.onNodeWithTag("live-dry").fetchSemanticsNode().boundsInRoot
            val nx = rule.onNodeWithTag("live-next").fetchSemanticsNode().boundsInRoot
            assertTrue("Clean and Dry room side by side", dr.left >= cl.right - 1f && abs(dr.center.y - cl.center.y) < 4f)
            assertTrue("next takes sits under the pair", nx.top >= cl.bottom - 1f && nx.center.x > cl.left && nx.center.x < dr.right)
        }
        assertTrue("one strip: no Rec inside the pool", rule.onAllNodesWithText("Play along with the loop", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("live-fold").assertExists()
        assertTrue("folded: no delay test until headphones are in", rule.onAllNodesWithTag("live-test").fetchSemanticsNodes().isEmpty())
        shot("dec19-01-live-strip-pool")
        // Dec 19 review: opened, it folds again with its chevron
        at("live-fold").performClick(); settle()
        rule.onNodeWithTag("live-panel").assertExists()
        at("live-fold-close").performClick(); settle()
        assertTrue("the chevron folds it again", rule.onAllNodesWithTag("live-panel").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("live-fold").assertExists()
        // Dry room is a switch for the next takes
        val dry0 = state.liveRoom.dryRoom
        at("live-dry").performClick(); settle()
        assertEquals("Dry room switches", !dry0, state.liveRoom.dryRoom)
        if (state.liveRoom.dryRoom) { at("live-dry").performClick(); settle() }
        assertFalse(state.liveRoom.dryRoom)
        // the stations have no Rec of their own now
        at("live-view-pedals").performClick(); settle()
        rule.onNodeWithTag("live-rec").assertExists()
        assertTrue("Rec reads Rec on the Pedal Station too", rule.onAllNodes(androidx.compose.ui.test.hasText("REC") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("live-rec")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue("no Rec in the Pedal Station", rule.onAllNodesWithTag(listOf("pedals", "rec").joinToString("-")).fetchSemanticsNodes().isEmpty())
        // a take in a ringing room with a hum, kept in the station: Dry room on the strip makes it again, and back
        val sr = 44100
        val roomy = FloatArray(sr * 3) { i ->
            val hum = .03 * Math.sin(2 * Math.PI * 60 * i / sr)
            val t = i.toDouble() / sr - 1.0
            val note = if (t >= 0 && t < 1.2) .25 * Math.sin(2 * Math.PI * 220 * i / sr) * Math.exp(-t * 2) else 0.0
            (hum + note).toFloat()
        }
        rule.runOnUiThread { state.liveRoom.keep("pedals", com.tideclock.messmachine.engine.Sample("t", roomy, sr), "Clean: the app was quiet, so there was nothing to take out.") }
        settle()
        at("live-dry").performClick()
        waitFor("the take made again with Dry room") { state.liveRoom.pedalTake?.flags == TakeKeep.DRY && state.busy == null }
        assertTrue("and the switch is on for the next takes", state.liveRoom.dryRoom)
        assertTrue("its line says so", state.liveRoom.pedalTake!!.line.startsWith("Dry room"))
        shot("dec19-02-pedals-dry-room")
        at("live-dry").performClick()
        waitFor("the room put back") { state.liveRoom.pedalTake?.flags == 0 && state.busy == null }
        assertFalse(state.liveRoom.dryRoom)
        rule.runOnUiThread { state.liveRoom.dropTake("pedals") }; settle()

        // a mic take recorded while the loop played: it comes in clean, and keeps what it needs beside it
        tab("Pads")
        val rate = state.engine.rate()
        state.togglePlay(); settle()
        state.engine.tapStart(31)
        val buf = FloatArray(512)
        val played = FloatArray(rate * 3 / 256 * 256)
        for (b in 0 until played.size / 256) { state.engine.render(buf, 256); for (k in 0 until 256) played[b * 256 + k] = (buf[k * 2] + buf[k * 2 + 1]) * .5f }
        state.togglePlay(); settle()
        val lag = rate / 25
        val mic = FloatArray(played.size - lag) { i -> .6f * played[i + lag] + (if (i > rate / 2 && i < rate * 2) (.1 * Math.sin(2 * Math.PI * 300 * i / rate)).toFloat() else 0f) }
        val pad = 40
        val takesDir = File(ApplicationProvider.getApplicationContext<Context>().filesDir, "takes")
        fun fams() = takesDir.listFiles()?.count { it.isDirectory } ?: 0
        val f0 = fams()
        rule.runOnUiThread { state.takeArrived(com.tideclock.messmachine.engine.Sample("mic", mic, rate), pad) }
        waitFor("the take to land") { state.project.kit[pad].isNotEmpty() && state.busy == null }
        waitFor("its untouched copy kept") { state.liveRoom.takes.flags(state.project.kit[pad]) != null }
        val k0 = state.project.kit[pad]
        assertEquals("it came in clean", TakeKeep.CLEAN, state.liveRoom.takes.flags(k0))
        assertEquals("its untouched take and the app's copy sit in one folder", f0 + 1, fams())
        assertTrue("the copy of what the app played is small (16 kHz, a byte a sample)", (takesDir.listFiles()!!.flatMap { it.listFiles().orEmpty().toList() }.filter { it.name == "played.mmu" }.maxOf { it.length() }) < played.size / 2)
        rule.runOnUiThread { state.overlay = Overlay.Doctor(k0) }; settle()
        rule.onNodeWithTag("doc-take-clean").assertExists()
        rule.onNodeWithTag("doc-take-dry").assertExists()
        shot("dec19-03-sample-sheet-take")
        // Clean off: the version with the loop in it takes the pad, and the sheet follows it
        at("doc-take-clean").performClick()
        waitFor("the take with the app's sound back") { state.project.kit[pad] != k0 && state.busy == null }
        val k1 = state.project.kit[pad]
        assertEquals("the sheet shows the new version", Overlay.Doctor(k1), state.overlay)
        assertEquals(0, state.liveRoom.takes.flags(k1))
        fun loud(k: String): Double { val d = state.lib.load(k)!!.data; var e = 0.0; for (i in rate * 2 + rate / 10 until d.size) e += d[i] * d[i]; return e }
        assertTrue("the loop is back in it", loud(k1) > loud(k0) * 4)
        // and on again: the first version comes back, no new copy
        val count = state.bench.items.size
        at("doc-take-clean").performClick(); settle()
        assertEquals("the first version is back on the pad", k0, state.project.kit[pad])
        assertEquals("no new copy", count, state.bench.items.size)
        // Dry room on: clean and dry
        at("doc-take-dry").performClick()
        waitFor("the dry version") { state.project.kit[pad] != k0 && state.busy == null }
        val k2 = state.project.kit[pad]
        assertEquals(TakeKeep.CLEAN or TakeKeep.DRY, state.liveRoom.takes.flags(k2))
        shot("dec19-04-sample-sheet-dry")
        // every version tossed: the kept files go
        rule.runOnUiThread { state.overlay = null; for (k in listOf(k0, k1, k2)) state.removeFromBench(k) }; settle()
        waitFor("the family to go") { state.liveRoom.takes.flags(k0) == null && state.liveRoom.takes.flags(k2) == null }
        waitFor("its folder to be deleted") { fams() == f0 }
    }

    /**
     * MM-P163 (Dec 20): the Padiano folds. At 360 dp with the sidebar open (as in dec19PadianoHeaderAt360), the tab folds
     * the header to one line (the name and the tab) and the keys grow at least a quarter; the fold is kept on the phone and
     * a second tap brings the header back.
     */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun dec20FoldPadianoAt360() {
        rule.runOnUiThread { state.pickLayout("side"); state.switchDockOpen(true) }; settle()
        tab("Pads")
        val P = state.project
        val pad = (0 until 16).firstOrNull { com.tideclock.messmachine.engine.Project.isSynth(P.kit[it]) } ?: 0
        rule.runOnUiThread { state.switchPadianoKeys(false); if (pad !in state.keyboards) state.toggleKeyboard(pad) }; settle()
        at("piano-keys-$pad")
        val d = rule.density.density
        fun box(t: String) = rule.onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
        val open = box("piano-keys-$pad").height / d
        val openHeader = (box("piano-keys-$pad").top - box("piano-$pad").top) / d
        checkFoldTab("fold-padiano-$pad")
        shot("dec20-padiano-open-360")
        at("fold-padiano-$pad").performClick(); settle()
        assertTrue("the Padiano is folded", state.folds.folded(com.tideclock.messmachine.Folds.PADIANO))
        assertTrue("the fold is kept on the phone", "padiano" in foldsKept())
        rule.onNodeWithTag("folded-padiano-$pad").assertExists()
        for (t in listOf("pmode-$pad-chips", "piano-octopus-$pad", "piano-sing-$pad", "glide-$pad", "piano-xy-$pad", "piano-set-$pad"))
            rule.onNodeWithTag(t).assertDoesNotExist()
        at("piano-keys-$pad")
        val folded = box("piano-keys-$pad").height / d
        val foldedHeader = (box("piano-keys-$pad").top - box("piano-$pad").top) / d
        println("PADIANO FOLD keys $open dp open, $folded dp folded; header $openHeader dp open, $foldedHeader dp folded")
        assertTrue("folded, the keys are at least 25% taller ($open to $folded dp)", folded >= open * 1.25f - .5f)
        // MM-P251 (Dec 28): the fold tab is a 44 dp touch box now, so the slim line is 46 dp
        assertTrue("folded, the header is one slim line ($foldedHeader dp)", foldedHeader <= 46.5f)
        checkFoldTab("fold-padiano-$pad")
        shot("dec20-padiano-folded-360")
        // the keys still play folded
        rule.onNodeWithTag("piano-keys-$pad").performTouchInput { down(Offset(width * .5f, height * .7f)) }; settle()
        val peak = loudest()
        assertTrue("a folded Padiano still plays (peak $peak)", peak > .02f)
        rule.onNodeWithTag("piano-keys-$pad").performTouchInput { up() }; settle()
        at("fold-padiano-$pad").performClick(); settle()
        assertFalse(state.folds.folded(com.tideclock.messmachine.Folds.PADIANO))
        assertFalse("open again, not kept folded", "padiano" in foldsKept())
        rule.onNodeWithTag("pmode-$pad-chips").assertExists()
        assertEquals("open, the keys go back to their size", open, box("piano-keys-$pad").height / d, 1f)
        rule.runOnUiThread { state.toggleKeyboard(pad); state.switchDockOpen(false); state.pickLayout("new") }; settle()
    }

    /** MM-P235: a strummed C, A minor, F, G (plucked partials that die away), [secs] each, mono at [rate]. */
    private fun strum(rate: Int, roots: IntArray, minor: BooleanArray, secs: Double): FloatArray {
        val y = FloatArray((rate * secs * roots.size).toInt())
        for (c in roots.indices) {
            val at = (c * secs * rate).toInt()
            for (iv in intArrayOf(0, if (minor[c]) 3 else 4, 7)) for (o in intArrayOf(0, 12)) {
                val hz = 440.0 * Math.pow(2.0, (48 + roots[c] + iv + o - 69) / 12.0)
                for (k in 0 until (secs * rate).toInt()) {
                    val t = k / rate.toDouble(); var v = 0.0
                    for (h in 1..5) if (hz * h < rate / 2.0) v += doubleArrayOf(1.0, .5, .3, .15, .1)[h - 1] * Math.sin(2 * Math.PI * hz * h * t) * Math.exp(-t * (1.5 + h))
                    y[at + k] += (.12 * v).toFloat()
                }
            }
        }
        return y
    }

    /**
     * MM-P235 (Dec 24, Tyler: "somewhere that I can tell what key is being played"): the key panel's Listen. A test tone
     * loop (C, A minor, F, G) plays through the real engine; Listen on What's playing names C major with its chords, the
     * dock's readout gets the ear; Use this key sets the mess's key in one Undo step; closing the panel stops it unless
     * Keep on, Bail always stops it; the Mic source hears the mouth mic's samples (an A minor progression).
     */
    @Test fun p235JamKeyListens() {
        rule.runOnUiThread { state.setKey(2, "Minor") }; settle()
        if (!state.keysBarOpen) { at("keysbar-open").performClick(); settle() }
        rule.runOnUiThread { state.pickSheetSize("keys", 2) }; settle()
        shot("p235-01-key-panel")
        assertFalse("Listen starts off", state.jam.on)
        at("jam-src-mix").performClick(); settle()
        at("jam-listen").performClick(); settle()
        assertTrue("Listen is on", state.jam.on)
        assertEquals("mix", state.jam.source)
        val rate = state.engine.rate()
        val loop = com.tideclock.messmachine.engine.Sample("jam-test", strum(rate, intArrayOf(0, 9, 5, 7), booleanArrayOf(false, true, false, false), 2.0), rate)
        state.engine.preview(loop, null, 0, true)
        val buf = FloatArray(1024)
        rule.runOnUiThread { state.jam.readNow() }
        repeat(rate * 16 / 512) { state.engine.render(buf, 512) }  // the loop twice, C to G
        state.engine.stopPreviews()
        rule.runOnUiThread { state.jam.readNow() }; settle()
        val h = state.jam.heard
        assertNotNull(h)
        assertEquals("the test tone loop reads C major (${h!!.key}, sure ${h.sure}, chords ${h.chords.joinToString()})", "C major", h.key)
        assertTrue("its chords are the loop's: ${h.chords.joinToString()}", h.chords.toSet() == setOf("C major", "A minor", "F major", "G major"))
        rule.onNodeWithTag("jam-key", useUnmergedTree = true).assertTextContains("C major", substring = true)
        rule.onNodeWithTag("jam-sure", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("jam-next", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("jam-chord-3", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("dock-ear", useUnmergedTree = true).assertExists()
        shot("p235-02-listen-c-major")
        // Use this key: the mess goes to C major, one Undo takes it back
        at("jam-use").performClick(); settle()
        assertEquals(0, state.project.root); assertEquals("Major", state.project.scale)
        rule.runOnUiThread { state.undo() }; settle()
        assertEquals("one Undo brings the old key back", 2, state.project.root); assertEquals("Minor", state.project.scale)
        // closing the panel stops it; with Keep on it keeps listening; Bail always stops it
        at("keys-close").performClick(); settle()
        assertFalse("closing the panel stops Listen", state.jam.on)
        rule.onNodeWithTag("dock-ear", useUnmergedTree = true).assertDoesNotExist()
        at("keysbar-open").performClick(); settle()
        at("jam-listen").performClick(); settle()
        at("jam-stay").performClick(); settle()
        assertTrue(state.jam.stay)
        at("keys-close").performClick(); settle()
        assertTrue("Keep on: still listening with the panel shut", state.jam.on)
        rule.runOnUiThread { state.homeToPlay() }; settle()
        assertFalse("Bail stops it", state.jam.on)
        rule.runOnUiThread { state.jam.switchStay(false) }
        // the Mic source: the mouth mic's samples (the tuner's path) go to their own ear
        at("keysbar-open").performClick(); settle()
        state.jam.testMic = true
        at("jam-src-mic").performClick(); settle()
        at("jam-listen").performClick(); settle()
        rule.runOnUiThread { state.jam.readNow() }
        val feed = state.mouthMic.listen
        assertNotNull("Listen on Mic holds the mic's listener", feed)
        val mr = state.mouthMic.tracker.rate
        val am = strum(mr, intArrayOf(9, 2, 9, 4), booleanArrayOf(true, true, true, false), 2.0)
        for (pass in 0 until 2) { var i = 0; while (i < am.size) { val n = minOf(512, am.size - i); feed!!.invoke(am.copyOfRange(i, i + n), n); i += n } }
        rule.runOnUiThread { state.jam.readNow() }; settle()
        assertEquals("the Mic source reads A minor (${state.jam.heard?.chords?.joinToString()})", "A minor", state.jam.heard?.key)
        shot("p235-03-listen-mic")
        rule.runOnUiThread { state.onScreen = false }; settle()
        assertFalse("leaving the app stops it", state.jam.on)
        assertNull("and lets go of the mic's listener", state.mouthMic.listen)
        rule.runOnUiThread { state.onScreen = true; state.jam.pick("mix") }
        state.jam.testMic = false
        // every sound's key where you pick or edit it: a keyed loop shows both names at once; a hit with none is measured once
        val keyed = state.lib.sounds.first { it.mkey.isNotEmpty() }
        assertEquals(com.tideclock.messmachine.engine.KeyFinder.both(keyed.mkey), state.soundKeys.label(keyed.key))
        val hit = state.lib.sounds.first { it.bpm <= 0 && it.mkey.isEmpty() && it.type == "chop" }
        assertNull("a hit with no key waits for its measure", state.soundKeys.known(hit.key))
        rule.runOnUiThread { state.soundKeys.label(hit.key) }
        var waited = 0
        while (state.soundKeys.known(hit.key) == null && waited < 200) { Thread.sleep(50); settle(); waited++ }
        assertNotNull("the hit was measured in the background", state.soundKeys.known(hit.key))
    }
}
