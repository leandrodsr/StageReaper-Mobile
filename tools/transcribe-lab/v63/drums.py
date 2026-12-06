import sys, json, numpy as np; sys.path.insert(0,'/home/claude/bench/scripts'); from common import *
s=sess('adtof_frame_rnn'); NAMES={36:'bumbo',38:'caixa',47:'tons',42:'chimbal',49:'pratos'}
import ctypes as C
def peaks_thr(act, thr, refr=0.05):
    # réplica exata do adtofPeaks (C++) com limiares por classe configuráveis (sem polifonia, que é neutra)
    keys=[36,38,47,42,49]; out=[]
    F=act.shape[0]
    for c in range(5):
        a=act[:,c].astype(np.float64); cs=np.concatenate([[0],np.cumsum(a)])
        l=np.maximum(0,np.arange(F)-10); h=np.minimum(F,np.arange(F)+2); avg=(cs[h]-cs[l])/12
        det=np.where(a>=avg+thr[c],a,0.0); last=-1e9
        for t in range(F):
            v=det[t]
            if v<=0: continue
            if any(det[k]>v for k in range(max(0,t-2),min(F-1,t+1)+1)): continue
            sec=t/100
            if sec-last<=refr: continue
            last=sec; out.append((sec,keys[c],min(1,v)))
    return sorted(out)
def gridpos(t,beats):
    if t<=beats[0] or t>=beats[-1]: return None
    lo=np.searchsorted(beats,t)-1; q=lo+(t-beats[lo])/(beats[lo+1]-beats[lo]); return abs(q*4-round(q*4))
CUR=[0.11,0.24,0.32,0.11,0.30]; PROP=[0.59,0.59,0.32,0.41,0.41]
res={}
for song in SONGS:
    x=np.load(f'{B}/out/{song}_drums44.npy'); A=s.run(None,{'spec':adtof_spec(x)[None,:,:,None]})[0][0]
    np.save(f'{B}/out/{song}_adtof_act.npy',A)
    beats=np.loadtxt(f'{B}/clips/{song}_clip.beats')[:,0]/48000
    cpp=adtof_peaks(A); cur=peaks_thr(A,CUR); prop=peaks_thr(A,PROP)
    assert len(cpp)==len(cur), (len(cpp),len(cur))
    r={}
    for k,nm in NAMES.items():
        c=[h for h in cur if h[1]==k]; p=[h for h in prop if h[1]==k]
        pt={round(h[0],2) for h in p}; lost=[h for h in c if round(h[0],2) not in pt]
        on=lambda L:[gridpos(h[0],beats) for h in L if gridpos(h[0],beats) is not None]
        def frac(L):
            g=on(L); return round(float(np.mean(np.array(g)<0.25)),2) if g else None
        # duplo disparo: mesma peça com 50–90 ms de intervalo (refratário é 50 ms)
        tt=np.array([h[0] for h in c]); dd=int(np.sum((np.diff(tt)>0.05)&(np.diff(tt)<0.09))) if len(tt)>1 else 0
        r[nm]=dict(atual=len(c),proposto=len(p),perdidos=len(lost),na_grade_atual=frac(c),na_grade_perdidos=frac(lost),pares_50_90ms=dd)
    # bumbo+caixa no mesmo instante (<= 30 ms)
    kk=np.array([h[0] for h in cur if h[1]==36]); ss=np.array([h[0] for h in cur if h[1]==38])
    both=int(sum(np.min(np.abs(ss-t))<=0.03 for t in kk)) if len(kk) and len(ss) else 0
    r['bumbo_e_caixa_juntos']=both
    res[song]=r; print(song,json.dumps(r,ensure_ascii=False),flush=True)
json.dump(res,open(f'{B}/out/drums.json','w'),ensure_ascii=False)
