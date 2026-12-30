package com.tideclock.messmachine.ui

import com.tideclock.messmachine.ui.res.*

/** The pixel icons (tools/icons, 32 x 32 art with an ink outline and a white glow). Written by tools/icons/export.py. */
object Icons {
    /** The icon for a button's words (Nov 21): "✂ Sample" finds Sample, "☆ Star" finds Star; null when there is none. */
    fun forLabel(text: String): org.jetbrains.compose.resources.DrawableResource? {
        val w = text.replace(Regex("[^A-Za-z ]"), " ").trim().replace(Regex("\\s+"), " ")
        if (w.isEmpty()) return null
        (all[w] ?: alias[w]?.let { all[it] })?.let { return it.first }
        return all.entries.firstOrNull { it.key.equals(w, ignoreCase = true) }?.value?.first
    }

    /** Icon name to drawable, and the tile color group it belongs to. */
    val all: Map<String, Pair<org.jetbrains.compose.resources.DrawableResource, String>> = mapOf(
        "Play" to (Res.drawable.ic_play to "transport"),
        "Stop" to (Res.drawable.ic_stop to "transport"),
        "Rec" to (Res.drawable.ic_rec to "record"),
        // MM-P253 (Dec 28): the Live room's mic Rec key has its own drawing, so it is not a second top-bar Rec
        "Mic" to (Res.drawable.ic_mic to "record"),
        // MM-DS3 (Dec 28): first drafts for the keys that only had words (tools/icons/icons_dec28b.py); Tyler reviews them
        "Automation" to (Res.drawable.ic_automation to "record"),
        "Backup" to (Res.drawable.ic_backup to "tool"),
        "Open backup" to (Res.drawable.ic_open_backup to "tool"),
        "Phone check" to (Res.drawable.ic_phone_check to "tool"),
        "Speaker" to (Res.drawable.ic_speaker to "tool"),
        "Pull apart" to (Res.drawable.ic_pull_apart to "shape"),
        "De-hiss" to (Res.drawable.ic_de_hiss to "shape"),
        "Retrigger" to (Res.drawable.ic_retrigger to "shape"),
        "Auto sample" to (Res.drawable.ic_auto_sample to "source"),
        "Levels" to (Res.drawable.ic_levels to "play"),
        "Route" to (Res.drawable.ic_route to "tool"),
        "Rename" to (Res.drawable.ic_rename to "tool"),
        "Swap" to (Res.drawable.ic_swap to "source"),
        "New mess" to (Res.drawable.ic_new_mess to "tool"),
        "Save mess" to (Res.drawable.ic_save_mess to "tool"),
        "MIDI file" to (Res.drawable.ic_midi_file to "tool"),
        "Stems" to (Res.drawable.ic_stems to "tool"),
        "WAV" to (Res.drawable.ic_wav to "tool"),
        "Pour" to (Res.drawable.ic_pour to "tool"),
        "Clip" to (Res.drawable.ic_clip to "tool"),
        "List" to (Res.drawable.ic_list to "tool"),
        "Skip" to (Res.drawable.ic_skip to "transport"),
        "To pad" to (Res.drawable.ic_to_pad to "place"),
        "Key" to (Res.drawable.ic_key to "tool"),
        "Send" to (Res.drawable.ic_send to "place"),
        "Packs" to (Res.drawable.ic_packs to "source"),
        "Refresh" to (Res.drawable.ic_refresh to "tool"),
        "Rough" to (Res.drawable.ic_rough to "tool"),
        "Pick" to (Res.drawable.ic_pick to "play"),
        // MM-DS11 (Dec 30): the five built-in XY presets and Pitch scale steps (tools/icons/icons_dec30.py); first drafts Tyler redraws
        "XY sweep" to (Res.drawable.ic_xy_sweep to "shape"),
        "XY dub" to (Res.drawable.ic_xy_dub to "shape"),
        "XY bend" to (Res.drawable.ic_xy_bend to "shape"),
        "XY lo-fi" to (Res.drawable.ic_xy_lo_fi to "shape"),
        "XY scrub" to (Res.drawable.ic_xy_scrub to "shape"),
        "Scale steps" to (Res.drawable.ic_scale_steps to "play"),
        "Smash" to (Res.drawable.ic_smash to "play"),
        "Undo" to (Res.drawable.ic_undo to "transport"),
        "Redo" to (Res.drawable.ic_redo to "transport"),
        "Tempo" to (Res.drawable.ic_tempo to "transport"),
        "Play tab" to (Res.drawable.ic_play_tab to "place"),
        "Synth" to (Res.drawable.ic_synth to "place"),
        "Steps" to (Res.drawable.ic_steps to "place"),
        "Roll" to (Res.drawable.ic_roll to "place"),
        "Song" to (Res.drawable.ic_song to "place"),
        "Sounds" to (Res.drawable.ic_sounds to "source"),
        "Pads" to (Res.drawable.ic_pads to "place"),
        "Keys" to (Res.drawable.ic_keys to "play"),
        "Step mode" to (Res.drawable.ic_step_mode to "place"),
        "Desk" to (Res.drawable.ic_desk to "shape"),
        "Learn" to (Res.drawable.ic_learn to "place"),
        "Messes" to (Res.drawable.ic_messes to "place"),
        "MIDI map" to (Res.drawable.ic_midi_map to "place"),
        "Notes (bug)" to (Res.drawable.ic_notes_bug to "tool"),
        "Menu" to (Res.drawable.ic_menu to "tool"),
        "Edit" to (Res.drawable.ic_edit to "tool"),
        "Pack" to (Res.drawable.ic_pack to "tool"),
        "Hold" to (Res.drawable.ic_hold to "play"),
        "Chords" to (Res.drawable.ic_chords to "play"),
        // Dec 16 (MM-P84, Tyler's go: the rest of the Dec 15 set, remade after his review)
        "Kick" to (Res.drawable.ic_kick to "source"), "Snare" to (Res.drawable.ic_snare to "source"), "Closed hat" to (Res.drawable.ic_hat_closed to "source"),
        "Open hat" to (Res.drawable.ic_open_hat to "source"), "Clap" to (Res.drawable.ic_clap to "source"), "Tom" to (Res.drawable.ic_tom to "source"),
        "Cowbell" to (Res.drawable.ic_cowbell to "source"), "Zap" to (Res.drawable.ic_zap to "source"),
        "Type kick" to (Res.drawable.ic_kick to "source"), "Type snare" to (Res.drawable.ic_snare to "source"), "Type hat" to (Res.drawable.ic_hats_cymbals to "source"),
        "Type perc" to (Res.drawable.ic_percussion to "source"), "Type bass" to (Res.drawable.ic_bass to "source"), "Type lead" to (Res.drawable.ic_leads to "source"),
        "Type pad" to (Res.drawable.ic_pads_drones to "source"), "Type voice" to (Res.drawable.ic_voices_bodies to "source"), "Type fx" to (Res.drawable.ic_fx_noise to "source"),
        "Type chop" to (Res.drawable.ic_chops_phrases to "source"), "Type keys" to (Res.drawable.ic_tones_chords to "source"), "Drum engine" to (Res.drawable.ic_drum_engine to "source"),
        "Notes mode" to (Res.drawable.ic_notes_mode to "play"), "In key mode" to (Res.drawable.ic_in_key to "play"),
        "Load preset" to (Res.drawable.ic_load to "tool"), "Save preset" to (Res.drawable.ic_save to "tool"), "Bypass" to (Res.drawable.ic_bypass to "tool"),
        "Mixer" to (Res.drawable.ic_mixer to "place"), "LFO depth" to (Res.drawable.ic_depth to "shape"), "LFO cutoff" to (Res.drawable.ic_cutoff to "shape"),
        "Straight" to (Res.drawable.ic_straight to "shape"), "Triplet" to (Res.drawable.ic_triplet to "shape"), "Dotted" to (Res.drawable.ic_dotted to "shape"),
        "On / off" to (Res.drawable.ic_on_off to "play"), "Fit beat" to (Res.drawable.ic_beat to "shape"), "Fit bar" to (Res.drawable.ic_bar to "shape"),
        "Chop gap" to (Res.drawable.ic_gap to "shape"), "By pitch" to (Res.drawable.ic_by_pitch to "shape"), "Threshold" to (Res.drawable.ic_threshold to "shape"),
        "Let go" to (Res.drawable.ic_let_go to "play"), "By type" to (Res.drawable.ic_by_type to "place"), "By jar" to (Res.drawable.ic_by_jar to "place"),
        "Pedal station" to (Res.drawable.ic_pedal_station to "place"), "Vox" to (Res.drawable.ic_vox to "place"),
        // MM-P140 (Dec 18): the Live tab, a stage mic and its on-air lamp
        "Live" to (Res.drawable.ic_live to "place"),
        // MM-P150 (Dec 19): the Face key under the pads, the Face itself small (tools/icons/icons_face.py)
        "Face" to (Res.drawable.ic_face to "place"),
        // MM-P217 (Dec 23, tools/icons/icons_dec23.py): Hear me live's headphones, the delay test's stopwatch, the XY's clamp
        "Headphones" to (Res.drawable.ic_headphones to "place"), "Stopwatch" to (Res.drawable.ic_stopwatch to "tool"),
        "XY hold" to (Res.drawable.ic_xy_hold to "shape"),
        // Dec 16 (MM-P90, the Key box)
        "Scale" to (Res.drawable.ic_scale to "place"), "Root" to (Res.drawable.ic_root to "place"), "Chord colour" to (Res.drawable.ic_chord_colour to "place"),
        "Repeat" to (Res.drawable.ic_repeat to "play"),
        "Glide" to (Res.drawable.ic_glide to "play"),
        "Lock" to (Res.drawable.ic_lock to "tool"),
        // Dec 16 (MM-P88, the sidebar)
        "Lock shut" to (Res.drawable.ic_lock_shut to "tool"),
        "Spring" to (Res.drawable.ic_spring to "shape"), "Stay" to (Res.drawable.ic_stay to "shape"),
        "One pad" to (Res.drawable.ic_one_pad to "place"), "All pads" to (Res.drawable.ic_all_pads to "place"),
        "Pitch wheel" to (Res.drawable.ic_pitch_wheel to "play"),
        "Mouth" to (Res.drawable.ic_mouth to "play"),
        "Octave up" to (Res.drawable.ic_octave_up to "play"),
        "Octave down" to (Res.drawable.ic_octave_down to "play"),
        "Key and scale" to (Res.drawable.ic_key_and_scale to "play"),
        "Record to pad" to (Res.drawable.ic_record_to_pad to "record"),
        "FX" to (Res.drawable.ic_fx to "shape"),
        "LFO" to (Res.drawable.ic_lfo to "shape"),
        "Filter" to (Res.drawable.ic_filter to "shape"),
        "Resonance" to (Res.drawable.ic_resonance to "shape"),
        "XY square" to (Res.drawable.ic_xy_square to "shape"),
        "XY sphere" to (Res.drawable.ic_xy_sphere to "shape"),
        "Reverb" to (Res.drawable.ic_reverb to "shape"),
        "Echo" to (Res.drawable.ic_echo to "shape"),
        "Dirt" to (Res.drawable.ic_dirt to "shape"),
        "Crush" to (Res.drawable.ic_crush to "shape"),
        "Chorus" to (Res.drawable.ic_chorus to "shape"),
        "Pump" to (Res.drawable.ic_pump to "shape"),
        "Tape" to (Res.drawable.ic_tape to "shape"),
        "Phaser" to (Res.drawable.ic_phaser to "shape"),
        "Freeze" to (Res.drawable.ic_freeze to "shape"),
        "Sine" to (Res.drawable.ic_sine to "shape"),
        "Triangle" to (Res.drawable.ic_triangle to "shape"),
        "Saw up" to (Res.drawable.ic_saw_up to "shape"),
        "Saw down" to (Res.drawable.ic_saw_down to "shape"),
        "Square" to (Res.drawable.ic_square to "shape"),
        "Random steps" to (Res.drawable.ic_random_steps to "shape"),
        "Sample" to (Res.drawable.ic_sample to "source"),
        "Settings" to (Res.drawable.ic_settings to "tool"),
        // MM-P75 (Dec 13): the Menu sheet's Settings (the Menu key keeps the only gear) and Account
        "Screwdriver" to (Res.drawable.ic_screwdriver to "tool"),
        "Account" to (Res.drawable.ic_account to "tool"),
        // Dec 16: the icons Tyler's approved Dec 15 proposals use (MM-P89 pin, P91 dice, P93 Shape, P94 the clears, now trash cans after his icon review)
        "Pin" to (Res.drawable.ic_pin to "shape"),
        "Clear loop" to (Res.drawable.ic_clear_loop to "record"),
        "Clear auto" to (Res.drawable.ic_clear_auto to "record"),
        "Clear bar" to (Res.drawable.ic_clear_bar to "record"),
        "Clear song" to (Res.drawable.ic_clear_song to "record"),
        "Dice" to (Res.drawable.ic_dice to "tool"),
        "Shape volume" to (Res.drawable.ic_volume to "shape"),
        "Shape pitch" to (Res.drawable.ic_pitch to "shape"),
        "Shape fine" to (Res.drawable.ic_fine to "shape"),
        "Shape pan" to (Res.drawable.ic_pan to "shape"),
        "Shape tone" to (Res.drawable.ic_tone to "shape"),
        "Shape attack" to (Res.drawable.ic_attack to "shape"),
        "Shape release" to (Res.drawable.ic_release to "shape"),
        "Choke" to (Res.drawable.ic_choke to "shape"),
        "Copy" to (Res.drawable.ic_copy to "tool"),
        "Paste" to (Res.drawable.ic_paste to "tool"),
        "Clear" to (Res.drawable.ic_clear to "record"),
        "Share" to (Res.drawable.ic_share to "tool"),
        "Star" to (Res.drawable.ic_star to "tool"),
        "Move" to (Res.drawable.ic_move to "tool"),
        "Mute" to (Res.drawable.ic_mute to "tool"),
        "Solo" to (Res.drawable.ic_solo to "tool"),
        "Import" to (Res.drawable.ic_import to "tool"),
        "Update" to (Res.drawable.ic_update to "tool"),
        "What the FAQ" to (Res.drawable.ic_what_the_faq to "tool"),
        "Close" to (Res.drawable.ic_close to "tool"),
        "Drop" to (Res.drawable.ic_drop to "tool"),
        "Bake" to (Res.drawable.ic_bake to "source"),
        "Bottle it" to (Res.drawable.ic_bottle_it to "source"),
        // Dec 9 (Tyler's review): Clone to (two sheep), Play loop (a snake on its tail), Play song (a centipede), GO (a stoplight)
        "Clone to" to (Res.drawable.ic_clone_to to "tool"),
        "Play loop" to (Res.drawable.ic_play_loop to "transport"),
        "Play song" to (Res.drawable.ic_play_song to "transport"),
        "Go" to (Res.drawable.ic_go to "transport"),
        "Random" to (Res.drawable.ic_random to "tool"),
        "Auto" to (Res.drawable.ic_auto to "record"),
        // Nov 22 (Tyler: "if they're not in, put them in"): the synth, the waves and filter shapes, the loop strip,
        // the throws, the edit tray's tabs
        "Analog" to (Res.drawable.ic_analog to "source"),
        "FM" to (Res.drawable.ic_fm to "source"),
        "Wavetable" to (Res.drawable.ic_wavetable to "source"),
        "Granular" to (Res.drawable.ic_granular to "source"),
        "Drums" to (Res.drawable.ic_drums to "source"),
        "Pluck" to (Res.drawable.ic_pluck to "source"),
        "Poly" to (Res.drawable.ic_poly to "play"),
        "Mono" to (Res.drawable.ic_mono to "play"),
        "Acid" to (Res.drawable.ic_acid to "source"),
        "Simple" to (Res.drawable.ic_simple to "place"),
        "Full" to (Res.drawable.ic_full to "place"),
        "Wobble" to (Res.drawable.ic_wobble to "shape"),
        "Low pass" to (Res.drawable.ic_low_pass to "shape"),
        "High pass" to (Res.drawable.ic_high_pass to "shape"),
        "Band pass" to (Res.drawable.ic_band_pass to "shape"),
        "Wait bar" to (Res.drawable.ic_wait_bar to "transport"),
        "Now" to (Res.drawable.ic_now to "transport"),
        "Count in" to (Res.drawable.ic_count_in to "transport"),
        // MM-P159: the reverb house with a red cross: the room taken out
        "Dry room" to (Res.drawable.ic_dry_room to "shape"),
        "Click" to (Res.drawable.ic_click to "transport"),
        "Bar plus" to (Res.drawable.ic_bar_plus to "transport"),
        "Bar minus" to (Res.drawable.ic_bar_minus to "transport"),
        "Double" to (Res.drawable.ic_double to "transport"),
        "Stutter" to (Res.drawable.ic_stutter to "shape"),
        "Tape stop" to (Res.drawable.ic_tape_stop to "shape"),
        "Gate" to (Res.drawable.ic_gate to "shape"),
        "Ring mod" to (Res.drawable.ic_ring_mod to "shape"),
        "Flanger" to (Res.drawable.ic_flanger to "shape"), "Auto-pan" to (Res.drawable.ic_auto_pan to "shape"),
        "Formant" to (Res.drawable.ic_formant to "shape"), "Harmony" to (Res.drawable.ic_harmony to "shape"),
        "Punch" to (Res.drawable.ic_punch to "shape"), "Radio" to (Res.drawable.ic_radio to "shape"),
        "Reverse" to (Res.drawable.ic_reverse to "shape"),
        // Nov 24 (Tyler's video): the loops as block letters and Rest as a bed, for the song painter
        "Loop A" to (Res.drawable.ic_loop_a to "content"), "Loop B" to (Res.drawable.ic_loop_b to "content"), "Loop C" to (Res.drawable.ic_loop_c to "content"),
        "Loop D" to (Res.drawable.ic_loop_d to "content"), "Loop E" to (Res.drawable.ic_loop_e to "content"), "Loop F" to (Res.drawable.ic_loop_f to "content"),
        "Loop G" to (Res.drawable.ic_loop_g to "content"), "Loop H" to (Res.drawable.ic_loop_h to "content"), "Rest" to (Res.drawable.ic_rest to "content"),
        // Nov 29 (Tyler's review: the Sample sheet "feels undone ... please build a pack"): its own icons, on review
        "Pizza 2" to (Res.drawable.ic_pizza_2 to "source"), "Pizza 4" to (Res.drawable.ic_pizza_4 to "source"),
        "Pizza 8" to (Res.drawable.ic_pizza_8 to "source"), "Pizza 16" to (Res.drawable.ic_pizza_16 to "source"),
        "Cleaver" to (Res.drawable.ic_cleaver to "source"), "Sausage" to (Res.drawable.ic_sausage to "source"),
        "Finger" to (Res.drawable.ic_finger to "source"), "Chop to pads" to (Res.drawable.ic_chop_to_pads to "source"),
        "Join" to (Res.drawable.ic_join to "source"), "Tuning fork" to (Res.drawable.ic_tuning_fork to "source"),
        "Taffy" to (Res.drawable.ic_taffy to "source"), "Snake" to (Res.drawable.ic_snake to "source"),
        "Rat tail" to (Res.drawable.ic_rat_tail to "source"), "Match" to (Res.drawable.ic_match to "source"),
        "Ghost" to (Res.drawable.ic_ghost to "source"), "Coffin" to (Res.drawable.ic_coffin to "source"),
        "Steamroller" to (Res.drawable.ic_steamroller to "shape"), "Cork" to (Res.drawable.ic_cork to "source"),
        "Fang" to (Res.drawable.ic_fang to "shape"), "Balloon" to (Res.drawable.ic_balloon to "shape"),
        "Side eye" to (Res.drawable.ic_side_eye to "shape"), "Ear" to (Res.drawable.ic_ear to "tool"),
        "Magnifier" to (Res.drawable.ic_magnifier to "tool"), "Magnet" to (Res.drawable.ic_magnet to "tool"),
        "Toss" to (Res.drawable.ic_toss to "record"), "Skull" to (Res.drawable.ic_skull to "record"), "Clay" to (Res.drawable.ic_clay to "source"),
        // Nov 29: note values for the Roll's note length
        "Note 16th" to (Res.drawable.ic_note_16th to "play"), "Note 8th" to (Res.drawable.ic_note_8th to "play"),
        "Note quarter" to (Res.drawable.ic_note_quarter to "play"), "Note half" to (Res.drawable.ic_note_half to "play"),
        "Note whole" to (Res.drawable.ic_note_whole to "play"),
        "Sound" to (Res.drawable.ic_sound to "tool"),
        "More" to (Res.drawable.ic_more to "tool"),
    )
    /** Short names the app shows for things whose icon has a longer name (the vials, waves, throws, tabs). */
    val alias: Map<String, String> = mapOf(
        "Verb" to "Reverb", "Chor" to "Chorus", "Phase" to "Phaser", "Cut" to "Filter", "Res" to "Resonance",
        "Tri" to "Triangle", "Saw ↑" to "Saw up", "Saw ↓" to "Saw down", "Lo" to "Low pass", "Hi" to "High pass", "Band" to "Band pass",
        "Random" to "Random steps", "Echo throw" to "Echo", "Dirty" to "Dirt", "Oct down" to "Octave down", "Mod" to "LFO",
        "Wavetable" to "Wavetable", "Granular" to "Granular", "Drums" to "Drums",
    )
    /**
     * MM-DS3 (Dec 28): the drawing for a key that names none itself, by its tag (digits read as #, a trailing * takes
     * any ending). One icon, one meaning (MM-P217): a tag only borrows a drawing that already means the same thing.
     * Values and numbers (1/8, 75%, Small, a preset's name) are not here on purpose: they stay words.
     */
    val byTag: Map<String, String> = mapOf(
        "audio-check" to "Stopwatch", "rectrim-test" to "Stopwatch",
        "auto-rec" to "Automation", "fx-auto-#" to "Auto",
        "backup-save" to "Backup", "backup-open" to "Open backup",
        "check-phone-run" to "Phone check", "check-save" to "Notes (bug)", "check-speaker" to "Speaker",
        "chop-clear" to "Clear", "menu-clear" to "Clear", "midimap-clear" to "Clear", "menu-clearloop" to "Clear loop",
        "console-edit" to "Edit", "perform-edit" to "Edit",
        "doc-clean" to "De-hiss", "doc-pull" to "Pull apart", "pull-go" to "Pull apart", "doc-rack" to "FX",
        "face-pick-reset" to "Skull", "lfo-retrig-#" to "Retrigger", "lfo-more-#" to "More",
        "menu-autosample" to "Auto sample", "menu-hear" to "Ear", "pull-hit-hear-#" to "Ear", "menu-keep" to "Bottle it", "pull-keep" to "Bottle it",
        "menu-levels" to "Levels", "menu-move" to "Move", "menu-piano" to "Keys", "menu-record" to "Record to pad", "menu-route" to "Route",
        "menu-share" to "Share", "menu-short" to "Rename", "menu-swap" to "Swap",
        "mess-new" to "New mess", "mess-open" to "Import", "mess-save" to "Save mess", "mess-share" to "Share",
        "xy-save" to "Save preset", 
        "midi-loop" to "MIDI file", "midi-song" to "MIDI file", "stems-loop" to "Stems", "stems-song" to "Stems", "wav-loop" to "WAV", "wav-song" to "WAV",
        "pour-once" to "Pour", "pour-x#" to "Pour", "pour-song" to "Pour", "share-song" to "Pour", "pour-clip" to "Clip",
        "midimap-list" to "List", "midimap-skip" to "Skip", "mode-fav" to "Star", "mouth-toggle" to "Mouth",
        "synth-new-empty" to "To pad", "synth-new-here" to "To pad",
        "notekey-open" to "Key", "station-key-paste" to "Key", "station-paste" to "Paste",
        "station-kit" to "Send", "station-loop" to "Send", "station-song" to "Send", "station-sound" to "Send", "station-stems" to "Send",
        "open-packs" to "Packs", "packs-refresh" to "Refresh", "update-check" to "Update",
        "rough" to "Rough", "throws-pick" to "Pick", "throws-smash" to "Smash", "xy-spring" to "Spring", "xy-steps" to "Scale steps",
    )
    private val tagDigits = Regex("[0-9]+")
    fun forTag(tag: String?): org.jetbrains.compose.resources.DrawableResource? {
        if (tag == null) return null
        return named(byTag[tag] ?: byTag[tag.replace(tagDigits, "#")])
    }
    /** The icon for a name, through the short names. */
    fun named(name: String?): org.jetbrains.compose.resources.DrawableResource? = if (name == null) null else all[alias[name] ?: name]?.first
    /** The tile colour group of an icon by name or by a button's words; null when there is no icon. */
    fun groupOf(name: String?): String? {
        if (name == null) return null
        all[alias[name] ?: name]?.let { return it.second }
        val w = name.replace(Regex("[^A-Za-z ]"), " ").trim().replace(Regex("\\s+"), " ")
        if (w.isEmpty()) return null
        return all.entries.firstOrNull { it.key.equals(w, ignoreCase = true) }?.value?.second
    }
    fun res(name: String): org.jetbrains.compose.resources.DrawableResource? = all[name]?.first
}

