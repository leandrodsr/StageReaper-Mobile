import sys, resource, time, numpy as np
sys.path.insert(0, '/home/claude/stagereaper-mobile/tools/transcribe-lab/muscriptor'); sys.path.insert(0, '/home/claude/bench'); import txlib
from ort_muscriptor import OrtMuScriptor
def rss(): return resource.getrusage(resource.RUSAGE_SELF).ru_maxrss / 1024
x = np.fromfile('/home/claude/bench/vs.pcm', np.int16).reshape(-1, 2).astype(np.float32).mean(1) / 32768
x = txlib.resample(np.ascontiguousarray(x[48000 * 30:48000 * 50]), 48000, 16000)
base = rss()
om = OrtMuScriptor('/home/claude/models5', threads=2, prefix=sys.argv[1]); load = rss()
t0 = time.time(); n = 0
for i in range(3):
    n += len(om.chunk(np.ascontiguousarray(x[i * 80000:(i + 1) * 80000])))
print(sys.argv[1], 'sessão %.0f MB' % (load - base), 'pico total %.0f MB acima da base' % (rss() - base), 'ms/token %.0f' % (1000 * (time.time() - t0) / max(1, n)))
