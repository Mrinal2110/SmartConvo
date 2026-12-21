import csv,random,collections
random.seed(9)
src='/tmp/ds9/T001936/Indian Packaged Foods Nutritional Composition Data/packaged_foods_india.csv'
r=list(csv.DictReader(open(src,encoding='utf-8-sig')))
for x in r:x['Item name']=x['Item name'].replace('®','').strip()
k=collections.Counter(x['Item name'].lower() for x in r)
r=[x for x in r if k[x['Item name'].lower()]==1 and x['Item name']]
s=random.sample(r,150)
cols=['Item name','Brand_Name','Category','Sub_Category','Ingredients','Serving_Size_g','Calories_kcal','Carbohydrates_g','Proteins_g','Total_Fat_g','Sugar_g','Sodium_mg','Price_INR']
out='/mnt/project-files/dore-testsets/tables/packaged-foods/';F='packaged-foods.csv'
with open(out+F,'w',newline='') as f:
  w=csv.writer(f);w.writerow(cols)
  for x in s:w.writerow([' '.join(x[c].split()) for c in cols])
q=[];n=0
def add(c,qq,e):
  global n;n+=1;q.append(f"pf{n:02d}\t{c}\t{F}\t{qq}\t{e}")
for x in s[:5]:add('lookup',f"How many calories are in {x['Item name']}?",x['Calories_kcal'])
for x in s[5:9]:add('lookup',f"How much sugar does {x['Item name']} have?",x['Sugar_g'])
for x in s[9:12]:add('lookup',f"What is the protein content of {x['Item name']}?",x['Proteins_g'])
for x in s[12:16]:add('lookup',f"What is the price of {x['Item name']}?",x['Price_INR'])
for x in s[16:20]:add('lookup',f"Which brand makes {x['Item name']}?",x['Brand_Name'])
for x in s[20:23]:add('lookup',f"What is the sodium content of {x['Item name']}?",x['Sodium_mg'])
c=collections.Counter(x['Category'] for x in s);t=c.most_common(1)[0]
add('count',f"How many products are in the {t[0].lower()} category?",str(t[1]))
b=collections.Counter(x['Brand_Name'] for x in s).most_common(1)[0]
add('count',f"How many products are from {b[0]}?",str(b[1]))
hi=max(s,key=lambda x:float(x['Calories_kcal'] or 0));add('max',"Which product has the most calories?",hi['Item name'])
for qq in ["What is the FSSAI licence number of "+s[30]['Item name']+"?","What is the expiry date of "+s[31]['Item name']+"?","How much vitamin D is in "+s[32]['Item name']+"?","How many calories are in Amul Kool Kesar Badam Milk 1 litre?","What is the price of Haldiram's Rasgulla 5 kg tin?","Where is "+s[33]['Item name']+" manufactured?"]:add('trap',qq,'-')
open(out+'questions.tsv','w').write("# today: 2026-12-21\n# Indian packaged foods nutrition labels (852 products, owner archive 2026-12-21T001936, CC BY 4.0, credit: dataset authors). 150 sampled rows.\n"+"\n".join(q)+"\n")
print(len(q))
