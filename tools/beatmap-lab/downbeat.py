"""Gabarito independente do Tempo 1: para cada fase (0..N-1) da lista de batidas, combina bumbo/baixo
(40-150 Hz), troca harmonica (croma) e prato de ataque (3-8 kHz sustentado)."""
import sys
import numpy as np
from scipy import signal
SR = 48000
def main(pcm, ch, beats_path, n=4):
    x = np.fromfile(pcm, dtype=np.int16).astype(np.float32) / 32768.0
    x = x.reshape(-1, ch).mean(axis=1)
    b = np.loadtxt(beats_path, usecols=0).astype(int)
    lo = signal.sosfilt(signal.butter(2, 150, 'low', fs=SR, output='sos'), x)
    hi = signal.sosfilt(signal.butter(2, [3000, 8000], 'band', fs=SR, output='sos'), x)
    # croma por batida
    f, t, Z = signal.stft(x[::4], fs=SR / 4, nperseg=4096, noverlap=4096 - 512)
    mag = np.abs(Z)
    pitch = 12 * np.log2(np.maximum(f, 1) / 440.0) + 69
    sel = (f > 60) & (f < 2000)
    chroma_bins = np.mod(np.round(pitch[sel]), 12).astype(int)
    C = np.zeros((12, mag.shape[1]))
    for k in range(12):
        C[k] = mag[sel][chroma_bins == k].sum(axis=0)
    C /= C.sum(axis=0, keepdims=True) + 1e-9
    tb = b / SR
    feats = []
    for i in range(1, len(b) - 1):
        s0, s1 = b[i], b[i + 1]
        w = int(0.06 * SR)
        lowE = np.sqrt(np.mean(lo[s0:s0 + w] ** 2)) - np.sqrt(np.mean(lo[s0 - w:s0] ** 2))
        hiE = np.sqrt(np.mean(hi[s0:s1] ** 2))
        c_prev = C[:, (t >= tb[i - 1]) & (t < tb[i])].mean(axis=1)
        c_cur = C[:, (t >= tb[i]) & (t < tb[i + 1])].mean(axis=1)
        chg = np.abs(c_cur - c_prev).sum() if np.all(np.isfinite(c_prev)) and np.all(np.isfinite(c_cur)) else 0
        feats.append((i, lowE, hiE, chg))
    F = np.array(feats)
    for j in (1, 2, 3):
        F[:, j] = (F[:, j] - F[:, j].mean()) / (F[:, j].std() + 1e-9)
    res = []
    for ph in range(n):
        m = (F[:, 0].astype(int) % n) == ph
        res.append((ph, F[m, 1].mean(), F[m, 2].mean(), F[m, 3].mean()))
    print(' fase  grave  prato  harmonia  total')
    for ph, a, h, c in res:
        print(f'  {ph}   {a:+.2f}  {h:+.2f}   {c:+.2f}   {a + 0.5*h + c:+.2f}')
    best = max(res, key=lambda r: r[1] + 0.5 * r[2] + r[3])[0]
    print(f'  fase vencedora {best}: primeiro Tempo 1 em {b[best]/SR:.3f}s (batidas: {", ".join(f"{v/SR:.3f}" for v in b[:5])})')
    # por metade (consistencia)
    for half in (0, 1):
        idx = F[:, 0] < len(b) / 2 if half == 0 else F[:, 0] >= len(b) / 2
        sc = []
        for ph in range(n):
            m = idx & ((F[:, 0].astype(int) % n) == ph)
            sc.append(F[m, 1].mean() + 0.5 * F[m, 2].mean() + F[m, 3].mean())
        print(f'  metade {half}: ' + ' '.join(f'{v:+.2f}' for v in sc))
main(sys.argv[1], int(sys.argv[2]), sys.argv[3])
