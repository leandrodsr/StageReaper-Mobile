"""v7.4 — voz do Nothing Ever Dies: RMVPE Pro (stem de voz do HTDemucs HD) × .mid do site, com e sem a expressão g)
(bends absorvendo a nota-alvo quebrada + vibrato). Também roda a expressão no solo de guitarra (stem guitar, PESTO) para
contar falsos positivos. Arquivos protegidos fora do Git."""
import os, sys, numpy as np
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..', 'v73')); sys.path.insert(0, HERE)
from common73 import f0notes, to16k, cached, pesto, OUT
import rmvpe73, bench74 as B, filters74 as F

MID = sys.argv[1] if len(sys.argv) > 1 else '/mnt/user-data/uploads/0e128287-11_-_Nothing_Ever_Dies_1.mid'
OFF = -1.24


def cents(hz, cf, thr):
    c = np.full(len(hz), np.nan)
    ok = (hz > 20) & (cf >= thr)
    c[ok] = 6900 + 1200 * np.log2(hz[ok] / 440.0)
    return c


def as_notes(q, prog):
    return [(prog, int(k), float(s), float(e)) for s, e, k in q]


if __name__ == '__main__':
    ref = B.shift(B.ref_from_mid(MID), OFF)
    rv = [n for n in ref if 52 <= n[0] <= 54]
    x16 = to16k(np.load(f'{OUT}/ned_vocals.npy').astype(np.float32))
    hz, cf = cached('ned_rmvpe74', lambda: rmvpe73.f0(x16, '/home/claude/models5/rmvpe.onnx'))
    # mesmos parâmetros do app (RmvpeVocalExtractor: limiar 0,2; f0Notes 40–84, 0,12 s, 0,08 s, mediana 15, 6 cents)
    est = as_notes(f0notes(hz, cf, thr=0.2), 52)
    c = cents(hz, cf, 0.2)
    ex, nb, nv, na, _ = F.expression(est, c)
    for name, notes in (('RMVPE Pro (v7.3)', est), ('RMVPE + expressão', ex)):
        h, ne, nr, _ = B.match(notes, rv); ho, _, _, uo = B.match(notes, rv, offset=True)
        longs = [j for j, n in enumerate(rv) if n[3] - n[2] >= 0.8]
        print(f'{name:20s} est {ne:4d} ref {nr} F1 {B.f1(h, ne, nr):.3f} F1+fim {B.f1(ho, ne, nr):.3f} '
              f'longas {sum(1 for j in longs if j in uo) / max(1, len(longs)):.3f} ({len(longs)})')
    print(f'expressão na voz: {nb} bends ({na} notas-alvo absorvidas), {nv} vibratos')
    # solo de guitarra: PESTO no stem de guitarra; conta bends/vibratos e quantos caem em acorde do .mid do site
    g16 = to16k(np.load(f'{OUT}/ned_guitar.npy').astype(np.float32))
    ghz, gcf = cached('ned_guitar_pesto74', lambda: pesto(g16))
    gc = cents(ghz, gcf, 0.4)
    import pickle
    mus, _ = pickle.load(open(f'{OUT}/mus_ned_medium_app.pkl', 'rb'))
    gtr = [tuple(n) for n in mus if 24 <= n[0] <= 31]
    gex, gb, gv, ga, marked = F.expression(gtr, gc)
    rg = [n for n in ref if 24 <= n[0] <= 31]
    # marcação que cai num ataque de ACORDE do .mid do site (≥ 2 notas a ±30 ms) = falso positivo em acorde
    poly = sum(1 for n in marked if sum(1 for r in rg if abs(r[2] - n[2]) < 0.03) >= 2)
    h0 = B.match(gtr, rg)[0]; h1 = B.match(gex, rg)[0]
    print(f'guitarra: {gb} bends ({ga} absorvidas), {gv} vibratos; marcações em ataque de acorde no .mid: {poly}; '
          f'F1 {B.f1(h0, len(gtr), len(rg)):.3f} → {B.f1(h1, len(gex), len(rg)):.3f}')
