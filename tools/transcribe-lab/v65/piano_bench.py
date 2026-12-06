"""Transkun V2 × HPSS+Basic Pitch (teclado do app) — piano sintético com gabarito exato + piano real (Fairy Tail)."""
import sys, time, json, resource, subprocess, numpy as np, ctypes as C
sys.path.insert(0,'/home/claude/bench/scripts'); sys.path.insert(0,'/home/claude/bench/v65/tk'); sys.path.insert(0,'/home/claude/stagereaper-mobile/tools/transcribe-lab/official')
from common import *; import smf, onnxruntime as ort
from transkun import Transkun
lib.tx_bp_notes_mode.argtypes=[f32,f32,C.c_int,C.c_float,C.c_float,C.c_int,C.c_int,C.c_int,C.c_int,f32,C.c_int]
lib.tx_hpss.argtypes=[f32,C.c_int,f32]
def basic_pitch(x22, hpss=True):
    if hpss:
        h=np.zeros_like(x22); lib.tx_hpss(np.ascontiguousarray(x22,np.float32),len(x22),h); x22=h
    s=ort.InferenceSession('/home/claude/models/nmp.onnx'); S,OV=43844,30*256; HOPB=S-OV
    pad=np.concatenate([np.zeros(OV//2,np.float32),x22.astype(np.float32)]); nw=(len(pad)+HOPB-1)//HOPB
    N=[];O=[]
    for w in range(nw):
        c=np.zeros(S,np.float32); seg=pad[w*HOPB:w*HOPB+S]; c[:len(seg)]=seg
        r=s.run(None,{'serving_default_input_2:0':c[None,:,None]}); out={o.name:v for o,v in zip(s.get_outputs(),r)}
        N.append(out['StatefulPartitionedCall:1'][0][15:15+142]); O.append(out['StatefulPartitionedCall:2'][0][15:15+142])
    note=np.concatenate(N); on=np.concatenate(O); n=int(len(x22)/HOPB*142); note=note[:n]; on=on[:n]
    out=np.zeros(4*20000,np.float32)
    k=lib.tx_bp_notes_mode(np.ascontiguousarray(note.ravel()),np.ascontiguousarray(on.ravel()),n,0.5,0.3,6,21,108,3,out,20000)
    return [(float(out[i*4]),float(out[i*4+1]),int(out[i*4+2])) for i in range(k)]
def f1(est,gt,tol=0.05):
    used=set(); tp=0
    for s,e,p in gt:
        best=None
        for j,(a,b,q) in enumerate(est):
            if j in used or q!=p or abs(a-s)>tol: continue
            if best is None or abs(a-s)<abs(est[best][0]-s): best=j
        if best is not None: used.add(best); tp+=1
    P=tp/max(1,len(est)); R=tp/max(1,len(gt)); return round(2*P*R/max(1e-9,P+R),3), round(P,3), round(R,3)
def rss(): return resource.getrusage(resource.RUSAGE_SELF).ru_maxrss/1024
# --- piano sintético: baixo + sax + polysynth do gabarito do Spring, tocados como piano acústico (60 s)
m=smf.read('/home/claude/bench/v65/spring_gt.mid'); d=m['div']; bpm=m['tempos'][0][1]; DUR=60.0
gt=[]; ev=[(0,0,'P',0,0)]
for k in (1,3,5):
    for s,e,key,v,ch in m['tracks'][k]['notes']:
        a=s/d*60/bpm; b=e/d*60/bpm
        if a<DUR-1: gt.append((a,min(b,DUR),key)); ev+= [(a,0,'N',key,min(127,v+10)),(min(b,DUR),0,'O',key,0)]
gt=sorted(set(gt))
with open('/home/claude/bench/v65/tk/piano_gt.ev','w') as f:
    for e in sorted(ev,key=lambda e:e[0]): f.write(f'{e[0]:.5f} {e[1]} {e[2]} {e[3]} {e[4]}\n')
subprocess.run(['/home/claude/bench/synth/render','/home/claude/models/gugs.sf2','/home/claude/bench/v65/tk/piano_gt.ev','/home/claude/bench/v65/tk/piano_syn.f32',str(DUR)],check=True)
x44=np.fromfile('/home/claude/bench/v65/tk/piano_syn.f32',np.float32); x44=x44/np.abs(x44).max()*0.8
x22=resample(x44,44100,22050)
res={}
t0=time.time(); bp=basic_pitch(x22); res['bp_syn']=dict(f1=f1(bp,gt),n=len(bp),s=round(time.time()-t0,1))
r0=rss(); tk=Transkun(2); t0=time.time(); tn=tk.transcribe(x44); res['tk_syn']=dict(f1=f1(tn,gt),n=len(tn),s=round(time.time()-t0,1),rss_mb=round(rss()))
res['gt_syn']=len(gt)
print(json.dumps(res),flush=True)
# --- piano real (Fairy Tail): tempo, RAM e concordância entre os motores (sem gabarito)
a=np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i','/home/claude/bench/v65/piano.m4a','-ac','1','-ar','44100','-f','f32le','-'],capture_output=True).stdout,np.float32)
t0=time.time(); tr=tk.transcribe(a); ttk=time.time()-t0
t0=time.time(); br=basic_pitch(resample(a,44100,22050)); tbp=time.time()-t0
res['real']=dict(dur=round(len(a)/44100,1),tk_n=len(tr),tk_s=round(ttk,1),bp_n=len(br),bp_s=round(tbp,1),concordancia_bp_vs_tk=f1(br,tr),rss_mb=round(rss()))
json.dump(dict(res=res,tk_real=tr[:5000],bp_real=br[:5000]),open('/home/claude/bench/v65/tk/piano_res.json','w'))
print(json.dumps(res))
