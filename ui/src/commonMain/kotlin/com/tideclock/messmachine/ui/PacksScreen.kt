package com.tideclock.messmachine.ui

import com.tideclock.messmachine.ui.res.jar_heap
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.size
import com.tideclock.messmachine.platform.fmt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState

/**
 * Packs (SE-17): sound packs sent from the Vault. Each installs as its own jar in Sounds; Remove takes it off
 * the phone (pads that used it go quiet until it is installed again).
 */
@Composable
fun PacksScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.version
    ScrollPane(hPad = 14.dp, vPad = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Check for packs", { state.refreshPacks() }, small = true, tag = "packs-refresh")
            if (state.packNote.isNotEmpty()) Note(state.packNote, modifier = Modifier.weight(1f))
        }
        val offers = state.packOffers.orEmpty()
        val installed = state.packs.installed
        // MM-DS7 (Dec 28): with no packs the sheet was one key on an empty screen; the heap jar keeps it company
        if (offers.isEmpty() && installed.isEmpty()) Column(Modifier.fillMaxWidth().padding(top = 28.dp).tagged("packs-empty"), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.foundation.Image(org.jetbrains.compose.resources.painterResource(com.tideclock.messmachine.ui.res.Res.drawable.jar_heap), null,
                Modifier.size(150.dp).alpha(.9f), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
            T("NO PACKS YET", size = 15.sp, color = if (UiLook.panel) Hw.Engrave else C.Cream, family = Stencil, weight = androidx.compose.ui.text.font.FontWeight.Normal, spacing = .06.em, modifier = Modifier.padding(top = 10.dp))
            Note("Packs of sounds from the Vault land here, each as its own jar.", modifier = Modifier.padding(top = 4.dp))
        }
        for (o in offers) {
            val have = installed[o.id]
            Card(Modifier.fillMaxWidth().padding(bottom = 10.dp).tagged("pack-${o.id}")) {
                Column {
                    SectionPlate(o.name.uppercase())
                    if (o.blurb.isNotEmpty()) T(o.blurb, size = 13.sp, color = C.Cream, modifier = Modifier.padding(top = 2.dp))
                    Note("${o.clips} sounds · ${fmt(o.bytes / 1e6, 1)} MB" + (if (have != null) " · installed" + (if (have < o.version) ", a newer version is here" else "") else ""), modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)) // format-ok: number only
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val busy = state.packBusy == o.id
                        if (have == null || have < o.version) Btn(if (busy) "Installing…" else if (have == null) "Install" else "Update", { state.installPack(o) }, on = true, small = true, enabled = state.packBusy.isEmpty(), tag = "pack-install-${o.id}")
                        if (have != null) Btn("Remove", { state.removePack(o.id) }, small = true, tier = Tier.Quiet, tag = "pack-remove-${o.id}")
                    }
                }
            }
        }
        // packs on the phone that the release no longer lists
        for ((id, _) in installed.filter { (id, _) -> offers.none { it.id == id } }) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(state.lib.cab("pack:$id").name, size = 13.sp, modifier = Modifier.weight(1f))
                Btn("Remove", { state.removePack(id) }, small = true, tier = Tier.Quiet, tag = "pack-remove-$id")
            }
        }
        T(" ", size = 30.sp)
    }
}
