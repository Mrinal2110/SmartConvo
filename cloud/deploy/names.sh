# The names of everything in the Google project, worked out from cloud/project.env. Read by the setup scripts and by
# .github/actions/cloud. Meant to be sourced, not run.
source "$(dirname "${BASH_SOURCE[0]}")/../project.env"
if [ -z "$PROJECT_ID" ] || [ -z "$PROJECT_NUMBER" ]; then
  echo "Fill in PROJECT_ID and PROJECT_NUMBER in cloud/project.env first." >&2
  exit 1
fi
PROJECT="$PROJECT_ID"
NUM="$PROJECT_NUMBER"
APP_ID=com.folenzo.app
DB="(default)"
BUCKET="$PROJECT-files"
IMAGES="$REGION-docker.pkg.dev/$PROJECT/folenzo"
RUN_SA="folenzo-run@$PROJECT.iam.gserviceaccount.com"
ADMIN_SA="folenzo-admin@$PROJECT.iam.gserviceaccount.com"
DEPLOY_SA="folenzo-deployer@$PROJECT.iam.gserviceaccount.com"
SCHED_SA="folenzo-scheduler@$PROJECT.iam.gserviceaccount.com"
WIF_PROVIDER="projects/$NUM/locations/global/workloadIdentityPools/github/providers/github"
API_URL="https://folenzo-api-$NUM.$REGION.run.app"
ADMIN_API_URL="https://folenzo-admin-api-$NUM.$REGION.run.app"
PUBLIC_URL="${PUBLIC_URL:-$API_URL}"

# One call to a Google service as whoever is signed in: api METHOD URL [JSON]. Prints the answer.
api() {
  curl -sS --fail-with-body -X "$1" "$2" -H "Authorization: Bearer $(gcloud auth print-access-token)" \
    -H "x-goog-user-project: $PROJECT" -H "Content-Type: application/json" ${3:+--data "$3"}
}
