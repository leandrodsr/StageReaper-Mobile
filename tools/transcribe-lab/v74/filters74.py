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
