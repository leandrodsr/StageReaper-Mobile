"""f0 (10 ms) -> notas monofônicas: trava de oitava (baixo), suavização (voz), Viterbi em semitons, duração mínima."""
import numpy as np
from scipy.ndimage import median_filter
def octave_lock(m, v, win=100):
    """Quadros que pulam ~uma oitava acima/abaixo da mediana local (1 s) voltam para a oitava da linha."""
    out = m.copy(); idx = np.nonzero(v)[0]
    if len(idx) == 0: return out
    vm = m[idx]
    for k, i in enumerate(idx):
        a = np.searchsorted(idx, i - win); b = np.searchsorted(idx, i + win)
        med = np.median(vm[a:b]); d = out[i] - med
        if d > 9: out[i] -= 12
        elif d < -9: out[i] += 12
    return out
def viterbi(m, v, lo, hi, sigma=0.5, change=6.0, onoff=3.0):
    S = hi - lo + 1; T = len(m); st = np.arange(lo, hi + 1)
    # estado 0..S-1 = nota, S = silêncio
    cost = np.zeros(S + 1); back = np.zeros((T, S + 1), np.int16)
    trans = np.full((S + 1, S + 1), change); np.fill_diagonal(trans, 0); trans[S, :S] = onoff; trans[:S, S] = onoff
    for t in range(T):
        if v[t]: e = np.append(((m[t] - st) / sigma) ** 2 * 0.5, 4.0)
        else: e = np.append(np.full(S, 4.0), 0.0)
        tot = cost[:, None] + trans; back[t] = tot.argmin(0); cost = tot.min(0) + np.minimum(e, 12.0)
    path = np.zeros(T, int); path[-1] = cost.argmin()
    for t in range(T - 1, 0, -1): path[t - 1] = back[t, path[t]]
    return np.where(path == S, -1, path + lo)
def notes(m, conf, thr, lo, hi, kind='bass', min_dur=0.06, merge_gap=0.0, med=5, sigma=0.5, change=6.0, lock=True):
    v = (conf > thr) & (m >= lo - 0.5) & (m <= hi + 0.5)
    mm = m.copy()
    if lock and kind == 'bass': mm = octave_lock(mm, v)
    if med > 1:
        f = median_filter(np.where(v, mm, np.nan_to_num(mm)), size=med); mm = np.where(v, f, mm)
    p = viterbi(mm, v, lo, hi, sigma=sigma, change=change)
    out = []; t = 0; T = len(p)
    while t < T:
        if p[t] < 0: t += 1; continue
        u = t
        while u < T and p[u] == p[t]: u += 1
        out.append([t * 0.01 + 0.005, u * 0.01 + 0.005, p[t], float(conf[t:u].mean())]); t = u
    if merge_gap > 0:
        mg = []
        for n in out:
            if mg and n[2] == mg[-1][2] and n[0] - mg[-1][1] <= merge_gap: mg[-1][1] = n[1]
            else: mg.append(n)
        out = mg
    out = [n for n in out if n[1] - n[0] >= min_dur]
    return np.array(out, np.float32).reshape(-1, 4)
def split(notes_, onsets, guard=0.06):
    out = []
    for s, e, m, a in notes_:
        st = s; i = np.searchsorted(onsets, s + guard)
        while i < len(onsets) and onsets[i] < e - guard: out.append((st, onsets[i], m, a)); st = onsets[i]; i += 1
        out.append((st, e, m, a))
    return np.array(out, np.float32).reshape(-1, 4)
