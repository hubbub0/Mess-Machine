package com.tideclock.messmachine

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import com.tideclock.messmachine.ui.MessMachineApp

/** Holds the one AppState so it outlives the screen. */
open class MessApp : Application() {  // open: the big test runs TestMessApp (app/src/test)
    // accounts: SupabaseApi.orNull is null when this build has no server, and then the app is exactly as before
    val state: AppState by lazy { AppState(this, SupabaseApi.orNull(this)) }

    override fun onCreate() {
        super.onCreate()
        // keep the crash for the next launch, so it can go to Claude as a bug note
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = java.io.StringWriter()
                e.printStackTrace(java.io.PrintWriter(sw))
                java.io.File(filesDir, "last_crash.txt").writeText(sw.toString())
            } catch (_: Throwable) {}
            prev?.uncaughtException(t, e)
        }
        crashSend = sendCrashNow()
    }

    /** The crash being sent at start, if any; the first screen waits for it (up to 9 s) so a crash at start cannot cut it off. */
    var crashSend: Thread? = null

    /**
     * Nov 29 (build 246 crashed on Tyler's phone before any screen drew, so the crash note could never be sent): when
     * the last run crashed, the crash goes to GitHub as a bug note right here, before the AppState or any screen, with
     * the notes key if one is saved. The file stays, so the Notes page still shows it if the app does open. Sent once.
     */
    private fun sendCrashNow(): Thread? {
        val f = java.io.File(filesDir, "last_crash.txt")
        if (!f.exists()) return null
        val trace = try { f.readText() } catch (_: Throwable) { return null }
        val sentPrefs = getSharedPreferences("crash-sent", MODE_PRIVATE)
        val sig = trace.hashCode().toString()
        if (sentPrefs.getString("sig", "") == sig) return null
        val key = getSharedPreferences("notes-key", MODE_PRIVATE).getString("key", "").orEmpty()
        if (key.isEmpty()) return null
        val build = try { packageManager.getPackageInfo(packageName, 0).longVersionCode.toString() } catch (_: Throwable) { "?" }
        return Thread({
            try {
                val c = java.net.URL("https://api.github.com/repos/$REPO/issues").openConnection() as java.net.HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("Authorization", "Bearer $key")
                c.setRequestProperty("User-Agent", "MessMachine-Android")
                c.setRequestProperty("Content-Type", "application/json")
                c.connectTimeout = 10000; c.readTimeout = 20000
                val first = trace.lineSequence().firstOrNull().orEmpty().take(80)
                val body = "Sent by itself at start: the last run crashed (build $build, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}).\n\n```\n${trace.take(12000)}\n```\n"
                c.outputStream.use { it.write(com.tideclock.messmachine.engine.Json.write(mapOf("title" to "[Bug] Crash at start, build $build: $first", "body" to body, "labels" to listOf("from-app", "bug"))).toByteArray()) }
                if (c.responseCode in 200..299) sentPrefs.edit().putString("sig", sig).commit()
                c.disconnect()
            } catch (_: Throwable) {}
        }, "crash-send").also { it.start() }
    }
}

class MainActivity : ComponentActivity() {
    private val state get() = (application as MessApp).state

    override fun onCreate(savedInstanceState: Bundle?) {
        // API 36 draws every app edge to edge (MM-9): the screens pad themselves clear of the bars and the camera cutout
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Nov 29: the last run crashed and its note is going out: wait for it before anything touches the AppState
        val sending = (application as MessApp).crashSend
        if (sending != null && sending.isAlive && !Move.needed(this)) {
            moving = true
            setContent { MovingScreen("Sending the last crash to Claude…") }
            Thread({
                try { sending.join(9000) } catch (_: Throwable) {}
                runOnUiThread {
                    moving = false
                    setContent { MessMachineApp(state) }
                    startSound()
                    if (savedInstanceState == null) handle(intent)
                }
            }, "crash-wait").start()
            return
        }
        // the new app ID's first launch: take the old app's messes before anything reads the settings (Nov 24)
        if (Move.needed(this)) {
            moving = true
            setContent { MovingScreen("Moving your messes over from the old app…") }
            Thread({
                val said = Move.run(this)
                runOnUiThread {
                    moving = false
                    setContent { MessMachineApp(state) }
                    state.say(said)
                    startSound()
                    if (savedInstanceState == null) handle(intent)
                }
            }, "mess-move-in").start()
            return
        }
        setContent { MessMachineApp(state) }
        if (savedInstanceState == null) handle(intent)
    }

    /** True while the old app's files are coming over; nothing may touch the AppState until then. */
    private var moving = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private val midi by lazy { MidiIn(this, state) }

    override fun onStart() {
        super.onStart()
        if (moving) return
        startSound()
    }

    private fun startSound() {
        state.onScreen = true
        state.audio.start()
        try { midi.start() } catch (_: Exception) {}
    }

    override fun onStop() {
        super.onStop()
        if (moving) return
        try { midi.stop() } catch (_: Exception) {}
        state.saveNow()
        // accounts: a mess saved in the last few seconds goes online now, not when the app comes back
        state.cloudBackground()
        state.onScreen = false
        // keep looping in the background only if the music is playing and Settings allows it (MM-10)
        if (state.playing && !state.bgPlay) state.togglePlay()
        if (!state.playing) state.audio.stop()
    }

    private fun handle(i: Intent?) {
        if (i == null) return
        when (i.action) {
            Intent.ACTION_SEND -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val text = i.getStringExtra(Intent.EXTRA_TEXT)
                if (uri != null) state.importUri(uri.toString())
                else if (text != null && text.trimStart().startsWith("{")) state.importText(text)
                else if (text != null) state.say("That share was not a Mess Machine file.")
            }
            // accounts: an invite or share link (messmachine://j/<token>, or the site's /join/ page) opens here; anything
            // else is a mess file
            Intent.ACTION_VIEW -> i.data?.let { u ->
                val sch = u.scheme ?: ""
                if (sch == "messmachine" || sch == "https" || sch == "http") { if (!state.cloudLink(u.toString())) state.say("That link is not one this app opens.") }
                else state.importUri(u.toString())
            }
        }
    }
}

/** Shown for the few seconds the old app's files take to move over. */
@androidx.compose.runtime.Composable
private fun MovingScreen(text: String) {
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF1E1B20)),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Text(text, color = androidx.compose.ui.graphics.Color(0xFFFCF8EE))
    }
}
