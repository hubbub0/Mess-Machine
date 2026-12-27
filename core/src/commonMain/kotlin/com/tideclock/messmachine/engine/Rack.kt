package com.tideclock.messmachine.engine

import kotlin.jvm.JvmField
import kotlin.jvm.JvmOverloads
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * The Rack (Dec 27, Tyler: "the FX offered inside of the command station and also in Mess Machine... coherence"): every
 * effect as one list that a whole sound can go through, in any order. The pedals run the Pedal Station's own code, the
 * throws use the master throws' own maths, and the rest are new. The Brotherwife station compiles this same file for the
 * browser, so a chain saved there sounds the same here.
 *
 * It works on a whole sound, not live: that is what lets Backwards, Skip and Space exist. Every knob is 0..1.
 * All common Kotlin, no memory limits on the audio thread (never run it there).
 */
object Rack {
    /** [kind] groups them on screen; [from]: "pedal", "throw" or "new". stops: the names of a stepped knob's settings. */
    class Unit(
        @JvmField val id: String, @JvmField val name: String, @JvmField val kind: String, @JvmField val from: String,
        @JvmField val knobs: Array<String>, @JvmField val defs: FloatArray, @JvmField val what: String,
        @JvmField val stops: Map<Int, Array<String>> = emptyMap(),
        /** Off the menu since the merge (BCC-34), and still played exactly as before wherever a saved chain has it. */
        @JvmField val old: Boolean = false,
    )
    /** One effect in a chain. */
    class Step(@JvmField val id: String, @JvmField val knobs: FloatArray, @JvmField val on: Boolean = true)

    private val BEATS = arrayOf("1/16", "1/8", "3/16", "1/4", "3/8", "1/2")
    private val GATES = arrayOf("1/32", "1/16", "1/8", "1/4")

    /** The recorded places Space can play in, in the order of its Room knob, and the files both apps keep them under. */
    @JvmField val ROOMS: Array<String> = arrayOf("Empty pool", "Stairwell", "Church", "Tin shed", "Bathroom", "Garage", "Storm drain", "Water tank", "Gym", "Closet", "Van")
    @JvmField val ROOM_FILES: Array<String> = arrayOf("pool", "stairwell", "church", "shed", "bathroom", "garage", "drain", "tank", "gym", "closet", "van")
    /** Which room a chain wants, or -1 when Space isn't on in it. */
    fun room(chain: String): Int { val s = read(chain).firstOrNull { it.on && it.id == "n.space" } ?: return -1; return stop(unit("n.space")!!, 3, s.k(3)) }

