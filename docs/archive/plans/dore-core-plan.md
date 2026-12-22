# Dore Core: accuracy, supervisor and size plan

Dec 16, 2026 · @Bru

## Summary

dore should give fewer wrong answers, not just more answers, and it should do that on a lighter phone with less manual chasing by the owner. This plan gets there in four phases without a per-question AI cost.

1.  **Trust first.** Every answer must carry a quote that proves it, or dore says it could not find it. The scoreboard tracks how often dore is wrong, measured on unseen documents and wordings.

2.  **Measure what testers actually run.** The published 0.9.2 APK has no MiniLM or MobileBERT models in it, so testers get keyword search only. Build it properly, then compare accuracy with and without the models.

3.  **A supervisor agent behind the scenes.** It tests dore nightly, groups the failures by cause and proposes fixes as PRs for the owner to approve. It never sees a user’s documents without their consent.

4.  **Read once at upload.** The ENGINE thread’s plan: one consented cloud pass per file builds a question bank with verified quotes, then every question is answered offline.

5.  **Lighter app.** Ship a shrunk release build, remove the unused icon library, and decide on ONNX from the data. Estimate: 53 MB down to about 30 MB, or about 15 MB if ONNX goes.

The owner has three decisions to make, listed at the end. Phases 1 to 3 need no change to the “no generative AI” rule. Every change follows the no-regression rules below: it only improves something or removes something unused, and nothing that works today may break.

## What dore’s core is today

dore’s core is four jobs: read a file correctly, find the right passage, answer in the document’s own words with a quote, and say “not sure” when it can’t prove the answer. Everything else (Communities, voice, Glacier UI, admin) sits on top of these four.

| Job               | Where it lives (0.9.2 branch)                                                                          | State                                                                           |
|-------------------|--------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------|
| Read              | engine/extract (PDF, Office, text), engine/layout, app/ocr (ML Kit), cloud/recover for hard scans      | Solid for clean files; scans and multi-column layouts are the weak spots        |
| Find              | engine/index (keyword index, coreference, timeline), app/semantic/MeaningSearch (MiniLM)               | Keyword only in the published APK, because the model is not bundled             |
| Answer            | engine/qa (22 files, 5,026 lines; AnswerEngine alone is 1,405), app/semantic/AnswerReader (MobileBERT) | Rule router with about 20 special-case handlers; the reader is also not bundled |
| Check and abstain | qa/AnswerChecks (type, evidence, math, confidence), qa/Evidence, qa/Recovery                           | Four checks already exist; abstaining is not yet strict everywhere              |

The product rules in docs/HANDOFF.md still hold: answers are extractive, personal documents stay on the phone and are encrypted, there are no paid per-question APIs, and the running cost is near zero.

Current accuracy (keyword-only, from the ENGINE thread): 123 of 124 on known wordings, 72 of 95 on fresh wordings, and 32 of 59 on clean unseen documents. The gap between the first and last numbers is the real problem: dore is tuned to its own test set.

## Accuracy: why it breaks and how to fix it

Accuracy breaks because every new kind of question has meant another hand-written rule, and the rules were scored on the same wordings they were written for. The fix is to change what is measured, make abstaining strict, and move the hard reading to upload time.

### Why it breaks

- **Overfitting.** 123/124 on known wordings against 32/59 on unseen documents means the rules learned the test set, not the task.

- **Routing errors.** AnswerEngine tries about 20 handlers in a fixed order. When an early handler half-matches (a table, a spec, a résumé field), it wins, and the right passage is never read.

- **Missing models.** Meaning search and the reader exist in the code but are not in the tester APK, so paraphrased questions fall back to keyword overlap.

- **Soft abstaining.** The four checks block the wrong type of value or a value missing from the quote, but a plausible value from the wrong passage still gets through.

### What changes

1.  **One honest scoreboard.** Three sets that are never used for tuning: fresh wordings, clean unseen documents, and real flagged answers (with consent). Each answer is graded as right, abstained or wrong. The headline number is the **wrong-answer rate**, with a target under 3%. Coverage (right ÷ all) is second.

2.  **“No quote, no answer”, strictly.** An answer is shown only if its quote contains the value, the quote comes from a passage that matches the question’s subject, and the value has the asked type. Anything else becomes “I couldn’t find that” plus the two closest passages to tap. Wrong answers turn into honest misses, which the supervisor can then fix.

3.  **Route by evidence, not by order.** Each handler proposes a candidate with its quote and a score, and the best-proved candidate wins. Handlers stop competing on who runs first.

4.  **Bundle the models and measure them.** Run the three sets keyword-only and then with MiniLM and MobileBERT. Keep ONNX only if wrong answers drop and coverage rises enough to justify about 15 MB.

5.  **Read once at upload (ENGINE plan, needs approval).** One consented cloud pass per file writes likely questions with quoted answers. Every quote is string-matched against the file before it is saved, the server deletes the file right after, and all later questions are answered offline from the bank, the document map, search and the reader.

6.  **Retire rules the bank covers.** Once the bank answers a question type at least as well as a handler, that handler is removed. This shrinks the router over time instead of growing it.

## Supervisor agent

The supervisor is an AI agent that watches dore’s quality behind the scenes, not inside the app. It finds wrong answers, explains them and proposes fixes, so the owner approves changes instead of hunting for bugs. It adds no per-question cost and never runs on a user’s phone.

### What it does each run

1.  **Write fresh questions.** For each test document (made-up look-alikes in testdata/), it writes new wordings, including Hinglish, typos and follow-ups, with the expected quote. Questions it has written before are never reused for scoring.

2.  **Ask dore.** It runs the engine on the JVM (:engine:test, no phone needed), with and without the models.

3.  **Grade.** Each answer is graded right, abstained or wrong by comparing quotes against the expected passage, not by matching wording.

