"""Community, part two (0.9.1): profile read-back, username check, Discover, covers, saves, passage
discussions, passage reactions and Activity. Same rules as api.py: the caller comes from the verified token,
roles are checked on every call, counters change inside transactions, personal details are removed from
anything a reader writes, and every record is deleted with the account (api.delete_me calls erase()).
"""

import hashlib
import re
import uuid
from datetime import timedelta

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from pydantic import BaseModel, Field

from ..auth import MAX_PICTURE_BODY, require_app
from . import backend, blocks, numbers, rules
from .alarms import RUNS
from .api import (_community, _counter_ref, _fs, _is_admin, _iso, _limit_for, _now, _profile, _readable,
                  _take, alert, tally, Caller, caller, community_out, drain_outbox, full_account, ID, KIND_PATTERN, KINDS,
                  publication_out,
                  shown_name, still_there, still_up, usernames)

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

REACTIONS = ("understood", "loved", "doubt")
# Post-level marks on Home and the post sheet (round 1, 20 Dec): the bulb (Useful) and Repost replace the heart.
# One of each per person per upload; the upload keeps a counter for each (field name on the right).
MARKS = {"useful": "useful", "repost": "reposts"}
DISCUSSION_MAX = 600
QUOTE_MAX = 300
COVER_MAX = 1_500_000
# A place in a text: "b4", "p12-b4", and "f2-b4" in the post's second extra file. Nothing else, so nobody can write
# words of their own where a passage goes.
PASSAGE = r"^(f[1-9]-)?(p\d{1,5}-)?b\d{1,6}$"
REACTIONS_A_DAY = 300  # far above what a reader does; it only stops a script
COVER_MIME = {"image/jpeg", "image/png", "image/webp"}
LEAVING_HOURS = 24  # how long a bookmarked file stays in My Space after its maker removed it: its name, and an app still works
POPULAR_DAYS = 7


def file_no(passage: str) -> int:
    """Which file of a post a passage is in: "b4" is in the main file, "f2-b4" in the second extra one."""
    m = re.match(r"f([1-9])-", passage)
    return int(m.group(1)) if m else 0


def _talk(passage: str, step: int, at=None) -> dict:
    """The post's counter changes for one comment more or less, with the extra file's own count. [at]: when it was written."""
    fs, n = _fs(), file_no(passage)
    return {"discussions": fs.Increment(step), **numbers.ticked("comments", step, at), **({f"file_comments.f{n}": fs.Increment(step)} if n else {})}


def _person(db, uid: str) -> dict:
    d = db.collection("users").document(uid).get().to_dict() or {}
    return {"name": shown_name(d), "username": d.get("username")}


# ---------------------------------------------------------------- profile

@router.get("/me/profile")
def my_profile(c: Caller = Depends(caller)) -> dict:
    """What the phone needs to skip setup on a new phone, and the Shelf page's header."""
    db = backend.get().db
    fs = _fs()
    d = db.collection("users").document(c.uid).get().to_dict() or {}
    owned = [community_out(s.id, s.to_dict()) for s in
             db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", c.uid)).limit(50).stream()
             if s.to_dict().get("status") == "active"]
    page = [o["id"] for o in owned if o["personal"]]  # my own page counts in my numbers but isn't a community I made
    owned = [o for o in owned if not o["personal"]]
    following = sum(1 for _ in db.collection("follows").where(filter=fs.FieldFilter("uid", "==", c.uid)).limit(500).stream())
    from .pages import profile_numbers
    return {"name": d.get("name"), "username": d.get("username"), "bio": d.get("bio", ""), "place": d.get("place", ""),
            **profile_numbers(db, c, page + [o["id"] for o in owned]),
            "keep_files": d.get("keep_files"), "home_hashtags": d.get("home_hashtags") or [], "setup_done": bool(d.get("username")),
            "followers": sum(o["followers"] for o in owned), "following": following, "communities": owned,
            "followers_people": int(d.get("followers_people", 0)), "following_people": int(d.get("following_people", 0))}


class BioIn(BaseModel):
    bio: str = Field(default="", max_length=160)
    place: str | None = Field(default=None, max_length=40)  # where they are, in their own words; empty takes it off
    keep_files: str | None = Field(default=None, pattern="^(phone|cloud)$")


@router.patch("/me/profile")
@router.post("/me/profile")  # Android's HttpURLConnection has no PATCH
def edit_profile(body: BioIn, c: Caller = Depends(caller)) -> dict:
    if rules.abusive(body.bio) or rules.abusive(body.place or ""):
        raise HTTPException(422, "choose different words")
    db = backend.get().db
    patch = {"bio": " ".join(body.bio.split())}
    if body.place is not None:
        patch["place"] = " ".join(body.place.split())
    if body.keep_files:
        patch["keep_files"] = body.keep_files
    db.collection("users").document(c.uid).set(patch, merge=True)
    return patch


HOME_LEAST, HOME_MOST = 7, 21  # the same in the app (Keywords.LEAST, Keywords.MAX)


class HomeHashtagsIn(BaseModel):
    hashtags: list[str] = Field(max_length=60)


