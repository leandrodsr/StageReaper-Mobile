"""V6.8: decodificação com o cache KV nativo (MuKvCache.h via ctypes) + kv_new escrito direto na saída nativa
(IOBinding = saída 'pinada' do ORT Java) × o caminho da v6.7 (numpy, cópias). Tokens têm de ser idênticos."""
import sys,ctypes,time,numpy as np, onnxruntime as ort
sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab/muscriptor'); sys.path.insert(0,'/home/claude/bench/scripts')
from kotlin_emul import chunk_kotlin
from ort_muscriptor import OrtMuScriptor; from common import mumel
lib=ctypes.CDLL('/home/claude/bench/v68/libkvshim.so')
L_=ctypes.c_longlong
lib.kv_alloc.restype=ctypes.c_void_p; lib.kv_alloc.argtypes=[L_]
lib.kv_free.argtypes=[ctypes.c_void_p]
lib.kv_grow.restype=ctypes.c_void_p; lib.kv_grow.argtypes=[ctypes.c_void_p,L_,L_,L_,L_,L_]
lib.kv_append.argtypes=[ctypes.c_void_p,L_,ctypes.c_void_p,L_,L_,L_,L_,L_,L_]
lib.kv_live.restype=L_; lib.kv_peak.restype=L_
def view(ptr,shape):
    n=int(np.prod(shape))*2
    return np.frombuffer((ctypes.c_char*n).from_address(ptr),dtype=np.float16).reshape(shape)
def chunk_v68(om,x5,prompt=(),maxGen=2000):
    L,H,Dh=om.L,om.H,om.Dh; blocks=L*2*H; row=Dh*2
    prefix=om.cond.run(None,{'mel':om.logmel(x5)})[0]; pre=prefix.shape[0]
    toks=[om.cfg['initial_token']]+list(prompt)
    inp=np.concatenate([prefix,om.emb[toks]],0).astype(np.float32)
    cache=None; scratch=None
    def run(inp,rows,start,cacheptr,cap):
        nonlocal scratch
        need=blocks*rows*row
        if scratch is None or scratch[1]<need or scratch[1]>need*8:
            if scratch: lib.kv_free(scratch[0])
            scratch=(lib.kv_alloc(need),need)
        b=om.lm.io_binding()
        b.bind_cpu_input('inp',np.ascontiguousarray(inp)); b.bind_cpu_input('start',np.array([start],np.int64))
        b.bind_cpu_input('kv',view(cacheptr,(L,2,H,cap,Dh)))
        b.bind_output('logits')
        b.bind_output('kv_new','cpu',0,np.float16,(L,2,H,rows,Dh),scratch[0])
        om.lm.run_with_iobinding(b)
        return b.copy_outputs_to_cpu()[0]
    try:
        cache=lib.kv_alloc(blocks*1*row); cap=1
        lg=run(inp,pre+len(toks),0,cache,1)
        s=pre+len(toks); limit=pre+1+maxGen+1
        lib.kv_free(cache); cap=min(limit,s+384); cache=lib.kv_alloc(blocks*cap*row)
        assert lib.kv_append(cache,blocks*cap*row,scratch[0],scratch[1],blocks,cap,s,0,row)
        out=list(prompt)
        while len(out)<maxGen:
            t=int(lg[0][:om.cfg['mask_from']].argmax())
            if t==1: break
            out.append(t)
            if s+1>cap:
                nc=min(limit,max(s+1,cap+cap//2)); nb=lib.kv_grow(cache,blocks,cap,nc,s,row); lib.kv_free(cache); cache=nb; cap=nc
            lg=run(om.emb[[t]],1,s,cache,cap)
            assert lib.kv_append(cache,blocks*cap*row,scratch[0],scratch[1],blocks,cap,1,s,row); s+=1
        return out
    finally:
        if cache: lib.kv_free(cache)
        if scratch: lib.kv_free(scratch[0])
if __name__=='__main__':
    var=sys.argv[1] if len(sys.argv)>1 else 'small'; nb=int(sys.argv[2]) if len(sys.argv)>2 else 3
    om=OrtMuScriptor('/home/claude/models',2,f'muscriptor_{var}_'); om.logmel=lambda a: mumel(a)
    x=np.load('/home/claude/bench/out/kiss_mix16.npy')
    for i in range(nb):
        c=x[(10+i)*80000:(11+i)*80000]
        t0=time.time(); a=chunk_kotlin(om,c); t1=time.time(); b=chunk_v68(om,c); t2=time.time()
        print(f'{var} bloco {10+i}: v6.7 {len(a)} tokens {t1-t0:.1f}s · v6.8 {len(b)} tokens {t2-t1:.1f}s · idênticos={a==b} · nativo vivo={lib.kv_live()} pico={lib.kv_peak()/1e6:.1f} MB',flush=True)
