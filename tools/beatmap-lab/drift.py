"""Perfil de deriva: para cada janela de 8 s, deslocamento (ms) que melhor alinha a grade publicada aos ataques."""
import sys
import numpy as np
from scipy import signal
SR=48000; HOP=48; ER=SR/HOP  # 1 ms de resolucao
def onset(path, ch):
    x=np.fromfile(path,dtype=np.int16).astype(np.float32)/32768.0
    x=x.reshape(-1,ch).mean(axis=1)
    acc=None
    for t,f,w in (('band',[3000,8000],1.0),('low',150,0.7),('band',[250,1500],0.7)):
        sos=signal.butter(2,f,t,fs=SR,output='sos'); y=signal.sosfilt(sos,x)
        n=len(y)//HOP; rms=np.sqrt((y[:n*HOP].reshape(n,HOP)**2).mean(axis=1)+1e-12)
        le=np.log1p(25*rms); d=np.maximum(np.diff(le,prepend=le[0]),0)
        d=np.convolve(d,np.ones(5)/5,'same'); d/= d.max()+1e-9
        acc=d*w if acc is None else acc+d*w
    return acc
def main(pcm,ch,beats):
    on=onset(pcm,ch)
    b=np.loadtxt(beats,usecols=0)/HOP  # em ms
    per=np.median(np.diff(b))
    half=int(per*0.45)
    res=[]
    for t0 in np.arange(0,len(on)/ER-8,8.0):
        sel=b[(b>=t0*1000)&(b<(t0+8)*1000)]
        if len(sel)<4: continue
        scores=[]
        for d in range(-half,half+1):
            idx=(sel+d).astype(int); idx=idx[(idx>=0)&(idx<len(on))]
            scores.append(on[idx].sum())
        scores=np.array(scores); best=np.argmax(scores)-half
        conf=scores.max()/(scores.mean()+1e-9)
        res.append((t0,best,conf))
    offs=np.array([r[1] for r in res]); confs=np.array([r[2] for r in res])
    good=confs>1.3
    print(f"periodo {per:.1f} ms | janelas {len(res)} (confiaveis {good.sum()}) | desvio ms: mediana {np.median(offs[good]):+.0f} p90|abs| {np.percentile(np.abs(offs[good]),90):.0f} max|abs| {np.abs(offs[good]).max():.0f}")
    print('  ' + ' '.join(f'{int(t):d}s:{o:+d}' for t,o,c in res if c>1.3))
main(sys.argv[1],int(sys.argv[2]),sys.argv[3])
