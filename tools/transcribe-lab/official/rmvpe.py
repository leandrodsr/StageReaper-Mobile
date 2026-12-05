"""RMVPE (RVC, MIT) em ONNX: mel 128 (16 kHz, n_fft 1024, salto 160, HTK 30–8000 Hz, log(max(x,1e-5))) → saliência 360."""
import numpy as np, onnxruntime as ort, sys
sys.path.insert(0, '/home/claude/bench'); import txlib
def htk_fb(sr=16000, n_fft=1024, n_mels=128, fmin=30, fmax=8000):
    hz2 = lambda f: 2595 * np.log10(1 + f / 700); mel2 = lambda m: 700 * (10 ** (m / 2595) - 1)
    fr = np.linspace(0, sr / 2, n_fft // 2 + 1); pts = mel2(np.linspace(hz2(fmin), hz2(fmax), n_mels + 2))
    fb = np.zeros((n_mels, len(fr)))
    for i in range(n_mels):
        l, c, r = pts[i:i + 3]; fb[i] = np.maximum(0, np.minimum((fr - l) / (c - l), (r - fr) / (r - c)))
    fb *= (2.0 / (pts[2:] - pts[:-2]))[:, None]   # librosa norm="slaney" (padrão do RVC)
    return fb.astype(np.float32)
FB = htk_fb(); _s = None
CENTS = 20 * np.arange(360) + 1997.3794084376191
def f0(x44, chunk_s=20.0):
    global _s
    if _s is None:
        o = ort.SessionOptions(); o.intra_op_num_threads = 2; _s = ort.InferenceSession('/home/claude/models5/rmvpe.onnx', o)
    x = txlib.resample(np.ascontiguousarray(x44, np.float32), 44100, 16000)
    n, hop = 1024, 160; win = np.hanning(n + 1)[:-1].astype(np.float32)
    xp = np.pad(x, (n // 2, n // 2), mode='reflect'); F = 1 + (len(xp) - n) // hop
    hz = np.zeros(F); conf = np.zeros(F); step = int(chunk_s * 100)
    for a in range(0, F, step):
        b = min(F, a + step); idx = np.arange(n)[None] + hop * np.arange(a, b)[:, None]
        mag = np.abs(np.fft.rfft(xp[idx] * win, axis=1)).astype(np.float32)
        mel = np.log(np.maximum(mag @ FB.T, 1e-5)).T[None]                    # [1, 128, T]
        T = mel.shape[-1]; pad = (32 - T % 32) % 32
        mel = np.pad(mel, ((0, 0), (0, 0), (0, pad)), mode='constant')
        sal = _s.run(None, {'input': mel.astype(np.float32)})[0][0][:T]       # [T, 360]
        cen = sal.argmax(1); out = np.zeros(T)
        for t in range(T):
            lo, hi = max(0, cen[t] - 4), min(360, cen[t] + 5); w = sal[t, lo:hi]
            out[t] = (w * CENTS[lo:hi]).sum() / max(w.sum(), 1e-9)
        hz[a:b] = 10 * 2 ** (out / 1200); conf[a:b] = sal.max(1)
    return 69 + 12 * np.log2(np.maximum(hz, 1e-3) / 440), conf
