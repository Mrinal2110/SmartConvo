"""Everyone's own page (Mrinal, 23 Dec: anybody can post). It is made by itself with the first post, so nobody has to
start a community to share a file.

Underneath it is a community record with "personal": true, owned by that one person, so files, hashtags, saving,
comments, reports, takedown and account deletion are the same code. It never shows as a community: not in search, in
Discover or in the count of communities a person made. People follow the person, not the page.
"""

import hashlib
from datetime import datetime

from fastapi import APIRouter, Depends, HTTPException, Query

from ..auth import require_app
from . import backend
from .api import (Caller, PublicationIn, _fs, _iso, _now, _profile, caller, create_publication, full_account,
                  publication_out, publishing_open, shown_name)

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])
KIND = "person"  # not one of api.KINDS, so nobody can make a community of this kind
PAGE = 30
# What a person sees of their own posts. "waiting": someone at dore looks at the file first.
MINE = ("draft", "waiting", "ready", "hidden", "removed")


def page_id(uid: str) -> str:
    """Always the same for one account, so two posts sent at once can't make two pages."""
    return "p" + hashlib.sha256(f"own page:{uid}".encode()).hexdigest()[:19]


def _page(db, uid: str) -> dict:
    """The person's page, made now if this is their first post."""
    me = _profile(db, uid)
    ref = db.collection("communities").document(page_id(uid))
    fs = _fs()

    @fs.transactional
    def run(txn) -> dict:
        have = ref.get(transaction=txn).to_dict()
        if have:
            return have
        # No handle, name_lc or search words: the username is held by the person, and community search passes it by.
        data = {"personal": True, "kind": KIND, "handle": "", "username": me.get("username") or "", "name": shown_name(me),
                "description": "", "owner_uid": uid, "admins": [], "verified": False, "followers": 0, "publications": 0,
                "reports": 0, "status": "active", "created_at": _now(), "allow_ask": True, "allow_saving": True}
        txn.set(ref, data)
        return data

    return run(db.transaction())


def rename(db, uid: str) -> None:
    """After a new name or @username: the page and every post on it show the new one."""
    ref = db.collection("communities").document(page_id(uid))
    page = ref.get().to_dict()
    if not page:
        return
    me = db.collection("users").document(uid).get().to_dict() or {}
    name, username = shown_name(me), me.get("username") or ""
    if (page.get("name"), page.get("username")) == (name, username):
        return
    ref.update({"name": name, "username": username})
    batch, n = db.batch(), 0
    for s in db.collection("publications").where(filter=_fs().FieldFilter("community_id", "==", ref.id)).select([]).stream():
        batch.update(s.reference, {"community_name": name, "community_handle": username})
        n += 1
        if n % 400 == 0:  # Firestore takes 500 writes at a time
            batch.commit()
            batch = db.batch()
    batch.commit()


@router.post("/me/publications", status_code=201, dependencies=[Depends(publishing_open)])
def post(body: PublicationIn, c: Caller = Depends(full_account)) -> dict:
    """Starts a post on my own page; the reply and the next steps (upload, publish) are the same as in a community.
    "rights_confirmed" (this is mine, or I may share it) is needed with the first post and then remembered."""
    db = backend.get().db
    page = _page(db, c.uid)
    if page.get("status") != "active":
        raise HTTPException(403, detail={"code": "page_closed", "message": "your page was taken down, so you can't post"})
    out = create_publication(page_id(c.uid), body, c)
    if body.rights_confirmed and not page.get("rights_confirmed_at"):
        db.collection("communities").document(page_id(c.uid)).update(
            {"rights_confirmed_at": _now(), "rights_confirmed_by": c.uid})
    return out


@router.get("/me/publications")
def mine(before: str | None = Query(default=None, max_length=40), c: Caller = Depends(caller)) -> dict:
    """My own posts, newest first, with the ones not live yet and why ("status")."""
    db = backend.get().db
    fs = _fs()
    q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", page_id(c.uid)))
         .where(filter=fs.FieldFilter("status", "in", list(MINE))))
    if before:
        try:
            q = q.where(filter=fs.FieldFilter("created_at", "<", datetime.fromisoformat(before.replace("Z", "+00:00"))))
        except ValueError:
            raise HTTPException(422, "before must be an ISO time")
    rows = [(s.id, s.to_dict()) for s in q.order_by("created_at", direction=fs.Query.DESCENDING).limit(PAGE + 1).stream()]
    page = rows[:PAGE]
    return {"items": [{**publication_out(i, p), "created_at": _iso(p.get("created_at"))} for i, p in page],
            "next_before": _iso(page[-1][1]["created_at"]) if len(rows) > PAGE else None}
