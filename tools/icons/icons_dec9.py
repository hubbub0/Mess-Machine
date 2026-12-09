"""Dec 9 (Tyler's review of build 318): Clone to (two sheep and a down arrow, MM-P39), Play loop (a snake biting its
tail) and Play song (a centipede, many segments for many loops, MM-P44), and GO (a stoplight with the green lamp lit,
MM-P58). Same 32 px style as the rest. Export just these with:
    python3 -c "import icons_dec9 as m; m.export('../../ui/src/commonMain/composeResources/drawable')"
"""
from lib import *
import math

D = {}
def add(cat, name):
    def deco(f): D[name] = (cat, f); return f
    return deco

def sheep(d, cx, cy, s):
    # wool: a ring of puffs
    for i in range(9):
        a = i / 9 * 2 * math.pi
        x = cx + math.cos(a) * s * 1.05; y = cy + math.sin(a) * s * .7
        r = s * .42
        ell(d, [x - r, y - r, x + r, y + r], CR, w=14)
    ell(d, [cx - s * 1.0, cy - s * .62, cx + s * 1.0, cy + s * .62], CR, o=CR, w=0)
    # face and legs
    ell(d, [cx + s * .7, cy - s * .95, cx + s * 1.75, cy + s * .35], K, o=CR, w=10)
    d.ellipse([cx + s * 1.25, cy - s * .55, cx + s * 1.5, cy - s * .3], fill=CR)
    poly(d, [(cx + s * .8, cy - s * .8), (cx + s * .45, cy - s * 1.15), (cx + s * .95, cy - s * 1.0)], K)
    for lx in (-.55, .45):
        line(d, [(cx + s * lx, cy + s * .62), (cx + s * lx, cy + s * 1.08)], K, 26)

@add('tool', 'Clone to')
def _():
    im, d = new()
    sheep(d, 120, 140, 78)
    sheep(d, 250, 270, 78)
    line(d, [(256, 380), (256, 470)], K, 44)
    poly(d, [(180, 430), (332, 430), (256, 505)], K)
    return im

@add('transport', 'Play loop')
def _():
    im, d = new()
    # a snake curled in a ring, its jaws on its own tail
    cx, cy, r = 256, 256, 170
    d.arc([cx - r, cy - r, cx + r, cy + r], 40, 330, fill=GR, width=74)
    d.arc([cx - r, cy - r, cx + r, cy + r], 40, 330, fill=K, width=12)
    d.arc([cx - r + 62, cy - r + 62, cx + r - 62, cy + r - 62], 40, 330, fill=K, width=12)
    # the head at the gap, mouth open round the tail tip
    hx, hy = cx + r * math.cos(math.radians(335)), cy + r * math.sin(math.radians(335))
    ell(d, [hx - 70, hy - 60, hx + 70, hy + 60], GR)
    poly(d, [(hx + 10, hy - 8), (hx + 80, hy - 40), (hx + 80, hy + 30)], RD)
    eye(d, hx - 18, hy - 20, 22, iris=Y)
    return im

@add('transport', 'Play song')
def _():
    im, d = new()
    # a centipede: a row of segments, legs under each, a head at the right
    for i in range(6):
        x = 70 + i * 62
        y = 290 + (18 if i % 2 else -18)
        for lx in (-14, 14):
            line(d, [(x + lx, y + 30), (x + lx * 2, y + 96)], K, 16)
        ell(d, [x - 44, y - 44, x + 44, y + 44], Y if i % 2 else YD)
    ell(d, [400, 200, 490, 300], RD)
    eye(d, 440, 236, 24, iris=Y)
    line(d, [(470, 210), (500, 140)], K, 14); line(d, [(440, 205), (440, 130)], K, 14)
    return im

@add('transport', 'Go')
def _():
    im, d = new()
    rect(d, [146, 30, 366, 482], G, r=50)
    for cy in (120, 256):
        ell(d, [196, cy - 58, 316, cy + 58], GD)
    # the lit green lamp
    ell(d, [182, 392 - 72, 330, 392 + 72], GR)
    d.ellipse([214, 392 - 44, 262, 392 - 4], fill=(210, 255, 180))
    return im

