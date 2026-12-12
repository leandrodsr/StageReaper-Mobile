import os, sys, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common73 import *
import voice73, pesto_cal as pc
for name in ['kiss','spring']:
    D = voice73.load(name); en = pc.rms_db(D['x16'], D['T'])
    hzb, cfb = cached(f'{name}_pesto73_bp', lambda: None)
    def show(lab, ns):
        s = pc.score(D, ns); print(f'{name:6s} {lab:44s} F1 {s[0]:.3f} P {s[1]:.3f} R {s[2]:.3f} RPA {s[3]:.3f} VFA {s[4]:.3f} n={s[5]}')
    show('PESTO atual', pc.run(D, D['hz'], D['cf']))
    show('PESTO + anti-oitava', pc.run(D, D['hz'], D['cf'], anti=True))
    show('PESTO + passa-banda', pc.run(D, hzb, cfb))
    show('PESTO + passa-banda + anti-oitava', pc.run(D, hzb, cfb, anti=True))
    show('PESTO + pb + anti8 + vib', pc.run(D, hzb, cfb, anti=True, vib=True))
    hr, cr = cached(f'{name}_rmvpe73', lambda: None)
    for thr in [0.03, 0.1, 0.2, 0.3, 0.5]:
        show(f'RMVPE thr {thr}', pc.run(D, hr, cr, thr=thr))
        show(f'RMVPE thr {thr} + anti8', pc.run(D, hr, cr, thr=thr, anti=True))
