"""/v1/admin: the admin panel API. Every route names the roles it allows (auth.py); every change is audited.

Errors follow the Communities pattern: 401 sign in (again), 403 not allowed, 404 missing, 409 conflict,
422 invalid. Messages are short and generic; nothing internal is echoed back.
"""

import os
from datetime import datetime, timedelta, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from pydantic import BaseModel, Field

from ..auth import RateLimiter, limiter, require_app
from ..communities import access, audit, backend, backs, brand, config, erase, rules, tagstore, takedown
from ..communities import ticks as tick_store
from ..communities.api import ID, KIND_PATTERN, MAX_FILES, ModerateIn, apply_moderation, all_paths
from ..communities.usage import GA4_ID, GA4_PLATFORMS, GA4_SECRET, PLATFORMS, RETENTION_DAYS
from . import analytics, audience, backs as back_routes, capacity, demo, grants, official, safety, stats, ticks, users
from .auth import MODERATORS, Staff, admin_fresh, admin_only, any_staff, scheduler_job, signed_staff

LIMIT = RateLimiter(per_minute=120, burst=40)  # per client address; staff are few, this only stops runaway loops


def _count_again(request: Request):
    """After any change, the charts count again."""
    yield
    if request.method != "GET":
        stats.forget()


router = APIRouter(prefix="/v1/admin", dependencies=[Depends(require_app), Depends(limiter(LIMIT)), Depends(_count_again)])
router.include_router(official.router)
router.include_router(demo.router)
router.include_router(grants.router)
router.include_router(safety.router)
router.include_router(ticks.router)
router.include_router(capacity.router)
router.include_router(back_routes.router)
router.include_router(stats.router)
PAGE = 50


def _fs():
    from firebase_admin import firestore
    return firestore


def _iso(v):
    if isinstance(v, datetime):
        return v.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")
    return v


def _clean(d: dict, drop: tuple = ()) -> dict:
    return {k: _iso(v) for k, v in d.items() if k not in drop}


def _short(uid: str | None) -> str | None:
    return uid[:8] if uid else None


def _cursor(q, col: str, cursor: str | None):
    if cursor:
        snap = backend.get().db.collection(col).document(cursor).get()
        if snap.exists:
            q = q.start_after(snap)
    return q


# ------------------------------------------------------------------ me

@router.get("/me")
def me(s: Staff = Depends(signed_staff)) -> dict:
    return {"uid": s.uid, "email": s.email, "name": s.name, "role": s.role, "brand": brand.now()}


# ------------------------------------------------------------------ analytics

@router.get("/overview")
def overview(days: int = Query(default=30, ge=7, le=90),
             platform: str = Query(default="all", pattern="^(all|android|ios|windows)$"),
             s: Staff = Depends(any_staff)) -> dict:
    out = analytics.overview(days, platform)
    out["ga4"] = bool(GA4_ID)
    return out


@router.get("/content")
def content(s: Staff = Depends(any_staff)) -> dict:
    """What is in Community right now: totals (real and demo) and the most followed communities."""
    db = backend.get().db
    fs = _fs()

    def count(q) -> int:
        try:
            return int(q.count().get()[0][0].value)
        except Exception:  # noqa: BLE001 - aggregation unavailable (old emulator): count by streaming ids
            return sum(1 for _ in q.select([]).stream())

    pubs = db.collection("publications")
    coms = db.collection("communities")
    up = coms.where(filter=fs.FieldFilter("status", "==", "active"))
    totals = {
        "communities": count(up) - count(up.where(filter=fs.FieldFilter("personal", "==", True))),  # without people's own pages
        "publications": count(pubs.where(filter=fs.FieldFilter("status", "==", "ready"))),
        "follows": count(db.collection("follows")),
        "saves": count(db.collection("saves")),
        "reactions": count(db.collection("reactions")),
        "marks": count(db.collection("marks")),
        "demo_communities": count(coms.where(filter=fs.FieldFilter("demo", "==", True))),
        "demo_publications": count(pubs.where(filter=fs.FieldFilter("demo", "==", True))),
    }
    space = [x for _, d in grants.everyone(db) for x in (d.get("space") or {}).values()]
    totals["space"] = {k: sum(int(x.get(k) or 0) for x in space) for k in ("files", "pages", "words", "pictures", "tables", "topics")}
    top = []
    for snap in coms.order_by("followers", direction=fs.Query.DESCENDING).limit(8).stream():
        d = snap.to_dict() or {}
        top.append({"id": snap.id, "name": d.get("name"), "handle": d.get("handle"), "followers": d.get("followers", 0),
                    "publications": d.get("publications", 0), "verified": bool(d.get("verified")), "demo": bool(d.get("demo"))})
    return {"totals": totals, "top": top}


@router.get("/audience")
def audience_route(days: int = Query(default=30, ge=7, le=90), s: Staff = Depends(any_staff)) -> dict:
    """Accounts, questions per person (as a spread), countries and time in app."""
    return audience.audience(days)


# ------------------------------------------------------------------ moderation

REASONS = ("copyright", "impersonation", "spam", "abuse", "privacy", "other", "intimate", "minor", "underage", "not_upheld")


class ConsoleModerateIn(ModerateIn):
    reason_code: str = Field(default="other", pattern="^(" + "|".join(REASONS) + ")$")
    note: str = Field(default="", max_length=280)


@router.post("/moderation")
def moderate(body: ConsoleModerateIn, s: Staff = Depends(any_staff)) -> dict:
    if body.action == "remove" and not body.note.strip() and body.reason_code == "other":
        raise HTTPException(422, "say why this is removed")
    body.reason = body.reason_code + (f": {body.note.strip()}" if body.note.strip() else "")
    out = apply_moderation(s.uid, s.role, ModerateIn(**body.model_dump(include=set(ModerateIn.model_fields))),
                           via="console")
    db = backend.get().db
    if body.action in ("verify", "unverify"):  # the tick also shows on what the community has already posted
        tick_store.show(db, body.id, body.action == "verify")
    elif body.target in ("community", "publication"):
        db.collection("communities" if body.target == "community" else "publications").document(body.id).update(
            {"hidden_by": _fs().DELETE_FIELD})
    return out


