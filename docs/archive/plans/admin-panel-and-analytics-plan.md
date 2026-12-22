# DoRe admin panel and analytics dashboard: plan

Dec 15, 2026 @Bru

DoRe Console is a small, staff-only web app at its own address. It reads the analytics the server already collects, runs Community moderation, and manages staff roles. The app does not need a webview: staff open the console in their phone's browser through a link that only staff can see.

The plan reuses what is already there: the Firebase project dore-2b071, Google sign-in, the moderator custom claim, the usage_daily counters, the /v1/c/moderation endpoints and the ink-on-ivory tokens. The new work is one admin API module on the server, a nightly rollup job, and a single-page web app.

## Key choices for Bru

Each row has a recommendation. Say the word on any row you want changed; the rest of this doc assumes the recommendations.

| \#  | Choice           | Recommended                                                                                                                                                                     | Alternatives                                                                                                                         |
|-----|------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------|
| 1   | In-app webview   | **No webview.** A staff-only "Open DoRe Console" row in Settings opens the browser (Custom Tabs on Android, ASWebAuthenticationSession on iOS, the default browser on Windows)  | A WebView (Google blocks its sign-in there, see below) · Native moderation screens in the app later                                  |
| 2   | Web stack        | **React 19 + Vite + TypeScript, Tailwind 4 + daisyUI 5** with a DoRe theme, TanStack Table and Query, Recharts. All MIT                                                         | Ant Design 6 themed to DoRe (faster tables and forms, heavier, looks like every enterprise admin) · Vuetify 4 (Vue instead of React) |
| 3   | Hosting          | **Firebase Hosting** site in the same project, rewriting /v1/admin/\*\* to a **separate Cloud Run service** built from the same image, with admin routes switched on only there | Admin routes on the existing public API · Cloud Run behind Identity-Aware Proxy (strongest gate, more setup)                         |
| 4   | Roles            | **Two roles, admin and moderator**, as Firebase custom claims, checked on the server against a staff/{uid} allowlist                                                            | Add a read-only analyst role now · One role for everyone                                                                             |
| 5   | Analytics source | **Firestore** (usage_daily plus a nightly usage_rollup), with a link out to Google Analytics instead of embedding it                                                            | Query the GA4 Data API from the server and show both                                                                                 |
| 6   | Per-person data  | **Accounts and totals only.** No per-person event timelines, emails masked until revealed, every reveal logged                                                                  | Full per-person event history (more support power, more risk)                                                                        |
| 7   | Takedowns        | **Soft remove with a 30-day hold** before the file is deleted, so a mistaken takedown can be undone                                                                             | Keep today's behaviour: the file is deleted at once and a restore brings back an empty publication                                   |

## Reaching the console from the app

The console is a website, so the app links to it instead of embedding it. Four reasons:

- **Google sign-in does not work in a WebView.** Google refuses OAuth requests from embedded webviews (error disallowed_useragent), so a WebView would need its own token hand-off from the app, which is the riskiest part to build.

- **A WebView widens the app's attack surface** for every user, to serve a handful of staff. A JavaScript bridge or a token passed in a URL is exactly what OWASP MASVS warns against.

- **Staff need it on a laptop most of the time.** Moderation queues and tables want a wide screen; the console is responsive, so a phone browser covers the rest.

- **No app release is needed** when the console changes.

What the app does get is one small change on each platform:

| Platform | Change                                                       | Shown to                                                 |
|----------|--------------------------------------------------------------|----------------------------------------------------------|
| Android  | Settings row "Open DoRe Console", opens a Custom Tab         | Accounts whose ID token has the admin or moderator claim |
| iOS      | The same row, opens ASWebAuthenticationSession or Safari     | The same                                                 |
| Windows  | The same row in My Space settings, opens the default browser | The same                                                 |

The row is only a convenience; hiding it is not the security boundary. The console signs the person in again with Google in the browser, and the server checks the role on every call.

Later, if moderators want to act on reports from their phone without the console, the better step is two native screens (report queue and takedown) calling the existing /v1/c/moderation endpoints, not a WebView.

## Pages

The console has six pages in a left rail: Overview, Users, Moderation, Library, Audit log and Settings. Moderators see Overview, Moderation, Library and their own Audit entries; admins see everything.

