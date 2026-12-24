# MM-P234: where each part of the four drawn faces sits, in the Face's units (102 across, 154 down; FaceLayout), read
# off the drawing scripts' own coordinates. Touch areas are tried in this order (as FaceLayout.zones): the teeth are
# added between the gadgets and the lips by the app, because their widths follow the key.
import importlib, math
from pen import Pen
A=412/102; Y0=83+(629-154*A)/2          # art dp per unit; the art's y at unit 0 (the drawings sit on a 412 x 629 canvas)
def U(x,y): return (x/A-1,(y-Y0)/A)
SEEDS={1:11,2:5,3:23,4:31}; IDS={1:'shed',2:'runny',3:'door',4:'root'}
def log(i):
    s=Pen(SEEDS[i],base=True,k=1); importlib.import_module(f'f{i}').draw(s); return s.log
def box(id,l,t,r,b): return (id,'box',l,t,r,b)
def circ(id,x,y,r): return (id,'circle',x,y,r)
def seg(id,x1,y1,x2,y2,r=4.5): return (id,'seg',x1,y1,x2,y2,r)

def first(L,kind,**kw): return [e for e in L if e['kind']==kind and all(e.get(k)==v for k,v in kw.items())]
def eyebox(e): x,y=U(e['x'],e['y']); r=e['r']/A; ry=e['ry']/A; return (x-r,y-ry,x+r,y+ry)
def polybox(p,pad=0): q=[U(*z) for z in p]; X=[a for a,b in q]; Y=[b for a,b in q]; return (min(X)-pad,min(Y)-pad,max(X)+pad,max(Y)+pad)

# the eye-hold gadgets: the drawings have none, so the app draws a small lensed bolt here (units)
GADGETS={'shed':((20.0,61.5),(81.0,59.5)),'runny':((36.5,32.5),(64.0,32.5)),'door':((54.5,22.0),(89.0,44.0)),'root':((10.0,46.5),(87.0,44.0))}
GR=4.6

def zones(i):
    L=log(i); sk=IDS[i]
    rec=first(L,'rec')[0]; play=first(L,'play')[0]; eyes=[first(L,'eye',side=k)[0] for k in (0,1)]; brows=[first(L,'brow',side=k)[0] for k in (0,1)]
    sn=first(L,'snare')[0]; nos=first(L,'nostril'); cy=first(L,'cymbal')[0]; ch=first(L,'cheek')[0]; st=first(L,'stache')[0]; ears=[first(L,'ear',side=k)[0] for k in (0,1)]
    strings=sorted(first(L,'string'),key=lambda e:e['k'])
    rx,ry=U(rec['x'],rec['y']); pb=polybox(play['pts']); g=GADGETS[sk]
    pre=[circ('rec',rx,ry,5.6),circ('play',(pb[0]+pb[2])/2,(pb[1]+pb[3])/2,4.8 if sk=='runny' else 5.4),circ('gadget-l',*g[0],GR),circ('gadget-r',*g[1],GR)]
    E=[eyebox(e) for e in eyes]; B=[polybox(b['pts']) for b in brows]
    sx,sy=U(sn['x'],sn['y']); n0=U(nos[0]['x'],nos[0]['y']); n1=U(nos[1]['x'],nos[1]['y'])
    cyx,cyy=U(cy['x'],cy['y']+5); chx,chy=U(ch['x'],ch['y'])
    S=polybox(st['pts'])
    T=dict(LIPS[sk]); EX=EXTRA[sk]
    post=[]
    for id in ('lip-up','lip-up-r','lip-low','lip-low-r','lip-up-m','lip-low-m'): post.append(box(id,*T[id]))
    for k,s in ((0,'l'),(1,'r')): post.append(box('bag-'+s,*EX.get('bag-'+s,(E[k][0]+1,E[k][3],E[k][2]-1,E[k][3]+6.5))))
    for k,s in ((0,'l'),(1,'r')): post.append(box('lid-'+s,*EX.get('lid-'+s,(E[k][0],B[k][3]-.5,E[k][2],E[k][1]+3))))
    for k,s in ((0,'l'),(1,'r')): post.append(box('eye-'+s,*E[k]))
    post.append(circ('nose',sx,sy,EX.get('nose',6.2)))
    nr=EX.get('nostril',5.4); post+= [circ('nostril-l',*n0,nr),circ('nostril-r',*n1,nr)]
    post+= [circ('cheek-l',cyx,cyy,EX.get('cheek',6.6)),circ('cheek-r',chx,chy,EX.get('cheek',6.6))]
    st0,st1,top,bot=S[0]-1,S[2]+1,EX.get('stache-t',S[1]-2),EX.get('stache-b',S[3]+1); m=(st0+st1)/2
    post+= [box('stache-l',st0,top,m-4.5,bot),box('stache-m',m-4.5,top,m+4.5,bot),box('stache-r',m+4.5,top,st1,bot)]
    for k,s in ((0,'l'),(1,'r')): post.append(box('brow-'+s,*EX.get('brow-'+s,(B[k][0]-1,B[k][1]-4,B[k][2]+1,B[k][3]-.5))))
    post.append(box('beard',*EX['beard']))
    for k,s in ((0,'l'),(1,'r')): post.append(box('ear-'+s,*EX.get('ear-'+s,polybox(ears[k]['pts'],1.2))))
    for k in range(5): post.append(seg('hair-%d'%k,*HAIR[sk][k]))
    return pre,post