class HideIn(BaseModel):
    target: str = Field(pattern="^(community|publication)$")
    id: str = Field(pattern=ID, max_length=40)
    note: str = Field(default="", max_length=280)


@router.post("/moderation/hide")
def hide(body: HideIn, s: Staff = Depends(any_staff)) -> dict:
    """"Hide for now": nobody sees it while staff look into it. Its reports stay open, so it stays under Waiting until
    somebody decides; "dismiss" there brings it back."""
    db = backend.get().db
    fs = _fs()
    ref = db.collection("communities" if body.target == "community" else "publications").document(body.id)

    @fs.transactional
    def run(txn) -> dict:
        d = ref.get(transaction=txn).to_dict()
        if d is None:
            raise HTTPException(404, "not found")
        if d.get("status") not in ("active", "ready"):
            raise HTTPException(409, "it isn't up")
        group = db.collection("communities").document(d["community_id"]).get(transaction=txn).to_dict() or {} if body.target == "publication" else {}
        txn.update(ref, {"status": "hidden", "hidden_by": "staff"})
        if d.get("hashtags"):
            tagstore.count(db, d["hashtags"], group.get("kind", "other"), -1, batch=txn)
        return d
    before = run(db.transaction())["status"]
    audit.write(db, s.uid, s.role, "moderation.hide", body.target, body.id, body.note.strip(), before=before, after="hidden")
    return {"ok": True, "status": "hidden"}


def _reported_photo(db, uid: str) -> dict:
    """What staff need to judge a reported profile photo: the photo itself and whose it is."""
    from ..communities.pages import _photo
    d = db.collection("users").document(uid).get().to_dict() or {}
    try:
        url = _photo(backend.get(), uid, uid)["url"]
    except HTTPException:
        url = None
    return {"title": d.get("name") or d.get("username"), "community": None, "community_id": None,
            "status": "hidden" if d.get("photo_hidden") else "shown", "verified": False, "kind": None, "mime": None,
            "allow_saving": False, "auto_hidden": d.get("photo_hidden") == "reports", "owner": _short(uid), "owner_uid": uid,
            "owner_name": d.get("name") or "", "owner_username": d.get("username") or "",
            "owner_strikes": int(d.get("strikes", 0)), "photo_url": url}


def _owner(db, uid: str | None) -> dict:
    d = (db.collection("users").document(uid).get().to_dict() or {}) if uid else {}
    return {"owner": _short(uid), "owner_uid": uid, "owner_name": d.get("name") or "", "owner_username": d.get("username") or "",
            "owner_strikes": int(d.get("strikes") or 0)}


NOTHING = {"title": None, "community": None, "community_id": None, "status": None, "verified": False, "kind": None, "mime": None,
           "allow_saving": False, "auto_hidden": False}


def _reported_person(db, uid: str) -> dict:
    who = _owner(db, uid)
    return {**NOTHING, **who, "title": who["owner_name"] or who["owner_username"], "status": "reported"}


def _reported_comment(db, did: str) -> dict:
    """The comment's own words, which staff need to judge it, and the post it stands under."""
    d = db.collection("discussions").document(did).get().to_dict() or {}
    p = (db.collection("publications").document(d["publication_id"]).get().to_dict() or {}) if d else {}
    return {**NOTHING, **_owner(db, d.get("uid")), "title": p.get("title"), "text": d.get("text", ""), "publication_id": d.get("publication_id"),
            "community_id": d.get("community_id"), "status": d.get("status"), "auto_hidden": d.get("status") == "hidden"}


def _reported_item(db, i: str) -> dict:
    for col in ("publications", "communities"):
        d = db.collection(col).document(i).get().to_dict()
        if d is not None:
            break
    d = d or {}
    return {**_owner(db, d.get("owner_uid") or d.get("author_uid")),
            "title": d.get("title") or d.get("name"), "community": d.get("community_name") or d.get("handle"),
            "community_id": d.get("community_id") or (i if d and col == "communities" else None),
            "status": d.get("status"), "verified": bool(d.get("verified")), "kind": d.get("kind"),
            "mime": d.get("mime"), "allow_saving": bool(d.get("allow_saving")),
            "auto_hidden": d.get("status") == "hidden" and d.get("hidden_by") != "staff"}


@router.get("/reports")
def reports(s: Staff = Depends(any_staff)) -> dict:
    """Open reports grouped by item: those with 48 hours first, then the oldest. Reporter identity never leaves the server."""
    db = backend.get().db
    fs = _fs()
    groups: dict[str, dict] = {}
    for snap in db.collection("reports").where(filter=fs.FieldFilter("status", "==", "open")).limit(500).stream():
        r = snap.to_dict() or {}
        g = groups.setdefault(f"{r['target']}:{r['target_id']}", {
            "target": r["target"], "id": r["target_id"], "count": 0, "reasons": {}, "details": [], "urgent": False, "due_at": None,
            "first_at": r["created_at"], "last_at": r["created_at"]})
        g["count"] += 1
        g["reasons"][r["reason"]] = g["reasons"].get(r["reason"], 0) + 1
        if r.get("detail") and len(g["details"]) < 5:
            g["details"].append(r["detail"])
        if r.get("urgent"):
            g["urgent"], g["due_at"] = True, min(filter(None, (g["due_at"], r.get("due_at"))), default=None)
        g["first_at"], g["last_at"] = min(g["first_at"], r["created_at"]), max(g["last_at"], r["created_at"])
    shown = {"photo": _reported_photo, "person": _reported_person, "comment": _reported_comment}
    out = [{**{k: _iso(v) for k, v in g.items()}, **shown.get(g["target"], _reported_item)(db, g["id"])} for g in groups.values()]
    if not s.admin:
        out = [{k: v for k, v in x.items() if k != "owner_uid"} for x in out]
    out.sort(key=lambda x: (not x["urgent"], x["due_at"] or x["first_at"]))
    return {"items": out}


