import pickle,os
from sim import LOOSE,S
import re
P=pickle.load(open(S+'wk/pos.pkl','rb')); N=pickle.load(open(S+'wk/neg.pkl','rb')) if os.path.exists(S+'wk/neg.pkl') else []
base=lambda f:bool(LOOSE.search(f['full']))
R={'shipped':base,'cut':lambda f:base(f) or bool(LOOSE.search(f.get('cut','')))}
for t in (0,.5,.7,.9,.97): R[f'decoy>{t}']=lambda f,t=t:base(f) or f.get('dec',-1)>t
for t in (.9,.97,.99): R[f'gram>{t}']=lambda f,t=t:base(f) or f.get('conf',-1)>t
hrs={}
for k,s,h,sec,c in N: hrs[(k,s)]=hrs.get((k,s),0)+sec/3600
print({k:round(v,2) for k,v in hrs.items()},'total h',round(sum(hrs.values()),2))
print('proposals',{k:sum(len(c) for a,b,_,_,c in N if (a,b)==k) for k in hrs})
for n,ok in R.items():
    w=lambda c:any(ok(f) or rep for _,rep,f in c)
    a=[sum(w(r[4]) for r in P if r[1]==s and r[2]==k) for k in('once','twice') for s in(None,10,3)]
    b={k:sum((ok(f) or rep) for x in N if (x[0],x[1])==k for _,rep,f in x[4]) for k in hrs}
    print(f'{n:12} once {a[:3]} twice {a[3:]} false {b} = {sum(b.values())}')
