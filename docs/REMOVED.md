# What was removed on 25 December 2026, and how to get it back

Bru asked for everything old, duplicate or parked to go, and for a record of it. The app, the server, the admin panel, the
web pages and testers' updates use none of it. The last commit that still has every file below is `071da45`.

To bring back a file or folder, ask Claude for it by name, or run: `git checkout 071da45 -- PATH`

## Files

| Removed | What it was | Why it went |
|---|---|---|
| `design/app/earlier/` (16 files) | Every step of the app's design from 0.9.95, numbered 01 to 15, and the Home page alone | Replaced by `dore-app-24-december.html` (0.9.95) and `dore-app-0.9.96.html`, which stay |
| `design/app/checks/` | Browser checks for designs 13 to 15 | They only fit the removed designs |
| `design/pictures/` | Pictures of an older design beside the app, and PowerPoint in the app | Out of date |
| `design/admin-panel/earlier-design.html`, `earlier-design-2.html` | The admin panel's first two designs | Replaced by the panel that is live |
| `design/prototypes/` | The first clickable prototype and four looks for it | Replaced by the designs above |
| `phonetest/`, `.github/workflows/phone-test.yml` | A small trial app that opened files and web pages on test phones | The app has its own version, checked by `app-phone-check.yml` |
| `docs/windows/`, `docs/WINDOWS.md` | Notes and pictures of the Windows app 0.8.0 | Its code left on 24 December |
| `.github/workflows/screens-report.yml` | Screenshots for a report | It could only start from a branch that is gone |

## Old builds and reports

1,423 stored builds, screenshots and test reports from 6 to 23 December (36.5 GB). These can't be restored, only built
again. `removed-builds.csv` lists each one with the commit it was built from. For 216 of them it gives a few possible commits.
The newest one of each kind was kept.

Those commits belong to branches removed on 24 December, so GitHub may drop them one day. The owner has a full copy in the
project's files: `github-clean-up/safe-copies/SmartConvo-full-copy-25-dec.bundle`. Clone it like a repository with `git clone FILE`,
then use the commit's number.

## Finished branches

All their work is on `main`: `claude/panel-subscribers` (`a3bfc0b`), `claude/post-numbers` (`cbec9d4`), `claude/round-8-design` (`ce61bbf`).

## Old hand-over notes

`docs/HANDOFF.md` and `docs/handover/CONTINUE-DORY-0.9.95.md` were out of date. `PROJECT_STATE.md` replaces both. To read them:
`git show 8264828:docs/HANDOFF.md`.
