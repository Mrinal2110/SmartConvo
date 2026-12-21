"""Turns big tables into checkable question sets ("practice at volume").

Usage: python3 -I gen_tables.py <spec name|all> <source dir> <out dir>
Each spec names a CSV, its key column(s), the thing a row is (district, film...), and plain-English names for
some columns. Questions are made from templates (lookup, most/least, compare, count) with a fixed seed, and the
expected answer is computed from the table itself, so nobody hand-writes answers. The question wording uses
the plain names, not the column codes, which is the point: it tests whether the engine maps everyday words to
the table's own headers. Output: <out dir>/<spec>/ with the CSV and a 5-column questions.tsv (category = type).
The data stays outside git unless its licence allows it (see PROJECT_STATE section 7).
"""
import csv, os, random, re, shutil, sys
from collections import Counter

def num(v):
    v = (v or '').strip().replace(',', '').rstrip('%')
    try: return float(v)
    except ValueError: return None

def title(s):
    s = s.strip()
    return s.title().replace(' And ', ' and ').replace(' Of ', ' of ').replace('&', 'and') if s.isupper() else s

MONTHS = dict(JAN='January', FEB='February', MAR='March', APR='April', MAY='May', JUN='June', JUL='July',
              AUG='August', SEP='September', OCT='October', NOV='November', DEC='December')

SPECS = {
 'rain-districts': dict(file='district wise rainfall normal.csv', keys=['DISTRICT'], noun='district',
     cols={**{k: f'normal {v} rainfall' for k, v in MONTHS.items()}, 'ANNUAL': 'normal annual rainfall', 'Jun-Sep': 'monsoon (June to September) rainfall'}),
 'rain-years': dict(file='rainfall in india 1901-2015.csv', keys=['SUBDIVISION', 'YEAR'], noun='subdivision',
     cols={**{k: f'{v} rainfall' for k, v in MONTHS.items()}, 'ANNUAL': 'annual rainfall'}),
 'census-districts': dict(file='india-districts-census-2011.csv', keys=['District name'], noun='district',
     cols={'Population': 'population', 'Male': 'male population', 'Female': 'female population', 'Literate': 'number of literate people',
           'Workers': 'number of workers', 'Hindus': 'number of Hindus', 'Muslims': 'number of Muslims', 'Christians': 'number of Christians',
           'LPG_or_PNG_Households': 'households with LPG or PNG', 'Households_with_Internet': 'households with internet'}),
 'crime-districts': dict(file='01_District_wise_crimes_committed_IPC_2014.csv', keys=['District'], noun='district',
     cols={'Murder': '#murders', 'Rape': '#rapes', 'Robbery': '#robberies', 'Theft': '#thefts', 'Dowry Deaths': '#dowry deaths',
           'Total Cognizable IPC crimes': 'total number of IPC crimes'}, skip=r'^(total|zz total)', where=lambda r: not r['District'].lower().startswith(('total', 'grp', 'crime', 'cid', 'railway', 'g.r.p', 'ri'))),
 'schools-states': dict(file='2015_16_Statewise_Elementary.csv', keys=['STATNAME'], noun='state',
     cols={'SCHTOT': 'total number of schools', 'SEXRATIO': 'sex ratio', 'OVERALL_LI': 'overall literacy rate', 'FEMALE_LIT': 'female literacy rate',
           'AREA_SQKM': 'area in square km', 'DISTRICTS': 'number of districts', 'VILLAGES': 'number of villages', 'BLOCKS': 'number of blocks'}),
 'imdb-india': dict(file='IMDb Movies India.csv', keys=['Name'], noun='film',
     cols={'Rating': 'rating', 'Votes': 'number of votes'}, text={'Director': 'Who directed {k}?', 'Year': 'In which year was {k} released?', 'Genre': 'What genre is {k}?'},
     where=lambda r: num(r['Rating']) is not None and r['Name'].strip() and r['Director'].strip()),
 'shark-tank': dict(file='ShartankIndiaAllPitches.csv', keys=['Brand'], noun='brand',
     cols={'Investment Amount (In Lakhs INR) ': 'investment amount', 'Equity': 'equity given'}, text={'Idea': 'What does {k} sell?'}),
 'unemployment': dict(file='Unemployment in India.csv', keys=['Region', ' Date'], noun='state',
     cols={' Estimated Unemployment Rate (%)': 'urban unemployment rate', ' Estimated Labour Participation Rate (%)': 'urban labour participation rate'},
     where=lambda r: (r.get('Area') or '').strip() == 'Urban'),
}

def keyphrase(spec, r):
    ks = spec['keys']; k = title(r[ks[0]])
    if len(ks) == 1: return k, ''
    second = r[ks[1]].strip()
    m = re.match(r'(\d\d)-(\d\d)-(\d{4})', second)
    if m: second = f"{list(MONTHS.values())[int(m.group(2)) - 1]} {m.group(3)}"
    return k, second

def plain(p): return re.sub(r'^(#|number of |total number of )', lambda m: 'total ' if m.group(1).startswith('total') else '', p)

