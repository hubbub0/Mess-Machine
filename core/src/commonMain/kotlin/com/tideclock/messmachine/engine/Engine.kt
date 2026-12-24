package com.tideclock.messmachine.engine

import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

// Java's round(double) and round(float): NaN gives 0 (Kotlin's roundToLong / roundToInt throw on NaN), everything else is the same
private fun jRound(x: Double): Long = if (x.isNaN()) 0L else x.roundToLong()
private fun jRound(x: Float): Int = if (x.isNaN()) 0 else x.roundToInt()

/**
 * The Mess Machine's sound engine. Everything that makes noise happens inside render(), on the
 * audio thread, counted in frames: steps, swing, note repeat, the arp and every voice. That keeps
 * the timing exact no matter what the screen is doing. The UI talks to it through a command queue
 * and an immutable Snapshot of the mess, and hears back about recorded hits through a second queue.
 *
 * The rules for how a sound plays (trim, tune, gate, loop, attack, release, choke, tone, pan,
 * normalize) follow voiceEd() on the site.
 */
class Engine(private val rate: Int) {

    /* ================= what the engine plays from ================= */

    fun interface SampleSource { fun get(key: String): Sample? }

    /** Toggles that live on the transport, not in the saved mess. */
    class Live {
        @JvmField var click = false
        @JvmField var rec = false
        @JvmField var nr = false
        /** Rec exact (Nov 18): live hits record where they were played on the finer grid, not snapped to 16ths. */
        @JvmField var recExact = false
        @JvmField var nrRate = 1.0      // steps between repeats: 4 = 1/4, 2 = 1/8, 1 = 1/16, 0.5 = 1/32; x 2/3 triplet, x 1.5 dotted
        @JvmField var arp = "rep"     // rep, up, down, updown, rand
        /** SE-6: how repeat plays each hit. "cut" stops it before the next, "ring" lets it play out, "flow" plays it once and pulses its volume. */
        @JvmField var nrStyle = "cut"
        /** Repeat's pattern, one letter per repeat: x plays, . rests ("xx." is hit, hit, skip). Empty plays every one. */
        @JvmField var nrPat = ""
        fun copy(): Live { val l = Live(); l.click = click; l.rec = rec; l.nr = nr; l.nrRate = nrRate; l.arp = arp; l.nrStyle = nrStyle; l.nrPat = nrPat; l.recExact = recExact; return l }
        /** Web (Nov 29): the toggles as text for the copy that plays (Wire.kt). Keep in step with copy(). */
        fun wire(): String = listOf(click, rec, nr, recExact, nrRate, arp, nrStyle, nrPat).joinToString("\u0003")
        companion object {
            @JvmStatic fun fromWire(t: String): Live {
                val f = t.split('\u0003'); val l = Live()
                if (f.size >= 8) { l.click = f[0] == "true"; l.rec = f[1] == "true"; l.nr = f[2] == "true"; l.recExact = f[3] == "true"; l.nrRate = f[4].toDoubleOrNull() ?: 1.0; l.arp = f[5]; l.nrStyle = f[6]; l.nrPat = f[7] }
                return l
            }
        }
        /** Does repeat number i (counted from 0) play, by the pattern? */
        fun patOn(i: Long): Boolean {
            val p: String? = nrPat
            if (p == null || p.isEmpty()) return true
            val c = p[i.mod(p.length.toLong()).toInt()]
            return c != '.' && c != '-'
        }
    }

    class PadSlot(
        @JvmField val index: Int, @JvmField val key: String, @JvmField val sample: Sample, @JvmField val edit: SoundEdit,
        @JvmField val audible: Boolean, @JvmField val opts: PadOpts,
        /** SE-11: the synth this pad plays, or null for a sound. */
        @JvmField val synth: Synth.Patch?,
        /** SE-15: the sound a granular synth reads, decoded; null when not loaded yet or not granular. */
        @JvmField val grainSrc: Sample?
    ) {
        constructor(index: Int, key: String, sample: Sample, edit: SoundEdit, audible: Boolean) : this(index, key, sample, edit, audible, PadOpts.DEFAULT)
        constructor(index: Int, key: String, sample: Sample, edit: SoundEdit, audible: Boolean, opts: PadOpts) : this(index, key, sample, edit, audible, opts, null, null)
    }

    internal class Track(@JvmField val pad: PadSlot, @JvmField val steps: BooleanArray, @JvmField val gap: IntArray, @JvmField val notes: Array<IntArray>) { // notes per step: pitch, length, pitch, length...
        /** The finer grid: per step, hits between the sixteenths as ticks into the step (1 to TICKS - 1). */
        @JvmField var offs: Array<IntArray>? = null
        /** Build 108: each step's level, from its strength: ghost, normal or accent. */
        @JvmField var gain: FloatArray? = null
        /** Build 6 of the overhaul: each step's chance or loop condition (null when every step always plays). */
        @JvmField var chance: ByteArray? = null
        /** Step locks: which controls are locked on some step (lockT), and per control the value on each step (NaN none). */
        @JvmField var lockT: IntArray? = null
        @JvmField var lockV: Array<FloatArray>? = null
    }

    internal class Pat(@JvmField val len: Int, @JvmField val tracks: Array<Track>, @JvmField val lanePad: IntArray, @JvmField val laneT: IntArray, @JvmField val laneV: Array<FloatArray>)

    class Snapshot private constructor(
        @JvmField internal val bpm: Int, @JvmField internal val swing: Int, @JvmField internal val cur: Int, @JvmField internal val songLen: Int,
        @JvmField internal val songMode: Boolean,
        @JvmField internal val song: IntArray, @JvmField internal val pads: Array<PadSlot?>, @JvmField internal val pats: Array<Pat>, @JvmField internal val live: Live
    ) {
        /** the master bus: how hard the mix is squashed (0 to 1) and its level after */
        @JvmField internal var squash = .5f
        @JvmField internal var level = 1f
        /** Nov 29: each bank's own volume (the Mixer's bank fader), on top of every pad's level. */
        @JvmField internal var banks = floatArrayOf(1f, 1f, 1f, 1f)
        /** MM-P99 (Dec 16): each effect's own controls (FxParams). */
        @JvmField internal var fxp = FxParams.defaults()
        /**
         * Accounts (Nov 24): the host's count of local rebuilds when this snapshot was built, 0 where nobody counts.
         * A snapshot armed with setSnapshotAtWrap goes in only while its seq equals the playing snapshot's seq.
         */
        @JvmField var seq = 0
        /** Web (Nov 29): the mess this was built from, so a relay can send it to the copy that plays (Wire.kt). */
        @JvmField var from: Project? = null
        /** Every sound this snapshot plays (pads and granular sources), by key, for a relay. */
        fun sounds(): Map<String, Sample> {
            val m = LinkedHashMap<String, Sample>()
            for (ps in pads) if (ps != null) { m[ps.key] = ps.sample; val g = ps.grainSrc; val sp = ps.synth; if (g != null && sp != null) m[sp.src] = g }
            return m
        }
        /** The transport toggles this snapshot plays with. */
        fun live(): Live = live

        companion object {
            @JvmStatic
            fun build(p: Project, src: SampleSource, live: Live?): Snapshot {
                // Nov 21: one slot past the 64 pads for the Synth tab's scratch synth (Project.SCRATCH)
                val pads = arrayOfNulls<PadSlot>(Project.SLOTS)
                for (i in 0 until Project.SLOTS) {
                    val k = p.kit[i]
                    if (k.isEmpty()) continue
                    val s = src.get(k) ?: continue
                    val sp = p.synth(k)
                    val gs = if (sp != null && !sp.src.isEmpty()) src.get(sp.src) else null
                    // MM-P157: with speed Snap on, the copy that plays keeps its LFO on the beat at this tempo
                    pads[i] = PadSlot(i, k, s, p.edit(k).copy(), p.audible(k), p.opt(i).copy(), sp?.copy()?.also { Snap.lockRates(it, p) }, gs)
                }
                val pats = arrayOfNulls<Pat>(Project.NSLOTS)
                for (pi in 0 until Project.NSLOTS) {
                    val P = p.pats[pi]
                    val len = P.len
                    val tr: MutableList<Track> = ArrayList()
                    for (ps in pads) {
                        if (ps == null || !P.usedBy(ps.key)) continue
                        val st = BooleanArray(len)
                        for (j in 0 until len) st[j] = P.step(ps.key, j)
                        val gap = IntArray(len)
                        for (j in 0 until len) { var d = 1; while (d < len && !st[(j + d) % len]) d++; gap[j] = d }
                        val nt = arrayOfNulls<IntArray>(len)
                        val nl = P.notes[ps.key]
                        for (j in 0 until len) {
                            var c = 0
                            if (nl != null) for (n in nl) if (n.s == j) c++
                            val a = IntArray(c * 2)
                            var q = 0
                            if (nl != null) for (n in nl) if (n.s == j) { a[q++] = n.p; a[q++] = n.l }
                            nt[j] = a
                        }
                        val tk = Track(ps, st, gap, nt.requireNoNulls())
                        val gn = FloatArray(len)
                        for (j in 0 until len) gn[j] = STEP_GAIN[P.strength(ps.key, j)]
                        tk.gain = gn
                        val ch = P.chance[ps.key]
                        if (ch != null) tk.chance = ch.copyOf(len)
                        val lt: MutableList<Int> = ArrayList(); val lv: MutableList<FloatArray> = ArrayList()
                        for (le in P.locks.entries) {
                            val lk = le.key; val at = lk.lastIndexOf('@')
                            if (at < 0 || lk.substring(0, at) != ps.key) continue
                            val t = Project.parseIntOr(lk.substring(at + 1), -1)
                            if (t < 0 || t >= NT) continue
                            lt.add(t); lv.add(le.value.copyOf(len))
                        }
                        if (!lt.isEmpty()) { val ltA = IntArray(lt.size); val lvA = arrayOfNulls<FloatArray>(lt.size); for (q in 0 until lt.size) { ltA[q] = lt[q]; lvA[q] = lv[q] }; tk.lockT = ltA; tk.lockV = lvA.requireNoNulls() }
                        val ol = P.offs[ps.key]
                        if (ol != null && !ol.isEmpty()) {
                            val cnt = IntArray(len)
                            for (t in ol) { val j = t / Project.TICKS; if (j >= 0 && j < len) cnt[j]++ }
                            val oa = arrayOfNulls<IntArray>(len)
                            for (j in 0 until len) oa[j] = IntArray(cnt[j])
                            val fill = IntArray(len)
                            for (t in ol) { val j = t / Project.TICKS; if (j >= 0 && j < len) oa[j]!![fill[j]++] = t % Project.TICKS }
                            tk.offs = oa.requireNoNulls()
                        }
                        tr.add(tk)
                    }
                    val ids: MutableList<IntArray> = ArrayList()
                    val vals: MutableList<FloatArray> = ArrayList()
                    for (e in P.motion.entries) {
                        // Java's split(":") drops trailing empty strings
                        val f = e.key.split(":").dropLastWhile { it.isEmpty() }
                        try { ids.add(intArrayOf(f[0].toInt(), f[1].toInt())); vals.add(e.value.copyOf()) } catch (ignored: Exception) {}
                    }
                    val lp = IntArray(ids.size); val lt = IntArray(ids.size)
                    for (q in 0 until lp.size) { lp[q] = ids[q][0]; lt[q] = ids[q][1] }
                    pats[pi] = Pat(len, tr.toTypedArray(), lp, lt, vals.toTypedArray())
                }
                val sl = p.songLen()
                val sn = Snapshot(p.bpm, p.swing, p.cur, sl, p.songMode && sl > 0, p.song.copyOf(), pads, pats.requireNoNulls(), if (live == null) Live() else live.copy())
                sn.squash = p.squash.toFloat(); sn.level = p.level.toFloat()
                sn.banks = FloatArray(4) { p.bankVol[it].toFloat() }
                sn.fxp = p.fxp.copyOf()
                sn.from = p
                return sn
            }
        }
    }

    /* ================= what the engine tells the UI ================= */

    class RecEvent(
        @JvmField val type: Int, @JvmField val pat: Int, @JvmField val key: String, @JvmField val step: Int, @JvmField val pitches: IntArray?, @JvmField val len: Int,
        /** Build 108: how hard the recorded hit was, 0..1, or below 0 for a plain tap. */
        @JvmField val vel: Float
    ) {
        /** Nov 22: which press made this hit (a CANCEL names the same one), 0 for none. */
        @JvmField var hit = 0
        constructor(type: Int, pat: Int, key: String, step: Int, pitches: IntArray?, len: Int) : this(type, pat, key, step, pitches, len, -1f)
        /** The step strength a hit of this velocity records as: ghost, normal or accent. */
        fun strength(): Int = if (vel < 0) 1 else if (vel <= .55f) 0 else if (vel >= .95f) 2 else 1

        companion object {
            const val STEP = 0
            const val NOTES = 1
            const val OFF = 2
            const val CANCEL = 3
        }
    }

    class Position internal constructor(@JvmField val playing: Boolean, @JvmField val pat: Int, @JvmField val step: Int, @JvmField val songPos: Int)

    /* ================= voices ================= */

    internal class Voice {
        @JvmField var active = false; @JvmField var preview = false; @JvmField var hold = false; @JvmField var releasing = false; @JvmField var choked = false; @JvmField var dry = false
        @JvmField var d: FloatArray? = null
        /** Phaser: four all-pass stages; Freeze: the window it rocks in (-1 when free) and which way it is going. */
        @JvmField var ap1 = 0f; @JvmField var ap2 = 0f; @JvmField var ap3 = 0f; @JvmField var ap4 = 0f; @JvmField var phPh = 0.0; @JvmField var frzA = -1.0; @JvmField var frzDir = 1
        @JvmField var a = 0; @JvmField var zEnd = 0; @JvmField var choke = 0; @JvmField var pad = 0
        @JvmField var pos = 0.0; @JvmField var len = 0.0; @JvmField var inc = 0.0; @JvmField var loopFrom = 0.0; @JvmField var glideMul = 0.0
        @JvmField var glideLeft = 0L
        @JvmField var loop = false
        @JvmField var delay = 0L; @JvmField var t = 0L; @JvmField var playLen = 0L; @JvmField var attF = 0L; @JvmField var fadeF = 0L; @JvmField var startAbs = 0L; @JvmField var chokeAt = 0L
        @JvmField var lvl = 0f; @JvmField var gl = 0f; @JvmField var gr = 0f; @JvmField var relFrom = 0f; @JvmField var chokeG = 0f
        @JvmField var relLeft = 0L; @JvmField var relLen = 0L
        @JvmField var filt = false
        @JvmField var dTone = 0f
        @JvmField var b0 = 0f; @JvmField var b1 = 0f; @JvmField var b2 = 0f; @JvmField var a1 = 0f; @JvmField var a2 = 0f; @JvmField var x1 = 0f; @JvmField var x2 = 0f; @JvmField var y1 = 0f; @JvmField var y2 = 0f
        @JvmField var px1 = 0f; @JvmField var px2 = 0f; @JvmField var py1 = 0f; @JvmField var py2 = 0f
        @JvmField var fxRvb = 0f; @JvmField var fxEcho = 0f; @JvmField var fxDirt = 0f; @JvmField var fxCrush = 0f; @JvmField var fxChorus = 0f; @JvmField var fxWob = 0f; @JvmField var fxWobRate = 0f; @JvmField var crushVal = 0f; @JvmField var volMul = 1f
        @JvmField var wobPh = 0.0; @JvmField var chPh = 0.0; @JvmField var bendMul = 1.0; @JvmField var panX = 0.0
        // MM-P197: made with the voice, so the first Chorus on a voice makes nothing on the audio thread
        @JvmField val chBuf = FloatArray(2048); @JvmField var chUsed = false
        @JvmField var chW = 0; @JvmField var crushCnt = 0
        @JvmField var lastEnv = 0f
        // grains (SE-1, SE-2, SE-5): two read heads, each fading in and out over one grain, half a grain apart.
        // inc moves the heads (the pitch), tInc moves time through the sound (the length).
        @JvmField var grain = false; @JvmField var frozen = false; @JvmField var flow = false
        @JvmField var tPos = 0.0; @JvmField var tInc = 0.0; @JvmField var g0 = 0.0; @JvmField var g1 = 0.0; @JvmField var gp0 = 0.0; @JvmField var gp1 = 0.0; @JvmField var gStep = 0.0; @JvmField var sus = 0.0; @JvmField var srate = 0.0
        @JvmField var pulseAt = 0L; @JvmField var pulseLen = 0L
        // SE-11 synths: the synth voice, and when its gate closes (frames into the note, -1 while held)
        @JvmField var syn = false
        @JvmField val sv = Synth.Voice()
        @JvmField var synOff = 0L
    }

    private val pool: Array<Voice> = Array(96) { Voice() }
    // Accounts (Nov 24): an AtomicReference where this was a @Volatile field, so the audio thread can swap an armed
    // snapshot in with compareAndSet and never write over one the main thread set in the same instant.
    private val snap = AtomicReference<Snapshot?>(null)
    private val cmds = ConcurrentQueue<Array<Any?>>()
    // the next-loop hook, audio thread only: the snapshot waiting for the top of the loop, and its token. It gets here
    // through cmds like play and stop, so the main thread can never arm a newer one while this thread clears the old.
    private var armed: Snapshot? = null
    private var armedToken = 0
    private var swapped = false
    /** The token of the armed snapshot that last went in at the top of a loop (setSnapshotAtWrap). Read from any thread. */
    @Volatile @JvmField var swapToken = 0
    private val recs = ConcurrentQueue<RecEvent>()
    private val clickHi: Sample
    private val clickLo: Sample
    private val clickHiSlot: PadSlot
    private val clickLoSlot: PadSlot

    // clock state, audio thread only
    private var playing = false; private var paused = false; private var freeOn = false
    private var frame = 0L
    private var nextStepAt = 0.0; private var freeNextAt = 0.0
    private var step = 0; private var songPos = 0; private var arpI = 0
    private var fired = 0L; private var stopAfter = -1L
    private val held = HeldMap()
    private val lastP = DoubleArray(Project.SLOTS)
    @Volatile private var lastVoice: Voice? = null
    private val rnd = JavaRandom()

    // perform FX state (audio thread)
    /** True while the step clock fires under tape stop, so every hit slows like tape, whatever its pitch setting. */
    private var tapeNow = false
    /** True while padDown starts flow notes: they freeze and hold like Sustain, whatever the sound's own Hold choice. */
    private var sustainNow = false
    /** SE-7: the beat clock for latched beat pads while the transport is stopped. */
    private var beatOn = false
    private var beatNextAt = 0.0
    private var fxStut = false; private var fxTape = false; private var fxOct = false; private var fxRev = false; private var fxCrush = false; private var fxDirt = false
    private var fxRing = false; private var fxGate = false; private var fxEcho = false; private var xyOn = false; private var xyHP = false; private var filtSlow = false
    private var stutA = 0; private var stutB = 0; private var lastStep = 0
    /** Nov 24 (Tyler's video): how long the stutter's loop is, in sixteenths: 8 (half note) down to .5 (32nd notes). */
    private var stutLen = 2f
    /** How long a gate's edge takes, in seconds (Dec 15, MM-P82). */
    private fun stutSteps(): Int = maxOf(1, stutLen.toInt())
    private var wCrush = 0f; private var wDirt = 0f; private var wRing = 0f; private var wGate = 0f; private var wSend = 0f
    // MM-P99 round 2 (Dec 16): Flanger (a short swept delay fed back into itself) and Auto-pan (the mix swings left and
    // right in time with the beat)
    private var fxFlange = false; private var fxPan = false; private var wFlange = 0f; private var wPan = 0f
    private val flL = FloatArray(2048); private val flR = FloatArray(2048); private var flW = 0; private var flPh = 0.0
    private var panPh = 0.0
    // MM-P99 round 3 (Dec 16): Formant (two vowel peaks, the mix talks) and Octave harmony (a pitched copy of the mix)
    private var fxForm = false; private var fxHarm = false; private var wForm = 0f; private var wHarm = 0f
    private val fz = DoubleArray(16)  // four band-pass filters' state: x1 x2 y1 y2 each
    private var fF1 = 730.0; private var fF2 = 1090.0
    private val hbL = FloatArray(8192); private val hbR = FloatArray(8192); private var hbW = 0; private var hPh = 0.0
    // MM-P99 round 4 (Dec 16): Punch (a transient shaper: the hit's start and its ring, louder or softer) and Radio
    // (the mix squeezed through a small speaker's band, a little driven, with hiss)
    private var fxPunch = false; private var fxRadio = false; private var wPunch = 0f; private var wRadio = 0f
    private var envF = 0f; private var envS = 0f; private val rz = DoubleArray(8); private var noiseS = 22222
    private var ringPh = 0.0; private var ringHz = 220.0; private var gatePh = 0.0
    // MM-P221 (Dec 23): Dirty, Formant and Radio keep the mix's loudness (each its own make-up), and the master XY
    // filter turns itself down when its resonant peak would make the mix louder than it was
    private val dirtMk = MakeUp(rate); private val formMk = MakeUp(rate); private val radioMk = MakeUp(rate)
    private var xyIn = 0f; private var xyOut = 0f; private var xyG = 1f
    private val xyA = (1 - exp(-1.0 / (.03 * rate))).toFloat(); private val xyGa = (1 - exp(-1.0 / (.01 * rate))).toFloat(); private val xyGr = (1 - exp(-1.0 / (.2 * rate))).toFloat()
    private val dlyL: FloatArray
    private val dlyR: FloatArray
    private var dlyW = 0
    private var hpL = 0f; private var hpR = 0f; private var hpXL = 0f; private var hpXR = 0f
    private var filtFreq = 20000.0; private var filtTarget = 20000.0; private var filtQ = .7; private var qTarget = .7
    private var fzL = FloatArray(4); private var fzR = FloatArray(4)
    /** Fix list F14 (Dec 23): the same XY filter's own state on the pads' returned reverb and echo (they come back after the throws). */
    private val fbL = FloatArray(4); private val fbR = FloatArray(4)
    private var dryBuf = FloatArray(BLOCK_MAX * 2)
    private var bypassMaster = false

    // live filter per pad (the strip under each piano): cutoff and resonance glide per block
    private val pfFreq = DoubleArray(Project.SLOTS); private val pfTarget = DoubleArray(Project.SLOTS); private val pfQ = DoubleArray(Project.SLOTS); private val pfQT = DoubleArray(Project.SLOTS)
    private val pfOn = BooleanArray(Project.SLOTS); private val pfSlow = BooleanArray(Project.SLOTS)
    private val pfC: Array<FloatArray> = Array(Project.SLOTS) { FloatArray(5) }

    private fun oct(): Double = if (fxOct) .5 else 1.0

