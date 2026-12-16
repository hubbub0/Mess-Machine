package com.tideclock.messmachine

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MM-P96 (Tyler's go, Dec 16: "perform a full font check across the whole app"): one font per job. Words on keys and
 * headings are Block, labels and body text Archivo, readouts Lcd, tiny stamped captions Stencil, Mono only for numbers.
 * Bungee and Worn are retired: this fails if a screen uses either again.
 */
class FontJobsTest {
    @Test fun noRetiredFonts() {
        val dir = listOf(File("../ui/src/commonMain/kotlin/com/tideclock/messmachine/ui"), File("ui/src/commonMain/kotlin/com/tideclock/messmachine/ui")).first { it.exists() }
        val bad = ArrayList<String>()
        for (f in dir.listFiles()!!.filter { it.name.endsWith(".kt") }) for ((i, line) in f.readLines().withIndex()) {
            if (line.trimStart().startsWith("val Bungee") || line.trimStart().startsWith("val Worn")) continue
            if (Regex("""\b(Bungee|Worn)\b""").containsMatchIn(line.substringBefore("//"))) bad.add("${f.name}:${i + 1}: ${line.trim().take(90)}")
        }
        assertTrue("retired fonts (Bungee, Worn) still used:\n" + bad.joinToString("\n"), bad.isEmpty())
    }
}
