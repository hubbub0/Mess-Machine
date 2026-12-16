"""Dec 15 (Tyler's 30 minute walkthrough): the icon pass. Every control that was still a word, a letter (H, MTH) or a
dot gets a picture in the same 32 px pen style as the rest, plus options where he asked for options (Play and Stop
with more spice, three Octave Puss reworks) and the dumpster frame for every clear. Drawn here, not wired into the app
yet: the set goes to Tyler (and a GPT pass) first. Sheet: python3 icons_dec15.py sheet out.png
"""
from lib import *
import math, re, sys

D = {}          # name -> (category, draw function, where it lives)
def add(cat, name, where=''):
    def deco(f): D[name] = (cat, f, where); return f
    return deco

# ---------- small helpers ----------
def rot(pts, a, cx=256, cy=256):
    c, s = math.cos(a), math.sin(a)
    return [(cx + (x - cx) * c - (y - cy) * s, cy + (x - cx) * s + (y - cy) * c) for x, y in pts]

def note(d, x, y, r=46, stem=150, col=K, flag=False):
    """a quarter note: head centred at x,y, stem up on the right"""
    d.ellipse([x - r * 1.15, y - r * .8, x + r * 1.15, y + r * .8], fill=col)
    d.rectangle([x + r * 1.15 - 18, y - stem, x + r * 1.15, y], fill=col)
    if flag: d.polygon([(x + r * 1.15, y - stem), (x + r * 1.15 + 70, y - stem + 60), (x + r * 1.15, y - stem + 50)], fill=col)

def arrow(d, a, b, col=K, w=34, head=60):
    line(d, [a, b], col, w)
    ang = math.atan2(b[1] - a[1], b[0] - a[0])
    p1 = (b[0] - head * math.cos(ang - .5), b[1] - head * math.sin(ang - .5))
    p2 = (b[0] - head * math.cos(ang + .5), b[1] - head * math.sin(ang + .5))
    d.polygon([b, p1, p2], fill=col)

def keys(d, x0, y0, x1, y1, black=True):
    """a little piano: cream keys with ink lines, black keys on top"""
    rect(d, [x0, y0, x1, y1], CR, r=20)
    n = 5; w = (x1 - x0) / n
    for i in range(1, n): line(d, [(x0 + i * w, y0 + 10), (x0 + i * w, y1 - 10)], K, 14)
    if black:
        for i in (1, 2, 4):
            bx = x0 + i * w
            d.rectangle([bx - w * .3, y0 + 10, bx + w * .3, y0 + (y1 - y0) * .58], fill=K)

def spring(d, x0, x1, y0, y1, col=G, coils=5, w=30):
    pts = []
    for i in range(coils * 20 + 1):
        t = i / (coils * 20)
        pts.append((x0 + (x1 - x0) * (.5 + .5 * math.sin(t * coils * 2 * math.pi)), y0 + (y1 - y0) * t))
    line(d, pts, K, w + 18); line(d, pts, col, w)

def dumpster(d, inner=None, lid=True):
    """the clear frame: a red dumpster seen from the front, the thing being thrown away drawn inside"""
    poly(d, [(40, 150), (472, 150), (440, 470), (72, 470)], R)
    if lid: poly(d, [(28, 96), (484, 96), (472, 150), (40, 150)], RD)
    for x in (130, 382): d.ellipse([x - 26, 450, x + 26, 502], fill=K)
    d.rounded_rectangle([110, 190, 402, 420], 24, fill=K)
    if inner: inner(d)

def sticky_eye(d, cx, cy, r): eye(d, cx, cy, r, iris=GR)

# ---------- transport: Play and Stop with spice (Tyler: "a little bit drab") ----------
@add('transport', 'Play A (fang)', 'Top bar Play: the triangle keeps its shape, gains a mouth so it reads as ours')
def _():
    im, d = new(); poly(d, [(110, 50), (110, 462), (470, 256)], P)
    for i in range(3):
        y = 230 + i * 0
    d.polygon([(150, 300), (330, 300), (240, 360)], fill=K)          # the open grin
    for x in (170, 220, 270): d.polygon([(x, 300), (x + 34, 300), (x + 17, 340)], fill=CR)
    sticky_eye(d, 220, 200, 56); return im

@add('transport', 'Play B (tongue)', 'Top bar Play: a triangle sticking its tongue out, the tongue points forward')
def _():
    im, d = new(); poly(d, [(100, 50), (100, 462), (420, 256)], P)
    poly(d, [(330, 230), (470, 210), (490, 270), (360, 290)], R)   # tongue lolling out of the tip
    sticky_eye(d, 210, 250, 70); return im

