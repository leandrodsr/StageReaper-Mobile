"""v7.3 — bancada comum: f0 (PESTO/RMVPE), decodificador C++ do app (ctypes), gabaritos e métricas."""
import ctypes as C, os, sys, numpy as np, onnxruntime as ort
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..', 'official')); sys.path.insert(0, os.path.join(HERE, '..'))
import smf, txlib
OUT = '/home/claude/bench/out'; BEATS = '/home/claude/bench/v65'
UP = '/mnt/user-data/uploads'
KAR = UP + '/8f121dde-Creatures_Of_The_Night_1_Karaoke.mid'
SPR = UP + '/0fe6f38e-Sonic1_SpringYardZone.mid.smf'
lib = txlib.lib
P = np.ctypeslib.ndpointer; f32 = P(np.float32, flags='C')
lib.tx_f0notes.argtypes = [f32, f32, C.c_int, C.c_float, C.c_int, C.c_int, C.c_float, C.c_float, C.c_int, C.c_float, C.c_int, f32, C.c_int]

def f0notes(hz, conf, thr=0.4, lo=40, hi=84, mind=0.12, gap=0.08, med=15, change=6.0, lock=0):
    hz = np.ascontiguousarray(hz, np.float32); conf = np.ascontiguousarray(conf, np.float32)
    out = np.zeros(4 * 20000, np.float32)
    k = lib.tx_f0notes(hz, conf, len(hz), thr, lo, hi, mind, gap, med, change, lock, out, 20000)
    return [(float(out[4*i]), float(out[4*i+1]), int(out[4*i+2])) for i in range(k)]

def to16k(x22):
    return txlib.resample(np.ascontiguousarray(x22, np.float32), 22050, 16000)

_S = {}
def _sess(path):
    if path not in _S:
        o = ort.SessionOptions(); o.intra_op_num_threads = 2; _S[path] = ort.InferenceSession(path, o)
    return _S[path]

def pesto(x16, step_s=12, ctx=100):
    """Réplica do StudioPitchNet.f0: blocos de 12 s com 1 s de contexto, hop 10 ms."""
    s = _sess('/home/claude/models/pesto.onnx'); name = s.get_inputs()[0].name
    T = len(x16) // 160 + 1; hz = np.zeros(T, np.float32); cf = np.zeros(T, np.float32); f = 0; step = step_s * 100
    while f < T:
        a = max(0, f - ctx); b = min(T, f + step + ctx); seg = x16[a*160:min(len(x16), b*160)]
        if len(seg) < 640: break
        p, c = s.run(None, {name: seg[None].astype(np.float32)})[:2]
        p = p.reshape(-1); c = c.reshape(-1); e = min(T, f + step)
        for k in range(f, e):
            src = k - a
            if src >= len(p): break
            hz[k] = p[src]; cf[k] = c[src]
        f += step
    return hz, cf

def cached(name, fn):
    p = os.path.join(OUT, name + '.npz')
    if os.path.exists(p):
        d = np.load(p); return d['hz'], d['cf']
    hz, cf = fn(); np.savez(p, hz=hz, cf=cf); return hz, cf

def beats(name):
    b = np.loadtxt(os.path.join(BEATS, name + '.beats'))
    return b[:, 0] / 48000.0

def ref_notes(path, chans):
    m = smf.read(path); d = m['div']; out = []
    for t in m['tracks']:
        for s, e, k, v, ch in t['notes']:
            if ch in chans: out.append((s / d, (e - s) / d, k))
    return sorted(out)

def q2t(q, bt):
    """semínima (índice de batida, fracionário) → segundos no VS (extrapola com o período das pontas)."""
    n = len(bt); i = np.arange(n, dtype=float)
    q = np.asarray(q, float)
    t = np.interp(q, i, bt)
    lo = q < 0; hi = q > n - 1
    t[lo] = bt[0] + q[lo] * (bt[1] - bt[0]); t[hi] = bt[-1] + (q[hi] - (n - 1)) * (bt[-1] - bt[-2])
    return t

def ref_frames(notes_t, T):
    """[(t0, t1, midi)] → midi por quadro de 10 ms (nan = sem voz). Notas sobrepostas: a mais aguda (melodia)."""
    g = np.full(T, np.nan)
    for t0, t1, k in notes_t:
        a = max(0, int(round(t0 * 100))); b = min(T, int(round(t1 * 100)))
        if b > a:
            seg = g[a:b]; g[a:b] = np.where(np.isnan(seg) | (seg < k), k, seg)
    return g

def align_offset(notes_q, bt, est_m, est_v, rng=np.arange(-48, 48.5, 0.5), split=True):
    """Desloca o gabarito (semínimas) pela concordância de classe de altura com o f0 cru (neutro entre variantes).
    split: aceita uma troca de deslocamento (±0,5/±1) num ponto (karaokê com 1 colcheia a menos no meio)."""
    T = len(est_m)
    def score_parts(off_a, off_b=None, cut=None):
        out = 0.0
        for q, d, k in notes_q:
            off = off_a if (cut is None or q < cut) else off_b
            t0, t1 = q2t([q + off, q + d + off], bt)
            a = max(0, int(t0 * 100)); b = min(T, int(t1 * 100))
            if b <= a: continue
            vv = est_v[a:b]; mm = est_m[a:b]
            dd = np.abs(((mm - k) + 6) % 12 - 6)
            out += float(np.sum(vv & (dd < 0.5)))
        return out
    best = max(rng, key=lambda o: score_parts(o))
    res = (best, None, None, score_parts(best))
    if split:
        qs = sorted(set(int(q // 4) * 4 for q, _, _ in notes_q))
        for cut in qs[4:-4:2]:
            for dlt in (-1.0, -0.5, 0.5, 1.0):
                s = score_parts(best, best + dlt, cut)
                if s > res[3] * 1.02 and s > (res[3] if res[1] is not None else 0): res = (best, best + dlt, cut, s)
    return res

def place(notes_q, bt, off):
    a, b, cut, _ = off
    out = []
    for q, d, k in notes_q:
        o = a if (cut is None or q < cut) else b
        t0, t1 = q2t([q + o, q + d + o], bt); out.append((float(t0), float(t1), k))
    return out

def note_metrics(est, ref, tol=0.10, chroma=False):
    """P/R/F1 de notas: ataque ±tol s e altura exata (ou classe). Casamento guloso 1-1."""
    used = set(); hit = 0
    rs = sorted(ref)
    for t0, t1, k in sorted(est):
        best = None
        for j, (r0, r1, rk) in enumerate(rs):
            if j in used or abs(r0 - t0) > tol: continue
            ok = (rk % 12 == k % 12) if chroma else (rk == k)
            if ok and (best is None or abs(r0 - t0) < abs(rs[best][0] - t0)): best = j
        if best is not None: used.add(best); hit += 1
    p = hit / max(1, len(est)); r = hit / max(1, len(ref)); f = 2 * p * r / max(1e-9, p + r)
    return p, r, f, hit

def frame_metrics(est_notes, gref, T):
    em = ref_frames(est_notes, T)
    gv = ~np.isnan(gref); ev = ~np.isnan(em)
    rpa = np.sum(gv & ev & (np.abs(em - gref) < 0.5)) / max(1, gv.sum())
    rca = np.sum(gv & ev & (np.abs(((em - gref) + 6) % 12 - 6) < 0.5)) / max(1, gv.sum())
    vr = np.sum(gv & ev) / max(1, gv.sum()); vfa = np.sum(~gv & ev) / max(1, (~gv).sum())
    return rpa, rca, vr, vfa
