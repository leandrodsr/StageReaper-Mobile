import numpy as np, onnxruntime as ort, sys
sys.path.insert(0,'/home/claude/bench'); import txlib
FCPE_CENTS = np.linspace(1200*np.log2(32.7/10), 1200*np.log2(1975.5/10), 360)
_S={}
def sess(kind):
    if kind not in _S:
        o=ort.SessionOptions(); o.intra_op_num_threads=2
        _S[kind]=ort.InferenceSession(f'/home/claude/models4/{kind}.onnx',o)
    return _S[kind]
def local_avg(sal, cents, width=4):
    idx=sal.argmax(1); T,K=sal.shape; lo=np.clip(idx-width,0,K); hi=np.clip(idx+width+1,0,K)
    out=np.zeros(T)
    for t in range(T):
        w=sal[t,lo[t]:hi[t]]; out[t]=(w*cents[lo[t]:hi[t]]).sum()/max(w.sum(),1e-12)
    return out
def f0(x44, kind='fcpe', chunk_s=10.0, ctx_s=1.0):
    """-> (midi float por quadro de 10 ms, confiança). Blocos com contexto."""
    x=txlib.resample(np.ascontiguousarray(x44,np.float32),44100,16000); s=sess(kind)
    T=len(x)//160+1; mid=np.zeros(T); conf=np.zeros(T)
    step=int(chunk_s*100); ctx=int(ctx_s*100); f=0
    while f<T:
        a=max(0,f-ctx); b=min(T,f+step+ctx); seg=x[a*160:b*160]
        out=s.run(None,{'audio':seg[None].astype(np.float32)})
        if kind=='fcpe':
            sal=out[0][0]; c=local_avg(sal,FCPE_CENTS); hz=10*2**(c/1200); cf=sal.max(1)
        else:
            hz=out[0][0]; cf=out[1][0]
        n=min(len(hz), b-a); e=min(T,f+step)
        sl=slice(f-a, min(n, e-a)); L=sl.stop-sl.start
        mid[f:f+L]=69+12*np.log2(np.maximum(hz[sl],1e-3)/440); conf[f:f+L]=cf[sl]; f+=step
    return mid, conf
