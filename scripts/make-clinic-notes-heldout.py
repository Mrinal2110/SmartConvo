# Builds made-up clinic notes from MTS-Dialog section summaries (CC BY 4.0, https://github.com/abachaa/MTS-Dialog).
# Usage: python3 SCRIPT <MTS-Dialog csv> <out dir> [seed]
import csv, random, re, sys, os
src, out = sys.argv[1], sys.argv[2]
random.seed(int(sys.argv[3]))
r = list(csv.DictReader(open(src)))
def pool(h, f=lambda t: True):
    return [x for x in r if x['section_header'] == h and 30 < len(x['section_text']) < 600 and f(x['section_text'])]
fam = lambda t: t.lower().startswith('family') or 'mother' in t.lower() or 'father' in t.lower()
soc = lambda t: re.search(r'smok|alcohol|tobacco', t, re.I) and not fam(t)
SECS = [  # key, pool, headings per style, questions
 ('cc', pool('CC'), ['Reason for visit', 'C.C.', 'CHIEF COMPLAINT', 'Chief complaint', 'cc'], ['What brought the patient in?', 'What was the reason for the visit?']),
 ('hpi', pool('GENHX'), ['HISTORY OF PRESENT ILLNESS', 'HPI', 'History of Present Illness', 'History of presenting illness', 'history of present illness'], ['Tell me the present illness', 'How did it start?']),
 ('pmh', pool('PASTMEDICALHX', lambda t: 'surger' not in t.lower()), ['PAST MEDICAL HISTORY', 'PMH', 'Past Medical History', 'Past history', 'past medical hx'], ['Medical history?', 'What conditions has the patient had before?']),
 ('psh', pool('PASTSURGICAL'), ['PAST SURGICAL HISTORY', 'PSH', 'Past Surgical History', 'Previous surgeries', 'past surgical hx'], ['Any previous operations?', 'What is the surgical history?']),
 ('fh', pool('FAM/SOCHX', fam), ['FAMILY HISTORY', 'FH', 'Family History', 'Family history', 'family hx'], ['Family hx?', 'What does the father or mother have?']),
 ('sh', pool('FAM/SOCHX', soc), ['SOCIAL HISTORY', 'SH', 'Social History', 'Personal history', 'social hx'], ['Does the patient drink alcohol?', 'What are the habits?']),
 ('all', pool('ALLERGY'), ['Allergy', 'ALLERGIES', 'Known allergies', 'allergies', 'Drug Allergies'], ['Drug allergies?', 'Is the patient allergic to any medicine?']),
 ('ros', pool('ROS'), ['REVIEW OF SYSTEMS', 'ROS', 'Review of Systems', 'Systemic review', 'review of systems'], ['Systemic review findings?', 'Review of systems?']),
 ('ass', pool('ASSESSMENT'), ['ASSESSMENT', 'A/P', 'Assessment', 'Assessment', 'assessment'], ['What was the assessment?', 'Assessment please']),
 ('dis', pool('DISPOSITION'), ['DISPOSITION', 'Dispo', 'Disposition', 'Disposition', 'disposition'], ['Dispo?', 'Was the patient sent home?']),
]
qs = []
for n in range(5):
    lines = [['MEDICAL CENTER — CLINIC NOTE', 'Outpatient Note', 'Clinic Visit Note', 'CONSULTATION NOTE', 'progress note (scanned)'][n], '']
    for key, p, heads, ask in SECS:
        if not p: continue
        x = p.pop(random.randrange(len(p)))
        t = re.sub(r'\s+', ' ', x['section_text']).strip()
        h = heads[n]
        sep = [':', ':', ' -', ':\n', ' :'][n]
        lines.append(f'{h}{sep} {t}' if not sep.endswith('\n') else f'{h}:\n{t}')
        lines.append('')
        w = re.sub(r'^\d+\.\s+', '', t).split()
        keep = []
        for x in w:
            keep.append(x)
            if len(keep) == 3 or x.endswith('.'): break
        exp = ' '.join(keep).rstrip('.,:;')
        qs.append((f'm{n}{key}', key, f'MTS-Visit-{n+1}.txt', ask[n % 2], exp))
    open(os.path.join(out, f'MTS-Visit-{n+1}.txt'), 'w').write('\n'.join(lines))
with open(os.path.join(out, 'questions.tsv'), 'w') as f:
    f.write('# Clinic notes built from MTS-Dialog section summaries (Ben Abacha et al., EACL 2023, CC BY 4.0). Five heading styles. Held out: other conversations (validation + test set 1), other wording. Written before the first run.\n')
    f.write('# Format: id, category, file, question, expected ("a&&b" all, "a||b" any; "-" = must not answer).\n')
    for q in qs: f.write('\t'.join(q) + '\n')
