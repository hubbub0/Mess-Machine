# Night run Dec 7, stage 1

Branch `night/stage1`. Claims are tagged [Certain], [Likely] or [Guessing].

## What was built, card by card

1. **Skins cut.** `Skins.all` is Classic, Specimen, Stage. Felt and Paper and Rust are gone (and the felt pad face).
   Specimen is the default; a saved or unknown skin id comes back as Specimen (`Skins.byId`). [Certain]
2. **Button looks cut.** Settings offers Panel and Classic. A saved `dark` or `light` look comes back as Panel
   (`keptLook` in `NightStage1.kt`, used by the `look` pref and `pickLook`). The Pro drawing code is still there,
   unreachable. All three layouts stay. [Certain]
3. **Return-to-play key** (`home-play`, word "BAIL"). Far right of the bottom bar, right of Sounds, in all three
   bar styles (tab slot, panel keys, Classic). Its glyph is drawn (`homePlayGlyph`): an X whose right arms run into a
   play triangle. Purple cap (Places family). One tap runs `AppState.homeToPlay()`: closes the Edit/settings tray,
   Menu-armed layer, pad menu, loop menu, song bar menu, step sheet and strip, Moves, MIDI map, set maker, key panel,
   loop strip (and its song side), perform row, More, the throws panel, What the FAQ, and every full sheet; then
   `openPlay()`. Keeps the Padiano (`keyboards`), playback, Rec, the Play view (Pads or My Desk) and a running lesson.
   Locked: does nothing. The key is also reachable with everything open (see "Found on the way"). A full sheet covers
   the bar, so for sheets the key's reach is in code (`homeToPlay`) and Back. [Certain]
4. **MM-P18.** NOTE left the bottom bar; Play is the first key. A small drawn ladybug sits at the bottom-left corner
   of the Menu key (tag `notes`, same as before, so the quick-note flow and the tests keep working). Tap it, or swipe
   down on the Menu key, for a quick note (`ladybugTap` = the old `bugTap`). It is ringed yellow while listening or
   when a crash waits. Sending, crash send and the notes list are unchanged. `tools/phone-test.sh` never tapped NOTE;
   only its skin loop changed (classic, stage, specimen). [Certain]
5. **MM-P28.** The Padiano strip's Synth key and settings key draw the app's Synth and gear (Settings) icons, as small
   keys like Oct, Glide and XY (`StripIconKey`). Classic look keeps the glyph text. Only those two keys changed. [Certain]
6. **MM-P30.** Holding a bank number mutes or unmutes the whole bank on Steps, Roll and the Mixer too (`BankKey`), as
   on Play. A muted bank is dimmed with a red line through it. Roll had no bank row, so it got one: tap picks the
   bank's first sound for the Roll, hold mutes. [Certain]
7. **MM-P29.** After Re-pitch the Sample sheet shows one line, `AutoPitch.heardLine`: "Heard A3, sure",
   "Heard D minor, not sure", "Heard no clear note, not sure". "Not sure" is the looser key match (short loop slices)
   or nothing found; then the sound is left alone (this changes the old behaviour, which moved a sound on a loose key
   match). A ladybug on that row (`sample-note`) starts a note whose details carry `**Sample:** <name> (<key>),
   re-pitch: <line>`. [Certain]
8. **MM-P34 (chords not changing).** Reproduced. Two causes, both fixed in `AppState.keyChanged`, called from
   `setScale`, `setRoot` and `pickChordMode`:
   - The key readout (`lastChord`) kept showing the last chord played after a scale, root or chord type change, so the
     change looked like nothing happened. Now it clears and falls back to the key and scale.
   - A chord set is twelve fixed chords. Picking a set moved the scale to the set's home, but changing the scale after
     that left the set on: the Padiano's slots showed (and played) the same chords in every scale, some out of key.
     Now a set that does not fit the new scale gives way to the first built-in set written in that scale, else any set
     that fits, else Triads (which follow every scale), with a toast saying so.
   Re-pitch was checked separately and is not the cause: notes of known pitch, every semitone C2 to C6, three tones,
   two rates, up to 40 cents off, all read as themselves and land on C (882 of 882, `tools/EngineTest.java`). [Certain]
   The before-and-after proof: see "MM-P34 proof" below.
