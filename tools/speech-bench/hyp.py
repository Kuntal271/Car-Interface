"""The answers in res/ as hyp.tsv, for SpeechScoreTest. See docs/SPEECH.md."""
import json,glob,os
o=open('hyp.tsv','w')
for f in sorted(glob.glob('res/*.jsonl')):
    n=os.path.basename(f)[:-6]
    for l in open(f):
        d=json.loads(l)
        if 'err' in d: continue
        lv,b=d['f'].split('/'); i,v=b[:-4].split('_'); o.write('\t'.join([n,lv,i,v,str(d['s']),' '.join(d['text'].split())])+'\n')
