"""Transkun V2 ONNX na bancada: front-end mel (conferido com o fixture ref3b), semi-CRF Viterbi (conferido com ref3c),
segmentos de 16 s com salto de 8 s."""
import numpy as np, math, json, onnxruntime as ort
D='/home/claude/models/transkun'
F2M=np.fromfile(f'{D}/freq2mels.f32',np.float32).reshape(2049,229); W=np.fromfile(f'{D}/windows.f32',np.float32).reshape(6,4096)
SYM=np.fromfile(f'{D}/symbols.i32',np.int32); HOP,WSZ,FS=1024,4096,44100
def features(a):
    n=len(a); nF=math.ceil(n/HOP)+1; lp=WSZ//2; rp=(nF-1)*HOP+WSZ//2-n
    xp=np.pad(a.astype(np.float32),(lp,rp)); fr=np.lib.stride_tricks.sliding_window_view(xp,WSZ)[::HOP][:nF]
    fr=(fr-fr.mean())/(fr.std(ddof=1)+1e-8)
    mel=np.stack([(np.abs(np.fft.rfft(fr*W[k],axis=-1,norm='ortho'))**2)@F2M for k in range(6)],-1)
    return (np.log10(mel+1e-5)/5+1).astype(np.float32)
def viterbi(S, forced=None):
    """S[e,b,k]; por pista: intervalos [b,e] sem sobreposição, pulo = 0. Retorna {k: [(b,e)]}."""
    T,_,K=S.shape; out={}
    for k in range(K):
        s=S[:,:,k]; st=0 if forced is None else forced[k]
        V=np.full(T+1,-np.inf); V[st]=0.0; arg=np.full(T+1,-1); 
        for t in range(st,T):
            # V[t+1]: pulo (V[t]) ou intervalo [b,t] com b>=st: V[b]+s[t,b]
            cand=V[st:t+1]+s[t,st:t+1]; j=int(np.argmax(cand)); best=cand[j]
            if V[t]>=best: V[t+1]=V[t]; arg[t+1]=-1
            else: V[t+1]=best; arg[t+1]=st+j
        iv=[]; t=T
        while t>st:
            if arg[t]<0: t-=1
            else: b=arg[t]; iv.append((int(b),int(t-1))); t=b
        out[k]=iv[::-1]
    return out
class Transkun:
    def __init__(self, threads=2):
        o=ort.SessionOptions(); o.intra_op_num_threads=threads; o.enable_cpu_mem_arena=False
        self.s=ort.InferenceSession(f'{D}/transkun.onnx',o)
    def transcribe(self, a, seg_s=16, hop_s=8):
        """a: mono 44,1 kHz. Notas (início s, fim s, MIDI). Segmentos 16 s / salto 8 s; cada segmento fica com as notas
        que COMEÇAM na sua metade central (4–12 s), o primeiro desde 0 e o último até o fim."""
        seg=seg_s*FS; hop=hop_s*FS; notes=[]; n=len(a); starts=list(range(0,max(1,n-seg+hop),hop))
        for i,s0 in enumerate(starts):
            x=a[s0:s0+seg]; f=features(x)
            S=self.s.run(['S'],{'featuresBatch':f[None]})[0]
            iv=viterbi(S)
            q=(seg_s-hop_s)/2; lo=0 if i==0 else q; hi=1e9 if i==len(starts)-1 else q+hop_s
            for k,L in iv.items():
                if SYM[k]<0: continue
                for b,e in L:
                    t0=b*HOP/FS; t1=(e+1)*HOP/FS
                    if lo<=t0<hi: notes.append((s0/FS+t0, s0/FS+t1, int(SYM[k])))
        return sorted(notes)
if __name__=='__main__':
    S=np.fromfile(f'{D}/ref3c_S.f32',np.float32).reshape(66,66,90); ref=json.load(open(f'{D}/ref3c_intervals.json'))
    got=viterbi(S); ok=all([list(x) for x in got[int(k)]]==v for k,v in ref.items()); print('ref3c real',ok)
    Ss=np.fromfile(f'{D}/ref3c_syn_S.f32',np.float32).reshape(6,6,90); rs=json.load(open(f'{D}/ref3c_syn_intervals.json'))
    gs=viterbi(Ss); print('ref3c syn',all([list(x) for x in gs[int(k)]]==v for k,v in rs.items()), gs[5],gs[10],gs[20])
    rf=json.load(open(f'{D}/ref3c_forced_intervals.json')); gf=viterbi(Ss,rf['forcedStartPos'])
    print('forced',all([list(x) for x in gf[int(k)]]==v for k,v in rf['intervals'].items()))
    a=np.fromfile(f'{D}/ref3b_audio.f32',np.float32); r=np.fromfile(f'{D}/ref3b_features.f32',np.float32).reshape(66,229,6)
    print('ref3b max|Δ|',np.abs(features(a)-r).max())
