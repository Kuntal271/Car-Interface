from sim import *
def gapend(x):
    e=np.array([np.abs(x[i:i+160]).max() for i in range(0,len(x)-160,160)]); q=e<np.abs(x).max()*.04
    for i in range(30,min(130,len(q)-6)):
        if q[i:i+6].all(): return i*160+800
def job(a):
    f,snr,kind,filt=a; x=trim(np.fromfile(f,np.int16)); g=gapend(x)
    if kind=='twice':
        if not g: return None
        x=np.concatenate([x[:g],np.zeros(int(1.3*SR),np.int16),x])
    y=place(x,snr,zlib.crc32((f+str(snr)).encode()))
    if filt: y=hp(y)
    return (f,snr,kind,filt,[(n,rep,feats(r)) for n,rep,r in stage1(y)])
def show(R): pass
if __name__=='__main__':
    fs=[f for f in sorted(glob.glob(S+'wake/w*.raw')) if len(np.fromfile(f,np.int16))>8000]
    J=[(f,s,k,h) for f in fs for s in (None,10,3) for k in ('once','twice') for h in (0,)]
    with Pool(4) as p: R=[r for r in p.map(job,J,8) if r]
    pickle.dump(R,open(S+'wk/pos.pkl','wb'))
