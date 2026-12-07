"""v6.6 × v6.7 no arquivo escrito: F2 (fase pela bateria), F3 (guitarra/baixo sem legato nos tempos de tercina), F4 (voz legato 2)."""
import sys, pickle, numpy as np
sys.path.insert(0,'/home/claude/bench/v65')
import delivered as D
from figures import *
from versions import inputs
from f2bench import stats, phase_shift
from collections import defaultdict
K=['escritas','casadas','figura_certa','ataque_exato','dur_exata','dur_16','pausas_mantidas','pausas_escritas','pausas_falsas']
MUSICAL={'kissfull':0,'springfull':1}   # Spring: o .mid começa 1 tempo deslocado (bumbo no tempo 4 do arquivo)
def run(song, parts, v67, beatsfile=None):
    D.FILL={'DRUMS':4,'GUITAR':1,'BASS':1,'VOCALS':2 if v67 else 1}; D.TUPFILL='zero' if v67 else 'same'
    D.cands=cands_fold; D.TUN=auto_tun(parts)
    bt=np.loadtxt(beatsfile or f'{D.V}/{song}.beats'); grid=D.TxGrid(bt[:,0]); shift=0
    drums=[(s,k) for s,e,k in dict(parts).get('DRUMS',[])]
    if v67 and drums:
        Kc,Sc,Cc=stats(bt[:,0],0,drums); shift=phase_shift(Kc,Sc,Cc)
        grid.qp=grid.qp-shift
    st=defaultdict(lambda: defaultdict(int)); segs,q0,fb=D.build(grid,parts,st)
    return segs,q0,shift
def ties(segs,part,q0):
    n=0
    for s,e,ks,_ in segs.get(part,[]):
        a=s/12+q0; b=e/12+q0
        if np.floor(a/4+1e-9)!=np.floor((b-1e-6)/4): n+=1
    return n
if __name__=='__main__':
    for song in ['kissfull','springfull']:
        parts=inputs(song,'6.6')
        for v67 in [False,True]:
            segs,q0,shift=run(song,parts,v67)
            c=round((np.loadtxt(f'{D.V}/{song}.beats')[0,0]/48000-OFF[song])*BPM[song]/60)
            # posição no compasso: tempo escrito (q do score mod 4) × tempo musical do gabarito
            ok=((-(c)-MUSICAL[song]-(-shift if False else 0)) % 4)  # deslocamento constante entre as contagens
            barok = 1.0 if ((-c - MUSICAL[song] - shift) % 4)==0 else 0.0
            for part in ['GUITAR','BASS','VOCALS']:
                if part not in segs or (song=='kissfull' and part=='VOCALS') or (song=='springfull' and part=='GUITAR'): continue
                r=figs(song,part,segs,q0-shift if False else q0,c+shift)
                print(('v6.7' if v67 else 'v6.6'),song,part,f'Tempo1 {shift:+d} compasso_certo {barok:.0%} ligaduras_na_barra {ties(segs,part,q0)}',{k:r[k] for k in K},flush=True)
    # violão (sem gabarito): contagens
    n,_=pickle.load(open('/home/claude/bench/out/mus_violao_medium.pkl','rb'))
    g=[(s,e,k) for p,k,s,e in n if 36<=k<=91]
    for v67 in [False,True]:
        segs,q0,shift=run('violao',[('GUITAR',g)],v67,'/home/claude/bench/v65/violao.beats')
        S=segs['GUITAR']; rests=sum(1 for (a,b,_,_),(a2,_,_,_) in zip(S,S[1:]) if a2>b)
        print(('v6.7' if v67 else 'v6.6'),'violao GUITAR notas',sum(len(k) for _,_,k,_ in S),'ataques',len(S),'pausas escritas',rests,'ligaduras na barra',ties(segs,'GUITAR',q0))