@router.put("/me/home-hashtags")
def home_hashtags(body: HomeHashtagsIn, c: Caller = Depends(caller)) -> dict:
    """The hashtags I follow: Home shows posts with them, and a new phone gets them back (GET /me/profile). Nobody else sees
    which they are. Never fewer than HOME_LEAST (Bru, 25 Dec)."""
    from . import hashtags, tagstore
    db = backend.get().db
    added = tagstore.added(db)
    out: list[str] = []
    for raw in body.hashtags:
        t = hashtags.known(raw[:60], added) or hashtags.fold(raw[:60])
        if t not in out and not hashtags.problem(t):
            out.append(t)
    if len(out) < HOME_LEAST:
        raise HTTPException(422, f"Home needs at least {HOME_LEAST} hashtags")
    db.collection("users").document(c.uid).set({"home_hashtags": out[:HOME_MOST], "home_hashtags_at": _now()}, merge=True)
    return {"hashtags": out[:HOME_MOST]}


@router.get("/usernames/{username}")
def username_available(username: str, c: Caller = Depends(caller)) -> dict:
    """For the setup page's "available" tick. The final say is still PUT /me/profile (409 when taken)."""
    u = rules.clean_handle(username)[:31]
    problem = rules.handle_problem(u)
    if problem:
        return {"username": u, "available": False, "problem": problem.replace("Handles", "Usernames")}
    held = backend.get().db.collection("handles").document(u).get()
    mine = held.exists and held.to_dict().get("user_uid") == c.uid
    return {"username": u, "available": not held.exists or mine}


# ---------------------------------------------------------------- discover

@router.get("/discover")
def discover(kind: str = Query(default="all", pattern=KIND_PATTERN.replace("^(", "^(all|")),
             c: Caller = Depends(caller)) -> dict:
    """Popular this week (saves, discussions and reactions in the last 7 days), new from verified
    communities, and communities to follow. Readable by any signed-in person, like search."""
    db = backend.get().db
    fs = _fs()
    since = _now() - timedelta(days=POPULAR_DAYS)
    recent = [(s.id, s.to_dict()) for s in db.collection("publications")
              .where(filter=fs.FieldFilter("status", "==", "ready"))
              .where(filter=fs.FieldFilter("published_at", ">=", since))
              .order_by("published_at", direction=fs.Query.DESCENDING).limit(200).stream()]
    recent = still_up(db, recent)
    if kind != "all":
        # One batched read for the kinds of all the communities involved (was one read per upload).
        cids = sorted({r[1]["community_id"] for r in recent})
        kinds = {snap.id: (snap.to_dict() or {}).get("kind", "other")
                 for snap in (db.get_all([db.collection("communities").document(x) for x in cids]) if cids else [])}
        recent = [r for r in recent if kinds.get(r[1]["community_id"], "other") == kind]

    def score(p: dict) -> int:
        return (3 * p.get("saves", 0) + 2 * p.get("discussions", 0) + 2 * p.get("useful", 0) + 2 * p.get("reposts", 0)
                + sum((p.get("reactions") or {}).values()))

    away = blocks.hidden(db, c.uid)
    recent = [r for r in recent if r[1].get("author_uid") not in away]
    popular = sorted(recent, key=lambda r: (score(r[1]), r[1]["published_at"]), reverse=True)[:12]
    verified = [r for r in recent if r[1].get("verified")][:12]
    q = db.collection("communities").where(filter=fs.FieldFilter("status", "==", "active"))
    # Asked for by kind, so people's own pages (kind "person") never take the places of communities.
    q = q.where(filter=fs.FieldFilter("kind", "in", list(KINDS) if kind == "all" else [kind]))
    ranked = sorted(((s.id, s.to_dict()) for s in q.limit(200 if kind == "all" else 100).stream()),
                    key=lambda x: (not x[1].get("official"), not x[1].get("verified"), -x[1].get("followers", 0),
                                   x[1].get("handle", "")))
    # "all": up to 12 of each kind, so Community's Discover can show one row per kind (Bru, 19 Dec).
    per_kind: dict[str, int] = {}
    communities = []
    for cid, d in ranked:
        k = d.get("kind", "other")
        if per_kind.get(k, 0) < 12:
            per_kind[k] = per_kind.get(k, 0) + 1
            communities.append((cid, d))
    if kind != "all":
        communities = communities[:12]
    # Which of them I follow, in one batched read (was one read per community, up to 60).
    refs = [db.collection("follows").document(f"{c.uid}_{cid}") for cid, _ in communities]
    followed = {snap.id.split("_", 1)[1] for snap in (db.get_all(refs) if refs else []) if snap.exists}
    return {"popular": [publication_out(pid, p) for pid, p in popular],
            "verified_new": [publication_out(pid, p) for pid, p in verified],
            "communities": [community_out(cid, d, cid in followed) for cid, d in communities],
            "people": _people_to_follow(db, c.uid, away)}


def _people_to_follow(db, me: str, away: frozenset[str], limit: int = 12) -> list[dict]:
    """People with the most followers who have a username, apart from you and people you already follow."""
    fs = _fs()
    cands = [(s.id, s.to_dict() or {}) for s in db.collection("users")
             .order_by("followers_people", direction=fs.Query.DESCENDING).limit(60).stream()]
    cands = [(uid, d) for uid, d in cands if uid != me and uid not in away and d.get("username") and not d.get("disabled")]
    if not cands:
        return []
    # Both follow directions for every candidate in one batched read (was two reads per person).
    col = db.collection("people_follows")
    refs = [col.document(f"{me}_{uid}") for uid, _ in cands] + [col.document(f"{uid}_{me}") for uid, _ in cands]
    edges = {snap.id for snap in db.get_all(refs) if snap.exists}
    out = []
    for uid, d in cands:
        if f"{me}_{uid}" in edges:
            continue
        follows_you = f"{uid}_{me}" in edges
        out.append({"username": d.get("username"), "name": shown_name(d), "bio": d.get("bio", ""),
                    "followers": int(d.get("followers_people", 0)), "following": int(d.get("following_people", 0)),
                    "you_follow": False, "follows_you": follows_you, "friend": False, "me": False, "demo": bool(d.get("demo"))})
        if len(out) >= limit:
            break
    return out


