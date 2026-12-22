# dore Android redesign plan

Dec 15, 2026 · @Bru · Android only (iOS and Windows parked) · for Bru's approval before building

Screens: [dore Android redesign canvas](https://claude.ai/artifact/74rQNQX4f4uCQdXhqjVLJV)

## Summary

Every point in your message is confirmed in the code, and the two worst ones have clear causes. The "couldn't find the address" answers reproduce on my machine with your statement's text: dore never builds a profile of who a document belongs to, so it can only answer when the question happens to match one of its fixed patterns. The "null" on Community drafts is a one-line parsing bug. The plan below fixes these first, then moves the app to a real navigation system (back gesture, swipe between tabs), then the redesign: one chat per document, an AI-first home and My Space, a structured "What dore read" view, one Instagram-style profile with real settings, and Talk to dore.

Local builds work: I built the full Community APK here in 2 minutes 20 seconds without GitHub Actions. Nothing goes to GitHub until you say so.

## What I found, point by point

| Your point                                                                        | What the code does today                                                                                                                                                                                                                                                                                 | Cause                                                                                                                                                                                                                                                                                                                                |
|-----------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Back and swipe left/right feel broken                                             | The three tabs are a pager with swiping turned off. The reader, original viewer, evidence and settings are loose pop-ups, not screens in a back stack.                                                                                                                                                   | No navigation system, so there is no predictive-back preview and back does not always go where you expect.                                                                                                                                                                                                                           |
| Sometimes opens with the keyboard up                                              | Nothing asks for focus on purpose. When Android restores the app after it was closed in the background, the message box gets focus back and the keyboard opens.                                                                                                                                          | No "keyboard hidden on start" setting and no rule to always open on the home screen.                                                                                                                                                                                                                                                 |
| Google profile, profile and settings are three places; settings is only dark mode | Settings is one switch. The profile is a separate sheet inside Community. Sign-out lives elsewhere.                                                                                                                                                                                                      | Never designed as one place.                                                                                                                                                                                                                                                                                                         |
| Refresh button in Community                                                       | A button reloads the lists.                                                                                                                                                                                                                                                                              | No pull-to-refresh.                                                                                                                                                                                                                                                                                                                  |
| Community upload fails, drafts say "null"                                         | Drafts show the publish date, which the server sends as empty. Android's JSON reader turns an empty value into the word "null". The upload step itself is rejected by Google Cloud Storage after the draft is made, so drafts pile up.                                                                   | "null": confirmed bug, one line. Upload: the error text from storage is thrown away, so I can't yet tell which of two causes it is (the signed link's signature or the server's permission to sign). Step 1 records that text, then I fix the right one.                                                                             |
| Chats button, dore logo menu and My Space all pick documents                      | Three pickers for the same thing: the history sheet, the logo's scope menu and My Space's View/Chat sheet.                                                                                                                                                                                               | The app treats the chat as one place with a filter, not one chat per document.                                                                                                                                                                                                                                                       |
| @bank chip shown inside the bank chat                                             | The chip shows whenever the chat is limited to one file.                                                                                                                                                                                                                                                 | Same cause. In the new design a document's chat is its own screen, so the chip goes away; @ stays on the home screen only.                                                                                                                                                                                                           |
| Says "I couldn't find" when the data is there                                     | Reproduced. With your statement's text, these all fail: "Whose statement is this?", "Any address on the file?", "What's my address?", "Where do I live?". "Account holder name" returns the account number, and "Phone number" returns the account number instead of [phone number removed]. Email and nominee work. | Answers come from about 40 fixed question patterns plus word matching. The word "address" is not in the file, the address is split across two blocks because the bank's own address sits in a second column between them, and there is no step that works out "this is the holder's name, address, phone" when the file is imported. |
| Reader shows white pages                                                          | The original viewer draws PDF pages with the phone's own PDF engine. On your phone it draws blank pages for every file.                                                                                                                                                                                  | Not yet pinned down without your phone. The new structured view does not depend on it, and the original view gets a check that notices a blank page and says so instead of showing white.                                                                                                                                            |

## The answer engine fix (ATS-style)

You're right that this is the same problem an ATS solves: read a document once, pull out the fields that matter, keep where each came from, and answer from that.

What changes:

1.  **Reading order.** When a page has two columns (your name and address on the left, the bank's address on the right), keep each column together instead of reading straight across. AuditMyCV's main finding about CVs is exactly this, so I'll add their checks for columns read in the wrong order.

2.  **A document profile, built at import.** For every file: whose it is (holder, account owner, candidate, tenant), the issuer, address blocks joined back together, phones, emails, ID numbers, dates and money totals. Each field keeps its page and position so answers still cite the source. Following AuditMyCV and OpenResume, it looks in the top of the first page first, scores each candidate line (a name is short, has no digits, sits above the address) and only then searches the rest.

3.  **Questions about the profile.** "Whose is this", "address", "where do I live", "my phone", "account holder" and similar wording go to the profile before anything else, so the wording stops mattering.

4.  **Proof it's fixed.** Your statement's questions become permanent tests, plus a set of bank statements, invoices, leases and résumés, and I'll report the pass rate before and after.

### Checking every answer before it's shown (approved)

No AI agents run on the phone. An LLM asked "is this right?" tends to agree with itself, and on a phone it costs 1 to 4 GB, takes seconds and drains the battery. Instead, every answer goes through a strict checker written in code, which takes milliseconds and records why each answer passed or failed.

1.  **Type check.** A name question must get a name, a phone question a valid phone number, an amount question a number, and a date question a date.

2.  **Evidence check.** The exact answer text must appear in the document on the page it cites. If it doesn't, the answer is blocked.

3.  **Math check.** Totals are recalculated from the rows and must match the document's own totals, such as total withdrawals.

4.  **Confidence gate.** High confidence shows the answer. Medium shows "I think it's X, check p.3". Low says "I couldn't find it" or asks which one you meant. "Not sure" is always better than confidently wrong.

Who watches over time:

- **The user:** no button under answers. Long-press an answer for Copy, Read aloud, Show page, "Did I make a mistake?" and "Report this answer". "Did I make a mistake?" reruns the checks on that answer and shows what it found; if it is still wrong, the user picks what was off and reports it. Only the question, the answer and the field type are sent; no document text unless the user chose the cloud.

- **You:** an Answer review page in the admin console: answers given, blocked, shown as "not sure" and reported; which question types go wrong and at which check; and each report with its four check results, so a person can mark it as a real bug (becomes a test), right after all, or needing a new rule. The same checks also run in the backend for cloud answers.

- **The tests:** every flagged question becomes a permanent test, so no build ships that gets it wrong again.

The checker and confidence gate are built in step 1 with the engine. The long-press menu comes with the document chat, and the console page with the Community fixes.

## The redesign

All screens are on the [canvas](https://claude.ai/artifact/74rQNQX4f4uCQdXhqjVLJV). The data in them is sample data.

- **Navigation.** Move to Jetpack Navigation 3 (Google's current stable navigation library) with a real back stack. Back closes a menu, then a screen, then returns to dore, then leaves the app, with Android's predictive-back preview. My Space, dore and Community swipe left and right. A cold start always opens on dore with the keyboard closed.

- **Home (dore).** A greeting, "pick up where you left off" cards for recent document chats, and suggested questions taken from your own files. The message bar matches Claude's: + on the left, then a mic to dictate, then a voice button with a small arrow for Talk to dore, and a send button once you type. @ opens a picker of files and \# of stacks, like Claude's @ menu.

- **My Space.** One search box that asks across everything, stacks as coloured cards, a "dore noticed" card after each import, and documents listed like WhatsApp chats: name, nickname, last question and answer, time. Tapping a document opens its chat straight away. No more View/Chat sheet, no separate Chats button, and the logo is no longer a menu.

- **Document chat.** The header shows the file, how much was read, and a voice button. The ⋮ menu holds: See what dore read, View original file, Rename, Change nickname, Add to a stack, Share to Community, Clear this chat, Delete document.

- **What dore read.** The structured view you described: a summary of how much was read (pages, fields, tables, scanned pages), key details with their page, then the document in order with headings, paragraphs, lists and real tables. If something is missing here, you know extraction missed it. "Original" is a second tab.

- **Profile.** One Instagram-style profile: photo, name, @handle, followers, following and published counts (each opens the list of people), Edit profile, Share profile, Publish, then Published, Drafts and Questions tabs. The gear opens Settings.

- **Settings.** Account (the Google account and sign-out), Privacy and who can ask me, Notifications, Talk to dore voice and speed, read answers aloud, sources under answers, Theme (system, light, dark), Text size, Storage, Clear chat history, usage stats, Version.

- **Community.** Two tabs, Following and Discover, and pull down to refresh (no refresh buttons).

### Community, revised after your feedback

- **Following** shows new publications from communities you follow, newest first.

- **Discover** replaces "For you". It shows public communities' publications, filtered by category (Schools, Books, Societies, Coaching, Notices). "Popular this week" ranks by readers and new follows in the last 7 days. It never looks at your own documents, so nothing private shapes it. Later, once there's enough activity, it can also suggest communities that people you follow follow.

- **Posts are clean cards**: the cover, the title, a one-line description and who posted it. The only control is a ⋮ menu per post (Save, Share, Report, Mute this community; Edit and Withdraw on your own). No Ask, Listen or Save row under every post.

- **Tapping a post opens its page**: a large cover, title, publisher, description and contents. Read, Ask, Listen and Save live on that page only.

- **Publishing** is one screen: an optional cover image (if you skip it, dore makes a typographic cover from the title and category), a title, a description, a category (Book, Notes, Notice, Form), and the content either as an uploaded file or as text you write or paste. That works for a whole book too. Then the two rights checkboxes and Publish.

- **Inbox** moves to an icon in the Community header.

### Decisions from your second review

- **Profile**: a cover photo with the profile picture over its edge, name, @handle, bio, and one line of counts (followers, following, published), each opening its list. Only two buttons: Edit profile and Publish. Publications stand on a **shelf** as book covers, which sets it apart from Instagram's square grid. Tabs are Shelf and Discussions. The bell for notifications and the gear for settings sit on the cover.

- **Drafts** were publications whose upload had not finished. That tab is gone. An unfinished one shows as one line, "1 unfinished publication, Continue".

- **Discussions on a passage** (like WeChat Reading): readers select a passage in a publication and start a discussion. Passages with discussions get a dotted gold underline and a count. Tapping it opens the passage with its thread, where the publisher's replies are marked. The publisher can turn discussions off per publication. Today's private "ask the publisher" questions become part of this.

- **Notifications**: one list, opened from the bell in Profile: new publications from communities you follow, discussions and replies, new followers, saves, and "finished reading" for your own files.

- **View file** is the document itself, drawn page by page. There is one file, never an "original" and a copy. "What dore read" is for testing only and appears in a file's menu only when "Show what dore read" is on in Settings.

- **My Space**: each file shows its name, nickname, format, pages, tables or images, and the date added, with no description. Stacks are groupings: adding a file to a stack never moves or copies it. The same file still has its own chat and also joins the stack's chat, and its row shows which stacks it is in. A round + at the bottom right offers Add a file, Paste text and Camera.

- **Home**: the greeting uses your profile name and the time of day. The middle stays empty for the logo or artwork later.

- **Publishing checks depend on the category.** Book: "I wrote this book, or I have permission to share it". Notes: "These are my notes, or I have permission to share them". Notice: no rights check; it shows who it's posted as, with Notify followers and Pin to the top until a date. Form: Readers can download and print it. Other: the general rights check. "Readers can save a copy offline" and "Allow discussions" are available for every category. Your "Other" category is kept.

- **Covers**: profiles and communities get a wide cover photo with the profile picture over it, like Facebook. Publications keep a tall, book-shaped cover. That shape fits three across a shelf or a row in Discover, and it says "document" at a glance. A wide cover on every post would make each card twice as tall and the feed slow to scan. Where a community is shown, its wide cover heads its page.

### Decisions from your third review

- **Reactions on passages and publications.** Tap to mark "Understood", with a short burst animation and a haptic tick. Press and hold to choose from five: Understood, Love, Important, Doubt, Thanks. Each passage shows its counts under it. Doubts are the useful signal: publishers see where readers are stuck.

- **Activity replaces Notifications** and is about documents, not people. Each card is one document: on your shelf, what happened to it (discussions on which chapter, doubts on which page, saves, replies to you); from your communities, new publications and replies on passages you reacted to or discussed. Each card opens straight at the passage. Two filters: On my shelf, From my communities.

- **My Space rows**: the name and one date on the first line, then format, pages and tables, then the @nickname and \#stacks together as small tags. The date shows once, as Today, Yesterday, or 10 Dec. Stacks scroll sideways at a fixed size, with See all.

### Sign-in, account and first-run setup

- **Two ways to sign in.** Continue with Google, or Continue with email. Email uses Firebase Authentication: create an account with email and password, or sign in to an existing one, on the same screen.

- **Password rule.** At least 10 characters, not a common or leaked password, and not your email, with a strength meter that updates as you type. This follows current guidance (length over forced symbols). Forgot password sends a reset link by email.

- **Email verification.** dore sends a confirmation link. You can use your own files right away; Community (publishing, discussions, following) unlocks once the email is confirmed, which keeps spam accounts out.

- **Setup after the first sign-in.** One short screen: photo (optional; Google's is used if you signed in with Google), name, @username checked live for availability, and where dore keeps your files. It runs once; everything can be changed later in Settings.

- **The cloud choice.** Two equal options, "Keep everything on this phone" and "Use the cloud for better answers", with neither selected. Continue stays off until you pick, and a link explains what the cloud stores and for how long. Under India's DPDP Act, consent has to be a clear, affirmative choice, so a pre-ticked option or a default of "on" would not count. Settings has "Where files are kept" to switch at any time; switching to the phone deletes the cloud copies.

- **Delete account and all data.** In Settings. It removes your profile, publications, discussions, cloud files and your sign-in, after one confirmation. Files on the phone stay unless you choose to remove them too.

Screens 18 to 20 on the canvas, and the updated Settings (screen 8).

## Talk to dore (English first)

A full-screen voice conversation like Claude's voice mode: you speak, dore answers out loud from your documents, with live captions and the conversation saved into the chat. You can interrupt by tapping or speaking, mute the mic, and end with one tap. It works on the whole library or one document (it shows which, like @bank). Speech is recognised and spoken on the phone itself, so documents never leave it. It needs an offline English voice installed, and the app will offer to install one the first time.

## What the five repos taught

| Repo           | What it is                                                                                      | What I'm taking                                                                                                                                             |
|----------------|-------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------|
| AuditMyCV      | Shows a CV the way ATS software reads it, with four extractors side by side                     | The "What dore read" idea itself, and its checks for columns read in the wrong order, detached dates and missing contact details                            |
| Resume-Matcher | Turns an uploaded CV into a fixed set of fields with an AI model                                | A fixed field list per document type, checked before saving. dore stays offline, so the fields come from rules and the on-phone reader, not an online model |
| Huly platform  | Large work platform; its document service pulls structured data out of uploaded files at import | Do the extraction once at import and store it, instead of on every question                                                                                 |
| acenji/ats     | Matches CV keywords to a job ad, with a confidence level on each match                          | A confidence level on each extracted field, so weak ones are shown as "not sure" in What dore read                                                          |
| PaperOtter     | Offline PDF toolkit with the same four steps in every tool                                      | Calm, private, offline feel, and consistent steps for import and publish                                                                                    |

## Order of work

1.  Engine: reading order, document profile, profile questions, your statement as tests.

2.  Community fixes: "null" drafts, find and fix the upload error, pull-to-refresh.

3.  Navigation: back stack, predictive back, swipe tabs, open on home with keyboard closed.

4.  One chat per document, the document menu, My Space and the new home with the Claude-style message bar.

5.  What dore read (structured view) and the blank-page check for originals.

6.  Sign-in with Google or email, first-run setup with the cloud choice, profile, followers and following lists, and the full Settings with Delete account.

7.  Talk to dore.

8.  Build here, test on an emulator where possible, and give you an APK to install after each of steps 1 to 3 and at the end. Push to GitHub only when you say so.

## What I need from you

- **The signing key and password used for 0.8.0**, so a build from here installs over the app on your phone without uninstalling, and Google sign-in keeps working. Otherwise each local build must be signed with a new key, whose fingerprint has to be added in Firebase once.

- **The google-services.json file** (Firebase console, Project settings, Your apps, Android). It's a GitHub repository variable, which I can't read from here.

- **Your approval of this plan and the screens**, or what to change.
