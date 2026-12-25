"""What waits for staff: files folenzo couldn't understand (admins and moderators), and break-out alarms (admins only)."""

from datetime import datetime, timezone
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field

from ..communities import audit, backend, pictures, tagstore
from ..communities.api import ModerateIn, alert, apply_moderation, drain_outbox, files_out, go_live
from . import users
from .auth import Staff, admin_only, any_staff

router = APIRouter()
MOST = 200


def _fs():
    from firebase_admin import firestore
    return firestore


def _iso(v):
    return v.astimezone(timezone.utc).isoformat().replace("+00:00", "Z") if isinstance(v, datetime) else None


def _people(db, uids) -> dict[str, dict]:
    refs = [db.collection("users").document(u) for u in {u for u in uids if u}]
    return {x.id: x.to_dict() or {} for x in (db.get_all(refs) if refs else []) if x.exists}


# ---------------------------------------------------------------- files that wait

@router.get("/waiting-files")
def waiting_files(s: Staff = Depends(any_staff)) -> dict:
    """Oldest first. "due_at": a flagged one is taken down by itself then."""
    db = backend.get().db
    rows = [(x.id, x.to_dict() or {}) for x in db.collection("publications").where(
        filter=_fs().FieldFilter("status", "==", "waiting")).limit(MOST).stream()]
    rows.sort(key=lambda r: r[1]["waiting_since"])
    who = _people(db, [d.get("author_uid") for _, d in rows])
    return {"items": [{
        "id": i, "title": d.get("title"), "description": d.get("description", ""), "kind": d.get("kind"),
        "reason": d.get("waiting_reason"), "since": _iso(d["waiting_since"]),
        "due_at": _iso(pictures.due(d["waiting_since"])) if d.get("waiting_reason") == "flagged" else None, "community_name": d.get("community_name"),
        "files": [{k: f[k] for k in ("index", "name", "mime", "size")} for f in files_out(d)],
        "author": (d.get("author_uid") or "")[:8], "author_name": who.get(d.get("author_uid"), {}).get("name") or "",
        "author_username": who.get(d.get("author_uid"), {}).get("username") or "",
        "author_strikes": int(who.get(d.get("author_uid"), {}).get("strikes") or 0),
        **({"author_uid": d.get("author_uid")} if s.admin else {})} for i, d in rows]}


class FileDecisionIn(BaseModel):
    decision: Literal["post", "refuse"]
    note: str = Field(default="", max_length=280)


@router.post("/waiting-files/{pid}")
def decide_file(pid: str, body: FileDecisionIn, s: Staff = Depends(any_staff)) -> dict:
    """post: it goes live as if folenzo had understood it. refuse: it is removed, and kept for 30 days like any removed
    post, so it can be put back in this list. The person who posted it is told either way."""
    db = backend.get().db
    fs = _fs()
    note = body.note.strip()
    if body.decision == "refuse" and not note:
        raise HTTPException(422, "say why, for the record")
    ref = db.collection("publications").document(pid)
    p = ref.get().to_dict()
    if p is None:
        raise HTTPException(404, "not found")
    d = db.collection("communities").document(p["community_id"]).get().to_dict() or {}
    if body.decision == "post":
        if d.get("status") != "active":
            raise HTTPException(409, "the page it was posted on is no longer up")

        @fs.transactional
        def run(txn):
            cur = ref.get(transaction=txn).to_dict() or {}
            if cur.get("status") != "waiting":
                raise HTTPException(409, "somebody already decided this one")
            go_live(txn, db, pid, cur, d)
        run(db.transaction())
        audit.write(db, s.uid, s.role, "review.post", "publication", pid, note, before="waiting", after="ready")
    else:
        if p["status"] != "waiting":
            raise HTTPException(409, "somebody already decided this one")
        apply_moderation(s.uid, s.role, ModerateIn(target="publication", id=pid, action="remove",
                                                   reason=f"{'intimate' if p.get('waiting_reason') == 'flagged' else 'other'}: {note}"),
                         via="console")
    if p["author_uid"] != "folenzo-official":
        kind = "post_approved" if body.decision == "post" else "post_refused"
        batch = db.batch()
        alert(batch, db, [p["author_uid"]], f"review_{pid}", kind, p["community_id"], p["title"], publication_id=pid)
        batch.commit()
    drain_outbox(limit=5)
    return {"ok": True}


# ---------------------------------------------------------------- break-out alarms