# ---------------------------------------------------------------- cover

@router.put("/publications/{pid}/cover", max_body_size=MAX_PICTURE_BODY)
async def put_cover(pid: str, request: Request, c: Caller = Depends(full_account)) -> dict:
    """An optional cover image (JPEG, PNG or WebP, up to 1.5 MB). Without one, the app draws a cover from the
    title and category."""
    be = backend.get()
    db = be.db
    pref = db.collection("publications").document(pid)
    snap = pref.get()
    if not snap.exists:
        raise HTTPException(404, "publication not found")
    p = snap.to_dict()
    if not _is_admin(_community(db, p["community_id"]), c.uid) or p["status"] not in ("draft", "ready"):
        raise HTTPException(404, "publication not found")
    mime = (request.headers.get("content-type") or "").split(";")[0].strip()
    data = await request.body()
    if mime not in COVER_MIME or not data or len(data) > COVER_MAX:
        raise HTTPException(422, "a cover is a JPEG, PNG or WebP image up to 1.5 MB")
    if not (data[:3] == b"\xff\xd8\xff" or data[:8] == b"\x89PNG\r\n\x1a\n" or data[8:12] == b"WEBP"):
        raise HTTPException(422, "that file isn't an image")
    path = f"communities/{p['community_id']}/publications/{pid}/cover"
    be.write_blob(path, data, mime)
    pref.update({"cover_path": path, "cover_mime": mime})
    return {"ok": True}


@router.get("/publications/{pid}/cover")
def get_cover(pid: str, c: Caller = Depends(caller)) -> dict:
    be = backend.get()
    _, p = _readable(be.db, pid, c)
    if not p.get("cover_path"):
        raise HTTPException(404, "no cover")
    return {"url": be.download_url(p["cover_path"]), "mime": p.get("cover_mime"), "expires_in": backend.SIGNED_URL_MINUTES * 60}


# ---------------------------------------------------------------- saves

def _open_to_all(db, pid: str, c: Caller) -> tuple[dict, dict]:
    """Any signed-in reader may open, like and bookmark a ready upload (Bru, 19 Dec: Home shows uploads by hashtag,
    mostly from communities the reader doesn't follow), and comment on it (22 Dec)."""
    d, p = _readable(db, pid, c)
    if p["status"] != "ready":
        raise HTTPException(404, "publication not found")
    return d, p


def _file_of(p: dict, file: int) -> int:
    if not 0 <= file <= len(p.get("files") or []):
        raise HTTPException(404, "file not found")
    return file


def saved_files(save_row: dict, p: dict) -> list[int]:
    """Which of the post's files are saved. A save made before files could be saved one by one covers all of them. A file
    the publisher deleted is in nobody's My Space."""
    every = [i for i in range(1 + len(p.get("files") or [])) if f"f{i}" not in (p.get("files_gone") or {})]
    return every if save_row.get("files") is None else [i for i in save_row["files"] if i in every]


def _set_save(pid: str, file: int | None, on: bool, c: Caller) -> dict:
    """Saves or lets go of one file, or the whole post when no file is named (the app up to 0.9.91). The post's
    "saves" counts people, so it moves only with a person's first file in and last file out."""
    db = backend.get().db
    fs = _fs()
    if on:
        p = _open_to_all(db, pid, c)[1]
    else:  # a reader can always let go of a save, even when the post is no longer up
        snap = db.collection("publications").document(pid).get()
        p = snap.to_dict() if snap.exists else {}
    every = list(range(1 + len(p.get("files") or [])))
    change = set([i for i in every if f"f{i}" not in (p.get("files_gone") or {})] if file is None else [_file_of(p, file)])
    sref = db.collection("saves").document(f"{c.uid}_{pid}")
    pref = db.collection("publications").document(pid)

    @fs.transactional
    def run(txn):
        snap = sref.get(transaction=txn)
        post = (pref.get(transaction=txn).to_dict() or {}) if p else {}
        row = snap.to_dict() if snap.exists else None
        had = set(saved_files(row, p)) if row else set()
        now = sorted(had | change if on else had - change)
        # Files their maker deleted stay on the row until each is let go: My Space still names them for a day.
        named = set(every if row.get("files") is None else row["files"]) - had if row else set()
        keep = sorted({*now, *(named if on or file is not None else ())} - (set() if on else change))
        if keep and not snap.exists:
            txn.set(sref, {"uid": c.uid, "publication_id": pid, "community_id": p["community_id"], "files": keep,
                           "created_at": _now()})
        elif keep:
            txn.update(sref, {"files": keep})
        elif snap.exists:
            txn.delete(sref)
        if p and (set(now) != had or bool(keep) != snap.exists):
            # Every save made before files were counted one by one was of the whole post.
            each = post.get("file_saves") or {f"f{i}": max(0, post.get("saves", 0)) for i in every}
            step = {i: (i in now) - (i in had) for i in every}
            txn.update(pref, {"file_saves": {f"f{i}": max(0, each.get(f"f{i}", 0) + step[i]) for i in every},
                              "saves": fs.Increment(bool(keep) - snap.exists),
                              **(numbers.ticked("bookmarks", 1) if keep and not snap.exists else {}),
                              **(numbers.ticked("bookmarks", -1, row.get("created_at")) if snap.exists and not keep else {})})
        return {"saved": bool(now), "files": now}

    return run(db.transaction())


