"""Everyone's own page (Mrinal, 23 Dec: anybody can post). It is made by itself with the first post, so nobody has to
start a community to share a file.

Underneath it is a community record with "personal": true, owned by that one person, so files, hashtags, saving,
comments, reports, takedown and account deletion are the same code. On it a person can make up to five hashtags of their
own and post in them; these take the place of communities (Mrinal, 23 Dec). It never shows as a community: not in search, in
Discover or in the count of communities a person made. People follow the person, not the page.
"""

import hashlib
from datetime import datetime

from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel, Field

from ..auth import require_app
from . import backend
from . import hashtags as tagrules
from .api import (Caller, PublicationIn, _counter_ref, _fs, _iso, _limit_for, _now, _profile, _take, caller, create_publication,
                  full_account, publication_out, publish, publishing_open, shown_name)
from .people import seen_uid

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])
KIND = "person"  # not one of api.KINDS, so nobody can make a community of this kind
PAGE = 30
ABOUT = 60  # posts of one person under one hashtag, on their page
# What a person sees of their own posts. "waiting": someone at folenzo looks at the file first. "private":
# its hashtag was deleted; only they can open it, and they can post it again.
MINE = ("draft", "waiting", "ready", "private", "hidden", "removed")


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


def _posts(db, uid: str, statuses: tuple, by: str, hashtag: str, before: str | None) -> dict:
    """A page of the posts on one person's page, newest first by [by], all or in one of their hashtags."""
    fs = _fs()
    q = db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", page_id(uid)))
    if hashtag.strip():
        q = q.where(filter=fs.FieldFilter("my_hashtag", "==", tagrules.fold(hashtag)))
    q = q.where(filter=fs.FieldFilter("status", "in", list(statuses)))
    if before:
        try:
            q = q.where(filter=fs.FieldFilter(by, "<", datetime.fromisoformat(before.replace("Z", "+00:00"))))
        except ValueError:
            raise HTTPException(422, "before must be an ISO time")
    rows = [(s.id, s.to_dict()) for s in q.order_by(by, direction=fs.Query.DESCENDING).limit(PAGE + 1).stream()]
    page = rows[:PAGE]
    return {"items": [{**publication_out(i, p), "created_at": _iso(p.get("created_at"))} for i, p in page],
            "next_before": _iso(page[-1][1][by]) if len(rows) > PAGE else None}


@router.get("/me/publications")
def mine(hashtag: str = Query(default="", max_length=60), before: str | None = Query(default=None, max_length=40),
         c: Caller = Depends(caller)) -> dict:
    """My own posts, newest first, with the ones not live yet and why ("status"). [hashtag]: only one of mine."""
    return _posts(backend.get().db, c.uid, MINE, "created_at", hashtag, before)


@router.get("/people/{username}/publications")
def theirs(username: str, hashtag: str = Query(default="", max_length=60), before: str | None = Query(default=None, max_length=40),
           about: str = Query(default="", max_length=60), c: Caller = Depends(caller)) -> dict:
    """What a person posted, newest first, all or in one of their hashtags. Live posts only. [about]: the latest ones that
    carry this hashtag, whoever made it."""
    db = backend.get().db
    uid = seen_uid(db, username, c)
    if (db.collection("communities").document(page_id(uid)).get().to_dict() or {}).get("status") != "active":
        return {"items": [], "next_before": None}
    if about.strip():
        from . import numbers
        tag = tagrules.main_name(tagrules.fold(about))
        return {"items": [publication_out(i, p) for i, p in numbers.own_posts(db, uid) if tag in numbers.tags_of(p)][:ABOUT], "next_before": None}
    return _posts(db, uid, ("ready",), "published_at", hashtag, before)


def work_of(db, uid: str) -> dict:
    """What a person's live posts add up to, for their page: how many, how often they were found useful, and how many for
    each hashtag, the most first."""
    from collections import Counter

    from . import numbers
    posts = [p for _, p in numbers.own_posts(db, uid)]
    tags = Counter(t for p in posts for t in numbers.tags_of(p))
    return {"posts": len(posts), "useful": sum(max(0, p.get("useful", 0)) for p in posts),
            "hashtags": [{"tag": t, "posts": n} for t, n in sorted(tags.items(), key=lambda x: (-x[1], x[0]))]}


# ---------------------------------------------------------------- own hashtags

# Hashtags a person makes and posts in, instead of communities (Mrinal, 23 Dec). A hashtag belongs to nobody: two people can
# make the same one, and finding it shows both people's posts. Each is a document in own_hashtags, "{uid}_{hashtag}".
OWN_HASHTAGS = 5


def _ref(db, uid: str, tag: str):
    return db.collection("own_hashtags").document(f"{uid}_{tag.replace(' ', '-')}")


def held(db, uid: str, raw: str, closing: bool = False) -> str | None:
    """The hashtag as it is kept, when this person has made it and isn't deleting it ([closing]: also then)."""
    tag = tagrules.fold(raw)
    row = None if tagrules.problem(tag) else _ref(db, uid, tag).get().to_dict()
    return tag if row and (closing or not row.get("closing")) else None


def hashtags_of(db, uid: str) -> list[dict]:
    """A person's hashtags in the order they were made, each with how many live posts it has."""
    fs = _fs()
    rows = [s.to_dict() for s in db.collection("own_hashtags").where(filter=fs.FieldFilter("uid", "==", uid)).limit(100).stream()]
    out = []
    for r in sorted(rows, key=lambda r: r["created_at"]):
        q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", page_id(uid)))
             .where(filter=fs.FieldFilter("my_hashtag", "==", r["tag"])).where(filter=fs.FieldFilter("status", "==", "ready")))
        out.append({"tag": r["tag"], "posts": int(q.count().get()[0][0].value)})
    return out


