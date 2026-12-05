import numpy as np, sys
sys.path.insert(0,'/home/claude/bench'); sys.path.insert(0,'/home/claude/bench/adtof'); sys.path.insert(0,'.')
import ref, smf
SONGS={'kiss':dict(mid='/mnt/user-data/uploads/bb6d8c8b-Creatures_Of_The_Night_1_Karaoke.mid',pcm='/home/claude/bench/vs.pcm',beats='/home/claude/bench/beats.txt'),
       'spring':dict(mid='/mnt/user-data/uploads/b3286521-Sonic1_SpringYardZone.mid.smf',pcm='/home/claude/bench/spring.pcm',beats='/home/claude/bench/beats_spring.txt')}
def mid_notes(song):
    m=smf.read(SONGS[song]['mid']); d=m['div']; out=[]
    for k,t in enumerate(m['tracks']):
        for s,e,key,v,ch in t['notes']: out.append((s/d,e/d,key,v,ch,k))
    return out, m
def best_offset(est_q, ref_q, lo=-64, hi=64, step=0.25, tol=0.13):
    est=np.sort(np.asarray(est_q)); best=(-1,0)
    for o in np.arange(lo,hi+1e-9,step):
        r=np.asarray(ref_q)+o; j=np.searchsorted(est,r); j=np.clip(j,1,len(est)-1)
        d=np.minimum(abs(est[j]-r),abs(est[j-1]-r)); sc=(d<tol).sum()
        if sc>best[0]: best=(sc,o)
    return best
