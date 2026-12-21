# DoRe engine: learning tree

DoRe reads **any** document the user owns and answers from it, extractively and with a citation. Medical is one
branch of that, not the whole. This file maps every learning area: what it can do, how it scores, what data
teaches it, what still misses, and what it needs next. Update it in the same commit as `PROJECT_STATE.md`.

All areas share one engine (`engine/`), so they live on **one git branch** (`claude/engine-learning`). Separate
git branches per area would edit the same files (`AnswerEngine.kt`, `synonyms.json`) and conflict on every
merge. The areas are separated by **test sets** instead: `scripts/harness/domains.tsv` assigns each set to an
area, and `scripts/harness/run-all.sh` prints a score per area after every run.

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
│   ├── Bills & invoices ... GST invoices (seller, buyer, items, totals)          15/80 private blind  ← weakest
│   └── Résumés ............ CVs (private set only)                                  7/12 private
├── Question understanding . question type, target, conditions, answer shape    see docs/QUESTION-PLAN.md
├── Cross-area exam ........ hard-blind, 37 new questions across all areas          33/37   (blind 29/37)
└── Not testable here ...... scanned pages / phone OCR                              untested
```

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
- **Can do:** invoice number (8/8); some quantities.
- **Sets:** private invoices probe (owner's Kaggle GST invoices, no licence; 8 PDFs, 80 template questions written before the run): **15/80 blind** (2026-12-21). Date 0/8, total 0/8, tax 0/8, buyer 1/8, seller GSTIN 1/8, client city 0/8 (gives the seller's), highest-price item 0/8 (names the "No." column).
- **Misses:** "issued" not linked to "Date of issue"; summary totals block not read; side-by-side Seller/Client columns mixed up; item tables label rows by serial number instead of description.
- **Needs:** **code** (party blocks: seller vs buyer; summary totals; label column skips serial numbers) and words (issued → date of issue, buyer → client, tax → VAT/GST). Then a committed made-up invoice set.

### 9. Scanned pages / phone OCR
- Untested here (no text layer). **Needs:** a phone run with Settings → Accuracy check.

### 10. Question understanding (all areas)
- **Can do today:** nothing explicit; about 40 readers are tried in order and the first answer wins.
- **Sets:** question-types 24/40 blind (compare, most/least, list, yes/no, why/how, durations, calculations); 240 hand-labelled questions for type scoring (`scripts/harness/types.py`).
- **Misses:** never answers "Yes"/"No"; compare 2/7; how long 5/8; calculate 8/12; 19 wrong "not found".
- **Needs:** **code**: the question plan in `docs/QUESTION-PLAN.md`. Owner can add 10–20 real questions per type.

## Parked
- Phone photos and camera input (images inside PDFs and documents stay in scope for later).
- Real-user wording tests, after the engine part is confirmed.
- Reading the question while it is typed (UI).

## How to grow an area
1. Write blind questions on new documents before running anything (5-column `questions.tsv`), and add the set to `domains.tsv`.
2. Run `scripts/harness/run-all.sh`; record the blind score here.
3. Fix words first (`knowledge/*.json`), code second. Never put everyday words in a synonym group.
4. Write a fresh held-out set; if it gains fewer than 3, stop that approach.
5. Flip check (no other answer may break), then update this file, `PROJECT_STATE.md` and `LEARNING-LOG.md` in one commit.
