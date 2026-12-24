# Shed Head (Face 1), as approved Dec 24. base: leave out what the app draws live.
from pen import *
def draw(s):
    c=s.c
    # neck: wires into a collar, six cables = the beard
    s.shape(s.ell(207,668,40,34),PAPER,3.4,rim=True,streak=(.55,.50,.44),per=6); s.shape(s.ell(207,668,25,21),(.10,.09,.09),2.8)
    for i in range(6):
        x=140+i*27; p=[(x,556),(x+(207-x)*.12-4,592),(x+(207-x)*.35+3,624),(207+(x-207)*.36,650)]
        s.note('string',k=i,pts=p,w=8); s.ink(p,8,a=.5,rim=True); s.ink(p,3.6,col=PURP,a=.5)
    # ears: tin cans on brackets
    for d,x in ((-1,44),(1,368)):
        s.ink([(x-d*6,330),(x-d*34,322)],5,sm=False,rim=True); s.note('ear',side=0 if d<0 else 1,pts=[(x-13,296),(x+13,294),(x+14,362),(x-13,364)])
        s.shape([(x-13,296),(x+13,294),(x+14,362),(x-13,364)],PAPER,3.2,sm=False,glow=PURP,streak=PURP,lvl=.45)
        for k in (312,330,347): s.ink([(x-13,k),(x+13,k-1)],1.6,sm=False,a=.4)
        s.shape(s.ell(x,296,13,5,10),INK,2.2,a=.4)
    # the box head
    s.shape([(72,196),(342,186),(330,556),(88,562)],PAPER,4.4,rim=True,sm=False,a=1.5)
    for x0,x1 in ((106,116),(304,294)): s.ink([(x0,205),(x1,430)],1.8,sm=False,a=1.2,al=.7)
    s.hatch(82,400,20,40,14,2.0,1.3,.7,20); s.hatch(306,230,20,60,16,1.2,1.3,.7,20); s.hatch(120,215,170,10,26,1.9,1.2,.6,14)
    s.screw(92,218); s.screw(322,206,7,2); s.screw(100,540-110,6,1.2)
    k5=0
    for x,y,dx,dy in ((62,164,-22,-30),(128,116,-12,-32),(207,92,3,-6),(288,118,14,-30),(352,162,24,-28)):
        if x!=207:
            s.note('hair',k=k5 if k5<2 else k5+1,x=x,y=y,dx=dx,dy=dy); k5+=1
            for k in (-7,0,7): s.ink([(x+k,y+6),(x+k*.6+dx*.5,y+dy*.6),(x+dx+k*1.5,y+dy)],3,a=.6,rim=True)
    # thatch
    th=[(22,226),(48,176),(96,140),(150,106),(206,92),(262,108),(322,140),(366,176),(392,214),(340,204),(300,212),(262,200),(238,222),(207,196),(180,226),(150,204),(104,216),(66,212)]
    q=s.shape(th,PAPER,4.2,rim=True,sm=False,a=1.6,streak=GOLD,per=9); c.save(); s.go(q); c.clip()
    for r in range(9):
        for k in range(-1,24):
            x=k*18+(r%2)*9+s.r.uniform(-2,2); y=94+r*15+abs(x-207)*.24+s.r.uniform(-2,2); s.ink([(x-9,y),(x-2,y+11),(x+9,y+1)],2.1,sm=False,a=.7)
    c.restore(); s.ink(q,4.4,True,raw=True)
    s.rec(207,150,12)
    # brows, eyes
    s.brow([(92,254),(126,236),(168,250)],8,1,side=0); s.brow([(246,246),(286,230),(322,246)],8,1,side=1)
    s.eye(134,292,35,(3,2),'cross',side=0); s.eye(286,284,31,(-3,2),'cross',side=1)
    for x,l in ((112,26),(160,18),(306,22)): s.drip(x,328,l,8,PAPER,TEAL)
    s.play([(48,238),(74,232),(78,256),(52,262)],[(57,240),(70,247),(58,255)])
    # nose: his bent L, with a drum on the end
    s.ink([(214,268),(196,340),(188,352)],4.2,a=1); s.snare(208,364,25); s.nostril(168,392,16,12); s.nostril(250,390,16,12)
    s.cymbal(112,378,21); s.cheek(308,376,22)
    # plank moustache
    s.note('stache',pts=[(116,414),(206,406),(300,411),(302,424),(207,424),(118,429)])
    s.shape([(116,414),(206,406),(300,411),(302,424),(207,424),(118,429)],PAPER,3.2,sm=False,streak=(.45,.30,.20),per=5); s.screw(207,415,5)
    # the rack of teeth, wider than the head
    s.note('mouth',pts=[(24,438),(388,430),(392,548),(28,556)])
    s.shape([(24,438),(388,430),(392,548),(28,556)],MOUTH,4.4,rim=False,sm=False,a=1.4,glow=LIME)
    s.teeth(33,381,441,48,lambda x:-(x-33)*.022,lit=None if s.base else 4,row=0,cv='tilt'); s.teeth(33,381,498,47,lambda x:-(x-33)*.022,row=1,cv='tilt')
    s.note('split',pts=[(26,493),(390,485)])
    with s.off(s.base): s.ink([(26,493),(390,485)],3,sm=False)
    s.screw(31,434,5); s.screw(384,428,5)
    if s.base:   # MM-P234: a fifth straw tuft on the peak, so Shed Head has all five strands (the drawing has four)
        s.note('hair',k=2,x=207,y=100,dx=2,dy=-15)
        for k in (-6,0,6): s.ink([(207+k,106),(207+k*.6+1,96),(209+k*1.5,86)],3,a=.6,rim=True)
