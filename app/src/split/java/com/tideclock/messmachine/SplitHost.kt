package com.tideclock.messmachine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.tideclock.messmachine.engine.Split
import com.tideclock.messmachine.platform.Splitter
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.security.MessageDigest

/**
 * MM-ST2 (Dec 27): the part splitter on this phone, sideload build only (debug and release; the Play build has the
 * stand-in in src/play, so its download does not grow). The model comes from the split-model release, made by
 * .github/workflows/split-model.yml from tools/split/export.py; its SHA-256 is checked before it is kept.
 */
object SplitHost {
    private const val BASE = "https://github.com/hubbub0/Mess-Machine/releases/download/split-model/"
    /** MM-P237 (Dec 28): the 4 part model; the Dec 27 drums and bass one (htdemucs_core.onnx) is deleted once this is in */
    private const val MODEL = "htdemucs_core4.onnx"
    private const val OLD = "htdemucs_core.onnx"

    /** null on a phone that is not 64-bit ARM: the app carries onnxruntime only for those (app/build.gradle.kts) */
    fun make(app: Context): Splitter? = if ("arm64-v8a" !in android.os.Build.SUPPORTED_ABIS) null else object : Splitter {
        private val dir = File(app.filesDir, "models").also { it.mkdirs() }
        private val file = File(dir, MODEL)
        override val ready: Boolean get() = file.length() > 50_000_000
        override val downloadMb = 175

        override fun download(progress: (Float) -> Unit): String? {
            val want = try { fetchText(BASE + "$MODEL.sha256").trim().substringBefore(' ').lowercase() } catch (e: Exception) { return "could not reach the download (${e.message ?: "no connection"})" }
            if (want.length != 64) return "the download is not ready yet"
            val tmp = File(dir, "$MODEL.part")
            val c = open(BASE + MODEL)
            try {
                if (c.responseCode != 200) return "the download said ${c.responseCode}"
                val total = c.contentLengthLong.takeIf { it > 0 } ?: (downloadMb * 1_000_000L)
                val md = MessageDigest.getInstance("SHA-256")
                var got = 0L; var last = 0f
                c.inputStream.use { s -> tmp.outputStream().use { o ->
                    val b = ByteArray(1 shl 16)
                    while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); md.update(b, 0, n); got += n
                        val f = (got.toDouble() / total).toFloat(); if (f - last > .01f) { last = f; progress(f.coerceAtMost(1f)) } }
                } }
                val have = md.digest().joinToString("") { "%02x".format(it) }
                if (have != want) { tmp.delete(); return "the download came in damaged, try again" }
                file.delete(); if (!tmp.renameTo(file)) return "could not keep the download"
                File(dir, OLD).delete()
                return null
            } catch (e: Exception) { tmp.delete(); return "the download stopped (${e.message ?: "no connection"})" }
            finally { c.disconnect() }
        }

        override fun open(): Splitter.Session {
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val session = env.createSession(file.absolutePath, opts)
            return object : Splitter.Session {
                override fun run(mix: FloatArray, mag: FloatArray): Pair<FloatArray, FloatArray> {
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(mix), longArrayOf(1, 2, Split.SEG.toLong())).use { a ->
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(mag), longArrayOf(1, 4, Split.FR.toLong(), Split.T.toLong())).use { b ->
                            session.run(mapOf("mix" to a, "mag" to b)).use { r ->
                                fun arr(i: Int): FloatArray { val fb = (r.get(i) as OnnxTensor).floatBuffer; return FloatArray(fb.remaining()).also { fb.get(it) } }
                                return arr(0) to arr(1)
                            }
                        }
                    }
                }
                override fun close() { try { session.close() } catch (_: Exception) {}; try { opts.close() } catch (_: Exception) {} }
            }
        }
    }

    private fun open(url: String): HttpURLConnection {
        // GitHub answers a release download with a redirect to its file host; follow up to 5 hops by hand
        var u = URL(url)
        repeat(5) {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 60000; c.instanceFollowRedirects = false
            val code = c.responseCode
            if (code in 300..399) { val to = c.getHeaderField("Location"); c.disconnect(); if (to == null || !to.startsWith("https://")) return c; u = URL(u, to); return@repeat }
            return c
        }
        return u.openConnection() as HttpURLConnection
    }

    private fun fetchText(url: String): String { val c = open(url); try { if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}"); return c.inputStream.use { it.readBytes().decodeToString() } } finally { c.disconnect() } }
}
