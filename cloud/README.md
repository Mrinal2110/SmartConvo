# SmartConvo cloud helper ("secondary intelligence")

CPU-only service that helps the phone when the phone can't answer on its own. It runs **no generative
model and no GPU**, and nothing in it costs money per question. The phone stays the primary
intelligence: it answers every question itself and calls this service only for the cases below.

| When the phone... | It calls | What it sends | What it gets back |
|---|---|---|---|
| found no answer | `POST /v1/expand` | the question only | other ways to ask (pack synonyms and phrases, concepts, spelling fix, WordNet), each tagged with its strategy; the phone searches again itself |
| found no answer in a large book it can't search deeply | `POST /v1/research` | question + the blocks it picks | ranked block ids (BM25 for each phrasing, merged with weighted reciprocal rank fusion) with neighbouring blocks |
| has an answer it isn't sure of | `POST /v1/verify` | answer + evidence passages | supported / partial / unsupported, what failed (number, date, negation, a dropped exception or condition, over-broad wording, weak support), and a corrected answer when the fix is safe |
| couldn't read a page (scan, table, two columns) | `POST /v1/recover` | the file, in page ranges (optional `lang` hint like `tel+eng`) | blocks per page: heading (with level), paragraph, `field` (label: value), `table_row` with cells, table id and header; OCR confidence. The same pages also come back as a DoRe document (`dore`, format version 1), the shape the phone stores. Typed pages are checked by OpenDataLoader PDF: text a reader can't see (white on white, off the page, tiny, hidden layers) is left out (`hidden_dropped`). English scans use RapidOCR. Telugu, Tamil, Kannada, Bengali and Hindi use Tesseract, picked from the hint, Tesseract's script detection, or a quick probe, and the digits are cross-checked against RapidOCR |
| needs a long sentence made simple | `POST /v1/simplify` | the passage | short sentences labelled main / condition / exception / contrast / reason / time / detail; a sentence is only split when every number, date and "not" survives |
| needs maths it can't do (algebra, calculus) | `POST /v1/solve` | the expression | exact result (SymPy), decimal value, "no real solution" note; 5 s limit |
| wants a second opinion on the exact answer | `POST /v1/read` (or `"read": true` on `/v1/research`) | question + up to 10 passages | the answer span copied from a passage, or `abstain: true` when "no answer" scores higher. Reader: deepset/tinyroberta-squad2 (CC BY 4.0), int8 ONNX on CPU, about 0.03 s a question. It is extractive only and writes no text of its own |
| hits a hard word | `POST /v1/knowledge` | one word or short term (letters only) | a definition or explanation from Wiktionary, Simple English Wikipedia or Wikipedia, or MedlinePlus, labelled "Not from your document", with source and licence |
| recovered an answer (optional) | `POST /v1/signal` | scrubbed question shape + which strategy worked | nothing; feeds reviewed update packs |
| checks for an update | `GET /v1/packs/latest/{file}` | nothing | signed pack files (same format as the app's bundled `knowledge/` files) |

## What we took from the shared projects

| Project (licence) | Used how | Why not as a dependency |
|---|---|---|
| Haystack (Apache-2.0) | Reciprocal rank fusion of all phrasings in `/v1/research` | Pulls in an OpenAI client and sends usage telemetry by default; BM25 + RRF is about 80 lines here |
| Anserini / Pyserini (Apache-2.0) | RM3-style feedback words in `/v1/research`; recall@k and MRR in `smartcloud/evaluate.py` | Java 21 + Lucene jars: large image, slow cold start on scale-to-zero |
| txtai (Apache-2.0) | Noted for hybrid embeddings + BM25 on very large books, and its semantic-graph idea | Brings PyTorch + transformers (GBs); not needed while BM25 + expansion pass |
| DisSim (GPL-3) | Cue-word sentence splitting idea in `/v1/simplify` | GPL-3 and needs Stanford CoreNLP (GPL-3, several GB RAM) |
| Symja (GPL-3) | Same job done with SymPy (BSD) in `/v1/solve` | Java, GPL-3, large; SymPy covers school and college maths |
| ConceptNet 5.7 (code Apache-2.0, data CC BY-SA 4.0) | `tools/conceptnet_filter.py` turns the dump into reviewed concepts; attribution travels in `concepts.json` | Public API not used; entries ship only after review (e.g. gratuity -> "tip" is the wrong sense) |
| Tesseract (Apache-2.0) | Indian-script OCR inside `/v1/recover` | (used) |
| OpenDataLoader PDF (Apache-2.0, Java, local mode) | hidden-text check and heading levels inside `/v1/recover` | (used; its own reading order and tables were not better than ours on our look-alikes, so it does not replace our reader) |
| River (BSD-3) | `smartcloud/learn.py`: per-intent strategy ranking (Beta posteriors), confidence thresholds (online logistic regression), drift alerts (ADWIN) | (used, offline job only) |
| wiktextract / Kaikki.org (code MIT, data CC BY-SA 4.0) | `packtool dictionary` turns a Kaikki JSONL dump into a signed offline dictionary pack (senses + one example, synonyms, forms, Hindi/Telugu translations; English trimmed to the 40,000 most frequent words + subject words; 8 MB cap). `/v1/knowledge` reads it before calling Wiktionary live. Its synonyms and forms become review candidates for `synonyms.json` | Data, not code: the job reads the JSONL. kaikki.org is blocked in the build container, so the job runs where it is reachable |
| MedlinePlus health topics XML (NLM, public-domain summaries) | `packtool health`: offline English health-topics pack, also-called names as synonym candidates | (data) medlineplus.gov is blocked in the build container; the job runs where it is reachable |
| deepset/tinyroberta-squad2 (CC BY 4.0) | `/v1/read` second-opinion reader with a no-answer (abstain) signal; credit returned with every result | (used) int8 ONNX export from onnx-community, pinned by revision and SHA-256; adds about 80 MB to the image |
| fastcoref (code MIT; F-coref/LingMess weights tagged MIT) | **Parked.** Weights are trained on OntoNotes 5.0, whose LDC licence limits commercial use of the data, so the weights' commercial status is unclear. It also needs PyTorch + transformers + spaCy (GBs). If pronoun resolution is needed, start with a small rule-based pass (pronoun -> nearest earlier name/role that matches in number) | licence risk + size |
| QuReTeC paper (Voskarides et al., SIGIR 2020) | Distant-supervision idea in `learn.carry_rules`: for short follow-ups ("and the deposit?") the phone tests whether carrying a word from earlier turns brings back the passage that was finally verified, and reports only the word's *category* (`carry:entity`, `carry:number`, ...). The learner proposes `carry_terms.json` (which categories to carry, per question type) for review | Paper only. Their BERT term classifier isn't needed: the rule runs on the phone |
| OpenNLP (Apache-2.0) | Not added: our sentence splitter, cue rules and WordNet cover what it would do here | Java |

Measured on a made-up textbook + lease set (20 questions, `tests/data/book_qrels.json`):
recall@3 1.00 and MRR 0.91 with expansion, against recall@3 0.90 and MRR 0.84 for plain BM25.
RM3 feedback made no difference on a set this small; it is meant for whole books.

## Data rules (built into the code)

- **Consent per kind of data.** The app sends `X-SC-Consent` with the scopes the user agreed to:
  `question`, `document`, `learning`. Calls that carry document text need `document`, and signals need
  `learning`. The service refuses anything without the matching consent (403).
- **Nothing a user sends is stored.** Files are read in memory and never written to disk. The service
  doesn't cache document results and doesn't log request bodies.
- **Shared learning keeps only the shape of a question.** Numbers, IDs, emails, phone numbers, links
  and capitalised names become `<n>`, `<id>`, `<email>`, `<phone>`, `<link>` and `<name>`, and long
  text is dropped. No document text is accepted. Signals are deleted after 90 days (SQLite purge, or
  a Firestore TTL policy).
- **Packs carry word pairs only.** A suggestion needs at least 5 different phones before it is even
  proposed, and a person has to set `"approved": true` before it goes into a pack. Packs are signed
  with Ed25519, and the app checks the signature over the exact `manifest.json` bytes and each file's
  SHA-256 before using one (`packs.verify_pack` shows the check).
- **Knowledge lookups send one word.** Terms with digits or more than 5 words are refused, so an
  account number or a sentence can't leave. Results are cached for 7 days and always marked
  `from_document: false`.
- **Only the real app can call.** Firebase App Check tokens (Play Integrity) are checked when
  `SC_APPCHECK_PROJECT_NUMBER` is set. Rate limits apply per install: 30/min for light calls, 2/min
  for recovery.

## Hosting and cost (checked 2026-12-13)

**Recommendation: Cloud Run in asia-south1 (Mumbai), scale to zero, inside the same Google project as
Firebase.** Firebase Functions aren't needed. Firebase is used only for App Check (free) and
Firestore (learning signals).

| Option | Running cost for the developer | Notes |
|---|---|---|
| **Cloud Run + Firestore** (recommended) | **₹0 at the expected load.** Free each month: 180,000 vCPU-seconds, 360,000 GiB-seconds, 2 million requests (Mumbai is included; Tier 1 pricing). Firestore free: 50k reads, 20k writes a day, 1 GiB. | Needs a billing account (the Blaze plan). Scale to zero means no charge when idle; the first call after a quiet spell waits a few seconds. Small extras: image storage in Artifact Registry above 0.5 GB (a few rupees a month), and internet egress for replies (small JSON). |
| Oracle Cloud Always Free VM | ₹0 | Cut to 2 OCPU / 12 GB in June 2026. Indian signups often fail (RuPay and many debit cards declined), and Mumbai/Hyderabad often have no ARM capacity. Unreliable to depend on. |
| Small paid VPS (Bangalore/Mumbai) | about ₹500 a month | Always on and simple, but costs money even when idle. Good fallback: the same container runs there with `SC_SIGNAL_STORE=sqlite`. |

Rough load from the design doc (1,000 daily users, about 600 cloud calls a day, about 18,000 a month):
light calls use around 0.05 vCPU-seconds each, and OCR around 1 to 2 vCPU-seconds per scanned page.
Even if 10% of calls were 5-page recoveries, that's about 20,000 vCPU-seconds a month, roughly a
ninth of the free allowance. These are estimates, not measurements. Measure after deploying.

**Cost guards to set at deploy time:** `--max-instances=2`, `--concurrency=4`, `--memory=1Gi`,
`--cpu=1`, `--timeout=60`, plus a billing budget alert (for example ₹300) on the project.

## What the user needs to do (the service can't do these itself)

1. **Google Cloud / Firebase project** with billing turned on (Blaze), region asia-south1, and a budget alert.
   Done 2026-12-14: project **`dore-2b071`**. Communities and this helper deploy to this one project; the
   step-by-step setup list (Firestore, Storage, FCM, App Check, keyless GitHub deploy) is kept by the
   Communities work so there is only one list.
2. **Firestore** (Native mode, asia-south1) with a **TTL policy** on collection `signals`, field `expire_at`.
3. **App Check**: register the Android app in Firebase and turn on the Play Integrity provider. This
   needs the app in Play Console; use the debug provider while testing.
4. **Pack signing key**: run `python -m tools.packtool keygen`, put the private key in Secret Manager
   as `SC_PACK_SIGNING_KEY` (never in chat or git), and put the public key in
   `app/src/main/assets/knowledge-pub.txt`.
5. **Approve the consent and privacy wording** the app will show before the first cloud call.
6. **A contact for the Wikimedia User-Agent** (`SC_USER_AGENT`, for example a support email or the
   Play Store page). Wikimedia asks automated clients to include one.

## Deploy

Project `dore-2b071`. Region comes from the GitHub variable `GCP_REGION` (us-central1 while testing; a
named Firestore database and bucket in asia-south1 before real data). The Firestore database comes from
`SC_FIRESTORE_DB` (default `(default)`). The plan is keyless deploys from GitHub Actions (Workload
Identity Federation), shared with Communities: one Cloud Run service `dore-api` (Communities switched on
with `SC_COMMUNITIES=1`), workflow `deploy-cloud.yml` (manual run only) and `deploy/setup-gcp.sh`, both
kept on the Communities branch. `cloud.yml` here stays test-only. By hand it is:

```sh
cd cloud
gcloud run deploy dore-api --project dore-2b071 --source . --region "$GCP_REGION" \
  --allow-unauthenticated --max-instances 2 --concurrency 4 --memory 1Gi --cpu 1 --timeout 60 \
  --set-env-vars SC_SIGNAL_STORE=firestore,SC_APPCHECK_PROJECT_NUMBER=<project number>,SC_USER_AGENT="DoRe/1.0 (<contact>)"
```

The running service never needs the pack signing key: packs are signed by `tools/packtool.py` in a
separate step, so the key stays out of the public service.

`--allow-unauthenticated` is right here: App Check is the gate, because a phone app can't hold a
Google service account.

## Reviewing and publishing a pack

```sh
SC_SIGNAL_STORE=firestore python -m tools.packtool propose candidates.json
# open candidates.json and set "approved": true only on pairs that are correct in every context
SC_PACK_SIGNING_KEY=... python -m tools.packtool build candidates.json packs/published 2
SC_PACK_PUBLIC_KEY=...  python -m tools.packtool verify packs/published
```

`candidates.json` also holds:
- `learned`: River's proposals for `recovery_strategies.json` (which recovery strategy to try first for
  each question type) and `confidence_thresholds.json` (lowest confidence that is right 80% of the time,
  per document type). Each one ships only once someone sets `"approved": true`.
