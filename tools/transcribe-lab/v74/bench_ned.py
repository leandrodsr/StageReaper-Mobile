"""v7.4 — Nothing Ever Dies (Kamelot): saída do app (MuScriptor medium como o app decodifica) × .mid do site do MuScriptor.

Uso local (arquivos protegidos ficam fora do Git):
    python3 bench_ned.py /home/claude/bench/out/mus_ned_medium_app.pkl /mnt/user-data/uploads/<...>.mid /home/claude/bench/out/ned_mid22.npy

Perfis emulados (mesma ordem física do TxCalibPipeline):
  • Cru (v7.3): só as pistas escolhidas no diálogo (padrão: guitarra, baixo, bateria), guitarras fundidas;
  • cada filtro isolado; • Calibrado = pistas GM + costura (+ refratária na bateria do ADTOF, que aqui não entra).
"""
import sys, pickle, collections, numpy as np
sys.path.insert(0, '/home/claude/bench/scripts')
import bench74 as B, filters74 as F

DEFAULT_PARTS = {'guitar', 'bass', 'drums'}


def part_of(prog, has_voice):
    """Réplica do StudioMuScriptor.partOf (família da pista no app)."""
    if prog == 128: return 'drums'
    if 24 <= prog <= 31: return 'guitar'
    if 32 <= prog <= 39 or prog == 43: return 'bass'
    if 52 <= prog <= 54: return 'voice'
    if prog <= 23 or 88 <= prog <= 95 or 48 <= prog <= 51 or prog == 61: return 'keys'
    if not has_voice and (56 <= prog <= 79 or 80 <= prog <= 87 or prog == 40): return 'voice'
    return 'other'


def in_range(part, k):
    return {'guitar': 36 <= k <= 91, 'bass': 23 <= k <= 67, 'voice': 36 <= k <= 88, 'keys': 21 <= k <= 108}.get(part, True)


def app_select(notes, gm):
    """Notas que chegam à partitura: Cru = só pistas escolhidas; GM = + instrumentos extras (teclado/outros)."""
    hv = any(52 <= n[0] <= 54 for n in notes)
    allowed = set(DEFAULT_PARTS) | ({'keys', 'other'} if gm else set())
    out = [n for n in notes if part_of(n[0], hv) in allowed and in_range(part_of(n[0], hv), n[1])]
    return out


def gm_tracks(notes, min_notes=12, min_active=4.0):
    by = collections.defaultdict(list)
    for n in notes: by[n[0]].append(n)
    def active(xs):
        xs = sorted(xs, key=lambda n: n[2]); tot = 0; s = e = None
        for n in xs:
            if e is None or n[2] > e:
                if e is not None: tot += e - s
                s, e = n[2], n[3]
            else: e = max(e, n[3])
        return tot + (e - s if e is not None else 0)
    return {p: (len(xs), round(active(xs), 1), 'pista' if p == 128 or (len(xs) >= min_notes and active(xs) >= min_active) else 'piso') for p, xs in by.items()}


if __name__ == '__main__':
    pkl, mid, mix = sys.argv[1:4]
    est_all, info = pickle.load(open(pkl, 'rb'))
    est_all = [tuple(n) for n in est_all]
    ref = B.ref_from_mid(mid)
    off = B.best_offset([n for n in est_all if 24 <= n[0] <= 39], ref)
    ref = B.shift(ref, off)
    print(f'MuScriptor: {len(est_all)} notas ({info}); deslocamento do .mid do site: {off*1000:+.0f} ms')
    print('Programas do app (notas, s ativos, piso):', dict(sorted(gm_tracks(est_all).items())))
    print('Programas do site:', dict(sorted(collections.Counter(n[0] for n in ref).items())))
    x = np.load(mix).astype(np.float32).ravel()
    from common import onsets as nat_onsets
    on = nat_onsets(x, 2.0); hop = 220; env = np.sqrt((x[:len(x)//hop*hop].reshape(-1, hop) ** 2).mean(1) + 1e-12)
    raw = app_select(est_all, gm=False)
    gm = app_select(est_all, gm=True)
    st = B.stitch_posthoc(gm)[0]
    variants = {
        'Cru (v7.3)': raw,
        'a) pistas GM': gm,
        'costura 5 s': st,
        'b) harmônicos': F.prune_harmonics(st)[0],
        'd) snapping': F.snap_onsets(st, on)[0],
        'e) lacunas': F.gap_stitch(st, env)[0],
        'Calibrado': st,
    }
    print(f'Emendas na fronteira de 5 s: Cru {B.boundary_splits(raw)} → costura {B.boundary_splits(st)}')
    for name, notes in variants.items():
        B.print_rows(B.report('NED', notes, ref), name)


def written(notes, layout):
    """Duração ESCRITA na partitura (sem quantizar): o escritor corta cada nota no próximo ataque da mesma pista;
    com f) Voz 2 / Let Ring a nota longa que passa por cima dos próximos ataques fica inteira."""
    out = []
    by = collections.defaultdict(list)
    for n in notes: by[n[0]].append(n)
    for prog, xs in by.items():
        xs = sorted(xs, key=lambda n: n[2]); starts = np.array([n[2] for n in xs])
        for n in xs:
            if prog == 128: out.append(n); continue
            j = np.searchsorted(starts, n[2] + 0.03, 'right'); nxt = starts[j] if j < len(starts) else 1e9
            over = n[3] - nxt
            keep = layout and over >= 0.25 and over >= 0.3 * (n[3] - n[2])
            out.append(n if keep or n[3] <= nxt else (n[0], n[1], n[2], nxt))
    return sorted(out, key=lambda n: n[2])
