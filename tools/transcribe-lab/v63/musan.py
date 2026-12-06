import sys, json, pickle, numpy as np; sys.path.insert(0,'/home/claude/bench/scripts'); from common import *
def part_of(p,has_voice):
    if p==128: return 'DRUMS'
    if 24<=p<=31: return 'GUITAR'
    if 32<=p<=39 or p==43: return 'BASS'
    if 52<=p<=54: return 'VOCALS'
    if p<=23 or 88<=p<=95 or 48<=p<=51 or p==61: return 'KEYS'
    if not has_voice and (56<=p<=79 or 80<=p<=87 or p==40): return 'VOCALS'
    return 'OTHER'
def band_energy(x, sr, t0, t1, f):
    a=int(t0*sr); b=max(a+256,int(t1*sr)); seg=x[a:b]
    if len(seg)<256: return 0
    seg=seg*np.hanning(len(seg)); S=np.abs(np.fft.rfft(seg,n=max(8192,len(seg)))); fr=np.fft.rfftfreq(max(8192,len(seg)),1/sr)
    return S[(fr>f/2**(1/24))&(fr<f*2**(1/24))].max(initial=0)
def analyze(song,variant):
    notes,info=pickle.load(open(f'{B}/out/mus_{song}_{variant}.pkl','rb'))
    hv=any(52<=n[0]<=54 for n in notes)
    parts={}
    for n in notes: parts.setdefault(part_of(n[0],hv),[]).append(n)
    progs={}
    for n in notes: progs[n[0]]=progs.get(n[0],0)+1
    r=dict(info=info,progs=dict(sorted(progs.items())),counts={k:len(v) for k,v in parts.items()})
    for k in ['GUITAR','BASS','KEYS','VOCALS']:
        L=sorted(parts.get(k,[]),key=lambda n:(n[1],n[2]))
        if not L: continue
        dur=np.array([n[3]-n[2] for n in L])
        merges=sum(1 for a,b in zip(L,L[1:]) if a[1]==b[1] and a[0]==b[0] and 0<=b[2]-a[3]<0.035)
        rng={'GUITAR':(38,88),'BASS':(23,67),'KEYS':(21,108),'VOCALS':(40,84)}[k]
        r[k]=dict(n=len(L),micro_lt45ms=int((dur<0.045).sum()),dur_med_ms=int(1000*np.median(dur)),merge_lt35ms=merges,
                  fora_da_extensao=int(sum(1 for n in L if not rng[0]<=n[1]<=rng[1])),pitch_min=min(n[1] for n in L),pitch_max=max(n[1] for n in L))
    # baixo: oitava pelo stem de baixo (energia na fundamental da nota × uma oitava abaixo)
    bs=np.load(f'{B}/out/{song}_bass.npy'); oct_err=0; tot=0; jumps=0
    BL=sorted(parts.get('BASS',[]),key=lambda n:n[2])
    for n in BL:
        if n[3]-n[2]<0.06: continue
        f=440*2**((n[1]-69)/12); e0=band_energy(bs,22050,n[2]+0.02,n[3],f); el=band_energy(bs,22050,n[2]+0.02,n[3],f/2)
        tot+=1
        if el>1.5*e0 and f/2>=30: oct_err+=1
    for a,b,c in zip(BL,BL[1:],BL[2:]):
        if b[1]-a[1]==12 and c[1]-b[1]==-12: jumps+=1
    r['BASS_oitava']=dict(notas_avaliadas=tot,suspeita_mais12=oct_err,saltos_isolados_12=jumps)
    # guitarra onde o stem de guitarra está mudo (vazamento) — mesma régua do portão do app (stem < 10% do VS)
    g=np.load(f'{B}/out/{song}_guitar.npy'); mix=np.load(f'{B}/out/{song}_mid22.npy')
    def rms(x,a,b): s=x[int(a*22050):max(int(a*22050)+64,int(b*22050))]; return np.sqrt((s**2).mean()+1e-12)
    GL=parts.get('GUITAR',[]); r['GUITAR_stem_mudo']=sum(1 for n in GL if rms(g,n[2],n[3])<0.1*rms(mix,n[2],n[3]))
    return r
if __name__=='__main__':
    for v in sys.argv[1].split(','):
        for s in SONGS:
            try: print(s,v,json.dumps(analyze(s,v),ensure_ascii=False))
            except FileNotFoundError: pass
