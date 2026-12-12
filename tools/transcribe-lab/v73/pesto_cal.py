"""v7.3 — PESTO calibrado: passa-banda 85–1100 Hz, gate de confiança, gate de energia, anti-pulo de oitava, fusão de
vibrato. Cada etapa isolada e combinada, nos dois gabaritos."""
import os, sys, itertools, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common73 import *
from scipy.signal import butter, sosfiltfilt
import voice73
def bandpass(x16, lo=85, hi=1100):
    sos = butter(2, [lo, hi], btype='band', fs=16000, output='sos'); return sosfiltfilt(sos, x16).astype(np.float32)
def rms_db(x16, T):
    out = np.full(T, -120.0)
    for t in range(T):
        a = max(0, t * 160 - 160); b = min(len(x16), t * 160 + 320)
        if b > a: out[t] = 10 * np.log10(np.mean(x16[a:b] ** 2) + 1e-12)
    return out
def anti_octave(m, v, max_frames=18):
    """Trechos curtos (< 180 ms) a ~±12 semitons da linha (mediana de 1 s) voltam para a oitava da linha."""
    out = m.copy(); idx = np.nonzero(v)[0]
    if len(idx) == 0: return out
    vm = m[idx]; dev = np.zeros(len(m))
    for k, i in enumerate(idx):
        a = np.searchsorted(idx, i - 50); b = np.searchsorted(idx, i + 50)
        dev[i] = m[i] - np.median(vm[a:b])
    jump = v & (np.abs(np.abs(dev) - 12) < 1.5)
    t = 0; T = len(m)
    while t < T:
        if not jump[t]: t += 1; continue
        u = t
        while u < T and jump[u]: u += 1
        if u - t < max_frames: out[t:u] -= 12 * np.sign(dev[t:u])
        t = u
    return out
def vib_merge(notes, min_s=0.09, semis=1):
    """Fragmentos < 90 ms colados (≤ 30 ms) a uma vizinha a ±1 semitom viram parte dela (vibrato picotado)."""
    n = [list(x) for x in sorted(notes)]; changed = True
    while changed:
        changed = False
        for i, (t0, t1, k) in enumerate(n):
            if t1 - t0 >= min_s: continue
            cand = []
            if i > 0 and t0 - n[i-1][1] <= 0.03 and abs(n[i-1][2] - k) <= semis: cand.append(i - 1)
            if i + 1 < len(n) and n[i+1][0] - t1 <= 0.03 and abs(n[i+1][2] - k) <= semis: cand.append(i + 1)
            if not cand: continue
            j = max(cand, key=lambda c: n[c][1] - n[c][0])
            n[j][0] = min(n[j][0], t0); n[j][1] = max(n[j][1], t1); del n[i]; changed = True; break
    return [tuple(x) for x in n]
def run(D, hz, cf, thr=0.4, edb=None, anti=False, vib=False, mind=0.12, en=None):
    m = 69 + 12 * np.log2(np.maximum(hz, 1e-3) / 440); c = cf.copy()
    if edb is not None: c = np.where(en > edb, c, 0.0)
    if anti:
        m = anti_octave(m, c > thr); hz = 440 * 2 ** ((m - 69) / 12)
    ns = f0notes(hz, c, thr=thr, mind=(0.09 if vib else mind))
    if vib: ns = [x for x in vib_merge(ns) if x[1] - x[0] >= mind]
    return ns
def score(D, ns):
    pr = note_metrics(ns, D['ref']); fm = frame_metrics(ns, D['g'], D['T'])
    return pr[2], pr[0], pr[1], fm[0], fm[3], len(ns)
if __name__ == '__main__':
    R = {}
    for name in ['kiss', 'spring']:
        D = voice73.load(name)
        hzb, cfb = cached(f'{name}_pesto73_bp', lambda: pesto(bandpass(D['x16'])))
        en = rms_db(D['x16'], D['T'])
        R[name] = (D, en, hzb, cfb)
    rows = []
    for bp, thr, edb, anti, vib in itertools.product([0, 1], [0.4, 0.5, 0.6, 0.72, 0.8], [None, -45, -40, -36, -30], [0, 1], [0, 1]):
        out = []
        for name in ['kiss', 'spring']:
            D, en, hzb, cfb = R[name]
            hz, cf = (hzb, cfb) if bp else (D['hz'], D['cf'])
            out.append(score(D, run(D, hz, cf, thr, edb, anti, vib, en=en)))
        rows.append(((bp, thr, edb, anti, vib), out))
    base = [r for r in rows if r[0] == (0, 0.4, None, 0, 0)][0]
    print('BASE', base)
    def fmt(r):
        k, o = r
        return f'bp={k[0]} conf={k[1]} energia={k[2]} anti8={k[3]} vib={k[4]} | Kiss F1 {o[0][0]:.3f} (P {o[0][1]:.3f} R {o[0][2]:.3f}) RPA {o[0][3]:.3f} VFA {o[0][4]:.3f} n={o[0][5]} | Spring F1 {o[1][0]:.3f} (P {o[1][1]:.3f} R {o[1][2]:.3f}) RPA {o[1][3]:.3f} n={o[1][5]}'
    print('--- pedido do usuário (bp + conf 0.72 + −36 dB + anti8 + vib):')
    print(fmt([r for r in rows if r[0] == (1, 0.72, -36, 1, 1)][0]))
    print('--- cada etapa isolada:')
    for k in [(1,0.4,None,0,0),(0,0.72,None,0,0),(0,0.4,-36,0,0),(0,0.4,None,1,0),(0,0.4,None,0,1)]:
        print(fmt([r for r in rows if r[0] == k][0]))
    print('--- top 12 pela soma de F1 (sem piorar nenhum):')
    ok = [r for r in rows if r[1][0][0] >= base[1][0][0] - 1e-9 and r[1][1][0] >= base[1][1][0] - 1e-9]
    for r in sorted(ok, key=lambda r: -(r[1][0][0] + r[1][1][0]))[:12]: print(fmt(r))
