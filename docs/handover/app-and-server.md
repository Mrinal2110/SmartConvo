# Handover: the 22 December design in the app and the server

Branch `claude/project-thread-aw10cm`, pull request 66. Written 22 December 2026 and updated with each push.
Read `docs/DESIGN-HANDOFF.md` on the design branch (`claude/project-thread-asrv03`) first: it says what every screen must do.

## Where it stopped

The owner paused all work on 22 December 2026. Start nothing until the owner says to continue.

The app does not compile at this commit. One error is known: `Account.kt` uses `app.smartconvo.ui.Headline`, which doesn't
exist yet. Nothing in "Written" below has been built or tested, so more errors may follow. The last commit where the app
compiled and its Community tests passed is `46a2801`.

Next steps, in order:

1. Make the typeface: take `ofl/archivo/Archivo[wdth,wght].ttf` from github.com/google/fonts, fix it at width 76 and weight 750
   with fontTools (`fontTools.varLib.instancer`), subset it to the same characters as `res/font/geist_bold.ttf`, save it as
   `res/font/archivo_headline.ttf`, add `Archivo-OFL.txt` to `docs/third-party/`, and define `Headline` in `Theme.kt`.
2. Compile with and without `-Pdore.communities=true`, fix what comes up, and run the tests.
3. Carry on with "Left to do".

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
- Two install QR codes: the normal app, where Community isn't visible, and one that gives Community without making anyone an admin. No limit on it. Which code each account came through is recorded.
- When someone deletes a posted file, the post stays and the file is gone.
- Dark theme: a softer matte charcoal in place of pure black. The colours come from the design work.
- Google is the only way to make an account. People who already used an email can still sign in.
- Trending hashtags and popular files in Discover are for later.

## Done and tested (server)

- Registration, the lock (`access.py`; every `/v1/c` route is classified and a test fails if one is not), free posts, comments, Activity, totals, privacy and terms (with `[name]`, `[email]`, `[number]`, `[city]` still to fill in).
- Bulk access, saved groups and undo (`admin/grants.py`), install codes (`/get`, `/get/{code}`, `PUT /me/came-by`).
- Deleting one file of a post: `DELETE /publications/{pid}/files/{file}`; reading, saving and downloading it then answer 410.
- The full server suite last ran before the final fixes: 246 passed, 2 failed, and both were fixed and rerun. Rerun the whole suite.

## Written, see the latest commit messages for what is tested (app)

- `ui/FileCard.kt`, `ui/FileNumbers.kt`: the My Space card, with Delete that works while held.
- `AppViewModel.hide` / `deleteWithUndo`, `CommunitiesEntry.dropBookmark`, `Saves.drop`: a deleted copy no longer comes back as a bookmark, and removing a bookmark takes the copy with it. Undo restores both.
- `UploadDrawer.kt`: hashtags drifting by and a percentage, no paper plane.
- `ChatParts.kt`: the chat menu has Read file and Clear chat. Rename and Post to Community moved to a long press in My Space.
- `Account.kt`: Continue with Google only, with a quiet link for older email accounts.
- `PublicationPage.kt`: `pieces()` shows tables in the reader.
- `InstallCode.kt` and `BuildConfig.INSTALL_CODE` (`-Pdore.installCode`).

## Left to do

1. App: "No longer available" for a deleted file, and "Delete this file" for the community's admin (`Api.deleteFile` and `PostFile.gone` exist).
2. The headline typeface: Archivo at 76% width, weight 750 (SIL OFL), for sign-in (38 px), post headlines and file counts.
3. Home posts: several files show as one big number that opens them all in one strip; gray shapes while a hashtag filter changes.
4. Dark theme colours.
5. My Space split into This week, Last week and months from 9 files; tags row gone without tags; search that unrolls; menus growing from their button.
6. Tag chat: one line under an answer that folds open, and its files as moving blocks at the top.
7. `.github/workflows/communities-app.yml`: build the normal APK with code `plain` and a second one with the Community code. Derive that code from the SHA-256 of the keystore file plus a label, never from a password. Upload the second APK only to the bucket, never to a public release or a log. Write `community_path` and `community_code` (the SHA-256 of the code) into `app/latest.json`.
8. Merge the engine work (comparing two files in a tag, words inside pictures) and the new admin panel (`console/`).
9. Tests: the whole app suite, the build without `-Pdore.communities=true`, the whole server suite, `firebase/rules-test`.
10. The page by page check, then the report to the owner with the two QR codes. **At release `premium_gate` must be switched on in the console, or the Community lock does nothing.** The server goes live before or together with the panel.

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

- App: `./gradlew :app:testDebugUnitTest -Pdore.communities=true`. Screens are drawn to `app/build/screens/`.
- Server: the Firestore and Storage emulators, then `pytest` in `cloud/` (see `.github/workflows/communities.yml`).
- Known and unrelated: `ScreensShotTest.pickerLight` fails with Community on; `test_seed_demo` can fail at random.
