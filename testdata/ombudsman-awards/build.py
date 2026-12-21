import csv,random,collections
random.seed(8)
r=[x for x in csv.DictReader(open('/tmp/ds8/awards.csv')) if x['ground_span'] and x['insurer'] and x['award_date'] and x['outcome']!='not extracted']
ids=collections.Counter(x['award_id'] for x in r)
r=[x for x in r if ids[x['award_id']]==1]
s=random.sample(r,120)
cols=['award_id','claim_type','insurer','award_date','outcome','ground_span']
out='/mnt/project-files/dore-testsets/tables/ombudsman-awards/'
with open(out+'ombudsman-awards.csv','w',newline='') as f:
  w=csv.writer(f);w.writerow(cols)
  for x in s:w.writerow([x[c].replace('\n',' ') for c in cols])
F='ombudsman-awards.csv';q=[];n=0
def add(cat,qq,e):
  global n;n+=1;q.append(f"om{n:02d}\t{cat}\t{F}\t{qq}\t{e}")
for x in s[:6]:add('lookup',f"Which insurer is named in award {x['award_id']}?",x['insurer'])
for x in s[6:11]:add('lookup',f"What was the outcome of award {x['award_id']}?",x['outcome'])
for x in s[11:15]:add('lookup',f"On what date was award {x['award_id']} made?",x['award_date'])
for x in s[15:18]:add('lookup',f"What claim type is award {x['award_id']}?",x['claim_type'])
c=collections.Counter(x['outcome'] for x in s);add('count',"How many awards were dismissed?",str(c['dismissed']))
c2=collections.Counter(x['insurer'] for x in s);top=c2.most_common(1)[0];add('count',f"How many awards name {top[0]} as insurer?",str(top[1]))
add('count',"How many awards are health claims?",str(sum(x['claim_type']=='health' for x in s)))
for qq in ["Which hospital treated the complainant in award "+s[20]['award_id']+"?","What was the claim amount in award "+s[21]['award_id']+"?","What is the policy number in award "+s[22]['award_id']+"?","Which insurer is named in award BNG-H-999-2122-9999?","What was the outcome of the award from New India Assurance dated 1999-01-01?","Who was the Ombudsman who signed award "+s[23]['award_id']+"?"]:add('trap',qq,'-')
open(out+'questions.tsv','w').write("# today: 2026-12-21\nid\tcategory\tfile\tquestion\texpected\n"+"\n".join(q)+"\n")
print(len(q))
