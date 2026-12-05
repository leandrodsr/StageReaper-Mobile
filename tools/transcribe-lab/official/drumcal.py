import numpy as np, sys, pickle, itertools; sys.path.insert(0,'.'); from appbench import *; import pp
DATA={}
for name in ('kiss','spring'):
    song=Song(name)
    if name=='kiss':
        mp=pickle.load(open('dtw_kiss_1.0_1.0.pkl','rb')); d=mp-np.arange(len(mp))/4.0; offs={b:round(float(np.median(d[16*b:16*b+16]))*4)/4 for b in range(len(d)//16)}
        off=lambda q,offs=offs: offs.get(int(q//4))
    else: off=lambda q: -3.0
    gt=[(q,k) for q,k in ref_events(song,'drums',off) if 0<=q<=song.q.max()]
    lo=min(q for q,_ in gt)-1; hi=max(q for q,_ in gt)+1
    DATA[name]=(song,gt,lo,hi,np.load(f'act_{name}_drums.npy'))
def run(thr, refr=0.05, poly=4, names=('kiss','spring')):
    out={}
    for name in names:
        song,gt,lo,hi,A=DATA[name]; h=np.array(pp.peaks(A,thr=thr,refr=refr,poly=poly))
        est=[(q,int(k)) for q,k in zip(quantize(song,h[:,0],h[:,0]),h[:,1]) if lo<=q<=hi]
        out[name]=scores(est,gt,drums=True)
    return out
if __name__=='__main__':
    base=[0.22,0.24,0.32,0.22,0.30]
    r=run(base); print('base',{n:{k:round(v,3) for k,v in s.items() if isinstance(v,float)} for n,s in r.items()})
    # por classe, varrendo escala do limiar
    LAB=['bumbo','caixa','tons','chimbal','pratos']
    for c in range(5):
        for f in (0.35,0.5,0.7,0.85,1.0,1.3):
            t=list(base); t[c]=base[c]*f; r=run(t)
            print(LAB[c],'x%.2f'%f,'thr %.3f'%t[c],' '.join('%s %s %.3f nota %.3f'%(n,LAB[c],s[LAB[c]],s['nota']) for n,s in r.items()))
