#!/usr/bin/env bash
# Writes app/google-services.json: the public ids the app needs to find its Firebase project.
#   bash cloud/deploy/google-services.sh      (signed in to the project; the app build does this by itself)
set -euo pipefail
source "$(dirname "$0")/names.sh"
out="$(dirname "$0")/../../app/google-services.json"
app=$(api GET "https://firebase.googleapis.com/v1beta1/projects/$PROJECT/androidApps?pageSize=100" |
  python3 -c "import json,sys; print(next((a['appId'] for a in json.load(sys.stdin).get('apps',[]) if a['packageName']=='$APP_ID'), ''))")
[ -n "$app" ] || { echo "No Android app $APP_ID in $PROJECT yet: run setup-gcp.sh." >&2; exit 1; }
api GET "https://firebase.googleapis.com/v1beta1/projects/$PROJECT/androidApps/$app/config" |
  python3 -c "import base64,json,sys; sys.stdout.buffer.write(base64.b64decode(json.load(sys.stdin)['configFileContents']))" > "$out"
python3 - "$out" "$APP_ID" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
c = next(c for c in d["client"] if c["client_info"]["android_client_info"]["package_name"] == sys.argv[2])
if not any(o["client_type"] == 3 for o in c.get("oauth_client", [])):
    sys.exit("Google sign-in is not turned on in Firebase console > Authentication > Sign-in method.")
print("google-services.json is ready")
PY
