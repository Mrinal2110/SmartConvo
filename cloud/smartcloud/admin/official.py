"""folenzo's own content, posted from the admin panel: official communities and what they publish.

Official communities are owned by one shared system account (OFFICIAL_UID), so every Console admin can manage
them, are verified from the start (Discover lists verified communities first), can be any number (Bru, 25 Dec) and skip
the daily limits that keep people's own posting in check. Everything else goes through the same code as the app (communities/api.py):
handle rules, file checks (size, SHA-256, real file type), text extraction and the follower notification.

A writer (Bru, 25 Dec) is someone an admin added only to post: in folenzo's communities, nowhere else. They see and take down
only what they posted themselves, and a file nobody can open waits for a moderator instead of going live.

Admins can also post as themselves (Master, 23 Dec): then it goes on that admin's own page, like a post from their phone,
with the tick admins always have. Which admin posted something as folenzo stands only in the audit log.

Posting a file takes three calls, like the app: create the draft (title, mime, size, sha256), send the bytes (and what a
web page brings along), publish. A text update is created and published in one go, unless it is sent with later=true: then it
waits as a draft for its picture, and goes live with publish. That is how the panel posts many articles at once.
"""

import base64
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urljoin, urlsplit

import httpx
from fastapi import APIRouter, Depends, HTTPException, Query, Request
from fastapi.concurrency import run_in_threadpool
from pydantic import BaseModel, Field

from ..auth import MAX_FILE_BODY, MAX_PICTURE_BODY
from ..communities import audit, backend, brand, ownpage, pdfread, rules, tagstore, ticks
from ..communities import hashtags as tagrules
from ..communities.api import (KIND_PATTERN, MAX_FILES, Caller, CommunityIn, FileIn, ModerateIn, PublicationIn, _iso, apply_moderation, community_out,
                               create_community, create_publication, publication_out, publish, put_supplies, upload_content)
from ..communities.social import put_cover
from .auth import Staff, admin_only, posters, signed_staff

OFFICIAL_UID = "folenzo-official"
SENT_PAGE = 30
router = APIRouter(prefix="/official")


def _fs():
    from firebase_admin import firestore
    return firestore


def _official(s: Staff) -> Caller:
    return Caller(OFFICIAL_UID, anonymous=False, moderator=s.admin, official=True, held=not s.admin)


def _poster(db, cid: str, s: Staff) -> Caller:
    """Who a post in [cid] is by: folenzo for its own communities, the admin for their own page. No other place is open."""
    if s.admin and cid == ownpage.page_id(s.uid):
        return Caller(s.uid, anonymous=False, moderator=True, official=True)
    d = db.collection("communities").document(cid).get().to_dict()
    if not d or d.get("owner_uid") != OFFICIAL_UID or d.get("status") == "removed":
        raise HTTPException(404, "official community not found")
    return _official(s)


def _draft_by(db, pid: str, s: Staff) -> Caller:
    p = db.collection("publications").document(pid).get().to_dict()
    if not p or not (s.admin or _posted_by(db, pid, s.uid)):
        raise HTTPException(404, "publication not found")
    return _poster(db, p["community_id"], s)


STARTED = "official.publication_create"


def _posted_by(db, pid: str, uid: str) -> bool:
    """Who posted something as folenzo stands only in the audit log, so that is where to look."""
    fs = _fs()
    q = db.collection("admin_audit").where(filter=fs.FieldFilter("target_id", "==", pid)).where(
        filter=fs.FieldFilter("actor_uid", "==", uid)).where(filter=fs.FieldFilter("action", "==", STARTED))
    return any(True for _ in q.limit(1).stream())


@router.get("")
def list_official(s: Staff = Depends(signed_staff)) -> dict:
    db = backend.get().db
    fs = _fs()
    items = []
    for snap in db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", OFFICIAL_UID)).stream():
        d = snap.to_dict() or {}
        if d.get("status") != "removed":
            items.append(community_out(snap.id, d))
    items.sort(key=lambda c: c["name"].casefold())
    return {"items": items, "me": _me(db, s) if s.admin else None}


def _me(db, s: Staff) -> dict:
    me = db.collection("users").document(s.uid).get().to_dict() or {}
    return {"name": ownpage.shown_name(me), "username": me.get("username") or ""}


@router.get("/publications")
def list_sent(cursor: str | None = Query(default=None, pattern="^[A-Za-z0-9_-]{1,40}$"), s: Staff = Depends(signed_staff)) -> dict:
    """What was posted from the panel, newest first, whichever community or admin's page it is in. A writer gets their own."""
    db = backend.get().db
    fs = _fs()
    if s.role == "writer":
        return _sent_by(db, s.uid, cursor)
    q = db.collection("publications").where(filter=fs.FieldFilter("from_console", "==", True)).order_by(
        "created_at", direction=fs.Query.DESCENDING)
    if cursor and (at := db.collection("publications").document(cursor).get()).exists:
        q = q.start_after(at)
    rows = list(q.limit(SENT_PAGE + 1).stream())
    items = [{**publication_out(p.id, d := p.to_dict()), "created_at": _iso(d.get("created_at"))} for p in rows[:SENT_PAGE]]
    return {"items": items, "next": items[-1]["id"] if len(rows) > SENT_PAGE else None}


