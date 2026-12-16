"""MM-P97 (Tyler's go, Dec 16): every bundled sound's fingerprint, written into library.json as "len" (seconds) and
"cen" (where most of its energy sits, Hz: the spectral centroid over its first 3 seconds, the way SoundCards measures
it). The app draws them as a thin bar on pads, mixer strips and Sounds rows. Run after adding sounds:
    python3 tools/fingerprints.py
"""
import json, subprocess, sys, os
import numpy as np

root = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'assets', 'sounds')
lib_path = os.path.join(root, 'library.json')
lib = json.load(open(lib_path))
RATE = 44100

def decode(path):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-ac', '1', '-ar', str(RATE), '-f', 'f32le', '-'],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, dtype=np.float32)

def centroid(x):
    x = x[: RATE * 3]
    n, hop = 2048, 512
    if len(x) < n: x = np.pad(x, (0, n - len(x)))
    win = np.hanning(n)
    frames = 1 + (len(x) - n) // hop
    w = e = 0.0
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    for f in range(frames):
        mag = np.abs(np.fft.rfft(x[f * hop: f * hop + n] * win))
        w += float((mag * freqs).sum()); e += float(mag.sum())
    return w / e if e > 0 else 0.0

done = 0
for s in lib['sounds']:
    f = s.get('f')
    if not f: continue
    p = os.path.join(root, f)
    if not os.path.exists(p): continue
    x = decode(p)
    s['len'] = round(len(x) / RATE, 3)
    s['cen'] = round(centroid(x))
    done += 1
json.dump(lib, open(lib_path, 'w'), separators=(',', ':'), ensure_ascii=False)
print(done, 'sounds measured')
