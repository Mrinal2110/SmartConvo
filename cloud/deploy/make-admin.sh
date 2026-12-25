#!/usr/bin/env bash
# Makes the first admin, from Google Cloud Shell. Used once: after that, admins manage roles in the panel (Staff).
#   bash cloud/deploy/make-admin.sh you@gmail.com
# The person signs in to the app with Google once first, so their account exists. The panel must be deployed already.
# It runs inside the project as the panel's own account, so nothing has to be installed and no key is made.
set -euo pipefail
source "$(dirname "$0")/names.sh"
[ $# = 1 ] || { echo "Use: bash cloud/deploy/make-admin.sh you@gmail.com" >&2; exit 2; }
image=$(gcloud run services describe folenzo-admin-api --project "$PROJECT" --region "$REGION" --format 'value(spec.template.spec.containers[0].image)')
job=(folenzo-make-admin --project "$PROJECT" --region "$REGION" --quiet)
gcloud run jobs deploy "${job[@]}" --image "$image" --service-account "$ADMIN_SA" --max-retries 0 --memory 1Gi \
  --command python --args="-m,tools.grant_role,$1,admin" \
  --set-env-vars "^##^SC_FIREBASE_PROJECT=$PROJECT##SC_FIRESTORE_DB=$DB##SC_COMMUNITY_BUCKET=$BUCKET##SC_SIGNER_EMAIL=$ADMIN_SA"
ok=0
gcloud run jobs execute "${job[@]}" --wait || ok=1
gcloud run jobs delete "${job[@]}"   # it holds the email address
[ $ok = 0 ] || { echo "Not done. Has $1 signed in to the app with Google once?" >&2; exit 1; }
echo "$1 is an admin now. Sign out and in again for it to apply."
