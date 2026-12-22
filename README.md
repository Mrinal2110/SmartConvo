# dore

**Ask your own documents, on your phone.** dore is an Android app that reads your PDFs, Office files,
spreadsheets, slides, scans and notes, and answers questions about them in chat or by voice. Every
answer is taken from your document or computed from values in it, and cites where it came from.
No generative AI is used, on the phone or in the cloud.

Current version: **0.9.94** (beta). Earlier versions are kept in git history.

**Continuing the work? Read [START-HERE.md](START-HERE.md) first.**

## How it works

| | On the phone | In dore cloud |
|---|---|---|
| Your documents | Imported, read, indexed and stored encrypted. **They never leave the phone.** | Never received |
| Reading | PDF, DOCX, XLSX, PPTX, ODT/ODS/ODP, EPUB, TXT, CSV/TSV; OCR for scans (ML Kit, offline) | — |
| Answering | Exact lookups, labelled fields, tables (count, sum, average, filter, min/max, compare), sections and numbered steps, calculations from cited values, follow-up questions | — |
| Hard questions | The phone works offline. With consent, it can also send the question with every value replaced by a placeholder (`[AMOUNT_1]`, `[NAME_1]`, ...) | `/v1/interpret` sends back a plan (operation, conditions, aliases, checks). The phone runs that plan on its own documents |
| Getting better | Scrubbed outcome signals, only with "learning" consent | Reviewed, signed update packs (vocabulary, recovery order, thresholds) |
| Communities (build flag) | Follow publishers, read, listen and ask about public publications | Accounts, feeds, notes and moderation (Firebase) |

The phone has the final say: it checks every answer against its own evidence. If the cloud is slow
or unreachable, the phone answers on its own.

### What 0.9.4 changed
- **Spotlight (proof on the page):** tapping a source opens the file at the cited passage with the exact
  words marked (PDFs on the cited page with a gold box); in single-file chat, tapping an answer lights its
  source page behind the chat (Settings → Appearance → Spotlight). Nothing is marked if the file changed.
- **Listen and read along:** the reader reads the file aloud with the phone's own voice, lights each word as
  it is said and follows along; start from the top, from where you stopped, or from any passage. Tables are
  read as sentences ("Item: Deposit; Amount: 55,000 rupees"), garbled OCR and page headers are skipped.
- **Player:** speed (0.75–2×), sleep timer (minutes or end of page), time listened and total, previous/next.
- **Reader:** find in the file, bookmarks, text size, line spacing and page tone (theme, paper, sepia, night);
  it reopens where you stopped.
- **Voice:** choose any installed voice (offline ones marked) and a "Say it like this" pronunciation list,
  used everywhere dore speaks. Chat answers read aloud now follow the Settings speed and voice.
- **Data:** places, bookmarks and pronunciations are stored in the library database under the profile and
  the file (schema v6), deleted with the file or the account. Ten new opt-in usage events
  (`design/analytics.json`); the cloud must be deployed before the app so the server accepts them.

### What 0.9.3 changed
- **Smaller app:** no on-device ML models and no ONNX Runtime (about 85 MB less). Phones upgrading from
  0.9.2 delete the old model copies and search index once. CI fails if a model is ever packaged again.
- **More accurate offline:** Excel files that failed to open now import. CSV is supported. Numbered
  steps and section lists are kept whole. A table engine and a calculation executor compute their
  answers instead of guessing.
- **Leaner cloud:** one question route (`/v1/interpret`), plus signals and packs. Routes no app version
  used, and the OCR, Java, Tesseract and SymPy they needed, were removed.
- **Parked, not lost:** removed components (MiniLM, MobileBERT, cloud OCR and research routes,
  the ESP32 companion, and others) are kept in git history and in the project's parked-components
  register for local testing.

## Repository

| Path | What it is |
|---|---|
| `engine/` | Pure Kotlin/JVM engine: extraction, layout, tables, search, answers, calculations. Tests run on any JVM |
| `app/` | Android app (Jetpack Compose). `src/communitiesOn` holds Communities; `src/communitiesOff` holds no-op stubs |
| `cloud/` | Python FastAPI service (`smartcloud/`), Firebase rules, deploy scripts, packs, tests. See `cloud/README.md` |
| `testdata/` | Made-up look-alike documents and question sets. Real user documents are never committed |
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

- No generative AI and no GPU. Answers are quoted from your document or computed from cited values.
- Documents, their text and their indexes stay on the phone. The cloud receives only a redacted
  question, and only with consent.
- Firebase Analytics and dore's own usage analytics are kept. No training on private documents.
- Free tiers and scale-to-zero. No paid AI APIs.
