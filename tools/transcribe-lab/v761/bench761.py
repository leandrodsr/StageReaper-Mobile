"""v7.6.1 — bancada das 4 faixas no caminho do Palco (áudio só local, nunca no repositório):
pico falso (D) → preenchimento → refino → oitava/Tempo 1 pelo ADTOF → 12/8 (regra exata do app) + anti-jitter →
Steady-First (reta quando a bateria fica < 15 ms da reta). Mais um sintético de faixa ao vivo (±3%)."""
import sys, json, numpy as np
H='/home/claude/bench'; sys.path[:0]=[f'{H}/audit75',f'{H}/v752',f'{H}/v76','../v74','../v76']
import refine74 as R, smooth as S, anchor as AN, octave as O
from audit import native
from down import kit, bt_phase
A=f'{H}/audit75'; V=f'{H}/v76'
LOOK=0.06; ODD=[1/6,1/3,2/3,5/6]; STR=[0,.25,.5,.75,1]; TRI=[0,1/3,2/3,1]
def drop(peaks):
    p=list(peaks); med0=np.median(np.diff(p)); i=1
    while i<len(p)-1:
        if p[i+1]-p[i]<0.35*med0:
            ea=abs((p[i+1]-p[i-1])/med0-round((p[i+1]-p[i-1])/med0)); eb=abs((p[i+2]-p[i])/med0-round((p[i+2]-p[i])/med0)) if i+2<len(p) else 9
            del p[i if ea<=eb else i+1]; continue
        i+=1
    return np.array(p)
def fill(peaks):
    med0=np.median(np.diff(peaks)); out=[peaks[0]]
    for a,b in zip(peaks[:-1],peaks[1:]):
        k=int(round((b-a)/med0))
        if k>=2 and abs((b-a)/k-med0)<0.15*med0: out+=[a+(b-a)*j/k for j in range(1,k)]
        out.append(b)
    return np.array(out)
def ternary(f):
    if f is None or len(f)<2: return None
    odd=sum(1 for x in f if any(abs(x-o)<LOOK for o in ODD) and not any(abs(x-s)<=LOOK for s in STR))
    if odd==0: return False
    return sum(min((t-x)**2 for t in TRI) for x in f) < 0.5*sum(min((s-x)**2 for s in STR) for x in f)
def detect(beats,hits,min_run=4):
    n=len(beats); by={}
    for t in hits:
        if t<=beats[0] or t>=beats[-1]: continue
        lo=np.searchsorted(beats,t,side='right')-1; q=lo+(t-beats[lo])/(beats[lo+1]-beats[lo]); b=int(np.floor(q+LOOK)); by.setdefault(b,[]).append(q-b)
    last=(n-1)//4-2; fl=[]
    for bar in range(last+1):
        c=tn=0
        for j in range(4):
            v=ternary(by.get(bar*4+j))
            if v is None: continue
            c+=1; tn+=v
        fl.append(bar>0 and c>=2 and tn>=0.6*c)
    for i in range(1,len(fl)-1):
        if not fl[i] and fl[i-1] and fl[i+1]: fl[i]=True
    out=[];s=-1
    for i in range(len(fl)+1):
        f=i<len(fl) and fl[i]
        if f and s<0: s=i
        if not f and s>=0:
            if i-s>=min_run: out.append((s,i-1))
            s=-1
    return out
def line(g):
    k=np.arange(len(g)); m=np.ones(len(g),bool)
    for _ in range(8):
        p=np.polyfit(k[m],g[m],1); r=g-np.polyval(p,k); med=np.median(r[m]); mad=np.median(np.abs(r[m]-med)); m=np.abs(r-med)<max(3.5*mad,0.004)
    return np.polyval(p,k)
def drift(g,ks):
    L=line(g); w=[]
    for s0 in range(0,len(L)-17,16):
        h=ks[(ks>=L[s0])&(ks<L[s0+16])]
        if len(h)<6: continue
        lo=np.searchsorted(L,h)-1; p=L[lo+1]-L[lo]; q=(h-L[lo])/p; w.append(abs(np.median((q*2-np.rint(q*2))/2*p))*1000)
    return max(w) if len(w)>=4 else float('nan')
