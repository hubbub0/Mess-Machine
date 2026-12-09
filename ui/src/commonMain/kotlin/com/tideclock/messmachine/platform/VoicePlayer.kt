package com.tideclock.messmachine.platform

/** MM-P61 (Dec 9): plays one of What the FAQ's voice clips (a file under the app's voice/ folder); a new one stops the last. */
interface VoicePlayer {
    fun play(file: String)
    fun stop()
}

/** Where there is no voice yet (the iPhone, the tests): silence. */
object NoVoice : VoicePlayer {
    override fun play(file: String) {}
    override fun stop() {}
}