/**
 * MM-P15 (Dec 5, reaffirmed Dec 7): one meaning per colour. Every control belongs to one of seven families and wears
 * its hue, in the skin's own shade of it. The amber lamp under a key says on or off; picked is brighter with a cream
 * outline. Content (pad faces, loop letters, chord slime) keeps its own colours and is never a family.
 *
 * This is the one place the families live: [Icons.all] gives every icon its family key, [familyOfTag] names the keys
 * that have no icon, and [Btn], [PanelKey] and [PickSlider] read [familyOf] so most keys pick up their colour by
 * themselves. A call site states a family by hand only when neither its icon nor its tag says it.
 */
enum class Family(val key: String, val word: String) {
    Transport("transport", "Transport"), Record("record", "Record"), Play("play", "Play"), Source("source", "Source"),
    Shape("shape", "Shape"), Places("place", "Places"), Tools("tool", "Tools");

    /** The skin's shade of this family (Tools is bone: the skin's cream, or its card on a light skin, where cream is the ink). */
    val color: androidx.compose.ui.graphics.Color get() = when (this) {
        Transport -> C.Yellow; Record -> C.Riot; Play -> C.Pink; Source -> C.Lime; Shape -> C.Teal; Places -> C.Purple
        Tools -> if (C.skin.light) C.Card else C.Cream
    }

