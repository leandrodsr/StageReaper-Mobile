import sys, numpy as np
sys.path.insert(0,'/home/claude/bench/audit75'); sys.path.insert(0,'/home/claude/bench/scripts')
from prep import app48
from common import resample
mp3='/mnt/user-data/uploads/b2e84111-02_-_When_The_Lights_Are_Down_Feat._Jens_Johannson.mp3'
y=app48(mp3); mono=(y.sum(1)/(2*32768.0)).astype(np.float32); mono.tofile('kamelot_48.f32')
print('dur',len(mono)/48000)
np.save('kamelot_mid22.npy',resample(mono,48000,22050)); np.save('kamelot_mix44.npy',resample(mono,48000,44100))
