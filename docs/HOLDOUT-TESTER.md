# Independent held-out tester: hand-over (2026-12-21)

This branch (`claude/holdout-tester`) holds the tester's notes and runner, so another account can rebuild the role. It has no engine changes. It contains no held-out questions and no private data.

## The role
- A separate Claude thread tests every engine push on `claude/engine-learning` against **held-out sets that the engine thread never sees**. The owner approved this on 2026-12-21.
- Rules:
  - Never edit engine code.
  - Never show held-out questions to the engine thread. Send only aggregates: score per area, confident-wrong count, routes and plans, and answer shapes.
  - Report in the owner's format: verdict, strongest objection, diversion check.
- The headline metric is **confident wrong**: an answer that fails while its outcome is ANSWERED or CALCULATED. The target is zero. Every set has "not found" traps.
- The owner stopped per-push testing at 21:34 UTC on 2026-12-21. Their words: "checking every question one by one is not how we want". What they want next is a clear difference between old, existing and current versions, plus the area tree with gains and learnings. Don't restart rounds unless they ask.

## Where things live (and what is NOT in git)
- **Held-out sets:** `/mnt/project-files/dore-holdout/<area>/<set>/`, in the old project's shared files. They are private, so they're not committed. A new account can't reach them. **Write fresh sets** (r3): r1 has been reported on about 20 times, so it no longer counts as truly unseen.
- **Engine blind sets:** `/mnt/project-files/dore-testsets/`. The engine thread committed the ones with an open licence (ombudsman-awards, packaged-foods, cuad-clauses, deity-names and others) under `testdata/`.
- **Build scripts for the sets:** `/mnt/project-files/dore-holdout/tools/build-scripts/`. They're private because they contain question templates.

## How to run a round
1. Put kotlinc 2.1.0 and pdfbox-app-2.0.27.jar in `$WORK`. For the scanned-page bench, `apt install tesseract-ocr`; pdftoppm also has to be on the PATH.
2. Run: `HOLD=<held-out dir> WORK=$WORK bash scripts/holdout/run-holdout.sh`. A network mount may refuse to execute the file, so always call it through bash.
3. The script fetches `claude/engine-learning`, builds the engine with every `engine/src/test/.../suite/*.kt` except `*Test.kt`, and runs `DevKt` on each set with `-Dsmartconvo.ocr=tesseract`. It prints per-set and per-area totals against `runs/LAST`.
4. The classpath must include `engine/src/main/resources`. Without it, every answer comes back as EXC (0 right).
5. Set format: the same 5-column `questions.tsv` as `scripts/harness` uses (`||` any, `&&` all, `-` must be MISSING/UNSUPPORTED). Run logs must be named `*.log`, because the harness loads every .txt/pdf/docx/csv/xlsx in a folder as a document.

## Results (held-out, right/total, cw = confident wrong)
| area | first baseline ef1b048 | morning 51d2604 | last 9d39084 (r1) | fresh r2 on 9d39084 |
|---|---|---|---|---|
| invoices | 54/227 cw90 | 63/227 cw74 | 90/227 cw10 | 87/244 cw10 |
| tables | 42/67 cw22 | 98/173 cw48 | 132/193 cw8 | 18/34 cw4 |
| places | 8/17 cw8 | 23/35 cw11 | 23/35 cw11 | 4/13 cw6 |
| letters | 12/20 cw3 | 19/39 cw13 | 19/39 cw12 | 10/14 cw1 |
| medical | 26/33 cw5 | 26/33 cw5 | 26/33 cw5 | 12/18 cw4 |
| law | 15/20 cw4 | 15/20 cw4 | 15/20 cw4 | 12/16 cw2 |
| core | 11/19 cw6 | 11/19 cw6 | 11/19 cw6 | - |
| **total** | 177/413 cw139 | 255/546 cw161 | 316/566 cw56 | 143/339 cw27 |

The sets grew between columns: npci-payments was added to tables, and other sets were added along the way. Compare cw within a column, not raw totals across columns.

## What we learned
- **Gate rules generalise when they check the answer's shape against the asked field.** Examples: a code for a registration number, a person's name for a signatory, a date whose label matches "invoice/bill date", the asked noun matching the column header. They don't generalise when they key on the wording of the visible sets. On the engine's own sets, cw for 7ab8af8 fell 30%, but held-out cw fell only 4%.
- **The biggest wins** were signatory traps (19 → 0), MSME/Udyam numbers (24 cw → 0), invoice dates read from inward/acceptance lines (17 → 0), wrong-column row lookups (18 → 5), key-dump lists (9 → 1), and the bank-statement path firing on price tables (petrol 9 → 0).
- **Open gaps on fresh sets:**
  - places: the addressee (bank branch) block is taken as the sender's address and PIN.
  - medical: "which doctor" and "who signed" return the patient line or the sample line.
  - invoices: "Quote the bill number" is read as the field "Quote validity", and the payment-terms line is taken as the invoice date.
  - tables: dates written in words aren't found, and a fuel or product qualifier with no column is ignored.
- **One open regression from 9d39084:** the band-column rule refuses a plain "volume" when the table also has "Avg. Daily Volume" (NPCI, 5 lost).
- Safe misses ("couldn't find") are rising where cw fell. That's the expected trade, but recall is the next work.

## Dataset rules the owner set
- Verdicts are PURSUE or KILL only, never PARK.
- Commit only CC BY, CC0, MIT or Apache data, with credit. Data with no licence or with personal data stays private, and real personal data is never committed.
- Indian documents first. No China-specific data.
- DoRe is a document reader. Images inside documents are in scope. Camera or photo upload and handwriting are out of scope.
- Per-dataset verdicts are in the old project's memory (datasets.md, datasets-2.md). The licences of the committed sets are in each `testdata/*/NOTICE` or `SOURCE.md`.
