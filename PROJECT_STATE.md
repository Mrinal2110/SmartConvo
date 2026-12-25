# folenzo: start here

The one note to carry on from, on any computer, account or tool. Last updated 25 December 2026. It holds no keys, email
addresses or personal details, and none may be added. Earlier names of the project: dore, Dory, DoRe, SmartConvo.

**What it is.** An Android app where people post files, articles and code pins, find them by hashtag and join communities.
Private files stay on the phone. Direction (owner, 23 December): "The motive and vision is files and hashtags."

## Working with the owner

- Bru owns folenzo and is not a developer. Plain English, short answers, no flattery, a clear verdict, the strongest
  objection, one next step, at most 3 questions, exact clicks.
- Nothing goes to GitHub's `main` or live until Bru has said yes.
- Change only what was asked, and say plainly what was removed.
- Files that aren't posted are never on the server and never visible to others. Crash reports carry no file names or contents.
- US first, India later. 18 and over only. Not on Google Play yet.
- Bru is the only user. Invite nobody until the US rules are live.
- Bru compares the final app with the 0.9.95 designs, so those files stay unchanged.
- No generative AI. Free tiers and scale-to-zero. Real people's documents are never committed.

## What is live

Everything runs in the Google project named in `cloud/project.env` (`folenzo-83af7`, us-central1). `main` is what is live,
except for changes to notes like this one.

| Part | Where | Workflow that puts it live |
|---|---|---|
| App, `com.folenzo.app` | Install from [the server's /get](https://folenzo-api-595287234887.us-central1.run.app/get), or Settings > Check for updates | Communities app build |
| Server, database rules and indexes | https://folenzo-api-595287234887.us-central1.run.app | Deploy backend |
| Admin panel and its own server | https://admin.folenzo.com, also https://folenzo-83af7-console.web.app | Deploy admin panel |
| Public site, "Coming soon" | https://folenzo-83af7-web.web.app | Deploy public site |

The workflows start by hand, from `main` only: GitHub > Actions > the workflow > Run workflow. If a change touches both the
server and the app, start the server first. A push never puts anything live.

The older Google project, `dore-2b071`, holds only test data. Leave it alone until Bru has tried the new app on a phone.

## In progress

| Work | State |
|---|---|
| Version 15 layout | Designed. Being built for the next release |
| US rules: age check, agreeing to terms, blocking, reporting, takedowns | Server and app screens written, not finished or released |
| folenzo.com | Waits for its DNS records. When it opens, set `PUBLIC_URL=https://folenzo.com` in `cloud/project.env` and run all four workflows |
| Privacy page | Still has blanks for a name, an email and a phone number |

Unfinished work belongs on a branch of its own, never on `main`. Older branches that start with `claude/` and are 0 commits
ahead of `main` are finished.

## Open questions for Bru

- Company or own name, contact email, start date, and which state's law, for the privacy page and terms.
- Who are the first 20 users?
- A US lawyer should read the terms and privacy page before anyone else joins.

## Decided about the product

`docs/DECISIONS.md` has the decisions up to 0.9.96. Since then, for the next versions:

- My Space is a private locker: Files, Code pins, Bookmarks. No tags, no rename. Rows say Private or Posted.
- Home shows the hashtags a person follows, at least 7 at sign-up. #CodePin and #Article are normal hashtags.
- Community is one page and replaces Subs. Community names are unique, ignoring capitals and spaces.
- Blocking sits in Settings, by name or username.
- The name and logo can be changed in the admin panel.
- Parked: answering questions about files, Facebook login, word games, a weekly page, ages 13 to 17, payments.

## Build and test

JDK 17, Android SDK (compileSdk 36, minSdk 26), Python 3.13, Node 24, Java and firebase-tools for the emulators.

```
./gradlew :engine:test :app:testDebugUnitTest -Pfolenzo.communities=true
./gradlew :app:assembleDebug -Pfolenzo.communities=true -Pfolenzo.apiUrl=<API_URL in cloud/deploy/names.sh>
cd console && npm ci && npm test && npm run build
cd cloud/firebase && firebase emulators:exec --project demo-folenzo --only auth,firestore,storage "cd .. && python -m pytest -q tests"
```

- The Communities build needs `app/google-services.json`. It is not committed; `cloud/deploy/google-services.sh` fetches it.
- Phones are arm64. Emulator builds pass `-Pfolenzo.abis=x86_64`.
- Kotlin code is in `com.folenzo.app`. Reserved names in `communities/rules.py` keep the older names on purpose, so nobody can
  sign up with them.
- Before letting people install from Google Play, set the repository variable `APPCHECK_MODE` to `enforce`.

**Signing key.** The secrets `DORE_KEYSTORE_B64`, `DORE_KEYSTORE_PASSWORD` and `DORE_KEY_ALIAS` hold it. They keep their old names because
GitHub can't rename a secret. Bru keeps the key itself; without it nobody can update an installed app.

**Access.** GitHub deploys without a stored key: Google trusts this repository's number and `main`, so renaming the repository
changes nothing, but a copy or a new repository would have to be trusted again with `cloud/deploy/setup-gcp.sh`.

## Where things are

| Path | What |
|---|---|
| `app/`, `engine/` | Android app, and the code that reads files |
| `cloud/` | Server, database rules, setup. See `cloud/README.md` |
| `console/`, `site/` | Admin panel, public site |
| `design/` | Designs, brand, and `version.json`, the one version number |
| `docs/DECISIONS.md`, `docs/DESIGN-DECISIONS.md`, `docs/DESIGN-HANDOFF.md` | What was decided |
| `docs/REMOVED.md` | What was cleaned away, and how to get it back |
