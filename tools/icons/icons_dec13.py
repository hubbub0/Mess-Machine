"""Dec 13 (MM-P75, Tyler accepted the design review): Play is a plain triangle and Stop a plain square, so the two
read in a split second mid-song (the old ones read as a flag and a robot); the Synth tab is the synth's own toothy
Mouth instead of a gear-edged knob (Menu keeps the only gear); the Menu sheet gets Screwdriver (Settings) and
Account. Same 32 px style as the rest. Export just these with:
    python3 -c "import icons_dec13 as m; m.export('../../ui/src/commonMain/composeResources/drawable')"
"""
from lib import *
import math

D = {}
def add(cat, name):
    def deco(f): D[name] = (cat, f); return f
    return deco

@add('transport', 'Play')
def _():
    im, d = new(); poly(d, [(120, 60), (120, 452), (452, 256)], P); return im

@add('transport', 'Stop')
def _():
    im, d = new(); rect(d, [80, 80, 432, 432], T, r=44); return im

@add('place', 'Synth')
def _():
    # the Synth page's MOUTH: a lime jaw, a dark maw, cream fangs top and bottom, a pink tongue
    im, d = new()
    ell(d, [30, 90, 482, 422], GR)
    d.ellipse([90, 150, 422, 362], fill=K)
    for i in range(6):
        x = 120 + i * 48
        d.polygon([(x, 165), (x + 44, 165), (x + 22, 230)], fill=CR)
        d.polygon([(x + 10, 347), (x + 54, 347), (x + 32, 290)], fill=CR)
    d.chord([180, 280, 332, 400], 180, 360, fill=P)
    d.ellipse([30, 90, 482, 422], outline=K, width=LW)
    return im

def _rot(pts, a, cx=256, cy=256):
    c, s = math.cos(a), math.sin(a)
    return [(cx + (x - cx) * c - (y - cy) * s, cy + (x - cx) * s + (y - cy) * c) for x, y in pts]

@add('tool', 'Screwdriver')
def _():
    im, d = new(); a = math.radians(-45)
    poly(d, _rot([(200, 40), (312, 40), (312, 230), (200, 230)], a), Y)          # handle
    poly(d, _rot([(212, 230), (300, 230), (300, 262), (212, 262)], a), G)        # collar
    poly(d, _rot([(238, 262), (274, 262), (274, 430), (238, 430)], a), CR)       # shaft
    poly(d, _rot([(238, 430), (274, 430), (262, 478), (250, 478)], a), G)        # tip
    for y in (90, 140, 190): line(d, _rot([(230, y), (282, y)], a), YD, 14)       # grip lines
    return im

@add('tool', 'Account')
def _():
    im, d = new()
    rect(d, [50, 110, 462, 402], CR, r=36)                                         # a member card
    ell(d, [100, 160, 220, 280], PU)                                               # head
    d.chord([80, 270, 240, 430], 180, 360, fill=PU); d.arc([80, 270, 240, 430], 180, 360, fill=K, width=18)
    for y in (190, 250, 310): line(d, [(270, y), (410, y)], G, 22)                 # name lines
    return im

def export(out):
    import re
    for name, (cat, f) in D.items():
        t = tile(f(), (0, 0, 0, 0))
        slug = 'ic_' + re.sub(r'[^a-z0-9]+', '_', name.lower()).strip('_')
        t.save(f'{out}/{slug}.png')
        print(slug)
