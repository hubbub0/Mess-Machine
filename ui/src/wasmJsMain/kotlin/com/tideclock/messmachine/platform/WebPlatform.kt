package com.tideclock.messmachine.platform

import com.tideclock.messmachine.Bench
import com.tideclock.messmachine.NoteBook
import com.tideclock.messmachine.Packs
import com.tideclock.messmachine.cloud.CloudCache
import com.tideclock.messmachine.cloud.TokenStore
import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.Library
import com.tideclock.messmachine.engine.MouthTracker
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.engine.Wire
import com.tideclock.messmachine.engine.nanoTime

/*
 * The browser as a Platform (docs/WEB-CMP.md): the same AppState and screens as Android and the iPhone. Files live in
 * the page (IndexedDB behind it), settings in localStorage, the sound in an AudioWorklet fed from here.
 * Not on the web yet: the updater (a page is always the newest) and packs (none sent yet).
 */
class WebPlatform : Platform {
    override val device: Device = WebDevice
    override val settings: Settings = WebSettings()
    override val main: MainThread = WebMain
    override val worker: Worker = WebMain
    override val files: FileStore = WebFiles
    override val filesDir = "/files"
    override val cacheDir = "/cache"
    override fun audioOut(engine: Engine, rate: Int, burst: Int): AudioOut = WebAudioOut(engine, rate, burst)
    override fun bench(lib: Library): Bench = WebBench(lib)
    override fun notes(): NoteBook = WebNotes()
    override fun packs(lib: Library): Packs = WebPacks()
    /** Quick notes by voice: Claude's dictation inside an artifact, else the browser's own speech to text. */
    override fun speech(heard: (String) -> Unit, done: (text: String, problem: String?) -> Unit): SpeechIn = object : SpeechIn {
        override fun available() = jsSpeechOk()
        override fun start() = jsSpeechStart(heard, done)
        override fun stop() = jsSpeechStop()
        override fun cancel() = jsSpeechCancel()
    }
    override fun updater(): AppUpdater = object : AppUpdater {
        override val latest get() = current
        override val status = ""
        override val busy = false
        override var later = false
        override val current get() = jsBuild()
        override val ready = false
        override fun found(build: Int, url: String, size: Long) {}
        override fun check(quiet: Boolean, done: (String) -> Unit) { done("") }
        override fun allowed() = false
        override fun download(before: () -> Unit) {}
    }
    override fun mouthIn(): MouthIn = WebMouth()
    /** MM-P61 (Dec 9): What the FAQ's clips from voice/ beside the page, through an audio element. */
    override fun voice(): VoicePlayer = object : VoicePlayer {
        override fun play(file: String) = jsVoicePlay("voice/$file")
        override fun stop() = jsVoiceStop()
    }
}

/**
 * Mouth control (Nov 29): the live mic into the same tracker Android uses, pulled every 8 ms. Nothing is kept, only the
 * tracker's two numbers. Where the frame refuses the mic (Hubbub's game frame, a claude.ai artifact) it stops at once
 * and the app says so.
 */
class WebMouth : MouthIn {
    override val tracker = MouthTracker(jsMicRate())
    override var running = false
        private set
    private var timer = -1
    override fun start(): Boolean {
        if (running) return true
        tracker.reset()
        running = true
        jsMicStart { ok ->
            if (!ok || !running) { running = false; if (ok) jsMicStop(); return@jsMicStart }
            timer = jsInterval({
                val n = jsMicPull()
                if (n > 0) { val f = FloatArray(n) { jsF32(it) }; tracker.feed(f, 0, n) }
            }, 8)
        }
        return true
    }
    override fun stop() {
        running = false
        if (timer >= 0) { jsClearInterval(timer); timer = -1 }
        jsMicStop()
    }
}

