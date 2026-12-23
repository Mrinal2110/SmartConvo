# dore design: handoff note

Last updated: 22 December 2026, design round 5. The pause of 22 December is over, and every screen was checked again. See "Where it stands" below.

Read this first if you work on dore in another project. It says what the design is now, what is built and what isn't.

## The files

| File | What it is |
|---|---|
| `design/prototypes/dore-prototype.html` | The clickable prototype. Open it in a browser. It has the phone in light and dark, and the admin console. |
| `design/prototypes/versions/` | Four looks for the same app: 1 Current (the same as the prototype above), 2 Headline, 3 Paper, 4 Blocks. **Build from version 1 until one is picked.** Only the look differs. |
| `docs/DESIGN-DECISIONS.md` | Every design decision, with the reasons and the open questions. |
| `docs/DESIGN-HANDOFF.md` | This note. |
| `docs/POLICIES-DRAFT.md` | Privacy policy and terms, a first draft. Words in square brackets are for the owner to fill in. A lawyer should check both before launch. |
| `docs/design-pictures/` | Every screen in light and dark, 23 pages each, plus the sign-in page and app icon. |
| `design/brand/glacier/identity/` | The real logo files. Always use these. Never type the name in a font. |

All of it is on the branch `claude/project-thread-asrv03`. It is not merged into `main`.

```
git fetch origin claude/project-thread-asrv03
git checkout origin/claude/project-thread-asrv03 -- docs/DESIGN-HANDOFF.md docs/DESIGN-DECISIONS.md design/prototypes/dore-prototype.html
```

Run the same two lines again to get the latest version. They replace your copies of these three files and touch nothing else.

## Where it stands

- **Confirmed:** on 22 December the owner answered "yes. go ahead" to a message with two open points: confirm the design so it can go to Git, and change the dark theme to a softer matte charcoal. That was read as yes to both.
- **Dark theme:** the prototype has it on every phone screen, and text on 18 pages with their open panels and menus, passed a contrast check of 4.5 to 1. The owner has not seen it yet. The app and the admin panel don't have it.
- **The prototype file is the source.** Edit `dore-prototype.html` directly and copy it over `versions/dore-1-current.html`, so the two stay the same.

Next steps, in order:

1. Show the owner the matte dark theme and change it if they ask.
2. Use the same dark colors in the app (`Theme.kt`, `values-night`) and in the admin panel.
3. In the app, follow "Motion, for every screen" and finish the My Space file card.
4. Later, not now: Discover with the most used hashtags and popular files or posts.

Open questions for the owner:

- On a profile without a photo, should the name stay in the center under the icon? It was centered because of a request that turned out to be about the app icon on the phone's home screen.
- How long to hold for delete, and who checks a community's proof before it gets the verified tick.

### The matte dark colors

| Part | Now | Before |
|---|---|---|
| Page | `#1C1B1A` | `#000000` |
| Card, panel | `#262523` | `#131415` |
| Raised card, icon button, pill | `#302E2C` | `#1C1D1F` |
| Button on a card, chip | `#3C3A36` | `#303236` |
| Text, main button | `#E6E1D8` | `#F5F5F5` |
| Second text | `#AAA49B` | `#A1A1AA` |
| Text on a main button | `#1C1B1A` | `#000000` |
| Line | `#3B3935` | `#2A2B2E` |
| Links, switches, verified mark | `#8AC6EE` | `#78CAFF` |
| Lit bulb | `#E2AB4A` | `#F5B83D` |
| Paper in the reader, and its text | `#242321`, `#DDD8CF` | `#0F1011`, `#DCDEE2` |

Shadows are soft, and nothing glows except the bulb when it is turned on. The app icon stays white on black. The light theme did not change.

## What is built

**Server (written and tested, not live).** In `cloud/smartcloud/communities/pages.py`, with tests in `cloud/tests/test_community_pages.py`:

| Part | Address |
|---|---|
| Community poster (JPEG, PNG or WebP, up to 1.5 MB) | `PUT`, `GET`, `DELETE /communities/{cid}/poster` |
| Own profile photo: add one, read it, or take it away. Without one the answer is 404. The Google photo is never used | `PUT`, `GET`, `DELETE /me/photo` |
| Someone's profile photo | `GET /people/{username}/photo` |
| What readers can do, and the rights promise | `POST /communities/{cid}/settings` |
| Documents, followers, useful and doubts | `GET /communities/{cid}/stats` |
| Doubts tab | `GET /communities/{cid}/doubts` |
| Questions tab | `GET`, `POST /communities/{cid}/questions` |
| Answer or remove a question | `POST /questions/{qid}/answer`, `DELETE /questions/{qid}` |
| Own analytics | `GET /me/analytics` |
| Save one file of a post, or take it out | `PUT`, `DELETE /publications/{pid}/save?file=N` |
| The shared hashtag list, in groups | `GET /hashtags` |
| Count a person who opened a file (once each) | `PUT /publications/{pid}/view?file=N` |

