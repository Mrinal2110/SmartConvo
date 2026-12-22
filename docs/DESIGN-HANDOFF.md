# dore design: handoff note

Last updated: 21 December 2026, design round 4.

Read this first if you work on dore in another project. It says what the design is now, what is built and what isn't.

## The files

| File | What it is |
|---|---|
| `design/prototypes/dore-prototype.html` | The clickable prototype. Open it in a browser. It has the phone in light and dark, and the admin console. |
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
| What readers can do, and the rights promise | `POST /communities/{cid}/settings` |
| Documents, followers, useful and doubts | `GET /communities/{cid}/stats` |
| Doubts tab | `GET /communities/{cid}/doubts` |
| Questions tab | `GET`, `POST /communities/{cid}/questions` |
| Answer or remove a question | `POST /questions/{qid}/answer`, `DELETE /questions/{qid}` |
| Own analytics | `GET /me/analytics` |
| Save one file of a post, or take it out | `PUT`, `DELETE /publications/{pid}/save?file=N` |
| The 150 most used hashtags, in groups | `GET /hashtags` |
| Count a person who opened a file (once each) | `PUT /publications/{pid}/view?file=N` |

`poster_ratio` is the poster's width divided by its height. Above 1.15 the poster goes across the top. Otherwise it sits on the left with the name on its right. A post needs only a description and its files.

Files are numbered from 0. Each file in a post now comes with `views` and its own `keywords` (empty for a scan). `GET /me/saves` and `GET /me/marks` say which files are saved, in `saved_files`. In `/me/marks`, `null` there means every file, for saves made before this change. Without `file`, saving still covers the whole post, so today's app keeps working.

**Phone app.** One fix is on the branch and compiles, but has not been tried on a phone: pages stay solid while they slide, so the Spotlight page no longer shows through on My Space (`PageMotion` in `app/src/main/java/app/smartconvo/ui/Nav.kt`). The bulb glow and the Repost spin were already in the app.

## What is not built

- The new screens in the prototype. The phone app doesn't call the new server addresses yet.
- Reading text inside pictures, and dependable comparison in tag chat. `DESIGN-DECISIONS.md` has the plan and the test results.
- Alerts to the owner when someone asks a new question.
- The console page that shows a new community's role and proof.

## Settled before this design round

These were decided on 18 to 20 December and are in the app's code, mostly in the comments of `HomeFeed.kt`, `SpaceScreen.kt`, `Keywords.kt` and `Dock.kt`. Read those comments before changing a screen. A newer decision in this note wins.

- The top bar on Home is #, the logo and the bell. It hides as one piece on the way down and returns on a small scroll up.
- With a hashtag filter on, # becomes a cross and the dock shows the filter.
- People pick up to 21 hashtags. Use counts are shown only in the console.
- Posts carry no hashtags of their own. The lines between posts are one light grey. Double tap does nothing.
- My Space has thin lines between rows and no Chat button, because tapping the file opens its chat.
- Swiping a My Space row to the right shows Tag and Delete. The prototype doesn't show this swipe.

## Rules to keep

- Chat is only in My Space, where tapping a file opens it. Home, community pages, profiles and the reader have no chat.
- Files are bookmarked, never posts. Only the file someone picks goes to My Space.
- A post's files sit in one block. Several files show as a small fan of pages. Tapping it opens them all from the bottom, and the post never changes size.
- The reader's hashtags sit at both edges of Home and light up for the posts on screen, as in the app.
- A file's details have Read, Save to My Space, and Download only if the owner allows it.
- Whatever opens from the bottom blurs the page behind it.
- Spotlight lives only inside the chat with one file. The chat screen stays still and the page behind it moves.
- Reopening a chat counts as a new visit: the page is blurred until the next answer.
- Only people follow. A community can't follow anything.
- Repost is a count. It is not shown to followers.
- File details are facts about the file only, never amounts, names or statements from it.
- Real user documents are never committed.
