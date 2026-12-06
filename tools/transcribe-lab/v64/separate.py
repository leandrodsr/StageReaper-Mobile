import sys, time, numpy as np; sys.path.insert(0,'/home/claude/bench/scripts'); from common import *
s=sess('stagereaper_demucs6_hd'); SEG=343980
for song in (sys.argv[1].split(',') if len(sys.argv)>1 else SONGS):
    x=pcm(song); t0=time.time()
    L=resample(x[:,0],48000,44100); R=resample(x[:,1],48000,44100); n=min(len(L),len(R)); L=np.ascontiguousarray(L[:n]); R=np.ascontiguousarray(R[:n])
    j=lib.tx_job_new(L,R,n,6); K=lib.tx_job_segments(j)
    m=np.zeros(2*SEG,np.float32); sp=np.zeros(4*2048*336,np.float32)
    for k in range(K):
        lib.tx_job_prepare(j,k,m,sp)
        so,wo=s.run(['spec_out','wave_out'],{'mix':m.reshape(1,2,SEG),'spec':sp.reshape(1,4,2048,336)})
        lib.tx_job_consume(j,k,np.ascontiguousarray(so).ravel(),np.ascontiguousarray(wo).ravel())
    n22=int(n*22050/44100)+200
    for i,nm in enumerate(['drums','bass','other','vocals','guitar','piano']):
        b=np.zeros(n22,np.float32); k=lib.tx_job_source(j,i,b,n22); np.save(f'{B}/out/{song}_{nm}.npy',b[:k])
    b=np.zeros(n+100,np.float32); k=lib.tx_job_source44(j,0,b,n+100); np.save(f'{B}/out/{song}_drums44.npy',b[:k])
    lib.tx_job_free(j)
    mid=(x[:,0]+x[:,1])/2; np.save(f'{B}/out/{song}_mid22.npy',resample(mid,48000,22050)); np.save(f'{B}/out/{song}_mix44.npy',resample(mid,48000,44100))
    np.save(f'{B}/out/{song}_mix16.npy',resample(mid,48000,16000))
    print(song,K,'janelas',f'{time.time()-t0:.1f}s',flush=True)
