"""Grant or revoke a DoRe Console role from the command line. Used once, for the first admin; after
that, admins manage roles in the console (Settings > Staff).

  gcloud auth application-default login
  python cloud/deploy/grant-role.py --project dore-2b071 you@gmail.com admin
  python cloud/deploy/grant-role.py --project dore-2b071 someone@gmail.com none   # revoke

The person must have signed in to DoRe with Google once, so their account exists.
"""

import argparse
import os
import sys
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--project", required=True)
    ap.add_argument("--database", default="(default)")
    ap.add_argument("email")
    ap.add_argument("role", choices=["admin", "moderator", "none"])
    a = ap.parse_args()
    os.environ["SC_FIREBASE_PROJECT"] = a.project
    os.environ["SC_FIRESTORE_DB"] = a.database
    from firebase_admin import auth

    from smartcloud.admin.routes import set_role
    from smartcloud.communities import audit, backend
    be = backend.get()
    try:
        rec = auth.get_user_by_email(a.email, app=be.app)
    except auth.UserNotFoundError:
        print(f"No DoRe account for {a.email}: sign in to the app with Google once first.", file=sys.stderr)
        return 1
    role = None if a.role == "none" else a.role
    set_role(rec.uid, role)
    ref = be.db.collection("staff").document(rec.uid)
    now = datetime.now(timezone.utc)
    if role:
        ref.set({"email": rec.email, "role": role, "active": True, "granted_by": "cli", "granted_at": now,
                 "revoked_at": None}, merge=True)
    else:
        ref.set({"active": False, "revoked_at": now, "revoked_by": "cli"}, merge=True)
    audit.write(be.db, "cli", "system", "staff.grant" if role else "staff.revoke", "user", rec.uid,
                after=role, via="cli")
    print(f"{a.email}: {role or 'no role'}. They need to sign out and in again for it to apply.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