4.  **Review flagged answers.** It reads Answer review reports (kit 23) only when the reporter consented to share the passage. Personal documents are never read.

5.  **Group by cause.** For example: wrong handler won, the table header was misread, a scan line merged, a synonym was missing, or it should have abstained.

6.  **Propose.** For the top causes, it writes a failing test first, then the fix, and opens a PR with the before and after scoreboard. It never merges.

7.  **Report.** A short weekly note: wrong-answer rate, coverage, the top 3 causes, and PRs waiting for the owner.

### Guardrails

- A PR is opened only if the wrong-answer rate does not rise on any of the three sets.

- The fresh-question set rotates every run, so fixes can’t overfit.

- It runs in CI (GitHub Actions on a schedule). It only reads Firestore reports through a read-only service account, and it can only write to its own branch.

- The owner approves every merge. Nothing ships automatically.

### Where it runs and what it costs

It runs nightly and after each engine change, as a scheduled GitHub Actions job that calls Claude through the API. With about 60 documents and 300 questions a night, expect a few dollars a month. This is a development cost, not a per-user cost. It uses an AI model at development time only, so the product rule “no generative AI in the product” is unchanged.

### Later, optional: on-device checker

On flagship phones, a small on-device model (Gemini Nano or Gemma) could double-check “does this quote answer this question?” before an answer is shown. This is a tier-3 add-on. The base design must be accurate without it.

## App size

The 0.9.2 APK is 53.3 MB, and most of that is build settings, not features. Friends-03 was 25.1 MB. Measured by unpacking the published release asset with scripts/apk-size.py:

| Part                    | In APK                 | Unpacked   | Cause                                                                                    | Fix                                                                  | Est. saving         |
|-------------------------|------------------------|------------|------------------------------------------------------------------------------------------|----------------------------------------------------------------------|---------------------|
| App code (dex)          | 28.3 MB                | 86.1 MB    | communities-app.yml publishes assembleDebug, so R8 never runs (21 dex files, debuggable) | Publish assembleRelease (minify and shrinkResources are already set) | 20–23 MB            |
| ONNX Runtime            | 14.8 MB                | 36.3 MB    | Shipped for MiniLM and MobileBERT, but the publishing job never fetches the models       | Decide after measuring with the models (accuracy section, step 4)    | 0 or 14.8 MB        |
| ML Kit OCR              | 4.7 MB + 0.9 MB models | 11.1 MB    | Offline scan reading                                                                     | Keep                                                                 | 0                   |
| Material icons extended | inside dex             | inside dex | Only 2 icons used; the Glacier kit has its own SVGs                                      | Replace the 2 icons with kit SVGs and remove the dependency          | about 1 MB after R8 |
| Firebase Analytics      | inside dex             | inside dex | Feeds GA4 for Android by design, alongside Usage.kt                                      | Keep                                                                 | about 1 MB          |
| Assets and resources    | 5.1 MB                 | 8.6 MB     | Kit art, fonts, PDFBox fonts                                                             | Convert large PNG art to WebP                                        | about 1 MB          |

**Result:** about 31 MB with ONNX kept, or about 16 MB if ONNX goes. A dore-trained model small enough to run in plain Kotlin would also remove ONNX, for about 20–25 MB with AI included. If the models are bundled, they add their own size on top. In that case, deliver them as an on-demand download after install instead of inside the APK.

One catch: a release build uses Play Integrity for App Check, which sideloaded test phones can fail. While DORE_APPCHECK_MODE is monitor, that is only logged. Before switching to enforce, testers should install from Play internal testing.

## Overlapping functions

Six jobs are done in two or three places. Each copy must be tested and kept in step with the others, and that is a large part of the maintenance strain. The rule going forward: one owner per job, and the other copy is removed or reduced to a fallback.

| Job                                | Done in                                                                 | Keep                                        | Change                                                                                                        |
|------------------------------------|-------------------------------------------------------------------------|---------------------------------------------|---------------------------------------------------------------------------------------------------------------|
| Re-search when nothing is found    | Phone: qa/Recovery, qa/Typos, qa/Phrases. Cloud: expand.py, research.py | Phone Recovery                              | Cloud copies become the source of synonym packs for the phone, not a second live search                       |
| Verify an answer against its quote | Phone: qa/AnswerChecks, qa/Evidence. Cloud: verify.py                   | Phone checks, made strict (accuracy step 2) | verify.py moves into the supervisor’s grader                                                                  |
| Read scans                         | Phone: ML Kit plus OcrRepair and ScanCleanup. Cloud: recover.py         | Both, with clear roles                      | Phone first; cloud only for pages flagged unclear, with consent (already the design; enforce it in one place) |
| Turn a value into a reply          | qa/Phrasing, qa/Templates, qa/AnswerPolish                              | One reply builder                           | Merge into a single Reply step: template, then polish                                                         |
| Measure quality and learn          | Cloud: evaluate.py, learn.py, signals.py. Engine: AccuracyCases         | The supervisor                              | These become the supervisor’s tools instead of separate pipelines                                             |
| Usage analytics                    | Firebase Analytics and Usage.kt                                         | Usage.kt                                    | Keep both: they feed GA4 and dore’s own database by design, not a duplicate                                   |

There is also a coming overlap to avoid: keyword search, MiniLM, MobileBERT, and the planned EmbeddingGemma and question bank would be five ways to find an answer. The target is three: the question bank, one meaning model, and keyword search as the fallback.

## Reducing stress

Stress here has three sources: the owner chasing wrong answers by hand, the phone doing all the heavy work, and users second-guessing answers. Each one has a specific fix.

