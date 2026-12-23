package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.KeyFinder
import com.tideclock.messmachine.engine.TunerHold
import com.tideclock.messmachine.engine.Tuner
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * MM-P166 (Dec 22, Tyler: "when any kind of sample is happening... a temporary bar can come up... pulse to the tempo of
 * the song... show if it is peaking... what note is being played... with the algorithm of the tuner in the pedal
 * section, and then if it does develop a key scale... show that as well, and then that should fold down once the
 * recording is done and be accessible... in the sample screen"): the recording strip's ears.
 *
 * While a take records onto a pad (or into the first empty one, or Auto sample), the mic's samples come here on the mic
 * thread ([Bench.listen]): the level (for the meter), the peak (a clip, at 98% of full scale or more, holds the meter red
 * for about a third of a second), the note it hears through the Pedal Station tuner's reader ([Tuner], held the same way),
 * and a tally of the notes it held, matched against the key shapes KeyFinder uses once at least four different notes have
 * held for 1.2 seconds in all. The Live tab's own takes keep their own meters (they own the mic's listener).
 *
 * When the take ends, what was heard (the key, the peak, the notes in the order they came) is kept with the sound (the
 * last 80, on the phone) and the Sample sheet shows it. The strip itself is ui/TakeStripUi.kt.
 *
 * One owner line in AppState (`val takeStrip`), [begin] where a pad take starts, [end] and [keep] where it lands.
 */
class TakeStrip internal constructor(private val s: AppState, plat: com.tideclock.messmachine.platform.Platform) {
    private val main = plat.main
    private val prefs = plat.settings

    /** What one take heard. */
    class Heard(val key: String, val peakDb: Float, val clipped: Boolean, val notes: List<Int>)

    /** A pad take is being listened to now. */
    var listening by mutableStateOf(false)
        private set

    /** The strip shows: a pad take records, or counts in (not the Live tab's takes, not Kids mode). */
    val shows: Boolean get() = !s.kidsMode && !s.liveRoom.claims() && ((s.micOn && listening) || (s.beat.takePad >= 0 && s.beat.counting))

    /**
     * Fix list D12: the strip is on screen (the Pads page, not the Face, not Step mode). Then it takes the old recording
     * and count-in banners' place at the top of the page and they do not show, so the count is never shown twice; on any
     * other page the banners show as before.
     */
    val onPads: Boolean get() = shows && s.tab == Tab.Pads && !s.face.on && !s.stepMode

    // written on the mic thread, read by the strip while it draws
    /** The mic's level now, 0..1 (about -50 dB to -6 dB). */
    @Volatile var level = 0f
        private set
    /** Mic chunks left with the meter held red after a clip. */
    @Volatile var clipHold = 0
        private set
    /** The loudest sample of this take so far (0..1). */
    @Volatile var peak = 0f
        private set
    /** The key heard so far ("E minor"), or "" until it is clear. */
    @Volatile var key = ""
        private set
    @Volatile private var clipped = false

    private val tuner = Tuner(RATE)
    /** The note the tuner holds (a MIDI number, -1 before any), and whether it is sounding now. */
    val hold: TunerHold get() = tuner.hold

    private val chroma = DoubleArray(12)
    private val noteRing = IntArray(MAX_NOTES)
    @Volatile private var noteCount = 0
    private var lastNote = -1
    private var chunks = 0

    /** A pad take starts: listen to it. */
    fun begin() {
        level = 0f; clipHold = 0; peak = 0f; key = ""; clipped = false
        tuner.reset(); chroma.fill(0.0); noteCount = 0; lastNote = -1; chunks = 0
        listening = true
        s.bench.listen { x -> hear(x) }
    }

