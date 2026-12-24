package com.tideclock.messmachine.platform

/**
 * The sound out (CMP step 4): a thread that keeps calling the engine and hands its blocks to the speaker, plus what
 * the notes, Settings and the latency check read about it. Android's is AndroidAudioOut (AAudio, then AudioTrack).
 */
interface AudioOut {
    fun start()
    fun stop()
    /** stop and start again when running (a new path or buffer rule) */
    fun restart()
    /** try the low-latency path first (AAudio on Android) */
    var useAAudio: Boolean
    /** how many bursts the buffer may grow after underruns */
    var growCap: Int
    val bufferFrames: Int
    val underruns: Int
    val outputMs: Double
    val fastPath: String
    val cpuHint: String
    val grown: Int
    val shrunk: Int
    val growVoices: Int
    /** the screen tells it when a frame ran long, so slow audio blocks can be matched to slow frames */
    var lastSlowFrameNanos: Long
    val path: String
    fun clicksLastMinute(): Int
    fun loadText(): String
    fun load(): Double
    fun ms(frames: Int): Double
    fun longBlocksText(max: Int = 6): String
}

/**
 * MM-P147: an output that can say where its delay goes. Kept apart from [AudioOut] so the iPhone and web outputs need
 * nothing new; Android's AndroidAudioOut has it. Read it with `(audio as? AudioChain)`.
 */
interface AudioChain {
    /**
     * One line for the notes and the delay test: the phone's own part (from its timestamps), the app's cushion (ring and
     * device buffer, in ms), how often the cushion grew, the stream's sharing and performance mode, the mic's, and why the
     * stream was opened again.
     */
    fun chainText(): String
    /** The output is on Android's slower path right now (the top bar shows its number in red). */
    val slowPath: Boolean
    /**
     * MM-P201: what Rec and the playhead go by: "measured (timestamps)" once the phone's clock gives the whole output
     * delay, "buffers only (no timestamps yet)" before.
     */
    val recClock: String get() = ""
}
