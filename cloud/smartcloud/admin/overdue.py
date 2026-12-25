"""Nobody decided in time (Mrinal, 25 Dec): what looks nude or sexual is taken down by itself 12 hours after it was posted,
reported or asked about; 2 hours after a report from India. Every 15 minutes, by Google's scheduler.

"Taken down" is the same as Remove in the panel, without a strike: a post can be put back for 30 days, a photo is gone.
What may harm a child is only hidden. It stays on the list, because the law wants a person to look and to tell NCMEC.
Left for staff: people, whole communities, and things or reporters staff already turned down, so nobody can use
false reports to empty the app overnight.
"""

import logging
from datetime import datetime, timedelta, timezone

from fastapi import HTTPException

from ..communities import audit, backend, pictures, takedown
from ..communities.api import ModerateIn, alert, apply_moderation, drain_outbox, hide_item

log = logging.getLogger("smartcloud")
EVERY = timedelta(minutes=15)  # what is due before the next round goes in this one
WHY = "intimate: nobody decided in time"
REFUSED = 2  # as in api.report(): this many urgent reports turned down, and a person's reports hide nothing by themselves


def _fs():
    from firebase_admin import firestore
    return firestore


def _remove(target: str, i: str, why: str = WHY) -> None:
    apply_moderation("scheduler", "system", ModerateIn(target=target, id=i, action="remove", strike=False, reason=why), via="job")


def _flagged(db, by: datetime) -> int:
    n = 0
    for s in db.collection("publications").where(filter=_fs().FieldFilter("status", "==", "waiting")).stream():
        p = s.to_dict() or {}
        if p.get("waiting_reason") != "flagged" or pictures.due(p["waiting_since"]) > by:
            continue
        _remove("publication", s.id)
        batch = db.batch()
        alert(batch, db, [p["author_uid"]], f"review_{s.id}", "post_refused", p["community_id"], p["title"], publication_id=s.id)
        batch.commit()
        n += 1
    return n


def _reports(db, by: datetime) -> int:
    n = 0
    for s in db.collection("reports").where(filter=_fs().FieldFilter("status", "==", "open")).stream():
        r = s.to_dict() or {}
        if not r.get("urgent") or r["due_at"] > by or r["target"] not in ("publication", "comment", "photo"):
            continue
        if s.reference.get().to_dict().get("status") != "open":  # another report on it was closed with it a moment ago
            continue
        col = {"publication": "publications", "comment": "discussions", "photo": "users"}[r["target"]]
        item = db.collection(col).document(r["target_id"]).get().to_dict() or {}
        who = (db.collection("users").document(r["reporter_uid"]).get().to_dict() or {}) if r.get("reporter_uid") else {}
        if r["reason"] != "flagged" and (item.get("urgent_kept") or who.get("urgent_refused", 0) >= REFUSED):
            continue
        if r["reason"] == "minor":
            n += hide_item(db, r["target"], r["target_id"])
        else:
            _remove(r["target"], r["target_id"])
            n += 1
    return n


def _requests(db, by: datetime) -> int:
    n = 0
    for s in db.collection("removal_requests").where(filter=_fs().FieldFilter("status", "==", "open")).stream():
        d = s.to_dict() or {}
        pid = d.get("publication_id")
        if not d.get("urgent") or d["due_at"] > by or not pid:
            continue
        p = db.collection("publications").document(pid).get().to_dict() or {}
        if p.get("urgent_kept"):
            continue
        if d["kind"] == "child":
            n += hide_item(db, "publication", pid)
            continue
        if p.get("status") not in (None, "removed", "withdrawn"):
            _remove("publication", pid, f"{WHY}, request {s.id}")
        takedown.close(db, s.id, "removed", "Nobody decided in time", "scheduler")
        audit.write(db, "scheduler", "system", "request.removed", "request", s.id, "Nobody decided in time", extra={"kind": d["kind"]}, via="job")
        n += 1
    return n


def run(now: datetime | None = None) -> int:
    db = backend.get().db
    by = (now or datetime.now(timezone.utc)) + EVERY
    n = 0
    for part in (_flagged, _reports, _requests):
        try:
            n += part(db, by)
        except (HTTPException, KeyError, ValueError) as e:  # decided by staff in this very second: the next round sees it
            log.warning("overdue %s: %s", part.__name__, type(e).__name__)
    drain_outbox(limit=20)
    return n
