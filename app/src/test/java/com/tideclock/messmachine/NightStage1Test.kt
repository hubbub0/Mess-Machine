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
import androidx.compose.ui.test.swipeDown
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Theory
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * Night run, Dec 7, stage 1: skins and button looks cut, the return-to-play key, notes from the ladybug (MM-P18), the
 * Padiano's drawn Synth and gear keys (MM-P28), bank mute on every bank row (MM-P30), Re-pitch's one line (MM-P29),
 * chords that follow the scale (MM-P34), help text for the New layout (MM-P4), Repeat out of the perform row (MM-P5),
 * the 16-pad starter bank (MM-P2) and the Mixer's faders. Run on the Fold's cover size, Specimen skin.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class NightStage1Test {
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

    private fun at(tag: String) = run {
        if (tag in state.dockOverflow && !state.dockMoreOpen) { rule.onNodeWithTag("dock-more").performClick(); settle() }
        rule.onNodeWithTag(tag)
    }.also { try { it.performScrollTo() } catch (_: AssertionError) {}; rule.mainClock.advanceTimeBy(600); settle() }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** Hold a finger on a control past the half second a hold needs. */
    private fun hold(tag: String) {
        at(tag).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700); settle()
        rule.onNodeWithTag(tag).performTouchInput { up() }; settle()
    }

    private fun loudest(frames: Int = 8192): Float {
        val buf = FloatArray(512 * 2)
        var pk = 0f
        repeat(frames / 512) { state.engine.render(buf, 512); for (v in buf) pk = maxOf(pk, abs(v)) }
        return pk
    }

    @Test fun nightStage1Flow() {
        // ---- skins and looks: Specimen is the default, Panel and Classic are the looks
        assertEquals("specimen", state.skin)
        assertEquals("panel", state.look)
        assertEquals("panel", keptLook("dark")); assertEquals("panel", keptLook("light")); assertEquals("classic", keptLook("classic"))
        shot("night1-01-specimen-play")

        // ---- MM-P18: NOTE is off the bar, Play is the first tab, the ladybug on Menu opens a quick note
        // MM-P207 (Dec 23): the return-to-play key went into the Play tab
        val tabsLeft = listOf("tab-Pads", "tab-Synth", "tab-Steps", "tab-Perform", "tab-Sounds").map { rule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot.left }
        assertEquals("Play first, then Synth, Seq, Perform, Sounds", tabsLeft.sorted(), tabsLeft)
        assertTrue("no separate Bail key", rule.onAllNodesWithTag(listOf("home", "play").joinToString("-")).fetchSemanticsNodes().isEmpty())
        val bug = rule.onNodeWithTag("notes").fetchSemanticsNode().boundsInRoot
        val menu = rule.onNodeWithTag("menu").fetchSemanticsNode().boundsInRoot
        // MM-P74 F2 (Dec 13): the top-left corner of the cap, clear of the MENU plate under it (it covered the M before)
        // MM-P229 (Dec 23): its touch box is 44 dp, reaching up into the rail above the key
        val dp = rule.density.density
        assertTrue("the ladybug sits at the Menu key's top left, off its label ($bug in $menu)", bug.left <= menu.left + menu.width / 2 && bug.top >= menu.top - 13f * dp && bug.bottom <= menu.top + menu.height / 2)
        assertTrue("its touch box is at least 44 dp (${bug.width / dp} x ${bug.height / dp})", bug.width / dp >= 43.5f && bug.height / dp >= 43.5f)
        assertFalse("and never over the key's middle, where a tap opens the menu ($bug, $menu)", bug.contains(menu.center))
        // a tap on Menu still opens the menu
        rule.onNodeWithTag("menu").performClick(); settle()
        assertTrue("Menu opens its list", has("notes-open"))
        rule.onNodeWithTag("settings").performClick(); settle()
        assertEquals(Overlay.Settings, state.overlay)
        state.overlay = null; settle()
        state.fakeVoice = "the ladybug works"
        val before = state.notes.notes.size
        rule.onNodeWithTag("notes").performClick(); settle()
        assertNotNull("the ladybug listens, as the NOTE key did", state.quickText)
        shot("night1-02-ladybug-listening")
        rule.onNodeWithTag("notes").performClick(); settle()
        assertNull(state.quickText)
        assertEquals(before + 1, state.notes.notes.size)
        // a swipe down on Menu starts one too
        state.fakeVoice = "from the swipe"
        rule.onNodeWithTag("menu").performTouchInput { swipeDown(startY = top + 2f, endY = top + 200f, durationMillis = 120) }; settle()
        assertNotNull("a swipe down on Menu opens a note", state.quickText)
        state.quickDrop(); settle()

        // ---- the return-to-play key: everything open closes, the Padiano, playing, Rec and the Play view stay
        state.toggleKeyboard(0); settle()
        state.togglePlay(); state.setLive { rec = true }
        state.loopStripOpen = true
        state.switchPerform(true)
        state.switchKeysBar(true)
        state.movesOpen = true
        state.showFx = true
        state.tray = "hold"
        state.switchMidiMap(true)
        state.openStepStrip(1)
        settle()
        shot("night1-03-everything-open")
        // with all of that open the tabs are still on screen (they used to be pushed off the bottom); MM-P207: the Play
        // tab does what Bail did
        val bar = rule.onNodeWithTag("tab-Pads").fetchSemanticsNode().boundsInRoot
        val root = rule.onNodeWithTag("topbar").fetchSemanticsNode().boundsInRoot
        assertTrue("Bail is on screen with everything open ($bar)", bar.height > 20f && bar.bottom <= rule.activity.window.decorView.height + 1f && bar.top > root.bottom)
        at("tab-Pads").performClick(); settle()
        assertFalse("loop strip", state.loopStripOpen); assertFalse("perform row", state.performOpen); assertFalse("key panel", state.keysBarOpen); assertFalse("Moves", state.movesOpen)
        assertFalse("throws", state.showFx); assertNull("tray", state.tray); assertFalse("MIDI map", state.midiMapOn); assertEquals("step strip", -1, state.stepStrip)
        assertEquals(Tab.Pads, state.tab)
        assertTrue("the Padiano stays (it is part of the play surface)", 0 in state.keyboards)
        assertTrue("playing goes on", state.playing)
        assertTrue("Rec stays", state.live.rec)
        shot("night1-04-back-to-play")
        state.togglePlay(); state.setLive { rec = false }; settle()
        // from another page, with a full sheet open (it closes sheets too)
        state.tab = Tab.Sounds; state.overlay = Overlay.Settings; settle()
        rule.runOnUiThread { state.homeToPlay() }; settle()
        assertNull(state.overlay); assertEquals(Tab.Pads, state.tab)
        // My Desk stays the Play view when it was the one showing
        state.pickPlayLayout(true); state.tab = Tab.Steps; settle()
        at("tab-Pads").performClick(); settle()
        assertEquals("whichever Play view was showing", Tab.Console, state.tab)
        state.pickPlayLayout(false); settle()
        // a running lesson keeps going
        rule.runOnUiThread { state.startTutorial(Tutorials.all.first()) }; settle()
        val lesson = state.tut
        rule.runOnUiThread { state.homeToPlay() }; settle()
        assertEquals("the lesson keeps going", lesson, state.tut)
        rule.runOnUiThread { state.endTutorial(false) }; settle()
        // locked, it does nothing
        state.tab = Tab.Steps; settle()
        rule.runOnUiThread { state.lock() }; settle()
        rule.runOnUiThread { state.homeToPlay() }; settle()
        assertEquals("locked: nothing moves", Tab.Steps, state.tab)
        rule.runOnUiThread { state.unlock() }; settle()
        state.tab = Tab.Pads; settle()

        // ---- MM-P28: the Padiano's Synth and settings keys are drawn icons, the size of the Oct keys beside them
        if (0 !in state.keyboards) { state.toggleKeyboard(0); settle() }
        val set = rule.onNodeWithTag("piano-set-0").fetchSemanticsNode().boundsInRoot
        // the Oct pair became the octopus (stage 3); the gear now matches the XY key next to it
        val oct = rule.onNodeWithTag("piano-xy-0").fetchSemanticsNode().boundsInRoot
        assertTrue("the gear key is as tall as XY (${set.height} and ${oct.height})", abs(set.height - oct.height) < 6f)
        at("piano-set-0").performClick(); settle()
        assertTrue("the gear still opens the Padiano's settings", has("pset-squares"))
        at("piano-set-0").performClick(); settle()
        shot("night1-05-padiano-icons")
        state.toggleKeyboard(0); settle()

        // ---- MM-P30: hold a bank number on Steps, Roll and the Mixer to mute the bank
        rule.onNodeWithTag("tab-Steps").performClick(); settle()
        hold("steps-bank-0")
        assertTrue("Steps: holding bank 1 mutes it", state.bankMuted(0))
        shot("night1-06-steps-bank-muted")
        hold("steps-bank-0")
        assertFalse("and again brings it back", state.bankMuted(0))
        at("seq-roll").performClick(); settle()
        hold("roll-bank-0")
        assertTrue("Roll: holding bank 1 mutes it", state.bankMuted(0))
        hold("roll-bank-0")
        assertFalse(state.bankMuted(0))
        rule.runOnUiThread { state.switchMixerView() }; settle()
        hold("mixer-bank-0")
        assertTrue("Mixer: holding bank 1 mutes it", state.bankMuted(0))
        shot("night1-07-mixer-bank-muted")
        hold("mixer-bank-0")
        assertFalse(state.bankMuted(0))

        // ---- the Mixer's faders change the pad's level, and what it plays (an old note: "the mixer isn't doing anything")
        val k0 = state.project.kit[0]
        state.engine.render(FloatArray(1024), 512)
        state.engine.down(900, 0, intArrayOf(0), false); val loud0 = loudest(4096); state.engine.up(900); loudest(44100)
        val v0 = state.project.edit(k0).vol
        rule.onNodeWithTag("mixer-0").performTouchInput { down(Offset(center.x, height * .92f)); up() }; settle()
        val v1 = state.project.edit(k0).vol
        assertTrue("moving pad 1's fader down lowers its level ($v0 to $v1)", v1 < v0 - .1)
        state.engine.down(901, 0, intArrayOf(0), false); val loud1 = loudest(4096); state.engine.up(901); loudest(44100)
        assertTrue("and pad 1 plays quieter ($loud0 to $loud1)", loud1 < loud0 * .8f)
        rule.onNodeWithTag("mixer-0").performTouchInput { down(Offset(center.x, height * .1f)); up() }; settle()
        assertTrue("moving it up raises it again", state.project.edit(k0).vol > v1 + .1)
        shot("night1-08-mixer-fader")
        rule.runOnUiThread { state.switchMixerView() }; settle()

        // ---- MM-P29: Re-pitch shows one line, the note it heard and sure or not sure; a note from the sheet carries it
        val pluck = "samples/bw-porch-pluck.wav"
        rule.runOnUiThread { state.putOnPad(9, pluck) }; settle()
        waitFor("the pluck to load") { state.lib.loaded(pluck) }
        state.overlay = Overlay.Doctor(pluck); settle()
        at("dtab-play").performClick(); settle()
        at("repitch").performClick()
        waitFor("Re-pitch to listen") { state.busy == null && state.repitchLine(pluck) != null }
        val line = state.repitchLine(pluck)!!
        assertTrue("one line, \"Heard <note>, sure\" or \"not sure\": $line", Regex("^Heard .+, (sure|not sure)$").matches(line))
        if (line.endsWith("not sure")) assertTrue("not sure leaves the sound alone", state.project.edit(pluck).apKind.isEmpty())
        else assertTrue("sure moves it", state.project.edit(pluck).apKind.isNotEmpty())
        at("repitch-heard").assertExists()
        shot("night1-09-repitch-line")
        state.fakeVoice = "this pluck sounds off"
        at("sample-note").performClick(); settle()
        assertNotNull(state.quickText)
        state.quickStop(); settle()
        val n = state.notes.notes.first()
        assertTrue("the note carries the sound's name and the line: ${n.ctx}", n.ctx.contains("**Sample:**") && n.ctx.contains(state.lib.titleOf(pluck)) && n.ctx.contains(line))
        state.overlay = null; settle()

        // ---- MM-P5: the perform row (New) and the side row (Side) leave out Repeat; Classic keeps it
        state.pickLayout("new"); state.switchPerform(true); settle()
        assertFalse("no Repeat in the perform row", has("dock-repeat"))
        at("perform-edit").performClick(); settle()
        assertFalse("and none in its picker", has("perform-pick-repeat"))
        assertTrue("the picker is open", has("perform-pick-lock"))
        state.switchPerform(false)
        assertTrue("Repeat is still saved for Classic", "repeat" in state.dockItems)
        state.pickLayout("side"); state.switchDockOpen(true); settle()
        assertFalse("no Repeat on the side row", has("dock-repeat"))
        state.pickLayout("classic"); settle()
        assertTrue("Classic keeps RPT on its dock", has("dock-repeat"))
        state.switchDockOpen(false); state.pickLayout("new"); settle()

        // ---- MM-P2: a new mess fills pads 9 to 16
        rule.runOnUiThread { state.newMess() }; settle()
        for (i in 0 until 16) assertTrue("pad ${i + 1} has a sound", state.project.kit[i].isNotEmpty())
        // MM-P130: a "synth:<kind>/<preset>" entry lands as one of the mess's own synths, playing that preset
        for (i in Project.STARTER_BANK.indices) {
            val want = Project.STARTER_BANK[i]; val got = state.project.kit[8 + i]
            if (Project.starterSynth(want) != null) assertEquals("pad ${9 + i} is the starter synth $want", want.substringAfter('/'), state.project.synth(got)?.name)
            else assertEquals("pad ${9 + i} is the starter bank's sound", want, got)
        }
        waitFor("the new pads to load") { (8 until 16).all { state.lib.loaded(state.project.kit[it]) } }
        shot("night1-10-sixteen-pads")
    }

    /**
     * MM-P34 (Dec 7, Tyler: "chords aren't always changing. I've multiple times changed between different scales and
     * different types of chords, and it'll just show the same ones in the piano"). Every scale with every chord type and
     * every chord set: what the Padiano draws (its slot names), what the key readout says, and the notes a key plays.
     */
    @Test fun chordsFollowEveryScaleAndChordType() {
        val pad = 7
        state.toggleKeyboard(pad); settle()
        val modes = listOf("triad", "seventh", "sus") + Theory.CHORDSETS.keys.map { "set:$it" }
        val scales = Theory.SCALES.keys.toList()
        val problems = ArrayList<String>()
        for (mode in modes) for (scale in scales) {
            rule.runOnUiThread { state.pickChordMode(mode); state.pianoDown(pad, 0); state.pianoUp(pad, 0) }; settle()
            val readBefore = state.lastChord
            rule.runOnUiThread { state.setScale(scale) }; settle()
            val P = state.project
            // 1. the key readout never keeps showing the chord from before the change
            if (state.lastChord.isNotEmpty() && state.lastChord == readBefore && P.scale != "Chromatic") problems.add("$mode in $scale: the readout still says \"$readBefore\"")
            // 2. every chord the Padiano shows and plays is in the scale now on (a set kept on would play the same fixed chords)
            if (P.scale != "Chromatic") {
                val m = state.chordMode
                val names = state.padianoChordNames()
                for (j in names.indices) {
                    val notes = Theory.chordOf(0, j, m, P.scale, P.root)
                    if (notes.any { !Theory.inScale(it, P.scale, P.root) })
                        problems.add("$mode in $scale: slot ${j + 1} (${names[j]}) has notes outside ${P.scale} (now ${m})")
                }
            }
        }
        // 3. what the Padiano draws changes with the scale: Plain Major in C major, then the scale moves to minor
        rule.runOnUiThread { state.setScale("Major"); state.pickChordMode("set:Plain Major") }; settle()
        val inMajor = state.padianoChordNames()
        shot("night1-p34-plain-major")
        rule.runOnUiThread { state.setScale("Minor") }; settle()
        val inMinor = state.padianoChordNames()
        shot("night1-p34-after-minor")
        if (inMajor == inMinor) problems.add("moving C major to C minor left the Padiano's chords as they were: $inMinor")
        // 4. triads and 7ths change with the scale where the scale's notes change (E in C major, Eb in C minor; 1-4-5 is
        // C F G in both, so it is left out here)
        for (mode in listOf("triad", "seventh")) {
            rule.runOnUiThread { state.pickChordMode(mode); state.setScale("Major") }; settle()
            val a = state.chordFor(0).toList()
            rule.runOnUiThread { state.setScale("Minor") }; settle()
            val b = state.chordFor(0).toList()
            if (a == b) problems.add("$mode: C plays $a in both C major and C minor")
        }
        // 5. a chord type change shows straight away: the readout drops the last chord when the type changes
        rule.runOnUiThread { state.pickChordMode("triad"); state.pianoDown(pad, 0); state.pianoUp(pad, 0) }; settle()
        val tri = state.lastChord
        rule.runOnUiThread { state.pickChordMode("seventh") }; settle()
        if (state.lastChord == tri && tri.isNotEmpty()) problems.add("after Triads to 7ths the readout still says \"$tri\"")
        rule.runOnUiThread { state.setRoot(2) }; settle()
        if (state.lastChord.isNotEmpty()) problems.add("after the root moved the readout still says \"${state.lastChord}\"")
        state.switchKeysBar(true); settle()
        shot("night1-p34-key-panel")
        assertTrue("MM-P34 (" + problems.size + "):\n" + problems.take(25).joinToString("\n"), problems.isEmpty())
    }

    /** MM-P4: help text in the New layout names only keys its bar has (Edit and Pack left that bar on Nov 29). */
    @Test fun newLayoutTextNamesOnlyItsKeys() {
        assertEquals("new", state.layout)
        // keys that are not on the New layout's bar, and how a line would send you to them
        val gone = mapOf("Edit" to "open-padmenu", "Pack" to "pack-toggle", "FX" to "fx-toggle")
        for (tag in gone.values) assertFalse("$tag is not on the New bar", has(tag))
        fun asks(text: String, word: String) = Regex("\\b(tap|press|hit|use) $word\\b|\\b$word, then\\b|\\b$word and then\\b|\\b$word twice\\b|\\b$word, on the bar\\b|\\b$word on the bar\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        // lines about Classic-only keys may name them
        val classicOnly = setOf("open-padmenu", "menu-layer", "pack-toggle", "fx-toggle", "dock-*", "dock-open")
        val bad = ArrayList<String>()
        for (l in Faq.lines) if (l.pattern !in classicOnly) for (w in gone.keys) if (asks(l.text, w)) bad.add("FAQ ${l.pattern}: ${l.text}")
        for (s in com.tideclock.messmachine.ui.START_LINES) for (w in gone.keys) if (asks(s, w)) bad.add("start card: $s")
        for ((tag, s) in com.tideclock.messmachine.ui.SPEED_STOPS) if (tag !in classicOnly) for (w in gone.keys) if (asks(s, w)) bad.add("speed guide $tag: $s")
        for (t in Tutorials.all) for (st in t.steps) for (w in gone.keys) if (asks(st.text, w)) bad.add("lesson ${t.id}: ${st.text}")
        assertTrue("New-layout text that names a key its bar does not have:\n" + bad.joinToString("\n"), bad.isEmpty())
    }
}
