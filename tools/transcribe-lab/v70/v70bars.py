import sys; sys.path.insert(0,'/home/claude/bench/v65'); sys.path.insert(0,'.')
from s25load import load
from s25cmp import match, GG, GB
from collections import defaultdict
L=load('/tmp/s25/large.mid')[0]; M=load('/tmp/s25/novo2.mid')[0]
for sh in (4.0,3.917):
    print(sh, 'guit L',len(match(L[0],GG,sh)),'M',len(match(M[0],GG,sh)),'baixo L',len(match(L[2],GB,sh)),'M',len(match(M[2],GB,sh)))
sh=4.0
def per(E,G):
    pr=match(E,G,sh); m=defaultdict(int)
    for gi,b in pr: m[int(G[gi][0]//4)]+=1
    return m
g=defaultdict(int)
for x in GG: g[int(x[0]//4)]+=1
ml=per(L[0],GG); mm=per(M[0],GG)
el=defaultdict(int)
for x in L[0]: el[int((x[0]+sh)//4)]+=1
bad=[(b+1,g[b],mm[b],ml[b],el[b]) for b in range(130) if mm[b]-ml[b]>=4]
print('compassos com large ≥4 notas pior que medium (c, gab, medium ok, large ok, large escritas):'); print(bad)
# por bloco de 5 s (tempo do arquivo: 121 BPM → q*60/121 s)
def sec(q): return q*60/121.0001875502907
bl=defaultdict(lambda:[0,0])
for x in L[0]: bl[int(sec(x[0])//5)][0]+=1
for x in M[0]: bl[int(sec(x[0])//5)][1]+=1
print('blocos de 5 s com large muito abaixo do medium (bloco, large, medium):',[(b,v[0],v[1]) for b,v in sorted(bl.items()) if v[1]>=8 and v[0]<0.6*v[1]])
