import sys; sys.path.insert(0,'/home/claude/bench/v65')
import delivered as D, numpy as np, math
from ev import *; from mus65 import gtp
for song in ['kissfull','springfull']:
    res,grid,parts,stats=D.run(song)
    beats=np.loadtxt(f'{V}/{song}.beats')[:,0]; G=Grid(beats/48000)
    bpmI=round(grid.bpm); down=beats[0]/48000
    for p,(segs,q0) in res.items():
        g=gtp(song,{'GUITAR':'guitar','BASS':'bass','VOCALS':'vocals'}[p])
        fb=[(down+(s/12)*60/bpmI,k) for s,e,ks,_ in segs for k in ks]          # fallback: 1 sync point, ignora barOffset
        fbok=[(down+(s/12+q0)*60/bpmI,k) for s,e,ks,_ in segs for k in ks]     # fallback com barOffset aplicado
        print(f'  {song} {p}: .beatmap NÃO confiável (bug) F1 {f1(fb,g,G)[:2]} | mesmo com barOffset {f1(fbok,g,G)[:2]}')
    # GT em tercinas?
    for part in ['bass','guitar','vocals']:
        g=gtp(song,part)
        if not g: continue
        fr=np.array([G.q(t)%1 for t,k in g]); tri=np.mean([min(abs(x-y) for y in (1/3,2/3))<0.04 for x in fr]); st=np.mean([min(abs(x-y) for y in (0,.25,.5,.75,1))<0.04 for x in fr])
        print(f'  GT {song} {part}: ataques em 1/3,2/3 = {tri:.2f}  em 1/16 reto = {st:.2f}')
