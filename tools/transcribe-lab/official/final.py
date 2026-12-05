import numpy as np, sys, pickle, json; sys.path.insert(0,'.'); sys.path.insert(0,'/home/claude/bench'); from evalmono import *; import f0notes, bp as BP, pp
from appbench import lib
import ctypes as C
P=np.ctypeslib.ndpointer; f32=P(np.float32,flags='C'); lib.tx_hpss.argtypes=[f32,C.c_int,f32]
OUT={}
for name in ('kiss','spring'):
    song,off,dh_new=setup(name)
    A=np.load(f'act_{name}_drums.npy')
    dh_old=np.array(pp.peaks(A,thr=[0.22,0.24,0.32,0.22,0.30],refr=0.05,poly=4))
    qmax=song.q.max()
    gd=[(q,k) for q,k in ref_events(song,'drums',off) if 0<=q<=qmax]; lo=min(q for q,_ in gd)-1; hi=max(q for q,_ in gd)+1
    def ev(notes,dh): return [(q,int(k)) for q,k in zip(quantize(song,notes[:,0],dh[:,0]),notes[:,2]) if lo<=q<=hi]
    rms={s:float(np.sqrt(np.mean(song.stem22[s]**2))) for s in ('drums','bass','vocals','guitar','piano','other')}
    loud=max(rms[s] for s in ('drums','bass','vocals','guitar','piano'))
    gated=lambda s: rms[s]<0.12*loud
    mf=int(np.clip(round(0.6*song.sixteenth*BP_FPS),4,11)); R={}
    evd=lambda h: [(q,int(k)) for q,k in zip(quantize(song,h[:,0],h[:,0]),h[:,1]) if lo<=q<=hi]
    R["Bateria"]=(scores(evd(dh_old),gd,True),scores(evd(dh_new),gd,True))
    b=app_part(song,'bass'); R['Baixo']=(scores(ev(b,dh_old),ref_events_c:= [(q,k) for q,k in ref_events(song,'bass',off) if 0<=q<=qmax]),scores(ev(b,dh_new),ref_events_c))
    for part,stem,lo_,hi_ in (('Guitarra','guitar',40,88),('Teclado','piano',21,108)):
        g=[(q,k) for q,k in ref_events(song,'guitar' if part=='Guitarra' else 'keys',off) if 0<=q<=qmax]
        if gated(stem): old=new=np.zeros((0,4),np.float32)
        else:
            x=song.stem22[stem]; old=app_part(song,'guitar' if part=='Guitarra' else 'keys')
            h=np.zeros(len(x),np.float32); lib.tx_hpss(x,len(x),h); rh,_=BP.run_bp(h)
            new=split_at_onsets(bp_notes(rh,lo_,hi_,3,mf),onsets(x))
            if part=='Guitarra':
                import txlib; vs22=np.ascontiguousarray(txlib.resample(np.load(f'mix44_{name}.npy'),44100,22050)); nn=min(len(vs22),len(x))
                lib.tx_leakgate.argtypes=[f32,f32,C.c_int,C.c_int,f32,C.c_int,C.c_float,P(np.uint8,flags='C')]
                se=np.ascontiguousarray(new[:,:2].ravel()); keep=np.zeros(len(new),np.uint8)
                lib.tx_leakgate(np.ascontiguousarray(x[:nn]),vs22[:nn],nn,22050,se,len(new),0.1,keep); new=new[keep.astype(bool)]
        R[part]=tuple((scores(ev(n,d),g) if g else {'nota':None,'n_est':len(ev(n,d))}) for n,d in ((old,dh_old),(new,dh_new)))
    gv=[(q,k) for q,k in ref_events(song,'vocals',off) if 0<=q<=qmax]
    old=np.zeros((0,4),np.float32) if gated('vocals') else app_part(song,'vocals')
    src='vocals' if not gated('vocals') else ('other' if not gated('other') else None)
    if src:
        m,c=pickle.load(open(f'f0_pesto22_{name}_{src}.pkl','rb')); new=f0notes.notes(m,c,0.4,40,84,kind='vocals',min_dur=0.12,merge_gap=0.08,med=15,change=6)
    else: new=np.zeros((0,4),np.float32)
    R['Voz / melodia']=(scores(ev(old,dh_old),gv),scores(ev(new,dh_new),gv))
    OUT[name]=R
    for k,(a,b) in R.items():
        f=lambda d: 'sem gabarito, %d notas'%d['n_est'] if d.get('nota') is None else 'nota %.3f ritmo %.3f%s'%(d['nota'],d['ritmo'],(' classe %.3f'%d['classe']) if 'classe' in d else '')
        print(name,k,'| antes',f(a),'| depois',f(b))
        if k=='Bateria': print('   peças antes',{c:round(a[c],3) for c in DRUMCLS},'depois',{c:round(b[c],3) for c in DRUMCLS})
json.dump(OUT,open('final.json','w'),default=float)