# ------------------------------------------------------------------ requests from people without an account (takedown.py)

@router.get("/removal-requests")
def removal_requests(status: str = Query(default="open", pattern="^(open|removed|refused)$"), s: Staff = Depends(any_staff)) -> dict:
    """The urgent ones first, then the oldest. The writer's address and phone are only on a copyright notice."""
    db = backend.get().db
    rows = [(x.id, x.to_dict() or {}) for x in db.collection("removal_requests").where(
        filter=_fs().FieldFilter("status", "==", status)).limit(200).stream()]
    rows.sort(key=lambda r: (not r[1].get("urgent"), r[1]["created_at"]))
    out = []
    for number, d in rows:
        p = db.collection("publications").document(d["publication_id"]).get().to_dict() if d.get("publication_id") else None
        out.append({"id": number, **{k: _iso(v) for k, v in d.items() if k != "expire_at"}, "post_title": (p or {}).get("title"),
                    "post_status": (p or {}).get("status")})
    return {"items": out}


class RequestDecisionIn(BaseModel):
    decision: str = Field(pattern="^(removed|refused)$")
    note: str = Field(min_length=2, max_length=500)


@router.post("/removal-requests/{number}")
def decide_request(number: str, body: RequestDecisionIn, s: Staff = Depends(any_staff)) -> dict:
    """removed: the post it names is taken down too, if it is still there. The answer to the writer is an email staff send."""
    db = backend.get().db
    try:
        d = takedown.close(db, number, body.decision, body.note.strip(), s.uid)
    except KeyError:
        raise HTTPException(404, "not found")
    except ValueError as e:
        raise HTTPException(409, str(e))
    pid = d.get("publication_id")
    p = (db.collection("publications").document(pid).get().to_dict() or {}) if pid else {}
    if body.decision == "removed" and p.get("status") not in (None, "removed", "withdrawn"):
        reason = {"child": "minor"}.get(d["kind"], d["kind"])
        apply_moderation(s.uid, s.role, ModerateIn(target="publication", id=pid, action="remove", strike=True,
                                                   reason=f"{reason}: request {number}"), via="console")
    elif body.decision == "removed" and p.get("status") == "withdrawn":  # deleted meanwhile: the 24 hours it had left end now
        db.collection("publications").document(pid).update({"withdrawn_at": _fs().DELETE_FIELD})
    audit.write(db, s.uid, s.role, f"request.{body.decision}", "request", number, body.note.strip(), extra={"kind": d["kind"]})
    return {"ok": True}


# ------------------------------------------------------------------ library

_COMMUNITY_FIELDS = ("handle", "name", "description", "status", "verified", "followers", "publications", "reports",
                     "created_at", "removed_at", "removed_reason", "demo")
_PUBLICATION_FIELDS = ("title", "kind", "mime", "size", "status", "community_id", "community_handle", "community_name",
                       "verified", "reports", "allow_saving", "created_at", "published_at", "removed_at",
                       "removed_reason", "purge_after", "purged_at", "document_date", "demo", "saves", "discussions",
                       "useful", "reposts")


@router.get("/library/communities")
def library_communities(status: str | None = Query(default=None, pattern="^(active|hidden|removed)$"),
                        q: str | None = Query(default=None, max_length=60),
                        tick: str | None = Query(default=None, pattern="^(asked|verified)$"),
                        cursor: str | None = Query(default=None, max_length=40),
                        ours: bool = Query(default=False),
                        kind: str | None = Query(default=None, pattern=KIND_PATTERN),
                        s: Staff = Depends(any_staff)) -> dict:
    """ours: only folenzo's own, made in the panel. tick=asked: the owner said who they are and nobody has decided yet. q: the start of any word of the name, or the handle."""
    db = backend.get().db
    fs = _fs()
    query = db.collection("communities")
    if status:
        query = query.where(filter=fs.FieldFilter("status", "==", status))
    if kind:  # only the ones that are up, like the chart (stats.py)
        query = query.where(filter=fs.FieldFilter("kind", "==", kind))
        query = query if status else query.where(filter=fs.FieldFilter("status", "==", "active"))
    query = query.order_by("created_at", direction=fs.Query.DESCENDING)
    asked = {}
    if tick == "asked":
        asked = {x.id for x in db.collection("community_checks").stream() if not (x.to_dict() or {}).get("later_at")}

    def fits(i: str, d: dict) -> bool:
        return not d.get("personal") and (not ours or d.get("owner_uid") == official.OFFICIAL_UID) and (tick != "asked" or (i in asked and not d.get("verified"))) and (tick != "verified" or bool(d.get("verified"))) \
            and (not q or _starts(q, d.get("name"), d.get("handle")))
    rows, more = _page(query, "communities", cursor, fits)
    owners = _names(db, [d.get("owner_uid") for _, d in rows])
    items = [{"id": i, **{k: _iso(d.get(k)) for k in _COMMUNITY_FIELDS}, "kind": d.get("kind", "other"),
              "owner": _short(d.get("owner_uid")), "owner_name": owners.get(d.get("owner_uid"), ""),
              **({"owner_uid": d.get("owner_uid")} if s.admin else {}), "admins": len(d.get("admins") or [])} for i, d in rows]
    # What the owner said about themselves when making it, to check before giving the verified mark.
    refs = [db.collection("community_checks").document(i["id"]) for i in items]
    checks = {x.id: x.to_dict() for x in (db.get_all(refs) if refs else []) if x.exists}
    for i in items:
        i["check"] = {k: checks[i["id"]].get(k, "") for k in ("role", "proof")} if i["id"] in checks else None
    return {"items": items, "next": items[-1]["id"] if more else None}


def _starts(q: str, *texts) -> bool:
    want = " ".join(q.casefold().split()).lstrip("@")
    return any(f" {want}" in f" {(t or '').casefold()}" for t in texts)


