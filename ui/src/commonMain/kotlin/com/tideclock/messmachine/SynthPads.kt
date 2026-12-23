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
