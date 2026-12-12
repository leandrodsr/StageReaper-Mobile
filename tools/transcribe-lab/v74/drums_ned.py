"""v7.4 — bateria do Nothing Ever Dies: ADTOF na mix completa × ADTOF no stem de bateria (HTDemucs HD) × MuScriptor,
contra a bateria do .mid do site (classes do ADTOF: bumbo, caixa, tons, chimbal, pratos). Arquivos protegidos fora do Git."""
import sys, pickle, numpy as np
sys.path.insert(0, '/home/claude/bench/scripts'); sys.path.insert(0, '.')
from common import sess, adtof_spec, adtof_peaks
import bench74 as B, filters74 as F
CLS = {35: 36, 36: 36, 37: 38, 38: 38, 40: 38, 39: 38, 41: 47, 43: 47, 45: 47, 47: 47, 48: 47, 50: 47,
       42: 42, 44: 42, 46: 42, 49: 49, 51: 49, 52: 49, 53: 49, 55: 49, 57: 49, 59: 49}
def cls(notes): return [(128, CLS.get(n[1], n[1]), n[2], n[2] + 0.01) for n in notes]
ref = B.shift(B.ref_from_mid(sys.argv[1]), -1.24); rd = cls([n for n in ref if n[0] == 128])
s = sess('adtof_frame_rnn')
def adtof(name):
    x = np.load(f'/home/claude/bench/out/{name}.npy').astype(np.float32).ravel()
    A = s.run(None, {'spec': adtof_spec(x)[None, :, :, None]})[0][0]
    return [(128, int(k), float(t), float(t) + 0.01) for t, k, v in adtof_peaks(A)]
mus, _ = pickle.load(open('/home/claude/bench/out/mus_ned_medium_app.pkl', 'rb'))
runs = {'MuScriptor (mix)': cls([tuple(n) for n in mus if n[0] == 128]), 'ADTOF mix completa': adtof('ned_mix44'), 'ADTOF stem bateria': adtof('ned_drums44')}
runs['ADTOF mix + refratária 35 ms'] = F.drum_refractory(runs['ADTOF mix completa'])[0]
for name, est in runs.items():
    h, ne, nr, _ = B.match(est, rd)
    per = {k: round(B.f1(*B.match([n for n in est if n[1] == k], [n for n in rd if n[1] == k])[:3]), 3) for k in (36, 38, 47, 42, 49)}
    print(f'{name:28s} golpes {ne:5d} ref {nr} F1 {B.f1(h, ne, nr):.3f}  por peça (bumbo, caixa, tons, chimbal, pratos) {list(per.values())}')
