"""Account views and actions for admins: masked by default, every reveal and change audited.

What an admin sees of an account: a short uid, sign-in type, created and last sign-in times, disabled or
not, strikes, staff role, and per platform the app version with first and last seen (opted-in people only).
Never documents, questions, install ids, push tokens or event histories.
"""

from datetime import datetime, timezone

from fastapi import HTTPException

from ..communities import backend


def _fs():
    from firebase_admin import firestore
    return firestore


def _iso(v):
    if isinstance(v, datetime):
        return v.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")
    return None


def _ms(ms):
    return datetime.fromtimestamp(ms / 1000, timezone.utc).isoformat().replace("+00:00", "Z") if ms else None


def mask(email: str | None) -> str:
    if not email or "@" not in email:
        return ""
    name, domain = email.split("@", 1)
    return f"{name[:1]}•••@{domain}"


def row(record, profile: dict, staff_doc: dict | None, known: dict | None = None) -> dict:
    """One account as the console lists it. record: firebase_admin.auth.UserRecord (or None); known: the saved groups."""
    from ..communities import access
    from . import grants
    known = access.groups(backend.get().db) if known is None else known
    admin = bool((staff_doc or {}).get("active")) and (staff_doc or {}).get("role") == "admin"
    usage = profile.get("usage") or {}
    return {
        "uid": record.uid if record else profile.get("_uid"),
        "email_masked": mask(record.email if record else None),
        "providers": sorted({p.provider_id for p in (record.provider_data if record else [])}) or
                     (["anonymous"] if record and not record.provider_data else []),
        "created_at": _ms(record.user_metadata.creation_timestamp) if record else _iso(profile.get("created_at")),
        "last_sign_in": _ms(record.user_metadata.last_sign_in_timestamp) if record else None,
        "disabled": bool(record.disabled) if record else None,
        "strikes": int(profile.get("strikes", 0) or 0),
        "role": (staff_doc or {}).get("role") if (staff_doc or {}).get("active") else None,
        "usage": {p: {"app_version": u.get("app_version"), "first_seen": _iso(u.get("first_seen")),
                      "last_seen": _iso(u.get("last_seen"))} for p, u in usage.items() if isinstance(u, dict)},
        "exists": record is not None,
        # Whether they gave the details that open Home, and whether an admin let them into Community.
        "details_given": bool((profile.get("registration") or {}).get("completed_at")),
        "community": admin or access.allowed(profile, "community", known),
        "came_by": profile.get("came_by"),
        **{k: v for k, v in grants.person("", profile).items() if k in ("name", "username", "place")},
        # My Space, as totals only: the app never sends file names or text.
        "space": {k: sum(int(d.get(k) or 0) for d in (profile.get("space") or {}).values())
                  for k in ("files", "pages", "words", "pictures", "tables", "topics")},
    }


def registration(profile: dict) -> dict | None:
    """What the person registered with."""
    d = profile.get("registration")
    if not d:
        return None
    return {**{k: d.get(k) or "" for k in ("first_name", "last_name", "country")},
            "completed_at": _iso(d.get("completed_at"))}


def records(uids: list[str]) -> dict:
    from firebase_admin import auth
    out = {}
    for i in range(0, len(uids), 100):
        res = auth.get_users([auth.UidIdentifier(u) for u in uids[i:i + 100]], app=backend.get().app)
        for r in res.users:
            out[r.uid] = r
    return out


def find(q: str):
    """An exact email or uid; never a partial match, so the page can't be used to browse emails."""
    from firebase_admin import auth
    app = backend.get().app
    try:
        return auth.get_user_by_email(q, app=app) if "@" in q else auth.get_user(q, app=app)
    except Exception:
        return None


def close_account(be, uid: str) -> bool:
    """Signs the person out everywhere and keeps them out. False when there is no such account."""
    from firebase_admin import auth
    try:
        auth.update_user(uid, disabled=True, app=be.app)
    except auth.UserNotFoundError:
        return False
    auth.revoke_refresh_tokens(uid, app=be.app)
    return True


def require_target(uid: str, actor_uid: str) -> None:
    if uid == actor_uid:
        raise HTTPException(409, "you can't do this to your own account")
