"""Hashtag counts in Firestore, and the shared list the phone's # picker shows.

One document per hashtag in "hashtags" (id: the folded hashtag with "-" for spaces):
  tag        "study notes"
  uses       how many live uploads carry it (up on publish, down on withdraw or removal)
  kinds      {"school": 3, "books": 40, ...}: uses by the kind of community that uploaded
  last_used  when an upload last carried it
  listed_in  admin: the group it was put in, for a word that was not in the list (hashtags*.txt)
  pinned     admin: first in its group               hidden   admin: never shown, never picked again
"hashtag_words" is the backlog, one document per word outside the list: {"tag", "posts": how many posts kept using it, "typed": how
many people typed it as a hashtag, "last", "state": "added" or "ignored" once an admin decided}.
"summaries/hashtags_changed" changes with every count, so each server knows when to read its lists again.
Only counts are kept: no person, no reader's picks.
"""

from __future__ import annotations

import json
import threading
import time
import uuid
from datetime import timedelta

from fastapi import APIRouter, Depends, Query

from ..auth import require_app
from . import backend, hashtags
from .api import KINDS, Caller, _fs, _now, caller

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

HIDDEN_TTL = 600         # seconds the hidden and the used lists are cached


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
    w.set(_changed(db), {"at": _now(), "id": uuid.uuid4().hex})
    if own:
        w.commit()


def _changed(db):
    return db.collection("summaries").document("hashtags_changed")


def look_again(db) -> None:
    """After an admin's change: every server reads its lists again."""
    _changed(db).set({"at": _now(), "id": uuid.uuid4().hex})
    forget_hidden()


def _keep_up(db) -> None:
    """Forgets the lists kept here when a post or an admin changed them since, on this server or another. One read."""
    now = (_changed(db).get().to_dict() or {}).get("id")
    if now != _seen["id"]:
        forget_hidden()
        _seen["id"] = now


_seen: dict[str, object] = {"id": None}
_hidden: dict[str, object] = {"at": None, "tags": frozenset()}   # at None: not read yet
_used: dict[str, object] = {"at": None, "tags": frozenset()}
_added: dict[str, object] = {"at": None, "tags": {}}


def _most_used(q, field: str):
    """Past the limit, the hashtags with the fewest posts are the ones left out."""
    return q.order_by("uses", direction=_fs().Query.DESCENDING) if field == "uses" else q


def _cached(db, cache: dict[str, object], field: str, op: str, value: object) -> frozenset[str]:
    if cache["at"] is None or time.monotonic() - float(cache["at"]) > HIDDEN_TTL:  # type: ignore[arg-type]
        fs = _fs()
        tags = {(s.to_dict() or {}).get("tag", "") for s in
                _most_used(db.collection("hashtags").where(filter=fs.FieldFilter(field, op, value)), field).limit(2000).stream()}
        cache.update(at=time.monotonic(), tags=frozenset(t for t in tags if t))
    return cache["tags"]  # type: ignore[return-value]


def hidden(db) -> frozenset[str]:
    """Hashtags an admin hid in Console (cached for a few minutes)."""
    return _cached(db, _hidden, "hidden", "==", True)


def used(db) -> frozenset[str]:
    """Hashtags at least one live post carries (cached for a few minutes)."""
    return _cached(db, _used, "uses", ">", 0)


def added(db) -> dict[str, str]:
    """{hashtag: group} for the words an admin put in the list since the app was made (cached for a few minutes)."""
    if _added["at"] is None or time.monotonic() - float(_added["at"]) > HIDDEN_TTL:  # type: ignore[arg-type]
        found = [s.to_dict() or {} for s in db.collection("hashtags").where(filter=_fs().FieldFilter("listed_in", ">", "")).limit(2000).stream()]
        _added.update(at=time.monotonic(), tags={d["tag"]: d["listed_in"] for d in sorted(found, key=lambda d: d["tag"])})
    return _added["tags"]  # type: ignore[return-value]


def forget_hidden() -> None:
    _hidden["at"] = _used["at"] = _added["at"] = None


def waiting(db, words: list[str], typed: list[str], batch) -> None:
    """Puts words outside the list in the backlog, or counts them once more: [words] the post keeps using, [typed] the
    hashtags its maker typed."""
    fs = _fs()
    for t in dict.fromkeys([*typed, *words]):
        batch.set(db.collection("hashtag_words").document(doc_id(t)), {
            "tag": t, "posts": fs.Increment(int(t in words)), "typed": fs.Increment(int(t in typed)), "last": _now()}, merge=True)


def _pinned(db) -> set[str]:
    fs = _fs()
    return {(s.to_dict() or {}).get("tag", "") for s in
            db.collection("hashtags").where(filter=fs.FieldFilter("pinned", "==", True)).limit(200).stream()}


