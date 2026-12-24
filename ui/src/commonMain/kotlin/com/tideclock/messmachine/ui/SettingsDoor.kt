package com.tideclock.messmachine.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tideclock.messmachine.AppState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * MM-P210 (Dec 23, Tyler approved "one door for settings"): a hold, with the fill ring Undo and Repeat already use,
 * opens that thing's settings in the one bottom tray (its family's title, the fold tab, the close screw). Loop letters,
 * song bars, sound rows, steps' row names, pedals and Vox organs (through [tapOrHold]), dock keys and Perform Row keys
 * (through [Btn] and [PanelKey], by their tag). Never on a playing surface: pads, the XY, the Face, Padiano keys, the step
 * grid, sliders, vials and wheels keep their own touch. Undo, Repeat and the lock keep their own holds. The pitch wheel
 * and the dock filter are held while playing, so their settings are a swipe up instead ([com.tideclock.messmachine.DOCK_FLICK]).
 */
object SettingsDoor {
    /** How long a hold takes, the same 0.55 s the Undo and Repeat rings fill over. */
    const val HOLD_MS = 550L
    /**
     * Fix list E8 (Dec 23 review: a slow, firm tap on Hold or Chords opened the tray instead of switching): a key that
     * also switches or acts on a tap (dock keys, Perform Row keys, readouts, every Btn with a door) needs 0.8 s held.
     * Lifting before the ring is full is always the tap, however long the press was.
     */
    const val KEY_HOLD_MS = 800L

    /** What the tray shows while its kind is "door". */
    var panel by mutableStateOf<DoorPanel?>(null)

    /** Tags whose hold is their own (Undo's take-back, Repeat's menu, the lock). */
    val OWN_HOLD = setOf("undo", "dock-lock", "lock", "lock-key") + com.tideclock.messmachine.RepeatSwipes.TAGS

    /** Playing surfaces: a hold there plays, so it never opens settings. */
    private val SURFACE = listOf("pad-", "piano-keys-", "chord-slots-", "xyp-", "piano-xy-", "steps-", "synth-tile", "fx-", "fxstrip-", "face-", "teeth-", "vial-")

    /**
     * The hold for a key's settings, or null when it has none here: no tag, locked, a playing surface, a key with its own
     * hold, or a key inside the very tray its hold would open.
     */
    fun doorFor(state: AppState?, tag: String?): (() -> Unit)? {
        if (state == null || tag == null || state.locked || tag in OWN_HOLD || SURFACE.any { tag.startsWith(it) }) return null
        if (tag in com.tideclock.messmachine.DOCK_FLICK) return null
        val k = state.settingsKind(tag) ?: return null
        // a tap already opens these (the key readout, the loop readout, the tempo), or they play (a pad)
        if (k == "pad" || k == "loops" || k == "tempo" || tag == "keysbar-open") return null
        if (state.tray == k) return null
        return { state.openSettingsFor(tag) }
    }

    /** Closes the door's tray the way its close screw does: the owner hears it (its menu flag goes back), then it goes. */
    fun close(state: AppState) {
        val p = panel
        panel = null
        if (state.tray == "door") state.tray = null
        p?.onClose?.invoke()
    }
}

/** One key in a door tray: what used to be a line in a hold menu. */
class DoorItem(val label: String, val tag: String, val enabled: Boolean = true, val danger: Boolean = false, val group: String? = null, val icon: String? = null, val act: () -> Unit)

/** What a door tray holds: its title and family, then its keys or its own content. */
class DoorPanel(
    val key: String, val title: String, val family: Family,
    val items: List<DoorItem> = emptyList(), val content: (@Composable () -> Unit)? = null,
    val onClose: () -> Unit = {}, val tag: String? = null,
)

/** The app, for keys deep in the screens that need to know whether their tag has settings (MM-P210). */
val LocalApp = staticCompositionLocalOf<AppState?> { null }

/**
 * MM-P210: opens a titled tray with any content, the same tray every setting lands in (for the Live screens' pedal and
 * Vox knobs, MM-P213). Closing it with the screw, Back or Bail just closes it.
 */
fun AppState.openDoorTray(key: String, title: String, family: Family, onClose: () -> Unit = {}, content: @Composable () -> Unit) {
    val old = SettingsDoor.panel
    SettingsDoor.panel = DoorPanel(key, title, family, content = content, onClose = onClose)
    if (old != null && old.key != key) old.onClose()
    openTray("door")
}

/**
 * MM-P210: while this is in the composition the tray shows these keys. [onClose] runs when the tray goes (the screw, Back,
 * Bail, another tray), so the owner's own open flag (padMenu, slotMenu...) follows the tray.
 */
@Composable
fun DoorOpen(state: AppState, key: String, title: String, family: Family, items: List<DoorItem>, onClose: () -> Unit, tag: String? = null) {
    val close by rememberUpdatedState(onClose)
    val panel = DoorPanel(key, title, family, items, onClose = { close() }, tag = tag)
    LaunchedEffect(key) {
        val old = SettingsDoor.panel
        SettingsDoor.panel = panel
        if (old != null && old.key != key) old.onClose()
        state.openTray("door")
        // the tray went another way (Back, Bail, a new tray): the owner's menu closes with it
        snapshotFlow { state.tray }.collect { if (it != "door" && SettingsDoor.panel?.key == key) { SettingsDoor.panel = null; close() } }
    }
    // fresh words each time the owner redraws (a star turned on, a mute)
    SideEffect { if (SettingsDoor.panel?.key == key) SettingsDoor.panel = panel }
    DisposableEffect(key) { onDispose { if (SettingsDoor.panel?.key == key) { SettingsDoor.panel = null; if (state.tray == "door") state.tray = null } } }
}

