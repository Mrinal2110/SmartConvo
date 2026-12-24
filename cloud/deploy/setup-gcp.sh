#!/usr/bin/env bash
# One-time setup of the DoRe backend in Google Cloud Shell (console.cloud.google.com, ">_" button).
# Safe to run twice. It creates no keys: GitHub deploys through Workload Identity Federation.
#   bash setup-gcp.sh
set -euo pipefail

PROJECT=dore-2b071
REGION="${REGION:-us-central1}"          # Cloud Run region: keep it next to Firestore (US for testing;
                                        # later: REGION=asia-south1 bash setup-gcp.sh)
REPO_GH=Mrinal2110/SmartConvo           # only this GitHub repository may deploy
SERVICE=dore-api                        # one Cloud Run service: answer helper + Communities
BUCKET="${BUCKET:-${PROJECT}.firebasestorage.app}" # default bucket now; later the asia-south1 one

gcloud config set project "$PROJECT" >/dev/null
NUM=$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')

echo "== APIs"
gcloud services enable run.googleapis.com artifactregistry.googleapis.com cloudbuild.googleapis.com \
  iam.googleapis.com iamcredentials.googleapis.com sts.googleapis.com firestore.googleapis.com \
  secretmanager.googleapis.com cloudscheduler.googleapis.com fcm.googleapis.com firebaserules.googleapis.com bigquery.googleapis.com \
  firebasestorage.googleapis.com firebase.googleapis.com \
  firebaseappcheck.googleapis.com identitytoolkit.googleapis.com monitoring.googleapis.com

echo "== Artifact Registry (container images)"
gcloud artifacts repositories describe dore --location "$REGION" >/dev/null 2>&1 || \
  gcloud artifacts repositories create dore --repository-format docker --location "$REGION"

echo "== Service accounts"
for sa in dore-run dore-deployer dore-scheduler; do
  gcloud iam service-accounts describe "$sa@$PROJECT.iam.gserviceaccount.com" >/dev/null 2>&1 || \
    gcloud iam service-accounts create "$sa" --display-name "$sa"
done
RUN_SA="dore-run@$PROJECT.iam.gserviceaccount.com"
DEPLOY_SA="dore-deployer@$PROJECT.iam.gserviceaccount.com"
SCHED_SA="dore-scheduler@$PROJECT.iam.gserviceaccount.com"

# What the running service may do: Firestore, publisher files, Auth (token revocation, deleting an account),
# FCM sends, and signing its own short download/upload links.
for role in roles/datastore.user roles/firebaseauth.admin roles/firebasecloudmessaging.admin; do
  gcloud projects add-iam-policy-binding "$PROJECT" --member "serviceAccount:$RUN_SA" --role "$role" --condition None >/dev/null
done
gcloud iam service-accounts add-iam-policy-binding "$RUN_SA" --member "serviceAccount:$RUN_SA" \
  --role roles/iam.serviceAccountTokenCreator >/dev/null
if gcloud storage buckets describe "gs://$BUCKET" >/dev/null 2>&1; then
  gcloud storage buckets add-iam-policy-binding "gs://$BUCKET" --member "serviceAccount:$RUN_SA" \
    --role roles/storage.objectAdmin >/dev/null
else
  echo "!! Bucket gs://$BUCKET not found: click Get started in Firebase console > Storage first, then run again."
fi

# What GitHub Actions may do: build the image and deploy the service as dore-run.
for role in roles/run.admin roles/artifactregistry.writer roles/cloudbuild.builds.editor roles/serviceusage.serviceUsageConsumer \
            roles/firebaserules.admin roles/datastore.indexAdmin roles/datastore.viewer roles/firebase.viewer; do  # last four: rules + indexes deploy
  gcloud projects add-iam-policy-binding "$PROJECT" --member "serviceAccount:$DEPLOY_SA" --role "$role" --condition None >/dev/null
done
gcloud iam service-accounts add-iam-policy-binding "$RUN_SA" --member "serviceAccount:$DEPLOY_SA" \
  --role roles/iam.serviceAccountUser >/dev/null

echo "== DoRe Console: its own service account (dore-admin), Hosting deploys, scheduler jobs"
ADMIN_SA="dore-admin@$PROJECT.iam.gserviceaccount.com"
gcloud iam service-accounts describe "$ADMIN_SA" >/dev/null 2>&1 || \
  gcloud iam service-accounts create dore-admin --display-name "DoRe Console API"
