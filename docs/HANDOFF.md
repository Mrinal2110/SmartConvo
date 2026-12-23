# DoRe (ex-SmartConvo): project handoff

> **2026-12-23: answering questions about files is parked** (branch `parked/question-answering`). What this page says about
> chat, answers and the learning branch describes 0.9.94, not the current app. See `PROJECT_STATE.md`.

This file explains how to keep working on DoRe from any tool or machine. It covers what is where, how to build and test it, what the cloud needs, and the product rules to keep.

## 0. Continue here (2026-12-21)

The active work is the **document-reading engine** on branch **`claude/engine-learning`**, which is ahead of `main` and not released. To continue in a new Claude account:

1. Connect GitHub and give Claude this repository.
2. Say: "Check out `claude/engine-learning`, read `PROJECT_STATE.md`, then `docs/ENGINE-TREE.md`, and tell me where we are. Do not start work yet."
3. Upload `dore-private-tests.zip` if tests are wanted. It is not on GitHub because this repository is public.

| File | What it holds |
|---|---|
| `PROJECT_STATE.md` | Start here: state, owner's rules, next steps, how to build and test, datasets |
| `docs/ENGINE-TREE.md` | Every area, scores of the live app, main and this branch, what is missing |
| `docs/LEARNING-LOG.md` | What each round taught |
| `docs/QUESTION-PLAN.md` | Design for understanding the question first |
| `docs/reports/` | The old-versus-now report for the owner |