@add('transport', 'Stop A (stitched)', 'Top bar Stop: the square with a stitched-shut mouth: quiet')
def _():
    im, d = new(); rect(d, [70, 70, 442, 442], T, r=56)
    line(d, [(140, 320), (372, 320)], K, 26)
    for x in range(160, 372, 44): line(d, [(x, 290), (x + 10, 350)], K, 16)
    eye(d, 180, 190, 50, iris=Y); eye(d, 330, 190, 50, iris=Y); return im

@add('transport', 'Stop B (block)', 'Top bar Stop: a heavy cinder block with drips, the sound hits a wall')
def _():
    im, d = new(); rect(d, [60, 90, 452, 420], G, r=24)
    rect(d, [120, 160, 230, 350], K, r=12); rect(d, [282, 160, 392, 350], K, r=12)
    for x in (110, 240, 380): d.rounded_rectangle([x, 410, x + 30, 470], 14, fill=T)
    return im

# ---------- the sidebar ----------
@add('perform', 'Lock (open)', 'Sidebar lock key, unlocked state: a plain key like the others')
def _():
    im, d = new(); d.arc([140, 40, 372, 300], 180, 330, fill=K, width=70); d.arc([140, 40, 372, 300], 180, 330, fill=G, width=34)
    rect(d, [90, 220, 422, 470], Y, r=40); ell(d, [226, 300, 286, 360], K); d.rectangle([244, 340, 268, 410], fill=K); return im

@add('perform', 'Lock (shut)', 'Sidebar lock key, locked state: shackle down, red body')
def _():
    im, d = new(); d.arc([140, 60, 372, 330], 180, 360, fill=K, width=70); d.arc([140, 60, 372, 330], 180, 360, fill=G, width=34)
    rect(d, [90, 220, 422, 470], R, r=40); ell(d, [226, 300, 286, 360], K); d.rectangle([244, 340, 268, 410], fill=K); return im

@add('perform', 'Spring', 'Sidebar SPRING (the slider springs back): a literal spring')
def _():
    im, d = new(); spring(d, 150, 362, 70, 440, col=Y, coils=5, w=34)
    rect(d, [110, 30, 402, 80], G, r=16); rect(d, [110, 430, 402, 480], G, r=16); return im

@add('perform', 'Stay', 'Sidebar STAY (the slider stays put): a roll of duct tape')
def _():
    im, d = new(); ell(d, [40, 60, 400, 420], G); ell(d, [100, 120, 340, 360], GD); ell(d, [165, 185, 275, 295], K)
    poly(d, [(220, 410), (470, 400), (478, 480), (220, 490)], G)
    for x in (300, 360, 420): line(d, [(x, 405), (x - 14, 482)], GD, 10)
    return im


@add('perform', 'Hold (clothespin)', 'Sidebar H and the Hold key: a clothespin pinching a note, never a red dot (it read as Record)')
def _():
    im, d = new()
    note(d, 300, 400, r=62, stem=250, col=K)
    poly(d, [(60, 40), (150, 40), (250, 330), (190, 360)], Y)
    poly(d, [(170, 30), (260, 30), (270, 330), (210, 340)], YD)
    d.ellipse([130, 150, 230, 250], fill=G, outline=K, width=18); return im


@add('perform', 'Mouth control', 'Sidebar MTH: the mouth that steers sound, with sound coming out')
def _():
    im, d = new(); ell(d, [30, 130, 340, 400], P); d.ellipse([90, 200, 280, 330], fill=K)
    d.chord([120, 250, 250, 350], 180, 360, fill=R)
    for i, r in enumerate((90, 150)):
        d.arc([340 - r, 265 - r, 340 + r, 265 + r], -50, 50, fill=K, width=30)
    return im

@add('perform', 'Pin (latch a throw)', 'Perform throws: replaces the tiny HOLD words under each throw; pinned = stays on')
def _():
    im, d = new()
    ell(d, [150, 30, 362, 110], R); rect(d, [200, 90, 312, 230], R, r=20); ell(d, [120, 200, 392, 290], RD)
    line(d, [(256, 290), (256, 480)], K, 30); return im


@add('perform', 'Record (sidebar)', 'Sidebar dot key: a real record button, the same one as the top bar')
def _():
    im, d = new(); ell(d, [40, 40, 472, 472], G); ell(d, [120, 120, 392, 392], R); return im

# ---------- the octave picker: three Octave Puss reworks ----------
def puss(d, eyes, mouth, body=PU):
    d.ellipse([110, 40, 402, 300], fill=body, outline=K, width=LW)
    for i in range(6):
        x = 100 + i * 62
        pts = [(x + 30, 260), (x + 10 + 20 * math.sin(i), 380), (x + 40, 470)]
        line(d, pts, K, 58); line(d, pts, body, 30)
    eyes(d); mouth(d)

