"""v7.4 — grade do Nothing Ever Dies: .beatmap fixo (142,9 BPM, como o app travou) × Beat This! cru × refinado."""
import sys, numpy as np
sys.path.insert(0, '/home/claude/bench/scripts'); sys.path.insert(0, '.')
from common import onsets as nat_onsets, sess, adtof_spec, adtof_peaks
import refine74 as R
song = sys.argv[1] if len(sys.argv) > 1 else 'ned'
OUT = '/home/claude/bench/out'
bt = np.load(f'{OUT}/{song}_btbeats.npy')
on = nat_onsets(np.load(f'{OUT}/{song}_drums.npy').astype(np.float32).ravel(), 2.0)   # detector do app (stem bateria)
ref, info = R.refine(bt)
st0, cv0 = R.stable(bt); st1, cv1 = R.stable(ref)
P = R.dominant_period(ref)
print(f'{song}: Beat This! {len(bt)} batidas, estável={st0} (cv {cv0:.3f}) → refinado {len(ref)} batidas, estável={st1} (cv {cv1:.3f}), '
      f'{60 / P:.2f} BPM; {info}')
errs = {'Beat This! cru': R.fit_error(on, bt), 'Beat This! refinado': R.fit_error(on, ref)}
for bpm in (142.857, 146.0):
    g = ref[0] + np.arange(-50, 2000) * 60 / bpm; g = g[g > 0]
    errs[f'grade fixa {bpm:.1f} BPM'] = R.fit_error(on, g)
for k, v in errs.items(): print(f'  erro de encaixe {k:24s} {v:.3f}')
# deriva: onde cai o Tempo 1 de cada compasso da grade fixa 142,9 em relação à refinada (em batidas)
g = ref[0] + np.arange(len(ref)) * 60 / 142.857
for t in (30, 90, 150, 220, 280):
    i = np.searchsorted(ref, t); j = np.searchsorted(g, t)
    if i < len(ref) and j < len(g): print(f'  t={t:3d}s  grade fixa 142,9 atrasada {j - i:+d} batidas em relação à real')
# compasso composto com os ataques do ADTOF
x = np.load(f'{OUT}/{song}_drums44.npy').astype(np.float32).ravel()
A = sess('adtof_frame_rnn').run(None, {'spec': adtof_spec(x)[None, :, :, None]})[0][0]
hits = [t for t, k, v in adtof_peaks(A)]
sec, nb = R.compound_bars(ref, hits)
print(f'  compassos compostos (de {nb}):', [(a + 1, b + 1, f'{ref[a * 4]:.0f}–{ref[min(len(ref) - 1, (b + 1) * 4)]:.0f} s') for a, b in sec])
np.save(f'{OUT}/{song}_btrefined.npy', ref)
