"""Dec 28 (MM-P253, Tyler approved "the Live mic Rec key gets the mic drawing and its own face"): a microphone
with a stitched face, in the same 32 px pen style, so the Live room's Rec is not a second copy of the top bar's red dot.
Export just this with:
    python3 -c "import icons_dec28 as m; m.export('../../ui/src/commonMain/composeResources/drawable')"
or look at it big with: python3 icons_dec28.py sheet out.png
"""
from lib import *

D = {}
def add(cat, name):
    def deco(f): D[name] = (cat, f); return f
    return deco

@add('record', 'Mic')
def _():
    im, d = new()
    # the stand's foot and the handle: dark worn metal
    rect(d, [150, 430, 362, 486], GD, r=18)
    rect(d, [212, 300, 300, 440], G, r=14)
    d.line([(236, 316), (236, 424)], fill=CR, width=12)
    # the head: a round cream grille with a red record band
    ell(d, [86, 24, 426, 336], CR)
    for (x, y) in [(150, 96), (362, 96), (130, 176), (382, 176)]:
        d.ellipse([x - 12, y - 12, x + 12, y + 12], fill=G)
    rect(d, [96, 248, 416, 300], R, w=18)
    # its face: two big eyes and a stitched mouth
    eye(d, 200, 132, 44, iris=R)
    eye(d, 312, 132, 44, iris=R)
    line(d, [(176, 212), (336, 212)], K, 22)
    for x in (202, 256, 310):
        d.line([(x, 188), (x, 236)], fill=K, width=18)
    return im

def export(out):
    import re
    for name, (cat, f) in D.items():
        t = tile(f(), (0, 0, 0, 0))
        slug = 'ic_' + re.sub(r'[^a-z0-9]+', '_', name.lower()).strip('_')
        t.save(f'{out}/{slug}.png')
        print(slug)

if __name__ == '__main__':
    import sys
    if len(sys.argv) > 2 and sys.argv[1] == 'sheet':
        tiles = [tile(f(), R).resize((320, 320), Image.NEAREST) for cat, f in D.values()]
        sh = Image.new('RGB', (20 + 340 * len(tiles), 360), BG)
        for i, t in enumerate(tiles): sh.paste(t, (20 + 340 * i, 20), t)
        sh.save(sys.argv[2])
