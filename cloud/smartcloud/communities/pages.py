"""Community pages and own numbers (round 3, Bru 21 Dec): a community's poster, its settings (what readers may do
with its documents, the promise about rights), the numbers in its header, its doubts, questions about the community
itself, and the owner's own analytics.

Words used here:
  doubt     a reader's message on a passage of a document (a "discussion" that starts a thread). Public.
  question  a reader's question about the community, not about one document. Public, answered by its admins.
  note      the older private question to a publisher (api.create_note). Never shown or counted on these pages.

Everything is deleted with the account or the community (api.delete_me calls erase() and erase_community()).
"""

import struct
import uuid
from datetime import timedelta
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field

from ..auth import MAX_PICTURE_BODY, require_app
from . import backend, rules
from .api import (OFFICIAL_LIMIT, Caller, _community, _counter_ref, _fs, _is_admin, _iso, _limit_for, _now, _profile, _take, caller,
                  community_out, alert, drain_outbox, full_account)
from .people import _uid_for
from .social import COVER_MAX, COVER_MIME, _person, file_no

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

# Read caps for the numbers. They are worked out when the page opens; past these sizes they need stored counters.
DOCS_MAX = 500
ROWS_MAX = 5000
LIST_MAX = 100


# ---------------------------------------------------------------- poster

def poster_path(cid: str) -> str:
    return f"communities/{cid}/poster"


