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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        sendExitNow()
    }

    /** Dec 8: a freeze, a native crash or a memory close in the last run goes out as a bug note by itself (ExitReports). */
    private fun sendExitNow() {
        val key = getSharedPreferences("notes-key", MODE_PRIVATE).getString("key", "").orEmpty()
        Thread({
            try {
                val (title, body) = ExitReports.lastWorthSending(this) ?: return@Thread
                // MM-P72A: the Google Play build sends it to Tyler's Hubbub, with no key
                // MM-P72A, MM-P238: Play, or the sideload build with no key: to Hubbub as a crash report
                if (BuildConfig.PLAY || key.isEmpty()) { HubbubNotes.crash(title + "\n\n" + body, title.take(100)); return@Thread }
                val c = java.net.URL("https://api.github.com/repos/$REPO/issues").openConnection() as java.net.HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("Authorization", "Bearer $key")
                c.setRequestProperty("User-Agent", "MessMachine-Android")
                c.setRequestProperty("Content-Type", "application/json")
                c.connectTimeout = 10000; c.readTimeout = 20000
                val labels = listOf("from-app", "bug")
                c.outputStream.use { it.write(com.tideclock.messmachine.engine.Json.write(mapOf("title" to title, "body" to body, "labels" to labels)).toByteArray()) }
                c.responseCode
                c.disconnect()
            } catch (_: Throwable) {}
        }, "exit-send").start()
    }

    /** A crash's signature for Hubbub's repeat count: the exception line and the first app frame, without numbers that change. */
    private fun crashSig(trace: String): String {
        val lines = trace.lines()
        val first = lines.firstOrNull().orEmpty().substringBefore(':').take(80)
        val frame = lines.firstOrNull { it.trim().startsWith("at com.tideclock") }?.trim()?.substringBefore('(')?.take(80).orEmpty()
        return "$first@$frame"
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
        val build = try { packageManager.getPackageInfo(packageName, 0).longVersionCode.toString() } catch (_: Throwable) { "?" }
        // MM-P72A: the Google Play build sends the crash to Tyler's Hubbub, with no key; MM-P238 (Dec 28): so does the
        // sideload build when no GitHub key is saved (it used to drop the crash), as a "crash" Hubbub counts apart from notes
        if (BuildConfig.PLAY || key.isEmpty()) return Thread({
            val first = trace.lineSequence().firstOrNull().orEmpty().take(80)
            val text = "[Bug] Crash at start, build $build: $first\n\nSent by itself at start: the last run crashed (${Build.MODEL}, Android ${Build.VERSION.RELEASE}).\n\n" + trace.take(3500)
            if (HubbubNotes.crash(text, crashSig(trace)) in 200..299) sentPrefs.edit().putString("sig", sig).commit()
        }, "crash-send").also { it.start() }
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
                c.outputStream.use { it.write(com.tideclock.messmachine.engine.Json.write(mapOf("title" to "[Bug] Crash at start, build $build${if (BuildConfig.EXP) " EXP" else ""}: $first", "body" to body, "labels" to listOf("from-app", "bug"))).toByteArray()) }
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
        // Nov 29 (build 246 crashed before any screen on Tyler's phone, and he has no notes key): when the last start
        // crashed, show the crash on a plain screen that never touches the AppState, with Copy and the GitHub page
        val crashFile = java.io.File(filesDir, "last_crash.txt")
        val okAt = getSharedPreferences("crash-sent", MODE_PRIVATE).getLong("okAt", 0L)
        if (savedInstanceState == null && crashFile.exists() && crashFile.lastModified() > okAt && !Move.needed(this)) {
            val trace = try { crashFile.readText() } catch (_: Throwable) { "(could not read the crash)" }
            moving = true
            setContent { CrashScreen(trace, onCopy = { copyText(trace) }, onSend = { sendCrashPage(trace) }, onOpen = {
                getSharedPreferences("crash-sent", MODE_PRIVATE).edit().putLong("okAt", System.currentTimeMillis()).commit()
                moving = false
                setContent { MessMachineApp(state) }
                startSound()
                handle(intent)
                markStarted()
            }) }
            return
        }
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
        markStarted()
    }

    /** Five seconds up without a crash: a crash file from before this counts as old and the crash screen stays away. */
    private fun markStarted() {
        window.decorView.postDelayed({
            getSharedPreferences("crash-sent", MODE_PRIVATE).edit().putLong("okAt", System.currentTimeMillis()).apply()
        }, 5000)
    }

    private fun copyText(t: String) {
        try {
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Mess Machine crash", t))
            android.widget.Toast.makeText(this, "Crash copied. Paste it to Claude.", android.widget.Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {}
    }

    /** The crash screen's Send: to Hubbub as a crash report, no key needed (MM-P72A, MM-P238). */
    private fun sendCrashPage(t: String) {
        val build = try { packageManager.getPackageInfo(packageName, 0).longVersionCode.toString() } catch (_: Throwable) { "?" }
        // MM-P72A: the Google Play build sends it to Tyler's Hubbub instead of opening GitHub; MM-P238: the sideload build too
        val text = "[Bug] Crash at start, build $build: " + t.lineSequence().firstOrNull().orEmpty().take(70) + "\n\n(${Build.MODEL}, Android ${Build.VERSION.RELEASE})\n\n" + t.take(3500)
        Thread({
            val ok = HubbubNotes.crash(text, t.lineSequence().firstOrNull().orEmpty().substringBefore(':').take(100)) in 200..299
            runOnUiThread { android.widget.Toast.makeText(this, if (ok) (if (BuildConfig.PLAY) "Sent to Tyler. Thanks." else "Sent to Hubbub for Claude.") else "It did not go. Check the connection and tap Send again.", android.widget.Toast.LENGTH_SHORT).show() }
        }, "crash-page").start()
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
                else if (text != null && state.stationLink(text)) Unit
                else if (text != null) state.say("That share was not a Mess Machine file.")
            }
            // accounts: an invite or share link (messmachine://j/<token>, or the site's /join/ page) opens here; anything
            // else is a mess file
            Intent.ACTION_VIEW -> i.data?.let { u ->
                val sch = u.scheme ?: ""
                if (sch == "messmachine" || sch == "https" || sch == "http") { if (!state.stationLink(u.toString()) && !state.cloudLink(u.toString())) state.say("That link is not one this app opens.") }
                else state.importUri(u.toString())
            }
        }
    }
}

