import sys, numpy as np
sys.path.insert(0, '/home/claude/bench/scripts'); sys.path.insert(0, '.')
from common import onsets as nat_onsets
import refine74 as R, skew74 as S
song = S.song
on = nat_onsets(np.load(f'{S.OUT}/{song}_drums.npy').astype(np.float32).ravel(), 2.0)
x = np.load(f'{S.OUT}/{song}_drums44.npy').astype(np.float32).ravel()
N, H = 512, 64; w = np.hanning(N).astype(np.float32); nfr = (len(x) - N) // H
idx = np.arange(N)[None, :] + H * np.arange(nfr)[:, None]
mag = np.abs(np.fft.rfft(x[idx] * w, axis=1)); flux = np.maximum(np.diff(np.log1p(100 * mag), axis=0), 0).sum(1)
ft = (np.arange(1, nfr) * H + N / 2) / 44100.0
pk = ft[[i for i in range(2, len(flux) - 2) if flux[i] == flux[i - 2:i + 3].max() and flux[i] > np.percentile(flux, 90)]]
d = S.pair_diffs(pk, on, 0.04); print(f'  detector de ataques do app × fluxo físico: {S.thirds(d, S.dur)}')
bt = np.load(f'{S.OUT}/{song}_btbeats.npy')
for lat in (0.0, 0.01, 0.02):
    r, _ = R.refine(bt, lat)
    print(f'  refinado latência {lat*1000:.0f} ms: erro (ataques do app) {R.fit_error(on, r):.3f} | erro (fluxo físico) {R.fit_error(pk, r):.3f}')
print(f'  cru: erro (app) {R.fit_error(on, bt):.3f} | (físico) {R.fit_error(pk, bt):.3f}')
