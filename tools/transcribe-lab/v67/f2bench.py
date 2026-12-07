"""F2: fase do compasso pelos golpes do ADTOF (bumbo 1/3, caixa 2/4), réplica do BarPhase do app."""
import sys, os, numpy as np
sys.path.insert(0,'/home/claude/bench/scripts'); sys.path.insert(0,'/home/claude/bench/v65')
from common import *
import delivered as D
def stats(frames, zero, hits, num=4, tol=0.06):
    b=np.asarray(frames,float)/48000; K=np.zeros(num); S=np.zeros(num); C=np.zeros(num)
    for t,k in hits:
        i=int(np.argmin(np.abs(b-t)))
        if abs(b[i]-t)>tol: continue
        p=(i-zero)%num
        if k in (35,36): K[p]+=1
        elif k in (37,38,40): S[p]+=1
        elif k==49: C[p]+=1
    return K,S,C
def phase_shift(K,S,C,num=4,min_snares=16,ratio=3.0):
    """Desloca só com inversão clara: caixa ≥ 3× mais nos tempos 1/3 que em 2/4 (≥ 16 golpes) e bumbo mais em 2/4."""
    if num==2:
        if S[0]>=min_snares and S[0]>=ratio*S[1] and K[1]>K[0]: return 1
        return 0
    if num!=4: return 0
    se,so=S[0]+S[2],S[1]+S[3]; ke,ko=K[0]+K[2],K[1]+K[3]
    if se<min_snares or se<ratio*so or ko<1.5*ke: return 0
    if min(S[0],S[2])<0.25*se: return 0          # caixa só no 3 = meio-tempo, não é inversão
    s1=K[1]+2*C[1]; s3=K[3]+2*C[3]
    return 1 if s1>=s3 else -1
if __name__=='__main__':
    s=sess('adtof_frame_rnn'); B_='/home/claude/bench'
    items=[('kissfull',f'{B_}/v65/kissfull.beats'),('springfull',f'{B_}/v65/springfull.beats')]
    for n in ['kiss','spring','vila','solomix','cantomix']:
        if os.path.exists(f'{B_}/clips/{n}_clip.beats') and os.path.exists(f'{B_}/out/{n}_drums44.npy'): items.append((n,f'{B_}/clips/{n}_clip.beats'))
    for name,bf in items:
        ap=f'{B_}/v65/{name}_adtof.npy'
        if os.path.exists(ap): A=np.load(ap)
        else:
            A=s.run(None,{'spec':adtof_spec(np.load(f'{B_}/out/{name}_drums44.npy'))[None,:,:,None]})[0][0]; np.save(ap,A)
        hits=D.peaks(A); bt=np.loadtxt(bf)
        zero=0 if bt.shape[1]<3 else int(np.where((bt[:,1]==1)&(bt[:,2]==1))[0][0])
        K,S,C=stats(bt[:,0],zero,hits)
        for z in ([1,2,3] if bt.shape[1]<3 or name=='springfull' else []):
            K2,S2,C2=stats(bt[:,0],zero+z,hits); print(f'   {name} com Tempo 1 errado de propósito (+{z}): desloca {phase_shift(K2,S2,C2):+d} (certo: {(-z+2)%4-2 if z!=2 else "±2 (indistinguível)"})')
        print(f'{name:11s} batidas {len(bt):4d} zero {zero} bumbo {K.astype(int)} caixa {S.astype(int)} pratos {C.astype(int)} → desloca {phase_shift(K,S,C):+d}',flush=True)
