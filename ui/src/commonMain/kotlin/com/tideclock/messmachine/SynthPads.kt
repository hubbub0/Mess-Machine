package com.tideclock.messmachine

import com.tideclock.messmachine.engine.Project

/*
 * Dec 22 (MM-P177, MM-P179): where the Synth screen's scratch synth goes, and what a scratch Grain reads.
 */

/**
 * MM-P177: the first free pad for To pad: the bank on screen first, then the next banks round to it (bank 2, 3, 4, 1
 * from bank 1), -1 when every pad has a sound.
 */
fun AppState.firstFreePad(): Int {
    @Suppress("UNUSED_VARIABLE") val v = version
    val banks = Project.NPADS / Project.BANK
    for (b in 0 until banks) {
        val bank = (this.bank + b) % banks
        for (i in bank * Project.BANK until (bank + 1) * Project.BANK) if (project.kit[i].isEmpty()) return i
    }
    return -1
}

/**
 * MM-P179: what a scratch Grain can read, for its "Grain which sound?" picker and the Grains of picker: every sound on a
 * pad (pad order, "Pad 3 · Kick"), then your mic takes and kept takes, newest first ("Take · Mic take 4"). Synths are
 * left out (a Grain reads a sound).
 */
fun AppState.grainChoices(): List<Pair<String, String>> {
    val out = ArrayList<Pair<String, String>>()
    val seen = HashSet<String>()
    for (i in 0 until Project.NPADS) {
        val k = project.kit[i]
        if (k.isEmpty() || Project.isSynth(k) || !seen.add(k)) continue
        out += k to "Pad ${i + 1} · ${shortOf(k)}"
    }
    for (b in bench.items.filter { it.kind == "mic" || it.kind == "take" }.sortedByDescending { it.at }) {
        val k = bench.keyOf(b)
        if (!lib.has(k) || !seen.add(k)) continue
        out += k to "Take · ${b.title.ifEmpty { lib.titleOf(k) }}"
    }
    return out
}

/**
 * MM-P179 (Dec 22, Tyler: "the grain synth is available once in a blue moon"): Grain on the scratch synth, reading the
 * sound picked in its "Grain which sound?" picker. One change, one Undo step. The sound loads off the audio thread like a
 * pad's (loadKit) and the engine is handed the decoded sound in the next snapshot, so the audio thread only points at it.
 */
fun AppState.grainScratchFrom(key: String) {
    val k = project.kit[Project.SCRATCH]
    if (!Project.isSynth(k) || key.isEmpty()) return
    val made = com.tideclock.messmachine.engine.Synth.GRAIN.presets.first().copy().also { it.src = key }
    edit { synths[k] = made }
    notes.trail("scratch grain of ${lib.titleOf(key)}")
}
