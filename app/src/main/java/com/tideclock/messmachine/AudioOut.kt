package com.tideclock.messmachine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import android.util.Log
import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.Library

/**
 * Feeds the engine to the speaker. Starts with a small buffer for low lag, grows it a burst at a time
 * if the phone ever runs dry (an underrun is a click you can hear), and gives a burst back after a
 * quiet minute (MM-2). It also measures itself for the Audio check (MM-1, MM-3) and asks Android to
 * keep the audio thread's CPU fast enough for each block (MM-6).
 */
class AndroidAudioOut(private val engine: Engine, private val rate: Int, framesPerBurst: Int, private val ctx: Context? = null) : com.tideclock.messmachine.platform.AudioOut, com.tideclock.messmachine.platform.AudioChain {
    private val burst = framesPerBurst.coerceIn(64, 1024)
    @Volatile private var running = false
    private var thread: Thread? = null

    @Volatile override var bufferFrames = 0
        private set
    @Volatile override var underruns = 0
        private set
    @Volatile private var loadAvg = 0.0
    @Volatile private var loadPeak = 0.0

    /** Time from a block being written to it leaving the speaker, from Android's own clock (MM-1). -1 until known. */
    @Volatile override var outputMs = -1.0
        private set
    /** Nov 21 (lag): did Android give this track its fast (low latency) path, or put it through the slower mixer. */
    @Volatile override var fastPath = "not known yet"
        private set
    /** Steady CPU (MM-6): "on", "not on this phone" or "off" before audio starts. */
    @Volatile override var cpuHint = "off"
        private set
    /** Buffer changes this session, for the notes: grown and given back. */
    @Volatile override var grown = 0
    /** The most voices sounding at any growth this session: says whether a pile-up caused it. */
    @Volatile override var growVoices = 0
        private set
    @Volatile override var shrunk = 0
        private set
    /**
     * Nov 21 (L5): how many bursts the buffer may grow past where it started. Tight (3, about 12 ms more) keeps lag low and
     * lets a rare click through; Steady (8) rides out a busy phone at the cost of lag.
     */
    @Volatile override var growCap = 3
    /** Nov 21 (L7): when the last clicks happened, for "clicks this minute" on the BPM readout. */
    private val clickAt = LongArray(64)
    @Volatile private var clickN = 0
    override fun clicksLastMinute(): Int {
        val now = System.nanoTime(); var c = 0
        for (k in 0 until minOf(clickN, 64)) if (now - clickAt[k] < 60_000_000_000L) c++
        return c
    }
    /** Set by the screen when a frame took over 50 ms, so a long audio block can say the screen was busy too. */
    @Volatile override var lastSlowFrameNanos = 0L

    // MM-3: the last 16 blocks that took over 150% of their time, kept as plain numbers (nothing allocated on the audio thread)
    private val lbAt = LongArray(16)
    private val lbLoad = FloatArray(16)
    private val lbVoices = IntArray(16)
    private val lbFlags = IntArray(16)
    @Volatile private var lbCount = 0
    private var startedNanos = 0L

    /** Share of each buffer's time the engine spends making sound. Over 100% means dropouts. */
    override fun loadText(): String = "%.0f%% average, %.0f%% peak".format(loadAvg * 100, loadPeak * 100)

    override fun ms(frames: Int): Double = frames * 1000.0 / rate

    /** The running average share of each block's time spent making sound (1.0 = all of it). */
    override fun load(): Double = loadAvg

    /** One line per recent long block: when, how long, voices playing, and what else was going on. */
    override fun longBlocksText(max: Int): String {
        val n = lbCount
        if (n == 0) return "none"
        val now = System.nanoTime()
        val out = StringBuilder("$n in all")
        for (k in 0 until minOf(max, n, 16)) {
            val i = (n - 1 - k) and 15
            val ago = (now - lbAt[i]) / 1_000_000_000L
            val f = lbFlags[i]
            val why = buildList {
                if (f and 1 != 0) add("loading a sound")
                if (f and 2 != 0) add("screen busy")
                if (f and 4 != 0) add("first minute")
                if (f and 8 != 0) add("a throw on")
            }.joinToString(", ").ifEmpty { "nothing else seen" }
            out.append("; ${ago}s ago ${(lbLoad[i] * 100).toInt()}% with ${lbVoices[i]} voices ($why)")
        }
        return out.toString()
    }