| Who feels it | Today                                                                    | After                                                                                                                      |
|--------------|--------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------|
| Owner        | Finds bugs by testing on the phone, then adds another rule               | The supervisor finds them, groups them by cause and opens a PR with the proof; the owner approves                          |
| Owner        | Several versions, branches and stacked PRs to keep in step               | One release build from one branch; the supervisor’s weekly note is the single status                                       |
| Phone        | Reads, indexes, searches and reasons for every question; a 53 MB install | Hard reading happens once at upload (with consent); a 15–30 MB install; models downloaded only when the phone can run them |
| User         | A confident answer might be wrong, with no quick way to tell             | Every answer has a quote you can tap; when unsure, dore says so and shows the closest passages                             |

The phone tiers from the ENGINE plan fit this design: the base engine runs on every phone, a small model on mid-range phones, and Gemini Nano or Gemma on flagships. Each tier must still pass the same quote check.

## Verified correctness fixes (0.9.2 review)

All seven issues in the 0.9.2 code review were confirmed by reading the code at revision 48b52da, the source of the published APK (SHA-256 matches). They go into phase 2, each with its own failing test first.

| \#  | Issue                                                                                                      | Confirmed in code                                                                            | Fix                                                                                                              | Priority |
|-----|------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------|----------|
| 1   | Number check matches substrings: 500 passes inside 1500; figures under 3 digits (75 vs 90) are not checked | AnswerChecks evidence step: f in cited over whole block text, length \>= 3                   | Compare typed values token by token within the cited span, with unit, sign and period; keep leading zeros in IDs | High     |
| 2   | Typo fixing and field labels use the whole library, not the current scope                                  | Typos.fix(q, library.index.words); describeField uses library.index                          | Pass the scoped index to both                                                                                    | High     |
| 3   | Recovery can return an answer it already marked off-topic                                                  | Recovery.improve ends with return first                                                      | Reinstate only with independent support; otherwise abstain                                                       | High     |
| 4   | An answer blocked by the final checks gets no second try                                                   | Recovery runs before AnswerChecks.apply                                                      | Return a typed reason; for a type mismatch only, try the next candidate and re-run all checks                    | Medium   |
| 5   | Failed retries change the conversation’s focus                                                             | answer() calls state.focus and state.pending during speculative tries                        | Run retries on a temporary state; commit only the winner                                                         | High     |
| 6   | “Did I make a mistake?” recheck runs a weaker engine                                                       | recheck builds AnswerEngine(lib) with no corrections, meaning search or reader               | One engine factory, shared by both                                                                               | Medium   |
| 7   | Replacing a mixed PDF skips its scanned pages; a slow OCR job can overwrite a newer version                | scanLater is false when replacing; readScansLater ignores the commit result and the revision | Always OCR; commit only if the revision is unchanged                                                             | Medium   |

Also confirmed: the time_budget_ms: 200 in the recovery pack is never read, so recovery has no time limit. The faster index lookup (p95 5.28 to 0.70 ms on JVM) is worth doing after the fixes above, as a speed-only change with zero ranking differences.

## DORE Core Intelligence (DCI)

DCI is a small, dore-trained decision model that ranks and verifies candidate answers using signals the engine already computes. It advises; the deterministic checks and the supervisor keep final authority. It is not assumed to replace retrieval (MiniLM) or span extraction (MobileBERT) until measured.

|              | DCI Micro                           | DCI Lite                            | DCI Neural                                |
|--------------|-------------------------------------|-------------------------------------|-------------------------------------------|
| Architecture | Learned ranker over engine features | Small neural network over features  | Compact distilled transformer             |
| Size target  | under 1 MB                          | 1–5 MB                              | 5–10 MB plus runtime                      |
| Inference    | Plain Kotlin                        | Plain Kotlin                        | Kotlin, a light runtime or ONNX, compared |
| Built        | First                               | Only if Micro leaves a measured gap | Only if Lite leaves a measured gap        |

### Prerequisites

1.  **The engine must produce candidates.** Today the router returns one answer from the first handler that fires. DCI needs every handler’s candidate with its quote and features, which is the “route by evidence” change in the accuracy section.

2.  **A held-out set big enough to trust.** 59 questions cannot show a 5-point gain; the margin of error is about ±13 points. Target at least 500 held-out questions over document families never seen in training.

3.  **Three numbers measured separately:** retrieval recall (was the right passage found?), selection (was the right answer picked?) and verification (was a wrong one rejected?).

### Retrieval options if keyword search is the bottleneck

A ranker cannot recover a passage that was never retrieved. If retrieval recall is the gap, compare MiniLM with a static word-embedding table (a distilled lookup, no transformer, plain Kotlin), sized to the vocabulary dore needs.

### Training data rules

- Hard negatives: similar values, similar fields, different people, different periods, negation, exceptions, ambiguity, absent answers, context switches, cross-document confusion, OCR digit errors.

- Labels proposed by a large model are checked by a person before use; provenance and licence are recorded for every source.

- Training, development, regression and held-out sets never share questions or document templates.

- Thresholds are chosen on the development set and confirmed on the held-out set.

### Promotion policy

A model is adopted only if, inside the full pipeline on the held-out set, it lowers the wrong-answer rate, does not raise unnecessary refusals beyond an agreed limit, passes every no-regression gate, and its size, peak RAM and CPU time per question are within budget. If a smaller model performs within the margin of error of a larger one, the smaller one wins.

Multilingual questions (for example, Telugu questions about English documents) are a separate track: neither a ranker nor keyword search can match across scripts without a multilingual retrieval step.

## Lab results, run 1

The lab is an isolated copy of the 0.9.2 engine, with no git, app or deployment involved. First result: three fixes plus a first DCI Micro cut wrong answers on the untouched set from 8 to 6 of 64, and on the design set from 13 to 4 of 108. The untouched set is small, so treat this as a direction, not proof.

