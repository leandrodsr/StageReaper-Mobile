"""v7.3 — o caminho C++ do app reproduz a bancada: anti-oitava, passa-banda e RMVPE (mel + decodificação)."""
import os, sys, ctypes as C, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common73 import *
import voice73, pesto_cal as pc, rmvpe73
f32 = np.ctypeslib.ndpointer(np.float32, flags='C')
lib.tx_f0notes2.argtypes = [f32, f32, C.c_int, C.c_float, C.c_int, C.c_int, C.c_float, C.c_float, C.c_int, C.c_float, C.c_int, C.c_int, f32, C.c_int]
lib.tx_bandpass.argtypes = [f32, C.c_int, C.c_int, C.c_float, C.c_float, f32]
lib.tx_rmvpe_mel.argtypes = [f32, C.c_int, f32, C.c_int]
lib.tx_rmvpe_decode.argtypes = [f32, C.c_int, f32, f32]
def cpp_notes(hz, cf, thr=0.4, anti=0):
    out = np.zeros(80000, np.float32)
    k = lib.tx_f0notes2(np.ascontiguousarray(hz, np.float32), np.ascontiguousarray(cf, np.float32), len(hz), thr, 40, 84, 0.12, 0.08, 15, 6.0, 0, anti, out, 20000)
    return [(float(out[4*i]), float(out[4*i+1]), int(out[4*i+2])) for i in range(k)]
def cpp_bp(x):
    y = np.zeros_like(x); lib.tx_bandpass(np.ascontiguousarray(x, np.float32), len(x), 16000, 85.0, 1100.0, y); return y
def cpp_rmvpe(x16, path='/home/claude/models5/rmvpe.onnx'):
    T = len(x16) // 160 + 1; buf = np.zeros(128 * (T + 2), np.float32)
    T = lib.tx_rmvpe_mel(np.ascontiguousarray(x16, np.float32), len(x16), buf, len(buf)); M = buf[:128 * T].reshape(128, T)
    s = rmvpe73._s.get(path) or rmvpe73.ort.InferenceSession(path); rmvpe73._s[path] = s
    sal = np.zeros((T, 360), np.float32); step = 1500; ov = 50
    for a in range(0, T, step):
        a0 = max(0, a - ov); b0 = min(T, a + step + ov); m = M[:, a0:b0][None]; L = m.shape[-1]; pad = (32 - L % 32) % 32
        o = s.run(None, {s.get_inputs()[0].name: np.pad(m, ((0, 0), (0, 0), (0, pad)))})[0][0][:L]
        sal[a:min(T, a + step)] = o[a - a0: a - a0 + min(step, T - a)]
    hz = np.zeros(T, np.float32); cf = np.zeros(T, np.float32); lib.tx_rmvpe_decode(np.ascontiguousarray(sal), T, hz, cf)
    return hz, cf, M
if __name__ == '__main__':
    for name in ['kiss', 'spring']:
        D = voice73.load(name)
        # 1) anti-oitava C++ × Python
        a_py = pc.run(D, D['hz'], D['cf'], anti=True); a_cpp = cpp_notes(D['hz'], D['cf'], anti=18)
        same = sum(1 for x, y in zip(a_py, a_cpp) if abs(x[0]-y[0]) < 0.011 and x[2] == y[2])
        print(f'{name}: anti-oitava Python {len(a_py)} notas, C++ {len(a_cpp)}; iguais {same}')
        # 2) passa-banda C++ (RBJ ida e volta) → PESTO → C++ com anti-oitava
        hzc, cfc = cached(f'{name}_pesto73_bpcpp', lambda: pesto(cpp_bp(D['x16'])))
        for lab, ns in [('PESTO atual', cpp_notes(D['hz'], D['cf'])), ('PESTO calibrado (C++: passa-banda + anti-oitava)', cpp_notes(hzc, cfc, anti=18))]:
            s = pc.score(D, ns); print(f'   {lab:52s} F1 {s[0]:.3f} P {s[1]:.3f} R {s[2]:.3f} RPA {s[3]:.3f} n={s[5]}')
        # 3) RMVPE: mel C++ × Python e f0 final
        hz, cf, M = cpp_rmvpe(D['x16']); Mp = rmvpe73.mel(D['x16'])
        n = min(M.shape[1], Mp.shape[1]); print(f'   RMVPE mel C++ × Python: erro máx {np.abs(M[:, :n] - Mp[:, :n]).max():.2e}')
        hr, cr = cached(f'{name}_rmvpe73', lambda: None); n = min(len(hz), len(hr))
        ok = (cr[:n] > 0.2) & (cf[:n] > 0.2)
        print(f'   RMVPE f0 C++ × Python (quadros sonoros): desvio máx {np.abs(1200*np.log2(hz[:n][ok]/hr[:n][ok])).max():.2f} cents')
        s = pc.score(D, cpp_notes(hz, cf, thr=0.2)); print(f'   {"RMVPE Pro (C++, thr 0,2)":52s} F1 {s[0]:.3f} P {s[1]:.3f} R {s[2]:.3f} RPA {s[3]:.3f} n={s[5]}')