@add('perform', 'Octave Puss A (glare)', 'Octave picker: slanted angry brows over solid yellow eyes, fangs')
def _():
    im, d = new()
    def eyes(d):
        for cx in (200, 312):
            d.ellipse([cx - 44, 130, cx + 44, 210], fill=Y, outline=K, width=16); d.ellipse([cx - 14, 152, cx + 14, 190], fill=K)
        line(d, [(150, 110), (240, 150)], K, 30); line(d, [(362, 110), (272, 150)], K, 30)
    def mouth(d):
        d.chord([190, 200, 322, 290], 0, 180, fill=K)
        for x in (205, 270): d.polygon([(x, 245), (x + 36, 245), (x + 18, 285)], fill=CR)
    puss(d, eyes, mouth); return im

@add('perform', 'Octave Puss B (one big eye)', 'Octave picker: one huge spiral eye (from Tyler\'s pen drawings), more menace at 32 px')
def _():
    im, d = new()
    def eyes(d):
        d.ellipse([170, 70, 342, 240], fill=CR, outline=K, width=18)
        pts = [(256 + (6 + t * 2.3) * math.cos(t * .5), 155 + (6 + t * 2.3) * math.sin(t * .5)) for t in range(0, 34)]
        line(d, pts, K, 14)
    def mouth(d): line(d, [(200, 268), (230, 280), (256, 268), (282, 280), (312, 268)], K, 16)
    puss(d, eyes, mouth, body=T); return im

@add('perform', 'Octave Puss C (maw)', 'Octave picker: the whole head is a mouth full of teeth, tiny eyes on top')
def _():
    im, d = new()
    def eyes(d):
        for cx in (215, 297): d.ellipse([cx - 22, 70, cx + 22, 114], fill=Y, outline=K, width=12)
    def mouth(d):
        d.ellipse([150, 130, 362, 280], fill=K)
        for i in range(5):
            x = 165 + i * 38
            d.polygon([(x, 140), (x + 34, 140), (x + 17, 190)], fill=CR); d.polygon([(x, 270), (x + 34, 270), (x + 17, 222)], fill=CR)
    puss(d, eyes, mouth, body=GR); return im

# ---------- the Menu and Settings ----------
@add('tool', 'Settings (screwdriver and hammer)', 'Menu > Settings: crossed screwdriver and hammer read as tools at a glance')
def _():
    im, d = new(); a = math.radians(-45); b = math.radians(45)
    poly(d, rot([(232, 60), (280, 60), (280, 470), (232, 470)], b), YD)                     # hammer handle
    poly(d, rot([(150, 40), (362, 40), (362, 130), (150, 130)], b), G)                      # hammer head
    poly(d, rot([(214, 40), (298, 40), (298, 200), (214, 200)], a), R)                      # driver handle
    poly(d, rot([(240, 200), (272, 200), (272, 420), (240, 420)], a), CR)                   # shaft
    poly(d, rot([(240, 420), (272, 420), (262, 470), (250, 470)], a), G); return im

# ---------- Padiano modes and the XY ----------
@add('place', 'Notes (all keys)', 'Padiano mode NOTES: a piano with its black keys')
def _():
    im, d = new(); keys(d, 40, 110, 472, 400, black=True); return im

@add('place', 'In key (white keys)', 'Padiano mode IN KEY: the same piano with the black keys gone')
def _():
    im, d = new(); keys(d, 40, 110, 472, 400, black=False)
    d.polygon([(330, 60), (470, 60), (400, 140)], fill=GR, outline=K) ; return im

@add('place', 'X axis', 'XY panel: the box under the square that says what X moves; tap it to choose')
def _():
    im, d = new(); rect(d, [40, 160, 472, 352], CR, r=30); arrow(d, (90, 256), (420, 256), K, 34, 70); return im

@add('place', 'Y axis', 'XY panel: the box beside the square that says what Y moves; tap it to choose')
def _():
    im, d = new(); rect(d, [160, 40, 352, 472], CR, r=30); arrow(d, (256, 420), (256, 90), K, 34, 70); return im

# ---------- drums ----------
@add('sound', 'Drum engine', 'Synth type DRUM: a snare with crossed sticks (no microphone)')
def _():
    im, d = new()
    rect(d, [70, 220, 442, 430], R, r=30); ell(d, [70, 170, 442, 270], CR)
    for x in range(110, 440, 70): line(d, [(x, 270), (x + 35, 420)], CR, 14)
    line(d, [(110, 40), (300, 210)], YD, 30); line(d, [(402, 40), (212, 210)], YD, 30)
    d.ellipse([90, 22, 140, 72], fill=Y); d.ellipse([372, 22, 422, 72], fill=Y); return im

