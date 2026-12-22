# dore 0.9.0 learning analytics

Dec 16, 2026 · @Bru · Proposal for Bru's approval before building

## Goal

By version 1 we need to know, for every kind of document people bring, how often dore understands it and answers correctly, and where it fails. To learn that, the app records **what it understood**: types, counts, yes/no flags, scores and outcomes. It never records the file, its text, its name, or any value read from it (no amounts, names or numbers). Nobody sees this in the app. It shows only on our admin page.

## What gets recorded

### Sent with every event

- install: a random id made for analytics only. It is not the account or the device.

- app_version and engine_version, so we can compare builds.

- platform: android, ios or windows.

- search: keyword or semantic. Shows whether the models were present.

- ui_lang and voice_lang.

- at: when it happened.

### 1. doc_understood (on each import and re-read)

| Field                                          | Example                                                                  | Why we want it                               |
|------------------------------------------------|--------------------------------------------------------------------------|----------------------------------------------|
| doc_id                                         | random per-doc token, not the file name                                  | links later answers to this doc              |
| doc_type, type_score, type_runner_up           | statement, 0.82, invoice                                                 | which types we misread or can't tell apart   |
| format, size_band                              | pdf, 1–5 MB                                                              | which formats fail                           |
| source                                         | picker / share / open_with / folder / camera                             | which way people bring files                 |
| pages, blank_pages                             | 6, 0                                                                     |                                              |
| extraction, ocr_quality                        | text / ocr / mixed, 0.71                                                 | how much scanned paper hurts us              |
| scripts, lang                                  | Latn+Deva, hi-en                                                         | Indic and mixed-language coverage            |
| tables, table_rows_band                        | 2, 20–50                                                                 |                                              |
| fields_found                                   | holder ✓, address ✗, phone ✓, account ✓, period ✓, total ✗ (yes/no only) | which expected fields we miss, by type       |
| summary_built, sections, dated_events, amounts | yes, 5, 14, 37 (counts only)                                             | whether the doc summary and map really exist |
| currency                                       | INR                                                                      |                                              |
| failed                                         | password / corrupt / empty / unsupported, or none                        | imports that never worked                    |
| time_ms                                        | 2400                                                                     | speed on real phones                         |

### 2. answer_outcome (each question)

| Field                                   | Example                                          | Why we want it                                  |
|-----------------------------------------|--------------------------------------------------|-------------------------------------------------|
| answer_id                               | random                                           | links feedback and rephrases                    |
| scope, docs_in_scope, doc_types         | doc / stack / everything, 3, \[statement\]       |                                                 |
| intent, intent_score, runner_up, margin | closing_balance, 0.74, balance, 0.06             | close calls show where wording confuses us      |
| expected_type                           | amount / date / name / id / text                 |                                                 |
| route                                   | profile / field / table / text / semantic        | which part of the engine answered               |
| checks                                  | type ✓, source ✓, range ✓, consistency ✗         | which safety check catches what                 |
| confidence                              | sure / unsure / missing                          |                                                 |
| outcome                                 | answered / asked_to_choose / not_found / blocked | **the main number: not-found rate by doc type** |
| follow_up                               | yes/no                                           | memory between questions                        |
| input                                   | typed / dictated / talk                          |                                                 |
| question_template                       | "what is my closing balance for \<month\>"       | real phrasings we don't understand yet          |
| latency_ms                              | 180                                              |                                                 |

How question_template stays private: numbers, names, emails, phones, IDs and links become tokens on the phone, and again on the server. Then any word that isn't in dore's own vocabulary becomes \<w\>. This also covers names written in Hindi or Telugu, which can't be spotted by capital letters. Hinglish words in the vocabulary are kept.

### 3. user_feedback

answer_id, kind (mistake / report / copied / opened_source), reason (wrong value / wrong place / not what I asked / other). The full "Did I make a mistake?" report keeps working as it does today, because there the person chooses to send it.

### 4. session signals

- rephrased: the person asked again within 60 seconds after a miss or a mistake report. We keep both templates and whether the second try worked. This is the best data we get for new phrasings.

- abandoned: the person left without reading the answer or the source.

- source_opened and listened: signs the answer was useful.

## What we learn from it (admin page)

- Not-found and mistake rate by document type, and by build.

- The fields we miss most for each document type, for example "address missing in 40% of statements".

- The top failing question templates. These become new test cases and paraphrases for the engine.

- How OCR quality and script affect answers, which tells us where Indic and scanned-paper work pays off.

- Close intent calls, which tell us where wording needs tuning.

- Import failures by format and source.

## Consent and safety

- In the beta, the setup screen says it's a test build and that dore records what it understood, never the files. Continuing counts as agreement. The Settings switch "Help improve dore" stays, so anyone can turn it off.

- Before public launch, one flag turns it back to off until the person opts in. The same goes for Cloud being preselected.

- Records are deleted automatically after 90 days. They're stored by install id, not account, and deleting the account also deletes its install's records.

- The server accepts only known event names and known values. Anything else is rejected.

## How it's built

- **App:** events are queued and sent in batches the same way usage stats are today. They're sent after a question or import finishes, never while it is being answered.

- **Engine:** two small read-only reports: what was understood about a doc, and how an answer was reached. No answer logic changes.

- **Backend:** a new POST /me/learn endpoint and learning collection, with a 90-day TTL. The server repeats the scrub. Admin page: a new Learning tab.

- **iOS and Windows:** they follow the same contract in design/learning.json.

Cloud deploy waits for your go-ahead, as before. Until then events stay queued on the phone.
