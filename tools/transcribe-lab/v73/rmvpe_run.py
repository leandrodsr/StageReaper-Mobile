import os, sys, time, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common73 import *
import rmvpe73
for name, stem in [('kiss','kissfull_vocals'),('spring','springfull_other')]:
    x16 = to16k(np.load(f'{OUT}/{stem}.npy').astype(np.float32)); t=time.time()
    hz, cf = cached(f'{name}_rmvpe73', lambda: rmvpe73.f0(x16, '/home/claude/models5/rmvpe.onnx'))
    print(name, 'rmvpe', time.time()-t, 's', flush=True)
