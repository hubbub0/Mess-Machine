"""Dec 23 (MM-P217, Tyler approved "one icon, one meaning"): three new icons in the same 32 px pen style.
Headphones (Hear me live: your voice back in your ears), a stopwatch (the delay test: how late the sound comes back)
and a clamp (the XY's Hold: it clamps the dot where you let go, so it no longer borrows the note Hold's open hand).
Export just these with:
    python3 -c "import icons_dec23 as m; m.export('../../ui/src/commonMain/composeResources/drawable')"
or look at them big with: python3 icons_dec23.py sheet out.png
"""
from lib import *

D = {}
def add(cat, name):
    def deco(f): D[name] = (cat, f); return f
    return deco

@add('place', 'Headphones')
def _():
    im, d = new()
    # the band: a thick arc over the top, cream with an ink edge, a pink cushion strip on its underside
    d.arc([70, 40, 442, 420], 180, 360, fill=K, width=78)
    d.arc([86, 56, 426, 404], 184, 356, fill=CR, width=46)
    d.arc([112, 84, 400, 378], 200, 340, fill=P, width=14)
    # two fat ear cups, pink with a dark speaker face and a stitched rim
    for x0 in (36, 336):
        rect(d, [x0, 236, x0 + 140, 470], P, r=46)
        d.rounded_rectangle([x0 + 30, 266, x0 + 110, 440], 30, fill=PD)
        for y in range(286, 430, 34):
            d.line([(x0 + 14, y), (x0 + 14, y + 16)], fill=CR, width=10)
    # a little sound coming out of the left cup
    line(d, [(212, 300), (236, 330), (212, 360)], T, 20)
    return im

@add('place', 'Stopwatch')
def _():
    im, d = new()
    # the crown and the side button
    rect(d, [216, 8, 296, 66], G, r=12)
    rect(d, [236, 56, 276, 96], GD, w=16)
    poly(d, [(388, 92), (430, 54), (466, 92), (424, 130)], G)
    # the case: a cream face in a yellow rim
    ell(d, [56, 86, 456, 486], Y)
    ell(d, [98, 128, 414, 444], CR)
    # tick marks round the face
    import math
    for i in range(12):
        a = i * math.pi / 6
        r0, r1 = (122, 150) if i % 3 else (112, 150)
        cx, cy = 256, 286
        d.line([(cx + r0 * math.sin(a), cy - r0 * math.cos(a)), (cx + r1 * math.sin(a), cy - r1 * math.cos(a))], fill=K, width=14)
    # the hand, swept to a quarter past, a red tip: how late the sound came back
    line(d, [(256, 286), (360, 230)], R, 26)
    d.ellipse([232, 262, 280, 310], fill=K)
    return im

@add('shape', 'XY hold')
def _():
    im, d = new()
    # a C-clamp: a fat orange frame open on the right (top jaw, spine, bottom jaw)
    poly(d, [(60, 70), (400, 70), (400, 160), (160, 160), (160, 352), (400, 352), (400, 442), (60, 442)], OR)
    # the screw down through the top jaw, its T handle on top, a foot at the bottom
    rect(d, [292, 20, 340, 262], G, w=16)
    rect(d, [216, 6, 416, 50], GD, w=16, r=16)
    rect(d, [262, 250, 370, 286], GD, r=8)
    # what it holds: the XY's dot, squashed flat between the foot and the bottom jaw
    ell(d, [240, 282, 470, 356], CR)
    d.ellipse([334, 300, 376, 338], fill=P)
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
        tiles = [tile(f(), P if cat == 'place' else T).resize((320, 320), Image.NEAREST) for cat, f in D.values()]
        sh = Image.new('RGB', (20 + 340 * len(tiles), 360), BG)
        for i, t in enumerate(tiles): sh.paste(t, (20 + 340 * i, 20), t)
        sh.save(sys.argv[2])
