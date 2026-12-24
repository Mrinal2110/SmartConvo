# dore's server

One Python (FastAPI) service for everything people share: accounts, posts and their files, hashtags, saving,
following, comments, private questions to a publisher, reports, and the admin console's own API. CPU only, no AI
model. Files in My Space stay on the phone; only what a person posts comes here.

Answering questions about files is parked. Its server parts (`/v1/interpret`, `/v1/signal`, word packs, the answer
reader and the answer review page) were taken off GitHub with 0.9.94; the owner keeps the backup.

| Part | Where |
|---|---|
| App API, `/v1/c/...` | `smartcloud/app.py`, `smartcloud/communities/` (loaded when `SC_COMMUNITIES=1`) |
| Console API, `/v1/admin/...` | `smartcloud/admin_app.py`, `smartcloud/admin/`; its own Cloud Run service, `dore-admin-api` |
| Database and storage rules | `firebase/`: phones can't read or write either directly |
| One-time setup, roles | `deploy/setup-gcp.sh`, `deploy/grant-role.py` |
| Jobs run by hand | `tools/`: demo data, the lock, clearing accounts |

## Rules built into the code

- The caller always comes from a verified Google sign-in token, never from what the phone says about itself.
- Files move only through 10-minute signed links that the server makes after checking the caller.
- An upload must match its declared size, checksum and real file type before it is published.
- Firebase App Check says whether a call comes from the real app. `SC_APPCHECK_MODE=monitor` only logs a failure (for
  phone tests with builds from outside Google Play); `enforce` refuses the call.
- Deleting a post removes its files, the text read from them and its cover.

## Hosting

Google Cloud project `dore-2b071`: Cloud Run (scales to zero), Firestore, Cloud Storage, Firebase Auth and Cloud
Messaging. Region `us-central1` while testing. The region, database and bucket come from the GitHub variables
`GCP_REGION`, `DORE_FIRESTORE_DB` and `DORE_BUCKET`.

Deploys are manual: the workflows "Deploy DoRe backend" and "Deploy DoRe Console". They reach the live service.

## Run and test

```sh
pip install -r requirements-dev.txt
python -m pytest -q tests                 # tests that need Firebase are skipped
uvicorn smartcloud.app:app --port 8080

# all of them, against the Firebase emulators (Java and firebase-tools):
cd firebase && firebase emulators:exec --project demo-dore --only auth,firestore,storage "cd .. && python -m pytest -q tests"
```
