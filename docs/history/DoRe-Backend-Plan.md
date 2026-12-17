# DoRe backend design and approval plan

14 December 2026 · Proposal for review · No implementation authorized

## Decision requested

Approve **Phase 1 only**, a local correctness and conversation update. Keep the existing Kotlin engine and SQLite data. Defer data migration, paid services, publishing, and cloud work to separate decisions. The goal is to stop DoRe from making a confident claim when it cannot establish that the evidence belongs together.

## Why start here?

In a local reproduction, a fridge warranty stated “36 calendar months after purchase” without a date. DoRe correctly declined to calculate. Adding an unrelated laptop receipt dated 15 January 2024 changed the answer to 15 January 2027. Both citations were real. Neither established that the laptop purchase started the fridge warranty.

The existing reports show 18 passing engine tests. They cover useful cases, including a warranty with its own purchase date. They do not establish real-world accuracy or Android performance. No new test run is claimed for this planning document.

| Finding in this workspace | Impact | Proposed response |
|---|---|---|
| [Expiry and other calculation paths](../engine/src/main/kotlin/app/smartconvo/engine/qa/AnswerEngine.kt) can select the first candidate | Import order can decide a result | Require a unique, compatible set of inputs |
| [Conversation state](../engine/src/main/kotlin/app/smartconvo/engine/qa/Conversation.kt) treats identical names across sources as one entity | People with the same name can share facts | Preserve distinct identities until a connection is verified |
| [AppViewModel](../app/src/main/java/app/smartconvo/ui/AppViewModel.kt) dispatches questions independently and returns results by list position | Fast follow-ups or resets can race | Queue by conversation and correlate by ID |
| [Library](../engine/src/main/kotlin/app/smartconvo/engine/library/Library.kt) loads all revisions in use and rebuilds its index after changes | Startup and memory risks on budget phones | Measure, then persist and update only affected index entries |
| [SQLite store](../app/src/main/java/app/smartconvo/data/SqliteLibraryStore.kt) retains extracted text, without dedicated app encryption or original files | Private text needs protection. Exact original-page viewing may require reimport | Design encrypted storage and a verified migration before personal beta |

## Architecture

Keep the Kotlin engine independent of Android and cloud services. Each environment supplies its own authorized sources, index and storage. Share code and test fixtures. Never share personal data between environments.

```text
MY SPACE                                           COMMUNITIES
Android app, no account required                    Signed-in publisher or authorized reader
       |                                                   |
Private local repository                            Community API and membership checks
       |                                                   |
Local extraction and index                          Versioned publication and search index
       |                                                   |
Kotlin answer engine on phone                       Same Kotlin rules on server
       |                                                   |
Private answer and evidence                         Answer and publication evidence
```

Home can display followed updates from Communities. Opening an update selects that publication explicitly. My Space content, queries, filenames and derived indexes never enter the community API, analytics, logs or crash payloads. When a personal file exceeds a limit, offer guidance. Publishing starts with an independent selection and audience confirmation.

## Phase 1 · Evidence and conversation integrity

### What the reader experiences

- Opening a book selects the entire book. Reading position helps interpret “here” and never silently restricts a question about another chapter.
- In the current app, provide a small source selector in Ask. With one item, select it. With several, let the reader choose an item or search the current library explicitly. Preserve the typed question while choosing. Keep the two existing libraries separate until migration is approved.
- In a library search, allow separately cited facts from several items. In this phase, a calculation must use one revision and one unambiguous record. A combined PDF with multiple products still has multiple records.
- If multiple records fit, ask which one. If a required fact is absent, say which fact is missing. If sources disagree about the same record, show the disagreement. If extraction was incomplete, disclose the limitation when relevant.
- For the fridge example, say “The warranty lasts 36 months. I couldn’t find a purchase date for the fridge.” Show the warranty citation. Do not show a guessed expiry.

### Proposed internal design

| Object | Responsibility |
|---|---|
| Question request | Conversation ID, turn ID, selected source IDs and revisions, library generation, question and optional reading position |
| Scoped search | Filter the authorized source set before subject resolution, identifier lookup, ranking, clarification, follow-ups and calculations |
| Evidence fact | Source revision, block and text span, record identity, field, original value, normalized units, relevant period and conditions |
| Calculation candidate | Operation and typed evidence inputs. Preserve exact identifiers and original values |
| Decision | Answer, calculate, clarify, report conflict, report missing evidence or decline unsupported operation. Keep an internal reason for tests |

A record means a row, an explicitly identified subject section, or an unambiguous single-subject source. A shared name, proximity or matching unit alone is insufficient. Where the current extractor cannot establish the record, ask or decline. Expect some lost answer coverage and measure it.

