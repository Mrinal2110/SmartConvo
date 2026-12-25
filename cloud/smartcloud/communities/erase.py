"""Deleting an account and everything the server holds about it: the app's own "Delete account" (DELETE /me) and an
admin doing it for somebody (admin/routes.py) both come here, so neither leaves something the other removes.

What stays, and why:
- a post staff took down for harming a child, for the year the law wants it kept (EVIDENCE_DAYS in api.py);
- an open report somebody made, without their name, so what they reported is still looked at;
- the audit log, which has account ids and no names;
- daily counters, which delete themselves within a week, and safety copies for 30 days.
"""

import logging

from . import agree, backend, blocks

log = logging.getLogger("smartcloud")


def _fs():
    from firebase_admin import firestore
    return firestore


def delete_all(db, query) -> int:
    n = 0
    while snaps := list(query.limit(300).stream()):
        batch = db.batch()
        for s in snaps:
            batch.delete(s.reference)
        batch.commit()
        n += len(snaps)
    return n


def everything(uid: str) -> dict:
    """How many of each kind went. The phone's own files are not here: they never reached the server."""
    from . import numbers, pages, people, social, tagstore
    from .api import _now, all_paths
    be = backend.get()
    db = be.db
    fs = _fs()

    def mine(col: str, field: str = "uid"):
        return db.collection(col).where(filter=fs.FieldFilter(field, "==", uid))

    counts: dict[str, int] = {"usage": delete_all(db, mine("usage"))}
    follows = list(mine("follows").stream())
    for f in follows:
        d = f.to_dict() or {}
        f.reference.delete()
        if d.get("community_id"):
            numbers.left(db, d["community_id"], d)
            cref = db.collection("communities").document(d["community_id"])
            if cref.get().exists:
                cref.update({"followers": fs.Increment(-1), "admins": fs.ArrayRemove([uid])})
    counts["follows"] = len(follows)
    counts["notes"] = delete_all(db, mine("notes", "requester_uid"))
    counts["reports"] = 0
    for r in mine("reports", "reporter_uid").stream():
        if (r.to_dict() or {}).get("status") == "open":
            r.reference.update({"reporter_uid": None})
        else:
            r.reference.delete()
        counts["reports"] += 1
    delete_all(db, mine("reports", "target_id"))  # about the person or their photo
    for r in mine("answer_reports", "reporter_uid").stream():
        r.reference.update({"reporter_uid": None})
    for a in db.collection("alarms").where(filter=fs.FieldFilter("by", "array_contains", uid)).stream():
        a.reference.update({"by": fs.ArrayRemove([uid]), "counted": fs.ArrayRemove([uid])})
    counts["alarms"] = delete_all(db, mine("alarms", "poster_uid"))
    counts["push_tokens"] = delete_all(db, mine("push_tokens"))

    owned = list(mine("communities", "owner_uid").stream())
    posts = 0
    for c in owned:
        d = c.to_dict() or {}
        for p in db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", c.id)).stream():
            post = p.to_dict() or {}
            if post.get("evidence") and not post.get("purged_at"):
                continue
            if post.get("status") == "ready" and post.get("hashtags"):  # hashtag counts follow the posts that are up
                tagstore.count(db, post["hashtags"], d.get("kind", "other"), -1)
            for path in all_paths(p.id, post):
                be.delete_blob(path)
            delete_all(db, db.collection("discussions").where(filter=fs.FieldFilter("publication_id", "==", p.id)))
            p.reference.delete()
            posts += 1
        for col in ("follows", "notes"):
            delete_all(db, db.collection(col).where(filter=fs.FieldFilter("community_id", "==", c.id)))
        if d.get("handle"):
            db.collection("handles").document(d["handle"]).delete()
        pages.erase_community(be, c.id)
        c.reference.delete()
    counts["communities"], counts["publications"] = len(owned), posts

    db.collection("tick_requests").document(uid).delete()
    people.erase(db, uid)
    social.erase(db, uid)
    pages.erase(be, uid)  # the questions they asked communities, and their photo
    blocks.erase(db, uid)
    user = db.collection("users").document(uid)
    username = (user.get().to_dict() or {}).get("username")
    if username:
        db.collection("handles").document(username).delete()
    counts["inbox"] = delete_all(db, user.collection("inbox"))
    user.delete()
    agree.forget(uid)
    from firebase_admin import auth
    try:
        auth.delete_user(uid, app=be.app)
        counts["auth"] = 1
    except Exception as e:  # noqa: BLE001 - already deleted by the app, or not found
        log.warning("auth user not deleted uid=%s: %s", uid[:6], type(e).__name__)
        counts["auth"] = 0
    log.info("account data deleted uid=%s at=%s", uid[:6], _now().date())
    return counts
