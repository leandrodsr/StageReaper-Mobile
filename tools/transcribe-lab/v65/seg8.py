import sys,resource,time,numpy as np; sys.path.insert(0,'/home/claude/bench/v65/tk'); sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab/official')
from transkun import Transkun; import smf
def f1(est,gt,tol=0.05):
    used=set(); tp=0
    for s,e,p in gt:
        best=None
        for j,(a,b,q) in enumerate(est):
            if j in used or q!=p or abs(a-s)>tol: continue
            if best is None or abs(a-s)<abs(est[best][0]-s): best=j
        if best is not None: used.add(best); tp+=1
    P=tp/max(1,len(est)); R=tp/max(1,len(gt)); return round(2*P*R/max(1e-9,P+R),3)
m=smf.read('/home/claude/bench/v65/spring_gt.mid'); d=m['div']; bpm=m['tempos'][0][1]
gt=sorted({(s/d*60/bpm,min(e/d*60/bpm,60),k) for kk in (1,3,5) for s,e,k,v,ch in m['tracks'][kk]['notes'] if s/d*60/bpm<59})
a=np.fromfile('piano_syn.f32',np.float32); a=a/np.abs(a).max()*0.8
seg,hop=int(sys.argv[1]),int(sys.argv[2])
tk=Transkun(2); t=time.time(); n=tk.transcribe(a,seg,hop)
print(f'{seg} s/{hop} s: F1',f1(n,gt),'tempo %.1f s'%(time.time()-t),'pico RSS %.0f MB'%(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss/1024),flush=True)
