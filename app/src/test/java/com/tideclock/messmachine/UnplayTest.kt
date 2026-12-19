package com.tideclock.messmachine

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Sample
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
 * MM-P105 (Tyler's go, Dec 15): a mic take recorded while the loop plays comes in with the loop taken out (the engine
 * kept a copy of what it played); a take with nothing playing is kept as it came; Settings has both switches.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w368dp-h905dp-xhdpi")
class UnplayTest {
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
    private fun energy(x: FloatArray, from: Int, to: Int): Double { var e = 0.0; for (i in from until minOf(to, x.size)) e += x[i] * x[i]; return e }

    @Test fun takesLoseTheLoop() {
        assertTrue("Unplay is on by default", state.unplay)
        assertFalse("Ignore the speaker is off by default", state.ignoreSpeaker)
        val rate = state.engine.rate()
        // the loop plays while the mic listens: the engine keeps its copy
        state.togglePlay(); settle()
        state.engine.tapStart(31)
        val blocks = rate * 3 / 256
        val buf = FloatArray(512)
        val played = FloatArray(blocks * 256)
        for (b in 0 until blocks) { state.engine.render(buf, 256); for (k in 0 until 256) played[b * 256 + k] = (buf[k * 2] + buf[k * 2 + 1]) * .5f }
        // the take: the loop through a speaker 40 ms late and quieter, and a voice over it
        val lag = rate / 25
        val voice = FloatArray(played.size - lag) { i -> if (i > rate / 2 && i < rate * 2) (.1 * Math.sin(2 * Math.PI * 300 * i / rate)).toFloat() else 0f }
        val mic = FloatArray(voice.size) { i -> .6f * played[i + lag] + voice[i] }
        state.takeArrived(Sample("mic", mic, rate), 9)
        waitFor("the take to land") { state.project.kit[9].isNotEmpty() && state.lib.get(state.project.kit[9]) != null }
        val got = state.lib.get(state.project.kit[9])!!.data
        val echoOnly = energy(mic, rate * 2 + rate / 10, mic.size) // after the voice stops: only the loop's echo
        val left = energy(got, rate * 2 + rate / 10, got.size)
        assertTrue("the loop's echo drops over 10 dB (${10 * Math.log10(echoOnly / maxOf(1e-12, left))} dB)", echoOnly > left * 10)
        val vIn = energy(voice, rate, rate * 3 / 2)
        var vo = 0.0
        for (i in rate until rate * 3 / 2) vo += got[i] * voice[i]
        assertTrue("the voice stays (${vo / vIn})", vo / vIn > .75)
        assertTrue("the message says so: ${state.toast}", state.toast?.contains("Unplay took out the beat") == true)
        state.togglePlay(); settle()

        // nothing playing: the take comes in as it was
        state.toast = null
        state.engine.tapStart(31)
        val quiet = FloatArray(rate) { i -> (.2 * Math.sin(2 * Math.PI * 440 * i / rate)).toFloat() }
        state.takeArrived(Sample("mic", quiet, rate), 10)
        waitFor("the second take") { state.project.kit[10].isNotEmpty() && state.lib.get(state.project.kit[10]) != null }
        val q2 = state.lib.get(state.project.kit[10])!!.data
        assertEquals("kept as it came", energy(quiet, 0, quiet.size), energy(q2, 0, q2.size), energy(quiet, 0, quiet.size) * .02)
        assertFalse("nothing taken out: ${state.toast}", state.toast?.contains("Unplay took out") == true)

        // the switches
        state.switchUnplay(false); assertFalse(state.unplay)
        state.switchIgnoreSpeaker(true); assertTrue(state.ignoreSpeaker); assertTrue(state.bench.echoCancel)
        state.switchIgnoreSpeaker(false); state.switchUnplay(true)
    }
}