/** The body of a door tray: its keys, grouped, each closing the tray before it acts (as the hold menus did). */
@Composable
fun DoorBody(state: AppState, p: DoorPanel) {
    p.content?.let { it(); return }
    // runs of keys under the same group word, in order
    val chunks = ArrayList<Pair<String?, List<DoorItem>>>()
    for (it in p.items) {
        val last = chunks.lastOrNull()
        if (last != null && last.first == it.group) chunks[chunks.size - 1] = last.first to (last.second + it) else chunks.add(it.group to listOf(it))
    }
    Column(Modifier.fillMaxWidth().then(if (p.tag != null) Modifier.tagged(p.tag) else Modifier), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((group, keys) in chunks) {
            if (group != null) T(group.uppercase(), size = 10.sp, color = C.Dim, spacing = .12.em, family = Stencil, lines = 1, modifier = Modifier.padding(top = 4.dp))
            Wrap(gap = 6.dp) {
                for (it in keys) Btn(it.label, { SettingsDoor.close(state); it.act() }, small = true, enabled = it.enabled,
                    tier = if (it.danger) Tier.Danger else Tier.Normal, tag = it.tag, family = if (it.danger) Family.Record else null, icon = it.icon)
            }
        }
    }
}

/**
 * MM-P210: a key's touch when its tag has settings: a tap does the key's job, a hold fills the ring and opens the
 * settings. A slide cancels both, so a page still scrolls under it. The press shows on the key like a click.
 */
fun Modifier.doorPress(src: MutableInteractionSource, enabled: Boolean, onTap: () -> Unit, onDoor: () -> Unit, holdMs: Long = SettingsDoor.KEY_HOLD_MS): Modifier = composed {
    val ring = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val tap by rememberUpdatedState(onTap)
    val door by rememberUpdatedState(onDoor)
    this.undoRing(ring)
        // Fix list E2: one node with its words, as clickable() makes (the dock keys had lost their HOLD and CHORDS names)
        .semantics(mergeDescendants = true) { onClick { if (enabled) tap(); enabled }; onLongClick("Settings") { door(); true } }
        .then(if (!enabled) Modifier else Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = PressInteraction.Press(down.position)
                scope.launch { src.emit(press) }
                val fill: Job = scope.launch { fillRing(ring, holdMs) }
                val slop = viewConfiguration.touchSlop
                var moved = false
                suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.follow(): Boolean {
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == down.id } ?: return false
                        if (!c.pressed) return true
                        if (c.isConsumed || (c.position - down.position).getDistance() > slop) { moved = true; return false }
                    }
                }
                val early = withTimeoutOrNull(holdMs) { follow() }
                when {
                    early == true && !moved -> { fill.cancel(); scope.launch { ring.snapTo(0f); src.emit(PressInteraction.Release(press)) }; tap() }
                    early == null -> {
                        // the ring is full: the settings open while the finger is still down; the lift does nothing more
                        door()
                        follow()
                        scope.launch { ring.snapTo(0f); src.emit(PressInteraction.Release(press)) }
                    }
                    else -> { fill.cancel(); scope.launch { ring.snapTo(0f); src.emit(PressInteraction.Cancel(press)) } }
                }
            }
        })
}

/** MM-P210: the family a settings tray belongs to, for its title (the family of the key that opens it). */
fun trayFamily(kind: String): Family = when (kind.substringBefore(':')) {
    "glide", "padiano", "keys", "hold", "repeat", "wheel", "mouth" -> Family.Play
    "lfo", "fx", "dockfilter", "xy" -> Family.Shape
    "tempo", "loops" -> Family.Transport
    else -> Family.Tools
}

/**
 * MM-P209 (Dec 23): a readout that is a key (Hold's COUNT, Repeat's rate, the wheel's range, the filter's target): a
 * small LCD window in its metal bezel with the word lit in the key's colour, sunk a little while pressed. A hold opens
 * the settings its tag belongs to (MM-P210). Replaces the bare words that acted as buttons.
 */
@Composable
fun LcdKey(text: String, color: androidx.compose.ui.graphics.Color, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val door = SettingsDoor.doorFor(LocalApp.current, tag)
    androidx.compose.foundation.layout.Box(
        modifier.then(if (UiLook.panel) Modifier.lcd(lit = pressed) else Modifier.sticker(C.Well, shadow = 0.dp, border = 1.5.dp, borderColor = color.copy(alpha = .6f)))
            .then(if (door != null) Modifier.doorPress(src, true, onClick, door) else Modifier.clickable(src, indication = null) { onClick() })
            .tagged(tag).padding(horizontal = 5.dp, vertical = 3.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        T(text, size = 10.sp, color = if (UiLook.panel) lerp(Hw.Amber, color, .35f) else color, family = Lcd, lines = 1)
    }
}
