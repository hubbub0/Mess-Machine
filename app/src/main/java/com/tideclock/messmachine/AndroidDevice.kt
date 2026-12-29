package com.tideclock.messmachine

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.tideclock.messmachine.platform.Device
import com.tideclock.messmachine.platform.MFile

/** The phone for AppState on Android: the same calls AppState made itself before CMP step 4. */
class AndroidDevice(private val app: Context) : Device {
    private val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    override fun readAsset(path: String): ByteArray = app.assets.open(path).use { it.readBytes() }
    override val outputRate: Int? get() = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
    override val outputBurst: Int? get() = am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
    override fun uptimeMillis() = android.os.SystemClock.uptimeMillis()
    override fun nowMillis() = System.currentTimeMillis()
    override fun nanoTime() = System.nanoTime()
    override val isTestRun: Boolean get() = android.os.Build.FINGERPRINT == "robolectric"

    override fun backgroundPlay(on: Boolean): Boolean {
        val i = Intent(app, PlaybackService::class.java)
        if (on) return try { ContextCompat.startForegroundService(app, i); true } catch (_: Exception) { false }
        // stop through the service's own queue (see PlaybackService QUIT), so a start still on its way lands first
        return try { app.startService(Intent(app, PlaybackService::class.java).setAction(PlaybackService.QUIT)); true }
        catch (_: Exception) { try { app.stopService(i) } catch (_: Exception) {}; true }
    }

    override fun shareFile(f: MFile, mime: String, title: String, subject: Boolean) {
        val uri = FileProvider.getUriForFile(app, app.packageName + ".files", f.java())
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            if (subject) putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        app.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    override fun shareText(text: String, title: String) {
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
        app.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun hasMicPermission() =
        ContextCompat.checkSelfPermission(app, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED

    override fun screenDp(): Pair<Int, Int> {
        val dm = app.resources.displayMetrics
        return (dm.widthPixels / dm.density).toInt() to (dm.heightPixels / dm.density).toInt()
    }

    override fun unmeteredNetwork(): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    override fun clipboardText(): String =
        (app.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(app)?.toString() ?: ""

    override fun readUri(uri: String): ByteArray? = if (uri.startsWith("https://universe-canon.netlify.app/media/")) fetchPack(uri) else readFile(uri)

    /** A pack from the station: one file, from that one address, 80 MB at most. */
    private fun fetchPack(url: String): ByteArray? {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        return try {
            c.connectTimeout = 15000; c.readTimeout = 60000; c.instanceFollowRedirects = false
            if (c.responseCode != 200) null
            else c.inputStream.use { s -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(65536); while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > 80 * 1024 * 1024) return null }; o.toByteArray() }
        } finally { c.disconnect() }
    }

    override val canHttpSend: Boolean get() = true
    /** MM-ST1: Hubbub's media API only (Send to the station). */
    override fun httpSend(method: String, url: String, headers: Map<String, String>, body: ByteArray?): Pair<Int, String>? {
        if (!url.startsWith("https://universe-canon.netlify.app/api/media")) return null
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        return try {
            c.connectTimeout = 15000; c.readTimeout = 120000; c.requestMethod = method; c.instanceFollowRedirects = false
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: ""
            code to text
        } catch (e: Exception) { 0 to (e.message ?: "") } finally { c.disconnect() }
    }

    private fun readFile(uri: String): ByteArray? = app.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { it.readBytes() }

    override fun copyUri(uri: String, dest: String): Boolean = try {
        app.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { i -> java.io.File(dest).outputStream().use { o -> i.copyTo(o, 1 shl 16) } } != null
    } catch (_: Throwable) { false }

    override val canEncodeM4a: Boolean get() = true
    override fun encodeM4a(lr: FloatArray, rate: Int, dest: String): Boolean = MediaOut.m4a(lr, rate, dest)
    override val canEncodeClip: Boolean get() = true
    override fun encodeClip(w: Int, h: Int, fps: Int, frames: Int, frame: (Int, IntArray) -> Unit, lr: FloatArray, rate: Int, dest: String, progress: (Float) -> Unit): Boolean =
        MediaOut.clip(w, h, fps, frames, frame, lr, rate, dest, progress)
    override val ownerBuild: Boolean get() = !BuildConfig.PLAY
    override fun sleepMs(ms: Long) { try { Thread.sleep(ms) } catch (_: InterruptedException) {} }
    override fun putSecret(name: String, value: String) = Secrets.put(app, name, value)
    override fun getSecret(name: String): String = Secrets.get(app, name)

    override fun displayName(uri: String): String =
        app.contentResolver.query(android.net.Uri.parse(uri), arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else "" } ?: ""

    override val buildCode: Int get() = BuildConfig.VERSION_CODE
    override val buildVersion: String get() = BuildConfig.VERSION_NAME
    override val gitSha: String get() = BuildConfig.GIT_SHA
    override val siteHost: String get() = BuildConfig.SITE_HOST
    override fun describe(): String = NotesBook.device()
    override fun speakerTest(engine: com.tideclock.messmachine.engine.Engine, rate: Int, click: com.tideclock.messmachine.engine.Sample) =
        SpeakerTest.run(engine, rate, click)

    override fun writeZip(f: MFile, entries: List<Pair<String, ByteArray>>) {
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(f.java()).buffered()).use { z ->
            for ((n, b) in entries) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(b); z.closeEntry() }
        }
    }

    override fun thread(name: String, f: () -> Unit) { Thread({ f() }, name).start() }

    override fun lowWorker(name: String): com.tideclock.messmachine.platform.Worker {
        val e = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, name) }
        return object : com.tideclock.messmachine.platform.Worker { override fun execute(f: () -> Unit) { e.execute { f() } } }
    }

    override fun cloudTokens(): com.tideclock.messmachine.cloud.TokenStore = AndroidTokens(app)
    override fun cloudCache(): com.tideclock.messmachine.cloud.CloudCache = AndroidCache(app)
}
