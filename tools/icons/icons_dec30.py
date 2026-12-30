"""Dec 30 (MM-DS11, Tyler: "all as picked for the twelve cards"): drawings for the five built-in XY presets and Pitch
scale steps, in the same 32 px pen style as MM-DS3. First drafts for Tyler to redraw.
Export with:
    python3 -c "import icons_dec30 as m; m.export('../../ui/src/commonMain/composeResources/drawable')"
or look at them big with: python3 icons_dec30.py sheet out.png
"""
from lib import *

D = {}
def add(cat, name):
    def deco(f): D[name] = (cat, f); return f
    return deco

@add('shape', 'XY sweep')
def _():
    im, d = new()
    # a filter's curve with its resonant bump, and an arrow sweeping it along
    pts = [(30, 250), (150, 250), (230, 240), (280, 190), (310, 50), (340, 190), (380, 300), (482, 330)]
    line(d, pts, K, 84); line(d, pts, T, 44)
    poly(d, [(60, 400), (320, 400), (320, 340), (470, 430), (320, 510), (320, 460), (60, 460)], Y)
    return im

@add('shape', 'XY dub')
def _():
    im, d = new()
    # one hit and its echoes going off into the distance, each smaller and fainter
    ell(d, [24, 150, 236, 362], P)
    ell(d, [246, 186, 386, 326], PD)
    ell(d, [400, 222, 470, 292], PU)
    ell(d, [470, 244, 506, 280], PUD, w=10)
    return im

@add('shape', 'XY bend')
def _():
    im, d = new()
    # a string pushed up out of its line, the arrow saying up
    line(d, [(20, 420), (150, 420)], K, 34)
    pts = [(140, 420), (220, 400), (290, 330), (330, 230), (350, 160)]
    line(d, pts, K, 84); line(d, pts, OR, 44)
    poly(d, [(350, 30), (450, 170), (390, 170), (380, 220), (320, 210), (320, 160), (260, 150)], OR)
    ell(d, [90, 380, 170, 460], CR)
    return im

@add('shape', 'XY lo-fi')
def _():
    im, d = new()
    # a wave chewed into steps, with crumbs falling off it
    pts = [(30, 300), (30, 120), (170, 120), (170, 220), (290, 220), (290, 400), (410, 400), (410, 260), (490, 260)]
    line(d, pts, K, 96); line(d, pts, GR, 52)
    for b in ([80, 330, 150, 400], [190, 420, 250, 480]): rect(d, b, Y, w=18)
    return im

@add('shape', 'XY scrub')
def _():
    im, d = new()
    # a waveform with the play line held in it, and the arrows that drag it back and forth
    rect(d, [40, 110, 472, 380], GD, r=26)
    for i, h in enumerate([40, 90, 60, 110, 70, 30, 100, 50, 80]):
        x = 90 + i * 42; line(d, [(x, 275 - h), (x, 275 + h)], TL, 18)
    line(d, [(256, 110), (256, 440)], K, 50); line(d, [(256, 120), (256, 430)], Y, 24)
    poly(d, [(20, 455), (150, 405), (150, 505)], Y); poly(d, [(492, 455), (362, 405), (362, 505)], Y)
    return im

@add('play', 'Scale steps')
def _():
    im, d = new()
    # a short staircase of notes, each one a step up
    pts = [(20, 490), (20, 400), (180, 400), (180, 270), (340, 270), (340, 140), (492, 140)]
    line(d, pts, K, 56); line(d, pts, CR, 24)
    for x, y in ((100, 330), (260, 200), (420, 70)):
        line(d, [(x + 50, y + 10), (x + 50, y - 150)], K, 26)
        ell(d, [x - 66, y - 44, x + 62, y + 46], Y)
    return im

def export(out):
    import re
    for name, (cat, f) in D.items():
        t = tile(f(), (0, 0, 0, 0))
        slug = 'ic_' + re.sub(r'[^a-z0-9]+', '_', name.lower()).strip('_')
        t.save(f'{out}/{slug}.png')
    print(len(D), 'icons')

if __name__ == '__main__':
    import sys
    if len(sys.argv) > 2 and sys.argv[1] == 'sheet':
        tiles = [tile(f(), (44, 40, 46)).resize((160, 160), Image.NEAREST) for cat, f in D.values()]
        cols = 6; rows = (len(tiles) + cols - 1) // cols
        sh = Image.new('RGB', (10 + 170 * cols, 10 + 170 * rows), BG)
        for i, t in enumerate(tiles): sh.paste(t, (10 + 170 * (i % cols), 10 + 170 * (i // cols)), t)
        sh.save(sys.argv[2])
