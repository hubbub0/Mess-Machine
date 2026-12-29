package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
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
 * The usability audit (2026-11-14, Tyler: "a full bug test and usability test as well as design test"). It walks
 * every page, sheet and menu at four screen widths (very narrow, a Fold's cover screen, the usual phone, a Fold opened) and measures
 * what a finger and an eye run into:
 *
 *  - buttons too small to hit (outside the playing surfaces, which are sized on purpose)
 *  - text that is cut off, and text under 10 sp
 *  - controls that run off the right edge
 *
 * The table goes to build/screens/usability-<width>.md with a picture of every page (audit-<width>-<page>.png),
 * published with the test screens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class AuditTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState

    /**
     * Smaller than this in either direction and a thumb misses it. MM-P229 (Dec 23): 44 dp (it was 32, so every key from
     * 32 to 44 passed unseen). What was already under 44 on Dec 23 is listed in design/small-targets.txt; a new one fails.
     */
    private val smallDp = 44f
    private val tinySp = 10f
    // MM-P251 (Dec 28): the caterpillar (the loops A to H) is one of the creature pickers, drawn like the pads on purpose
    private val surface = listOf("pad-", "steps-", "piano-keys-", "roll", "bar-", "slot-", "mess-pic-", "caterpillar")

    @Before fun setUp() {
        UiFlags.testing = true
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("mess", 0).edit().putInt("guideSeen", BuildConfig.VERSION_CODE).commit()
        state = AppState(ctx)
        rule.setContent { MessMachineApp(state, ticker = false) }
        settle()
        val end = System.currentTimeMillis() + 15000
        while (!state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) }) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for the starter kit to load")
            Thread.sleep(20); settle()
        }
    }

    private fun settle() {
        repeat(3) { ShadowLooper.idleMainLooper(); rule.waitForIdle() }
    }

    private fun step() { rule.mainClock.advanceTimeBy(700); settle() }

    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = screenBitmap()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * MM-P231 (Dec 23): the screen as a person sees it, popups included. A dropdown such as the top Menu opens in its own
     * window, which the activity's own picture leaves out (the audit's "Top menu" shot showed the menu shut), so every
     * window that belongs to this activity is drawn on top, where it sits on the screen.
     */
    private fun screenBitmap(): Bitmap {
        val decor = rule.activity.window.decorView.rootView
        val bmp = decor.drawToBitmap(Bitmap.Config.ARGB_8888)
        val views = try {
            val g = Class.forName("android.view.WindowManagerGlobal")
            val f = g.getDeclaredField("mViews").apply { isAccessible = true }
            (f.get(g.getMethod("getInstance").invoke(null)) as List<*>).filterIsInstance<View>()
        } catch (_: Throwable) { emptyList() }
        val base = IntArray(2).also { decor.getLocationOnScreen(it) }
        val canvas = Canvas(bmp)
        for (v in views) {
            if (v === decor || !v.isAttachedToWindow || v.width <= 0 || v.height <= 0) continue
            if ((v.layoutParams as? WindowManager.LayoutParams)?.token != decor.applicationWindowToken) continue
            val at = IntArray(2).also { v.getLocationOnScreen(it) }
            canvas.save(); canvas.translate((at[0] - base[0]).toFloat(), (at[1] - base[1]).toFloat()); v.draw(canvas); canvas.restore()
        }
        return bmp
    }

    private fun tagsOf(n: SemanticsNode): List<String> =
        generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }.toList()

    private fun labelOf(n: SemanticsNode): String =
        (n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
            ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") ?: "")
            .trim().replace(Regex("\\s+"), " ")

    /** finding -> the pages it showed on, in the order found. */
    private val found = LinkedHashMap<String, LinkedHashSet<String>>()
    private val pages = ArrayList<String>()
    private val controls = LinkedHashMap<String, Int>()

    /**
     * Measure what is on screen now. where: "page" (everything not on a sheet), "sheet", or a tag whose
     * children count (a menu, the MIDI map panel).
     */
    private fun audit(width: String, page: String, where: String = "page") {
        step()
        val d = rule.density.density
        val screenW = rule.activity.window.decorView.width.toFloat()
        fun inside(tags: List<String>) = when (where) {
            "page" -> "sheet" !in tags && "padmenu" !in tags && "topmenu" !in tags
            else -> where in tags
        }
        fun add(kind: String, what: String) { found.getOrPut("$kind | $what") { LinkedHashSet() }.add(page) }
        var n = 0
        for (node in rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            val tags = tagsOf(node)
            if (!inside(tags)) continue
            val b = node.boundsInRoot
            if (b.width <= 0f || b.height <= 0f) continue
            n++
            if (tags.any { t -> surface.any { t.startsWith(it) } }) continue
            val w = node.size.width / d
            val h = node.size.height / d
            val name = labelOf(node).ifEmpty { tags.firstOrNull() ?: "?" }.take(40)
            val own = node.config.getOrNull(SemanticsProperties.TestTag)
            // MM-P251 (Dec 28): a key of the top bar or the perform row is held to the bar floor below (Tyler, Nov 22: 38 wide
            // on a narrow screen rather than leave the bar, 44 tall), not counted again as a small button
            val barKey = own != null && (own in barKeys || own in topKeys || own.startsWith("tab-"))
            if ((w < smallDp || h < smallDp) && !(barKey && w >= 37.5f && h >= 43.5f)) { add("small button", "$name (${w.toInt()} x ${h.toInt()} dp)"); smallNames.add(name.trim()) }
            // Nov 22 sizing: the keys of a played bar are at least 44 real dp each way, at every view size
            // (the bottom bar's keys may go down to 38 wide on a narrow screen, Tyler's call; tall stays 44)
            val minW = if (own != null && own.startsWith("loop-")) 43.5f else 37.5f
            // MM-P206 (Dec 23): Click and Count are one whole key by the bank worm again (MM-P149's half keys are gone)
            val minH = 43.5f
            if (own != null && own in barKeys && (w < minW || h < minH)) barProblems.add("$page: $own is ${"%.1f".format(w)} x ${"%.1f".format(h)} real dp")
            val right = node.positionInRoot.x + node.size.width
            // MM-P251 (Dec 28): a chip in a row that scrolls sideways is reached by scrolling, not cut off
            val scrolls = generateSequence(node) { it.parent }.any { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }
            if (right > screenW + 2f && b.width > 0f && !scrolls) add("off the right edge", "$name (by ${((right - screenW) / d).toInt()} dp)")
        }
        controls[page] = n
        // Nov 22 sizing: a drum pad is at least 64 real dp, at every view size
        if (page == "Play pads") for (node in rule.onAllNodesWithTag("pad-0").fetchSemanticsNodes()) {
            val w = node.size.width / d; val h = node.size.height / d
            if (w < 63.5f || h < 63.5f) barProblems.add("$page: pad-0 is ${"%.1f".format(w)} x ${"%.1f".format(h)} real dp")
        }
        for (node in rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()) {
            val tags = tagsOf(node)
            if (!inside(tags)) continue
            val b = node.boundsInRoot
            if (b.width <= 0f || b.height <= 0f) continue
            val res = ArrayList<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(res)
            val r = res.firstOrNull() ?: continue
            val txt = r.layoutInput.text.text.trim().replace(Regex("\\s+"), " ").take(48)
            if (txt.isEmpty()) continue
            // cut off = the line ends in "…" or lines were dropped. (hasVisualOverflow is no use here: the app's
            // line height makes it true for nearly every label, which the first run of this audit showed.)
            val cut = (0 until r.lineCount).any { r.isLineEllipsized(it) } || r.multiParagraph.didExceedMaxLines
            if (cut) { add("cut off text", "\"$txt\""); cutNames.add(txt) }
            val fs = r.layoutInput.style.fontSize
            // MM-P251: words drawn on a playing surface (a pad's name, the step grid) may be smaller on purpose
            if (fs.isSp && fs.value < tinySp && tags.none { t -> surface.any { t.startsWith(it) } }) { add("tiny text", "\"$txt\" (${"%.1f".format(fs.value)} sp)"); tinyNames.add(txt) }
        }
        pages.add(page)
        shot("audit-$width-${page.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')}")
    }

    private fun go(tag: String) {
        // the bottom dock does not scroll: only scroll to what sits in a scrolling page
        try { rule.onNodeWithTag(tag).performScrollTo() } catch (_: AssertionError) {}
        step()
        rule.onNodeWithTag(tag).performClick()
        settle()
    }

    private fun walk(width: String, view: Float = 1f) {
        // the view size first (Tyler plays at 70 to 80 percent): sizes below are then real sizes on his screen
        if (view != 1f) { state.setViewSize(view); settle() }
        // the Play tab
        audit(width, "Play pads")
        go("keysbar-open"); audit(width, "Play keys bar open"); go("keysbar-open")
        state.toggleKeyboard(0); settle(); audit(width, "Play Padiano")
        go("piano-set-0"); audit(width, "Play Padiano settings"); go("piano-set-0")
        state.toggleKeyboard(0); settle()
        state.loopStripOpen = true; settle(); audit(width, "Play loops"); state.loopStripOpen = false; settle()
        state.showFx = true; settle(); audit(width, "Play FX"); state.showFx = false; settle()
        state.switchDockOpen(true); settle(); audit(width, "Play dock open"); state.switchDockOpen(false); settle()
        state.padMenu = 0; settle(); audit(width, "Pad menu", "padmenu"); state.padMenu = -1; step()
        // the overhaul: the perform row, the Edit tray's five drawers, the step sheet
        state.switchPerform(true); settle(); audit(width, "Play perform row"); state.switchPerform(false); settle()
        for (dr in listOf("sound", "fx", "keys", "mod", "more")) { state.pickEditTab(dr); state.openTray("edit:0"); settle(); audit(width, "Edit tray $dr", "tray") }
        state.tray = null; state.pickEditTab("sound"); settle()
        state.tab = Tab.Steps; settle(); state.openStepSheet(state.project.kit[0], 0); settle(); audit(width, "Step sheet", "stepsheet"); state.stepSheet = null; state.tab = Tab.Pads; settle()
        state.tab = Tab.Console; settle(); audit(width, "My Desk")
        // the other tabs
        for (t in listOf(Tab.Steps, Tab.Roll, Tab.Sounds)) { state.tab = t; settle(); audit(width, t.label) }
        // Nov 22: the loop strip carries the loops, their tools and the song
        state.loopStripOpen = true; state.songOpen = true; settle(); audit(width, "Loop strip with song"); state.songOpen = false; state.loopStripOpen = false; settle()
        state.tab = Tab.Synth; settle(); audit(width, "Synth none")
        // Dec 7 (MM-P2): a fresh install fills all 16 pads of bank 1, so free one for the scratch synth to land on
        if (state.emptyPadInBank() < 0) { state.clearPad(15); settle() }
        go("synth-new-empty")
        for (v in listOf("simple", "full")) { state.synthView = v; settle(); audit(width, "Synth $v") }
        state.synthView = "simple"
        go("keysbar-open"); audit(width, "Synth keys bar open"); go("keysbar-open")
        // the MIDI map over the Synth tab and the Play tab
        state.switchMidiMap(true); settle(); audit(width, "MIDI map on Synth"); audit(width, "MIDI map panel", "midimap")
        state.tab = Tab.Pads; settle(); audit(width, "MIDI map on Play")
        state.switchMidiMap(false); settle()
        // every sheet
        val sheets = listOf(
            "Messes" to Overlay.Files, "Settings" to Overlay.Settings, "Tempo" to Overlay.Tempo, "Notes" to Overlay.Notes,
            "Latency" to Overlay.AudioCheck, "Packs" to Overlay.Packs, "Learn" to Overlay.Learn, "Mouth" to Overlay.Mouth,
            "XY setup" to Overlay.Xy(0), "Sound picker" to Overlay.Picker(12),
        )
        for ((name, o) in sheets) { state.overlay = o; settle(); audit(width, "Sheet $name", "sheet"); state.overlay = null; settle() }
        state.overlay = Overlay.Doctor(state.project.kit[0]); settle()
        for (dt in listOf("play", "chop", "shape")) { go("dtab-$dt"); audit(width, "Sheet Sample $dt", "sheet") }
        state.overlay = null; settle()
        // MM-P231 (Dec 23): the Live room (the pool, its live panel, the Pedal Station with a take and with a pedal's knobs,
        // Vox with an organ's knobs) and the Perform tab, which the audit never visited
        rule.runOnUiThread { state.liveRoom.openView("pool") }; settle(); audit(width, "Live pool")
        rule.runOnUiThread { state.liveRoom.liveFoldOpen = true }; settle(); audit(width, "Live pool with the live panel")
        rule.runOnUiThread { state.liveRoom.liveFoldOpen = false; state.liveRoom.openView("pedals") }; settle(); audit(width, "Live pedals")
        val sr = 44100
        val tone = FloatArray(sr) { (0.2 * Math.sin(2 * Math.PI * 110 * it / sr) * Math.exp(-it / 20000.0)).toFloat() }
        rule.runOnUiThread { state.liveRoom.keep("pedals", com.tideclock.messmachine.engine.Sample("audit", tone, sr), "Clean: the app was quiet, so there was nothing to take out.") }
        settle(); audit(width, "Live pedals with a take")
        rule.runOnUiThread { state.pedalOpen = "verb" }; settle(); audit(width, "Live pedals knobs open")
        rule.runOnUiThread { state.pedalOpen = null; state.liveRoom.openView("vox") }; settle(); audit(width, "Live vox")
        rule.runOnUiThread { state.voxOpen = "skull" }; settle(); audit(width, "Live vox knobs open")
        rule.runOnUiThread { state.voxOpen = null; state.tab = Tab.Perform }; settle(); audit(width, "Perform")
        rule.runOnUiThread { state.tab = Tab.Pads }; settle()
        // the top menu, open (MM-P231: checked open, and its own window is in the picture)
        rule.onNodeWithTag("menu").performClick(); settle()
        rule.onNodeWithTag("topmenu").assertExists()
        audit(width, "Top menu", "topmenu")

        val out = StringBuilder("# Usability audit at $width\n\n")
        out.append("Buttons under ${smallDp.toInt()} dp in either direction (outside the playing surfaces), text that is cut off, text under ${tinySp.toInt()} sp, and controls that run off the right edge.\n\n")
        out.append("${pages.size} pages, ${found.size} findings.\n\n| Kind | What | Where |\n|---|---|---|\n")
        for ((k, where) in found.toSortedMap()) {
            val parts = k.split(" | ", limit = 2)
            val w = if (where.size > 6) "${where.size} pages, first on ${where.first()}" else where.joinToString(", ")
            out.append("| ${parts[0]} | ${parts.getOrElse(1) { "" }.replace("|", "/")} | $w |\n")
        }
        out.append("\n## Controls on screen, per page\n\n")
        for ((p, c) in controls) out.append("- $p: $c\n")
        File("build/screens").mkdirs()
        File("build/screens/usability-$width.md").writeText(out.toString())
        println(out)
        assertTrue("the audit walked the whole app (${pages.size} pages)", pages.size >= 35)
        File("build/screens/bar-sizes-$width.txt").writeText(barProblems.joinToString("\n").ifEmpty { "all bar keys at least 44 real dp, pads at least 64" })
        ratchets(width)
        // enforced at every width a phone in use has, 70 percent view included (that is how Tyler plays); 344 is reported
        if (width != "w344") assertTrue("Chords and Repeat stay on the bar at $width", "chords-toggle" !in state.dockOverflow && "repeat-toggle" !in state.dockOverflow)
        if (width != "w344") assertTrue("bar keys and pads under their floors at $width: $barProblems", barProblems.isEmpty())
        // the words a player steers by must never be cut off, at any width a phone in use has (344 is reported only:
        // narrower than any phone these builds have run on)
        if (mustFit) for (m in listOf("▶ PLAY", "● REC", "PADS", "KEYS", "MY DESK", "SAMPLE", "MENU", "○ HOLD", "○ CHORDS", "PLAY", "SYNTH", "STEPS", "ROLL", "SONG", "SOUNDS", "TRIM", "SHAPE", "TOOLS", "BY TYPE", "BY JAR", "★ STARRED", "PACKS", "EDIT", "SOUND", "FX", "MOD", "MORE", "LOUD", "QUIET", "NORMAL")) {
            val where = found["cut off text | \"$m\""]
            assertTrue("\"$m\" is cut off at $width on ${where?.joinToString(", ")}", where == null)
        }
    }

    private var mustFit = true
    /** MM-P229, MM-P216: what this walk found under 44 dp, and every cut word, by name (for the ratchet files). */
    private val smallNames = java.util.TreeSet<String>()
    private val cutNames = java.util.TreeSet<String>()
    private val tinyNames = java.util.TreeSet<String>()

    /** A design/ list: "<width> | <name> | <reason>" lines; "*" as the width means every width. */
    private fun allowed(file: String, width: String): Set<String>? {
        val f = listOf(File("design/$file"), File("../design/$file")).firstOrNull { it.exists() } ?: return null
        return f.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.split("|").map { p -> p.trim() } }
            .filter { it.size >= 2 && (it[0] == width || it[0] == "*") }.map { it[1] }.toSet()
    }

    /**
     * MM-P229 (Dec 23): the 44 dp line with a ratchet. design/small-targets.txt lists every control that was under 44 dp
     * at this width on Dec 23; a control not on it fails. A width with no lines there yet is reported only (its list goes
     * to build/screens/small-targets-<width>.txt to copy in). MM-P216 (Dec 23): any word cut off with "..." fails at every
     * width, unless design/cut-words.txt lists it with a reason.
     */
    private fun ratchets(width: String) {
        File("build/screens/small-targets-$width.txt").writeText(smallNames.joinToString("\n") { "$width | $it | Dec 23 baseline" } + "\n")
        File("build/screens/cut-words-$width.txt").writeText(cutNames.joinToString("\n") + "\n")
        val base = allowed("small-targets.txt", width)
        if (base != null && base.isNotEmpty()) {
            val fresh = smallNames.filter { it !in base }
            assertTrue("new controls under 44 dp at $width (make them 44 dp, or list them in design/small-targets.txt with a reason): $fresh", fresh.isEmpty())
        }
        // MM-P251 (Dec 28): words under 10 sp fail at every width a phone in use has, unless design/tiny-text.txt lists them
        File("build/screens/tiny-text-$width.txt").writeText(tinyNames.joinToString("\n") + "\n")
        if (width != "w344") {
            val okTiny = allowed("tiny-text.txt", width).orEmpty()
            val tinyNow = tinyNames.filter { it !in okTiny }
            assertTrue("words under 10 sp at $width (make them 10 sp, or list them in design/tiny-text.txt with a reason): $tinyNow", tinyNow.isEmpty())
        }
        val okCut = allowed("cut-words.txt", width).orEmpty()
        val cutNow = cutNames.filter { it !in okCut }
        assertTrue("words cut off with ... at $width (make them fit, or list them in design/cut-words.txt with a reason): $cutNow", cutNow.isEmpty())
    }
    private val barKeys = setOf("open-padmenu", "pack-toggle", "midi-key", "mixer-key", "repitch-key", "hold-toggle", "chords-toggle", "repeat-toggle", "fx-toggle", "mute-key", "drop-key", "dock-more",
        "loop-click", "loop-countin", "loop-clone")
    private val topKeys = setOf("play", "stop", "rec", "undo", "redo", "menu", "help-toggle")
    private val barProblems = ArrayList<String>()

    @Test fun auditPhone() {
        UiFlags.noIcon.clear()
        walk("w411")
        // MM-P84 (Dec 16, the card's "done when"): a key drawn with no icon fails unless design/no-icon.txt lists it.
        // The list is today's keys without one, so a new key must come with its icon (or be added with a reason).
        val seen = UiFlags.noIcon.toSortedSet()
        File("build/screens/no-icon.md").writeText(seen.joinToString("\n") + "\n")
        val listFile = listOf(File("design/no-icon.txt"), File("../design/no-icon.txt")).firstOrNull { it.exists() }
        if (listFile != null) {
            val allowed = listFile.readLines().map { it.substringBefore("|").trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
            val missing = seen.filter { t -> t !in allowed && allowed.none { it.endsWith("*") && t.startsWith(it.dropLast(1)) } }
            assertTrue("keys with no icon (draw one, or list it in design/no-icon.txt with a reason): $missing", missing.isEmpty())
        }
    }

    /** About a Galaxy Z Fold's cover screen at its usual display size (Tyler's phone, folded). */
    @Config(qualifiers = "w369dp-h905dp-xhdpi")
    @Test fun auditFoldCover() = walk("w369")

    /** Narrower than any phone these builds have met: reported, not enforced. */
    @Config(qualifiers = "w344dp-h800dp-xhdpi")
    @Test fun auditNarrow() { mustFit = false; walk("w344") }

    /** About a Galaxy Z Fold opened. */
    @Config(qualifiers = "w707dp-h822dp-xhdpi")
    @Test fun auditFoldOpen() = walk("w707")

    /**
     * Tyler's real setups, from his notes (build 84): the Fold's cover and opened screens at the app's 70 percent
     * view size, and opened in landscape. Reported, not enforced: at 70 percent every button is 30 percent smaller in
     * real size, so these tables count what his thumb actually meets.
     */
    @Config(qualifiers = "w368dp-h905dp-xhdpi")
    @Test fun auditTylerCover70() { mustFit = false; walk("w368-view70", .7f) }

    @Config(qualifiers = "w707dp-h822dp-xhdpi")
    @Test fun auditTylerOpen70() { mustFit = false; walk("w707-view70", .7f) }

    @Config(qualifiers = "w822dp-h707dp-land-xhdpi")
    @Test fun auditTylerLandscape70() { mustFit = false; walk("w822-land-view70", .7f) }
}
