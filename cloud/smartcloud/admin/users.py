"""Account views and actions for admins: masked by default, every reveal and change audited.

What an admin sees of an account: a short uid, sign-in type, created and last sign-in times, disabled or
not, strikes, staff role, and per platform the app version with first and last seen (opted-in people only).
Never documents, questions, install ids, push tokens or event histories.
"""

from datetime import datetime, timezone

from fastapi import HTTPException

from ..communities import backend
from ..communities.api import all_paths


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


def mask_mobile(number: str | None) -> str:
    return f"{number[:3]}•••••{number[-3:]}" if number else ""


def registration(profile: dict) -> dict | None:
    """What the person registered with, the number masked; revealing it is logged like the email."""
    d = profile.get("registration")
    if not d:
        return None
    return {**{k: d.get(k) or "" for k in ("first_name", "last_name", "country", "state", "city")},
            "mobile_masked": mask_mobile(d.get("mobile")), "completed_at": _iso(d.get("completed_at"))}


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


def _delete_query(db, query, limit: int = 5000) -> int:
    n = 0
    while n < limit:
        snaps = list(query.limit(300).stream())
        if not snaps:
            break
        batch = db.batch()
        for s in snaps:
            batch.delete(s.reference)
        batch.commit()
        n += len(snaps)
    return n


def erase(uid: str) -> dict:
    """Deletes an account and everything folenzo holds about it on the server (DPDP Act / GDPR erasure).

    Removes: Firebase Auth user, users/{uid} and its inbox, usage events, follows (follower counts fixed),
    the person's own notes and reports, push tokens, and the communities they own with all their
    publications and files. Communities they help run as an admin lose them as an admin. Counters and
    replay records expire by TTL within a week. The audit log keeps the uid only."""
    from ..communities import numbers, pages, people, social
    be = backend.get()
    db = be.db
    fs = _fs()
    counts: dict[str, int] = {}
    counts["usage"] = _delete_query(db, db.collection("usage").where(filter=fs.FieldFilter("uid", "==", uid)), 100000)
    follows = list(db.collection("follows").where(filter=fs.FieldFilter("uid", "==", uid)).limit(2000).stream())
    for f in follows:
        cid = (f.to_dict() or {}).get("community_id")
        f.reference.delete()
        if cid:
            numbers.left(db, cid, f.to_dict())
            cref = db.collection("communities").document(cid)
            if cref.get().exists:
                cref.update({"followers": fs.Increment(-1), "admins": fs.ArrayRemove([uid])})
    counts["follows"] = len(follows)
    counts["notes"] = _delete_query(db, db.collection("notes").where(filter=fs.FieldFilter("requester_uid", "==", uid)))
    counts["reports"] = _delete_query(db, db.collection("reports").where(filter=fs.FieldFilter("reporter_uid", "==", uid)))
    for a in db.collection("alarms").where(filter=fs.FieldFilter("by", "array_contains", uid)).limit(2000).stream():
        a.reference.update({"by": fs.ArrayRemove([uid]), "counted": fs.ArrayRemove([uid])})
    counts["alarms"] = _delete_query(db, db.collection("alarms").where(filter=fs.FieldFilter("poster_uid", "==", uid)))
    counts["push_tokens"] = _delete_query(db, db.collection("push_tokens").where(filter=fs.FieldFilter("uid", "==", uid)))
    owned = list(db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", uid)).limit(200).stream())
    pubs = 0
    for c in owned:
        for p in db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", c.id)).stream():
            d = p.to_dict() or {}
            for path in all_paths(p.id, d):
                be.delete_blob(path)
            p.reference.delete()
            pubs += 1
        for col in ("follows", "notes"):
            _delete_query(db, db.collection(col).where(filter=fs.FieldFilter("community_id", "==", c.id)))
        handle = (c.to_dict() or {}).get("handle")
        if handle:
            db.collection("handles").document(handle).delete()
        pages.erase_community(be, c.id)
        c.reference.delete()
    counts["communities"], counts["publications"] = len(owned), pubs
    db.collection("tick_requests").document(uid).delete()
    people.erase(db, uid)
    social.erase(db, uid)
    pages.erase(be, uid)  # the questions they asked communities, and their photo
    user = db.collection("users").document(uid)
    username = (user.get().to_dict() or {}).get("username")
    if username:
        db.collection("handles").document(username).delete()
    counts["inbox"] = _delete_query(db, user.collection("inbox"))
    user.delete()
    from firebase_admin import auth
    try:
        auth.delete_user(uid, app=be.app)
        counts["auth"] = 1
    except Exception:
        counts["auth"] = 0
    return counts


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
