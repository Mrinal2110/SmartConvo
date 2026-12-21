# DoRe engine: learning tree

DoRe is a **document reader**: it reads any document format the user uploads (PDF, Word, Excel, CSV, text), including images inside those documents. Standalone photo or camera upload is out of scope. It reads any document the user owns and answers from it, extractively and with a citation. Medical is one
branch of that, not the whole. This file maps every learning area: what it can do, how it scores, what data
teaches it, what still misses, and what it needs next. Update it in the same commit as `PROJECT_STATE.md`.

All areas share one engine (`engine/`), so they live on **one git branch** (`claude/engine-learning`). Separate
git branches per area would edit the same files (`AnswerEngine.kt`, `synonyms.json`) and conflict on every
merge. The areas are separated by **test sets** instead: `scripts/harness/domains.tsv` assigns each set to an
area, and `scripts/harness/run-all.sh` prints a score per area after every run.

**Headline metric (owner, 2026-12-21): zero confident wrong answers.** A confident wrong answer is a failed answer stated as an answer (not "not found", not a question back). `run-all.sh` prints the count per area every run. Baseline 2026-12-21: 196 (invoices 101, tables 64, stories 14, questions 7, letters 5, core 3, exam 1, medical 1).

Datasets: verdicts are PURSUE or KILL only (owner, 2026-12-21); PURSUE data with no licence is used as a private test.

Scores: "now" = after tuning (all 5-column sets, current checker, 2026-12-20). "Blind" = first run before any
fix, which is the honest measure of how the engine copes with new documents and wording.

```
DoRe engine (one reader for any document)
├── Core skills ............ dates, sums, lists, typos, follow-ups, asking back     56/66
├── Areas by document type
│   ├── Medical ............ lab reports, discharge, prescriptions, clinic notes    232/235  (held-out blind 50%)
│   ├── Tables ............. CSV, Excel, tables in PDFs (banking, census, jobs)   146/158  (held-out blind 81%)
│   ├── Letters & policies . offer letters, leave/hostel/gym rules, leases          24/40   (held-out blind 40%)  ← weakest
│   ├── Law ................ bare acts, Constitution articles                         9/9
│   ├── Places ............. addresses, city, district, state, PIN                  14/14
│   ├── Stories & reading .. general prose comprehension (FairytaleQA)              15/40   ← weakest
│   ├── Bills & invoices ... GST and pharmacy invoices                            146/343 private (blind 140/343) ← weakest
│   └── Résumés ............ CVs (private set only)                                  7/12 private
├── Question understanding . question type, target, conditions, answer shape    see docs/QUESTION-PLAN.md
├── Cross-area exam ........ hard-blind, 37 new questions across all areas          33/37   (blind 29/37)
├── Images inside documents  scanned pages and pictures in PDFs (OCR)              MUST FIX, test set next
└── Handwriting ............ parked (test first later)
```

## Old app vs main vs this branch (2026-12-21)

Same 599 questions, same checker, runs of 2026-12-20 (live, main) and 2026-12-21 (branch at 9d39084). Tuned on most of them, so this shows what was added, not how the engine does on unseen documents.

| Area | Live app 7b20bd3 | main 417e6b0 | This branch |
|---|---|---|---|
| Medical | 88/235 | 232/235 | 232/235 |
| Tables | 97/158 | 120/158 | 146/158 |
| Places | 2/14 | 14/14 | 14/14 |
| Law | 5/9 | 9/9 | 9/9 |
| Letters | 21/40 | 21/40 | 23/40 |
| Core | 55/66 | 55/66 | 56/66 |
| Stories | 15/40 | 15/40 | 15/40 |
| Mixed exam | 22/37 | 29/37 | 33/37 |
| **All** | **305/599** | **495/599** | **528/599** |

All sets on this branch (right/total, confident wrong): medical 232/235 (1), tables 742/977 (108), invoices 308/607 (19), letters 86/116 (10), law 16/34 (12), questions 24/40 (8), stories 15/40 (14), core 56/66 (3), exam 33/37 (0), places 14/14 (0).