    /** Mic thread: one chunk of the take (public so a test can feed it). */
    fun hear(x: FloatArray) {
        val n = x.size
        if (n == 0) return
        var e = 0.0; var pk = 0f
        for (v in x) { e += v * v.toDouble(); val a = abs(v); if (a > pk) pk = a }
        val rms = sqrt(e / n)
        val l = ((20 * log10(maxOf(1e-5, rms)) + 50) / 44).toFloat().coerceIn(0f, 1f)
        level += (l - level) * (if (l > level) .6f else .25f)
        if (pk > peak) peak = pk
        if (pk >= CLIP) { clipHold = 8; clipped = true } else if (clipHold > 0) clipHold--
        tuner.feed(x, 0, n)
        val h = tuner.hold
        if (h.sounding && h.note >= 0) {
            chroma[((h.note % 12) + 12) % 12] += n.toDouble() / RATE
            if (h.note != lastNote) {
                lastNote = h.note
                noteRing[noteCount % MAX_NOTES] = h.note
                noteCount++
            }
        } else if (!h.sounding) lastNote = -1
        if (++chunks % 8 == 0) findKey()
    }

    /** Mic thread, every few chunks: a key once enough different notes have held. */
    private fun findKey() {
        var all = 0.0; var kinds = 0
        for (v in chroma) { all += v; if (v >= .08) kinds++ }
        if (kinds < 4 || all < 1.2) return
        val c = DoubleArray(12) { chroma[it] / all }
        val best = KeyFinder.ranked(c)[0]
        if (best.match >= KEY_MATCH && best.ahead >= KEY_AHEAD) { val nm = best.name(); if (nm != key) key = nm }
    }

    /** The notes held so far, oldest first (the last [MAX_NOTES]). */
    fun notes(): List<Int> {
        val n = noteCount
        val from = maxOf(0, n - MAX_NOTES)
        return (from until n).map { noteRing[it % MAX_NOTES] }
    }

    /** The take ended (main thread): stop listening and say what it heard, or null when it was not listening. */
    fun end(): Heard? {
        if (!listening) return null
        listening = false
        s.bench.listen(null)
        val h = Heard(key, if (peak > 0f) (20 * log10(peak.toDouble())).toFloat() else -99f, clipped, notes())
        level = 0f; clipHold = 0
        return h
    }

    /** Keep what [heard] heard with the sound [soundKey] (any thread). The last 80 are kept on the phone. */
    fun keep(soundKey: String, heard: Heard?) {
        if (heard == null || heard.peakDb < -60f) return
        val row = heard.key + "|" + ((heard.peakDb * 10).toInt() / 10f) + "|" + (if (heard.clipped) 1 else 0) + "|" + heard.notes.joinToString(",")
        main.post {
            kept.remove(soundKey); kept[soundKey] = row
            while (kept.size > 80) kept.remove(kept.keys.first())
            prefs.edit().putString("takeHeard", kept.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
            keptV++
        }
    }

    /** Main thread only: sound key to what its take heard. */
    private val kept = LinkedHashMap<String, String>().also { m ->
        for (row in (prefs.getString("takeHeard", "") ?: "").split("\n")) { val k = row.substringBefore("\t"); if (k.isNotEmpty() && "\t" in row) m[k] = row.substringAfter("\t") }
    }
    /** Bumped when a take's line is kept, so the Sample sheet redraws. */
    var keptV by mutableIntStateOf(0)
        private set

    /** What [soundKey]'s take heard, for its Sample sheet, or null for a sound recorded before (or not by the mic). */
    fun heardLine(soundKey: String): String? {
        val row = kept[soundKey] ?: return null
        val f = row.split("|")
        if (f.size < 4) return null
        val key = f[0]; val db = f[1].toFloatOrNull() ?: return null; val clip = f[2] == "1"
        val notes = f[3].split(",").mapNotNull { it.toIntOrNull() }.map { TunerHold.name(it) }
        val keyWords = if (key.isNotEmpty()) "key $key" else "no clear key"
        val peakWords = if (clip) "peaked (clipped)" else "peak ${if (db <= -60f) "quiet" else "${kotlin.math.round(db).toInt()} dB"}"
        val noteWords = if (notes.isEmpty()) "no clear notes" else "notes " + notes.takeLast(12).joinToString(" ")
        return "Heard while recording: $keyWords · $peakWords · $noteWords"
    }

    companion object {
        /** Workbench records at 44.1 kHz. */
        const val RATE = 44100
        const val CLIP = .98f
        const val MAX_NOTES = 24
        /** Looser than KeyFinder's own (0.72, 0.08): a handful of held notes is less to go on than a whole sound. */
        const val KEY_MATCH = .65
        const val KEY_AHEAD = .05
    }
}
