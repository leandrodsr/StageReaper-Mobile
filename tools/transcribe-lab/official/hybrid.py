import numpy as np, f0notes
def octave_lock_notes(n, win=2.0):
    """Notas que pulam ≥ 9 semitons acima/abaixo da mediana local (±win s, ponderada por duração) voltam uma oitava."""
    if len(n) == 0: return n
    out = n.copy(); s = n[:, 0]
    for i in range(len(n)):
        sel = (s > s[i] - win) & (s < s[i] + win)
        med = np.median(n[sel, 2]); d = out[i, 2] - med
        if d >= 9: out[i, 2] -= 12
        elif d <= -9: out[i, 2] += 12
    return out
def repitch(n, m, conf, thr, lo, hi, min_frac=0.5):
    """Altura de cada nota do Basic Pitch trocada pela mediana do f0 neural no trecho (se confiante)."""
    out = n.copy()
    for i, (s, e, k, a) in enumerate(n):
        a0 = int(s * 100); b0 = max(a0 + 1, int(e * 100))
        seg = m[a0:b0]; c = conf[a0:b0]; ok = c > thr
        if len(seg) and ok.mean() >= min_frac:
            p = int(round(np.median(seg[ok])))
            if lo <= p <= hi: out[i, 2] = p
    return out
def split_bp_onsets(n, onset, thr=0.3, guard=0.07, frame_times=None):
    """Re-articulação pela própria saída de ataques do Basic Pitch na MESMA altura (picos locais ≥ thr dentro da nota)."""
    import sys; sys.path.insert(0, '/home/claude/bench'); import bp as BP
    ft = BP.frames_to_time(onset.shape[0]) if frame_times is None else frame_times
    out = []
    for s, e, k, a in n:
        col = onset[:, int(k) - 21]; i0 = np.searchsorted(ft, s + guard); i1 = np.searchsorted(ft, e - guard)
        st = s
        for i in range(i0, i1):
            if col[i] >= thr and col[i] >= col[i - 1] and col[i] >= col[i + 1]:
                out.append((st, ft[i], k, a)); st = ft[i]
        out.append((st, e, k, a))
    return np.array(out, np.float32).reshape(-1, 4)
def split_on_grid(n, onset, tq, thr=0.2, guard=0.07, min_q=0.4, grid=0.5, tol=0.08):
    """Como split_bp_onsets, mas só corta em colcheia da grade e com pedaços ≥ min_q semínima."""
    import sys; sys.path.insert(0, '/home/claude/bench'); import bp as BP
    ft = BP.frames_to_time(onset.shape[0]); out = []
    for s, e, k, a in n:
        col = onset[:, int(k) - 21]; i0 = np.searchsorted(ft, s + guard); i1 = np.searchsorted(ft, e - guard)
        st = s; qs = tq(np.array([s]))[0]; qe = tq(np.array([e]))[0]
        for i in range(i0, i1):
            if col[i] >= thr and col[i] >= col[i - 1] and col[i] >= col[i + 1]:
                qi = tq(np.array([ft[i]]))[0]; r = qi / grid
                if abs(r - round(r)) * grid <= tol and qi - tq(np.array([st]))[0] >= min_q and qe - qi >= min_q:
                    out.append((st, ft[i], k, a)); st = ft[i]
        out.append((st, e, k, a))
    return np.array(out, np.float32).reshape(-1, 4)
def local_gate(n, stem44, mix44, ratio=0.1, win=0.5):
    """Remove notas cujo trecho tem energia do stem < ratio × energia do VS completo (vazamento)."""
    keep = []
    for row in n:
        a = int(row[0] * 44100); b = max(a + 441, int(min(row[1], row[0] + win) * 44100))
        rs = np.sqrt(np.mean(stem44[a:b] ** 2) + 1e-12); rm = np.sqrt(np.mean(mix44[a:b] ** 2) + 1e-12)
        if rs >= ratio * rm: keep.append(row)
    return np.array(keep, np.float32).reshape(-1, 4)
