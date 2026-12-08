package com.tideclock.messmachine

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Dec 8: freezes, native crashes and memory closes from the last run become bug notes; ordinary endings do not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExitReportsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private var last: Pair<String, String>? = null
    private fun add(reason: Int, at: Long, importance: Int = ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
        last = ExitReports.noteFor(ctx, ExitReports.Exit(reason, importance, at, "test", 200_000, 250_000))
    }

    @Test fun firstStartIsHistoryThenAFreezeIsSent() {
        add(ApplicationExitInfo.REASON_ANR, 1000L)
        assertNull("the first start with the feature only records where it is", last)
        add(ApplicationExitInfo.REASON_ANR, 2000L)
        assertNotNull("a freeze since then is sent", last)
        assertTrue(last!!.first.contains("froze"))
        add(ApplicationExitInfo.REASON_ANR, 2000L)
        assertNull("and only once", last)
    }

    @Test fun ordinaryEndingsAndBackgroundCleanupSendNothing() {
        add(ApplicationExitInfo.REASON_USER_REQUESTED, 1000L)
        add(ApplicationExitInfo.REASON_USER_REQUESTED, 2000L)
        assertNull("swiped away", last)
        add(ApplicationExitInfo.REASON_LOW_MEMORY, 3000L, ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED)
        assertNull("memory cleanup in the background", last)
        add(ApplicationExitInfo.REASON_LOW_MEMORY, 4000L, ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
        assertNotNull("closed for memory while in use", last)
    }
}