@router.put("/publications/{pid}/save")
def save(pid: str, file: int | None = None, c: Caller = Depends(full_account)) -> dict:
    """Puts one file of a post in My Space (Bru, 21 Dec: files are saved, not posts). Keeping a copy offline is the
    phone's choice, and only when the publisher allowed it."""
    if file is not None:
        still_there(_open_to_all(backend.get().db, pid, c)[1], file)
    return _set_save(pid, file, True, c)


@router.delete("/publications/{pid}/save")
def unsave(pid: str, file: int | None = None, c: Caller = Depends(caller)) -> dict:
    return _set_save(pid, file, False, c)


@router.put("/publications/{pid}/view")
def view(pid: str, file: int = 0, used: bool = False, c: Caller = Depends(caller)) -> dict:
    """The reader opened a file. Each person counts once for a file, and the publisher's own opens don't count,
    nor do those of an account whose email isn't confirmed. Only the number is ever shown, never who.
    used: an app opened from My Space. Somebody counts again only after a week, so the last seven days add up to people."""
    db = backend.get().db
    fs = _fs()
    d, p = _open_to_all(db, pid, c)
    still_there(p, file)
    key = f"f{_file_of(p, file)}"
    pref = db.collection("publications").document(pid)
    vref = db.collection("file_views").document(f"{c.uid}_{pid}_{key}")

    @fs.transactional
    def run(txn):
        views = (pref.get(transaction=txn).to_dict() or {})
        opened, views = views.get("opened"), views.get("file_views") or {}
        n = views.get(key, 0)
        if _is_admin(d, c.uid) or c.unverified:
            return {"views": n}, False
        mine = vref.get(transaction=txn)
        # Somebody who opened another file of the post is one person for the post.
        others = [db.collection("file_views").document(f"{c.uid}_{pid}_f{i}") for i in range(1 + len(p.get("files") or [])) if i != file]
        rest = [o.get(transaction=txn) for o in others]
        first = not any(o.exists for o in rest)
        last = max((t for s in (mine, *rest) if (t := (s.to_dict() or {}).get("used_at"))), default=None)
        again = used and (last is None or _now() - last >= timedelta(days=numbers.WEEK))
        when = {"used_at": _now()} if again else {}
        if again:
            txn.update(pref, numbers.ticked("used", 1))
        if mine.exists:
            if again:
                txn.update(vref, when)
            return {"views": n}, False
        txn.set(vref, {"uid": c.uid, "publication_id": pid, "file": key, "created_at": _now(), **when})
        txn.update(pref, {f"file_views.{key}": fs.Increment(1), **({
            "opened": (max([0, *views.values()]) if opened is None else opened) + 1, **numbers.ticked("opened", 1)} if first else {})})
        return {"views": n + 1}, True

    out, new = run(db.transaction())
    if new:  # whoever opened it has seen it, also when their phone doesn't send what it showed
        numbers.add_seen(db, c, [pid])
    return out


def _newer(db, p: dict) -> str | None:
    """The post that took this app's place: a newer one on the same page with the same name. A change is a new post."""
    eq = [db.collection("publications").where(filter=_fs().FieldFilter("community_id", "==", p["community_id"]))]
    for k, v in (("title", p["title"]), ("status", "ready")):
        eq.append(eq[-1].where(filter=_fs().FieldFilter(k, "==", v)))
    new = [(d["published_at"], s.id) for s in eq[-1].limit(20).stream()
           if (d := s.to_dict()).get("mime") in RUNS and d.get("published_at") and p.get("published_at") and d["published_at"] > p["published_at"]]
    return max(new)[1] if new else None


def _leaving(db, row: dict, p: dict) -> list[dict]:
    """The files of one save that their maker removed a short while ago: one by one, or with the whole post. new_id: the
    app was changed, and this post has the new one."""
    extra = p.get("files") or []
    gone = {i: (p.get("files_gone") or {}).get(f"f{i}") for i in range(1 + len(extra))}
    if p.get("status") == "withdrawn" and p.get("withdrawn_at"):
        gone = {i: at or p["withdrawn_at"] for i, at in gone.items()}
    elif p.get("status") != "ready":  # taken down by staff, or not up: nothing is said about it
        return []
    out = []
    for i, at in gone.items():
        if at is None or (row.get("files") is not None and i not in row["files"]) or _now() - at >= timedelta(hours=LEAVING_HOURS):
            continue
        f = p if i == 0 else extra[i - 1]
        out.append({"id": row["publication_id"], "file": i, "name": p["title"] if i == 0 else f.get("name", ""), "kind": p["kind"],
                    "mime": f.get("mime"), "community_name": p.get("community_name") or "",
                    "community_handle": p.get("community_handle"), "personal": bool(p.get("personal")), "saved_at": _iso(row.get("created_at")),
                    "until": _iso(at + timedelta(hours=LEAVING_HOURS)),
                    "new_id": _newer(db, p) if i == 0 and p.get("mime") in RUNS else None})
    return out


