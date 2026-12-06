import sys; sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/bench/scripts')
import numpy as np, delivered as D
from voice64 import pesto, f0notes
from ev import *; from mus65 import gtp, mus
from collections import defaultdict
for song in ['springfull']:
    x=np.load(f'/home/claude/bench/out/{song}_other.npy').astype(np.float32).ravel()
    print(song,'vocals stem len s', len(x)/22050)
    hz,cf=pesto(x); vn=f0notes(hz,cf)   # parâmetros do app: 0.4,40,84,0.12,0.08,15,6
    beats=np.loadtxt(f'{V}/{song}.beats')[:,0]; grid=D.TxGrid(beats); G=Grid(beats/48000)
    P,_=mus(song); A=np.load(f'{V}/{song}_adtof.npy')
    parts=[('DRUMS',[(t,t+.1,k) for t,k in D.peaks(A)]),('BASS',[(s,e,k) for s,e,k in P.get('BASS',[]) if 23<=k<=67]),('VOCALS',[(s,e,int(k)) for s,e,k in vn])]
    st=defaultdict(lambda: defaultdict(int)); segs,q0,fb=D.build(grid,parts,st)
    g=gtp(song,'vocals'); raw=[(s,int(k)) for s,e,k in vn]
    dl=[(grid.secAtQuarter(s/12+q0),k) for s,e,ks,_ in segs['VOCALS'] for k in ks]
    print(' PESTO voz cru', f1(raw,g,G), 'lag', lag(raw,g), '| ENTREGUE', f1(dl,g,G), dict(st['VOCALS']))
    # durações: mediana da duração crua vs entregue (em semínimas)
    dq=[(grid.quarterAt(e)-grid.quarterAt(s)) for s,e,k in vn]; dd=[(e-s)/12 for s,e,ks,_ in segs['VOCALS']]
    print(' dur mediana cru %.3f q, entregue %.3f q; entregues < 1/8: %d de %d'%(np.median(dq),np.median(dd),sum(d<0.5 for d in dd),len(dd)))
