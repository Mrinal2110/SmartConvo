#!/usr/bin/env bash
# Deploy only the DoRe Console API (Cloud Run dore-admin-api) from Google Cloud Shell, without GitHub Actions.
# Use it while Actions can't run, or for the Admin DORE app before the web console has hosting.
#   git clone <repo> && cd SmartConvo/cloud && bash deploy/setup-gcp.sh && bash deploy/deploy-admin-api.sh
# Run setup-gcp.sh once first (service accounts, APIs). Then run setup-gcp.sh again after this, for the nightly jobs.
set -euo pipefail
PROJECT=dore-2b071
REGION="${REGION:-us-central1}"
BUCKET="${BUCKET:-${PROJECT}.firebasestorage.app}"
ADMIN_SA="dore-admin@$PROJECT.iam.gserviceaccount.com"
SCHED_SA="dore-scheduler@$PROJECT.iam.gserviceaccount.com"
NUM=$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')
cd "$(dirname "$0")/.."   # cloud/: the Dockerfile builds the same image as dore-api
gcloud run deploy dore-admin-api --project "$PROJECT" --region "$REGION" --source . \
  --service-account "$ADMIN_SA" --allow-unauthenticated \
  --max-instances 2 --concurrency 8 --memory 1Gi --cpu 1 --timeout 120 \
  --set-env-vars "^##^SC_APP=smartcloud.admin_app:app##SC_APPCHECK_PROJECT_NUMBER=$NUM##SC_APPCHECK_MODE=monitor##SC_FIREBASE_PROJECT=$PROJECT##SC_FIRESTORE_DB=(default)##SC_COMMUNITY_BUCKET=$BUCKET##SC_SIGNER_EMAIL=$ADMIN_SA##SC_SCHEDULER_EMAIL=$SCHED_SA"
URL=$(gcloud run services describe dore-admin-api --project "$PROJECT" --region "$REGION" --format 'value(status.url)')
gcloud run services update dore-admin-api --project "$PROJECT" --region "$REGION" --update-env-vars "SC_SCHEDULER_AUDIENCE=$URL" >/dev/null
curl -fsS "$URL/health" && echo
echo "/v1/admin/me without sign-in (expect 401): $(curl -s -o /dev/null -w '%{http_code}' "$URL/v1/admin/me")"
echo "dore-admin-api is live at $URL"