@router.get("/me/saves")
def my_saves(c: Caller = Depends(caller)) -> dict:
    """Profile > Saved: the uploads I saved from, newest first (still ready ones only). saved_files: which files.
    leaving: saved files their maker removed in the last LEAVING_HOURS. Only the name is left here, so My Space can say why
    a bookmark goes; an app works on from the copy on the phone. What staff took down, and what somebody I block made, is
    in neither list, and the phone then drops its copy. Phones with an older app don't read it."""
    db = backend.get().db
    fs = _fs()
    rows = [s.to_dict() for s in db.collection("saves").where(filter=fs.FieldFilter("uid", "==", c.uid)).limit(300).stream()]
    rows.sort(key=lambda r: _iso(r.get("created_at")) or "", reverse=True)
    refs = [db.collection("publications").document(r["publication_id"]) for r in rows]
    got = dict(still_up(db, [(s.id, s.to_dict()) for s in (db.get_all(refs) if refs else []) if s.exists]))
    away = blocks.hidden(db, c.uid)
    items = [{**publication_out(r["publication_id"], got[r["publication_id"]]),
              "saved_files": saved_files(r, got[r["publication_id"]]), "saved_at": _iso(r.get("created_at"))} for r in rows
             if r["publication_id"] in got and got[r["publication_id"]].get("status") == "ready"
             and got[r["publication_id"]].get("author_uid") not in away]
    leaving = [f for r in rows if r["publication_id"] in got
               and got[r["publication_id"]].get("author_uid") not in away for f in _leaving(db, r, got[r["publication_id"]])]
    return {"items": [i for i in items if i["saved_files"]], "leaving": leaving}


# ---------------------------------------------------------------- marks: Useful (bulb) and Repost

def _set_mark(pid: str, kind: str, on: bool, c: Caller) -> dict:
    """Adds or takes back one mark; the upload's counter changes in the same transaction, never below zero."""
    db = backend.get().db
    fs = _fs()
    d, p = _open_to_all(db, pid, c)
    mref = db.collection("marks").document(f"{c.uid}_{pid}_{kind}")
    pref = db.collection("publications").document(pid)
    field = MARKS[kind]

    @fs.transactional
    def run(txn):
        mark = mref.get(transaction=txn)
        had = mark.exists
        cur = (pref.get(transaction=txn).to_dict() or {}).get(field, 0)
        if on and not had:
            txn.set(mref, {"uid": c.uid, "publication_id": pid, "community_id": p["community_id"], "kind": kind,
                           "created_at": _now()})
            txn.update(pref, {field: fs.Increment(1), "last_activity_at": _now(), **(numbers.ticked("useful", 1) if kind == "useful" else {})})
            cur += 1
        elif not on and had:
            txn.delete(mref)
            if cur > 0:
                txn.update(pref, {field: fs.Increment(-1), **(numbers.ticked("useful", -1, mark.to_dict().get("created_at")) if kind == "useful" else {})})
                cur -= 1
        return {"kind": kind, "on": on, "count": max(0, cur)}, on and not had

    out, new = run(db.transaction())
    if new and kind == "useful":
        tally(db, list(dict.fromkeys([d["owner_uid"], *(d.get("admins") or [])]))[:20], f"u_{pid}", "useful", c.uid, p["community_id"], p.get("title", ""),
              publication_id=pid)
    return out


@router.put("/publications/{pid}/useful")
def useful(pid: str, c: Caller = Depends(full_account)) -> dict:
    """The bulb: this upload was useful to me."""
    return _set_mark(pid, "useful", True, c)


@router.delete("/publications/{pid}/useful")
def not_useful(pid: str, c: Caller = Depends(caller)) -> dict:
    return _set_mark(pid, "useful", False, c)


@router.put("/publications/{pid}/repost")
def repost(pid: str, c: Caller = Depends(full_account)) -> dict:
    """Repost: counted on the upload and listed under GET /me/marks. [ASSUMPTION] Nothing is pushed to anyone yet."""
    return _set_mark(pid, "repost", True, c)


@router.delete("/publications/{pid}/repost")
def unrepost(pid: str, c: Caller = Depends(caller)) -> dict:
    return _set_mark(pid, "repost", False, c)


@router.get("/me/marks")
def my_marks(c: Caller = Depends(caller)) -> dict:
    """Which uploads I marked Useful, reposted or bookmarked, so a new phone shows the right icons lit."""
    db = backend.get().db
    fs = _fs()
    out: dict[str, list[str]] = {"useful": [], "repost": [], "saved": []}
    files: dict[str, list[int] | None] = {}
    for s in db.collection("marks").where(filter=fs.FieldFilter("uid", "==", c.uid)).limit(1000).stream():
        m = s.to_dict()
        if m.get("kind") in MARKS:
            out[m["kind"]].append(m["publication_id"])
    for s in db.collection("saves").where(filter=fs.FieldFilter("uid", "==", c.uid)).limit(1000).stream():
        r = s.to_dict()
        out["saved"].append(r["publication_id"])
        files[r["publication_id"]] = r.get("files")  # null: every file (saved before files had their own bookmark)
    return {**out, "saved_files": files}


# ---------------------------------------------------------------- passages: discussions and reactions

def comment_count(db, d: dict, step: int, txn) -> None:
    """A comment comes up or goes: its post's number and its passage's follow."""
    txn.update(db.collection("publications").document(d["publication_id"]), _talk(d["passage"], step, d.get("created_at")))
    txn.set(_passage_ref(db, d["publication_id"], d["passage"]), {"discussions": _fs().Increment(step)}, merge=True)


def _passage_ref(db, pid: str, passage: str):
    return db.collection("passages").document(f"{pid}_{hashlib.sha256(passage.encode()).hexdigest()[:16]}")


class DiscussionIn(BaseModel):
    passage: str = Field(pattern=PASSAGE, max_length=40)    # the block id the reader was on, e.g. "p12-b4"
    quote: str = Field(default="", max_length=QUOTE_MAX)    # the passage's own words, shown above the thread
    label: str = Field(default="", max_length=60)           # "Chapter 21" or "Page 12", for Activity
    text: str = Field(min_length=1, max_length=DISCUSSION_MAX)
    reply_to: str | None = Field(default=None, pattern=ID, max_length=40)


