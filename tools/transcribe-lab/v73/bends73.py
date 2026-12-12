"""v7.3 Fase 1 — Expressão do Solo (bends/vibrato) por YIN no stem de guitarra, contra os pitch bends do karaokê
(canais 2 e 7). Nota de referência "com bend" = pitch wheel ≥ ½ semitom (faixa ±2) durante a nota."""
import os, sys, struct, pickle, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common73 import *
import guitars73
def pw_events(path):
    d = open(path, 'rb').read(); i = 14; out = []; div = struct.unpack('>H', d[12:14])[0]
    while i < len(d) and d[i:i+4] == b'MTrk':
        L = struct.unpack('>I', d[i+4:i+8])[0]; j = i + 8; end = j + L; rs = None; tick = 0
        while j < end:
            v = 0
            while True:
                b = d[j]; j += 1; v = (v << 7) | (b & 0x7f)
                if b < 0x80: break
            tick += v; st = d[j]
            if st == 0xff or st in (0xf0, 0xf7):
                j += 2 if st == 0xff else 1; l = 0
                while True:
                    b = d[j]; j += 1; l = (l << 7) | (b & 0x7f)
                    if b < 0x80: break
                j += l; continue
            if st & 0x80: rs = st; j += 1
            hi = rs & 0xf0; ch = rs & 0x0f
            if hi == 0xe0: out.append((tick / div, ch, (d[j] | (d[j+1] << 7)) - 8192)); j += 2
            elif hi in (0xc0, 0xd0): j += 1
            else: j += 2
        i = end
    return out
def ref_bend_notes():
    bt = beats('kissfull'); ev = pw_events(KAR); res = []
    for ch in (2, 7):
        pts = sorted((q, v) for q, c, v in ev if c == ch)
        for q, d, k in ref_notes(KAR, {ch}):
            vs = [v for qq, v in pts if q - 0.01 <= qq < q + d]
            if vs and max(abs(v) for v in vs) >= 2048:
                t0, t1 = q2t([q - 3.5, q + d - 3.5], bt); res.append((float(t0), float(t1), k, ch))
    return res
def yin(x, sr, fmin=150, fmax=1400, win=1024, hop=110, th=0.15):
    T = (len(x) - win) // hop; f = np.zeros(max(0, T)); c = np.zeros(max(0, T))
    tmin = int(sr / fmax); tmax = int(sr / fmin)
    for t in range(T):
        fr = x[t*hop:t*hop+win]; half = win // 2
        d = np.array([np.sum((fr[:half] - fr[tau:tau+half]) ** 2) for tau in range(tmax + 1)])
        cm = np.ones_like(d); cs = np.cumsum(d[1:]); cm[1:] = d[1:] * np.arange(1, len(d)) / np.maximum(cs, 1e-12)
        cand = np.nonzero(cm[tmin:] < th)[0]
        if len(cand) == 0: continue
        tau = cand[0] + tmin
        while tau + 1 < len(cm) and cm[tau + 1] < cm[tau]: tau += 1
        if 1 <= tau < len(cm) - 1:
            a, b, cc = cm[tau-1], cm[tau], cm[tau+1]; den = a - 2*b + cc
            tt = tau + (0.5 * (a - cc) / den if abs(den) > 1e-12 else 0)
        else: tt = tau
        f[t] = sr / tt; c[t] = 1 - cm[tau]
    return f, c
def expression(cents, hop_s):
    """bend: sobe ≥ 80 cents sobre o início e fica ≥ 60 ms; vibrato: 3–8 Hz, ±20–100 cents, ≥ 2 ciclos."""
    if len(cents) < 6: return None
    base = np.median(cents[:max(2, len(cents) // 5)]); dev = cents - base
    up = dev >= 80
    run = 0; best = 0
    for u in up:
        run = run + 1 if u else 0; best = max(best, run)
    if best * hop_s >= 0.06: return 'bend'
    x = dev - np.mean(dev); zc = np.nonzero(np.diff(np.sign(x)) != 0)[0]
    if len(zc) >= 4:
        per = 2 * np.mean(np.diff(zc)) * hop_s; amp = (np.percentile(x, 90) - np.percentile(x, 10)) / 2
        if 3 <= 1 / max(per, 1e-6) <= 8 and 20 <= amp <= 100: return 'vibrato'
    return None
if __name__ == '__main__':
    gtr, ref = guitars73.load_kiss(); rb = ref_bend_notes()
    print(f'gabarito: {len(rb)} notas com bend (≥ ½ semitom) nos canais 2/7')
    x = np.load(f'{OUT}/kissfull_guitar.npy').astype(np.float32); sr = 22050; hop = 110 / sr
    for thr in (59, 62, 65):
        cand = [g for g in gtr if g[2] >= thr and g[1] - g[0] >= 0.15]
        det = []
        for s, e, k in cand:
            a = int(s * sr); b = int(e * sr)
            f, c = yin(x[a:b], sr)
            ok = (c > 0.8) & (f > 0)
            if ok.sum() < 6: continue
            cents = 1200 * np.log2(f[ok] / (440 * 2 ** ((k - 69) / 12)))
            cents = np.where(cents > 600, cents - 1200, np.where(cents < -600, cents + 1200, cents))
            kind = expression(cents, hop)
            if kind: det.append((s, e, k, kind))
        tpb = sum(1 for s, e, k, kd in det if kd == 'bend' and any(abs(r[0] - s) < 0.15 for r in rb))
        nb = sum(1 for d in det if d[3] == 'bend'); nv = sum(1 for d in det if d[3] == 'vibrato')
        print(f'≥{thr}: {len(cand)} notas candidatas · bends detectados {nb} (certos {tpb}, falsos {nb - tpb}) · '
              f'vibratos {nv} · recall de bend {tpb}/{len(rb)}')
