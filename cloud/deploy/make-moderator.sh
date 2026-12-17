#!/usr/bin/env bash
# Gives a dore account moderator access (the Answer review page at <service URL>/admin and report moderation).
# Run in Cloud Shell, in the Firebase project:  bash cloud/deploy/make-moderator.sh someone@gmail.com
# The person signs out and in again (or waits up to an hour) for it to take effect. Add "--remove" to take it away.
set -euo pipefail
EMAIL="${1:?usage: make-moderator.sh EMAIL [--remove]}"
ON=True; [ "${2:-}" = "--remove" ] && ON=False
PROJECT="${GOOGLE_CLOUD_PROJECT:-$(gcloud config get-value project 2>/dev/null)}"
pip install -q firebase-admin >/dev/null
python3 - "$EMAIL" "$ON" "$PROJECT" <<'PY'
import sys, firebase_admin
from firebase_admin import auth
email, on, project = sys.argv[1], sys.argv[2] == "True", sys.argv[3]
firebase_admin.initialize_app(options={"projectId": project})
u = auth.get_user_by_email(email)
claims = dict(u.custom_claims or {})
if on: claims["moderator"] = True
else: claims.pop("moderator", None)
auth.set_custom_user_claims(u.uid, claims)
print(("Moderator: " if on else "No longer moderator: ") + email)
PY
