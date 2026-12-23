package com.tideclock.messmachine

import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Synth
import com.tideclock.messmachine.ui.Family

/**
 * MM-P165 (Dec 22, Tyler: "we should move to a swipe method for blank pads as well"): the four swipes on an empty pad.
 *
 *  - left: a synth on the pad (the first Analog preset) and the Synth tab showing it
 *  - up: the library, to pick a sound for the pad
 *  - right: records a sample onto the pad after a count-in (Count-in's bars, at least one)
 *  - down: records a sample onto the pad straight away, with no count-in even when Count-in is on
 *
 * A tap is unchanged (above the slash records, the rest picks a sound). Empty pads wear the four marks faintly (the
 * edge bars of MM-P161, ui/SwipeMarks.kt) in the family colour of each swipe: Places purple for the synth, Source lime
 * for the library, Record red for both takes. Full pads keep their HotKeys swipes. The swipes work whether or not
 * HotKeys is on (it maps full pads only), not while locked, and open with pad swipes (Inchworm); the synth swipe opens
 * with the Synth tab (Cocoon).
 *
 * One owner line in AppState (`val emptyPads`), a line in `padSwipe` and one in `swipeWashFor`. Main thread only.
 */
class EmptyPads internal constructor(private val s: AppState) {

    /** Whether pad [pad] (0..63) is an empty grid pad whose swipes are these. */
    fun applies(pad: Int): Boolean {
        if (pad !in 0 until Project.NPADS) return false
        if (s.project.kit[pad].isNotEmpty()) return false
        if (s.keysMode || s.stepMode || s.levelsPad >= 0 || s.locked || s.midiMapOn || s.kidsMode || s.swapFrom >= 0) return false
        if (!s.opens(Feat.PAD_SWIPES)) return false
        if (pad >= 4 && s.huntLocked(com.tideclock.messmachine.engine.Hunt.Gate.BANK_FULL)) return false
        return true
    }

    /** The pad a grid tag points at ("pad-3", "pad-pick-3"), in the bank on screen, or -1. */
    private fun padOf(tag: String?): Int {
        if (tag == null || !tag.startsWith("pad-")) return -1
        val d = tag.substringAfterLast('-').toIntOrNull() ?: return -1
        if (d !in 0 until Project.BANK) return -1
        return s.bank * Project.BANK + d
    }

    /** The tag is an empty pad's (so its swipes are these, HotKeys or not). */
    fun isEmptyTag(tag: String?): Boolean { val p = padOf(tag); return p >= 0 && applies(p) }

    /** The marks an empty pad wears, or null when the pad is not one ([applies]). */
    fun marks(pad: Int): Map<String, Family>? {
        if (!applies(pad)) return null
        return if (s.opens(Feat.SYNTH)) ALL else NO_SYNTH
    }

    /**
     * Fix list D7: the word chip's words for an empty pad's tag, only for the swipes it has now (no SYNTH before Cocoon,
     * where the left swipe does nothing and wears no mark).
     */
    fun wordsFor(tag: String): Map<String, String> {
        val m = marks(padOf(tag)) ?: return emptyMap()
        return WORDS.filterKeys { it in m }
    }

    /** A quick swipe off grid pad [d] toward [dir]. True when it was an empty pad's (done here, or nothing to do). */
    fun swipe(d: Int, dir: String): Boolean {
        val pad = s.bank * Project.BANK + d
        val m = marks(pad) ?: return false
        if (dir !in m) return true
        s.notes.trail("empty swipe $dir pad ${pad + 1}")
        when (dir) {
            "left" -> {
                s.newSynth(pad, Synth.ANALOG.presets.first())
                s.synthScratch = false
                s.tab = Tab.Synth
                s.say("A synth is on pad ${pad + 1}. Pick its sound here; Steps and the Padiano play it.")
            }
            "up" -> { s.selectPad(pad, false); s.overlay = Overlay.Picker(pad) }
            "right" -> record(pad, counted = true)
            "down" -> record(pad, counted = false)
        }
        return true
    }

    private fun record(pad: Int, counted: Boolean) {
        // a take (or its count-in) running on this pad stops; one on another pad is left alone
        if (s.micOn || s.beat.counting) {
            if (s.micPad == pad || s.beat.takePad == pad) s.askRecord(pad) else s.say(s.micBusy(s.micHolder() ?: "a take"))
            return
        }
        s.beat.nextTake(pad, if (counted) maxOf(1, s.countInBars) else 0)
        s.selectPad(pad, false)
        s.askRecord(pad)
    }

    companion object {
        private val ALL = linkedMapOf("left" to Family.Places, "up" to Family.Source, "right" to Family.Record, "down" to Family.Record)
        private val NO_SYNTH = linkedMapOf("up" to Family.Source, "right" to Family.Record, "down" to Family.Record)
        /** What each swipe does, for the word chip by the finger. */
        val WORDS = linkedMapOf("left" to "SYNTH", "up" to "LIBRARY", "down" to "REC NOW", "right" to "REC 1 2 3 4")
    }
}
