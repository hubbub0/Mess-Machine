package com.tideclock.messmachine

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import com.tideclock.messmachine.engine.MouthTracker


/**
 * The mic for mouth control: 16 kHz, read 8 ms at a time on its own thread into a [MouthTracker]. It keeps nothing:
 * no audio is stored or sent anywhere, only the two numbers the tracker makes.
 */
class MouthMic : com.tideclock.messmachine.platform.MouthIn {
    override val tracker = MouthTracker(16000)
    @Volatile override var running = false
        private set
    private var th: Thread? = null
    @Volatile private var session = 0
    /** MM-P114: the tuner's raw samples (see MouthIn.listen). */
    @Volatile override var listen: ((FloatArray, Int) -> Unit)? = null

    /** Open the mic (permission already granted); false when it would not open. */
    @SuppressLint("MissingPermission")
    override fun start(): Boolean {
        if (running) return true
        // a reader still closing from the last opening lets go first (stop() normally waited already)
        th?.let { t -> if (t.isAlive && t !== Thread.currentThread()) try { t.join(250) } catch (_: InterruptedException) { Thread.currentThread().interrupt() } }
        val rate = tracker.rate
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        fun open(src: Int): AudioRecord? = try {
            AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 2048))
                .let { r -> if (r.state == AudioRecord.STATE_INITIALIZED) r else { r.release(); null } }
        } catch (_: Exception) { null }
        // voice recognition: the phone's clean voice mic (no loudness evening-out, which would flatten the level)
        val rec = open(MediaRecorder.AudioSource.VOICE_RECOGNITION) ?: open(MediaRecorder.AudioSource.MIC) ?: return false
        // where the phone has one, the echo canceller takes some of the music back out of what the mic hears
        val aec = try { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.also { it.enabled = true } else null } catch (_: Exception) { null }
        tracker.reset()
        tracker.inputMs = -1f
        // MM-P147: the output checks its fast path once this lets go; the notes say how the mic ran
        MicWatch.opened("AudioRecord ${rate / 1000} kHz " + (if (rec.audioSource == MediaRecorder.AudioSource.VOICE_RECOGNITION) "voice recognition" else "plain mic") + ", echo canceller " + (if (aec != null) "on" else "off"))
        running = true
        // Dec 19: each opening has its own number, so a thread still closing from the last one (Sing handing the mic to
        // Mouth control, say) never keeps reading or switches the new one off
        val me = ++session
        th = Thread({
            val sb = ShortArray(128)
            val fb = FloatArray(128)
            // MM-P144: when each sample reached the mic, from the mic's own timestamps, on the engine's clock, so a sung
            // note is written where it was sung
            val ts = android.media.AudioTimestamp()
            val toEngine = System.nanoTime() - com.tideclock.messmachine.engine.nanoTime()
            var got = 0L
            var tsPos = -1L; var tsNanos = 0L
            var reads = 0
            try {
                rec.startRecording()
                while (running && session == me) {
                    val n = rec.read(sb, 0, sb.size)
                    if (n < 0) break
                    for (i in 0 until n) fb[i] = sb[i] / 32768f
                    if (reads++ % 16 == 0) try {
                        if (rec.getTimestamp(ts, android.media.AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS && ts.framePosition > 0) { tsPos = ts.framePosition; tsNanos = ts.nanoTime }
                    } catch (_: Exception) {}
                    if (n > 0) {
                        if (tsPos > 0) {
                            val first = tsNanos + ((got - tsPos) * 1e9 / rate).toLong()
                            val newest = first + ((n - 1) * 1e9 / rate).toLong()
                            val age = (System.nanoTime() - newest) / 1e6
                            if (age in 0.0..1000.0) tracker.inputMs = if (tracker.inputMs < 0) age.toFloat() else tracker.inputMs + (age.toFloat() - tracker.inputMs) * .05f
                            tracker.feedAt(fb, 0, n, first - toEngine)
                        } else tracker.feed(fb, 0, n)
                        listen?.invoke(fb, n)
                        got += n
                    }
                }
                rec.stop()
            } catch (_: Exception) {}
            try { aec?.release() } catch (_: Exception) {}
            rec.release()
            MicWatch.closed()
            if (session == me) running = false
        }, "mess-mouth").also { it.priority = Thread.MAX_PRIORITY; it.start() }
        return true
    }

    /**
     * Dec 19 review: stop, and wait (a read of 8 ms and a release, at most a quarter second) for the reader to let go of
     * the mic, so whoever opens it next (Sing to Beatbox, the tuner to a take) never finds it still held.
     */
    override fun stop() {
        running = false
        val t = th ?: return
        if (t !== Thread.currentThread()) try { t.join(250) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }
}
