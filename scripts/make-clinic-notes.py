# Builds made-up clinic notes from MTS-Dialog section summaries (CC BY 4.0, https://github.com/abachaa/MTS-Dialog).
# Usage: python3 SCRIPT <MTS-Dialog csv> <out dir> [seed]
import csv, random, re, sys, os
src, out = sys.argv[1], sys.argv[2]
random.seed(11)
r = list(csv.DictReader(open(src)))
def pool(h, f=lambda t: True):
    return [x for x in r if x['section_header'] == h and 30 < len(x['section_text']) < 320 and f(x['section_text'])]
fam = lambda t: t.lower().startswith('family') or 'mother' in t.lower() or 'father' in t.lower()
soc = lambda t: re.search(r'smok|alcohol|tobacco', t, re.I) and not fam(t)
SECS = [  # key, pool, headings per style, questions
 ('cc', pool('CC'), ['CHIEF COMPLAINT', 'CC', 'Chief Complaint', 'Presenting complaint', 'chief complaint'], ['What is the chief complaint?', 'Why did the patient come in?']),
 ('hpi', pool('GENHX'), ['HISTORY OF PRESENT ILLNESS', 'HPI', 'History of Present Illness', 'History of presenting illness', 'history of present illness'], ['What is the history of present illness?', 'What is the HPI?']),
 ('pmh', pool('PASTMEDICALHX', lambda t: 'surger' not in t.lower()), ['PAST MEDICAL HISTORY', 'PMH', 'Past Medical History', 'Past history', 'past medical hx'], ['What is the past medical history?', 'What illnesses has the patient had before?']),
 ('psh', pool('PASTSURGICAL'), ['PAST SURGICAL HISTORY', 'PSH', 'Past Surgical History', 'Previous surgeries', 'past surgical hx'], ['What is the past surgical history?', 'What surgeries has the patient had?']),
 ('fh', pool('FAM/SOCHX', fam), ['FAMILY HISTORY', 'FH', 'Family History', 'Family history', 'family hx'], ['What is the family history?', 'Does anything run in the family?']),
 ('sh', pool('FAM/SOCHX', soc), ['SOCIAL HISTORY', 'SH', 'Social History', 'Personal history', 'social hx'], ['What is the social history?', 'Does the patient smoke or drink?']),
 ('all', pool('ALLERGY'), ['ALLERGIES', 'NKDA / Allergies', 'Allergies', 'Drug allergies', 'allergies'], ['What is the patient allergic to?', 'Any allergies?']),
 ('ros', pool('ROS'), ['REVIEW OF SYSTEMS', 'ROS', 'Review of Systems', 'Systemic review', 'review of systems'], ['What did the review of systems show?', 'What is the ROS?']),
 ('ass', pool('ASSESSMENT'), ['ASSESSMENT', 'A/P', 'Assessment', 'Assessment', 'assessment'], ['What is the assessment?', 'What is the assessment?']),
 ('dis', pool('DISPOSITION'), ['DISPOSITION', 'Dispo', 'Disposition', 'Disposition', 'disposition'], ['What is the disposition?', 'Where did the patient go after the visit?']),
]
qs = []
for n in range(5):
    lines = [['MEDICAL CENTER — CLINIC NOTE', 'Outpatient Note', 'Clinic Visit Note', 'CONSULTATION NOTE', 'progress note (scanned)'][n], '']
    for key, p, heads, ask in SECS:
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
        qs.append((f'm{n}{key}', key, f'MTS-Note-{n+1}.txt', ask[n % 2], exp))
    open(os.path.join(out, f'MTS-Note-{n+1}.txt'), 'w').write('\n'.join(lines))
with open(os.path.join(out, 'questions.tsv'), 'w') as f:
    f.write('# Clinic notes built from MTS-Dialog section summaries (Ben Abacha et al., EACL 2023, CC BY 4.0). Five heading styles. Written before the first run.\n')
    f.write('# Format: id, category, file, question, expected ("a&&b" all, "a||b" any; "-" = must not answer).\n')
    for q in qs: f.write('\t'.join(q) + '\n')
