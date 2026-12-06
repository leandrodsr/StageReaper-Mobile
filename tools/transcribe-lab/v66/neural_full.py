import sys; sys.path.insert(0,'/home/claude/bench/scripts'); sys.path.insert(0,'/home/claude/bench/v65')
import numpy as np
from common import *
from beats import detect, fiterr
import delivered as D
from ev import *
from mus65 import gtp, mus
from collections import defaultdict
import json
for song in ['kissfull','springfull']:
    pk,bpm,stable,cv,down=detect(np.load(f'{B}/out/{song}_mid22.npy'))
    bm=np.loadtxt(f'{V}/{song}.beats')[:,0]/48000; ref=60/np.median(np.diff(bm))
    on=onsets(np.load(f'{B}/out/{song}_drums.npy'),2.0)
    print(song,'BeatThis bpm %.2f est %s cv %.3f | beatmap %.2f | err map %.3f neural %.3f -> %s'%(bpm,stable,cv,ref,fiterr(on,bm),fiterr(on,pk),'NEURAL' if stable and fiterr(on,pk)<0.75*fiterr(on,bm) else '.beatmap'))
    # erro absoluto da grade neural vs a grade do .beatmap (batida mais próxima)
    d=[min(abs(bm-t)) for t in pk if bm[0]<t<bm[-1]]; print('   |neural - beatmap| mediana %.1f ms p90 %.1f ms'%(1000*np.median(d),1000*np.percentile(d,90)))
    np.save(f'{V}/{song}_bt_full.npy',pk)