@add('sound', 'Kick', 'Drum piece KICK and the Kicks category: the bass drum from the front with its beater')
def _():
    im, d = new(); ell(d, [50, 50, 462, 462], CR); ell(d, [120, 120, 392, 392], R)
    line(d, [(256, 470), (256, 330)], K, 30); d.ellipse([216, 290, 296, 370], fill=G, outline=K, width=16); return im

@add('sound', 'Snare', 'Drum piece SNARE: a snare drum with its wires')
def _():
    im, d = new(); rect(d, [60, 190, 452, 400], T, r=30); ell(d, [60, 130, 452, 250], CR)
    for x in range(100, 452, 64): line(d, [(x, 250), (x, 390)], K, 14)
    return im

@add('sound', 'Hat (closed)', 'Drum piece HAT: two cymbals pressed shut on a stand')
def _():
    im, d = new(); line(d, [(256, 200), (256, 480)], K, 28)
    poly(d, [(40, 230), (256, 150), (472, 230), (256, 260)], Y); poly(d, [(40, 250), (256, 220), (472, 250), (256, 300)], YD); return im

@add('sound', 'Open hat', 'Drum piece OPEN HAT: the two cymbals apart, with a shimmer')
def _():
    im, d = new(); line(d, [(256, 140), (256, 480)], K, 28)
    poly(d, [(40, 150), (256, 80), (472, 150), (256, 180)], Y); poly(d, [(40, 300), (256, 250), (472, 300), (256, 340)], YD)
    for x in (60, 452): line(d, [(x, 200), (x, 250)], K, 20)
    return im

@add('sound', 'Clap', 'Drum piece CLAP and the Snares + claps category: two hands meeting')
def _():
    im, d = new()
    poly(d, rot([(150, 120), (250, 120), (250, 450), (150, 450)], math.radians(-18), 200, 280), CR)
    poly(d, rot([(262, 120), (362, 120), (362, 450), (262, 450)], math.radians(18), 312, 280), CR)
    for (a, b) in [((110, 120), (60, 70)), ((256, 70), (256, 20)), ((402, 120), (452, 70))]: line(d, [a, b], K, 26)
    return im

@add('sound', 'Tom', 'Drum piece TOM: a tall tom with one stick')
def _():
    im, d = new(); rect(d, [110, 150, 402, 450], PU, r=30); ell(d, [110, 100, 402, 200], CR)
    line(d, [(420, 40), (290, 140)], YD, 28); return im

@add('sound', 'Cowbell', 'Drum piece COWBELL: the bell with its clapper')
def _():
    im, d = new(); poly(d, [(170, 60), (342, 60), (440, 440), (72, 440)], Y)
    rect(d, [220, 20, 292, 70], G, r=10); d.ellipse([220, 400, 292, 472], fill=K); return im

@add('sound', 'Zap', 'Drum piece ZAP: a lightning bolt')
def _():
    im, d = new(); poly(d, [(290, 30), (110, 290), (240, 290), (190, 482), (402, 200), (270, 200), (340, 30)], Y); return im

# ---------- sound kinds (jars, categories, pads) ----------
@add('sound', 'Hats + cymbals', 'Sounds category: one crash cymbal on its stand')
def _():
    im, d = new(); line(d, [(256, 220), (256, 480)], K, 28); poly(d, [(30, 260), (256, 120), (482, 260), (256, 300)], Y); return im

@add('sound', 'Percussion', 'Sounds category: a shaker with motion lines')
def _():
    im, d = new(); a = math.radians(-30)
    d.ellipse([140, 60, 380, 300], fill=GR, outline=K, width=LW)
    poly(d, rot([(236, 280), (276, 280), (276, 470), (236, 470)], a, 260, 300), YD)
    for (p, q) in [((90, 120), (40, 90)), ((80, 210), (30, 210)), ((420, 70), (460, 30))]: line(d, [p, q], K, 22)
    return im

@add('sound', 'Bass', 'Sounds category: one fat low wave')
def _():
    im, d = new(); wave(d, lambda t: math.sin(t * 2 * math.pi), 50, 462, 256, 150, K, 70); wave(d, lambda t: math.sin(t * 2 * math.pi), 50, 462, 256, 150, TD, 34); return im

@add('sound', 'Leads', 'Sounds category: a sharp rising saw')
def _():
    im, d = new(); line(d, [(40, 400), (200, 120), (200, 400), (360, 120), (360, 400), (472, 200)], K, 60)
    line(d, [(40, 400), (200, 120), (200, 400), (360, 120), (360, 400), (472, 200)], P, 30); return im