def make(name, src, out, per=8, seed=11):
    spec = SPECS[name]; rnd = random.Random(seed)
    path = next((os.path.join(d, f) for d, _, fs in os.walk(src) for f in fs if f == spec['file']), None)
    if not path: print(name, 'missing', spec['file']); return
    rows = list(csv.DictReader(open(path, encoding='utf-8-sig', errors='replace')))
    # A key is unique only if it is unique in the whole file the engine reads, not just in the rows kept.
    allkeys = Counter(tuple((r.get(k) or '').strip().lower() for k in spec['keys']) for r in rows)
    rows = [r for r in rows if all((r.get(k) or '').strip() for k in spec['keys']) and spec.get('where', lambda r: True)(r)]
    k0 = spec['keys'][0]
    counts = allkeys
    uniq = [r for r in rows if counts[tuple(r[k].strip().lower() for k in spec['keys'])] == 1]
    cols = [c for c in spec['cols'] if c in rows[0]]
    noun, nouns = spec['noun'], spec['noun'] + ('s' if not spec['noun'].endswith('s') else '')
    qs = []
    def add(t, q, e): qs.append((f'{name[:4]}{len(qs)+1:03d}', t, os.path.basename(path), q, e))
    for _ in range(per * 2):  # lookups
        r = rnd.choice(uniq); c = rnd.choice(cols); v = (r[c] or '').strip()
        if num(v) is None: continue
        k, s = keyphrase(spec, r)
        p = spec['cols'][c]
        if p.startswith('#'): q = f"How many {p[1:]} were reported in {k}?" + ('' if not s else f' in {s}')
        elif p.startswith(('number of ', 'households ')): q = f"How many {re.sub('^number of ', '', p)} are there in {k}?"
        else: q = f"What is the {p} of {k}?" if not s else f"What was the {p} in {k} in {s}?"
        add('lookup', q, v)
    for c, tmpl in spec.get('text', {}).items():  # text lookups
        for r in rnd.sample(uniq, min(per, len(uniq))):
            v = r[c].strip().strip('()')
            if v: add('who' if tmpl.startswith('Who') else 'lookup', tmpl.format(k=title(r[k0])), v.split(',')[0])
    if len(spec['keys']) == 1:
        for c in rnd.sample(cols, min(len(cols), per // 2 + 1)):  # most / least over all rows
            vals = [(num(r[c]), r) for r in uniq if num(r[c]) is not None]
            if len(vals) < 3: continue
            for hi in (True, False):
                best = max(vals, key=lambda x: x[0]) if hi else min(vals, key=lambda x: x[0])
                if sum(1 for v, _ in vals if v == best[0]) > 1: continue
                add('extreme', f"Which {noun} has the {'highest' if hi else 'lowest'} {plain(spec['cols'][c])}?", best[1][k0].strip())
        for _ in range(per):  # compare two rows
            a, b = rnd.sample(uniq, 2); c = rnd.choice(cols)
            va, vb = num(a[c]), num(b[c])
            if va is None or vb is None or va == vb: continue
            add('compare', f"Which has more {plain(spec['cols'][c])}, {title(a[k0])} or {title(b[k0])}?", (a if va > vb else b)[k0].strip())
        for c in rnd.sample(cols, min(len(cols), per // 2 + 1)):  # count above a threshold
            vals = sorted(num(r[c]) for r in uniq if num(r[c]) is not None)
            if len(vals) < 5: continue
            t = vals[int(len(vals) * rnd.uniform(0.6, 0.9))]
            t = float(f'{t:.2g}') if t >= 10 else round(t, 1)
            n = sum(1 for v in vals if v > t)
            add('count', f"How many {nouns} have {plain(spec['cols'][c])} above {str(int(t)) if t >= 10 else f'{t:g}'}?", str(n))
    else:
        by = {}
        for r in uniq: by.setdefault(r[k0].strip(), []).append(r)
        for k in rnd.sample(sorted(by), min(per, len(by))):  # most / least over the second key, within one row group
            c = rnd.choice(cols); vals = [(num(r[c]), r) for r in by[k] if num(r[c]) is not None]
            if len(vals) < 3: continue
            hi = rnd.random() < 0.5
            best = max(vals, key=lambda x: x[0]) if hi else min(vals, key=lambda x: x[0])
            if sum(1 for v, _ in vals if v == best[0]) > 1: continue
            add('extreme', f"When was the {plain(spec['cols'][c])} in {title(k)} {'highest' if hi else 'lowest'}?", keyphrase(spec, best[1])[1])
        for _ in range(per):  # compare two row groups at the same second key
            second = rnd.choice(uniq)[spec['keys'][1]]
            pair = [r for r in uniq if r[spec['keys'][1]] == second]
            if len(pair) < 2: continue
            a, b = rnd.sample(pair, 2); c = rnd.choice(cols); va, vb = num(a[c]), num(b[c])
            if va is None or vb is None or va == vb: continue
            add('compare', f"Which had more {plain(spec['cols'][c])} in {keyphrase(spec, a)[1]}, {title(a[k0])} or {title(b[k0])}?", (a if va > vb else b)[k0].strip())
    d = os.path.join(out, name); os.makedirs(d, exist_ok=True)
    shutil.copy(path, os.path.join(d, os.path.basename(path)))
    with open(os.path.join(d, 'questions.tsv'), 'w', encoding='utf-8') as f:
        f.write(f'# generated by scripts/harness/gen_tables.py {name} (seed {seed}); expected answers computed from the table.\n')
        for row in qs: f.write('\t'.join(x.replace('\t', ' ') for x in row) + '\n')
    print(name, len(qs), 'questions,', len(rows), 'rows')

if __name__ == '__main__':
    names = list(SPECS) if sys.argv[1] == 'all' else sys.argv[1].split(',')
    for n in names: make(n, sys.argv[2], sys.argv[3])
