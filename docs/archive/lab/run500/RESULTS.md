# DORE 500: first run (16 Dec 2026)

**Arms.** A is the original 0.9.2. B is the lab engine after slices 1 and 2. D is B plus DCI Micro v1 (threshold 0.53). All three ran in keyword mode, on the JVM in a cloud container rather than a phone, with learning and remote helpers off. Configuration hashes are in FROZEN.txt. The raw outputs were saved and checksummed (RAW.SHA256) before the answer key was opened.

**Untested.** C (candidate generation plus deterministic selection) doesn't exist as a separate layer yet. E (plus MiniLM and MobileBERT) couldn't run because the model download host is blocked from this lab. No results were simulated.

**Grading.** Claude graded by ID against the key. 230 answers were judged by hand and the rest by rubric matching, with spot checks. This was not blind, and there was one reviewer, not independent adjudication. The grading uncertainty has not been measured; it needs a second reviewer.

| Metric | A (0.9.2) | B (lab) | D (B + DCI Micro) |
|---|---|---|---|
| Strict success (3 correct verdicts / 500) | 160 (32.0%) | 168 (33.6%) | 84 (16.8%) |
| Correct answers / 435 | 131 | 139 | 47 |
| Successful clarifications / 25 | 1 | 1 | 1 |
| Successful declines / 40 | 28 | 28 | 36 |
| Factual answers that were wrong (wrong / all ANSWERED) | 115 / 246 (46.7%) | 111 / 250 (44.4%) | 24 / 71 (33.8%) |
| Failed to clarify (said "not found" or clarified wrongly) | 13 | 13 | 19 |
| Missed (unnecessary refusal or clarification) | 182 | 178 | 343 |
| Errors (import failure) | 30 | 30 | 30 |
| p50 / p95 latency | 2.4 / 6.3 ms | 2.7 / 7.1 ms | 3.1 / 6.8 ms |

**A → B transitions.** 8 went wrong → correct. 5 went missed → wrong (spreadsheet questions now attempted but answered incorrectly). 1 went wrong → missed. 0 correct answers regressed.

**B → D.** DCI Micro turned 92 correct answers and 73 wrong ones into refusals. It did raise factual precision (55.6% → 66.2% correct among answers), but at the cost of 92 correct answers, **so v1 is not fit as a veto; keep it in observation mode only.** Its threshold was tuned to the lab's own documents.

## Main findings, by earliest failure stage
1. **Import (30 errors).** All three .xlsx files fail to import in both engines ("no readable text"). Logged as DC-022.
2. **Spreadsheets: 1/65 (A) and 7/65 (B).** The CSV reader and table engine help, but they don't yet handle two conditions at once, derived values (empty seats, parts per hour, percentages), or "that one" follow-ups. They also ask a "which East or West?" clarification instead of computing. Logged as DC-023.
3. **Rank / candidate.** Most wrong prose answers are the neighbouring sentence from the right passage (for example Tuesday instead of Wednesday). The rest are half of a two-part answer, or no arithmetic on stated figures (24 cm, 60%, 7 visits).
4. **178 missed.** Cause not yet established per question: paraphrase accounts for 46 by question type, but whether retrieval, interpretation, candidate construction or verification failed needs the diagnostic trace. This is the same weakness the follow-up set showed.
5. **Conversation.** Follow-ups such as "Elaborate", "Simplify it" and "that one" mostly fail.


## Corrections (16 Dec, after owner review)
- A spreadsheets: 1/65, not 2/65.
- The earlier 47-49% 'wrong' rate mixed factual errors with 13 failed clarifications; factual precision is shown separately above.
- DCI Micro raised precision; the earlier statement that it gave no gain was wrong.
- DC-022 root cause confirmed: namespace-prefixed XML (x:row, x:c). Fixed in the lab, verified on an independent fixture, all 234 tests pass. The 500 has not been re-run.
