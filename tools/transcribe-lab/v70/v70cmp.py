"""v7.0 — MuScriptor large (S25) × medium (novo2, S25) × Basic Pitch (S25 antigo) × gabaritos."""
import sys, numpy as np
sys.path.insert(0,'/home/claude/bench/v65')
from s25load import load
from s25cmp import match, best_shift, GG, GB
from s25err import cats
from collections import Counter
F={'large (S25)':'/tmp/s25/large.mid','medium (novo2, S25)':'/tmp/s25/novo2.mid',
   'Basic Pitch (S25 antigo)':'/tmp/s25/795654cd-Creatures_Of_The_Night_-_2022_Remastered.mid'}
D={k:load(p)[0] for k,p in F.items()}
SH={}
for k,n in D.items():
    SH[k]=best_shift(n[0],GG)[0]; print(f'{k}: deslocamento guitarra {SH[k]:+.3f} q, baixo {best_shift(n[2],GB)[0]:+.3f} q; canais',{c:len(v) for c,v in n.items()})
def reatt(est,gt,sh):
    pr=match(est,gt,sh); me={b for g,b in pr}; r=0
    for j,x in enumerate(est):
        if j in me: continue
        q=x[0]+sh
        if any(g[0]<q-0.1 and g[0]+g[1]>q and g[2]==x[2] for g in gt): r+=1
    return r
rows=[]
for part,ch,G in [('GUITARRA',0,GG),('BAIXO',2,GB)]:
    for k,n in D.items():
        E=n.get(ch,[]); sh=SH[k]; C,ex,fig,nm=cats(E,G,sh)
        print(f'{part} {k}: escritas {len(E)} · certas {nm}/{len(G)} ({nm/len(G):.3f}) · figura {fig:.3f} · sobras {sum(ex.values())} (re-ataques {ex.get("re-ataque de nota que no gabarito está sustentada",0)}) · {dict(C)}')
        rows.append((part,k,len(E),nm,len(G),fig,sum(ex.values()),ex.get("re-ataque de nota que no gabarito está sustentada",0)))
# trechos
def bars(E,G,sh,b0,b1):
    lo,hi=(b0-1)*4,b1*4; g=[x for x in G if lo<=x[0]<hi]; e=[x for x in E if lo<=x[0]+sh<hi]
    pr=match(e,g,sh); fig=sum(1 for gi,b in pr if abs(e[b][0]+sh-g[gi][0])<0.1 and abs(e[b][1]-g[gi][1])<0.04)
    extra=Counter(x[2] for j,x in enumerate(e) if j not in {b for _,b in pr})
    return len(g),len(e),len(pr),fig,reatt(e,g,sh),dict(extra.most_common(5))
for lab,b0,b1 in [('solo c.34',34,34),('acordes sustentados c.51–52',51,52),('riff de Sol2 c.88–89',88,89)]:
    for k,n in D.items():
        print(f'{lab} · {k}: gab/escritas/certas/figura/re-ataques/sobras(altura:n) =',bars(n[0],GG,SH[k],b0,b1))
# voz × karaokê (canal 6 = melodia)
K,_=load('/tmp/s25/12540646-Creatures_Of_The_Night_1_Karaoke.mid'); mel=K[6]
def chroma(notes,shift=0.0,nb=140):
    M=np.zeros((nb,12))
    for q,d,k,_ in notes:
        b=int((q+shift)//4)
        if 0<=b<nb: M[b,k%12]+=1
    n=np.linalg.norm(M,axis=1,keepdims=True); n[n==0]=1; return M/n
kg=sorted(x for c in (2,7,13,14) for x in K.get(c,[]))
G=chroma(GG); ksh=max(range(-40,40),key=lambda s: float((G*chroma(kg,s*4.0)).sum()))*4.0
melg=[(q+ksh,d,k,v) for q,d,k,v in mel]
print('karaokê → gabarito: %+.0f semínimas; melodia %d notas'%(ksh,len(melg)))
for k,n in D.items():
    V=n.get(4,[])
    if not V: print(f'VOZ {k}: 0 notas'); continue
    sh=SH[k]
    ex=len(match(V,melg,sh))
    pcs=len(match([(q,d,k2%12,v) for q,d,k2,v in V],[(q,d,k2%12,v) for q,d,k2,v in melg],sh))
    print(f'VOZ {k}: {len(V)} notas · altura exata {ex}/{len(melg)} · classe de altura {pcs}/{len(melg)} ({pcs/len(melg):.0%}) · faixa {min(x[2] for x in V)}–{max(x[2] for x in V)}')
# concordância large × medium
for part,ch in [('guitarra',0),('baixo',2)]:
    L=D['large (S25)'][ch]; M=D['medium (novo2, S25)'][ch]
    a=len(match(L,M,0.0)); print(f'concordância large × medium ({part}): {a}/{len(L)} large, {a}/{len(M)} medium')
