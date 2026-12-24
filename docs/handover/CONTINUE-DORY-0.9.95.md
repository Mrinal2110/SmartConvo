# Dory 0.9.95: continue from here

Written 23 December 2026. Start here from any computer or account. This file is public, so it holds no keys, personal
details or security notes. Those are in a separate private note that only the owner has.

## How to carry on from a new account
1. Sign in to GitHub with an account that can open this repository, and connect it to Claude.
2. Start a Claude Code chat and add the repository `Mrinal2110/SmartConvo`.
3. Attach the private note, `CONTINUE-DORY-0.9.95-PRIVATE.md`, if you have it.
4. Paste this:

> Read docs/handover/CONTINUE-DORY-0.9.95.md and docs/DECISIONS.md. Tell me in five lines what you understood and what the
> next step is. Don't change anything until I say "carry on".

Always start from a fresh copy of `main`. Never push from an older copy on a computer.

To look at the design without Claude: download `design/app/clickable-design.html` and open it in a browser.

## What Dory is
A social network for files and hashtags, for anybody. People post real work (stories, art, comics, code, web pages,
documents), others find it by hashtag, open it, and bookmark it. No followers are needed. No AI-made videos or images.

## Working with the owner
- Bru owns Dory and is not a developer. Use plain English and short answers.
- Be a skeptical co-founder: no flattery, a clear verdict, the strongest objection, one next step, at most 3 questions.
- Change only what was asked. Say plainly what was removed.
- Ask before: updating the live server, sending an app to testers, deleting data, rewriting GitHub history.

## Where everything stands

| Work | State |
|---|---|
| Round 2 design in the app: Home, opening a file, New post, My Space, reader, sign in, settings, shared link pages | **Built, on main.** On no phone yet |
| PowerPoint files open as real slides | **Built, on main.** The server part is live. On no phone yet |
| Better hashtag picking, and finding hashtags people type | **Built, on main.** Not live |
| Server and admin panel | **Live**, from commit `bfd927e` (23 December) |
| 10 common tools for web pages in the box | **Built on its own branch**, `claude/box-as-made` (`44901bc`). Not on main or live, on purpose |
| Everything new in the final design (list below) | **Only designed** |
| Hashtag categories and their plan | **Draft**, not approved |
| Answering questions about files | **Parked**, off GitHub; the owner keeps the backup |

Nothing goes live from a push. "Deploy DoRe backend", "Deploy DoRe Console" and "Communities app build" start only by hand.
The last one can offer the app to testers.

### Only designed: what the app doesn't have yet
The newest design is `design/app/clickable-design.html` (round 4, still under review). The app was built from the older round 2
(`design/app/earlier/04-round-2-built-in-the-app.html`). Still to build, after the owner says so:

1. **New person:** sign in with Google or Facebook, one details page (mobile number optional), at least 7 hashtags, Home.
2. **Hashtag page:** the round # rolls across and brings the page. Tabs: Trending, Following, Saved. Every hashtag is
   listed in its category with posts, reach and engagement.
3. **A hashtag's posts show only on Home.** Tapping a hashtag filters Home. It doesn't add it to the person's picks.
4. **Articles on Home** as a poster with a picture, opening and closing with a soft fade. The time sits in the button row.
5. **My Space** is the only place to add or delete files, with "Post it" on each file. New post only writes articles.
6. **No downloads anywhere for now.** Opening and preview stay. One switch in the design, `DOWNLOADS`, brings them back.

The app still has download buttons, because this was decided after it was built.

### The 10 tools (waiting for the owner's review)
Tailwind CSS, Google Fonts, Font Awesome, Lucide, jQuery, React, Three.js, GSAP, Chart.js and p5.js. The maker's phone
fetches the ones a page names and stores them with the post. Readers' boxes stay without internet. Tested on a phone
simulator, not on a real phone. When approved, update the server before the app.

## Parked
- Answering questions about files.
- Facebook login: drawn, but build it after the first test with real people.
- Ranking posts by Useful and Repost, and a fair first showing for new makers. Today the newest come first.
- A followers number on hashtags. The privacy page promises that people's picks aren't stored.
- Trending, until enough people post.

## Open questions for the owner
1. Are the 12 hashtag categories right? See `design/hashtags/categories-draft.xlsx`.
2. Can the 10 tools join main and go live?
3. If someone deletes a file from My Space while it is posted, does the post go too?
4. If a maker deletes a post, what happens to other people's bookmarks of it?
5. Do My Space files stay only on the phone until posted, as today?
6. From what size should hashtag numbers show? Small ones can make a place look empty.
7. Should words about suicide and self-harm be refused as hashtags, with a link to help? Recommended: yes.
8. Light side and dark side of the feed: build or park?
9. Who are the first 10 people who will post? This matters more than any feature.

## Not proven yet
- The new app hasn't run on a real phone, only on simulated ones.
- The slides need a try with real PowerPoint files.
- No outsider has used Dory yet. Suggested first test: about 30 real files, 5 hashtags, 20 people, two weeks. Go on if 8 or
  more return and 3 or more strangers offer a file. Stop if fewer than 4 return. These numbers are a suggestion.

## The next step
The owner said on 23 December that the design work isn't finished. So: ask what is still missing in the design. Start
building it into the app only after a clear yes.

## Where to find things

| Path | What |
|---|---|
| `design/app/` | The final app design, every earlier copy and the checks. Its README says what each one is |
| `design/admin-panel/` | The admin panel design |
| `design/hashtags/` | Categories (draft), as a spreadsheet and a list, and the plan (draft) |
| `design/pictures/` | Pictures of the design beside the built app |
| `docs/DECISIONS.md` | What the owner decided |
| `docs/HANDOFF.md`, `cloud/README.md`, `console/README.md` | Building, the server and the admin panel. HANDOFF is older: where it differs, this file is right |

| Branch | What |
|---|---|
| `main` | Everything approved |
| `claude/box-as-made` | The 10 tools |
| `claude/connect-hashtags` | On main already, plus one small script that prints the hashtags Dory picks (`11eb700`) |
| `claude/slides-with-design` | On main already, plus two small scripts that compare slides with another program (`723d749`) |
| `claude/round-2-design` | On main already |
| `slides-with-design` | An older copy of the slides work, on main already |
| Other branches | Removed on 24 December 2026; the owner keeps the backup |
