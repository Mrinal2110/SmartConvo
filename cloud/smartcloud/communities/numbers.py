"""How a person's posts do (Master, 24 Dec), shown to that person only, as numbers and never as names:
- seen: how many people had the post on their screen, whether they did anything or not. The phone decides what counts (half
  of the post for one second) and sends the posts together: with a Useful, a repost or a bookmark, once an hour, and when
  the app closes. Each person counts once for a post, and the people who run its page don't count.
- which post and which hashtag brought each subscriber.

Where it is kept:
- seen_posts/{uid}_{month}: the posts of that month this person has seen, as one string of IDs. One document for many posts
  keeps a scroll through Home to one write for the person and one for each new post.
- publications: seen, seen_at, seen_days {"20261224": 3} (the last DAYS days), subscribed, subscribed_by {hashtag: 3}.
- people_follows and follows: from_post, from_hashtag.
- arrivals/{who}: tags {hashtag: 3}, and arrivals/{who}_{day}: n and tags for the subscribers of that day. {who} is a
  person's uid or a community's ID.
"""

import re
from datetime import timedelta

from fastapi import APIRouter, Depends, HTTPException, Query
from google.api_core.exceptions import NotFound
from pydantic import BaseModel, Field

from ..auth import require_app
from . import backend, hashtags
from .api import _counter_ref, _fs, _is_admin, _iso, _now, _take, Caller, caller, publication_out

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

SEEN_MOST = 100      # posts in one call
SEEN_CALLS = 300     # calls a day; a phone needs far fewer, it only stops a script
DAYS = 14            # days of "seen" a post keeps
WEEK = 7
OWN_POSTS = 500      # posts the numbers are added up from
POST_ID = re.compile(r"[A-Za-z0-9_-]{1,64}")


def _day(ago: int = 0) -> str:
    return f"{_now() - timedelta(days=ago):%Y%m%d}"


# ---------------------------------------------------------------- seen

def add_seen(db, c: Caller, pids: list[str], counter=None) -> None:
    """Counts this person as somebody who has seen these posts. One they had seen already changes nothing."""
    pids = [p for p in dict.fromkeys(pids) if POST_ID.fullmatch(p)]
    if not pids or c.unverified:
        return
    fs = _fs()
    # Read outside the transaction, so many people seeing one post at once don't wait for each other.
    posts = {s.id: s.to_dict() for s in db.get_all([db.collection("publications").document(p) for p in pids]) if s.exists}
    posts = {i: p for i, p in posts.items() if p.get("status") == "ready"}
    cids = {p["community_id"] for p in posts.values()}
    pages = {s.id: s.to_dict() or {} for s in (db.get_all([db.collection("communities").document(x) for x in cids]) if cids else [])}
    posts = {i: p for i, p in posts.items() if pages.get(p["community_id"], {}).get("status") == "active"
             and not _is_admin(pages[p["community_id"]], c.uid)}
    months: dict[str, list[str]] = {}
    for i, p in posts.items():
        months.setdefault(f"{p['created_at']:%Y%m}" if p.get("created_at") else "0", []).append(i)
    today, oldest = _day(), _day(DAYS - 1)

    @fs.transactional
    def run(txn):
        used = counter.get(transaction=txn) if counter else None
        rows = {m: db.collection("seen_posts").document(f"{c.uid}_{m}") for m in months}
        had = {m: ((ref.get(transaction=txn).to_dict() or {}).get("ids") or "") for m, ref in rows.items()}
        if counter:
            _take(txn, counter, used, SEEN_CALLS)
        for m, ids in months.items():
            known = set(had[m].split())
            new = [i for i in ids if i not in known]
            if not new:
                continue
            txn.set(rows[m], {"uid": c.uid, "ids": " ".join([*had[m].split(), *new])})
            for i in new:
                old = [d for d in posts[i].get("seen_days") or {} if d < oldest]
                txn.update(db.collection("publications").document(i), {
                    "seen": fs.Increment(1), "seen_at": _now(), f"seen_days.`{today}`": fs.Increment(1),
                    **{f"seen_days.`{d}`": fs.DELETE_FIELD for d in old}})

    run(db.transaction())