`poster_ratio` is the poster's width divided by its height. Above 1.15 the poster is cropped to 8:5 and goes across the top. Otherwise it is cropped to 4:5 and sits on the left with the name on its right. A post needs only a description and its files.

Files are numbered from 0. Each file in a post now comes with `views` and its own `keywords` (empty for a scan). `GET /me/saves` and `GET /me/marks` say which files are saved, in `saved_files`. In `/me/marks`, `null` there means every file, for saves made before this change. Without `file`, saving still covers the whole post, so today's app keeps working.

**Phone app.** One fix is on the branch and compiles, but has not been tried on a phone: pages stay solid while they slide, so the Spotlight page no longer shows through on My Space (`PageMotion` in `app/src/main/java/app/smartconvo/ui/Nav.kt`). The bulb glow and the Repost spin were already in the app.

## What is not built

- The new screens in the prototype. This branch's copy of the phone app doesn't call the new server addresses. The newer app work is on `claude/project-thread-aw10cm`; its note is `docs/handover/app-and-server.md` there. The admin panel is on `claude/project-thread-p6sg1c`, in `design/admin-panel/README.md`.
- Reading text inside pictures, and dependable comparison in tag chat. `DESIGN-DECISIONS.md` has the plan and the test results.
- Still missing in the prototype too: paste text, follow a folder, make a tag, edit a community, delete a post, report something, no internet, and a People page in the console. These wait for the next design round.
- Alerts to the owner when someone asks a new question.
- The console page that shows a new community's role and proof.

## Settled before this design round

These were decided on 18 to 20 December and are in the app's code, mostly in the comments of `HomeFeed.kt`, `SpaceScreen.kt`, `Keywords.kt` and `Dock.kt`. Read those comments before changing a screen. A newer decision in this note wins.

- The top bar on Home is #, the logo and the bell. It hides as one piece on the way down and returns on a small scroll up.
- With a hashtag filter on, # becomes a cross and the dock shows the filter.
- People pick up to 21 hashtags. Use counts are shown only in the console.
- A post carries 1 to 5 hashtags from the shared list, confirmed by the person posting. The post in Home does not show them. Double tap does nothing.
- My Space has no Chat button, because tapping the file opens its chat.
- Swiping a My Space row to the right shows Tag and Delete. The prototype doesn't show this swipe.

## Visual rules, for every screen

Set on 22 December. They win over anything older in this note.

| Rule | How the prototype does it |
|---|---|
| Left align the text | Everything starts at the left. Only button labels, the Home logo, the sign-in page and times beside a name do not. |
| Icons from one set only | Lucide, 1.8 line width. No icon from anywhere else. |
| Real names and photos, no placeholder text | Every sample file has its own words. Empty boxes carry no example text, only what the box is for. |
| Black and white first, color last | Color is kept for the verified mark, links, switches, the highlighted line and the bulb. |
| Tiles short enough for one line, labels of 1 or 2 words | Save, Add file, Top word. Full sentences only in messages. |
| Same space above every section header | 28 above, 8 below. |
| Fewer lines between things | Space separates rows and posts. The one line left is the dotted one between a post's files and its buttons. |
| Long names wrap, never overlap | No name is cut with dots. |
| No gradients behind text | Plain backgrounds, also in the console. |
| One card style everywhere | Corner 18, one shadow, one card color. |
| Photos cropped to the same shape | Two shapes only: tall 4:5 and wide 8:5. |
| Status bar matches the screen | Dark on light, light on dark, and it follows the photo on a profile. |
| Buttons stay above the keyboard | The page gets shorter when the keyboard opens. |
| Settings grouped | Look, Voice, Home, Data, Account, About. |
| Dates like people say them | Just now, 2 hours ago, Yesterday, Sunday, Last week, 8 December. |
| A press state on every button | It shrinks to 95% and dims. Wide rows shrink less. |
| A real app icon | The word dore in white on black: `app/src/main/res/drawable/dore_foreground.xml`. |

## Motion, for every screen

