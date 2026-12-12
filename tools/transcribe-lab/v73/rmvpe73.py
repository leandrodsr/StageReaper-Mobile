"""RMVPE (RVC, MIT) — f0 de referência: mel 128 HTK (16 kHz, n_fft 1024, hop 160, 30–8000 Hz), 360 bins de 20 cents a
partir de 32,70 Hz (C1), média ponderada de 9 bins em torno do máximo. Blocos de 15 s com 0,5 s de sobreposição."""
import numpy as np, onnxruntime as ort
def htk_fb(sr=16000, n_fft=1024, n_mels=128, fmin=30, fmax=8000):
    hz2 = lambda f: 2595 * np.log10(1 + f / 700); mel2 = lambda m: 700 * (10 ** (m / 2595) - 1)
    fr = np.linspace(0, sr / 2, n_fft // 2 + 1); pts = mel2(np.linspace(hz2(fmin), hz2(fmax), n_mels + 2))
    fb = np.zeros((n_mels, len(fr)))
    for i in range(n_mels):
        l, c, r = pts[i:i + 3]; fb[i] = np.maximum(0, np.minimum((fr - l) / (c - l), (r - fr) / (r - c)))
    fb *= (2.0 / (pts[2:] - pts[:-2]))[:, None]
    return fb.astype(np.float32)
FB = htk_fb(); CENTS = 20 * np.arange(360) + 1997.3794084376191; _s = {}
def mel(x16):
    n, hop = 1024, 160; win = np.hanning(n + 1)[:-1].astype(np.float32)
    xp = np.pad(x16, (n // 2, n // 2), mode='reflect'); F = 1 + (len(xp) - n) // hop
    out = np.zeros((128, F), np.float32)
    for a in range(0, F, 2000):
        b = min(F, a + 2000); idx = np.arange(n)[None] + hop * np.arange(a, b)[:, None]
        mag = np.abs(np.fft.rfft(xp[idx] * win, axis=1)).astype(np.float32)
        out[:, a:b] = np.log(np.maximum(mag @ FB.T, 1e-5)).T
    return out
def decode(sal):
    cen = sal.argmax(1); out = np.zeros(len(sal))
    for t in range(len(sal)):
        lo, hi = max(0, cen[t] - 4), min(360, cen[t] + 5); w = sal[t, lo:hi]
        out[t] = (w * CENTS[lo:hi]).sum() / max(w.sum(), 1e-9)
    return 10 * 2 ** (out / 1200), sal.max(1)
def f0(x16, path, chunk_s=15.0, ovl_s=0.5):
    if path not in _s:
        o = ort.SessionOptions(); o.intra_op_num_threads = 2; _s[path] = ort.InferenceSession(path, o)
    s = _s[path]; M = mel(x16); T = M.shape[1]
    step = int(chunk_s * 100); ov = int(ovl_s * 100)
    sal = np.zeros((T, 360), np.float32)
    for a in range(0, T, step):
        a0 = max(0, a - ov); b0 = min(T, a + step + ov); m = M[:, a0:b0][None]
        L = m.shape[-1]; pad = (32 - L % 32) % 32
        m = np.pad(m, ((0, 0), (0, 0), (0, pad)))
        o = s.run(None, {s.get_inputs()[0].name: m.astype(s.get_inputs()[0].type == 'tensor(float16)' and np.float16 or np.float32)})[0][0][:L]
        sal[a:min(T, a + step)] = o[a - a0: a - a0 + min(step, T - a)]
    return decode(sal)
