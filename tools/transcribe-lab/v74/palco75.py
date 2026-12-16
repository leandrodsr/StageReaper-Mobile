"""v7.5 — Palco: ADTOF no MIX completo (sem separação) + Beat This! refinado → seções compostas e erro de grade.
Valida que o MAPA DO VS pode usar o mesmo pipeline do Estúdio sem HTDemucs (custo de minutos no S25)."""
import sys, time, numpy as np
sys.path.insert(0, '/home/claude/bench/scripts'); sys.path.insert(0, '.')
from common import sess, adtof_spec, adtof_peaks
import refine74 as R
B = '/home/claude/bench/out'
s = sess('adtof_frame_rnn')
for song, tag in (('ned', 'ned'), ('kissfull', 'kissfull'), ('springfull', 'springfull')):
    x = np.load(f'{B}/{song}_mix44.npy')
    if x.ndim > 1: x = x.mean(axis=-1 if x.shape[-1] == 2 else 0)
    t0 = time.time(); A = s.run(None, {'spec': adtof_spec(x)[None, :, :, None]})[0][0]; dt = time.time() - t0
    hits = adtof_peaks(A)[:, 0]
    try: beats = np.load(f'{B}/{tag}_btbeats.npy')
    except Exception: continue
    ref, info = R.refine(beats)
    bars, nb = R.compound_bars(ref, hits)
    stem = np.load(f'{B}/{tag}_drums44.npy'); stem = stem.mean(axis=-1 if stem.ndim > 1 and stem.shape[-1] == 2 else 0) if stem.ndim > 1 else stem
    As = s.run(None, {'spec': adtof_spec(stem)[None, :, :, None]})[0][0]; hs = adtof_peaks(As)[:, 0]
    bars_s, _ = R.compound_bars(ref, hs)
    print(f'{song}: {len(x)/44100:.0f}s ADTOF(mix) {dt:.1f}s hits mix={len(hits)} stem={len(hs)} | bpm {60/R.dominant_period(ref):.2f} '
          f'fill={info} | composto mix={bars} stem={bars_s} | erro mix {R.fit_error(hits, ref):.3f} raw {R.fit_error(hits, beats):.3f}')
