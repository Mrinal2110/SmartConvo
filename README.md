# SmartConvo

Offline conversational document assistant for Android (V1, Level 2 handoff). Import a manual,
policy or record, ask in your own words, and get a short answer with a source you can open.
Everything runs on the phone: the app has no INTERNET permission and is excluded from backups.

## What works in this build

| Area | Status |
| --- | --- |
| Modes | Merchant and Personal, each with its own explicit library |
| Import | PDF (text-bearing, via PDFBox-Android), DOCX (paragraphs, headings, table cells), TXT (UTF-8/UTF-16, asks for a UTF-8 copy otherwise) |
| Import errors | Specific reasons: encrypted, corrupt, unsupported, empty, over quota |
| Quota | 20 active documents, 10,000,000 UTF-8 bytes of extracted text, checked at commit under a lock |
| Revisions | Immutable per revision; a failed replacement keeps the old revision searchable |
| Scanned pages | Skipped pages are listed on the document and mentioned in "missing" answers |
| Retrieval | Exact identifier lookup, labeled field index (`Label: value`, 2-column and header tables), BM25 passages, plus on-device MiniLM meaning search fused with BM25 (see below) |
| Reader | Deterministic lexical sentence reader behind a `SpanReader` interface (MiniLM / MobileBERT plug in here) |
| Evidence | Every value comes from an original span; citations open page / heading / cell / line range |
| Conversation | Last 10 turns, pronoun and "what about…" follow-ups, "I meant the controller" corrections, clarification replies, reset on library change |
| Math | Decimal arithmetic, per-period averages, percentages, age / tenure (completed years, phone's local date), calendar date addition, range and threshold checks |
| Responses | Outcomes: answered, calculated, clarification, missing, unsupported, conflicting; reviewed English templates |
| Identifiers | Exact-case display and copy; spelled readback ("A, B, hyphen, zero…"); near matches (case, dash, O/0, I/1) are offered as candidates, never used silently |
| Voice | Android on-device speech recognition (editable transcript) and TextToSpeech |

## Not yet in this build

- SQLite FTS5 search path: FTS5 availability is probed and shown, search currently uses the built-in BM25 index.
- Encryption at rest with Android Keystore.
- sherpa-onnx speech packs, non-English language packs.
- The 700-question benchmark and device measurements. Accuracy and latency figures are targets, not results.

## Assumptions made in this build (please confirm)

These are choices the handoff left open. Each one is a small, local change if you decide otherwise.

- **Quota:** 10 MB means 10,000,000 UTF-8 bytes of extracted text, counted once per document (the handoff's proposed convention).
- **Duplicates:** importing the same file twice creates two documents; only Replace creates a new revision.
- **Subjects:** a heading, or a `Name:` field in a section, names the person or product the section is about.
- **Tables:** a 2-column table is read as label | value pairs; a table with 3 or more columns is read as a header row plus one record per row, keyed by the first column.
- **Age and tenure:** completed years between the source date and the phone's local date.
- **Averages:** only exact calendar ratios (year to month or quarter, month to year or quarter, day to week). Per-week and per-day averages of yearly amounts are refused, because 52 weeks and 365 days per year are not exact.
- **Dates:** numeric dates are read day-first or month-first only when one reading is impossible; otherwise the app asks.
- **Follow-ups:** an earlier subject is carried only when the question has a pronoun ("he", "it", "his") or a follow-up cue ("and…", "what about…").
- **Search:** the stock Android 14 emulator's SQLite has no FTS5, so the built-in BM25 index is the search path on every phone for now.

## Meaning search (MiniLM)

Questions worded differently from the document ("how do I clean it?" for "Wipe the body with a damp
cloth") are matched by meaning, fully on the phone:

- **Model:** `sentence-transformers/all-MiniLM-L6-v2`, int8 ONNX (`model_qint8_arm64.onnx`, ~23 MB,
  Apache 2.0), run with ONNX Runtime for Android (MIT). Bundled in the APK at build time by
  `scripts/fetch-minilm.sh` (pinned revision + SHA-256). Nothing is downloaded at runtime and the app
  still has no INTERNET permission (CI checks the APK).
- **Tokenizer:** BERT uncased WordPiece in Kotlin, checked on CI against the Hugging Face tokenizer
  (identical ids), and the Kotlin embeddings against Python ONNX Runtime and the fp32 model.
- **Answer path:** exact identifiers and labeled fields first, as before. For prose, BM25 hits and
  MiniLM neighbours are merged by reciprocal rank fusion, overlapping passages are removed and a
  shortlist of 8 goes to the reader. The lexical reader runs first; only when it abstains does the
  semantic reader pick the source sentence closest in meaning, and only above a similarity threshold
  calibrated on paraphrase and unrelated-question sets (`ParaphraseSearchTest`). Answers are still
  quoted from the original span with a citation.
- **Vectors:** stored per passage revision in their own database (`vectors.db`), apart from the
  text; only new revisions are embedded on import, and vectors of deleted or replaced revisions are
  dropped. Indexing runs in the background; keyword search answers meanwhile.
- **Low-memory fallback:** phones flagged low-RAM or with 2 GB RAM or less, 32-bit-only phones (ONNX Runtime is bundled for arm64 and x86_64 only), builds without the model,
  or any model error use exact + keyword search only, with the same evidence checks. The Documents
  screen shows which mode is active.

```
scripts/fetch-minilm.sh                      # model + vocab into models/minilm (git-ignored)
./gradlew :engine:test                       # model tests run when the files are present
```

## Answer reader (MobileBERT)

For prose questions ("how much is a day pass?", "how big was his team?") the app picks the exact
answer words inside the best passages, fully on the phone and without generating text:

- **Model:** `csarron/mobilebert-uncased-squad-v2` (MIT), int8 ONNX export by `onnx-community`
  (`onnx/model_int8.onnx`, 26.9 MB). Bundled at build time by `scripts/fetch-mobilebert.sh`
  (pinned revision + SHA-256 in `scripts/mobilebert.sha256`); nothing is downloaded at runtime.
- **Path:** exact identifiers, labeled fields, calculations, dated entries and whole-document
  questions are answered first, as before. Prose questions go to keyword + MiniLM search; MobileBERT
  reads the top 4 passages (320-token windows) and returns a span of the source with the sentence around
  it. SQuAD 2.0 lets it abstain; below its confidence thresholds the sentence readers answer or the app
  says it couldn't find an answer.
- **Phones:** loaded only with meaning search on and at least ~3 GB RAM; otherwise the sentence readers answer.
- **Checks:** `MobileBertReaderTest` compares answers with the Hugging Face tokenizer + Python ONNX
  Runtime, calibrates the abstain thresholds and prints size, load time, latency and memory;
  `ScreenshotQuestionsWithModelsTest` runs every question from the phone screenshots with all models on.

```
scripts/fetch-mobilebert.sh                  # model + vocab into models/mobilebert (git-ignored)
```

## Layout

```
engine/   Pure Kotlin/JVM: extraction, library + quota, index, QA engine, math, templates (unit tested)
app/      Android app: Compose UI, PDFBox-Android, SQLite storage, voice
```

## Build

```
./gradlew :engine:test          # runs without the Android SDK
./gradlew :app:assembleDebug    # needs an Android SDK (ANDROID_HOME or local.properties)
```

The APK that people install is the signed Community build with Google sign-in, published by the "Communities app build" workflow as a pre-release named after `design/version.json` (for example `dore beta 0.8.0`). The offline build without sign-in exists only for the emulator tests and is never uploaded.
