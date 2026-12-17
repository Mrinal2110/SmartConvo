#!/usr/bin/env bash
# Deploys the dore backend from Google Cloud Shell, the same steps as .github/workflows/deploy-cloud.yml,
# for when GitHub Actions can't run. Keeps the service's existing settings (env vars, service account).
#   git clone -b claude/project-thread-h1hfeq https://github.com/Mrinal2110/SmartConvo.git && cd SmartConvo
#   bash cloud/deploy/deploy-from-shell.sh
set -euo pipefail
PROJECT=dore-2b071
REGION="${REGION:-us-central1}"
IMAGE="$REGION-docker.pkg.dev/$PROJECT/dore/dore-api:$(git rev-parse --short HEAD)"
gcloud config set project "$PROJECT" >/dev/null

echo "== 1/4 Build and push the image"
gcloud auth configure-docker "$REGION-docker.pkg.dev" --quiet
docker build -t "$IMAGE" cloud
docker push "$IMAGE"

echo "== 2/4 Deploy Cloud Run service dore-api (existing env vars kept)"
gcloud run deploy dore-api --region "$REGION" --image "$IMAGE" \
  --max-instances 5 --concurrency 4 --memory 1Gi --cpu 1 --timeout 300 --quiet

echo "== 3/4 Firestore rules, indexes and Storage rules"
cd cloud/firebase
npx -y firebase-tools@15.39.0 deploy --project "$PROJECT" --only firestore:rules,firestore:indexes,storage --non-interactive
cd ../..

echo "== 4/4 Smoke test"
URL=$(gcloud run services describe dore-api --region "$REGION" --format 'value(status.url)')
curl -fsS "$URL/health"; echo
code=$(curl -s -o /dev/null -w '%{http_code}' "$URL/v1/c/search?q=x")
code2=$(curl -s -o /dev/null -w '%{http_code}' -X PUT "$URL/v1/c/me/profile")
echo "communities search without sign-in: $code (want 401); /me/profile without sign-in: $code2 (want 401 or 422; 404 means the old version)"
echo "DONE $IMAGE"
