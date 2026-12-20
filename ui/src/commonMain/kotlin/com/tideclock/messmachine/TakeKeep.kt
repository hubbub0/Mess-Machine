package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.DryRoom
import com.tideclock.messmachine.engine.Pedals
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.engine.Unplay
import com.tideclock.messmachine.engine.Vox
import com.tideclock.messmachine.engine.Wav
import com.tideclock.messmachine.platform.MFile
import com.tideclock.messmachine.platform.fmt
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin

/**
 * MM-P158 and MM-P159 (Dec 19, Tyler: "unplay to me it seems like would be something that was kind of in sample"): every
 * mic take keeps two things beside it, so Clean (Unplay) and Dry room can be done, undone and redone from its Sample
 * sheet at any time:
 *
 *  - the untouched take, as the mic heard it (a 16-bit WAV, the take's own size), and
 *  - a copy of what the app played while it recorded, for Unplay (16 kHz, 8-bit mu-law: about 1 MB a minute).
 *
 * A take and its versions (Clean on or off, Dry room on or off) are one family in `takes/<id>/`. Each version is an
 * ordinary Workbench sound; a version made once is reused when you switch back to it, so switching never piles up
 * copies. The family's files go when the last of its sounds leaves the Workbench (any way it leaves: [sweep]).
 * [Recipe] is what was done to the take after the mic (trim, fit to the beat, the pool's cut, the pedals or Vox), so a
 * new version is made the same way. Kids takes are not kept.
 */
class TakeKeep(private val s: AppState, plat: com.tideclock.messmachine.platform.Platform) {
    private val main = plat.main
    private val worker = plat.worker
    private val dir = MFile(plat.filesDir.trimEnd('/') + "/takes")

    /** What was done to the take after the mic, so a new version is made the same way. */
    class Recipe(
        val trim: Boolean = false,
        /** A counted take is cut to whole beats at this tempo (0: not cut). */
        val fitBpm: Double = 0.0,
        /** "pedals", "vox" or "" (none). */
        val chain: String = "",
        val on: List<String> = emptyList(),
        val knobs: Map<String, FloatArray> = emptyMap(),
        val bpm: Int = 120, val root: Int = 0, val scale: String = "Minor",
        /** The pool's loop: [cutLen] samples from [cutStart], its tail folded round (0: not the pool's). */
        val cutStart: Int = 0, val cutLen: Int = 0,
    ) {
        fun line(): String = listOf(
            "trim=" + (if (trim) 1 else 0), "fit=$fitBpm", "chain=$chain", "on=" + on.joinToString(","),
            "kn=" + knobs.entries.joinToString(";") { (k, v) -> k + ":" + v.joinToString(",") },
            "bpm=$bpm", "root=$root", "scale=$scale", "cut=$cutStart,$cutLen",
        ).joinToString("|")

        companion object {
            fun parse(t: String): Recipe {
                val m = t.split("|").associate { it.substringBefore("=") to it.substringAfter("=", "") }
                val kn = HashMap<String, FloatArray>()
                for (p in (m["kn"] ?: "").split(";")) { val id = p.substringBefore(":"); if (id.isNotEmpty()) kn[id] = p.substringAfter(":").split(",").mapNotNull { it.toFloatOrNull() }.toFloatArray() }
                val cut = (m["cut"] ?: "0,0").split(",")
                return Recipe(m["trim"] == "1", m["fit"]?.toDoubleOrNull() ?: 0.0, m["chain"] ?: "", (m["on"] ?: "").split(",").filter { it.isNotEmpty() }, kn,
                    m["bpm"]?.toIntOrNull() ?: 120, m["root"]?.toIntOrNull() ?: 0, m["scale"] ?: "Minor",
                    cut.getOrNull(0)?.toIntOrNull() ?: 0, cut.getOrNull(1)?.toIntOrNull() ?: 0)
            }
        }
    }

    /** One take and its versions: [variants] maps the version's switches ([CLEAN], [DRY]) to its Workbench key. */
    class Fam(val id: String, val title: String, val bpm: Double, val beats: Int, val recipe: Recipe, val variants: MutableMap<Int, String>) {
        /** Dec 19 review: set by [sweep] when the family's files are going, so a redo in flight never brings it back. */
        @kotlin.concurrent.Volatile var gone = false
        fun flagsOf(key: String): Int? = variants.entries.firstOrNull { it.value == key }?.key
        fun text(): String = "title=$title\nbpm=$bpm\nbeats=$beats\nrecipe=${recipe.line()}\n" + variants.entries.joinToString("") { "v${it.key}=${it.value}\n" }
    }

    /** Main thread only: each kept take's Workbench key to its family. */
    private val fams = HashMap<String, Fam>()
    /** Bumped when a family changes, so a Sample sheet showing one redraws. */
    var famV by mutableIntStateOf(0)
        private set

