# dore: start here

Written 22 December 2026. This is the way in, from any computer or a new Claude session. It says what is live, what is unfinished, what is undecided, and how to build and release. If another note disagrees with this one, this one is newer.

## Continue in a new Claude session

Connect GitHub, give Claude the repository `Mrinal2110/SmartConvo`, and paste:

> Read `START-HERE.md` in the repository completely. Tell me in plain words what is live, what is unfinished and what is waiting for me. Then suggest one next step and wait for my yes. Don't merge, deploy, release or delete anything without my yes.

On a computer: `git clone https://github.com/Mrinal2110/SmartConvo.git`, then `git checkout <branch>` for unfinished work.

## What dore is

An Android app. People add their own documents, and it answers questions about them on the phone, by quoting or calculating from the document and showing the source. It uses no AI model.

| Part | Folder |
|---|---|
| Phone app | `app/` |
| The part that reads files and answers | `engine/` |
| Server: sign-in, Community, counts, settings | `cloud/` |
| Admin panel | `console/` |
| Clickable design and logo | `design/` |
| Test documents, all made up or openly licensed | `testdata/` |

## What is live

**Version 0.9.94, since 22 December 2026, from `main` at `bd1160c`.** App (build 118), server, admin panel and database rules all come from that commit, security fixes included. The Community lock (`premium_gate`) is on: only admins and people an admin chooses see Community.

Home is empty until someone posts, because the made-up posts were removed. **No result from a real phone is recorded yet.** The six-step phone test is at the end of `docs/reports/testing-report-0.9.94.md`. Do it before sharing the install QR code.

## What is unfinished

| Work | Where | State | Next step |
|---|---|---|---|
| **Wrong dates, totals and names on everyday papers** | Branch `claude/project-thread-odh8kt`. Read "Start here" in its `PROJECT_STATE.md` | Much better on the papers it was tuned on, but not yet run on the older question sets, the engine tests or unseen papers. **Don't merge yet** | Run those three, then ask the owner |
| **Spotlight: five faults** | [PR 68](https://github.com/Mrinal2110/SmartConvo/pull/68), branch `claude/project-thread-aw10cm`. The cause of each is in `docs/reports/spotlight-0.9.94/README.md` | Three are fixed there: quick answers not lit, the false "Lit on the page behind" on PDFs over 300 pages, and light landing between two far-apart quotes. Not merged or released. Still open: answers across pages light only the first page, and tilted scans light slightly low | The owner says yes to merging, then to a release |
| **Spotlight test helpers** | Branch `claude/project-thread-9h01xr` | The emulator tour is also in PR 68, as a choice in `ui-screenshots.yml`. Only `SpotProbeTest` is extra here | If you merge this branch, keep PR 68's version of `ui-screenshots.yml` |
| **Questions across files in a tag** | `docs/WIP-tag-compare-and-picture-text.md` | Live, but still makes mistakes: 9 of 14 new questions were right | More general rules, tested on unseen files |
| **Slow opening** | No branch, nothing changed | Suspected cause, not timed: every file is loaded before the first screen shows | The owner times the black screen with the eyes (see below) |
| **"Text lines" in the admin panel** | `console/src/lib/controls.ts` | 1, 2 and 3 do nothing, because Home always allows four | Change the range or the wording |
| **Privacy policy and terms** | `docs/POLICIES-DRAFT.md` | Draft with words in square brackets | The owner fills them in, and a lawyer checks them |

**Next on the owner's list:** adding files, posts and a few default communities from the admin panel. Not started.

**Later:** trending hashtags and popular files in Discover, an image on a post, more than three communities.
**Parked:** Windows and iPhone apps until Android is done, the ESP32 device, and the removed on-phone models (`docs/archive/parked/`).

## Waiting for the owner

1. Make the repository private in GitHub settings.
2. Try 0.9.94 on a real phone.
3. Time the opening screen: how many seconds the eyes show, and how many files are on that phone.
4. Should an upload that someone cancels use one of the day's posts? (Suggested: no.)
5. Is 2 seconds the right time to hold Delete?
6. Should everyone see the names of a person's followers?
7. May two accounts use the same mobile number?
8. Who checks a community's proof before it gets the verified mark?
9. Should saved groups in the admin panel fill themselves?

## The owner's rules

- Merging, putting the server live, releasing and deleting each need the owner's yes.
- The owner is not a developer. Use plain words and lead with the result. Ask at most three questions at a time.
- Documents stay on the phone. No AI models. Never guess an answer: zero confident wrong answers is the main measure.
- No button without a real function behind it.
- Never commit private documents, personal details, passwords or keys.
- Design rules: `docs/DESIGN-HANDOFF.md` and `docs/DESIGN-DECISIONS.md`. Their "next steps" were written before 0.9.94 was finished.

## Build and test

Needs Java 17, Android SDK 36, Python 3.12 or newer and Node 24. The Firebase emulators need Java 21.

```
./gradlew :engine:test                                    # reading and answers
./gradlew :app:testDebugUnitTest -Pdore.communities=true  # app
cd cloud && python -m pytest -q tests                     # server; Community tests need the Firebase emulators
cd console && npm ci && npm test && npm run build         # admin panel
```

Details: `docs/HANDOFF.md` sections 3 and 4. `test_seed_demo` sometimes fails at random. Sections 5 and 6 of that file are old.

## Release

On GitHub, Actions tab, each only after the owner's yes, in this order:

1. **Deploy DoRe backend**: the server and database rules.
2. **Deploy DoRe Console**: the admin panel and its server.
3. Raise the version in `design/version.json`, then **Communities app build**. It signs the app and puts it in the private storage bucket. With "Offer this build" on, phones see it under Settings, Update app.

## Accounts and keys needed

Names only. No value is written here.

| What | Where it is |
|---|---|
| GitHub account `Mrinal2110` | The owner |
| Signing key `dore.jks` and its password | GitHub Actions secrets `DORE_KEYSTORE_B64`, `DORE_KEYSTORE_PASSWORD`, `DORE_KEY_ALIAS`. GitHub never shows them again, so the owner must keep a copy. If both are lost, installed apps can't be updated |
| Google Cloud and Firebase, project `dore-2b071` | The owner's Google account. Deploys from GitHub need no key |
| `app/google-services.json`, for building on a computer | Firebase console, Project settings, Your apps. GitHub has it as `DORE_GOOGLE_SERVICES_JSON` |
| Admin panel | The owner's Google account |
| Private test documents, `dore-private-tests.zip` | The owner |

## Other branches

- Already in `main`: `project-thread-p6sg1c`, `-04kdn9`, `-pqsc9z`, `-76nbcc`, `engine-learning`, `medical-document-rules`, `console-*`, `ink-*`, `round1-build`, `speed-slow-phones`, `upload-drawer-fix`, `handoff-ui-experiment`. So is the 0.9.94 work on `project-thread-aw10cm`; its newer commits are PR 68.
- `project-thread-ilnkmn`: an older version of this note, from before the release.
- `project-thread-asrv03` and `holdout-tester`: their content is copied in together with this note.
- `engine-learning-invoice-wip`: replaced by the invoice reader in `main`.
- `handoff-shots-*`: only pictures. `dore/beta`: an old line from 15 December.

## Older material

`docs/archive/README.md` lists the older plans, notes, experiments, logo drawings and parked parts, and what was left out of Git.
