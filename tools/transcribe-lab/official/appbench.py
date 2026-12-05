"""Bancada oficial pareada: réplica da cadeia do app (VS -> HTDemucs HD -> transcrição -> grade) contra .mid de referência."""
import numpy as np, pickle, sys, ctypes as C
sys.path.insert(0, '/home/claude/bench'); sys.path.insert(0, '/home/claude/bench/adtof'); sys.path.insert(0, '/home/claude/bench/ref2')
import ref, smf, align, trip2
lib = C.CDLL('/home/claude/bench/libtx_now.so'); P = np.ctypeslib.ndpointer; f32 = P(np.float32, flags='C')
lib.tx_bp_notes_mode.argtypes = [f32, f32, C.c_int, C.c_float, C.c_float, C.c_int, C.c_int, C.c_int, C.c_int, f32, C.c_int]
lib.tx_onsets.argtypes = [f32, C.c_int, C.c_float, f32, C.c_int]
lib.tx_adtof_peaks.argtypes = [f32, C.c_int, C.c_float, f32, C.c_int]
BP_FPS = 22050 / 256
PROFILE = {'guitar': (40, 88, 3), 'bass': (28, 67, 1), 'keys': (21, 108, 3), 'vocals': (40, 84, 2)}
STEM = {'guitar': 'guitar', 'bass': 'bass', 'keys': 'piano', 'vocals': 'vocals'}
DRUMCLS = {'bumbo': {35, 36}, 'caixa': {37, 38, 39, 40}, 'tons': {41, 43, 45, 47, 48, 50}, 'chimbal': {42, 44, 46}, 'pratos': {49, 51, 52, 53, 55, 57, 59}}
def dcls(k):
    for c, s in DRUMCLS.items():
        if k in s: return c
REFCH = {'kiss': {'drums': [9], 'bass': [3], 'guitar': [2, 7, 13, 14], 'vocals': [6], 'keys': []},
         'spring': {'drums': [9], 'bass': [0], 'guitar': [], 'vocals': [2], 'keys': [4, 5, 6, 8, 10]}}

class Song:
    def __init__(self, name):
        self.name = name; S = align.SONGS[name]
        self.frames, self.q = ref.load_grid(S['beats'])
        self.sixteenth = float(np.median(np.diff(self.frames))) / 48000 / 4
        pre = '/home/claude/bench/' + ('hd_' if name == 'kiss' else 'spring_')
        self.stem22 = {s: np.fromfile(pre + s + '.f32', np.float32) for s in ['drums', 'bass', 'other', 'vocals', 'guitar', 'piano']}
        if name == 'kiss': self.bp = pickle.load(open('/home/claude/bench/bp_hd.pkl', 'rb'))
        else: self.bp = {s: pickle.load(open(f'/home/claude/bench/bp_spring_{s}.pkl', 'rb')) for s in ['bass', 'guitar', 'other', 'piano', 'vocals']}
        self.notes, _ = align.mid_notes(name)
    def tq(self, t): return ref.time_to_q(np.asarray(t, float), self.frames, self.q)

def bp_notes(res, lo, hi, mono, min_frames):
    n = res['note'].shape[0]; out = np.zeros(400000, np.float32)
    k = lib.tx_bp_notes_mode(np.ascontiguousarray(res['note'], np.float32), np.ascontiguousarray(res['onset'], np.float32), n, 0.5, 0.3,
                             min_frames, lo, hi, mono, out, 100000)
    return out[:4 * k].reshape(-1, 4)
def onsets(x):
    out = np.zeros(200000, np.float32); k = lib.tx_onsets(np.ascontiguousarray(x, np.float32), len(x), 2.0, out, 200000); return out[:min(k, 200000)]
def split_at_onsets(notes, on):
    out = []
    for s, e, m, a in notes:
        st = s; idx = np.searchsorted(on, s + 0.06)
        while idx < len(on) and on[idx] < e - 0.06: out.append((st, on[idx], m, a)); st = on[idx]; idx += 1
        out.append((st, e, m, a))
    return np.array(out, np.float32).reshape(-1, 4)

def app_part(song, part):
    """Notas (ini_s, fim_s, midi, amp) como o app 6.0/7.4.11 gera para a parte."""
    lo, hi, mono = PROFILE[part]
    mf = int(np.clip(round(0.6 * song.sixteenth * BP_FPS), 4, 11))
    n = bp_notes(song.bp[STEM[part]], lo, hi, mono, mf)
    if part in ('guitar', 'keys'): n = split_at_onsets(n, onsets(song.stem22[STEM[part]]))
    return n

def adtof_hits(x44, thr=None):
    import chunk, pp
    A = chunk.act_chunked(x44).astype(np.float32)
    if thr is None:
        o = np.zeros(300000, np.float32); k = lib.tx_adtof_peaks(np.ascontiguousarray(A.ravel()), len(A), 1.0, o, 100000)
        return o[:3 * k].reshape(-1, 3), A
    return np.array(pp.peaks(A, thr=thr, refr=0.05, poly=4), np.float32).reshape(-1, 3), A

