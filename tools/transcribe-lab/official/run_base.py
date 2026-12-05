import numpy as np, sys, json, pickle; sys.path.insert(0,'.'); from appbench import *
name=sys.argv[1]; song=Song(name)
dh,A=adtof_hits(np.load(f'{name}_drums44.npy')); np.save(f'act_{name}_drums.npy',A)
dq_all=song.tq(dh[:,0])
bass=app_part(song,'bass')
if name=='kiss':
    mp=pickle.load(open('dtw_kiss_1.0_1.0.pkl','rb')); d=mp-np.arange(len(mp))/4.0
    offs={b:round(float(np.median(d[16*b:16*b+16]))*4)/4 for b in range(len(d)//16)}
    off=lambda q: offs.get(int(q//4))
    vals=np.array(list(offs.values())); print('deslocamentos por compasso:',{float(v):int((vals==v).sum()) for v in np.unique(vals)})
else:
    off=lambda q: -3.0
pickle.dump({'offs':{int(b):off(4*b) for b in range(0,400)}},open(f'align_{name}.pkl','wb'))
qmax=song.q.max()
def clip(ev): return [(q,k) for q,k in ev if 0<=q<=qmax]
res={}
gt=clip(ref_events(song,'drums',off)); lo=min(q for q,_ in gt)-1; hi=max(q for q,_ in gt)+1
def inr(ev): return [(q,k) for q,k in ev if lo<=q<=hi]
est=inr(list(zip(quantize(song,dh[:,0],dh[:,0]),dh[:,1].astype(int))))
res['bateria']=scores(est,gt,drums=True)
for part in ('bass','guitar','keys','vocals'):
    n=app_part(song,part); g=clip(ref_events(song,part,off))
    e=inr(list(zip(quantize(song,n[:,0],dh[:,0]),n[:,2].astype(int))))
    r=scores(e,g) if g else {'nota':None,'n_est':len(e),'n_ref':0,'notas_por_min':len(e)/(len(song.stem22['bass'])/22050/60)}
    res[part]=r
for k,v in res.items(): print(name,k,{a:(round(b,3) if isinstance(b,float) else b) for a,b in v.items()})
json.dump(res,open(f'base_{name}.json','w'))
