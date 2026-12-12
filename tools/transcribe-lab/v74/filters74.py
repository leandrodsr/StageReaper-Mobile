"""v7.4 — réplica em Python dos filtros puros do app (StudioCalibFilters.kt). Notas = (programa, altura, início, fim)."""
import numpy as np

HIHAT = {42, 44, 46}
CYMBAL = {49, 51, 52, 53, 55, 57, 59}


def prune_harmonics(notes, win=0.03, shorter=0.7):
    """b) nota +12/+19 que começa a ±30 ms de uma mais grave da MESMA pista e é claramente mais fraca (dura menos de
    70% da grave) = harmônico de distorção. Oitava de power chord (mesma duração) fica."""
    out = []; by = {}
    for n in notes: by.setdefault(n[0], []).append(n)
    cut = 0
    for prog, xs in by.items():
        if prog == 128: out += xs; continue
        xs = sorted(xs, key=lambda n: n[2]); st = np.array([n[2] for n in xs]); drop = set()
        for i, h in enumerate(xs):
            a = np.searchsorted(st, h[2] - win); b = np.searchsorted(st, h[2] + win, 'right')
            for j in range(a, b):
                lo = xs[j]
                if j == i or (h[1] - lo[1]) not in (12, 19): continue
                if (h[3] - h[2]) < shorter * (lo[3] - lo[2]): drop.add(i); break
        cut += len(drop); out += [n for i, n in enumerate(xs) if i not in drop]
    return sorted(out, key=lambda n: n[2]), cut


def drum_refractory(notes, win=0.035):
    """c) chimbal/pratos: segundo golpe da MESMA peça a < 35 ms é disparo duplo. Peças diferentes nunca se anulam."""
    last = {}; out = []; cut = 0
    for n in sorted(notes, key=lambda n: n[2]):
        if n[0] == 128 and (n[1] in HIHAT or n[1] in CYMBAL):
            t = last.get(n[1])
            if t is not None and n[2] - t < win: cut += 1; continue
            last[n[1]] = n[2]
        out.append(n)
    return out, cut


def snap_onsets(notes, onsets, tol=0.04):
    """d) ataque puxado para o transiente real mais próximo (±40 ms), antes da quantização. O fim não muda."""
    on = np.asarray(sorted(onsets)); out = []; moved = 0
    if len(on) == 0: return list(notes), 0
    for n in notes:
        if n[0] == 128: out.append(n); continue
        i = np.searchsorted(on, n[2]); best = None
        for j in (i - 1, i):
            if 0 <= j < len(on) and abs(on[j] - n[2]) <= tol and (best is None or abs(on[j] - n[2]) < abs(best - n[2])): best = on[j]
        if best is not None and best < n[3] - 0.02:
            out.append((n[0], n[1], float(best), n[3])); moved += best != n[2]
        else: out.append(n)
    return sorted(out, key=lambda n: n[2]), moved


def rms_at(env, hop, t):
    i = int(round(t / hop))
    return float(env[min(max(i, 0), len(env) - 1)]) if len(env) else 0.0


def gap_stitch(notes, env=None, hop=0.01, gap=0.085, rise=1.12):
    """e) mesma pista e altura com lacuna < 85 ms → uma nota só, SE a energia não sobe no ponto da emenda (sem novo
    ataque: palhetada alternada rápida na mesma nota fica)."""
    by = {}; out = []; k = 0
    for n in notes: (out if n[0] == 128 else by.setdefault((n[0], n[1]), [])).append(n)
    for xs in by.values():
        xs.sort(key=lambda n: n[2]); cur = list(xs[0])
        for b in xs[1:]:
            g = b[2] - cur[3]
            ok = 0 <= g < gap
            if ok and env is not None:
                before = rms_at(env, hop, cur[3] - 0.02); after = max(rms_at(env, hop, b[2] + d) for d in (0.0, 0.01, 0.02))
                ok = after <= rise * before
            if ok: cur[3] = max(cur[3], b[3]); k += 1; continue
            out.append(tuple(cur)); cur = list(b)
        out.append(tuple(cur))
    return sorted(out, key=lambda n: n[2]), k


