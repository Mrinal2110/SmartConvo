# Admin panel redesign

**`dore-admin-panel-24-december.html` is the newest: the panel as it is on main since 24 December 2026.** Community is open to everyone,
so giving access person by person, the groups and that switch are gone. The notes below are from the rounds before it.

**Newest, 23 December:** `clickable-design.html` is now round 3: one-line rows, tabs, use against the caps, posting as Dory, and ticks
that people apply for. Bru approved it and asked for it to go live the same day; it is built in `console/`. Applying for a tick has a
server call but no app screen yet. `checks/round3.js` runs the built panel against the real server code with emulators.
The notes below were written for the rounds before it.

**23 December:** the panel is live, and `earlier-design-2.html` (removed, see `docs/REMOVED.md`) is round 2, which adds the "List speed" slider
for hashtags. The design before it is `earlier-design.html`. The notes below are from 22 December.

`earlier-design.html` (removed, see `docs/REMOVED.md`) is the design Bru approved on 22 Dec.
The real panel built from it is in `console/` (how to run it is in `console/README.md`).

## Done
- All 14 pages, access for many people at once, saved groups, the install QR code and its numbers, app controls.
- Checked against the real server code on a throwaway local database: every page as admin, the moderator pages, and the actions, including
  disabling and erasing an account, taking away a staff role, and uploading a PDF, a text file and a picture.

## Not done
- Bru approved the built panel on 22 Dec, after the change to one QR code. Nothing here is live yet: going live needs its own yes.
- The server work this branch contains must go live before the panel, or together with it.
- The QR code hasn't been scanned with a phone.
- Google sign-in was replaced by a stand-in during the checks, so the real sign-in needs one try.

## Agreed with Bru
- Only admins have Community. Everyone else gets it from an admin.
- One QR code installs the normal app for everyone (this replaced two codes on 22 Dec). No limit on how far it spreads; the panel shows how many and where.
- Only people Bru adds go into a saved group. No live phone view.

## Where it stands (22 Dec, after the second check)
Nothing is merged to main, deployed or released. This branch contains `claude/project-thread-aw10cm` up to `9bf2fae`.

Next steps, in order:
1. Done: the panel works against the one QR code server (`5833659`).
2. The app build work takes this branch in.
3. Put the server live, then the panel (workflow `deploy-console.yml`, started by hand), only with Bru's yes.
4. Sign in once with the real Google account, then scan the QR code with a phone.

`checks/` holds the throwaway scripts used for testing, as they were. They have paths from the test machine
(`/tmp/srv`, `/tmp/ct`, `/home/user/smartconvo`) that need changing. `live.py` fills a local Firebase emulator with
made-up people and serves the real admin API; `lt.js` opens the panel against it with a stand-in for Google sign-in.
