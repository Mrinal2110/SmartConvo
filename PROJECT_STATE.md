# PROJECT_STATE — dore core engine learning

Hand-over file. A new Claude session (any account) should be able to continue from this file alone.
**Update it with every commit** on this branch.

Last updated: 2026-12-22. **New session: read "Start here" first.**

## Start here

**Everyday papers, 2026-12-22, branch `claude/project-thread-odh8kt`: engine work finished, not merged, not released.** The owner reported that dates and other facts are wrong in real use. The cause: older readers find a fact only when its label is worded and placed as in our samples.

- **Built:** `math/DateFinder.kt` (every way a full date is written), `structure/PaperFacts.kt` (each printed value with the words that name it, whatever the layout), `structure/Papers.kt` (dates, times, totals, people, places, any labelled value), `structure/Deeds.kt` (parties, term and law of agreements). `Papers.answer` runs right after the invoice reader. `Papers.labelledAnswer` runs last, when the older readers found nothing or matched loosely. `Papers.offPoint` turns a sentence that only shares words with the question into "not found".
- **First run on papers the engine had never seen (old engine → new engine, right answers, confident wrong in brackets).** The engine was frozen before each set:
  - 449 questions on real shop receipts (public set, corrected text): 123 (80) → 417 (15)
  - 273 questions on real contracts (public set): 67 (152) → 208 (42)
  - four sets of made-up Indian papers, each written after a freeze: 52/116 (16) → 83 (14); 59/98 (10) → 65 (12); 51/95 (7) → 72 (7); 40/76 (6) → 58 (5)
- **So on new Indian papers about 7 of 10 questions are answered rightly (278 of 385; 3 of 4 on the last two sets), against about half before (202), and confident wrong answers barely fell (39 → 38 of 385).** Each Indian set was used for fixing after its first run, so its present score (511 of 527 with the tuning set, none wrong) says nothing about new papers. Any further claim needs a fifth set.
- **Older questions:** 2,053 → 2,087 of 2,584, none worse, confident wrong 108 → 102. `./gradlew :engine:test` passes.
- **Not checked:** a real phone (its text reader is ML Kit, tests use Tesseract), and the owner's own papers.
- **Permanent test:** `EverydayPapersTest` on `testdata/everyday-papers` (made up). Test bench: `scripts/harness/papers/` (paths assume `/tmp/work` and `/tmp/data`); `mk.py` and `india_*.py` draw the papers; `prep.py` builds the other sets from two public downloads that are not in this repository: ICDAR-2019-SROIE and kleister-nda. Nobody who fixes the engine opens the failures of `sroie-held` or `nda-held`.
- **Next:** the owner's yes before any merge, APK or release. The cheapest useful check is the owner's own papers on the owner's own phone.

**Update, later on 2026-12-21.** The owner asked for the branch to be merged into `main` and the engine improved. The engine tests were repaired first (all of `./gradlew :engine:test` passes; see the last entry of `docs/LEARNING-LOG.md`). Item 1 below is now built too: documents are prepared at upload, and a 26,000-row sheet answers in 0.03 to 0.7 s on the cloud test machine (it was 0.7 to 4.8 s). It has not been measured on a phone. Gradle works in Claude cloud sessions now, so run it as well as `run-all.sh`.

**Where things stand.** The owner stopped the fix-and-test rounds on 2026-12-21 ("Checking every question one by one. No, this is not how we want"). Do not start another round, a full test run, an APK, a release or a pull request unless the owner asks. The engine on this branch is at 9d39084; later commits change only notes and helper scripts.