def _page(query, col: str, cursor: str | None, fits=None) -> tuple[list[tuple[str, dict]], bool]:
    """One page, newest first. A search reads on until the page is full or SCAN items were looked at."""
    query = _cursor(query, col, cursor)
    if fits is None:
        rows = [(x.id, x.to_dict() or {}) for x in query.limit(PAGE + 1).stream()]
    else:
        rows = []
        for x in query.limit(grants.SCAN).stream():
            if fits(x.id, d := x.to_dict() or {}):
                rows.append((x.id, d))
                if len(rows) > PAGE:
                    break
    return rows[:PAGE], len(rows) > PAGE


def _names(db, uids: list) -> dict[str, str]:
    refs = [db.collection("users").document(u) for u in {u for u in uids if u}]
    return {x.id: (x.to_dict() or {}).get("name") or "" for x in (db.get_all(refs) if refs else []) if x.exists}


@router.post("/library/communities/{cid}/tick-later")
def tick_later(cid: str, s: Staff = Depends(any_staff)) -> dict:
    """"Not now" on a verified mark: it leaves the waiting list. The mark can still be given from the library."""
    db = backend.get().db
    ref = db.collection("community_checks").document(cid)
    if not ref.get().exists:
        raise HTTPException(404, "nobody asked for this one")
    ref.update({"later_at": datetime.now(timezone.utc), "later_by": s.uid})
    audit.write(db, s.uid, s.role, "library.tick_later", "community", cid)
    return {"ok": True}


@router.get("/library/publications")
def library_publications(status: str | None = Query(default=None, pattern="^(draft|waiting|private|ready|hidden|removed|withdrawn|failed)$"),
                         q: str | None = Query(default=None, max_length=60),
                         community_id: str | None = Query(default=None, max_length=40),
                         type: str | None = Query(default=None, pattern=stats.TYPE_PATTERN),
                         hashtag: str | None = Query(default=None, max_length=60),
                         first: str | None = Query(default=None, pattern=stats.DAY_PATTERN),
                         last: str | None = Query(default=None, pattern=stats.DAY_PATTERN),
                         cursor: str | None = Query(default=None, max_length=40),
                         s: Staff = Depends(any_staff)) -> dict:
    """Newest first. type, hashtag, first and last (days, UTC): the same choices as the charts (stats.py); they need a status."""
    if (type or hashtag) and (community_id or status not in stats.STATES):
        raise HTTPException(422, "choose a state, and no community")
    db = backend.get().db
    fs = _fs()
    query = db.collection("publications")
    if community_id:
        query = query.where(filter=fs.FieldFilter("community_id", "==", community_id))
    until = stats._day(last)
    query = stats.narrow(query, type, hashtag, status, stats._day(first), until + timedelta(days=1) if until else None)
    rows, more = _page(query, "publications", cursor,
                       (lambda _, d: _starts(q, d.get("title"), d.get("community_name"))) if q else None)
    authors = _names(db, [d.get("author_uid") for _, d in rows])
    items = [{"id": i, **{k: _iso(d.get(k)) for k in _PUBLICATION_FIELDS}, "author": _short(d.get("author_uid")),
              "author_name": authors.get(d.get("author_uid"), ""), **({"author_uid": d.get("author_uid")} if s.admin else {}),
              # A post with several files is opened as often as its most opened file, so nobody counts twice.
              "opened": max([0, *(d.get("file_views") or {}).values()]), "files": 1 + len(d.get("files") or []),
              "size_all": sum(f.get("size") or 0 for f in [d, *(d.get("files") or [])])}
             for i, d in rows]
    return {"items": items, "next": items[-1]["id"] if more else None}


@router.get("/publications/{pid}/preview")
def preview(pid: str, file: int = Query(default=0, ge=0, le=MAX_FILES - 1), s: Staff = Depends(any_staff)) -> dict:
    """One file of a post through a 10-minute signed link, always as a download (or the text of a text update). Logged
    every time. ?file=N: the Nth extra file; "files" says how many the post has."""
    be = backend.get()
    snap = be.db.collection("publications").document(pid).get()
    if not snap.exists:
        raise HTTPException(404, "not found")
    d = snap.to_dict()
    audit.write(be.db, s.uid, s.role, "publication.preview", "publication", pid)
    if d.get("kind") == "text":
        return {"kind": "text", "title": d.get("title"), "text": d.get("text", "")}
    extra = d.get("files") or []
    if file > len(extra):
        raise HTTPException(404, "this post has no such file")
    f = extra[file - 1] if file else {**d, "name": (d.get("file_name") if d.get("mime") == rules.UNKNOWN else "") or d.get("title") or ""}
    if not f.get("storage_path") or d.get("purged_at") or f"f{file}" in (d.get("files_gone") or {}):
        raise HTTPException(404, "the file is no longer stored")
    return {"kind": "file", "file": file, "files": 1 + len(extra), "title": f.get("name", ""), "mime": f.get("mime"), "size": f.get("size"),
            "url": be.file_url(f["storage_path"], f.get("name", ""), f.get("mime") or ""), "expires_in": backend.SIGNED_URL_MINUTES * 60}


# ------------------------------------------------------------------ users (admins)