# Firestore, Auth admin (roles, disable, delete accounts), and its own signed links for previews.
# + BigQuery read for the Firebase Analytics export (countries, time in app on the Overview's Audience panel).
# + Monitoring read for Capacity: how much of Google's free amounts is used, and how fast the server answers.
for role in roles/datastore.user roles/firebaseauth.admin roles/bigquery.dataViewer roles/bigquery.jobUser roles/monitoring.viewer; do
  gcloud projects add-iam-policy-binding "$PROJECT" --member "serviceAccount:$ADMIN_SA" --role "$role" --condition None >/dev/null
done
gcloud iam service-accounts add-iam-policy-binding "$ADMIN_SA" --member "serviceAccount:$ADMIN_SA" \
  --role roles/iam.serviceAccountTokenCreator >/dev/null
if gcloud storage buckets describe "gs://$BUCKET" >/dev/null 2>&1; then
  gcloud storage buckets add-iam-policy-binding "gs://$BUCKET" --member "serviceAccount:$ADMIN_SA" \
    --role roles/storage.objectAdmin >/dev/null
fi
gcloud projects add-iam-policy-binding "$PROJECT" --member "serviceAccount:$DEPLOY_SA" \
  --role roles/firebasehosting.admin --condition None >/dev/null
gcloud iam service-accounts add-iam-policy-binding "$ADMIN_SA" --member "serviceAccount:$DEPLOY_SA" \
  --role roles/iam.serviceAccountUser >/dev/null
npx -y firebase-tools@15.39.0 hosting:sites:create "${PROJECT}-console" --project "$PROJECT" >/dev/null 2>&1 || true  # already there is fine
ADMIN_URL=$(gcloud run services describe dore-admin-api --region "$REGION" --format 'value(status.url)' 2>/dev/null || true)
if [ -n "$ADMIN_URL" ]; then
  for job in "rollup|30 0 * * *|/v1/admin/internal/rollup" "purge|15 1 * * *|/v1/admin/internal/purge"; do
    IFS='|' read -r name cron path <<<"$job"
    gcloud scheduler jobs describe "dore-$name" --location "$REGION" >/dev/null 2>&1 || \
      gcloud scheduler jobs create http "dore-$name" --location "$REGION" --schedule "$cron" --time-zone UTC \
        --uri "$ADMIN_URL$path" --http-method POST --oidc-service-account-email "$SCHED_SA" --oidc-token-audience "$ADMIN_URL" >/dev/null
  done
else
  echo "!! dore-admin-api not deployed yet: run the Deploy DoRe Console workflow, then run this again for the jobs."
fi

echo "== Workload Identity Federation (keyless GitHub deploy)"
gcloud iam workload-identity-pools describe github --location global >/dev/null 2>&1 || \
  gcloud iam workload-identity-pools create github --location global --display-name "GitHub"
# Only workflows running from main are let in: code on any other branch never touches the live project.
if gcloud iam workload-identity-pools providers describe github --location global --workload-identity-pool github >/dev/null 2>&1; then
  WIF_DO=update-oidc
else
  WIF_DO=create-oidc
fi
gcloud iam workload-identity-pools providers "$WIF_DO" github --location global --workload-identity-pool github \
    --issuer-uri "https://token.actions.githubusercontent.com" \
    --attribute-mapping "google.subject=assertion.sub,attribute.repository=assertion.repository,attribute.ref=assertion.ref" \
    --attribute-condition "assertion.repository == '$REPO_GH' && assertion.ref == 'refs/heads/main'"
gcloud iam service-accounts add-iam-policy-binding "$DEPLOY_SA" --role roles/iam.workloadIdentityUser \
  --member "principalSet://iam.googleapis.com/projects/$NUM/locations/global/workloadIdentityPools/github/attribute.repository/$REPO_GH" >/dev/null

echo "== Firestore TTL (old counters, retries, pushes, tokens and learning signals delete themselves)"
for group in counters requests outbox push_tokens signals usage admin_audit answer_reports arrivals; do
  gcloud firestore fields ttls update expire_at --collection-group "$group" --enable-ttl --async >/dev/null 2>&1 || \
    echo "!! TTL for $group not set (create the Firestore database first, then run again)"
done

cat <<OUT

Done. Add these in GitHub: repository Settings > Secrets and variables > Actions > Variables tab
(they are not secret):
  GCP_PROJECT_ID     = $PROJECT
  GCP_PROJECT_NUMBER = $NUM
  GCP_REGION         = $REGION
  GCP_WIF_PROVIDER   = projects/$NUM/locations/global/workloadIdentityPools/github/providers/github
  GCP_DEPLOY_SA      = $DEPLOY_SA
  GCP_RUN_SA         = $RUN_SA
  GCP_SCHEDULER_SA   = $SCHED_SA
  GCP_ADMIN_SA       = $ADMIN_SA
  DORE_FIRESTORE_DB  = (default)
  DORE_BUCKET        = $BUCKET
OUT