    override fun start() {
        if (running) return
        running = true
        slowTries = 0
        openRetries = 0
        quickReopen = false
        sessionNanos = System.nanoTime()
        thread = Thread({ loop() }, "mess-audio").also { it.start() }
    }

    /** Start again (after switching the AAudio setting), only if it was running. */
    override fun restart() { if (running) { stop(); start() } }

    override fun stop() {
        running = false
        thread?.join(600)
        thread = null
    }

    /** Nov 21 (L4): go out through AAudio (Android's fast path) when the phone allows it; off uses the older AudioTrack. */
    @Volatile override var useAAudio = true
    /** Which way the sound leaves, for the notes and Settings: "AAudio (exclusive, low latency)", "AudioTrack", ... */
    @Volatile override var path = "not started"
        private set

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        // AAudio first; a stream that dies (headphones in or out, a call) is opened again, a few times at most
        var tries = 0
        while (running && useAAudio && NativeOut.ok && tries < 5) {
            val why = loopAAudio()
            // MM-P147: five deaths in a row send it to the old path; a stream that ran a while starts the count again
            // (before, every Sing, Beatbox or delay test that cost a stream counted for the whole session)
            if (lastLifeNanos > 10_000_000_000L) tries = 0
            when (why) {
                0 -> return
                1 -> break
                // Dec 9 (MM-P55): Android gave the slow path; open again, which is not a dying stream
                3 -> { slowTries++; noteReopen("slow path"); try { Thread.sleep(if (quickReopen) 20 else 250) } catch (_: InterruptedException) {} }
                // MM-P147: fast, but slower than this phone did before, after a mic closed: open again once
                4 -> { noteReopen("slower after the mic"); try { Thread.sleep(20) } catch (_: InterruptedException) {} }
                else -> { tries++; noteReopen("stream ended") }
            }
        }
        if (running) loopTrack()
    }

    /**
     * Dec 9 (MM-P55): times the stream was opened again because Android chose the slow path. MM-P147: counted per spell
     * (start, a mic closing, or ten good seconds on the fast path start a new one), not for the whole session, so a stream
     * that falls off the fast path late (the mic took it) still gets its tries.
     */
    @Volatile private var slowTries = 0
    private val SLOW_TRIES_AT_OPEN = 4
    private val SLOW_TRIES_TOTAL = 8
    /**
     * Dec 19 review: once a reopen happens while something is playing, every reopen in that spell sleeps 20 ms, not 250
     * (it was reset at each open, so the at-open tries after a mid-play reopen cost up to a second of silence).
     * Cleared when a stream lands on the fast path or the output starts.
     */
    @Volatile private var quickReopen = false
    /** Dec 19 review: at-open tries in this spell; only one is allowed while voices are sounding. */
    @Volatile private var openRetries = 0
    private var lastLifeNanos = 0L
    private var sessionNanos = 0L

    /* ---- MM-P147: the delay chain, measured on the audio thread every 64 blocks ---- */
    private val partsBuf = LongArray(13)
    @Volatile private var ringMs = -1.0
    @Volatile private var devBufMs = -1.0
    @Volatile private var halMs = -1.0
    @Volatile private var devBufFrames = 0
    @Volatile private var devCapFrames = 0
    @Volatile private var devBurst = 0
    @Volatile private var exclusive = false
    @Volatile private var lowLatency = false
    @Volatile private var extraFrames = 0
    /** The lowest output delay any fast stream settled at this session (ms), -1 before one has. */
    @Volatile private var bestOutMs = -1.0
    @Volatile private var opens = 0

    /*
     * MM-P197 (Dec 23): the every-4-seconds line is written by the main thread. The audio thread only posts one of these
     * two prebuilt jobs, which read the numbers above themselves, so it formats nothing and makes no strings.
     * Read by the phone test (tools/phone-test.sh): keep the same words (new ones go after).
     */
    private val logAAudio = Runnable {
        Log.i("MessAudio", "underruns=$underruns buffer=$bufferFrames burst=$burst ${loadText()} out=${"%.1f".format(outputMs)}ms long=$lbCount cpu=$cpuHint path=aaudio ring=${"%.1f".format(ringMs)}ms devbuf=${"%.1f".format(devBufMs)}ms phone=${"%.1f".format(halMs)}ms mode=${if (exclusive) "excl" else "shared"}${if (lowLatency) "-fast" else "-slow"} opens=$opens")
    }
    private val logTrack = Runnable {
        // no format() over loadText(): its "%" signs would be read as format codes (build 58's phone test crash)
        Log.i("MessAudio", "underruns=$underruns buffer=$bufferFrames burst=$burst ${loadText()} out=${"%.1f".format(outputMs)}ms long=$lbCount cpu=$cpuHint path=track")
    }
    private val logHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private fun logLater(r: Runnable) { try { logHandler.post(r) } catch (_: Throwable) {} }
    @Volatile private var driftReopens = 0
    /* MM-P202: AAudio's own buffer, where it started (1 burst exclusive, 2 shared) and how often the device's underruns grew it */
    @Volatile private var devStartFrames = 0
    @Volatile private var devGrown = 0
    @Volatile private var devShrunk = 0
    /** Fix list F15: the device buffer size that last ran dry in this stream (never given back down to it), 0 = none yet. */
    @Volatile private var devFloorFrames = 0
    /* MM-P202: how the writer woke this stream: the callback's signal or the backstop timer; the ring's own short reads */
    @Volatile private var wokeSignal = 0L
    @Volatile private var wokeTimer = 0L
    @Volatile private var ringDry = 0L
    /** MM-P201: the phone's own part of the delay in frames, from the timestamps; -1 until known for this stream. */
    @Volatile private var halFrames = -1
    /** MM-P201: what the recording clock uses now, for the Latency sheet: "measured" or "buffers only". */
    @Volatile override var recClock = "not started"
        private set
    private val reopenLog = ArrayDeque<String>()

    private fun noteReopen(why: String) {
        val at = (System.nanoTime() - sessionNanos) / 1_000_000_000L
        synchronized(reopenLog) { reopenLog.addLast("$why at ${at}s"); while (reopenLog.size > 6) reopenLog.removeFirst() }
    }

    @Volatile private var slowNow = false
    override val slowPath: Boolean get() = slowNow

    override fun chainText(): String {
        val f = { v: Double -> if (v < 0) "?" else "%.0f".format(v) }
        val out = f(outputMs)
        val reopened = synchronized(reopenLog) { if (reopenLog.isEmpty()) "never reopened" else "reopened: " + reopenLog.joinToString(", ") }
        val mic = MicWatch.text()
        if (path == "AudioTrack") return "out $out ms on AudioTrack (fast path $fastPath), buffer ${"%.1f".format(ms(bufferFrames))} ms, grown $grown given back $shrunk, recording clock $recClock, $reopened; mic: $mic"
        val devStart = if (devBurst > 0 && devStartFrames > 0) "${devStartFrames / devBurst} burst${if (devStartFrames / devBurst == 1) "" else "s"}" else "?"
        val wokeAll = wokeSignal + wokeTimer
        val woke = if (wokeAll > 0) "writer woken by the speaker ${wokeSignal * 100 / wokeAll}%, by its timer ${wokeTimer * 100 / wokeAll}%" else "writer not woken yet"
        return "out $out ms = app ring ${f(ringMs)} + device buffer ${f(devBufMs)} + phone ${f(halMs)} ms (timestamps); " +
            "device buffer $devBufFrames of $devCapFrames frames (started at $devStart, grown $devGrown given back $devShrunk on device underruns${if (devFloorFrames > 0) ", kept over $devFloorFrames after it ran dry there" else ""}), its burst $devBurst; " +
            "ring ${if (extraFrames > 0) "+$extraFrames frames over its start" else "at its start"} (one block plus one burst), grown $grown given back $shrunk, $ringDry short reads; $woke; " +
            "recording clock $recClock; " +
            "${if (exclusive) "exclusive (MMAP)" else "shared"}, ${if (lowLatency) "low latency" else "slower path"}; opened $opens times, $reopened; " +
            "best this session ${f(bestOutMs)} ms; mic: $mic"
    }

    /**
     * 0: stopped as asked; 1: AAudio would not open here; 2: the stream died (open it again); 3: slow path (open again);
     * 4: slower than this phone does after a mic closed (open again).
     */
    private fun loopAAudio(): Int {
        val dev = try { NativeOut.open(rate, burst * 3) } catch (_: Throwable) { -1 }
        if (dev <= 0) return 1
        opens++
        lastLifeNanos = 0L
        // MM-P147: a new stream starts its own reading, so the top bar never shows the last stream's number
        outputMs = -1.0
        // MM-P202: the ring holds one engine block plus one of the device's bursts to start (was two bursts): the callback
        // now wakes the writer the moment it frees room, so one burst of cushion is enough; clicks still grow it
        val startFill = burst + dev
        var fill = startFill
        NativeOut.setFill(fill)
        // MM-P202: AAudio's own buffer starts at one burst on the exclusive path (two when shared) and grows on its underruns
        var devBuf = NativeOut.deviceBuffer()
        devStartFrames = devBuf
        val devStart = devBuf
        var devLastXrun = System.nanoTime()
        // fix list F15 (Dec 23): the biggest device buffer that still ran dry in this stream; it is never given back down to
        // that size again, so a phone that is marginal at the smaller size settles instead of clicking every 20 to 40 s
        var devFailedAt = 0
        devFloorFrames = 0
        var xrunSeen = 0L
        var drySeen = 0L
        halFrames = -1
        // MM-P201: hits played with Rec on and the playhead go by the measured delay (ring + device buffer + the phone's
        // own part from the timestamps); before the timestamps give a number, by the buffers alone
        fun latency() {
            bufferFrames = fill + devBuf
            val h = halFrames
            recClock = if (h >= 0) "measured (timestamps)" else "buffers only (no timestamps yet)"
            engine.setLatencyFrames(fill + devBuf + maxOf(0, h))
        }
        latency()
        val mode = NativeOut.mode()
        path = "AAudio ($mode)"
        fastPath = if (mode.contains("low latency")) "yes (AAudio, $mode)" else "no (AAudio, $mode)"
        val slow = !mode.contains("low latency")
        slowNow = slow
        // Dec 9 (MM-P55): a cold start can land on Android's slow path (84 ms buffer, 103 ms out on Tyler's Fold, 15 ms
        // after a restart). Open again right away a few times (about a second of silence at launch, before anyone plays).
        // MM-P147: the tries are per spell, and a mic closing starts a new spell (the mic may be what pushed it off)
        // Dec 19 review: never while a mic is open (the mic is what holds it on the slow path; the check after it closes
        // reopens), and at most one try while voices are sounding, so a reopen mid-play is one short gap at most
        val openCap = if (engine.activeVoices() > 0) minOf(SLOW_TRIES_AT_OPEN, 1) else SLOW_TRIES_AT_OPEN
        if (slow && slowTries < SLOW_TRIES_AT_OPEN && openRetries < openCap && MicWatch.open == 0) {
            openRetries++
            try { NativeOut.close() } catch (_: Throwable) {}; Log.i("MessAudio", "slow path at open, trying again"); return 3
        }
        if (!slow) quickReopen = false
        val buf = FloatArray(burst * 2)
        var seen = 0
        var lastClick = System.nanoTime()
        var n = 0
        val budget = burst * 1e9 / rate
        val hint = hintSession(budget.toLong())
        startedNanos = System.nanoTime()
        var why = 0
        var micSeen = MicWatch.changes
        var micCheckAt = 0L
        var settledBest = -1.0
        try {
            var peak = 0.0
            while (running) {
                val t0 = System.nanoTime()
                engine.render(buf, burst)
                val took = System.nanoTime() - t0
                val load = took / budget
                loadAvg += (load - loadAvg) * .01
                if (load > peak) peak = load
                if (hint != null) try { HintCompat.report(hint, took.coerceAtLeast(1L)) } catch (_: Throwable) {}
                if (load > 1.5) noteLong(t0, load)
                if (NativeOut.write(buf, burst, rate) < 0) { why = 2; break }
                if (++n % 64 == 0) {
                    val u = NativeOut.clicks()
                    underruns = u
                    val now = System.nanoTime()
                    if (u > seen) repeat(minOf(u - seen, 64)) { clickAt[clickN and 63] = now; clickN++ }
                    // MM-P202: the ring grows on its own short reads (the writer was late); the device's underruns grow
                    // AAudio's buffer instead (the callback itself was late), each a burst at a time, both up to growCap
                    val ok = NativeOut.parts(now, rate, partsBuf) == 0
                    val dryNow = if (ok) partsBuf[10] else drySeen
                    val xrunNow = if (ok) partsBuf[6] else xrunSeen
                    if (ok) { wokeSignal = partsBuf[11]; wokeTimer = partsBuf[12]; ringDry = dryNow }
                    if (dryNow > drySeen && fill < startFill + burst * growCap) { fill += burst; grown++; growVoices = maxOf(growVoices, engine.activeVoices()); NativeOut.setFill(fill); latency() }
                    if (xrunNow > xrunSeen) { devFailedAt = maxOf(devFailedAt, devBuf); devFloorFrames = devFailedAt }
                    if (xrunNow > xrunSeen && devBuf < devStart + dev * growCap) {
                        val got = NativeOut.setDeviceBuffer(devBuf + dev)
                        if (got > devBuf) { devBuf = got; devGrown++; growVoices = maxOf(growVoices, engine.activeVoices()); latency() }
                    }
                    if (xrunNow > xrunSeen) devLastXrun = now
                    else if (devBuf > devStart && devBuf - dev > devFailedAt && now - devLastXrun > 20_000_000_000L) {
                        // twenty clean seconds: give a burst of AAudio's buffer back
                        val got = NativeOut.setDeviceBuffer(devBuf - dev)
                        if (got in devStart until devBuf) { devBuf = got; devShrunk++; latency() }
                        devLastXrun = now
                    }
                    drySeen = dryNow; xrunSeen = xrunNow
                    if (fill > startFill + burst * growCap) { fill = startFill + burst * growCap; NativeOut.setFill(fill); latency() }
                    if (u > seen) lastClick = now
                    else if (fill > startFill && now - lastClick > 10_000_000_000L) { fill -= burst; shrunk++; NativeOut.setFill(fill); latency(); lastClick = now }
                    seen = u
                    extraFrames = fill - startFill
                    val life = now - startedNanos
                    lastLifeNanos = life
                    // Dec 9 (MM-P55): still slow after the quick tries: try again while nothing is sounding, a few more times.
                    // MM-P147: or after ten seconds even while playing (a short gap beats staying 60 ms late); a
                    // mic opening or closing starts its tries over
                    // Dec 19 review: not while a mic is open (it holds the slow path; reopening would only make gaps)
                    if (slow && slowTries < SLOW_TRIES_TOTAL && MicWatch.open == 0 && life > 3_000_000_000L && (engine.activeVoices() == 0 || life > 10_000_000_000L)) {
                        Log.i("MessAudio", "slow path, trying again"); if (engine.activeVoices() > 0) quickReopen = true; openRetries = 0; why = 3; break
                    }
                    // ten good seconds on the fast path: the next fall gets all its tries
                    if (!slow && life > 10_000_000_000L) { slowTries = 0; openRetries = 0 }
                    val behind = NativeOut.behind(now, rate)
                    if (behind >= 0) { val m = behind * 1000.0 / rate; if (m in 0.0..2000.0) outputMs = if (outputMs < 0) m else outputMs + (m - outputMs) * .2 }
                    // MM-P147: where that delay goes, from AAudio's own counters
                    if (NativeOut.parts(now, rate, partsBuf) == 0) {
                        val k = 1000.0 / rate
                        ringMs = partsBuf[0] * k
                        devBufMs = partsBuf[1] * k
                        val h = partsBuf[2]
                        if (h >= 0) {
                            val hm = h * k; halMs = if (halMs < 0) hm else halMs + (hm - halMs) * .2
                            // MM-P201: the phone's part goes into the recording clock (smoothed; under 200 ms, so a bad
                            // reading never throws every hit)
                            val hf = (halMs * rate / 1000).toInt()
                            if (hf in 0..rate / 5 && hf != halFrames) { halFrames = hf; latency() }
                        }
                        devBufFrames = partsBuf[3].toInt(); devCapFrames = partsBuf[4].toInt(); devBurst = partsBuf[5].toInt()
                        exclusive = partsBuf[7] == 1L; lowLatency = partsBuf[8] == 1L
                    }
                    // the best this phone settles at on the fast path, with the ring at its start (2 to 8 s into a stream)
                    if (!slow && fill == startFill && life in 2_000_000_000L..8_000_000_000L && outputMs > 0) {
                        settledBest = if (settledBest < 0) outputMs else minOf(settledBest, outputMs)
                        if (bestOutMs < 0 || settledBest < bestOutMs) bestOutMs = settledBest
                    }
                    // MM-P147: a mic opened or closed (Sing, Beatbox, the delay test, Mouth control, a take). Once it has closed
                    // and a second and a half has passed, the output must be back on the fast path and near its best
                    if (MicWatch.changes != micSeen) { micSeen = MicWatch.changes; micCheckAt = now + 1_500_000_000L; slowTries = 0; openRetries = 0 }
                    if (micCheckAt != 0L && now >= micCheckAt && MicWatch.open == 0) {
                        micCheckAt = 0L
                        if (slow) { Log.i("MessAudio", "slow path after the mic closed, opening again"); quickReopen = true; openRetries = 0; why = 3; break }
                        if (bestOutMs > 0 && outputMs > bestOutMs + 15 && fill == startFill && driftReopens < 6) {
                            Log.i("MessAudio", "out ${"%.0f".format(outputMs)} ms after the mic closed, best ${"%.0f".format(bestOutMs)}: opening again")
                            driftReopens++; why = 4; break
                        }
                    }
                    if (n % 1024 == 0) {
                        loadPeak = peak; peak = 0.0
                        // read by the phone test (tools/phone-test.sh): keep the same words as the old path's line (new ones go after)
                        logLater(logAAudio)
                    }
                }
            }
        } finally {
            try { NativeOut.close() } catch (_: Throwable) {}
            if (hint != null) try { HintCompat.close(hint) } catch (_: Throwable) {}
        }
        if (why == 2) Log.i("MessAudio", "AAudio stream ended, opening it again")
        return why
    }

    private fun loopTrack() {
        path = "AudioTrack"
        outputMs = -1.0
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, burst * 8 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            running = false
            return
        }
        fastPath = if (Build.VERSION.SDK_INT >= 26) (if (track.performanceMode == AudioTrack.PERFORMANCE_MODE_LOW_LATENCY) "yes" else "no, Android chose the slower path") else "not on this phone"
        slowNow = Build.VERSION.SDK_INT >= 26 && track.performanceMode != AudioTrack.PERFORMANCE_MODE_LOW_LATENCY
        var size = track.setBufferSizeInFrames(burst * 3)
        if (size <= 0) size = track.bufferSizeInFrames
        val startSize = size
        bufferFrames = size
        // MM-P201: the recording clock goes by the track's own timestamp once it has one, by the buffer before
        fun trackLatency() {
            val m = outputMs
            recClock = if (m > 0) "measured (timestamps)" else "buffers only (no timestamps yet)"
            engine.setLatencyFrames(if (m > 0 && m < 200) (m * rate / 1000).toInt() else size + burst)
        }
        trackLatency()
        val buf = FloatArray(burst * 2)
        val ts = AudioTimestamp()
        var written = 0L
        var seen = track.underrunCount
        var lastClick = System.nanoTime()
        var n = 0
        val budget = burst * 1e9 / rate
        val hint = hintSession(budget.toLong())
        startedNanos = System.nanoTime()
        track.play()
        try {
            var peak = 0.0
            while (running) {
                val t0 = System.nanoTime()
                engine.render(buf, burst)
                val took = System.nanoTime() - t0
                val load = took / budget
                loadAvg += (load - loadAvg) * .01
                if (load > peak) peak = load
                if (hint != null) try { HintCompat.report(hint, took.coerceAtLeast(1L)) } catch (_: Throwable) {}
                if (load > 1.5) noteLong(t0, load)
                track.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
                written += burst
                if (++n % 64 == 0) {
                    val u = track.underrunCount
                    underruns = u
                    val now = System.nanoTime()
                    if (u > seen) repeat(minOf(u - seen, 64)) { clickAt[clickN and 63] = now; clickN++ }
                    if (u > seen && size < track.bufferCapacityInFrames && size < startSize + burst * growCap) {
                        val g = track.setBufferSizeInFrames(size + burst)
                        if (g > 0) { size = g; grown++; growVoices = maxOf(growVoices, engine.activeVoices()) }
                        bufferFrames = size
                        trackLatency()
                    }
                    if (size > startSize + burst * growCap) { val s2 = track.setBufferSizeInFrames(startSize + burst * growCap); if (s2 > 0) { size = s2; bufferFrames = size; trackLatency() } }
                    if (u > seen) lastClick = now
                    else if (size > startSize && now - lastClick > 10_000_000_000L) {
                        // ten clean seconds: give one burst back, so a click does not cost lag for long (Nov 18: 60 s let it creep)
                        val s = track.setBufferSizeInFrames(size - burst)
                        if (s > 0) { size = s; shrunk++ }
                        bufferFrames = size
                        trackLatency()
                        lastClick = now
                    }
                    seen = u
                    // how long until what we just wrote is heard, from the track's own timestamp
                    if (track.getTimestamp(ts) && ts.framePosition > 0) {
                        val behind = written - ts.framePosition - (now - ts.nanoTime) * rate / 1e9
                        val m = behind * 1000.0 / rate
                        if (m in 0.0..2000.0) { outputMs = if (outputMs < 0) m else outputMs + (m - outputMs) * .2; trackLatency() }
                    }
                    if (n % 1024 == 0) {
                        loadPeak = peak; peak = 0.0
                        // read by the phone test (tools/phone-test.sh) to report clicks, load and lag (written on the main thread)
                        logLater(logTrack)
                    }
                }
            }
        } finally {
            try { track.pause(); track.flush(); track.stop() } catch (_: Exception) {}
            track.release()
            if (hint != null) try { HintCompat.close(hint) } catch (_: Throwable) {}
        }
    }

    private fun noteLong(t0: Long, load: Double) {
        val i = lbCount and 15
        lbAt[i] = t0
        lbLoad[i] = load.toFloat()
        lbVoices[i] = engine.activeVoices()
        var f = 0
        if (Library.decoding() > 0) f = f or 1
        if (t0 - lastSlowFrameNanos < 100_000_000L) f = f or 2
        if (t0 - startedNanos < 60_000_000_000L) f = f or 4
        // Nov 21 (L6): a throw effect (stutter, tape stop...) was on: is it the one making long blocks
        if (try { engine.fxActive() } catch (_: Throwable) { false }) f = f or 8
        lbFlags[i] = f
        lbCount++
    }

    private fun hintSession(budgetNanos: Long): Any? {
        if (ctx == null || Build.VERSION.SDK_INT < 31) { cpuHint = "not on this phone"; return null }
        return try {
            HintCompat.create(ctx, Process.myTid(), budgetNanos).also { cpuHint = if (it != null) "on" else "not on this phone" }
        } catch (_: Throwable) { cpuHint = "not on this phone"; null }
    }
}

