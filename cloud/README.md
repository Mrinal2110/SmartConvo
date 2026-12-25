# folenzo's server

One Python (FastAPI) service for everything people share: accounts, posts and their files, hashtags, saving,
following, comments, private questions to a publisher, reports, and the admin console's own API. CPU only, no AI
model. Files in My Space stay on the phone; only what a person posts comes here.

Answering questions about files is parked. Its server parts (`/v1/interpret`, `/v1/signal`, word packs, the answer
reader and the answer review page) were taken off GitHub with 0.9.94; the owner keeps the backup.

| Part | Where |
|---|---|
| App API, `/v1/c/...` | `smartcloud/app.py`, `smartcloud/communities/` (loaded when `SC_COMMUNITIES=1`) |
| Console API, `/v1/admin/...` | `smartcloud/admin_app.py`, `smartcloud/admin/`; its own Cloud Run service, `folenzo-admin-api` |
| Database and storage rules | `firebase/`: phones can't read or write either directly |
| One-time setup, roles | `project.env`, `deploy/setup-gcp.sh`, `deploy/make-admin.sh` |
| Jobs run by hand | `tools/`: demo data, the lock, clearing accounts |

## Rules built into the code

- The caller always comes from a verified Google sign-in token, never from what the phone says about itself.
- Files move only through 10-minute signed links that the server makes after checking the caller.
- An upload must match its declared size, checksum and real file type before it is published.
- Firebase App Check says whether a call comes from the real app. `SC_APPCHECK_MODE=monitor` only logs a failure (for
  phone tests with builds from outside Google Play); `enforce` refuses the call.
- Deleting a post removes its files, the text read from them and its cover.

## Hosting

Its own Google project, for people in the US: Cloud Run (scales to zero), Firestore, Cloud Storage, Firebase Auth and Cloud
Messaging, all in `us-central1`. The database's place can't be changed later. `project.env` holds the project's id, number and
region, and `deploy/names.sh` works out every other name from them.

A new project, in this order:

1. Firebase console: create the project, turn on billing (Blaze), then Authentication > Google.
2. Put its id and number in `project.env`, on `main`.
3. Google Cloud Shell: `bash cloud/deploy/setup-gcp.sh`. It makes the database with daily copies and a lock against deleting,
   the files' bucket, the accounts, budget alerts, and registers the app with its signing key.
4. GitHub Actions: "Deploy backend", then "Deploy admin panel".
5. Cloud Shell: `setup-gcp.sh` once more, for the nightly jobs.
6. GitHub Actions: "Communities app build". Sign in to the app once.
7. Cloud Shell: `bash cloud/deploy/make-admin.sh you@gmail.com`.

Deploys are manual and only from `main`. They reach the live service.

## Run and test

```sh
pip install -r requirements-dev.txt
python -m pytest -q tests                 # tests that need Firebase are skipped
uvicorn smartcloud.app:app --port 8080

# all of them, against the Firebase emulators (Java and firebase-tools):
cd firebase && firebase emulators:exec --project demo-folenzo --only auth,firestore,storage "cd .. && python -m pytest -q tests"
```
