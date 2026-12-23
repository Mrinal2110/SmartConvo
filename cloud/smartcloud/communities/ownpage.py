"""Everyone's own page (Mrinal, 23 Dec: anybody can post). It is made by itself with the first post, so nobody has to
start a community to share a file.

Underneath it is a community record with "personal": true, owned by that one person, so files, hashtags, saving,
comments, reports, takedown and account deletion are the same code. On it a person can make up to five hashtags of their
own and post in them; these take the place of communities (Mrinal, 23 Dec). It never shows as a community: not in search, in
Discover or in the count of communities a person made. People follow the person, not the page.
"""

import hashlib
import re
import unicodedata
from datetime import datetime

from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel, Field

from ..auth import require_app
from . import backend, rules
from .api import (Caller, PublicationIn, _fs, _iso, _now, _profile, caller, create_publication, full_account,
                  publication_out, publishing_open, shown_name)
from .people import _uid_for

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])
KIND = "person"  # not one of api.KINDS, so nobody can make a community of this kind
PAGE = 30
# What a person sees of their own posts. "waiting": someone at dore looks at the file first.
MINE = ("draft", "waiting", "ready", "hidden", "removed")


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
        q = q.where(filter=fs.FieldFilter("my_hashtag", "==", fold(hashtag)))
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
           c: Caller = Depends(caller)) -> dict:
    """What a person posted, newest first, all or in one of their hashtags. Live posts only."""
    db = backend.get().db
    uid = _uid_for(db, username)
    if (db.collection("communities").document(page_id(uid)).get().to_dict() or {}).get("status") != "active":
        return {"items": [], "next_before": None}
    return _posts(db, uid, ("ready",), "published_at", hashtag, before)


# ---------------------------------------------------------------- own hashtags

# Hashtags a person makes and posts in, instead of communities (Mrinal, 23 Dec). A hashtag belongs to nobody: two people can
# make the same one, and finding it shows both people's posts. Each is a document in own_hashtags, "{uid}_{hashtag}".
OWN_HASHTAGS = 5


def fold(raw: str) -> str:
    """How hashtags are kept: "#RaviComics", "ravi-comics" and "Ravi Comics" are all "ravi comics"."""
    text = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", raw.strip().lstrip("#"))
    text = "".join(ch for ch in unicodedata.normalize("NFKD", text.lower()) if not unicodedata.combining(ch))
    return " ".join(re.sub(r"[\s_-]+", " ", text).split())


def _problem(tag: str) -> str | None:
    if not re.fullmatch(r"[a-z0-9]+( [a-z0-9]+){0,2}", tag) or not 2 <= len(tag) <= 24 or tag.replace(" ", "").isdigit():
        return "a hashtag is one to three words in English letters and numbers, up to 24 in all"  # search reads only these for now
    if rules.abusive(tag) or tag.replace(" ", "").startswith(("dore", "docre", "smartconvo")):
        return "choose a different hashtag"
    return None


def _ref(db, uid: str, tag: str):
    return db.collection("own_hashtags").document(f"{uid}_{tag.replace(' ', '-')}")


def held(db, uid: str, raw: str) -> str | None:
    """The hashtag as it is kept, when this person has made it."""
    tag = fold(raw)
    return tag if not _problem(tag) and _ref(db, uid, tag).get().exists else None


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
    tag = fold(body.tag)
    problem = _problem(tag)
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
    """The hashtag goes; the posts stay on the person's page without it."""
    from . import tagstore
    db = backend.get().db
    fs = _fs()
    tag = held(db, c.uid, tag)
    if tag is None:
        raise HTTPException(404, "you have no such hashtag")
    _ref(db, c.uid, tag).delete()  # first, so no new post goes in while the old ones change
    q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", page_id(c.uid)))
         .where(filter=fs.FieldFilter("my_hashtag", "==", tag)))
    batch, n, live = db.batch(), 0, 0
    for s in q.stream():
        p = s.to_dict()
        live += p.get("status") == "ready" and tag in (p.get("hashtags") or [])
        batch.update(s.reference, {"my_hashtag": None, **{k: fs.ArrayRemove([tag]) for k in ("hashtags", "keywords", "own_hashtags")}})
        n += 1
        if n % 400 == 0:
            batch.commit()
            batch = db.batch()
    batch.commit()
    if live:
        tagstore.count(db, [tag], KIND, -live)
    return {"items": hashtags_of(db, c.uid), "limit": OWN_HASHTAGS}