/** Settings in localStorage, each value as text under "mess.<key>". */
class WebSettings(private val prefix: String = "mess.") : Settings {
    private fun k(key: String) = prefix + key
    private fun raw(key: String): String? = lsGet(k(key))
    override fun getBoolean(key: String, def: Boolean) = raw(key)?.let { it == "true" } ?: def
    override fun getInt(key: String, def: Int) = raw(key)?.toIntOrNull() ?: def
    override fun getFloat(key: String, def: Float) = raw(key)?.toFloatOrNull() ?: def
    override fun getString(key: String, def: String?) = raw(key) ?: def
    override fun getStringSet(key: String, def: Set<String>?): Set<String>? =
        raw(key)?.let { s -> if (s.isEmpty()) emptySet() else s.split('\u0001').toSet() } ?: def
    override fun edit(): Settings.Editor = object : Settings.Editor {
        val ch = ArrayList<() -> Unit>()
        override fun putBoolean(key: String, v: Boolean) = also { ch += { lsSet(k(key), v.toString()) } }
        override fun putInt(key: String, v: Int) = also { ch += { lsSet(k(key), v.toString()) } }
        override fun putFloat(key: String, v: Float) = also { ch += { lsSet(k(key), v.toString()) } }
        override fun putString(key: String, v: String?) = also { ch += { if (v == null) lsDel(k(key)) else lsSet(k(key), v) } }
        override fun putStringSet(key: String, v: Set<String>?) = also { ch += { if (v == null) lsDel(k(key)) else lsSet(k(key), v.joinToString("\u0001")) } }
        override fun remove(key: String) = also { ch += { lsDel(k(key)) } }
        override fun apply() { commit() }
        override fun commit(): Boolean { ch.forEach { it() }; return true }
    }
}