@router.get("/hashtags")
def list_hashtags(active: bool = Query(default=False), c: Caller = Depends(caller)) -> dict:
    """The # picker: the short list by group, then the longer list's hashtags that a post carries or an admin pinned;
    pinned ones first, without the ones an admin hid. "kind" is the group's name (older apps group by it too).
    [active]: only hashtags that at least one live post carries (Master, 23 Dec). Phones up to build 119 don't ask for it: they
    take a hashtag that is missing here for one an admin hid, and would never pick it for a first post. With it come "added", the
    words an admin put in the list, and "hidden", so the phone picks as the server does."""
    db = backend.get().db
    _keep_up(db)
    gone, first, new = hidden(db), _pinned(db), added(db)
    out = []
    if active:
        there = used(db)
        for name, tags in hashtags.groups() + hashtags.more():
            tags = [*tags, *(t for t, group in new.items() if group == name)]
            shown = sorted((t for t in tags if t in there and t not in gone), key=lambda t: t not in first)
            if shown:
                out.append({"kind": name, "tags": [{"tag": t, "pinned": t in first} for t in shown]})
        return {"groups": out, "hidden": sorted(gone), "added": [
            {"tag": t, "group": g, "parent": hashtags.group_parent(g)} for t, g in new.items() if t not in gone]}
    there = used(db) | first
    for name, tags in hashtags.groups() + [(name, [t for t in tags if t in there]) for name, tags in hashtags.more()]:
        shown = sorted((t for t in tags if t not in gone), key=lambda t: t not in first)
        if shown:
            out.append({"kind": name, "tags": [{"tag": t, "pinned": t in first} for t in shown]})
    return {"groups": out}


NUMBERS_POSTS = 3000     # the newest posts the numbers are added up from
NUMBERS_LEAST = 600      # seconds the numbers are kept; longer once there are many posts to read again
WEEK = 7
_numbers_now = threading.Lock()


def _add_up(db) -> dict:
    """For each hashtag a live post carries: how many posts, new ones on each of the last seven days (today last), how many
    in the seven before, how many people posted with it in those days, and how many times the files were opened. Only sums are kept."""
    fs = _fs()
    today = _now().date()
    tags: dict[str, dict] = {}
    n = 0
    q = db.collection("publications").where(filter=fs.FieldFilter("status", "==", "ready"))
    for s in q.order_by("published_at", direction=fs.Query.DESCENDING).limit(NUMBERS_POSTS).stream():
        n += 1
        p = s.to_dict() or {}
        at = p.get("published_at")
        ago = (today - at.date()).days if at else 2 * WEEK
        opened = sum(max(0, v) for v in (p.get("file_views") or {}).values())
        for t in dict.fromkeys(hashtags.main_name(h) for h in p.get("hashtags") or []):
            x = tags.setdefault(t, {"posts": 0, "week": [0] * WEEK, "before": 0, "by": set(), "reach": 0})
            x["posts"] += 1
            x["reach"] += opened
            if 0 <= ago < WEEK:
                x["week"][WEEK - 1 - ago] += 1
                x["by"].add(p.get("author_uid"))
            elif WEEK <= ago < 2 * WEEK:
                x["before"] += 1
    return {"read": n, "tags": {t: {"posts": x["posts"], "week": x["week"], "before": x["before"], "people": len(x["by"]), "reach": x["reach"]} for t, x in tags.items()}}


@router.get("/hashtags/numbers")
def numbers(c: Caller = Depends(caller)) -> dict:
    """The small numbers on the hashtag page. They are added up at most every ten minutes, and less often the more posts
    there are, then kept in one document (summaries/hashtags) for everybody."""
    db = backend.get().db
    ref = db.collection("summaries").document("hashtags")

    def kept() -> dict | None:
        d = ref.get().to_dict()
        return d if d and _now() - d["at"] < timedelta(seconds=max(NUMBERS_LEAST, 8 * d["read"])) else None

    d = kept()
    if not d:
        with _numbers_now:
            d = kept()
            if not d:
                sums = _add_up(db)
                d = {"at": _now(), "read": sums["read"], "tags": json.dumps(sums["tags"], separators=(",", ":"))}
                ref.set(d)
    gone = hidden(db)
    return {"tags": {t: x for t, x in json.loads(d["tags"]).items() if t not in gone and not hashtags.problem(t)}}


FOUND = 30


@router.get("/hashtags/find")
def find_hashtags(q: str = Query(max_length=60), c: Caller = Depends(caller)) -> dict:
    """Hashtags that hold what was typed, people's own ones too, once a live post carries them: the ones that start
    with it first. Never one an admin hid or one that can't be used. The picker (GET /hashtags) has only the shared list."""
    want = hashtags.fold(q)
    run = want.replace(" ", "")
    if len(run) < 2:
        return {"tags": []}
    db = backend.get().db
    fs = _fs()
    _keep_up(db)
    # Read now as well, so a hashtag posted a minute ago is found before the cached list has it.
    fresh = (db.collection("hashtags").where(filter=fs.FieldFilter("tag", ">=", want))
             .where(filter=fs.FieldFilter("tag", "<", want + "\uf8ff")).limit(FOUND).stream())
    docs = [s.to_dict() or {} for s in fresh]
    tags = {d.get("tag", "") for d in docs if d.get("uses", 0) > 0} | {t for t in used(db) if run in t.replace(" ", "")}
    # "programming" finds #Code, once a post carries it.
    means = {t for o, t in hashtags.same().items() if o.replace(" ", "").startswith(run)} | {hashtags.main_name(want)}
    more = [s.to_dict() or {} for s in db.get_all([db.collection("hashtags").document(doc_id(t)) for t in sorted(means)])]
    docs += more
    tags |= {d.get("tag", "") for d in more if d.get("uses", 0) > 0}
    # A word that means another hashtag gives that one.
    tags = {hashtags.main_name(t) for t in tags}
    gone = hidden(db) | {d.get("tag", "") for d in docs if d.get("hidden")}
    shown = [t for t in tags if t not in gone and not hashtags.problem(t)]
    shown.sort(key=lambda t: (t != hashtags.main_name(want), not t.replace(" ", "").startswith(run), len(t), t))
    return {"tags": shown[:FOUND]}
