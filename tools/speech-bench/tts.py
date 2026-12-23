"""Speaks set.tsv with ElevenLabs voices into clean/: tts.py priya dev shivani dishant sakshi roopa. Costs money. See docs/SPEECH.md."""
import json,urllib.request,concurrent.futures as cf,os,sys
V={'priya':'cAH4YVTUer5jdQZqS1Pr','shivani':'j82rLDtCRC2ARXPn5CQB','sakshi':'h3az2R0fiWsvbIHS48c3','roopa':'pNXD1vufc2in9rfxSqyG','dev':'sOnrULg6n63OmBpZ3hE4','dishant':'sd5bV3QomAJtiGe812sZ'}
def tts(t,v,out,model='eleven_v4_turbo'):
    if os.path.exists(out): return 'have'
    r=urllib.request.Request(f'https://api.elevenlabs.io/v1/text-to-speech/{V[v]}?output_format=pcm_16000',data=json.dumps({'text':t,'model_id':model}).encode(),headers={'xi-api-key':'proxy-injected','content-type':'application/json'})
    try: b=urllib.request.urlopen(r,timeout=60).read()
    except urllib.error.HTTPError as e: return e.read()[:200]
    open(out,'wb').write(b); return len(b)
if __name__=='__main__':
    os.makedirs('clean',exist_ok=True)
    if sys.argv[1:]==['probe']: print(tts('Rahul को call करो।','dev','probe-dev.pcm')); sys.exit()
    vs=[x for x in sys.argv[1:]]
    jobs=[];ch=0
    for i,l in enumerate(open('set.tsv')):
        id,lang,say,ref=l.rstrip('\n').split('\t')
        for k in (0,1):
            v=vs[(i*2+k+(i//2))%len(vs)]          # two different voices a command
            jobs.append((say,v,f'clean/{id}_{v}.pcm'));ch+=len(say)
    print(len(jobs),'clips',ch,'chars')
    with cf.ThreadPoolExecutor(4) as ex:
        rs=list(ex.map(lambda j:tts(*j),jobs))
    print([r for r in rs if not isinstance(r,int) and r!='have'][:5]); print(sum(r for r in rs if isinstance(r,int))/32000,'s')