@add('sound', 'Pads + drones', 'Sounds category: a slow cloud')
def _():
    im, d = new()
    for b in ([60, 200, 240, 380], [170, 120, 370, 330], [290, 190, 460, 370]): ell(d, b, CR)
    d.rectangle([90, 300, 430, 372], fill=CR); line(d, [(80, 372), (440, 372)], K, LW); return im

@add('sound', 'Voices + bodies', 'Sounds category: a head with an open mouth')
def _():
    im, d = new(); ell(d, [100, 40, 412, 400], CR); d.ellipse([200, 250, 312, 350], fill=K)
    eye(d, 190, 170, 42); eye(d, 322, 170, 42); return im

@add('sound', 'FX + noise', 'Sounds category: a burst of static')
def _():
    im, d = new(); pts = []
    for i in range(16):
        r = 220 if i % 2 == 0 else 110; a = i * math.pi / 8
        pts.append((256 + r * math.cos(a), 256 + r * math.sin(a)))
    poly(d, pts, P); ell(d, [206, 206, 306, 306], Y); return im

@add('sound', 'Chops + phrases', 'Sounds category: scissors cutting a wave')
def _():
    im, d = new(); wave(d, lambda t: .6 * math.sin(t * 6 * math.pi), 40, 472, 380, 80, T, 30)
    for s in (1, -1):
        line(d, [(256, 300), (256 + s * 150, 60)], G, 40)
        d.ellipse([256 + s * 150 - 50, 30, 256 + s * 150 + 50, 120], fill=None, outline=K, width=28)
    return im

@add('sound', 'Tones + chords', 'Sounds category: a tuning fork ringing')
def _():
    im, d = new(); line(d, [(256, 480), (256, 300)], K, 40)
    d.line([(180, 60), (180, 260), (256, 310), (332, 260), (332, 60)], fill=G, width=46, joint='curve')
    for s in (1, -1): d.arc([256 + s * 180 - 60, 100, 256 + s * 180 + 60, 220], -60 if s > 0 else 120, 60 if s > 0 else 240, fill=K, width=22)
    return im

@add('sound', 'Loops', 'Sounds category and the Loop tab: a snake biting its tail')
def _():
    im, d = new(); d.arc([70, 70, 442, 442], 40, 340, fill=K, width=110); d.arc([70, 70, 442, 442], 40, 340, fill=GR, width=70)
    d.ellipse([340, 110, 470, 230], fill=GR, outline=K, width=LW); d.ellipse([400, 140, 432, 172], fill=K); return im

# ---------- the loop panel and every clear ----------
@add('place', 'Song', 'Loop panel SONG tab: a caterpillar of lettered loops in a row')
def _():
    im, d = new()
    for i, c in enumerate((Y, T, P, PU)): ell(d, [30 + i * 108, 170, 170 + i * 108, 310], c)
    for i in range(4): line(d, [(70 + i * 108, 300), (60 + i * 108, 360)], K, 18)
    d.ellipse([380, 210, 410, 240], fill=K); return im

@add('tool', 'Dumpster (the clear frame)', 'Every clear: the button is a dumpster and what you throw away sits inside it')
def _():
    im, d = new(); dumpster(d); return im

@add('tool', 'Clear loop', 'Loop panel CLEAR LOOP: the loop snake in the dumpster')
def _():
    im, d = new()
    def inner(d): d.arc([170, 220, 342, 392], 40, 340, fill=GR, width=34)
    dumpster(d, inner); return im

@add('tool', 'Clear auto', 'Loop panel CLEAR AUTO: the automation squiggle in the dumpster')
def _():
    im, d = new()
    def inner(d): line(d, [(140, 380), (200, 260), (260, 340), (320, 230), (380, 300)], P, 30)
    dumpster(d, inner); return im

@add('tool', 'Clear bar', 'Steps CLEAR BAR: one bar block in the dumpster')
def _():
    im, d = new()
    def inner(d): d.rounded_rectangle([200, 240, 312, 380], 12, fill=Y)
    dumpster(d, inner); return im

@add('tool', 'Clear song', 'Song CLEAR THE SONG: the caterpillar in the dumpster')
def _():
    im, d = new()
    def inner(d):
        for i, c in enumerate((Y, T, P)): d.ellipse([140 + i * 80, 260, 230 + i * 80, 350], fill=c)
    dumpster(d, inner); return im

