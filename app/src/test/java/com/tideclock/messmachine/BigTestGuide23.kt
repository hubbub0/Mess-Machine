package com.tideclock.messmachine

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.click
import org.junit.Test

/**
 * The Dec 23 guide cards: MM-P215's one word, one job (a word on the audit's naming list, /home/claude/sweep/audit-ui.md
 * section 4d, may only mean one thing; the words Tyler kept with two jobs are on a short allow list with the reason), and
 * the help brought up to date with the app (Tyler: "there's tons and tons of stuff missing from the tutorial and guide").
 */
class BigTestGuide23 : BigTestBase() {

    /** A word and the one job it has: the tags of the controls allowed to show it. */
    private class Job(val word: String, val job: String, val tags: Regex)

    /** MM-P215: the 4d words that now have one job each. */
    private val oneJob = listOf(
        Job("Toss", "delete", Regex("dk-toss|bench-toss-.*|mess-toss-.*|hunt-toss")),
        Job("Throws", "the master throws", Regex("dock-throws|throws-.*|cthrows.*|mod-throw-.*|perform-.*|master-.*|fx.*|set-throwsvoice")),
        Job("Play", "play the music or a sound (the transport, a take, a chord)", Regex("play|cplay|.*-play|song-play-.*|play-what|chord-play|dtab-play|undotap-.*|learn-.*|faq-.*|start-.*")),
        Job("More", "the bar's overflow", Regex("dock-more")),
        Job("Seq", "the Seq tab", Regex("tab-Steps")),
        Job("Clean", "Unplay on a take", Regex("live-clean|doc-take-clean|live-next|doc-take")),
        Job("Padiano", "the keyboard for a pad", Regex("edit-tab-keys|piano-.*|pkeys-.*|pset-.*|pmode-.*|strip-padiano-.*|fold-padiano-.*|folded-padiano-.*|packtray-keys|menu-.*|swipe-.*|faq-.*")),
    )

    /** Words with no job left: what they named has one name now (Sounds, Seq, the Pads tab). */
    private val goneWords = listOf("Library", "Sequence", "Bail", "Pick a sound for")

    /** The 4d words Tyler kept with two jobs (P215 renamed only the words it lists), and why. */
    private val allowed = mapOf(
        "Perform" to "the Perform tab and the Perform Row are both the performance surface (P215 did not rename them)",
        "Sounds" to "one library name now; the Edit tray's Sound drawer is the pad's own sound",
        "Keys" to "Keys mode and the FannyPack's keys strip both play notes; Large keys is the button size",
        "Menu" to "the top bar's Menu and Classic's Menu key (P215 did not rename them)",
        "Edit" to "the Edit tray, the FX strip's Edit into it, and the Face's Edit mode all set up the thing they sit on",
        "Auto" to "automation lanes and the automatic tools (Auto chop, Auto sample, Auto trim) (P215 did not rename them)",
        "Level" to "the levels you earn and a sound's volume (P215 did not rename them)",
        "Hold" to "note Hold, XY Hold and the teeth hold all keep something sounding",
        "Count" to "the count-in and Hold's count (P215 did not rename them)",
        "FAQ" to "What the FAQ and the kids' FAQ guy are the same guide",
        "Steps" to "the Seq tab's first view and Step mode are both a loop's steps",
    )

    /** The words of the audit's section 4d, so the lists above cannot quietly drop one. */
    private val audit4d = setOf("Play", "Perform", "Throws", "Toss", "Seq", "Sequence", "Steps", "Sounds", "Library", "Keys", "Menu", "More",
        "Edit", "Auto", "Level", "Hold", "Count", "Clean", "Bail", "FAQ")

    /** Words, and the tag of the control they sit on, gathered page by page. */
    private val seen = LinkedHashMap<String, MutableSet<String>>()
    private val goneSeen = ArrayList<String>()

    private fun textOf(n: SemanticsNode): String =
        (n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "").trim().replace(Regex("\\s+"), " ")