    private fun fxSet(S: Snapshot?, n: String, on: Boolean) {
        when (n) {
            "stutter" -> {
                if (on && playing && !fxStut) { val L = stutSteps(); stutA = lastStep - (lastStep % L); stutB = step; stutterStart() }
                fxStut = on && playing
            }
            "tape" -> {
                // MM-P223: from the press, the last moments of the mix slow down like tape (stopped or playing)
                if (on && !fxTape) { tapePos = frame.toDouble(); tapeT = 0L }
                fxTape = on
            }
            "oct" -> fxOct = on
            "rev" -> fxRev = on
            "crush" -> fxCrush = on
            "dirty" -> fxDirt = on
            "ring" -> { if (on && !fxRing) ringHz = 110 + rnd.nextDouble() * 440; fxRing = on }
            "gate" -> fxGate = on
            "echo" -> fxEcho = on
            "flange" -> fxFlange = on
            "pan" -> fxPan = on
            "formant" -> fxForm = on
            "harm" -> fxHarm = on
            "punch" -> fxPunch = on
            "radio" -> fxRadio = on
            // MM-P224 (Dec 23): hold and the pads' reverb keeps ringing what it has; let go and it fades from there
            "freeze" -> {
                // fix list F16 (Dec 23): Freeze with nothing in the reverb grabs the mix first: for 100 ms the pads' sound
                // goes into the reverb at half level, then it holds that (with a reverb already ringing over about -50 dB it holds
                // what it has)
                if (on && !fxFreeze && rvbLev < 3e-3f) { grabLeft = GRAB_N; grabAt = 0 }
                if (!on) grabLeft = 0
                fxFreeze = on
            }
        }
    }

    /** Which effects are held right now, for the UI and tests. */
    fun fxActive(): Boolean = fxStut || fxTape || fxOct || fxRev || fxCrush || fxDirt || fxRing || fxGate || fxEcho || fxFlange || fxPan || fxForm || fxHarm || fxPunch || fxRadio || fxFreeze || xyOn
    /** MM-P224: the Freeze throw is held. */
    private var fxFreeze = false
    /** Fix list F16: frames of the Freeze grab still to go, how far it has come, and the reverb's own last level. */
    private var grabLeft = 0; private var grabAt = 0; private var rvbLev = 0f
    private val GRAB_N = (.1 * rate).toInt(); private val GRAB_EDGE = (.01 * rate).toInt()
    /** Fix list F10: the reverb design the pads' bus last ran, so a switch empties the one it goes to. */
    private var busOld = false

    /** MM-P225 (Dec 23, Settings "Throws reach my voice"): the live mic joins the mix before the master throws and squash. */
    @Volatile @JvmField var throwsReachVoice = false
    /** MM-P228 (Dec 23): Duck on the live chain, 0..1: its echo and reverb tails sink while the mic is loud. */
    @Volatile @JvmField var liveDuck = 0f
    /**
     * Fix list F8 (Dec 23): the phone's sound settings (Old reverb, Throws reach my voice, live Duck) as a command, so
     * they reach the copy that plays wherever it is (the web's sound thread too). Set here at once as well.
     */
    fun opts(oldReverb: Boolean, throwsVoice: Boolean, duck: Float) {
        Verb.useOld = oldReverb; throwsReachVoice = throwsVoice; liveDuck = duck
        send(arrayOf<Any?>("opt", oldReverb, throwsVoice, duck))
    }
    /** The web: send the settings again to a sound thread that just started. */
    fun resendOpts() { send(arrayOf<Any?>("opt", Verb.useOld, throwsReachVoice, liveDuck)) }

    // master bus
    private var compEnv = 0f
    /** MM-P222: the compressor's slow follower, the limiter's gain, and the buffer the reverb and echo return in. */
    private var limEnv = 0f
    private val limRel: Float
    private val limAtk = (1 - exp(-1.0 / (.001 * rate))).toFloat()
    private var busBuf = FloatArray(BLOCK_MAX * 2)
    private val compAtk: Float
    private val compRel: Float

    // for the UI's playhead
    @Volatile private var uiFrame = 0L
    @Volatile private var uiNanos = 0L
    @Volatile private var latencyFrames = 0
    @Volatile private var uiPlaying = false
    private val hFrame = LongArray(64)
    private val hPat = IntArray(64); private val hStep = IntArray(64); private val hSong = IntArray(64)
    @Volatile private var hHead = -1

    internal class Held {
        @JvmField var id = 0
        lateinit var pad: PadSlot
        lateinit var pitches: IntArray
        @JvmField var mel = false; @JvmField var holdV = false; @JvmField var latched = false; @JvmField var beat = false; @JvmField var flow = false
        @JvmField var beats = 0
        /** Where this press was recorded (Nov 22: a swipe takes its own hit back), -1 if it wasn't. */
        @JvmField var recPat = -1; @JvmField var recAt = -1; @JvmField var recId = 0; @JvmField var recFine = false
        /** MM-P226: this press in the hit log (Capture), -1 for none. */
        @JvmField var logT = -1L
        @JvmField var at = 0.0
        @JvmField var voices: MutableList<Voice> = ArrayList()
    }

    /**
     * MM-P221: an effect's make-up gain: what went in and what came out, each as a running power over about a second, and
     * the gain that makes them equal (0.1 to 32 times), itself gliding over 0.3 s so it never pumps with the beat.
     */
    internal class MakeUp(rate: Int) {
        private val a = (1 - exp(-1.0 / (1.0 * rate))).toFloat(); private val ga = (1 - exp(-1.0 / (.3 * rate))).toFloat()
        private var pin = 0f; private var pout = 0f; private var g = 1f; private var n = 0
        fun gain(l: Float, r: Float, ol: Float, or: Float): Float {
            val pi = l * l + r * r; val po = ol * ol + or * or
            // just switched on: a plain running mean first (right within a few milliseconds), then the slow follower
            n++
            val k = if (n * a < 1f) 1f / n else a
            pin += (pi - pin) * k; pout += (po - pout) * k
            val t = sqrt((pin + 1e-10f) / (pout + 1e-10f)).coerceIn(.1f, 32f)
            g = if (n < 480) t else g + (t - g) * ga
            return g
        }
        fun idle() { n = 0; pin = 0f; pout = 0f }
    }

    /**
     * MM-P197: the held presses by id, plus a copy in an array so the audio thread can walk them without making an
     * iterator (a map's values() makes one each time). Only changes (a press, a let go) rebuild the copy.
     */
    internal class HeldMap {
        private val map = LinkedHashMap<Int, Held>()
        private var arr = arrayOfNulls<Held>(16)
        @JvmField var n = 0
        private fun sync() {
            if (arr.size < map.size) arr = arrayOfNulls(map.size * 2)
            n = 0; for (h in map.values) arr[n++] = h
            for (i in n until arr.size) arr[i] = null
        }
        fun at(i: Int): Held = arr[i]!!
        operator fun get(id: Int): Held? = map[id]
        operator fun set(id: Int, h: Held) { map[id] = h; sync() }
        fun remove(id: Int): Held? { val h = map.remove(id); if (h != null) sync(); return h }
        fun clear() { map.clear(); sync() }
        fun isEmpty(): Boolean = map.isEmpty()
    }

    private fun tone(key: String, f: Double): Sample {
        val n = (.06 * rate).toInt()
        val d = FloatArray(n)
        for (k in 0 until n) { val t = k / rate.toDouble(); d[k] = (sin(2 * PI * f * t) * .18 * (.001 / .18).pow(minOf(1.0, t / .05))).toFloat() }
        return Sample(key, d, rate)
    }

    fun rate(): Int = rate

    /* ================= Web (Nov 29): one copy relays, another plays (Wire.kt) ================= */

    /**
     * Where commands and snapshots go when this engine only relays for a copy that plays on another thread: the web
     * build, whose screen thread cannot also keep the sound fed. null everywhere else, so nothing changes there.
     * The playing copy takes the commands with [enqueue]; its readings come back through [mirrorIn].
     */
    interface Relay { fun command(c: Array<Any?>); fun snapshot(s: Snapshot?) }
    @JvmField var relay: Relay? = null
    private fun send(c: Array<Any?>) { val r = relay; if (r != null) r.command(c) else cmds.add(c) }
    /** The playing copy: a command that came from the relaying one, as if this engine's own method had been called. */
    fun enqueue(c: Array<Any?>) { cmds.add(c) }
    /** The snapshot playing (or about to), for a relay that starts late. */
    fun snapshotNow(): Snapshot? = snap.load()
    private var mGrain = 0

    /**
     * The readings the screens use (the playhead, the count-in, the loop swap, hit and voice counts), for the relaying
     * copy. shift moves this engine's clock (nanoTime) to the relaying copy's; latency is how far behind the render
     * the speaker is, in frames. New readings the screens use go in here and in [mirrorIn], in the same order.
     */
    fun mirrorOut(shift: Long, latency: Int): DoubleArray {
        val n = hFrame.size
        val o = DoubleArray(13 + n * 4 + Project.SLOTS)
        o[0] = uiFrame.toDouble(); o[1] = (uiNanos - shift).toDouble(); o[2] = if (uiPlaying) 1.0 else 0.0; o[3] = latency.toDouble()
        o[4] = hHead.toDouble(); o[5] = countUi.toDouble(); o[6] = swapToken.toDouble(); o[7] = triggers.toDouble(); o[8] = hits.toDouble()
        o[9] = lastHitWaitNanos.toDouble(); o[10] = stolen.toDouble(); o[11] = grainVoices().toDouble(); o[12] = bakedPlays.toDouble()
        for (k in 0 until n) { o[13 + k] = hFrame[k].toDouble(); o[13 + n + k] = hPat[k].toDouble(); o[13 + 2 * n + k] = hStep[k].toDouble(); o[13 + 3 * n + k] = hSong[k].toDouble() }
        for (k in 0 until Project.SLOTS) o[13 + 4 * n + k] = if (grainUsed[k]) 1.0 else 0.0
        return o
    }

    /** True once this engine has taken readings from a playing copy elsewhere (the web's worker): it renders nothing here. */
    var relayed = false
        private set

    /** The relaying copy takes the playing copy's readings ([mirrorOut]). */
    fun mirrorIn(o: DoubleArray) {
        relayed = true
        val n = hFrame.size
        if (o.size < 13 + n * 4 + Project.SLOTS) return
        for (k in 0 until n) { hFrame[k] = o[13 + k].toLong(); hPat[k] = o[13 + n + k].toInt(); hStep[k] = o[13 + 2 * n + k].toInt(); hSong[k] = o[13 + 3 * n + k].toInt() }
        for (k in 0 until Project.SLOTS) if (o[13 + 4 * n + k] > 0) grainUsed[k] = true
        uiFrame = o[0].toLong(); uiNanos = o[1].toLong(); uiPlaying = o[2] > 0; latencyFrames = o[3].toInt()
        hHead = o[4].toInt(); countUi = o[5].toInt(); swapToken = o[6].toInt(); triggers = o[7].toInt(); hits = o[8].toInt()
        lastHitWaitNanos = o[9].toLong(); stolen = o[10].toInt(); mGrain = o[11].toInt(); bakedPlays = o[12].toInt()
    }

    /** The relaying copy: a hit the playing copy recorded, for pollRec. */
    fun pushRec(e: RecEvent) { recs.add(e) }

    /* ================= talking to the engine (any thread) ================= */

    fun setSnapshot(s: Snapshot?) { snap.store(s); relay?.snapshot(s) }
    /**
     * Accounts (Nov 24), the next-loop hook: s is held until the playing loop's step counter next comes back to 0 (a
     * loop pass ends, a song slot ends, or a shorter loop sends the playhead back to the top), then it goes in on the
     * audio thread and step 0 of that pass plays from it. It goes in only while its seq equals the playing snapshot's
     * seq, so a snapshot built before the player's own last change is never heard; otherwise it stays armed and tries
     * again at the next top. When it goes in, swapToken becomes token and nothing is armed any more. A later call
     * replaces the one waiting, null cancels, and Stop and Pause cancel it too.
     */
    fun setSnapshotAtWrap(s: Snapshot?, token: Int) { send(arrayOf<Any?>("arm", s, token)) }
    fun setLatencyFrames(f: Int) { latencyFrames = f }
    /** MM-P226 Capture: every pad and key press, Rec or not, in a ring made once here (HitLog.kt). */
    @JvmField val hitLog = HitLog()
    @Volatile private var captured: ArrayList<RecEvent>? = null
    /** MM-P226: Capture. The last 8 bars of presses go into the loop as Rec would have written them; read with [takeCaptured]. */
    fun capture() { capTok++; send(arrayOf<Any?>("capture", capTok)) }
    /** Fix list F5: which Capture asked last; an answer to an older one (one that timed out) is dropped. */
    @Volatile private var capTok = 0
    @Volatile private var capturedTok = -1
    /** MM-P226: what the last Capture made (once), or null while it has not run yet. */
    fun takeCaptured(): List<RecEvent>? { val c = captured ?: return null; val t = capturedTok; captured = null; return if (t == capTok) c else null }
    /** MM-P201: how far behind the render the speaker is now, in frames (what Rec and the playhead go by). */
    fun latencyFrames(): Int = latencyFrames
    /**
     * MM-P201: the Rec trim. A pad or key press is timed this many nanoseconds before it reached the app (the touch
     * screen's own delay), so what Rec writes moves earlier; the playhead does not move.
     */
    @Volatile @JvmField var touchLeadNanos = 0L

    fun play() { send(arrayOf<Any?>("play")) }
    /** Nov 22 (Tyler: a count-in): from a stop, this many steps of click come first, then the loop starts at its top. */
    fun play(countSteps: Int) { send(arrayOf<Any?>("play", countSteps)) }
    /**
     * MM-P141 (Dec 19): a count-in on its own, for a recording that is not the loop's (a mic take, the Live pool): from a
     * stop or a pause, this many steps of click (high on each bar's first beat) with nothing else playing, read on
     * countUi; the moment the count ends (the downbeat after it) countUi goes to 0 and the engine is stopped (or paused,
     * where it was) again. The loop does not start and isPlaying() stays false. Ignored while the loop plays.
     */
    fun countIn(countSteps: Int) { send(arrayOf<Any?>("count", countSteps)) }
    fun pause() { send(arrayOf<Any?>("pause")) }
    fun stop() { send(arrayOf<Any?>("stop")) }
    fun panic() { send(arrayOf<Any?>("panic")) }

    /** A pad or key went down. mel = keys or the strip (pitched, may hold), pitches in semitones. */
    fun down(id: Int, pad: Int, pitches: IntArray, mel: Boolean) { down(id, pad, pitches, mel, false) }
    /** latch = keep sounding (and repeating) after the finger lifts, until unlatch(id). */
    fun down(id: Int, pad: Int, pitches: IntArray, mel: Boolean, latch: Boolean) { down(id, pad, pitches, mel, latch, -1f) }
    /** Build 108: vel 0..1 is how hard it was hit (a MIDI key, a 16 Levels pad); below 0 = a plain tap, played as before. */
    fun down(id: Int, pad: Int, pitches: IntArray, mel: Boolean, latch: Boolean, vel: Float) { if (trimOff) send(arrayOf<Any?>("down", id, pad, pitches, mel, nanoTime(), latch, vel, false)) else send(arrayOf<Any?>("down", id, pad, pitches, mel, nanoTime() - touchLeadNanos, latch, vel)) }
    /**
     * Fix list F6 (Dec 23): true while a press comes from MIDI (set around it by the caller, on the same thread): MIDI has
     * no touch screen delay, so the Rec trim leaves it alone.
     */
    @JvmField var trimOff = false
    private fun lead(): Long = if (trimOff) 0L else touchLeadNanos

    /**
     * MM-P144/P145: a note or hit heard from the mic. It sounds now, but Rec writes it at atNanos (when it was sung, from
     * the mic's own clock), so it sits on the beat you sang it on instead of a tenth of a second late.
     */
    fun downAt(id: Int, pad: Int, pitches: IntArray, mel: Boolean, vel: Float, atNanos: Long) { send(arrayOf<Any?>("down", id, pad, pitches, mel, atNanos, false, vel, true)) }
    /** MM-P144: the end of a sung note, written at atNanos. */
    fun upAt(id: Int, atNanos: Long) { send(arrayOf<Any?>("up", id, atNanos)) }

    /** MM-P119: the live mic through the pedals and Vox, mixed in after everything else (null when off). */
    @Volatile @JvmField var live: LiveRig? = null
    /** MM-P148: the app's own sound by loudness, for Beatbox to tell it from a mouth noise (written only while it is on). */
    @JvmField val echo = EchoGuard(rate)
    /** Tests only: the clock the echo copy is stamped with (-1 uses the real one). */
    @Volatile @JvmField var echoClock = -1L
    /** MM-P235: the jam key's ear, fed the mix at the end of each block while [KeyEar.fromMix] is on (the live mic through the rig). */
    @JvmField val keyEar = KeyEar(rate)

    fun unlatch(id: Int) { send(arrayOf<Any?>("unlatch", id)) }
    fun up(id: Int) { send(arrayOf<Any?>("up", id, nanoTime() - lead())) }
    /** Nov 22 (Tyler: a swipe cancels its own hit): the press under this id fades out at once and its recorded hit goes. */
    fun cancel(id: Int) { send(arrayOf<Any?>("cancel", id)) }

    /** Hear a sound with its doctor settings, outside the mess (browsing, editing, toggling a step). */
    fun preview(s: Sample?, e: SoundEdit?, semis: Int) { preview(s, e, semis, false) }
    /** hold = keep looping the trim until stopPreviews(), for the doctor's loop preview. */
    fun preview(s: Sample?, e: SoundEdit?, semis: Int, hold: Boolean) { if (s != null) send(arrayOf<Any?>("preview", s, if (e == null) SoundEdit.DEFAULT else e.copy(), semis, hold, nanoTime())) }

    /* ---------- perform FX, held from the UI ---------- */
    fun fx(name: String, on: Boolean) { send(arrayOf<Any?>("fx", name, on)) }
    /** The stutter's loop length in sixteenths: 8, 4, 2, 1, or .5 for 32nd notes. 2 until set. */
    fun stutterLength(steps: Float) { send(arrayOf<Any?>("stutl", steps)) }
    /** The filter pad: x 0..1 is cutoff, y 0..1 is resonance (top = more). on = finger down. */
    fun xy(x: Float, y: Float, on: Boolean) { send(arrayOf<Any?>("xy", x, y, on)) }
    fun xyHighPass(hp: Boolean) { send(arrayOf<Any?>("xyhp", hp)) }
    /**
     * A live filter on one pad only (every voice of that pad, held notes, repeats, the steps).
     * cut 0..1 is cutoff (1 = open), res 0..1 is resonance. on = false glides it open again.
     */
    fun padFilter(pad: Int, cut: Float, res: Float, on: Boolean) { send(arrayOf<Any?>("pf", pad, cut, res, on)) }
    fun stopPreviews() { send(arrayOf<Any?>("stopprev")) }


    fun pollRec(): RecEvent? = recs.poll()

    fun isPlaying(): Boolean = uiPlaying

    /** Where the music you are hearing right now is. */
    fun heard(): Position {
        val h = hHead
        val pl = uiPlaying
        if (h < 0) return Position(pl, -1, -1, 0)
        val now = uiFrame + ((nanoTime() - uiNanos) * (rate / 1e9)).toLong() - latencyFrames
        for (k in 0 until hFrame.size) {
            val i = ((h - k) % hFrame.size + hFrame.size) % hFrame.size
            if (hFrame[i] <= now) return Position(pl, hPat[i], hStep[i], hSong[i])
        }
        return Position(pl, hPat[(h % hFrame.size + hFrame.size) % hFrame.size], -1, 0)
    }

    /*
     * MM-P105 Unplay: while a mic take records, the audio thread keeps a mono copy of everything it plays (what goes to
     * the speaker), so the take can have the app's own sound taken out afterwards. Start and stop on the main thread;
     * the buffer is made there, so the audio thread never allocates.
     */
    @Volatile private var tapBuf: FloatArray? = null
    @Volatile private var tapN = 0
    fun tapStart(seconds: Int) { tapN = 0; tapMark = -1; tapBuf = FloatArray(rate * seconds) }
    /**
     * MM-P140 (the Live pool): where in the copy the loop's top (step 0) first played after [tapStart], or -1 before it
     * has. With the take lined up against the copy, this says where bar 1 of the pool sits in the take.
     */
    @Volatile private var tapMark = -1
    fun tapMarkAt(): Int = tapMark
    /** Samples kept in the copy so far. */
    fun tapCount(): Int = tapN
    private var tapBlock0 = 0L
    /** What was played since [tapStart], at this engine's rate; empty when nothing was kept. */
    fun tapStop(): FloatArray { val b = tapBuf ?: return FloatArray(0); tapBuf = null; return b.copyOf(minOf(tapN, b.size)) }

    /* ================= the audio thread ================= */

    /** Fill out with frames of interleaved stereo. */
    fun render(out: FloatArray, frames: Int) {
        val nanos = nanoTime()
        tapBlock0 = frame
        val S = snap.load()
        // the step length first: notes started by this block's commands fit loops to the tempo (SE-4)
        if (S != null) { spbNow = spb(S); fxp = S.fxp; gateSteps = FxParams.gateSteps(fxp[FxParams.GATE_RATE]); rampSec = FxParams.smoothSec(fxp[FxParams.GATE_SMOOTH]) }
        while (true) { val c = cmds.poll() ?: break; command(S, c, nanos) }
        out.fill(0f, 0, frames * 2)
        if (dryBuf.size < frames * 2) dryBuf = FloatArray(frames * 2)
        dryBuf.fill(0f, 0, frames * 2)
        if (rvbIn.size < frames * 2) { rvbIn = FloatArray(frames * 2); echoIn = FloatArray(frames * 2) }
        rvbIn.fill(0f, 0, frames * 2)
        echoIn.fill(0f, 0, frames * 2)
        lfoBlock(S)
        if (S !== lastSnap) { lastSnap = S; dropGoneLanes(S); restHomes(S) }
        filterBlock(S)
        padFilters(frames)
        padBlock(S!!, frames)
        // Accounts (Nov 24): the steps fire from N, which starts as this block's snapshot and becomes the armed one the
        // moment it goes in at the top of a loop
        var N: Snapshot = S
        var done = 0
        while (done < frames) {
            var chunk = frames - done
            if (playing) {
                val until = ceil(nextStepAt).toLong() - frame
                if (until <= 0) {
                    fireStep(N)
                    // an armed snapshot went in at the top of the loop: the rest of this block, step 0 first, plays from it
                    if (swapped) { swapped = false; N = snap.load() ?: N }
                    continue
                }
                chunk = minOf(chunk.toLong(), until).toInt()
            } else if (freeOn || beatOn) {
                val uf = if (freeOn) ceil(freeNextAt).toLong() - frame else Long.MAX_VALUE
                val ub = if (beatOn) ceil(beatNextAt).toLong() - frame else Long.MAX_VALUE
                if (uf <= 0) { fireFree(N); continue }
                if (ub <= 0) { fireBeat(N); continue }
                chunk = minOf(chunk.toLong(), minOf(uf, ub)).toInt()
            }
            mix(out, done, chunk)
            done += chunk
            frame += chunk
        }
        // MM-P222 (Dec 23): the pads' reverb and echo come back after the throws and the squash (they used to go
        // through both, so a big tail pumped the drums), then everything meets the peak limiter
        if (busBuf.size < frames * 2) busBuf = FloatArray(frames * 2)
        busBuf.fill(0f, 0, frames * 2)
        duckBlock(out, frames)
        soundBuses(busBuf, out, frames)
        // MM-P225 (Dec 23, Settings "Throws reach my voice"): the live mic joins here, before the throws and the squash.
        // Unplay's copy and Beatbox's loudness are taken first, from the app's own sound, so they stay mic-free
        val lr = live
        val tb = tapBuf
        val early = lr != null && lr.on && throwsReachVoice
        if (early) {
            if (tb != null) { var n = tapN; for (k in 0 until frames) { if (n >= tb.size) break; tb[n++] = (out[k * 2] + out[k * 2 + 1] + dryBuf[k * 2] + dryBuf[k * 2 + 1] + busBuf[k * 2] + busBuf[k * 2 + 1]) * .5f }; tapN = n }
            lr!!.tapNow = if (tb != null && tapN < tb.size) tapN else -1
            lr.duck = liveDuck
            lr.keyEar = keyEar
            lr.mixInto(out, frames)
        }
        effects(N, out, busBuf, frames)
        for (k in 0 until frames * 2) out[k] += dryBuf[k]
        if (!bypassMaster) master(out, frames)
        for (k in 0 until frames * 2) out[k] += busBuf[k]
        tapeStutter(out, frames)
        if (!bypassMaster) limiter(out, frames)
        if (!early) {
            // MM-P105: a mono copy of what was played, for Unplay (the buffer is made off the audio thread)
            if (tb != null) { var n = tapN; for (k in 0 until frames) { if (n >= tb.size) break; tb[n++] = (out[k * 2] + out[k * 2 + 1]) * .5f }; tapN = n }
            // MM-P148: and its loudness for Beatbox, so the mic can tell the app's sound from yours (before the live mic, like the copy)
            if (echo.on) echo.write(out, frames, if (echoClock >= 0) echoClock else nanos)
            // MM-P119: the live mic goes in after the copy, so Unplay never takes your own voice out of a take
            if (lr != null) {
                // where the copy is, so a take kept from the live mic can be lined up against it exactly (the pool)
                lr.tapNow = if (tb != null && tapN < tb.size) tapN else -1
                lr.duck = liveDuck
                lr.keyEar = keyEar
                lr.mixInto(out, frames)
                // it lands after the master's limiter, so the sum gets the same soft ceiling: loud singing bends, never cracks
                if (lr.on) for (k in 0 until frames * 2) out[k] = soft(out[k])
            }
        }
        // MM-P235: the jam key hears what leaves the speaker (nothing made: every buffer is the ear's own)
        if (keyEar.fromMix) keyEar.feedStereo(out, frames)
        uiFrame = frame - frames
        uiNanos = nanos
        // MM-P141: a count on its own is not the loop playing
        uiPlaying = playing && !countOnly
    }

