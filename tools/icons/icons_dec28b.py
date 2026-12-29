"""Dec 28 (MM-DS3, Tyler: "You can implement the icons but we will review and change some of them afterwards"):
drawings for the action keys that only had words, in the same 32 px pen style. First drafts for Tyler's review.
Export with:
    python3 -c "import icons_dec28b as m; m.export('../../ui/src/commonMain/composeResources/drawable')"
or look at them big with: python3 icons_dec28b.py sheet out.png
"""
from lib import *

D = {}
def add(cat, name):
    def deco(f): D[name] = (cat, f); return f
    return deco

@add('record', 'Automation')
def _():
    im, d = new()
    # a knob caught mid-turn, with a record dot: its moves get written down
    ell(d, [40, 110, 400, 470], G)
    ell(d, [110, 180, 330, 400], CR)
    line(d, [(220, 290), (300, 200)], K, 36)
    ell(d, [320, 30, 490, 200], R)
    return im

@add('tool', 'Backup')
def _():
    im, d = new()
    # a safe: everything you made, locked away
    rect(d, [50, 60, 462, 430], G, r=36)
    rect(d, [104, 114, 408, 376], GD, r=18)
    ell(d, [190, 180, 322, 312], Y)
    line(d, [(256, 246), (256, 196)], K, 22)
    rect(d, [80, 430, 170, 482], K); rect(d, [342, 430, 432, 482], K)
    return im

@add('tool', 'Open backup')
def _():
    im, d = new()
    # the safe's door swung open, an arrow coming out
    rect(d, [150, 150, 472, 470], G, r=30)
    rect(d, [200, 200, 422, 420], K, w=0, r=12)
    poly(d, [(150, 150), (40, 90), (40, 410), (150, 470)], GD)
    poly(d, [(310, 30), (420, 150), (350, 150), (350, 330), (270, 330), (270, 150), (200, 150)], GR)
    return im

@add('tool', 'Phone check')
def _():
    im, d = new()
    rect(d, [120, 26, 392, 486], G, r=44)
    d.rounded_rectangle([156, 76, 356, 420], 14, fill=K)
    line(d, [(186, 250), (240, 316), (330, 170)], GR, 48)
    return im

@add('tool', 'Speaker')
def _():
    im, d = new()
    poly(d, [(40, 190), (150, 190), (270, 70), (270, 442), (150, 322), (40, 322)], CR)
    d.arc([220, 140, 400, 372], -60, 60, fill=K, width=58); d.arc([232, 152, 388, 360], -58, 58, fill=T, width=32)
    d.arc([230, 50, 500, 462], -55, 55, fill=K, width=58); d.arc([242, 62, 488, 450], -53, 53, fill=T, width=32)
    return im

@add('shape', 'Pull apart')
def _():
    im, d = new()
    # one blob pulled into two, strings still between them
    for y in (190, 256, 322): line(d, [(180, 256 + (y - 256) * .5), (332, 256 + (y - 256) * .5)], K, 30)
    ell(d, [16, 140, 226, 372], P)
    ell(d, [286, 140, 496, 372], T)
    for y in (223, 256, 289): line(d, [(200, y), (312, y)], CR, 12)
    eye(d, 110, 240, 40, iris=K); eye(d, 400, 240, 40, iris=K)
    return im

@add('shape', 'De-hiss')
def _():
    im, d = new()
    # a hissing snake, crossed out
    wave(d, lambda t: math.sin(t * 2 * math.pi), x0=80, x1=400, cy=256, amp=110, c=K, w=96)
    wave(d, lambda t: math.sin(t * 2 * math.pi), x0=80, x1=400, cy=256, amp=110, c=GR, w=52)
    ell(d, [370, 200, 480, 310], GR)
    d.ellipse([420, 236, 446, 262], fill=K)
    line(d, [(70, 450), (450, 60)], K, 64); line(d, [(70, 450), (450, 60)], R, 34)
    return im

@add('shape', 'Retrigger')
def _():
    im, d = new()
    # back to the start: a bar and an arrow curling round to it
    rect(d, [50, 90, 120, 430], Y)
    d.arc([130, 110, 450, 430], -150, 110, fill=K, width=74); d.arc([142, 122, 438, 418], -148, 108, fill=PU, width=44)
    poly(d, [(120, 250), (260, 170), (240, 330)], PU)
    return im

@add('source', 'Auto sample')
def _():
    im, d = new()
    # a mic that listens on its own: an eye for a head
    rect(d, [216, 300, 296, 430], G, r=12)
    rect(d, [150, 430, 362, 486], GD, r=16)
    eye(d, 256, 170, 150, iris=GR)
    return im

