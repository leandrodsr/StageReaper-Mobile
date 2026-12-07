"""MuScriptor medium exatamente como o app: VS → mid 22,05 kHz → 16 kHz (Resampler C++), mel C++, decodificador com cache folgado (Kotlin)."""
import sys,time,json,pickle,numpy as np
sys.path.insert(0,'/home/claude/bench/scripts'); sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab/muscriptor')
from mus import Tracker, M, B
from common import mumel, resample
from ort_muscriptor import OrtMuScriptor
from kotlin_emul import chunk_kotlin
song=sys.argv[1]
om=OrtMuScriptor(M,threads=4,prefix='muscriptor_medium_'); om.logmel=lambda x: mumel(x)
x=resample(np.load(f'{B}/out/{song}_mid22.npy').astype(np.float32).ravel(),22050,16000)
seg=80000; n=int(np.ceil(len(x)/seg)); tr=Tracker(); ntok=0; t0=time.time()
for i in range(n):
    tr.boundary(i*5.0,(i+1)*5.0 if i+1<n else None); p=tr.tie_prompt() if i>0 else []
    c=np.zeros(seg,np.float32); c[:len(x[i*seg:(i+1)*seg])]=x[i*seg:(i+1)*seg]
    v=x[i*seg:(i+1)*seg]
    if 10*np.log10(np.mean(v**2)+1e-20) < -45: continue
    toks=chunk_kotlin(om,c,p); ntok+=len(toks)
    for t in toks: tr.feed(t)
tr.finish()
info=dict(song=song,app=True,tokens=ntok,seconds=round(time.time()-t0,1),notes=len(tr.notes))
pickle.dump((sorted(tr.notes,key=lambda n:n[2]),info),open(f'{B}/out/mus_{song}_medium_app.pkl','wb')); print(json.dumps(info),flush=True)
