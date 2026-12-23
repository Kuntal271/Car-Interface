# Made for one container: the paths at the top (S) point at its work directory. See docs/SPEECH.md, "Hey Meg" itself.
# The shipped wake loop (WakeMic.TwoStage), step by step, on recordings. Stage 1 keeps every proposal with its audio; the checks are tried on those.
import sys,types,json,re,glob,pickle,zlib,subprocess,numpy as np
from multiprocessing import Pool
sys.modules.setdefault('srt',types.ModuleType('srt'))
from vosk import Model,KaldiRecognizer,SetLogLevel
S='/tmp/claude-0/s/963239435175/scratchpad/'; sys.path.insert(0,S+'bench'); from noise import road,music
SetLogLevel(-1); SR=16000; BUF=3200
GR=['hey','hi','okay','ok','hay','he']; NM=['meg','mag','megan','meghan']
GRAMMAR=json.dumps([f'{g} {n}' for g in GR for n in NM]+['[unk]'])
STRICT=re.compile(r'\b(?:hey|hi|okay|ok|hay|he)\s+(?:meg|mag|megan|meghan|meggie|meggy)\b')
LOOSE=re.compile(r'\b(?:hey|hi|okay|ok|hay|he|hai|a|hello|high)\s+(?:\w+\s+)?(?:meg|mag|megan|meghan|meggie|meggy|make|mac|mack|meck|mig|mug|mega|maggie|mike|mec|mex)\b')
_m=None
def model():
    global _m
    if _m is None: _m=Model(S+'voskm/vosk-model-small-en-in-0.4')
    return _m
def hp(x,fc=200.):      # second-order high-pass, two cheap biquad passes are what the unit would run
    from math import cos,sin,pi
    w=2*pi*fc/SR; al=sin(w)/1.414; c=cos(w); a0=1+al; b=[(1+c)/2/a0,-(1+c)/a0,(1+c)/2/a0]; a=[-2*c/a0,(1-al)/a0]
    X=np.fft.rfft(x.astype(float),2*len(x)); z=np.exp(-2j*pi*np.arange(len(X))/(2*len(x))); H=(b[0]+b[1]*z+b[2]*z*z)/(1+a[0]*z+a[1]*z*z)
    return np.clip(np.fft.irfft(X*H)[:len(x)],-32768,32767).astype(np.int16)
def stage1(x):
    q=KaldiRecognizer(model(),SR,GRAMMAR); out=[]; conf=-1; n=0; last=-1; rep=False
    for i in range(0,len(x)-BUF+1,BUF):
        n+=1
        if conf>0: conf-=1; continue
        if conf==0:
            conf=-1; out.append((n,rep,x[max(0,i+BUF-3*SR):i+BUF].copy())); q.Reset(); continue
        b=x[i:i+BUF].tobytes(); js=q.Result() if q.AcceptWaveform(b) else q.PartialResult()
        if STRICT.search(js.lower()):
            since=n-last; rep=last>=0 and 4<=since<=20
            if last<0 or since>=4: last=n
            conf=3
    return out
def full(ring,alts=0):
    r=KaldiRecognizer(model(),SR)
    if alts: r.SetMaxAlternatives(alts)
    r.AcceptWaveform(ring.tobytes()); d=json.loads(r.FinalResult())
    return [a['text'].strip() for a in d['alternatives']] if alts else d['text']
def trim(x): nz=np.where(np.abs(x)>400)[0]; return x[nz[0]:nz[-1]+1]
def place(x,snr,seed,pre=3.,post=3.):
    r=np.random.default_rng(seed); x=x.astype(float); act=x[np.abs(x)>300]; lv=act.std(); x=np.concatenate([np.zeros(int(pre*SR)),x,np.zeros(int(post*SR))]); n=len(x)
    if snr is None: bg=r.standard_normal(n)*8
    else: bg=road(n,r)+music(n,r); bg=bg/bg.std()*lv/10**(snr/20)
    y=x+bg; p=np.abs(y).max(); return (y*(32000/p) if p>32000 else y).astype(np.int16)
# ---- candidates for the check, each on the audio of a proposal
DEC="""i you he she we they it the a an and to of in is was that this for on with as at be have has had not but what all were when there can said use each which do how if will up other about out many then them these so some her would make like him into time look two more write go see no way could people my than first water been call who now find long down day did get come made may part over new sound take only little work know place year live me back give most very after thing our just name good sentence man think say great where help through much before line right too means old any same tell boy follow came want show also around form three small set put end does another well large must big even such because turn here why ask went men read need land different home us move try kind hand picture again change off play spell air away animal house point page letter mother answer found study still learn should world high every near add food between own below country plant last school father keep tree never start city earth eye light thought head under story saw left few while along might close something seem next hard open example begin life always those both paper together got group often run important until children side feet car mile night walk white sea began grow took river four carry state once book hear stop without second later miss idea enough eat face watch far really almost let above girl sometimes mountains cut young talk soon list song being leave family it's hey okay hello yeah mate max met mac make mega message mad map magic men mark milk might neck leg beg egg egg head bag back bed big""".split()
WAKE=[f'{g} {n}' for g in GR for n in NM]
DECOY=json.dumps(WAKE+sorted(set(DEC))+['[unk]'])
def words(g,x):
    r=KaldiRecognizer(model(),SR,g) if g else KaldiRecognizer(model(),SR); r.SetWords(True); r.AcceptWaveform(x.tobytes()); return json.loads(r.FinalResult()).get('result',[])
def last(ws):
    for a,b in reversed(list(zip(ws,ws[1:]))):
        if a['word'] in GR and b['word'] in NM: return a,b
def feats(ring):
    f={'full':full(ring)}
    p=last(words(GRAMMAR,ring))
    if p:
        a,b=p; f.update(conf=min(a['conf'],b['conf']),dur=b['end']-a['start'],start=a['start'],end=b['end'])
        cut=ring[max(0,int((a['start']-.15)*SR)):int((b['end']+.15)*SR)]; f['cut']=full(np.concatenate([np.zeros(SR//5,np.int16),cut,np.zeros(SR//5,np.int16)]))
    d=last(words(DECOY,ring))
    if d: f.update(dec=min(d[0]['conf'],d[1]['conf']),ddur=d[1]['end']-d[0]['start'],dend=d[1]['end'])
    return f
