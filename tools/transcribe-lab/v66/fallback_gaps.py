"""Fallback do Basic Pitch só nos trechos em que o MuScriptor deixou a pista muda (guitarra/baixo)."""
import sys, os, numpy as np, ctypes as C
sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/bench/scripts'); sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab')
os.environ['BP_MODEL']='/home/claude/models/nmp.onnx'
import bp as BP
from ev import *; from mus65 import mus, gtp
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
def gaps(notes,T,G):
    iv=sorted((s,e) for s,e,k in notes); out=[]; cur=0.0
    for s,e in iv:
        if s-cur>=G: out.append((cur,s))
        cur=max(cur,e)
    if T-cur>=G: out.append((cur,T))
    return out
for song in ['kissfull','springfull']:
    st={s:np.load(f'{O}/{song}_{s}.npy').astype(np.float32).ravel() for s in ['guitar','bass','piano','other']}
    vs=np.load(f'{O}/{song}_mid22.npy').astype(np.float32).ravel(); T=len(vs)/22050
    beats=np.loadtxt(f'{V}/{song}.beats')[:,0]/48000; G=Grid(beats); six=float(np.median(np.diff(beats)))/4; mf=int(np.clip(round(.6*six*22050/256),4,11))
    Pm,_=mus(song); po=st['piano'][:len(st['other'])]+st['other'][:len(st['piano'])]
    for part,lo,hi,mono in [('GUITAR',40,88,3),('BASS',28,67,1)]:
        mu=[(s,e,k) for s,e,k in Pm.get(part,[]) if (36<=k<=91 if part=='GUITAR' else 23<=k<=67)]
        if part=='GUITAR':
            kp=gate(st['guitar'],po,[(s,e) for s,e,k in mu],1/1.5); mu=[n for n,k in zip(mu,kp) if k]
        x=st[part.lower()]
        if part=='GUITAR':
            h=np.zeros_like(x); L.tx_hpss(np.ascontiguousarray(x),len(x),h); res,_=BP.run_bp(h)
        else: res,_=BP.run_bp(x)
        bpl=bpn(res,lo,hi,mono,mf)
        if part=='GUITAR':
            o=np.zeros(200000,np.float32); k=L.tx_onsets(np.ascontiguousarray(x),len(x),2.0,o,200000); bpl=split(bpl,o[:k])
            bpl=[n for n,k in zip(bpl,gate(x,vs,bpl,0.1)) if k]; bpl=[n for n,k in zip(bpl,gate(x,po,bpl,1/1.5)) if k]
        g=gtp(song,part.lower())
        base=[(s,k) for s,e,k in mu]
        line=f'{song} {part}: MuScriptor {len(mu)} notas'
        if g: line+=f' F1 {f1(base,g,G)[:2]}'
        print(line, '| BP pista inteira', len(bpl), f1([(s,int(m)) for s,e,m,a in bpl],g,G)[:2] if g else '(sem gabarito: todas falsas)')
        for Gs in [2.0,4.0,8.0]:
            gp=gaps(mu,T,Gs); add=[(s,int(m)) for s,e,m,a in bpl if any(a0+.25<=s<b0-.25 for a0,b0 in gp)]
            mutesec=sum(b-a for a,b in gp)
            if g:
                r=f1(base+add,g,G); ok=f1(add,g,G)
                print(f'   trechos mudos ≥{Gs:.0f}s: {len(gp)} ({mutesec:.0f}s) +{len(add)} notas BP → F1 {r[:2]}  (precisão das acrescentadas ~{ok[0]})')
            else: print(f'   trechos mudos ≥{Gs:.0f}s: {len(gp)} ({mutesec:.0f}s) +{len(add)} notas BP (todas falsas: sem {part} no gabarito)')