/** One thread in a browser page: "post" is a timer, a "worker" runs on the next turn of the same thread. */
object WebMain : MainThread, Worker {
    private val pending = HashMap<() -> Unit, MutableList<Int>>()
    private fun later(f: () -> Unit, ms: Int) {
        var id = 0
        id = jsTimeout({ pending[f]?.let { it.remove(id); if (it.isEmpty()) pending.remove(f) }; f() }, ms)
        pending.getOrPut(f) { ArrayList() } += id
    }
    override fun post(f: () -> Unit) = later(f, 0)
    override fun postDelayed(f: () -> Unit, ms: Long) = later(f, ms.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
    override fun cancel(f: () -> Unit) { pending.remove(f)?.forEach { jsClearTimeout(it) } }
    override fun execute(f: () -> Unit) = later(f, 0)
}

/** Files by path, kept by the page (memory now, IndexedDB behind it so they last). */
object WebFiles : FileStore {
    override fun exists(path: String) = jsHas(path) || jsIsDir(path)
    override fun isFile(path: String) = jsHas(path)
    override fun isDirectory(path: String) = jsIsDir(path)
    override fun readBytes(path: String): ByteArray = Web.read(path) ?: throw IllegalStateException("$path is not there")
    override fun writeBytes(path: String, b: ByteArray) = Web.write(path, b)
    override fun delete(path: String) = jsDel(path)
    override fun rename(from: String, to: String) = jsRename(from, to)
    override fun list(path: String): List<String>? = jsList(path)?.let { if (it.isEmpty()) emptyList() else it.split('\n') }
    override fun mkdirs(path: String) = jsMkdirs(path)
    override fun lastModified(path: String) = jsMtime(path).toLong()
    override fun length(path: String) = (Web.read(path)?.size ?: 0).toLong()
}

object WebDevice : Device {
    override val ownerBuild: Boolean get() = try { jsInHub() } catch (_: Throwable) { false }
    override fun readAsset(path: String): ByteArray = Web.read("asset:$path") ?: throw IllegalStateException("no asset $path")
    override val outputRate: Int? = 48000
    override val outputBurst: Int? = 256
    override fun uptimeMillis() = jsNow().toLong()
    override fun nowMillis() = jsDate().toLong()
    override fun nanoTime() = (jsNow() * 1_000_000.0).toLong()
    override val isTestRun = false
    /** Nov 29: the sound plays on its own thread, so it keeps going with the tab hidden; this puts it on the lock screen. */
    override fun backgroundPlay(on: Boolean) = jsBgPlay(on)
    override fun shareFile(f: MFile, mime: String, title: String, subject: Boolean) = jsDownload(f.path, mime, f.name)
    override fun shareText(text: String, title: String) = jsShareText(text)
    /** A blocked mic counts as yes: the Workbench records with the phone's recorder, quick notes use dictation. */
    override fun hasMicPermission() = jsMicOk() || jsMicBlocked()
    override fun screenDp(): Pair<Int, Int> = jsW() to jsH()
    override fun unmeteredNetwork() = true
    override fun clipboardText() = ""
    /** Paste link (Nov 29): the browser reads the clipboard once the person allows it; a frame that may not gives "". */
    override fun clipboardText(done: (String) -> Unit) = jsClipRead(done)
    override fun readUri(uri: String): ByteArray? = Web.read(uri)
    /** MM-ST3: only a Hubbub media link is fetched (the same rule as Android's readUri); the page keeps it under fetch:<n>. */
    override fun fetchLink(uri: String, done: (ByteArray?) -> Unit): Boolean {
        if (!uri.startsWith("https://universe-canon.netlify.app/media/med-")) return false
        jsFetchKeep(uri) { key -> done(if (key.isEmpty()) null else Web.read(key)) }
        return true
    }
    override fun displayName(uri: String) = uri.substringAfterLast('/')
    override val buildCode get() = jsBuild()
    override val buildVersion get() = "web ${jsBuild()}"
    override val gitSha get() = jsSha()
    override val siteHost = ""
    override fun describe() = jsInfo() + ", saves in " + jsStore()
    override fun speakerTest(engine: Engine, rate: Int, click: Sample): Pair<Double, String> = 0.0 to "On the web, use Tap along above: the speaker test needs the phone app."
    override fun writeZip(f: MFile, entries: List<Pair<String, ByteArray>>) = f.writeBytes(StoredZip.of(entries))
    override fun thread(name: String, f: () -> Unit) { jsTimeout(f, 0) }
    override fun lowWorker(name: String): Worker = WebMain
    override fun cloudTokens(): TokenStore = object : TokenStore {
        override fun load() = lsGet("mess.cloud.tokens")
        override fun save(json: String?) { if (json == null) lsDel("mess.cloud.tokens") else lsSet("mess.cloud.tokens", json) }
    }
    override fun cloudCache(): CloudCache = object : CloudCache {
        override fun load(name: String) = lsGet("mess.cloud.cache.$name")
        override fun save(name: String, json: String?) { if (json == null) lsDel("mess.cloud.cache.$name") else lsSet("mess.cloud.cache.$name", json) }
    }
}

/** A zip with every entry stored (no compression): enough for the stems export, with no zip library in the browser. */
object StoredZip {
    private val table = IntArray(256) { n -> var c = n; repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }; c }
    private fun crc(b: ByteArray): Int { var c = -1; for (x in b) c = table[(c xor x.toInt()) and 0xff] xor (c ushr 8); return c.inv() }
    fun of(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ArrayList<Byte>(); val central = ArrayList<Byte>()
        fun MutableList<Byte>.u16(v: Int) { add(v.toByte()); add((v shr 8).toByte()) }
        fun MutableList<Byte>.u32(v: Int) { u16(v and 0xffff); u16(v ushr 16) }
        for ((name, data) in entries) {
            val nb = name.encodeToByteArray(); val c = crc(data); val at = out.size
            out.u32(0x04034b50); out.u16(20); out.u16(0); out.u16(0); out.u16(0); out.u16(0x21)
            out.u32(c); out.u32(data.size); out.u32(data.size); out.u16(nb.size); out.u16(0); nb.forEach { out.add(it) }; data.forEach { out.add(it) }
            central.u32(0x02014b50); central.u16(20); central.u16(20); central.u16(0); central.u16(0); central.u16(0); central.u16(0x21)
            central.u32(c); central.u32(data.size); central.u32(data.size); central.u16(nb.size); central.u16(0); central.u16(0)
            central.u16(0); central.u16(0); central.u32(0); central.u32(at); nb.forEach { central.add(it) }
        }
        val cd = out.size; out.addAll(central)
        out.u32(0x06054b50); out.u16(0); out.u16(0); out.u16(entries.size); out.u16(entries.size); out.u32(central.size); out.u32(cd); out.u16(0)
        return out.toByteArray()
    }
}

