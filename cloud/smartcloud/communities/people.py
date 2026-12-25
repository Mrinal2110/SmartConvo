"""People (0.9.6, Bru): follow a person, see your followers and who you follow, friends (you follow each other),
unfollow, remove a follower, and a person's profile. Following a person brings their communities' posts into
your Home feed (api.feed adds the communities they own).

One record per follow in people_follows/{follower}_{followee}. Counters on users/{uid} (followers_people,
following_people) change in the same transaction. Names and @usernames are shown, as elsewhere.
Everything is erased with the account (api.delete_me calls erase()).
"""

from concurrent.futures import ThreadPoolExecutor

from fastapi import APIRouter, Depends, HTTPException, Query

from ..auth import require_app
from . import backend, blocks, config, rules
from .api import (Caller, _folenzo_admin, _fs, _iso, _now, caller, community_out, full_account, publication_out, shown_name,
                  still_up, tally)

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])
LIST_MAX = 500
SUBS_MAX = 100


def _uid_for(db, username: str) -> str:
    u = rules.clean_handle(username)[:31]
    snap = db.collection("handles").document(u).get() if u else None
    uid = (snap.to_dict() or {}).get("user_uid") if snap is not None and snap.exists else None
    if not uid:
        raise HTTPException(404, "person not found")
    return uid


def seen_uid(db, username: str, c: Caller) -> str:
    """The account behind a @username, unless one of the two blocked the other: then it is as if it weren't there."""
    uid = _uid_for(db, username)
    if uid in blocks.hidden(db, c.uid):
        raise HTTPException(404, "person not found")
    return uid


def _edge(db, a: str, b: str) -> bool:
    return db.collection("people_follows").document(f"{a}_{b}").get().exists


def person_out(db, uid: str, me: str, d: dict | None = None) -> dict:
    d = d if d is not None else (db.collection("users").document(uid).get().to_dict() or {})
    you_follow = _edge(db, me, uid) if uid != me else False
    follows_you = _edge(db, uid, me) if uid != me else False
    return {"username": d.get("username"), "name": shown_name(d), "bio": d.get("bio", ""),
            "place": d.get("place", ""), "since": _iso(d.get("created_at")), "followers": int(d.get("followers_people", 0)), "following": int(d.get("following_people", 0)),
            "you_follow": you_follow, "follows_you": follows_you, "friend": you_follow and follows_you,
            "me": uid == me, "demo": bool(d.get("demo"))}


def _set(db, follower: str, followee: str, on: bool, came: dict | None = None) -> bool:
    """Make follower follow (or stop following) followee. Returns whether anything changed. [came]: what brought them
    (numbers.source)."""
    from . import numbers
    fs = _fs()
    ref = db.collection("people_follows").document(f"{follower}_{followee}")
    a = db.collection("users").document(follower)
    b = db.collection("users").document(followee)

    @fs.transactional
    def run(txn):
        snap = ref.get(transaction=txn)
        row = snap.to_dict() if snap.exists else {"follower": follower, "followee": followee, "created_at": _now(), **(came or {})}
        post = numbers.post_there(txn, db, row)
        if on and not snap.exists:
            txn.set(ref, row)
            numbers.arrived(txn, db, followee, row, +1, post)
            txn.set(a, {"following_people": fs.Increment(1)}, merge=True)
            txn.set(b, {"followers_people": fs.Increment(1)}, merge=True)
            return True
        if not on and snap.exists:
            txn.delete(ref)
            numbers.arrived(txn, db, followee, row, -1, post)
            txn.set(a, {"following_people": fs.Increment(-1)}, merge=True)
            txn.set(b, {"followers_people": fs.Increment(-1)}, merge=True)
            return True
        return False

    return run(db.transaction())


@router.put("/people/{username}/follow")
def follow_person(username: str, c: Caller = Depends(full_account), post: str | None = None, hashtag: str | None = None) -> dict:
    """[post], [hashtag]: what brought them here (numbers.py)."""
    from . import numbers
    from .ownpage import page_id
    db = backend.get().db
    uid = seen_uid(db, username, c)
    if uid == c.uid:
        raise HTTPException(422, "you can't follow yourself")
    if _set(db, c.uid, uid, True, numbers.source(db, page_id(uid), post, hashtag)):  # a new follow brings all their communities, also any stopped before
        for s in db.collection("follow_skips").where(filter=_fs().FieldFilter("uid", "==", c.uid)).limit(500).stream():
            if s.to_dict().get("owner_uid") == uid:
                s.reference.delete()
        tally(db, [uid], "followers", "new_follower", c.uid, "", "")
    return person_out(db, uid, c.uid)


@router.delete("/people/{username}/follow")
def unfollow_person(username: str, c: Caller = Depends(caller)) -> dict:
    """Unfollow. If you were friends, you stop being friends (they still follow you until you remove them)."""
    db = backend.get().db
    uid = _uid_for(db, username)
    _set(db, c.uid, uid, False)
    return person_out(db, uid, c.uid)