def _sent_by(db, uid: str, cursor: str | None) -> dict:
    """The same page for one person, out of the audit log. next: the log entry to go on after."""
    fs = _fs()
    log = db.collection("admin_audit")
    q = log.where(filter=fs.FieldFilter("actor_uid", "==", uid)).where(
        filter=fs.FieldFilter("action", "==", STARTED)).order_by("at", direction=fs.Query.DESCENDING)
    if cursor and (at := log.document(cursor).get()).exists and at.get("actor_uid") == uid:
        q = q.start_after(at)
    rows = list(q.limit(SENT_PAGE + 1).stream())
    refs = [db.collection("publications").document(r.get("target_id")) for r in rows[:SENT_PAGE]]
    found = {p.id: p.to_dict() for p in (db.get_all(refs) if refs else []) if p.exists}
    items = [{**publication_out(r.id, d), "created_at": _iso(d.get("created_at"))} for r in refs if (d := found.get(r.id))]
    return {"items": items, "next": rows[SENT_PAGE - 1].id if len(rows) > SENT_PAGE else None}


@router.delete("/publications/{pid}")
def take_down(pid: str, s: Staff = Depends(posters)) -> dict:
    """What a writer posted, off every phone. As with any removal, an admin can put it back for 30 days."""
    db = backend.get().db
    _draft_by(db, pid, s)
    p = db.collection("publications").document(pid).get().to_dict()
    if p["status"] == "removed":
        return {"ok": True}
    if p["status"] == "waiting" or p.get("hidden_by_alarm"):
        raise HTTPException(409, "staff are looking at this post")
    apply_moderation(s.uid, s.role, ModerateIn(target="publication", id=pid, action="remove", reason="other: taken down by who posted it"), via="console")
    return {"ok": True}


class OfficialCommunityIn(BaseModel):
    handle: str = Field(default="", max_length=31)  # empty: made from the name, as in the app
    name: str = Field(min_length=2, max_length=80)
    description: str = Field(default="", max_length=500)
    kind: str = Field(default="other", pattern=KIND_PATTERN)


