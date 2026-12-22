# Admin panel redesign

`clickable-design.html` is the design Bru approved on 22 Dec: open it in a browser, everything in it is made up.
The real panel built from it is in `console/` (how to run it is in `console/README.md`).

## Done
- All 14 pages, access for many people at once, saved groups, the two QR codes and their numbers, app controls.
- Checked against the real server code on a throwaway local database: every page as admin, the moderator pages, and the actions, including
  disabling and erasing an account, taking away a staff role, and uploading a PDF, a text file and a picture.

## Not done
- Bru hasn't approved the built panel yet. Nothing here is live: don't merge or deploy it before that.
- The server work this branch contains must go live before the panel, or together with it.
- The QR codes haven't been scanned with a phone. The Community code needs an app build that carries it.
- Google sign-in was replaced by a stand-in during the checks, so the real sign-in needs one try.
- The app side merged in here doesn't compile yet; `docs/handover/app-and-server.md` says why. The panel doesn't depend on it.

## Agreed with Bru
- Only admins have Community. Everyone else gets it from an admin or from the Community QR code.
- No limit on how far the Community QR code spreads; the panel shows how many and where.
- Only people Bru adds go into a saved group. No live phone view.

## Where it stands (22 Dec, after the second check)
Nothing is merged to main, deployed or released. This branch contains `claude/project-thread-aw10cm` up to `9bf2fae`.

Next steps, in order:
1. Bru's yes on the built panel (`pictures/`, made-up people).
2. The app build work takes this branch in.
3. Put the server live, then the panel (workflow `deploy-console.yml`, started by hand), only with Bru's yes.
4. Sign in once with the real Google account, then scan both QR codes with a phone.

`checks/` holds the throwaway scripts used for testing, as they were. They have paths from the test machine
(`/tmp/srv`, `/tmp/ct`, `/home/user/smartconvo`) that need changing. `live.py` fills a local Firebase emulator with
made-up people and serves the real admin API; `lt.js` opens the panel against it with a stand-in for Google sign-in.
