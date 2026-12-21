import json, random, sys, os, shutil, datetime, collections
src, out = sys.argv[1], sys.argv[2]; os.makedirs(out, exist_ok=True)
rnd = random.Random(11); rows = []; n = 0
def add(cat, fn, q, e):
    global n; n += 1; rows.append(f"b{n:03d}\t{cat}\t{fn}\t{q}\t{e}")
MERCH_TRAPS = ['Starbucks', 'Uber Eats', 'Netflix', 'Shell Petrol Station', 'Amazon Prime']
for i in range(1, 11):
    d = json.load(open(f'{src}/ground_truth/statement_{i:02d}.json'))
    fn = f'statement_{i:02d}.pdf'; shutil.copy(f'{src}/synthetic_pdfs/{fn}', f'{out}/{fn}')
    fmt = d['date_format_strptime']; tx = d['transactions']
    pr = lambda iso: datetime.date.fromisoformat(iso).strftime(fmt)
    add('holder', fn, 'Whose account is this statement for?', d['holder'])
    add('account', fn, 'What is the account number?', d['account_number'])
    add('count', fn, 'How many transactions are listed?', str(d['transaction_count']))
    sh = lambda t: t['description'].split(',')[0].strip()
    cnt = collections.Counter(sh(t) for t in tx)
    once = [t for t in tx if cnt[sh(t)] == 1]
    rnd.shuffle(once)
    for t in once[:3]:
        a = t['amount'].lstrip('-').replace('$', '')
        add('amount', fn, f"How much was the {sh(t)} transaction?", a)
    for t in once[3:5]:
        add('date', fn, f"On what date was the {sh(t)} transaction?", pr(t['date']) + '||' + t['date'])
    # same-merchant rows: need date to pick the row
    multi = [t for t in tx if cnt[sh(t)] > 1]
    if multi:
        t = rnd.choice(multi)
        add('amount-by-date', fn, f"How much was the {sh(t)} transaction on {pr(t['date'])}?", t['amount'].lstrip('-').replace('$', ''))
    if d['has_balance_column']:
        t = rnd.choice(tx[1:-1])
        add('balance', fn, f"What was the balance after the {sh(t)} transaction on {pr(t['date'])}?", t['balance'])
        add('closing', fn, 'What is the closing balance at the end of the statement?', d['closing_balance'])
    else:
        add('trap/balance', fn, 'What is the closing balance at the end of the statement?', '-')
    add('trap/merchant', fn, f'How much was spent at {MERCH_TRAPS[i % 5]}?', '-')
    add('trap/field', fn, ['What is the IFSC code?', 'What is the overdraft limit?', 'What is the branch address?', 'What is the interest rate on the account?', "What is the account holder's phone number?"][i % 5], '-')
    used = {t['date'] for t in tx}
    dd = datetime.date(2026, 2, 1)
    while dd.isoformat() in used: dd += datetime.timedelta(days=1)
    add('trap/date', fn, f'How much was the transaction on {dd.strftime(fmt)}?', '-')
hdr = ['# Synthetic bank statement PDFs (Quarry Data, CC BY 4.0, see SOURCE.md). Answers from ground_truth JSON, written before any engine run.',
       "# Layouts: grid, whitespace, horizontal-rule; 4 have wrapped descriptions; date styles vary per statement. '-' = not in the statement."]
open(f'{out}/questions.tsv', 'w').write('\n'.join(hdr + rows) + '\n'); print(n, 'questions', sum(r.endswith('\t-') for r in rows), 'traps')
