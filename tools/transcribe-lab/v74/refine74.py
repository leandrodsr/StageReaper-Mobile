"""v7.4 — refinamento da grade do Beat This! (réplica do StudioBeatRefine.kt) + detecção de seções compostas.

1) Latência: o pico do Beat This! sai ~20 ms DEPOIS do ataque físico (fluxo espectral centrado, 3 músicas).
2) Troca de nível métrico: em seções em que a rede passa a marcar outro pulso (3:2 no Nothing Ever Dies, 214 BPM), a
   grade da pulsação dominante continua em fase do outro lado — a seção é refeita pelo pulso dominante.
3) Quantização de 20 ms (50 fps): regressão local (±8 batidas) por trecho contínuo → precisão sub-quadro, mas seguindo
   rubato/variação real de andamento (cada trecho tem a própria reta local).
"""
import numpy as np

LATENCY = 0.020


def runs_of(beats, period, tol=0.12):
    """Trechos de batidas consecutivas com intervalo a ±tol do período dominante."""
    iv = np.diff(beats); ok = np.abs(iv / period - 1) <= tol
    runs = []; s = None
    for i, o in enumerate(ok):
        if o and s is None: s = i
        if not o and s is not None: runs.append((s, i)); s = None
    if s is not None: runs.append((s, len(iv)))
    return [(a, b) for a, b in runs if b - a >= 4]  # batidas a..b (inclusive)


def dominant_period(beats):
    iv = np.diff(beats); med = np.median(iv)
    core = iv[np.abs(iv / med - 1) < 0.12]
    return float(core.mean()) if len(core) else float(med)


def run_period(t):
    return float(np.polyfit(np.arange(len(t), dtype=float), t, 1)[0])


def local_fit(t, w=8):
    """Reta local (±w batidas) em cada batida: tira o degrau de 20 ms sem achatar variação lenta de andamento."""
    n = len(t); out = np.empty(n); i = np.arange(n, dtype=float)
    for k in range(n):
        a, b = max(0, k - w), min(n, k + w + 1)
        if b - a < 3: out[k] = t[k]; continue
        A = np.polyfit(i[a:b], t[a:b], 1); out[k] = A[0] * k + A[1]
    return out


def refine(beats, latency=LATENCY):
    b = np.asarray(beats, float)
    if len(b) < 8: return b - latency, dict(filled=0, dropped=0)
    P = dominant_period(b)
    runs = runs_of(b, P)
    if not runs: return b - latency, dict(filled=0, dropped=0)
    pieces = []; filled = dropped = 0; prev_raw = None
    for r, (a, e) in enumerate(runs):
        seg = local_fit(b[a:e + 1])
        if pieces:
            last = pieces[-1][-1]; first = seg[0]
            # período de cada lado pela reta do trecho INTEIRO (centenas de batidas → erro < 0,05%)
            pl = run_period(prev_raw); pr = run_period(b[a:e + 1])
            per = 0.5 * (pl + pr); gap = first - last; k = int(round(gap / per))
            implied = gap / max(k, 1)
            if k >= 1 and abs(gap / per - k) < 0.25 and abs(implied / per - 1) < 0.02:
                # fase contínua: a lacuna (break ou outro nível métrico) vira k-1 batidas do pulso dominante
                inner = b[(b > last + 1e-9) & (b < first - 1e-9)]
                dropped += len(inner); filled += k - 1
                pieces.append(last + per * np.arange(1, k))
            else:
                # andamento mudou de verdade: mantém as batidas originais da lacuna
                pieces.append(b[(b > last + 1e-9) & (b < first - 1e-9)])
        pieces.append(seg)
        prev_raw = b[a:e + 1]
    head = b[: runs[0][0]]
    tail = b[runs[-1][1] + 1:]
    out = np.concatenate([head] + pieces + [tail])
    out = np.unique(np.round(out, 6))
    return out - latency, dict(filled=filled, dropped=dropped)


def stable(beats):
    iv = np.diff(beats); med = np.median(iv); core = iv[(iv > 0.5 * med) & (iv < 1.5 * med)]
    cv = core.std() / core.mean(); out = 1 - len(core) / len(iv)
    return bool(cv < 0.15 and out < 0.1), float(cv)


def fit_error(onsets, beats):
    e = []
    for t in onsets:
        if t <= beats[0] or t >= beats[-1]: continue
        lo = np.searchsorted(beats, t) - 1; q = lo + (t - beats[lo]) / (beats[lo + 1] - beats[lo]); e.append(abs(q * 4 - round(q * 4)))
    return float(np.mean(e)) if e else .25


# ------------------------------------------------------------------ compasso composto (réplica do TxMeterSections.kt)
ODD = (1 / 6, 1 / 3, 2 / 3, 5 / 6); STRAIGHT = (0, .25, .5, .75, 1); TRIP = (0, 1 / 3, 2 / 3, 1)


def beat_ternary(frac):
    """Semínima ternária: ≥ 2 ataques, algum em ⅓/⅔ (fora da semicolcheia) e erro da tercina < metade do reto."""
    if len(frac) < 2: return None
    odd = sum(1 for x in frac if any(abs(x - o) < .06 for o in ODD) and all(abs(x - s) > .06 for s in STRAIGHT))
    cs = sum(min((s - x) ** 2 for s in STRAIGHT) for x in frac); ct = sum(min((s - x) ** 2 for s in TRIP) for x in frac)
    if odd == 0: return False
    return ct < 0.5 * cs


def compound_bars(beats, onsets, per_bar=4, frac_min=0.6, min_run=2):
    """Compassos (índice a partir da 1ª batida) em que ≥ 60% das semínimas com ataques são ternárias, em trechos de
    ≥ 2 compassos → escritos em 12/8 (4 tempos) ou 6/8 (2 tempos)."""
    q = []
    for t in onsets:
        if t <= beats[0] or t >= beats[-1]: continue
        lo = np.searchsorted(beats, t) - 1; q.append(lo + (t - beats[lo]) / (beats[lo + 1] - beats[lo]))
    by = {}
    for x in q: by.setdefault(int(np.floor(x + .06)), []).append(x - np.floor(x + .06))
    nb = (len(beats) - 1) // per_bar; flag = []
    for bar in range(nb):
        vals = [beat_ternary(by.get(bar * per_bar + j, [])) for j in range(per_bar)]
        vals = [v for v in vals if v is not None]
        flag.append(len(vals) >= 2 and sum(vals) >= frac_min * len(vals))
    out = []; s = None
    for i, f in enumerate(flag + [False]):
        if f and s is None: s = i
        if not f and s is not None:
            if i - s >= min_run: out.append((s, i - 1))
            s = None
    return out, nb
