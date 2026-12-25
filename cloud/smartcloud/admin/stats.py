"""How many there are: the counts behind the panel's charts.

Every number is counted by the database (count()), so a page about a million posts never reads a million posts: Google bills
one read for each 1,000 counted. Hashtags are the exception, they already carry their own count (tagstore.py).
The same choices (kind of post, hashtag, state, days) narrow the charts here and the list in routes.library_publications,
so a number and the list behind it always mean the same posts.
"""

import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone

from fastapi import APIRouter, Depends, HTTPException, Query

from ..communities import backend, hashtags, tagstore
from ..communities.api import KINDS
from . import grants
from .auth import Staff, admin_only, any_staff

router = APIRouter()
KEEP_SMALL, KEEP_LARGE, LARGE = 30, 600, 20_000  # seconds a count is kept, and from how many posts the longer one is used
MOST_KEPT = 300
AT_ONCE = 16
TOP_TAGS = 12
TRIED_TAGS = 30  # the most used hashtags, of which the best TOP_TAGS for these posts are shown
MOST_TAGS = 2000
OWN = "People’s own"  # hashtags that are in no list
STATES = ("ready", "waiting", "hidden", "removed")
WORD = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
SLIDES = ("application/vnd.openxmlformats-officedocument.presentationml.presentation",
          "application/vnd.openxmlformats-officedocument.presentationml.slideshow")
# Kind of post: (kind, file types). What fits none of them is counted as "other".
TYPES: dict[str, tuple[str, tuple[str, ...]]] = {
    "article": ("text", ("text/plain",)),
    "code": ("file", ("text/html", "text/x-python", "text/javascript", "application/javascript", "text/css", "application/json")),
    "pdf": ("file", ("application/pdf",)),
    "picture": ("file", ("image/jpeg", "image/png", "image/webp", "image/gif")),
    "word": ("file", (WORD,)),
    "slides": ("file", SLIDES),
    "text": ("file", ("text/plain", "text/markdown")),
}
TYPE_PATTERN = "^(" + "|".join(TYPES) + ")$"
DAY_PATTERN = r"^20\d{6}$"
_kept: dict[tuple, tuple[float, float, dict]] = {}


def _fs():
    from firebase_admin import firestore
    return firestore


def _where(q, field: str, op: str, value):
    return q.where(filter=_fs().FieldFilter(field, op, value))


def _count(q) -> int:
    return int(q.count().get()[0][0].value)


def _all(jobs: dict) -> dict:
    """{name: query} to {name: how many}, several at a time."""
    if not jobs:
        return {}
    with ThreadPoolExecutor(AT_ONCE) as pool:
        return dict(zip(jobs, pool.map(_count, jobs.values())))


