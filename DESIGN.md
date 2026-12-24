# Mess Machine for Android: design doc

## Now

Rewritten at the end of every session and at each step of a long job (BT-2). Read this first.

- **Accounts, Slices B to F on Android (2026-11-24, branch `accounts`, not on main):** two people in one mess
  (invite link, join, members, remove with "and block", leave, people you blocked; a `SyncSession` runs the open shared
  mess, with other people's edits coming in at the top of the next loop while playing), live feel (the Realtime
  websocket over OkHttp behind the 2 s poll, who-is-here chips in the Messes sheet's "This mess" card, "Mia is shaping
  this too" in the Edit tray), share links and History on the Share sheet, report, delete account, the reviewer
  sign-in, and "Give it to the Vault" on a Workbench sound. Files: ui/ShareScreens.kt, Realtime.kt, the Slice B to F
  sections at the end of AppState.kt. Core changed in two small places for it: `CloudStore.byOps` and `soundsChanged`
  (contract s4.4 rule 8), `SyncSession.nudge`, `socketJoined`, `memberCount`. Tests: app/src/test/.../TogetherTest.kt
  (two people on FakeCloudAll, the test-side server of Slices C to F) and RealtimeTest.kt (the socket's protocol against
  a scripted socket). Left out on purpose: taking a Vault submission back (`vault_withdraw` is not in `CloudApi`, and
  the rulings cut `vault-mine`), sealing the token with the Keystore (still plain private prefs, as Slice A left it).
  Never tested against a real server: the live socket and every call here have only met the fakes.

- **Accounts, Slice A on Android (2026-11-24, branch `accounts`, not on main):** sign in with an email code, terms,
  the name asked once, the Account page (no usage bar, cut), and on the Messes sheet the account row, a cloud mark per
  mess, the lamp on the open one, Keep off the cloud, online messes not on this phone, Get N sounds now. Files:
  SupabaseApi.kt, CloudPlat.kt, CloudHost.kt, ui/CloudScreens.kt, the accounts section at the end of AppState.kt.
  With no server in the build (`mm.cloudUrl`, `mm.cloudKey` empty, the default) none of it exists. Tests:
  app/src/test/.../CloudTest.kt (two phones on FakeCloud). A failed accounts run puts its log on the `accounts-log`
  release.

- **In progress (2026-11-21): the overhaul**, Tyler's go on Nov 21 for all builds with rollback built in. Plan and
  review: https://claude.ai/artifact/PjAnmWrBStAqX9wNEc6ZHf ; skin mockups: https://claude.ai/artifact/WBbiA2MqRCDftPaEuayoVV .
  Rollback: build 104's code is commit f704a4c (also release build-104); every green build from 105 on keeps its own
  build-N release. A rollback rebuilds old code with a new build number (Android will not install a lower one).
  Build 1 (trust fixes): saved FX faders (PadOpts.fx), undo per take, Bottle it makes a pad (Pour it out shares),
  cleared lanes let go, crash-safe saving (.new then rename, .bak kept), start card for new installs, Wave names.
  Build 2 (shared layer): each pad control is hand (mod/release), else lane, else home (PadOpts.fx, adopted from every
  snapshot); the LFO adds on top. One pad filter (PadOpts.ftype; the LFO's own filter is gone and old messes move
  over in PadOpts.fromMap; "ftype" in a mess marks the new format). Swaps and clears carry lanes and pad options.
  Every mess is copied once to files/kept-before-106 before the new format saves.
  Build 3 (doors): Menu is Edit (pencil icon ic_edit), Repeat on the bottom bar (FX moved to the perform row's Throws),
  the side dock became the perform row (PerformRow in Dock.kt, swipes up above the bottom bar; PERFORM_SKIP leaves
  out Hold and Rec). Settings, Layout: new / side / classic (classic = build 104's Menu, FX and side dock). Pads
  mark an LFO (yellow), a lane in this loop (teal) and a resting FX fader (red). Not yet: the one Edit tray.
  Build 4 (velocity): Pattern.acc per sound per step (0 ghost, 1 normal, 2 accent; "acc" in the mess, g . a);
  Engine.STEP_GAIN .42/.85/1; engine.down(..., vel) with velGain .3 + .85 v; RecEvent.vel records ghost (<=.55) or
  accent (>=.95). Tap a lit step: normal, accent, ghost, off. 16 Levels (levelsPad, ids 4000+). MIDI velocity in.
  Build 5 (skins): ui.Skins (classic, specimen, stage); C's colours are getters over C.skin (state), so every screen
  follows. Skin also sets grit strength, sticker shadow (null keeps each sticker's own) and pad face (jar, glass, band).
  Pref "skin". Look (classic, dark, light) is the button skin and stays separate. 
  Build 6 (chance): Pattern.chance per sound per step (0 to 100 percent, 101 1:2, 102 2:2, 103 1:4, 104 4:4; "chance" in
  the mess). Engine.loops counts loop wraps since Play; dice is seeded (11). Hold a step for the step sheet (chance,
  time round, strength). One-step locks that snap back are not built: step pitch (notes) and lanes cover most of it.
  Builds 3 to 6 went out in one push.
  Build 7 (stems and MIDI): Engine.bounceStems soloes each used, audible sound and pads all stems to one length;
  MidiOut writes format 1, PPQ 96, a tempo track plus one track per sound (C3 = 60 plus the step pitch, velocity 48,
  100, 127 by strength, chance ignored). Messes, Pour it out, For a DAW. The master bus control is not built.
  Build 8 (two more skins): felt (light: Cream is the words colour, so it is dark; pad face "felt"; Skin.light turns
  the status bar icons dark) and rust. ink() now picks whichever of Ink and Cream contrasts more, so it works on light
  skins. Builds 7 and 8 went out in one push.
  Last build (the rest of the plan): the Edit tray (tray "edit:<pad>", ui/EditTray.kt; drawers sound, fx, keys, mod,
  more; pref editTab) opens from Edit in New and Side, Classic keeps PadMenu. Step locks: Pattern.locks "sound@target",
  NaN for none, saved as "locks"; Engine.combine is hand, then lock, then lane, then rest; a lock holds for its step and
  lets go on the next step, Stop or panic. Master bus: Project.squash (default .5) and level (default 1), saved only
  when changed; thr 10^-squash, ratio 1 + 6 squash, makeup (1 + .5 squash) level, so the defaults are the old bus.
  Nov 21 (Tyler's notes, all approved): the panel Look (UiLook.id "panel", default for everyone once via pref
  panelLook; Btn draws Modifier.bakelite, BarBtn draws PanelKey with the Pro icons tinted to one colour; keys keep a
  40 dp real hit area at any view size). CloseScrew replaces every Done (tags kept); lanes, row tools, loops strip and
  key panel got one; Back closes every panel. padFlick (default on): a flick up off a pad opens its Edit tray. Repeat
  rate and pattern are two DockWords (dock-rate, dock-pattern) and two Selects in the tray. BAR_TABS: Pads, Synth,
  Steps (Seq, with SeqSwitch to Roll), Song, Perform (PerformScreen), Sounds. Empty pads act on a still tap's lift
  (emptyActsOnLift). Lessons use dock(tag) targets per layout. Notes: late notes say when they were written; a page
  opened without the key is OPENED until Check for replies finds it; Send all without the key = one bundled page.
  Panel, sharper (Nov 21 evening, Tyler: icons and scaling looked weird; wanted a worn font, text plus icon, more
  defined icons): fonts Worn (Rubik Distressed) on keys, Stencil (Black Ops One) for stamped words, Lcd (Share Tech
  Mono) on readouts, all OFL from Google Fonts via npm. InlayIcon draws the 40 px icons at a whole multiple, in their
  own colours through enamel() (less saturation, warmer) with a dark offset shadow. Btn shows Icons.forLabel(text)
  beside the word when not tight. Top bar keys share equal weights in the panel Look.
- **Live before the overhaul:** build 104 (green, 2026-11-18). The final plan (builds 96 to 101) shipped as runs 97, 98, 101, 102, 103 and 104
  (runs 96, 99 and 100 failed on tests or a compile error and were fixed; run 98's phone test was rerun after an
  emulator download broke). Notes 20, 21, 22 closed. Plan doc: https://claude.ai/artifact/SMmt7Jz3BfDsP7xUqLLEqq .
  Not heard by ear yet: Pump, Tape, Phaser, Freeze, the voice limit's feel. The first in-app update Tyler can try is
  any build after the one he installs.
- **Earlier live:** build 92 (green, published 2026-11-17). The whole approved proposal (84 to 95) shipped in two builds:
  88 (bottom dock, Menu only, chord slots and octaves, lesson bug, quarter note, slash, drag paint, MIDI one at a
  time and list, notes key) and 92 (FannyPack, FX and LFO strips, triplet and dotted repeat, pitch wheel, row
  tools, MIDI round two, Step mode, What the FAQ, speed guide, Moves). Runs 85 to 87 and 89 to 91 were test fixes.
  Notes #16 to #19 closed; #15 (question, answered) open. Nothing heard by ear yet: LFO, filters, voicings.
- **Earlier live:** build 83 (green, published 2026-11-14; note #12 closed): the full test pass. 59 tests pass (51 big test
  flows, the monkey test, 4 audit widths, 3 chord tests); the emulator phone test is clean (no crash, two monkey
  runs clean). Audit at 369 dp: 8 cut-off labels left (all sound names, plus the keys bar's button with the dock
  open), 6 buttons under 32 dp (five of them 30 or 31 dp wide in the top bar and the Song palette, and the effect
  pencil). 82 passed the big test and was replaced by the third pass before publishing.
- **Next for the tests:** make the audit a ratchet (a baseline file of today's findings; any new small button or
  cut-off label fails the build), with the next app change so it does not cost a build of its own. Not tested by
  anything: real MIDI hardware, real mic input for mouth control, and how the sound is by ear.
- **Before that:** the second and third test passes (narrow screens, small targets; see the
  2026-11-14 decisions).
- **Before that:** build 81 (80 passed the big test but was replaced before it published, because
  its new Menu button squeezed the bank numbers to dots with the dock open): the slim keys bar (Hold, key and chords, always there, on the Play tab
  and the Synth tab), Menu by the bank numbers for every pad, the Synth tab's pad picker (note #12), and the MIDI
  map (see the 2026-11-14 decisions).
- **Before that:** build 79: note #11 (Hold bar on the Synth tab, the synth's Padiano on the grid), Padiano XL and rows,
  Repeat patterns, mouth control (see the 2026-11-12 decisions). 76 to 78 failed on the way: setX functions next to
  var x clash on the JVM (precheck rule 8 now), an Int in a test Offset, and a test measuring the clipped bounds.
- **Before that:** build 75: loop keys and tempo (KeyFinder, 38 of 90 loops keyed, Workbench sounds keep tempo and key), the
  pad menu window, tempo that follows the slider, the Repeat panel, the Sample button fix. From the demo
  conversation (see the 2026-11-11 decisions). Tyler is checking the loop keys by ear.
- **Before that:** build 74: Hold latches grid pads; 29 lessons. (73 failed one test: the test had to render audio for "played" to count.)
- **Before that:** build 72: interactive lessons (Learn, 16 lessons). Builds 69 to 71 failed their tests on the way: the
  mess comparison tripped on the save time, the dock started folded so H wasn't on screen (lessons now open it),
  and Hold latches notes played as keys, not grid pads (the Hold and On the beat lessons go through Keys).
- **Before that:** build 68 (2026-11-11): the whole sound engine plan v2. Grain and Stretch, Sustain, repeat styles,
  Hold on the beat, the Sample sheet (61); bake and Latency (62); the Synth tab with Analog, FM, Wavetable,
  Granular, Drums and Pluck (63 to 65); Qbldy Loops and Hits replacing the 0.35 s chops (66); packs (68).
- **Plan:** the review doc https://claude.ai/artifact/QoAq7LzDGYD8XNyDDjPRHS, items MM-1 to MM-24, with an Outcome
  section at the top. MM-11 (Play Store) is last and notes only. MM-5 (Oboe) waits for real numbers from the Audio
  check. MM-15 (Fold layouts) skipped with a big note. MM-22 (creature cards) is an outline in the doc.
- **Next:** sound engine plan v2, piece by piece (see Decisions). Built: 1 to 3 (build 61), 4 bake and Latency
  (62), 5 the Synth tab with Analog (63), 6 and 7 FM and wavetable (64), 8 and 9 granular, drums and plucks (65), 10 loops and hits (66), 11 the Vault and packs (68; 67 failed to compile, see precheck rule 6). The first pack waits for Tyler's review in the Vault. Tyler's Latency note still decides MM-5.
- **Not done, and why:** MM-14 strong skipping stays off: composable lambdas that read the mess without snapshot
  state would stop redrawing (note #6 again), and nothing measured says the UI costs audio time yet; the Audio
  check's "screen busy" flag will say. MM-21 (Heap sorting) needs ears: 0.35 s slices of full songs have no right
  answer a script can check; the sorter now reads FLAC and sorts exactly as before. Pads still play when held for
  their menu (decision 4: keep).
- **Two tracks (2026-11-10):** this file and `app/`, `tools/`, `.github/` belong to the app conversation. The site
  and the web Mess Machine rebuild run in a second conversation that owns `site/` only (see site/DESIGN.md).
  Pushes touching only `site/` skip the app build, so the two never cancel each other's runs.

## Decisions

One line each, dated, with the reason and who decided (BT-2). Older decisions live in the plan sections below.

- 2026-12-23 Tyler, 6:30 PM (full sweep proposal, doc RNyFzvt3U6dHuFDXzvXXYk): approved MM-P193 to P233 except P204 (rejected: Steps keeps 16 steps folded). P203 approved as a setting with an off switch (his concern: pads that get very wide lose vertical reach). P205 plus a full update of the tutorial and guide. P209 plus: button styles should carry Mess Machine's character, they feel out of place now. P210 never on playing surfaces (pads, XY and anything held while playing); if holds cause trouble, fall back to one swipe direction, a swipe up always opens settings. Asked for a critical review after the build.
- 2026-12-23 Claude's calls on the open questions (Tyler told): P218 ships with an Old reverb switch in Settings for A/B instead of the EXP build; P219 is a mess-level Verb Size; P222 limiter has no look-ahead; P226 Capture goes on a free Rec swipe, else the dock.
- 2026-12-22 Tyler, 9:35 PM, on the Dec 22 proposals doc: "everything is approved... use the notes that I said" (MM-P165
  to P181). His notes: the Sing badge sits inside the pad and never adds a gap between rows; Snap Glide is an option of
  the existing Snap control, not a new button; Force into key gets a direction setting (nearest, up, down); Face skins
  are the four faces from the demo video chat (Shed Head, Runny, Door Mouth, Root Egg), each a template that saves its
  own sound mapping; a Face edit mode assigns any part from the pad banks or the library; Face drums: kick on the right
  cheek (pad 1), hi-hat on the left cheek (pad 2 or 3), snare on the nose.
- 2026-12-22 Tyler: Repeat key: tap plays Arp up-down; swipe up today's Repeat, down Arp up-down, left Arp up, right
  Arp down, hold and let go the menu; every swipe remappable in settings, including time division down / up (reading
  taken [Likely]: tap = Arp up-down, from "I would rather have the repeat start on ARP up down").
- 2026-12-22 Tyler: the Desk: a Smash for master effects, full or half width pieces (two rows of master FX beside the
  master XY), the Face as a Desk piece.
- 2026-12-22 Tyler: kids mode is a game of about 8 levels with rewards and clear level framing; locked FX, chord mode
  and ghosts stay visible, greyed, with their level; no finger indicators; ghosts start at 1 s and unlock 5 s; a
  make-a-drum-set level with auto-chop and object tips.
- 2026-12-22 MM-P167 (Claude): found the doubled hit. With Rec on, a hit up to half a step early is rounded forward onto the next step; it sounds live, AppState puts it in the loop within a frame and rebuilds the snapshot at once, and when the engine reaches that step (it had not yet, unless the phone's output delay was longer than how early the hit was) it played it again: tens of ms later, a flam or double. Commonest at the loop's top (a hit just before the wrap lands on step 1), but any step, and only on early hits, which is why it was "only occasionally". Fix in the engine (new core DoubleGuard.kt, a few hooks in Engine.kt): each live hit rounded onto a step (or a fine-grid tick, or a Padiano note written on release) is remembered with its frame; when the loop plays that sound at that step within one step of the hit, it is skipped once; the next pass plays it. Check: any pad heard twice within 60 ms is counted (live then loop, or loop then live) with pad, gap, step, loop and Rec; the last four go under every note ("Twice at once"). EngineTest records hits near the wrap on the step grid, the exact grid and as a Padiano note with the loop rebuilt after every 128-frame block (the worst case) and asserts no two sounds closer than half a step and no double counted; with the skip turned off the same test fails (5 doubles, 576 frames apart). Left out: "the loop then a live hit" (a late hit on a step the loop already played) is reported but not removed, since that sound has already played.
- 2026-12-22 MM-P165 (Claude): empty pads swipe: left a synth on the pad (first Analog preset, Synth tab opens on it), up the library (Picker), right records after a count-in (Count-in's bars, at least one, through a one-shot Beat.nextTake so the setting is untouched), down records at once (no count-in even with Count-in on); the same swipe again stops that pad's take or count, a swipe while another pad records says the mic is busy. Tap unchanged. They work with HotKeys off (HotKeys maps full pads only), not while locked, in Keys, Step, 16 Levels, the MIDI map, Kids mode or a pad move; open at Inchworm with pad swipes, the synth swipe at Cocoon (its mark hides until then). Marks: MM-P161's quiet edge bars on all four sides at 30% (keys rest at 42%, so a page of empty pads stays calm), full under a finger, in family colours (left Places purple like the Synth tab icon, up Source lime, right and down Record red), not the yellow of Undo's: the colour says what the swipe does like every other key's marks since MM-P162. Word chip: SYNTH, LIBRARY, REC NOW, REC 1 2 3 4 (bone). New file EmptyPads.kt; AppState: owner line plus one line each in padSwipe and swipeWashFor.
- 2026-12-22 MM-P166 (Claude): the recording strip. While a pad take records (startMicNow, Auto sample) or counts in onto a pad, a 44 dp strip slides down over the top of the pads (AnimatedVisibility, expand from the top) and folds back up when the take ends; it has no touch handler, so the pads under it still play and the recording pad still stops the take. Dot on the beat (the loop's or count's beat via Beat.flash, else the song's tempo from when the strip appeared), REC / COUNT n, level meter (-50 to -6 dB, teal, yellow over 86%, red held about 0.37 s after a sample at 98% of full scale, a cream hair at the take's peak), the note from the Pedal Station tuner's own reader (Tuner and TunerHold, fed the take's samples through Bench.listen on the mic thread, no second mic), and the key once four different notes held 1.2 s in all (KeyFinder.ranked on the held-note tally; looser than KeyFinder's 0.72/0.08 at 0.65/0.05 because a few held notes are less to go on). When the take lands its key, peak and notes (last 24, in order) are kept with the sound (pref takeHeard, last 80, like the Unplay lines) and the Sample sheet shows "Heard while recording: key ... · peak ... · notes ..." (lime, under the Unplay line). Left out: the Live tab's station and pool takes (they own the mic listener and have their own meters; the strip lives over the pads) and Kids mode. Redraws only while it shows (a frame loop inside the strip). New files TakeStrip.kt, ui/TakeStripUi.kt; AppState: owner line, begin() in startMicNow and autoSampleTo, end()/keep() in takeArrived.
- 2026-12-22 MM-P168 (Claude): pads pulse when they sound: 4% swell and a white wash (28% at the peak) falling back over 0.2 s, on the grid pads (and My Desk's), the Synth page's pad and the kids' pads. PadPulse.kt (one owner line `pulse` in AppState, one call in tick): taps call hit() from padDown and melodicDown (Padiano, Hold); the loop is read from heardStep/heardPat, which the UI already copies every frame, so nothing new touches the audio thread. On a new step every audible pad with a step, note or off-grid hit there pulses. State is written only while a pulse falls, read only in the pad's graphicsLayer and draw blocks (no recomposition, nothing at rest). Left out: Face parts (they have their own hit flashes) and pulses for sounds triggered from the Face or Beatbox.
- 2026-12-22 MM-P169 (Claude): a pad with anything recorded in the playing loop (the loop you are on when stopped; steps, notes or off-grid hits of its sound) gets a thin ring round its number with a small red dot (the Record red, dark rim) on the ring at its upper right; cleared, both go. Drawn behind the number (ui/PadLook.kt `PadNumber`), so no row grows. The ring only shows with the dot (Tyler's "something around the number"): an always-on ring on every pad read as clutter.
- 2026-12-22 MM-P170 (Claude): pad type icons are bare (no family tile) and 30% of the pad's width, 15 to 30 dp (27 dp on a 411 dp phone, was 15); 15 dp while a sheet moves the name up beside them, so the two never meet. Sounds list icons keep their tile.
- 2026-12-22 MM-P171 (Claude): the pad's length/tone band is now only its soft bar: same colour, length and place, 50% see-through, no dark band and no edge line. Mixer and Sounds bars unchanged.
- 2026-12-22 MM-P172 (Claude): loop key up = next loop, down = the one before (stops at A and H with a word under the top bar; Wait/Now as for a tap on a loop; `loopKeyStep`, the old wrap-around `stepLoop` left as it was). Left still doubles, right still clones. The strip key's edge words read NEXT and BACK. + Bar and - Bar are keys in the loop strip beside Clone to (`loop-bar-add`, `loop-bar-drop`, icons Bar plus and Bar minus).
- 2026-12-22 Repeat key (Claude, Tyler's note): tap = Arp up-down (tap while any Repeat is on = off); swipes up Repeat, down Arp up-down, left Arp up, right Arp down (a swipe sets that mode on; the same swipe while it is on turns it off); hold 0.55 s and let go = the Repeat menu (a ring fills as on Undo). Every move (tap included) is remappable in the menu's THE REPEAT KEY rows to any arp, Repeat (all), Time division down (1/16 to 1/8), Time division up (1/16 to 1/32), or Nothing, with Default; kept on the phone (prefs repeatKey.<move>). Same moves on Classic's dock RPT. Marks on four edges in the Play pink, words by the finger from the remap. The Repeat key left DOCK_FLICK (its swipe up used to open the tray) and the Flick setting skips it. aRPGio: arps stay plain Repeat until the Arp level.
- 2026-12-22 MM-P173 (Claude): the Padiano header's swatch dot and the leading space are gone; the pad number and short name ("8 WOBBLE CHORD", "SCRATCH FM BRASS") sit in one rounded chip (6 dp corners, 6 dp side padding, a thin dark edge) filled with the pad's colour, words in `ink()` of that colour so they read on any skin. The chip is only as wide as its words, at most the name's old share of the line (two lines, one size step down before cutting); the folded line keeps it (one line). `PadNameChip` in PerformPanels.kt, tag `piano-name-<pad>`. Left alone: the Roll's swatch beside its pad picker (not the Padiano).
- 2026-12-22 MM-P174 (Claude): Sing badge. While Sing listens on a pad whose Padiano is shut, a 26 dp singing face (Type voice icon on a dark disc, pink ring) sits in the pad's top right corner, offset 4 dp into the tile's own 8 dp padding, so it is drawn inside the pad's edges and never changes the pad's size or the row gap (Tyler's note; BigTest checks bounds, height and gap). The ring glows from 35% to full with the voice's level over the gate (no endless animation, so an idle screen stays idle). A tap turns Sing off: the badge marks the touch in the first pointer pass and AppState.padDown asks SingBadgeTap.take, so the pad under it does not play. The dock badge rides the Classic dock's Pack key (the only dock key that opens a Padiano); the New and side docks have no Padiano key, so there the pad's badge is the one [Certain]. The pad tile change is one call (`SingPadBadge`) in its content box. Vocal got a test hook, `singPretend` (no mic on the test machine).
- 2026-12-22 MM-P175 (Claude): Snap Glide, no new button (Tyler's note): every pitch Snap key (dock wheel, wheel tray, knob card, body readouts) steps Off, Snap, Glide; Glide reads "Glide" and is lit teal; speed Snap keys stay on/off. Mess key `snapGlide` (only when true, read `== true`, no `v` bump, like snapPitch). Glide: the wheel (finger on it) and a synth's Semis and Tune move freely while the finger moves; once it has stood still 120 ms (Snap.STILL_MS) or lifts, the value settles onto the nearest key note over 100 ms (Snap.GLIDE_MS) on an ease-out cubic that lands exactly and never passes it (core Snap.settle and Snap.Glider; SnapState.kt SnapGlide, ticked from AppState.tick; settle steps go back through pitchWheel and setSynth, so Rec records the glide like a hand move). A Spring wheel still goes home on lift; a Stay wheel settles where it was let go; MIDI bend stays free. A knob that already landed under a still finger keeps that note on the lift. Engine tests: settle curve, free while moving, 120 ms still then lands at 100 ms, lift lands 100 ms later, save and old-file read. Left out [Certain]: speed Snap has no Glide (a beat length gliding means nothing); the Face's mustache bend is not under Snap (Force into key covers it, MM-P176).
- 2026-12-22 MM-P176 (Claude): Force into key. Settings, Playing: "Force into key: no notes outside the key" (mess key `forceKey`, off by default) and, while on, "A note outside the key goes" Nearest / Up / Down (Tyler's note; mess key `forceDir` "up"/"down", absent = nearest; both added without a `v` bump). Nearest: the nearest key note, a tie goes down (as Snap always did). Up/Down: a note in the key stays; one outside goes to the next key note that way; a bend or knob that would leave its range that way turns back. Applied in: AppState.pianoDown (every Padiano, MIDI keys, the synth tile; the key keeps its own voice id, chords build on the moved note), Sing (SingEar.dir; Force off keeps Sing's own nearest snap), the Face's mustache bend and the ear's repitch (Face.kt, one call each), a synth's Semis and Tune (core Snap.synthValue, even with Snap off), the pitch wheel (finger and MIDI bend; Glide still glides a finger and lands Force's way). Engine tests: every note, scale, root and way; bend ranges; Semis with Snap off; Sing's ways; save and old-file read. Left out [Certain]: notes already recorded in loops and step notes are not moved (the card names live playing controls); the Face's teeth and eyes are always in the key already.
- 2026-12-22 MM-P177 (Claude): the scratch synth's To pad takes the first free pad in the bank on screen, then the next banks round to it (bank 1, 2, 3, 4 from bank 1; 2, 3, 4, 1 from bank 2), one tap, and names it ("To pad 23"); `firstFreePad` in SynthPads.kt. Over n shows while the picked pad has a sound and keeps the two taps ("Over 6", then "Replace 6?", the second at least half a second later); with every pad full it is the only key. The old second "To pad <picked>" key is gone: To pad always finds a free one. BigTest fills bank 1 (To pad 17), then every pad (only Over, two taps).
- 2026-12-22 MM-P178 (Claude): To pad and Over moved into the Synth screen's top row beside Scratch and the preset on every phone (they already were at 560 dp and wider), 40 dp tall like the Simple / Full keys, at least 44 dp wide; under 560 dp the words stack in two short lines ("TO PAD / 23", "OVER / 6", "REPLACE / 6?") so the pickers keep room (Scratch and the preset share the rest 0.8 to 1.2). The narrow phone's own row under the kinds is gone, so the creature sits one row higher. BigTest checks it at 360 dp.
- 2026-12-22 MM-P179 (Claude): Grain is always among the synth kinds; it was filtered off the scratch synth, which is why it seemed to show "once in a blue moon" (Tyler's video) [Certain]. On Scratch, picking Grain opens "Grain which sound?" under the kinds (inline card, not a dialog): one chip per pad sound in pad order ("Pad 3 · Kick"), then mic takes and kept takes, newest first ("Take · Mic take 4"), and Cancel, which keeps the synth. A pick turns the scratch synth into Grain's first preset reading that sound, one Undo step (`grainScratchFrom`, SynthPads.kt). The Grains of picker lists the same choices (takes added). The sound decodes off the audio thread (loadKit) and the next snapshot hands the voice the decoded sound (PadSlot.grainSrc); the audio thread only points at it. Engine test: the scratch Grain plays the picked take and 200 blocks allocate nothing (ThreadMXBean). On a pad, Grain reads a sound as before.
- 2026-12-22 MM-P180 (Claude): Face and Beatbox share one row under the pads (`face-beat-row`), as wide as the pad rows and centred like them, Face at its left edge, Beatbox at its right (SpaceBetween); it is the bottom row of the pads area, the row where the Face screen's own Pads key sits. Sing stays on the Padiano. One small edit in PadsScreen.kt (the Row's modifier and arrangement). Big test `dec22FaceSkins` checks the edges at 360 dp and takes `dec22-face-beatbox-row`.
- 2026-12-22 MM-P181 (Claude): five Face skins (Skin key, bottom left over Pads; a card lists Classic, Shed Head, Runny, Door Mouth, Root Egg, "(your sounds)" on a skin that has a mapping). Drawn from the jar drawings in the app (jar_mine Shed Head, jar_bodily Runny, jar_bw Door Mouth, jar_qbldy Root Egg) in the synth monsters' pen: shaky ink on cream paper, penStreak marker colour, a colour shadow shifted 1.6 by 1.1 units like the jars. Colours from the existing palette only: Hw.Brass, C.Pink, C.Letters[5] (orange), C.Lime. Shed Head: plank head, thatched roof (Rec in its gable window, straw strands), crosshair eyes in square sockets, "7" nose with a tin-can snare tip, drilled nostrils, rivet-plate cheeks, broom mustache, a slatted rack 94 units wide (the head is 78) with the teeth in its middle, cables strung across and running down into a brass collar; louvred vents for ears. Runny: wide lumpy head, ringed eyes 50 apart (Classic 36) that leak (a drop runs down while an eye sounds), the nose knot and nostrils in a bow-tie plate, a wet lime mustache, yellowed grin, drool runs with spit strings to strum, a boil for Rec, floppy ears. Door Mouth: tall slab with spines (the strands), one huge eye (left eye) and a brass peephole (right eye), a spiked doorway with the teeth in its top and a long pink tongue to strum (not a beard), the arch's lintel as the mustache, a door knocker for the nose tip between brass studs (nostrils), porch lamp Rec, doorbell Play, knobby horns. Root Egg: cracked lime egg, the left eye in a broken hole hatched round like the jar, the right eye through a crack, a jagged split mouth, a knot nose, moss mustache, lichen cheeks, sprouts for hair, roots with runners to strum, shell flakes for ears, a berry Rec. Every skin keeps every part and every part plays the same (FaceState does all playing); shared drawers in ui/FaceSkins.kt (teeth, eyes, lids and bags, brows, Rec, Play, gadgets, cheeks with the hat and kick marks, the snare rim, nostrils, mustache, strings, strands, ear glows), each skin in its own file (FaceShed.kt, FaceRunny.kt, FaceDoor.kt, FaceRoot.kt). Touch areas are Classic's with some moved (`FaceSkins.moved`): Runny eyes 14..36 and 64..86, gadgets (6, 48) and (94, 48), Play (50, 46) between the eyes, nostrils (37.5, 79) and (62.5, 79); Door Mouth and Root Egg big left eye 10..44 by 47..66 with lid, bag and brow over and under it, small right eye 62..82 by 49..63, gadgets (4, 47) and (91, 56), Play (91, 40), left cheek (18, 84). Mouth, beard box, ears, hair, Rec, nose and mustache stay where Classic has them on every skin, so the teeth, strum tiers and brow ranges need no per-skin code. The big test checks, at 360 dp, that every touch area on every skin keeps at least 24 by 24 dp that no other part takes first, sits on the face and under none of the corner keys, and that every drum, a strand and the teeth sound; a screenshot per skin (`dec22-face-skin-<id>`). Not built: skin pictures in the Skin card (names only), per-skin default sounds (every skin starts from the same sounds, so new skins need no extra pads).
- 2026-12-22 MM-P181 templates (Claude): each skin keeps its own mapping in the mess, new top-level key `face` (core FaceSetup.kt: `skin`, `maps` skin to part to `"pad:N"` or a sound key; written only when not default; read with limits: 24 character names, 16 skins, 64 parts, values 1 to 200 characters; documented in shared/MESS-FORMAT.md; EngineTest `faceSetupTests` round-trips it, checks undo copies, bad types and old files). The skin is in the mess too (switching is an undoable edit). Phone-kept picks from before (pref `facePicks`) still play on the Classic face of a mess with no Classic mapping and move into the mess on its first change, so nothing a player set up is lost. Pads named by any skin's mapping are kept free when the face places its own sounds.
- 2026-12-22 Face edit mode (Claude, Tyler's note): an Edit key (bottom right; Done while on, lit yellow) turns taps into picks: tapping a part opens its picker instead of playing it; Rec, Play, brows, mustache and ears say they have no sound of their own. Teeth, their filling and lips pick the row's sound; eye, lid, bag and gadget the eye's; the beard (cables, drool, tongue, roots) the upper teeth's, which it strums. Parts that can change glow yellow, a banner says "EDIT: TAP A PART TO PICK ITS SOUND". The picker (also the one-second hold) now shows the pad banks first (1 to 4 keys, a 4 by 4 grid of that bank's pads, empty ones greyed and not pickable), then Library (the part takes the first free pad from 64 down to 17 and the library opens for it; closed without a pick, the empty pad leaves the part on its own sound) and Its own. A pad pick is saved as `pad:N`, so the part plays whatever sits on that pad (Tyler: "select what pad is going into the face").
- 2026-12-22 Face drum layout (Claude, Tyler's note): right cheek the kick from pad 1, left cheek the hat from pad 3 (the starter bank's hat, pot-lid-hat; pad 2 is the clap), nose tip the snare from pad 4 (the starter snare); each falls back to its own sample (Basement Kick, Lid Hat, Garage Snare) on a free pad when that pad is empty. Shuffled: left nostril the clap (Wet Clap), right nostril the deep kick (Sub Drop), under the kick hand. Old messes: sounds the face placed are still found by their sample under their new parts; phone picks move with their drum once (`swapPicks1222`, pref `faceSwap1222`). The kick dip follows the right cheek and right nostril. [Likely] "pad 1's sound" read literally as the pad: a mess whose pad 1 holds a bass gets a bass on the right cheek until changed in Edit.
- 2026-12-22 MM-P190 (Claude): a Smash for the master throws, like the chord Smash. Under the throws (Perform's Master plate and the dock's Toss panel), once My Desk is open: Pick throws (while on, a touch on a vial picks it or lets it go, one per touch, a lime corner like the chord boxes, plays nothing; leaving the plate turns it off) and Smash to Desk (shown once something is picked). Smash puts the picks on the desk showing now as one Master throws piece (type `mfx`; its throws are a bitmask over FX_NAMES in the piece's pad field, 0 or less = all) half wide on the left under everything, and when that desk has no master XY piece, one goes beside it on the right (size L). Picks kept on the phone (prefs `throwPicks`). The piece embeds the real vials (ThrowVial) on the brass master plate with THROWS and Set up, in rows evened out at about 40 dp a vial: 6 picks at half width on a 411 dp phone are two rows of 3 (BigTest `dec22DeskThrowsSmash`). Its screwdriver picks which throws it shows (the last stays); also in + Add as Master throws. The XY piece is now called Master XY (filter pad) in + Add. Left out: Smash does not shrink the Master plate itself to the picks (the card asked for the desk drop); the master faders are the vials (the Mixer's faders were not asked for).
- 2026-12-22 MM-P191 (Claude): every desk piece gets ACROSS in its screwdriver menu: Full, Half left, Half right (lit when it is exactly one of them; a piece resized by hand keeps working). Pieces the changed one now covers move down under it, each once, pinned ones stay. Throws and Face pieces take the height their new width needs and drop SIZE INSIDE (they fill the piece). Kept as before on the phone in prefs `desks` (x, y, w, h, half were already saved), so no mess format change; BigTest checks each piece reads back as written.
- 2026-12-22 MM-P192 (Claude): the Face is a desk piece (+ Add, Face): one call to FaceScreen inside a box as tall as the piece (starts about 1.5 times its width, 8 to 24 rows), so it plays and reacts exactly like the Play tab's Face and follows the face agent's changes. A face under the pads and a half-width face are in BigTest `dec22DeskFaceUnderPads`. Known: the Face's own Pads key shows inside the piece (it only switches the Play tab's Face off, harmless there), and a touch on the face does not scroll the page (like the pads).
- 2026-12-22 Kids levels (Claude): the four songs are eight levels, each a lesson on the kids' own mess that ends on its recording: 1 Boom beat, 2 Ghost note, 3 Big chords, 4 Drum set (new), 5 Wild FX (the old fourth song), 6 Long ghost (new), 7 Creature (new), 8 Big show (new). Making a level opens what the next one teaches: ghosts (2), chord key (3), your own drums (4), FX jar (5), long ghosts (6), synth creatures (7). Game framing: the lesson card reads "LEVEL n OF 8: TITLE" (ui/Tutor.kt, kids lessons only), the FAQ guy key wears the level number, the start screen shows LEVEL n OF 8, eight reward squares and eight numbered stops, and the level card shows a star with the number, the buddy, NEW! with what opened, and NEXT: LEVEL n+1. Rewards: the kid's buddy (a round lime creature drawn in the board's style) gets one thing per level: star, ghost pal, bow tie, drumsticks, shades, mic, horns, crown. Progress is prefs kidsLevels (bits, level n is bit n-1) and survives a relaunch; installs with the old kidsSongs move once (kidsGameV 2): songs 1 to 4 become levels 1, 2, 3 and 5, kids/shelf-4.json moves to shelf-5.json, and what the old songs opened stays open (kidsKept "fx", "creature"), so an old kid lands on level 4 with nothing taken away. Left out: new voice clips; the new step lines ("Tap a ghost. Sing one short note, like ooo!", "Tap it again: your own drums!", "Tap the drum maker. Make each noise in the pictures!", "Tap your drums!", "Ghosts listen longer now. Sing a little tune!", "Tap the keys' creature.", "Drag a part. Then play the keys!") show as text only until What the FAQ records them (tools/voice); the ring shows where to touch meanwhile.
- 2026-12-22 Kids locked keys (Claude): the ghosts key, the FX jar and the chord key stay on the board while locked: dark, the picture faint, a padlock, and "LEVEL 2" (ghosts key), "LV 5" (FX jar), "LV 3" (chord key; short words because the jar and the chord key are about 35 and 52 dp wide). A tap says "Level n opens this! Tap the FAQ guy to play." and opens nothing. Chord mode is back on screen for everyone (it had vanished for kids who had not made song 2). The synth creatures (level 7) and the drum page (level 4) have no locked look: the creature is the keys' head, which is always there, and the drum page is a second tap on the Drums jar.
- 2026-12-22 Kids finger indicator (Claude): the dashed ghost hand on drag steps is removed from every lesson (only the kids' ghost drag used it), and TutStep's drag field with it. The yellow ring stays.
- 2026-12-22 Kids ghosts (Claude): a ghost keeps 1 second of sound until level 5 is made (level 6, Long ghost, then 5 seconds); it listens 0.4 s past its limit so a kid who starts late still gets the noise. Level 2 says "Tap a ghost. Sing one short note, like ooo!" and the FAQ line says one short sound works best so the keys can play it. The ghosts key shows a small "1s" or "5s". Auto chop for ghosts: [Likely] reading of "make sure auto chop is on there" as the automatic cut that keeps only the sound; it was already always on (trimSilence, quiet off both ends, no switch) and stays on; then the cut to the limit. A ghost does not split several noises (a sung tune at 5 s would lose all but its first note).
- 2026-12-22 Kids drum set (Claude): from level 4 the Drums jar tapped again shows the kid's own drums (label "Mine"): seven pads (bank 2, pads 9 to 15, free in every kids' mess) and the drum maker (an orange key with a microphone over a drum). It listens up to 8 s, a tap stops it, and while it listens the pad area shows the noise to make now, big, with a short word, and all five in a row under it, moving on every 1.5 s: tap a box (kick), tap metal softly (hi-hat, a pot and a spoon), slap a rice tub (snare), shake keys (shaker), clap. The take is cut by core HitChop (new): a noise starts when the level rises above 30 dB under the take's loudest moment and 12 dB over the room's hiss (its quietest tenth), and ends once it stays 40 dB under for 90 ms; a rattle stays one noise (Sample.onsetScan, the grown-up auto chop, would cut keys into many slices); a fresh hit 18 dB over the quietest of the 40 ms before it, at least 0.4 s after the last start and nearly as loud, splits a ringing noise (a pot); at most 7 kept (the loudest, back in time order); each from 3 ms before to 20 ms after, at most 1.5 s, 1 ms fade in, 6 ms fade out. Each piece is a kids' take (kind "kid", gone with Leave and clear) on the pads in order, in place of the old set (Oops brings it back; old takes are deleted only when no shelf song or Undo step uses them). Empty pads show faintly what to make and a tap starts the drum maker; drums do not go on the keys. Engine test (EngineTest hitChopTests): four made-up noises (a 70 Hz thud, a ringing 2.2 kHz pot, a snap, a soft tap) over hiss become four sounds each within 15 ms of its hit; a six-burst rattle and a clap give two; a quiet take gives none; asking for two keeps the two loudest in time order. KidsTest: the same four hits through the real take path land on four pads that play.
- 2026-12-22 Kids snare object (Claude, [Guessing], reasoned, not recorded): a lidded plastic tub with a handful of dry rice, slapped flat on the lid. A snare is a drum head's short thump plus the buzz of the wires under it; the lid gives the thump (a box alone is a kick), and the rice jumping on the slap gives a short noisy buzz right on the hit, which is what makes a snare read as a snare. Checked against the others in the card: a hardcover book slapped flat gives a thump and a crack, closer to a clap or a kick, with no buzz; crumpled paper has noise but no attack (it swells), so auto chop finds no clean start and it sounds like a shaker. A dry rice tub is also safe and easy to find. Worth a real test on Tyler's phone: if the rice is too quiet, a few coins in the tub buzz louder.
- 2026-12-22 Fix list D1 (Claude): DoubleGuard.disarm forgets the guard when the engine cancels a recorded hit (a hit that became a swipe), so the loop's own hit already on that step still plays. EngineTest: early hit, cancel, step 5 still plays (fails without the fix: the loop's hit was skipped).
- 2026-12-22 Fix list D2 (Claude): AppState.takeGen counts mic takes; the kids voice, ghost and drum maker stop timers capture it and stop only their own take. No Robolectric test (the test phone has no mic to start a take).
- 2026-12-22 Fix list D3 (Claude): a Repeat key tap remapped to Time division down or up, or to Nothing, does just that with Repeat on; only arp and Repeat actions keep "a tap while Repeat is on turns it off". BigTest dec22PadsLoopKeyRepeat checks both.
- 2026-12-22 Fix list D4 (Claude): Face edit mode ends in FaceScreen's onDispose, so the next Face (Play tab or desk piece) plays. BigTest dec22FaceSkins leaves the Face in edit mode, comes back, a tap plays.
- 2026-12-22 Fix list D5 (Claude): a Face Library pick closed with the pad still empty drops its binding (AppState.view, not an Undo step), so the pad stays free and the skin is not marked "(your sounds)". Checked when the overlay changes and in ensure(). BigTest checks it.
- 2026-12-22 Fix list D6 (Claude): Beat.forgetNextTake on a refused mic prompt, and a one-shot count older than 60 s is ignored, so a later take onto the pad counts in as Count-in says. BigTest check in dec22EmptyPadSwipesAndTheRecordingStrip.
- 2026-12-22 Fix list D7 (Claude): the empty pad word chip comes from the pad's marks (EmptyPads.wordsFor through SwipeMarks.emptyPadWords), so before Cocoon there is no SYNTH. LevelsTest checks it at Inchworm.
- 2026-12-22 Fix list D8 (Claude): padPulse on the kids' Mine page pads. KidsTest checks the pulse on a drum hit.
- 2026-12-22 Fix list D9 (Claude): the ghosts key, FX jar and chord key show their padlock plus the level in the kids map's round yellow number badge (LevelBadge, now shared with the map's stops; 17 dp on the 35 dp jar, 20 dp on the others). No "LV" or "LEVEL n" text on the board; the locked-tap message still says "Level n opens this!". KidsTest checks each.
- 2026-12-22 Fix list D10 (Claude): FaceScreen(piece = true) in a desk piece scales Skin and Edit from their corners by piece width / 360 dp (at least 55%) and leaves out the Pads key. BigTest dec22DeskFaceUnderPads now runs at 360 dp and checks the half-width face on Classic, Door Mouth and Root Egg: no part under a corner key.
- 2026-12-22 Fix list D11 (Claude): the drum maker listens in slots, one per noise (new KidsDrums.kt): a hit heard live through Bench.listen (10 ms levels, 9 dB jump over the last 40 ms, 14 dB over the room and over -50 dBFS, 0.15 s apart) flashes YES! and the next picture shows 0.9 s later; with nothing heard it moves on after 4 s; after the last slot it stops (a tap still stops it). The drum maker's take is not trimmed, and each slot's stretch keeps its loudest noise (HitChop.cut with most 1), so slot n lands on pad n with noise n's picture and a soft hi-hat in its own slot is kept. A pad whose slot heard nothing keeps its drum. A tap on an empty drum listens for that one noise; pads 6 and 7 take any noise ("+" until filled). Hard stop timer: slots x 4.9 s + 1.5 s. HitChop and its engine test unchanged. KidsTest kidsDrumMakerSlots drives the ear and slots with a made-up take (soft pot kept, silent shaker slot moves on after 4 s). Left out: a real-kid test; a platform whose Bench.listen does nothing (iOS if not wired) falls back to the 4 s wait per slot.
- 2026-12-22 Fix list D12 (Claude): TakeStrip.onPads: on the Pads page the recording strip sits where the red recording banner was (top of the page, so the pads move down under it and none is covered) and the red and yellow count banners hide; its words say the pad ("REC · PAD 9", "COUNT 3 · PAD 4"). Other pages keep the banners. BigTest checks no banner with the strip, the words, and that the strip ends above pad row 1.
- 2026-12-22 Fix list D13 (Claude): kids level cards say Skip and Stop and show their steps as small dots instead of "1 of 3"; grown-up lessons unchanged. KidsTest checks every level's card.
- 2026-12-22 Fix list D14 (Claude): the level card shows the prize just won beside the buddy (breathing, the reward item alone; rewardIcon now draws items without the body), and NEW! is drawn by BoardKeyPicture with the board key's own plate and picture (jarPicture shared with KidJar; ghosts key, chord key, Mine jar, FX jar, ghosts key with 5s). KidsTest checks both.
- 2026-12-22 Fix list D15 (Claude): on the pad wearing Sing's badge the chop mark steps aside (under the badge it ran into the name at 360 dp) and the type icon shrinks to fit beside the number (12 dp at least) or steps aside when it cannot (a two-digit pad at 360 dp); both come back when Sing stops. Pad size and row gap unchanged. BigTest dec22SingBadgeAt360.
- 2026-12-22 Fix list D16 (Claude): To pad and Over are drawn as keys (bakelite cap; To pad in the Places purple, Over quiet until armed, then red); on a narrow phone Scratch and the preset share the row evenly with Btn's slim padding (Select gained `tight`), so "SCRATCH" fits at 360 dp (63 dp). BigTest checks the width.
- 2026-12-22 Fix list D17 (Claude): the Smash's master XY takes the throws piece's height, and an XY piece's pad fills its piece under the LP / HP row (piece height less 62 dp, at least 80 dp), so it is never clipped; in Arrange mode a piece's content starts 28 dp down, under its header, so THROWS stays readable. BigTest dec22DeskThrowsSmash checks the shared bottom line, the fill and the title.
- 2026-12-22 Fix list D18 (Claude): empty kids drums draw their picture at 60% inside a dashed cream edge; pads 6 and 7 a plain plus; the clap is two open hands. Map rewards are 32 dp squares in two rows of four. The ghosts key's 1s / 5s chip sits 7 dp inside its border. The "Level n done" message is gone (the card says it). KidsTest checks each; its level start now scrolls the map to the stop (the taller reward rows push level 8 below the fold).
- 2026-12-22 Fix list D19 (Claude): a small yellow FORCE in the Padiano header's key row (beside the name when folded) while Force into key is on. BigTest dec22ForceIntoKey checks it shows and goes.
- 2026-12-22 Fix list D20 (Claude): DESIGN.md Control map rows for empty pad swipes, the Repeat key's moves, loop key up and down, + Bar and - Bar, Snap Off / Snap / Glide, Force into key, Face Skin and Edit, Pick throws and Smash to Desk, desk Full / Half, and the kids drum maker.
- 2026-12-22 Fix list D21 (Claude): the Face's FAQ line says "tap the Face's Edit key" instead of "use Edit", so NightStage1Test.newLayoutTextNamesOnlyItsKeys passes; no other FAQ, start, speed guide or lesson line matches the regex.
- 2026-12-22 Fix list D22 (Claude): the real cause of NightStage2Test.familiesWashSlimeAndShapes: MM-P168's pulse white wash (a down counts as a hit) lay over the swipe's teal wash. cancelPadHit now clears that pad's pulse (PadPulse.clear) when the press becomes a swipe, since its hit is taken back. The test fails without the fix and passes with it; the sample point was not moved.
- 2026-12-20 Tyler, 12:27 AM: "Proceed with all proposed": MM-P161 to P164 (swipe marks on Undo and every swipe key, fold tabs on the Padiano and the other big sheets), as written.
- 2026-12-20 MM-P161 (Claude): Undo wears swipe marks: thin Transport-yellow bars just inside its left, top and right edges (3 dp thick, 46% of the edge, 2 dp in, 1 dp dark rim so yellow reads on its gold cap), at 42% strength at rest and full while a finger is on it (the press now sets SwipeWash.live for keys, App.kt watchTouches). After 0.25 s still, or as soon as the finger heads one way, a word chip under the key says "◀ A BAR   ▲ REDO   A LOOP PASS ▶" or just the one it heads for; held past 0.55 s a yellow ring fills inside the bars (undoGestures drives it, 7 dp in so the three lit edges show round it) and the chip says LET GO: ALL SINCE PLAY. Bars instead of MM-P16's lens on keys because a lens in the key's own family colour vanished on the gold Undo and red Rec caps (Tyler's words: "colors or the one like bar"); pads keep the lens. Nothing animates at rest. New file ui/SwipeMarks.kt; AppState: one line (swipeWashFor's last case).
- 2026-12-20 MM-P162 (Claude): the same bars on every key that swipes: Rec (down, red), Menu (down, quick note, bone), Tempo (small side bars, yellow), Bail (down, purple; the hidden swipe found in the search), the Bars strip of a cleaned screen (up, purple), both loop keys (all four, yellow) and the dock's settings keys (up, bone). Undo, Tempo and Bail drop their marks while locked (their swipes do nothing then). The chip names each key's swipes (AUTOMATION, QUICK NOTE, SLOWER/FASTER, HIDE THE BARS, BARS BACK, SETTINGS; the top bar loop key "◀ 2×  ▲ + BAR  ▼ − BAR  CLONE ▶"), over the key when it sits in the screen's bottom half. The strip's wide loop key keeps its words and arrows, now in the marks' yellow (was amber in the panel look). The synth's own pad already showed the picked pad's edges (MM-P16), checked in the test. Left out: the perform row handle and the folded side dock tab, whose swipes are already shown by their own arrows.
- 2026-12-20 MM-P163 (Claude): the Padiano folds. One shared fold tab (ui/Fold.kt `FoldTab`: a small ink tab with a chevron, up while open, down while folded, label "Fold", 46 x 34 real dp touch box, 40 wide on the Padiano so Notes / In key / Chords keeps its room) at the right end of the header's first row, and the fold state per sheet in Folds.kt (prefs `folds`, a string set; AppState owns `state.folds`, one line). Folded, the header is one line (swatch, name, tab: 36 dp, was 90 at 360 dp with the sidebar) and the keys grow by `foldedKeys` (56 dp more, never under 1.25 times): 128 to 184 dp at 360 dp, asserted in BigTest `dec20FoldPadianoAt360`. One switch for every Padiano (grid, Synth tab, desk), not per pad. The name beside the slim strip went from weight 1 to 0.8 to pay for the tab's width. Left out: a swipe to fold (the tab only, as the card says).
- 2026-12-20 MM-P164 (Claude): the same tab on the Synth controls (folds to the synth's pad, 48 dp and still playable, with "Pad n · kind" over the preset; the Padiano stays), the Sample sheet (name, Play, tab, then the waveform with its trim handles), the Edit tray (the drawer names stay; a name opens the tray at that drawer), the Live stations (the tab ends the Pool / Pedals / Vox row, so it stays put; the Rec strip always shows; Pedals folds to "PEDALS · n on", the tuner's note and a Tuner key; Vox to "VOX · n on" and a Shift key that steps the Throat's Shift off, up, down and switches the Throat on) and the FannyPack (a pack line "PACK n · KEYS · FX" with the tab only when two strips or more show; folded, one key per strip opens it again; a pack of one strip, the Padiano or the FX strip alone, gets no pack line so swiping down for the Padiano never lands on a folded pack). Each sheet keeps its own fold. design/exceptions.txt: label Fold (on every sheet by design) and Synth: none at 13 controls. Left out: the Beatbox card and the Hold tray (already one row, as the card says).
- 2026-12-19 MM-P148 (Claude): Beatbox stops hearing the app. Training is silent: a training noise lights its pad (pink rim, 180 ms, `Vocal.litPad`, drawn by the pad tile) and snaps the mouth, nothing plays (Tyler: "it should trigger but not make a sound"). While Beatbox listens or trains the engine keeps the app's own sound by loudness in three bands (under 200 Hz, middle, over 3 kHz) in 4 ms cells on its clock (core `EchoGuard`, `Engine.echo`, written after the master like Unplay's copy, nothing allocated). Each mic hit is compared with the app one output delay earlier (AudioOut.outputMs; the real delay is also learned from where the mic's onsets line up with the app's, after 3 of them): it counts only if, in a band holding a quarter of the hit, it is 9 dB over the app's sound at the mic (the speaker-to-mic level is learned per band, a low percentile, kept in prefs `beatEcho`); for the length of a sound Beatbox just fired, 15 dB (no echo chains). Echo hits are dropped in training too. The card says "Works on the speaker, but headphones are best." Engine test: a kick every half second through a simulated phone speaker (250 Hz high pass, a third as loud, 60 ms late) plus three real mouth noises: without the guard the mic hears the app 23 times, with it 0 fires of the app's and 3 of 3 noises play the right drum, also with the delay told 35 ms short. Real phones and rooms will differ [Guessing]; the bug note trail says how many hits it ignored.
- 2026-12-19 MM-P147 (Claude): find and cut the output delay. Measured: every bug note's Audio line and the delay test show the chain from AAudio's own counters and timestamp (app ring, device buffer, the phone's own part, buffer size and burst, ring growth, exclusive or shared, low latency or slower path, opens and why, the session's best, the last mic) via `NativeOut.parts`, `AudioChain` (common, separate from AudioOut so iOS and web need nothing) and `MicWatch` (every mic opening and closing: Mouth control, Sing, Beatbox, takes, the speaker test, the delay test, live play). From the code [Likely]: 103 ms is the slow path (the same 103 ms the Fold showed on a cold slow start, MM-P55); ring growth cannot explain it (Tight caps it at 3 blocks, about 12 ms, and it shrinks after 10 clean seconds, faster than the card's 30 s, so kept). Fixed in code [Certain]: slow-path tries were counted for the whole session (4 used at launch left none when the stream fell off later), now per spell; a slow stream only retried with zero voices sounding, now also after 10 s while playing (a short gap); five stream deaths in the whole session sent it to AudioTrack for good, now only five in a row; 1.5 s after the last mic closes it reopens if slow, or once if 15 ms over the session's best with the ring at its start (at most 6 a session); each new stream starts its own reading, and the top bar's number is red on the slow path. Not known without a phone [Guessing]: whether the mic opening kills the output stream on the Galaxy (a voice-call or AEC mic may move the route); the next note's chain line will say.
- 2026-12-19 MM-P158 (Claude): Clean (Unplay) in every mic take's Sample sheet (Play part, above Auto, Stretch, Grain), with Dry room beside it. Every mic take (pad takes, Auto sample, station takes when sent, pool takes; not Kids takes) keeps a family folder `takes/<id>/`: the untouched take (`raw.wav`, 16-bit at the take's rate, the take's own size), what the app played while it recorded (`played.mmu`: 33-tap low-pass, 16 kHz, 8-bit mu-law, about 0.96 MB a minute) and `meta.txt` (title, tempo, beats, the recipe: trim, fit to the beat, the pool's cut, the pedals or Vox with every knob, and each version's switches and key). A tap makes the other version from the untouched take (Unplay from the kept copy, Dry room, then the recipe), keeps it in Your Workbench as "(clean)", "(dry room)", "(clean, dry room)" or "(as heard)", swaps it onto every pad and loop (replaceSound, Undo works) and the sheet follows it; a version made before is reused, so switching back makes no copy. The folder goes when the last version leaves the Workbench (TakeKeep.sweep, at start and on every toss). The engine now keeps its copy on every take, Unplay on or off (tapForTake), so Clean can be switched on later. A redo of Clean uses the 16 kHz copy, so above 8 kHz it takes nothing out (the first Clean, as the take comes in, uses the full copy); Clean that finds no beat says so and makes nothing. New file TakeKeep.kt; AppState: three lines (tapForTake, adopt in takeArrived, sweep in removeFromBench).
- 2026-12-19 MM-P159 (Claude): Dry room (core DryRoom.kt, takes only). Learns the room's steady sound from the quiet before you play (the first quiet stretch, up to 2 s, 20 dB under the playing; else the quietest tenth if it is 10 dB under; else nothing, so a steady drone is left alone), measures how long the room rings from the take itself (the quickest quarter of the falls after loud moments, above 300 Hz, skipping each fall's first 5 dB), then per band takes out twice the steady sound plus the part that is the room still ringing from 80 ms before (a late reverb estimate from each band's level smoothed over a few frames, so a fluttering tail does not reopen it), floor 0.06 (about 24 dB), 3-band smoothing, a gain may close by half each frame. A fall longer than 1.2 s (to -60 dB), or only one fall, is taken for a note dying on its own and no echo is taken out (a ringing guitar note fades like a big hall). Engine test (voice syllables, a 0.8 s room, 60 and 180 Hz hum, hiss): hum down 21.0 dB, the tail to -30 dB from 344 ms to 140 ms, the voice moves 1.1 dB, the room measured at 0.80 s; a steady drone and a plucked note's own long fade come back unchanged. On the Live tab's Rec strip, Dry room is a switch for Live takes (prefs dryRoom, off by default); with it on a station take records with its front quiet (for Dry room to learn from) and is trimmed after; the switch also remakes the station's kept take (its untouched copy is kept). New icon ic_dry_room (the reverb house with the mute cross). Left out: Dry room as a setting for ordinary pad takes (the Sample sheet does it after), and live use (the card says takes only).
- 2026-12-19 MM-P160 (Claude): Live tab review. One Rec strip above Pool, Pedals and Vox (RecStrip: Rec records into the part showing, Clean (Unplay), Count, Dry room; the last three icon-over-word keys); the stations' Rec and Clean row and the pool's Rec row are gone. Clean on the strip also remakes the station's kept take from its untouched copy. Hear yourself live folds to one line ("Plug in wired headphones to play live") until wired or USB headphones are in (Vocal.route, asked once a second), live play is on or a test runs; a tap opens it anyway (this session). The panel's insides are untouched (P147). The pool's four beat lamps span the full width as rounded glass lamps, dimly lit when stopped; its text is one line. Tags renamed: live-rec, live-clean, live-count, live-dry, live-fold, pool-text (pool-rec, pool-clean, pool-countin, pedals-rec, vox-rec, pedals-clean, vox-clean are gone; FAQ, PARITY, BigTest and VoiceTest follow).
- 2026-12-19 Face, Tyler's changes (Claude): left cheek is the hi-hat (Lid Hat), nose tip the snare (Garage Snare), the old left-cheek kick (Basement Kick) moved to the left nostril; right cheek (Sub Drop) and right nostril (Wet Clap) stay. Parts find their sound by sample, so a mess that set the face up before keeps working with no change to the mess; sounds picked by a hold before the swap move with their drum once (`FaceState.swapPicks`, pref `faceSwap1219`). The kick's head dip now follows the left nostril and right cheek. Nostrils: touch radius 4.5 to 6.4 units (2.02 times the area), moved to 41.5 and 58.5 across, 84.5 down so the mustache's middle keeps its room (nose tip loses about 6% of its area to them), drawn 1.42 times bigger with a darker hole. Eye octaves: a 6 unit tall upper lid box between brow and eye (`lid-l`/`lid-r`, the brow box now ends at 45, the eye box starts at 51) taps an octave up; a quick tap on the bag (the lower lid, `bag-l`/`bag-r`) an octave down, its one-second hold still picks the sound; -2 to +2 per eye, kept on the phone (`faceEyeOctL`/`faceEyeOctR`), a sounding eye moves at once, shown as +1 or -2 in Mono on a dark disc on the iris, nothing at 0 (a 0 on every iris read as clutter). Lids and bags now glow purple like the other grabbable parts, and flash on their tap. FAQ, PARITY and the Face flow updated.
- 2026-12-19 MM-P149 (Claude): the bank row lost its BANK word; Click and Count stack in one 54 dp column (`bank-stack`), Click on top, Count under it (reads COUNT, or 1 BAR, 2 BARS lit: the long "Count 1 bar" did not fit); the row lost its end padding and its gaps are 3 dp. With the side dock open at 360 dp the page is 298 dp wide (measured), which is what sets these sizes, each a 24 dp half key (`HalfKey` in PadsScreen.kt: 16 dp icon beside a 10 sp word, family colour, a yellow edge when on, no lamp). The worm takes the rest of the row; new w360 flow (`dec19BankWormAt360`, sidebar open) checks each bank is at least 44 dp wide. AuditTest's bar floor lets loop-click and loop-countin be 23.5 dp tall (Tyler's call); 44 wide still holds. The top bar's Click and Count on wide screens are unchanged.
- 2026-12-19 MM-P150 (Claude): a Face key (tag `face-key`) beside Beatbox under the pads opens the Face (`face.pick(true)`); the Face's Pads key comes back; Settings, Play tab shows unchanged. New icon ic_face.png (tools/icons/icons_face.py): the Face small, drawn pixel by pixel at 32 px because the pen-drawn version went to mud at that size. layout-face in Settings keeps no icon (its neighbours Pads and My Desk have none).
- 2026-12-19 MM-P151 (Claude): the Padiano header (shared by the Synth screen, the desk piece and the FannyPack) is two rows: swatch, name and the slim Notes / In key / Chords strip (`PickSlider(slim = true)`: 24 dp, icon beside word, the word alone when a stop is under 64 dp wide), then the octopus, Sing (moved down from the name line), Glide, Synth, XY, settings, close as tight 44 dp keys (Sing and Glide picture over word). When the key row would not fit (a synth pad in a pack at 360 dp with the sidebar open) the Synth key goes up beside the name. About 84 dp tall where it was about 170 (the octopus is 58 dp wide under 300 dp, gaps 3 dp); `dec19PadianoHeaderAt360` checks at most 122 dp, every key at least 43.5 dp wide and inside the Padiano. The Roll's NoteModeSwitch keeps its full height.
- 2026-12-19 MM-P152 (Claude): screwdriver and hammer (`Settings`) on the Padiano's settings key and the FX strip's Edit (`fx-edit`); the XY pad icon (`XY square`) on the Padiano's XY, the Edit tray's XY square (`menu-xy`) and the FannyPack's XY strip key (`packtray-xy`). Those four lines left design/no-icon.txt. Left alone: perform-edit (a ⋯ key) and console-edit (it reads Arrange), still listed.
- 2026-12-19 MM-P153 (Claude): read as two or three coloured drips per chord key (one per chord family) side by side, which is what the video shows. On the Padiano squares and chord slots each key now gets one drip and its stretch of the band one colour, the chord's first family (Home, then Moody, then Pull; `slimeRun(one = true)`). The Teeth's drool already drew one drip per chord key, so nothing changed there; pads and the key panel's legend keep a drip per family. NightStage2Test now expects one drip per chord; `dec19ChordDripsOnce` counts slots, squares and teeth. Second rows of chord slots still carry their own run of slime (one per row of keys, by design).
- 2026-12-19 XY hold (Claude, Tyler's extra): `XyHold.kt` (state.xyHold) plus `XyHoldKey` in XyUi.kt: a 30 dp Hold key (hand icon and HOLD) inside every XY's frame, bottom left: each pad's XY (Padiano, Perform, desk piece, the editor's try pad; one switch per pad) and the master XY (Perform Master, desk XY piece). It switches only on a tap that starts and ends on it within the touch slop; a glide from the XY over it stays the XY's, a slide that starts on it does nothing. Held, the lift calls `xyMove` with the setup's spring off, so sound and dot stay; Hold off lets them go as a lift would. Not saved. No change to notes held by the app's Hold (the XY plays no notes itself). `dec19XyHold` checks glide, slide, tap and the held lift.
- 2026-12-19 MM-P154 (Claude): the FM creature's eyes and drip are parts. Top stalk eye: the main modulator's ratio; the low head's two eyes (one part): a second ratio; the drip off the low jaw: the main modulator's decay, drawn 10 to 50 units long by its value. Each drags through Synth.RATIOS' 16 steps (the drip the whole decay range) and wears the MM-P133 glow. Which operators follows the algorithm (SynthObjects.kt fmEyes): Two stacks r2, r4, d2 (each stack's own modulator); One drives three r4, r2, d4 (its one modulator first, then the second carrier's pitch); every other algorithm r2, r3, d2 (operator 2 bends the carrier directly in all of them, operator 3 is the next one in the chain or the next sound layer; in Organ, all carriers, they are the second and third drawbars). Picked by how directly each operator bends a carrier, so the eye that moves the tone most is the biggest one. Eyes grew (top radius 9 to 13, low 8 and 6.5 to 12 and 8) with touch circles of 24, 22 and 16 units; the body's frame grew from 222 to 254 units tall so the drip can hang. The readout names the operator ("Ratio 2", "Decay 2") and gives a ratio's family (growl 0.5; piano 1, 2, 3, 4; bell 1.41, 1.5, 2.5, 3.5; metal 5 and up). The knobs for whatever the body now draws drop out from under it (bodyIds takes the patch); Attack 1 and Release 1 stay knobs.
- 2026-12-19 MM-P155 (Claude): the Wave worm's envelope grip (Env to pos) is a spiny fin standing on its back between x 60 and 150 (90 units wide, spines 22 to 68 tall), about twice the old tail's area; it leans forward for plus and back for minus (24 units at full), fills teal to its value and wears the glow. Its touch area is everything above the worm's back in that span. The tail stays as plain drawing; a touch there now moves Position (the body).
- 2026-12-19 MM-P156 (Claude): the String creature's belly fill is Body: the fill that sat at a fixed 15% teal now rises from empty to brim full in lime with Body (any drag on the creature left of its whiskers, as before). The sound hole is a plain dark hole; the glow follows the whole belly (strongest). Whiskers 6.6 units thick (were 4.4), their value line 4.5, their end knobs 7.5.
- 2026-12-19 MM-P157 (Claude): Snap. The mess keeps two switches, snapPitch and snapSpeed (mess keys "snapPitch"/"snapSpeed", written only when on; a file without them reads as off; Project() starts with pitch on, speed off). Every Snap key flips its kind's switch for the whole mess. Pitch: the wheel (SNAP word beside its range on both docks, "Snap to key" in its tray) lands on key notes while a finger holds it (Spring then goes home; Stay settles as before), and a synth's Semis (Analog osc 2) and Tune (Drum) land on the nearest interval whose note is in the key (ties go down), snapped when moved, so untouched presets keep their sound. Speed: every synth LFO Rate lands on 1/16, 1/8, 1/4, 1/2, 1, 2 or 4 bars at the mess's tempo; the engine's copy is re-snapped at every snapshot (Snap.lockRates), so it stays on the beat when the tempo changes while the mess keeps the knob as set; the readout says the beat length ("1/8"). Knobs get a small SNAP key under their value; body parts (the kit's Tune, the UFO's Rate) get one in the readout. Left out [Certain]: Repeat's speed has no Snap key because its rate is already only beat lengths (1/4 to 1/32, straight, triplet, dotted); the XY's free "Repeat roll" target was not touched (XY is not this area). Vibrato and LFO-to-pitch depths and Grain's pitch spray stay free (snapping a depth to key intervals would wipe out light vibrato in presets like Brass). MIDI pitch bend stays free (only a finger on the wheel snaps).
- 2026-12-19 Review fixes C, audio (Claude): a reopen spell keeps its 20 ms sleep once a reopen happened while voices sounded (`quickReopen` is no longer cleared at each open, only when a stream lands on the fast path or the output starts); no slow-path retries at all while a mic is open (MicWatch.open > 0, at open or after 10 s); at most one at-open retry while voices are sounding (`openRetries`, reset with the spell). Worst gap mid-play is now one 20 ms sleep plus one open. MicWatch counts with atomics.
- 2026-12-19 Review fixes C, echo guard (Claude): the learned lag and its onset tally are cleared in `resetCounts` (each time Beatbox starts listening) and when the output delay moves more than 15 ms from the one the lag was learned with (`ROUTE_NS`, checked each mic frame). The coupling learns a band only while the app's cell is 30 dB over the mic's noise floor in that band (a follower of the quietest frames that creeps up about half a dB a second), so room hiss can lift it to -30 dB at most; the saved `beatEcho` is capped at +6 dB (live cap still +12). Engine tests: hiss 17 dB over a quiet app leaves the coupling alone, 11 dB saves as 6, a 2 ms drift keeps the lag and a 40 ms jump drops it.
- 2026-12-19 Review fixes C, takes (Claude): a redo running when its take is tossed keeps nothing (`Fam.gone`, set by `sweep`; checked on the worker and again on the main thread, which removes the new sound); a keep that fails part way deletes its folder; a take folder with no meta.txt is deleted at start.
- 2026-12-19 Review fixes C, XY (Claude): the Hold key has no touch handling; the XY under it owns every touch (`holdOrXy`, `HoldZone` in root coordinates): a touch that starts on the key and passes touch slop plays the XY from there, a clean tap switches Hold. Padiano and pad circle-gesture spheres lift through `XyHold.lift` (with the sphere's note), so Hold keeps them too.
- 2026-12-19 Review fixes C, Padiano (Claude): when the key row still does not fit (any pad at 360 dp with the side dock open), the close key moves up beside the name like the synth key, so it keeps 44 dp. Today no Padiano shows its close key (the grid, desk and Synth tab all pass close = false), so the squeeze could not happen yet; the 360 dp check measures it wherever it shows. The settings key and the FannyPack's Edit wear the Screwdriver icon, so only Menu shows the Settings gear (CI 403, IconRulesTest).
- 2026-12-19 Review fixes C, Face (Claude): the Face key and the Face's Pads key switch for now only (`FaceState.show`); Settings keeps its own pick (`saved`). The upper eyelid zone is 8 units tall (43 to 51; the brow gives up 43 to 45) and fires on a clean lift, like the bag. The nose tip is tried before the nostrils, so it wins where they overlap. The left cheek wears a small inked hi-hat (two brass cymbals on a stand) whose top cymbal lifts with a yellow shimmer on a hit; the nose tip wears a brass drum rim with six lugs, flashed yellow on a hit. "Eye bag" everywhere (FAQ, guide, comments).
- 2026-12-19 Review fixes C, words (Claude): the count-in reads Count, Count 1, Count 2 everywhere (`countKeyLabel`, now used by Play's bank stack too). Live strip: Rec pool / Rec pedals / Rec vox, Count, Clean, Dry room, with "next takes" under Clean and Dry room; the pool's line may wrap to two. Snap: one `SnapKey`, the word Snap (dock, wheel tray, body readouts); on the Synth tab a pitch or speed knob shows a lit Snap mark and its Snap key is in the card a hold opens (CI 403 design check: no extra key per knob); the Analog Full view's readout starts on the cutoff, so the Rate's Snap key shows once the UFO is touched. Synth Full's octave is the octopus (as on the Padiano) instead of the Oct- / Oct+ pair; Synth Full is at 11 controls by the design check, so the 13 allowance in design/exceptions.txt is no longer used (left in place for the lead). FM tone words come from the operator's ratio against the operator it bends (`Synth.toneWord`); FAQ titles name the top eye, low eye and jaw drip. Hear yourself live folds again with a chevron line on top (`liveFoldShut`). FAQ: bank-stack and tray-wheel-snap moved above their families; new lines doc-take, live-next, live-fold-close.
- 2026-12-19 Review fixes C, Click and Count (Claude): the stacked half keys are sized in real dp (54 wide, 24 tall), so they keep the floor at 70 percent view (CI 403 audit: 38 x 17 real dp); at 100 percent nothing moves.
- 2026-12-19 Tyler, 6:26 PM, on the Dec 19 proposals doc: "Approving all" (MM-P147 to MM-P160, as written).
- 2026-12-19 Tyler, 6:53 PM: "XY needs a hold option. Inside the frame ideally, bottom left, works on click only so gliding over it doesnt trigger." Built with the Dec 19 cards: a Hold key inside every XY frame, bottom left, tap only.
- 2026-12-19 Tyler, 6:40 PM: asked for proposals on swipe marks (Undo first) and folding sheets: MM-P161 to P164 written, waiting on his answer.
- 2026-12-19 Tyler, the Face: "swap the hihat to the face's left cheek and the snare to nose tip. Enlarge nostrils for
  easier striking. Need to add octave shifting for the eyes." Reading taken [Likely]: left cheek is the hi-hat, the
  nose tip the snare, and the left cheek's kick moves to the left nostril (the snare's old place); right cheek and right
  nostril stay. Eyes: tap the upper lid for an octave up, the lower lid for down, -2 to +2.
- 2026-12-18 Tyler, 11:52 PM, on the Dec 18 proposals doc (MM-P113 to P146): "Love literally every other proposal...
  Everything else looks amazing", so all 34 cards are accepted as written, P130's four replacement pads included
  (Analog bass, Glass Harp, a shaker, Singing Bowl) and P143's four ideas (brows, beard, ears, hair). P134 and P136
  are built on their stated readings (bank beads; song-lane creatures). P116 has no robot monster pictures yet: built
  darker in his pen style, the pictures to refine it when they come.
- 2026-12-18 Tyler, the Face additions: the leftmost tooth of each row is a silver filling that toggles Hold for that
  row (off by default); a small robotic device beside each eye toggles Hold for that eye's voice (on by default); a
  mind-control rig coming out of the forehead is Rec and a second head device is Play (the app's own Rec and Play,
  "if you already had a built in record, play setup, that's okay"). The Frankenstein neck posts are not built ("let's
  skip the Frankenstein posts"). The right ear's slide repitches only its own 5 s mic snippet, not the song.
- 2026-12-18 Tyler asked for many agents; built by six agents split by area (pedals and Vox, kids mode, play screen,
  Face and Teeth, sing and beatbox, Live tab), not more, because most cards touch AppState.kt and the same screens.
- 2026-12-19 Review fixes A (Claude): the live mic's sum is soft-clipped after the master (Engine.render), since it lands after the limiter and the tap copy; the Unplay copy stays mic-free.
- 2026-12-19 Review fixes A (Claude): LiveRig runs its own Pedals.Board, so all twelve pedals and the presets play live; Vox plays live too, the Throat on a 25 ms running shifter (Pull, Speed, Shift; pitch read every 8 ms), looser than on a take, and the live panel says so. Order: Throat, pedals, Mouth, Lungs, Breath, Skull. LiveRig.attach starts a reopened mic fresh (primed, last sample, every tail). guide.json's "plays your mic through the pedals" stays true.
- 2026-12-19 Review fixes A (Claude): Pool Rec with Hear me live on records the live mic (live play stays on), lined up sample for sample against the engine's copy (LiveRig.captureTapOffset, set each block from Engine's tap count) plus the measured round trip. AppState.stopAnyTake ends a live take or the Bench take; used on every tap-again-to-stop path (pads, auto sample, record to pad, pool, stations, Face ear, kids ghosts, leaving Kids mode).
- 2026-12-19 Review fixes A (Claude): mic handoffs: Android MouthMic.stop waits up to 250 ms for its reader to let go (start waits too); the tuner stops before Sing, Beatbox, the delay test, live play, Mouth control and every take open the mic (live play used to leave the tuner's mic running). mmaudio.c: only the reader moves the input ring's read position; a reader more than IRING-4096 behind jumps to the newest half ring.
- 2026-12-19 Review fixes A (Claude): Beatbox: a retrain keeps the old takes until the fifth new one (cancel keeps them); training noises play the pad as a preview (AppState.preview), never recorded; the pad picker goes by name, then type including SoundTypes guesses (clap takes the second snare-type pad); an unsure hit plays nothing but its best guess ("kick?", DrumModel.classify out[2], DrumEar.outBest) shows on the Beatbox key for 0.7 s.
- 2026-12-19 Review fixes A (Claude): Sing shows a level sliver with the gate as a tick, and after 2 s under the gate says "Too quiet: sing louder or get closer". The tuner reads the live stream (the rig's dry ear, averaged down to a third of the rate) while live play is on; otherwise it says "Tuner waits: <who> has the mic." One busy line everywhere: "The mic is busy: <who> has it. Stop that first." (AppState.micHolder/micBusy), kids ghosts included.
- 2026-12-19 Review fixes A (Claude): one beat light: the pool's BigClick stays, BeatUi's unused BigBeat and ClickKeys and their four FAQ lines are gone; the count key reads Count off / Count 1 bar / Count 2 bars on Play, the top bar and the pool (countKeyLabel). Clean reads "Clean (Unplay)". Station Send goes to the first empty pad (shown on the key), a Pad key steps on, a full pad says Send replaces it. A preset with no take plays on a 4 s library phrase (BW Porch Pluck for pedals, BW Voice-ish for Vox). Vox presets: Robot grit .9, no Skull, vowel .6; Mumble rap Speed .8, Lungs .9; Bedroom lo-fi tone .15, Skull .4.
- 2026-12-19 Review fixes B, Face (Claude): a quick tap (under 250 ms, no slide) on a held, sounding eye stops it and its lid shuts for 0.15 s; a longer still touch moves the note there (Hold stays on by default). The eye spans one octave, root to root (was two octaves, about 3.7 dp a note). While the loop plays, each new step's recorded hits feed the same reactions as a finger (cheek blush, nostril flare, nose, strands, and a recorded note sinks the tooth with that note name for 0.18 s); the face blinks every 3 to 6 s while on screen (a coroutine delay, no redraw between blinks; off in the tests). Hair strand 2 "Riser" is Hydraulic Sigh reversed (the library has no riser; Servo Whine was cut). A kick on either cheek puffs the blush 4 units (was 1.5) and dips the head 1 unit over 0.22 s. A Pads key sits in the face's bottom left corner (empty there beside the beard); the bottom dock's Hold (and the side dock's, which reads Teeth) holds both tooth rows while the Face shows, since face notes never used the pads' Hold. Lip hold areas are now the mouth's corners, 10 by 16 units each (upper: 9 to 25 and 75 to 91 across, 91 to 101 down; lower: 8 to 24 and 76 to 92 across, 116 to 126 down), plus the old thin strips along the lips; the eye bags reach down to 74.5 (10 units). Nothing that plays lost area except a corner sliver of each cheek under the bags.
- 2026-12-19 Review fixes B, kids songs (Claude): song 2 "Hum a tune" uses the ghosts song 1 opens: Tap the ghosts, Tap a ghost and sing! (rings the first empty ghost, or ghost 1's red dot when all are full), Drag your ghost onto the keys (done when a ghost is on the Padiano), Play the keys: that's you singing!, then record. A drag step (TutStep `drag`, the start tag) loops a dashed ghost hand from the creature to the target every 1.2 s with a dashed path behind it. The Press Stop, Press Play steps are gone from all four songs: a song ends on its recording and plays by itself under the star sticker. New lines have no voice clips, so they show as text. Re-recording a ghost no longer deletes the old take while any shelf file (kids/shelf-0..4.json) or an Undo step still names it (AppState.undoUses); such takes stay on the phone until Leave and clear.
- 2026-12-19 Review fixes B, FAQ and layout (Claude): `*-chips` is back as the last chips line (LFO feel, type, wave, loop side, step view had lost their help); exact lines for live, pool, pool-bars, pool-via, vox-screen, vox-what, pedals-take, vox-take, pedals-take-hint, vox-take-hint and face-pads; every tag added since 21b2263 now has an answer. The speed guide's tabs line names Live (no voice until it is re-voiced). The Sing key moved from the Padiano's row of keys (gear and close squeezed at 360 dp) to the name's line, which has the room; GlideRow stays empty. Pedal boxes got the animal splice in the same ink (LiveInk.kt critterLegs and critterParts): six little jointed roach legs with shin spines under each box, two long roach antennae off the lid, and the jack cable grown into a ringed rat's tail tapering to a point, bent per pedal by its seed.
- 2026-12-19 Build 396 tests (Claude): UnplayTest checks the MM-P122 line ("Unplay took out the beat"); HuntTest reads the card level from the card data since MM-P129 hid the shelf; CardShelfTest's lone shelf reads the mess version like PadsScreen, so a new pick redraws it.
- 2026-12-19 Build 396 tests (Claude): app fix, the Live tab's take strip and Vox redraw loop (frameTick) now also ends when the take has played out (playPos < 0), not only when the app's tick clears `playing`; tests run without the tick, so dec18LiveTab never went idle.
- 2026-12-19 Build 396 tests (Claude): app fix, the MM-P145 Beatbox key moved from the bank row to under the pads, right above its card; in the bank row it squeezed the bank numbers to 22 dp with the dock open (the build 80 bug). guide.json still says "Beatbox key by the bank numbers": the lead should change it to "under the pads".
- 2026-12-19 Build 396 tests (Claude): Sing on the Padiano's name line, the identical change the Face review fix made (so the merge is clean); this fixed synthHoldPadianoPatternsAndMouth and NightStage1's gear height.
- 2026-12-19 Build 396 tests (Claude): BigTest follows the cards: the taller MM-P132 dock scrolls to RPT first; the Teeth drool count is read after the screenshot draws; the Face's three-finger check stops the clock, since a second's hold on the cheek or nose opens its picker and its scrim took the eye's touch; design/exceptions.txt allows 13 controls on Synth: full for the Sing key.
- 2026-12-19 Open question for Tyler (Claude): a Face hold opens a sound picker even while other fingers are playing; a drummer holding a cheek with two hands busy would get a picker mid-song. Maybe arm the hold only when it is the only finger down.
- 2026-12-19 MM-P142 (Claude): Teeth is a switch in Padiano settings (pset-teeth, kept on the phone as padTeeth, off by default) that only changes the drawing, so every hit area stays the Padiano's own and it works on Keys and Squares everywhere a Padiano shows (Play, Synth, packs, desk). Keys: naturals are front teeth in a gum of the skin's pink, sharps smaller fangs drawn inside the black keys' top 60% (where they are hit); with 2 or 3 rows the top row hangs from an upper gum and the rows under it stand up from a lower one, the dark sticker between them is the mouth gap. Squares: molars seen from above, a sharp is a fang's single point. Root gold, out of key (In key off) chipped grey, chord tones keep the pink ring and get drool (Squares: drool tinted by the chord families where the slime ran, so that information stays). A press sinks the tooth about 14% with a 0.32 s wobble and a white enamel spark; the "click" is drawn, not a sound, so it never lands in the music. Chord-set slots (named boxes) keep their own look. Files: ui/Teeth.kt, three hook lines in PerformPanels.kt (NoteLook went from private to internal).
- 2026-12-19 MM-P143 (Claude): the Face, a third choice in Settings, Play tab shows (Pads, My Desk, Face). One canvas in the pen style laid out in 102 by 154 units (FaceLayout), about 3.7 dp a unit on the Fold cover, so a tooth is about 26 dp and a gadget 40 dp. Everything reuses existing parts: drums and one-shots are pad hits, teeth and eyes synth notes, the left brow the master Mud filter (xy), the right brow the Echo throw (fxPress/fxSlide), the mustache middle the pitch bend (engine.mod T_PITCH, the wheel's range) on both tooth pads, so Rec records the face like any pad. Its 14 sounds go on free pads from 64 down to 17 (never bank 1) the first time the face shows in a mess; a sound the mess already has plays from its own pad. FM lead is FM Brass made mono with a little glide and vibrato (no FM lead preset existed); the reverse cymbal is Garage Wash with Reverse set when the face adds it. Teeth: one per note of the key from the root (an octave and its top root, at most 9), gold root. Mustache halves are an octave down or up while pressed (the card said press). Eyes: x is the eye's own pad filter, y the pitch over two octaves of key notes, moved with noteMod so it glides note to note and never lands off the key. Brows and bend spring back on the lift. Beard: six strings, each one crossed (down or up) plays the next note of the chord of the last upper tooth (the chord mode's chord, a triad when Chords is off). Ears: the left records through the app's own Record onto a pad (Unplay and the trim setting apply), stopped on the lift or at 5 s; the right plays it, a slide repitches only that snippet by up to an octave. Hair: a touch or a swipe across fires each strand. Reactions: cheeks blush, nostrils flare, the nose squashes, strands sway, pupils follow any finger, the lower jaw drops 2.4 units while teeth play. Holding a cheek, nostril, nose, strand, lip (teeth) or eye bag (eyes) for 1 s opens a picker of every pad's sound and synth plus Its own (a hold on a tooth or pupil is playing, so those two use the lip and bag). Glow on grabbable parts: thin outlines, pulsing for 4 s after the face opens or a finger lifts, then steady, bright while held, so an idle face draws nothing; the frame clock runs only after a touch, and at 30 a second while Rec or Play is on (for the rig's light and the crank). Leaving the face lets every held face note go.
- 2026-12-19 MM-P143 Tyler's additions (Claude): silver filling at the left of each tooth row toggles Hold for that row only (off by default, faceHoldUp/faceHoldLow), held teeth stay pushed in with a yellow ring and a second tap on one lets it go; a brass loupe (left) and a servo box (right) beside the eyes toggle each eye's Hold (on by default, faceHoldEyeL/R), with Hold on the eye keeps sounding at the last pupil place; a bolted plate with electrodes, wires into the scalp and an antenna dish on the forehead is the app's Rec (red light pulses while on); a brass valve with a glass dome and a crank on the left temple is the app's Play (dome glows, crank turns with the step). No neck posts. Not built: the card's "later from the Live section" entry (the Live tab is another agent's), per-feature sound memory per mess (picks are kept on the phone by sound key, so a pick follows its sound if the pad moves and falls back to the face's own sound when it is gone).
# Pedals agent notes (Dec 18 build), for DESIGN.md

- 2026-12-19 MM-P113 (Claude): Rec in the Pedal Station and Vox keeps a take in the station (LiveRoom `Take`), dry after Unplay: a waveform strip with Play (runs the take through the pedals or organs as they are set now, yellow playhead), Send to pad n (bakes it, "Pedal take n" / "Vox take n", into Your Workbench and onto the picked pad) and Drop. A new take plays once by itself. The take is kept in memory only (gone when the app closes). Commit 0fc4cb3 (shared with P140), screen in ec02143.
- 2026-12-19 MM-P114 (Claude): the tuner holds: middle value of the last 0.33 s of readings, octave slips folded back, a new note shows after 0.16 s, needle glides about a quarter of the way per 20 ms reading, the last note stays up dimmed ("held") after the string dies. Own pitch reader (core Tuner.kt, McLeod square difference, 128 ms window, down to 30 Hz) fed raw mic samples through the new `MouthIn.listen` (Android MouthMic passes them; iPhone and web fall back to holding MouthTracker's hz, so no low E there). Engine test: held E2 one note for 3 s with the needle inside 2 cents, bass low E (41 Hz) reads E1, a plucked A keeps A2 through its decay. A440 fixed.
- 2026-12-19 MM-P115 (Claude): a slotted screw (the close key is cross-head) under every pedal and beside every Vox organ's label opens its knobs in one tap; the hold still works. Knob panels gained the one-line job and an On key.
- 2026-12-19 MM-P116 (Claude): pedals redrawn as robot monsters in a shaky pen (ui/LiveInk.kt): dark painted metal in the skin colour, a lid and side wall for depth, rivets, scratches, a jack cable, glowing knob-eye sockets with slit pupils under bolted brows, a fang grille with a glow, per-pedal horns, antenna, spikes, dish ear, tusks or a bolt; layout unchanged. No robot monster pictures were found, so it is drawn from the style alone; swap in details when Tyler shares them.
- 2026-12-19 MM-P117 (Claude): Verb (room, spring, shimmer), Chorus, Tremolo (synced: 1/2, 1/4, 1/8 triplet, 1/8, 1/16), Octave (two-head shifter at half speed, smoothed), Crush, Synth (follows the played pitch through MouthTracker; saw, square, sub, fifths). The board became `Pedals.Board`, a running chain that makes all its memory when built and allocates nothing in `process`, so P119 can run it on the mic. Two rows of six at 470 dp and wider; on a phone three rows of four, because six across a 369 dp Fold cover made each pedal about 55 dp. Chain order Squash, Octave, Synth, Drive, Fuzz, Wah, Crush, Chorus, Tremolo, Delay, Verb. Engine tests: each changes a take, block-by-block equals one pass, Octave adds 55 Hz, Synth plays 110 Hz on a 110 Hz note, Verb rings on.
- 2026-12-19 MM-P118 (Claude): ten presets: Funk clean (Chili Peppers), Dry slapback (Cake), Grunge wall (Nirvana), Doom fuzz (Black Sabbath), Shoegaze haze (My Bloody Valentine), Surf spring (Dick Dale), Lo-fi tape (bedroom pop), Wah funk (70s funk), Octave bass (Jack White), Synth lead (synth solo). Brackets say the aim, not a copy. Save mine ("Mine n", hold to delete); the key shows the name with a star once a knob moves. Loading leaves the Tuner as it was and replays the kept take.
- 2026-12-19 MM-P120 (Claude): Vox redrawn dark (stained page, bone-white shaky ink, skull sutures and sockets, ribs, spine, neck veins, bronchi). Each organ has a label with its job and a screw, joined by a dotted leader. While a take plays or the mic records: lungs swell with level, mouth opens, breath drifts, skull ripples by its Mix, the Throat glows and shows the note of the key it pulls to (`Vox.noteTrack`, 50 ms). Knobs sit beside the body at 600 dp and wider, under it on a phone. Nothing moves when idle (no constant redraw).
- 2026-12-19 MM-P121 (Claude): Throat Shift knob (down an octave / off / up an octave). Ten presets: Mumble rap, Choir hall, Radio DJ, Robot, Demon, Chipmunk, Whisper, Arena shout, Bedroom lo-fi, Cave preacher. A Vox preset resets the organs it leaves out to defaults so Shift never stays down. Engine test: 330 Hz goes to 165 and 660. Robot is a hard snap to the key plus grit, not a ring modulator.
- 2026-12-19 MM-P122 (Claude): every mic take gets one line on what Unplay did ("Unplay took out the beat (14 dB).", app was quiet, beat barely reached the mic, or Unplay off): in the message, on the station's take strip, on the Sample sheet (last 80 kept, prefs `takeLines`). A Clean switch beside every Rec in the Live tab is the same Unplay setting. The web still has no Unplay.
- 2026-12-19 MM-P140 (Claude): a Live tab between Sounds and Bail (new pixel icon ic_live: a stage mic and an on-air lamp); Pool, Pedals and Vox on a slider at the top; the Pedal Station and Vox left the top menu (their overlays are gone). The pool: 1, 2 or 4 bars, through Pedals, Vox or Dry, the app's count-in, Clean, a big visual click (four beat lamps, beat one big and red, bars under, the count-in as a big number). Rec grows the loop if needed, plays from the top with the count-in, records untrimmed, and the engine marks in its own played copy where step 0 landed (`Engine.tapMarkAt`, 3 lines); the take is lined up by Unplay's delay (or `LiveRoom.measuredDelayMs`, else a guessed 120 ms), cut to the bars, effects tails folded round, kept with its bars and tempo, and put on the first empty pad with step 1 on. Left out: live monitoring (P119). `LiveMonitorHook` (ui/LiveMonitorHook.kt) is the empty place for P119's delay test and switch; P119 should also set `liveRoom.measuredDelayMs`. Untested on a phone: the pool's alignment depends on Unplay finding the beat in the take (speaker) or a real delay number (headphones).
- 2026-12-19 MM-P144 (Claude): Sing key on every Padiano header, beside Glide. SingEar (core) turns MouthTracker's 8 ms pitch and level into notes: three windows within a semitone start a note, stamped where the voice first came over the gate; it ends on quiet (2 windows), 64 ms with no pitch, a dip of 9 dB and a 7 dB rise ("do do do" makes three notes), or a new key note held 4 windows; snapped to the mess's key, the playing note kept within 0.65 semitone. Velocity from -50 to -10 dB. Rec writes notes where they were sung: MouthMic now reads AudioRecord timestamps and the engine got downAt/upAt (sound now, Rec at the sung time). The tuner's pitch reader capped its match share at 1 (a sung G4 with vibrato used to read as C2). Engine test: a sung C, E, G with vibrato, 30 cents off, comes out C4 E4 G4 within 10 ms of where each was sung; "do do do" is three notes. Left out: the sung note does not light the Padiano key (the line over the keys names it instead); Chords and Hold do not apply to sung notes.
- 2026-12-19 MM-P145 (Claude): Beatbox key by the bank numbers opens a card under the pads: a pen-drawn mouth that snaps on each hit, Listen, and Kick, Snare, Hi-hat (plus Clap and Other) rows with Train (five noises), a per-drum score and the pad it plays. DrumEar (core) finds onsets (4 ms slices, 9 dB over the 12 ms before, 70 ms apart) and measures 50 ms: low share under 200 Hz, log centre, spectral flatness, share over 3 kHz, end-to-start level. DrumModel is nearest neighbour per drum on spread-scaled measures; it names a hit only when the best drum is 15% nearer than the next and within 3 times the usual take-to-take distance, else nothing plays. Leave-one-out accuracy shows after training. Kept on the phone (beatTakes, beatPads). Engine test: 5 synthetic takes each, 30 new hits 30 of 30 right; a whistle plays nothing. Real voices will be harder [Likely]: Tyler's own test is the real one.
- 2026-12-19 MM-P119 (Claude): delay test and Hear me live, a panel at the top of the Pedal Station (where the monitor note was) until the Live tab takes it. The live mic is an AAudio input stream (mmaudio.c NativeIn, VOICE_PERFORMANCE preset on Android 10 and up) read by the engine right before each block, so no extra thread. The test adds the mic's age from AAudio's input timestamp, the samples waiting at each block, and AudioOut's output timestamp delay; under 30 ms on wired or USB headphones, the switch opens. LiveRig (core) streams copies of Squash, Drive, Fuzz, Wah, Delay and Vox's Mouth, Lungs, Breath, Skull; the Throat and any pedal added later play on takes only and are named under the meter. A fast mic clock is trimmed, a slow one fades over the gap (counted). Rec in the Pedal Station or Vox while live keeps the dry live mic as the take. Headphones out or Bluetooth stops it. Not yet: iPhone and web (Platform.liveMic is null there), and nobody has heard it on a phone, so the "a minute with no crackle" half of done-when waits on Tyler.
- 2026-12-19 MM-P123 (Claude): the kids Music jar is eight melodic synths in pairs, leads and bells on the top row (Wavetable Sweep lead, Analog Sync lead, FM Bell, Analog Glass bell), basses and pads on the bottom (Analog Mono bass, FM bass, Analog Warm pad, Wavetable Vowel pad), each preset forced to Poly so the chord keys sound three notes. Synths rather than samples so each Music creature has a body for P128. Basses drawn as a low heavy block with a toothy jaw and stumpy legs, pads in a see-through cloud with sleepy eyes, leads with a horn, bells as bells; the board's style is otherwise untouched. The laser zap and drip moved to Silly in place of the gulp and the snore (Silly stays eight). An existing kids' mess is upgraded once when it opens (hits follow each pad). Drums unchanged, as the card says.
- 2026-12-19 MM-P124 (Claude): slide a creature 30 dp and it lifts off (its hit is taken back) and follows the finger; over the keys row it lands if it is a Music creature or a ghost with a sound, otherwise it shakes three times and flies home. The keys' head (left of the keys, above the chord key) shows what they play; kept on the phone as kidsPiano. A new kids' mess no longer puts bw-porch-pluck on the keys; old messes keep it on bank 4 pad 1 so their notes still play.
- 2026-12-19 MM-P125 (Claude): the Repeat key is gone; a Ghosts key in its place shows eight ghosts (bank 4, pads 9 to 16). Tap an empty ghost: up to 5 s through the same mic path as a pad recording (a tap while the mic is busy elsewhere does nothing, as the voice pad does; Mouth control is switched off by the mic as everywhere), quiet cut off both ends with the Workbench's trimSilence, then cut to 5 s, kept as a kind "kid" take (cleared with Kids mode). A ring counts down; a tap stops sooner. A live ghost has a small red dot to listen again. Opened by the first song.
- 2026-12-19 MM-P126 (Claude): the FX jar (fourth jar, opened by the third song): Echo, Robot (ring mod), Underwater (the mix XY filter at 0.16, 0.8; high pass put back after if it was set), Tape stop, Wobble (gate), Giant (octave down), each at full amount on the whole mix while held, straight to the engine so the grown-up throw settings (targets, pins) do not change them. Nothing is recorded into the loop (throws are not, either).
- 2026-12-19 MM-P127 (Claude): the FAQ guy key opens a start screen with his face (120 dp), four songs on a dashed path and a shelf. Songs are lessons on the kids' own mess, so one song grows across all four: 1 Boom beat, 2 Hum a tune (drag a creature onto the keys), 3 Big chords, 4 The whole song (hold an FX creature). Each first finish opens ghosts, chord key, FX jar, synth creatures in that order, shows a star sticker with the new thing glowing, and the new thing glows on the board until touched. Locked things are not drawn. Songs are kept as kids/shelf-N.json; playing one keeps the board's mess as kids/shelf-back.json. Progress in prefs (kidsSongs, kidsAllOpen, kidsFresh), survives a restart; installs that used Kids mode before keep the chord key (no takeaway). Grown-ups' card gains "Open everything in Kids mode". Leave and clear starts the songs over. Only four step lines are voiced today (Press Stop, Press Play, Tap a few pads, Play a few keys, all existing clips); the other short lines ("Tap the drum jar.", "Drag a creature down onto the keys.", "Tap the chord key.", "Hold a big key: three notes at once!", "Tap the FX jar.", "Hold a creature: the whole song changes!", "Tap the music jar.", "Tap the big red key, then play! It records four bars.") need What the FAQ clips (tools/voice) before a non-reader can follow every step by ear; the yellow ring shows the spot meanwhile. No stickers book or rewards beyond the unlocks (the card's "stickers and a song shelf": one star per song, on the path and the card).
- 2026-12-19 MM-P128 (Claude): after the fourth song the keys' head glows; a tap opens the synth the keys play, full size in the pad area, drawn by SynthObjects.kt SynthBody exactly as on the Synth tab (not restyled), with arrows stepping through the Music creatures and an X. Left out: the card's "2 or 3 big glowing parts, not all of the adult parts": the body composable shows all its parts and is owned by the play agent; a kids view with fewer parts needs a parameter on SynthBody (P133's glow comes from the play agent's work).
- 2026-12-19 MM-P131 (Claude): Hold's picture (sidebar key, dock key, everywhere the "Hold" icon shows) is now an open hand, palm up, coming out of a purple sleeve, with a big ink note resting on the palm (tools/icons/icons_dec19.py writes ic_hold.png). Tyler accepted the hand over the paperclip. FAQ line updated.
- 2026-12-19 MM-P129 (Claude): the Card Shelf under the pads and its Settings switch ("Sound card under the pads") are hidden behind one constant, CARD_SHELF_SHOWN = false in ui/CardShelf.kt. Cards are still measured and kept (the Hunt and aRPGio use them), and the shelf code stays and is still tested on its own (CardShelfTest). A less cute redesign comes back to Tyler as a proposal before the shelf returns. Reverses the Play part of MM-P76.
- 2026-12-19 MM-P130 (Claude): in a new mess only, pad 11 Hydraulic Sigh became a shaker and pad 12 Garage Bass an analog synth bass (both the app's own Analog synth, so nothing downloads: no shaker is bundled), pad 13 Garage Stab became Glass Harp and pad 16 Servo Whine Singing Bowl. The bass is the existing "Mono bass" preset (C, the new mess's root, and in key on its Padiano); the shaker is a new Analog preset "Shaker" (noise through the high filter at 6.5 kHz, 12 ms attack, 90 ms decay). STARTER_BANK entries written "synth:<kind>/<preset>" become a fresh copy under the mess's next synth key (Project.starterSynth); tools/web-pack.py skips them. Saved messes do not change; the four sounds stay in the library. Engine tests check the four swaps, a save round trip and that the shaker is a short bright hiss.
- 2026-12-19 MM-P132 (Claude): the sidebar's Pad/All, Spring/Stay and padlock pictures ask for 40 dp (34 dp beside a sideways slider) instead of 24 and 34; the whole-pixel snap had taken the 24 dp ones down to 15 dp on a 2.6x phone. The padlock key grew from 46 to 52 dp tall to hold it. Words under the pictures stay 9 sp. BigTest checks each fills at least 70% of its key. Hold, Rec and Mouth keep the shared key's own icon size (their keys are the app-wide Btn).
- 2026-12-19 MM-P133 (Claude): every draggable part of every synth body (and of the Analog Full view's Mouth, Eye, Letter, Mouth 2, Cauldron and Letter 2) wears a ring outline in its readout colour, drawn on its own layer outside the part so it never covers the drawing or the value colour. Idle it pulses 4 times (0.65 s up, 0.95 s down), then rests at a steady glow (alpha .42, .62 for the strong ones) so a still screen stops drawing (the app's idle rule); held, it lights up full. Strongest: FM neck, Pluck sound hole, worm body. Bodies draw only their own frame, so each fills the width (beast 294, FM 306, Pluck 280 of 320 units). FM: mouths at .9 and .8 (were .8, .68), neck 44 thick (was 36) with a seam and stitches, stalk eyes, lip bristles, a drip. Worm: 46 thick (was 34), legs, bristles, spots, bigger head (38 by 35), a jaw biting the Letter, slime drip. Pluck: bigger body, neck and tuning-peg horns, feet, teeth, rosette, whiskers spread 40 to 176 (were 60 to 152) and 4.4 thick (were 3.2). The Kit is unchanged except its glows. The Full view's UFO saucer and its four beams glow too (a beam at zero depth still shows its line).
- 2026-12-19 MM-P141 (Claude): the visual click: while the loop plays (or any count-in counts) the picked pad's rim flashes on every beat (yellow, 4 dp) and cream and thicker (6 dp) on a bar's first, falling off over three quarters of a beat; Settings "Visual click" (on out of the box). Only the picked pad redraws. The count-in (Count off, 1 bar, 2 bars, the same setting as before, default 1) now also counts in every mic take: pad takes, Pedal Station and Vox takes (all go through AppState.startMic), not Kids mode or Auto sample. Loop stopped: a new engine command Engine.countIn(steps) clicks the bars on its own (the loop never starts, isPlaying stays false, a pause keeps its place) and the mic opens on the downbeat after. Loop playing: the take waits for the bar line after the count (a start in a bar's second half adds a bar). The pad shows the beats left, a yellow banner over every page and sheet says COUNT-IN n (tap stops), and a second press stops it. A counted take keeps its front (no front trim) and is cut to whole beats at the tempo it was played at (Beat.fitTake), so it lands in time and follows the tempo like a loop. For the Live tab (pedals agent): ui/BeatUi.kt `BigBeat(state)` (a big beat light with the count) and `ClickKeys(state)` (Click, Flash, Count-in keys), and `state.beat.countIn(pad) { start }` counts in any other recording. Engine tests cover the count on its own. Mic start timing on a real phone is [Guessing]: it opens when the screen sees the count end, about one frame after the downbeat is due.
- 2026-12-19 MM-P134 (Claude): the bank earthworm (Play, Steps, Roll, Mixer: one creature, so all four changed together) is one joined body 44 dp tall (was 38), split into four bands by thin light lines; no inked rings or bumps. Picked band: purple streaks with a cream edge round its own stretch and a cream number; loaded banks keep freckles, muted ones dim and red cross. Taps and holds unchanged. [Guessing] stays from the card: if Tyler meant another row, say which.
- 2026-12-19 MM-P135 (Claude): loop key swipes are up + bar, down - bar, left 2x, right clone into the next loop and move there (replaces its notes, Undo brings them back; while playing on Wait the move lands at the bar line; on H it says it is the last loop). The strip's key is 84 dp tall, at least 250 dp wide, with 13 to 17 sp bright words and arrows on each edge, and always reads "N BARS · WAIT" or "· NOW"; a tap on it switches Now and Wait (top bar key: tap still opens the strip). Removed: the old left swipe (Now/Wait) and hold-then-swipe clone (Clone to key and its picker stay). The Speed guide's loop line changed, so its recorded voice clip no longer matches: that line shows as text until it is voiced again.
- 2026-12-19 MM-P146 (Claude): Wait or Now now lives in the mess (`wait` boolean in the file, MESS-FORMAT updated). New messes write true (Wait). Older messes have no key and use the app's last setting, as before. The setting pref is still updated on every switch, as the fallback.
- 2026-12-19 MM-P136 (Claude): the inchworm (bars, on Steps, Roll and the loop strip) is 60 dp tall (was 50) and shows each bar's four beats as four belly plates, inked where the beat has a hit or note, instead of 16 tiny step dots; bar numbers 14 sp black. The caterpillar (loops) is 62 dp (was 54) with two bristles per segment. The song lane itself has no creatures; "these guys" read as the loop strip's creatures.
- 2026-12-19 MM-P137 (Claude): a pad whose sound is "Mic take N" shows a small drawn mic and "N"; "Pedal take N" and "Vox take N" show the mic and "PEDAL N" / "VOX N". A short name you gave wins. Full name stays in Sounds. No pixel mic icon existed, so it is a pen drawing (MicGlyph); a pixel one could replace it.
- 2026-12-19 MM-P138 (Claude): on pads the fingerprint is the pad's whole bottom 8 dp band, clipped to its corners: band tinted with the length colour (red short to green long), a solid bar inside as long as the sound is long (14% to 70% of the width), placed low left to high right. Mixer and Sounds rows keep the bar, 6 dp tall (was 4). Hidden while the pad's FannyPack is open (that edge lights yellow).
- 2026-12-19 MM-P139 (Claude): core TypeGuess (common Kotlin) guesses kick, snare (claps too), hat, perc, bass, keys, pad, voice, fx or chop from the Sound Cards measuring: length, ring time, centre, attack, energy under 150 Hz and over 5 kHz, noise and busyness. Engine test on the library's typed one-shots: kicks 3/4, snares 3/4, hats 3/3 (9 of 11, target 8 in 10 met); all 43 typed one-shots 22 of 43 (voices and fx are hard to tell apart: voice 0 of 9, so a sung take may read as fx or bass). Misses: belly-slap (snare) reads kick, bw-kick-2 reads snare. Guessed at once for mic takes and imports, lazily (on first show) for other own and pack sounds; library sounds keep their set types. Kept in the phone's settings (`soundTypes`), not the mess or the Bench files, so iPhone and web Bench code is untouched. Icon beside the pad number (pads 56 dp and wider) and before each Sounds row title; a guess wears a small ?; tapping the icon of your own sound in Sounds opens "What is it?" (11 types). Not built: a fix from the pad menu (the menu is already long). Separate from the voice agent's beatbox training (no shared code).
- 2026-12-16 MM-P84 leftovers (Claude): pick list rows carry icons (XY directions, Mouth control, the LFO's Target), Load
  preset and the LFO's On key have theirs. The card's "done when" is half in: the audit lists every key drawn without
  an icon. Build 388's list (125 keys) is saved as design/no-icon.txt, so any new key without an icon fails the build.
  It is not yet the "short allowed list" the card asked for: each key that gets an icon comes off the list.
- 2026-12-16 MM-P101 first build (Claude): Vox as an anatomy chart, five organs, recorded through like the Pedal
  Station. Tap switches an organ, hold opens its knobs (the card said organs animate like the synth objects; this first
  build fills them with colour instead of a drag per organ). The Throat is pitch correction to the mess's key.
- 2026-12-16 MM-P100 first build (Claude): the Pedal Station, phone mic first, records through the pedals; no live
  monitoring. The latency test the card put first is not in: a round trip measured from a take is off by however long
  the mic takes to open, so it would have shown a wrong number. It needs the platform's own timestamps (Android's
  AudioRecord and AudioTrack timestamps) and comes with live monitoring. USB guitar boxes are untested; Android usually
  takes a plugged-in USB audio box as the mic, so it should work as input.
- 2026-12-16 MM-P98 (Claude, building Tyler's 2:10 AM go): one body per engine on Simple. Analog's three objects became
  one beast; FM, Wave, Drum and Pluck got bodies of their own instead of knobs; Grain keeps knobs (not on the card). The
  bodies are drawn in code with the Analog objects' pen; the card said the GPT design pass would be worth having first,
  so treat these as the first draft of each creature.
- 2026-12-16 MM-P99 round 1 (Claude, building Tyler's 2:10 AM go): each effect's controls are one set per mess (`fxp`),
  shown on the throw's Set up sheet and on the pad vial card, so a throw and a pad vial of the same effect act alike.
  Defaults are where each effect already sat. The pad echo keeps its own per-sound Time; the reverb keeps its per-sound
  Space. Gate Rate replaces the old gate length keys (that setting was on the phone, not in the mess; it starts at 1/16).
  The six new effects come next, two a round.
- 2026-12-16 MM-P99 round 2 (Claude): Flanger and Auto-pan join the throws (eleven now; two rows on a phone). Each has
  its controls in `fxp`. Aimed at one pad, Flanger uses the pad's chorus (a pad has no flanger of its own) and Auto-pan
  swings the pad's pan. Formant, Octave harmony, Transient and Radio are next.
- 2026-12-16 MM-P99 round 3 (Claude): Formant and Harmony (the card's Octave harmony; short name for the vial) join the
  throws, mix only: a pad or bus copy would need a filter or pitch shifter per voice, so their settings say "Works on the
  whole mix" and the targets are hidden. Transient (as Punch) and Radio come next, also mix only.
- 2026-12-16 MM-P99 round 4 (Claude): Punch (the card's Transient) and Radio join the throws, mix only. That is all six
  new effects; fifteen throws in two rows on a phone.
- 2026-12-16 Tyler (2:10 AM): "All approved" for the 16 numbered cards, then "Skip the open from earlier ones". Approved:
  MM-P84 (wire the rest of the icon set), P88 (sidebar rework), P90 (one Key box, far fewer chord sets), P96 (one font per
  job), P97 (sound fingerprint), P98 (one body per synth engine), P99 (real effect controls and six new effects), P100
  (Pedal Station, phone mic first), P101 (Vox), P106 (Smash picks with a Pick key, not a flick), P107 (Steps tools in one
  row), P108 (renames: throws' Edit to Set up, Clean to De-hiss), P109 (start card names Rec, readable loop readout), P110
  (Kids chord key picture, speeds as pictures), P111 (Unplay hidden on the web, Ignore the speaker marked experimental),
  P112 (Smash picks keyed by set id, a format fixture). Skipped for now: skill branching A1 to A3, the Ring playtest
  (MM-P79), Daily Monstrosity (MM-P80). Build order: the small cards first, then P88, P90, P96, P84, P97, P99, P98, P100,
  P101.
- 2026-12-16 Critical review (an independent reviewer, Tyler asked for one): fixed the bugs it found in this batch:
  Clean kept no steps (now `Project.replaceSound`), pad Gate and Pump clicked when switched on or off mid-note (now
  glide across the block), chords could hang when the chord boxes changed under a finger, the kids' lesson threw away
  the song (now it runs on and keeps the kids' own mess), Clean and Unplay could crash on low memory, Clean on short
  sounds (now refused under 1.5 s), unpinning a throw that was on, and the throws' Edit staying on (now one touch).
  Its design points wait for Tyler (report: scratchpad critical-review-dec16.md, proposals MM-P106 on).
- 2026-12-16 Tyler's icon review (14 minute video, 12:17 AM, "review and remake as needed"): picked Play A, Stop A and
  Octave Puss A (simplified), kept the screwdriver and hammer for Settings, and flagged 30 icons; all redrawn
  (tools/icons/icons_dec15.py, the Dec 16 block; table in the icon doc). Clears are an old gray metal trash can (lid on, the thing thrown away drawn on its front), not a
  dumpster. The X and Y axis icons are gone: the axis boxes and the XY's far ends show the icon of what they move. The
  sidebar Record stays the app's Rec. In the app now: Play, Stop, Settings, the octave octopus, the pin, the trash cans,
  Volume, Pitch, Pan, the XY target icons. The rest of the set waits on where each goes (sidebar, drum pieces, sound
  categories, FX row, key panel, jars).
- 2026-12-15 Tyler's 30 minute walkthrough became MM-P82 to MM-P105 (doc: claude.ai/artifact/8gV5XBJanhrX78RJdQ1zNs;
  icons: claude.ai/artifact/VPkzMJ8GWg7nsSc335fw77; design doc: claude.ai/artifact/MbpWnVzS3AsE3mejrQ6D9r). His answers
  (11:18 PM): approved 82 (no clicks), 83 (auto chop), 89 (throws: pin and Edit key), 91 (Steps strip), 92 (XY header and
  axes), 93 (Shape icons), 94 (dumpster clears), 95 (three levels of box), 102 (Smash), 103 (Kids chords, Repeat,
  tutorial), 104 (Clean now, Split later), 105 (Unplay). Held for his review: 84 to 87 (icons, Play and Stop, Octave Puss,
  Settings key), 96 (fonts), 97 (sound fingerprint), 98 (synth bodies). Not answered: 88 (sidebar; his "Approved" after
  the icon remark is unclear), 90 (Key box and 8 chord sets), 99 to 101 (effect controls, Pedal Station, Vox). Pedal
  Station input: both, phone mic first. Built so far: 82 and 83 (both proven by engine tests that fail on the old code). Dec 16: built 89, 91, 92, 93 (only the icons those cards use; the full set waits on 84), 94, 95, 103 (Kids chords, Repeat, the kids' lesson) and 104 (Clean, engine test: hiss down over 10 dB, a tone within 1.5 dB). 102 (Smash on the chord boxes: flick up to pick, Smash and Unsmash; the FX strip and jars come after Tyler tries it) built Dec 16. 105 built Dec 16 (Unplay after the take, engine test: the backing 19 dB down with 98% of the voice kept; Ignore the speaker as a switch).
- 2026-12-19 Launch prep (MM-P72A, accepted Dec 19): `docs/launch/` holds the review list (tutorial, tester guide,
  invite email, privacy, terms, store listing; Tyler's YES by Dec 30) and the Play answer sheets. Download page, tutorial
  and tester guide are on the account site (`web/account/get/`; the two guides are made from their Markdown by
  `tools/launch-pages.py`). Privacy and terms lost their draft boxes. The Play build is the `play` build type
  (`./gradlew bundlePlay`, `BuildConfig.PLAY`): no self-updater or install permissions, notes and crash reports to
  Hubbub's note drop-box, signed with a private upload key from the `MM_UPLOAD_KEYSTORE_B64` and
  `MM_UPLOAD_KEYSTORE_PASSWORD` secrets. The `play` job runs after `publish` on main and adds `MessMachine-play.aab` to
  `latest` only when the key exists; it never uploads to Play. Open: the swear words in five sound names decide the
  content rating (docs/launch/PLAY-CONTENT-RATING.md).
- 2026-12-16 Launch plan (MM-P70, accepted Dec 14; replaces the Dec 3 "launch January 1, 2027"): on launch day the
  direct download goes public and anyone can ask to join the Play closed test. Play production goes live as soon as
  Google approves it, and the App Store follows the iPhone build. No launch date is set: the Dec 13 note delays Jan 1,
  and on Dec 16 Tyler said "we're not going to be launching on January 1" (his MM-P72 revise), so the date waits on
  him. Video end line (MM-P85, accepted Dec 17, replaces MM-P70's "Out January 1st."): "Out now on Android. Play Store
  and iPhone soon." It goes in when the video is next rendered (its own job); the old line "Coming to Play and Apple
  Stores near you on January 1st" is not in this repo or on any Mess Machine video in the Hubbub Library, so no video
  was changed.
- 2026-12-14 Tyler's go (Dec 13, 11:46 PM: "Definitely make the undone Mess Machine ones, like the Kids mode and the
  UFO"): built MM-P3 (web opens on the starter sounds) and MM-P21 (the UFO) from the Hubbub worker's Dec 8 commit,
  MM-P64 to MM-P66 (levels Grub to Moth, opened by lessons; installs before this build start at Moth; locks hidden,
  never greyed; Skip ahead and Everything on), MM-P67 (Kids mode) and MM-P69 (the voice pad, kept on the phone).
  MM-P68: the January 1 listing stays "not designed for children" and Kids mode is described as a feature for parents
  to hand the phone over; no kid-styled store art. Declaring a children's audience waits for a Families policy review
  of the whole app (crash reports, bug notes, accounts, the mic). The app has no animal sounds, so Kids mode's first
  jar is Music until Tyler picks a kid set; MM-P72 and P73 are still open (MM-P70 done Dec 16, above).
- 2026-12-13 Design review and Sound Cards (doc: claude.ai/artifact/1XzALmxdtDUzUZ49ndFMzb). Tyler: "proceed with all
  proposed edits as long as we can roll back", and the Jan 1 launch is delayed. Accepted: MM-P74 label fixes (F1 to F6,
  plus F8 short names without BW; F7 dropped because nine vials across a phone leave no room for flat names), MM-P75
  (Play triangle, Stop square, Synth tab as the Mouth, Menu sheet in the pixel set with Settings as a screwdriver, one
  gear in the app), MM-P76 the Card Shelf (picked pad's Sound Card under the pads on Play), MM-P77 the card analyzer in
  the engine (port of the site's features() and cardOf()), MM-P78 Hunt mode, MM-P79 the Ring. Hunt mode is a switch in
  the same app (Settings, Mode: Full or Hunt, flip any time; Tyler asked), not the EXP app: its own career save and
  messes, locks only inside Hunt through one lock switch that is fully open in Full, captures made in Hunt usable in
  Full, nothing from Full moves into Hunt. Sound levels add sockets, range and a second version, never volume. Each
  card ships as its own commit so any one can be reverted (Android will not install an older build over a newer one
  without an uninstall, which deletes messes). Proposed, open: MM-P80 Daily Monstrosity (Tyler's idea: a daily vote on
  reviewed submitted sounds, the winner is that day's catchable monster in Hunt, the month's winners become Sick
  Sounds #N with credit; needs accounts and moderation).

- 2026-12-04 Tyler's Dec 1 to Dec 4 notes, filed as Hubbub cards MM-P6 to MM-P14 and accepted together ("just implement
  all these changes"): Mixer faders in two rows of 8 (a Vial took every touch, so the old sideways row never scrolled);
  Re-pitch reads the opening note of a long chop that runs into other sound when the whole chop has no sure key (built
  from 1.2 s, where the strict bar starts, not the card's 2 s); new messes start with 4-bar loops (saved messes and
  files without a length unchanged); Automation key in MASTER · THROWS, off by default, and a quick swipe down on Rec
  flips it with a pink lamp; brass swipe marks on controls that swipe; Home, Moody and Pull chord stripes; Make your
  own chord set (in key only, kept on the phone) and messes carrying your own sets (`csets`).
- 2026-12-05 Color system (page: claude.ai/artifact/9YPGuNFgB5xGgQvFw1JVEy), decided, not built yet (waits for Tyler's go):
  MM-P15 seven key families (Transport yellow, Record red, Play pink, Source lime, Shape teal, Places purple, Tools
  bone); hue = family, the amber lamp = on/off, light and a bone outline = picked; pad faces, loop letters and chord
  colors are content and never sit on control keys; review every icon alongside it. MM-P16 the swipe arrows become a
  very shallow outward lens on each swiping edge, clear of the corners, selected pad only; past the line it fills at
  most half the pad. MM-P17 chord slime: one run across the whole Padiano, even top band, rounded bottoms only, 2 to 3
  shapes per color (Home lime, Moody sky, Pull orange), sky drips short. MM-P18 NOTE leaves the dock for everyone, Play
  is the first tab, notes open from a small ladybug on the Menu gear's bottom-left corner and a swipe down on the gear.
  New: a return-to-play key at the dock's bottom right, right of Sounds: one tap closes every panel, sheet, tray, menu
  and the perform row and lands on the Play surface; the Padiano stays. Skins cut to Specimen and Stage (Classic, Felt
  and Paper, Rust go). Short names are MM-P19, still open.
- 2026-12-07 Tyler's Dec 7 answers, then "proceed with the full build" as one night run (multi-agent, lighter testing,
  "okay with the potential cutoff word or overlapping label"): skins are Classic, Specimen (default) and Stage (Felt
  and Paper, Rust cut; this reverses Dec 5's "Classic goes"); looks are Panel and Classic (Pro dark and light cut);
  all three layouts stay; a lesson keeps running when the return-to-play key is tapped; pull bars and resizable sheets
  yes (MM-P33); the Re-pitch trouble is chords not following a scale or chord change (MM-P34, reproduce both); old
  messes stay as they are. Built in the run: MM-P2, P4, P5, P15 to P20, P22 to P34 and the return-to-play key. Held:
  MM-P21 and MM-P3.
- 2026-12-03 Recorded notes on a sound play the whole sound, like live; Stop on let go makes them stop at the note's
  end; synth notes keep their length (Tyler). Stability before launch (Tyler): Beta and Stable channels; crash reports
  through our own Supabase function; Google Play and a direct download; launch January 1, 2027 (launch plan replaced by
  MM-P70 on Dec 16, above).
- 2026-11-29 Nov 29 review (Tyler's answers to the fix proposal): the Sample sheet is three tabs, Play, Chop and Shape;
  no FX tab (a sample sits on a pad that has an FX strip), Trim and Tools folded in, Lazy chop folded into Tap. Swipe
  right opens the FX strip alone, without the keys. The bottom bar drops Edit and Pack for MIDI, Mixer and Re-pitch
  (Classic keeps Menu and Pack). The bank fader and the pad faders are separate values (`banks` in the mess). 27 new
  drawn icons are live and wait on Tyler's review page. The MIDI map folds to one row, has presets instead of pages A
  to D, docks right on wide screens, and maps an MPK Mini by itself. Synth dials flow packed; every octave control is
  Oct− / Oct+. A SONG / LOOP key joins the top bar once a song exists. Holding the open lock locks on the pads.
- 2026-11-22 Loops and the cut (Tyler's video and his answers to the cut/look review): the loop strip under the top
  bar is the one place for loops: pad-sized A to H (hold for the loop menu), Wait bar/Now, Click, Count (with Rec on,
  Play from a stop counts in off/1/2 bars), - + 2x (any 1 to 8 bars; + adds an empty bar), the loop's bars, Copy to,
  Clear, Auto, Bottle it and the Song painter. Steps, Roll and Song lost their own loop and bar rows (a one-line "where"
  chip opens the strip); Song has no tab. The loop readout swipes for the previous/next loop. The click is on by
  default. A swipe off a pad cancels its own hit without adding latency: the hit sounds on touch, and once the finger
  has gone 44 dp inside 300 ms its voice fades in 6 ms and a recorded hit is taken back (only if it turned the step on).
  Swipe right opens the FX vials as a strip under the row in every layout, two rows of wider vials on a phone. Synth:
  one row of kinds, Simple/Full and Poly/Mono/Acid as one-tap switches, Synthipad removed, replacing a pad that has a
  sound takes a second tap. Look: only the milled tab slot with the raised current tab (Settings, Look, Tabs: keys
  goes back) and readouts that shrink to fit; help lines are off for everyone (Explain in Settings brings them back).
  Not built, per Tyler: the edit tray stopping above the dock, Song inside Seq, the rest of the look spec.
- 2026-11-23 The engine is common Kotlin (Tyler: "build it", for the iPhone chat): the 15 Java files became 16
  Kotlin files in `core/` (Kotlin Multiplatform, Kotlin 2.1.20), same API and behaviour; the full engine test and the
  shared round trip pass against it, bounces are byte-identical to the Java engine's, it compiles for the web, and CI
  builds it for iOS on a Mac. Rules for keeping it common: docs/KOTLIN-ENGINE.md.
- 2026-11-23 Saving keeps what it does not know (format review for iOS and web, told to Tyler): a pad whose sound
  this phone lacks keeps its key, reads Missing and stays silent instead of being wiped on the next save; unknown
  top-level and per-loop keys are written back unchanged; a newer `v` loads with a warning. shared/MESS-FORMAT.md 4.2.
- 2026-11-23 Accounts (Tyler, on docs/ACCOUNTS-PLAN.md): email code sign-in first; when two people play at once each
  phone plays only its own sound and the other's new recordings arrive at the start of the next loop; sounds cap at
  100 s but recorded live parts may be song length; Supabase Pro the day accounts reach Play; deleting an account
  removes that person's sounds from others' messes unless they were submitted to the Vault (kept with credit, usable in
  new packs); Netlify hosts the web side; 250 MB of cloud sounds per account at full quality (about 38 minutes).
- 2026-11-22 Sizing and colour (Tyler: "the sizing is crazy", dock keys enormous on the tablet next to the synth's,
  Steps' keys huge next to the dock's; "why didn't you keep the colors behind all the buttons"): keys no longer grow
  with the screen (Btn, PanelKey, the tab slot): one size in real dp. A key with an icon is filled with its group's
  tile colour from the icon boards (transport yellow, pages and synth purple, playing tools pink, sound teal, tools
  slate). Sliders keep their icons in full colour; Simple/Full and Poly/Mono/Acid have icons again. The synth's pad
  shows its kind's icon, not SCRATCH and the preset name.
- 2026-11-22 Late notes (Tyler): Click and Count moved to the Play page's bank row ("just on the main screen"), out
  of the loop strip. A swipe's hit is taken back after 24 dp (the swipe's job still needs 44), halving the blip; the hit
  still sounds on touch, as agreed (no added latency). The touch watcher ignores touches under a sheet, the More menu
  or the settings tray (scrolling the notes sheet over a pad set off the pad's swipe). He misses some of the old
  school feel; the Tempo sheet still has it. Not acted on yet.
- 2026-11-22 Sizing, first build (Tyler: "build it", after two reviews of the sizing proposal): floors are real dp on
  the glass (Float.rdp divides by View size). Bottom dock keys share one width, 44 real dp sized for their widest
  word (Hold/Last/8/8) where there is room, never scrolling. Tyler, after a build put Chords and Repeat behind More
  ("I hate it. I need chords and repeat"), chose smaller keys when folded: they go down to 38 real dp so all seven and
  the key readout stay; only narrower than his folded phone does a key go behind More (Pack first, Edit never). The pad grid no longer shrinks a second time with View size. Loop strip keys are
  at least 44 real dp. The audit fails the build when a bar key or pad-0 is under its floor at 369, 411 and 707 dp and
  at 70 percent view. Next: the top bar (Tyler sets its priorities), Menu size, Pad layout 4x4 or 2x2.
- 2026-11-22 Second video and the look spec (Tyler's "3"): gone: the Sample key on Play (the pad's Edit tray has
  Sample), the FannyPack's zipper bar (Pack opens and shuts it, a swipe up on Pack picks its strips), the where-line
  on Steps and Roll, the loops row on Perform, the beat dot in the perform row, and every explanation line (Help is
  a no-op; the FAQ still explains each control). Pick-one groups are sliders (a milled track, a raised block on the
  pick, tap or drag and let go): synth kind, Simple/Full, Poly/Mono/Acid, LFO wave, pad filter Lo/Hi/Band,
  Straight/Triplet/Dotted, Steps/Roll, and the loop strip's Loop/Song sides. Synth's top is two short rows beside its
  pad. The loop strip's keys are as wide as what is on them; Song's keys read Play loop and Play song on one row.
  The perform row is one short panel: keys in a row, the pitch wheel and the filter on their sides. Hold's tray is
  one bar (-, count, +, Let go). A quick swipe up on Pack, Hold, Chords, Repeat, the key readout and the perform row's
  keys opens their settings whatever the flick switch says; Edit stays for now. Steps names are grid cells, level with
  their steps. Look: bars and trays are one plate (#24211F) framed by one brass rule; in the panel Look a lamp's
  colour means one thing: yellow on, pink recording only, oxblood takes sound away, teal a shape, amber readouts.
  Kept: the worn key font (Archivo or worn is still Tyler's call).
- 2026-11-22 Review battery on build 153 (four reviewers: Tyler's notes, playability, code, device): fixed each finger
  tracked on its own for swipes (two-finger drumming dropped hits), count-in positions count back from the top (hits
  in the count were landing on steps 0 and 15; now only a hit within half a step of the downbeat records, on 0), pause
  keeps the rest of the count, repeats and beat pads keep going in the count, each recorded hit carries an id so a
  swipe takes back exactly its own, - and + clear accents, chances, locks and off-grid hits past the end and 2x copies
  them, the strip opens on Perform too and holds at most half the screen, Song folds when the page changes, - + 2x are
  full-width keys, the vials under a row are two rows while the Edit tray keeps one, a quick double tap can't replace
  a pad, mode lamps are yellow (pink is recording). Kept as Tyler asked (speed cost noted by the playability review):
  bar picks live only in the strip, not on Steps or Roll.
- 2026-11-21 Video review (Tyler, build 130): lamps sit in a metal lip under each key, only on keys that switch
  something; icons as big as the cap allows; keys widen with the screen up to a cap (UiLook.widthDp). Swipes off a
  pad are HotKeys in Settings, one action per direction (defaults: up Edit, down Padiano, left Sample, right FX).
  FX are glass vials with an in/out lamp each (hold: Auto lane) and Bypass that restores exactly; the master throws
  are vials too, where the finger lands is how much, on a brass master plate. Mutes (pad, bank) ride under the loops
  strip (LOOP on the top bar, any page) and on Perform. Chords on with no Padiano out opens one. The Synth tab opens
  on a scratch synth (Engine.SCRATCH, on no pad) that Put on pad copies onto a pad.
- 2026-11-21 Mutes (Tyler, second video): the mute rows were a wall of keys. MUTE on the dock makes the pads the
  switches (hold for a moment, tap to stay on), holding a bank number mutes the bank, DROP held leaves only touched pads
  (Project.dropKeep, never saved). Mute is also a HotKeys swipe, and the same swipe again closes what it opened.
- 2026-11-21 Lag, first half: 60 frames a second by default (Smooth screen setting), the beat glow and top bar flash in
  their own layers, no Random made on every key redraw, the Latency screen shows the fast path Android granted.
- 2026-11-21 Second video, Tyler's go on everything (proposal doc https://claude.ai/artifact/GbkRTdFSCg8Pa2115EHA1C):
  Cut fill is the amount of filtering (empty = off, like every vial); vial names open a settings card; Auto lanes draw
  in place over the vials (laneHere), not on Seq; saved FX with five built in (Wash, Grit, Tape, Space, Dry); colored
  caps on keys that open things (capTint); Large keys; buffer growth capped (Tight 3 bursts, Steady 8); clicks this
  minute on the BPM readout. Next: scratch synth on a hidden 65th pad (S3), one keyboard style, AAudio (L4).
- 2026-11-21 Scratch synth on its own pad (S3, Tyler): Project.SCRATCH = 64, SLOTS = 65; the slot is in no bank, saved
  with the mess, always holds a synth (ensureScratch), and is not counted as a loaded pad. The Synth tab shows a pad
  tile for it (tap plays, swipes follow HotKeys, same swipe closes). Put on moves its key to a pad so recorded notes
  follow, and a fresh copy stays. One keyboard (Tyler: "it needs to be consistent"): the Synth tab uses the Padiano,
  and the panel Look's Keyboard style is the synth's cream and bakelite keys. Open for discussion: whether Squares
  should stay the default or the Keyboard should be. Auto lanes over the vials (Round C) shipped with round A.
- 2026-11-21 AAudio (L4, Tyler: "definitely move the sound onto AAudio"): app/src/main/cpp/mmaudio.c opens a
  low-latency AAudio stream (exclusive first, then shared) with a callback that only reads a lock-free ring; the Java
  engine keeps rendering on its own thread and writes blocks into the ring (fill starts at one engine block plus two
  device bursts, grows a block per click run up to the Buffer cap, shrinks after ten clean seconds). A dead stream is
  reopened up to five times, then AudioTrack takes over. Settings, Playing, Sound out switches to the older path.
- 2026-11-22 Chords (Tyler: 12 chords per set, smooth changes as the default, not Maschine's exact sets): every set
  is 12 chords, all in its home scale: the seven degree chords, then five colour chords. Revised the same day
  (Tyler: sets stay in key): a key in the scale plays its own degree's chord, the five keys outside it play the
  colour chords in order, and a set written in another scale moves the scale to it (the first build of the day
  followed the root only and played chromatic chords). Theory.smooth picks the inversion nearest the pad's last chord
  within a fifth of where it was asked; live keys, grid Keys and chord boxes use it, the Roll writes root position.
  Sets: Plain Major, Plain Minor, Sunday Pop, Dreamy Sus, Gospel Drip, Lo-fi Jazz, Basement Minor, Neo Soul,
  Cinematic, Haunted, Trap Dread, Power Stabs.
- 2026-11-21 Dock plan, not built yet (Tyler): the app needs one cohesive dock idea, so mutes and the other live
  controls can be brought up on any screen the same way. Pad things and master things (docks, FX) must look clearly
  different. Today's step toward it: the master plate (brass trim) for whole-mix controls, pad colour for pad ones.

- 2026-11-20 Deep review (Tyler, doc https://claude.ai/artifact/PjAnmWrBStAqX9wNEc6ZHf): the design reference is
  Freakshow Industries (playful, ominous, mysterious controls, one hero XY per screen). Playful names stay and grow,
  each with a plain caption. Play Store is the goal. Velocity: 16 Levels across the pads plus an accent per step,
  and MIDI velocity. FX means one fader strip. Build order agreed: 1 trust fixes, 2 shared parameter layer,
  3 one Edit door, 4 velocity, 5 skin system with Stage and Specimen, 6 step locks and chance, 7 stems and master
  bus, 8 Felt and Paper and Rust. The side dock is still open: Tyler asked how its controls stay reachable.

- 2026-11-18 Builds 96 to 101 (Tyler, final plan https://claude.ai/artifact/SMmt7Jz3BfDsP7xUqLLEqq): soft voice limit 48
  with the quietest fading first, delay given back after 10 clean seconds, growth logged with voices; loops from the
  top bar (a pick waits for the bar line, or Now); the view row is gone (Step and Keys modes retired, Padiano Full
  size, FX on the bottom bar, My Desk is a Play layout in Settings); Padiano rows run straight up; wheel Stay snaps to
  the key; XY At the start and At the edge; FX fader picker; Wobble is an LFO preset; Moves is called Auto; Menu then
  tap opens a control's settings in a tray, Menu twice the last thing touched, flick up behind a setting; the LFO
  strip keeps rate, depth, cutoff and res; the text diet (playing pages explain only with Page help on); the pack's
  + is four icon tiles; Looks: Classic, Pro dark, Pro light with 72 pixel icons (tools/icons) on printed rails and a
  lag readout; the finer time grid (24 ticks a step) records triplet and dotted repeats, with Rec exact as a
  setting; Auto shows the whole loop; Pump, Tape, Phaser and Freeze as live sends.
- 2026-11-17 Update from inside the app (Tyler): the app reads the latest release, downloads the APK and installs it
  through PackageInstaller with USER_ACTION_NOT_REQUIRED (Android 12+, an app updating itself). The signing key stays
  in the public repo: Tyler does not care that it is public, do not raise it again.
- 2026-11-17 Quick notes (note #20, Tyler): tap the bug, talk, tap again; the note keeps the state and taps from when it
  was spoken and waits on the phone. The notes list lives in the menu with Send all.
- 2026-11-17 Menu is the one way to a pad's menu (Tyler): a hold always plays; carry and swap became Menu's Move.
  Menu, Hold, Chords on/off and the key button sit on a bottom dock that stays on screen on Play, My Desk and Synth
  (Tyler: "it can't be stuck to the top"). The key panel opens above the dock; a Padiano no longer opens it.
- 2026-11-17 Chords never wander (Tyler): no per-note folding (root always lowest, a chord past the range moves by
  whole octaves); the Roll and the Padiano's keys reach C1 to C6 (ROLL_LO -36, ROLL_HI 24, two octaves on screen);
  chord sets are fixed slots, Maschine style: slot N is always the same chord, a key's slot is its place in the
  scale, the same in every octave; the Padiano shows a set as named boxes; Keys grid: pads 1 to 8 the set, 9 to 16 an
  octave up. New types 1-4-5 (sus) and Octaves. Chords on the dock flips to single notes and remembers the type.
- 2026-11-17 Notes: option A (Tyler, after the correction that B needed his setup too): a fine-grained GitHub key
  pasted once in the note box; Send posts with it, offline notes wait; without a key Send opens the page as before.
- 2026-11-17 Controller-agnostic MIDI (Tyler): nothing is built for one controller. The map works on his hardware.
- 2026-11-17 Steps names: two lines, 84 dp column (Claude, Tyler left it to me).
- 2026-11-17 "What the FAQ" is the helper's name (Tyler). FannyPack holds only the strips you add (Tyler).
- 2026-11-17 FannyPack built (Claude, from Tyler's idea): per-pad `pack` in PadOpts (keys, fx, lfo, xy); open packs
  are the old `keyboards` list (one per row); an empty pack opens with Keys; Pack on the bottom dock (not on Synth),
  zipper bar with the pull, strip names to hide or show, + to pack. FX strip = live sends (engine.mod), kept until
  Off, recorded as moves. LFO in PadOpts (lfo* fields, saved as one "lfo" string); engine lfoBlock sets the pad filter
  (Lo/Hi/Band, no glide) and moves one target per block. Wobble kept as is (Claude: folding it in would change old
  messes). Repeat: any rate, straight x1, triplet x2/3, dotted x1.5; off-grid repeats are not recorded.
- 2026-11-17 MIDI round two (Claude, Tyler: any controller): map keys are layered, key = (page * 2 + shift) * 128 +
  note (old maps are page A); "act" targets for buttons (note or CC, CC fires on a rise past 64); knobs reach fx, wheel,
  dock cut/res, lfo rate/depth and tempo by touching them while the map is up; pitch bend drives the dock wheel.
  Step mode is a Play view (Pads, Keys, Step); pads read left to right, top to bottom. What the FAQ replaced the ?
  (page help moved to its card and Settings); Faq.kt has a line per tag pattern and the big test fails on a tappable
  control without one. Moves is a panel on Steps (lane tools in Project.Pattern: lane, laneSmooth, laneStamp).

- 2026-11-10 Review go-ahead (Tyler): build MM-1 to MM-14 and more; skip MM-5 (Oboe) until the Audio check shows
  what the lag is; MM-11 (Play Store) after everything else; skip MM-15 (Fold layouts) with a big note; MM-22
  (creature cards) as an outline only. Decisions 1 (cut the Workbench Resample) and 5 (notes privacy) unanswered,
  taken as the recommended answer.
- 2026-11-10 Bundled sounds are FLAC (Claude, MM-8): sample-exact (EngineTest checks the kick), 31.7 MB to 14.7 MB.
  Keys stay ".wav" so messes from the site still load.
- 2026-11-10 Never format() a string with ${...} in it (Claude): build 58's audio thread crashed on "0% average".
  tools/precheck.sh flags it; a line can say // format-ok with the reason.

- 2026-11-10 Overhaul built in full (Tyler): Play tab with Pads, Keys, My Desk; Hush gone; dock folded; C minor;
  pad card gone; Steps one row (unanswered, taken as yes); help behind ?; all utility ideas; pad buzz.
- 2026-11-10 Design guidelines, not hard rules (Tyler): one home per control; a second home needs a written
  reason; unsupported duplicates are removed without asking and listed in the report; close calls come to Tyler.
- 2026-11-10 Targets (Tyler): 5 tabs, about 12 controls per screen outside the playing surface, menus of 8 then
  groups, 1 tap while playing, 2 for settings, 3 at most.
- 2026-11-10 Trace IDs on proposal items (Tyler): BT-1 to BT-10 for the skill proposal, used in commits and tests.
- 2026-11-10 In key only: one home, the Padiano's settings (Claude, BT-1): it only changes the Padiano.
- 2026-11-10 First design check (build 53): loop tools removed from Roll and Song (unsupported duplicates,
  Claude, BT-1); scale pickers kept on Roll with a reason; Sounds' chip rows and list rows count once each.
- 2026-11-10 The sheet backdrop no longer acts as one big button (Claude): it hid every sheet's controls from
  screen readers and from the design check.
- 2026-11-10 Second design check (build 55): rows of choices count once (`-chips` tags); Doctor tools tab
  allowed 13 controls with a reason; the design check is strict from now on (Claude, BT-5).

Sound engine plan v2 (doc https://claude.ai/artifact/Vsr6HBLcVa8wehHaNbqSD9), built as separate tested pieces:

- 2026-11-10 Pitch modes are "Stretch" (tape, as before) and "Grain" (keeps the length) (Tyler, SE-1). Default
  Auto keeps the length for keys, chords and Roll notes (rateMul not 1), and keeps the Doctor's Tune as tape
  (Tyler: decision 1, yes). Tape stop always stays tape.
- 2026-11-10 Grain engine (Claude, SE-1): two Hann-windowed read heads 50 ms apart, each new grain aligned to the
  fading one by a 32-point correlation search over +/-8 ms. Ripple on a sine at +12 fell from 44% to 2%. Cost
  about 3x Stretch per voice (33 ms vs 12 ms of CPU per second of audio for 8 voices on the workspace); the bake
  (piece 4) is the answer when a phone runs hot.
- 2026-11-10 Sustain (Tyler, "perfect", SE-5): plays the attack, then freezes grains around 45% of the length
  (0.06 to 1.5 s in) with +/-12 ms jitter while held; fades on release.
- 2026-11-10 Repeat styles Cut (default), Ring, Flow (Tyler, SE-6). Home: the repeat rate menu, not the Sample
  sheet as the plan doc said (Claude): the style is a Live setting for every pad, like the rate, so it lives
  beside the rate. Session only, like the rate.
- 2026-11-10 Hold "On the beat" (Tyler, SE-7): a latched pad plays whole and restarts every 1, 2 or 4 beats,
  on the step clock while playing and on its own beat clock while stopped.
- 2026-11-10 The Doctor becomes the Sample sheet with Play as its first page (Tyler asked for a "very
  accessible" samples menu): pitch, when it is held, beat rate. The held chips moved there from Shape (one home).
  A one-tap Sample button on the Pads bank row is a second door to the same sheet, not a second home for any
  setting (Claude): the pad menu is two touches and a hold away while playing.
- 2026-11-10 Synths get their own sixth tab (Tyler, overrides the 5-tab target): different enough from samples
  to need a big screen. Bake (phase vocoder render) lives in three places on purpose (Tyler): the Sample sheet,
  the latency screen, and a pop-up when the CPU stays high.
- 2026-11-10 The 0.35 s Heap and Qbldy chops go once loops and re-cut chops replace them; the song chop switch
  (SE-8) is dropped (Tyler).
- 2026-11-10 Bake built as a phase vocoder (Claude, SE-3): 2048-point frames, hop 512, identity phase locking,
  phase reset on hits, then a cubic resample with a 63-tap anti-alias filter going up. Every semitone within an
  octave, sounds up to 6 s, 96 MB for all bakes in a mess. Measured against live grain (added envelope wobble in
  40 ms windows): chords and bass 13 to 41% live vs 4 to 14% baked, glass harp 16 to 18% vs under 1%, sine 3% vs
  1%. Bake stays off by default, as agreed; turning it on for keys automatically is a question for Tyler.
- 2026-11-10 The Audio check is renamed Latency and is the "latency screen" of the bake plan (Claude): same home,
  in Notes for Claude, plus Keep it light. The CPU pop-up asks once a session, after 20 s over 70% load with live
  grain playing.
- 2026-11-10 Synth tab (Claude, SE-11): the tab is labeled SYNTH and sits right after PLAY (it is an instrument);
  the pad view is called Synthipad (Tyler's suggestion). A synth sits on a pad (key "synth:<n>", saved in the
  mess under "synths"), so every pad path plays it; the Synth tab edits the synth on the selected pad.
- 2026-11-10 Synth voices reuse the sample voice (Claude): the engine's choke, tone, effects, pan, bend, wobble
  and hold all apply on top. Knob turns reach held notes (the voice rereads its patch every block).
- 2026-11-10 Analog first (Tyler: poly with mono and acid): PolyBLEP oscillators, a zero-delay ladder (24 dB;
  acid takes the 18 dB tap) or state-variable filter, control rate every 16 samples. Costs on the workspace:
  acid about 0.5% of a core per voice, a 3-voice unison pad about 2%. Steps play a synth for one step (acid
  half a step); Roll notes for their length; acid notes that touch slide.
- 2026-11-10 Knobs are not counted by the design check (they are a playing surface, like keys); each knob group
  is one row of controls. The design check now allows 6 tabs from design/exceptions.txt.
- 2026-11-10 FM (Claude, SE-13): four operators, eight algorithms (bitmask tables), feedback on operator 4,
  16 ratios including 1.41 and 3.5 for bells, an envelope per operator, no filter. About 2 to 5 ms of CPU per
  voice-second on the workspace.
- 2026-11-10 Wavetable (Claude, SE-14): six tables made in code on first use (92 ms, about 2 MB): 16 shapes each,
  6 levels of detail picked by pitch so high notes do not alias. Shares Analog's filter, envelopes and LFO
  (one voice class, a different oscillator per kind). Switching kind loads that kind's first preset.
- 2026-11-10 Granular (Claude, SE-15): up to 24 grains per voice from a sound on one of the mess's pads (the
  patch keeps its key in "src"; the source loads like a pad sound). The source counts as middle C. A pad with
  no source is silent. 2 to 11 ms of CPU per voice-second.
- 2026-11-10 Drums and Pluck (Claude, SE-16): 8 drum models from sines, squares, noise and state-variable
  filters, always one-shots; a Karplus-Strong string with a pick-position comb, loop damping (its delay taken
  off the string length, so it stays within 1 cent up to G6) and a body resonance. The pluck burst is
  normalized (it clipped before the fix).
- 2026-11-10 Six kind chips wrap rather than squeeze into one row (Claude).
- 2026-11-10 Loops and hits (Claude, SE-4, SE-9, SE-10; tools/make_loops.py): song tempo from bar self-similarity,
  sharpened by a least-squares sixteenth grid through every attack; 44 of 45 songs land within 0.04 bpm of a
  whole number, so tempos snap when within 0.35 (the old manifests' 120.19 and 80.75 were 0.2 to 0.9% off).
  Two one-bar loops per song (loud, repeating into the next bar, 15 s apart), cut to the sample with a 5 ms
  crossfade (no seam step larger than the loop's own); four hits per song from attack to next attack, max 0.6 s.
- 2026-11-10 The 390 Heap and Qbldy chops are removed (Tyler); their keys alias to hits from the same song in
  library.json "aliases", so old messes still open with sound on those pads. Hits are typed "chop" (the
  kick/hat guess on full mixes was unreliable). Sounds: 15 MB to 18 MB.
- 2026-11-10 Loops fit the mess tempo (Claude, SE-4): Grain keeps pitch; Stretch or tape stop fit it like tape.
- 2026-11-10 RC-505 library (SE-10): 600 clips from the 96 stems in library/rc505/ (back end, not in the app);
  CI ignores library/**. Verified here: all decode with the app's FLAC reader, all 322 loops exact to half a
  sample.
- 2026-11-10 The Vault (Claude, SE-17): a published review page, https://claude.ai/artifact/QEtqaBRxjr9qZDchAM92rS,
  with all 600 RC-505 clips (one WAV per song, played through Web Audio so loops repeat without the gap an audio
  element leaves; FLAC is not a type artifacts serve). Verdicts and packs live in its shared store
  ("decisions", "packs"). Claude's 48 starter picks are marked, not kept: Tyler decides.
- 2026-11-10 Packs pipeline (Claude, SE-17): tools/make_pack.py turns a Ready Vault pack (kept clips only) into
  <id>.zip (pack.json + clips/*.flac) and packs.json, uploaded to the `packs` release; the app's Packs sheet lists
  it, installs into its own storage (zip entries outside the pack folder are refused), shows a jar, updates by
  version, removes. Packs are public and free; paid packs would need accounts and Play billing (a later call).
- 2026-11-11 Interactive lessons (Tyler asked for "interactive tutorials for each feature"; Claude designed them,
  MM-T): 16 lessons in Learn (top menu). Each step has a target tag and a check on the app's own state, so it
  moves on only when the thing is really done. Every UI tag now goes through Modifier.tagged(), which also
  records where the control is on screen, so the lesson card can ring it. Lessons run on a practice mess:
  autosave pauses, the real mess is kept in before-lesson.json and restored at the end or on the next start.
  Menu items open in their own window, so lessons ring the pad instead and say what to tap.
- 2026-11-11 Hold latches grid pads (Tyler: "fix the hold issue"): a grid press under Hold uses the same latch
  rules as keys (slots, Last), under ids 1000 + pad so a latch survives bank switches; latched pads show an H.
- 2026-11-11 Lessons finished (Tyler): 29 in all. The Tools step of the Sample sheet lesson waits for Skip step
  (the open tab isn't app state). Favorites stars a real sound: stars live outside the practice mess.
- 2026-11-11 The pad menu offer has a window (Tyler: "make a solution up for the pad holding sustain issue"): a lift
  opens the menu only between 0.45 s and about 1.3 s after the touch; later the yellow outline goes and nothing
  opens or carries. A pad that sounds while held (a synth, Sustain, gate) never offers it: the bank row button
  reads Menu for it. That button also reads selV now; it used to keep the pad from before.
- 2026-11-11 The Tempo slider sets the tempo as it moves, one undo step on release (Tyler).
- 2026-11-11 Repeat's menu is one panel of three chip rows, Every, Plays, Each repeat, not 11 list rows (Tyler).
- 2026-11-11 Loops carry key and tempo (Tyler): `engine/KeyFinder` names a key only when sure (match 0.72, 0.08
  ahead of any other note set, tonal). `tools/LoopKeys.java` writes `mkey` into library.json (38 of 90; a song's
  loops share one name); run it after make_loops.py. Workbench sounds are measured when made (older ones once, in
  the background). A resample stores bpm and beats and so follows the mess's tempo (Claude's call: it is what
  "loops fit the tempo" promises); a mic take only remembers its bpm. Rows and the Sample sheet show both names
  for the notes ("C major / A minor"), and search matches either.
- 2026-11-11 Demo videos are rendered, not filmed (Tyler): branch `demo-render` holds DemoRender.kt (frame by frame
  video of the real screens with engine audio), its own workflow and tools/demo. None of it is on main; output
  goes to branch `demo-out`.
- 2026-11-12 Note #11, "the hold options dont appear on the synth screen" (Tyler: a held chord plus single notes on
  top works on the Padiano, not on the synth). The engine was fine (probe: poly holds three and plays a fourth on
  top, mono slides to the fourth and back). The Synth tab had only the dock's H, whose count you change by tapping
  the small number, so a count of Last or 8 meant every note took the hold. Fix: the Hold bar (count, Let go) sits
  over the keys in every Synth view. "🎹 On pads" opens the synth's Padiano on the pad grid (since build 75 a synth
  pad's long press gives no menu, so the Padiano was hard to reach); a synth's Padiano has ◎ back to its knobs.
- 2026-11-12 Padiano XL and rows (Tyler): size S M L XL; XL rows are 124 dp and squares at least 30 dp wide (they
  wrap sooner), keys at least 44 dp. Rows 1 to 3: each row up is the same notes an octave higher (Claude's call:
  octaves, like stacked keyboards, over fourths like a Push; easy to change). Padiano ids are now 10000 + pad x 200
  + (pitch + 96), so the high rows never collide.
- 2026-11-12 Repeat patterns (Tyler: "trigger every two notes, and then skip one"): Live.nrPat, one letter per
  repeat, x plays and . rests. While playing it counts from the top of the loop (on the grid the same way each
  pass); while stopped it counts from the press, which is repeat 0. Presets plus your own (tap a step, 2 to 16
  long), kept between launches. Hold's latched notes follow it (they repeat through Repeat). A separate gate
  pattern for Hold without Repeat was not built: Repeat plus Flow does that.
- 2026-11-12 Mouth control (Tyler: "make wubby noises and then convert it to automation"): the mic at 16 kHz into
  `engine/MouthTracker` (32 ms windows every 8 ms; vowel = pre-emphasized spectral centroid, 600 Hz to 1.8 kHz on
  a log scale; level -50 to -10 dB; a gate with 80 ms hang). The vowel moves one XY target (Filter by default: ooo
  closes, eee opens), loudness another (Nothing by default), on the picked pad, through xyMove, so Rec while
  playing records it as XY moves. Stay put (default) or spring back when quiet. Mic source: voice recognition (no
  loudness evening-out) plus the phone's echo canceller where there is one; headphones advised. Camera mouth
  tracking was not built: it needs ML Kit and the camera, a bigger step; mic first.
- 2026-11-14 The keys bar is always there (Tyler: "I would prefer that they always have at least a mini bar so that
  you can click it open. Same inside of the synth deep menu"): shut, it is one slim row with the Hold switch and a
  button that reads the key and chords ("D minor · chords off ▾") and opens the rest; open, it has root, scale,
  chords, Hold's count and Let go, and a ▴ to shut it. Opening a Padiano opens it and closing the last one shuts
  it, as before; Keys mode always shows it open. The Synth tab uses the same bar over its keys in all three views
  (it had only Hold's settings, and no chords). One switch for both tabs, not kept between launches.
- 2026-11-14 The pad menu on every pad (Tyler: "the press and hold on the pad to open options isn't working ...
  sometimes it just does work and sometimes it doesn't"): what he hit is the rule that a pad which sounds while
  held (a synth, Sustain, gate) gets no menu from a hold, because there a hold is playing. That rule stays, but
  the button by the bank numbers is now two: Sample (or Synth, for a synth pad: straight to its knobs) and Menu,
  which opens the picked pad's menu for every pad, always under the same name (it used to be one button that
  changed between Sample and Menu). A hold-and-lift on a pad that plays while held now says where its menu is,
  once per launch. The still-finger allowance for the hold went from 10 to 14 dp. Not done: a menu handle on
  the pad itself (it would take playing surface).
- 2026-11-14 Note #12: the Synth tab's "PAD n" is a picker of the pads that have synths, and with no synth on the
  picked pad the page lists the synths the mess has, one tap each.
- 2026-11-14 MIDI map (Tyler: "you just click on a pad or a note on Padiano, and it has like a little floating thing
  that pops up ... whatever you press on an attached MIDI keyboard, it moves to the right and down"): ☰ > MIDI map
  puts a small panel under the top bar; the page stays live under it, tabs included. What you touch is where the
  next controller key lands: a pad (then the next pad, right and down, to the end of the bank), a Padiano key (then
  the next key up, in key only when the Padiano is), or a synth knob (then the next knob the page shows; knobs take
  control changes, so any knob, slider or wheel that sends CC). Skip passes one; Clear empties the map. A mapped
  key plays its target exactly like a finger (pad taps pick the pad and record; Padiano keys play chords and obey
  Hold). Pads map by their place in the bank on screen, like notes 36 to 51 always did; unmapped notes keep the
  old rule. The map lives on the phone (prefs `midiNotes`, `midiKnobs`), not in the mess. Not built yet: mapping
  buttons (Play, Rec, the dock), velocity, a controller knob on pad filters or XY, and a map per controller.
  The MIDI reader also skips program change and channel pressure bytes now (one data byte each; they used to
  shift every pair after them). No hardware here: the tests feed notes and control changes in software.
- 2026-11-14 Full test pass (Tyler: "a full bug test and usability test as well as design test"): every test screen
  read by eye, plus a new `AuditTest` that walks every page, sheet and menu at 360, 411 and 673 dp and lists small
  buttons (under 32 dp), cut-off text, text under 10 sp and controls off the right edge, to
  `usability-<width>.md` in the test screens. Fixed from it: the bank row goes to two rows under 352 dp; the Sample
  sheet's tabs are sized by their words and Effects is FX there; Favorites is Starred; Octave down a size smaller;
  the Padiano's Rows on its own line; "Env to pos"; the keys bar's ▴ is 44 dp wide. A MIDI key on an empty pad
  does nothing (a finger there opens the jars; a stray controller key should not).
- 2026-11-14 Second test pass, from the audit's first numbers and its pictures at 360 and 673 dp. The first run's
  "cut off text" column was wrong (hasVisualOverflow is true for nearly every label with this app's line height);
  it now means a line that ends in an ellipsis or dropped lines. Widths are now 344, 369 (about a Z Fold's cover
  screen), 411 and 707 (about a Z Fold opened), and at 369 and up the words a player steers by must not be cut
  off or the test fails. Fixed: `Btn(tight = true)` (4 dp side padding) for buttons that share a row by weight
  (top bar, Play tab views, Sample tabs); Sounds views wrap at their own widths; pad names are sized from the
  pad's measured width (words broke mid-word at 360; bigger names on an opened Fold); the words under dock
  buttons are `DockWord` buttons 32 dp tall and the dock's width (they were about 24 by 13 dp); one-letter
  buttons are at least 40 dp wide. Notes now report the screen's dp size, view size and dock state. Left on
  purpose: the effect buttons' 24 dp pencil corner (bigger would take playing surface).
- 2026-11-14 Third pass, from the corrected audit at 369 dp: Synth view chips sized by their words; "Oct down"
  (was Octave down) and effect names of 10 letters or more a size smaller; "Hear steps on tap"; the slices
  buttons wrap; the keys bar's button is tight; the synth "On pad n" button says what it replaces in a line
  under it; ↶, ? and ☰ are weight .55 in the top bar (32 dp at 369). Still open, needing Tyler's call: sound
  names in the Steps list are cut at every width (the name column is fixed), a Padiano's title is cut when its
  sound's name is long, and pad names go down to about 8 sp for long words on a Fold's cover screen.

## Control map

Every control's one home, any second access point and why (BT-1). The dock and My Desk are shortcuts you choose,
so they never count as a second home. `design/exceptions.txt` holds the same reasons for the design check test.
Rewritten 2026-12-23 (guide update) after the Dec 23 cards: holds open settings (MM-P210), Bail is the Pads tab
(MM-P207), Click and Count are one key folded (MM-P206), What the FAQ is in the menu folded (MM-P205), the words
of MM-P215 (Throws, Pads, Sounds, Padiano, Pad settings, Seq).

| Control | Home | Also at | Why the second spot |
|---|---|---|---|
| Play, Stop, Rec, Undo, tempo, loop key | Top bar | Desk transport piece; the Face's Rec (forehead) and Play (temple) | Shortcuts you choose; the Face's are part of playing it |
| Undo's moves (tap the last change, swipe left a bar, right a loop pass, up Redo, hold everything since Play, hold and tap a pad) | Undo key | Redo in the ☰ menu | The menu row is for a player who has not learned the swipe |
| Undo after a clear | Top bar | The clear's message | Right where the clear happened, for a few seconds |
| Rec's moves (tap arms, swipe down Automation, swipe left Capture) | Rec key | Automation switch on Perform, Master; the Face's Rec | Automation's switch shows its state; the Face's Rec is part of the face |
| Capture | Rec, quick swipe left | none | |
| What the FAQ | Top bar from 560 dp; under 560 dp the ☰ menu's first row | none | One home per width (MM-P205) |
| Quick note (the ladybug) | Menu key's corner | Swipe down on the Menu key | The same key, the swipe is quicker while playing |
| Notes for Claude, Messes, Settings, Learn, aRPGio, Redo | ☰ menu | none | |
| Mouth control | ☰ menu | Mouth key on the perform row or side dock (hold for its settings) | Shortcut you choose |
| MIDI map | MIDI key on the bottom bar | ☰ menu | The bottom bar shows only on Pads, My Desk and Synth; the menu reaches it from any page |
| Click and count-in | Under 560 dp: one key beside the banks (tap the click, swipe up or down the count-in); from 560 dp: Click and Count keys in the top bar | Tempo sheet (Click) | The click sits beside the tempo it clicks |
| Back to the pads (close everything) and the clean screen | Pads tab: tap, swipe down | Back closes one thing at a time; the strip at the bottom brings the bars back | |
| Hold | Bottom bar (Pads, My Desk, Synth) | Side dock, desk Hold piece; the Face's silver fillings hold its teeth | Shortcuts you choose; the fillings belong to the face |
| Hold's count and Let go | Hold the Hold key (a ring fills): its settings tray | Key panel; side dock COUNT | The key panel holds everything about notes |
| Repeat and its moves (tap Arp up-down, swipe up Repeat, down Arp up-down, left Arp up, right Arp down, hold the Repeat menu) | Repeat key on the bottom bar | Classic side dock RPT; remap rows in the Repeat menu (THE REPEAT KEY); desk Repeat piece | The same key in each layout; the menu is where each move is changed |
| Repeat's rate and pattern | Repeat menu (hold Repeat) | Perform row rate and pattern readouts | Changed while playing, so on the row too |
| Chords on or off | Chords key on the bottom bar | none | |
| Root, scale, chord type | The key on the bottom bar (key panel) | Roll, desk Scale piece | Roll places and folds notes by the scale; desk is a shortcut |
| Notes, In key, Chords | Every Padiano's header switch | The Roll's same switch | One setting for both, shown where you play notes |
| Force into key (Nearest, Up, Down) | Settings, Playing | FORCE word in the Padiano header (a sign, not a key) | A reminder that it is on, so a moved note never feels like a bug |
| Snap Off, Snap, Glide | Every pitch Snap key (dock wheel, wheel tray, knob card, synth body readouts) | none | One setting, shown on each control that moves pitch |
| Pitch wheel and filter | Perform row (sideways: quick swipe up for their settings) | Side dock (upright, their settings keys under them); desk pad filter piece; XY targets | Held while playing, so their settings are a swipe, not a hold (MM-P210) |
| Throws | Perform tab, Master | Throws key on the perform row or side dock (a panel under the pads); desk Master throws piece | Played live from the pads page; the desk is a shortcut |
| Duck | Perform tab, Master, under the throws | none yet (a live panel knob waits on the live builder) | |
| Settings of a thing | Hold it (a ring fills): one tray at the bottom with its title, fold tab and screw | Its screw or screwdriver key; Classic: Menu, then tap it | The screw is a visible shortcut; Classic keeps its old way in (MM-P210) |
| Bank 1 to 4 | Bank worm on the Pads tab | Steps, Roll, Mixer | Each page shows that bank's pads; switching tabs to change it would break the flow |
| Loop letters A to H | Loop strip (the caterpillar, from the loop key) | Loop key swipes up and down; Song palette | The swipe steps one loop while playing; the palette paints the song |
| Loop tools (+ Bar, - Bar, Clone to, Double, Clear loop, Bottle it, Auto) | Loop strip | Loop key swipes (left doubles, right clones into the next loop) | The swipes work from any page while playing |
| Song | Loop strip, Song side | none | |
| Pad swipes with a sound (up Mute, down Padiano, left Sample sheet, right FX) | The pad (Settings, HotKeys sets each) | Edit tray drawers; Mute key | The swipes are the quick way; the tray holds everything |
| Empty pad swipes (left a synth, up Sounds, right record after a count, down record now) | The empty pad itself | Tap the pad (record above the slash, pick below), Edit tray Record onto it | The swipes are the quick way; a tap does what it always did |
| Edit tray (Sound, FX, Padiano, Mod, Pad settings) | Swipe a pad right, then Edit on its FX strip | HotKeys swipe set to Edit tray; Classic: Menu, then tap the pad | One home per layout |
| Pad settings (mute, solo, route, move, FannyPack strips, clear) | Edit tray, Pad settings drawer | Hold a sound's name in Steps; Classic pad menu | Steps' names are not playing surfaces |
| Sample sheet | Swipe a pad left | Edit tray Sound drawer; Roll's Sample key; Sounds row | Each starts from the sound on that page |
| Padiano | Swipe a pad down | Edit tray Padiano drawer; Synth tab; desk Padiano piece | |
| Mute | Swipe a pad up | Mute key (hold it, tap pads); Pad settings | The key mutes several at once |
| Record a sound | Empty pad (top corner, swipes right and down) | Edit tray Record onto it; Sounds mic (into Your Workbench); Live tab | Sounds records into the Workbench, not onto a pad; Live records through effects |
| Pick a sound for a pad | Empty pad (bottom corner, swipe up): Sounds for pad n | Sounds tab, Put on a pad; Edit tray Swap sound; the Face's picker | Each starts from where you are |
| Hear it | Edit tray Sound drawer | Sounds, Sample sheet | Each hears the thing on that screen |
| Share a sound | Edit tray Sound drawer | Sounds, Sample sheet (as WAV) | Same: each shares what is on that screen |
| Face and Beatbox | The row under the pads | Settings, Pads tab shows (the Face as the start) | Settings picks what the tab starts on |
| Face Skin key | The Face, bottom left | none | |
| Face Edit key | The Face, bottom right | Hold a part for a second | The hold picks one part's sound; Edit picks many in a row |
| Live play (Hear me live) | Live key under the Rec strip (Pool, Pedals, Vox) | Hear me live in the Pool's live panel | The panel holds the delay test that unlocks it |
| Live Rec, Count, Clean, Dry room | The Live tab's Rec strip | Count is the same count-in as Play | |
| Layer | Pool, beside Rec | none | |
| Pedal and organ knobs | Their screw (a tray at the bottom) | Hold the pedal or organ | The screw is the visible shortcut (MM-P213) |
| Mic level and input lamp | The Pool's live panel | The input lamp, small, in the Live key row | Seen while playing on any part |
| Old reverb, Throws reach my voice | Settings, Sound and speed | none | |
| Pads grow into free room | Settings, Look | none | |
| Pick throws and Smash to Desk | Under the master throws (Perform's Master plate, the Throws panel), once My Desk is open | My Desk + Add, Master throws | Add builds the same piece from the desk side |
| Desk piece Full, Half left, Half right | Piece screwdriver menu, ACROSS | Drag the piece's pink corner | Resizing by hand still works; ACROSS lands exactly on full or half |
| Kids drum maker | Kids mode: the Drums jar's second page (Mine) | Tap an empty drum (listens for that one noise) | One missing drum without making the whole set again |
| How-to text | Off since Nov 22 (no key turns it on) | What the FAQ | What the FAQ explains every control instead |

## The idea

Keep the Mess Machine on the site as the place where ideas get tried, and make the phone app the version you play. Both read and write the same mess file, so the two never drift into different instruments.

## Pillars

1. **Timing first.** A drum machine that drags is useless. Every step, swing, repeat and arp note is counted in audio frames inside the engine, never by a screen timer.
2. **Same mess, both places.** The app saves the site's v3 sequence JSON. Sound keys match the site (`samples/basement-kick.wav`, `qb:stwretch-hit`).
3. **Hands on the pads.** Pads fire on touch down, multi-touch works, and the controls you reach for while playing (play, rec, repeat, undo) stay on screen.
4. **The site's look.** Chunky stickers with hard shadows, Archivo and Bungee, the jar colours and the jar art.

## How it is built

| Part | Where | What it does |
|---|---|---|
| Engine | `app/src/main/java/.../engine/` (Java) | Voices, the clock, swing, song mode, note repeat, arp, recording, the master bus, offline bounce. No Android code, so it is tested on a plain JVM. |
| Project | `engine/Project.java` | The mess: 64 pads, 8 loops, song lane, edits. Reads and writes the site's JSON. |
| Library | `engine/Library.java` + `assets/sounds/library.json` | The 433 bundled sounds. Qbldy and Heap sounds are slices of sprite WAVs, decoded when first used. |
| Audio out | `AudioOut.kt` | An `AudioTrack` in low-latency float mode on its own high-priority thread. Starts with a two-burst buffer and grows it only if the phone underruns. |
| State | `AppState.kt` | Everything the screens read; every edit rebuilds an immutable snapshot for the engine, adds an undo step and autosaves. |
| Screens | `ui/` (Jetpack Compose) | Pads, Steps, Roll, Song, Sounds, the doctor's table, tempo, messes. |

How the UI and the audio thread share the mess: the UI owns the `Project`. After each change it builds an `Engine.Snapshot` (an immutable copy of what to play) and swaps it in. The engine never touches the `Project`. Live hits go to the engine through a lock-free queue, and recorded hits come back through another one.

How a sound plays follows `voiceEd()` on the site: trim, reverse, tune and fine, one-shot or gate, loop, attack and release, volume, pan, tone (low or high pass), normalize, choke groups.

## Built in 0.1

- Pads: 4 banks of 16, multi-touch, an empty pad opens the jars, the selected pad shows its sound with swap, doctor, hear and clear.
- Keys mode: the grid becomes the selected sound in any of the 10 scales and 12 roots, with chord modes (triads, 7ths, power, and the eight chord sets from the site).
- Steps: per-bank rows, mute, solo, 1 or 2 bar loops with paging, dots for roll notes.
- Roll: two octaves around the sound's own pitch, scale-coloured rows, fold to scale, note lengths 1, 2, 4, 8, chords drop as a stack.
- Loops A to H: copy, clear, length.
- Song lane: up to 64 bars, paint with a loop or a rest, chain your loops.
- Transport: play/pause, stop (stop twice to cut every sound), record, tempo with tap and swing, click, note repeat at 1/8, 1/16, 1/32 with repeat or arp up, down, up-down, random. Undo and redo (80 steps).
- Doctor's table: waveform with drag trim and every setting above.
- Messes: autosave, save, save as new, open, toss, new, import a site mess file, share a mess file, bounce a loop or the song to WAV and share it.

## Piano keyboards

Hold a pad for its menu (like a right click: Piano, Doctor it, Hear it, Swap sound, Star, Clear pad). Piano drops a keyboard right under that pad's row and lights the pad's bottom edge; one per row, so four pads, a piano, four pads, a piano. The grid itself never changes. Each covers C3 to C5 around the sound's own pitch (C4), shows about an octave and a half on a phone with ◀ ▶ to shift, plays with several fingers and slides, shades keys for the scale and tints the root, and follows the chord mode.

In-scale keys glow softly, out-of-scale keys dim, the root gets a pink dot. Chords can Play (the whole chord sounds) or Show (only the pressed note sounds; the chord's other notes light up to play yourself).

## Hold

Hold +/- sets how many notes keep sounding after you lift (1 to 8). The first N notes hold, later ones play normally, pressing a held note again lets it go, Let go releases all. Held notes keep feeding note repeat and the arp. Works on the pianos and in Keys mode.

Hold is a one-tap switch on every piano and in the keys bar; + and − (1 to 8) set how many notes hold, and switching it off lets them all go.

## Pad filters

Every piano has a strip under it: a low pass filter on that pad only (its live notes, held notes, repeats and its steps). Left closes the cutoff, up adds resonance. Lifting glides it open again unless Stay is on. In the engine each pad has its own cutoff and resonance gliding once per block, and each voice keeps its own filter memory, so other pads are untouched.

## Your Console

A page Tyler builds from pieces: transport, pads, one row of pads, a piano for any pad, a filter for any pad, Hold, all nine effects or one, the master filter pad, repeat and arp, loops, scale and chords, beat light. Edit mode moves (▲ ▼), sizes (S M L), sets half width (two side by side) and points pianos, filters and single effects at a pad or effect. It starts as a Perform layout (the performance effects page) and is saved in the phone's settings. Pieces stack; free dragging and patching one control to another are not in yet.

## Recording and sharing sounds

Hold a pad: Record onto this pad (mic straight onto it, red bar to stop, take kept in Your Workbench), Keep in Your Workbench (the sound as set, baked), Share this sound (a WAV through Android's share menu). Workbench rows have Share too. The site's shared Donated jar runs on claude.ai storage, which the app cannot reach, so sharing to others goes through files.

## Finding sounds

The picker sorts by instrument type (kicks, snares and claps, hats and cymbals, percussion, bass, keys and stabs, leads, pads and drones, voices, FX, chops) and feel (punchy, long, dark, bright, tonal, gritty, busy), plus By jar and Favorites. Types come from names where they say it and from the audio for the Heap's song chops (`tools/classify_sounds.py`); the Heap sorting is rough.

## Next

The 2026-11-10 review replaced the old list (items 1 to 4 were built by build 7). Its items are MM-1 to MM-24 in
https://claude.ai/artifact/QoAq7LzDGYD8XNyDDjPRHS; the order is in Now above.

## Notes for Claude (the bug button)

The 🐞 button opens the notes panel. A note has a category (Bug, Tuning, Feature, Question, Discuss with a topic, Wishlist), text typed or spoken through Android's speech app, and is kept on the phone. Send opens GitHub's new-issue page filled in with the note, the build, the phone, the audio buffer and underruns, a summary of the mess, the last 40 or so actions and any crash trace; Tyler taps Submit. Claude reads the `from-app` issues, answers in comments, and Check for replies pulls those comments back under each note. Triage rules are in CLAUDE.md and match the bug-testing skill. The start guide (what changed, what to try, what is not in yet) comes from `assets/guide.json` and shows once per new build.

Trade-off: the repo is public, so notes are public. Making it private would hide them, but then the app could not read replies without a sign-in.

## Not carried over from the site yet

- Creature cards and the Ring (the sound battle game). A big port; waiting on Tyler.
- Jams and duels: they run on claude.ai's shared rooms for signed-in viewers, which a phone app cannot join.
- Saving to the site's cloud: replaced by files. The site has Save as file and Open a file; the app has Share this mess and Open a mess file.

Everything else from the site's Mess Machine is in as of build 7: the live FX bus and filter pad, the keys strip, Your Workbench (import, mic, resample, saved edits, chops), doctor zoom, snap, loop preview, fit to tempo and chop to pads, Random drums, chord sets that move the scale, and starred sounds.

The site's source is kept in `site/` (build with `python3 build.py` next to the site's samples, images and loops, which live in the app's assets and the published pages).

## Differences from the site, on purpose

- Workbench sounds (chops, resamples, uploads, mic takes) live in the site's browser storage, so they do not come across yet. Those pads load empty and the app says how many.
- The phone has no keyboard shortcuts for pads.

## aRPGio mode (MM-P78, Dec 13; Tyler named it Dec 14)

The game is a switch in the same app (Settings, Mode: Full or aRPGio). The code still calls the mode Hunt; "the Hunt
screen" (MM-P81) is its capture screen. Tyler, Dec 14: "Hunt mode was supposed to be a special screen... for capturing
sounds that shows spectrographic analysis... band pass and low pass and high pass to isolate parts of the sound", and
the Ring is where cards battle. Mimic battles stay, and against humans too once accounts exist. Rules live in `core/engine/Hunt.kt`, screens in
`ui/HuntScreen.kt`, the lock switch and mode switch in AppState's Hunt section.

- Full mode is never locked: `huntAllows` returns true whenever Hunt is off. Every lock calls `huntLocked(gate)`.
- Hunt keeps `hunt/current.json`, `hunt/messes/` and `hunt/career.json`; Full keeps its own files. A mode switch
  stops playback, saves the open mess where it belongs and opens the other mode's mess.
- Start: four sounds (`Hunt.Career.STARTER`). XP: win 30, loss 10, capture 15. Level = 1 + floor(sqrt(xp / 20)).
- Gates (level): four pads, Steps, capture 1; pads 5 to 16, click 2; FX vials 3; Hold and Repeat 4; Padiano and the arp 5;
  Chords 6; banks 2 to 4 at 7; Roll 8; Synth 9; Perform (master throws) 10; Automation and Mixer 12; Synth Full and
  MIDI 15.
- Cards: card level = 1 + floor(sqrt(cardXp / 12)) (the site's ringLvl), 6 card XP per battle. Sockets at card levels
  2, 4, 7 = FX vials that pad shows in Hunt. Stats +3 a level, capped at 130. Never volume.
- Mimic battle: `Hunt.phrase(seed, keeper)` (always a downbeat, more hits for later keepers), answer on four pads,
  `Hunt.score` (same slot, one step either way, extra hits count against), 60 wins. A win: the keeper's seal (the next
  keeper opens), XP and one unowned sound from its jar.
- Hunt screen (MM-P81): live spectrogram while the mic listens (Android), then the take's picture with the band you
  keep; the low pass (top edge) opens at level 2, the high pass (bottom edge) at 4, sliding the band at 6. The card
  of the isolated sound updates as you cut. Keep saves to Your Workbench and makes a card.
- Tool cards (Tyler, Dec 14: "utility cards like Hold, Arp, Chord... use them in mimic... and in Ring battles to
  modify/improve your cards"). `Hunt.Tool`: Click (level 2), Hold and Repeat (4), Arp (5, a new gate: Repeat's up and
  down patterns lock until then), Chord (6). Your level gives the card and the card is the tool: one system, no
  separate drops. You bring one into a mimic battle (Hunt sheet, tap to bring, `huntTool` saved as "hunt-tool").
  Presses are recorded with how long they are held (`Hunt.Press`), and `Hunt.answer` turns them into hits by tool:
  Click widens timing to two steps; Hold (once a battle, up to half a bar) counts every hit the keeper plays on the
  held pad; Repeat plays every other step while held; Arp climbs the pads a step at a time while held; Chord makes one
  tap on a keeper's chord count for all its notes. The keepers make the pick matter: from the Foreman on they play a
  four-step run up their pads (the arpeggio), from the Choir Director one chord, the Garage Band two. The engine test
  checks every tool answers its pattern and that mashing or holding every pad never wins with any tool.
- This covers the arpeggio ideas B (arp battles) and C (the arp as a level reward). A (arps in the Ring) waits for the
  Ring: there a tool card sockets into a creature card for a fight (Arp: three quick weaker hits; Chord: the team
  hits together; Hold: guard; Repeat: a second hit next turn; Click: move first). Not built.
- Open (Dec 14): whether Hunt can also hunt inside your own recordings and imports (Tyler unsure; mic only for now).
- Next: the Ring (MM-P79), card XP from your own loops, mimic battles against people and MM-P80 Daily Monstrosity
  once accounts exist.

## Wishlist

- 2026-12-22 (build 406) Tyler: explore a more tactile pitch tool that can be dropped onto the Desk instead of living on the sidebar ("a little bit of exploring to be done").

Ideas Tyler tags "wishlist" go here, not into the build.

- 2026-11-17 (build 83) A Compact layout: tighter gaps with finger-sized buttons, in place of shrinking everything
  with view size (Tyler plays at 70 to 80 percent, so every button is 20 to 30 percent smaller in real size).
- 2026-11-17 (build 83) A finer time grid than 16th steps, so triplet repeats record as plain hits and fast wubs in
  the automation view are exact. A deep engine change; it sits behind several notes.
- 2026-11-17 (build 83) Sets you build yourself (Maschine's User Chords). The 12-slot sets shipped Nov 22.

- 2026-11-03 (site) Mess Machine as a standalone Android app: done, this repo (builds 1 to 56).
- 2026-11-10 (build 68) Jam station brain: Mess Machine as the hub of a jam setup (Tyler's jam idea). Many MIDI
  devices at once (a USB hub, or daisy-chained over MIDI thru), each new device expanding the setup instead of
  replacing it. A built-in mapping tool that pre-maps intelligently, not only custom maps: across devices and
  inside one (say two keyboard zones and two pad zones on one controller, each its own instrument). Key and
  tempo shared by everything plugged in.
- 2026-11-10 (build 68) Cheap hardware that mirrors the app, ideally mass produced: (1) keys with mod wheel,
  pitch bend, a filter control and four buttons for instrument select and octave; (2) a 9-pad drum pad with even
  fewer buttons; (3) an XY control surface. The aim is that the app's moves (pads, Padiano, XY sphere) feel real
  outside the screen.
- 2026-11-10 (build 68) Several Padianos (piano rolls) open and playable at once, each with its own effects,
  while drums still play; plus the keystroke and touch handling work that multi-layer live play needs. Tyler sees
  the circle-to-XY sphere and layered Padianos with drums as the most unusual part of the app.

## Cancelled

Ideas Tyler has cancelled. Never propose these again.

- 2026-11-22 Hold a pad to sample (EP-133's Sample switch). Cancelled by Tyler.
- 2026-11-22 Scenes with a crossfade. Cancelled by Tyler (XY and the throws sweep many things at once).
- 2026-11-22 Four colored macros per screen (OP-1). Cancelled by Tyler (a second mapping system on top of MIDI map).
- 2026-11-22 Follow actions on loop letters (Ableton). Cancelled by Tyler (the Song lane chains loops).
- 2026-11-22 Ableton Link. Cancelled by Tyler (MIDI clock covers his gear).
- 2026-11-22 A reorderable FX chain per sound. Cancelled by Tyler (saved FX sets and the vials cover it).

## Plan agreed 2026-11-09 (builds after 30)

The proposal doc (claude.ai artifact 7DvA8tAeAYSUofSab1sWFG) is the short version; this is the full spec. Tyler's notes #1 to #6 are on GitHub.

### Build A: fixes and safety
- Pads redraw after any change (#6). Cause: Compose strong skipping skipped screens whose only input is the AppState object; they now read the change counter.
- Hold holds one-shots (#4): a latched note on a one-shot loops its trimmed part while held. Doctor choice per sound, "When held": loop it, hold the tail (freeze near the end), or play once.
- Hold "Last" (#1): a Hold count below 1. Only the newest note holds; the next note replaces it.
- Tabs, sheets and menus act on lift with a short (about 150 ms) slide or fade (#5). Pads and keys still fire on touch down.
- Pad menu: hold still about 0.45 s, then lift. Any move over about 10 dp cancels it, so drags and circles never open menus.
- In key only (scale setting): the Padiano hides out-of-key notes; chords use only scale notes.
- Empty pads: the top corner records, the bottom corner picks a sound (note #14). Mode: tap to start, tap again to stop (default) or hold to record. (The old "Empty pads record" setting is gone, build 105.)
- Beat pulse behind the whole screen: off, soft or full (View size area of the menu).
- Scrolling: anything you play (pads, Padiano, XY, sliders) never scrolls the page. Everything else scrolls with one finger; the scroll bar always works; Lock turns scrolling off.

### Build B: Padiano, Glide, the dock and Lock
- Piano becomes Padiano everywhere. Layouts: Squares (default, one row of small squares) and Keys (the old piano).
- Padiano settings: semitones shown, 7 to 36; height S M L. Squares are never narrower than 22 dp; past that they wrap into even rows.
- Glide: switch plus 0 to 1 s time, per pad, on the Padiano header and in the doctor. Legato only option. Off for drums by default.
- Side dock on the left edge, folds to a tab: Lock, Hold, filter and resonance sliders (target the mix or one pad), XY preset picker, and any of Repeat, Hush, Rec, one effect, beat light.
- Lock freezes the page (no scroll, tabs, menus, sheets, undo); playing still works. It also asks Android to pin the screen (Android asks each time). Hold the lock 1 s to unlock; unlocking unpins.

### Build C: effects, routing and XY
- Perform effects become editable: tap to hold, slide to set the amount, press and hold for settings (amount, tempo-synced time, tone, behaviour: held, stays on, follows slider).
- Doctor effects per sound: Reverb, Echo, Dirty, Crush, Chorus, Wobble. Reverb and echo are shared sends. Save as new bakes them in. The site plays them plain.
- Routing: each pad goes to the Mix or one of 4 FX buses. Stutter, tape stop, gate, ring mod and octave down get per-pad versions. Every effect, slider and XY direction picks a target: this pad, a bus, or the Mix.
- XY belongs to the pad (set from the pad menu). Two-way (zero bottom-left) or four-way (zero in the middle, dead zone, M and L sizes only). Springs back or stays. Ring or square, S M L. Each direction has its own range.
- XY targets: pitch (scale steps by default), filter, resonance, volume, pan, attack, release, start point, doctor effects, glide time, repeat rate, per-pad versions of the mix effects.
- Draw a circle on a pad or a Padiano note: a mostly clear sphere appears over it, reaching past the pad's edges, until you lift. On one note it moves that note only where it can (pitch, filter, volume, pan, sends).
- XY presets: Sweep (X filter, Y res), Dub (right echo, up reverb, left filter down, down crush), Bend (right pitch up, left pitch down, up chorus, down wobble), Lo-fi (X crush, Y dirty), Scrub (X start, Y pitch in scale steps), plus your own saved ones.

### Build D: M(ess)(y) Desk and deeper menus
- The Console becomes M(ess)(y) Desk (tab label DESK): Arrange mode, drag pieces on a grid, resize from a corner, float and overlap, pin. Several saved layouts, switchable from the dock.
- Motion recording: with Rec on while playing, XY and slider moves record into the loop and play back.
- Menus everywhere (#2): sound names in Steps and Roll, loop letters, song bars, picker rows, jar tiles; hold then lift.
- Pitch strip in Steps (#3): tap a sound name for a one-row Padiano under its row; pick a step, then a note.

### Status (2026-11-10)

All four builds are in (builds 31 to 40), each with big-test flows and engine tests. How they turned out:
- Hold on one-shots loops the trim by default; the doctor's When held picks loop, tail or once.
- Padiano squares: 22 dp minimum; past that they wrap into even rows.
- The dock sits in a row beside the page (it never covers pads). Lock blocks scrolling, tabs, sheets, menus, undo and back, and asks Android to pin.
- Engine: per-voice dirty, crush, chorus and wobble; two shared spaces (reverb and a tempo echo) fed by sends; per-pad and per-bus perform effects; live per-pad modulation (pitch, volume, pan, sends, gate, ring, tape, stutter, roll) with rates interpolated inside each audio block. Render cost rose from about 2.7 to 5.8 ms per second of audio.
- Effect settings open from the ✎ corner, because pressing and holding an effect is how you play it.
- XY setups are saved in the mess under padOpts; your own presets live on the phone.
- Circles: a finger must turn most of a full turn and travel 36 to 40 dp. On a Padiano note, the sphere moves that note's pitch and level; everything else moves the whole pad.
- Desk: a 12-column grid with 24 dp rows. Pieces clip instead of scrolling inside the page; resize to see more. Layouts are saved on the phone, not in the mess.
- Motion recording records XY moves (including filter and resonance) per step; dock sliders and effect buttons don't record yet.
- Menus: Steps names, the Roll pad name, loop letters, song bars and picker rows. Jar tiles have none.

### Known trade-offs
- Starting a circle on the Padiano can touch a neighbour note before the circle is recognised; it then snaps back and silences the stray note.
- The pad still sounds on touch before its menu opens (same as before).

## Overhaul (agreed 2026-11-10)

Proposal doc: https://claude.ai/artifact/2vcp2CcSo4nXTmVskaCpTS. Tyler said build it all (2026-11-10): Play tab
with a switch between the default Pads page and My Desk; Hush gone; dock folded by default; Minor on C;
pad card gone; Steps one row (unanswered, taken as yes); help behind ?; all five utility ideas; pad buzz. Short version: one home per control (dock and desk
become shortcuts you choose), one 48 dp top bar, dock folds to an edge handle, Pads and Desk merge into
one Play tab, Steps one row per sound, four button tiers, help behind a ? per screen, no allocation on
the audio thread, targeted redraws with strong skipping back on. Build order: Smooth, Room, Tidy, Useful.

Built 2026-11-10 (builds after 47): Smooth (no allocation on the audio thread for click, arp and roll;
3-burst start buffer; chord tones fold onto the visible Padiano), Room (one-row top bar with ☰, Hush gone and
Stop twice hushes, dock folded with a swipe handle and its own repeat rate, Settings sheet, how-to text behind ?
and shown once per page), Tidy (Play tab with Pads / Keys / My Desk, pad card gone with Mute, Solo and Resample in
the pad menu, Steps one row per sound, slim Padiano header, Doctor tabs, button tiers, Undo on every clear, lock
edge, C minor default), Useful (1/2/4/8 bar loops, hold then slide to swap pads, desk copy/rename/delete, mess
pictures, Share the song, pad buzz). Not done: re-enabling strong skipping (needs every screen on targeted state);
pad menus still play the pad because pads play on touch.