| Page       | Who                          | What it shows                                                                                                                                     | What you can do                                                                                                       |
|------------|------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------|
| Overview   | Admin, moderator             | Active people per day by platform; opted-in people; question outcomes; Community activity; app versions in use                                    | Filter by platform and by 7, 30 or 90 days; open Google Analytics in a new tab                                        |
| Users      | Admin                        | One row per account: short uid, sign-in type, created, last seen per platform, app version, strikes, status, staff role. Email masked             | Search by exact email or uid; reveal an email (logged); disable or enable; reset strikes; delete account and data     |
| Moderation | Admin, moderator             | Open reports grouped by item: distinct reporters, reasons, age, whether it was auto-hidden, the owner's strikes. Reporter identity is never shown | Review the item; remove (with or without a strike, reason required); restore; dismiss; verify or unverify a community |
| Library    | Admin, moderator             | Communities and publications as tables: status, verified, followers, reports, allow saving, owner (short uid)                                     | Filter by status; open an item in the review drawer                                                                   |
| Audit log  | Admin (all), moderator (own) | Every console action: who, what, which item, reason, when, before and after status                                                                | Filter and export as CSV                                                                                              |
| Settings   | Admin                        | Staff and roles; moderation thresholds; analytics retention and Google Analytics forwarding status; pause switches                                | Grant or revoke roles; change thresholds; pause analytics intake or Community publishing                              |

### Overview in detail

Everything on Overview is counts. It never shows a person, a document, a question, or a community name. The layout follows Plausible's single page: headline numbers with the change against the previous period, one time-series chart, then ranked breakdown lists, all driven by one date-range filter.

- **Active people:** distinct signed-in people per day and platform, from a nightly rollup over the usage events (90 days kept). Shown as a line per platform with the 7-day total as a headline figure.

- **Opted in:** people with a usage.{platform} record, split by platform.

- **Question outcomes:** daily share of question_answered, question_calculated, question_clarification, question_missing, question_unsupported and question_conflicting. A rise in "missing" or "unsupported" is the clearest signal of where the engine needs work.

- **Getting started:** beta_opt_in → import_success → reading_open → a question event, as a funnel of people over the range.

- **Community:** community_open, community_follow, publication_open, publication_publish, and the reply rate note_replied over note_sent.

- **App versions:** people per app version and platform, so you can see who is still on an old build.

Counts under 5 people are shown as "fewer than 5" in breakdowns, so a small beta group can't be singled out.

### Review drawer

Opening a report or a library row slides in a drawer with the item's title, community, publish date, report reasons and the owner's strike count. A **Preview** button fetches the file through the existing 10-minute signed link and draws it inside the console with PDF.js (plain text for text files), so the file's own scripts and links never run. Each preview is written to the audit log. Remove and Strike ask for a reason from a short list plus an optional note.

## Roles and sign-in

Staff sign in with Google, and the server decides what each call may do. The browser only hides what a role can't use; it never grants anything.

### What each role can do

| Action                                          | Admin                                    | Moderator   |
|-------------------------------------------------|------------------------------------------|-------------|
| See Overview analytics                          | Yes                                      | Yes         |
| Work the report queue, remove, restore, dismiss | Yes                                      | Yes         |
| Verify or unverify a community                  | Yes                                      | Yes         |
| Preview a reported file                         | Yes                                      | Yes         |
| See Users, reveal an email                      | Yes                                      | No          |
| Disable an account, reset strikes               | Yes                                      | No          |
| Delete an account and its data                  | Yes, with fresh sign-in                  | No          |
| Grant or revoke staff roles                     | Yes, with fresh sign-in, never their own | No          |
| Change thresholds and pause switches            | Yes                                      | No          |
| Read the audit log                              | All entries                              | Own entries |

### How sign-in works

1.  The console uses the Firebase JS SDK with the Google provider, in a popup. The session lives only for the browser tab (browserSessionPersistence), so closing the tab signs out.

2.  Every API call sends the Firebase ID token and an App Check token from reCAPTCHA Enterprise, the same two headers the apps send.

3.  A new server dependency, staff(role), checks in order: the token is valid and not revoked; the sign-in provider is google.com with a verified email; the role claim is admin or moderator; staff/{uid} exists, is active and has the same role; and the sign-in is less than 12 hours old.

4.  Deleting an account or changing a role also needs a sign-in less than 10 minutes old. The console asks for Google again when it isn't.

The staff/{uid} check means a revoked person loses access on their next call, without waiting for their token to expire. Revoking also calls revoke_refresh_tokens.

### Granting roles

- The first admin is set once by a script run with Bru's gcloud credentials (cloud/deploy/grant-role.py), not from any web page.