@router.get("/users")
def list_users(q: str | None = Query(default=None, min_length=1, max_length=200),
               show: str = Query(default="all", pattern="^(all|community|none|nodetails|off|strikes)$"),
               place: str | None = Query(default=None, max_length=60),
               cursor: str | None = Query(default=None, max_length=128),
               s: Staff = Depends(admin_only)) -> dict:
    """Newest first. q: the start of a name or username, or an exact email or account id (never part of an email).
    show: with Community, without it, details not given, switched off, or with strikes. place: the country they gave."""
    db = backend.get().db
    known, staff = access.groups(db, fresh=True), grants.admins(db)
    rows = grants.everyone(db)
    if q:
        rec = users.find(q.strip()) if "@" in q.strip()[1:] or len(q.strip()) > 20 else None
        rows = [(rec.uid, dict(rows).get(rec.uid, {}))] if rec else [r for r in rows if grants.named(r[1], q)]
    if place:
        rows = [(u, d) for u, d in rows if (d.get("registration") or {}).get("country") == place]
    if show == "strikes":
        struck = {x.id for x in db.collection("users").where(filter=_fs().FieldFilter("strikes", ">", 0)).select([]).stream()}
        rows = [(u, d) for u, d in rows if u in struck]
    if show in ("community", "none"):
        rows = [(u, d) for u, d in rows if (u in staff or access.allowed(d, "community", known)) == (show == "community")]
    elif show == "nodetails":
        rows = [(u, d) for u, d in rows if not (d.get("registration") or {}).get("completed_at")]
    elif show == "off":
        recs = users.records([u for u, _ in rows])
        rows = [(u, d) for u, d in rows if u in recs and recs[u].disabled]
    first = datetime.min.replace(tzinfo=timezone.utc)
    rows.sort(key=lambda r: (r[1].get("created_at") or first, r[0]), reverse=True)
    at = next((i + 1 for i, r in enumerate(rows) if r[0] == cursor), 0) if cursor else 0
    page = rows[at:at + PAGE]
    recs = users.records([u for u, _ in page])
    full = {x.id: x.to_dict() or {} for x in db.get_all([db.collection("users").document(u) for u, _ in page])} if page else {}
    staff_docs = {d.id: d.to_dict() for d in db.get_all([db.collection("staff").document(u) for u, _ in page]) if d.exists} if page else {}
    return {"items": [users.row(recs.get(u), {**full.get(u, {}), "_uid": u}, staff_docs.get(u), known) for u, _ in page],
            "total": len(rows), "next": page[-1][0] if at + PAGE < len(rows) else None}


def _user_or_404(uid: str):
    rec = users.find(uid)
    if rec is None:
        raise HTTPException(404, "no such account")
    return rec


