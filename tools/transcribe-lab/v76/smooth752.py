"""v7.5.2 — suavização anti-jitter do 12/8 (port 1:1 do Kotlin StageCompoundSmooth)."""
import numpy as np
CAPTURE=0.030; WIN=4; TAPER=4; MAXCORR=0.030
PHASE=2; MINHITS=6

def beat_offsets(b, hits, i):
    if i+1>=len(b): return []
    t0,t1=b[i],b[i+1]; sub=(t1-t0)/3; o=[]
    lo=np.searchsorted(hits,t0-CAPTURE); hi=np.searchsorted(hits,t1-CAPTURE)
    for h in hits[lo:hi]:
        q=round((h-t0)/sub); d=h-(t0+q*sub)
        if 0<=q<=2 and abs(d)<=CAPTURE: o.append(d)
    return o

def smooth(beats, ranges, hits, phase=None, win=None):
    phase=PHASE if phase is None else phase; win=WIN if win is None else win
    b=np.array(beats,float); hits=np.sort(np.asarray(hits,float))
    # referência de fase: relação clique×golpes fora dos trechos compostos (o trecho fica ancorado no resto da faixa)
    inside=np.zeros(len(b),bool)
    for (s,e) in ranges: inside[max(s,0):min(e,len(b)-1)+1]=True
    ref=[x for i in range(len(b)-1) if not inside[i] for x in beat_offsets(b,hits,i)]
    bias=float(np.median(ref)) if len(ref)>=MINHITS else 0.0
    for (s,e) in ranges:
        s=max(s,0); e=min(e,len(b)-2)
        if e-s<win: continue
        orig=b.copy()
        offs=[beat_offsets(orig,hits,i) for i in range(len(b))]
        # 1) fase: mediana dos golpes (colcheias de tercina) em ±phase batidas
        ph=np.zeros(len(b))
        for i in range(s,e+1):
            d=[x for j in range(max(s,i-phase),min(e,i+phase)+1) for x in offs[j]]
            ph[i]=float(np.clip(np.median(d)-bias,-MAXCORR,MAXCORR)) if len(d)>=MINHITS else 0.0
        # 2) janela curta de `win` batidas: reta local sobre (batida + fase), média das janelas que contêm a batida
        tgt=orig+ph; new=orig.copy()
        for i in range(s,e+1):
            acc=0.;n=0
            for lo in range(i-win+1,i+1):
                a=max(s,lo); z=min(e,lo+win-1)
                if z-a<win-1: continue
                k=np.arange(a,z+1); kb=k.mean(); tb=tgt[a:z+1].mean()
                beta=((k-kb)*(tgt[a:z+1]-tb)).sum()/((k-kb)**2).sum()
                acc+=tb+beta*(i-kb); n+=1
            if n: new[i]=acc/n
        # 3) fase ancorada na entrada/saída: rampa de TAPER batidas
        for i in range(s,e+1):
            w=min(1.0,(i-s+1)/TAPER,(e-i+1)/TAPER)
            b[i]=orig[i]+(new[i]-orig[i])*w
    return b
