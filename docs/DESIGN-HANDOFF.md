# dore design: handoff note

Last updated: 22 December 2026, design round 4 with Headline-style posts on Home, the printed profile photo and no hashtag animation.

Read this first if you work on dore in another project. It says what the design is now, what is built and what isn't.

## The files

| File | What it is |
|---|---|
| `design/app/clickable-design.html` | **The current app design, final as of 22 December 2026. Build from this one.** Open it in a browser. Everything in it is made up. The files below are earlier rounds. |
| `design/prototypes/dore-prototype.html` | The clickable prototype. Open it in a browser. It has the phone in light and dark, and the admin console. |
| `design/prototypes/versions/` | Four looks for the same app: 1 Current (the same as the prototype above), 2 Headline, 3 Paper, 4 Blocks. **Build from version 1 until one is picked.** Only the look differs. |
| `docs/DESIGN-DECISIONS.md` | Every design decision, with the reasons and the open questions. |
| `docs/DESIGN-HANDOFF.md` | This note. |
| `design/brand/glacier/identity/` | The real logo files. Always use these. Never type the name in a font. |

All of it is on the branch `claude/project-thread-asrv03`. It is not merged into `main`.

```
git fetch origin claude/project-thread-asrv03
git checkout origin/claude/project-thread-asrv03 -- docs/DESIGN-HANDOFF.md docs/DESIGN-DECISIONS.md design/prototypes/dore-prototype.html
```

Run the same two lines again to get the latest version. They replace your copies of these three files and touch nothing else.

## What is built

**Server (written and tested, not live).** In `cloud/smartcloud/communities/pages.py`, with tests in `cloud/tests/test_community_pages.py`:

| Part | Address |
|---|---|
| Community poster (JPEG, PNG or WebP, up to 1.5 MB) | `PUT`, `GET`, `DELETE /communities/{cid}/poster` |
| Own profile photo: choose one, read it, or go back to the Google photo | `PUT`, `GET`, `DELETE /me/photo` |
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

- The new screens in the prototype. The phone app doesn't call the new server addresses yet.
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
| Left align the text | Everything starts at the left. Only button labels, the Home logo and times beside a name do not. |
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

## The profile page

One scrolling page, with no tabs. A person's page seen by others has the same layout.

- One large photo at the top, shown as a white-edged print with the username and place written under it. On scroll the photo stays behind, blurs and fades while the name comes up over it, then the name settles in the top bar. There are still no small profile pictures anywhere else.
- The photo starts as the Google one. The pencil on it opens Choose photo and, after a change, Use Google photo. It never changes the Google account. The button's color follows the new photo.
- One line says what the person shares. The numbers under it come from the server.
- One button: Post files on your own page, Follow on someone else's. Its color is taken from the photo and is the only color on the page.
- The strip that holds the button is a plain card. No liquid glass anywhere: it runs badly on the ordinary phones people use. What opens over a page only blurs the page behind it. Your own strip shows how many posts are left today, which is the server's daily limit (5 for a new account, 30 later).

Not built: the phone side of changing the photo (shrink it to 1.5 MB, turn it upright, remove its place and camera details, then `PUT /me/photo`); storing the one line and the place; reading how many posts are left.

Photo credits: Aabhas Lall, William Beckwith, Markus Rössel and Fernando Garcia (CC BY-SA, cropped); Element5 Digital, Nic Rosenau, Alexandre Van Thuan and Ramakant Sharda (Unsplash). They are samples for the prototype, not for the app.

## Sign in, the lock and Community

The plan with the server and app changes is in the doc "dore feed lock plan".

| Stage | My Space | Home | Community | Pill |
|---|---|---|---|---|
| Not signed in | Closed | Closed | Closed | None, only Continue with Google |
| Signed in | Open | Locked | Not shown | Two places, Home faded with a small lock |
| Details given | Open | Open | Not shown | Two places |
| Community given by an admin | Open | Open | Open | Stretches to three |

- Google is the only account. The panel is called "Open your feed", never sign up.
- Tapping a locked Home shakes the pill a little and brings the panel up. The page behind goes blurry. The keyboard stays closed until a box is tapped.
- It asks for first name, last name, mobile, country, state and city. The names come from Google and India is already picked. Closing the panel keeps what was typed.
- When the details are sent, the panel goes down, the lock opens and the page slides to Home.
- A link or an alert that needs the feed shows the panel first, then goes on to where it was heading.
- Without Community, the community names on Home can't be tapped. If an admin takes Community away, anyone inside it lands on Home.
- Signing out locks Home again for the next person on the same phone.

## Rules to keep

- Hashtags have no flying or dropping animation. Tap one at the edge and it shows in the pill, with only its posts, and leaves the edge. Tap it in the pill and it goes back to the edge. Names at the edges never cover each other.
- With no hashtags picked, Home shows every post, newest first.
- Back returns to the same page, the same tab and the same place on the page.
- The owner of a community answers doubts and questions from the community page. Everyone else sees "Waiting for an answer".
- A page link in a chat shows its line once. It never turns the Spotlight switch back on.
- A typed question gets the closest line in the file, or "I can't find that in this file."
- Two communities can't have the same name.
- A person can follow someone and still stop following one of their communities.
- An upload can be stopped. Every post keeps its own copy of its files.
- In the console, the phone changes only after Publish, and Reset changes nothing until then.

- Chat is only in My Space, where tapping a file opens it. Home, community pages, profiles and the reader have no chat.
- Files are bookmarked, never posts. Only the file someone picks goes to My Space.
- A post reads like a headline: who and when, a short bold headline (23 px, Archivo at 76% width), its files, one thin line, then the bulb and Repost. Several files show as one big number. One file shows its name, type, pages and a bookmark. Tapping several files opens them all from the bottom, and the post never changes size.
- The reader's hashtags sit at both edges of Home and light up for the posts on screen, as in the app.
- A file's details have Read, Save, and Download only if the owner allows it.
- Whatever opens from the bottom blurs the page behind it.
- Spotlight lives only inside the chat with one file. The chat screen stays still and the page behind it moves.
- Reopening a chat counts as a new visit: the page is blurred until the next answer.
- Only people follow. A community can't follow anything.
- Repost is a count. It is not shown to followers.
- File details are facts about the file only, never amounts, names or statements from it.
- Real user documents are never committed.
