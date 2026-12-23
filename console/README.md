# dore admin panel

The staff-only web app for dore: people and access, reports, posts, app settings and numbers.

| Page | Who |
| --- | --- |
| Waiting (files dore can't understand, open reports, requests for the verified tick) | admin, moderator |
| Waiting, break-out alarms (posted code that tried to leave its box) | admin |
| Reports, Communities, Posts, Hashtags, From dore | admin, moderator |
| People (give Community or the AI button to many people at once, groups, one person's account) | admin |
| QR code (to install dore, how it spreads and where) | admin |
| App controls, Switches, Policies | admin |
| Numbers (opt-in usage counts) | admin, moderator |
| Record (what staff did) | admin (all), moderator (own) |
| Staff | admin |

Every read and write goes through `/v1/admin` on the console API (`cloud/smartcloud/admin`), which checks
the staff role on every call. The browser never talks to Firestore directly.

## Stack

React 19, Vite, TypeScript, TanStack Query, Lucide icons, uqr (QR codes), PDF.js for previews, Firebase JS SDK
(Auth and App Check only). One stylesheet, `src/index.css`, with the colours at the top. The font is Archivo
(SIL OFL 1.1), self-hosted. Everything else is MIT, ISC or Apache-2.0.

`src/lib/controls.ts` lists every app setting with its name and explanation. A new setting on the server needs a line
there; a test compares it with the sample settings in `src/lib/demo.ts`. Allowed ranges come from the server.

## Run it

```sh
npm ci
VITE_DEMO=1 npm run dev        # made-up data, no server or sign-in (development only)
                               # add ?as=moderator to see what a moderator sees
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
   (after signing in to DoRe with that Google account once). Add everyone else on the Staff page.

Staff open the console from the apps' Settings ("Open DoRe Console", shown only to staff) or directly at
`https://<project>-console.web.app`.
