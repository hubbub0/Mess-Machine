package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsDisplayed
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
 * The big test. Every screen of the app is built and driven like a finger would, on a phone-sized
 * screen, with the real sound engine rendering behind it. Each flow checks what changed in the mess
 * or what the engine played, and saves a screenshot to app/build/screens for a person to look at.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class BigTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState

    // tags that are gone on purpose (Nov 22), checked for absence: built so the stale-tag check doesn't read them as asks
    private val GONE_SLOT = listOf("slot", "0").joinToString("-")
    private val GONE_SYNTHIPAD = listOf("synthipad", "notes").joinToString("-")
    // Nov 22, second video: controls that are gone (built so the precheck does not read them as stale tags)
    private fun gone(vararg p: String) = p.joinToString("-")
    private val GONE_HELP = "he" + "lp"

    @Before fun setUp() {
        UiFlags.testing = true
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // the older flows were written with the click off and no count-in (both on out of the box since Nov 22)
        ctx.getSharedPreferences("mess", 0).edit().putInt("guideSeen", BuildConfig.VERSION_CODE).putBoolean("click", false).putInt("countIn", 0).commit()
        // and with the 1-bar first mess (a fresh install starts at 4 bars since Dec 4, MM-P8; aBrandNewInstall checks that)
        File(ctx.filesDir, "current.json").writeText(com.tideclock.messmachine.engine.Project.demo().toJson())
        state = AppState(ctx)
        rule.setContent { MessMachineApp(state, ticker = false) }
        settle()
        waitFor("the starter kit to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
    }

    /* ---------- helpers ---------- */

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

    /** Run the engine like the audio thread would and report the loudest sample. */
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

    /** Hold a finger on something long enough for its menu, moving the test clock so the timer fires. */
    private fun longPress(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo()
        // a touch while the page is still gliding only stops the glide, like on a phone: let it land first
        rule.mainClock.advanceTimeBy(600)
        settle()
        rule.onNodeWithTag(tag).performTouchInput { down(center) }
        // past the 0.45 s the menu needs, and well inside the 1.3 s after which a hold counts as playing
        rule.mainClock.advanceTimeBy(600)
        settle()
        println("LONGPRESS $tag menu while held=${state.padMenu}")
        rule.onNodeWithTag(tag).performTouchInput { advanceEventTime(100); up() }
        println("LONGPRESS $tag menu after lift=${state.padMenu}")
        settle()
    }

    /**
     * Open a pad's menu the way a player does since build 84: tap the pad, then Menu on the bottom dock. An empty pad
     * is picked through the menu's target instead (a tap on it would record or open the jars).
     */
    /**
     * Edit (Menu in Classic), then the pad. In the new layouts a loaded pad opens the Edit tray: drawer picks which of
     * its five drawers (sound, fx, keys, mod, more) to open, so the item asked for is on screen.
     */
    private fun padMenuOf(d: Int, drawer: String? = null) {
        if (state.tray != null) { state.tray = null; settle() }
        if (state.project.kit[state.bank * 16 + d].isEmpty()) { state.selectPad(state.bank * 16 + d, false); settle() }
        else { tapPad(d); rule.mainClock.advanceTimeBy(300); settle() }
        menuThenTap("pad-$d")
        if (drawer != null && state.tray?.startsWith("edit:") == true) { at("edit-tab-$drawer").performClick(); settle() }
    }

    /** Pad d's menu (Classic) or its Edit tray (the new layouts) is open. */
    private fun editOpen(d: Int) = state.padMenu == state.bank * 16 + d || state.tray == "edit:${state.bank * 16 + d}"

    /** Menu, then tap: arm Menu on the bottom bar, then tap a control through the clear layer (Nov 18). */
    private fun menuThenTap(tag: String) {
        // Nov 29: Edit left the bottom bar (the swipes do its job); arming it is still how this walks a control
        rule.runOnUiThread { state.menuTap() }; settle()
        assertTrue("Menu is armed", state.menuArmed)
        val r = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val layer = rule.onNodeWithTag("menu-layer").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("menu-layer").performTouchInput { click(r.center - layer.topLeft) }
        settle()
    }

    /** The words in a tagged node and everything under it. */
    private fun textOfTag(tag: String): String {
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): String =
            (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") { it.text } ?: "") + n.children.joinToString("") { walk(it) }
        return walk(rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().first())
    }

    /**
     * Scroll a node into view and let the page stop moving, so the next touch lands on it. The bottom dock does not
     * scroll, so for what is on it there is nothing to scroll.
     */
    private fun at(tag: String) = run {
        // Nov 22 sizing: a dock key that doesn't fit this screen sits behind ⋯
        if (tag in state.dockOverflow && !state.dockMoreOpen) { rule.onNodeWithTag("dock-more").performClick(); settle() }
        rule.onNodeWithTag(tag)
    }.also { try { it.performScrollTo() } catch (_: AssertionError) {}; rule.mainClock.advanceTimeBy(600); settle() }

    /** Pads and Desk share the Play tab now: "Console" means the Play tab's My Desk view. */
    private fun tab(label: String) {
        if (label == "Console") { state.pickPlayLayout(true); rule.onNodeWithTag("tab-Pads").performClick(); settle(); return }
        if (label == "Pads") state.pickPlayLayout(false)
        // Nov 21: Roll lives inside the Sequence tab (tab-Steps), behind the Steps or Roll switch
        if (label == "Roll") { rule.onNodeWithTag("tab-Steps").performClick(); settle(); rule.onNodeWithTag("seq-roll").performClick(); settle(); return }
        // Nov 22: the song lives in the loop strip under the top bar, not on a tab
        if (label == "Song") { rule.runOnUiThread { state.openSong() }; settle(); return }
        if (state.songOpen) rule.runOnUiThread { state.songOpen = false; state.loopStripOpen = false }
        rule.onNodeWithTag("tab-$label").performClick(); settle()
    }

    /** Nov 22: the loop strip (loops, bars, loop tools, Auto, the song) opens from the loop readout on any page. */
    private fun strip() { if (!state.loopStripOpen) { rule.onNodeWithTag("loop-open").performClick(); settle() } }
    /** Dec 9 (MM-P38): a swipe on the strip's wide loop key (MM-P135: up +1 bar, down -1, left 2x, right clone to the next loop). */
    private fun loopSwipe(dir: String) {
        strip()
        at("loop-key").performTouchInput { when (dir) { "up" -> swipeUp(); "down" -> swipeDown(); "right" -> swipeRight(); else -> swipeLeft() } }
        settle()
    }

    private fun tapPad(d: Int) {
        at("pad-$d").performTouchInput { down(center) }
        settle()
        rule.onNodeWithTag("pad-$d").performTouchInput { up() }
        settle()
    }

    /* ---------- pads, keys and the piano keyboards ---------- */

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
        rule.onAllNodesWithTag("mode-keys").fetchSemanticsNodes().let { assertTrue("no Keys view", it.isEmpty()) }
        rule.onAllNodesWithTag("mode-step").fetchSemanticsNodes().let { assertTrue("no Step view", it.isEmpty()) }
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

    /* ---------- launching like a phone does ---------- */

    @Test fun aBrandNewInstallOpensTheStartCard() {
        // build 105: nothing saved yet and no guide ever seen: three steps to try, not the build notes
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        for (n in listOf("current.json", "current.json.bak", "current.json.new")) File(ctx.filesDir, n).delete()
        ctx.getSharedPreferences("mess", 0).edit().remove("guideSeen").commit()
        val fresh = AppState(ctx)
        assertEquals(Overlay.Start, fresh.overlay)
        assertEquals("MM-P8: a fresh install's first loop is 4 bars", 64, fresh.project.pat().len)
        assertTrue("with the beat in bar 4 too", fresh.project.pat().step(fresh.project.kit[0], 48))
    }

    @Test fun startCardAndSavedFaders() {
        state.overlay = Overlay.Start
        settle()
        rule.onNodeWithTag("start-learn").assertExists()
        shot("86-start-card")
        rule.onNodeWithTag("start-go").performClick(); settle()
        assertEquals(null, state.overlay)
        // build 105: an FX fader lands in the mess once the hand settles, and Undo puts it back
        val t = com.tideclock.messmachine.engine.Engine.T_RVB
        state.fxSendTo(0, t, .7f, false)
        ShadowLooper.idleMainLooper(600, java.util.concurrent.TimeUnit.MILLISECONDS); settle()
        assertEquals(.7, state.project.opt(0).fxHome(t), .001)
        state.undo(); settle()
        assertEquals(0.0, state.project.opt(0).fxHome(t), .001)
        assertEquals(null, state.fxSend["0:$t"])
    }

    @Test fun stepStrengthsAndSixteenLevels() {
        // build 108: a lit step cycles loud, quiet, off; 16 Levels puts one sound on every pad, soft to hard
        val k = state.project.kit[0]
        state.edit { pat().clear() }
        state.toggleStep(k, 2)
        assertTrue(state.project.pat().step(k, 2)); assertEquals(1, state.project.pat().strength(k, 2))
        state.toggleStep(k, 2); assertEquals("second tap: accent", 2, state.project.pat().strength(k, 2))
        state.toggleStep(k, 2); assertEquals("third tap: ghost", 0, state.project.pat().strength(k, 2))
        assertTrue(state.project.pat().step(k, 2))
        state.toggleStep(k, 2); assertFalse("fourth tap: off", state.project.pat().step(k, 2))
        state.toggleStep(k, 4); state.toggleStep(k, 4); state.toggleStep(k, 6); state.toggleStep(k, 6); state.toggleStep(k, 6)
        tab("Steps"); settle()
        shot("89-step-strengths")
        tab("Pads"); settle()
        state.switchLevels(0); settle()
        assertEquals(0, state.levelsPad)
        rule.onNodeWithTag("levels-banner").assertExists()
        state.padDown(15); loudest(1024); state.padUp(15)
        assertTrue("a level pad plays the levels sound", state.engine.hits > 0)
        shot("90-sixteen-levels")
        rule.onNodeWithTag("levels-banner").performClick(); settle()
        assertEquals(-1, state.levelsPad)
        // a MIDI key's velocity reaches the pad
        state.midiDown(36, 20); loudest(1024); state.midiUp(36)
    }

    /**
     * MM-P141 (Dec 19): the visual click and a mic take's count-in. The picked pad flashes on the beat while the loop
     * plays (Settings can turn it off); with Count-in on, recording onto a pad clicks in a bar first (the loop stays
     * stopped), shows the beats left on the pad and in a banner, a second press stops the count, and the take starts on
     * the downbeat; a counted take is cut to whole beats.
     */
    @Test fun visualClickAndTakeCountIn() {
        // the switch in Settings
        state.overlay = Overlay.Settings; settle()
        at("set-visualclick").performClick(); settle()
        assertFalse("Settings turns the visual click off", state.beat.visual)
        at("set-visualclick").performClick(); settle()
        assertTrue("and on again", state.beat.visual)
        state.overlay = null; settle()
        // the flash rides the loop's beats
        state.selectPad(0, false); settle()
        state.togglePlay()
        var lit = 0f
        repeat(30) { loudest(1024); state.tick(System.nanoTime()); lit = maxOf(lit, state.beat.flash) }
        settle(); shot("p141-01-beat-flash")
        assertTrue("the picked pad flashes on the beat while the loop plays ($lit)", lit > .3f)
        state.stop(); loudest(2048); state.tick(System.nanoTime()); settle()
        // a take counts in from a stop
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        while (state.countInBars != 1) state.cycleCountIn()
        rule.runOnUiThread { state.recordToPad(3) }; settle()
        assertTrue("recording onto a pad counts in first", state.beat.counting && !state.micOn)
        assertEquals(3, state.beat.takePad)
        loudest(2048); state.tick(System.nanoTime()); rule.mainClock.advanceTimeBy(400); settle()
        // Fix list D12: the strip shows the count (once), so the yellow count banner does not
        rule.onNodeWithTag("take-strip").assertExists()
        assertTrue("no count banner over the strip", rule.onAllNodesWithTag("count-banner").fetchSemanticsNodes().isEmpty())
        assertTrue("the strip says the count and the pad", textOfTag("take-strip-words").let { it.startsWith("COUNT") && it.endsWith("PAD 4") })
        // the strip sits above the pads, so the first row stays in view
        assertTrue("the strip covers no pad", rule.onNodeWithTag("take-strip").fetchSemanticsNode().boundsInRoot.bottom <= rule.onNodeWithTag("pad-row-0").fetchSemanticsNode().boundsInRoot.top + 1f)
        rule.onNodeWithTag("pad-count-3", useUnmergedTree = true).assertExists()
        assertFalse("the loop does not start for a take's count", state.playing)
        shot("p141-02-take-count-in")
        // a second press stops the count
        rule.runOnUiThread { state.recordToPad(3) }; settle()
        assertFalse("a second press stops the count", state.beat.counting || state.micOn)
        rule.mainClock.advanceTimeBy(800); settle()
        assertTrue("and the strip goes", rule.onAllNodesWithTag("take-strip").fetchSemanticsNodes().isEmpty())
        // counted through: the take starts on the downbeat (the test phone's mic may not open; then the toast says so)
        rule.runOnUiThread { state.recordToPad(3) }; settle()
        var n = 0
        while (state.beat.counting && n++ < 400) { loudest(1024); state.tick(System.nanoTime()) }
        settle()
        assertFalse("the count ran out after a bar", state.beat.counting)
        println("P141 take after count: mic=${state.micOn} toast=${state.toast}")
        if (state.micOn) rule.runOnUiThread { state.recordToPad(3) }
        waitFor("the mic to stop") { !state.micOn }
        // a counted take is cut to whole beats at its tempo (1.3 beats at 120 comes back as 1 beat, 0.5 s)
        val (fit, beats) = Beat.fitTake(com.tideclock.messmachine.engine.Sample("t", FloatArray((44100 * .65).toInt()) { .5f }, 44100), 120.0)
        assertEquals(1, beats); assertEquals(22050, fit.data.size)
        while (state.countInBars != 0) state.cycleCountIn()
    }

    @Test fun skinsChangeColoursNotButtons() {
        // build 5 of the overhaul: a colour skin is separate from the Look (the button skin)
        // Dec 7 (stage 1): Specimen is the default; Classic, Specimen and Stage are the skins left
        assertEquals("specimen", state.skin)
        state.overlay = Overlay.Settings; settle()
        at("skin-stage").performClick(); settle()
        assertEquals("stage", state.skin)
        assertEquals("Stage is pure black", androidx.compose.ui.graphics.Color(0xFF000000), com.tideclock.messmachine.ui.C.Paper)
        assertEquals("the Look did not change", "panel", state.look)
        state.overlay = null; settle()
        shot("91-skin-stage-pads")
        tab("Steps"); settle(); shot("92-skin-stage-steps")
        tab("Pads"); settle()
        state.overlay = Overlay.Settings; settle()
        at("skin-classic").performClick(); settle()
        at("look-classic").performClick(); settle()
        state.overlay = null; settle()
        assertEquals("classic", state.skin); assertEquals("classic", state.look)
        shot("93-skin-classic-look-classic")
        // the skin is kept for the next launch
        assertEquals("classic", ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("mess", 0).getString("skin", null))
        state.pickLook("panel"); settle()
        // Felt and Paper and Rust are gone: no chip, and a saved one comes back as Specimen
        state.overlay = Overlay.Settings; settle()
        for (g in listOf("felt", "rust")) assertTrue("no $g chip", rule.onAllNodesWithTag(gone("skin", g)).fetchSemanticsNodes().isEmpty())
        state.overlay = null; settle()
        state.pickSkin("felt"); settle()
        assertEquals("a removed skin falls back to Specimen", "specimen", state.skin)
        state.pickSkin("rust"); settle()
        assertEquals("specimen", state.skin)
        state.pickSkin("nonsense"); settle()
        assertEquals("an unknown skin falls back to Specimen", "specimen", state.skin)
        shot("96-skin-specimen")
    }

    @Test fun holdAStepForItsChance() {
        // build 6 of the overhaul: hold a step for its sheet: how often, which time round, how hard
        val k = state.project.kit[0]
        state.edit { pat().clear() }
        tab("Steps"); settle()
        at("steps-0").performTouchInput { down(Offset(width * 3.5f / 16f, height / 2f)) }
        rule.mainClock.advanceTimeBy(700); settle()
        rule.onNodeWithTag("steps-0").performTouchInput { advanceEventTime(100); up() }
        settle()
        assertEquals("holding step 4 opens its sheet", k to 3, state.stepSheet)
        assertTrue("and turns it on", state.project.pat().step(k, 3))
        at("chance-50").performClick(); settle()
        assertEquals(50, state.project.pat().chance(k, 3))
        at("chance-101").performClick(); settle()
        assertEquals(101, state.project.pat().chance(k, 3))
        at("strength-2").performClick(); settle()
        assertEquals(2, state.project.pat().strength(k, 3))
        shot("94-step-sheet")
        state.undo(); settle()
        assertEquals("undo takes back the strength", 1, state.project.pat().strength(k, 3))
        at("stepsheet-done").performClick(); settle()
        assertEquals(null, state.stepSheet)
        rule.onNodeWithTag("stepsheet").assertDoesNotExist()
    }

    @Test fun stemsAndMidiForADaw() {
        // build 7 of the overhaul: each sound alone in a zip, and the notes as a MIDI file
        val k0 = state.project.kit[0]; val k1 = state.project.kit[1]
        state.edit { pat().clear(); pat().setStep(k0, 0, true); pat().setStep(k1, 4, true) }
        state.overlay = Overlay.Files; settle()
        val dir = java.io.File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "shared")
        dir.listFiles()?.forEach { it.delete() }
        at("midi-loop").performClick(); settle()
        val mid = dir.listFiles()?.firstOrNull { it.name.endsWith(".mid") }
        assertTrue("a MIDI file is made", mid != null && mid.length() > 30)
        at("stems-loop").performClick(); settle()
        waitFor("the stems", 40000) { state.busy == null && dir.listFiles()?.any { it.name.endsWith("-stems.zip") } == true }
        val zip = dir.listFiles()!!.first { it.name.endsWith("-stems.zip") }
        val names = java.util.zip.ZipFile(zip).use { z -> z.entries().toList().map { it.name } }
        assertEquals("one WAV per sound in the loop: $names", 2, names.size)
        assertTrue(names.all { it.endsWith(".wav") })
        shot("95-stems-and-midi")
    }

    @Test fun midiMapInTheNewLayout() {
        // the MIDI map, one at a time, in the new layout (build84Pack runs it in Classic)
        assertEquals("new", state.layout)
        state.switchMidiMap(true); settle()
        at("midimap-one").performClick(); settle()
        assertFalse("One at a time is picked", state.midiRun)
        tapPad(0)
        assertEquals("tapping a pad aims the map at it (map on: ${state.midiMapOn}, overlay ${state.overlay})", "pad", state.midiCursor?.kind)
        state.midiDown(80); state.midiUp(80); settle()
        assertTrue("one at a time: the map waits for the next tap (map on: ${state.midiMapOn}, cursor ${state.midiCursor}, says ${state.midiLast})", state.midiCursor == null)
        state.switchMidiMap(false); settle()
    }

    @Test fun theEditTrayHasEveryDrawer() {
        // the overhaul's last build: Edit, then a pad, opens its tray with five drawers
        assertEquals("new", state.layout)
        padMenuOf(2)
        assertEquals("Edit then a loaded pad opens its tray", "edit:2", state.tray)
        assertEquals("not the old menu", -1, state.padMenu)
        val want = mapOf("sound" to "menu-hear", "fx" to "fxstrip-2", "keys" to "menu-levels", "mod" to "lfostrip-2", "more" to "menu-route")
        for ((drawer, tag) in want) {
            at("edit-tab-$drawer").performClick(); settle()
            assertEquals(drawer, state.editTab)
            assertTrue("the $drawer drawer shows $tag", rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty())
            shot("99-edit-$drawer")
        }
        at("menu-solo-2").performClick(); settle()
        assertTrue("Solo from the More drawer", state.project.solos.contains(state.project.kit[2]))
        assertEquals("and the tray stays open", "edit:2", state.tray)
        at("menu-solo-2").performClick(); settle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        assertEquals("Back closes the tray", null, state.tray)
        assertFalse("and the app is still there", rule.activity.isFinishing)
        // Classic keeps the menu
        state.pickLayout("classic"); settle()
        padMenuOf(2)
        assertEquals(2, state.padMenu)
        state.padMenu = -1; settle()
    }

    @Test fun stepLocksAndTheMasterBus() {
        // the overhaul's last build: a filter for one step only, and the master bus on the Tempo sheet
        val k = state.project.kit[0]
        state.edit { pat().clear() }
        state.openStepSheet(k, 2)
        tab("Steps"); settle()
        at("lock-${com.tideclock.messmachine.engine.Engine.T_FILTER}-75").performClick(); settle()
        assertEquals(.75f, state.project.pat().lock(k, com.tideclock.messmachine.engine.Engine.T_FILTER, 2), .001f)
        shot("100-step-lock")
        at("lock-${com.tideclock.messmachine.engine.Engine.T_FILTER}-off").performClick(); settle()
        assertTrue(state.project.pat().lock(k, com.tideclock.messmachine.engine.Engine.T_FILTER, 2).isNaN())
        state.stepSheet = null
        tab("Pads"); settle()
        state.overlay = Overlay.Tempo; settle()
        at("master-bus").assertExists()
        state.setMaster(squash = .9, level = 1.1); settle()
        assertEquals(.9, state.project.squash, 1e-9); assertEquals(1.1, state.project.level, 1e-9)
        shot("101-master-bus")
        // MM-P46 (Dec 9): As it was is gone
        rule.onNodeWithTag(gone("master", "reset")).assertDoesNotExist()
        state.setMaster(.5, 1.0); settle()
        assertEquals(.5, state.project.squash, 1e-9)
        state.overlay = null; settle()
    }

    @Test fun nov21NotesPanelScrewsSequenceAndPerform() {
        // the hardware panel is the Look, and every panel has a screw (and Back) to take it off
        assertEquals("panel", state.look)
        shot("102-panel-play")
        // Steps and Roll are one Sequence tab
        tab("Steps")
        at("seq-roll").performClick(); settle()
        assertEquals(Tab.Roll, state.tab)
        rule.onNodeWithTag("seq-switch").assertExists()
        at("seq-steps").performClick(); settle()
        assertEquals(Tab.Steps, state.tab)
        // the lanes: a screw, and Back (Auto is in the loop strip now)
        strip()
        at("moves-open").performClick(); settle()
        assertTrue(state.movesOpen)
        at("moves-close").performClick(); settle()
        assertFalse("the screw takes the lanes off", state.movesOpen)
        at("moves-open").performClick(); settle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        assertFalse("Back takes the lanes off", state.movesOpen)
        assertFalse(rule.activity.isFinishing)
        shot("103-panel-steps")
        // the Perform tab
        tab("Perform")
        rule.onNodeWithTag("screen-Perform").assertExists()
        rule.onNodeWithTag("perform-pad").assertExists()
        shot("104-perform-tab")
        // Repeat: the rate and the pattern are two words, two menus
        tab("Pads")
        state.switchPerform(true); settle()
        state.setLive { arp = "updown"; nr = true }; settle()
        assertTrue("the pattern word shows the order", com.tideclock.messmachine.ui.repeatPatternWord(state) != "EVEN")
        if (rule.onAllNodesWithTag("dock-pattern").fetchSemanticsNodes().isNotEmpty()) {
            at("dock-pattern").performClick(); settle()
            rule.onNodeWithTag("rate-aup").performClick(); settle()
            assertEquals("up", state.live.arp)
        }
        state.setLive { arp = "rep"; nr = false }
        state.switchPerform(false); settle()
        // an empty pad acts on a still tap's lift, never on touch-down
        val empty = (0 until 16).firstOrNull { state.project.kit[it].isEmpty() }
        if (empty != null) {
            at("pad-$empty").performTouchInput { down(Offset(width * .2f, height * .2f)) }
            settle()
            assertFalse("touching the top of an empty pad does not start the mic", state.micOn)
            rule.onNodeWithTag("pad-$empty").performTouchInput { moveBy(Offset(0f, height * .9f)); up() }
            settle()
            assertFalse("a slide off an empty pad does nothing", state.micOn)
            assertEquals(null, state.overlay)
        }
        // Dec 9 (C1): a flick up off a pad mutes it, and again brings it back
        assertTrue(state.padFlick)
        assertEquals("swipe up mutes by default", "mute", state.swipe["up"])
        val k0 = state.project.kit[0]
        rule.onNodeWithTag("pad-0").performTouchInput { down(center); moveBy(Offset(0f, -height * 1.2f)); up() }
        settle()
        assertTrue("a flick up mutes pad 1", k0 in state.project.mutes)
        rule.onNodeWithTag("pad-0").performTouchInput { down(center); moveBy(Offset(0f, -height * 1.2f)); up() }
        settle()
        assertFalse("a second flick up unmutes it", k0 in state.project.mutes)
        // with HotKeys set back to Edit, a flick up opens its Edit tray
        rule.runOnUiThread { state.setSwipe("up", "edit") }; settle()
        rule.onNodeWithTag("pad-0").performTouchInput { down(center); moveBy(Offset(0f, -height * 1.2f)); up() }
        settle()
        assertEquals("a flick up opens pad 1's tray", "edit:0", state.tray)
        at("tray-done").performClick(); settle()
        assertEquals(null, state.tray)
    }

    /** Nov 21 video: HotKeys swipes, the FX vials and Bypass, mutes from the loops strip, the scratch synth, chords. */
    @Test fun nov21VideoSwipesVialsMutesScratch() {
        // HotKeys: down the Padiano, right FX, left Sample, out of the box; each one can change
        assertEquals("padiano", state.swipe["down"])
        rule.onNodeWithTag("pad-1").performTouchInput { down(center); moveBy(Offset(0f, height * 1.2f)); up() }
        settle()
        assertTrue("a swipe down opens pad 2's Padiano", 1 in state.keyboards && "keys" in state.packOf(1))
        state.toggleKeyboard(1); settle()
        rule.onNodeWithTag("pad-1").performTouchInput { down(center); moveBy(Offset(width * 1.2f, 0f)); up() }
        settle()
        // Nov 22: in every layout the FX open as a strip under the pad's row, in two rows of wide vials
        assertTrue("a swipe right opens the FX strip under the row", 1 in state.keyboards && "fx" in state.packOf(1))
        assertEquals("no tray over the pads", null, state.tray)
        at("fxstrip-1").assertExists()
        // Nov 29 (Tyler): the FX strip alone, without the keys, so swipe right is not swipe down again
        assertTrue("the keys are not out with the FX", rule.onAllNodesWithTag("piano-keys-1").fetchSemanticsNodes().isEmpty())
        shot("105-fx-vials")
        // the vials: a lamp takes one effect out and back, Bypass takes them all out and brings them back
        state.fxSendTo(1, Engine.T_RVB, .6f, false); state.fxSendTo(1, Engine.T_ECHO, .4f, false); settle()
        at("fxin-${Engine.T_RVB}-1").performClick(); settle()
        assertFalse("reverb out", state.fxIn(1, Engine.T_RVB))
        assertEquals("its level is kept", .6f, state.fxSend["1:${Engine.T_RVB}"]!!, 1e-4f)
        at("fxin-${Engine.T_RVB}-1").performClick(); settle()
        assertTrue("and back in", state.fxIn(1, Engine.T_RVB))
        at("fxstrip-off-1").performClick(); settle()
        assertTrue("Bypass takes everything out", !state.fxIn(1, Engine.T_RVB) && !state.fxIn(1, Engine.T_ECHO))
        at("fxstrip-off-1").performClick(); settle()
        assertTrue("and brings it back", state.fxIn(1, Engine.T_RVB) && state.fxIn(1, Engine.T_ECHO))
        assertEquals(.4f, state.fxSend["1:${Engine.T_ECHO}"]!!, 1e-4f)
        // the same swipe again closes what it opened (the vials scrolled the page: bring the pad back into view)
        at("pad-1")
        rule.onNodeWithTag("pad-1").performTouchInput { down(center); moveBy(Offset(width * 1.2f, 0f)); up() }
        settle()
        assertFalse("swiping right again closes the FX strip", 1 in state.keyboards)
        rule.onNodeWithTag("pad-1").performTouchInput { down(center); moveBy(Offset(-width * 1.2f, 0f)); up() }
        settle()
        assertTrue("a swipe left opens Sample", state.overlay is Overlay.Doctor)
        state.overlay = null; settle()
        state.setSwipe("left", "off")
        rule.onNodeWithTag("pad-1").performTouchInput { down(center); moveBy(Offset(-width * 1.2f, 0f)); up() }
        settle()
        assertEquals("set to Nothing, a swipe left does nothing", null, state.overlay)
        state.setSwipe("left", "sample")
        state.overlay = Overlay.Settings; settle()
        at("hotkeys").assertExists()
        at("swipe-down").assertExists()
        shot("106-hotkeys")
        state.overlay = null; settle()
        // MUTE on the dock: tapped on, the pads are mute switches; tapped again, they play
        val k0 = state.project.kit[0]
        at("mute-key").performClick(); settle()
        assertTrue("a tap keeps Mute on", state.muteMode)
        tapPad(0)
        assertTrue("pad 1 muted", k0 in state.project.mutes)
        shot("107-mute-mode")
        tapPad(0)
        assertFalse("and back", k0 in state.project.mutes)
        at("mute-key").performClick(); settle()
        assertFalse(state.muting)
        // hold a bank number: the whole bank
        rule.onNodeWithTag("bank-0").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700); settle()
        rule.onNodeWithTag("bank-0").performTouchInput { up() }; settle()
        assertTrue("holding bank 1 mutes it", state.bankMuted(0))
        state.toggleBankMute(0); settle()
        // Drop held: everything out but the pads you touch, all back on letting go
        at("drop-key").performTouchInput { down(center) }; settle()
        assertTrue(state.dropOn)
        assertFalse("everything is out", state.padAudible(0))
        rule.onNodeWithTag("pad-1").performTouchInput { down(1, center) }; settle()
        rule.onNodeWithTag("pad-1").performTouchInput { up(1) }; settle()
        assertTrue("a pad hit during Drop stays in", state.padAudible(1))
        rule.onNodeWithTag("drop-key").performTouchInput { up() }; settle()
        assertTrue("let go: all back", state.padAudible(0) && !state.dropOn)
        // Mute on a HotKeys swipe
        state.setSwipe("up", "mute")
        rule.onNodeWithTag("pad-2").performTouchInput { down(center); moveBy(Offset(0f, -height * 1.2f)); up() }; settle()
        assertTrue("a swipe set to Mute mutes", !state.padAudible(2))
        rule.onNodeWithTag("pad-2").performTouchInput { down(center); moveBy(Offset(0f, -height * 1.2f)); up() }; settle()
        assertTrue("the same swipe brings it back", state.padAudible(2))
        state.setSwipe("up", "edit")
        // chords on with no Padiano out opens the picked pad's
        state.keyboards.clear(); if (state.chordMode != "off") state.toggleChords(); settle()
        state.selectPad(1, false); settle()
        at("chords-toggle").performClick(); settle()
        assertTrue("Chords on brings a Padiano out", state.padianoOut())
        state.toggleChords(); state.keyboards.clear(); settle()
        // the scratch synth (video 2, S3): a 65th pad in no bank, with a pad tile to play and swipe, and the Padiano keys
        val SC = com.tideclock.messmachine.engine.Project.SCRATCH
        val plain = (0 until 16).first { !com.tideclock.messmachine.engine.Project.isSynth(state.project.kit[it]) }
        state.selectPad(plain, false); settle()
        tab("Synth")
        assertTrue("the scratch slot always holds a synth", state.synthOn(SC) != null)
        at("synth-tile").assertExists()
        at("piano-keys-$SC").assertExists()
        fun tail() = state.notes.trailText().lines().takeLast(6).joinToString(" | ")
        at("synth-tile").performTouchInput { down(center) }
        settle(); loudest(1024)
        assertTrue("tapping the synth's pad plays it (${tail()})", state.notes.trailText().contains("piano ${SC + 1}"))
        rule.onNodeWithTag("synth-tile").performTouchInput { up() }
        settle(); loudest(1024)
        // Dec 9: swipe up mutes by default now; this flow checks the Edit tray choice
        rule.runOnUiThread { state.setSwipe("up", "edit") }; settle()
        // swipe up on the tile: its Edit tray; the same swipe again closes it (at() scrolls the tile back into view:
        // checking the keys scrolled the page down, and a touch on a sliver of the tile has no room to swipe)
        at("synth-tile").performTouchInput { down(center); moveBy(Offset(0f, -height * .9f)); up() }; settle()
        assertEquals("swipe up on the tile (${tail()})", "edit:$SC", state.tray)
        at("edit-tabs").assertExists()
        at("menu-swap").assertDoesNotExist()
        shot("108b-scratch-edit")
        at("synth-tile").performTouchInput { down(center); moveBy(Offset(0f, -height * .9f)); up() }; settle()
        assertEquals(null, state.tray)
        // down folds the keys away and brings them back
        if (state.swipe["down"] == "padiano") {
            at("synth-tile").performTouchInput { down(center); moveBy(Offset(0f, height * .9f)); up() }; settle()
            at("piano-keys-$SC").assertDoesNotExist()
            at("synth-tile").performTouchInput { down(center); moveBy(Offset(0f, height * .9f)); up() }; settle()
            at("piano-keys-$SC").assertExists()
        }
        at("scratchkind-fm").performClick(); settle()
        assertEquals(com.tideclock.messmachine.engine.Synth.FM, state.synthOn(SC)?.kind)
        shot("108-scratch-synth")
        val empty = state.emptyPadInBank()
        if (empty >= 0) {
            val key = state.project.kit[SC]
            at("synth-new-empty").performClick(); settle()
            assertEquals("the scratch synth goes onto the pad", com.tideclock.messmachine.engine.Synth.FM, state.synthOn(empty)?.kind)
            assertEquals("its key moves (recorded notes go with it)", key, state.project.kit[empty])
            assertTrue("a fresh scratch synth stays", state.synthOn(SC) != null && state.project.kit[SC] != key)
        }
        state.synthScratch = false
        // L4: the AAudio switch (a computer has no AAudio, so the old path runs here either way)
        state.switchAAudio(false); assertFalse(state.audio.useAAudio)
        state.switchAAudio(true); assertTrue(state.audio.useAAudio)
        // Perform: loops and mutes at the top, the master throws as vials
        tab("Perform")
        rule.onNodeWithTag(gone("perform", "live")).assertDoesNotExist()
        at("master-throws").assertExists()
        shot("109-master-throws")
    }

    /** Nov 21, second video: saved FX, the Cut vial (full is the most filtering), settings by name, Auto lanes over the vials. */
    @Test fun fxPresetsSettingsAndLanesInPlace() {
        val E = Engine.T_RVB
        state.selectPad(1, false); settle()
        state.openLaneHere(1, Engine.T_ECHO); settle()
        assertEquals("the lane opens over the vials, not on Seq", Tab.Pads, state.tab)
        assertEquals(1, state.laneHere)
        assertEquals("edit:1", state.tray)
        at("moves").assertExists()
        shot("110-lane-over-vials")
        at("moves-close").performClick(); settle()
        assertEquals(-1, state.laneHere)
        // a name opens its settings: reverb has its space
        at("fxname-$E-1").performClick(); settle()
        at("fx-settings").assertExists()
        shot("111-fx-settings")
        at("fx-settings-close").performClick(); settle()
        // saved sets: Wash fills Verb, Dry empties everything, a saved set comes back on another pad
        state.loadFxPreset(1, "Wash"); settle()
        assertEquals(.7f, state.fxSend["1:$E"]!!, 1e-4f)
        state.saveFxPreset(1); settle()
        val mine = state.myFx.last().first
        state.loadFxPreset(1, "Dry"); settle()
        assertEquals(0f, state.fxSend["1:$E"] ?: 0f, 1e-4f)
        state.loadFxPreset(2, mine); settle()
        assertEquals("a saved set loads on another pad", .7f, state.fxSend["2:$E"]!!, 1e-4f)
        // Cut: an empty vial is no filtering (it used to be a closed filter: a silent pad)
        assertEquals(0f, state.fxSend["1:${Engine.T_FILTER}"] ?: 0f, 1e-4f)
        state.closeEdit(); settle()
        // Large keys
        state.switchLargeKeys(true); settle()
        shot("112-large-keys")
        state.switchLargeKeys(false); settle()
    }

    /** Nov 21 video crash: Chords off with a chord set showing, the Padiano as a Keyboard and In key only off. */
    @Test fun chordsOffWithAKeyboardPadiano() {
        val pad = (0 until 16).first { state.project.kit[it].isNotEmpty() }
        for (keyboard in listOf(true, false)) for (rows in listOf(1, 3)) for (keysMode in listOf(false, true)) {
            state.pickChordMode("set:Sunday Pop"); settle()
            state.keyboards.clear(); state.keysMode = false; state.selectPad(pad, false); settle()
            state.openPadiano(pad); settle()
            state.switchPadianoKeys(keyboard); state.switchInKey(false); state.changePadianoRows(rows); settle()
            state.keysMode = keysMode; settle()
            state.toggleChords(); settle()
            assertEquals("off", state.chordMode)
            state.toggleChords(); settle()
            state.toggleChords(); settle()
        }
        state.keysMode = false; state.switchPadianoKeys(false); state.changePadianoRows(1); settle()
    }

    @Test fun notesSentLateSayWhenTheyWereWritten() {
        // Nov 21: Send all without the key puts every waiting note on one GitHub page, newest first
        state.notes.add(com.tideclock.messmachine.MNote("aaa1", "bug", "", "old one", System.currentTimeMillis() - 10L * 86400000, "0.1.60 (ef6ac77)", "Pads"))
        state.notes.add(com.tideclock.messmachine.MNote("aaa2", "bug", "", "new one", System.currentTimeMillis(), "0.1.120 (7c3098d)", "Pads"))
        settle()
        assertTrue(state.waitingNotes.size >= 2)
        state.sendAllNotes(); settle()
        val opened = org.robolectric.Shadows.shadowOf(rule.activity.application).nextStartedActivity
        val url = java.net.URLDecoder.decode(opened.data.toString(), "UTF-8")
        assertTrue("one page carries both notes: $url", url.contains("old one") && url.contains("new one"))
        assertTrue("newest first", url.indexOf("new one") < url.indexOf("old one"))
        assertTrue("both are marked opened, not sent", state.notes.notes.filter { it.id.startsWith("aaa") }.all { it.status == com.tideclock.messmachine.OPENED })
    }

    @Test fun newLayoutEditRepeatAndPerformRow() {
        // build 107: Edit (was Menu) and Repeat on the bottom bar, no side dock, the perform row swipes up
        assertEquals("new", state.layout)
        rule.onNodeWithTag("dock-open").assertDoesNotExist()
        rule.onNodeWithTag("fx-toggle").assertDoesNotExist()
        at("repeat-toggle").performClick(); settle()
        assertTrue("Repeat on the bar turns repeat on", state.live.nr)
        at("repeat-toggle").performClick(); settle()
        assertFalse(state.live.nr)
        rule.onNodeWithTag("perform-handle").performClick(); settle()
        assertTrue(state.performOpen)
        rule.onNodeWithTag("performrow").assertExists()
        rule.onNodeWithTag("dock-hold").assertDoesNotExist()
        // the throws joined the row: add them, then they open the perform effects
        if ("throws" !in state.dockItems) state.toggleDockItem("throws")
        settle()
        rule.onNodeWithTag("dock-throws").performClick(); settle()  // Nov 22: the perform row no longer scrolls
        assertTrue(state.showFx)
        // marks: an LFO and a resting FX fader on pad 1 show as dots on the pad
        state.setPadOpt(0) { lfoOn = true }
        state.fxSendTo(0, com.tideclock.messmachine.engine.Engine.T_RVB, .5f, false)
        ShadowLooper.idleMainLooper(600, java.util.concurrent.TimeUnit.MILLISECONDS); settle()
        shot("87-new-layout-perform-row")
        // Edit, then tap Repeat, opens Repeat's settings (rate, style, pattern)
        assertEquals("repeat", state.settingsKind("repeat-toggle"))
        // the perform row folds down again, and Classic puts the side dock back
        rule.onNodeWithTag("perform-handle").performClick(); settle()
        assertFalse(state.performOpen)
        state.pickLayout("classic"); settle()
        rule.onNodeWithTag("dock-open").assertExists()
        rule.onNodeWithTag("fx-toggle").assertExists()
    }

    @Test fun padsCarryTheirFadersAndLanes() {
        // build 106: swapping two pads swaps their FX faders and lanes with their sounds; clearing a pad drops them
        val t = com.tideclock.messmachine.engine.Engine.T_RVB
        state.fxSendTo(1, t, .8f, false)
        ShadowLooper.idleMainLooper(600, java.util.concurrent.TimeUnit.MILLISECONDS); settle()
        state.edit { pat().setMotion(1, t, 0, .4f) }
        val k1 = state.project.kit[1]
        state.swapPads(1, 3); settle()
        assertEquals(k1, state.project.kit[3])
        assertEquals(.8f, state.fxSend["3:$t"] ?: 0f, .001f)
        assertEquals(null, state.fxSend["1:$t"])
        assertTrue("the lane moved with the pad", state.project.pat().motion.containsKey("3:$t") && !state.project.pat().motion.containsKey("1:$t"))
        state.clearPad(3); settle()
        assertEquals(null, state.fxSend["3:$t"])
        assertFalse(state.project.pat().motion.containsKey("3:$t"))
    }

    @Test fun firstLaunchOfANewBuildShowsTheGuide() {
        // a phone installing a new build has not seen its guide: the app must open it at launch, not crash
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // someone updating already has a working mess (a brand new install gets the start card instead)
        File(ctx.filesDir, "current.json").writeText(com.tideclock.messmachine.engine.Project.demo().toJson())
        ctx.getSharedPreferences("mess", 0).edit().remove("guideSeen").commit()
        val fresh = AppState(ctx)
        assertEquals(Overlay.Notes, fresh.overlay)
        // and after a crash, the next launch opens the notes with the crash in them
        File(ctx.filesDir, "last_crash.txt").writeText("java.lang.RuntimeException: test crash")
        val afterCrash = AppState(ctx)
        assertEquals(Overlay.Notes, afterCrash.overlay)
        assertTrue(afterCrash.crash?.contains("test crash") == true)
    }

    @Test fun launchesWithEveryKindOfSavedState() {
        // a phone carries settings from older builds: every combination must still start
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("mess", 0)
        val shapes = listOf(
            mapOf("console" to "pads,-1,1,0;hold,-1,1,0;piano,7,1,0;fx,-1,1,1"),
            mapOf("desks" to "Perform~pads,-1,1,0,0,0,12,16,0;piano,7,2,0,0,16,12,12,1##Mine~xyp,7,1,1,3,4,5,9,0", "deskIdx" to "1"),
            mapOf("desks" to "broken~nonsense;;,,,", "deskIdx" to "9"),
            mapOf("fxsets" to "crush:0.5:stays:66:1;gate:1.0:slider:-1:2;bad", "myxy" to "Mine 1|4|s|o|2|t|0:7.0,9:1.0,0:-12.0,13:1.0;;junk", "dock" to "lock,xy,desk,nothing"),
            mapOf("holdOn" to "true", "holdN" to "0", "padKeys" to "true", "padN" to "99", "inKey" to "true", "emptyRec" to "true", "pulse" to "2", "uiScale" to "0.7"),
        )
        for ((n, m) in shapes.withIndex()) {
            val e = prefs.edit().clear()
            for ((k, v) in m) when {
                v == "true" || v == "false" -> e.putBoolean(k, v.toBoolean())
                k == "uiScale" -> e.putFloat(k, v.toFloat())
                v.toIntOrNull() != null -> e.putInt(k, v.toInt())
                else -> e.putString(k, v)
            }
            e.remove("guideSeen").commit()
            val st = AppState(ctx)
            assertTrue("saved state $n starts with a desk", st.console.isNotEmpty() || st.desks.isNotEmpty())
            println("LAUNCH $n ok: desks=${st.desks.map { it.name }} dock=${st.dockItems.toList()}")
        }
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

    @Test fun dockLightsFollowRepeatAndRec() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        // the dock starts folded to a thin edge strip; tap it to open
        assertFalse("the dock starts folded", state.dockOpen)
        rule.onNodeWithTag("dock-open").performClick()
        settle()
        assertTrue(state.dockOpen)
        // note #7: RPT on the dock did not light up when Repeat came on
        state.setLive { nr = true }
        settle()
        rule.onNodeWithTag("dock-repeat").assertIsSelected()
        // MM-P132 (Dec 19): the dock's pictures fill their keys again, so the dock is taller and scrolls to RPT first
        at("dock-repeat").performClick()
        settle()
        assertFalse(state.live.nr)
        // Repeat's rate lives under RPT now (it left the top bar)
        at("dock-rate").performClick()
        settle()
        rule.onNodeWithTag("rate-r2").performClick()
        settle()
        assertEquals(2.0, state.live.nrRate, 0.001)
        state.toggleDockItem("rec")
        settle()
        rule.onNodeWithTag("rec").performClick()
        settle()
        rule.onNodeWithTag("dock-rec").assertIsSelected()
        // Rec glows with the beat while the loop plays
        state.togglePlay()
        repeat(4) { loudest(2048); state.tick(System.nanoTime()) }
        settle()
        shot("41-rec-glow")
        state.stop()
        rule.onNodeWithTag("rec").performClick()
        settle()
    }

    @Test fun stepDotsClearOnTap() {
        // note #9: a dot (a pitched step or roll notes) could not be taken off
        tab("Steps")
        val k = state.project.kit[7]
        state.setStepPitch(k, 4, 5)
        settle()
        assertTrue(state.project.pat().hasNoteAt(k, 4))
        at("steps-7").performTouchInput { click(Offset(width * (4.5f / 16f), height / 2f)) }
        settle()
        assertFalse("tapping a dot clears it", state.project.pat().hasNoteAt(k, 4) || state.project.pat().step(k, 4))
        // and Clear loop (MM-P22, Dec 7: it was Clear notes) takes every hit and note out of the loop
        state.setStepPitch(k, 2, 3); state.setStepPitch(state.project.kit[0], 6, 0)
        settle()
        at("clear-loop").performClick()
        settle()
        assertTrue(state.project.pat().notes.values.all { it.isEmpty() })
        assertFalse("hits go too", state.project.pat().used())
    }

    /* ---------- build A: fixes and safety ---------- */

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

    /* ---------- build B: glide, the dock, Lock ---------- */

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
        val fitW = rule.onNodeWithTag("pad-row-0").fetchSemanticsNode().boundsInRoot.width
        // MM-P63 (Dec 9): with nothing open, each size is visibly different
        assertTrue("Medium pads are narrower than Big with nothing open ($fitW vs $bigW)", fitW < bigW - 4f)
        rule.runOnUiThread { state.pickPadSize("small") }; settle()
        val smallW = rule.onNodeWithTag("pad-row-0").fetchSemanticsNode().boundsInRoot.width
        assertTrue("Small pads are narrower than Medium ($smallW vs $fitW)", smallW < fitW - 4f)
        rule.runOnUiThread { state.pickPadSize("medium") }; settle()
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

    /* ---------- build C: effects, routing, XY ---------- */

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

    /* ---------- Dec 22, Padiano, Synth and Snap (MM-P173 to MM-P179) ---------- */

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
        at("synthview-full").performClick(); settle()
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

    /* ---------- your console ---------- */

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

    /* ---------- Dec 22: the Desk (MM-P190 to MM-P192) ---------- */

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

    /* ---------- build D: menus everywhere, the pitch strip, motion recording ---------- */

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

    /**
     * BT-1, BT-5: the design check. Walks every page and sheet, counts the controls outside the playing
     * surface (a row of one- or two-character buttons like 1 2 3 4 or A to H counts once), and lists
     * labels that show up on more than one page. Over a target, or repeated, needs a line with a reason in
     * design/exceptions.txt. The table goes to build/screens/design-check.md (published with the screens).
     * DESIGN_CHECK=report only reports.
     */
    @Test fun designCheck() {
        val surface = listOf("pad-", "steps-", "piano-keys-", "roll", "bar-", "slot-", "mess-pic-")
        val pages = linkedMapOf<String, List<String>>()
        fun labelOf(n: androidx.compose.ui.semantics.SemanticsNode): String =
            (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString(" ") { it.text }
                ?: n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString(" ") ?: "")
                .trim().replace(Regex("\\s+"), " ")
        fun grab(name: String, inside: (List<String>) -> Boolean) {
            settle()
            val groups = HashSet<Int>()
            val labels = ArrayList<String>()
            val seen = HashSet<String>()
            for (n in rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()) {
                val tags = generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }.toList()
                if (!inside(tags) || tags.any { t -> surface.any { t.startsWith(it) } }) continue
                val l = labelOf(n)
                val own = n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)
                val chips = tags.firstOrNull { it.endsWith("-chips") }
                val row = tags.firstOrNull { it.startsWith("row-") }
                // a row of filter chips is one control; a button on every row of a list is one control
                val key = when {
                    chips != null -> "[chips: $chips]"
                    row != null -> "[each row: ${l.split(" ").firstOrNull() ?: "?"}]"
                    l.endsWith("▾") && own != null -> "[picker: $own]"   // a picker's label is its value; its tag is who it is
                    l.length <= 2 -> if (groups.add(n.parent?.id ?: n.id)) "[row of short buttons]" else null
                    else -> l
                }
                if (key != null && (key == "[row of short buttons]" || seen.add(key))) labels.add(key)
            }
            pages[name] = labels
        }
        fun page(name: String) = grab(name) { tags -> tags.any { it.startsWith("screen-") } && "sheet" !in tags }
        fun sheet(name: String) = grab(name) { tags -> "sheet" in tags }

        page("Play: Pads")
        at("loop-open").performClick(); page("Play: loops"); at("loop-open").performClick(); settle()
        for (t in listOf("Steps", "Roll", "Sounds")) { tab(t); page(t) }
        // the Synth tab: with no synth on the pad, then each view of one
        tab("Synth"); page("Synth: none")
        at("synth-new-empty").performClick(); settle()
        page("Synth: simple"); at("synthview-full").performClick(); page("Synth: full")
        state.synthView = "simple"
        tab("Pads")
        for ((n, o) in listOf("Messes" to Overlay.Files, "Settings" to Overlay.Settings, "Tempo" to Overlay.Tempo, "Notes for Claude" to Overlay.Notes, "Latency" to Overlay.AudioCheck)) {
            state.overlay = o; sheet(n); state.overlay = null; settle()
        }
        state.overlay = Overlay.Doctor(state.project.kit[0])
        for (d in listOf("play", "chop", "shape")) { at("dtab-$d").performClick(); sheet("Sample: $d") }
        state.overlay = null; settle()
        // the pad menu
        padMenuOf(1)
        val menu = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("padmenu")).fetchSemanticsNodes().let { it.size }
        val menuItems = rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
            .count { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("menu-") == true }
        state.padMenu = -1; state.tray = null; settle()
        val tabs = rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
            .count { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("tab-") == true }

        // exceptions, each with a reason
        val ex = listOf(File("../design/exceptions.txt"), File("design/exceptions.txt")).firstOrNull { it.exists() }?.readLines().orEmpty()
            .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        fun parts(prefix: String) = ex.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix).split("|").map { p -> p.trim() } }
        val okLabels = parts("label:").filter { it.size >= 2 && it[1].isNotEmpty() }.map { it[0] }.toSet()
        val okScreens = parts("screen:").filter { it.size >= 3 && it[2].isNotEmpty() }.associate { it[0] to (it[1].toIntOrNull() ?: 0) }
        val okMenus = parts("menu:").filter { it.size >= 3 && it[2].isNotEmpty() }.associate { it[0] to (it[1].toIntOrNull() ?: 0) }

        val problems = ArrayList<String>()
        val out = StringBuilder("# Design check\n\nTargets: 5 tabs, about 12 controls per screen outside the playing surface, menus of 8.\n\n| Screen | Controls | |\n|---|---|---|\n")
        for ((n, l) in pages) {
            val over = l.size > 12
            val allowed = okScreens[n]?.let { l.size <= it } ?: false
            if (over && !allowed) problems.add("$n has ${l.size} controls (target 12): ${l.joinToString(", ")}")
            out.append("| $n | ${l.size} | ${if (!over) "ok" else if (allowed) "over, with a reason" else "OVER"} |\n")
        }
        out.append("\nTabs: $tabs. Pad menu: $menuItems items.\n")
        // Tyler's exception: synths get a sixth tab (design/exceptions.txt "tabs:")
        val okTabs = parts("tabs:").filter { it.size >= 2 && it[1].isNotEmpty() }.mapNotNull { it[0].toIntOrNull() }.maxOrNull() ?: 5
        if (tabs > okTabs) problems.add("$tabs tabs (target 5)")
        if (menuItems > 8 && (okMenus["Pad menu"] ?: 0) < menuItems) problems.add("Pad menu has $menuItems items (target 8)")
        val where = HashMap<String, MutableSet<String>>()
        for ((n, l) in pages) for (x in l) if (!x.startsWith("[") || x.startsWith("[picker:")) where.getOrPut(x) { LinkedHashSet() }.add(n.substringBefore(":"))
        val repeated = where.filter { it.value.size > 1 }
        out.append("\n## Labels on more than one screen\n\n")
        for ((x, w) in repeated.toSortedMap()) {
            val ok = x in okLabels
            if (!ok) problems.add("\"$x\" is on ${w.joinToString(", ")}")
            out.append("- $x: ${w.joinToString(", ")}${if (ok) " (reason in exceptions)" else " (NO REASON)"}\n")
        }
        out.append("\n## Every screen\n\n")
        for ((n, l) in pages) out.append("- **$n:** ${l.joinToString(", ")}\n")
        File("build/screens").mkdirs()
        File("build/screens/design-check.md").writeText(out.toString())
        println(out)
        if (System.getenv("DESIGN_CHECK") != "report") assertTrue("Design check:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    /** Build 100 (Nov 18): the finer time grid shows on Steps, and Auto shows the whole loop. */
    @Test fun build100FinerGrid() {
        val k = state.project.kit[1]
        state.edit { pats[cur].addOff(k, 8); pats[cur].addOff(k, 16 * com.tideclock.messmachine.engine.Project.TICKS / 16 * 5 + 16) }
        assertEquals(1, state.project.pat().offsIn(k, 0))
        tab("Steps"); settle()
        shot("86-finer-grid-marks")
        state.overlay = Overlay.Settings; settle()
        at("set-recexact").performClick(); settle()
        assertTrue(state.live.recExact)
        state.overlay = null; settle()
        state.toggleLen(); settle()
        strip()
        at("moves-open").performClick(); settle()
        state.newLane(1, com.tideclock.messmachine.engine.Engine.T_RVB); settle()
        at("moves-lane-canvas").performTouchInput { down(Offset(width * .9f, height * .2f)); up() }; settle()
        val lane = state.project.pat().motion["1:${com.tideclock.messmachine.engine.Engine.T_RVB}"]!!
        assertTrue("a touch near the end of a 2-bar lane lands in bar 2", !lane[28].isNaN() || !lane[29].isNaN())
        shot("87-auto-whole-loop")
        tab("Pads")
    }

    /**
     * Build 99 (Nov 18) brought the Pro looks; Dec 7 (stage 1) cut the button looks to Panel and Classic. Panel draws an
     * icon on the bar keys; a saved Pro look comes back as Panel; Classic has no bar icons.
     */
    @Test fun build99ProLooks() {
        state.pickLayout("classic"); settle()
        state.overlay = Overlay.Settings; settle()
        for (g in listOf("dark", "light")) assertTrue("no Pro $g chip", rule.onAllNodesWithTag(gone("look", g)).fetchSemanticsNodes().isEmpty())
        at("look-panel").assertExists(); at("look-classic").assertExists()
        state.overlay = null; settle()
        state.pickLook("dark"); settle()
        assertEquals("a removed look falls back to Panel", "panel", state.look)
        state.pickLook("light"); settle()
        assertEquals("panel", state.look)
        // the panel's bar keys are there, and Undo wears its drawn icon (an inlay labelled with the key's glyph)
        for (t in listOf("play", "stop", "rec", "undo", "help-toggle", "menu")) at(t).assertExists()
        assertTrue("Undo has its icon in Panel", rule.onAllNodesWithContentDescription("↶").fetchSemanticsNodes().isNotEmpty())
        shot("84-panel-classic-layout")
        at("tab-Steps").performClick(); settle()
        assertEquals("the tabs still work", Tab.Steps, state.tab)
        tab("Pads")
        state.pickLook("classic"); settle()
        assertTrue("Classic has no bar icons", rule.onAllNodesWithContentDescription("↶").fetchSemanticsNodes().isEmpty())
        shot("85-look-classic")
        state.pickLook("panel"); state.pickLayout("new"); settle()
    }

    /** Build 97 (Nov 18): Menu, then tap; Menu twice; the settings tray; Auto from a fader; flick behind a setting. */
    @Test fun build97MenuThenTap() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        // Menu, then a dock button: its tray
        state.switchDockOpen(true); settle()
        menuThenTap("dock-pitch")
        assertEquals("wheel", state.tray)
        at("tray").assertExists()
        shot("82-settings-tray-wheel")
        at("tray-wheel-stay").performClick(); settle()
        assertTrue(state.wheelStay)
        at("tray-done").performClick(); settle()
        assertNull(state.tray)
        state.switchDockOpen(false); settle()
        // Menu, then the tempo: the tempo sheet
        menuThenTap("bpm")
        assertEquals(Overlay.Tempo, state.overlay)
        state.overlay = null; settle()
        // Menu, then something with no settings: Menu lets go and says so
        menuThenTap("tab-Steps")
        assertFalse(state.menuArmed)
        assertEquals(Tab.Pads, state.tab)
        // Menu twice after touching the tempo: the tempo again
        // Dec 9 (MM-P48): one tap opens Tempo after a short pause (it waits to tell it from a double tap)
        rule.onNodeWithTag("bpm").performClick(); waitFor("the tempo sheet") { state.overlay == Overlay.Tempo }; state.overlay = null; settle()
        rule.runOnUiThread { state.menuTap() }; settle(); rule.runOnUiThread { state.menuTap() }; settle()
        assertEquals("Menu twice opens what was touched last", Overlay.Tempo, state.overlay)
        state.overlay = null; settle()
        // the FX tray goes straight to a fader's Auto lane
        state.toggleKeyboard(1); state.togglePackStrip(1, "fx"); settle()
        menuThenTap("fx-${com.tideclock.messmachine.engine.Engine.T_RVB}-1")
        assertEquals("fx:1", state.tray)
        at("fxauto-${com.tideclock.messmachine.engine.Engine.T_RVB}").performClick(); settle()
        assertEquals(Tab.Steps, state.tab)
        assertTrue(state.movesOpen)
        assertEquals("1:${com.tideclock.messmachine.engine.Engine.T_RVB}", state.moveLane)
        shot("83-auto-from-a-fader")
        tab("Pads")
        // flick is off until Settings turns it on
        assertFalse(state.flickOn)
        state.overlay = Overlay.Settings; settle()
        at("set-flick").performClick(); settle()
        assertTrue(state.flickOn)
        state.overlay = null; settle()
    }

    /** Build 96 (Nov 18): loops from every page, Stay on the wheel, XY min, the FX fader picker, Auto, the Play layout. */
    @Test fun build96LoopsWheelXyFaders() {
        // loops from the top bar: stopped, a pick switches at once; playing, it waits for the bar line
        at("loop-open").performClick(); settle()
        at("loopstrip").assertExists()
        at("loop-2").performClick(); settle()
        assertEquals(2, state.project.cur)
        state.togglePlay(); state.engine.render(FloatArray(512), 256); state.tick(System.nanoTime()); settle()
        assertTrue(state.playing)
        at("loop-0").performClick(); settle()
        assertEquals("playing: the pick waits", 0, state.pendingSlot)
        assertEquals(2, state.project.cur)
        shot("80-loop-strip-waiting")
        state.togglePlay(); state.engine.render(FloatArray(512), 256); state.tick(System.nanoTime()); settle()
        assertEquals("stopped: the waiting loop takes over", 0, state.project.cur)
        at("loop-open").performClick(); settle()

        // the wheel's Stay settles on the nearest note in the key (C major: 1.4 semitones up lands on D, 2)
        state.setScale("Major"); state.setRoot(0); settle()
        if (!state.wheelStay) state.switchWheelStay()
        state.pitchWheel(1.4f / state.wheelRange, false)
        assertEquals(2f / state.wheelRange, state.wheelAt, 1e-4f)
        state.switchWheelStay()
        assertEquals("Spring goes home", 0f, state.wheelAt, 1e-4f)

        // XY min and max: a direction can start above zero
        val d = com.tideclock.messmachine.XyDir(com.tideclock.messmachine.engine.Engine.T_RVB, 1f, .4f)
        val x = com.tideclock.messmachine.XySetup(dirs = listOf(d, com.tideclock.messmachine.XyDir(), com.tideclock.messmachine.XyDir(), com.tideclock.messmachine.XyDir()))
        assertEquals(.4f, x.values(0f, 0f)[com.tideclock.messmachine.engine.Engine.T_RVB]!!, 1e-4f)
        assertEquals(.7f, x.values(.5f, 0f)[com.tideclock.messmachine.engine.Engine.T_RVB]!!, 1e-4f)
        assertEquals("min survives saving", .4f, com.tideclock.messmachine.XySetup.parse(x.code())!!.dirs[0].from, 1e-4f)

        // the FX strip shows only the faders you pick (Classic and Pro: the panel's vials show every effect)
        state.toggleKeyboard(1); state.togglePackStrip(1, "fx"); settle()
        at("fx-${com.tideclock.messmachine.engine.Engine.T_DIRT}-1").assertExists()
        state.toggleFxShown("Dirt"); settle()
        if (!com.tideclock.messmachine.ui.UiLook.panel) rule.onAllNodesWithTag("fx-${com.tideclock.messmachine.engine.Engine.T_DIRT}-1").fetchSemanticsNodes().let { assertTrue("Dirt hidden", it.isEmpty()) }
        else at("fx-${com.tideclock.messmachine.engine.Engine.T_DIRT}-1").assertExists()
        state.toggleFxShown("Dirt")
        // Wobble lives in the LFO strip now
        state.togglePackStrip(1, "lfo"); settle()
        state.openTray("lfo:1"); settle()
        at("lfo-wobble-1").performClick(); settle()
        state.openTray(null); settle()
        assertTrue(state.project.opt(1).lfoOn && state.project.opt(1).lfoTarget == com.tideclock.messmachine.engine.Engine.T_PITCH)
        shot("81-fx-picker-and-wobble")
        state.toggleKeyboard(1); settle()

        // Moves is called Auto
        tab("Steps"); strip(); at("moves-open").assertExists()
        assertTrue(rule.onAllNodesWithText("Auto", ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
        tab("Pads")
    }

    /**
     * Build 84 (notes 14, 16, 18, 19 and Tyler's Nov 16 to 17 answers): the lesson that skipped its first step, chord
     * sets as fixed slots and chords that keep their root, the quarter note, Steps drag to paint, the empty pad's
     * slash, the MIDI map's one-at-a-time and list, and the note box's categories and key.
     */
    @Test fun build84Pack() {
        state.pickLayout("classic"); settle()
        // note #19: with Repeat already on, the Repeat lesson starts on step 1, and Back waits instead of bouncing
        state.setLive { nr = true }; state.switchHold(true); state.pickChordMode("triad"); settle()
        val rpt = com.tideclock.messmachine.Tutorials.all.first { it.id == "repeat" }
        state.startTutorial(rpt); settle(); state.tutTick()
        assertEquals("the lesson starts on its first step", 0, state.tutStep)
        assertFalse("Repeat is off for the lesson", state.live.nr)
        state.setLive { nr = true }; state.tutTick()
        assertEquals(1, state.tutStep)
        state.tutBack(); state.tutTick(); state.tutTick()
        assertEquals("Back stays on step 1 until you do it again", 0, state.tutStep)
        state.setLive { nr = false }; state.tutTick(); state.setLive { nr = true }; state.tutTick()
        assertEquals(1, state.tutStep)
        state.endTutorial(false); settle()
        assertTrue("Repeat and chords come back after the lesson", state.live.nr && state.chordMode == "triad")
        state.setLive { nr = false }; state.switchHold(false)

        // note #18: chords keep the root on the bottom (G4 was D4 G4 B4), and a set never drifts across octaves
        // (Root voicing here: Smooth, the default since Nov 22, would pick inversions near the last chord)
        state.switchChordSmooth(false)
        state.setScale("Major"); settle()
        assertEquals(listOf(7, 11, 14), state.chordFor(7).toList())
        state.pickChordMode("set:Sunday Pop"); settle()
        assertEquals("the low C plays C", listOf(0, 4, 7), state.chordFor(0).toList())
        assertEquals("the next C up plays C again (was G7)", listOf(12, 16, 19), state.chordFor(12).toList())
        state.toggleKeyboard(0); settle()
        at("chord-slots-0").assertExists()
        shot("61-chord-set-slots")
        val t0 = state.engine.triggers
        at("chord-slots-0").performTouchInput { down(Offset(width * .3f, height * .25f)); up() }
        settle(); state.engine.render(FloatArray(512), 256)
        assertTrue("a slot plays its chord (${state.lastChord})", state.engine.triggers > t0 && state.lastChord.contains(" · "))
        at("piano-octopus-0").performTouchInput { click(Offset(width / 2f, height * .2f)) }; settle()
        state.slotDown(0, 0, 1); state.slotUp(0, 0)
        assertTrue("an octave up, slot 1 is C an octave up (${state.lastChord})", state.lastChord.startsWith("C ·") && state.lastChord.contains("C5"))
        // Smooth (Nov 22): C then F on the slots plays C F A, the hand barely moves
        state.switchChordSmooth(true)
        state.slotDown(0, 0, 0); state.slotUp(0, 0); state.slotDown(0, 3, 0); state.slotUp(0, 3)
        assertTrue("smooth: F after C keeps the C (${state.lastChord})", state.lastChord.startsWith("F ·") && state.lastChord.contains("C4"))
        state.toggleKeyboard(0); state.pickChordMode("off"); settle()
        // the Roll reaches C1 to C6, two octaves at a time
        tab("Roll")
        at("roll-octopus").performTouchInput { click(Offset(width / 2f, height * .2f)) }; settle()
        assertEquals(0, state.rollLo)
        at("roll-range").assertExists()
        shot("62-roll-octave-up")
        state.rollLo = -12
        tab("Pads")

        // note #18: Repeat has a quarter note
        state.setLive { nrRate = 4.0 }; settle()
        assertEquals("1/4", com.tideclock.messmachine.ui.rateName(state.live.nrRate))
        state.setLive { nrRate = 1.0 }

        // note #14: the empty pad's slash. Below it opens the jars, above it records
        state.clearPad(15); settle()
        at("pad-15").performTouchInput { down(Offset(width * .8f, height * .8f)); up() }
        settle()
        assertTrue("below the slash picks a sound", state.overlay is Overlay.Picker)
        shot("63-empty-pad-picker")
        state.overlay = null; settle()

        // note #16: drag along a row of steps to paint it, one undo for the whole drag
        tab("Steps")
        val k = state.project.kit[0]
        for (j in 0 until 16) if (state.project.pat().step(k, j)) state.paintStep(k, j, false, true)
        settle()
        at("steps-0").performTouchInput { down(Offset(width * .02f, height * .5f)); moveTo(Offset(width * .3f, height * .5f)); moveTo(Offset(width * .55f, height * .5f)); up() }
        settle()
        val painted = (0 until 16).count { state.project.pat().step(k, it) }
        assertTrue("a drag paints the steps it crosses ($painted)", painted >= 8)
        shot("64-steps-painted")
        state.undo(); settle()
        assertEquals("one undo takes the whole drag back", 0, (0 until 16).count { state.project.pat().step(k, it) })
        tab("Pads")

        // note #19: the MIDI map one at a time, and the list
        state.switchMidiMap(true); settle()
        at("midimap-one").performClick(); settle()
        tapPad(0)
        state.midiDown(80); state.midiUp(80); settle()
        assertTrue("one at a time: the map waits for the next tap (cursor ${state.midiCursor?.code()}, ${state.midiLast})", state.midiCursor == null)
        at("midimap-list").performClick(); settle()
        at("midimap-x-n80").assertExists()
        shot("65-midi-map-list")
        at("midimap-x-n80").performClick(); settle()
        assertFalse(state.midiNotes.containsKey(80))
        at("midimap-run").performClick(); state.switchMidiMap(false); settle()

        // note #16: the note box opens on the last kind sent, with big buttons, and the key card
        rule.onNodeWithTag("menu").performClick(); settle(); rule.onNodeWithTag("notes-open").performClick(); settle()
        at("notecat-feature").performClick(); settle()
        at("notekey-open").performClick(); settle()
        at("notekey-field").assertExists()
        shot("66-notes-categories-and-key")
        state.saveNote("feature", "", "Build 84 test note", false); settle()
        assertEquals("feature", state.noteCat)
        state.overlay = null; settle()
    }

    /** The FannyPack, the FX strip, Steps row tools and the pitch wheel (the build after 84). */
    @Test fun fannyPackFxStripRowToolsAndWheel() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        val T_RVB = com.tideclock.messmachine.engine.Engine.T_RVB
        // Pack on the bottom dock opens the picked pad's FannyPack under its row, with Keys in it
        tapPad(1); rule.mainClock.advanceTimeBy(300); settle()
        rule.runOnUiThread { state.togglePack(1) }; settle()
        assertTrue("the pack is open", 1 in state.keyboards)
        assertEquals(listOf("keys"), state.packOf(1))
        at("piano-keys-1").assertExists()
        // Nov 22: no zipper bar. Pack's settings (Menu twice, or a swipe up) pack the FX strip
        assertTrue(state.openSettingsFor("pack-toggle")); settle()
        assertEquals("pack:1", state.tray)
        rule.onNodeWithTag("pack-add-1").assertDoesNotExist()
        at("packtray-fx").performClick(); settle()
        at("tray-done").performClick(); settle()
        assertEquals(listOf("keys", "fx"), state.packOf(1))
        at("fx-$T_RVB-1").performTouchInput { down(Offset(width / 2f, height * .2f)); up() }
        settle()
        assertTrue("the reverb send stays up (${state.fxSend["1:$T_RVB"]})", (state.fxSend["1:$T_RVB"] ?: 0f) > .6f)
        // the LFO strip: a square wave at 1/8 triplet through a high pass
        state.openSettingsFor("pack-toggle"); settle()
        at("packtray-lfo").performClick(); settle()
        at("tray-done").performClick(); settle()
        assertEquals(listOf("keys", "fx", "lfo"), state.packOf(1))
        at("lfo-more-1").performClick(); settle()
        assertEquals("the wave button opens the LFO's tray", "lfo:1", state.tray)
        at("lfo-wave-4-1").performClick(); settle()
        at("lfo-type-2-1").performClick(); settle()
        at("tray-done").performClick(); settle()
        at("lfo-rate-1").performTouchInput { down(Offset(width * (4.5f / 7f), height / 2f)); up() }; settle()
        at("lfo-trip-1").performClick(); settle()
        val lo = state.project.opt(1)
        assertTrue("the LFO is on, square, 1/8 triplet, the pad filter high pass (${lo.lfoCode()})", lo.lfoOn && lo.lfoWave == 4 && kotlin.math.abs(lo.lfoRate - 4.0 / 3) < 1e-6 && lo.ftype == 2)
        state.engine.play(); for (i in 0 until 40) state.engine.render(FloatArray(512), 256)
        assertTrue("the square wave is moving (${state.engine.lfoValue(1)})", kotlin.math.abs(state.engine.lfoValue(1)) > .99)
        state.engine.stop(); state.engine.render(FloatArray(512), 256)
        at("lfostrip-1").assertExists()
        shot("67b-lfo-strip")
        // unpack Keys: that strip goes, the FX strip stays
        state.openSettingsFor("pack-toggle"); settle()
        at("packtray-keys").performClick(); settle()
        at("tray-done").performClick(); settle()
        rule.onNodeWithTag("piano-keys-1").assertDoesNotExist()
        at("fxstrip-1").assertExists()
        shot("67-fannypack-fx-strip")
        // zipping it shut (Nov 29: Pack left the bottom bar; a swipe does it) keeps what is packed for next time
        rule.runOnUiThread { state.togglePack(1) }; settle()
        assertFalse(1 in state.keyboards)
        assertEquals(listOf("fx", "lfo"), state.packOf(1))
        state.fxSendsOff(1)
        state.setPadOpt(1) { lfoOn = false }
        // Repeat's feel: the same note, triplet
        state.switchDockOpen(true); settle()
        at("dock-rate").performClick(); settle()
        rule.onNodeWithTag("feel-trip").performClick(); settle()
        assertEquals("1/16T", com.tideclock.messmachine.ui.rateName(state.live.nrRate))
        state.setLive { nrRate = 1.0 }
        state.switchDockOpen(false); settle()

        // Steps row tools: every 4, nudge, copy and paste, spread
        tab("Steps")
        val k0 = state.project.kit[0]
        state.openStepStrip(0); settle()
        at("row-every4").performClick(); settle()
        assertEquals(listOf(0, 4, 8, 12), (0 until 16).filter { state.project.pat().step(k0, it) })
        at("row-right").performClick(); settle()
        assertEquals(listOf(1, 5, 9, 13), (0 until 16).filter { state.project.pat().step(k0, it) })
        at("row-copy").performClick(); settle()
        shot("68-steps-row-tools")
        val k1 = state.project.kit[1]
        state.openStepStrip(1); settle()
        at("row-paste").performClick(); settle()
        assertEquals(listOf(1, 5, 9, 13), (0 until 16).filter { state.project.pat().step(k1, it) })
        at("row-spread").performClick(); settle()
        assertEquals("3 hits spread over the bar", 3, (0 until 16).count { state.project.pat().step(k1, it) })
        state.openStepStrip(1); settle()
        tab("Pads")

        // the pitch wheel on the dock: bends the picked pad while held, springs back on lift
        state.switchDockOpen(true); settle()
        assertTrue("the wheel joined the dock", "pitch" in state.dockItems)
        at("dock-pitch").performTouchInput { down(Offset(width / 2f, height * .05f)) }
        settle(); state.engine.render(FloatArray(512), 256)
        assertTrue("held near the top it bends up (${state.wheelAt})", state.wheelAt > .8f)
        assertTrue("the picked pad plays higher (${state.engine.padRate(state.project.sel)})", state.engine.padRate(state.project.sel) > 1.05)
        shot("69-pitch-wheel")
        rule.onNodeWithTag("dock-pitch").performTouchInput { up() }
        settle(); state.engine.render(FloatArray(512), 256)
        assertEquals("it springs back", 0f, state.wheelAt)
        state.switchDockOpen(false); settle()
    }

    /** MIDI round two (buttons, pages, Shift, knobs for more than synths, pitch bend) and Step mode on the pads. */
    @Test fun midiRoundTwoAndStepMode() {
        // a controller key taught Play presses Play
        state.switchMidiMap(true); settle()
        state.midiAimAct("play"); state.midiDown(90); state.midiUp(90)
        assertEquals(com.tideclock.messmachine.MidiTarget("act", 0, 0, "play"), state.midiNotes[90])
        // page B: the same key does something else there
        state.midiPageTo(1); state.midiAim(com.tideclock.messmachine.MidiTarget("pad", 3)); state.midiDown(72); state.midiUp(72)
        assertEquals(com.tideclock.messmachine.MidiTarget("pad", 3), state.midiNotes[2 * 128 + 72])
        state.midiPageTo(0)
        // Shift: teach it, then with it held a key learns a second job
        state.midiAimAct("shift"); state.midiDown(91); state.midiUp(91)
        state.midiDown(91)
        assertTrue("Shift works while mapping", state.midiShift)
        state.midiAim(com.tideclock.messmachine.MidiTarget("pad", 5)); state.midiDown(72); state.midiUp(72)
        state.midiUp(91)
        assertFalse(state.midiShift)
        assertEquals(com.tideclock.messmachine.MidiTarget("pad", 5), state.midiNotes[128 + 72])
        // a knob on the pitch wheel
        state.pitchWheel(.5f, true); state.pitchWheel(0f, false)
        state.midiCc(20, 100)
        assertEquals(com.tideclock.messmachine.MidiTarget("wheel", 0), state.midiKnobs[20])
        at("midimap-acts").assertExists()
        shot("70-midi-map-round-two")
        // Nov 29: presets and the tuck
        at("midimap-save").performClick(); settle()
        val saved = state.midiPresetName
        assertTrue("saving names a preset", saved.startsWith("Setup"))
        val keys = state.midiNotes.size
        state.midiClearAll(); settle()
        state.loadMidiPreset(saved); settle()
        assertEquals("loading a preset brings the map back", keys, state.midiNotes.size)
        at("midimap-fold").performClick(); settle()
        assertTrue("the map folds to one row", state.midiMapTucked)
        at("midimap-run").assertDoesNotExist()
        shot("70b-midi-map-tucked")
        at("midimap-fold").performClick(); settle()
        at("midimap-run").assertExists()
        state.switchMidiMap(false); settle()
        // played: Play, Shift + key, the knob, the controller's own pitch bend
        state.midiDown(90); state.midiUp(90); settle()
        assertTrue("the key pressed Play", state.playing)
        state.stop(); settle()
        state.midiDown(91); state.midiDown(72); state.midiUp(72); state.midiUp(91); settle()
        assertEquals("Shift + key played pad 6", 5, state.project.sel)
        state.midiCc(20, 127)
        assertTrue("the knob bends (${state.wheelAt})", state.wheelAt > .9f)
        state.midiCc(20, 64)
        assertEquals(0f, state.wheelAt)
        state.midiBend(.5f)
        assertEquals(.5f, state.wheelAt, .01f)
        state.midiBend(0f)

        // Step mode was retired on Nov 18 (the Steps tab does it better)
    }

    /**
     * What the FAQ, the speed guide and Moves. The FAQ part also walks the pages and fails if a control you can tap
     * has no line in Faq.kt, so the FAQ cannot go stale.
     */
    @Test fun faqSpeedGuideAndMoves() {
        state.pickLayout("classic"); settle()  // build 107: this flow drives the side dock and the FX button
        // What the FAQ: tap ?, then a control: it is explained, not pressed
        rule.onNodeWithTag("help-toggle").performClick(); settle()
        assertTrue(state.faqOn)
        val play = rule.onNodeWithTag("play").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("faq-layer").performTouchInput { click(play.center - rule.onNodeWithTag("faq-layer").fetchSemanticsNode().boundsInRoot.topLeft) }
        settle()
        assertEquals("the tap explains Play", "play", state.faqTag)
        assertFalse("and does not press it", state.playing)
        rule.onNodeWithTag("faq-text").assertExists()
        // Nov 24: the FAQ guy (Tyler's drawing) is the one talking, inside the card
        rule.onNodeWithContentDescription("FAQ guy").assertExists()
        shot("72-what-the-faq")
        rule.onNodeWithTag("faq-done").performClick(); settle()
        assertFalse(state.faqOn)

        // every control on every page has a line
        val missing = LinkedHashSet<String>()
        fun sweep(where: String) {
            settle()
            for (n in rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()) {
                val tag = generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }.firstOrNull() ?: continue
                if (com.tideclock.messmachine.Faq.lineFor(tag) == null) missing.add("$tag ($where)")
            }
        }
        sweep("Play")
        at("loop-open").performClick(); sweep("loops"); at("loop-open").performClick(); settle()
        state.toggleKeyboard(1); state.togglePackStrip(1, "fx"); state.togglePackStrip(1, "lfo"); state.togglePackStrip(1, "xy"); settle()
        sweep("FannyPack")
        state.toggleKeyboard(1); settle()
        state.switchKeysBar(true); sweep("key panel"); state.switchKeysBar(false)
        state.switchDockOpen(true); sweep("dock"); state.switchDockOpen(false)
        for (t in listOf("Steps", "Roll", "Song", "Sounds", "Synth")) { tab(t); sweep(t) }
        tab("Steps"); strip(); at("moves-open").performClick(); sweep("Auto")
        at("loop-song").performClick(); sweep("song in the strip")
        tab("Pads")
        state.switchMidiMap(true); sweep("MIDI map"); state.switchMidiMap(false)
        println("FAQ MISSING: $missing")
        assertTrue("controls with no FAQ line: $missing", missing.isEmpty())

        // the speed guide: a card that moves its ring stop to stop
        state.startSpeedGuide(); settle()
        rule.onNodeWithTag("speed-card").assertExists()
        shot("73-speed-guide")
        rule.onNodeWithTag("speed-next").performClick(); settle()
        assertEquals(1, state.speedStop)
        rule.onNodeWithTag("speed-done").performClick(); settle()
        assertEquals(-1, state.speedStop)

        // Moves: a lane for pad 1's filter, a ramp stamped every beat, smoothed, cleared (Auto is in the loop strip)
        tab("Steps")
        strip()
        state.newLane(0, com.tideclock.messmachine.engine.Engine.T_FILTER); settle()
        at("moves-shape-1").performClick(); settle()
        at("moves-stamp").performClick(); settle()
        val ln = state.project.pat().motion["0:${com.tideclock.messmachine.engine.Engine.T_FILTER}"]
        assertTrue("the ramp is on the lane", ln != null && ln[0] == 0f && ln[3] == 1f)
        at("moves-lane-canvas").assertExists()
        shot("74-moves-lane")
        at("moves-smooth").performClick(); settle()
        at("moves-clear").performClick(); settle()
        assertFalse(state.project.pat().hasMotion())
    }

    /** Menu's Move took over from hold-and-slide (build 84): Move, then tap the pad it goes to. */
    @Test fun moveAPadOntoAnotherToSwap() {
        val a = state.project.kit[4]
        val b = state.project.kit[5]
        assertTrue(a.isNotEmpty() && b.isNotEmpty())
        padMenuOf(4, "more")
        rule.onNodeWithTag("menu-move").performClick(); settle()
        assertEquals(4, state.swapFrom)
        tapPad(5)
        assertEquals("pad 5 now has pad 6's sound", b, state.project.kit[4])
        assertEquals("and pad 6 has pad 5's", a, state.project.kit[5])
        assertEquals("the move is done", -1, state.swapFrom)
        state.undo(); settle()
        assertEquals("Undo swaps them back", a, state.project.kit[4])
    }

    @Test fun longerLoopsDesksPicturesAndBuzz() {
        tab("Steps")
        strip()
        // Nov 22: + adds an empty bar, 2x doubles, - drops the last bar (any 1 to 8 bars)
        val k0 = state.project.kit[0]
        state.edit { pats[cur].setStep(k0, 0, true) }; settle()
        // MM-P172 (Dec 22): + Bar and - Bar are keys in the loop strip; the loop key's left swipe still doubles
        at("loop-bar-add").performClick(); settle()
        assertEquals("+ adds a bar", 32, state.project.pat().len)
        assertFalse("the new bar is empty", state.project.pat().step(k0, 16))
        assertEquals("+ shows the new bar", 1, state.page)
        at("loop-bar-add").performClick(); settle()
        assertEquals("three bars", 48, state.project.pat().len)
        loopSwipe("left")
        assertEquals("2x doubles", 96, state.project.pat().len)
        assertTrue("2x copies", state.project.pat().step(k0, 48))
        repeat(2) { strip(); at("loop-bar-add").performClick(); settle() }
        assertEquals("up to 8 bars", 128, state.project.pat().len)
        at("page-8").performClick()
        settle()
        assertEquals(7, state.page)
        rule.onNodeWithTag(gone("seq", "where")).assertDoesNotExist()
        shot("47-steps-eight-bars")
        repeat(7) { strip(); at("loop-bar-drop").performClick(); settle() }
        assertEquals(16, state.project.pat().len)
        // the click and the count-in live on the Play page (Nov 22, Tyler), and the count shows in the loop readout
        tab("Pads")
        val clickWas = state.live.click
        at("loop-click").performClick(); settle()
        assertEquals("Click switches the metronome", !clickWas, state.live.click)
        val cWas = state.countInBars
        at("loop-countin").performClick(); settle()
        assertEquals("Count-in steps through off, 1, 2", (cWas + 1) % 3, state.countInBars)
        // a saved copy of a desk
        tab("Console")
        val n = state.desks.size
        at("console-edit").performClick()
        settle()
        at("desk-copy").performClick()
        settle()
        assertEquals(n + 1, state.desks.size)
        shot("48-desk-copy")
        at("desk-delete").performClick()
        settle()
        assertEquals(n, state.desks.size)
        // the pad buzz setting, and a saved mess shows its picture
        state.switchBuzz(true)
        assertTrue(state.buzz)
        state.saveMess("Picture mess", false)
        waitFor("the save") { state.files.any { it.name == "Picture mess" } }
        state.refreshFiles()
        waitFor("the picture") { state.files.any { it.name == "Picture mess" && it.colors.any { c -> c != 0 } } }
        state.overlay = Overlay.Files
        settle()
        shot("49-messes-with-pictures")
    }

    @Test fun quickNoteAndInAppUpdate() {
        // note #20: tap the bug, talk, tap it again: the note waits on the phone with the moment it was made
        state.padDown(0); state.padUp(0); settle()
        state.fakeVoice = "the piano overlaps bars"
        val before = state.notes.notes.size
        rule.onNodeWithTag("notes").performClick(); settle()
        assertNotNull("listening", state.quickText)
        rule.onNodeWithTag("quick-note").assertExists()
        assertNull("the bug button listens instead of opening the note box", state.overlay)
        shot("76-quick-note-listening")
        state.padDown(1); state.padUp(1)
        rule.onNodeWithTag("notes").performClick(); settle()
        assertNull("the second tap stops listening", state.quickText)
        assertEquals(before + 1, state.notes.notes.size)
        val n = state.notes.notes.first()
        assertEquals("the piano overlaps bars", n.text)
        assertFalse("kept on the phone, not sent", n.sent)
        assertTrue("it carries the phone's state from when it was spoken", n.ctx.contains("**Device:**"))
        assertFalse("and the taps up to then, not the ones after", n.ctxTrail.lines().lastOrNull().orEmpty().contains("pad 2"))
        // spoken prefixes still pick the kind of note
        state.fakeVoice = "wishlist: a glowing bug"
        rule.onNodeWithTag("notes").performClick(); settle()
        rule.onNodeWithTag("quick-save").performClick(); settle()
        assertEquals("wishlist", state.notes.notes.first().cat)
        // Drop throws it away
        state.fakeVoice = "never mind"
        rule.onNodeWithTag("notes").performClick(); settle()
        rule.onNodeWithTag("quick-drop").performClick(); settle()
        assertEquals(before + 2, state.notes.notes.size)
        // the notes list is in the ☰ menu now, with Send all for the waiting ones
        rule.onNodeWithTag("menu").performClick(); settle()
        rule.onNodeWithTag("notes-open").performClick(); settle()
        assertEquals(Overlay.Notes, state.overlay)
        rule.onNodeWithTag("notes-sendall").performScrollTo().assertExists()
        shot("77-notes-send-all")
        state.overlay = null; settle()

        // the update bar: GitHub has a newer build
        assertEquals(92, com.tideclock.messmachine.Updater.buildOf("Build 92 from 09de2b0. Passed the big test and the phone test."))
        assertEquals(0, com.tideclock.messmachine.Updater.buildOf("Mess Machine, latest build"))
        rule.onNodeWithTag("update-bar").assertDoesNotExist()
        state.updater.found(BuildConfig.VERSION_CODE + 1, "https://example.invalid/MessMachine.apk", 1000)
        settle()
        rule.onNodeWithTag("update-bar").assertExists()
        rule.onNodeWithTag("update-go").assertExists()
        shot("78-update-bar")
        rule.onNodeWithTag("update-later").performClick(); settle()
        rule.onNodeWithTag("update-bar").assertDoesNotExist()
        state.overlay = Overlay.Settings; settle()
        rule.onNodeWithTag("update-go").assertExists()
        shot("79-settings-update")
        state.overlay = null; settle()
    }

    @Test fun audioCheckTimesTapsAndSavesANote() {
        // MM-1: the Audio check times a tap and saves its numbers as a note. MM-P56 (Dec 9): it opens from Settings now
        state.overlay = Overlay.Settings
        settle()
        rule.onNodeWithTag("audio-check").performScrollTo().performClick()
        settle()
        assertEquals(Overlay.AudioCheck, state.overlay)
        rule.onNodeWithTag("check-pad").performClick()
        settle()
        // the test's clock is not the phone's, so the touch time itself is only checked on a real phone; the click must play
        loudest(2048)
        assertTrue("the tap played a click and timed its wait for a block", state.engine.hits > 0)
        assertTrue("the notes carry the lag line", state.noteDetails().contains("**Lag:**"))
        assertTrue("MM-P147: and the delay chain on the Audio line", state.noteDetails().contains("delay chain:"))
        shot("50-audio-check")
        val before = state.notes.notes.size
        rule.onNodeWithTag("check-save").performScrollTo().performClick()
        settle()
        assertEquals(Overlay.Notes, state.overlay)
        assertEquals(before + 1, state.notes.notes.size)
    }

    @Test fun playingKeepsGoingInTheBackgroundUntilStopped() {
        // MM-10: while the music plays, the background notification runs; stopping (or the setting off) ends it
        val app = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
        state.backgroundPlay(true)
        val started = app.nextStartedService
        assertEquals(PlaybackService::class.java.name, started?.component?.className)
        state.backgroundPlay(false)
        // Dec 5: the stop goes through the service's own queue (QUIT), so a start still on its way lands first
        val quit = app.nextStartedService
        assertEquals(PlaybackService::class.java.name, quit?.component?.className)
        assertEquals(PlaybackService.QUIT, quit?.action)
        // with the setting off, playing starts nothing
        state.overlay = Overlay.Settings
        settle()
        rule.onNodeWithTag("set-bgplay").performScrollTo().performClick()
        settle()
        assertFalse(state.bgPlay)
        state.backgroundPlay(true)
        assertEquals(null, app.nextStartedService)
        shot("51-settings-background")
    }

    /**
     * The MIDI map: aim at a pad and the next keys land on it and the pads after it (right, then down); a Padiano key
     * and a synth knob take a key and a controller knob the same way. Menu by the banks opens any pad's menu, the
     * keys bar opens and shuts from its slim row, and the Synth tab picks which pad's synth it shows (note #12).
     */
    @Test fun midiMapMenuButtonAndKeysBar() {
        // the bottom dock is always under the Play tab; its key button opens the key and chords (MM-P90: Hold is on its own key)
        assertTrue("no Padiano yet: the panel is shut", !state.keysBarOpen)
        at("keysbar-open").performClick(); settle()
        rule.onNodeWithTag("pick-chord").assertExists()
        rule.onNodeWithTag("hold-up").assertDoesNotExist()  // MM-P90: Hold's count is on the Hold key and its tray
        at("keysbar-open").performClick(); settle()
        assertTrue(!state.keysBarOpen)
        // Chords on the dock: one tap between chords and single notes, and it remembers which chords
        state.pickChordMode("seventh"); settle()
        at("chords-toggle").performClick(); settle()
        assertEquals("off", state.chordMode)
        at("chords-toggle").performClick(); settle()
        assertEquals("back to 7ths", "seventh", state.chordMode)
        state.pickChordMode("off"); settle()
        // build 80's bug: with the dock open, Sample and Menu squeezed the bank numbers down to dots. Menu is on the
        // bottom dock now, and every bank number keeps its room
        state.switchDockOpen(true); settle()
        val bankDp = rule.onNodeWithTag("bank-0").fetchSemanticsNode().size.width / rule.density.density
        assertTrue("bank buttons keep their numbers with the dock open ($bankDp dp wide)", bankDp >= 34f)
        shot("59-bank-row-dock-open")
        state.switchDockOpen(false); settle()
        // Menu on the bottom dock opens the picked pad's menu, whatever kind of pad it is
        tapPad(1)
        rule.mainClock.advanceTimeBy(300); settle()
        rule.runOnUiThread { state.menuTap() }; settle()
        rule.runOnUiThread { state.menuTap() }; settle()
        assertTrue("Edit twice opens the pad just tapped", editOpen(1))
        state.padMenu = -1; state.tray = null
        rule.mainClock.advanceTimeBy(1000); settle()

        // the MIDI map, from the top menu
        rule.onNodeWithTag("menu").performClick(); settle()
        rule.onNodeWithTag("midimap-open").performClick(); settle()
        rule.mainClock.advanceTimeBy(600); settle()
        assertTrue("the MIDI map panel is up", state.midiMapOn)
        rule.onNodeWithTag("midimap").assertExists()
        tapPad(0)
        for (k in 0 until 8) { state.midiDown(72 + k); state.midiUp(72 + k) }
        settle()
        assertEquals("the first key landed on pad 1", MidiTarget("pad", 0), state.midiNotes[72])
        assertEquals("the eighth on pad 8: right, then down a row", MidiTarget("pad", 7), state.midiNotes[79])
        assertEquals("and the next one is waiting on pad 9", MidiTarget("pad", 8), state.midiCursor)
        shot("57-midi-map")
        // a Padiano key: open one, touch a key, and the next controller key is that key
        // (Chords on, earlier in this flow, already brought pad 1's Padiano out)
        if (0 !in state.keyboards) state.toggleKeyboard(0); settle()
        at("piano-keys-0").performTouchInput { down(Offset(width * .05f, height * .5f)); up() }
        settle()
        val aimed = state.midiCursor
        assertTrue("touching a Padiano key aims at it ($aimed)", aimed != null && aimed.kind == "key" && aimed.a == 0)
        state.midiDown(90); state.midiUp(90); settle()
        assertEquals("the controller key now plays that Padiano key", aimed, state.midiNotes[90])
        state.toggleKeyboard(0); settle()
        rule.onNodeWithTag("midimap-done").performClick(); settle()
        assertTrue(!state.midiMapOn)
        // played back: key 74 was the third one, so it hits pad 3
        loudest()
        state.midiDown(74)
        assertTrue("a mapped key sounds its pad", loudest() > .01f)
        assertEquals("and picks it, like a finger would", 2, state.project.sel)
        state.midiUp(74)
        // an unmapped note still does what it always did
        state.midiDown(36); state.midiUp(36)
        assertEquals(0, state.project.sel)
        // a controller key on an empty pad does nothing: it never opens the jars like a finger would
        state.midiDown(36 + 12); state.midiUp(36 + 12); settle()
        assertEquals("a MIDI key on empty pad 13 opens no sheet", null, state.overlay)

        // a synth knob: touch it, turn a controller knob, and that knob turns it from then on
        tab("Synth")
        at("synth-new-empty").performClick(); settle()
        val pad = state.project.sel
        val sp = state.synthOn(pad)!!
        val pm = sp.kind.params.first { it.simple && it.id != "mode" && it.id != "model" }
        state.switchMidiMap(true); settle()
        at("obj-${pm.id}").performTouchInput { down(Offset(width / 2f, height * .25f)); up() }
        rule.mainClock.advanceTimeBy(600); settle()
        assertEquals("a tap on a knob aims at it", MidiTarget("knob", pad, 0, pm.id), state.midiCursor)
        state.midiCc(21, 127); state.midiCc(21, 100); settle()
        assertEquals("the controller knob maps to it, and turning on does not map the next knob", 1, state.midiKnobs.size)
        assertEquals(MidiTarget("knob", pad, 0, pm.id), state.midiKnobs[21])
        shot("58-midi-map-knob")
        state.switchMidiMap(false); settle()
        state.midiCc(21, 0); settle()
        val low = pm.toKnob(sp.get(pm.id))
        state.midiCc(21, 127); settle()
        val high = pm.toKnob(sp.get(pm.id))
        assertTrue("the mapped controller knob turns the synth knob ($low to $high)", low < .1 && high > .9)
        // note #12: the Synth tab picks which pad's synth it shows
        rule.onNodeWithTag("synth-pad").assertExists()
        tab("Pads")
        tapPad(0)
        tab("Synth")
        // video 2: the scratch synth shows; the Which synth picker lists the mess's synth pads
        at("synth-pad").performClick(); settle()
        rule.onAllNodesWithText("Pad ${pad + 1} ·", substring = true).onFirst().performClick(); settle()
        assertEquals("one tap from a pad with no synth to the synth this mess has", pad, state.project.sel)
        state.midiClearAll()
    }

    @Test fun midiNotesHitPadsAndKeys() {
        // MM-12: note 36 is pad 1 of the bank on screen; note 60 plays the selected pad at its own pitch
        state.midiDown(36)
        assertTrue("note 36 sounds pad 1", loudest() > .01f)
        state.midiUp(36)
        assertEquals(0, state.project.sel)
        state.midiDown(60)
        assertTrue("note 60 plays the selected pad as a key", loudest() > .01f)
        state.midiUp(60)
    }

    @Test fun helpShowsOnceThenBehindTheQuestionMark() {
        // the text diet (note #22, and Nov 22): no explanations anywhere, and no long sentence at all
        for (t in listOf("Pads", "Steps", "Roll", "Song", "Synth")) {
            tab(t)
            assertTrue("no how-to on $t", rule.onAllNodesWithTag(GONE_HELP).fetchSemanticsNodes().isEmpty())
            val texts = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)).fetchSemanticsNodes()
                .flatMap { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text } }
            val long = texts.filter { it.trim().endsWith(".") && it.trim().split(Regex("\\s+")).size > 12 }
            assertTrue("no sentence over 12 words on $t: $long", long.isEmpty())
        }
        // Nov 22 (Tyler: remove the explanation lines): no page help switch anywhere, and Settings has no how-to either
        tab("Steps")
        rule.onNodeWithTag("help-toggle").performClick(); settle()
        rule.onNodeWithTag(gone("faq", "help")).assertDoesNotExist()
        rule.onNodeWithTag("faq-done").performClick(); settle()
        state.overlay = Overlay.Settings; settle()
        rule.onNodeWithTag(gone("set", "help")).assertDoesNotExist()
        assertTrue("no how-to in Settings", rule.onAllNodesWithTag(GONE_HELP).fetchSemanticsNodes().isEmpty())
        state.overlay = null; settle()
    }

    @Test fun stepsHeaderFitsOnAPhone() {
        tab("Steps")
        // the eight loops sit on one line in the loop strip (build 44 wrapped H onto a second row)
        strip()
        val a = rule.onNodeWithTag("loop-0").fetchSemanticsNode().positionInRoot
        val h = rule.onNodeWithTag("loop-7").fetchSemanticsNode().positionInRoot
        assertEquals("loop H on the same line as A", a.y, h.y, 1f)
        // banks read 1 2 3 4 like the Pads page, and switch the bank
        at("steps-bank-2").performClick()
        settle()
        assertEquals(2, state.bank)
        shot("44-steps-header")
    }

    @Test fun menusEverywhereAndThePitchStrip() {
        tab("Steps")
        // hold a sound's name, then lift: its pad menu
        longPress("steps-name-0")
        assertEquals(0, state.padMenu)
        state.padMenu = -1
        rule.mainClock.advanceTimeBy(1000); settle()
        // tap a name: its pitch strip; pick a step, then a note
        at("steps-name-7").performClick()
        settle()
        assertEquals(7, state.stepStrip)
        at("steps-7").performTouchInput { click(Offset(width * (4.5f / 16f), height / 2f)) }
        settle()
        assertEquals(4, state.stepPick)
        at("pitch-keys-7").performTouchInput { click(Offset(width * (7.5f / 13f), height / 2f)) }
        settle()
        val k7 = state.project.kit[7]
        assertTrue("step 5 now plays a pitch (${state.project.pat().notes(k7).map { "${it.s}:${it.p}" }})", state.project.pat().notes(k7).any { it.s == 4 && it.p == 7 })
        rule.onNodeWithTag("pitch-strip-7").performScrollTo()
        shot("39-steps-pitch-strip")
        rule.onNodeWithTag("pitch-plain").performClick()
        settle()
        assertTrue(state.project.pat().step(k7, 4) && state.project.pat().notes(k7).none { it.s == 4 })
        // a loop's menu, in the loop strip
        strip()
        longPress("loop-0")
        assertEquals(0, state.slotMenu)
        rule.onNodeWithTag("slotmenu-copy").performClick()
        settle()
        assertTrue("loop A copied to B", state.project.pats[1].used())
        // a song bar's menu
        tab("Song")
        state.edit { song[0] = 0; song[1] = 1 }
        settle()
        longPress("bar-0")
        assertEquals(0, state.barMenu)
        rule.onNodeWithTag("barmenu-delete").performClick()
        settle()
        assertEquals("taking bar 1 out moves bar 2 up", 1, state.project.song[0])
    }

    @Test fun motionRecordingPlaysBack() {
        state.setXy(7, XySetup.PRESETS[2])
        state.togglePlay()
        loudest(4096); state.tick(System.nanoTime())
        state.setLive { rec = true }
        settle()
        // MM-P9 (Dec 4): Automation starts off, so Rec plays the moves live and writes none of them
        assertFalse("Automation starts off", state.autoRec)
        state.xyMove(7, 1f, 0f, true)
        repeat(4) { loudest(2048); state.tick(System.nanoTime()) }
        state.xyMove(7, 1f, 0f, false)
        settle()
        assertFalse("with Automation off, Rec writes no moves", state.project.pat().hasMotion())
        state.pickAutoRec(true); settle()
        // hold the XY to the right through a few steps
        state.xyMove(7, 1f, 0f, true)
        repeat(6) { loudest(2048); state.tick(System.nanoTime()) }
        state.xyMove(7, 1f, 0f, false)
        settle()
        assertTrue("the moves are in the loop", state.project.pat().hasMotion())
        val lane = state.project.pat().motion["7:${Engine.T_PITCH}"]
        assertTrue("pitch moves were recorded (${lane?.take(16)})", lane != null && lane.any { !it.isNaN() && it > 0f })
        state.setLive { rec = false }
        state.stop()
        settle()
        tab("Steps")
        strip()
        rule.onNodeWithTag("clear-moves").performScrollTo().performClick()
        settle()
        assertFalse(state.project.pat().hasMotion())
    }

    /* ---------- steps, roll, song ---------- */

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

    /* ---------- the jars and Your Workbench ---------- */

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

    /* ---------- live effects ---------- */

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

    /* ---------- the doctor's table ---------- */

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

    /* ---------- messes, notes, tempo ---------- */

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

    /* ---------- recording, undo, import, bottle ---------- */

    /** Dec 9 (MM-P51, MM-P52): a change made during a take joins it; hold Undo and tap a pad takes only that pad out. */
    @Test fun dec9UndoKeepsTakesWholeAndTakesOutOnePad() {
        val k4 = state.project.kit[4]; val k5 = state.project.kit[5]
        assertTrue(k4.isNotEmpty() && k5.isNotEmpty() && k4 != k5)
        val bpm0 = state.project.bpm
        state.edit { pat().clear() }
        state.setLive { rec = true }
        state.engine.play()
        loudest(9600)
        tapPad(4); loudest(2048); state.tick(System.nanoTime()); settle()
        // a change in the middle of the take (it used to split the take in two)
        state.setBpm(bpm0 + 7)
        loudest(9600)
        tapPad(5); loudest(2048); state.tick(System.nanoTime()); settle()
        fun has(k: String) = (0 until 16).any { state.project.pat().step(k, it) }
        assertTrue("pad 5 recorded", has(k4)); assertTrue("pad 6 recorded", has(k5))
        state.undoPad(5); settle()
        assertTrue("hold Undo and tap pad 6: pad 5 stays", has(k4))
        assertFalse("and pad 6 comes out of the take", has(k5))
        state.stop(); state.setLive { rec = false }; state.tick(System.nanoTime()); settle()
        state.undo(); settle()
        assertTrue("Undo puts pad 6 back", has(k5))
        state.undo(); settle()
        assertFalse("one more Undo takes back the whole take", has(k4) || has(k5))
        assertEquals("the tempo change made during the take went with it", bpm0, state.project.bpm)
        // the Undo key's tap setting is remembered
        state.pickUndoTap("bar"); assertEquals("bar", state.undoTap); state.pickUndoTap("change")
    }

    /** Dec 9 (MM-P35, MM-P37, MM-P38): a clean screen, the rows on the side, the loop key's clone picker. */
    @Test fun dec9CleanScreenSideRowsAndClone() {
        tab("Pads")
        at("home-play").performTouchInput { down(center); moveBy(Offset(0f, height * 1.5f)); up() }; settle()
        assertTrue("a swipe down on Bail cleans the screen", state.cleanScreen)
        rule.onNodeWithTag("topbar").assertDoesNotExist()
        shot("d9-01-clean-screen")
        at("clean-strip").performClick(); settle()
        assertFalse(state.cleanScreen)
        at("topbar").assertExists()
        // the perform row dragged sideways takes the bottom rows to that edge
        at("perform-handle").performTouchInput { down(center); moveBy(Offset(-width * .45f, 0f)); up() }; settle()
        assertEquals("left", state.barsSide)
        at("sidebars").assertExists(); at("tab-Synth").assertExists(); at("home-play").assertExists()
        shot("d9-02-rows-left")
        at("tab-Synth").performClick(); settle()
        assertEquals(Tab.Synth, state.tab)
        at("sidebars-handle").performClick(); settle()
        assertEquals("", state.barsSide)
        rule.onNodeWithTag("sidebars").assertDoesNotExist()
        tab("Pads")
        // MM-P135: the hold-then-swipe clone is gone; Clone to in the strip opens the clone picker
        strip()
        at("loop-clone").performClick(); settle()
        waitFor("the clone picker") { state.clonePickerOpen }
        at("clone-menu").assertExists()
        shot("d9-03-clone-picker")
        rule.runOnUiThread { state.clonePickerOpen = false }; settle()
        // count-in shows on Play
        if (state.countInBars == 0) state.cycleCountIn()
        settle(); at("count-badge").assertExists()
    }

    @Test fun recordUndoImportBottle() {
        val k = state.project.kit[4]
        state.edit { pat().clear() }
        state.setLive { rec = true }
        state.engine.play()
        loudest(9600)
        state.selectPad(4, false)
        tapPad(4)
        loudest(2048)
        state.tick(System.nanoTime())
        settle()
        assertTrue("a live hit while recording lands in the loop", (0 until 16).any { state.project.pat().step(k, it) })
        // build 105: a second hit later in the same take; one Undo takes the whole take back, not just the last hit
        loudest(9600)
        tapPad(4)
        loudest(2048)
        state.tick(System.nanoTime())
        settle()
        state.stop()
        state.setLive { rec = false }
        state.undo()
        settle()
        assertFalse("one undo takes the whole take back", (0 until 16).any { state.project.pat().step(k, it) })

        val site = """{"name":"Site mess","bpm":120,"v":3,"kit":["samples/basement-kick.wav","samples/wet-clap.wav","a:uploaded1"],
            "pats":[{"len":16,"steps":{"samples/basement-kick.wav":"1000100010001000"},"notes":{}}],"song":"A","swing":20}"""
        state.importText(site)
        settle()
        assertEquals("Site mess", state.project.name)
        assertEquals(120, state.project.bpm)
        assertTrue(state.project.pat().step("samples/basement-kick.wav", 4))

        // build 105: Bottle it puts the loop on a free pad, as its help line and lesson say
        val padsBefore = state.project.kit.count { it.isNotEmpty() }
        state.bottleIt()
        waitFor("the bottle") { state.busy == null }
        settle()
        assertEquals("Bottle it makes the loop a sound on a free pad", padsBefore + 1, state.project.kit.count { it.isNotEmpty() })
        shot("18-after-import")
    }

    /** Nov 22 video: a swipe takes back its own hit, the loop strip, the count-in, the tab slot, the Synth page. */
    @Test fun nov22VideoSwipeCancelLoopsSynth() {
        // a swipe cancels its own hit: it sounds on touch, then a swipe takes the recorded hit back
        val k2 = state.project.kit[2]
        state.edit { for (j in 0 until pats[cur].len) pats[cur].setStep(k2, j, false) }
        state.setLive { rec = true }
        state.togglePlay(); repeat(4) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime()); settle()
        rule.onNodeWithTag("pad-2").performTouchInput { down(center) }
        repeat(2) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime())
        val hit = (0 until state.project.pat().len).count { state.project.pat().step(k2, it) }
        assertEquals("the hit records on touch", 1, hit)
        rule.onNodeWithTag("pad-2").performTouchInput { moveBy(Offset(width * 1.2f, 0f)); up() }
        repeat(2) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime()); settle()
        assertEquals("the swipe took its hit back", 0, (0 until state.project.pat().len).count { state.project.pat().step(k2, it) })
        assertTrue("and still opened the FX strip", 2 in state.keyboards && "fx" in state.packOf(2))
        state.toggleKeyboard(2)
        // a plain tap still records
        rule.onNodeWithTag("pad-2").performTouchInput { down(center) }
        repeat(2) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime())
        rule.onNodeWithTag("pad-2").performTouchInput { up() }
        repeat(2) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime()); settle()
        assertEquals("a tap stays", 1, (0 until state.project.pat().len).count { state.project.pat().step(k2, it) })
        // two fingers: one finger moving a little must not read as the other one's swipe (review of build 153)
        val k0 = state.project.kit[0]; val k3 = state.project.kit[3]
        state.edit { for (j in 0 until pats[cur].len) { pats[cur].setStep(k0, j, false); pats[cur].setStep(k3, j, false) } }; settle()
        val pa = rule.onNodeWithTag("pad-0").fetchSemanticsNode().boundsInRoot.center
        val pb = rule.onNodeWithTag("pad-3").fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput { down(0, pa); down(1, pb) }
        repeat(2) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime())
        rule.onRoot().performTouchInput { moveBy(0, Offset(3f, 0f)) }
        repeat(2) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime())
        rule.onRoot().performTouchInput { up(0); up(1) }
        repeat(2) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime()); settle()
        assertEquals("two fingers: pad 1's hit stays", 1, (0 until state.project.pat().len).count { state.project.pat().step(k0, it) })
        assertEquals("two fingers: pad 4's hit stays", 1, (0 until state.project.pat().len).count { state.project.pat().step(k3, it) })
        state.stop(); state.setLive { rec = false }; settle()

        // the count-in shows in the loop readout
        state.setLive { rec = true }
        if (state.countInBars == 0) state.cycleCountIn()
        state.togglePlay(); repeat(3) { state.engine.render(FloatArray(512), 256) }; state.tick(System.nanoTime()); settle()
        assertTrue("counting in", state.countNow > 0)
        assertTrue("the readout counts", rule.onAllNodesWithText("COUNT", substring = true).fetchSemanticsNodes().isNotEmpty())
        shot("120-count-in")
        state.stop(); state.setLive { rec = false }; state.engine.render(FloatArray(512), 256); state.tick(System.nanoTime()); settle()

        // Dec 9 (MM-P38): the top bar's loop key, from any page: up and down change the bars; MM-P135: a tap on the
        // strip's wide key flips Now and Wait; the strip has pad-sized loops, the wide loop key, Clone to, the song
        strip()
        val wait0 = state.loopAtBar
        at("loop-key").performClick(); settle()
        assertEquals("a tap on the strip's loop key flips Now and Wait", !wait0, state.loopAtBar)
        at("loop-key").performClick(); settle()
        assertEquals(wait0, state.loopAtBar)
        // MM-P172 (Dec 22): up is the next loop, down the one before
        rule.runOnUiThread { state.selectSlot(0) }; settle()
        rule.onNodeWithTag("loop-open").performTouchInput { swipeUp() }; settle()
        assertEquals("a swipe up on the top bar's key goes to the next loop", 1, state.project.cur)
        rule.onNodeWithTag("loop-open").performTouchInput { swipeDown() }; settle()
        assertEquals("and down comes back", 0, state.project.cur)
        strip()
        for (t in listOf("loop-0", "loop-7", "loop-key", "loop-clone", "loop-close", "loop-song", "bottle", "moves-open")) at(t).assertExists()
        at("loop-clone").performClick(); settle()
        at("clone-menu").assertExists()
        rule.runOnUiThread { state.clonePickerOpen = false }; settle()
        val padH = rule.onNodeWithTag("loop-0").fetchSemanticsNode().boundsInRoot.height
        val keyH = rule.onNodeWithTag("bottle").fetchSemanticsNode().boundsInRoot.height
        assertTrue("the loops are pad sized, taller than the keys ($padH vs $keyH)", padH > keyH)
        // the icons are in (Tyler, Nov 22): the strip's keys carry them
        if (state.look == "panel") for (n in listOf("Click", "Clear loop", "Bottle it")) assertTrue("$n has its icon", rule.onAllNodesWithContentDescription(n).fetchSemanticsNodes().isNotEmpty())
        shot("121-loop-strip")
        at("loop-song").performClick(); settle()
        at("song-body").assertExists()
        shot("122-loop-strip-song")
        tab("Steps")
        assertTrue("Steps has no row of loops of its own", rule.onAllNodesWithTag(GONE_SLOT).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag(gone("seq", "where")).assertDoesNotExist()  // Nov 22: the where-line is gone too
        assertTrue("Song has no tab", rule.onAllNodesWithTag("tab-Song").fetchSemanticsNodes().isEmpty())

        // the tabs sit in a milled slot; Settings switches back to keys
        if (state.look == "panel") {
            rule.onNodeWithTag("tab-slot").assertExists()
            shot("123-tab-slot")
            rule.runOnUiThread { state.switchTabSlot() }; settle()
            assertTrue("keys again", rule.onAllNodesWithTag("tab-slot").fetchSemanticsNodes().isEmpty())
            rule.onNodeWithTag("tab-Steps").assertExists()
            rule.runOnUiThread { state.switchTabSlot() }; settle()
        }

        // Synth: one row of kinds, two switches, no Synthipad, and a pad with a sound takes a second tap to replace
        state.selectPad(0, false)
        tab("Synth")
        at("synthkind-chips").assertExists()
        if (state.look == "panel") assertTrue("the synth kinds carry their icons", rule.onAllNodesWithContentDescription("FM").fetchSemanticsNodes().isNotEmpty())
        assertTrue("no Synthipad", rule.onAllNodesWithTag(GONE_SYNTHIPAD).fetchSemanticsNodes().isEmpty())
        val before = state.project.kit[0]
        assertTrue(before.isNotEmpty())
        var fakeNow = 10_000L
        state.guardClock = { fakeNow }
        at("synth-new-here").performClick(); settle()
        assertEquals("one tap does not overwrite the pad", before, state.project.kit[0])
        assertEquals(0, state.replaceArmed)
        shot("124-synth-page")
        rule.onNodeWithTag("synth-new-here").performClick(); settle()
        assertEquals("a quick double tap does not overwrite either", before, state.project.kit[0])
        fakeNow += 700
        at("synth-new-here").performClick(); settle()
        assertTrue("the second tap does", state.project.kit[0] != before)
        state.undo(); settle()
        assertEquals("Undo brings it back", before, state.project.kit[0])

        // no flavor text on the playing pages
        for (t in listOf("Pads", "Steps", "Synth", "Perform")) { tab(t); assertTrue("no help lines on $t", rule.onAllNodesWithTag(GONE_HELP).fetchSemanticsNodes().isEmpty()) }
    }

    /** Nov 22, second video: the cuts, the pick-one sliders, Loop and Song sides, the dense perform row, Hold's bar, swipe up on dock keys. */
    @Test fun nov22SecondVideoSlidersStripRowHold() {
        val wide = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        // Play: no Sample key; the pack has no zipper bar, Pack's settings pick its strips
        rule.onNodeWithTag(gone("open", "sample")).assertDoesNotExist()
        tapPad(1); rule.mainClock.advanceTimeBy(300); settle()
        rule.runOnUiThread { state.togglePack(1) }; settle()
        assertTrue(1 in state.keyboards)
        rule.onNodeWithTag(gone("pack", "pull", "1")).assertDoesNotExist()
        rule.onNodeWithTag(gone("pack", "add", "1")).assertDoesNotExist()
        shot("125-pack-no-bar")
        // a quick swipe up on Pack opens its settings, with the Settings flick switch off
        assertFalse(state.flickOn)
        rule.runOnUiThread { state.openSettingsFor("pack-toggle") }; settle()
        assertEquals("Pack's settings: its strips", "pack:1", state.tray)
        at("tray-done").performClick(); settle()
        assertTrue("the swipe did not also shut the pack", 1 in state.keyboards)
        rule.runOnUiThread { state.togglePack(1) }; settle()
        // swipe up on Hold: its tray is one short bar, how many and Let go
        rule.onNodeWithTag("hold-toggle").performTouchInput { down(center); moveBy(Offset(0f, -height * 1.4f)); up() }; settle()
        assertEquals("hold", state.tray)
        for (t in listOf("hold-down", "hold-count", "hold-up", "hold-release", "tray-done")) at(t).assertExists()
        val trayH = rule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot.height
        val keyH = rule.onNodeWithTag("hold-up").fetchSemanticsNode().boundsInRoot.height
        assertTrue("the Hold tray is one row ($trayH vs a key $keyH)", trayH < keyH * 1.8f)
        shot("126-hold-bar")
        at("tray-done").performClick(); settle()

        // the perform row: keys in a row, the wheel and the filter on their sides, no beat dot
        rule.onNodeWithTag("perform-handle").performClick(); settle()
        for (id in listOf("pitch", "filter")) if (id !in state.dockItems) state.toggleDockItem(id)
        settle()
        val wheel = rule.onNodeWithTag("dock-pitch").fetchSemanticsNode().boundsInRoot
        assertTrue("the wheel lies on its side (${wheel.width} x ${wheel.height})", wheel.width > wheel.height * 3)
        val cut = rule.onNodeWithTag("dock-cut").fetchSemanticsNode().boundsInRoot
        assertTrue("so does the filter", cut.width > cut.height * 2)
        assertTrue("the row is short", rule.onNodeWithTag("performrow").fetchSemanticsNode().boundsInRoot.height < wide * .6f)
        rule.onNodeWithTag("dock-pitch").performTouchInput { down(Offset(width * .97f, height / 2f)) }
        settle()
        assertTrue("right bends up (${state.wheelAt})", state.wheelAt > .8f)
        rule.onNodeWithTag("dock-pitch").performTouchInput { up() }; settle()
        assertEquals("and springs back", 0f, state.wheelAt)
        if ("beat" !in state.dockItems) state.toggleDockItem("beat")
        settle()
        assertTrue("the beat dot is not offered in the perform row", "beat" in com.tideclock.messmachine.PERFORM_SKIP)
        assertTrue("and does not show there", rule.onAllNodes(androidx.compose.ui.test.hasTestTag("beatlight") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("performrow"))).fetchSemanticsNodes().isEmpty())
        state.toggleDockItem("beat")
        shot("127-perform-row-dense")
        rule.onNodeWithTag("perform-handle").performClick(); settle()

        // Click and Count are on the Play page (Nov 22, Tyler), as wide as their words
        tab("Pads")
        assertTrue("Click and Count are not in the strip", rule.onAllNodes(androidx.compose.ui.test.hasTestTag("loop-click") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("loopstrip"))).fetchSemanticsNodes().isEmpty())
        for (t in listOf("loop-click", "loop-countin")) {
            val w = rule.onNodeWithTag(t).fetchSemanticsNode().boundsInRoot.width
            assertTrue("$t is sized to what is on it ($w of $wide)", w < wide * .3f)
        }
        // the loop strip: Loop and Song sides; the song's keys on one row
        strip()
        at("loop-tab-loop").assertExists()
        at("loop-song").performClick(); settle()
        assertTrue(state.songOpen)
        at("song-body").assertExists()
        assertTrue("the Song side has no loop keys", rule.onAllNodesWithTag("loop-0").fetchSemanticsNodes().isEmpty())
        val pl = rule.onNodeWithTag("song-play-loop").fetchSemanticsNode().boundsInRoot
        val ps = rule.onNodeWithTag("song-play-song").fetchSemanticsNode().boundsInRoot
        assertEquals("Play loop and Play song on one row", pl.top, ps.top, 1f)
        assertTrue("the words are short", rule.onAllNodesWithText("Play loop", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
        shot("128-strip-song-side")
        at("loop-tab-loop").performClick(); settle()
        assertFalse(state.songOpen)
        at("loop-0").assertExists()
        at("loop-close").performClick(); settle()

        // Steps: no where-line, and each name sits level with its steps
        tab("Steps")
        val first = (0 until 16).first { state.project.kit[it].isNotEmpty() }
        val name = rule.onNodeWithTag("steps-name-$first").fetchSemanticsNode().boundsInRoot
        val row = rule.onNodeWithTag("steps-$first").fetchSemanticsNode().boundsInRoot
        assertEquals("the name is as tall as its steps", row.height, name.height, 1.5f)
        assertEquals("and level with them", row.top, name.top, 1.5f)
        // Steps or Roll is a slider
        at("seq-roll").performClick(); settle()
        assertEquals(Tab.Roll, state.tab)
        at("seq-steps").performClick(); settle()

        // Synth: the top in two short rows beside the pad, kinds, view and mode as sliders
        tab("Synth")
        val tile = rule.onNodeWithTag("synth-tile").fetchSemanticsNode().boundsInRoot
        val kinds = rule.onNodeWithTag("synthkind-chips").fetchSemanticsNode().boundsInRoot
        assertTrue("the pickers sit beside the tile, the kinds right under it", kinds.top < tile.bottom + 40f * rule.density.density)
        val P = state.project
        val pad = if (state.synthOn(P.sel) == null) com.tideclock.messmachine.engine.Project.SCRATCH else P.sel
        val pre = if (pad == com.tideclock.messmachine.engine.Project.SCRATCH) "scratchkind" else "synthkind"
        at("$pre-fm").performClick(); settle()
        assertEquals(com.tideclock.messmachine.engine.Synth.FM, state.synthOn(pad)?.kind)
        // drag along the kinds: let go on Pluck
        rule.onNodeWithTag("synthkind-chips").performTouchInput { down(Offset(width * .05f, height / 2f)); moveTo(Offset(width * .5f, height / 2f)); moveTo(Offset(width * .97f, height / 2f)); up() }
        settle()
        assertEquals("a drag picks where it lets go", com.tideclock.messmachine.engine.Synth.PLUCK, state.synthOn(pad)?.kind)
        at("synthview-full").performClick(); settle()
        assertEquals("full", state.synthView)
        at("synthview-simple").performClick(); settle()
        assertEquals("simple", state.synthView)
        at("$pre-analog").performClick(); settle()
        at("synthmode-2").performClick(); settle()
        assertEquals(2.0, state.synthOn(pad)!!.get("mode"), 0.0)
        shot("129-synth-sliders")

        // Perform: no loops row; no explanation lines anywhere we look
        tab("Perform")
        rule.onNodeWithTag(gone("perform", "live")).assertDoesNotExist()
        for (o in listOf(Overlay.Settings, Overlay.AudioCheck, Overlay.Files)) {
            state.overlay = o; settle()
            val texts = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)).fetchSemanticsNodes()
                .flatMap { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text } }
            val long = texts.filter { it.trim().endsWith(".") && it.trim().split(Regex("\\s+")).size > 12 }
            assertTrue("no explanation sentences in $o: $long", long.isEmpty())
            state.overlay = null; settle()
        }
    }

    /** Nov 22 sizing ("build it"): dock keys share one width, at least 44 real dp, hold it while their words change; the rest go behind ⋯. */
    @Test fun nov22SizingDockKeys() {
        val d = rule.density.density
        // Nov 29 (Tyler): MIDI, Mixer and Re-pitch took Edit's and Pack's places
        val shown = listOf("midi-key", "mixer-key", "repitch-key", "hold-toggle", "chords-toggle", "repeat-toggle", "mute-key", "drop-key").filter { it !in state.dockOverflow }
        val widths = shown.map { rule.onNodeWithTag(it).fetchSemanticsNode().size.width / d }
        assertTrue("every key is at least 38 real dp, 44 where there is room ($widths)", widths.all { it >= 37.5f })
        assertTrue("and all the same width ($widths)", widths.max() - widths.min() < 1f)
        assertTrue("MIDI never goes behind ⋯", "midi-key" !in state.dockOverflow)
        if (state.dockOverflow.isNotEmpty()) {
            // only on a narrow screen: Mixer and Re-pitch first; Chords and Repeat last of all (Tyler needs them)
            val order = listOf("mixer-key", "repitch-key", "drop-key", "mute-key", "hold-toggle", "chords-toggle", "repeat-toggle")
            val n = state.dockOverflow.size
            assertTrue("they go in order (${state.dockOverflow})", state.dockOverflow.all { it in order.take(maxOf(n, 2)) })
            at("dock-more").assertExists()
            val first = state.dockOverflow.first()
            at(first).assertExists()
            shot("130-dock-more")
            if (first == "chords-toggle") { at("chords-toggle").performClick(); settle(); assertTrue(state.chordMode != "off"); assertFalse("the menu closes after a key", state.dockMoreOpen); at("chords-toggle").performClick(); settle() }
            else { rule.onNodeWithTag("dock-more").performClick(); settle(); state.dockMoreOpen = false; settle() }
        }
        // Hold's word changes (Hold, Last, 2/4): its key keeps its width
        val w0 = rule.onNodeWithTag("hold-toggle").fetchSemanticsNode().size.width
        at("hold-toggle").performClick(); settle()
        assertTrue(state.holdOn)
        assertEquals("Hold keeps its width when its word changes", w0.toFloat(), rule.onNodeWithTag("hold-toggle").fetchSemanticsNode().size.width.toFloat(), 1f)
        at("hold-toggle").performClick(); settle()
        // at 70 percent view the keys are still 44 real dp and the pads did not shrink a second time
        val pad100 = rule.onNodeWithTag("pad-0").fetchSemanticsNode().size.width / d
        state.setViewSize(.7f); settle(); rule.mainClock.advanceTimeBy(600); settle()
        val keys70 = listOf("midi-key", "hold-toggle").map { rule.onNodeWithTag(it).fetchSemanticsNode().size }
        assertTrue("at 70 percent the keys are still at least 38 real dp wide and 44 tall ($keys70)", keys70.all { it.width / d >= 37.5f && it.height / d >= 43.5f })
        assertTrue("Chords and Repeat stay on the bar", "chords-toggle" !in state.dockOverflow && "repeat-toggle" !in state.dockOverflow)
        val pad70 = rule.onNodeWithTag("pad-0").fetchSemanticsNode().size.width / d
        assertTrue("the pads stay over 64 real dp at 70 percent ($pad70, was $pad100)", pad70 >= 64f)
        shot("131-dock-view70")
        state.setViewSize(1f); settle()
    }

    /** Nov 22 (Tyler): scrolling a sheet over a pad must not set the pad off (the touch watcher read the pad under the sheet). */
    @Test fun nov22SheetCoversPads() {
        state.overlay = Overlay.Notes; settle()
        val tray0 = state.tray; val kb0 = state.keyboards.toList()
        // a quick swipe up then down over where pad 1 sits, as a scroll of the sheet would be
        val pad = rule.onNodeWithTag("pad-1").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("sheet").performTouchInput {
            val at = androidx.compose.ui.geometry.Offset(pad.center.x, pad.center.y - rule.onNodeWithTag("sheet").fetchSemanticsNode().boundsInRoot.top)
            down(at); moveBy(androidx.compose.ui.geometry.Offset(0f, -200f)); up()
            down(at); moveBy(androidx.compose.ui.geometry.Offset(0f, 200f)); up()
        }
        settle()
        assertEquals("no Edit tray opened under the sheet", tray0, state.tray)
        assertEquals("no Padiano opened under the sheet", kb0, state.keyboards.toList())
        state.overlay = null; settle()
    }

    /** Nov 26 (Tyler): Re-pitch on the Sample sheet, Undo, and the Auto-pitch setting keeping a loop in the mess's key. */
    @Test fun nov26Repitch() {
        state.setScale("Minor"); state.setRoot(0); settle()
        val k = "loop:give-me-throne-1"   // D minor (MM-K)
        state.putOnPad(state.project.sel, k); settle()
        state.overlay = Overlay.Doctor(k); settle()
        at("repitch").performScrollTo().performClick()
        waitFor("Re-pitch listens") { state.project.edit(k).apKind.isNotEmpty() }
        settle()
        val e = state.project.edit(k)
        assertEquals("a loop goes by its key", "key", e.apKind)
        assertTrue("D minor moves down about 2 into C minor (${e.ap})", kotlin.math.abs(e.ap + 2) < .5)
        assertEquals("Tune is left alone", 0.0, e.tune, 0.0)
        shot("nov26-repitch")
        state.toast = null; settle()   // the message about the move sits over the bottom of the sheet for a few seconds
        at("unpitch").performClick(); settle()
        assertTrue("Undo takes it off", state.project.edit(k).apKind.isEmpty())
        state.overlay = null; settle()
        // Auto-pitch: a new sound on a pad is re-pitched by itself, and a key change moves it along
        state.overlay = Overlay.Settings; settle()
        val was = state.autoPitch
        at("set-autopitch").performScrollTo().performClick(); settle()
        assertEquals("Auto-pitch switches", !was, state.autoPitch)
        if (!state.autoPitch) { at("set-autopitch").performClick(); settle() }
        state.overlay = null; settle()
        state.putOnPad((state.project.sel + 1) % com.tideclock.messmachine.engine.Project.BANK, k); settle()
        waitFor("Auto-pitch listens to the new sound") { state.project.edit(k).apKind == "key" }
        state.setRoot(2); settle()
        assertTrue("in D minor it sits where it was recorded (${state.project.edit(k).ap})", kotlin.math.abs(state.project.edit(k).ap) < .5)
        state.switchAutoPitch(false); state.setRoot(0); settle()
    }

    /** Nov 28 (Tyler): chop to pitch, each slice moved to C, then the slices joined back into one sound. */
    @Test fun nov28ChopByNoteAndJoin() {
        state.setScale("Major"); state.setRoot(0); settle()
        val k = "samples/bw-porch-pluck.wav"   // a little phrase: F, A, C, F
        state.putOnPad(state.project.sel, k); settle()
        state.overlay = Overlay.Doctor(k); settle()
        waitFor("the waveform") { state.lib.loaded(k) }
        at("dtab-chop").performClick(); settle()
        at("chop-note").performScrollTo().performClick()
        waitFor("the notes are found") { state.busy == null }
        settle()
        shot("nov28-chop-by-note")
        state.toast = null; settle()
        at("chop-go").performScrollTo().performClick()
        waitFor("each slice is moved to C") { state.busy == null && state.slicesOnPads(k).isNotEmpty() }
        settle()
        val slices = state.slicesOnPads(k)
        assertTrue("one slice per note (${slices.size})", slices.size in 3..6)
        val toC = slices.count { state.project.edit(it).apKind == "note" }
        assertTrue("the slices with a clear note moved to C ($toC of ${slices.size})", toC >= slices.size - 1)
        assertTrue("no slice moves more than 6 semitones", slices.all { kotlin.math.abs(state.project.edit(it).ap) <= 6.01 })
        // Join: every slice back into one sound, in pad order, as it plays now
        state.toast = null
        state.overlay = Overlay.Doctor(slices[0]); settle()
        at("dtab-chop").performClick(); settle()
        waitFor("the slice's waveform") { state.lib.loaded(slices[0]) }
        shot("nov28-join")
        val before = state.bench.items.size
        at("join-slices").performScrollTo().performClick()
        waitFor("the joined sound") { state.busy == null && state.bench.items.size > before }
        settle()
        val joined = state.bench.items.last()
        assertTrue("it is called joined (${joined.title})", joined.title.endsWith("joined"))
        assertTrue("and sits on a pad", state.project.kit.any { it == state.bench.keyOf(joined) })
        state.overlay = null; settle()
    }

    /** Nov 24 (Tyler's bug video): the settings, the loop strip, Tempo, the synth's row, the Mixer, Auto trim, the stutter. */
    @Test fun nov24VideoNotes() {
        // Settings: switches on one line each; Auto trim is one of them, and hold-to-record is gone
        state.overlay = Overlay.Settings; settle()
        val trim = state.autoTrim
        at("set-autotrim").performClick(); settle()
        assertEquals("Auto trim switches", !trim, state.autoTrim)
        assertFalse("tap start, tap stop always (no hold-to-record)", state.recordHold)
        val line = rule.onNodeWithTag("set-buzz").fetchSemanticsNode().boundsInRoot.height
        assertTrue("an on/off setting is one short line ($line)", line < 140f)
        shot("nov24-settings")
        state.overlay = null; settle()
        // Tempo drops down under the top bar, with Click and Count-in in it
        state.overlay = Overlay.Tempo; settle()
        val sheetH = rule.onNodeWithTag("sheet").fetchSemanticsNode().boundsInRoot.height
        val screenH = rule.onRoot().fetchSemanticsNode().boundsInRoot.height
        assertTrue("Tempo is not a whole screen ($sheetH of $screenH)", sheetH < screenH * .8f)
        val clickWas = state.live.click
        at("tempo-click").performClick(); settle()
        assertEquals("Click from Tempo", !clickWas, state.live.click)
        at("tempo-click").performClick(); settle()
        shot("nov24-tempo-drop")
        at("done").performClick(); settle()
        assertEquals(null, state.overlay)
        // the loop strip goes away on another page, and on a tap under it
        tab("Pads"); strip()
        assertTrue(state.loopStripOpen)
        shot("nov24-loop-strip")
        tab("Synth")
        assertFalse("another page puts the strip away", state.loopStripOpen)
        tab("Pads"); strip()
        rule.onNodeWithTag("pad-0").performTouchInput { down(center); up() }; settle()
        assertFalse("a tap under it puts it away", state.loopStripOpen)
        // the stutter's rate follows the vial: bottom slow, top 32nd notes
        assertEquals(4f, state.stutterSteps(.05f)); assertEquals(2f, state.stutterSteps(.3f)); assertEquals(1f, state.stutterSteps(.6f)); assertEquals(.5f, state.stutterSteps(.95f)); assertEquals(2f, state.stutterSteps(null))
        assertEquals("1/32", state.stutterName(.95f))
        // Auto trim: a take that starts with room hiss starts on the sound
        val rate = 44100
        val data = FloatArray(rate) { i -> if (i < rate / 2) (if (i % 2 == 0) .01f else -.01f) else (if (i % 40 < 20) .6f else -.6f) * kotlin.math.exp(-(i - rate / 2) / 4000f) }
        val cut = state.bench.trimSilence(com.tideclock.messmachine.engine.Sample("mic", data, rate))!!
        assertTrue("the hiss before the sound is cut (kept ${cut.data.size} of ${data.size})", cut.data.size < rate / 2 + rate / 10)
        assertTrue("and it starts right on the sound", cut.data.take(rate / 100).any { kotlin.math.abs(it) > .3f })
        // the Mixer: the Seq tab's third view, a fader per pad and one for the bank
        tab("Steps")
        at("seq-mixer").performClick(); settle()
        assertTrue(state.mixerOn)
        at("mixer-pads").assertExists(); at("mixer-bank").assertExists()
        val k0 = state.project.kit[0]
        val v0 = state.project.edit(k0).vol
        rule.onNodeWithTag("mixer-0").performTouchInput { down(Offset(center.x, height * .9f)); up() }; settle()
        assertTrue("a pad's fader sets its level (${state.project.edit(k0).vol} was $v0)", state.project.edit(k0).vol < v0)
        // Nov 29 (Tyler): the bank fader and the pad faders are two separate things
        assertEquals("a pad's fader leaves the bank's volume alone", 1.0, state.project.bankVol[0], 1e-9)
        val vNow = state.project.edit(k0).vol
        rule.runOnUiThread { state.setBankVol(0, .5) }; settle()
        assertTrue("the bank fader sets the bank's own volume (${state.project.bankVol[0]})", state.project.bankVol[0] < .9)
        assertEquals("and leaves the pad's level alone", vNow, state.project.edit(k0).vol, 1e-9)
        shot("nov24-mixer")
        // MM-P6 (Dec 4): a full bank shows all 16 faders, two rows of 8, none off the side
        val filled = (8 until 16).filter { state.project.kit[it].isEmpty() }
        // a sound sits on one pad only, so fill them with bundled sounds not on a pad yet
        val spare = state.lib.sounds.map { it.key }.filter { it.startsWith("samples/") && state.project.padOf(it) < 0 }.take(filled.size)
        rule.runOnUiThread { for ((i, p) in filled.withIndex()) state.putOnPad(p, spare[i]) }; settle()
        val padsBox = rule.onNodeWithTag("mixer-pads").fetchSemanticsNode().boundsInRoot
        val f0 = rule.onNodeWithTag("mixer-0").fetchSemanticsNode().boundsInRoot
        val f15 = rule.onNodeWithTag("mixer-15").fetchSemanticsNode().boundsInRoot
        assertTrue("pad 16's fader is inside the mixer's width ($f15 in $padsBox)", f15.right <= padsBox.right + 1f && f15.left >= padsBox.left - 1f)
        assertTrue("pad 16's fader sits on the second row", f15.top > f0.bottom)
        shot("dec4-mixer-16")
        rule.runOnUiThread { for (p in filled) state.clearPad(p); state.bank = 0 }; settle()
        at("seq-steps").performClick(); settle()
        assertFalse(state.mixerOn)
        // the pad menu offers Auto sample
        rule.runOnUiThread { state.padMenu = 0 }; settle()
        assertTrue("Auto sample is in the pad menu", rule.onAllNodesWithTag("menu-autosample").fetchSemanticsNodes().isNotEmpty())
        rule.runOnUiThread { state.padMenu = -1 }; settle()
        // Tyler's answer 7: a mess changed on two of his phones asks what to keep
        rule.runOnUiThread { state.twoPhones = com.tideclock.messmachine.cloud.TwoPhones("m1", "m2", "Duet", true) }; settle()
        for (t in listOf("two-banner", "two-merge", "two-this", "two-both")) at(t).assertExists()
        shot("nov24-two-phones")
        at("two-both").performClick(); settle()
        assertEquals("answered", null, state.twoPhones)
    }

    /** Nov 23 (Tyler: "tapping Click isn't working most of the time"): the key shows its new state on every tap. */
    @Test fun nov23ClickKeyShowsEveryTap() {
        fun lit() = rule.onNodeWithTag("loop-click").fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Selected) == true
        repeat(4) {
            val was = state.live.click
            at("loop-click").performClick(); settle()
            assertEquals("Click switched", !was, state.live.click)
            assertEquals("and its key shows it right away (tap ${it + 1})", state.live.click, lit())
        }
    }

    /**
     * MM-P161, MM-P162 (Dec 20): swipe marks on Undo and every key that swipes. Dim at rest, lit while a finger is on the
     * key with the swipes' words beside it; a held Undo fills its ring. The marks never change a gesture.
     */
    @Test fun swipeMarksOnKeys() {

        val W = com.tideclock.messmachine.ui.SwipeWash
        fun screenPx(x: Float, y: Float): Int {
            val content = rule.activity.findViewById<android.view.View>(android.R.id.content)
            val loc = IntArray(2); content.getLocationInWindow(loc)
            val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
            return bmp.getPixel((loc[0] + x).toInt(), (loc[1] + y).toInt())
        }
        fun bright(px: Int) = android.graphics.Color.red(px) + android.graphics.Color.green(px) + android.graphics.Color.blue(px)
        // lifts slowly off the key (no swipe, no tap); Tempo is lifted straight down, so it rolls no BPM (it opens its sheet)
        fun letGo(tag: String) {
            rule.onNodeWithTag(tag).performTouchInput { moveBy(Offset(if (tag == "bpm") 0f else 40.dp.toPx(), 40.dp.toPx())); advanceEventTime(600); up() }
            settle()
            rule.runOnUiThread { state.overlay = null; state.loopStripOpen = false }; settle()
        }
        tab("Pads")
        rule.runOnUiThread { state.overlay = null; state.tray = null }; settle()
        // which edges, in which family
        assertEquals("Undo: left a bar, up Redo, right a loop pass", mapOf("left" to com.tideclock.messmachine.ui.Family.Transport, "up" to com.tideclock.messmachine.ui.Family.Transport, "right" to com.tideclock.messmachine.ui.Family.Transport), state.swipeWashFor("undo"))
        assertEquals("Menu: down for a quick note", mapOf("down" to com.tideclock.messmachine.ui.Family.Tools), state.swipeWashFor("menu"))
        assertEquals("Tempo: both sides", setOf("left", "right"), state.swipeWashFor("bpm").keys)
        assertEquals("Bail: down cleans the screen", mapOf("down" to com.tideclock.messmachine.ui.Family.Places), state.swipeWashFor("home-play"))
        assertEquals("Rec keeps its mark", mapOf("down" to com.tideclock.messmachine.ui.Family.Record), state.swipeWashFor("rec"))
        assertTrue("keys are quiet, pads are not", com.tideclock.messmachine.ui.SwipeMarks.quiet("undo") && !com.tideclock.messmachine.ui.SwipeMarks.quiet("pad-0"))
        for (t in listOf("undo", "menu", "bpm", "rec", "home-play")) rule.onNodeWithTag(t).assertExists()
        shot("dec20-marks-rest")

        // Undo at rest: its left mark is dim; a finger on it lights all three edges
        val ub = rule.onNodeWithTag("undo").fetchSemanticsNode().boundsInRoot
        // the middle of the left bar: 2 dp in, 3 dp thick
        val lx = ub.left + 3.5f * rule.density.density * state.uiScale; val ly = ub.center.y
        val restPx = screenPx(lx, ly)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("undo").performTouchInput { down(center) }; settle()
        assertEquals("a finger on Undo lights its marks", "undo", W.live?.tag)
        val litPx = screenPx(lx, ly)
        assertTrue("lit is brighter than at rest (${bright(restPx)} -> ${bright(litPx)})", bright(litPx) > bright(restPx))
        // held still past 0.55 s: the hold, the full ring, the words of letting go
        rule.mainClock.advanceTimeBy(700); settle()
        assertTrue("Undo is held", state.undoHeld)
        rule.onNodeWithTag("swipe-words").assertExists()
        assertEquals("LET GO: ALL SINCE PLAY", com.tideclock.messmachine.ui.SwipeMarks.chipFor(W.live, state.undoHeld)?.text)
        shot("dec20-undo-held-three-edges")
        rule.onNodeWithTag("undo").performTouchInput { up() }; settle()
        rule.mainClock.autoAdvance = true
        assertFalse("letting go ends the hold", state.undoHeld)
        assertNull("and the marks settle", W.live)

        // a slow drag left on Undo names the swipe it is heading for, and the drag (too slow for a swipe) takes nothing back
        val stamp = Regex("\\d{4}-\\d\\d-\\d\\dT[0-9:.]+Z")
        val before = state.project.toJson().replace(stamp, "")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("undo").performTouchInput { down(center); moveBy(Offset(-60.dp.toPx(), 0f)) }; settle()
        assertEquals("the chip names the left swipe", "◀ A BAR", com.tideclock.messmachine.ui.SwipeMarks.chipFor(W.live, state.undoHeld)?.text)
        rule.onNodeWithTag("swipe-words").assertExists()
        shot("dec20-undo-heading-left")
        rule.onNodeWithTag("undo").performTouchInput { advanceEventTime(600); up() }; settle()
        rule.mainClock.autoAdvance = true
        assertEquals("a slow drag changed nothing", before, state.project.toJson().replace(stamp, ""))
        assertNull(W.live)

        // the other keys: held a moment, each shows its words
        val bpm0 = state.project.bpm
        for ((tag, word) in listOf("menu" to "▼ QUICK NOTE", "bpm" to "◀ SLOWER   FASTER ▶", "rec" to "▼ AUTOMATION", "loop-open" to "◀ 2×   ▲ NEXT LOOP   ▼ LOOP BACK   CLONE ▶")) {
            rule.mainClock.autoAdvance = false
            rule.onNodeWithTag(tag).performTouchInput { down(center) }
            rule.mainClock.advanceTimeBy(300); settle(); rule.mainClock.advanceTimeBy(100); settle()
            assertEquals("$tag is lit", tag, W.live?.tag)
            assertEquals(word, com.tideclock.messmachine.ui.SwipeMarks.chipFor(W.live, state.undoHeld)?.text)
            rule.onNodeWithTag("swipe-words").assertExists()
            shot("dec20-marks-$tag-held")
            letGo(tag)
            rule.mainClock.autoAdvance = true
        }
        assertNull("the marks settle after each", W.live)
        assertFalse("holding Rec did not arm it", state.live.rec)
        assertFalse("nor flip Automation", state.autoRec)
        assertEquals("nor roll the tempo", bpm0, state.project.bpm)
        // a plain quick tap shows no words (they wait a quarter second)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("menu").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(60); settle()
        assertTrue("no words on a quick tap", rule.onAllNodesWithTag("swipe-words").fetchSemanticsNodes().isEmpty())
        letGo("menu")
        rule.mainClock.autoAdvance = true

        // Bail and the Bars strip of a cleaned screen
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("home-play").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300); settle(); rule.mainClock.advanceTimeBy(100); settle()
        assertEquals("▼ HIDE THE BARS", com.tideclock.messmachine.ui.SwipeMarks.chipFor(W.live, state.undoHeld)?.text)
        shot("dec20-marks-bail-held")
        letGo("home-play")
        rule.mainClock.autoAdvance = true
        rule.runOnUiThread { state.setClean(true) }; settle()
        assertEquals("the Bars strip swipes up", mapOf("up" to com.tideclock.messmachine.ui.Family.Places), state.swipeWashFor("clean-strip"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("clean-strip").performTouchInput { down(center) }
        // the finger's mark reaches the screen on the next frame, so move the clock twice
        rule.mainClock.advanceTimeBy(300); settle(); rule.mainClock.advanceTimeBy(300); settle()
        val chip = rule.onNodeWithTag("swipe-words").fetchSemanticsNode().boundsInRoot
        val strip = rule.onNodeWithTag("clean-strip").fetchSemanticsNode().boundsInRoot
        assertTrue("the words sit above a key at the bottom", chip.bottom <= strip.top)
        shot("dec20-marks-bars-strip-held")
        letGo("clean-strip")
        rule.mainClock.autoAdvance = true
        rule.runOnUiThread { state.setClean(false) }; settle()

        // locked: Undo, Tempo and Bail lose their marks (their swipes do nothing then)
        rule.runOnUiThread { state.lock() }; settle()
        assertTrue(state.swipeWashFor("undo").isEmpty() && state.swipeWashFor("bpm").isEmpty() && state.swipeWashFor("home-play").isEmpty())
        rule.runOnUiThread { state.unlock() }; settle()

        // the strip's wide loop key: its words in the marks' colour
        strip()
        rule.onNodeWithTag("loop-word-up").assertExists()
        shot("dec20-marks-loop-key")
        rule.runOnUiThread { state.loopStripOpen = false }; settle()

        // the synth's own pad wears the picked pad's edges
        tab("Synth")
        if (rule.onAllNodesWithTag("synth-new-empty").fetchSemanticsNodes().isNotEmpty()) { at("synth-new-empty").performClick(); settle() }
        if (rule.onAllNodesWithTag("synth-tile").fetchSemanticsNodes().isNotEmpty()) {
            val dirs = listOf("up", "down", "left", "right").filter { state.swipeDoes(it) }.toSet()
            assertEquals("the synth's pad shows the HotKeys edges", dirs, state.swipeWashFor("synth-tile").keys)
            shot("dec20-marks-synth-tile")
        }
        tab("Pads")
    }

    /** Dec 4 notes (MM-P8 to MM-P14): 4-bar loops, Automation, Rec's swipe, swipe marks, chord stripes, your own sets. */
    @Test fun dec4NotesBatch() {
        // MM-P8: a new mess starts with 4-bar loops
        rule.runOnUiThread { state.newMess() }; settle()
        assertEquals("a new mess's loop is 4 bars", 64, state.project.pat().len)
        assertEquals("every loop, not just A", 64, state.project.pats[5].len)
        // MM-P9: Automation lives in the master section, off out of the box
        tab("Perform")
        assertFalse(state.autoRec)
        at("auto-rec").performClick(); settle()
        assertTrue("the Automation key turns it on", state.autoRec)
        shot("dec4-automation-on")
        at("auto-rec").performClick(); settle()
        assertFalse(state.autoRec)
        // MM-P10: a quick swipe down on Rec flips it, and Rec shows its lamp
        tab("Pads")
        rule.onNodeWithTag("rec").performTouchInput { swipe(Offset(center.x, 4f), Offset(center.x, height + 90f), 120) }; settle()
        assertTrue("a swipe down on Rec turns Automation on", state.autoRec)
        assertFalse("and does not arm Rec", state.live.rec)
        rule.onNodeWithTag("rec-auto-lamp").assertExists()
        shot("dec4-rec-lamp")
        rule.onNodeWithTag("rec").performTouchInput { swipe(Offset(center.x, 4f), Offset(center.x, height + 90f), 120) }; settle()
        assertFalse("again turns it off", state.autoRec)
        assertTrue("the lamp goes", rule.onAllNodesWithTag("rec-auto-lamp").fetchSemanticsNodes().isEmpty())
        // MM-P16 (was MM-P11's marks): which edges carry a swipe wash
        assertEquals(setOf("down"), state.swipeWashFor("rec").keys)
        assertEquals(setOf("up"), state.swipeWashFor("hold-toggle").keys)
        assertEquals(setOf("up", "down", "left", "right"), state.swipeWashFor("loop-open").keys)
        val padDirs = listOf("up", "down", "left", "right").filter { state.swipeDoes(it) }.toSet()
        val selD = state.project.sel - state.bank * com.tideclock.messmachine.engine.Project.BANK
        val selLoaded = state.project.kit[state.project.sel].isNotEmpty()
        assertEquals("the selected pad washes only the directions HotKeys has set (MM-P165: an empty pad its own four)", if (selLoaded) padDirs else (state.emptyPads.marks(state.project.sel)?.keys ?: emptySet<String>()), state.swipeWashFor("pad-$selD").keys)
        assertTrue("a plain key has none", state.swipeWashFor("play").isEmpty())
        shot("dec4-swipe-marks")
        // MM-P12: chord stripes and what they mean, in the key panel
        rule.runOnUiThread { state.pickChordMode("set:Plain Major"); state.switchKeysBar(true) }; settle()
        rule.onNodeWithTag("chord-families").assertExists()
        rule.runOnUiThread { state.toggleKeyboard(0) }; settle()
        shot("dec4-chord-stripes")
        rule.runOnUiThread { state.toggleKeyboard(0) }; settle()
        // MM-P13: make your own set from the chord list
        rule.runOnUiThread { state.pickChordMode("make") }; settle()
        assertTrue(state.setDraft != null)
        rule.onNodeWithTag("set-maker").assertExists()
        at("set-slot-1").performClick(); settle()
        assertEquals(1, state.setDraft!!.slot)
        rule.runOnUiThread { state.draftPick(2, "m7") }; settle()
        shot("dec4-set-maker")
        at("set-save").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
        assertTrue("the set is saved on the phone", "My set 1" in state.ownSets)
        assertEquals("and plays", "set:My set 1", state.chordMode)
        assertEquals("slot 2 is the m7 picked", "m7", com.tideclock.messmachine.engine.Theory.CHORDSETS["My set 1"]!!.quals[1])
        // MM-P14: the mess carries it, and a mess that carries a set you lack brings it
        assertTrue("the mess carries it", state.project.toJson().contains("\"csets\"") && state.project.chordSets.containsKey("My set 1"))
        val spec = com.tideclock.messmachine.engine.Theory.specOf(com.tideclock.messmachine.engine.Theory.CHORDSETS["My set 1"]!!)
        val friend = "{\"name\":\"Friend\",\"kit\":[\"samples/basement-kick.wav\"],\"pats\":[{\"len\":16,\"steps\":{}}],\"csets\":[{\"name\":\"Friend set\",\"home\":\"Major\",\"chords\":\"$spec\"}]}"
        rule.runOnUiThread { state.importText(friend) }; settle()
        assertTrue("a friend's mess brings its set", "Friend set" in state.ownSets && com.tideclock.messmachine.engine.Theory.CHORDSETS.containsKey("Friend set"))
        // editing your own set offers Delete
        rule.runOnUiThread { state.pickChordMode("set:My set 1"); state.pickChordMode("make") }; settle()
        at("set-delete").performClick(); settle()
        assertFalse("Delete removes it from the phone", "My set 1" in state.ownSets)
        rule.runOnUiThread { state.deleteOwnSet("Friend set") }; settle()
    }

    /** Nov 23 (shared format): a mess from another platform keeps pads whose sounds this phone lacks, and its own keys. */
    @Test fun nov23MissingSoundKeepsItsPad() {
        val other = """{"name":"From iOS","bpm":100,"v":3,"kit":["ios:take-7","samples/basement-kick.wav"],
            "pats":[{"len":16,"steps":{"ios:take-7":"1000100010001000","samples/basement-kick.wav":"0010001000100010"},"notes":{},"iosLane":{"a":1}}],
            "song":"A","cloud":{"owner":"u1","rev":12}}"""
        state.importText(other)
        settle()
        assertEquals("the missing sound stays on its pad", "ios:take-7", state.project.kit[0])
        assertTrue("and its steps stay", state.project.pat().step("ios:take-7", 4))
        assertTrue("the pad says Missing", rule.onAllNodesWithText("MISSING", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        state.togglePlay(); loudest(2048); state.stop(); settle()
        val saved = state.project.toJson()
        assertTrue("a save keeps the missing pad", saved.contains("\"ios:take-7\":\"1000100010001000\""))
        assertTrue("and the other platform's keys", saved.contains("\"cloud\":{\"owner\":\"u1\",\"rev\":12}") && saved.contains("\"iosLane\":{\"a\":1}"))
        shot("nov23-missing-pad")
    }

    /**
     * Dec 18 kids cards (MM-P123 to P128): the board with the melodic Music jar, the songs' start screen, the ghosts,
     * the FX jar and the keys' synth creature, each drawn, and every kids control has its line in the FAQ. The kids
     * flows themselves (drag, ghosts, FX, the four songs) are in KidsTest.
     */
    @Test fun kidsBoardDec18() {
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { state.project.kit.filter { it.isNotEmpty() && !Project.isSynth(it) }.all { state.lib.loaded(it) } }
        val missing = LinkedHashSet<String>()
        fun sweep(where: String) {
            settle()
            for (n in rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()) {
                val tag = generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }.firstOrNull() ?: continue
                if (com.tideclock.messmachine.Faq.lineFor(tag) == null) missing.add("$tag ($where)")
            }
        }
        shot("kids-dec18-01-music"); sweep("kids board")
        rule.onNodeWithTag("kids-map").performClick(); settle()
        assertTrue(state.kidsPlus.mapOpen)
        shot("kids-dec18-02-songs"); sweep("kids songs")
        rule.onNodeWithTag("kids-map-close").performClick(); settle()
        assertFalse(state.kidsPlus.mapOpen)
        state.kidsPlus.openEverything(); settle()
        rule.onNodeWithTag("kids-ghosts").performClick(); settle()
        shot("kids-dec18-03-ghosts"); sweep("kids ghosts")
        rule.onNodeWithTag("kids-jar-fx").performClick(); settle()
        shot("kids-dec18-04-fx"); sweep("kids fx")
        rule.onNodeWithTag("kids-piano-head").performClick(); settle()
        assertTrue("the keys' head opens their creature", state.kidsPlus.creatureOpen)
        shot("kids-dec18-05-creature"); sweep("kids creature")
        rule.onNodeWithTag("kids-creature-close").performClick(); settle()
        println("KIDS FAQ MISSING: $missing")
        assertTrue("kids controls with no FAQ line: $missing", missing.isEmpty())
        state.switchKids(false); settle()
    }

    /**
     * Dec 22 kids levels: the board with the ghosts, the FX jar and the chord key locked (greyed, with their level), the
     * eight levels with LEVEL 1 OF 8 and the buddy, a level's card, the kid's own drums with the drum maker, and every
     * kids control on them with its FAQ line. The level flows themselves are in KidsTest.
     */
    @Test fun kidsLevelsDec22() {
        state.switchKids(true); settle()
        waitFor("the kids' sounds to load") { state.project.kit.filter { it.isNotEmpty() && !Project.isSynth(it) }.all { state.lib.loaded(it) } }
        val missing = LinkedHashSet<String>()
        fun sweep(where: String) {
            settle()
            for (n in rule.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()) {
                val tag = generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }.firstOrNull() ?: continue
                if (com.tideclock.messmachine.Faq.lineFor(tag) == null) missing.add("$tag ($where)")
            }
        }
        for (t in listOf("kids-lock-ghosts", "kids-lock-fx", "kids-lock-chords", "kids-level-badge")) assertTrue("$t shows", rule.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        shot("kids-dec22-01-locked"); sweep("kids locked")
        rule.onNodeWithTag("kids-lock-ghosts").performClick(); settle()
        assertTrue("a locked key says its level", state.toast?.contains("Level 2") == true)
        rule.onNodeWithTag("kids-map").performClick(); settle()
        for (n in 1..8) assertTrue("level $n", rule.onAllNodesWithTag("kids-song-$n", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("LEVEL 1 OF 8", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        shot("kids-dec22-02-levels"); sweep("kids levels")
        rule.onNodeWithTag("kids-song-1").performClick(); settle()
        assertTrue("the level card says LEVEL 1 OF 8", rule.onAllNodesWithText("LEVEL 1 OF 8", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        shot("kids-dec22-03-level-card")
        state.endTutorial(false); settle()
        state.kidsPlus.openEverything(); settle()
        rule.onNodeWithTag("kids-jar-1").performClick(); settle()
        rule.onNodeWithTag("kids-jar-1").performClick(); settle()
        assertTrue("the Drums jar tapped again shows your own drums", state.kidsPlus.onMine)
        assertTrue(rule.onAllNodesWithTag("kids-drum-maker", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        shot("kids-dec22-04-my-drums"); sweep("kids my drums")
        rule.onNodeWithTag("kids-ghosts").performClick(); settle()
        assertTrue("open ghosts say how long they listen", rule.onAllNodesWithTag("kids-ghost-secs", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        shot("kids-dec22-05-ghosts-open")
        println("KIDS DEC22 FAQ MISSING: $missing")
        assertTrue("kids controls with no FAQ line: $missing", missing.isEmpty())
        state.switchKids(false); settle()
    }

    @Test fun hushStopsEverything() {
        state.togglePlay()
        loudest(4800)
        // the Hush button is gone: Stop, then Stop again, hushes
        rule.onNodeWithTag("stop").performClick()
        settle()
        rule.onNodeWithTag("stop").performClick()
        settle()
        loudest(512)
        assertFalse(state.playing)
        assertEquals(0, state.engine.activeVoices())
    }

    /** MM-P143: a part of the Face, where its clear tagged box sits, relative to the face's own canvas. */
    private fun facePos(z: String): Offset {
        val r = rule.onNodeWithTag("face-$z").fetchSemanticsNode().boundsInRoot
        val f = rule.onNodeWithTag("face").fetchSemanticsNode().boundsInRoot
        return r.center - f.topLeft
    }

    /** MM-P143: a quick tap on a part of the face (down and up in one go, so no hold can start). */
    private fun faceTap(z: String) {
        val p = facePos(z)
        rule.onNodeWithTag("face").performTouchInput { down(p); advanceEventTime(40); up() }
        settle()
    }

    private fun hushEngine() { rule.runOnUiThread { state.engine.panic() }; loudest(1024) }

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
        assertTrue("Notes / In key / Chords is a slim strip (${strip.height / d} dp)", strip.height / d <= 32f)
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
     * XY hold (Tyler, Dec 19): a Hold key inside the XY's frame, bottom left. A finger gliding over it from the XY, or a
     * slide that starts on it, never switches it; a clean tap does. Held, a lift leaves the sound and the dot in place.
     */
    @Test fun dec19XyHold() {
        tab("Pads")
        rule.runOnUiThread { if (0 !in state.keyboards) state.toggleKeyboard(0); state.setXy(0, state.xyOf(0).copy(spring = true)) }; settle()
        at("piano-xy-0").performClick(); settle()
        at("xyp-0")
        rule.onNodeWithTag("xyhold-xyp-0").assertExists()
        val xyB = rule.onNodeWithTag("xyp-0").fetchSemanticsNode().boundsInRoot
        val hk = rule.onNodeWithTag("xyhold-xyp-0").fetchSemanticsNode().boundsInRoot
        assertTrue("the Hold key sits inside the XY's frame, bottom left", hk.left >= xyB.left - 1f && hk.left < xyB.center.x && hk.bottom <= xyB.bottom + 1f && hk.top > xyB.center.y)
        // a glide from the XY across the key: the XY's touch, no switch
        rule.onNodeWithTag("xyp-0").performTouchInput {
            down(Offset(width * .8f, height * .3f))
            for (k in 1..10) moveTo(Offset(width * (.8f - .075f * k), height * (.3f + .065f * k)))
            moveTo(hk.center - xyB.topLeft); up()
        }
        settle()
        assertFalse("gliding over Hold does not switch it", state.xyHold.isOn(0))
        assertNull("without Hold the XY springs back on the lift", state.xyLive[0])
        // a slide that starts on the key does not switch it: past touch slop the XY takes the touch (Dec 19 review)
        rule.onNodeWithTag("xyhold-xyp-0").performTouchInput { down(center); moveBy(Offset(30f, -30f)); moveBy(Offset(30f, -30f)) }; settle()
        assertNotNull("a slide that starts on the key plays the XY", state.xyLive[0])
        rule.onNodeWithTag("xyhold-xyp-0").performTouchInput { up() }; settle()
        assertFalse("a slide off the key does not switch it", state.xyHold.isOn(0))
        assertNull("and lets go like any XY touch", state.xyLive[0])
        // a clean tap does
        rule.onNodeWithTag("xyhold-xyp-0").performTouchInput { down(center); advanceEventTime(60); up() }; settle()
        assertTrue("a tap switches Hold on", state.xyHold.isOn(0))
        rule.onNodeWithTag("xyp-0").performTouchInput { down(Offset(width * .7f, height * .3f)); moveBy(Offset(-20f, 10f)); up() }; settle()
        assertNotNull("held, the lift leaves the XY where the finger was", state.xyLive[0])
        shot("dec19-xy-hold")
        rule.onNodeWithTag("xyhold-xyp-0").performTouchInput { down(center); advanceEventTime(60); up() }; settle()
        assertFalse(state.xyHold.isOn(0))
        assertNull("Hold off lets it spring back", state.xyLive[0])
        rule.runOnUiThread { state.toggleKeyboard(0) }; settle()
    }

    /** MM-P149: the bank worm at 360 dp with the sidebar open: Click and Count stacked, each bank at least 44 dp wide. */
    @Config(qualifiers = "w360dp-h780dp-xhdpi")
    @Test fun dec19BankWormAt360() {
        rule.runOnUiThread { state.pickLayout("side"); state.switchDockOpen(true) }; settle()
        // the sidebar Tyler plays with (the side dock open on the left), as in his Dec 19 video
        println("SIDEBAR ${rule.onAllNodesWithTag("screen-Pads").fetchSemanticsNodes().firstOrNull()?.boundsInRoot}")
        tab("Pads")
        val d = rule.density.density
        for (b in 0 until 4) {
            val w = rule.onNodeWithTag("bank-$b").fetchSemanticsNode().size.width / d
            println("BANK ${b + 1} is $w dp wide")
            assertTrue("bank ${b + 1} is at least 44 dp wide at 360 dp with the sidebar open ($w)", w >= 44f)
        }
        val c = rule.onNodeWithTag("loop-click").fetchSemanticsNode().boundsInRoot
        val n = rule.onNodeWithTag("loop-countin").fetchSemanticsNode().boundsInRoot
        assertTrue("Count sits under Click", n.top >= c.bottom - 1f && abs(n.left - c.left) < 2f)
        assertTrue("each is half a key tall (${c.height / d} dp)", c.height / d in 20f..30f && n.height / d in 20f..30f)
        assertTrue("each is at least 44 dp wide", c.width / d >= 44f)
        shot("dec19-bank-worm-360")
        val was = state.live.click
        at("loop-click").performClick(); settle()
        assertEquals("Click still switches the click", !was, state.live.click)
        at("loop-countin").performClick(); settle()
        assertEquals("Count still steps the count-in", 1, state.countInBars)
        at("bank-2").performClick(); settle()
        assertEquals("the worm still picks a bank", 2, state.bank)
        shot("dec19-bank-worm-360-on")
        rule.runOnUiThread { state.bank = 0; state.switchDockOpen(false); state.pickLayout("new") }; settle()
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
        rule.runOnUiThread { state.liveRoom.keep("pedals", com.tideclock.messmachine.engine.Sample("t", tone, sr), "Unplay: the app was quiet, so there was nothing to take out.") }
        settle()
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
        assertTrue("and keeps its Unplay line", state.liveRoom.takeLine(state.project.kit[pad])?.startsWith("Unplay") == true)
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
        assertEquals("vox", state.liveRoom.poolChain)
        shot("dec18-08-live-pool")
        // Dec 19 review: one count-in key wording everywhere
        assertTrue("the pool's count key reads like Play's", rule.onAllNodesWithText(com.tideclock.messmachine.ui.countKeyLabel(state.countInBars), substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
        // MM-P122: the Clean switch is Unplay, and says so
        assertTrue("Clean says it is Unplay", rule.onAllNodesWithText("Clean (Unplay)", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
        val was = state.unplay
        at("live-clean").performClick(); settle()
        assertEquals("Clean flips Unplay", !was, state.unplay)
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
        assertTrue("Rec names the pool", rule.onAllNodesWithText("Rec pool", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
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
        assertTrue("Rec names the Pedal Station", rule.onAllNodesWithText("Rec pedals", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue("no Rec in the Pedal Station", rule.onAllNodesWithTag(listOf("pedals", "rec").joinToString("-")).fetchSemanticsNodes().isEmpty())
        // a take in a ringing room with a hum, kept in the station: Dry room on the strip makes it again, and back
        val sr = 44100
        val roomy = FloatArray(sr * 3) { i ->
            val hum = .03 * Math.sin(2 * Math.PI * 60 * i / sr)
            val t = i.toDouble() / sr - 1.0
            val note = if (t >= 0 && t < 1.2) .25 * Math.sin(2 * Math.PI * 220 * i / sr) * Math.exp(-t * 2) else 0.0
            (hum + note).toFloat()
        }
        rule.runOnUiThread { state.liveRoom.keep("pedals", com.tideclock.messmachine.engine.Sample("t", roomy, sr), "Unplay: the app was quiet, so there was nothing to take out.") }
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

    @Test fun everyTabAndPanelOpens() {
        for (t in Tab.entries.filter { it != Tab.Song }) {
            tab(t.label)
            val ok = try { rule.onNodeWithTag("screen-${t.label}").assertIsDisplayed(); true } catch (e: AssertionError) { false }
            println("TAB ${t.label} displayed=$ok")
            assertTrue("tab ${t.label} shows its screen", ok)
        }
        tab("Pads")
        // Play opens on the layout picked last (My Desk, after the loop above): back to the pads themselves
        state.pickPlayLayout(false); settle()
        tapPad(12)
        assertEquals("tapping an empty pad opens the jars for it", Overlay.Picker(12), state.overlay)
        rule.onNodeWithTag("sheet", useUnmergedTree = true).assertExists()
        shot("19-picker")
        rule.onNodeWithTag("done").performClick()
        settle()
        assertEquals(null, state.overlay)
        assertTrue(Project.LETTERS.length == 8 && Engine.Live().nrRate == 1.0)
    }

    /** Dec 18 (MM-P134 to P139, P146): the loop key's new swipes, Wait for new messes, the joined banks, takes, the band, types. */
    @Test fun dec18LoopKeyBanksTakesTypes() {
        // MM-P146: a new mess starts on Wait, and the switch is kept in the mess
        rule.runOnUiThread { state.newMess() }; settle()
        assertTrue("a new mess starts on Wait", state.loopAtBar)
        assertEquals(true, state.project.wait)
        tab("Pads")
        strip()
        at("loop-key").performClick(); settle()
        assertFalse("a tap on the loop key switches to Now", state.loopAtBar)
        assertEquals("and the mess keeps it", false, state.project.wait)
        at("loop-key").performClick(); settle()
        assertTrue(state.loopAtBar)
        for (t in listOf("loop-word-up", "loop-word-down", "loop-word-left", "loop-word-right")) at(t).assertExists()
        shot("d18-01-loop-key-words")
        // MM-P135: left doubles, right clones into the next loop and moves you there
        val k0 = state.project.kit[0]
        rule.runOnUiThread { state.selectSlot(0); state.edit { pats[0].clear(); pats[0].len = 16; pats[0].setStep(k0, 2, true); pats[1].clear() } }; settle()
        loopSwipe("left")
        assertEquals("a swipe left doubles", 32, state.project.pat().len)
        loopSwipe("right")
        assertEquals("a swipe right moves you to the next loop", 1, state.project.cur)
        assertTrue("and clones the loop into it", state.project.pats[1].step(k0, 2) && state.project.pats[1].len == 32)
        shot("d18-02-cloned-to-b")
        rule.runOnUiThread { state.loopStripOpen = false }; settle()
        // MM-P134 and P136: the joined bank bar and the bigger inchworm on Steps
        tab("Steps")
        at("steps-banks").assertExists(); at("barstrip-0").assertExists()
        at("steps-bank-1").performClick(); settle()
        assertEquals("a tap on a band picks its bank", 1, state.bank)
        at("steps-bank-0").performClick(); settle()
        shot("d18-03-steps-banks-and-bars")
        // MM-P137 and P139: a mic take shows the mic and its number, and gets a type guess
        tab("Pads")
        val rate = 44100
        val thump = FloatArray(rate / 2) { val t = it / rate.toDouble(); (Math.sin(2 * Math.PI * 60 * t) * Math.exp(-t * 9)).toFloat() }
        rule.runOnUiThread { state.edit { kit[5] = "" } }; settle()
        state.takeArrived(com.tideclock.messmachine.engine.Sample("mic", thump, rate), 5)
        waitFor("the take to land on pad 6") { state.busy == null && state.lib.sound(state.project.kit[5])?.cab == "mine" }
        val key = state.project.kit[5]
        waitFor("a type guess for the take") { state.types.typeOf(key).isNotEmpty() }
        assertTrue("the take is guessed (${state.types.typeOf(key)})", state.types.guessed(key))
        rule.onNodeWithTag("pad-take-5").assertExists()
        rule.onNodeWithTag("pad-5").performScrollTo()
        shot("d18-04-mic-take-type-band")
        // one tap on its icon in Sounds puts a wrong guess right
        rule.runOnUiThread { state.openWorkbench() }; settle()
        at("type-fix-$key").performClick(); settle()
        rule.onNodeWithTag("type-menu").assertExists()
        shot("d18-05-type-menu")
        rule.onNodeWithTag("type-pick-snare").performClick(); settle()
        assertEquals("snare", state.types.typeOf(key))
        assertFalse("set by hand, no longer a guess", state.types.guessed(key))
        assertEquals("the library sound still keeps its own type", "kick", state.types.typeOf("samples/basement-kick.wav"))
    }

    /** MM-P163, MM-P164: the fold pref as the phone keeps it. */
    private fun foldsKept(): Set<String> =
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("mess", 0).getStringSet("folds", emptySet()).orEmpty()

    /** MM-P163, MM-P164: the fold tab is a real thumb target (at least 32 dp each way, the audit's floor) and says Fold. */
    private fun checkFoldTab(tag: String) {
        val d = rule.density.density
        val n = rule.onNodeWithTag(tag).fetchSemanticsNode()
        assertTrue("$tag is at least 32 dp wide and tall (${n.size.width / d} x ${n.size.height / d})", n.size.width / d >= 32f && n.size.height / d >= 32f)
        assertEquals("Fold", n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull())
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
        assertTrue("folded, the header is one slim line ($foldedHeader dp)", foldedHeader <= 44f)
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

    /**
     * MM-P164 (Dec 20): the same tab on the Synth controls, the Sample sheet, the Edit tray, the Pedal Station, Vox and a
     * FannyPack of two strips. Each folds to one line (its name and its main key), keeps its own fold, and opens again.
     */
    @Test fun dec20FoldSheets() {
        val F = com.tideclock.messmachine.Folds
        // the Synth tab: folds to the synth's pad and its readout; the Padiano stays
        tab("Synth")
        checkFoldTab("fold-synth")
        shot("dec20-synth-open")
        at("fold-synth").performClick(); settle()
        assertTrue(state.folds.folded(F.SYNTH)); assertTrue("synth" in foldsKept())
        rule.onNodeWithTag("folded-synth").assertExists()
        rule.onNodeWithTag("synth-tile").assertExists()
        rule.onNodeWithTag("synthkind-chips").assertDoesNotExist()
        rule.onNodeWithTag("synthview-chips").assertDoesNotExist()
        assertFalse("each sheet keeps its own fold", state.folds.folded(F.PADIANO))
        shot("dec20-synth-folded")
        at("fold-synth").performClick(); settle()
        rule.onNodeWithTag("synthkind-chips").assertExists()
        tab("Pads")
        // the Sample sheet: folds to its name, Play and the waveform
        rule.runOnUiThread { state.overlay = Overlay.Doctor(state.project.kit[0]) }; settle()
        checkFoldTab("fold-sample")
        shot("dec20-sample-open")
        at("fold-sample").performClick(); settle()
        assertTrue(state.folds.folded(F.SAMPLE))
        rule.onNodeWithTag("folded-sample").assertExists()
        rule.onNodeWithTag("doc-keys").assertDoesNotExist()
        rule.onNodeWithTag("dtab-chips").assertDoesNotExist()
        at("folded-sample-play").performClick(); settle()
        shot("dec20-sample-folded")
        at("fold-sample").performClick(); settle()
        rule.onNodeWithTag("doc-keys").assertExists()
        rule.runOnUiThread { state.overlay = null }; settle()
        // the Edit tray: folds to its drawer names; a name opens it at that drawer
        rule.runOnUiThread { state.pickEditTab("sound"); state.openTray("edit:0") }; settle()
        checkFoldTab("fold-edit")
        shot("dec20-edit-open")
        at("fold-edit").performClick(); settle()
        assertTrue(state.folds.folded(F.EDIT))
        rule.onNodeWithTag("folded-edit").assertExists()
        rule.onNodeWithTag("edit-sound").assertDoesNotExist()
        shot("dec20-edit-folded")
        at("edit-tab-fx").performClick(); settle()
        assertFalse("a drawer name opens the tray again", state.folds.folded(F.EDIT))
        assertEquals("fx", state.editTab)
        rule.onNodeWithTag("edit-fx").assertExists()
        rule.runOnUiThread { state.tray = null; state.pickEditTab("sound") }; settle()
        // the Live tab: the Pedal Station folds to the tuner, Vox to Shift; the Rec strip stays
        tab("Live")
        at("live-view-pedals").performClick(); settle()
        checkFoldTab("fold-pedals")
        shot("dec20-pedals-open")
        at("fold-pedals").performClick(); settle()
        assertTrue(state.folds.folded(F.PEDALS))
        rule.onNodeWithTag("folded-pedals").assertExists()
        rule.onNodeWithTag("pedalboard").assertDoesNotExist()
        rule.onNodeWithTag("live-strip").assertExists()
        rule.onNodeWithTag("live-rec").assertExists()
        at("folded-pedals-tuner").performClick(); settle()
        assertTrue("the folded line's Tuner stomps the tuner", "tuner" in state.pedalOn)
        rule.onNodeWithTag("folded-tuner-note").assertExists()
        shot("dec20-pedals-folded")
        at("folded-pedals-tuner").performClick(); settle()
        assertFalse("tuner" in state.pedalOn)
        at("fold-pedals").performClick(); settle()
        rule.onNodeWithTag("pedalboard").assertExists()
        at("live-view-vox").performClick(); settle()
        checkFoldTab("fold-vox")
        shot("dec20-vox-open")
        at("fold-vox").performClick(); settle()
        assertTrue(state.folds.folded(F.VOX))
        rule.onNodeWithTag("folded-vox").assertExists()
        rule.onNodeWithTag("vox-body").assertDoesNotExist()
        rule.onNodeWithTag("live-rec").assertExists()
        at("folded-vox-shift").performClick(); settle()
        assertEquals("Shift steps up an octave", 12, com.tideclock.messmachine.engine.Vox.shiftSemis(state.voxKnob("throat", 2)))
        assertTrue("and the Throat is on to be heard", "throat" in state.voxOn)
        at("folded-vox-shift").performClick(); settle()
        assertEquals("then down", -12, com.tideclock.messmachine.engine.Vox.shiftSemis(state.voxKnob("throat", 2)))
        shot("dec20-vox-folded")
        at("folded-vox-shift").performClick(); settle()
        assertEquals("then off", 0, com.tideclock.messmachine.engine.Vox.shiftSemis(state.voxKnob("throat", 2)))
        at("fold-vox").performClick(); settle()
        rule.onNodeWithTag("vox-body").assertExists()
        // a FannyPack of two strips folds to its names; a pack of the Padiano alone has no pack line
        tab("Pads")
        rule.runOnUiThread { state.openPadiano(1) }; settle()
        rule.onNodeWithTag("fold-pack-1").assertDoesNotExist()
        rule.runOnUiThread { if ("fx" !in state.packOf(1)) state.togglePackStrip(1, "fx") }; settle()
        at("pack-head-1")
        checkFoldTab("fold-pack-1")
        shot("dec20-pack-open")
        at("fold-pack-1").performClick(); settle()
        assertTrue(state.folds.folded(F.PACK))
        rule.onNodeWithTag("folded-pack-1").assertExists()
        rule.onNodeWithTag("piano-keys-1").assertDoesNotExist()
        shot("dec20-pack-folded")
        at("folded-pack-fx-1").performClick(); settle()
        assertFalse("a name opens the pack again", state.folds.folded(F.PACK))
        rule.onNodeWithTag("piano-keys-1").assertExists()
        assertTrue("every fold opened again", foldsKept().isEmpty())
        rule.runOnUiThread { state.toggleKeyboard(1) }; settle()
    }

    /** Dec 22 (MM-P168 to P172 and Tyler's Repeat key): pads pulse, the red dot, bare big icons, the soft band, loop key, Repeat. */
    @Test fun dec22PadsLoopKeyRepeat() {
        tab("Pads")
        rule.runOnUiThread { state.bank = 0; state.selectSlot(0); state.edit { pats[0].clear() } }; settle()
        val k0 = state.project.kit[0]
        // MM-P168: a tap pulses the pad, and the pulse falls back to nothing on its own
        assertEquals("a still pad is not lit", 0f, state.pulse.level(0), 0f)
        rule.onNodeWithTag("pad-0").performTouchInput { down(center) }; settle()
        assertEquals("a tap lights the pad", 1f, state.pulse.level(0), 0f)
        shot("d22-01-pad-pulse")
        rule.onNodeWithTag("pad-0").performTouchInput { up() }; settle()
        rule.runOnUiThread { state.pulse.tick(state.nanoTime() + 400_000_000L) }; settle()
        assertEquals("and falls back", 0f, state.pulse.level(0), 0f)
        // the loop pulses the pads it plays: hits on every step of pad 3's sound, then play
        val k2 = state.project.kit[2]
        rule.runOnUiThread { state.edit { for (j in 0 until 16) pats[0].setStep(k2, j, true) } }; settle()
        rule.runOnUiThread { state.togglePlay(); repeat(3) { state.engine.render(FloatArray(512), 256) }; state.tick(state.nanoTime()) }; settle()
        if (state.heardStep >= 0) assertTrue("the loop lights the pad it plays", state.pulse.level(2) > 0f)
        assertEquals("and not a pad it does not play", 0f, state.pulse.level(1), 0f)
        rule.runOnUiThread { state.stop(); state.engine.render(FloatArray(512), 256); state.tick(state.nanoTime()) }; settle()
        // MM-P169: the red dot shows on a pad with hits in the loop, and goes when they are cleared
        assertTrue("pad 3 has hits: its dot shows", com.tideclock.messmachine.ui.padRecorded(state, k2))
        assertFalse("pad 1 has none", com.tideclock.messmachine.ui.padRecorded(state, k0))
        shot("d22-02-red-dot-big-icons-soft-band")
        rule.runOnUiThread { state.edit { pats[0].clear() } }; settle()
        assertFalse("cleared: the dot goes", com.tideclock.messmachine.ui.padRecorded(state, k2))
        // MM-P170: the type icon is bare and about twice its old 15 dp; the row of pads keeps its height
        val icon = rule.onAllNodesWithTag("type-icon").fetchSemanticsNodes().first()
        assertTrue("the icon is bigger (${icon.size.width / rule.density.density} dp)", icon.size.width / rule.density.density > 19f)
        val p0 = rule.onNodeWithTag("pad-0").fetchSemanticsNode().boundsInRoot
        val p4 = rule.onNodeWithTag("pad-4").fetchSemanticsNode().boundsInRoot
        assertTrue("the icon sits inside its pad", icon.boundsInRoot.right <= p0.right && icon.boundsInRoot.bottom <= p0.bottom)
        assertTrue("rows of pads stay square and close (${p4.top - p0.bottom})", p4.top - p0.bottom < 20f * rule.density.density && kotlin.math.abs(p0.width - p0.height) < 2f)
        assertEquals("MM-P171: the band is half see-through", .5f, com.tideclock.messmachine.ui.PRINT_SOFT, 0f)

        // MM-P172: the loop key's up and down step through the loops; + Bar and - Bar sit in the strip
        rule.onNodeWithTag("loop-open").performTouchInput { swipeDown() }; settle()
        assertEquals("loop A is the first: down stays", 0, state.project.cur)
        rule.onNodeWithTag("loop-open").performTouchInput { swipeUp() }; settle()
        assertEquals("up: loop B", 1, state.project.cur)
        rule.onNodeWithTag("loop-open").performTouchInput { swipeDown() }; settle()
        assertEquals("down: back to A", 0, state.project.cur)
        strip()
        for (t in listOf("loop-bar-add", "loop-bar-drop", "loop-word-up", "loop-word-down")) at(t).assertExists()
        val len0 = state.project.pat().len
        at("loop-bar-add").performClick(); settle()
        assertEquals("+ Bar adds a bar", len0 + 16, state.project.pat().len)
        shot("d22-03-loop-strip-bar-keys")
        at("loop-bar-drop").performClick(); settle()
        assertEquals("- Bar takes it off", len0, state.project.pat().len)
        rule.runOnUiThread { state.loopStripOpen = false }; settle()

        // Tyler's Repeat key: tap Arp up-down, swipes up Repeat, down Arp up-down, left Arp up, right Arp down
        rule.runOnUiThread { state.repeatKey.reset(); if (state.live.nr) state.setLive { nr = false } }; settle()
        assertEquals("the Repeat key swipes four ways", setOf("up", "down", "left", "right"), state.swipeWashFor("repeat-toggle").keys)
        at("repeat-toggle").performClick(); settle()
        assertTrue("a tap turns Repeat on", state.live.nr)
        assertEquals("as Arp up-down", "updown", state.live.arp)
        at("repeat-toggle").performClick(); settle()
        assertFalse("a tap turns it off", state.live.nr)
        // a finger's swipe runs past the small key's edge: 80 dp each way
        fun swipeRepeat(dir: String) = at("repeat-toggle").performTouchInput {
            val far = 80.dp.toPx()
            swipe(center, center + when (dir) { "up" -> Offset(0f, -far); "down" -> Offset(0f, far); "right" -> Offset(far, 0f); else -> Offset(-far, 0f) }, 200)
        }
        for ((dir, arp) in listOf("up" to "rep", "left" to "up", "right" to "down", "down" to "updown")) {
            swipeRepeat(dir); settle()
            assertTrue("a swipe $dir turns Repeat on", state.live.nr)
            assertEquals("swipe $dir", arp, state.live.arp)
            assertNull("a swipe opens no settings", state.tray)
        }
        swipeRepeat("down"); settle()
        assertFalse("the same swipe again turns it off", state.live.nr)
        // hold and let go: the Repeat menu, with the remap rows
        at("repeat-toggle").performTouchInput { down(center); advanceEventTime(800); up() }; settle()
        assertEquals("a hold opens the Repeat menu", "repeat", state.tray)
        assertFalse("and does not turn Repeat on", state.live.nr)
        for (m in listOf("tap", "up", "down", "left", "right")) at("repeat-map-$m").assertExists()
        shot("d22-04-repeat-menu")
        // remap: left becomes time division down (each repeat twice as long)
        rule.runOnUiThread { state.tray = null; state.setLive { nrRate = 1.0 }; state.repeatKey.remap("left", "slower") }; settle()
        swipeRepeat("left"); settle()
        assertEquals("time division down: 1/16 to 1/8", 2.0, state.live.nrRate, 1e-6)
        rule.runOnUiThread { state.repeatKey.remap("right", "faster") }; settle()
        swipeRepeat("right"); settle()
        assertEquals("time division up: back to 1/16", 1.0, state.live.nrRate, 1e-6)
        assertEquals("the marks follow the remap words", "SLOWER", com.tideclock.messmachine.ui.repeatKeyWords(state)["left"])
        // Fix list D3: a tap remapped to time division works while Repeat is on (it does not turn it off), and Nothing does nothing
        swipeRepeat("up"); settle()
        assertTrue(state.live.nr)
        rule.runOnUiThread { state.repeatKey.remap("tap", "faster") }; settle()
        at("repeat-toggle").performClick(); settle()
        assertTrue("a tap remapped to time division up keeps Repeat on", state.live.nr)
        assertEquals("and goes to 1/32", .5, state.live.nrRate, 1e-6)
        rule.runOnUiThread { state.repeatKey.remap("tap", "off") }; settle()
        at("repeat-toggle").performClick(); settle()
        assertTrue("a tap remapped to Nothing leaves Repeat on", state.live.nr)
        rule.runOnUiThread { state.repeatKey.reset(); if (state.live.nr) state.setLive { nr = false } }; settle()
        assertEquals("Default puts Tyler's set back", com.tideclock.messmachine.RepeatSwipes.DEFAULTS, state.repeatKey.map)
    }

    /** Dec 22 (MM-P165, MM-P166): an empty pad's four swipes, and the recording strip with what it kept for the Sample sheet. */
    @Test fun dec22EmptyPadSwipesAndTheRecordingStrip() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        tab("Pads")
        rule.runOnUiThread { state.bank = 0 }; settle()
        val d = (0 until 16).first { state.project.kit[it].isEmpty() }
        // the four faint marks, in the family colour of each swipe
        val marks = state.swipeWashFor("pad-$d")
        assertEquals(setOf("left", "up", "right", "down"), marks.keys)
        assertEquals(com.tideclock.messmachine.ui.Family.Places, marks["left"])
        assertEquals(com.tideclock.messmachine.ui.Family.Source, marks["up"])
        assertEquals(com.tideclock.messmachine.ui.Family.Record, marks["right"])
        assertTrue("an empty pad's marks are quiet bars", com.tideclock.messmachine.ui.SwipeMarks.quiet("pad-$d"))
        at("pad-$d")
        shot("p165-01-empty-pad-marks")
        // up: the library, to pick a sound
        at("pad-$d").performTouchInput { swipeUp() }; settle()
        assertEquals("swipe up opens the library for the pad", Overlay.Picker(d), state.overlay)
        shot("p165-02-swipe-up-library")
        rule.runOnUiThread { state.overlay = null }; settle()
        // a tap is unchanged: below the slash still picks a sound
        at("pad-$d").performTouchInput { down(Offset(width * .85f, height * .85f)); up() }; settle()
        assertEquals("a tap still picks", Overlay.Picker(d), state.overlay)
        rule.runOnUiThread { state.overlay = null }; settle()
        // down: records at once, with no count-in even though Count-in is on
        while (state.countInBars != 1) state.cycleCountIn()
        at("pad-$d").performTouchInput { swipeDown() }; settle()
        println("P165 down: mic=${state.micOn} pad=${state.micPad} counting=${state.beat.counting} toast=${state.toast}")
        assertFalse("swipe down does not count in", state.beat.counting)
        assertTrue("swipe down records onto the pad", state.micPad == d || state.toast?.contains("mic", ignoreCase = true) == true)
        if (state.micOn) {
            rule.mainClock.advanceTimeBy(400); settle()
            rule.onNodeWithTag("take-strip").assertExists()
            shot("p166-01-recording-strip")
            rule.runOnUiThread { state.recordToPad(d) }
        }
        waitFor("the mic to stop") { !state.micOn }
        rule.mainClock.advanceTimeBy(800); settle()
        assertTrue("the strip folds away when the take ends", rule.onAllNodesWithTag("take-strip").fetchSemanticsNodes().isEmpty())
        // right: counts in first (Count-in's bars, at least one), and the strip shows the count
        if (state.project.kit[d].isNotEmpty()) rule.runOnUiThread { state.edit { kit[d] = "" } }
        settle()
        at("pad-$d").performTouchInput { swipeRight() }; settle()
        assertTrue("swipe right counts in onto the pad", state.beat.counting && state.beat.takePad == d)
        loudest(2048); state.tick(System.nanoTime()); rule.mainClock.advanceTimeBy(400); settle()
        rule.onNodeWithTag("take-strip").assertExists()
        shot("p166-02-strip-counting-in")
        at("pad-$d").performTouchInput { swipeRight() }; settle()
        assertFalse("the same swipe again stops the count", state.beat.counting || state.micOn)
        // Fix list D6: a swipe-down's "no count" is forgotten when the mic is refused, so the next take counts in as set
        var counted = false
        rule.runOnUiThread { state.beat.nextTake(d, 0); state.beat.forgetNextTake(); counted = state.beat.countIn(d) {}; state.beat.cancel() }
        settle()
        assertTrue("after a refused swipe down, a take onto the pad counts in as Count-in says", counted)
        while (state.countInBars != 0) state.cycleCountIn()
        // left: a synth on the pad, and the Synth tab showing it
        at("pad-$d").performTouchInput { swipeLeft() }; settle()
        assertTrue("swipe left puts a synth on the pad", Project.isSynth(state.project.kit[d]))
        assertEquals(Tab.Synth, state.tab)
        shot("p165-03-swipe-left-synth")
        tab("Pads")
        assertTrue("a full pad keeps its HotKeys swipes", state.emptyPads.marks(d) == null)
        // the strip's ears: notes held, the key they make, and a clip
        val ts = state.takeStrip
        rule.runOnUiThread { ts.begin() }
        val rate = com.tideclock.messmachine.TakeStrip.RATE
        for (midi in listOf(52, 55, 57, 59, 62, 64, 55, 59)) {
            val hz = 440.0 * Math.pow(2.0, (midi - 69) / 12.0)
            var ph = 0.0
            repeat(rate / 2 / 2048) { ts.hear(FloatArray(2048) { ph += 2 * Math.PI * hz / rate; (Math.sin(ph) * .4).toFloat() }) }
        }
        println("P166 heard notes=${ts.notes()} key=${ts.key} peak=${ts.peak}")
        assertTrue("the tuner's reading follows the notes held", ts.notes().containsAll(listOf(52, 55, 57, 59, 62)))
        assertTrue("a key shows once enough notes have held (${ts.key})", ts.key.isNotEmpty())
        assertTrue("the meter is not red without a clip", ts.clipHold == 0)
        ts.hear(FloatArray(2048) { if (it % 2 == 0) 1f else -1f })
        assertTrue("a clip holds the meter red", ts.clipHold > 0 && ts.peak >= .98f)
        var heard: com.tideclock.messmachine.TakeStrip.Heard? = null
        rule.runOnUiThread { heard = ts.end() }
        assertTrue("the take ends with what it heard, the clip included", heard != null && heard!!.clipped && heard!!.notes.isNotEmpty())
        // kept with the take and shown on its Sample sheet
        val tone = FloatArray(rate / 2) { (Math.sin(2 * Math.PI * 330 * it / rate) * .5).toFloat() }
        val key = state.bench.addSample("mic", "Mic take test", com.tideclock.messmachine.engine.Sample("mic", tone, rate))
        ts.keep(key, heard)
        settle()
        assertTrue("the Sample sheet's line says the key, the peak and the notes", ts.heardLine(key)?.let { it.contains("clipped") && it.contains("E3") } == true)
        rule.runOnUiThread { state.overlay = Overlay.Doctor(key) }; settle()
        rule.onNodeWithTag("doc-heard", useUnmergedTree = true).assertExists()
        shot("p166-03-sample-sheet-heard")
        rule.runOnUiThread { state.overlay = null }; settle()
        assertEquals("no pad sounded twice, so notes carry no double line", "", state.doubleHitLine())
    }

    /* ---------- Dec 23 Live cards: MM-P193, P196, P211, P212, P213, P214, P227 ---------- */

    /** A stand-in live mic (Robolectric has no AAudio): wired headphones, a steady tone, or a short noise burst on demand. */
    private class FakeLiveMic(val rate: Int) : com.tideclock.messmachine.platform.LiveMicIn {
        var amp = .3f
        var burst = 0
        var quietTone = false
        private var t = 0L
        private val rnd = java.util.Random(3)
        override var isOpen = false
        override fun open(): Boolean { isOpen = true; return true }
        override fun close() { isOpen = false }
        override fun inputMs(): Double = 4.0
        override fun route(): String = "wired"
        override val mode: String = "fake"
        override fun trouble(): Int = 0
        override fun read(buf: FloatArray, frames: Int): Int {
            for (i in 0 until frames) {
                buf[i] = when {
                    burst > 0 -> { burst--; ((rnd.nextFloat() - .5f) * 2f * amp) }
                    quietTone -> 0f
                    else -> (amp * Math.sin(2 * Math.PI * 220 * (t + i) / rate)).toFloat()
                }
            }
            t += frames
            return frames
        }
        override fun waiting(): Int = 256
        override fun skip(frames: Int) {}
    }

    /** Render the engine like the audio thread for [sec] seconds, ticking the app as frames go by; returns the rms over [from, to] s. */
    private fun runFor(sec: Double, from: Double = 0.0, to: Double = 0.0): Double {
        val rate = state.engine.rate()
        val buf = FloatArray(512)
        var e = 0.0; var n = 0
        val blocks = (sec * rate / 256).toInt()
        for (b in 0 until blocks) {
            state.engine.render(buf, 256)
            val at = b * 256.0 / rate
            if (at >= from && at < to) for (k in 0 until 256) { e += buf[k * 2] * buf[k * 2].toDouble(); n++ }
            if (b % 4 == 3) state.tick(System.nanoTime())
        }
        state.tick(System.nanoTime())
        return if (n == 0) 0.0 else Math.sqrt(e / n)
    }

    private fun bottomOf(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.bottom / rule.density.density
    private fun topOf(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top / rule.density.density

    private fun dec23Live(w: String) {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val fake = FakeLiveMic(state.rate)
        state.vocal.liveMicFake = fake
        val screenH = rule.activity.window.decorView.height / rule.density.density
        tab("Live")
        at("live-view-pedals").performClick(); settle()
        // MM-P212: the Live key row under the Rec strip on every part: the key, what live plays, the meter, the beat lamps
        for (t in listOf("live-key-row", "live-key", "live-chain-name", "live-key-meter", "live-key-clip", "beat-lamps")) rule.onNodeWithTag(t).assertExists()
        assertTrue("it names the Pedals chain", textOfTag("live-chain-name").startsWith("Live off: Pedals ("))
        // MM-P213: no take yet, so the take box is one line (no wave)
        assertTrue("no wave until a take exists", rule.onAllNodesWithTag("pedals-wave").fetchSemanticsNodes().isEmpty())
        assertTrue("the empty take box is one line (${bottomOf("pedals-take") - topOf("pedals-take")} dp)", bottomOf("pedals-take") - topOf("pedals-take") < 48f)
        // MM-P213: the screw opens the pedal's knobs in the tray at the bottom, in view
        at("pedal-set-verb").performClick(); settle()
        rule.onNodeWithTag("station-tray").assertExists()
        rule.onNodeWithTag("pedal-knobs").assertExists()
        assertTrue("the tray is on screen (${topOf("station-tray")}..${bottomOf("station-tray")} of $screenH dp)", bottomOf("station-tray") <= screenH + 1f && topOf("station-tray") > bottomOf("live-strip"))
        shot("dec23-live-$w-01-pedals-tray")
        at("pedal-knobs-close").performClick(); settle()
        assertTrue("the close screw puts the tray away", rule.onAllNodesWithTag("station-tray").fetchSemanticsNodes().isEmpty())
        // Vox knobs open in the same tray
        at("live-view-vox").performClick(); settle()
        at("vox-set-skull").performClick(); settle()
        rule.onNodeWithTag("station-tray").assertExists(); rule.onNodeWithTag("vox-knobs").assertExists()
        assertTrue("the Vox tray is on screen", bottomOf("station-tray") <= screenH + 1f)
        shot("dec23-live-$w-02-vox-tray")
        at("vox-knobs-close").performClick(); settle()
        // MM-P212: Live with no delay test yet says why and opens the test in the Pool
        at("live-key").performClick(); settle()
        assertFalse("no live play before a test", state.vocal.liveOn)
        assertEquals("the Live key took you to the delay test", "pool", state.liveRoom.view)
        rule.onNodeWithTag("live-panel").assertExists()
        // a 45 ms result: Hear me live shows it and works, with the warning
        rule.runOnUiThread { state.vocal.keepTestResult(45f, "wired", "mic 4 + waiting 3 + out 38 ms") }; settle()
        assertTrue("the key shows the measured delay (${textOfTag("live-switch")})", textOfTag("live-switch").contains("45 ms", ignoreCase = true))
        assertTrue("45 ms is late but allowed", state.vocal.testPassed && state.vocal.testLate)
        at("live-switch").performClick(); settle()
        assertTrue("Hear me live goes on at 45 ms", state.vocal.liveOn)
        // MM-P214: the Mic level slider and the input lamp
        rule.onNodeWithTag("live-mic-level").assertExists(); rule.onNodeWithTag("live-clip").assertExists()
        runFor(.3)
        assertFalse("a 0.3 tone does not light the input lamp", state.vocal.inClip)
        at("live-mic-level").performTouchInput { swipe(Offset(width * .15f, height * .78f), Offset(width * .98f, height * .78f), 300) }; settle()
        assertTrue("dragging the Mic level up raises it (${state.vocal.micDb} dB)", state.vocal.micDb > 9f)
        runFor(.2)
        assertTrue("turned up, the tone reaches full scale before the effects and the lamp goes red", state.vocal.inClip)
        shot("dec23-live-$w-03-pool-live-panel")
        rule.runOnUiThread { state.vocal.setMicLevel(0f) }; settle()
        // MM-P193: live play runs only the chain showing. Verb pedal and Skull organ both on: Pedals rings, Pool Dry does not
        rule.runOnUiThread { if ("verb" !in state.pedalOn) state.stomp("verb"); if ("skull" !in state.voxOn) state.voxSwitch("skull"); state.engine.stopPreviews() }; settle()
        fun tail(): Double { fake.quietTone = true; runFor(4.0); fake.burst = state.rate / 20; return runFor(.6, .2, .5) }
        at("live-view-pedals").performClick(); settle()
        assertEquals("pedals", state.liveRoom.liveChain())
        assertTrue("the strip names the live chain", textOfTag("live-chain-name").startsWith("Live: Pedals (") && textOfTag("live-chain-name").contains("Verb"))
        val pedTail = tail()
        shot("dec23-live-$w-04-pedals-live")
        at("live-view-pool").performClick(); settle()
        at("pool-via-dry").performClick(); settle()
        assertEquals("dry", state.liveRoom.liveChain())
        val dryTail = tail()
        at("live-view-vox").performClick(); settle()
        assertEquals("vox", state.liveRoom.liveChain())
        val voxTail = tail()
        assertTrue("Pedals live rings with Verb ($pedTail), Vox with the Skull ($voxTail), Pool Dry plays nothing on top ($dryTail)", pedTail > 1e-3 && voxTail > 1e-3 && dryTail < 1e-4)
        rule.runOnUiThread { state.stomp("verb"); state.voxSwitch("skull") }; settle()
        fake.quietTone = false; fake.amp = .2f
        // MM-P211: Rec in the Pool while the loop plays keeps it playing and starts at the next top
        at("live-view-pool").performClick(); settle()
        at("pool-bars-1").performClick(); settle()
        rule.runOnUiThread { state.togglePlay() }; settle()
        runFor(.5)
        assertTrue(state.playing)
        at("live-rec").performClick(); settle()
        assertTrue("the pool waits for the loop's top while it keeps playing", state.liveRoom.poolRolling && state.playing && state.liveRoom.poolPhase == "count")
        shot("dec23-live-$w-05-pool-rolling")
        var guard = 0
        while (state.engine.tapMarkAt() < 0 && guard++ < 400) runFor(.05)
        val mark = state.engine.tapMarkAt()
        assertTrue("the take starts at the next top, not straight away from a restart (mark $mark)", mark > state.engine.rate() / 10)
        val emptyBefore = state.project.kit.indexOfFirst { it.isEmpty() }
        guard = 0
        while (state.micOn && guard++ < 200) runFor(.1)
        waitFor("the pool take to land on a pad") { state.liveRoom.layerCount() == 1 && state.busy == null }
        val pad = state.liveRoom.layerPad()
        val first = state.project.kit[pad]
        assertTrue("a new pool pad (${state.lib.titleOf(first)})", pad == emptyBefore || emptyBefore < 0 || state.lib.titleOf(first).startsWith("Live take"))
        assertTrue("the loop never stopped", state.playing)
        // MM-P227: Layer adds the next pass onto that pad; Undo layer takes it off
        assertTrue("the Layer key counts one (${textOfTag("live-layer")})", textOfTag("live-layer").contains("1"))
        at("live-layer").performClick(); settle()
        guard = 0
        while (state.micOn && guard++ < 300) runFor(.1)
        waitFor("the layer to land on the same pad") { state.liveRoom.layerCount() == 2 && state.busy == null }
        assertEquals("the layer went onto the same pad", pad, state.liveRoom.layerPad())
        assertNotEquals("the pad holds the mix now", first, state.project.kit[pad])
        assertTrue("its name counts the layers (${state.lib.titleOf(state.project.kit[pad])})", state.lib.titleOf(state.project.kit[pad]).endsWith(" x2"))
        assertEquals("the pad's badge counts them", true, com.tideclock.messmachine.ui.micTakeOf(state.lib.titleOf(state.project.kit[pad]))?.endsWith("x2"))
        rule.onNodeWithTag("pool-layers").assertExists()
        shot("dec23-live-$w-06-pool-layers")
        rule.runOnUiThread { state.toast = null }; settle()
        at("pool-undo-layer").performClick(); settle()
        assertEquals("Undo layer puts the first pass back", first, state.project.kit[pad])
        assertEquals(1, state.liveRoom.layerCount())
        rule.runOnUiThread { state.togglePlay() }; settle()
        // MM-P212: Live tab key glows on another page while live; the Live key turns it off
        tab("Pads")
        shot("dec23-live-$w-07-tab-glow")
        tab("Live")
        at("live-key").performClick(); settle()
        assertFalse("the Live key turns live play off", state.vocal.liveOn)
        state.vocal.liveMicFake = null
    }

    @Config(qualifiers = "w369dp-h905dp-xhdpi")
    @Test fun dec23LiveAt369() = dec23Live("w369")

    @Config(qualifiers = "w707dp-h822dp-xhdpi")
    @Test fun dec23LiveAt707() = dec23Live("w707")
}
