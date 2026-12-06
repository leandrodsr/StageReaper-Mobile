import sys, json, numpy as np; sys.path.insert(0,'/home/claude/bench/scripts'); sys.path.insert(0,'/home/claude/bench/v65')
from common import *; from ev import *
def peaks_thr(act, thr, refr=0.05):
    # réplica exata do adtofPeaks (C++) com limiares por classe configuráveis (sem polifonia, que é neutra)
    keys=[36,38,47,42,49]; out=[]
    F=act.shape[0]
    for c in range(5):
        a=act[:,c].astype(np.float64); cs=np.concatenate([[0],np.cumsum(a)])
        l=np.maximum(0,np.arange(F)-10); h=np.minimum(F,np.arange(F)+2); avg=(cs[h]-cs[l])/12
        det=np.where(a>=avg+thr[c],a,0.0); last=-1e9
        for t in range(F):
            v=det[t]
            if v<=0: continue
            if any(det[k]>v for k in range(max(0,t-2),min(F-1,t+1)+1)): continue
            sec=t/100
            if sec-last<=refr: continue
            last=sec; out.append((sec,keys[c],min(1,v)))
    return sorted(out)
s=sess('adtof_frame_rnn'); res={}
for song in ['kissfull','springfull']:
    x=np.load(f'{B}/out/{song}_drums44.npy'); A=s.run(None,{'spec':adtof_spec(x)[None,:,:,None]})[0][0]; np.save(f'{V}/{song}_adtof.npy',A)
    base=peaks_thr(A,[0.11,0.24,0.32,0.11,0.30])
    off,sc=find_offset(song,[(t,k) for t,k,v in base]); gtd=gt_drums(song,off)
    beats=np.loadtxt(f'{V}/{song}.beats')[:,0]/48000; G=Grid(beats)
    r={'offset_s':round(off,3),'casados':int(sc)}
    for thr in [0.11,0.10,0.085,0.07]:
        h=peaks_thr(A,[0.11,0.24,0.32,thr,0.30])
        row={}
        for c,nm in [(36,'bumbo'),(38,'caixa'),(42,'chimbal'),(49,'pratos'),(47,'tons')]:
            row[nm]=f1([(t,0) for t,k,v in h if k==c],[(t,0) for t,k in gtd if k==c],G)[0]
        row['total']=f1([(t,k) for t,k,v in h],gtd,G)[0]; row['n_chimbal']=sum(1 for x in h if x[1]==42)
        r[f'chimbal_{thr}']=row
    r['gt_chimbal']=sum(1 for t,k in gtd if k==42)
    res[song]=r; print(song,json.dumps(r),flush=True)
json.dump(res,open(f'{V}/drums65.json','w'))
