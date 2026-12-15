# DoRe

DoRe is an Android app for reading and asking questions about your own material.
The application ID remains `app.smartconvo` to preserve existing libraries.
It answers typed questions about imported documents using local search, calculations and English templates.
The default edition has no internet permission. Both editions exclude app data from backups.

Swipe right from **DoRe** to **My Space** and choose **Add reading**. Open a reading and
tap **Ask about this reading**, or choose a source on Home. Tap a citation to check the original text.
New installations start in Personal. Use the library switch at the top to open Merchant.
Swipe left from Home for **Communities**. The [connected friends beta](docs/Beta-03.md) supports public readings, private publisher questions and optional analytics. Weather and scanning are unavailable. The HTML study in docs uses simulated data.
Chat history is held in memory. Imported text persists locally until replaced or removed.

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
| Reader | Deterministic lexical sentence reader behind a `SpanReader` interface (MiniLM / MobileBERT plug in here) |
| Evidence | Every value comes from an original span; citations open page / heading / cell / line range |
| Conversation | Last 10 turns, pronoun and "what about…" follow-ups, "I meant the controller" corrections, clarification replies, reset on library change |
| Math | Decimal arithmetic, per-period averages, percentages, age / tenure (completed years, phone's local date), calendar date addition, range and threshold checks |
| Responses | Outcomes: answered, calculated, clarification, missing, unsupported, conflicting; reviewed English templates |
| Identifiers | Exact-case display and copy; near matches (case, dash, O/0, I/1) are offered as candidates, never used silently |

## Not yet in this build

- MiniLM embeddings and the neural QA reader (needs model export, tokenizer verification and on-device benchmarks).
- SQLite FTS5 search path: FTS5 availability is probed, search currently uses the built-in BM25 index.
- Encryption at rest with Android Keystore.
- The 700-question benchmark and device measurements. Accuracy and latency figures are targets, not results.

## Layout

```
engine/   Pure Kotlin/JVM: extraction, library + quota, index, QA engine, math, templates (unit tested)
app/      Android app: Compose UI, PDFBox-Android, SQLite storage
```

## Build

```
./gradlew :engine:test          # runs without the Android SDK
./gradlew :app:assembleDebug    # needs an Android SDK (ANDROID_HOME or local.properties)
```

GitHub Actions builds the debug APK on pushes to main and claude/** branches and on pull requests and uploads it as the `smartconvo-debug-apk` artifact.
