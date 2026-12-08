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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ApplicationExitInfoBuilder

/** Dec 8: freezes, native crashes and memory closes from the last run become bug notes; ordinary endings do not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExitReportsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val am get() = ctx.getSystemService(ActivityManager::class.java)

    private fun add(reason: Int, at: Long, importance: Int = ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
        shadowOf(am).addApplicationExitInfo(
            ApplicationExitInfoBuilder.newBuilder().setProcessName(ctx.packageName).setReason(reason).setTimestamp(at)
                .setImportance(importance).setDescription("test").build()
        )
    }

    @Test fun firstStartIsHistoryThenAFreezeIsSent() {
        add(ApplicationExitInfo.REASON_ANR, 1000L)
        assertNull("the first start with the feature only records where it is", ExitReports.lastWorthSending(ctx))
        add(ApplicationExitInfo.REASON_ANR, 2000L)
        val note = ExitReports.lastWorthSending(ctx)
        assertNotNull("a freeze since then is sent", note)
        assertTrue(note!!.first.contains("froze"))
        assertNull("and only once", ExitReports.lastWorthSending(ctx))
    }

    @Test fun ordinaryEndingsAndBackgroundCleanupSendNothing() {
        add(ApplicationExitInfo.REASON_USER_REQUESTED, 1000L)
        ExitReports.lastWorthSending(ctx)
        add(ApplicationExitInfo.REASON_USER_REQUESTED, 2000L)
        assertNull("swiped away", ExitReports.lastWorthSending(ctx))
        add(ApplicationExitInfo.REASON_LOW_MEMORY, 3000L, ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED)
        assertNull("memory cleanup in the background", ExitReports.lastWorthSending(ctx))
        add(ApplicationExitInfo.REASON_LOW_MEMORY, 4000L, ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
        assertNotNull("closed for memory while in use", ExitReports.lastWorthSending(ctx))
    }
}