| Configuration                  | Untouched set, 64 q (right / wrong / not sure) | Design set, 108 q | Training set, 140 q |
|--------------------------------|------------------------------------------------|-------------------|---------------------|
| A. Original 0.9.2              | 43 / 8 / 13                                    | 68 / 13 / 27      | 115 / 16 / 9        |
| B. Fixes DC-001, 002, 005, 009 | 47 / 8 / 9                                     | 79 / 12 / 17      | 118 / 13 / 9        |
| G. B plus DCI Micro gate       | 49 / 6 / 9                                     | 83 / 4 / 21       | 125 / 5 / 10        |

All runs are keyword-only, with documents from made-up Indian bills, letters and policies. A missing-answer question counts as right when dore says “not sure”.

- **Existing tests:** all 220 still pass with B and G.

- **DCI Micro v1:** a 16-weight logistic scorer, about 200 bytes, in plain Kotlin, trained on the training set only. It catches 8 of 12 wrong answers on the design set but only 2 of 8 on the untouched set. Its features were designed while looking at design-set errors, which is why the untouched set is the honest number.

- **Regressions, listed one by one:** with B, h011 (hostel fee, previously right by accident) and f033 (minimum due answered with the total due, previously “not sure”) became wrong. With G, h034 (maternity limit) became “not sure”. By the no-regression rules, B and G are not yet eligible for promotion.

- **Timing:** p50 about 2–3 ms per question on JVM; the DCI gate adds well under 1 ms.

## Lab results, slice 1 (normalization)

Slice 1 fixed the root cause of DC-012 and added a shared value reader, with no regressions in any existing test (232 pass).

- **Shared value reader (ValueText).** Reads Rs., ₹, INR, rupees, /-, lakh, crore, k and percentages into one amount, keeps the original text for quotes, and now owns money and percent checks in the evidence step. It was neutral on all three sets: a foundation, not a score gain.

- **Indian grouping fix in Numbers.** “1,50,000” was read as “1” and “50,000”. It is now one number.

- **DC-012 root cause.** The everyday-wording rewrite turned “minimum amount due” into “minimum total amount”, erasing the distinction. A qualifier (minimum, previous, overdue, outstanding and similar) now blocks the rewrite. Fresh set: 47 / 8 / 9 became 49 / 7 / 8.

- **Regressions:** f033 is resolved. h011 (hostel fee answered with transport fee) and h034 (maternity limit hidden by the DCI gate) are judgment calls between similar candidates, and move to slice 3.

- **Sealed set written and frozen:** 10 new document families, 104 questions, with checksums recorded. It will be run once, at the final comparison. The fresh set has now been used for diagnosis, so it joins the development sets.

## Slice plan with the intelligence improvements

| Slice                             | Work                                                                                                                                                                                                    | Includes                                                 |
|-----------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| 1\. Normalization (done)          | Shared value reader, Indian grouping, DC-009, DC-012, sealed set                                                                                                                                        |                                                          |
| 2\. Question frame and candidates | One question frame per turn: subject, field, qualifiers, period, unit, expected type, list or single, exclusions. Every handler proposes candidates against it, on frozen state, within one time budget | Question decomposition, reason-specific recovery         |
| 3\. Judgment                      | DCI Micro v2 on near-miss pairs; negative-evidence and exception detection; contradiction check; separate confidence parts with hard checks as veto                                                     | Near-miss detection, negative evidence, confidence parts |
| 4\. Verify and prove              | Independent deterministic final verifier (complete, supported, qualified, best candidate); performance pass; generated mistake families; ablation of every addition; final run on the sealed set        | Completeness, verifier, practice generation              |

## Capability matrix: general comprehension (measured)

dore reads definitions, explanations and single-sentence conditions well, but fails at procedures, complete lists, multi-passage answers and spreadsheet questions. Measured on a 44-question comprehension development set (a textbook chapter, a policy wording, a handbook, a spreadsheet), keyword-only: 23 right, 13 wrong, 8 not sure.

| Question type            | Result        | What exists                                                   | Gap                                                                                                        |
|--------------------------|---------------|---------------------------------------------------------------|------------------------------------------------------------------------------------------------------------|
| Definition               | 3 of 4        | Prose reader; Definitions for quoted legal terms              | Plain “X is the process…” definitions rely on luck in ranking                                              |
| Explanation, why         | 2 of 2        | Prose reader                                                  | Works when one sentence holds the cause                                                                    |
| Condition, exception     | 6 of 6        | Rules, PassageProof                                           | Strong                                                                                                     |
| Procedure, ordered steps | 0 of 3        | Lists (labelled bullets)                                      | Numbered steps are cut at “1.”: the sentence splitter treats a step number as a sentence end (DC-014)      |
| Complete list            | 1 of 4        | Lists, StructureQuestions                                     | Returns the heading instead of the items under it (DC-015)                                                 |
| Comparison               | 1 of 2        | Folder comparisons only                                       | No within-document comparison of two concepts                                                              |
| Multi-passage answer     | 0 of 1        | None                                                          | The candidate engine needs evidence groups                                                                 |
| Summary                  | 2 of 2 (weak) | doc-OVERVIEW                                                  | Picks a heading and the first lines; not a real extractive summary                                         |
| Missing information      | 2 of 3        | Checks                                                        | Wrong-section fallback in long policies                                                                    |
| Spreadsheet queries      | 1 of 10       | XLSX and PPTX readers; statement tables only (TableQuestions) | No general table engine: no filter, group, count, average, sum, max by column. CSV has no dedicated reader |