def dev(g,ks):
    out=[]
    for s0 in range(0,len(g)-17,16):
        h=ks[(ks>=g[s0])&(ks<g[s0+16])]
        if len(h)<6: continue
        lo=np.searchsorted(g,h)-1; p=g[lo+1]-g[lo]; q=(h-g[lo])/p; out.append(abs(np.median((q*2-np.rint(q*2))/2*p))*1000)
    return np.array(out)
def jitter(g):
    d=np.diff(g); med=np.array([np.median(d[max(0,i-8):i+9]) for i in range(len(d))]); return np.abs(d-med).max()*1000
SONGS=[('Nothing Ever Dies','ned',f'{A}/ned_adtof.npy',f'{A}/ned_fix0.txt',f'{A}/ned_raw.npy','neural'),
       ('When the Lights Are Down','kamelot',f'{V}/kamelot_adtof.npy',f'{V}/kamelot_fix0.txt',f'{V}/kamelot_raw.npy','neural'),
       ('Creatures of the Night','kiss',f'{A}/kissfull_adtof.npy',f'{A}/kiss_fix0.txt',f'{A}/kiss_raw.npy','motor'),
       ('Spring Yard Zone','spring',f'{A}/springfull_adtof.npy',f'{A}/spring_fix0.txt',None,'motor')]
rows=[]
for name,tag,adt,nat,rawf,choice in SONGS:
    P=np.load(adt); k,s,c=kit(P); ks=np.sort(np.concatenate([k,s])); allh=np.unique(P[:,0])
    nb,head=native(nat); nbpm=float(head['bpm'][0]); f,_=O.resolve(nbpm,nb,k,s)
    if choice=='neural':
        raw=np.load(rawf); g=R.refine(fill(drop(raw)),0.010)[0]; bt=60/np.median(np.diff(g)); ratio=bt/(nbpm*f)
        if abs(ratio/2-1)<=0.15: g=g[::2]
        ph,_=bt_phase(g,np.load(f'{V}/{tag}_dl.npy')); a=AN.anchor(g,ph,k,s,c); allg,add=AN.project_back(g); g=allg[(a[0]+add)%4:]
        secs=detect(g,allh); sm=S.smooth(g,[(x*4,y*4+3) for x,y in secs],allh); d=drift(sm,ks)
        steady=d<15; G=line(sm) if steady else sm; mode='reta (Andamento Fixo)' if steady else 'Mapa Variável'
        bpm=60/np.median(np.diff(G)) if not steady else 60/(G[1]-G[0]); t1=G[0]; t1src=a[2]
    else:
        G=np.asarray(nb); secs=[]; d=drift(G,ks); bpm=nbpm; t1=int(head['first'][0])/48000; t1src='motor'
        mode='motor (grade reta)' if jitter(G)<0.5 else 'motor (Mapa Variável)'
    dv=dev(G,ks)
    rows.append(dict(musica=name,motor=round(nbpm,2),oitava=f,bpm=round(float(bpm),3),tempo1=round(float(t1),3),tempo1_fonte=t1src,
        deriva_bateria_ms=round(float(d),1),modo=mode,desvio_medio_ms=round(float(dv.mean()),2),desvio_pior_ms=round(float(dv.max()),1),
        jitter_max_ms=round(float(jitter(G)),2),batidas=len(G),compostos=[(x+1,y+1) for x,y in secs]))
    print(rows[-1],flush=True)
# faixa ao vivo sintética ±3%
rng=np.random.default_rng(3); t=[0.5]
while t[-1]<180: t.append(t[-1]+60/(120*(1+0.03*np.sin(2*np.pi*t[-1]/40))))
tr=np.array(t); g=tr+rng.normal(0,0.002,len(tr)); ks=np.sort(np.concatenate([tr+rng.normal(0,0.003,len(tr)),(tr[:-1]+tr[1:])/2+rng.normal(0,0.003,len(tr)-1)]))
d=drift(g,ks); dv=dev(g,ks); dl=dev(line(g),ks)
rows.append(dict(musica='Sintético ao vivo ±3%',deriva_bateria_ms=round(float(d),1),modo='Mapa Variável' if d>=15 else 'reta',desvio_medio_ms=round(float(dv.mean()),2),
                 desvio_pior_ms=round(float(dv.max()),1),reta_seria_pior_ms=round(float(dl.max()),1)))
print(rows[-1])
json.dump(rows,open('/tmp/a761/bench761.json','w'),ensure_ascii=False,indent=1)
