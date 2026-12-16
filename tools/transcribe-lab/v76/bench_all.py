"""v7.6 — bancada das 4 faixas no caminho do Palco: motor nativo → oitava pelo ADTOF → Beat This! (trava de oitava)
→ escolha → Tempo 1 pelo ADTOF → 12/8 + anti-jitter. Mede BPM, Tempo 1, desvio clique×bateria e trechos compostos."""
import sys, json, numpy as np
sys.path.insert(0,'/home/claude/bench/audit75'); sys.path.insert(0,'/home/claude/bench/v752'); sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab/v74')
import refine74 as R, octave as O, anchor as AN, smooth as S
from audit import native
from down import kit, bt_phase
A='/home/claude/bench/audit75'
songs={
 'Nothing Ever Dies':dict(nat=f'{A}/ned_fix0.txt', ref=f'{A}/ned_ref.npy', P=f'{A}/ned_adtof.npy', dl='ned_dl.npy', choose='neural'),
 'When the Lights Are Down':dict(nat='kamelot_fix0.txt', ref='kamelot_ref.npy', P='kamelot_adtof.npy', dl='kamelot_dl.npy', choose='neural'),
 'Creatures of the Night':dict(nat=f'{A}/kiss_fix0.txt', ref=f'{A}/kiss_ref.npy', P=f'{A}/kissfull_adtof.npy', dl='kiss_dl.npy', choose='motor'),
 'Spring Yard Zone':dict(nat=f'{A}/spring_fix0.txt', ref=None, P=f'{A}/springfull_adtof.npy', dl=None, choose='motor'),
}
def dev(grid, hits):
    """clique × bateria: |mediana| dos desvios de bumbo/caixa até a colcheia mais próxima, por janela de 4 compassos."""
    g=np.asarray(grid); out=[]
    for s0 in range(0,len(g)-17,16):
        t0,t1=g[s0],g[s0+16]; h=hits[(hits>=t0)&(hits<t1)]
        if len(h)<6: continue
        lo=np.searchsorted(g,h)-1; p=g[lo+1]-g[lo]; q=(h-g[lo])/p; e=(q*2-np.rint(q*2))/2*p
        out.append(abs(np.median(e))*1000)
    return np.mean(out), np.max(out)
def fill(peaks):
    """StudioBeatGrid.detect: lacunas inteiras (k intervalos medianos ±15%) viram k−1 batidas, antes da trava de oitava."""
    med0=np.median(np.diff(peaks)); out=[peaks[0]]
    for a,b in zip(peaks[:-1],peaks[1:]):
        k=int(round((b-a)/med0))
        if k>=2 and abs((b-a)/k-med0)<0.15*med0: out+= [a+(b-a)*j/k for j in range(1,k)]
        out.append(b)
    return np.array(out)
res={}
for name,c in songs.items():
    nb,head=native(c['nat']); nbpm=float(head['bpm'][0]); P=np.load(c['P']); k,s,cr=kit(P)
    ks=np.sort(np.concatenate([k,s])); allh=np.unique(P[:,0])
    f,st=O.resolve(nbpm,nb,k,s)
    if c['choose']=='neural':
        raw=np.load(c['ref'].replace('_ref','_raw')); g=R.refine(fill(raw),0.010)[0]; bt=60/np.median(np.diff(g))
        # trava de oitava contra o motor × fator do ADTOF
        ratio=bt/(nbpm*f)
        if abs(ratio/2-1)<=0.15: g=g[::2]
        elif abs(ratio/0.5-1)<=0.15: g=np.sort(np.concatenate([g,(g[:-1]+g[1:])/2]))
        ph,_=bt_phase(g,np.load(c['dl'])) if f==1 or abs(ratio-1)<=0.15 else (0,None)
        a=AN.anchor(g,ph,k,s,cr); allg,added=AN.project_back(g); phase=a[0]+added
        start=phase%4; g=allg[start:]
        bars,_=R.compound_bars(g,allh,min_run=4); rng=[(x*4,y*4+3) for x,y in bars]
        sm=S.smooth(g,rng,allh); src='Beat This! + ADTOF'; t1=g[0]; asrc=a[2]
    else:
        g=nb; sm=nb; bars=[]; src='motor nativo'; t1=int(head['first'][0])/48000; asrc='motor'
        rng=[]
    bpm=60/np.median(np.diff(sm)) if c['choose']=='neural' else nbpm
    d0=dev(g,ks); d1=dev(sm,ks)
    res[name]=dict(native=nbpm, octave=f, octave_stats=None if st is None else [round(float(x),2) for x in st], grid=src, bpm=round(float(bpm),2),
                   tempo1=round(float(t1),3), tempo1_src=asrc, compound=[(x+1,y+1) for x,y in bars], dev_mean=round(float(d1[0]),1), dev_max=round(float(d1[1]),1),
                   dev_mean_raw=round(float(d0[0]),1), dev_max_raw=round(float(d0[1]),1))
    print(name, res[name], flush=True)
json.dump(res,open('bench_all.json','w'),indent=1,ensure_ascii=False)
