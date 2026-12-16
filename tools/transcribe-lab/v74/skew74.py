"""v7.4 — auditoria de relógio entre motores (clock skew), medida no áudio real (arquivos protegidos fora do Git).

Todos os motores leem o MESMO PCM do VS (48 kHz) reamostrado por sinc centrado (fase zero); cada um devolve tempos
por contagem de quadros. Aqui medimos o atraso efetivo de cada motor contra o ADTOF (bumbo/caixa) e contra a grade
do Beat This!: mediana da diferença dos pares casados a ±60 ms, nos 3 terços da música (início/meio/fim) para ver
se há deriva. Uso: python3 skew74.py ned|kissfull
"""
import sys, pickle, numpy as np
sys.path.insert(0, '/home/claude/bench/scripts'); sys.path.insert(0, '.')
from common import sess, adtof_spec, adtof_peaks

song = sys.argv[1] if len(sys.argv) > 1 else 'ned'
OUT = '/home/claude/bench/out'


def adtof(name):
    x = np.load(f'{OUT}/{name}.npy').astype(np.float32).ravel()
    A = sess('adtof_frame_rnn').run(None, {'spec': adtof_spec(x)[None, :, :, None]})[0][0]
    return [(float(t), int(k)) for t, k, v in adtof_peaks(A)]


def pair_diffs(a, b, tol=0.06):
    """Diferenças b − a dos pares mais próximos (1:1 guloso) a ±tol."""
    b = np.sort(np.asarray(b)); used = np.zeros(len(b), bool); d = []
    for t in np.sort(np.asarray(a)):
        i = np.searchsorted(b, t)
        best = None
        for j in (i - 1, i):
            if 0 <= j < len(b) and not used[j] and abs(b[j] - t) <= tol and (best is None or abs(b[j] - t) < abs(b[best] - t)): best = j
        if best is not None: used[best] = True; d.append((t, b[best] - t))
    return np.array(d)


def thirds(d, dur):
    out = []
    for k in range(3):
        m = (d[:, 0] >= k * dur / 3) & (d[:, 0] < (k + 1) * dur / 3) if len(d) else []
        out.append(f'{1000 * np.median(d[m, 1]):+5.1f} ms (n={int(m.sum())})' if len(d) and m.sum() > 5 else '  —  ')
    return ' | '.join(out)


ad = adtof(f'{song}_drums44')
dur = max(t for t, _ in ad)
kick = [t for t, k in ad if k == 36]; snare = [t for t, k in ad if k == 38]
print(f'{song}: ADTOF (stem bateria) {len(ad)} golpes, {dur:.0f} s — atraso de cada motor contra o ADTOF (início | meio | fim)')
ad_mix = adtof(f'{song}_mix44')
d = pair_diffs(kick + snare, [t for t, k in ad_mix if k in (36, 38)]); print(f'  ADTOF mix completa   : {thirds(d, dur)}')
try:
    mus, _ = pickle.load(open(f'{OUT}/mus_{song}_medium_app.pkl', 'rb'))
    mk = [n[2] for n in mus if n[0] == 128 and n[1] in (35, 36)]; ms = [n[2] for n in mus if n[0] == 128 and n[1] in (38, 40)]
    d = pair_diffs(kick, mk); print(f'  MuScriptor bumbo     : {thirds(d, dur)}')
    d = pair_diffs(snare, ms); print(f'  MuScriptor caixa     : {thirds(d, dur)}')
    bass = [n[2] for n in mus if 32 <= n[0] <= 39]
    d = pair_diffs(kick, bass, 0.05); print(f'  MuScriptor baixo×bumbo: {thirds(d, dur)}')
except FileNotFoundError:
    pass
try:
    bt = np.load(f'{OUT}/{song}_btbeats.npy')
    d = pair_diffs(kick + snare, bt, 0.06); print(f'  Beat This! (50 fps)  : {thirds(d, dur)}   ← quantizado em 20 ms')
except FileNotFoundError:
    pass

# Referência física: subida de energia do stem de bateria (envelope de 1 ms, ponto de 50% da subida até o pico)
x = np.load(f'{OUT}/{song}_drums44.npy').astype(np.float32).ravel()
hop = 44; env = np.sqrt(np.convolve(x * x, np.ones(hop) / hop, 'same')[::hop] + 1e-12)
phys = []
for t in kick + snare:
    i = int(t * 1000)
    a, b = max(0, i - 40), min(len(env), i + 40)
    seg = env[a:b]
    if len(seg) < 10: continue
    pk = int(np.argmax(seg)); lo = float(np.min(seg[:pk + 1])) if pk > 0 else float(seg[0])
    half = lo + 0.5 * (seg[pk] - lo)
    k = next((j for j in range(pk + 1) if seg[j] >= half), pk)
    phys.append((a + k) / 1000.0)
d = pair_diffs(phys, kick + snare, 0.04); print(f'  ADTOF × subida física : {thirds(d, dur)}  (positivo = ADTOF depois da subida)')
try:
    d = pair_diffs(phys, mk + ms, 0.06); print(f'  MuScriptor × física  : {thirds(d, dur)}')
except NameError:
    pass
