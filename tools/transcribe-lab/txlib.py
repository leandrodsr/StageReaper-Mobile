import ctypes as C, numpy as np
lib = C.CDLL(__import__('os').environ.get('TXLIB', __import__('os').path.join(__import__('os').path.dirname(__file__), 'build', 'libtx.so')))
P = np.ctypeslib.ndpointer
f32 = P(np.float32, flags='C'); f64 = P(np.float64, flags='C'); i32 = P(np.int32, flags='C')
lib.tx_bp_notes.argtypes=[f32,f32,C.c_int,C.c_float,C.c_float,C.c_int,C.c_int,C.c_int,f32,C.c_int]
lib.tx_chords.argtypes=[f32,C.c_int,f64,C.c_int,i32,i32]
lib.tx_drums.argtypes=[f32,C.c_int,C.c_int,f32,C.c_int]
lib.tx_align.argtypes=[f32,C.c_int,f32,C.c_int,C.c_double,P(np.float64)]; lib.tx_align.restype=C.c_double
lib.tx_resample.argtypes=[f32,C.c_int,C.c_int,C.c_int,f32,C.c_int]
lib.tx_spec.argtypes=[f32,f32,f32]; lib.tx_ispec.argtypes=[f32,f32,f32]
lib.tx_job_new.argtypes=[f32,f32,C.c_int,C.c_int]; lib.tx_job_new.restype=C.c_void_p
lib.tx_job_segments.argtypes=[C.c_void_p]; lib.tx_job_prepare.argtypes=[C.c_void_p,C.c_int,f32,f32]
lib.tx_job_consume.argtypes=[C.c_void_p,C.c_int,f32,f32]; lib.tx_job_source.argtypes=[C.c_void_p,C.c_int,f32,C.c_int]
lib.tx_job_free.argtypes=[C.c_void_p]
def bp_notes(res, onT=0.5, frT=0.3, ml=11, lo=0, hi=127):
    n=res['note'].shape[0]; out=np.zeros(200000*4,np.float32)
    k=lib.tx_bp_notes(np.ascontiguousarray(res['note'],np.float32),np.ascontiguousarray(res['onset'],np.float32),n,onT,frT,ml,lo,hi,out,200000)
    return out[:4*k].reshape(-1,4)
def chords(note, beats):
    nb=len(beats); r=np.zeros(nb,np.int32); q=np.zeros(nb,np.int32)
    lib.tx_chords(np.ascontiguousarray(note,np.float32),note.shape[0],np.ascontiguousarray(beats,np.float64),nb,r,q); return r,q
def drums(x, iso=0):
    out=np.zeros(300000,np.float32); k=lib.tx_drums(np.ascontiguousarray(x,np.float32),len(x),iso,out,100000); return out[:3*k].reshape(-1,3)
def align(a,b,lag=3.0):
    c=np.zeros(1); v=lib.tx_align(np.ascontiguousarray(a,np.float32),len(a),np.ascontiguousarray(b,np.float32),len(b),lag,c); return v,c[0]
def resample(x,i,o):
    out=np.zeros(int(len(x)*o/i)+10,np.float32); k=lib.tx_resample(np.ascontiguousarray(x,np.float32),len(x),i,o,out,len(out)); return out[:k]
SEG=343980
def spec(l,r):
    out=np.zeros(4*2048*336,np.float32); lib.tx_spec(np.ascontiguousarray(l,np.float32),np.ascontiguousarray(r,np.float32),out); return out.reshape(4,2048,336)
def ispec(re,im):
    out=np.zeros(SEG,np.float32); lib.tx_ispec(np.ascontiguousarray(re,np.float32),np.ascontiguousarray(im,np.float32),out); return out