Hidden sets (independent tester): 255/546 with 161 confident wrong at 51d2604, 316/566 with 56 at 9d39084 (20 questions added in between); fresh sets 143/339 with 27.

The scores in the tree and areas below are from earlier rounds; where they differ, the tables above are current.

## Areas

### 1. Core skills (all documents)
- **Can do:** dates and durations, "how many days until", unit conversion, sums and averages from a document, lists, typo tolerance, follow-up questions, asking back when two papers fit.
- **Sets:** calc-dev 5/8, dates-dev 7/7, lists-dev 6/8, clarify-dev 5/6, endings-dev 8/11, neighbour-dev 13/14, typo-dev 12/12.
- **Misses:** some calculations (calc-dev), answer endings, list questions.
- **Needs:** code (calculation routing). No new data needed.

### 2. Medical
- **Can do:** lab values with ranges and flags, trends, discharge summaries, prescription lines (Indian brands → contents), dosing, clinic-note sections, bills and insurer details.
- **Sets:** medical-dev 59/60 (blind 21/60), medical-heldout 30/30 (blind 15/30), medical-reference 8/8, medical-types 20/21, clinic-notes 50/50 + held-out 48/48, medicines 12/12 + held-out 5/6 (blind 1/6). Private: owner's real papers 44/44, 20/20, 39/39.
- **Data:** MTS-Dialog (CC BY), Indian Medicine Dataset (MIT), made-up Indian papers. INDB nutrients: private only.
- **Misses:** blood-group trap asks back instead of "not found"; radiologist as a heading line; brands not in the list (Shelcal).
- **Needs:** more **examples** from new hospitals and labs (each new layout = a blind round). Phone OCR test.

### 3. Tables (CSV, Excel, PDF tables)
- **Big tables (2026-12-21):** `scripts/harness/gen_tables.py` turns any table into checkable questions (lookup, most/least, compare, count) with answers computed from the table. 8 government and public tables (rainfall, district census, NCRB crime, school statistics, IMDb India, Shark Tank, unemployment): **blind 128/295 → about 200/295** after rules: month names → JAN…DEC, place/entity columns are row keys, "how many X in <row>" is a lookup when a column counts X, totals rows are never ranked, "when was it highest" names the year, two words can match one column (SEXRATIO), threshold counts ("above 50"), both rows kept for "A or B".
- **Can do:** row lookup by name and year, highest/lowest with filters, counts, distinct counts, exact quoting, "not found" for years or names not in the table, several-key rows.
- **Sets:** tables-heldout 16/16 (blind 13/16), lookalike 11/12, multikey 12/12, population 13/14, survey 10/10, cost-index 14/14, xlsx-dev 29/30. Private probes: agri 7/7, companies 8/8, FiveThirtyEight 8/8, UGC 7/7, CBSE 7/7, fresher markdown 4/7, **MBBS PDF 0/6**; bank/ins/edu/jobs (see PROJECT_STATE).
- **Data:** FiveThirtyEight (CC BY), staffroom schools (CC BY), IndiaPopulation and social-media survey (MIT). Many no-licence tables kept private.
- **Misses:** PDF tables with wrapped cells (MBBS), markdown notes column, grouped counts ("which make has most claims"), Chandigarh count.
- **Needs:** **code** (PDF ruling lines, a separate project); grouped counts.

### 4. Letters & policies (HR, offers, rules, leases) ← weakest, next focus
- **Can do:** salary, notice period, manager, fees, timings, many direct questions.
- **Sets:** wording-dev 16/20 (blind 14/20), wording-heldout 8/20 (blind 7/20, 2026-12-20).
- **Misses:** says "I couldn't find anything about leave" inside a leave policy (field-missing route); picks a confident wrong sentence (joining fee → late fee; new fathers → casual leave).
- **Needs:** **code**: routing fix, then more **examples** (rental agreements, appointment letters, insurance wording). The vocabulary approach hit its kill line on 2026-12-20.

### 5. Law
- **Can do:** article by number or title, the asked clause of an article, bare-act parts.
- **Sets:** law-bare-act 9/9. Private: Constitution 14/14, held-out 7/8, IndianLegal-QA 19/30.
- **Misses:** "Which article deals with emergency?" picks a long title that mentions it.
- **Needs:** owner's decision on committing the Constitution; then more **examples** (IPC/BNS sections, rental acts).

