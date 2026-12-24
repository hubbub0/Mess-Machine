# Door Mouth (Face 3), as approved Dec 24.
from pen import *
def draw(s):
    c=s.c
    # antenna eye and horns
    s.ink([(300,240),(318,206),(332,186)],20,a=.8,rim=True); s.ink([(300,240),(318,206),(332,186)],14,col=PAPER,a=.6)
    for i,p in enumerate(([(66,170),(46,128),(92,150)],[(118,134),(112,92),(150,126)],[(196,128),(206,90),(228,132)],[(246,146),(272,116),(276,166)])):
        s.note('horn',k=i,pts=p); s.shape(p,PAPER,3.6,sm=False,a=.8,streak=PURP,per=6,rim=True)
    # ears: suckered stumps
    for d,p in ((-1,[(46,300),(18,292),(4,318),(8,356),(34,372),(52,356)]),(1,[(366,300),(394,290),(408,318),(404,358),(378,372),(360,356)])):
        s.note('ear',side=0 if d<0 else 1,pts=p)
        s.shape(p,PAPER,3.6,a=.9,glow=PURP,streak=PURP,lvl=.5); x=26 if d<0 else 387
        for yy,r in ((314,7),(334,6),(352,5)): s.shape(s.ell(x,yy,r,r,9),MOUTH,2,a=.4)
    # the body is the head
    b=[(40,330),(38,230),(62,166),(130,130),(214,126),(286,150),(338,214),(366,300),(376,420),(384,520),(400,596),(352,622),(206,628),(70,624),(14,600),(30,510),(36,420)]
    s.shape(b,PAPER,4.8,a=1.7,rim=True)
    s.hatch(320,230,26,60,16,1.1,1.3,.65,18); s.hatch(44,380,14,60,12,1.8,1.3,.65,18); s.hatch(200,136,60,12,12,1.6,1.2,.6,14)
    for x,y,r in ((44,592,12),(368,590,13),(342,606,7),(76,606,7)): s.shape(s.ell(x,y,r,r*.8,10),PAPER,2.6,a=.6,streak=PURP,per=5)
    # one enormous eye, one small one that minds its own business
    s.eye(136,232,76,(12,8),'spiral',lid=.13,w=4.6,side=0); s.eye(334,178,33,(-7,4),'spiral',w=3.8,bag=False,side=1)
    s.brow([(54,160),(120,136),(196,158)],9,1.2,side=0); s.brow([(302,136),(334,124),(368,140)],7,1,rim=True,side=1)
    for a in (2.5,2.9,3.3,.2,-.15): s.ink([(136+76*math.cos(a)*.97,232+76*math.sin(a)*.97),(136+58*math.cos(a+.06),232+58*math.sin(a+.06)),(136+50*math.cos(a),232+50*math.sin(a))],1.5,col=(.75,.2,.22),a=.8)
    s.rec(262,196,11); s.play([(306,238),(334,232),(338,256),(310,262)],[(316,240),(329,246),(318,254)])
    # nose
    s.snare(252,296,24); s.nostril(220,328,17,13); s.nostril(286,325,17,13); s.cymbal(82,330,20); s.cheek(334,306,21)
    s.note('stache',pts=[(136,370),(148,356),(170,346),(196,352),(206,352),(250,350),(296,350),(330,366)])
    s.ink([(196,352),(170,346),(148,356),(136,370)],7,a=1); s.ink([(206,352),(250,350),(296,350),(330,366)],7,a=1)
    # door mouth with spikes down the sides
    m=[(34,600),(38,440),(74,384),(140,366),(262,364),(334,382),(372,436),(380,598),(206,612)]
    s.note('mouth',pts=m); s.shape(m,MOUTH,4.8,a=1.4,glow=LIME)
    for i in range(4):
        y=520+i*22; s.shape([(38,y),(38,y+19),(66,y+9)],PAPER,2.6,sm=False,a=.6); s.shape([(377,y),(378,y+19),(350,y+10)],PAPER,2.6,sm=False,a=.6)
    cv=lambda x:.0011*(x-206)**2-2
    s.teeth(46,366,384,50,cv,style='fang',lit=None if s.base else 3,row=0,cv='arch'); s.teeth(46,366,452,48,lambda x:cv(x)*.35,style='fang',up=False,row=1,cv='arch35')
    # the tongue is the strum: six strings on it
    t=[(120,540),(160,520),(206,528),(252,518),(296,540),(312,610),(296,668),(206,688),(116,668),(102,606)]
    s.note('tongue',pts=t); s.shape(t,(.93,.55,.62),4.2,a=1.2,rim=True)
    for i in range(6):
        y=548+i*22; p=[(114-i*1+(6 if i==0 else 0),y+2),(206,y+10),(302-(8 if i==0 else 0),y)]
        s.note('string',k=i,pts=p,w=3.4); s.ink(p,3.4,a=.7,col=PURP); s.ink([(114+(6 if i==0 else 0),y+5),(206,y+13),(302-(8 if i==0 else 0),y+3)],1.3,a=.5)
    if s.base:   # MM-P234: a fifth horn, low on his left, so Door Mouth has all five strands (the drawing has four)
        p=[(44,262),(10,226),(48,236)]; s.note('horn',k=4,pts=p); s.shape(p,PAPER,3.6,sm=False,a=.8,streak=PURP,per=6,rim=True)
