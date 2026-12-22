# dore testing report

Dec 22, 2026

**dore 0.9.94 is live since 8:27 AM Central on 22 December, but I have no result from a real phone yet.** It passed its automatic tests. Everything you asked for since 21 December is in it. The weakest parts are questions across files in a tag, and Spotlight, which sometimes doesn’t light a new answer until you tap it.

I ran these tests just before the release, on fa35673 with the security fixes added. Spotlight was checked afterwards on the released code, bd1160c.

| Part | Passed | Failed | Skipped |
| --- | --- | --- | --- |
| Phone app | 114 | 0 | 0 |
| File reading and answers | 305 | 0 | 6 |
| Server | 253 | 0 | 3 |
| Database rules | 7 | 0 | 0 |
| Admin panel | 8 | 0 | 0 |

One server test, about sample data, sometimes fails at random because of how the test is written. It failed in the run before this one and passed in this one. The skipped tests need private files or a download this machine can’t reach. File reading and the database rules were tested one version earlier, and they haven’t changed since.

| Mark | Meaning |
| --- | --- |
| Tested | An automatic test of it passed |
| Built | It is in the code or in the test pictures, but only a phone can prove it works |
| Waiting | It needs a step from you first |

## Weak or missing

These are the boxes that stay empty.

- [ ] **Questions across files in a tag:** I wrote 14 new questions about made-up trip files. It got 9 right, asked me back once and couldn’t find 4. For “How much do I still have to pay?” it wrongly talked about salary. Other new test sets gave 2 or 3 wrong answers each, so expect some on real files
- [ ] **Words inside pictures:** these tests pass with a stand-in for the phone’s own reader. Old Word and PowerPoint files, Excel files, files with over 40 pictures and PDFs over 300 pages are not covered. A file already in My Space must be added again
- [ ] **Blur behind panels:** works only on Android 12 and newer. Older phones get a dimmed background
- [ ] **The app file for release:** I couldn’t build it here because it needs your Google sign-in settings. I tested the code it was made from, not the file people download
- [ ] **Small differences from the design:** Settings says “Chat view” where the design has a Spotlight switch. My Space rows also have a three-dot menu. A long community name sits tight against the Following button. “Text lines” in the admin panel does nothing when set to 1, 2 or 3, because Home now always allows four

## Spotlight in 0.9.94

It mostly works. I asked 346 questions about 13 made-up PDFs on a computer. 333 answers named a page, and the app found a place to light for all 333. I then watched it on two emulated phones, Android 8 (once) and Android 14 (twice).

| Check | Result |
| --- | --- |
| Normal text, tables, turned and cropped pages | Works |
| Tapping an older answer moves the light | Works |
| A reopened chat starts blurred, and a tap lights it again | Works |
| “Show the source” opens the right page with the passage marked | Works |
| A straight scan | Works |
| A tag with two files | No Spotlight, as designed. Each file opens at its own page |
| Word and other files | No Spotlight, as designed. The page or paragraph is named |

What fails, most important first:

1. **A new answer sometimes isn’t lit until you tap it.** This happened in 8 of 47 answers, about 1 in 6. A very fast answer finishes before the chat screen notices it. The rate on a real phone may differ.
2. **PDFs over 300 pages:** the chat says “Lit on the page behind”, but nothing is lit.
3. **Answers from places far apart on a page:** only a narrow band is sharp. In a bank statement, 1 of 3 amounts showed. In a résumé, none did.
4. **Answers that span pages:** only the first page is lit.
5. **Tilted scans:** the light sits slightly below the words.

None of these is fixed yet. Speed, smoothness and photos of real papers still need a phone.

## Finished since the first list

Everything here was missing or unfinished this morning. It is all in the code now, and the app builds. How each one feels still needs a phone.

- [x] My Space file card with facts, four icons and hold to delete
- [x] Percentage and hashtags in place of the paper plane
- [x] Tables in the reader
- [x] Google as the only way to make an account
- [x] Short chat menu, with Undo after Clear chat
- [x] New look for chatting with a tag
- [x] Matte dark theme
- [x] Search that unrolls, gray shapes while loading, and My Space split by date
- [x] Several files shown as one big number on Home
- [x] New single-page profile
- [x] A reopened chat starts blurred
- [x] An expired sign-in signs the person out
- [x] My Space opening motion plays only the first time
- [x] Welcome pages no longer promise photo uploads. I found this one while testing

## Waiting for you

