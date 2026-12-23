"""dore's own content, posted from the DoRe Console: official communities and what they publish.

Official communities are owned by one shared system account (OFFICIAL_UID), so every Console admin can manage
them, are verified from the start (Discover lists verified communities first) and skip the daily limits that
keep people's own posting in check. Everything else goes through the same code as the app (communities/api.py):
handle rules, file checks (size, SHA-256, real file type), text extraction and the follower notification.

Posting a file takes three calls, like the app: create the draft (title, mime, size, sha256), send the bytes,
publish. A text update is created and published in one go.
"""

import hashlib

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field

from ..auth import MAX_FILE_BODY
from ..communities import audit, backend, rules
from ..communities.api import (KIND_PATTERN, Caller, CommunityIn, PublicationIn, community_out, create_community,
                               create_publication, publication_out, publish)
from .auth import Staff, admin_only, any_staff

OFFICIAL_UID = "dore-official"
router = APIRouter(prefix="/official")


def _fs():
    from firebase_admin import firestore
    return firestore


def _official() -> Caller:
    return Caller(OFFICIAL_UID, anonymous=False, moderator=True, official=True)


def _official_community(db, cid: str) -> dict:
    snap = db.collection("communities").document(cid).get()
    d = snap.to_dict() if snap.exists else None
    if not d or d.get("owner_uid") != OFFICIAL_UID or d.get("status") == "removed":
        raise HTTPException(404, "official community not found")
    return d


@router.get("")
def list_official(s: Staff = Depends(any_staff)) -> dict:
    db = backend.get().db
    fs = _fs()
    items = []
    for snap in db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", OFFICIAL_UID)).limit(50).stream():
        d = snap.to_dict() or {}
        if d.get("status") == "removed":
            continue
        pubs = [publication_out(p.id, p.to_dict()) for p in
                db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", snap.id)).limit(100).stream()]
        pubs.sort(key=lambda p: p.get("published_at") or p.get("created_at") or "", reverse=True)
        items.append({"community": community_out(snap.id, d), "publications": pubs})
    items.sort(key=lambda x: x["community"]["name"].lower())
    return {"items": items}


class OfficialCommunityIn(BaseModel):
    handle: str = Field(max_length=31)
    name: str = Field(min_length=2, max_length=80)
    description: str = Field(default="", max_length=500)
    kind: str = Field(default="other", pattern=KIND_PATTERN)


@router.post("/communities", status_code=201)
def new_community(body: OfficialCommunityIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    out = create_community(CommunityIn(**body.model_dump()), _official())
    cid = out["community"]["id"]
    db.collection("communities").document(cid).update({"verified": True, "official": True})
    audit.write(db, s.uid, s.role, "official.community_create", "community", cid, after=out["community"]["handle"])
    d = db.collection("communities").document(cid).get().to_dict()
    return {"community": community_out(cid, d)}


class OfficialPostIn(BaseModel):
    title: str = Field(min_length=2, max_length=140)
    kind: str = Field(pattern="^(file|text)$")
    text: str | None = Field(default=None, max_length=rules.MAX_TEXT_UPDATE)
    mime: str | None = Field(default=None, max_length=100)
    size: int | None = Field(default=None, ge=1)
    sha256: str | None = Field(default=None, pattern="^[0-9a-f]{64}$")
    category: str = Field(default="other", pattern="^(book|notes|notice|form|other)$")
    description: str = Field(default="", max_length=600)
    allow_saving: bool = True
    allow_discussions: bool = True
    notify: bool = True


@router.post("/communities/{cid}/publications", status_code=201)
def new_post(cid: str, body: OfficialPostIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    _official_community(db, cid)
    draft = create_publication(cid, PublicationIn(**body.model_dump(), rights_confirmed=True), _official())
    pid = draft["publication"]["id"]
    audit.write(db, s.uid, s.role, "official.publication_create", "publication", pid)
    if body.kind == "text":
        return _publish(db, pid, s)
    return {"publication": draft["publication"]}


@router.put("/publications/{pid}/content", max_body_size=MAX_FILE_BODY)
async def put_content(pid: str, request: Request, s: Staff = Depends(admin_only)) -> dict:
    be = backend.get()
    db = be.db
    snap = db.collection("publications").document(pid).get()
    p = snap.to_dict() if snap.exists else None
    if not p:
        raise HTTPException(404, "publication not found")
    _official_community(db, p["community_id"])
    if p["status"] != "draft" or p["kind"] != "file":
        raise HTTPException(409, "this publication isn't waiting for a file")
    data = await request.body()
    if len(data) != p["size"] or hashlib.sha256(data).hexdigest() != p["sha256"]:
        raise HTTPException(422, "the file doesn't match what was declared")
    be.write_blob(p["storage_path"], data, backend.stored_type(p["mime"]))
    return {"ok": True}


@router.post("/publications/{pid}/publish")
def publish_post(pid: str, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    snap = db.collection("publications").document(pid).get()
    if not snap.exists:
        raise HTTPException(404, "publication not found")
    _official_community(db, snap.to_dict()["community_id"])
    return _publish(db, pid, s)


def _publish(db, pid: str, s: Staff) -> dict:
    out = publish(pid, _official())
    audit.write(db, s.uid, s.role, "official.publish", "publication", pid)
    return out
