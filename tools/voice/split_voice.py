import sys, json, re, difflib, subprocess, wave
import numpy as np
from faster_whisper import WhisperModel
items = json.load(open('/home/claude/rev/voice_items.json'))
model = WhisperModel("small.en", device="cpu", compute_type="int8", cpu_threads=2)
def norm(w): return re.sub(r"[^a-z0-9]", "", w.lower())
for take in map(int, sys.argv[1:]):
    src = f'/home/claude/rev/voices/take{take}.mp3'
    wav = f'/tmp/take{take}.wav'
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', src, '-ac', '1', '-ar', '16000', wav], check=True)
    w = wave.open(wav); a = np.frombuffer(w.readframes(w.getnframes()), dtype=np.int16).astype(np.float32) / 32768
    segs, _ = model.transcribe(a, word_timestamps=True, beam_size=1)
    words = [(norm(x.word), x.start, x.end) for s in segs for x in s.words if norm(x.word)]
    mine = [x for x in items if x['chunk'] == take]
    exp = []; owner = []
    for i, x in enumerate(mine):
        for t in x['say'].split():
            if norm(t): exp.append(norm(t)); owner.append(i)
    sm = difflib.SequenceMatcher(None, exp, [w[0] for w in words], autojunk=False)
    e2r = {}
    for b in sm.get_matching_blocks():
        for k in range(b.size): e2r[b.a + k] = b.b + k
    # first and last recognised word of each item
    first = {}; last = {}
    for ei, ri in sorted(e2r.items()):
        it = owner[ei]
        first.setdefault(it, ri); last[it] = ri
    dur = len(a) / 16000
    cuts = []
    for i in range(len(mine)):
        if i not in first: cuts.append(None); continue
        cuts.append((words[first[i]][1], words[last[i]][2]))
    out = []
    for i, x in enumerate(mine):
        if cuts[i] is None: out.append((x['id'], None)); continue
        s, e = cuts[i]
        # widen to the middle of the gaps around it
        prev = next((cuts[j][1] for j in range(i - 1, -1, -1) if cuts[j]), 0.0)
        nxt = next((cuts[j][0] for j in range(i + 1, len(mine)) if cuts[j]), dur)
        s0 = max(prev, s - .25) if i else 0.0
        e0 = min(nxt, e + .35)
        out.append((x['id'], (round(s0, 3), round(e0, 3))))
    matched = sum(1 for k in e2r) / max(1, len(exp))
    json.dump(out, open(f'/home/claude/rev/voices/cuts{take}.json', 'w'))
    print(f'take {take}: {len(words)} words heard, {matched:.0%} of the script matched, {sum(1 for o in out if o[1] is None)} steps unplaced', flush=True)
