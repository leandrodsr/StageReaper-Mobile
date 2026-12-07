# v7.1 bancada: HTDemucs HD (Release models-v1) pela mesma cadeia C++ do app → stems 22,05 kHz em kiss/<nome>.f32
import numpy as np, sys, ctypes as C, onnxruntime as ort
import os; sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..')); os.environ.setdefault('TXLIB', os.path.join(os.path.dirname(__file__), '..', 'build', 'libtx.so'))
import txlib
lib=C.CDLL(os.environ['TXLIB']); P=np.ctypeslib.ndpointer; f32=P(np.float32,flags='C')
lib.tx_job_new.argtypes=[f32,f32,C.c_int,C.c_int]; lib.tx_job_new.restype=C.c_void_p
lib.tx_job_segments.argtypes=[C.c_void_p]; lib.tx_job_prepare.argtypes=[C.c_void_p,C.c_int,f32,f32]
lib.tx_job_consume.argtypes=[C.c_void_p,C.c_int,f32,f32]; lib.tx_job_source.argtypes=[C.c_void_p,C.c_int,f32,C.c_int]
x=np.fromfile(os.environ.get('VS_PCM','kiss/vs48.pcm'),np.int16).reshape(-1,2).astype(np.float32)/32768
L=txlib.resample(np.ascontiguousarray(x[:,0]),48000,44100); R=txlib.resample(np.ascontiguousarray(x[:,1]),48000,44100); n=min(len(L),len(R))
L=np.ascontiguousarray(L[:n]); R=np.ascontiguousarray(R[:n])
o=ort.SessionOptions(); o.intra_op_num_threads=2
s=ort.InferenceSession(os.environ.get('HD_MODEL','stagereaper_demucs6_hd.onnx'),o)
SEG=343980; j=lib.tx_job_new(L,R,n,6); K=lib.tx_job_segments(j)
m=np.zeros(2*SEG,np.float32); sp=np.zeros(4*2048*336,np.float32)
for k in range(K):
    lib.tx_job_prepare(j,k,m,sp)
    so,wo=s.run(['spec_out','wave_out'],{'mix':m.reshape(1,2,SEG),'spec':sp.reshape(1,4,2048,336)})
    lib.tx_job_consume(j,k,np.ascontiguousarray(so).ravel(),np.ascontiguousarray(wo).ravel())
    print(k,K,flush=True)
for i,nm in enumerate(['drums','bass','other','vocals','guitar','piano']):
    N=n//2+1000; b=np.zeros(N,np.float32); k=lib.tx_job_source(j,i,b,N); b[:min(k,N)].tofile(f'kiss/{nm}.f32')
print('ok',flush=True)
