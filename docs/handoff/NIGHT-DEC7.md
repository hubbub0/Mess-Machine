# Night run, Dec 7: brief for every stage agent

Tyler approved everything below on Dec 7 ("apply all, run all of it tonight"). His plan doc:
https://claude.ai/artifact/P4FppYS67FENuYZRgsTVEe. Read the repo's CLAUDE.md and DESIGN.md (Decisions near the end)
before you start. Never use em dashes in anything Tyler reads (precheck fails on them in app strings and docs).

## How the night runs

- Six stages. Wave 1 (parallel): stages 1, 3, 4, 6. Wave 2 (parallel, after wave 1 is merged): stages 2 and 5.
- Each stage works on its own branch `night/stageN`, cut from `main`. Never push to `main`. The integrator (the main
  chat) merges the branches into `main` in order 1, 3, 4, 6, then 2 and 5, and writes guide.json, PARITY.md and
  DESIGN.md itself. **Do not edit app/src/main/assets/guide.json, shared/PARITY.md or DESIGN.md.** Instead, write
  `docs/night/stageN.md`: what you built per card, what you could not do and why, new test tags, and one PARITY line
  per feature.
- A push to `night/**` runs the APK build and the big test (Robolectric) on GitHub Actions. It skips the phone test,
  the iOS engine build and accounts, and never publishes. Your report lands on the branch `ci-log-night-stageN`:
  `https://raw.githubusercontent.com/hubbub0/Mess-Machine/ci-log-night-stageN/run.txt` (also `errors.txt`,
  `failed-tests.txt`, `gradle-tail.txt`). Screens go to the release `test-screens-night-stageN`:
  `https://github.com/hubbub0/Mess-Machine/releases/download/test-screens-night-stageN/test-screens.zip` (curl works).
  A run takes about 15 to 20 minutes. Poll run.txt for your commit's short sha (add `?$RANDOM` to dodge caching);
  the line reads `run N <sha> apk success|failure`. The GitHub API is blocked in this session; git push works.
- The UI code (`ui/`, `app/`) cannot compile here. Read carefully, keep Kotlin simple, and let CI find the rest.
  Before every push run `bash tools/precheck.sh` (braces, stale test tags, em dashes, format strings).
  If you touch `core/` (the engine), also run `tools/kt-check.sh all` and `tools/kt-check.sh js`. The Kotlin
  compiler is unpacked at `/tmp/claude-0/-home-claude/b2ac25c9-5f43-53fc-b7d9-e580307d395c/scratchpad/kc/kotlinc`
  (see the script header for how it finds it). Keep `core/` common Kotlin: no `java.*`.
- Done for your stage = a green CI run (`apk success`) on your branch with your stage's work in it, plus
  `docs/night/stageN.md`. If a card can't be finished, leave it out cleanly (no half-built screens), say so in the
  notes, and still get the rest green.
- Commit messages end with:
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and
  `Claude-Session: https://claude.ai/code/session_01YMEv49NQxtWxYAaZXeZcWw`

## Testing (Tyler agreed to lighter testing tonight)

- Keep the existing big test passing. Fix tests your change breaks; don't delete coverage unless the feature itself
  was removed on purpose.
- Add one short flow per stage in its own file, `app/src/test/java/com/tideclock/messmachine/NightStageNTest.kt`
  (copy BigTest's setup and helpers you need). One test function covering the stage's cards is enough. A real
  before-and-after test only where a card asks for one (MM-P34).
- Every new tagged control needs a line in `ui/.../Faq.kt` (a test checks the FAQ covers every tag).
- Check only the Specimen skin at the folded Fold's size (368 x 905 dp). A cut-off word or overlapping label is an
  accepted risk tonight; crashes and dead controls are not.

## Shared rules so the stages merge cleanly

- AppState.kt (5,500 lines) is shared by every stage. Add new state and functions in **one new block at the end of
  the class**, headed `// ---- Night Dec 7, stage N ----`, rather than scattering edits. Change existing functions
  only where you must.
- Don't add members to the `Platform` interface or new `expect` functions (iOS implements Platform in Swift in another
  repo). If you truly must, give the member a default body.
- Don't rename existing test tags that other stages or tests use unless your card removes that control.
- Colors in new UI, until stage 2 lands the full system: use the family the thing belongs to (MM-P15):
  Transport `C.Yellow`, Record `C.Riot`, Play `C.Pink`, Source `C.Lime`, Shape `C.Teal`, Places `C.Purple`,
  Tools `C.Cream`. Picked = brighter plus a cream outline. Content colors (pad faces, loop letters, chord slime) never
  go on control keys.
- Tyler's art style for drawn things (creatures, objects): shaky black pen lines on a cream paper "sticker", spiral
  pupils, packed rows of teeth, drips, stipple, Sharpie-style color only where it shows a value. Reference pages, as
  HTML you can read: Synth Objects
  `/tmp/claude-0/-home-claude/b2ac25c9-5f43-53fc-b7d9-e580307d395c/scratchpad/mm-synth/index.html`, Sequencer Rework
  `/tmp/claude-0/-home-claude/b2ac25c9-5f43-53fc-b7d9-e580307d395c/scratchpad/mm-seq/index.html`, Color System
  `/tmp/claude-0/-home-claude/b2ac25c9-5f43-53fc-b7d9-e580307d395c/scratchpad/mm-color/index.html`.
- Playful names stay (Padiano, FannyPack). No plain "Done" buttons. Hardware-panel look.

## Decisions that apply to every stage

- Skins kept: Classic, Specimen, Stage. Default Specimen. Felt and Paper, and Rust, are removed (stage 1).
- Button styles kept: Panel and Classic (stage 1 removes the other two). All three layouts stay.
- The bottom bar after stage 1: Play first, then Synth, Seq, Perform, Sounds, then the return-to-play key at the far
  right. NOTE is no longer in the bar.
- Old messes keep their loop lengths.
