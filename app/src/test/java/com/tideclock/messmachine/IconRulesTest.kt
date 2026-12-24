package com.tideclock.messmachine

import com.tideclock.messmachine.ui.Icons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MM-P75 (Dec 13, Tyler accepted the design review): one gear in the whole app, on the Menu key. Anything else that
 * opens settings uses its own object (the Menu sheet's Settings and the Padiano's settings key are a screwdriver).
 * Plain JVM: reads the shared screens' source, so a new gear anywhere fails the build.
 */
class IconRulesTest {
    private fun uiSources(): List<File> {
        val root = listOf(File("../ui/src/commonMain/kotlin"), File("ui/src/commonMain/kotlin")).first { it.exists() }
        return root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()
    }

    @Test fun oneGearOnTheMenuKey() {
        val use = Regex("""(icon\s*=\s*"Settings"|StripIconKey\([^,]*,\s*"Settings"|Icons\.named\("Settings"\)|PixIcon\("Settings"|BarBtn\([^,]*,[^,]*,\s*"Settings")""")
        val hits = uiSources().flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (use.containsMatchIn(l)) "${f.name}:${i + 1}" to l else null } }
        assertEquals("only the Menu key may show the gear: ${hits.map { it.first }}", 1, hits.size)
        assertTrue("the one gear is the Menu key's", hits.single().second.contains("tag = \"menu\""))
    }

    @Test fun theNewIconsExist() {
        for (n in listOf("Play", "Stop", "Synth", "Screwdriver", "Account")) assertNotNull("$n has an icon", Icons.named(n))
    }

    /**
     * MM-P217 (Dec 23, Tyler approved "one icon, one meaning"): no two names share one picture unless they mean the same
     * thing (the short allow list), and the pictures with one job are never borrowed for another.
     */
    @Test fun oneIconOneMeaning() {
        val same = setOf(setOf("Kick", "Type kick"), setOf("Snare", "Type snare"))
        val byPicture = Icons.all.entries.groupBy({ it.value.first }, { it.key })
        for ((_, names) in byPicture) if (names.size > 1) assertTrue("${names} share one picture", names.toSet() in same)
        // a picture used by hand with a meaning it does not have
        val src = uiSources().associateWith { it.readText() }
        fun uses(icon: String): List<String> {
            val q = Regex.escape("\"$icon\"")
            val asIcon = Regex("""(icon\s*=\s*|named\(|PixIcon\(|BarBtn\(state,\s*[^,]+,\s*)""" + q)
            return src.flatMap { (f, t) -> t.lines().mapIndexedNotNull { i, l -> if (asIcon.containsMatchIn(l)) "${f.name}:${i + 1}: ${l.trim()}" else null } }
        }
        assertTrue("the note Hold's hand is not the XY's hold: ${uses("Hold").filter { it.startsWith("XyUi") }}", uses("Hold").none { it.startsWith("XyUi") })
        assertTrue("the Mixer is the faders, never the desk table: ${uses("Desk").filter { "Mixer" in it }}", uses("Desk").none { "\"Mixer\"" in it })
        assertTrue("the delay test is the stopwatch, not Tempo: ${uses("Tempo").filter { "live-test" in it }}", uses("Tempo").none { "live-test" in it })
        assertTrue("Hear me live is the headphones, not the pedal station: ${uses("Pedal station").filter { "live-switch" in it }}", uses("Pedal station").none { "live-switch" in it })
        for (n in listOf("Headphones", "Stopwatch", "XY hold", "Snare", "Clap")) assertNotNull("$n has an icon", Icons.named(n))
    }

    /** MM-P217: the starter bank (the 16 pads a new mess opens with) shows at least 10 different pictures. */
    @Test fun starterBankShowsTenPictures() {
        val lib = listOf(File("../app/src/main/assets/sounds/library.json"), File("app/src/main/assets/sounds/library.json"), File("src/main/assets/sounds/library.json")).first { it.exists() }
        val types = Regex(""""k"\s*:\s*"([^"]+)"[^}]*?"ty"\s*:\s*"([^"]*)"""").findAll(lib.readText()).associate { it.groupValues[1] to it.groupValues[2] }
        val keys = com.tideclock.messmachine.engine.Project.DEFAULT_KIT.map { "samples/$it.wav" } + com.tideclock.messmachine.engine.Project.STARTER_BANK.toList()
        val icons = keys.map { k ->
            val synth = com.tideclock.messmachine.engine.Project.starterSynth(k)?.kind?.name
            SoundTypes.iconFor(types[k].orEmpty(), k, synth)
        }
        val pictures = icons.mapNotNull { Icons.named(it) }.toSet()
        assertTrue("the starter bank shows ${pictures.size} pictures (${icons})", pictures.size >= 10)
        assertEquals("every starter pad has one", keys.size, icons.count { it != null && Icons.named(it) != null })
    }
}
