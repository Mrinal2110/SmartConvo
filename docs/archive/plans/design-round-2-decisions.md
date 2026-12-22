# dore design: decisions and answers

Dec 21, 2026 · @Bru

## Answers to your questions

These come from reading the live code (0.9.91) and running tag chat on test files. Bookmark and repost were not tried on a real phone.

| Question                                 | Answer                                                                                                                                                                                                                                    |
|------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Why does bookmark work only sometimes?   | The tap is sent to the cloud, and if that fails the icon quietly flips back. Leaving Home quickly can cancel it, and so can tapping while Home is still loading. It also never reaches My Space, so it can look lost even when it worked. |
| Does repost work?                        | Only as a counter. The number goes up and the post ranks a little higher, but nobody is shown it.                                                                                                                                         |
| Circles or squares?                      | Drop the circles. A circle says “this is a person”, and dore is about documents. Show a square file mark, the source’s name, a verified tick, and how many people found it useful.                                                        |
| Why do chats look bold and too big?      | Each answer in a tag chat has a large logo, a full-width card and its source repeated in large bold type. The prototype uses regular weight, small bubbles and small grey details, closer to WhatsApp.                                    |
| Is 2 seconds right for hold to delete?   | For one file it will probably feel slow, because Undo already protects people. I suggest about 1.2 seconds for a file and 2 seconds for deleting an account or everything. The prototype has 1, 1.5 and 2 seconds to compare.             |
| Should the list drop in every time?      | No. Only the first time My Space opens after the app was closed, and for a file that was just added. Repeated every visit, it becomes a delay.                                                                                            |
| What happened with the skeleton handoff? | I found nothing recorded under that name in the code or in the part of this project I could read. If you mean grey placeholders that turn into the real content, only Home has them. About ten other places still show a spinner.         |
| Why does the paper plane get stuck?      | It moves once per step, not by real progress, so it stops during long steps. It also redraws the screen constantly, which can make slower phones stutter.                                                                                 |

## Decisions noted

