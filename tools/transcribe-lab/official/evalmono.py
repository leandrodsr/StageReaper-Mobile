import numpy as np, sys, pickle; sys.path.insert(0,'.'); from appbench import *; import f0notes
def setup(name):
    song=Song(name)
    if name=='kiss':
        mp=pickle.load(open('dtw_kiss_1.0_1.0.pkl','rb')); d=mp-np.arange(len(mp))/4.0; offs={b:round(float(np.median(d[16*b:16*b+16]))*4)/4 for b in range(len(d)//16)}
        off=lambda q,offs=offs: offs.get(int(q//4))
    else: off=lambda q: -3.0
    A=np.load(f'act_{name}_drums.npy'); import pp
    dh=np.array(pp.peaks(A,thr=[0.11,0.24,0.32,0.11,0.30],refr=0.05,poly=4))
    return song,off,dh
def evaluate(song,off,dh,part,notes_):
    qmax=song.q.max(); g=[(q,k) for q,k in ref_events(song,part,off) if 0<=q<=qmax]
    gd=[(q,k) for q,k in ref_events(song,'drums',off) if 0<=q<=qmax]; lo=min(q for q,_ in gd)-1; hi=max(q for q,_ in gd)+1
    e=[(q,int(k)) for q,k in zip(quantize(song,notes_[:,0],dh[:,0]),notes_[:,2]) if lo<=q<=hi]
    return scores(e,g)
