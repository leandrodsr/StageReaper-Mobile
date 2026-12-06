import numpy as np, ctypes as C, os, onnxruntime as ort
B='/home/claude/bench'; M='/home/claude/models'
lib=C.CDLL(B+'/libtx.so'); P=np.ctypeslib.ndpointer; f32=P(np.float32,flags='C')
lib.tx_resample.argtypes=[f32,C.c_int,C.c_int,C.c_int,f32,C.c_int]
lib.tx_job_new.argtypes=[f32,f32,C.c_int,C.c_int]; lib.tx_job_new.restype=C.c_void_p
lib.tx_job_segments.argtypes=[C.c_void_p]; lib.tx_job_prepare.argtypes=[C.c_void_p,C.c_int,f32,f32]
lib.tx_job_consume.argtypes=[C.c_void_p,C.c_int,f32,f32]
lib.tx_job_source.argtypes=[C.c_void_p,C.c_int,f32,C.c_int]; lib.tx_job_source44.argtypes=[C.c_void_p,C.c_int,f32,C.c_int]
lib.tx_job_free.argtypes=[C.c_void_p]
lib.tx_btmel.argtypes=[f32,C.c_int,f32,C.c_int]
lib.tx_adtof_spec.argtypes=[f32,C.c_int,f32,C.c_int]
lib.tx_adtof_peaks.argtypes=[f32,C.c_int,C.c_float,f32,C.c_int]
lib.tx_mumel.argtypes=[f32,C.c_int,f32]
lib.tx_onsets.argtypes=[f32,C.c_int,C.c_float,f32,C.c_int]
SONGS=['kiss','spring','vila']
def sess(name,threads=2):
    o=ort.SessionOptions(); o.intra_op_num_threads=threads; o.enable_cpu_mem_arena=False; o.enable_mem_pattern=False
    return ort.InferenceSession(f'{M}/{name}.onnx',o)
def resample(x,i,o):
    x=np.ascontiguousarray(x,np.float32); out=np.zeros(int(len(x)*o/i)+64,np.float32)
    k=lib.tx_resample(x,len(x),i,o,out,len(out)); return out[:k]
def pcm(song):
    return np.fromfile(f'{B}/clips/{song}_clip.pcm',np.int16).reshape(-1,2).astype(np.float32)/32768
def btmel(x22):
    x22=np.ascontiguousarray(x22,np.float32); out=np.zeros((len(x22)//441+10)*128,np.float32)
    fr=lib.tx_btmel(x22,len(x22),out,len(out)); return out[:fr*128].reshape(fr,128)
def adtof_spec(x44):
    x44=np.ascontiguousarray(x44,np.float32); mf=len(x44)//441+10; out=np.zeros(mf*84,np.float32)
    fr=lib.tx_adtof_spec(x44,len(x44),out,mf); return out[:fr*84].reshape(fr,84)
def adtof_peaks(act,sens=1.0):
    a=np.ascontiguousarray(act,np.float32); out=np.zeros(300000,np.float32)
    k=lib.tx_adtof_peaks(a,a.shape[0],sens,out,100000); return out[:3*k].reshape(-1,3)
def mumel(x16):
    x16=np.ascontiguousarray(x16,np.float32); out=np.zeros(600*512,np.float32)
    fr=lib.tx_mumel(x16,len(x16),out); return out[:fr*512].reshape(fr,512)
def onsets(x22,k=2.0):
    x=np.ascontiguousarray(x22,np.float32); out=np.zeros(20000,np.float32); n=lib.tx_onsets(x,len(x),k,out,20000); return out[:min(n,20000)]