@router.post("/communities", status_code=201)
def new_community(body: OfficialCommunityIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    out = create_community(CommunityIn(**body.model_dump()), _official(s))
    cid = out["community"]["id"]
    db.collection("communities").document(cid).update({"verified": True, "official": True})
    audit.write(db, s.uid, s.role, "official.community_create", "community", cid, after=out["community"]["handle"])
    d = db.collection("communities").document(cid).get().to_dict()
    return {"community": community_out(cid, d)}


class OfficialPostIn(BaseModel):
    title: str = Field(min_length=2, max_length=140)
    kind: str = Field(pattern="^(file|text)$")
    file_name: str = Field(default="", max_length=200)
    hashtags: list[str] = Field(default_factory=list, max_length=tagrules.PICKED)
    files: list[FileIn] = Field(default_factory=list, max_length=MAX_FILES - 1)
    text: str | None = Field(default=None, max_length=rules.MAX_TEXT_UPDATE)
    mime: str | None = Field(default=None, max_length=100)
    size: int | None = Field(default=None, ge=1)
    sha256: str | None = Field(default=None, pattern="^[0-9a-f]{64}$")
    category: str = Field(default="other", pattern="^(book|notes|notice|form|other)$")
    description: str = Field(default="", max_length=600)
    allow_saving: bool = True
    allow_discussions: bool = True
    notify: bool = True
    # The same id again within 7 days gives back the same post, so a try after a lost connection never posts twice.
    request_id: str | None = Field(default=None, max_length=64)
    later: bool = False  # a text update that waits for its picture


@router.post("/communities/{cid}/publications", status_code=201)
def new_post(cid: str, body: OfficialPostIn, s: Staff = Depends(posters)) -> dict:
    return _start(cid, body, s)


@router.post("/me/publications", status_code=201)
def new_post_as_me(body: OfficialPostIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    if not (db.collection("users").document(s.uid).get().to_dict() or {}).get("username"):
        raise HTTPException(409, "sign in to the app once and choose a username first")
    if not ticks.has(db, s.uid):
        ticks.give(db, s.uid)
    return _start(ownpage.page_id(s.uid), body, s)


def _start(cid: str, body: OfficialPostIn, s: Staff) -> dict:
    db = backend.get().db
    who = _poster(db, cid, s)
    draft = create_publication(cid, PublicationIn(**body.model_dump(exclude={"later"}), rights_confirmed=True), who)
    pid = draft["publication"]["id"]
    ref = db.collection("publications").document(pid)
    if not (ref.get().to_dict() or {}).get("from_console"):  # not when it is the same request again
        audit.write(db, s.uid, s.role, STARTED, "publication", pid)
        ref.update({"from_console": True, "content_tags": True})
    if body.kind == "text" and not body.later:
        return _publish(db, pid, who, s)
    return {"publication": draft["publication"]}


@router.put("/publications/{pid}/content", max_body_size=MAX_FILE_BODY)
async def put_content(pid: str, request: Request, file: int = Query(default=0, ge=0, le=MAX_FILES - 1),
                      s: Staff = Depends(posters)) -> dict:
    return await upload_content(pid, request, file, _draft_by(backend.get().db, pid, s))


@router.put("/publications/{pid}/supplies", max_body_size=MAX_FILE_BODY)
async def put_tools(pid: str, request: Request, file: int = Query(default=0, ge=0, le=MAX_FILES - 1),
                    s: Staff = Depends(posters)) -> dict:
    """What a code pin names from the internet, fetched once in the console, as the app does it on a phone."""
    return await put_supplies(pid, request, file, _draft_by(backend.get().db, pid, s))


@router.put("/publications/{pid}/cover", max_body_size=MAX_PICTURE_BODY)
async def put_picture(pid: str, request: Request, s: Staff = Depends(posters)) -> dict:
    """The picture behind an article's title, as the app sends it."""
    return await put_cover(pid, request, _draft_by(backend.get().db, pid, s))


@router.post("/publications/{pid}/publish")
def publish_post(pid: str, s: Staff = Depends(posters)) -> dict:
    db = backend.get().db
    return _publish(db, pid, _draft_by(db, pid, s), s)


def _publish(db, pid: str, who: Caller, s: Staff) -> dict:
    out = publish(pid, who)
    audit.write(db, s.uid, s.role, "official.publish", "publication", pid)
    return out


@router.post("/hashtags", max_body_size=MAX_FILE_BODY)
async def suggest(request: Request, mime: str = Query(max_length=100), article: bool = Query(default=False), title: str = Query(default="", max_length=140),
                  description: str = Query(default="", max_length=600), s: Staff = Depends(posters)) -> dict:
    """Up to seven hashtags for what is being posted, picked from its own content (the body: the article, the file or the
    code) with the title and description helping. The panel puts them in, and staff take out what doesn't fit."""
    return await run_in_threadpool(_suggest, await request.body(), mime, "article" if article else rules.MIME.get(mime, ""), title, description)


def _suggest(data: bytes, mime: str, kind: str, title: str, description: str) -> dict:
    try:
        text = (rules.said_in_code(data.decode("utf-8", "ignore"), rules.MIME[mime]) if mime in tagrules.CODE_MIME
                else "\n".join(str(b.get("text", "")) for b in rules.extract_blocks(data, mime, lines=True)) if data else "")
    except pdfread.Busy:
        raise HTTPException(503, f"{brand.name()} is busy reading other files, try again in a minute")
    except Exception:  # noqa: BLE001 - damaged, or locked with a password: the title still says something
        text = ""
    db = backend.get().db
    return {"items": tagrules.for_new(title, description, text, kind, tagstore.hidden(db), tagstore.added(db))}


# Where the libraries, styles and fonts of a code pin may be fetched from. Exact names, never anything else a page names.
BRING_FROM = {"cdn.jsdelivr.net", "unpkg.com", "esm.sh", "cdnjs.cloudflare.com", "cdn.tailwindcss.com", "fonts.googleapis.com",
              "fonts.gstatic.com"}
BRING_MOST = 12 * 1024 * 1024  # what the app lets a page bring along
BROWSER = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"


def _allowed(address: str) -> bool:
    u = urlsplit(address)
    return u.scheme == "https" and u.netloc.lower() in BRING_FROM


def _bring(client: httpx.Client, address: str) -> dict | None:
    """One file from those sites, also after a site sends us on. None when it isn't there or is too big."""
    at = address
    try:
        for _ in range(6):
            if not _allowed(at):
                return None
            with client.stream("GET", at) as r:
                if r.is_redirect:
                    at = urljoin(at, r.headers.get("location", ""))
                    continue
                if r.status_code != 200:
                    return None
                data = bytearray()
                for part in r.iter_bytes():
                    data += part
                    if len(data) > BRING_MOST:
                        return None
                kind = r.headers.get("content-type", "application/octet-stream").split(";")[0].strip().lower()
                return {"address": address, "from": at, "type": kind, "data": bytes(data)}
    except (httpx.HTTPError, httpx.InvalidURL, ValueError):
        pass
    return None


class BringIn(BaseModel):
    addresses: list[str] = Field(min_length=1, max_length=40)


@router.post("/bring")
def bring(body: BringIn, s: Staff = Depends(posters)) -> dict:
    """The libraries and fonts a code pin names, so they can be posted along with it and readers' phones never go there.
    What can't be had is left out of the answer."""
    with httpx.Client(timeout=10, follow_redirects=False, headers={"User-Agent": BROWSER}) as client, ThreadPoolExecutor(6) as pool:
        got = [g for g in pool.map(lambda a: _bring(client, a), body.addresses) if g]
    out, room = [], BRING_MOST
    for g in got:
        if len(g["data"]) <= room:
            room -= len(g["data"])
            out.append({**g, "data": base64.b64encode(g["data"]).decode()})
    return {"items": out}
