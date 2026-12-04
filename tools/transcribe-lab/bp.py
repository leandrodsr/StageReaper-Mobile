"""Bancada 7.4: Basic Pitch (ONNX) + pós-processamento fiel ao basic_pitch/note_creation.py.
Uso como módulo: run_bp(mono22050) -> (note, onset, contour); notes(...) -> lista (ini_s, fim_s, midi, amp)
"""
import numpy as np, onnxruntime as ort, time, scipy.signal as ss

MODEL = __import__('os').environ.get('BP_MODEL', 'nmp.onnx')
SR = 22050; HOP = 256; NS = 43844; FPS = 86; ANNOT = 172; OLAP = 30
OLAP_LEN = OLAP * HOP; WIN_HOP = NS - OLAP_LEN
_sess = None

def sess():
    global _sess
    if _sess is None:
        o = ort.SessionOptions(); o.intra_op_num_threads = 2
        _sess = ort.InferenceSession(MODEL, o)
    return _sess

def run_bp(x):
    x = x.astype(np.float32)
    orig = len(x)
    x = np.concatenate([np.zeros(OLAP_LEN // 2, np.float32), x])
    wins = []
    for i in range(0, len(x), WIN_HOP):
        w = x[i:i + NS]
        if len(w) < NS: w = np.pad(w, (0, NS - len(w)))
        wins.append(w)
    s = sess(); outs = {'note': [], 'onset': [], 'contour': []}
    t0 = time.time()
    for b in range(0, len(wins), 8):
        batch = np.stack(wins[b:b + 8])[:, :, None]
        c, n, o = s.run(['StatefulPartitionedCall:0', 'StatefulPartitionedCall:1', 'StatefulPartitionedCall:2'], {'serving_default_input_2:0': batch})
        outs['note'].append(n); outs['onset'].append(o); outs['contour'].append(c)
    dt = time.time() - t0
    res = {}
    n_exp = orig / WIN_HOP; per = ANNOT - OLAP
    for k, v in outs.items():
        v = np.concatenate(v)[:, OLAP // 2:-(OLAP // 2), :]
        v = v.reshape(-1, v.shape[2])
        res[k] = v[:int(n_exp * per)]
    return res, dt

def frames_to_time(n):
    t = np.arange(n) * HOP / SR
    wn = np.floor(np.arange(n) / ANNOT)
    off = (HOP / SR) * (ANNOT - (NS / HOP)) + 0.0018
    return t - off * wn

def notes(res, onset_thresh=0.5, frame_thresh=0.3, min_len=11, min_midi=None, max_midi=None, melodia=True, energy_tol=11):
    frames = res['note'].copy(); onsets = res['onset'].copy()
    n = frames.shape[0]
    if min_midi is not None: onsets[:, :min_midi - 21] = 0; frames[:, :min_midi - 21] = 0
    if max_midi is not None: onsets[:, max_midi - 21:] = 0; frames[:, max_midi - 21:] = 0
    # onsets inferidos
    diffs = []
    for d in (1, 2):
        fa = np.concatenate([np.zeros((d, frames.shape[1])), frames])
        diffs.append(fa[d:] - fa[:-d])
    fd = np.min(diffs, axis=0); fd[fd < 0] = 0; fd[:2] = 0
    mx = fd.max()
    if mx > 0: fd = onsets.max() * fd / mx
    onsets = np.maximum(onsets, fd)
    pk = np.zeros_like(onsets)
    p = ss.argrelmax(onsets, axis=0)
    pk[p] = onsets[p]
    ti, fi = np.where(pk >= onset_thresh)
    ti = ti[::-1]; fi = fi[::-1]
    rem = frames.copy(); ev = []
    for s, f in zip(ti, fi):
        if s >= n - 1: continue
        i = s + 1; k = 0
        while i < n - 1 and k < energy_tol:
            k = k + 1 if rem[i, f] < frame_thresh else 0
            i += 1
        i -= k
        if i - s <= min_len: continue
        rem[s:i, f] = 0
        if f < 87: rem[s:i, f + 1] = 0
        if f > 0: rem[s:i, f - 1] = 0
        ev.append((s, i, f + 21, float(np.mean(frames[s:i, f]))))
    if melodia:
        while rem.max() > frame_thresh:
            im, f = np.unravel_index(np.argmax(rem), rem.shape)
            rem[im, f] = 0
            i = im + 1; k = 0
            while i < n - 1 and k < energy_tol:
                k = k + 1 if rem[i, f] < frame_thresh else 0
                rem[i, f] = 0
                if f < 87: rem[i, f + 1] = 0
                if f > 0: rem[i, f - 1] = 0
                i += 1
            ie = i - 1 - k
            i = im - 1; k = 0
            while i > 0 and k < energy_tol:
                k = k + 1 if rem[i, f] < frame_thresh else 0
                rem[i, f] = 0
                if f < 87: rem[i, f + 1] = 0
                if f > 0: rem[i, f - 1] = 0
                i -= 1
            ist = i + 1 + k
            if ie - ist <= min_len: continue
            ev.append((ist, ie, f + 21, float(np.mean(frames[ist:ie, f]))))
    t = frames_to_time(n + 1)
    return [(t[a], t[b], m, amp) for a, b, m, amp in ev]
