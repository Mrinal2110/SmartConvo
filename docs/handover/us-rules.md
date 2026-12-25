# The US rules (branch `claude/us-rules`)

Built on main `8264828`. Nothing here is live. It goes to main only after the owner has seen the screens and said yes.

## Built
- App: the age question before sign-in, the box to agree, one question for accounts from before, blocking in Settings, Report on comments, people and photos.
- Server: `agree.py`, `blocks.py`, `erase.py`, `takedown.py`, `legal.py`, and the 48-hour reports in `api.py`.
- People in India: the details page asks which country they live in (the phone's SIM card suggests it), one name is enough, a report from India about a nude picture has 2 hours instead of 48, and the terms name a grievance contact for India.
- Whoever reports a post, comment, photo or person stops seeing that person until staff decide (`blocks.py`, "paused"); it goes one way, and the reporter can block for good. Posts of the team (official communities) hide nobody. A push about a new post in a community the reporter subscribes to can still arrive.
- Titles of posts from a community that staff hid no longer show in lists.

## Left
- [x] Panel: reports about comments and people, the 48-hour ones first, removal requests, the four blanks of the legal texts.
- [x] Tests on this branch: 378 server and 27 panel tests pass, and 260 of 261 app tests. The one that fails is `cityAndCountryAreAChoiceInSettings`, which waits for the choice below.
- [ ] The owner's yes to the screens.
- [ ] City, state and mobile number: this branch no longer asks for them. The owner decides whether that stays. With them went the switch "Show my city and country" in Settings (`PUT /me/place`), and `PUT /me/premium`, which no app uses. The panel shows the country where it showed the city, and "Show number" stays empty until this is decided. The old code is in `8264828` (`Account.kt`, `CommunitiesEntry.kt`, `api.py`, `FeedGate.kt`, `admin/users.py`, `admin/grants.py`).

## When it goes live
- Server and app go out together. An older app is answered `agree_first`.
- New collections: `blocks`, `legal_versions`, `removal_requests`, `evidence`. `removal_requests` is in the automatic deletion list of `cloud/deploy/setup-gcp.sh`, so run that script again.
- No new combined index, secret or nightly job.
- Fill in the four blanks in the panel under Policies.
- The public pages `/privacy`, `/terms`, `/delete-account`, `/remove-content` and `/child-safety` need the site's paths switched on.
