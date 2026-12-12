import sys, numpy as np
sys.path.insert(0, '/home/claude/bench/scripts')
from common import onsets as nat_onsets
import bench74 as B, filters74 as F
def env_of(x, hop=220):
    n = len(x) // hop; x = x[:n * hop].reshape(n, hop); return np.sqrt((x * x).mean(1) + 1e-12)
def prep(song, mixname):
    x = np.load(f'/home/claude/bench/out/{mixname}_mid22.npy').astype(np.float32).ravel()
    return env_of(x), nat_onsets(x, 2.0)
def variants(est, env, on):
    v = {'app atual': est}
    v['a) costura 5 s'] = B.stitch_posthoc(est)[0]
    v['b) harmônicos'] = F.prune_harmonics(est)[0]
    v['c) refratária'] = F.drum_refractory(est)[0]
    v['d) snapping'] = F.snap_onsets(est, on)[0]
    v['e) lacunas+RMS'] = F.gap_stitch(est, env)[0]
    v['e2) cauda RMS'] = F.tail_extend(est, env)[0]
    return v
if __name__ == '__main__':
    for song, mix in [('kiss', 'kissfull'), ('spring', 'springfull')]:
        est, ref, off = B.control(song); env, on = prep(song, mix)
        for name, notes in variants(est, env, on).items():
            rows = [r for r in B.report(song, notes, ref) if r['ref'] > 0 and r['est'] > 0]
            print(f'{song:6s} {name:16s} ' + ' | '.join(f"{r['fam']} {r['f1']:.3f}/{r['f1_off']:.3f}/{r['long_rec']:.2f}" for r in rows))
