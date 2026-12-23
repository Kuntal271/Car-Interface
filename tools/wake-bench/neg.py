from sim import *
def flac(f): return np.frombuffer(subprocess.run(['ffmpeg','-loglevel','quiet','-i',f,'-f','s16le','-ar','16000','-ac','1','-'],capture_output=True).stdout,np.int16)
def job(a):
    kind,fs,snr,filt,seed=a
    if kind=='libri': x=np.concatenate([np.concatenate([flac(f),np.zeros(SR//2,np.int16)]) for f in fs])
    elif kind=='cmds': x=np.concatenate([np.concatenate([np.fromfile(f,np.int16),np.zeros(SR,np.int16)]) for f in fs])
    else: x=(np.random.default_rng(seed).standard_normal(SR*150)*1500).astype(np.int16)
    if kind=='music': r=np.random.default_rng(seed); y=road(len(x),r)*.5+music(len(x),r); y=(y/y.std()*3000).clip(-32000,32000).astype(np.int16)
    else: y=place(x,snr,seed,0,0)
    if filt: y=hp(y)
    return (kind,snr,filt,len(y)/SR,[(n,rep,feats(r)) for n,rep,r in stage1(y)])
if __name__=='__main__':
    L=sorted(glob.glob(S+'wk/../libri/**/*.flac',recursive=True))[:-1]; C=sorted(glob.glob(S+'bench/clean/*.pcm'))+sorted(glob.glob(S+'bench2/clean/*.pcm'))
    J=[]
    for h in (0,):
        for s in (None,10):
            J+=[('libri',L[i:i+12],s,h,i) for i in range(0,600,12)]
        for s in (None,10,3): J+=[('cmds',C[i:i+25],s,h,i) for i in range(0,len(C),25)]
        J+=[('music',None,0,h,i) for i in range(4)]
    with Pool(4) as p: R=p.map(job,J,2)
    pickle.dump(R,open(S+'wk/neg.pkl','wb')); print('jobs',len(R))
