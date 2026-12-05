"""Pico de RAM por etapa e perfil, cada etapa em processo próprio. Mede o acréscimo de RSS acima do processo já com
a entrada carregada (o que o app aloca: sessão ORT + ativações + buffers nativos). Front-ends em C++ como no app."""
import sys, resource, numpy as np, onnxruntime as ort, ctypes as C
sys.path.insert(0,'/home/claude/bench')
prof, stage = sys.argv[1], sys.argv[2]
CFG={'leve':dict(thr=2,win=8,bpb=1,low=True),'equil':dict(thr=4,win=12,bpb=2,low=True),'hd':dict(thr=6,win=26,bpb=4,low=False)}[prof]
def rss(): return resource.getrusage(resource.RUSAGE_SELF).ru_maxrss/1024
def opts(low):
    o=ort.SessionOptions(); o.intra_op_num_threads=CFG['thr']
    if low: o.enable_cpu_mem_arena=False; o.enable_mem_pattern=False
    return o
lib=C.CDLL('/home/claude/bench/libtx_now.so'); P=np.ctypeslib.ndpointer; f32=P(np.float32,flags='C')
if stage=='sep':
    import txlib
    model={'equil':'/home/claude/models1/stagereaper_demucs4_fast.onnx','hd':'/home/claude/models/stagereaper_demucs6_hd.onnx'}[prof]
    x=np.fromfile('/home/claude/bench/vs.pcm',np.int16).reshape(-1,2)
    L=txlib.resample(np.ascontiguousarray(x[:,0].astype(np.float32)/32768),48000,44100); R=txlib.resample(np.ascontiguousarray(x[:,1].astype(np.float32)/32768),48000,44100)
    del x; n=min(len(L),len(R)); L=np.ascontiguousarray(L[:n]); R=np.ascontiguousarray(R[:n]); S=6 if prof=='hd' else 4
    lib.tx_job_new.argtypes=[f32,f32,C.c_int,C.c_int]; lib.tx_job_new.restype=C.c_void_p
    lib.tx_job_segments.argtypes=[C.c_void_p]; lib.tx_job_prepare.argtypes=[C.c_void_p,C.c_int,f32,f32]; lib.tx_job_consume.argtypes=[C.c_void_p,C.c_int,f32,f32]
    SEG=343980; m=np.zeros(2*SEG,np.float32); sp=np.zeros(4*2048*336,np.float32); base=rss()
    s=ort.InferenceSession(model,opts(True)); j=lib.tx_job_new(L,R,n,S); K=lib.tx_job_segments(j)
    for k in range(min(K,4)):
        lib.tx_job_prepare(j,k,m,sp); so,wo=s.run(['spec_out','wave_out'],{'mix':m.reshape(1,2,SEG),'spec':sp.reshape(1,4,2048,336)})
        lib.tx_job_consume(j,k,np.ascontiguousarray(so).ravel(),np.ascontiguousarray(wo).ravel())
elif stage=='bp':
    import bp as BP
    xs=np.fromfile('/home/claude/bench/hd_guitar.f32',np.float32); xx=np.concatenate([np.zeros(BP.OLAP_LEN//2,np.float32),xs])
    base=rss(); s=ort.InferenceSession(BP.MODEL,opts(CFG['low']))
    out=np.zeros((len(xx)//BP.WIN_HOP+2)*172*88*2,np.float32)  # note+onset do app
    for i in range(0,len(xx),BP.WIN_HOP*CFG['bpb']):
        b=[np.pad(xx[a:a+BP.NS],(0,max(0,BP.NS-len(xx[a:a+BP.NS])))) for a in range(i,min(len(xx),i+BP.WIN_HOP*CFG['bpb']),BP.WIN_HOP)]
        s.run(None,{'serving_default_input_2:0':np.stack(b)[:,:,None]})
elif stage=='adtof':
    x=np.ascontiguousarray(np.load('/home/claude/bench/ref2/kiss_drums44.npy'))
    lib.tx_adtof_spec.argtypes=[f32,C.c_int,f32,C.c_int]; base=rss()
    spec=np.zeros(30000*84,np.float32); T=lib.tx_adtof_spec(x,len(x),spec,30000); S=spec[:T*84].reshape(T,84)
    s=ort.InferenceSession('/home/claude/models3/adtof_frame_rnn.onnx',opts(CFG['low'])); core=CFG['win']*100; act=np.zeros((T,5),np.float32)
    for c0 in range(0,T,core):
        a=max(0,c0-200); b=min(T,c0+core+208); act[c0:min(T,c0+core)]=s.run(None,{'spec':S[None,a:b,:,None]})[0][0][c0-a:c0-a+min(core,T-c0)]
elif stage=='pesto':
    import txlib
    x=txlib.resample(np.fromfile('/home/claude/bench/hd_vocals.f32',np.float32),22050,16000); base=rss()
    s=ort.InferenceSession('/home/claude/models4/pesto.onnx',opts(CFG['low'])); step=CFG['win']*100; T=len(x)//160+1
    for f in range(0,T,step):
        a=max(0,f-100); b=min(T,f+step+100); s.run(None,{'audio':x[a*160:b*160][None]})
elif stage=='hpss':
    xs=np.fromfile('/home/claude/bench/hd_guitar.f32',np.float32); h=np.zeros(len(xs),np.float32); base=rss()
    lib.tx_hpss.argtypes=[f32,C.c_int,f32]; lib.tx_hpss(xs,len(xs),h)
print('%s %s acréscimo %.0f MB'%(prof,stage,rss()-base))