The live app is pre-release `dore-0.9.91-7b20bd3`. Merged into `main` but not released: medical, places, law and large tables (PR #61). Sections 1 to 7 describe the whole product; the branch table in section 5 is older.

## 1. What the product is

DoRe is an Android app that answers questions about your own documents, fully on the phone. It reads PDF, Office and text files, runs OCR on scans, and answers in chat or by voice. It is extractive: answers come from the document's own words, and no generative AI model runs, on the phone or in the cloud.

On top of that, two optional parts:

- **Communities** (behind a build flag). Publishers such as schools, coaching centres and housing societies create a community with a unique @handle and publish documents. Readers follow, get a feed and push notifications, and can Read, Listen to or Ask about each publication on the phone. A relevant question that the document can't answer goes privately to the publisher as a note.
- **Cloud helper** ("secondary intelligence"). This is CPU-only and non-AI. Since 0.9.3 it never receives documents: it turns a redacted question into a plan the phone runs (`/v1/interpret`), takes scrubbed learning signals and serves signed update packs. The older document routes (OCR recovery, research, verify, solve, simplify, knowledge) were removed in 0.9.3 and are recorded in the parked-components register.

The helper and Communities run as one Cloud Run service, `dore-api`, on Firebase/GCP project `dore-2b071`.

## 2. Repository layout

| Path | What it is |
|---|---|
| `engine/` | Pure Kotlin/JVM question-answering engine: extraction, layout, tables, OCR clean-up, search, answers. Tests run on any JVM. |
| `app/` | Android app (Jetpack Compose). `src/main` is the offline app. `src/communitiesOff` holds no-op stubs and `src/communitiesOn` holds the Communities code (Firebase Auth, FCM, App Check, screens). |
| `cloud/` | Python FastAPI service: `smartcloud/` (helper endpoints plus `communities/`), `firebase/` (Firestore/Storage rules, indexes, rules tests), `deploy/setup-gcp.sh` (one-time GCP setup), `packs/`, `tools/`, `tests/`. |
| `testdata/` | Made-up look-alike documents and question sets. Real user documents are never committed. |
| `scripts/` | APK size and security checks, document check script, look-alike generator. |
| `.github/workflows/` | CI. See section 6. |

## 3. Building locally

You need JDK 17, Android SDK (compileSdk 36, minSdk 26), Python 3.12, and Node 20+ for the Firebase tools.

Versions: AGP 8.13.0, Kotlin 2.2.21, Gradle 8.14.3 (wrapper), Compose BOM 2025.10.00. Firebase BoM is pinned at 34.0.0, because 35.x needs Kotlin 2.4.

```
./gradlew :engine:test                                # engine tests (no Android SDK needed)
./gradlew :app:assembleDebug                          # offline app (no network permission)
./gradlew :app:assembleDebug -Pdore.communities=true \
   -Pdore.apiUrl=https://dore-api-27191889478.us-central1.run.app
```

- `settings.gradle.kts` includes `:app` only when an Android SDK is found.
- The Communities build needs `app/google-services.json`, which is git-ignored. Download it from Firebase console, then Project settings, then Your apps.
- Signing uses the env vars `DORE_KEYSTORE_FILE`, `DORE_KEYSTORE_PASSWORD` and `DORE_KEY_ALIAS`. Without them, the debug key is used. The DoRe keystore (`dore.jks`, alias `dore`) is kept privately by the owner and is never committed.
- Since 0.9.3 the app ships no ML models and no ONNX Runtime; CI fails if any are packaged.
- Phones are arm64 only. Emulator builds pass `-Psmartconvo.abis=x86_64`.

Cloud service:

```
cd cloud
pip install -r requirements-dev.txt
python -m pytest -q tests            # Communities tests are skipped unless the emulators run
uvicorn smartcloud.app:app --port 8080   # SC_COMMUNITIES=1 turns on /v1/c/*
```

Communities tests against the Firebase emulators:

```
npm i -g firebase-tools
cd cloud/firebase
firebase emulators:exec --project demo-dore --only auth,firestore,storage \
  "cd .. && SC_READER_DIR=$HOME/reader python -m pytest -q tests/test_communities.py"   # reader model: see cloud/README.md
(cd rules-test && npm install)
firebase emulators:exec --project demo-dore-rules --only firestore,storage "cd rules-test && npm test"
```

## 4. Cloud and Firebase (project dore-2b071)

- **Service:** Cloud Run `dore-api`, region `us-central1` for testing, at https://dore-api-27191889478.us-central1.run.app. Health check is `/health`; Cloud Run's front end returns 404 for paths ending in "z", so `/healthz` works only locally.
- **Firestore and Storage:** location US for testing. Before real users, create a named Firestore database and a bucket in `asia-south1`, then switch to them with the variables `DORE_FIRESTORE_DB` and `DORE_BUCKET`.
- **Auth:** Google and Anonymous sign-in are on, phone sign-in is off. App Check uses Play Integrity in release builds and the debug provider in debug builds. The server enforces App Check, so each test phone's debug token must be added in Firebase console under App Check, Manage debug tokens. The app's profile sheet shows that code in test builds.
- **One-time setup:** run `cloud/deploy/setup-gcp.sh` in Cloud Shell. It enables the APIs, creates the service accounts `dore-run`, `dore-deployer` and `dore-scheduler`, the Artifact Registry repo `dore` and the Workload Identity pool `github` (keyless deploy from this repo only), and sets the Firestore TTLs.
- **Deploy:** push a change to `cloud/deploy/DEPLOY` on the deploy branch, or run "Deploy DoRe backend" from the Actions tab once the workflow is on the default branch. The deploy builds the image, deploys Cloud Run, deploys Firestore rules and indexes plus Storage rules, then runs a smoke test.
- **Rules:** Firestore rules deny all client writes, and Storage rules deny all access. Every write goes through the server, which checks the Firebase ID token and App Check token. Files move by short-lived signed URLs.

GitHub Actions settings (names only, never put values in code or chat):

| Kind | Name | Used for |
|---|---|---|
| Variable | `GCP_PROJECT_ID`, `GCP_PROJECT_NUMBER`, `GCP_REGION`, `GCP_WIF_PROVIDER`, `GCP_DEPLOY_SA`, `GCP_RUN_SA` | Keyless deploy (printed by `setup-gcp.sh`) |
| Variable | `DORE_FIRESTORE_DB`, `DORE_BUCKET` | Database and bucket the server uses |
| Variable | `DORE_CONTACT` | Contact in the server's User-Agent for Wikimedia etc. |
| Variable | `DORE_GOOGLE_SERVICES_JSON` | Contents of `google-services.json` for the Communities build |
| Variable (optional) | `DORE_APPCHECK_MODE` | `monitor` (default while phone-testing sideloaded builds: missing App Check tokens are logged, not refused) or `enforce` (set before real users) |
| Variable (optional) | `DORE_API_URL`, `DORE_WEB_CLIENT_ID` | Override the server URL and Google web client id in the app build |
| Cloud Run env (optional) | `SC_GA4_MEASUREMENT_ID`, `SC_GA4_API_SECRET` (as a Secret Manager secret), `SC_GA4_FORWARD_PLATFORMS` (default `windows`), `SC_USAGE_DAYS` (default 90) | Opt-in usage analytics, see `design/analytics.json`. Without the GA4 pair, Windows events are still stored in Firestore, just not shown in GA4 |
| Secret | `DORE_KEYSTORE_B64`, `DORE_KEYSTORE_PASSWORD`, `DORE_KEY_ALIAS` | The DoRe signing key (base64 of `dore.jks`) |

The release key's public fingerprints are registered in Firebase:

- SHA1 `B8:01:ED:31:C7:5D:83:62:D4:52:38:E7:9D:55:6A:27:54:C5:56:DF`
- SHA256 `8B:76:58:97:F9:97:4E:4A:0A:30:39:AF:F7:78:56:9A:EC:B3:3E:91:33:C2:C9:C3:45:B8:9A:46:7B:EF:A1:EB`

## 5. Branches and pull requests

Work is stacked. Each branch builds on the one before it.

| PR | Branch | State | What |
|---|---|---|---|
| #1, #4, #6 | p3ygmx, u0iuz6, q2mq60 | merged | First app, ESP32 firmware, résumé answers |
| #2 | `claude/project-thread-p3ygmx` | open, into main | Paste text, screenshot tour |
| #3 | `claude/project-thread-qh7dat` | open, into main | MiniLM meaning search |
| #7 | `claude/project-thread-m8j7nu` | open, into p3ygmx | Folders (Stacks), scope, conversational answers |
| #8 | `claude/project-thread-11pcqf` | open, into m8j7nu | Next version: accuracy, offline OCR, security, Claude-style UI, recovery, viewer |
| #9 | `claude/project-thread-goc8kt` | open, into 11pcqf | **Communities plus the deployed backend. This is the newest branch and contains everything above, plus the cloud helper.** |
| #10 | `claude/project-thread-elia2w` | open, into main | Cloud helper (already merged into goc8kt) |
| none | `claude/project-thread-uove5q` | parked | Optional rephraser experiment (not used) |

To merge everything, merge #2, #7, #8 and #9 in order (or merge #9's branch straight into main). Then close #3 and #10, since their work is already inside.

## 6. CI workflows

| Workflow | What it checks |
|---|---|
| `android.yml` | Engine tests, debug and release APK, APK size and security check |
| `communities-app.yml` | Offline APK has no network or Communities code. Flag build compiles, gets signed, is uploaded as an artifact and published as a pre-release. |
| `communities.yml` | Communities API and rules tests on Firebase emulators (accounts: owner, admin, follower, stranger, guest, moderator) |
| `cloud.yml` | Cloud helper tests plus a Docker smoke test |
| `deploy-cloud.yml` | Deploy to Cloud Run and Firebase |
| `ui-screenshots.yml`, `conversation-tour.yml` | Android emulator tours, scored question sets, OCR and viewer on the device |

## 7. Product rules (decided by the owner)

- No generative AI model or GPU, on the phone or in the cloud, and no per-question paid API. Answers are extractive or computed from cited values.
- Personal documents and chats stay on the phone, and the library is encrypted. The cloud gets only the minimum needed, with consent, and deletes it automatically.
- Zero or near-zero running cost: free tiers, scale-to-zero, no paid keys.
- No service keys in the app. The server checks every request.
- Code is original, and licences are respected. GPL and AGPL projects were used for ideas only.
- Test documents are made-up look-alikes. Real documents are never committed.
- Answer style: answer first, professional-casual, no file names in the reply text (the source shows as a small hint), and never paste junk characters.
- UI: light Claude-style chat by default. Each document has only View, Chat and Delete. Stacks group documents into one chat. Actions live in the long-press menu, with no icon row under answers.
- Communities build: Google sign-in at app start, plus a profile sheet with sign out. The offline build has no sign-in.
- No release APK without the owner's OK.
- Roadmap: core app, then Communities, then one shared cloud, then market. Beta is one user, one app: the DoRe intelligence engine and companion. The ESP32 accessory and the Merchant/Personal split were removed for beta (the code stays on branch `claude/project-thread-wx4hsf`).
