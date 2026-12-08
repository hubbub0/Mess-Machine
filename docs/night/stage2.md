# Night Dec 7, stage 2: MM-P15, MM-P16, MM-P17, MM-P27

Branch `night/stage2` (on top of stages 3 and 6). Test: `app/src/test/java/com/tideclock/messmachine/NightStage2Test.kt`
(one flow, 368 x 905 dp, Specimen, with Classic and Stage shots at the end). Shots `n2-01` to `n2-11`.

## Where the colour lives (for merging stages 1 and 4)

Everything is central. A key gets its colour from one function; call sites only state a family by hand when neither
the tag nor the icon says it.

- `ui/Icons.kt`
  - `Icons.all`: every icon's group is now its family key (`transport`, `record`, `play`, `source`, `shape`, `place`,
    `tool`, or `content` for the loop letters and Rest).
  - `enum class Family` (Transport, Record, Play, Source, Shape, Places, Tools) with `color` (the skin's own shade:
    `C.Yellow`, `C.Riot`, `C.Pink`, `C.Lime`, `C.Teal`, `C.Purple`, and bone = `C.Cream`, or `C.Card` on a light skin).
  - `familyOf(iconOrWords)`, `familyOfTag(tag)` (the table of keys without an icon: tabs, banks, Rec, Automation,
    clears, loop readout, key chip, note mode switch, synth engines, sample keys, Menu, Pack, More, Mute, Drop, gears).
  - `tileColor(group)` = the family's colour (the Pro tiles and `tileFill` read it).
- `ui/Widgets.kt`
  - `keyFamily(family, tag, icon, text, tier)`: the one resolver (stated, then tag, then icon, then words; a danger key
    is Record). `Btn` has a new last parameter `family: Family? = null`. `PanelKey` (IconWidgets.kt) uses the same resolver.
  - `lampFor`: amber for on, red (`C.Riot`) for recording (Rec, Automation, Record to pad), oxblood for mute, drop and
    danger keys. No pink or teal lamps any more.
  - `pickHue(onColor)` and `Modifier.pickedOutline()`: a pick-one block wears its family hue (from its icon, else a
    family onColor; yellow is treated as the old "on" and gives none) with a cream outline. Used by `PickSlider` and the tabs.
  - `capTint` now just returns the family colour. `tileFill` = `tileColor`.
  - `Heading` shadow is dark, not pink.
- Stage 1 notes: skins Felt and Paper and Rust still exist here; their own shades are used. Removing them needs no change in
  my code (Family reads `C.skin`). The tabs' block (App.kt `Tabs`) got only `tint = Family.Places.color` plus
  `.pickedOutline()` and a cream plate word.

## MM-P15: one meaning per colour

Built.

- Seven families as above; the icon groups were rewritten to match (see the icon review below).
- Automation key: Record (red) with a red lamp (`AutomationKey`, `family = Family.Record`). Rec's little Automation lamp
  is red. Rec itself is red (Record).
- Padiano key ("Keys" icon, the Pads key on the Synth page, the key chip): Play pink.
- Sample, Re-pitch, Chop, the sample doctor's tools and the synth engines (Analog, FM, Wavetable, Drums, Pluck, Granular):
  Source lime. Sounds icon: lime (the Sounds tab itself is purple, as every tab).
- Menu, Edit, Pack, Settings, gears, Copy, Paste, Share, Mute, Solo, Drop, More, the FAQ, Notes: Tools bone (cream).
  The old gray tiles are cream now.
- Bank chips: purple, the picked bank brighter with a cream outline (`PadsScreen.BankChip`).
- Selected pad: its outline and jar edge are cream (was pink); the pressed ring is cream too.
- Toasts: cream (bone) paper with dark words and a dark outline (App.kt).
- Sheets: `Sheet(state, title, family)`; the heading and the top rule take the family's colour. Pick a sound, Sample,
  Packs, The Vault: Source. XY: Shape. Messes, Welcome, Learn: Places. Mouth: Play. Settings, Notes, Latency, Account,
  Share: Tools (the default).
- Classic button style: a key with a family is its hue, dimmed while off and full while on; a pink onColor lights yellow.
- Content keeps its colours: pad faces, loop letters (group `content`, drawn on bakelite), chord slime.

## MM-P16: swipe wash

Built. `SwipeMarks` and `swipeMarksFor` are gone.

- `ui/Tagged.kt` `SwipeWash`: `edges` (set to `state::swipeWashFor` in App.kt), `live` (the finger), `lens(progress)`,
  `drawWashes(tag)`. Every tagged control draws its own washes after its content: a radial lens squashed to an ellipse
  on each swiping edge, 8% deep and 40% each side of the middle at rest, solid to 40% of its radius, then 55%, then a thin
  dark rim (none on a light skin), clear at the corners. Colour = the family of what the swipe opens.