- After that, admins grant and revoke roles in Settings. The server sets the custom claim, writes staff/{uid} and logs it.

- The server refuses to remove the last admin, and nobody can change their own role.

- The existing moderator: true claim stays set for both roles, so the moderation endpoints the app already uses keep working unchanged.

- Policy for staff: a Google account with 2-Step Verification on. Firebase can't enforce it; Identity-Aware Proxy with a Google Workspace domain could, if that is wanted later.

## Stack and hosting

The console is a static web app on Firebase Hosting that talks to a separate, admin-only Cloud Run service built from the existing server image. Nothing new to pay for at beta scale: Hosting fits in the free tier and both Cloud Run services scale to zero.

<img src="media/admin-panel-and-analytics-plan/media/image1.png" style="width:6in;height:3.46428in" alt="console architecture · 8 parts" />

console architecture · 8 parts

The console and the apps use separate API services that share Firestore and Storage; only dore-admin-api has admin routes.

### Web app

| Part          | Choice                                                          | Licence     |
|---------------|-----------------------------------------------------------------|-------------|
| Framework     | React 19, Vite 8, TypeScript, React Router                      | MIT         |
| Data fetching | TanStack Query 5 (cache, retries, stale data)                   | MIT         |
| Tables        | TanStack Table (sort, filter, paging, virtual rows)             | MIT         |
| Charts        | Recharts 3                                                      | MIT         |
| Styling       | Tailwind CSS 4 + daisyUI 5 with dore-light and dore-dark themes | MIT         |
| Sign-in       | Firebase JS SDK 13: Auth and App Check only                     | Apache-2.0  |
| Fonts         | Inter and Instrument Serif, self-hosted                         | SIL OFL 1.1 |

The console does not use the Firestore web client. Every read and write goes through /v1/admin, so Firestore rules stay deny-all for clients and all checks live in one place on the server. The code sits in a new console/ folder in the SmartConvo repo. Icons come from Tabler Icons (MIT, about 6,000 line icons), whose thin strokes match the hairline look.

### Server

- A new smartcloud/admin/ router under /v1/admin, mounted only when SC_ADMIN=1.

- A second Cloud Run service, dore-admin-api, from the same image with SC_ADMIN=1, its own service account dore-admin@ and at most 2 instances. Hosting rewrites need the service to accept public calls, so every route checks the staff token itself. The public dore-api never has admin routes, so a bug there can't reach them.

- Firebase Hosting rewrites /v1/admin/\*\* to dore-admin-api. The console and its API share one origin: no CORS, no cookies.

- Two jobs on the existing Cloud Scheduler account: a nightly rollup at 00:30 UTC that writes usage_rollup/{day}\_{platform} (distinct people, installs, people per event, people per app version), and a daily purge of files from publications removed more than 30 days ago.

### Deploy

A deploy-console.yml GitHub Actions workflow runs type checks, lint, tests and the build, then firebase deploy --only hosting:console. It signs in to Google Cloud with the same Workload Identity setup as deploy-cloud.yml, so there are no stored keys. The admin API ships with the existing server deploy.

One thing to check when the server moves to asia-south1: that Hosting rewrites reach Cloud Run there. If not, the console calls the Cloud Run URL directly with a strict CORS allowlist.

## Privacy and security

The console only ever shows what a moderator or admin needs to act, and every action it takes is checked on the server and written to an audit log.

### Data minimisation

| Data                                                        | In the console?                              | Why                                                                      |
|-------------------------------------------------------------|----------------------------------------------|--------------------------------------------------------------------------|
| Document text, questions, answers, file names from My Space | Never                                        | It stays on the device and is never sent to the server                   |
| Analytics events                                            | Totals only                                  | The rollup stores counts, not uids; no per-person event history is shown |
| Install ids, push tokens                                    | Never                                        | Not needed for any staff task                                            |
| Reporter identity                                           | Never                                        | The reports API already strips reporter_uid                              |
| Email address                                               | Masked, reveal on click                      | Needed only for support and erasure requests; each reveal is logged      |
| Published files                                             | On demand, through the 10-minute signed link | Needed to judge a report; each preview is logged                         |
| Community and publication metadata                          | Yes                                          | Needed for moderation                                                    |

Retention:

- usage events: 90 days (existing Firestore TTL).

- usage_daily and usage_rollup: kept, as they hold only counts.

- admin_audit: 1 year, by TTL.

- Removed publication files: 30 days, then purged.

