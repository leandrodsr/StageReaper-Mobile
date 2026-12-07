"""Réplica fiel (fora do repo) de TxScoreBuilder.build + StudioMidiImport.toScore + StudioFretResolver:
o que o app entrega ao alphaTab, convertido de volta a segundos pelos sync points (1 por compasso)."""
import sys, math, numpy as np, pickle
sys.path.insert(0, '/home/claude/bench/v65'); sys.path.insert(0, '/home/claude/bench/scripts')
from ev import *
from mus65 import mus, gtp, OFF

TPQ = 960; U = 12; LOOK = 0.06

def peaks(act, thr=(0.11, 0.24, 0.32, 0.11, 0.30), refr=0.05):
    keys = [36, 38, 47, 42, 49]; out = []; F = act.shape[0]
    for c in range(5):
        a = act[:, c].astype(np.float64); cs = np.concatenate([[0], np.cumsum(a)])
        l = np.maximum(0, np.arange(F) - 10); h = np.minimum(F, np.arange(F) + 2); avg = (cs[h] - cs[l]) / 12
        det = np.where(a >= avg + thr[c], a, 0.0); last = -1e9
        for t in range(F):
            v = det[t]
            if v <= 0: continue
            if any(det[k] > v for k in range(max(0, t - 2), min(F - 1, t + 1) + 1)): continue
            sec = t / 100
            if sec - last <= refr: continue
            last = sec; out.append((sec, keys[c]))
    return sorted(out)

class TxGrid:
    def __init__(self, beats_frames, barQ=4.0):
        self.f = np.asarray(beats_frames, float); self.qp = np.arange(len(self.f), dtype=float); self.barQ = barQ
        d = np.diff(self.f) / 48000; self.bpm = 60 / np.median(d)
    def quarterAt(self, sec):
        f = sec * 48000; F = self.f; n = len(F)
        if f <= F[0]: a, b = 0, 1
        elif f >= F[-1]: a, b = n - 2, n - 1
        else: a = int(np.searchsorted(F, f, 'right') - 1); b = a + 1
        return self.qp[a] + (f - F[a]) * (self.qp[b] - self.qp[a]) / (F[b] - F[a])
    def secAtQuarter(self, q):  # sync point por compasso, linear entre compassos (alphaTab)
        F = self.f; n = len(F); bq = self.barQ
        k = math.floor(q / bq); a = int(k * bq); b = int((k + 1) * bq)
        def fr(i):
            if 0 <= i < n: return F[i]
            if i < 0: return F[0] + i * (F[1] - F[0])
            return F[-1] + (i - n + 1) * (F[-1] - F[-2])
        fa, fb = fr(a), fr(b)
        return (fa + (q - a) * (fb - fa) / (b - a)) / 48000

TUN = {'GUITAR': [40, 45, 50, 55, 59, 64], 'BASS': [28, 33, 38, 43]}
def lcost(fr):
    fretted = [x for x in fr if x > 0]; span = (max(fretted) - min(fretted)) if len(fretted) > 1 else 0
    c = span * 1.5 + sum((x - 12) * 0.35 for x in fr if x > 12)
    if span > 4: c += (span - 4) * 6.0
    used = [i for i, x in enumerate(fr) if x >= 0]
    if len(used) > 1:
        c += 4.0 * ((max(used) - min(used) + 1) - len(used))
        fd = [fr[i] for i in used if fr[i] > 0]; opens = sum(1 for i in used if fr[i] == 0)
        if fd and min(fd) > 4: c += 3.0 * opens
        c += opens + 0.3 * min(used)
    return c
def cands(keys, tun, maxf=24):
    S = len(tun); srt = sorted(set(keys), reverse=True)[:S]; out = []; fr = [-1] * S
    def place(i):
        if len(out) > 400: return
        if i == len(srt): out.append(tuple(fr)); return
        for s in range(S):
            if fr[s] >= 0: continue
            f = srt[i] - tun[s]
            if f < 0 or f > maxf: continue
            fr[s] = f; place(i + 1); fr[s] = -1
    place(0)
    if not out:
        k = srt[0]
        while k < tun[0]: k += 12
        while k - tun[-1] > maxf: k -= 12
        fb = [-1] * S
        for s in range(S - 1, -1, -1):
            f = k - tun[s]
            if 0 <= f <= maxf: fb[s] = f; break
        return [tuple(fb)], True
    return sorted(out, key=lcost)[:24], False

