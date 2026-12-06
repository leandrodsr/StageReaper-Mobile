"""MuScriptor (ONNX do Release models-v5) nos recortes — mesma decodificação do app (argmax + MuTracker portado)."""
import sys, time, json, pickle, numpy as np; sys.path.insert(0,'/home/claude/bench/scripts'); from common import *
sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab/muscriptor'); from ort_muscriptor import OrtMuScriptor
EOS,SHIFT0,PITCH0,VEL0,TIE,PROG0,DRUM0,SIZE=1,3,1004,1132,1134,1135,1265,1393
class Tracker:  # porte linha a linha do MuTracker.kt
    def __init__(s): s.open={}; s.seek=0; s.next=None; s.start=0; s.tick=0; s.prog=None; s.vel=None; s.pro=True; s.skip=False; s.tie=set(); s.started=False; s.notes=[]
    def end(s,k,t):
        if k in s.open: st=s.open.pop(k); s.notes.append((k[0],k[1],st,t))
    def endall(s,t):
        for k in list(s.open): s.end(k,t)
    def boundary(s,seek,nxt):
        if s.started and s.pro: s.endall(s.seek)
        s.seek=seek; s.next=nxt; s.start=round(seek*100); s.tick=s.start; s.prog=None; s.vel=None; s.pro=True; s.skip=False; s.tie=set(); s.started=True
    def feed(s,t):
        if s.pro:
            if t==TIE:
                s.pro=False; s.vel=None
                for k in [k for k in s.open if k not in s.tie]: s.end(k,s.seek)
            elif SHIFT0<=t<PITCH0: s.pro=False; s.skip=True; s.endall(s.seek)
            elif PROG0<=t<DRUM0: s.prog=t-PROG0
            elif PITCH0<=t<VEL0 and s.prog is not None: s.tie.add((s.prog,t-PITCH0))
            return
        if s.skip: return
        if SHIFT0<=t<PITCH0:
            v=t-SHIFT0
            if v>0: s.tick=s.start+v
        elif PROG0<=t<DRUM0: s.prog=t-PROG0
        elif VEL0<=t<TIE: s.vel=t-VEL0
        elif DRUM0<=t<SIZE:
            tt=s.tick/100
            if s.next is None or tt<s.next: s.notes.append((128,t-DRUM0,tt,tt+0.01))
        elif PITCH0<=t<VEL0:
            if s.prog is None or s.vel is None: return
            tt=s.tick/100
            if s.next is not None and tt>=s.next: return
            k=(s.prog,t-PITCH0)
            if k in s.open: s.end(k,tt)
            if s.vel>0: s.open[k]=tt
    def finish(s):
        if s.started and s.pro: s.endall(s.seek); return
        for k,st in list(s.open.items()): s.open.pop(k); s.notes.append((k[0],k[1],st,st+0.01))
    def tie_prompt(s):
        out=[]; last=None
        for k in sorted(s.open):
            if k[0]!=last: out.append(PROG0+k[0]); last=k[0]
            out.append(PITCH0+k[1])
        return out+[TIE]
def run(song, variant, threads=2, src='mix'):
    om=OrtMuScriptor(M,threads=threads,prefix=f'muscriptor_{variant}_')
    om.logmel=lambda x: mumel(x)   # log-mel do C++ do app
    x=np.load(f'{B}/out/{song}_mix16.npy') if src=='mix' else resample(np.load(f'{B}/out/{song}_{src}.npy'),22050,16000)
    seg=80000; n=int(np.ceil(len(x)/seg)); tr=Tracker(); ntok=0; t0=time.time()
    for i in range(n):
        tr.boundary(i*5.0,(i+1)*5.0 if i+1<n else None)
        p=tr.tie_prompt() if i>0 else []
        c=np.zeros(seg,np.float32); c[:len(x[i*seg:(i+1)*seg])]=x[i*seg:(i+1)*seg]
        toks=om.chunk(c,p); ntok+=len(toks)
        for t in toks: tr.feed(t)
    tr.finish(); dt=time.time()-t0
    info=dict(song=song,variant=variant,src=src,tokens=ntok,seconds=round(dt,1),ms_per_token=round(1000*dt/max(1,ntok),1),notes=len(tr.notes))
    pickle.dump((sorted(tr.notes,key=lambda n:n[2]),info),open(f'{B}/out/mus_{song}_{variant}'+('' if src=='mix' else '_'+src)+'.pkl','wb')); print(json.dumps(info),flush=True)
if __name__=='__main__':
    for v in sys.argv[1].split(','):
        for song in (sys.argv[2].split(',') if len(sys.argv)>2 else SONGS): run(song,v,src=(sys.argv[3] if len(sys.argv)>3 else 'mix'))