    companion object {
        fun byKey(key: String?): Family? = if (key == null) null else Family.entries.firstOrNull { it.key == key }
    }
}

/** The family of an icon by name or by a key's words (through the short names); null when there is none. */
fun familyOf(name: String?): Family? = Family.byKey(Icons.groupOf(name))

/**
 * The keys whose family their icon does not say (no icon, or an icon shared with another family). Read by [Btn] and
 * [PanelKey] before the icon, so a tag listed here wins.
 */
fun familyOfTag(tag: String?): Family? {
    val t = tag ?: return null
    return when {
        t.startsWith("tab-") || t.startsWith("bank-") || t.startsWith("seq-") || t == "midi-key" || t == "song-open" -> Family.Places
        t == "rec" || t == "auto-rec" || t.startsWith("clear") || t.contains("-clear") || t.startsWith("row-clear") || t.contains("delete") ||
            t.contains("replace") || t == "moves-erase" || t == "record-pad" -> Family.Record
        t == "loop-open" || t == "loop-click" || t == "loop-countin" || t == "play" || t == "stop" || t == "undo" || t == "redo" || t == "bpm" -> Family.Transport
        t == "keysbar-open" || t == "roll-key" || t.startsWith("pmode-") || t.startsWith("roll-mode-") || t.startsWith("piano-octopus") ||
            t == "roll-octopus" || t in PLAY_TAGS -> Family.Play
        t.startsWith("synthkind-") || t.startsWith("scratchkind-") || t.contains("sample") || t == "repitch-key" || t == "bottle" -> Family.Source
        t == "mixer-key" || t.startsWith("fx") || t.startsWith("lfo") || t.startsWith("xy") || t.contains("-xy") || t.startsWith("knob-") || t.startsWith("obj-") -> Family.Shape
        // MM-P209 (Dec 23): sharing, accounts, notes and updates are Tools; lessons are Places; the start key is Transport
        t.startsWith("invite-") || t.startsWith("link-") || t.startsWith("share-") || t.startsWith("report-") || t.startsWith("acct-") ||
            t.startsWith("del-") || t.startsWith("notes-") || t.startsWith("notekey-") || t.startsWith("cloud-") || t.startsWith("update-") ||
            t.startsWith("mess-save") || t.startsWith("vault") -> Family.Tools
        t == "faq-lesson" || t.startsWith("learn-") -> Family.Places
        t == "start-go" || t == "cplay" -> Family.Transport
        t == "open-padmenu" || t == "pack-toggle" || t == "dock-more" || t == "mute-key" || t == "drop-key" || t.startsWith("settings") ||
            t.contains("-set-") || t.endsWith("-gear") || t.contains("solo") || t == "perform-edit" || t == "faq" || t == "note" -> Family.Tools
        else -> null
    }
}
private val PLAY_TAGS = setOf("hold-toggle", "chords-toggle", "repeat-toggle", "dock-repeat", "dock-mouth", "mouth-toggle")

