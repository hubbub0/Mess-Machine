package com.tideclock.messmachine

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.tideclock.messmachine.platform.LiveMicIn

/**
 * MM-P119: the live mic on Android. An AAudio input stream (app/src/main/cpp/mmaudio.c) at the engine's rate; the engine
 * reads it on the writer thread right before each block, through [read], which copies and never waits.
 */
class LiveMic(private val app: Context, private val rate: Int) : LiveMicIn {
    @Volatile override var isOpen = false
        private set
    override var mode: String = ""
        private set

    override fun open(): Boolean {
        if (isOpen) return true
        if (!NativeOut.ok) return false
        val b = try { NativeIn.open(rate) } catch (_: Throwable) { -1 }
        if (b <= 0) return false
        isOpen = true
        mode = try { NativeIn.mode() } catch (_: Throwable) { "" }
        // MM-P147: the output checks its fast path once this closes; the notes say how the mic ran
        MicWatch.opened("AAudio input ${rate / 1000} kHz, $mode, burst $b")
        return true
    }

    override fun close() {
        if (!isOpen) return
        isOpen = false
        try { NativeIn.close() } catch (_: Throwable) {}
        MicWatch.closed()
    }

    override fun read(buf: FloatArray, frames: Int): Int = if (!isOpen) 0 else maxOf(0, NativeIn.read(buf, frames))
    override fun waiting(): Int = if (!isOpen) 0 else NativeIn.waiting()
    override fun skip(frames: Int) { if (isOpen) NativeIn.skip(frames) }

    override fun inputMs(): Double {
        if (!isOpen) return -1.0
        val ns = try { NativeIn.age(System.nanoTime(), rate) } catch (_: Throwable) { -1L }
        return if (ns < 0 || ns > 2_000_000_000L) -1.0 else ns / 1e6
    }

    override fun trouble(): Int = if (!isOpen) 0 else try { NativeIn.trouble() } catch (_: Throwable) { 0 }

    override fun route(): String {
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return ""
        val outs = try { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } catch (_: Throwable) { return "" }
        // the device AAudio is playing to, when it is the output in use
        val id = try { if (NativeOut.ok) NativeOut.deviceId() else 0 } catch (_: Throwable) { 0 }
        outs.firstOrNull { it.id == id && id != 0 }?.let { return kind(it.type) }
        // otherwise the way Android picks: Bluetooth, then wired, then the speaker
        if (outs.any { kind(it.type) == "bluetooth" }) return "bluetooth"
        if (outs.any { kind(it.type) == "wired" }) return "wired"
        if (outs.any { kind(it.type) == "usb" }) return "usb"
        return "speaker"
    }

    private fun kind(t: Int): String = when (t) {
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG -> "wired"
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "usb"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26 /* BLE headset */, 27 /* BLE speaker */, 30 /* BLE broadcast */ -> "bluetooth"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "speaker"
        else -> ""
    }
}

/** The AAudio input (app/src/main/cpp/mmaudio.c), in the same library as [NativeOut]. Touch only when NativeOut.ok. */
object NativeIn {
    external fun open(rate: Int): Int
    external fun read(buf: FloatArray, frames: Int): Int
    external fun waiting(): Int
    external fun skip(frames: Int)
    external fun age(now: Long, rate: Int): Long
    external fun mode(): String
    external fun trouble(): Int
    external fun close()
}
