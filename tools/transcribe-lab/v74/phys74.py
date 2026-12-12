"""v7.4 — referência física de ataque: fluxo espectral de alta resolução (janela 512, salto 64 a 44,1 kHz, quadro
CENTRADO) no stem de bateria; cada golpe do ADTOF/MuScriptor é casado com o pico de fluxo mais próximo a ±40 ms."""
import sys, pickle, numpy as np
sys.path.insert(0, '/home/claude/bench/scripts'); sys.path.insert(0, '.')
import skew74 as S
song = S.song
x = np.load(f'{S.OUT}/{song}_drums44.npy').astype(np.float32).ravel()
N, H = 512, 64
w = np.hanning(N).astype(np.float32)
nfr = (len(x) - N) // H
idx = np.arange(N)[None, :] + H * np.arange(nfr)[:, None]
mag = np.abs(np.fft.rfft(x[idx] * w, axis=1))
flux = np.maximum(np.diff(np.log1p(100 * mag), axis=0), 0).sum(1)
ft = (np.arange(1, nfr) * H + N / 2) / 44100.0
pk = [i for i in range(2, len(flux) - 2) if flux[i] == flux[i - 2:i + 3].max() and flux[i] > np.percentile(flux, 90)]
peaks = ft[pk]
kick, snare = S.kick, S.snare
d = S.pair_diffs(peaks, kick + snare, 0.04); print(f'  ADTOF × fluxo físico      : {S.thirds(d, S.dur)}')
mus, _ = pickle.load(open(f'{S.OUT}/mus_{song}_medium_app.pkl', 'rb'))
md = [n[2] for n in mus if n[0] == 128 and n[1] in (35, 36, 38, 40)]
d = S.pair_diffs(peaks, md, 0.04); print(f'  MuScriptor × fluxo físico : {S.thirds(d, S.dur)}')
import os
bt = np.load(f'{S.OUT}/{song}_btbeats.npy') if os.path.exists(f'{S.OUT}/{song}_btbeats.npy') else None
if bt is not None:
    d = S.pair_diffs(peaks, bt, 0.04); print(f'  Beat This! × fluxo físico : {S.thirds(d, S.dur)}')