/** Tile colors by icon group (the Pro looks use these too): the family's shade in this skin. */
fun tileColor(group: String): androidx.compose.ui.graphics.Color = Family.byKey(group)?.color ?: Hw.Bake

/**
 * MM-P209 (Dec 23): a key's family from the verb or noun its words start with, for the keys no tag or icon names (the
 * dark bakelite ones). Hear, Swap and Keep are Source (MM-P15's audit), Record is Record, Share, Send and Save are Tools,
 * Open and New are Places, and so on. Null when nothing matches.
 */
fun familyOfWords(text: String): Family? {
    val w = text.replace(Regex("[^A-Za-z0-9 ]"), " ").trim().lowercase().replace(Regex("\\s+"), " ")
    if (w.isEmpty()) return null
    fun starts(vararg ws: String) = ws.any { w == it || w.startsWith("$it ") }
    return when {
        starts("record", "rec", "stop recording", "auto sample", "automation", "arm") -> Family.Record
        starts("clear", "toss", "delete", "reset", "remove", "drop", "sure", "really", "leave", "restore", "let go") -> Family.Record
        starts("hear", "listen", "swap", "swap sound", "keep in", "sample", "chop", "join", "fit", "re pitch", "again", "bottle", "bake", "import", "get", "pick a sound", "sound", "sounds", "pack", "star", "starred", "unstar", "workbench") -> Family.Source
        starts("play", "tap", "click", "count", "tempo", "go", "make a mess", "speed guide", "lesson", "faster", "slower") -> Family.Transport
        starts("open", "new", "new mess", "loop", "song", "rough it in", "stems", "mess", "show", "back", "pad", "bank", "steps", "roll", "synth", "desk") -> Family.Places
        starts("hold", "chords", "padiano", "keys", "keyboard", "squares", "teeth", "levels", "16 levels", "notes", "scale", "root", "octave", "sing", "singing", "mouth", "wub", "glide", "legato", "always", "poly", "mono", "quiet", "normal", "loud") -> Family.Play
        starts("filter", "verb", "reverb", "echo", "shape", "lfo", "xy", "stamp", "two way", "four way", "ring", "square", "pitch", "fx", "springs back", "stays put", "spring back", "stay put") -> Family.Shape
        starts("share", "send", "save", "save as", "keep", "keep my", "copy", "paste", "move", "route", "update", "later", "sign", "join", "invite", "check", "account", "key", "unmute", "mute", "solo", "unsolo", "short name", "name", "all", "done", "ok", "close") -> Family.Tools
        else -> null
    }
}