/**
 * The AAudio output (app/src/main/cpp/mmaudio.c). ok is false when the library is missing (a 32-bit-only build, the
 * big test on a computer), and the old path is used.
 */
object NativeOut {
    val ok: Boolean = try { System.loadLibrary("mmaudio"); true } catch (_: Throwable) { false }
    external fun open(rate: Int, fill: Int): Int
    external fun write(buf: FloatArray, frames: Int, rate: Int): Int
    external fun setFill(fill: Int)
    external fun clicks(): Int
    external fun behind(now: Long, rate: Int): Long
    external fun mode(): String
    external fun deviceBuffer(): Int
    /** MM-P202: AAudio's own buffer in frames (the writer thread only); returns what it took, -1 when closed. */
    external fun setDeviceBuffer(frames: Int): Int
    /** MM-P119: the output's device id (0 when closed), to tell headphones from the speaker. */
    external fun deviceId(): Int
    /** MM-P147: the delay's parts in frames (see mmaudio.c; 13 longs since MM-P202); 0 when filled, -1 when closed. */
    external fun parts(now: Long, rate: Int, out: LongArray): Int
    external fun close()
}

/**
 * MM-P147: every mic opening and closing in the app (Mouth control, Sing and Beatbox on AudioRecord; the delay test and
 * live play on AAudio), so the output can check it is still on the fast path once the mic lets go, and the notes can say
 * which mic ran how.
 */