- `drift`: document types whose success rate changed. This is for a person to look into, never an
  automatic update.
- `unanswered`: questions many phones couldn't answer even after recovery. For a person to look at,
  never shipped.

ConceptNet entries in `packs/base/conceptnet_concepts.json` also need `"approved": true` (and
wrong senses removed) before `build` includes them.

## Offline dictionary pack

```sh
# Download e.g. https://kaikki.org/dictionary/English/kaikki.org-dictionary-English.jsonl (also Hindi, Telugu)
SC_PACK_SIGNING_KEY=... python -m tools.packtool dictionary kaikki-English.jsonl en packs/dict-en 1
SC_PACK_SIGNING_KEY=... python -m tools.packtool dictionary kaikki-Hindi.jsonl hi packs/dict-hi 1 0 4
```

Each pack is signed the same way as the knowledge pack and carries the Wiktionary CC BY-SA
attribution. The app should show it on its licences screen. `dictionary_<lang>_candidates.json`
lists synonym and form pairs for review. Approved pairs go into `synonyms.json` through `build`.
Point `SC_DICTIONARY_FILE` at `dictionary_en.json` so the service answers from it before calling
Wiktionary live.

## Offline health-topics pack

```sh
# Download https://medlineplus.gov/xml.html -> mplus_topics_YYYY-MM-DD.xml (regenerated daily)
SC_PACK_SIGNING_KEY=... python -m tools.packtool health mplus_topics_2026-12-12.xml packs/health-en 1
```