9. **MM-P4.** Help lines that said "tap Edit" now say flick a pad up (start card, Pads help, the hold hint, the Menu
   layer's message, FAQ lines for the tray, Repeat, the bottom bar, the Edit tray and the synth tile; Classic-only
   lines say Menu, which is that key's real name). I left out "or hold a pad": a hold plays the pad and opens no
   settings since build 84, so the line would be wrong. [Certain] `newLayoutTextNamesOnlyItsKeys` fails if any FAQ
   line, start card line, speed guide stop or lesson step (outside Classic-only controls) asks you to tap Edit, Pack or
   FX in the New layout. The start card's lines moved to `START_LINES`.
10. **MM-P5.** New layout: `PERFORM_SKIP` has `repeat`, so the perform row and its picker leave Repeat out. Side
    layout: the side row and its picker leave it out. Saved rows keep "repeat" in `dockItems` (it is only hidden), so
    Classic's dock still shows RPT. [Certain]
11. **MM-P2.** `Project.STARTER_BANK` and `Project.fullBank` (core): pads 9 to 16 get Trash Can Crash (open hat),
    Bottle Rim (rim), Hydraulic Sigh (shaker, the closest bundled sound: there is no shaker [Guessing it reads as one]),
    BW Bass Note (808-style bass), BW Chord Stab, two loops that follow the tempo (1-9 Driving bass whimsy 1, Nether
    Ether Eal 1, both 100 BPM) and Servo Whine (riser: its pitch climbs from G#4 to E6). New mess and first launch use
    it. `starter()` and `demo()` are unchanged on purpose: the engine tests, the lessons and BigTest's fixture build on
    their 8 pads, and many BigTest flows rely on empty pads 9 to 16. Old messes never pass through it. [Certain]
12. **Mixer fader test.** `nightStage1Flow` drags pad 1's Mixer fader down: its level drops and the engine plays it
    quieter; dragged up, it rises again. [Certain] (run 275)

## MM-P34 proof

- Run 268, commit `023c04f` (the test `chordsFollowEveryScaleAndChordType`, without the fix): failed with 981
  problems. The first 25 printed were all the readout ("triad in Major: the readout still says "C · C4 E4 G4"", in
  every scale); 135 of the 981 can be readout lines (15 chord types times 9 scales), so the other 846 are chord set
  slots shown and played out of the scale after a scale change. [Certain]
- Run 271, commit `8ee321e` (with the fix): one problem left, and it was the test's own mistake (1-4-5 is C F G in
  both C major and C minor, so it cannot change); that check was taken out. Everything else in the test passed. [Certain]
- Run 275, commit `eda6eb8`: `apk success`, every test green, the MM-P34 test included. [Certain]

## Files changed heavily

- `ui/.../AppState.kt`: one block at the end (`// ---- Night Dec 7, stage 1 ----`), plus small edits: `look` and
  `pickLook`, `skin` default, `PERFORM_SKIP`, `setScale`/`setRoot`/`pickChordMode` call `keyChanged`, `listenPitch`
  (not sure leaves alone), `noteDetails` (+ `sampleNoteLine()`), `newMess` and `loadCurrent` (fullBank), one say().
- `ui/.../ui/App.kt`: `Tabs` (NOTE out, `HomePlayKey` in), `TopMenu` (ladybug, swipe down), start card lines, and the
  main Column (everything between the top bar and the tabs now sits in one weighted, clipped Column).
- New: `ui/.../NightStage1.kt` (`keptLook`), `ui/.../ui/NightStage1Ui.kt` (glyph, `HomePlayKey`, ladybug,
  `StripIconKey`, `BankKey`, `START_LINES`), `app/src/test/.../NightStage1Test.kt`.
- Smaller: `Widgets.kt` (skins), `FilesScreen.kt` (look chips), `PadsScreen.kt` (felt face, help), `PerformPanels.kt`
  (two strip keys, slot names from `padianoChordNames`), `StepsScreen.kt`, `PerformScreen.kt`, `RollScreen.kt` (bank
  rows), `Dock.kt` (side skip), `DoctorScreen.kt` (Re-pitch line), `NotesScreen.kt`, `Faq.kt`, `FaqOverlay.kt`,
  core `AutoPitch.kt` (`sure`, `heardLine`), core `Project.kt` (starter bank), `tools/EngineTest.java`,
  `tools/phone-test.sh`, `BigTest.kt` (skins and looks tests rewritten).

## Test tags

- Added: `home-play`, `sample-note`, `repitch-heard`, `roll-bank-<0..3>`.
- Kept with a new home: `notes` (now the ladybug on Menu).
- Removed: `skin-felt`, `skin-rust`, `look-dark`, `look-light`.

## PARITY lines (for the integrator)

- Skin | Classic, Specimen (default), Stage. A removed or unknown skin is Specimen. | `skin-<id>` | ui/Widgets.kt `Skins`
- Look | Panel (default) or Classic; a saved Pro dark or light is Panel. | `look-panel`, `look-classic` | NightStage1.kt `keptLook`
- Return to Play | Far right of the bottom bar: closes every panel, sheet, tray, menu and the perform row, lands on Play; keeps Padiano, playback, Rec, Play view, lesson; nothing while locked. | `home-play` | ui/NightStage1Ui.kt `HomePlayKey`, AppState `homeToPlay`
- Bug button | Gone from the bar. A ladybug on the Menu key's bottom-left corner, and a swipe down on Menu, start a quick note. | `notes` | ui/App.kt `TopMenu`, ui/NightStage1Ui.kt `MenuLadybug`
- Padiano strip keys | Synth and settings keys draw the Synth and gear icons. | `piano-synth-<pad>`, `piano-set-<pad>` | ui/PerformPanels.kt, `StripIconKey`
- Bank mute | Hold a bank number on Play, Steps, Roll or the Mixer to mute the bank; muted is dimmed and struck through. | `bank-*`, `steps-bank-*`, `roll-bank-*`, `mixer-bank-*` | ui/NightStage1Ui.kt `BankKey`
- Re-pitch line | "Heard A3, sure" or "not sure"; not sure leaves the sound alone; the sheet's ladybug sends a note with the line. | `repitch-heard`, `sample-note` | core AutoPitch `heardLine`, ui/DoctorScreen.kt
- Chords follow the key | Changing root, scale or chord type clears the readout; a set that does not fit a new scale gives way to one that does, else Triads. | `pick-scale`, `pick-chord`, `chord-slots-<pad>` | AppState `keyChanged`
- Perform row | New and Side layouts leave Repeat out of the row and its picker (Hold, Rec, beat as before). | `perform-pick-<id>`, `dock-pick-<id>` | AppState `PERFORM_SKIP`, ui/Dock.kt
- Starter bank | A new mess fills pads 9 to 16 (open hat, rim, shaker, bass, chord stab, two tempo loops, riser). | none | core Project `STARTER_BANK`, `fullBank`

## Not done

- Nothing left out.
- Found on the way and fixed: with the loop strip, perform row and key panel all open, the tab bar was pushed off the
  bottom of the screen (so Bail could not be reached). Everything between the top bar and the tabs now shares the space
  left, clipped, and the tabs always show (`ui/App.kt`, the inner Column). [Certain on the test screen size]
- Accepted risk: the ladybug is small (20 dp) and hangs half off the Menu key's left edge so it never covers the key's
  middle (a tap there opens the menu; the key is about 38 dp wide on a phone).