    private fun padFilters(frames: Int) {
        for (p in 0 until Project.SLOTS) {
            if (!lfoFilt[p] && !pfOn[p] && pfTarget[p] >= 19999 && pfQT[p] <= .71) continue
            val g = 1 - exp(-frames / ((if (pfSlow[p]) .12 else .025) * rate))
            pfFreq[p] += (pfTarget[p] - pfFreq[p]) * g
            pfQ[p] += (pfQT[p] - pfQ[p]) * g
            if (!lfoFilt[p] && pfFreq[p] >= 19900 && pfTarget[p] >= 19999) { pfFreq[p] = 20000.0; pfQ[p] = .7; pfOn[p] = false; continue }
            val f = minOf(pfFreq[p], rate * .45); val w = 2 * PI * f / rate; val cs = cos(w); val al = sin(w) / (2 * pfQ[p]); val a0 = 1 + al
            val c = pfC[p]
            val ty = pfType[p]
            if (ty == 2) { c[0] = ((1 + cs) / 2 / a0).toFloat(); c[1] = (-(1 + cs) / a0).toFloat(); c[2] = c[0] }
            else if (ty == 3) { c[0] = (al / a0).toFloat(); c[1] = 0f; c[2] = -c[0] }
            else { c[0] = ((1 - cs) / 2 / a0).toFloat(); c[1] = ((1 - cs) / a0).toFloat(); c[2] = c[0] }
            c[3] = (-2 * cs / a0).toFloat(); c[4] = ((1 - al) / a0).toFloat()
            pfOn[p] = true
        }
    }

    /* ---------- the LFO strip: one slow wave per pad (the build after 84) ---------- */

    private val lfoV = DoubleArray(Project.SLOTS); private val lfoRandV = DoubleArray(Project.SLOTS)
    private var lastSnap: Snapshot? = null

    /** A new snapshot (an edit, Undo, a cleared lane while stopped): lanes that no longer exist let go at once. */
    private fun dropGoneLanes(S: Snapshot?) {
        val pi = if (S != null) playingPat(S) else -1
        val P = if (S != null && pi >= 0 && pi < S.pats.size) S.pats[pi] else null
        val keep = arrayOfNulls<BooleanArray>(Project.SLOTS)
        if (P != null) for (q in 0 until P.lanePad.size) {
            val lp = P.lanePad[q]; val lt = P.laneT[q]
            if (lp < 0 || lp >= Project.SLOTS || lt < 0 || lt >= NT) continue
            if (keep[lp] == null) keep[lp] = BooleanArray(NT)
            keep[lp]!![lt] = true
        }
        for (lp in 0 until Project.SLOTS) for (lt in 0 until NT)
            if (laneHeld[lp][lt] && (keep[lp] == null || !keep[lp]!![lt])) { laneHeld[lp][lt] = false; combine(lp, lt) }
    }
    private val lfoRandCyc = LongArray(Project.SLOTS); private val padLast = LongArray(Project.SLOTS)
    private val lfoFilt = BooleanArray(Project.SLOTS)
    private val pfType = IntArray(Project.SLOTS)

    /** The LFO's wave right now on a pad, -1..1 (0 when it is off), for tests and the strip's light. */
    fun lfoValue(pad: Int): Double = if (pad >= 0 && pad < Project.SLOTS) lfoV[pad] else 0.0
    /** The pad's filter cutoff in Hz right now (20000 when open), for tests. */
    fun padCutoff(pad: Int): Double = if (pad >= 0 && pad < Project.SLOTS && (pfOn[pad] || lfoFilt[pad])) pfFreq[pad] else 20000.0

    /**
     * Each block: every pad with its LFO on gets its wave value, and the strip's filter (low, high or band pass) is set
     * straight from it, with no glide, so a 1/32 wub stays sharp. The wave runs with the loop (it counts from the top of
     * the loop while playing, from the clock while stopped), or restarts on every hit.
     */
    private fun lfoBlock(S: Snapshot?) {
        if (S == null) return
        val spbF = if (spbNow > 0) spbNow else spb(S)
        val pos = if (playing) step - countLeft - (nextStepAt - frame) / spbF else frame / spbF
        for (p in 0 until Project.SLOTS) {
            val ps = S.pads[p]
            val o = ps?.opts
            if (o == null || !o.lfoOn) { lfoV[p] = 0.0; continue }
            val per = maxOf(.125, o.lfoRate)
            val x = (if (o.lfoRetrig) (frame - padLast[p]) / spbF else pos) / per
            val cyc = floor(x).toLong()
            val v = lfoWave(o.lfoWave, x - cyc, cyc, p)
            lfoV[p] = v
        }
    }

    /** Is a pad's live filter closed at all right now (for the UI and tests). */
    fun padFiltered(pad: Int): Boolean = pad >= 0 && pad < Project.SLOTS && pfOn[pad]

    private fun spb(S: Snapshot): Double = rate * 60.0 / maxOf(40, S.bpm) / 4.0

    private fun playingPat(S: Snapshot): Int {
        if (S.songMode) return if (songPos < S.song.size) S.song[songPos] else -1
        return S.cur
    }

    private fun lenOf(S: Snapshot, pi: Int): Int = if (pi >= 0) S.pats[pi].len else 16

    private fun nowStep(S: Snapshot, nanos: Long, renderNanos: Long): Double {
        val heardFrame = frame - latencyFrames - (renderNanos - nanos) * (rate / 1e9)
        return step - countLeft - (nextStepAt - heardFrame) / spb(S)
    }

    private fun command(S: Snapshot?, c: Array<Any?>, renderNanos: Long) {
        // a Java "break" out of the switch is a return here (nothing follows the switch)
        when (c[0] as String) {
            "count" -> {
                // MM-P141: only from a stop or a pause; a pause keeps its place for the next Play
                if (playing) return
                if (!paused) { step = 0; songPos = 0; loops = 0 }
                countTotal = maxOf(0, c[1] as Int); countLeft = countTotal
                countOnly = countTotal > 0
                countUi = if (countLeft > 0) (countLeft + 3) / 4 else 0
                if (countOnly) { playing = true; freeOn = false; nextStepAt = frame + .004 * rate }
            }
            "play" -> {
                countOnly = false
                if (!paused) { step = 0; songPos = 0; loops = 0; countTotal = if (c.size > 1) maxOf(0, c[1] as Int) else 0; countLeft = countTotal }
                countUi = if (countLeft > 0) (countLeft + 3) / 4 else 0
                paused = false; playing = true; freeOn = false
                nextStepAt = frame + .004 * rate
            }
            "pause" -> {
                armed = null
                // MM-P141: a count on its own just stops
                if (countOnly) { countOnly = false; countLeft = 0; countUi = 0; playing = false; return }
                if (!playing) return
                countUi = 0
                val heard = floor(nowStep(S!!, renderNanos, renderNanos)).toInt()
                val len = lenOf(S, playingPat(S))
                step = maxOf(0, minOf(len - 1, heard + 1))
                playing = false; paused = true
            }
            "stop" -> {
                armed = null
                countLeft = 0; countUi = 0; countOnly = false
                if (!playing && !paused) releaseAll(.03f)
                fxStut = false; fxTape = false
                playing = false; paused = false; step = 0; songPos = 0; freeOn = !held.isEmpty() && S!!.live.nr
                hHead = -1
                dropLocks()
            }
            "arm" -> { armed = c[1] as Snapshot?; armedToken = c[2] as Int }
            "panic" -> {
                for (v in pool) v.active = false
                for (m in pMod) m.fill(0f)
                for (m in pHome) m.fill(0f)
                for (m in laneHeld) m.fill(false)
                for (m in handOn) m.fill(false)
                for (m in lockOn) m.fill(false)
                for (m in tFx) m.fill(0f)
                restHomes(S)
                held.clear(); freeOn = false; beatOn = false
            }
            "down" -> { if (c.size <= 8) lastHitWaitNanos = renderNanos - (c[5] as Long) - touchLeadNanos else if (c[8] == false) lastHitWaitNanos = renderNanos - (c[5] as Long); hits++; padDown(S!!, c[1] as Int, c[2] as Int, c[3] as IntArray, c[4] as Boolean, c[5] as Long, renderNanos, c.size > 6 && (c[6] as Boolean), if (c.size > 7) c[7] as Float else -1f) }
            "cancel" -> {
                val h = held.remove(c[1] as Int) ?: return
                // a true fast fade, even for a held synth or a sustained pad (their own release would linger)
                for (v in h.voices) { val hv = v.hold; v.hold = false; if (v.syn) { v.releasing = false }; startRelease(v, .006f); v.hold = hv }
                hitLog.cancel(h.logT)
                if (h.recPat >= 0) {
                    val re = RecEvent(RecEvent.CANCEL, h.recPat, h.pad.key, h.recAt, null, if (h.recFine) 1 else 0); re.hit = h.recId; recs.add(re)
                    dbl.disarm(h.pad.key, h.recPat, h.recAt, h.recFine)  // Fix list D1: the loop's own hit there plays again
                }
            }
            "unlatch" -> {
                val h = held.remove(c[1] as Int)
                if (h != null) for (v in h.voices) startRelease(v, .03f)
                if (held.isEmpty()) { arpI = 0; freeOn = false }
            }
            "up" -> padUp(S!!, c[1] as Int, c[2] as Long, renderNanos)
            "capture" -> { val cs = S ?: return; capturedTok = if (c.size > 1) c[1] as Int else capTok; val cp = if (playing) playingPat(cs).let { if (it < 0) cs.cur else it } else cs.cur; captured = hitLog.capture(frame - latencyFrames, spb(cs), 8, cp, lenOf(cs, cp), cs.live.recExact, if (playing) nowStep(cs, renderNanos, renderNanos) else 0.0) }
            "preview" -> {
                val s = c[1] as Sample
                if (c.size > 5) { lastHitWaitNanos = renderNanos - (c[5] as Long); hits++ }
                for (v in pool) if (v.active && v.preview) v.active = false
                val hold = c.size > 4 && (c[4] as Boolean)
                var pe = c[2] as SoundEdit
                if (hold) { pe = pe.copy(); pe.loop = true }
                val v = trigger(PadSlot(-1, s.key, s, pe, true), 2.0.pow((c[3] as Int) / 12.0), 0.0, false, .85f, 0, hold, false)
                if (v != null) { v.preview = true; v.dry = true }
            }
            "stopprev" -> for (v in pool) if (v.active && v.preview) startRelease(v, .03f)
            "fx" -> fxSet(S, c[1] as String, c[2] as Boolean)
            "mod" -> {
                // a hand (finger, wheel, mouth, a knob) holds this control until it lets go (build 106)
                val pd = c[1] as Int; val t = c[2] as Int
                if (pd >= 0 && pd < Project.SLOTS && t >= 0 && t < NT) {
                    pHand[pd][t] = c[3] as Float
                    handOn[pd][t] = true
                    modTouch[pd][t] = frame
                    combine(pd, t)
                }
            }
            "rel" -> {
                val pd = c[1] as Int; val t = c[2] as Int
                if (pd >= 0 && pd < Project.SLOTS && t >= 0 && t < NT) { handOn[pd][t] = false; combine(pd, t) }
            }
            "home" -> {
                val pd = c[1] as Int; val t = c[2] as Int
                if (pd >= 0 && pd < Project.SLOTS && t >= 0 && t < NT) { pHome[pd][t] = c[3] as Float; combine(pd, t) }
            }
            "fxt" -> {
                val k = fxIndex(c[1] as String); val t = c[2] as Int
                if (k >= 0 && t >= 0 && t < tFx.size) tFx[t][k] = maxOf(0f, minOf(1f, c[3] as Float))
            }
            "stutl" -> {
                val nl = maxOf(.5f, minOf(8f, c[1] as Float))
                // a new length while held: loop the new length from where it is now, so it never jumps or speeds up on its own
                if (fxStut && stutSteps() != maxOf(1, nl.toInt())) { val L = maxOf(1, nl.toInt()); stutA = lastStep - (lastStep % L); stutB = step }
                // MM-P223, fix list F1 (Dec 23): only a real change of length moves the repeat (the vial resends the same
                // length on every wobble of the finger); the new length lines up to its own grid on the real mix, like a
                // fresh press, and cross-fades over from the old repeat
                val changed = nl != stutLen
                stutLen = nl
                if (fxStut && changed) stutterStart()
            }
            "opt" -> { Verb.useOld = c[1] as Boolean; throwsReachVoice = c[2] as Boolean; liveDuck = c[3] as Float }
            "famt" -> { val k = fxIndex(c[1] as String); if (k >= 0) mixAmt[k] = maxOf(0f, minOf(1f, c[2] as Float)) }
            "gatelen" -> {}
            "nmod" -> {
                val h = held[c[1] as Int]
                if (h != null) for (v in h.voices) { v.bendMul = 2.0.pow((c[2] as Float) / 12.0); v.volMul = maxOf(0f, c[3] as Float) }
            }
            "xy" -> {
                xyOn = c[3] as Boolean
                if (xyOn) {
                    val x = (c[1] as Float).toDouble(); val y = (c[2] as Float).toDouble()
                    filtTarget = if (xyHP) 20 * (6000.0 / 20).pow(x) else 120 * (18000.0 / 120).pow(x)
                    qTarget = .7 + (1 - y) * 14
                    filtSlow = false
                } else { filtTarget = if (xyHP) 10.0 else 20000.0; qTarget = .7; filtSlow = true }
            }
            "pf" -> {
                // a hand on the pad filter (XY, the Padiano strip, the dock filter): cut 1 = open. Let go and the
                // filter goes back to where it rests, not wide open (build 106)
                val pd = c[1] as Int
                if (pd < 0 || pd >= Project.SLOTS) return
                val on = c[4] as Boolean
                val cut = maxOf(0f, minOf(1f, c[2] as Float)); val res = maxOf(0f, minOf(1f, c[3] as Float))
                pHand[pd][T_FILTER] = 1 - cut; pHand[pd][T_RES] = res
                handOn[pd][T_FILTER] = on; handOn[pd][T_RES] = on
                combine(pd, T_FILTER); combine(pd, T_RES)
            }
            "xyhp" -> { xyHP = c[1] as Boolean; filtTarget = if (xyHP) 10.0 else 20000.0; filtFreq = filtTarget; qTarget = .7; filtQ = qTarget; fzL.fill(0f); fzR.fill(0f); fbL.fill(0f); fbR.fill(0f) }
        }
    }

    /** Start a voice semis away from its pitch and slide it home over sec seconds. */
    private fun glide(v: Voice, semis: Double, sec: Double) {
        if (abs(semis) < .01) return
        val n = maxOf(1L, jRound(sec * rate))
        val target = v.inc
        v.inc = target * 2.0.pow(semis / 12.0)
        v.glideMul = (target / v.inc).pow(1.0 / n)
        v.glideLeft = n
    }

    /** The playback rate of the newest voice, for tests. */
    fun lastInc(): Double { val v = lastVoice; return if (v == null) 0.0 else v.inc }

    private fun releaseAll(sec: Float) { for (v in pool) if (v.active && !v.preview) startRelease(v, sec) }

    private fun padDown(S: Snapshot, id: Int, pad: Int, pitches: IntArray, mel: Boolean, nanos: Long, renderNanos: Long, latch: Boolean, vel: Float) {
        val ps = (if (pad >= 0 && pad < S.pads.size) S.pads[pad] else null) ?: return
        val h = Held()
        h.id = id; h.pad = ps; h.pitches = pitches; h.mel = mel
        h.latched = latch
        // SE-5: Sustain holds under a finger too, not only under Hold
        h.holdV = (mel && ps.edit.holds()) || "sustain" == ps.edit.held || latch
        // SE-7: a latched beat pad plays each copy whole and starts it again on the beat; nothing to hold
        h.beat = latch && "beat" == ps.edit.held
        // SE-11: a synth pad sounds while it is held, like a key
        if (ps.synth != null && !h.beat) h.holdV = true
        if (h.beat) h.holdV = false
        // SE-6: flow plays each note once, held, and repeat pulses its volume (arpeggios keep cut or ring)
        val L0 = S.live
        h.flow = L0.nr && "flow" == L0.nrStyle && "rep" == L0.arp
        if (h.flow) h.holdV = true
        h.at = if (playing) nowStep(S, nanos, renderNanos) else 0.0
        val old = held.remove(id)
        if (old != null) for (v in old.voices) startRelease(v, .02f)
        // glide: slide in from the pad's last note (legato: only while another note of this pad is down)
        var from = Double.NaN
        val gT = if (pad >= 0 && pad < Project.SLOTS && pMod[pad][T_GLIDE] > .001) pMod[pad][T_GLIDE].toDouble() else if (ps.opts.glide) ps.opts.glideT else 0.0
        if (mel && pad >= 0 && pad < lastP.size && gT > .001 && !lastP[pad].isNaN()) {
            var overlap = false
            for (hq in 0 until held.n) if (held.at(hq).pad.index == pad) { overlap = true; break }
            if (!ps.opts.legato || overlap) from = lastP[pad]
        }
        if (mel && pad >= 0 && pad < lastP.size && pitches.size > 0) lastP[pad] = pitches[0].toDouble()
        held[id] = h
        val L = S.live
        val arpLive = L.nr && "rep" != L.arp
        if ((!(L.nr && playing) && !arpLive) || h.flow) {
            var g = if (mel) Theory.chordGain(pitches.size) else .85f
            // build 108: how hard it was hit; a plain tap stays where it always was
            if (vel >= 0) g *= velGain(vel)
            sustainNow = h.flow
            for (p in pitches) {
                val v = trigger(ps, oct() * 2.0.pow(p / 12.0), 0.0, false, g, 0, h.holdV) ?: continue
                if (h.flow) { v.flow = true; v.pulseAt = frame; v.pulseLen = jRound(maxOf(.25, L.nrRate) * spb(S)) }
                // Hold keeps a one-shot going: loop its trim, or freeze its tail
                if (!from.isNaN()) glide(v, from + (p - pitches[0]) - p, gT)
                val hm = ps.edit.held
                if (latch && !v.loop && !h.flow && "once" != hm && "sustain" != hm && "beat" != hm) {
                    v.loop = true
                    if ("tail" == ps.edit.held) v.loopFrom = maxOf(v.len * .7, v.len - .12 * ps.sample.rate)
                }
                h.voices.add(v)
            }
            sustainNow = false
            // MM-P167: the check for a pad sounding twice at once
            if (h.voices.isNotEmpty()) dbl.live(ps.index, frame, L.rec && playing)
        }
        if (h.beat && !playing && !beatOn) { beatOn = true; beatNextAt = frame + 4 * spb(S) }
        if (L.nr && !playing && !freeOn) {
            freeOn = true
            freeNextAt = frame + maxOf(.25, L.nrRate) * spb(S)
            // the press itself was repeat 0 (an arpeggio plays its first note now, as repeat 0)
            nrFreeI = if (arpLive) 0L else 1L
            if (arpLive) nrFree(S)
        }
        if (L.rec && playing && !L.nr && !mel && h.at >= -.5) {
            val pi = playingPat(S)
            if (pi >= 0) {
                val len = S.pats[pi].len
                if (L.recExact) {
                    // Rec set to exact (Nov 18): the hit lands on the finer grid where it was played
                    val tick = jRound(h.at * Project.TICKS).toInt().mod(len * Project.TICKS)
                    val re = RecEvent(RecEvent.OFF, pi, ps.key, tick, null, 1); h.recId = ++hitSerial; re.hit = h.recId; recs.add(re)
                    h.recPat = pi; h.recAt = tick; h.recFine = true
                    dbl.armed(ps.key, pi, tick, true, DoubleGuard.ANY, frame)  // MM-P167: the loop must not play it again
                } else {
                    val st = jRound(h.at).toInt().mod(len)
                    val re = RecEvent(RecEvent.STEP, pi, ps.key, st, null, 1, vel); h.recId = ++hitSerial; re.hit = h.recId; recs.add(re)
                    h.recPat = pi; h.recAt = st; h.recFine = false
                    // MM-P167: a hit rounded forward onto a step the loop has not played yet must not sound again there
                    dbl.armed(ps.key, pi, st, false, DoubleGuard.ANY, frame)
                }
            }
        }
        // MM-P226: every press goes in the hit log for Capture (left out there when Rec wrote it, or under Repeat)
        h.logT = hitLog.down(frame - latencyFrames - ((renderNanos - nanos) * (rate / 1e9)).toLong(), playing, h.at, ps.key, pitches, mel, vel, L.nr || h.recPat >= 0)
    }

