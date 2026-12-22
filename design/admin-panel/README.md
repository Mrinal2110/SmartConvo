# Admin panel redesign

`clickable-design.html` is the design Bru approved on 22 Dec: open it in a browser, everything in it is made up.
The real panel built from it is in `console/` (how to run it is in `console/README.md`).

## Done
- All 14 pages, access for many people at once, saved groups, the two QR codes and their numbers, app controls.
- Checked against the real server code on a throwaway local database: every page as admin, the moderator pages, and the main actions.

## Not done
- Bru hasn't approved the built panel yet. Nothing here is live: don't merge or deploy it before that.
- The server work this branch contains must go live before the panel, or together with it.
- The QR codes haven't been scanned with a phone. The Community code needs an app build that carries it.
- Google sign-in was replaced by a stand-in during the checks, so the real sign-in needs one try.
- Not tried against the real server: erasing an account, disabling one, and file uploads in From dore.

## Agreed with Bru
- Only admins have Community. Everyone else gets it from an admin or from the Community QR code.
- No limit on how far the Community QR code spreads; the panel shows how many and where.
- Only people Bru adds go into a saved group. No live phone view.
