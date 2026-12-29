package com.tideclock.messmachine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/**
 * Dec 28. MM-P245: a loop as a small M4A (AAC, 160 kbit/s, about 1.2 MB a minute) for sharing to people. MM-P246: a
 * vertical clip, H.264 video plus AAC sound in one MP4, for TikTok, Reels or Shorts. Both encode with the phone's own
 * MediaCodec and write through MediaMuxer; nothing leaves the phone. Written to a .part file and renamed when done.
 */
object MediaOut {
    private const val AAC_RATE = 160_000

    fun m4a(lr: FloatArray, rate: Int, dest: String): Boolean = mux(dest) { m -> Track(m).also { it.audio(lr, rate) }.let { listOf(it) } }

    fun clip(w: Int, h: Int, fps: Int, frames: Int, frame: (Int, IntArray) -> Unit, lr: FloatArray, rate: Int, dest: String, progress: (Float) -> Unit): Boolean =
        mux(dest) { m -> listOf(Track(m).also { it.video(w, h, fps, frames, frame, progress) }, Track(m).also { it.audio(lr, rate) }) }

    /** Runs the tracks' encoders into one muxer: each track encodes fully into memory first, then they are written in time order. */
    private fun mux(dest: String, make: (MediaMuxer) -> List<Track>): Boolean {
        val part = File("$dest.part"); part.delete()
        var muxer: MediaMuxer? = null
        return try {
            val m = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); muxer = m
            val tracks = make(m)
            for (t in tracks) t.index = m.addTrack(t.format!!)
            m.start()
            // interleave by time so players can stream it
            val all = tracks.flatMap { t -> t.samples.map { t to it } }.sortedBy { it.second.info.presentationTimeUs }
            for ((t, s) in all) m.writeSampleData(t.index, java.nio.ByteBuffer.wrap(s.data), s.info)
            m.stop(); m.release(); muxer = null
            val out = File(dest); out.delete(); part.renameTo(out)
        } catch (_: Throwable) {
            try { muxer?.release() } catch (_: Throwable) {}
            part.delete(); false
        }
    }

    private class Sample(val data: ByteArray, val info: MediaCodec.BufferInfo)

    private class Track(@Suppress("unused") val m: MediaMuxer) {
        var format: MediaFormat? = null
        var index = -1
        val samples = ArrayList<Sample>()

        private fun drain(c: MediaCodec, end: Boolean) {
            val info = MediaCodec.BufferInfo()
            while (true) {
                val o = c.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                when {
                    o == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> format = c.outputFormat
                    o >= 0 -> {
                        val buf = c.getOutputBuffer(o)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                            val b = ByteArray(info.size); buf.position(info.offset); buf.get(b)
                            samples.add(Sample(b, MediaCodec.BufferInfo().also { it.set(0, info.size, info.presentationTimeUs, info.flags) }))
                        }
                        c.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        fun audio(lr: FloatArray, rate: Int) {
            val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 2)
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            f.setInteger(MediaFormat.KEY_BIT_RATE, AAC_RATE)
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); c.start()
            val frames = lr.size / 2; var at = 0
            while (true) {
                val i = c.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val buf = c.getInputBuffer(i)!!; buf.clear()
                    val n = minOf(buf.remaining() / 4, frames - at)
                    for (k in 0 until n * 2) { val v = (lr[at * 2 + k].coerceIn(-1f, 1f) * 32767f).toInt(); buf.put(v.toByte()); buf.put((v shr 8).toByte()) }
                    val us = at * 1_000_000L / rate
                    at += n
                    c.queueInputBuffer(i, 0, n * 4, us, if (at >= frames) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (at >= frames) break
                }
                drain(c, false)
            }
            drain(c, true)
            c.stop(); c.release()
        }

        fun video(w: Int, h: Int, fps: Int, frames: Int, frame: (Int, IntArray) -> Unit, progress: (Float) -> Unit) {
            val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h)
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            f.setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
            f.setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); c.start()
            val argb = IntArray(w * h)
            var n = 0
            while (n < frames) {
                val i = c.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    frame(n, argb)
                    val img = c.getInputImage(i)!!
                    yuv(argb, w, h, img)
                    c.queueInputBuffer(i, 0, w * h * 3 / 2, n * 1_000_000L / fps, if (n == frames - 1) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    n++
                    if (n % 15 == 0) progress(n.toFloat() / frames)
                }
                drain(c, false)
            }
            drain(c, true)
            c.stop(); c.release()
        }

        /** ARGB to the encoder's YUV 4:2:0 image, whatever its plane layout (BT.601, studio range). */
        private fun yuv(argb: IntArray, w: Int, h: Int, img: android.media.Image) {
            val py = img.planes[0]; val pu = img.planes[1]; val pv = img.planes[2]
            val yb = py.buffer; val ub = pu.buffer; val vb = pv.buffer
            for (y in 0 until h) for (x in 0 until w) {
                val p = argb[y * w + x]; val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                yb.put(y * py.rowStride + x * py.pixelStride, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
                if (y % 2 == 0 && x % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128; val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    ub.put((y / 2) * pu.rowStride + (x / 2) * pu.pixelStride, u.toByte())
                    vb.put((y / 2) * pv.rowStride + (x / 2) * pv.pixelStride, v.toByte())
                }
            }
        }
    }
}

/** Dec 28 (MM-P248): a secret kept AES-GCM sealed with a key that lives in the Android Keystore and never leaves it. */
object Secrets {
    private const val ALIAS = "mm-secrets"
    private fun key(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
        val g = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(android.security.keystore.KeyGenParameterSpec.Builder(ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return g.generateKey()
    }
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("station-key", android.content.Context.MODE_PRIVATE)
    fun put(c: android.content.Context, name: String, value: String) {
        if (value.isEmpty()) { prefs(c).edit().remove(name).apply(); return }
        try {
            val ci = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"); ci.init(javax.crypto.Cipher.ENCRYPT_MODE, key())
            val sealed = ci.iv + ci.doFinal(value.toByteArray())
            prefs(c).edit().putString(name, android.util.Base64.encodeToString(sealed, android.util.Base64.NO_WRAP)).apply()
        } catch (_: Throwable) {}
    }
    fun get(c: android.content.Context, name: String): String = try {
        val s = prefs(c).getString(name, null)
        if (s == null) "" else {
            val b = android.util.Base64.decode(s, android.util.Base64.NO_WRAP)
            val ci = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            ci.init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, b, 0, 12))
            String(ci.doFinal(b, 12, b.size - 12))
        }
    } catch (_: Throwable) { "" }
}
