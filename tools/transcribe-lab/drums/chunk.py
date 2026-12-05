import numpy as np, sys; sys.path.insert(0,'.'); import adtof
def act_chunked(x, core=2600, ctx=200):
    S = adtof.spec(x); T = S.shape[0]; out = np.zeros((T, 5), np.float32)
    if adtof._s is None: adtof.act(x[:44100])
    c0 = 0
    while c0 < T:
        a = max(0, c0 - ctx); b = min(T, c0 + core + ctx + 8)
        y = adtof._s.run(None, {'spec': S[None, a:b, :, None]})[0][0]   # y[i] <-> frame a+i
        e = min(T, c0 + core); n = min(e, a + len(y)) - c0
        out[c0:c0 + n] = y[c0 - a:c0 - a + n]; c0 += core
    return out
