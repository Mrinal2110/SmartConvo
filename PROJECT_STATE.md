# PROJECT_STATE

**Continuing from another computer or account? Start with `docs/handover/CONTINUE-DORY-0.9.95.md`.** Decisions are in
`docs/DECISIONS.md`, and the newest design is `design/app/clickable-design.html` (round 4, 23 December 2026, under review and not built yet).

**Direction (owner, 2026-12-23):** "The motive and vision is files and hashtags." Answering questions about files is
parked until it is accurate enough.

- This version is the start of 0.9.95: the 0.9.94 app without chat, Spotlight, Ask, Talk and the answering engine.
- The full 0.9.94 app, its hand-over notes and its test sets are on the branch `parked/question-answering`.
- Unfinished answering work: `parked/qa-exact-lines`, `parked/qa-everyday-papers`, `parked/qa-spotlight-fixes`,
  `parked/qa-reports`, `parked/qa-spotlight-tests`.
- Hashtags are one short shared list, `cloud/smartcloud/communities/hashtags.txt`, with an equal copy in
  `engine/src/main/resources/hashtags.txt`. dore suggests from it and the person posting confirms with a tap.
- The server (`cloud/`) and the console still contain their answering parts; they were not changed.

**This repository is public.** Never commit private or unlicensed documents, or questions quoting them.
Merging to `main`, deploying the server and releasing a build each need the owner's yes.
