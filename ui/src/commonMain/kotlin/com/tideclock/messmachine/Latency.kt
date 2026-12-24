package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.platform.Settings

/**
 * MM-P201 (Dec 23): recordings use the real delay. What the app has measured about its own delay, kept between runs, and
 * what each recording lines up by:
 *
 *  - The Latency sheet's speaker test (app to speaker, timed by the mic's own clock) is saved per output route
 *    (speaker, wired, usb, bluetooth), so the pool uses it after a restart instead of a fixed guess.
 *  - The pool lines a take up by, in order: Unplay finding the beat in it (LiveRoom), the speaker test saved for the route
 *    playing now, the output delay the phone's own clock gives this stream (AudioOut.outputMs), and only when none of
 *    those exist, the app's buffers, said plainly as a guess. A live take (Hear me live on) goes by the delay test first.
 *  - Rec trim: how much earlier than its touch event a hit is written (the touch screen's own delay, which no clock in
 *    the app can see, and how you play against what you hear). Tap along offers it: its result minus the measured
 *    output delay. It moves every played hit's time (Engine.touchLeadNanos), not the playhead.
 *
 * Rec hits and the playhead themselves go by the measured output delay inside the Android output (AudioOut.latency).
 */
class Latency(private val s: AppState, private val prefs: Settings) {

    /** Rec trim in ms (hits are written this much earlier than their touch arrived), -50 to 100. Remembered. */
    var trimMs by mutableIntStateOf(prefs.getInt("recTrimMs", 0).coerceIn(TRIM_MIN, TRIM_MAX))
        private set

    /** The route the last speaker test ran on, and its number, for the sheet ("" and -1 before one). */
    var lastSpeakerRoute by mutableStateOf("")
        private set

    init { s.engine.touchLeadNanos = trimMs * 1_000_000L }

    fun setTrim(ms: Int) {
        trimMs = ms.coerceIn(TRIM_MIN, TRIM_MAX)
        s.engine.touchLeadNanos = trimMs * 1_000_000L
        prefs.edit().putInt("recTrimMs", trimMs).apply()
        s.notes.trail("rec trim $trimMs ms")
    }

    /**
     * What tap along says the trim should be: tap along (tap to heard click) minus the output delay the app measures (or
     * its buffers when the phone gives no clock), so what is left is the touch and your own timing. null before a run.
     */
    fun suggestedTrim(): Int? {
        val along = s.tapAlongMs
        if (along < 0) return null
        val out = s.audio.outputMs.takeIf { it > 0 } ?: s.audio.ms(s.audio.bufferFrames)
        return kotlin.math.round(along - out).toInt().coerceIn(TRIM_MIN, TRIM_MAX)
    }

    /** The output route right now ("speaker", "wired", "usb", "bluetooth"; "" where the platform cannot say). */
    fun route(): String = s.vocal.route()

    /** The speaker test saved for [route], in ms, or -1 when it has never run there. */
    fun speakerMsFor(route: String): Double = prefs.getFloat("speakerMs.$route", -1f).toDouble()

    /** The speaker test finished: keep it for the route it ran on (a failed run keeps the last good one). */
    fun speakerDone(ms: Double) {
        val r = route()
        lastSpeakerRoute = r
        if (ms > 0) prefs.edit().putFloat("speakerMs.$r", ms.toFloat()).apply()
    }

    /** How a recording was lined up: the delay in ms, and the words for its line ("" when nothing better than a guess). */
    class Delay(val ms: Int, val how: String, val measured: Boolean)

