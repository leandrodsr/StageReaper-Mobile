"""Prototipo: saliencia de tempograma (Fourier por janela) por banda para os candidatos do detector."""
import sys
import numpy as np
from scipy import signal

SR = 48000
HOP = 240
ER = SR / HOP


def load(path, ch):
    x = np.fromfile(path, dtype=np.int16).astype(np.float32) / 32768.0
    return x.reshape(-1, ch).mean(axis=1)


def bands(x):
    out = {}
    specs = {'low': ('low', 150), 'mid': ('band', [250, 1500]), 'high': ('band', [3000, 8000])}
    for k, (t, f) in specs.items():
        sos = signal.butter(2, f, t, fs=SR, output='sos')
        y = signal.sosfilt(sos, x)
        n = len(y) // HOP
        rms = np.sqrt((y[:n * HOP].reshape(n, HOP) ** 2).mean(axis=1) + 1e-12)
        le = np.log1p(25 * rms)
        d = np.maximum(np.diff(le, prepend=le[0]), 0)
        out[k] = d
    return out


def salience(on, bpm, win=12.0, step=6.0):
    W = int(win * ER)
    S = int(step * ER)
    t = np.arange(W) / ER
    grid = np.arange(40, 500, 1.0)
    base = np.exp(-2j * np.pi * np.outer(grid / 60.0, t))
    vals = []
    hann = np.hanning(W)
    for s0 in range(0, len(on) - W, S):
        seg = on[s0:s0 + W]
        if seg.max() <= 1e-6:
            continue
        seg = (seg - seg.mean()) * hann
        ref = np.abs(base @ seg).mean() + 1e-9
        best = 0
        for f in np.linspace(bpm * 0.985, bpm * 1.015, 7):
            v = np.abs(np.sum(seg * np.exp(-2j * np.pi * (f / 60.0) * t)))
            best = max(best, v)
        vals.append(best / ref)
    return float(np.mean(vals)) if vals else 0.0


def main(path, ch, cands):
    x = load(path, ch)
    b = bands(x)
    full = sum(v / (v.max() + 1e-9) for v in b.values())
    print(f'{"bpm":>8} {"full":>6} {"low":>6} {"mid":>6} {"high":>6} | fam(1+2x) hi / full')
    for c in cands:
        r = {k: salience(v, c) for k, v in list(b.items()) + [('full', full)]}
        famh = r['high'] + 0.5 * salience(b['high'], 2 * c)
        famf = r['full'] + 0.5 * salience(full, 2 * c)
        print(f'{c:8.2f} {r["full"]:6.2f} {r["low"]:6.2f} {r["mid"]:6.2f} {r["high"]:6.2f} | {famh:5.2f} / {famf:5.2f}')


if __name__ == '__main__':
    main(sys.argv[1], int(sys.argv[2]), [float(v) for v in sys.argv[3:]])
