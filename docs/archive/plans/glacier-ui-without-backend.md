# Glacier UI: elements without a backend

Dec 16, 2026 · @Bru

**What was checked:** all 23 screens and 4 extra states in the Morning Glacier package, plus the three prototypes, against the newest code: branch claude/project-thread-h1hfeq (dore 0.9.1, whose backend deployed successfully today), its Firestore and Storage rules, the live /admin page, and the separate admin console on branch claude/project-thread-y6z4yw. main is far behind and has none of this.

**Missing** means no function or backend at all. **Partial** means part works and the missing part is named. Screens with no gaps are listed too, so nothing is skipped.

## Top items to build

1.  **Cloud storage and backup** (Settings "Where files are kept", setup "Use the cloud for better answers"). The choice is saved, but nothing uploads, syncs or restores.

2.  **Privacy and who can ask me** (Settings). There is no screen, setting or server field.

3.  **Profile photo upload** (setup, profile). Only the Google photo can be used.

4.  **Talk to dore voice, "Calm"** (Settings). Only language and speed exist.

5.  **Star and Like reactions** (passage reactions). The server accepts only Understood, Loved and Doubt.

6.  **Search and Ask in the file viewer**. Neither exists.

7.  **"Why" answers and follow-up chips** (Talk and Chat). The engine has no handler for "Why did my balance drop?" and never suggests follow-ups.

8.  **Fixing a misread row** ("I checked again"). It re-asks the question but can't find the bad row or fix the answer in the chat.

9.  **Admin metrics, build filter, Tests and assignment**. Not recorded or built.

10. **Terms and Privacy policy pages**. They are named on sign-in but don't exist.

11. **Report this answer in the offline build**. It does nothing there.

## Whole app

- **Partial: the Communities build flag.** Community, sign-in, accounts, Share to Community, Report this answer and usage stats work only in the build made with -Pdore.communities=true. In the offline build they are empty stubs. If Glacier ships as one app, this affects screens 07, 09 to 11, 13, 14 and 16 to 23.

- **Rules note:** Firestore denies every client write and Storage denies all access, so everything goes through the server. That is correct. One mismatch: the rules let any signed-in user read a published publication directly, but the API requires following the community first.

## 01 Home

No gaps. The greeting with your name, the time-of-day art, "Ask dore, or type @", the + (Add), the file icon, Talk and the dock all work.

## 02 Document picker

No gaps. Typing @ lists files by nickname or name and \# lists stacks. The draft stays while you pick.

## 03 My Space Timeline (and the File details state)

- **Partial: the filter icon (sliders).** The app has newest/oldest sort, a compact-list toggle and stack chips, but no filter by type, date or stack. What this icon filters still needs to be decided.

- **Partial: "Category: Money" in File details.** There is no automatic category. The only grouping is stacks that people create. Either show the stack, or add a classifier (the engine only knows résumé, bill, statement, letter and legal document).

- **Partial: "Balance summary" in File details.** The engine gives opening and closing balances for statements and totals for bills. Other document types have no summary to show.

- Works: search, Money and Career stack chips, New stack, the blue +, dates, file type, page and table counts, View source, and the Talk and Chat buttons.

## 04 Document menu

No gaps. View file, What dore read (testing), Rename, Change nickname, Add to a stack, Share to Community (Communities build only), Clear this chat and Delete document all work.

## 05 What dore read

- **Missing: search (magnifier in the header).** You can't search inside this view.

- Works: the testing banner, pages read, fields, tables, scanned-pages chips, key details with page links, and the transaction table.

## 06 Talk, Chat, Stack chat and Stack talk

- **Missing: "why" answers.** "Why did my balance drop in November?" has no handler, because the engine only extracts answers. The design's reply ("You withdrew more than you deposited. Want to see the difference?") and its two-figure Deposits and Withdrawals card have no engine output behind them.

- **Missing: follow-up chips after an answer** ("Yes. How much more?", "And what was left?"). Nothing generates them.

