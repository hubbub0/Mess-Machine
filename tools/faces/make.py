#!/usr/bin/env python3
# MM-P234: makes the four Face skins from Tyler's approved drawings (Dec 24).
#   python3 tools/faces/make.py     (needs: pip install cairocffi pillow numpy)
# writes ui/src/commonMain/composeResources/drawable/face_<skin>.png (the drawing without the parts the app draws live:
# irises, teeth, brows; cropped, 200 colours) and ui/.../ui/FaceArtData.kt (every part's place, from the same scripts).
import os,sys,importlib
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
import spec,teethzones
from pen import Pen
from PIL import Image
ROOT=os.path.abspath(os.path.join(os.path.dirname(__file__),'..','..'))
DRAW=os.path.join(ROOT,'ui/src/commonMain/composeResources/drawable')
KT=os.path.join(ROOT,'ui/src/commonMain/kotlin/com/tideclock/messmachine/ui/FaceArtData.kt')
K=2.5   # pixels per art dp: a 412 dp phone at 2.5x (the Face scales it to fit)
def f(x): return ('%.2f'%x).rstrip('0').rstrip('.')+'f' if abs(x-round(x))>1e-9 else '%df'%round(x)
def pts(p): return 'listOf('+', '.join('O(%s, %s)'%(f(x),f(y)) for x,y in p)+')'
def zone(z):
    if z[1]=='circle': return 'FaceLayout.Zone("%s", FaceLayout.CIRCLE, %s, %s, %s)'%(z[0],f(z[2]),f(z[3]),f(z[4]))
    if z[1]=='box': return 'FaceLayout.Zone("%s", FaceLayout.BOX, %s, %s, %s, %s)'%(z[0],f(z[2]),f(z[3]),f(z[4]),f(z[5]))
    return 'FaceLayout.Zone("%s", FaceLayout.SEG, %s, %s, %s, %s, %s)'%(z[0],f(z[2]),f(z[3]),f(z[4]),f(z[5]),f(z[6]))
CURVES={'tilt':0,'wave':1,'arch':2,'arch35':3,'jitter':4}; STYLES={'block':0,'peg':1,'fang':2}; IRIS={'spiral':0,'ring':1,'cross':2,'burst':3}
out=['package com.tideclock.messmachine.ui','','import com.tideclock.messmachine.ui.res.*','',
 '// Written by tools/faces/make.py from the drawing scripts (MM-P234). Do not edit by hand: change the scripts and run it.',
 '// Places are in art dp (the drawings are 412 dp wide), touch areas and gadgets in the Face\'s units.','',
 'internal object FaceArtData {','    val skins: Map<String, FaceArt.Skin> = mapOf(']
for i in (1,2,3,4):
    sk=spec.IDS[i]; s=Pen(spec.SEEDS[i],base=True,k=K); importlib.import_module(f'f{i}').draw(s)
    s.png('/tmp/mm_face.png'); im=Image.open('/tmp/mm_face.png'); bb=im.getbbox(); im=im.crop(bb)
    q=im.quantize(colors=200,method=Image.Quantize.FASTOCTREE,dither=Image.Dither.FLOYDSTEINBERG)
    q.save(os.path.join(DRAW,f'face_{sk}.png'),optimize=True)
    L=s.log; g=lambda kind:[e for e in L if e['kind']==kind]
    pre,post=spec.zones(i); up,lo=teethzones.mouth(i)
    ix,iy=bb[0]/K,83+bb[1]/K; iw,ih=(bb[2]-bb[0])/K,(bb[3]-bb[1])/K
    eyes=sorted(g('eye'),key=lambda e:e['side']); brows=sorted(g('brow'),key=lambda e:e['side']); strs=sorted(g('string'),key=lambda e:e['k'])
    ears=sorted(g('ear'),key=lambda e:e['side']); sn=g('snare')[0]; nos=g('nostril'); cy=g('cymbal')[0]; ch=g('cheek')[0]; rec=g('rec')[0]; pl=g('play')[0]; st=g('stache')[0]
    hair=spec.HAIR[sk]; spl=g('split')
    row=lambda e:'FaceArt.Row(%s, %s, %d, %s)'%(f(e['yt']),f(e['h']),CURVES[e['curve']],'true' if e['up'] else 'false')
    out+=['        "%s" to FaceArt.Skin('%sk,
      '            img = Res.drawable.face_%s, imgX = %s, imgY = %s, imgW = %s, imgH = %s,'%(sk,f(ix),f(iy),f(iw),f(ih)),
      '            pre = listOf('+', '.join(zone(z) for z in pre)+'),',
      '            post = listOf(\n                '+',\n                '.join(zone(z) for z in post)+'),',
      '            x0 = %s, x1 = %s, rows = listOf(%s, %s), style = %d,'%(f(up['x0']),f(up['x1']),row(up),row(lo),STYLES[up['style']]),
      '            eyes = listOf('+', '.join('FaceArt.Eye(%s, %s, %s, %s, %s, %s, %d, %s, %s)'%(f(e['x']),f(e['y']),f(e['r']),f(e['ry']),f(e['pu'][0]),f(e['pu'][1]),IRIS[e['iris']],f(e['lid']),f(e['w'])) for e in eyes)+'),',
      '            brows = listOf('+', '.join('FaceArt.Line(%s, %s, %s)'%(pts(b['pts']),f(b['w']),'true' if b['rim'] else 'false') for b in brows)+'),',
      '            strings = listOf(\n                '+',\n                '.join('FaceArt.Line(%s, %s, false)'%(pts(e['pts']),f(e['w'])) for e in strs)+'),',
      '            hair = listOf('+', '.join('O(%s, %s) to O(%s, %s)'%tuple(f(v) for v in h) for h in hair)+'),',
      '            ears = listOf('+', '.join(pts(e['pts']) for e in ears)+'),',
      '            stache = %s,'%pts(st['pts']),
      '            nose = O(%s, %s), noseR = %s,'%(f(sn['x']),f(sn['y']),f(sn['r'])),
      '            nostrils = listOf('+', '.join('O(%s, %s)'%(f(e['x']),f(e['y'])) for e in nos)+'), nostrilR = O(%s, %s),'%(f(nos[0]['rx']),f(nos[0]['ry'])),
      '            cymbal = O(%s, %s), cymbalR = %s, cheek = O(%s, %s), cheekR = %s,'%(f(cy['x']),f(cy['y']),f(cy['r']),f(ch['x']),f(ch['y']),f(ch['r'])),
      '            rec = O(%s, %s), recR = %s, play = %s,'%(f(rec['x']),f(rec['y']),f(rec['r']),pts(pl['pts'])),
      '            gadgets = listOf('+', '.join('O(%s, %s)'%(f(x),f(y)) for x,y in spec.GADGETS[sk])+'), gadgetR = %s,'%f(spec.GR),
      '            split = %s,'%(pts(spl[0]['pts']) if spl else 'null'),
      '        ),']
    print(sk,'png',os.path.getsize(os.path.join(DRAW,f'face_{sk}.png'))//1024,'KB',im.size)
out+=['    )','}','']
open(KT,'w').write('\n'.join(out))
print('wrote',KT)