    private fun padUp(S: Snapshot, id: Int, nanos: Long, renderNanos: Long) {
        val h0 = held[id]
        if (h0 == null || h0.latched) return
        val h = held.remove(id)!!
        if (h.holdV) for (v in h.voices) {
            if (v.syn && h.pad.synth != null && h.pad.synth!!.get("mode").toInt() != 0) {
                // mono: if another key of this pad is still down, slide back to it instead of stopping
                var back: Held? = null
                for (hq in 0 until held.n) { val o = held.at(hq); if (o.pad.index == h.pad.index && o.voices.contains(v)) back = o }
                if (back != null && back.pitches.size > 0) {
                    v.sv.noteOn(h.pad.synth!!, 261.6256 * oct() * 2.0.pow(back.pitches[0] / 12.0) * 2.0.pow(h.pad.edit.semis() / 12.0), v.sv.velocity(), rate, true)
                    continue
                }
            }
            release(v)
        }
        val L = S.live
        if (L.rec && playing && h.mel && !L.nr) {
            val pi = playingPat(S)
            if (pi >= 0) {
                val len = S.pats[pi].len; val q = jRound(h.at).toInt().mod(len)
                val l = maxOf(1L, minOf((len - q).toLong(), jRound(nowStep(S, nanos, renderNanos) - h.at))).toInt()
                recs.add(RecEvent(RecEvent.NOTES, pi, h.pad.key, q, h.pitches, l))
                // MM-P167: a quick note let go before the loop reaches its step must not sound again there
                for (p in h.pitches) dbl.armed(h.pad.key, pi, q, false, p, frame)
            }
        }
        hitLog.up(h.logT, frame - latencyFrames - ((renderNanos - nanos) * (rate / 1e9)).toLong(), if (playing) nowStep(S, nanos, renderNanos) else 0.0, L.rec && playing && h.mel && !L.nr && playingPat(S) >= 0)
        if (held.isEmpty()) { arpI = 0; freeOn = false }
    }

    /** Repeats played while stopped since the first note went down, for the pattern. */
    private var nrFreeI = 0L

    private fun fireFree(S: Snapshot) {
        if (!S.live.nr || held.isEmpty()) { freeOn = false; return }
        nrFree(S)
        freeNextAt += maxOf(.25, S.live.nrRate) * spb(S)
    }

    private fun nrFree(S: Snapshot) {
        val dur = maxOf(.25, S.live.nrRate) * spb(S) / rate * .9
        // the pattern's rests: nothing new starts (cut notes have already stopped, ring and flow notes play on)
        if (!S.live.patOn(nrFreeI++)) return
        if ("rep" != S.live.arp) {
            if (arpNext(S)) trigger(arpHeld!!.pad, oct() * 2.0.pow(arpPitch / 12.0), dur, true, .85f, 0, false)
            return
        }
        val ring = "ring" == S.live.nrStyle
        for (hq in 0 until held.n) { val h = held.at(hq)
            if (h.flow) { pulse(h, 0, jRound(maxOf(.25, S.live.nrRate) * spb(S))); continue }
            val g = Theory.chordGain(h.pitches.size)
            for (p in h.pitches) trigger(h.pad, oct() * 2.0.pow(p / 12.0), if (ring) 0.0 else dur, !ring && (h.mel || p != 0), g, 0, false)
        }
    }

    /** SE-6 flow: one repeat hit is a fresh pulse of volume on the notes already playing. */
    private fun pulse(h: Held, delay: Long, len: Long) {
        for (i in 0 until h.voices.size) { val v = h.voices[i]; if (v.active && v.flow) { v.pulseAt = frame + delay; v.pulseLen = maxOf(1L, len) } }
    }

    // the arpeggio's notes, sorted low to high in place (no memory made on the audio thread)
    private val arpH = arrayOfNulls<Held>(256)
    private val arpP = IntArray(256)
    private var arpHeld: Held? = null
    private var arpPitch = 0

    /** Picks the next arpeggio note into arpHeld / arpPitch; false when nothing is held. */
    private fun arpNext(S: Snapshot): Boolean {
        var n = 0
        for (hq in 0 until held.n) for (p in held.at(hq).pitches) { val h = held.at(hq)
            if (n >= arpP.size) break
            var j = n++
            while (j > 0 && arpP[j - 1] > p) { arpP[j] = arpP[j - 1]; arpH[j] = arpH[j - 1]; j-- }
            arpP[j] = p; arpH[j] = h
        }
        if (n == 0) return false
        var i: Int
        val m = S.live.arp
        if ("down" == m) i = n - 1 - arpI % n
        else if ("updown" == m) { val per = maxOf(1, 2 * n - 2); val x = arpI % per; i = if (x < n) x else per - x }
        else if ("rand" == m) i = rnd.nextInt(n)
        else i = arpI % n
        arpI++
        i = maxOf(0, minOf(n - 1, i))
        arpHeld = arpH[i]; arpPitch = arpP[i]
        arpH.fill(null, 0, n)
        return true
    }

    /** Build 6 of the overhaul: how many times the loop has come round since Play, for the 1:2 and 1:4 steps. */
    @JvmField var loops = 0
    private val dice = JavaRandom(11)

    /** Does a step with this chance play this time? */
    internal fun plays(c: Int): Boolean {
        return when (c) {
            101 -> loops % 2 == 0
            102 -> loops % 2 == 1
            103 -> loops % 4 == 0
            104 -> loops % 4 == 3
            else -> c >= 100 || dice.nextInt(100) < c
        }
    }

    private var countLeft = 0; private var countTotal = 0; private var hitSerial = 0
    /** MM-P141: the count running now is a count on its own ([countIn]): when it ends, nothing starts. */
    private var countOnly = false
    /** Beats of count-in still to come (4, 3, 2, 1), 0 when the loop is running. Read by the screen. */
    @Volatile @JvmField var countUi = 0

    /**
     * The top of the loop: the armed snapshot goes in, if it was built on the snapshot playing now (the same seq).
     * compareAndSet, so one the main thread set since the check is never written over; then it waits another pass.
     * Returns the snapshot that went in, or null. No locks, nothing allocated.
     */
    private fun wrapSwap(): Snapshot? {
        val a = armed ?: return null
        val cur = snap.load()
        if (cur == null || a.seq != cur.seq) return null
        if (!snap.compareAndSet(cur, a)) return null
        armed = null
        swapped = true
        swapToken = armedToken
        return a
    }

    private fun fireStep(S0: Snapshot) {
        var S = S0
        // MM-P141: a count on its own ends here, on the downbeat after its last click: nothing starts
        if (countOnly && countLeft == 0) { countOnly = false; countUi = 0; playing = false; return }
        if (countLeft > 0) {
            // the count-in: a click on every beat, the first one high, and the loop waits at its top
            val k = countTotal - countLeft
            val delay = maxOf(0L, jRound(nextStepAt - frame))
            if (k % 4 == 0) { val cv = trigger(if (k % 16 == 0) clickHiSlot else clickLoSlot, 1.0, 0.0, false, 1f, delay, false, false); if (cv != null) cv.dry = true; countUi = (countLeft + 3) / 4; beatTick(delay) }
            val LC = S.live
            if (LC.nr && !held.isEmpty()) {
                val every = maxOf(.25, LC.nrRate); val spbC = spb(S)
                val sc = k % 16
                var m = ceil(sc / every - 1e-9).toLong()
                while (m * every < sc + 1 - 1e-9) {
                    val off = m * every - sc
                    nrTick(S, delay + jRound(off * spbC), sc, -1, off > 1e-6, every, spbC, m)
                    m++
                }
            }
            countLeft--
            if (countLeft == 0 && !countOnly) countUi = 0
            nextStepAt += spb(S)
            return
        }
        var pi = playingPat(S)
        var P = if (pi >= 0) S.pats[pi] else null
        var len = if (P != null) P.len else 16
        if (step >= len) {
            step = 0
            // the loop got shorter under the playhead: that is a top of the loop too, so an armed snapshot goes in
            // here and this very step plays from it
            val a = wrapSwap()
            if (a != null) { S = a; pi = playingPat(S); P = if (pi >= 0) S.pats[pi] else null; len = if (P != null) P.len else 16 }
        }
        // MM-P140: the Live pool's mark, the first loop top after the copy started
        if (step == 0 && tapMark < 0 && tapBuf != null) tapMark = tapN + (frame - tapBlock0).toInt()
        if (stopAfter >= 0 && fired >= stopAfter) { playing = false; return }
        // MM-P223 (Dec 23): Tape stop and Stutter work on the real mix after it is made (tapeStutter), so the step clock
        // keeps its time under them and the beat comes back exactly where the bar is
        val spb = spb(S); val rateMul = oct()
        val mute = false
        var s = step
        // MM-P99: Repeats lets the stutter go by itself after that many turns
        val stRep = FxParams.stutRepeats(fxp[FxParams.STUT_REP])
        if (fxStut && stRep > 0 && step - stutB >= stRep * stutSteps()) fxStut = false
        lastStep = s
        val s0 = s
        val at = nextStepAt - frame + (if (s % 2 == 1) S.swing / 100.0 * spb * .5 else 0.0)
        val delay = maxOf(0L, jRound(at))
        tapeNow = false
        if (P != null && !mute) {
            for (t in P.tracks) {
                if (!t.pad.audible) continue
                val ti = t.pad.index; var ts = s0
                if (ti >= 0 && ti < Project.SLOTS && padStut[ti] && !fxStut) { ts = pStutA[ti] + (step - pStutB[ti]).mod(2); if (ts >= len) ts = 0 }
                // step locks: the locked controls take this step's value, and let go again on a step without one
                val lockT = t.lockT
                if (lockT != null && ti >= 0 && ti < Project.SLOTS) for (q in 0 until lockT.size) {
                    val lockV = t.lockV!!
                    val lt = lockT[q]; val lv = if (ts < lockV[q].size) lockV[q][ts] else Float.NaN
                    val on = !lv.isNaN() && t.steps[ts]
                    if (on || lockOn[ti][lt]) { lockOn[ti][lt] = on; if (on) lockVal[ti][lt] = lv; combine(ti, lt) }
                }
                // MM-P167: a hit just played live onto this step already sounded; the loop plays it from the next pass
                val recNow = S.live.rec
                if (t.steps[ts] && dbl.skip(t.pad.key, pi, ts, -1, DoubleGuard.ANY, frame + delay, spb)) {}
                else if (t.steps[ts] && (t.chance == null || plays(t.chance!![ts].toInt()))) {
                    dbl.loop(ti, frame + delay, ts, pi, recNow)
                    // 32nd-note stutter: each hit plays again half a step later, both cut short so they never pile up
                    trigger(t.pad, rateMul, t.gap[ts] * spb / rate, false, t.gain!![ts], delay, false)
                }
                // hits between the sixteenths, at their tick inside this step
                val offs = t.offs
                if (offs != null && ts < offs.size) for (tk in offs[ts]) {
                    val tAt = delay + jRound(tk * spb / Project.TICKS)
                    if (dbl.skip(t.pad.key, pi, ts, ts * Project.TICKS + tk, DoubleGuard.ANY, frame + tAt, spb)) continue
                    dbl.loop(ti, frame + tAt, ts, pi, recNow)
                    trigger(t.pad, rateMul, spb / rate, false, .85f, tAt, false)
                }
                val nt = t.notes[ts]
                var k = 0
                // Dec 3 (Tyler): a recorded note on a sound plays like the sound does live, all the way through, unless the
                // sound is set to Stop on let go (its mode decides that in trigger); a synth note keeps its length
                val noteGate = t.pad.synth != null
                while (k < nt.size) {
                    if (!dbl.skip(t.pad.key, pi, ts, -1, nt[k], frame + delay, spb)) {
                        dbl.loop(ti, frame + delay, ts, pi, recNow)
                        trigger(t.pad, rateMul * 2.0.pow(nt[k] / 12.0), nt[k + 1] * spb / rate, noteGate, .78f, delay, false)
                    }
                    k += 2
                }
            }
        }
        tapeNow = false
        // recorded XY moves play back, unless a finger is moving that control right now
        laneSerial++
        if (P != null) for (q in 0 until P.lanePad.size) {
            val lp = P.lanePad[q]; val lt = P.laneT[q]
            if (lp < 0 || lp >= Project.SLOTS || lt < 0 || lt >= NT) continue
            laneSeen[lp][lt] = laneSerial
            val v = P.laneV[q][s]
            if (v.isNaN()) continue  // between marks a lane holds its last value
            laneVal[lp][lt] = v
            laneHeld[lp][lt] = true
            combine(lp, lt)  // a hand on the same control still wins until it lets go
        }
        // build 105: where a lane stops (a cleared lane, a loop without it) the control goes back to where it rests,
        // instead of staying stuck at the lane's last value
        for (lp in 0 until Project.SLOTS) for (lt in 0 until NT) {
            if (!laneHeld[lp][lt] || laneSeen[lp][lt] == laneSerial) continue
            laneHeld[lp][lt] = false
            combine(lp, lt)
        }
        if (s % 4 == 0) beatTick(delay)
        val L = S.live
        if (L.click && s % 4 == 0) { val cv = trigger(if (s == 0) clickHiSlot else clickLoSlot, 1.0, 0.0, false, 1f, delay, false, false); if (cv != null) cv.dry = true }
        if (L.nr && !held.isEmpty()) {
            // any rate, straight, triplet or dotted: repeat m falls at m x rate steps from the top of the loop, so a
            // triplet lands between the sixteenths at its exact time (note #18). Straight rates fire as before.
            val every = maxOf(.25, L.nrRate)
            val m0 = ceil(s / every - 1e-9).toLong()
            var m = m0
            while (m * every < s + 1 - 1e-9) {
                val off = m * every - s
                nrTick(S, delay + jRound(off * spb), s, pi, off > 1e-6, every, spb, m)
                m++
            }
        }
        val h = hHead + 1
        val i = h % hFrame.size
        hFrame[i] = frame + delay; hPat[i] = pi; hStep[i] = s; hSong[i] = songPos
        hHead = h
        fired++
        nextStepAt += spb
        step++
        if (step >= len) {
            step = 0
            loops++
            // an armed snapshot goes in here, before step 0 of the new pass is fired; a song moves on to its next
            // slot by the length of the song now playing
            val song = S.songMode
            val a = wrapSwap()
            if (a != null) S = a
            if (song) songPos = (songPos + 1) % maxOf(1, S.songLen)
        }
    }

    /** SE-7: on each beat, latched beat pads start their sound again every beatN beats; the last copy rings on. */
    private fun beatTick(delay: Long): Boolean {
        var any = false
        for (hq in 0 until held.n) { val h = held.at(hq)
            if (!h.beat) continue
            any = true
            h.beats++
            val n = maxOf(1, h.pad.edit.beatN)
            if (h.beats % n != 0) continue
            val g = if (h.mel) Theory.chordGain(h.pitches.size) else .85f
            for (p in h.pitches) trigger(h.pad, oct() * 2.0.pow(p / 12.0), 0.0, false, g, delay, false)
        }
        return any
    }

    private fun fireBeat(S: Snapshot) {
        if (!beatTick(0)) { beatOn = false; return }
        beatNextAt += 4 * spb(S)
    }

    private fun nrTick(S: Snapshot, delay: Long, s: Int, pi: Int, half: Boolean, every: Double, spb: Double, idx: Long) {
        // while playing the pattern counts from the start of the loop, so it sits on the beat the same way each time
        if (!S.live.patOn(idx)) return
        if ("rep" == S.live.arp) {
            for (hq in 0 until held.n) { val h = held.at(hq)
                if (h.flow) { pulse(h, delay, jRound(spb * every)); continue }
                val g = Theory.chordGain(h.pitches.size)
                for (p in h.pitches) nrOne(S, h, p, delay, s, pi, half, g, every, spb)
            }
        } else {
            if (arpNext(S)) nrOne(S, arpHeld!!, arpPitch, delay, s, pi, half, .85f, every, spb)
        }
    }

    private fun nrOne(S: Snapshot, h: Held, p: Int, delay: Long, s: Int, pi: Int, half: Boolean, g: Float, every: Double, spb: Double) {
        val ring = "ring" == S.live.nrStyle
        trigger(h.pad, oct() * 2.0.pow(p / 12.0), if (ring) 0.0 else spb * .9 * (if (every == .5) 1.0 else every) / rate, !ring && (h.mel || p != 0), g, delay, false)
        if (S.live.rec && pi >= 0 && !half) {
            if (h.mel) recs.add(RecEvent(RecEvent.NOTES, pi, h.pad.key, s, intArrayOf(p), if (every >= 2) 2 else 1))
            else recs.add(RecEvent(RecEvent.STEP, pi, h.pad.key, s, null, 1))
        } else if (S.live.rec && pi >= 0 && !h.mel) {
            // a triplet or dotted repeat between the sixteenths lands on the finer grid (Nov 18)
            val tick = jRound((s + (delay - jRound(nextStepAt - frame)).toDouble() / spb) * Project.TICKS)
            recs.add(RecEvent(RecEvent.OFF, pi, h.pad.key, tick.toInt(), null, 1))
        }
    }

    /* ---------- starting one voice, voiceEd() from the site ---------- */

    /** The bank volume for a pad (Nov 29): the Mixer's bank fader, apart from the pads' own levels. */
    private fun bankGain(pad: Int): Double {
        val b = snap.load()?.banks ?: return 1.0
        return if (pad < 0) 1.0 else b.getOrElse(pad / 16) { 1f }.toDouble()
    }

    private fun trigger(ps: PadSlot, rateMul: Double, durSec: Double, gate: Boolean, gain: Float, delay: Long, hold: Boolean): Voice? {
        val flip = fxRev || (ps.index >= 0 && ps.index < Project.SLOTS && padRev[ps.index])
        return trigger(ps, rateMul, durSec, gate, gain, delay, hold, flip)
    }

    private fun trigger(ps: PadSlot, rateMul: Double, durSec: Double, gate: Boolean, gain: Float, delay: Long, hold: Boolean, flip: Boolean): Voice? {
        val e = ps.edit
        val s = ps.sample
        val N = s.data.size
        if (N < 2) return null
        if (ps.synth != null) return synthTrigger(ps, rateMul, durSec, gate, gain, delay, hold)
        val rev = e.rev != flip
        var d = if (rev) s.reversedData() else s.data
        var a = e.st * N; var z = e.en * N
        val pm = if (ps.index >= 0 && ps.index < Project.SLOTS) pMod[ps.index] else null
        if (pm != null && pm[T_START] > 0) a = minOf(z - .005 * s.rate, a + (z - a) * minOf(.95, pm[T_START].toDouble()))
        if (rev) { val a2 = N - z; z = N - a; a = a2 }
        val len = maxOf(.005 * s.rate, z - a)
        val tuneR = 2.0.pow(e.semis() / 12.0)
        // Re-pitch by key keeps the length in auto mode, so a re-pitched loop stays the length it was
        val tapeR = if ("key" == e.apKind) 2.0.pow((e.tune + e.fine / 100.0) / 12.0) else tuneR
        var r = maxOf(.05, rateMul * tuneR)
        val lvl = gain * e.vol * bankGain(ps.index) * (if (e.norm) minOf(10.0, .95 / s.regionPeak(e.st, e.en)) else 1.0)
        // SE-1: Stretch (tape) moves time at the pitch's speed; Grain keeps time at 1; auto keeps the length of notes
        // played as keys, chords and roll notes, and lets the Doctor's own Tune stay tape. Tape stop is always tape.
        val sustain = hold && ("sustain" == e.held || sustainNow)
        var timeR: Double
        if (tapeNow || "stretch" == e.pitch) timeR = r
        else if ("grain" == e.pitch) timeR = 1.0
        else timeR = if (abs(rateMul - 1) > .0006) maxOf(.05, tapeR) else maxOf(.05, rateMul * tapeR)
        // SE-4: a loop plays at the mess's tempo; Grain keeps its pitch (Stretch and tape stop change it, like tape)
        if (s.bpm > 0 && spbNow > 0) {
            val fit = rate * 15.0 / spbNow / s.bpm
            if (abs(fit - 1) > 1e-4) { if (tapeNow || "stretch" == e.pitch) { r *= fit; timeR *= fit } else timeR *= fit }
        }
        var grain = sustain || abs(timeR - r) > 1e-9
        // SE-3: a baked version already has the new pitch at the old length, so it plays like tape at the time rate
        var incR = r
        if (grain && !sustain && !rev) {
            val bk = s.bakedFor(r / timeR)
            if (bk != null && bk.size == N) { d = bk; incR = timeR; grain = false; bakedPlays++ }
        }
        if (grain && !sustain && ps.index >= 0 && ps.index < Project.SLOTS) grainUsed[ps.index] = true
        val natural = len / s.rate / timeR
        val g = "gate" == e.mode || gate
        val play = if (hold) 600.0 else if (e.loop) (if (durSec > 0) durSec else natural) else (if (g && durSec > 0) minOf(durSec, natural) else natural)
        val att = minOf(e.att + (if (pm != null) maxOf(0f, pm[T_ATT]) else 0f), play * .9)
        val fade = minOf(maxOf(e.rel + (if (pm != null) maxOf(0f, pm[T_REL]) else 0f), .004), maxOf(.002, play - att))

        val v = freeVoice()
        v.active = true; v.preview = false; v.dry = false; v.hold = hold; v.releasing = false; v.choked = false
        v.d = d; v.a = maxOf(0.0, floor(a)).toInt(); v.len = len; v.zEnd = minOf(N.toDouble(), ceil(a + len)).toInt()
        v.pos = 0.0; v.inc = incR * s.rate / rate; v.loop = e.loop; v.loopFrom = 0.0; v.glideLeft = 0; v.glideMul = 1.0
        v.grain = grain; v.frozen = false; v.flow = false; v.pulseAt = -1; v.srate = s.rate.toDouble(); v.syn = false
        if (grain) {
            v.tPos = 0.0; v.tInc = timeR * s.rate / rate
            v.gStep = 1.0 / maxOf(64.0, GRAIN_SEC * rate)
            // the first head starts at its loudest so the attack is not faded in; the second waits half a grain
            v.g0 = 0.0; v.gp0 = .5; v.g1 = 0.0; v.gp1 = 0.0
            // SE-5: where a held sustain freezes, partway in, after the attack
            v.sus = if (sustain) minOf(maxOf(minOf(.06 * s.rate, len * .45), len * .45), 1.5 * s.rate) else -1.0
        }
        lastVoice = v
        v.delay = delay; v.t = 0
        v.playLen = maxOf(1L, jRound(play * rate)); v.attF = jRound(att * rate); v.fadeF = maxOf(1L, jRound(fade * rate))
        v.lvl = lvl.toFloat()
        val x = (e.pan + 1) / 2
        v.gl = minOf(1.0, sqrt(2.0) * cos(x * PI / 2)).toFloat()
        v.gr = minOf(1.0, sqrt(2.0) * sin(x * PI / 2)).toFloat()
        v.pad = ps.index; v.choke = e.choke; v.startAbs = frame + delay; v.chokeAt = Long.MAX_VALUE; v.chokeG = 1f; v.lastEnv = 0f
        v.relLeft = 0; v.relLen = 1; v.relFrom = 0f
        v.py2 = 0f; v.py1 = v.py2; v.px2 = v.py1; v.px1 = v.px2
        v.fxRvb = e.rvb.toFloat(); v.fxEcho = e.echo.toFloat(); v.fxDirt = e.dirt.toFloat(); v.fxCrush = e.crush.toFloat()
        v.fxChorus = e.chorus.toFloat(); v.fxWob = e.wob.toFloat(); v.fxWobRate = e.wobRate.toFloat()
        v.wobPh = 0.0; v.chPh = 0.0; v.chW = 0; v.crushCnt = 0; v.crushVal = 0f; v.dTone = 0f; v.bendMul = 1.0; v.volMul = 1f; v.panX = e.pan
        if (v.chUsed) { v.chBuf.fill(0f); v.chUsed = false }
        if (e.echo > 0 || (ps.index >= 0 && ps.index < Project.SLOTS && padEcho[ps.index] > 0)) sEchoDiv = e.echoT
        triggers++
        setFilter(v, e.tone)
        if (e.choke > 0) {
            for (o in pool) if (o !== v && o.active && !o.preview && o.choke == e.choke && o.startAbs < v.startAbs) o.chokeAt = minOf(o.chokeAt, v.startAbs)
        }
        return v
    }

