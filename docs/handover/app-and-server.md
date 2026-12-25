# Handover: the 22 December design in the app and the server

Branch `claude/project-thread-aw10cm`, pull request 66. Written 22 December 2026 and updated with each push.
Read `docs/DESIGN-HANDOFF.md` on the design branch (`claude/project-thread-asrv03`) first: it says what every screen must do.

## Where it stands

Version 0.9.94 (version code 994, above the released 991, so phones accept it as an update). The app, the server, the admin
panel (`console/`) and the engine work are joined on this branch. All app, engine and server tests pass. Nothing is merged,
live or released, and nothing has been run on a real phone yet.

Next steps, in order, each with the owner's yes: merge, put the server live (before or together with the panel), switch on
`premium_gate`, release, then copy the project to the owner's computer and hand over the one QR code.

## Rules the owner set

- The design is confirmed for Git. Merging, putting the server live and releasing a build each need the owner's yes.
- Choices the owner would notice are asked first, at most three at a time. No feature is dropped without saying so.
- The final report goes page by page: what works, what is only drawn, what couldn't be tested.
- The repository is public. No private documents, names, emails or secrets in it or in Actions logs.

## Decisions already made by the owner

- No Google photo anywhere. Google's name and email are only the registration details. The full name is shown.
- Three communities for each account in total. My Space first until registered, then Home. Signing out clears saved Home.
- Before registration: look at 20 posts, one limit in total.
- Anyone whose Home is open can comment. Other people see only totals of someone's My Space.
- Community is locked for everyone except admins. Admins give it to people, also in bulk. Owners don't keep it by themselves.
- One install QR code, for the normal app. It only counts installs and opens nothing.
- When someone deletes a posted file, the post stays and the file is gone.
- Dark theme: a softer matte charcoal in place of pure black. The colours come from the design work.
- Google is the only way to make an account. People who already used an email can still sign in.
- Trending hashtags and popular files in Discover are for later.

## Done and tested (server)

- Registration, the lock (`access.py`; every `/v1/c` route is classified and a test fails if one is not), free posts, comments, Activity, totals, privacy and terms (with `[name]`, `[email]`, `[number]`, `[city]` still to fill in).
- Bulk access, saved groups and undo (`admin/grants.py`), the install count (`/get`, `PUT /me/came-by`, `GET /installs`).
- Deleting one file of a post: `DELETE /publications/{pid}/files/{file}`; reading, saving and downloading it then answer 410.
- The full server suite passes.

## Done and tested (app)

- `ui/FileCard.kt`, `ui/FileNumbers.kt`: the My Space card, with Delete that works while held.
- `AppViewModel.hide` / `deleteWithUndo`, `CommunitiesEntry.dropBookmark`, `Saves.drop`: a deleted copy no longer comes back as a bookmark, and removing a bookmark takes the copy with it. Undo restores both.
- `UploadDrawer.kt`: hashtags drifting by and a percentage, no paper plane.
- `ChatParts.kt`: the chat menu has Read file and Clear chat. Rename and Post to Community moved to a long press in My Space.
- `Account.kt`: Continue with Google only, with a quiet link for older email accounts.
- `PublicationPage.kt`: `pieces()` shows tables in the reader.
- `InstallCode.kt` and `BuildConfig.INSTALL_CODE` (`-Pfolenzo.installCode`): counting only.

- The engine's lists are packed at build time (`engine/build.gradle.kts` and `engine/knowledge/Packed.kt` must match). The
  readable files stay in `engine/src/main/resources/knowledge`.
- `.github/workflows/communities-app.yml` puts the app and its R8 mapping only in the private bucket. No release page, no artifact.

## Left to do

1. On a real phone: a Word file with a poster in it, a PowerPoint slide that is only a picture, a PDF page with typed text and
   a picture, an upload to storage, hold to delete, and the update over the installed 0.9.91.
2. **At release `premium_gate` must be switched on in the console, or the Community lock does nothing.**
3. Later, by the owner's choice: trending hashtags and popular files in Discover.

## Questions still open with the owner

- Should an upload that is cancelled use one of the day's posts? (Suggested: no.)
- How long is Delete held? (Now 2 seconds, set in the console.)
- Can everyone see the names of a person's followers?
- Can two accounts use one mobile number?
- Who checks a new community's proof?
- Should saved groups in the panel fill themselves?

## Choices made without asking, to tell the owner

- A photo hides after 5 reports. Comments are limited to 20 a day for new accounts and 60 later.
- Useful marks and new followers appear in Activity but send no phone notification. The notification switch is for each phone.
- A copy someone already downloaded stays on their phone after the poster deletes the file.
- Undoing a takedown gives its strike back. Old comments keep the first name only.
- Reinstalling may count a person's files again in their totals.

## The cloud

The made-up people, communities and posts were removed on 22 December (`seed-demo.yml`, mode `remove`); 7 real accounts were left. No backup was made.

## How to test

- App: `./gradlew :app:testDebugUnitTest -Pfolenzo.communities=true`. Screens are drawn to `app/build/screens/`.
- Server: the Firestore and Storage emulators, then `pytest` in `cloud/` (see `.github/workflows/communities.yml`).
- Known and unrelated: `test_seed_demo` can fail at random.
