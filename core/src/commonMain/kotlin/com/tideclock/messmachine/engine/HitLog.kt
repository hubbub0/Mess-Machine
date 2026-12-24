package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.math.roundToLong

/**
 * MM-P226 (Dec 23, Tyler: "That's super sick"): Capture. The engine remembers every pad and Padiano press, Rec or not, in a
 * fixed ring made once with the engine (nothing is made on the audio thread while you play). Each press keeps the frame
 * you heard it at (the same clock Rec uses), where it sat in the loop when the loop was playing, and for keys, where it
 * let go. Capture turns the last 8 bars of them into the same events Rec would have written, so the loop gets them as if
 * Rec had been on: the same step, the same rounding, the same note lengths, the same velocities.
 *
 * Only the audio thread touches the ring (presses, lifts and Capture are all engine commands).
 */
class HitLog(@JvmField val cap: Int = 1024) {
    private val heard = LongArray(cap)
    private val at = DoubleArray(cap)
    private val playingAt = BooleanArray(cap)
    private val keys = arrayOfNulls<String>(cap)
    private val pitches = arrayOfNulls<IntArray>(cap)
    private val mel = BooleanArray(cap)
    private val vel = FloatArray(cap)
    private val endAt = DoubleArray(cap)
    private val endHeard = LongArray(cap)
    private val ended = BooleanArray(cap)
    /** Rec already wrote it, it was a Repeat press (Rec writes those as repeats, not presses), or it was swiped away. */
    private val skip = BooleanArray(cap)
    private var n = 0L
    /* MM-P201: how far the last 16 presses played over the loop landed from the nearest 16th, in steps (late is plus) */
    private val offs = DoubleArray(16)
    private var offN = 0

    /** Presses kept so far (all time; the ring holds the last [cap]). */
    fun count(): Long = n

    /**
     * A press: returns its token for [up] and [cancel]. [at] is its loop position as Rec computes it (steps from the top,
     * read only when [playing]); [heardFrame] is the frame you heard it at.
     */
    fun down(heardFrame: Long, playing: Boolean, at: Double, key: String, pitches: IntArray, mel: Boolean, vel: Float, skip: Boolean): Long {
        val i = (n % cap).toInt()
        heard[i] = heardFrame; this.at[i] = at; playingAt[i] = playing
        keys[i] = key; this.pitches[i] = pitches; this.mel[i] = mel; this.vel[i] = vel
        ended[i] = false; endAt[i] = 0.0; endHeard[i] = heardFrame
        this.skip[i] = skip
        if (playing && at >= 0) { offs[offN and 15] = at - jRound(at); offN++ }
        return n++
    }

    private fun slot(token: Long): Int = if (token < 0 || token >= n || n - token > cap) -1 else (token % cap).toInt()

    /** The key let go (a pad press needs no lift). [recorded]: Rec wrote this note on the lift. */
    fun up(token: Long, heardFrame: Long, at: Double, recorded: Boolean) {
        val i = slot(token); if (i < 0) return
        ended[i] = true; endAt[i] = at; endHeard[i] = heardFrame
        if (recorded) skip[i] = true
    }

    /** Swiped away (Nov 22: a swipe takes its own hit back): Capture leaves it out too. */
    fun cancel(token: Long) { val i = slot(token); if (i >= 0) skip[i] = true }

    fun clear() { n = 0 }

    /**
     * MM-P201: the middle of how far the last presses played over the loop (up to 16) landed from the nearest 16th, in
     * steps (late is plus), and how many that is. Played along to the click, it is 0 when Rec's clock is right. A reading
     * for the notes (read from another thread, so a press landing during the read may be half in).
     */
    fun gridOffset(): Double { val k = minOf(offN, 16); if (k == 0) return Double.NaN; val c = offs.copyOf(k); c.sort(); return c[k / 2] }
    fun gridCount(): Int = minOf(offN, 16)

    /**
     * The last [bars] bars of presses as Rec's events, for loop [pat] of [len] steps. [nowHeard] is the frame heard now,
     * [spb] frames per step, [nowAt] the loop position now (for a key still held while playing). The newest press decides
     * which presses count: those played while the loop played (they keep their place in the loop, as Rec would have put
     * them), or those played while it was stopped (the first lands on step 1 and the rest follow by the frame at this
     * tempo). [exact] is Rec's "record exactly where I hit". Presses Rec already wrote are left out.
     */
    fun capture(nowHeard: Long, spb: Double, bars: Int, pat: Int, len: Int, exact: Boolean, nowAt: Double): ArrayList<Engine.RecEvent> {
        val out = ArrayList<Engine.RecEvent>()
        if (n == 0L || len <= 0 || spb <= 0) return out
        val from = nowHeard - (bars * 16 * spb).toLong()
        val first = maxOf(0L, n - cap)
        // the newest press in the window decides the kind
        var mode = -1
        var t = n - 1
        while (t >= first) { val i = (t % cap).toInt(); if (heard[i] < from) break; if (!skip[i]) { mode = if (playingAt[i]) 1 else 0; break }; t-- }
        if (mode < 0) return out
        // the oldest press in the window, of that kind
        var oldest = n
        t = n - 1
        while (t >= first) { val i = (t % cap).toInt(); if (heard[i] < from) break; if (!skip[i] && (playingAt[i] == (mode == 1))) oldest = t; t-- }
        val base = heard[(oldest % cap).toInt()]
        for (tk in oldest until n) {
            val i = (tk % cap).toInt()
            if (skip[i] || playingAt[i] != (mode == 1) || heard[i] < from) continue
            val key = keys[i] ?: continue
            val a: Double
            val e: Double
            if (mode == 1) {
                a = at[i]
                // Rec leaves out a hit played in the middle of the count-in
                if (a < -.5) continue
                e = if (ended[i]) endAt[i] else nowAt
            } else {
                a = (heard[i] - base) / spb
                e = ((if (ended[i]) endHeard[i] else nowHeard) - base) / spb
            }
            if (!mel[i]) {
                if (exact) {
                    val tick = jRound(a * Project.TICKS).toInt().mod(len * Project.TICKS)
                    out.add(Engine.RecEvent(Engine.RecEvent.OFF, pat, key, tick, null, 1))
                } else {
                    out.add(Engine.RecEvent(Engine.RecEvent.STEP, pat, key, jRound(a).toInt().mod(len), null, 1, vel[i]))
                }
            } else {
                val q = jRound(a).toInt().mod(len)
                val l = maxOf(1L, minOf((len - q).toLong(), jRound(e - a))).toInt()
                out.add(Engine.RecEvent(Engine.RecEvent.NOTES, pat, key, q, pitches[i], l))
            }
        }
        return out
    }

    /** The same rounding as Engine's (Java's Math.round), so a captured hit lands on the step Rec would pick. */
    private fun jRound(x: Double): Long = if (x.isNaN()) 0L else x.roundToLong()
}
