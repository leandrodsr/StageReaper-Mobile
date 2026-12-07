"""Basic Pitch como na v6.1 (guitarra: HPSS + modo 3 + corte nos ataques + portões; baixo: 28–67 monofônico) → cache."""
import sys, os, pickle, numpy as np, ctypes as C
sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/bench/scripts'); sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab')
os.environ['BP_MODEL']='/home/claude/models/nmp.onnx'
import bp as BP
L=C.CDLL('/home/claude/bench/libtx65.so'); P=np.ctypeslib.ndpointer; f32=P(np.float32,flags='C')
L.tx_bp_notes_mode.argtypes=[f32,f32,C.c_int,C.c_float,C.c_float,C.c_int,C.c_int,C.c_int,C.c_int,f32,C.c_int]
L.tx_hpss.argtypes=[f32,C.c_int,f32]; L.tx_onsets.argtypes=[f32,C.c_int,C.c_float,f32,C.c_int]
L.tx_leakgate.argtypes=[f32,f32,C.c_int,C.c_int,f32,C.c_int,C.c_float,P(np.uint8,flags='C')]
O='/home/claude/bench/out'
def bpn(res,lo,hi,mono,mf):
    n=res['note'].shape[0]; out=np.zeros(400000,np.float32)
    k=L.tx_bp_notes_mode(np.ascontiguousarray(res['note'],np.float32),np.ascontiguousarray(res['onset'],np.float32),n,.5,.3,mf,lo,hi,mono,out,100000)
    return [tuple(r) for r in out[:4*k].reshape(-1,4)]
def gate(stem,ref,notes,ratio):
    n=min(len(stem),len(ref)); se=np.array([[a,b] for a,b,*_ in notes],np.float32).ravel(); keep=np.ones(len(notes),np.uint8)
    if len(notes): L.tx_leakgate(np.ascontiguousarray(stem[:n]),np.ascontiguousarray(ref[:n]),n,22050,se,len(notes),ratio,keep)
    return keep.astype(bool)
def split(notes,on):
    out=[]
    for s,e,m,a in notes:
        st=s; i=np.searchsorted(on,s+.06)
        while i<len(on) and on[i]<e-.06: out.append((st,on[i],m,a)); st=on[i]; i+=1
        out.append((st,e,m,a))
    return out
for song in ['kissfull','springfull']:
    st={s:np.load(f'{O}/{song}_{s}.npy').astype(np.float32).ravel() for s in ['guitar','bass','piano','other']}
    vs=np.load(f'{O}/{song}_mid22.npy').astype(np.float32).ravel()
    beats=np.loadtxt(f'/home/claude/bench/v65/{song}.beats')[:,0]/48000; six=float(np.median(np.diff(beats)))/4; mf=int(np.clip(round(.6*six*22050/256),4,11))
    po=st['piano'][:len(st['other'])]+st['other'][:len(st['piano'])]; out={}
    x=st['guitar']; h=np.zeros_like(x); L.tx_hpss(np.ascontiguousarray(x),len(x),h); res,_=BP.run_bp(h)
    g=bpn(res,40,88,3,mf); o=np.zeros(200000,np.float32); k=L.tx_onsets(np.ascontiguousarray(x),len(x),2.0,o,200000); g=split(g,o[:k])
    g=[n for n,kk in zip(g,gate(x,vs,g,0.1)) if kk]; g=[n for n,kk in zip(g,gate(x,po,g,1/1.5)) if kk]
    out['GUITAR']=[(float(s),float(e),int(m)) for s,e,m,a in g]
    res,_=BP.run_bp(st['bass']); out['BASS']=[(float(s),float(e),int(m)) for s,e,m,a in bpn(res,28,67,1,mf)]
    pickle.dump(out,open(f'{O}/bp61_{song}.pkl','wb')); print(song,{k:len(v) for k,v in out.items()},flush=True)
