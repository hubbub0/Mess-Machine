#!/usr/bin/env python3
"""Pack the web build's assets for a claude.ai artifact (docs/WEB-CMP.md): an artifact will not serve .flac, so the
sounds go in base64 JSON packs of about 2 MB and assets/index.json lists the packs instead of the files. Pack 0 holds
only what the first screen needs (see starter_files); the page loads the rest after the app is up.
Usage: tools/web-pack.py <page folder>   (changes the folder in place)"""
import base64, json, os, re, sys
page = sys.argv[1]; A = os.path.join(page, 'assets')
names = json.load(open(os.path.join(A, 'index.json')))
packs, cur, size, n = [], {}, 0, 0

# MM-P3 (Dec 8, Tyler): the page shows the app once the starter mess's sounds are in; the other packs load behind it.
# So pack 0 is the first pack: library.json, the guide and every sound the first-launch mess puts on a pad (the eight
# DEFAULT_KIT pads and STARTER_BANK, read from Project.kt so the two cannot drift apart). index.json says how many
# packs come first ("first": 1).
def starter_files():
    src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'core', 'src', 'commonMain', 'kotlin', 'com',
                            'tideclock', 'messmachine', 'engine', 'Project.kt')).read()
    def arr(name):
        # one line (DEFAULT_KIT) or one entry a line up to a line holding only ")" (STARTER_BANK)
        m = re.search(name + r'\s*:\s*Array<String>\s*=\s*arrayOf\(([^\n]*\S)\)\s*\n', src) or re.search(name + r'\s*:\s*Array<String>\s*=\s*arrayOf\(\s*\n([\s\S]*?)\n\s*\)', src)
        if not m: raise SystemExit('web-pack: ' + name + ' not found in Project.kt')
        return re.findall(r'"([^"]+)"', re.sub(r'//[^\n]*', '', m.group(1)))
    # MM-P130: a starter pad made by the app's own synth ("synth:<kind>/<preset>") has no file to pack
    keys = ['samples/' + k + '.wav' for k in arr('DEFAULT_KIT')] + [k for k in arr('STARTER_BANK') if not k.startswith('synth:')]
    lib = json.load(open(os.path.join(A, 'sounds', 'library.json')))
    by = {s['k']: s for s in lib['sounds']}
    for a, b in lib.get('aliases', {}).items():
        if a not in by and b in by: by[a] = by[b]
    out = []
    for k in keys:
        if k not in by: raise SystemExit('web-pack: starter sound ' + k + ' is not in library.json')
        out.append('sounds/' + by[k]['f'])
    return out
first = list(dict.fromkeys([p for p in names if not p.endswith('.flac')] + starter_files()))
missing = [p for p in first if p not in names]
if missing: raise SystemExit('web-pack: starter files missing from assets: ' + ', '.join(missing))
names = first + [p for p in names if p not in first]
nfirst = len(first)
def flush():
    global cur, size, n
    if not cur: return
    name = f'packs/p{n}.json'; os.makedirs(os.path.join(A, 'packs'), exist_ok=True)
    json.dump(cur, open(os.path.join(A, name), 'w')); packs.append(name); cur, size, n = {}, 0, n + 1
for i, p in enumerate(names):
    b = open(os.path.join(A, p), 'rb').read(); cur[p] = base64.b64encode(b).decode(); size += len(b)
    os.remove(os.path.join(A, p))
    if (i >= nfirst and size > 2_000_000) or i == nfirst - 1: flush()
flush()
json.dump({'packs': packs, 'first': 1}, open(os.path.join(A, 'index.json'), 'w'))
print('first pack:', nfirst, 'files,', os.path.getsize(os.path.join(A, packs[0])) // 1000, 'kB')
for root, dirs, files in os.walk(A, topdown=False):
    if not os.listdir(root): os.rmdir(root)
# the .wasm files and the fonts too: an artifact will not take them as they are, and a host that serves through a
# function (Hubbub) caps one answer at a few MB, so each becomes wasm/<name>.<k>.json parts of at most 1.5 MB, and a
# small fetch shim in index.html answers the page's request for the file with the parts joined back together
PART = 1_500_000
big = sorted(f for f in os.listdir(page) if f.endswith('.wasm') or f.endswith('.ttf'))
os.makedirs(os.path.join(page, 'wasm'), exist_ok=True)
parts = {}
for w in big:
    t = base64.b64encode(open(os.path.join(page, w), 'rb').read()).decode()
    n = 0
    for k in range(0, len(t), PART):
        json.dump(t[k:k + PART], open(os.path.join(page, 'wasm', f'{w}.{n}.json'), 'w')); n += 1
    parts[w] = n
    os.remove(os.path.join(page, w))
shim = """<script>
(() => { const real = window.fetch.bind(window), packed = %s; window.mmPacked = packed;
  const bytes = t => { if (Uint8Array.fromBase64) return Uint8Array.fromBase64(t); const s = atob(t), b = new Uint8Array(s.length); for (let i = 0; i < s.length; i++) b[i] = s.charCodeAt(i); return b; };
  const get = n => Promise.all([...Array(packed[n]).keys()].map(async k => (await real('wasm/' + n + '.' + k + '.json')).json())).then(ps => bytes(ps.join('')));
  // MM-P3: the app's WebAssembly files start downloading together, now, instead of one after the other as the app
  // asks for them (the sound thread's engine is fetched by its worker, so it is left out)
  const early = {}; for (const n in packed) if (n.endsWith('.wasm') && n !== 'mmengine.wasm') early[n] = get(n);
  window.fetch = async (u, o) => { const s = String(u && u.url || u), n = s.split('/').pop().split('?')[0];
    if (packed[n]) { const b = await (early[n] || get(n));
      return new Response(b, { headers: { 'Content-Type': n.endsWith('.wasm') ? 'application/wasm' : 'font/ttf' } }); }
    return real(u, o); }; })();
</script>
<script src="mm.js"></script>""" % json.dumps(parts)
ix = os.path.join(page, 'index.html'); h = open(ix).read()
if '<script src="mm.js"></script>' not in h: raise SystemExit('mm.js tag not found')
# the shim goes first, before the page's own script fetches the fonts
i = h.index('<script>')
h = h[:i] + shim.replace('<script src="mm.js"></script>', '') + h[i:]
open(ix, 'w').write(h)
print(len(packs), 'packs,', len(big), 'big files in', sum(parts.values()), 'parts')
