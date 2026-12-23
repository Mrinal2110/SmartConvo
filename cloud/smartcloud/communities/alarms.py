"""The break-out alarm: a phone says that posted code tried to leave the sealed box it runs in.

The phone has already stopped the file. Here the attempt is written down for the admins, and the post and its poster are
stopped until an admin decides (admin/safety.py). The person who opened the file is never touched.

A report comes from somebody's phone, so it can be made up to get a creator into trouble. One stranger's report only
raises the alarm. The post is hidden and its poster paused when the report comes from the poster's own account, or when
MANY different people report the same post, not counting accounts made this week. No account is closed here.

alarms/{post id}, or alarms/preview_{uid} for a file its creator was only trying out: who posted it, what was tried, how
many people reported it. "by" (who reported) and "counted" (those whose account is old enough) never leave the server.
"""

from datetime import timedelta
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field

from ..auth import require_app
from . import backend, tagstore
from .api import MAX_FILES, Caller, _counter_ref, _fs, _now, _profile, _take, full_account

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

MANY = 2       # different people whose reports stop a post
REPORTER_DAYS = 7  # a younger account only rings the alarm, or a few made this minute could stop any post
A_DAY = 20     # reports one person can send in a day
KEEP = 50      # reporters remembered for one alarm
# The types that run on a phone. Nothing in a PDF, a picture or plain text can try to leave the box.
RUNS = ("text/html", "text/javascript", "application/javascript", "text/x-python")


class BlockedIn(BaseModel):
    """Only real attempts to break out. Wanting the internet, hanging or using much memory is not one, and isn't sent."""
    publication_id: str | None = Field(default=None, pattern="^[0-9a-f]{20}$")  # None: my own file, before posting it
    file: int = Field(default=0, ge=0, le=MAX_FILES - 1)
    kind: Literal["phone_files", "other_app_data", "start_app"]
    app_version: str = Field(default="", max_length=20)


@router.post("/blocked")
def blocked(body: BlockedIn, c: Caller = Depends(full_account)) -> dict:
    db = backend.get().db
    fs = _fs()
    pid = body.publication_id
    pref = db.collection("publications").document(pid) if pid else None
    p = (pref.get().to_dict() or {}) if pref else {}
    poster = p.get("author_uid") if pid else c.uid
    own = poster == c.uid
    if pid and (not p or (p["status"] not in ("ready", "hidden") and not own) or body.file > len(p.get("files") or [])):
        raise HTTPException(404, "publication not found")
    if pid and ([p.get("mime")] + [f.get("mime") for f in p.get("files") or []])[body.file] not in RUNS:
        raise HTTPException(422, "this type of file runs no code")
    known = _now() - _profile(db, c.uid)["created_at"] >= timedelta(days=REPORTER_DAYS)
    aref = db.collection("alarms").document(pid or f"preview_{c.uid}")
    counter = _counter_ref(db, c.uid, "blocked")
    # Staff try hostile files on purpose, and dore's own posts belong to no person: the alarm rings, nobody is paused.
    staff = bool((db.collection("staff").document(poster).get().to_dict() or {}).get("active"))
    person = not staff and (own or db.collection("users").document(poster).get().exists)
    group = db.collection("communities").document(p["community_id"]).get().to_dict() or {} if pid else {}

    @fs.transactional
    def run(txn) -> bool:
        used = counter.get(transaction=txn)
        a = aref.get(transaction=txn).to_dict() or {}
        cur = (pref.get(transaction=txn).to_dict() or {}) if pref else {}
        _take(txn, counter, used, A_DAY)
        closed = a.get("state") == "closed"
        # A posted file never changes, so what an admin called a false alarm stays one.
        if closed and pid and (a.get("outcome") == "attack" or body.kind in (a.get("settled") or [])):
            return False
        now = _now()
        if not a or closed:
            a = {"publication_id": pid, "title": p.get("title", ""), "poster_uid": poster, "state": "open",
                 "first_at": now, "kinds": {}, "files": [], "by": [], "counted": [], "own": False, "hid": False, "paused": False,
                 "settled": a.get("settled") or []}
        a["kinds"] = {**a["kinds"], body.kind: a["kinds"].get(body.kind, 0) + 1}
        a["files"] = sorted({*a["files"], body.file})
        a["by"] = list(dict.fromkeys([*a["by"], c.uid]))[:KEEP]
        if known:
            a["counted"] = list(dict.fromkeys([*a["counted"], c.uid]))[:KEEP]
        a.update(last_at=now, own=a["own"] or own, app_version=body.app_version)
        stop = a["own"] or len(a["counted"]) >= MANY
        if stop and cur.get("status") == "ready":
            txn.update(pref, {"status": "hidden", "hidden_by_alarm": True})
            tagstore.count(db, cur.get("hashtags") or [], group.get("kind", "other"), -1, batch=txn)
            a["hid"] = True
        if stop and person and not a["paused"]:
            txn.set(db.collection("users").document(poster), {"posting_paused": fs.ArrayUnion([aref.id])}, merge=True)
            a["paused"] = True
        txn.set(aref, a)
        return stop

    return {"ok": True, "stopped": run(db.transaction())}