    init {
        worker.execute {
            val got = try { readAll() } catch (_: Throwable) { emptyList() }
            main.post { for (f in got) for (k in f.variants.values) fams[k] = f; famV++; sweep() }
        }
    }

    /** The switches a kept take was made with ([CLEAN], [DRY]), or null when it is not a kept mic take. Main thread. */
    fun flags(key: String): Int? = fams[key]?.flagsOf(key)

    private fun famDir(id: String) = MFile(dir, id)

    private fun readAll(): List<Fam> {
        val ids = dir.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return ids.mapNotNull { d ->
            // Dec 19 review: a folder with no meta.txt is a keep that failed half way: it can never be used, so it goes
            if (!MFile(d, "meta.txt").exists()) { try { d.listFiles()?.forEach { it.delete() }; d.delete() } catch (_: Throwable) {}; return@mapNotNull null }
            try {
                val m = MFile(d, "meta.txt").readText().lines().filter { "=" in it }.associate { it.substringBefore("=") to it.substringAfter("=") }
                val v = HashMap<Int, String>()
                for ((k, value) in m) if (k.startsWith("v")) k.drop(1).toIntOrNull()?.let { v[it] = value }
                Fam(d.name, m["title"] ?: "Mic take", m["bpm"]?.toDoubleOrNull() ?: 0.0, m["beats"]?.toIntOrNull() ?: 0, Recipe.parse(m["recipe"] ?: ""), v)
            } catch (_: Throwable) { null }
        }
    }

    private fun writeMeta(f: Fam) {
        val text = f.text()
        worker.execute { try { famDir(f.id).mkdirs(); MFile(famDir(f.id), "meta.txt").writeText(text) } catch (_: Throwable) {} }
    }

    /**
     * A new mic take is in the Workbench as [key]: keep its untouched take and the copy of what the app played beside
     * it. [flags] says what was done to it ([CLEAN] only when Unplay really took something out). Any thread (the take
     * path calls it on the worker, where the files are written).
     */
    fun adopt(key: String, raw: Sample, played: FloatArray, playedRate: Int, flags: Int, recipe: Recipe, title: String, bpm: Double, beats: Int) {
        val id = "t" + s.nanoTime().toString(36) + (key.hashCode() and 0xffff).toString(36)
        val d = famDir(id)
        try {
            d.mkdirs()
            MFile(d, "raw.wav").writeBytes(Wav.writeMono16(raw.data, raw.rate))
            if (played.isNotEmpty()) MFile(d, "played.mmu").writeBytes(packPlayed(played, playedRate))
            val f = Fam(id, title, bpm, beats, recipe, hashMapOf(flags to key))
            MFile(d, "meta.txt").writeText(f.text())
            main.post { fams[key] = f; famV++ }
        } catch (_: Throwable) {
            // Dec 19 review: a keep that failed part way leaves no folder behind (nothing would ever sweep it)
            try { d.listFiles()?.forEach { it.delete() }; d.delete() } catch (_: Throwable) {}
        }
    }

    /**
     * The Sample sheet's Clean (Unplay) and Dry room keys: switch [bit] ([CLEAN] or [DRY]) on the take [key]. The other
     * version goes on every pad and loop in its place (Undo brings it back); a version made before is reused. [after]
     * gets the key now showing. Main thread.
     */
    fun toggle(key: String, bit: Int, after: (String) -> Unit) {
        val f = fams[key] ?: run { s.say("This sound has no untouched take kept, so it cannot be redone."); return }
        if (s.busy != null) { s.say("One moment: still busy with the last job."); return }
        val now = f.flagsOf(key) ?: return
        val want = now xor bit
        val turningOn = want and bit != 0
        val have = f.variants[want]?.takeIf { s.bench.item(it) != null }
        if (have != null) { swap(key, have); after(have); s.say(sayOf(bit, turningOn, s.liveRoom.takeLine(have))); return }
        s.busy = if (bit == CLEAN) "Cleaning…" else "Drying the room…"
        val title = f.title + suffix(want)
        val bpm = f.bpm; val beats = f.beats; val r = f.recipe; val id = f.id
        worker.execute {
            val raw = try { Wav.read("raw", MFile(famDir(id), "raw.wav").readBytes()) } catch (_: Throwable) { null }
            val pf = MFile(famDir(id), "played.mmu")
            val played = try { if (pf.exists()) unpackPlayed(pf.readBytes()) else null } catch (_: Throwable) { null }
            if (raw == null) { main.post { s.busy = null; s.say("The untouched take is gone, so this cannot be redone.") }; return@execute }
            if (want and CLEAN != 0 && played == null) { main.post { s.busy = null; s.say("No copy of the app's sound was kept with this take, so Clean has nothing to take out.") }; return@execute }
            val made = try { render(raw, played?.first ?: FloatArray(0), played?.second ?: raw.rate, want, r) } catch (_: Throwable) { null }
            if (made == null) { main.post { s.busy = null; s.say("That take was too long to redo on this phone.") }; return@execute }
            if (made.flags != want) { main.post { s.busy = null; s.say(made.line) }; return@execute }
            // Dec 19 review: the take was tossed while this ran: its family is gone, so no new version is kept
            if (f.gone) { main.post { s.busy = null; s.say("That take was thrown away, so the new version was not kept.") }; return@execute }
            val nk = try { s.bench.addSample("mic", title, made.take, bpm, beats) } catch (_: Throwable) { "" }
            if (nk.isNotEmpty()) try { s.lib.load(nk) } catch (_: Throwable) {}
            s.liveRoom.rememberLine(nk, made.line)
            main.post {
                s.busy = null
                if (nk.isEmpty()) { s.say("The new version could not be saved."); return@post }
                if (f.gone) { s.bench.remove(nk); s.say("That take was thrown away, so the new version was not kept."); return@post }
                f.variants[want] = nk; fams[nk] = f; famV++
                writeMeta(f)
                s.notes.trail("take ${if (bit == CLEAN) "clean" else "dry room"} ${if (turningOn) "on" else "off"}")
                swap(key, nk)
                after(nk)
                s.say(sayOf(bit, turningOn, made.line))
            }
        }
    }