    /**
     * MM-P201: the delay the pool lines a take up by when Unplay cannot find the beat in it. [live] is a take from the live
     * mic (Hear me live), which goes by the delay test's round trip first (the mic's own part is in that take too).
     */
    fun poolDelay(live: Boolean): Delay {
        val r = route()
        val where = routeWord(r)
        if (live) s.vocal.testMs.takeIf { it >= 0f }?.let { return Delay(kotlin.math.round(it).toInt(), "your delay test", true) }
        speakerMsFor(r).takeIf { it > 0 }?.let { return Delay(kotlin.math.round(it).toInt(), "the speaker test$where", true) }
        s.audio.outputMs.takeIf { it > 0 }?.let { return Delay(kotlin.math.round(it).toInt(), "the phone's own clock (run the speaker test in Latency to check it)", true) }
        val buf = kotlin.math.round(s.audio.ms(s.audio.bufferFrames)).toInt().coerceAtLeast(10)
        return Delay(buf, "a guess (nothing measured yet: run the speaker test in Latency)", false)
    }

    private fun routeWord(r: String): String = when (r) {
        "speaker" -> " on the speaker"
        "wired" -> " on wired headphones"
        "usb" -> " on USB headphones"
        "bluetooth" -> " on Bluetooth"
        else -> ""
    }

    /**
     * MM-P201: where a counted take's first beat really is, in take samples to drop from its front (negative: quiet to add),
     * before it is cut to whole beats. [ride] is a count that rode the playing loop (the take starts on the bar line you
     * heard, which the engine rendered [latencyAtStart] frames before); otherwise the count ran on its own and the take
     * starts on the downbeat as rendered, which you heard one output delay later. When Unplay found the app's sound in
     * the take ([matched], take[n] is about the copy at n + [delay]) that says exactly where the bar line landed;
     * otherwise the measured delay does. Kept within 300 ms.
     */
    fun countedShift(ride: Boolean, latencyAtStart: Int, engRate: Int, takeRate: Int, matched: Boolean, delay: Int): Int {
        val lat = (latencyAtStart.toLong() * takeRate / maxOf(1, engRate)).toInt()
        val barInCopy = if (ride) -lat else 0
        val shift = if (matched) barInCopy - delay else (if (ride) 0 else lat)
        val cap = takeRate * 3 / 10
        return shift.coerceIn(-cap, cap)
    }

    /** One line for the Latency sheet and the notes: the trim, what the speaker tests saved, and the recording clock. */
    fun line(): String = lines().joinToString("; ")

    /** Fix list E4: the same as three short readouts (the Latency sheet shows one a line, no sentence to read). */
    fun lines(): List<String> {
        val saved = ROUTES.mapNotNull { r -> speakerMsFor(r).takeIf { it > 0 }?.let { "$r ${it.toInt()} ms" } }
        val clock = (s.audio as? com.tideclock.messmachine.platform.AudioChain)?.recClock?.takeIf { it.isNotEmpty() } ?: "buffers"
        val k = s.engine.hitLog.gridCount()
        val off = s.engine.hitLog.gridOffset()
        val grid = if (k == 0 || off.isNaN()) "no hits played over the loop yet" else "last $k hits over the loop land ${kotlin.math.round(off * 60000.0 / maxOf(20, s.project.bpm) / 4).toInt()} ms from the 16ths (middle, late is plus)"
        return listOf("Rec goes by $clock, trim $trimMs ms", grid, "speaker tests kept: " + (if (saved.isEmpty()) "none" else saved.joinToString(", ")))
    }

    companion object {
        /** A take with its front moved: [n] samples dropped (or, below 0, that much quiet added before it). */
        fun shiftFront(take: com.tideclock.messmachine.engine.Sample, n: Int): com.tideclock.messmachine.engine.Sample {
            if (n == 0) return take
            val d = take.data
            val out = if (n > 0) d.copyOfRange(minOf(n, d.size), d.size) else FloatArray(d.size - n).also { d.copyInto(it, -n) }
            return com.tideclock.messmachine.engine.Sample(take.key, out, take.rate)
        }
        const val TRIM_MIN = -50
        const val TRIM_MAX = 100
        val ROUTES = listOf("speaker", "wired", "usb", "bluetooth")
    }
}
