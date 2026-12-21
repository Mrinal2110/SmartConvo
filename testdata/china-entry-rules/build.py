import csv, random, os, shutil, sys
base, out = sys.argv[1], sys.argv[2]; rnd = random.Random(21)
def write(d, hdr, rows):
    open(f'{d}/questions.tsv', 'w').write('\n'.join(hdr + rows) + '\n'); print(d, len(rows), sum(r.endswith('\t-') for r in rows), 'traps')
# ---- China entry rules (CC BY): two CSVs with prose-heavy cells
d = f'{out}/tables/china-entry-rules'; os.makedirs(d, exist_ok=True)
for f in ['visa_by_passport.csv', 'admission_cycle.csv']: shutil.copy(f'{base}/a77/{f}', d)
rows = []; n = [0]
def add(c, f, q, e): n[0] += 1; rows.append(f"c{n[0]:03d}\t{c}\t{f}\t{q}\t{e}")
NAME = dict(RU='Russian', TR='Turkish', RS='Serbian', DE='German', FR='French', IT='Italian', PL='Polish')
DEST = dict(mainland='mainland China', hong_kong='Hong Kong')
V = 'visa_by_passport.csv'
for x in csv.DictReader(open(f'{base}/a77/{V}')):
    p, dst = NAME[x['passport']], DEST[x['destination']]
    k = rnd.random()
    if k < .35 and x['visa_fee_amount_local'] and x['visa_fee_currency']: add('visa/fee', V, f"How much is the study visa fee for a {p} passport holder going to {dst}?", x['visa_fee_amount_local'])
    elif k < .7: add('visa/free-days', V, f"How many visa-free days does a {p} passport get in {dst}?", x['short_stay_visa_free_days'])
    else: add('visa/type', V, f"Which visa does a {p} student need for {dst}?", 'X1' if x['destination'] == 'mainland' else 'student visa')
add('trap/row', V, 'How much is the study visa fee for an Indian passport holder going to mainland China?', '-')
add('trap/row', V, 'How many visa-free days does a Japanese passport get in Hong Kong?', '-')
add('trap/column', V, 'How much tuition does a German student pay in Hong Kong?', '-')
A = 'admission_cycle.csv'
pretty = lambda s: s.replace('-', ' ').title().replace(' Of ', ' of ').replace(' And ', ' and ').replace('Xi An', "Xi'an").replace('The ', 'the ')
for x in list(csv.DictReader(open(f'{base}/a77/{A}'))):
    u = pretty(x['university_id']); k = rnd.random()
    if k < .45: add('admission/deadline', A, f"What is the application deadline at {u}?", (__import__('re').search(r'\d{4}-\d\d-\d\d', x['application_deadline']) or __import__('re').search(r'.+', x['application_deadline'])).group(0))
    elif k < .75 and x['application_open']: add('admission/open', A, f"When do applications open at {u}?", x['application_open'])
    else: add('admission/csca', A, f"Is the CSCA test required at {u}?", {'true': 'true||required||yes', 'false': 'false||not required||no', 'optional': 'optional'}.get(x['csca_required'], x['csca_required']))
add('trap/row', A, 'What is the application deadline at Beijing Normal University?', '-')
add('trap/row', A, 'When do applications open at IIT Delhi?', '-')
add('trap/column', A, 'How many international students does Fudan University admit each year?', '-')
add('trap/column', A, 'What is the hostel fee at Wuhan University?', '-')
write(d, ['# China and Hong Kong entry rules for international bachelor applicants (The Long Bet / mariascales.com, CC BY 4.0, see SOURCE.md). Long prose cells, coded keys (RU, mainland, tsinghua-university).', '# Answers computed from the CSVs before any engine run.'], rows)
# ---- Eurostat NEET youth quickstart (licence not in zip -> private)
d = f'{out}/tables/eu-neet-youth'; os.makedirs(d, exist_ok=True); F = 'european_neet_youth_quickstart.csv'
shutil.copy(f'{base}/a76/{F}', d); rows = []; n[0] = 0
r = [x for x in csv.DictReader(open(f'{base}/a76/{F}')) if not x['country'].startswith('European')]
C = [('neet_rate_15_29_pct', 'NEET rate for 15 to 29 year olds'), ('neet_women_15_29_pct', 'NEET rate for women aged 15 to 29'), ('neet_men_15_29_pct', 'NEET rate for men aged 15 to 29'), ('neet_rate_15_24_pct', 'NEET rate for 15 to 24 year olds')]
for x in rnd.sample([y for y in r if y['neet_rate_15_29_pct']], 20):
    col, name = rnd.choice(C)
    add('lookup', F, f"What was the {name} in {x['country']} in {x['year']}?", x[col] or '-')
for yr in ['2015', '2023']:
    ry = [y for y in r if y['year'] == yr and y['neet_rate_15_29_pct']]
    m = max(ry, key=lambda y: float(y['neet_rate_15_29_pct'])); add('max', F, f'Which country had the highest NEET rate for 15 to 29 year olds in {yr}?', m['country'])
    m = min(ry, key=lambda y: float(y['neet_rate_15_29_pct'])); add('min', F, f'Which country had the lowest NEET rate for 15 to 29 year olds in {yr}?', m['country'])
for q in ['What was the NEET rate in India in 2020?', 'What was the NEET rate in Austria in 1995?', 'What was the NEET rate in Japan in 2015?', 'What was the youth unemployment rate in Spain in 2020?', 'How many young people were NEET in Italy in 2019?']:
    add('trap', F, q, '-')
write(d, ['# Eurostat NEET youth rates by country and year (quickstart file, owner archive 76). Licence not stated in the zip: PRIVATE until confirmed.', '# NEET = not in employment, education or training. Answers computed before any engine run.'], rows)
