# The web build: the shared app in a browser

Nov 26 2026. The web version of the Mess Machine runs the same AppState and screens as Android and the iPhone
(Compose Multiplatform on WebAssembly), the way iOS does through `MainViewController`. This replaces the hand-ported
web app on the `web-engine` branch, which can no longer follow the app (its engine was the Java one, now gone).

- Build: `./gradlew -Pmm.web :ui:wasmJsBrowserDistribution` (the `wasmJs` targets in `core/` and `ui/` exist only
  with `-Pmm.web`, so the Android and iOS builds never need them). CI: `.github/workflows/web-cmp.yml` on the
  `web-cmp` branch pushes the page, its log and status to the `web-cmp-dist` branch.
- The browser's side: `ui/src/wasmJsMain`. `platform/Web.kt` holds every call into the page; the page's own helpers
  (files, assets, Back, the picker, the mic, the AudioWorklet) are in `resources/index.html` as `window.mm`.
- Files live in the page and last in IndexedDB; settings in localStorage. The sound: a timer renders the engine about
  60 ms ahead and an AudioWorklet plays the blocks.
- First version placeholders: the Workbench (import, mic), notes, packs, speech, the updater, the mouth mic and the
  speaker test. MIDI is not wired yet.

## First screen first (MM-P3, Dec 8 2026)

Tyler's ruling: load the app and the sound pack the starter mess uses, then show the screen; the other packs load in
the background, and a sound not loaded yet plays as soon as it arrives. Android is unchanged.

- `tools/web-pack.py` puts library.json, the guide and the 16 sounds of the first-launch mess (DEFAULT_KIT and
  STARTER_BANK, read from Project.kt) in pack 0, about 1.2 MB; index.json says `"first": 1`. Its fetch shim also starts
  both app WebAssembly files downloading at once instead of one after the other.
- `index.html` waits for the saved files, the fonts and pack 0 only. The other packs start once the app has drawn its
  first screen (`mm.drawn`, from Main.kt; 8 s after start at the latest), two at a time, and each one calls
  `AppState.soundsArrived`, which loads any pad sound still missing. `mm.allSounds` turns true when all are in.
- Measured (headless Chromium, 412 x 915, 10 Mbps, 4x slower CPU, gzip like Netlify, the run 52 build re-packed):
  the first painted screen went from 21.6 s (22.6 MB before it) to 9.0 to 9.2 s (7.4 MB before it).

## Sound off the screen thread (Nov 29 2026)

Why: a page has one thread for the screen and, until now, the sound. Compose redrew nonstop (about 100% busy idle in a
phone-sized test browser), so the lead the sound needs ratcheted to 180 ms and still had gaps. Plan:
https://claude.ai/artifact/EZHdvdRxv6NYEW3xY2X9Z1

- The engine plays in a worker: `webengine/` builds core/ on its own (`:webengine:compileProductionExecutableKotlinWasmJs`,
  about 0.6 MB of wasm). The page starts it from a blob as a classic worker (a module worker or a file fails in Hubbub's
  locked frame) and hands it a port to the AudioWorklet, so blocks go worker to worklet with the page out of the way.
  The worklet tells the worker where the speaker is every 4 quanta. The worker's lead is 20 ms (Steady buffer 40),
  growing 10 ms on a gap up to 80 and giving 5 back every 3 clean seconds.
- The page's engine only relays: `Engine.relay` sends every command and snapshot as text (core `Wire.kt`): sounds go
  once each by number, in parts of 64k samples, baked pitches as they finish; a snapshot is the mess's save text plus
  seq, the transport toggles and Drop's keep list. The worker's readings (playhead, count-in, loop swap, hit counts,
  recorded hits) come back through `Engine.mirrorIn` and `pushRec`, so the screens read the engine as before.
  EngineTest `relayTest`: a relayed engine sounds bit for bit like one played directly.
- `?thread=0`, a browser with no workers, or a worker that has not said hello in 5 s plays on the page as before;
  that path's lead now gives back 10 ms every 3 clean seconds, tops out at 120 and ignores gaps from a hidden tab or a
  stall longer than any lead could cover.
- The app's tick runs on a 25 ms timer on the web (`UiFlags.tickMs`), so an idle screen stops redrawing.
- Measured in a copy of Hubbub's frame (headless Chromium, 412 x 915, no GPU): idle thread 0 ms busy a second (was
  about 1,000); playing, lead 20 ms and 0 gaps, also with the CPU slowed 4x (the old way: 120 ms and 710 gaps in 8 s).
  Tap to the engine's command: 1 to 4 ms.
- Also this round: Tap along in the Audio check (no mic), Paste link through the browser's clipboard, links opening the
  play page (`?m=`, `?join=`, read on load), mouth control on the live mic, lock-screen Stop while playing hidden.

## Status (Nov 26 2026, night)

- Tyler's phone, claude.ai artifact (CI run 4): loads, pads sound, taps feel 100 to 150 ms late (the lead was 80 ms).
- Hubbub: https://universe-canon.netlify.app/play/mess-machine/latest/ (the zip from web-cmp-dist, Library card
  `Mess_Machine_01_Web_Build_v1`). Hubbub plays games in a sandboxed frame with an opaque origin: no IndexedDB (saved
  files under 96 KB go in localStorage, which Hubbub keeps per player, 1.5 MB in all; mic takes and imports last only
  until the page closes there), no mic, no Web MIDI. Files there are served through a function, so the engine files
  go in parts of at most 1.5 MB (`tools/web-pack.py`).
- claude.ai artifact: no mic for the page (Claude's `dictation` capability gives quick notes words instead), saves
  only through the `downloads` capability and only some types (WAV, MIDI, .mess go out in a zip).
- Built: the Workbench (imports decoded by the browser into WAVs; mic takes with Android's auto sample and trim),
  notes to GitHub (key or the new-issue page), Web MIDI, speech for quick notes, fallback fonts for the symbols and
  emoji (`mm_symbols.ttf` from DejaVu Sans, `mm_emoji.ttf` from Noto Emoji, both subset), the sound lead (Tight
  30 ms up to 180, Steady 60 up to 300; `?lead=` sets the start for tests).
- Where the page may not use the mic (Hubbub's frame, claude.ai), recording opens the phone's own recorder (a file
  input with `capture`) and the take comes back like an import; a blocked mic counts as allowed so quick notes reach
  dictation. The recorder only opens inside the tap; past that a notice asks for one more tap.
- Not built: the updater (a page is always the newest), the mouth mic, packs (the release has none), accounts and
  sharing (no cloud API on web yet), the speaker test.
- Headless Chromium on a cloud box (software drawing) settles at a 165 to 180 ms lead while playing; a phone with a
  GPU should settle far lower. The lag figure under the tempo shows it.

## Status (Nov 26 2026, the spike)

- CI run 4 builds the page: two WebAssembly files (8 MB and 5 MB), mm.js (0.5 MB), the app's fonts and art (2 MB)
  and its sounds (18 MB). Locally in Chromium it opens on the app's own start guide in about 1.3 s after the
  sounds load, and every lesson and screen is the app's. With the sound 80 ms ahead, 0 gaps in a 3 s check.
- claude.ai artifact: https://claude.ai/artifact/JKpgnmjpwvkkH2xAFT3DAq (private). An artifact takes neither
  .flac nor .wasm, so `tools/web-pack.py` turns both into base64 JSON and adds a fetch shim. Not yet opened on a
  phone.
- Next: the Workbench (import, mic), saving files out through the artifact's downloads capability, MIDI, notes,
  then putting it in the site's machine room in place of the hand-ported web app.
