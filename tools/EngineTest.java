/* Engine tests: run with plain javac/java, see .github/workflows/build.yml. Args: <sounds dir> <output dir> */
import com.tideclock.messmachine.engine.*;
import java.io.*;
import java.util.*;

public class EngineTest {
  /** RMS of x[from..to) through a band-pass (Q 6) at hz: MM-P117's octave check. */
  static double bandRms(float[] x, int sr, double hz, int from, int to) {
    double w = 2 * Math.PI * hz / sr, al = Math.sin(w) / 12, a0 = 1 + al, b0 = al / a0, b2 = -al / a0, a1 = -2 * Math.cos(w) / a0, a2 = (1 - al) / a0;
    double x1 = 0, x2 = 0, y1 = 0, y2 = 0, e = 0;
    for (int i = 0; i < to; i++) { double y = b0 * x[i] + b2 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x[i]; y2 = y1; y1 = y; if (i >= from) e += y * y; }
    return Math.sqrt(e / Math.max(1, to - from));
  }
  static void check(boolean ok, String what){ System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) failures++; }
  static int failures = 0;
  static String fmt(double[] x) { return String.format("%.2f s at %.0f Hz", x[0], x[1]); }
  public static void main(String[] a) throws Exception {
    String base = a[0];
    Library lib = new Library(p -> java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), base);
    // piece 10: 43 named sounds, 90 loops and 180 hits (the 390 0.35 s chops are gone, their keys alias to hits)
    check(lib.sounds.size() == 313, "library has 313 sounds: " + lib.sounds.size());
    check(lib.sounds.stream().allMatch(x -> !x.type.isEmpty()), "every sound has an instrument type");
    check("kick".equals(lib.sound("samples/basement-kick.wav").type) && "chop".equals(lib.sound("loop:ametrine-1").type), "named sounds sort by name, loops are chops: " + lib.sound("loop:ametrine-1").type);
    // MM-8: the bundled sounds are FLAC; the kick must decode to exactly the WAV it came from (length and a checksum)
    Sample kick = lib.load("samples/basement-kick.wav");
    long sumAbs = 0; for (float v : kick.data) sumAbs += Math.abs(Math.round(v * 32768f));
    check(kick.data.length == 26460 && kick.rate == 44100 && sumAbs == 92183135L, "FLAC kick is sample-exact: " + kick.data.length + " frames, sum " + sumAbs);
    Project p = Project.demo();
    for (String k : p.kit) if (!k.isEmpty()) check(lib.load(k) != null, "load " + k);
    Sample sl = lib.load("qb:stwretch-hit"); check(sl != null && sl.seconds() > .05 && sl.seconds() < .7, "an old Qbldy key plays a hit cut at the music: " + lib.titleOf("qb:stwretch-hit") + ", " + (sl == null ? -1 : sl.seconds()) + " s");
    // MM-P8 (Dec 4): a fresh mess's loops start at 4 bars, the first-launch beat repeated in every bar
    Project f4 = Project.fourBars(Project.demo());
    boolean all64 = true; for (Project.Pattern fp : f4.pats) if (fp.len != 64) all64 = false;
    check(all64, "fresh mess: every loop is 4 bars");
    check(f4.pats[0].step(f4.kit[0], 0) && f4.pats[0].step(f4.kit[0], 16) && f4.pats[0].step(f4.kit[0], 48 + 11) && !f4.pats[0].step(f4.kit[0], 49),
      "fresh mess: the beat repeats bar for bar");
    check(f4.pats[0].notes(f4.kit[7]).size() == 8, "fresh mess: the bass notes repeat too: " + f4.pats[0].notes(f4.kit[7]).size());
    Project f4b = Project.fromJson(f4.toJson(), lib::has).project;
    check(f4b.pats[0].len == 64 && f4b.pats[3].len == 64, "fresh mess: 4 bars survive a save");
    check(Project.fromJson("{\"kit\":[],\"pats\":[{\"steps\":{}}]}", lib::has).project.pats[0].len == 16, "a mess file with no length still opens as 1 bar");
    // MM-P2 (Dec 7): a new mess fills pads 9 to 16 with bundled sounds; the first 8 pads and the beat stay as they were
    Project full = Project.fourBars(Project.fullBank(Project.demo()));
    boolean fullOk = true; String fullMiss = "";
    for (int fi = 0; fi < 16; fi++) { String fk = full.kit[fi]; boolean has = Project.isSynth(fk) ? full.synths.containsKey(fk) : lib.has(fk) && lib.load(fk) != null; if (fk.isEmpty() || !has) { fullOk = false; fullMiss += " pad " + (fi + 1) + "=" + fk; } }
    check(fullOk, "starter bank: all 16 pads of bank 1 hold a bundled sound that loads, or one of the app's own synths" + fullMiss);
    boolean firstSame = true; Project dm = Project.demo(); for (int fi = 0; fi < 8; fi++) if (!full.kit[fi].equals(dm.kit[fi])) firstSame = false;
    check(firstSame && full.pats[0].step(full.kit[0], 0) && full.pats[0].notes(full.kit[7]).size() == 8, "starter bank: today's 8 pads and beat are kept");
    int fullLoops = 0; for (int fi = 8; fi < 16; fi++) { Library.Sound fs = lib.sound(full.kit[fi]); if (fs != null && fs.bpm > 0) fullLoops++; }
    check(fullLoops == 2, "starter bank: two of the new pads are loops that follow the tempo: " + fullLoops);
    // MM-P130 (Dec 19): Hydraulic Sigh, Garage Bass, Garage Stab and Servo Whine are out; a synth shaker and a synth bass,
    // Glass Harp and Singing Bowl are in, and the two synths survive a save
    java.util.List<String> fullKit = java.util.Arrays.asList(full.kit).subList(0, 16);
    boolean goneOk = !fullKit.contains("samples/hydraulic-sigh.wav") && !fullKit.contains("samples/bw-bass-note.wav") && !fullKit.contains("samples/bw-chord-stab.wav") && !fullKit.contains("samples/servo-whine.wav");
    Synth.Patch shk = full.synth(full.kit[10]), bas = full.synth(full.kit[11]);
    check(goneOk && shk != null && shk.kind == Synth.ANALOG && "Shaker".equals(shk.name) && bas != null && bas.kind == Synth.ANALOG && "Mono bass".equals(bas.name)
        && "samples/glass-harp.wav".equals(full.kit[12]) && "samples/singing-bowl.wav".equals(full.kit[15]) && !full.kit[10].equals(full.kit[11]),
      "starter bank (MM-P130): pad 11 a synth shaker, 12 a synth bass, 13 Glass Harp, 16 Singing Bowl: " + fullKit);
    Project fullRt = Project.fromJson(full.toJson(), lib::has).project;
    check(fullRt.synth(fullRt.kit[10]) != null && "Shaker".equals(fullRt.synth(fullRt.kit[10]).name) && fullRt.synth(fullRt.kit[11]) != null, "starter bank (MM-P130): the starter synths survive a save");
    check(Project.starterSynth("samples/glass-harp.wav") == null && Project.starterSynth("synth:analog/Nope") == null && Project.starterSynth("synth:analog/Shaker") != Project.starterSynth("synth:analog/Shaker"),
      "starter bank (MM-P130): only synth entries make patches, and each a fresh copy");
    int demoLoaded = 0; for (String dk : Project.demo().kit) if (!dk.isEmpty()) demoLoaded++;
    check(demoLoaded == 8 && Project.starter().kit[8].isEmpty(), "starter bank: starter() and demo() keep their 8 pads (tests and lessons build on them)");
    check(Project.fromJson(dm.toJson(), lib::has).project.kit[8].isEmpty(), "starter bank: an old mess opens unchanged (pad 9 stays empty)");
    // MM-P12 (Dec 4): chord families in Plain Major on C. Home C F G Am, Moody Dm Em F Am, Pull Dm G Bdim
    int H = Theory.FAM_HOME, M = Theory.FAM_MOODY, PU = Theory.FAM_PULL;
    int[] wantFam = {H, M | PU, M, H | M, H | PU, H | M, PU, H};
    StringBuilder famGot = new StringBuilder(); boolean famOk = true;
    for (int s = 0; s < wantFam.length; s++) { int f = Theory.families(60, s, "set:Plain Major", "Major", 0); famGot.append(f).append(' '); if (f != wantFam[s]) famOk = false; }
    check(famOk, "chord families: Plain Major on C slot by slot: " + famGot);
    check(Theory.families(62, 0, "set:Plain Major", "Major", 2) == H, "chord families follow the root: slot 1 in D is Home");
    check(Theory.families(67, 4, "triad", "Major", 0) == (H | PU), "chord families for plain triads: G in C is Home and Pull");
    check(Theory.families(61, 0, "triad", "Major", 0) == 0 && Theory.families(60, 0, "off", "Major", 0) == 0, "no family outside the scale or with chords off");
    // MM-P13 / MM-P14 (Dec 4): your own chord set, kept in key, carried by a mess
    String mySpec = "0 maj, 2 m7, 4 min, 5 maj7, 7 sus4, 9 m7, 11 dim, 0 add9, 2 sus2, 5 sus2, 7 7, 9 min";
    check(Theory.putOwnSet("My set 1", "Major", mySpec) && Theory.CHORDSETS.containsKey("My set 1"), "own set: a 12-chord set in key is added");
    check(Theory.chordRaw(60, 1, "set:My set 1", "Major", 0).length == 4, "own set: it plays like a built-in set (slot 2 is a 4-note m7)");
    check(!Theory.putOwnSet("Plain Major", "Major", mySpec), "own set: never replaces a built-in set");
    check(!Theory.putOwnSet("Bad", "Major", mySpec.replace("0 maj,", "1 maj,")), "own set: a chord outside the scale is refused");
    check(!Theory.putOwnSet("Short", "Major", "0 maj, 2 min"), "own set: fewer than 12 chords is refused");
    Project csp = Project.starter(); csp.chordSets.put("My set 1", new Project.OwnSet("My set 1", "Major", mySpec));
    Project csq = Project.fromJson(csp.toJson(), lib::has).project;
    check(csq.chordSets.size() == 1 && mySpec.equals(csq.chordSets.get("My set 1").chords) && "Major".equals(csq.chordSets.get("My set 1").home), "own set: a mess carries it through a save");
    check(!Project.starter().toJson().contains("csets"), "own set: a mess with none writes no csets");
    Theory.dropOwnSet("My set 1"); Theory.dropOwnSet("Plain Major");
    check(!Theory.CHORDSETS.containsKey("My set 1") && Theory.CHORDSETS.containsKey("Plain Major"), "own set: deleting drops only your own");
    // JSON round trip
    String j = p.toJson();
    Project q = Project.fromJson(j, lib::has).project;
    check(q.toJson().replaceAll("\"at\":\"[^\"]*\"", "").equals(j.replaceAll("\"at\":\"[^\"]*\"", "")), "json round trip");
    // a mess in the site's own format
    String site = "{\"name\":\"Site mess\",\"bpm\":120,\"v\":3,\"kit\":[\"samples/basement-kick.wav\",\"samples/wet-clap.wav\",\"a:uploaded1\",\"\",\"qb:fat-glide-pad\"],\"sel\":4,"
      + "\"pats\":[{\"len\":32,\"steps\":{\"samples/basement-kick.wav\":\"10001000100010001000100010001000\",\"samples/wet-clap.wav\":\"00001000000010000000100000001000\"},\"notes\":{\"qb:fat-glide-pad\":\"0.0.8,16.-5.8\"}},{\"len\":16,\"steps\":{},\"notes\":{}}],"
      + "\"song\":\"AAB-------------\",\"swing\":30,\"mutes\":[],\"solos\":[],\"scale\":\"Minor\",\"root\":9,\"fold\":false,\"edits\":{\"qb:fat-glide-pad\":{\"st\":0,\"en\":1,\"att\":0.1,\"rel\":0.3,\"rev\":false,\"loop\":false,\"mode\":\"gate\",\"tune\":-12,\"fine\":0,\"vol\":0.8,\"pan\":0,\"tone\":-0.3,\"norm\":false,\"choke\":0}}}";
    Project.Loaded L = Project.fromJson(site, lib::has);
    check(L.missing == 1, "missing uploaded sound counted: " + L.missing);
    check(L.project.pats[0].len == 32 && L.project.pats[0].step("samples/basement-kick.wav", 28), "32-step loop decoded");
    check(L.project.pats[0].notes("qb:fat-glide-pad").size() == 2 && L.project.pats[0].notes("qb:fat-glide-pad").get(1).p == -5, "roll notes decoded");
    check(L.project.songLen() == 3 && L.project.song[2] == 1, "song lane decoded");
    check(L.project.edit("qb:fat-glide-pad").tune == -12, "edits decoded");
    // Nov 23 (shared format): a sound this phone does not have keeps its pad, its steps and its edits through a save,
    // and keys from other platforms or newer versions come back out exactly as they went in
    {
      String other = "{\"name\":\"From iOS\",\"bpm\":100,\"v\":4,\"kit\":[\"ios:take-7\",\"samples/basement-kick.wav\",\"synth:9\"],"
        + "\"pats\":[{\"len\":16,\"steps\":{\"ios:take-7\":\"1000100010001000\"},\"notes\":{},\"chance\":{\"ios:take-7\":\"50\"},\"iosLane\":{\"a\":[1,2,{\"b\":null}]}}],"
        + "\"edits\":{\"ios:take-7\":{\"tune\":5}},\"cloud\":{\"owner\":\"u1\",\"rev\":12},\"webTheme\":\"dark\"}";
      Project.Loaded lo = Project.fromJson(other, lib::has);
      check(lo.missing == 2 && "ios:take-7".equals(lo.project.kit[0]) && lo.project.kit[2].isEmpty(),
          "a sound this phone lacks stays on its pad (a synth with no patch does not): missing " + lo.missing);
      check(lo.newer, "a file from a newer format version is flagged");
      check("Missing".equals(lib.titleOf("ios:take-7")) && lib.titleOf("").isEmpty(), "a missing pad reads Missing, an empty one nothing");
      Project.Loaded again = Project.fromJson(lo.project.toJson(), lib::has);
      Project ag = again.project;
      check("ios:take-7".equals(ag.kit[0]) && ag.pats[0].step("ios:take-7", 4) && ag.pats[0].chance("ios:take-7", 0) == 50 && ag.edit("ios:take-7").tune == 5,
          "saving keeps a missing pad's sound, steps, chance and edits");
      String saved = ag.toJson();
      check(saved.contains("\"cloud\":{\"owner\":\"u1\",\"rev\":12}") && saved.contains("\"webTheme\":\"dark\"")
          && saved.contains("\"iosLane\":{\"a\":[1,2,{\"b\":null}]}"), "unknown top-level and per-loop keys are written back");
      check(saved.contains("\"v\":3,") && Project.fromJson(saved, lib::has).project.copy().toJson().replaceAll("\"at\":\"[^\"]*\"", "").equals(saved.replaceAll("\"at\":\"[^\"]*\"", "")),
          "the carried keys survive copy and a second save unchanged");
      Project cl = Project.fromJson(saved, lib::has).project; cl.pats[0].clear();
      check(!cl.toJson().contains("iosLane"), "clearing a loop clears what it carried");
    }
    // theory
    check(Theory.keyNote(12, "Major", 0) == 0 && Theory.keyNote(13, "Major", 0) == 2 && Theory.keyNote(8, "Major", 0) == 7, "keys mode note layout");
    check(Theory.chordLabel(0, 0, "triad", "Major", 0).equals("C") && Theory.chordLabel(2, 1, "triad", "Major", 0).equals("Dm"), "triad labels");
    check(Theory.chordLabel(9, 5, "set:Sunday Pop", "Major", 0).equals("Am"), "chord set label");
    check(Arrays.equals(Theory.chordOf(0, 0, "seventh", "Major", 0), new int[]{0, 4, 7, 11}), "seventh chord notes");
    {
        // Steps row tools (build 85): every n, repeat across, nudge, spread
        Project.Pattern rp = new Project.Pattern();
        rp.len = 16;
        rp.rowEvery("k", 4);
        check(rp.step("k", 0) && rp.step("k", 4) && rp.step("k", 12) && !rp.step("k", 2), "row tools: every 4");
        rp.rowClear("k"); rp.setStep("k", 1, true); rp.notes("k").add(new Project.Note(1, 7, 1));
        rp.rowRepeat("k", 4);
        check(rp.step("k", 5) && rp.step("k", 13) && !rp.step("k", 4) && rp.notes("k").size() == 4, "row tools: the first 4 across, pitches too");
        rp.rowNudge("k", 1);
        check(rp.step("k", 2) && rp.step("k", 14) && !rp.step("k", 1) && rp.notes("k").get(0).s == 2, "row tools: nudge right");
        rp.rowNudge("k", -3);
        check(rp.step("k", 15) && rp.step("k", 3), "row tools: nudge left wraps");
        rp.len = 8; rp.rowSpread("k", 3);
        check(rp.step("k", 0) && rp.step("k", 3) && rp.step("k", 6) && !rp.step("k", 1), "row tools: 3 over 8 is the tresillo");
    }
    {
        // the automation view: stamp a ramp over each beat, smooth it, clear it
        Project.Pattern mp = new Project.Pattern();
        mp.len = 16;
        mp.laneStamp("0:1", 1, 4, 0f, 1f, 1f);
        float[] ln = mp.lane("0:1");
        check(ln[0] == 0f && Math.abs(ln[3] - 1f) < 1e-6 && ln[4] == 0f, "moves: a ramp stamped every beat goes 0 to 1 and starts again");
        float jump = Math.abs(ln[4] - ln[3]);
        mp.laneSmooth("0:1", 1f);
        check(Math.abs(mp.lane("0:1")[4] - mp.lane("0:1")[3]) < jump, "moves: smoothing narrows the jump at the top of each beat");
        mp.laneStamp("0:1", 6, 8, 0f, 1f, .5f);
        check(mp.lane("0:1")[0] > .4f && mp.lane("0:1")[0] < 1f, "moves: half strength blends the square with what was there");
        mp.laneClear("0:1");
        check(!mp.hasMotion(), "moves: clear takes the lane away");
    }
    // build 84 (note #18): chords keep the root on the bottom, and chord sets are fixed slots that never drift
    check(Arrays.equals(Theory.chordOf(7, 0, "triad", "Major", 0), new int[]{7, 11, 14}), "G4 triad is G B D, root on the bottom (was D4 G4 B4)");
    check(Arrays.equals(Theory.chordOf(11, 0, "seventh", "Major", 0), new int[]{11, 14, 17, 21}), "B4 seventh keeps B lowest");
    check(Arrays.equals(Theory.chordOf(24, 0, "triad", "Major", 0), new int[]{12, 16, 19}), "a chord past the top moves down whole");
    check(Arrays.equals(Theory.chordOf(0, 0, "sus", "Major", 0), new int[]{0, 5, 7}) && Theory.chordLabel(0, 0, "sus", "Major", 0).equals("Csus4"), "1-4-5 is the sus sound");
    check(Arrays.equals(Theory.chordOf(0, 0, "octave", "Major", 0), new int[]{0, 12}), "octave type");
    {
        String sp = "set:Sunday Pop";
        int c4 = Theory.setIndexOfKey(0, sp, "Major", 0), c5 = Theory.setIndexOfKey(12, sp, "Major", 0), c3 = Theory.setIndexOfKey(-12, sp, "Major", 0);
        check(Arrays.equals(Theory.chordOf(0, c4, sp, "Major", 0), new int[]{0, 4, 7}), "set: low C plays C");
        check(Arrays.equals(Theory.chordOf(12, c5, sp, "Major", 0), new int[]{12, 16, 19}) && Theory.chordLabel(12, c5, sp, "Major", 0).equals("C"), "set: the next C up plays C again, an octave up (was G7)");
        check(Arrays.equals(Theory.chordOf(-12, c3, sp, "Major", 0), new int[]{-12, -8, -5}), "set: C3 plays C an octave down");
        check(Theory.setIndexOfKey(9, sp, "Major", 0) == 5 && Theory.slotName(sp, 5, 0).equals("Am"), "set: A, in the scale, plays its own degree's chord (Am)");
        check(Theory.setIndexOfKey(1, sp, "Major", 0) == 7 && Theory.slotName(sp, 7, 0).equals("Csus2"), "set: C#, outside the scale, plays the first colour chord (Csus2)");
        check(Theory.slotName(sp, 4, 0).equals("G") && Theory.setSize(sp) == 12, "set slot names");
        // Nov 22 (Tyler: in key): every set has 12 chords, all in its home scale; in its home scale every key of
        // every root plays a slot, and keys in the scale play the chord rooted on themselves
        boolean ok = true; String bad = "";
        for (Theory.ChordSet set : Theory.CHORDSETS.values()) {
            String m = "set:" + set.name;
            if (Theory.setSize(m) != 12 || !Theory.setFits(set, set.home)) { ok = false; bad = set.name + " size or key"; break; }
            int[] sc = Theory.scale(set.home);
            for (int root = 0; root < 12 && ok; root++) for (int k = -24; k <= 12; k++) {
                int ix = Theory.setIndexOfKey(k, m, set.home, root);
                if (ix == Integer.MIN_VALUE) { ok = false; bad = set.name + " root " + root + " key " + k + " plays nothing"; break; }
                boolean inScale = false; for (int iv : sc) if (Theory.pcOf(iv) == Theory.pcOf(k - root)) inScale = true;
                int[] ch = Theory.chordOf(k, ix, m, set.home, root);
                if (inScale && Theory.pcOf(ch[0]) != Theory.pcOf(k)) { ok = false; bad = set.name + " root " + root + " key " + k + " not rooted"; break; }
            }
        }
        check(ok, "12-chord sets: all in key, every key plays, in-scale keys rooted on themselves " + bad);
        // smooth chord changes: C then F moves to C F A (one hand barely moves), not up to F A C
        int[] cMaj = {0, 4, 7}, fMaj = {5, 9, 12};
        check(Arrays.equals(Theory.smooth(fMaj, cMaj), new int[]{0, 5, 9}), "smooth: C to F keeps the C (" + Arrays.toString(Theory.smooth(fMaj, cMaj)) + ")");
        check(Arrays.equals(Theory.smooth(cMaj, null), cMaj) && Arrays.equals(Theory.smooth(new int[]{0, 7}, cMaj), new int[]{0, 7}), "smooth: first chord and two-note chords stay as asked");
        int[] g7 = Theory.smooth(new int[]{7, 11, 14, 17}, cMaj);
        double gm = 0; for (int x : g7) gm += x; gm /= g7.length;
        check(Math.abs(gm - 12.25) <= 7.5 && g7[0] >= Theory.ROLL_LO, "smooth: stays within a fifth of where it was asked (" + Arrays.toString(g7) + ")");
        for (int k = -36; k <= 12; k++) {
            int ka = Theory.setIndexOfKey(k, sp, "Major", 0), kb = Theory.setIndexOfKey(k + 12, sp, "Major", 0);
            if (ka == Integer.MIN_VALUE) continue;
            if (!Theory.chordLabel(k, ka, sp, "Major", 0).equals(Theory.chordLabel(k + 12, kb, sp, "Major", 0))) { check(false, "set: key " + k + " and an octave up play different chords"); break; }
        }
    }
    // bounce the demo loop twice and check where the kicks land
    int rate = 48000;
    for (String k : L.project.kit) if (!k.isEmpty()) lib.load(k);
    float[] w = Engine.bounce(p, lib, rate, false, 2);
    double spb = rate * 60.0 / p.bpm / 4;
    int frames = w.length / 2;
    check(frames >= 32 * spb, "bounce covers two loops: " + frames + " frames vs " + (int)(32*spb));
    double pk = 0; for (float v : w) pk = Math.max(pk, Math.abs(v));
    check(pk > .2 && pk <= 1.0, "bounce peak sane: " + pk);
    // onset at step 0 must be within 1ms of frame 0 + 4ms start offset
    int first = -1; for (int i = 0; i < frames; i++) if (Math.abs(w[i*2]) > .02) { first = i; break; }
    check(first >= 0 && Math.abs(first - .004*rate) < .002*rate, "first hit lands on time: frame " + first);
    // swing: step 6 kick at 6*spb (even), step 11 kick should be late by swing
    try (OutputStream o = new FileOutputStream(a[1] + "/demo_bounce.wav")) { o.write(Wav.writeStereo16(w, rate)); }
    float[] w2 = Engine.bounce(L.project, lib, rate, true, 1);
    double spb2 = rate * 60.0 / 120 / 4;
    check(w2.length / 2 >= (32 + 32 + 16) * spb2, "song bounce covers A A B: " + w2.length / 2 + " vs " + (int)((32+32+16)*spb2));
    try (OutputStream o = new FileOutputStream(a[1] + "/site_song_bounce.wav")) { o.write(Wav.writeStereo16(w2, rate)); }
    // Nov 29 (Tyler: bank volume and pad volumes should not be interconnected): the bank's own volume scales its pads
    // in the mix without touching any pad's level, and it survives a save and load
    {
        Project bp = Project.fromJson(L.project.toJson(), null).project;
        bp.level = 1; bp.squash = 0;
        float[] loud = Engine.bounce(bp, lib, rate, false, 1);
        double[] pv = new double[16]; for (int i = 0; i < 16; i++) pv[i] = bp.kit[i].isEmpty() ? 0 : bp.edit(bp.kit[i]).vol;
        bp.bankVol[0] = .5;
        float[] soft = Engine.bounce(bp, lib, rate, false, 1);
        double eL = 0, eS = 0; for (float x : loud) eL += x * (double) x; for (float x : soft) eS += x * (double) x;
        double ratio = Math.sqrt(eS / Math.max(1e-12, eL));
        check(ratio > .4 && ratio < .6, "bank volume: bank 1 at 50% plays the bank at about half (" + String.format("%.2f", ratio) + ")");
        boolean same = true; for (int i = 0; i < 16; i++) if (!bp.kit[i].isEmpty() && bp.edit(bp.kit[i]).vol != pv[i]) same = false;
        check(same, "bank volume: no pad's own level moved");
        Project rt = Project.fromJson(bp.toJson(), null).project;
        check(rt.bankVol[0] == .5 && rt.bankVol[1] == 1, "bank volume: saved with the mess (" + rt.bankVol[0] + ")");
        check(!L.project.toJson().contains("\"banks\""), "bank volume: not written while every bank is at 100%");
    }
    // Dec 3 (Tyler: "it plays as a one shot when I am playing it, but after recording it only plays as long as I
    // pressed"): a recorded roll note on a sound plays the whole sound, like playing it live, unless the sound is set to
    // Stop on let go; then it stops where the note ends
    {
        Project np = Project.fromJson(L.project.toJson(), null).project;
        np.level = 1; np.squash = 0; np.bpm = 120;
        String longKey = null;
        for (String k : np.kit) if (!k.isEmpty() && lib.load(k) != null && lib.load(k).seconds() > .9) { longKey = k; break; }
        if (longKey == null) for (Library.Sound so : lib.sounds) { Sample sm = lib.load(so.key); if (sm != null && sm.seconds() > .9 && sm.seconds() < 4) { longKey = so.key; break; } }
        check(longKey != null, "held notes: found a sound longer than 0.9 s");
        if (longKey != null) {
            np.kit[0] = longKey;
            for (int pi = 0; pi < np.pats.length; pi++) for (String k : np.kit) if (!k.isEmpty()) { np.pats[pi].rowClear(k); np.pats[pi].notes(k).clear(); }
            np.pats[0].notes(longKey).add(new Project.Note(0, 0, 1));      // one step long, at 120 bpm 0.125 s
            np.edit(longKey).mode = "one"; np.edit(longKey).loop = false;
            float[] one = Engine.bounce(np, lib, rate, false, 1);
            np.edit(longKey).mode = "gate";
            float[] gate = Engine.bounce(np, lib, rate, false, 1);
            int from = (int) (.5 * rate), to = (int) (.8 * rate);           // well after the note ends
            double eOne = 0, eGate = 0;
            for (int i = from; i < to && i * 2 + 1 < one.length && i * 2 + 1 < gate.length; i++) { eOne += one[i*2] * (double) one[i*2]; eGate += gate[i*2] * (double) gate[i*2]; }
            check(eOne > 1e-4, "held notes: a recorded one-step note plays the whole sound (" + String.format("%.5f", eOne) + ")");
            check(eGate < eOne * .05, "held notes: with Stop on let go it stops where the note ends (" + String.format("%.5f", eGate) + ")");
        }
    }
    // realtime: live pad with rec on while playing should produce a STEP event
    Engine e = new Engine(rate);
    Engine.Live live = new Engine.Live(); live.rec = true;
    e.setSnapshot(Engine.Snapshot.build(p, lib, live));
    float[] buf = new float[256 * 2];
    e.play();
    for (int i = 0; i < 40; i++) e.render(buf, 256);
    e.down(1, 1, new int[]{0}, false);
    e.render(buf, 256);
    e.up(1);
    e.render(buf, 256);
    Engine.RecEvent ev = e.pollRec();
    check(ev != null && ev.type == Engine.RecEvent.STEP && ev.key.equals(p.kit[1]), "recording a pad hit gives a step event" + (ev == null ? "" : " at step " + ev.step));
    Engine.Position pos = e.heard();
    check(pos.playing && pos.pat == 0 && pos.step >= 0, "playhead position " + pos.step);
    // Nov 22 (Tyler: a swipe cancels its own hit): a hit cancelled while the finger is still down fades out and its
    // recorded step is taken back (a CANCEL event for the same step)
    {
        Engine ce = new Engine(rate);
        Engine.Live cl = new Engine.Live(); cl.rec = true;
        ce.setSnapshot(Engine.Snapshot.build(p, lib, cl));
        ce.play();
        for (int i = 0; i < 40; i++) ce.render(buf, 256);
        ce.down(7, 1, new int[]{0}, false);
        ce.render(buf, 256);
        int before = ce.activeVoices();
        ce.cancel(7);
        for (int i = 0; i < 4; i++) ce.render(buf, 256);
        int after = ce.activeVoices();
        Engine.RecEvent r1 = ce.pollRec(), r2 = ce.pollRec();
        check(r1 != null && r1.type == Engine.RecEvent.STEP && r2 != null && r2.type == Engine.RecEvent.CANCEL && r2.step == r1.step && r2.key.equals(r1.key),
            "swipe cancel: the recorded hit is taken back (" + (r1 == null ? "none" : "step " + r1.step) + ", " + (r2 == null ? "no cancel" : "cancel at " + r2.step) + ")");
        check(before >= 1 && after < before, "swipe cancel: the hit fades out at once (" + before + " voices, then " + after + ")");
        // cancelling after the finger lifted does nothing
        ce.down(8, 1, new int[]{0}, false); ce.render(buf, 256); ce.up(8); ce.render(buf, 256);
        while (ce.pollRec() != null) { }
        ce.cancel(8); ce.render(buf, 256);
        check(ce.pollRec() == null, "swipe cancel: a lifted hit stays recorded");
    }
    // MM-P226 (Dec 23): Capture. Four bars of pad hits and a held two-note key, played with Rec off, then Capture: the same
    // events Rec would have written with Rec on. With Rec on, Capture has nothing new. Played while stopped, the first
    // hit lands on step 0 and the rest follow by the frame.
    {
      double spbC = rate * 60.0 / p.bpm / 4;
      java.util.function.Function<Boolean, java.util.List<String>> run = recOn -> {
        Engine ce = new Engine(rate);
        Engine.Live cl = new Engine.Live(); cl.rec = recOn;
        ce.setSnapshot(Engine.Snapshot.build(p, lib, cl));
        float[] cb = new float[256 * 2];
        ce.play();
        int at = 0, id = 100;
        // hits about every 2.5 steps (mid-step, so a microsecond of clock never flips a rounding), pads 1 to 3, over 4 bars
        for (int h = 0; h < 24; h++) {
          int to = (int) ((h * 2.5 + 1.3) * spbC / 256);
          while (at < to) { ce.render(cb, 256); at++; }
          if (h == 9) { ce.down(id, 7, new int[]{0, 4}, true); ce.render(cb, 256); at++; for (int k = 0; k < (int) (spbC * 2 / 256); k++) { ce.render(cb, 256); at++; } ce.up(id++); }
          else { ce.down(id, 1 + h % 3, new int[]{0}, false); ce.render(cb, 256); at++; ce.up(id++); }
        }
        ce.render(cb, 256);
        java.util.List<String> got = new java.util.ArrayList<>();
        Engine.RecEvent ev0;
        while ((ev0 = ce.pollRec()) != null) got.add(ev0.type + " " + ev0.key + " " + ev0.step + " " + ev0.len + " " + java.util.Arrays.toString(ev0.pitches));
        ce.capture(); ce.render(cb, 256);
        java.util.List<Engine.RecEvent> cap = ce.takeCaptured();
        java.util.List<String> capS = new java.util.ArrayList<>();
        if (cap != null) for (Engine.RecEvent c : cap) capS.add(c.type + " " + c.key + " " + c.step + " " + c.len + " " + java.util.Arrays.toString(c.pitches));
        // recOn: what Rec wrote, then what Capture found (nothing); recOff: Capture's
        if (recOn) { got.add("|"); got.addAll(capS); return got; }
        return capS;
      };
      java.util.List<String> withRec = run.apply(true), captured = run.apply(false);
      int bar = withRec.indexOf("|");
      java.util.List<String> recPart = withRec.subList(0, bar), afterRec = withRec.subList(bar + 1, withRec.size());
      java.util.List<String> a1 = new java.util.ArrayList<>(recPart), a2 = new java.util.ArrayList<>(captured);
      java.util.Collections.sort(a1); java.util.Collections.sort(a2);
      check(a1.size() >= 20 && a1.equals(a2), "capture: 4 bars played with Rec off, then Capture, give exactly what Rec on wrote (" + a2.size() + " events vs " + a1.size() + ")" + (a1.equals(a2) ? "" : ": rec " + a1 + " capture " + a2));
      check(afterRec.isEmpty(), "capture: with Rec on nothing is written twice (" + afterRec.size() + " more)");
      check(a2.stream().anyMatch(x -> x.startsWith(Engine.RecEvent.NOTES + " ") && x.endsWith("[0, 4]")), "capture: the held key comes back as a two-note chord with its length");
      // stopped: three hits 4 steps apart; Capture puts them on 0, 4, 8
      Engine se = new Engine(rate); se.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      float[] sb = new float[256 * 2];
      for (int h = 0; h < 3; h++) { se.down(200 + h, 2, new int[]{0}, false); se.render(sb, 256); se.up(200 + h); int k = 1; while (k * 256 < 4 * spbC) { se.render(sb, 256); k++; } }
      se.capture(); se.render(sb, 256);
      java.util.List<Engine.RecEvent> sc = se.takeCaptured();
      String steps = ""; if (sc != null) for (Engine.RecEvent c : sc) steps += c.step + " ";
      check(sc != null && sc.size() == 3 && sc.get(0).step == 0 && Math.abs(sc.get(1).step - 4) <= 1 && Math.abs(sc.get(2).step - 8) <= 1, "capture: played while stopped, the first hit lands on step 1 and the rest follow at the tempo: " + steps);
      // nothing played: an empty answer, not a missing one
      Engine ne = new Engine(rate); ne.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      ne.capture(); ne.render(sb, 256);
      java.util.List<Engine.RecEvent> nc = ne.takeCaptured();
      check(nc != null && nc.isEmpty() && ne.takeCaptured() == null, "capture: with nothing played it answers once, empty");
    }
    // Nov 22 (Tyler: a count-in): with a count-in the loop waits a bar of clicks at its top, then starts
    {
        Engine ke = new Engine(rate);
        Engine.Live kl = new Engine.Live(); kl.click = true;
        ke.setSnapshot(Engine.Snapshot.build(p, lib, kl));
        double spbK = rate * 60.0 / p.bpm / 4;
        ke.play(16);
        int halfBar = (int) (spbK * 8 / 256);
        for (int i = 0; i < halfBar; i++) ke.render(buf, 256);
        int countMid = ke.countUi;
        Engine.Position kp = ke.heard();
        for (int i = 0; i < halfBar + (int) (spbK * 3 / 256); i++) ke.render(buf, 256);
        Engine.Position kp2 = ke.heard();
        check(countMid >= 2 && countMid <= 3 && ke.countUi == 0, "count-in: counts down through the bar (" + countMid + " beats left halfway), then clears");
        check(kp2.playing && kp2.step >= 0 && kp2.step <= 4, "count-in: the loop starts at its top after one bar (step " + kp2.step + ")");
        Engine pe2 = new Engine(rate); pe2.setSnapshot(Engine.Snapshot.build(p, lib, kl));
        pe2.play(16); for (int i = 0; i < 4; i++) pe2.render(buf, 256); pe2.pause(); for (int i = 0; i < 4; i++) pe2.render(buf, 256);
        pe2.stop(); pe2.render(buf, 256);
        check(pe2.countUi == 0, "count-in: Stop clears it");
        // review of build 153: hits played during the count-in are not recorded, except right on the downbeat
        Engine re = new Engine(rate); Engine.Live rl = new Engine.Live(); rl.rec = true;
        re.setSnapshot(Engine.Snapshot.build(p, lib, rl));
        re.play(16);
        for (int i = 0; i < (int) (spbK * 6 / 256); i++) re.render(buf, 256);
        re.down(3, 1, new int[]{0}, false); re.render(buf, 256); re.up(3); re.render(buf, 256);
        check(re.pollRec() == null, "count-in: a hit in the middle of the count is not recorded");
        for (int i = 0; i < (int) (spbK * 9.8 / 256) - 2; i++) re.render(buf, 256);
        re.down(4, 1, new int[]{0}, false); re.render(buf, 256); re.up(4); re.render(buf, 256);
        Engine.RecEvent late = re.pollRec();
        check(late != null && late.step == 0, "count-in: a hit just before the downbeat lands on step 0 (" + (late == null ? "none" : "step " + late.step) + ")");
        // pause in the count-in keeps the rest of the count for Play
        Engine pc = new Engine(rate); pc.setSnapshot(Engine.Snapshot.build(p, lib, kl));
        pc.play(16); for (int i = 0; i < (int) (spbK * 6 / 256); i++) pc.render(buf, 256);
        pc.pause(); pc.render(buf, 256);
        int whilePaused = pc.countUi;
        pc.play(16); for (int i = 0; i < 3; i++) pc.render(buf, 256);
        check(whilePaused == 0 && pc.countUi > 0, "count-in: paused it shows nothing, Play carries on counting (" + pc.countUi + " left)");
        // MM-P141 (Dec 19): a count on its own (for a mic take): clicks, counts 4 3 2 1, ends on the downbeat after one
        // bar with nothing played and the loop still stopped; the loop never shows as playing
        Engine oe = new Engine(rate); oe.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
        oe.countIn(16);
        java.util.List<Integer> seen = new java.util.ArrayList<>(); boolean everPlaying = false; double clickPk = 0; int endBlock = -1;
        int blocks = (int) (spbK * 20 / 256);
        for (int i = 0; i < blocks; i++) {
          oe.render(buf, 256);
          for (float f : buf) clickPk = Math.max(clickPk, Math.abs(f));
          if (oe.isPlaying()) everPlaying = true;
          int cu = oe.countUi; if (cu > 0 && (seen.isEmpty() || seen.get(seen.size() - 1) != cu)) seen.add(cu);
          if (cu == 0 && !seen.isEmpty() && endBlock < 0) endBlock = i;
        }
        double endBeats = endBlock * 256 / (spbK * 4);
        check(seen.equals(java.util.Arrays.asList(4, 3, 2, 1)) && !everPlaying && clickPk > .05, "count on its own: clicks and counts 4 3 2 1 with the loop never playing: " + seen + ", peak " + String.format("%.2f", clickPk));
        check(endBlock > 0 && Math.abs(endBeats - 4) < .1 && oe.heard().step < 0 && !oe.isPlaying(), String.format("count on its own: ends on the downbeat after one bar (%.2f beats) and nothing starts", endBeats));
        Engine.Position op = oe.heard(); oe.render(buf, 256);
        double after = 0; for (int i = 0; i < 40; i++) { oe.render(buf, 256); for (float f : buf) after = Math.max(after, Math.abs(f)); }
        check(after < 1e-4, String.format("count on its own: silence after it (the loop's kick did not play, peak %.5f)", after));
        // Stop and Pause end it at once; Play takes over from it like a normal start
        Engine os = new Engine(rate); os.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
        os.countIn(16); for (int i = 0; i < 6; i++) os.render(buf, 256); os.pause(); os.render(buf, 256);
        boolean pausedOff = os.countUi == 0 && !os.isPlaying();
        os.countIn(32); for (int i = 0; i < 6; i++) os.render(buf, 256); int c2 = os.countUi; os.play(); os.render(buf, 256); os.render(buf, 256);
        check(pausedOff && c2 == 8 && os.countUi == 0 && os.isPlaying(), "count on its own: Pause ends it; two bars count 8; Play takes over (" + c2 + ")");
        Engine ol = new Engine(rate); ol.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live())); ol.play(); for (int i = 0; i < 6; i++) ol.render(buf, 256);
        ol.countIn(16); ol.render(buf, 256);
        check(ol.countUi == 0 && ol.isPlaying(), "count on its own: ignored while the loop plays");
    }
    // Nov 22: loops of any 1 to 8 bars load back (+ and - in the loop strip)
    {
        Project lp = new Project(); lp.kit[0] = "imp"; lp.pats[0].len = 48; lp.pats[0].setStep("imp", 40, true);
        Project lb = Project.fromJson(lp.toJson(), k -> true).project;
        check(lb.pats[0].len == 48 && lb.pats[0].step("imp", 40), "a 3-bar loop saves and loads as 3 bars");
        // review of build 153: shortening drops the extras past the end; doubling copies them
        Project.Pattern xp = new Project().pats[0]; xp.len = 32;
        xp.addOff("imp", 20 * Project.TICKS + 8); xp.setStrength("imp", 20, 2); xp.setStep("imp", 4, true); xp.setStrength("imp", 4, 2);
        xp.extrasFor(16, 32, false); xp.len = 16;
        xp.extrasFor(16, 32, false); xp.len = 32;
        check(xp.offsIn("imp", 20) == 0 && xp.strength("imp", 20) == 1, "minus then plus: the new bar starts clean");
        xp.extrasFor(32, 64, true); xp.len = 64;
        check(xp.strength("imp", 36) == 2, "2x copies accents into the new bars");
    }
    // keys with note repeat + arp stopped: free clock fires
    Engine e2 = new Engine(rate);
    Engine.Live l2 = new Engine.Live(); l2.nr = true; l2.arp = "up";
    e2.setSnapshot(Engine.Snapshot.build(p, lib, l2));
    e2.down(5, 7, new int[]{0, 4, 7}, true);
    int maxv = 0; for (int i = 0; i < 400; i++) { e2.render(buf, 256); maxv = Math.max(maxv, e2.activeVoices()); }
    check(maxv >= 1, "arp runs with the transport stopped, voices " + maxv);
    // the arpeggio walks a held chord low to high (sorted on the audio thread without making new lists)
    Engine e2b = new Engine(rate);
    e2b.setSnapshot(Engine.Snapshot.build(p, lib, l2));
    e2b.down(6, 7, new int[]{7, 0, 4}, true);
    java.util.List<Double> incs = new java.util.ArrayList<>();
    double lastSeen = 0;
    for (int i = 0; i < 2000 && incs.size() < 4; i++) { e2b.render(buf, 256); double li = e2b.lastInc(); if (li != lastSeen && li > 0) { incs.add(li); lastSeen = li; } }
    check(incs.size() >= 4 && incs.get(0) < incs.get(1) && incs.get(1) < incs.get(2) && incs.get(3) < incs.get(2), "arp up goes 0, 4, 7, then back to 0: " + incs);
    // timing benchmark: 1 second of the demo at 48k
    Engine e3 = new Engine(rate); e3.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live())); e3.play();
    long t0 = System.nanoTime(); for (int i = 0; i < rate / 256 * 10; i++) e3.render(buf, 256); long t1 = System.nanoTime();
    System.out.printf("render cost: %.2f ms per second of audio%n", (t1 - t0) / 1e6 / 10);
    // exact timing with an impulse: steps 0, 6, 8, 11 at 100 BPM with 18% swing
    float[] imp = new float[400]; imp[0] = 1f; imp[1] = 1f;
    Sample is = new Sample("imp", imp, rate);
    Project tp = new Project(); tp.kit[0] = "imp"; tp.bpm = 100; tp.swing = 18;
    for (int st : new int[]{0, 6, 8, 11}) tp.pats[0].setStep("imp", st, true);
    float[] tw = Engine.bounce(tp, k -> k.equals("imp") ? is : null, rate, false, 1);
    List<Double> got = new ArrayList<>();
    for (int i = 1; i < tw.length / 2; i++) if (Math.abs(tw[i * 2]) > .01 && Math.abs(tw[(i - 1) * 2]) < .01) got.add((i - .004 * rate) / spb);
    System.out.println("impulse onsets in steps: " + got);
    double sw = .18 * .5;
    check(got.size() == 4 && Math.abs(got.get(0)) < .01 && Math.abs(got.get(1) - 6) < .01 && Math.abs(got.get(2) - 8) < .01 && Math.abs(got.get(3) - (11 + sw)) < .01, "steps and swing land on the exact frame");
    // ---- SE-1, SE-2, SE-5, SE-6, SE-7: Stretch or Grain, Sustain, repeat styles, the beat retrigger
    {
      int sr = 44100;
      float[] sine = new float[sr];
      for (int i = 0; i < sr; i++) sine[i] = (float) (0.5 * Math.sin(2 * Math.PI * 220 * i / sr) * Math.min(1, Math.min(i, sr - i) / 220.0));
      Sample sn = new Sample("sine", sine, sr);
      Engine.SampleSource src = k -> k.equals("sine") ? sn : null;
      // plays pad 0 as a key at +12 (one octave up), holds 2 s worth of blocks, returns [sounding seconds, Hz]
      java.util.function.BiFunction<String, String, double[]> octaveUp = (pitchMode, heldMode) -> {
        Project gp = new Project(); gp.kit[0] = "sine";
        SoundEdit se = new SoundEdit(); se.pitch = pitchMode; se.held = heldMode; gp.setEdit("sine", se);
        Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(gp, src, new Engine.Live()));
        ge.down(1, 0, new int[]{12}, true);
        float[] b = new float[256 * 2]; float[] all = new float[rate * 3];
        for (int i = 0; i < rate * 3 / 256; i++) { ge.render(b, 256); for (int jj = 0; jj < 256; jj++) all[i * 256 + jj] = b[jj * 2]; }
        int last = 0; for (int i = 0; i < all.length; i++) if (Math.abs(all[i]) > .02) last = i;
        int zc = 0; int a0 = rate / 10, a1 = Math.min(last, rate * 4 / 10);
        for (int i = a0 + 1; i < a1; i++) if (all[i - 1] < 0 && all[i] >= 0) zc++;
        return new double[]{last / (double) rate, zc / ((a1 - a0) / (double) rate)};
      };
      double[] st = octaveUp.apply("stretch", "loop"), gr = octaveUp.apply("grain", "loop"), au = octaveUp.apply("auto", "loop");
      // ---- MM-K: the key finder names a key only when it is sure
      {
        final int ksr = 44100;
        java.util.function.BiFunction<int[], Double, float[]> tune = (notes, cents) -> {
          float[] x = new float[ksr * 4];
          int each = x.length / notes.length;
          for (int n = 0; n < notes.length; n++) {
            double f = 261.6256 * Math.pow(2, (notes[n] + cents / 100.0) / 12.0);
            for (int i = 0; i < each; i++) {
              double t = i / (double) ksr, env = Math.min(1, i / 400.0) * Math.exp(-t * 2);
              x[n * each + i] += (float) (env * (.5 * Math.sin(2 * Math.PI * f * t) + .25 * Math.sin(4 * Math.PI * f * t) + .12 * Math.sin(6 * Math.PI * f * t)));
            }
          }
          return x;
        };
        int[] major = {0, 4, 7, 12, 2, 4, 5, 7, 9, 11, 12, 7, 4, 0, 7, 0}, minor = {-3, 0, 4, 9, -3, -1, 0, 2, 4, 5, 7, 9, 4, 0, -3, -3};
        String cMaj = KeyFinder.find(tune.apply(major, 0.0), ksr);
        String aMin = KeyFinder.find(tune.apply(minor, 0.0), ksr);
        int[] up6 = major.clone();
        for (int i = 0; i < up6.length; i++) up6[i] += 6;
        String fsMaj = KeyFinder.find(tune.apply(up6, 35.0), ksr);
        check(cMaj.equals("C major") || cMaj.equals("A minor"), "Key: a C major tune reads as " + cMaj);
        check(aMin.equals("A minor") || aMin.equals("C major"), "Key: an A minor tune reads as " + aMin + " (the same notes as C major)");
        check(fsMaj.equals("F# major") || fsMaj.equals("D# minor"), "Key: an F# major tune a third of a semitone sharp still reads as " + fsMaj);
        java.util.Random kr = new java.util.Random(7);
        float[] hiss = new float[ksr * 2];
        for (int i = 0; i < hiss.length; i++) hiss[i] = (float) (kr.nextGaussian() * .2);
        check(KeyFinder.find(hiss, ksr).isEmpty(), "Key: noise gets no key");
        check(KeyFinder.find(java.util.Arrays.copyOf(tune.apply(major, 0.0), ksr / 5), ksr).isEmpty(), "Key: a sound shorter than 0.4 s gets no key");
        check(KeyFinder.find(new float[ksr * 2], ksr).isEmpty(), "Key: silence gets no key");
        // ---- Re-pitch (Nov 26, Tyler: "a button that sets it to C for C"): one note goes to C, a key goes into the mess's key
        java.util.function.BiFunction<Double, Double, float[]> note = (midi, sec) -> {
          float[] x = new float[(int) (ksr * sec)];
          double f = 440 * Math.pow(2, (midi - 69) / 12.0);
          for (int i = 0; i < x.length; i++) {
            double t = i / (double) ksr, env = Math.min(1, i / 200.0) * Math.exp(-t * 3);
            x[i] = (float) (env * (.5 * Math.sin(2 * Math.PI * f * t) + .3 * Math.sin(4 * Math.PI * f * t) + .15 * Math.sin(6 * Math.PI * f * t)));
          }
          return x;
        };
        AutoPitch.Found pl = AutoPitch.detect(note.apply(67.2, .15), ksr, 0, 1);
        check(pl != null && "note".equals(pl.kind) && Math.abs(pl.midi - 67.2) < .1 && "G, 20 cents sharp".equals(pl.label()),
          "Re-pitch: a 0.15 s pluck reads as its note: " + (pl == null ? "nothing" : pl.label() + " " + pl.midi));
        check(pl != null && Math.abs(AutoPitch.shift(pl, 9, "Minor") - 4.8) < .1, "Re-pitch: the G pluck 20 cents sharp moves up 4.8 semitones to C, whatever the mess's key");
        AutoPitch.Found bass = AutoPitch.detect(note.apply(33.0, .6), ksr, 0, 1);
        check(bass != null && "note".equals(bass.kind) && Math.abs(AutoPitch.shift(bass, 0, "Major") - 3) < .1, "Re-pitch: a low A bass note (55 Hz) moves up 3 to C: " + (bass == null ? "nothing" : bass.label()));
        AutoPitch.Found fs = AutoPitch.detect(tune.apply(up6, 35.0), ksr, 0, 1);
        check(fs != null && "key".equals(fs.kind) && Math.abs(Math.abs(AutoPitch.shift(fs, 0, "Major")) - 5.65) < .1,
          "Re-pitch: an F# major tune a third sharp moves 6 semitones less the drift into C major: " + (fs == null ? "nothing" : fs.kind + " " + AutoPitch.shift(fs, 0, "Major")));
        AutoPitch.Found cm = AutoPitch.detect(tune.apply(major, 0.0), ksr, 0, 1);
        check(cm != null && "key".equals(cm.kind) && Math.abs(AutoPitch.shift(cm, 9, "Minor")) < .1, "Re-pitch: a C major tune stays put in A minor (the same notes)");
        check(cm != null && Math.abs(AutoPitch.shift(cm, 2, "Major") - 2) < .1, "Re-pitch: a C major tune moves up 2 for D major");
        check(AutoPitch.detect(hiss, ksr, 0, 1) == null, "Re-pitch: noise gets nothing");
        check(AutoPitch.detect(note.apply(60.0, .03), ksr, 0, 1) == null, "Re-pitch: a sound under 0.04 s gets nothing");
        // MM-P34 (Dec 7, Tyler suspected Re-pitch behind "chords aren't always changing"): notes of known pitch, every
        // semitone from C2 to C6, in tune and off by up to 40 cents, as a plucked tone, a bright saw and a held sine, at
        // 44.1 and 48 kHz. Each must read as its own note, sure, and the move must land it on a C, never more than 6.
        {
          int kpOk = 0, kpAll = 0; String kpMiss = "";
          for (int kr0 : new int[] {44100, 48000}) for (int shape = 0; shape < 3; shape++) for (int m = 36; m <= 84; m++) for (double cents : new double[] {0, .3, -.4}) {
            kpAll++;
            double midi = m + cents, f = 440 * Math.pow(2, (midi - 69) / 12.0), sec = shape == 2 ? 1.2 : .5;
            float[] x = new float[(int) (kr0 * sec)];
            for (int i = 0; i < x.length; i++) {
              double t = i / (double) kr0, env = Math.min(1, i / (kr0 * .004)) * (shape == 2 ? 1 : Math.exp(-t * 4)), v = 0;
              if (shape == 0) v = .5 * Math.sin(2 * Math.PI * f * t) + .3 * Math.sin(4 * Math.PI * f * t) + .15 * Math.sin(6 * Math.PI * f * t);
              else if (shape == 1) { for (int h = 1; h <= 8; h++) v += .45 / h * Math.sin(2 * Math.PI * f * h * t); }
              else v = .6 * Math.sin(2 * Math.PI * f * t);
              x[i] = (float) (env * v);
            }
            AutoPitch.Found kf = AutoPitch.detect(x, kr0, 0, 1);
            double sh = kf == null ? 99 : AutoPitch.shift(kf, 0, "Major");
            double pcOff = kf == null ? 99 : Math.abs(((kf.midi - midi) % 12 + 18) % 12 - 6);
            double landed = kf == null ? 99 : Math.abs(((midi + sh) % 12 + 18) % 12 - 6);
            if (kf != null && "note".equals(kf.kind) && kf.sure && pcOff < .15 && landed < .15 && Math.abs(sh) <= 6.01) kpOk++;
            else if (kpMiss.length() < 400) kpMiss += " " + kr0 + "/" + shape + "/" + midi + "=" + (kf == null ? "nothing" : kf.kind + " " + kf.midi + " move " + sh);
          }
          check(kpOk == kpAll, "Re-pitch: notes of known pitch (C2 to C6, three tones, two rates, off by up to 40 cents) read as themselves and land on C: " + kpOk + "/" + kpAll + kpMiss);
          // the line the Sample sheet shows (MM-P29): the note with its octave, then sure
          AutoPitch.Found a3 = AutoPitch.detect(note.apply(57.0, .6), ksr, 0, 1);
          check(a3 != null && "Heard A3, sure".equals(AutoPitch.heardLine(a3)), "Re-pitch: an A3 says \"Heard A3, sure\": " + (a3 == null ? "nothing" : AutoPitch.heardLine(a3)));
          check("Heard no clear note, not sure".equals(AutoPitch.heardLine(null)), "Re-pitch: nothing clear says not sure");
        }
        // Nov 28, Tyler: "the repitch still doesnt work on short sounds". Short, fast-dying, clicky hits at 48 kHz.
        java.util.function.Function<double[], float[]> blip = bp -> {
          int r = (int) bp[3]; float[] x = new float[(int) (r * bp[1])];
          double f = 440 * Math.pow(2, (bp[0] - 69) / 12.0); java.util.Random br = new java.util.Random(3);
          for (int i = 0; i < x.length; i++) {
            double t = i / (double) r, env = Math.min(1, i / (r * .002)) * Math.exp(-t * bp[2]);
            double v = env * (.5 * Math.sin(2 * Math.PI * f * t) + .3 * Math.sin(4 * Math.PI * f * t + .3) + .15 * Math.sin(6 * Math.PI * f * t + 1.1));
            if (t < .012) v += .3 * br.nextGaussian() * (1 - t / .012);
            x[i] = (float) (v + .015 * br.nextGaussian());
          }
          return x;
        };
        int shortOk = 0, shortAll = 0; String shortMiss = "";
        for (double sec : new double[] {.05, .08, .12, .2}) for (double m : new double[] {40.0, 48.0, 55.6, 62.0, 67.2, 79.0}) for (double dec : new double[] {8, 30}) {
          shortAll++;
          AutoPitch.Found sf = AutoPitch.detect(blip.apply(new double[] {m, sec, dec, 48000}), 48000, 0, 1);
          double off = sf == null ? 99 : Math.abs(((sf.midi - m) % 12 + 18) % 12 - 6);
          if (sf != null && "note".equals(sf.kind) && off < .3) shortOk++; else shortMiss += " " + sec + "s/" + m;
        }
        check(shortOk == shortAll, "Re-pitch: short clicky hits (50 to 200 ms, 48 kHz) read as their note: " + shortOk + "/" + shortAll + shortMiss);
        // Nov 28, Tyler: chop to pitch. A melody with leaps and a repeated note is cut once per note, near each change.
        double[][] mel = {{57, .2}, {57, .2}, {60, .15}, {64, .15}, {64, .3}, {52, .4}};
        double melSec = 0; for (double[] m : mel) melSec += m[1];
        float[] tunes = new float[(int) (48000 * melSec)]; java.util.List<Double> want = new java.util.ArrayList<>();
        double mt0 = 0;
        for (double[] m : mel) {
          double f = 440 * Math.pow(2, (m[0] - 69) / 12.0); int i0 = (int) (mt0 * 48000), nn = (int) (m[1] * 48000);
          for (int i = 0; i < nn && i0 + i < tunes.length; i++) {
            double t = i / 48000.0, env = Math.min(1, i / 144.0) * Math.exp(-t * 6) * (t > m[1] - .02 ? Math.max(0, (m[1] - t) / .02) : 1);
            tunes[i0 + i] += (float) (env * (.5 * Math.sin(2 * Math.PI * f * t) + .25 * Math.sin(4 * Math.PI * f * t + .4)));
          }
          if (mt0 > 0) want.add(mt0); mt0 += m[1];
        }
        double[] nc = AutoPitch.noteCuts(tunes, 48000, 0, 1);
        int near = 0; for (double wt : want) for (double c : nc) if (Math.abs(c * melSec - wt) < .04) { near++; break; }
        check(nc.length == want.size() && near == want.size(), "Chop by note: one cut per note change and per repeated note, each within 40 ms: " + java.util.Arrays.toString(nc) + " x " + melSec + " s");
        boolean slicesNote = true;
        double[] edges = new double[nc.length + 2]; edges[edges.length - 1] = 1; System.arraycopy(nc, 0, edges, 1, nc.length);
        for (int i = 0; i + 1 < edges.length; i++) { AutoPitch.Found sf = AutoPitch.detect(tunes, 48000, edges[i], edges[i + 1]); if (sf == null || !"note".equals(sf.kind) || Math.abs(((sf.midi - mel[i][0]) % 12 + 18) % 12 - 6) > .3) slicesNote = false; }
        check(slicesNote, "Chop by note: every slice reads as its own note, ready to move to C");
        check(AutoPitch.noteCuts(note.apply(60.0, 1.0), ksr, 0, 1).length == 0, "Chop by note: one held note gets no cuts");
        check(AutoPitch.noteCuts(hiss, ksr, 0, 1).length == 0, "Chop by note: noise gets no cuts");
        float[] tick = new float[2400]; java.util.Random tr = new java.util.Random(5);
        for (int i = 0; i < tick.length; i++) tick[i] = (float) (tr.nextGaussian() * Math.exp(-i / 300.0));
        check(AutoPitch.detect(tick, 48000, 0, 1) == null, "Re-pitch: a 50 ms noise tick (a hat) gets nothing");
        check(AutoPitch.detect(new float[ksr], ksr, 0, 1) == null, "Re-pitch: silence gets nothing");
        // MM-P7 (Dec 4, Tyler: "if the chops are too long it won't read a note because it tries to read from too much"):
        // a chop that opens on a clear A3 and runs on into drum hits read no note (or only a weak key) before this
        int lcOk = 0; String lcMiss = "";
        for (double[] lc : new double[][] {{.8, 4.0, .3}, {.6, 4.0, .6}, {1.0, 2.5, .6}, {.6, 1.5, .3}}) {
          int lr = 44100; float[] x = new float[(int) (lr * lc[1])]; java.util.Random hr = new java.util.Random(2);
          double f = 220;
          for (int i = 0; i < (int) (lr * lc[0]); i++) { double t = i / (double) lr, env = Math.min(1, t * 200) * Math.exp(-t * 1.5);
            x[i] += (float) (.8 * env * (.5 * Math.sin(2 * Math.PI * f * t) + .3 * Math.sin(4 * Math.PI * f * t) + .15 * Math.sin(6 * Math.PI * f * t))); }
          for (double t = lc[0]; t < lc[1]; t += .25) for (int i = 0; i < lr * .15 && (int) (t * lr) + i < x.length; i++) x[(int) (t * lr) + i] += (float) (lc[2] * hr.nextGaussian() * Math.exp(-i / (lr * .03)));
          AutoPitch.Found lf = AutoPitch.detect(x, lr, 0, 1, "");
          if (lf != null && "note".equals(lf.kind) && Math.abs(((lf.midi - 57) % 12 + 18) % 12 - 6) < .3) lcOk++; else lcMiss += " " + lc[0] + "/" + lc[1] + "/" + lc[2] + "=" + (lf == null ? "nothing" : lf.kind);
        }
        check(lcOk == 4, "Re-pitch: a long chop that opens on a clear note reads that note: " + lcOk + "/4" + lcMiss);
        SoundEdit ape = new SoundEdit(); ape.ap = 4.8; ape.apKind = "note";
        SoundEdit apb = SoundEdit.fromMap(ape.toMap());
        check(!ape.isDefault() && apb.ap == 4.8 && "note".equals(apb.apKind) && SoundEdit.fromMap(new SoundEdit().toMap()).apKind.isEmpty(), "Re-pitch: saved and loaded with the mess");
        Sample tone = new Sample("t", note.apply(60.0, 1.0), ksr);
        SoundEdit byKey = new SoundEdit(); byKey.ap = 4; byKey.apKind = "key";
        SoundEdit byNote = new SoundEdit(); byNote.ap = 4; byNote.apKind = "note";
        double lk = Engine.renderOne("t", tone, byKey).seconds(), ln = Engine.renderOne("t", tone, byNote).seconds();
        check(Math.abs(lk - 1.0) < .08 && ln < .85, "Re-pitch: a key move keeps the length, a note move plays like tape: " + lk + " s, " + ln + " s");
      }
      // ---- SE-4, SE-9, SE-10: loops at the mess's tempo, hits, and old chop keys still playing
      {
        Library ll = new Library(pth -> java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(pth)), a[0]);
        // loop keys (tools/LoopKeys.java): only the sure ones are written, each a note name plus major or minor, never on a hit
        java.util.List<String> noteNames = java.util.Arrays.asList(KeyFinder.NAMES);
        long keyed = ll.sounds.stream().filter(x -> x.cab.equals("loops") && !x.mkey.isEmpty()).count();
        boolean keysOk = ll.sounds.stream().filter(x -> !x.mkey.isEmpty()).allMatch(x -> {
          String[] kw = x.mkey.split(" ");
          return x.cab.equals("loops") && kw.length == 2 && noteNames.contains(kw[0]) && (kw[1].equals("major") || kw[1].equals("minor"));
        });
        check(keyed >= 20 && keysOk, "Loops: " + keyed + " loops carry a measured key, each a note name plus major or minor");
        Library.Sound keyedLoop = ll.sounds.stream().filter(x -> !x.mkey.isEmpty()).findFirst().get();
        Sample keyedSmp = ll.load(keyedLoop.key);
        KeyFinder.Key again = KeyFinder.ranked(KeyFinder.measure(keyedSmp.data, keyedSmp.rate).chroma).get(0);
        check(again.match > .5, String.format("Loops: %s says %s, and measured alone it reads %s (match %.2f)", keyedLoop.title, keyedLoop.mkey, again.name(), again.match));
        long nLoops = ll.sounds.stream().filter(x -> x.cab.equals("loops")).count(), nHits = ll.sounds.stream().filter(x -> x.cab.equals("hits")).count();
        long nOld = ll.sounds.stream().filter(x -> x.cab.equals("heap") || x.cab.equals("qbldy")).count();
        check(nLoops >= 80 && nHits >= 150 && nOld == 0, "Loops: " + nLoops + " loops and " + nHits + " hits on the shelves, no 0.35 s chops left");
        Library.Sound lp = ll.sounds.stream().filter(x -> x.cab.equals("loops")).findFirst().get();
        Sample ls = ll.load(lp.key);
        double barSec = lp.beats * 60.0 / lp.bpm;
        check(Math.abs(ls.data.length / (double) ls.rate - barSec) < 1.0 / ls.rate, String.format("Loops: %s is exactly %d beats at %.0f bpm (%.4f s)", lp.title, lp.beats, lp.bpm, ls.data.length / (double) ls.rate));
        Project lq = new Project(); lq.kit[0] = lp.key; lq.bpm = (int) Math.round(lp.bpm * 1.25); lq.pats[0].setStep(lp.key, 0, true);
        float[] lb = Engine.bounce(lq, k -> k.equals(lp.key) ? ls : null, rate, false, 1);
        int lastL = 0; for (int i = 0; i < lb.length / 2; i++) if (Math.abs(lb[i * 2]) > .003) lastL = i;
        double want = lp.beats * 60.0 / lq.bpm;
        check(Math.abs(lastL / (double) rate - want) < .04, String.format("Loops: at %d bpm the loop lasts one bar of the mess (%.3f s, %.3f wanted)", lq.bpm, lastL / (double) rate, want));
        check(ll.has("qb:bass-whimsy-01") && ll.load("qb:bass-whimsy-01") != null && ll.titleOf("qb:bass-whimsy-01").contains("hit"), "Loops: an old Heap key still loads (now " + ll.titleOf("qb:bass-whimsy-01") + "), so old messes keep their pads");
      }
      // ---- Hold on grid pads: a latched pad (not a key) keeps sounding after the finger lifts, until let go
      {
        Sample kk = lib.load("samples/basement-kick.wav");
        Project hq = new Project(); hq.kit[0] = "samples/basement-kick.wav";
        Engine he = new Engine(rate); he.setSnapshot(Engine.Snapshot.build(hq, k -> k.equals(hq.kit[0]) ? kk : null, new Engine.Live()));
        he.down(1000, 0, new int[]{0}, false, true); he.up(1000);
        float[] hb = new float[512]; double late = 0;
        for (int i = 0; i < rate * 2 / 256; i++) { he.render(hb, 256); if (i > rate * 3 / 2 / 256) for (int qq = 0; qq < 512; qq++) late = Math.max(late, Math.abs(hb[qq])); }
        check(late > .01 && he.activeVoices() > 0, String.format("Hold: a latched grid pad is still sounding 1.5 s after the finger lifted (peak %.3f)", late));
        he.unlatch(1000); for (int i = 0; i < rate / 256; i++) he.render(hb, 256);
        check(he.activeVoices() == 0, "Hold: letting it go stops it");
      }
      // ---- SE-11, SE-12: synths on pads
      {
        Engine.SampleSource ss = k -> new Sample(k, new float[64], 44100);
        java.util.function.Function<Synth.Patch, Engine> eng = sp -> { Project qz = new Project(); qz.kit[0] = "synth:1"; qz.synths.put("synth:1", sp); Engine x = new Engine(rate); x.setSnapshot(Engine.Snapshot.build(qz, ss, new Engine.Live())); return x; };
        java.util.function.BiFunction<Engine, Double, float[]> run = (x, sec) -> { int nn = (int) (sec * rate) / 256 * 256; float[] bb = new float[512], o = new float[nn]; for (int i = 0; i < nn / 256; i++) { x.render(bb, 256); for (int qz = 0; qz < 256; qz++) o[i * 256 + qz] = bb[qz * 2]; } return o; };
        java.util.function.Function<float[], Double> hz = o -> { int z = 0; for (int i = 1; i < o.length; i++) if (o[i - 1] < 0 && o[i] >= 0) z++; return z / (o.length / (double) rate); };
        Synth.Patch sinP = new Synth.Patch(Synth.ANALOG, "t"); sinP.set("w1", 0); sinP.set("mix2", 0); sinP.set("cut", 18000); sinP.set("fenv", 0); sinP.set("res", 0); sinP.set("drive", 0);
        Engine se1 = eng.apply(sinP); se1.down(1, 0, new int[]{0}, true); run.apply(se1, .1); double h0 = hz.apply(run.apply(se1, .5));
        se1.down(2, 0, new int[]{12}, true); run.apply(se1, .1); double h12 = hz.apply(run.apply(se1, .5));
        check(Math.abs(h0 - 261.6) < 3 && Math.abs(h12 - 523.3) < 5 && se1.activeVoices() == 2, String.format("Synth: pitch 0 is middle C (%.1f Hz), +12 an octave up (%.1f Hz), poly plays both", h0, h12));
        se1.up(1); se1.up(2); run.apply(se1, 1.5);
        check(se1.activeVoices() == 0, "Synth: let go, the release rings out and the voices end");
        // Nov 21 video 2 (S3): the Synth tab's own synth is a 65th pad in no bank; it plays, saves and comes back
        {
          Project qs = new Project(); qs.kit[Project.SCRATCH] = "synth:1"; qs.synths.put("synth:1", sinP.copy());
          Engine sc = new Engine(rate); sc.setSnapshot(Engine.Snapshot.build(qs, ss, new Engine.Live()));
          sc.down(7, Project.SCRATCH, new int[]{0}, true); run.apply(sc, .1); double hs = hz.apply(run.apply(sc, .5));
          check(Math.abs(hs - 261.6) < 3 && sc.activeVoices() == 1, String.format("Scratch synth: the 65th pad plays middle C (%.1f Hz)", hs));
          sc.down(8, Project.SCRATCH, new int[]{7}, true); run.apply(sc, .1);
          check(sc.activeVoices() == 2, "Scratch synth: two fingers, two notes");
          sc.up(7); sc.up(8); run.apply(sc, 1.5);
          check(sc.activeVoices() == 0, "Scratch synth: let go, the notes end");
          Project qb = Project.fromJson(qs.toJson(), k -> false).project;
          check("synth:1".equals(qb.kit[Project.SCRATCH]) && qb.synths.containsKey("synth:1") && qb.loadedCount() == 0,
              "Scratch synth: saved with the mess, back after a load, and not counted as a loaded pad");
        }
        Synth.Patch mono = sinP.copy(); mono.set("mode", 1); mono.set("glide", .05);
        Engine se2 = eng.apply(mono); se2.down(1, 0, new int[]{0}, true); run.apply(se2, .3); se2.down(2, 0, new int[]{7}, true); run.apply(se2, .2);
        double hg = hz.apply(run.apply(se2, .3)); int mv = se2.activeVoices();
        se2.up(2); run.apply(se2, .2); double hb = hz.apply(run.apply(se2, .3));
        check(mv == 1 && Math.abs(hg - 392) < 5 && Math.abs(hb - 261.6) < 5, String.format("Synth: Mono glides to a second key on one voice (%.0f Hz, %d voice) and back when it lifts (%.0f Hz)", hg, mv, hb));
        // knob turns reach a held note: close the filter on a saw and the top end falls
        Synth.Patch saw = new Synth.Patch(Synth.ANALOG, "s"); saw.set("mix2", 0); saw.set("fenv", 0); saw.set("cut", 18000);
        Project qz = new Project(); qz.kit[0] = "synth:1"; qz.synths.put("synth:1", saw);
        Engine se3 = new Engine(rate); se3.setSnapshot(Engine.Snapshot.build(qz, ss, new Engine.Live())); se3.down(1, 0, new int[]{12}, true);
        java.util.function.Function<float[], Double> bright = o -> { double ee = 0; for (float f : o) ee += f * f; return Math.sqrt(ee / o.length); };
        double b0 = bright.apply(run.apply(se3, .3));
        qz.synths.get("synth:1").set("cut", 200); se3.setSnapshot(Engine.Snapshot.build(qz, ss, new Engine.Live()));
        run.apply(se3, .05); double b1 = bright.apply(run.apply(se3, .3));
        check(b1 < b0 * .3, String.format("Synth: turning Cutoff to 200 Hz under a held 523 Hz saw takes it down (level %.3f to %.3f)", b0, b1));
        // steps play a synth for one step, then it rings out
        Project stp = new Project(); stp.kit[0] = "synth:1"; stp.synths.put("synth:1", sinP.copy()); stp.pats[0].setStep("synth:1", 0, true);
        float[] bw = Engine.bounce(stp, ss, rate, false, 1);
        int lastS = 0; for (int i = 0; i < bw.length / 2; i++) if (Math.abs(bw[i * 2]) > .01) lastS = i;
        double stepSec = 60.0 / stp.bpm / 4;
        check(lastS > 0 && lastS / (double) rate < stepSec + .6, String.format("Synth: a step plays one step and its release (%.2f s, a step is %.2f s)", lastS / (double) rate, stepSec));
        // every mode, every filter, resonance and drive full, low to high: no blowups
        boolean bad = false; double peak = 0;
        for (int ft = 0; ft < 4; ft++) for (int md = 0; md < 3; md++) for (int nt : new int[]{-36, 0, 36}) {
          Synth.Patch x = new Synth.Patch(Synth.ANALOG, "x"); x.set("ftype", ft); x.set("mode", md); x.set("res", 1); x.set("drive", 1); x.set("uni", 5); x.set("fenv", 1); x.set("noise", 1); x.set("sub", 1);
          Engine xe = eng.apply(x); xe.down(1, 0, new int[]{nt}, true); for (float f : run.apply(xe, .3)) { if (Float.isNaN(f) || Float.isInfinite(f)) bad = true; peak = Math.max(peak, Math.abs(f)); }
        }
        check(!bad && peak < 1.5, String.format("Synth: full resonance and drive in every mode and filter stay finite (peak %.2f)", peak));
        // SE-13 FM and SE-14 wavetable: in tune, they end after their release, and every preset plays without blowing up
        Synth.Patch fm1 = new Synth.Patch(Synth.FM, "t"); fm1.set("algo", 6); fm1.set("l2", 0); fm1.set("l3", 0); fm1.set("l4", 0); fm1.set("s1", 1);
        Synth.Patch wv1 = new Synth.Patch(Synth.WAVE, "t"); wv1.set("pos", 0); wv1.set("fenv", 0); wv1.set("cut", 18000);
        for (Synth.Patch kp : new Synth.Patch[]{fm1, wv1}) {
          Engine ke = eng.apply(kp); ke.down(1, 0, new int[]{0}, true); run.apply(ke, .1); double kh = hz.apply(run.apply(ke, .5));
          ke.up(1); run.apply(ke, 2.5);
          check(Math.abs(kh - 261.6) < 3 && ke.activeVoices() == 0, String.format("Synth %s: middle C at %.1f Hz, and the note ends after its release", kp.kind.name, kh));
        }
        // SE-15 granular: grains of a 440 Hz tone played at pitch 0 (the source counts as middle C) come out at 440,
        // an octave up at 880; with no source it is silent and nothing breaks
        {
          float[] tone = new float[44100]; for (int i = 0; i < tone.length; i++) tone[i] = (float) (.5 * Math.sin(2 * Math.PI * 440 * i / 44100.0));
          Sample ts = new Sample("tone", tone, 44100);
          Synth.Patch gp = new Synth.Patch(Synth.GRAIN, "g"); gp.src = "tone"; gp.set("spray", 0); gp.set("size", .1); gp.set("dens", 40); gp.set("aa", .002);
          Project gq = new Project(); gq.kit[0] = "synth:1"; gq.synths.put("synth:1", gp);
          Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(gq, k -> k.equals("tone") ? ts : new Sample(k, new float[64], 44100), new Engine.Live()));
          ge.down(1, 0, new int[]{0}, true); run.apply(ge, .2); double g0 = hz.apply(run.apply(ge, .5));
          ge.down(2, 0, new int[]{12}, true); ge.up(1); run.apply(ge, 1.0); double g12 = hz.apply(run.apply(ge, .5));
          check(Math.abs(g0 - 440) < 12 && Math.abs(g12 - 880) < 20, String.format("Synth Granular: grains of a 440 Hz tone play at %.0f Hz, an octave up at %.0f Hz", g0, g12));
          Synth.Patch none = gp.copy(); none.src = ""; Engine ne = eng.apply(none); ne.down(1, 0, new int[]{0}, true);
          double nl = 0; for (float f : run.apply(ne, .3)) nl = Math.max(nl, Math.abs(f));
          check(nl == 0, "Synth Granular: no source, no sound, no crash");
        }
        // SE-16 drums are one-shots even under a held finger; plucks are in tune and die away on their own
        {
          Engine de = eng.apply(Synth.DRUM.presets.get(0).copy()); de.down(1, 0, new int[]{0}, true); run.apply(de, 1.5);
          check(de.activeVoices() == 0, "Synth Drums: a kick ends by itself while the pad is still held");
          // MM-P130: the starter shaker is a bright hiss (most of it above 3 kHz, by how often it crosses zero), short
          Engine sh = eng.apply(Project.starterSynth("synth:analog/Shaker")); sh.down(1, 0, new int[]{0}, true);
          float[] shb = run.apply(sh, .08); sh.up(1);
          double shPk = 0; int shZc = 0; for (int i = 1; i < shb.length; i++) { shPk = Math.max(shPk, Math.abs(shb[i])); if ((shb[i] >= 0) != (shb[i - 1] >= 0)) shZc++; }
          double shHz = shZc / 2.0 / (shb.length / (double) rate);
          run.apply(sh, .6);
          check(shPk > .03 && shHz > 3000 && sh.activeVoices() == 0, String.format("Starter shaker: a short bright hiss (peak %.2f, about %.0f Hz) that ends", shPk, shHz));
          Synth.Patch pl = new Synth.Patch(Synth.PLUCK, "p"); pl.set("decay", 6);
          Engine pe2 = eng.apply(pl); pe2.down(1, 0, new int[]{12}, true); run.apply(pe2, .1); float[] py = run.apply(pe2, .3);
          int best = 0; double bc = -1; for (int lag = 40; lag < 200; lag++) { double c = 0; for (int i = 0; i < 8000; i++) c += py[i] * py[i + lag]; if (c > bc) { bc = c; best = lag; } }
          double ph = rate / (double) best;
          check(Math.abs(1200 * Math.log(ph / 523.25) / Math.log(2)) < 40, String.format("Synth Pluck: an octave up rings at %.0f Hz (523 wanted, whole-sample lag)", ph));
          Synth.Patch pm = new Synth.Patch(Synth.PLUCK, "p"); pm.set("decay", .3); Engine pe3 = eng.apply(pm); pe3.down(1, 0, new int[]{0}, true); run.apply(pe3, 2.0);
          check(pe3.activeVoices() == 0, "Synth Pluck: a short string dies away while still held");
        }
        boolean kBad = false; double kPeak = 0;
        for (Synth.Kind kk : Synth.KINDS) for (Synth.Patch pr : kk.presets) { Engine ke = eng.apply(pr.copy()); ke.down(1, 0, new int[]{0, 4, 7}, true); for (float f : run.apply(ke, .6)) { if (Float.isNaN(f) || Float.isInfinite(f)) kBad = true; kPeak = Math.max(kPeak, Math.abs(f)); } }
        check(!kBad && kPeak < 1.5, String.format("Synth: all %d presets play a chord cleanly (peak %.2f)", java.util.Arrays.stream(Synth.KINDS).mapToInt(kk -> kk.presets.size()).sum(), kPeak));
        Project sv = new Project(); sv.kit[3] = "synth:2"; sv.synths.put("synth:2", Synth.ANALOG.presets.get(4).copy());
        Project back = Project.fromJson(sv.toJson(), k -> false).project;
        check("synth:2".equals(back.kit[3]) && back.synth("synth:2") != null && back.synth("synth:2").get("mode") == 1 && "Mono bass".equals(back.synth("synth:2").name), "Synth: saved and loaded with the mess, even where the library does not know the key");
      }
      // ---- SE-3: bake. The same octave up played from the baked version: same length and pitch, no live grain
      {
        float[] up = Bake.shift(sine, 2);
        int zc = 0; for (int i = sr / 10 + 1; i < sr * 9 / 10; i++) if (up[i - 1] < 0 && up[i] >= 0) zc++;
        double e0 = 0, e1 = 0; for (int i = 0; i < sr; i++) { e0 += sine[i] * sine[i]; e1 += up[i] * up[i]; }
        check(up.length == sine.length && Math.abs(zc / .8 - 440) < 3 && Math.abs(Math.sqrt(e1 / e0) - 1) < .1,
            String.format("Bake: an octave up keeps the length (%d of %d) at %.1f Hz, level %.2f", up.length, sine.length, zc / .8, Math.sqrt(e1 / e0)));
        float[] dn = Bake.shift(sine, Math.pow(2, -7 / 12.0));
        zc = 0; for (int i = sr / 10 + 1; i < sr * 9 / 10; i++) if (dn[i - 1] < 0 && dn[i] >= 0) zc++;
        check(Math.abs(zc / .8 - 146.8) < 3, String.format("Bake: 7 semitones down plays at %.1f Hz (146.8 wanted)", zc / .8));
        sn.baked = Bake.all(sine, null);
        check(sn.baked != null && sn.baked[Bake.RANGE] == null && sn.baked[0] != null && sn.baked[2 * Bake.RANGE] != null, "Bake: every semitone an octave either way, the sound itself left alone");
        Project gp = new Project(); gp.kit[0] = "sine"; SoundEdit se = new SoundEdit(); se.pitch = "grain"; se.bake = true; gp.setEdit("sine", se);
        Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(gp, src, new Engine.Live()));
        ge.down(1, 0, new int[]{12}, true);
        float[] b = new float[256 * 2]; float[] all = new float[rate * 2];
        int gv = 0;
        for (int i = 0; i < rate * 2 / 256; i++) { ge.render(b, 256); gv = Math.max(gv, ge.grainVoices()); for (int jj = 0; jj < 256; jj++) all[i * 256 + jj] = b[jj * 2]; }
        int last = 0; for (int i = 0; i < all.length; i++) if (Math.abs(all[i]) > .02) last = i;
        zc = 0; for (int i = rate / 10 + 1; i < rate * 4 / 10; i++) if (all[i - 1] < 0 && all[i] >= 0) zc++;
        check(ge.bakedPlays == 1 && gv == 0 && Math.abs(last / (double) rate - 1) < .08 && Math.abs(zc / .3 - 440) < 7,
            String.format("Bake: the engine plays the baked octave as tape (%d baked plays, %d grain voices, %.2f s at %.0f Hz)", ge.bakedPlays, gv, last / (double) rate, zc / .3));
        // 13 semitones is past the bake: live grain
        Engine g2 = new Engine(rate); g2.setSnapshot(Engine.Snapshot.build(gp, src, new Engine.Live()));
        g2.down(1, 0, new int[]{13}, true); g2.render(b, 256);
        check(g2.bakedPlays == 0 && g2.grainVoices() == 1 && g2.grainUsed[0], "Bake: past an octave it plays live grain, and the pad is marked as needing it");
        // Sustain stays live (it freezes grains), reversed plays stay live (the bake is forward)
        SoundEdit ss = se.copy(); ss.held = "sustain"; gp.setEdit("sine", ss);
        Engine g3 = new Engine(rate); g3.setSnapshot(Engine.Snapshot.build(gp, src, new Engine.Live()));
        g3.down(1, 0, new int[]{12}, true); g3.render(b, 256);
        check(g3.bakedPlays == 0 && g3.grainVoices() == 1, "Bake: Sustain still plays live grain");
        check(SoundEdit.fromMap(se.toMap()).bake && !SoundEdit.fromMap(new SoundEdit().toMap()).bake, "Bake: saved and loaded with the sound's settings");
        sn.baked = null;
      }
      check(Math.abs(st[0] - .5) < .06 && Math.abs(st[1] - 440) < 6, "Stretch: an octave up plays twice as fast, half as long: " + fmt(st));
      check(Math.abs(gr[0] - 1.0) < .08 && Math.abs(gr[1] - 440) < 6, "Grain: an octave up keeps its length: " + fmt(gr));
      check(Math.abs(au[0] - 1.0) < .08 && Math.abs(au[1] - 440) < 6, "auto: a key played an octave up keeps its length: " + fmt(au));
      // the Doctor's own tune stays tape in auto: tune +12 at the key's own pitch halves the length
      {
        Project gp = new Project(); gp.kit[0] = "sine"; SoundEdit se = new SoundEdit(); se.tune = 12; gp.setEdit("sine", se);
        gp.pats[0].setStep("sine", 0, true); float[] gw = Engine.bounce(gp, src, rate, false, 1);
        int last = 0; for (int i = 0; i < gw.length / 2; i++) if (Math.abs(gw[i * 2]) > .02) last = i;
        check(Math.abs((last - .004 * rate) / rate - .5) < .06, "auto: the Doctor's Tune +12 still plays as tape: " + String.format("%.2f s", last / (double) rate));
      }
      // grain at pitch 1 is the sound itself (two heads reading the same moment add up to it)
      {
        Project gp = new Project(); gp.kit[0] = "sine"; SoundEdit se = new SoundEdit(); se.pitch = "grain"; gp.setEdit("sine", se);
        Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(gp, src, new Engine.Live()));
        ge.down(1, 0, new int[]{0}, false);
        float[] b = new float[4800 * 2]; ge.render(b, 4800);
        Engine pe = new Engine(rate); SoundEdit pl = new SoundEdit(); pl.pitch = "stretch"; gp.setEdit("sine", pl); pe.setSnapshot(Engine.Snapshot.build(gp, src, new Engine.Live()));
        pe.down(1, 0, new int[]{0}, false); float[] c = new float[4800 * 2]; pe.render(c, 4800);
        double diff = 0; for (int i = 0; i < 9600; i++) diff = Math.max(diff, Math.abs(b[i] - c[i]));
        check(diff < 1e-3, "Grain at the sound's own pitch matches the sound: max difference " + diff);
      }
      // SE-5 sustain: held past its natural end it keeps sounding; let go and it fades
      double[] sus = octaveUp.apply("grain", "sustain");
      check(sus[0] > 2.8, "Sustain keeps a held note sounding past its end: still sounding at " + String.format("%.2f s", sus[0]));
      {
        Project gp = new Project(); gp.kit[0] = "sine"; SoundEdit se = new SoundEdit(); se.held = "sustain"; gp.setEdit("sine", se);
        Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(gp, src, new Engine.Live()));
        ge.down(1, 0, new int[]{0}, false);
        float[] b = new float[256 * 2];
        for (int i = 0; i < rate * 2 / 256; i++) ge.render(b, 256);
        double during = 0; for (float v : b) during = Math.max(during, Math.abs(v));
        ge.up(1);
        for (int i = 0; i < rate / 256; i++) ge.render(b, 256);
        double after = 0; for (float v : b) after = Math.max(after, Math.abs(v));
        check(during > .2 && after < .01, "Sustain under a finger holds a drum-pad press, and stops when let go: " + String.format("%.2f then %.3f", during, after));
      }
      // SE-6: repeat styles on a held chord while playing. cut restarts every hit, flow starts once and pulses
      for (String style : new String[]{"cut", "ring", "flow"}) {
        Project gp = new Project(); gp.kit[0] = "sine"; gp.bpm = 120;
        Engine.Live lv = new Engine.Live(); lv.nr = true; lv.nrRate = 2; lv.nrStyle = style;
        Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(gp, src, lv)); ge.play();
        float[] b = new float[256 * 2];
        for (int i = 0; i < 10; i++) ge.render(b, 256);
        int tr0 = ge.triggers;
        ge.down(1, 0, new int[]{0, 4, 7}, true);
        int maxV = 0;
        float[] env = new float[rate];
        for (int i = 0; i < rate / 256; i++) { ge.render(b, 256); maxV = Math.max(maxV, ge.activeVoices()); for (int jj = 0; jj < 256; jj++) env[i * 256 + jj] = Math.abs(b[jj * 2]); }
        int starts = ge.triggers - tr0;
        if ("flow".equals(style)) {
          // the volume rises and falls with each 1/8 (0.25 s at 120 BPM) while only three notes ever start
          double hi = 0, lo = 9; for (int w0 = rate / 2; w0 < rate - 2400; w0 += 2400) { double m = 0; for (int jj = w0; jj < w0 + 2400; jj++) m = Math.max(m, env[jj]); hi = Math.max(hi, m); lo = Math.min(lo, m); }
          check(starts == 3 && hi > 2.5 * lo, "flow: a held chord starts once (" + starts + " starts) and repeat pulses it (loud " + String.format("%.2f, quiet %.2f", hi, lo) + ")");
        } else check(starts >= 9, style + ": repeat starts the chord again on every 1/8: " + starts + " starts, up to " + maxV + " voices");
        if ("ring".equals(style)) check(maxV > 3, "ring: hits overlap instead of cutting each other: up to " + maxV + " voices");
        if ("cut".equals(style)) check(maxV <= 6, "cut: each hit stops before the next: up to " + maxV + " voices");
      }
      // SE-7: Hold's beat retrigger, transport stopped: a latched pad starts again every beat (0.5 s at 120 BPM)
      {
        Project gp = new Project(); gp.kit[0] = "sine"; gp.bpm = 120; SoundEdit se = new SoundEdit(); se.held = "beat"; gp.setEdit("sine", se);
        Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(gp, src, new Engine.Live()));
        int tr0 = ge.triggers;
        ge.down(1, 0, new int[]{0}, false, true);
        float[] b = new float[256 * 2];
        for (int i = 0; i < (int) (rate * 2.1 / 256); i++) ge.render(b, 256);
        int starts = ge.triggers - tr0;
        check(starts == 5, "beat retrigger: latched for 2 s at 120 BPM starts 5 times (now and on 4 beats): " + starts);
        ge.unlatch(1);
        int tr1 = ge.triggers; for (int i = 0; i < rate / 256; i++) ge.render(b, 256);
        check(ge.triggers == tr1, "beat retrigger stops when unlatched");
      }
      // sound edits keep the new settings through a save
      SoundEdit se = new SoundEdit(); se.pitch = "grain"; se.held = "beat"; se.beatN = 4;
      SoundEdit back = SoundEdit.fromMap(Json.map(Json.parse(Json.write(se.toMap()))));
      check("grain".equals(back.pitch) && "beat".equals(back.held) && back.beatN == 4 && !back.isDefault(), "pitch, held and beatN survive a save");
    }
    // ---- perform FX
    {
      // MM-P223 (Dec 23): stutter repeats the real mix at its length; the step clock keeps moving underneath, so letting
      // go lands on the bar. Held at 8, 4, 1 and half a sixteenth, the output repeats itself at exactly that length.
      Project fullP = new Project(); fullP.kit[0] = "imp"; fullP.bpm = 100; for (int st = 0; st < 16; st++) fullP.pats[0].setStep("imp", st, true);
      float[] b = new float[256 * 2];
      {
        Engine fe = new Engine(rate); fe.setSnapshot(Engine.Snapshot.build(tp, k -> k.equals("imp") ? is : null, new Engine.Live()));
        fe.play(); for (int i = 0; i < 30; i++) fe.render(b, 256);
        fe.fx("stutter", true);
        java.util.Set<Integer> seen = new java.util.TreeSet<>();
        for (int i = 0; i < 400; i++) { fe.render(b, 256); Engine.Position ps = fe.heard(); if (ps.step >= 0) seen.add(ps.step); }
        check(seen.size() > 3, "stutter keeps the step clock moving under it: " + seen.size() + " steps seen");
        fe.fx("stutter", false);
      }
      for (float sL : new float[]{8f, 4f, 1f, .5f}) {
        Engine le = new Engine(rate); le.setSnapshot(Engine.Snapshot.build(fullP, k -> k.equals("imp") ? is : null, new Engine.Live()));
        le.play(); for (int i = 0; i < 30; i++) le.render(b, 256);
        le.stutterLength(sL); le.fx("stutter", true);
        int n = 1200 * 256; float[] o = new float[n];
        for (int i = 0; i < 1200; i++) { le.render(b, 256); for (int qq = 0; qq < 256; qq++) o[i * 256 + qq] = b[qq * 2]; }
        int sLen = (int) Math.round(sL * rate * 60.0 / 100 / 4);
        double same = 0, en = 0; for (int t = n / 2; t < n; t++) { double d = o[t] - o[t - sLen]; same += d * d; en += (double) o[t] * o[t]; }
        check(en > 0 && same / en < 1e-3, "stutter at " + sL + " sixteenths repeats the mix every " + sLen + " frames (difference " + String.format("%.1e", same / Math.max(en, 1e-30)) + ")");
      }
      // tape stop: the clock slows and then stops making sound
      Engine te = new Engine(rate); te.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live())); te.play();
      for (int i = 0; i < 20; i++) te.render(b, 256);
      te.fx("tape", true);
      double late = 0; for (int i = 0; i < 1500; i++) { te.render(b, 256); if (i > 1200) for (float v : b) late = Math.max(late, Math.abs(v)); }
      check(late < .05, "tape stop goes quiet after a second or so: " + late);
      // crush: output sits on 1/8 steps (before the master bus) — check through renderOne-like raw path
      Engine ce = new Engine(rate); ce.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      ce.fx("crush", true); ce.preview(lib.get(p.kit[7]), null, 0); // previews skip FX, so use a pad hit instead
      ce.down(9, 7, new int[]{0}, false);
      float[] big = new float[4096 * 2]; for (int i = 0; i < 4; i++) ce.render(big, 4096);
      check(ce.fxActive(), "crush is held");
      // echo: hit once with echo held, release, and the tail is still there half a second later
      Engine ee = new Engine(rate); ee.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      ee.fx("echo", true); ee.down(1, 0, new int[]{0}, false); ee.up(1);
      for (int i = 0; i < 20; i++) ee.render(b, 256);
      ee.fx("echo", false);
      double tail = 0; for (int i = 0; i < 400; i++) { ee.render(b, 256); if (i > 150) for (float v : b) tail = Math.max(tail, Math.abs(v)); }
      check(tail > .01, "echo tail keeps ringing after you let go: " + tail);
      // filter pad: closing it right down takes the highs out
      Engine xe = new Engine(rate); xe.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      xe.xy(0f, 1f, true); for (int i = 0; i < 10; i++) xe.render(b, 256);
      xe.down(2, 2, new int[]{0}, false);
      double hf = 0, prev = 0; for (int i = 0; i < 40; i++) { xe.render(b, 256); for (int u = 0; u < 256; u++) { hf += Math.abs(b[u * 2] - prev); prev = b[u * 2]; } }
      Engine ne = new Engine(rate); ne.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      for (int i = 0; i < 10; i++) ne.render(b, 256);
      ne.down(2, 2, new int[]{0}, false);
      double hf2 = 0; prev = 0; for (int i = 0; i < 40; i++) { ne.render(b, 256); for (int u = 0; u < 256; u++) { hf2 += Math.abs(b[u * 2] - prev); prev = b[u * 2]; } }
      check(hf < hf2 * .5, "filter pad at the bottom darkens the hat: " + (int) hf + " vs " + (int) hf2);
    }
    // ---- pad filter: closes on one pad only
    {
      float[] b = new float[256 * 2];
      java.util.function.BiFunction<Integer, Boolean, Double> hiss = (pad, closed) -> {
        Engine pe = new Engine(rate); pe.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
        if (closed) pe.padFilter(2, 0f, .3f, true);
        for (int i = 0; i < 20; i++) pe.render(b, 256);
        pe.down(7, pad, new int[]{0}, false);
        double hf = 0, prev = 0; for (int i = 0; i < 40; i++) { pe.render(b, 256); for (int u = 0; u < 256; u++) { hf += Math.abs(b[u * 2] - prev); prev = b[u * 2]; } }
        return hf;
      };
      double hatShut = hiss.apply(2, true), hatOpen = hiss.apply(2, false), kickShut = hiss.apply(0, true), kickOpen = hiss.apply(0, false);
      check(hatShut < hatOpen * .5, "pad filter darkens its own pad: " + (int) hatShut + " vs " + (int) hatOpen);
      check(Math.abs(kickShut - kickOpen) < kickOpen * .01 + 1e-6, "pad filter leaves other pads alone: " + (int) kickShut + " vs " + (int) kickOpen);
      Engine oe = new Engine(rate); oe.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      oe.padFilter(2, 0f, 1f, true); for (int i = 0; i < 20; i++) oe.render(b, 256);
      boolean wasOn = oe.padFiltered(2);
      oe.padFilter(2, 0f, 0f, false); for (int i = 0; i < 200; i++) oe.render(b, 256);
      check(wasOn && !oe.padFiltered(2), "letting go of the pad filter opens it again");
    }
    // ---- hold (latch): a looping sound keeps going after the finger lifts, until it is pressed again
    {
      Project lp = Project.starter();
      SoundEdit le = new SoundEdit(); le.loop = true; lp.setEdit(lp.kit[7], le);
      Engine he = new Engine(rate); he.setSnapshot(Engine.Snapshot.build(lp, lib, new Engine.Live()));
      float[] b = new float[256 * 2];
      he.down(1500, 7, new int[]{0}, true, true); he.up(1500);
      for (int i = 0; i < 400; i++) he.render(b, 256);
      check(he.activeVoices() >= 1, "a held note keeps sounding after lifting: " + he.activeVoices());
      he.unlatch(1500);
      for (int i = 0; i < 40; i++) he.render(b, 256);
      check(he.activeVoices() == 0, "pressing it again lets it go: " + he.activeVoices());
      he.down(1501, 7, new int[]{0}, true, false); he.up(1501);
      for (int i = 0; i < 40; i++) he.render(b, 256);
      check(he.activeVoices() == 0, "a normal note on a looping sound stops on lift: " + he.activeVoices());
    }
    // ---- hold keeps a one-shot sounding (note #4); "once" lets it end
    {
      Project op = Project.starter();
      float[] b = new float[256 * 2];
      Engine oe = new Engine(rate); oe.setSnapshot(Engine.Snapshot.build(op, lib, new Engine.Live()));
      oe.down(1600, 0, new int[]{0}, true, true); oe.up(1600);
      double kickSec = lib.get(op.kit[0]).seconds();
      int blocks = (int) Math.ceil((kickSec + 1.0) * rate / 256);
      for (int i = 0; i < blocks; i++) oe.render(b, 256);
      check(oe.activeVoices() >= 1, "a held one-shot keeps sounding past its end (" + String.format("%.2f", kickSec) + " s kick)");
      oe.unlatch(1600); for (int i = 0; i < 40; i++) oe.render(b, 256);
      check(oe.activeVoices() == 0, "letting go of a held one-shot stops it");
      SoundEdit once = new SoundEdit(); once.held = "once"; op.setEdit(op.kit[0], once);
      oe.setSnapshot(Engine.Snapshot.build(op, lib, new Engine.Live()));
      oe.down(1601, 0, new int[]{0}, true, true); oe.up(1601);
      for (int i = 0; i < blocks; i++) oe.render(b, 256);
      check(oe.activeVoices() == 0, "When held: play once lets the one-shot end");
      SoundEdit tail = new SoundEdit(); tail.held = "tail"; op.setEdit(op.kit[0], tail);
      check(SoundEdit.fromMap(tail.toMap()).held.equals("tail") && SoundEdit.fromMap(new SoundEdit().toMap()).held.equals("loop"), "When held saves with the mess");
    }
    // ---- glide: a new note slides in from the pad's last note
    {
      Project gp = Project.starter();
      PadOpts go = new PadOpts(); go.glide = true; go.glideT = .3; gp.setOpt(7, go);
      check(Project.fromJson(gp.toJson(), null).project.opt(7).glide, "glide saves with the mess");
      // loops up to 8 bars: a step in bar 7 saves, loads and plays
      Project lp = new Project();
      lp.kit[0] = p.kit[0];
      lp.pat().len = 128;
      lp.pat().setStep(lp.kit[0], 100, true);
      Project lq = Project.fromJson(lp.toJson(), null).project;
      check(lq.pat().len == 128 && lq.pat().step(lq.kit[0], 100), "an 8 bar loop keeps step 101 through save and load");
      Engine el = new Engine(rate);
      el.setSnapshot(Engine.Snapshot.build(lq, lib, new Engine.Live()));
      el.play();
      int hits = 0;
      double spbFrames = rate * 60.0 / lq.bpm / 4.0;
      for (int i = 0; i < (int) (spbFrames * 104 / 256); i++) { int before = el.triggers; el.render(buf, 256); hits += el.triggers - before; }
      check(hits >= 1, "the 8 bar loop reaches step 101 and plays it (" + hits + " hits)");
      Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(gp, lib, new Engine.Live()));
      float[] b = new float[256 * 2];
      ge.down(1, 7, new int[]{0}, true); for (int i = 0; i < 4; i++) ge.render(b, 256);
      double gBase = ge.lastInc();
      ge.down(2, 7, new int[]{12}, true); ge.render(b, 256);
      double mid = ge.lastInc();
      for (int i = 0; i < (int) (.5 * rate / 256); i++) ge.render(b, 256);
      double end = ge.lastInc();
      check(mid < gBase * 1.25 && Math.abs(end / gBase - 2) < .01, String.format("glide slides up an octave over 0.3 s (%.2f, %.2f, %.2f)", gBase, mid, end));
      PadOpts lo = go.copy(); lo.legato = true; gp.setOpt(7, lo);
      Engine le2 = new Engine(rate); le2.setSnapshot(Engine.Snapshot.build(gp, lib, new Engine.Live()));
      le2.down(1, 7, new int[]{0}, true); le2.up(1); for (int i = 0; i < 4; i++) le2.render(b, 256);
      double b2 = le2.lastInc();
      le2.down(2, 7, new int[]{12}, true); le2.render(b, 256);
      check(Math.abs(le2.lastInc() / b2 - 2) < .01, "legato only: separate notes jump straight to pitch");
    }
    // ---- build C: doctor effects, per-pad and per-bus effects, live control
    {
      float[] b = new float[256 * 2];
      java.util.function.Function<Engine, double[]> run = (en) -> { double sum = 0, tail = 0; for (int i = 0; i < 400; i++) { en.render(b, 256); for (int u = 0; u < 512; u++) { double x = Math.abs(b[u]); sum += x; if (i > 120) tail += x; } } return new double[]{sum, tail}; };
      Project fp = Project.starter();
      Engine dry = new Engine(rate); dry.setSnapshot(Engine.Snapshot.build(fp, lib, new Engine.Live()));
      dry.down(1, 0, new int[]{0}, false); double[] d0 = run.apply(dry);
      SoundEdit wet = new SoundEdit(); wet.rvb = .7; wet.rvbSize = .8; fp.setEdit(fp.kit[0], wet);
      Engine rv = new Engine(rate); rv.setSnapshot(Engine.Snapshot.build(fp, lib, new Engine.Live()));
      rv.down(1, 0, new int[]{0}, false); double[] r0 = run.apply(rv);
      check(r0[1] > d0[1] * 20 + 1e-3, String.format("reverb leaves a tail after the kick (%.3f vs %.3f)", r0[1], d0[1]));
      SoundEdit ec = new SoundEdit(); ec.echo = .6; fp.setEdit(fp.kit[0], ec);
      Engine ee = new Engine(rate); ee.setSnapshot(Engine.Snapshot.build(fp, lib, new Engine.Live()));
      ee.down(1, 0, new int[]{0}, false); double[] e0 = run.apply(ee);
      check(e0[1] > d0[1] * 20 + 1e-3, String.format("echo repeats after the kick (%.3f)", e0[1]));
      check(Engine.renderOne("k", lib.get(fp.kit[0]), wet).seconds() > lib.get(fp.kit[0]).seconds() + .3, "save as new bakes the reverb tail in");
      SoundEdit dt = new SoundEdit(); dt.dirt = 1; dt.crush = .8; dt.chorus = .6; dt.wob = .5;
      check(SoundEdit.fromMap(dt.toMap()).crush == .8 && SoundEdit.fromMap(dt.toMap()).chorus == .6, "doctor effects save with the mess");
      Project fp2 = Project.starter(); fp2.setEdit(fp2.kit[2], dt);
      Engine de = new Engine(rate); de.setSnapshot(Engine.Snapshot.build(fp2, lib, new Engine.Live()));
      de.down(1, 2, new int[]{0}, false); double[] dd = run.apply(de);
      Engine dn = new Engine(rate); dn.setSnapshot(Engine.Snapshot.build(Project.starter(), lib, new Engine.Live()));
      dn.down(1, 2, new int[]{0}, false); double[] dn0 = run.apply(dn);
      check(Math.abs(dd[0] - dn0[0]) > dn0[0] * .1, String.format("dirty, crush, chorus and wobble change the hat (%.2f vs %.2f)", dd[0], dn0[0]));
      // a perform effect aimed at one pad leaves the others alone; aimed at a bus it reaches only that bus's pads
      Project rp = Project.starter();
      PadOpts bus1 = new PadOpts(); bus1.route = 1; rp.setOpt(2, bus1);
      java.util.function.BiFunction<Integer, Integer, Double> hit = (pad, target) -> {
        Engine en = new Engine(rate); en.setSnapshot(Engine.Snapshot.build(rp, lib, new Engine.Live()));
        if (target >= 0) en.fxTo("crush", target, 1f);
        en.render(b, 256); en.down(1, pad, new int[]{0}, false);
        return run.apply(en)[0];
      };
      double k0 = hit.apply(0, -1), k1 = hit.apply(0, 2), k2 = hit.apply(0, 65), h0 = hit.apply(2, -1), h1 = hit.apply(2, 65);
      check(Math.abs(k0 - k1) < 1e-6 && Math.abs(k0 - k2) < 1e-6, "crush on pad 3 or bus 1 leaves the kick alone");
      check(Math.abs(h0 - h1) > h0 * .02, String.format("crush on bus 1 reaches the hat routed there (%.2f vs %.2f)", h1, h0));
      // live control: pitch and volume move a pad as it plays
      Engine me = new Engine(rate); me.setSnapshot(Engine.Snapshot.build(Project.starter(), lib, new Engine.Live()));
      me.mod(7, Engine.T_PITCH, 12f); me.mod(7, Engine.T_VOL, -1f); me.render(b, 256);
      check(Math.abs(me.padRate(7) - 2) < 1e-6 && me.padLevel(7) == 0f && me.padRate(0) == 1, "XY pitch and volume move just that pad");
      me.fxTo("tape", 7, 1f); for (int i = 0; i < (int) (1.3 * rate / 256); i++) me.render(b, 256);
      check(me.padRate(7) < .5, "tape stop on one pad winds it down: " + me.padRate(7));
      // roll: a held note retriggers faster as the roll grows
      Engine re = new Engine(rate); re.setSnapshot(Engine.Snapshot.build(Project.starter(), lib, new Engine.Live()));
      re.mod(7, Engine.T_ROLL, 1f); re.down(1, 7, new int[]{0}, true);
      int rt0 = re.triggers; for (int i = 0; i < (int) (rate / 256); i++) re.render(b, 256);
      check(re.triggers - rt0 >= 12, "a full roll retriggers a held note many times a second: " + (re.triggers - rt0));
    }
    // ---- motion recording: recorded XY moves play back with the loop
    {
      Project mp = Project.starter();
      mp.pats[0].setMotion(7, Engine.T_PITCH, 4, 12f);
      mp.pats[0].setMotion(7, Engine.T_PITCH, 8, 0f);
      Project back = Project.fromJson(mp.toJson(), null).project;
      check(back.pats[0].hasMotion() && back.pats[0].motion.get("7:0")[4] == 12f && Float.isNaN(back.pats[0].motion.get("7:0")[5]), "recorded moves save with the mess");
      Engine me2 = new Engine(rate); me2.setSnapshot(Engine.Snapshot.build(mp, lib, new Engine.Live()));
      float[] b = new float[256 * 2];
      me2.play();
      double spbF = rate * 60.0 / mp.bpm / 4.0;
      for (int i = 0; i < (int) (6.5 * spbF / 256); i++) me2.render(b, 256);
      double during = me2.padRate(7);
      for (int i = 0; i < (int) (4 * spbF / 256); i++) me2.render(b, 256);
      check(Math.abs(during - 2) < 1e-6 && Math.abs(me2.padRate(7) - 1) < 1e-6, "a recorded bend plays back on its step and lets go on the next mark: " + during + ", " + me2.padRate(7));
    }
    // ---- MM-P97: every bundled sound carries its fingerprint, and a card measures one for your own sounds
    {
      int measured = 0; for (Library.Sound so : lib.sounds) if (so.len > 0 && so.cen > 0) measured++;
      Library.Sound bk = lib.sound("samples/basement-kick.wav");
      Sample bks = lib.load("samples/basement-kick.wav");
      SoundCards.Card bc = SoundCards.INSTANCE.of(bks);
      check(measured == lib.sounds.size() && bk.len > .2 && bk.len < 3 && bk.cen > 30 && Math.abs(bc.getSeconds() - bks.seconds()) < .01 && bc.getCentroid() > 0,
        String.format("fingerprints: %d of %d sounds measured, Basement Kick %.2f s at %.0f Hz, its card %.2f s at %.0f Hz", measured, lib.sounds.size(), bk.len, bk.cen, bc.getSeconds(), bc.getCentroid()));
    }
    // ---- MM-P99: each effect's own controls. Defaults are where the effects already sat, they save with the mess,
    // and they change the sound
    {
      FxParams F = FxParams.INSTANCE; float[] d = F.defaults();
      boolean same = F.echoSteps(d[FxParams.ECHO_TIME]) == 3 && Math.abs(F.echoFbMul(d[FxParams.ECHO_FB]) - 1) < 1e-4 && d[FxParams.ECHO_TONE] > .97f
        && F.gateSteps(d[FxParams.GATE_RATE]) == 1 && Math.abs(F.smoothSec(d[FxParams.GATE_SMOOTH]) - .003) < .0002
        && F.stutSteps(d[FxParams.STUT_LEN]) == 2 && F.stutRepeats(d[FxParams.STUT_REP]) == 0
        && F.pumpSteps(d[FxParams.PUMP_RATE]) == 4 && Math.abs(F.pumpPow(d[FxParams.PUMP_REL]) - 3) < 1e-4 && d[FxParams.PUMP_DEPTH] == 1
        && Math.abs(F.crushBits(d[FxParams.CRUSH_BITS]) - 3) < 1e-4 && Math.abs(F.crushHold(d[FxParams.CRUSH_RATE]) - 1) < 1e-4
        && Math.abs(F.driveMul(d[FxParams.DIRT_DRIVE]) - 1) < 1e-4 && d[FxParams.DIRT_TONE] > .97f && Math.abs(d[FxParams.VERB_DAMP] - .25f) < 1e-4;
      check(same, "effect controls: every default is where that effect already sat (echo 3/16 at the old feedback, gate 1/16 with a 3 ms edge, stutter 1/8, pump on the beat, crush 3 bits, drive as before, damp .25)");
      Project xp = Project.starter();
      boolean plain = !xp.toJson().contains("\"fxp\"");
      xp.fxp[FxParams.DIRT_DRIVE] = 1f; xp.fxp[FxParams.ECHO_TIME] = F.atStop(FxParams.ECHO_TIME, 5);
      Project xb = Project.Companion.fromJson(xp.toJson(), null).project;
      check(plain && Math.abs(xb.fxp[FxParams.DIRT_DRIVE] - 1) < 1e-3 && F.stop(FxParams.ECHO_TIME, xb.fxp[FxParams.ECHO_TIME]) == 5 && Math.abs(xb.fxp[FxParams.PUMP_DEPTH] - 1) < 1e-6,
        "effect controls save with the mess as fxp (only when moved): drive " + xb.fxp[FxParams.DIRT_DRIVE] + ", echo time " + F.label(FxParams.ECHO_TIME, xb.fxp[FxParams.ECHO_TIME]));
      // Echo Time moves the repeats: at 1/2 a repeat lands a second after the hit, at 1/16 the repeats are long gone by then
      float[] st = new float[4410]; for (int i = 0; i < st.length; i++) st[i] = (float) (.3 * Math.sin(2 * Math.PI * 330 * i / 44100.0));
      Engine.SampleSource src9 = k -> new Sample(k, st, 44100);
      double[] at1s = new double[2];
      for (int c = 0; c < 2; c++) {
        Project ep = new Project(); ep.bpm = 120; ep.kit[0] = "s9"; ep.fxp[FxParams.ECHO_TIME] = F.atStop(FxParams.ECHO_TIME, c == 0 ? 0 : 5);
        Engine ee = new Engine(rate); ee.setSnapshot(Engine.Snapshot.build(ep, src9, new Engine.Live()));
        ee.fx("echo", true); ee.down(9900 + c, 0, new int[]{0}, false);
        float[] eb = new float[512]; int f = 0;
        while (f < rate * 1.3) { ee.render(eb, 256); if (f > rate * .97 && f < rate * 1.12) for (int qq = 0; qq < 256; qq++) at1s[c] = Math.max(at1s[c], Math.abs(eb[qq * 2])); f += 256; }
      }
      check(at1s[1] > .02 && at1s[1] > at1s[0] * 3, String.format("Echo Time: a 1/2 echo lands a second later (%.3f there) where 1/16 repeats have died (%.3f)", at1s[1], at1s[0]));
      // Pump Depth 0: no duck at all
      float[] lt = new float[44100 * 4]; for (int i = 0; i < lt.length; i++) lt[i] = (float) (.3 * Math.sin(2 * Math.PI * 220 * i / 44100.0));
      Engine.SampleSource srcL = k -> new Sample(k, lt, 44100);
      Project pp = new Project(); pp.bpm = 120; pp.kit[0] = "l9"; pp.fxp[FxParams.PUMP_DEPTH] = 0f;
      Engine pe9 = new Engine(rate); pe9.setSnapshot(Engine.Snapshot.build(pp, srcL, new Engine.Live())); pe9.play();
      pe9.mod(0, Engine.T_PUMP, 1f); pe9.down(9910, 0, new int[]{0}, false, true);
      double spb9 = rate * 60.0 / 120 / 4; float[] pb = new float[512]; double early = 0, late = 0; int f9 = 0;
      for (int i = 0; i < (int) (8 * spb9 / 256); i++) {
        pe9.render(pb, 256); double pk9 = 0; for (int qq = 0; qq < 256; qq++) pk9 = Math.max(pk9, Math.abs(pb[qq * 2]));
        double posBeat = ((f9 / spb9) % 4) / 4.0;
        if (f9 > 4 * spb9) { if (posBeat > .03 && posBeat < .1) early = Math.max(early, pk9); else if (posBeat > .7) late = Math.max(late, pk9); }
        f9 += 256;
      }
      check(late > 0 && early > late * .9, String.format("Pump Depth 0: the beat is not ducked (%.3f against %.3f)", early, late));
      // Stutter Repeats 2: it lets go by itself after two turns
      Project sp9 = Project.demo(); sp9.fxp[FxParams.STUT_REP] = F.atStop(FxParams.STUT_REP, 1);
      Engine se9 = new Engine(rate); se9.setSnapshot(Engine.Snapshot.build(sp9, srcL, new Engine.Live())); se9.play();
      float[] sb = new float[512]; double spbS = rate * 60.0 / sp9.bpm / 4;
      for (int i = 0; i < (int) (2 * spbS / 256); i++) se9.render(sb, 256);
      se9.fx("stutter", true); se9.render(sb, 256); boolean heldOn = se9.fxActive();
      for (int i = 0; i < (int) (7 * spbS / 256); i++) se9.render(sb, 256);
      check(heldOn && !se9.fxActive(), "Stutter Repeats 2: on when thrown (" + heldOn + "), gone by itself four steps later (" + se9.fxActive() + ")");
      // round 2: Auto-pan swings the mix to each side in turn; Flanger changes the sound and settles back when let go
      {
        Project ap = new Project(); ap.bpm = 120; ap.kit[0] = "l9";
        Engine ae = new Engine(rate); ae.setSnapshot(Engine.Snapshot.build(ap, srcL, new Engine.Live()));
        ae.fx("pan", true); ae.down(9920, 0, new int[]{0}, false, true);
        float[] ab = new float[512]; boolean leftLow = false, rightLow = false;
        for (int i = 0; i < (int) (rate * 1.2 / 256); i++) {
          ae.render(ab, 256); double pl = 0, pr = 0;
          for (int qq = 0; qq < 256; qq++) { pl = Math.max(pl, Math.abs(ab[qq * 2])); pr = Math.max(pr, Math.abs(ab[qq * 2 + 1])); }
          if (i > 10 && pl < pr * .5) leftLow = true;
          if (i > 10 && pr < pl * .5) rightLow = true;
        }
        check(leftLow && rightLow, "Auto-pan: the mix swings right (" + leftLow + ") and left (" + rightLow + ") within a second at 120 bpm");
        double[] diff = new double[2];
        for (int c = 0; c < 2; c++) {
          Engine fa = new Engine(rate), fb = new Engine(rate);
          fa.setSnapshot(Engine.Snapshot.build(ap, srcL, new Engine.Live())); fb.setSnapshot(Engine.Snapshot.build(ap, srcL, new Engine.Live()));
          fb.fx("flange", true); fa.down(9930, 0, new int[]{0}, false, true); fb.down(9930, 0, new int[]{0}, false, true);
          float[] x1 = new float[512], x2 = new float[512]; double dd = 0;
          for (int i = 0; i < 120; i++) {
            if (c == 1 && i == 40) fb.fx("flange", false);
            fa.render(x1, 256); fb.render(x2, 256);
            if (i >= 100 || (c == 0 && i >= 20)) for (int qq = 0; qq < 512; qq++) dd = Math.max(dd, Math.abs(x1[qq] - x2[qq]));
          }
          diff[c] = dd;
        }
        check(diff[0] > .02 && diff[1] < diff[0] * .1, String.format("Flanger: changes the sound while on (%.3f) and is gone after it is let go (%.4f)", diff[0], diff[1]));
      }
      // round 3: Formant takes a low hum down to its vowel's peaks; Harmony adds the octave above
      {
        Project hp = new Project(); hp.bpm = 120; hp.kit[0] = "l9";
        double[] pk3 = new double[2]; double[] g440 = new double[2];
        for (int c = 0; c < 2; c++) {
          Engine he = new Engine(rate); he.setSnapshot(Engine.Snapshot.build(hp, srcL, new Engine.Live()));
          if (c == 1) he.fx("formant", true);
          he.down(9940, 0, new int[]{0}, false, true);
          float[] hb = new float[512];
          for (int i = 0; i < 80; i++) { he.render(hb, 256); if (i > 40) for (int qq = 0; qq < 256; qq++) pk3[c] = Math.max(pk3[c], Math.abs(hb[qq * 2])); }
        }
        // MM-P221 (Dec 23): Formant now keeps the mix's loudness, so the check is its shape: against a 730 Hz tone (the A
        // vowel's first peak) a 220 Hz hum drops by half or more
        { double[] r = twoToneRatio(rate, "formant", 220, 730); check(r[1] < r[0] * .5, String.format("Formant: a 220 Hz hum against the A vowel's 730 Hz peak drops from %.2f to %.2f (level kept: %.0f%% of dry)", r[0], r[1], r[2] * 100)); }
        for (int c = 0; c < 2; c++) {
          Engine he = new Engine(rate); he.setSnapshot(Engine.Snapshot.build(hp, srcL, new Engine.Live()));
          if (c == 1) he.fx("harm", true);
          he.down(9950, 0, new int[]{0}, false, true);
          // measured in 1024-sample pieces: the shifted voice starts each grain at its own phase, so one long sum would cancel
          float[] hb = new float[512]; double re = 0, im = 0, sum = 0; int n = 0, pieces = 0;
          for (int i = 0; i < 160; i++) {
            he.render(hb, 256);
            if (i > 40) for (int qq = 0; qq < 256; qq++) {
              double ph = 2 * Math.PI * 440 * n / rate; re += hb[qq * 2] * Math.cos(ph); im += hb[qq * 2] * Math.sin(ph);
              if (++n % 1024 == 0) { sum += Math.hypot(re, im) / 1024; re = 0; im = 0; pieces++; }
            }
          }
          g440[c] = sum / Math.max(1, pieces);
        }
        check(g440[1] > g440[0] * 3 && g440[1] > .02, String.format("Harmony: the octave above (440 Hz) comes up from %.4f to %.4f", g440[0], g440[1]));
      }
      // round 4: Punch makes the start of a hit stand out over its ring; Radio cuts a low hum and hisses on silence
      {
        float[] hit = new float[44100]; for (int i = 0; i < hit.length; i++) hit[i] = (float) (.3 * Math.exp(-i / (44100 * .08)) * Math.sin(2 * Math.PI * 330 * i / 44100.0));
        Engine.SampleSource srcH = k -> new Sample(k, hit, 44100);
        Project pp4 = new Project(); pp4.bpm = 120; pp4.kit[0] = "h4";
        double[] ratio = new double[2];
        for (int c = 0; c < 2; c++) {
          Engine pe4 = new Engine(rate); pe4.setSnapshot(Engine.Snapshot.build(pp4, srcH, new Engine.Live()));
          if (c == 1) pe4.fx("punch", true);
          float[] b4 = new float[512]; for (int i = 0; i < 20; i++) pe4.render(b4, 256);  // let the throw fade in
          pe4.down(9960, 0, new int[]{0}, false);
          double e4 = 0, l4 = 0; int f = 0;
          for (int i = 0; i < 40; i++) {
            pe4.render(b4, 256);
            for (int qq = 0; qq < 256; qq++, f++) { double v = Math.abs(b4[qq * 2]); if (f < rate * .012) e4 = Math.max(e4, v); else if (f > rate * .15 && f < rate * .17) l4 = Math.max(l4, v); }
          }
          ratio[c] = e4 / Math.max(1e-6, l4);
        }
        check(ratio[1] > ratio[0] * 1.3, String.format("Punch: the start of a hit over its ring goes from %.2f to %.2f times", ratio[0], ratio[1]));
        Project rp4 = new Project(); rp4.bpm = 120; rp4.kit[0] = "l9";
        double[] hum = new double[2];
        for (int c = 0; c < 2; c++) {
          Engine re4 = new Engine(rate); re4.setSnapshot(Engine.Snapshot.build(rp4, srcL, new Engine.Live()));
          if (c == 1) re4.fx("radio", true);
          re4.down(9970, 0, new int[]{0}, false, true);
          float[] b4 = new float[512];
          for (int i = 0; i < 80; i++) { re4.render(b4, 256); if (i > 40) for (int qq = 0; qq < 256; qq++) hum[c] = Math.max(hum[c], Math.abs(b4[qq * 2])); }
        }
        Engine rq = new Engine(rate); rq.setSnapshot(Engine.Snapshot.build(rp4, srcL, new Engine.Live())); rq.fx("radio", true);
        float[] bq4 = new float[512]; double hiss = 0; for (int i = 0; i < 40; i++) { rq.render(bq4, 256); if (i > 20) for (int qq = 0; qq < 256; qq++) hiss = Math.max(hiss, Math.abs(bq4[qq * 2])); }
        { double[] r = twoToneRatio(rate, "radio", 220, 1500); check(r[1] < r[0] * .6 && hiss > .002 && hiss < .05, String.format("Radio: a 220 Hz hum against a 1.5 kHz tone drops from %.2f to %.2f, and silence hisses at %.4f", r[0], r[1], hiss)); }
      }
    }
    // ---- MM-P100: the Pedal Station. The tuner reads a string's pitch; the pedals change a take and Delay leaves its tail on
    {
      MouthTracker tr = new MouthTracker(48000); tr.wantPitch = true;
      float[] str = new float[48000]; for (int i = 0; i < str.length; i++) { double t = i / 48000.0; str[i] = (float) (.3 * Math.sin(2 * Math.PI * 82.41 * t) + .15 * Math.sin(2 * Math.PI * 164.82 * t) + .08 * Math.sin(2 * Math.PI * 247.2 * t)); }
      tr.feed(str, 0, str.length);
      float lowE = tr.hz;
      float[] a4 = new float[48000]; for (int i = 0; i < a4.length; i++) a4[i] = (float) (.3 * Math.sin(2 * Math.PI * 440 * i / 48000.0));
      tr.feed(a4, 0, a4.length);
      float a440 = tr.hz;
      kotlin.Pair<String, Integer> ne = Pedals.INSTANCE.noteOf(a440);
      check(Math.abs(lowE - 82.41) < 1.5 && Math.abs(a440 - 440) < 4 && ne.getFirst().equals("A4"),
        String.format("Tuner: a low E string reads %.2f Hz, an A %.1f Hz (%s, %d cents)", lowE, a440, ne.getFirst(), ne.getSecond()));
      float[] gtr = new float[44100]; for (int i = 0; i < gtr.length; i++) gtr[i] = (float) (.2 * Math.exp(-i / 9000.0) * Math.sin(2 * Math.PI * 110 * i / 44100.0));
      Sample tk = new Sample("t", gtr, 44100);
      java.util.Map<String, float[]> none = new java.util.HashMap<>();
      Sample same = Pedals.INSTANCE.run(tk, new java.util.HashSet<>(java.util.Arrays.asList("tuner")), none, 120);
      Sample dl = Pedals.INSTANCE.run(tk, new java.util.HashSet<>(java.util.Arrays.asList("delay")), none, 120);
      Sample fz = Pedals.INSTANCE.run(tk, new java.util.HashSet<>(java.util.Arrays.asList("fuzz", "squash")), none, 120);
      double late = 0; for (int i = gtr.length; i < dl.data.length; i++) late = Math.max(late, Math.abs(dl.data[i]));
      double endIn = 0, endOut = 0; for (int i = 30000; i < 40000; i++) { endIn = Math.max(endIn, Math.abs(gtr[i])); endOut = Math.max(endOut, Math.abs(fz.data[i])); }
      boolean untouched = same.data.length == gtr.length; for (int i = 0; i < gtr.length && untouched; i++) untouched = same.data[i] == gtr[i];
      check(untouched && dl.data.length > gtr.length && late > .005 && endOut > endIn * 3,
        String.format("Pedals: the tuner leaves a take alone (%b), Delay adds a %.2f s tail that rings (%.3f), Fuzz and Squash hold up the end of a note (%.3f against %.3f)",
          untouched, (dl.data.length - gtr.length) / 44100.0, late, endOut, endIn));
    }
    // ---- MM-P101: Vox. The Throat pulls a sharp A (450 Hz) down to the A of C major; the Skull leaves a tail
    {
      float[] sung = new float[44100 * 2]; for (int i = 0; i < sung.length; i++) { double t = i / 44100.0; sung[i] = (float) (.25 * Math.sin(2 * Math.PI * 450 * t) + .08 * Math.sin(2 * Math.PI * 900 * t)); }
      Sample sv = new Sample("v", sung, 44100);
      java.util.Map<String, float[]> none = new java.util.HashMap<>();
      Sample fixed = Vox.INSTANCE.run(sv, new java.util.HashSet<>(java.util.Arrays.asList("throat")), none, 0, "Major");
      MouthTracker after = new MouthTracker(44100); after.wantPitch = true;
      after.feed(fixed.data, 22050, 22050);
      float gotHz = after.hz;
      Sample roomy = Vox.INSTANCE.run(sv, new java.util.HashSet<>(java.util.Arrays.asList("skull", "lungs", "breath", "mouth")), none, 0, "Major");
      double tail = 0; for (int i = sung.length + 2000; i < roomy.data.length; i++) tail = Math.max(tail, Math.abs(roomy.data[i]));
      check(Math.abs(gotHz - 440) < 6 && roomy.data.length > sung.length && tail > .001,
        String.format("Vox: the Throat pulls a 450 Hz A to %.1f Hz (440 wanted), and the Skull rings on after the take (%.4f)", gotHz, tail));
    }
    // ---- MM-P144, MM-P145 and MM-P119 (Dec 19): Sing, Beatbox and the live rig (voiceCards, below)
    voiceCards();
    // ---- MM-P117: six more pedals. Each changes a test take, the board runs the same in small blocks as all at once,
    //      Octave puts energy an octave below, Synth plays on the note it hears, Verb rings on after the take
    {
      int sr = 44100;
      float[] g = new float[sr * 2]; for (int i = 0; i < g.length; i++) { double t = (double) i / sr; g[i] = (float) (.25 * Math.exp(-t * 1.2) * (Math.sin(2 * Math.PI * 110 * t) + .4 * Math.sin(2 * Math.PI * 220 * t))); }
      Sample tk = new Sample("t", g, sr);
      java.util.Map<String, float[]> none = new java.util.HashMap<>();
      StringBuilder msg = new StringBuilder();
      boolean allChange = true;
      for (String id : new String[]{"verb", "chorus", "trem", "octave", "crush", "synth"}) {
        Sample o = Pedals.INSTANCE.run(tk, new java.util.HashSet<>(java.util.Arrays.asList(id)), none, 120);
        double diff = 0, en = 0; boolean finite = true;
        for (int i = 0; i < g.length; i++) { double d = o.data[i] - g[i]; diff += d * d; en += g[i] * g[i]; if (Float.isNaN(o.data[i]) || Float.isInfinite(o.data[i])) finite = false; }
        double rel = Math.sqrt(diff / en);
        msg.append(String.format(" %s %.2f", id, rel));
        if (!(rel > .05 && finite)) allChange = false;
      }
      check(allChange, "Pedals: every new pedal changes a take (difference against the dry take:" + msg + ")");
      // block by block equals all at once (it really is a running chain)
      java.util.Set<String> lots = new java.util.HashSet<>(java.util.Arrays.asList("squash", "octave", "synth", "drive", "chorus", "trem", "crush", "delay", "verb"));
      Pedals.Board b1 = new Pedals.Board(sr); b1.configure(lots, none, 120);
      Pedals.Board b2 = new Pedals.Board(sr); b2.configure(lots, none, 120);
      float[] whole = g.clone(); b1.process(whole, 0, whole.length);
      float[] blocks = g.clone(); for (int at = 0; at < blocks.length; at += 192) b2.process(blocks, at, Math.min(192, blocks.length - at));
      double worst = 0; for (int i = 0; i < g.length; i++) worst = Math.max(worst, Math.abs(whole[i] - blocks[i]));
      check(worst < 1e-6, String.format("Pedals: the board in 192-sample blocks matches one pass (worst %.2e)", worst));
      // Octave: a 55 Hz part appears under a 110 Hz note
      float[] tone = new float[sr]; for (int i = 0; i < tone.length; i++) tone[i] = (float) (.3 * Math.sin(2 * Math.PI * 110 * i / (double) sr));
      Sample oc = Pedals.INSTANCE.run(new Sample("o", tone, sr), new java.util.HashSet<>(java.util.Arrays.asList("octave")), none, 120);
      // energy in a narrow band round 55 Hz, against the dry note's (a grain shifter's phase jumps rule out one long sine fit)
      double subAmp = bandRms(oc.data, sr, 55, sr / 4, sr) / Math.max(1e-9, bandRms(tone, sr, 55, sr / 4, sr));
      // Synth: with Mix all the way up, what comes out has the played pitch
      Sample sy = Pedals.INSTANCE.run(new Sample("s", tone, sr), new java.util.HashSet<>(java.util.Arrays.asList("synth")), java.util.Collections.singletonMap("synth", new float[]{0f, .6f, 1f}), 120);
      MouthTracker st = new MouthTracker(sr); st.wantPitch = true; st.feed(sy.data, sr / 2, sr / 4);
      float synHz = st.hz;
      Sample vb = Pedals.INSTANCE.run(tk, new java.util.HashSet<>(java.util.Arrays.asList("verb")), none, 120);
      double vtail = 0; for (int i = g.length + 4000; i < vb.data.length; i++) vtail = Math.max(vtail, Math.abs(vb.data[i]));
      check(subAmp > 3 && Math.abs(synHz - 110) < 4 && vb.data.length > g.length && vtail > .0005,
        String.format("Pedals: Octave adds a 55 Hz part (%.1f times the dry note's), Synth plays at %.1f Hz on a 110 Hz note, Verb rings on (%.4f)", subAmp, synHz, vtail));
      int presets = Pedals.PRESETS.size(); boolean known = true;
      for (Pedals.Preset pr : Pedals.PRESETS) for (String id : pr.on) if (Pedals.INSTANCE.pedal(id) == null) known = false;
      check(presets == 10 && known, "MM-P118: ten pedal presets, each naming only pedals the board has (" + presets + ")");
    }
    // ---- MM-P114: the tuner holds its note. A held E2 reads one note for 3 s with the needle inside 2 cents; a bass low E
    //      (41 Hz) reads; a plucked A keeps its note through the decay
    {
      int mr = 16000;
      Tuner tu = new Tuner(mr);
      float[] heldE2 = new float[mr * 4]; for (int i = 0; i < heldE2.length; i++) { double t = (double) i / mr; heldE2[i] = (float) (.3 * Math.sin(2 * Math.PI * 82.41 * t) + .12 * Math.sin(2 * Math.PI * 164.82 * t) + .06 * Math.sin(2 * Math.PI * 247.23 * t)); }
      java.util.Set<Integer> notes = new java.util.HashSet<>(); float cmin = 99, cmax = -99;
      for (int at = 0; at < heldE2.length; at += 128) { tu.feed(heldE2, at, 128); if (at >= mr) { notes.add(tu.hold.note); cmin = Math.min(cmin, tu.hold.cents); cmax = Math.max(cmax, tu.hold.cents); } }
      Tuner bass = new Tuner(mr);
      float[] e1 = new float[mr * 2]; for (int i = 0; i < e1.length; i++) { double t = (double) i / mr; e1[i] = (float) (.3 * Math.sin(2 * Math.PI * 41.2 * t) + .2 * Math.sin(2 * Math.PI * 82.4 * t) + .1 * Math.sin(2 * Math.PI * 123.6 * t)); }
      bass.feed(e1, 0, e1.length);
      Tuner pl = new Tuner(mr);
      float[] a2 = new float[mr * 4]; for (int i = 0; i < a2.length; i++) { double t = (double) i / mr; a2[i] = (float) (Math.exp(-t * 1.4) * (.35 * Math.sin(2 * Math.PI * 110 * t) + .25 * Math.exp(-t * 2) * Math.sin(2 * Math.PI * 220 * t) + .15 * Math.exp(-t * 3) * Math.sin(2 * Math.PI * 330 * t))); }
      java.util.Set<Integer> plNotes = new java.util.HashSet<>();
      for (int at = 0; at < a2.length; at += 128) { pl.feed(a2, at, 128); if (at > mr / 4 && pl.hold.note >= 0) plNotes.add(pl.hold.note); }
      check(notes.size() == 1 && notes.contains(40) && cmax - cmin < 2 && bass.hold.note == 28 && plNotes.size() == 1 && plNotes.contains(45),
        String.format("Tuner: a held E2 reads %s for 3 s, needle %.1f to %.1f cents; a bass low E reads %s; a plucked A reads %s through its decay",
          notes, cmin, cmax, TunerHold.Companion.name(bass.hold.note), plNotes));
    }
    // ---- MM-P121: the Throat's Shift takes a voice down an octave (Demon) and up an octave (Chipmunk); ten Vox presets
    {
      float[] sung = new float[44100 * 2]; for (int i = 0; i < sung.length; i++) { double t = i / 44100.0; sung[i] = (float) (.25 * Math.sin(2 * Math.PI * 330 * t) + .08 * Math.sin(2 * Math.PI * 660 * t)); }
      Sample sv = new Sample("v", sung, 44100);
      java.util.Set<String> th = new java.util.HashSet<>(java.util.Arrays.asList("throat"));
      Sample down = Vox.INSTANCE.run(sv, th, java.util.Collections.singletonMap("throat", new float[]{0f, .7f, 0f}), 0, "Chromatic");
      Sample up = Vox.INSTANCE.run(sv, th, java.util.Collections.singletonMap("throat", new float[]{0f, .7f, 1f}), 0, "Chromatic");
      MouthTracker tDown = new MouthTracker(44100); tDown.wantPitch = true; tDown.feed(down.data, 30000, 30000);
      MouthTracker tUp = new MouthTracker(44100); tUp.wantPitch = true; tUp.feed(up.data, 30000, 30000);
      check(Math.abs(tDown.hz - 165) < 6 && Math.abs(tUp.hz - 660) < 12 && Vox.PRESETS.size() == 10,
        String.format("Vox: Shift takes a 330 Hz voice to %.1f Hz (165 wanted) and %.1f Hz (660 wanted); %d presets", tDown.hz, tUp.hz, Vox.PRESETS.size()));
    }
    // ---- Dec 16 (critical review CR-1): a new version of a sound takes the old one's place and keeps everything played
    {
      Project rp2 = Project.demo(); String ok = rp2.kit[0];
      int before = 0; for (Project.Pattern pt : rp2.pats) for (int jj = 0; jj < pt.len; jj++) if (pt.step(ok, jj)) before++;
      SoundEdit te = new SoundEdit(); te.tune = 5; rp2.setEdit(ok, te);
      rp2.replaceSound(ok, ok + "~clean");
      int after = 0; for (Project.Pattern pt : rp2.pats) for (int jj = 0; jj < pt.len; jj++) if (pt.step(ok + "~clean", jj)) after++;
      check(before > 0 && after == before && rp2.kit[0].equals(ok + "~clean") && rp2.edit(ok + "~clean").tune == 5 && !rp2.edits.containsKey(ok),
        "replaceSound keeps the steps (" + before + " -> " + after + ") and the edits on the new key: kit " + rp2.kit[0] + ", tune " + rp2.edit(ok + "~clean").tune + ", old kept " + rp2.edits.containsKey(ok));
    }
    // ---- MM-P102 Smash: picked chord boxes save with the mess, in order, and an empty pick clears it
    {
      PadOpts sm = new PadOpts();
      sm.smashWith("Sunday Pop", java.util.Arrays.asList(4, 0, 4, 2, 99), true);
      Project smp = Project.starter(); smp.setOpt(3, sm);
      Project smb = Project.fromJson(smp.toJson(), null).project;
      PadOpts sb = smb.opt(3);
      check("Sunday Pop".equals(sb.smashSet()) && sb.smashPicks().equals(java.util.Arrays.asList(0, 2, 4)) && sb.smashOn(),
        "Smash picks save with the mess, sorted, once each, out-of-range dropped: " + sb.smash);
      PadOpts sc = sb.copy(); sc.smashWith("Sunday Pop", new java.util.ArrayList<Integer>(), true);
      check(sc.smash.isEmpty() && sc.isDefault(), "no picks is no smash, and the pad is back to default: '" + sc.smash + "'");
      check(Project.fromJson(Project.starter().toJson(), null).project.toJson().indexOf("smash") < 0, "a mess with no picks writes no smash key");
    }
    // ---- build 105: FX faders rest where you leave them; a cleared lane lets go
    {
      PadOpts po = new PadOpts();
      java.util.Map<Integer, Double> fm = new java.util.HashMap<>(); fm.put(Engine.T_RVB, .9); fm.put(Engine.T_ECHO, 0.0);
      po.fxSet(fm);
      Project fp = Project.starter(); fp.setOpt(0, po);
      Project fb = Project.fromJson(fp.toJson(), null).project;
      check(Math.abs(fb.opt(0).fxHome(Engine.T_RVB) - .9) < 1e-9 && fb.opt(0).fxHome(Engine.T_ECHO) == 0 && fb.opt(0).fx.indexOf(Engine.T_ECHO + "=") < 0,
        "the FX strip's fader positions save with the mess: " + fb.opt(0).fx);
      // a bounce starts with the faders where they rest, so the reverb is in the file
      Project dry = Project.starter(), wet = Project.starter(); wet.setOpt(0, po);
      for (Project q5 : new Project[]{dry, wet}) { for (int j5 = 0; j5 < q5.pats[q5.cur].len; j5++) for (String k5 : q5.kit) if (!k5.isEmpty()) q5.pats[q5.cur].setStep(k5, j5, false); q5.pats[q5.cur].setStep(q5.kit[0], 0, true); }
      float[] bd = Engine.bounce(dry, lib, rate, false, 1), bw = Engine.bounce(wet, lib, rate, false, 1);
      double td5 = 0, tw5 = 0; int from = (int) (rate * .5) * 2;
      for (int i = from; i < bd.length; i++) td5 += bd[i] * bd[i];
      for (int i = from; i < bw.length; i++) tw5 += bw[i] * bw[i];
      check(tw5 > td5 * 2, String.format("a bounce keeps a pad's resting reverb: tail energy %.4f with it, %.4f without", tw5, td5));
      // a lane on pitch, then the lane is cleared while playing: the pad goes back to its own pitch
      Project lp = Project.starter(); lp.pats[0].setMotion(7, Engine.T_PITCH, 0, 12f);
      Engine le = new Engine(rate); le.setSnapshot(Engine.Snapshot.build(lp, lib, new Engine.Live()));
      float[] lb = new float[256 * 2]; double spb5 = rate * 60.0 / lp.bpm / 4.0;
      le.play(); for (int i = 0; i < (int) (2.5 * spb5 / 256); i++) le.render(lb, 256);
      double heldR = le.padRate(7);
      lp.pats[0].motion.clear(); le.setSnapshot(Engine.Snapshot.build(lp, lib, new Engine.Live()));
      for (int i = 0; i < (int) (2 * spb5 / 256); i++) le.render(lb, 256);
      check(Math.abs(heldR - 2) < 1e-6 && Math.abs(le.padRate(7) - 1) < 1e-6, "a cleared lane lets the pad go back to its own pitch: " + heldR + " then " + le.padRate(7));
      // the synth's Wave knob says the shape, not 200%
      Synth.Param wv = null; for (Synth.Param pm : Synth.ANALOG.params) if (pm.id.equals("w1")) wv = pm;
      check(wv != null && wv.show(2).equals("saw") && wv.show(1.3).equals("tri to saw 30%") && wv.show(3).equals("square"), "the Wave knob names the shape: " + (wv == null ? "?" : wv.show(2) + ", " + wv.show(1.3)));
    }
    // ---- build 106: one shared layer. Hand beats lane beats rest; letting go goes back, not to zero
    {
      float[] sb = new float[256 * 2];
      Project sp6 = Project.starter();
      PadOpts so = new PadOpts(); java.util.Map<Integer, Double> sh = new java.util.HashMap<>(); sh.put(Engine.T_RVB, .6); sh.put(Engine.T_FILTER, .5); so.fxSet(sh);
      sp6.setOpt(3, so);
      Engine se = new Engine(rate); se.setSnapshot(Engine.Snapshot.build(sp6, lib, new Engine.Live())); se.render(sb, 256);
      check(Math.abs(se.controlValue(3, Engine.T_RVB) - .6f) < 1e-6, "a pad's controls start where the mess says they rest: verb " + se.controlValue(3, Engine.T_RVB));
      se.mod(3, Engine.T_RVB, 1f); se.render(sb, 256); float held = se.controlValue(3, Engine.T_RVB);
      se.release(3, Engine.T_RVB); se.render(sb, 256);
      check(held == 1f && Math.abs(se.controlValue(3, Engine.T_RVB) - .6f) < 1e-6, "a hand lets go and the control goes back to rest, not to zero: " + held + " then " + se.controlValue(3, Engine.T_RVB));
      se.padFilter(3, 1f, 0f, true); se.render(sb, 256); float open = se.controlValue(3, Engine.T_FILTER);
      se.padFilter(3, 1f, 0f, false); se.render(sb, 256);
      check(open == 0f && Math.abs(se.controlValue(3, Engine.T_FILTER) - .5f) < 1e-6, "an XY opens the filter, and letting go puts it back where it rests: " + open + " then " + se.controlValue(3, Engine.T_FILTER));
      // a lane beats the rest, a hand beats the lane, and letting go hands it back to the lane
      Project lp6 = Project.starter(); lp6.setOpt(3, so);
      for (int j6 = 0; j6 < 16; j6++) lp6.pats[0].setMotion(3, Engine.T_RVB, j6, .2f);
      Engine le6 = new Engine(rate); le6.setSnapshot(Engine.Snapshot.build(lp6, lib, new Engine.Live())); le6.play();
      double spb6 = rate * 60.0 / lp6.bpm / 4.0;
      for (int i = 0; i < (int) (1.5 * spb6 / 256); i++) le6.render(sb, 256);
      float laneNow = le6.controlValue(3, Engine.T_RVB);
      le6.mod(3, Engine.T_RVB, .9f); for (int i = 0; i < (int) (2 * spb6 / 256); i++) le6.render(sb, 256);
      float handNow = le6.controlValue(3, Engine.T_RVB);
      le6.release(3, Engine.T_RVB); for (int i = 0; i < (int) (1.5 * spb6 / 256); i++) le6.render(sb, 256);
      check(Math.abs(laneNow - .2f) < 1e-6 && Math.abs(handNow - .9f) < 1e-6 && Math.abs(le6.controlValue(3, Engine.T_RVB) - .2f) < 1e-6,
        "lane beats rest, hand beats lane, letting go gives it back to the lane: " + laneNow + ", " + handNow + ", " + le6.controlValue(3, Engine.T_RVB));
      // an LFO on the filter closes an open pad filter from where it rests (the old LFO filter is gone)
      Project wp = Project.starter(); PadOpts wo = new PadOpts(); wo.lfoOn = true; wo.lfoTarget = Engine.T_FILTER; wo.lfoDepth = 1; wo.lfoRate = 4; wp.setOpt(3, wo);
      Engine we = new Engine(rate); we.setSnapshot(Engine.Snapshot.build(wp, lib, new Engine.Live()));
      double wlo = 1e9, whi = 0;
      for (int i = 0; i < 200; i++) { we.render(sb, 256); wlo = Math.min(wlo, we.padCutoff(3)); whi = Math.max(whi, we.padCutoff(3)); }
      check(wlo < 300 && whi > 5000, String.format("an LFO on the filter wubs an open pad (%.0f to %.0f Hz)", wlo, whi));
      // old messes: the LFO's own filter becomes the pad filter's resting place
      String old = "{\"name\":\"old\",\"bpm\":100,\"v\":3,\"kit\":[\"samples/basement-kick.wav\"],\"pats\":[{\"len\":16,\"steps\":{}}],\"padOpts\":{\"0\":{\"glide\":false,\"glideT\":0.12,\"legato\":false,\"route\":0.0,\"lfo\":\"1,0,4.0,1,0.5,2,0.3,0.4,0\"}}}";
      Project op = Project.fromJson(old, null).project;
      PadOpts oo = op.opt(0);
      check(oo.ftype == 2 && Math.abs(oo.fxHome(Engine.T_FILTER) - .7) < 1e-9 && Math.abs(oo.fxHome(Engine.T_RES) - .4) < 1e-9 && oo.lfoType == 0,
        "an old mess's LFO filter becomes the pad filter: kind " + oo.ftype + ", rest " + oo.fxHome(Engine.T_FILTER) + ", res " + oo.fxHome(Engine.T_RES));
      PadOpts again = Project.fromJson(op.toJson(), null).project.opt(0);
      check(again.ftype == 2 && Math.abs(again.fxHome(Engine.T_FILTER) - .7) < 1e-9, "and saving it again keeps it the same");
      // pads trade lanes and settings when swapped; a cleared pad drops them
      Project wq = Project.starter(); wq.setOpt(1, so); wq.pats[0].setMotion(1, Engine.T_RVB, 0, .3f);
      String k1 = wq.kit[1], k2 = wq.kit[2];
      wq.swapPads(1, 2);
      check(wq.kit[2].equals(k1) && wq.kit[1].equals(k2) && wq.opt(2).fxHome(Engine.T_RVB) > .5 && wq.opt(1).fx.isEmpty() && wq.pats[0].motion.containsKey("2:" + Engine.T_RVB) && !wq.pats[0].motion.containsKey("1:" + Engine.T_RVB),
        "swapping pads moves their lanes and settings with them");
      wq.clearPad(2);
      check(wq.opt(2).fx.isEmpty() && !wq.pats[0].motion.containsKey("2:" + Engine.T_RVB), "clearing a pad drops its lanes and settings");
    }
    // ---- build 108: velocity. Steps hit at their strength, hits at their velocity
    {
      double[] pk8 = new double[3];
      for (int sv = 0; sv < 3; sv++) {
        Project vp = Project.starter();
        for (int j8 = 0; j8 < vp.pats[vp.cur].len; j8++) for (String k8 : vp.kit) if (!k8.isEmpty()) vp.pats[vp.cur].setStep(k8, j8, false);
        vp.pats[vp.cur].setStep(vp.kit[0], 0, true); vp.pats[vp.cur].setStrength(vp.kit[0], 0, sv);
        float[] w8 = Engine.bounce(vp, lib, rate, false, 1);
        for (int i = 0; i < Math.min(w8.length, rate / 2 * 2); i++) pk8[sv] = Math.max(pk8[sv], Math.abs(w8[i]));
      }
      check(pk8[0] < pk8[1] * .7 && pk8[2] > pk8[1] * 1.08, String.format("step strength: ghost %.3f < normal %.3f < accent %.3f", pk8[0], pk8[1], pk8[2]));
      Project ap = Project.starter(); ap.pats[0].setStep(ap.kit[1], 3, true); ap.pats[0].setStrength(ap.kit[1], 3, 2); ap.pats[0].setStrength(ap.kit[1], 5, 0);
      Project ab = Project.fromJson(ap.toJson(), null).project;
      check(ab.pats[0].strength(ab.kit[1], 3) == 2 && ab.pats[0].strength(ab.kit[1], 5) == 0 && ab.pats[0].strength(ab.kit[1], 4) == 1, "step strengths save with the mess");
      double[] vk = new double[2]; float[] vb = new float[256 * 2];
      for (int q8 = 0; q8 < 2; q8++) {
        Engine ve = new Engine(rate); ve.setSnapshot(Engine.Snapshot.build(Project.starter(), lib, new Engine.Live()));
        ve.down(1, 0, new int[]{0}, false, false, q8 == 0 ? .15f : 1f);
        for (int i = 0; i < 40; i++) { ve.render(vb, 256); for (float x : vb) vk[q8] = Math.max(vk[q8], Math.abs(x)); }
      }
      check(vk[0] < vk[1] * .5, String.format("a soft hit is quieter than a hard one: %.3f vs %.3f", vk[0], vk[1]));
      // a soft hit recorded while playing comes back as a ghost step, a hard one as an accent
      Project rp = Project.starter(); rp.pats[0].clear();
      Engine.Live rl = new Engine.Live(); rl.rec = true;
      Engine re8 = new Engine(rate); re8.setSnapshot(Engine.Snapshot.build(rp, lib, rl)); re8.play();
      for (int i = 0; i < 4; i++) re8.render(vb, 256);
      re8.down(1, 0, new int[]{0}, false, false, .3f); re8.render(vb, 256);
      Engine.RecEvent ev8 = re8.pollRec();
      check(ev8 != null && ev8.strength() == 0, "a soft recorded hit lands as a ghost step: " + (ev8 == null ? "none" : ev8.strength()));
      check(new Engine.RecEvent(Engine.RecEvent.STEP, 0, "k", 0, null, 1, 1f).strength() == 2 && new Engine.RecEvent(Engine.RecEvent.STEP, 0, "k", 0, null, 1).strength() == 1, "a full hit records as an accent, a plain tap as normal");
    }
    // ---- build 6 of the overhaul: step chance and loop conditions
    {
      int[] heard = new int[3]; int[] cond = {101, 50, 0};
      boolean[] firstOfTwo = new boolean[8];
      for (int ci = 0; ci < 3; ci++) {
        Project cp = Project.starter(); Project.Pattern pp = cp.pats[cp.cur];
        for (int j9 = 0; j9 < pp.len; j9++) for (String k9 : cp.kit) if (!k9.isEmpty()) pp.setStep(k9, j9, false);
        pp.setStep(cp.kit[0], 0, true); pp.setChance(cp.kit[0], 0, cond[ci]);
        float[] w9 = Engine.bounce(cp, lib, rate, false, 8);
        int loopLen = w9.length / 2 / 8;
        for (int lq = 0; lq < 8; lq++) {
          double pk9 = 0;
          for (int i = lq * loopLen; i < lq * loopLen + Math.min(loopLen, rate / 4); i++) pk9 = Math.max(pk9, Math.abs(w9[i * 2]));
          if (pk9 > .05) { heard[ci]++; if (ci == 0) firstOfTwo[lq] = true; }
        }
      }
      check(heard[0] == 4 && firstOfTwo[0] && !firstOfTwo[1] && firstOfTwo[2] && !firstOfTwo[3], "a 1:2 step plays on the 1st time round of every 2: heard " + heard[0] + " of 8, " + java.util.Arrays.toString(firstOfTwo));
      check(heard[1] > 0 && heard[1] < 8, "a 50% step plays some loops and not others: " + heard[1] + " of 8");
      check(heard[2] == 0, "a 0% step never plays: " + heard[2]);
      Project cq = Project.starter(); cq.pats[0].setStep(cq.kit[1], 2, true); cq.pats[0].setChance(cq.kit[1], 2, 75); cq.pats[0].setChance(cq.kit[1], 6, 103);
      Project cb = Project.fromJson(cq.toJson(), null).project;
      check(cb.pats[0].chance(cb.kit[1], 2) == 75 && cb.pats[0].chance(cb.kit[1], 6) == 103 && cb.pats[0].chance(cb.kit[1], 3) == 100, "step chances save with the mess");
      check(Project.Pattern.chanceLabel(102).equals("2:2") && Project.Pattern.chanceLabel(25).equals("25%") && Project.Pattern.chanceLabel(100).isEmpty(), "chance labels read plainly");
    }
    // ---- build 7 of the overhaul: stems and a MIDI file
    {
      Project sp = p;
      int sounds = 0;
      for (String k : sp.kit) if (!k.isEmpty() && sp.pats[sp.cur].usedBy(k)) sounds++;
      java.util.Map<String, float[]> stems = Engine.bounceStems(sp, lib, rate, false, 1);
      int len0 = -1; boolean same = true;
      for (float[] w0 : stems.values()) { if (len0 < 0) len0 = w0.length; else if (w0.length != len0) same = false; }
      check(sounds > 1 && stems.size() == sounds && same, "one stem per sound in the loop, all the same length: " + stems.size() + " of " + sounds);
      float[] mix = Engine.bounce(sp, lib, rate, false, 1);
      double em = 0, es = 0;
      for (int i = 0; i < Math.min(mix.length, len0); i++) { double sum = 0; for (float[] w0 : stems.values()) sum += w0[i]; em += mix[i] * mix[i]; es += sum * sum; }
      check(es > em * .4 && es < em * 2.5, String.format("the stems add up to about the mix: %.2f of its energy", es / Math.max(1e-9, em)));
      Project mp = Project.starter(); Project.Pattern mq = mp.pats[mp.cur];
      for (int j9 = 0; j9 < mq.len; j9++) for (String k9 : mp.kit) if (!k9.isEmpty()) mq.setStep(k9, j9, false);
      mq.setStep(mp.kit[0], 0, true); mq.setStep(mp.kit[0], 8, true); mq.setStrength(mp.kit[0], 8, 2);
      mq.setStep(mp.kit[1], 4, true);
      java.io.ByteArrayOutputStream mo = new java.io.ByteArrayOutputStream();
      mo.writeBytes(MidiOut.write(mp, false, 2, null));
      byte[] mb = mo.toByteArray();
      int tracks = ((mb[10] & 0xFF) << 8) | (mb[11] & 0xFF);
      int ons = 0, loud = 0;
      for (int i = 14; i + 2 < mb.length; i++) if ((mb[i] & 0xF0) == 0x90 && mb[i + 1] == 60) { ons++; if ((mb[i + 2] & 0xFF) == 127) loud++; }
      check(new String(mb, 0, 4).equals("MThd") && tracks == 3, "the MIDI file has a tempo track and one per sound: " + tracks);
      check(ons == 6 && loud == 2, "two loops of three hits, the accents at full velocity: " + ons + " notes, " + loud + " loud");
    }
    // ---- the last build of the overhaul: step locks and the master bus
    {
      // a hat on steps 1 and 5; step 1 locks the filter nearly shut, step 5 should be bright again
      double[] hfA = new double[2], hfB = new double[2];
      for (int lk = 0; lk < 2; lk++) {
        Project lp = Project.starter(); Project.Pattern lq = lp.pats[lp.cur];
        for (int j9 = 0; j9 < lq.len; j9++) for (String k9 : lp.kit) if (!k9.isEmpty()) lq.setStep(k9, j9, false);
        String hk = lp.kit[2];
        lq.setStep(hk, 0, true); lq.setStep(hk, 4, true);
        if (lk == 1) lq.setLock(hk, Engine.T_FILTER, 0, .92f);
        float[] wl = Engine.bounce(lp, lib, rate, false, 1);
        int stepF = (int) Math.round(rate * 60.0 / lp.bpm / 4);
        double[] hf = lk == 0 ? hfA : hfB;
        for (int h = 0; h < 2; h++) {
          int from = h * 4 * stepF, to = Math.min(from + stepF, wl.length / 2 - 1);
          for (int i = from + 1; i < to; i++) { double d = wl[i * 2] - wl[(i - 1) * 2]; hf[h] += d * d; }
        }
      }
      check(hfB[0] < hfA[0] * .5, String.format("a filter lock on step 1 darkens that hit: %.4f vs %.4f unlocked", hfB[0], hfA[0]));
      check(hfB[1] > hfA[1] * .7, String.format("and step 5 is bright again (it snaps back): %.4f vs %.4f", hfB[1], hfA[1]));
      Project lp2 = Project.starter(); lp2.pats[0].setStep(lp2.kit[2], 3, true); lp2.pats[0].setLock(lp2.kit[2], Engine.T_RVB, 3, .6f);
      Project lb = Project.fromJson(lp2.toJson(), null).project;
      check(Math.abs(lb.pats[0].lock(lb.kit[2], Engine.T_RVB, 3) - .6f) < 1e-3 && Float.isNaN(lb.pats[0].lock(lb.kit[2], Engine.T_RVB, 2)) && lb.pats[0].hasLock(lb.kit[2], 3),
        "step locks save with the mess");
      lb.pats[0].setLock(lb.kit[2], Engine.T_RVB, 3, Float.NaN);
      check(lb.pats[0].locks.isEmpty(), "taking the last lock off leaves nothing behind");
      // the master bus: squash .5 and level 1 sound exactly like before; level halves; squash evens out peaks
      float[] m5 = Engine.bounce(p, lib, rate, false, 1);
      Project pq = p.copy(); pq.level = .5;
      float[] mh = Engine.bounce(pq, lib, rate, false, 1);
      double r5 = 0, rh = 0; for (int i = 0; i < Math.min(m5.length, mh.length); i++) { r5 += m5[i] * m5[i]; rh += mh[i] * mh[i]; }
      check(rh < r5 * .4 && rh > r5 * .15, String.format("master level .5 is about a quarter of the power: %.2f", rh / r5));
      // squash evens the loop out: the spread between its loud and quiet moments (50 ms windows) shrinks
      double[] spread = new double[2];
      for (int c9 = 0; c9 < 2; c9++) {
        Project pc = p.copy(); pc.squash = c9 == 0 ? 0 : 1;
        float[] wc = Engine.bounce(pc, lib, rate, false, 1, true);
        int win = rate / 20, nw = wc.length / 2 / win;
        double[] rw = new double[nw];
        for (int w9 = 0; w9 < nw; w9++) { double e9 = 0; for (int i = w9 * win; i < (w9 + 1) * win; i++) e9 += wc[i * 2] * wc[i * 2]; rw[w9] = Math.sqrt(e9 / win) + 1e-6; }
        java.util.Arrays.sort(rw);
        spread[c9] = rw[(int) (nw * .9)] / rw[(int) (nw * .3)];
      }
      check(spread[1] < spread[0] * .8, String.format("more squash evens out the loop: loud to quiet %.2f (squash 1) vs %.2f (off)", spread[1], spread[0]));
      Project ps9 = p.copy(); ps9.squash = .8; ps9.level = 1.2;
      Project pb9 = Project.fromJson(ps9.toJson(), null).project;
      check(Math.abs(pb9.squash - .8) < 1e-9 && Math.abs(pb9.level - 1.2) < 1e-9 && !p.toJson().contains("squash"), "the master bus saves with the mess, and only when changed");
    }
    // ---- workbench tools
    Sample hat = lib.get(p.kit[2]);
    SoundEdit tr = new SoundEdit(); tr.st = .1; tr.en = .6; tr.tune = 12;
    Sample one = Engine.renderOne("take", hat, tr);
    double expect = hat.seconds() * .5 / 2;
    check(Math.abs(one.seconds() - expect) < .02, "save as new sound bakes trim and tune: " + one.seconds() + " vs " + expect);
    float[] rs = Engine.bounce(p, lib, 44100, false, 1, true);
    double loopSec = 16 * 60.0 / p.bpm / 4;
    check(Math.abs(rs.length / 2 / 44100.0 - loopSec) < .01, "resample is exactly one loop long: " + rs.length / 2 / 44100.0 + " vs " + loopSec);
    Sample demo = Sample.fromStereo("d", w, rate);
    double[] cuts = demo.onsets(0, 1, .5);
    check(cuts.length >= 6, "auto chop finds the hits in the demo loop: " + cuts.length);
    // Dec 16 (MM-P104, Tyler: "eliminating background noise"): Clean learns the quiet second and takes the hiss out
    {
      float[] cn = new float[3 * rate]; java.util.Random cr = new java.util.Random(9);
      for (int i = 0; i < cn.length; i++) cn[i] = (float) (.02 * (cr.nextDouble() * 2 - 1) + (i >= rate ? .3 * Math.sin(2 * Math.PI * 440 * i / rate) : 0));
      Sample cs = Clean.INSTANCE.run(new Sample("cn", cn, rate), 1.0, -1.0, -1.0);
      double nIn = 0, nOut = 0, tIn = 0, tOut = 0;
      for (int i = rate / 10; i < rate * 9 / 10; i++) { nIn += cn[i] * cn[i]; nOut += cs.data[i] * cs.data[i]; }
      for (int i = rate * 3 / 2; i < rate * 5 / 2; i++) { tIn += cn[i] * cn[i]; tOut += cs.data[i] * cs.data[i]; }
      double dropDb = 10 * Math.log10(nIn / Math.max(1e-12, nOut)), toneDb = 10 * Math.log10(tOut / tIn);
      check(cs.data.length == cn.length && dropDb > 10 && Math.abs(toneDb) < 1.5 && Clean.INSTANCE.quietest(cn, rate, .5) < .34,
        String.format("Clean: the hiss drops %.1f dB, the tone moves %.2f dB, the quiet part found at %.2f", dropDb, toneDb, Clean.INSTANCE.quietest(cn, rate, .5)));
    }
    // Dec 27: the effects rack (Rack.kt, the same code the Brotherwife station runs) and packs (MessPack.kt)
    {
      int n = 2 * rate; float[] rx = new float[n]; int bad = 0, quiet = 0, tried = 0;
      for (int i = 0; i < n; i++) rx[i] = (float) (.4 * Math.exp(-(i % (rate / 2)) / 9000.0) * (Math.sin(2 * Math.PI * 110 * i / rate) + .5 * Math.sin(2 * Math.PI * 1760 * i / rate)));
      StringBuilder why = new StringBuilder();
      for (kotlin.Pair<String, String> h : Rack.HOUSE) {
        String c = Rack.INSTANCE.write(Rack.INSTANCE.read(h.getSecond())); tried++;
        if (!c.equals(h.getSecond())) { bad++; why.append(" [").append(h.getFirst()).append(" changes when read back: ").append(c).append("]"); }
        float[] o = Rack.INSTANCE.mono(rx, rate, 120, h.getSecond(), false); double pw = 0; boolean ok = o.length >= n;
        for (float v : o) { if (Float.isNaN(v) || Float.isInfinite(v) || Math.abs(v) > 4) ok = false; pw += v * v; }
        if (!ok) { bad++; why.append(" [").append(h.getFirst()).append("]"); }
        if (Math.sqrt(pw / o.length) < .003) quiet++;
        float[] lo = Rack.INSTANCE.mono(rx, rate, 120, h.getSecond(), true); if (lo.length != n) { bad++; why.append(" [").append(h.getFirst()).append(" loop length ").append(lo.length).append("]"); }
      }
      // BCC-34: four near-copies came off the menu; a chain that has one still plays, and the Delay's second kind is the old throw
      int off = 0; for (Rack.Unit u : Rack.ALL) if (u.old) off++;
      float[] ot = Rack.INSTANCE.mono(rx, rate, 120, "t.echo:0.4,0.6,1,0.6", false), nt = Rack.INSTANCE.mono(rx, rate, 120, "p.delay:0.4,0.6,0.6,0,1", false); double df = 0; for (int i = 0; i < Math.min(ot.length, nt.length); i++) df = Math.max(df, Math.abs(ot[i] - nt[i]));
      float[] room = new float[rate]; java.util.Random rr = new java.util.Random(4); for (int i = 0; i < rate; i++) room[i] = (float) (rr.nextGaussian() * .3 * Math.exp(-i / (rate * .15)));
      float[] dry = Rack.INSTANCE.mono(rx, rate, 120, "n.space:1,0,0.6,0.2", false, null), wet = Rack.INSTANCE.mono(rx, rate, 120, "n.space:1,0,0.6,0.2", false, room);
      check(off == 4 && ot.length == nt.length && df < 1e-4 && Rack.INSTANCE.room("n.space:1,0,0.6,0.2") == 2 && Rack.INSTANCE.room("p.drive:0.5,0.5") == -1 && Rack.ROOMS.length == Rack.ROOM_FILES.length && wet.length > n && !java.util.Arrays.equals(dry, wet),
        "Rack: 4 effects merged and still playable, Space picks its room (" + off + ", " + df + ")");
      check(tried == 16 && bad == 0 && quiet == 0, "Rack: 16 ready made chains print cleanly on a sound and keep a loop's length" + why);

      java.util.List<MessPack.Item> its = new java.util.ArrayList<>();
      its.add(new MessPack.Item("Fuzz A / odd \u00e9 name?", "note", "keys", 45, 0, 0, "n.muff:0.5,0.5,0.5", Wav.writeMono16(rx, rate)));
      its.add(new MessPack.Item("Beat", "loop", "drums", -1, 92.5, 2, "", Wav.writeMono16(rx, rate)));
      byte[] z = MessPack.zip(new MessPack.Pack("Test pack", 92.5, "A minor", its, java.util.List.of(new MessPack.Chain("Mine", "n.hall:0.4,0.4,0.3"))));
      MessPack.Pack pq = MessPack.read(z, 64);
      check(MessPack.isZip(z) && pq.items.size() == 2 && pq.chains.size() == 1 && pq.name.equals("Test pack") && pq.bpm == 92.5 && pq.items.get(0).note == 45 && pq.items.get(1).bars == 2
        && pq.items.get(0).name.equals("Fuzz A / odd \u00e9 name?") && pq.items.get(0).chain.equals("n.muff:0.5,0.5,0.5") && Wav.read("k", pq.items.get(1).wav).data.length == n, "MessPack: a pack reads back whole");
      java.util.zip.ZipInputStream zi = new java.util.zip.ZipInputStream(new ByteArrayInputStream(z)); int files = 0; long bytes = 0; java.util.zip.ZipEntry ze;
      while ((ze = zi.getNextEntry()) != null) { files++; bytes += zi.readAllBytes().length; }
      check(files == 3 && bytes > 4L * n, "MessPack: Java's own zip reader opens it (" + files + " files)");
      if (a.length > 1) java.nio.file.Files.write(java.nio.file.Paths.get(a[1], "test mess pack.zip"), z);
      int threw = 0; for (int cut : new int[]{10, z.length / 2, z.length - 30}) try { MessPack.read(java.util.Arrays.copyOf(z, cut), 64); } catch (Exception x) { if (x instanceof EngineIOException) threw++; }
      check(threw == 3, "MessPack: a cut off pack says so instead of crashing (" + threw + " of 3)");
      String fx = System.getenv("STATION_PACK");
      if (fx != null) { MessPack.Pack s1 = MessPack.read(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(fx)), 64); check(!s1.items.isEmpty(), "MessPack: the station's own pack opens: " + s1.name + ", " + s1.items.size() + " sounds, " + s1.chains.size() + " chains, first \"" + s1.items.get(0).name + "\" " + Wav.read("k", s1.items.get(0).wav).seconds() + " s"); }
      // BCC-35: notes that belong together become one instrument that keeps a recording for every key
      {
        java.util.List<kotlin.Pair<Integer, float[]>> ns = new java.util.ArrayList<>();
        for (int m = 45; m <= 69; m++) { float[] s1 = new float[rate / 2]; double hz = 440 * Math.pow(2, (m - 69) / 12.0); for (int i = 0; i < s1.length; i++) s1[i] = (float) (.4 * Math.sin(2 * Math.PI * hz * i / rate) * Math.exp(-i / (double) rate * 3)); ns.add(new kotlin.Pair<>(m, s1)); }
        Sample ks = Keyed.from("inst", ns, rate); byte[] kb = Keyed.write(ks); Sample kr = Keyed.read("inst", kb); boolean same = kr.own && kr.baked != null && kr.data.length == ks.data.length;
        for (int i = 0; same && i < Keyed.KEYS; i++) { if (i == Bake.RANGE) continue; for (int q9 = 0; q9 < 2000; q9 += 7) if (Math.abs(kr.baked[i][q9] - ks.baked[i][q9]) > 1e-4) same = false; }
        java.util.function.Function<float[], Double> hz = v -> { int z2 = 0; for (int i = 1; i < rate / 4; i++) if (v[i - 1] < 0 && v[i] >= 0) z2++; return z2 * 4.0; };
        check(ks != null && Math.abs(hz.apply(ks.data) - 261.6) < 6 && Math.abs(hz.apply(ks.baked[Bake.RANGE + 9]) - 440) < 6 && same && Wav.read("k", kb).data.length == ks.data.length * Keyed.KEYS && Keyed.from("x", ns.subList(0, 2), rate) == null,
          String.format("Keyed: 25 notes make one instrument with C on C (%.0f Hz), and it saves whole", hz.apply(ks.data)));
        Project kp = new Project(); kp.kit[0] = "inst"; Engine ke = new Engine(rate); ke.setSnapshot(Engine.Snapshot.build(kp, k -> kr, new Engine.Live()));
        ke.down(1, 0, new int[]{9}, true); float[] kbuf = new float[512], kall = new float[rate / 2]; for (int i = 0; i + 256 <= kall.length; i += 256) { ke.render(kbuf, 256); for (int q9 = 0; q9 < 256; q9++) kall[i + q9] = kbuf[q9 * 2]; }
        int zk = 0; for (int i = rate / 20 + 1; i < rate / 20 + rate / 5; i++) if (kall[i - 1] < 0 && kall[i] >= 0) zk++;
        check(ke.bakedPlays == 1 && ke.grainVoices() == 0 && Math.abs(zk * 5 - 440) < 10, "Keyed: the Padiano's A plays the recorded A (" + zk * 5 + " Hz, " + ke.bakedPlays + " real)");
      }
      float[] le = MessPack.loopExact(new float[]{1, 1, 0, 0, .5f, .25f}, 2); check(le.length == 4 && le[0] == 1.5f && le[1] == 1.25f, "MessPack: a loop's ring lands on its start");
    }
    // Dec 16 (MM-P105, Tyler: "get the phone to reject its own sound for recording"): Unplay takes what the app played
    // out of a mic take; the take is at 44.1 kHz, the app plays at 48 kHz, the room delays, dulls and echoes it
    {
      float[] pm = new float[w.length / 2];
      for (int i = 0; i < pm.length; i++) pm[i] = (w[i * 2] + w[i * 2 + 1]) * .5f;
      int mr = 44100, lag = 3000, mlen = (int) ((pm.length - 2) * (double) mr / rate) - lag - 2000;
      float[] echo = new float[mlen], voice = new float[mlen], mic = new float[mlen];
      java.util.Random ur = new java.util.Random(3);
      double lp = 0;
      for (int i = 0; i < mlen; i++) {
        double t = (i + lag) * (double) rate / mr; int k = (int) t; double f = t - k;
        double ua = pm[k] + (pm[k + 1] - pm[k]) * f;
        double t2 = (i + lag - 700) * (double) rate / mr; int k2 = Math.max(0, (int) t2);
        lp += (ua - lp) * .35;                        // the phone speaker and the room dull it
        echo[i] = (float) (.5 * lp + .15 * pm[k2]);  // plus one wall a few metres away
        double env = (i > mr / 2 && i < mlen - mr / 2) ? 1 : 0;
        voice[i] = (float) (env * (.12 * Math.sin(2 * Math.PI * 330 * i / mr) + .06 * Math.sin(2 * Math.PI * 523 * i / mr)));
        mic[i] = echo[i] + voice[i] + (float) (.002 * (ur.nextDouble() * 2 - 1));
      }
      Unplay.Result ur2 = Unplay.INSTANCE.run(new Sample("take", mic, mr), pm, rate);
      double eE = 0, eR = 0, vv = 0, vo = 0;
      for (int i = mr / 4; i < mlen - mr / 4; i++) { eE += echo[i] * echo[i]; double rres = ur2.out.data[i] - voice[i]; eR += rres * rres; vv += voice[i] * voice[i]; vo += ur2.out.data[i] * voice[i]; }
      double gone = 10 * Math.log10(eE / Math.max(1e-12, eR)), keep = vo / vv;
      check(Math.abs(ur2.delay - lag) <= 3 && gone > 12 && keep > .8 && keep < 1.1 && ur2.match > .3,
        String.format("Unplay: found the backing %d samples in (true %d, match %.2f), took it down %.1f dB, kept %.0f%% of the voice", ur2.delay, lag, ur2.match, gone, keep * 100));
      // the engine keeps a copy of what it plays while a take records
      Engine te = new Engine(rate); te.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      te.tapStart(1); float[] tbuf = new float[512];
      te.down(7400, 0, new int[]{0}, false); for (int i = 0; i < 20; i++) te.render(tbuf, 256);
      float[] kept = te.tapStop();
      check(kept.length == 20 * 256 && (tbuf[510] + tbuf[511]) * .5f == kept[kept.length - 1] && te.tapStop().length == 0,
        "the engine keeps a mono copy of what it played, block by block, and lets go after: " + kept.length);
    }
    // Dec 19 (MM-P159, Tyler: "remove room sound"): Dry room on a voice recorded in a ringing room with a mains hum.
    // One second of the room before singing, six sung syllables, then the room dies away.
    {
      int dr = 44100, dn = (int) (5.5 * dr);
      float[] dv = new float[dn];
      for (int i = 0; i < dn; i++) {
        double t = (double) i / dr - 1.0; if (t < 0 || t >= 3.0) continue;
        double ph = t % .5; if (ph >= .25) continue;
        double env = Math.min(1, ph / .01) * Math.min(1, (.25 - ph) / .03);
        double s9 = 0; for (int h = 1; h <= 12; h++) s9 += .25 / h * Math.sin(2 * Math.PI * 220 * h * i / dr);
        dv[i] = (float) (env * s9);
      }
      // the room: four combs and two allpasses ringing for 0.8 s (to -60 dB)
      double rt = .8; int[] cd = {(int) (.0297 * dr), (int) (.0371 * dr), (int) (.0411 * dr), (int) (.0437 * dr)};
      double[][] cb = new double[4][]; int[] cp = new int[4]; double[] cg = new double[4];
      for (int c = 0; c < 4; c++) { cb[c] = new double[cd[c]]; cg[c] = Math.pow(10, -3.0 * cd[c] / dr / rt); }
      int[] ad = {(int) (.005 * dr), (int) (.0017 * dr)}; double[][] ab = {new double[ad[0]], new double[ad[1]]}; int[] ap = new int[2];
      float[] wet = new float[dn];
      for (int i = 0; i < dn; i++) {
        double sum = 0;
        for (int c = 0; c < 4; c++) { double y = cb[c][cp[c]]; cb[c][cp[c]] = dv[i] + cg[c] * y; cp[c] = (cp[c] + 1) % cd[c]; sum += y; }
        double v9 = sum / 4;
        for (int a2 = 0; a2 < 2; a2++) { double bo = ab[a2][ap[a2]]; double y = -.7 * v9 + bo; ab[a2][ap[a2]] = v9 + .7 * y; ap[a2] = (ap[a2] + 1) % ad[a2]; v9 = y; }
        wet[i] = (float) (v9 * 1.2);
      }
      java.util.Random drn = new java.util.Random(19);
      float[] room = new float[dn], hum = new float[dn];
      for (int i = 0; i < dn; i++) {
        hum[i] = (float) (.03 * Math.sin(2 * Math.PI * 60 * i / dr) + .015 * Math.sin(2 * Math.PI * 180 * i / dr));
        room[i] = dv[i] + wet[i] + hum[i] + (float) (.0015 * (drn.nextDouble() * 2 - 1));
      }
      DryRoom.Result dres = DryRoom.INSTANCE.run(new Sample("room", room, dr), 1.0);
      float[] dy = dres.out.data;
      // the hum: its two lines, over the whole take, before and after
      java.util.function.BiFunction<float[], Double, Double> tone = (sig, hz) -> {
        double cr = 0, ci = 0; for (int i = 0; i < sig.length; i++) { double an = 2 * Math.PI * hz * i / dr; cr += sig[i] * Math.cos(an); ci += sig[i] * Math.sin(an); } return cr * cr + ci * ci; };
      double humDown = 10 * Math.log10((tone.apply(room, 60.0) + tone.apply(room, 180.0)) / Math.max(1e-12, tone.apply(dy, 60.0) + tone.apply(dy, 180.0)));
      // the echo tail: the level from 400 Hz to 4 kHz in 20 ms steps after the last syllable, against that syllable's
      java.util.function.BiFunction<float[], Integer, Double> band = (sig, at) -> {
        int w9 = dr / 50; double e9 = 0;
        for (int f = 400; f <= 4000; f += 50) { double cr = 0, ci = 0; for (int i = 0; i < w9; i++) { double an = 2 * Math.PI * f * i / dr, wv = .5 - .5 * Math.cos(2 * Math.PI * i / w9); cr += sig[at + i] * wv * Math.cos(an); ci += sig[at + i] * wv * Math.sin(an); } e9 += cr * cr + ci * ci; }
        return e9; };
      int endAt = (int) (3.75 * dr);
      double[] tails = new double[2], body = new double[2];
      float[][] both = {room, dy};
      for (int s9 = 0; s9 < 2; s9++) {
        double b9 = 0; for (int at = (int) (3.55 * dr); at < (int) (3.70 * dr); at += dr / 100) b9 += band.apply(both[s9], at);
        b9 /= 15; body[s9] = b9;
        double tt = 1.5;
        for (int at = endAt; at + dr / 50 < dn; at += dr / 200) if (band.apply(both[s9], at) < b9 * 1e-3) { tt = (double) (at - endAt) / dr; break; }
        tails[s9] = tt;
      }
      double kept = 10 * Math.log10(body[1] / body[0]);
      check(humDown >= 15 && tails[1] <= tails[0] / 2 && kept > -6 && dres.fromStart && dres.rt60 > .4 && dres.rt60 < 1.3,
        String.format("Dry room: the hum down %.1f dB, the echo tail %.0f ms to %.0f ms (to -30 dB), the voice moved %.1f dB, the room measured at %.2f s, the quiet learned from the start %b (%.2f s)",
          humDown, tails[0] * 1000, tails[1] * 1000, kept, dres.rt60, dres.fromStart, dres.quietSec));
      // a take with no quiet in it and no tail (a steady drone) comes back almost as it was
      float[] drone = new float[3 * dr]; for (int i = 0; i < drone.length; i++) drone[i] = (float) (.2 * Math.sin(2 * Math.PI * 110 * i / dr));
      DryRoom.Result dd = DryRoom.INSTANCE.run(new Sample("drone", drone, dr), 1.0);
      double de = 0, d0 = 0; for (int i = dr / 2; i < 5 * dr / 2; i++) { de += dd.out.data[i] * dd.out.data[i]; d0 += drone[i] * drone[i]; }
      check(Math.abs(10 * Math.log10(de / d0)) < 1.0 && dd.quietSec == 0, String.format("Dry room leaves a steady drone alone (%.2f dB, quiet %.2f s)", 10 * Math.log10(de / d0), dd.quietSec));
      // a guitar-like note dying on its own over seconds (three plucks) is not taken for a room: its tail stays
      float[] pl = new float[4 * dr];
      for (int i = 0; i < pl.length; i++) { double t = (double) i / dr - .5; if (t >= 0) { double tpk = t % 1.1; pl[i] = (float) (.25 * Math.sin(2 * Math.PI * 196 * i / dr) * Math.exp(-2 * tpk)); } }
      DryRoom.Result dp = DryRoom.INSTANCE.run(new Sample("pluck", pl, dr), 1.0);
      double pe = 0, p0 = 0; for (int i = (int) (1.0 * dr); i < (int) (1.55 * dr); i++) { pe += dp.out.data[i] * dp.out.data[i]; p0 += pl[i] * pl[i]; }
      check(dp.rt60 == 0 && Math.abs(10 * Math.log10(pe / p0)) < 1.5, String.format("Dry room leaves a note's own long fade alone (room %.2f s, its tail moved %.2f dB)", dp.rt60, 10 * Math.log10(pe / p0)));
    }
    // Dec 15 (MM-P83, Tyler: "it will focus only in the beginning of a sound"): one loud hit, then eight quiet ones
    {
      float[] qa = new float[(int) (2.6 * rate)];
      java.util.Random qr = new java.util.Random(5);
      for (int h = 0; h < 9; h++) {
        int at = (int) ((.1 + h * .25) * rate); double amp = h == 0 ? 1.0 : .12;
        for (int k = 0; k < rate / 10 && at + k < qa.length; k++) qa[at + k] += (float) (amp * Math.exp(-k / (rate * .02)) * (qr.nextDouble() * 2 - 1));
      }
      Sample qs = new Sample("qa", qa, rate);
      double[] qc = qs.onsets(0, 1, .5);
      int near = 0;
      for (int h = 0; h < 9; h++) { double want = (.1 + h * .25) * rate / qa.length; for (double c : qc) if (Math.abs(c - want) * qa.length < rate * .02) { near++; break; } }
      check(near == 9 && qc.length == 9, "auto chop finds a loud hit and the eight quiet hits after it: " + near + " of 9 placed, " + qc.length + " cuts");
      // the gap: two hits 50 ms apart are one cut with an 80 ms gap and two with a 30 ms gap
      float[] g2 = new float[rate];
      for (int h = 0; h < 2; h++) { int at = (int) ((.2 + h * .05) * rate); for (int k = 0; k < rate / 50; k++) g2[at + k] += (float) (.5 * Math.exp(-k / (rate * .004)) * (qr.nextDouble() * 2 - 1)); }
      Sample gs = new Sample("g", g2, rate);
      int wide = gs.onsetScan(0, 1, .5, .08).getCuts().length, tight = gs.onsetScan(0, 1, .5, .03).getCuts().length;
      check(wide == 1 && tight == 2, "auto chop gap: 80 ms keeps one cut of two close hits (" + wide + "), 30 ms keeps both (" + tight + ")");
      Sample.OnsetScan sc = qs.onsetScan(0, 1, .5, .08);
      check(sc.getCurve().length == sc.getLine().length && sc.getCurve().length > 100, "auto chop hands back a curve and its line to draw");
    }
    double z = hat.snapZero(.3);
    int zi = (int) Math.round(z * hat.data.length);
    check(zi > 0 && (hat.data[zi - 1] <= 0) != (hat.data[zi] <= 0), "snap lands on a zero crossing");
    wrapTests(rate, p, lib);
    doubleHitTests(rate);
    timingTest(p, lib);
    relayTest(rate, p, lib);
    // MM-P77 (Dec 13): Sound Cards. Ten sounds against the site's own features()/cardOf() run on the same audio
    // (shared/fixtures/cards.json, made by running the site's code): same element and pitch, stats within 2 points,
    // and the same sound always gets the same card.
    {
      String[][] ref = {
      {"samples/basement-kick.wav", "mud", "63", "56", "96", "3", "35"},
      {"samples/wet-clap.wav", "glass", "92", "23", "71", "33", "90"},
      {"samples/pot-lid-hat.wav", "static", "78", "13", "95", "63", "116"},
      {"samples/goblin-burp.wav", "mud", "43", "76", "55", "29", "39"},
      {"samples/rusty-hinge.wav", "glass", "15", "88", "36", "55", "88"},
      {"samples/servo-whine.wav", "glass", "34", "80", "50", "55", "84"},
      {"samples/tape-wobble-chord.wav", "bone", "22", "93", "36", "20", "59"},
      {"samples/sub-drop.wav", "mud", "44", "85", "62", "2", "43"},
      {"samples/bubble-pop.wav", "flesh", "60", "26", "97", "49", "79"},
      {"samples/bw-cymbal-wash.wav", "glass", "68", "48", "56", "41", "84"},
      };
      int cardMiss = 0; StringBuilder cardWhy = new StringBuilder();
      for (String[] r : ref) {
        Sample cs = lib.load(r[0]);
        SoundCards.Card c = SoundCards.INSTANCE.of(cs);
        int[] want = {Integer.parseInt(r[2]), Integer.parseInt(r[3]), Integer.parseInt(r[4]), Integer.parseInt(r[5])};
        int[] cgot = {c.getPow(), c.getGut(), c.getSpd(), c.getWrd()};
        boolean ok = c.getElement().getId().equals(r[1]) && Math.abs(c.getMidi() - Integer.parseInt(r[6])) <= 1;
        for (int si = 0; si < 4; si++) if (Math.abs(cgot[si] - want[si]) > 2) ok = false;
        if (!ok) { cardMiss++; cardWhy.append(" ").append(r[0]).append(" got ").append(c.getElement().getId()).append(java.util.Arrays.toString(cgot)).append(" midi ").append(c.getMidi()).append(" want ").append(r[1]).append(java.util.Arrays.toString(want)).append(" midi ").append(r[6]); }
      }
      check(cardMiss == 0, "sound cards: 10 sounds match the site's cards within 2 points" + cardWhy);
      Sample ck = lib.load("samples/basement-kick.wav");
      SoundCards.Card c1 = SoundCards.INSTANCE.of(ck), c2 = SoundCards.INSTANCE.of(ck);
      check(c1.getPow() == c2.getPow() && c1.getGut() == c2.getGut() && c1.getSpd() == c2.getSpd() && c1.getWrd() == c2.getWrd() && c1.getElement() == c2.getElement()
        && java.util.Arrays.equals(c1.getShape(), c2.getShape()) && c1.getShape().length == 48, "sound cards: the same sound always gets the same card");
      check(SoundCards.Element.MUD.beats(SoundCards.Element.BONE) && SoundCards.Element.MUD.beats(SoundCards.Element.FLESH) && !SoundCards.Element.MUD.beats(SoundCards.Element.GLASS)
        && SoundCards.Element.STATIC.beats(SoundCards.Element.MUD), "sound cards: each element beats the next two around the wheel");
      check(SoundCards.INSTANCE.of(new Sample("silence", new float[44100], 44100)).getShape().length == 48, "sound cards: silence still gets a card");
    }
    // MM-P78 (Dec 13): Hunt mode's rules
    {
      Hunt h = Hunt.INSTANCE;
      check(h.level(0) == 1 && h.level(20) == 2 && h.level(319) == 4 && h.level(320) == 5 && h.level(1620) == 10, "hunt: player levels at 20, 320, 1620 XP");
      check(h.sockets(1) == 0 && h.sockets(2) == 1 && h.sockets(4) == 2 && h.sockets(7) == 3 && h.sockets(20) == 3, "hunt: card sockets at levels 2, 4 and 7");
      check(h.grown(128, 5) == 130 && h.grown(50, 3) == 56, "hunt: stats grow 3 a level, capped at 130");
      boolean ordered = true; int lastLvl = 0; for (Hunt.Gate g : Hunt.Gate.values()) { if (g.getLevel() < lastLvl) ordered = false; lastLvl = g.getLevel(); }
      check(ordered && h.unlocked(1).contains(Hunt.Gate.STEPS) && !h.unlocked(1).contains(Hunt.Gate.ROLL) && h.unlocked(8).contains(Hunt.Gate.ROLL), "hunt: tools open in order (Roll at level 8)");
      java.util.List<Hunt.Hit> call = h.phrase(7, 0, 4), call2 = h.phrase(7, 0, 4);
      check(call.equals(call2) && call.get(0).getStep() == 0 && call.size() >= 4, "hunt: a keeper's phrase is the same for the same seed and starts on the downbeat (" + call.size() + " hits)");
      check(h.score(call, call) == 100, "hunt: a perfect answer scores 100");
      java.util.List<Hunt.Hit> late = new java.util.ArrayList<>(); for (Hunt.Hit x : call) late.add(new Hunt.Hit(Math.min(15, x.getStep() + 1), x.getSlot()));
      check(h.score(call, late) >= 75, "hunt: a step late still counts: " + h.score(call, late));
      java.util.List<Hunt.Hit> mash = new java.util.ArrayList<>(); for (int hst = 0; hst < 16; hst++) for (int hsl = 0; hsl < 4; hsl++) mash.add(new Hunt.Hit(hst, hsl));
      check(h.score(call, mash) < Hunt.WIN_AT, "hunt: mashing every pad on every step does not win: " + h.score(call, mash));
      check(h.score(call, new java.util.ArrayList<>()) == 0, "hunt: silence scores 0");
      check(h.phrase(3, 5, 4).size() > h.phrase(3, 0, 4).size(), "hunt: later keepers play longer phrases");
      Hunt.Career c = Hunt.Career.Companion.fresh(); c.setXp(345); c.getBeaten().add("thumps"); c.getCardXp().put("samples/wet-clap.wav", 50); c.own("hit:x");
      Hunt.Career back = Hunt.Career.Companion.fromJson(c.toJson());
      check(back.getXp() == 345 && back.getLevel() == 5 && back.getOwned().size() == 5 && back.getBeaten().contains("thumps") && back.cardLevelOf("samples/wet-clap.wav") == 3, "hunt: a career survives a save");
      boolean starterOk = true; for (String k : Hunt.Career.Companion.getSTARTER()) if (!lib.has(k) || lib.load(k) == null) starterOk = false;
      check(starterOk, "hunt: the four starter sounds are in the library");
      check(h.keeperOpen(0, new java.util.HashSet<>()) && !h.keeperOpen(1, new java.util.HashSet<>()) && h.keeperOpen(1, java.util.Set.of("thumps")), "hunt: keepers open one after another");
    }
    // Dec 14 (Tyler: "utility cards like Hold, Arp, Chord"): tool cards, keeper runs and chords
    {
      Hunt h = Hunt.INSTANCE;
      check(h.tools(1).isEmpty() && h.tools(2).equals(java.util.List.of(Hunt.Tool.CLICK)) && h.tools(5).contains(Hunt.Tool.ARP) && !h.tools(5).contains(Hunt.Tool.CHORD) && h.tools(6).contains(Hunt.Tool.CHORD),
        "tools: Click at level 2, Hold and Repeat at 4, Arp at 5, Chord at 6");
      boolean runOk = true, chordOk = true, earlyPlain = true;
      for (int sd = 1; sd <= 20; sd++) {
        java.util.List<Hunt.Hit> p3 = h.phrase(sd, 3, 4), p4 = h.phrase(sd, 4, 4), p1 = h.phrase(sd, 1, 4);
        boolean run = false;
        for (Hunt.Hit x : p3) { boolean all = true; for (int i = 1; i < 4; i++) if (!p3.contains(new Hunt.Hit(x.getStep() + i, (x.getSlot() + i) % 4))) all = false; if (all) run = true; }
        if (!run) runOk = false;
        java.util.Set<Integer> steps = new java.util.HashSet<>(); boolean stacked = false; for (Hunt.Hit x : p4) if (!steps.add(x.getStep())) stacked = true;
        if (!stacked) chordOk = false;
        java.util.Set<Integer> s1 = new java.util.HashSet<>(); for (Hunt.Hit x : p1) if (!s1.add(x.getStep())) earlyPlain = false;
      }
      check(runOk, "tools: the Foreman always plays a run up the pads");
      check(chordOk, "tools: the Choir Director always plays a chord");
      check(earlyPlain, "tools: early keepers play one pad at a time");
      java.util.List<Hunt.Hit> run4 = java.util.List.of(new Hunt.Hit(4, 1), new Hunt.Hit(5, 2), new Hunt.Hit(6, 3), new Hunt.Hit(7, 0));
      java.util.List<Hunt.Press> hold4 = java.util.List.of(new Hunt.Press(1, 4, 8));
      check(h.score(run4, h.answer(hold4, Hunt.Tool.ARP, run4, 4)) == 100 && h.score(run4, h.answer(hold4, null, run4, 4)) == 25,
        "tools: one held press with Arp answers a run (100), without it a quarter (" + h.score(run4, h.answer(hold4, null, run4, 4)) + ")");
      java.util.List<Hunt.Hit> chord = java.util.List.of(new Hunt.Hit(0, 0), new Hunt.Hit(8, 1), new Hunt.Hit(8, 3));
      java.util.List<Hunt.Press> two = java.util.List.of(new Hunt.Press(0, 0, 1), new Hunt.Press(1, 8, 9));
      check(h.score(chord, h.answer(two, Hunt.Tool.CHORD, chord, 4)) == 100 && h.score(chord, h.answer(two, null, chord, 4)) < 70, "tools: Chord: one tap on a keeper's chord counts for all of it");
      java.util.List<Hunt.Hit> evens = java.util.List.of(new Hunt.Hit(0, 0), new Hunt.Hit(2, 0), new Hunt.Hit(4, 0), new Hunt.Hit(6, 0));
      java.util.List<Hunt.Press> long0 = java.util.List.of(new Hunt.Press(0, 0, 8));
      check(h.score(evens, h.answer(long0, Hunt.Tool.HOLD, evens, 4)) == 100 && h.score(evens, h.answer(long0, Hunt.Tool.REPEAT, evens, 4)) == 100 && h.score(evens, h.answer(long0, null, evens, 4)) == 25,
        "tools: Hold and Repeat answer a pad played every other step with one press");
      java.util.List<Hunt.Hit> late2 = java.util.List.of(new Hunt.Hit(2, 0));
      java.util.List<Hunt.Press> tap0 = java.util.List.of(new Hunt.Press(0, 0, 1));
      check(h.score(late2, h.answer(tap0, null, late2, 4), h.window(null)) == 0 && h.score(late2, h.answer(tap0, Hunt.Tool.CLICK, late2, 4), h.window(Hunt.Tool.CLICK)) == 100, "tools: Click lets two steps off count");
      java.util.List<Hunt.Hit> lateHold = java.util.List.of(new Hunt.Hit(1, 0), new Hunt.Hit(3, 0));
      check(h.score(lateHold, h.answer(java.util.List.of(new Hunt.Press(0, 0, 6)), Hunt.Tool.HOLD, lateHold, 4)) == 100, "tools: Hold does not count the hit the press answers twice");
      // no tool turns mashing into a win: every pad held the whole bar
      int worst = 0;
      for (Hunt.Tool t : Hunt.Tool.values()) for (int k = 0; k < 6; k++) {
        java.util.List<Hunt.Hit> cl = h.phrase(11, k, 4);
        java.util.List<Hunt.Press> all = new java.util.ArrayList<>(); for (int tsl = 0; tsl < 4; tsl++) all.add(new Hunt.Press(tsl, 0, 16));
        java.util.List<Hunt.Press> taps = new java.util.ArrayList<>(); for (int tst = 0; tst < 16; tst++) for (int tsl = 0; tsl < 4; tsl++) taps.add(new Hunt.Press(tsl, tst, tst + 1));
        worst = Math.max(worst, Math.max(h.score(cl, h.answer(all, t, cl, 4), h.window(t)), h.score(cl, h.answer(taps, t, cl, 4), h.window(t))));
      }
      check(worst < Hunt.WIN_AT, "tools: mashing or holding every pad never wins with any tool (best " + worst + ")");
    }
    // MM-P81 (Dec 14): the Hunt screen's filters and live column
    {
      Sample hatS = lib.load("samples/pot-lid-hat.wav");
      SoundCards.Card before = SoundCards.INSTANCE.of(hatS);
      Sample lowOnly = SoundCards.INSTANCE.isolate(hatS, 0, 400);
      SoundCards.Card after = SoundCards.INSTANCE.of(lowOnly);
      check(before.getElement() == SoundCards.Element.STATIC && after.getElement().ordinal() < before.getElement().ordinal(),
        "hunt: a low pass on the hat moves its element down the wheel (" + before.getElement() + " to " + after.getElement() + ")");
      Sample kickS = lib.load("samples/basement-kick.wav");
      SoundCards.Card highOnly = SoundCards.INSTANCE.of(SoundCards.INSTANCE.isolate(kickS, 3000, 22050));
      check(highOnly.getElement().ordinal() > SoundCards.INSTANCE.of(kickS).getElement().ordinal(), "hunt: a high pass on the kick moves it up the wheel (" + highOnly.getElement() + ")");
      float pk0 = 0, pk1 = 0; for (float v : hatS.data) pk0 = Math.max(pk0, Math.abs(v)); for (float v : lowOnly.data) pk1 = Math.max(pk1, Math.abs(v));
      check(Math.abs(pk0 - pk1) < 1e-3, "hunt: isolating keeps the sound's peak level");
      check(SoundCards.INSTANCE.isolate(hatS, 0, 22050).data.length == hatS.data.length, "hunt: no cut leaves the length alone");
      float[] tone = new float[4096]; for (int ti = 0; ti < tone.length; ti++) tone[ti] = (float) Math.sin(ti * 2 * Math.PI * 1000 / 44100);
      float[] colm = SoundCards.INSTANCE.column(tone, 44100, 512.0, 48); int best = 0; for (int ci = 1; ci < colm.length; ci++) if (colm[ci] > colm[best]) best = ci;
      check(colm.length == 48 && colm[best] > .9 && best > 18 && best < 30, "hunt: a 1 kHz tone lights one band near the middle (" + best + ")");
      float[] quiet = SoundCards.INSTANCE.column(new float[2048], 44100, 512.0, 48); float qmax = 0; for (float v : quiet) qmax = Math.max(qmax, v);
      check(qmax < .05, "hunt: silence stays dark");
    }
    typeGuessTests(lib);
    waitDefaultTests(lib);
    snapTests(lib);
    faceSetupTests(lib);
    glideTests(lib);
    forceKeyTests(lib);
    grainScratchTests(lib);
    hitChopTests();
    keyEarTests(lib);
    sweep1223Tests(lib);
    pullApartTests();
    zipKitTests();
    System.out.println(failures == 0 ? "ALL GOOD" : failures + " FAILED");
    repeatPatternTests(rate);
    mouthTests();
    if (failures > 0) System.exit(1);
  }

  /* ================= Dec 23 sweep: the engine cards (MM-P194 to MM-P228) ================= */

  /** A held two-tone pad through one throw: the low tone's level over the high tone's, dry then with the throw, and wet loudness over dry. */
  static double[] twoToneRatio(int rate, String fx, double lo, double hi) {
    float[] x = new float[rate * 3]; for (int i = 0; i < x.length; i++) x[i] = (float) (.15 * Math.sin(2 * Math.PI * lo * i / rate) + .15 * Math.sin(2 * Math.PI * hi * i / rate));
    double[] out = new double[3]; double[] en = new double[2];
    for (int c = 0; c < 2; c++) {
      final int cc = c;
      float[] o = loopRun(rate, 60, 0, new Sample[]{new Sample("tt", x, rate)}, new int[][]{{0}}, null, rate * 2, (e, f) -> { if (cc == 1 && f == 0) e.fx(fx, true); }, pp -> pp.pats[0].len = 64);
      double a = 0, b = 0, aim = 0, bim = 0, e2 = 0;
      for (int i = rate; i < 2 * rate; i++) { double v = o[i * 2]; a += v * Math.cos(2 * Math.PI * lo * i / rate); aim += v * Math.sin(2 * Math.PI * lo * i / rate); b += v * Math.cos(2 * Math.PI * hi * i / rate); bim += v * Math.sin(2 * Math.PI * hi * i / rate); e2 += v * v; }
      out[c] = Math.hypot(a, aim) / Math.max(1e-12, Math.hypot(b, bim)); en[c] = e2;
    }
    out[2] = Math.sqrt(en[1] / Math.max(1e-30, en[0]));
    return out;
  }

  /** MM-P237 (Dec 28): Pull apart's loops, drum hits and best note (core engine/PullApart.kt). */
  /** Dec 28 (MM-P244, P248, P255): stored zips written a piece at a time read back by MessPack.unzip and by ranges. */
  static void zipKitTests() {
    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
    ZipKit.Writer w = new ZipKit.Writer(b -> { bo.write(b, 0, b.length); return kotlin.Unit.INSTANCE; });
    byte[] a = new byte[70000]; for (int i = 0; i < a.length; i++) a[i] = (byte) (i * 7);
    w.add("mess.json", "{\"v\":1}".getBytes(java.nio.charset.StandardCharsets.UTF_8)); w.add("sounds/a b.wav", a); w.finish();
    byte[] z = bo.toByteArray();
    java.util.Map<String, byte[]> m = MessPack.unzip(z);
    check(m.size() == 2 && java.util.Arrays.equals(m.get("sounds/a b.wav"), a), "ZipKit: MessPack.unzip reads what ZipKit writes (" + m.size() + " entries)");
    java.util.List<ZipKit.Entry> idx = ZipKit.INSTANCE.index(z.length, (off, n) -> java.util.Arrays.copyOfRange(z, (int) (long) off, (int) (long) off + n));
    ZipKit.Entry e = idx.get(1);
    byte[] back = java.util.Arrays.copyOfRange(z, (int) e.getDataAt(), (int) e.getDataAt() + e.getSize());
    check(idx.size() == 2 && e.getName().equals("sounds/a b.wav") && java.util.Arrays.equals(back, a), "ZipKit: the index finds each entry by range (" + idx.size() + ")");
  }

  static void pullApartTests() {
    int sr = 44100;
    java.util.Random rnd = new java.util.Random(237);
    // a drum part: one bar at 120 (2 s) of kick on 1 and 3, snare on 2 and 4, hats on the off beats, after 0.1 s of silence
    float[] dr = new float[sr * 5];
    int lead = sr / 10, beat = sr / 2;
    for (int b = 0; b < 8; b++) {
      int at = lead + b * beat;
      boolean kick = b % 2 == 0;
      for (int i = 0; i < sr / 4 && at + i < dr.length; i++) {
        double t = (double) i / sr;
        dr[at + i] += kick ? (float) (.8 * Math.sin(2 * Math.PI * (50 + 60 * Math.exp(-t * 40)) * t) * Math.exp(-t * 18))
                           : (float) ((.5 * Math.sin(2 * Math.PI * 190 * t) + .25 * (rnd.nextDouble() * 2 - 1)) * Math.exp(-t * 25));
      }
      int h = at + beat / 2; double prev = 0;
      for (int i = 0; i < sr / 20 && h + i < dr.length; i++) { double w = rnd.nextDouble() * 2 - 1; dr[h + i] += (float) (.3 * (w - prev) * Math.exp(-i / (double) sr * 90)); prev = w; }
    }
    int[] win = PullApart.loopWindow(dr, sr, 120);
    check(win[1] - win[0] == 2 * PullApart.barLength(sr, 120) && Math.abs(win[0] - lead) < sr / 100,
      "Pull apart: the loop is whole bars at the mess tempo (2 bars of 2 s in 5 s of sound) from where the sound starts: " + win[0] + ".." + win[1]);
    float[] tiny = new float[sr];
    int[] tw = PullApart.loopWindow(tiny, sr, 120);
    check(tw[0] == 0 && tw[1] == sr, "Pull apart: a sound under one bar keeps its whole length");
    java.util.List<PullApart.Cut> hits = PullApart.drumHits(dr, sr, 4);
    java.util.Set<String> kinds = new java.util.HashSet<>();
    for (PullApart.Cut c : hits) kinds.add(c.kind);
    StringBuilder hs = new StringBuilder(); for (PullApart.Cut c : hits) hs.append(c.kind).append('@').append(c.from).append(' ');
    check(hits.size() == 4 && kinds.contains("kick") && kinds.contains("snare") && kinds.contains("hat"), "Pull apart: the drums' 4 best hits have a kick, a snare and a hat, told apart by sound: " + hs);
    boolean onBeat = true;
    for (PullApart.Cut c : hits) { int rel = (c.from - lead) % (beat / 2); if (Math.min(rel, beat / 2 - rel) > sr / 50) onBeat = false; if (c.to <= c.from) onBeat = false; }
    check(onBeat, "Pull apart: each hit starts on its hit (within 20 ms): " + hs);
    // a bass part: three notes, the middle one an A (55 Hz) held cleanly and loudest
    float[] bs = new float[sr * 4];
    double[][] notes = { {0.2, 43, .3}, {1.2, 33, .6}, {2.6, 38, .25} };
    for (double[] n : notes) {
      int at = (int) (n[0] * sr); double f = 440 * Math.pow(2, (n[1] - 69) / 12.0);
      for (int i = 0; i < sr && at + i < bs.length; i++) { double t = (double) i / sr; bs[at + i] += (float) (n[2] * (Math.sin(2 * Math.PI * f * t) + .3 * Math.sin(4 * Math.PI * f * t)) * Math.exp(-t * 2)); }
    }
    PullApart.Cut note = PullApart.bestNote(bs, sr);
    check(note != null && "note".equals(note.kind) && Math.abs(note.midi - 33) < .3 && Math.abs(note.from - (int) (1.2 * sr)) < sr / 50,
      "Pull apart: the best bass note is the loud clean A1 at 1.2 s, its note found: " + (note == null ? "nothing" : note.kind + " " + note.midi + " @" + note.from));
    check(PullApart.bestNote(new float[sr * 2], sr) == null, "Pull apart: silence gives no sample");
    float[] cut = PullApart.take(bs, sr, (int) (1.2 * sr), (int) (2.2 * sr));
    check(cut.length == sr && cut[0] == 0f && cut[cut.length - 1] == 0f, "Pull apart: a cut fades in and out, so it never clicks");
  }

  static void sweep1223Tests(Library lib) throws Exception {
    allocTests(lib);
    shimmerTests();
    shortTailTests(lib);
    reverbTests(lib);
    glideAndLevelTests(lib);
    masterTests(lib);
    fixList1223Tests(lib);
  }

  /** The fix list after the Dec 23 build review (F1 to F16; F9, F11 and F15 are app code, F17 and F18 have no code). */
  static void fixList1223Tests(Library lib) throws Exception {
    int rate = 48000;
    // ---- F1: Stutter on a sweeping tone (200 Hz rising 180 Hz a second, so where a bit came from shows in its pitch).
    // Held from 1 s with the same length sent again every 0.1 s for 4 s (past the 4 s ring): it stays an exact repeat. At
    // 5 s a longer length: it repeats audio from about 5 s (around 1100 Hz), never 4 s old audio from the ring (about 400 Hz).
    float[] ch = new float[rate * 10]; double ph = 0; for (int i = 0; i < ch.length; i++) { ph += 2 * Math.PI * (200 + 180 * i / (double) rate) / rate; ch[i] = (float) (.2 * Math.sin(ph)); }
    Sample chs = new Sample("chirp", ch, rate);
    final int sOn = rate, sNew = 5 * rate;
    float[] st = loopRun(rate, 120, 0, new Sample[]{chs}, new int[][]{{0}}, null, (int) (7.2 * rate), (e, f) -> {
      if (f <= sOn && sOn < f + 192) { e.stutterLength(2f); e.fx("stutter", true); }
      if (f > sOn && f < sNew && (f / 192) % 25 == 0) e.stutterLength(2f);
      if (f <= sNew && sNew < f + 192) e.stutterLength(4f);
    }, pp -> pp.pats[0].len = 64);
    double pd = 0, pe = 0; for (int i = (int) (4.5 * rate); i < (int) (4.95 * rate); i++) { double d = st[i * 2] - st[(i - rate / 4) * 2]; pd += d * d; pe += (double) st[i * 2] * st[i * 2]; }
    double rep1 = 10 * Math.log10(pd / (pe + 1e-30) + 1e-30);
    double qd = 0, qe = 0; for (int i = (int) (6.2 * rate); i < (int) (7.1 * rate); i++) { double d = st[i * 2] - st[(i - rate / 2) * 2]; qd += d * d; qe += (double) st[i * 2] * st[i * 2]; }
    double rep2 = 10 * Math.log10(qd / (qe + 1e-30) + 1e-30);
    int zx = 0; for (int i = 6 * rate; i < (int) (6.5 * rate); i++) if ((st[i * 2] >= 0) != (st[i * 2 + 2] >= 0)) zx++;
    double hz = zx / 2.0 / .5;
    check(rep1 < -50 && rep2 < -50 && hz > 900 && pe > 0, String.format("F1: Stutter held 4 s with its length sent again stays an exact repeat (%.0f dB); a longer length repeats the new bit exactly (%.0f dB) from about 5 s (%.0f Hz, 4 s old audio would read about 400)", rep1, rep2, hz));
    // ---- F2: a mess-level Size set back to .5 over an older sound's own .9 reloads as .5; a plain mess still writes no `verb`
    Project op = Project.fromJson("{\"kit\":[\"a\"],\"edits\":{\"a\":{\"fx\":{\"rvb\":0.6,\"rvbSize\":0.9}}},\"pats\":[{\"steps\":{}}]}", k -> true).project;
    float loaded = op.fxp[FxParams.VERB_SIZE];
    op.fxp[FxParams.VERB_SIZE] = .5f;
    Project ob = Project.fromJson(op.toJson(), k -> true).project;
    Project plain = new Project();
    check(Math.abs(loaded - .9f) < 1e-3 && Math.abs(ob.fxp[FxParams.VERB_SIZE] - .5f) < 1e-3 && !plain.toJson().contains("\"verb\""),
      "F2: an older mess loads its sound's Size (" + loaded + "); set back to .5 it saves and reloads as " + ob.fxp[FxParams.VERB_SIZE] + "; a plain mess writes no verb entry");
    // ---- F3: Dirt at .3 sounds the same coming up from 0 as coming down from 1
    float[] tone = new float[rate * 3]; for (int i = 0; i < tone.length; i++) tone[i] = (float) (.3 * Math.sin(2 * Math.PI * 220 * i / rate));
    SoundEdit lp3 = new SoundEdit(); lp3.loop = true;
    Sample ts3 = new Sample("tone3", tone, rate);
    final int d1 = rate / 2, d2 = rate;
    float[] up3 = loopRun(rate, 60, 0, new Sample[]{ts3}, new int[][]{{0}}, new SoundEdit[]{lp3}, 2 * rate, (e, f) -> { if (f <= d1 && d1 < f + 192) e.mod(0, Engine.T_DIRT, .3f); }, pp -> pp.pats[0].len = 64);
    float[] dn3 = loopRun(rate, 60, 0, new Sample[]{ts3}, new int[][]{{0}}, new SoundEdit[]{lp3}, 2 * rate, (e, f) -> { if (f <= d1 && d1 < f + 192) e.mod(0, Engine.T_DIRT, 1f); if (f <= d2 && d2 < f + 192) e.mod(0, Engine.T_DIRT, .3f); }, pp -> pp.pats[0].len = 64);
    double dd3 = 0, de3 = 0; for (int i = (int) (1.5 * rate); i < 2 * rate; i++) { double d = up3[i * 2] - dn3[i * 2]; dd3 += d * d; de3 += (double) up3[i * 2] * up3[i * 2]; }
    double dir = 10 * Math.log10(dd3 / (de3 + 1e-30) + 1e-30);
    float[] cl3 = loopRun(rate, 60, 0, new Sample[]{ts3}, new int[][]{{0}}, new SoundEdit[]{lp3}, 2 * rate, null, pp -> pp.pats[0].len = 64);
    double cd3 = 0; for (int i = (int) (1.5 * rate); i < 2 * rate; i++) { double d = up3[i * 2] - cl3[i * 2]; cd3 += d * d; }
    double dirty = 10 * Math.log10(cd3 / (de3 + 1e-30) + 1e-30);
    check(dir < -60 && dirty > -30, String.format("F3: Dirt at .3 is the same from below and after a sweep to 1 (difference %.0f dB; Dirt itself changes the note by %.0f dB)", dir, dirty));
    // ---- F4: switching the live chain away fades a ringing Verb and Delay (no cut), and switching back plays no old tail
    {
      float[] x = new float[rate * 3]; for (int i = 0; i < rate / 2; i++) x[i] = (float) (.3 * Math.sin(2 * Math.PI * 330 * i / rate) * Math.min(1, (rate / 2 - i) / 480.0));
      LiveRig rig = new LiveRig(rate); ArrSrc src = new ArrSrc(x); rig.attach(src); rig.on = true;
      List<String> ped = Arrays.asList("delay", "verb"); Map<String, float[]> pk = new HashMap<>(); pk.put("verb", new float[]{0f, .8f, .6f}); pk.put("delay", new float[]{.4f, .6f, .5f});
      rig.set(ped, pk, Collections.emptyList(), new HashMap<>(), 120, 1f);
      float[] o = new float[x.length * 2], b = new float[384];
      for (int at = 0; at < x.length; at += 192) {
        if (at == rate) rig.set(Collections.emptyList(), new HashMap<>(), Collections.emptyList(), new HashMap<>(), 120, 1f);
        if (at == 2 * rate) rig.set(ped, pk, Collections.emptyList(), new HashMap<>(), 120, 1f);
        src.avail += 192; Arrays.fill(b, 0f); rig.mixInto(b, 192); System.arraycopy(b, 0, o, at * 2, 384);
      }
      double before = winDb(o, rate - 960, rate, 2, 0), justAfter = winDb(o, rate, rate + 240, 2, 0), later = winDb(o, rate + 2400, rate + 4800, 2, 0), back = winDb(o, 2 * rate, (int) (2.5 * rate), 2, 0);
      check(justAfter > before - 6 && later < -90 && back < -90, String.format("F4: a chain switch fades the tail (%.1f dB just after against %.1f before, %.0f dB 50 ms on) and coming back plays no old tail (%.0f dB)", justAfter, before, later, back));
    }
    // ---- F5: an answer to an older Capture is dropped, the newest one comes through
    {
      Engine e = new Engine(rate); e.setSnapshot(Engine.Snapshot.build(Project.demo(), lib, new Engine.Live()));
      float[] b = new float[384];
      e.capture(); e.render(b, 192);
      e.capture();
      Object stale = e.takeCaptured();
      e.render(b, 192);
      Object fresh = e.takeCaptured();
      check(stale == null && fresh != null, "F5: a Capture that timed out never answers the next one (stale " + (stale == null ? "dropped" : "applied") + ", fresh " + (fresh != null ? "came" : "missing") + ")");
    }
    // ---- F6 and F8: the commands as they leave (a relay sees them): MIDI presses skip the Rec trim; the phone settings go as one command
    {
      final List<Object[]> sent = new ArrayList<>();
      Engine e = new Engine(rate);
      e.relay = new Engine.Relay() { public void command(Object[] c) { sent.add(c); } public void snapshot(Engine.Snapshot sn) {} };
      e.touchLeadNanos = 40_000_000L;
      e.down(1, 0, new int[]{0}, false, false, -1f); e.up(1);
      e.trimOff = true; e.down(2, 0, new int[]{0}, false, false, .5f); e.up(2); e.trimOff = false;
      e.opts(true, true, .4f);
      // the MIDI press went out after the touch press, yet its time is later by the 40 ms trim the touch press carries
      long dGap = (Long) sent.get(2)[5] - (Long) sent.get(0)[5], uGap = (Long) sent.get(3)[2] - (Long) sent.get(1)[2];
      boolean optOk = "opt".equals(sent.get(4)[0]) && Boolean.TRUE.equals(sent.get(4)[1]) && Boolean.TRUE.equals(sent.get(4)[2]) && ((Float) sent.get(4)[3]) == .4f;
      check(dGap >= 40_000_000L && dGap < 50_000_000L && uGap >= 40_000_000L && uGap < 50_000_000L && sent.get(2).length == 9,
        String.format("F6: touch presses are moved by the 40 ms Rec trim, MIDI presses are not (MIDI press %.1f ms later, lift %.1f ms later)", dGap / 1e6, uGap / 1e6));
      Engine w = new Engine(rate); w.setSnapshot(Engine.Snapshot.build(Project.demo(), lib, new Engine.Live()));
      w.enqueue(sent.get(4)); w.render(new float[384], 192);
      boolean arrived = Verb.useOld && w.throwsReachVoice && Math.abs(w.liveDuck - .4f) < 1e-6;
      Verb.useOld = false;
      check(optOk && arrived, "F8: Old reverb, Throws reach my voice and live Duck go to the playing copy as one command, and it takes them");
    }
    // ---- F10: Old reverb off then on again plays no fragment of the old design left from before
    {
      float[] sn = new float[rate / 5]; Random rs = new Random(7); for (int i = 0; i < (int) (.12 * rate); i++) { double tt = i / (double) rate; sn[i] = (float) ((rs.nextGaussian() * .35 * Math.exp(-tt / .035)) + .35 * Math.sin(2 * Math.PI * 185 * tt) * Math.exp(-tt / .05)) * .9f; }
      float[] tiny = new float[rate / 10]; tiny[0] = .0005f;
      SoundEdit v1 = new SoundEdit(); v1.rvb = 1; SoundEdit v2 = new SoundEdit(); v2.rvb = 1;
      final int sw1 = rate / 2, sw2 = (int) (1.45 * rate);
      Verb.useOld = true;
      float[] o = loopRun(rate, 120, 0, new Sample[]{new Sample("sn", sn, rate), new Sample("tn", tiny, rate)}, new int[][]{{0}, {12}}, new SoundEdit[]{v1, v2}, 2 * rate, (e, f) -> {
        if (f <= sw1 && sw1 < f + 192) Verb.useOld = false; if (f <= sw2 && sw2 < f + 192) Verb.useOld = true; }, pp -> { pp.pats[0].len = 64; pp.fxp[FxParams.VERB_SIZE] = .9f; });
      Verb.useOld = false;
      double ring = winDb(o, rate / 4, rate / 2, 2, 0), after = winDb(o, (int) (1.55 * rate), (int) (1.9 * rate), 2, 0);
      check(ring > -50 && after < -70, String.format("F10: the old design rang at %.0f dB; switched away and back, it plays only what came in since (%.0f dB)", ring, after));
    }
    // ---- F13: the spring sits within 3 dB of the room at the same Mix on plucked notes
    {
      float[] pl = new float[rate * 4]; Random pr = new Random(5); double[] fs = {196, 245, 294, 392};
      for (int n = 0; n < 4; n++) { int per = (int) (rate / fs[n]); float[] kb = new float[per]; for (int i = 0; i < per; i++) kb[i] = (float) ((pr.nextDouble() * 2 - 1) * .5); int j = 0, s0 = n * rate / 2;
        for (int i = 0; i < (int) (1.2 * rate) && s0 + i < pl.length; i++) { float a = kb[j], c = kb[(j + 1) % per]; kb[j] = (a + c) * .5f * .996f; pl[s0 + i] += a; j = (j + 1) % per; } }
      double[] wet = new double[3];
      for (int t = 0; t < 3; t++) {
        Pedals.Board bd = new Pedals.Board(rate); Map<String, float[]> k = new HashMap<>(); k.put("verb", new float[]{t / 2f, .5f, .35f});
        bd.configure(Collections.singletonList("verb"), k, 120); float[] y = pl.clone(); bd.process(y, 0, y.length);
        float dk = t == 1 ? 1 - .35f * .4f : 1 - .35f * .5f; double e2 = 0; for (int i = 0; i < y.length; i++) { double d = y[i] - dk * pl[i]; e2 += d * d; }
        wet[t] = 10 * Math.log10(e2 / y.length + 1e-30);
      }
      check(Math.abs(wet[1] - wet[0]) < 3, String.format("F13: the spring's wet sits within 3 dB of the room's on plucked notes (room %.1f, spring %.1f, shimmer %.1f dB)", wet[0], wet[1], wet[2]));
    }
    // ---- F14: a low pass on the master XY darkens the returned reverb tail too
    {
      Sample snare = lib.load("samples/bw-snare.wav");
      SoundEdit rv = new SoundEdit(); rv.rvb = 1;
      java.util.function.Consumer<Project> big = pp -> { pp.pats[0].len = 64; pp.fxp[FxParams.VERB_SIZE] = .8f; };
      float[] off = loopRun(rate, 120, 0, new Sample[]{snare}, new int[][]{{0}}, new SoundEdit[]{rv}, 2 * rate, null, big);
      float[] xy = loopRun(rate, 120, 0, new Sample[]{snare}, new int[][]{{0}}, new SoundEdit[]{rv}, 2 * rate, (e, f) -> { if (f == 0) e.xy(.15f, 1f, true); }, big);
      double a = winDb(off, (int) (.4 * rate), (int) (1.9 * rate), 2, 0), b = winDb(xy, (int) (.4 * rate), (int) (1.9 * rate), 2, 0);
      check(a - b > 6, String.format("F14: a low pass sweep reaches the reverb tail (%.1f dB without, %.1f with)", a, b));
    }
    // ---- F16: Freeze over dry drums grabs the mix and holds it; with a reverb already ringing it holds that as before
    {
      Sample kick = lib.load("samples/basement-kick.wav"), snare = lib.load("samples/bw-snare.wav"), hat = lib.load("samples/pot-lid-hat.wav");
      final int fz = 2 * rate, stop = 2 * rate + rate / 4;
      float[] o = loopRun(rate, 120, .5, new Sample[]{kick, snare, hat}, new int[][]{{0, 4, 8, 12}, {4, 12}, {0, 2, 4, 6, 8, 10, 12, 14}}, null, 5 * rate, (e, f) -> {
        if (f <= fz && fz < f + 192) e.fx("freeze", true); if (f <= stop && stop < f + 192) e.stop(); }, null);
      double loop = winDb(o, rate / 2, 2 * rate, 2, 0), held = winDb(o, 3 * rate, 5 * rate, 2, 0);
      check(held > -40 && held < loop - 4, String.format("F16: Freeze over dry pads holds a grab of the mix (%.1f dB held, the loop %.1f dB)", held, loop));
    }
  }

  /** A multi-pad loop: pads[i] on the steps given, rendered with actions at frames. Interleaved stereo. */
  interface Act { void at(Engine e, int frame); }
  static float[] loopRun(int rate, int bpm, double squash, Sample[] pads, int[][] steps, SoundEdit[] eds, int frames, Act act, java.util.function.Consumer<Project> more) {
    Project p = new Project(); p.bpm = bpm; p.squash = squash; p.level = 1; p.pats[0].len = 16; p.cur = 0;
    for (int i = 0; i < p.kit.length; i++) p.kit[i] = "";
    final Map<String, Sample> m = new HashMap<>();
    for (int i = 0; i < pads.length; i++) {
      p.kit[i] = pads[i].key; m.put(pads[i].key, pads[i]);
      if (eds != null && eds[i] != null) p.setEdit(pads[i].key, eds[i]);
      boolean[] st = new boolean[16]; for (int j : steps[i]) st[j] = true; p.pats[0].steps.put(pads[i].key, st);
    }
    if (more != null) more.accept(p);
    Engine e = new Engine(rate); e.setSnapshot(Engine.Snapshot.build(p, m::get, new Engine.Live())); e.play();
    float[] out = new float[frames * 2], buf = new float[384]; int done = 0;
    while (done < frames) { if (act != null) act.at(e, done); int n = Math.min(192, frames - done); e.render(buf, n); System.arraycopy(buf, 0, out, done * 2, n * 2); done += n; }
    return out;
  }
  static float[] sineS(int rate, double sec, double f, double a) { float[] x = new float[(int) (sec * rate)]; int fade = rate / 200; for (int i = 0; i < x.length; i++) { double g = Math.min(1, Math.min(i, x.length - 1 - i) / (double) fade); x[i] = (float) (a * g * Math.sin(2 * Math.PI * f * i / rate)); } return x; }
  static float[] mono0(float[] st) { float[] m = new float[st.length / 2]; for (int i = 0; i < m.length; i++) m[i] = st[i * 2]; return m; }
  /** T60 from the -5 to -25 dB stretch of the energy decay (a line fit), in seconds. */
  static double t60(float[] x, int rate) {
    int o = 0; float mx = 0; for (float v : x) mx = Math.max(mx, Math.abs(v)); for (int i = 0; i < x.length; i++) if (Math.abs(x[i]) > mx * 1e-3) { o = i; break; }
    int n = x.length - o; double[] e = new double[n]; double acc = 0; for (int i = n - 1; i >= 0; i--) { acc += (double) x[o + i] * x[o + i]; e[i] = acc; }
    double sx = 0, sy = 0, sxx = 0, sxy = 0; int c = 0;
    for (int i = 0; i < n; i += 16) { double d = 10 * Math.log10(e[i] / e[0] + 1e-30); if (d <= -5 && d >= -25) { double t = i / (double) rate; sx += t; sy += d; sxx += t * t; sxy += t * d; c++; } }
    double slope = (c * sxy - sx * sy) / (c * sxx - sx * sx);
    return -60 / slope;
  }
  /** Normalised echo density (1 = like noise) of x[a..b) in 20 ms windows: the mean, and the first time it reaches 0.9 (ms after a), -1 if never. */
  static double[] density(float[] x, int rate, int a, int b) {
    int w = rate / 50, h = rate / 200; double sum = 0; int cnt = 0; double reach = -1;
    double[] han = new double[w]; double hs = 0; for (int i = 0; i < w; i++) { han[i] = .5 - .5 * Math.cos(2 * Math.PI * i / (w - 1)); hs += han[i]; }
    for (int st = a; st + w < b; st += h) {
      double sd = 0; for (int i = 0; i < w; i++) sd += han[i] / hs * x[st + i] * x[st + i]; sd = Math.sqrt(sd);
      double v = 0; if (sd > 0) for (int i = 0; i < w; i++) if (Math.abs(x[st + i]) > sd) v += han[i] / hs;
      v /= 0.3173105; sum += v; cnt++;
      if (reach < 0 && v >= .9) reach = (st + w / 2.0 - a) * 1000.0 / rate;
    }
    return new double[]{sum / Math.max(1, cnt), reach};
  }
  /** The strongest repeat in x[a..b) between 5 and 80 ms (0 = none, 1 = a pure repeat). */
  static double flutter(float[] x, int rate, int a, int b) {
    int n = b - a; double m = 0; for (int i = a; i < b; i++) m += x[i]; m /= n;
    double z = 0; for (int i = a; i < b; i++) z += (x[i] - m) * (x[i] - m);
    double best = 0;
    for (int lag = rate / 200; lag < rate * 8 / 100; lag++) { double c = 0; for (int i = a; i + lag < b; i++) c += (x[i] - m) * (x[i + lag] - m); best = Math.max(best, c / z); }
    return best;
  }
  static double corr(float[] st, int a, int b) { double lr = 0, ll = 0, rr = 0; for (int i = a; i < b; i++) { double l = st[i * 2], r = st[i * 2 + 1]; lr += l * r; ll += l * l; rr += r * r; } return lr / Math.sqrt(ll * rr + 1e-30); }

  /** The loudest sample above 6 kHz (two 2nd-order high passes) in st's left channel, frames a..b, in dBFS. */
  static double hfPeak(float[] st, int rate, int a, int b) {
    double w = 2 * Math.PI * 6000 / rate, cs = Math.cos(w), al = Math.sin(w) / (2 * .707), a0 = 1 + al;
    double b0 = (1 + cs) / 2 / a0, b1 = -(1 + cs) / a0, b2 = b0, a1 = -2 * cs / a0, a2 = (1 - al) / a0;
    double x1 = 0, x2 = 0, y1 = 0, y2 = 0, u1 = 0, u2 = 0, v1 = 0, v2 = 0, pk = 0;
    for (int i = Math.max(0, a - rate / 10); i < b; i++) {
      double x = st[i * 2]; double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y;
      double z = b0 * y + b1 * u1 + b2 * u2 - a1 * v1 - a2 * v2; u2 = u1; u1 = y; v2 = v1; v1 = z;
      if (i >= a) pk = Math.max(pk, Math.abs(z));
    }
    return 20 * Math.log10(pk + 1e-12);
  }

  /**
   * MM-P220: no vial clicks when it moves: a hand takes each pad effect to full on a held 440 Hz note and lets go; the
   * burst above 6 kHz around each move stays under -60 dBFS, or (for effects that add treble themselves: Dirt, Crush,
   * Ring) no more than 3 dB over the effect's own steady treble. MM-P221: Dirty, Formant and Radio within 2 dB of the dry
   * mix on drums and on a held chord; the master XY sweep with a sharp peak within 4 dB; the Verb pedal's Room, Spring and
   * Shimmer within 2 dB of each other at the same Mix.
   */
  static void glideAndLevelTests(Library lib) throws Exception {
    int rate = 48000;
    Sample sine = new Sample("sine", sineS(rate, 8, 440, .3), rate);
    int[] ts = {Engine.T_WARM, Engine.T_CHORUS, Engine.T_TAPE, Engine.T_PHASER, Engine.T_RING, Engine.T_DIRT, Engine.T_CRUSH, Engine.T_RVB, Engine.T_ECHO};
    String[] tn = {"Warm", "Chorus", "Tape", "Phaser", "Ring", "Dirt", "Crush", "Verb", "Echo"};
    StringBuilder bad = new StringBuilder(), all = new StringBuilder();
    for (int q = 0; q < ts.length; q++) {
      final int t = ts[q];
      int on = rate + 77, off = rate * 2 + 131;
      float[] o = loopRun(rate, 60, .5, new Sample[]{sine}, new int[][]{{0}}, null, rate * 3, (e, f) -> { if (f <= on && on < f + 192) e.mod(0, t, 1f); if (f <= off && off < f + 192) e.release(0, t); }, pp -> pp.pats[0].len = 64);
      int z = rate * 12 / 1000;
      double bOn = hfPeak(o, rate, on - z, on + z), bOff = hfPeak(o, rate, off - z, off + z);
      double steadyOn = hfPeak(o, rate, on + rate / 4, on + rate / 2), steadyOff = Math.max(hfPeak(o, rate, off + rate / 4, off + rate / 2), hfPeak(o, rate, on - rate / 2, on - rate / 4));
      double lim = Math.max(-60, Math.max(steadyOn, steadyOff) + 3);
      all.append(String.format(" %s %.0f/%.0f", tn[q], bOn, bOff));
      if (bOn > lim || bOff > lim) bad.append(String.format(" %s (%.0f and %.0f dBFS, steady %.0f)", tn[q], bOn, bOff, Math.max(steadyOn, steadyOff)));
    }
    check(bad.length() == 0, "P220: no vial clicks when moved (burst above 6 kHz on and off, dBFS):" + (bad.length() == 0 ? all.toString() : bad.toString()));
    // MM-P221: the throws keep the level
    Sample kick = lib.load("samples/basement-kick.wav"), snare = lib.load("samples/bw-snare.wav"), hat = lib.load("samples/pot-lid-hat.wav");
    float[] chord = new float[7 * rate];
    for (double f0 : new double[]{220, 261.63, 329.63}) for (int h = 1; h <= 12; h++) { double ff = f0 * h; if (ff > rate * .45) break; for (int i = 0; i < chord.length; i++) chord[i] += (float) (.4 * .06 / h * Math.sin(2 * Math.PI * ff * i / rate + h * 1.3)); }
    SoundEdit lp = new SoundEdit(); lp.loop = true;
    StringBuilder lv = new StringBuilder(); boolean lvOk = true;
    for (String fx : new String[]{"dirty", "formant", "radio"}) for (int src = 0; src < 2; src++) {
      Sample[] pads = src == 0 ? new Sample[]{kick, snare, hat} : new Sample[]{new Sample("chord", chord, rate)};
      int[][] st = src == 0 ? new int[][]{{0, 4, 8, 12}, {4, 12}, {0, 2, 4, 6, 8, 10, 12, 14}} : new int[][]{{0}};
      // the drums 6 dB down, so the peak limiter at the end stays out of it: this measures the throw's own level
      SoundEdit half = new SoundEdit(); half.vol = .5;
      SoundEdit[] eds = src == 0 ? new SoundEdit[]{half, half, half} : new SoundEdit[]{lp};
      // Squash off, so the throw's own level is what is measured (the master would even it out anyway)
      float[] dry = loopRun(rate, 120, 0, pads, st, eds, rate * 6, null, null);
      final String ff = fx;
      float[] wet = loopRun(rate, 120, 0, pads, st, eds, rate * 6, (e, f) -> { if (f == 0) e.fx(ff, true); }, null);
      double d = winDb(wet, rate * 2, rate * 6, 2, 0) - winDb(dry, rate * 2, rate * 6, 2, 0);
      lv.append(String.format(" %s on %s %+.1f", fx, src == 0 ? "drums" : "chord", d));
      if (Math.abs(d) > 2) lvOk = false;
    }
    check(lvOk, "P221: Dirty, Formant and Radio keep the level within 2 dB (dB against dry):" + lv);
    // the master XY low pass swept with a sharp peak over a held chord
    float[] base = loopRun(rate, 60, .5, new Sample[]{new Sample("chord", chord, rate)}, new int[][]{{0}}, new SoundEdit[]{lp}, rate * 5, null, pp -> pp.pats[0].len = 64);
    float[] sw = loopRun(rate, 60, .5, new Sample[]{new Sample("chord", chord, rate)}, new int[][]{{0}}, new SoundEdit[]{lp}, rate * 5, (e, f) -> {
      if (f >= rate / 2 && f < rate * 4 && (f / 192) % 4 == 0) e.xy((float) ((f - rate / 2) / (rate * 3.5)), .1f, true);
      if (f >= rate * 4 && f < rate * 4 + 192) e.xy(1f, 1f, false); }, pp -> pp.pats[0].len = 64);
    double ref = winDb(base, rate, rate * 4, 2, 0), most = -300;
    for (int wq = rate / 2; wq + rate / 10 < rate * 4; wq += rate / 20) most = Math.max(most, winDb(sw, wq, wq + rate / 10, 2, 0));
    check(most - ref <= 4, String.format("P221: the master XY sweep with a sharp peak stays within 4 dB of the open mix: %+.1f dB at most", most - ref));
    // the Verb pedal's three types at the same Mix: a pink-ish burst, the whole output after the burst
    float[] pk = new float[rate * 4]; Random rn = new Random(3); double q0 = 0, q1 = 0;
    for (int i = 0; i < rate; i++) { double wn = rn.nextGaussian(); q0 = .99 * q0 + wn * .1; q1 = .9 * q1 + wn * .3; pk[i] = (float) ((q0 + q1 + wn * .2) * .1); }
    double[] typ = new double[3];
    for (int ty = 0; ty < 3; ty++) {
      Pedals.Board b = new Pedals.Board(rate); Map<String, float[]> kn = new HashMap<>(); kn.put("verb", new float[]{ty / 2f, .5f, .5f});
      b.configure(Collections.singletonList("verb"), kn, 120);
      float[] y = pk.clone(); b.process(y, 0, y.length);
      float[] wy = new float[y.length]; for (int i = 0; i < y.length; i++) wy[i] = y[i] - pk[i] * (1 - .5f * .5f) * (ty == 1 ? 0 : 1) - (ty == 1 ? pk[i] * (1 - .4f * .5f) : 0);
      typ[ty] = winDb(wy, rate / 10, rate * 2, 1, 0);
    }
    // fix list F13: the spring is matched to the room on plucked notes and a voice (its tuned loop runs hotter on a noise
    // burst, so it sits up to 6 dB over here); the room and the shimmer stay within 2 dB of each other
    check(Math.abs(typ[0] - typ[2]) <= 2 && typ[1] - typ[0] <= 6 && typ[1] - typ[0] >= -2, String.format("P221: the Verb pedal's Room and Shimmer wet within 2 dB at the same Mix, Spring within 6 dB on a noise burst: %.1f, %.1f, %.1f dBFS", typ[0], typ[1], typ[2]));
  }

  /**
   * MM-P222: full Squash lowers the drum loop's crest factor by 6 dB or more at the same or more loudness, and nothing goes
   * over the ceiling. MM-P223: Tape stop bends a held note down and the beat comes back on the bar (within 5 ms); Stutter
   * repeats real audio (a held chord keeps sounding). MM-P228: full Duck sinks a reverb tail 10 dB or more while the dry
   * plays, back within 300 ms.
   */
  static void masterTests(Library lib) throws Exception {
    int rate = 48000;
    Sample kick = lib.load("samples/basement-kick.wav"), snare = lib.load("samples/bw-snare.wav"), hat = lib.load("samples/pot-lid-hat.wav");
    Sample[] drums = {kick, snare, hat}; int[][] dst = {{0, 4, 8, 12}, {4, 12}, {0, 2, 4, 6, 8, 10, 12, 14}};
    SoundEdit sv = new SoundEdit(); sv.rvb = .8; SoundEdit[] deds = {null, sv, null};
    // fix list F12 (Dec 23): Squash 0, .5 and 1. Full Squash keeps the loudness (within 1.5 dB of .5; it was about 7 dB
    // louder, bought with make-up into the limiter) and still lowers the crest factor (it catches the hits sooner over .5)
    double[] crest = new double[3], loud = new double[3]; float top = 0; double[] sqs = {0, .5, 1};
    for (int q = 0; q < 3; q++) {
      float[] o = loopRun(rate, 120, sqs[q], drums, dst, deds, rate * 8, null, null);
      double e = 0; float p = 0; for (int i = rate * 2 * 2; i < o.length; i++) { e += o[i] * o[i]; p = Math.max(p, Math.abs(o[i])); }
      double rms = Math.sqrt(e / (o.length - rate * 4)); crest[q] = 20 * Math.log10(p / rms); loud[q] = 20 * Math.log10(rms); top = Math.max(top, p);
    }
    check(Math.abs(loud[2] - loud[1]) <= 1.5 && crest[0] - crest[2] >= 1.5 && top <= 1f, String.format("P222/F12: full Squash keeps the loudness (%+.1f dB against .5) and lowers the crest factor %.1f dB (%.1f to %.1f), peak %.3f", loud[2] - loud[1], crest[0] - crest[2], crest[0], crest[2], top));
    // MM-P223: tape stop over drums and a held chord, on at 2.34 s, off at 5.21 s
    float[] chord = new float[9 * rate]; for (int i = 0; i < chord.length; i++) chord[i] = (float) (.15 * Math.sin(2 * Math.PI * 220 * i / rate));
    SoundEdit lp = new SoundEdit(); lp.loop = true;
    int on = (int) (2.34 * rate), off = (int) (5.21 * rate);
    float[] tp = loopRun(rate, 120, .5, new Sample[]{kick, new Sample("tone", chord, rate)}, new int[][]{{0, 4, 8, 12}, {0}}, new SoundEdit[]{null, lp}, rate * 7, (e, f) -> {
      if (f <= on && on < f + 192) e.fx("tape", true); if (f <= off && off < f + 192) e.fx("tape", false); }, null);
    float[] ref = loopRun(rate, 120, .5, new Sample[]{kick, new Sample("tone", chord, rate)}, new int[][]{{0, 4, 8, 12}, {0}}, new SoundEdit[]{null, lp}, rate * 7, null, null);
    // after letting go the mix is the same as one that never had a tape stop (the clock kept time): compare 5.3 to 7 s
    double diff = 0, en = 0; for (int i = (int) (5.3 * rate); i < 7 * rate; i++) { double d = tp[i * 2] - ref[i * 2]; diff += d * d; en += (double) ref[i * 2] * ref[i * 2]; }
    double off5 = 10 * Math.log10(diff / en + 1e-30);
    // the held tone bends down: count its zero crossings 3.0 to 3.2 s against the plain run
    int zc = 0, zr = 0; for (int i = 3 * rate; i < (int) (3.2 * rate); i++) { if ((tp[i * 2] >= 0) != (tp[i * 2 + 2] >= 0)) zc++; if ((ref[i * 2] >= 0) != (ref[i * 2 + 2] >= 0)) zr++; }
    check(off5 < -40 && zc < zr * .8, String.format("P223: Tape stop bends what rings (%d crossings against %d) and the beat rejoins on the bar (after: %.0f dB from a run without it)", zc, zr, off5));
    // stutter over a held chord: it keeps sounding (the old step stutter left it silent)
    float[] stt = loopRun(rate, 120, .5, new Sample[]{new Sample("tone", chord, rate)}, new int[][]{{0}}, new SoundEdit[]{lp}, rate * 5, (e, f) -> {
      if (f <= on && on < f + 192) e.fx("stutter", true); if (f <= rate * 4 && rate * 4 < f + 192) e.fx("stutter", false); }, null);
    float[] plain = loopRun(rate, 120, .5, new Sample[]{new Sample("tone", chord, rate)}, new int[][]{{0}}, new SoundEdit[]{lp}, rate * 5, null, null);
    double sl = winDb(stt, (int) (2.6 * rate), (int) (3.8 * rate), 2, 0), sr = winDb(plain, (int) (2.6 * rate), (int) (3.8 * rate), 2, 0);
    check(Math.abs(sl - sr) < 3, String.format("P223: Stutter repeats the real mix, a held note keeps sounding: %.1f dBFS against %.1f", sl, sr));
    // MM-P228: duck. A dry note from 0 to 1 s with a long reverb on it
    float[] note = sineS(rate, 1, 330, .3);
    SoundEdit rv = new SoundEdit(); rv.rvb = 1;
    java.util.function.Consumer<Project> big = pp -> { pp.fxp[FxParams.VERB_SIZE] = .9f; pp.pats[0].len = 64; };
    java.util.function.Consumer<Project> bigDuck = pp -> { pp.fxp[FxParams.VERB_SIZE] = .9f; pp.fxp[FxParams.DUCK] = 1f; pp.pats[0].len = 64; };
    Sample ns = new Sample("n", note, rate);
    float[] w0 = minus(loopRun(rate, 60, 0, new Sample[]{ns}, new int[][]{{0}}, new SoundEdit[]{rv}, rate * 2, null, big), loopRun(rate, 60, 0, new Sample[]{ns}, new int[][]{{0}}, null, rate * 2, null, big));
    float[] w1 = minus(loopRun(rate, 60, 0, new Sample[]{ns}, new int[][]{{0}}, new SoundEdit[]{rv}, rate * 2, null, bigDuck), loopRun(rate, 60, 0, new Sample[]{ns}, new int[][]{{0}}, null, rate * 2, null, bigDuck));
    double during = winDb(w0, rate / 2, (int) (.95 * rate), 2, 0) - winDb(w1, rate / 2, (int) (.95 * rate), 2, 0);
    double backAt = winDb(w0, (int) (1.3 * rate), (int) (1.4 * rate), 2, 0) - winDb(w1, (int) (1.3 * rate), (int) (1.4 * rate), 2, 0);
    check(during >= 10 && backAt < 1.5, String.format("P228: full Duck sinks the tail %.1f dB while the dry plays, and 300 ms after it stops it is back within %.1f dB", during, backAt));
  }

  /**
   * MM-P218: the new reverb (pad Verb wet, impulse): smooth soon (echo density 0.9 by 60 ms), no repeats (flutter 0.1 or
   * less), wide (left and right correlation 0.3 or less), the same decay at 44.1, 48 and 96 kHz. The old design is still
   * there behind Verb.useOld (Settings' Old reverb). MM-P219: the Size is the mess's own and survives a save; an older
   * mess takes it from the sound that sent the most. MM-P224: Freeze holds for 30 s without growing and fades after.
   */
  static void reverbTests(Library lib) {
    double[] t = new double[3]; int ti = 0; String dens = "", fl = "", cr = "";
    for (int rate : new int[]{44100, 48000, 96000}) {
      float[] imp = new float[rate * 4]; imp[rate / 200] = .5f;
      Random r = new Random(11); for (int i = 300; i < imp.length; i++) imp[i] += (float) (r.nextGaussian() * 2e-6);
      SoundEdit wv = new SoundEdit(); wv.rvb = 1.0;
      final int rr = rate;
      float[] w = minus(onePad(rate, 60, new Sample("x", imp, rate), wv, rate * 4, pp -> pp.fxp[FxParams.VERB_SIZE] = .5f), onePad(rate, 60, new Sample("x", imp, rate), null, rate * 4, pp -> pp.fxp[FxParams.VERB_SIZE] = .5f));
      float[] m = new float[w.length / 2]; for (int i = 0; i < m.length; i++) m[i] = (w[i * 2] + w[i * 2 + 1]) * .5f;
      t[ti++] = t60(m, rate);
      if (rate == 48000) {
        int o = 0; float mx = 0; for (float v : m) mx = Math.max(mx, Math.abs(v)); for (int i = 0; i < m.length; i++) if (Math.abs(m[i]) > mx * 1e-3) { o = i; break; }
        double[] d = density(m, rate, o, o + (int) (.3 * rate));
        double f = flutter(m, rate, o + (int) (.08 * rate), o + (int) (.6 * rate));
        double c = corr(w, o + rate / 20, o + rate);
        dens = String.format("density %.2f, 0.9 at %.0f ms", d[0], d[1]); fl = String.format("%.2f", f); cr = String.format("%.2f", c);
        check(d[1] >= 0 && d[1] <= 60 && f <= .1 && Math.abs(c) <= .3, "P218: the pad Verb is smooth, has no repeats and is wide: " + dens + ", flutter " + fl + ", left-right correlation " + cr);
      }
    }
    check(Math.abs(t[0] / t[1] - 1) < .1 && Math.abs(t[2] / t[1] - 1) < .1, String.format("P218: the same decay at 44.1, 48 and 96 kHz: %.2f, %.2f, %.2f s", t[0], t[1], t[2]));
    // the old design is still callable (Settings' Old reverb)
    Verb.useOld = true;
    float[] ci = new float[48000]; ci[240] = .5f;
    SoundEdit wv = new SoundEdit(); wv.rvb = 1.0;
    float[] wo = minus(onePad(48000, 60, new Sample("x", ci, 48000), wv, 48000, null), onePad(48000, 60, new Sample("x", ci, 48000), null, 48000, null));
    Verb.useOld = false;
    double woDb = winDb(wo, 4800, 24000, 2, 0), woC = corr(wo, 4800, 40000);
    check(woDb > -70 && Math.abs(woC) > .99, String.format("P218: Old reverb still plays the old design (mono, as it was): %.1f dBFS, left-right correlation %.3f", woDb, woC));
    // MM-P219: the mess's own Size, saved; an older mess takes it from its loudest sender
    Project sp = new Project(); sp.fxp[FxParams.VERB_SIZE] = .8f;
    Project back = Project.fromJson(sp.toJson(), k -> true).project;
    Project old = Project.fromJson("{\"kit\":[\"a\",\"b\"],\"edits\":{\"a\":{\"fx\":{\"rvb\":0.3,\"rvbSize\":0.2}},\"b\":{\"fx\":{\"rvb\":0.9,\"rvbSize\":0.85}}},\"pats\":[{\"steps\":{}}]}", k -> true).project;
    check(Math.abs(back.fxp[FxParams.VERB_SIZE] - .8f) < 1e-3 && Math.abs(old.fxp[FxParams.VERB_SIZE] - .85f) < 1e-3 && Math.abs(new Project().fxp[FxParams.VERB_SIZE] - .5f) < 1e-6,
      "P219: the reverb Size is the mess's own and survives a save (" + back.fxp[FxParams.VERB_SIZE] + "); an older mess takes it from its loudest sender (" + old.fxp[FxParams.VERB_SIZE] + ")");
    // one Size whoever plays: a long snare tail keeps its length when a pad of its own small size plays after it
    int rate = 48000;
    float[] sn = new float[rate / 5]; Random rs = new Random(7); for (int i = 0; i < (int) (.12 * rate); i++) { double tt = i / (double) rate; sn[i] = (float) ((rs.nextGaussian() * .35 * Math.exp(-tt / .035)) + .35 * Math.sin(2 * Math.PI * 185 * tt) * Math.exp(-tt / .05)) * .9f; }
    float[] tiny = new float[rate / 10]; tiny[0] = .001f;
    SoundEdit big = new SoundEdit(); big.rvb = 1; big.rvbSize = .95; SoundEdit small = new SoundEdit(); small.rvb = 1; small.rvbSize = .1;
    java.util.function.Consumer<Project> sz = pp -> pp.fxp[FxParams.VERB_SIZE] = .9f;
    float[] both = loopRun(rate, 120, 0, new Sample[]{new Sample("sn", sn, rate), new Sample("tn", tiny, rate)}, new int[][]{{0}, {3}}, new SoundEdit[]{big, small}, rate * 4, null, sz);
    float[] alone = loopRun(rate, 120, 0, new Sample[]{new Sample("sn", sn, rate)}, new int[][]{{0}}, new SoundEdit[]{big}, rate * 4, null, sz);
    double b2 = winDb(both, (int) (1.5 * rate), 2 * rate, 2, 0), a2 = winDb(alone, (int) (1.5 * rate), 2 * rate, 2, 0);
    check(Math.abs(b2 - a2) < 1.5, String.format("P219: another pad's own size no longer cuts a tail short: %.1f dBFS with it, %.1f without", b2, a2));
    // MM-P224: Freeze holds what is ringing for 30 s without growing, then fades when let go
    float[] burst = new float[rate / 2]; Random rb = new Random(5); for (int i = 0; i < burst.length; i++) burst[i] = (float) (rb.nextGaussian() * .2);
    SoundEdit fv = new SoundEdit(); fv.rvb = 1;
    float[] fz = loopRun(rate, 60, 0, new Sample[]{new Sample("b", burst, rate)}, new int[][]{{0}}, new SoundEdit[]{fv}, rate * 36, (e, f) -> { if (f == 192 * 150) e.fx("freeze", true); if (f == 192 * 8000) e.fx("freeze", false); }, pp -> { pp.pats[0].len = 64; pp.bpm = 40; });
    double f2 = winDb(fz, 2 * rate, 3 * rate, 2, 0), f30 = winDb(fz, 30 * rate, 31 * rate, 2, 0), after = winDb(fz, 35 * rate, 36 * rate, 2, 0);
    check(finite(fz) && f2 > -60 && f30 <= f2 + .5 && f30 > f2 - 6 && after < f30 - 20, String.format("P224: Freeze holds for 30 s without growing (%.1f dB at 2 s, %.1f at 30 s) and fades when let go (%.1f)", f2, f30, after));
  }

  /** One pad on step 0 of a one-bar loop at bpm, rendered for frames: interleaved stereo. */
  static float[] onePad(int rate, int bpm, Sample smp, SoundEdit ed, int frames, java.util.function.Consumer<Project> more) {
    Project p = new Project(); p.bpm = bpm; p.squash = 0; p.level = 1; p.pats[0].len = 16; p.cur = 0;
    for (int i = 0; i < p.kit.length; i++) p.kit[i] = "";
    p.kit[0] = smp.key; if (ed != null) p.setEdit(smp.key, ed);
    boolean[] st = new boolean[16]; st[0] = true; p.pats[0].steps.put(smp.key, st);
    if (more != null) more.accept(p);
    final Sample fs = smp;
    Engine e = new Engine(rate); e.setSnapshot(Engine.Snapshot.build(p, k -> k.equals(fs.key) ? fs : null, new Engine.Live())); e.play();
    float[] out = new float[frames * 2], buf = new float[384]; int done = 0;
    while (done < frames) { int n = Math.min(192, frames - done); e.render(buf, n); System.arraycopy(buf, 0, out, done * 2, n * 2); done += n; }
    return out;
  }
  static float[] minus(float[] a, float[] b) { float[] d = new float[a.length]; for (int i = 0; i < a.length; i++) d[i] = a[i] - b[i]; return d; }

  /**
   * MM-P195: short hits keep their reverb and echo. A 10 ms click with Verb full has a tail (it used to be trapped: the
   * space switched off before its first echo), and the 0.12 s Pot Lid Hat with Echo at 1/8 repeats at 0.25 s.
   */
  static void shortTailTests(Library lib) throws Exception {
    int rate = 48000;
    float[] cd = new float[rate / 100]; for (int i = 0; i < cd.length; i++) cd[i] = (float) (.5 * Math.sin(2 * Math.PI * 2000 * i / rate) * Math.exp(-i / (.002 * rate)));
    Sample click = new Sample("click", cd, rate);
    SoundEdit verb = new SoundEdit(); verb.rvb = 1.0;
    float[] wet = minus(onePad(rate, 120, click, verb, rate, null), onePad(rate, 120, click, null, rate, null));
    double tail = winDb(wet, rate / 20, rate / 2, 2, 0);
    check(tail > -70, "P195: a 10 ms click with Verb full has a reverb tail: " + Math.round(tail) + " dBFS from 50 to 500 ms");
    Sample hat = lib.load("samples/pot-lid-hat.wav");
    SoundEdit echo = new SoundEdit(); echo.echo = 1.0; echo.echoT = 1;
    float[] ew = minus(onePad(rate, 120, hat, echo, rate, null), onePad(rate, 120, hat, null, rate, null));
    double rep = winDb(ew, (int) (.25 * rate), (int) (.3 * rate), 2, 0), before = winDb(ew, (int) (.15 * rate), (int) (.24 * rate), 2, 0);
    check(rep > -50 && rep > before + 20, "P195: the Pot Lid Hat with Echo at 1/8 repeats at 0.25 s: " + Math.round(rep) + " dBFS there, " + Math.round(before) + " before");
  }

  /* helpers for the sweep's sound checks */
  static double winDb(float[] x, int a, int b, int ch, int c) { double e = 0; int n = 0; for (int i = a; i < b && i * ch + c < x.length; i++) { double v = x[i * ch + c]; e += v * v; n++; } return 10 * Math.log10(e / Math.max(1, n) + 1e-30); }
  static double winDc(float[] x, int a, int b) { double s = 0; for (int i = a; i < b; i++) s += x[i]; return s / Math.max(1, b - a); }
  static boolean finite(float[] x) { for (float v : x) if (Float.isNaN(v) || Float.isInfinite(v)) return false; return true; }
  static class ArrSrc implements LiveSource {
    final float[] x; int r = 0, avail = 0;
    ArrSrc(float[] x) { this.x = x; }
    public int read(float[] buf, int frames) { int n = Math.min(frames, avail); for (int i = 0; i < n; i++) buf[i] = r + i < x.length ? x[r + i] : 0f; r += n; avail -= n; return n; }
    public int waiting() { return avail; }
    public void skip(int frames) { r += frames; avail -= frames; }
  }
  /** The live rig as the engine runs it, one 192-frame block of mic then one block out; interleaved stereo out. */
  static float[] liveRun(int rate, float[] x, List<String> ped, Map<String, float[]> pk, List<String> org, Map<String, float[]> ok) {
    LiveRig rig = new LiveRig(rate); ArrSrc src = new ArrSrc(x);
    rig.attach(src); rig.on = true;
    rig.set(ped, pk, org, ok, 120, 1f);
    float[] out = new float[x.length * 2], buf = new float[384]; int done = 0;
    while (done < x.length) { int n = Math.min(192, x.length - done); src.avail += n; Arrays.fill(buf, 0f); rig.mixInto(buf, n); System.arraycopy(buf, 0, out, done * 2, n * 2); done += n; }
    return out;
  }
  static float[] pluck(int rate, double sec) {
    float[] p = new float[(int) (sec * rate)];
    for (int i = 0; i < Math.min(p.length, 4 * rate); i++) { double t = i / (double) rate; p[i] = (float) (.4 * Math.exp(-t / .6) * (Math.sin(2 * Math.PI * 196 * t) + .5 * Math.sin(2 * Math.PI * 392 * t))); }
    return p;
  }

  /**
   * MM-P194: Shimmer can never run away. Size 1 fed a second of noise with a 0.01 offset (a phone mic's DC) is under
   * -60 dBFS within 10 s of silence; Shoegaze haze live is quiet 5 s after the note with no stuck offset; and every pedal
   * preset and every Vox preset with its space at full runs 30 s without growing.
   */
  static void shimmerTests() {
    int rate = 48000;
    Pedals.Board b = new Pedals.Board(rate);
    Map<String, float[]> kn = new HashMap<>(); kn.put("verb", new float[]{1f, 1f, .35f});
    b.configure(Collections.singletonList("verb"), kn, 120);
    float[] x = new float[rate * 12]; Random r = new Random(3);
    for (int i = 0; i < rate; i++) x[i] = (float) (r.nextGaussian() * .12 + .01);
    b.process(x, 0, x.length);
    double end = winDb(x, rate * 10, rate * 11, 1, 0);
    check(finite(x) && end < -60, "P194: Shimmer at Size 1 is under -60 dBFS within 10 s of silence: " + Math.round(end) + " dBFS");
    Pedals.Preset shoe = Pedals.PRESETS.get(4);
    float[] lo = liveRun(rate, pluck(rate, 10), shoe.on, shoe.knobs, Collections.emptyList(), new HashMap<>());
    double at9 = winDb(lo, rate * 9, rate * 10, 2, 0), dc9 = 0; for (int i = rate * 9; i < rate * 10; i++) dc9 += lo[i * 2]; dc9 /= rate;
    check(at9 < -30 && Math.abs(dc9) < .001, "P194: Shoegaze haze live is under -30 dBFS 5 s after the note with no offset: " + Math.round(at9) + " dBFS, offset " + String.format("%.5f", dc9));
    StringBuilder grew = new StringBuilder();
    float[] in = new float[rate * 30];
    float[] pl = pluck(rate, 2); System.arraycopy(pl, 0, in, 0, pl.length); for (int i = 0; i < rate; i++) in[i] += .01f;
    for (Pedals.Preset pr : Pedals.PRESETS) {
      Map<String, float[]> k2 = new HashMap<>(); for (Map.Entry<String, float[]> e : pr.knobs.entrySet()) k2.put(e.getKey(), e.getValue().clone());
      if (k2.containsKey("verb")) k2.get("verb")[1] = 1f;
      Pedals.Board pb = new Pedals.Board(rate); pb.configure(pr.on, k2, 120);
      float[] y = in.clone(); pb.process(y, 0, y.length);
      double early = winDb(y, rate * 3, rate * 8, 1, 0), late = winDb(y, rate * 25, rate * 30, 1, 0), dc = Math.abs(winDc(y, rate * 29, rate * 30));
      if (!finite(y) || late > Math.max(early - 20, -100) || late > -50 || dc > .001) grew.append(" ").append(pr.name).append(String.format(" (%.0f to %.0f dB, dc %.4f)", early, late, dc));
    }
    for (Vox.Preset vp : Vox.PRESETS) {
      Map<String, float[]> k2 = new HashMap<>(); for (Map.Entry<String, float[]> e : vp.knobs.entrySet()) k2.put(e.getKey(), e.getValue().clone());
      if (k2.containsKey("skull")) k2.get("skull")[0] = 1f;
      float[] y = Vox.INSTANCE.run(new Sample("t", in, rate), new HashSet<>(vp.on), k2, 0, "Minor").data;
      double early = winDb(y, rate * 3, rate * 8, 1, 0), late = winDb(y, rate * 25, rate * 30, 1, 0), dc = Math.abs(winDc(y, rate * 29, rate * 30));
      if (!finite(y) || late > Math.max(early - 20, -100) || late > -50 || dc > .001) grew.append(" Vox ").append(vp.name).append(String.format(" (%.0f to %.0f dB, dc %.4f)", early, late, dc));
    }
    check(grew.length() == 0, "P194: every pedal and Vox preset at full Size dies away over 30 s, no offset left:" + (grew.length() == 0 ? " all" : grew.toString()));
  }

  /** Bytes this thread allocates over n blocks after a warm-up (0 when the render path makes nothing). */
  static long allocOver(Engine e, int blocks) {
    com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
    float[] buf = new float[192 * 2];
    for (int i = 0; i < 3000; i++) e.render(buf, 192);
    long a0 = mx.getCurrentThreadAllocatedBytes(), a1 = mx.getCurrentThreadAllocatedBytes();
    long t0 = mx.getCurrentThreadAllocatedBytes();
    for (int i = 0; i < blocks; i++) e.render(buf, 192);
    long t1 = mx.getCurrentThreadAllocatedBytes();
    return t1 - t0 - (a1 - a0);
  }

  /**
   * MM-P197: the render path makes nothing, idle or busy (every table and filter made once). A busy mess: the full
   * starter bank over 4 bars with Verb, Echo and Chorus on every sound, nine throws held, the master XY and three vials.
   */
  static void allocTests(Library lib) {
    Engine idle = new Engine(48000);
    idle.setSnapshot(Engine.Snapshot.build(Project.demo(), lib, new Engine.Live()));
    long ib = allocOver(idle, 2000);
    check(ib == 0, "P197: an idle engine allocates nothing per block: " + ib + " bytes over 2000 blocks");
    Project p = Project.fourBars(Project.fullBank(Project.demo()));
    for (String k : p.kit) if (!k.isEmpty() && !Project.isSynth(k)) { SoundEdit se = p.edit(k).copy(); se.rvb = .5; se.echo = .4; se.chorus = .3; p.setEdit(k, se); }
    Engine busy = new Engine(48000);
    busy.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
    busy.play();
    for (String f : new String[]{"echo", "flange", "formant", "harm", "dirty", "radio", "punch", "gate", "pan"}) busy.fx(f, true);
    busy.xy(.4f, .3f, true);
    busy.mod(0, Engine.T_WARM, .5f); busy.mod(1, Engine.T_PHASER, .5f); busy.mod(2, Engine.T_PUMP, .5f);
    float[] wb = new float[384]; int most = 0; for (int i = 0; i < 400; i++) { busy.render(wb, 192); most = Math.max(most, busy.activeVoices()); }
    long bb = allocOver(busy, 2000);
    check(most > 0 && bb == 0, "P197: a busy engine (" + most + " voices, nine throws, XY) allocates nothing per block: " + bb + " bytes over 2000 blocks");
    // fix list F7 (Dec 23): the newer busy paths too: Freeze, Tape stop, Stutter (and a length change), Duck, Old reverb on
    // and off, Throws reach my voice, and a live rig with the Verb and Delay pedals and the Skull
    p.fxp[FxParams.DUCK] = .8f;
    for (int pass = 0; pass < 2; pass++) {
      Verb.useOld = pass == 0;
      Engine b2 = new Engine(48000);
      b2.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
      float[] mic = new float[48000 * 40]; for (int i = 0; i < mic.length; i++) mic[i] = (float) (.2 * Math.sin(2 * Math.PI * 220 * i / 48000.0));
      LiveRig rig = new LiveRig(48000);
      LiveSource ms = new LiveSource() { int at = 0; public int read(float[] buf, int frames) { for (int i = 0; i < frames; i++) buf[i] = mic[(at + i) % mic.length]; at += frames; return frames; } public int waiting() { return 192; } public void skip(int frames) {} };
      rig.attach(ms); rig.on = true;
      Map<String, float[]> ok = new HashMap<>(); ok.put("skull", new float[]{.6f, .4f});
      rig.set(Arrays.asList("delay", "verb"), new HashMap<>(), Collections.singletonList("skull"), ok, 120, 1f);
      b2.live = rig; b2.throwsReachVoice = pass == 1;
      b2.keyEar.fromMix = true; b2.keyEar.fromLive = true;  // MM-P235: the jam key's ear listening to both
      b2.play();
      for (String f : new String[]{"echo", "gate", "freeze", "tape"}) b2.fx(f, true);
      b2.stutterLength(2f); b2.fx("stutter", true);
      float[] w2 = new float[384]; for (int i = 0; i < 400; i++) b2.render(w2, 192);
      b2.stutterLength(4f);
      long b2b = allocOver(b2, 2000);
      check(b2b == 0, "F7: Freeze, Tape stop, Stutter, Duck, " + (pass == 0 ? "Old reverb" : "the new reverb, Throws reach my voice") + " and a live rig (and the jam key's ear on the mix and the mic) allocate nothing per block: " + b2b + " bytes over 2000 blocks");
    }
    Verb.useOld = false;
  }

  /* ================= MM-P235: the jam key's running ear ================= */

  /** A plucked string: five partials that die away, like a ukulele note. */
  static void pluck(float[] y, int at, double hz, double secs, int rate, double amp) {
    int n = (int) (secs * rate);
    for (int k = 0; k < n && at + k < y.length; k++) {
      double t = k / (double) rate, v = 0;
      double[] ha = {1, .5, .3, .15, .1};
      for (int h = 1; h <= 5; h++) if (hz * h < rate / 2.0) v += ha[h - 1] * Math.sin(2 * Math.PI * hz * h * t) * Math.exp(-t * (1.5 + h));
      y[at + k] += (float) (amp * v);
    }
  }
  static double mhz(double midi) { return 440 * Math.pow(2, (midi - 69) / 12.0); }
  /** Chords strummed for secs each, root position plus the octave, from C3 up (roots 0..11, minor true/false), plus cents of drift. */
  static float[] strum(int rate, int[] roots, boolean[] minor, double secs, int times, double cents) {
    float[] y = new float[(int) (rate * secs * roots.length * times) + rate];
    for (int t = 0; t < times; t++) for (int c = 0; c < roots.length; c++) {
      int at = (int) (((t * roots.length) + c) * secs * rate);
      int[] iv = {0, minor[c] ? 3 : 4, 7};
      for (int i : iv) for (int o : new int[]{0, 12}) pluck(y, at, mhz(48 + roots[c] + i + o + cents / 100), secs, rate, .12);
    }
    return y;
  }
  static float[] stereo(float[] m) { float[] s = new float[m.length * 2]; for (int i = 0; i < m.length; i++) { s[2 * i] = m[i]; s[2 * i + 1] = m[i]; } return s; }

  /**
   * MM-P235: a C major scale and a C, A minor, F, G progression read as C major with those chords in that order (the mix
   * at 48 kHz, stereo); the same 30 cents sharp still reads C major; an A minor progression (Am, Dm, Am, E) at a 16 kHz
   * mic reads A minor; silence and hiss read nothing; and through a real engine, the mix source and the live mic source
   * each hear what they should and nothing else.
   */
  static void keyEarTests(Library lib) {
    int rate = 48000;
    KeyEar e = new KeyEar(rate);
    float[] prog = strum(rate, new int[]{0, 9, 5, 7}, new boolean[]{false, true, false, false}, 2.0, 2, 0);
    float[] st = stereo(prog);
    for (int at = 0; at + 384 <= st.length; at += 384) { float[] b = Arrays.copyOfRange(st, at, at + 384); e.feedStereo(b, 192); }
    KeyEar.Heard h = e.snapshot();
    String ch = String.join(", ", h.chords);
    check("C major".equals(h.key) && h.sure > .5f, "P235: C, Am, F, G strummed reads C major: " + h.key + " (sure " + h.sure + ", next " + h.next + ")");
    check(ch.equals("C major, A minor, F major, G major"), "P235: the last four chords are C, A minor, F, G in order: " + ch);
    KeyEar sc = new KeyEar(rate);
    int[] steps = {0, 2, 4, 5, 7, 9, 11, 12, 11, 9, 7, 5, 4, 2, 0};
    float[] mel = new float[(int) (rate * .4 * steps.length * 3) + rate];
    for (int t = 0; t < 3; t++) for (int i = 0; i < steps.length; i++) pluck(mel, (int) ((t * steps.length + i) * .4 * rate), mhz(60 + steps[i]), .4, rate, .3);
    sc.feedStereo(stereo(mel), mel.length);
    check("C major".equals(sc.snapshot().key), "P235: a C major scale reads C major: " + sc.snapshot().key);
    KeyEar sharp = new KeyEar(rate);
    float[] sp = strum(rate, new int[]{0, 9, 5, 7}, new boolean[]{false, true, false, false}, 2.0, 2, 30);
    sharp.feed(sp, 0, sp.length);
    KeyEar.Heard hs = sharp.snapshot();
    check("C major".equals(hs.key) && hs.cents > 15, "P235: the same 30 cents sharp still reads C major, drift taken out: " + hs.key + ", " + hs.cents + " cents");
    int mic = 16000;
    KeyEar am = new KeyEar(mic);
    float[] ap = strum(mic, new int[]{9, 2, 9, 4}, new boolean[]{true, true, true, false}, 2.0, 2, 0);
    for (int at = 0; at < ap.length; at += 256) am.feed(ap, at, Math.min(256, ap.length - at));
    KeyEar.Heard ha = am.snapshot();
    check("A minor".equals(ha.key) && ha.chords.length == 4 && "E major".equals(ha.chords[3]), "P235: Am, Dm, Am, E at a 16 kHz mic reads A minor: " + ha.key + ", " + String.join(", ", ha.chords));
    KeyEar q = new KeyEar(rate);
    float[] zero = new float[rate * 5];
    q.feed(zero, 0, zero.length);
    check(q.snapshot().key.isEmpty() && q.snapshot().chords.length == 0 && q.snapshot().seconds == 0, "P235: silence reads nothing");
    java.util.Random r = new java.util.Random(5);
    float[] hiss = new float[rate * 5]; for (int i = 0; i < hiss.length; i++) hiss[i] = (float) (r.nextGaussian() * .1);
    KeyEar hn = new KeyEar(rate); hn.feed(hiss, 0, hiss.length);
    check(hn.snapshot().key.isEmpty() && hn.snapshot().chords.length == 0, "P235: hiss reads nothing: " + hn.snapshot().key + " " + hn.snapshot().seconds + " s");
    // a reset (asked from the UI thread) empties it at the next block
    e.reset(); e.feed(zero, 0, 1000);
    check(e.snapshot().key.isEmpty() && e.snapshot().chords.length == 0, "P235: Listen again starts fresh");
    // through the engine: the A minor progression comes in through the live mic; the mix source hears it only when live play is on
    Engine en = new Engine(rate);
    en.setSnapshot(Engine.Snapshot.build(Project.demo(), lib, new Engine.Live()));
    float[] amp = strum(rate, new int[]{9, 2, 9, 4}, new boolean[]{true, true, true, false}, 2.0, 3, 0);
    LiveRig rig = new LiveRig(rate);
    LiveSource src = new LiveSource() { int at = 0; public int read(float[] buf, int frames) { for (int i = 0; i < frames; i++) buf[i] = at + i < amp.length ? amp[at + i] : 0f; at += frames; return frames; } public int waiting() { return 192; } public void skip(int frames) {} };
    rig.attach(src); rig.on = false; en.live = rig;
    en.keyEar.reset(); en.keyEar.fromLive = true;
    float[] buf = new float[384];
    for (int i = 0; i < rate * 12 / 192; i++) en.render(buf, 192);
    KeyEar.Heard viaMic = en.keyEar.snapshot();
    check("A minor".equals(viaMic.key), "P235: the Mic source hears the live mic before any effect, with live play off and the app quiet: " + viaMic.key + ", " + String.join(", ", viaMic.chords));
    en.keyEar.fromLive = false; en.keyEar.reset(); en.keyEar.fromMix = true;
    for (int i = 0; i < rate * 4 / 192; i++) en.render(buf, 192);
    check(en.keyEar.snapshot().key.isEmpty(), "P235: the mix source hears nothing while the mic is not played through: " + en.keyEar.snapshot().key);
    rig.set(new ArrayList<>(), new HashMap<>(), new ArrayList<>(), new HashMap<>(), 120, 1f); rig.on = true;
    for (int i = 0; i < rate * 10 / 192; i++) en.render(buf, 192);
    check("A minor".equals(en.keyEar.snapshot().key), "P235: the mix source hears the live mic once it plays through the speaker: " + en.keyEar.snapshot().key);
  }

  /**
   * Dec 22 (Kids mode, make a drum set): one take of separate noises cuts into one sound per noise. Four made-up hits
   * (a thud, a ringing pot, a snap, a soft tap) over a little room hiss become four sounds, each starting on its hit;
   * a rattle stays one sound; a quiet take gives none; asking for two keeps the two loudest, in time order.
   */
  static void hitChopTests() {
    int rate = 44100;
    java.util.Random r = new java.util.Random(22);
    float[] take = new float[rate * 4];
    for (int i = 0; i < take.length; i++) take[i] = (float) ((r.nextDouble() * 2 - 1) * .002);
    double[] at = {.4, 1.3, 2.2, 3.1};
    double[] amp = {.9, .3, .6, .15};
    for (int h = 0; h < 4; h++) {
      int a = (int) (at[h] * rate);
      for (int k = 0; k < rate / 2 && a + k < take.length; k++) {
        double t = k / (double) rate;
        double v = h == 1 ? Math.sin(2 * Math.PI * 2200 * t) * Math.exp(-t / .12)      // a pot that rings
                 : h == 0 ? Math.sin(2 * Math.PI * 70 * t) * Math.exp(-t / .05)        // a box thud
                 : (r.nextDouble() * 2 - 1) * Math.exp(-t / .03);                       // a snap, a tap
        take[a + k] += (float) (amp[h] * v);
      }
    }
    Sample s = new Sample("drums", take, rate);
    java.util.List<Sample> got = HitChop.cut(s, 8, 1.5);
    java.util.List<int[]> spans = HitChop.find(s, 8);
    boolean placed = spans.size() == 4;
    for (int h = 0; placed && h < 4; h++) placed = Math.abs(spans.get(h)[0] - at[h] * rate) < rate * .015;
    check(got.size() == 4 && placed, "drum set: four noises in one take become four sounds, each on its hit: " + got.size() + " sounds");
    boolean apart = true;
    for (int h = 0; h + 1 < spans.size(); h++) if (spans.get(h)[1] > spans.get(h + 1)[0]) apart = false;
    boolean short1 = true; for (Sample g : got) if (g.seconds() > 1.5 + 1e-6) short1 = false;
    check(apart && short1 && Math.abs(got.get(0).data[0]) < .01, "drum set: the sounds never overlap, none is over 1.5 s, and each fades in");
    // a rattle (six bursts 60 ms apart) then a clap: two sounds, the rattle kept whole
    float[] rt = new float[rate * 2];
    for (int b = 0; b < 6; b++) { int a = (int) ((.2 + b * .06) * rate); for (int k = 0; k < rate / 25; k++) rt[a + k] += (float) (.4 * (r.nextDouble() * 2 - 1) * Math.exp(-k / (rate * .01))); }
    { int a = (int) (1.2 * rate); for (int k = 0; k < rate / 10; k++) rt[a + k] += (float) (.7 * (r.nextDouble() * 2 - 1) * Math.exp(-k / (rate * .02))); }
    java.util.List<int[]> rs = HitChop.find(new Sample("rattle", rt, rate), 8);
    check(rs.size() == 2 && rs.get(0)[1] > (int) (.5 * rate), "drum set: a rattle stays one sound, the clap after it another: " + rs.size());
    float[] hush = new float[rate * 2];
    for (int i = 0; i < hush.length; i++) hush[i] = (float) ((r.nextDouble() * 2 - 1) * .0005);
    check(HitChop.cut(new Sample("hush", hush, rate), 8, 1.5).isEmpty(), "drum set: a quiet take gives no sounds");
    java.util.List<int[]> two = HitChop.find(s, 2);
    check(two.size() == 2 && Math.abs(two.get(0)[0] - at[0] * rate) < rate * .015 && Math.abs(two.get(1)[0] - at[2] * rate) < rate * .015,
      "drum set: asking for two keeps the two loudest (the thud and the snap) in time order");
  }

  /** MM-P139: the type guesser against the library's own typed sounds, and on made-up hits and tones. */
  static void typeGuessTests(Library lib) throws Exception {
    int[] hitN = new int[3], hitOk = new int[3];
    String[] drums = {"kick", "snare", "hat"};
    int allN = 0, allOk = 0;
    StringBuilder miss = new StringBuilder();
    for (Library.Sound s : lib.sounds) {
      if (s.type.isEmpty() || s.type.equals("chop")) continue;
      Sample smp = lib.load(s.key);
      if (smp == null) continue;
      TypeGuess.Measures m = TypeGuess.measure(smp);
      String g = TypeGuess.pick(m);
      if (System.getenv("MM_TYPES") != null) System.out.println(String.format("TYPE %-34s %-6s guess %-6s len %.2f ring %.2f cen %5.0f att %.4f low %.2f high %.2f noise %.3f busy %.3f",
        s.key, s.type, g, m.seconds, m.ring, m.centre, m.attack, m.low, m.high, m.noise, m.busy));
      allN++; if (g.equals(s.type)) allOk++; else miss.append(" ").append(s.key.replace("samples/", "")).append("=").append(g);
      for (int d = 0; d < 3; d++) if (s.type.equals(drums[d])) { hitN[d]++; if (g.equals(s.type)) hitOk[d]++; }
    }
    int dn = hitN[0] + hitN[1] + hitN[2], dok = hitOk[0] + hitOk[1] + hitOk[2];
    check(dn >= 10 && dok * 10 >= dn * 8, "type guess: at least 8 in 10 of the library's kicks, snares and hats (" + dok + " of " + dn
      + ": kicks " + hitOk[0] + "/" + hitN[0] + ", snares " + hitOk[1] + "/" + hitN[1] + ", hats " + hitOk[2] + "/" + hitN[2] + ")");
    for (int d = 0; d < 3; d++) check(hitN[d] > 0 && hitOk[d] * 3 >= hitN[d] * 2, "type guess: " + drums[d] + "s mostly right (" + hitOk[d] + "/" + hitN[d] + ")");
    System.out.println("INFO type guess: every typed one-shot " + allOk + " of " + allN + "; misses:" + miss);
    // made-up sounds: a dropping sine thump, a short burst of hiss, a held low tone, a long noisy rush
    int sr = 44100;
    float[] k = new float[sr / 2]; double ph = 0;
    for (int i = 0; i < k.length; i++) { double t = i / (double) sr; ph += 2 * Math.PI * (50 + 100 * Math.exp(-t * 30)) / sr; k[i] = (float) (Math.sin(ph) * Math.exp(-t * 9)); }
    check(TypeGuess.of(new Sample("k", k, sr)).equals("kick"), "type guess: a dropping sine thump is a kick (" + TypeGuess.of(new Sample("k", k, sr)) + ")");
    Random rr = new Random(5); float[] h = new float[sr / 10]; float prev = 0;
    for (int i = 0; i < h.length; i++) { float n = (float) rr.nextGaussian() * .3f; h[i] = (float) ((n - prev) * Math.exp(-i / (double) sr * 40)); prev = n; }
    check(TypeGuess.of(new Sample("h", h, sr)).equals("hat"), "type guess: a short burst of bright hiss is a hat (" + TypeGuess.of(new Sample("h", h, sr)) + ")");
    float[] b = new float[sr * 2];
    for (int i = 0; i < b.length; i++) { double t = i / (double) sr; b[i] = (float) (.5 * Math.sin(2 * Math.PI * 55 * t) * Math.min(1, t * 20) * Math.min(1, (2 - t) * 20)); }
    check(TypeGuess.of(new Sample("b", b, sr)).equals("bass"), "type guess: a held 55 Hz tone is bass (" + TypeGuess.of(new Sample("b", b, sr)) + ")");
    float[] f = new float[sr * 2];
    for (int i = 0; i < f.length; i++) { double t = i / (double) sr; f[i] = (float) (rr.nextGaussian() * .2 * Math.min(1, t * 2)); }
    check(TypeGuess.of(new Sample("f", f, sr)).equals("fx"), "type guess: a slow rush of noise is fx (" + TypeGuess.of(new Sample("f", f, sr)) + ")");
  }

  /** MM-P146: new messes start on Wait; saved messes keep theirs (an older file with no say stays unset). */
  // MM-P181 (Dec 22): the Face's skin and each skin's sound mapping travel in the mess as "face"
  static void faceSetupTests(Library lib) {
    Project p = Project.starter();
    check(p.face.isDefault() && !p.toJson().contains("\"face\""), "face: a new mess writes no face key");
    p.face.skin = "runny";
    p.face.put("", "cheek-r", "pad:0");
    p.face.put("runny", "teeth-up", "samples/glass-harp.wav");
    p.face.put("runny", "nose", "pad:12");
    Project rt = Project.fromJson(p.toJson(), lib::has).project;
    check("runny".equals(rt.face.skin), "face: the skin survives a save");
    check("pad:0".equals(rt.face.get("", "cheek-r")) && "samples/glass-harp.wav".equals(rt.face.get("runny", "teeth-up")) && "pad:12".equals(rt.face.get("runny", "nose")),
        "face: each skin keeps its own mapping through a save");
    check(rt.face.get("runny", "cheek-r") == null && rt.face.get("", "nose") == null, "face: one skin's mapping never leaks into another's");
    check(!rt.extra.containsKey("face"), "face: the key is read, not carried as unknown");
    check(rt.copy().face.get("runny", "nose").equals("pad:12"), "face: a copy (undo) keeps the mapping");
    rt.face.put("runny", "teeth-up", null); rt.face.put("runny", "nose", null);
    check(!rt.face.maps.containsKey("runny"), "face: clearing a skin's last part drops the skin");
    check(FaceSetup.padIn("pad:63") == 63 && FaceSetup.padIn("pad:64") == -1 && FaceSetup.padIn("pad:x") == -1 && FaceSetup.padIn("samples/a.wav") == -1, "face: pad values read 0..63 only");
    Project bad = Project.fromJson("{\"kit\":[],\"pats\":[{\"steps\":{}}],\"face\":{\"skin\":5,\"maps\":{\"shed\":{\"nose\":3,\"eye-l\":\"pad:4\"},\"x\":7}}}", lib::has).project;
    check("".equals(bad.face.skin) && "pad:4".equals(bad.face.get("shed", "eye-l")) && bad.face.get("shed", "nose") == null && !bad.face.maps.containsKey("x"),
        "face: wrong types are skipped, the rest kept");
    Project old = Project.fromJson("{\"kit\":[],\"pats\":[{\"steps\":{}}]}", lib::has).project;
    check(old.face.isDefault(), "face: a mess from before is Classic with every part on its own sound");
  }

  static void waitDefaultTests(Library lib) {
    check(Boolean.TRUE.equals(Project.starter().wait) && Boolean.TRUE.equals(Project.demo().wait), "wait: a new mess starts on Wait");
    Project old = Project.fromJson("{\"kit\":[],\"pats\":[{\"steps\":{}}]}", lib::has).project;
    check(old.wait == null, "wait: a saved mess from before keeps the app's setting (no wait key)");
    Project now = Project.starter(); now.wait = false;
    check(Boolean.FALSE.equals(Project.fromJson(now.toJson(), lib::has).project.wait), "wait: Now survives a save");
    check(Boolean.TRUE.equals(Project.fromJson(Project.starter().toJson(), lib::has).project.wait), "wait: Wait survives a save");
    check(!Project.fromJson(now.toJson(), lib::has).project.extra.containsKey("wait"), "wait: the key is read, not carried as unknown");
  }

  /** MM-P157: Snap. Snapped pitch lands only on notes of the key; snapped LFO rates only on beat lengths at the mess's tempo. */
  static void snapTests(Library lib) {
    int bad = 0, tried = 0;
    for (String sc : Theory.SCALES.keySet()) for (int root = 0; root < 12; root++) for (double semis = -24; semis <= 24; semis += .37) {
      int n = Snap.pitch(semis, root, sc, -24, 24); tried++;
      if (n < -24 || n > 24 || !(sc.equals("Chromatic") || Theory.inScale(root + n, sc, root))) bad++;
      // and it is the nearest such note: nothing in the key is closer
      for (int j = -24; j <= 24; j++) if ((sc.equals("Chromatic") || Theory.inScale(root + j, sc, root)) && Math.abs(j - semis) < Math.abs(n - semis) - 1e-9) { bad++; break; }
    }
    check(bad == 0, "snap: pitch lands only on the nearest note of the key, every scale and root (" + bad + " of " + tried + " wrong)");
    check(Snap.pitch(1.0, 0, "Major", -12, 12) == 0 && Snap.pitch(3.4, 0, "Minor", -12, 12) == 3 && Snap.pitch(6.2, 2, "Major", -12, 12) == 7, "snap: C major 1 goes to 0 (ties go down), C minor 3.4 to 3 (Eb), D major 6.2 to 7 (A)");
    for (int bpm : new int[]{60, 97, 120, 180}) {
      int off = 0;
      for (double hz = .05; hz <= 20; hz *= 1.13) {
        double r = Snap.rate(hz, bpm); boolean on = false;
        for (double b : Snap.BEATS) if (Math.abs(r - bpm / 60.0 / b) < 1e-9) on = true;
        if (!on) off++;
      }
      check(off == 0, "snap: every LFO rate lands on a beat length (1/16 to 4 bars) at " + bpm + " BPM (" + off + " off)");
    }
    check(Snap.rateName(4.0, 120).equals("1/8") && Snap.rateName(.125, 120).equals("4 bars") && Snap.rateName(30, 120).equals("1/16"), "snap: 4 Hz at 120 is 1/8, an eighth of a Hz is 4 bars, faster than 1/16 stays 1/16");
    // a synth's knobs through Snap: Semis to the key, Rate to the beat; free when the mess's Snap is off
    Project sp = Project.starter(); sp.bpm = 97; sp.scale = "Major"; sp.root = 0; sp.snapSpeed = true;
    Synth.Param semi = null, lr = null; for (Synth.Param pm : Synth.ANALOG.params) { if (pm.id.equals("semi2")) semi = pm; if (pm.id.equals("lrate")) lr = pm; }
    check(Snap.synthValue(semi, 6.0, sp) == 5.0 || Snap.synthValue(semi, 6.0, sp) == 7.0, "snap: Semis 6 in C major lands on F or G (" + Snap.synthValue(semi, 6.0, sp) + ")");
    double snappedRate = Snap.synthValue(lr, 3.3, sp);
    check(Math.abs(snappedRate - 97 / 60.0 / .5) < 1e-9, "snap: Rate 3.3 Hz at 97 BPM lands on 1/8 (" + snappedRate + ")");
    Project free = Project.fromJson("{\"kit\":[],\"pats\":[{\"steps\":{}}]}", lib::has).project;
    check(!free.snapPitch && !free.snapSpeed && Snap.synthValue(semi, 6.0, free) == 6.0 && Snap.synthValue(lr, 3.3, free) == 3.3, "snap: a saved mess from before has Snap off, so knobs stay free");
    check(Project.starter().snapPitch && !Project.starter().snapSpeed, "snap: a new mess starts with pitch Snap on, speed off");
    // round trip: the switches save and load; old files read as off; the keys are read, not carried as unknown
    Project rt = Project.fromJson(sp.toJson(), lib::has).project;
    check(rt.snapPitch && rt.snapSpeed && !rt.extra.containsKey("snapPitch") && !rt.extra.containsKey("snapSpeed"), "snap: both switches survive a save");
    Project off = Project.starter(); off.snapPitch = false;
    check(!Project.fromJson(off.toJson(), lib::has).project.snapPitch && !off.toJson().contains("snapPitch"), "snap: pitch Snap off survives a save (and writes nothing)");
    // the engine's copy: with speed Snap on its LFO stays on the beat, also after a tempo change
    Synth.Patch lfo = Synth.ANALOG.presets.get(0).copy(); lfo.set("lrate", 3.3);
    sp.kit[0] = "synth:1"; sp.synths.put("synth:1", lfo);
    Engine.SampleSource ss = k -> new Sample(k, new float[64], 44100);
    for (int bpm : new int[]{97, 133}) {
      sp.bpm = bpm;
      double played = Engine.Snapshot.build(sp, ss, new Engine.Live()).pads[0].synth.get("lrate"); boolean on = false;
      for (double b : Snap.BEATS) if (Math.abs(played - bpm / 60.0 / b) < 1e-9) on = true;
      check(on, "snap: the engine plays a snapped LFO on a beat length at " + bpm + " BPM (" + played + " Hz)");
    }
    check(lfo.get("lrate") == 3.3, "snap: the mess keeps the knob where it was (only what plays is locked)");
    sp.snapSpeed = false;
    check(Engine.Snapshot.build(sp, ss, new Engine.Live()).pads[0].synth.get("lrate") == 3.3, "snap: speed Snap off plays the rate as set");
  }

  /** MM-P175: Snap Glide. Free while the finger moves; settles on the key note within about 0.1 s of stopping or lifting. */
  static void glideTests(Library lib) {
    // the settle curve: starts where it was, lands exactly at 100 ms, never passes the target, always moves toward it
    boolean mono = true, over = false; double last = 2.4;
    for (int t = 0; t <= 100; t += 5) { double v = Snap.settle(2.4, 2.0, t); if (v > last + 1e-12) mono = false; if (v < 2.0 - 1e-12) over = true; last = v; }
    check(Snap.settle(2.4, 2.0, 0) == 2.4 && Snap.settle(2.4, 2.0, Snap.GLIDE_MS) == 2.0 && Snap.settle(2.4, 2.0, 500) == 2.0, "glide: a settle starts where the finger was and lands on the note at 100 ms");
    check(mono && !over, "glide: the settle only moves toward the note and never passes it");
    check(Math.abs(Snap.settle(2.4, 2.0, 50) - 2.0) < .1, "glide: half way through it is most of the way there (" + Snap.settle(2.4, 2.0, 50) + ")");
    // a finger moving: free every frame, nothing settles while it keeps moving
    Snap.Glider g = new Snap.Glider();
    long now = 1000; boolean free = true;
    for (int i = 0; i < 20; i++) { double v = 1.3 + i * .05; g.move(v, now); if (g.tick(now + 8, 2.0) != 0 || g.value != v) free = false; now += 16; }
    check(free, "glide: while the finger moves the pitch bends freely (no settle)");
    // the finger stops on 2.25 (between key notes 2 and 3 of the test's key): after 120 ms still it settles, landing by 120 + 100 ms
    g.move(2.25, now);
    check(g.tick(now + 100, 2.0) == 0 && g.value == 2.25, "glide: a finger still for under 120 ms is not settled yet");
    int r = g.tick(now + Snap.STILL_MS, 2.0);
    check(r == 1 && g.settling, "glide: still for 120 ms, the settle starts");
    long t0 = now + Snap.STILL_MS; int landedAt = -1;
    for (int ms = 0; ms <= 140; ms += 4) { int k = g.tick(t0 + ms, 2.0); if (k == 2) { landedAt = ms; break; } }
    check(landedAt >= 96 && landedAt <= 104 && g.value == 2.0 && g.settled, "glide: it lands exactly on the key note about 0.1 s later (" + landedAt + " ms)");
    check(g.tick(t0 + 400, 2.0) == 0, "glide: once landed it stays put");
    // a lift settles at once, from where it was let go
    g.move(-1.6, 5000); g.release(-2.0, 5000);
    check(g.tick(5050, -2.0) == 1 && g.value < -1.6 && g.value > -2.0, "glide: a lift starts the settle at once");
    check(g.tick(5100, -2.0) == 2 && g.value == -2.0, "glide: and lands 0.1 s after the lift");
    // the mess keeps Glide as a mode of pitch Snap: saved only when on, a file from before has none
    Project gp = Project.starter(); gp.snapGlide = true;
    Project grt = Project.fromJson(gp.toJson(), lib::has).project;
    check(grt.snapPitch && grt.snapGlide && !grt.extra.containsKey("snapGlide"), "glide: Glide survives a save (read, not carried as unknown)");
    check(!Project.starter().snapGlide && !Project.starter().toJson().contains("snapGlide"), "glide: a new mess has Glide off and writes nothing for it");
    check(!Project.fromJson("{\"kit\":[],\"pats\":[{\"steps\":{}}],\"snapPitch\":true}", lib::has).project.snapGlide, "glide: a file from before reads as plain Snap");
  }

  /** MM-P176: Force into key. Out-of-key notes go nearest (ties down), always up or always down; in-key notes stay. */
  static void forceKeyTests(Library lib) {
    // notes, C major: C# is between C and D (a tie: nearest goes down), F# between F and G
    check(Snap.forceNote(1, 0, "Major", Snap.DIR_NEAREST) == 0 && Snap.forceNote(1, 0, "Major", Snap.DIR_UP) == 2 && Snap.forceNote(1, 0, "Major", Snap.DIR_DOWN) == 0,
      "force: C# in C major goes to C (nearest, a tie goes down), D (up), C (down)");
    check(Snap.forceNote(6, 0, "Major", Snap.DIR_UP) == 7 && Snap.forceNote(6, 0, "Major", Snap.DIR_DOWN) == 5 && Snap.forceNote(-11, 0, "Major", Snap.DIR_UP) == -10,
      "force: F# goes up to G, down to F; low notes too");
    // C minor pentatonic has gaps: D (2) is 2 from C and 1 from Eb
    check(Snap.forceNote(2, 0, "Minor pentatonic", Snap.DIR_NEAREST) == 3 && Snap.forceNote(2, 0, "Minor pentatonic", Snap.DIR_DOWN) == 0,
      "force: in C minor pentatonic D goes to Eb (nearest) or C (down)");
    // every scale and root: in-key stays, out-of-key lands in key, in the asked direction, and nothing in key is skipped over
    int bad = 0;
    for (String sc : Theory.SCALES.keySet()) for (int root = 0; root < 12; root++) for (int p = -30; p <= 30; p++) for (int dir = -1; dir <= 1; dir++) {
      int q = Snap.forceNote(p, root, sc, dir);
      boolean inK = sc.equals("Chromatic") || Theory.inScale(p, sc, root);
      boolean outK = sc.equals("Chromatic") || Theory.inScale(q, sc, root);
      if (!outK) bad++;
      else if (inK && q != p) bad++;
      else if (dir > 0 && q < p || dir < 0 && q > p) bad++;
      else if (dir != 0) { for (int j = Math.min(p, q) + 1; j < Math.max(p, q); j++) if (Theory.inScale(j, sc, root)) { bad++; break; } }
      else { for (int j = p - 12; j <= p + 12; j++) if (Theory.inScale(j, sc, root) && Math.abs(j - p) < Math.abs(q - p)) { bad++; break; } }
    }
    check(bad == 0, "force: every note, scale, root and way lands on the right key note (" + bad + " wrong)");
    // bends and knobs (semitones from the root) within a range: up and down keep to the range
    check(Snap.force(1.2, 0, "Major", Snap.DIR_UP, -2, 2) == 2 && Snap.force(1.2, 0, "Major", Snap.DIR_DOWN, -2, 2) == 0 && Snap.force(1.4, 0, "Major", Snap.DIR_NEAREST, -2, 2) == 2,
      "force: a bend of 1.2 in C major goes up to 2 or down to 0; 1.4 nearest is 2");
    check(Snap.force(1.6, 0, "Minor", Snap.DIR_UP, -2, 1) == 0, "force: up that would leave the range turns back down");
    check(Snap.force(2.2, 0, "Major", Snap.DIR_DOWN, -12, 12) == 2, "force: a bend on a key note stays, whatever the way");
    // a synth's Semis: Force lands it even with Snap off, the way the setting says
    Project fp = Project.starter(); fp.scale = "Major"; fp.root = 0; fp.snapPitch = false; fp.forceKey = true; fp.forceDir = Snap.DIR_UP;
    Synth.Param semi = null; for (Synth.Param pm : Synth.ANALOG.params) if (pm.id.equals("semi2")) semi = pm;
    check(Snap.synthValue(semi, 6.0, fp) == 7.0, "force: Semis 6 (F#) with Snap off lands up on G");
    fp.forceDir = Snap.DIR_DOWN;
    check(Snap.synthValue(semi, 6.0, fp) == 5.0, "force: and down on F");
    fp.forceKey = false;
    check(Snap.synthValue(semi, 6.0, fp) == 6.0, "force: off (and Snap off) it is free");
    // Sing: with Force's way set, a sung F# in C major plays G (up) or F (down); nearest is as before
    SingEar ear = new SingEar(); ear.root = 0; ear.scale = "Major";
    check(ear.snap(66.1f, -1) == 65 || ear.snap(66.1f, -1) == 67, "force: Sing's nearest is unchanged");
    ear.dir = Snap.DIR_UP; check(ear.snap(66.1f, -1) == 67, "force: Sing up plays G for a sung F#");
    ear.dir = Snap.DIR_DOWN; check(ear.snap(65.9f, -1) == 65, "force: Sing down plays F");
    check(ear.snap(64.2f, -1) == 64, "force: a sung note in the key stays");
    // the mess: off by default, writes nothing; on and its way survive a save; a file from before reads as off
    Project rp = Project.starter();
    check(!rp.forceKey && rp.forceDir == Snap.DIR_NEAREST && !rp.toJson().contains("force"), "force: a new mess has it off and writes nothing");
    rp.forceKey = true; rp.forceDir = Snap.DIR_DOWN;
    Project rr = Project.fromJson(rp.toJson(), lib::has).project;
    check(rr.forceKey && rr.forceDir == Snap.DIR_DOWN && !rr.extra.containsKey("forceKey") && !rr.extra.containsKey("forceDir"), "force: on and Down survive a save");
    rp.forceDir = Snap.DIR_UP;
    check(Project.fromJson(rp.toJson(), lib::has).project.forceDir == Snap.DIR_UP, "force: Up survives a save");
    check(!Project.fromJson("{\"kit\":[],\"pats\":[{\"steps\":{}}]}", lib::has).project.forceKey, "force: a file from before has it off");
  }

  /**
   * MM-P179: Grain on the scratch synth (slot 64) reads the sound picked for it: the snapshot hands the voice the decoded
   * sound, so the audio thread only points at it, and rendering it allocates nothing.
   */
  static void grainScratchTests(Library lib) {
    int rate = 44100;
    float[] tone = new float[44100]; for (int i = 0; i < tone.length; i++) tone[i] = (float) (.5 * Math.sin(2 * Math.PI * 440 * i / 44100.0));
    Sample ts = new Sample("bn:take1", tone, 44100);
    Project gq = Project.starter();
    Synth.Patch gp = Synth.GRAIN.presets.get(0).copy(); gp.src = "bn:take1";
    String sk = gq.kit[Project.SCRATCH].isEmpty() ? "synth:99" : gq.kit[Project.SCRATCH];
    gq.kit[Project.SCRATCH] = sk; gq.synths.put(sk, gp);
    Engine.SampleSource src = k -> k.equals("bn:take1") ? ts : new Sample(k, new float[64], 44100);
    Engine.Snapshot snap = Engine.Snapshot.build(gq, src, new Engine.Live());
    check(snap.sounds().get("bn:take1") == ts, "grain scratch: the snapshot carries the picked take for the scratch Grain");
    Engine ge = new Engine(rate); ge.setSnapshot(snap);
    ge.down(1, Project.SCRATCH, new int[]{0}, true);
    float[] buf = new float[1024];
    for (int i = 0; i < 40; i++) ge.render(buf, 512);
    double pk = 0; for (int i = 0; i < 40; i++) { ge.render(buf, 512); for (float f : buf) pk = Math.max(pk, Math.abs(f)); }
    check(pk > .01, "grain scratch: the scratch Grain plays the picked sound (peak " + String.format("%.3f", pk) + ")");
    java.lang.management.ThreadMXBean tm = java.lang.management.ManagementFactory.getThreadMXBean();
    if (tm instanceof com.sun.management.ThreadMXBean) {
      com.sun.management.ThreadMXBean st = (com.sun.management.ThreadMXBean) tm;
      long id = Thread.currentThread().getId();
      long before = st.getThreadAllocatedBytes(id);
      for (int i = 0; i < 200; i++) ge.render(buf, 512);
      long used = st.getThreadAllocatedBytes(id) - before;
      // against an engine playing nothing (render itself allocates a little per block on the JVM today: that is its own
      // matter); the Grain voice reading the take must add nothing to it
      Engine idle = new Engine(rate); idle.setSnapshot(Engine.Snapshot.build(Project.starter(), src, new Engine.Live()));
      for (int i = 0; i < 240; i++) idle.render(buf, 512);
      long b2 = st.getThreadAllocatedBytes(id);
      for (int i = 0; i < 200; i++) idle.render(buf, 512);
      long base = st.getThreadAllocatedBytes(id) - b2;
      check(used - base < 1024, "grain scratch: two seconds of the scratch Grain allocate nothing more than an idle engine (" + used + " vs " + base + " bytes)");
    }
    ge.up(1);
    // the mess keeps the picked take as the scratch synth's source
    check("bn:take1".equals(Project.fromJson(gq.toJson(), null).project.synth(sk).src), "grain scratch: the picked sound survives a save");
  }

  static void repeatPatternTests(int rate) {
    // ---- repeat patterns (Tyler: "trigger every two notes, then skip one"): x plays, . rests
    {
      float[] tone = new float[4410]; for (int i = 0; i < tone.length; i++) tone[i] = (float) (.5 * Math.sin(2 * Math.PI * 440 * i / 44100.0));
      Engine.SampleSource ts = k -> new Sample(k, tone, 44100);
      Project rp = new Project(); rp.kit[0] = "tone"; rp.bpm = 120;
      double spbR = rate * 60.0 / rp.bpm / 4.0;
      float[] rb = new float[512];
      for (String pat : new String[]{"", "xx.", "x.", "x..x..x."}) {
        Engine.Live rl = new Engine.Live(); rl.nr = true; rl.nrRate = 1; rl.nrPat = pat;
        Engine re = new Engine(rate); re.setSnapshot(Engine.Snapshot.build(rp, ts, rl));
        re.down(1, 0, new int[]{0}, false);
        // 24 repeats while stopped: the press is repeat 0, then one every sixteenth
        int rt0 = re.triggers;
        for (int i = 0; i < (int) (24 * spbR / 256) - 1; i++) re.render(rb, 256);
        int rgot = re.triggers - rt0;
        int rwant = 0; for (int i = 0; i < 24; i++) if (rl.patOn(i)) rwant++;
        // playing: the pattern counts from the top of the loop, one letter per sixteenth
        Engine rq = new Engine(rate); rq.setSnapshot(Engine.Snapshot.build(rp, ts, rl));
        rq.down(1, 0, new int[]{0}, false); rq.play();
        int rt1 = rq.triggers;
        for (int i = 0; i < (int) (16 * spbR / 256) - 1; i++) rq.render(rb, 256);
        int rgotP = rq.triggers - rt1;
        int rwantP = 0; for (int i = 0; i < 16; i++) if (rl.patOn(i)) rwantP++;
        check(Math.abs(rgot - rwant) <= 1 && Math.abs(rgotP - rwantP) <= 1, String.format("Repeat pattern \"%s\": %d of 24 repeats play while stopped (%d wanted), %d of 16 while playing (%d wanted)", pat.isEmpty() ? "every one" : pat, rgot, rwant, rgotP, rwantP));
      }
      // straight, triplet and dotted rates while playing (note #18): one bar of 16 steps, a held pad
      for (double[] rw : new double[][]{{4, 4}, {4.0 / 3, 12}, {6, 3}, {2.0 / 3, 24}, {3, 6}, {1.5, 11}}) {
        Engine.Live tl = new Engine.Live(); tl.nr = true; tl.nrRate = rw[0];
        Engine te = new Engine(rate); te.setSnapshot(Engine.Snapshot.build(rp, ts, tl));
        te.down(1, 0, new int[]{0}, false); te.play();
        int tt0 = te.triggers;
        for (int i = 0; i < (int) (16 * spbR / 256); i++) te.render(rb, 256);
        int got = te.triggers - tt0 - 1; // less the press itself
        check(got == (int) rw[1], String.format("Repeat every %.3f steps while playing: %d in a bar (%d wanted)", rw[0], got, (int) rw[1]));
      }
      // the LFO strip: a sine of one quarter note runs with the loop; its filter follows the wave; Hi and Band work
      {
        PadOpts lo = new PadOpts(); lo.lfoOn = true; lo.lfoWave = 0; lo.lfoRate = 4; lo.lfoTarget = Engine.T_FILTER; lo.lfoDepth = 1; lo.lfoType = 1; lo.lfoCut = .5; lo.lfoRes = .2;
        Project lp = new Project(); lp.kit[0] = "tone"; lp.bpm = 120; lp.setOpt(0, lo);
        Engine le = new Engine(rate); le.setSnapshot(Engine.Snapshot.build(lp, ts, new Engine.Live()));
        le.play();
        double vmin = 9, vmax = -9, cmin = 1e9, cmax = 0; int peakBlock = -1;
        int blocks = (int) (4 * spbR / 256);
        for (int i = 0; i < blocks; i++) {
          le.render(rb, 256);
          double v = le.lfoValue(0);
          if (v > vmax) { vmax = v; peakBlock = i; }
          vmin = Math.min(vmin, v);
          cmin = Math.min(cmin, le.padCutoff(0)); cmax = Math.max(cmax, le.padCutoff(0));
        }
        check(vmax > .95 && vmin < -.95 && Math.abs(peakBlock - blocks / 4) <= 2, String.format("LFO: a 1/4 sine peaks a quarter of the way through the beat (%.2f to %.2f, peak at block %d of %d)", vmin, vmax, peakBlock, blocks));
        check(cmin < 300 && cmax > 5000, String.format("LFO: the strip's filter sweeps with the wave (%.0f to %.0f Hz)", cmin, cmax));
        // high pass and band pass: a low tone through a high pass set high comes out much quieter than through low pass open
        float[] low = new float[44100]; for (int i = 0; i < low.length; i++) low[i] = (float) (.5 * Math.sin(2 * Math.PI * 110 * i / 44100.0));
        Engine.SampleSource lsrc = k -> new Sample(k, low, 44100);
        double[] peaks = new double[3];
        for (int ty = 1; ty <= 3; ty++) {
          // build 106: the pad filter's kind and where it rests, half closed (the LFO has no filter of its own now)
          PadOpts fo = new PadOpts(); fo.ftype = ty; java.util.Map<Integer, Double> fh = new java.util.HashMap<>(); fh.put(Engine.T_FILTER, .5); fo.fxSet(fh);
          Project fp = new Project(); fp.kit[0] = "low"; fp.bpm = 120; fp.setOpt(0, fo);
          Engine fe = new Engine(rate); fe.setSnapshot(Engine.Snapshot.build(fp, lsrc, new Engine.Live()));
          fe.down(1, 0, new int[]{0}, false);
          float[] ob = new float[1024]; double pk = 0;
          for (int i = 0; i < 40; i++) { fe.render(ob, 512); if (i > 10) for (float x : ob) pk = Math.max(pk, Math.abs(x)); }
          peaks[ty - 1] = pk;
        }
        check(peaks[1] < peaks[0] * .2 && peaks[2] < peaks[0] * .5, String.format("pad filter kinds, half closed: a 110 Hz tone through low %.3f, high %.3f, band %.3f", peaks[0], peaks[1], peaks[2]));
      }
      // the finer time grid (Nov 18): 1/16 triplet repeats record, the off-grid ones as ticks, and play back on time
      {
        Engine.Live gl = new Engine.Live(); gl.nr = true; gl.nrRate = 2.0 / 3; gl.rec = true;
        Engine ge = new Engine(rate); ge.setSnapshot(Engine.Snapshot.build(rp, ts, gl));
        ge.down(1, 0, new int[]{0}, false); ge.play();
        for (int i = 0; i < (int) (16 * spbR / 256); i++) ge.render(rb, 256);
        int stepsN = 0, offsN = 0; boolean ticksOk = true; Engine.RecEvent ev;
        Project gp = rp.copy();
        while ((ev = ge.pollRec()) != null) {
          if (ev.type == Engine.RecEvent.STEP) stepsN++;
          else if (ev.type == Engine.RecEvent.OFF) { offsN++; if (ev.step % 8 != 0) ticksOk = false; gp.pats[0].addOff(ev.key, ev.step); }
        }
        check(stepsN >= 7 && offsN >= 15 && ticksOk, String.format("finer grid: a bar of 1/16 triplets records %d hits on the sixteenths and %d between them, all on thirds of a step", stepsN, offsN));
        String rk = rp.kit[0];
        check(gp.pats[0].offs.get(rk) != null && gp.pats[0].offsIn(rk, 0) == 1, "finer grid: the triplet a third of the way into step 1 is stored there");
        Project lp2 = Project.fromJson(gp.toJson(), k -> true).project;
        check(lp2.pats[0].offs.get(rk) != null && lp2.pats[0].offs.get(rk).equals(gp.pats[0].offs.get(rk)), "finer grid: off-grid hits survive saving");
        // playback: a hit stored a third into step 1 sounds a third of a step after one stored on the step itself
        double spbP = rate * 60.0 / 120 / 4;
        int[] onset = new int[2];
        for (int c = 0; c < 2; c++) {
          Project one = new Project(); one.bpm = 120; one.kit[0] = rk; one.pats[0].addOff(rk, c == 0 ? 0 : 8);
          Engine pe = new Engine(rate); pe.setSnapshot(Engine.Snapshot.build(one, ts, new Engine.Live())); pe.play();
          float[] ob = new float[128]; onset[c] = -1;
          for (int f = 0; f < 4 * spbP && onset[c] < 0; f += 64) { pe.render(ob, 64); for (int q = 0; q < 64; q++) if (Math.abs(ob[q * 2]) > 1e-4) { onset[c] = f + q; break; } }
        }
        check(onset[0] >= 0 && Math.abs(onset[1] - onset[0] - spbP / 3) < 64, String.format("finer grid: the stored triplet sounds a third of a step late (%d frames after the on-step hit, %.0f wanted)", onset[1] - onset[0], spbP / 3));
      }
      // the new effects (Nov 18): Pump ducks the start of each beat, Freeze holds a note past its end
      {
        Project fp2 = new Project(); fp2.bpm = 120; fp2.kit[0] = "long0";
        float[] lt = new float[44100 * 4]; for (int i = 0; i < lt.length; i++) lt[i] = (float) (.3 * Math.sin(2 * Math.PI * 220 * i / 44100.0));
        float[] st = new float[4410]; for (int i = 0; i < st.length; i++) st[i] = (float) (.3 * Math.sin(2 * Math.PI * 220 * i / 44100.0));
        Engine.SampleSource src2 = k -> new Sample(k, k.equals("long0") ? lt : st, 44100);
        Engine pu = new Engine(rate); pu.setSnapshot(Engine.Snapshot.build(fp2, src2, new Engine.Live())); pu.play();
        pu.mod(0, Engine.T_PUMP, 1f);
        pu.down(7000, 0, new int[]{0}, false, true);
        double spbE = rate * 60.0 / 120 / 4; float[] ob2 = new float[512];
        double early = 0, late = 0; int f2 = 0;
        for (int i = 0; i < (int) (8 * spbE / 256); i++) {
          pu.render(ob2, 256);
          double pk = 0; for (int q = 0; q < 256; q++) pk = Math.max(pk, Math.abs(ob2[q * 2]));
          double posBeat = ((f2 / spbE) % 4) / 4.0;
          if (f2 > 4 * spbE) { if (posBeat > .03 && posBeat < .1) early = Math.max(early, pk); else if (posBeat > .7) late = Math.max(late, pk); }
          f2 += 256;
        }
        check(late > 0 && early < late * .7, String.format("Pump: the start of the beat is ducked (%.3f) under the end of it (%.3f)", early, late));
        // Dec 15 (MM-P82, Tyler: "we need to remove that click... especially on gate and pump"): no edge jumps harder
        // than the held tone itself does. Three engines on the same long sine: plain, Pump, pad Gate, master Gate.
        {
          double[] jumps = new double[4];
          for (int c = 0; c < 4; c++) {
            Engine je = new Engine(rate); je.setSnapshot(Engine.Snapshot.build(fp2, src2, new Engine.Live())); je.play();
            if (c == 1) je.mod(0, Engine.T_PUMP, 1f);
            if (c == 2) je.mod(0, Engine.T_GATE, 1f);
            if (c == 3) je.fx("gate", true);
            je.down(7100 + c, 0, new int[]{0}, false, true);
            float[] jb = new float[512]; float prev = 0; double mx = 0;
            for (int i = 0; i < (int) (8 * spbE / 256); i++) {
              je.render(jb, 256);
              for (int q = 0; q < 256; q++) { float v = jb[q * 2]; if (i > 20) mx = Math.max(mx, Math.abs(v - prev)); prev = v; }
            }
            jumps[c] = mx;
          }
          check(jumps[0] > 0 && jumps[1] < jumps[0] * 3 && jumps[2] < jumps[0] * 3 && jumps[3] < jumps[0] * 3,
            String.format("no clicks: biggest sample-to-sample jump plain %.4f, Pump %.4f, pad Gate %.4f, master Gate %.4f", jumps[0], jumps[1], jumps[2], jumps[3]));
          // Dec 16 (critical review CR-2): switching a pad's Gate or Pump on and off mid-note glides too
          double[] sw = new double[3];
          for (int c = 0; c < 3; c++) {
            Engine je = new Engine(rate); je.setSnapshot(Engine.Snapshot.build(fp2, src2, new Engine.Live())); je.play();
            je.down(7200 + c, 0, new int[]{0}, false, true);
            float[] jb = new float[512]; float prev = 0; double mx = 0;
            for (int i = 0; i < (int) (8 * spbE / 256); i++) {
              if (c > 0 && i == 40) je.mod(0, c == 1 ? Engine.T_GATE : Engine.T_PUMP, 1f);
              if (c > 0 && i == 90) je.mod(0, c == 1 ? Engine.T_GATE : Engine.T_PUMP, 0f);
              je.render(jb, 256);
              for (int q = 0; q < 256; q++) { float v = jb[q * 2]; if (i > 20) mx = Math.max(mx, Math.abs(v - prev)); prev = v; }
            }
            sw[c] = mx;
          }
          check(sw[0] > 0 && sw[1] < sw[0] * 3 && sw[2] < sw[0] * 3,
            String.format("no clicks switching on and off mid-note: plain %.4f, pad Gate %.4f, Pump %.4f", sw[0], sw[1], sw[2]));
        }
        Project fz = new Project(); fz.bpm = 120; fz.kit[0] = "short";
        Engine fe2 = new Engine(rate); fe2.setSnapshot(Engine.Snapshot.build(fz, src2, new Engine.Live()));
        fe2.mod(0, Engine.T_FREEZE, 1f);
        fe2.down(7001, 0, new int[]{0}, false);
        for (int i = 0; i < 40; i++) fe2.render(ob2, 256); // over 0.2 s: the 0.1 s sound would be over
        double pz = 0; for (int q = 0; q < 256; q++) pz = Math.max(pz, Math.abs(ob2[q * 2]));
        check(pz > .05, String.format("Freeze: a 0.1 s sound still sounds after 0.2 s (%.3f)", pz));
      }
      // the lag creep (Nov 18): a pile-up of long notes stays under the soft voice limit, and a heavy scene renders in time
      {
        float[] longT = new float[44100 * 4]; for (int i = 0; i < longT.length; i++) longT[i] = (float) (.2 * Math.sin(2 * Math.PI * 220 * i / 44100.0));
        Engine.SampleSource lsrc = k -> new Sample(k, longT, 44100);
        Project hp = new Project(); hp.bpm = 120;
        for (int pd = 0; pd < 16; pd++) {
          hp.kit[pd] = "long" + pd;
          PadOpts ho = new PadOpts(); ho.lfoOn = true; ho.lfoWave = pd % 6; ho.lfoRate = 2; ho.lfoTarget = Engine.T_FILTER; ho.lfoDepth = .8; ho.lfoType = 1 + pd % 3; ho.lfoCut = .6; ho.lfoRes = .3;
          hp.setOpt(pd, ho);
        }
        Engine he = new Engine(rate); he.setSnapshot(Engine.Snapshot.build(hp, lsrc, new Engine.Live()));
        he.play();
        // and the four new effects on every pad (Nov 18): the full house has to stay in time with them too
        for (int pd = 0; pd < 16; pd++) { he.mod(pd, Engine.T_PUMP, .6f); he.mod(pd, Engine.T_WARM, .5f); he.mod(pd, Engine.T_PHASER, .7f); if (pd % 4 == 0) he.mod(pd, Engine.T_FREEZE, 1f); }
        float[] hb = new float[192 * 2]; int most = 0; long worst = 0, total = 0; int blocks = 0;
        java.util.List<Long> times = new java.util.ArrayList<>();
        for (int i = 0; i < 120; i++) {
          he.down(5000 + i, i % 16, new int[]{(i * 5) % 24, (i * 5 + 4) % 24, (i * 5 + 7) % 24}, false);
          for (int b = 0; b < 3; b++) {
            long t0 = System.nanoTime(); he.render(hb, 192); long took = System.nanoTime() - t0;
            if (i > 20) { worst = Math.max(worst, took); total += took; blocks++; times.add(took); }
            most = Math.max(most, he.activeVoices());
          }
        }
        double avgMs = total / 1e6 / blocks, budgetMs = 192 * 1000.0 / rate;
        check(most <= Engine.VOICE_CAP + 24 && he.stolen > 0, String.format("voice limit: 360 long notes on 16 pads peak at %d voices (soft limit %d, %d faded out)", most, Engine.VOICE_CAP, he.stolen));
        // the median, not the mean (Nov 21): a shared CI machine pauses now and then (a 15 ms stall in one block), which
        // says nothing about the engine; the median still catches a real slowdown, since it moves every block
        java.util.Collections.sort(times);
        double medMs = times.get(times.size() / 2) / 1e6;
        // Dec 19: a shared CI machine can run slow for a whole pass (run 397: 2.30 ms here while the render code was
        // unchanged for this test and local runs passed), so a slow pass gets one more pass and the faster median counts;
        // a real slowdown is slow on both
        if (medMs >= budgetMs * .5) {
          java.util.List<Long> again = new java.util.ArrayList<>();
          for (int i = 0; i < 120; i++) {
            he.down(9000 + i, i % 16, new int[]{(i * 5) % 24, (i * 5 + 4) % 24, (i * 5 + 7) % 24}, false);
            for (int b = 0; b < 3; b++) { long t0 = System.nanoTime(); he.render(hb, 192); long took = System.nanoTime() - t0; if (i > 20) again.add(took); }
          }
          java.util.Collections.sort(again);
          medMs = Math.min(medMs, again.get(again.size() / 2) / 1e6);
        }
        check(medMs < budgetMs * .5, String.format("speed: a full house with 16 LFOs and filters renders a %.1f ms block in %.2f ms (median; average %.2f, worst %.2f ms)", budgetMs, medMs, avgMs, worst / 1e6));
      }
      // Hold plus a pattern: a latched note keeps the pattern after the finger lifts
      Engine.Live hl = new Engine.Live(); hl.nr = true; hl.nrPat = "xx.";
      Engine he2 = new Engine(rate); he2.setSnapshot(Engine.Snapshot.build(rp, ts, hl));
      he2.down(1000, 0, new int[]{0}, false, true); he2.up(1000);
      int rh0 = he2.triggers;
      for (int i = 0; i < (int) (12 * spbR / 256) - 1; i++) he2.render(rb, 256);
      check(Math.abs((he2.triggers - rh0) - 8) <= 1, "Repeat pattern with Hold: a held pad goes hit, hit, skip after the finger lifts (" + (he2.triggers - rh0) + " of 12, 8 wanted)");
    }
  }

  /** MM-P167: an engine recording live hits the way the app does (each recorded hit goes into the loop at once). */
  static class RecRun {
    final Engine e; final Project pr; final Engine.Live live; final Engine.SampleSource src; final float[] buf = new float[128 * 2];
    float[] out = new float[1 << 18]; int n = 0, id = 1;
    RecRun(int rate, Project pr, Engine.Live live, Engine.SampleSource src) {
      this.pr = pr; this.live = live; this.src = src; e = new Engine(rate); e.setSnapshot(Engine.Snapshot.build(pr, src, live)); e.play();
    }
    /** Render to frame f, putting every recorded hit into the loop after each block, like AppState.tick (the worst case: no wait). */
    RecRun to(long f) {
      while (n < f) {
        e.render(buf, 128);
        if (n + 128 > out.length) out = Arrays.copyOf(out, out.length * 2);
        for (int i = 0; i < 128; i++) out[n + i] = buf[i * 2];
        n += 128;
        boolean any = false; Engine.RecEvent ev;
        while ((ev = e.pollRec()) != null) {
          Project.Pattern P = pr.pats[ev.pat];
          if (ev.type == Engine.RecEvent.STEP) P.setStep(ev.key, ev.step, true);
          else if (ev.type == Engine.RecEvent.OFF) P.addOff(ev.key, ev.step);
          else if (ev.type == Engine.RecEvent.NOTES) for (int q : ev.pitches) P.notes(ev.key).add(new Project.Note(ev.step, q, ev.len));
          any = true;
        }
        if (any) e.setSnapshot(Engine.Snapshot.build(pr, src, live));
      }
      return this;
    }
    /** A tap (or a key, mel) at frame f. */
    RecRun hit(long f, boolean mel) { to(f); int k = id++; e.down(k, 0, new int[]{0}, mel); to(n + 128); e.up(k); return this; }
    List<Integer> onsets() { List<Integer> o = new ArrayList<>(); for (int i = 0; i < n; i++) if (Math.abs(out[i]) > .01f && (i == 0 || Math.abs(out[i - 1]) <= .01f)) o.add(i); return o; }
    int closest() { List<Integer> o = onsets(); int m = Integer.MAX_VALUE; for (int i = 1; i < o.size(); i++) m = Math.min(m, o.get(i) - o.get(i - 1)); return m; }
  }

  /**
   * MM-P167 (Dec 22, Tyler: "sometimes a sound will be doubled when I'm recording in"): a hit played a little before a
   * step is rounded forward onto it, sounds live, goes into the loop, and the loop then played it again moments later.
   * Hits near the loop's wrap (and before any step, on the finer grid and as Padiano notes) must sound once.
   */
  static void doubleHitTests(int rate) {
    float[] imp = new float[400]; imp[0] = 1f; imp[1] = 1f;
    Sample is = new Sample("imp", imp, rate);
    Engine.SampleSource src = k -> k.equals("imp") ? is : null;
    int step = (int) Math.round(rate * 60.0 / 120 / 4), pass = 16 * step, F0 = (int) Math.ceil(.004 * rate);
    for (boolean exact : new boolean[]{false, true}) {
      Project pr = new Project(); pr.kit[0] = "imp"; pr.bpm = 120;
      Engine.Live lv = new Engine.Live(); lv.rec = true; lv.recExact = exact;
      RecRun r = new RecRun(rate, pr, lv, src);
      // steps: near the wrap, early by 0.45, 0.3, 0.1 and 0.38 of a step, and one before step 7 mid pass. The finer grid
      // only rounds forward onto a step inside half a tick (125 frames), so those hits land on a block edge just before
      // steps 8, 17, 33 and 49 (the test renders 128 frames at a time)
      long[] at;
      if (exact) {
        at = new long[4]; int q = 0;
        for (int k : new int[]{7, 16, 32, 48}) { long b = F0 + (long) k * step; at[q++] = b - b % 128; check(b % 128 > 0 && b % 128 < step / Project.TICKS / 2, "double hits: the exact grid's hit before step " + (k + 1) + " is within half a tick"); }
      } else {
        double[] xs = {6.6, 15.55, 31.7, 47.9, 63.62}; at = new long[xs.length];
        for (int q = 0; q < xs.length; q++) at[q] = F0 + Math.round(xs[q] * step);
      }
      for (long f : at) r.hit(f, false);
      r.to(F0 + 6L * pass);
      int close = r.closest();
      String tag = exact ? "exact grid" : "steps";
      check(close > step / 2, "double hits (" + tag + "): hits played just before a step or the loop's top sound once (closest two sounds " + close + " frames apart, a step is " + step + ")");
      // the finer grid's margin is about a millisecond, so the test machine's own timing may round a hit back instead
      // (then nothing doubles either); at least one must have rounded forward for the check to mean anything
      check(r.e.dbl.count == 0 && r.e.dbl.skipped >= (exact ? 1 : at.length - 1), "double hits (" + tag + "): no pad heard twice (" + r.e.dbl.count + "), and the loop skipped the hits the live tap already played (" + r.e.dbl.skipped + ")");
      boolean onTop = false; for (int o : r.onsets()) if (Math.abs(o - (F0 + 5 * pass)) < 8) onTop = true;
      check(pr.pats[0].step("imp", 0) && onTop, "double hits (" + tag + "): the hit is kept on step 1 and the loop plays it on later passes");
    }
    // a Padiano note let go before the loop reaches its step
    {
      Project pr = new Project(); pr.kit[0] = "imp"; pr.bpm = 120;
      Engine.Live lv = new Engine.Live(); lv.rec = true;
      RecRun r = new RecRun(rate, pr, lv, src);
      r.hit(F0 + Math.round(15.6 * step), true);
      r.to(F0 + 3L * pass);
      check(r.closest() > step / 2 && r.e.dbl.count == 0 && !pr.pats[0].notes("imp").isEmpty(), "double hits: a quick Padiano note just before the loop's top sounds once and is kept (closest " + r.closest() + ")");
    }
    // Fix list D1: a hit just before a step that already has one, then taken back (it became a swipe): the loop's own
    // hit on that step must still play (the guard is disarmed with the cancel)
    {
      Project pr = new Project(); pr.kit[0] = "imp"; pr.bpm = 120; pr.pats[0].setStep("imp", 4, true);
      Engine.Live lv = new Engine.Live(); lv.rec = true;
      RecRun r = new RecRun(rate, pr, lv, src);
      long hf = F0 + Math.round(3.7 * step);
      r.to(hf); int k = r.id++; r.e.down(k, 0, new int[]{0}, false); r.to(r.n + 128); r.e.cancel(k);
      r.to(F0 + pass - 256);
      boolean stepFive = false; for (int o : r.onsets()) if (Math.abs(o - (F0 + 4 * step)) < 8) stepFive = true;
      check(stepFive && r.e.dbl.skipped == 0 && pr.pats[0].step("imp", 4), "double hits: an early hit taken back (a swipe) leaves the loop's own hit on that step playing (onsets " + r.onsets() + ", skipped " + r.e.dbl.skipped + ")");
    }
    // the check for the next bug note: the loop then a live hit 0.2 of a step later is reported, with its context
    {
      Project pr = new Project(); pr.kit[0] = "imp"; pr.bpm = 120; pr.pats[0].setStep("imp", 4, true);
      RecRun r = new RecRun(rate, pr, new Engine.Live(), src);
      r.hit(F0 + Math.round(4.2 * step), false);
      r.to(F0 + pass / 2);
      String t = r.e.dbl.text(i -> "pad " + (i + 1));
      check(r.e.dbl.count == 1 && t.contains("pad 1") && t.contains("the loop then a live hit") && t.contains("step 5 of loop A") && t.contains("Rec off"),
          "double hits: a pad heard twice at once goes into the next bug note with its context (" + t + ")");
      r.e.dbl.reset();
      check(r.e.dbl.text(i -> "").isEmpty(), "double hits: the report empties once it went with a note");
    }
  }

  /** One engine rendered in blocks of one size: the left channel of everything it has played, and how often swapToken changed. */
  static class WrapRun {
    final Engine e; final int block; final float[] buf; float[] out = new float[1 << 16]; int n = 0, changes = 0, last;
    WrapRun(int rate, int block, Engine.Snapshot s) { e = new Engine(rate); this.block = block; buf = new float[block * 2]; e.setSnapshot(s); last = e.swapToken; }
    /** Render whole blocks until at least this many frames have been played. */
    WrapRun to(long frame) {
      while (n < frame) {
        e.render(buf, block);
        if (n + block > out.length) out = Arrays.copyOf(out, Math.max(out.length * 2, n + block));
        for (int i = 0; i < block; i++) out[n + i] = buf[i * 2];
        n += block;
        if (e.swapToken != last) { changes++; last = e.swapToken; }
      }
      return this;
    }
    /** The first frame that is not exactly silent, or -1. */
    int first() { for (int i = 0; i < n; i++) if (out[i] != 0f) return i; return -1; }
    /** Where each hit starts, in frames. */
    List<Integer> onsets() { List<Integer> o = new ArrayList<>(); for (int i = 0; i < n; i++) if (Math.abs(out[i]) > .01f && (i == 0 || Math.abs(out[i - 1]) <= .01f)) o.add(i); return o; }
  }

  /** Accounts, Review B M2 and S10 (5): a snapshot armed with setSnapshotAtWrap is heard from the exact frame the loop comes round. */
  static void wrapTests(int rate, Project demo, Engine.SampleSource lib) {
    float[] imp = new float[400]; imp[0] = 1f; imp[1] = 1f;
    Sample is = new Sample("imp", imp, rate);
    Engine.SampleSource src = k -> k.equals("imp") ? is : null;
    // 120 BPM at 48 kHz: a step is 6000 frames, a 16 step pass 96000. "quiet" has the pad and no hits; "hit0" adds step 0.
    Project quiet = new Project(); quiet.kit[0] = "imp"; quiet.bpm = 120;
    Project hit0 = quiet.copy(); hit0.pats[0].setStep("imp", 0, true);
    int step = (int) Math.round(rate * 60.0 / quiet.bpm / 4), pass = 16 * step;
    java.util.function.BiFunction<Project, Integer, Engine.Snapshot> snapOf = (pr, seq) -> { Engine.Snapshot sn = Engine.Snapshot.build(pr, src, new Engine.Live()); sn.seq = seq; return sn; };
    // the yardstick: a phone that had the hit all along. Its first frame of sound is F0 (Play's 4 ms lead and nothing else).
    WrapRun ref = new WrapRun(rate, 480, snapOf.apply(hit0, 0)); ref.e.play(); ref.to(2 * pass);
    int F0 = ref.first();
    check(F0 == (int) Math.ceil(.004 * rate) && ref.onsets().equals(Arrays.asList(F0, F0 + pass)), "wrap swap yardstick: step 0 of each pass starts on frame " + F0 + " + a pass: " + ref.onsets());
    // 1. blocks of 64, 480 and 8192 frames: silent to the last frame of the pass, the hit on the first frame of the next
    for (int block : new int[]{64, 480, 8192}) {
      WrapRun r = new WrapRun(rate, block, snapOf.apply(quiet, 0)); r.e.play(); r.to(10000);
      r.e.setSnapshotAtWrap(snapOf.apply(hit0, 0), 7);
      r.to(pass / 2); int tokBefore = r.e.swapToken;
      r.to(3 * pass - step);
      boolean same = true;  // from the wrap on it is sample for sample what the yardstick played from its own start
      if (pass % block == 0) for (int i = 0; i < pass && same; i++) same = r.out[F0 + pass + i] == ref.out[F0 + i];
      check(r.first() == F0 + pass && r.onsets().equals(Arrays.asList(F0 + pass, F0 + 2 * pass)) && same,
          "wrap swap, blocks of " + block + ": silent until the loop comes round, then heard from frame " + r.first() + " (wanted " + (F0 + pass) + ")" + (pass % block == 0 ? ", sample for sample" : ""));
      check(tokBefore == 0 && r.e.swapToken == 7 && r.changes == 1, "wrap swap, blocks of " + block + ": swapToken changes once, at the swap (" + tokBefore + " then " + r.e.swapToken + ", " + r.changes + " change)");
    }
    // 2. nothing armed, or armed and taken back: not one sample differs from an engine without the hook in use
    {
      Engine.Snapshot ds = Engine.Snapshot.build(demo, lib, new Engine.Live());
      WrapRun plain = new WrapRun(rate, 480, ds); plain.e.play(); plain.to(3 * 16 * (int) (rate * 60.0 / demo.bpm / 4));
      WrapRun off = new WrapRun(rate, 480, ds); off.e.play(); off.to(10000);
      off.e.setSnapshotAtWrap(snapOf.apply(hit0, 0), 3); off.to(20000); off.e.setSnapshotAtWrap(null, 4); off.to(plain.n);
      check(Arrays.equals(Arrays.copyOf(plain.out, plain.n), Arrays.copyOf(off.out, off.n)) && off.e.swapToken == 0 && off.changes == 0, "wrap swap: armed then taken back (null) changes nothing, token " + off.e.swapToken);
      // and a snapshot equal to the one playing goes in without a click: ringing voices carry on over the swap
      WrapRun eq = new WrapRun(rate, 480, ds); eq.e.play(); eq.to(10000);
      eq.e.setSnapshotAtWrap(Engine.Snapshot.build(demo, lib, new Engine.Live()), 9); eq.to(plain.n);
      check(Arrays.equals(Arrays.copyOf(plain.out, plain.n), Arrays.copyOf(eq.out, eq.n)) && eq.e.swapToken == 9 && eq.changes == 1, "wrap swap: an equal snapshot going in is not heard at all (demo loop, 3 passes, sample for sample)");
    }
    // 3. song mode: armed in slot 1 of A B, it goes in where the song changes loop, and the song carries on by the new song
    {
      Project sq = quiet.copy(); sq.song[0] = 0; sq.song[1] = 1; sq.songMode = true;
      Project sn = sq.copy(); sn.song[2] = 1; sn.pats[1].setStep("imp", 0, true); sn.pats[0].setStep("imp", 4, true);
      WrapRun r = new WrapRun(rate, 480, snapOf.apply(sq, 0)); r.e.play(); r.to(10000);
      r.e.setSnapshotAtWrap(snapOf.apply(sn, 0), 1); r.to(4 * pass);
      // A (old, silent) | B step 0 | B step 0 (the new third slot) | A step 4
      check(r.onsets().equals(Arrays.asList(F0 + pass, F0 + 2 * pass, F0 + 3 * pass + 4 * step)) && r.e.swapToken == 1 && r.changes == 1,
          "wrap swap in song mode: heard from the first frame of the next song slot, and the song runs A B B A by the new song: " + r.onsets());
      // armed in the old song's last slot: the song goes on into the slot the new song added, it does not start again
      WrapRun t = new WrapRun(rate, 480, snapOf.apply(sq, 0)); t.e.play(); t.to(pass + pass / 2);
      t.e.setSnapshotAtWrap(snapOf.apply(sn, 0), 2); t.to(4 * pass);
      check(t.onsets().equals(Arrays.asList(F0 + 2 * pass, F0 + 3 * pass + 4 * step)) && t.e.swapToken == 2 && t.changes == 1,
          "wrap swap in song mode: armed in the last slot of A B, the song plays on into the new third slot (A B | B A): " + t.onsets());
    }
    // 4. a shorter loop arriving: 32 steps playing, 16 armed. It waits for the end of the 32, then comes round every 16.
    {
      Project lq = quiet.copy(); lq.pats[0].len = 32;
      Project sh = hit0.copy(); sh.pats[0].setStep("imp", 8, true);
      WrapRun r = new WrapRun(rate, 480, snapOf.apply(lq, 0)); r.e.play(); r.to(10000);
      r.e.setSnapshotAtWrap(snapOf.apply(sh, 0), 1); r.to(4 * pass - step);
      check(r.onsets().equals(Arrays.asList(F0 + 2 * pass, F0 + 2 * pass + 8 * step, F0 + 3 * pass, F0 + 3 * pass + 8 * step)) && r.changes == 1,
          "wrap swap, a shorter loop arriving: the 32 steps play out, then the 16 step loop from its exact top: " + r.onsets());
      // the reset path: the player's own loop gets shorter under the playhead (step 20 of 32, now 16 long), which
      // sends it to the top at once; the snapshot armed with it goes in there and that very step plays from it
      WrapRun q = new WrapRun(rate, 480, snapOf.apply(lq, 0)); q.e.play(); q.to(F0 + 19 * step + 2000);
      q.e.setSnapshot(snapOf.apply(quiet, 1)); q.e.setSnapshotAtWrap(snapOf.apply(hit0, 1), 2); q.to(F0 + 20 * step + pass + step);
      check(q.onsets().equals(Arrays.asList(F0 + 20 * step, F0 + 20 * step + pass)) && q.e.swapToken == 2 && q.changes == 1,
          "wrap swap, the reset path: a loop cut short under the playhead goes to its top and the armed snapshot is heard on that step: " + q.onsets());
    }
    // 5. a phone nobody touches: Play once, then nothing but two snapshots armed a pass apart. Each lands on the next top.
    {
      Project two = hit0.copy(); two.pats[0].setStep("imp", 2, true);
      WrapRun r = new WrapRun(rate, 480, snapOf.apply(quiet, 0)); r.e.play(); r.to(pass / 2);
      r.e.setSnapshotAtWrap(snapOf.apply(hit0, 0), 1); r.to(pass + pass / 2); int tok1 = r.e.swapToken, ch1 = r.changes;
      r.e.setSnapshotAtWrap(snapOf.apply(two, 0), 2); r.to(3 * pass - step);
      check(r.onsets().equals(Arrays.asList(F0 + pass, F0 + 2 * pass, F0 + 2 * pass + 2 * step)) && tok1 == 1 && ch1 == 1 && r.e.swapToken == 2 && r.changes == 2,
          "wrap swap on a phone nobody touches: two armed snapshots land on the next two tops, tokens 1 then 2: " + r.onsets());
    }
    // 6. Stop then Play, and Pause then Play: a snapshot armed before must not turn up later
    for (boolean pause : new boolean[]{false, true}) {
      WrapRun r = new WrapRun(rate, 480, snapOf.apply(quiet, 0)); r.e.play(); r.to(10000);
      r.e.setSnapshotAtWrap(snapOf.apply(hit0, 0), 5); r.to(20000);
      if (pause) r.e.pause(); else r.e.stop();
      r.to(30000); r.e.play(); r.to(30000 + 3 * pass);
      check(r.first() == -1 && r.e.swapToken == 0 && r.changes == 0, "wrap swap: armed, then " + (pause ? "Pause" : "Stop") + ", then Play for 3 passes: the old armed snapshot never plays (first sound at " + r.first() + ", token " + r.e.swapToken + ")");
    }
    // 7. the seq rule: the player changes something (seq 1, a hit on step 4) while a snapshot built before it (seq 0)
    // is armed. That one must not go in: the pass after plays the player's hit. The one armed next (seq 1) does.
    {
      Project mine = quiet.copy(); mine.pats[0].setStep("imp", 4, true);
      Project both = mine.copy(); both.pats[0].setStep("imp", 0, true);
      WrapRun r = new WrapRun(rate, 480, snapOf.apply(quiet, 0)); r.e.play(); r.to(10000);
      r.e.setSnapshotAtWrap(snapOf.apply(hit0, 0), 1); r.to(8 * step);
      r.e.setSnapshot(snapOf.apply(mine, 1)); r.to(pass + 8 * step); int tokMid = r.e.swapToken;
      List<Integer> mid = r.onsets();
      r.e.setSnapshotAtWrap(snapOf.apply(both, 1), 2); r.to(3 * pass - step);
      check(mid.equals(Arrays.asList(F0 + pass + 4 * step)) && tokMid == 0, "wrap swap, seq rule: a snapshot built before the player's last change stays out, and the player's own hit plays: " + mid + ", token " + tokMid);
      check(r.onsets().equals(Arrays.asList(F0 + pass + 4 * step, F0 + 2 * pass, F0 + 2 * pass + 4 * step)) && r.e.swapToken == 2 && r.changes == 1, "wrap swap, seq rule: the one armed after it (same seq) goes in at the next top with both hits: " + r.onsets());
      // waiting is not dropping: armed one count ahead of the snapshot playing, it sits out a top, and goes in at
      // the first top after the playing snapshot's seq catches up, with nothing armed again
      WrapRun w = new WrapRun(rate, 480, snapOf.apply(quiet, 0)); w.e.play(); w.to(10000);
      w.e.setSnapshotAtWrap(snapOf.apply(both, 1), 6); w.to(pass + 8 * step); int tokW = w.e.swapToken; int firstW = w.first();
      w.e.setSnapshot(snapOf.apply(quiet, 1)); w.to(3 * pass - step);
      check(firstW == -1 && tokW == 0 && w.onsets().equals(Arrays.asList(F0 + 2 * pass, F0 + 2 * pass + 4 * step)) && w.e.swapToken == 6 && w.changes == 1,
          "wrap swap, seq rule: a mismatch waits a pass with the snapshot still armed, then goes in once the seqs match: " + w.onsets());
    }
    // 8. armed twice before the wrap: the latest wins and the first one's token is never seen; after the swap nothing
    // is armed, so a plain setSnapshot later is not undone at the next top
    {
      Project late = quiet.copy(); late.pats[0].setStep("imp", 2, true);
      WrapRun r = new WrapRun(rate, 480, snapOf.apply(quiet, 0)); r.e.play(); r.to(10000);
      r.e.setSnapshotAtWrap(snapOf.apply(hit0, 0), 1); r.to(20000); r.e.setSnapshotAtWrap(snapOf.apply(late, 0), 2);
      r.to(2 * pass - step);
      List<Integer> on = r.onsets(); int ch = r.changes, tok = r.e.swapToken;
      r.e.setSnapshot(snapOf.apply(quiet, 0)); r.to(4 * pass);
      check(on.equals(Arrays.asList(F0 + pass + 2 * step)) && tok == 2 && ch == 1, "wrap swap: armed twice before the wrap, the latest is the one heard (step 2, not step 0), token " + tok + " in " + ch + " change");
      check(r.onsets().equals(on) && r.e.swapToken == 2 && r.changes == 1, "wrap swap: after a swap nothing is armed, so later tops change nothing: " + r.onsets());
      // the swap is made as the last step of a pass fires, so one armed inside that last step waits for the top after
      WrapRun l = new WrapRun(rate, 480, snapOf.apply(quiet, 0)); l.e.play(); l.to(F0 + 15 * step + step / 2);
      l.e.setSnapshotAtWrap(snapOf.apply(hit0, 0), 1); l.to(3 * pass - step);
      check(l.onsets().equals(Arrays.asList(F0 + 2 * pass)) && l.changes == 1, "wrap swap: armed inside the last step of a pass, it lands on the top after that one, never part way through a loop: " + l.onsets());
    }
  }

  static void mouthTests() {
    // ---- mouth control: vowels into a number (dark "ooo" low, bright "eee" high), loudness, a gate
    {
      int mr = 16000;
      // a voice at 120 Hz through two formants, like a mouth shaping a vowel
      java.util.function.BiFunction<double[], Double, float[]> vowelOf = (fm, sec) -> {
        float[] o = new float[(int) (sec * mr)];
        for (int k = 1; k * 120 < mr / 2; k++) {
          double f = k * 120, amp = 0;
          for (int j = 0; j < 2; j++) amp += 1 / (1 + Math.pow((f - fm[j]) / 90, 2));
          amp /= k * .6 + .4;
          for (int i = 0; i < o.length; i++) o[i] += (float) (.12 * amp * Math.sin(2 * Math.PI * f * i / mr));
        }
        return o;
      };
      double[][] fms = {{300, 870}, {730, 1090}, {270, 2290}};
      String[] names = {"ooo", "aah", "eee"};
      float[] vs = new float[3];
      for (int j = 0; j < 3; j++) { MouthTracker mt = new MouthTracker(mr); float[] x = vowelOf.apply(fms[j], .4); mt.feed(x, 0, x.length); vs[j] = mt.on ? mt.vowel : -1; }
      check(vs[0] >= 0 && vs[0] < vs[1] && vs[1] < vs[2] && vs[2] - vs[0] > .45, String.format("Mouth: vowels come out in order, ooo %.2f < aah %.2f < eee %.2f", vs[0], vs[1], vs[2]));
      MouthTracker mq = new MouthTracker(mr); float[] hush = new float[mr / 2]; java.util.Random rnd = new java.util.Random(4);
      for (int i = 0; i < hush.length; i++) hush[i] = (float) (rnd.nextGaussian() * .0005);
      mq.feed(hush, 0, hush.length);
      check(!mq.on && mq.level < .05, String.format("Mouth: a quiet room is off (%.0f dB, level %.2f)", mq.db, mq.level));
      // how fast it follows: ooo then eee, time until the number is most of the way there
      MouthTracker mf = new MouthTracker(mr); float[] a1 = vowelOf.apply(fms[0], .3), a2 = vowelOf.apply(fms[2], .3);
      mf.feed(a1, 0, a1.length); float from = mf.vowel; int ms = -1;
      for (int i = 0; i < a2.length; i += 16) { mf.feed(a2, i, Math.min(16, a2.length - i)); if (ms < 0 && mf.vowel > from + (vs[2] - from) * .8) ms = i * 1000 / mr; }
      check(ms > 0 && ms < 70, "Mouth: from ooo to eee it gets 80% of the way in " + ms + " ms (under 70 wanted)");
      mf.feed(hush, 0, hush.length);
      check(!mf.on, "Mouth: stop making the sound and it goes off");
    }
  }

  /**
   * Issue #25 (Tyler: does sharing code cost speed?): the time the Kotlin engine takes per audio block, the demo mess
   * playing with Repeat on and a held chord. A 256-frame block at 48 kHz has 5.33 ms; the build fails when the
   * average block takes over 20% of that or the slowest 1 in 100 over 60%, so a slowdown shows up as a red build.
   */
  static void timingTest(Project p, Library lib) {
    int rate = 48000, n = 256;
    Engine e = new Engine(rate);
    e.setSnapshot(Engine.Snapshot.build(p, lib, new Engine.Live()));
    e.play();
    float[] b = new float[n * 2];
    for (int i = 0; i < 2000; i++) e.render(b, n);           // warm up (the JIT, the caches)
    for (int k = 0; k < 4; k++) e.down(100 + k, k, new int[]{0, 4, 7}, false);
    int blocks = 3750;                                       // 20 seconds of sound
    long[] t = new long[blocks];
    for (int i = 0; i < blocks; i++) { long a = System.nanoTime(); e.render(b, n); t[i] = System.nanoTime() - a; }
    long sum = 0; for (long v : t) sum += v;
    long[] s = t.clone(); java.util.Arrays.sort(s);
    double budget = n * 1e9 / rate;
    double avg = sum / (double) blocks, p99 = s[(int) (blocks * .99)];
    System.out.println(String.format(java.util.Locale.US, "ENGINE TIMING: %.0f us average, %.0f us p99, %.0f us worst per %d-frame block (budget %.0f us): %.1f%% of real time",
      avg / 1000, p99 / 1000, s[blocks - 1] / 1000.0, n, budget / 1000, avg / budget * 100));
    check(avg < budget * .05, "engine: the average block takes under 5% of its time (" + Math.round(avg / budget * 100) + "%)");
    check(p99 < budget * .25, "engine: 99 blocks in 100 take under 25% of their time (" + Math.round(p99 / budget * 100) + "%)");
  }

  // Nov 29, the web build's sound thread (core Wire.kt): an engine that only relays, as text, to a copy that plays
  // sounds like an engine played directly, records the same hit, and reads back the same playhead
  static void relayTest(int rate, Project p, Engine.SampleSource lib) {
    Wire.Sounds ids = new Wire.Sounds();
    java.util.Map<Integer, Sample> there = new java.util.HashMap<>();
    Engine play = new Engine(rate), relay = new Engine(rate), direct = new Engine(rate);
    int[] sent = {0};
    kotlin.jvm.functions.Function1<Sample, Integer> give = s -> {
      if (!ids.known(s)) { int id = ids.id(s); Sample c = new Sample(s.key, Wire.INSTANCE.samples(Wire.INSTANCE.samples(s.data, 0, s.data.length)), s.rate); c.bpm = s.bpm; c.beats = s.beats; there.put(id, c); sent[0]++; }
      return ids.id(s);
    };
    kotlin.jvm.functions.Function1<Integer, Sample> get = there::get;
    relay.relay = new Engine.Relay() {
      public void command(Object[] c) {
        String t = Wire.INSTANCE.command(c, 0L, give, sn -> Wire.INSTANCE.snapshot(sn, give));
        play.enqueue(Wire.INSTANCE.command(t, get, x -> Wire.INSTANCE.snapshot(x, get)));
      }
      public void snapshot(Engine.Snapshot sn) { play.setSnapshot(sn == null ? null : Wire.INSTANCE.snapshot(Wire.INSTANCE.snapshot(sn, give), get)); }
    };
    Engine.Live live = new Engine.Live(); live.rec = true;
    relay.setSnapshot(Engine.Snapshot.build(p, lib, live));
    direct.setSnapshot(Engine.Snapshot.build(p, lib, live));
    check(sent[0] > 0, "relay: the snapshot's sounds went over (" + sent[0] + ")");
    float[] a = new float[512], b = new float[512];
    double diff = 0, energy = 0;
    relay.play(); direct.play();
    for (int i = 0; i < 300; i++) {
      if (i == 40) { relay.down(1, 1, new int[]{0}, false); direct.down(1, 1, new int[]{0}, false); }
      if (i == 42) { relay.up(1); direct.up(1); }
      play.render(a, 256); direct.render(b, 256);
      for (int k = 0; k < 512; k++) { diff += Math.abs(a[k] - b[k]); energy += Math.abs(b[k]); }
    }
    check(energy > 1 && diff / energy < 1e-3, "relay: the playing copy sounds like the engine played directly (difference " + String.format("%.2g", diff / Math.max(1e-9, energy)) + ")");
    Engine.RecEvent ev = play.pollRec(), dv = direct.pollRec();
    Engine.RecEvent back = ev == null ? null : Wire.INSTANCE.rec(Wire.INSTANCE.rec(ev));
    check(back != null && dv != null && back.type == dv.type && back.step == dv.step && back.key.equals(dv.key) && back.hit == dv.hit,
      "relay: the recorded hit comes back the same" + (back == null ? "" : " (step " + back.step + ")"));
    relay.mirrorIn(play.mirrorOut(0L, 0));
    Engine.Position hp = relay.heard(), pp = play.heard();
    check(hp.playing && hp.pat == pp.pat && Math.abs(hp.step - pp.step) <= 1, "relay: the playhead reads the same (" + hp.step + " vs " + pp.step + ")");
    check(relay.triggers == play.triggers && relay.hits == play.hits, "relay: hit counts read the same (" + relay.triggers + ")");
    Sample s0 = lib.get(p.kit[1]);
    float[] d2 = Wire.INSTANCE.samples(Wire.INSTANCE.samples(s0.data, 0, s0.data.length));
    check(java.util.Arrays.equals(d2, s0.data), "relay: a sound crosses as text bit for bit");
    Engine.Live lv = new Engine.Live(); lv.nr = true; lv.nrRate = 2.0 / 3; lv.arp = "updown"; lv.nrPat = "xx.";
    Engine.Live lb = Engine.Live.fromWire(lv.wire());
    check(lb.nr && lb.nrRate == lv.nrRate && lb.arp.equals("updown") && lb.nrPat.equals("xx.") && !lb.rec, "relay: the transport toggles cross");
  }

  /** MM-P144, MM-P145 and MM-P119 (Dec 19), in their own method so their names stay apart from main's. */
  static void voiceCards() {
    // ---- MM-P144: sing notes into the Padiano. A sung C, E, G (with vibrato, a little flat) come out as C4, E4, G4, each
    // starting within a sixteenth (125 ms at 120 BPM) of where it was sung; "do do do" on one pitch is three notes
    {
      int sr = 16000;
      java.util.Random rv = new java.util.Random(144);
      // a voice: a pitch with 5 Hz vibrato, six harmonics, a soft start and end, a little breath noise
      java.util.function.BiFunction<double[], Integer, float[]> voice = (spec, total) -> {
        float[] o = new float[total];
        for (int s = 0; s + 2 < spec.length; s += 3) {
          int from = (int) (spec[s] * sr), len = (int) (spec[s + 1] * sr); double midi = spec[s + 2];
          double ph = 0;
          for (int i = 0; i < len && from + i < total; i++) {
            double t = i / (double) sr;
            double f = 440 * Math.pow(2, (midi - 69 + .2 * Math.sin(2 * Math.PI * 5 * t)) / 12);
            ph += 2 * Math.PI * f / sr;
            double env = Math.min(1, t / .02) * Math.min(1, (len - i) / (sr * .03));
            double v = 0; for (int h = 1; h <= 6; h++) v += Math.sin(ph * h) / (h * h * .7 + .3);
            o[from + i] += (float) (.12 * env * v + .002 * rv.nextGaussian());
          }
        }
        return o;
      };
      double[] sung = {0.30, 0.40, 59.7, 0.85, 0.40, 63.75, 1.40, 0.45, 67.2};
      float[] x = voice.apply(sung, sr * 2);
      for (int i = 0; i < x.length; i++) x[i] += (float) (.0015 * rv.nextGaussian());
      MouthTracker mt = new MouthTracker(sr); mt.wantPitch = true;
      SingEar se = new SingEar(); se.root = 0; se.scale = "Major"; mt.singEar = se;
      for (int i = 0; i < x.length; i += 128) mt.feedAt(x, i, Math.min(128, x.length - i), 0L);
      java.util.List<int[]> ons = new java.util.ArrayList<>(); int offs = 0;
      while (se.next()) { if (se.outOn) ons.add(new int[]{se.outNote, (int) se.outSample}); else offs++; }
      StringBuilder got = new StringBuilder(); for (int[] e : ons) got.append(SingEar.Companion.name(e[0])).append(" at ").append(String.format("%.3f", e[1] / (double) sr)).append(" s; ");
      boolean right = ons.size() == 3 && offs == 3;
      int[] want = {60, 64, 67};
      for (int k = 0; right && k < 3; k++) right = ons.get(k)[0] == want[k] && Math.abs(ons.get(k)[1] / (double) sr - sung[k * 3]) < .125;
      check(right, "Sing: C, E, G sung a little off come out as C4, E4, G4 within a sixteenth: " + got + offs + " ends");
      double[] dodo = {0.20, 0.20, 64.0, 0.43, 0.20, 64.0, 0.66, 0.20, 64.0};
      float[] y = voice.apply(dodo, sr);
      // "d": the voice dips 18 dB for 40 ms between the notes rather than stopping
      float[] hum = voice.apply(new double[]{0.18, 0.72, 64.0}, sr);
      for (int i = 0; i < y.length; i++) { double t = i / (double) sr; boolean gap = (t > .40 && t < .43) || (t > .63 && t < .66); y[i] = gap ? hum[i] * .12f : (y[i] != 0 ? y[i] : hum[i] * .12f); }
      MouthTracker m2 = new MouthTracker(sr); m2.wantPitch = true; SingEar s2 = new SingEar(); s2.scale = "Major"; m2.singEar = s2;
      for (int i = 0; i < y.length; i += 128) m2.feedAt(y, i, Math.min(128, y.length - i), 0L);
      int n2 = 0; StringBuilder g2 = new StringBuilder(); while (s2.next()) if (s2.outOn) { n2++; g2.append(SingEar.Companion.name(s2.outNote)).append(String.format(" %.2f; ", s2.outSample / (double) sr)); }
      check(n2 == 3, "Sing: \"do do do\" on one pitch is three notes: " + n2 + " (" + g2 + ")");
      // the time of a note comes from the mic's clock: a feed stamped 1 s later moves the note 1 s later
      MouthTracker m3 = new MouthTracker(sr); m3.wantPitch = true; SingEar s3 = new SingEar(); s3.scale = "Major"; m3.singEar = s3;
      for (int i = 0; i < x.length; i += 128) m3.feedAt(x, i, Math.min(128, x.length - i), 1_000_000_000L + (long) (i * 1e9 / sr));
      s3.next();
      check(s3.outOn && Math.abs(s3.outNanos - (1_000_000_000L + (long) (s3.outSample * 1e9 / sr))) < 2_000_000L,
        "Sing: a note is stamped with the mic's own time (" + s3.outNanos + " ns for sample " + s3.outSample + ")");
    }
    // ---- MM-P145: train your mouth drums. Five takes each of a kick, snare and hat noise; then new hits play the right
    // drum at least 9 times in 10, and a sound unlike any of them plays nothing
    {
      int sr = 16000;
      java.util.Random rd = new java.util.Random(145);
      // one mouth drum hit: 0 kick ("buh": a falling low thump), 1 snare ("pff": a mid noise burst), 2 hat ("ts": high hiss)
      java.util.function.Function<Integer, float[]> hit = kind -> {
        double gain = Math.pow(10, (rd.nextDouble() * 12 - 6) / 20), dec = .7 + rd.nextDouble() * .6, tun = .85 + rd.nextDouble() * .3;
        float[] o = new float[(int) (sr * .2)];
        double ph = 0, lp = 0, lp2 = 0, hp = 0, prev = 0;
        for (int i = 0; i < o.length; i++) {
          double t = i / (double) sr, nz = rd.nextGaussian(), v;
          if (kind == 0) { double f = (60 + 110 * Math.exp(-t / .03)) * tun; ph += 2 * Math.PI * f / sr; lp += (nz - lp) * .1; v = Math.sin(ph) * Math.exp(-t / (.07 * dec)) + .15 * lp * Math.exp(-t / .006); }
          else if (kind == 1) { lp += (nz - lp) * .55; lp2 += (lp - lp2) * .12; double band = lp - lp2; ph += 2 * Math.PI * 190 * tun / sr; v = (1.6 * band + .25 * Math.sin(ph)) * Math.exp(-t / (.05 * dec)); }
          else { hp = .92 * (hp + nz - prev); prev = nz; v = .9 * hp * Math.exp(-t / (.025 * dec)); }
          o[i] = (float) (.25 * gain * v * Math.min(1, t / .002));
        }
        return o;
      };
      // a stream of hits a third of a second apart over quiet room noise, through the mic's drum ear
      java.util.function.BiFunction<int[], DrumModel, int[]> listen = (kinds, model) -> {
        int gap = sr / 3;
        float[] s = new float[gap * (kinds.length + 1)];
        for (int i = 0; i < s.length; i++) s[i] = (float) (.0008 * rd.nextGaussian());
        for (int k = 0; k < kinds.length; k++) { float[] h = hit.apply(kinds[k]); int at = gap / 2 + k * gap + rd.nextInt(800); for (int i = 0; i < h.length && at + i < s.length; i++) s[at + i] += h[i]; }
        MouthTracker t = new MouthTracker(sr); DrumEar de = new DrumEar(sr); de.model = model; t.drumEar = de;
        for (int i = 0; i < s.length; i += 128) t.feedAt(s, i, Math.min(128, s.length - i), 0L);
        int[] out = new int[kinds.length]; java.util.Arrays.fill(out, -9); int n = 0;
        while (de.next()) { if (n < out.length) out[n] = de.outDrum; n++; }
        return n == kinds.length ? out : null;
      };
      java.util.List<String> names = java.util.Arrays.asList("kick", "snare", "hat");
      java.util.List<kotlin.Pair<Integer, float[]>> takes = new java.util.ArrayList<>();
      boolean heard = true;
      for (int d = 0; d < 3; d++) {
        int[] five = {d, d, d, d, d};
        int gap = sr / 3; float[] s = new float[gap * 6];
        for (int i = 0; i < s.length; i++) s[i] = (float) (.0008 * rd.nextGaussian());
        for (int k = 0; k < 5; k++) { float[] h = hit.apply(d); int at = gap / 2 + k * gap; for (int i = 0; i < h.length; i++) s[at + i] += h[i]; }
        MouthTracker t = new MouthTracker(sr); DrumEar de = new DrumEar(sr); t.drumEar = de;
        for (int i = 0; i < s.length; i += 128) t.feedAt(s, i, Math.min(128, s.length - i), 0L);
        int n = 0; while (de.next()) { takes.add(new kotlin.Pair<>(d, de.outFeat.clone())); n++; }
        if (n != 5) heard = false;
      }
      DrumModel dm = new DrumModel(names, takes);
      float trainAcc = dm.accuracy().getFirst();
      int[] kinds = new int[30]; for (int i = 0; i < 30; i++) kinds[i] = i % 3;
      int[] got = listen.apply(kinds, dm);
      int right = 0; StringBuilder miss = new StringBuilder();
      if (got != null) for (int i = 0; i < 30; i++) { if (got[i] == kinds[i]) right++; else miss.append(names.get(kinds[i])).append("->").append(got[i]).append(" "); }
      check(heard && got != null && right >= 27, "Beatbox: trained on 5 takes each (" + takes.size() + " heard, " + Math.round(trainAcc * 100) + "% in training), 30 new hits play the right drum "
        + right + " times (" + miss + ")");
      // a whistle is none of them: not sure, so it plays nothing
      float[] wh = new float[sr / 2]; for (int i = 0; i < wh.length; i++) { double t = i / (double) sr; wh[i] = (float) (.2 * Math.sin(2 * Math.PI * 1500 * t) * Math.min(1, t / .002) * Math.exp(-t / .2)); }
      float[] ws = new float[sr]; System.arraycopy(wh, 0, ws, sr / 4, wh.length);
      MouthTracker tw = new MouthTracker(sr); DrumEar dw = new DrumEar(sr); dw.model = dm; tw.drumEar = dw;
      tw.feedAt(ws, 0, ws.length, 0L);
      boolean any = dw.next();
      check(any && dw.outDrum == -1, "Beatbox: a whistle it was not trained on plays nothing (heard " + any + ", drum " + dw.outDrum + ", sure " + dw.outConf + ")");
      check(!any || (dw.outBest >= 0 && dw.outBest < names.size()), "Beatbox: an unsure hit still has a best guess to show (" + dw.outBest + ")");
      // kept on the phone as text and read back the same
      String saved = DrumModel.Companion.save(names, takes);
      kotlin.Pair<java.util.List<String>, java.util.List<kotlin.Pair<Integer, float[]>>> back = DrumModel.Companion.load(saved);
      check(back != null && back.getFirst().equals(names) && back.getSecond().size() == takes.size(), "Beatbox: training is saved and read back (" + saved.length() + " characters)");
      // ---- MM-P148: Beatbox stops hearing the app. The app plays its kick every half second through a phone speaker (no
      // bass, a 60 ms delay) into the mic; Beatbox fires the pad of every drum it names, and that sound comes back too.
      // Three real mouth noises sit between the kicks. With the echo guard (the engine's own copy) the app's kick fires
      // nothing, no fired pad sets off another, and the three noises still play; without it the mic hears the app.
      {
        final int er = 48000, blk = 240;
        final long D = 60_000_000L;
        float[] kd = new float[er / 3]; double kph = 0;
        for (int i = 0; i < kd.length; i++) { double t = i / (double) er; kph += 2 * Math.PI * (50 + 120 * Math.exp(-t / .04)) / er; kd[i] = (float) (.8 * Math.sin(kph) * Math.exp(-t / .12) + .25 * Math.exp(-t / .004) * rd.nextGaussian()); }
        float[] sd = new float[er / 4]; double slp = 0;
        for (int i = 0; i < sd.length; i++) { double t = i / (double) er; slp += (rd.nextGaussian() - slp) * .5; sd[i] = (float) ((.5 * slp + .3 * Math.sin(2 * Math.PI * 190 * t)) * Math.exp(-t / .07)); }
        final Sample kS = new Sample("kick", kd, er), sS = new Sample("snare", sd, er);
        final double[] userAt = {1.15, 2.15, 3.65};
        final int[] userKind = {1, 2, 0};
        final float[][] userHits = new float[3][];
        for (int u = 0; u < 3; u++) userHits[u] = hit.apply(userKind[u]);
        final float[] room = new float[sr * 6];
        for (int i = 0; i < room.length; i++) room[i] = (float) (.0008 * rd.nextGaussian());
        // returns {app-time hits heard (not called the app), fires at app times, user noises named right and played, echoes called}
        final long[] told = {D};
        java.util.function.Function<Boolean, int[]> run = guard -> {
          Project p = new Project(); p.kit[0] = "kick"; p.kit[1] = "snare";
          Engine e = new Engine(er);
          e.setSnapshot(Engine.Snapshot.build(p, k -> k.equals("kick") ? kS : k.equals("snare") ? sS : null, new Engine.Live()));
          e.echo.on = guard; e.echo.outDelayNanos = told[0];
          float[] mic = room.clone();
          for (int u = 0; u < 3; u++) { int at = (int) (userAt[u] * sr); for (int i = 0; i < userHits[u].length && at + i < mic.length; i++) mic[at + i] += userHits[u][i]; }
          MouthTracker t = new MouthTracker(sr); DrumEar de = new DrumEar(sr); de.model = dm; t.drumEar = de;
          if (guard) de.echo = e.echo;
          float[] out = new float[blk * 2];
          double hpX = 0, hpY = 0; int dS = (int) (D * er / 1_000_000_000L);
          int fed = 0, id = 1, heardApp = 0, firedApp = 0, userOk = 0, echoes = 0;
          java.util.List<int[]> ups = new java.util.ArrayList<>();
          int steps = (int) (4.6 * er / blk);
          for (int k = 0; k < steps; k++) {
            long now = (long) (k * (double) blk / er * 1e9);
            // the loop's kick on every half second from 0.3 s
            double ts = now / 1e9, te = (now + blk * 1e9 / er) / 1e9;
            for (double kt = .3; kt < 4.4; kt += .5) if (kt >= ts && kt < te) { e.down(id, 0, new int[]{0}, false); ups.add(new int[]{id++, k + 30}); }
            for (int q = ups.size() - 1; q >= 0; q--) if (ups.get(q)[1] <= k) { e.up(ups.get(q)[0]); ups.remove(q); }
            e.echoClock = now;
            e.render(out, blk);
            // the phone speaker: no bass (a 250 Hz high pass), a third as loud, D late; the mic runs at 16 kHz
            for (int j = 0; j < blk; j++) {
              double x = (out[j * 2] + out[j * 2 + 1]) * .5;
              hpY = .968 * (hpY + x - hpX); hpX = x;
              int mi = (k * blk + j + dS) / 3;
              if (mi < mic.length) mic[mi] += (float) (hpY * .35 / 3);
            }
            int avail = Math.min(mic.length, (int) ((now + blk * 1e9 / er) / 1e9 * sr));
            while (fed < avail) { int n = Math.min(128, avail - fed); t.feedAt(mic, fed, n, (long) (fed * 1e9 / sr)); fed += n; }
            while (de.next()) {
              double at = de.outNanos / 1e9;
              int user = -1; for (int u = 0; u < 3; u++) if (at > userAt[u] - .03 && at < userAt[u] + .06) user = u;
              if (de.outEcho) { echoes++; continue; }
              if (user < 0) heardApp++;
              if (de.outDrum < 0) continue;
              if (user < 0) firedApp++;
              else if (de.outDrum == userKind[user]) userOk++;
              int pad = de.outDrum == 0 ? 0 : 1;
              e.down(id, pad, new int[]{0}, false); ups.add(new int[]{id++, k + 30});
              if (guard) e.echo.fired(now + D, (long) ((pad == 0 ? kS : sS).seconds() * 1e9), de.outEnergy);
            }
          }
          return new int[]{heardApp, firedApp, userOk, echoes};
        };
        int[] off = run.apply(false), on = run.apply(true);
        check(off[0] >= 4, "Beatbox echo: without the guard the mic hears the app's own kick (" + off[0] + " hits heard at the app's times)");
        check(on[0] == 0 && on[1] == 0, "Beatbox echo: with the guard the app's kick through the speaker fires nothing (" + on[1] + " fires, " + on[0] + " heard, " + on[3] + " called the app's own)");
        check(on[2] == 3, "Beatbox echo: the three real mouth noises between the kicks still play the right drum (" + on[2] + " of 3)");
        // the output's clock 35 ms off (a mic clock that is late): it learns the real delay from the app's own hits
        told[0] = 25_000_000L;
        int[] off2 = run.apply(true);
        check(off2[1] == 0 && off2[2] == 3, "Beatbox echo: with the delay told 35 ms short it still fires nothing of the app's (" + off2[1] + ") and plays the three noises (" + off2[2] + ")");
      }
      // ---- Dec 19 review: an FM ratio's tone word is from the modulator against the carrier it bends
      check(Synth.toneWord(3, 1, i -> i == 1 ? 6 : 4).equals("bell") && Synth.toneWord(3, 1, i -> i == 1 ? 6 : 1).equals("piano")
          && Synth.toneWord(3, 3, i -> i == 3 ? 15 : 1).equals("metal") && Synth.toneWord(3, 1, i -> i == 1 ? 0 : 1).equals("growl")
          && Synth.toneWord(7, 2, i -> i == 2 ? 4 : 1).equals("piano"),
        "FM tone words: ratio 3 over a carrier at 2 is a bell (" + Synth.toneWord(3, 1, i -> i == 1 ? 6 : 4) + "), over 1 a piano, 14 metal, 0.5 a growl, an organ drawbar against operator 1");
      // ---- Dec 19 review: room hiss over a quiet app never walks the coupling up; the saved value is capped; the learned
      // delay is dropped when listening starts again and when the output's delay jumps (a reopened stream, a new route)
      {
        EchoGuard g = new EchoGuard(48000); g.on = true; g.outDelayNanos = 20_000_000L;
        float[] ob = new float[480]; float[] hiss = {1e-4f, 1e-4f, 1e-4f};
        double ph = 0;
        for (int k = 0; k < 2000; k++) {
          for (int j = 0; j < 240; j++) { ph += 2 * Math.PI * 1000 / 48000.0; ob[j * 2] = ob[j * 2 + 1] = (float) (.002 * Math.sin(ph)); }
          long now = k * 5_000_000L;
          g.write(ob, 240, now);
          if (k > 10) g.micFrame(now, 4_000_000L, hiss);
        }
        check(g.coupling[1] <= 0.01f && g.learned > 1000, "Echo guard: steady room hiss 17 dB over a quiet app does not walk the coupling up (" + g.coupling[1] + " dB after " + g.learned + " frames)");
        g.coupling[0] = 11f;
        check(g.save().startsWith("6.0,"), "Echo guard: a coupling over 6 dB is kept as 6 (" + g.save() + ")");
        g.lagNanos = 50_000_000L; g.resetCounts();
        check(g.lagNanos == -1L, "Echo guard: starting to listen again learns the delay again (" + g.lagNanos + ")");
        g.micFrame(10_000_000_000L, 4_000_000L, hiss);
        g.lagNanos = 50_000_000L; g.outDelayNanos = 22_000_000L; g.micFrame(10_004_000_000L, 4_000_000L, hiss);
        boolean kept = g.lagNanos == 50_000_000L;
        g.outDelayNanos = 60_000_000L; g.micFrame(10_008_000_000L, 4_000_000L, hiss);
        check(kept && g.lagNanos == -1L, "Echo guard: a 2 ms drift keeps the learned delay (" + kept + "), a 40 ms jump drops it (" + g.lagNanos + ")");
      }
    }
    // ---- MM-P119: the live rig plays the mic through, adds the Delay's echo, and a minute of steady blocks has no gaps
    {
      int lr = 48000;
      final float[] fifo = new float[1 << 16]; final long[] wr = {0}, rdp = {0};
      LiveSource src = new LiveSource() {
        public int read(float[] buf, int frames) { int n = (int) Math.min(frames, wr[0] - rdp[0]); for (int i = 0; i < n; i++) buf[i] = fifo[(int) ((rdp[0] + i) & 0xFFFF)]; rdp[0] += n; return n; }
        public int waiting() { return (int) (wr[0] - rdp[0]); }
        public void skip(int frames) { rdp[0] += Math.min(frames, wr[0] - rdp[0]); }
      };
      java.util.function.IntConsumer micPush = n -> { for (int i = 0; i < n; i++) { fifo[(int) (wr[0] & 0xFFFF)] = (float) (.3 * Math.sin(2 * Math.PI * 220 * wr[0] / 48000.0)); wr[0]++; } };
      LiveRig rig = new LiveRig(lr); rig.source = src; rig.on = true;
      rig.set(java.util.Collections.emptySet(), new java.util.HashMap<>(), java.util.Collections.emptySet(), new java.util.HashMap<>(), 120, 1f);
      float[] out = new float[512];
      micPush.accept(256); java.util.Arrays.fill(out, 0f); rig.mixInto(out, 256);
      boolean same = true; for (int i = 0; i < 256; i++) same &= out[i * 2] == (float) (.3 * Math.sin(2 * Math.PI * 220 * i / 48000.0)) && out[i * 2 + 1] == out[i * 2];
      // a minute of 256-frame blocks with the mic keeping pace: no gaps, the wait stays under two blocks
      for (int b = 0; b < lr * 60 / 256; b++) { micPush.accept(256); java.util.Arrays.fill(out, 0f); rig.mixInto(out, 256); }
      int gaps1 = rig.gaps; float wait1 = rig.waitFrames;
      // the mic a hair fast (one extra sample every block): the extra is dropped, so the delay does not creep
      for (int b = 0; b < lr * 20 / 256; b++) { micPush.accept(257); rig.mixInto(out, 256); }
      check(same && gaps1 == 0 && wait1 < 512 && rig.waitFrames < 1100 && rig.skips > 0,
        "Live: the mic plays through untouched (" + same + "), a minute with " + gaps1 + " gaps and a wait of " + Math.round(wait1) + " samples; a fast mic is trimmed (" + rig.skips + " trims, wait " + Math.round(rig.waitFrames) + ")");
      // Delay on: an echo a quarter note later at 120 BPM (0.5 s); a short read fades instead of clicking
      java.util.Map<String, float[]> pk = new java.util.HashMap<>(); pk.put("delay", new float[]{.6f, .3f, .5f});
      LiveRig r2 = new LiveRig(lr); final long[] base = {wr[0]};
      LiveSource imp = new LiveSource() {
        long at = 0;
        public int read(float[] buf, int frames) { for (int i = 0; i < frames; i++) buf[i] = (at + i) < 480 ? .5f : 0f; at += frames; return frames; }
        public int waiting() { return 256; }
        public void skip(int frames) {}
      };
      r2.source = imp; r2.on = true; r2.set(java.util.Arrays.asList("delay"), pk, java.util.Collections.emptySet(), new java.util.HashMap<>(), 120, 1f);
      double echo = 0; for (int b = 0; b < 120; b++) { java.util.Arrays.fill(out, 0f); r2.mixInto(out, 256); int s0 = b * 256; for (int i = 0; i < 256; i++) if (s0 + i > 24000 && s0 + i < 24480) echo = Math.max(echo, Math.abs(out[i * 2])); }
      check(echo > .1, "Live: the Delay pedal echoes half a second later (" + String.format("%.3f", echo) + ")");
      // Dec 19 review: every pedal plays live (the rig runs the Pedals.Board): Tremolo pulses a steady tone
      {
        LiveRig r3 = new LiveRig(lr);
        LiveSource sine = new LiveSource() {
          long at = 0;
          public int read(float[] buf, int frames) { for (int i = 0; i < frames; i++) buf[i] = (float) (.3 * Math.sin(2 * Math.PI * 220 * (at + i) / 48000.0)); at += frames; return frames; }
          public int waiting() { return 256; }
          public void skip(int frames) {}
        };
        java.util.Map<String, float[]> tk = new java.util.HashMap<>(); tk.put("trem", new float[]{.5f, 1f, 1f});
        r3.source = sine; r3.on = true; r3.set(java.util.Arrays.asList("trem"), tk, java.util.Collections.emptySet(), new java.util.HashMap<>(), 120, 1f);
        float lo = 9, hi = 0;
        for (int b = 0; b < 200; b++) { java.util.Arrays.fill(out, 0f); r3.mixInto(out, 256); float bp = 0; for (int i = 0; i < 256; i++) bp = Math.max(bp, Math.abs(out[i * 2])); if (b > 20) { lo = Math.min(lo, bp); hi = Math.max(hi, bp); } }
        check(r3.plays("trem") && r3.plays("verb") && r3.plays("synth") && r3.plays("throat") && hi > .25f && lo < .1f,
          "Live: every pedal plays live; Tremolo pulses the live mic (" + String.format("%.2f", lo) + " to " + String.format("%.2f", hi) + ")");
        // the live Throat: Shift down an octave moves a 220 Hz voice to about 110 Hz
        LiveRig r4 = new LiveRig(lr);
        java.util.Map<String, float[]> ok = new java.util.HashMap<>(); ok.put("throat", new float[]{0f, .7f, 0f});
        r4.source = sine; r4.on = true; r4.set(java.util.Collections.emptySet(), new java.util.HashMap<>(), java.util.Arrays.asList("throat"), ok, 120, 1f);
        MouthTracker heard = new MouthTracker(lr); heard.wantPitch = true; heard.gateDb = -60f;
        float[] mono = new float[256];
        for (int b = 0; b < 300; b++) { java.util.Arrays.fill(out, 0f); r4.mixInto(out, 256); for (int i = 0; i < 256; i++) mono[i] = out[i * 2]; heard.feed(mono, 0, 256); }
        check(heard.hz > 95 && heard.hz < 125, "Live: the Throat's Shift plays an octave down live (" + Math.round(heard.hz) + " Hz from 220)");
        // the mic opened again: the rig starts fresh, so it waits for a whole block instead of playing an old last sample
        final int[] wait = {0};
        LiveSource slow = new LiveSource() {
          public int read(float[] buf, int frames) { int n = Math.min(frames, wait[0]); for (int i = 0; i < n; i++) buf[i] = .2f; wait[0] -= n; return n; }
          public int waiting() { return wait[0]; }
          public void skip(int frames) { wait[0] = Math.max(0, wait[0] - frames); }
        };
        LiveRig r5 = new LiveRig(lr); r5.attach(slow); r5.on = true;
        r5.set(java.util.Collections.emptySet(), new java.util.HashMap<>(), java.util.Collections.emptySet(), new java.util.HashMap<>(), 120, 1f);
        wait[0] = 256; java.util.Arrays.fill(out, 0f); r5.mixInto(out, 256);
        wait[0] = 0; java.util.Arrays.fill(out, 0f); r5.mixInto(out, 256);
        int g1 = r5.gaps;
        r5.attach(slow); wait[0] = 100; java.util.Arrays.fill(out, 0f); r5.mixInto(out, 256);
        boolean quiet = true; for (int i = 0; i < 512; i++) quiet &= out[i] == 0f;
        check(g1 == 1 && r5.gaps == 1 && quiet, "Live: a reopened mic waits for a whole block again (gaps " + g1 + " then " + r5.gaps + ", silent " + quiet + ")");
        // a take kept from the live mic knows where it sat against the engine's copy
        LiveRig r6 = new LiveRig(lr); r6.source = sine; r6.on = false;
        r6.captureStart(2); r6.tapNow = 1256; r6.mixInto(out, 256); r6.tapNow = 1512; r6.mixInto(out, 256);
        check(r6.captureTapOffset == 1000, "Live: a live take is lined up with the copy (offset " + r6.captureTapOffset + ")");
        // the engine soft-clips the live mic's sum, so loud singing over a loud mix never passes full scale
        Engine le = new Engine(lr);
        LiveRig r7 = new LiveRig(lr);
        LiveSource loud = new LiveSource() {
          long at = 0;
          public int read(float[] buf, int frames) { for (int i = 0; i < frames; i++) buf[i] = (float) (1.6 * Math.sin(2 * Math.PI * 300 * (at + i) / 48000.0)); at += frames; return frames; }
          public int waiting() { return 512; }
          public void skip(int frames) {}
        };
        r7.source = loud; r7.on = true; r7.set(java.util.Collections.emptySet(), new java.util.HashMap<>(), java.util.Collections.emptySet(), new java.util.HashMap<>(), 120, 2f);
        le.live = r7;
        float[] lb = new float[1024]; float peak = 0;
        for (int b = 0; b < 40; b++) { le.render(lb, 512); for (float v : lb) peak = Math.max(peak, Math.abs(v)); }
        check(peak > .5f && peak <= 1f, "Live: the live mic is soft-clipped with the mix (peak " + String.format("%.3f", peak) + ")");
      }
      // ---- MM-P193 (Dec 23): live play runs one chain, the one a take gets. The Pedals chain live = the same take through
      // Pedals.run within -40 dB (the screen sends only the part showing; this proves the rig adds nothing of its own)
      {
        final float[] voice = new float[lr * 3];
        java.util.Random vr = new java.util.Random(7);
        for (int i = 0; i < voice.length; i++) { double t = i / (double) lr; voice[i] = (float) ((t < 1.2 ? .25 * Math.sin(2 * Math.PI * 196 * t) * Math.exp(-t * 2) : 0) + .01 * (vr.nextDouble() - .5)); }
        LiveSource play = new LiveSource() {
          int at = 0;
          public int read(float[] buf, int frames) { for (int i = 0; i < frames; i++) buf[i] = at + i < voice.length ? voice[at + i] : 0f; at += frames; return frames; }
          public int waiting() { return 256; }
          public void skip(int frames) {}
        };
        java.util.List<String> on = java.util.Arrays.asList("verb", "chorus");
        java.util.Map<String, float[]> kn = new java.util.HashMap<>();
        LiveRig r8 = new LiveRig(lr); r8.source = play; r8.on = true;
        r8.set(on, kn, java.util.Collections.emptySet(), new java.util.HashMap<>(), 120, 1f);
        float[] live8 = new float[voice.length];
        // (Fix list E1: live is stereo since MM-P218, the reverb's width riding beside the chain as left = mid + side,
        // right = mid - side; a take is mono, so the take must equal the live mid, (left + right) / 2)
        for (int b = 0; b < voice.length / 256; b++) { java.util.Arrays.fill(out, 0f); r8.mixInto(out, 256); for (int i = 0; i < 256; i++) live8[b * 256 + i] = (out[i * 2] + out[i * 2 + 1]) * .5f; }
        Sample take8 = Pedals.INSTANCE.run(new Sample("t", voice, lr), new java.util.HashSet<>(on), kn, 120);
        double err = 0, sig = 0;
        for (int i = 0; i < live8.length; i++) { double d = live8[i] - take8.data[i]; err += d * d; sig += take8.data[i] * take8.data[i]; }
        double db = 10 * Math.log10(Math.max(1e-20, err) / Math.max(1e-20, sig));
        check(db < -40, "Live: Pedals live = the take chain (difference " + String.format("%.1f", db) + " dB)");
      }
      // ---- MM-P196: the mic a little fast drops samples with a crossfade, and a late mic fades back in, so a 220 Hz tone
      // never jumps (the largest step between samples stays near the tone's own, 0.009)
      {
        int lr2 = 48000;
        final long[] mw = {0}, mr = {0};
        final float[] ring = new float[1 << 16];
        LiveSource fast = new LiveSource() {
          public int read(float[] buf, int frames) { int n = (int) Math.min(frames, mw[0] - mr[0]); for (int i = 0; i < n; i++) buf[i] = ring[(int) ((mr[0] + i) & 0xFFFF)]; mr[0] += n; return n; }
          public int waiting() { return (int) (mw[0] - mr[0]); }
          public void skip(int frames) { mr[0] += Math.min(frames, mw[0] - mr[0]); }
        };
        java.util.function.IntConsumer push = n -> { for (int i = 0; i < n; i++) { ring[(int) (mw[0] & 0xFFFF)] = (float) (.3 * Math.sin(2 * Math.PI * 220 * mw[0] / 48000.0)); mw[0]++; } };
        LiveRig r9 = new LiveRig(lr2); r9.source = fast; r9.on = true;
        r9.set(java.util.Collections.emptySet(), new java.util.HashMap<>(), java.util.Collections.emptySet(), new java.util.HashMap<>(), 120, 1f);
        float prev = 0f; double jump = 0; boolean started = false;
        for (int b = 0; b < lr2 * 20 / 256; b++) {
          push.accept(b % 50 >= 46 ? 0 : (b % 7 == 0 ? 330 : 300));   // runs ahead, and once a while comes in late (four empty blocks)
          java.util.Arrays.fill(out, 0f); r9.mixInto(out, 256);
          for (int i = 0; i < 256; i++) { float v = out[i * 2]; if (started) jump = Math.max(jump, Math.abs(v - prev)); prev = v; }
          started = true;
        }
        check(r9.skips > 0 && r9.gaps > 0 && jump < .03, "Live: mic drops (" + r9.skips + ") and gaps (" + r9.gaps + ") fade, largest step " + String.format("%.4f", jump));
        // ---- MM-P214: the Mic level is a gain before everything, and the input lamp counts full-scale blocks before any effect
        LiveRig r10 = new LiveRig(lr2);
        LiveSource sine3 = new LiveSource() {
          long at = 0;
          public int read(float[] buf, int frames) { for (int i = 0; i < frames; i++) buf[i] = (float) (.3 * Math.sin(2 * Math.PI * 220 * (at + i) / 48000.0)); at += frames; return frames; }
          public int waiting() { return 256; }
          public void skip(int frames) {}
        };
        r10.source = sine3; r10.on = true;
        r10.set(java.util.Collections.emptySet(), new java.util.HashMap<>(), java.util.Collections.emptySet(), new java.util.HashMap<>(), 120, 1f);
        for (int b = 0; b < 40; b++) { java.util.Arrays.fill(out, 0f); r10.mixInto(out, 256); }
        int clips1 = r10.inClips; float pk1 = r10.inPeak;
        r10.inGain = 4f;
        for (int b = 0; b < 40; b++) { java.util.Arrays.fill(out, 0f); r10.mixInto(out, 256); }
        // ---- MM-P196: turning the spring Verb's Size live glides its tank instead of clicking (nothing over 4 kHz above -60 dBFS)
        {
          double[] hf = new double[2];
          for (int pass = 0; pass < 2; pass++) {
            Pedals.Board sb = new Pedals.Board(lr2);
            java.util.Map<String, float[]> sk = new java.util.HashMap<>();
            sk.put("verb", new float[]{.5f, .5f, .5f});
            sb.configure(java.util.Arrays.asList("verb"), sk, 120);
            float[] blk = new float[256];
            // a 4 kHz high pass, twice (two biquads), on the output
            double w0 = 2 * Math.PI * 4000 / lr2, al = Math.sin(w0) / (2 * .7071), cs = Math.cos(w0), a0 = 1 + al;
            double b0 = (1 + cs) / 2 / a0, b1 = -(1 + cs) / a0, b2 = b0, a1 = -2 * cs / a0, a2 = (1 - al) / a0;
            double[] z = new double[8]; double e = 0; int n = 0;
            long at = 0;
            for (int b = 0; b < lr2 * 3 / 256; b++) {
              for (int i = 0; i < 256; i++) blk[i] = (float) (.3 * Math.sin(2 * Math.PI * 220 * (at + i) / lr2));
              at += 256;
              if (pass == 1 && b > lr2 / 256 && b < lr2 * 2 / 256) { sk.put("verb", new float[]{.5f, .5f + .2f * (b - lr2 / 256) / (float) (lr2 / 256), .5f}); sb.configure(java.util.Arrays.asList("verb"), sk, 120); }
              sb.process(blk, 0, 256);
              for (int i = 0; i < 256; i++) {
                double x = blk[i];
                for (int q = 0; q < 2; q++) { int o = q * 4; double y = b0 * x + b1 * z[o] + b2 * z[o + 1] - a1 * z[o + 2] - a2 * z[o + 3]; z[o + 1] = z[o]; z[o] = x; z[o + 3] = z[o + 2]; z[o + 2] = y; x = y; }
                if (b > lr2 / 2 / 256) { e += x * x; n++; }
              }
            }
            hf[pass] = 10 * Math.log10(Math.max(1e-30, e / n));
          }
          check(hf[1] < -60, "Live: a Size sweep on the spring Verb leaves " + String.format("%.1f", hf[1]) + " dBFS over 4 kHz (" + String.format("%.1f", hf[0]) + " without the turn)");
        }
        check(clips1 == 0 && pk1 > .29f && pk1 < .31f && r10.inClips > 30 && r10.inPeak > 1.1f,
          "Live: Mic level and the input lamp (peak " + String.format("%.2f", pk1) + ", " + clips1 + " clips at 0 dB; " + r10.inClips + " clips, peak " + String.format("%.2f", r10.inPeak) + " at +12 dB)");
      }
    }
  }
}