**Design consequences for slice 2.** The question frame gets an intent (definition, explanation, procedure, list, comparison, condition, summary, table query, follow-up). Candidates can be a single span, a section’s list or steps, or an evidence group across sections. A deterministic table engine (filter, sort, group, aggregate over typed columns) joins the candidate engine; the frame maps the question to it and Kotlin does the arithmetic.

**Honest limits.** Extractive answers and evidence groups are achievable without a generative model. Natural rewriting (“explain this chapter in easy words”) is not: today’s FollowUps simplifier splits sentences but cannot paraphrase. That would need an optional generative model or a consented cloud mode, which is the owner’s decision.

## OCR as a core capability

| Part                       | Today (0.9.2)                                                                                                          |
|----------------------------|------------------------------------------------------------------------------------------------------------------------|
| Phone OCR                  | ML Kit text recognition, Latin-script model only (TextRecognizerOptions.DEFAULT_OPTIONS)                               |
| Coordinates and confidence | Kept: each word keeps its box and confidence (OcrWord), and scans feed the same layout reader as typed PDFs (OcrPages) |
| Uncertain pages            | Detected (unsure: over 30% of words below 0.5 confidence) and offered to cloud recovery with consent                   |
| Clean-up                   | ScanCleanup (image maths before OCR), OcrRepair (snaps unsure words to known words, never digits)                      |
| Picture pages              | PageKinds recognises maps and plans that are not reading text                                                          |
| Cloud recovery             | RapidOCR, with Tesseract for other scripts (recover.py)                                                                |

**Gaps:** Indian scripts are not read on the phone, so a Hindi, Tamil or Telugu scan needs the cloud path. Retries are per page, not per region. The lab cannot measure OCR on a computer because ML Kit runs only on Android, so OCR needs an emulator or device benchmark with its own image set. Images embedded inside PDFs and DOCX files still need an audit. Visual understanding of charts and diagrams is separate from text recognition and is not in scope for OCR. No new OCR engine without measured evidence.

## DORE Cloud Intelligence: research track

Most of the learning loop already exists on the server but is not connected to the app. The 0.9.2 app calls only the Communities endpoints (/v1/c/...); the helper endpoints for signals, recovery, re-search, verification and simplification are deployed but unused by phones. The first step is to wire up and audit what exists, not to build a new service.

| Capability                  | Today (server, 0.9.2)                                                                                    | Used by the app?                   | Proposed                                                                                                                                                                                       |
|-----------------------------|----------------------------------------------------------------------------------------------------------|------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Failure signals             | /v1/signal: scrubbed, no document text, 90-day TTL (signals.py, privacy.py)                              | No                                 | Merge with the admin thread’s “error seen” event so there is one diagnostic pipeline: fixed codes for failure category, question intent, failed component, recovery outcome and engine version |
| Recurring-problem detection | learn.py: recovery-order ranking, confidence calibration per document type, drift alerts; proposals only | No input yet                       | Feed it the unified diagnostic events; link outputs to the DC tracker                                                                                                                          |
| Signed improvement packs    | packs.py: propose, person approves, Ed25519-signed versioned pack in the app’s knowledge format          | App bundles packs; no download yet | Add compatibility checks, rollback and staged rollout                                                                                                                                          |
| Quality measurement         | evaluate.py: recall@k and MRR                                                                            | Lab only                           | Becomes the cloud half of the supervisor’s scoreboard                                                                                                                                          |
| Answer reports              | Kit 23 answer-reports with the failed check, moderator review page                                       | Yes (Community build)              | The consented source of real examples for the lab                                                                                                                                              |
| Second opinion              | /v1/research, /v1/verify, /v1/recover, /v1/simplify, each with a per-endpoint consent check              | No                                 | Wire in as the fallback after local recovery; the phone re-verifies every returned citation                                                                                                    |
| Teacher model               | None (no generative AI, by the product rules)                                                            | n/a                                | Lab-side teacher for DCI distillation; a cloud LLM for users only if the owner changes the rule                                                                                                |

**Privacy architecture.** Four separate switches: offline processing (always on), cloud-assisted answering, minimized diagnostics, and contributing examples for training. Each is opt-in except offline processing, and each is separate from the others. No under-18 tracking. Scheduled deletion follows the DPDP review. Diagnostics carry codes only, never document text, questions or names. A contributed example is reviewed by a person before any use.

**Operating cost.** Diagnostics and packs fit Cloud Run scale-to-zero and Firestore free tiers at beta volume. A generative second opinion is the only part with a per-question cost. It would need a daily budget cap and a measured pilot before any commitment.

**Phases.** (1) Audit and connect the existing signal path to the admin error pipeline. (2) Wire cloud recovery and verification as a consented fallback, measuring how often it rescues an answer. (3) Signed pack updates with rollback. (4) Only then, a teacher model for DCI in the lab. Success is measured as the share of questions answered correctly offline, rising over time.

## Lab results: slice 2 (document structure and tables)

Everything here ran in DORE Core Lab only. Keyword mode, no models. No git, no production changes, no exports. The sealed set was not run, and its checksums are unchanged.

### What was built

- **DC-014, numbered steps.** The sentence splitter no longer cuts “1.” at the start of a line, or right after a colon, into a sentence of its own.

- **Document structure map (structure/Sections.kt).** Every line is placed under its heading. That covers numbered headings (4.6, Section 5, PART B), all-caps titles, Word headings and lead-in lines ending in “:”. Previously it worked only at block level, and text files and Word documents keep a heading and its list in one block. List and procedure questions (“what are…”, “how do I…”, “what documents…”) now get the content under the best-matching heading. The heading’s parent section also counts toward the match. Negation is handled: “what is not covered” only matches exclusion headings, and “what is covered” never does.

- **DC-015, a heading as the answer.** When the prose reader picks a heading line that says nothing beyond the question, the answer is the content under that heading. A heading that is itself an answer, such as “Open in about 28 weeks”, is kept.

