"""Sends the clips of the speech bench to one recogniser and keeps its words: batch.py <engine> '<glob>,<glob>' <at once>. Costs money.
See docs/SPEECH.md. The keys are placeholders that this kind of container's proxy replaces; put none here."""
import json,sys,os,glob,io,wave,base64,time,threading,concurrent.futures as cf,http.client,ssl,urllib.parse as up,uuid
SR=16000
PLACES=['Indiranagar','Koramangala','Whitefield','Marathahalli','Silk Board','HSR Layout','Electronic City','Jayanagar','Hebbal','Yelahanka','Malleshwaram','Rajajinagar','BTM Layout','Bellandur','Kempegowda International Airport','Jayadeva Hospital','Majestic','Banashankari','Mysore','Nandi Hills']
PEOPLE=['Rahul','Ananya','Venkatesh Murthy','Priyanka','Deepak','Sneha','Aarav','Karthik','Lakshmi','Imran','Mom','Papa','Suresh','Divya','Nikhil']
MUSIC=['Arijit Singh','A R Rahman','Lata Mangeshkar','Kishore Kumar','Coldplay','Tum Hi Ho','Kesariya','Shreya Ghoshal','YouTube Music']
HINTS=PLACES+MUSIC
C={'mai-en':('or',{'model':'microsoft/mai-transcribe-2.5','language':'en'},0),'mai-en-places':('or',{'model':'microsoft/mai-transcribe-2.5','language':'en','keyterms':HINTS},0),
 'mai-places':('or',{'model':'microsoft/mai-transcribe-2.5','keyterms':HINTS},0),
 'sv3-en+hi-places':('el',{'model_id':'scribe_v3','language_code':'en','secondary_language_codes':['hi'],'keyterms':HINTS},.264),
 'sv3-auto':('el',{'model_id':'scribe_v3'},.22),
 'sv3-hi+en':('el',{'model_id':'scribe_v3','language_code':'hi','secondary_language_codes':['en']},.22),
 'sv3-en+hi':('el',{'model_id':'scribe_v3','language_code':'en','secondary_language_codes':['hi']},.22),
 'sv3-auto-places':('el',{'model_id':'scribe_v3','keyterms':PLACES+MUSIC},.264),
 'sv3-auto-all':('el',{'model_id':'scribe_v3','keyterms':PLACES+MUSIC+PEOPLE},.264),
 'sv2-auto':('el',{'model_id':'scribe_v2'},.22),
 'chirp3':('or',{'model':'google/chirp-3'},0),'chirp3-hi':('or',{'model':'google/chirp-3','language':'hi'},0),
 'whisper3':('or',{'model':'openai/whisper-large-v3'},0),'mai25':('or',{'model':'microsoft/mai-transcribe-2.5'},0)}
L=threading.local()
def conn(h):
    if getattr(L,h.replace('.','_'),None) is None:
        p=up.urlparse(os.environ['HTTPS_PROXY']); c=http.client.HTTPSConnection(p.hostname,p.port,timeout=40,context=ssl.create_default_context(cafile='/root/.ccr/ca-bundle.crt'))
        a={}
        if p.username: a={'Proxy-Authorization':'Basic '+base64.b64encode(f'{p.username}:{p.password or ""}'.encode()).decode()}
        c.set_tunnel(h,443,headers=a); c.connect(); setattr(L,h.replace('.','_'),c)      # connected before the clock starts, as the app would be
    return getattr(L,h.replace('.','_'))
def wav(pcm):
    b=io.BytesIO(); w=wave.open(b,'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm); w.close(); return b.getvalue()
def call(kind,opt,pcm):
    if kind=='el':
        bd=uuid.uuid4().hex; o=dict(opt,timestamps_granularity='none',tag_audio_events='false',file_format='pcm_s16le_16'); parts=[]
        for k,v in o.items():
            for x in (v if isinstance(v,list) else [v]): parts.append(f'--{bd}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{x}\r\n'.encode())
        body=b''.join(parts)+f'--{bd}\r\nContent-Disposition: form-data; name="file"; filename="a.pcm"\r\nContent-Type: application/octet-stream\r\n\r\n'.encode()+pcm+f'\r\n--{bd}--\r\n'.encode()
        h='api.elevenlabs.io'; path='/v1/speech-to-text'; hd={'xi-api-key':'proxy-injected','content-type':'multipart/form-data; boundary='+bd}
    else:
        body=json.dumps(dict(opt,input_audio={'data':base64.b64encode(wav(pcm)).decode(),'format':'wav'})).encode()
        h='openrouter.ai'; path='/api/v1/audio/transcriptions'; hd={'Authorization':'Bearer proxy-injected','content-type':'application/json'}
    c=conn(h); t=time.monotonic(); c.request('POST',path,body,hd); r=c.getresponse(); b=r.read(); dt=time.monotonic()-t
    if r.will_close: setattr(L,h.replace('.','_'),None)
    if r.status!=200: raise RuntimeError(f'{r.status} {b[:200]}')
    d=json.loads(b); return d['text'],dt,(d.get('usage') or {}).get('cost') or 0
def job(name,f):
    kind,opt,price=C[name.split('@')[0]]; pcm=open(f,'rb').read(); pcm=pcm[:len(pcm)-int(3.4*SR)*2]      # 0.6 s of silence kept: what an end-of-speech wait leaves
    for a in range(4):
        try:
            t,dt,cost=call(kind,opt,pcm); return dict(f=f,text=t,s=round(dt,3),cost=cost or len(pcm)/2/SR/3600*price)
        except Exception as e:
            for h in('api_elevenlabs_io','openrouter_ai'): setattr(L,h,None)
            err=repr(e)[:250]; time.sleep(1.5*(a+1))
    return dict(f=f,text='',s=0,cost=0,err=err)
if __name__=='__main__':
    fs=sorted(sum((glob.glob(p) for p in sys.argv[2].split(',')),[])); n=sys.argv[1]; t=time.time()
    with cf.ThreadPoolExecutor(int(sys.argv[3])) as ex: rs=list(ex.map(lambda f:job(n,f),fs))
    with open(f'res/{n}.jsonl','w') as o:
        for r in rs: o.write(json.dumps(r,ensure_ascii=False)+'\n')
    s=sorted(r['s'] for r in rs if r['s']); c=sum(r['cost'] for r in rs); open('cost.log','a').write(f'{n}\t{c:.4f}\n')
    print(n,len(rs),'err',[r['err'] for r in rs if 'err' in r][:2],'median',s[len(s)//2] if s else None,'p90',s[len(s)*9//10] if s else None,f'${c:.3f} in {time.time()-t:.0f}s')
