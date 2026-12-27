package com.tideclock.messmachine

import android.content.Context
import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.Library
import com.tideclock.messmachine.platform.Platform

/** The phone for AppState on Android: the same objects AppState built for itself before CMP step 4. */
class AndroidPlatform(private val app: Context) : Platform {
    override val device = AndroidDevice(app)
    override val settings = AndroidSettings(app.getSharedPreferences("mess", Context.MODE_PRIVATE))
    override val main = AndroidMainThread()
    override val worker = AndroidWorker()
    override val files = JavaFileStore
    override val filesDir: String get() = app.filesDir.path
    override val cacheDir: String get() = app.cacheDir.path
    override fun audioOut(engine: Engine, rate: Int, burst: Int) = AndroidAudioOut(engine, rate, burst, app)
    override fun bench(lib: Library) = Workbench(app, lib)
    override fun notes() = NotesBook(app)
    override fun packs(lib: Library) = AndroidPacks(app.filesDir, lib)
    override fun speech(heard: (String) -> Unit, done: (text: String, problem: String?) -> Unit) = VoiceNote(app, heard, done)
    // Dec 19 (MM-P72A): the Google Play build has no self-updater; Play updates it
    override fun updater(): com.tideclock.messmachine.platform.AppUpdater = if (BuildConfig.PLAY) StoreUpdater() else Updater(app).also { Updater.live = it }
    override fun mouthIn() = MouthMic()
    override fun voice(): com.tideclock.messmachine.platform.VoicePlayer = AndroidVoice(app)
    override fun liveMic(rate: Int): com.tideclock.messmachine.platform.LiveMicIn = LiveMic(app, rate)
    /** MM-ST2: the sideload build's part splitter (src/split); null in the Play build (src/play) */
    override fun splitter(): com.tideclock.messmachine.platform.Splitter? = SplitHost.make(app)
}

/** MM-P61 (Dec 9): What the FAQ's clips from assets/voice, through a MediaPlayer (the music keeps its own stream). */
class AndroidVoice(private val app: Context) : com.tideclock.messmachine.platform.VoicePlayer {
    private var mp: android.media.MediaPlayer? = null
    override fun play(file: String) {
        stop()
        try {
            val fd = app.assets.openFd("voice/$file")
            mp = android.media.MediaPlayer().apply {
                setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                fd.close()
                setOnCompletionListener { it.release(); if (mp === it) mp = null }
                prepare(); start()
            }
        } catch (_: Throwable) { stop() }
    }
    override fun stop() { try { mp?.stop() } catch (_: Throwable) {}; try { mp?.release() } catch (_: Throwable) {}; mp = null }
}

/** AppState as Android makes it: every caller (the activity, the tests) keeps writing AppState(context, ...). */
fun AppState(app: Context, cloudApi: com.tideclock.messmachine.cloud.CloudApi? = null, cloudClock: com.tideclock.messmachine.cloud.Clock? = null) =
    AppState(AndroidPlatform(app), cloudApi, cloudClock)
