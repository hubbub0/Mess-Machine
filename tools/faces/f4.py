# Root Egg (Face 4), as approved Dec 24.
from pen import *
def draw(s):
    c=s.c
    # roots: the beard, six of them, wet at the ends
    for i,x in enumerate((112,150,188,228,270,312)):
        d=(x-206)*.26; q=[(x,548),(x+d*.3-5,588),(x+d*.7+6,630),(x+d,676+(i%3)*8)]; s.note('string',k=i,pts=q,w=13)
        s.ink(q,13,a=1.3,rim=True); s.ink(q,8,a=.9,col=PURP); s.ink([(x+3,556),(x+d*.7+8,628)],1.6,a=.6)
        s.drip(x+d,672+(i%3)*8,16,8,PAPER,PURP)
    for x,dx in ((66,-34),(344,38),(112,-22),(300,22)): s.ink([(x,552),(x+dx*.5,574),(x+dx,584),(x+dx*1.3,606)],6,a=1.2,rim=True)
    # grass hair
    for i,(x,y,dx) in enumerate(((92,176,-26),(140,132,-14),(206,112,2),(270,130,16),(322,178,28))):
        s.note('hair',k=i,x=x,y=y,dx=dx,dy=-32)
        for k in (-8,-2,4,10): s.ink([(x+k,y+14),(x+k+dx*.4,y-10),(x+k*1.4+dx,y-32+abs(k)*.8)],3.2,a=.8,rim=True)
    # egg skull
    egg=[(206,112),(290,132),(348,200),(380,300),(382,410),(356,506),(300,556),(206,570),(110,556),(52,506),(28,410),(32,300),(64,200),(122,134)]
    s.shape(egg,PAPER,4.8,a=1.7,rim=True)
    # fungus ears
    for d in (-1,1):
        x=206+d*163; s.note('ear',side=0 if d<0 else 1,pts=[(x-d*4,294),(x+d*38,300),(x+d*26,359),(x-d*4,360)])
        for k,(y,w) in enumerate(((300,38),(328,34),(352,26))): s.shape([(x-d*4,y-6),(x+d*w*.6,y-12),(x+d*w,y),(x+d*w*.6,y+7),(x-d*4,y+8)],PAPER,3.2,a=.6,rim=True,glow=PURP if k==0 else None,streak=PURP,lvl=.6,per=5)
    # cracks
    for p in ([(214,114),(204,150),(222,176),(206,214),(224,246),(212,274)],[(222,176),(252,190),(262,222)],[(206,214),(182,226),(176,246)],[(300,140),(286,170),(306,196),(296,220)],[(376,330),(350,340),(342,366),(356,384)],[(34,420),(60,410),(72,424)]):
        s.ink(p,3.6,sm=False,a=1.4); s.ink([(x+4,y+3) for x,y in p],1.3,sm=False,a=1.2,al=.7)
    s.hatch(300,470,50,50,20,2.2,1.3,.65,20); s.hatch(50,470,40,40,14,1.0,1.3,.65,20); s.hatch(330,240,28,60,14,1.4,1.3,.6,18)
    # left eye glares out of a hole in the shell
    hole=[]
    for i in range(18): a=i/18*6.2832; r=(64 if i%2 else 45)+s.r.uniform(-6,8); hole.append((122+r*1.08*math.cos(a),258+r*math.sin(a)))
    s.shape(hole,INK,3.4,sm=False,a=1.1)
    for i in range(40): a=s.r.uniform(0,6.28); s.ink([(122+40*math.cos(a),258+38*math.sin(a)),(122+54*math.cos(a+.1),258+50*math.sin(a+.1))],1.3,sm=False,a=.4,col=LIME,al=.7)
    s.eye(122,258,37,(4,2),'burst',bag=False,w=3.6,side=0); s.eye(296,262,35,(-4,2),'spiral',lid=.24,w=4,side=1)
    s.brow([(72,196),(112,184),(160,200)],8,1.1,side=0); s.brow([(256,204),(300,196),(340,218)],8,1.1,side=1)
    for x,l in ((284,26),(312,40)): s.drip(x,300,l,9,PAPER,TEAL)
    s.rec(206,152,11); s.play([(40,226),(66,220),(70,244),(44,250)],[(49,228),(62,234),(51,242)])
    s.snare(208,318,25); s.nostril(170,350,18,13); s.nostril(248,349,18,13); s.cymbal(88,344,20); s.cheek(330,352,0.1+20)
    # moss moustache
    st=[(206,370),(258,366),(306,380),(328,400),(284,396),(206,392),(130,398),(86,402),(110,380),(156,366)]
    s.note('stache',pts=st); s.shape(st,(.25,.40,.18),3,a=1.8)
    for k in range(16): x=104+k*13.5; s.ink([(x,382+abs(k-7.5)*1.2),(x-4,398+s.r.uniform(-2,8)+abs(k-7.5)*1)],2,a=.4,col=(.10,.16,.08))
    # the mouth is the biggest crack of all
    top=[(26,430)]; n=11
    for i in range(1,n): top.append((26+i*36,410+(9 if i%2 else -6)+s.r.uniform(-2,2)))
    bot=[(388,436),(384,500)]
    for i in range(1,n): bot.append((384-i*36,536+(-8 if i%2 else 7)+s.r.uniform(-2,2)))
    s.note('mouth',pts=top+bot+[(26,500)]); s.shape(top+bot+[(26,500)],MOUTH,4.4,sm=False,a=1,glow=LIME)
    s.teeth(38,376,420,50,lambda x:s.r.uniform(-3,3),lit=None if s.base else 6,row=0,cv='jitter'); s.teeth(38,376,474,48,lambda x:s.r.uniform(-3,3),row=1,cv='jitter')
