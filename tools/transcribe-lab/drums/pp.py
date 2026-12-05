import numpy as np
LAB=[36,38,47,42,49]; THR=[0.22,0.24,0.32,0.22,0.30]
def peaks(A, thr=THR, refr=0.02, poly=0, sens=1.0, fps=100):
    T=len(A); hits=[]
    for c in range(5):
        a=A[:,c].astype(np.float64); th=thr[c]/sens
        cs=np.concatenate([[0],np.cumsum(a)])
        lo=np.clip(np.arange(T)-10,0,T); hi=np.clip(np.arange(T)+2,0,T)
        avg=(cs[hi]-cs[lo])/12.0
        det=np.where(a>=avg+th,a,0.0)
        p=np.pad(det,(2,1)); mm=np.max(np.stack([p[k:k+T] for k in range(4)]),0)
        idx=np.nonzero((det>0)&(det==mm))[0]; last=-1e9
        for i in idx:
            t=i/fps
            if t-last>refr: hits.append((t,LAB[c],float(a[i]))); last=t
    hits.sort()
    if poly>0:
        out=[]; i=0
        while i<len(hits):
            j=i
            while j<len(hits) and hits[j][0]-hits[i][0]<=0.03: j+=1
            grp=sorted(hits[i:j],key=lambda h:-h[2])[:poly]; out+=sorted(grp); i=j
        hits=out
    return hits
