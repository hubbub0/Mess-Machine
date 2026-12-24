package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.Verb

/**
 * Dec 23 sweep (the engine cards): the sound settings that live on the phone, not in the mess. One line in AppState owns
 * this. Each one is pushed to the engine when the app starts and when it changes.
 *  - Old reverb (MM-P218, the lead's call): off plays the new reverb everywhere; on brings back the old four-comb design,
 *    so Tyler can A/B them in the normal app until he picks one.
 *  - Throws reach my voice (MM-P225): off by default; on, the live mic joins the mix before the master throws and squash.
 *  - Live Duck (MM-P228): how far the live chain's echo and reverb tails sink while you play or sing (the live panel's knob).
 */
class EngineFx(private val s: AppState, private val prefs: com.tideclock.messmachine.platform.Settings) {
    var oldReverb by mutableStateOf(prefs.getBoolean("oldReverb", false)); private set
    var throwsReachVoice by mutableStateOf(prefs.getBoolean("throwsVoice", false)); private set
    var liveDuck by mutableStateOf(prefs.getFloat("liveDuck", 0f)); private set

    init { push() }

    private fun push() {
        Verb.useOld = oldReverb
        s.engine.throwsReachVoice = throwsReachVoice
        s.engine.liveDuck = liveDuck
    }

    fun switchOldReverb(on: Boolean) {
        oldReverb = on; prefs.edit().putBoolean("oldReverb", on).apply(); push()
        s.say(if (on) "Old reverb: the reverb as it was before Dec 23." else "New reverb: smoother, wider, no ringing notes.")
    }

    fun switchThrowsReachVoice(on: Boolean) {
        throwsReachVoice = on; prefs.edit().putBoolean("throwsVoice", on).apply(); push()
        s.say(if (on) "Throws and Squash now reach your live voice." else "Your live voice skips the throws again.")
    }

    /** commit = the finger let go (saved then). */
    fun moveLiveDuck(v: Float, commit: Boolean) {
        liveDuck = v.coerceIn(0f, 1f); s.engine.liveDuck = liveDuck
        if (commit) prefs.edit().putFloat("liveDuck", liveDuck).apply()
    }
}