- **Completeness for two-part questions.** “Advantages and disadvantages” or “compare A and B” returns both sections or neither, never only one.

- **Table engine (table/TableEngine.kt).** It is deterministic and needs 0 MB of weights. Operations: lookup, filter, count, sum, average, min, max, top N, group by and two-value comparison. It handles conditions like “above 80” and “less than 700” and picks the right sheet using its title. It shows ties, says when values are missing, and cites every cell it used. It runs after the existing statement and invoice reader, so it only answers what that reader doesn’t.

- **CSV and TSV reader (extract/CsvReader.kt).** Handles quoted cells, doubled quotes and line breaks inside quotes, and detects the separator (comma, semicolon, tab or pipe).

### Results (right / wrong / not sure)

| Set                                       | 0.9.2        | Slice 1                    | Slice 2                         |
|-------------------------------------------|--------------|----------------------------|---------------------------------|
| Comprehension (44, development)           | n/a          | 23 / 13 / 8                | 39 / 3 / 2                      |
| comp2 (56, new documents, first run)      | 17 / 25 / 14 | n/a                        | 45 / 9 / 2                      |
| comp2 after fixes (now a development set) | n/a          | n/a                        | 53 / 3 / 0                      |
| comp3 (26, run once, never tuned)         | 8 / 9 / 9    | n/a                        | 15 / 8 / 3                      |
| fresh, heldout, dev                       | n/a          | 49/7/8, 79/12/17, 118/13/9 | unchanged, question by question |
| Engine tests                              | 220 pass     | 232 pass                   | 232 pass                        |

**How to read this.** comp3 is the honest number. It was written before slice 2 was finished, run once, and not tuned. comp2 and the comprehension set were used to fix problems, so their scores are optimistic. On comp3, wrong answers stayed about the same (9 to 8), right answers nearly doubled (8 to 15), and not-sure fell from 9 to 3.

### New mistakes found (added to the tracker)

- **DC-016.** The prose answer sometimes appends the next block in quotes. When that block is a heading (“PART C: WHAT IS NOT COVERED”), it is misleading. In comp2 it also made one answer pass the grader by accident (k023), so that question counts as wrong.

- **DC-017.** The model-comparison reader (SpecQuestions) runs before tables and catches “compare January and March” on a spreadsheet. It returns only one value.

- **DC-018, the most important.** Once a CSV becomes a real table, the existing bank-statement reader takes any table with a date column and an amount column. It treated a trip-expense sheet as a statement (“Rs 15,800 out, over 5 transactions”), which gave 4 wrong answers that were “not sure” before (comp3 m017, m019, m020, and m018 nearby). The fix is for the statement reader to require debit, credit or balance columns. It goes into slice 3 and will be validated on a new set, not on comp3.

- **DC-019.** A plain line used as a heading (“Important instructions”) is not detected when it isn’t capitalised and has no number. A lead-in’s list then runs into the next section (comp3 m002 and m003).

- **DC-020.** A whole document’s title is treated as a section, so “how do I make vegetable pulao” returns the whole recipe page instead of the Method (comp3 m010). Fix: prefer a procedure-like section (Method, Steps) for “how do I make X”.

### Not done in the lab (needs a device)

The OCR items: embedded images in PDF and Word, region retry, duplicate text, table coordinates and the extraction health report. ML Kit doesn’t run on the JVM, so these need an Android emulator or device benchmark. The audit plan is in the OCR section.

Snapshot: /mnt/project-files/dore-core-lab/lab-snapshot-2026-12-16-slice2.tgz.

## DORE Cloud: verified endpoint matrix and audits

This is research only. Source checked: the 0.9.2 server (cloud/smartcloud) and the 0.9.2 Android app (commit 48b52da), read-only. Nothing was changed, deployed or pushed.

### Endpoint by endpoint

| Endpoint                                                                                                           | On server | Called by 0.9.2 app             | Status                                                                            |
|--------------------------------------------------------------------------------------------------------------------|-----------|---------------------------------|-----------------------------------------------------------------------------------|
| /v1/c/\* Communities (about 45 routes: communities, publications, notes, feed, search, profile, inbox, push token) | Yes       | Yes                             | Connected                                                                         |
| POST /v1/c/me/usage (opt-in usage events)                                                                          | Yes       | Yes (Usage.kt)                  | Connected. Already holds answer outcome counts.                                   |
| POST /v1/c/answer-reports, plus the moderator review routes                                                        | Yes       | Yes (long-press “wrong answer”) | Connected. See audit below.                                                       |
| POST /v1/c/publications/{id}/upload-error                                                                          | Yes       | Yes                             | Connected. Overlaps with the planned “error seen” event.                          |
| GET /v1/c/usage/summary, /admin                                                                                    | Yes       | No (admin pages)                | Admin only                                                                        |
| POST /v1/signal (scrubbed failure signals, 90-day TTL, “learning” consent)                                         | Yes       | **No**                          | Disconnected                                                                      |
| GET /v1/packs/latest/{name} (signed update packs)                                                                  | Yes       | **No**                          | Disconnected. The app has no code to download, verify, apply or roll back a pack. |
| /v1/research, /v1/verify, /v1/recover, /v1/simplify, /v1/expand, /v1/solve, /v1/read, /v1/knowledge                | Yes       | **No**                          | Disconnected helpers                                                              |
| /health, /healthz                                                                                                  | Yes       | No                              | Operations                                                                        |

**Overlaps:** (1) upload-error, /v1/signal and the admin thread’s planned “error seen” event all report failures. They should become one event schema with three purposes. (2) me/usage already sends six answer outcomes: answered, calculated, clarification, missing (not sure), unsupported and conflicting. Those are the success denominators you asked for, so they need extending, not rebuilding.

