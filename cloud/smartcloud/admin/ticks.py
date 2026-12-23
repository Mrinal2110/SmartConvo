"""Ticks for people: who asked, who has one, and the decision (communities/ticks.py says how a tick is stored).

Moderators see the name, the place and what the person wrote. The other registration details are for admins, on the
person's own page in the console, as everywhere else."""

from datetime import datetime, timezone
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel, Field

from ..communities import audit, backend, ownpage, ticks
from . import grants, users
from .auth import Staff, any_staff

router = APIRouter()
MOST = 500


def _fs():
    from firebase_admin import firestore
    return firestore


def admins(db) -> set[str]:
    """Admins always have the tick; it isn't given or taken here."""
    return {x.id for x in db.collection("staff").where(filter=_fs().FieldFilter("active", "==", True)).stream()
            if (x.to_dict() or {}).get("role") == "admin"}


def asked(uid: str, db) -> dict | None:
    """What this person wrote when they applied."""
    d = db.collection("tick_requests").document(uid).get().to_dict()
    return {"say": d["say"], "proof": d["proof"], "at": users._iso(d["at"]), "later": bool(d.get("later_at"))} if d else None


@router.get("/ticks")
def list_ticks(show: str = Query(default="asked", pattern="^(asked|on)$"), s: Staff = Depends(any_staff)) -> dict:
    """asked: people who applied and wait for an answer, oldest first. on: people who have it, admins first."""
    db = backend.get().db
    always = admins(db)
    if show == "asked":
        rows = {x.id: x.to_dict() or {} for x in db.collection("tick_requests").order_by("at").limit(MOST).stream()}
        rows = {u: d for u, d in rows.items() if not d.get("later_at") and u not in always}
    else:
        pages = db.collection("communities").where(filter=_fs().FieldFilter("verified", "==", True)).limit(MOST).stream()
        rows = {d["owner_uid"]: {"at": d.get("tick_at")} for d in (x.to_dict() for x in pages) if d.get("personal")}
        rows = {u: rows.get(u, {}) for u in [*sorted(always), *(u for u in rows if u not in always)]}
    refs = [db.collection("users").document(u) for u in rows]
    who = {x.id: x.to_dict() or {} for x in (db.get_all(refs) if refs else []) if x.exists}
    pages = {x.id: x.to_dict() or {} for x in (db.get_all([db.collection("communities").document(ownpage.page_id(u)) for u in rows]) if rows else []) if x.exists}
    return {"items": [{**{k: v for k, v in grants.person("", who.get(u, {})).items() if k in ("name", "username", "place")},
                       "uid": u, "at": users._iso(d.get("at")), "say": d.get("say", ""), "proof": d.get("proof", ""),
                       "strikes": int(who.get(u, {}).get("strikes") or 0), "admin": u in always,
                       "posts": pages.get(ownpage.page_id(u), {}).get("publications", 0)} for u, d in rows.items()]}


class TickDecisionIn(BaseModel):
    decision: Literal["give", "later", "take"]
    note: str = Field(default="", max_length=280)


@router.post("/ticks/{uid}")
def decide(uid: str, body: TickDecisionIn, s: Staff = Depends(any_staff)) -> dict:
    """give: also to someone who never applied, by an admin. later: they can ask again in a week. take: it goes from the
    person and from everything they posted."""
    db = backend.get().db
    ref = db.collection("tick_requests").document(uid)
    waiting = ref.get().to_dict()
    if uid in admins(db):
        raise HTTPException(409, "admins always have the tick")
    if body.decision == "later":
        if not waiting:
            raise HTTPException(404, "this person didn't ask")
        ref.update({"later_at": datetime.now(timezone.utc), "later_by": s.uid})
    elif body.decision == "give":
        if not waiting and not s.admin:
            raise HTTPException(403, "admins only")
        person = db.collection("users").document(uid).get().to_dict() or {}
        if not (person.get("registration") or {}).get("completed_at"):
            raise HTTPException(409, "this person hasn't given their details")
        ticks.give(db, uid)
        db.collection("communities").document(ownpage.page_id(uid)).update({"tick_at": datetime.now(timezone.utc), "tick_by": s.uid})
        ref.delete()
    else:
        if not ticks.has(db, uid):
            raise HTTPException(409, "this person has no tick")
        ticks.show(db, ownpage.page_id(uid), False)
    audit.write(db, s.uid, s.role, f"tick.{body.decision}", "user", uid, body.note.strip())
    return {"ok": True}