@add('tool', 'Random drums', 'Steps RANDOM DRUMS: two dice')
def _():
    im, d = new()
    for (x, y, a) in ((150, 250, -15), (340, 210, 20)):
        pts = rot([(x - 110, y - 110), (x + 110, y - 110), (x + 110, y + 110), (x - 110, y + 110)], math.radians(a), x, y)
        poly(d, pts, CR)
        for (dx, dy) in ((-50, -50), (0, 0), (50, 50)):
            px, py = rot([(x + dx, y + dy)], math.radians(a), x, y)[0]; d.ellipse([px - 20, py - 20, px + 20, py + 20], fill=K)
    return im

# ---------- the FX row and mixer ----------
@add('tool', 'Save (floppy)', 'FX row SAVE (and every save): a floppy disk')
def _():
    im, d = new(); poly(d, [(60, 50), (390, 50), (452, 112), (452, 462), (60, 462)], PU)
    rect(d, [140, 50, 360, 180], G, r=0); d.rectangle([290, 70, 330, 160], fill=K)
    rect(d, [120, 280, 392, 462], CR, r=0); return im

@add('tool', 'Load', 'FX row LOAD: a jar with an arrow coming out')
def _():
    im, d = new(); rect(d, [90, 150, 330, 462], T, r=40); rect(d, [80, 110, 340, 170], G, r=12)
    arrow(d, (260, 300), (440, 120), K, 40, 80); return im

@add('tool', 'Bypass', 'FX row BYPASS: the arrow hops over the effect')
def _():
    im, d = new(); rect(d, [176, 290, 336, 450], G, r=20)
    d.arc([70, 90, 442, 520], 190, 350, fill=K, width=40)
    d.polygon([(400, 260), (470, 230), (450, 320)], fill=K)
    line(d, [(30, 370), (176, 370)], K, 30); line(d, [(336, 370), (482, 370)], K, 30); return im


@add('sound', 'Volume', 'Mixer, Shape VOLUME and the target list: a speaker with sound waves')
def _():
    im, d = new(); poly(d, [(50, 190), (150, 190), (260, 90), (260, 422), (150, 322), (50, 322)], G)
    for r in (90, 160): d.arc([260 - r, 256 - r, 260 + r, 256 + r], -45, 45, fill=K, width=30)
    return im

@add('place', 'Mixer', 'Sequence MIXER tab: three faders')
def _():
    im, d = new()
    for i, (x, y) in enumerate(((130, 300), (256, 180), (382, 360))):
        line(d, [(x, 60), (x, 452)], K, 24); rect(d, [x - 50, y - 36, x + 50, y + 36], (Y, T, P)[i], r=12)
    return im

# ---------- the edit sheet: LFO, targets ----------
@add('sound', 'Depth', 'LFO DEPTH: a wave with arrows showing how far it swings')
def _():
    im, d = new(); wave(d, lambda t: math.sin(t * 2 * math.pi), 120, 472, 256, 140, T, 34)
    arrow(d, (60, 256), (60, 70), K, 26, 50); arrow(d, (60, 256), (60, 442), K, 26, 50); return im

@add('sound', 'Cutoff', 'LFO CUTOFF and the target list: a shelf that drops off')
def _():
    im, d = new(); pts=[(40, 200), (250, 200), (300, 215), (360, 300), (420, 450)]
    line(d, pts, K, 70); line(d, pts, P, 36)
    line(d, [(270, 60), (270, 470)], K, 16); d.ellipse([240, 50, 300, 110], fill=Y, outline=K, width=14); return im


@add('sound', 'Straight', 'Rate STRAIGHT: one plain note')
def _():
    im, d = new(); note(d, 220, 380, r=70, stem=300); return im

@add('sound', 'Triplet', 'Rate TRIPLET: three notes under a 3')
def _():
    im, d = new()
    for i in range(3): note(d, 110 + i * 140, 420, r=40, stem=210)
    line(d, [(70, 170), (70, 140), (200, 140)], K, 18); line(d, [(320, 140), (480, 140), (480, 170)], K, 18)
    line(d, [(225, 70), (290, 70), (250, 125), (295, 150), (290, 200), (225, 205)], K, 26); return im


@add('sound', 'Dotted', 'Rate DOTTED: a note with its dot')
def _():
    im, d = new(); note(d, 200, 380, r=70, stem=300); d.ellipse([350, 340, 420, 410], fill=K); return im

@add('perform', 'On / off', 'LFO OFF/ON and every on-off key: the power symbol')
def _():
    im, d = new(); d.arc([70, 90, 442, 462], -60, 240, fill=K, width=70); d.arc([70, 90, 442, 462], -60, 240, fill=GR, width=36)
    line(d, [(256, 40), (256, 260)], K, 70); line(d, [(256, 60), (256, 240)], GR, 34); return im