@router.post("/publications/{pid}/discussions", status_code=201)
def add_discussion(pid: str, body: DiscussionIn, c: Caller = Depends(full_account)) -> dict:
    db = backend.get().db
    fs = _fs()
    d, p = _open_to_all(db, pid, c)  # anyone whose Home is open (Bru, 22 Dec); it was followers only
    if not p.get("allow_discussions", True):
        raise HTTPException(403, "discussions are off for this publication")
    _file_of(p, file_no(body.passage))
    # The quote and label come from the phone, not from the post, so they are checked like the reader's own words.
    if any(rules.abusive(x) for x in (body.text, body.quote, body.label)):
        raise HTTPException(422, "please keep it kind")
    text = rules.redact(" ".join(body.text.split()))
    parent_uid = None
    if body.reply_to:
        parent = db.collection("discussions").document(body.reply_to).get()
        if not parent.exists or parent.to_dict()["publication_id"] != pid:
            raise HTTPException(404, "message not found")
        parent_uid = parent.to_dict()["uid"]
        if parent_uid in blocks.hidden(db, c.uid):
            raise HTTPException(404, "message not found")
    did = uuid.uuid4().hex[:20]
    dref = db.collection("discussions").document(did)
    pref = db.collection("publications").document(pid)
    sref = _passage_ref(db, pid, body.passage)
    who = _person(db, c.uid)
    now = _now()
    runs_it = _is_admin(d, c.uid)  # publishers answer as often as they need
    counter, limit = _counter_ref(db, c.uid, "comment"), _limit_for(_profile(db, c.uid), "comment")
    data = {"publication_id": pid, "community_id": p["community_id"], "passage": body.passage,
            "quote": rules.redact(body.quote)[:QUOTE_MAX], "label": rules.redact(body.label)[:60], "text": text, "uid": c.uid,
            "name": who["name"], "reply_to": body.reply_to, "reply_to_uid": parent_uid,
            "publisher": runs_it, "status": "visible", "created_at": now}
    # Who hears about it: the person replied to, and whoever runs the community when a reader wrote. Several comments on
    # one post are one line with a number, and one push until it is read.
    n = file_no(body.passage)
    name = p.get("title", "") if n == 0 else (p.get("files") or [])[n - 1].get("name", "")
    runners = [] if runs_it else [u for u in dict.fromkeys([d["owner_uid"], *(d.get("admins") or [])]) if u not in (c.uid, parent_uid)][:20]
    runners = [u for u in runners if c.uid not in blocks.hidden(db, u)]  # they reported the writer: nothing to hear until staff decide
    lines = {u: db.collection("users").document(u).collection("inbox").document(f"c_{pid}") for u in runners}

    quiet = bool(parent_uid) and c.uid in blocks.hidden(db, parent_uid)

    @fs.transactional
    def run(txn):
        if not runs_it:
            took = counter.get(transaction=txn)
        before = {u: ref.get(transaction=txn).to_dict() or {} for u, ref in lines.items()}  # reads come before writes
        if not runs_it:
            _take(txn, counter, took, limit)
        txn.set(dref, data)
        waiting = {u: x.get("count", 0) if not x.get("read", True) else 0 for u, x in before.items()}
        for u, k in waiting.items():
            txn.set(lines[u], {"kind": "new_comment", "community_id": p["community_id"], "publication_id": pid, "passage": body.passage,
                               "title": name, "count": k + 1, "created_at": now, "read": False})
        fresh = [u for u, k in waiting.items() if k == 0]
        if fresh:
            txn.set(db.collection("outbox").document(f"c_{did}"),
                    {"kind": "users", "uids": fresh, "status": "pending", "attempts": 0, "created_at": now,
                     "data": {"type": "new_comment", "inbox_id": f"c_{pid}", "community_id": p["community_id"], "publication_id": pid,
                              "passage": body.passage}})
        if parent_uid and parent_uid != c.uid and not quiet:
            alert(txn, db, [parent_uid], f"cr_{did}", "comment_reply", p["community_id"], name, publication_id=pid, passage=body.passage)
        txn.update(pref, {**_talk(body.passage, 1), "last_activity_at": now})
        txn.set(sref, {"publication_id": pid, "passage": body.passage, "discussions": fs.Increment(1), "updated_at": now,
                       **({"label": data["label"]} if data["label"] else {})}, merge=True)

    run(db.transaction())
    drain_outbox(limit=5)
    return {"discussion": {**_discussion_out(did, data, c.uid, who["username"]), "can_delete": True}}


def _discussion_out(did: str, d: dict, me: str, username: str | None) -> dict:
    return {"id": did, "passage": d["passage"], "quote": d.get("quote", ""), "label": d.get("label", ""),
            "text": d["text"], "name": d.get("name", "Reader"), "username": username, "publisher": bool(d.get("publisher")),
            "mine": d["uid"] == me, "reply_to": d.get("reply_to"), "created_at": _iso(d.get("created_at"))}


