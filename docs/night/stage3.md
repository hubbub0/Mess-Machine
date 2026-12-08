# Night Dec 7, stage 3: MM-P22, MM-P24, MM-P25

Branch `night/stage3`. Test: `app/src/test/java/com/tideclock/messmachine/NightStage3Test.kt` (one flow, 368 x 905 dp).

## MM-P22: Steps and Roll show every bar, and Clear says its scope

Built.

- `ui/BarStrip.kt`: `BarStrip(state)` sits right above the Steps grid and the Roll grid, one segment per bar. Each
  segment shows a tick for every step with a hit or note (any sound), the viewed bar is raised and purple (Places),
  and the playing bar has a yellow mark that moves step by step (read while drawing). Tap a segment to view it.
  Logic and drawing are apart for stage 5's inchworm: `barStripModel(state)` (segments), `playingStep(state)`,
  `barsWord(bars)` (the "bars 3 to 4" text) are logic; `BarSegment` is the drawing.
- Steps: a row with hits in other bars shows `+6 in bars 3 to 4` under its name (`steps-more-<pad>`). The Roll's
  range line adds the same count for the picked sound.
- Steps top: "Clear notes" is gone. "Clear bar N" (only with 2 bars or more) and "Clear loop A" both clear hits and
  notes together (and the per-step extras: accents, chances, locks, off-grid hits). Auto (moves) stays.
