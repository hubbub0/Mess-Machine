package com.tideclock.messmachine

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.ui.MessMachineApp
import com.tideclock.messmachine.ui.UiFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Dec 19: Sing (MM-P144), Beatbox (MM-P145) and the delay test with live play (MM-P119). The ears themselves are proven
 * in tools/EngineTest.java on synthetic voices and noises; these flows drive the keys and cards by touch and check that a
 * note or hit heard late is written where it was made.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class VoiceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: AppState

    @Before fun setUp() {
        UiFlags.testing = true
        val ctx: Context = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("mess", 0).edit().putInt("guideSeen", BuildConfig.VERSION_CODE).putBoolean("click", false).putInt("countIn", 0).commit()
        File(ctx.filesDir, "current.json").writeText(Project.demo().toJson())
        state = AppState(ctx)
        rule.setContent { MessMachineApp(state, ticker = false) }
        settle()
        waitFor("the kit to load") { state.project.kit.filter { it.isNotEmpty() }.all { state.lib.loaded(it) } }
    }

    private fun settle() { repeat(3) { ShadowLooper.idleMainLooper(); rule.waitForIdle() } }
    private fun waitFor(what: String, ms: Long = 20000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok()) { if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what"); Thread.sleep(20); settle() }
        settle()
    }
    private fun render(blocks: Int) { val b = FloatArray(1024); repeat(blocks) { state.engine.render(b, 512) }; state.tick(System.nanoTime()) }
    private fun shot(name: String) {
        settle()
        val dir = File("build/screens").also { it.mkdirs() }
        val bmp = rule.activity.window.decorView.rootView.drawToBitmap(Bitmap.Config.ARGB_8888)
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREEN $name ${bmp.width}x${bmp.height}")
    }
    /** Steps in a quarter second at the mess's tempo. */
    private fun quarterSecondSteps(): Double = .25 / (60.0 / state.project.bpm / 4)

    /** MM-P144: the Sing key sits on the Padiano; a note sung a quarter second before it was heard is written that much earlier. */
    @Test fun singLandsWhereYouSang() {
        state.toggleKeyboard(7); settle()
        rule.onNodeWithTag("piano-sing-7").performScrollTo()
        shot("voice-01-padiano-sing")
        val k = state.project.kit[7]
        val before = state.project.pat().notes(k).map { Triple(it.s, it.p, it.l) }
        state.togglePlay(); settle()
        render(40)
        state.setLive { rec = true }; settle()
        render(4)
        val now = com.tideclock.messmachine.engine.nanoTime()
        // a key tapped now (C4), and a sung E4 the ear stamped a quarter second ago
        state.engine.down(990_001, 7, intArrayOf(0), true, false, .8f)
        state.vocal.singNote(7, 64, true, now - 250_000_000L)
        render(16)
        state.engine.up(990_001)
        state.vocal.singNote(7, 64, false, com.tideclock.messmachine.engine.nanoTime())
        render(4); settle()
        val after = state.project.pat().notes(k)
        val tapped = after.firstOrNull { it.p == 0 && Triple(it.s, it.p, it.l) !in before }
        val sung = after.firstOrNull { it.p == 4 && Triple(it.s, it.p, it.l) !in before }
        assertTrue("both notes were written (tapped $tapped, sung $sung)", tapped != null && sung != null)
        val len = state.project.pat().len
        val back = (tapped!!.s - sung!!.s).mod(len)
        assertTrue("the sung note sits ${quarterSecondSteps()} steps earlier: it is $back", kotlin.math.abs(back - quarterSecondSteps()) <= 1.01)
        state.setLive { rec = false }; state.stop(); settle()
    }

    /** MM-P145: the Beatbox key opens the card; trained drums show their score; a hit heard late is written where it was made. */
    @Test fun beatboxCardAndLateHits() {
        rule.onNodeWithTag("beatbox-key").performClick(); settle()
        assertTrue(state.vocal.beatCard)
        rule.onNodeWithTag("beatbox-card").assertExists()
        rule.onNodeWithTag("beatbox-listen").assertIsNotEnabled()
        // three drums trained from clearly different measures (low share, centre, noise, high share, length)
        val r = java.util.Random(5)
        fun takes(vararg base: Float) = List(5) { FloatArray(5) { i -> (base[i] + (r.nextFloat() - .5f) * .04f).coerceIn(0f, 1f) } }
        state.vocal.trainWith(0, takes(.8f, .1f, .2f, .02f, .2f))
        state.vocal.trainWith(1, takes(.1f, .5f, .7f, .3f, .4f))
        state.vocal.trainWith(2, takes(.02f, .9f, .8f, .8f, .3f))
        settle()
        assertTrue(state.vocal.trained)
        assertEquals("it knows all fifteen in training", 1f, state.vocal.accuracy, .001f)
        rule.onNodeWithTag("beatbox-pad-0").performScrollTo()
        val pad0 = state.vocal.padOf(0)
        rule.onNodeWithTag("beatbox-pad-0").performClick(); settle()
        assertTrue("the pad key steps to another pad", state.vocal.padOf(0) != pad0)
        shot("voice-02-beatbox-card")
        // a hit made a quarter second before it was heard lands that much earlier than a plain one
        val pad = state.vocal.padOf(1)
        val k = state.project.kit[pad]
        state.togglePlay(); settle()
        render(40)
        state.setLive { rec = true }; settle()
        render(4)
        val before = (0 until state.project.pat().len).filter { state.project.pat().step(k, it) }.toSet()
        state.vocal.hitPad(pad, .8f, com.tideclock.messmachine.engine.nanoTime() - 250_000_000L, true)
        render(2)
        val heard = state.engine.heard().step
        render(4); settle()
        val now = (0 until state.project.pat().len).filter { state.project.pat().step(k, it) && it !in before }
        assertEquals("one new step (steps were $before, now also $now)", 1, now.size)
        val back = (heard - now[0]).mod(state.project.pat().len)
        assertTrue("the hit sits about ${quarterSecondSteps()} steps back: $back", back >= quarterSecondSteps() - 1.01 && back <= quarterSecondSteps() + 1.01)
        state.setLive { rec = false }; state.stop(); settle()
        rule.onNodeWithTag("beatbox-key").performClick(); settle()
        assertFalse(state.vocal.beatCard)
    }

    /**
     * MM-P148: a training noise lights its pad and plays nothing; the card says the speaker works but headphones are best;
     * while Beatbox listens the engine keeps the app's own sound for the echo guard (the guard itself: tools/EngineTest.java).
     */
    @Test fun beatboxTrainingIsSilentAndKeepsTheAppsSound() {
        rule.onNodeWithTag("beatbox-key").performClick(); settle()
        rule.onNodeWithTag("beatbox-note").assertExists()
        rule.onNodeWithText("headphones are best", substring = true).assertExists()
        val b = FloatArray(1024)
        repeat(8) { state.engine.render(b, 512) }
        assertEquals("nothing sounding before", 0, state.engine.activeVoices())
        val pad = state.vocal.padOf(0)
        state.vocal.trainingNoise(0, FloatArray(5) { .3f })
        settle()
        assertEquals("the training noise lights its pad", pad, state.vocal.litPad)
        var loud = 0f
        repeat(8) { state.engine.render(b, 512); for (v in b) loud = maxOf(loud, kotlin.math.abs(v)) }
        assertEquals("and plays no sound", 0f, loud, 1e-6f)
        shot("voice-04-beatbox-lit")
        // the engine's copy of what it plays, by loudness, while the guard is on
        val g = state.engine.echo
        g.on = true
        state.engine.down(77, pad, intArrayOf(0), false)
        repeat(20) { state.engine.render(b, 512) }
        state.engine.up(77)
        val lv = FloatArray(3)
        val now = com.tideclock.messmachine.engine.nanoTime()
        assertTrue("the guard knows the last half second", g.level(now - 500_000_000L, now, lv))
        g.on = false
        assertTrue("and heard the pad in it (${lv.toList()})", lv.sum() > 1e-6f)
    }

    /**
     * Dec 19 review: the real hit path (the mic tracker, the drum ear, the echo guard and [Vocal.takeHits], what each frame
     * runs while Beatbox listens). The app's own kick coming back through the speaker is dropped; a mouth snare with the app
     * quiet plays its pad; a training noise is kept and plays nothing.
     */
    @Test fun beatboxHitPathDropsEchoesPlaysHitsTrainsSilently() {
        val mr = 16000
        val er = state.rate
        val rd = java.util.Random(219)
        // one mouth drum, as tools/EngineTest.java makes them: 0 kick, 1 snare, 2 hat
        fun hit(kind: Int, sr: Int, gain: Double = 1.0): FloatArray {
            val o = FloatArray((sr * .2).toInt())
            var ph = 0.0; var lp = 0.0; var lp2 = 0.0; var hp = 0.0; var prev = 0.0
            for (i in o.indices) {
                val t = i / sr.toDouble(); val nz = rd.nextGaussian()
                val v = when (kind) {
                    0 -> { val f = 60 + 110 * Math.exp(-t / .03); ph += 2 * Math.PI * f / sr; lp += (nz - lp) * .1; Math.sin(ph) * Math.exp(-t / .07) + .15 * lp * Math.exp(-t / .006) }
                    1 -> { lp += (nz - lp) * .55; lp2 += (lp - lp2) * .12; ph += 2 * Math.PI * 190 / sr; (1.6 * (lp - lp2) + .25 * Math.sin(ph)) * Math.exp(-t / .05) }
                    else -> { hp = .92 * (hp + nz - prev); prev = nz; .9 * hp * Math.exp(-t / .025) }
                }
                o[i] = (.25 * gain * v * minOf(1.0, t / .002)).toFloat()
            }
            return o
        }
        fun measure(seg: FloatArray): List<FloatArray> {
            val t = com.tideclock.messmachine.engine.MouthTracker(mr); val de = com.tideclock.messmachine.engine.DrumEar(mr); t.drumEar = de
            var i = 0; while (i < seg.size) { t.feedAt(seg, i, minOf(128, seg.size - i), 0L); i += 128 }
            val out = ArrayList<FloatArray>(); while (de.next()) out.add(de.outFeat.copyOf()); return out
        }
        fun quiet(n: Int) = FloatArray(n) { (.0008 * rd.nextGaussian()).toFloat() }
        // the mic's 1.8 s: the app's kick back through the speaker at 0.36 s, a mouth snare at 0.9 s, a hat at 1.4 s
        val mic = quiet((mr * 1.8).toInt())
        val appKickAt = .3; val lag = .06
        val kMic = hit(0, mr, .5); val kAt = ((appKickAt + lag) * mr).toInt(); for (i in kMic.indices) mic[kAt + i] += kMic[i]
        val sn = hit(1, mr); val sAt = (.9 * mr).toInt(); for (i in sn.indices) mic[sAt + i] += sn[i]
        val hh = hit(2, mr); val hAt = (1.4 * mr).toInt(); for (i in hh.indices) mic[hAt + i] += hh[i]
        // trained: the snare from this very noise plus four more of each drum
        fun takes(kind: Int, n: Int): List<FloatArray> { val g = mr / 4; val seg = quiet(g * (n + 1)); repeat(n) { k -> val h = hit(kind, mr); for (i in h.indices) seg[g / 2 + k * g + i] += h[i] }; return measure(seg) }
        val snareOwn = measure(mic.copyOfRange(sAt - mr / 10, sAt + mr / 4))
        assertEquals("the snare alone is one hit", 1, snareOwn.size)
        state.vocal.trainWith(0, takes(0, 5))
        state.vocal.trainWith(1, snareOwn + takes(1, 4))
        state.vocal.trainWith(2, takes(2, 5))
        settle()
        // listening, the ear wired as for the mic
        state.vocal.listenForTest()
        val g = state.engine.echo
        g.outDelayNanos = (lag * 1e9).toLong()
        // three seconds back, so every hit is in the past on the engine's clock (as a real one is when it is heard)
        val t0 = com.tideclock.messmachine.engine.nanoTime() - 3_000_000_000L
        // what the app played: its kick at 0.3 s, silence around it, on the engine's clock
        val app = FloatArray((er * 1.8).toInt()); val kApp = hit(0, er); val ka = (appKickAt * er).toInt(); for (i in kApp.indices) app[ka + i] = kApp[i]
        val blk = 240; val st = FloatArray(blk * 2)
        var w = 0
        while (w + blk <= app.size) { for (j in 0 until blk) { st[j * 2] = app[w + j]; st[j * 2 + 1] = app[w + j] }; g.write(st, blk, t0 + (w * 1e9 / er).toLong()); w += blk }
        val tr = state.mouthMic.tracker
        var fed = 0
        fun feedTo(sec: Double) { val end = minOf(mic.size, (sec * mr).toInt()); while (fed < end) { val n = minOf(128, end - fed); tr.feedAt(mic, fed, n, t0 + (fed * 1e9 / mr).toLong()); fed += n } }
        val b = FloatArray(1024)
        // 1: the app's own kick at the mic plays nothing
        feedTo(.75)
        state.vocal.takeHits()
        repeat(4) { state.engine.render(b, 512) }
        assertTrue("the guard called the app's kick its own (${g.echoes} echoes, ${g.passed} passed)", g.echoes >= 1)
        assertEquals("the app's kick played nothing", 0, state.engine.activeVoices())
        assertEquals("and lit no pad", -1, state.vocal.litPad)
        // 2: a mouth snare while the app is quiet plays the snare's pad
        feedTo(1.2)
        state.vocal.takeHits()
        repeat(2) { state.engine.render(b, 512) }
        assertTrue("the snare got through (${g.passed} passed)", g.passed >= 1)
        assertEquals("it was named the snare (${state.vocal.lastHit})", state.vocal.drumNames[1], state.vocal.lastHit)
        assertTrue("and it played (${state.engine.activeVoices()} voices)", state.engine.activeVoices() > 0)
        assertEquals(state.vocal.padOf(1), state.vocal.litPad)
        state.engine.panic(); repeat(40) { state.engine.render(b, 512) }
        // 3: training the hat: the noise is kept as a take, lights its pad, and plays no sound
        state.vocal.listenForTest(train = 2)
        g.outDelayNanos = (lag * 1e9).toLong()
        feedTo(1.8)
        state.vocal.takeHits()
        assertEquals("the training noise was kept", 1, state.vocal.trainCount)
        assertEquals("and lit the hat's pad", state.vocal.padOf(2), state.vocal.litPad)
        var loud = 0f
        repeat(8) { state.engine.render(b, 512); for (v in b) loud = maxOf(loud, kotlin.math.abs(v)) }
        assertEquals("training plays no sound", 0f, loud, 1e-6f)
        state.vocal.switchBeat(false); settle()
    }

    /** MM-P119: the Live tab's pool has the delay test and Hear me live; live play stays off until a test passes. */
    @Test fun delayTestAndLiveSwitch() {
        state.liveRoom.open("pool"); settle()
        // MM-P160: folded to one line until wired headphones are in; a tap opens it
        state.liveRoom.liveFoldOpen = true; settle()
        rule.onNodeWithTag("live-panel").assertExists()
        if (state.vocal.liveCan) {
            rule.onNodeWithTag("live-test").assertExists()
            // MM-P212: the key always answers a tap (it says why it cannot go on)
            rule.onNodeWithTag("live-switch").performClick(); settle()
            assertFalse("no live play before a passing delay test", state.vocal.liveOn)
            rule.onNodeWithTag("live-result").assertExists()
        }
        shot("voice-03-live-panel")
        // MM-P147: every bug note's Audio line says where the output delay goes
        assertTrue("the notes carry the delay chain", state.noteDetails().contains("delay chain: out"))
        state.vocal.switchLive(true); settle()
        assertFalse("no live play before a passing delay test", state.vocal.liveOn)
        // the live rig itself plays the mic through the engine's output
        val rig = com.tideclock.messmachine.engine.LiveRig(state.rate)
        val src = object : com.tideclock.messmachine.engine.LiveSource {
            var t = 0L
            override fun read(buf: FloatArray, frames: Int): Int { for (i in 0 until frames) buf[i] = (.3 * Math.sin(2 * Math.PI * 330 * (t + i) / state.rate)).toFloat(); t += frames; return frames }
            override fun waiting() = 512
            override fun skip(frames: Int) {}
        }
        rig.source = src; rig.on = true
        rig.set(listOf("drive"), emptyMap(), emptyList(), emptyMap(), 120, 1f)
        state.engine.live = rig
        val b = FloatArray(1024); var pk = 0f
        repeat(20) { state.engine.render(b, 512); for (v in b) pk = maxOf(pk, kotlin.math.abs(v)) }
        state.engine.live = null
        assertTrue("the live mic is in the output ($pk)", pk > .1f && rig.gaps == 0)
    }
}
