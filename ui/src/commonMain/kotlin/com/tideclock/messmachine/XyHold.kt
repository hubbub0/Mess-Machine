package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * XY hold (Tyler, Dec 19: "XY needs a hold option. Inside the frame ideally, bottom left, works on click only so gliding
 * over it doesn't trigger"). Each pad's XY (the Padiano's, the Perform tab's, a desk piece's: one switch per pad) and the
 * master XY have a Hold key drawn in their bottom left corner. With Hold on, letting go leaves the sound and the dot where
 * the finger left them, even on a setup that springs back; switching Hold off lets them go as a lift would. Hold off is
 * the XY as before. Not saved: every start has it off. AppState owns one of these (state.xyHold).
 */
class XyHold(private val app: AppState) {
    private val pads = mutableStateMapOf<Int, Boolean>()

    /** The master XY's Hold (Perform's Master view and the desk's XY piece). */
    var master by mutableStateOf(false)
        private set

    /** Bumped when the master's Hold lets go, so a master XY drawn with a held dot clears it. */
    var masterLetGo by mutableStateOf(0)
        private set

    fun isOn(pad: Int): Boolean = pads[pad] == true

    fun switchPad(pad: Int) {
        val v = !isOn(pad)
        pads[pad] = v
        // Hold off: whatever the last lift left in place goes as a lift would (springs back unless the setup stays)
        if (!v) app.xyLive[pad]?.let { (fx, fy) -> app.xyMove(pad, fx, fy, false) }
        app.notes.trail("xy hold pad ${pad + 1} ${if (v) "on" else "off"}")
    }

    /**
     * A finger left a pad's XY at fx, fy: held, it stays put; otherwise the setup decides, as before. [note]: a Padiano
     * sphere's note (Dec 19 review: spheres from the circle gesture keep Hold too).
     */
    fun lift(pad: Int, fx: Float, fy: Float, note: Int = Int.MIN_VALUE) {
        if (isOn(pad)) app.xyMove(pad, fx, fy, false, note = note, setup = app.xyOf(pad).copy(spring = false))
        else app.xyMove(pad, fx, fy, false, note = note)
    }

    fun switchMaster() {
        master = !master
        if (!master) { app.xy(0f, 0f, false); masterLetGo++ }
        app.notes.trail("xy hold master ${if (master) "on" else "off"}")
    }
}
