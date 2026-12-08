package com.tideclock.messmachine

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

/**
 * Dec 8 (Tyler: "why are you not getting a crash report ... make sure that you do"): the crash handler only sees
 * crashes in Kotlin. A freeze (Android's "isn't responding"), a crash in the audio C code, or Android closing the app
 * for memory while it was on screen or playing leaves no trace there. Android keeps its own record of why each run
 * ended (Android 11 and up); at the next start this reads the newest one it has not seen and, when it is one of those,
 * sends it to GitHub as a bug note by itself, the same inbox as crashes. Ordinary endings (swiped away, stopped, a
 * crash the handler already caught, memory cleanup while in the background) send nothing.
 */
object ExitReports {
    private const val PREFS = "exit-seen"

    /** The note for the last run's ending, or null when there is nothing worth sending. Marks it seen either way. */
    fun lastWorthSending(ctx: Context): Pair<String, String>? {
        if (Build.VERSION.SDK_INT < 30) return null
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return null
        val list = try { am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5) } catch (_: Throwable) { return null }
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getLong("at", 0L)
        val newest = list.maxByOrNull { it.timestamp } ?: return null
        if (newest.timestamp <= seen) return null
        prefs.edit().putLong("at", newest.timestamp).commit()
        if (seen == 0L) return null  // the first start with this feature: older endings are history, not news
        val e = newest
        val onScreen = e.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        val what = when (e.reason) {
            ApplicationExitInfo.REASON_ANR -> "froze (Android's \"isn't responding\")"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed in native code (audio or another C library)"
            ApplicationExitInfo.REASON_LOW_MEMORY -> if (onScreen) "was closed by Android for memory while in use" else return null
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "was closed by Android for using too much CPU or memory"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
            else -> return null
        }
        val where = when {
            e.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "on screen"
            e.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "playing in the background"
            e.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible"
            else -> "in the background"
        }
        val trace = if (e.reason == ApplicationExitInfo.REASON_ANR) try {
            e.traceInputStream?.bufferedReader()?.use { r -> r.lineSequence().take(400).joinToString("\n") }.orEmpty()
        } catch (_: Throwable) { "" } else ""
        val build = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toString() } catch (_: Throwable) { "?" }
        val title = "[Bug] The app $what, build $build${if (BuildConfig.EXP) " EXP" else ""}"
        val body = buildString {
            append("Sent by itself at start: the last run $what, while $where (build $build, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}).\n\n")
            append("- Android's words: ${e.description ?: "(none)"}\n")
            append("- When: ${java.util.Date(e.timestamp)}\n")
            append("- Memory: ${e.pss / 1024} MB pss, ${e.rss / 1024} MB rss\n")
            if (trace.isNotEmpty()) append("\nWhat each thread was doing when it froze:\n\n```\n${trace.take(12000)}\n```\n")
        }
        return title to body
    }
}
