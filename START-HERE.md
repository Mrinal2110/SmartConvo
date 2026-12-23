# dore: start here

Written 22 December 2026, updated 23 December. This is the way in, from any computer or a new Claude session. It says what is live, what is unfinished, what is undecided, and how to build and release. `main` is changing quickly: for anything after 23 December, 03:00 UTC, trust the [merged and open pull requests](https://github.com/Mrinal2110/SmartConvo/pulls?q=is%3Apr+sort%3Aupdated-desc) over this note.

## Continue in a new Claude session

Connect GitHub, give Claude the repository `Mrinal2110/SmartConvo`, and paste:

> Read `START-HERE.md` in the repository completely. Tell me in plain words what is live, what is unfinished and what is waiting for me. Then suggest one next step and wait for my yes. Don't merge, deploy, release or delete anything without my yes.

On a computer: `git clone https://github.com/Mrinal2110/SmartConvo.git`, then `git checkout <branch>` for unfinished work.

## What dore is

An Android app for **files and hashtags**: people keep their own documents on the phone, tag them, read them or listen to them, and follow posts by hashtag. It uses no AI model.

On 23 December the owner parked **answering questions about files** until there is a plan for accurate answers. It was taken out of `main`, not lost: see "Parked" below.

| Part | Folder |
|---|---|
| Phone app | `app/` |
| The part that reads files | `engine/` |
| Server: sign-in, Community, counts, settings | `cloud/` |
| Admin panel | `console/` |
| Clickable design and logo | `design/` |
| Test documents, all made up or openly licensed | `testdata/` |

## What is live, and what is in `main`

**Version 0.9.94, since 22 December 2026, from `main` at `bd1160c`.** App (build 118), server, admin panel and database rules all come from that commit, security fixes included. The Community lock (`premium_gate`) is on: only admins and people an admin chooses see Community.

**`main` is ahead of it: 0.9.95, in progress, not released.** Since [PR 72](https://github.com/Mrinal2110/SmartConvo/pull/72) it has no chat, Spotlight, voice questions or answering engine. Phones still have 0.9.94, which does. The server code in `main` has dropped its answering parts too ([PR 73](https://github.com/Mrinal2110/SmartConvo/pull/73)), and hashtags now come from one short shared list ([PR 74](https://github.com/Mrinal2110/SmartConvo/pull/74)). The admin panel still shows some answering numbers.

**The live server was last deployed on 22 December, from `bd1160c`.** Deploying `main` changes it for phones that still have 0.9.94: their requests for word packs and their answer reports will get "not found". So decide on the server and the app release together. Not checked yet: a real phone, Community against the live server, and updating over an installed 0.9.94.

Home is empty until someone posts, because the made-up posts were removed. **No result from a real phone is recorded yet.** The six-step phone test is at the end of `docs/reports/testing-report-0.9.94.md`. It was written for 0.9.94, so its steps about asking questions don't apply to 0.9.95. Do it before sharing the install QR code.

## What is unfinished

| Work | Where | State | Next step |
|---|---|---|---|
| **0.9.95: files and hashtags** | `main` | Question answering is out and the hashtag list is short. Not deployed, released or tried on a real phone | Try it as an update over 0.9.94, then the owner decides on a release |
| **Files waiting for a check, and break-out alarms** | [PR 75](https://github.com/Mrinal2110/SmartConvo/pull/75), branch `claude/project-thread-95huei` | Server and admin panel side. The phone doesn't send alarms yet | Merge before PR 76, after the owner's yes |
| **Anybody can post, with their own hashtags** | [PR 76](https://github.com/Mrinal2110/SmartConvo/pull/76), branch `claude/project-thread-tpdkq5` | Server side. Its author says it must not go live without PR 75. Three tests failed when tried together with PR 74 and 75 | Merge PR 75, fix those tests, then ask the owner |
| **Missing digits in some PDF prices** | [PR 71](https://github.com/Mrinal2110/SmartConvo/pull/71), branch `claude/fix-missing-price-digits` | Fixes how prices are read, so it still matters. It conflicts with `main`, because `SpanBoxes.kt` (Spotlight) was removed | Keep the reading fix, leave out the `SpanBoxes.kt` change, test, then ask the owner |
| **Phone test app** | Branch `claude/project-thread-400fnr` | A small separate app that tries opening real files. Not in `main` | See the notes on that branch |
| **Slow opening** | No branch, nothing changed. Seen in the 0.9.94 code | Suspected cause, not timed: every file is loaded before the first screen shows | The owner times the black screen with the eyes (see below) |
| **"Text lines" in the admin panel** | `console/src/lib/controls.ts` | 1, 2 and 3 do nothing, because Home always allows four | Change the range or the wording |
| **Privacy policy and terms** | `docs/POLICIES-DRAFT.md` | Draft with words in square brackets | The owner fills them in, and a lawyer checks them |

### Parked: answering questions about files

Don't develop on these branches. Start a new one from them. `PARKED-QUESTION-ANSWERING.md` on the first says how the parts fit.

| Branch | What it holds |
|---|---|
| `parked/question-answering` | The complete 0.9.94 app, answering included, with its notes and question sets |
| `parked/qa-exact-lines` | Replying with a file's exact lines, and finding a passage by meaning |
| `parked/qa-everyday-papers` | Better dates, totals and names on everyday papers. Also open as [PR 70](https://github.com/Mrinal2110/SmartConvo/pull/70) |
| `parked/qa-spotlight-fixes` | Three of the five Spotlight faults fixed (PR 68, closed) |
| `parked/qa-spotlight-tests` | Phone tests of Spotlight. Also open as [PR 69](https://github.com/Mrinal2110/SmartConvo/pull/69) |
| `parked/qa-reports` | A copy of this note's branch from 22 December, with the held-out tester's notes and script |

Don't merge PR 69 or 70 into `main`: they belong to the parked work. The reports in `docs/reports/` about answers and Spotlight describe 0.9.94.

**Next on the owner's list:** adding files, posts and a few default communities from the admin panel. Not started.

**Later:** trending hashtags and popular files in Discover, an image on a post, more than three communities.
**Parked:** Windows and iPhone apps until Android is done, the ESP32 device, and the removed on-phone models (`docs/archive/parked/`).

## Waiting for the owner

1. Make the repository private in GitHub settings.
2. Try 0.9.95 on a real phone before it is released.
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
- Documents stay on the phone. No AI models. If answering comes back: never guess, and zero confident wrong answers is the main measure.
- No button without a real function behind it.
- Never commit private documents, personal details, passwords or keys.
- Design rules: `docs/DESIGN-HANDOFF.md` and `docs/DESIGN-DECISIONS.md`. Their "next steps" were written before 0.9.94 was finished.

## Build and test

Needs Java 17, Android SDK 36, Python 3.12 or newer and Node 24. The Firebase emulators need Java 21.

```
./gradlew :engine:test                                    # reading files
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

- Already in `main`: `project-thread-p6sg1c`, `-04kdn9`, `-pqsc9z`, `-76nbcc`, `engine-learning`, `medical-document-rules`, `console-*`, `ink-*`, `round1-build`, `speed-slow-phones`, `upload-drawer-fix`, `handoff-ui-experiment`. So are `project-thread-co4p35`, `-c1mtzm` and `-nc62vk` (0.9.95) and the 0.9.94 work on `project-thread-aw10cm`.
- `project-thread-ilnkmn`: an older version of this note, from before the release.
- `project-thread-asrv03` ([PR 65](https://github.com/Mrinal2110/SmartConvo/pull/65)): its content is copied in together with this note.
- `holdout-tester`: its content is in `parked/qa-reports`.
- `project-thread-odh8kt`, `-9h01xr`, `-3z0u0v`, `-vwybsv`: answering work, all contained in the parked branches above.
- `engine-learning-invoice-wip`: replaced by the invoice reader in `main`.
- `handoff-shots-*`: only pictures. `dore/beta`: an old line from 15 December.

## Older material

`docs/archive/README.md` lists the older plans, notes, experiments, logo drawings and parked parts, and what was left out of Git.