def export(out):
    import re
    for name, (cat, f) in D.items():
        t = tile(f(), (0, 0, 0, 0))
        slug = 'ic_' + re.sub(r'[^a-z0-9]+', '_', name.lower()).strip('_')
        t.save(f'{out}/{slug}.png')
        print(slug)


# ---------- MM-P45 (Dec 9): Song mode's letters, darker in style (not in colour): a worn stencil face, chipped,
# with slime dripping off the bottom like the Padiano's chord slime ----------
from PIL import ImageFont
import os, random
_STENCIL = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../ui/src/commonMain/composeResources/font/black_ops_one.ttf')

def worn_letter(ch, col, seed):
    rnd = random.Random(seed)
    im, d = new()
    f = ImageFont.truetype(_STENCIL, 400)
    bb = d.textbbox((0, 0), ch, font=f, stroke_width=24)
    x = (S - (bb[2] - bb[0])) / 2 - bb[0]; y = (S - (bb[3] - bb[1])) / 2 - bb[1] - 30
    d.text((x, y), ch, font=f, fill=col, stroke_width=24, stroke_fill=K)
    # drips off the letter's bottom edge, in its colour with an ink outline
    a = im.split()[3]
    box = a.getbbox()
    bottom = box[3]
    xs = sorted(rnd.sample(range(box[0] + 60, box[2] - 60, 20), 3))
    for i, dx in enumerate(xs):
        # find the letter's lowest coloured pixel in this column
        col_px = [yy for yy in range(box[1], bottom) if im.getpixel((dx, yy))[:3] == col]
        if not col_px: continue
        top = max(col_px) - 10
        ln = rnd.randint(50, 110) + i * 12
        w = rnd.randint(30, 42)
        rect(d, [dx - w // 2, top, dx + w // 2, top + ln], col, w=0)
        ell(d, [dx - w // 2 - 8, top + ln - w // 2, dx + w // 2 + 8, top + ln + w // 2 + 10], col, w=16)
        line(d, [(dx - w // 2, top + 18), (dx - w // 2, top + ln)], K, 16)
        line(d, [(dx + w // 2, top + 18), (dx + w // 2, top + ln)], K, 16)
    # chips: a few dark bites and scratches over the face
    for _ in range(3):
        cx = rnd.randint(box[0] + 40, box[2] - 40); cy = rnd.randint(box[1] + 40, box[1] + (bottom - box[1]) // 2)
        if im.getpixel((cx, cy))[:3] != col: continue
        line(d, [(cx - 34, cy - 10), (cx, cy + 14), (cx + 30, cy - 6)], K, 12)
    return im

for _i, (_ch, _c) in enumerate(zip('ABCDEFGH', [P, Y, T, PU, R, GR, TL, YD])):
    add('loop', 'Loop ' + _ch)((lambda ch=_ch, c=_c, s=_i: (lambda: worn_letter(ch, c, 9 + s)))())

# ---------- MM-P60 (Dec 9): the FAQ guy's talking frame: the same shield face with his jaw dropped open ----------
@add('tool', 'What the FAQ open')
def _():
    im, d = new()
    head = [(70, 70), (445, 30), (470, 280), (420, 430), (310, 495), (200, 480), (100, 380), (75, 230)]
    poly(d, head, T)
    poly(d, [(170, 450), (230, 360), (270, 430), (320, 330), (360, 420), (410, 320), (445, 390), (420, 430), (310, 495), (200, 480)], P, w=20)
    for x, y in [(160, 175), (360, 140)]: d.ellipse([x - 36, y - 36, x + 36, y + 36], fill=K)
    # the grin, opened: the top lip where it was, the bottom dropped about 70 px, a tongue showing
    d.polygon([(105, 250), (170, 215), (230, 260), (250, 300), (320, 290), (375, 225), (425, 165), (440, 250), (410, 380), (320, 450), (225, 445), (170, 390), (140, 330), (115, 310)], fill=K)
    d.ellipse([230, 370, 350, 450], fill=(205, 60, 95))
    d.polygon([(255, 302), (315, 294), (285, 345)], fill=CR); d.polygon([(330, 282), (372, 232), (375, 292)], fill=CR)
    d.line(head + [head[0]], fill=K, width=LW, joint='curve'); im.info['noshade'] = True; return im

if __name__ == '__main__':
    import sys
    export(sys.argv[1])
