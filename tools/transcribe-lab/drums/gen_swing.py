"""Levada em semicolcheias suingadas (0, 1/3, 1/2, 5/6) e compassos em tercinas — verdade para figuras ternárias."""
import numpy as np, sys
sys.path.insert(0, '/home/claude/bench'); import ref
beats_path, out, seconds, seed = sys.argv[1], sys.argv[2], float(sys.argv[3]), int(sys.argv[4])
frames, q = ref.load_grid(beats_path); rng = np.random.default_rng(seed)
ev = []
def hit(qq, n, v):
    t = float(np.interp(qq, q, frames) / 48000.0) + rng.normal(0, 0.004)
    if 0.05 < t < seconds - 1.0: ev.append((t, n, int(np.clip(v + rng.normal(0, 8), 20, 127)), qq))
for bar in range(int(q.max() // 4)):
    b = bar * 4; mode = (bar // 4) % 3   # 0 reto, 1 semicolcheia suingada, 2 tercinas de colcheia
    if bar % 4 == 0: hit(b, 49, 110)
    for beat in range(4):
        bb = b + beat
        pos = {0: [0, .25, .5, .75], 1: [0, 1/3, .5, 5/6], 2: [0, 1/3, 2/3]}[mode]
        for k, p in enumerate(pos):
            if not (bar % 4 == 0 and beat == 0 and p == 0): hit(bb + p, 42, 80 if p == 0 else 55)
        if beat in (1, 3): hit(bb, 38, 110)
        if beat in (0, 2): hit(bb, 36, 105)
        if mode == 1 and beat == 2: hit(bb + 1/3, 36, 95)
        if mode == 2 and beat == 3: hit(bb + 2/3, 38, 90)
ev.sort()
with open(out, 'w') as f:
    for t, n, v, qq in ev: f.write(f'{t:.5f} {n} {v} {qq:.6f}\n')
print(len(ev))
