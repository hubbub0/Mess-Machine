package com.tideclock.messmachine.ui

import com.tideclock.messmachine.platform.jround

import com.tideclock.messmachine.ui.res.*

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import com.tideclock.messmachine.engine.Library
import com.tideclock.messmachine.engine.Project

fun jarArt(cab: String): org.jetbrains.compose.resources.DrawableResource = when (cab) {
    "thumps" -> Res.drawable.jar_thumps
    "bodily" -> Res.drawable.jar_bodily
    "machines" -> Res.drawable.jar_machines
    "tones" -> Res.drawable.jar_tones
    "goo" -> Res.drawable.jar_goo
    "bw" -> Res.drawable.jar_bw
    "qbldy", "loops" -> Res.drawable.jar_qbldy
    "mine" -> Res.drawable.jar_mine
    else -> Res.drawable.jar_heap
}

/** The jars. pickFor = a pad number when choosing a sound for that pad, null when just browsing. */
@Composable
fun SoundsScreen(state: AppState, pickFor: Int?) {
    val P = state.project
    val cab = state.soundsCab
    var q by remember { mutableStateOf("") }
    val target = pickFor ?: P.sel
    @Suppress("UNUSED_VARIABLE") val bv = state.bench.items.size
    val importer = rememberPicker(true) { uris -> state.importSounds(uris) }
    val micPerm = rememberAsk(Perm.MIC) { ok ->
        if (ok) state.toggleMic() else state.say("The mic needs permission. You can allow it in the phone's settings for Mess Machine.")
    }
    val mode = state.soundsMode
    // MM-P78 (Dec 13): in Hunt, the Sounds tab lists only the sounds you own (your cards)
    val list: List<Library.Sound> = (when {
        // a key counts too, so "d minor" finds every loop that fits a mess in D minor
        q.isNotBlank() -> state.lib.sounds.filter { it.title.contains(q.trim(), ignoreCase = true) || it.group.contains(q.trim(), ignoreCase = true) || (state.soundKeys.known(it.key) ?: "").contains(q.trim(), ignoreCase = true) }
        mode == "fav" -> state.lib.sounds.filter { it.key in state.favs }
        mode == "type" -> state.lib.sounds.filter { s ->
            (state.soundsType.isEmpty() || s.type == state.soundsType) && state.soundsTags.all { it in s.tags }
        }.sortedBy { s -> Library.TYPES.indexOfFirst { it[0] == s.type }.let { if (it < 0) 99 else it } }
        else -> state.lib.inCab(cab)
    }).let { all -> if (state.huntMode) all.filter { state.huntOwns(it.key) } else all }
    Column(Modifier.fillMaxSize()) {
        if (state.huntMode) Note("aRPGio: your ${state.career.owned.size} cards. Hunt or win sounds for more.", color = C.Purple, modifier = Modifier.padding(start = 14.dp, top = 8.dp).tagged("hunt-sounds"))
        // each view at its own width; on a narrow phone Packs drops to a second line (equal shares cut every word short there)
        Wrap(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), gap = 6.dp) {
            Btn("By type", { state.soundsMode = "type"; q = "" }, on = mode == "type", small = true, tag = "mode-type")
            Btn("By jar", { state.soundsMode = "jar"; q = "" }, on = mode == "jar", small = true, tag = "mode-jar")
            Btn("★ Starred", { state.soundsMode = "fav"; q = "" }, on = mode == "fav", small = true, onColor = C.Pink, tag = "mode-fav")
            Btn("Packs", { state.overlay = com.tideclock.messmachine.Overlay.Packs; if (state.packOffers == null) state.refreshPacks() }, small = true, onColor = C.Teal, tag = "open-packs")
        }
        when (mode) {
            "type" -> {
                Row(Modifier.fadeScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 8.dp).tagged("type-chips"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Btn("All", { state.soundsType = "" }, on = state.soundsType.isEmpty(), small = true, tag = "type-all")
                    for (t in Library.TYPES) {
                        val n = state.lib.sounds.count { it.type == t[0] }
                        Btn("${t[1]} $n", { state.soundsType = t[0] }, on = state.soundsType == t[0], small = true, onColor = C.Teal, icon = "Type ${t[0]}", tag = "type-${t[0]}")
                    }
                }
                Row(Modifier.fadeScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 10.dp).tagged("mood-chips"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("FEEL", size = 11.sp, color = C.Dim, spacing = .1.em)
                    for (qq in Library.QUALITIES) {
                        val on = qq[0] in state.soundsTags
                        Btn(qq[1], { state.soundsTags = if (on) state.soundsTags - qq[0] else state.soundsTags + qq[0] }, on = on, small = true, onColor = C.Pink, tag = "feel-${qq[0]}")
                    }
                }
            }
            "jar" -> Row(Modifier.fadeScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp).tagged("jar-chips"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (c in state.lib.cabs) {
                    // MM-P31 (Dec 7): jars shaped like jars, all one size
                    JarKey(c.id, c.name, Color(c.color), c.id == cab && q.isBlank(), jarArt(c.id)) { state.soundsCab = c.id; q = "" }
                }
            }
            else -> Note("No stars yet.", color = C.Yellow, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Note("Search every jar") },
            textStyle = TextStyle(color = C.Cream, fontFamily = Archivo, fontSize = 15.sp),
            shape = RectangleShape,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Pink, unfocusedBorderColor = C.Cream, cursorColor = C.Pink),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).tagged("search"),
        )
        if (mode == "jar" && cab == "mine" && q.isBlank()) {
            Wrap(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                Btn("Import sounds", { importer(arrayOf("audio/*")) }, small = true, tag = "import", family = Family.Source)
                Btn(if (state.micOn) "■ Stop recording" else "● Sample the mic", {
                    if (state.micOn) state.toggleMic()
                    else if (micPerm.granted) state.toggleMic()
                    else micPerm.ask()
                }, small = true, on = state.micOn, onColor = C.Riot, tag = "mic", family = Family.Source)
            }
        }
        if (list.isEmpty()) Note(
            when { q.isNotBlank() -> "Nothing in the jars matches that."; mode == "fav" -> "Nothing starred yet. Tap ☆ on any sound."; mode == "type" -> "Nothing with that type and feel. Turn a feel off."; cab == "mine" -> "Nothing here yet. Import a sound, sample the mic or resample a loop."; else -> "Empty jar." },
            color = C.Yellow, modifier = Modifier.padding(horizontal = 14.dp),
        )
        val ls = rememberLazyListState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().padding(end = 14.dp).tagged("sound-list"), state = ls) {
            var lastGroup = ""
            val rows = ArrayList<Pair<String?, Library.Sound>>()
            for (s in list) {
                val g = when {
                    q.isNotBlank() || mode == "fav" -> state.lib.cab(s.cab).name
                    mode == "type" -> Library.TYPES.firstOrNull { it[0] == s.type }?.get(1) ?: "Other"
                    else -> s.group
                }
                rows.add((if (g != lastGroup && g.isNotEmpty()) g else null) to s)
                lastGroup = g
            }
            items(rows, key = { it.second.key }) { (head, s) ->
                Column(Modifier.padding(horizontal = 12.dp)) {
                    if (head != null) T(head.uppercase() + (if (s.album.isNotEmpty() && q.isBlank() && mode == "jar") " · ${s.album}" else ""), size = 12.sp, color = C.Yellow, spacing = .1.em, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                    SoundRow(state, s, target, pickFor != null)
                }
            }
        }
        LazyScrollBar(ls, list.size, Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
fun SoundRow(state: AppState, s: Library.Sound, target: Int, picking: Boolean) {
    val P = state.project
    val onPad = P.padOf(s.key)
    val col = padColor(Color(state.lib.cab(s.cab).color))
    var menu by remember(s.key) { mutableStateOf(false) }
    Column {
        HoldMenu(menu, s.title, { menu = false }, listOfNotNull(
            Triple("Hear it", "rowmenu-hear") { state.preview(s.key) },
            Triple(if (s.key in state.favs) "Unstar" else "Star", "rowmenu-star") { state.toggleFav(s.key) },
            Triple("Put it on pad ${target + 1}", "rowmenu-put") { state.putOnPad(target, s.key); if (picking) state.overlay = null },
            if (onPad >= 0) Triple("Sample", "rowmenu-doctor") { state.overlay = com.tideclock.messmachine.Overlay.Doctor(s.key) } else null,
            if (s.cab == "mine") Triple("Share it", "rowmenu-share") { state.shareSoundWav(s.key) } else null,
            // accounts: a sound of your own can be offered to the Vault (only on a build with a server, signed in)
            if (s.cab == "mine" && state.store?.state == com.tideclock.messmachine.cloud.CloudStore.IN) Triple("Give it to the Vault", "vault-give") { state.vaultOpen(s.key) } else null,
        ), Family.Source)
        Row(
            Modifier
                .fillMaxWidth()
                .tapOrHold(s.key, { state.preview(s.key) }, { if (!state.locked) menu = true })
                .tagged("row-${s.key}")
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(width = 10.dp, height = 34.dp).background(col))
            // MM-P139: the type icon; on your own sounds a tap picks the type, when the guess is wrong
            TypeBadge(state, s.key, 26.dp, Modifier.padding(start = 8.dp), fixable = true)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                T(s.title, size = 15.sp, lines = 1)
                // MM-P97: the fingerprint, so the list is not only words
                Fingerprint(state, s.key, Modifier.padding(top = 2.dp, bottom = 2.dp).width(120.dp))
                val info = listOfNotNull(
                    if (onPad >= 0) "on pad ${onPad + 1}" else null,
                    // a loop says its tempo and length; a mic take the tempo it was recorded at; and the key when it is sure
                    if (s.bpm > 0) "${s.beats} beats at ${jround(s.bpm)} bpm"
                    else (if (s.cab == "mine") state.bench.item(s.key)?.bpm ?: 0.0 else 0.0).takeIf { it > 0 }?.let { "made at ${jround(it)} bpm" },
                    // MM-P235: the key (or a one-shot's note), measured once where the sound had none
                    state.soundKeys.label(s.key).takeIf { it.isNotEmpty() },
                    state.lib.cab(s.cab).name.takeIf { it.isNotEmpty() },
                    if (s.cab == "mine") state.vaultLine(s.key) else null,
                    s.tags.joinToString(" ").takeIf { it.isNotEmpty() },
                ).joinToString(" · ")
                if (info.isNotEmpty()) Note(info, color = if (onPad >= 0) C.Teal else C.Dim, size = 11.sp)
            }
            // MM-P229 (Dec 23): a 44 dp touch box round the star
            Box(Modifier.size(44.dp).clickable { state.toggleFav(s.key) }, contentAlignment = Alignment.Center) {
                T(if (s.key in state.favs) "★" else "☆", size = 22.sp, color = C.Yellow)
            }
            if (s.cab == "mine") {
                Btn("Share", { state.shareSoundWav(s.key) }, small = true, modifier = Modifier.padding(end = 8.dp), tag = "share-${s.key}")
                // MM-P209: the one delete rule (a Workbench sound cannot come back: two taps, "Sure?")
                DangerKey("Toss", { state.removeFromBench(s.key) }, modifier = Modifier.padding(end = 8.dp), tag = "bench-toss-${s.key}")
            }
            if (onPad == target) Note("here", color = C.Yellow)
            else Btn("Pad ${target + 1}", {
                state.putOnPad(target, s.key)
                if (picking) state.overlay = null
            }, small = true, color = C.Pink, tag = "put-${s.key}", family = Family.Source)
        }
        Dashed()
    }
}