- **Partial: Stack talk.** Talk opens for one file or for all files, but there is no Talk route for a stack and no reference strip (All files, or one file) to focus inside a stack. The engine can already scope answers to a stack or a file, so only the wiring is missing.

- **Partial: stack suggestions.** "Which files are in this stack?" and "Summarize these files" are handled. "Which file should I open first?" has no handler.

- Works: the Talk and Chat tabs, Ready to talk, the mic, suggestions by file type, tap to interrupt, chat with source cards, and "Ask dore…".

## 07 Profile

- **Missing: the "Discussions 5" tab.** It is only a number that opens Activity. There is no list of discussions and no server endpoint for discussions you wrote or joined.

- **Partial: "1 draft · Continue".** Drafts are counted, but Continue opens the community page instead of reopening the draft in the publish form.

- **Partial: "12 followers · 4 following".** Followers are the total of your communities' followers. People can't follow a person.

- **Missing: profile photo** (see 20).

- Works: name, @username, bio, Edit profile, Publish, the Shelf with covers, the bell (Activity) and the gear (Settings).

## 08 Settings

- **Missing: Privacy and who can ask me.** There is no screen, no setting and nothing on the server.

- **Missing: Talk to dore voice ("Calm").** Only voice language and speed exist. There is no voice or style choice.

- **Missing: Where files are kept, "cloud".** The choice is saved, but the app says "Cloud backup is not switched on in this version". There is no upload, sync or restore.

- **Partial: Notification settings ("On").** It opens Android's notification page. There are no in-app controls by type (new publications, replies, notices), and the server sends all types.

- **Partial: Storage ("3 documents · 4.2 MB").** It shows the size of the extracted text, not the files' size on the phone.

- Works: the account row, Profile, name and @handle, speaking speed, Read answers aloud, Show sources under answers, Theme, Text size, Clear chat history, Share anonymous usage stats, Show what dore read, Version, Sign out, and Delete account and all data.

## 09 Community

- **Partial: the "Notices" chip.** Discover filters by community kind (schools, books, societies, coaching, other). There is no Notices filter, because notices are a publication category, not a community kind.

- **Note:** only a moderator can verify a community. There is no way for a community to ask for verification.

- Works: Following and Discover, search, the inbox with unread count, the avatar, Popular this week, New from verified communities, and follow.

## 10 Publish a book

No gaps. The optional cover upload (or a drawn cover), category, title, description, Upload a file or Write or paste text, the file check, the rights checkbox, Readers can save a copy offline, Allow discussions on passages, and Publish all work.

## 11 Publication