@router.get("/users/{uid}")
def get_user(uid: str, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    fs = _fs()
    rec = _user_or_404(uid)
    prof = db.collection("users").document(uid).get()
    st = db.collection("staff").document(uid).get()
    out = users.row(rec, prof.to_dict() if prof.exists else {}, st.to_dict() if st.exists else None)
    out["communities"] = [{"id": c.id, "handle": (c.to_dict() or {}).get("handle"), "status": (c.to_dict() or {}).get("status")}
                          for c in db.collection("communities").where(
                              filter=fs.FieldFilter("owner_uid", "==", uid)).limit(50).stream() if not (c.to_dict() or {}).get("personal")]
    out["registration"] = users.registration(prof.to_dict() or {})
    out["tick"] = {"on": out["role"] == "admin" or tick_store.has(db, uid), "asked": ticks.asked(uid, db)}
    given = (prof.to_dict() or {}).get("community_access") or {}
    out["community_access"] = {"on": bool(given.get("on")), "by": _short(given.get("by")), "at": _iso(given.get("at"))}
    out["publications"] = sum(1 for _ in db.collection("publications").where(
        filter=fs.FieldFilter("author_uid", "==", uid)).select([]).limit(1000).stream())
    return out


class ReasonIn(BaseModel):
    reason: str = Field(default="", max_length=300)


@router.post("/users/{uid}/reveal-email")
def reveal_email(uid: str, body: ReasonIn, s: Staff = Depends(admin_only)) -> dict:
    if not body.reason.strip():
        raise HTTPException(422, "say why you need the email")
    rec = _user_or_404(uid)
    audit.write(backend.get().db, s.uid, s.role, "user.reveal_email", "user", uid, body.reason)
    return {"email": rec.email}


class AccessIn(BaseModel):
    community: bool
    reason: str = Field(default="", max_length=300)


@router.post("/users/{uid}/access")
def set_access(uid: str, body: AccessIn, s: Staff = Depends(admin_only)) -> dict:
    """Lets a person into Community, or takes it away. It matters while the lock is on."""
    if not body.reason.strip():
        raise HTTPException(422, "say why")
    _user_or_404(uid)
    db = backend.get().db
    before = bool(((db.collection("users").document(uid).get().to_dict() or {}).get("community_access") or {}).get("on"))
    access.set_community(db, uid, body.community, s.uid)
    audit.write(db, s.uid, s.role, "user.access", "user", uid, body.reason, before=before, after=body.community)
    return {"ok": True, "community": body.community}


@router.post("/users/{uid}/disable")
def disable_user(uid: str, body: ReasonIn, s: Staff = Depends(admin_only)) -> dict:
    users.require_target(uid, s.uid)
    if not body.reason.strip():
        raise HTTPException(422, "say why")
    be = backend.get()
    _user_or_404(uid)
    users.close_account(be, uid)
    audit.write(be.db, s.uid, s.role, "user.disable", "user", uid, body.reason, before=False, after=True)
    return {"ok": True, "disabled": True}


@router.post("/users/{uid}/enable")
def enable_user(uid: str, body: ReasonIn, s: Staff = Depends(admin_only)) -> dict:
    users.require_target(uid, s.uid)
    from firebase_admin import auth
    be = backend.get()
    _user_or_404(uid)
    auth.update_user(uid, disabled=False, app=be.app)
    be.db.collection("users").document(uid).set({"posting_paused": []}, merge=True)  # an alarm may have closed it
    audit.write(be.db, s.uid, s.role, "user.enable", "user", uid, body.reason, before=True, after=False)
    return {"ok": True, "disabled": False}


@router.post("/users/{uid}/strikes/reset")
def reset_strikes(uid: str, body: ReasonIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    ref = db.collection("users").document(uid)
    snap = ref.get()
    before = int((snap.to_dict() or {}).get("strikes", 0)) if snap.exists else 0
    ref.set({"strikes": 0}, merge=True)
    audit.write(db, s.uid, s.role, "user.strikes_reset", "user", uid, body.reason, before=before, after=0)
    return {"ok": True, "strikes": 0}


class EraseIn(BaseModel):
    confirm: str = Field(max_length=128)  # the uid again, typed by the admin
    reason: str = Field(default="", max_length=300)


@router.delete("/users/{uid}")
def delete_user(uid: str, body: EraseIn, s: Staff = Depends(admin_fresh)) -> dict:
    users.require_target(uid, s.uid)
    if body.confirm != uid:
        raise HTTPException(422, "type the account id to confirm")
    db = backend.get().db
    st = db.collection("staff").document(uid).get()
    if st.exists and (st.to_dict() or {}).get("active"):
        raise HTTPException(409, "revoke this person's staff role first")
    counts = erase.everything(uid)
    audit.write(db, s.uid, s.role, "user.delete", "user", uid, body.reason, extra=counts)
    return {"ok": True, "deleted": counts}


# ------------------------------------------------------------------ staff (admins)

@router.get("/staff")
def list_staff(s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    items = []
    for snap in db.collection("staff").limit(200).stream():
        d = snap.to_dict() or {}
        items.append({"uid": snap.id, "email": d.get("email"), "role": d.get("role"), "active": bool(d.get("active")),
                      "granted_at": _iso(d.get("granted_at")), "granted_by": _short(d.get("granted_by")),
                      "revoked_at": _iso(d.get("revoked_at"))})
    items.sort(key=lambda x: (not x["active"], x["role"] or "", x["email"] or ""))
    return {"items": items}


class GrantIn(BaseModel):
    email: str = Field(min_length=3, max_length=200)
    role: str = Field(pattern="^(admin|moderator|writer)$")


def set_role(uid: str, role: str | None) -> None:
    """Claims and staff/{uid} together. role None revokes. Keeps any other custom claims."""
    from firebase_admin import auth
    be = backend.get()
    rec = auth.get_user(uid, app=be.app)
    claims = dict(rec.custom_claims or {})
    claims.pop("role", None)
    claims.pop("moderator", None)
    if role:
        claims.update({"role": role, **({"moderator": True} if role in MODERATORS else {})})
    auth.set_custom_user_claims(uid, claims or None, app=be.app)
    if not role:
        auth.revoke_refresh_tokens(uid, app=be.app)


@router.post("/staff")
def grant(body: GrantIn, s: Staff = Depends(admin_fresh)) -> dict:
    rec = users.find(body.email.strip())
    if rec is None:
        raise HTTPException(404, "this person needs to sign in to the app with Google once first")
    if rec.uid == s.uid:
        raise HTTPException(409, "you can't change your own role")
    if "google.com" not in {p.provider_id for p in rec.provider_data} and "google.com" in _providers():
        raise HTTPException(422, "staff need a Google account")
    if not rec.email_verified:  # anyone can write another person's address on their own account
        raise HTTPException(422, "this address isn't confirmed: the person signs in to the app with Google first")
    db = backend.get().db
    ref = db.collection("staff").document(rec.uid)
    snap = ref.get()
    before = (snap.to_dict() or {}).get("role") if snap.exists and (snap.to_dict() or {}).get("active") else None
    if before == "admin" and body.role != "admin":
        _keep_one_admin(db, rec.uid)
    set_role(rec.uid, body.role)
    ref.set({"email": rec.email, "role": body.role, "active": True, "granted_by": s.uid,
             "granted_at": datetime.now(timezone.utc), "revoked_at": None}, merge=True)
    audit.write(db, s.uid, s.role, "staff.grant", "user", rec.uid, before=before, after=body.role)
    return {"ok": True, "uid": rec.uid, "role": body.role}


def _providers():
    from .auth import PROVIDERS
    return PROVIDERS


def _keep_one_admin(db, leaving_uid: str) -> None:
    fs = _fs()
    admins = [d.id for d in db.collection("staff").where(filter=fs.FieldFilter("role", "==", "admin"))
              .where(filter=fs.FieldFilter("active", "==", True)).limit(10).stream()]
    if [a for a in admins if a != leaving_uid] == []:
        raise HTTPException(409, "there has to be at least one admin")


@router.delete("/staff/{uid}")
def revoke(uid: str, s: Staff = Depends(admin_fresh)) -> dict:
    if uid == s.uid:
        raise HTTPException(409, "you can't change your own role")
    db = backend.get().db
    ref = db.collection("staff").document(uid)
    snap = ref.get()
    if not snap.exists or not (snap.to_dict() or {}).get("active"):
        raise HTTPException(404, "not staff")
    before = snap.to_dict().get("role")
    if before == "admin":
        _keep_one_admin(db, uid)
    set_role(uid, None)
    ref.set({"active": False, "revoked_at": datetime.now(timezone.utc), "revoked_by": s.uid}, merge=True)
    audit.write(db, s.uid, s.role, "staff.revoke", "user", uid, before=before, after=None)
    return {"ok": True}


# ------------------------------------------------------------------ settings (admins)

@router.get("/settings")
def get_settings(s: Staff = Depends(any_staff)) -> dict:
    config.invalidate()
    return {"moderation": config.get("moderation"), "switches": config.get("switches"), "home": config.get("home"),
            "motion": config.get("motion"), "files": config.get("files"), "chat": config.get("chat"),
            "access": config.get("access"), "legal": config.get("legal"),
            "backgrounds": config.get("backgrounds"), "backgrounds_first": config.DEFAULTS["backgrounds"],
            "brand": config.get("brand"),
            "bounds": config.BOUNDS, "editable": s.admin,
            "info": {"usage_retention_days": RETENTION_DAYS, "audit_retention_days": audit.RETENTION_DAYS,
                     "removed_hold_days": 30, "ga4_forwarding": bool(GA4_ID and GA4_SECRET),
                     "ga4_platforms": sorted(GA4_PLATFORMS), "platforms": list(PLATFORMS),
                     "appcheck_mode": os.environ.get("SC_APPCHECK_MODE", "enforce")
                     if os.environ.get("SC_APPCHECK_PROJECT_NUMBER") else "off"}}


class SettingsIn(BaseModel):
    moderation: dict | None = None
    switches: dict | None = None
    home: dict | None = None
    motion: dict | None = None
    files: dict | None = None
    chat: dict | None = None
    access: dict | None = None
    legal: dict | None = None
    backgrounds: dict | None = None
    brand: dict | None = None
    reason: str = Field(default="", max_length=300)


@router.put("/settings")
def put_settings(body: SettingsIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    changed = {}
    for name in ("moderation", "switches", "home", "motion", "files", "chat", "access", "legal", "backgrounds", "brand"):
        value = getattr(body, name)
        if value is None:
            continue
        config.invalidate()
        before = config.get(name, db)
        try:
            after = brand.change(before, value) if name == "brand" else config.validate(name, value)
        except ValueError as e:
            raise HTTPException(422, str(e))
        if name == "backgrounds" and any(after[f"{p}_pic"] and not backs.ready(after[f"{p}_pic"]) for p in backs.PLACES):
            raise HTTPException(422, "that background isn't there, upload it again")
        if after != before:
            db.collection("config").document(name).set(after)
            audit.write(db, s.uid, s.role, "settings.update", "config", name, body.reason, before=before, after=after)
            changed[name] = after
    config.invalidate()
    return {"ok": True, "changed": sorted(changed)}


# ------------------------------------------------------------------ hashtags

@router.get("/hashtags")
def admin_hashtags(kind: str = Query(default="all", pattern=KIND_PATTERN.replace("^(", "^(all|")),
                   q: str = Query(default="", max_length=60), show: str = Query(default="all", pattern="^(all|pinned|hidden)$"),
                   s: Staff = Depends(any_staff)) -> dict:
    """Every hashtag with its use count (most used first), the kind of community using it most, and its pin and
    hide switches. [q] finds hashtags that start with the words typed."""
    from ..communities import tagstore
    db = backend.get().db
    fs = _fs()
    col = db.collection("hashtags")
    if show != "all":
        stream = col.where(filter=fs.FieldFilter(show, "==", True)).limit(1000).stream()
    else:
        stream = col.order_by("uses", direction=fs.Query.DESCENDING).limit(1000).stream()
    want = " ".join(q.lower().replace("#", " ").split())
    items = []
    for snap in stream:
        d = snap.to_dict() or {}
        tag = d.get("tag", "")
        k = tagstore.kind_of(d)
        if (kind != "all" and k != kind) or (want and not tag.startswith(want) and not tag.replace(" ", "").startswith(want.replace(" ", ""))):
            continue
        items.append({"id": snap.id, "tag": tag, "uses": max(0, int(d.get("uses", 0))), "kind": k,
                      "kinds": {x: int(v) for x, v in (d.get("kinds") or {}).items() if v},
                      "pinned": bool(d.get("pinned")), "hidden": bool(d.get("hidden")),
                      "last_used": _iso(d.get("last_used"))})
    items.sort(key=lambda x: (-x["uses"], x["tag"]))
    return {"items": items[:500], "total": len(items), "editable": s.admin}


class HashtagIn(BaseModel):
    pinned: bool | None = None
    hidden: bool | None = None
    reason: str = Field(default="", max_length=300)


@router.put("/hashtags/{tag_id}")
def admin_hashtag(tag_id: str, body: HashtagIn, s: Staff = Depends(admin_only)) -> dict:
    """Pin (top of the phone's # list) or hide (never shown, never picked for new uploads) one hashtag."""
    from ..communities import tagstore
    db = backend.get().db
    ref = db.collection("hashtags").document(tag_id[:120])
    snap = ref.get()
    if not snap.exists:
        raise HTTPException(404, "no such hashtag")
    d = snap.to_dict() or {}
    update = {}
    for name in ("pinned", "hidden"):
        value = getattr(body, name)
        if value is not None and bool(d.get(name)) != value:
            update[name] = value
            action = {("pinned", True): "pin", ("pinned", False): "unpin", ("hidden", True): "hide", ("hidden", False): "unhide"}[(name, value)]
            audit.write(db, s.uid, s.role, f"hashtag.{action}", "hashtag", tag_id, body.reason)
    if update:
        ref.update(update)
        tagstore.look_again(db)
    return {"ok": True, "pinned": update.get("pinned", bool(d.get("pinned"))), "hidden": update.get("hidden", bool(d.get("hidden")))}


@router.get("/hashtags/list")
def whole_list(s: Staff = Depends(signed_staff)) -> dict:
    """Every hashtag of the list by group, with or without posts: to search while posting, and to choose a group."""
    from ..communities import hashtags, tagstore
    db = backend.get().db
    gone, new = tagstore.hidden(db), tagstore.added(db)
    return {"groups": [{"name": name, "tags": [t for t in [*tags, *(a for a, g in new.items() if g == name)] if t not in gone]}
                       for name, tags in hashtags.groups() + hashtags.more()]}


@router.get("/hashtags/backlog")
def backlog(show: str = Query(default="open", pattern="^(open|ignored)$"), s: Staff = Depends(any_staff)) -> dict:
    """Words outside the list that posts keep using or people typed as hashtags, the most used first."""
    db = backend.get().db
    found = [(x.id, x.to_dict() or {}) for x in
             db.collection("hashtag_words").order_by("posts", direction=_fs().Query.DESCENDING).limit(1000).stream()]
    items = [{"id": i, "tag": d["tag"], "posts": int(d.get("posts", 0)), "typed": int(d.get("typed", 0)), "last": _iso(d.get("last"))}
             for i, d in found if d.get("state", "open") == show]
    items.sort(key=lambda x: (-x["typed"] - x["posts"], x["tag"]))
    return {"items": items[:500], "total": len(items), "editable": s.admin}


class WordIn(BaseModel):
    group: str | None = Field(default=None, max_length=60)  # put it in the list, in this group
    state: str | None = Field(default=None, pattern="^(open|ignored)$")


@router.put("/hashtags/backlog/{word_id}")
def decide_word(word_id: str, body: WordIn, s: Staff = Depends(admin_only)) -> dict:
    """Adds a word to the list everyone picks from, ignores it, or puts it back in the backlog."""
    from ..communities import hashtags, tagstore
    db = backend.get().db
    ref = db.collection("hashtag_words").document(word_id[:120])
    d = ref.get().to_dict()
    if not d:
        raise HTTPException(404, "no such word")
    if (body.group is None) == (body.state is None):
        raise HTTPException(422, "choose a group, or ignore it")
    tag = db.collection("hashtags").document(tagstore.doc_id(d["tag"]))
    if body.group is not None:
        if body.group not in {name for name, _ in hashtags.groups() + hashtags.more()}:
            raise HTTPException(422, "no such group")
        if hashtags.known(d["tag"], tagstore.added(db)):
            raise HTTPException(409, "it is in the list already")
        tag.set({"tag": d["tag"], "listed_in": body.group, "uses": _fs().Increment(0)}, merge=True)
        ref.update({"state": "added"})
    else:
        if d.get("state") == "added":
            tag.update({"listed_in": _fs().DELETE_FIELD})
        ref.update({"state": body.state})
    action = "add" if body.group is not None else "ignore" if body.state == "ignored" else "reopen"
    audit.write(db, s.uid, s.role, f"hashtag.{action}", "hashtag", word_id, after=body.group)
    tagstore.look_again(db)
    return {"ok": True}


# ------------------------------------------------------------------ audit log

@router.get("/audit")
def audit_log(action: str | None = Query(default=None, max_length=40),
              group: str | None = Query(default=None, pattern="^(app|content|people|staff)$"),
              actor: str | None = Query(default=None, max_length=128),
              cursor: str | None = Query(default=None, max_length=40),
              s: Staff = Depends(any_staff)) -> dict:
    """Admins read everything; moderators read their own entries only."""
    db = backend.get().db
    fs = _fs()
    if not s.admin:
        actor = s.uid
    q = db.collection("admin_audit")
    if actor:
        q = q.where(filter=fs.FieldFilter("actor_uid", "==", actor))
    if action:
        if action not in audit.ACTIONS:
            raise HTTPException(422, "unknown action")
        q = q.where(filter=fs.FieldFilter("action", "==", action))
    elif group:
        q = q.where(filter=fs.FieldFilter("action", "in", list(audit.GROUPS[group])))
    q = _cursor(q.order_by("at", direction=fs.Query.DESCENDING), "admin_audit", cursor).limit(100)
    items = [{"id": snap.id, **_clean(snap.to_dict() or {}, drop=("expire_at",))} for snap in q.stream()]
    for it in items:
        it["actor"] = _short(it.pop("actor_uid", None))
    return {"items": items, "next": items[-1]["id"] if len(items) == 100 else None}


# ------------------------------------------------------------------ scheduled jobs

@router.post("/internal/rollup")
def rollup_job(days: int = Query(default=1, ge=1, le=90), _: None = Depends(scheduler_job)) -> dict:
    """Nightly: recount yesterday (or the last `days` days, for a backfill)."""
    db = backend.get().db
    today = datetime.now(timezone.utc)
    done = [analytics.rollup(f"{today - timedelta(days=i):%Y%m%d}", db) for i in range(1, days + 1)]
    audit.write(db, "scheduler", "system", "job.rollup", "usage_rollup", done[0]["day"], extra={"days": days}, via="job")
    return {"days": done}


@router.post("/internal/purge")
def purge_job(_: None = Depends(scheduler_job)) -> dict:
    """Daily: delete the files of publications removed more than 30 days ago."""
    return {"purged": purge(), "unfinished": purge_unfinished()}


UNFINISHED_DAYS = 7


def purge_unfinished(now: datetime | None = None) -> int:
    """Posts that were started and never published: their uploaded files don't stay in storage unseen."""
    be = backend.get()
    fs = _fs()
    now = now or datetime.now(timezone.utc)
    old = (be.db.collection("publications").where(filter=fs.FieldFilter("status", "==", "draft"))
           .where(filter=fs.FieldFilter("created_at", "<=", now - timedelta(days=UNFINISHED_DAYS)))
           .order_by("created_at", direction=fs.Query.DESCENDING).limit(200))
    n = 0
    for snap in old.stream():
        @fs.transactional
        def close(txn, ref=snap.reference) -> bool:
            cur = ref.get(transaction=txn).to_dict() or {}
            if cur.get("status") != "draft" or cur.get("kept_private"):
                return False  # published a moment ago, or a private post being posted again
            txn.update(ref, {"status": "failed", "purged_at": now})
            return True
        if close(be.db.transaction()):
            for path in all_paths(snap.id, snap.to_dict()):
                be.delete_blob(path)
            n += 1
    if n:
        audit.write(be.db, "scheduler", "system", "job.purge_unfinished", "publication", "", extra={"purged": n}, via="job")
    return n


def purge(now: datetime | None = None) -> int:
    be = backend.get()
    db = be.db
    fs = _fs()
    now = now or datetime.now(timezone.utc)
    n = 0
    q = (db.collection("publications").where(filter=fs.FieldFilter("status", "==", "removed"))
         .where(filter=fs.FieldFilter("purge_after", "<=", now)).limit(200))
    for snap in q.stream():
        d = snap.to_dict() or {}
        if not d.get("purged_at"):
            for path in all_paths(snap.id, d):
                be.delete_blob(path)
        if d.get("evidence") and not db.collection("users").document(d.get("author_uid") or "-").get().exists:
            snap.reference.delete()  # its account went meanwhile; only the year for the authorities had kept it
        else:
            snap.reference.update({"purged_at": now, "purge_after": fs.DELETE_FIELD})
        n += 1
    for snap in db.collection("evidence").where(filter=fs.FieldFilter("purge_after", "<=", now)).limit(200).stream():
        be.delete_blob(snap.to_dict()["path"])
        snap.reference.delete()
        n += 1
    if n:
        audit.write(db, "scheduler", "system", "job.purge", "publication", "", extra={"purged": n}, via="job")
    return n