- [ ] Make the repository private in [GitHub settings](https://github.com/Mrinal2110/SmartConvo/settings)
- [ ] Try 0.9.94 on your own phone before you share the QR code
- [ ] Answer the six small questions in the [page by page report](https://claude.ai/code/artifact/fbf8f650-93d2-4178-b219-b5b758ff73b5)
- [ ] Fill in the words in square brackets in the privacy policy and terms, and have a lawyer check them
- [ ] Tell us the opening speed: how many seconds the black screen with the eyes stays, and how many files are on that phone

## Everything else you asked for

### Sign-in and Home

| Request | Now |
| --- | --- |
| My Space is the first page until the details are given, then Home | Tested |
| “Open your feed” panel, with name and email from Google | Built. Real Google sign-in not tried |
| Proper check of an Indian mobile number | Tested |
| 20 posts to look at before giving details, adjustable by an admin | Tested |
| Signing out clears Home | Tested |
| Bookmark one file, not the post, and it goes to My Space | Tested |
| File details with Read, Save, and Download only if allowed | Built. The download itself is tested on the server |
| 150 top hashtags in groups, with the tick at the top | Tested |
| Headline posts, a little smaller, adjustable by an admin | Built |
| Pull down for new posts without a jump | Built |
| No camera or photo uploads | Built |

### Profile and Activity

| Request | Now |
| --- | --- |
| No Google photo. Plain until the person adds one | Built. Adding your own photo is tested |
| Totals for files, pages, words, pictures and topics | Tested |
| Only totals from My Space go to the cloud | Tested |
| Reading time, kinds of file, and totals on other people’s profiles | Built |
| Activity in place of Inbox, only for people who need it | Built |
| A notification when a question is answered | Tested on the server. Arrival on a phone not tried |
| A switch to turn notifications off | Built |
| Privacy policy and terms pages | Built, first draft with blanks |

### Community

| Request | Now |
| --- | --- |
| Own photo, four numbers, and Files, Doubts and Questions tabs | Tested |
| Owners answer doubts and questions | Tested |
| Follow a person, or only one of their communities | Tested |
| Create a community in two steps | Built |
| Three communities for each account | Tested |
| A post needs only a description and files | Built |
| Comments panel sized to the number of comments | Built |
| Locked for everyone except admins and the people they choose | Tested. The lock was turned on with the release |
| One QR code to download the normal app | Made with the release. I haven’t scanned it |

### Admin panel and cloud

| Request | Now |
| --- | --- |
| Complete redesign, with basic app controls and no phone view | Built, and you approved it |
| Give or take away access for many people at once | Built |
| Saved groups that only you add people to | Tested |
| See how the QR code spreads, and in which cities | Built. No real scans yet |
| Remove the made-up accounts and show who is left | Done on 21 December. See Users in the admin panel |
| Use the newest engine | Tested. Testers get it when they update to 0.9.94 |

### Prototype

| Request | Now |
| --- | --- |
| Every page in light and dark | Done, and you confirmed it. Matte dark came after that |
| Your visual rules on every screen | Done, and you confirmed it |
| Smooth motion when panels and pages close | Done, and you confirmed it |
| Three other complete looks | Done. You kept the first one and took parts from two others |
| Notes for your other projects, in Git and on your laptop | Updated in Git. I haven’t checked the laptop copy |

## Extra checks you asked for

All except comparing files pass their tests.

- [x] A tag links two files, and one question can use both
- [ ] Comparing two files in a tag gives the right answer from each file. It often does, but not always. The first box under “Weak or missing” has the numbers
- [x] A person can download a file when the poster allows it
- [x] Bookmarking a file puts it in My Space
- [x] Removing the bookmark takes it out of My Space
- [x] When a poster deletes a file, it leaves everyone’s My Space. The post stays, and the download says the file is no longer available

A copy someone already downloaded stays on their phone. The app can’t take that back.

## Security and your own copy

- [x] **The “Inspect, become admin” trick:** it fails. The server checks admin rights itself and refused every fake admin
- [x] **Other people’s drafts and files:** nobody could open them, and no secret keys were found in the code
- [x] **Holes found:** every one found has a fix. The security thread repeated its attacks on a private copy, and all 28 held
- [x] **Fixes in the live app:** they went live with 0.9.94, as the app build thread reported. I haven’t repeated the attacks on the live app
- [x] **Copy on your laptop:** saved in the folder “dore 0.9.94” inside “dore” on your Desktop, with the fixes included. The app build thread reported this, and I haven’t opened the copy myself

This doesn’t mean dore can’t be hacked. It means the attacks we tried no longer work on the new version.

## Next update

**First, right after the current work:** add files, posts and a few default communities from the admin panel.

Later:

- Trending hashtags and popular files or posts in Discover
- An image on a post
- A limit above three communities

## Parked

- Windows app and iPhone app, until Android is done
- ESP32 companion device
- Meaning search and the answer reader that ran on the phone
- Eight cloud routes the app never used

## Killed

Your newest message wins, so these are out.

- Liquid glass
- A separate dore sign-up and log in
- Home fully locked before the details are given
- Hashtags that fly or drop into Home
- Google photo as the profile photo
- Small round profile pictures
- Bookmarking a whole post
- Chat buttons outside My Space
- Checkboxes for downloads on Home
- Community owners keeping Community automatically
- A second QR code that gives Community. An admin gives Community from the panel instead
- Live phone view in the admin panel
- The page editor in this thread

## What I can’t test from here

- How it feels on a real phone: touch, smoothness, speed and battery
- Real Google sign-in
- Installing from the QR code, and updating over the old version
- Notifications arriving on a phone
- Uploading to and downloading from the real cloud storage

## Try this on your phone first

1. Install 0.9.94 over the old app, and check that your files are still there.
2. Sign in with Google, fill in “Open your feed”, and check that Home opens.
3. Bookmark one file on Home, find it in My Space, then remove the bookmark.
4. Put two files under one tag and ask three questions you know the answers to.
5. Post a file, download it from a second account, then delete it and try the download again.
6. Ask a question from the second account, answer it, and wait for the notification.

Don’t share the QR code if files go missing, sign-in fails, or the second account sees something private.