### Audit: answer reports (needs a decision before scale)

Each report stores the **question (up to 300 characters) and DORE’s answer (up to 300 characters)**, plus the outcome, confidence, expected value type, reason, app version and check results. The server comment says “never document text”, but an extractive answer *is* document text. Reports have no expiry and are deleted only when the account is deleted. Recommended:

- Label the report screen plainly: “Sends your question and DORE’s answer to the DORE team.”

- Set a retention period, for example 90 days after review.

- Keep the report purpose separate from training: a report becomes a training example only after it is reproduced in the lab and separately consented.

### Audit: signed packs

The server side is sound: a person sets approved: true, the pack is built with a manifest and signed with Ed25519, and it covers 7 data files (synonyms, concepts, answer types, recovery, recovery strategies, confidence thresholds, carry terms). What’s missing is the whole phone side: fetch, signature check, compatibility check against the engine version, keeping the previous pack, rollback, and offline fallback to the bundled knowledge. Your split is right: packs carry data only. Parsing, calculations and supervisor logic ship in app releases.

### Refinements adopted

- **Measure successes as well as failures.** Extend me/usage with: recovery attempted, recovery succeeded, cloud help requested and accepted, a time bucket (under 0.5 s, 0.5 to 2 s, over 2 s) and a document category bucket. Never content. Delivered is not the same as correct: correctness comes only from lab evaluation and reviewed reports.

- **Feedback trust ladder.** Automated signal → one complaint → repeated independent complaints → reproduced in the lab → human-validated correction → independently tested improvement. Only the last two steps can change a pack. Protection against bad or deliberately misleading feedback: count each user once per issue, require a lab reproduction, and never let report volume alone promote anything.

- **Category-specific calibration.** learn.py calibrates per document type already. Add a minimum sample size per category before a category gets its own threshold. Below that, use the global threshold.

- **Proposal record.** Each learner proposal carries evidence, observation count, affected versions, expected benefit, risks, required regression tests, approval status and the rollback pack. The cloud never promotes its own proposals.

- **Processing order.** Deterministic engine → DCI Micro → local recovery → on-device semantic search → consented cloud check → capped cloud processing. Track cost per successful recovery.

- **Intelligence health report.** Add it to the admin panel: independently measured offline accuracy (lab), confident wrong-answer rate, unnecessary refusals, local and cloud recovery success, cloud dependency, recurring confirmed mistakes, regressions, cost and app resource use.

- **No generative AI in production answering.** Teacher models stay in the lab.

## Mistake tracker

| ID     | Mistake                                                                                 | Severity | Status                                                        | Regression test                          |
|--------|-----------------------------------------------------------------------------------------|----------|---------------------------------------------------------------|------------------------------------------|
| DC-001 | 500 accepted against 1500; figures under 3 digits unchecked                             | Critical | Reproduced (unit), fixed in lab                               | LabFixesTest, 3 tests                    |
| DC-002 | Typo fixing and labels use the whole library                                            | Critical | Verified in code, fixed in lab; not yet reproduced end-to-end | Test written, does not yet fail on 0.9.2 |
| DC-003 | Off-topic answer reinstated by recovery                                                 | High     | Verified in code                                              | To write                                 |
| DC-004 | Late rejection gets no second chance                                                    | High     | Verified in code                                              | To write                                 |
| DC-005 | Failed retries change conversation focus                                                | Critical | Verified in code, fixed in lab; not yet reproduced end-to-end | Test written, does not yet fail on 0.9.2 |
| DC-006 | Recheck uses a weaker engine                                                            | High     | Verified in code (app)                                        | Needs app harness                        |
| DC-007 | Stale OCR replacement                                                                   | High     | Verified in code (app)                                        | Needs app harness                        |
| DC-008 | Recovery time budget never read                                                         | Medium   | Verified in code                                              | To write                                 |
| DC-009 | “Rs.” ends a sentence, so Indian amounts are cut and lost                               | Critical | Reproduced, fixed in lab; +11 right on design set             | LabFixesTest                             |
| DC-010 | Missing field answered with the person’s name line (“bonus” gets “Employee Name: …”)    | Critical | Reproduced (h021, h023, h024, f060)                           | Lab sets                                 |
| DC-011 | A condition from another sentence is attached to an answer                              | High     | Reproduced (d074)                                             | Lab sets                                 |
| DC-012 | Similar label picked: minimum due gets total due; valid till gets valid from            | Critical | Reproduced (f033, f055)                                       | Lab sets                                 |
| DC-013 | Answerable question that names the field inexactly gets “not sure” (HRA, notice period) | Medium   | Reproduced                                                    | Lab sets                                 |

## DCI Native: research objective

The long-term goal is a dore-owned intelligence package, under 10 MB, in plain Kotlin, that makes ONNX Runtime, MiniLM and MobileBERT unnecessary in the APK. The teachers stay in the lab. It is a research target, adopted only where measurement shows it pays.

**Recommended order.** Micro first, then Lite with a static embedding table for retrieval, then a shared Native model only if the gap remains. Run 1 shows the biggest wins so far came from deterministic fixes (DC-009 alone was worth 11 answers), not from the model. Fix the deterministic layer first.

**Feasibility assessment, before any neural architecture:**

