"""v7.6 — Tempo 1 pelo ADTOF (port 1:1 do Kotlin DrumAnchor).
Fase do compasso (mod 4) pelos golpes a partir da entrada consistente da bateria: bumbo no 1/3, caixa no 2/4, prato no 1.
A paridade (1/3 × 2/4) é forte; 1 × 3 só pelo prato. Troca a fase do Beat This! só com evidência clara."""
import numpy as np
from down import near
ENTRY_WIN=8; ENTRY_MIN=6; PARITY_MARGIN=0.10; HALF_MARGIN=0.08
def entry(g,k,s):
    ks=np.sort(np.concatenate([k,s])); act=np.array([near(ks,b) for b in g])
    for i in range(len(g)-ENTRY_WIN):
        if act[i:i+ENTRY_WIN].sum()>=ENTRY_MIN:
            for j in range(i,i+ENTRY_WIN):
                if act[j]: return j
    return -1
def scores(g,k,s,c,start):
    K=np.zeros(4);S=np.zeros(4);C=np.zeros(4)
    for i in range(start,len(g)):
        if near(k,g[i]): K[i%4]+=1
        if near(s,g[i]): S[i%4]+=1
        if near(c,g[i]): C[i%4]+=1
    sc=np.array([K[p]+K[(p+2)%4]+S[(p+1)%4]+S[(p+3)%4]-S[p]-S[(p+2)%4]+2*C[p]-C[(p+1)%4]-C[(p+3)%4] for p in range(4)])
    return sc, max(1.0,K.sum()+S.sum()+C.sum())
def anchor(g, neural_phase, k, s, c, meter=4):
    if meter!=4 or len(g)<16: return neural_phase,-1,'beat_this'
    e=entry(g,k,s)
    if e<0: return neural_phase,e,'beat_this'
    sc,tot=scores(g,k,s,c,e); n=neural_phase%4; best=int(np.argmax(sc))
    if best==n: return n,e,'agree'
    if best%2!=n%2:      # paridade errada (Tempo 1 caiu no 2/4)
        if (sc[best]-max(sc[n],sc[(n+2)%4]))/tot>=PARITY_MARGIN: return best,e,'adtof'
        return n,e,'beat_this'
    if (sc[best]-sc[n])/tot>=HALF_MARGIN: return best,e,'adtof'
    return n,e,'beat_this'
def project_back(g):
    """régua até 0:00 antes da 1ª batida (introdução livre): período das 8 primeiras batidas."""
    g=list(g); p=float(np.median(np.diff(g[:9]))); added=0
    while g[0]-p>=0: g.insert(0,g[0]-p); added+=1
    return np.array(g), added