    /**
     * SE-11: start a synth note. Pitch 0 is middle C. Mono and Acid keep one voice per pad: a note that arrives
     * while the last one's gate is open slides there instead of starting over.
     */
    private fun synthTrigger(ps: PadSlot, rateMul: Double, durSec: Double, gate: Boolean, gain: Float, delay: Long, hold: Boolean): Voice {
        val e = ps.edit
        val sp = ps.synth!!
        val hz = 261.6256 * rateMul * 2.0.pow(e.semis() / 12.0)
        val mode = sp.get("mode").toInt()
        val spbSec = spbNow / rate
        // how long the gate stays open: held notes until let go; Roll notes their length (acid a hair longer, so
        // touching notes slide); steps one step (acid half, for the bounce); a ring with no length, its own decay
        val gateSec: Double
        if (hold) gateSec = -1.0
        else if (durSec > 0 && gate) gateSec = if (mode == 2) durSec + .004 else durSec * .97
        else if (durSec > 0) gateSec = minOf(durSec, spbSec) * (if (mode == 2) .5 else .9)
        else gateSec = Synth.ringSec(sp)
        var v: Voice? = null
        var slide = false
        if (mode != 0) {
            for (o in pool) {
                if (o.active && o.syn && !o.preview && o.pad == ps.index && o.chokeAt == Long.MAX_VALUE) {
                    if (o.sv.gate && (o.synOff < 0 || o.t < o.synOff) && delay <= 0) { v = o; slide = true }
                    else if (v == null) { startRelease(o, .004f) }
                }
            }
        }
        if (v != null) {
            // the same voice slides to the new note; its gate now ends with this one
            v.sv.source(ps.grainSrc)
            v.sv.noteOn(sp, hz, gain, rate, true)
            v.hold = hold
            v.synOff = if (gateSec < 0) -1 else v.t + jRound(gateSec * rate)
            v.playLen = if (gateSec < 0) v.t + 600L * rate else v.synOff + jRound(v.sv.releaseSec() * rate)
            lastVoice = v
            triggers++
            return v
        }
        v = freeVoice()
        v.active = true; v.preview = false; v.dry = false; v.hold = hold; v.releasing = false; v.choked = false
        v.syn = true; v.grain = false; v.frozen = false; v.flow = false; v.pulseAt = -1; v.loop = false
        v.d = ps.sample.data; v.a = 0; v.len = 1.0; v.zEnd = v.d!!.size; v.pos = 0.0; v.loopFrom = 0.0
        v.inc = 1.0; v.glideLeft = 0; v.glideMul = 1.0; v.srate = rate.toDouble()
        v.sv.source(ps.grainSrc)
        v.sv.noteOn(sp, hz, gain, rate, false)
        v.synOff = if (gateSec < 0) -1 else jRound(gateSec * rate)
        v.playLen = if (gateSec < 0) 600L * rate else v.synOff + jRound(v.sv.releaseSec() * rate)
        v.attF = 0; v.fadeF = maxOf(1L, jRound(.003 * rate))
        v.lvl = (e.vol * bankGain(ps.index)).toFloat()
        lastVoice = v
        v.delay = delay; v.t = 0
        val x = (e.pan + 1) / 2
        v.gl = minOf(1.0, sqrt(2.0) * cos(x * PI / 2)).toFloat()
        v.gr = minOf(1.0, sqrt(2.0) * sin(x * PI / 2)).toFloat()
        v.pad = ps.index; v.choke = e.choke; v.startAbs = frame + delay; v.chokeAt = Long.MAX_VALUE; v.chokeG = 1f; v.lastEnv = 0f
        v.relLeft = 0; v.relLen = 1; v.relFrom = 0f
        v.py2 = 0f; v.py1 = v.py2; v.px2 = v.py1; v.px1 = v.px2
        v.fxRvb = e.rvb.toFloat(); v.fxEcho = e.echo.toFloat(); v.fxDirt = e.dirt.toFloat(); v.fxCrush = e.crush.toFloat()
        v.fxChorus = e.chorus.toFloat(); v.fxWob = e.wob.toFloat(); v.fxWobRate = e.wobRate.toFloat()
        v.wobPh = 0.0; v.chPh = 0.0; v.chW = 0; v.crushCnt = 0; v.crushVal = 0f; v.dTone = 0f; v.bendMul = 1.0; v.volMul = 1f; v.panX = e.pan
        if (v.chUsed) { v.chBuf.fill(0f); v.chUsed = false }
        if (e.echo > 0 || (ps.index >= 0 && ps.index < Project.SLOTS && padEcho[ps.index] > 0)) sEchoDiv = e.echoT
        triggers++
        setFilter(v, e.tone)
        if (e.choke > 0) {
            for (o in pool) if (o !== v && o.active && !o.preview && o.choke == e.choke && o.startAbs < v.startAbs) o.chokeAt = minOf(o.chokeAt, v.startAbs)
        }
        return v
    }

    private fun setFilter(v: Voice, tone: Double) {
        v.y2 = 0f; v.y1 = v.y2; v.x2 = v.y1; v.x1 = v.x2
        if (tone == 0.0) { v.filt = false; return }
        val lp = tone < 0
        var f = if (lp) 18000 * (250.0 / 18000).pow(-tone) else 20 * (3000.0 / 20).pow(tone)
        f = minOf(f, rate * .45)
        val w = 2 * PI * f / rate; val cs = cos(w); val al = sin(w) / (2 * .7071)
        val b0: Double; val b1: Double; val b2: Double; val a0 = 1 + al; val a1 = -2 * cs; val a2 = 1 - al
        if (lp) { b0 = (1 - cs) / 2; b1 = 1 - cs; b2 = (1 - cs) / 2 }
        else { b0 = (1 + cs) / 2; b1 = -(1 + cs); b2 = (1 + cs) / 2 }
        v.b0 = (b0 / a0).toFloat(); v.b1 = (b1 / a0).toFloat(); v.b2 = (b2 / a0).toFloat(); v.a1 = (a1 / a0).toFloat(); v.a2 = (a2 / a0).toFloat()
        v.filt = true
    }

    @JvmField var stolen = 0

    private fun shedVoice() {
        var n = 0
        for (v in pool) if (v.active && v.chokeAt == Long.MAX_VALUE) n++
        if (n < VOICE_CAP) return
        var q: Voice? = null; var ql = Float.MAX_VALUE
        for (v in pool) {
            if (!v.active || v.preview || v.chokeAt != Long.MAX_VALUE || v.startAbs > frame) continue
            // fading voices go first, then the quietest of the rest
            val l = abs(v.lastEnv) * v.lvl * (if (v.releasing) .25f else 1f) * (if (v.hold) 4f else 1f)
            if (l < ql) { ql = l; q = v }
        }
        if (q != null) { q.chokeAt = frame; stolen++ }
    }

    private fun freeVoice(): Voice {
        shedVoice()
        var best: Voice? = null
        for (v in pool) if (!v.active) return v
        for (v in pool) if (!v.preview && (best == null || v.t > best.t)) best = v
        return best ?: pool[0]
    }

    /**
     * A square wave, on for the first half of each period, with each edge ramped over [r] of a period (Dec 15, MM-P82:
     * a hard 1 to 0 jump is an audible click). [ph] runs 0 until 1.
     */
    private fun softSquare(ph: Double, r: Double): Float {
        val rr = maxOf(1e-6, minOf(.25, r))
        return when {
            ph < rr / 2 -> (.5 + ph / rr).toFloat()
            ph < .5 - rr / 2 -> 1f
            ph < .5 + rr / 2 -> (.5 - (ph - .5) / rr).toFloat()
            ph < 1 - rr / 2 -> 0f
            else -> (.5 + (ph - 1) / rr).toFloat()
        }
    }

    private fun release(v: Voice) {
        if (!v.active) return
        startRelease(v, 0f)
    }

    private fun startRelease(v: Voice, minSec: Float) {
        if (!v.active || v.releasing) return
        if (v.delay > 0) { v.active = false; return }
        if (v.syn && minSec <= 0) {
            // a synth lets go through its own release; the engine's fade only tidies the very end
            v.sv.noteOff()
            v.synOff = -1
            v.playLen = minOf(v.playLen, v.t + jRound(v.sv.releaseSec() * rate))
            return
        }
        v.releasing = true
        v.relLen = maxOf(1L, jRound(maxOf(if (minSec > 0) minSec.toDouble() else .015, if (v.hold) relOf(v) else minSec.toDouble()) * rate))
        v.relLeft = v.relLen
        v.relFrom = v.lastEnv
    }

    private fun relOf(v: Voice): Double = maxOf(.015, v.fadeF / rate.toDouble())

    /* ---------- mixing ---------- */

    private fun mix(out: FloatArray, off: Int, n: Int) {
        val chokeK = exp(-1.0 / (.006 * rate)).toFloat()
        val gateDiv = maxOf(1.0, spbNow * gateSteps)
        // MM-P99: Pump's rate and release, Crush's bits and rate, Dirty's drive and tone
        val pumpLen = FxParams.pumpSteps(fxp[FxParams.PUMP_RATE]); val pumpPow = FxParams.pumpPow(fxp[FxParams.PUMP_REL]); val pumpDepth = fxp[FxParams.PUMP_DEPTH]
        // Release's curve as a table once a block (a pow for every sample of every pumped voice was the speed test's
        // regression); 3 is the old cube, worked out directly as before
        val pumpCube = abs(pumpPow - 3.0) < 1e-6
        if (!pumpCube && pumpPowNow != pumpPow) { pumpPowNow = pumpPow; for (i in 0..256) pumpCurve[i] = (1 - i / 256.0).pow(pumpPow).toFloat() }
        val bitShift = (fxp[FxParams.CRUSH_BITS] - .5f) * 8f; val holdMul = FxParams.crushHold(fxp[FxParams.CRUSH_RATE])
        val driveMul = FxParams.driveMul(fxp[FxParams.DIRT_DRIVE])
        val dTone = fxp[FxParams.DIRT_TONE]; val dToneA = if (dTone > .97f) 1f else (1 - exp(-2 * PI * FxParams.toneHz(dTone) / rate)).toFloat()
        val SN = snap.load()
        for (v in pool) {
            if (!v.active) continue
            if (v.syn && SN != null && v.pad >= 0 && v.pad < SN.pads.size) {
                // knob turns reach notes already sounding
                val cp = SN.pads[v.pad]
                if (cp != null && cp.synth != null && cp.synth.kind === v.sv.patch?.kind) v.sv.read(cp.synth)
            }
            var k = 0
            if (v.delay > 0) {
                val skip = minOf(v.delay, n.toLong())
                v.delay -= skip
                k = skip.toInt()
                if (v.delay > 0) continue
            }
            val d = v.d!!
            val p = if (v.pad >= 0 && v.pad < Project.SLOTS) v.pad else -1
            // what this pad adds right now (XY, per-pad and per-bus effects)
            // MM-P220: each fader from where it was at the start of the block (0) to where it glides by its end (1)
            var dirt = v.fxDirt + (if (p >= 0) dirtS[p] else 0f); var crush = v.fxCrush + (if (p >= 0) crushS[p] else 0f)
            var chorus = v.fxChorus + (if (p >= 0) chorS[p] else 0f); var wob = v.fxWob + (if (p >= 0) padWob[p] else 0f)
            var dirt0 = v.fxDirt + (if (p >= 0) dirtZ[p] else 0f); var crush0 = v.fxCrush + (if (p >= 0) crushZ[p] else 0f)
            var chorus0 = v.fxChorus + (if (p >= 0) chorZ[p] else 0f)
            val gate = if (p >= 0) padGate[p] else 0f; val ring = if (p >= 0) ringS[p] else 0f; val ring0 = if (p >= 0) ringZ[p] else 0f
            // Dec 16 (critical review CR-2): Gate and Pump glide from last block's amount to this one's across the block,
            // so switching them on or off mid-note is a ramp, not a step
            val gate0 = if (p >= 0) padGate0[p] else 0f; val pump0 = if (p >= 0) padPump0[p] else 0f
            val rvbS = minOf(1f, v.fxRvb + (if (p >= 0) rvbSm[p] else 0f)); val echoS = minOf(1f, v.fxEcho + (if (p >= 0) echoSm[p] else 0f))
            val rvbS0 = minOf(1f, v.fxRvb + (if (p >= 0) rvbZ[p] else 0f)); val echoS0 = minOf(1f, v.fxEcho + (if (p >= 0) echoZ[p] else 0f))
            val vol = (if (p >= 0) volS[p] else 1f) * v.volMul; val vol0 = (if (p >= 0) volZ[p] else 1f) * v.volMul
            var gl = v.gl; var gr = v.gr
            if (p >= 0 && padPan[p] != 0f) {
                val x = maxOf(0.0, minOf(1.0, (v.panX + padPan[p] + 1) / 2))
                gl = minOf(1.0, sqrt(2.0) * cos(x * PI / 2)).toFloat()
                gr = minOf(1.0, sqrt(2.0) * sin(x * PI / 2)).toFloat()
            }
            if (dirt > 1) dirt = 1f; if (crush > 1) crush = 1f; if (chorus > 1) chorus = 1f; if (wob > 1) wob = 1f
            if (dirt0 > 1) dirt0 = 1f; if (crush0 > 1) crush0 = 1f; if (chorus0 > 1) chorus0 = 1f
            val pump = if (p >= 0) padPump[p] else 0f; val warm = if (p >= 0) warmS[p] else 0f; val phaser = if (p >= 0) phasS[p] else 0f
            val warm0 = if (p >= 0) warmZ[p] else 0f; val phaser0 = if (p >= 0) phasZ[p] else 0f
            // Dirt and Crush are worked out at the most they will reach and blended in, so they fade in and out smoothly
            // fix list F3 (Dec 23): the top glides back down once the fader settles, so the drive at a fader value no longer
            // depends on the way the fader came; Dirt's drive runs on a line from the block's start top to its end top
            val dirtM1 = minOf(1f, maxOf(dirt, v.fxDirt + (if (p >= 0) dirtTop[p] else 0f)))
            val dirtM0 = minOf(1f, maxOf(dirt0, v.fxDirt + (if (p >= 0) dirtTopZ[p] else 0f)))
            val dirtM = maxOf(dirtM0, dirtM1)
            val crushM = minOf(1f, maxOf(maxOf(crush, crush0), v.fxCrush + (if (p >= 0) crushTop[p] else 0f)))
            val freeze = p >= 0 && padFreeze[p] > .5f
            if (!freeze) v.frzA = -1.0
            // where we are in the beat, for Pump: steps since the loop's top, a beat is four steps
            val spbV = if (spbNow > 0) spbNow else rate * 60.0 / 120 / 4
            val k0 = k
            // the phaser's sweep moves slowly, so once a block is enough
            var phC = 0f
            if (phaser > 0 || phaser0 > 0) { phC = (.55 + .4 * sin(v.phPh)).toFloat(); v.phPh += 2 * PI * .35 * (n - k) / rate }
            val beat0 = if (playing) (this.step - countLeft - (nextStepAt - (frame + k)) / spbV) else (frame + k) / spbV
            val drive1 = 1 + dirtM1 * 9 * driveMul; val driveN1 = (1 / tanh(drive1.toDouble())).toFloat()
            val drive0 = 1 + dirtM0 * 9 * driveMul; val driveN0 = (1 / tanh(drive0.toDouble())).toFloat()
            val hold = maxOf(1, ((1 + crushM * 11) * holdMul).toInt())
            val step = if (crushM > 0) 2.0.pow((-maxOf(1f, 15 - crushM * 12 + bitShift * crushM)).toDouble()).toFloat() else 0f
            val glideOn = p >= 0
            val wobInc = 2 * PI * (.3 + v.fxWobRate * 5.7) / rate; val chInc = 2 * PI * .8 / rate
            val dst = if (v.dry) dryBuf else out
            while (k < n) {
                // envelope
                var env: Float
                if (v.releasing) {
                    if (v.relLeft <= 0) { v.active = false; break }
                    env = v.relFrom * (v.relLeft / v.relLen.toFloat())
                    v.relLeft -= 1  // not v.relLeft--: Kotlin boxes the unused old value there
                } else {
                    if (v.t >= v.playLen) { v.active = false; break }
                    if (v.attF > 0 && v.t < v.attF) env = v.lvl * (v.t / v.attF.toFloat())
                    else if (v.t >= v.playLen - v.fadeF) env = v.lvl * ((v.playLen - v.t) / v.fadeF.toFloat())
                    else env = v.lvl
                    v.lastEnv = env
                }
                if (v.chokeAt != Long.MAX_VALUE && frame + k >= v.chokeAt) {
                    v.chokeG *= chokeK
                    if (v.chokeG < 1e-4f || frame + k - v.chokeAt > .05 * rate) { v.active = false; break }
                    env *= v.chokeG
                }
                // read the sound
                var smp: Float
                if (v.syn) {
                    if (v.t == v.synOff) v.sv.noteOff()
                    var sm = v.inc * v.bendMul
                    if (p >= 0) sm *= padRateFrom[p] + (padRateTo[p] - padRateFrom[p]) * ((frame + k - blockStart) / maxOf(1, blockLen).toDouble())
                    if (wob > 0) sm *= 1 + wob * .025 * sin(v.wobPh)
                    smp = v.sv.next(sm)
                    if (v.sv.done()) { v.active = false; break }
                } else if (v.grain) {
                    if (!v.loop && !v.frozen && v.tPos >= v.len) { v.active = false; break }
                    smp = HANN[(v.gp0 * 1024).toInt()] * gRead(v, d, v.g0) + HANN[(v.gp1 * 1024).toInt()] * gRead(v, d, v.g1)
                } else {
                    var pos = v.pos
                    if (v.loop) { val span = maxOf(1.0, v.len - v.loopFrom); while (pos >= v.len) pos -= span; v.pos = pos }
                    var i = v.a + pos.toInt()
                    if (i >= v.zEnd - 1 || i >= d.size - 1) {
                        if (!v.loop) { v.active = false; break }
                        i = minOf(v.zEnd, d.size) - 2
                    }
                    val fr = pos - floor(pos)
                    smp = (d[i] + (d[i + 1] - d[i]) * fr).toFloat()
                }
                // SE-6 flow: repeat pulses the volume of one long note instead of restarting it
                if (v.flow) {
                    val pf: Float
                    if (v.pulseAt < 0) pf = .12f
                    else {
                        // a 2 ms rise from the floor to full, then a fall back to the floor over the pulse
                        val dt = frame + k - v.pulseAt
                        if (dt < 0) pf = .12f
                        else if (dt < 96) pf = .12f + .88f * (dt / 96f)
                        else pf = .12f + .88f * maxOf(0.0, 1 - (dt - 96) / maxOf(1L, v.pulseLen).toDouble()).toFloat()
                    }
                    env *= pf
                }
                if (v.filt) {
                    val y = v.b0 * smp + v.b1 * v.x1 + v.b2 * v.x2 - v.a1 * v.y1 - v.a2 * v.y2
                    v.x2 = v.x1; v.x1 = smp; v.y2 = v.y1; v.y1 = y; smp = y
                }
                if (p >= 0) {
                    if (pfOn[p]) {
                        val c = pfC[p]
                        val y = c[0] * smp + c[1] * v.px1 + c[2] * v.px2 - c[3] * v.py1 - c[4] * v.py2
                        v.px2 = v.px1; v.px1 = smp; v.py2 = v.py1; v.py1 = y; smp = y
                    } else { v.py1 = smp; v.py2 = v.py1; v.px1 = v.py2; v.px2 = v.px1 }
                }
                // the doctor's effects and the pad's live ones (MM-P220: each one's amount on its line through the block)
                val fr = if (glideOn) ((frame + k - blockStart).toFloat() / blockLen).coerceIn(0f, 1f) else 1f
                if (dirtM > 0) {
                    val da = dirt0 + (dirt - dirt0) * fr
                    val dm = dirtM0 + (dirtM1 - dirtM0) * fr
                    val drive = drive0 + (drive1 - drive0) * fr; val driveN = driveN0 + (driveN1 - driveN0) * fr
                    var dd = tanh((smp * drive).toDouble()).toFloat() * driveN * (1 - da * .35f)
                    if (dToneA < 1f) { v.dTone += (dd - v.dTone) * dToneA; dd = v.dTone }
                    if (dm > 1e-6f) smp += (dd - smp) * minOf(1f, da / dm)
                }
                if (crushM > 0) {
                    if (--v.crushCnt <= 0) { v.crushCnt = hold; v.crushVal = jRound(smp / step) * step }
                    smp += (v.crushVal - smp) * ((crush0 + (crush - crush0) * fr) / crushM)
                }
                if (ring > 0 || ring0 > 0) { val ra = ring0 + (ring - ring0) * fr; smp = smp * (1 - ra) + smp * sin(2 * PI * ringHz * (frame + k) / rate).toFloat() * ra }
                if (gate > 0 || gate0 > 0) {
                    val g = gate0 + (gate - gate0) * ((frame + k - blockStart).toFloat() / blockLen).coerceIn(0f, 1f)
                    smp *= 1 - g * (1 - softSquare(((frame + k) % gateDiv.toLong()) / gateDiv, rate * rampSec / gateDiv))
                }
                if (warm > 0 || warm0 > 0) {
                    // a cheap tanh (x(27 + x^2) / (27 + 9x^2)) for the warmth
                    val wa = warm0 + (warm - warm0) * fr
                    val xw = smp * (1 + 2 * wa); val x2 = xw * xw
                    val sat = if (abs(xw) > 3) sign(xw) else xw * (27 + x2) / (27 + 9 * x2)
                    smp = smp * (1 - wa * .4f) + sat * wa * .55f
                }
                if (phaser > 0 || phaser0 > 0) {
                    // four first-order all-passes swept by a slow sine (set once a block), mixed with the dry sound
                    val c = phC; val x0 = smp
                    val y1 = -c * x0 + v.ap1; v.ap1 = x0 + c * y1
                    val y2 = -c * y1 + v.ap2; v.ap2 = y1 + c * y2
                    val y3 = -c * y2 + v.ap3; v.ap3 = y2 + c * y3
                    val y4 = -c * y3 + v.ap4; v.ap4 = y3 + c * y4
                    val pa = phaser0 + (phaser - phaser0) * fr
                    smp = x0 * (1 - .5f * pa) + y4 * .5f * pa
                }
                if (pump > 0 || pump0 > 0) {
                    val pu = pump0 + (pump - pump0) * ((frame + k - blockStart).toFloat() / blockLen).coerceIn(0f, 1f)
                    // a duck on every beat that comes back up before the next: the sidechain sound
                    val bp = ((((beat0 + (k - k0) / spbV) % pumpLen) + pumpLen) % pumpLen) / pumpLen
                    val xr = (1 - bp).toFloat()
                    // Dec 15 (MM-P82): the duck eases in over 4 ms instead of landing in one sample (that was the click)
                    val ease = minOf(1.0, bp * 4 * spbV / (rate * .004)).toFloat()
                    val duck = if (pumpCube) xr * xr * xr else { val t = (bp * 256).toFloat().coerceIn(0f, 255.999f); val ti = t.toInt(); pumpCurve[ti] + (pumpCurve[ti + 1] - pumpCurve[ti]) * (t - ti) }
                    smp *= 1 - pu * pumpDepth * duck * ease
                }
                smp *= env * (vol0 + (vol - vol0) * fr)
                var sl = smp; var sr = smp
                // MM-P220: the chorus line is always fed, so a Chorus that fades in reads real sound, not an empty line
                if (p >= 0) { v.chBuf[v.chW and 2047] = smp; v.chUsed = true }
                if (chorus > 0 || chorus0 > 0) {
                    val cb = v.chBuf
                    if (p < 0) { cb[v.chW and 2047] = smp; v.chUsed = true }
                    val m = sin(v.chPh)
                    val dl = (.012 + .006 * m) * rate; val dr = (.012 - .006 * m) * rate
                    val tl = chRead(cb, v.chW - dl); val tr = chRead(cb, v.chW - dr)
                    if (p < 0) v.chW++
                    v.chPh += chInc
                    val ca = chorus0 + (chorus - chorus0) * fr
                    sl = smp * (1 - .5f * ca) + tl * .7f * ca
                    sr = smp * (1 - .5f * ca) + tr * .7f * ca
                }
                if (p >= 0) v.chW++
                val o = (off + k) * 2
                val ol = sl * gl; val or = sr * gr
                dst[o] += ol
                dst[o + 1] += or
                if (rvbS > 0 || rvbS0 > 0) { val ra = rvbS0 + (rvbS - rvbS0) * fr; rvbIn[o] += ol * ra; rvbIn[o + 1] += or * ra }
                if (echoS > 0 || echoS0 > 0) { val ea = echoS0 + (echoS - echoS0) * fr; echoIn[o] += ol * ea; echoIn[o + 1] += or * ea }
                var rm = v.bendMul
                if (p >= 0) rm *= padRateFrom[p] + (padRateTo[p] - padRateFrom[p]) * ((frame + k - blockStart) / maxOf(1, blockLen).toDouble())
                if (wob > 0) { rm *= 1 + wob * .025 * sin(v.wobPh); v.wobPh += wobInc }
                if (warm > 0) { rm *= 1 + warm * .004 * sin(v.wobPh * .15); if (wob <= 0) v.wobPh += wobInc }
                if (v.grain) {
                    val pi = v.inc * rm
                    v.g0 += pi; v.g1 += pi
                    v.gp0 += v.gStep; v.gp1 += v.gStep
                    if (!v.frozen && !freeze) {
                        v.tPos += v.tInc
                        if (v.loop && v.tPos >= v.len) v.tPos -= maxOf(1.0, v.len - v.loopFrom)
                        if (v.sus >= 0 && !v.releasing && v.tPos >= v.sus) { v.frozen = true; v.tPos = v.sus }
                    }
                    if (v.gp0 >= 1) { v.gp0 -= 1; v.g0 = grainStart(v, d, v.g1) }
                    if (v.gp1 >= 1) { v.gp1 -= 1; v.g1 = grainStart(v, d, v.g0) }
                } else if (!v.syn) {
                    if (freeze) {
                        // Freeze: rock back and forth in a 60 ms window where the sound was, so it holds without clicks
                        if (v.frzA < 0) v.frzA = v.pos
                        v.pos += v.inc * rm * v.frzDir
                        val win = .06 * (if (v.d != null) rate else rate)
                        if (v.pos > v.frzA + win) { v.pos = v.frzA + win; v.frzDir = -1 }
                        else if (v.pos < v.frzA) { v.pos = v.frzA; v.frzDir = 1 }
                    } else { v.frzDir = 1; v.pos += v.inc * rm }
                }
                if (v.glideLeft > 0) { v.inc *= v.glideMul; v.glideLeft-- }
                // a frozen note does not run out (its release still fades it)
                if (!freeze || v.releasing) v.t++
                k++
            }
        }
    }

