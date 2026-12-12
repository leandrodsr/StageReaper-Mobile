"""v7.3 Fase 1 — '2 Guitarras: Base + Solo': separar as notas de guitarra do MuScriptor em Base e Solo.
Gabarito: karaokê do Kiss — Solo = canais 7 (Overdriven) + 14 (Distortion lead); Base = 2 + 13 + 4.
Rótulo de cada nota transcrita = canal da nota do gabarito casada (ataque ±100 ms, altura exata)."""
import os, sys, pickle, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common73 import *
SOLO_CH = {7, 14}; BASE_CH = {2, 13, 4}
def load_kiss():
    notes, info = pickle.load(open(f'{OUT}/mus_kissfull_medium_app.pkl', 'rb'))
    gtr = sorted((s, e, k) for p, k, s, e in notes if 24 <= p <= 31)
    bt = beats('kissfull'); ref = []
    for ch in SOLO_CH | BASE_CH:
        for q, d, k in ref_notes(KAR, {ch}):
            t0, t1 = q2t([q - 3.5, q + d - 3.5], bt); ref.append((float(t0), float(t1), k, 'S' if ch in SOLO_CH else 'B'))
    return gtr, sorted(ref)
def label(gtr, ref, tol=0.10):
    starts = np.array([r[0] for r in ref]); lab = []
    for s, e, k in gtr:
        a = np.searchsorted(starts, s - tol); b = np.searchsorted(starts, s + tol); best = None
        for j in range(a, b):
            if ref[j][2] == k and (best is None or abs(ref[j][0] - s) < abs(ref[best][0] - s)): best = j
        lab.append(ref[best][3] if best is not None else None)
    return lab
def split_pitch(gtr, thr):
    return ['S' if k >= thr else 'B' for _, _, k in gtr]
def split_context(gtr, thr, win=2.0, mono_ovl=0.5, dens=0.5):
    """Solo = nota ≥ thr, sem outra nota de guitarra soando junto (linha monofônica) e numa janela de ±win s em que
    pelo menos `dens` das notas também são agudas e monofônicas (trecho de solo, não o riff que encosta no agudo)."""
    n = len(gtr); mono = np.ones(n, bool)
    st = np.array([g[0] for g in gtr]); en = np.array([g[1] for g in gtr])
    for i, (s, e, k) in enumerate(gtr):
        a = np.searchsorted(st, s - 4.0); b = np.searchsorted(st, e)
        for j in range(a, b):
            if j == i: continue
            ov = min(e, en[j]) - max(s, st[j])
            if ov > mono_ovl * min(e - s, en[j] - st[j]): mono[i] = False; break
    hi = np.array([k >= thr for _, _, k in gtr]) & mono
    out = []
    for i, (s, e, k) in enumerate(gtr):
        a = np.searchsorted(st, s - win); b = np.searchsorted(st, s + win)
        frac = hi[a:b].mean() if b > a else 0
        out.append('S' if hi[i] and frac >= dens else 'B')
    return out
def evaluate(lab, pred):
    tp = sum(1 for l, p in zip(lab, pred) if l == 'S' and p == 'S'); fp = sum(1 for l, p in zip(lab, pred) if l == 'B' and p == 'S')
    fn = sum(1 for l, p in zip(lab, pred) if l == 'S' and p == 'B'); tn = sum(1 for l, p in zip(lab, pred) if l == 'B' and p == 'B')
    pr = tp / max(1, tp + fp); rc = tp / max(1, tp + fn); f = 2 * pr * rc / max(1e-9, pr + rc)
    acc = (tp + tn) / max(1, tp + tn + fp + fn)
    return f, pr, rc, acc, sum(p == 'S' for p in pred) / max(1, len(pred))
if __name__ == '__main__':
    gtr, ref = load_kiss(); lab = label(gtr, ref)
    print(f'Kiss: {len(gtr)} notas de guitarra transcritas; casadas {sum(l is not None for l in lab)} (Solo {lab.count("S")}, Base {lab.count("B")})')
    for thr, name in [(62, 'Balanceada'), (59, 'Médio/Agudo'), (65, 'Só Agudos')]:
        f, p, r, a, fs = evaluate(lab, split_pitch(gtr, thr))
        print(f'altura ≥ {thr} ({name}): Solo F1 {f:.3f} P {p:.3f} R {r:.3f} · acerto {a:.3f} · {fs:.1%} das notas viram Solo')
        for win, dens in [(2.0, 0.5), (3.0, 0.5), (3.0, 0.6), (4.0, 0.4)]:
            f, p, r, a, fs = evaluate(lab, split_context(gtr, thr, win, 0.5, dens))
            print(f'   + monofonia + trecho (±{win} s, ≥{dens:.0%}): Solo F1 {f:.3f} P {p:.3f} R {r:.3f} · acerto {a:.3f} · {fs:.1%} Solo')
def split_topline(gtr, thr, gap=3, win=3.0, dens=0.4):
    """Solo = nota ≥ thr que é a voz de cima com folga de `gap` semitons sobre o que soa junto (o solo passa por cima
    do riff), num trecho (±win s) em que pelo menos `dens` das notas são assim."""
    n = len(gtr); st = np.array([g[0] for g in gtr]); en = np.array([g[1] for g in gtr]); top = np.zeros(n, bool)
    for i, (s, e, k) in enumerate(gtr):
        if k < thr: continue
        a = np.searchsorted(st, s - 4.0); b = np.searchsorted(st, e); other = -1
        for j in range(a, b):
            if j != i and min(e, en[j]) - max(s, st[j]) > 0.02: other = max(other, gtr[j][2])
        top[i] = other < 0 or k >= other + gap
    out = []
    for i, (s, e, k) in enumerate(gtr):
        a = np.searchsorted(st, s - win); b = np.searchsorted(st, s + win)
        out.append('S' if top[i] and (top[a:b].mean() if b > a else 0) >= dens else 'B')
    return out
if __name__ == '__main__':
    print('--- voz de cima + trecho')
    for thr in (59, 62, 65):
        for gap, win, dens in [(3, 3.0, 0.3), (3, 3.0, 0.4), (5, 3.0, 0.3), (5, 4.0, 0.25), (7, 3.0, 0.3)]:
            f, p, r, a, fs = evaluate(lab, split_topline(gtr, thr, gap, win, dens))
            print(f'≥{thr} folga {gap} ±{win}s ≥{dens:.0%}: Solo F1 {f:.3f} P {p:.3f} R {r:.3f} · acerto {a:.3f} · {fs:.1%} Solo')