class SeenIn(BaseModel):
    ids: list[str] = Field(max_length=SEEN_MOST)


@router.post("/me/seen")
def seen(body: SeenIn, c: Caller = Depends(caller)) -> dict:
    """The posts that were on this person's screen since the phone last said so. Nothing about a post is answered."""
    db = backend.get().db
    for last in (False, True):
        try:
            add_seen(db, c, body.ids, _counter_ref(db, c.uid, "seen"))
            break
        except NotFound:  # a post was erased while this ran: the second time it isn't among them
            if last:
                raise HTTPException(503, "try again")
    return {"ok": True}


# ---------------------------------------------------------------- what brought a subscriber

def source(db, page: str, post: str | None, hashtag: str | None) -> dict:
    """What brought somebody to subscribe: a live post of this [page], and the hashtag they found it by. Without one that
    the post carries, it is the post's first. Anything else is left out, so it never stops a person from subscribing."""
    if not post or not POST_ID.fullmatch(post):
        return {}
    p = db.collection("publications").document(post).get().to_dict() or {}
    if p.get("community_id") != page or p.get("status") != "ready":
        return {}
    tags = [hashtags.main_name(t) for t in p.get("hashtags") or []]
    asked = hashtags.main_name(hashtags.fold(hashtag)) if hashtag else None
    return {"from_post": post, "from_hashtag": asked if asked in tags else tags[0] if tags else None}


def post_there(txn, db, row: dict) -> bool:
    """Read before the writes of a transaction: whether the post that brought this subscriber still exists."""
    return bool(row.get("from_post")) and db.collection("publications").document(row["from_post"]).get(transaction=txn).exists


def arrived(w, db, who: str, row: dict, step: int, there: bool) -> None:
    """One subscriber more (+1) or less (-1) for a person or a community. [w]: a transaction or a batch. [row]: the follow."""
    fs = _fs()
    tag, at = row.get("from_hashtag"), row.get("created_at") or _now()
    tags = {"tags": {tag: fs.Increment(step)}} if tag else {}
    col = db.collection("arrivals")
    if tag:
        w.set(col.document(who), tags, merge=True)
    if _now() - at < timedelta(days=WEEK + 1):
        w.set(col.document(f"{who}_{at:%Y%m%d}"), {"n": fs.Increment(step), **tags, "expire_at": at + timedelta(days=30)}, merge=True)
    if there:
        w.update(db.collection("publications").document(row["from_post"]), {
            "subscribed": fs.Increment(step), **({db.field_path("subscribed_by", tag): fs.Increment(step)} if tag else {})})


def left(db, who: str, row: dict) -> None:
    """A follow that was erased with its account."""
    there = bool(row.get("from_post")) and db.collection("publications").document(row["from_post"]).get().exists
    batch = db.batch()
    arrived(batch, db, who, row, -1, there)
    batch.commit()


def erase_arrivals(db, who: str) -> None:
    col = db.collection("arrivals")
    for ref in [col.document(who), *(col.document(f"{who}_{_day(n)}") for n in range(31))]:
        ref.delete()


def erase(db, uid: str) -> None:
    """The account is deleted: its views leave the numbers, and so does what was counted for it."""
    fs = _fs()
    for s in db.collection("seen_posts").where(filter=fs.FieldFilter("uid", "==", uid)).stream():
        for i in (s.to_dict().get("ids") or "").split():
            try:
                db.collection("publications").document(i).update({"seen": fs.Increment(-1)})
            except NotFound:
                pass
        s.reference.delete()
    erase_arrivals(db, uid)


# ---------------------------------------------------------------- the numbers, for the person themselves

def _opened(p: dict) -> int:
    """People who opened the post: its most opened file, because one person can open several."""
    return max([0, *(p.get("file_views") or {}).values()])


