import sys, json, pickle, numpy as np; sys.path.insert(0,'/home/claude/bench/scripts'); sys.path.insert(0,'/home/claude/bench/v65')
from ev import *; from musan import part_of
OFF={'kissfull':-1.93,'springfull':-0.52}
PMAP={'GUITAR':'guitar','BASS':'bass','VOCALS':'vocals','DRUMS':'drums','KEYS':'keys'}
def mus(song, src=''):
    notes,info=pickle.load(open(f'{B}/out/mus_{song}_medium{src}.pkl','rb')); hv=any(52<=n[0]<=54 for n in notes)
    out={}
    for p,k,s,e in notes: out.setdefault(part_of(p,hv),[]).append((s,e,k))
    return out,info
def gtp(song,part):
    off=OFF[song]
    if part=='drums': return gt_drums(song,off)
    return [(s+off,k) for s,e,k in gt_notes(song).get(part,[])]
def ev(song, part, est, drums=False):
    G=Grid(np.loadtxt(f'{V}/{song}.beats')[:,0]/48000); g=gtp(song,part)
    if not g: return None
    if drums: est=[(t,{35:36,36:36,38:38,40:38,37:38,42:42,44:42,46:42,49:49,51:49,57:49,52:49,55:49,41:47,43:47,45:47,47:47,48:47,50:47}.get(k)) for t,k in est]; est=[x for x in est if x[1]]
    r=f1(est,g,G); return dict(nota=r[0],ritmo=r[1],n=r[2],gt=r[3],atraso_ms=lag(est,g)[0])
if __name__=='__main__':
    for song in sys.argv[1].split(','):
        P,info=mus(song); print(song,info)
        for part in ['DRUMS','BASS','GUITAR','VOCALS','KEYS']:
            est=[(s,k) for s,e,k in P.get(part,[])]
            print(' VS',part,ev(song,PMAP[part],est,part=='DRUMS'))
        try:
            S,_=mus(song,'_guitar'); est=[(s,k) for s,e,k in S.get('GUITAR',[])]; print(' STEM guitarra',ev(song,'guitar',est))
        except FileNotFoundError: pass
