import numpy as np
A='/home/claude/bench/audit75'
TOL=0.04
def near(h,t):
    j=np.searchsorted(h,t); return (j<len(h) and abs(h[j]-t)<=TOL) or (j>0 and abs(h[j-1]-t)<=TOL)
def bt_phase(g, dl):
    dv=np.array([1/(1+np.exp(-dl[min(len(dl)-1,int(round(b*50)))])) for b in g]); m=dv.mean()
    sc=[dv[p::4].mean()-m for p in range(4)]; return int(np.argmax(sc)), sc
def kit(P):
    c=P[:,1]; return (np.sort(P[np.isin(c,[35,36]),0]), np.sort(P[np.isin(c,[37,38,40]),0]), np.sort(P[np.isin(c,[49,57,52,55]),0]))
def counts(g,P):
    k,s,c=kit(P); out=np.zeros((3,4))
    for i,b in enumerate(g):
        for r,h in enumerate((k,s,c)):
            if near(h,b): out[r,i%4]+=1
    return out