The pack keeps English topics only: title, also-called names, the plain summary, related topic names
and the URL. MedlinePlus reuse terms say health-topic summaries are public domain (U.S. government
work) and ask for the credit "Source: MedlinePlus, National Library of Medicine", which the pack
carries. Copyrighted parts are left out: the `<site>` links (A.D.A.M. encyclopedia, drug and herb
monographs), handouts in other languages, and images. Every answer is labelled "General health
information, not medical advice. Not from your document." Also-called names (pyrexia -> fever) become
review candidates for `synonyms.json`. Set `SC_HEALTH_FILE` so the service answers from the pack before
calling MedlinePlus live. Health features stay a later phase: this only prepares the data.

Built from the 2026-12-12 file: 1,016 English topics (out of 2,033, the rest are Spanish), 1.0 MB of
JSON (0.3 MB gzipped), and 923 also-called names waiting for review. Topics that MedlinePlus only links
to (for example typhoid, which points to the A.D.A.M. encyclopedia) are left out on purpose.

## Run and test locally

```sh
pip install -r requirements-dev.txt
mkdir -p ~/nltk_data/corpora && curl -fsSL -o ~/nltk_data/corpora/wordnet.zip \
  https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/wordnet.zip
python -m pytest -q tests          # builds made-up look-alike documents, no real documents
uvicorn smartcloud.app:app --port 8080
```

