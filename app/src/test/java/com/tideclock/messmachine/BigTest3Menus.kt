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
 * The big test, part: menus everywhere, MIDI, help, the design check and the build D flows. Moved whole out of BigTest.kt (MM-P200, Dec 23) so the big test runs in two JVMs at
 * once with the forks evened out; the setup and helpers are BigTestBase in BigTest.kt.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class BigTest3Menus : BigTestBase() {
    /**
     * BT-1, BT-5: the design check. Walks every page and sheet, counts the controls outside the playing
     * surface (a row of one- or two-character buttons like 1 2 3 4 or A to H counts once), and lists
     * labels that show up on more than one page. Over a target, or repeated, needs a line with a reason in
     * design/exceptions.txt. The table goes to build/screens/design-check.md (published with the screens).
     * DESIGN_CHECK=report only reports.
     */
    @Test fun designCheck() {
        // MM-P250 (Dec 28): the pedal board and the Vox body are played (stomped, sung through), like the pads
        val surface = listOf("pad-", "steps-", "piano-keys-", "roll", "bar-", "slot-", "mess-pic-", "pedalboard", "vox-body")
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
        // MM-P231 (Dec 23): the Live room (pool, its live panel, the Pedal Station with a take and with a pedal's knobs, Vox
        // with an organ's knobs) and the Perform tab
        rule.runOnUiThread { state.liveRoom.openView("pool") }; page("Live: pool")
        rule.runOnUiThread { state.liveRoom.liveFoldOpen = true }; page("Live: pool, live panel")
        rule.runOnUiThread { state.liveRoom.liveFoldOpen = false; state.liveRoom.openView("pedals") }; page("Live: pedals")
        val tone = FloatArray(44100) { (0.2 * Math.sin(2 * Math.PI * 110 * it / 44100) * Math.exp(-it / 20000.0)).toFloat() }
        rule.runOnUiThread { state.liveRoom.keep("pedals", com.tideclock.messmachine.engine.Sample("check", tone, 44100), "Clean: the app was quiet, so there was nothing to take out.") }
        page("Live: pedals, take")
        rule.runOnUiThread { state.pedalOpen = "verb" }; page("Live: pedals, knobs")
        rule.runOnUiThread { state.pedalOpen = null; state.liveRoom.openView("vox") }; page("Live: vox")
        rule.runOnUiThread { state.voxOpen = "skull" }; page("Live: vox, knobs")
        rule.runOnUiThread { state.voxOpen = null; state.tab = Tab.Perform }; page("Perform")
        tab("Pads")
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
        // MM-P231 (Dec 23): the Live room joined the check over its target. Until each has a line in design/exceptions.txt
        // (Tyler's reason) it is held at the count it had then, so it can shrink but not grow.
        // Fix list E3: counted again after the live builder's merge, which added a key Tyler approved on each page (MM-P212's
        // compact Live key on Pool, Pedals and Vox; MM-P227's Layer key beside Rec on the Pool), so the plain pool joins
        // (pedals, knobs: 30 since Fix list E13 made the Verb's type a pick-one slider, MM-P209's rule; it was a fader)
        val heldAt = mapOf("Live: pool" to 14, "Live: pool, live panel" to 16, "Live: pedals" to 23, "Live: pedals, take" to 27, "Live: pedals, knobs" to 30,
            "Live: vox" to 16, "Live: vox, knobs" to 18)
        for ((n, l) in pages) {
            val over = l.size > 12
            val allowed = okScreens[n]?.let { l.size <= it } ?: false
            val held = !allowed && heldAt[n]?.let { l.size <= it } == true
            if (over && !allowed && !held) problems.add("$n has ${l.size} controls (target 12${heldAt[n]?.let { ", held at $it since MM-P231" } ?: ""}): ${l.joinToString(", ")}")
            out.append("| $n | ${l.size} | ${if (!over) "ok" else if (allowed) "over, with a reason" else if (held) "OVER, held at ${heldAt[n]} (MM-P231, needs a reason)" else "OVER"} |\n")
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
        // MM-P231: Count on the Live tab's Rec strip and on the Play page's loop key came in with the Live room (audit item
        // 5.14); reported until it has a reason or one home, and only between those two screens
        val knownSince231 = mapOf("COUNT" to setOf("Play", "Live"))
        for ((x, w) in repeated.toSortedMap()) {
            val ok = x in okLabels
            val known = !ok && knownSince231[x]?.containsAll(w) == true
            if (!ok && !known) problems.add("\"$x\" is on ${w.joinToString(", ")}")
            out.append("- $x: ${w.joinToString(", ")}${if (ok) " (reason in exceptions)" else if (known) " (NO REASON, known since MM-P231)" else " (NO REASON)"}\n")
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
        // MM-P205: under 560 dp What the FAQ is the Menu's first row, not a top bar key
        for (t in listOf("play", "stop", "rec", "undo", "menu")) at(t).assertExists()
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
        // What the FAQ: tap ?, then a control: it is explained, not pressed (MM-P205: under 560 dp it is the Menu's first row)
        rule.onNodeWithTag("menu").performClick(); settle(); rule.onNodeWithTag("menu-faq").performClick(); settle()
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
        // MM-P206: under 560 dp the count-in is a swipe up on the one Click key
        at("loop-click").performTouchInput { swipeUp(durationMillis = 150) }; settle()
        assertEquals("Count-in steps through off, 1, 2", (cWas + 1) % 3, state.countInBars)
        assertEquals("and the swipe left the click alone", !clickWas, state.live.click)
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
        // MM-DS10 (Dec 29): Right now is nine rows (plain label left, amber LCD value right) in the panel look, no outlined box;
        // joined back, the rows are the same nine "label: value" lines
        val rows = com.tideclock.messmachine.ui.rightNowRows(state)
        assertEquals(listOf("Buffer", "Output (Android's clock)", "Sound engine", "Dropouts", "Steady CPU", "Sound out through", "Fast audio path", "Screen", "Long blocks"), rows.map { it.first })
        val lines = com.tideclock.messmachine.ui.rightNowText(rows).split("\n")
        assertEquals(9, lines.size)
        assertTrue("the lines read as before: ${lines[0]}", lines[0].startsWith("Buffer: ${state.audio.bufferFrames} frames, ") && lines[1].startsWith("Output (Android's clock): "))
        if (com.tideclock.messmachine.ui.UiLook.panel) {
            assertEquals("nine labelled rows", 9, rule.onAllNodesWithTag("check-live-row").fetchSemanticsNodes().size)
            rule.onNodeWithText("Sound out through").assertExists()
            rule.onNodeWithText("Long blocks").assertExists()
        }
        // MM-P202: the sheet shows the chain line; MM-P201: what Rec goes by, the trim and the kept speaker tests
        rule.onNodeWithTag("check-chain").assertExists()
        assertTrue("MM-P201: the notes say what Rec goes by", state.noteDetails().contains("Rec goes by"))
        state.tapAlongMs = 70; settle()
        val sug = state.latency.suggestedTrim()
        assertNotNull("tap along offers a trim", sug)
        rule.onNodeWithTag("check-trim").performScrollTo().performClick(); settle()
        assertEquals("the sheet's key sets it", sug, state.latency.trimMs)
        assertEquals("and moves played hits earlier by it", sug!! * 1_000_000L, state.engine.touchLeadNanos)
        shot("p201-audio-check-trim")
        // the speaker test is kept for the route it ran on, and the pool lines takes up by it before anything else
        state.latency.speakerDone(41.0)
        assertEquals(41.0, state.latency.speakerMsFor(state.latency.route()), .5)
        val pd = state.latency.poolDelay(false)
        assertTrue("the pool goes by the saved speaker test: ${pd.how}", pd.measured && pd.ms == 41 && pd.how.startsWith("the speaker test"))
        // MM-P201: a counted take that rode the loop moves by Unplay's match minus the delay already in its start
        assertEquals(441 - 0, state.latency.countedShift(true, 1920, 48000, 44100, true, -(1764 + 441)))
        assertEquals("a counted take on its own count, no match: one measured delay", 1764, state.latency.countedShift(false, 1920, 48000, 44100, false, 0))
        assertEquals("riding the loop with no match: it already starts on the heard bar", 0, state.latency.countedShift(true, 1920, 48000, 44100, false, 0))
        val before = state.notes.notes.size
        rule.onNodeWithTag("check-save").performScrollTo().performClick()
        settle()
        assertEquals(Overlay.Notes, state.overlay)
        assertEquals(before + 1, state.notes.notes.size)
        assertTrue("MM-DS10: the note carries the same audio check text as before", state.notes.notes.any { it.text.contains("Audio check on build") })
        // MM-P201: Settings, Sound and speed: the Rec trim row steps and offers tap along
        state.latency.setTrim(0)
        state.overlay = Overlay.Settings; settle()
        rule.onNodeWithTag("set-rectrim").performScrollTo()
        rule.onNodeWithTag("rectrim-earlier").performClick(); settle()
        assertEquals(5, state.latency.trimMs)
        if (state.latency.suggestedTrim() != 5) {
            rule.onNodeWithTag("rectrim-along").performScrollTo().performClick(); settle()
            assertEquals("Use tap along sets the suggestion", state.latency.suggestedTrim(), state.latency.trimMs)
        }
        shot("p201-settings-rectrim")
        state.latency.setTrim(0); state.overlay = null; settle()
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
        rule.onNodeWithTag("menu").performClick(); settle(); rule.onNodeWithTag("menu-faq").performClick(); settle()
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
}
