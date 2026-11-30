package com.tideclock.messmachine.webengine

import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.engine.Synth
import com.tideclock.messmachine.engine.Wire
import com.tideclock.messmachine.engine.nanoTime

/*
 * The web build's sound, on its own thread (Nov 29): this runs in a browser worker, plays the engine, and sends each
 * block straight to the page's AudioWorklet. The page's engine only relays (core Wire.kt), so a slow screen frame can
 * no longer cause a gap, and the sound runs only a little ahead of the speaker. The worker's side of the page is in
 * ui/src/wasmJsMain/resources/index.html (WORKER).
 */

@JsFun("(f) => { self.mmIn = f; self.mmReady && self.mmReady(); }") private external fun onMessage(f: (String, String, Double) -> Unit)
@JsFun("(k, t) => self.postMessage({ k: k, t: t })") private external fun post(k: String, t: String)
@JsFun("(f, ms) => setInterval(f, ms)") private external fun every(f: () -> Unit, ms: Int): Int
@JsFun("() => performance.now()") private external fun now(): Double
@JsFun("() => performance.timeOrigin + performance.now()") private external fun absNow(): Double
@JsFun("() => self.mmHeard()") private external fun heard(): Double
@JsFun("() => self.mmUnder") private external fun underruns(): Int
@JsFun("(n) => { self.mmBlk = new Float32Array(n * 2); }") private external fun blockStart(n: Int)
@JsFun("(i, v) => { self.mmBlk[i] = v; }") private external fun blockSet(i: Int, v: Float)
@JsFun("() => self.mmSend()") private external fun blockSend()

private var engine: Engine? = null
private var rate = 48000
private var shift = 0L
private val sounds = HashMap<Int, Sample>()
private val pendingBake = HashMap<Int, Triple<Int, FloatArray, Int>>()
private val block = 128
private val buf = FloatArray(block * 2)
private var made = 0.0
// the lead: how far ahead of the speaker the sound is made. Tight starts at 20 ms and may grow to 80; Steady buffer
// doubles both. A gap adds 10 ms (at most every quarter second, none in the first 2 s); 3 s without one gives 5 back.
private var steady = false
private var startMs = 20
private val minMs get() = if (steady) startMs * 2 else startMs
private val maxMs get() = if (steady) 160 else 80
private var aheadMs = 20
private var outMs = 0.0
private var lastUnder = 0
private var startedAt = 0.0
private var lastGapAt = 0.0
private var lastGrowAt = 0.0
private var grown = 0
private var shrunk = 0
private var lastMirror = 0.0
private val slow = ArrayList<Double>()
// what held this thread up longest since the last report: a message from the page (its kind) or the time between pumps
private var heldMs = 0.0
private var heldBy = ""
private var lastPump = 0.0
private var lastHeldReset = 0.0

fun main() {
    try { Synth.warm() } catch (_: Throwable) {}
    onMessage { k, t, n ->
        val t0 = now()
        try { take(k, t, n) } catch (e: Throwable) { post("e", k + ": " + (e.message ?: e.toString())) }
        val ms = now() - t0
        if (ms > heldMs) { heldMs = ms; heldBy = k }
    }
}

