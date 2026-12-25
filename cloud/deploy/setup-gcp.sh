#!/usr/bin/env bash
# Sets up the folenzo Google project, in Google Cloud Shell (console.cloud.google.com, ">_" button).
# Safe to run twice: what is already there stays. It creates no keys: GitHub signs in without one.
#   bash cloud/deploy/setup-gcp.sh
#
# Before it: the Firebase project exists, billing is on (Blaze), Google sign-in is turned on in Firebase console >
# Authentication, and cloud/project.env holds the project's id and number.
# After it: run "Deploy backend" and "Deploy admin panel" in GitHub Actions, then this once more for the nightly jobs.
set -euo pipefail
source "$(dirname "$0")/names.sh"

REPO_ID=1485435833                      # only this GitHub repository may deploy; its number stays when it is renamed
# The app's signing key, public side: Google sign-in only answers copies signed with it.
SHA1=B801ED31C75D8362D45238E79D556A2754C556DF
SHA256=8B765897F9974E4A0A3039AFF778569AECB33E9133C2C9C345B89A467BEFA1EB
missed=()
note() { echo "!! $1"; missed+=("$1"); }
# A new service account takes a few seconds to be known everywhere.
again() { local i; for i in 1 2 3 4 5; do "$@" >/dev/null 2>/tmp/setup-error && return 0; sleep 8; done; cat /tmp/setup-error >&2; return 1; }
project_role() { again gcloud projects add-iam-policy-binding "$PROJECT" --member "serviceAccount:$1" --role "$2" --condition None; }
use_account() { again gcloud iam service-accounts add-iam-policy-binding "$1" --project "$PROJECT" --member "$2" --role "$3"; }

echo "== Checks"
[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" = "$NUM" ] || {
  echo "The project number in cloud/project.env doesn't belong to $PROJECT. Nothing was changed." >&2; exit 1; }
BILLING=$(gcloud billing projects describe "$PROJECT" --format='value(billingAccountName)')
[ -n "$BILLING" ] || { echo "Billing is off: Firebase console > Upgrade > Blaze first. Nothing was changed." >&2; exit 1; }
gcloud config set project "$PROJECT" >/dev/null

echo "== Google services"
gcloud services enable run.googleapis.com artifactregistry.googleapis.com iam.googleapis.com iamcredentials.googleapis.com \
  sts.googleapis.com cloudresourcemanager.googleapis.com firestore.googleapis.com storage.googleapis.com
gcloud services enable cloudscheduler.googleapis.com fcm.googleapis.com firebaserules.googleapis.com bigquery.googleapis.com \
  firebase.googleapis.com firebasehosting.googleapis.com vision.googleapis.com firebaseappcheck.googleapis.com firebasecrashlytics.googleapis.com \
  identitytoolkit.googleapis.com monitoring.googleapis.com logging.googleapis.com billingbudgets.googleapis.com

echo "== Budget alerts (emails only: Google does not stop at the limit)"
if [ -z "$(gcloud billing budgets list --billing-account "${BILLING#*/}" --filter='displayName=folenzo' --format='value(name)' 2>/dev/null)" ]; then
  # In the billing account's own currency. 10 is a sensible first alarm in dollars, pounds and euros; 800 in rupees.
  case "$(gcloud billing accounts describe "${BILLING#*/}" --format='value(currencyCode)')" in
    USD|EUR|GBP|CAD|AUD) AMOUNT=10 ;; INR) AMOUNT=800 ;; *) AMOUNT= ;;
  esac
  { [ -n "$AMOUNT" ] && gcloud billing budgets create --billing-account "${BILLING#*/}" --display-name folenzo --budget-amount "$AMOUNT" \
      --filter-projects "projects/$PROJECT" --threshold-rule percent=0.1 --threshold-rule percent=0.5 --threshold-rule percent=1.0 >/dev/null; } ||
    note "No budget alert yet: make one by hand in Google Cloud console > Billing > Budgets & alerts"
fi

echo "== Service accounts"
for sa in folenzo-run folenzo-admin folenzo-deployer folenzo-scheduler; do
  gcloud iam service-accounts describe "$sa@$PROJECT.iam.gserviceaccount.com" >/dev/null 2>&1 || \
    gcloud iam service-accounts create "$sa" --display-name "$sa"
