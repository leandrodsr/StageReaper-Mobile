"""Gera levadas de rock GM sobre a grade de batidas real de uma música (verdade de referência de bateria)."""
import numpy as np, sys
sys.path.insert(0, '/home/claude/bench'); import ref
beats_path, out, seconds, seed = sys.argv[1], sys.argv[2], float(sys.argv[3]), int(sys.argv[4])
frames, q = ref.load_grid(beats_path)
rng = np.random.default_rng(seed)
def t_of(qq): return float(np.interp(qq, q, frames) / 48000.0)
ev = []
def hit(qq, n, v):
    t = t_of(qq) + rng.normal(0, 0.004)
    if 0.05 < t < seconds - 1.0: ev.append((t, n, int(np.clip(v + rng.normal(0, 8), 20, 127))))
nbars = int(q.max() // 4)
TOMS = [50, 48, 47, 45, 43, 41]
for bar in range(nbars):
    b = bar * 4; sec = (bar // 8) % 4; last = bar % 8 == 7
    if bar % 8 == 0: hit(b, 49 if sec != 2 else 57, 110)
    # condução
    for e in range(8):
        qq = b + e * 0.5
        if bar % 8 == 0 and e == 0: continue
        if last and e >= 4: continue
        if sec == 0: hit(qq, 42, 85 if e % 2 == 0 else 60)
        elif sec == 1: hit(qq, 51, 80 if e % 2 == 0 else 65)
        elif sec == 2: hit(qq, 46 if e % 2 else 42, 90 if e % 2 else 70)
        else:
            for s in (0, 0.25):
                if not (last and e >= 4): hit(qq + s, 42, 80 if s == 0 else 50)
    # bumbo
    kp = [[0, 2], [0, 1.5, 2], [0, 2, 2.5], [0, 0.75, 2, 2.75]][(bar + sec) % 4]
    for k in kp:
        if not (last and k >= 2): hit(b + k, 36, 105)
    # caixa
    hit(b + 1, 38, 110)
    if not last: hit(b + 3, 38, 110)
    if sec == 3 and not last and bar % 2: hit(b + 2.75, 38, 40)  # nota fantasma
    if last:  # virada de tons em semicolcheias
        style = (bar // 8) % 3
        for i in range(8):
            qq = b + 2 + i * 0.25
            if style == 0: hit(qq, TOMS[min(5, i // 2 + 1)], 100)
            elif style == 1: hit(qq, 38 if i < 4 else TOMS[i - 2], 100)
            else: hit(qq, [38, 48, 45, 41][i % 4], 100); hit(qq, 36, 90) if i % 2 == 0 else None
ev.sort()
with open(out, 'w') as f:
    for t, n, v in ev: f.write(f'{t:.5f} {n} {v}\n')
print(len(ev), 'eventos', nbars, 'compassos')
