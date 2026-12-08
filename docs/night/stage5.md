# Night Dec 7, stage 5: MM-P23

Branch `night/stage5` (cut with stage 3's work in it). Test: `app/src/test/java/com/tideclock/messmachine/NightStage5Test.kt`
(one flow, 368 x 905 dp).

## MM-P23: the loop, bar and bank pickers as creatures in Tyler's pen

Built. Geometry ported from the Sequencer Rework mockup (`/* caterpillar */`, `/* inchworm */`, `/* earthworm */`).
Each creature is one `Canvas` drawing with a row of plain tap targets laid over it, one per segment or ring. The tap
targets carry the old keys' tags and the same tap and hold.

- `ui/Pen.kt` (new): the shared pen. `penWob` (the octopus's steady wobble), `shakyPath`, `ellipsePts`, `cubicPts`,
  `quadPts`, `penInk`, `penStreak` (purple Sharpie fill: half-strength color plus diagonal marker streaks), `penEye`
  (spiral pupil), `penTeeth`. `ui/Octopus.kt` now calls `penWob` and `penEye` instead of its private copies (same code,
  same look).
- `ui/Creatures.kt` (new):
  - **Caterpillar** (loop strip, replaces the eight loop keys): paper head with antennae, two spiral eyes and a toothy
    mouth on the left; one segment per loop with its letter. Fat purple streaks when the loop holds something, thin
    paper when empty. The loop you are in is raised 5 dp with a cream outline; the playing loop wiggles with the beat
    and carries a yellow dot; a loop waiting for the bar line gets a dashed yellow ring. Tap picks (`pickLoop`), hold
    opens the loop menu, as before. 54 dp tall, the same as the old loop keys.
  - **Inchworm** (Steps and Roll bar strip, and the loop strip's bar row): small head, one segment per bar (a plump dome
    on two stubby legs) with a dot per step that has a hit or note, bar number under it. The viewed bar is purple with a cream outline. While the
    loop plays, the playing bar arches up and a yellow dot moves along the arch step by step (read while drawing). Tap
    views the bar (`pickBar`). 48 dp tall (stage 3's strip was 34 dp).
  - **Earthworm** (Play page, Steps, Mixer): pink worm with four paper rings and one spiral eye. Picked bank's ring is
    purple with a cream outline, a ring whose bank holds sounds has three freckles, a muted bank is dimmed and crossed
    out in red. Tap picks the bank, hold mutes or unmutes it (`holdFor` plus `clickable`, exactly as the Play page chips
    were). 36 dp tall (the chips were 32).
- The old `LoopPad` (App.kt), `BankChip` (PadsScreen.kt) and `BarSegment` (BarStrip.kt) are gone. `barStripModel`,
  `playingStep`, `barsWord` are unchanged.
- New on Steps and in the Mixer: hold a bank ring to mute the bank (before, only the Play page had it; the Mixer's
  doc comment already promised it).
- Dropped: the small bar-count number on each loop key and the loop-letter color dot (content colors stay off
  controls). The loop strip still says "4 BARS" for the current loop.
- Each tap target's content description is the short label the old key had ("A", "1"), so the design check still
  counts each creature as one row of short buttons.

## Tags

Kept on the new drawings: `loop-0` to `loop-7`, `barstrip`, `barstrip-<bar>`, `page2`, `page-<n>`, `bank-<b>`,
`steps-bank-<b>`, `mixer-bank-<b>`.
Added (roots, not clickable): `caterpillar`, `loopstrip-bars`, `banks`, `steps-banks`, `mixer-banks`. FAQ lines added
for them and rewritten for `loop-*`, `bank-*`, `barstrip`, `barstrip-*`.
No AppState changes.

## PARITY lines

- Caterpillar (MM-P23): loops A to H as segments, fat when used, raised with a cream outline when current, wiggle and yellow dot when playing, tap picks, hold for the loop menu. `caterpillar`, `loop-*` | ui/Creatures.kt
- Inchworm (MM-P23): bars as segments with hit dots, viewed bar purple, arches over the playing bar, tap views; on Steps, Roll and the loop strip. `barstrip-*`, `page-*`, `loopstrip-bars` | ui/Creatures.kt, ui/BarStrip.kt
- Earthworm (MM-P23): banks 1 to 4 as rings, picked purple, freckles when loaded, crossed out when muted, tap picks, hold mutes; on Play, Steps and the Mixer. `banks`, `bank-*`, `steps-bank-*`, `mixer-bank-*` | ui/Creatures.kt
- Pen helpers (MM-P23): shared drawing style for the creatures and the octopus. | ui/Pen.kt

## For the integrator

- Files: new `ui/Pen.kt`, `ui/Creatures.kt`, `NightStage5Test.kt`; changed `ui/BarStrip.kt` (drawing replaced),
  `ui/App.kt` (LoopSide's loop row and bar row, LoopPad removed), `ui/PadsScreen.kt` (BankButtons, BankChip removed),
  `ui/StepsScreen.kt` (bank row only), `ui/PerformScreen.kt` (Mixer bank row only), `ui/Octopus.kt` (helpers moved),
  `Faq.kt`.
- If stage 2 (colors) changes `C.Purple` or the picked style, the creatures read `C.Purple`, `C.Yellow`, `C.Cream`,
  `C.Riot` at draw time, so they follow.
- If stage 1 or 2 restyles the Steps bank row or the Mixer bank row, take this branch's Earthworm line in that row.
