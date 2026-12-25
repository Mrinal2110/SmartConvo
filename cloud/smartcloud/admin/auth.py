"""Who may call the console API.

Every route takes `Depends(staff(...))`. A call passes only when all of these hold:
  1. a valid Firebase ID token that has not been revoked (401 otherwise);
  2. signed in with an allowed provider (Google) and a verified email (403);
  3. the token's "role" claim is one the route allows (403);
  4. staff/{uid} exists, is active and has the same role: revoking a role takes effect on the next call,
     without waiting for the token to expire (403);
  5. the sign-in is under SESSION_HOURS old (401 "sign in again");
  6. for destructive routes (fresh=True), the sign-in is under FRESH_MINUTES old (401 "reauth").
The browser only hides what a role can't use; this is the only place that decides. The app's server asks staff_role()
and too_old() too, before it lets anyone act as a moderator (communities/api.py).
"""

import os
import time

from fastapi import Depends, Header, HTTPException

from ..communities import backend

ROLES = ("admin", "moderator", "writer")
MODERATORS = ("admin", "moderator")  # a writer (Bru, 25 Dec) only posts in folenzo's own communities: see official.py
SESSION_HOURS = 12
FRESH_MINUTES = 10
# Google only in production. The emulator tests sign in through the Auth emulator's fake Google provider.
PROVIDERS = tuple(p for p in os.environ.get("SC_ADMIN_PROVIDERS", "google.com").split(",") if p)


class Staff:
    def __init__(self, uid: str, email: str, role: str, name: str = ""):
        self.uid, self.email, self.role, self.name = uid, email, role, name

    @property
    def admin(self) -> bool:
        return self.role == "admin"


def _verify(authorization: str | None) -> dict:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(401, "sign in first")
    from firebase_admin import auth
    try:
        return auth.verify_id_token(authorization[7:], app=backend.get().app, check_revoked=True)
    except auth.UserDisabledError:
        raise HTTPException(403, "this account is blocked")
    except Exception:
        raise HTTPException(401, "sign-in expired, sign in again")


def staff_role(claims: dict) -> str:
    """Points 2 to 4 above: the role of a verified token's owner, or a 403."""
    provider = (claims.get("firebase") or {}).get("sign_in_provider", "")
    if provider not in PROVIDERS or not claims.get("email_verified"):
        raise HTTPException(403, "staff sign in with a verified Google account")
    role = claims.get("role")
    if role not in ROLES:
        raise HTTPException(403, "staff only")
    doc = backend.get().db.collection("staff").document(claims["uid"]).get()
    d = doc.to_dict() if doc.exists else {}
    if not d.get("active") or d.get("role") != role:
        raise HTTPException(403, "staff only")
    return role


def too_old(auth_time: float) -> bool:
    return time.time() - auth_time > SESSION_HOURS * 3600


def staff(*allowed: str, fresh: bool = False):
    roles = allowed
    assert roles and all(r in ROLES for r in roles)

    def dep(authorization: str | None = Header(default=None)) -> Staff:
        claims = _verify(authorization)
        role = staff_role(claims)
        if role not in roles:
            raise HTTPException(403, "admins only" if roles == ("admin",) else "not allowed for this role")
        signed_in = float(claims.get("auth_time", 0))
        if too_old(signed_in):
            raise HTTPException(401, "sign in again")
        if fresh and time.time() - signed_in > FRESH_MINUTES * 60:
            raise HTTPException(401, "reauth")
        return Staff(claims["uid"], claims.get("email", ""), role, claims.get("name", ""))
    return dep


signed_staff = staff(*ROLES)  # a writer too: only for what everyone who posts needs
any_staff = staff(*MODERATORS)
posters = staff("admin", "writer")
admin_only = staff("admin")
admin_fresh = staff("admin", fresh=True)


def scheduler_job(authorization: str | None = Header(default=None)) -> None:
    """Cloud Scheduler jobs: a Google OIDC token for the scheduler service account, nothing else."""
    from ..communities.api import SCHEDULER_AUDIENCE, SCHEDULER_EMAIL
    if not SCHEDULER_AUDIENCE or not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(403, "not allowed")
    from google.auth.transport.requests import Request as GRequest
    from google.oauth2 import id_token
    try:
        claims = id_token.verify_oauth2_token(authorization[7:], GRequest(), SCHEDULER_AUDIENCE)
    except Exception:
        raise HTTPException(403, "not allowed")
    if claims.get("email") != SCHEDULER_EMAIL or not claims.get("email_verified"):
        raise HTTPException(403, "not allowed")


__all__ = ["Staff", "staff", "signed_staff", "any_staff", "posters", "admin_only", "admin_fresh", "scheduler_job", "Depends"]