- A row's Clear: with 2 bars or more it opens two keys, "Clear bar N" and "Clear all 4 bars". One bar: clears at once.
- Every clear is one undo with the Undo toast (`edit {}` and `sayUndo`).
- AppState (stage 3 block at the end): `barCount`, `viewBar`, `pickBar`, `clearRowBar`, `clearRowAll`,
  `clearLoopBar` (named so it does not clash with the song's `clearBar`), `clearLoopHits`, `barUsed`, `hiddenHits`.

## MM-P24: piano roll header from five rows to three, with an octopus

Built.

- Row 1: swatch, pad picker (`roll-pad`), Sample (`roll-sample`). Row 2: key chip (`roll-key`, opens the key panel
  inline on the Roll, since the bottom dock that carries it is not on Seq), the octopus (`roll-octopus`), Clear
  (`roll-clear`). Row 3: the Notes / In key / Chords switch and the note length slider with note icons.
- Removed: the second pad name row (`roll-name`, its tap to preview and hold for the pad menu), the Roll's own root,
  scale and chord pickers (they live in the key panel), Fold (`roll-fold`), `roll-octdown`, `roll-octup`.
- `ui/Octopus.kt`: `Octopus(range, canUp, canDown, onMove, modifier, tag)`, drawn in pen style: pink marker head with
  marker strokes, shaky black outline, two spiral eyes, six wavy tentacles, a paper forehead label with the range
  ("C3 TO C5"), faint up and down marks at the ends of the range. Drag up or down (one octave per 22 dp), or tap the
  top half for up and the bottom half for down.
- Padiano: the header's Oct− / Oct+ pair (`piano-down-<pad>`, `piano-up-<pad>`) is now the octopus
  (`piano-octopus-<pad>`), same condition (squares or chord boxes), calling `padianoOctave` (wraps `shiftPadiano`).
  Its forehead shows the notes the Padiano reaches (`padianoSpan`). The Keyboard layout's own `pkeys-oct*` pair is
  untouched. I touched nothing else in that header row (◎ and ⚙ are stage 1's).

## MM-P25: one Notes / In key / Chords switch

Built.

- `ui/NoteModeSwitch.kt`: a pink pick-one slider. On every Padiano (a row under the header, tags
  `pmode-notes-<pad>`, `pmode-inkey-<pad>`, `pmode-chords-<pad>`) and on Roll row 3 (`roll-mode-notes`,
  `roll-mode-inkey`, `roll-mode-chords`).
- One setting: `AppState.noteMode` is read from the two prefs it rides on (`chordMode` and `inKeyOnly`, both already
  saved), so the bottom bar's Chords key and the key panel stay in step. `pickNoteMode`: Notes and In key turn chords
  off and remember the chord mode in `lastChordMode` (the same slot `toggleChords` uses), Chords brings it back and
  turns Play on (not Show).
- In key hides out-of-key Padiano keys (as In key only did) and Roll rows (as Fold did). The Roll no longer reads the
  per-mess `P.fold`; old messes with fold on simply open unfolded. The field stays in the mess format.
- Chords: holding a key now rings the chord's other notes in pink in Play mode too (squares and keyboard), as Show did,
  so single notes can be picked out.
- Removed: "In key only" from the Padiano settings (`pset-inkey`).

Stage 1's same-chords bug: I did not touch chord building (`chordFor`, `Theory`, `ChordSlots`). The switch only calls
`pickChordMode` and `switchInKey`, which already bump `version`. Nothing seen that points at the cause.

## Tags

Added: `barstrip`, `barstrip-<bar>`, `steps-more-<pad>`, `clear-bar`, `clear-loop`, `row-clear-ask`, `row-clear-bar`,
`row-clear-all`, `roll-key`, `roll-octopus`, `roll-mode-chips`, `roll-mode-notes`, `roll-mode-inkey`, `roll-mode-chords`,
`piano-octopus-<pad>`, `pmode-<pad>-chips` (so the design check counts the switch once), `pmode-notes-<pad>`, `pmode-inkey-<pad>`, `pmode-chords-<pad>`.
Removed: `clear-all-notes`, `roll-name`, `roll-fold`, `roll-octup`, `roll-octdown`, `piano-down-<pad>`, `piano-up-<pad>`,
`pset-inkey`. The Roll no longer shows `pick-root`, `pick-scale`, `pick-chord` (the key panel still does).
FAQ lines updated for all of them. BigTest updated where it used the old tags.

## PARITY lines

- Bar strip (MM-P22): one segment per bar over Steps and Roll, hit preview, viewed bar raised, playing mark, tap to view. `barstrip-<bar>` | ui/BarStrip.kt
- Hidden hits (MM-P22): "+N in bars a to b" under a Steps row's name. `steps-more-<pad>` | ui/StepsScreen.kt
- Clears with scope (MM-P22): Clear bar N and Clear loop A clear hits and notes; a row's Clear asks bar or all bars. `clear-bar`, `clear-loop`, `row-clear`, `row-clear-bar`, `row-clear-all` | ui/StepsScreen.kt
- Roll header (MM-P24): pad and Sample; key chip, octopus, Clear; note mode and note length. `roll-pad`, `roll-sample`, `roll-key`, `roll-octopus`, `roll-clear`, `notelen-*` | ui/RollScreen.kt
- Octopus (MM-P24): drag or tap halves for an octave, range on its forehead, on the Roll and the Padiano. `roll-octopus`, `piano-octopus-<pad>` | ui/Octopus.kt
- Note mode (MM-P25): Notes / In key / Chords, one setting on every Padiano and the Roll. `pmode-*-<pad>`, `roll-mode-*` | ui/NoteModeSwitch.kt

## For the integrator

- Heavily changed: `ui/RollScreen.kt` (header rewritten), `ui/StepsScreen.kt` (top clears, row Clear, hidden count),
  `Faq.kt`. `ui/PerformPanels.kt`: only the two Oct keys in the Padiano header, one new line after `GlideRow`, the
  "In key only" key in `PadianoSettings`, and three chord-ring conditions.
- The test and the tab helper use `tab-Steps`, `seq-roll`, `seq-steps`, `tab-Pads`; if stage 1 renames tab tags,
  update `NightStage3Test.tab()`.
- Not checked on screen yet beyond the test screenshots: the Roll row 3 squeezes two sliders side by side at 368 dp
  (accepted risk tonight).
