# The US rules (branch `claude/us-rules`)

Built on main `8264828`. Nothing here is live. It goes to main only after the owner has seen the screens and said yes.

## Built
- App: the age question before sign-in, the box to agree, one question for accounts from before, blocking in Settings, Report on comments, people and photos.
- Server: `agree.py`, `blocks.py`, `erase.py`, `takedown.py`, `legal.py`, and the 48-hour reports in `api.py`.

## Left
- [ ] Panel: reports about comments and people, the 48-hour ones first, removal requests, the four blanks of the legal texts.
- [ ] All server, app and panel tests on this branch.
- [ ] Screens shown to the owner.
- [ ] City, state and mobile number: this branch no longer asks for them. The owner decides whether that stays. The old code is in `8264828` (`Account.kt`, `FeedGate.kt`, `admin/users.py`, `admin/grants.py`).

## When it goes live
- Server and app go out together. An older app is answered `agree_first`.
- New collections: `blocks`, `legal_versions`, `removal_requests`, `evidence`. `removal_requests` is in the automatic deletion list of `cloud/deploy/setup-gcp.sh`, so run that script again.
- Fill in the four blanks in the panel under Policies.
- The public pages `/privacy`, `/terms`, `/delete-account`, `/remove-content` and `/child-safety` need the site's paths switched on.