"Delete account and data" removes the Auth user, users/{uid} with its inbox, the person's usage events, follows, notes and push tokens, and the communities and publications they own. This is how DoRe answers erasure requests under India's DPDP Act and the GDPR. The privacy policy needs one line saying staff can see account details and reported content for moderation.

### OWASP Top 10 (2025) controls

| Risk                          | Control in the console                                                                                                                                               |
|-------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| A01 Broken access control     | staff(role) dependency on every /v1/admin route; role checked against claim and staff/{uid}; a test that calls every route as a moderator, a normal user and no user |
| A02 Security misconfiguration | Strict headers from Hosting (below); admin routes only on the admin service; Firestore rules stay deny-all for clients                                               |
| A03 Supply chain              | Lockfile and npm ci; Dependabot; npm audit and pip-audit in CI; GitHub Actions pinned by commit SHA; no scripts from CDNs; MIT or Apache-2.0 dependencies only       |
| A04 Cryptographic failures    | HTTPS only with HSTS; no secrets in the web app; GA4 secret stays on the server                                                                                      |
| A05 Injection                 | Pydantic models with patterns on every id and field; React renders all user text as text; no dangerouslySetInnerHTML                                                 |
| A06 Insecure design           | Two roles, least privilege; step-up sign-in for destructive actions; last-admin guard; soft remove with a 30-day hold                                                |
| A07 Authentication failures   | Google only, verified email, revocation checked, 12-hour session, tab-only persistence, App Check                                                                    |
| A08 Integrity failures        | Builds only from CI; audit entries written by the server only, never edited or deleted through the API                                                               |
| A09 Logging and alerting      | admin_audit for every write, preview and email reveal; a Cloud Monitoring alert to admins on role changes and on more than 20 removals in an hour                    |
| A10 Exceptional conditions    | Generic error messages with a request id; no stack traces to the browser; moderation actions run in transactions                                                     |

### Headers set by Hosting

- Content-Security-Policy: default-src 'self'; scripts from self only; connect-src limited to self and the Google sign-in, App Check and Storage hosts; frame-ancestors 'none'.

- Strict-Transport-Security, X-Content-Type-Options: nosniff, Referrer-Policy: no-referrer, a closed Permissions-Policy.

- Cross-Origin-Opener-Policy: same-origin-allow-popups, which the Google sign-in popup needs.

- X-Robots-Tag: noindex so the console never appears in search.

## Brand and UI library

daisyUI 5 is the best fit: a daisyUI theme is about 30 CSS variables, so design/tokens.json maps onto it almost one to one, and it adds no runtime JavaScript. All four libraries named in the reference review are MIT, so licence decides nothing here; fit and weight do.

### Libraries compared

| Library     | Version (npm, Dec 2026) | Licence | Fit for the console                                                                                                                                                                          |
|-------------|-------------------------|---------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **daisyUI** | 5.8                     | MIT     | **Chosen.** Tokens become a theme directly; drawer, table, tabs, modal, dock; tiny; tables come from TanStack                                                                                |
| Ant Design  | 6.7                     | MIT     | Strongest data tables and forms, but heavy, 14 px enterprise density and a blue look that fights the brand. The reference review already said to borrow its token engine, not its components |
| Chakra UI   | 3.38                    | MIT     | Good semantic tokens and accessibility; more runtime styling and fewer admin parts than Ant                                                                                                  |
| Vuetify     | 4.4                     | MIT     | Complete and polished, but Vue, a second framework to maintain when the rest of the plan's tooling is React                                                                                  |

From the reference review, the console borrows: Chakra's role-named tokens (bg.subtle, fg.muted), Vuetify's command palette and keyboard shortcuts for the report queue, and Ant's habit of one token source for light and dark.

### DoRe theme

The theme is generated from design/tokens.json at build time, so a token change reaches Android, iOS, Windows and the console together.

| daisyUI variable          | Light               | Dark                | Token               |
|---------------------------|---------------------|---------------------|---------------------|
| base-100                  | \#FAF8F3            | \#141414            | canvas              |
| base-200                  | \#F3F0E8            | \#1E1E1D            | surface             |
| base-300                  | \#ECE8DD            | \#2A2A28            | surfaceRaised       |
| base-content              | \#1C1A17            | \#F2F0EA            | ink                 |
| primary / primary-content | \#1C1A17 / \#FAF8F3 | \#F2F0EA / \#141414 | primary / onPrimary |
| accent                    | \#A8843A            | \#CDAE6E            | gold                |
| error                     | \#A8423D            | \#E08A84            | danger              |
| radius-field / radius-box | 8 px / 16 px        | same                | control / card      |