## Not built yet (on purpose)

- **Wiring into the app.** The app needs a cloud client, a consent screen, pack download plus
  signature check, and a "when to call" rule (only after its own recovery fails).
- `retrieval_weights` learning: this needs the phone to report which retriever (keywords or meaning)
  found each answer.
- Optional small CPU NLI check for `/v1/verify` (sentence-transformers cross-encoder exported to ONNX,
  for example an xsmall DeBERTa NLI model, about 70M parameters). It only says support / contradict /
  neutral and generates nothing. Added only if phone tests show cases the rule checks miss, because it
  adds about 100 MB and some RAM to the image.
- Occasional offline MiniLM fine-tune (sentence-transformers, CPU) on reviewed, scrubbed
  question-to-passage pairs. It would ship as an optional signed model update only after before/after
  accuracy tests, and only once enough reviewed pairs exist.
- Docling or Tesseract as extra recovery engines, maths/logic (SymPy), Kaikki/Wikidata lookups,
  dashboards (Langfuse, Label Studio). See `/mnt/project-files/cloud-backlog/cloud-components.md`.

## Licences of what runs here

FastAPI (MIT), pypdfium2 (Apache-2.0/BSD-3), RapidOCR (Apache-2.0) on ONNX Runtime (MIT), Tesseract
(Apache-2.0), symspellpy (MIT), NLTK (Apache-2.0) with WordNet data (WordNet licence), SymPy (BSD),
River (BSD-3), PyNaCl (Apache-2.0), PyJWT (MIT). ConceptNet data: CC BY-SA 4.0 (attribution in the pack).
Knowledge text: Wiktionary and Wikipedia (CC BY-SA 4.0, credit shown with every result), MedlinePlus
(NLM, credit shown).
