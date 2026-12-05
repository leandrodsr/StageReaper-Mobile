import numpy as np, sys, time, onnxruntime as ort, ctypes as C
sys.path.insert(0, '/home/claude/bench'); import txlib
lib = C.CDLL('/home/claude/bench/libtx_now.so'); P = np.ctypeslib.ndpointer; f32 = P(np.float32, flags='C')
lib.tx_job_new.argtypes = [f32, f32, C.c_int, C.c_int]; lib.tx_job_new.restype = C.c_void_p
lib.tx_job_segments.argtypes = [C.c_void_p]; lib.tx_job_prepare.argtypes = [C.c_void_p, C.c_int, f32, f32]
lib.tx_job_consume.argtypes = [C.c_void_p, C.c_int, f32, f32]; lib.tx_job_source44.argtypes = [C.c_void_p, C.c_int, f32, C.c_int]
song, kit = sys.argv[1], sys.argv[2]
pre = '/home/claude/bench/' + ('hd_' if song == 'kiss' else 'spring_')
d = np.fromfile(f'{song}_{kit}.f32', np.float32)
rest22 = sum(np.fromfile(pre + s + '.f32', np.float32) for s in ['bass', 'other', 'vocals', 'guitar', 'piano'])
rest = txlib.resample(rest22, 22050, 44100)
orig = txlib.resample(np.fromfile(pre + 'drums.f32', np.float32), 22050, 44100)
d *= orig.std() / d.std()
n = min(len(d), len(rest)); d = d[:n].copy(); mix = (d + rest[:n]).astype(np.float32); R = mix.copy()
np.save(f'{song}_{kit}_clean.npy', d)
o = ort.SessionOptions(); o.intra_op_num_threads = 2; o.enable_cpu_mem_arena = False; o.enable_mem_pattern = False
s = ort.InferenceSession('/home/claude/models/stagereaper_demucs6_hd.onnx', o)
SEG = 343980; j = lib.tx_job_new(mix, R, n, 6); K = lib.tx_job_segments(j)
m = np.zeros(2 * SEG, np.float32); sp = np.zeros(4 * 2048 * 336, np.float32); t0 = time.time()
for k in range(K):
    lib.tx_job_prepare(j, k, m, sp)
    so, wo = s.run(['spec_out', 'wave_out'], {'mix': m.reshape(1, 2, SEG), 'spec': sp.reshape(1, 4, 2048, 336)})
    lib.tx_job_consume(j, k, np.ascontiguousarray(so).ravel(), np.ascontiguousarray(wo).ravel())
buf = np.zeros(n + 100, np.float32); L = lib.tx_job_source44(j, 0, buf, n + 100); buf = buf[:min(L, n)]
np.save(f'{song}_{kit}_stem.npy', buf); np.save(f'{song}_{kit}_mix.npy', mix)
print(song, kit, 'janelas', K, round(time.time() - t0), 's corr stem/limpo', round(float(np.corrcoef(buf, d[:len(buf)])[0, 1]), 3), flush=True)