@add('play', 'Levels')
def _():
    im, d = new()
    # soft to hard: steps climbing
    for i, x in enumerate((40, 156, 272, 388)):
        rect(d, [x, 400 - i * 110, x + 96, 480], [T, GR, Y, R][i])
    return im

@add('tool', 'Route')
def _():
    im, d = new()
    # one cable in, forked two ways
    line(d, [(40, 256), (220, 256)], K, 80); line(d, [(40, 256), (220, 256)], Y, 44)
    line(d, [(220, 256), (330, 110), (470, 110)], K, 80); line(d, [(220, 256), (330, 110), (470, 110)], Y, 44)
    line(d, [(220, 256), (330, 402), (470, 402)], K, 80); line(d, [(220, 256), (330, 402), (470, 402)], G, 44)
    ell(d, [420, 60, 500, 160], Y)
    return im

@add('tool', 'Rename')
def _():
    im, d = new()
    # a luggage tag and a pen stroke
    poly(d, [(40, 256), (160, 120), (470, 120), (470, 392), (160, 392)], CR)
    d.ellipse([130, 226, 190, 286], fill=K)
    line(d, [(240, 220), (410, 220)], K, 30); line(d, [(240, 300), (350, 300)], K, 30)
    return im

@add('source', 'Swap')
def _():
    im, d = new()
    poly(d, [(40, 170), (190, 40), (190, 120), (470, 120), (470, 220), (190, 220), (190, 300)], GR)
    poly(d, [(472, 342), (322, 212), (322, 292), (42, 292), (42, 392), (322, 392), (322, 472)], P)
    return im

@add('tool', 'New mess')
def _():
    im, d = new()
    # a fresh splat with a plus
    ell(d, [60, 80, 430, 450], GR)
    for (x, y, r) in [(70, 110, 52), (420, 120, 44), (440, 400, 56), (90, 420, 40)]: ell(d, [x - r, y - r, x + r, y + r], GR)
    line(d, [(245, 160), (245, 370)], K, 60); line(d, [(140, 265), (350, 265)], K, 60)
    line(d, [(245, 176), (245, 354)], CR, 28); line(d, [(156, 265), (334, 265)], CR, 28)
    return im

@add('tool', 'Save mess')
def _():
    im, d = new()
    # a floppy disk
    poly(d, [(50, 50), (390, 50), (462, 122), (462, 462), (50, 462)], T)
    rect(d, [140, 50, 360, 190], CR); rect(d, [290, 76, 334, 164], K, w=0)
    rect(d, [120, 270, 392, 462], CR)
    line(d, [(170, 340), (342, 340)], K, 22); line(d, [(170, 400), (342, 400)], K, 22)
    return im

def _page(d, col=CR):
    poly(d, [(90, 30), (330, 30), (430, 130), (430, 482), (90, 482)], col)
    poly(d, [(330, 30), (430, 130), (330, 130)], G)

@add('tool', 'MIDI file')
def _():
    im, d = new()
    _page(d)
    d.arc([150, 210, 370, 430], 180, 360, fill=K, width=26)
    for (x, y) in [(176, 330), (212, 262), (260, 236), (308, 262), (344, 330)]: d.ellipse([x - 22, y - 22, x + 22, y + 22], fill=PU)
    return im

@add('tool', 'Stems')
def _():
    im, d = new()
    # each sound on its own: three tracks stacked
    for i, c in enumerate((P, Y, T)):
        rect(d, [50, 70 + i * 140, 462, 160 + i * 140], c, r=24)
        d.ellipse([84, 94 + i * 140, 126, 136 + i * 140], fill=K)
    return im

@add('tool', 'WAV')
def _():
    im, d = new()
    _page(d)
    wave(d, lambda t: math.sin(t * 4 * math.pi) * (1 - t * .6), x0=130, x1=390, cy=320, amp=90, c=K, w=40)
    wave(d, lambda t: math.sin(t * 4 * math.pi) * (1 - t * .6), x0=130, x1=390, cy=320, amp=90, c=T, w=18)
    return im

@add('tool', 'Pour')
def _():
    im, d = new()
    # a jar tipped over, a drop falling out
    poly(d, [(60, 150), (280, 60), (360, 250), (140, 340)], SK)
    poly(d, [(280, 60), (340, 36), (420, 226), (360, 250)], G)
    poly(d, [(410, 290), (460, 400), (410, 450), (360, 400)], P)
    line(d, [(120, 200), (250, 146)], W, 20)
    return im