def image_size(data: bytes) -> tuple[int, int] | None:
    """Width and height read from a JPEG, PNG or WebP's own header; None when it isn't a readable image."""
    try:
        if data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR":
            w, h = struct.unpack(">II", data[16:24])
        elif data[:4] == b"RIFF" and data[8:12] == b"WEBP":
            kind = data[12:16]
            if kind == b"VP8X" and len(data) >= 30:
                w, h = int.from_bytes(data[24:27], "little") + 1, int.from_bytes(data[27:30], "little") + 1
            elif kind == b"VP8L" and len(data) >= 25 and data[20] == 0x2F:
                bits = int.from_bytes(data[21:25], "little")
                w, h = (bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1
            elif kind == b"VP8 " and data[23:26] == b"\x9d\x01\x2a":
                w, h = (x & 0x3FFF for x in struct.unpack("<HH", data[26:30]))
            else:
                return None
        elif data[:2] == b"\xff\xd8":
            i = 2
            while True:
                while data[i] == 0xFF and data[i + 1] == 0xFF:  # fill bytes
                    i += 1
                if data[i] != 0xFF:
                    return None
                marker = data[i + 1]
                if 0xC0 <= marker <= 0xCF and marker not in (0xC4, 0xC8, 0xCC):  # start of frame
                    h, w = struct.unpack(">HH", data[i + 5:i + 9])
                    break
                i += 2 + struct.unpack(">H", data[i + 2:i + 4])[0]
        else:
            return None
    except (IndexError, struct.error):
        return None
    return (w, h) if w and h else None


def _own(db, cid: str, c: Caller) -> dict:
    d = _community(db, cid)
    if not _is_admin(d, c.uid):
        raise HTTPException(403, "only this community's owner or admins can do this")
    return d


@router.put("/communities/{cid}/poster", max_body_size=MAX_PICTURE_BODY)
async def put_poster(cid: str, request: Request, c: Caller = Depends(full_account)) -> dict:
    """The community's own picture (JPEG, PNG or WebP, up to 1.5 MB), any shape. Its width divided by its height is
    kept, so the phone can lay the page out before the picture arrives: above 1.15 it goes across the top, otherwise
    the name sits to its right. The phone sends the picture already turned upright (camera rotation applied)."""
    be = backend.get()
    _own(be.db, cid, c)
    mime = (request.headers.get("content-type") or "").split(";")[0].strip()
    data = await request.body()
    if mime not in COVER_MIME or not data or len(data) > COVER_MAX:
        raise HTTPException(422, "a poster is a JPEG, PNG or WebP image up to 1.5 MB")
    size = image_size(data)
    if size is None:
        raise HTTPException(422, "that file isn't an image")
    ratio = round(size[0] / size[1], 3)
    be.write_blob(poster_path(cid), data, mime)
    now = _now()
    be.db.collection("communities").document(cid).update({"poster_at": now, "poster_mime": mime, "poster_ratio": ratio})
    return {"poster_at": _iso(now), "poster_ratio": ratio}


@router.get("/communities/{cid}/poster")
def get_poster(cid: str, c: Caller = Depends(caller)) -> dict:
    be = backend.get()
    d = _community(be.db, cid)
    if not d.get("poster_at"):
        raise HTTPException(404, "no poster")
    return {"url": be.download_url(poster_path(cid)), "mime": d.get("poster_mime"), "poster_at": _iso(d["poster_at"]),
            "expires_in": backend.SIGNED_URL_MINUTES * 60}


@router.delete("/communities/{cid}/poster")
def drop_poster(cid: str, c: Caller = Depends(full_account)) -> dict:
    be = backend.get()
    _own(be.db, cid, c)
    be.db.collection("communities").document(cid).update({"poster_at": None, "poster_mime": None, "poster_ratio": None})
    be.delete_blob(poster_path(cid))
    return {"poster_at": None}


# ---------------------------------------------------------------- profile photo

def photo_path(uid: str) -> str:
    return f"people/{uid}/photo"


def _photo(be, uid: str, viewer: str | None = None) -> dict:
    """The photo a person added in dore. Without one there is none: the Google account's photo is never used or shown
    (Bru, 22 Dec). A photo hidden by reports or by staff is shown to its owner only."""
    d = be.db.collection("users").document(uid).get().to_dict() or {}
    if not d.get("photo_at") or (d.get("photo_hidden") and viewer != uid):
        raise HTTPException(404, "no photo")
    return {"url": be.download_url(photo_path(uid)), "photo_at": _iso(d["photo_at"]),
            "expires_in": backend.SIGNED_URL_MINUTES * 60}


@router.put("/me/photo", max_body_size=MAX_PICTURE_BODY)
async def put_photo(request: Request, c: Caller = Depends(full_account)) -> dict:
    """The person's own photo (JPEG, PNG or WebP, up to 1.5 MB), any shape. The phone turns it upright and removes
    its place and camera details before sending it."""
    be = backend.get()
    mime = (request.headers.get("content-type") or "").split(";")[0].strip()
    data = await request.body()
    if mime not in COVER_MIME or not data or len(data) > COVER_MAX:
        raise HTTPException(422, "a photo is a JPEG, PNG or WebP image up to 1.5 MB")
    if image_size(data) is None:
        raise HTTPException(422, "that file isn't an image")
    # Makes the account's record first, with its real age, if this is its first call.
    hidden = _profile(be.db, c.uid).get("photo_hidden")
    be.write_blob(photo_path(c.uid), data, mime)
    be.db.collection("users").document(c.uid).set(
        {"photo_at": _now(), **({"photo_hidden": None} if hidden == "staff" else {})}, merge=True)
    # After staff took one down, a new photo is shown again. While reports wait for staff, a new one stays hidden too.
    return _photo(be, c.uid, c.uid)


@router.get("/me/photo")
def my_photo(c: Caller = Depends(caller)) -> dict:
    return _photo(backend.get(), c.uid, c.uid)


@router.delete("/me/photo")
def drop_photo(c: Caller = Depends(full_account)) -> dict:
    """Back to no photo."""
    be = backend.get()
    _profile(be.db, c.uid)
    be.db.collection("users").document(c.uid).set({"photo_at": None}, merge=True)
    be.delete_blob(photo_path(c.uid))
    return {"photo_at": None}


@router.get("/people/{username}/photo")
def person_photo(username: str, c: Caller = Depends(caller)) -> dict:
    be = backend.get()
    return _photo(be, _uid_for(be.db, username), c.uid)


# ---------------------------------------------------------------- settings

class SettingsIn(BaseModel):
    description: str | None = Field(default=None, max_length=500)
    allow_ask: bool | None = None
    allow_saving: bool | None = None
    rights_confirmed: bool | None = None


@router.post("/communities/{cid}/settings")
def settings(cid: str, body: SettingsIn, c: Caller = Depends(full_account)) -> dict:
    """Only the fields sent change. Access applies to new posts; posts already up keep theirs. A community made
    before the promise existed confirms it here once, then its posts need only a description and files."""
    db = backend.get().db
    d = _own(db, cid, c)
    patch: dict = {}
    if body.description is not None:
        if rules.abusive(body.description):
            raise HTTPException(422, "choose different words")
        patch["description"] = " ".join(body.description.split())
    if body.allow_ask is not None:
        patch["allow_ask"] = body.allow_ask
    if body.allow_saving is not None:
        patch["allow_saving"] = body.allow_saving
    if body.rights_confirmed:
        patch.update(rights_confirmed_at=_now(), rights_confirmed_by=c.uid)
    if patch:
        db.collection("communities").document(cid).update(patch)
    return {"community": community_out(cid, {**d, **patch})}


# ---------------------------------------------------------------- doubts and numbers

def _in(db, collection: str, field: str, ids: list[str], limit: int, **equals):
    """Rows whose [field] is one of [ids] (Firestore takes 30 at a time) and that match [equals]."""
    fs = _fs()
    for i in range(0, len(ids), 30):
        q = db.collection(collection).where(filter=fs.FieldFilter(field, "in", ids[i:i + 30]))
        for k, v in equals.items():
            q = q.where(filter=fs.FieldFilter(k, "==", v))
        for s in q.limit(limit).stream():
            yield s.id, s.to_dict()


def _file_title(p: dict, passage: str) -> str:
    """The name of the file a passage is in."""
    n, extra = file_no(passage), p.get("files") or []
    return extra[n - 1].get("name", "") if 0 < n <= len(extra) else p.get("title", "")


def _documents(db, cids: list[str]) -> dict[str, dict]:
    return dict(_in(db, "publications", "community_id", cids, DOCS_MAX, status="ready"))


def _doubts(db, cids: list[str], docs: dict[str, dict]) -> list[dict]:
    """Readers' doubts on documents that are still up, newest first, each with the publisher's first reply."""
    rows = [(i, d) for i, d in _in(db, "discussions", "community_id", cids, ROWS_MAX)
            if d.get("status") == "visible" and d["publication_id"] in docs]
    answers: dict[str, dict] = {}
    for _, d in sorted(rows, key=lambda r: r[1]["created_at"]):
        if d.get("publisher") and d.get("reply_to"):
            answers.setdefault(d["reply_to"], d)
    out = [{"id": i, "row": d, "answer": answers.get(i)} for i, d in rows
           if not d.get("reply_to") and not d.get("publisher")]
    out.sort(key=lambda x: x["row"]["created_at"], reverse=True)
    return out


def header_numbers(db, cid: str, d: dict) -> dict:
    """The four numbers at the top of a community: documents, followers, found useful, doubts."""
    docs = _documents(db, [cid])
    return {"documents": len(docs), "followers": max(0, d.get("followers", 0)),
            "useful": sum(max(0, p.get("useful", 0)) for p in docs.values()),
            "doubts": len(_doubts(db, [cid], docs))}


@router.get("/communities/{cid}/stats")
def community_stats(cid: str, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    return header_numbers(db, cid, _community(db, cid))


@router.get("/communities/{cid}/doubts")
def community_doubts(cid: str, c: Caller = Depends(caller)) -> dict:
    """The Doubts tab: what readers asked on this community's documents, and whether the publisher answered."""
    db = backend.get().db
    _community(db, cid)
    docs = _documents(db, [cid])
    return _doubt_list(_doubts(db, [cid], docs), docs, c)


def _doubt_list(rows: list[dict], docs: dict[str, dict], c: Caller) -> dict:
    items = [{"id": x["id"], "community_id": x["row"]["community_id"], "publication_id": x["row"]["publication_id"],
              "title": _file_title(docs[x["row"]["publication_id"]], x["row"]["passage"]), "passage": x["row"]["passage"],
              "label": x["row"].get("label", ""), "text": x["row"]["text"], "name": x["row"].get("name", "Reader"),
              "mine": x["row"]["uid"] == c.uid, "created_at": _iso(x["row"]["created_at"]),
              "answer": x["answer"]["text"] if x["answer"] else None} for x in rows[:LIST_MAX]]
    return {"items": items, "total": len(rows), "answered": sum(1 for x in rows if x["answer"])}


@router.get("/me/doubts")
def my_doubts(c: Caller = Depends(caller)) -> dict:
    """On your own profile: what readers asked on the documents of every community you run, waiting ones first."""
    db = backend.get().db
    cids = list(_run_by(db, c.uid))
    docs = _documents(db, cids)
    rows = _doubts(db, cids, docs)
    return _doubt_list(sorted(rows, key=lambda x: x["answer"] is not None), docs, c)


# ---------------------------------------------------------------- questions about the community

class QuestionIn(BaseModel):
    text: str = Field(min_length=3, max_length=600)


class AnswerIn(BaseModel):
    text: str = Field(min_length=1, max_length=2000)


def _question_out(qid: str, q: dict, me: str) -> dict:
    return {"id": qid, "text": q["text"], "name": q.get("name", "Reader"), "mine": q["uid"] == me,
            "created_at": _iso(q.get("created_at")), "answer": q.get("answer"), "answered_at": _iso(q.get("answered_at"))}


@router.get("/communities/{cid}/questions")
def community_questions(cid: str, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    _community(db, cid)
    rows = sorted(_in(db, "community_questions", "community_id", [cid], ROWS_MAX),
                  key=lambda r: r[1]["created_at"], reverse=True)
    return {"items": [_question_out(i, q, c.uid) for i, q in rows[:LIST_MAX]], "total": len(rows),
            "waiting": sum(1 for _, q in rows if not q.get("answer"))}


@router.post("/communities/{cid}/questions", status_code=201)
def ask_community(cid: str, body: QuestionIn, c: Caller = Depends(full_account)) -> dict:
    """Anyone signed in may ask before following. Personal details are removed; shares the daily limit for notes."""
    db = backend.get().db
    fs = _fs()
    d = _community(db, cid)
    if rules.abusive(body.text):
        raise HTTPException(422, "please keep it kind")
    limit = _limit_for(_profile(db, c.uid), "note")
    counter = _counter_ref(db, c.uid, "note")
    qid = uuid.uuid4().hex[:20]
    data = {"community_id": cid, "uid": c.uid, "name": _person(db, c.uid)["name"], "text": rules.redact(body.text),
            "answer": None, "created_at": _now()}

    @fs.transactional
    def run(txn):
        _take(txn, counter, counter.get(transaction=txn), limit)
        txn.set(db.collection("community_questions").document(qid), data)
        runs_it = [u for u in dict.fromkeys([d["owner_uid"], *(d.get("admins") or [])]) if u != c.uid]
        if runs_it:
            alert(txn, db, runs_it, f"q_{qid}", "new_question", cid, d["name"])

    run(db.transaction())
    drain_outbox(limit=5)
    return {"question": _question_out(qid, data, c.uid)}


def _question(db, qid: str) -> tuple:
    snap = db.collection("community_questions").document(qid[:40]).get()
    if not snap.exists:
        raise HTTPException(404, "question not found")
    q = snap.to_dict()
    return snap.reference, q, _community(db, q["community_id"], include_hidden=True)


@router.post("/questions/{qid}/answer")
def answer_question(qid: str, body: AnswerIn, c: Caller = Depends(full_account)) -> dict:
    """The community's owner or an admin answers; sending again replaces the answer."""
    db = backend.get().db
    ref, q, d = _question(db, qid)
    if not _is_admin(d, c.uid):
        raise HTTPException(403, "only this community's owner or admins can answer")
    if rules.abusive(body.text):
        raise HTTPException(422, "please keep it kind")
    patch = {"answer": body.text.strip(), "answered_at": _now(), "answered_by": c.uid}
    batch = db.batch()
    batch.update(ref, patch)
    if not q.get("answer") and q["uid"] != c.uid:  # the first answer tells the person who asked; an edit doesn't
        alert(batch, db, [q["uid"]], f"a_{qid}", "question_answer", q["community_id"], d["name"])
    batch.commit()
    drain_outbox(limit=5)
    return {"question": _question_out(qid, {**q, **patch}, c.uid)}


@router.delete("/questions/{qid}")
def delete_question(qid: str, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    ref, q, d = _question(db, qid)
    if q["uid"] != c.uid and not _is_admin(d, c.uid) and not c.moderator:
        raise HTTPException(404, "question not found")
    ref.delete()
    return {"ok": True}


# ---------------------------------------------------------------- own profile

def profile_numbers(db, c: Caller, cids: list[str]) -> dict:
    """For the top of your own profile: files you have up, how many found them useful, how many posts are left today,
    and when you joined."""
    me = _profile(db, c.uid)
    limit = OFFICIAL_LIMIT if c.official else _limit_for(me, "publication")
    used = (_counter_ref(db, c.uid, "publication").get().to_dict() or {}).get("n", 0)
    docs = _documents(db, cids).values()
    return {"files": sum(1 + len(p.get("files") or []) for p in docs), "useful": sum(max(0, p.get("useful", 0)) for p in docs),
            "posts_left": max(0, limit - used), "posts_limit": limit, "since": _iso(me.get("created_at"))}


# ---------------------------------------------------------------- own totals

SPACE = ("files", "pages", "words", "pictures", "tables", "topics")
TYPES = ("pdf", "word", "sheet", "slides", "book", "text", "picture", "other")
DEVICES_MAX = 10


class SpaceIn(BaseModel):
    """What this phone has in My Space, as totals only (Bru, 22 Dec: "Send only the totals"). There is no field for a file
    name, a topic's word or any text, and anything else sent is refused."""
    model_config = {"extra": "forbid"}
    device: str = Field(pattern="^[a-f0-9]{16}$")  # made up by the app for this phone and account; says nothing about the phone
    files: int = Field(ge=0, le=100_000)
    pages: int = Field(ge=0, le=10_000_000)
    words: int = Field(ge=0, le=10_000_000_000)
    pictures: int = Field(ge=0, le=10_000_000)
    tables: int = Field(ge=0, le=10_000_000)
    topics: int = Field(ge=0, le=1_000_000)
    types: dict[Literal["pdf", "word", "sheet", "slides", "book", "text", "picture", "other"], Annotated[int, Field(ge=0, le=100_000)]] = {}  # how many files of each kind


def _add(rows) -> dict:
    rows = list(rows)
    types = {t: sum(int((r.get("types") or {}).get(t) or 0) for r in rows) for t in TYPES}
    return {k: sum(int(r.get(k) or 0) for r in rows) for k in SPACE} | {"types": {t: n for t, n in types.items() if n}}


def file_type(kind: str, mime: str | None) -> str:
    m = mime or ""
    if kind == "text" or m.startswith("text/plain"):
        return "text"
    for t, words in (("pdf", ("pdf",)), ("sheet", ("sheet", "excel", "csv")), ("slides", ("presentation", "powerpoint")), ("book", ("epub",)),
                     ("word", ("word", "rtf", "opendocument.text")), ("picture", ("image/",))):
        if any(w in m for w in words):
            return t
    return "other"


@router.put("/me/space")
def put_space(body: SpaceIn, c: Caller = Depends(caller)) -> dict:
    """This phone's totals replace its last ones. Another phone keeps its own line, so a new phone doesn't start at zero."""
    fs = _fs()
    db = backend.get().db
    ref = db.collection("users").document(c.uid)

    @fs.transactional
    def run(txn):
        space = dict((ref.get(transaction=txn).to_dict() or {}).get("space") or {})
        space[body.device] = {k: getattr(body, k) for k in SPACE} | {"types": dict(body.types), "at": _now()}
        while len(space) > DEVICES_MAX:  # the two oldest phones become one line; nothing is lost from the total
            a, b = sorted(space, key=lambda k: space[k]["at"])[:2]
            space[b] = _add([space.pop(a), space[b]]) | {"at": space[b]["at"]}
        if ref.get(transaction=txn).exists:
            txn.update(ref, {"space": space})
        else:
            txn.set(ref, {"space": space})
        return space

    return {"space": _add(run(db.transaction()).values())}


def community_totals(docs: dict[str, dict]) -> dict:
    """The same six counts for files that are up in communities. A number a file doesn't have (a scan's words, a PDF's
    tables) counts as none."""
    out, topics, types = dict.fromkeys(SPACE, 0), set(), {}
    for p in docs.values():
        up = [f for i, f in enumerate([{**p, "of": p.get("kind", "")}, *(p.get("files") or [])]) if f"f{i}" not in (p.get("files_gone") or {})]
        out["files"] += len(up)
        for t in [file_type(f.get("of", "file"), f.get("mime")) for f in up]:
            types[t] = types.get(t, 0) + 1
        out["pages"] += sum(int(f.get("pages") or 0) for f in up)
        out["words"] += sum(int(n or 0) for n in (p.get("file_words") or {}).values())
        for f in (p.get("file_facts") or {}).values():
            out["pictures"] += int(f.get("pictures") or 0)
            out["tables"] += int(f.get("tables") or 0)
        topics |= {t.lower() for t in p.get("hashtags") or []}
    return {**out, "topics": len(topics), "types": types}


@router.get("/me/totals")
def my_totals(c: Caller = Depends(caller)) -> dict:
    """The numbers on your own profile: what you added in My Space, what is up in the communities you run, what you saved
    and asked, and who you follow. Counts only, never a name or any content. Nobody else can read it."""
    db = backend.get().db
    fs = _fs()
    me = _profile(db, c.uid)

    def mine(name: str, field: str = "uid"):
        return [s.to_dict() for s in db.collection(name).where(filter=fs.FieldFilter(field, "==", c.uid)).limit(ROWS_MAX).stream()]

    run = _run_by(db, c.uid)
    docs = _documents(db, list(run))
    from .social import saved_files
    saved = 0
    for s in mine("saves"):
        files = s.get("files")
        saved += len(files) if files is not None else len(saved_files(s, db.collection("publications").document(s["publication_id"]).get().to_dict() or {}))
    asked = [d for d in mine("discussions") if d.get("status") == "visible" and not d.get("publisher")]
    return {"space": _add((me.get("space") or {}).values()), "community": community_totals(docs),
            "saved": saved, "comments": len(asked), "questions": len(mine("community_questions")),
            "communities_run": len(run), "communities_following": len(mine("follows")),
            "people_following": int(me.get("following_people", 0)), "followers": int(me.get("followers_people", 0)),
            "community_followers": sum(max(0, d.get("followers", 0)) for d in run.values())}


# ---------------------------------------------------------------- own analytics

def _run_by(db, uid: str) -> dict[str, dict]:
    """The communities this person owns or helps run."""
    fs = _fs()
    mine: dict[str, dict] = {}
    for q in (("owner_uid", "=="), ("admins", "array_contains")):
        for s in db.collection("communities").where(filter=fs.FieldFilter(*q, uid)).limit(50).stream():
            if s.to_dict().get("status") == "active":
                mine[s.id] = s.to_dict()
    return mine


def _weeks(times: list, now) -> dict:
    """How many happened in the last 7 days, and in the 7 days before that."""
    week, two = now - timedelta(days=7), now - timedelta(days=14)
    return {"this_week": sum(1 for t in times if t and t >= week),
            "last_week": sum(1 for t in times if t and two <= t < week)}


@router.get("/me/analytics")
def my_analytics(c: Caller = Depends(caller)) -> dict:
    """The Analytics tab on your own profile: only your communities and your followers, only counts. Nobody else can
    read it, and it never says who did what."""
    db = backend.get().db
    fs = _fs()
    now = _now()
    mine = _run_by(db, c.uid)
    cids = list(mine)
    docs = _documents(db, cids)
    follows = [d for _, d in _in(db, "follows", "community_id", cids, ROWS_MAX)]
    people = [s.to_dict() for s in db.collection("people_follows")
              .where(filter=fs.FieldFilter("followee", "==", c.uid)).limit(ROWS_MAX).stream()]
    marks = [d for _, d in _in(db, "marks", "community_id", cids, ROWS_MAX) if d["publication_id"] in docs]
    saves = [d for _, d in _in(db, "saves", "community_id", cids, ROWS_MAX) if d["publication_id"] in docs]
    doubts = _doubts(db, cids, docs)
    useful = [m for m in marks if m.get("kind") == "useful"]

    def row(rows: list) -> dict:
        return {"total": len(rows), **_weeks([r.get("created_at") for r in rows], now)}

    per_doc: dict[str, dict] = {pid: {"useful": 0, "saves": 0, "doubts": 0} for pid in docs}
    for key, rows in (("useful", useful), ("saves", saves), ("doubts", [x["row"] for x in doubts])):
        for r in rows:
            per_doc[r["publication_id"]][key] += 1
    top = sorted(docs, key=lambda pid: (-sum(per_doc[pid].values()), docs[pid].get("title", "")))[:10]
    communities = [{"id": cid, "name": d["name"], "followers": max(0, d.get("followers", 0)),
                    "joined": _weeks([f.get("created_at") for f in follows if f["community_id"] == cid], now),
                    "documents": sum(1 for p in docs.values() if p["community_id"] == cid),
                    "useful": sum(1 for m in useful if m["community_id"] == cid),
                    "doubts": sum(1 for x in doubts if x["row"]["community_id"] == cid)} for cid, d in mine.items()]
    communities.sort(key=lambda x: (-x["followers"], x["name"]))
    return {"followers": row(people), "community_followers": row(follows), "useful": row(useful), "saves": row(saves),
            "doubts": {**row([x["row"] for x in doubts]), "answered": sum(1 for x in doubts if x["answer"])},
            "documents": len(docs), "communities": communities,
            "top_documents": [{"id": pid, "title": docs[pid].get("title", ""), **per_doc[pid]} for pid in top]}


# ---------------------------------------------------------------- erase

def erase(be, uid: str) -> None:
    """Called by DELETE /me: the questions this person asked communities, and their photo."""
    db = be.db
    be.delete_blob(photo_path(uid))
    for s in db.collection("community_questions").where(filter=_fs().FieldFilter("uid", "==", uid)).limit(2000).stream():
        s.reference.delete()


def erase_community(be, cid: str) -> None:
    """Called when a community is deleted: its questions, its private check answers and its poster."""
    for s in (be.db.collection("community_questions").where(filter=_fs().FieldFilter("community_id", "==", cid))
              .limit(ROWS_MAX).stream()):
        s.reference.delete()
    be.db.collection("community_checks").document(cid).delete()
    be.delete_blob(poster_path(cid))
