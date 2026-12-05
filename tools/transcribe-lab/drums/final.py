import numpy as np, sys, ctypes as C, json; sys.path.insert(0,'.'); from evald import *; import chunk
lib2=C.CDLL('/home/claude/bench/libtx_now.so'); P=np.ctypeslib.ndpointer; f=P(np.float32,flags='C')
lib2.tx_adtof_peaks.argtypes=[f,C.c_int,C.c_float,f,C.c_int]
D='/home/claude/bench/drumgt/'
def app_after(x):
    A=chunk.act_chunked(x).astype(np.float32); o=np.zeros(90000,np.float32)
    k=lib2.tx_adtof_peaks(np.ascontiguousarray(A.ravel()),len(A),1.0,o,30000); return [(float(t),int(n)) for t,n,_ in o[:3*k].reshape(-1,3)]
name,kit=sys.argv[1],sys.argv[2]; res={}
G=[(float(a), int(b)) for a,b,_ in np.loadtxt(D+name+'_ev.txt')]
beats='/home/claude/bench/beats.txt' if name=='kiss' else '/home/claude/bench/beats_spring.txt'
for cond in ['mix','stem']:
    x=np.load(f'{D}{name}_{kit}_{cond}.npy'); tmax=len(x)/44100-1
    hb=before(x); ha=app_after(x)
    res[cond]={'antes':score(hb,G,tmax=tmax)|{'grade':grid_score(hb,G,beats,tmax)},'depois':score(ha,G,tmax=tmax)|{'grade':grid_score(ha,G,beats,tmax)}}
    for k in ('antes','depois'): print(name,kit,cond,k,{a:round(b,3) for a,b in res[cond][k].items()},flush=True)
json.dump(res,open(f'res_{name}_{kit}.json','w'))