/**
 * The sound out. Where the browser allows a worker (Nov 29), the engine plays there, on its own thread, and sends each
 * block straight to the page's AudioWorklet; the engine here only relays commands and snapshots to it (core Wire.kt)
 * and takes back its readings, so a slow screen frame cannot cause a gap and the sound runs only 20 ms or so ahead of
 * the speaker (webengine/ Main.kt holds that lead). ?thread=0 in the address, or a worker that will not start, plays
 * here instead, the old way: a timer on the screen thread renders a little ahead.
 *
 * The old way's lead: Tight starts at 30 ms and may grow to 120; Steady buffer starts at 60 and may grow to 240. A gap
 * adds 15 ms (at most one step a quarter second); 3 s without one gives 10 ms back, never below the start. Gaps in the
 * first 3 s, while the tab is hidden, or after the thread was held up longer than any lead could cover (an import, a
 * bake) are not counted.
 */
class WebAudioOut(private val engine: Engine, private val rate: Int, burst: Int) : AudioOut {
    private val block = 128
    private val buf = FloatArray(block * 2)
    private var timer = -1
    private var made = 0.0
    private val steady get() = growCap > 3
    private val startMs get() = (jsLead().takeIf { it > 0 } ?: 30) * (if (steady) 2 else 1)
    private val maxMs get() = if (steady) 240 else 120
    private var aheadMs = 30
    private var lastUnder = 0
    private var lastGapAt = 0.0
    private var lastGrowAt = 0.0
    private var lastPump = 0.0
    private var startedAt = 0.0
    private var grownN = 0
    private var shrunkN = 0

    // the worker (own thread): its relay, and what it last said
    private var relay: WebRelay? = null
    private var tried = false
    private var remoteOk = false
    private var remoteLead = 0
    private var remoteUnder = 0
    private var remoteGrown = 0
    private var remoteShrunk = 0
    private var remoteSlow = ""
    /** What held the sound thread up longest in the last second, and for how long ("pump 3"). */
    private var remoteHeld = ""
    private var tick = -1
    /** Why the sound plays on the screen thread, when it does ("" when it has its own). */
    var why = ""

    override var useAAudio = false
    override var growCap = 3
        set(v) { field = v; aheadMs = startMs; if (relay != null) jsEngPost("g", "", v.toDouble()) }
    override val bufferFrames get() = (if (relay != null) remoteLead else aheadMs) * rate / 1000
    override val underruns get() = if (relay != null) remoteUnder else jsUnderruns()
    override val outputMs get() = (if (relay != null) remoteLead else aheadMs) + jsOutMs()
    override val fastPath get() = if (relay != null) "AudioWorklet, sound on its own thread" else "AudioWorklet, sound on the screen thread" + (if (why.isEmpty()) "" else " ($why)")
    override val cpuHint = ""
    override val grown get() = if (relay != null) remoteGrown else grownN
    override val shrunk get() = if (relay != null) remoteShrunk else shrunkN
    override val growVoices = 0
    override var lastSlowFrameNanos = 0L
    override val path get() = jsAudioInfo() + if (relay != null) ", own thread" else ""
    private val slow = ArrayList<Double>()

    override fun start() {
        jsAudioOpen(rate)
        if (!tried) { tried = true; ownThread() }
        if (relay != null) return
        if (timer >= 0) return
        made = 0.0
        aheadMs = maxOf(aheadMs, startMs)
        startedAt = jsNow(); lastGapAt = startedAt; lastPump = startedAt; lastUnder = jsUnderruns()
        timer = jsInterval({ pump() }, 5)
    }

    /** Start the worker and hand the engine over to it; if it has not said hello in 5 s, play here after all. */
    private fun ownThread() {
        if (jsOwnThreadWanted() == 0) { why = "asked for in the address"; return }
        val zero = jsAbsNow() - nanoTime() / 1e6
        val r = WebRelay()
        val ok = jsEngStart(rate, zero, jsLead(), steady) { k, t -> heard(k, t) }
        if (!ok) { why = "this browser has no workers"; return }
        relay = r
        engine.relay = r
        // what the engine already holds goes over first
        r.snapshot(engine.snapshotNow())
        engine.resendOpts()  // fix list F8: Old reverb, Throws reach my voice and live Duck reach the sound thread
        tick = jsInterval({ r.tick(); jsEngPost("out", "", jsOutMs()) }, 500)
        jsTimeout({ if (!remoteOk && relay != null) backHere("the sound thread did not start") }, 5000)
    }