object MicWatch {
    // Dec 19 review: atomic, since mics open and close on several threads at once (++ on a volatile can lose one)
    private val openN = java.util.concurrent.atomic.AtomicInteger(0)
    private val changesN = java.util.concurrent.atomic.AtomicInteger(0)
    private val countN = java.util.concurrent.atomic.AtomicInteger(0)
    /** Mics open right now. */
    val open: Int get() = openN.get()
    /** Openings plus closings so far. */
    val changes: Int get() = changesN.get()
    @Volatile private var last = "none opened yet"
    private val count: Int get() = countN.get()

    fun opened(how: String) { openN.incrementAndGet(); changesN.incrementAndGet(); countN.incrementAndGet(); last = how }
    fun closed() { openN.updateAndGet { if (it > 0) it - 1 else 0 }; changesN.incrementAndGet() }
    fun text(): String = "$last, opened $count times, ${if (open > 0) "open now" else "closed now"}"
}

/** PerformanceHintManager lives on Android 12 and up; kept in its own object so older phones never load it. */
@androidx.annotation.RequiresApi(31)
private object HintCompat {
    fun create(ctx: Context, tid: Int, target: Long): Any? =
        ctx.getSystemService(android.os.PerformanceHintManager::class.java)?.createHintSession(intArrayOf(tid), target)
    fun report(h: Any, nanos: Long) = (h as android.os.PerformanceHintManager.Session).reportActualWorkDuration(nanos)
    fun close(h: Any) = (h as android.os.PerformanceHintManager.Session).close()
}