/** The last start crashed: the crash, plainly, with Send on GitHub, Copy and Open the app. Touches nothing else. */
@androidx.compose.runtime.Composable
private fun CrashScreen(trace: String, onCopy: () -> Unit, onSend: () -> Unit, onOpen: () -> Unit) {
    val cream = androidx.compose.ui.graphics.Color(0xFFFCF8EE)
    androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF1E1B20))
            .safeDrawingPadding().padding(16.dp),
    ) {
        androidx.compose.material3.Text("Mess Machine crashed last time it opened", color = androidx.compose.ui.graphics.Color(0xFFFFD23F), fontSize = 20.sp)
        androidx.compose.material3.Text(if (BuildConfig.PLAY) "Send this to Tyler so it can be fixed. Then try opening the app." else "Send this to Claude so it can be fixed. Then try opening the app.", color = cream, fontSize = 14.sp,
            modifier = androidx.compose.ui.Modifier.padding(top = 6.dp, bottom = 10.dp))
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.Button(onClick = onSend) { androidx.compose.material3.Text(if (BuildConfig.PLAY) "Send to Tyler" else "Send to Claude") }
            androidx.compose.material3.Button(onClick = onCopy) { androidx.compose.material3.Text("Copy") }
            androidx.compose.material3.Button(onClick = onOpen) { androidx.compose.material3.Text("Open the app") }
        }
        androidx.compose.foundation.text.selection.SelectionContainer(androidx.compose.ui.Modifier.padding(top = 12.dp).weight(1f)
            .verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            androidx.compose.material3.Text(trace, color = cream, fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        }
    }
}

/** Shown for the few seconds the old app's files take to move over (or a crash note takes to go out). */
@androidx.compose.runtime.Composable
private fun MovingScreen(text: String) {
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF1E1B20)),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Text(text, color = androidx.compose.ui.graphics.Color(0xFFFCF8EE))
    }
}