private fun take(k: String, t: String, n: Double) {
    when (k) {
        "init" -> {
            val f = t.split(',')
            rate = f[0].toInt()
            // the page's engine stamps its commands with its own clock: move them to this one's
            val mainZero = f[1].toDouble()
            val myZero = absNow() - nanoTime() / 1e6
            shift = ((mainZero - myZero) * 1e6).toLong()
            startMs = f.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 } ?: 20
            steady = f.getOrNull(3) == "1"
            aheadMs = minMs
            engine = Engine(rate)
            startedAt = now(); lastGapAt = startedAt; lastUnder = underruns()
            every({ pump() }, 2)
            post("ok", "")
        }
        "c" -> {
            val c = Wire.command(t, { sounds[it] }, { Wire.snapshot(it) { id -> sounds[id] } })
            for (i in c.indices) { val v = c[i]; if (v is Long) c[i] = v + shift }
            engine?.enqueue(c)
        }
        "s" -> engine?.setSnapshot(Wire.snapshot(t) { sounds[it] })
        "z" -> engine?.setSnapshot(null)
        "a" -> {
            // id, key, rate, tempo, beats, length; the samples follow in parts ("p")
            val f = t.split('\u0001', limit = 6)
            val s = Sample(f[1], FloatArray(f[5].toInt()), f[2].toInt())
            s.bpm = f[3].toDouble(); s.beats = f[4].toInt()
            sounds[f[0].toInt()] = s
        }
        "k" -> {
            // a baked pitch: id, how many pitches, which, length; its samples follow in parts. It goes in once full.
            val f = t.split('\u0001', limit = 4)
            pendingBake[f[0].toInt() * 1000 + f[2].toInt()] = Triple(f[1].toInt(), FloatArray(f[3].toInt()), 0)
        }
        "m" -> { val f = t.split(','); sounds[f[0].toInt()]?.let { it.bpm = f[1].toDouble(); it.beats = f[2].toInt() } }
        "x" -> for (id in t.split(',')) id.toIntOrNull()?.let { sounds.remove(it) }
        "g" -> { steady = n > 3; aheadMs = minMs }
        "out" -> outMs = n
        // a long sound's parts wait here and go in a few at a time between blocks (pump), so they never hold the sound up
        "p" -> parts.addLast(t)
        else -> {}
    }
}

private val parts = ArrayDeque<String>()

private fun part(t: String) {
    val f = t.split('\u0001', limit = 4)
    val id = f[0].toInt(); val slot = f[1].toInt(); val at = f[2].toInt()
    val part = Wire.samples(f[3])
    if (slot < 0) { val s = sounds[id] ?: return; part.copyInto(s.data, at, 0, minOf(part.size, s.data.size - at)); return }
    val key = id * 1000 + slot
    val (n2, d, got) = pendingBake[key] ?: return
    part.copyInto(d, at, 0, minOf(part.size, d.size - at))
    val now = got + part.size
    if (now < d.size) { pendingBake[key] = Triple(n2, d, now); return }
    pendingBake.remove(key)
    val s = sounds[id] ?: return
    val b = s.baked ?: arrayOfNulls<FloatArray>(n2)
    if (b.size != n2) return
    b[slot] = d
    s.baked = b
}

private fun pump() {
    val e = engine ?: return
    val t = now()
    if (lastPump > 0 && t - lastPump > heldMs) { heldMs = t - lastPump; heldBy = "pump" }
    lastPump = t
    val u = underruns()
    if (u > lastUnder) {
        if (t - startedAt > 2000 && t - lastGrowAt > 250 && aheadMs < maxMs) { aheadMs = minOf(maxMs, aheadMs + 10); grown++; lastGrowAt = t }
        lastUnder = u; lastGapAt = t
    } else if (t - lastGapAt > 3000 && aheadMs > minMs) { aheadMs = maxOf(minMs, aheadMs - 5); shrunk++; lastGapAt = t }
    val h = heard()
    if (made < h) made = h // fell behind (the worker was held up): skip ahead, never catch up with old sound
    val want = h + aheadMs * rate / 1000.0
    while (made < want) {
        val t0 = now()
        e.render(buf, block)
        blockStart(block)
        for (i in 0 until block * 2) blockSet(i, buf[i])
        blockSend()
        made += block
        val ms = now() - t0
        if (ms > block * 1000.0 / rate) { slow += ms; if (slow.size > 30) slow.removeAt(0) }
    }
    while (true) { val r = e.pollRec() ?: break; post("r", Wire.rec(r)) }
    // long sounds' parts, at most 3 ms of them each time round, after the sound is fed
    val t1 = now()
    while (parts.isNotEmpty() && now() - t1 < 3) part(parts.removeFirst())
    if (t - lastMirror >= 15) {
        lastMirror = t
        val lat = ((aheadMs + outMs) * rate / 1000).toInt()
        post("m", e.mirrorOut(shift, lat).joinToString(","))
        post("u", "$aheadMs,$u,$grown,$shrunk," + slow.takeLast(6).joinToString(";") { ((it * 10).toInt() / 10.0).toString() } + ",$heldBy ${heldMs.toInt()}")
        if (t - lastHeldReset > 1000) { heldMs = 0.0; heldBy = ""; lastHeldReset = t }
    }
}
