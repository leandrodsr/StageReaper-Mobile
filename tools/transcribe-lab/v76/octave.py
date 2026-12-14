"""v7.6 — resolvedor de oitava pelo ADTOF (port 1:1 do Kotlin DrumOctave)."""
import numpy as np
TOL=0.040; FAST_MIN=160.; FAST_MAX=195.; SNARE_EVERY=0.60; KICKS_PER_FAST=1.5; MIN_ACTIVE=32
def near(h, t):
    j=np.searchsorted(h,t); 
    return (j<len(h) and abs(h[j]-t)<=TOL) or (j>0 and abs(h[j-1]-t)<=TOL)
def stats(slow, kicks, snares):
    """slow: grade da oitava lenta. a = ocupação da caixa na fase mais forte (batidas ou meios), só em batidas com bateria."""
    s=np.asarray(slow); k=np.sort(kicks); n=np.sort(snares); allh=np.sort(np.concatenate([k,n]))
    mids=(s[:-1]+s[1:])/2; on=[];off=[];act=0
    for i in range(len(s)-1):
        if not (near(allh,s[i]) or near(allh,mids[i])): continue
        act+=1; on.append(near(n,s[i])); off.append(near(n,mids[i]))
    if act<MIN_ACTIVE: return None
    a=max(np.mean(on),np.mean(off)); b=min(np.mean(on),np.mean(off))
    span=s[-1]-s[0]; fastBeats=2*(len(s)-1)
    kpf=len(k[(k>=s[0])&(k<=s[-1])])/max(1,fastBeats)
    return a,b,kpf,act
def resolve(slow_bpm, slow, kicks, snares):
    f=2*slow_bpm
    if not (FAST_MIN<=f<=FAST_MAX): return 1, None
    st=stats(slow,kicks,snares)
    if st is None: return 1, st
    a,b,kpf,act=st
    return (2 if (a>=SNARE_EVERY and b<0.5*a) or kpf>=KICKS_PER_FAST else 1), st