    private fun heard(k: String, t: String) {
        when (k) {
            "ok" -> remoteOk = true
            "m" -> { val f = t.split(','); val d = DoubleArray(f.size) { f[it].toDoubleOrNull() ?: 0.0 }; engine.mirrorIn(d) }
            "r" -> Wire.rec(t)?.let { engine.pushRec(it) }
            "u" -> {
                val f = t.split(',', limit = 6)
                remoteLead = f[0].toIntOrNull() ?: remoteLead; remoteUnder = f[1].toIntOrNull() ?: remoteUnder
                remoteGrown = f[2].toIntOrNull() ?: 0; remoteShrunk = f[3].toIntOrNull() ?: 0; remoteSlow = f.getOrElse(4) { "" }
                remoteHeld = f.getOrElse(5) { "" }
                jsAheadNow(remoteLead)
            }
            "e" -> { jsLog("sound thread: $t"); if (!remoteOk) backHere("the sound thread failed: $t") }
        }
    }

    /** The worker failed: the engine here plays again (it kept every snapshot, so the mess is all there). */
    private fun backHere(reason: String) {
        why = reason
        relay = null; engine.relay = null
        if (tick >= 0) { jsClearInterval(tick); tick = -1 }
        jsEngStop()
        start()
    }

    private fun pump() {
        val now = jsNow()
        val held = now - lastPump
        lastPump = now
        val u = jsUnderruns()
        if (u > lastUnder) {
            // a gap no lead could have covered (the thread was busy for longer than the most we would ever queue) or one
            // while the tab is hidden is not a reason to make every tap later
            val countIt = now - startedAt > 3000 && !jsHidden() && held < maxMs * 2
            if (countIt && now - lastGrowAt > 250 && aheadMs < maxMs) { aheadMs = minOf(maxMs, aheadMs + 15); grownN++; lastGrowAt = now }
            lastUnder = u; lastGapAt = now
        } else if (now - lastGapAt > 3000 && aheadMs > startMs) { aheadMs = maxOf(startMs, aheadMs - 10); shrunkN++; lastGapAt = now }
        jsAheadNow(aheadMs)
        val heard = jsAudioFrames()
        if (made < heard) made = heard // fell behind (a hidden tab): skip ahead, do not catch up with old sound
        val want = heard + aheadMs * rate / 1000.0
        while (made < want) {
            val t0 = jsNow()
            engine.render(buf, block)
            jsBlockStart(block)
            for (i in 0 until block * 2) jsBlockSet(i, buf[i])
            jsBlockSend()
            made += block
            val ms = jsNow() - t0
            if (ms > block * 1000.0 / rate) { slow += ms; if (slow.size > 30) slow.removeAt(0) }
        }
    }
    override fun stop() {
        if (timer >= 0) { jsClearInterval(timer); timer = -1 }
        jsAudioClose()
    }
    override fun restart() { stop(); start() }
    override fun clicksLastMinute() = 0
    override fun loadText() = if (relay != null) "web, own thread" + (if (remoteHeld.isNotBlank()) ", held up at most ${remoteHeld.substringAfter(' ')} ms (${remoteHeld.substringBefore(' ')}) in the last second" else "") else "web"
    override fun load() = 0.0
    override fun ms(frames: Int) = frames * 1000.0 / rate
    override fun longBlocksText(max: Int) =
        if (relay != null) remoteSlow.split(';').filter { it.isNotEmpty() }.takeLast(max).joinToString(", ") { "$it ms" }
        else slow.takeLast(max).joinToString(", ") { ((it * 10).toInt() / 10.0).toString() + " ms" }
}

/**
 * The page's side of the sound thread: every command and snapshot the engine here is given goes to the worker as text
 * (core Wire.kt). Each sound goes over once, by number, with its baked pitches as they finish; snapshots are sent at
 * most every 12 ms (a drag on a dial makes many), always before the next command so nothing is heard out of order.
 * Sounds no snapshot plays and nobody previewed in 30 s are let go on the worker.
 */
