"""Bancada v6.5 contra os gabaritos .mid: alinhamento, grade do .beatmap e F1 nota/ritmo (±1/8 de semínima)."""
import sys, numpy as np
sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab/official'); sys.path.insert(0,'/home/claude/bench/scripts')
import smf
V='/home/claude/bench/v65'; B='/home/claude/bench'
GT={'kissfull':dict(mid=f'{V}/kiss_gt.mid',parts={'drums':[1],'guitar':[2],'bass':[3],'vocals':[4]}),
    'springfull':dict(mid=f'{V}/spring_gt.mid',parts={'drums':[10],'bass':[1],'vocals':[3],'keys':[5,6,7,11]})}
def gt_notes(song):
    m=smf.read(GT[song]['mid']); d=m['div']; bpm=m['tempos'][0][1]
    out={}
    for part,trs in GT[song]['parts'].items():
        L=[]
        for k in trs:
            for s,e,key,v,ch in m['tracks'][k]['notes']: L.append((s/d*60/bpm, e/d*60/bpm, key))
        out[part]=sorted(set(L))
    return out
def drum_class(k):
    if k in (35,36): return 36
    if k in (37,38,40,39): return 38
    if k in (42,44,46): return 42
    if k in (41,43,45,47,48,50): return 47
    if k in (49,51,52,53,55,57,59): return 49
    return None
def gt_drums(song,off):
    g=gt_notes(song)['drums']; out=sorted({(round(s+off,4),drum_class(k)) for s,e,k in g if drum_class(k)})
    return out
def find_offset(song, hits):
    """hits: [(t, key)] do ADTOF; procura o deslocamento do gabarito que mais casa bumbo/caixa (±30 ms)."""
    g=[(s,drum_class(k)) for s,e,k in gt_notes(song)['drums'] if drum_class(k) in (36,38)]
    best=(0,0)
    est={c:np.sort([t for t,k in hits if k==c]) for c in (36,38)}
    for off in np.arange(-15,15,0.005):
        sc=0
        for c in (36,38):
            r=np.array([s for s,cc in g if cc==c])+off; e=est[c]
            if len(e)<2: continue
            j=np.clip(np.searchsorted(e,r),1,len(e)-1); d=np.minimum(abs(e[j]-r),abs(e[j-1]-r)); sc+=(d<0.03).sum()
        if sc>best[0]: best=(sc,off)
    return best[1], best[0]
class Grid:
    def __init__(self, beats_sec): self.b=np.asarray(beats_sec)
    def q(self,t):  # segundos -> posição em semínimas (extrapola linear nas bordas)
        b=self.b; i=np.clip(np.searchsorted(b,t)-1,0,len(b)-2); return i+(t-b[i])/(b[i+1]-b[i])
def f1(est,gt,grid,drums=False,tol=0.125,lo=None,hi=None):
    """est/gt: [(t_seg, altura|peça)]. nota = posição ±tol semínima + altura; ritmo = só posição."""
    def prep(L):
        L=[(float(grid.q(t)),k) for t,k in L]
        if lo is not None: L=[x for x in L if lo<=x[0]<=hi]
        return L
    E=prep(est); G=prep(gt)
    def match(key):
        used=set(); tp=0; Es=sorted(range(len(E)),key=lambda i:E[i][0]); eq=np.array([E[i][0] for i in Es]) if E else np.zeros(0)
        for q,k in G:
            a=np.searchsorted(eq,q-tol); b=np.searchsorted(eq,q+tol,side='right'); best=None
            for jj in range(a,b):
                i=Es[jj]
                if i in used: continue
                if key and E[i][1]!=k: continue
                if best is None or abs(E[i][0]-q)<abs(E[best][0]-q): best=i
            if best is not None: used.add(best); tp+=1
        P=tp/max(1,len(E)); R=tp/max(1,len(G)); return 2*P*R/max(1e-9,P+R)
    # ritmo: posições únicas (acordes contam 1)
    nota=match(True)
    E0,G0=E,G
    E=sorted({(round(q,3),0) for q,_ in E0}); G=sorted({(round(q,3),0) for q,_ in G0}); rit=match(False)
    return round(nota,3), round(rit,3), len(E0), len(G0)
def lag(est,gt,maxlag=0.15):
    """atraso mediano (s) entre cada ataque estimado e o ataque do gabarito mais próximo da mesma altura."""
    g={};
    for t,k in gt: g.setdefault(k,[]).append(t)
    g={k:np.sort(v) for k,v in g.items()}; d=[]
    for t,k in est:
        if k not in g: continue
        v=g[k]; j=np.clip(np.searchsorted(v,t),1,len(v)-1); c=v[j] if abs(v[j]-t)<abs(v[j-1]-t) else v[j-1]
        if abs(c-t)<maxlag: d.append(t-c)
    return (round(float(np.median(d))*1000,1), len(d)) if d else (None,0)
