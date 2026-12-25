"""Gives or takes a panel role from the command line. deploy/make-admin.sh runs it for the first admin; after that, admins
manage roles in the panel (Staff).

    python -m tools.grant_role you@gmail.com admin
    python -m tools.grant_role someone@gmail.com none   # takes it away

The person must have signed in to the app with Google once, so their account exists.
"""

import argparse
import sys
from datetime import datetime, timezone


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("email")
    ap.add_argument("role", choices=["admin", "moderator", "writer", "none"])
    a = ap.parse_args()
    from firebase_admin import auth

    from smartcloud.admin.routes import set_role
    from smartcloud.communities import audit, backend
    be = backend.get()
    try:
        rec = auth.get_user_by_email(a.email, app=be.app)
    except auth.UserNotFoundError:
        print(f"No account for that address: sign in to the app with Google once first.", file=sys.stderr)
        return 1
    role = None if a.role == "none" else a.role
    if role and not (rec.email_verified and "google.com" in {p.provider_id for p in rec.provider_data}):
        print("That address isn't confirmed with Google: sign in to the app with Google first.", file=sys.stderr)
        return 1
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
    print(f"Role is now: {role or 'none'}. They need to sign out and in again for it to apply.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