No gaps found. The cover, title, community and page count, Read, Ask, Listen, Save, the description, the contents with page numbers (taken from the file's headings) and the ⋮ menu (open community, ask privately, remove, report) all work.

## 12 File viewer

- **Missing: search (magnifier).** You can't search inside the original page view.

- **Missing: Ask (sparkle).** There is no button to ask about this page from the viewer.

- **Partial: read-aloud mode** (from the Read prototype: play answer, previous and next cited figure, speech position). It is not in the viewer. Talk has previous and next passage instead.

- Works: "Page 1 of 15 · pinch to zoom", go to page, text view, and back to the question.

## 13 Passage discussion

No gaps. The sheet over the passage, the count, the quote, threaded replies, "Add to the discussion" and deleting your own message all work.

## 14 Activity

- **Partial: "Kiran and 3 others saved it".** The server keeps only a save count, not who saved.

- **Partial: "Open at chapter 21".** It opens the publication at the top, not at the busy passage.

- **Partial: busiest passages.** Only one busiest passage per publication is returned (discussions and doubts added together). The design shows the busiest discussion passage and the busiest doubt passage separately.

- Works: the On my shelf and From my communities tabs, understood and loved counts, replies to you, new publications from communities, and the unread dot.

## 15 Add a file

- **Partial: Camera, "Scan pages with dore".** It takes one low-resolution preview photo at a time. There is no multi-page scanning, cropping or full-resolution capture. Reading the text (OCR) works.

- Works: Add a file (PDF, Word, Excel, slides, EPUB, text, images), and Paste text.

## 16 Publish a notice

- **Partial: "Pin to the top until 2 Jan".** The date is always 14 days from today, with no date picker. The server already accepts any date up to three months ahead.

- Works: Posting as the community, notice text, Notify all followers now, and Readers can save a copy offline.

## 17 Passage reactions

- **Missing: Star and Like.** The server accepts only understood, loved and doubt, and the app shows only those three.

- **Partial: hold for 430 ms and the margin cue.** Tapping a passage or its margin icon opens the discussion with reactions. There is no hold gesture, and no Ask dore or Copy action for a passage.

- Works: prose unmarked at rest, the margin discussion cue with count, reactions on and off with counts, and opening the thread.

## 18 Sign in

- **Missing: Terms and Privacy policy.** The sentence is plain text, and there are no Terms or Privacy pages to link to.

- Works: Continue with Google, Continue with email, and the night art.

## 19 Create account

- **Partial: "Not a common or leaked password".** It checks a short built-in list of common passwords only. There is no check against leaked passwords.

- Works: email and password, Show, the strength meter in text and colour, at least 10 characters, doesn't contain your email, the confirmation email, Community unlocking after confirmation, Sign in, and Forgot password.

## 20 Profile setup

- **Missing: photo upload.** Only the Google photo is used. There is no picker and no server storage for profile pictures.

- **Missing: "Use the cloud for better answers".** It can be chosen, but cloud backup isn't built (same as Settings).

- **Partial: "What the cloud stores and for how long".** It shows a note that nothing is uploaded yet. There is no real policy to show.

- Works: your name, username with the live "available" check, keep everything on this phone, and Continue staying inactive until a choice is made.

## 21 Answer actions

- **Missing (offline build): Report this answer.** It does nothing in the offline build. In the Communities build it is queued on the phone and sent to Answer review.

- Works: Copy, Read aloud, Show page 14, Did I make a mistake? (see 22), and the "Not sure · check page 14" answer. The math check compares the rows with the printed total.

## 22 Answer correction

- **Partial: "I checked again".** It asks the same question again from scratch and shows the four checks. It can't find the misread row ("Row 9 on page 14 reads ₹5,000.00, not ₹4,500.00"), can't confirm "Matches page 14 total", and can't fix the answer in the chat.

- Works: the four "what was off" reasons, Looks right now, and Report (sends the question, answer, field type and checks, never document text).

## 23 Admin · Answer review

The live /admin page on the 0.9.1 backend:

- **Missing: the metric cards** "Answers given 3,482 on 214 phones", "Blocked by a check 61" and "Shown as not sure 118 (3.4%)". The server doesn't record answers given, blocked or not sure, so the page shows report and verdict counts instead. The console's Overview on branch y6z4yw counts questions and the answered rate from usage events, but it isn't merged with 0.9.1.

- **Missing: "New tests added · from reports" and "Add as a test and assign".** The button only marks the report as a bug. No test is created and nobody is assigned, because there is no assignee or staff list behind it.

- **Missing: the "Build 0.9.0" filter.**

- **Missing: the diagnosis text** ("The type check should have blocked this…"). Nothing produces it.

- **Partial: the Status column.** It always says "Needs review". Closed reports (Test added, Working as meant) aren't listed.

- **Missing on /admin: Overview, Reports, Tests, Communities and Users** in the sidebar are greyed out. Overview, Moderation (reports), Users and the audit log exist in the separate console and admin app on branch y6z4yw, which isn't merged. Tests and Communities have no backend anywhere.

- Works: reports grouped by question type and failing check, the detail panel (question, answer, what the user said, the checks), This week and Last 30 days, the three verdict buttons, and moderator-only Google sign-in.
