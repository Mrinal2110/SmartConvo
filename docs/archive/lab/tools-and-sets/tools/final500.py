import json,collections,csv
K={(j:=json.loads(l))['id']:j for l in open('key/answers.jsonl')}
C=set("Q005 Q014 Q017 Q019 Q023 Q025 Q038 Q041 Q042 Q047 Q049 Q050 Q051 Q056 Q058 Q062 Q066 Q068 Q076 Q077 Q086 Q090 Q094 Q096 Q099 Q111 Q113 Q116 Q117 Q121 Q123 Q128 Q133 Q134 Q136 Q138 Q139 Q141 Q142 Q147 Q156 Q160 Q163 Q164 Q168 Q171 Q172 Q173 Q175 Q187 Q190 Q191 Q192 Q213 Q239 Q241 Q242 Q246 Q256 Q267 Q271 Q272 Q277 Q278 Q282 Q285 Q286 Q287 Q292 Q299 Q300 Q312 Q318 Q332 Q334 Q342 Q343 Q346 Q351 Q359 Q364 Q366 Q370 Q372 Q374 Q377 Q379 Q391 Q399 Q400 Q417 Q424 Q427 Q433 Q434 Q436 Q439 Q446 Q453 Q455 Q464 Q470 Q489".split())
A_WRONG=set("Q227 Q121 Q246 Q187 Q190 Q191 Q192 Q213 Q239".split())  # A's answer differs (cut or raw table dump)
MISSED=set("Q210 Q214 Q227 Q230 Q232 Q237 Q240 Q457 Q462 Q479 Q500".split())
CLAR_OK={"Q480"}
STAGE={}
def final(arm,i,v,c,row):
    if arm=='A' and i in A_WRONG and row.get('outcome')=='ANSWERED': return 'wrong'
    if c!='review' and not (c=='likely' and len(K[i]['required_meaning'].split())<=2): return v
    o=row.get('outcome')
    if K[i]['expected']=='clarify': return 'correct_clarify' if (o=='CLARIFICATION' and i in CLAR_OK) else 'wrong'
    if K[i]['expected']=='decline': return 'wrong'
    if o=='CLARIFICATION': return 'missed'
    if i in MISSED: return 'missed'
    if i in C and not (arm=='A' and i in A_WRONG): return 'correct'
    return 'wrong'
res={}
for arm in 'ABD':
    R={(j:=json.loads(l))['id']:j for l in open(f'{arm}-raw.jsonl')}
    res[arm]={i:final(arm,i,v,c,R[i]) for i,v,c in json.load(open(f'{arm}-auto.json'))}
    json.dump(res[arm],open(f'{arm}-verdicts.json','w'))
def summary(arm):
    v=res[arm];cnt=collections.Counter(v.values())
    ans=[i for i in v if K[i]['expected']=='answer']
    sub=[i for i in v if v[i] in('correct','wrong') and K[i]['expected']=='answer']+[i for i in v if K[i]['expected']!='answer' and v[i]=='wrong']
    strict=cnt['correct']+cnt['correct_clarify']+cnt['correct_decline']
    lat=sorted(json.loads(l).get('latency_us',0) for l in open(f'{arm}-raw.jsonl') if 'latency_us' in l)
    fam=collections.defaultdict(lambda:[0,0])
    for i in v: fam[K[i]['family']][1]+=1; fam[K[i]['family']][0]+=v[i].startswith('correct')
    return dict(strict=f"{strict}/500 ({strict/5:.1f}%)",answers=f"{sum(v[i]=='correct' for i in ans)}/435",
      clarify=f"{cnt['correct_clarify']}/25",decline=f"{cnt['correct_decline']}/40",
      wrong_rate=f"{sum(v[i]=='wrong' for i in v)}/{sum(v[i]=='wrong' for i in v)+cnt['correct']} substantive",
      missed=cnt['missed'],error=cnt['error'],p50_ms=round(lat[len(lat)//2]/1000,1),p95_ms=round(lat[int(len(lat)*.95)]/1000,1),
      family={f:f"{a}/{n}" for f,(a,n) in sorted(fam.items())})
for a in 'ABD': print(a,json.dumps(summary(a),indent=0))
tr=collections.Counter((res['A'][i],res['B'][i]) for i in K)
print('A->B',sorted(tr.items(),key=lambda x:-x[1]))
print('B->D',sorted(collections.Counter((res['B'][i],res['D'][i]) for i in K).items(),key=lambda x:-x[1]))
print('regressed A correct->B not:',[i for i in K if res['A'][i].startswith('correct') and not res['B'][i].startswith('correct')])