| Area              | Assessment                                                                                                                                                                                                                |
|-------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Training data     | Micro: hundreds of graded answers are enough. Lite and Native: tens of thousands of question–passage pairs, generated from look-alike documents and checked by a person. This is the main cost.                           |
| Licences          | MiniLM (Apache-2.0) and MobileBERT SQuAD v2 (MIT): outputs usable as labels. SQuAD (CC BY-SA 4.0) needs attribution and share-alike care. Qwen: check the exact model’s licence. MS MARCO is non-commercial, so avoid it. |
| Expected accuracy | Micro improves verification, not retrieval. A distilled 5–10 MB model usually keeps most of its teacher’s ranking quality on in-domain text. Span extraction is the hardest part to shrink.                               |
| Multilingual      | Keyword search and Micro cannot match a Telugu or Hindi question to an English document. This needs multilingual embeddings or a transliteration and translation step, so it is a separate track with its own sealed set. |
| Inference cost    | Micro and Lite cost microseconds to milliseconds in Kotlin. A transformer in pure Kotlin is feasible but slower than ONNX; measure it on a 2 GB phone.                                                                    |
| Maintainability   | A learned model needs a retraining pipeline, versioned weights and a frozen evaluation. Micro’s weights are a short readable list.                                                                                        |
| Storage           | Micro is under 1 KB to 1 MB. A static embedding table sized to dore’s vocabulary is likely 2–8 MB at 8-bit. Native is 5–10 MB. All are estimates until built.                                                             |

**Challenges to keep in view:**

- **Data separation.** The design set is now partly spent: features were tuned while looking at it. Every DCI version needs a sealed set that is written, frozen and scored once.

- **Scale.** Promotion decisions need 500 or more sealed questions; at 64, a difference of 2 answers is noise.

- **The candidate refactor comes before ranking.** The engine still returns one answer. Candidate recall and oracle accuracy, steps 4–5, need the router to emit every handler’s proposal without side effects.

- **Teacher labels are proposals.** Labels from Qwen, MiniLM or MobileBERT are checked by a person, and disagreements between teachers are kept as hard cases.

- **Continuous learning stays in the lab.** No on-phone training, no silent updates, and no user data without explicit permission.

## No-regression rules

Every change in this plan either improves something or removes something unused. None may break a feature that works today. A change ships only if it passes all of these gates; if any gate fails, it is reverted.

1.  **Feature inventory first.** Before any change, record what works today on 0.9.2: every screen and flow (Home, Read, Ask, Talk, My Space, Community, Publish, Profile, Settings, Sign-in, Answer review), voice, OCR, original viewer, folders and corrections. This list is the parity checklist.

2.  **Every existing test stays green.** That covers :engine:test (including all of accuracy.tsv, which now scores 123/124), the cloud tests, the Firebase rules tests and the Android emulator tours (ui-screenshots, conversation-tour, semantic-emulator).

3.  **No right answer turns wrong or missing.** Every question dore answers correctly today is frozen into a regression set. A change may turn a wrong answer into a right one or an honest “not sure”. It may never turn a right answer into anything else.

4.  **Same screens.** Screenshot tours are compared pixel by pixel against 0.9.2. Any difference must be intended and listed in the PR.

5.  **Removals are proven unused first.** Before deleting anything (the icon library, Firebase Analytics, a duplicate path), a code search and a build without it must show nothing depends on it. Firebase Analytics feeds the Firebase console dashboards, so it is removed only once Usage.kt shows the same events.

6.  **Size changes are behaviour-neutral.** The release build runs the same tours as the debug build before it is published. R8 rules are checked for reflection-based code (ONNX, ML Kit, Firebase, PDFBox).

7.  **Behaviour changes ship behind a switch.** Strict abstaining, evidence-based routing and the question bank each have an off switch and roll out to testers first.

8.  **One change per PR,** with the before and after scoreboard and size in its description, so any single change can be undone on its own.

## Roadmap

| Phase                   | What                                                                                                          | Exit gate                                                                 |
|-------------------------|---------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|
| 0\. Baseline            | Feature inventory, regression set frozen from today’s right answers, three unseen scoring sets, size baseline | Numbers recorded for 0.9.2                                                |
| 1\. Lighter build       | Release build with R8, drop the 2-icon library, WebP art                                                      | Every no-regression gate passes; about 30 MB                              |
| 2\. Trust               | Strict “no quote, no answer” and evidence-based routing, each behind a switch                                 | No right answer lost; wrong-answer rate down on all three sets            |
| 3\. Models              | Bundle or download MiniLM and MobileBERT, measure them against keyword-only                                   | Keep ONNX only if accuracy gain is clear; otherwise drop it (about 15 MB) |
| 4\. Supervisor          | Nightly grading, cause groups, fix PRs, weekly note                                                           | Runs for 2 weeks with useful PRs and no false alarms                      |
| 5\. Read once at upload | Question bank with verified quotes (needs approval)                                                           | Beats phase 3 on unseen sets with no regressions                          |
| 6\. Consolidate         | Merge the overlapping functions; retire handlers the bank covers                                              | Same scores with less code                                                |

## Decisions for Bru

1.  **Supervisor agent:** approve a scheduled CI job that uses Claude at development time only, on test documents and consented reports. Estimated cost: a few dollars a month.

2.  **Read once at upload:** approve the one consented cloud pass per file. This changes the “no generative AI” rule for upload only. It is already waiting in the ENGINE thread.

3.  **Testers on Play internal testing:** needed before App Check moves to enforce with release builds.

## Risks

| Risk                                                                                       | Mitigation                                                                                            |
|--------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------|
| R8 strips code that is loaded by reflection, and a feature fails only in the release build | Keep rules for ONNX, ML Kit, Firebase and PDFBox; run every tour on the release APK before publishing |
| Strict abstaining hides answers that were right                                            | Regression set of today’s right answers; off switch; tester rollout first                             |
| Supervisor fixes overfit its own questions                                                 | Fresh questions every run; three held-out sets; the owner approves every merge                        |
| Upload pass sends personal files to the cloud                                              | Opt-in per file, deleted right after, quotes checked against the file, DPDP review already done       |
| Removing Firebase Analytics loses console dashboards                                       | Remove only after Usage.kt shows the same events                                                      |
