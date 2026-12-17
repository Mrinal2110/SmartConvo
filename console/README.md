# dore console

The staff-only web app for DoRe: usage analytics, Community moderation, accounts and settings.
Plan: [DoRe admin panel and analytics dashboard](https://claude.ai/artifact/ELPPRPJhwHrSiW1eWN2AAX).

| Page | Who |
| --- | --- |
| Overview (opt-in usage counts by platform) | admin, moderator |
| Moderation (open reports, remove, restore, dismiss) | admin, moderator |
| Library (communities and publications) | admin, moderator |
| Users (masked accounts, disable, erase) | admin |
| Audit log | admin (all), moderator (own) |
| Settings (pause switches, thresholds, staff) | admin |

Every read and write goes through `/v1/admin` on the console API (`cloud/smartcloud/admin`), which checks
the staff role on every call. The browser never talks to Firestore directly.

## Stack

React 19, Vite, TypeScript, Tailwind CSS 4 with daisyUI 5, TanStack Query, Recharts, Tabler Icons,
PDF.js for previews, Firebase JS SDK (Auth and App Check only). Fonts are self-hosted: Inter, Instrument
Serif and Carlito (the lowercase "dore" wordmark, an open face metric-compatible with Calibri), all SIL OFL 1.1. Everything else is MIT or Apache-2.0.

The two daisyUI themes (`dore-light`, `dore-dark`) are generated from `design/tokens.json` by
`scripts/tokens.mjs` on every dev, build and test run. Change colours, radii, motion or the wordmark
font there, not here. If `font.wordmark.family` changes, also change the `@fontsource/...` import in
`src/index.css` to the new face.

## Run it

```sh
npm ci
VITE_DEMO=1 npm run dev        # made-up data, no server or sign-in (development only)
npm test && npm run build      # what CI runs
```

Against a real API, run `uvicorn smartcloud.admin_app:app --port 8081` in `cloud/` (with the Firebase
emulators or a test project) and `npm run dev` with a `.env.local` holding `VITE_FIREBASE_API_KEY`,
`VITE_FIREBASE_AUTH_DOMAIN`, `VITE_FIREBASE_PROJECT_ID` and `VITE_FIREBASE_APP_ID`.

## Deploy (one-time setup, then one click)

1. Run `cloud/deploy/setup-gcp.sh` again: it adds the `dore-admin` service account, the Hosting site
   `<project>-console`, and (after the first deploy) the nightly rollup and daily purge jobs. Add the
   `GCP_ADMIN_SA` variable it prints to GitHub.
2. Firebase console > Authentication > Settings > Authorised domains: add `<project>-console.web.app`
   (and a custom domain if you add one).
3. Optional but recommended: a reCAPTCHA Enterprise web key for App Check, as the GitHub variable
   `DORE_CONSOLE_RECAPTCHA_KEY`, then set `DORE_CONSOLE_APPCHECK_MODE=enforce`.
4. Run the **Deploy DoRe Console** workflow (Actions tab).
5. Make yourself the first admin: `python cloud/deploy/grant-role.py --project <project> you@gmail.com admin`
   (after signing in to DoRe with that Google account once). Add everyone else from Settings > Staff.

Staff open the console from the apps' Settings ("Open DoRe Console", shown only to staff) or directly at
`https://<project>-console.web.app`.
