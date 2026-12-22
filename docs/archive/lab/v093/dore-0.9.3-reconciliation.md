# DORE 0.9.3: architecture checked against the real 0.9.2 code

Status: this is for **architecture approval only**. No code has been changed, nothing has been committed, and nothing has been deployed. Everything below was checked against the 0.9.2 source (commit 48b52da) and the cloud folder.

## 0. Facts that change the plan

1. **The phone does not call the question-answering cloud today.** The backend already has `/v1/expand`, `/v1/research`, `/v1/read`, `/v1/verify`, `/v1/solve`, `/v1/simplify`, `/v1/recover`, `/v1/knowledge`, `/v1/signal` and `/v1/packs/latest/{name}` (in `cloud/smartcloud/app.py`). However, no Kotlin code in `app/` or `engine/` calls them. The app's only network client is `communities/Api.kt`, which serves Communities and usage. So 0.9.3 is the first time these routes are wired up, and no 0.9.2 phone depends on them. That makes changing them low risk.
2. **Several existing routes take document content.** `/v1/research`, `/v1/read`, `/v1/verify` and `/v1/simplify` require `consent("document")`, and `/v1/recover` accepts an uploaded file. This conflicts with "no document contents to the cloud". My recommendation is to keep these routes, since we remove nothing, but have the 0.9.3 app send only question-side data. `/v1/recover` (cloud OCR of a file) should stay available only through its existing explicit consent, or be decided separately by you.
3. **Learning and packs already exist.** `learn.py` (119 lines), `packs.py` (167 lines, Ed25519-signed and gated on approval) and `signals.py` (SQLite or Firestore, with a TTL) are already in place. The pack format matches `engine/src/main/resources/knowledge/` (synonyms, concepts, answer types, recovery…). This plan extends them. It does not replace them.
4. **There is no PostgreSQL, worker or queue.** Storage is Firestore on Cloud Run, plus SQLite locally. I recommend keeping Firestore and adding a Cloud Run Job (or Cloud Scheduler) for training and evaluation, instead of adding PostgreSQL.
5. **The Android ONNX footprint** is `onnxruntime-android` 1.32.0 plus `models/minilm` and `models/mobilebert`, packaged by a `modelFiles` task in `app/build.gradle.kts`. OCR on the phone uses ML Kit, not ONNX.
6. **Archive.zip is Pleias-OCR.** It is MIT licensed, with a 28M-parameter modular OCR system and 110 MB of FP32 ONNX in total. The Latin core (det + orient + rec_base) is about 15 MB. It needs ONNX Runtime on the phone, so it pulls against the goal of removing ONNX. It also can't run in the cloud without uploading documents. I recommend benchmarking it in the lab against ML Kit on our scanned fixtures before deciding anything. It is not in 0.9.3 scope.
7. **MiniLM is ready in the lab.** I converted it to ONNX, and it matches the PyTorch model (max difference 1.5e-7). It can serve on the server. MobileBERT still has no weights.

## 1. Existing files and functions that will change

| Area | File | Change |
|---|---|---|
| Text parsing | `engine/.../index/Text.kt` | DC-009 abbreviations, DC-014 numbered steps (lab-verified) |
| Numbers | `engine/.../math/Values.kt` | DC-001 exact numeric match, en-IN grouping |
| Checks | `engine/.../qa/AnswerChecks.kt` | DC-001, DC-010 field presence |
| Engine | `engine/.../qa/AnswerEngine.kt` | DC-002 scope, DC-005 frozen state, table route, DCI moves to observe-only, plan entry point |
| Conversation | `engine/.../qa/Conversation.kt` | Snapshot and commit only valid context (DC-004/005) |
| Phrasing | `engine/.../qa/Phrases.kt` | DC-012 qualifiers, DC-021 grounded refusals |
| Structure | `engine/.../structure/StructureQuestions.kt` | Route to section answers before lists |
| Excel | `engine/.../extract/OfficeReaders.kt` | DC-022 namespaced xlsx (`scanLocal`) |
| Import | `engine/.../extract/Importer.kt` | Route .csv/.tsv to a CSV reader |
| App | `app/.../ui/AppViewModel.kt` | Call the cloud client concurrently. A late reply is dropped |
| Build | `app/build.gradle.kts` | Standard and Reference flavours (ONNX in or out) |
| Cloud | `cloud/smartcloud/app.py` | Add `/v1/interpret` and `/v1/packs/manifest` |
| Cloud | `expand.py`, `solve.py`, `verify.py` | Called from interpret, so planning reuses them |
| Cloud | `learn.py`, `packs.py`, `signals.py` | New signal fields (plan id, outcome). New pack files (patterns, plan aliases) |

## 2. Reused as-is

AnswerChecks, Evidence, Recovery, DocumentLayout, Values, Calculator, HolderProfile, Field, resolveEntity, routing, indexing, ML Kit OCR, the Firebase Auth/App Check/Analytics stack, `require_app`, `consent()`, rate-limit tiers (`light`/`heavy`), `privacy.py`, the pack signing keys and the signals store.

## 3. New files genuinely required

