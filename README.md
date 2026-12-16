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
| Retrieval | Exact identifier lookup, labeled field index (`Label: value`, 2-column and header tables), BM25 passages |
| Reader | Deterministic lexical sentence reader behind a `SpanReader` interface |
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

## No on-device models (0.9.3)

Since 0.9.3 the phone ships no ML models and no ONNX Runtime. MiniLM meaning search and the MobileBERT
answer reader were removed (about 85 MB of APK, plus their first-launch copies and `vectors.db`, which
0.9.3 deletes once on upgrade). Answers come from exact lookup, labeled fields, the table engine,
section and list reading, and computed calculations, each with a citation. Unusual wording is helped
by the cloud question interpreter (`/v1/interpret`), which receives only the redacted question.
The removed code is kept in git history before 0.9.3 and in the project's parked-components register.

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
