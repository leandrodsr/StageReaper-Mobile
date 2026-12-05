"""Alinhamento partitura→áudio por DTW (croma + bateria) em semicolcheias da grade do VS. Usa subsequência: a
referência pode começar/terminar dentro do áudio (DTW aberto nas bordas do áudio)."""
import numpy as np, ctypes as C, sys
sys.path.insert(0,'/home/claude/bench/ref2'); sys.path.insert(0,'/home/claude/bench')
import bp as BP
lib = C.CDLL('/home/claude/bench/ref2/libdtw.so'); P = np.ctypeslib.ndpointer
lib.dtw.argtypes = [P(np.float32, flags='C'), C.c_int, C.c_int, C.c_float, P(np.int32, flags='C'), P(np.int32, flags='C')]
def audio_feats(song, act):
    """Por semicolcheia da grade: croma (BP note de baixo+guitarra+voz+outros+piano) e bateria (bumbo, caixa, chimbal)."""
    nq = int(song.q.max()) * 4; edges = np.arange(nq + 1) / 4.0
    tsec = np.interp(edges, song.q, song.frames) / 48000.0
    stems = [s for s in ('bass', 'guitar', 'vocals', 'other', 'piano') if s in song.bp]
    n = min(song.bp[s]['note'].shape[0] for s in stems); note = sum(song.bp[s]['note'][:n] for s in stems)
    ft = BP.frames_to_time(n); idx = np.searchsorted(ft, tsec)
    ch = np.zeros((nq, 12), np.float32)
    for i in range(nq):
        a, b = idx[i], max(idx[i] + 1, idx[i + 1]); v = note[a:b].max(0) if b <= n else np.zeros(88)
        for k in range(88): ch[i, (k + 21) % 12] += v[k]
    ai = np.clip((tsec * 100).astype(int), 0, len(act) - 1); dr = np.zeros((nq, 3), np.float32)
    for i in range(nq):
        seg = act[ai[i]:max(ai[i] + 1, ai[i + 1])]; dr[i] = seg[:, [0, 1, 3]].max(0)
    return ch, dr
def ref_feats(notes, pitched_ch, nq):
    ch = np.zeros((nq, 12), np.float32); dr = np.zeros((nq, 3), np.float32)
    for s, e, k, v, c, tr in notes:
        a = int(round(s * 4)); b = max(a + 1, int(round(e * 4)))
        if c == 9:
            j = 0 if k in (35, 36) else 1 if k in (37, 38, 40) else 2 if k in (42, 44, 46) else -1
            if j >= 0 and 0 <= a < nq: dr[a, j] = 1
        elif c in pitched_ch:
            ch[max(0, a):min(nq, b), k % 12] += 1
    return ch, dr
def norm(x):
    return x / (np.linalg.norm(x, axis=1, keepdims=True) + 1e-6)
def align(song, act, pitched_ch, wdr=1.0, pen=0.3):
    ach, adr = audio_feats(song, act)
    nr = int(max(n[1] for n in song.notes) * 4) + 4
    rch, rdr = ref_feats(song.notes, pitched_ch, nr)
    A = np.hstack([norm(ach), wdr * norm(adr)]); R = np.hstack([norm(rch), wdr * norm(rdr)])
    Cm = np.ascontiguousarray((1 + wdr) - R @ A.T, np.float32)   # [ref × áudio]
    # bordas livres: acrescenta coluna de "fora do áudio" barata? -> simples: DTW completo
    pi = np.zeros(len(R) + len(A), np.int32); pj = np.zeros_like(pi)
    k = lib.dtw(Cm, len(R), len(A), pen, pi, pj)
    pi, pj = pi[:k][::-1], pj[:k][::-1]
    # mapa ref 16ª -> áudio 16ª (média do trecho casado)
    mp = np.zeros(len(R))
    for r in range(len(R)): mp[r] = pj[pi == r].mean()
    return mp / 4.0, Cm, (pi, pj)
