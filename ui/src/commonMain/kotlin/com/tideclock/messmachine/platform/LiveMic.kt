package com.tideclock.messmachine.platform

import com.tideclock.messmachine.engine.LiveSource

/**
 * MM-P119: the live mic, read by the engine right before each block it plays, plus what the delay test needs to know
 * about it. Android's is LiveMic (an AAudio input stream with its own timestamps). Platforms without one return null
 * from Platform.liveMic, and live play stays record-then-hear there.
 */
interface LiveMicIn : LiveSource {
    /** Open the mic at the engine's rate; false when it would not open. */
    fun open(): Boolean
    fun close()
    val isOpen: Boolean
    /** How long ago the newest waiting sample reached the mic, in ms, from the mic's own clock; -1 when not known yet. */
    fun inputMs(): Double
    /** Where the sound comes out: "wired", "usb", "bluetooth", "speaker", or "" when it cannot tell. */
    fun route(): String
    /** "exclusive, low latency" and so on, for the notes. */
    val mode: String
    /** Samples the mic lost, plus 1000 if it stopped. */
    fun trouble(): Int
}
