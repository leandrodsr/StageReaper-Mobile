"""v7.3 Fase 1 — voz/melodia: PESTO atual × PESTO calibrado × RMVPE, contra a melodia do karaokê (Kiss, canal 6)
e o sax do Spring (canal 2). Pistas: stem de voz do HTDemucs HD (Kiss) e stem Outros (Spring) — o que o app usa."""
import os, sys, time, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common73 import *
import rmvpe73
TRACKS = {
    'kiss':   dict(stem='kissfull_vocals', beats='kissfull', ref=(KAR, {6})),
    'spring': dict(stem='springfull_other', beats='springfull', ref=(SPR, {2})),
}
def load(name):
    cfg = TRACKS[name]; x22 = np.load(f'{OUT}/{cfg["stem"]}.npy').astype(np.float32); x16 = to16k(x22)
    hz, cf = cached(f'{name}_pesto73', lambda: pesto(x16))
    T = len(hz); m = 69 + 12 * np.log2(np.maximum(hz, 1e-3) / 440)
    bt = beats(cfg['beats']); refq = ref_notes(*cfg['ref'])
    off = align_offset(refq, bt, m, cf > 0.5)
    ref = place(refq, bt, off); g = ref_frames(ref, T)
    return dict(x16=x16, hz=hz, cf=cf, T=T, ref=ref, g=g, off=off)
if __name__ == '__main__':
    for name in sys.argv[1:] or ['kiss', 'spring']:
        D = load(name); print(f'== {name}: {len(D["ref"])} notas no gabarito, deslocamento {D["off"][:3]}, {D["T"]/100:.0f} s')
        base = f0notes(D['hz'], D['cf'])
        pr = note_metrics(base, D['ref']); prc = note_metrics(base, D['ref'], chroma=True); fm = frame_metrics(base, D['g'], D['T'])
        print(f'PESTO atual: {len(base)} notas · nota P {pr[0]:.3f} R {pr[1]:.3f} F1 {pr[2]:.3f} · classe F1 {prc[2]:.3f} · '
              f'quadros RPA {fm[0]:.3f} RCA {fm[1]:.3f} VR {fm[2]:.3f} VFA {fm[3]:.3f}')