How it looks:

- **Ink on ivory.** Buttons are ink with ivory text; surfaces step from canvas to surface to raised; hairlines at 8% ink, no heavy borders.

- **Gold stays under 5% of the screen and never sits behind text**, as the tokens require. It marks the active item in the left rail, the verified badge, and the one headline figure on Overview.

- **Instrument Serif for page titles only** (28 px). Everything else is Inter, 14 px in tables and 16 px elsewhere, with tabular figures for every number.

- **Danger red** only on Remove, Delete account and the pause switches.

- **Motion** uses the token durations (150 ms hover, 200 ms drawer) and turns off under reduced motion.

- **Charts** use ink, gold and muted ink for the three platforms, labelled directly on the lines instead of a legend, and the pastel accents (sand, sage, mist, clay) only as fills. Colours are checked for contrast in both themes before the first release.

## Changes and build order

Most of the work is on the server; the web app is mostly screens over the new /v1/admin API, and each app gets one settings row.

### Server changes

| Area       | Change                                                                                                                                                                                                                                                                                                                              |
|------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Auth       | staff(role) dependency; audit() helper writing admin_audit; cloud/deploy/grant-role.py for the first admin                                                                                                                                                                                                                          |
| Admin API  | GET /me, /overview, /reports, /library/communities, /library/publications, /publications/{pid}/preview, /users, /users/{uid}, /audit, /settings; POST /moderation, /users/{uid}/reveal-email, /users/{uid}/disable, /users/{uid}/enable, /users/{uid}/strikes/reset, /staff/{uid}; PUT /settings; DELETE /users/{uid}, /staff/{uid} |
| Moderation | Remove keeps the file and sets purge_after 30 days out; new dismiss action; a required reason; every action audited. Today's /v1/c/moderation keeps working                                                                                                                                                                         |
| Settings   | AUTO_HIDE_REPORTS, new-account days and rate limits move to config/moderation, read with a 60-second cache; pause switches for analytics intake and publishing                                                                                                                                                                      |
| Jobs       | /internal/rollup nightly and /internal/purge daily on Cloud Scheduler                                                                                                                                                                                                                                                               |
| Firestore  | New staff, admin_audit (TTL), usage_rollup, config; indexes on reports (status, created) and publications (status, created)                                                                                                                                                                                                         |
| Tests      | A role matrix test over every admin route; rollup and purge against the emulator; a check that the console theme matches tokens.json                                                                                                                                                                                                |

### Build order

1.  **Server foundation.** Staff auth, audit log, role script, soft remove, rollup job, admin Cloud Run service.

2.  **Console, first release.** Sign-in, Overview, Moderation, Library, Audit log. Enough for moderators to work without the app.

3.  **Security review gate.** A code review and an OWASP checklist pass before anyone other than Bru gets a role.

4.  **Console, second release.** Users, Settings, account deletion, pause switches, alerts.

5.  **App links.** The staff-only settings row on Android first, then iOS and Windows as those apps reach settings.

Each step is its own pull request against dore/beta, and nothing is built until Bru approves this plan.

### Open questions

- Which domain should the console live on, for example console. plus the DoRe domain, or the free dore-2b071-console.web.app for now?

- Who are the first moderators, and should anyone besides Bru be an admin?

- Will DoRe have users in the EU? That decides whether a GDPR note is needed alongside the DPDP Act.

- Is there a Google Workspace domain? If so, Identity-Aware Proxy becomes an easy extra lock in front of the console.

## Sources

- Repo: design/analytics.json, design/tokens.json, cloud/smartcloud/communities/api.py and usage.py on dore/beta (commit f57c3f2)

- Library versions and licences from the npm registry: [antd](https://www.npmjs.com/package/antd), [@chakra-ui/react](https://www.npmjs.com/package/@chakra-ui/react), [daisyui](https://www.npmjs.com/package/daisyui), [vuetify](https://www.npmjs.com/package/vuetify), [recharts](https://www.npmjs.com/package/recharts), [@tanstack/react-table](https://www.npmjs.com/package/@tanstack/react-table), [firebase](https://www.npmjs.com/package/firebase)

- [Configure IAP for Cloud Run](https://cloud.google.com/run/docs/securing/identity-aware-proxy-cloud-run)

- [OWASP Top 10:2025](https://owasp.org/Top10/2025/)

- [DoRe reference repo review](https://claude.ai/artifact/X793WkKMBeGg8zXTCvMLAA)