    private fun sayOf(bit: Int, on: Boolean, line: String?): String = when {
        bit == CLEAN && on -> line ?: "Clean (Unplay) on: the app's sound is out of this take."
        bit == CLEAN -> "Clean (Unplay) off: the app's sound is back in this take."
        on -> line ?: "Dry room on."
        else -> "Dry room off: the room is back in this take."
    } + " Tap again to switch back."

    private fun suffix(flags: Int): String = when (flags) {
        CLEAN or DRY -> " (clean, dry room)"
        CLEAN -> " (clean)"
        DRY -> " (dry room)"
        else -> " (as heard)"
    }

    /** The other version takes this one's place on every pad and in every loop, with its trim and tune (Undo undoes it). */
    private fun swap(old: String, new: String) {
        if (s.project.kit.none { it == old } && s.project.pats.none { p -> p.steps.containsKey(old) || p.notes.containsKey(old) }) return
        s.edit { replaceSound(old, new) }
        s.soundsArrived()
    }

    /**
     * Families none of whose sounds are left in the Workbench: their files go. Main thread (the files are deleted on the
     * worker). Runs at start and whenever a sound leaves the Workbench.
     */
    fun sweep() {
        val gone = fams.values.distinct().filter { f -> f.variants.values.none { s.bench.item(it) != null } }
        if (gone.isEmpty()) return
        for (f in gone) { f.gone = true; for (k in f.variants.values) fams.remove(k) }
        famV++
        val ids = gone.map { it.id }
        worker.execute { for (id in ids) try { val d = famDir(id); d.listFiles()?.forEach { it.delete() }; d.delete() } catch (_: Throwable) {} }
    }

    /** A take made again: the take, its line, and what really happened ([CLEAN] stays off when Unplay found nothing). */
    class Made(val take: Sample, val line: String, val flags: Int)

    /**
     * Make a version of an untouched take: Unplay, Dry room, then the take's own recipe. [pre]: Unplay already run on
     * [raw] with Clean as asked (the pool runs it first to line the take up), so it is not run twice. Worker.
     */
    fun render(raw: Sample, played: FloatArray, playedRate: Int, flags: Int, r: Recipe, pre: LiveRoom.Unplayed? = null): Made {
        var t = raw
        var got = 0
        val lines = ArrayList<String>()
        if (flags and CLEAN != 0) {
            val u = pre ?: s.liveRoom.unplay(raw, played, playedRate, false, true)
            lines.add(u.line)
            if (u.take !== raw) { t = u.take; got = got or CLEAN }
        }
        if (flags and DRY != 0) {
            val d = DryRoom.run(t)
            t = d.out; got = got or DRY
            lines.add(dryLine(d))
        }
        if (r.trim) t = s.bench.trimSilence(t) ?: t
        if (r.fitBpm > 0) t = Beat.fitTake(t, r.fitBpm).first
        val f = chainOf(r)
        t = if (r.cutLen > 0) poolLoop(t, r.cutStart, r.cutLen, f) else try { f(t) } catch (_: Throwable) { t }
        return Made(Sample("take", t.data, t.rate), lines.joinToString(" ").ifEmpty { "Clean (Unplay) is off for this take: the app's sound is still in it." }, got)
    }

