package com.tideclock.messmachine.platform

/**
 * The phone itself, for AppState (CMP step 4, the Device interface): assets, the speaker's native rate, the clock,
 * background play, the share sheet, the mic permission, the screen size, the network and the clipboard. Android's
 * version is AndroidDevice; iOS writes its own in Swift or Kotlin.
 */
interface Device {
    /** a file bundled with the app (sounds/..., guide.json) */
    fun readAsset(path: String): ByteArray
    /** the speaker's own rate and burst, or null when the phone does not say */
    val outputRate: Int?
    val outputBurst: Int?
    /** milliseconds since boot, on the same clock touch events use */
    fun uptimeMillis(): Long
    /** the wall clock in milliseconds (Java's currentTimeMillis) */
    fun nowMillis(): Long
    /** a nanosecond clock for timing, the same one the sound thread uses */
    fun nanoTime(): Long
    /** true under the big test (Robolectric), where randomness is seeded */
    val isTestRun: Boolean
    /** start or stop playing with the screen off and a Stop control; false when the phone refused */
    fun backgroundPlay(on: Boolean): Boolean
    /** the phone's share sheet with a file; [subject] also names it for mail */
    fun shareFile(f: MFile, mime: String, title: String, subject: Boolean)
    /** the share sheet with a line of text; throws when nothing on the phone takes it */
    fun shareText(text: String, title: String)
    fun hasMicPermission(): Boolean
    /** the screen in dp, width then height */
    fun screenDp(): Pair<Int, Int>
    /** on Wi-Fi, wired or another network that does not count data; throws when the phone will not say */
    fun unmeteredNetwork(): Boolean
    /** the text on the clipboard, or "" */
    fun clipboardText(): String
    /** the clipboard where reading it takes a moment (Nov 29: a browser asks first); done gets "" when it cannot be read */
    fun clipboardText(done: (String) -> Unit) { done(try { clipboardText() } catch (_: Exception) { "" }) }
    /** the bytes of a file the person picked (the platform's address for it), or null */
    fun readUri(uri: String): ByteArray?
    /** Dec 28 (MM-P244, P255): copy a picked or shared file to [dest] without holding it all in memory where the platform can. */
    fun copyUri(uri: String, dest: String): Boolean = readUri(uri)?.let { MFile(dest).writeBytes(it); true } ?: false
    /** Dec 28 (MM-P245): encode interleaved stereo [lr] at [rate] as AAC in an M4A at [dest]. false: this platform cannot. */
    fun encodeM4a(lr: FloatArray, rate: Int, dest: String): Boolean = false
    val canEncodeM4a: Boolean get() = false
    /**
     * Dec 28 (MM-P246): a video at [dest]: [frames] frames of [w] x [h] at [fps], each drawn into an ARGB array by
     * [frame], with interleaved stereo [lr] at [rate] as its sound. false: this platform cannot.
     */
    fun encodeClip(w: Int, h: Int, fps: Int, frames: Int, frame: (Int, IntArray) -> Unit, lr: FloatArray, rate: Int, dest: String, progress: (Float) -> Unit): Boolean = false
    val canEncodeClip: Boolean get() = false
    /** Dec 28 (MM-P248): wait on a worker thread (between upload tries). */
    fun sleepMs(ms: Long) {}
    /** Dec 28 (MM-P247): this is Tyler's own sideload build, which shows the owner tools (Command Center, engineering switches). */
    val ownerBuild: Boolean get() = false
    /** Dec 28 (MM-P248): keep a secret (the Command Center key) in the phone's locked storage; "" to remove it. */
    fun putSecret(name: String, value: String) {}
    fun getSecret(name: String): String = ""
    /**
     * MM-ST3 (Dec 27): a station pack link fetched where reading takes a moment (a browser cannot wait for the network).
     * false: this platform reads links with readUri on a worker, as Android does.
     */
    fun fetchLink(uri: String, done: (ByteArray?) -> Unit): Boolean = false
    /**
     * MM-ST1 (Dec 27): one HTTPS request with a body, on a worker thread: the status and the reply's text. null where the
     * platform has no such request (then Send to the station shares the file instead). Only Hubbub's media API uses it.
     */
    fun httpSend(method: String, url: String, headers: Map<String, String>, body: ByteArray?): Pair<Int, String>? = null
    /** true where httpSend works (Android); the station key line shows only there */
    val canHttpSend: Boolean get() = false
    /** a picked file's own name, or "" */
    fun displayName(uri: String): String
    /** this build's number, its name ("0.1.204"), its commit, and the web host for links */
    val buildCode: Int
    val buildVersion: String
    val gitSha: String
    val siteHost: String
    /** the phone in a line for the notes ("samsung SM-F956U, Android 17 (API 37)") */
    fun describe(): String
    /** the speaker check: play [click] and hear it through the mic; the time in ms and a line about it */
    fun speakerTest(engine: com.tideclock.messmachine.engine.Engine, rate: Int, click: com.tideclock.messmachine.engine.Sample): Pair<Double, String>
    /** write a zip of named files (the stems) */
    fun writeZip(f: MFile, entries: List<Pair<String, ByteArray>>)
    /** run [f] on a thread of its own */
    fun thread(name: String, f: () -> Unit)
    /** a second worker at low priority, so its jobs (baking) never hold up sound or loading */
    fun lowWorker(name: String): Worker
    /** where the account keeps its sign-in, and its cached lists */
    fun cloudTokens(): com.tideclock.messmachine.cloud.TokenStore
    fun cloudCache(): com.tideclock.messmachine.cloud.CloudCache
}
