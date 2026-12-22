# dore: where we stand, how updates work, and what’s next

Dec 17, 2026 · @Bru

## The short answers

**Can the Console change how the app looks or what it says?** Not today. It can change only two kinds of settings: moderation limits and two pause switches (stop usage intake, stop new publishing). The app’s screens, the progress bar, wording and instructions are all built into the APK. It is possible to make some of them changeable from the Console, but that has to be built first. The section on changing things without a new APK below lists what is worth it.

**Does every update mean a full APK rebuild?** For anything on the phone, yes. That covers screens, the answer engine and its word lists. Cloud changes (server, database rules, analytics, the Console) ship without touching the APK. Each APK build takes about 8 minutes and is fully automatic. Phones then pick it up from Settings \> Check for updates, so you never have to send people a file.

## Where dore stands at 0.9.4

dore 0.9.4 is live on Android: the app, the cloud, the database and the web Console all run the same release. Windows and iPhone are parked until Android is right.

| Part             | State                     | Where                                                                                                                                       |
|------------------|---------------------------|---------------------------------------------------------------------------------------------------------------------------------------------|
| Android app      | 0.9.4, build 101, signed  | [APK download](https://github.com/Mrinal2110/SmartConvo/releases/download/dore-0.9.4-99c6c8e/dore-0.9.4.apk); Settings \> Check for updates |
| Cloud (dore-api) | 0.9.4, revision 00014     | Google Cloud Run, us-central1                                                                                                               |
| Database         | Rules and indexes current | Firestore, project dore-2b071                                                                                                               |
| Web Console      | Live since 17 Dec         | [dore-2b071-console.web.app](https://dore-2b071-console.web.app)                                                                            |
| Analytics        | 28 events, opt-in         | Firebase Analytics plus the Console dashboard                                                                                               |
| Code             | main = 0.9.4              | [GitHub](https://github.com/Mrinal2110/SmartConvo)                                                                                          |
| Admin DORE app   | Removed                   | Replaced by the web Console                                                                                                                 |
| Windows, iPhone  | Parked                    | Out of the repo, can come back later                                                                                                        |

**What 0.9.4 does:**

- Reads documents on the phone and answers from them. Documents never leave the phone.

- Listen, read-along, Spotlight, reading voice, pronunciations, bookmarks, find in file, sleep timer.

- Answer quality:

  - Different wordings and word endings, plus typos.

  - Tighter spreadsheet lookups.

  - Answers to both parts of a two-part question.

  - Sums, differences and percentages.

  - Days-until and end-date maths.

  - When answers look alike, it lists them for you to pick instead of guessing.

  - “Make it shorter”.

- Community: sign-in, communities, publications, discussions, notes and questions.

**Quality:** 228 engine tests pass, and the 9 regression sets lose 0 answers. The sealed 500-question set is kept for regression only and has never been tuned on.

## How updates are pushed today

Every update starts as code on GitHub. Each part then ships through its own one-click workflow, and nothing reaches the live service without your OK.

1.  **Change and test.** The code goes onto a branch. Automatic checks build the app, run the engine and cloud tests, test the database rules in an emulator, and scan the APK for secrets.

2.  **Merge.** You merge the pull request into main.

3.  **Ship the part that changed:**

    - **App:** the Communities app build makes the signed APK, attaches it to a GitHub release, and uploads it to the update channel. Phones see it in Settings \> Check for updates. About 8 minutes.

    - **Cloud:** Deploy DoRe backend updates the server and the database rules and indexes. No APK involved. About 3 minutes.

    - **Console:** Deploy DoRe Console updates the web dashboard and its server. No APK involved.

4.  **Check.** Each deploy runs a smoke test against the live service before it reports success.

| What changed                                      | Needs a new APK? | How it ships                              |
|---------------------------------------------------|------------------|-------------------------------------------|
| Screens, buttons, wording, colours, progress bar  | Yes              | App build, then Check for updates         |
| Answer engine, word lists, learning rules         | Yes              | App build, then Check for updates         |
| Cloud server and Community features on the server | No               | Deploy DoRe backend                       |
| Database rules and indexes                        | No               | Deploy DoRe backend                       |
| Analytics dashboard, staff tools                  | No               | Deploy DoRe Console                       |
| Moderation limits, pause switches                 | No               | Console \> Settings, takes effect at once |

The version number lives in one file (design/version.json), and every app and the cloud read it from there.

## Changing the app without a new APK

The app can be built to read some of its settings from the cloud, so you could change them from the Console. The rule is: **values can come from the cloud, new code can’t.** Android and the Play Store don’t allow an app to download new code. So a new screen or a brand-new progress-bar design still needs an APK. Choosing between designs that are already in the app doesn’t.

| What                                                               | Change from the Console?  | Effort       | Recommendation                            |
|--------------------------------------------------------------------|---------------------------|--------------|-------------------------------------------|
| Instructions, tips, starter questions, notices, help text          | Yes                       | Small        | Build first                               |
| Turning a feature on or off (e.g. Spotlight, Listen, Community)    | Yes                       | Small        | Build first                               |
| Word lists and learning rules for answers                          | Yes, as signed word packs | Medium       | Build second                              |
| Picking a progress-bar style or colour theme that ships in the app | Yes                       | Medium       | Later, when there are styles to pick from |
| A new screen, layout or progress-bar design                        | No                        | Needs an APK | Ship through Check for updates            |

**How it would work:**

- **App settings page in the Console.** You edit text, tips and on/off switches on a new App settings page. The page saves who changed what in the audit log, the same way moderation settings work today.

- **The app fetches the settings.** It downloads them at start and keeps a copy for offline use. If the cloud can’t be reached, it falls back to the values built into the APK, so nothing ever breaks. It only downloads; nothing about your documents is sent.

- **Word packs.** The cloud can already serve signed word packs, but the app doesn’t fetch them yet. Turning that on means new wordings, synonyms and fixes reach phones within a day, with no APK.

I’m recommending our own App settings page instead of Firebase Remote Config. It keeps everything in one Console you already use, with the audit log. It also avoids adding another Google SDK to the app. Nothing here is built yet, and I’ll wait for your go-ahead.

## Structure and design

dore is built privacy-first: the phone does all the reading and answering, and the cloud handles only accounts, Community, opt-in stats and updates.

<img src="media/where-we-stand/media/image1.png" style="width:6in;height:2.74107in" alt="how dore&#39;s parts connect" />

how dore's parts connect

The Web Console reads the same database as the cloud, through its own server.

**Code layout (one repository):**

- **engine/** is the answer engine in plain Kotlin. It holds the rules, word families and checks. It’s tested without a phone.

- **app/** is the Android app, in two versions: Community (online) and offline (no network at all).

- **cloud/** is the server, database rules and deploy scripts.

- **console/** is the web Console.

- **design/** holds the shared design tokens (the Glacier look), the version number and the analytics event list.

- **testdata/** holds the question sets used to measure accuracy.

**Design rules we keep:**

- No generative AI, no paid AI services, no AI models on the phone. Answers come only from what’s in your documents.

- When the document doesn’t say, dore says so. When several answers fit, it lists them for you to pick.

- No question goes to the cloud without consent, and any personal details are stripped out first.

- One version number for everything. Nothing goes live without your OK.

## What’s next

The next release should make updates cheaper first, then go after the biggest accuracy gap. Order is my recommendation, and you decide.

| \#  | Goal                                                                                         | Why                                                 | Needs an APK?                 |
|-----|----------------------------------------------------------------------------------------------|-----------------------------------------------------|-------------------------------|
| 1   | Test 0.9.4 on your phone (Spotlight on a PDF, Check for updates, usage stats in the Console) | Last checks that need a real phone                  | No                            |
| 2   | App settings page in the Console (text, tips, on/off switches)                               | Change instructions and features without a rebuild  | Once, to add it               |
| 3   | Signed word packs over the air                                                               | Accuracy fixes reach phones without a rebuild       | Once, to add it               |
| 4   | Look-alike answers: 31 of 61 right today                                                     | The biggest accuracy gap left                       | Yes, or a word pack after \#3 |
| 5   | Listen keeps playing in the background                                                       | People expect audio to continue with the screen off | Yes                           |
| 6   | “Which quote is cheaper” comparisons                                                         | Asked for, not built                                | Yes                           |
| 7   | Health word pack (MeSH, free licence)                                                        | Better answers on medical documents                 | Word pack after \#3           |
| 8   | Hindi and Telugu                                                                             | Reach more people                                   | Yes                           |
| 9   | Community privacy: public, private (close friends) and invite-only                           | Your plan, waiting in its own thread                | Yes, plus cloud               |
| 10  | Windows and iPhone                                                                           | Parked until Android is right                       | Separate apps                 |

**Open housekeeping:** an old GitHub release, friends-03, is still listed. Say the word and it gets deleted.

## Console additions (live 17 Dec) and the 0.9.5 plan

The Console now has two new features, and neither one needed a new APK:

- **Official content.** Create dore’s own verified communities and post text or files into them. They show first in Discover.

- **Audience panel on Overview.** It shows accounts, sign-ups per day, and questions per person as an anonymous spread. Countries and minutes in the app come from Firebase Analytics once that link is set up.

These need a new APK once. After that, the Console controls them:

| Feature                                               | What the APK adds                                                                                                                     | Then from the Console                                          |
|-------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------|
| Hide or show Community (the base for premium vs free) | The app checks a switch before showing Community, the left swipe and Community links. Hidden by default leaves Home and My Space only | Turn it on or off for everyone, or later per account (premium) |
| File types imported                                   | The import event carries the type (PDF, Excel, Word, photo, text), never the file name                                                | A file-type breakdown on Overview                              |
| Font and in-app logo                                  | Several fonts and logo versions built into the app                                                                                    | Pick which one shows                                           |
| Instructions, tips, starter questions                 | The app reads its text from a settings document, keeping a copy for offline use                                                       | Edit the text                                                  |
| Home-screen icon                                      | Alternative icons built into the app                                                                                                  | Pick one. A brand-new icon still needs an APK                  |

Showing question counts for each named person stays out, because the app’s switch promises anonymous usage stats.