- One thing moves at a time, on one curve. Nothing jumps, and nothing vanishes at once.
- **Closing goes back the way it came.** A panel slides down in 220 ms, a menu shrinks into its button in 140 ms, a note fades in 160 ms. While something leaves it can't be tapped.
- **Changing page:** the new page slides in over the old one in 300 ms, and both keep their full content and a solid background. An open panel or menu travels with its own page. The pill and the plus slide down when a page has no pill, and up again on the way back.
- **Opening a file in My Space:** the whole card grows in 380 ms on (0.32, 0.72, 0, 1). Its height, gap, icon, name and the page's scroll use the same curve. The tapped card stays under the finger and moves up only if it wouldn't fit. When it closes, the facts fade first, while the card shrinks. When another file opens, both cards move together.
- **Lists:** after a delete, an undo or a filter, the rows that stay slide to their new place in 320 ms, and new rows fade in.
- **Tabs:** the old list fades in 110 ms, then the new one comes in from the side that was tapped in 260 ms. They never show on top of each other.
- **Notes** sit above an open panel, never on it.
- While a panel is open, the hashtags at the edges of Home fade out, so no name shows through the blur.
- With reduced motion on, all of this happens at once with no movement.

## The profile page

One scrolling page, with no tabs. A person's page seen by others has the same layout.

- One large photo at the top with rounded corners and nothing written on it. Under it come the name, the username, one line about the person, then the place and since when. On scroll the photo stays behind, blurs and fades while the name comes up, then the name settles in the top bar. There are no small profile pictures anywhere.
- There is no photo until the person adds one. The Google photo is never used. Without a photo there is a plain gray block with the person icon in its center, the name under the icon and the username under the name. On your own page a pencil in the corner adds a photo. With a photo, the pencil opens Choose photo and Remove photo. The button is black without a photo and takes its color from the photo once there is one.
- One line says what the person shares.
- Your own page shows counts only, never file names or anything written in a file. First followers, people you follow and communities you follow, also when they are 0. Then totals for files, pages, words, pictures, tables, topics, time to read, questions asked and files saved. Then the same split between My Space and Community, and the kinds of file. "Only you can see these numbers."
- Topics are the keywords found in a file. A person's page seen by others shows the totals of the files they shared in communities.
- One button: Post files on your own page, Follow on someone else's.
- Other people see the full name, on profiles and on new comments.
- The strip that holds the button is a plain card. No liquid glass anywhere: it runs badly on the ordinary phones people use. What opens over a page only blurs the page behind it. Your own strip shows how many posts are left today, which is the server's daily limit (5 for a new account, 30 later).

Not built: the phone side of changing the photo (shrink it to 1.5 MB, turn it upright, remove its place and camera details, then `PUT /me/photo`); storing the one line and the place; reading how many posts are left.

Photo credits: Aabhas Lall, William Beckwith, Markus Rössel and Fernando Garcia (CC BY-SA, cropped); Element5 Digital, Nic Rosenau, Alexandre Van Thuan and Ramakant Sharda (Unsplash). They are samples for the prototype, not for the app.

## Sign in, the lock and Community

The plan with the server and app changes is in `docs/FEED-LOCK-PLAN.md`, written before Community was locked for everyone except admins. Newer rules in this note win.

The sign-in page has the drawn dore name in the middle, with "Your files, in one place." under it in the Home headline type. Both are centered. The app icon is not on this page.

| Stage | My Space | Home | Community | Pill |
|---|---|---|---|---|
| Not signed in | Closed | Closed | Closed | None, only Continue with Google |
| Signed in for the first time | Open, and the app starts here | 20 posts to look at | Not shown | Two places |
| Details given | Open | Open, and the app starts here | Not shown | Two places |
| Community given by an admin | Open | Open | Open | Stretches to three |

- Google is the only account. The panel is called "Open your feed", never sign up.
- The first tap on Home brings up the hashtags. After the tick, Home shows 20 posts: first the ones with a picked hashtag, newest first, then others to fill the count. The console sets the number.
- These posts can only be looked at. Tapping a file, the bulb, Repost or the bookmark brings the panel up. So does reaching the last post, by itself, once each time Home is opened. Closed, a short line and an Open your feed button stay under the last post.
- It is one limit in total. Picking other hashtags after it brings the panel up, not new posts.
- The page behind the panel goes blurry. The keyboard stays closed until a box is tapped.
- What Google gave is saved as the registration details and shown to confirm: the full name and the email in one block, with a pencil to change the name. First and last name are boxes only when Google left one out.
- The rest is asked: mobile, country, state and city. India is already picked. Closing the panel keeps what was typed.
- An Indian mobile number shows +91 in front and is spaced 98450 12345. A pasted +91, 91 or 0 is taken off. It must have 10 digits, start with 6, 7, 8 or 9 and not be one digit repeated. Another country changes the code in front and takes 6 to 14 digits. Only the form is checked, not whether the number belongs to the person.
- When the details are sent, the panel goes down and the rest of the feed opens under the same posts, at the same place.
- A link or an alert that needs the feed shows the panel first, then goes on to where it was heading.
- Without Community, the community names on Home can't be tapped. If an admin takes Community away, anyone inside it lands on Home.
- Signing out clears Home: the filter, the saved posts and the place on the page. Someone who gave their details before starts on Home when they sign in again.
- When the Community permission is switched on, owners and admins keep Community. Everyone else waits for an admin.
- Anyone whose Home is open can comment on a file they can read, even without Community.
- An account can have 3 communities. At 3, New community is faded and a tap says so. The console sets the number.
- Kinds of community: School, Coaching, Government, Company, Residents, Society, Club, Books, Other.

