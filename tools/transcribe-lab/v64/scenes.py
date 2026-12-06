"""Cenas sintéticas com gabarito exato (GeneralUser GS no TinySoundFont): solo de guitarra com bends/vibrato e voz com
vibrato, sobre bateria + baixo a 100 BPM. Gera eventos, renderiza e salva gabarito (json) + misturas PCM 48k."""
import json, subprocess, numpy as np, math, random, sys
sys.path.insert(0,'/home/claude/bench/scripts'); from common import resample
D='/home/claude/bench/synth'; SF='/home/claude/models/gugs.sf2'; BPM=100.0; Q=60/BPM; DUR=20.0
random.seed(7)
def render(ev,name):
    with open(f'{D}/{name}.ev','w') as f:
        for e in ev: f.write(f'{e[0]:.5f} {e[1]} {e[2]} {e[3]} {e[4]}\n')
    subprocess.run([f'{D}/render',SF,f'{D}/{name}.ev',f'{D}/{name}.f32',str(DUR)],check=True)
    return np.fromfile(f'{D}/{name}.f32',np.float32)
def wheel(c): return int(max(0,min(16383,8192+c/1200*8192)))  # faixa de 12 semitons → c em cents
def backing():
    ev=[(0,9,'P',0,0),(0,1,'P',33,0)]
    t=0; bars=int(DUR/(4*Q))
    roots=[40,40,45,43]
    for b in range(bars):
        for k in range(8):
            tt=(b*8+k)*Q/2
            ev+= [(tt,9,'N',42,70),(tt+0.05,9,'O',42,0)]
            if k in (0,3,4): ev+=[(tt,9,'N',36,110),(tt+0.05,9,'O',36,0)]
            if k in (2,6): ev+=[(tt,9,'N',38,105),(tt+0.05,9,'O',38,0)]
        r=roots[b%4]
        for k in range(4):
            tt=(b*4+k)*Q; ev+=[(tt,1,'N',r,95),(tt+Q*0.9,1,'O',r,0)]
    return ev
def lead(prog, scale, lens, bend_every, vib_min, vib_cents, rate, vel=100):
    ev=[(0,0,'P',prog,0),(0,0,'R',12,0),(0,0,'W',8192,0)]; gt=[]; t=Q*1  # entra no 2º tempo
    i=0
    while t<DUR-2:
        L=random.choice(lens)*Q; p=random.choice(scale)
        rest=random.random()<0.15
        if rest: t+=Q/2; continue
        end=t+L*0.95; ann={'onset':round(t,4),'offset':round(end,4),'pitch':p}
        ev.append((t,0,'N',p,vel))
        if bend_every and i%bend_every==bend_every-1 and L>=Q:
            semis=random.choice([1,2,3]); ann['bend']=semis
            # pré-nota 80 ms, sobe em 120 ms, segura
            for k in range(13):
                tt=t+0.08+0.12*k/12; ev.append((tt,0,'W',wheel(100*semis*k/12),0))
            ev.append((end,0,'W',8192,0))
        elif L>=vib_min:
            ann['vibrato']=1
            k=0; tt=t+0.25
            while tt<end:
                ev.append((tt,0,'W',wheel(vib_cents*math.sin(2*math.pi*rate*(tt-t-0.25))),0)); tt+=0.01
            ev.append((end,0,'W',8192,0))
        ev.append((end,0,'O',p,0)); gt.append(ann); t+=L; i+=1
    return ev,gt
def to_pcm(x,name):
    y=resample(x,44100,48000); y=y/max(1e-9,np.abs(y).max()*1.05); st=np.stack([y,y],1)
    (st*32767).astype(np.int16).tofile(f'/home/claude/bench/clips/{name}_clip.pcm')
bk=render(backing(),'backing')
scenes={
 'solo': lead(29,[64,67,69,71,72,74,76,79,81],[0.5,0.5,1,1,2,3],3,2*Q,45,5.5),
 'canto': lead(53,[57,59,60,62,64,65,67,69],[1,1,2,2,3,4],0,1.5*Q,50,5.5,vel=110),
}
for name,(ev,gt) in scenes.items():
    x=render(ev,name); g=np.sqrt((bk**2).mean())/np.sqrt((x**2).mean())*1.0  # instrumento no nível do acompanhamento
    to_pcm(x,name+'limpo'); to_pcm(x*g+bk,name+'mix')
    json.dump(gt,open(f'{D}/{name}_gt.json','w'))
    print(name,len(gt),'notas;',sum('bend' in n for n in gt),'bends;',sum('vibrato' in n for n in gt),'vibratos')