@router.delete("/me/followers/{username}")
def remove_follower(username: str, c: Caller = Depends(caller)) -> dict:
    """Remove someone from your followers (they are not told)."""
    db = backend.get().db
    uid = _uid_for(db, username)
    _set(db, uid, c.uid, False)
    return person_out(db, uid, c.uid)


@router.delete("/people/{username}/friend")
def unfriend(username: str, c: Caller = Depends(caller)) -> dict:
    """Unfriend: both follows go, so neither sees the other's posts through following."""
    db = backend.get().db
    uid = _uid_for(db, username)
    _set(db, c.uid, uid, False)
    _set(db, uid, c.uid, False)
    return person_out(db, uid, c.uid)


@router.get("/me/people")
def my_people(c: Caller = Depends(caller)) -> dict:
    """Followers, following and friends (people who follow each other), newest first."""
    db = backend.get().db
    fs = _fs()
    col = db.collection("people_follows")
    ers = [s.to_dict() for s in col.where(filter=fs.FieldFilter("followee", "==", c.uid)).limit(LIST_MAX).stream()]
    ing = [s.to_dict() for s in col.where(filter=fs.FieldFilter("follower", "==", c.uid)).limit(LIST_MAX).stream()]
    away = blocks.hidden(db, c.uid)  # somebody I reported, until staff decide; a block ends both follows
    ers, ing = [x for x in ers if x["follower"] not in away], [x for x in ing if x["followee"] not in away]
    ers.sort(key=lambda x: x.get("created_at") or 0, reverse=True)
    ing.sort(key=lambda x: x.get("created_at") or 0, reverse=True)
    ing_ids = {x["followee"] for x in ing}
    ers_ids = {x["follower"] for x in ers}
    users = {}
    for uid in ing_ids | ers_ids:
        users[uid] = db.collection("users").document(uid).get().to_dict() or {}

    def row(uid: str) -> dict:
        d = users.get(uid, {})
        return {"username": d.get("username"), "name": shown_name(d), "bio": d.get("bio", ""),
                "you_follow": uid in ing_ids, "follows_you": uid in ers_ids, "friend": uid in ing_ids and uid in ers_ids,
                "demo": bool(d.get("demo"))}

    followers = [row(x["follower"]) for x in ers if users.get(x["follower"], {}).get("username")]
    following = [row(x["followee"]) for x in ing if users.get(x["followee"], {}).get("username")]
    friends = [p for p in following if p["friend"]]
    return {"followers": followers, "following": following, "friends": friends}


@router.get("/people/{username}")
def person_profile(username: str, c: Caller = Depends(caller)) -> dict:
    """A person's page: who they are, their latest posts, and their communities for someone Community is open to."""
    db = backend.get().db
    fs = _fs()
    uid = seen_uid(db, username, c)
    out = person_out(db, uid, c.uid)
    owned = [s for s in db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", uid)).limit(50).stream()
             if (s.to_dict() or {}).get("status") == "active"]
    from . import access
    sees = access.plan(db.collection("users").document(c.uid).get().to_dict() or {}, _folenzo_admin(db, c))["community"]
    from . import ownpage
    out["hashtags"] = ownpage.hashtags_of(db, uid)  # the hashtags they made and post in
    out["communities"] = [community_out(s.id, s.to_dict()) for s in owned if sees and not s.to_dict().get("personal")]
    posts, away = [], blocks.hidden(db, c.uid)
    ids = [s.id for s in owned]
    for i in range(0, len(ids), 30):
        q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "in", ids[i:i + 30]))
             .where(filter=fs.FieldFilter("status", "==", "ready"))
             .order_by("published_at", direction=fs.Query.DESCENDING).limit(20))
        posts += [(s.id, s.to_dict()) for s in q.stream() if s.to_dict().get("author_uid") not in away]
    from .pages import _documents, community_totals
    out["totals"] = community_totals(_documents(db, ids))  # counts of what they shared in communities, never My Space
    out["files"] = out["totals"]["files"]
    posts.sort(key=lambda x: x[1].get("published_at") or 0, reverse=True)
    out["posts"] = [publication_out(pid, d) for pid, d in posts[:20]]
    out["work"] = ownpage.work_of(db, uid)
    return out


