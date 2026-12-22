# dore 0.9.3 plan (agreed with Bru, 2026-12-16; not started)

## Privacy screen (Settings > "Privacy and who can ask me")
Glacier style, saved on the profile in the cloud, enforced by the server (and rules), not only the app.
- Who can ask about my shelf: Everyone / Followers / Only me. Bru: Followers (people who follow you), not "people I follow back".
- Who can start discussions on my publications: Everyone / Followers / Nobody. Bru: Followers.
- Show my followers and following lists: On / Off toggle. Bru: yes, include it.
Needs backend tests and a redeploy.

## Launch screen
Replace the eyes-on-black splash with the "d." monogram on the Glacier background (light #F4F8FE / navy #0C1421 by theme).

## Open from 0.9.2
- Admin page needs the DORE_WEB_API_KEY GitHub variable.
- Untested live: cover upload, posting a discussion, reactions.
- Analytics: design only, coming soon.
- PR 17 merge into dore/beta waits for Bru.
