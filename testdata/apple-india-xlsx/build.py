import csv, random, sys, os, shutil, collections, openpyxl
base = sys.argv[1]; out = sys.argv[2]
def write(d, hdr, rows):
    open(f'{d}/questions.tsv', 'w').write('\n'.join(hdr + rows) + '\n'); print(d, len(rows), sum(r.endswith('\t-') for r in rows), 'traps')
# ---- IPL auction (MIT)
d = f'{out}/tables/ipl-auction'; os.makedirs(d, exist_ok=True); fn = 'IPLPlayerAuctionData.csv'
shutil.copy(f'{base}/a67/{fn}', d)
r = list(csv.DictReader(open(f'{base}/a67/{fn}', encoding='utf-8-sig')))
rnd = random.Random(3); rows = []; n = [0]
def add(p, c, f, q, e): n[0] += 1; rows.append(f"{p}{n[0]:03d}\t{c}\t{f}\t{q}\t{e}")
py = collections.Counter((x['Player'], x['Year']) for x in r)
u = [x for x in r if py[(x['Player'], x['Year'])] == 1]
for x in rnd.sample(u, 8): add('i', 'lookup/amount', fn, f"How much was {x['Player']} bought for in {x['Year']}?", x['Amount'])
for x in rnd.sample(u, 6): add('i', 'lookup/team', fn, f"Which team bought {x['Player']} in {x['Year']}?", x['Team'])
for x in rnd.sample(u, 3): add('i', 'lookup/role', fn, f"What is {x['Player']}'s role?", x['Role'])
for y in ['2015', '2020', '2022']:
    ry = [x for x in r if x['Year'] == y]
    if not ry: continue
    m = max(ry, key=lambda x: int(x['Amount'])); add('i', 'max', fn, f'Who was the most expensive player in the {y} auction?', m['Player'])
    add('i', 'count', fn, f'How many overseas players were bought in {y}?', str(sum(x['Player Origin'] == 'Overseas' for x in ry)))
names = {x['Player'] for x in r}; years = {x['Year'] for x in r}
for p in ['Sachin Tendulkar', 'Kapil Dev', 'Sunil Gavaskar']:
    if p not in names: add('i', 'trap/row', fn, f'How much was {p} bought for?', '-')
for y in ['2005', '2030']:
    if y not in years: add('i', 'trap/year', fn, f'Who was the most expensive player in {y}?', '-')
x = rnd.choice(u); add('i', 'trap/column', fn, f"What is {x['Player']}'s batting average?", '-')
x = rnd.choice(u); add('i', 'trap/column', fn, f"How old was {x['Player']} at the {x['Year']} auction?", '-')
write(d, ['# IPL player auction prices 2013-2022 (Kalilur Rahman, MIT, see SOURCE.md). Amounts in rupees as written. Answers computed before any engine run.'], rows)
# ---- Invoice requirements by country (CC BY)
d = f'{out}/tables/invoice-tax-rules'; os.makedirs(d, exist_ok=True); fn = 'invoice-requirements.csv'
shutil.copy(f'{base}/a60/{fn}', d); rows = []; n[0] = 0
r = list(csv.DictReader(open(f'{base}/a60/{fn}', encoding='utf-8-sig')))
for x in r:
    c = x['country'].split(' (')[0]
    if x['tax_id_label'] and rnd.random() < .5: add('t', 'lookup/tax-id', fn, f'What is the tax ID called in {c}?', x['tax_id_label'])
    elif x['default_taxes']: add('t', 'lookup/rate', fn, f'What is the standard tax rate in {c}?', x['default_taxes'].split()[-1])
for c in rnd.sample([x for x in r if x['currency']], 5): add('t', 'lookup/currency', fn, f"What currency is used in {c['country'].split(' (')[0]}?", c['currency'])
add('t', 'count', fn, 'How many countries are listed?', '23||24')
for c in ['India', 'Singapore', 'China', 'South Africa']:
    if c not in {x['country'] for x in r}: add('t', 'trap/row', fn, f'What is the GST rate in {c}?', '-')
add('t', 'trap/column', fn, 'What is the corporate income tax rate in Germany?', '-')
add('t', 'trap/column', fn, 'What is the invoice late-payment penalty in France?', '-')
write(d, ['# VAT/GST rates and tax-ID labels for 23 countries + EU (Intaj, CC BY 4.0, see SOURCE.md). India is NOT in the table: India questions are traps.'], rows)
# ---- Apple India gifting workbook (CC0)
d = f'{out}/tables/apple-india-xlsx'; os.makedirs(d, exist_ok=True); fn = 'Apple_India_Gifting-SAMPLEData.xlsx'
shutil.copy(f'{base}/a61/{fn}', d); rows = []; n[0] = 0
wb = openpyxl.load_workbook(f'{base}/a61/{fn}', read_only=True)
cat = [row for row in wb['Product_Catalog'].iter_rows(values_only=True)][1:]
for x in rnd.sample([c for c in cat if c[5] and ';' not in str(c[5])], 4):
    add('x', 'catalog/mrp', fn, f'What is the MRP of the {x[1]} {x[2]}?', str(x[5]))
for x in rnd.sample([c for c in cat if c[6]], 2):
    add('x', 'catalog/colours', fn, f'What colours does the {x[1]} {x[2]} come in?', '&&'.join(s.strip() for s in str(x[6]).split(',')[:2]))
dd = [row for row in wb['Data_Dictionary'].iter_rows(values_only=True)][1:]
for x in [y for y in dd if y[0] in ('Is_Gift', 'Delivery_Days', 'City_Tier')]:
    add('x', 'dictionary', fn, f'What does the column {x[0]} mean?', ' '.join(str(x[2]).split()[:4]))
s = [row for row in wb['Sample_5000'].iter_rows(values_only=True)]; H = s[0]; S = [dict(zip(H, v)) for v in s[1:]]
ic = collections.Counter(x['Invoice'] for x in S); one = [x for x in S if ic[x['Invoice']] == 1 and x['Transaction_Type'] == 'Sale']
for x in rnd.sample(one, 5): add('x', 'sample/total', fn, f"What is the total amount of invoice {x['Invoice']}?", str(x['Total_Amount_INR']))
for x in rnd.sample(one, 3): add('x', 'sample/city', fn, f"Which city was invoice {x['Invoice']} from?", x['City'])
for x in rnd.sample(one, 3): add('x', 'sample/payment', fn, f"How was invoice {x['Invoice']} paid?", x['Payment_Method'])
for x in rnd.sample(one, 2): add('x', 'sample/product', fn, f"What product was sold on invoice {x['Invoice']}?", x['Description'].split(' - ')[0])
inv = {str(x['Invoice']) for x in S}
k = 1000004
while str(k) in inv: k += 1
add('x', 'trap/row', fn, f'What is the total amount of invoice {k}?', '-')
add('x', 'trap/column', fn, f"What is the customer's phone number on invoice {one[0]['Invoice']}?", '-')
add('x', 'trap/column', fn, f"What is the IMEI of the device on invoice {one[1]['Invoice']}?", '-')
add('x', 'trap/catalog', fn, 'What is the MRP of the iPhone 13 128GB?', '-' if not any(c[1] == 'iPhone 13' for c in cat) else 'CHECK')
add('x', 'trap/catalog', fn, 'What is the MRP of the Samsung Galaxy S24?', '-')
write(d, ['# Apple India gifting workbook, 4 sheets (Read_Me, Data_Dictionary, Product_Catalog, Sample_5000 x 48 cols). CC0, synthetic sales, see SOURCE.md.', '# Answers computed from the workbook before any engine run.'], rows)