def hairsegs(i):
    L=log(i); out={}
    for e in first(L,'hair'): out[e['k']]=U(e['x'],e['y']+6)+U(e['x']+e['dx'],e['y']+e['dy'])
    for e in first(L,'horn'):
        p=e['pts']; b=((p[0][0]+p[2][0])/2,(p[0][1]+p[2][1])/2); out[e['k']]=U(*b)+U(*p[1])
    return [out[k] for k in range(5)]

LIPS={
 'shed': {'lip-up':(2.5,78.5,16,86.5),'lip-up-r':(84.5,77.5,98,85.5),'lip-low':(2.5,114.5,16,122),'lip-low-r':(84.5,113.5,98,121),'lip-up-m':(20,83.6,80,86.4),'lip-low-m':(18,113.6,82,116.6)},
 'runny':{'lip-up':(1,75.5,13.5,83.5),'lip-up-r':(88.5,75,99.5,83),'lip-low':(1,104,13.5,113),'lip-low-r':(88.5,107.6,99.5,114.5),'lip-up-m':(24,77,77,80.4),'lip-low-m':(20,106.4,80,111.2)},
 'door': {'lip-up':(0.5,72,10.4,87.5),'lip-up-r':(89.6,72,99.5,87.5),'lip-low':(0.5,87.5,10.4,104),'lip-low-r':(89.6,87.5,99.5,104),'lip-up-m':(34,70.4,66,73.2),'lip-low-m':(26,104.6,74,108.6)},
 'root': {'lip-up':(0,72,8.4,90),'lip-up-r':(92.1,72,100,90),'lip-low':(0,90,8.4,108),'lip-low-r':(92.1,90,100,108),'lip-up-m':(22,78.6,78,82),'lip-low-m':(20,108.4,80,112.4)},
}
EXTRA={
 'shed': {'beard':(31,116.6,69,141),'lid-l':(23.5,39.8,41,45),'lid-r':(62,38.6,77.5,43.8),'brow-l':(20.5,32.6,42,39.8),'brow-r':(58.5,31.4,80,38.6),'bag-l':(24,59.6,40.4,66.5),'bag-r':(62.5,56.6,77.2,63.5),
          'stache-t':76.6,'stache-b':83.6,'nostril':5.2},
 'runny':{'beard':(27.5,112,71.5,147.5),'lid-l':(6,21.6,28.6,28.5),'lid-r':(72.8,22.4,93.6,29),'brow-l':(5,15.6,29,21.6),'brow-r':(71.5,16.2,95,22.4),'bag-l':(7,47.4,27.5,55),'bag-r':(73.5,46.9,92.5,54.5),
          'stache-t':63.4,'stache-b':77},
 'door': {'beard':(24,108.6,77,149.5),'lid-l':(14,14.8,51.5,22.2),'lid-r':(73.5,12.6,90,16.8),'brow-l':(19.5,7.5,49,14.8),'brow-r':(72,4.6,92,12.6),'bag-l':(22,54.8,44,61),'bag-r':(74,30.9,90,35.6),
          'stache-t':63,'stache-b':70.4,'nostril':4.7},
 'root': {'beard':(18,112.4,86.5,151),'lid-l':(20,28.4,38.4,33.6),'lid-r':(63.6,32.4,81,38.6),'brow-l':(15.5,19.5,40,28.4),'brow-r':(61,24.6,85,32.4),'bag-l':(21,51.7,37.5,57.6),'bag-r':(64.5,52.2,80,58.4),
          'stache-t':68.4,'stache-b':78.6},
}
HAIR={IDS[i]:hairsegs(i) for i in (1,2,3,4)}
HAIR['shed'][2]=(50.25,8.0,50.74,-0.37)
HAIR['runny'][0]=(15.0,18.5,12.6,8.5)