    /** Scratch for grainStart, audio thread only. */
    private val gRef = FloatArray(32)

    /**
     * Where a head starts its next grain: where time is now (or around the frozen point, with a little drift so a
     * sustain never buzzes), nudged by up to 8 ms to where it best lines up with the grain fading out, so the two
     * don't cancel each other where they overlap (the warble of a plain grain shifter on tones).
     */
    private fun grainStart(v: Voice, d: FloatArray, other: Double): Double {
        val x = if (v.frozen) v.sus + (rnd.nextDouble() - .5) * .024 * v.srate else v.tPos
        // heads that read at time's own speed are already in line: nothing to search
        if (!v.frozen && abs(v.inc - v.tInc) < 1e-9) return x
        val r = minOf(.008 * v.srate, 400.0).toInt()
        val inc = maxOf(.25, v.inc) * 8
        // what the fading grain is about to play, read once
        for (n in 0 until 32) gRef[n] = gRead(v, d, other + n * inc)
        var best = x; var bestC = -1e30
        val span = 31 * inc
        // coarse pass every 4 samples, then the 3 either side of the winner
        for (pass in 0 until 2) {
            val c0 = best
            val lo = if (pass == 0) -r else -3; val hi = if (pass == 0) r else 3; val stp = if (pass == 0) 4 else 1
            var dl = lo
            while (dl <= hi) {
                val cand = (if (pass == 0) x else c0) + dl
                // a Java "continue" in a for loop: the step still happens
                if (cand >= 0) {
                    var c = 0.0
                    if (cand + span < v.len - 2 && v.a + cand + span < minOf(v.zEnd, d.size) - 2) {
                        // all inside the sound: plain reads, no wrapping or bounds to check
                        val at = v.a + cand
                        for (n in 0 until 32) c += gRef[n] * d[(at + n * inc).toInt()]
                    } else for (n in 0 until 32) c += gRef[n] * gRead(v, d, cand + n * inc)
                    if (c > bestC) { bestC = c; best = cand }
                }
                dl += stp
            }
        }
        return maxOf(0.0, best)
    }

    /* ---------- the sound effects' two shared spaces: a reverb and a tempo echo ---------- */

    private val combL: Array<FloatArray> = Array(4) { c -> FloatArray(maxOf(1, COMB[c] * rate / 44100)) }
    private val combR: Array<FloatArray> = Array(4) { c -> FloatArray(maxOf(1, (COMB[c] + 23) * rate / 44100)) }
    private val apL: Array<FloatArray> = Array(2) { a -> FloatArray(maxOf(1, ALLP[a] * rate / 44100)) }
    private val apR: Array<FloatArray> = Array(2) { a -> FloatArray(maxOf(1, (ALLP[a] + 23) * rate / 44100)) }
    private val combI = IntArray(4); private val apI = IntArray(2)
    private val combZL = FloatArray(4); private val combZR = FloatArray(4)
    private var rvbSize = .5f
    private val sEchoL: FloatArray
    private val sEchoR: FloatArray
    private var sEchoW = 0
    private var sEchoT = -1.0
    private var sEchoDiv = 1
    private var sbL = 0f; private var sbR = 0f
    private var mtL = 0f; private var mtR = 0f; private var mdL = 0f; private var mdR = 0f
    private var mcL = 0f; private var mcR = 0f; private var mcCnt = 0
    private var rvbIn = FloatArray(BLOCK_MAX * 2); private var echoIn = FloatArray(BLOCK_MAX * 2)
    private var busLevel = 0f
    /** MM-P195: frames the spaces keep running after the last send, so nothing that went in is left trapped. */
    private var busHold = 0
    /** MM-P218: the pads' shared reverb, the new design (the four combs above stay for Settings' Old reverb). */
    private val verb = Verb(rate)

    private fun soundBuses(out: FloatArray, mixIn: FloatArray, frames: Int) {
        // fix list F10 (Dec 23): Settings' Old reverb switch empties the design it switches to, so an A/B never plays
        // back a fragment left in it from the last time
        val old = Verb.useOld
        if (old != busOld) {
            busOld = old
            if (old) { for (b in combL) b.fill(0f); for (b in combR) b.fill(0f); for (b in apL) b.fill(0f); for (b in apR) b.fill(0f); combZL.fill(0f); combZR.fill(0f) }
            else verb.clear()
        }
        // fix list F16: the Freeze grab feeds the pads' own sound in (10 ms in and out, so it never clicks)
        if (grabLeft > 0) {
            for (k in 0 until frames) {
                if (grabLeft <= 0) break
                val e = minOf(1f, minOf(grabAt, grabLeft) / GRAB_EDGE.toFloat()) * .5f
                rvbIn[k * 2] += mixIn[k * 2] * e; rvbIn[k * 2 + 1] += mixIn[k * 2 + 1] * e
                grabAt++; grabLeft--
            }
        }
        val frz = fxFreeze && grabLeft <= 0
        var peak = 0f
        for (k in 0 until frames * 2) peak = maxOf(peak, maxOf(abs(rvbIn[k]), abs(echoIn[k])))
        val div = (sEchoDiv.coerceIn(0, 3) + 1).toDouble()
        val dt = minOf((sEchoL.size - 1).toLong(), jRound(spbNow * div)).toInt()
        // MM-P195 (Dec 23): after the last send the spaces keep running until their longest delay has had time to give
        // back what went in (a 10 ms click used to go in and get trapped: the space switched off before its first echo)
        if (peak >= 1e-7f || fxFreeze) busHold = maxOf(if (old) combR[3].size else verb.longest(), dt) + frames
        else if (busHold > 0) busHold -= frames
        if (peak < 1e-7f && busHold <= 0 && busLevel < 1e-6f) { rvbLev = 0f; return }
        busLevel = 0f; rvbLev = 0f
        // MM-P219: one Size for the mess (was the last hit's own)
        rvbSize += (fxp[FxParams.VERB_SIZE] - rvbSize) * .1f
        val fb = .72f + rvbSize * .26f; val damp = fxp[FxParams.VERB_DAMP].coerceIn(0f, .95f); val wet = .9f
        // MM-P218: the new reverb (Verb.kt) unless Settings asks for the old one; same Size and Damp knobs
        if (!old) { verb.set(Verb.t60(rvbSize, Verb.PAD), Verb.dampHz(damp), .008f, 0f); if (verb.isFrozen != frz) verb.freeze(frz) }
        // the old design's freeze: no input, its combs held near full, no damping
        val oFb = if (frz) .997f else fb; val oDamp = if (frz) 0f else damp; val oIn = if (frz) 0f else .03f
        // MM-P99: the echo's Feedback and Tone reach the pads' echo too (its time stays each sound's own)
        val eFb = minOf(.9f, .45f * FxParams.echoFbMul(fxp[FxParams.ECHO_FB])); val eTone = fxp[FxParams.ECHO_TONE]
        val eA = if (eTone > .97f) 1f else (1 - exp(-2 * PI * FxParams.toneHz(eTone) / rate)).toFloat()
        for (k in 0 until frames) {
            var yl = 0f; var yr = 0f
            if (!old) { verb.process(rvbIn[k * 2], rvbIn[k * 2 + 1]); yl = verb.outL; yr = verb.outR }
            else {
            val inp = (rvbIn[k * 2] + rvbIn[k * 2 + 1]) * oIn
            for (c in 0 until 4) {
                val bl = combL[c]; val br = combR[c]
                val i = combI[c]
                val ol = bl[i]; val or = br[i]
                combZL[c] = ol * (1 - oDamp) + combZL[c] * oDamp
                combZR[c] = or * (1 - oDamp) + combZR[c] * oDamp
                bl[i] = inp + combZL[c] * oFb
                br[i] = inp + combZR[c] * oFb
                combI[c] = (i + 1) % bl.size
                yl += ol; yr += or
            }
            for (a in 0 until 2) {
                val bl = apL[a]; val br = apR[a]
                val i = apI[a]
                val bo = bl[i]; val bro = br[i]
                bl[i] = yl + bo * .5f; br[i] = yr + bro * .5f
                yl = bo - yl; yr = bro - yr
                apI[a] = (i + 1) % bl.size
            }
            yl *= wet; yr *= wet
            }
            // the echo: tempo-timed, a little darker each repeat
            val r = (sEchoW - dt).mod(sEchoL.size)
            val el = sEchoL[r]; val er = sEchoR[r]
            sbL += (er - sbL) * eA; sbR += (el - sbR) * eA
            rvbLev = maxOf(rvbLev, abs(yl) + abs(yr))
            sEchoL[sEchoW] = echoIn[k * 2] + sbL * eFb
            sEchoR[sEchoW] = echoIn[k * 2 + 1] + sbR * eFb
            sEchoW = (sEchoW + 1) % sEchoL.size
            val dg = if (ducking) duckG[k] else 1f
            val l = (yl + el) * dg; val rr = (yr + er) * dg
            out[k * 2] += l; out[k * 2 + 1] += rr
            busLevel = maxOf(busLevel, abs(l) + abs(rr))
        }
    }

    /** MM-P197: a band-pass's coefficients written into c (made once), so a block makes no array. */
    private fun bandPass(c: DoubleArray, f: Double, q: Double): DoubleArray {
        val w = 2 * PI * minOf(f, rate * .45) / rate; val al = sin(w) / (2 * q); val a0 = 1 + al
        c[0] = al / a0; c[1] = -al / a0; c[2] = -2 * cos(w) / a0; c[3] = (1 - al) / a0
        return c
    }
    private val rBpC = DoubleArray(4); private val bp1C = DoubleArray(4); private val bp2C = DoubleArray(4)

    /** True when the reverb and echo have died away (for bouncing and baking). */
    fun busesQuiet(): Boolean = busLevel < 1e-5f && busHold <= 0

    /* ---------- per-pad live control: XY moves, routing, per-pad and per-bus effects ---------- */

    private val pMod: Array<FloatArray> = Array(Project.SLOTS) { FloatArray(NT) }
    private val tFx: Array<FloatArray> = Array(69) { FloatArray(FXN.size) }
    private val padDirt = FloatArray(Project.SLOTS); private val padCrush = FloatArray(Project.SLOTS); private val padChorus = FloatArray(Project.SLOTS); private val padWob = FloatArray(Project.SLOTS)
    private val padGate = FloatArray(Project.SLOTS); private val padRing = FloatArray(Project.SLOTS); private val padRvb = FloatArray(Project.SLOTS); private val padEcho = FloatArray(Project.SLOTS)
    private val padVol = FloatArray(Project.SLOTS); private val padPan = FloatArray(Project.SLOTS); private val tapeF = FloatArray(Project.SLOTS)
    private val padPump = FloatArray(Project.SLOTS); private val padWarm = FloatArray(Project.SLOTS); private val padPhaser = FloatArray(Project.SLOTS); private val padFreeze = FloatArray(Project.SLOTS)
    private val padRateFrom = DoubleArray(Project.SLOTS); private val padRateTo = DoubleArray(Project.SLOTS)
    private val padStut = BooleanArray(Project.SLOTS); private val padRev = BooleanArray(Project.SLOTS)
    private val pStutA = IntArray(Project.SLOTS); private val pStutB = IntArray(Project.SLOTS)
    private val rollNext = LongArray(Project.SLOTS)
    private val padGate0 = FloatArray(Project.SLOTS); private val padPump0 = FloatArray(Project.SLOTS)
    /*
     * MM-P220 (Dec 23): every effect fader glides. Each pad's Dirt, Crush, Chorus, Ring, Warm, Phaser, Verb and Echo
     * sends and its level (Tape's mute) follow their target with a 12 ms glide worked out once a block (S: where it is at
     * the end of this block, Z: where it was at the start); the voices read a straight line between the two.
     */
    private val dirtS = FloatArray(Project.SLOTS); private val dirtZ = FloatArray(Project.SLOTS)
    private val crushS = FloatArray(Project.SLOTS); private val crushZ = FloatArray(Project.SLOTS)
    private val chorS = FloatArray(Project.SLOTS); private val chorZ = FloatArray(Project.SLOTS)
    private val ringS = FloatArray(Project.SLOTS); private val ringZ = FloatArray(Project.SLOTS)
    private val warmS = FloatArray(Project.SLOTS); private val warmZ = FloatArray(Project.SLOTS)
    private val phasS = FloatArray(Project.SLOTS); private val phasZ = FloatArray(Project.SLOTS)
    private val rvbSm = FloatArray(Project.SLOTS); private val rvbZ = FloatArray(Project.SLOTS)
    private val echoSm = FloatArray(Project.SLOTS); private val echoZ = FloatArray(Project.SLOTS)
    private val volS = FloatArray(Project.SLOTS) { 1f }; private val volZ = FloatArray(Project.SLOTS) { 1f }
    /** The drive Dirt and Crush are worked out at while they fade (fixed, so the fade never steps): the most they will reach. */
    private val dirtTop = FloatArray(Project.SLOTS); private val crushTop = FloatArray(Project.SLOTS); private val dirtTopZ = FloatArray(Project.SLOTS)
    /** Fix list F3: once its fader has settled, a top above it glides down to it (12 ms), so only the value decides the sound. */
    private fun topAfter(top: Float, target: Float, s: Float, k: Float): Float = when {
        target >= top || s < 1e-3f -> target
        abs(s - target) < 1e-3f -> { val d = top - target; if (d < 1e-4f) target else top - d * k }
        else -> top
    }
    private fun glideTo(t: Float, s: FloatArray, z: FloatArray, p: Int, k: Float) {
        z[p] = s[p]; val d = t - s[p]
        s[p] = if (d > -1e-4f && d < 1e-4f) t else s[p] + d * k
    }
    private var blockStart = 0L
    private var blockLen = 1
    private var spbNow = 1000.0
    private var gateSteps = 1.0
    /** MM-P99: the controls this block plays with, and the gate's edge in seconds (Smooth). */
    private var fxp = FxParams.defaults()
    private var rampSec = .003
    private val pumpCurve = FloatArray(257); private var pumpPowNow = -1.0
    private val mixAmt = FloatArray(FXN.size) { 1f }
    @JvmField var triggers = 0
    /** MM-P167: keeps a hit just played live from sounding again from the loop, and counts any pad heard twice at once. */
    @JvmField val dbl = DoubleGuard(rate)
    /** SE-3: plays that used a baked version, and pads that needed live grain this session (for the Latency screen). */
    @JvmField var bakedPlays = 0
    @JvmField val grainUsed = BooleanArray(Project.SLOTS)

    /** Move one thing on one pad: semitones for pitch, -1..1 for volume and pan, seconds for attack, release and glide, 0..1 for the rest. */
    fun mod(pad: Int, what: Int, value: Float) { send(arrayOf<Any?>("mod", pad, what, value)) }
    /** A hand lets go of a control: it goes back to its lane or where it rests (build 106). */
    fun release(pad: Int, what: Int) { send(arrayOf<Any?>("rel", pad, what)) }
    /** Where a control rests (an FX strip fader): saved in the mess by the app. */
    fun home(pad: Int, what: Int, value: Float) { send(arrayOf<Any?>("home", pad, what, value)) }
    /** A perform effect on one pad (0..63) or one bus (65..68 = buses 1..4); amount 0 turns it off. */
    fun fxTo(name: String, target: Int, amount: Float) { send(arrayOf<Any?>("fxt", name, target, amount)) }
    /** Bend and level for one held note only (a circle drawn on a Padiano key). */
    fun noteMod(id: Int, semis: Float, vol: Float) { send(arrayOf<Any?>("nmod", id, semis, vol)) }
    /** How much a mix effect does when held, 0..1, and the gate's length in steps. */
    fun fxAmount(name: String, amount: Float) { send(arrayOf<Any?>("famt", name, amount)) }
    fun gateLength(steps: Int) { send(arrayOf<Any?>("gatelen", steps)) }

    private val modTouch: Array<LongArray> = Array(Project.SLOTS) { LongArray(NT) }
    /** Which controls a recorded lane is driving right now, and the step serial each lane was last heard on (build 105). */
    private val laneHeld: Array<BooleanArray> = Array(Project.SLOTS) { BooleanArray(NT) }
    private val laneSeen: Array<LongArray> = Array(Project.SLOTS) { LongArray(NT) }
    private var laneSerial = 0L

    /*
     * Build 106, the shared layer: every pad control has one value the sound reads (pMod), built the same way for all:
     * a hand on it (finger, wheel, mouth, knob) wins while it holds on; else a recorded lane where one is playing;
     * else where the control rests (Home: the FX strip's faders, saved in the mess). The LFO adds its wave on top
     * when the sound is made, so it moves from wherever the control is.
     */
    private val pHome: Array<FloatArray> = Array(Project.SLOTS) { FloatArray(NT) }
    private val pHand: Array<FloatArray> = Array(Project.SLOTS) { FloatArray(NT) }
    private val laneVal: Array<FloatArray> = Array(Project.SLOTS) { FloatArray(NT) }
    private val handOn: Array<BooleanArray> = Array(Project.SLOTS) { BooleanArray(NT) }

    /** Step locks: on for one step at a time, while the loop plays. */
    private val lockOn: Array<BooleanArray> = Array(Project.SLOTS) { BooleanArray(NT) }
    private val lockVal: Array<FloatArray> = Array(Project.SLOTS) { FloatArray(NT) }

    /** Who wins a control: a hand on it, then a step lock, then a recorded lane, then where it rests. */
    private fun combine(p: Int, t: Int) {
        pMod[p][t] = if (handOn[p][t]) pHand[p][t] else if (lockOn[p][t]) lockVal[p][t] else if (laneHeld[p][t]) laneVal[p][t] else pHome[p][t]
    }

    /** Let go of every step lock (stop, panic). */
    private fun dropLocks() {
        for (p in 0 until Project.SLOTS) for (t in 0 until NT) if (lockOn[p][t]) { lockOn[p][t] = false; combine(p, t) }
    }

    /** Every pad's controls rest where the mess says (each new snapshot, a bounce, panic). */
    private fun restHomes(S: Snapshot?) {
        if (S == null) return
        for (i in 0 until Project.SLOTS) {
            val ps = if (i < S.pads.size) S.pads[i] else null
            val m: Map<Int, Double> = if (ps != null) ps.opts.fxMap() else emptyMap()
            for (t in 0 until NT) {
                val d = m[t]
                val v = if (d == null) 0f else d.toFloat()
                if (pHome[i][t] != v) { pHome[i][t] = v; combine(i, t) }
            }
        }
    }

    /** What a control sounds like right now, before the LFO (for tests and the UI's ghost marks). */
    fun controlValue(pad: Int, t: Int): Float = if (pad >= 0 && pad < Project.SLOTS && t >= 0 && t < NT) pMod[pad][t] else 0f
    init { for (m in modTouch) m.fill(Long.MIN_VALUE / 2) }