Each of these can be tried in the [clickable prototype](https://claude.ai/artifact/EYd42T9KEDwwipmcjLGUfi) unless the row says otherwise.

### Visual rules for every screen

- Text starts at the left. Long names wrap, and nothing overlaps.

- Icons come from one set, Lucide.

- Real names, photos and words. No placeholder text.

- Black and white first, color last. No gradients behind text.

- Tiles fit on one line, and labels have 1 or 2 words.

- The same space sits above every section header, and there are fewer lines between things.

- One card style. Photos have two shapes: tall and wide.

- The status bar matches the screen, and buttons stay above the keyboard.

- Settings are grouped. Dates read the way people say them.

- Every button shows a press.

- The app icon is the real one: the word dore in white on black.

### Home and My Space

| Area         | Decision                                                                                                                                                                                                                                                                                                                                                                                                                                           |
|--------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Bookmark     | Belongs to a file, never to a post. If a post has three files, only the one you pick goes to My Space, marked with the community it came from. Nothing is downloaded. Undo is offered.                                                                                                                                                                                                                                                             |
| Download     | A button in the file’s details, one file at a time. If the owner doesn’t allow it, the button isn’t there and Read and Save fill the row. There are no checkboxes on Home.                                                                                                                                                                                                                                                                         |
| Ask          | Gone as a word. Chat is only in My Space, where tapping a file opens it. Home, community pages, profiles and the reader have no chat. Read is in the chat’s options menu.                                                                                                                                                                                                                                                                          |
| Camera       | Removed for this release, with no photo or image uploads. Pictures inside a document are fine.                                                                                                                                                                                                                                                                                                                                                     |
| File details | In My Space, the row itself grows into the details and the others move down. Everywhere else, tapping a file brings its details up from the bottom: name, pages, how many people opened it, comments, words, reading time, tables, pictures and keywords, then Save to My Space, Read and Download. On your own files it shows how many found it useful and saved it, with no Save. Facts about the file only, never amounts, names or statements. |
| Search       | The icon unrolls into a box and pushes the title aside, then folds back.                                                                                                                                                                                                                                                                                                                                                                           |
| Menus        | Grow out of the button that was tapped.                                                                                                                                                                                                                                                                                                                                                                                                            |
| Delete       | Press and hold, with a bar filling up. Letting go cancels. Undo follows.                                                                                                                                                                                                                                                                                                                                                                           |
| Dock         | Raised above the page, in the same place on every page, with a solid marker that slides to the current tab. Other icon buttons get a raised square behind them.                                                                                                                                                                                                                                                                                    |

The bulb lights up with a glow, a ring and rising embers. Repost has its half turn and rings. Both play once when turned on, and the console can change or switch them off. The logo is always the drawn dore mark, never typed in a font.

The \# button opens the 150 most used hashtags across all uploads, grouped by kind of community, with a search box. People pick up to 21 and tap the tick at the top. They are on Home straight away, with no animation. They sit at both edges of Home, light up for the posts on screen, and never cover each other. Tapping one shows it in the dock. Gray shapes hold the page while its posts arrive, then the posts fade in. Tapping it there sends it back to the edge. With none picked, Home shows every post, newest first.

### Sign in and the locked Home

Google is the only account, and My Space opens straight after it. The first tap on Home asks for hashtags, then shows 20 posts that can only be looked at. After the last one, or a tap on a post, “Open your feed” comes up. It shows the name and email from Google to confirm, and asks once for mobile, country, state and city. After that the app starts on Home. Signing out clears Home. The page behind the panel goes blurry, and the keyboard stays closed until a box is tapped. Community isn’t shown until an admin allows it for that person, and then the dock stretches to make room. The [lock plan](https://claude.ai/artifact/3vWK6CLvhFGJM7fcbi1f2C) has the details.

### Chat

| Area             | Decision                                                                                                                                                                                                                                                                                                                                                         |
|------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Spotlight switch | In the app’s Settings, on by default. The chat has one options menu with Read file and Clear chat. Off gives a plain chat. On keeps the page blurred behind the messages, and only the line that answers the question turns sharp. The chat screen never changes: the page behind glides to the next line. It must never show on another page, such as My Space. |
| Reopening a chat | Counts as a new visit. The page is blurred again and nothing is lit until the next answer. Old messages stay.                                                                                                                                                                                                                                                    |
| Chat with a tag  | One line sits under each answer: “2 files”. Tapping it springs open the details for each file: page, paragraph, line and the exact words. The other messages move down. Close, or starting to type, folds it back. The details don’t link anywhere. The files are blocks at the top that swipe sideways. They show names only and can’t be tapped.               |

### Communities and publishing

| Area                         | Decision                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
|------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| A post                       | A description and its files. No separate title. Who posted it is on the left, and “2 hours ago” is on the right. The description reads as a short bold headline. The files come under it, then one thin line before the bulb and Repost. Several files show as one big number. Tapping it opens them all from the bottom, in one strip to swipe through, and the post never changes size. Whatever opens this way blurs the page behind it.                                                                                                |
| New post                     | Description and files. Files can be added, reordered and taken out. Nothing else is asked, except which community when the person has more than one.                                                                                                                                                                                                                                                                                                                                                                                       |
| Uploading                    | No paper plane. A real percentage, then the system reads the file and its keywords appear one by one.                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| Who follows whom             | Only people follow. Following a person brings posts from all their communities. Following one community brings only that community’s posts. A community can’t follow anything.                                                                                                                                                                                                                                                                                                                                                             |
| Community tab                | Discover, Following (people and communities), Yours (the ones you made). Content slides in the direction you move.                                                                                                                                                                                                                                                                                                                                                                                                                         |
| Community page               | Its own photo, then files, followers, useful and doubts. Photos are cropped to one of two shapes. A wide one goes across the top, and a tall one sits on the left with the name on its right. Three tabs: Files, Doubts, Questions. Doubts are about a file. Questions are about the community.                                                                                                                                                                                                                                            |
| Profile                      | One scrolling page with no tabs. One large photo with nothing written on it, that blurs away behind while the name comes up. There is no photo until the person adds one, and the Google photo is never used. Under it come the full name, the username, one line on what the person shares, the place, followers, following and useful, communities, own analytics, doubts and activity. One button (Post files, or Follow on someone else’s page), with its color taken from the photo. Following lists people and communities together. |
| Own analytics                | Only the owner sees it. New followers, found useful, kept and doubts, this week against the week before, and the documents people react to most. Counts only, never who.                                                                                                                                                                                                                                                                                                                                                                   |
| Community and profile header | One scroll-away motion on every page. Each part at the top fades and blurs as it reaches the edge, then the name settles into the top bar. On Home, My Space and Community, the whole top bar leaves together on the way down and comes back together on a small scroll up.                                                                                                                                                                                                                                                                |
| Creating a community         | Two short steps. First the photo, name, kind and what it is about. Then your role (Staff, Member, Reader), what readers can do (Read, Ask, Download) and one promise to post only documents it may share. An official link is optional and only needed for the verified mark. Posts never ask these again.                                                                                                                                                                                                                                 |
| Reader                       | Keeps the original’s headings, numbering, columns and tables, so everyone sees the same document. Tapping a passage opens its comments. The list scrolls, and the box to add one stays in place.                                                                                                                                                                                                                                                                                                                                           |
| Activity, Saved, uploads     | No book covers or large images. Compact rows. Saved moves into My Space.                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| Loading                      | Grey rows in the exact shape of what is coming, everywhere, in place of spinners.                                                                                                                                                                                                                                                                                                                                                                                                                                                          |

### Admin console

Plain panels in the same card style as the app, with a live phone beside the controls. App look is grouped into Posts, Buttons, Limits, Files, Motion, Chat and Access. Posts has the headline size. Limits has the number of posts before sign up and the communities for each account, 3 to start with. The prototype shows Overview, App look and Reports. The other console pages would follow the same style.

## Tag chat test

I ran the app’s real tag chat on two test rent agreements, one from 2025 and one from 2026. The numbers were right, but comparing isn’t dependable yet.

| Question                                    | What the app said today                          | Problem                                   |
|---------------------------------------------|--------------------------------------------------|-------------------------------------------|
| Compare the monthly rent in both files      | Rs. 19,500, and an older version says Rs. 18,000 | The second document is hidden behind “+1” |
| Which file has the higher security deposit? | Rs. 39,000                                       | Never says which file                     |
| What is the notice period?                  | 60 days, and the older one says 30 days          | The second document is hidden behind “+1” |

In a second run with shorter versions of the files, the comparison used only the 2025 file and ignored 2026. So this needs a fix in how answers are found, as well as a new layout.

## Reading text inside pictures

Today the app reads pictures only on PDF pages that have almost no typed text, up to 30 pages. If a page has typed text and also a picture with words in it, those words are missed.

The plan:

1.  On every page, find the picture areas and read the text inside them, on the phone.

2.  Do the same for pictures inside Word files and slides.

3.  Keep where each piece of text sits on the page, so chat can answer from it and Spotlight can light the right spot.

4.  Mark it as text only. The picture itself is not redrawn.

5.  Run the same reading on community documents, which skip it today.

This makes adding a file slower. How much slower needs measuring on a real phone.

## Suggested build order

1.  **Fix what is unreliable:** bookmark into My Space, tag comparison, upload progress.

2.  **Chat:** Spotlight switch, page 1 on reopening, smaller text and bubbles.

3.  **My Space:** expanding file details, search, menus, hold to delete, no Camera.

4.  **Publishing:** community questions, new post form, Read, Ask and Download access.

5.  **Reader and picture text:** original layout, tables, reading inside pictures.

6.  **Look and motion:** dock, tabs, headers, grey placeholders.

7.  **Console:** new style and grouped controls.

## Still open

- How long to hold for delete, after you have tried the three timings.

- Who checks a community’s proof before it gets the verified tick.

**Settled on 21 December:** Repost stays a count, as it works today. The number goes up and the post ranks a little higher, and it isn’t shown to followers.

## What the server does for this design

The additions are written and pass their tests on a test copy of the database. They are on the branch claude/project-thread-asrv03 and are not live. The phone app doesn’t use them yet. Single files can now be saved, each person counts once when they open a file, and each file has its own keywords. Scans have no keywords yet.

| Part of the design                                         | Server                                                                                                                              |
|------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------|
| Follow a person or one community                           | Already worked. A test now covers both.                                                                                             |
| Post with only a description and files                     | Added. The title is taken from the file’s name.                                                                                     |
| Access and the rights promise, set once per community      | Added. A community made before this has to confirm the promise once.                                                                |
| Keywords after upload                                      | Already worked for typed files. The reply now includes the words it found. Scans and photos still give none beyond the description. |
| Community poster                                           | Added. The picture’s shape is saved too, so the app knows which layout to use before it loads.                                      |
| Documents, followers, useful and doubts for each community | Added.                                                                                                                              |
| Doubts tab, Questions tab with answers                     | Added. A new question doesn’t send an alert to the owner yet.                                                                       |
| Own analytics                                              | Added.                                                                                                                              |
| Role and proof when creating a community                   | Added. Staff only, in the data the console reads. The console page doesn’t show it yet.                                             |
| Reader keeping tables and layout                           | Not started. The phone app has to change for this.                                                                                  |

The phone app has one fix from this work, on the same branch and not in a release yet: pages stay solid while they slide, so the Spotlight page no longer shows through on My Space. The rest of the design is not in the app yet.