@router.get("/publications/{pid}/discussions")
def discussions(pid: str, passage: str | None = Query(default=None, max_length=40), chain: bool = False, c: Caller = Depends(caller)) -> dict:
    """[chain]: also a place for every comment that is gone but was answered, so the answers keep their order: its id, what
    it answered and "deleted", never its words or whose it was. Phones from before 24 Dec don't ask, and never see one."""
    db = backend.get().db
    fs = _fs()
    post_of, _ = _open_to_all(db, pid, c)
    runs = _is_admin(post_of, c.uid) or c.moderator  # who posted looks after the comments (Master, 24 Dec)
    q = db.collection("discussions").where(filter=fs.FieldFilter("publication_id", "==", pid))
    if passage:
        q = q.where(filter=fs.FieldFilter("passage", "==", passage))
    rows = [(s.id, s.to_dict()) for s in q.order_by("created_at").limit(300).stream()]
    gone = {i: d for i, d in rows if d.get("status") != "visible"}
    away = blocks.hidden(db, c.uid)
    rows = [(i, d) for i, d in rows if d.get("status") == "visible" and d["uid"] not in away]
    at = usernames(db, [d["uid"] for _, d in rows])
    items = [{**_discussion_out(i, d, c.uid, at.get(d["uid"])), "can_delete": runs or d["uid"] == c.uid} for i, d in rows]
    return {"items": _with_gone(items, gone) if chain else items}


def _with_gone(items: list[dict], gone: dict[str, dict]) -> list[dict]:
    """[items] with a place for each missing comment above one of them. One erased with its account left nothing behind, so
    its place takes the time of its first answer."""
    have = {x["id"] for x in items}
    places: dict[str, dict] = {}
    for x in items:
        up, at = x["reply_to"], x["created_at"]
        while up and up not in have and up not in places:
            d = gone.get(up) or {}
            at = _iso(d.get("created_at")) or at
            places[up] = {"id": up, "passage": x["passage"], "deleted": True, "reply_to": d.get("reply_to"), "created_at": at,
                          "quote": "", "label": "", "text": "", "name": "", "username": None, "publisher": False, "mine": False, "can_delete": False}
            up = places[up]["reply_to"]
    # A place stands before its answers also when both have the same time.
    return sorted([*places.values(), *items], key=lambda x: (x["created_at"] or "", not x.get("deleted")))


@router.delete("/discussions/{did}")
def delete_discussion(did: str, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    fs = _fs()
    snap = db.collection("discussions").document(did).get()
    if not snap.exists:
        raise HTTPException(404, "message not found")
    d = snap.to_dict()
    community = _community(db, d["community_id"], include_hidden=True)
    if d["uid"] != c.uid and not _is_admin(community, c.uid) and not c.moderator:
        raise HTTPException(404, "message not found")
    if d.get("status") == "visible":
        snap.reference.update({"status": "removed"})
        db.collection("publications").document(d["publication_id"]).update(_talk(d["passage"], -1, d.get("created_at")))
        _passage_ref(db, d["publication_id"], d["passage"]).set({"discussions": fs.Increment(-1)}, merge=True)
    elif d.get("status") == "hidden":  # waiting for staff: it doesn't come back when they decide
        snap.reference.update({"status": "removed"})
    return {"ok": True}


class ReactionIn(BaseModel):
    passage: str = Field(pattern=PASSAGE, max_length=40)
    kind: str = Field(pattern="^(understood|loved|doubt)$")
    label: str = Field(default="", max_length=60)  # sent by older apps; not kept, everyone would see it
    on: bool = True


@router.put("/publications/{pid}/reactions")
def react(pid: str, body: ReactionIn, c: Caller = Depends(full_account)) -> dict:
    """One of each kind per person per passage; on=False takes it back. Counts are kept per passage and per
    publication for the reader's dots and the publisher's Activity."""
    db = backend.get().db
    fs = _fs()
    _open_to_all(db, pid, c)
    rref = db.collection("reactions").document(f"{pid}_{hashlib.sha256(body.passage.encode()).hexdigest()[:16]}_{c.uid}_{body.kind}")
    pref = db.collection("publications").document(pid)
    sref = _passage_ref(db, pid, body.passage)
    counter = _counter_ref(db, c.uid, "reaction")

    @fs.transactional
    def run(txn):
        had = rref.get(transaction=txn).exists
        if body.on == had:
            return
        if body.on:
            _take(txn, counter, counter.get(transaction=txn), REACTIONS_A_DAY)
        step = 1 if body.on else -1
        if body.on:
            txn.set(rref, {"uid": c.uid, "publication_id": pid, "passage": body.passage, "kind": body.kind, "created_at": _now()})
        else:
            txn.delete(rref)
        txn.update(pref, {f"reactions.{body.kind}": fs.Increment(step), "last_activity_at": _now()})
        txn.set(sref, {"publication_id": pid, "passage": body.passage, body.kind: fs.Increment(step), "updated_at": _now()},
                merge=True)

    run(db.transaction())
    return {"kind": body.kind, "on": body.on}


@router.get("/publications/{pid}/passages")
def passages(pid: str, c: Caller = Depends(caller)) -> dict:
    """Per passage: discussions and reactions, plus which ones this reader gave (for the dots beside the text)."""
    db = backend.get().db
    fs = _fs()
    _open_to_all(db, pid, c)
    out = {}
    for s in db.collection("passages").where(filter=fs.FieldFilter("publication_id", "==", pid)).limit(1000).stream():
        d = s.to_dict()
        out[d["passage"]] = {"discussions": max(0, d.get("discussions", 0)), "label": d.get("label", ""),
                             **{k: max(0, d.get(k, 0)) for k in REACTIONS}, "mine": []}
    for s in (db.collection("reactions").where(filter=fs.FieldFilter("publication_id", "==", pid))
              .where(filter=fs.FieldFilter("uid", "==", c.uid)).limit(1000).stream()):
        r = s.to_dict()
        out.setdefault(r["passage"], {"discussions": 0, "label": "", **{k: 0 for k in REACTIONS}, "mine": []})["mine"].append(r["kind"])
    return {"passages": out}


# ---------------------------------------------------------------- activity

@router.get("/me/activity")
def activity(c: Caller = Depends(caller)) -> dict:
    """On my shelf: my communities' publications with their discussions, doubts and reactions, busiest first,
    plus replies to what I wrote. From my communities: the newest publications from communities I follow."""
    db = backend.get().db
    fs = _fs()
    mine = [s.id for s in db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", c.uid)).limit(50).stream()]
    mine += [s.id for s in db.collection("communities").where(filter=fs.FieldFilter("admins", "array_contains", c.uid)).limit(50).stream()]
    shelf = []
    for i in range(0, len(mine), 30):
        q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "in", mine[i:i + 30]))
             .where(filter=fs.FieldFilter("status", "==", "ready")).limit(100))
        for s in q.stream():
            p = s.to_dict()
            busiest = None
            for ps in (db.collection("passages").where(filter=fs.FieldFilter("publication_id", "==", s.id)).limit(200).stream()):
                x = ps.to_dict()
                weight = x.get("discussions", 0) + x.get("doubt", 0)
                if weight and (busiest is None or weight > busiest[0]):
                    busiest = (weight, x)
            item = publication_out(s.id, p)
            item["busiest"] = None if busiest is None else {
                "passage": busiest[1]["passage"], "label": busiest[1].get("label", ""),
                "discussions": busiest[1].get("discussions", 0), "doubts": busiest[1].get("doubt", 0)}
            item["last_activity_at"] = _iso(p.get("last_activity_at"))
            shelf.append(item)
    shelf.sort(key=lambda x: x["last_activity_at"] or "", reverse=True)
    replies = [(s.id, s.to_dict()) for s in db.collection("discussions").where(filter=fs.FieldFilter("reply_to_uid", "==", c.uid))
               .order_by("created_at", direction=fs.Query.DESCENDING).limit(20).stream()]
    from .api import feed
    away = blocks.hidden(db, c.uid)
    replies = [(i, d) for i, d in replies if d.get("status") == "visible" and d["uid"] not in away]
    at = usernames(db, [d["uid"] for _, d in replies])
    return {"shelf": shelf[:30],
            "replies": [{**_discussion_out(i, d, c.uid, at.get(d["uid"])), "publication_id": d["publication_id"]} for i, d in replies],
            "from_communities": feed(before=None, limit=10, c=c)["items"]}


