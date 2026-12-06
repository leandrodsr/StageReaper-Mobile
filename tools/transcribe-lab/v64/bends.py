"""v6.4 — Bends e vibrato pelo PESTO no stem de guitarra (trechos monofônicos)."""
import numpy as np
def cents_track(hz,cf,s,e,pitch,thr=0.5):
    a=int(s*100); b=int(e*100); h=hz[a:b]; c=cf[a:b]
    ok=(c>=thr)&(h>20)
    ct=np.full(len(h),np.nan); ct[ok]=1200*np.log2(h[ok]/(440*2**((pitch-69)/12)))
    # dobra de oitava do PESTO: traz para ±600 cents
    ct=np.where(ct>600,ct-1200,ct); ct=np.where(ct<-600,ct+1200,ct)
    return ct
def detect(hz,cf,s,e,pitch):
    """→ ('bend', semitons 1|2|3) | ('vibrato', amplitude cents, Hz) | None"""
    ct=cents_track(hz,cf,s,e,pitch)[2:]   # pula o ataque (2 quadros)
    v=ct[~np.isnan(ct)]
    if len(v)<12 or np.mean(~np.isnan(ct))<0.6: return None
    # suaviza 30 ms
    k=3; sm=np.convolve(v,np.ones(k)/k,mode='valid')
    st=np.where(np.abs(sm)<=100)[0]          # primeiro quadro já assentado na nota (ataque fica de fora)
    if len(st)==0: return None
    sm=sm[st[0]:]
    if len(sm)<12: return None
    base=float(np.clip(np.median(sm[:6]),-50,50))
    rise=sm-base
    # 1) vibrato primeiro: oscilação periódica 3–8 Hz, amplitude 20–100 cents, ≥ 2 ciclos
    if len(sm)>=30:
        w=min(25,len(sm)//2*2-1)
        d=sm-np.convolve(sm,np.ones(w)/w,mode='same'); d=d[w//2:len(d)-w//2]
        if len(d)>=20:
            amp=(np.percentile(d,90)-np.percentile(d,10))/2
            sp=np.abs(np.fft.rfft((d-d.mean())*np.hanning(len(d)),n=512)); fr=np.fft.rfftfreq(512,0.01)
            band=(fr>=3)&(fr<=8); f=fr[band][np.argmax(sp[band])]
            cyc=len(d)*0.01*f
            if 20<=amp<=100 and cyc>=2 and sp[band].max()>2.0*np.median(sp[(fr>0.5)&(fr<20)]):
                return ('vibrato',round(float(amp)),round(float(f),1))
    # 2) bend: sobe ≥ 80 cents e fica lá por ≥ 60 ms (6 quadros seguidos)
    hi=rise>=80; run=0; best=0
    for i,h in enumerate(hi):
        run=run+1 if h else 0
        if run>=6: best=max(best,float(np.median(rise[i-5:i+1])))
    if best>0: return ('bend',int(np.clip(round(best/100),1,3)))
    return None
