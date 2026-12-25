"""The tick of a person. Off for everyone, except folenzo and its admins (Master, 23 Dec). A person applies, staff look at
the details they registered with, and only a yes from staff shows it (admin/ticks.py).

It is stored where a community's tick is: "verified" on the person's own page (ownpage.py) and on every post there, so
the app shows both the same way. What someone wrote when applying is in tick_requests/{uid}, for them and staff only.
"""

from datetime import timedelta
from urllib.parse import urlsplit

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field

from ..auth import require_app
from . import backend, ownpage
from .api import Caller, _folenzo_admin, _fs, _now, _profile, caller, full_account

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])
AGAIN_DAYS = 7  # after "not now", before the same person can ask once more


def show(db, cid: str, on: bool) -> None:
    """Gives a page or community the tick, or takes it, on itself and on what it has already posted."""
    db.collection("communities").document(cid).update({"verified": on})
    batch, n = db.batch(), 0
    for s in db.collection("publications").where(filter=_fs().FieldFilter("community_id", "==", cid)).select(["verified"]).stream():
        if bool((s.to_dict() or {}).get("verified")) == on:
            continue
        batch.update(s.reference, {"verified": on})
        n += 1
        if n % 400 == 0:  # Firestore takes 500 writes at a time
            batch.commit()
            batch = db.batch()
    batch.commit()


def give(db, uid: str) -> None:
    ownpage._page(db, uid)  # someone who never posted has no page yet
    show(db, ownpage.page_id(uid), True)


def has(db, uid: str) -> bool:
    return bool((db.collection("communities").document(ownpage.page_id(uid)).get().to_dict() or {}).get("verified"))


def _state(db, c: Caller) -> str:
    if has(db, c.uid) or _folenzo_admin(db, c):
        return "on"
    asked = db.collection("tick_requests").document(c.uid).get().to_dict()
    return "off" if not asked else "later" if asked.get("later_at") else "asked"


class TickIn(BaseModel):
    say: str = Field(min_length=1, max_length=280)  # who they are and why
    proof: str = Field(default="", max_length=200)  # a page that shows it


@router.get("/me/tick")
def my_tick(c: Caller = Depends(caller)) -> dict:
    return {"state": _state(backend.get().db, c)}


@router.post("/me/tick")
def ask(body: TickIn, c: Caller = Depends(full_account)) -> dict:
    db = backend.get().db
    say, proof = " ".join(body.say.split()), body.proof.strip()
    if not say:
        raise HTTPException(422, "say who you are")
    if proof and (urlsplit(proof).scheme not in ("http", "https") or not urlsplit(proof).netloc):
        raise HTTPException(422, "send a link that starts with https://")
    if not (_profile(db, c.uid).get("registration") or {}).get("completed_at"):
        raise HTTPException(403, detail={"code": "details_needed", "message": "give your details first: they are what we check"})
    if _state(db, c) == "on":
        raise HTTPException(409, "you have the tick")
    ref = db.collection("tick_requests").document(c.uid)
    later = (ref.get().to_dict() or {}).get("later_at")
    if later and _now() - later < timedelta(days=AGAIN_DAYS):
        raise HTTPException(429, f"you can ask again {AGAIN_DAYS} days after the last answer")
    ref.set({"say": say, "proof": proof, "at": _now()})
    return {"state": "asked"}
