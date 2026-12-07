"""Figuras rítmicas escritas (código do app, réplica validada pelo teste JVM) × figuras exatas do gabarito .mid."""
import sys, math, pickle, numpy as np, os
sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/bench/scripts')
import delivered as D
from ev import *; from mus65 import gt_notes, OFF, mus
from collections import defaultdict
FIX='/home/claude/stagereaper-mobile/app/src/test/resources/transcription'
BPM={'kissfull':121.434,'springfull':100.0}
def csv(n):
    out=[]
    for l in open(f'{FIX}/{n}'):
        p=l.strip().split(',')
        if len(p)==2: out.append((float(p[0]),float(p[0])+.1,int(p[1])))
        elif len(p)==3: out.append((float(p[0]),float(p[1]),int(p[2])))
    return out
_c0=D.cands
def cands_fold(keys,tun,maxf=24):
    c,fb=_c0(keys,tun,maxf)
    if fb and len(set(keys))>1:
        def fold(k):
            while k<tun[0]: k+=12
            while k-tun[-1]>maxf: k-=12
            return k
        c2,fb2=_c0(sorted(set(fold(k) for k in keys)),tun,maxf)
        if not fb2: return c2,True
    return c,fb
def auto_tun(parts):
    t={'GUITAR':[40,45,50,55,59,64],'BASS':[28,33,38,43]}
    for p,L in parts:
        if not L: continue
        m=min(k for s,e,k in L)
        if p=='GUITAR': t[p]=[40,45,50,55,59,64] if m>=40 else ([38,45,50,55,59,64] if m>=38 else [36,43,48,53,57,62])
        if p=='BASS': t[p]=[28,33,38,43] if m>=28 else [23,28,33,38,43]
    return t
def deliver(song, parts, fill, auto):
    D.FILL={'DRUMS':4,'GUITAR':fill,'BASS':fill,'VOCALS':fill}
    D.cands=cands_fold if auto else _c0
    D.TUN=auto_tun(parts) if auto else {'GUITAR':[40,45,50,55,59,64],'BASS':[28,33,38,43]}
    beats=np.loadtxt(f'{D.V}/{song}.beats')[:,0]; grid=D.TxGrid(beats)
    st=defaultdict(lambda: defaultdict(int)); segs,q0,fb=D.build(grid,parts,st)
    c=round((beats[0]/48000-OFF[song])*BPM[song]/60)   # semínima do gabarito onde cai a batida 0 do .beatmap
    return segs,q0,c,st
def gtq(song,part):
    b=BPM[song]; return sorted((s*b/60,(e-s)*b/60,k) for s,e,k in gt_notes(song)[part])
def figs(song, part, segs, q0, c):
    G=gtq(song,part.lower()); W=[]
    for s,e,ks,_ in segs.get(part,[]):
        for k in ks: W.append((s/12+q0+c,(e-s)/12,k))
    W.sort(); wq=np.array([w[0] for w in W]); used=np.zeros(len(W),bool)
    m=on=du=d16=full=0; sub=defaultdict(int)
    for q,d,k in G:
        lo=np.searchsorted(wq,q-.125); hi=np.searchsorted(wq,q+.125,'right'); best=-1
        for j in range(lo,hi):
            if not used[j] and W[j][2]==k and (best<0 or abs(wq[j]-q)<abs(wq[best]-q)): best=j
        if best<0: continue
        used[best]=True; m+=1; wqj,wd,_=W[best]
        o=abs(wqj-q)<.01; dd=abs(wd-d)<.01; on+=o; du+=dd; d16+=abs(wd-d)<=.25; full+=(o and dd)
        tg='tercina' if abs(q*4-round(q*4))>.01 else 'reta'; tw='tercina' if abs(wqj*4-round(wqj*4))>.01 else 'reta'; sub[(tg,tw)]+=1
    # pausas do gabarito (linhas monofônicas: baixo, melodia) ≥ 1/16
    rests=ok=fake=gaps_w=0
    if part in ('BASS','VOCALS'):
        segs_w=sorted((s/12+q0+c,e/12+q0+c) for s,e,ks,_ in segs.get(part,[]))
        sw=np.array([a for a,b in segs_w]); ew=np.array([b for a,b in segs_w])
        def sounding(x):
            i=np.searchsorted(sw,x,'right')-1; return i>=0 and ew[i]>x
        gs=sorted((q,q+d) for q,d,k in G)
        for (a,b),(a2,_) in zip(gs,gs[1:]):
            if a2-b>=.25: rests+=1; ok+= not sounding((b+a2)/2)
        gss=np.array([a for a,b in gs]); ges=np.array([b for a,b in gs])
        def gsound(x):
            i=np.searchsorted(gss,x,'right')-1; return i>=0 and ges[i]>x-1e-6
        for (a,b),(a2,_) in zip(segs_w,segs_w[1:]):
            if a2-b>=.25: gaps_w+=1; fake+= gsound((b+a2)/2)
    return dict(gab=len(G),escritas=len(W),casadas=m,ataque_exato=round(on/max(1,m),3),dur_exata=round(du/max(1,m),3),
                dur_16=round(d16/max(1,m),3),figura_certa=round(full/len(G),3),
                tercinas={f'{a}->{b}':v for (a,b),v in sub.items()}, pausas_gab=rests, pausas_mantidas=round(ok/max(1,rests),3), pausas_escritas=gaps_w, pausas_falsas=fake)
def crosstab(song, part, segs, q0, c, top=12):
    from collections import Counter
    G=gtq(song,part.lower()); W=[]
    for s,e,ks,_ in segs.get(part,[]):
        for k in ks: W.append((s/12+q0+c,(e-s)/12,k))
    W.sort(); wq=np.array([w[0] for w in W]); used=np.zeros(len(W),bool); C=Counter()
    for q,d,k in G:
        lo=np.searchsorted(wq,q-.125); hi=np.searchsorted(wq,q+.125,'right'); best=-1
        for j in range(lo,hi):
            if not used[j] and W[j][2]==k and (best<0 or abs(wq[j]-q)<abs(wq[best]-q)): best=j
        if best<0: continue
        used[best]=True; C[(round(d,3),round(W[best][1],3))]+=1
    return C.most_common(top)