@add('sound', 'Pan', 'Shape PAN and the target list: left and right arrows from the middle')
def _():
    im, d = new(); arrow(d, (256, 256), (50, 256), K, 34, 70); arrow(d, (256, 256), (462, 256), K, 34, 70)
    ell(d, [196, 196, 316, 316], T); return im

@add('sound', 'Pitch', 'Target list PITCH and Shape TUNE: a note with an up and down arrow')
def _():
    im, d = new(); note(d, 180, 380, r=62, stem=260); arrow(d, (390, 260), (390, 60), P, 34, 60); arrow(d, (390, 260), (390, 460), P, 34, 60); return im

@add('sound', 'Fine', 'Shape FINE: a tiny note and tweezers')
def _():
    im, d = new(); note(d, 330, 400, r=36, stem=150)
    line(d, [(60, 40), (230, 330)], G, 34); line(d, [(140, 30), (250, 320)], G, 34); return im

@add('sound', 'Tone', 'Shape TONE: dark to bright, a half sun')
def _():
    im, d = new(); ell(d, [130, 130, 382, 382], Y); d.chord([130, 130, 382, 382], 90, 270, fill=K)
    for i in range(8):
        a = -math.pi / 2 + i * math.pi / 7
        line(d, [(256 + 170 * math.cos(a), 256 + 170 * math.sin(a)), (256 + 230 * math.cos(a), 256 + 230 * math.sin(a))], K, 24)
    return im

@add('sound', 'Attack', 'Shape ATTACK: the ramp that rises')
def _():
    im, d = new(); poly(d, [(40, 440), (360, 90), (360, 440)], P); line(d, [(360, 90), (472, 90)], K, 30); return im

@add('sound', 'Release', 'Shape RELEASE: the ramp that falls away')
def _():
    im, d = new(); poly(d, [(152, 90), (472, 440), (152, 440)], T); line(d, [(40, 90), (152, 90)], K, 30); return im

@add('sound', 'Normalize', 'Shape NORMALIZE: a wave pushed up to the line')
def _():
    im, d = new(); line(d, [(40, 70), (472, 70)], R, 20)
    for i, h in enumerate((120, 200, 160, 230, 140)):
        x = 80 + i * 85; rect(d, [x, 440 - h * 1.6, x + 56, 440], T, r=8)
    return im

@add('sound', 'Choke', 'Shape CHOKE (Tyler asked for one by name): a hand grabbing a ringing cymbal quiet')
def _():
    im, d = new()
    poly(d, [(20, 250), (230, 170), (440, 250), (230, 300)], Y)
    for (a, b) in [((60, 160), (110, 210)), ((30, 330), (100, 300))]: line(d, [a, b], K, 20)
    rect(d, [300, 120, 470, 380], CR, r=70)
    d.rounded_rectangle([250, 220, 330, 300], 40, fill=CR, outline=K, width=18)
    for y in (170, 230, 290): line(d, [(330, y), (440, y)], K, 12)
    line(d, [(150, 420), (330, 420)], R, 30); return im


@add('sound', 'Beat', 'Fit to 1 BEAT, 2 BEATS: one block with a tick')
def _():
    im, d = new(); rect(d, [150, 120, 362, 392], Y, r=20); line(d, [(256, 40), (256, 120)], K, 30); return im

@add('sound', 'Bar', 'Fit to 1 BAR, 2 BARS, 4 BARS: four blocks in a row')
def _():
    im, d = new()
    for i in range(4): rect(d, [40 + i * 112, 170, 130 + i * 112, 342], Y if i == 0 else YD, r=14)
    return im

@add('sound', 'Gap', 'Chop: the new MIN GAP (how long it waits before the next cut), a brace between two cuts')
def _():
    im, d = new(); line(d, [(120, 60), (120, 452)], P, 34); line(d, [(392, 60), (392, 452)], P, 34)
    arrow(d, (256, 256), (150, 256), K, 26, 50); arrow(d, (256, 256), (362, 256), K, 26, 50); return im

@add('sound', 'By pitch', 'Chop BY PITCH (was By note): notes stepping up a stair')
def _():
    im, d = new()
    for i in range(3): note(d, 100 + i * 140, 420 - i * 110, r=40, stem=160)
    return im

@add('sound', 'Threshold', 'Chop SENSITIVITY: the line the peaks must cross')
def _():
    im, d = new()
    for i, h in enumerate((260, 120, 330, 90, 210, 380)):
        x = 50 + i * 72; rect(d, [x, 440 - h, x + 44, 440], T, r=6)
    line(d, [(30, 230), (482, 230)], P, 26); return im