    private fun tagOf(n: SemanticsNode): String? = generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }.firstOrNull()

    private fun hasWord(text: String, w: String) = Regex("(^|[^A-Za-z])" + Regex.escape(w) + "([^A-Za-z]|$)", RegexOption.IGNORE_CASE).containsMatchIn(text)

    private fun gather(where: String) {
        settle()
        for (n in rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            val text = textOf(n)
            if (text.isEmpty()) continue
            val tag = tagOf(n) ?: "(no tag)"
            // a key's name, not a sentence on a switch or a card ("more time for sound" is not the More key)
            if (text.split(' ').size > 3) continue
            for (j in oneJob) if (hasWord(text, j.word)) seen.getOrPut(j.word) { LinkedHashSet() }.add("$tag on $where: \"$text\"")
        }
        // gone words: on anything on screen, buttons or not (a sheet title, a chip, a message)
        for (n in rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any") { true }).fetchSemanticsNodes()) {
            val text = textOf(n)
            if (text.isEmpty()) continue
            for (w in goneWords) if (hasWord(text, w)) goneSeen.add("\"$w\" on $where (${tagOf(n)}): \"$text\"")
        }
    }

    /**
     * MM-P215 (Dec 23, Tyler approved the renames as proposed): one word, one job. Throws is the throws key (Toss only
     * deletes), the Play tab is Pads (Play is the transport), the library is Sounds everywhere, the Edit tray's drawers are
     * Padiano and Pad settings (More is the bar's overflow), the Seq page says Seq. Walks the pages and fails when a
     * word on the list shows on a control outside its one job, or a gone word shows anywhere.
     */
    @Test fun oneWordOneJob() {
        val listed = (oneJob.map { it.word } + goneWords + allowed.keys).toSet()
        assertTrue("every 4d word is on one of the lists: ${audit4d - listed}", (audit4d - listed).isEmpty())

        gather("Pads")
        // the dock's overflow and the perform row with its Throws key
        state.switchPerform(true); settle(); gather("Perform row")
        rule.runOnUiThread { state.showFx = true }; settle(); gather("Throws panel")
        rule.runOnUiThread { state.showFx = false; state.switchPerform(false) }; settle()
        strip(); gather("loop strip"); at("loop-open").performClick(); settle()
        // the Edit tray, every drawer
        for (d in listOf("sound", "fx", "keys", "mod", "more")) { padMenuOf(0, d); gather("Edit tray $d") }
        at("edit-tab-keys").assertExists()
        assertEquals("the Keys drawer is the Padiano", "PADIANO", textOfTag("edit-tab-keys").uppercase().replace(" ", ""))
        assertTrue("the More drawer is Pad settings", textOfTag("edit-tab-more").uppercase().replace(" ", "").contains("PADSETTINGS"))
        rule.runOnUiThread { state.tray = null }; settle()
        // the empty pad's picker is "Sounds for pad n"
        val empty = (16 until 32).first { state.project.kit[it].isEmpty() }
        rule.runOnUiThread { state.overlay = Overlay.Picker(empty) }; settle(); gather("Sounds picker")
        assertTrue("the picker says Sounds", rule.onAllNodes(androidx.compose.ui.test.hasText("Sounds for pad ${empty + 1}", substring = true, ignoreCase = true)).fetchSemanticsNodes().isNotEmpty())
        rule.runOnUiThread { state.overlay = null }; settle()
        for (t in listOf("Steps", "Roll", "Sounds", "Synth", "Perform", "Live")) { tab(t); gather(t) }
        tab("Steps")
        assertTrue("the Seq page says Seq", rule.onAllNodes(androidx.compose.ui.test.hasText("SEQ", ignoreCase = true)).fetchSemanticsNodes().isNotEmpty())
        tab("Live")
        for (v in listOf("pool", "pedals", "vox")) { rule.runOnUiThread { state.liveRoom.openView(v) }; gather("Live $v") }
        tab("Pads")
        state.overlay = Overlay.Doctor(state.project.kit[0]); settle()
        for (d in listOf("play", "chop", "shape")) { at("dtab-$d").performClick(); gather("Sample $d") }
        for (o in listOf(Overlay.Settings, Overlay.Files, Overlay.Learn)) { rule.runOnUiThread { state.overlay = o }; gather("$o") }
        rule.runOnUiThread { state.overlay = null }; settle()
        // the Face's picker: Sounds, not Library
        rule.runOnUiThread { state.face.show(true) }; settle()
        rule.runOnUiThread { state.face.picking = "cheek-r" }; settle(); gather("Face picker")
        assertEquals("the Face picker's key says Sounds", "SOUNDS", textOfTag("face-pick-lib").uppercase().trim())
        rule.runOnUiThread { state.face.picking = null; state.face.show(false) }; settle()
        // the bottom tabs: the Pads tab is Pads, Play is the transport
        assertTrue("the Pads tab says Pads (${textOfTag("tab-Pads")})", hasWord(textOfTag("tab-Pads"), "Pads") && !hasWord(textOfTag("tab-Pads"), "Play"))

        val bad = ArrayList<String>()
        for (j in oneJob) for (s in seen[j.word].orEmpty()) if (!j.tags.matches(s.substringBefore(" on "))) bad.add("${j.word} (${j.job}) also on ${s}")
        println("ONE WORD ONE JOB: ${seen.mapValues { it.value.size }}")
        assertTrue("words with a second job:\n" + bad.joinToString("\n"), bad.isEmpty())
        assertTrue("gone words still on screen:\n" + goneSeen.joinToString("\n"), goneSeen.isEmpty())
    }
    /**
     * The help is complete (Tyler, Dec 23: "I'd like to get that completely up to date"): every control you can tap on
     * the pages the older FAQ sweep (BigTest3Menus.faqSpeedGuideAndMoves) does not open has a line in Faq.kt: the Edit
     * tray's drawers, the perform row and its Throws, the Perform tab, the Live tab with its live panel, the Face and its
     * picker, the Sample sheet, Settings, Messes, Learn and the open top menu.
     */
    @Test fun everyControlHasHelp() {
        val missing = LinkedHashSet<String>()
        fun sweep(where: String) {
            settle()
            for (n in rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
                val tag = tagOf(n) ?: continue
                if (Faq.lineFor(tag) == null) missing.add("$tag ($where)")
            }
        }
        for (d in listOf("sound", "fx", "keys", "mod", "more")) { padMenuOf(0, d); sweep("Edit tray $d") }
        rule.runOnUiThread { state.tray = null }; settle()
        state.switchPerform(true); settle(); sweep("perform row")
        rule.runOnUiThread { state.showFx = true }; settle(); sweep("Throws panel")
        rule.runOnUiThread { state.showFx = false; state.switchPerform(false) }; settle()
        tab("Perform"); sweep("Perform master")
        at("perform-switch").performClick(); settle(); sweep("Perform pad")
        tab("Live")
        for (v in listOf("pool", "pedals", "vox")) { rule.runOnUiThread { state.liveRoom.openView(v) }; sweep("Live $v") }
        rule.runOnUiThread { state.liveRoom.openView("pool"); state.liveRoom.liveFoldOpen = true }; sweep("Live panel")
        rule.runOnUiThread { state.liveRoom.liveFoldOpen = false; state.liveRoom.openView("pedals"); state.pedalOpen = "verb" }; sweep("pedal knobs")
        rule.runOnUiThread { state.pedalOpen = null; state.liveRoom.openView("vox"); state.voxOpen = "skull" }; sweep("organ knobs")
        rule.runOnUiThread { state.voxOpen = null }
        tab("Pads")
        rule.runOnUiThread { state.face.show(true) }; sweep("Face")
        rule.runOnUiThread { state.face.picking = "cheek-r" }; sweep("Face picker")
        rule.runOnUiThread { state.face.picking = null; state.face.show(false) }; settle()
        state.overlay = Overlay.Doctor(state.project.kit[0]); settle()
        for (d in listOf("play", "chop", "shape")) { at("dtab-$d").performClick(); sweep("Sample $d") }
        for (o in listOf(Overlay.Settings, Overlay.Files, Overlay.Learn, Overlay.Tempo, Overlay.Notes, Overlay.AudioCheck)) { rule.runOnUiThread { state.overlay = o }; sweep("$o") }
        rule.runOnUiThread { state.overlay = null }; settle()
        // the hold trays (MM-P210): a loop's, a song bar's, and a step's sheet
        tab("Steps")
        rule.runOnUiThread { state.openStepSheet(state.project.kit[0], 0) }; sweep("step sheet")
        rule.runOnUiThread { state.stepSheet = null }; settle()
        strip(); rule.runOnUiThread { state.slotMenu = 0 }; sweep("loop's hold tray")
        rule.runOnUiThread { state.slotMenu = -1 }; settle()
        rule.runOnUiThread { state.openSong() }; settle()
        rule.runOnUiThread { state.barMenu = 0 }; sweep("song bar's hold tray")
        rule.runOnUiThread { state.barMenu = -1; state.songOpen = false; state.loopStripOpen = false }; settle()
        tab("Pads")
        rule.onNodeWithTag("menu").performClick(); sweep("top menu")
        println("GUIDE FAQ MISSING: $missing")
        assertTrue("controls with no FAQ line: $missing", missing.isEmpty())
    }
    /** The speed guide (rewritten Dec 23): on the Pads page of the New layout, every stop's ring finds its control. */
    @Test fun speedGuideFindsEveryStop() {
        assertEquals("new", state.layout)
        tab("Pads")
        rule.runOnUiThread { state.startSpeedGuide() }; settle()
        val lost = ArrayList<String>()
        for ((i, stop) in com.tideclock.messmachine.ui.SPEED_STOPS.withIndex()) {
            rule.runOnUiThread { state.speedStop = i }; settle()
            val r = com.tideclock.messmachine.ui.TutHi.rects[stop.first]
            if (r == null || r.width < 2f || r.height < 2f) lost.add(stop.first)
            if (i == 0) shot("guide23-speed-0")
        }
        rule.onNodeWithTag("speed-done").performClick(); settle()
        assertTrue("speed guide stops with nothing to ring: $lost", lost.isEmpty())
        // no stop names a key that is gone
        for ((_, t) in com.tideclock.messmachine.ui.SPEED_STOPS) for (w in listOf("Bail", "Toss", "Library", "What the FAQ", "flick")) assertTrue("speed guide names $w: $t", !hasWord(t, w))
    }

    private fun lessonStep() = run { state.tutTick(); settle(); state.tutTick(); state.tutStep }

    /** The new Face lesson, done by touch: Face key, drums, teeth, an eye, back to the pads. */
    @Test fun faceLessonByTouch() {
        rule.runOnUiThread { state.startTutorial(Tutorials.byId("face")!!) }; settle()
        at("face-key").performClick(); settle()
        assertEquals("the Face key moves it on", 1, lessonStep())
        for (z in listOf("cheek-r", "cheek-l", "nose")) { faceTap(z); loudest(2048) }
        assertEquals("three drums move it on", 2, lessonStep())
        for (k in 0 until 3) { faceTap("teeth-up"); loudest(2048) }
        assertEquals("the teeth move it on", 3, lessonStep())
        faceTap("eye-l"); loudest(2048)
        assertEquals("an eye moves it on", 4, lessonStep())
        shot("guide23-face-lesson")
        at("face-pads").performClick(); settle(); state.tutTick(); settle()
        assertTrue("the lesson is done", state.tut == null && "face" in state.tutsDone)
    }

    /** The new Undo lesson by touch: steps, Undo, a swipe up for Redo. */
    @Test fun undoLessonByTouch() {
        rule.runOnUiThread { state.startTutorial(Tutorials.byId("undo")!!) }; settle()
        tab("Steps")
        at("steps-0").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .1f, centerY)) }; settle()
        rule.onNodeWithTag("steps-0").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .4f, centerY)) }; settle()
        assertEquals("two steps move it on", 1, lessonStep())
        rule.onNodeWithTag("undo").performClick(); settle()
        assertEquals("Undo moves it on", 2, lessonStep())
        rule.onNodeWithTag("undo").performTouchInput { swipeUp(durationMillis = 120) }; settle(); state.tutTick(); settle()
        assertTrue("a swipe up (Redo) ends it", state.tut == null && "undo" in state.tutsDone)
    }

    /** The new loop key lesson by touch: a step, then swipes right (clone into B), down (back to A), left (double). */
    @Test fun loopKeyLessonByTouch() {
        rule.runOnUiThread { state.startTutorial(Tutorials.byId("loopkey")!!) }; settle()
        tab("Steps")
        at("steps-0").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .1f, centerY)) }; settle()
        assertEquals(1, lessonStep())
        rule.onNodeWithTag("loop-open").performTouchInput { swipeRight(durationMillis = 120) }; settle()
        assertEquals("the clone into B moves it on (loop ${state.project.cur})", 2, lessonStep())
        rule.onNodeWithTag("loop-open").performTouchInput { swipeDown(durationMillis = 120) }; settle()
        assertEquals("back to A moves it on", 3, lessonStep())
        rule.onNodeWithTag("loop-open").performTouchInput { swipeLeft(durationMillis = 120) }; settle(); state.tutTick(); settle()
        assertTrue("the double ends it", state.tut == null && "loopkey" in state.tutsDone)
    }

    /** The new Capture lesson: Play, hits with Rec off, a swipe left on Rec, Stop. */
    @Test fun captureLessonByTouch() {
        rule.runOnUiThread { state.startTutorial(Tutorials.byId("capture")!!) }; settle()
        rule.onNodeWithTag("play").performClick(); settle()
        assertEquals(1, lessonStep())
        val buf = FloatArray(256 * 2)
        val spb = (state.rate * 60.0 / state.project.bpm / 4).toLong()
        repeat(6) { h ->
            var at = 0L
            while (at < spb * 3) { state.engine.render(buf, 256); at += 256 }
            state.padDown(h % 3); state.engine.render(buf, 256); state.padUp(h % 3)
        }
        state.engine.render(buf, 256); state.tick(System.nanoTime()); settle()
        assertEquals("hits with Rec off move it on", 2, lessonStep())
        assertFalse("and wrote nothing yet", state.project.pat().used())
        rule.onNodeWithTag("rec").performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width - 4f, centerY), androidx.compose.ui.geometry.Offset(width - 204f, centerY), 120) }
        state.engine.render(buf, 256); state.tick(System.nanoTime()); settle()
        assertEquals("Capture moves it on", 3, lessonStep())
        rule.onNodeWithTag("stop").performClick(); settle(); state.tutTick(); settle()
        assertTrue("Stop ends it", state.tut == null && "capture" in state.tutsDone)
    }

    /** The new Pedals lesson: Live, Pedals, stomp Drive, its screw, close and stomp it off (the board is left as it was). */
    @Test fun pedalsLessonByTouch() {
        val before = state.pedalOn.toList()
        rule.runOnUiThread { if ("drive" in state.pedalOn) state.stomp("drive") }; settle()
        // the Live tab opens on the part last shown: start from the Pool so the slider step has something to do
        rule.runOnUiThread { state.liveRoom.openView("pool") }; settle()
        rule.runOnUiThread { state.startTutorial(Tutorials.byId("pedals")!!) }; settle()
        rule.onNodeWithTag("tab-Live").performClick(); settle()
        assertEquals(1, lessonStep())
        at("live-view-pedals").performClick(); settle()
        assertEquals("Pedals on the slider moves it on (${state.liveRoom.view})", 2, lessonStep())
        at("pedal-drive").performClick(); settle()
        assertEquals("stomping Drive moves it on", 3, lessonStep())
        at("pedal-set-drive").performClick(); settle()
        assertEquals("its screw moves it on", 4, lessonStep())
        shot("guide23-pedals-lesson")
        at("pedal-knobs-close").performClick(); settle()
        at("pedal-drive").performClick(); settle(); state.tutTick(); settle()
        assertTrue("closing and stomping off ends it", state.tut == null && "pedals" in state.tutsDone)
        assertEquals("the board is as it was", before.filter { it != "drive" }, state.pedalOn.filter { it != "drive" })
    }
}
