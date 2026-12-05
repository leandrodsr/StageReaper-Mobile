import numpy as np, sys, ctypes as C
sys.path.insert(0, '/home/claude/bench'); sys.path.insert(0, '.')
import ref, adtof
lib = C.CDLL('/home/claude/bench/libtx_now.so'); P = np.ctypeslib.ndpointer
lib.tx_drums.argtypes = [P(np.float32, flags='C'), C.c_int, C.c_int, P(np.float32, flags='C'), C.c_int]
lib.tx_resample.argtypes = [P(np.float32, flags='C'), C.c_int, C.c_int, C.c_int, P(np.float32, flags='C'), C.c_int]
def res(x, i, o):
    out = np.zeros(int(len(x) * o / i) + 10, np.float32); k = lib.tx_resample(np.ascontiguousarray(x, np.float32), len(x), i, o, out, len(out)); return out[:k]
def before(x44):
    x = res(x44, 44100, 22050); out = np.zeros(300000, np.float32); k = lib.tx_drums(x, len(x), 1, out, 100000)
    h = out[:3 * k].reshape(-1, 3); return [(float(a), int(b)) for a, b, _ in h]
CLS = {'bumbo': {35, 36}, 'caixa': {37, 38, 40}, 'tons': {41, 43, 45, 47, 48, 50}, 'chimbal': {42, 44, 46}, 'pratos': {49, 51, 52, 55, 57}}
def cls(n):
    for k, s in CLS.items():
        if n in s: return k
def match(est, gt, tol):
    est = sorted(est); gt = sorted(gt); used = np.zeros(len(gt), bool); tp = 0; j0 = 0
    for t in est:
        best = -1; bd = tol
        for j in range(len(gt)):
            if gt[j] < t - tol: continue
            if gt[j] > t + tol: break
            if not used[j] and abs(gt[j] - t) <= bd: bd = abs(gt[j] - t); best = j
        if best >= 0: used[best] = True; tp += 1
    return tp, len(est), len(gt)
def f1(tp, ne, ng): p = tp / max(1, ne); r = tp / max(1, ng); return 2 * p * r / max(1e-9, p + r)
def score(hits, gtev, tol=0.05, tmax=1e9):
    out = {}; T = [0, 0, 0]
    for k in CLS:
        e = [t for t, n in hits if cls(n) == k and t < tmax]; g = [t for t, n in gtev if cls(n) == k and t < tmax]
        m = match(e, g, tol); out[k] = f1(*m); T = [a + b for a, b in zip(T, m)]
    out['total'] = f1(*T); return out
def grid_score(hits, gtev, beats, tmax):
    frames, q = ref.load_grid(beats)
    def pos(t): return int(np.round(np.interp(t * 48000, frames, q) * 4))
    E = {(pos(t), cls(n)) for t, n in hits if t < tmax and cls(n)}; G = {(pos(t), cls(n)) for t, n in gtev if t < tmax}
    tp = len(E & G); return f1(tp, len(E), len(G))
