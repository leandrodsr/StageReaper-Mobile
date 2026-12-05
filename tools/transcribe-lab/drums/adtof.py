"""Porte numpy do front-end + inferência ONNX + peak picking (madmom) do ADTOF Frame_RNN."""
import numpy as np, onnxruntime as ort
SR, HOP, NFFT = 44100, 441, 2048
def filterbank():
    fft_freqs = np.fft.fftfreq(NFFT, 1 / SR)[:NFFT // 2]
    freqs = []; f = 20.0; fac = 2 ** (1 / 12)
    while f <= 20000 * (1 + 1e-12): freqs.append(f); f *= fac
    bins = [int(np.argmin(np.abs(fft_freqs - f))) for f in freqs]
    ub = []; last = -1
    for b in bins:
        if b > last: ub.append(b); last = b
    nf = len(ub) - 2; fb = np.zeros((nf, NFFT // 2), np.float32)
    for i in range(nf):
        l, c, r = ub[i], ub[i + 1], ub[i + 2]
        if r - l < 2: fb[i, l] = 1; continue
        for b in range(l, c): fb[i, b] = (b - l) / (c - l)
        fb[i, c] = 1
        for b in range(c + 1, min(r, NFFT // 2)): fb[i, b] = (r - b) / (r - c)
    s = fb.sum(1, keepdims=True); s[s == 0] = 1
    return (fb / s).astype(np.float32)
FB = filterbank()
def spec(x):
    x = np.pad(x.astype(np.float32), (NFFT // 2, NFFT // 2))
    n = 1 + (len(x) - NFFT) // HOP
    w = np.hanning(NFFT).astype(np.float32)
    idx = np.arange(NFFT)[None] + HOP * np.arange(n)[:, None]
    mag = np.abs(np.fft.rfft(x[idx] * w, axis=1))[:, :NFFT // 2].astype(np.float32)
    return np.log10(1 + mag @ FB.T).astype(np.float32)
_s = None
def act(x, model='/home/claude/models3/adtof_frame_rnn.onnx'):
    global _s
    if _s is None:
        o = ort.SessionOptions(); o.intra_op_num_threads = 2; _s = ort.InferenceSession(model, o)
    S = spec(x)
    return _s.run(None, {'spec': S[None, :, :, None]})[0][0]
LABELS = [35, 38, 47, 42, 49]; THR = [0.22, 0.24, 0.32, 0.22, 0.30]
def peaks_madmom(a, thr, fps=100, pre_avg=0.1, post_avg=0.01, pre_max=0.02, post_max=0.01, combine=0.02):
    from scipy.ndimage import uniform_filter1d, maximum_filter1d
    pa, po = round(pre_avg * fps), round(post_avg * fps)
    L = pa + po + 1; mov = uniform_filter1d(a, L, mode='constant', origin=int(np.floor((pa - po) / 2)))
    det = a * (a >= mov + thr)
    pm, pom = round(pre_max * fps), round(post_max * fps)
    M = pm + pom + 1; mm = maximum_filter1d(det, M, mode='constant', origin=int(np.floor((pm - pom) / 2)))
    det = det * (det == mm)
    idx = np.nonzero(det)[0]; t = idx / fps; out = []
    for x in t:
        if not out or x - out[-1] > combine: out.append(x)
    return np.array(out)
def transcribe(x, offset_frames=0, thr=THR):
    A = act(x); res = []
    for c in range(5):
        for t in peaks_madmom(A[:, c].copy(), thr[c]): res.append((t + offset_frames / 100, LABELS[c]))
    return sorted(res), A
