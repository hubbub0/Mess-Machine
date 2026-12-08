# Night Dec 7, stage 6: MM-P20 synth objects

## MM-P20: the Synth page's Simple view becomes a Mouth, an Eye and a Letter

Built. On the Synth page, Simple view, Analog engine, the seven knobs (Wave, Cutoff, Resonance, Env amount, Drive,
Attack, Release) are now three drawn objects in a row, with a readout under them. Full view and the FM, Wave, Drum,
Pluck and Grain engines keep their knobs.

- New file `ui/.../ui/SynthObjects.kt`. The geometry is ported from the approved mockup (160 by 150 drawing units per
  object, scaled to the object's width). Shaky pen: every path is flattened to points and pushed by smooth noise that
  depends only on position (no per-frame randomness). Marker fill: a clipped diagonal-stripe brush (a repeating linear
  gradient at -32 degrees, solid band plus half-strength band) inside a wobblier copy of the part, rising from the
  bottom of the part to its knob position.
- Mouth (lime): the lips are Wave. The lower lip is the actual waveform, and the lower teeth stand on it and morph
  between round nubs (sine), a V (triangle), fangs (saw) and blocks (square).
- Eye (teal): lid is Cutoff (low and darkened when shut, a thin fold when open), spiral iris is Resonance (more turns
  and more colour), the hairy brow is Env amount (bipolar: raised for plus, furrowed for minus), Drive adds red veins
  and fills the bag under the eye. The bag is my addition so Drive has something to fill (the mockup's Drive had no
  fill area).
- Letter (teal): left of the page Attack, right Release; the page's top edge is the envelope. Flap with a row of
  teeth, stamp with a spiral eye, dripping wax seal.
- Each part is the same control as the knob it replaces: `state.setSynth` (drags commit on lift, so one drag is one
  undo), the knob's curve (`toKnob`/`fromKnob`) and feel (whole range over 200 dp of vertical drag), double tap resets
  to the parameter default, a tap calls `state.midiAim(MidiTarget("knob", pad, 0, id))` exactly like a knob.
  Automation and XY go through the same calls as before; nothing new was needed.
- Readout: while a part is held it shows the name and `pm.show(value)` (the knob's words), coloured; otherwise the
  last part touched, dimmed. In the MIDI map it shows "TURN A KNOB" or the mapped controller.
- No AppState changes. No Platform changes.
- Tutorial "Make a synth" now points at `obj-cut` (the Eye's lid) instead of `knob-cut`.

## Tests

- `NightStage6Test.kt` (368 x 905 dp, Specimen): drags all seven parts and checks each turns only its own value,
  checks the readout while holding, double tap resets Resonance, a tap aims the MIDI map at the brow and a controller
  knob then turns Env amount, Full view and FM keep knobs. Shots `n6-01` to `n6-09`, including Stage and Classic.
- BigTest: `synthTab` and the MIDI map flow now use `obj-cut` and `obj-w1` on the Simple view.

## New test tags (all have FAQ lines)

`obj-mouth`, `obj-eye`, `obj-letter`, `obj-w1`, `obj-cut`, `obj-res`, `obj-fenv`, `obj-drive`, `obj-aa`, `obj-ar`,
`obj-readout`.

## PARITY line

- Synth, Simple view (Analog): Mouth, Eye and Letter objects replace the seven knobs; drag to fill, double tap
  resets, tap aims MIDI. Shared ui/ code, so iOS and web get it with the shared screens.

## Not done / notes for the integrator

- Long press to type a value (knobs have it) is not on the objects. [Certain]
- The colours are `C.Lime` and `C.Teal` (Source and Shape families). If stage 2 renames them, update the two reads at
  the top of `SynthObjects`. [Certain]
- Merge touch points: `SynthScreen.kt` (one `else if` before the Simple knobs), `Faq.kt` (lines before `knob-*`, plus
  the `synthview-*` text), `Tutorials.kt` (two synth steps), `BigTest.kt` (three lines). [Certain]
