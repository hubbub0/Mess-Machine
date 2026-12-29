package com.tideclock.messmachine

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The design sweep's rules that a screen could quietly break (Dec 28, MM-DS1 to DS7), checked on the source itself so
 * a new screen fails the build instead of drifting.
 */
class DesignRulesTest {
    private fun sources(): List<File> =
        listOf(File("../ui/src/commonMain/kotlin"), File("ui/src/commonMain/kotlin")).first { it.exists() }
            .walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun hits(rx: Regex, skip: (File, String) -> Boolean = { _, _ -> false }): List<String> =
        sources().flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (rx.containsMatchIn(l) && !skip(f, l)) "${f.name}:${i + 1}" else null } }

    /** MM-DS2: no screen picks a colour for "on" or "picked". Red (recording) and a sound's own colour are content and stay. */
    @Test fun noScreenSetsItsOwnOnColour() {
        val bad = hits(Regex("""onColor = C\.(Teal|Pink|Lime|Purple|Cream|Yellow)\b(?![\w.\[(])""")) { _, l -> l.contains("onColor: Color") }
        assertTrue("a screen sets its own on colour (the lamp says on; colour says the family): $bad", bad.isEmpty())
    }

    /** MM-DS4: the stock Android parts (drop-down list, outlined text box, switch) are drawn as panel parts everywhere. */
    @Test fun noStockAndroidParts() {
        val bad = hits(Regex("""(?<![\w.])(DropdownMenu|DropdownMenuItem|OutlinedTextField|Switch)\(|material3\.(DropdownMenu|OutlinedTextField|Switch)\b"""))
        assertTrue("a stock part is back (use PanelMenu, PanelMenuItem, PlateField, SwitchLine): $bad", bad.isEmpty())
    }
}
