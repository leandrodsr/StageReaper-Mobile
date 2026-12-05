import numpy as np
GR={'s':np.arange(5)/4,'t':np.arange(4)/3,'x':np.arange(7)/6}
def cost(f,g): return sum(np.min((g-x)**2) for x in f)
def decide(qq, ratio=0.5, tol=0.06):
    out={}; qq=np.asarray(qq); b=np.floor(qq+0.06).astype(int)
    for beat in np.unique(b):
        f=qq[b==beat]-beat
        cs=cost(f,GR['s']); ct=cost(f,GR['t']); cx=cost(f,GR['x'])
        odd=sum(1 for x in f if min(abs(x-k/6) for k in (1,2,4,5))<tol and min(abs(x-k/4) for k in range(5))>tol)
        if odd==0: continue
        if ct<ratio*cs and ct<=1.5*cx: out[int(beat)]='t'
        elif cx<ratio*cs: out[int(beat)]='x'
    return out
def quant(qq, modes):
    r=[]
    for x in qq:
        beat=int(np.floor(x+0.06)); g=GR[modes.get(beat,'s')]; r.append(beat+g[np.argmin(abs(g-(x-beat)))])
    return np.array(r)
