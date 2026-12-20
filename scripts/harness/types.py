"""Scores answers by question type. Usage: python3 types.py <dir of DevKt outputs, one <set>.out per set>
Labels: testdata/question-types/labelled-200.tsv (hand-labelled sample) + testdata/question-types/questions.tsv
(category = type). For each type: answer right (the set's own check), right shape (see SHAPE), and
"not found" said although the set expects an answer. Read docs/QUESTION-PLAN.md for the types."""
import os,re,sys,collections
R=os.path.dirname(os.path.abspath(__file__))+'/../../testdata/question-types/'
lab={}
for l in open(R+'labelled-200.tsv',encoding='utf-8'):
    if l.startswith('#'): continue
    s,i,t,q,e=l.rstrip('\n').split('\t'); lab[(s,i)]=(t,e)
for l in open(R+'questions.tsv',encoding='utf-8'):
    if l.startswith('#'): continue
    i,t,f,q,e=l.rstrip('\n').split('\t'); lab[('question-types',i)]=(t,e)
NOTF=re.compile(r"couldn't find|not in your|no row|leaves .* blank|doesn't say",re.I)
NUM=re.compile(r'\d')
DATE=re.compile(r'\b(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|(19|20)\d\d|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|monday|tuesday|wednesday|thursday|friday|saturday|sunday|\d{1,2}(:\d\d)? ?(am|pm))',re.I)
DUR=re.compile(r'\b(\d+|one|two|three|four|five|six|seven|eight|nine|ten|twelve)\s*(-\s*)?(day|week|month|year|hour|minute)s?\b|lifelong|life',re.I)
FREQ=re.compile(r'\b(once|twice|thrice|daily|weekly|monthly|every|per (day|week|month|year)|a (day|week|month|year)|\d-\d-\d|od|bd|tds|bid|tid)\b',re.I)
def items(a): return len([x for x in re.split(r'\n|•|⏎|;|,(?![\d])| and ',a) if x.strip()])
SHAPE={
 'count':lambda a:bool(NUM.search(a)),'calc':lambda a:bool(NUM.search(a)),'lookup':lambda a:True,
 'when':lambda a:bool(DATE.search(a) or DUR.search(a)),'how_long':lambda a:bool(DUR.search(a)),
 'how_often':lambda a:bool(FREQ.search(a)),'list':lambda a:items(a)>=2,
 'yesno':lambda a:bool(re.match(r'\s*(yes|no)\b',a,re.I)),
 'compare':lambda a:len(a.split())<=25 and items(a)<=2,'extreme':lambda a:len(a.split())<=25,
 'which':lambda a:len(a.split())<=25,
}
by=collections.defaultdict(lambda:[0,0,0,0])
for f in os.listdir(sys.argv[1]):
    s=f[:-4]; L=open(os.path.join(sys.argv[1],f),encoding='utf-8').read().split('\n')
    for k,l in enumerate(L):
        if not l.startswith(('PASS ','FAIL ')): continue
        i=l.split()[1]
        if (s,i) not in lab: continue
        t,e=lab[(s,i)]; a=L[k+1].split('=> ',1)[1]
        b=by[t]; b[0]+=1; b[1]+=l.startswith('PASS')
        nf=bool(NOTF.search(a))
        b[2]+= (not nf) and SHAPE.get(t,lambda a:True)(a)
        b[3]+= nf and e!='-' and not e.startswith('!')
tot=[0,0,0,0]
print(f"{'type':10} {'n':>4} {'right':>6} {'shape':>6} {'false-not-found':>16}")
for t,b in sorted(by.items(),key=lambda x:-x[1][0]):
    print(f"{t:10} {b[0]:4} {b[1]:6} {b[2]:6} {b[3]:16}"); tot=[x+y for x,y in zip(tot,b)]
print(f"{'all':10} {tot[0]:4} {tot[1]:6} {tot[2]:6} {tot[3]:16}")
