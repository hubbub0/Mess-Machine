package com.tideclock.messmachine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tideclock.messmachine.engine.Engine
import com.tideclock.messmachine.engine.Json
import com.tideclock.messmachine.engine.MessPack
import com.tideclock.messmachine.engine.Project
import com.tideclock.messmachine.engine.Sample
import com.tideclock.messmachine.engine.Wav
import com.tideclock.messmachine.engine.ZipKit
import com.tideclock.messmachine.platform.MFile as File
import kotlin.math.roundToInt

/**
 * Dec 28 (the sweeps, MM-P243 and on): everything that takes a mess out of the app or brings one in, moved out of AppState.
 *  - Pour it out (MM-P245): a small M4A to share with people; full-quality WAV, stems and MIDI under For music software.
 *  - Share as a clip (MM-P246): a 9:16 video of the loop over one of Tyler's monster drawings, pads lighting in time.
 *  - Share this mess (MM-P244): one file with the mess and every sound in it that another phone would not have.
 *  - Save everything / Open a backup (MM-P255): every mess and every sound you made or brought in, in one file.
 *  - Send to Command Center (MM-ST1, BCC-47, MM-P248): the pack is written to a file and sent in parts with retries; the
 *    key is an upload-only key kept in the phone's locked storage.
 * Big files are written and read a piece at a time (ZipKit), so a kit, a song in stems or a backup never sits in memory.
 */
class Exports(private val s: AppState) {
    private val device get() = s.xDevice
    private val main get() = s.xMain
    private val worker get() = s.xWorker
    private val lib get() = s.lib

