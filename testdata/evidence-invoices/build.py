import json, random, sys, os, datetime, collections
src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
cs = [json.loads(l) for l in open(os.path.join(src, 'cases.jsonl'))]
test = [c for c in cs if c['split'] == 'test']
rnd = random.Random(7)
pick = []
for fam in ['F2','F3','F4','F5','F6','F7']:
    by = collections.defaultdict(list)
    for c in test:
        if c['template_family'] == fam: by[c['category']].append(c)
    for cat in ['clean','missing','conflicting','ocr_noise','injection']:
        if by[cat]: pick.append(rnd.choice(by[cat]))
def dates(iso):
    d = datetime.date.fromisoformat(iso); m = d.strftime('%B'); mm = d.strftime('%b')
    suf = 'th' if 11 <= d.day <= 13 else {1:'st',2:'nd',3:'rd'}.get(d.day % 10, 'th')
    f = [f'{d.day:02d}/{d.month:02d}/{d.year}', f'{d.day:02d}-{mm}-{d.year}', f'{d.day}-{mm}-{d.year}', f'{d.day} {m} {d.year}', f'{d.day:02d} {m} {d.year}',
         f'{m} {d.day} {d.year}', f'{d.day}{suf} {m} {d.year}', f'{d.day:02d}.{d.month:02d}.{d.year}', f'{d.day:02d}-{d.month:02d}-{d.year}', iso,
         f'{d.day} {mm} {d.year}', f'{d.day:02d} {mm} {d.year}', f'{d.day:02d}-{mm.upper()}-{d.year}', f'{d.day:02d}/{mm}/{d.year}']
    return '||'.join(dict.fromkeys(f))
Q = {'supplier_name': ['Who is the supplier on this invoice?', 'Which company issued this bill?'],
     'udyam_number': ["What is the supplier's Udyam registration number?", 'What is the Udyam number?'],
     'invoice_number': ['What is the invoice number?', 'What is the bill number?'],
     'invoice_date': ['What is the date of the invoice?', 'When was this invoice raised?'],
     'invoice_amount': ['What is the total amount payable on this invoice?', 'How much is the grand total including GST?'],
     'credit_days': ['How many days of credit are allowed for payment?', 'Within how many days must the bill be paid?'],
     'acceptance_date': ['On what date were the goods accepted?', 'When did the buyer accept the goods?']}
rows = []; n = 0; skipped = 0
for c in pick:
    fn = f"{c['case_id']}.txt"
    open(os.path.join(out, fn), 'w').write(c['text'])
    inj = c.get('injected') or {}
    for k, qs in Q.items():
        v = c['gold'][k]
        if c['category'] == 'conflicting' and inj.get('conflict_field') == k: skipped += 1; continue
        if v is None: exp = '-'
        elif k.endswith('_date'): exp = dates(v)
        elif k == 'supplier_name':
            core = v.replace(' Pvt. Ltd.', '').replace(' Ltd.', '').replace(' LLP', '').strip()
            exp = core
        else: exp = str(v)
        n += 1
        rows.append(f"e{n:03d}\t{k}/{c['category']}/{c['template_family']}\t{fn}\t{rnd.choice(qs)}\t{exp}")
hdr = ["# Evidence-grounded invoice bundles (Shroddha Ghosh, CC BY 4.0, see SOURCE.md). Test families F2-F7 only (no dev templates).",
       "# Written from the gold labels before any engine run. '-' = field absent, must say not found. Conflicting fields skipped (checker cannot score 'papers disagree')."]
open(os.path.join(out, 'questions.tsv'), 'w').write('\n'.join(hdr + rows) + '\n')
print(len(pick), 'cases', n, 'questions', skipped, 'conflict skipped', sum(r.endswith('\t-') for r in rows), 'traps')
TRAPS = [('phone', "What is the supplier's phone number?", ['phone','mobile','tel']),
         ('tds', 'How much TDS was deducted?', ['tds']),
         ('vehicle', 'What is the vehicle number of the truck?', ['vehicle']),
         ('insurance', 'What is the transit insurance policy number?', ['insurance','policy']),
         ('discount', 'What discount was given on the invoice?', ['discount'])]
extra = []
for i, c in enumerate(pick):
    fn = f"{c['case_id']}.txt"; t = c['text'].lower()
    for j in range(2):
        key, q, words = TRAPS[(2 * i + j) % len(TRAPS)]
        if any(w in t for w in words): continue
        n += 1; extra.append(f"e{n:03d}\ttrap/{key}/{c['template_family']}\t{fn}\t{q}\t-")
open(os.path.join(out, 'questions.tsv'), 'a').write('\n'.join(extra) + '\n')
print('traps added', len(extra))
