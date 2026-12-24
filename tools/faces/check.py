# renders each face in full (as drawn) and compares it with Tyler's approved PNG, face area only
import sys,importlib,numpy as np,cv2
from pen import Pen,K
ref='/home/claude/build1218/faces-ref/'; names={1:'Face_1_Shed_Head.png',2:'Face_2_Runny.png',3:'Face_3_Door_Mouth.png',4:'Face_4_Root_Egg.png'}; seeds={1:11,2:5,3:23,4:31}
for i in (1,2,3,4):
    s=Pen(seeds[i]); importlib.import_module(f'f{i}').draw(s); s.sf.flush()
    a=np.frombuffer(s.sf.get_data(),np.uint8).reshape(892*K,412*K,4).astype(np.float32)
    R=cv2.imread(ref+names[i]).astype(np.float32); y0,y1=83*K,712*K
    bg=np.zeros_like(R); bg[y0:y1]=(16,18,17); g=np.random.RandomState(1).randint(0,9,(y1-y0,412*K,1)); bg[y0:y1]+=g
    al=a[...,3:]/255; o=bg*(1-al)+a[...,:3]
    d=np.abs(o[y0:y1]-R[y0:y1]).max(axis=2)
    print(i,'mean diff',d.mean().round(3),'px>40',(d>40).sum())
    cv2.imwrite(f'/tmp/fc{i}.png',np.hstack([o[y0:y1],R[y0:y1],np.dstack([d]*3)*3]).clip(0,255).astype(np.uint8)[::3,::3])
