import sys, json, numpy as np, os
sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/bench/scripts')
import delivered as D
from mus65 import mus, gt_notes, OFF
from voice64 import pesto, f0notes
import ctypes as C
L=C.CDLL('/home/claude/bench/libtx65.so'); P=np.ctypeslib.ndpointer; f32=P(np.float32,flags='C')
L.tx_leakgate.argtypes=[f32,f32,C.c_int,C.c_int,f32,C.c_int,C.c_float,P(np.uint8,flags='C')]
OUT='/home/claude/stagereaper-mobile/app/src/test/resources/transcription'; os.makedirs(OUT,exist_ok=True)
def w(name,rows):
    with open(f'{OUT}/{name}','w') as f:
        for r in rows: f.write(','.join(f'{x:.3f}' if isinstance(x,float) else str(int(x)) for x in r)+'\n')
for song,short in [('kissfull','kiss'),('springfull','spring')]:
    b=np.loadtxt(f'{D.V}/{song}.beats').astype(int)
    db=int(b[(b[:,1]==1)&(b[:,2]==1)][0,0])
    js=dict(schema='stagereaper.beatmap',version=5,sampleRate=48000,timeUnit='samples48k',source='auto',
            primaryBpm=round(60*48000/float(np.median(np.diff(b[:,0]))),3),primaryTimeSigNumerator=4,primaryTimeSigDenominator=4,
            rhythmicConfidenceHigh=True,isUserVerified=False,firstBeatSample=db,downbeatSample=db,gridAnchorSample=int(b[0,0]),
            beatFrames=[int(x) for x in b[:,0]],barNumbers=[int(x) for x in b[:,1]])
    open(f'{OUT}/{short}.beatmap.json','w').write(json.dumps(js,separators=(',',':')))
    P_,_=mus(song); A=np.load(f'{D.V}/{song}_adtof.npy')
    w(f'{short}_drums.csv',[(float(t),k) for t,k in D.peaks(A)])
    g=[(float(s),float(e),k) for s,e,k in P_.get('BASS',[]) if 23<=k<=67]; w(f'{short}_bass.csv',sorted(g))
    gt=gt_notes(song)
    w(f'{short}_gt_bass.csv',sorted((float(s+OFF[song]),float(e+OFF[song]),k) for s,e,k in gt['bass']))
    if song=='kissfull':
        gu=[(float(s),float(e),k) for s,e,k in P_.get('GUITAR',[]) if 36<=k<=91]
        st=np.load('/home/claude/bench/out/kissfull_guitar.npy').astype(np.float32).ravel()
        po=(np.load('/home/claude/bench/out/kissfull_piano.npy')+np.load('/home/claude/bench/out/kissfull_other.npy')).astype(np.float32).ravel()
        n=min(len(st),len(po)); se=np.array([[a,b_] for a,b_,k in gu],np.float32).ravel(); keep=np.ones(len(gu),np.uint8)
        L.tx_leakgate(np.ascontiguousarray(st[:n]),np.ascontiguousarray(po[:n]),n,22050,se,len(gu),1/1.5,keep)
        print('kiss guitar gate kept',keep.sum(),'of',len(gu))
        w('kiss_guitar.csv',sorted(x for x,k in zip(gu,keep) if k))
        w('kiss_gt_guitar.csv',sorted((float(s+OFF[song]),float(e+OFF[song]),k) for s,e,k in gt['guitar']))
    else:
        hz,cf=pesto(np.load('/home/claude/bench/out/springfull_other.npy').astype(np.float32).ravel())
        w('spring_vocals.csv',sorted((float(s),float(e),int(k)) for s,e,k in f0notes(hz,cf)))
        w('spring_gt_vocals.csv',sorted((float(s+OFF[song]),float(e+OFF[song]),k) for s,e,k in gt['vocals']))
