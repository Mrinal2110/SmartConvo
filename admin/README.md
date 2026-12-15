# Admin DORE v1

A small staff-only Android app for DoRe, used until the web console has its official hosting. It is a separate app
(`app.smartconvo.admin`), so it installs next to DoRe, and it talks to the same Console API (`dore-admin-api`,
`/v1/admin/...`) with the same roles as the web console.

| Screen | Who | What |
|---|---|---|
| Overview | admins and moderators | Active people a day, events, questions and answered rate, outcomes, platforms, community and app versions, for 7, 30 or 90 days and per platform. Counts only; groups under 5 show as `<5`. |
| Moderation | admins and moderators | Open reports grouped by item, oldest first. Remove (with a reason, optional strike), dismiss, or restore a removed item. Reporter identity never reaches the app. |
| Users | admins | Newest accounts, or an exact email or account id. Disable, enable, reset strikes. Emails stay masked. |
| Audit log | admins (all), moderators (own) | Every staff action with its reason. |

Erasing an account, granting or revoking staff, revealing an email and changing settings stay in the web console,
which asks for a fresh sign-in.

## Sign-in and security

- Google sign-in only (Credential Manager, then Firebase). The server checks the ID token, provider `google.com`, a
  verified email, the `role` claim and the active `staff/{uid}` record on every call. Sessions end after 12 hours.
- App Check (Play Integrity) tokens are sent when available; the API runs App Check in monitor mode for now.
- `FLAG_SECURE` keeps staff screens out of screenshots and the recents preview; app data is excluded from backups.

## One-time setup

1. **Deploy the API**: run `cloud/deploy/setup-gcp.sh` once, then the **Deploy DoRe Console** workflow. Untick
   "Also deploy the web console" to deploy only the API.
2. **Register the app for Google sign-in**: Firebase console > Project settings > Add app > Android, package
   `app.smartconvo.admin`, with the SHA-1 printed in the **Admin DORE app** workflow summary. Then download the new
   `google-services.json` and save it to the `DORE_GOOGLE_SERVICES_JSON` repository variable (it now holds both apps).
3. **Grant a role**: `python cloud/deploy/grant-role.py --project dore-2b071 you@example.com admin`.

## Build

CI (`.github/workflows/admin-app.yml`) builds a release APK signed with the DoRe key and publishes it as a
pre-release named "Admin DORE v1". Locally (needs the Android SDK):

```
./gradlew :admin:assembleRelease -Pdore.adminApiUrl=https://dore-admin-api-<project-number>.<region>.run.app \
  -Pdore.webClientId=<web client id>
```

Put `google-services.json` in `admin/` (git-ignored). Without an `app.smartconvo.admin` client in it, the build
uses DoRe's ids and Google sign-in shows a setup message.
