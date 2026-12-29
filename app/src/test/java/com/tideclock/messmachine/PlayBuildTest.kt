package com.tideclock.messmachine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tideclock.messmachine.engine.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Dec 19 (MM-P72A): the Google Play build. Notes go to Tyler's Hubbub with no key, Play does the updating, and the
 * install permissions are gone from its manifest. The sideload build (what this test runs as) keeps all three as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayBuildTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun theSideloadBuildIsUnchanged() {
        assertFalse("this test runs the debug build, not the Play one", BuildConfig.PLAY)
        val book = NotesBook(ctx)
        assertFalse("sideload notes still use GitHub", book.keyless)
        assertTrue("and the self-updater still checks GitHub", Updater(ctx).selfUpdates)
    }

    @Test fun playNotesNeedNoKeyAndAskForNoReplies() {
        val book = NotesBook(ctx, hubbub = true)
        assertTrue(book.keyless)
        assertTrue("no key needed: Send, Send all and quick notes post at once", book.hasKey)
        book.forgetKey()
        assertTrue("there is no key to forget", book.hasKey)
        var said = ""
        book.checkReplies { said = it }
        assertTrue("no replies come back into the app, and it says so", said.contains("Tyler") && book.lastCheck == said)
    }

    @Test fun theHubbubNoteIsTheShapeTheDropBoxTakes() {
        val body = Json.map(Json.parse(HubbubNotes.json("tuning", "x".repeat(5000), "397 play")))
        assertEquals("mess-machine", body["project"])
        assertEquals("tuning", body["kind"])
        assertEquals("397 play", body["build"])
        assertEquals("Hubbub takes 4000 characters at most", 4000, (body["text"] as String).length)
        assertEquals(setOf("project", "kind", "text", "build"), body.keys)
        assertTrue(HubbubNotes.ENDPOINT.startsWith("https://") && HubbubNotes.ENDPOINT.endsWith("/api/play-note"))
    }

    @Test fun playIsUpdatedByThePlayStore() {
        val u = StoreUpdater()
        assertFalse(u.selfUpdates)
        assertFalse("never offers an update", u.ready)
        assertFalse("never asks to install", u.allowed())
        assertEquals(BuildConfig.VERSION_CODE, u.current)
    }

    @Test fun thePlayManifestDropsTheInstallPermissions() {
        val f = listOf(File("src/play/AndroidManifest.xml"), File("app/src/play/AndroidManifest.xml")).first { it.exists() }
        val m = f.readText()
        for (perm in listOf("REQUEST_INSTALL_PACKAGES", "UPDATE_PACKAGES_WITHOUT_USER_ACTION"))
            assertTrue("$perm is removed", Regex("""$perm"\s+tools:node="remove"""").containsMatchIn(m))
    }

    @Test fun crashReportsGoAsCrashWithASignature() {
        // MM-P238: Hubbub counts kind "crash" apart from notes and a repeat (same sig) once
        val body = Json.map(Json.parse(HubbubNotes.json("crash", "Crash at start", "450 sideload", "java.lang.IllegalStateException@com.tideclock.X.y")))
        assertEquals("crash", body["kind"])
        assertEquals("java.lang.IllegalStateException@com.tideclock.X.y", body["sig"])
        assertTrue("the sideload build names itself", HubbubNotes.buildName().endsWith(" sideload"))
    }

    @Test fun backupLeavesOutTheBigFiles() {
        // MM-P241: Android's backup stops past 25 MB, so the model, takes, packs and Workbench sounds stay out of it
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val f = listOf(File("src/main/res/xml/$name"), File("app/src/main/res/xml/$name")).first { it.exists() }
            val cloud = f.readText().let { t -> if (name.startsWith("data")) t.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>") else t }
            assertTrue("$name keeps messes", cloud.contains("path=\"messes/\""))
            assertTrue("$name keeps the Workbench list", cloud.contains("path=\"bench/bench.json\""))
            for (big in listOf("models", "takes", "packs")) assertFalse("$name leaves out $big", Regex("include[^>]*path=\"$big").containsMatchIn(cloud))
            assertFalse("$name does not take all of bench", cloud.contains("path=\"bench/\""))
        }
    }
}
