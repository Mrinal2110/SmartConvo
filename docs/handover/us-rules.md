# The US rules (branch `claude/us-rules`)

Built on main `8264828`. Nothing here is live. It goes to main only after the owner has seen the screens and said yes.

## Built
- App: the age question before sign-in, the box to agree, one question for accounts from before, blocking in Settings, Report on comments, people and photos.
- Server: `agree.py`, `blocks.py`, `erase.py`, `takedown.py`, `legal.py`, and the 48-hour reports in `api.py`.
- Titles of posts from a community that staff hid no longer show in lists.

## Left
- [x] Panel: reports about comments and people, the 48-hour ones first, removal requests, the four blanks of the legal texts.
- [x] Tests on this branch: 376 server and 27 panel tests pass, and 257 of 258 app tests. The one that fails is `cityAndCountryAreAChoiceInSettings`, which waits for the choice below.
- [ ] The owner's yes to the screens.
- [ ] City, state and mobile number: this branch no longer asks for them. The owner decides whether that stays. With them went the switch "Show my city and country" in Settings (`PUT /me/place`), and `PUT /me/premium`, which no app uses. The panel still has its city column, its city chart and "Show number", which stay empty until this is decided. The old code is in `8264828` (`Account.kt`, `CommunitiesEntry.kt`, `api.py`, `FeedGate.kt`, `admin/users.py`, `admin/grants.py`).

## When it goes live
- Server and app go out together. An older app is answered `agree_first`.
- New collections: `blocks`, `legal_versions`, `removal_requests`, `evidence`. `removal_requests` is in the automatic deletion list of `cloud/deploy/setup-gcp.sh`, so run that script again.
- Fill in the four blanks in the panel under Policies.
- The public pages `/privacy`, `/terms`, `/delete-account`, `/remove-content` and `/child-safety` need the site's paths switched on.
