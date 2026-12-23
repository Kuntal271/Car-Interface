"""Road noise and music, made up, mixed under the clips of clean/ at several levels. See docs/SPEECH.md."""
import numpy as np,glob,os,zlib
SR=16000
def shaped(n,rng,f):           # noise with a given amplitude curve over frequency
    s=np.fft.rfft(rng.standard_normal(n)); fr=np.fft.rfftfreq(n,1/SR); return np.fft.irfft(s*f(fr),n)
def road(n,rng):
    t=np.arange(n)/SR
    tyre=shaped(n,rng,lambda f:1/np.maximum(f,60)**0.9*(f<5000))          # tyre and wind: falls with frequency
    tyre/=tyre.std(); tyre*=1+0.25*np.sin(2*np.pi*0.4*t+rng.uniform(0,6))
    rpm=rng.uniform(28,45); eng=sum(np.sin(2*np.pi*rpm*k*t+rng.uniform(0,6))/k for k in range(1,9)); eng/=eng.std()
    out=tyre+0.6*eng
    if rng.random()<0.4:                                                # a horn somewhere in traffic
        a=int(rng.uniform(0,max(1,n-SR//2))); m=min(SR//2,n-a); tt=np.arange(m)/SR
        out[a:a+m]+=0.8*(np.sign(np.sin(2*np.pi*420*tt))+np.sign(np.sin(2*np.pi*510*tt)))*0.5
    return out/out.std()
def music(n,rng):
    t=np.arange(n)/SR; out=np.zeros(n); beat=60/rng.uniform(85,125); root=rng.choice([110,123.5,130.8,146.8])
    for b in range(int(n/SR/beat)+1):
        a=int(b*beat*SR); m=min(int(beat*SR),n-a)
        if m<=0: break
        tt=np.arange(m)/SR; env=np.exp(-3*tt); ch=[0,5,7,3][(b//4)%4]
        for iv in (0,4,7,12): 
            f=root*2**((ch+iv)/12); out[a:a+m]+=env*sum(np.sin(2*np.pi*f*h*tt)/h for h in (1,2,3,4))*0.25
        mel=root*4*2**(rng.choice([0,2,4,7,9])/12)                       # a lead line where a singer would be
        out[a:a+m]+=0.5*sum(np.sin(2*np.pi*mel*h*tt+3*np.sin(2*np.pi*5.5*tt))/h for h in (1,2,3,4,5))
        k=min(m,SR//8); out[a:a+k]+=1.5*np.sin(2*np.pi*55*np.arange(k)/SR)*np.exp(-25*np.arange(k)/SR)
        k=min(m,SR//16); out[a:a+k]+=(0.8 if b%2 else 0.3)*rng.standard_normal(k)*np.exp(-60*np.arange(k)/SR)
    return out/out.std()
def mix(x,snr,rng,pre,post):
    x=x.astype(float); act=x[np.abs(x)>300]; lvl=act.std() if len(act) else x.std()
    x=np.concatenate([np.zeros(pre),x,np.zeros(post)]); n=len(x)
    if snr is None: bg=rng.standard_normal(n)*8
    else:
        bg=road(n,rng)+music(n,rng); bg=bg/bg.std()*lvl/10**(snr/20)
    y=x+bg; p=np.abs(y).max(); 
    if p>32000: y*=32000/p
    return y.astype(np.int16)
if __name__=='__main__':
    for lv,snr in (('quiet',None),('road10',10),('road3',3),('road-3',-3)):
        os.makedirs(lv,exist_ok=True)
        for f in sorted(glob.glob('clean/*.pcm')):
            x=np.fromfile(f,np.int16); nz=np.where(np.abs(x)>400)[0]; x=x[nz[0]:nz[-1]+1]       # trimmed: the end is the last loud sample
            rng=np.random.default_rng(zlib.crc32((lv+f).encode()))
            mix(x,snr,rng,SR*3//10,SR*4).tofile(f'{lv}/{os.path.basename(f)}')            # 0.3 s before, 4 s after: end of speech = len-4 s
