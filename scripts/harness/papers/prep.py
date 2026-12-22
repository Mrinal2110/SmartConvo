import json,os,random,glob,subprocess,csv,re,lzma
random.seed(11)
O='/tmp/work/bench'; os.makedirs(O+'/sroie',exist_ok=True)
S='/tmp/data/ICDAR-2019-SROIE/data'
ids=sorted(os.path.basename(p)[:-5] for p in glob.glob(S+'/key/*.json')); random.shuffle(ids)
W={'date':["What is the date?","When was this purchase made?","What is the date on the receipt?","Which day was this bill made?"],
'total':["What is the total?","How much did I pay in total?","What is the total amount?","How much was the bill?"],
'company':["Which shop is this from?","What is the name of the store?","Who issued this receipt?","Which company is this receipt from?"]}
from PIL import Image
def sro(part,sub):
    q=[]
    for i in sub:
        k=json.load(open(f'{S}/key/{i}.json')); w,h=Image.open(f'{S}/img/{i}.jpg').size; s=595/w
        out=[f'{595} {h*s:.1f}']
        for l in open(f'{S}/box/{i}.csv',encoding='utf-8',errors='replace'):
            c=l.rstrip('\n').split(',',8)
            if len(c)<9 or not c[8].strip(): continue
            x0,y0,x1,y1=[int(v)*s for v in (c[0],c[1],c[4],c[5])]; t=c[8].strip(); cw=(x1-x0)/len(t)
            for m in re.finditer(r'\S+',t): out.append(f'{m.group()}\t{x0+m.start()*cw:.2f}\t{y0:.2f}\t{x0+m.end()*cw:.2f}\t{y1:.2f}\t0.95')
        p=f'{O}/sroie/{i}.words'; open(p,'w').write('\n'.join(out))
        for n,f in enumerate(('date','total','company')):
            if k.get(f): q.append((f'sroie-{i}-{f}',p,W[f][random.randrange(4)],f,k[f]))
    return q
def nda(part,split,n):
    D='/tmp/data/kleister-nda'; q=[]
    exp=[l.rstrip('\n') for l in open(f'{D}/{split}/expected.tsv')]; names=[l.split('\t')[0] for l in lzma.open(f'{D}/{split}/in.tsv.xz','rt')]
    rows=list(zip(names,exp)); random.shuffle(rows)
    V={'effective_date':["What is the effective date?","When does this agreement start?","What is the date of the agreement?","From when is this agreement effective?"],
       'jurisdiction':["Which state's law applies?","What is the governing law?"],'party':["Who are the parties?","Who is this agreement between?"],'term':["How long does the agreement last?","What is the term of the agreement?"]}
    for nme,e in rows[:n]:
        d={}
        for kv in e.split(' '):
            if '=' in kv: a,b=kv.split('=',1); d.setdefault(a,[]).append(b.replace('_',' '))
        for f in V:
            if f=='effective_date' and f not in d: continue
            if f in d: q.append((f'nda-{nme[:8]}-{f}',f'{D}/documents/{nme}',random.choice(V[f]),f,'|'.join(d[f])))
    return q
def w(name,q):
    csv.writer(open(f'{O}/{name}.key.tsv','w'),delimiter='\t',quoting=csv.QUOTE_NONE,escapechar='\\').writerows(q)
    open(f'{O}/{name}.q.tsv','w').write('\n'.join('\t'.join(r[:3]) for r in q)+'\n'); print(name,len(q))
w('sroie-dev',sro('dev',ids[:150])); w('sroie-held',sro('held',ids[150:300]))
w('nda-dev',nda('dev','dev-0',60)); w('nda-held',nda('held','train',90))