@add('tool', 'Clip')
def _():
    im, d = new()
    # a clapper board with a play mark
    rect(d, [50, 190, 462, 470], CR, r=20)
    poly(d, [(50, 110), (450, 40), (466, 130), (66, 200)], K)
    for x in (120, 230, 340): poly(d, [(x, 104), (x + 50, 95), (x + 78, 152), (x + 28, 161)], CR, w=8)
    poly(d, [(210, 260), (340, 330), (210, 400)], R)
    return im

@add('tool', 'List')
def _():
    im, d = new()
    for i, c in enumerate((P, Y, T)):
        y = 110 + i * 146
        ell(d, [50, y - 46, 142, y + 46], c)
        line(d, [(200, y), (460, y)], K, 60); line(d, [(206, y), (454, y)], CR, 26)
    return im

@add('transport', 'Skip')
def _():
    im, d = new()
    poly(d, [(40, 90), (230, 256), (40, 422)], Y)
    poly(d, [(210, 90), (400, 256), (210, 422)], Y)
    rect(d, [400, 90, 470, 422], Y)
    return im

@add('place', 'To pad')
def _():
    im, d = new()
    # an arrow dropping into a pad
    rect(d, [60, 250, 452, 480], PU, r=30)
    poly(d, [(256, 400), (130, 250), (206, 250), (206, 30), (306, 30), (306, 250), (382, 250)], CR)
    return im

@add('tool', 'Key')
def _():
    im, d = new()
    ell(d, [30, 150, 250, 370], Y)
    d.ellipse([90, 220, 160, 290], fill=K)
    line(d, [(240, 260), (480, 260)], K, 76); line(d, [(246, 260), (468, 260)], Y, 40)
    line(d, [(380, 270), (380, 370)], K, 70); line(d, [(380, 280), (380, 356)], Y, 34)
    line(d, [(450, 270), (450, 340)], K, 60); line(d, [(450, 280), (450, 328)], Y, 26)
    return im

@add('place', 'Send')
def _():
    im, d = new()
    # a paper plane
    poly(d, [(30, 230), (482, 40), (330, 470), (240, 300)], CR)
    poly(d, [(240, 300), (482, 40), (200, 400)], G)
    return im

@add('source', 'Packs')
def _():
    im, d = new()
    # a crate of sounds
    rect(d, [50, 180, 462, 460], OR)
    line(d, [(50, 270), (462, 270)], K, 22); line(d, [(50, 366), (462, 366)], K, 22)
    line(d, [(190, 180), (190, 460)], K, 22); line(d, [(322, 180), (322, 460)], K, 22)
    ell(d, [110, 60, 230, 180], P); ell(d, [280, 40, 410, 170], T)
    return im

@add('tool', 'Refresh')
def _():
    im, d = new()
    d.arc([70, 70, 442, 442], 30, 300, fill=K, width=84); d.arc([82, 82, 430, 430], 32, 298, fill=SK, width=52)
    poly(d, [(300, 20), (470, 110), (310, 210)], SK)
    return im

@add('tool', 'Rough')
def _():
    im, d = new()
    # a fat pencil roughing it in
    poly(d, [(60, 452), (90, 330), (360, 60), (452, 152), (182, 422)], Y)
    poly(d, [(60, 452), (90, 330), (182, 422)], CR)
    poly(d, [(60, 452), (72, 404), (108, 440)], K, w=4)
    poly(d, [(360, 60), (400, 20), (492, 112), (452, 152)], P)
    return im

@add('play', 'Pick')
def _():
    im, d = new()
    # a ticked box
    rect(d, [50, 110, 400, 460], CR, r=30)
    line(d, [(130, 270), (230, 380), (470, 70)], K, 84); line(d, [(140, 280), (230, 366), (458, 86)], GR, 46)
    return im

@add('play', 'Smash')
def _():
    im, d = new()
    # a burst
    pts = []
    for i in range(16):
        a = i * math.pi / 8; r = 236 if i % 2 == 0 else 120
        pts.append((256 + r * math.cos(a), 256 + r * math.sin(a)))
    poly(d, pts, OR)
    ell(d, [176, 176, 336, 336], Y)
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
    COL = {'record': R, 'tool': CR, 'shape': T, 'source': GR, 'play': P, 'transport': Y, 'place': PU}
    if len(sys.argv) > 2 and sys.argv[1] == 'sheet':
        tiles = [tile(f(), (44, 40, 46)).resize((160, 160), Image.NEAREST) for cat, f in D.values()]
        cols = 8; rows = (len(tiles) + cols - 1) // cols
        sh = Image.new('RGB', (10 + 170 * cols, 10 + 170 * rows), BG)
        for i, t in enumerate(tiles): sh.paste(t, (10 + 170 * (i % cols), 10 + 170 * (i // cols)), t)
        sh.save(sys.argv[2])
