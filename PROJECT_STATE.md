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
- US first. Friends in India can join; a launch there comes later. 18 and over only. Not on Google Play yet.
- Bru is the only user. Invite nobody until the policies are filled in and a lawyer has read them.
- Bru compares the final app with the 0.9.95 designs, so those files stay unchanged.
- No generative AI. Free tiers and scale-to-zero. Real people's documents are never committed.

## What is live

The code live now is commit `bc21e58`, app build 128. Everything runs in the Google project named in `cloud/project.env` (`folenzo-83af7`, us-central1). `main` is what is live,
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

## Released on 25 December, afternoon, with little testing

Bru asked for this release to go out without more tests and tests it from another account. It holds the US rules, the admin
panel by topic with posting-only people, the version 15 layout, the backgrounds, "whoever reports somebody stops seeing them",
and no more city, state or mobile number.

Not tested, so look here first if something is wrong:

- The parts passed their own tests, but not all together after the last join. The app build didn't open on a test phone first.
- `test_api.py::test_a_new_install_id_does_not_reset_the_limit` failed once on the backgrounds branch. Nobody has looked into it;
  the computer was busy at the time.
- `CommunityShotTest.f05MySpace` failed once on the backgrounds branch, not looked into.
- Moving (MP4) backgrounds have never been played in the app. Nothing was tried on a real phone.
- For the next release leave `try_first` and `tests` on in the two workflows, and run "App on a test phone" once.

## In progress

| Work | State |
|---|---|
| Policies | Four blanks to fill in the admin panel under Policies |
| folenzo.com | Its DNS records are right since 25 December, 14:08 Chicago time; Google still has to finish connecting it. When it opens: set `PUBLIC_URL=https://folenzo.com` in `cloud/project.env`, join the branch `claude/public-pages` (it shows `/privacy`, `/terms`, `/delete-account`, `/remove-content` and `/child-safety`), and run all four workflows |
| support@folenzo.com | No mailbox or forwarding yet. The policies need a contact address |
| Next release | Let an admin give a moderator or a writer single panel jobs, such as backgrounds (`settings.backgrounds`) |
| This repository | Private, and renamed from SmartConvo to `folenzo`, on 25 December. Nothing live needs it to be public: the app downloads from Google storage, and deploys trust its number, not its name. Every workflow run now uses GitHub's free minutes, so run them only for real releases |

Automatic deletion of old removal requests was switched on on 25 December.

**The old app is a different app.** The one called "#dore" has the id `app.smartconvo` and asks the older project's server, so it
says it is up to date and never becomes folenzo. Install folenzo from /get; both can be on one phone. Accounts, posts and
private files don't move over. The old app has no way to export files, so add the originals again in folenzo before
uninstalling it.

Unfinished work belongs on a branch of its own, never on `main`. Branches that start with `claude/` and are 0 commits ahead of
`main` are finished.

## Open questions for Bru

- Company or own name, contact email, start date, and which state's law, for the privacy page and terms.
- Who are the first 20 users?
- The code carries the Apache licence, which lets anyone who has a copy reuse it. Keep it, or replace it with "all rights reserved"?
- A US lawyer should read the terms and privacy page before anyone else joins.

## Decided about the product

`docs/DECISIONS.md` has the decisions up to 0.9.96. Since then:

- My Space is a private locker by kind: Files, Articles, Code pins, and Bookmarks. A bookmark is under its own kind too. Code pins stand as apps on a phone do, sorted by recently opened, recently changed or A to Z. No tags, no rename. Files say Private or Posted.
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
| `design/` | Designs, brand, and `version.json`, the one version number. `design/0.9.95-do-not-change/` is what Bru compares with |
| `docs/DECISIONS.md`, `docs/DESIGN-DECISIONS.md`, `docs/DESIGN-HANDOFF.md` | What was decided |
| `docs/REMOVED.md` | What was cleaned away, and how to get it back |