done
# The app's server: the database, accounts, notifications, and signing its own short links to files.
for role in roles/datastore.user roles/firebaseauth.admin roles/firebasecloudmessaging.admin; do project_role "$RUN_SA" $role; done
use_account "$RUN_SA" "serviceAccount:$RUN_SA" roles/iam.serviceAccountTokenCreator
# The panel's server: the same without notifications, and reading Google's own counts (Capacity, Audience).
for role in roles/datastore.user roles/firebaseauth.admin roles/bigquery.dataViewer roles/bigquery.jobUser roles/monitoring.viewer; do
  project_role "$ADMIN_SA" $role
done
use_account "$ADMIN_SA" "serviceAccount:$ADMIN_SA" roles/iam.serviceAccountTokenCreator
# GitHub Actions: puts new versions up as the two accounts above, and can't read what people posted in the database.
for role in roles/run.admin roles/artifactregistry.writer roles/serviceusage.serviceUsageConsumer roles/firebaserules.admin \
            roles/datastore.indexAdmin roles/firebase.viewer roles/firebasehosting.admin roles/firebasecrashlytics.admin \
            roles/logging.viewer; do
  project_role "$DEPLOY_SA" $role
done
for sa in "$RUN_SA" "$ADMIN_SA"; do use_account "$sa" "serviceAccount:$DEPLOY_SA" roles/iam.serviceAccountUser; done

echo "== Server versions (container images)"
gcloud artifacts repositories describe folenzo --location "$REGION" >/dev/null 2>&1 || \
  gcloud artifacts repositories create folenzo --repository-format docker --location "$REGION"

echo "== Database, with a lock against deleting it and a copy every day, kept 30 days"
gcloud firestore databases describe --database "$DB" >/dev/null 2>&1 || \
  gcloud firestore databases create --database "$DB" --location "$REGION" --type firestore-native --delete-protection
[ "$(gcloud firestore databases describe --database "$DB" --format='value(locationId)')" = "$REGION" ] || \
  note "The database is not in $REGION. Its place can't be changed: ask before anyone uses it"

echo "== Files: private, and a deleted file can be brought back for 30 days"
gcloud storage buckets describe "gs://$BUCKET" >/dev/null 2>&1 || \
  gcloud storage buckets create "gs://$BUCKET" --location "$REGION" --uniform-bucket-level-access --public-access-prevention
SITE="$PROJECT-console"
# The panel shows previews in the browser through the server's short links.
cat > /tmp/cors.json <<JSON
[{"origin": ["https://$SITE.web.app", "https://admin.folenzo.com"], "method": ["GET", "HEAD"],
  "responseHeader": ["Content-Type", "Content-Length", "Content-Range", "Accept-Ranges", "Range"], "maxAgeSeconds": 3600}]
JSON
gcloud storage buckets update "gs://$BUCKET" --cors-file /tmp/cors.json
for sa in "$RUN_SA" "$ADMIN_SA"; do
  again gcloud storage buckets add-iam-policy-binding "gs://$BUCKET" --member "serviceAccount:$sa" --role roles/storage.objectAdmin --condition None
done
# GitHub may write the app's own download. It sees the names of other files, but can't open or change them.
again gcloud storage buckets add-iam-policy-binding "gs://$BUCKET" --member "serviceAccount:$DEPLOY_SA" --role roles/storage.legacyBucketReader --condition None
again gcloud storage buckets add-iam-policy-binding "gs://$BUCKET" --member "serviceAccount:$DEPLOY_SA" --role roles/storage.objectAdmin \
  --condition "title=app-downloads,expression=resource.name.startsWith('projects/_/buckets/$BUCKET/objects/app/')"
bash "$(dirname "$0")/backups.sh" on || note "Backups are not on yet: run  bash cloud/deploy/backups.sh on"

echo "== Old counters, retries, pushes and tokens delete themselves"
for group in counters requests outbox push_tokens signals usage admin_audit answer_reports arrivals removal_requests; do
  gcloud firestore fields ttls update expire_at --collection-group "$group" --enable-ttl --async >/dev/null || note "Clean-up for $group not set"
done

