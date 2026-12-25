# The app design

**`dore-app-0.9.96.html` is the newest: every page of the app and of the admin panel, before and after 0.9.96.** Download it and open it in
a browser. Everything in it is made up.

`dore-app-24-december.html` is the app before it, 0.9.95 (build 123).

`clickable-design.html` is round 4 of 23 December 2026, the design before it.

New in round 4: round icon buttons and a new pill, a hashtag page with two tabs, Community behind the # in the pill with cards the
owner colours, one box for code, linked folders, a sign-in page with words only, a small bookmark, profile pictures on posts, simple
comments, and Report under the three dots of a post. Removed: voice settings, Clear chats, Doubts and Questions.

`earlier/` holds every step, so the choices can be followed:

| File | What it tried |
|---|---|
| `01-first-0.9.95-design` | The first 0.9.95 design |
| `02-trial-pictures-and-links` | Small pictures on posts, and links that open without the app |
| `03-trial-fixed-hashtags` | Hashtags that stay beside their post |
| `04-round-2-built-in-the-app` | Round 2. **The app on main was built from this one** |
| `05-article` | Reading an article |
| `06-hashtag-and-user-pages` | A hashtag's page and a person's page |
| `07-two-ways-to-post` | Write or add a file. Replaced by 09 |
| `08-article-posters` | Articles on Home as a poster, @usernames, the time in the button row |
| `09-files-in-my-space` | Files live in My Space, New post only writes articles |
| `10-explore-hashtags` | Hashtags by category, with swipe pages and dots. Replaced by 13 |
| `11-first-picks-1`, `12-first-picks-2` | First hashtags for a new person. Replaced by 14 |
| `13-rolling-hashtag` | The round # that rolls, three tabs, numbers, no downloads |
| `14-first-picks-3` | Sign in, one details page, 7 hashtags, Home |
| `15-final-23-december` | Joined 13 and 14. Approved on 23 December, then replaced by round 4 |
| `home-page-only` | Only Home from 10, without the side menus |

`checks/` holds the browser checks (Playwright). They were written for 13 to 15 and are not updated for round 4. Run one with `node hashtag-page.js`, and add `dark` for the dark look.
