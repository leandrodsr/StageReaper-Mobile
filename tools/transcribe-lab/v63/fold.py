import sys, numpy as np; sys.path.insert(0,'/home/claude/bench/scripts'); from common import *; from beats import fiterr
def fold(beats, ref_bpm, tol=0.15):
    bpm=60/np.median(np.diff(beats)); r=bpm/ref_bpm
    for k,op in [(1,None),(0.5,'sub'),(2,'dec'),(1/3,'sub3'),(3,'dec3')]:
        if abs(r/k-1)<=tol: break
    else: return None,r
    if op=='sub': b=np.sort(np.concatenate([beats,(beats[1:]+beats[:-1])/2]))
    elif op=='sub3': b=np.sort(np.concatenate([beats,beats[:-1]+np.diff(beats)/3,beats[:-1]+2*np.diff(beats)/3]))
    elif op in('dec','dec3'):
        st=2 if op=='dec' else 3; return beats[0::st],r  # fase: escolhida pelo Tempo 1 no app
    else: b=beats
    return b,r
for song in SONGS:
    pk=np.load(f'{B}/out/{song}_btbeats.npy'); bm=np.loadtxt(f'{B}/clips/{song}_clip.beats')[:,0]/48000
    on=onsets(np.load(f'{B}/out/{song}_drums.npy'),2.0); ref=60/np.median(np.diff(bm))
    f,r=fold(pk,ref)
    print(song,f'ratio {r:.3f}', 'rejeitada' if f is None else f'dobrada→{60/np.median(np.diff(f)):.1f} BPM err {fiterr(on,f):.3f} × beatmap {fiterr(on,bm):.3f} (sem trava {fiterr(on,pk):.3f})')