@router.get("/me/subs")
def my_subs(c: Caller = Depends(caller)) -> dict:
    """The people and communities I subscribe to and the communities I run, each with its newest post. The one with the
    newest post comes first. The latest SUBS_MAX of each kind, because every one of them is asked for its post."""
    from .ownpage import page_id
    db = backend.get().db
    fs = _fs()

    def newest(col: str, field: str) -> list[dict]:
        rows = [s.to_dict() for s in db.collection(col).where(filter=fs.FieldFilter(field, "==", c.uid)).limit(LIST_MAX).stream()]
        return sorted(rows, key=lambda x: str(x.get("created_at") or ""), reverse=True)[:SUBS_MAX]

    away = blocks.hidden(db, c.uid)
    people = [r["followee"] for r in newest("people_follows", "follower") if r["followee"] not in away]
    owned = {s.id: s.to_dict() for s in db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", c.uid)).limit(50).stream()}
    followed = [r["community_id"] for r in newest("follows", "uid") if r["community_id"] not in owned]
    users = {s.id: s.to_dict() or {} for s in (db.get_all([db.collection("users").document(u) for u in people]) if people else [])}
    pages = {**owned, **{s.id: s.to_dict() or {} for s in (db.get_all([db.collection("communities").document(x) for x in followed]) if followed else [])}}
    rows = [{"kind": "person", "page": page_id(u), "person": {"username": users[u]["username"], "name": shown_name(users[u])}}
            for u in people if users.get(u, {}).get("username")]
    rows += [{"kind": "community", "page": i, "mine": i in owned, "community": community_out(i, pages[i], i not in owned)}
             for i in [*owned, *followed] if pages.get(i, {}).get("status") == "active" and not pages[i].get("personal")]

    def last(row: dict) -> dict:
        q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", row["page"]))
             .where(filter=fs.FieldFilter("status", "==", "ready")).order_by("published_at", direction=fs.Query.DESCENDING).limit(10 if away else 1))
        newest_ = [(s.id, s.to_dict()) for s in q.stream() if s.to_dict().get("author_uid") not in away]
        got = [publication_out(i, d) for i, d in still_up(db, newest_[:1])]
        return {**{k: v for k, v in row.items() if k != "page"}, "last": got[0] if got else None}

    with ThreadPoolExecutor(max_workers=12) as pool:
        items = list(pool.map(last, rows))
    made = sum(1 for d in owned.values() if not d.get("personal"))  # also ones that were taken down, as in GET /me/following
    return {"items": sorted(items, key=lambda x: (x["last"] or {}).get("published_at") or "", reverse=True),
            "made": made, "communities_total": config.get("moderation")["communities_total"]}


@router.get("/people")
def search_people(q: str = Query(min_length=1, max_length=40), c: Caller = Depends(caller)) -> dict:
    """Find people by the start of their @username."""
    db = backend.get().db
    fs = _fs()
    u = rules.clean_handle(q)[:31]
    if not u:
        return {"people": []}
    away = blocks.hidden(db, c.uid)
    snaps = (db.collection("users").where(filter=fs.FieldFilter("username", ">=", u))
             .where(filter=fs.FieldFilter("username", "<", u + "\uf8ff")).limit(20).stream())
    return {"people": [person_out(db, s.id, c.uid, s.to_dict()) for s in snaps if s.id != c.uid and s.id not in away]}


def follows_through_owner(db, uid: str, owner: str, cid: str) -> bool:
    return (db.collection("people_follows").document(f"{uid}_{owner}").get().exists
            and not db.collection("follow_skips").document(f"{uid}_{cid}").get().exists)


def skip_community(db, uid: str, cid: str) -> None:
    """[uid] follows this community's owner but not this community."""
    owner = (db.collection("communities").document(cid).get().to_dict() or {}).get("owner_uid")
    if owner and db.collection("people_follows").document(f"{uid}_{owner}").get().exists:
        db.collection("follow_skips").document(f"{uid}_{cid}").set(
            {"uid": uid, "community_id": cid, "owner_uid": owner, "created_at": _now()})


def followed_people_communities(db, uid: str) -> list[str]:
    """Communities owned by the people [uid] follows, without the ones [uid] stopped."""
    fs = _fs()
    skips = {s.to_dict()["community_id"] for s in
             db.collection("follow_skips").where(filter=fs.FieldFilter("uid", "==", uid)).limit(500).stream()}
    people = [s.to_dict()["followee"] for s in
              db.collection("people_follows").where(filter=fs.FieldFilter("follower", "==", uid)).limit(LIST_MAX).stream()]
    out = []
    for i in range(0, len(people), 30):
        out += [s.id for s in db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "in", people[i:i + 30]))
                .limit(200).stream() if (s.to_dict() or {}).get("status") == "active" and s.id not in skips]
    return out


def erase(db, uid: str) -> None:
    """Called when an account is deleted (erase.py): every follow to or from this person, counters kept honest."""
    from . import numbers
    fs = _fs()
    for s in db.collection("follow_skips").where(filter=fs.FieldFilter("uid", "==", uid)).stream():
        s.reference.delete()
    col = db.collection("people_follows")
    for s in col.where(filter=fs.FieldFilter("follower", "==", uid)).stream():
        db.collection("users").document(s.to_dict()["followee"]).set({"followers_people": fs.Increment(-1)}, merge=True)
        numbers.left(db, s.to_dict()["followee"], s.to_dict())
        s.reference.delete()
    for s in col.where(filter=fs.FieldFilter("followee", "==", uid)).stream():
        db.collection("users").document(s.to_dict()["follower"]).set({"following_people": fs.Increment(-1)}, merge=True)
        s.reference.delete()