class WebRelay : Engine.Relay {
    private val ids = Wire.Sounds()
    private val bakedSent = HashMap<Sample, BooleanArray>()
    private val meta = HashMap<Sample, String>()
    private val keepUntil = HashMap<Sample, Double>()
    private var pending: Engine.Snapshot? = null
    private var hasPending = false
    private var timer = -1
    private var last: Engine.Snapshot? = null

    override fun command(c: Array<Any?>) {
        flush()
        val keepFor = when (c.firstOrNull()) { "preview" -> 30_000.0; "arm" -> 120_000.0; else -> 0.0 }
        val t = Wire.command(c, 0, { s -> sound(s); if (keepFor > 0) keepUntil[s] = jsNow() + keepFor; ids.id(s) },
            { sn -> Wire.snapshot(sn) { x -> sound(x); if (keepFor > 0) keepUntil[x] = jsNow() + keepFor; ids.id(x) } ?: "" })
        jsEngPost("c", t, 0.0)
    }

    override fun snapshot(s: Engine.Snapshot?) {
        if (s == null) { pending = null; hasPending = false; jsEngPost("z", "", 0.0); return }
        pending = s; hasPending = true
        if (timer < 0) timer = jsTimeout({ timer = -1; flush() }, 12)
    }

    private fun flush() {
        if (!hasPending) return
        val s = pending ?: return
        hasPending = false; pending = null
        val t = Wire.snapshot(s) { x -> sound(x); ids.id(x) } ?: return
        jsEngPost("s", t, 0.0)
        last = s
        sweep(s)
    }

    private fun sound(s: Sample) {
        if (!ids.known(s)) {
            val id = ids.id(s)
            jsEngPost("a", "$id\u0001${s.key}\u0001${s.rate}\u0001${s.bpm}\u0001${s.beats}\u0001${s.data.size}", 0.0)
            parts(id, -1, s.data)
            meta[s] = "${s.bpm},${s.beats}"
        }
        baked(s)
    }

    private fun baked(s: Sample) {
        val b = s.baked ?: return
        val sent = bakedSent.getOrPut(s) { BooleanArray(b.size) }
        if (sent.size != b.size) return
        for (i in b.indices) {
            val d = b[i] ?: continue
            if (sent[i]) continue
            sent[i] = true
            jsEngPost("k", "${ids.id(s)}\u0001${b.size}\u0001$i\u0001${d.size}", 0.0)
            parts(ids.id(s), i, d)
        }
    }

    /**
     * A sound's samples (slot -1) or one of its baked pitches, in parts of 32k samples: the worker puts them in a few at a
     * time between blocks, so a long sound never holds the sound up.
     */
    private fun parts(id: Int, slot: Int, d: FloatArray) {
        var at = 0
        while (at < d.size) {
            val to = minOf(d.size, at + 32768)
            jsEngPost("p", "$id\u0001$slot\u0001$at\u0001" + Wire.samples(d, at, to), 0.0)
            at = to
        }
    }

    /** Twice a second: a snapshot still waiting, bakes that finished and tempos found since, for the sounds playing. */
    fun tick() {
        flush()
        val s = last ?: return
        for (x in s.sounds().values) {
            if (!ids.known(x)) continue
            baked(x)
            val m = "${x.bpm},${x.beats}"
            if (meta[x] != m) { meta[x] = m; jsEngPost("m", "${ids.id(x)},$m", 0.0) }
        }
    }

    private fun sweep(s: Engine.Snapshot) {
        val keep = s.sounds().values.toHashSet()
        val now = jsNow()
        keepUntil.entries.removeAll { it.value < now }
        val gone = ids.all().filter { it !in keep && it !in keepUntil }
        if (gone.isEmpty()) return
        jsEngPost("x", gone.joinToString(",") { ids.id(it).toString() }, 0.0)
        for (g in gone) { ids.forget(g); bakedSent.remove(g); meta.remove(g) }
    }
}

/** Packs: the packs release has none yet, so the web build offers none (docs/WEB-CMP.md). */
class WebPacks : Packs {
    override val installed: MutableMap<String, Int> = HashMap()
    override fun loadInstalled() {}
    override fun fetchOffers(): List<Packs.Offer> = emptyList()
    override fun install(o: Packs.Offer) {}
    override fun installZip(zip: MFile, id: String) {}
    override fun remove(id: String) {}
}
