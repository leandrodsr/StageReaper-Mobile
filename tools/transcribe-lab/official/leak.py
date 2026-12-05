import numpy as np, sys; sys.path.insert(0,'/home/claude/bench'); import bp as BP
def cross_leak(n, own, others, ratio=1.0, guard=0.0):
    """Remove notas cuja altura soa mais forte em outro stem no mesmo trecho (vazamento do separador)."""
    ft = BP.frames_to_time(own.shape[0]); keep = []
    for row in n:
        s, e, k = row[0], row[1], int(row[2]) - 21
        a = np.searchsorted(ft, s); b = max(a + 1, np.searchsorted(ft, e))
        mine = own[a:b, k].mean()
        best = max(o[a:min(b, o.shape[0]), k].mean() if a < o.shape[0] else 0 for o in others)
        if mine >= ratio * best: keep.append(row)
    return np.array(keep, np.float32).reshape(-1, 4)
