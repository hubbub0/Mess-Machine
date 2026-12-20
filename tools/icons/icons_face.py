"""Dec 19 (MM-P150, Tyler: "I want face to be able to be accessible from in here ... maybe we put face right there"): the
Face key's icon, the Face itself small: a sickly egg of a head, bloodshot teal eyes under heavy lids, a pink bulb nose
with big nostrils, a handlebar mustache, a row of teeth with the gold root, hair strands sticking up. Same 32 px pen
style as the rest. Writes ic_face.png:
python3 icons_face.py ../../ui/src/commonMain/composeResources/drawable   (or: sheet out.png for a big look)"""
from lib import *
import sys

def face_px():
    """Drawn pixel by pixel at 32 px: at this size the pen-drawn version went to mud (the eyes' outlines ate the face)."""
    n = 32
    px = {}
    def put(x, y, c):
        if 0 <= x < n and 0 <= y < n: px[(x, y)] = c
    cx, cy = 16, 17
    # the head: an egg, wider at the cheeks, shaded down its right side
    for y in range(n):
        for x in range(n):
            dx = (x + .5 - cx) / 9.0; dy = (y + .5 - cy) / (10.5 if y < cy else 11.0)
            if dx * dx + dy * dy <= 1.0: put(x, y, G if (x >= cx + 4 and dx * dx + dy * dy > .5) else CR)
    for y in range(15, 21): put(6, y, CR); put(25, y, G)
    # hair strands sticking up
    for k in range(5): put(11 - k // 2, 7 - k, K); put(16, 6 - k, K); put(21 + k // 2, 7 - k, K)
    # bloodshot eyes: white, a teal iris, a dark pupil, a red vein, under a heavy lid
    for ex in (12, 20):
        for y in range(12, 16):
            for x in range(ex - 3, ex + 2):
                if ((x + .5 - (ex - .5)) / 2.6) ** 2 + ((y + .5 - 14) / 1.9) ** 2 <= 1: put(x, y, W)
        put(ex - 1, 13, T); put(ex, 13, T); put(ex - 1, 14, T); put(ex, 14, K)
        put(ex + 1, 14, R)
        for x in range(ex - 3, ex + 2): put(x, 11 if ex - 2 <= x <= ex else 12, K)
    # the bulb nose with two big nostrils
    for y in range(16, 21):
        for x in range(13, 20):
            if ((x + .5 - 16.5) / 3.2) ** 2 + ((y + .5 - 18.5) / 2.3) ** 2 <= 1: put(x, y, P)
    put(15, 17, W); put(14, 20, K); put(18, 20, K); put(14, 19, PD); put(18, 19, PD)
    # the handlebar mustache, tips curled up
    for x in range(10, 23): put(x, 22, K)
    for x in range(12, 21): put(x, 21, K)
    for q in ((9, 21), (8, 20), (8, 19), (9, 18), (23, 21), (24, 20), (24, 19), (23, 18)): put(*q, K)
    # a row of teeth, the root gold, in a dark mouth
    for x in range(11, 22): put(x, 23, RD); put(x, 26, RD)
    for x in range(11, 22):
        c = Y if x in (16,) else (CR if x % 2 == 1 else K)
        put(x, 24, c); put(x, 25, c)
    # scruff on the chin
    for x in range(12, 21, 2): put(x, 27, K)
    im = Image.new('RGBA', (n, n), (0, 0, 0, 0))
    for (x, y), c in px.items(): im.putpixel((x, y), c + (255,))
    # an ink edge round the whole shape, as the pen icons have
    a = im.split()[3]
    inner = a.filter(ImageFilter.MinFilter(3))
    edge = ImageChops.subtract(a, inner)
    ink = Image.new('RGBA', (n, n), K + (255,)); ink.putalpha(edge)
    return Image.alpha_composite(im, ink)

def tile_px(px, col, pad=4):
    """tile() for art already drawn at 32 px: the same white ring and soft glow round it."""
    n = px.size[0]; N = n + 2 * pad
    t = Image.new('RGBA', (N, N), (0, 0, 0, 0)); d = ImageDraw.Draw(t)
    d.rounded_rectangle([0, 0, N - 1, N - 1], 5, fill=col)
    a = Image.new('L', (N, N), 0); a.paste(px.split()[3], (pad, pad))
    h1 = a.filter(ImageFilter.MaxFilter(3)); h2 = h1.filter(ImageFilter.MaxFilter(3))
    soft = Image.new('RGBA', (N, N), W + (0,)); soft.putalpha(ImageChops.subtract(h2, h1).point(lambda v: 90 if v else 0))
    t = Image.alpha_composite(t, soft)
    ring = Image.new('RGBA', (N, N), W + (0,)); ring.putalpha(ImageChops.subtract(h1, a).point(lambda v: 255 if v else 0))
    t = Image.alpha_composite(t, ring)
    layer = Image.new('RGBA', (N, N), (0, 0, 0, 0)); layer.paste(px, (pad, pad)); return Image.alpha_composite(t, layer)

D = {'Face': ('places', face_px)}

if __name__ == '__main__':
    if len(sys.argv) > 2 and sys.argv[1] == 'sheet':
        t = tile_px(face_px(), PU).resize((320, 320), Image.NEAREST)
        sh = Image.new('RGB', (360, 360), BG); sh.paste(t, (20, 20), t); sh.save(sys.argv[2])
    elif len(sys.argv) > 1:
        tile_px(face_px(), (0, 0, 0, 0)).save(sys.argv[1] + '/ic_face.png')
