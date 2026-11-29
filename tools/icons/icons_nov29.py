"""Nov 29 (Tyler's review: the Sample sheet "feels undone ... please build a pack"): the Sample sheet's icons.
Pizza slices for Equal chop, a meat cleaver for Auto, and the rest, in the same 32 px style. Imported by icons.py.
Every one of these is new and waits on Tyler's review (the Nov 29 icon review page)."""
from lib import *

I_NEW = []


def _reg(I, icon):
    def add(cat, name):
        def deco(f):
            I_NEW.append(name)
            return icon(cat, name)(f)
        return deco
    return add


def register(I, icon):
    add = _reg(I, icon)

    # ---------- pizzas: Equal chop, 2 / 4 / 8 / 16 slices ----------
    def pizza(n):
        def f():
            im, d = new()
            ell(d, [40, 40, 472, 472], YD)                       # the crust
            ell(d, [84, 84, 428, 428], (255, 214, 92), w=0)      # the cheese
            for (x, y, r) in [(170, 180, 34), (320, 160, 30), (300, 320, 36), (180, 330, 28), (250, 250, 24)]:
                ell(d, [x - r, y - r, x + r, y + r], R, w=12)    # pepperoni
            for i in range(n):
                a = math.radians(-90 + 360 * i / n)
                line(d, [(256, 256), (256 + 216 * math.cos(a), 256 + 216 * math.sin(a))], K, 22 if n < 16 else 14)
            ell(d, [40, 40, 472, 472], None)
            return im
        return f
    for n in (2, 4, 8, 16):
        add('tool', f'Pizza {n}')(pizza(n))

    @add('tool', 'Cleaver')
    def _():
        # Auto (by hits): a meat cleaver, its blade bitten into a chopping block
        im, d = new()
        rect(d, [30, 360, 482, 480], YD, r=20)                   # the block
        line(d, [(70, 420), (440, 420)], (150, 96, 20), 12)
        poly(d, [(60, 200), (300, 60), (380, 200), (150, 400)], CR)   # the blade, tipped, its edge in the block
        poly(d, [(60, 200), (300, 60), (322, 98), (84, 238)], G, w=0)
        line(d, [(60, 200), (300, 60), (380, 200), (150, 400), (60, 200)], K, LW)
        ell(d, [110, 190, 170, 250], BG, w=16)                   # the hole
        line(d, [(350, 140), (470, 70)], K, 70); line(d, [(350, 140), (470, 70)], R, 44)   # the handle
        d.ellipse([230, 200, 266, 236], fill=K)                  # an eye on the blade
        return im

    @add('tool', 'Sausage')
    def _():
        # By note: sausage links, each link a note head
        im, d = new()
        for i, (x, y) in enumerate([(110, 330), (256, 230), (402, 330)]):
            ell(d, [x - 90, y - 70, x + 90, y + 70], P)
            shade(d, [x - 90, y - 70, x + 90, y + 70], PD, 20, 160)
            ell(d, [x - 90, y - 70, x + 90, y + 70], None)
            line(d, [(x + 60, y - 40), (x + 60, y - 200)], K, 26)    # the note's stem
        line(d, [(190, 300), (180, 270)], CR, 18); line(d, [(330, 270), (330, 300)], CR, 18)   # the twists
        return im

    @add('tool', 'Finger')
    def _():
        # Tap the wave: a finger with an eye on its tip
        im, d = new()
        line(d, [(40, 420), (120, 360), (200, 440), (280, 300), (360, 460), (472, 380)], T, 30)   # the wave
        rect(d, [200, 60, 330, 330], CR, r=64)
        rect(d, [200, 230, 330, 330], (230, 200, 180), r=64)
        rect(d, [200, 60, 330, 330], None, r=64)
        eye(d, 265, 140, 48)
        return im

    @add('tool', 'Chop to pads')
    def _():
        im, d = new()
        for i, (x, y) in enumerate([(50, 250), (270, 250), (50, 380), (270, 380)]):
            rect(d, [x, y, x + 190, y + 110], [Y, P, T, PU][i], r=20)
        poly(d, [(150, 40), (380, 40), (390, 210), (160, 210)], CR)     # the cleaver coming down
        rect(d, [380, 60, 480, 110], R, r=18)
        d.ellipse([290, 110, 320, 140], fill=K)
        return im

    @add('tool', 'Join')
    def _():
        # Join the slices: a stitched seam
        im, d = new()
        rect(d, [40, 120, 250, 392], T, r=30)
        rect(d, [262, 120, 472, 392], P, r=30)
        line(d, [(256, 100), (256, 412)], K, 26)
        for y in range(140, 400, 56):
            line(d, [(210, y), (302, y + 26)], CR, 18)
            line(d, [(210, y), (302, y + 26)], K, 6)
        return im

    @add('sound', 'Tuning fork')
    def _():
        # Re-pitch: a grinning tuning fork
        im, d = new()
        line(d, [(176, 60), (176, 300)], G, 70); line(d, [(336, 60), (336, 300)], G, 70)
        d.arc([176 - 35, 140, 336 + 35, 380], 0, 180, fill=G, width=70)
        line(d, [(256, 380), (256, 480)], G, 60)
        line(d, [(176, 60), (176, 300)], K, 14); line(d, [(336, 60), (336, 300)], K, 14)
        d.arc([200, 230, 312, 330], 20, 160, fill=K, width=18)       # the grin
        d.ellipse([214, 220, 236, 242], fill=K); d.ellipse([276, 220, 298, 242], fill=K)
        for x in (90, 422):
            line(d, [(x, 120), (x + (30 if x < 256 else -30), 170)], Y, 18)
        return im

    @add('sound', 'Taffy')
    def _():
        # Stretch: pulled taffy
        im, d = new()
        poly(d, [(40, 180), (150, 150), (256, 240), (362, 150), (472, 180), (472, 330), (362, 360), (256, 270), (150, 360), (40, 330)], P)
        line(d, [(80, 230), (430, 230)], CR, 14); line(d, [(80, 290), (430, 290)], CR, 14)
        return im

    @add('tool', 'Snake')
    def _():
        # Let go: Loop, a snake eating its tail
        im, d = new()
        d.arc([70, 70, 442, 442], 40, 360, fill=K, width=96)
        d.arc([70, 70, 442, 442], 40, 360, fill=GR, width=64)
        poly(d, [(360, 300), (470, 340), (400, 420), (330, 380)], GR)      # the head biting the tail
        d.ellipse([400, 340, 424, 364], fill=K)
        return im

    @add('tool', 'Rat tail')
    def _():
        # Let go: Hold the tail
        im, d = new()
        line(d, [(80, 120), (180, 200), (260, 180), (360, 260), (440, 420)], (230, 170, 180), 30)
        rect(d, [40, 60, 180, 200], CR, r=50)                     # the hand holding it
        line(d, [(70, 110), (150, 110)], K, 14); line(d, [(70, 150), (150, 150)], K, 14)
        return im

    @add('tool', 'Match')
    def _():
        # Let go: Play once, a single match
        im, d = new()
        line(d, [(130, 460), (330, 170)], YD, 46)
        ell(d, [290, 110, 390, 210], R)
        poly(d, [(340, 30), (420, 120), (390, 200), (300, 160), (310, 90)], Y)   # the flame
        return im

    @add('tool', 'Ghost')
    def _():
        # Let go: Sustain, a ghost breathing out
        im, d = new()
        poly(d, [(80, 470), (80, 200), (130, 90), (256, 50), (382, 90), (432, 200), (432, 470), (370, 420), (310, 470), (256, 420), (200, 470), (140, 420)], CR)
        d.ellipse([160, 180, 220, 260], fill=K); d.ellipse([292, 180, 352, 260], fill=K)
        ell(d, [226, 300, 286, 370], K, w=0)
        for i, x in enumerate((330, 390, 440)):
            line(d, [(x, 330 - i * 20), (x + 30, 300 - i * 20)], T, 16)
        return im

    @add('tool', 'Coffin')
    def _():
        # Fit to bars: a coffin stretched to size
        im, d = new()
        poly(d, [(150, 40), (362, 40), (420, 160), (362, 472), (150, 472), (92, 160)], YD)
        line(d, [(256, 120), (256, 300)], CR, 26); line(d, [(196, 180), (316, 180)], CR, 26)
        line(d, [(20, 256), (70, 256)], P, 18); line(d, [(442, 256), (492, 256)], P, 18)    # the stretch arrows
        poly(d, [(20, 256), (60, 220), (60, 292)], P, w=0); poly(d, [(492, 256), (452, 220), (452, 292)], P, w=0)
        return im

    @add('tool', 'Steamroller')
    def _():
        # Normalize: flattens everything to one height
        im, d = new()
        rect(d, [200, 140, 440, 320], Y, r=24)
        ell(d, [40, 220, 250, 430], G)
        ell(d, [330, 300, 470, 440], G)
        line(d, [(20, 470), (492, 470)], K, 30)
        rect(d, [280, 170, 400, 240], CR, w=16, r=12)
        return im

    @add('tool', 'Cork')
    def _():
        # Choke: a cork jammed in a bottle
        im, d = new()
        poly(d, [(200, 160), (312, 160), (312, 220), (400, 300), (400, 470), (112, 470), (112, 300), (200, 220)], GR)
        rect(d, [190, 40, 322, 170], YD, r=16)
        line(d, [(220, 80), (290, 80)], (150, 96, 20), 12); line(d, [(220, 125), (290, 125)], (150, 96, 20), 12)
        return im

    @add('sound', 'Fang')
    def _():
        # Attack
        im, d = new()
        poly(d, [(60, 80), (452, 80), (452, 170), (60, 170)], P)
        poly(d, [(120, 160), (220, 160), (170, 440)], CR)
        poly(d, [(292, 160), (392, 160), (342, 440)], CR)
        return im

    @add('sound', 'Balloon')
    def _():
        # Release: a balloon drifting off
        im, d = new()
        ell(d, [140, 40, 400, 330], R)
        shade(d, [140, 40, 400, 330], RD, 20, 160)
        ell(d, [140, 40, 400, 330], None)
        poly(d, [(250, 330), (290, 330), (270, 360)], R)
        line(d, [(270, 360), (230, 420), (290, 470)], K, 14)
        d.ellipse([200, 100, 240, 150], fill=W)
        return im

    @add('sound', 'Side eye')
    def _():
        # Pan: an eye looking sideways
        im, d = new()
        poly(d, [(30, 256), (150, 150), (362, 150), (482, 256), (362, 362), (150, 362)], CR)
        ell(d, [300, 186, 440, 326], T)
        d.ellipse([350, 226, 410, 286], fill=K)
        line(d, [(30, 256), (150, 150), (362, 150), (482, 256)], K, 30)
        return im

    @add('tool', 'Ear')
    def _():
        # Hear it: a big ear, an eyeball where the hole is
        im, d = new()
        ell(d, [90, 30, 430, 480], (240, 180, 160))
        shade(d, [90, 30, 430, 480], (200, 130, 120), 20, 160)
        ell(d, [90, 30, 430, 480], None)
        d.arc([150, 90, 380, 400], 160, 380, fill=(190, 110, 100), width=34)
        eye(d, 270, 260, 80)
        return im

    @add('tool', 'Magnifier')
    def _():
        # Zoom
        im, d = new()
        line(d, [(330, 330), (470, 470)], K, 70); line(d, [(330, 330), (470, 470)], YD, 40)
        ell(d, [40, 40, 360, 360], TL)
        eye(d, 200, 200, 80)
        ell(d, [40, 40, 360, 360], None)
        return im

    @add('tool', 'Magnet')
    def _():
        # Snap to zero
        im, d = new()
        d.arc([80, 60, 432, 412], 180, 360, fill=K, width=140)
        d.arc([80, 60, 432, 412], 180, 360, fill=R, width=100)
        rect(d, [80, 236, 180, 330], R); rect(d, [332, 236, 432, 330], R)
        rect(d, [80, 330, 180, 440], CR); rect(d, [332, 330, 432, 440], CR)
        return im

    @add('tool', 'Toss')
    def _():
        # Toss from the Workbench: a bin whose lid is a mouth
        im, d = new()
        poly(d, [(100, 220), (412, 220), (380, 480), (132, 480)], G)
        line(d, [(190, 280), (200, 440)], GD, 18); line(d, [(256, 280), (256, 440)], GD, 18); line(d, [(322, 280), (312, 440)], GD, 18)
        poly(d, [(70, 200), (442, 200), (420, 60), (92, 140)], GD)   # the lid, hinged open
        for i, x in enumerate(range(100, 420, 64)):
            poly(d, [(x, 200), (x + 52, 200), (x + 26, 250)], W, w=12)    # bottom teeth
        return im

    @add('tool', 'Skull')
    def _():
        # Reset everything
        im, d = new()
        ell(d, [80, 40, 432, 380], CR)
        rect(d, [160, 330, 352, 450], CR, r=30)
        d.ellipse([140, 160, 240, 260], fill=K); d.ellipse([272, 160, 372, 260], fill=K)
        poly(d, [(256, 270), (226, 320), (286, 320)], K, w=0)
        for x in (200, 256, 312): line(d, [(x, 380), (x, 450)], K, 14)
        return im

    @add('tool', 'Clay')
    def _():
        # the Shape tab: a lump of clay with a thumbprint
        im, d = new()
        poly(d, [(60, 400), (90, 220), (190, 120), (330, 110), (430, 200), (460, 400), (350, 460), (170, 460)], (230, 130, 90))
        for r in (40, 70, 100):
            d.arc([256 - r, 260 - r, 256 + r, 260 + r], 200, 340, fill=(150, 80, 50), width=12)
        return im
