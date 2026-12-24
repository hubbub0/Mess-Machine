# the teeth's touch areas for n notes a row (the app builds the same in FaceArt.kt)
import math
from spec import A,Y0,U,log,first,IDS
def curve(kind,x):
    if kind=='tilt': return -(x-33)*.022
    if kind=='wave': return 10*math.sin((x-40)/90)*.5-(x-200)*.012
    if kind=='arch': return .0011*(x-206)**2-2
    if kind=='arch35': return .35*(.0011*(x-206)**2-2)
    return 0.0
def mouth(i):
    L=log(i); t=[e for e in L if e['kind']=='teeth']; return t[0],t[1]
def split(up,lo,x): return (up['yt']+curve(up['curve'],x)+up['h']+lo['yt']+curve(lo['curve'],x))/2
def zones(i,n):
    up,lo=mouth(i); x0,x1=up['x0'],up['x1']; w=(x1-x0)/(n+1)
    xs=[x0+k*(x1-x0)/40 for k in range(41)]
    top=min(up['yt']+curve(up['curve'],x) for x in xs)-2; bot=max(lo['yt']+curve(lo['curve'],x)+lo['h'] for x in xs)+2
    spl=[split(up,lo,x) for x in xs]; fs=split(up,lo,x0+w/2)
    u0=x0/A-1; uf=(x0+w)/A-1; u1=x1/A-1; v=lambda y:(y-Y0)/A
    return [('fill-up','box',u0,v(top),uf,v(fs)),('fill-low','box',u0,v(fs),uf,v(bot)),('teeth-up','box',uf,v(top),u1,v(max(spl))),('teeth-low','box',uf,v(min(spl)),u1,v(bot))]
