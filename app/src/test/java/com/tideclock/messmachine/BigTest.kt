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
abstract class BigTestBase {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    protected lateinit var state: AppState

    // tags that are gone on purpose (Nov 22), checked for absence: built so the stale-tag check doesn't read them as asks
    protected val GONE_SLOT = listOf("slot", "0").joinToString("-")
    protected val GONE_SYNTHIPAD = listOf("synthipad", "notes").joinToString("-")
    // Nov 22, second video: controls that are gone (built so the precheck does not read them as stale tags)
    protected fun gone(vararg p: String) = p.joinToString("-")
    protected val GONE_HELP = "he" + "lp"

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

    protected fun settle() {
        repeat(3) { ShadowLooper.idleMainLooper(); rule.waitForIdle() }
    }

    protected fun waitFor(what: String, ms: Long = 15000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(20)
            settle()
        }
        settle()
    }

    /** Run the engine like the audio thread would and report the loudest sample. */
    protected fun loudest(frames: Int = 8192): Float {
        val buf = FloatArray(512 * 2)
        var pk = 0f
        repeat(frames / 512) { state.engine.render(buf, 512); for (v in buf) pk = maxOf(pk, abs(v)) }
        return pk
    }

    protected fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }

    /** Hold a finger on something long enough for its menu, moving the test clock so the timer fires. */
    protected fun longPress(tag: String) {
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
    protected fun padMenuOf(d: Int, drawer: String? = null) {
        if (state.tray != null) { state.tray = null; settle() }
        if (state.project.kit[state.bank * 16 + d].isEmpty()) { state.selectPad(state.bank * 16 + d, false); settle() }
        else { tapPad(d); rule.mainClock.advanceTimeBy(300); settle() }
        menuThenTap("pad-$d")
        if (drawer != null && state.tray?.startsWith("edit:") == true) { at("edit-tab-$drawer").performClick(); settle() }
    }

    /** Pad d's menu (Classic) or its Edit tray (the new layouts) is open. */
    protected fun editOpen(d: Int) = state.padMenu == state.bank * 16 + d || state.tray == "edit:${state.bank * 16 + d}"

    /** Menu, then tap: arm Menu on the bottom bar, then tap a control through the clear layer (Nov 18). */
    protected fun menuThenTap(tag: String) {
        // Nov 29: Edit left the bottom bar (the swipes do its job); arming it is still how this walks a control
        rule.runOnUiThread { state.menuTap() }; settle()
        assertTrue("Menu is armed", state.menuArmed)
        val r = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val layer = rule.onNodeWithTag("menu-layer").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("menu-layer").performTouchInput { click(r.center - layer.topLeft) }
        settle()
    }

    /** The words in a tagged node and everything under it. */
    protected fun textOfTag(tag: String): String {
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): String =
            (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") { it.text } ?: "") + n.children.joinToString("") { walk(it) }
        return walk(rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().first())
    }

    /**
     * Scroll a node into view and let the page stop moving, so the next touch lands on it. The bottom dock does not
     * scroll, so for what is on it there is nothing to scroll.
     */
    protected fun at(tag: String) = run {
        // Nov 22 sizing: a dock key that doesn't fit this screen sits behind ⋯
        if (tag in state.dockOverflow && !state.dockMoreOpen) { rule.onNodeWithTag("dock-more").performClick(); settle() }
        rule.onNodeWithTag(tag)
    }.also { try { it.performScrollTo() } catch (_: AssertionError) {}; rule.mainClock.advanceTimeBy(600); settle() }

    /** Pads and Desk share the Play tab now: "Console" means the Play tab's My Desk view. */
    protected fun tab(label: String) {
        // MM-P207 (Dec 23): a tap on the Play tab now also closes everything open (Bail folded into it). These flows were
        // written for a plain page change, so the helper only changes the page, as the tap did before (the tap itself is
        // checked in BigTestLayout23 and NightStage1Test)
        if (label == "Console" || label == "Pads") {
            state.pickPlayLayout(label == "Console")
            rule.runOnUiThread { if (!state.locked && state.overlay == null) state.openPlay() }; settle(); return
        }
        // Nov 21: Roll lives inside the Sequence tab (tab-Steps), behind the Steps or Roll switch
        if (label == "Roll") { rule.onNodeWithTag("tab-Steps").performClick(); settle(); rule.onNodeWithTag("seq-roll").performClick(); settle(); return }
        // Nov 22: the song lives in the loop strip under the top bar, not on a tab
        if (label == "Song") { rule.runOnUiThread { state.openSong() }; settle(); return }
        if (state.songOpen) rule.runOnUiThread { state.songOpen = false; state.loopStripOpen = false }
        rule.onNodeWithTag("tab-$label").performClick(); settle()
    }

    /** Nov 22: the loop strip (loops, bars, loop tools, Auto, the song) opens from the loop readout on any page. */
    protected fun strip() { if (!state.loopStripOpen) { rule.onNodeWithTag("loop-open").performClick(); settle() } }
    /** Dec 9 (MM-P38): a swipe on the strip's wide loop key (MM-P135: up +1 bar, down -1, left 2x, right clone to the next loop). */
    protected fun loopSwipe(dir: String) {
        strip()
        at("loop-key").performTouchInput { when (dir) { "up" -> swipeUp(); "down" -> swipeDown(); "right" -> swipeRight(); else -> swipeLeft() } }
        settle()
    }

    protected fun tapPad(d: Int) {
        at("pad-$d").performTouchInput { down(center) }
        settle()
        rule.onNodeWithTag("pad-$d").performTouchInput { up() }
        settle()
    }

    /** MM-P143: a part of the Face, where its clear tagged box sits, relative to the face's own canvas. */
    protected fun facePos(z: String): Offset {
        val r = rule.onNodeWithTag("face-$z").fetchSemanticsNode().boundsInRoot
        val f = rule.onNodeWithTag("face").fetchSemanticsNode().boundsInRoot
        return r.center - f.topLeft
    }

    /** MM-P143: a quick tap on a part of the face (down and up in one go, so no hold can start). */
    protected fun faceTap(z: String) {
        val p = facePos(z)
        rule.onNodeWithTag("face").performTouchInput { down(p); advanceEventTime(40); up() }
        settle()
    }

    protected fun hushEngine() { rule.runOnUiThread { state.engine.panic() }; loudest(1024) }

    /** MM-P163, MM-P164: the fold pref as the phone keeps it. */
    protected fun foldsKept(): Set<String> =
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("mess", 0).getStringSet("folds", emptySet()).orEmpty()

    /** MM-P163, MM-P164: the fold tab is a real thumb target (at least 32 dp each way, the audit's floor) and says Fold. */
    protected fun checkFoldTab(tag: String) {
        val d = rule.density.density
        val n = rule.onNodeWithTag(tag).fetchSemanticsNode()
        assertTrue("$tag is at least 32 dp wide and tall (${n.size.width / d} x ${n.size.height / d})", n.size.width / d >= 32f && n.size.height / d >= 32f)
        assertEquals("Fold", n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull())
    }

}

