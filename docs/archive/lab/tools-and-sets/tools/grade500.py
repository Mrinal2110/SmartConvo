import json,re,sys,csv,collections
K={(j:=json.loads(l))['id']:j for l in open('key/answers.jsonl')}
def norm(s): return re.sub(r'(?<=\d),(?=\d)','',s.lower())
STOP=set('a an the of to in on at by for and or is are was were be it its with from as that this which'.split())
def toks(s): return [t for t in re.findall(r"[a-z0-9]+(?:\.[0-9]+)?",norm(s)) if t not in STOP]
def stem(t): return t[:-1] if len(t)>3 and t.endswith('s') else t
def auto(row,k):
    if 'import_failure' in row or 'crash' in row: return 'error','auto'
    o=row['outcome']; e=k['expected']
    if e=='decline': return ('correct_decline','auto') if o=='MISSING' else ('wrong','auto') if o=='ANSWERED' else ('wrong','review')
    if e=='clarify':
        if o=='CLARIFICATION': return 'correct_clarify','review'
        return ('wrong','auto') if o in('ANSWERED','MISSING') else ('wrong','review')
    if o in('MISSING','UNSUPPORTED'): return 'missed','auto'
    if o=='CLARIFICATION': return 'missed','review'
    rm=[stem(t) for t in toks(k['required_meaning'])]; at=set(stem(t) for t in toks(row['answer']))
    if rm and all(t in at for t in rm): return 'correct','likely'
    return '?','review'
arm=sys.argv[1]
rows={(j:=json.loads(l))['id']:j for l in open(f'{arm}-raw.jsonl')}
out=[]
for i,r in rows.items():
    v,c=auto(r,K[i]); out.append((i,v,c))
json.dump(out,open(f'{arm}-auto.json','w'))
print(arm,collections.Counter((v,c) for _,v,c in out))
