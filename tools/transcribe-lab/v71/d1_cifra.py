"""v7.1 (D1) — Cifra: "Notas transcritas" × "Basic Pitch", mesma cadeia C++ do app (chordsPerBeat + estabilização).
Referência = a mesma cadeia sobre as notas do gabarito .gp3 (guitarra + baixo). Uso:
  STEMS=<pasta com guitar/piano/bass/drums/vocals/other.f32 (22,05 kHz) do HTDemucs HD> BP_MODEL=basic_pitch_nmp.onnx python3 -I d1_cifra.py
"""
import numpy as np, json, sys, os, time
os.environ.setdefault('TXLIB', os.path.join(os.path.dirname(__file__), '..', 'build', 'libtx.so'))
os.environ.setdefault('BP_MODEL', 'basic_pitch_nmp.onnx')
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..'))
import txlib, bp
STEMS=os.environ.get('STEMS','stems')
R=os.path.join(os.path.dirname(__file__), '..', '..', '..', 'app', 'src', 'test', 'resources', 'transcription') + '/'
def csv(n):
    out=[]
    for l in open(R+n):
        p=l.strip().split(',')
        if len(p)==3: out.append((float(p[0]),float(p[1]),int(p[2])))
    return out
bm=json.load(open(R+'kiss.beatmap.json')); beats=np.array(bm['beatFrames'],float)/48000.0
HOP=256/22050; WO=HOP*(172-43844/256)+0.0018
def ft(f): return f*HOP-WO*np.floor(f/172)
def roll(notes):
    end=max(e for s,e,k in notes); n=int(end/HOP)+400
    t=ft(np.arange(n)); n=int(np.searchsorted(t,end,side='right')); t=t[:n]
    r=np.zeros((n,88),np.float32)
    for s,e,k in notes:
        if 21<=k<109:
            a=np.searchsorted(t,s); b=np.searchsorted(t,e); r[a:b,k-21]=1
    return r
ROOTS=["C","C#","D","D#","E","F","F#","G","G#","A","A#","B"]
def bass_pc(beats,bass):
    out=[]
    for i in range(len(beats)):
        a=beats[i]; b=beats[i+1] if i+1<len(beats) else a+(a-beats[i-1])
        w=np.zeros(12)
        for s,e,p in bass:
            ov=min(e,b)-max(s,a)
            if ov>0: w[p%12]+=ov
        k=int(np.argmax(w)); out.append(k if w[k]>=0.25*(b-a) else -1)
    return out
def stabilize(roots,quals,bpc,step,phase=0):
    n=len(roots); out=[None]*n; prev=(-1,0); i=0
    # groups start at `phase`
    starts=[0]+list(range(phase,n,step)) if phase>0 else list(range(0,n,step))
    starts=sorted(set(starts))
    for gi,i in enumerate(starts):
        end=starts[gi+1] if gi+1<len(starts) else n
        votes={}
        for k in range(i,end):
            if roots[k]>=0: votes[(roots[k],quals[k])]=votes.get((roots[k],quals[k]),0)+1
        chord=max(votes.items(),key=lambda x:x[1])[0] if votes else None
        bl=[bpc[k] for k in range(i,end) if bpc[k]>=0]
        bass=max(set(bl),key=bl.count) if bl else -1
        if chord is None and bass>=0 and bass==prev[0]: chord=prev
        name=None
        if chord:
            r,q=chord; name=(r,q)
            prev=chord
        for k in range(i,end): out[k]=name
    return out
def decode(note,bass,phase):
    r,q=txlib.chords(note,beats)
    return stabilize(list(r),list(q),bass_pc(beats,bass),2,phase)
gtg=csv('kiss_gt_guitar.csv'); gtb=csv('kiss_gt_bass.csv')
mg=csv('kiss_guitar.csv'); mb=csv('kiss_bass.csv')
# Basic Pitch on HTDemucs HD stems (same as app: guitar, piano, bass; silent stems < 0.12 of loudest dropped)
st={k:np.fromfile(os.path.join(STEMS, k + '.f32'),np.float32) for k in ['guitar','piano','bass','drums','vocals','other']}
rms={k:float(np.sqrt(np.mean(v.astype(np.float64)**2))) for k,v in st.items()}
loud=max(rms[k] for k in ['guitar','bass','drums','vocals'])
chordstems=[k for k in ['guitar','piano','bass'] if rms[k]>=0.12*loud]
print('rms',{k:round(v,4) for k,v in rms.items()},'chord stems',chordstems)
# alignment check: mp3 vs VS time of fixtures (drum onsets vs fixture drums)
d=txlib.drums(st['drums'],1); fx=np.array([float(l.split(',')[0]) for l in open(R+'kiss_drums.csv')])
best=None
for off in np.arange(-0.2,0.2,0.002):
    t=d[:,0]+off; idx=np.searchsorted(fx,t).clip(1,len(fx)-1); dd=np.minimum(abs(fx[idx]-t),abs(fx[idx-1]-t)); sc=(dd<0.025).mean()
    if best is None or sc>best[1]: best=(off,sc)
print('offset mp3->VS %.3f s, match %.2f'%best)
OFF=best[0]
t0=time.time(); outs=[]
for k in chordstems:
    res,_=bp.run_bp(st[k]); outs.append(res['note'])
n=min(o.shape[0] for o in outs); fused=np.max(np.stack([o[:n] for o in outs]),0)
print('BP %d stems em %.1f s'%(len(outs),time.time()-t0))
beats_bp=beats-OFF  # chordShift: stem time -> VS time
def decode_bp(phase):
    r,q=txlib.chords(fused,beats_bp)
    return stabilize(list(r),list(q),bass_pc(beats,mb),2,phase)
def score(est,ref):
    m=[i for i in range(len(ref)) if ref[i] is not None]
    root=np.mean([est[i] is not None and est[i][0]==ref[i][0] for i in m])
    full=np.mean([est[i]==ref[i] for i in m])
    # quality-agnostic power vs major: treat (r,0)~(r,1)
    def norm(c): return None if c is None else (c[0], 2 if c[1]==2 else 1)
    maj=np.mean([norm(est[i])==norm(ref[i]) for i in m])
    nc=np.mean([est[i] is None for i in m])
    return root,full,maj,nc,len(m)
for phase in (0,1):
    ref=decode(roll(gtg+gtb),gtb,phase)
    rows={'Notas transcritas (guitarra+baixo MuScriptor)':decode(roll(mg+mb),mb,phase),
          'Notas transcritas (só guitarra)':decode(roll(mg),mb,phase),
          'Basic Pitch (stems HTDemucs HD)':decode_bp(phase)}
    print('--- fase do meio-compasso',phase,'| referência = mesma cadeia sobre o gabarito .gp3')
    for k,v in rows.items():
        r=score(v,ref); print('%-48s raiz %.3f  acorde %.3f  acorde(5≈maior) %.3f  sem acorde %.3f  (n=%d)'%((k,)+r))
