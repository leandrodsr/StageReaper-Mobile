"""v7.4 — bancada da transcrição calibrada.

Compara as notas do MuScriptor (como o app decodifica) contra um MIDI de referência, por família de instrumento.
Os arquivos de áudio/MIDI protegidos ficam FORA do repositório (uploads / /home/claude/bench); aqui só há código.

Métricas por família (guitarra, baixo, cordas, voz, teclado, bateria):
  • F1 de ataque  — mesma altura, ataque a ±50 ms;
  • F1 com fim     — idem + fim a ±max(50 ms, 20% da duração de referência);
  • notas longas   — das notas de referência ≥ 0,8 s, quantas saem inteiras (ataque e fim);
  • emendas 5 s    — pares (mesma pista e altura) cortados na fronteira de bloco do decodificador.
"""
import os, sys, numpy as np
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..', 'official'))
import smf

FAM = ('guitar', 'bass', 'strings', 'voice', 'keys', 'other', 'drums')


def family(prog):
    if prog == 128: return 'drums'
    if 24 <= prog <= 31: return 'guitar'
    if 32 <= prog <= 39 or prog == 43: return 'bass'
    if 40 <= prog <= 51: return 'strings'
    if 52 <= prog <= 54: return 'voice'
    if prog <= 23: return 'keys'
    return 'other'


def ref_from_mid(path):
    """Notas (programa, altura, início s, fim s) de um MIDI (tempo constante ou mapa de tempo)."""
    m = smf.read(path)
    div = m['div']; tempos = sorted(m['tempos'])
    pts = [(0, 0.0, tempos[0][1])]
    for t, bpm in tempos[1:]:
        t0, s0, b0 = pts[-1]
        pts.append((t, s0 + (t - t0) / div * 60 / b0, bpm))

    def sec(t):
        k = max(i for i, p in enumerate(pts) if p[0] <= t)
        t0, s0, b0 = pts[k]
        return s0 + (t - t0) / div * 60 / b0
    out = []
    for tr in m['tracks']:
        for a, b, p, v, ch in tr['notes']:
            prog = 128 if ch == 9 else tr['prog'].get(ch, 0)
            out.append((prog, p, sec(a), sec(b) if ch != 9 else sec(a) + 0.01))
    return out


def by_family(notes):
    d = {f: [] for f in FAM}
    for n in notes: d[family(n[0])].append(n)
    return d


def match(est, ref, tol=0.05, offset=False):
    """Casamento guloso 1:1 por altura e ataque (opcionalmente fim). Devolve (acertos, nº est, nº ref, índices ref casados)."""
    if not est or not ref: return 0, len(est), len(ref), set()
    used = set(); hits = 0
    by = {}
    for j, r in enumerate(ref): by.setdefault(r[1] if r[0] != 128 else r[1], []).append(j)
    for e in sorted(est, key=lambda n: n[2]):
        best = None; bd = 1e9
        for j in by.get(e[1], ()):
            if j in used: continue
            r = ref[j]; d = abs(e[2] - r[2])
            if d > tol or d >= bd: continue
            if offset and r[0] != 128:
                if abs(e[3] - r[3]) > max(0.05, 0.2 * (r[3] - r[2])): continue
            best = j; bd = d
        if best is not None: used.add(best); hits += 1
    return hits, len(est), len(ref), used


def f1(h, ne, nr):
    p = h / ne if ne else 0.0; r = h / nr if nr else 0.0
    return 2 * p * r / (p + r) if p + r else 0.0


def boundary_splits(notes, seg=5.0, tol=0.06):
    """Pares de mesma (programa, altura) cortados numa fronteira de bloco de [seg] s e reabertos logo depois."""
    by = {}
    for n in notes:
        if n[0] != 128: by.setdefault((n[0], n[1]), []).append(n)
    k = 0
    for xs in by.values():
        xs.sort(key=lambda n: n[2])
        for a, b in zip(xs, xs[1:]):
            near = abs(a[3] - round(a[3] / seg) * seg) <= tol
            if near and 0 <= b[2] - a[3] <= tol: k += 1
    return k


def shift(notes, dt):
    return [(p, k, s + dt, e + dt) for p, k, s, e in notes]


def best_offset(est, ref, lim=3.0):
    """Atraso global do MIDI de referência em relação ao áudio (grosso ±3 s a cada 20 ms, depois fino a cada 2 ms).
    Só alinhamento: o .mid do site do Nothing Ever Dies começa ~1,23 s depois do MP3 (atraso do codificador/corte)."""
    e = [n for n in est if n[0] != 128][:1500]; r = [n for n in ref if n[0] != 128]
    def best_in(rng):
        b = (0.0, -1)
        for dt in rng:
            h = match(e, shift(r, dt), 0.03)[0]
            if h > b[1]: b = (float(dt), h)
        return b[0]
    c = best_in(np.arange(-lim, lim + 1e-9, 0.02))
    return best_in(np.arange(c - 0.03, c + 0.0301, 0.002))


