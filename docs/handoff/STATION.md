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

## Built Dec 27 (Tyler's yes on MM-ST1, MM-ST2, MM-ST3)

1. **Send to the station without a file (MM-ST1).** Files, STATION KEY, Paste station key. With a key, the four SEND TO
   THE STATION keys upload the pack zip straight into the Hubbub Library of project `brotherwife-command-center`
   (dept audio, tag `mess-machine-pack`, notes "Sent from Mess Machine"; POST /api/media up to 4 MB, else start, parts,
   finish). Without a key, or if the upload fails, they share the file as before. Android only (`Device.httpSend`).
   **The station reads them (BCC-47, Dec 27):** its Bucket lists Library files of that project tagged
   `mess-machine-pack` under From Mess Machine, with Play and Bring it in. Files, The whole kit sends every different
   pad sound as type `sound` with no `set`, so it lands as single sounds. The pack file still works as a backup.
   **The key:** Hubbub has no "add media only" key. The closest is a worker key limited to that one project (Keys,
   role worker, projects brotherwife-command-center); it can be revoked in Hubbub if the phone is lost.
2. **Take the drums out / Take the bass out (MM-ST2).** Sample sheet, Shape, under De-hiss and Effects. Each makes two
   new pads: the part and the sound minus the part. The network is Demucs htdemucs exported to ONNX by
   `tools/split/export.py` (drums and bass only), made and hosted by `.github/workflows/split-model.yml` on the
   `split-model` release (about 175 MB, downloaded once, SHA-256 checked). The spectrogram steps are common Kotlin
   (`core/.../engine/Split.kt`, matched PyTorch to 1e-6 on Dec 27). onnxruntime is in the sideload builds only
   (`app/src/split`); the Play build has a stand-in (`app/src/play/.../SplitHost.kt`) so its download does not grow.
   Each split says how many seconds it took (the card's timing check). Workspace x86, 2 cores: 4.7 s per 7.8 s window.
3. **Web (MM-ST3).** Paste a station link, `?pack=<media id>` in the web address, and Open a mess or a pack all open a
   pack as one instrument. The page fetches the link itself (`mm.fetchKeep` in index.html, `WebDevice.fetchLink`), and
   Hubbub lets `https://hubbub0.github.io` and `https://hubbub-play.netlify.app` read a media file by its link
   (hubbub0/Hubbub `netlify/functions/media.mts`, Dec 27).

## For the iOS chat (MM-ST3 handoff)

The engine, the pack reader (`MessPack.kt`, `Keyed.kt`) and the Files screen are shared, so the keys already show on
iPhone. Three iPhone pieces are missing:

- **Links:** register the `messmachine` URL scheme and pass `messmachine://pack/<media id>` (and a shared text holding
  one) to `AppState.stationLink(text)`, as Android's MainActivity does.
- **Fetching:** `IosPlatform`'s Device should read `https://universe-canon.netlify.app/media/med-...` (only that) in
  `readUri`, or answer asynchronously by overriding `fetchLink(uri, done)` (new in Device.kt, Dec 27) with URLSession.
  Nothing else may be fetched.
- **Paste and pick:** `clipboardText` from UIPasteboard, and the document picker passing a .zip to `importUri`.
- Not for iPhone yet: Send to the station straight in (`httpSend`) and the part splitter (`Platform.splitter()`); both
  default to off, so nothing breaks. PARITY.md's Station packs row has the iOS cell.

## Still not built

1. **The blind pitch test** lives only in the station (Racket, Effects, near the bottom). If Tyler prefers the
   old shifter, change `Bake.kt` here and the station picks it up at its next engine build.
2. **One separation tool**: built Dec 28 as Pull apart (MM-P237), see shared/PARITY.md. It replaced the two keys
   above. The model now returns all 4 parts (`htdemucs_core4.onnx`; the app downloads it once more and deletes the
   Dec 27 file).

## If you change these

- `Rack.kt`, `Bake.kt`, `MessPack.kt` and `Keyed.kt` are shared. Knob order, stops and unit ids are saved in Tyler's
  chains, so add at the end and never reorder. `EngineTest` checks that saved chains keep their knob count.
- After a change to Rack or Bake, tell the station's chat (Hubbub project `brotherwife-command-center`) so it rebuilds
  its copy. It is a compiled copy, not a live link.
