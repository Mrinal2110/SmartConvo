import csv, random, os, shutil, collections
rnd = random.Random(31); T = '/mnt/project-files/dore-testsets'; H = '/mnt/project-files/dore-holdout'
def write(d, hdr, rows):
    open(f'{d}/questions.tsv', 'w').write('\n'.join(hdr + rows) + '\n'); print(d, len(rows), sum(r.endswith('\t-') for r in rows), 'traps')
rows = []; n = [0]
def add(p, c, f, q, e): n[0] += 1; rows.append(f"{p}{n[0]:03d}\t{c}\t{f}\t{q}\t{e}")
# ---- Hindu deity names (MIT), Devanagari cells
d = f'{T}/tables/deity-names'; os.makedirs(d, exist_ok=True); F = 'Names.csv'; shutil.copy('/tmp/ds3/a85/Names.csv', d); shutil.copy('/tmp/ds3/a85/LICENSE', f'{d}/LICENSE-MIT.md')
r = list(csv.DictReader(open('/tmp/ds3/a85/Names.csv', encoding='utf-8-sig'))); nc = collections.Counter(x['name'] for x in r)
u = [x for x in r if nc[x['name']] == 1]
for x in rnd.sample(u, 10): add('g', 'meaning', F, f"What does the name {x['name']} mean?", x['meaning'])
for x in rnd.sample(u, 5): add('g', 'mantra', F, f"What is the mantra for {x['name']}?", x['mantra'])
for x in rnd.sample(u, 3): add('g', 'sanskrit', F, f"How is the {x['name']} mantra written in Sanskrit?", x['sanskrit'].split()[1] if len(x['sanskrit'].split()) > 1 else x['sanskrit'])
for x in rnd.sample(u, 4): add('g', 'belongs', F, f"Which deity is the name {x['name']} for?", x['belongs_to'])
bc = collections.Counter(x['belongs_to'] for x in r)
for g in bc: add('g', 'count', F, f'How many names of {g} are listed?', str(bc[g]))
mean = {x['meaning'].lower(): x for x in u}
for x in rnd.sample(u, 3): add('g', 'reverse', F, f"Which name means \"{x['meaning']}\"?", x['name'])
for nm in ['Ganesha', 'Hanuman', 'Murugan']:
    if not any(nm.lower() in x['name'].lower() for x in r): add('g', 'trap/row', F, f'What does the name {nm} mean?', '-')
add('g', 'trap/row', F, 'How many names of Lakshmi are listed?', '-' if 'Lakshmi' not in bc else 'CHECK')
add('g', 'trap/column', F, 'On which day should the Maheshwar mantra be chanted?', '-')
add('g', 'trap/column', F, 'Which temple is associated with Shivay?', '-')
write(d, ['# Names of Shiva, Narayan and Devi with meaning, mantra and Sanskrit (Devanagari) text. Avadhoot Kesarkar, MIT (LICENSE-MIT.md). Answers computed before any engine run.'], rows)
# ---- TCS stock info: headerless key,value CSV (private)
d = f'{T}/tables/tcs-company-info'; os.makedirs(d, exist_ok=True); F = 'TCS_stock_info.csv'; shutil.copy('/tmp/ds3/a81/' + F, d); rows.clear(); n[0] = 0
kv = {k: v for k, v, *_ in csv.reader(open('/tmp/ds3/a81/' + F)) }
for k, q in [('city', 'In which city is TCS based?'), ('fullTimeEmployees', 'How many full-time employees does TCS have?'), ('sector', 'Which sector is TCS in?'), ('phone', 'What is the phone number of TCS?'),
             ('website', 'What is the TCS website?'), ('industry', 'What industry is TCS in?'), ('currentPrice', 'What is the current share price?'), ('recommendationKey', 'What do analysts recommend?'),
             ('numberOfAnalystOpinions', 'How many analyst opinions are there?'), ('targetHighPrice', 'What is the highest target price?'), ('profitMargins', 'What is the profit margin?'), ('financialCurrency', 'In which currency are the financials reported?'),
             ('zip', 'What is the PIN code of the TCS office?'), ('address1', 'What is the address of TCS?'), ('totalDebt', 'What is the total debt?')]:
    if k in kv: add('k', 'key-value', F, q, kv[k])
for q in ['Who is the CEO of TCS?', 'When was TCS founded?', 'What is the dividend yield of Infosys?', 'How many offices does TCS have in the USA?']: add('k', 'trap', F, q, '-')
write(d, ['# TCS company info as a headerless key,value CSV (Yahoo Finance export, owner archive 81, no licence: PRIVATE). companyOfficers is empty, so "CEO" is a trap.'], rows)
# ---- HELD-OUT: TCS price history + dividends (private, never shared with engine thread)
d = f'{H}/tables/tcs-history-r1'; os.makedirs(d, exist_ok=True); rows.clear(); n[0] = 0
for F in ['TCS_stock_history.csv', 'TCS_stock_action.csv']: shutil.copy('/tmp/ds3/a81/' + F, d)
h = list(csv.DictReader(open('/tmp/ds3/a81/TCS_stock_history.csv')))
r2 = lambda v: f'{float(v):.2f}'.rstrip('0').rstrip('.')
for x in rnd.sample(h, 8): add('h', 'close', 'TCS_stock_history.csv', f"What was the closing price on {x['Date']}?", r2(x['Close']))
for x in rnd.sample(h, 4): add('h', 'volume', 'TCS_stock_history.csv', f"How many shares were traded on {x['Date']}?", x['Volume'])
for y in ['2010', '2020']:
    hy = [x for x in h if x['Date'].startswith(y)]; m = max(hy, key=lambda x: float(x['High']))
    add('h', 'max', 'TCS_stock_history.csv', f'What was the highest price in {y}?', r2(m['High']))
a = [x for x in csv.DictReader(open('/tmp/ds3/a81/TCS_stock_action.csv'))]
for x in rnd.sample([y for y in a if float(y['Dividends']) > 0], 4): add('h', 'dividend', 'TCS_stock_action.csv', f"What dividend was paid on {x['Date']}?", r2(x['Dividends']))
sp = [x for x in a if float(x['Stock Splits']) > 0]
if sp: add('h', 'split', 'TCS_stock_action.csv', 'When was there a stock split?', '&&'.join(x['Date'] for x in sp[:2]))
add('h', 'trap/date', 'TCS_stock_history.csv', 'What was the closing price on 2001-05-10?', '-')
add('h', 'trap/date', 'TCS_stock_history.csv', 'What was the closing price on 2026-12-25?', '-')
add('h', 'trap/column', 'TCS_stock_history.csv', 'What was the price-to-earnings ratio on 2020-03-02?', '-')
add('h', 'trap/row', 'TCS_stock_action.csv', 'What dividend did Infosys pay in 2020?', '-')
write(d, ['# HELD-OUT (independent tester). Never share with the engine thread.', '# TCS daily prices 2002-2026 and dividends (Yahoo export, owner archive 81, PRIVATE). Prices checked to 2 decimals.'], rows)
