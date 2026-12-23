from sim import *
import neg
K=open('/home/user/Car-Interface/app/src/main/java/dev/kuntal/cockpit/voice/core/WakeContest.kt').read()
RIV=re.search(r'RIVALS = """(.*?)"""',K,re.S)[1].split(); G=json.dumps(WAKE+RIV+['[unk]'])
def check(ring):
    f=full(ring); 
    if LOOSE.search(f): return 1
    r=KaldiRecognizer(model(),SR,G); r.SetWords(True); r.AcceptWaveform(ring.tobytes()); return 2 if STRICT.search(json.loads(r.FinalResult())['text']) else 0
def job(a):
    if a[0]=='p':
        _,f,snr,seed=a; y=place(trim(np.fromfile(f,np.int16)),snr,seed); c=stage1(y)
        return ('p',snr,0,any(LOOSE.search(full(r)) or rep for _,rep,r in c),any(check(r) for _,rep,r in c))
    _,fs,snr,seed=a; x=np.concatenate([np.concatenate([neg.flac(f),np.zeros(SR//2,np.int16)]) for f in fs]); y=place(x,snr,seed,0,0); c=stage1(y)
    return ('n',snr,len(y)/SR/3600,sum(bool(LOOSE.search(full(r)) or rep) for _,rep,r in c),sum(bool(check(r)) for _,rep,r in c))
if __name__=='__main__':
    fs=[f for f in sorted(glob.glob(S+'wake/w*.raw')) if len(np.fromfile(f,np.int16))>8000]; L=sorted(glob.glob(S+'libri/**/*.flac',recursive=True))[600:-1]
    J=[('n',L[i:i+12],s,i+9000) for s in (None,15) for i in range(0,len(L),12)]+[('p',f,s,5000+k*100+i) for i,f in enumerate(fs) for s in (15,10,5) for k in (1,2)]
    with Pool(2) as p: R=p.map(job,J,2)
    for s in (15,10,5): v=[r for r in R if r[0]=='p' and r[1]==s]; print('new noise',s,'dB: of',len(v),'shipped',sum(r[3] for r in v),'contest',sum(r[4] for r in v))
    for s in (None,15): v=[r for r in R if r[0]=='n' and r[1]==s]; print('unused speech',s,round(sum(r[2] for r in v),2),'h: false shipped',sum(r[3] for r in v),'contest',sum(r[4] for r in v))
