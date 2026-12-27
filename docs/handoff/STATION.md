# Brotherwife station and Mess Machine: what is built, what is not

Written Dec 27 2026 for the Mess Machine chat. The station is Tyler's Brotherwife Command Center, a private claude.ai
artifact that turns his loops into songs and makes single sounds. The two apps share one effects engine and one pack
format. Tyler approved everything under "Built" on Dec 27 (his cards BCC-24, 25, 34, 35).

Tags: [Certain] read or tested. [Likely] strong evidence, not tried on a phone. [Guessing] untested.

## Built, on main

- **Effects engine** `core/.../engine/Rack.kt`, compiled to JavaScript for the station. 47 effects on the menu.
  Four older ones (Echo throw, Crush throw, Dirty, Glue) were folded into Delay, Crush, Drive and Squash,
  which have a Kind switch. The old ids still load and still sound identical, but they are off the menu (`Unit.old`). [Certain, engine test]
- **Pitch shifter** `Bake.kt`: 4096 window, 8 times overlap, phase locked. A chord moved up an octave measured
  4.8 dB of error, the same as Signalsmith Stretch, against 13.4 for the old one. Nobody has listened to it yet.
- **Eleven rooms** `assets/rooms/*.flac` (452 KB): pool, closet, bathroom, van, garage, shed, stairwell, gym, tank,
  drain, church. The unit is Space (`n.space`), with Length, Start, Mix and Room. The names and order are `ROOMS` in
  Rack.kt. Never reorder them: a chain stores the position.
- **Packs in** (`MessPack.kt`): a zip with `pack.json` and WAVs. Loops, stems and one-shots land on pads. A pack with
  `"set"` on its items becomes ONE instrument (`Keyed.kt`, 25 notes in one WAV with an `mmky` chunk) and opens with
  Padiano. [Certain, BigTest.packsToAndFromTheStation]
- **Station links**: `messmachine://pack/<media id>`, a shared text with the link in it, or Files, "Paste a station
  link". Only `https://universe-canon.netlify.app/media/med-...` is ever fetched (`AndroidDevice.readUri`). [Likely:
  tested in the app test, never on Tyler's phone]
- **Packs out**: sounds, loops and stems leave as the same pack from the Files screen.

## Not built. Each needs Tyler's yes first

1. **Send to the station without a file.** The phone makes a pack file and he picks it up in the station. Uploading to
   the Hubbub Library from the phone would need a key on the phone. A small job.
2. **Split a recording into parts on the phone.** Tested on his own loops with a 4 part model: drums came out very
   well (0.94 to 0.97 of the real part on three of four loops), bass well when the loop has a real bass (0.73 to 0.84),
   but synth, guitar and keys come out lumped together (0.47 to 0.76). A 6 part model and a second pass were not
   reliably better. Worth it only as "take the drums out" or "take the bass out". The models are about 156 MB, so they
   would have to be an optional download. Speed on a phone is not measured. [Guessing] that it is under a minute.
3. **iOS and the web app**: links and the one-pad instrument. The engine and pack reader are common code. The link
   handler, the paste box and the file picker are Android only.
4. **The blind pitch test** lives only in the station (Racket, Effects, near the bottom). If Tyler prefers the
   old shifter, change `Bake.kt` here and the station picks it up at its next engine build.

## If you change these

- `Rack.kt`, `Bake.kt`, `MessPack.kt` and `Keyed.kt` are shared. Knob order, stops and unit ids are saved in Tyler's
  chains, so add at the end and never reorder. `EngineTest` checks that saved chains keep their knob count.
- After a change to Rack or Bake, tell the station's chat (Hubbub project `brotherwife-command-center`) so it rebuilds
  its copy. It is a compiled copy, not a live link.