# ---------------------------------------------------------------- erase (delete account)

def erase(db, uid: str) -> None:
    """Called when an account is deleted (erase.py): this person's saves, views, marks, reactions and discussions (removed, counters kept honest)."""
    fs = _fs()
    def bump(ref, patch):  # the publication may already be gone (owner deleting their own communities)
        try:
            ref.update(patch)
        except Exception:  # noqa: BLE001
            pass

    numbers.erase(db, uid)
    db.collection("previews").document(uid).delete()
    for s in db.collection("own_hashtags").where(filter=fs.FieldFilter("uid", "==", uid)).stream():
        s.reference.delete()
    for s in db.collection("saves").where(filter=fs.FieldFilter("uid", "==", uid)).stream():
        r = s.to_dict()
        pref = db.collection("publications").document(r["publication_id"])
        post = pref.get().to_dict() or {}
        each = {f"file_saves.f{i}": fs.Increment(-1) for i in saved_files(r, post)} if post.get("file_saves") else {}
        bump(pref, {"saves": fs.Increment(-1), **each, **numbers.ticked("bookmarks", -1, r.get("created_at"))})
        s.reference.delete()
    opened: dict = {}  # post: when they first opened it
    for s in db.collection("file_views").where(filter=fs.FieldFilter("uid", "==", uid)).stream():
        v = s.to_dict()
        bump(db.collection("publications").document(v["publication_id"]), {f"file_views.{v['file']}": fs.Increment(-1)})
        first = opened.get(v["publication_id"])
        if first is None or v["created_at"] < first:
            opened[v["publication_id"]] = v["created_at"]
        s.reference.delete()
    for pid, at in opened.items():
        ref = db.collection("publications").document(pid)
        if (ref.get().to_dict() or {}).get("opened"):
            bump(ref, {"opened": fs.Increment(-1), **numbers.ticked("opened", -1, at)})
    for s in db.collection("reactions").where(filter=fs.FieldFilter("uid", "==", uid)).stream():
        r = s.to_dict()
        bump(db.collection("publications").document(r["publication_id"]), {f"reactions.{r['kind']}": fs.Increment(-1)})
        _passage_ref(db, r["publication_id"], r["passage"]).set({r["kind"]: fs.Increment(-1)}, merge=True)
        s.reference.delete()
    for s in db.collection("marks").where(filter=fs.FieldFilter("uid", "==", uid)).stream():
        m = s.to_dict()
        if m.get("kind") in MARKS:
            bump(db.collection("publications").document(m["publication_id"]), {
                MARKS[m["kind"]]: fs.Increment(-1), **(numbers.ticked("useful", -1, m.get("created_at")) if m["kind"] == "useful" else {})})
        s.reference.delete()
    for s in db.collection("discussions").where(filter=fs.FieldFilter("uid", "==", uid)).stream():
        d = s.to_dict()
        if d.get("status") == "visible":
            bump(db.collection("publications").document(d["publication_id"]), _talk(d["passage"], -1, d.get("created_at")))
            _passage_ref(db, d["publication_id"], d["passage"]).set({"discussions": fs.Increment(-1)}, merge=True)
        s.reference.delete()
