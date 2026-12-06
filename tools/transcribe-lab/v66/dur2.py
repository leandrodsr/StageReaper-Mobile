import sys; sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/bench/scripts')
import delivered as D, numpy as np
from ev import *; from mus65 import gt_notes, OFF, mus
from voice64 import pesto, f0notes
from collections import defaultdict
D.TUN={'GUITAR':[36,43,48,53,57,62],'BASS':[23,28,33,38,43]}
def durerr(est,gt):
    gi={}
    for s,e,k in gt: gi.setdefault(k,[]).append((s,e))
    a=[]
    for s,e,k in est:
        c=[x for x in gi.get(k,[]) if abs(x[0]-s)<=0.125]
        if c: x=min(c,key=lambda x:abs(x[0]-s)); a.append((e-s)-(x[1]-x[0]))
    a=np.array(a); return f'n={len(a)} ok≤1/16={np.mean(np.abs(a)<=0.25):.3f} viés={np.median(a):+.3f}q'
hz,cf=pesto(np.load('/home/claude/bench/out/springfull_other.npy').astype(np.float32).ravel()); vn=f0notes(hz,cf)
for f in [4,1,0]:
    D.FILL={'DRUMS':4,'GUITAR':f,'BASS':f,'VOCALS':f}
    for song,parts in [('kissfull',['GUITAR','BASS']),('springfull',['BASS','VOCALS'])]:
        beats=np.loadtxt(f'{V}/{song}.beats')[:,0]; G=Grid(beats/48000); grid=D.TxGrid(beats)
        P,_=mus(song); A=np.load(f'{V}/{song}_adtof.npy')
        L=[('DRUMS',[(t,t+.1,k) for t,k in D.peaks(A)]),('GUITAR',[(s,e,k) for s,e,k in P.get('GUITAR',[]) if 36<=k<=91]),('BASS',[(s,e,k) for s,e,k in P.get('BASS',[]) if 23<=k<=67])]
        if song=='springfull': L=[L[0],L[2],('VOCALS',[(s,e,int(k)) for s,e,k in vn])]
        st=defaultdict(lambda: defaultdict(int)); segs,q0,_=D.build(grid,L,st); gt=gt_notes(song)
        for p in parts:
            g=[(G.q(s+OFF[song]),G.q(e+OFF[song]),k) for s,e,k in gt[p.lower()]]
            dl=[(s/12+q0,e/12+q0,k) for s,e,ks,_ in segs[p] for k in ks]
            raw=[(G.q(s),G.q(e),k) for s,e,k in dict(L)[p]]
            print(f'fill {f} {song} {p}: cru {durerr(raw,g)} | entregue {durerr(dl,g)}')
