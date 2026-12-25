"""Who may use the app, and what they agreed to (Bru, 25 Dec: 18 and over, US rules first).

The phone asks the birth date before Google sign-in and never sends it. What reaches the server is only that the person
said they are 18 or over, and which Terms and Privacy policy they agreed to, with the time. The words themselves are kept
once in legal_versions/{version}, so it can be shown later what somebody agreed to.

Until that is recorded the server refuses everything except leaving (check(), called by access.check). Somebody whose
phone said they are under 18 can only delete the account.
"""

import hashlib
import threading

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel

from ..auth import require_app
from . import backend, config, legal
from .api import Caller, _fs, _iso, _now, caller

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

# Works before anything was agreed: saying it, asking whether it was said, the app's look, updates, and leaving.
FREE = {"GET /me/agree", "PUT /me/agree", "DELETE /me", "DELETE /me/push-token", "GET /app/look", "GET /app/backgrounds/{bid}/{theme}", "GET /app/latest"}

_known: set[str] = set()  # accounts seen to have agreed; an agreement is never taken back, only erased with the account
_lock = threading.Lock()


def version(text: str) -> str:
    return hashlib.sha256(text.encode()).hexdigest()[:12]


def _keep(db, name: str, text: str) -> str:
    """The version of the words shown today, kept once."""
    v = version(text)
    ref = db.collection("legal_versions").document(v)
    if not ref.get().exists:
        ref.set({"name": name, "text": text, "first_agreed_at": _now()})
    return v


def forget(uid: str) -> None:
    with _lock:
        _known.discard(uid)


def allowed(uid: str) -> bool:
    if uid in _known:
        return True
    me = backend.get().db.collection("users").document(uid).get().to_dict() or {}
    if me.get("under_age") or not (me.get("agreement") or {}).get("at"):
        return False
    with _lock:
        if len(_known) > 50_000:
            _known.clear()
        _known.add(uid)
    return True


def check(key: str, uid: str) -> None:
    """[key]: "PUT /me/agree", as in access.py."""
    if key not in FREE and not allowed(uid):
        raise HTTPException(403, detail={"code": "agree_first", "message": "update the app, then confirm your age and agree to the terms"})


class AgreeIn(BaseModel):
    adult: bool         # what the birth date typed on the phone came to; the date itself stays there
    terms: bool = False  # the box that starts empty


def _out(me: dict) -> dict:
    a = me.get("agreement") or {}
    return {"agreed": bool(a.get("at")) and not me.get("under_age"), "under_age": bool(me.get("under_age")), "at": _iso(a.get("at"))}


@router.get("/me/agree")
def agreed(c: Caller = Depends(caller)) -> dict:
    return _out(backend.get().db.collection("users").document(c.uid).get().to_dict() or {})


@router.put("/me/agree")
def agree(body: AgreeIn, request: Request, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    ref = db.collection("users").document(c.uid)
    me = ref.get().to_dict() or {}
    if me.get("under_age"):  # a second try with another date doesn't open it
        return _out(me)
    if not body.adult:
        ref.set({"under_age": True, "under_age_at": _now()}, merge=True)
        forget(c.uid)
        return _out({**me, "under_age": True})
    if not body.terms:
        raise HTTPException(422, "agree to the terms first")
    texts = config.get("legal", db)
    now = _now()
    data = {"at": now, "adult_at": now, **{k: _keep(db, k, legal.words(texts[k], "https://" + request.url.netloc)) for k in ("terms", "privacy")}}
    ref.set({"agreement": data}, merge=True)
    fs = _fs()
    if me.get("registration"):  # asked until 25 Dec, and no longer: what was kept goes
        ref.update({"show_place": fs.DELETE_FIELD, **{f"registration.{k}": fs.DELETE_FIELD for k in ("mobile", "state", "city")}})
    return _out({**me, "agreement": data})