def _seen(p: dict) -> int:
    """Whoever opened a post has seen it, also before views were counted."""
    return max(0, p.get("seen", 0), _opened(p))


def tags_of(p: dict) -> list[str]:
    return list(dict.fromkeys(hashtags.main_name(t) for t in p.get("hashtags") or []))


def own_posts(db, uid: str) -> list[tuple[str, dict]]:
    from .ownpage import page_id
    fs = _fs()
    q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", page_id(uid)))
         .where(filter=fs.FieldFilter("status", "==", "ready")))
    return [(s.id, s.to_dict()) for s in q.order_by("published_at", direction=fs.Query.DESCENDING).limit(OWN_POSTS).stream()]


def _updated(posts: list[dict]) -> str | None:
    return _iso(max((p["seen_at"] for p in posts if p.get("seen_at")), default=None))


@router.get("/me/numbers")
def my_numbers(c: Caller = Depends(caller)) -> dict:
    """My subscribers and what brought them, and for each hashtag how my live posts do. "other": people who came without a
    post, or before this was recorded."""
    db = backend.get().db
    posts = [p for _, p in own_posts(db, c.uid)]
    col = db.collection("arrivals")
    days = [s.to_dict() or {} for s in db.get_all([col.document(f"{c.uid}_{_day(n)}") for n in range(WEEK)])]
    brought = {t: n for t, n in ((col.document(c.uid).get().to_dict() or {}).get("tags") or {}).items() if n > 0}
    rows: dict[str, dict] = {}

    def row(t: str) -> dict:
        return rows.setdefault(t, {"tag": t, "posts": 0, "seen": 0, "opened": 0, "subscribers": brought.get(t, 0),
                                   "week": max(0, sum((d.get("tags") or {}).get(t, 0) for d in days))})

    for p in posts:
        for t in tags_of(p):
            r = row(t)
            r["posts"] += 1
            r["seen"] += _seen(p)
            r["opened"] += _opened(p)
    for t in brought:  # its posts may be gone; the people it brought are still here
        row(t)
    total = max(0, int((db.collection("users").document(c.uid).get().to_dict() or {}).get("followers_people", 0)))
    week = max(0, sum(d.get("n", 0) for d in days))
    return {"subscribers": total, "week": week,
            "other": max(0, total - sum(r["subscribers"] for r in rows.values())),
            "other_week": max(0, week - sum(r["week"] for r in rows.values())),
            "updated_at": _updated(posts),
            "hashtags": sorted(rows.values(), key=lambda r: (-r["subscribers"], -r["seen"], r["tag"]))}


@router.get("/me/numbers/posts")
def my_posts_numbers(hashtag: str = Query(default="", max_length=60), c: Caller = Depends(caller)) -> dict:
    """My live posts, all or under one hashtag, newest first, each with its numbers. Under a hashtag, "subscribers" are the
    ones who came through that hashtag, so the posts add up to it. days: new people who saw it, today last (UTC)."""
    db = backend.get().db
    tag = hashtags.main_name(hashtags.fold(hashtag)) if hashtag.strip() else None
    posts = [(i, p) for i, p in own_posts(db, c.uid) if tag is None or tag in tags_of(p)]
    days = [_day(n) for n in reversed(range(DAYS))]
    items = []
    for i, p in posts:
        came = p.get("subscribed", 0) if tag is None else (p.get("subscribed_by") or {}).get(tag, 0)
        items.append({**publication_out(i, p), "numbers": {
            "seen": _seen(p), "opened": _opened(p), "useful": max(0, p.get("useful", 0)), "subscribers": max(0, came),
            "comments": max(0, p.get("discussions", 0)), "bookmarks": max(0, p.get("saves", 0)),
            "days": [max(0, (p.get("seen_days") or {}).get(d, 0)) for d in days]}})
    return {"tag": tag, **{k: sum(x["numbers"][k] for x in items) for k in ("seen", "opened", "subscribers")},
            "updated_at": _updated([p for _, p in posts]), "items": items}