@router.get("/alarms")
def alarms(s: Staff = Depends(admin_only)) -> dict:
    """Open alarms, newest first. How many people reported one is told, never who."""
    db = backend.get().db
    rows = [(x.id, x.to_dict() or {}) for x in db.collection("alarms").where(
        filter=_fs().FieldFilter("state", "==", "open")).limit(MOST).stream()]
    rows.sort(key=lambda r: r[1]["last_at"], reverse=True)
    who = _people(db, [a["poster_uid"] for _, a in rows])
    posts = {x.id: x.to_dict() or {} for x in db.get_all(
        [db.collection("publications").document(a["publication_id"]) for _, a in rows if a["publication_id"]])} if rows else {}
    out = []
    for i, a in rows:
        p, u = posts.get(a["publication_id"]) or {}, who.get(a["poster_uid"], {})
        out.append({"id": i, "publication_id": a["publication_id"], "title": p.get("title") or a["title"],
                    "status": p.get("status"), "mime": p.get("mime"), "kind": p.get("kind"),
                    "kinds": a["kinds"], "files": a["files"], "people": len(a["by"]), "own": a["own"],
                    "hidden": a["hid"], "paused": a["paused"], "first_at": _iso(a["first_at"]), "last_at": _iso(a["last_at"]),
                    "poster_uid": a["poster_uid"] if u else None, "poster_name": u.get("name") or "", "poster_username": u.get("username") or "",
                    "poster_strikes": int(u.get("strikes") or 0)})
    return {"items": out}


class AlarmDecisionIn(BaseModel):
    decision: Literal["false_alarm", "attack"]
    note: str = Field(default="", max_length=280)


@router.post("/alarms/{aid}")
def decide_alarm(aid: str, body: AlarmDecisionIn, s: Staff = Depends(admin_only)) -> dict:
    """false_alarm: the post comes back and its poster can post again. attack: the post is removed with a strike and the
    poster's account is closed. Both can be taken back: Posts has "put back" for 30 days, People has "enable"."""
    be = backend.get()
    db = be.db
    fs = _fs()
    ref = db.collection("alarms").document(aid)
    a = ref.get().to_dict()
    if a is None:
        raise HTTPException(404, "not found")
    attack, poster, pid = body.decision == "attack", a["poster_uid"], a["publication_id"]
    if attack:
        users.require_target(poster, s.uid)
        if (db.collection("staff").document(poster).get().to_dict() or {}).get("active"):
            raise HTTPException(409, "revoke this person's staff role first")
    pref = db.collection("publications").document(pid) if pid else None
    p = (pref.get().to_dict() or {}) if pref else {}
    group = (db.collection("communities").document(p["community_id"]).get().to_dict() or {}) if p else {}

    @fs.transactional
    def close(txn) -> dict:
        cur = ref.get(transaction=txn).to_dict() or {}
        post = (pref.get(transaction=txn).to_dict() or {}) if pref else {}
        if cur.get("state") != "open":
            raise HTTPException(409, "somebody already decided this one")
        if post.get("hidden_by_alarm"):
            back = not attack and post["status"] == "hidden"
            private = bool(post.get("kept_private"))  # its owner took it down meanwhile: it goes back to them alone
            txn.update(pref, {"hidden_by_alarm": fs.DELETE_FIELD,
                              **({"status": "private" if private else "ready"} if back else {})})
            if back and not private:
                tagstore.count(db, post.get("hashtags") or [], group.get("kind", "other"), +1, batch=txn)
            elif back:  # hiding it left its page's count as it was; now it is down for good
                txn.update(db.collection("communities").document(post["community_id"]), {"publications": fs.Increment(-1)})
        if cur["paused"] and not attack:
            txn.update(db.collection("users").document(poster), {"posting_paused": fs.ArrayRemove([aid])})
        settled = cur.get("settled") or []
        txn.update(ref, {"state": "closed", "outcome": body.decision, "closed_at": datetime.now(timezone.utc),
                         "closed_by": s.uid, "settled": settled if attack else sorted({*settled, *cur["kinds"]})})
        return post

    post = close(db.transaction())
    if attack:
        if post and post["status"] in ("ready", "hidden", "waiting", "draft", "private"):
            apply_moderation(s.uid, s.role, ModerateIn(target="publication", id=pid, action="remove", strike=True,
                                                       reason="other: tried to break out of its box"), via="console")
        if users.close_account(be, poster):
            audit.write(db, s.uid, s.role, "user.disable", "user", poster, "Posted code that tried to break out",
                        before=False, after=True)
    audit.write(db, s.uid, s.role, "alarm.attack" if attack else "alarm.false", "publication" if pid else "user",
                pid or poster, body.note.strip(), extra={"kinds": a["kinds"], "people": len(a["by"])})
    return {"ok": True}