1. Write the failing refrigerator/laptop fixture and a positive control before changing logic.
2. Add scoped lookup to the index and pass a stable revision snapshot to every answer path. Keep search ranking separate from permission to use a fact.
3. Check subject, field, record, units, dates and conflicting alternatives before computing. Cover expiry, age, tenure, percentages, averages and ranges. Verify that cited spans still match the values used. Preserve conditions in extracted passages. For unsupported reasoning, show the relevant passage without inferring a conclusion.
4. Serialize questions within a conversation. Resolve a follow-up against the preceding completed turn. On reset, source change, replacement or deletion, invalidate stale work and context. Check identity and generation before updating the UI. Never attach a late result to a reused list position.
5. Run the engine suite, Android build and focused UI tests. Return the diff, actual outcomes and any loss of supported answers for review. No release or deployment.

### Acceptance cases

| Scenario | Required behavior |
|---|---|
| Fridge warranty plus laptop receipt, either import order | No expiry. Explain the missing matching purchase date |
| One product with 36 calendar months from 15 January 2024 | 15 January 2027, two valid source spans and checkable arithmetic |
| Two products in one PDF, date available only for the other product | No cross-product calculation |
| Two people named Ravi with different employee IDs | Clarify identity before using either person’s date |
| Same record has two incompatible dates | Surface the conflict. Never pick the first |
| Ask about chapter 12 while reading chapter 4 | Search the whole selected book |
| Identifier exists only outside selected source | No leaked value, name, match suggestion or citation |
| Rapid follow-up, reset, source switch or deletion during an answer | Ordered results, no stale answer or context reuse |
| Missing pages or ambiguous date | Report what could not be verified without asserting absence |
| Reordered imports and renamed files | Decisions remain unchanged when the evidence is unchanged |

**Exit gate** — All agreed regression fixtures and positive controls pass. Zero out-of-scope disclosures or unsupported calculations in this suite. Report correct answers, wrong answers, clarifications and declines separately. Passing this gate does not certify accuracy on unseen material.

## Subsequent phases · Separate approvals

### 2. Private storage and budget-phone performance

- Introduce DoRe Document v1 with stable source and version IDs, ordered blocks, page locations, optional original coordinates, table and record boundaries, language, extraction status and warnings. Mark unavailable coordinates explicitly.
- Protect originals, derived text, indexes, saved facts and history with encrypted local storage and device-protected keys. Plan recovery and deletion behavior. Keep backups excluded. Do not promise recovery of original files the existing database never saved.
- Retire Merchant and Personal selection only after a tested migration. Preserve both libraries as distinct private collections, retain provenance, handle combined quotas without discarding data and avoid silently merging duplicate names.
- Copy into a staged store. Validate counts, content hashes, citation resolution and reopening before cutover. Simulate interruption, low disk and failed verification. Recover the previous working store on failure. Plan removal of obsolete plaintext after verified cutover.
- Replace full rebuilds with persistent per-revision indexing. Keep a fallback for devices without FTS5. Bound concurrent imports and resume interrupted background jobs.
- Benchmark cold open, peak memory, first searchable page, median and 95th percentile question time, storage and battery on representative budget phones. Compare one file, a near-quota library and mixed scans. Set performance limits from measurements before raising quotas.

### 3. Reading and understanding

Add camera capture, local OCR, table reconstruction and progressive coverage. Expose technical details on demand. Generate Sense from the same verified facts used in Chat. Add Stacks as explicit source sets. Permit cross-source calculations only after testing explicit relationships such as a shared unique product identifier and compatible dates. Continue to decline ambiguous joins.

Evaluate English, Hindi, Telugu, Hinglish and Romanized Telugu separately. Preserve original evidence. Default to installed offline voices for Listen. If no compatible offline voice exists, offer setup or continue reading silently. No cloning, external narration service or token dependency.

Build a held-out collection of permissioned, representative materials. Track wrong answers among answered questions alongside coverage, citation correctness, unanswerable cases and performance by language and source type. Do not use personal customer files as test fixtures without permission.

### 4. Communities and cloud

Start with one Kotlin API, a background worker, PostgreSQL, object storage and a notification adapter. Provider choices and spending limits remain open. No external generative model in the question path.

- Anyone can create a community. Support public, approval-based and invite-only access. Verify permissions for each request, file download, search, cached answer, discussion and subscription. Recheck membership before sending restricted notifications.
- Publisher selects material and audience. Stage upload, validate, enqueue processing by publication version, extract, index, verify and publish atomically. Retry safely. Notify followers once after readiness. Failed updates leave the last published version available.
- Anchor discussion to publication version and passage. Keep private Ask separate. Posting requires explicit action. Group similar questions for administrators with manual split and merge. Notify subscribers to the answered question. Label publisher responses separately from original evidence.
- Publish searchable content once per version. Server search receives the community question, so disclose processing and minimize retention. Do not send chat history to publishers. Avoid caching private questions. Budget for storage, CPU, downloads and abuse controls. Set limits before opening public uploads.
- Test access revocation, restricted content in notifications, interrupted processing, duplicate jobs, stale version links, deletion and cost per publication before a pilot.

## Scope of a yes

A yes to this proposal starts Phase 1 in the local workspace only. It includes the minimal source selector, Kotlin changes and tests. It excludes a Home redesign, library migration, cloud accounts, infrastructure charges, publishing, production deployment and changes to voice support. Later phases remain proposals.
