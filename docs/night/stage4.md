# Night Dec 7, stage 4

Branch `night/stage4`. Cards MM-P26, MM-P19, MM-P32, MM-P31, MM-P33. Flow test: `app/src/test/java/com/tideclock/messmachine/NightStage4Test.kt`
(368 x 905 dp, the folded Fold). Shared composables for the stage live in `ui/.../ui/NightStage4.kt`; AppState additions
are one block at the end of the class (`// ---- Night Dec 7, stage 4 ----`).

## MM-P26: Perform tab, Master and Pad

- A Master / Pad slider at the top of the Perform tab (`perform-switch`, stops `perform-master`, `perform-pad`).
  Master shows the throws (vials), the Mud filter and Automation (`master-throws`, `auto-rec`, `xy` kept). Pad shows the
  pad's name, its XY square (`perform-xy` kept) and its FX strip (`fxstrip-N`). Each side gets the page's whole height:
  the Mud filter and the XY square grow with the room.
- One slim row of the bank's 16 pads plus the scratch synth (65) along the bottom (`perform-padrow`, keys
  `perform-padrow-N`, N = pad index 0..63, 64 for the scratch synth). Tap plays without picking (engine ids 6000 + pad);
  hold (450 ms) puts that pad on the Pad side.
- The old `perform-pad` tag was the pad card; it is now the Pad stop of the slider, so `BigTest` still finds it.
- Not done: nothing.

## MM-P19: short names

- `library.json` sounds take an optional `short` field (212 entries written: every bundled sound whose title does not
  fit two lines of about 10 letters, plus Pot Lid Hat as Lid Hat). Song loops and hits use a short song name plus
  "loop 1" / "hit 2" ("Fat Glide loop 1"). Missing `short` = the title, so old library files still work.
- `Library.shortOf(key)`: the library short, else your own recordings' title without "the", "of", "a", "an" and
  "Pad N" (`Library.autoShort`), else the title. `AppState.shortOf(key)` puts the mess's own override first.
- The pad menu has "Short name: X" (`menu-short`), which opens a small dialog (`short-name`, `short-keep`,
  `short-reset`). Overrides are saved per sound key in the mess as top-level `shorts` (see the format note below).
- Short names show on the pads, the Steps names, the Roll's pad name and picker, the Synth page's pad picker and its
  Padiano header, the Mixer and the Perform tab. The sound picker and the Sample sheet keep the full title.
- `FitT` (new): up to 2 lines; if the text would be cut off or a word would break mid-word it drops one size step
  (85%). Only then does it end in "...". Texts still cut after the step are logged in `FitLog.cut`; the night test
  asserts it is empty on Play, Synth and Perform at 368 dp and saves screenshots `s4-play-368`, `s4-synth-368`,
  `s4-perform-368`.

## MM-P32: the scratch synth as pad 65

- `Project.slotOf(key)` (like `padOf` but includes slot 64). Loading keeps slot 64's `steps`, `notes` and `edits`, and
  saving writes its `notes`, `offs`, `acc`, `chance` and `locks` (before, `steps` was written but dropped on load).
- The scratch synth stays out of `project.sel` and off the pad grid (the Synth page and To pad read `sel`). Instead the
  Roll and the Perform tab can show it: `rollScratch` / `perfScratch` (plain fields, cleared by `selectPad`).
  `rollTap`, `clearNotes` and `audition` now use `rollKey()` / `rollPad()` (the picked pad unless the Roll shows the
  scratch synth).
- Perform: hold `perform-padrow-64` for its XY and FX. Mixer: a "Synth 65" fader (`mixer-64`) and mute
  (`mixer-scratch-mute`, row `mixer-scratch`). Steps: a row under every bank's rows (`steps-name-64`, `steps-64`; hold
  opens its Edit tray instead of the pad menu). Roll: "Synth 65" in the pad picker. Mute works by key as before.
- To pad still moves it onto a real pad, notes and all (checked in the test).
- Places that loop `0 until NPADS` and were left alone on purpose: `selectPad`, `scratchToPad`, `swapPads`, synth pad
  lists, granular bake, wheel "all pads", tutorials, the cloud ops (`coerceIn(-1, 63)`), My Desk modules. The engine
  already sizes its per-pad arrays by `SLOTS`, and `tFx[64]` is free (buses are 65 to 68), so no engine change.

## MM-P31: Sounds tab jars

- `JarKey` replaces the sticker boxes: every jar is 138 x 172 dp (a third bigger than 104 dp), drawn with a ridged lid,
  a neck, a tinted glass body with a shine, the jar's art inside the glass and a paper label with the name (2 lines,
  `FitT`). The picked jar glows in its own colour and gets a cream outline. Tags unchanged (`jar-<id>`).

## MM-P33: pull bars on sheets

- `PullBar` (tag `pull-<id>`): the Perform row handle's look, inset 24 dp from each screen edge. Drag up or down past
  12 dp for one size, past 160 dp to jump to full or strip; a tap steps to the next size (full wraps to strip). Sizes
  are strip (name and main control on one line), half (min of the old cap and 45% of the screen) and full (78% of the
  screen). Each sheet remembers its size in prefs (`sheet-<id>`).
- On: the FX sheet (`fx:N` tray, id `fx`, strip control `strip-fx-off`), the Edit tray (id `edit`, `strip-edit-hear`),
  the Padiano settings tray (id `padiano`, `strip-padiano-keys`) and the key panel (id `keys`, `strip-root-down`,
  `strip-root-up`). The test drags the FX sheet to strip, half and full and taps a pad above the strip.
- Not done: the Padiano settings that open inline under a FannyPack (the gear in the Padiano header) are not a sheet,
  so they have no bar; only the tray version does.

## Format changes (shared with iOS and web)

- Mess: new optional top-level `shorts` (object, sound key to name, up to 24 characters), written only when there are
  some. Slot 64's loop rows and edit now round-trip. No `v` bump, following the `csets` precedent: old readers keep
  `shorts` as an unknown key and drop slot 64 rows as they always did. `shared/MESS-FORMAT.md` updated.
- Library: optional `short` on sound entries. `shared/ASSETS.md` updated.

## New test tags

`perform-switch`, `perform-master`, `perform-padrow`, `perform-padrow-N`, `perform-padname`, `perform-master-page`,
`perform-pad-page`, `pull-fx`, `pull-edit`, `pull-padiano`, `pull-keys`, `strip-fx-off`, `strip-edit-hear`,
`strip-padiano-keys`, `strip-root-down`, `strip-root-up`, `menu-short`, `short-name`, `short-keep`, `short-reset`,
`mixer-scratch`, `mixer-scratch-mute`, `mixer-64`, `steps-name-64`, `steps-64`. All have FAQ lines. Removed: none
(`perform-pad` moved from the pad card to the slider stop).

## PARITY lines (for the integrator)

- Perform tab: Master / Pad switch, each full height, slim pad row along the bottom (tap plays, hold picks for Pad). Android: done (night stage 4).
- Short names: library `short`, per-mess `shorts`, pad menu Short name, text drops one size step before cutting. Android: done.
- Scratch synth as pad 65: Perform Pad side, FX strip, Mixer fader and mute, Steps row, Roll pad; rows save in the mess. Android: done.
- Sounds tab jars: jar-shaped keys, all one size, picked glows in its colour. Android: done.
- Pull bars: FX sheet, Edit tray, Padiano settings tray, key panel snap to strip, half or full and remember it. Android: done.