    /**
     * Build 106: one pad filter for everything. Its value is the shared one (hand, lane or rest), its kind is the pad's
     * (low, high or band pass), and an LFO aimed at the filter closes it from there by up to its depth. With the LFO
     * moving it the filter follows each block with no glide, so a 1/32 wub stays sharp.
     */
    private fun filterBlock(S: Snapshot?) {
        for (p in 0 until Project.SLOTS) {
            val ps = if (S != null && p < S.pads.size) S.pads[p] else null
            var closed = maxOf(0f, minOf(1f, pMod[p][T_FILTER])).toDouble(); var res = maxOf(0f, minOf(1f, pMod[p][T_RES])).toDouble()
            val type = if (ps != null) ps.opts.ftype else 1
            val wave = ps != null && ps.opts.lfoOn && (ps.opts.lfoTarget == T_FILTER || ps.opts.lfoTarget == T_RES)
            if (wave) {
                val v = lfoV[p]; val dp = ps!!.opts.lfoDepth
                if (ps.opts.lfoTarget == T_FILTER) closed = maxOf(0.0, minOf(1.0, closed + dp * (1 - v) / 2))
                else res = maxOf(0.0, minOf(1.0, res + dp * (v + 1) / 2))
            }
            val on = closed > .001 || res > .001
            if (!on) {
                // a high or band pass that opens jumps straight to open: gliding it as a low pass would sweep the wrong way
                if (pfType[p] != 1) { pfType[p] = 1; pfFreq[p] = 20000.0 }
                pfTarget[p] = 20000.0; pfQT[p] = .7; pfSlow[p] = true; lfoFilt[p] = false
                continue
            }
            val f = if (type == 2) 20 * (16000.0 / 20).pow(closed) else if (type == 3) 90 * (16000.0 / 90).pow(1 - closed) else 90 * (20000.0 / 90).pow(1 - closed)
            pfType[p] = type
            pfTarget[p] = f
            pfQT[p] = .7 + res * 13
            pfSlow[p] = false
            if (wave) { pfFreq[p] = f; pfQ[p] = pfQT[p] }
            lfoFilt[p] = wave || type != 1
        }
    }

    /** Kept for the callers above; the filter is now worked out once per block in filterBlock. */
    @Suppress("UNUSED_PARAMETER") private fun filterFromMod(pd: Int) {}

    /** The rate a pad plays at right now (XY pitch, tape, octave), for tests. */
    fun padRate(pad: Int): Double = if (pad >= 0 && pad < Project.SLOTS) padRateTo[pad] else 1.0
    fun padLevel(pad: Int): Float = if (pad >= 0 && pad < Project.SLOTS) padVol[pad] else 1f

    private fun padBlock(S: Snapshot, frames: Int) {
        blockStart = frame
        blockLen = maxOf(1, frames)
        spbNow = spb(S)
        val fk = (1 - exp(-frames / (.012 * rate))).toFloat()
        for (p in 0 until Project.SLOTS) {
            val ps = S.pads[p]
            val bus = if (ps != null) ps.opts.route else 0
            val a = tFx[p]; val b = if (bus > 0) tFx[Project.NPADS + bus] else ZERO9; val m = pMod[p]
            padDirt[p] = maxOf(a[5], b[5]) + m[T_DIRT]
            padCrush[p] = maxOf(a[2], b[2]) + m[T_CRUSH]
            padGate0[p] = padGate[p]; padPump0[p] = padPump[p]
            padGate[p] = minOf(1f, maxOf(a[4], b[4]) + m[T_GATE])
            padRing[p] = minOf(1f, maxOf(a[6], b[6]) + m[T_RING])
            padEcho[p] = maxOf(a[1], b[1]) + m[T_ECHO]
            // Nov 21 (second video): a curve that eases out, so a half-full Verb vial is plainly reverb, the top the same as before
            run { val rv = maxOf(0f, minOf(1f, m[T_RVB])); padRvb[p] = rv * (2 - rv) }
            padChorus[p] = maxOf(m[T_CHORUS], maxOf(a[9], b[9]))
            padWob[p] = m[T_WOB]
            padPump[p] = minOf(1f, m[T_PUMP]); padWarm[p] = minOf(1f, m[T_WARM]); padPhaser[p] = minOf(1f, m[T_PHASER]); padFreeze[p] = minOf(1f, m[T_FREEZE])
            val stut = (maxOf(a[0], b[0]) > 0 || m[T_STUT] > .5f) && playing
            if (stut && !padStut[p]) { pStutA[p] = lastStep - (lastStep % 2); pStutB[p] = step }
            padStut[p] = stut
            padRev[p] = maxOf(a[8], b[8]) > 0
            val oct = maxOf(a[7], b[7]) > 0
            // a held tape stop winds the pad down over about a second; XY tape sets it directly
            tapeF[p] = if (maxOf(a[3], b[3]) > 0) minOf(1f, tapeF[p] + frames / (1.1f * rate)) else 0f
            val tape = maxOf(tapeF[p], minOf(1f, m[T_TAPE]))
            padRateFrom[p] = padRateTo[p]
            padRateTo[p] = 2.0.pow(m[T_PITCH] / 12.0) * (if (oct) .5 else 1.0) * (1 - .82 * tape)
            padVol[p] = maxOf(0f, 1 + m[T_VOL]) * (if (tape >= .97f) 0 else 1)
            val swing = maxOf(a[10], b[10])
            padPan[p] = maxOf(-1f, minOf(1f, m[T_PAN] + if (swing > 0) (sin(2 * PI * panPh) * fxp[FxParams.PAN_WIDTH] * swing).toFloat() else 0f))
            // the LFO strip moves one of these by its wave (filter and resonance are set in lfoBlock)
            if (ps != null && ps.opts.lfoOn) {
                val lv = lfoV[p]; val dp = ps.opts.lfoDepth
                val up = (dp * (lv + 1) / 2).toFloat()
                when (ps.opts.lfoTarget) {
                    T_PITCH -> padRateTo[p] *= 2.0.pow(dp * 12 * lv / 12.0)
                    T_VOL -> padVol[p] *= maxOf(0.0, 1 - dp * (1 - lv) / 2).toFloat()
                    T_PAN -> padPan[p] = maxOf(-1.0, minOf(1.0, padPan[p] + dp * lv)).toFloat()
                    T_RVB -> padRvb[p] += up
                    T_ECHO -> padEcho[p] += up
                    T_DIRT -> padDirt[p] += up
                    T_CRUSH -> padCrush[p] += up
                    T_CHORUS -> padChorus[p] += up
                    T_PUMP -> padPump[p] = minOf(1f, padPump[p] + up)
                    T_WARM -> padWarm[p] = minOf(1f, padWarm[p] + up)
                    T_PHASER -> padPhaser[p] = minOf(1f, padPhaser[p] + up)
                    else -> {}
                }
            }
            // MM-P220: the faders' glide, once a block
            glideTo(padDirt[p], dirtS, dirtZ, p, fk); glideTo(padCrush[p], crushS, crushZ, p, fk); glideTo(padChorus[p], chorS, chorZ, p, fk)
            glideTo(padRing[p], ringS, ringZ, p, fk); glideTo(padWarm[p], warmS, warmZ, p, fk); glideTo(padPhaser[p], phasS, phasZ, p, fk)
            glideTo(padRvb[p], rvbSm, rvbZ, p, fk); glideTo(padEcho[p], echoSm, echoZ, p, fk); glideTo(padVol[p], volS, volZ, p, fk)
            // a top that jumps up holds for the whole block (the fade in comes from the glide, as before); only a top
            // gliding down runs on a line through the block
            val dPrev = dirtTop[p]; val dNext = topAfter(dPrev, padDirt[p], dirtS[p], fk)
            dirtTopZ[p] = if (dNext >= dPrev) dNext else dPrev
            dirtTop[p] = dNext
            crushTop[p] = topAfter(crushTop[p], padCrush[p], crushS[p], fk)
            // roll: this pad's held notes retrigger, from every 2 steps up to every quarter step
            val roll = m[T_ROLL]
            if (roll > .05f && ps != null) {
                var any = false
                for (hq in 0 until held.n) if (held.at(hq).pad.index == p) { any = true; break }
                if (!any) { rollNext[p] = 0; continue }
                val every = 2.0.pow((1 - 3 * minOf(1f, roll)).toDouble()) * spbNow
                if (rollNext[p] < frame) rollNext[p] = frame
                while (rollNext[p] < frame + frames) {
                    val dl = rollNext[p] - frame
                    for (hq in 0 until held.n) { val h = held.at(hq); if (h.pad.index == p) for (q in h.pitches) trigger(h.pad, oct() * 2.0.pow(q / 12.0), every * .9 / rate, true, Theory.chordGain(h.pitches.size), dl, false) }
                    rollNext[p] += maxOf(1.0, every).toLong()
                }
            } else rollNext[p] = 0
        }
    }

    /**
     * The live bus from the site, in its order: filter pad, dirt, ring mod, gate, crush, then an echo
     * send whose tail keeps ringing after you let go. Wet amounts glide over about 10 ms so nothing clicks.
     */
    private fun effects(S: Snapshot, out: FloatArray, bus: FloatArray, frames: Int) {
        // filter pad: glide the cutoff once per block
        val glide = 1 - exp(-frames / ((if (filtSlow) .12 else .02) * rate))
        filtFreq += (filtTarget - filtFreq) * glide
        filtQ += (qTarget - filtQ) * glide
        val filt = if (xyHP) filtFreq > 11 else filtFreq < 19900
        var b0 = 0f; var b1 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
        if (filt) {
            val f = minOf(filtFreq, rate * .45); val w = 2 * PI * f / rate; val cs = cos(w); val al = sin(w) / (2 * filtQ); val a0 = 1 + al
            if (xyHP) { b0 = ((1 + cs) / 2 / a0).toFloat(); b1 = (-(1 + cs) / a0).toFloat() }
            else { b0 = ((1 - cs) / 2 / a0).toFloat(); b1 = ((1 - cs) / a0).toFloat() }
            b2 = b0; a1 = (-2 * cs / a0).toFloat(); a2 = ((1 - al) / a0).toFloat()
        }
        val k = (1 - exp(-1.0 / (.01 * rate))).toFloat()
        val spb = 60.0 / maxOf(40, S.bpm) / 4
        // MM-P99: the throw's echo time, feedback and tone; Dirty's drive and tone; Crush's bits and rate
        val dt = minOf((dlyL.size - 1).toLong(), jRound(minOf(1.9, spb * FxParams.echoSteps(fxp[FxParams.ECHO_TIME])) * rate)).toInt()
        val mFb = minOf(.9f, .55f * FxParams.echoFbMul(fxp[FxParams.ECHO_FB])); val mTone = fxp[FxParams.ECHO_TONE]
        val mA = if (mTone > .97f) 1f else (1 - exp(-2 * PI * FxParams.toneHz(mTone) / rate)).toFloat()
        val dK = 9f * FxParams.driveMul(fxp[FxParams.DIRT_DRIVE]); val dN = (1 / tanh(dK.toDouble())).toFloat()
        val dTone = fxp[FxParams.DIRT_TONE]; val dA = if (dTone > .97f) 1f else (1 - exp(-2 * PI * FxParams.toneHz(dTone) / rate)).toFloat()
        val levels = 2f.pow(FxParams.crushBits(fxp[FxParams.CRUSH_BITS]))
        val cr = fxp[FxParams.CRUSH_RATE]; val cHold = if (cr <= .5f) 1 else 1 + ((cr - .5f) * 2 * 15).toInt()
        val hpK = exp(-2 * PI * 350 / rate).toFloat()
        val ringInc = 2 * PI * ringHz / rate; val gateInc = 1.0 / (spb * gateSteps) / rate
        val idle = !filt && !fxCrush && !fxDirt && !fxRing && !fxGate && !fxEcho && !fxFlange && !fxPan && !fxForm && !fxHarm && !fxPunch && !fxRadio && wCrush < 1e-4f && wDirt < 1e-4f && wRing < 1e-4f && wGate < 1e-4f && wSend < 1e-4f && wFlange < 1e-4f && wPan < 1e-4f && wForm < 1e-4f && wHarm < 1e-4f && wPunch < 1e-4f && wRadio < 1e-4f
        val pAtk = FxParams.punchAmt(fxp[FxParams.PUNCH_ATK]); val pSus = FxParams.punchAmt(fxp[FxParams.PUNCH_SUS])
        val eFa = (1 - exp(-1.0 / (.001 * rate))).toFloat(); val eFr = (1 - exp(-1.0 / (.02 * rate))).toFloat()
        val eSa = (1 - exp(-1.0 / (.03 * rate))).toFloat(); val eSr = (1 - exp(-1.0 / (.2 * rate))).toFloat()
        val rLo = FxParams.radioLo(fxp[FxParams.RADIO_BAND]); val rHi = FxParams.radioHi(fxp[FxParams.RADIO_BAND]); val rc = sqrt(rLo * rHi)
        val rBp = bandPass(rBpC, rc, maxOf(.7, rc / (rHi - rLo))); val rHiss = fxp[FxParams.RADIO_HISS] * .04f
        // Formant: the peaks glide to a new vowel over a few blocks; one set of band-pass coefficients a block
        fF1 += (FxParams.vowelF1(fxp[FxParams.FORM_VOWEL]) - fF1) * .3; fF2 += (FxParams.vowelF2(fxp[FxParams.FORM_VOWEL]) - fF2) * .3
        val fq = FxParams.formQ(fxp[FxParams.FORM_Q])
        val bp1 = bandPass(bp1C, fF1, fq); val bp2 = bandPass(bp2C, fF2, fq)
        // Octave harmony: two read heads sweep through the last 60 ms, crossfaded, at the new pitch
        val hRatio = 2.0.pow(FxParams.harmSemis(fxp[FxParams.HARM_INT]) / 12.0); val hWin = .06 * rate; val hInc = (1 - hRatio) / hWin
        val hBlend = fxp[FxParams.HARM_BLEND]
        // the six MM-P99 throws are looked at only while one is on or fading out
        val newFx = fxFlange || fxPan || fxForm || fxHarm || fxPunch || fxRadio || wFlange > 1e-4f || wPan > 1e-4f || wForm > 1e-4f || wHarm > 1e-4f || wPunch > 1e-4f || wRadio > 1e-4f
        val flInc = 2 * PI * FxParams.flangeHz(fxp[FxParams.FLANGE_RATE]) / rate; val flDepth = fxp[FxParams.FLANGE_DEPTH]; val flFb = fxp[FxParams.FLANGE_FB] * .85f
        val panInc = 1.0 / (spb * FxParams.panSteps(fxp[FxParams.PAN_RATE]) * rate); val panW = fxp[FxParams.PAN_WIDTH]
        for (i in 0 until frames) {
            wCrush += ((if (fxCrush) mixAmt[2] else 0f) - wCrush) * k
            wDirt += ((if (fxDirt) mixAmt[5] else 0f) - wDirt) * k
            wRing += ((if (fxRing) mixAmt[6] else 0f) - wRing) * k
            if (newFx) {
                wFlange += ((if (fxFlange) mixAmt[9] else 0f) - wFlange) * k
                wPan += ((if (fxPan) mixAmt[10] else 0f) - wPan) * k
                wForm += ((if (fxForm) mixAmt[11] else 0f) - wForm) * k
                wHarm += ((if (fxHarm) mixAmt[12] else 0f) - wHarm) * k
                wPunch += ((if (fxPunch) mixAmt[13] else 0f) - wPunch) * k
                wRadio += ((if (fxRadio) mixAmt[14] else 0f) - wRadio) * k
            }
            wGate += ((if (fxGate) mixAmt[4] else 0f) - wGate) * k * 2
            wSend += ((if (fxEcho) mixAmt[1] else 0f) - wSend) * k * .5f
            var l = out[i * 2]; var r = out[i * 2 + 1]
            if (!idle) {
                if (filt) {
                    val il = l; val ir = r
                    val yl = b0 * l + b1 * fzL[0] + b2 * fzL[1] - a1 * fzL[2] - a2 * fzL[3]
                    fzL[1] = fzL[0]; fzL[0] = l; fzL[3] = fzL[2]; fzL[2] = yl; l = yl
                    val yr = b0 * r + b1 * fzR[0] + b2 * fzR[1] - a1 * fzR[2] - a2 * fzR[3]
                    fzR[1] = fzR[0]; fzR[0] = r; fzR[3] = fzR[2]; fzR[2] = yr; r = yr
                    // MM-P221: when the resonant peak makes it louder than what went in, it is turned down to match
                    // (never up: a closed filter stays quiet)
                    xyIn += (il * il + ir * ir - xyIn) * xyA; xyOut += (l * l + r * r - xyOut) * xyA
                    val tg = if (xyOut > xyIn) sqrt((xyIn + 1e-12f) / (xyOut + 1e-12f)) else 1f
                    xyG += (tg - xyG) * (if (tg < xyG) xyGa else xyGr)
                    l *= xyG; r *= xyG
                    // fix list F14: the reverb and echo coming back after the throws go through the same filter, so a
                    // low pass sweep darkens the whole mix again (the other throws stay on the dry, as the card says)
                    val bl = bus[i * 2]; val br = bus[i * 2 + 1]
                    val ybl = b0 * bl + b1 * fbL[0] + b2 * fbL[1] - a1 * fbL[2] - a2 * fbL[3]
                    fbL[1] = fbL[0]; fbL[0] = bl; fbL[3] = fbL[2]; fbL[2] = ybl
                    val ybr = b0 * br + b1 * fbR[0] + b2 * fbR[1] - a1 * fbR[2] - a2 * fbR[3]
                    fbR[1] = fbR[0]; fbR[0] = br; fbR[3] = fbR[2]; fbR[2] = ybr
                    bus[i * 2] = ybl * xyG; bus[i * 2 + 1] = ybr * xyG
                } else xyG = 1f
                if (wDirt > 1e-4f) {
                    var dl = (tanh((dK * l).toDouble()) * dN).toFloat(); var dr = (tanh((dK * r).toDouble()) * dN).toFloat()
                    if (dA < 1f) { mdL += (dl - mdL) * dA; mdR += (dr - mdR) * dA; dl = mdL; dr = mdR }
                    // MM-P221: make-up so Dirty is as loud as the mix it dirties (it used to jump 5 to 12 dB)
                    val g = dirtMk.gain(l, r, dl, dr)
                    l = l * (1 - wDirt) + dl * g * wDirt; r = r * (1 - wDirt) + dr * g * wDirt
                } else dirtMk.idle()
                if (wRing > 1e-4f) { val m = sin(ringPh).toFloat(); l = l * (1 - wRing) + l * m * wRing; r = r * (1 - wRing) + r * m * wRing }
                ringPh += ringInc; if (ringPh > 2 * PI) ringPh -= 2 * PI
                if (newFx) {
                    if (wFlange > 1e-4f) {
                        // the delay sweeps between 0.5 and 5 ms; the right side a quarter turn behind the left
                        val dl = (.0005 + flDepth * .0045 * (1 + sin(flPh)) / 2) * rate; val dr = (.0005 + flDepth * .0045 * (1 + cos(flPh)) / 2) * rate
                        val yl = chRead(flL, flW - dl); val yr = chRead(flR, flW - dr)
                        flL[flW] = l + yl * flFb; flR[flW] = r + yr * flFb
                        l = l * (1 - wFlange * .3f) + yl * .7f * wFlange; r = r * (1 - wFlange * .3f) + yr * .7f * wFlange
                    } else { flL[flW] = l; flR[flW] = r }
                    flW = (flW + 1) and 2047; flPh += flInc; if (flPh > 2 * PI) flPh -= 2 * PI
                    if (wForm > 1e-4f) {
                        val fl = (bq(fz, 0, bp1, l.toDouble()) + .7 * bq(fz, 4, bp2, l.toDouble())).toFloat() * 2.5f
                        val fr = (bq(fz, 8, bp1, r.toDouble()) + .7 * bq(fz, 12, bp2, r.toDouble())).toFloat() * 2.5f
                        val g = formMk.gain(l, r, fl, fr)
                        l = l * (1 - wForm) + fl * g * wForm; r = r * (1 - wForm) + fr * g * wForm
                    } else formMk.idle()
                    hbL[hbW] = l; hbR[hbW] = r
                    if (wHarm > 1e-4f) {
                        val p2 = (hPh + .5) % 1.0
                        val g1 = (1 - abs(2 * hPh - 1)).toFloat(); val g2 = (1 - abs(2 * p2 - 1)).toFloat()
                        val hl = hRead(hbL, hbW - hPh * hWin) * g1 + hRead(hbL, hbW - p2 * hWin) * g2
                        val hr = hRead(hbR, hbW - hPh * hWin) * g1 + hRead(hbR, hbW - p2 * hWin) * g2
                        l += hl * hBlend * wHarm; r += hr * hBlend * wHarm
                    }
                    hbW = (hbW + 1) and 8191; hPh += hInc; if (hPh >= 1) hPh -= 1; if (hPh < 0) hPh += 1
                    if (wPunch > 1e-4f) {
                        // two followers, a quick one and a slow one: where the quick one is ahead, that is the start of a hit
                        val m = maxOf(abs(l), abs(r))
                        envF += (m - envF) * (if (m > envF) eFa else eFr); envS += (m - envS) * (if (m > envS) eSa else eSr)
                        val ratio = (envF + 1e-5f) / (envS + 1e-5f)
                        val g = (ratio.toDouble().pow(pAtk.toDouble()) * (1.0 / ratio).pow(pSus.toDouble())).toFloat().coerceIn(.1f, 4f)
                        val gg = 1 + (g - 1) * wPunch; l *= gg; r *= gg
                    }
                    if (wRadio > 1e-4f) {
                        noiseS = noiseS * 1664525 + 1013904223
                        val nz = (noiseS shr 8) / 8388608f
                        val mono = bq(rz, 0, rBp, ((l + r) * .5).toDouble()).toFloat() * 1.6f
                        val y0 = (tanh((mono * 2.2).toDouble()) * .7).toFloat()
                        val y = y0 * radioMk.gain(l, r, y0, y0) + nz * rHiss
                        l = l * (1 - wRadio) + y * wRadio; r = r * (1 - wRadio) + y * wRadio
                    } else radioMk.idle()
                    if (wPan > 1e-4f) {
                        val g = (sin(2 * PI * panPh) * panW * wPan).toFloat()
                        l *= 1 - maxOf(0f, g); r *= 1 + minOf(0f, g)
                    }
                }
                gatePh += gateInc; if (gatePh >= 1) gatePh -= 1
                // Dec 15 (MM-P82): the gate's edges ramp over 3 ms, so it no longer clicks on and off
                if (wGate > 1e-4f) { val g = (1 - wGate) + wGate * softSquare(gatePh, gateInc * rate * rampSec); l *= g; r *= g }
                if (wCrush > 1e-4f) {
                    if (--mcCnt <= 0) { mcCnt = cHold; mcL = crush(l, levels); mcR = crush(r, levels) }
                    l = l * (1 - wCrush) + mcL * .9f * wCrush; r = r * (1 - wCrush) + mcR * .9f * wCrush
                }
            }
            // echo: always running so tails finish after you let go
            var rd = dlyW - dt; if (rd < 0) rd += dlyL.size
            val el = dlyL[rd]; val er = dlyR[rd]
            val hl = hpK * (hpL + el - hpXL); val hr = hpK * (hpR + er - hpXR)
            hpXL = el; hpXR = er; hpL = hl; hpR = hr
            mtL += (hl - mtL) * mA; mtR += (hr - mtR) * mA
            dlyL[dlyW] = l * wSend * .85f + mtL * mFb
            dlyR[dlyW] = r * wSend * .85f + mtR * mFb
            if (++dlyW >= dlyL.size) dlyW = 0
            if (newFx) { panPh += panInc; if (panPh >= 1) panPh -= 1 }
            val dg = if (ducking) duckG[i] else 1f
            out[i * 2] = l + hl * dg
            out[i * 2 + 1] = r + hr * dg
        }
        // with no new throw playing, Auto-pan's beat still moves on (a pad aimed at it swings in time), a block at a time
        if (!newFx) { panPh += panInc * frames; panPh -= floor(panPh) }
    }

