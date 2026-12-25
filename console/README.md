# folenzo admin panel

The staff-only web app for folenzo: people and access, reports, posts, app settings and numbers.

| Menu | Pages in it | Who |
| --- | --- | --- |
| Overview | The first page: how much there is of everything. Every number and chart opens what it counts | admin, moderator |
| Post | An article, a file or a code pin, in one of folenzo's communities or as yourself. Many at once: drop a folder or zip of articles, code pins and pictures; each code pin is run once and broken ones are held back | admin; a writer sees only this page |
| Waiting | Waiting (files to check, reports, tick requests; alarms are for admins), Report rules* | admin, moderator |
| Posts | All posts, How they look*, Limits* | admin, moderator |
| Communities | Everyone's. Admins make any number of folenzo's own, post in them, and set how many one person can make | admin, moderator |
| Hashtags | All hashtags, How they look* | admin, moderator |
| People | Find a person*, Ticks, Access*, QR code* | admin, moderator |
| Team | Who can sign in: admins, moderators and writers | admin |
| App pages | Home, My Space, Profile | admin |
| Name and logo, Policies | | admin |
| Numbers | People, What they do, My Space, Counting* | admin, moderator |
| Costs | Caps (use against Google's free amounts), If more people come, Speed | admin |
| Record | Record (moderators see their own actions), What is kept* | admin, moderator |

\* admins only. A setting sits on the page of the thing it changes: `page` in `src/lib/controls.ts`. The menu and the
search ("Find anything", Ctrl K) are in `src/lib/menu.ts`. A new setting needs a page there, or a test fails.

Every read and write goes through `/v1/admin` on the console API (`cloud/smartcloud/admin`), which checks
the staff role on every call. The browser never talks to Firestore directly.

Overview, Posts, Hashtags, Communities and People show counts and charts first (`src/components/charts.tsx`, `src/lib/stats.ts`), and a
list only after a choice or a search. The counts come from `cloud/smartcloud/admin/stats.py`. Its indexes (`firestore.indexes.json`) go
live with **Deploy backend**, so start that workflow first, wait until Google has built them, and then start **Deploy admin panel**.

## Stack

React 19, Vite, TypeScript, TanStack Query, Lucide icons, uqr (QR codes), PDF.js for previews, Firebase JS SDK
(Auth and App Check only). One stylesheet, `src/index.css`, with the colours at the top. The font is Archivo
(SIL OFL 1.1), self-hosted. Everything else is MIT, ISC or Apache-2.0.

`src/lib/controls.ts` lists every app setting with its name and explanation. A new setting on the server needs a line
there; a test compares it with the sample settings in `src/lib/demo.ts`. Allowed ranges come from the server.

A code pin is joined in the browser (`src/lib/pin.ts`, the same rules as the app's code box) and runs in `public/pin.html`: a
sandboxed frame with its own content security policy in `firebase.json`, no sign-in and no calls to other sites. The libraries and
fonts it names are fetched by the server (`/official/bring`, a short list of sites) and posted along with it.

Capacity needs the Cloud Monitoring API and `roles/monitoring.viewer` for the `folenzo-admin` service account. Until then the panel says
"Not counted yet". The free amounts and prices are in `src/lib/capacity.ts`, with the day they were looked up.

## Run it

```sh
npm ci
VITE_DEMO=1 npm run dev        # made-up data, no server or sign-in (development only)
                               # ?as=moderator and ?as=writer show what they see, ?google=off the panel before Google's counts
npm test && npm run build      # what CI runs
```

Against a real API, run `uvicorn smartcloud.admin_app:app --port 8081` in `cloud/` (with the Firebase
emulators or a test project) and `npm run dev` with a `.env.local` holding `VITE_FIREBASE_API_KEY`,
`VITE_FIREBASE_AUTH_DOMAIN`, `VITE_FIREBASE_PROJECT_ID` and `VITE_FIREBASE_APP_ID`.

## Deploy

`cloud/README.md` has the order for a new project. After that: the **Deploy admin panel** workflow (Actions tab).

Optional but recommended: a reCAPTCHA Enterprise web key for App Check, as the GitHub variable `PANEL_RECAPTCHA_KEY`, then
`PANEL_APPCHECK_MODE=enforce`. A web address of your own also has to be added in Firebase console > Authentication >
Settings > Authorised domains, in the web client's redirect addresses (`https://ADDRESS/__/auth/handler`), and in the bucket's
allowed origins (`cloud/deploy/setup-gcp.sh`).

Staff open the panel from the app's Settings (shown only to staff) or at `https://<project>-console.web.app`.