**Scores.** Same 599 questions: live app 305, `main` 495, this branch 528. Hidden questions the engine work never saw: 316/566 with 56 confident wrong, and 143/339 with 27 on the newest sets. Per area: `docs/ENGINE-TREE.md`. Report for the owner: `docs/reports/engine-old-vs-now-2026-12-21.html` (open in a browser; also https://claude.ai/artifact/XbgA1oU4yZD4KGTWEMCZzN, which only opens in the account that made it unless it is shared).

**Next steps. Item 1 is the owner's priority (2026-12-21: "We cannot take like 4 5 seconds for each answer"); confirm the start with the owner. Item 3 is not approved.**

1. **Done on 2026-12-21, phone timing still to do** (`library/Prepare.kt`, `AnswerEngine.prepare`, `DocTable.once`). A new per-table fact goes in `DocTable.once` so it is worked out once. The original request: **prepare everything in the background at upload.** Each document is prepared as soon as it arrives, while the user is still uploading others or opening the chat, so the first question finds the work done. Proposed target: about 1 s a question on a phone [not set by the owner; no phone measurement exists]. Also warm up the engine then: the first question of a session is slower (about 2 s for the first invoice on the test machine). If a question arrives before a document is ready, say so or wait; never answer from half a document. **Cloud:** the owner asked whether it could help. Not approved, and documents never leave the phone today, so build nothing there. The owner's principle: a document is read and tagged at upload, never re-read for each question. Ordinary documents already work this way (2 to 15 ms a question on the test machine after a slower first one). A 26,055-row CSV took 3.8 s to upload and then 1.8 to 8 s for every question, even a repeated one, because readers go over every row again. Places to look first (seen in earlier profiling, confirm before changing): `TableEngine.answer` (collects every distinct cell), `RowLookup.pins` and `numericCol`, `Columns.roleOf`, `TableQuestions.rowLookup`, `Medical.isMedical`, `Text.normalize`. Build per-table data once when `Library` builds its `LibraryIndex`. Answers must stay identical: compare before and after. Phone speed is unmeasured.
2. **Invoice reader: done on 2026-12-21** (`structure/Invoices.kt`, `InvoicesTest`). The seller and buyer mix-up and "highest volume" are fixed. Still to do: run the private invoice sets on it when the owner uploads the zip again (an earlier version gave 41/80 with 18 confident wrong on one of them).
3. **Question plan** (`docs/QUESTION-PLAN.md`). The plan is worked out for every question and used by the shape gate, but does not choose the reader. Letting it choose needs the owner's yes.

Other open gaps: sender and receiver address mixed up in letters; "nothing about leave" inside a leave policy; no plain yes/no answers; PDF tables with wrapped cells; nothing checked on a real phone.

**This repository is public.** Never commit private or unlicensed documents, or questions quoting them. The private test files are in a zip the owner downloads and uploads again: see section 7.

**Product focus (owner, 2026-12-21):** DoRe is a document reader: every uploaded document format read accurately, including images inside documents. Camera and photo upload are out of scope; handwriting parked. **Headline metric: zero confident wrong answers** (189 over all our own sets now). Dataset verdicts: PURSUE or KILL only. "No AI" means no third-party or paid AI. The owner allowed an in-house on-phone model later, only if blind tests show that rules have hit their limit.

**Learning tree:** `docs/ENGINE-TREE.md` maps every area (medical is one of nine), its scores, data, misses and needs. `run-all.sh` prints scores per area from `scripts/harness/domains.tsv`. Work moved to the neutral branch `claude/engine-learning` on 2026-12-20; the old branch `claude/medical-document-rules` is frozen.

## 1. Goal

dore (repo `SmartConvo`, app v0.9.4 beta) answers questions about the user's own documents on the phone.
The current work teaches the **core engine** (`engine/`, pure Kotlin) to read more kinds of papers:

- Indian medical papers (lab reports, prescriptions, discharge summaries, bills, insurance letters, scans, vaccine cards, clinic notes)
- big tables, laws and acts, addresses, résumés

The engine should learn **terms, not layouts**, so the same rules work on typed papers and OCR.

Owner's vision: the user tags their report next to a reference (a textbook or leaflet), and dore quotes both:
"your report says X; your reference says Y". dore never gives advice or suggestions.

## 2. Standing rules (owner's, non-negotiable)

1. **No generative AI** and no paid AI APIs. Every answer is extractive (quoted) or computed, always cited, and documents stay on the phone.
2. **Engine only.** No UI changes. **No APK and no release until the owner says so.** No pull request unless asked.
3. **Everything goes to GitHub on branch `claude/engine-learning`**, with `docs/LEARNING-LOG.md` updated in the same commit (dataset table, plus a rule for every failure).
4. **Every dataset the owner sends is learning material.** Extract vocabulary, rules and tests; store them per domain in `engine/src/main/resources/knowledge/*` plus a reader.
5. **Licences:**
   - Commit data only if its licence allows it (CC BY, Apache-2.0, MIT, CC0), with a credit or notice file.
   - Data with no licence, or with personal data, stays a **private test outside git**. Commit only made-up look-alikes.
   - **Real user documents are never committed.**
6. **Test method:**
   1. Write blind questions BEFORE the first run, and report the blind score.
   2. Fix general rules, vocabulary first and code second.
   3. Run a held-out set with other wording.
   4. Run the **flip check**: re-run every set and compare each question's PASS/FAIL with the last run (`scripts/harness/run-all.sh` prints `WAS:` / `NOW:` lines). A new rule must not break an old answer.
7. **Owner's working contract:**
   - The assistant acts as a skeptical co-founder.
   - Replies use this format: Current objective / Verdict (PURSUE, PARK, KILL, TEST FIRST) / Why / Strongest objection / Riskiest assumption / Cheapest test / Trimmed next step / Questions (at most 3) / Diversion check.
   - Plain English. Label anything unverified [ASSUMPTION] or [UNVERIFIED].
   - The owner wants a **detailed report after each batch**.
8. Commit identity: `git -c user.name="Claude" -c user.email="noreply@anthropic.com" commit ...`

## 3. Where things are

| What | Where |
|---|---|
| Question routing | `engine/.../qa/AnswerEngine.kt` `answer()`. Order: library, folder, calculator, exact table row, spec, holder, **places**, medical pre-hook, statement fields, tax bills, row lookup, tables, structure, field-or-prose |
| Answer-shape check (blocks the wrong kind of answer) | `qa/ShapeGate.kt` |
| Question plan (operation and answer kind) | `plan/QuestionPlan.kt`, design in `docs/QUESTION-PLAN.md` |
| Table questions (filters, most/least, counts) | `table/TableEngine.kt`, `qa/TableQuestions.kt`; statements in `table/Transactions.kt` |
| Upload-time preparation | `library/Prepare.kt`, `table/Tables.kt` (`DocTable.once`) |
| Upload-time index | `library/Library.kt`, `index/LibraryIndex.kt` |
| Medical reader | `structure/Medical.kt`, `structure/MedicalTerms.kt`, vocabulary `knowledge/medical.json` |
| Medicine brands | `structure/MedicineNames.kt` + `knowledge/medicines.tsv.gz` (MIT, see notice) |
| Addresses (city, state, PIN) | `structure/Places.kt` + `knowledge/places.json` (Apache-2.0, see notice) |
| Big tables (CSV / xlsx rows) | `table/RowLookup.kt` + `knowledge/tables.json` (column words) |
| Laws and acts (bare-act style) | `structure/Outline.kt` (`BARE_ACT`), `structure/StructureQuestions.kt` (`sectionRef`, `whichSection`, `focus`, `window`) |
| PDF words and spaces | `layout/Glyphs.kt` |
| Learning log | `docs/LEARNING-LOG.md` |
| Data builders | `scripts/make-*.py` (each takes the source file as an argument) |
| Test runners | `scripts/harness/` (`Dev.kt`, `Probe.kt`, `Reg.kt`, `run-all.sh`) |

## 4. How to build and test

Gradle and Maven Central often refuse this machine (HTTP 429), so build with the plain compiler:

```bash
mkdir -p /tmp/work && cd /tmp/work
# Kotlin compiler: unzip kotlin-compiler-<version>.zip from github.com/JetBrains/kotlin/releases → /tmp/work/kotlinc
# PDFBox: archive.apache.org/dist/pdfbox/2.0.27/pdfbox-app-2.0.27.jar → /tmp/work/pdfbox-app.jar
WORK=/tmp/work <repo>/scripts/harness/run-all.sh [private set dirs ...]
```

Used here: Kotlin compiler 2.1.0. A full run with all private sets takes about 15 minutes, so start it in the background. `scripts/harness/quick.sh <set dir>` runs single sets. `TimingKt` (in `Timing.kt`, compiled by quick.sh) measures upload and question time. For scanned pages install `tesseract-ocr` and pass `-Dsmartconvo.ocr=tesseract`.

`run-all.sh` compiles the engine and the runners, then runs:

- every committed 5-column set in `testdata/*/`
- any private set directories you pass
- the repo regression (`reg`)

It prints each set's score and the flips since the last run. The first run has nothing to compare with, so it shows every `reg` line as `NOW:`.

**Set format.** `questions.tsv` has 5 tab-separated columns: id, category, file, question, expected.

- `a||b` means any of these must appear.
- `a&&b` means all of these must appear. (The old single ` & ` is gone: it meant "all" in some sets and "any" in others.)
- `-` means dore must say it can't find it (MISSING / UNSUPPORTED). A clarification or "your papers disagree" is a FAIL.
- `!x` means dore answers but never says x.
- Commas in numbers are ignored when matching. A set can fix its date with a line `# today: YYYY-MM-DD` (default 2026-12-20).
- One rule for both runners: `scripts/harness/Checks.kt`, used by `Dev.kt` and `Reg.kt`. They now agree question for question.

**Real papers.** For the owner's private real papers (never committed), run:
`java -cp engine-test.jar:pdfbox-app.jar:kotlinc/lib/kotlin-stdlib.jar:<repo>/engine/src/main/resources ProbeKt <dir> questions.tsv`

## 5. Scores of 2026-12-20 (older; current ones are in docs/ENGINE-TREE.md)

The checker was unified on 2026-12-20. Before that, `Dev` and `reg` used different rules and disagreed on 21 questions; the old figures (reg 425/475) are not comparable.

| Set | Score | | Set | Score |
|---|---|---|---|---|
| medical-dev | 59/60 (blood-group trap now fails honestly) | | calc-dev | 5/8 |
| medical-heldout | 30/30 | | clarify-dev | 5/6 |
| medical-reference | 8/8 | | dates-dev | 7/7 |
| medical-types | 20/21 | | endings-dev | 8/11 |
| medical-clinic-notes | 50/50 | | lists-dev | 6/8 |
| medical-clinic-notes-heldout | 48/48 | | neighbour-dev | 13/14 |
| medical-medicines | 12/12 | | typo-dev | 12/12 |
| medical-medicines-heldout | 5/6 | | wording-dev | 16/20 |
| tables-lookalike | 11/12 | | xlsx-dev | 29/30 |
| tables-multikey | 12/12 | | | |
| cost-index | 14/14 | | | |
| law-bare-act | 9/9 | | | |
| places / places-heldout | 8/8, 6/6 | | | |

**Repo regression (`reg`):** 551/612 after the wording round (2026-12-20): 528/552 on the earlier sets, plus two new sets committed at their blind scores, wording-heldout 8/20 and stories-fairytaleqa 15/40. Before that: 492/515 (tables-heldout added, 16/16). After part 3 it was 476/499. Earlier today, 453/475 on the old sets.

Hard blind 33/37 (blind 29/37). New committed sets: tables-population 13/14, tables-survey 10/10. Calc-dev c007 and tables-multikey are unchanged passes.

**Private probes (owner's data, outside git):** agri 7/7, companies 8/8, FiveThirtyEight 8/8, UGC 7/7, CBSE 7/7, fresher markdown 4/7, MBBS PDF 0/6.

**Honest measure:** the 100% sets were tuned on. First blind runs are the real measure of new wording (medical-heldout 15/30, medicines-heldout 1/6). A blind probe on the owner's new datasets on 2026-12-20 scored 19/36 blind, 27/36 after part 1 of the tables round (private; rebuild from section 7).

**Private sets** (not in git; the owner must re-send the data, see section 7):

| Set | Score |
|---|---|
| Owner's real papers, sets 1 / 1-held-out / 2 | 44/44, 20/20, 39/39 |
| bank, bank2, ins, ins2 (owner's banking and insurance CSVs) | 8/8, 12/12, 7/8, 12/12 |
| edu, eduh (India education data) | 12/12, 6/6 |
| coi, coih, coiqa (Constitution; IndianLegal-QA questions) | 14/14, 7/8, 19/30 |
| cv (résumé PDFs) | 7/12 |
| jobs, jobsh (India tech jobs) | 8/8, 6/6 |

## 6. Last commits (newest first)

| Commit | What it did |
|---|---|
| (this commit) | Invoice reader finished; due date, GSTIN owner and "highest volume" fixed. Committed sets 996/1200, confident wrong 85, reg 1059/1263, no right answer lost |
| 4cfc925 | Documents prepared at upload; wrong totals, averages and counts over many rows or a year fixed. Committed sets 879/1200, confident wrong 87, reg 942/1263, no right answer lost |
| 7c1c954 | Big-table practice (`gen_tables.py`, 8 tables, 295 questions, blind 128 → ~200), invoice layout 2 (263 private questions, 125 → 131), table rules (month names, entity keys, count-vs-lookup, totals rows, when-highest, joined words, thresholds, A-or-B), confident-wrong count in run-all. Flip check clean |
| ef1b048 | Shape gate (`qa/ShapeGate.kt`): wrong-kind answers become "not found". Confident wrong 196 → 136, reg 576/652 unchanged, flip check clean. Generator writes plain thresholds (1100000, not 1.1e+06) |
| 9ea0569 | Six licensed blind sets from the triage thread committed (evidence-invoices CC BY, bank-statements CC BY, ipl-auction MIT, invoice-tax-rules CC BY, apple-india-xlsx CC0, china-entry-rules CC BY; IBRD and EU-NEET private). Plan fix: "which company issued this bill" is a name and "bill number" an identifier, not money (the new sets caught the gate blocking right answers). Every set now at or above its blind run; confident wrong 387 → 318 over all sets. Reg 852/1183 with the new sets |
| 34a1146 | Gate round 2 (answer to held-out invoices 90 → 93 confident wrong): any "… number / no. / #" question needs digits; a lower-case "date" question needs a date; a capitalised name that appears nowhere in the documents ("spent at Uber Eats") gives "couldn't find Uber Eats". Invoices confident wrong 107 → 96, tables 180 → 172, reg 852 → 860, flip check clean |
| 4dee01a | Held-out drop fixed: the missing-name rule now knows short forms (state/UT codes MH, KA…, country codes, "mainland", old city names) from places.json. "What does X mean?" is a definition, not an average; an answer that only echoes the question is blocked; "how many in <place>" counts rows naming the place instead of every row. China set dropped (owner: not needed). deity-names (MIT) committed. Deity 16 → 26/34, Delhi housing 5 → 9/20, tables confident wrong 172 → 132, flip check clean |
| 8c941b9 | Invoice total: a "Total Discount / Tax / Items" row is never the bill total; grand total or amount due wins (layout-2 invoices 65 → 73 and held-out 66 → 73, confident wrong 8 → 0). Gate: an ID number with a trailing full stop is still an ID; a count answered only with a labelled ID ("invoice no is 51109349") is blocked. "issued/dated" → date of issue. Invoices confident wrong 96 → 69, flip check clean. Tester note: held-out moved only +2 over the last three pushes, so next work favours general rules |
| 51d2604 | General rules from the tester's unseen-document breakdown: a field answer must share a real word (or synonym) with the question, not just "invoice/bill/statement"; a plain "Date"/"Amount" field can't answer a more specific question ("when were the goods accepted"); registration/Udyam/GSTIN/licence questions need digits; a name question can't get a sentence; the "is it free?" reader only takes the yes/no form "Do I have to pay?". Invoices confident wrong 69 → 52. One trade: e014 (a plain "Date" that happened to be the acceptance date) is now "not found". Tester held-out: invoices confident wrong 93 → 74, right 61 → 63; all held-out confident wrong 168 → 149, nothing lost |
| b656faa | Party addresses: "Which city is the client/buyer/consignee in?" reads the address under that party's label, and never answers with the issuer's address. Invoices right 300 → 305, confident wrong 52 → 50, flip check clean |
| 2164496 | Images inside documents, first bench: scanned pages now read on the JVM bench through Tesseract (stand-in for the phone's ML Kit, `-Dsmartconvo.ocr=tesseract`, test code only) and the engine's own OcrPages.merge. Typed vs image-only copies: medical 21 vs 21, invoices layout 2 73 vs 68 (0 confident wrong both), bank statements 77 vs 45 (confident wrong 33 vs 56); tester's scans set 23/40 (was unscorable). Statements: a named merchant no row names now gets "couldn't find" instead of totals; a lost minus sign is repaired from the running balance. Tables confident wrong 150 → 146, flip check clean |
| 5390f9b | Scanned pages, general fixes (apply to ML Kit too): words on one printed line share a baseline (a header row no longer splits or reorders); a lone "|" from the scan is dropped; a statement whose table repeats on each page is one statement. Scanned bank statements 45 → 85/137 (typed 77), confident wrong 56 → 36; scanned medical 21/21, scanned invoices 68 → 69. Typed flip check clean |
| 283cdb4 | Invoices, round 4 (tester on 7714960: tables 111 -> 117/193, petrol 7 -> 13/14; invoices unchanged at 27 confident wrong). Gate: "The INVOICE NO is …" as the whole answer to a question that asks no number (discount, credit days, total) is blocked, unless a date question is answered by the date in that line; a label code counts for an ID question only when its label is the kind asked ("Udyam UDYAM-…" does not answer "bill number"); a money value with a letter inside its digit groups ("4,107,S11") is a misread amount. Evidence invoices confident wrong 17 -> 7, right 139 -> 141. Tried and removed: refusing a row lookup when a question word appears nowhere in the table (blocked ~50 right answers such as "15 to 29 year olds"). ALL confident wrong 214 -> 204; flip check clean against 7714960; reg 936/1263 |
| 6b5a941 | Invoice dates (tester on 283cdb4: invoices 86/227, 27 confident wrong, 17 of them invoice_date taken from a goods-receipt, acceptance or mail part of the same document). A bill-date answer is refused when its line is a received/accepted/delivered/due/order/validity/e-way date, or when the nearest document heading or mail header names a receipt, GRN, note or mail; it is kept when the label is "Invoice date", "Bill date", "Dated" or "Date of issue". A date question answered by "date: -" is refused as blank. Evidence invoices confident wrong 7 -> 2 (right 141 -> 142); private bill-date probe wrong dates 21 -> 0. ALL confident wrong 204 -> 199; flip check clean against 283cdb4; reg 937/1263 |
| 37a1757 | Tables, wrong column (tester on 6b5a941: held-out confident wrong 160 -> 87 today, invoices 27 -> 10, invoice_date 17 -> 0; tables 38, of which 18 right row/wrong column and 9 key-only lists). Row lookup: an id or code column loses a tie to a name column unless the question asks for an id ("Which project is loan X for?" -> Project Name); the "cost" that "how much" adds can no longer pick a rate or interest column by itself ("paid out" -> not Interest Rate); a yes/no question never gets a bare figure. Table engine: a list that only repeats the filtered key ("Tamil, Tamil, Tamil") and a dump of 3+ columns reached only through the key column's own words are refused. Vocabulary: bought/purchased -> store, partner, shop, seller. Private probes (loans, Apple sales, new wordings) confident wrong 4 -> 0. First flip check lost 27 right answers (bank "how much was the X transaction", compares, two-column answers); rules narrowed, second run clean. ALL confident wrong 199 -> 197, tables 735 -> 738/977, reg 937/1263 |
| f9f9c33 | Tables, lists nobody asked for (tester on 37a1757: tables 117 -> 132/193, confident wrong 38 -> 23; all held-out 72). The table engine's plain list now answers only "which / list / name / show / what are", "who" over a names column, "when" over a date column, or "how many X are/were"; otherwise a list of row names the question never asked for ("2 premieres (Language: Kannada): …" for "who won") is refused. A list that repeats the key, even with a bracket value or two spellings, is refused unless the bracket column was asked. Synthetic seasons probe confident wrong 4 -> 1 (the last on the spec route). First flip check lost 4 IPO "when did X list?" answers; fixed by the date-column rule. ALL confident wrong 197 -> 190, reg 938/1263 |
| c3f1e3f | Tables, contestant-level dumps (tester on f9f9c33: tables 132/193, confident wrong 23 -> 22; bigg-boss dumps survived because the bracket column, Season Start Date, was reached through "season", a word seven columns share). A list's bracket column now counts as asked only through a word no other column has; otherwise the list is refused (counts still stand). A one-item list that only repeats the key ("1 restaurant: X" for a yes/no question) is refused. When every row gives the same value ("Kannada (Pune)" once per contestant), it is said once: "Kannada: House Location Pune (the same on all 5 rows)". Lookalike contestant table probe confident wrong 4 -> 0. Flip check lost 3 IBRD status counts; fixed by exempting "how many". ALL confident wrong 190 -> 191 before that fix (the 3 restored are right answers), tables 737/977, reg 938/1263 |
| 95bfbc2 | Tables, counting the wrong thing (tester on c3f1e3f: tables 132 -> 134/193, confident wrong 22 -> 16; all held-out 65; bigg-boss dumps 5 -> 0, two season-length questions still answered with a row count). "How many days/weeks/months/years/hours/minutes/episodes/nights …" is refused instead of counting rows, unless a column is named for that unit or the question sets a threshold. Lookalike probe confident wrong 2 -> 0. Flip check clean; ALL confident wrong 191, tables 737 -> 740/977, reg 938/1263 |
| 1b1c92e | Tables, counts that drop the counted thing (tester on 95bfbc2: tables 134/193, confident wrong 16 -> 14; all held-out 63; 3 count shapes left). A count whose counted thing has a qualifier ("electric cars", "daycare centres") is refused when any of its words is nowhere in the table, title or file name; a bare noun ("transactions") still counts rows. A how-many answer with no number, or only a fraction such as 7.45E-9, is refused (a "3.3k" figure is not a fraction). Probe confident wrong 2 -> 0. First flip check lost 4 right answers (bare nouns, "3.3k"); narrowed, second run clean. ALL confident wrong 191, tables 740/977, reg 938/1263 |
| 45ac2ca | Tables, how-many answered by one row's field (tester on 1b1c92e: tables 134/193, 14 confident wrong, unchanged; the count fixes missed because the answers came through the row-lookup formatter). Gate: a how-many question answered by "<Field> for <row>: <value>" or "<Field> for <row> is …" is refused unless the value is a whole number ("Loans held for X: 7.45E-9" and a one-row variant description are refused; "Reviews for Swiggy: 3.3k" stands). Flip check clean; ALL confident wrong 191, tables 740/977, reg 938/1263 |
| e25541f | Gate fix (tester on 45ac2ca: tables 134/193, confident wrong 14 -> 13; indian-cars count fixed; ibrd "Loans held for X, X: 7.45E-9" still through, because the whole-number test read the leading 7). The whole-number test now rejects scientific notation and decimals while still accepting "24." and "3.3k". A first version also rejected "24." (full stop) and lost 29 right counts; fixed before commit. Flip check matches 45ac2ca: ALL confident wrong 191, tables 740/977, reg 938/1263. **Paused here by the owner (2026-12-21 19:42 UTC).** Next: tester held-out round on this commit; remaining table shapes are wrong column 5 (eu-childcare age bands, 2 traps), superlative ignoring year 4, the eu single-noun count trap, wrong grain 1, petrol qualifier 1 |
| (this) | Engine walkthrough as a tree, from the code, no tests: docs/reports/engine-tree-walkthrough-2026-12-21.html (10 branches, 111 leaves, 26 gaps, where the owner can add words, types and examples). Finding: the document type tag does not choose the reader. No engine change |
| abfe178 | Hand-over for another account: "Start here", docs/HANDOFF.md, report copy in docs/reports, unfinished invoice reader in docs/wip, quick.sh and Timing.kt. No engine change |
| b4d3ba7 | No engine change. The owner stopped the fix rounds (2026-12-21) and asked for an old vs main vs current comparison: table in docs/ENGINE-TREE.md. Unfinished: an invoice reader and the fix for "highest volume" (5 right answers lost at 9d39084). Known gap: sheets of about 26,000 rows take 2 to 8 s per question because readers re-read every row; prepare tables once at upload. Next step waits for the owner |
| 9d39084 | Tables, most/least (tester on 3685cff: tables 134/193, confident wrong 13 -> 12; all held-out 60). A year in the question now narrows the rows, read from a Year column or from the date in a Date column; a year the table does not hold is "no row in 2024". "Which city has the most transactions?" counts the most frequent city, only for things a row can be and only when the table uses the word; "city" no longer ranks by City Tier. Columns that differ by a band (under3_30h_plus / under3_1_to_29h / under3_no_care) are picked by the question's numbers and its "no", else refused. A most/least question is never answered by "The X of the Y is Z". Private probe (three tables, truths computed separately) confident wrong 10 -> 0, right 3 -> 14/14; small-table probe confident wrong 4 -> 0. Speed: naming the subjects of a sheet compared every row with every other; grouped once, a 1.9 MB CSV went from about 23 s a question to about 4 s (22 questions: 501 s to 82 s), same answers. run-all.sh stopped without a message when one set passed its 500 s limit; it now says so and goes on. Flip check: no losses, 2 gained; ALL confident wrong 191 -> 189, tables 740 -> 742/977, reg 938/1263. Known gap: on tables under 20 rows a most/least question with a year is often "not found", because the field reader answers first and is refused. |
| 7714960 | Date columns pick rows (tester on 0d49344: tables 107 -> 111/193, confident wrong 46 -> 37, petrol 9 -> 0 wrong; 7 petrol city+date lookups still safe misses). A date column with more than 120 values was never used as a row filter; now it is, with the exact date. "May 2019" also pins a monthly row dated 31-05-2019 when it is the only date of that month in the column. Price probe 20/20, unemployment 0 -> 22/25 (the old month-vs-date weak spot), tables 713 -> 735 right; flip check clean; ALL confident wrong 213 -> 214 (unem017 answers 30-11-2019 where the checker wants "November 2019"). |
| 0d49344 | Price tables are not statements (tester on 9a8e666: tables confident wrong 49 -> 46; petrol-prices 9 of 14 wrong, all "<sum> out, over N transactions" from the statement day-total path on a city/date/price table). A headed table is a statement only with a debit, credit or balance column, or an amount column plus a description column. A date cell ("2024-01-01") pins a row only when written in the question as it stands (its parts matched "2024-01-02"). A list of several rows with the same label and different values, or whose rows never name the place asked, is refused. Own price probe 9 -> 23/23; bank statements 78 -> 82 right, confident wrong 30 -> 27; ALL 216 -> 213. Honest loss: unemployment 7 -> 0 right; all 7 were lucky passes (lists of every month's value, or every row of both regions); reg 934/1263 |
| 9a8e666 | Money lookups in tables (tester held-out on 3607c0c: no change; 16 of its 49 table confident wrongs are money lookups in long many-column tables). Gate: a money answer whose value is only a date or code is blocked (checked on the value, so "1 date (…): 07 Mar 2026" no longer passes on its row count); a Balance answer for a question that does not say balance; the statement's in/out totals for "the X transaction"; a highest/lowest ranking for a plain lookup; a column whose qualifier differs from the asked one ("Offer price" for "current share price", "Other rates" for "standard tax rate"). ALL confident wrong 231 -> 216; one lucky pass lost (t006: "15%" matched want "5%", the right figure is not in the file); reg 930/1263 |
| 3607c0c | Table counts and columns (tester held-out on 468050a: confident wrong 160 -> 115 today, invoices 73 -> 27, structure route 45 -> 0). Counts that drop part of the question are blocked: a year asked must appear in the answer (or its two digits, as in fatalities_00_14), and a threshold count's qualifier ("male population", "total IPC crimes") must be in the counted column, its abbreviation (apr, sqkm, li) or the table title. "How many blocks in Karnataka" with a Blocks column is a lookup, not a row count. Row lookup: a qualifier that names its own column wins ("female population" -> Female). Census 23 -> 26, schools +5, NCRB 5 -> 7; ALL confident wrong 256 -> 231; flip check clean after one fix; reg 930/1263 |
| 468050a | Invoice lookups round 3 (tester on 940ba3c: unseen invoices 64 -> 83/227, confident wrong 70 -> 51, all 19 signatory traps fixed; 24 MSME-number questions still wrong). Causes found with a 10-wording probe: "registration number of the supplier" matched "number of" (count) so the ID rule skipped; "the supplier named on the bill" matched the naming exception; an "Invoice No"/"Bill No" answer was accepted for an MSME number. Fixes: "number of" counts only before a plural not after an ID word; "named on/in" is not naming; ANY_ID knows MSME and "Reg."; an ID answer's stated label must be the same kind of number (MSME, GST, PAN, invoice, account…). MSME probe 34 -> 0, evidence invoices 23 -> 20, ALL 259 -> 256, flip check clean, reg 927/1263 |
| 940ba3c | Invoice lookups round 2 (tester aggregate: 43 of 45 structure-route wrongs on unseen invoices are Udyam-number questions answered with a company name or email, and absent-signatory traps answered with a company or a goods-received sentence). Gate: an ID question needs a digit in the answer line, or the asked label with a code in the text; a signatory/who-signed answer cannot carry a company suffix, a date, an email or more than 8 words. Own probe with new wordings on evidence invoices: confident wrong 59 -> 0. ALL 262 -> 259, flip check clean (1 trap gained), reg 927/1263 |
| 7ab8af8 | Invoice lookups (tester's held-out: 160 confident wrong, mostly value/date lookups on invoices): a name/who answer that is only an email, URL or phone is blocked; an ID question needs a code in the answer line (or the asked label with a code below it); a money answer whose only numbers are a date and a document code is blocked; a line starting with an HTML comment is never the answer. Evidence invoices confident wrong 33 -> 23, right 139 kept; ALL confident wrong 274 -> 262; flip check clean (2 traps gained); reg 927/1263 |
| e3af3ad | Tester's letters and policies sets (blind on f7401d2: CUAD clauses 17/25 cw5, policy PDFs 25/27 cw2, ECC controls xlsx 18/20 cw1, assessment support 17/24 cw3). Gate: a money/percent/count answer whose only numbers are periods ("30 days") or clause refs ("Section 3") is blocked unless the question asks about time or notice; a how-often answer needs a frequency; a job title with one word swapped ("Chief Operating" for "Chief Medical Officer") is blocked; row lookup no longer gives a "name" column to "who is the owner" when no column says owner. Now 20/25 cw2, 26/27 cw0, 19/20 cw0, 17/24 cw3. cuad-clauses committed (CC BY 4.0, NOTICE). Flip check clean after 2 fixes; reg 926/1263 |
| f7401d2 | Tables: "which X has the highest total Y" ranks categories by their sum, not by one row; "how many 5-star hotels" counts rows where the star column is 5; a raw column name (award_date, *_id, *_amount) the question didn't ask for blocks the answer. Ombudsman awards 15 → 16/29 (confident wrong 12 → 2), hotels 18 → 22/27 (6 → 2), card spending 7 → 9/22. ombudsman-awards and packaged-foods (CC BY 4.0) committed. Flip check clean |
| `c625b04` | Question plan step 1: `QuestionPlan` (operation + answer kind) logged for every question, no answer change; `PlanCheck` type accuracy 236/240 tuning, held-out labels blind 42/60 then 59/60; q04 relabelled calculate. Flip check clean |
| `aabe3ac` | Invoices blind probe (owner's Kaggle GST invoices, private, no licence): 15/80; added to ENGINE-TREE as a weakest area. No engine change |
| `46f86be` | Question-plan design `docs/QUESTION-PLAN.md` (not built); `testdata/question-types` 24/40 blind; 240 type-labelled questions and `scripts/harness/types.py`. Yes/no never answered Yes/No; compare 2/7. Parked: photos/camera, real users, type-ahead |
| `f28cd4b` | Learning tree `docs/ENGINE-TREE.md`; per-area scores in run-all (`domains.tsv`); moved to branch `claude/engine-learning`. No engine change |
| `a4df9f0` | Everyday-wording round: paraphrase groups (wife→spouse, trial→probation, repaid→reimbursed, guest→visitor, go up→revised, tell→notice, specialty words); prose reader accepts 50% word coverage (was 60%). hard-blind 29→33/37, wording-dev 14→16/20, endings-dev 7→8/11, no flips. Fresh held-out wording set blind 7→8/20: **kill criterion hit** (gain under 3), vocabulary is not the main fix. New set stories-fairytaleqa (Apache-2.0) 15/40 blind. Live comparison in LEARNING-LOG round 8 |
| `9234f90` | Hard blind test `testdata/hard-blind` committed at its blind score, 29/37 (27/37 counting two lucky passes); no engine change |
| `74c2bd5` | Held-out tables set (CC BY): blind 13/16, now 16/16; unknown single names say not found; "listed" counts rows; field acronyms aren't initials. PDF wrapped-cell tables tried and reverted (needs ruling lines) |
| `e236566` | Tables round, part 3: new committed sets tables-population (13/14) and tables-survey (10/10), MIT; checker numbers stand alone; first-letter rule for typos; units ignored and rarer word wins in column choice; blank cell says blank; label column fallback; iphone → ios |
| `7191dc9` | Tables round, part 2: unknown named row → not found; best-matching name wins; other words pick among same-named rows; university/school column words; PIN from address; oldest/newest. UGC 4→7/7, CBSE 3→7/7 (private) |
| `f34e529` | Tables round, part 1: year-not-in-table says not found; cells quoted exactly; big tables never spec sheets; 3+ distinct header names = one table; filters in highest/lowest; count distinct; column words. Private blind probe 19 → 27 / 36 |
| `da5e512` | One checker for both runners (`Checks.kt`); old ` & ` expectations rewritten as `&&` / `||`; dates-dev fixed to its written date (14 Dec 2026); `-` now means "not found", not "asked back" |
| `16cb285` | Medicines: Indian brand names → what they contain (Indian Medicine Dataset, MIT, 235,846 brands). Brand-led prescription lines are read; "What is Dolo 650?", "Which medicine has metformin?", "How many medicines?" |
| `65261f3` | Tables: job-listing words (max/min, pay → salary, experience); the which-word picks the column; "highest maximum salary" |
| `0ee944e` | PDF: spaces kept when letter boxes run wide (fixes "TravelAgent"); US résumé degrees (M.S, B.S, Associate of Arts) |
| `e353728` | Law: answer the line of an article the question is about; cut long lines around the asked words |
| `39d1e97` | Places: issuer address, city, state and PIN; state from the city list when not printed |
| `fede6fe` | Law: bare-act parts ("14. Equality before law.—"); clauses line by line; laws are not medical papers |
| `2168dcc` | Medical: clinic-note sections (MTS-Dialog, CC BY): family and social history, allergies, past surgery, ROS, disposition |
| `b5c968a` | Tables: several-key rows (state × level × gender), short names (IIT Bombay), names containing "and" |
| `41ef8f7` and earlier | Row lookup, cost index, name prefixes, terms-not-layouts medical reader |

## 7. Datasets

**Used and committed** (licence allows):

| Dataset | Licence | Used as |
|---|---|---|
| India Cost Index | CC BY | test set |
| MTS-Dialog | CC BY | clinic-note sets |
| Indian cities geodata | Apache-2.0 | `places.json` |
| Indian Medicine Dataset | MIT | `medicines.tsv.gz` |
| IndianLegal-QA | Apache-2.0 | questions, used privately with the Constitution |

The medical toolkit (Apache-2.0) was used for vocabulary ideas only.

**Used as private tests only.** The owner must re-send these for a new session to re-run them:

- the owner's real medical papers (personal data; never commit)
- banking and insurance CSVs
- India education data (no licence file)
- Constitution of India JSON (no licence file). open-india-law's notes say s.52(1)(q) of the Copyright Act allows reproducing statutes [UNVERIFIED]. The owner has been asked whether to commit it.
- CV-JD-Matching résumé PDFs (Kaggle, licence not stated)
- India Tech Job Market 2026 (Kaggle, licence not stated)

**Owner's batch of 2026-12-20** (private tests unless noted; probe questions live outside git):

| Dataset | Licence | Use |
|---|---|---|
| FiveThirtyEight data (data-master) | CC BY 4.0 | table test (US topics); committable with credit |
| List of companies in India (7,980 rows) | none | private table test |
| 250 fresher companies (markdown) | none | private markdown-table test |
| ICRISAT district crops | none in repo | private multi-key table test |
| NMC MBBS seat matrix PDF (education zip) | government PDF, no licence | private PDF-table test (0/6, wrapped cells) |
| States & districts, states & cities | none | owner asked whether to commit; private until then |
| moreThanFAANGM | MIT | parked (company names only) |
| natural-questions | CC BY-SA 3.0 | parked: questions without documents |
| IndiaPopulationAnalysis | MIT | committed: `testdata/tables-population` |
| Social_Media_Usage_In_India | MIT | committed sample: `testdata/tables-survey` |
| DOSA (cultural artifacts by state) | MIT | parked: knowledge, not documents |
| MMT (Hinglish tweets) | not stated | parked; maybe Hinglish question words later |
| india-migration-gender (UN DESA) | none in repo | parked |
| Indian male/female names gists | none | parked (prefixes already learned) |
| Adult income notebook | — | not used: a US notebook, no data |
| india-board-schools-open-data (schools.csv) | CC BY 4.0 (credit staffroom) | committable; 36,980 schools with district + PIN, candidate source for districts in places.json |
| deedy/cbse_schools_data | CC BY-SA 4.0 | private table test (CBSE schools, 60+ columns) |
| UGC Universities CSV | none | private table test (VC, registrar, address) |
| India-Education, Indian-Government-School-Analysis | none | parked (old data.gov.in CSVs, .xls) |
| cbse-schools-data, indian-colleges-data | MIT (code) | parked: JSON only |
| indian-cs-student-survival | CC0 | parked: synthetic |
| exercises-dataset | MIT data; images Gym visual | parked; images never committed |

**Parked or not used:**

| Dataset | Why |
|---|---|
| Indian names lists | no licence; only name prefixes were learned |
| US surnames | not relevant |
| awesome-public-datasets, awesome-legal-data | links only |
| Medical Jargon Simplification | generative rewriting |
| india-main (GitHub India) | no data |
| Jobs / India job visualizer (MIT) | occupations; maybe later for résumé titles |
| open-us-law | US, non-commercial |
| open-india-law | inventory files only |
| indian-law-training-dataset | notebooks and links |

**Batch of 2026-12-20, late:** FairytaleQA (Apache-2.0) committed as `testdata/stories-fairytaleqa` with NOTICE.md. Killed for the engine: Svarah (speech), tell_me_a_story (story writing), Awesome-Scientific (link list), akshare (finance API code), Webz.io free-news-datasets (1.1 GB, own terms, no Q&A). Parked as source lists: AmericanStories, HDLTex, toddrjones datasets (CC0), awesome-economic-data (CC BY), industry-datasets. local-news-dataset (no licence): private only.

**Batches of 2026-12-21** (blind scores in the learning log and section 6):

| Kind | Sets |
|---|---|
| Committed, licence allows | evidence-invoices, bank-statements, invoice-tax-rules, cuad-clauses, ombudsman-awards, packaged-foods (CC BY 4.0); ipl-auction, deity-names (MIT); apple-india-xlsx (CC0) |
| Private, in the zip | ibrd-india-loans, ibrd-data-dictionary (CC BY 3.0 IGO, owner to confirm), eu-neet-youth, tcs-company-info, ncrb-district-report, india-ipos, delhi-housing, hyderabad-restaurants, india-city-hotels, india-card-spending, policy-pdfs, ecc-controls-xlsx, assessment-support-md, image-only-pages, invoices (GST forms), inv2 and inv2-heldout (pharmacy invoices with people's names: never commit), the big public tables (rain, census, crime, schools, unemployment, shark-tank, imdb), agri, cbse, companies, lpa, mbbs, ugc, us538 |
| Dropped by the owner | China entry rules |
| KILL, do not reopen | handwriting sets, language-model passages, synthetic sales, banking and HR tables, foreign school and airline surveys, football, Formula 1, medical image scans, phishing emails, and one file of real people's salaries (personal data) |

**Private test files.** `dore-private-tests.zip` (the sets above plus small probes) and `dore-hidden-tests.zip` (the independent tester's questions) are given to the owner as downloads on 2026-12-21, not stored here. Unzip the first and pass its set directories to `run-all.sh`. **Hidden tests:** whoever fixes the engine must not open them; a separate session runs them and reports only totals per area. The owner's real medical papers, banking and insurance CSVs, education data, Constitution, résumé and jobs sets are in neither zip; the owner must re-send those.

## 8. Known misses

00. Field-missing template: "How long is leave for new mothers?" says "I couldn't find anything about leave" in a leave policy; the canonical-field route declares a field missing even when the word is all over the document (wording-heldout h01, h03, h14, h19).
0b. Confident wrong prose picks on paraphrase: joining fee → late fee, paid days off → maternity leave, new fathers → casual leave (wording-heldout h02, h12, h15, h16).
0a. "How many states have Chandigarh as their capital?" (tables-population p08).
0. "What is the patient's blood group?" (medical-dev m060): dore asks back with patient names instead of saying not found.
1. "Who is the radiologist?" when the signature is a heading line (medical-types t005).
2. Grouped counts: "Which car make has the most claims?" (ins i008).
3. "Which article deals with the proclamation of emergency?" picks Article 250, whose long title mentions it (coih h02).
4. Résumés with "Company Name" placeholders list the employer instead of the role. A degree on the line after its year is missed (cv).
5. Brands not in the medicine list (e.g. Shelcal) give the dose but not the contents.
6. tables-lookalike tl02: "Who is insured under policy HP7012?"
7. The older repo dev sets in section 5 (lists-dev 0/8, etc.) were never part of this effort.

## 9. Older next steps (history; the current ones are in "Start here")

Owner asked to fix question understanding (2026-12-20). Design in `docs/QUESTION-PLAN.md`; step 1 (plan only, no answer change, 95% type accuracy on 240 labels) waits for the owner's look at the design.

Wording round done, kill criterion hit on the held-out (7→8/20). Recommended next: fix the field-missing route (known miss 00) so "nothing about X" is never said when X is in the document, and let the prose reader prefer the sentence that answers the question type (amount, person, duration) over the one with most shared words. Test first on wording-heldout (blind 8/20) and stories-fairytaleqa (15/40). Live pre-release dore-0.9.91-7b20bd3 is far behind main; see LEARNING-LOG round 8.

Tables held-out passed the kill line (blind 81%). PDF tables with wrapped cells need ruling lines from the PDF reader (JVM + Android): parked as a separate project. Hard blind test done (29/37 blind, 27/37 honest). Recommended next: an everyday-paraphrase vocabulary round for prose (see LEARNING-LOG round 7), medical specialty words, length of stay.
Owner chose the **real-world tables round** (2026-12-20). Original order: (1) confident wrong answers that should be "not found" (year out of range, PDF tables), (2) keep quoted numbers as printed (0.063 shown as 0.06), (3) read every column of markdown pipe tables, (4) column words (headquartered → HQ, how old → years in operation, stipend → internship, 2000-2014 → _00_14), (5) filters in highest/lowest and counting distinct values, (6) PDF tables with wrapped cells. Then a held-out tables set. Kill criterion: held-out under 75% after fixes → stop tuning tables.
Still to do later: a Gradle test that runs every committed 5-column set.

**Open question for the owner:** commit the Constitution as a test file, or keep it private?

## 10. Update checklist (every commit)

1. Update the score table and the "Last commits" table.
2. Add any new dataset to section 7, with its licence and whether it must be re-sent.
3. Update the known misses.
4. Update the `LEARNING-LOG.md` row and rules in the same commit.