- `AppState` (stage 2 block at the end): `swipeWashFor(tag)`, `swipeFamily(act)`, `washAll`. Pads wash only when selected
  and loaded; empty pads never. Left Sample lime, right FX teal, down Padiano pink, up Edit tray bone, Mute and FannyPack
  bone, Nothing none. Rec down red, loop readout both sides yellow, dock settings keys (DOCK_FLICK) up bone.
- `setSwipe` turns `washAll` on: every loaded pad washes for 2 seconds, counted once the Settings sheet is closed
  (LaunchedEffect in App.kt).
- While a finger swipes (`watchTouches` in App.kt sets `SwipeWash.live` from the smallest washed control under the
  finger, `washTagAt`), the lens that way swells (26% deep at the swipe line) and the others fade; past the line it grows
  to half the key and stops. Lifting clears it.

## MM-P17: chord slime

Built. `FAMILY_COLORS`, `FAMILY_NAMES` and `familyStripe` are gone.

- `ui/Slime.kt`: `Slime.slimeRun(cells, top, u, seed, sway, name)` draws one run along a row of keys: an even band
  (hard colour changes key to key, each family's slice of each key), a rounded wavy underside, one drip per family
  (one to three a chord). Colours are the skin's lime, sky and orange (Classic: exactly #B6FF3B, #7FD1FF, #FF7A1A). Three
  shapes per colour ported from the Color System page; `Slime.plan` picks shapes so a family's next drip never repeats its
  last one, seeded (same every frame). Sky drips are drawn at 62% length. Drips sway (up to 7 degrees) only while their
  key sounds (`slimeSway`, an infinite transition only while something is held).
- Used on the Padiano squares (one run per row, words moved below the band), the chord slots (name and number moved
  below the band) and the pads in Keys mode (one small run per pad).
- The key panel legend (`chord-families`) now reads SLIME with a swatch of each colour and its shapes (`SlimeSwatch`).
- FAQ line for `chord-families` rewritten; the HotKeys line mentions the wash.

## MM-P27: keys lay out by shape

Built, in `Btn` (panel button style).

- The key measures its own width (`onSizeChanged`) and `keyShapeSide(width, height, tight)` decides: about twice as wide
  as tall (1.9) or more is side by side (icon left, word right); otherwise stacked (icon on top). Before it is measured a
  tight key starts stacked, any other side by side. Height is the key's nominal height, so the choice never flips back
  and forth.
- Sizes: side by side, the icon is as tall as the key's cap (no padding above or below it), so it fills the key without
  making it taller, and the word is 15 sp (13 sp small, was 13 and 12). Icons still snap to whole multiples of their 40
  pixels (crisp): at the test's density long keys go from 20 to 40 dp icons; on a 2.625 density phone from 30 to 46 dp
  (a small long key there is about 6 dp taller for it). A first try with padding grew small keys in the tests and pushed
  the Padiano's keys under the key sheet in BigTest's In key check.
- Stacked (square) keys: the icon takes what the key's own height leaves over the word, never less than before, and the
  word grows with the key's width (10 to 13 sp). Because of the whole-pixel rule this is today's icon size on a narrow
  square key: the next whole step (46 dp on the phone) made every square key about 15 dp taller, which broke BigTest's
  rule that the loop strip's loops stand taller than its keys. So square keys did not visibly grow. [Certain] If Tyler
  wants them bigger, either the keys grow taller or the icons drop the whole-pixel rule. Question for him.
- The Classic button style has no icons, so it is unchanged.

## Icon review (every icon's family)

Fixed groups that contradicted the family: Rec (was transport, now Record), Record to pad, Clear, Auto (moves), Toss,
Skull (were perform/tool, now Record); Sample (was sound/teal) and the synth engines (were their own gray group) now
Source; Menu, Edit, Pack (were perform/pink) now Tools; Keys (was place) now Play; Sounds (was place) now Source; Desk,
the mixer (was place) now Shape; Throws (own group) now Shape; Click, Count in, bar keys (own loop group) now Transport;
Notes (bug) (was place) now Tools; note values (were tool) now Play.

- Transport: Play, Stop, Undo, Redo, Tempo, Wait bar, Now, Count in, Click, Bar plus, Bar minus, Double
- Record: Rec, Record to pad, Clear, Auto, Toss, Skull
- Play: Keys, Hold, Chords, Repeat, Glide, Pitch wheel, Mouth, Octave up, Octave down, Key and scale, Poly, Mono, Note 16th, Note 8th, Note quarter, Note half, Note whole
- Source: Sounds, Sample, Bake, Bottle it, Analog, FM, Wavetable, Granular, Drums, Pluck, Acid, Pizza 2, Pizza 4, Pizza 8, Pizza 16, Cleaver, Sausage, Finger, Chop to pads, Join, Tuning fork, Taffy, Snake, Rat tail, Match, Ghost, Coffin, Cork, Clay
- Shape: Desk, FX, LFO, Filter, Resonance, XY square, XY sphere, Reverb, Echo, Dirt, Crush, Chorus, Pump, Tape, Phaser, Freeze, Sine, Triangle, Saw up, Saw down, Square, Random steps, Wobble, Low pass, High pass, Band pass, Stutter, Tape stop, Gate, Ring mod, Reverse, Steamroller, Fang, Balloon, Side eye
- Places: Play tab, Synth, Steps, Roll, Song, Pads, Step mode, Learn, Messes, MIDI map, Simple, Full
- Tools: Notes (bug), Menu, Edit, Pack, Lock, Settings, Copy, Paste, Share, Star, Move, Mute, Solo, Import, Update, What the FAQ, Close, Drop, Random, Ear, Magnifier, Magnet, Sound, More
- Content (own colours, on bakelite): Loop A to Loop H, Rest

Judgement calls [Guessing, for Tyler to confirm]: Bottle it and Bake as Source (they make a new sound); Steamroller
(normalize) as Shape; Ear, Magnifier, Magnet as Tools; Coffin (Fit) as Source; Simple and Full (the synth's views) as
Places.

## Tests

- `NightStage2Test.familiesWashSlimeAndShapes`: families of Automation, Rec, a clear, the Padiano key, Sample and the
  engines, Menu/Edit/Pack/Settings, bank chips, loop readout; every icon has a family; lamps (amber on, red recording);
  each skin its own shade. Wash: one washed pad of 16 on the Play tab, the right family per edge, Rec and the loop
  readout, an empty pad never washes, the 2 second flash after a HotKeys change, a swipe right past the line floods teal
  (pixel read on screen) and settles on lift. Slime: Plain Major in C draws 11 drips on the chord slots, the plan is
  seeded and neighbours differ, the squares carry slime, the legend shows. Shape: Glide (long) has its icon left of the
  word with a 30 dp or bigger icon, Click (square) has it on top.
- BigTest: the MM-P11 marks check now reads `swipeWashFor`.
- No new tags.

## PARITY lines

- Colour families (MM-P15): seven families, one per meaning; amber lamp for on, red for recording; picked = brighter
  with a cream outline; sheets headed in the opener's family. | ui/Icons.kt (Family), ui/Widgets.kt (keyFamily, lampFor)
- Swipe wash (MM-P16): a colour lens on each swiping edge of the selected pad, Rec, the loop readout and the dock's
  settings keys; swells with the finger, floods to half past the line; all pads for 2 s after HotKeys change. | ui/Tagged.kt (SwipeWash), AppState.swipeWashFor
- Chord slime (MM-P17): one run per row of chord keys, one drip per family, three shapes per colour, sways while it
  sounds; on the Padiano squares, chord slots and Keys-mode pads; legend in the key panel. `chord-families` | ui/Slime.kt
- Keys by shape (MM-P27): square keys stack the icon over the word, long keys put it beside; both bigger. | ui/Widgets.kt (Btn, keyShapeSide)

## Not done / risks

- The Padiano header row (octopus, Glide, XY, gear, close) is about 25 dp wider than 368 dp now that Glide's icon and
  word grew; the last key gets squeezed (still tappable). Stage 1 changes that strip anyway. [Likely]
- Stacked keys (perform row, Click and Count, the Roll's Sample) are taller (40 to 46 dp icons). [Certain]
- The wash is drawn by every tagged control that has edges; others pay one function call per draw. [Certain]
- Not seen on a real phone: whether bone and lime washes read on the gold drum pads (the rim is there for that). [Guessing]

## After merging stages 1, 3 to 6 (night/merge)

- Bail key (`HomePlayKey`, NightStage1Ui.kt): Places purple through `Family.Places.color` (cap, Classic glyph, plate word).
- Ladybug: its listening ring is red (recording), not yellow. The Notes sheet stays Tools.
- Banks: the Earthworm (Creatures.kt) picks in `Family.Places.color` with the cream outline; the caterpillar's used
  loops and the inchworm's viewed bar are Places too, their playing marks Transport yellow. `BankKey` states `Family.Places`.
- Pull bars (`PullBar`, NightStage4.kt): grip and word in the family of the sheet: FX teal, Edit bone, Padiano and the key pink.
- Sounds: Import sounds, Sample the mic and Pad N are Source. Jars keep their own colours (content), picked cream.
- Perform Master/Pad and Steps/Roll/Mixer switches get their hue from their icons (FX and XY teal; Steps and Roll purple).
- Top bar beat flash and the Classic tab rule no longer use pink (cream on the downbeat, purple rule).
- The strip's icon keys (`StripIconKey`) are `Btn`s, so they lay out by shape and take the Synth (Places) and gear (Tools) hues.
