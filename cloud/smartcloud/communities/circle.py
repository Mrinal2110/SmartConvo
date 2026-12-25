"""The Community page (Bru, 25 Dec), for the person it belongs to only:
- news: who subscribed to me, or to a community I own, in the last seven days. One person is named; more than one is a number.
- people: people who post under the same hashtags as I do, whom I don't subscribe to yet, each with their newest such post.
Whoever one of the two blocked is in neither.
"""

from collections import Counter
from datetime import timedelta

from fastapi import APIRouter, Depends, Query

from ..auth import require_app
from . import backend, blocks, hashtags, numbers
from .api import Caller, _fs, _iso, _now, caller, publication_out, shown_name

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

DAYS = 7
READ = 500          # subscriptions read for one person or community, the newest
POSTS_READ = 200    # the newest posts looked through for people
PEOPLE = 5


def _users(db, uids) -> dict[str, dict]:
    refs = [db.collection("users").document(u) for u in dict.fromkeys(uids)]
    return {s.id: s.to_dict() or {} for s in (db.get_all(refs) if refs else [])}


def news(db, uid: str, away: frozenset[str], tz: int) -> list[dict]:
    """[tz]: minutes the phone's clock is ahead of UTC, so "yesterday" is the person's own."""
    fs = _fs()
    now = _now()
    since = now - timedelta(days=DAYS)
    came: dict[tuple, list[tuple]] = {}  # (day, community or None): [(when, who)]

    def add(who: str, at, cid: str | None) -> None:
        if not at or at < since or who == uid or who in away:
            return
        ago = ((now + timedelta(minutes=tz)).date() - (at + timedelta(minutes=tz)).date()).days
        came.setdefault(("today" if ago <= 0 else "yesterday" if ago == 1 else "week", cid), []).append((at, who))

    for s in db.collection("people_follows").where(filter=fs.FieldFilter("followee", "==", uid)).limit(READ).stream():
        d = s.to_dict()
        add(d["follower"], d.get("created_at"), None)
    mine = {s.id: s.to_dict() for s in db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", uid)).limit(50).stream()}
    mine = {i: d for i, d in mine.items() if d.get("status") == "active" and not d.get("personal")}
    for cid in mine:
        for s in db.collection("follows").where(filter=fs.FieldFilter("community_id", "==", cid)).limit(READ).stream():
            d = s.to_dict()
            add(d["uid"], d.get("created_at"), cid)
    alone = _users(db, [rows[0][1] for rows in came.values() if len(rows) == 1])
    out = []
    for (when, cid), rows in came.items():
        at = max(r[0] for r in rows)
        who = alone.get(rows[0][1], {}) if len(rows) == 1 else {}
        out.append({"when": when, "at": _iso(at), "count": len(rows),
                    "person": {"username": who["username"], "name": shown_name(who)} if who.get("username") else None,
                    "community": {"id": cid, "name": mine[cid]["name"]} if cid else None})
    return sorted(out, key=lambda x: x["at"], reverse=True)


def kindred(db, uid: str, away: frozenset[str]) -> list[dict]:
    fs = _fs()
    about = Counter(t for _, p in numbers.own_posts(db, uid) for t in hashtags.topics(numbers.tags_of(p)))
    mine = [t for t, _ in about.most_common(30)]
    if not mine:
        return []
    follows = {s.to_dict()["followee"] for s in db.collection("people_follows").where(filter=fs.FieldFilter("follower", "==", uid)).limit(READ).stream()}
    # Hashtags are among a post's search keywords, and that search has its index; the post's own hashtags decide.
    q = (db.collection("publications").where(filter=fs.FieldFilter("keywords", "array_contains_any", mine))
         .where(filter=fs.FieldFilter("status", "==", "ready")).order_by("published_at", direction=fs.Query.DESCENDING).limit(POSTS_READ))
    found: dict[str, dict] = {}
    for s in q.stream():
        p = s.to_dict()
        who = p.get("author_uid")
        same = [t for t in numbers.tags_of(p) if t in about]
        if not p.get("personal") or not who or who == uid or who in away or who in follows or not same:
            continue
        x = found.setdefault(who, {"tags": Counter(), "post": (s.id, p)})  # the first one is the newest
        x["tags"].update(same)
    users = _users(db, found)
    rows = [(who, x) for who, x in found.items() if users.get(who, {}).get("username")]
    rows.sort(key=lambda r: (-len(r[1]["tags"]), -sum(r[1]["tags"].values())))
    return [{"username": users[who]["username"], "name": shown_name(users[who]),
             "hashtags": [t for t, _ in x["tags"].most_common(3)], "post": publication_out(*x["post"])} for who, x in rows[:PEOPLE]]


@router.get("/me/circle")
def circle(tz: int = Query(default=0, ge=-840, le=840), c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    away = blocks.hidden(db, c.uid)
    return {"news": news(db, c.uid, away, tz), "people": kindred(db, c.uid, away)}