class HashtagIn(BaseModel):
    tag: str = Field(max_length=60)


@router.get("/me/hashtags")
def my_hashtags(c: Caller = Depends(caller)) -> dict:
    return {"items": hashtags_of(backend.get().db, c.uid), "limit": OWN_HASHTAGS}


@router.post("/me/hashtags", status_code=201, dependencies=[Depends(publishing_open)])
def make_hashtag(body: HashtagIn, c: Caller = Depends(full_account)) -> dict:
    db = backend.get().db
    fs = _fs()
    tag = tagrules.fold(body.tag)
    problem = tagrules.problem(tag)
    if problem:
        raise HTTPException(422, problem)
    # One record per person changes with every new hashtag, so two sent at once can't pass the limit together.
    ref, me = _ref(db, c.uid, tag), db.collection("users").document(c.uid)

    @fs.transactional
    def run(txn) -> None:
        me.get(transaction=txn)
        have = [s.id for s in db.collection("own_hashtags").where(filter=fs.FieldFilter("uid", "==", c.uid)).stream(transaction=txn)]
        if ref.id in have:
            return
        if len(have) >= OWN_HASHTAGS:
            raise HTTPException(429, f"you can have {OWN_HASHTAGS} hashtags for now; delete one to make another")
        now = _now()
        txn.set(ref, {"uid": c.uid, "tag": tag, "created_at": now})
        txn.set(me, {"hashtag_made_at": now}, merge=True)

    run(db.transaction())
    return {"items": hashtags_of(db, c.uid), "limit": OWN_HASHTAGS}


@router.delete("/me/hashtags/{tag}")
def delete_hashtag(tag: str, c: Caller = Depends(caller)) -> dict:
    """The hashtag goes and my posts in it go from folenzo; their files stay mine, private, and can be posted again
    (Mrinal, 23 Dec). Other people's posts under the same hashtag are theirs and stay."""
    db = backend.get().db
    fs = _fs()
    tag = held(db, c.uid, tag, closing=True)
    if tag is None:
        raise HTTPException(404, "you have no such hashtag")
    ref = _ref(db, c.uid, tag)
    ref.update({"closing": True})  # first, so no new post goes in; asking again finishes one that was cut short
    q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", page_id(c.uid)))
         .where(filter=fs.FieldFilter("my_hashtag", "==", tag)))
    for s in q.stream():
        _keep_private(db, s.reference, tag)
    ref.delete()
    return {"items": hashtags_of(db, c.uid), "limit": OWN_HASHTAGS}


def _keep_private(db, ref, tag: str) -> None:
    """Takes one post down and keeps its files for its owner. One that staff hid or removed stays that way, and if staff
    put it back it comes back private, never public."""
    from . import tagstore
    fs = _fs()

    @fs.transactional
    def run(txn) -> None:
        p = ref.get(transaction=txn).to_dict() or {}
        if p.get("my_hashtag") != tag:
            return
        patch = {"my_hashtag": None, "own_hashtags": [t for t in p.get("own_hashtags") or [] if t != tag]}
        if p["status"] in ("ready", "waiting"):
            patch.update(status="private", kept_private=True)
        elif p["status"] in ("hidden", "removed"):
            patch.update(kept_private=True, **({"status_before_removal": "private"} if p["status"] == "removed" else {}))
        txn.update(ref, patch)
        if p["status"] == "ready":
            txn.update(db.collection("communities").document(p["community_id"]), {"publications": fs.Increment(-1)})
            tagstore.count(db, p.get("hashtags") or [], KIND, -1, batch=txn)

    run(db.transaction())


class AgainIn(BaseModel):
    my_hashtag: str = Field(default="", max_length=60)


@router.post("/me/publications/{pid}/again", dependencies=[Depends(publishing_open)])
def post_again(pid: str, body: AgainIn, c: Caller = Depends(full_account)) -> dict:
    """Posts a private one again, in one of my hashtags or in none. Its files are checked like a new post's, and it counts
    as one of today's posts."""
    db = backend.get().db
    fs = _fs()
    tag = held(db, c.uid, body.my_hashtag) if body.my_hashtag.strip() else None
    if body.my_hashtag.strip() and not tag:
        raise HTTPException(422, "make this hashtag first, then post in it")
    ref = db.collection("publications").document(pid)
    counter, limit = _counter_ref(db, c.uid, "publication"), _limit_for(_profile(db, c.uid), "publication")

    @fs.transactional
    def start(txn) -> dict:
        p = ref.get(transaction=txn).to_dict() or {}
        if p.get("community_id") != page_id(c.uid) or p.get("status") != "private":
            raise HTTPException(404, "you have no such private post")
        _take(txn, counter, counter.get(transaction=txn), limit)
        listed = [t for t in p.get("own_hashtags") or [] if t != tag]
        txn.update(ref, {"status": "draft", "my_hashtag": tag, "own_hashtags": ([tag] if tag else []) + listed})
        return p

    before = start(db.transaction())
    try:
        out = publish(pid, c)
    except Exception:
        if (ref.get().to_dict() or {}).get("status") == "draft":  # not posted: private as it was, with its files
            ref.update({k: before.get(k) for k in ("status", "my_hashtag", "own_hashtags")})
        raise
    ref.update({"kept_private": False})
    return out