def _keep(key: tuple, make, size) -> dict:
    now = time.monotonic()
    hit = _kept.get(key)
    if hit and now - hit[0] < hit[1]:
        return hit[2]
    value = {**make(), "at": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")}
    if len(_kept) >= MOST_KEPT:
        _kept.clear()
    _kept[key] = (time.monotonic(), KEEP_LARGE if size(value) > LARGE else KEEP_SMALL, value)
    return value


def forget() -> None:
    """After a staff member's decision, the next look counts again."""
    _kept.clear()


def _day(text: str | None) -> datetime | None:
    if not text:
        return None
    try:
        return datetime.strptime(text, "%Y%m%d").replace(tzinfo=timezone.utc)
    except ValueError:
        raise HTTPException(422, "no such day")


def newest(q):
    return q.order_by("created_at", direction=_fs().Query.DESCENDING)


def narrow(q, type: str | None = None, hashtag: str | None = None, status: str | None = None,
           start: datetime | None = None, end: datetime | None = None):
    """Only the posts of these choices, newest first. [end] is the first moment after them. Counts keep the order too: then a
    count and its list need the same index (firestore.indexes.json)."""
    if status:
        q = _where(q, "status", "==", status)
    if type:
        kind, mimes = TYPES[type]
        q = _where(_where(q, "kind", "==", kind), "mime", "in", list(mimes))
    if hashtag:
        q = _where(q, "hashtags", "array_contains", hashtag)
    if start:
        q = _where(q, "created_at", ">=", start)
    if end:
        q = _where(q, "created_at", "<", end)
    return newest(q)


def _steps(days: int, now: datetime) -> list[tuple[datetime, datetime]]:
    """The bars of the chart: a day each, or a week each when there are too many days to point at. The last ends today."""
    width = 7 if days > 31 else 1
    end = now.replace(hour=0, minute=0, second=0, microsecond=0) + timedelta(days=1)
    n = -(-days // width)
    return [(end - timedelta(days=width * (n - i)), end - timedelta(days=width * (n - i - 1))) for i in range(n)]


@router.get("/stats/posts")
def posts(days: int = Query(default=30, ge=7, le=364), type: str | None = Query(default=None, pattern=TYPE_PATTERN),
          hashtag: str | None = Query(default=None, max_length=60),
          status: str = Query(default="ready", pattern="^(" + "|".join(STATES) + ")$"),
          first: str | None = Query(default=None, pattern=DAY_PATTERN), last: str | None = Query(default=None, pattern=DAY_PATTERN),
          s: Staff = Depends(any_staff)) -> dict:
    """Posts by state, kind, hashtag and day. Each chart leaves out its own choice, so the other slices stay to compare with.
    first, last: only posts made on these days (UTC), both included."""
    start, until = _day(first), _day(last)
    end = until + timedelta(days=1) if until else None

    def make() -> dict:
        db = backend.get().db
        col = db.collection("publications")
        now = datetime.now(timezone.utc)
        steps = _steps(days, now)
        span = steps[-1][1] - steps[0][0]
        top = [(x.id, (x.to_dict() or {}).get("tag", "")) for x in _where(db.collection("hashtags"), "uses", ">", 0)
               .order_by("uses", direction=_fs().Query.DESCENDING).limit(TRIED_TAGS).stream()]
        jobs = {("total",): narrow(col, type, hashtag, status, start, end), ("whole",): narrow(col, None, hashtag, status, start, end),
                ("before",): narrow(col, type, hashtag, status, steps[0][0] - span, steps[0][0])}
        jobs |= {("state", x): narrow(col, type, hashtag, x, start, end) for x in STATES}
        jobs |= {("type", x): narrow(col, x, hashtag, status, start, end) for x in TYPES}
        jobs |= {("day", i): narrow(col, type, hashtag, status, a, b) for i, (a, b) in enumerate(steps)}
        jobs |= {("tag", t): narrow(col, type, t, status, start, end) for _, t in top}
        n = _all(jobs)
        kinds = [{"type": x, "count": n["type", x]} for x in TYPES]
        kinds.append({"type": "other", "count": max(0, n["whole",] - sum(k["count"] for k in kinds))})
        return {"total": n["total",], "before": n["before",],
                "states": {x: n["state", x] for x in STATES}, "types": kinds,
                "days": [{"first": a.strftime("%Y%m%d"), "last": (b - timedelta(days=1)).strftime("%Y%m%d"), "count": n["day", i]}
                         for i, (a, b) in enumerate(steps)],
                "hashtags": sorted(({"tag": t, "count": n["tag", t]} for _, t in top if n["tag", t]), key=lambda x: (-x["count"], x["tag"]))[:TOP_TAGS]}
    return _keep(("posts", days, type, hashtag, status, first, last), make, lambda v: sum(v["states"].values()))


def _group_of(db) -> dict[str, str]:
    """{hashtag: the group of the list it is in}."""
    return {**{t: name for name, tags in reversed(hashtags.groups() + hashtags.more()) for t in tags}, **tagstore.added(db)}


@router.get("/stats/hashtags")
def tags(s: Staff = Depends(any_staff)) -> dict:
    """The groups of hashtags: how many live posts carry one of each, and which. A post with two hashtags counts under both."""
    def make() -> dict:
        db = backend.get().db
        col = db.collection("hashtags")
        used = _where(col, "uses", ">", 0)
        n = _all({"used": used, "pinned": _where(col, "pinned", "==", True), "hidden": _where(col, "hidden", "==", True),
                  "words": db.collection("hashtag_words"), "decided": _where(db.collection("hashtag_words"), "state", "in", ["added", "ignored"])})
        where, groups = _group_of(db), {}
        for x in used.order_by("uses", direction=_fs().Query.DESCENDING).limit(MOST_TAGS).stream():
            d = x.to_dict() or {}
            g = groups.setdefault(where.get(d.get("tag", ""), OWN), {"uses": 0, "tags": []})
            g["uses"] += d["uses"]
            g["tags"].append({"id": x.id, "tag": d.get("tag", ""), "uses": d["uses"], "pinned": bool(d.get("pinned")), "hidden": bool(d.get("hidden"))})
        return {"used": n["used"], "pinned": n["pinned"], "hidden": n["hidden"], "words": n["words"] - n["decided"], "read": min(n["used"], MOST_TAGS),
                "groups": sorted(({"name": k, "uses": g["uses"], "count": len(g["tags"]), "tags": g["tags"][:TOP_TAGS]} for k, g in groups.items()),
                                 key=lambda g: (-g["uses"], g["name"]))}
    return _keep(("hashtags",), make, lambda v: v["used"] * 20)


@router.get("/stats/communities")
def groups(s: Staff = Depends(any_staff)) -> dict:
    """Communities that are up, by kind, without people's own pages, and the ones with the most subscribers."""
    def make() -> dict:
        db = backend.get().db
        col = db.collection("communities")
        up = _where(col, "status", "==", "active")
        n = _all({**{("kind", k): _where(up, "kind", "==", k) for k in KINDS}, "verified": _where(up, "verified", "==", True),
                  "own": _where(_where(up, "verified", "==", True), "personal", "==", True),
                  "hidden": _where(col, "status", "==", "hidden"), "removed": _where(col, "status", "==", "removed"), "follows": db.collection("follows")})
        top = []
        for x in col.order_by("followers", direction=_fs().Query.DESCENDING).limit(100).stream():
            d = x.to_dict() or {}
            if not d.get("personal") and d.get("status") == "active":
                top.append({"id": x.id, "name": d.get("name", ""), "handle": d.get("handle", ""), "followers": d.get("followers", 0), "publications": d.get("publications", 0)})
        kinds = [{"kind": k, "count": n["kind", k]} for k in KINDS]
        return {"total": sum(k["count"] for k in kinds), "kinds": kinds, "verified": n["verified"] - n["own"], "hidden": n["hidden"],
                "removed": n["removed"], "follows": n["follows"], "top": top[:8]}
    return _keep(("communities",), make, lambda v: v["total"])


@router.get("/stats/people")
def people(s: Staff = Depends(admin_only)) -> dict:
    """Accounts by the country they gave, and how many have strikes, gave no details, or came by the QR code."""
    def make() -> dict:
        db = backend.get().db
        col = db.collection("users")
        n = _all({"total": col, "strikes": _where(col, "strikes", ">", 0)})
        rows = [d for _, d in grants.everyone(db)]
        places: dict[str, int] = {}
        given = 0
        for d in rows:
            reg = d.get("registration") or {}
            given += bool(reg.get("completed_at"))
            places[reg.get("country") or ""] = places.get(reg.get("country") or "", 0) + 1
        return {"total": n["total"], "strikes": n["strikes"], "read": len(rows), "details": given, "came_by_code": sum(bool(d.get("came_by")) for d in rows),
                "places": sorted(({"place": k, "count": c} for k, c in places.items()), key=lambda x: (-x["count"], x["place"]))}
    return _keep(("people",), make, lambda v: v["total"])
