import numpy as np
from scipy.ndimage import median_filter
from scipy.signal import stft, istft
def hpss(x, sr=22050, n=2048, hop=512, kh=17, kp=17, power=2.0):
    f, t, Z = stft(x, sr, nperseg=n, noverlap=n - hop); S = np.abs(Z)
    H = median_filter(S, size=(1, kh)); P = median_filter(S, size=(kp, 1))
    Mh = H ** power / (H ** power + P ** power + 1e-12); Mp = 1 - Mh
    _, h = istft(Z * Mh, sr, nperseg=n, noverlap=n - hop); _, p = istft(Z * Mp, sr, nperseg=n, noverlap=n - hop)
    return h[:len(x)].astype(np.float32), p[:len(x)].astype(np.float32)
