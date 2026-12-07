"""F1: bends/vibrato do PESTO — atual (dobra única) × B (dobra módulo 1200 + rejeição de harmônicos 3 e 5)."""
import sys, json, numpy as np, pickle
sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'/home/claude/bench/scripts')
import bends as BE
from voice64 import pesto
from musan import part_of
O='/home/claude/bench/out'
def track_B(hz,cf,s,e,pitch,thr=0.5):
    a=int(s*100); b=int(e*100); h=hz[a:b]; c=cf[a:b]; ok=(c>=thr)&(h>20)
    ct=np.full(len(h),np.nan); ct[ok]=1200*np.log2(h[ok]/(440*2**((pitch-69)/12)))
    ct=(ct+600)%1200-600                       # módulo: (−600, 600]
    harm=(np.abs(ct+498)<60)|(np.abs(ct-386)<60)   # 3º harmônico (quinta, +1902 → −498) e 5º (terça maior, +2786 → +386)
    ct[harm]=np.nan
    return ct
def detect(hz,cf,s,e,k,mode):
    if mode=='B':
        old=BE.cents_track; BE.cents_track=lambda hz,cf,s,e,p,thr=0.5: track_B(hz,cf,s,e,p,thr)
        try: return BE.detect(hz,cf,s,e,k)
        finally: BE.cents_track=old
    return BE.detect(hz,cf,s,e,k)
def guitar_notes(name):
    notes,_=pickle.load(open(f'{O}/mus_{name}_medium.pkl','rb')); hv=any(52<=n[0]<=54 for n in notes)
    return sorted((s,e,k) for p,k,s,e in notes if part_of(p,hv)=='GUITAR')
def marks(name, mode, f0):
    hz,cf=f0; g=guitar_notes(name); out=[]
    for n in g:
        s,e,k=n
        if e-s<0.15 or any(o is not n and o[0]<e-0.03 and o[1]>s+0.03 for o in g): continue
        m=detect(hz,cf,s,e,k,mode)
        if m: out.append((round(s,2),k,m[0],m[1]))
    return g,out
if __name__=='__main__':
    gt=json.load(open('/home/claude/bench/synth/solo_gt.json'))
    for name in ['kissfull','solomix','sololimpo','guitarra','guitarramix','violao','violaomix','vila','springfull']:
        try: x=np.load(f'{O}/{name}_guitar.npy').astype(np.float32).ravel()
        except FileNotFoundError: continue
        try: guitar_notes(name)
        except FileNotFoundError: continue
        f0=pesto(x)
        for mode in ['atual','B']:
            g,m=marks(name,mode,f0); nb=sum(1 for x in m if x[2]=='bend'); nv=len(m)-nb
            line=f'{name:12s} {mode:5s} guitarra {len(g):5d} notas → bends {nb:3d} vibratos {nv:3d}'
            if name.startswith('solo'):
                tb=tv=fb=fv=0
                for s,k,kind,_ in m:
                    gg=[n for n in gt if abs(n['onset']-s)<0.08 and n['pitch']==k]
                    if kind=='bend': tb+=bool(gg and 'bend' in gg[0]); fb+=not(gg and 'bend' in gg[0])
                    else: tv+=bool(gg and 'vibrato' in gg[0]); fv+=not(gg and 'vibrato' in gg[0])
                line+=f' | gabarito: bends certos {tb}/{sum("bend" in n for n in gt)} falsos {fb}; vibratos certos {tv}/{sum("vibrato" in n for n in gt)} falsos {fv}'
            elif name=='kissfull': line+=' | gabarito sem bends: todos falsos'
            print(line, flush=True)