    fun slug(t: String) = t.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "mess" }
    fun sharedDir() = File(s.xCacheDir, "shared").also { it.mkdirs() }
    fun share(file: File, mime: String, title: String) = device.shareFile(file, mime, title, subject = true)
    private val messName get() = s.project.name.ifEmpty { "Untitled mess" }
    private fun loopFile(song: Boolean, cur: Int, ext: String) = slug(messName) + (if (song) "-song" else "-loop-" + Project.LETTERS[cur].lowercase()) + ext

    /** Checks shared by the loop and song exports; false when there is nothing to export (and says so). */
    private fun hasMusic(song: Boolean): Boolean {
        if (song && s.project.songLen() == 0) { s.say("The song lane is empty."); return false }
        if (!song && !s.project.pat().used()) { s.say("Loop ${Project.LETTERS[s.project.cur]} is empty."); return false }
        return true
    }

    /**
     * Pour it out. MM-P245: [wav] false shares a small M4A where the phone can make one (about a tenth of the WAV), true
     * the full-quality WAV (the For music software keys). A phone that cannot make M4A shares the WAV either way.
     */
    fun bounce(song: Boolean, loops: Int, wav: Boolean = false) {
        s.notes.trail("bounce ${if (song) "song" else "loop x$loops"}${if (wav) " wav" else ""}")
        if (!hasMusic(song)) return
        s.busy = "Bouncing…"
        val p = s.project.copy()
        worker.execute {
            try {
                for (k in p.kit) if (k.isNotEmpty()) try { lib.load(k) } catch (_: Exception) {}
                val w = Engine.bounce(p, lib, 44100, song, loops)
                val small = !wav && device.canEncodeM4a
                val f = File(sharedDir(), loopFile(song, p.cur, if (small) ".m4a" else ".wav"))
                val ok = if (small) device.encodeM4a(w, 44100, f.path) else { f.writeBytes(Wav.writeStereo16(w, 44100)); true }
                if (!ok) { val g = File(sharedDir(), loopFile(song, p.cur, ".wav")); g.writeBytes(Wav.writeStereo16(w, 44100)); main.post { s.busy = null; share(g, "audio/wav", "Share the bounce") }; return@execute }
                main.post { s.busy = null; share(f, if (small) "audio/mp4" else "audio/wav", "Share the bounce") }
            } catch (e: Exception) {
                main.post { s.busy = null; s.say("The bounce failed: ${e.message}") }
            }
        }
    }

    /** Build 7 of the overhaul: every sound as its own WAV, lined up from zero, in one zip for music software. */
    fun shareStems(song: Boolean, loops: Int) {
        s.notes.trail("stems ${if (song) "song" else "loop x$loops"}")
        if (!hasMusic(song)) return
        s.busy = "Bouncing stems…"
        val p = s.project.copy()
        worker.execute {
            try {
                for (k in p.kit) if (k.isNotEmpty()) try { lib.load(k) } catch (_: Exception) {}
                val stems = Engine.bounceStems(p, lib, 44100, song, loops)
                if (stems.isEmpty()) { main.post { s.busy = null; s.say("Nothing to bounce: every sound is muted or silent.") }; return@execute }
                val f = File(sharedDir(), loopFile(song, p.cur, "-stems.zip"))
                val used = HashSet<String>()
                val entries = stems.map { (k, w) ->
                    val pad = p.kit.indexOf(k)
                    var n = (pad + 1).toString().padStart(2, '0') + "-" + slug(lib.titleOf(k).ifEmpty { "sound" })
                    while (!used.add(n)) n += "-2"
                    "$n.wav" to Wav.writeStereo16(w, 44100)
                }
                device.writeZip(f, entries)
                main.post { s.busy = null; share(f, "application/zip", "Share the stems") }
            } catch (e: Exception) {
                main.post { s.busy = null; s.say("The stems failed: ${e.message}") }
            }
        }
    }

    /** Build 7 of the overhaul: the notes as a MIDI file, one track per sound. */
    fun shareMidi(song: Boolean) {
        s.notes.trail("midi file ${if (song) "song" else "loop"}")
        if (!hasMusic(song)) return
        try {
            val f = File(sharedDir(), loopFile(song, s.project.cur, ".mid"))
            val names = s.project.kit.filter { it.isNotEmpty() }.associateWith { lib.titleOf(it) }
            f.writeBytes(com.tideclock.messmachine.engine.MidiOut.write(s.project, song, 1, names))
            share(f, "audio/midi", "Share the MIDI file")
        } catch (e: Exception) { s.say("The MIDI file failed: ${e.message}") }
    }

    // ---------------- MM-P246: Share as a clip ----------------

    var clipProgress by mutableStateOf(-1f)
        private set
    val canClip: Boolean get() = device.canEncodeClip

    /**
     * A vertical clip (720 x 1280, 30 fps, up to 30 s) of the loop playing over [art], one of Tyler's monster drawings,
     * with a 4 x 4 pad grid under it that lights each pad as its hit plays. Drawn in common code into an ImageBitmap.
     */
    fun shareClip(art: androidx.compose.ui.graphics.ImageBitmap) {
        s.notes.trail("share clip")
        if (!hasMusic(false)) return
        if (!device.canEncodeClip) { s.say("This phone cannot make a video here. Share loop A instead."); return }
        if (clipProgress >= 0f) return
        val p = s.project.copy(); val bank = s.bank
        clipProgress = 0f; s.busy = "Making the clip…"
        worker.execute {
            try {
                for (k in p.kit) if (k.isNotEmpty()) try { lib.load(k) } catch (_: Exception) {}
                val stepSec = 15.0 / p.bpm.toDouble()
                val one = p.pat().len * stepSec
                val loops = maxOf(1, minOf(8, (30.0 / one).toInt()))
                val w = Engine.bounce(p, lib, 44100, false, loops)
                val secs = minOf(30.0, w.size / 2 / 44100.0)
                val fps = 30; val frames = (secs * fps).toInt().coerceAtLeast(fps)
                val draw = ClipDraw(art, p, bank, stepSec)
                val f = File(sharedDir(), loopFile(false, p.cur, "-clip.mp4"))
                val lr = if (w.size / 2 > (secs * 44100).toInt()) w.copyOf((secs * 44100).toInt() * 2) else w
                val ok = device.encodeClip(ClipDraw.W, ClipDraw.H, fps, frames, { i, px -> draw.frame(i / fps.toDouble(), px) }, lr, 44100, f.path) { pr -> main.post { clipProgress = pr } }
                main.post {
                    clipProgress = -1f; s.busy = null
                    if (ok) share(f, "video/mp4", "Share the clip") else s.say("The clip could not be made on this phone.")
                }
            } catch (e: Throwable) {
                main.post { clipProgress = -1f; s.busy = null; s.say("The clip failed: ${e.message}") }
            }
        }
    }

    // ---------------- MM-P244: Share this mess, with its sounds ----------------

    /** Keys of every sound the mess uses: its pads and anything its loops play. */
    private fun keysOf(p: Project): Set<String> {
        val ks = LinkedHashSet<String>()
        for (k in p.kit) if (k.isNotEmpty()) ks.add(k)
        for (pt in p.pats) { ks.addAll(pt.steps.keys); ks.addAll(pt.notes.keys) }
        return ks
    }

    /** Your own sounds among [keys] (Workbench: takes, imports, Pull apart parts, chops): what another phone lacks. */
    private fun ownSounds(keys: Collection<String>) = keys.filter { it.isNotEmpty() && s.bench.item(it) != null }

    /** One sound's line in a bundle's sounds.json, and its WAV. */
    private fun soundEntry(k: String, file: String): Pair<Map<String, Any?>, ByteArray>? {
        val smp = try { lib.load(k) } catch (_: Exception) { null } ?: return null
        val b = s.bench.item(k)
        val meta = linkedMapOf<String, Any?>("file" to file, "title" to (b?.title ?: lib.titleOf(k)), "kind" to (b?.kind ?: "imp"), "bpm" to (b?.bpm ?: 0.0), "beats" to (b?.beats ?: 0).toDouble())
        return meta to Wav.writeMono16(smp.data, smp.rate)
    }

    fun shareMess() {
        s.notes.trail("share mess")
        val p = s.project.copy()
        val name = messName
        val own = ownSounds(keysOf(p))
        if (own.isEmpty()) {
            val f = File(sharedDir(), slug(name) + ".json"); f.writeText(p.toJson()); share(f, "application/json", "Share \"$name\""); return
        }
        s.busy = "Packing the mess…"
        worker.execute {
            try {
                val f = File(sharedDir(), slug(name) + ".mess.zip"); f.delete()
                val z = ZipKit.Writer { b -> f.append(b) }
                z.add("mess.json", p.toJson().encodeToByteArray())
                val sounds = LinkedHashMap<String, Any?>()
                for ((i, k) in own.withIndex()) soundEntry(k, "sounds/$i.wav")?.let { (meta, wav) -> sounds[k] = meta; z.add("sounds/$i.wav", wav) }
                z.add("sounds.json", Json.write(sounds).encodeToByteArray())
                z.finish()
                lastFile = f.path
                main.post { s.busy = null; share(f, "application/zip", "Share \"$name\" with its sounds") }
            } catch (e: Throwable) { main.post { s.busy = null; s.say("The mess would not pack: ${e.message}") } }
        }
    }

    /** A zip on disk: its entries by name, each read on demand. */
    private class Disk(val f: File) {
        val entries = ZipKit.index(f.length()) { off, n -> f.readRange(off, n) }.associateBy { it.name }
        fun bytes(name: String): ByteArray? = entries[name]?.let { f.readRange(it.dataAt, it.size) }
    }

    /** Adds the sounds a bundle carries to Your Workbench; old key to new key. On the worker. */
    private fun adoptSounds(d: Disk, listName: String): Map<String, String> {
        val list = Json.map(Json.parse(d.bytes(listName)?.decodeToString() ?: "{}"))
        val map = LinkedHashMap<String, String>()
        for ((old, v) in list) {
            val m = Json.map(v); val wav = d.bytes(Json.str(m["file"], "")) ?: continue
            try {
                val smp = Wav.read("imp", wav)
                map[old] = s.bench.addSample(Json.str(m["kind"], "imp").ifEmpty { "imp" }, Json.str(m["title"], "Sound"), smp, Json.num(m["bpm"], 0.0), Json.num(m["beats"], 0.0).toInt())
            } catch (_: Throwable) {}
        }
        return map
    }

    /** A mess's JSON with its sound keys moved to [map]'s. */
    private fun remap(text: String, map: Map<String, String>): Project {
        val l = Project.fromJson(text.trim(), lib::has)
        for ((a, b) in map) l.project.replaceSound(a, b)
        return l.project
    }

    /** true when the picked file at [uri] is one of ours (a mess with its sounds, or a backup); it then opens on the worker. */
    fun importZipFile(uri: String): Boolean {
        val f = File(s.xCacheDir, "incoming.zip"); f.delete()
        if (!device.copyUri(uri, f.path)) return false
        return importZipPath(f.path)
    }

    /** The same for a zip already on disk. */
    fun importZipPath(path: String): Boolean {
        val d = try { Disk(File(path)) } catch (_: Throwable) { return false }
        return when {
            "backup.json" in d.entries -> { worker.execute { restore(d) }; true }
            "mess.json" in d.entries -> { worker.execute { openBundle(d) }; true }
            else -> false
        }
    }

    /** The last file Share this mess or Save everything made (for the tests). */
    var lastFile: String = ""
        private set

    private fun openBundle(d: Disk) {
        main.post { s.busy = "Opening the mess…" }
        try {
            val map = adoptSounds(d, "sounds.json")
            val p = remap(d.bytes("mess.json")!!.decodeToString(), map)
            main.post {
                s.busy = null; s.xReplaceProject(p, null); s.overlay = null
                s.say("Opened \"${p.name.ifEmpty { "Untitled mess" }}\" with ${map.size} sound${if (map.size == 1) "" else "s"} of its own, now in Your Workbench.")
            }
        } catch (e: Throwable) { main.post { s.busy = null; s.say("That mess would not open: ${e.message}") } }
    }

    // ---------------- MM-P255: Save everything / Open a backup ----------------

    fun saveEverything() {
        s.notes.trail("save everything")
        s.saveNow()
        s.busy = "Saving everything…"
        worker.execute {
            try {
                val f = File(sharedDir(), "mess-machine-backup.zip"); f.delete()
                val z = ZipKit.Writer { b -> f.append(b) }
                val messes = (s.xMessDir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".json") }
                val names = ArrayList<String>()
                for (m in messes) { z.add("messes/${m.name}", m.readBytes()); names.add(m.name) }
                // the mess on screen, saved or not, comes along too (it lands in the Lab logbook on the new phone)
                val cur = File(s.xMessDir.parentFile ?: s.xMessDir, "current.json")
                if (cur.exists()) { z.add("messes/now-${device.nowMillis().toString(36)}.json", cur.readBytes()); names.add("now") }
                val sounds = LinkedHashMap<String, Any?>()
                for ((i, b) in s.bench.items.toList().withIndex()) { val k = s.bench.keyOf(b); soundEntry(k, "sounds/$i.wav")?.let { (meta, wav) -> sounds[k] = meta; z.add("sounds/$i.wav", wav) } }
                z.add("sounds.json", Json.write(sounds).encodeToByteArray())
                z.add("backup.json", Json.write(linkedMapOf<String, Any?>("v" to 1.0, "messes" to names, "sounds" to sounds.size.toDouble(), "build" to s.buildName)).encodeToByteArray())
                z.finish()
                lastFile = f.path
                main.post { s.busy = null; share(f, "application/zip", "Save everything (${names.size} messes, ${sounds.size} sounds)") }
            } catch (e: Throwable) { main.post { s.busy = null; s.say("Save everything failed: ${e.message}") } }
        }
    }

    private fun restore(d: Disk) {
        main.post { s.busy = "Opening the backup…" }
        try {
            val map = adoptSounds(d, "sounds.json")
            var n = 0
            for (name in d.entries.keys.filter { it.startsWith("messes/") && it.endsWith(".json") }) {
                val p = try { remap(d.bytes(name)!!.decodeToString(), map) } catch (_: Throwable) { continue }
                var out = File(s.xMessDir, name.removePrefix("messes/"))
                if (out.exists()) out = File(s.xMessDir, "r" + device.nowMillis().toString(36) + n + ".json")
                out.writeText(p.toJson()); n++
            }
            main.post { s.busy = null; s.refreshFiles(); s.say("Backup opened: $n messes and ${map.size} sounds, now in your Lab logbook and Your Workbench.") }
        } catch (e: Throwable) { main.post { s.busy = null; s.say("That backup would not open: ${e.message}") } }
    }

    // ---------------- Command Center (MM-ST1, BCC-47, MM-P248) ----------------

    /** MM-P248: the key lives in the phone's locked storage (Android Keystore), out of backups; old plain copies move over once. */
    var stationKey by mutableStateOf("")
        private set
    init {
        val old = s.xPrefs.getString("stationKey", "") ?: ""
        if (old.isNotEmpty()) { device.putSecret("stationKey", old); s.xPrefs.edit().putString("stationKey", "").apply() }
        stationKey = device.getSecret("stationKey").ifEmpty { old }
    }
    val stationDirect: Boolean get() = stationKey.isNotEmpty() && device.canHttpSend
    val canSendToStation: Boolean get() = device.canHttpSend

    fun pasteStationKey() = device.clipboardText { t ->
        val k = t.trim()
        if (k.length < 20 || k.contains(' ') || k.contains('\n')) s.say("Copy the Command Center key first: Hubbub, Keys, the upload-only key made for Mess Machine.")
        else { stationKey = k; device.putSecret("stationKey", k); s.notes.trail("station key set"); s.say("Key saved. The keys above now send straight to Command Center.") }
    }
    fun forgetStationKey() { stationKey = ""; device.putSecret("stationKey", ""); s.notes.trail("station key forgotten"); s.say("Key removed. The keys share a file again.") }

    private fun jsonStr(t: String) = "\"" + t.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""
    private fun enc(t: String) = t.encodeToByteArray().joinToString("") { b -> val c = b.toInt() and 0xff; if (c in 0x30..0x39 || c in 0x41..0x5a || c in 0x61..0x7a || c == 0x2d || c == 0x2e || c == 0x5f) c.toChar().toString() else "%" + c.toString(16).uppercase().padStart(2, '0') }

    /** A dropped part is tried again (MM-P248): up to 5 tries, waiting 1, 2, 4 and 8 seconds between. On the worker. */
    private fun sendRetrying(method: String, url: String, h: Map<String, String>, body: ByteArray): Pair<Int, String>? {
        var r: Pair<Int, String>? = null
        for (t in 0 until 5) {
            r = device.httpSend(method, url, h, body)
            if (r != null && r.first in 200..299) return r
            if (r != null && r.first in 400..499 && r.first != 408 && r.first != 429) return r
            if (t < 4) device.sleepMs(1000L shl t)
        }
        return r
    }

    /** Upload [f] as one Library file; the error in words, or null when it landed. On the worker thread. */
    private fun uploadToStation(title: String, f: File): String? {
        val base = "https://universe-canon.netlify.app/api/media"
        val auth = mapOf("authorization" to "Bearer $stationKey")
        fun said(r: Pair<Int, String>?): String? = when {
            r == null -> "this phone cannot send it"
            r.first == 0 -> "no connection"
            r.first == 401 -> "the Command Center key is not valid any more (paste a new one)"
            r.first == 403 -> "the Command Center key cannot add files to its project"
            r.first !in 200..299 -> (Regex("\"error\"\\s*:\\s*\"([^\"]+)\"").find(r.second)?.groupValues?.get(1) ?: "Hubbub said ${r.first}")
            else -> null
        }
        val size = f.length()
        if (size <= 4_000_000) {
            val h = auth + mapOf("content-type" to "application/zip", "x-project" to STATION_PROJECT, "x-title" to enc(title), "x-dept" to "audio", "x-tags" to "mess-machine-pack", "x-file-name" to enc(f.name), "x-notes" to enc("Sent from Mess Machine"))
            return said(sendRetrying("POST", base, h, f.readBytes()))
        }
        val start = "{\"project\":\"$STATION_PROJECT\",\"title\":${jsonStr(title)},\"type\":\"application/zip\",\"size\":$size,\"dept\":\"audio\",\"tags\":[\"mess-machine-pack\"],\"name\":${jsonStr(f.name)},\"notes\":\"Sent from Mess Machine\"}"
        val r = sendRetrying("POST", "$base/start", auth + mapOf("content-type" to "application/json"), start.encodeToByteArray())
        said(r)?.let { return it }
        val id = Regex("\"upload\"\\s*:\\s*\"([^\"]+)\"").find(r!!.second)?.groupValues?.get(1) ?: return "Hubbub gave no upload"
        val partBytes = Regex("\"part_bytes\"\\s*:\\s*(\\d+)").find(r.second)?.groupValues?.get(1)?.toIntOrNull() ?: return "Hubbub gave no part size"
        var n = 0; var at = 0L
        while (at < size) {
            val len = minOf(partBytes.toLong(), size - at).toInt()
            said(sendRetrying("PUT", "$base/part/$id/$n", auth + mapOf("content-type" to "application/octet-stream"), f.readRange(at, len)))?.let { return it }
            at += len; n++
            val pct = (at * 100 / size).toInt(); main.post { s.busy = "Sending to Command Center… $pct%" }
        }
        return said(sendRetrying("POST", "$base/finish/$id", auth, ByteArray(0)))
    }

    fun sendPack(what: String) {
        val project = s.project
        val song = what == "song"
        if (song && project.songLen() == 0) { s.say("The song lane is empty."); return }
        if ((what == "loop" || what == "stems") && !project.pat().used()) { s.say("Loop ${Project.LETTERS[project.cur]} is empty."); return }
        val one = project.kit.getOrNull(project.sel) ?: ""
        if (what == "sound" && one.isEmpty()) { s.say("Pick a pad with a sound first."); return }
        if (what == "kit" && project.kit.none { it.isNotEmpty() }) { s.say("There is no kit yet: every pad is empty."); return }
        s.busy = "Packing…"; s.notes.trail("send pack $what"); val p = project.copy(); val name = messName; val L = Project.LETTERS[p.cur]
        worker.execute {
            try {
                for (k in p.kit) if (k.isNotEmpty()) try { lib.load(k) } catch (_: Exception) {}
                val steps = if (song) (0 until p.songLen()).sumOf { if (p.song[it] >= 0) p.pats[p.song[it]].len else 16 } else p.pat().len
                val frames = (steps * 15.0 / p.bpm.toDouble() * 44100).roundToInt(); val bars = maxOf(1, (steps / 16.0).roundToInt())
                fun role(k: String) = when (s.types.typeOf(k)) { "kick", "snare" -> "drums"; "hat", "perc" -> "perc"; "bass" -> "bass"; "pad" -> "pad"; "keys" -> "keys"; "voice" -> "vocal"; else -> "fx" }
                fun noteOf(smp: Sample) = com.tideclock.messmachine.engine.AutoPitch.noteOf(smp.data, smp.rate, 0, smp.data.size) ?: -1.0
                val items: List<MessPack.Item> = when (what) {
                    "sound" -> { val smp = lib.load(one) ?: throw IllegalStateException("that sound could not be read"); listOf(MessPack.Item(lib.titleOf(one).ifEmpty { "Sound" }, "sound", role(one), noteOf(smp), wav = Wav.writeMono16(smp.data, smp.rate))) }
                    // BCC-47: the whole kit, one item a pad, pad order; a sound on two pads goes once
                    "kit" -> p.kit.filter { it.isNotEmpty() }.distinct().mapNotNull { k -> lib.load(k)?.let { smp -> MessPack.Item(lib.titleOf(k).ifEmpty { "Sound" }, "sound", role(k), noteOf(smp), wav = Wav.writeMono16(smp.data, smp.rate)) } }
                    "loop" -> listOf(MessPack.Item("$name, loop $L", "loop", "fx", -1.0, p.bpm.toDouble(), bars, "", Wav.writeStereo16(MessPack.loopExact(Engine.bounce(p, lib, 44100, false, 1), frames), 44100)))
                    else -> Engine.bounceStems(p, lib, 44100, song, 1).map { (k, w) -> MessPack.Item(lib.titleOf(k).ifEmpty { "Sound" }, "stem", role(k), -1.0, p.bpm.toDouble(), bars, "", Wav.writeStereo16(MessPack.loopExact(w, frames), 44100)) }
                }
                if (items.isEmpty()) { main.post { s.busy = null; s.say("Nothing to send: every sound is muted or silent.") }; return@execute }
                val title = when (what) { "sound" -> items[0].name; "loop" -> "$name loop $L"; "kit" -> "$name kit"; "stems" -> "$name loop $L stems"; else -> "$name stems" }
                val f = File(sharedDir(), slug(title) + "-mess-pack.zip"); f.delete()
                // MM-P248: written to the file a sound at a time, then sent from the file in parts
                MessPack.zipTo(MessPack.Pack(title, p.bpm.toDouble(), "", items, emptyList())) { b -> f.append(b) }
                if (stationDirect) {
                    main.post { s.busy = "Sending to Command Center…" }
                    val err = uploadToStation(title, f)
                    main.post { s.busy = null; if (err == null) { s.notes.trail("sent to station ${f.length() / 1024} KB"); s.say("Sent \"$title\" to Command Center. It is in the Bucket, under From Mess Machine.") } else s.say("It did not reach Command Center: $err. Tap the key again to try once more.") }
                } else main.post { s.busy = null; share(f, "application/zip", "Send to Command Center") }
            } catch (e: Throwable) { main.post { s.busy = null; s.say("The pack failed: ${e.message}") } }
        }
    }

    companion object {
        const val STATION_PROJECT = "brotherwife-command-center"
    }
}
