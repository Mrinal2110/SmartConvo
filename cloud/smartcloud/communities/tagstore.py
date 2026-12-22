"""Hashtag counts in Firestore, and the popular list the phone's # picker shows.

One document per hashtag in "hashtags" (id: the folded hashtag with "-" for spaces):
  tag        "central limit theorem"
  uses       how many live uploads carry it (up on publish, down on withdraw or removal)
  kinds      {"school": 3, "books": 40, ...}: uses by the kind of community that uploaded
  last_used  when an upload last carried it
  pinned     admin: top of the phone's list          hidden   admin: never shown, never picked again
Only counts are kept: no person, no reader's picks.
"""

from __future__ import annotations

import time

from fastapi import APIRouter, Depends, Query

from ..auth import require_app
from . import backend
from .api import Caller, _fs, _now, caller

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

KINDS = ("school", "books", "society", "coaching", "government", "company", "residents", "other")
POPULAR_SCAN = 400       # hashtags read for the picker, most used first
TOTAL = 150              # the phone shows this many, the most used across every upload (Bru, 21 Dec: 100 to 150)
HIDDEN_TTL = 600         # seconds the hidden list is cached


def doc_id(tag: str) -> str:
    return tag.replace(" ", "-")[:120]


def kind_of(d: dict) -> str:
    """The kind of community that uses a hashtag most."""
    kinds = {k: v for k, v in (d.get("kinds") or {}).items() if k in KINDS and v > 0}
    return max(sorted(kinds), key=lambda k: kinds[k]) if kinds else "other"


def count(db, tags: list[str], kind: str, delta: int, batch=None) -> None:
    """Adds [delta] uses to each hashtag, under the uploading community's [kind]. Pass [batch] (a Firestore batch
    or transaction) to write with it; otherwise the writes are sent at once."""
    if not tags:
        return
    fs = _fs()
    own = batch is None
    w = db.batch() if own else batch
    kind = kind if kind in KINDS else "other"
    for t in dict.fromkeys(tags):
        data = {"tag": t, "uses": fs.Increment(delta), "kinds": {kind: fs.Increment(delta)}}
        if delta > 0:
            data["last_used"] = _now()
        w.set(db.collection("hashtags").document(doc_id(t)), data, merge=True)
    if own:
        w.commit()


_hidden: dict[str, object] = {"at": 0.0, "tags": frozenset()}


def hidden(db) -> frozenset[str]:
    """Hashtags an admin hid in Console (cached for a few minutes)."""
    if time.monotonic() - float(_hidden["at"]) > HIDDEN_TTL:
        fs = _fs()
        tags = {(s.to_dict() or {}).get("tag", "") for s in
                db.collection("hashtags").where(filter=fs.FieldFilter("hidden", "==", True)).limit(2000).stream()}
        _hidden.update(at=time.monotonic(), tags=frozenset(t for t in tags if t))
    return _hidden["tags"]  # type: ignore[return-value]


def forget_hidden() -> None:
    _hidden["at"] = 0.0


def popular(db, scan: int = POPULAR_SCAN, total: int = TOTAL) -> dict[str, list[dict]]:
    """The [total] most used hashtags, sorted into the kinds of community that use them, pinned ones first. Hidden ones and ones no live upload carries are left out."""
    fs = _fs()
    groups: dict[str, list[dict]] = {k: [] for k in KINDS}
    pinned: list[tuple[str, dict]] = []
    seen: set[str] = set()
    shown = 0
    for s in db.collection("hashtags").where(filter=fs.FieldFilter("pinned", "==", True)).limit(200).stream():
        pinned.append((s.id, s.to_dict() or {}))
    rest = db.collection("hashtags").order_by("uses", direction=fs.Query.DESCENDING).limit(scan).stream()
    for sid, d in pinned + [(s.id, s.to_dict() or {}) for s in rest]:
        if sid in seen or d.get("hidden") or not d.get("tag"):
            continue
        seen.add(sid)
        if d.get("uses", 0) <= 0 and not d.get("pinned"):
            continue
        if shown >= total:
            break
        groups[kind_of(d)].append({"tag": d["tag"], "uses": max(0, int(d.get("uses", 0))), "pinned": bool(d.get("pinned"))})
        shown += 1
    return groups


@router.get("/hashtags")
def list_hashtags(c: Caller = Depends(caller), total: int = Query(default=TOTAL, ge=1, le=TOTAL)) -> dict:
    """The # picker: the most used hashtags, grouped by the kind of community that uses them, busiest group first."""
    groups = popular(backend.get().db, total=total)
    order = sorted((k for k in KINDS if groups[k]), key=lambda k: -sum(t["uses"] for t in groups[k]))
    # Use counts are for DoRe Console only (Bru, 19 Dec): phones get the order, never the numbers.
    return {"groups": [{"kind": k, "tags": [{"tag": t["tag"], "pinned": t["pinned"]} for t in groups[k]]}
                       for k in order]}
