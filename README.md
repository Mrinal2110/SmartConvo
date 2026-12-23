# dore

**Your files and hashtags, on your phone.** dore is an Android app that keeps your PDFs, Office files, spreadsheets,
slides, books, scans and notes in one place, lets you read them or listen to them, tag them, and follow posts by
hashtag on Home. No generative AI is used, on the phone or in the cloud.

**Continuing the work? Read [START-HERE.md](START-HERE.md) first.**

Current version: **0.9.95** (beta), in progress.

**Answering questions about files is parked.** The full 0.9.94 app with chat, Spotlight and the answering engine is on
the branch `parked/question-answering`; `PARKED-QUESTION-ANSWERING.md` there says what it holds and how to bring it
back. The unfinished answering work is on the other `parked/qa-*` branches.

## How it works

| | On the phone | In dore cloud |
|---|---|---|
| Your documents | Imported, read and stored encrypted. They leave the phone only when you post them | Only what you post |
| Reading | PDF, DOCX, XLSX, PPTX, ODT/ODS/ODP, EPUB, RTF, DOC/XLS/PPT, TXT, CSV/TSV; OCR for scans (ML Kit, offline) | None |
| My Space | Files, tags, short names, search, reader, Listen, bookmarks | None |
| Home and Community (build flag) | Posts by hashtag, publishers, comments and questions to people | Accounts, feeds, notes and moderation (Firebase) |

The server and the console still have their answering parts (`/v1/interpret`, packs, answer reports, the "readers may
ask" setting). Nothing in this version of the app uses them.

## Repository

| Path | What it is |
|---|---|
| `engine/` | Pure Kotlin/JVM engine: reads files into text, tables and pages, and prepares text for Listen. Tests run on any JVM |
| `app/` | Android app (Jetpack Compose). `src/communitiesOn` holds Communities; `src/communitiesOff` holds no-op stubs |
| `cloud/` | Python FastAPI service (`smartcloud/`), Firebase rules, deploy scripts, packs, tests. See `cloud/README.md` |
| `testdata/` | Made-up look-alike documents. Real user documents are never committed |
| `design/` | Brand, tokens and `version.json` (one version for every dore app) |
| `docs/HANDOFF.md` | Full handoff: build, cloud setup, CI, product rules |

## Build and test

You need JDK 17 and the Android SDK (compileSdk 36, minSdk 26). The engine needs no SDK.

```
./gradlew :engine:test                                   # engine tests
./gradlew :app:assembleDebug                             # offline build (emulator tests only)
./gradlew :app:assembleDebug -Pdore.communities=true \
   -Pdore.apiUrl=<cloud URL>                             # the build people install
cd cloud && pip install -r requirements-dev.txt && python -m pytest -q tests
```

Phones are arm64 only; emulator builds pass `-Psmartconvo.abis=x86_64`. The signed Community build is
published by the "Communities app build" workflow. The cloud deploys to Cloud Run (`dore-api`, Firebase
project `dore-2b071`) from `dore/beta` through `deploy-cloud.yml`. See `docs/HANDOFF.md` for secrets,
signing and the one-time GCP setup.

## Product rules

- No generative AI and no GPU.
- Documents and their text stay on the phone unless the person posts them.
- Firebase Analytics and dore's own usage analytics are kept. No training on private documents.
- Free tiers and scale-to-zero. No paid AI APIs.