### 6. Places
- **Can do:** issuer address, city, district, state and PIN; state from a city when not printed.
- **Sets:** places 8/8, places-heldout 6/6.
- **Data:** Indian cities geodata (Apache-2.0). Districts and towns lists (no licence) wait for the owner.
- **Needs:** **data**: licensed district/PIN list (staffroom schools CC BY is a candidate).

### 7. Stories & general reading ← weakest
- **Can do:** who/what questions whose words appear in one sentence.
- **Sets:** stories-fairytaleqa 15/40 blind (18/40 by word overlap). Apache-2.0.
- **Misses:** feelings and reasons ("how did she feel"), answers spread over two sentences, "couldn't find" on clear passages.
- **Needs:** **code** (same routing fix as letters, sentence choice by question type). It's a benchmark to watch, not to tune on question by question.

### 8. Résumés
- **Can do:** name, degree, employers in most layouts.
- **Sets:** private cv 7/12 only (no licence to commit).
- **Misses:** "Company Name" placeholders; degree on the line after its year.
- **Needs:** **data** with a licence, or made-up résumés written to commit.

### 8b. Bills & invoices
- **2026-12-21:** second layout (24 pharmacy invoice PDFs, private, personal names: never committed): 263 blind questions, 125 blind → 131. GSTIN/IFSC without a colon now read as fields; '#' in a label means number.
- **Can do:** invoice number (8/8); some quantities.
- **Sets:** private invoices probe (owner's Kaggle GST invoices, no licence; 8 PDFs, 80 template questions written before the run): **15/80 blind** (2026-12-21). Date 0/8, total 0/8, tax 0/8, buyer 1/8, seller GSTIN 1/8, client city 0/8 (gives the seller's), highest-price item 0/8 (names the "No." column).
- **Misses:** "issued" not linked to "Date of issue"; summary totals block not read; side-by-side Seller/Client columns mixed up; item tables label rows by serial number instead of description.
- **Needs:** **code** (party blocks: seller vs buyer; summary totals; label column skips serial numbers) and words (issued → date of issue, buyer → client, tax → VAT/GST). Then a committed made-up invoice set.

### 9. Images inside documents (must fix, owner 2026-12-21)
- Whatever OCR reads from images inside PDFs and documents must be read accurately and never skipped, and every rule learned for typed text must apply to it.
- **Test plan:** wrap committed test documents and the owner's receipt images as image-only PDF pages; score typed vs imaged per area. The phone uses ML Kit, which can't run here: Tesseract on the JVM is the stand-in [ASSUMPTION: its errors differ from ML Kit's], and a phone run (Settings → Accuracy check) is the real check.
- Handwriting: parked.

### 10. Question understanding (all areas)
- **Can do today:** nothing explicit; about 40 readers are tried in order and the first answer wins.
- **Sets:** question-types 24/40 blind (compare, most/least, list, yes/no, why/how, durations, calculations); 240 hand-labelled questions for type scoring (`scripts/harness/types.py`).
- **Misses:** never answers "Yes"/"No"; compare 2/7; how long 5/8; calculate 8/12; 19 wrong "not found".
- **Needs:** **code**: the question plan in `docs/QUESTION-PLAN.md`. Owner can add 10–20 real questions per type.

## Out of scope / parked
- Standalone photo or camera upload: out of scope (DoRe is a document reader).
- Handwriting: parked.
- Real-user wording tests, after the engine part is confirmed.
- Reading the question while it is typed (UI).

## How to grow an area
1. Write blind questions on new documents before running anything (5-column `questions.tsv`), and add the set to `domains.tsv`.
2. Run `scripts/harness/run-all.sh`; record the blind score here.
3. Fix words first (`knowledge/*.json`), code second. Never put everyday words in a synonym group.
4. Write a fresh held-out set; if it gains fewer than 3, stop that approach.
5. Flip check (no other answer may break), then update this file, `PROJECT_STATE.md` and `LEARNING-LOG.md` in one commit.