Android (engine module, pure JVM, testable):
- `structure/Sections.kt`: section and list reconstruction (DC-015, lab-verified)
- `table/TableEngine.kt`: deterministic table operations (DC-023, lab-verified)
- `extract/CsvReader.kt`
- `plan/QuestionPlan.kt`, `plan/PlanValidator.kt`, `plan/LocalPlanExecutor.kt`, `plan/LocalPlanner.kt`. The rule planner on the phone writes the same plan format as the cloud.
- `plan/Redactor.kt`: placeholders such as [AMOUNT_1] and [NAME_1], mapped back on the phone

Android (app module):
- `cloud/CloudClient.kt` (reuses Api.kt's HTTP, auth and App Check code)
- `cloud/CloudPolicy.kt`, `cloud/PackManager.kt`
- `OutcomeReporter` (extends the existing usage queue in `Usage.kt`)

Cloud:
- `interpret.py`: intent, fields, conditions and aliases, built on expand.py and MiniLM
- `models/minilm.py`: ONNX Runtime CPU session, one per instance

So the plan's eight files become five engine files and three app files. A separate `QuestionRequest` file isn't needed, because it is a data class inside `CloudClient`.

## 4. Android dependencies

| Dependency | Standard | Reference |
|---|---|---|
| onnxruntime-android | Removed | Kept |
| MiniLM model | Removed (served from the cloud) | Kept |
| MobileBERT model | Removed | Kept |
| ML Kit text recognition | Kept | Kept |
| pdfbox-android, Firebase, Compose | Kept | Kept |

Removal from Standard goes ahead only if the comparison shows no loss on the offline benchmark. Before that, we need to check what `semantic/MeaningSearch.kt` and `AnswerReader.kt` do without ONNX: they need a keyword fallback, and the fallback must be measured.

## 5. Backend routes and storage

- **New:** `POST /v1/interpret` (returns plan + search terms + required checks in one response), `GET /v1/packs/manifest`
- **Reused:** `/v1/signal` (new optional fields), `/v1/packs/latest/{name}`
- **Unchanged and kept:** every other route, including the document-consent ones
- **Storage:** Firestore collections `signals` (existing), `interpret_cache` (generic question patterns only, TTL) and `pack_candidates`. No new database.

## 6. Contracts

The request and response follow your example, with three additions:
- `plan_id` and `ttl_ms`, so the phone can drop late replies
- `supported_operations` versioning, so the server only plans operations the phone can run
- A placeholder map that never leaves the phone

The phone rejects any plan with an unknown operation, field type or schema version, and then falls back to the local planner. The cloud sends no code and no SQL.

## 7. Capacity and infrastructure

The existing Cloud Run service (FastAPI, Docker) is enough to start:
- One MiniLM session per instance, which uses about 90 MB of RAM.
- 1 vCPU and 1–2 GB of memory.
- MiniLM on a CPU takes a few milliseconds per short question (to be measured).
- The interpret route uses the `light` rate tier, with a bounded in-memory cache.
- Training and evaluation run as a scheduled Cloud Run Job.

No GPU is needed.

## 8. Privacy and security

- The cloud receives only the redacted question and the app version. It never receives documents, extracted text, embeddings or hashes.
- Placeholders are restored only on the phone.
- Firebase App Check plus `require_app` stay on every route.
- Signals stay scrubbed. Packs are signed, verified on the phone before use, and kept with the last good version for rollback.
- Questions go to the cloud only with the existing `consent("question")`.
- Deleting a document deletes its derived data on the phone. Nothing exists on the server to delete.

## 9. Compatibility with 0.9.2

0.9.2 phones never call the Q&A routes, so new and changed routes can't break them. Existing route shapes stay unchanged. Packs stay schema-compatible: 0.9.2 ignores files it doesn't know.

## 10. Rollback

- **App:** 0.9.2 stays the stable release. 0.9.3 goes through a staged rollout, with a server-side flag to switch cloud interpretation off.
- **Cloud:** Cloud Run revisions can be reverted in one step.
- **Packs:** the phone keeps the previous verified pack, and the manifest can pin it.

## 11. Implementation sequence (each step waits for its own approval)

1. Bring in the lab-verified local fixes (DC-001/002/005/009/012/014/015/022, the table engine, CSV), each with the lab's regression tests.
2. Question plan, validator, local planner and executor (offline first).
3. Cloud `/v1/interpret` with MiniLM, then the app's CloudClient and policy, against staging.
4. Outcome signals and the packs manifest.
5. Standard and Reference builds, and the comparison on the 500 regression set, the expansion corpus and the follow-up questions.
6. Tests on a device, the network and load, then a release candidate for your review.

## 12. Cloud cost (estimate, not yet measured)

MiniLM interpretation on CPU should cost very little per question. At early volumes (thousands of questions a day), I expect Cloud Run to stay within or near its free tier. A minimum of one warm instance, to avoid cold starts, would be the main fixed cost. I'll measure real latency and memory on staging before giving a firm figure.

## Approvals needed, kept separate

1. Architecture: this document.
2. Code changes: per step in section 11, starting on a git branch.
3. Deployment: staging first, then production.
