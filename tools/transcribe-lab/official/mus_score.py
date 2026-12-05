"""F1 por faixa das notas do MuScriptor (mesma grade/métricas da bancada oficial)."""
import numpy as np, sys, pickle, json; sys.path.insert(0, '.'); from evalmono import *
GUITAR = {'acoustic_guitar', 'clean_electric_guitar', 'distorted_electric_guitar'}
BASS = {'acoustic_bass', 'electric_bass', 'contrabass'}
KEYS = {'acoustic_piano', 'electric_piano', 'chromatic_percussion', 'organ', 'synth_pad', 'synth_strings', 'string_ensemble', 'brass_section'}
VOICE = {'voice'}
LEAD = {'soprano_and_alto_sax', 'tenor_sax', 'baritone_sax', 'trumpet', 'flutes', 'synth_lead', 'clarinet', 'oboe', 'violin'}
def parts(notes):
    out = {'Bateria': [], 'Baixo': [], 'Guitarra': [], 'Teclado': [], 'Voz / melodia': []}
    has_voice = any(n[3] in VOICE for n in notes)
    for s, e, p, ins in notes:
        if ins == 'drums': out['Bateria'].append((s, e, p))
        elif ins in BASS: out['Baixo'].append((s, e, p))
        elif ins in GUITAR: out['Guitarra'].append((s, e, p))
        elif ins in KEYS: out['Teclado'].append((s, e, p))
        elif ins in VOICE or (not has_voice and ins in LEAD): out['Voz / melodia'].append((s, e, p))
    return {k: np.array(v, np.float32).reshape(-1, 3) for k, v in out.items()}
REFP = {'Bateria': 'drums', 'Baixo': 'bass', 'Guitarra': 'guitar', 'Teclado': 'keys', 'Voz / melodia': 'vocals'}
def score_song(name, notes, lag=0.0):
    song, off, dh = setup(name); qmax = song.q.max()
    gd = [(q, k) for q, k in ref_events(song, 'drums', off) if 0 <= q <= qmax]; lo = min(q for q, _ in gd) - 1; hi = max(q for q, _ in gd) + 1
    res = {}
    for part, arr in parts(notes).items():
        g = [(q, k) for q, k in ref_events(song, REFP[part], off) if 0 <= q <= qmax]
        t = arr[:, 0] - lag
        e = [(q, int(k)) for q, k in zip(quantize(song, t, dh[:, 0]), arr[:, 2]) if lo <= q <= hi] if len(arr) else []
        res[part] = scores(e, g, drums=(part == 'Bateria')) if g else {'nota': None, 'n_est': len(e)}
    return res
if __name__ == '__main__':
    from collections import Counter
    for f in sys.argv[1:]:
        notes, info = pickle.load(open(f, 'rb')); name = f.split('_')[1]
        print(f, info, Counter(n[3] for n in notes).most_common(8))
        for lag in (0.0, 0.02):
            r = score_song(name, notes, lag)
            print(' atraso %.0f ms' % (lag * 1000), {k: ('%.3f/%.3f' % (v['nota'], v['ritmo']) if v.get('nota') is not None else 'sem gabarito %d' % v['n_est']) for k, v in r.items()})