echo "== The app and the panel in Firebase"
FB=https://firebase.googleapis.com/v1beta1/projects/$PROJECT
field() { python3 -c "import json,sys; d=json.load(sys.stdin); print(next((a['appId'] for a in d.get('apps',[]) if $1), ''))"; }
android() { api GET "$FB/androidApps?pageSize=100" | field "a['packageName']=='$APP_ID'"; }
web() { api GET "$FB/webApps?pageSize=100" | field "a.get('displayName')=='folenzo panel'"; }
wait_for() { local i got; for i in 1 2 3 4 5 6 7 8; do got=$($1); [ -n "$got" ] && { echo "$got"; return; }; sleep 5; done; echo "Firebase didn't answer in time: run this again" >&2; return 1; }
[ -n "$(android)" ] || api POST "$FB/androidApps" "{\"packageName\": \"$APP_ID\", \"displayName\": \"folenzo\"}" >/dev/null
ANDROID=$(wait_for android)
have=$(api GET "$FB/androidApps/$ANDROID/sha")
for one in "SHA_1 $SHA1" "SHA_256 $SHA256"; do
  read -r type hash <<<"$one"
  grep -qi "$hash" <<<"$have" || api POST "$FB/androidApps/$ANDROID/sha" "{\"shaHash\": \"$hash\", \"certType\": \"$type\"}" >/dev/null
done
[ -n "$(web)" ] || api POST "$FB/webApps" '{"displayName": "folenzo panel"}' >/dev/null
WEB=$(wait_for web)
HOSTING=https://firebasehosting.googleapis.com/v1beta1/projects/$PROJECT/sites
api GET "$HOSTING/$SITE" >/dev/null 2>&1 || api POST "$HOSTING?siteId=$SITE" "{\"appId\": \"$WEB\"}" >/dev/null || \
  note "The panel's web address $SITE.web.app could not be made"

echo "== Sign-in"
IDP=https://identitytoolkit.googleapis.com/admin/v2/projects/$PROJECT
if api GET "$IDP/defaultSupportedIdpConfigs/google.com" 2>/dev/null | grep -q '"enabled": true'; then
  domains=$(api GET "$IDP/config" | python3 -c "
import json,sys
have = json.load(sys.stdin).get('authorizedDomains', [])
print(json.dumps({'authorizedDomains': have + [d for d in ('$SITE.web.app',) if d not in have]}))")
  api PATCH "$IDP/config?updateMask=authorizedDomains" "$domains" >/dev/null || note "Add $SITE.web.app in Authentication > Settings > Authorised domains"
else
  note "Google sign-in is off: Firebase console > Authentication > Sign-in method > Google > Enable, then run this again"
fi

echo "== GitHub may deploy, without a key, from the main branch of this one repository only"
gcloud iam workload-identity-pools describe github --location global >/dev/null 2>&1 || \
  gcloud iam workload-identity-pools create github --location global --display-name "GitHub"
if gcloud iam workload-identity-pools providers describe github --location global --workload-identity-pool github >/dev/null 2>&1; then
  WIF_DO=update-oidc
else
  WIF_DO=create-oidc
fi
gcloud iam workload-identity-pools providers "$WIF_DO" github --location global --workload-identity-pool github \
  --issuer-uri "https://token.actions.githubusercontent.com" \
  --attribute-mapping "google.subject=assertion.sub,attribute.repository_id=assertion.repository_id,attribute.ref=assertion.ref" \
  --attribute-condition "assertion.repository_id == '$REPO_ID' && assertion.ref == 'refs/heads/main'"
use_account "$DEPLOY_SA" "principalSet://iam.googleapis.com/projects/$NUM/locations/global/workloadIdentityPools/github/attribute.repository_id/$REPO_ID" \
  roles/iam.workloadIdentityUser

echo "== Nightly jobs, and every 15 minutes what nobody decided in time"
if gcloud run services describe folenzo-admin-api --region "$REGION" >/dev/null 2>&1; then
  for job in "rollup|30 0 * * *|/v1/admin/internal/rollup" "purge|15 1 * * *|/v1/admin/internal/purge" \
             "overdue|*/15 * * * *|/v1/admin/internal/overdue"; do
    IFS='|' read -r name cron path <<<"$job"
    gcloud scheduler jobs describe "folenzo-$name" --location "$REGION" >/dev/null 2>&1 || \
      gcloud scheduler jobs create http "folenzo-$name" --location "$REGION" --schedule "$cron" --time-zone UTC \
        --uri "$ADMIN_API_URL$path" --http-method POST --oidc-service-account-email "$SCHED_SA" --oidc-token-audience "$ADMIN_API_URL" >/dev/null
  done
else
  note "The nightly jobs wait for the panel: run \"Deploy admin panel\" in GitHub, then this again"
fi

echo
if [ ${#missed[@]} = 0 ]; then echo "ALL DONE."; else echo "Done, except:"; printf ' - %s\n' "${missed[@]}"; fi