def pitches(fr, tun): return sorted(tun[i] + f for i, f in enumerate(fr) if f >= 0)

def beat_modes(qs):
    by = {}
    for x in qs: by.setdefault(math.floor(x + LOOK), []).append(x)
    GS = [0, .25, .5, .75, 1]; GT = [0, 1/3, 2/3, 1]; GX = [0, 1/6, 1/3, .5, 2/3, 5/6, 1]
    cost = lambda f, g: sum(min((a - x) ** 2 for a in g) for x in f)
    out = {}
    for b, xs in by.items():
        f = [x - b for x in xs]
        odd = sum(1 for x in f if any(abs(x - o) < .06 for o in (1/6, 1/3, 2/3, 5/6)) and not any(abs(x - s) <= .06 for s in GS))
        if odd == 0: continue
        cs, ct, cx = cost(f, GS), cost(f, GT), cost(f, GX)
        if ct < .5 * cs and ct <= 1.5 * cx: out[b] = 3
        elif cx < .5 * cs: out[b] = 6
    return out if len(out) >= max(4, 0.05 * len(by)) else {}

MODE='drums'
FILL={'DRUMS':4,'GUITAR':4,'BASS':4,'VOCALS':4}
PERPART=False
TUPFILL='same'   # same | zero | step
def build(grid, parts, stats):
    """parts: [(PART, [(start,end,key)])] → {PART: [(slotStart, slotEnd, keys, tied?)]}, q0"""
    minQ = min(grid.quarterAt(s) for _, L in parts for s, e, k in L)
    barQ = grid.barQ; firstBar = max(-64, min(0, math.floor(minQ / barQ + 1e-6))); q0 = firstBar * barQ
    tick = lambda sec: (lambda v: -1 if v < 0 else int(v))((grid.quarterAt(sec) - q0) * TPQ)
    notes = []
    for ti, (p, L) in enumerate(parts):
        for s, e, k in L:
            ts = tick(s)
            if ts < 0: stats[p]['antes_q0'] += 1; continue
            notes.append((ts, max(ts + TPQ // 8, tick(e)), k, p))
    modes = {} if MODE=='off' else beat_modes([n[0] / TPQ for n in notes if (n[3] == 'DRUMS' if MODE=='drums' else True)])
    stats['_tuplet_beats'] = len(modes)
    step = lambda b: {3: 4, 6: 2}.get(modes.get(b), 3)
    def q(t):
        x = t / TPQ; b = math.floor(x + LOOK); st = step(b)
        return b * U + int(round((x - b) * U / st)) * st   # roundToLong ~ round half up; diferença desprezível
    lastSlot = max(max(q(e), q(s) + 1) for s, e, k, p in notes)
    blen = int(barQ * U); endSlot = math.ceil(lastSlot / blen) * blen
    out = {}
    for p, _ in parts:
        mine = [n for n in notes if n[3] == p]
        if PERPART and p!='DRUMS':
            pm = beat_modes([n[0] / TPQ for n in mine]); step = (lambda pm: (lambda b: {3: 4, 6: 2}.get(pm.get(b, modes.get(b)), 3)))(pm)
            def q(t, step=step):
                x = t / TPQ; b = math.floor(x + LOOK); st = step(b)
                return b * U + int(round((x - b) * U / st)) * st
        if not mine: continue
        by = {}
        for s, e, k, _ in mine: by.setdefault(q(s), []).append((s, e, k))
        ons = sorted(by)
        stats[p]['notas_in'] = len(mine)
        stats[p]['fundidas_mesma_casa'] = len(mine) - sum(len(set(k for _, _, k in by[o])) for o in ons)
        chords = [sorted(set(k for _, _, k in by[o])) for o in ons]
        fing = None
        if p in TUN:
            tun = TUN[p]; C = []; collapsed = 0
            for ch in chords:
                c, fb = cands(ch, tun); C.append(c)
                if fb: collapsed += 1; stats[p]['notas_perdidas_traste'] += len(ch) - 1; stats[p]['oitavadas_traste'] += 1
            # Viterbi
            cost = [[lcost(c) for c in C[0]]]; back = [[0] * len(C[0])]
            def pos(f): fd = [x for x in f if x > 0]; return sum(fd) / len(fd) if fd else 0.0
            def shape(f):
                u = [i for i, x in enumerate(f) if x >= 0]
                if len(u) < 2: return None
                s0 = min(u); f0 = min(f[i] for i in u); return tuple((i - s0, f[i] - f0) for i in u)
            def tc(a, b):
                c = 0.0 if not [x for x in a if x > 0] or not [x for x in b if x > 0] else abs(pos(a) - pos(b)) * 1.2
                sa, sb = shape(a), shape(b)
                if sa is not None and sb is not None and sa != sb: c += 2.5
                return c
            for i in range(1, len(C)):
                row = []; bk = []
                for b in C[i]:
                    best = min(range(len(C[i - 1])), key=lambda k: cost[-1][k] + tc(C[i - 1][k], b))
                    row.append(cost[-1][best] + tc(C[i - 1][best], b) + lcost(b)); bk.append(best)
                cost.append(row); back.append(bk)
            j = min(range(len(C[-1])), key=lambda k: cost[-1][k]); fing = [None] * len(C)
            for i in range(len(C) - 1, -1, -1): fing[i] = C[i][j]; j = back[i][j]
            chords = [pitches(f, tun) for f in fing]
        segs = []; cursor = 0
        fillu = FILL[p] * 3
        for i, o in enumerate(ons):
            s = min(o, endSlot - 1)
            if s < cursor: stats[p]['ataques_descartados_cursor'] += 1; continue
            maxEnd = max(q(e) for _, e, _ in by[o]); nxt = ons[i + 1] if i + 1 < len(ons) else endSlot
            e0 = max(s + step(s // U), min(maxEnd, nxt, endSlot)); e = e0
            fu = fillu
            if p in ('GUITAR','BASS') and step(s // U) != 3 and TUPFILL != 'same': fu = 0 if TUPFILL == 'zero' else step(s // U)
            if 0 < nxt - e <= fu: e = min(nxt, endSlot); stats[p]['legato_estendidas'] += 1
            if maxEnd > nxt: stats[p]['cortadas_no_proximo'] += 1
            segs.append((s, e, chords[i], maxEnd))
            cursor = e
        out[p] = segs
    return out, q0, firstBar

def run(song, src=''):
    P, info = mus(song, src)
    beats = np.loadtxt(f'{V}/{song}.beats')[:, 0]
    grid = TxGrid(beats)
    A = np.load(f'{V}/{song}_adtof.npy'); hits = peaks(A)
    rng = {'GUITAR': (36, 91), 'BASS': (23, 67), 'VOCALS': (36, 88)}
    parts = [('DRUMS', [(t, t + .1, k) for t, k in hits])]
    for p in ['GUITAR', 'BASS', 'VOCALS']:
        L = [(s, e, k) for s, e, k in P.get(p, []) if rng[p][0] <= k <= rng[p][1]]
        parts.append((p, L))
    from collections import defaultdict
    stats = defaultdict(lambda: defaultdict(int))
    segs, q0, fb = build(grid, parts, stats)
    print(song, 'firstBar', fb, 'q0', q0, 'BPM', round(grid.bpm, 2), 'tuplet beats', stats['_tuplet_beats'])
    gmap = {'GUITAR': 'guitar', 'BASS': 'bass', 'VOCALS': 'vocals', 'DRUMS': 'drums'}
    res = {}
    for p, L in parts:
        if p == 'DRUMS' or not gtp(song, gmap[p]): continue
        raw = [(s, k) for s, e, k in L]
        dl = [(grid.secAtQuarter(s / U + q0), k) for s, e, ks, _ in segs.get(p, []) for k in ks]
        g = gtp(song, gmap[p]); G = Grid(beats / 48000)
        r0 = f1(raw, g, G); r1 = f1(dl, g, G)
        # duração: compara a duração entregue com a duração GT casada (mesma altura, ±1/8)
        print(f' {p:7s} cru nota/ritmo {r0[0]}/{r0[1]} n={r0[2]}  ENTREGUE {r1[0]}/{r1[1]} n={r1[2]}  gt={r0[3]}  atraso cru {lag(raw,g)[0]} ms entregue {lag(dl,g)[0]} ms')
        print('        ', dict(stats[p]))
        res[p] = (segs.get(p, []), q0)
    return res, grid, parts, stats

if __name__ == '__main__':
    for s in sys.argv[1].split(','): run(s)