# ---------- grade (com quiálteras só pela bateria, como o app) ----------
def quantize(song, times, drum_times=None):
    qq = song.tq(times)
    modes = {}
    if drum_times is not None and len(drum_times):
        dq = song.tq(drum_times); m = trip2.decide(dq)
        nb = len(np.unique(np.floor(dq + 0.06)))
        modes = m if len(m) >= max(4, 0.05 * nb) else {}
    return trip2.quant(qq, modes)

# ---------- alinhamento referência -> grade do VS ----------
def offsets_kiss(song, est_drum_q, est_bass):
    """Deslocamento por compasso da referência (procura em ±, ancorado em bateria + altura do baixo)."""
    rd = np.array([n[0] for n in song.notes if n[4] == 9 and n[2] in (35, 36, 38, 40)])
    rb = [(n[0], n[2]) for n in song.notes if n[4] == 3]
    ed = np.sort(est_drum_q); eb = {}
    for q, m in est_bass: eb.setdefault(int(m), []).append(q)
    eb = {k: np.sort(v) for k, v in eb.items()}
    nbar = int(max(n[0] for n in song.notes) // 4) + 1; cands = np.arange(-14, 2.01, 0.5); S = np.zeros((nbar, len(cands)))
    def near(arr, x, tol=0.13):
        if len(arr) == 0: return 0
        j = np.searchsorted(arr, x); best = 9
        for jj in (j - 1, j):
            if 0 <= jj < len(arr): best = min(best, abs(arr[jj] - x))
        return best < tol
    for b in range(nbar):
        sel_d = rd[(rd >= 4 * b) & (rd < 4 * b + 4)]; sel_b = [(q, m) for q, m in rb if 4 * b <= q < 4 * b + 4]
        for ci, o in enumerate(cands):
            S[b, ci] = sum(near(ed, x + o) for x in sel_d) + 2 * sum(near(eb.get(m, []), q + o) for q, m in sel_b)
    # Viterbi: troca de deslocamento custa (estrutura muda pouco)
    nb, nc = S.shape; D = np.zeros_like(S); B = np.zeros_like(S, int); D[0] = S[0]
    for b in range(1, nb):
        pen = 3.0 * (np.abs(cands[:, None] - cands[None, :]) > 0)
        tot = D[b - 1][None, :] - pen; B[b] = tot.argmax(1); D[b] = S[b] + tot.max(1)
    path = [int(D[-1].argmax())]
    for b in range(nb - 1, 0, -1): path.append(B[b][path[-1]])
    path = path[::-1]
    return {b: float(cands[path[b]]) for b in range(nb)}, S

def ref_events(song, part, offs):
    chs = REFCH[song.name][part]; out = []
    for s, e, k, v, ch, tr in song.notes:
        if ch not in chs: continue
        o = offs(s)
        if o is None: continue
        out.append((s + o, k))
    return out

# ---------- métricas ----------
def match(est, gt, tol=0.13, key=lambda a, b: a == b):
    est = sorted(est); gt = sorted(gt); used = [False] * len(gt); tp = 0
    gq = np.array([g[0] for g in gt]) if gt else np.zeros(0)
    for q, k in est:
        j0 = np.searchsorted(gq, q - tol); best = -1; bd = tol + 1e-9
        for j in range(j0, len(gt)):
            if gq[j] > q + tol: break
            if not used[j] and key(gt[j][1], k) and abs(gq[j] - q) < bd: bd = abs(gq[j] - q); best = j
        if best >= 0: used[best] = True; tp += 1
    p = tp / max(1, len(est)); r = tp / max(1, len(gt)); return 2 * p * r / max(1e-9, p + r), p, r
def scores(est, gt, drums=False):
    """F1 nota (posição + altura/peça), F1 ritmo (só posição, sem repetir), F1 classe de altura."""
    if drums:
        # Peças empilhadas na mesma posição (bumbo 35+36, chimbal 42+44 no MIDI) contam uma vez
        e = sorted({(round(q * 12) / 12, dcls(k)) for q, k in est if dcls(k)}); g = sorted({(round(q * 12) / 12, dcls(k)) for q, k in gt if dcls(k)})
        out = {'nota': match(e, g)[0]}
        for c in DRUMCLS: out[c] = match([x for x in e if x[1] == c], [x for x in g if x[1] == c])[0]
    else:
        out = {'nota': match(est, gt)[0], 'classe': match(est, gt, key=lambda a, b: a % 12 == b % 12)[0]}
    ue = sorted({round(q * 12) / 12 for q, _ in est}); ug = sorted({round(q * 12) / 12 for q, _ in gt})
    out['ritmo'] = match([(q, 0) for q in ue], [(q, 0) for q in ug])[0]
    out['n_est'] = len(est); out['n_ref'] = len(gt)
    return out
