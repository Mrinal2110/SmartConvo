import sys,re,csv,datetime as D
from collections import defaultdict
MON={m:i+1 for i,m in enumerate('jan feb mar apr may jun jul aug sep oct nov dec'.split())}
def dates(s):
    out=[];s=s.replace('\u2019',"'")
    def add(y,m,d):
        y=int(y); y=y+2000 if y<100 else y
        try: out.append(D.date(y,int(m),int(d)))
        except ValueError: pass
    for m in re.finditer(r"(?<!\d)(\d{4})\s?[-/.]\s?(\d{1,2})\s?[-/.]\s?(\d{1,2})(?!\d)",s): add(m[1],m[2],m[3])
    for m in re.finditer(r"(?<!\d)(\d{1,2})\s?[-/.]\s?(\d{1,2})\s?[-/.]\s?(\d{4}|\d{2})(?!\d)",s):
        if int(m[2])<=12: add(m[3],m[2],m[1])
        if int(m[1])<=12 and int(m[2])>12: add(m[3],m[1],m[2])
    for m in re.finditer(r"(?i)(?<!\d)(\d{1,2})\s*(?:st|nd|rd|th)?\s*(?:day of\s*)?[-/ .,]*\s*(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[-/ .,']*\s*(\d{4}|\d{2})(?!\d)",s): add(m[3],MON[m[2].lower()],m[1])
    for m in re.finditer(r"(?i)(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[-/ .]*\s*(\d{1,2})(?:st|nd|rd|th)?\s*[-/ ,.]+\s*(\d{4}|\d{2})(?!\d)",s): add(m[3],MON[m[1].lower()],m[2])
    return out
def nums(s): return [float(x.replace(',','')) for x in re.findall(r'\d[\d,]*(?:\.\d+)?',s)]
def nz(s): return re.sub(r'[^a-z0-9]','',s.lower())
def ok(f,exp,a,q=''):
    a0=a.split(" ⏎ I'm not fully sure")[0]
    if f=='-': return None
    if f in('date','effective_date'):
        e=dates(exp); g=dates(a0); return bool(e) and bool(g) and e[0] in g and len(set(g))<=2
    if f in('total','num'):
        try: v=float(re.sub(r'[^\d.]','',exp))
        except: return False
        ns=nums(a0); return v in ns and (f=='num' or len(set(ns))<=6)
    if f=='company':
        e,g=nz(exp),nz(a0); 
        import difflib
        if e in g and len(g)<len(e)*4+60: return True
        if len(g)>=6 and g in e: return True
        m=difflib.SequenceMatcher(None,e,g,autojunk=False); return sum(b.size for b in m.get_matching_blocks())>=.85*len(e) and len(g)<len(e)*3+40
    if f=='party': return all(any(t in nz(a0) for t in [nz(p)[:max(6,int(len(nz(p))*.7))]]) for p in exp.split('|'))
    if f=='term':
        n,u=exp.split(' ',1); W=dict(zip('one two three four five six seven eight nine ten eleven twelve'.split(),range(1,13)))
        t=a0.lower(); y=[(int(m[1]) if m[1].isdigit() else W.get(m[1],-1),m[2]) for m in re.finditer(r'(\d+|[a-z]+)\)?[ -]*(?:\(\w+\)\s*)?(year|month|day|week)',t)]
        n=int(float(n));u=u.rstrip('s'); return (n,u) in y or (u=='year' and (n*12,'month') in y) or (u=='month' and n%12==0 and (n//12,'year') in y)
    if f=='jurisdiction': return nz(exp) in nz(a0)
    # any text: alternatives || and &&; dates given as D:...
    for alt in exp.split('||'):
        if all((set(dates(p[2:]))<=set(dates(a0))) if p.startswith('D:') else (float(p[2:]) in nums(a0)) if p.startswith('N:') else nz(p) in nz(a0) for p in alt.split('&&')): return True
    return False
def main(s,t):
    key=list(csv.reader(open(f'/tmp/work/bench/{s}.key.tsv'),delimiter='\t',quoting=csv.QUOTE_NONE,escapechar='\\'))
    res={}
    for l in open(f'/tmp/work/bench/{s}.{t}.out'):
        c=l.rstrip('\n').split('\t'); res[c[0]]=c
    C=defaultdict(lambda:[0,0,0]); det=open(f'/tmp/work/bench/{s}.{t}.det','w')
    for id,p,q,f,e in key:
        r=res.get(id,[id,'NONE','','']); ans=r[1] in('ANSWERED','CALCULATED')
        kind=f.split(':')[0]
        if e=='-': k=0 if r[1] in('MISSING','UNSUPPORTED') else 1 if ans else 2; 
        else: k=0 if ans and ok('text' if s.startswith('india') else f.split(':')[-1] if f.split(':')[-1] in('date','total','num','company','party','term','jurisdiction','effective_date') else 'text',e,r[3]) else 1 if ans else 2
        C[kind][k]+=1; det.write('\t'.join([('RIGHT','WRONG','NONE')[k],id,q,'want '+e,r[1],r[2],r[3][:400]])+'\n')
    T=[sum(v[i] for v in C.values()) for i in range(3)]
    print(f'== {s} [{t}]  right {T[0]}/{sum(T)}  wrong {T[1]}  not found {T[2]}')
    for k,v in C.items(): print(f'   {k:16} right {v[0]:4} wrong {v[1]:4} none {v[2]:4}')
if __name__=='__main__': main(*sys.argv[1:3])
