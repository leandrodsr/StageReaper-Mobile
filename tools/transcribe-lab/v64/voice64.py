"""v6.4 — Voz e solos: PESTO (+ variantes) e avaliação contra gabarito."""
import sys, json, pickle, numpy as np, ctypes as C; sys.path.insert(0,'/home/claude/bench/scripts'); from common import *
lib.tx_f0notes.argtypes=[f32,f32,C.c_int,C.c_float,C.c_int,C.c_int,C.c_float,C.c_float,C.c_int,C.c_float,C.c_int,f32,C.c_int]
_pesto=None
def pesto(x22):
    global _pesto
    if _pesto is None: _pesto=sess('pesto')
    x=resample(x22,22050,16000); nm=_pesto.get_inputs()[0].name
    r=_pesto.run(None,{nm:x[None].astype(np.float32)}); hz=np.asarray(r[0]).ravel(); cf=np.asarray(r[1]).ravel()
    return hz.astype(np.float32),cf.astype(np.float32)
def f0notes(hz,cf,thr=0.4,lo=40,hi=84,mind=0.12,gap=0.08,med=15,change=6.0):
    out=np.zeros(4*5000,np.float32); k=lib.tx_f0notes(np.ascontiguousarray(hz),np.ascontiguousarray(cf),len(hz),thr,lo,hi,mind,gap,med,change,0,out,5000)
    return [tuple(map(float,out[i*4:i*4+3])) for i in range(k)]
def gate(hz,cf,x22,db=-42.0):
    """zera a confiança onde a energia do stem (janela 30 ms) está abaixo de db dBFS."""
    cf=cf.copy(); n=len(cf)
    for i in range(n):
        a=int(i*0.01*22050); s=x22[max(0,a-330):a+330]
        if len(s)==0 or 10*np.log10((s**2).mean()+1e-12)<db: cf[i]=0
    return cf
def quantize(notes,beats,div=4,min_div=1):
    """início e fim na semicolcheia (div=4) mais próxima da grade do .beatmap; nota nunca some (mínimo 1 subdivisão)."""
    g=[]
    for a,b in zip(beats[:-1],beats[1:]):
        for k in range(div): g.append(a+(b-a)*k/div)
    g.append(beats[-1]); g=np.array(g); out=[]
    for s,e,p in notes:
        i=int(np.argmin(np.abs(g-s))); j=int(np.argmin(np.abs(g-e))); j=max(j,i+min_div)
        out.append((float(g[i]),float(g[min(j,len(g)-1)]),p))
    return out
def evaluate(est,gt,tol=0.05,offset=False):
    """F1 nota: início ±50 ms, mesma altura (semitom); offset=True exige fim a ±max(50 ms, 20% da nota)."""
    used=set(); tp=0
    for g in gt:
        best=None
        for j,(s,e,p) in enumerate(est):
            if j in used or int(round(p))!=g['pitch'] or abs(s-g['onset'])>tol: continue
            if offset and abs(e-g['offset'])>max(tol,0.2*(g['offset']-g['onset'])): continue
            if best is None or abs(s-g['onset'])<abs(est[best][0]-g['onset']): best=j
        if best is not None: used.add(best); tp+=1
    P=tp/max(1,len(est)); R=tp/max(1,len(gt)); return round(2*P*R/max(1e-9,P+R),3)
def frag(est,gt):
    """notas estimadas por nota longa do gabarito (≥ 1 s): 1,0 = sem picotar."""
    c=[sum(1 for s,e,p in est if s<g['offset']-0.03 and e>g['onset']+0.03) for g in gt if g['offset']-g['onset']>=1.0]
    return round(float(np.mean(c)),2) if c else None
def mus_part(song,variant,part_progs,src=''):
    notes,_=pickle.load(open(f'{B}/out/mus_{song}_{variant}{src}.pkl','rb'))
    return [(n[2],n[3],n[1]) for n in notes if n[0] in part_progs]
GUITAR=set(range(24,32)); VOICE={52,53,54}
