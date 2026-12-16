"""v7.4 — 'Outros' pelo Basic Pitch × o que o MuScriptor já entrega (Nothing Ever Dies). Conta notas redundantes
(mesma altura e ataque a ±50 ms de uma nota do MuScriptor) e o que sobra de único que bate com o .mid do site."""
import sys, os, pickle, numpy as np, ctypes as C
sys.path.insert(0, '/home/claude/bench/v65'); sys.path.insert(0, '..'); sys.path.insert(0, '/home/claude/bench/scripts'); sys.path.insert(0, '.')
os.environ['BP_MODEL'] = '/home/claude/models/nmp.onnx'
import bp as BP, bench74 as B
L = C.CDLL('/home/claude/bench/libtx65.so'); P = np.ctypeslib.ndpointer; f32 = P(np.float32, flags='C')
L.tx_bp_notes_mode.argtypes = [f32, f32, C.c_int, C.c_float, C.c_float, C.c_int, C.c_int, C.c_int, C.c_int, f32, C.c_int]
x = np.load('/home/claude/bench/out/ned_other.npy').astype(np.float32).ravel()
res, _ = BP.run_bp(x); n = res['note'].shape[0]; out = np.zeros(800000, np.float32)
k = L.tx_bp_notes_mode(np.ascontiguousarray(res['note'], np.float32), np.ascontiguousarray(res['onset'], np.float32), n, .5, .3, 6, 21, 108, 0, out, 200000)
bp = [(90, int(m), float(s), float(e)) for s, e, m, a in out[:4 * k].reshape(-1, 4)]
mus, _ = pickle.load(open('/home/claude/bench/out/mus_ned_medium_app.pkl', 'rb'))
mu = [tuple(n) for n in mus if n[0] != 128]
ref = B.shift(B.ref_from_mid(sys.argv[1]), -1.24); refp = [n for n in ref if n[0] != 128]
def keyed(ns): return [(0, n[1], n[2], n[3]) for n in ns]
_, _, _, used_mu = B.match(keyed(mu), keyed(bp))          # índices de bp casados com notas do MuScriptor
red = len(used_mu)
uniq = [n for i, n in enumerate(bp) if i not in used_mu]
h_all = B.match(keyed(bp), keyed(refp))[0]; h_uniq = B.match(keyed(uniq), keyed(refp))[0]; h_mu = B.match(keyed(mu), keyed(refp))[0]
mu_plus = mu + uniq
h_union = B.match(keyed(mu_plus), keyed(refp))[0]
print(f'Basic Pitch "Outros": {len(bp)} notas; {red} ({100*red/len(bp):.0f}%) repetem nota do MuScriptor; únicas {len(uniq)}')
print(f'  batem com o .mid do site: todas {h_all} | únicas {h_uniq} ({100*h_uniq/max(1,len(uniq)):.0f}% de precisão)')
print(f'  MuScriptor sozinho: precisão {h_mu/len(mu):.3f}; MuScriptor + únicas do BP: precisão {h_union/len(mu_plus):.3f}, '
      f'revocação {h_mu/len(refp):.3f} → {h_union/len(refp):.3f}')