    companion object {
        const val CLEAN = 1
        const val DRY = 2
        /** The copy of what the app played is kept at this rate (Unplay's subtraction reaches 8 kHz on a redo). */
        const val PLAYED_RATE = 16000

        /** One line on what Dry room did. */
        fun dryLine(d: DryRoom.Result): String {
            val hum = when {
                d.quietSec <= 0 -> ""
                d.fromStart -> "the room's hum learned from the quiet before you played and taken out"
                else -> "the room's hum learned from the take's quietest moments and taken out"
            }
            val echo = if (d.rt60 > 0) "the echo shortened (the room rang about ${fmt(d.rt60, 1)} s)" else ""
            val both = listOf(hum, echo).filter { it.isNotEmpty() }
            return if (both.isEmpty()) "Dry room found no quiet and no echo to take out, so the take is as it was."
            else "Dry room: " + both.joinToString(", ") + "."
        }

        /** The pedals or Vox as a recipe says. */
        fun chainOf(r: Recipe): (Sample) -> Sample {
            val on = r.on.toSet()
            return when (r.chain) {
                "vox" -> { t -> if (on.isEmpty()) t else Vox.run(t, on, r.knobs, r.root, r.scale) }
                "pedals" -> { t -> if (on.none { it != "tuner" }) t else Pedals.run(t, on, r.knobs, r.bpm) }
                else -> { t -> t }
            }
        }

        /**
         * The pool's loop (MM-P140): [len] samples from [start] (zeros where the take did not reach), short fades at
         * the cut, through [f], the echoes and room that run past the end folded onto its start, kept under full scale.
         */
        fun poolLoop(src0: Sample, start: Int, len: Int, f: (Sample) -> Sample): Sample {
            val r = src0.rate
            val src = src0.data
            val seg = FloatArray(len) { val j = start + it; if (j in src.indices) src[j] else 0f }
            val fade = minOf(len / 4, r / 200)
            for (i in 0 until fade) { val g = i.toFloat() / fade; seg[i] *= g; seg[len - 1 - i] *= g }
            val wet = try { f(Sample("pool", seg, r)).data } catch (_: Throwable) { seg }
            val out = seg.copyOf()
            for (i in wet.indices) out[i % len] += if (i < len) wet[i] - seg[i] else wet[i]
            var peak = 0f
            for (v in out) peak = maxOf(peak, abs(v))
            if (peak > .98f) { val g = .98f / peak; for (i in out.indices) out[i] *= g }
            return Sample("live", out, r)
        }

        /** What the app played, small: low-passed, at 16 kHz, 8-bit mu-law ("MMU1", the rate, then a byte a sample). */
        fun packPlayed(x: FloatArray, rate: Int): ByteArray {
            val y = if (rate == PLAYED_RATE) x else Unplay.resample(lowpass(x, .45 * PLAYED_RATE / rate), rate, PLAYED_RATE)
            val b = ByteArray(8 + y.size)
            b[0] = 'M'.code.toByte(); b[1] = 'M'.code.toByte(); b[2] = 'U'.code.toByte(); b[3] = '1'.code.toByte()
            for (k in 0 until 4) b[4 + k] = (PLAYED_RATE shr (8 * k)).toByte()
            val l = ln(256.0)
            for (i in y.indices) {
                val v = y[i].coerceIn(-1f, 1f).toDouble()
                val m = ln(1 + 255 * abs(v)) / l
                b[8 + i] = round(if (v < 0) -m * 127 else m * 127).toInt().toByte()
            }
            return b
        }

        /** The copy back: its samples and their rate, or null when the bytes are not one. */
        fun unpackPlayed(b: ByteArray): Pair<FloatArray, Int>? {
            if (b.size < 8 || b[0] != 'M'.code.toByte() || b[2] != 'U'.code.toByte()) return null
            var rate = 0
            for (k in 0 until 4) rate = rate or ((b[4 + k].toInt() and 0xff) shl (8 * k))
            val out = FloatArray(b.size - 8) {
                val m = b[8 + it] / 127.0
                val v = (256.0.pow(abs(m)) - 1) / 255
                (if (m < 0) -v else v).toFloat()
            }
            return out to rate
        }

        /** A 33-tap windowed-sinc low-pass at [fc] (a fraction of the rate), so nothing folds down when it is shrunk. */
        fun lowpass(x: FloatArray, fc: Double): FloatArray {
            val taps = 33; val h = DoubleArray(taps); val mid = taps / 2
            var sum = 0.0
            for (i in 0 until taps) {
                val k = i - mid
                val sinc = if (k == 0) 2 * fc else sin(2 * PI * fc * k) / (PI * k)
                h[i] = sinc * (.5 - .5 * cos(2 * PI * i / (taps - 1))); sum += h[i]
            }
            for (i in 0 until taps) h[i] /= sum
            return FloatArray(x.size) { n ->
                var a = 0.0
                for (i in 0 until taps) { val j = n + i - mid; if (j >= 0 && j < x.size) a += x[j] * h[i] }
                a.toFloat()
            }
        }
    }
}