    /**
     * MM-P222 (Dec 23): Squash, a real bus compressor. Squash 0 does nothing; .5 is where the bus always sat (-10 dB, 4 to
     * 1) and 1 holds the mix from -20 dB at 7 to 1, all with a 6 dB soft knee. The detector follows the louder side with a
     * 1 ms attack and a quick 50 ms release, so the gaps between hits come up (that is what makes it dense). The make-up is
     * automatic, times Level. The old soft clip is gone: the peak limiter after it catches what is left.
     */
    private fun master(out: FloatArray, frames: Int) {
        val S0 = snap.load()
        val sq = if (S0 == null) .5f else maxOf(0f, minOf(1f, S0.squash)); val lvl = if (S0 == null) 1f else S0.level
        val thrDb = -20f * sq; val ratio = 1 + 6 * sq; val knee = 6f; val slope = 1 - 1 / ratio
        // fix list F12 (Dec 23): the make-up keeps the loudness level as Squash rises (it was +16 dB at 1, into the
        // limiter, so full Squash played about 7 dB louder than .5 and an old mess at .8 to 1 opened 5 to 11 dB louder);
        // .5 keeps about the old bus's +2.1 dB, 1 gets MAKE_TOP dB and sits about 1 dB under .5 (measured on a drum loop)
        val makeDb = MAKE_TOP * sq * sq
        val makeup = 10f.pow(makeDb / 20) * lvl
        if (sq < .01f) { if (makeup != 1f) for (k in 0 until frames * 2) out[k] *= makeup; return }
        // over .5 the detector catches the hits sooner (1 ms down to 0.1 ms at 1), so full Squash really lowers the
        // peaks against the body instead of only adding level; .5 and under stay as the bus always was
        val atk = if (sq <= .5f) compAtk else (1 - exp(-1.0 / ((.001 - .0009 * (sq - .5) * 2) * rate))).toFloat()
        for (k in 0 until frames) {
            val l = out[k * 2]; val r = out[k * 2 + 1]
            val x = maxOf(abs(l), abs(r))
            compEnv += (x - compEnv) * (if (x > compEnv) atk else compRel)
            val xd = 20 * kotlin.math.log10(compEnv + 1e-9f)
            val over = xd - thrDb
            val grDb = if (over <= -knee / 2) 0f else if (over >= knee / 2) over * slope else slope * (over + knee / 2) * (over + knee / 2) / (2 * knee)
            val g = 10f.pow(-grDb / 20) * makeup
            out[k * 2] = l * g
            out[k * 2 + 1] = r * g
        }
    }

    /*
     * MM-P228 (Dec 23): Duck. The pads' dry sound (before any throw) is followed with a 5 ms rise and a 50 ms fall; while
     * it is loud the reverb and echo tails (the pads' and the Echo throw's) sink, up to about -22 dB at full Duck, and
     * bloom back within about 300 ms of a gap. The gain for each frame of the block is worked out once, here.
     */
    private var duckG = FloatArray(BLOCK_MAX); private var ducking = false
    private var duckEnv = 0f; private var duckGain = 1f
    private val duckA = (1 - exp(-1.0 / (.005 * rate))).toFloat(); private val duckR = (1 - exp(-1.0 / (.05 * rate))).toFloat()
    private val duckS = (1 - exp(-1.0 / (.01 * rate))).toFloat()
    private fun duckBlock(out: FloatArray, frames: Int) {
        val amt = fxp[FxParams.DUCK]
        if (amt < .005f && duckGain > .9999f) { ducking = false; duckEnv = 0f; return }
        if (duckG.size < frames) duckG = FloatArray(frames * 2)
        ducking = true
        for (k in 0 until frames) {
            val x = maxOf(abs(out[k * 2]), abs(out[k * 2 + 1]))
            duckEnv += (x - duckEnv) * (if (x > duckEnv) duckA else duckR)
            val sc = ((duckEnv - .003f) / .05f).coerceIn(0f, 1f)
            duckGain += ((1 - amt * .92f * sc) - duckGain) * duckS
            duckG[k] = duckGain
        }
    }

    /*
     * MM-P223 (Dec 23): the last 4 s of the mix (made once) for Tape stop and Stutter. Tape stop reads it from the press
     * on a slowing curve, so everything still ringing (tails, held notes) bends down too, then fades out. Stutter repeats
     * the real audio from the start of the loop length it is on (as the steps used to: lined up to its length), so a held
     * pad keeps sounding. Both cross-fade in and out over 5 ms; the steps never stop, so letting go lands on the bar.
     */
    private val capL = FloatArray(4 * rate); private val capR = FloatArray(4 * rate)
    private var tapePos = 0.0; private var tapeT = 0L; private var tapeX = 0f
    /*
     * Fix list F1 (Dec 23): the bit Stutter repeats is copied out of the 4 s ring into a buffer of its own (two, made
     * once, used in turn), so the ring keeps writing the real mix (Tape stop and a new length read it) and the repeat can
     * never reach into frames the ring has not written this time round. A new length starts the other buffer and the
     * repeat cross-fades over from the old one in 5 ms.
     */
    private val stbN = (3.1 * rate).toInt()
    private val stbL = arrayOf(FloatArray(stbN), FloatArray(stbN)); private val stbR = arrayOf(FloatArray(stbN), FloatArray(stbN))
    private var stbCur = 0
    private var stutFrom = 0L; private var stutLenF = 1.0; private var stutX = 0f
    /** The repeat being left (a length change), its buffer and how far the cross-fade to the new one has come (1 = done). */
    private var oFrom = 0L; private var oLen = 1L; private var oBuf = 1; private var oX = 1f
    private val xfK = (1 - exp(-1.0 / (.005 * rate))).toFloat()

    /** Where the stutter's loop starts: the step its length lines up to, as the step clock saw it (no swing). */
    private fun stutterStart() {
        if (stutX > 1e-5f) { oFrom = stutFrom; oLen = maxOf(1L, stutLenF.toLong()); oBuf = stbCur; oX = 0f; stbCur = 1 - stbCur } else oX = 1f
        val ls = maxOf(.5f, stutLen)
        stutLenF = minOf(ls * spbNow, (stbN - 1).toDouble())
        val lastAt = nextStepAt - spbNow
        val back = if (ls < 1f) 0 else lastStep % maxOf(1, ls.toInt())
        stutFrom = maxOf(frame - capL.size + stutLenF.toLong() + 8, jRound(lastAt - back * spbNow))
        // what of the bit has played already comes from the ring (the frames before this block); the rest is copied as it plays
        val n = capL.size; val bl = stbL[stbCur]; val br = stbR[stbCur]
        val end = minOf(frame, stutFrom + stutLenF.toLong())
        var t = stutFrom
        // (before the engine's first frames there is nothing yet: silence)
        while (t < end) { val j = (t - stutFrom).toInt(); if (t < 0) { bl[j] = 0f; br[j] = 0f } else { val i = (t % n).toInt(); bl[j] = capL[i]; br[j] = capR[i] }; t++ }
    }

    private fun tapeStutter(out: FloatArray, frames: Int) {
        val b = frame - frames
        val n = capL.size
        for (k in 0 until frames) { val i = ((b + k) % n).toInt(); capL[i] = out[k * 2]; capR[i] = out[k * 2 + 1] }
        if (!fxStut && !fxTape && stutX < 1e-5f && tapeX < 1e-5f) { stutX = 0f; tapeX = 0f; return }
        val tapeLen = 1.1 * rate
        val sLen = maxOf(1L, stutLenF.toLong()); val sl = stbL[stbCur]; val sr = stbR[stbCur]
        for (k in 0 until frames) {
            val t = b + k
            stutX += ((if (fxStut) 1f else 0f) - stutX) * xfK
            tapeX += ((if (fxTape) 1f else 0f) - tapeX) * xfK
            var l = out[k * 2]; var r = out[k * 2 + 1]
            if (stutX > 1e-5f) {
                // the bit's first pass plays (and is kept) as it happens; after that it repeats from its own buffer
                val rel = t - stutFrom
                var ql = l; var qr = r
                if (rel >= 0 && rel < sLen) { sl[rel.toInt()] = l; sr[rel.toInt()] = r }
                else if (rel >= sLen) { val j = (rel % sLen).toInt(); ql = sl[j]; qr = sr[j] }
                if (oX < 1f) {
                    oX += (1f - oX) * xfK; if (oX > .9999f) oX = 1f
                    val orel = t - oFrom
                    val pl = if (orel >= oLen) stbL[oBuf][(orel % oLen).toInt()] else l
                    val pr = if (orel >= oLen) stbR[oBuf][(orel % oLen).toInt()] else r
                    ql = pl + (ql - pl) * oX; qr = pr + (qr - pr) * oX
                }
                l += (ql - l) * stutX; r += (qr - r) * stutX
            }
            if (tapeX > 1e-5f) {
                if (fxTape) tapeT++
                val f = tapeT / tapeLen
                val sp = maxOf(0.0, 1 - f)
                if (tapePos > t) tapePos = t.toDouble()
                if (tapePos < t - n + 2) tapePos = (t - n + 2).toDouble()
                val ip = floor(tapePos).toLong(); val fr = (tapePos - ip).toFloat()
                val i0 = (ip % n).toInt(); val i1 = ((ip + 1) % n).toInt()
                val g = minOf(1.0, maxOf(0.0, (1 - f) * 8)).toFloat()
                val tl = (capL[i0] + (capL[i1] - capL[i0]) * fr) * g; val tr = (capR[i0] + (capR[i1] - capR[i0]) * fr) * g
                l += (tl - l) * tapeX; r += (tr - r) * tapeX
                if (fxTape) tapePos += sp
            }
            out[k * 2] = l; out[k * 2 + 1] = r
        }
    }

    /**
     * MM-P222: a peak limiter in place of the 0.8 soft clip. No look-ahead (nothing is delayed). It follows the louder
     * side's peak (a 1 ms rise, an 80 ms fall) and turns the gain, never the wave: up to 0.8 nothing happens, above it the
     * level bends smoothly toward the 0.99 ceiling, so a harder hit is still a little louder. A last hard stop at 1.
     */
    private fun limiter(out: FloatArray, frames: Int) {
        for (k in 0 until frames) {
            val l = out[k * 2]; val r = out[k * 2 + 1]
            val x = maxOf(abs(l), abs(r))
            limEnv += (x - limEnv) * (if (x > limEnv) limAtk else limRel)
            val g = if (limEnv <= LIM_KNEE) 1f else (LIM_KNEE + (LIM_CEIL - LIM_KNEE) * tanh(((limEnv - LIM_KNEE) / (LIM_CEIL - LIM_KNEE)).toDouble()).toFloat()) / limEnv
            out[k * 2] = (l * g).coerceIn(-1f, 1f)
            out[k * 2 + 1] = (r * g).coerceIn(-1f, 1f)
        }
    }

    /** How long the last hit waited in the queue for the next block, and how many hits so far (Audio check, MM-1). */
    @Volatile @JvmField var lastHitWaitNanos = 0L
    @Volatile @JvmField var hits = 0

    fun activeVoices(): Int { var n = 0; for (v in pool) if (v.active) n++; return n }

    /** Voices running live grain right now: each costs about three plain voices. */
    fun grainVoices(): Int { if (relay != null) return mGrain; var n = 0; for (v in pool) if (v.active && v.grain) n++; return n }

    init {
        clickHi = tone("click-hi", 1760.0)
        clickLo = tone("click-lo", 1100.0)
        clickHiSlot = PadSlot(-2, "click", clickHi, SoundEdit.DEFAULT, true)
        clickLoSlot = PadSlot(-2, "click", clickLo, SoundEdit.DEFAULT, true)
        compAtk = (1 - exp(-1.0 / (.001 * rate))).toFloat()
        compRel = (1 - exp(-1.0 / (.05 * rate))).toFloat()
        limRel = (1 - exp(-1.0 / (.08 * rate))).toFloat()
        dlyL = FloatArray((2.0 * rate).toInt())
        dlyR = FloatArray((2.0 * rate).toInt())
        pfFreq.fill(20000.0); pfTarget.fill(20000.0)
        lastP.fill(Double.NaN)
        padRateFrom.fill(1.0); padRateTo.fill(1.0); padVol.fill(1f)
        sEchoL = FloatArray((2.2 * rate).toInt())
        sEchoR = FloatArray((2.2 * rate).toInt())
        pfQ.fill(.7); pfQT.fill(.7)
        snap.store(Snapshot.build(Project(), SampleSource { null }, null))
    }

    companion object {
        /** A step's level for ghost, normal and accent (normal is what every step played at before build 108). */
        @JvmField val STEP_GAIN = floatArrayOf(.42f, .85f, 1f)
        /** MM-P222: the limiter's knee and ceiling. */
        private const val LIM_KNEE = .8f
        private const val LIM_CEIL = .99f

        /** One wave value: ph 0..1 through the cycle. */
        @JvmStatic
        internal fun lfoWave(wave: Int, ph: Double, cyc: Long, pad: Int): Double {
            when (wave) {
                1 -> return 1 - 4 * abs(ph - .5)
                2 -> return 2 * ph - 1
                3 -> return 1 - 2 * ph
                4 -> return if (ph < .5) 1.0 else -1.0
                5 -> {
                    // the Java hex constants 0x9E3779B97F4A7C15L, 0xBF58476D1CE4E5B9L and 0x94D049BB133111EBL, written as the same bits
                    var h = (cyc * -0x61C8864680B583EBL) xor (pad * -0x40A7B892E31B1A47L); h = h xor (h ushr 31); h *= -0x6B2FB644ECCEEE15L; h = h xor (h ushr 29); return (h and 0xFFFFL) / 32767.5 - 1
                }
                else -> return sin(2 * PI * ph)
            }
        }

        /**
         * The soft voice limit (Tyler, Nov 18: the lag crept up in build 92 with all 96 voices sounding). Past it, the
         * quietest fading voice is choked: it fades out over a few milliseconds instead of stopping with a click.
         */
        const val VOICE_CAP = 48

        /** Grain length for Grain pitch and Sustain: long enough for low notes, short enough to keep attacks. */
        internal const val GRAIN_SEC = .05
        /** One grain's fade in and out: sin squared, so two heads half a grain apart always add up to 1. */
        private val HANN = FloatArray(1025)
        init { for (i in 0..1024) { val s = sin(PI * i / 1024.0); HANN[i] = (s * s).toFloat() } }

        /** A grain head's sample at position h (source samples from the trim start); silent outside the sound unless it loops. */
        private fun gRead(v: Voice, d: FloatArray, h0: Double): Float {
            var h = h0
            if (v.loop || v.frozen) { val span = maxOf(1.0, v.len - v.loopFrom); while (h >= v.len) h -= span }
            if (h < 0 || h >= v.len - 1) return 0f
            val i = v.a + h.toInt()
            if (i < 0 || i >= d.size - 1 || i >= v.zEnd - 1) return 0f
            val fr = h - floor(h)
            return (d[i] + (d[i + 1] - d[i]) * fr).toFloat()
        }

        private fun hRead(b: FloatArray, at: Double): Float {
            val i = floor(at).toInt()
            val f = (at - i).toFloat()
            val a = b[i and 8191]; val c = b[(i + 1) and 8191]
            return a + (c - a) * f
        }

        /** One band-pass biquad (0 dB at its peak): b0, b2 (b1 is 0), a1, a2, already divided by a0. */
        private fun bq(z: DoubleArray, o: Int, c: DoubleArray, x: Double): Double {
            val y = c[0] * x + c[1] * z[o + 1] - c[2] * z[o + 2] - c[3] * z[o + 3]
            z[o + 1] = z[o]; z[o] = x; z[o + 3] = z[o + 2]; z[o + 2] = y
            return y
        }

        private fun chRead(b: FloatArray, at: Double): Float {
            val i = floor(at).toInt()
            val f = (at - i).toFloat()
            val a = b[i and 2047]; val c = b[(i + 1) and 2047]
            return a + (c - a) * f
        }

        private val COMB = intArrayOf(1116, 1188, 1277, 1356)
        private val ALLP = intArrayOf(556, 441)

        /** What an XY direction (or any live control) can move on one pad. */
        const val T_PITCH = 0; const val T_FILTER = 1; const val T_RES = 2; const val T_VOL = 3; const val T_PAN = 4; const val T_ATT = 5; const val T_REL = 6; const val T_START = 7
        const val T_RVB = 8; const val T_ECHO = 9; const val T_DIRT = 10; const val T_CRUSH = 11; const val T_CHORUS = 12; const val T_WOB = 13; const val T_GLIDE = 14; const val T_ROLL = 15
        const val T_GATE = 16; const val T_RING = 17; const val T_STUT = 18; const val T_TAPE = 19
        // Nov 18: four more live effects for the FX strip (Pump ducks on the beat, Warm is tape wow and warmth,
        // Phaser sweeps, Freeze holds the sound where it is)
        const val T_PUMP = 20; const val T_WARM = 21; const val T_PHASER = 22; const val T_FREEZE = 23; const val NT = 24
        /** Fix list F12: the master's make-up at full Squash, in dB (it rises with Squash squared: +2.2 dB at .5). */
        const val MAKE_TOP = 8.8f
        /** Fix list F7: the blocks the work buffers are made for when the engine is built (bigger blocks grow them once). */
        const val BLOCK_MAX = 8192
        /** The perform effects, in the order the buttons show them. */
        @JvmField val FXN = arrayOf("stutter", "echo", "crush", "tape", "gate", "dirty", "ring", "oct", "rev", "flange", "pan", "formant", "harm", "punch", "radio", "freeze")
        private val ZERO9 = FloatArray(FXN.size)

        /** Velocity 0..1 to a level: soft hits stay audible, a full hit is a little over a plain tap. */
        @JvmStatic
        internal fun velGain(v0: Float): Float { val v = maxOf(0f, minOf(1f, v0)); return (.3 + .85 * v).toFloat() }

        private fun fxIndex(n: String): Int { for (k in 0 until FXN.size) if (FXN[k] == n) return k; return -1 }

        private fun drive(x: Float): Float = (tanh((9 * x).toDouble()) / tanh(9.0)).toFloat()
        private fun crush(x: Float, levels: Float = 8f): Float { val c = maxOf(-1f, minOf(1f, x)); return jRound(c * levels) / levels }

        private fun soft(x: Float): Float {
            val a = abs(x)
            if (a <= .8f) return x
            val y = .8f + .2f * tanh(((a - .8f) / .2f).toDouble()).toFloat()
            return if (x < 0) -y else y
        }

        /* ================= bouncing to a file ================= */

        /** Render the mess offline. song = the whole song lane, otherwise the current loop, loops times. */
        @JvmStatic
        fun bounce(p: Project, src: SampleSource, rate: Int, song: Boolean, loops: Int): FloatArray = bounce(p, src, rate, song, loops, false)

        /** Render one sound with its doctor settings baked in, mono, no master bus. */
        @JvmStatic
        fun renderOne(key: String, s: Sample, e: SoundEdit): Sample {
            val en = Engine(s.rate)
            en.bypassMaster = true
            val v = en.trigger(PadSlot(-1, key, s, e, true), 1.0, 0.0, false, 1f, 0, false, false) ?: return Sample(key, FloatArray(1), s.rate)
            val block = 1024
            val buf = FloatArray(block * 2)
            val parts: MutableList<FloatArray> = ArrayList()
            var total = 0
            while ((en.activeVoices() > 0 || !en.busesQuiet()) && total < s.rate * 60) { en.render(buf, block); parts.add(buf.copyOf()); total += block }
            val lr = FloatArray(total * 2)
            var at = 0
            for (b in parts) { b.copyInto(lr, at, 0, b.size); at += b.size }
            // drop the silent end
            var last = total - 1
            while (last > 0 && abs(lr[last * 2]) < 1e-5f && abs(lr[last * 2 + 1]) < 1e-5f) last--
            val cut = lr.copyOf((last + 1) * 2)
            return Sample.fromStereo(key, cut, s.rate)
        }

        /**
         * Build 7 of the overhaul: stems. Each sound bounced alone (soloed, with its own effects and tails), all padded to
         * the same length so they line up from zero in a DAW. Keys are the sounds' keys in kit order; silent sounds are left out.
         */
        @JvmStatic
        fun bounceStems(p: Project, src: SampleSource, rate: Int, song: Boolean, loops: Int): MutableMap<String, FloatArray> {
            val out: MutableMap<String, FloatArray> = LinkedHashMap()
            val seen: MutableSet<String> = HashSet()
            for (k in p.kit) {
                if (k == null || k.isEmpty() || !seen.add(k) || !p.audible(k)) continue
                var used = false
                for (P in MidiOut.order(p, song, loops)) if (P.usedBy(k)) { used = true; break }
                if (!used) continue
                val q = p.copy()
                q.solos.clear(); q.solos.add(k); q.mutes.remove(k)
                val w = bounce(q, src, rate, song, loops)
                var any = false
                for (x in w) if (abs(x) > 1e-4f) { any = true; break }
                if (any) out[k] = w
            }
            var n = 0
            for (w in out.values) n = maxOf(n, w.size)
            for (e in out.entries) if (e.value.size < n) e.setValue(e.value.copyOf(n))
            return out
        }

        /** exact = stop right at the loop's end with no tail, for resampling a loop into a sound. */
        @JvmStatic
        fun bounce(p: Project, src: SampleSource, rate: Int, song: Boolean, loops: Int, exact: Boolean): FloatArray {
            val q = p.copy()
            q.songMode = song && q.songLen() > 0
            val S = Snapshot.build(q, src, Live())
            val e = Engine(rate)
            e.snap.store(S)
            e.restHomes(S)
            var total = 0L
            if (q.songMode) for (k in 0 until q.songLen()) total += if (q.song[k] >= 0) q.pats[q.song[k]].len else 16
            else total = q.pats[q.cur].len.toLong() * maxOf(1, loops)
            e.stopAfter = total
            e.cmds.add(arrayOf<Any?>("play"))
            val block = 512
            val buf = FloatArray(block * 2)
            val stepFrames = rate * 60.0 / q.bpm / 4.0
            val maxFrames = (total * stepFrames + 6.0 * rate).toLong()
            val parts: MutableList<FloatArray> = ArrayList()
            var rendered = 0L; var quietSince = -1L
            while (rendered < maxFrames) {
                e.render(buf, block)
                parts.add(buf.copyOf())
                rendered += block
                if (exact && rendered >= total * stepFrames + .004 * rate) break
                if (!e.playing && e.fired >= total) {
                    if (e.activeVoices() == 0 && e.busesQuiet()) { if (quietSince < 0) quietSince = rendered; if (rendered - quietSince > .05 * rate) break }
                    if (rendered > total * stepFrames + 4.0 * rate) break
                }
            }
            val keep = if (exact) minOf(rendered, ceil(total * stepFrames + .004 * rate).toLong()) else maxOf(ceil(total * stepFrames).toLong(), rendered)
            val all = FloatArray((keep * 2).toInt())
            var at = 0
            for (b in parts) { val n = minOf(b.size, all.size - at); if (n <= 0) break; b.copyInto(all, at, 0, n); at += n }
            // short fade at the very end so the file never clicks
            val fade = minOf((.01 * rate).toInt(), keep.toInt())
            for (k in 0 until fade) { val f = keep.toInt() - 1 - k; val g = k / fade.toFloat(); all[f * 2] *= g; all[f * 2 + 1] *= g }
            return all
        }
    }
}