def tail_extend(notes, env, hop=0.01, keep=0.5, max_ext=1.0):
    """e) cauda pelo envelope: a nota continua enquanto a energia fica ≥ [keep] × a do seu fim, até o próximo ataque
    da mesma pista (ou +1 s)."""
    by = {}
    for i, n in enumerate(notes): by.setdefault(n[0], []).append(i)
    out = list(notes); k = 0
    for prog, idx in by.items():
        if prog == 128: continue
        starts = sorted(notes[i][2] for i in idx)
        for i in idx:
            p, key, s, e = notes[i]
            j = np.searchsorted(starts, e + 1e-6); nxt = starts[j] if j < len(starts) else e + max_ext
            ref = rms_at(env, hop, e - 0.02); t = e
            while t + hop < min(nxt, e + max_ext) and rms_at(env, hop, t + hop) >= keep * ref: t += hop
            if t > e + 0.03: out[i] = (p, key, s, t); k += 1
    return sorted(out, key=lambda n: n[2]), k


def _mono(xs, i):
    n = xs[i]
    for j in range(max(0, i - 8), min(len(xs), i + 8)):
        if j != i and min(n[3], xs[j][3]) - max(n[2], xs[j][2]) > 0.02: return False
    return True


def _bend(dev, target):
    v = [d for d in dev if not np.isnan(d)]
    if len(v) < 12: return None
    q = len(v) // 4; head = sorted(v[:q])[q // 2]; tail = sorted(v[-q:])[q // 2]; rise = tail - head
    if abs(head) > 50 or rise < 80 or rise > 300: return None
    if target is not None and abs(rise - target) > 70: return None
    return int(round((target or rise) / 50))


def _vibrato(dev, hop=0.01):
    v = np.array([d for d in dev if not np.isnan(d)])
    if len(v) * hop < 0.4: return False
    w = max(3, int(round(0.25 / hop)))
    r = np.array([v[i] - v[max(0, i - w // 2):min(len(v), i + w // 2 + 1)].mean() for i in range(len(v))])
    zc = np.sum((r[1:] < 0) != (r[:-1] < 0)); hz = zc / 2 / (len(r) * hop)
    amp = np.sort(np.abs(r))[min(len(r) - 1, int(len(r) * 0.9))]
    return 4 <= hz <= 8 and amp >= 30


def expression(notes, f0c, hop=0.01):
    """g) réplica do TxNoteExpression: devolve (notas, nº bends, nº vibratos, nº notas-alvo absorvidas)."""
    xs = sorted(notes, key=lambda n: n[2]); out = []; i = 0; nb = nv = na = 0; marked = []
    def dev(s, e, k):
        a = min(len(f0c), int(round(s / hop))); b = min(len(f0c), max(a, int(round(e / hop))))
        return f0c[a:b] - 100.0 * k
    def cont(a, b):
        i0 = int(round((a - 0.02) / hop)); i1 = int(round((b + 0.02) / hop))
        return i0 >= 0 and i1 < len(f0c) and not np.isnan(f0c[i0:i1 + 1]).any()
    while i < len(xs):
        n = xs[i]
        if not _mono(xs, i): out.append(n); i += 1; continue
        nx = xs[i + 1] if i + 1 < len(xs) else None
        absorb = nx is not None and _mono(xs, i + 1) and -0.005 <= nx[2] - n[3] <= 0.04 and 1 <= nx[1] - n[1] <= 3 and cont(n[3], nx[2])
        end = nx[3] if absorb else n[3]
        d = dev(n[2], end, n[1])
        b = _bend(d, (nx[1] - n[1]) * 100.0 if absorb else None)
        vib = b is None and _vibrato(d, hop)
        if b is None and not vib: out.append(n); i += 1; continue
        out.append((n[0], n[1], n[2], end)); nb += b is not None; nv += vib; marked.append(n)
        if absorb and b is not None: na += 1; i += 2
        else: i += 1
    return out, nb, nv, na, marked