# ---------- key panel ----------
@add('place', 'Scale', 'Key panel SCALE: notes climbing a ladder')
def _():
    im, d = new(); line(d, [(120, 40), (120, 472)], YD, 30); line(d, [(392, 40), (392, 472)], YD, 30)
    for y in (110, 220, 330, 440): line(d, [(120, y), (392, y)], YD, 24)
    for i, y in enumerate((440, 330, 220, 110)): d.ellipse([160 + i * 50, y - 46, 250 + i * 50, y + 6], fill=K)
    return im

@add('place', 'Root (drag)', 'Key panel ROOT: drag left or right to change the note (replaces the < > keys)')
def _():
    im, d = new(); rect(d, [150, 120, 362, 392], CR, r=30); d.text((230, 230), 'C', fill=K)
    line(d, [(300, 180), (220, 190), (210, 330), (300, 330)], K, 40)
    arrow(d, (130, 256), (30, 256), K, 30, 60); arrow(d, (382, 256), (482, 256), K, 30, 60); return im

@add('place', 'Chord colour', 'Key panel SLIME (Home, Moody, Pull): a drip, the label it never had')
def _():
    im, d = new(); d.rectangle([40, 60, 472, 180], fill=GR)
    for (x, l) in ((90, 260), (220, 380), (360, 300)): d.rounded_rectangle([x, 120, x + 70, 120 + l], 35, fill=GR)
    line(d, [(40, 60), (472, 60)], K, LW); return im

@add('perform', 'Let go', 'Hold LET GO: an open hand dropping notes')
def _():
    im, d = new(); rect(d, [130, 60, 382, 300], CR, r=60)
    for x in (150, 220, 290, 360): d.rounded_rectangle([x - 26, 10, x + 26, 150], 26, fill=CR, outline=K, width=16)
    note(d, 180, 440, r=34, stem=110); note(d, 330, 470, r=34, stem=110); return im

# ---------- jars ----------
@add('place', 'By type', 'Jars BY TYPE: a price tag')
def _():
    im, d = new(); poly(d, [(40, 230), (230, 40), (470, 40), (470, 280), (280, 470)], Y); ell(d, [370, 100, 430, 160], K); return im

@add('place', 'By jar', 'Jars BY JAR: a specimen jar')
def _():
    im, d = new(); rect(d, [110, 140, 402, 470], T, r=50); rect(d, [90, 70, 422, 150], G, r=14)
    eye(d, 256, 320, 70); return im

# ---------- new modules: pedals and vox ----------
@add('place', 'Pedal station', 'New GUITAR + BASS module: a stomp box')
def _():
    im, d = new(); rect(d, [80, 60, 432, 470], R, r=36)
    for x in (170, 342): ell(d, [x - 46, 100, x + 46, 192], CR)
    ell(d, [196, 330, 316, 450], G); d.ellipse([240, 220, 272, 252], fill=R) ; return im

@add('place', 'Vox', 'New VOX module: a throat and lungs, the body as an effects chain')
def _():
    im, d = new()
    rect(d, [226, 30, 286, 230], P, r=26)
    for s in (1, -1):
        poly(d, [(256 + s * 30, 230), (256 + s * 200, 260), (256 + s * 210, 450), (256 + s * 40, 470)], P if s > 0 else PD)
    return im

def export(out):
    import os
    os.makedirs(out, exist_ok=True)
    for name, (cat, f, where) in D.items():
        t = tile(f(), (0, 0, 0, 0))
        slug = 'ic_' + re.sub(r'[^a-z0-9]+', '_', name.lower()).strip('_')
        t.save(f'{out}/{slug}.png')

if __name__ == '__main__' and len(sys.argv) > 2 and sys.argv[1] == 'sheet':
    from PIL import ImageFont
    TILE = {'transport': Y, 'place': PU, 'perform': P, 'sound': T, 'tool': (92, 86, 104)}
    SC = 4; cols = 6; cell = 40 * SC + 40
    font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 14)
    items = list(D.items())
    rows = (len(items) + cols - 1) // cols
    sh = Image.new('RGB', (cols * cell + 20, rows * (cell + 30) + 20), BG); d = ImageDraw.Draw(sh)
    for i, (nm, (cat, f, w)) in enumerate(items):
        t = tile(f(), TILE[cat]).resize((40 * SC, 40 * SC), Image.NEAREST)
        x = 12 + (i % cols) * cell; y = 10 + (i // cols) * (cell + 30)
        sh.paste(t, (x, y), t); d.text((x, y + 40 * SC + 4), nm[:26], fill=CR, font=font)
    sh.save(sys.argv[2]); print(len(items), sh.size)
