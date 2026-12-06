import sys, json, numpy as np; sys.path.insert(0,'/home/claude/bench/scripts'); from common import *
s=sess('beat_this_final0_int8'); CH,BO=1500,6
def peaks(lg):
    out=[]; last=-10
    for t in range(len(lg)):
        v=lg[t]
        if v<=0: continue
        if any(0<=t+d<len(lg) and lg[t+d]>v for d in range(-3,4)): continue
        if t-last<=1: continue
        out.append(t/50.0); last=t
    return np.array(out)
def detect(x22):
    mel=btmel(x22); F=mel.shape[0]; beat=np.full(F,-1000.,np.float32); down=beat.copy()
    starts=[]; st=-BO
    while st<F-BO: starts.append(st); st+=CH-2*BO
    if F>CH-2*BO: starts[-1]=F-(CH-BO)
    for s0 in starts:
        buf=np.zeros((CH,128),np.float32); a=max(s0,0); b=min(s0+CH,F); buf[a-s0:b-s0]=mel[a:b]
        r=s.run(None,{'x':buf[None]}); bb,dd=r[0][0],r[1][0]
        for i in range(BO,CH-BO):
            t=s0+i
            if 0<=t<F: beat[t]=bb[i]; down[t]=dd[i]
    pk=peaks(beat); iv=np.diff(pk); med=np.median(iv)
    core=iv[(iv>0.5*med)&(iv<1.5*med)]; cv=core.std()/core.mean(); stable=cv<0.15 and 1-len(core)/len(iv)<0.1
    return pk,60/med,stable,cv,down
def fiterr(on,beats):
    e=[]
    for t in on:
        if t<=beats[0] or t>=beats[-1]: continue
        lo=np.searchsorted(beats,t)-1; q=lo+(t-beats[lo])/(beats[lo+1]-beats[lo]); e.append(abs(q*4-round(q*4)))
    return np.mean(e) if e else .25
if __name__=='__main__':
    res={}
    for song in SONGS:
        pk,bpm,stable,cv,_=detect(np.load(f'{B}/out/{song}_mid22.npy'))
        bm=np.loadtxt(f'{B}/clips/{song}_clip.beats')[:,0]/48000
        bmbpm=60/np.median(np.diff(bm))
        # ataques = picos ADTOF salvos depois; aqui usa o detector de onsets do stem de bateria
        on=onsets(np.load(f'{B}/out/{song}_drums.npy'),2.0)
        res[song]=dict(beatthis_bpm=round(bpm,2),stable=bool(stable),cv=round(float(cv),3),beatmap_bpm=round(bmbpm,2),
          ratio=round(bpm/bmbpm,3),err_beatmap=round(fiterr(on,bm),3),err_neural=round(fiterr(on,pk),3),n_onsets=len(on))
        np.save(f'{B}/out/{song}_btbeats.npy',pk)
        print(song,res[song],flush=True)
    json.dump(res,open(f'{B}/out/beats.json','w'))
