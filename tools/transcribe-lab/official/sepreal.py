import numpy as np, sys, time, onnxruntime as ort, ctypes as C
sys.path.insert(0,'/home/claude/bench'); import txlib
lib=C.CDLL('/home/claude/bench/libtx_now.so'); P=np.ctypeslib.ndpointer; f32=P(np.float32,flags='C')
lib.tx_job_new.argtypes=[f32,f32,C.c_int,C.c_int]; lib.tx_job_new.restype=C.c_void_p
lib.tx_job_segments.argtypes=[C.c_void_p]; lib.tx_job_prepare.argtypes=[C.c_void_p,C.c_int,f32,f32]
lib.tx_job_consume.argtypes=[C.c_void_p,C.c_int,f32,f32]; lib.tx_job_source44.argtypes=[C.c_void_p,C.c_int,f32,C.c_int]
song,pcm=sys.argv[1],sys.argv[2]
x=np.fromfile(pcm,np.int16).reshape(-1,2).astype(np.float32)/32768
L=txlib.resample(np.ascontiguousarray(x[:,0]),48000,44100); R=txlib.resample(np.ascontiguousarray(x[:,1]),48000,44100); n=min(len(L),len(R))
L=np.ascontiguousarray(L[:n]); R=np.ascontiguousarray(R[:n])
o=ort.SessionOptions(); o.intra_op_num_threads=2; o.enable_cpu_mem_arena=False; o.enable_mem_pattern=False
s=ort.InferenceSession('/home/claude/models/stagereaper_demucs6_hd.onnx',o)
SEG=343980; j=lib.tx_job_new(L,R,n,6); K=lib.tx_job_segments(j)
m=np.zeros(2*SEG,np.float32); sp=np.zeros(4*2048*336,np.float32)
for k in range(K):
    lib.tx_job_prepare(j,k,m,sp)
    so,wo=s.run(['spec_out','wave_out'],{'mix':m.reshape(1,2,SEG),'spec':sp.reshape(1,4,2048,336)})
    lib.tx_job_consume(j,k,np.ascontiguousarray(so).ravel(),np.ascontiguousarray(wo).ravel())
names=['drums','bass','other','vocals','guitar','piano']
for i,nm in enumerate(names):
    b=np.zeros(n+100,np.float32); k=lib.tx_job_source44(j,i,b,n+100); np.save(f'{song}_{nm}44.npy',b[:min(k,n)])
print(song,'ok',flush=True)
