"""Blocking a person (Bru, 25 Dec: from Settings, by name or username). It works both ways: neither sees the other's posts,
comments, questions or page, and neither can follow, comment on or save the other's things. Nobody is told.

One record per account, blocks/{uid}: "out" the people they blocked, "by" the people who blocked them. Staff see everything.
"""

import threading
import time

from fastapi import APIRouter, Depends, HTTPException, Query

from ..auth import require_app
from . import backend
from .api import Caller, _fs, _now, caller, shown_name

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])
MOST = 500
_TTL = 15.0
_kept: dict[str, tuple[float, frozenset[str]]] = {}
_lock = threading.Lock()


def _forget(*uids: str) -> None:
    with _lock:
        for u in uids:
            _kept.pop(u, None)


def hidden(db, uid: str) -> frozenset[str]:
    """Everybody [uid] doesn't see and isn't seen by. Kept for a few seconds."""
    now = time.monotonic()
    with _lock:
        hit = _kept.get(uid)
    if hit and now - hit[0] < _TTL:
        return hit[1]
    d = db.collection("blocks").document(uid).get().to_dict() or {}
    out = frozenset([*(d.get("out") or []), *(d.get("by") or [])])
    with _lock:
        if len(_kept) > 20_000:
            _kept.clear()
        _kept[uid] = (now, out)
    return out


def _rows(db, uid: str) -> list[dict]:
    ids = (db.collection("blocks").document(uid).get().to_dict() or {}).get("out") or []
    got = {s.id: s.to_dict() or {} for s in (db.get_all([db.collection("users").document(u) for u in ids]) if ids else [])}
    return [{"username": got[u]["username"], "name": shown_name(got[u])} for u in reversed(ids) if got.get(u, {}).get("username")]


@router.get("/me/blocks")
def mine(c: Caller = Depends(caller)) -> dict:
    return {"items": _rows(backend.get().db, c.uid)}


@router.get("/me/blocks/find")
def find(q: str = Query(min_length=2, max_length=40), c: Caller = Depends(caller)) -> dict:
    """People whose username or name starts with [q], to block one in Settings. Both spellings are tried for a name:
    as typed, and with capital first letters."""
    db = backend.get().db
    fs = _fs()
    q = " ".join(q.split()).lstrip("@")
    ways = {("username", q.lower().replace(" ", "_")), ("name", q), ("name", q.title())} if q else set()
    away = set((db.collection("blocks").document(c.uid).get().to_dict() or {}).get("out") or []) | {c.uid}
    got = {}
    for field, start in ways:
        for s in (db.collection("users").where(filter=fs.FieldFilter(field, ">=", start))
                  .where(filter=fs.FieldFilter(field, "<", start + "\uf8ff")).limit(20).stream()):
            d = s.to_dict() or {}
            if d.get("username") and s.id not in away:
                got[d["username"]] = shown_name(d)
    return {"items": [{"username": u, "name": got[u]} for u in sorted(got)[:20]]}


@router.put("/people/{username}/block")
def block(username: str, c: Caller = Depends(caller)) -> dict:
    from .people import _set, _uid_for
    db = backend.get().db
    fs = _fs()
    uid = _uid_for(db, username)
    if uid == c.uid:
        raise HTTPException(422, "you can't block yourself")
    have = (db.collection("blocks").document(c.uid).get().to_dict() or {}).get("out") or []
    if uid not in have and len(have) >= MOST:
        raise HTTPException(429, f"you can block up to {MOST} people")
    batch = db.batch()
    batch.set(db.collection("blocks").document(c.uid), {"out": fs.ArrayUnion([uid]), "updated_at": _now()}, merge=True)
    batch.set(db.collection("blocks").document(uid), {"by": fs.ArrayUnion([c.uid]), "updated_at": _now()}, merge=True)
    batch.commit()
    _forget(c.uid, uid)
    _set(db, c.uid, uid, False)
    _set(db, uid, c.uid, False)
    return {"items": _rows(db, c.uid)}


@router.delete("/people/{username}/block")
def unblock(username: str, c: Caller = Depends(caller)) -> dict:
    from .people import _uid_for
    db = backend.get().db
    fs = _fs()
    uid = _uid_for(db, username)
    batch = db.batch()
    batch.set(db.collection("blocks").document(c.uid), {"out": fs.ArrayRemove([uid]), "updated_at": _now()}, merge=True)
    batch.set(db.collection("blocks").document(uid), {"by": fs.ArrayRemove([c.uid]), "updated_at": _now()}, merge=True)
    batch.commit()
    _forget(c.uid, uid)
    return {"items": _rows(db, c.uid)}


def erase(db, uid: str) -> None:
    fs = _fs()
    col = db.collection("blocks")
    for mine_, theirs in (("out", "by"), ("by", "out")):
        for s in col.where(filter=fs.FieldFilter(mine_, "array_contains", uid)).stream():
            s.reference.update({mine_: fs.ArrayRemove([uid])})
            _forget(s.id)
    col.document(uid).delete()
    _forget(uid)
