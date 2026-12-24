# MM-P234: the pen the four Face skins were drawn with (Tyler approved the drawings on Dec 24). This is the drawing chat's
# pen.py with its later edits (rim strokes, tooth cracks), plus a base mode: in it the parts the app draws live (irises,
# teeth, brows) go to a scratch surface so the random wobble of everything else stays exactly as in the drawings.
import cairocffi as C, math, random, numpy as np, contextlib
INK=(.078,.07,.082); PAPER=(.953,.918,.839); LIME=(.72,.90,.23); TEAL=(.17,.72,.66); PINK=(.94,.36,.68); GOLD=(.85,.66,.25); PURP=(.60,.47,.84); ORG=(.88,.47,.13); MOUTH=(.165,.047,.07); SIL=(.72,.75,.78); RED=(.80,.16,.13); GUM=(.55,.10,.25)
K=3
class Pen:
    def __init__(s,seed=1,base=False,k=K):
        s.k=k; s.sf=C.ImageSurface(C.FORMAT_ARGB32,int(412*k),int(892*k)); s.c=C.Context(s.sf); s.c.scale(k,k); s.r=random.Random(seed); s.c.set_line_cap(1); s.c.set_line_join(1)
        s.base=base; s.log=[]
        s._scratch=C.Context(C.ImageSurface(C.FORMAT_ARGB32,8,8))
    @contextlib.contextmanager
    def off(s,on=True):
        """draws nothing (but uses the same random numbers) while on"""
        if not on: yield; return
        keep=s.c; s.c=s._scratch
        try: yield
        finally: s.c=keep
    def note(s,kind,**kw): s.log.append(dict(kind=kind,**kw))
    def smooth(s,p,close):
        n=len(p); out=[]
        R=range(n if close else n-1)
        for i in R:
            a,b,c,d=[p[(i+k)%n] if close else p[max(0,min(n-1,i+k))] for k in (-1,0,1,2)]
            m=max(3,int(math.dist(b,c)/7))
            for k in range(m):
                t=k/m; out.append(tuple(.5*((2*b[j])+(-a[j]+c[j])*t+(2*a[j]-5*b[j]+4*c[j]-d[j])*t*t+(-a[j]+3*b[j]-3*c[j]+d[j])*t**3) for j in (0,1)))
        if not close: out.append(p[-1])
        return out
    def poly(s,p,close):
        out=[]; n=len(p)
        for i in range(n if close else n-1):
            b,c=p[i],p[(i+1)%n]; m=max(2,int(math.dist(b,c)/9)); out+=[(b[0]+(c[0]-b[0])*k/m,b[1]+(c[1]-b[1])*k/m) for k in range(m)]
        if not close: out.append(p[-1])
        return out
    def pts(s,p,close=True,sm=True,a=1.1):
        q=s.smooth(p,close) if sm else s.poly(p,close); ph=[s.r.uniform(0,6.3) for _ in range(4)]; o=[]
        for i,(x,y) in enumerate(q): o.append((x+a*(math.sin(i*.55+ph[0])+.7*math.sin(i*1.7+ph[1]))+s.r.uniform(-.35,.35)*a,y+a*(math.sin(i*.6+ph[2])+.7*math.sin(i*1.5+ph[3]))+s.r.uniform(-.35,.35)*a))
        return o
    def go(s,q,close=True):
        s.c.new_path(); [s.c.line_to(*z) for z in q]; close and s.c.close_path()
    def ink(s,p,w=3.4,close=False,sm=True,a=1.0,col=INK,raw=False,al=1,rim=False):
        q=p if raw else s.pts(p,close,sm,a); c=s.c
        if rim: s.go(q,close); c.set_source_rgb(*PAPER); c.set_line_width(w+5.5); c.stroke()
        c.set_source_rgba(*col,al)
        n=len(q); L=n if close else n-1; ph=s.r.uniform(0,6)
        for i in range(L):                      # a nib: the line swells and thins
            c.new_path(); c.move_to(*q[i]); c.line_to(*q[(i+1)%n]); c.set_line_width(w*(.82+.30*math.sin(i*.17+ph)+.12*math.sin(i*.9))); c.stroke()
        return q
    def brow(s,p,w=8,a=1,rim=False,side=0):
        """a brow: drawn live by the app (it rises and falls with the finger)"""
        s.note('brow',side=side,pts=p,w=w,rim=rim)
        with s.off(s.base): s.ink(p,w,a=a,rim=rim)
    def shape(s,p,fill=PAPER,w=3.6,sm=True,a=1.1,streak=None,lvl=1.0,glow=None,per=7,shadow=None,rim=False):
        q=s.pts(p,True,sm,a); c=s.c
        if rim: s.go(q); c.set_source_rgb(*PAPER); c.set_line_width(w+7); c.stroke()
        if shadow: c.save(); c.translate(7,9); s.go(q); c.set_source_rgb(*shadow); c.fill(); c.restore()
        if glow:
            for gw,al in ((20,.10),(13,.18),(8,.30)): s.go(q); c.set_source_rgba(*glow,al); c.set_line_width(gw); c.stroke()
        if fill: s.go(q); c.set_source_rgb(*fill); c.fill()
        if streak: s.streak(q,streak,lvl,per)
        if w: s.ink(q,w,True,raw=True)
        return q
    def streak(s,q,col,lvl=1.0,per=7,al=1):
        c=s.c; X=[z[0] for z in q]; Y=[z[1] for z in q]; x0,x1,y0,y1=min(X),max(X),min(Y),max(Y); c.save(); s.go(q); c.clip(); top=y1-(y1-y0)*lvl; c.rectangle(x0,top,x1-x0,y1-top); c.clip(); c.set_source_rgba(*col,.5*al); c.paint(); c.set_source_rgba(*col,al)
        d=(y1-y0)+30; x=x0-d
        while x<x1+10: c.new_path(); c.move_to(x,y1+9); c.line_to(x+d*.62,y0-9); c.set_line_width(per*.6); c.stroke(); x+=per
        c.restore()
    def ell(s,x,y,rx,ry,n=14,rot=0): return [(x+rx*math.cos(i/n*6.2832)*math.cos(rot)-ry*math.sin(i/n*6.2832)*math.sin(rot),y+rx*math.cos(i/n*6.2832)*math.sin(rot)+ry*math.sin(i/n*6.2832)*math.cos(rot)) for i in range(n)]
    def hatch(s,x,y,w,h,n,ang=2.2,lw=1.2,al=.8,ln=16):
        for _ in range(n):
            a=x+s.r.uniform(0,w); b=y+s.r.uniform(0,h); l=s.r.uniform(.5,1)*ln; s.ink([(a,b),(a+l*math.cos(ang),b+l*math.sin(ang))],lw,sm=False,a=.4,al=al)
    def spiral(s,x,y,r,turns=2.6,w=2.4,col=INK,dr=1):
        p=[(x+math.cos(a)*r*a/(turns*6.2832)*1,y+dr*math.sin(a)*r*a/(turns*6.2832)) for a in [i*.33 for i in range(int(turns*6.2832/.33)+1)]]; s.ink(p,w,raw=True,col=col)
    def eye(s,x,y,r,pu=(0,0),kind='spiral',lid=.0,bag=True,ry=None,glow=TEAL,col=TEAL,w=3.4,side=0):
        ry=ry or r; q=s.shape(s.ell(x,y,r,ry),PAPER,None if False else w,glow=glow,a=.9); px,py=x+pu[0],y+pu[1]; c=s.c
        s.note('eye',side=side,x=x,y=y,r=r,ry=ry,pu=pu,iris=kind,lid=lid,bag=bag,w=w,outline=q)
        with s.off(s.base):
            if kind=='spiral': s.shape(s.ell(px,py,r*.56,r*.56),col,2.2,a=.5); s.spiral(px,py,r*.47,2.6,2.2)
            if kind=='ring':
                s.shape(s.ell(px,py,r*.62,r*.62),PAPER,2.6,a=.8,streak=col,per=5); s.shape(s.ell(px,py,r*.36,r*.36),PAPER,2.6,a=.6); s.shape(s.ell(px+1,py,r*.19,r*.19,9),INK,1,a=.4)
            if kind=='cross':
                s.shape(s.ell(px,py,r*.56,r*.52),PAPER,3,a=.8,streak=col,per=5); s.ink([(px-r*.56,py),(px+r*.56,py+1)],3,sm=False,a=.5); s.ink([(px+1,py-r*.52),(px,py+r*.52)],3,sm=False,a=.5)
            if kind=='burst':
                for i in range(26): a=i/26*6.2832; s.ink([(px+math.cos(a)*r*.30,py+math.sin(a)*r*.30),(px+math.cos(a)*r*.80,py+math.sin(a)*r*.80)],1.6,sm=False,a=.3)
                s.shape(s.ell(px,py,r*.46,r*.46),PAPER,2.4,a=.6,streak=col,per=4); s.shape(s.ell(px,py,r*.22,r*.22,9),INK,1,a=.4)
            c=s.c; c.new_path(); c.arc(px-r*.18,py-r*.2,r*.085,0,7); c.set_source_rgb(1,1,1); c.fill()
        c=s.c
        if lid:
            p=[(x+r*1.02*math.cos(a),y+ry*1.02*math.sin(a)) for a in np.linspace(math.pi+.12,2*math.pi-.12,9)]; yb=y-ry+2*ry*lid; p+=[(x+r*.8,yb+2),(x,yb+5),(x-r*.8,yb+2)]
            s.shape(p,PAPER,3,a=.7,streak=col,per=6)
        if bag:
            for k in (0,1): s.ink([(x-r*(.75-.1*k),y+ry+4+k*6),(x,y+ry+11+k*7),(x+r*(.72-.1*k),y+ry+3+k*6)],1.8,a=.6)
    def drip(s,x,y,l,w=9,col=PAPER,streak=None):
        p=[(x-w*.45,y),(x-w*.32,y+l*.5),(x-w*.62,y+l*.86),(x,y+l),(x+w*.62,y+l*.86),(x+w*.3,y+l*.45),(x+w*.45,y)]; s.shape(p,col,2.6,a=.5,streak=streak,per=5)
    def teeth(s,x0,x1,yt,h,curve=lambda x:0,n=9,up=True,lit=None,style='block',row=0,cv=None):
        """one row: silver filling (Hold), gold root, the notes, gold root again. The app draws these live."""
        s.note('teeth',row=row,x0=x0,x1=x1,yt=yt,h=h,up=up,style=style,curve=cv)
        with s.off(s.base): s._teeth(x0,x1,yt,h,curve,n,up,lit,style)
    def _teeth(s,x0,x1,yt,h,curve,n,up,lit,style):
        w=(x1-x0)/n
        for i in range(n):
            x=x0+i*w; j=s.r.uniform; k=curve(x+w/2)+yt; hh=h*(j(.90,1.04)); f=PAPER; st=None
            if i==0: f,st=PAPER,SIL
            elif i in (1,n-1): f,st=PAPER,GOLD
            if lit==i: st=LIME
            g=1.2
            if style=='block': p=[(x+g+j(-1,1),k+j(-1,1)),(x+w-g+j(-1,1),k+j(-1,1)),(x+w-g+j(-2,1),k+hh),(x+w*.5,k+hh+j(-2,2)),(x+g+j(-1,2),k+hh+j(-2,1))]
            elif style=='peg': p=[(x+g+2,k),(x+w-g-2,k),(x+w-g,k+hh*.55),(x+w*.62,k+hh),(x+w*.35,k+hh),(x+g,k+hh*.55)]
            elif style=='fang':
                p=[(x+g,k),(x+w-g,k),(x+w-g-1,k+hh*.62),(x+w*.5,k+hh),(x+g+1,k+hh*.62)]
                if not up: p=[(x+g,k+hh),(x+w-g,k+hh),(x+w-g-1,k+hh*.38),(x+w*.5,k),(x+g+1,k+hh*.38)]
            s.shape(p,f,2.7,sm=False,a=.55,streak=st,per=5)
            if i==0: s.shape(s.ell(x+w/2,k+hh/2,4,4,7),(.25,.24,.26),1.4,a=.3)
            elif s.r.random()<.35 and i!=lit: (lambda u,v,d:s.ink([(x+w*u,k+hh*v),(x+w*(u+d),k+hh*(v+.16)),(x+w*(u+d*.3),k+hh*(v+.27)),(x+w*(u+d*1.4),k+hh*(v+.42))],1.1,sm=False,a=.5))(s.r.uniform(.3,.65),s.r.choice((.06,.12,.45)),s.r.choice((-.13,.13,.08)))
    def cymbal(s,x,y,r=20):
        s.note('cymbal',x=x,y=y,r=r)
        s.ink([(x,y),(x,y+24)],2.6,sm=False,a=.4); s.ink([(x,y+22),(x-10,y+33)],2.2,sm=False,a=.4); s.ink([(x,y+22),(x+9,y+33)],2.2,sm=False,a=.4)
        s.shape(s.ell(x,y+6,r,5,10),PAPER,2.4,a=.4,streak=GOLD,per=4); s.shape(s.ell(x-1,y-3,r,5.5,10,-.12),PAPER,2.4,a=.4,streak=GOLD,per=4)
    def screw(s,x,y,r=7,a=.7,col=(.62,.60,.55)):
        s.shape(s.ell(x,y,r,r,9),col,2.2,a=.4); s.ink([(x-r*.6*math.cos(a),y-r*.6*math.sin(a)),(x+r*.6*math.cos(a),y+r*.6*math.sin(a))],2,sm=False,a=.2)
    def rec(s,x,y,r=13):
        s.note('rec',x=x,y=y,r=r)
        s.shape([(x-r*1.9,y-r*1.1),(x+r*1.9,y-r*1.2),(x+r*2,y+r*1.1),(x-r*1.9,y+r*1.2)],PAPER,2.8,sm=False,a=.7,streak=(.55,.50,.44),per=5); s.shape(s.ell(x,y,r,r,10),RED,2.6,a=.5,glow=RED); s.shape(s.ell(x-3,y-3,3.4,3.4,7),(1,.75,.7),0,a=.2)
        for d in (-1,1): s.screw(x+d*r*1.55,y,3.6)
    def play(s,p,mark):
        """the lime tag with a > on it: Play"""
        s.note('play',pts=p)
        s.shape(p,PAPER,2.8,sm=False,streak=LIME,glow=LIME); s.ink(mark,2.4,sm=False,a=.3)
    def snare(s,x,y,r=24):
        s.note('snare',x=x,y=y,r=r)
        s.shape(s.ell(x,y,r,r*.95),PAPER,3.4,a=.7,glow=GOLD,streak=GOLD,per=6); s.shape(s.ell(x,y,r*.74,r*.70),PAPER,2.6,a=.6)
        for i in range(6): a=i*1.047+.3; s.shape(s.ell(x+math.cos(a)*r*.88,y+math.sin(a)*r*.84,2.6,2.6,6),INK,0,a=.2)
        s.hatch(x-r*.4,y+r*.05,r*.7,r*.35,7,2.4,1.1,.6,8)
    def nostril(s,x,y,rx=15,ry=11,col=PINK):
        s.note('nostril',x=x,y=y,rx=rx,ry=ry)
        s.shape(s.ell(x,y,rx,ry,11),MOUTH,3,a=.7,glow=col); s.ink([(x-rx*.5,y-ry*.1),(x+rx*.3,y-ry*.35)],1.4,a=.2,col=(.5,.2,.28))
    def cheek(s,x,y,r=24,col=PINK):
        s.note('cheek',x=x,y=y,r=r)
        q=s.pts(s.ell(x,y,r,r*.92),True,True,.8); s.streak(q,col,1,6,.75); s.spiral(x,y,r*.72,2.2,1.8)
    def png(s,name,y0=83,y1=712):
        """the face area only, on a clear background"""
        k=s.k; s.sf.flush(); a=np.frombuffer(s.sf.get_data(),np.uint8).reshape(int(892*k),int(412*k),4)[int(y0*k):int(y1*k)].copy()
        al=a[...,3:4].astype(np.float32); rgb=a[...,:3].astype(np.float32)*255/np.maximum(al,1)   # cairo is premultiplied
        from PIL import Image
        Image.fromarray(np.dstack([rgb[...,::-1].clip(0,255),al]).astype(np.uint8),'RGBA').save(name)