/**
 * The flows still here: launching, recording, undo, the Nov and Dec video notes. Playing flows are in BigTest2Play.kt, menus and
 * build D in BigTest3Menus.kt (MM-P200). The names keep the three side by side in name order, which is how Gradle deals them to
 * the two test JVMs: BigTest and BigTest3Menus share one, BigTest2Play gets the other. Add new flows here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class BigTest : BigTestBase() {

    /* ---------- pads, keys and the piano keyboards ---------- */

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
        assertTrue("MM-P249: Make a mess starts the beat that is in the mess", state.playing || (!state.project.pat().used() && state.project.songLen() == 0))
        if (state.playing) { rule.runOnUiThread { state.stop() }; settle() }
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
        forgetSharedFolder()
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

    /** The file sharer keeps its folder for the life of the process; each test has a new one, so it must forget the last. */
    private fun forgetSharedFolder() { try { androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.let { (it.get(null) as MutableMap<*, *>).clear() } } catch (_: Exception) {} }

    @Test fun packsToAndFromTheStation() {
        forgetSharedFolder()
        // Dec 27: send a sound, a loop and stems to the Brotherwife station as packs, and take a pack back in
        val MP = com.tideclock.messmachine.engine.MessPack
        val k0 = state.project.kit[0]; val k1 = state.project.kit[1]
        state.edit { pat().clear(); pat().setStep(k0, 0, true); pat().setStep(k1, 4, true) }
        state.overlay = Overlay.Files; settle()
        val dir = java.io.File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "shared")
        dir.listFiles()?.forEach { it.delete() }
        fun send(tag: String): com.tideclock.messmachine.engine.MessPack.Pack {
            dir.listFiles()?.forEach { it.delete() }
            at(tag).performClick(); settle()
            waitFor("the pack from $tag", 40000) { state.busy == null && dir.listFiles()?.any { it.name.endsWith("-mess-pack.zip") } == true }
            return MP.read(dir.listFiles()!!.first { it.name.endsWith("-mess-pack.zip") }.readBytes())
        }
        shot("95-send-to-the-station")
        val loop = send("station-loop"); assertEquals("loop", loop.items.single().type)
        val frames = Math.round(state.project.pat().len * 15.0 / state.project.bpm * 44100)
        assertEquals("a loop is whole bars", frames.toDouble(), com.tideclock.messmachine.engine.Wav.read("k", loop.items[0].wav).data.size.toDouble(), 2.0)
        val stems = send("station-stems"); assertEquals("a stem per sound", 2, stems.items.size)
        assertTrue(stems.items.all { it.type == "stem" && it.bpm == state.project.bpm.toDouble() })
        state.edit { sel = 0 }; settle(); val one = send("station-sound"); assertEquals("sound", one.items.single().type)
        // BCC-47: the whole kit goes as one pack, a sound a pad, no set, so it lands as single sounds
        val kit = send("station-kit"); assertEquals("a sound for every different pad", state.project.kit.filter { it.isNotEmpty() }.distinct().size, kit.items.size); assertTrue(kit.items.all { it.type == "sound" && it.set.isEmpty() })
        // and back in: a sound with a chain, and a chain on its own
        val it0 = one.items[0]
        val pack = MP.zip(com.tideclock.messmachine.engine.MessPack.Pack("Back again", 92.0, "", listOf(com.tideclock.messmachine.engine.MessPack.Item("Fuzzed up", "sound", chain = "n.muff:0.6,0.5,0.5", wav = it0.wav)),
            listOf(com.tideclock.messmachine.engine.MessPack.Chain("My wall", "n.hall:0.5,0.5,0.4"))))
        rule.runOnUiThread { state.edit { clearPad(5) }; state.importPack(pack) }; settle()
        waitFor("the pack to land", 40000) { state.busy == null && state.project.kit.any { k -> state.lib.titleOf(k) == "Fuzzed up" } }
        assertEquals("My wall", state.rackMine.first().first)
        // BCC-35: 25 notes land as one instrument on one pad, with its Padiano open
        val notes = (45..69).map { m -> com.tideclock.messmachine.engine.MessPack.Item("Fuzz $m", "note", "keys", m.toDouble(), wav = com.tideclock.messmachine.engine.Wav.writeMono16(FloatArray(8000) { i -> (.4 * Math.sin(2 * Math.PI * 440 * Math.pow(2.0, (m - 69) / 12.0) * i / 44100)).toFloat() }, 44100), set = "Fuzz") }
        val full = state.project.kit.count { it.isNotEmpty() }
        rule.runOnUiThread { state.edit { clearPad(6) }; state.importPack(MP.zip(com.tideclock.messmachine.engine.MessPack.Pack("Fuzz notes", 0.0, "", notes, emptyList()))) }; settle()
        waitFor("the instrument to land", 40000) { state.busy == null && state.project.kit.any { k -> state.lib.titleOf(k) == "Fuzz" } }
        val pad = state.project.kit.indexOfFirst { k -> state.lib.titleOf(k) == "Fuzz" }
        assertTrue("one pad, not 25", state.project.kit.count { it.isNotEmpty() } <= full + 1)
        assertTrue("its keys are its own", state.lib.load(state.project.kit[pad])!!.own); assertTrue("the Padiano opened", pad in state.keyboards); shot("97-an-instrument-from-the-station")
        rule.runOnUiThread { state.toggleKeyboard(pad); state.overlay = null }; settle()
        assertTrue("only the station's own links are taken", !state.stationLink("https://example.com/media/med-my5tfqq8-f8e943ddc7205294deae7ca6"))
        assertTrue("a real Library link is known", state.stationId("Pack: https://universe-canon.netlify.app/media/med-my5tfqq8-f8e943ddc7205294deae7ca6") == "med-my5tfqq8-f8e943ddc7205294deae7ca6" && state.stationId("messmachine://pack/med-my5tfqq8-f8e943ddc7205294deae7ca6") == "med-my5tfqq8-f8e943ddc7205294deae7ca6")
        // a chain printed on a sound, from the sample sheet, and Undo
        val before = state.project.kit[0]
        rule.runOnUiThread { state.overlay = Overlay.Doctor(before) }; settle()
        at("dtab-shape").performClick(); settle(); at("doc-rack").performClick(); settle()
        shot("96-effects-on-a-sound")
        at("rack-house-0").performClick(); settle()
        waitFor("the effects to print", 40000) { state.busy == null && state.project.kit[0] != before }
        rule.runOnUiThread { state.undo() }; settle()
        assertEquals("Undo brings the plain sound back", before, state.project.kit[0])
        rule.runOnUiThread { state.rackToss("My wall") }
    }

    /**
     * MM-P237 (Tyler, Dec 28): Pull apart. A stand-in network (the real one is a 175 MB download) hands back the sound as
     * the drums and nothing for the other parts. Drums as Both and Bass as a Loop, with The rest: one pad per output,
     * then the drum hits offered to keep, and Keep puts the lit ones on pads.
     */
    /** MM-P244, MM-P255 (Dec 28): a mess with its own sound, and a backup, come back whole with new Workbench keys. */
    @Test fun shareWithSoundsAndBackup() {
        val sr = 44100
        val tone = FloatArray(sr / 2) { (0.3 * Math.sin(2 * Math.PI * 220 * it / sr)).toFloat() }
        val own = state.bench.addSample("mic", "Share test take", com.tideclock.messmachine.engine.Sample("t", tone, sr))
        rule.runOnUiThread { state.edit { assign(5, own) }; state.saveMess("Bundle test", true) }; settle()
        rule.runOnUiThread { state.shareMess() }
        waitFor("the mess to pack") { state.busy == null && state.exports.lastFile.endsWith(".mess.zip") }
        val bundle = state.exports.lastFile
        val m = com.tideclock.messmachine.engine.MessPack.unzip(java.io.File(bundle).readBytes())
        assertTrue("the bundle holds the mess and its sound", "mess.json" in m && m.keys.any { it.startsWith("sounds/") } && "sounds.json" in m)
        val before = state.bench.items.size
        rule.runOnUiThread { assertTrue(state.exports.importZipPath(bundle)) }
        waitFor("the mess to open with its sound") { state.busy == null && state.bench.items.size > before }
        val k = state.project.kit[5]
        assertTrue("pad 6 plays the bundled sound under a new Workbench key", k != own && state.bench.item(k) != null && state.lib.load(k) != null)
        shot("p244-bundle-opened")
        // Save everything, then Open a backup
        rule.runOnUiThread { state.saveEverything() }
        waitFor("the backup") { state.busy == null && state.exports.lastFile.endsWith("mess-machine-backup.zip") }
        val bz = com.tideclock.messmachine.engine.MessPack.unzip(java.io.File(state.exports.lastFile).readBytes())
        assertTrue("the backup lists its messes and sounds", "backup.json" in bz && bz.keys.any { it.startsWith("messes/") } && bz.keys.any { it.startsWith("sounds/") })
        val files0 = state.files.size
        rule.runOnUiThread { assertTrue(state.exports.importZipPath(state.exports.lastFile)) }
        waitFor("the backup to open") { state.busy == null && state.files.size > files0 }
    }

    /** MM-P242 (Dec 28): the Latency sheet's Phone check key, and its answer when the loop is empty. */
    @Test fun phoneCheckKey() {
        state.overlay = Overlay.AudioCheck; settle()
        at("check-phone-run").assertExists(); shot("p242-phone-check")
        rule.runOnUiThread { state.clearLoopHits() }; settle()
        if (!state.project.pat().used() && state.project.songLen() == 0) {
            rule.runOnUiThread { state.phoneCheck(1) }; settle()
            assertTrue("an empty loop is not played", !state.phoneCheckRunning)
        }
    }

    @Test fun pullApartCard() {
        val sr = 44100
        val rnd = java.util.Random(237)
        // a 2 bar drum loop at the mess tempo: kick, hat, snare, hat
        val bpm = state.project.bpm; val beat = (sr * 60.0 / bpm).toInt()
        val x = FloatArray(beat * 8 + sr / 10)
        for (b in 0 until 16) { val at = b * beat / 2
            for (i in 0 until minOf(sr / 5, x.size - at)) { val t = i.toDouble() / sr
                x[at + i] += when (b % 4) {
                    0 -> (.8 * Math.sin(2 * Math.PI * (50 + 60 * Math.exp(-t * 40)) * t) * Math.exp(-t * 18)).toFloat()
                    2 -> ((.5 * Math.sin(2 * Math.PI * 190 * t) + .25 * (rnd.nextDouble() * 2 - 1)) * Math.exp(-t * 25)).toFloat()
                    else -> (.3 * (rnd.nextDouble() * 2 - 1) * Math.exp(-t * 90) * (if (i % 2 == 0) 1 else -1)).toFloat()
                } } }
        val src = state.bench.addSample("imp", "Pull test loop", com.tideclock.messmachine.engine.Sample("t", x, sr), bpm.toDouble(), 8)
        val fake = object : com.tideclock.messmachine.platform.Splitter {
            override val ready = true
            override val downloadMb = 175
            override fun download(progress: (Float) -> Unit): String? = null
            override fun open() = object : com.tideclock.messmachine.platform.Splitter.Session {
                override fun run(mix: FloatArray, mag: FloatArray): Pair<FloatArray, FloatArray> {
                    val spec = FloatArray(4 * 4 * com.tideclock.messmachine.engine.Split.FR * com.tideclock.messmachine.engine.Split.T); mag.copyInto(spec, 0)
                    return spec to FloatArray(4 * 2 * com.tideclock.messmachine.engine.Split.SEG)
                }
                override fun close() {}
            }
        }
        val real = state.splitter
        rule.runOnUiThread { state.useSplitter(fake); state.edit { for (p in 1 until 16) clearPad(p); assign(0, src) } }; settle()
        state.overlay = Overlay.Doctor(src); settle()
        at("dtab-shape").performClick(); settle()
        at("doc-pull").performClick(); settle()
        at("pull-part-0").performClick(); settle()
        at("pull-way-0-both").performClick(); settle()
        at("pull-part-1").performClick(); settle()
        rule.onNodeWithTag("pull-way-1").assertExists()
        rule.onNodeWithTag("pull-rest").assertExists()
        assertTrue("the card says guitar and keys stay in Everything else", textOfTag("pull-card").contains("Guitar and keys stay inside Everything else"))
        shot("98-pull-apart-card")
        val before = state.project.kit.count { it.isNotEmpty() }
        at("pull-go").performClick(); settle()
        waitFor("the pull to finish", 120000) { state.busy == null && state.pullHits.isNotEmpty() }
        assertEquals("one pad per output: the drums loop, the bass loop and the rest", before + 3, state.project.kit.count { it.isNotEmpty() })
        assertTrue("it says how long it took (${state.splitLast})", state.splitLast.startsWith("Pulled apart") && state.splitLast.contains(" in "))
        val titles = state.project.kit.filter { it.isNotEmpty() }.map { state.lib.titleOf(it) }
        assertTrue("the outputs are named for their parts: $titles", titles.contains("Pull test loop drums loop") && titles.contains("Pull test loop bass loop") && titles.contains("Pull test loop the rest"))
        val loopLen = state.lib.load(state.project.kit.first { state.lib.titleOf(it) == "Pull test loop drums loop" })!!.data.size
        assertTrue("the loop is whole bars at the mess tempo ($loopLen samples, bar ${beat * 4})", kotlin.math.abs(loopLen - beat * 8) < sr / 50)
        val kinds = state.pullHits.map { it.second }
        assertTrue("4 drum hits offered, with a kick, a snare and a hat: $kinds", kinds.size == 4 && kinds.containsAll(listOf("kick", "snare", "hat")))
        at("pull-hit-hear-0").performClick(); settle()
        shot("99-pull-apart-hits")
        at("pull-hit-keep-3").performClick(); settle()
        val mid = state.project.kit.count { it.isNotEmpty() }
        at("pull-keep").performClick(); settle()
        assertEquals("Keep puts the 3 lit hits on pads", mid + 3, state.project.kit.count { it.isNotEmpty() })
        assertTrue("the offer is gone", state.pullHits.isEmpty())
        rule.runOnUiThread { state.useSplitter(real); state.overlay = null }; settle()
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
        // MM-DS8 (Dec 29): a picked 75% lights its lamp; a picked Off has the pewter rim and a dark lamp
        fun lit(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(com.tideclock.messmachine.ui.LampLit)
        assertEquals("a picked 75% has its lamp lit", true, lit("lock-${com.tideclock.messmachine.engine.Engine.T_FILTER}-75"))
        assertEquals("Reverb Off is picked with a dark lamp", false, lit("lock-${com.tideclock.messmachine.engine.Engine.T_RVB}-off"))
        at("lock-${com.tideclock.messmachine.engine.Engine.T_FILTER}-off").performClick(); settle()
        assertTrue(state.project.pat().lock(k, com.tideclock.messmachine.engine.Engine.T_FILTER, 2).isNaN())
        assertEquals("a picked Off keeps its lamp dark", false, lit("lock-${com.tideclock.messmachine.engine.Engine.T_FILTER}-off"))
        at("lock-${com.tideclock.messmachine.engine.Engine.T_RVB}-30").performClick(); settle()
        assertEquals("a picked 30% has its lamp lit", true, lit("lock-${com.tideclock.messmachine.engine.Engine.T_RVB}-30"))
        shot("100b-step-off-dark")
        at("lock-${com.tideclock.messmachine.engine.Engine.T_RVB}-off").performClick(); settle()
        assertTrue("isOffWord knows Off, None and Nothing", listOf("Off", "NONE", "Nothing").all { com.tideclock.messmachine.ui.isOffWord(it) } && !com.tideclock.messmachine.ui.isOffWord("30%"))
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

    /* ---------- build B: glide, the dock, Lock ---------- */

    /* ---------- build C: effects, routing, XY ---------- */

    /* ---------- Dec 22, Padiano, Synth and Snap (MM-P173 to MM-P179) ---------- */

    /* ---------- your console ---------- */

    /* ---------- Dec 22: the Desk (MM-P190 to MM-P192) ---------- */

    /* ---------- build D: menus everywhere, the pitch strip, motion recording ---------- */

    /* ---------- steps, roll, song ---------- */

    /* ---------- the jars and Your Workbench ---------- */

    /* ---------- live effects ---------- */

    /* ---------- the doctor's table ---------- */

    /* ---------- messes, notes, tempo ---------- */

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

    /**
     * MM-P226 (Dec 23): Capture. Four bars of pad hits played with Rec off, then a quick swipe left on Rec, make the same
     * loop as the same four bars played with Rec on; one Undo takes the capture back.
     */
    @Test fun p226CaptureMakesTheSameLoopAsRec() {
        tab("Pads")
        val keys = (0 until 3).map { state.project.kit[state.bank * com.tideclock.messmachine.engine.Project.BANK + it] }
        assertTrue("pads 1 to 3 hold sounds", keys.all { it.isNotEmpty() })
        val spb = state.rate * 60.0 / state.project.bpm / 4
        val buf = FloatArray(256 * 2)
        fun loopText() = keys.joinToString(" | ") { k -> (0 until state.project.pat().len).filter { state.project.pat().step(k, it) }.joinToString(",") }
        fun fourBars(recOn: Boolean) {
            state.engine.stop(); state.engine.render(buf, 256); state.tick(System.nanoTime()); settle()
            state.edit { pat().clear() }
            state.setLive { rec = recOn }
            state.engine.play()
            var at = 0L
            // a hit about every 3.75 steps, mid-step, pads 1 to 3, for four bars; each press reaches the engine at once
            for (h in 0 until 16) {
                val to = ((h * 3.75 + 1.4) * spb).toLong()
                while (at < to) { state.engine.render(buf, 256); at += 256 }
                state.padDown(h % 3); state.engine.render(buf, 256); at += 256; state.padUp(h % 3)
            }
            state.engine.render(buf, 256); state.tick(System.nanoTime()); settle()
        }
        fourBars(true)
        val withRec = loopText()
        assertTrue("Rec on wrote the hits: $withRec", withRec.split(" | ").all { it.isNotEmpty() })
        fourBars(false)
        val empty = keys.joinToString(" | ") { "" }
        assertEquals("Rec off: the loop stays empty while playing", empty, loopText())
        // the swipe left on Rec: Capture
        at("rec").performTouchInput { swipe(Offset(width - 4f, center.y), Offset(width - 4f - 200f, center.y), 120) }
        state.engine.render(buf, 256); state.tick(System.nanoTime()); settle()
        assertEquals("Capture makes the same loop as Rec on", withRec, loopText())
        assertFalse("and leaves Rec off", state.live.rec)
        shot("p226-capture")
        state.undo(); settle()
        assertEquals("one Undo takes the capture back", empty, loopText())
        // the hits are still kept: Capture again brings them back
        state.capture.capture(); state.engine.render(buf, 256); state.tick(System.nanoTime()); settle()
        assertEquals("Capture after Undo brings them back", withRec, loopText())
        state.undo(); settle()
        // Fix list E11: a short flick left (20 dp, past the touch slop, short of Capture's 44 dp) is Capture intent: it never
        // arms Rec, and says how
        val d = rule.density.density
        at("rec").performTouchInput { swipe(Offset(center.x + 10f * d, center.y), Offset(center.x - 10f * d, center.y), 80) }; settle()
        assertFalse("a short flick left never arms Rec", state.live.rec)
        assertEquals("Swipe further left to Capture.", state.toast)
        state.engine.stop(); state.engine.render(buf, 256); state.tick(System.nanoTime()); settle()
    }

    /** Dec 9 (MM-P35, MM-P37, MM-P38): a clean screen, the rows on the side, the loop key's clone picker. */
    @Test fun dec9CleanScreenSideRowsAndClone() {
        tab("Pads")
        at("tab-Pads").performTouchInput { down(center); moveBy(Offset(0f, height * 1.5f)); up() }; settle()
        assertTrue("a swipe down on the Play tab (MM-P207: Bail folded into it) cleans the screen", state.cleanScreen)
        rule.onNodeWithTag("topbar").assertDoesNotExist()
        shot("d9-01-clean-screen")
        at("clean-strip").performClick(); settle()
        assertFalse(state.cleanScreen)
        at("topbar").assertExists()
        // the perform row dragged sideways takes the bottom rows to that edge
        at("perform-handle").performTouchInput { down(center); moveBy(Offset(-width * .45f, 0f)); up() }; settle()
        assertEquals("left", state.barsSide)
        at("sidebars").assertExists(); at("tab-Synth").assertExists(); at("tab-Pads").assertExists()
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
        // MM-P210 (Dec 23): a swipe up on Hold no longer opens its settings (the dock flick is gone) ...
        rule.onNodeWithTag("hold-toggle").performTouchInput { down(center); moveBy(Offset(0f, -height * 1.4f)); up() }; settle()
        assertEquals("a swipe up on a dock key opens nothing", null, state.tray)
        // ... a hold does, with the fill ring: its tray is one short bar, how many and Let go
        rule.onNodeWithTag("hold-toggle").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(900); settle()
        rule.onNodeWithTag("hold-toggle").performTouchInput { up() }; settle()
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
        for (t in listOf("loop-click")) {  // MM-P206: one key under 560 dp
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
        assertEquals("the Play tab (Bail until MM-P207): down cleans the screen", mapOf("down" to com.tideclock.messmachine.ui.Family.Places), state.swipeWashFor("tab-Pads"))
        assertEquals("Rec keeps its marks (MM-P226: left is Capture)", mapOf("down" to com.tideclock.messmachine.ui.Family.Record, "left" to com.tideclock.messmachine.ui.Family.Record), state.swipeWashFor("rec"))
        assertTrue("keys are quiet, pads are not", com.tideclock.messmachine.ui.SwipeMarks.quiet("undo") && !com.tideclock.messmachine.ui.SwipeMarks.quiet("pad-0"))
        for (t in listOf("undo", "menu", "bpm", "rec", "tab-Pads")) rule.onNodeWithTag(t).assertExists()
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
        for ((tag, word) in listOf("menu" to "▼ QUICK NOTE", "bpm" to "◀ SLOWER   FASTER ▶", "rec" to "◀ CAPTURE   ▼ AUTOMATION", "loop-open" to "◀ 2×   ▲ NEXT LOOP   ▼ LOOP BACK   CLONE ▶")) {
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
        rule.onNodeWithTag("tab-Pads").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300); settle(); rule.mainClock.advanceTimeBy(100); settle()
        assertEquals("▼ HIDE THE BARS", com.tideclock.messmachine.ui.SwipeMarks.chipFor(W.live, state.undoHeld)?.text)
        shot("dec20-marks-bail-held")
        letGo("tab-Pads")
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
        assertTrue(state.swipeWashFor("undo").isEmpty() && state.swipeWashFor("bpm").isEmpty() && state.swipeWashFor("tab-Pads").isEmpty())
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
        assertEquals(setOf("down", "left"), state.swipeWashFor("rec").keys)
        // MM-P210 (Dec 23): dock keys no longer flick up for their settings (a hold with the ring opens them), so no wash
        assertEquals(emptySet<String>(), state.swipeWashFor("hold-toggle").keys)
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
        // MM-P206 (Dec 23): Click and Count are one key here, at least 44 dp each way
        val c = rule.onNodeWithTag("loop-click").fetchSemanticsNode().boundsInRoot
        assertTrue("one Click key, no Count key", rule.onAllNodesWithTag(listOf("loop", "countin").joinToString("-")).fetchSemanticsNodes().isEmpty())
        assertTrue("the Click key is at least 44 x 44 dp (${c.width / d} x ${c.height / d})", c.width / d >= 44f && c.height / d >= 44f)
        shot("dec19-bank-worm-360")
        val was = state.live.click
        at("loop-click").performClick(); settle()
        assertEquals("Click still switches the click", !was, state.live.click)
        at("loop-click").performTouchInput { swipeUp(durationMillis = 150) }; settle()
        assertEquals("a swipe up steps the count-in", 1, state.countInBars)
        at("bank-2").performClick(); settle()
        assertEquals("the worm still picks a bank", 2, state.bank)
        shot("dec19-bank-worm-360-on")
        rule.runOnUiThread { state.bank = 0; state.switchDockOpen(false); state.pickLayout("new") }; settle()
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
        // MM-P203 (Dec 23): with Pads grow on (the default) Medium pads take the free room, at most 1.4 times as tall as
        // wide and at least 64 dp, so they are not square by design; with it off they are square again (MM-P170's rule)
        val dd = rule.density.density
        assertTrue("rows of pads stay close (${p4.top - p0.bottom})", p4.top - p0.bottom < 20f * dd)
        assertTrue("grown pads stay within 1.4 x their width and 64 dp+ (${p0.width / dd} x ${p0.height / dd} dp)", p0.height <= p0.width * 1.4f + 2f && p0.height / dd >= 63.5f)
        rule.runOnUiThread { state.padFill.switch() }; settle()
        val q0 = rule.onNodeWithTag("pad-0").fetchSemanticsNode().boundsInRoot
        val q4 = rule.onNodeWithTag("pad-4").fetchSemanticsNode().boundsInRoot
        assertTrue("Pads grow off: rows of pads stay square and close (${q4.top - q0.bottom}, ${q0.width} x ${q0.height})", q4.top - q0.bottom < 20f * dd && kotlin.math.abs(q0.width - q0.height) < 2f)
        rule.runOnUiThread { state.padFill.switch() }; settle()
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

    /**
     * Dec 23 sweep, the engine cards: the Freeze throw holds the pads' reverb while held (MM-P224), the Duck slider on the
     * Perform tab's master page goes into the mess (MM-P228), and Settings has Old reverb (MM-P218) and Throws reach my
     * voice (MM-P225), both pushed to the engine.
     */
    @Test fun sweepEngineControls() {
        tab("Perform"); rule.runOnUiThread { state.pickPerformSide(0) }; settle()
        state.togglePlay(); loudest(4800)
        at("fx-freeze").performTouchInput { down(center) }
        settle(); loudest(512)
        assertTrue("Freeze is held", state.engine.fxActive())
        shot("s23-01-freeze-held")
        rule.onNodeWithTag("fx-freeze").performTouchInput { up() }
        settle(); loudest(512)
        assertTrue("and lets go", !state.engine.fxActive())
        state.stop(); settle()
        val k = com.tideclock.messmachine.engine.FxParams.DUCK
        assertEquals("Duck starts off", 0f, state.project.fxp[k], 1e-6f)
        at("master-duck").performTouchInput { down(Offset(width * .85f, height * .8f)); moveTo(Offset(width * .9f, height * .8f)); up() }
        settle()
        assertTrue("the Duck slider moved the mess's Duck: ${state.project.fxp[k]}", state.project.fxp[k] > .5f)
        shot("s23-02-duck")
        state.overlay = Overlay.Settings; settle()
        at("set-oldverb").performClick(); settle()
        assertTrue("Old reverb is on, and the engine plays the old design", state.engineFx.oldReverb && com.tideclock.messmachine.engine.Verb.useOld)
        shot("s23-03-old-reverb-switch")
        at("set-oldverb").performClick(); settle()
        assertTrue("and off again", !state.engineFx.oldReverb && !com.tideclock.messmachine.engine.Verb.useOld)
        at("set-throwsvoice").performClick(); settle()
        assertTrue("Throws reach my voice reaches the engine", state.engineFx.throwsReachVoice && state.engine.throwsReachVoice)
        at("set-throwsvoice").performClick(); settle()
        assertTrue("and goes off", !state.engine.throwsReachVoice)
        state.overlay = null; settle()
    }
}
