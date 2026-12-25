# PROJECT_STATE

**Continuing from another computer or account? Start with `docs/handover/CONTINUE-DORY-0.9.95.md`.** Decisions are in
`docs/DECISIONS.md`, and the newest design is `design/app/dore-app-0.9.96.html` (version 0.9.96, looks only; built into the app).

**Direction (owner, 2026-12-23):** "The motive and vision is files and hashtags." Answering questions about files is
parked until it is accurate enough.

- This version is the start of 0.9.95: the 0.9.94 app without chat, Spotlight, Ask, Talk and the answering engine.
- The full 0.9.94 app, its hand-over notes and test sets, and the unfinished answering work were taken off GitHub on
  24 December 2026. The owner keeps the backup.
- Hashtags are one short shared list, `cloud/smartcloud/communities/hashtags.txt`, with an equal copy in
  `engine/src/main/resources/hashtags.txt`. folenzo suggests from it and the person posting confirms with a tap.
- The server (`cloud/`) and the console still contain their answering parts; they were not changed.

**This repository is public.** Never commit private or unlicensed documents, or questions quoting them.
Merging to `main`, deploying the server and releasing a build each need the owner's yes.