def report(name, est, ref, fams=FAM):
    rows = []
    E = by_family(est); R = by_family(ref)
    for f in fams:
        e, r = E[f], R[f]
        if not e and not r: continue
        h, ne, nr, _ = match(e, r)
        ho, _, _, used = match(e, r, offset=True)
        longs = [j for j, n in enumerate(r) if n[3] - n[2] >= 0.8 and n[0] != 128]
        lr = sum(1 for j in longs if j in used) / len(longs) if longs else float('nan')
        rows.append(dict(song=name, fam=f, est=ne, ref=nr, f1=f1(h, ne, nr), f1_off=f1(ho, ne, nr), long_rec=lr, n_long=len(longs)))
    return rows


def print_rows(rows, title):
    print(f'\n== {title}')
    print(f"{'música':10s} {'família':8s} {'est':>5s} {'ref':>5s} {'F1':>6s} {'F1+fim':>7s} {'longas':>7s}")
    for r in rows:
        lr = '  -  ' if r['n_long'] == 0 else f"{r['long_rec']:.3f}"
        print(f"{r['song']:10s} {r['fam']:8s} {r['est']:5d} {r['ref']:5d} {r['f1']:6.3f} {r['f1_off']:7.3f} {lr:>7s} ({r['n_long']})")


def stitch_posthoc(notes, seg=5.0, win=0.06):
    """Emulação (sobre as notas) da costura do MuTracker v7.4: mesma pista/altura, fim em seek ± win e reataque em
    [seek, seek + win] → uma nota só. Equivale aos 3 casos do decodificador (reataque do tie, desliga/religa, fim no
    fim do bloco anterior)."""
    by = {}
    out = []
    for n in notes:
        (out if n[0] == 128 else by.setdefault((n[0], n[1]), [])).append(n)
    k = 0
    for xs in by.values():
        xs.sort(key=lambda n: n[2]); cur = list(xs[0])
        for b in xs[1:]:
            seek = round(b[2] / seg) * seg
            if seek - 1e-9 <= b[2] <= seek + win and seek - win <= cur[3] <= b[2] + 1e-9:
                cur[3] = max(cur[3], b[3]); k += 1; continue
            out.append(tuple(cur)); cur = list(b)
        out.append(tuple(cur))
    return sorted(out, key=lambda n: n[2]), k


# ------------------------------------------------------------------ controles (Kiss / Spring)
OUT = '/home/claude/bench/out'; BEATS = '/home/claude/bench/v65'; UP = '/mnt/user-data/uploads'
CONTROLS = {
    'kiss': dict(pkl='mus_kissfull_medium_app.pkl', beats='kissfull', mid=UP + '/8f121dde-Creatures_Of_The_Night_1_Karaoke.mid',
                 # canal 6 do karaokê = melodia da voz (programa 81 no arquivo)
                 remap={6: 53}),
    'spring': dict(pkl='mus_springfull_medium_app.pkl', beats='springfull', mid=UP + '/0fe6f38e-Sonic1_SpringYardZone.mid.smf', remap={}),
}


def q2t(q, bt):
    n = len(bt); i = np.arange(n, dtype=float); q = np.asarray(q, float)
    t = np.interp(q, i, bt); lo = q < 0; hi = q > n - 1
    t[lo] = bt[0] + q[lo] * (bt[1] - bt[0]); t[hi] = bt[-1] + (q[hi] - (n - 1)) * (bt[-1] - bt[-2])
    return t


def control(name):
    """Notas do app (pickle da bancada v6.7) e o gabarito do MIDI posto na grade de batidas do VS (melhor deslocamento)."""
    import pickle
    c = CONTROLS[name]
    est, _ = pickle.load(open(f"{OUT}/{c['pkl']}", 'rb'))
    est = [tuple(n) for n in est]
    bt = np.loadtxt(f"{BEATS}/{c['beats']}.beats")[:, 0] / 48000.0
    m = smf.read(c['mid']); d = m['div']; refq = []
    for tr in m['tracks']:
        for a, b, p, v, ch in tr['notes']:
            prog = 128 if ch == 9 else c['remap'].get(ch, tr['prog'].get(ch, 0))
            refq.append((prog, p, a / d, b / d))
    pitched = [n for n in est if n[0] != 128]
    best = (0.0, -1)
    for off in np.arange(-48, 48.01, 0.5):
        r = [(p, k, float(q2t([a + off], bt)[0]), float(q2t([b + off], bt)[0])) for p, k, a, b in refq if p != 128]
        h = match(pitched, r, 0.08)[0]
        if h > best[1]: best = (off, h)
    off = best[0]
    ref = []
    for p, k, a, b in refq:
        t0, t1 = q2t([a + off, b + off], bt)
        ref.append((p, k, float(t0), float(t1) if p != 128 else float(t0) + 0.01))
    return est, ref, off