    @JvmField val ALL: List<Unit> = Pedals.ALL.filter { it.id != "tuner" }.map { p ->
        val kind = when (p.id) { "squash" -> "Level"; "drive", "fuzz", "crush" -> "Dirt"; "delay" -> "Echo"; "verb" -> "Space"; "octave", "synth" -> "Pitch"; "trem" -> "Rhythm"; else -> "Movement" }
        val st = when (p.id) { "delay" -> mapOf(0 to BEATS); "verb" -> mapOf(0 to arrayOf("Room", "Spring", "Shimmer")); "trem" -> mapOf(0 to arrayOf("1/2", "1/4", "1/8 triplet", "1/8", "1/16")); "synth" -> mapOf(0 to arrayOf("Saw", "Square", "Sub", "Fifths")); else -> emptyMap() }
        // BCC-34 (Tyler: "fewer better"): Delay, Crush, Drive and Squash took in the throw that did nearly the same job. The first
        // setting of the new knob is the pedal as it was, so a chain saved before this sounds the same.
        when (p.id) {
            "delay" -> Unit("p.delay", "Delay", kind, "pedal", arrayOf("Time", "Repeats", "Mix", "Get out of the way", "Kind"), floatArrayOf(.4f, .4f, .35f, 0f, 0f), "Echoes in time with the beat. They can duck while you play.", st + mapOf(4 to arrayOf("Warm", "Bright")))
            "crush" -> Unit("p.crush", "Crush", kind, "pedal", p.knobs + "Kind", p.defs + 0f, p.what, mapOf(3 to arrayOf("Gritty", "Hard steps")))
            "drive" -> Unit("p.drive", "Drive", kind, "pedal", p.knobs + "Kind", p.defs + 0f, p.what, mapOf(2 to arrayOf("Pedal", "Whole mix")))
            "squash" -> Unit("p.squash", "Squash", kind, "pedal", p.knobs + "Kind", p.defs + 0f, "Evens out loud and quiet. Glue holds a whole mix together.", mapOf(2 to arrayOf("Pedal", "Glue")))
            else -> Unit("p." + p.id, p.name, kind, "pedal", p.knobs, p.defs, p.what, st)
        }
    } + listOf(
        // the master throws
        Unit("t.echo", "Echo throw", "Echo", "throw", arrayOf("Time", "Feedback", "Tone", "Amount"), floatArrayOf(.4f, .6f, 1f, .6f), "Bright repeats that keep going.", mapOf(0 to BEATS), true),
        Unit("t.gate", "Gate", "Rhythm", "throw", arrayOf("Rate", "Smooth", "Amount"), floatArrayOf(1f / 3, .18f, 1f), "Chops the sound on the beat.", mapOf(0 to GATES)),
        Unit("t.stutter", "Stutter", "Broken", "throw", arrayOf("Length", "Every"), floatArrayOf(2f / 3, .5f), "Grabs a bit and repeats it.", mapOf(0 to GATES, 1 to arrayOf("Beat 4", "2 and 4", "All"))),
        Unit("t.pump", "Pump", "Rhythm", "throw", arrayOf("Depth", "Rate", "Release"), floatArrayOf(.8f, .5f, .6f), "Ducks on the beat, like a kick is pushing it.", mapOf(1 to arrayOf("1/2 beat", "1 beat", "2 beats"))),
        Unit("t.crush", "Crush throw", "Dirt", "throw", arrayOf("Bits", "Rate", "Amount"), floatArrayOf(.5f, .5f, 1f), "Hard digital steps.", old = true),
        Unit("t.dirty", "Dirty", "Dirt", "throw", arrayOf("Drive", "Tone", "Amount"), floatArrayOf(.5f, 1f, 1f), "The whole mix, driven.", old = true),
        Unit("t.ring", "Ring", "Pitch", "throw", arrayOf("Pitch", "Amount"), floatArrayOf(.4f, .8f), "Metal bell tones that don't fit the key."),
        Unit("t.rev", "Reverse", "Broken", "throw", arrayOf("Piece"), floatArrayOf(1f), "Plays it backwards, whole or in pieces.", mapOf(0 to arrayOf("Each beat", "Half bar", "Bar", "All of it"))),
        Unit("t.flange", "Flanger", "Movement", "throw", arrayOf("Rate", "Depth", "Feedback", "Amount"), floatArrayOf(.35f, .7f, .5f, 1f), "A jet passing over."),
        Unit("t.pan", "Auto-pan", "Movement", "throw", arrayOf("Rate", "Width"), floatArrayOf(1f / 3, .8f), "Swings left and right on the beat.", mapOf(0 to arrayOf("1/8", "1/4", "1/2", "1 bar"))),
        Unit("t.formant", "Formant", "Movement", "throw", arrayOf("Vowel", "Focus", "Amount"), floatArrayOf(0f, .4f, 1f), "Makes it say a vowel.", mapOf(0 to arrayOf("A", "E", "I", "O", "U"))),
        Unit("t.harm", "Harmony", "Pitch", "throw", arrayOf("Interval", "Blend"), floatArrayOf(1f, .5f), "A second copy, higher or lower.", mapOf(0 to arrayOf("Octave down", "Fifth up", "Octave up"))),
        Unit("t.punch", "Punch", "Level", "throw", arrayOf("Attack", "Sustain"), floatArrayOf(.7f, .5f), "Harder or softer hits, longer or shorter ring."),
        Unit("t.radio", "Radio", "Broken", "throw", arrayOf("Band", "Hiss", "Amount"), floatArrayOf(.35f, .3f, 1f), "A small speaker in another room."),
        Unit("t.tape", "Tape stop", "Broken", "throw", arrayOf("Length"), floatArrayOf(.4f), "Slows to a stop at the end."),
        Unit("t.filter", "Filter", "Tone", "throw", arrayOf("Cut", "Peak", "Type"), floatArrayOf(.6f, .3f, 0f), "Low pass or high pass with a whistle.", mapOf(2 to arrayOf("Keep the lows", "Keep the highs"))),
        // new
        Unit("n.amp", "Amp", "Dirt", "new", arrayOf("Gain", "Tone", "Speaker"), floatArrayOf(.45f, .5f, .34f), "A guitar amp and its speaker, clean to roaring.", mapOf(2 to arrayOf("No speaker", "Small combo", "Big stack", "Broken radio"))),
        Unit("n.muff", "Wool", "Dirt", "new", arrayOf("Sustain", "Tone", "Level"), floatArrayOf(.65f, .45f, .5f), "Thick singing fuzz with the middle scooped out."),
        Unit("n.rat", "Rodent", "Dirt", "new", arrayOf("Drive", "Filter", "Level"), floatArrayOf(.55f, .4f, .5f), "Tight, nasty, a bit slow to react."),
        Unit("n.tape", "Tape", "Tone", "new", arrayOf("Wear", "Warble", "Drive"), floatArrayOf(.4f, .3f, .4f), "Old tape: warm, soft on top, never quite in tune."),
        Unit("n.dust", "Dust", "Broken", "new", arrayOf("Crackle", "Warp", "Band"), floatArrayOf(.35f, .25f, .4f), "A record someone left in a garage."),
        Unit("n.worn", "Worn echo", "Echo", "new", arrayOf("Time", "Repeats", "Wear", "Mix"), floatArrayOf(.4f, .55f, .5f, .4f), "Every repeat is darker, dirtier and a little lost.", mapOf(0 to BEATS)),
        Unit("n.stairs", "Stairs", "Echo", "new", arrayOf("Time", "Repeats", "Step", "Mix"), floatArrayOf(.6f, .5f, 0f, .4f), "Each repeat climbs, or falls, one step further.", mapOf(0 to BEATS, 2 to arrayOf("Octave up", "Fifth up", "Octave down"))),
        Unit("n.gated", "Gated room", "Space", "new", arrayOf("Hold", "Snap", "Mix"), floatArrayOf(.35f, .7f, .5f), "A huge room that gets cut off. Eighties drums."),
        Unit("n.freeze", "Freeze", "Broken", "new", arrayOf("Where", "Drift", "Mix"), floatArrayOf(.1f, .2f, .6f), "Holds one moment forever, like a pad."),
        Unit("n.chop", "Chop", "Rhythm", "new", arrayOf("Pattern", "Swing", "Speed", "Depth"), floatArrayOf(.2f, .2f, 0f, 1f), "Cuts it into one of 16 rhythms.", mapOf(0 to Array(16) { "${it + 1}" }, 2 to arrayOf("1/16", "1/8"))),
        Unit("n.robot", "Robot", "Pitch", "new", arrayOf("Note", "Breath", "Mix"), floatArrayOf(.5f, .2f, .85f), "Your sound opens and shuts a synth. Great on drums and voices.", mapOf(0 to Array(25) { arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")[it % 12] + (1 + it / 12) })),
        Unit("n.crowd", "Crowd", "Movement", "new", arrayOf("Size", "Wander", "Mix"), floatArrayOf(.5f, .5f, .6f), "Six of you, all over the room, none quite together."),
        Unit("n.hall", "Hall", "Space", "new", arrayOf("Length", "Dark", "Mix"), floatArrayOf(.5f, .4f, .35f), "Two to twelve seconds of room."),
        Unit("n.space", "Space", "Space", "new", arrayOf("Length", "Start", "Mix", "Room"), floatArrayOf(1f, 0f, .4f, 0f), "A real recorded place, from a closet to a church.", mapOf(3 to ROOMS)),
        Unit("n.back", "Backwards", "Space", "new", arrayOf("Length", "Mix"), floatArrayOf(.4f, .5f), "Reverb that swells up before the sound arrives."),
        Unit("n.phaser", "Phaser", "Movement", "new", arrayOf("Rate", "Depth", "Feedback", "Mix"), floatArrayOf(.25f, .7f, .4f, .5f), "A slow swirl of notches."),
        Unit("n.shift", "Bender", "Pitch", "new", arrayOf("Shift", "Feedback", "Mix"), floatArrayOf(.56f, .3f, .5f), "Slides every tone by the same amount, so nothing lines up."),
        Unit("n.grain", "Shards", "Broken", "new", arrayOf("Size", "Scatter", "Pitch", "Mix"), floatArrayOf(.35f, .5f, .5f, .6f), "A cloud of tiny pieces of it.", mapOf(2 to arrayOf("Octave down", "As is", "Octave up"))),
        Unit("n.skip", "Skip", "Broken", "new", arrayOf("Chance", "Slice", "Roll"), floatArrayOf(.4f, .5f, .2f), "Random repeats and flips. Turn Roll for another version.", mapOf(1 to arrayOf("1/32", "1/16", "1/8"))),
        Unit("n.strings", "Strings", "Pitch", "new", arrayOf("Root", "Chord", "Ring", "Mix"), floatArrayOf(0f, 0f, .5f, .4f), "Sympathetic strings that ring along in a chord.", mapOf(0 to arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"), 1 to arrayOf("Minor", "Major", "Fifths", "Octaves"))),
        Unit("n.twins", "Twins", "Movement", "new", arrayOf("Detune", "Spread", "Mix"), floatArrayOf(.35f, .8f, .5f), "Two more of you, one on each side."),
        Unit("n.swell", "Swell", "Level", "new", arrayOf("Time", "Sense"), floatArrayOf(.4f, .5f), "Hides the start of every note, like a volume pedal."),
        Unit("n.tilt", "Tilt", "Tone", "new", arrayOf("Dark to bright", "Low cut", "High cut"), floatArrayOf(.5f, 0f, 1f), "Lean it dark or bright, trim the ends."),
        Unit("n.glue", "Glue", "Level", "new", arrayOf("Squeeze", "Speed"), floatArrayOf(.45f, .5f), "Holds it together without flattening it.", old = true),
    )

    /** Chains to start from, the same ones the station's templates use. */
    @JvmField val HOUSE: List<Pair<String, String>> = listOf(
        "Two guitars, too loud" to "n.amp:0.62,0.58,0.67|n.twins:0.18,1,0.55|n.glue:0.4,0.7",
        "Small cheap amp" to "n.muff:0.5,0.55,0.5|n.amp:0.2,0.45,0.34|n.tilt:0.5,0.4,0.62",
        "The wall" to "n.muff:0.75,0.4,0.55|n.amp:0.45,0.45,0.67|n.twins:0.3,1,0.6|n.hall:0.35,0.6,0.25",
        "Feedback that sings" to "n.swell:0.6,0.6|n.muff:0.8,0.5,0.5|p.delay:0.6,0.55,0.35|n.hall:0.6,0.5,0.35",
        "Squeezed twin lead" to "p.squash:0.95,0.9|n.muff:0.55,0.55,0.5|p.squash:0.7,0.8|n.twins:0.2,1,0.55",
        "Backwards swell" to "n.muff:0.5,0.5,0.5|t.rev:1|n.glue:0.6,0.5",
        "Sunburnt tape" to "n.tape:0.7,0.75,0.35|n.phaser:0.15,0.6,0.35,0.45|n.hall:0.55,0.5,0.4",
        "Fat dry beat" to "n.tape:0.35,0,0.6|t.punch:0.7,0.35",
        "Everyone at once" to "n.crowd:0.45,0.6,0.85|n.amp:0.25,0.5,0|n.hall:0.05,0.5,0.25",
        "Garage record" to "n.dust:0.5,0.4,0.5|n.glue:0.4,0.5",
        "Eighties drums" to "n.gated:0.4,0.8,0.7|t.punch:0.65,0.5",
        "Robot choir" to "n.robot:0.5,0.15,0.9|n.crowd:0.3,0.4,0.4|n.hall:0.3,0.4,0.3",
        "Falling downstairs" to "n.stairs:0.4,0.65,1,0.55|n.worn:0.4,0.4,0.6,0.25",
        "Frozen" to "n.freeze:0.1,0.15,0.9|n.phaser:0.1,0.6,0.3,0.4|n.hall:0.6,0.5,0.4",
        "Shattered" to "n.skip:0.6,0.5,0.3|n.grain:0.2,0.6,1,0.4|n.hall:0.2,0.4,0.2",
        "Next door" to "n.tilt:0.2,0.2,0.35|n.hall:0,0.8,0.3",
    )

    /** A one-channel sound through a chain, back to one channel (Mess Machine's sounds are mono). */
    @JvmOverloads fun mono(x: FloatArray, rate: Int, bpm: Int, chain: String, loop: Boolean, ir: FloatArray? = null): FloatArray { val o = run(x, x, rate, bpm, read(chain), loop, if (ir == null) null else arrayOf(ir)); return FloatArray(o[0].size) { (o[0][it] + o[1][it]) * .5f } }

    fun unit(id: String): Unit? = ALL.firstOrNull { it.id == id }
    /** Which setting a stepped knob is on. */
    fun stop(u: Unit, k: Int, v: Float): Int { val s = u.stops[k] ?: return 0; return (v.coerceIn(0f, 1f) * (s.size - 1)).roundToInt() }
    fun label(u: Unit, k: Int, v: Float): String {
        u.stops[k]?.let { return it[stop(u, k, v)] }
        return when {
            u.id == "n.shift" && k == 0 -> { val h = shiftHz(v); if (abs(h) < .5) "0 Hz" else "${if (h > 0) "+" else ""}${h.roundToInt()} Hz" }
            u.id == "n.hall" && k == 0 -> "${(hallSec(v) * 10).roundToInt() / 10f} s"
            u.id == "n.tilt" && k == 1 -> if (v < .02f) "off" else "${(20 * 2.0.pow(v * 6.0)).roundToInt()} Hz"
            u.id == "n.tilt" && k == 2 -> if (v > .98f) "off" else "${(500 * 2.0.pow(v * 5.3)).roundToInt()} Hz"
            u.id == "t.punch" -> { val x = ((v - .5f) * 200).roundToInt(); if (x == 0) "as is" else if (x > 0) "+$x" else "$x" }
            u.from == "pedal" -> Pedals.label(u.id.substring(2), k, v)
            else -> "${(v * 100).roundToInt()}%"
        }
    }

    internal fun shiftHz(v: Float): Double { val x = (v.coerceIn(0f, 1f) - .5) * 2; return (if (x < 0) -1 else 1) * abs(x).pow(2.2) * 700 }
    private fun hallSec(v: Float): Float = 2f * 6f.pow(v.coerceIn(0f, 1f))

    /** Effects that work on the whole loop at once, so they need the next time round to be whole too. */
    private val WHOLE = setOf("n.back", "t.rev", "t.tape", "n.skip")

    /** Kept at the loudness they came in with, since they change the whole sound. Echoes, rooms and squeezes are left as they are. */
    private val LEVELLED = setOf("Dirt", "Tone"); private val ALSO = setOf("p.wah", "t.ring", "t.radio", "n.dust", "t.formant", "p.synth", "n.robot", "n.freeze", "t.punch")

    /** How many seconds a chain can ring on for after the sound stops. */
    fun tailSec(chain: List<Step>, bpm: Int, irSec: Float, loop: Boolean = false): Float {
        var t = 0f
        val s16 = 60f / max(40, bpm) / 4
        for (c in chain) if (c.on) t = max(t, when (c.id) {
            "p.delay" -> if (c.k(4) >= .5f) (s16 * FxParams.echoSteps(c.k(0)) * (2 + 9 * c.k(1))).toFloat() else s16 * Pedals.delaySteps(c.k(0)) * (2 + 10 * c.k(1))
            "p.verb" -> if (Pedals.verbType(c.k(0)) == 2) 2.5f + 3 * c.k(1) else 1f + 2.5f * c.k(1)
            "t.echo" -> (s16 * FxParams.echoSteps(c.k(0)) * (2 + 9 * c.k(1))).toFloat()
            "n.hall" -> hallSec(c.k(0)); "n.space" -> if (loop) .2f else irSec * (.1f + .9f * c.k(0)); "n.worn", "n.stairs" -> s16 * FxParams.echoSteps(c.k(0)).toFloat() * (2 + 11 * c.k(1)); "n.gated" -> .8f; "n.freeze" -> .5f; "n.crowd" -> .1f; "n.back" -> 1.2f
            "n.strings" -> .4f + 3f * c.k(2); "n.grain" -> .4f; "n.shift" -> .5f
            else -> 0f
        })
        return min(t, 12f)
    }
    private fun Step.k(i: Int): Float { val u = unit(id); return (knobs.getOrNull(i) ?: u?.defs?.getOrNull(i) ?: 0f).let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) } }

    /**
     * [l] and [r] through [chain], in order. [loop] true: the sound is a loop, so what rings past the end comes back in at
     * the start and the length stays the same; false: the tail is added. [ir] is Space's recorded place (left, right), at
     * the same rate. [match] keeps the loudness it had. The inputs are never changed.
     */
    fun run(l: FloatArray, r: FloatArray, rate: Int, bpm: Int, chain: List<Step>, loop: Boolean, ir: Array<FloatArray>?, match: Boolean = true): Array<FloatArray> {
        val n = l.size
        val on = chain.filter { it.on && unit(it.id) != null }
        if (n == 0 || on.isEmpty()) return arrayOf(l.copyOf(), r.copyOf())
        val tail = (tailSec(on, bpm, if (ir == null) 0f else ir[0].size.toFloat() / rate, loop) * rate).toInt()
        // a loop is run round enough times for the tail to have filled in, and the last time round is kept
        val turns = if (loop) 1 + ((tail + rate / 5 + n - 1) / n).coerceIn(1, 24) else 1
        // the join: what plays just after the end is blended into the start, so a wandering reverb never clicks there. Backwards
        // needs to hear what comes next, so it gets one more time round.
        val seam = if (loop) min(n / 4, rate / 25) else 0
        val more = if (!loop) 0 else if (on.any { it.id in WHOLE }) n else seam
        val size = if (loop) n * turns + more else n + tail
        val a = FloatArray(size); val b = FloatArray(size)
        if (loop) for (i in 0 until size) { a[i] = l[i % n]; b[i] = r[i % n] } else { l.copyInto(a); r.copyInto(b) }
        val x = Ctx(rate, max(40, bpm), n, if (loop) n else 0)
        for (s in on) {
            val u = unit(s.id)!!; val even = match && (u.kind in LEVELLED || s.id in ALSO); val at = if (loop) n * (turns - 1) else 0
            val p0 = if (even) loud(a, b, n, rate, at) else 0.0
            one(s, a, b, x, ir)
            if (even) { val p1 = loud(a, b, n, rate, at); if (p0 > 1e-6 && p1 > 1e-6) { val g = (p0 / p1).coerceIn(.05, 6.0).toFloat(); for (i in a.indices) { a[i] *= g; b[i] *= g } } }
        }
        val from = if (loop) n * (turns - 1) else 0
        var end = if (loop) from + n else size
        if (!loop) { while (end > n && abs(a[end - 1]) < 2e-4f && abs(b[end - 1]) < 2e-4f) end-- }
        val ol = a.copyOfRange(from, end); val or = b.copyOfRange(from, end)
        for (i in 0 until seam) { val t = .5f - .5f * cos(PI * i / seam).toFloat(); ol[i] = ol[i] * t + a[end + i] * (1 - t); or[i] = or[i] * t + b[end + i] * (1 - t) }
        for (i in ol.indices) { if (ol[i].isNaN() || abs(ol[i]) > 50f) ol[i] = 0f; if (or[i].isNaN() || abs(or[i]) > 50f) or[i] = 0f }
        if (!loop) { val f = min(rate / 100, ol.size - min(n, ol.size)); for (i in 0 until f) { val g = i / f.toFloat(); ol[ol.size - 1 - i] *= g; or[or.size - 1 - i] *= g } }
        var pk = 0f; for (i in ol.indices) pk = max(pk, max(abs(ol[i]), abs(or[i])))
        if (pk > .98f) { val g = .98f / pk; for (i in ol.indices) { ol[i] *= g; or[i] *= g } }
        return arrayOf(ol, or)
    }

    /** How loud it sounds: the level of the parts that are playing, with the deep lows counted less. */
    private fun loud(l: FloatArray, r: FloatArray, n0: Int, rate: Int, from: Int = 0): Double {
        val n = from + n0
        val w = max(1, rate / 10); val a = 1 - exp(-2 * PI * 120 / rate); var zl = 0.0; var zr = 0.0
        val v = ArrayList<Double>(); var i = from
        while (i < n) { var s = 0.0; val e = min(n, i + w); for (j in i until e) { zl += (l[j] - zl) * a; zr += (r[j] - zr) * a; val p = l[j] - zl; val q = r[j] - zr; s += p * p + q * q }; v.add(s / (e - i)); i = e }
        val top = v.maxOrNull() ?: return 0.0; val keep = v.filter { it > top * .01 }
        return if (keep.isEmpty()) 0.0 else sqrt(keep.sum() / keep.size)
    }

    private class Ctx(val rate: Int, val bpm: Int, val n: Int, val period: Int) {
        /** Samples in a sixteenth. In a loop the beat is counted from the loop's own start. */
        val s16 = rate * 60.0 / bpm / 4
        fun at(i: Int): Double = (if (period > 0) i % period else i) / s16
    }

    private fun one(s: Step, l: FloatArray, r: FloatArray, x: Ctx, ir: Array<FloatArray>?) {
        val k = FloatArray(5) { s.k(it) }
        when {
            s.id == "p.delay" -> { delay(s, l, r, x, k); return }
            s.id == "p.crush" && k[3] >= .5f -> { crush(l, r, k); return }
            s.id == "p.drive" && k[2] >= .5f -> { dirty(l, r, x, floatArrayOf(k[0], k[1], 1f)); return }
            s.id == "p.squash" && k[2] >= .5f -> { glue(l, r, x, floatArrayOf(k[0], .5f)); val g = .5f + k[1]; for (i in l.indices) { l[i] *= g; r[i] *= g }; return }
            s.id == "p.octave" -> { octave(l, r, x, k); return }
            s.id.startsWith("p.") -> { pedal(s, l, r, x); return }
        }
        when (s.id) {
            "t.echo" -> echo(l, r, x, k); "t.gate" -> gate(l, r, x, k); "t.stutter" -> stutter(l, r, x, k); "t.pump" -> pump(l, r, x, k)
            "t.crush" -> crush(l, r, k); "t.dirty" -> dirty(l, r, x, k); "t.ring" -> ring(l, r, x, k); "t.rev" -> reverse(l, r, x, k)
            "t.flange" -> flange(l, r, x, k); "t.pan" -> pan(l, r, x, k); "t.formant" -> formant(l, r, x, k); "t.harm" -> harm(l, r, x, k)
            "t.punch" -> punch(l, r, x, k); "t.radio" -> radio(l, r, x, k); "t.tape" -> tapeStop(l, r, x, k); "t.filter" -> filter(l, r, x, k)
            "n.amp" -> amp(l, r, x, k); "n.muff" -> muff(l, r, x, k); "n.rat" -> rat(l, r, x, k); "n.tape" -> tape(l, r, x, k); "n.dust" -> dust(l, r, x, k)
            "n.worn" -> worn(l, r, x, k); "n.stairs" -> stairs(l, r, x, k); "n.gated" -> gated(l, r, x, k); "n.freeze" -> freeze(l, r, x, k); "n.chop" -> chop(l, r, x, k); "n.robot" -> robot(l, r, x, k); "n.crowd" -> crowd(l, r, x, k)
            "n.hall" -> hall(l, r, x, k); "n.space" -> space(l, r, x, k, ir); "n.back" -> back(l, r, x, k); "n.phaser" -> phaser(l, r, x, k)
            "n.shift" -> shift(l, r, x, k); "n.grain" -> grain(l, r, x, k); "n.skip" -> skip(l, r, x, k); "n.strings" -> strings(l, r, x, k)
            "n.twins" -> twins(l, r, x, k); "n.swell" -> swell(l, r, x, k); "n.tilt" -> tilt(l, r, x, k); "n.glue" -> glue(l, r, x, k)
        }
    }

    /* ---------------- the pedals: the Pedal Station's own board, one for each side ---------------- */
    private fun pedal(s: Step, l: FloatArray, r: FloatArray, x: Ctx) {
        val id = s.id.substring(2); val kn = mapOf(id to FloatArray(Pedals.pedal(id)!!.defs.size) { s.k(it) })
        var same = true; for (i in l.indices) if (l[i] != r[i]) { same = false; break }
        val a = Pedals.Board(x.rate); a.configure(setOf(id), kn, x.bpm); a.reset()
        val wide = FloatArray(l.size)
        a.process(l, 0, l.size, wide)
        if (same) { for (i in l.indices) { val m = l[i]; l[i] = m + wide[i]; r[i] = m - wide[i] }; return }
        val b = Pedals.Board(x.rate); b.configure(setOf(id), kn, x.bpm); b.reset()
        val w2 = FloatArray(r.size); b.process(r, 0, r.size, w2)
        for (i in l.indices) { l[i] += wide[i]; r[i] -= w2[i] }
    }

    /** The Delay, with both kinds of repeat. Ducking turns only the echoes down while the sound itself is playing. */
    private fun delay(s: Step, l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val dl = l.copyOf(); val dr = r.copyOf()
        if (k[4] >= .5f) echo(l, r, x, floatArrayOf(k[0], k[1], 1f, k[2])) else pedal(s, l, r, x)
        if (k[3] < .01f) return
        val up = (1 - exp(-1.0 / (.006 * x.rate))).toFloat(); val dn = (1 - exp(-1.0 / (.22 * x.rate))).toFloat(); var e = 0f; var top = 1e-4f
        for (i in dl.indices) top = max(top, max(abs(dl[i]), abs(dr[i])))
        for (i in l.indices) {
            val v = max(abs(dl[i]), abs(dr[i])) / top; e += (v - e) * (if (v > e) up else dn)
            val g = 1 - k[3] * min(1f, e * 3f); l[i] = dl[i] + (l[i] - dl[i]) * g; r[i] = dr[i] + (r[i] - dr[i]) * g
        }
    }
    /** [a] moved by [semis] with its length kept (Bake's shifter). A loop is moved once, joined to itself, and laid end to end. */
    private fun moved(a: FloatArray, semis: Double, x: Ctx): FloatArray {
        val p = 2.0.pow(semis / 12); val n = x.period
        if (n <= 0 || a.size < n) return Bake.shift(a, p)
        val pad = min(n, x.rate / 4); val w = FloatArray(n + 2 * pad) { val i = it - pad; a[((i % n) + n) % n] }
        val o = Bake.shift(w, p); val f = min(pad / 2, x.rate / 50); val one = FloatArray(n) { o[it + pad] }
        for (i in 0 until f) { val t = i / f.toFloat(); one[n - f + i] = one[n - f + i] * (1 - t) + o[pad - f + i] * t }
        return FloatArray(a.size) { one[it % n] }
    }
    private fun alike(l: FloatArray, r: FloatArray): Boolean { for (i in l.indices) if (l[i] != r[i]) return false; return true }
    /** The octave below, on whole chords. Smoothed like the pedal, so it sits under the note like a bass. */
    private fun octave(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val a = moved(l, -12.0, x); val b = if (alike(l, r)) a.copyOf() else moved(r, -12.0, x); val c = lp(1100.0, x.rate)
        for (d in arrayOf(a, b)) { var z1 = 0f; var z2 = 0f; for (i in d.indices) { z1 += (d[i] - z1) * c; z2 += (z1 - z2) * c; d[i] = z2 } }
        for (i in l.indices) { l[i] = l[i] * k[1] + a[i] * k[0] * 1.6f; r[i] = r[i] * k[1] + b[i] * k[0] * 1.6f }
    }

    /* ---------------- the throws: the master throws' own maths ---------------- */
    private fun echo(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val dt = (x.s16 * FxParams.echoSteps(k[0])).toInt().coerceAtLeast(1); val fb = min(.9f, .55f * FxParams.echoFbMul(k[1]))
        val a = if (k[2] > .97f) 1f else lp(FxParams.toneHz(k[2]).toDouble(), x.rate); val hp = exp(-2 * PI * 350 / x.rate).toFloat()
        val dl = FloatArray(dt); val dr = FloatArray(dt); var w = 0; var hl = 0f; var hr = 0f; var xl = 0f; var xr = 0f; var tl = 0f; var tr = 0f
        for (i in l.indices) {
            val el = dl[w]; val er = dr[w]
            hl = hp * (hl + el - xl); hr = hp * (hr + er - xr); xl = el; xr = er
            tl += (hl - tl) * a; tr += (hr - tr) * a
            dl[w] = l[i] * k[3] * .85f + tl * fb; dr[w] = r[i] * k[3] * .85f + tr * fb
            if (++w == dt) w = 0
            l[i] += hl; r[i] += hr
        }
    }
    /** The engine's own soft square: up for the first half, with edges that take [e] of a turn. */
    private fun soft(ph: Double, e: Double): Float {
        val q = e.coerceIn(1e-5, .24)
        return (if (ph < q) ph / q else if (ph < .5) 1.0 else if (ph < .5 + q) 1 - (ph - .5) / q else 0.0).toFloat()
    }
    private fun gate(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val len = FxParams.gateSteps(k[0]); val e = FxParams.smoothSec(k[1]) * x.rate / (len * x.s16)
        for (i in l.indices) { val p = x.at(i) / len; val g = (1 - k[2]) + k[2] * soft(p - floor(p), e); l[i] *= g; r[i] *= g }
    }
    private fun pump(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val len = FxParams.pumpSteps(k[1]); val pw = FxParams.pumpPow(k[2])
        for (i in l.indices) { val p = x.at(i) / len; val f = p - floor(p); val g = (1 - k[0] * (1 - f).pow(pw)).toFloat(); val in0 = min(1.0, f * len * x.s16 / (.002 * x.rate)).toFloat(); val gg = 1 - (1 - g) * in0; l[i] *= gg; r[i] *= gg }
    }
    private fun stutter(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val len = max(16, (FxParams.stutSteps(k[0]) * x.s16).toInt()); val mode = (k[1] * 2).roundToInt(); val beat = 4 * x.s16; val fade = min(len / 4, x.rate / 300)
        val cl = l.copyOf(); val cr = r.copyOf()
        for (i in l.indices) {
            val at = x.at(i) * x.s16; val b = floor(at / beat).toInt()
            if (!(mode == 2 || (mode == 1 && b % 2 == 1) || (mode == 0 && b % 4 == 3))) continue
            val rel = (at - b * beat).toInt(); val j = i - rel + rel % len; if (j < 0) continue
            val q = rel % len; val g = min(1f, min(q, len - q) / fade.toFloat().coerceAtLeast(1f)); val e = if (rel < len) max(g, if (q < fade) 1f else g) else g
            l[i] = cl[j] * e; r[i] = cr[j] * e
        }
    }
    private fun crush(l: FloatArray, r: FloatArray, k: FloatArray) {
        val lv = 2f.pow(FxParams.crushBits(k[0])); val hold = if (k[1] <= .5f) 1 else 1 + ((k[1] - .5f) * 2 * 15).toInt(); var c = 0; var a = 0f; var b = 0f
        for (i in l.indices) { if (--c <= 0) { c = hold; a = kotlin.math.round(l[i] * lv) / lv; b = kotlin.math.round(r[i] * lv) / lv }; l[i] = l[i] * (1 - k[2]) + a * .9f * k[2]; r[i] = r[i] * (1 - k[2]) + b * .9f * k[2] }
    }
    private fun dirty(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val d = 9f * FxParams.driveMul(k[0]); val nn = (1 / tanh(d.toDouble())).toFloat(); val a = if (k[1] > .97f) 1f else lp(FxParams.toneHz(k[1]).toDouble(), x.rate)
        val mk = Engine.MakeUp(x.rate); var zl = 0f; var zr = 0f; val ol = Over(); val or = Over()
        for (i in l.indices) {
            var p = ol.run(l[i]) { (tanh((d * it).toDouble()) * nn).toFloat() }; var q = or.run(r[i]) { (tanh((d * it).toDouble()) * nn).toFloat() }
            if (a < 1f) { zl += (p - zl) * a; zr += (q - zr) * a; p = zl; q = zr }
            val g = mk.gain(l[i], r[i], p, q); l[i] = l[i] * (1 - k[2]) + p * g * k[2]; r[i] = r[i] * (1 - k[2]) + q * g * k[2]
        }
    }
    private fun ring(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val inc = 2 * PI * (30 * 2.0.pow(k[0] * 6.5)) / x.rate; var p = 0.0
        for (i in l.indices) { val m = sin(p).toFloat(); p += inc; if (p > 2 * PI) p -= 2 * PI; l[i] = l[i] * (1 - k[1]) + l[i] * m * k[1]; r[i] = r[i] * (1 - k[1]) + r[i] * m * k[1] }
    }
    private fun reverse(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val per = if (x.period > 0) x.period else x.n; val piece = when ((k[0] * 3).roundToInt()) { 0 -> 4 * x.s16; 1 -> 8 * x.s16; 2 -> 16 * x.s16; else -> per.toDouble() }.toInt().coerceIn(32, max(32, per))
        val f = min(x.rate / 300, piece / 4)
        for (ch in arrayOf(l, r)) {
            var s = 0; val turns = if (x.period > 0) (ch.size + per - 1) / per else 1
            for (t in 0 until turns) { s = t * per; val e0 = min(ch.size, s + per); while (s < e0) { val e = min(e0, s + piece); var i = s; var j = e - 1; while (i < j) { val v = ch[i]; ch[i] = ch[j]; ch[j] = v; i++; j-- }
                if (piece < per) for (q in 0 until min(f, e - s)) { val g = q / f.toFloat(); ch[s + q] *= g; ch[e - 1 - q] *= g }; s = e } }
        }
    }
    private fun rd(b: FloatArray, at0: Double): Float { var a = at0; while (a < 0) a += b.size; val i = a.toInt(); val f = (a - i).toFloat(); val p = b[i % b.size]; val q = b[(i + 1) % b.size]; return p + (q - p) * f }
    private fun flange(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val bl = FloatArray(2048 * (1 + x.rate / 50000)); val br = FloatArray(bl.size); var w = 0; var p = 0.0; val inc = 2 * PI * FxParams.flangeHz(k[0]) / x.rate; val fb = k[2] * .85f; val a = k[3]
        for (i in l.indices) {
            val dl = (.0005 + k[1] * .0045 * (1 + sin(p)) / 2) * x.rate; val dr = (.0005 + k[1] * .0045 * (1 + cos(p)) / 2) * x.rate
            val yl = rd(bl, w - dl); val yr = rd(br, w - dr); bl[w] = l[i] + yl * fb; br[w] = r[i] + yr * fb
            l[i] = l[i] * (1 - a * .3f) + yl * .7f * a; r[i] = r[i] * (1 - a * .3f) + yr * .7f * a
            if (++w == bl.size) w = 0; p += inc; if (p > 2 * PI) p -= 2 * PI
        }
    }
    private fun pan(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val len = FxParams.panSteps(k[0]); for (i in l.indices) { val g = (sin(2 * PI * x.at(i) / len) * k[1]).toFloat(); l[i] *= 1 - max(0f, g); r[i] *= 1 + min(0f, g) }
    }
    /** A two-pole filter that keeps its own state. */
    private class Bq { var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0; var z1 = 0.0; var z2 = 0.0
        fun set(kind: Int, f: Double, q: Double, rate: Int, db: Double = 0.0): Bq {
            val w = 2 * PI * f.coerceIn(10.0, rate * .47) / rate; val c = cos(w); val s = sin(w); val al = s / (2 * q); val a = 10.0.pow(db / 40); val a0: Double
            when (kind) {
                0 -> { a0 = 1 + al; b0 = (1 - c) / 2 / a0; b1 = (1 - c) / a0; b2 = b0; a1 = -2 * c / a0; a2 = (1 - al) / a0 }
                1 -> { a0 = 1 + al; b0 = (1 + c) / 2 / a0; b1 = -(1 + c) / a0; b2 = b0; a1 = -2 * c / a0; a2 = (1 - al) / a0 }
                2 -> { a0 = 1 + al; b0 = al / a0; b1 = 0.0; b2 = -al / a0; a1 = -2 * c / a0; a2 = (1 - al) / a0 }
                3 -> { a0 = 1 + al / a; b0 = (1 + al * a) / a0; b1 = -2 * c / a0; b2 = (1 - al * a) / a0; a1 = b1; a2 = (1 - al / a) / a0 }
                4 -> { val t = 2 * sqrt(a) * al; a0 = (a + 1) + (a - 1) * c + t; b0 = a * ((a + 1) - (a - 1) * c + t) / a0; b1 = 2 * a * ((a - 1) - (a + 1) * c) / a0; b2 = a * ((a + 1) - (a - 1) * c - t) / a0; a1 = -2 * ((a - 1) + (a + 1) * c) / a0; a2 = ((a + 1) + (a - 1) * c - t) / a0 }
                else -> { val t = 2 * sqrt(a) * al; a0 = (a + 1) - (a - 1) * c + t; b0 = a * ((a + 1) + (a - 1) * c + t) / a0; b1 = -2 * a * ((a - 1) + (a + 1) * c) / a0; b2 = a * ((a + 1) + (a - 1) * c - t) / a0; a1 = 2 * ((a - 1) - (a + 1) * c) / a0; a2 = ((a + 1) - (a - 1) * c - t) / a0 }
            }
            return this
        }
        fun run(v: Float): Float { val y = b0 * v + z1; z1 = b1 * v - a1 * y + z2; z2 = b2 * v - a2 * y; return y.toFloat() }
    }
    private const val LP = 0; private const val HP = 1; private const val BP = 2; private const val PEAK = 3; private const val LOW = 4; private const val HIGH = 5
    private fun lp(hz: Double, rate: Int): Float = (1 - exp(-2 * PI * min(hz, rate * .49) / rate)).toFloat()

    private fun formant(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val q = FxParams.formQ(k[1]); val mk = Engine.MakeUp(x.rate); val f = Array(4) { Bq().set(BP, if (it % 2 == 0) FxParams.vowelF1(k[0]) else FxParams.vowelF2(k[0]), q, x.rate) }
        for (i in l.indices) { val a = (f[0].run(l[i]) + .7f * f[1].run(l[i])) * 2.5f; val b = (f[2].run(r[i]) + .7f * f[3].run(r[i])) * 2.5f; val g = mk.gain(l[i], r[i], a, b); l[i] = l[i] * (1 - k[2]) + a * g * k[2]; r[i] = r[i] * (1 - k[2]) + b * g * k[2] }
    }
    private fun harm(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val h = FxParams.harmSemis(k[0]).toDouble(); val a = moved(l, h, x); val b = if (alike(l, r)) a else moved(r, h, x)
        for (i in l.indices) { l[i] += a[i] * k[1]; r[i] += b[i] * k[1] }
    }
    private fun punch(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val pa = FxParams.punchAmt(k[0]).toDouble(); val ps = FxParams.punchAmt(k[1]).toDouble(); val rt = x.rate
        val fa = (1 - exp(-1.0 / (.001 * rt))).toFloat(); val fr = (1 - exp(-1.0 / (.02 * rt))).toFloat(); val sa = (1 - exp(-1.0 / (.03 * rt))).toFloat(); val sr = (1 - exp(-1.0 / (.2 * rt))).toFloat(); var ef = 0f; var es = 0f
        for (i in l.indices) { val m = max(abs(l[i]), abs(r[i])); ef += (m - ef) * (if (m > ef) fa else fr); es += (m - es) * (if (m > es) sa else sr); val q = ((ef + 1e-5f) / (es + 1e-5f)).toDouble(); val g = (q.pow(pa) * (1 / q).pow(ps)).toFloat().coerceIn(.1f, 4f); l[i] *= g; r[i] *= g }
    }
    private class Rng(var s: Int) { fun next(): Float { s = s * 1664525 + 1013904223; return (s shr 8) / 8388608f }; fun u(): Float = (next() + 1) * .5f }
    private fun radio(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val lo = FxParams.radioLo(k[0]); val hi = FxParams.radioHi(k[0]); val c = sqrt(lo * hi); val f = Bq().set(BP, c, max(.7, c / (hi - lo)), x.rate); val mk = Engine.MakeUp(x.rate); val hiss = k[1] * .04f; val n = Rng(22222)
        for (i in l.indices) { val m = f.run((l[i] + r[i]) * .5f) * 1.6f; val y0 = (tanh(m * 2.2) * .7).toFloat(); val y = y0 * mk.gain(l[i], r[i], y0, y0) + n.next() * hiss; l[i] = l[i] * (1 - k[2]) + y * k[2]; r[i] = r[i] * (1 - k[2]) + y * k[2] }
    }
    private fun tapeStop(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val per = if (x.period > 0) x.period else x.n; val len = min((x.rate * (.25 + 1.75 * k[0])).toInt(), per); val turns = if (x.period > 0) l.size / per else 1
        for (ch in arrayOf(l, r)) for (t in 0 until turns) { val s = t * per + per - len; val src = ch.copyOfRange(s, s + len); var p = 0.0
            for (i in 0 until len) { val f = i / len.toDouble(); val j = p.toInt(); val q = (p - j).toFloat(); val a = src[min(j, len - 1)]; val b = src[min(j + 1, len - 1)]; ch[s + i] = (a + (b - a) * q) * min(1.0, (1 - f) * 8).toFloat(); p += 1 - f } }
    }
    private fun filter(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val high = k[2] > .5f; val f = if (high) 20 * 300.0.pow(k[0].toDouble()) else 120 * 150.0.pow(k[0].toDouble()); val q = .7 + k[1] * 11
        val a = Bq().set(if (high) HP else LP, f, q, x.rate); val b = Bq().set(if (high) HP else LP, f, q, x.rate); for (i in l.indices) { l[i] = a.run(l[i]); r[i] = b.run(r[i]) }
    }

    /* ---------------- new ---------------- */

    private inline fun sides(l: FloatArray, r: FloatArray, go: (FloatArray) -> kotlin.Unit) { var same = true; for (i in l.indices) if (l[i] != r[i]) { same = false; break }; go(l); if (same) l.copyInto(r) else go(r) }

    /** Speakers, as filters: where the lows start, the thump, the bite and where the top stops. */
    private fun cab(kind: Int, rate: Int): Array<Bq> = when (kind) {
        1 -> arrayOf(Bq().set(HP, 95.0, .8, rate), Bq().set(PEAK, 180.0, 1.0, rate, 3.0), Bq().set(PEAK, 420.0, .9, rate, -3.0), Bq().set(PEAK, 2600.0, 1.1, rate, 5.0), Bq().set(LP, 4900.0, .75, rate), Bq().set(LP, 6200.0, .7, rate))
        2 -> arrayOf(Bq().set(HP, 68.0, .9, rate), Bq().set(PEAK, 110.0, 1.2, rate, 4.0), Bq().set(PEAK, 480.0, .8, rate, -4.0), Bq().set(PEAK, 3100.0, 1.3, rate, 4.0), Bq().set(LP, 4500.0, .8, rate), Bq().set(LP, 5600.0, .7, rate))
        3 -> arrayOf(Bq().set(HP, 380.0, 1.1, rate), Bq().set(PEAK, 1300.0, 2.0, rate, 8.0), Bq().set(LP, 3300.0, 1.2, rate))
        else -> arrayOf()
    }
    /** Two valve stages (each leans to one side, so the first overtone is an octave up) with a tone control between, then a speaker. */
    private fun amp(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) = sides(l, r) { a ->
        val g1 = 1.2f + 42f * k[0] * k[0]; val g2 = 1f + 5f * k[0]; val bias = .18f; val b0 = tanh(bias.toDouble()).toFloat(); val o1 = Over(); val o2 = Over()
        val pre = Bq().set(HP, 60.0 + 90 * k[0], .7, x.rate); val hi = Bq().set(HIGH, 1500.0, .7, x.rate, (k[1] - .5) * 18); val lo = Bq().set(LOW, 220.0, .7, x.rate, (.5 - k[1]) * 10); val dc = Bq().set(HP, 28.0, .7, x.rate)
        val c = cab((k[2] * 3).roundToInt(), x.rate); var sag = 0f; val sa = (1 - exp(-1.0 / (.008 * x.rate))).toFloat(); val sr = (1 - exp(-1.0 / (.14 * x.rate))).toFloat()
        for (i in a.indices) {
            var v = pre.run(a[i]); val m = abs(v) * g1; sag += (m - sag) * (if (m > sag) sa else sr); val drop = 1 / (1 + .035f * sag * k[0])
            v = o1.run(v) { (tanh((it * g1 * drop + bias).toDouble()) - b0).toFloat() }
            v = lo.run(hi.run(v)); v = o2.run(v) { val z = it * g2; if (z > 0) z / (1 + z * .8f) else z / (1 - z * 1.05f) }
            v = dc.run(v); for (f in c) v = f.run(v)
            a[i] = v * .7f
        }
    }
    /** Two clipping stages in a row and the tone control that scoops the middle. */
    private fun muff(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) = sides(l, r) { a ->
        val g = 3f * 60f.pow(k[0]); val o1 = Over(); val o2 = Over(); val hp = Bq().set(HP, 85.0, .7, x.rate); val z1 = lp(1900.0, x.rate); val z2 = lp(2400.0, x.rate); var a1 = 0f; var a2 = 0f
        val lo = Bq().set(LP, 560.0, .6, x.rate); val hi = Bq().set(HP, 1850.0, .6, x.rate); val lv = .25f + k[2] * .9f; val dc = Bq().set(HP, 30.0, .7, x.rate)
        for (i in a.indices) { var v = hp.run(a[i]) * g; a1 += (v - a1) * z1; v = o1.run(a1) { (tanh(it * 1.6) * .62).toFloat() } * 11f; a2 += (v - a2) * z2; v = o2.run(a2) { (tanh(it * 1.6) * .62).toFloat() }
            a[i] = dc.run(lo.run(v) * (1 - k[1]) * 1.3f + hi.run(v) * k[1] * 1.7f) * lv }
    }
    /** One very high gain stage that can only move so fast, hard clipped, into a single treble cut. */
    private fun rat(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) = sides(l, r) { a ->
        val g = 4f * 160f.pow(k[0]); val o = Over(); val hp = Bq().set(HP, 60.0 + 260 * k[0], .6, x.rate); val slew = (.9f / (1 + 5 * k[0])) * 48000f / x.rate; var s = 0f; var z = 0f; val c = lp(475 * 2.0.pow((1 - k[1]) * 4.1), x.rate); val lv = .25f + k[2] * .9f; val dc = Bq().set(HP, 30.0, .7, x.rate)
        for (i in a.indices) { val v = hp.run(a[i]) * g; val y = o.run(v) { s += (it - s).coerceIn(-slew, slew); val q = s.coerceIn(-.62f, .62f); s = s.coerceIn(-1.6f, 1.6f); q }; z += (y - z) * c; a[i] = dc.run(z) * lv * 1.2f }
    }
    private fun warble(l: FloatArray, r: FloatArray, rate: Int, period: Int, depth: Float, wowHz: Double, flutHz: Double) {
        if (depth < .005f) return
        // in a loop the wobble turns a whole number of times, so the join can't be heard
        fun whole(hz: Double) = if (period > 0) max(1.0, kotlin.math.round(hz * period / rate)) * rate / period else hz
        val w1 = 2 * PI * whole(wowHz) / rate; val w2 = 2 * PI * whole(flutHz) / rate; val b1 = FloatArray(rate / 20 + 8); val b2 = FloatArray(b1.size); var w = 0; val base = .012 * rate; val d1 = depth * .0055 * rate; val d2 = depth * .00035 * rate
        val n = Rng(5150); val rf = DoubleArray(6) { 2 * PI * whole(.23 + it * .41 + n.u() * .3) / rate }; val rp = DoubleArray(6) { n.u() * 2 * PI }; val ra = DoubleArray(6) { .32 / (1 + it) }; var wander = 0.0
        for (i in l.indices) { if (i % 32 == 0) { wander = 0.0; for (q in 0 until 6) wander += ra[q] * sin(rf[q] * i + rp[q]) }; b1[w] = l[i]; b2[w] = r[i]; val d = max(2.0, base + d1 * (.62 * sin(w1 * i) + wander) + d2 * sin(w2 * i)); l[i] = rd(b1, w - d); r[i] = rd(b2, w - d - .00012 * rate * depth); if (++w == b1.size) w = 0 }
    }
    private fun tape(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        warble(l, r, x.rate, x.period, k[1], .7, 6.3); val g = 1f + 7f * k[2]; val n = Rng(777); val hiss = k[0] * .0016f; val nz = lp(5200.0, x.rate); var h = 0f
        for (a in arrayOf(l, r)) { val o = Over(); val bump = Bq().set(PEAK, 88.0, 1.1, x.rate, 1.0 + 3 * k[0]); val c = lp(17000 * .16.pow(k[0].toDouble()), x.rate); var z = 0f; var y = 0f; var env = 0f; val e = lp(18.0, x.rate)
            for (i in a.indices) { env += (abs(a[i]) - env) * e; var v = o.run(a[i]) { val q = it * g; (q / sqrt(1 + q * q * .9f)) } / g.pow(.72f); v = bump.run(v); val cc = c / (1 + env * 2.2f * k[0]); z += (v - z) * cc; y += (z - y) * min(1f, cc * 1.6f); h += (n.next() - h) * nz; a[i] = y + h * hiss * 3 } }
    }
    private fun dust(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        warble(l, r, x.rate, x.period, k[1] * 1.6f, .55, 4.1); val n = Rng(4242); val per = if (x.period > 0) x.period else l.size; val nl = FloatArray(per); val nr = FloatArray(per); val amt = k[0] * k[0]
        val pops = (per / x.rate.toFloat() * (3 + 60 * amt)).toInt()
        for (p in 0 until pops) { val at = (n.u() * (per - 1)).toInt(); val big = n.u().pow(5) * .5f + .02f; val g = big * amt * 1.3f * (if (n.next() > 0) 1 else -1); val pn = n.u(); val len = 4 + (n.u() * 26).toInt(); for (q in 0 until len) { val e = (1 - q / len.toFloat()).pow(3); val j = (at + q) % per; nl[j] += g * e * n.next().let { .5f + it * .5f } * (1 - pn * .6f); nr[j] += g * e * (.4f + pn * .6f) } }
        val hiss = amt * .004f; val lo = 30 + 420.0 * k[2] * k[2]; val hi = 16000 * .17.pow(k[2].toDouble())
        val f = Array(4) { if (it % 2 == 0) Bq().set(HP, lo, .7, x.rate) else Bq().set(LP, hi, .75, x.rate) }
        for (i in l.indices) { val j = i % per; l[i] = f[1].run(f[0].run(l[i])) + nl[j] * .5f + n.next() * hiss; r[i] = f[3].run(f[2].run(r[i])) + nr[j] * .5f + n.next() * hiss }
    }
    private fun hall(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val v = Verb(x.rate); v.set(hallSec(k[0]), (15000 * .1.pow(k[1].toDouble())).toFloat(), .012f + .04f * k[0], 0f); v.snap(); val hp = Bq().set(HP, 160.0, .7, x.rate); val h2 = Bq().set(HP, 160.0, .7, x.rate); val m = k[2] * 2.4f
        for (i in l.indices) { v.process(l[i], r[i]); val a = hp.run(v.outL); val b = h2.run(v.outR); l[i] = l[i] * (1 - k[2] * .5f) + a * m; r[i] = r[i] * (1 - k[2] * .5f) + b * m }
    }
    private fun back(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val n = l.size; val a = FloatArray(n) { l[n - 1 - it] }; val b = FloatArray(n) { r[n - 1 - it] }; val v = Verb(x.rate); v.set(.5f + 3.5f * k[0], 6500f, .002f, 0f); v.snap(); val hp = Bq().set(HP, 200.0, .7, x.rate); val h2 = Bq().set(HP, 200.0, .7, x.rate)
        for (i in 0 until n) { v.process(a[i], b[i]); a[i] = hp.run(v.outL); b[i] = h2.run(v.outR) }
        val m = k[1] * 2.8f; for (i in 0 until n) { l[i] = l[i] * (1 - k[1] * .5f) + a[n - 1 - i] * m; r[i] = r[i] * (1 - k[1] * .5f) + b[n - 1 - i] * m }
    }
    /** A recorded place: the sound is played in it by multiplying the two in the frequency domain, a block at a time. */
    private fun space(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray, ir: Array<FloatArray>?) {
        if (ir == null || ir[0].isEmpty()) { hall(l, r, x, floatArrayOf(.3f, .4f, k[2], 0f)); return }
        val len = max(64, (ir[0].size * (.1f + .9f * k[0])).toInt()).coerceAtMost(ir[0].size); val pre = (k[1] * .12f * x.rate).toInt()
        val hl = FloatArray(len + pre); val hr = FloatArray(len + pre)
        for (i in 0 until len) { val f = if (i > len * .7f) (len - i) / (len * .3f) else 1f; hl[i + pre] = ir[0][i] * f; hr[i + pre] = ir.getOrElse(1) { ir[0] }[i] * f }
        val wl = if (x.period > 0) round(l, hl, x.period) else convolve(l, hl); val wr = if (x.period > 0) round(r, hr, x.period) else convolve(r, hr)
        // the place is as loud as the sound itself at full mix, whatever recording it came from
        val d0 = loud(l, r, l.size, x.rate); val w0 = loud(wl, wr, l.size, x.rate); val g = (k[2] * d0 / (w0 + 1e-9)).toFloat()
        for (i in l.indices) { l[i] = l[i] * (1 - k[2] * .6f) + wl[i] * g; r[i] = r[i] * (1 - k[2] * .6f) + wr[i] * g }
    }
    /** A loop played through [h] as a circle: what rings past the end is already there at the start. */
    private fun round(x: FloatArray, h: FloatArray, per: Int): FloatArray {
        val hf = FloatArray(per); for (i in h.indices) hf[i % per] += h[i]
        var n = 1024; while (n < per * 2) n *= 2; val from = (x.size / per - 1) * per
        val re = DoubleArray(n); val im = DoubleArray(n); for (i in 0 until per) { re[i] = x[from + i].toDouble(); im[i] = hf[i].toDouble() }; fft(re, im, false)
        // two real signals in one transform: take them apart, multiply, and go back
        val a = DoubleArray(n); val b = DoubleArray(n); for (i in 0 until n) { val j = (n - i) and (n - 1); val xr = (re[i] + re[j]) / 2; val xi = (im[i] - im[j]) / 2; val yr = (im[i] + im[j]) / 2; val yi = (re[j] - re[i]) / 2; a[i] = xr * yr - xi * yi; b[i] = xr * yi + xi * yr }; fft(a, b, true)
        val c = FloatArray(per); for (i in 0 until min(n, 2 * per)) c[i % per] += a[i].toFloat(); return FloatArray(x.size) { c[it % per] }
    }
    /** [x] played through [h], the same length as x. */
    fun convolve(x: FloatArray, h: FloatArray): FloatArray {
        var n = 1024; while (n < h.size * 2 && n < 262144) n *= 2
        val step = n / 2; val parts = (h.size + step - 1) / step; val out = FloatArray(x.size)
        for (p in 0 until parts) {
            val hr = DoubleArray(n); val hi = DoubleArray(n); for (i in 0 until min(step, h.size - p * step)) hr[i] = h[p * step + i].toDouble(); fft(hr, hi, false)
            var s = 0; while (s < x.size) { val re = DoubleArray(n); val im = DoubleArray(n); val m = min(step, x.size - s); for (i in 0 until m) re[i] = x[s + i].toDouble(); fft(re, im, false)
                for (i in 0 until n) { val a = re[i] * hr[i] - im[i] * hi[i]; im[i] = re[i] * hi[i] + im[i] * hr[i]; re[i] = a }; fft(re, im, true)
                val o = s + p * step; for (i in 0 until n) { val j = o + i; if (j >= x.size) break; out[j] += re[i].toFloat() }; s += step }
        }
        return out
    }
    private var twiddle: DoubleArray? = null
    fun fft(re: DoubleArray, im: DoubleArray, inv: Boolean) {
        val n = re.size; var j = 0
        for (i in 1 until n) { var b = n shr 1; while (j and b != 0) { j = j xor b; b = b shr 1 }; j = j xor b; if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val c = im[i]; im[i] = im[j]; im[j] = c } }
        val h = n / 2; var tw = twiddle; if (tw == null || tw.size != n) { tw = DoubleArray(n) { if (it < h) cos(2 * PI * it / n) else sin(2 * PI * (it - h) / n) }; twiddle = tw }
        val sg = if (inv) 1.0 else -1.0; var len = 2
        while (len <= n) { val half = len / 2; val st = n / len
            var i = 0; while (i < n) { for (q in 0 until half) { val a = i + q; val b = a + half; val c = tw[q * st]; val s = tw[h + q * st] * sg; val tr = re[b] * c - im[b] * s; val ti = re[b] * s + im[b] * c; re[b] = re[a] - tr; im[b] = im[a] - ti; re[a] += tr; im[a] += ti }; i += len }
            len *= 2 }
        if (inv) for (i in 0 until n) { re[i] /= n.toDouble(); im[i] /= n.toDouble() }
    }
    private fun phaser(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        var hz = .05 * 2.0.pow(k[0] * 7.0); if (x.period > 0) hz = max(1.0, kotlin.math.round(hz * x.period / x.rate)) * x.rate / x.period; val inc = 2 * PI * hz / x.rate
        for ((c, a) in arrayOf(l, r).withIndex()) { val z = FloatArray(6); var fb = 0f; val f0 = k[2] * .8f; var g = 0f
            for (i in a.indices) { if (i % 16 == 0) { val s = .5 + .5 * sin(inc * i + c * PI / 2); val f = 180 * 2.0.pow(1.2 + (s - .5) * 6.2 * k[1] + 1.4); val t = kotlin.math.tan(PI * min(f, x.rate * .45) / x.rate); g = ((t - 1) / (t + 1)).toFloat() }
                var v = a[i] + fb * f0; for (q in 0 until 6) { val y = g * v + z[q]; z[q] = v - g * y; v = y }; fb = v; a[i] = a[i] * (1 - k[3] * .5f) + v * k[3] } }
    }
    /** Every tone moved by the same number of Hz (two all-pass chains a quarter turn apart, multiplied by a slow wheel). */
    private fun shift(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val hz = shiftHz(k[0]); val inc = 2 * PI * hz / x.rate; val ca = doubleArrayOf(.6923878, .9360654322959, .9882295226860, .9987488452737); val cb = doubleArrayOf(.4021921162426, .8561710882420, .9722909545651, .9952884791278); val dn = (.09 * x.rate).toInt()
        for ((c, a) in arrayOf(l, r).withIndex()) { val sa = Array(4) { DoubleArray(4) }; val sb = Array(4) { DoubleArray(4) }; val d = FloatArray(dn); var w = 0; var last = 0.0; val sg = if (c == 0) 1 else -1
            fun ap(v0: Double, co: DoubleArray, s: Array<DoubleArray>): Double { var v = v0; for (q in 0 until 4) { val z = s[q]; val c2 = co[q] * co[q]; val y = c2 * (v + z[3]) - z[1]; z[1] = z[0]; z[0] = v; z[3] = z[2]; z[2] = y; v = y }; return v }
            for (i in a.indices) { val inn = a[i] + d[w] * k[1] * .85f; val p = ap(inn.toDouble(), ca, sa); val q = ap(inn.toDouble(), cb, sb); val an = inc * i; val y = (last * cos(an) + sg * 0.0 - q * sin(an)).toFloat(); last = p; d[w] = y; if (++w == dn) w = 0; a[i] = a[i] * (1 - k[2]) + y * k[2] } }
    }
    private fun grain(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val g = Rng(9001); val len = (x.rate * (.02 + .23 * k[0] * k[0] + .03)).toInt(); val ratio = arrayOf(.5, 1.0, 2.0)[(k[2] * 2).roundToInt()]; val every = max(8, len / 5); val reach = (k[1] * k[1] * 1.1 * x.rate).toInt() + 1; val ol = FloatArray(l.size); val or = FloatArray(l.size); val per = x.period
        var s = 0; while (s < l.size) { val from = s - (g.u() * reach).toInt() - (len * max(0.0, ratio - 1)).toInt(); val pn = g.u(); val a = .5f; val back = g.u() < k[1] * .3f; val st = s + (g.u() * every).toInt()
            for (i in 0 until len) { val o = st + i; if (o >= l.size) break; var q = from + (if (back) len - i else i) * ratio; if (q < 0) { if (per > 0) { while (q < 0) q += per } else continue }; val j = q.toInt(); if (j + 1 >= l.size) continue; val f = (q - j).toFloat(); val e = (.5 - .5 * cos(2 * PI * i / len)).toFloat() * a; ol[o] += (l[j] + (l[j + 1] - l[j]) * f) * e * sqrt(1 - pn) * 1.4f; or[o] += (r[j] + (r[j + 1] - r[j]) * f) * e * sqrt(pn) * 1.4f }
            s += every }
        for (i in l.indices) { l[i] = l[i] * (1 - k[3]) + ol[i] * k[3] * 1.6f; r[i] = r[i] * (1 - k[3]) + or[i] * k[3] * 1.6f }
    }
    private fun skip(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val per = if (x.period > 0) x.period else x.n; val sl = max(64, (x.s16 * arrayOf(.5, 1.0, 2.0)[(k[1] * 2).roundToInt()]).toInt()); val cl = l.copyOf(); val cr = r.copyOf(); val turns = max(1, if (x.period > 0) l.size / per else 1); val f = min(sl / 6, x.rate / 400)
        for (t in 0 until turns) { val g = Rng(17 + (k[2] * 99).roundToInt() * 7919); repeat(5) { g.u() }; var s = 0; while (s < per) { val hit = g.u() < k[0] * .85f; val kind = g.u(); val src = max(0, s - sl * (1 + (g.u() * 3).toInt())); val rep = if (kind > .75f) sl / 2 else if (kind > .62f) sl / 4 else sl
            if (hit && s > 0) for (i in 0 until min(sl, per - s)) { val q = i % rep; val j = t * per + (if (kind < .3f) src + min(sl, per - src) - 1 - i else (if (kind < .62f) src else s) + q); val e = min(1f, min(q, rep - 1 - q) / f.toFloat().coerceAtLeast(1f)); val o = t * per + s + i; if (j in cl.indices && o < l.size) { l[o] = cl[j] * e; r[o] = cr[j] * e } }
            s += sl } }
    }
    private fun strings(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val root = 36 + (k[0] * 11).roundToInt(); val ch = arrayOf(intArrayOf(0, 7, 12, 15, 19, 24, 27, 31), intArrayOf(0, 7, 12, 16, 19, 24, 28, 31), intArrayOf(0, 7, 12, 19, 24, 31, 36, 43), intArrayOf(0, 12, 12, 24, 24, 36, 36, 48))[(k[1] * 3).roundToInt()]; val ol = FloatArray(l.size); val or = FloatArray(l.size); val sec = .4 + 5 * k[2] * k[2] + k[2]
        for ((c, s) in ch.withIndex()) { val hz = 440 * 2.0.pow((root + s - 69 + (if (c % 2 == 1) .04 else -.03)) / 12.0); val d = x.rate / hz; val n = d.toInt() + 2; val b = FloatArray(n); var w = 0; val fb = 10.0.pow(-3.0 / (hz * sec)).toFloat().coerceAtMost(.9995f); var z = 0f; val pn = c / 7f; val gl = sqrt(1 - pn) * .5f; val gr = sqrt(pn) * .5f; var dc = 0f; val da = lp(30.0, x.rate)
            for (i in l.indices) { val y = rd(b, w - d + .5); z += (y - z) * .62f; val inn = (l[i] + r[i]) * .5f; dc += (inn - dc) * da; b[w] = (inn - dc) * .12f + z * fb; if (++w == n) w = 0; ol[i] += y * gl; or[i] += y * gr } }
        for (i in l.indices) { l[i] = l[i] * (1 - k[3] * .5f) + ol[i] * k[3] * 1.05f; r[i] = r[i] * (1 - k[3] * .5f) + or[i] * k[3] * 1.05f }
    }
    private fun twins(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val c = k[0] * 28; val a = Pedals.Shifter(x.rate, .045); val b = Pedals.Shifter(x.rate, .053); val up = 2.0.pow(c / 1200.0); val dn = 2.0.pow(-c / 1200.0); val bl = FloatArray((.03 * x.rate).toInt() + 2); val br = FloatArray((.041 * x.rate).toInt() + 2); var w1 = 0; var w2 = 0
        for (i in l.indices) { val m = (l[i] + r[i]) * .5f; val p = bl[w1]; val q = br[w2]; bl[w1] = a.next(m, up); br[w2] = b.next(m, dn); if (++w1 == bl.size) w1 = 0; if (++w2 == br.size) w2 = 0; val s = k[1]; l[i] = l[i] * (1 - k[2] * .4f) + (p + q * (1 - s)) * k[2] * .8f; r[i] = r[i] * (1 - k[2] * .4f) + (q + p * (1 - s)) * k[2] * .8f }
    }
    /** Every new note starts from nothing: the level it hears jumping up is what sets it off. */
    private fun swell(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val up = (1.0 / ((.03 + 1.1 * k[0] * k[0]) * x.rate)).toFloat(); val f = lp(60.0, x.rate); val s = lp(5.0, x.rate); var ef = 0f; var es = 0f; var g = 0f; val th = 2.6f - 1.5f * k[1]; var rest = 0; var fall = false
        for (i in l.indices) { val m = max(abs(l[i]), abs(r[i])); ef += (m - ef) * f; es += (m - es) * s; if (rest > 0) rest--; if (rest == 0 && ef > es * th + .004f) { fall = true; rest = (x.rate * .09f).toInt() }
            if (fall) { g -= 1f / (.004f * x.rate); if (g <= 0f) { g = 0f; fall = false } } else g = min(1f, g + up); val q = g * g; l[i] *= q; r[i] *= q }
    }
    private fun tilt(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) { val d = (k[0] - .5) * 18; for (a in arrayOf(l, r)) { val f = ArrayList<Bq>(); f.add(Bq().set(LOW, 650.0, .5, x.rate, -d)); f.add(Bq().set(HIGH, 650.0, .5, x.rate, d)); if (k[1] >= .02f) f.add(Bq().set(HP, 20 * 2.0.pow(k[1] * 6.0), .7, x.rate)); if (k[2] <= .98f) f.add(Bq().set(LP, 500 * 2.0.pow(k[2] * 5.3), .7, x.rate)); for (i in a.indices) { var v = a[i]; for (b in f) v = b.run(v); a[i] = v } } }
    private fun glue(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val th = -6 - 26 * k[0]; val ratio = 1.5f + 4 * k[0]; val at = (1 - exp(-1.0 / ((.03 * .02.pow(k[1].toDouble())) * x.rate))).toFloat(); val rl = (1 - exp(-1.0 / ((.4 * .12.pow(k[1].toDouble())) * x.rate))).toFloat(); var g = 0f; val mk = -th * (1 - 1 / ratio) * .32f; val h1 = Bq().set(HP, 110.0, .7, x.rate); val h2 = Bq().set(HP, 110.0, .7, x.rate)
        for (i in l.indices) { val d = 20 * kotlin.math.log10(max(abs(h1.run(l[i])), abs(h2.run(r[i]))) + 1e-6f); val o = d - th; val w = if (o <= -4) 0f else if (o >= 4) o * (1 - 1 / ratio) else (1 - 1 / ratio) * (o + 4) * (o + 4) / 16; g += (w - g) * (if (w > g) at else rl); val q = 10f.pow((mk - g) / 20); l[i] *= q; r[i] *= q }
    }

    /** The dirt, the lost treble and the drift are inside the loop, so they add up with every repeat. */
    private fun worn(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val dt = (x.s16 * FxParams.echoSteps(k[0])).coerceAtLeast(8.0); val fb = k[1] * .98f; val dl = FloatArray(dt.toInt() + x.rate / 50 + 8); val dr = FloatArray(dl.size); var w = 0; val c = lp(11000 * .17.pow(k[2].toDouble()), x.rate); val h = lp(130.0, x.rate); val g = 1 + 2.4f * k[2]; val n = Rng(808)
        var zl = 0f; var zr = 0f; var hl = 0f; var hr = 0f; var to = 0.0; var at = 0.0; val sl = 1 - exp(-1.0 / (.35 * x.rate)); val far = .0022 * x.rate * k[2]
        for (i in l.indices) { if (i % (x.rate / 3) == 0) to = n.next() * far; at += (to - at) * sl; val a = rd(dl, w - dt - far - at); val b = rd(dr, w - dt - far + at); zl += (a - zl) * c; zr += (b - zr) * c; hl += (zl - hl) * h; hr += (zr - hr) * h; val p = (tanh(((zl - hl) * g).toDouble()) / g).toFloat(); val q = (tanh(((zr - hr) * g).toDouble()) / g).toFloat()
            dl[w] = l[i] + q * fb * 1.02f; dr[w] = r[i] + p * fb * 1.02f; if (++w == dl.size) w = 0; l[i] += p * k[3] * 1.3f; r[i] += q * k[3] * 1.3f }
    }
    private fun stairs(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        // the first two octaves are each moved from the sound itself, not from the repeat before, so a step up stays as clean as it started
        val dt = (x.s16 * FxParams.echoSteps(k[0])).toInt().coerceAtLeast(8); val step = arrayOf(12.0, 7.0, -12.0)[(k[2] * 2).roundToInt()]; val fb = k[1] * .92f; val c = lp(5200.0, x.rate)
        val sl = l.copyOf(); val sr = r.copyOf(); val same = alike(l, r); var g = k[3] * 1.3f; var pa = sl; var pb = sr
        for (n in 1..8) {
            if (g < .01f || abs(step * n) > 48 || n * dt >= l.size && x.period == 0) break
            val far = abs(step * n) > 24
            var a = if (far) moved(pa, step, x) else moved(sl, step * n, x); var b = if (same) a else if (far) moved(pb, step, x) else moved(sr, step * n, x); pa = a.copyOf(); pb = b
            for (q in 0 until min(n, 3)) for (d in if (same) arrayOf(a) else arrayOf(a, b)) { var z = 0f; for (i in d.indices) { z += (d[i] - z) * c; d[i] = z } }
            // sides swap on each repeat, as they did
            if (n % 2 == 0) { val t = a; a = b; b = t }
            for (i in n * dt until l.size) { l[i] += a[i - n * dt] * g; r[i] += b[i - n * dt] * g }
            g *= fb
        }
    }
    private fun gated(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val v = Verb(x.rate); v.set(2.6f, 9000f, .004f, 0f); v.snap(); val hold = ((.05 + .55 * k[0] * k[0]) * x.rate).toInt(); val rel = exp(-1.0 / ((.16 * .06.pow(k[1].toDouble())) * x.rate)).toFloat(); val f = lp(90.0, x.rate); val s = lp(7.0, x.rate); var ef = 0f; var es = 0f; var left = 0; var g = 0f; val hp = Bq().set(HP, 180.0, .7, x.rate); val h2 = Bq().set(HP, 180.0, .7, x.rate); val m = k[2] * 3.4f
        for (i in l.indices) { val a = max(abs(l[i]), abs(r[i])); ef += (a - ef) * f; es += (a - es) * s; if (ef > es * 1.35f + .003f) left = hold; if (left > 0) { left--; g += (1 - g) * .02f } else g *= rel; v.process(l[i], r[i]); val p = hp.run(v.outL) * g; val q = h2.run(v.outR) * g; l[i] = l[i] * (1 - k[2] * .3f) + p * m; r[i] = r[i] * (1 - k[2] * .3f) + q * m }
    }
    /** One moment's tones with their timing thrown away, laid over themselves for as long as it takes. */
    private fun freeze(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val n = 8192; val hop = n / 4; val per = if (x.period > 0) x.period else x.n; val g = Rng(31337); val win = DoubleArray(n) { .5 - .5 * cos(2 * PI * it / n) }; val re = DoubleArray(n); val im = DoubleArray(n); val ol = FloatArray(l.size); val or = FloatArray(l.size); var f = 0
        val base = (k[0] * max(0, per - n)).toInt()
        while (f * hop < l.size + n) { val at = (base + (k[1] * k[1] * g.next() * x.rate * .5f).toInt()).coerceIn(0, max(0, per - 1)); for (c in 0 until 2) { val src = if (c == 0) l else r; val out = if (c == 0) ol else or; for (i in 0 until n) { re[i] = (if (at + i < src.size) src[at + i] else 0f) * win[i]; im[i] = 0.0 }; fft(re, im, false)
                for (i in 1 until n / 2) { val m = sqrt(re[i] * re[i] + im[i] * im[i]); val p = g.u() * 2 * PI; re[i] = m * cos(p); im[i] = m * sin(p); re[n - i] = re[i]; im[n - i] = -im[i] }; re[0] = 0.0; im[0] = 0.0; re[n / 2] = 0.0; im[n / 2] = 0.0; fft(re, im, true); val o = f * hop - n; for (i in 0 until n) { val j = o + i; if (j in out.indices) out[j] += (re[i] * win[i] * 1.1).toFloat() } }; f++ }
        for (i in l.indices) { l[i] = l[i] * (1 - k[2]) + ol[i] * k[2] * 1.6f; r[i] = r[i] * (1 - k[2]) + or[i] * k[2] * 1.6f }
    }
    private val CHOPS = intArrayOf(0x8888, 0xAAAA, 0xEEEE, 0x9249, 0x9292, 0xDADA, 0xB6B6, 0xD6D6, 0xF0F0, 0xE4E4, 0xA5A5, 0x8A8A, 0xBABA, 0xFAE8, 0x92B4, 0xECB7)
    private fun chop(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val pat = CHOPS[(k[0] * 15).roundToInt()]; val sp = if (k[2] > .5f) 2.0 else 1.0; val sw = k[1] * .35; val sm = (1 - exp(-1.0 / (.0012 * x.rate))).toFloat(); var g = 0f
        for (i in l.indices) { val p = x.at(i) / sp; val two = floor(p / 2); val f = p - two * 2; val st = (two * 2).toInt() + (if (f >= 1 + sw) 1 else 0); val on = (pat shr (15 - st % 16)) and 1; g += (on - g) * sm; val q = 1 - k[3] * (1 - g); l[i] *= q; r[i] *= q }
    }
    private fun robot(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val nb = 16; val hz = 440 * 2.0.pow((24 + (k[0] * 24).roundToInt() - 69) / 12.0); val a = Array(nb) { Bq().set(BP, 110 * 72.0.pow(it / (nb - 1.0)), 4.6, x.rate) }; val b = Array(nb) { Bq().set(BP, 110 * 72.0.pow(it / (nb - 1.0)), 4.6, x.rate) }; val b2 = Array(nb) { Bq().set(BP, 110 * 72.0.pow(it / (nb - 1.0)), 4.6, x.rate) }; val e = FloatArray(nb); val up = lp(120.0, x.rate); val dn = lp(18.0, x.rate); val n = Rng(1984); var p1 = 0.0; var p2 = .3; var p3 = .6
        for (i in l.indices) { val m = (l[i] + r[i]) * .5f; p1 += hz / x.rate; p2 += hz * 1.006 / x.rate; p3 += hz * 1.994 / x.rate; if (p1 > 1) p1 -= 1.0; if (p2 > 1) p2 -= 1.0; if (p3 > 1) p3 -= 1.0; val ns = n.next(); val c1 = ((p1 + p3 * .6 - .8) * (1 - k[1])).toFloat() + ns * k[1] * .6f; val c2 = ((p2 + p3 * .6 - .8) * (1 - k[1])).toFloat() + ns * k[1] * .6f; var yl = 0f; var yr = 0f
            for (q in 0 until nb) { val v = abs(a[q].run(m)); e[q] += (v - e[q]) * (if (v > e[q]) up else dn); yl += b[q].run(c1) * e[q]; yr += b2[q].run(c2) * e[q] }
            l[i] = l[i] * (1 - k[2]) + yl * k[2] * 9f; r[i] = r[i] * (1 - k[2]) + yr * k[2] * 9f }
    }
    private fun crowd(l: FloatArray, r: FloatArray, x: Ctx, k: FloatArray) {
        val nv = 6; val bl = FloatArray(x.rate / 6); var w = 0; val g = Rng(606); fun whole(hz: Double) = if (x.period > 0) max(1.0, kotlin.math.round(hz * x.period / x.rate)) * x.rate / x.period else hz
        val d = DoubleArray(nv) { (.012 + (.02 + .055 * k[0]) * (it + g.u()) / nv) * x.rate }; val f = DoubleArray(nv) { 2 * PI * whole(.17 + .21 * it) / x.rate }; val ph = DoubleArray(nv) { g.u() * 6.28 }; val pn = FloatArray(nv) { it / (nv - 1f) }; val am = FloatArray(nv) { .75f + .25f * g.u() }; val dep = DoubleArray(nv) { k[1] * .0081 / f[it] / x.rate * x.rate }
        for (i in l.indices) { bl[w] = (l[i] + r[i]) * .5f; var a = 0f; var b = 0f; for (q in 0 until nv) { val v = rd(bl, w - max(2.0, d[q] + min(dep[q], d[q] * .7) * sin(f[q] * i + ph[q]))) * am[q]; a += v * sqrt(1 - pn[q]); b += v * sqrt(pn[q]) }; if (++w == bl.size) w = 0; l[i] = l[i] * (1 - k[2] * .6f) + a * k[2] * .55f; r[i] = r[i] * (1 - k[2] * .6f) + b * k[2] * .55f }
    }

    /* ---------------- chains as text, for packs and presets ---------------- */
    /** "p.drive:0.5,0.6|n.hall:0.4,0.3,0.3" ("!" in front of a step that is off). */
    fun write(c: List<Step>): String = c.joinToString("|") { s -> (if (s.on) "" else "!") + s.id + ":" + s.knobs.joinToString(",") { ((it * 1000).roundToInt() / 1000f).toString().removeSuffix(".0") } }
    fun read(t: String): List<Step> = t.split("|").mapNotNull { p ->
        val off = p.startsWith("!"); val q = if (off) p.substring(1) else p; val id = q.substringBefore(":").trim(); val u = unit(id) ?: return@mapNotNull null
        val v = q.substringAfter(":", "").split(",").map { it.trim().toFloatOrNull() }
        val n = if (v.size < u.defs.size && v.all { it != null }) v.size else u.defs.size // a knob added since the chain was saved stays unsaid, and plays at its default
        Step(id, FloatArray(n) { i -> (v.getOrNull(i) ?: u.defs[i]).let { if (it.isNaN()) u.defs[i] else it.coerceIn(0f, 1f) } }, !off)
    }.take(12)
}

/**
 * Four times the rate for anything that clips, so new overtones above hearing don't fold back down as wrong notes.
 * A 48-tap windowed sinc each way, in four phases.
 */
internal class Over {
    @PublishedApi internal val hist = FloatArray(12); @PublishedApi internal var h = 0; @PublishedApi internal val dn = FloatArray(48); @PublishedApi internal var d = 0
    inline fun run(v: Float, f: (Float) -> Float): Float {
        hist[h] = v; h = if (h == 11) 0 else h + 1
        for (p in 0 until 4) {
            var s = 0f; var i = h; for (t in 11 downTo 0) { s += hist[i] * TAPS[t * 4 + p]; i = if (i == 11) 0 else i + 1 }
            dn[d] = f(s * 4); d = if (d == 47) 0 else d + 1
        }
        var y = 0f; var i = d; for (t in 0 until 48) { y += dn[i] * TAPS[t]; i = if (i == 47) 0 else i + 1 }
        return y
    }
    fun reset() { hist.fill(0f); dn.fill(0f); h = 0; d = 0 }
    companion object { @JvmField val TAPS = FloatArray(48).also { a -> var s = 0.0; for (i in 0 until 48) { val t = i - 23.5; val x = PI * t * .225; val w = .42 - .5 * cos(2 * PI * (i + .5) / 48) + .08 * cos(4 * PI * (i + .5) / 48); val v = sin(x) / x * w; a[i] = v.toFloat(); s += v }; for (i in 0 until 48) a[i] = (a[i] / s).toFloat() } }
}