## Rules to keep

- Hashtags have no flying or dropping animation. Tap one at the edge: the pill stretches to its name (340 ms), the old posts fade out (150 ms), gray shapes in the form of posts hold the page until the posts arrive, then the posts fade in over the shapes. Tapping it in the pill goes back the same way. Tapping fast never leaves two lists on the page. Names at the edges never cover each other.
- With no hashtags picked, Home shows every post, newest first.
- Back returns to the same page, the same tab and the same place on the page.
- The owner of a community answers doubts and questions from the community page. Everyone else sees "Waiting for an answer".
- A page link in a chat shows its line once. It never turns Spotlight back on.
- A typed question gets the closest line in the file, or "I can't find that in this file."
- Two communities can't have the same name.
- A person can follow someone and still stop following one of their communities.
- An upload can be stopped. Every post keeps its own copy of its files.
- In the console, the phone changes only after Publish, and Reset changes nothing until then.

- Chat is only in My Space, where tapping a file opens it. Home, community pages, profiles and the reader have no chat.
- Files are bookmarked, never posts. Only the file someone picks goes to My Space.
- A post reads like a headline: who and when, a short bold headline (21 px, Archivo at 76% width, set by Headline size in the console), its files, one thin line, then the bulb and Repost. Several files show as one big number. One file shows its name, type, pages and a bookmark. Tapping several files opens them all from the bottom, and the post never changes size.
- The reader's hashtags sit at both edges of Home and light up for the posts on screen, as in the app.
- A file's details have Read, Save, and Download only if the owner allows it.
- In My Space an open file has one row of four icon buttons: Chat, Read, Add tag and Delete. Delete works only while it is held, and the button fills up. Letting go early says "Keep holding to delete". Undo follows. A saved file has Details and Remove in place of Add tag and Delete. The facts sit in three columns across the full width.
- Pull the page down on Home for new posts. Past 62 px it refreshes, short of it nothing happens. The new posts open above the others in 460 ms without a jump. With nothing new, a line says so.
- Activity replaces Inbox. The bell is there only for someone who asked or commented, or who posts files. Owners see questions waiting for an answer, new comments, useful counts and new followers. People who asked see answers and replies. Everyone else has no bell.
- A question gets its answer as a phone notification and as a line in Activity. A tap opens the answer. The Notifications switch in Settings stops the notification, not the line in Activity.
- The comments panel in the reader is as tall as its comments need, up to 58% of the screen. After that the comments scroll and the box to add one stays. With no comments it shows only the passage and the box.
- The sign-in line is set like a post headline: Archivo at 76% width, 38 px. Terms and Privacy policy open from there and from Settings. Their text is a draft with words in square brackets to fill in.
- Whatever opens from the bottom blurs the page behind it.
- Spotlight lives only inside the chat with one file. The chat screen stays still and the page behind it moves. It is on by default, and its switch is in Settings under Chat, not in the chat.
- A chat has one button at the top right, the three dots. With a file: Read file and Clear chat. With a tag: Clear chat. Clear chat can be undone.
- In a chat with a tag, its files are blocks at the top with only the type and the name. One file fills the row, two share it, and three or more swipe sideways with the next one showing at the edge. They can't be tapped. To chat with one file, open it from My Space.
- In My Space, tags are blocks in one row that swipes sideways. With no tags the row is gone. From 9 files on, the list is split into This week, Last week and months.
- On Home, My Space and Community, the top bar follows the finger exactly. On Community the title and the tabs move by the same amount, so the space between them never changes. If it stops halfway, it settles open or closed in 200 ms.
- The reader shows the page as it was found in the file: headings, numbering, lines and tables. A sheet is shown as its table.
- Settings has a Testing group until testing is done: What dore read, Accuracy check and Update app (Check now, Downloading with a percentage, Install update). Don't remove it before that. With What dore read on, the chat menu shows the headings, lines and table rows taken from the file.
- Reopening a chat counts as a new visit: the page is blurred until the next answer.
- Only people follow. A community can't follow anything.
- Repost is a count. It is not shown to followers.
- File details are facts about the file only, never amounts, names or statements from it.
- Real user documents are never committed.
