"""Dec 19 (MM-P131, Tyler's Dec 18 video: "a hand outstretched palm up holding a note"): Hold's new icon, replacing the
clothespin he could not read. Same 32 px pen style as the rest. Writes ic_hold.png:
python3 icons_dec19.py ../../ui/src/commonMain/composeResources/drawable   (or: sheet out.png for a big look)"""
from lib import *
import sys

def hold_hand():
    im, d = new()
    # the sleeve the hand comes out of, bottom left
    rect(d, [0, 336, 100, 496], PU, r=18)
    # the thumb, standing up at the back of the hand, well clear of the note
    poly(d, [(88, 356), (64, 232), (92, 208), (126, 220), (150, 350)], CR)
    # the palm and fingers, held flat and reaching right, the finger tips curling up at the end
    poly(d, [(88, 346), (420, 340), (472, 316), (500, 268), (510, 300), (494, 380), (440, 428), (300, 448), (88, 462)], CR)
    # one line where the curled finger tips fold up
    line(d, [(430, 352), (470, 330), (492, 300)], K, 16)
    # the note resting on the palm: a big ink head sitting on it, its stem up, a flag
    d.ellipse([170, 214, 344, 340], fill=K)
    d.rectangle([310, 20, 344, 290], fill=K)
    d.polygon([(344, 20), (470, 100), (450, 142), (344, 82)], fill=K)
    # a glint on the head so it reads as round
    d.ellipse([200, 236, 248, 266], fill=Y)
    return im

D = {'Hold': ('perform', hold_hand)}

if __name__ == '__main__':
    if len(sys.argv) > 2 and sys.argv[1] == 'sheet':
        t = tile(hold_hand(), P).resize((320, 320), Image.NEAREST)
        sh = Image.new('RGB', (360, 360), BG); sh.paste(t, (20, 20), t); sh.save(sys.argv[2])
    elif len(sys.argv) > 1:
        tile(hold_hand(), (0, 0, 0, 0)).save(sys.argv[1] + '/ic_hold.png')
