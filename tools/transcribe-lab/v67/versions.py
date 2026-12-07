import sys, pickle, json; sys.path.insert(0,'/home/claude/bench/v65')
from figures import *
from mus65 import mus
O='/home/claude/bench/out'
def inputs(song, ver):
    short='kiss' if song=='kissfull' else 'spring'
    drums=('DRUMS',csv(f'{short}_drums.csv'))
    if ver=='6.1':
        b=pickle.load(open(f'{O}/bp61_{song}.pkl','rb'))
        parts=[drums,('GUITAR',b['GUITAR']) if song=='kissfull' else ('GUITAR',[]),('BASS',b['BASS'])]
    else:
        parts=[drums,('BASS',csv(f'{short}_bass.csv'))]
        if song=='kissfull':
            if ver=='6.4':
                S,_=mus(song,'_guitar'); parts.append(('GUITAR',[(s,e,k) for s,e,k in S.get('GUITAR',[]) if 36<=k<=91]))
            else: parts.append(('GUITAR',csv('kiss_guitar.csv')))
    if song=='springfull': parts.append(('VOCALS',csv('spring_vocals.csv')))
    return [p for p in parts if p[1]]
if __name__=="__main__":
    CFG={'6.1':(2,False),'6.2/6.3/6.5':(4,False),'6.4':(4,False),'6.6':(1,True)}
    res={}
    for ver,(fill,auto) in CFG.items():
        for song in ['kissfull','springfull']:
            parts=inputs(song,ver); segs,q0,c,st=deliver(song,parts,fill,auto)
            for part in ['GUITAR','BASS','VOCALS']:
                if part not in segs or (song=='springfull' and part=='GUITAR') or (song=='kissfull' and part=='VOCALS'): continue
                r=figs(song,part,segs,q0,c); res[(ver,song,part)]=r
                print(ver,song,part,'c=%d'%c,json.dumps(r,ensure_ascii=False,default=str),flush=True)
    pickle.dump(res,open('/tmp/versions.pkl','wb'))
    