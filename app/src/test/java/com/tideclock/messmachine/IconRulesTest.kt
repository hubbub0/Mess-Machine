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
}
