# checks each skin's touch areas: room for a finger, each middle lands on its own part, clear of the corner keys
import sys,math,numpy as np
import spec,teethzones
from PIL import Image,ImageDraw
def contains(z,u,v):
    if z[1]=='circle': return math.hypot(u-z[2],v-z[3])<=z[4]
    if z[1]=='box': return z[2]<=u<=z[4] and z[3]<=v<=z[5]
    a,b,c,d,r=z[2:7]; dx,dy=c-a,d-b; t=max(0,min(1,((u-a)*dx+(v-b)*dy)/(dx*dx+dy*dy))); return math.hypot(u-a-dx*t,v-b-dy*t)<=r
def center(z):
    if z[1]=='circle': return z[2],z[3]
    if z[1]=='box': return (z[2]+z[4])/2,(z[3]+z[5])/2
    a,b,c,d,r=z[2:7]; return (min(a,c)+max(a,c))/2,(min(b,d)+max(b,d))/2
def hit(zs,u,v):
    for z in zs:
        if contains(z,u,v): return z[0]
# corner keys at 360 x 520 dp face (units): Skin + Pads bottom left, Edit bottom right (generous)
S=360/102; KEYS=[(-1,154-(6+44+6+44+6)/S,(6+56)/S-1,154),(101-(6+64)/S,154-(6+44)/S,101,154)]
bad=0
for i in (1,2,3,4):
    sk=spec.IDS[i]
    for n in (6,8,10):
        pre,post=spec.zones(i); zs=pre+teethzones.zones(i,n)+post
        own={}
        for u in np.arange(-1,101.01,.5):
            for v in np.arange(0,154.01,.5):
                h=hit(zs,u,v)
                if h: own[h]=own.get(h,0)+1
        for z in zs:
            a=own.get(z[0],0)*.25; c=center(z); h=hit(zs,*c)
            kk=any(k[0]<=c[0]<=k[2] and k[1]<=c[1]<=k[3] for k in KEYS)
            if a*(S*S)<24*24*1.15 or h!=z[0] or kk:
                bad+=1; print(sk,n,z[0],'own %.0f u2 (%.0f dp2 at 360)'%(a,a*S*S),'centre hits',h,'under key' if kk else '')
    # picture
    pre,post=spec.zones(i); zs=pre+teethzones.zones(i,8)+post
    im=Image.open(f'/tmp/base{i}.png').convert('RGBA'); W,H=im.size; k=W/412
    bg=Image.new('RGBA',im.size,(16,18,17,255)); im=Image.alpha_composite(bg,im); d=ImageDraw.Draw(im)
    P=lambda u,v:((u+1)*spec.A*k,(v*spec.A+spec.Y0-83)*k)
    for z in zs:
        col=(255,60,60) if z[0].startswith(('teeth','fill')) else (60,200,255) if z[0].startswith('lip') else (255,255,0)
        if z[1]=='box': d.rectangle([P(z[2],z[3]),P(z[4],z[5])],outline=col,width=3)
        elif z[1]=='circle': x,y=P(z[2],z[3]); r=z[4]*spec.A*k; d.ellipse([x-r,y-r,x+r,y+r],outline=col,width=3)
        else: d.line([P(z[2],z[3]),P(z[4],z[5])],fill=col,width=int(z[6]*2*spec.A*k*.3))
        c=center(z); d.text(P(*c),z[0],fill=(255,255,255))
    for kq in KEYS: d.rectangle([P(kq[0],kq[1]),P(kq[2],kq[3])],outline=(255,0,255),width=4)
    im.convert('RGB').save(f'/tmp/zones{i}.png')
print('problems',bad)
