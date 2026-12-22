"""Community pages and own numbers (round 3, Bru 21 Dec): a community's poster, its settings (what readers may do
with its documents, the promise about rights), the numbers in its header, its doubts, questions about the community
itself, and the owner's own analytics.

Words used here:
  doubt     a reader's message on a passage of a document (a "discussion" that starts a thread). Public.
  question  a reader's question about the community, not about one document. Public, answered by its admins.
  note      the older private question to a publisher (api.create_note). Never shown or counted on these pages.

Everything is deleted with the account or the community (api.delete_me calls erase() and erase_community()).
"""

import uuid
from datetime import timedelta

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field

from ..auth import require_app
from . import backend, rules
from .api import (Caller, _community, _counter_ref, _fs, _is_admin, _iso, _limit_for, _now, _profile, _take, caller,
                  community_out, full_account)
from .social import COVER_MAX, COVER_MIME, _person

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

# Read caps for the numbers. They are worked out when the page opens; past these sizes they need stored counters.
DOCS_MAX = 500
ROWS_MAX = 5000
LIST_MAX = 100


# ---------------------------------------------------------------- poster

def poster_path(cid: str) -> str:
    return f"communities/{cid}/poster"


def _own(db, cid: str, c: Caller) -> dict:
    d = _community(db, cid)
    if not _is_admin(d, c.uid):
        raise HTTPException(403, "only this community's owner or admins can do this")
    return d


@router.put("/communities/{cid}/poster")
async def put_poster(cid: str, request: Request, c: Caller = Depends(full_account)) -> dict:
    """The community's own picture (JPEG, PNG or WebP, up to 1.5 MB), like a profile picture is for a person."""
    be = backend.get()
    _own(be.db, cid, c)
    mime = (request.headers.get("content-type") or "").split(";")[0].strip()
    data = await request.body()
    if mime not in COVER_MIME or not data or len(data) > COVER_MAX:
        raise HTTPException(422, "a poster is a JPEG, PNG or WebP image up to 1.5 MB")
    if not (data[:3] == b"\xff\xd8\xff" or data[:8] == b"\x89PNG\r\n\x1a\n" or data[8:12] == b"WEBP"):
        raise HTTPException(422, "that file isn't an image")
    be.write_blob(poster_path(cid), data, mime)
    now = _now()
    be.db.collection("communities").document(cid).update({"poster_at": now, "poster_mime": mime})
    return {"poster_at": _iso(now)}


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
    be.db.collection("communities").document(cid).update({"poster_at": None, "poster_mime": None})
    be.delete_blob(poster_path(cid))
    return {"poster_at": None}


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
    rows = _doubts(db, [cid], docs)
    items = [{"id": x["id"], "publication_id": x["row"]["publication_id"],
              "title": docs[x["row"]["publication_id"]].get("title", ""), "passage": x["row"]["passage"],
              "label": x["row"].get("label", ""), "text": x["row"]["text"], "name": x["row"].get("name", "Reader"),
              "mine": x["row"]["uid"] == c.uid, "created_at": _iso(x["row"]["created_at"]),
              "answer": x["answer"]["text"] if x["answer"] else None} for x in rows[:LIST_MAX]]
    return {"items": items, "total": len(rows), "answered": sum(1 for x in rows if x["answer"])}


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
    _community(db, cid)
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

    run(db.transaction())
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
    ref.update(patch)
    return {"question": _question_out(qid, {**q, **patch}, c.uid)}


@router.delete("/questions/{qid}")
def delete_question(qid: str, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    ref, q, d = _question(db, qid)
    if q["uid"] != c.uid and not _is_admin(d, c.uid) and not c.moderator:
        raise HTTPException(404, "question not found")
    ref.delete()
    return {"ok": True}


# ---------------------------------------------------------------- own analytics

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
    mine: dict[str, dict] = {}
    for q in (("owner_uid", "=="), ("admins", "array_contains")):
        for s in db.collection("communities").where(filter=fs.FieldFilter(*q, c.uid)).limit(50).stream():
            if s.to_dict().get("status") == "active":
                mine[s.id] = s.to_dict()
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
                    "documents": sum(1 for p in docs.values() if p["community_id"] == cid),
                    "useful": sum(1 for m in useful if m["community_id"] == cid),
                    "doubts": sum(1 for x in doubts if x["row"]["community_id"] == cid)} for cid, d in mine.items()]
    communities.sort(key=lambda x: (-x["followers"], x["name"]))
    return {"followers": row(people), "community_followers": row(follows), "useful": row(useful), "saves": row(saves),
            "doubts": {**row([x["row"] for x in doubts]), "answered": sum(1 for x in doubts if x["answer"])},
            "documents": len(docs), "communities": communities,
            "top_documents": [{"id": pid, "title": docs[pid].get("title", ""), **per_doc[pid]} for pid in top]}


# ---------------------------------------------------------------- erase

def erase(db, uid: str) -> None:
    """Called by DELETE /me: the questions this person asked communities."""
    for s in db.collection("community_questions").where(filter=_fs().FieldFilter("uid", "==", uid)).limit(2000).stream():
        s.reference.delete()


def erase_community(be, cid: str) -> None:
    """Called when a community is deleted: its questions, its private check answers and its poster."""
    for s in (be.db.collection("community_questions").where(filter=_fs().FieldFilter("community_id", "==", cid))
              .limit(ROWS_MAX).stream()):
        s.reference.delete()
    be.db.collection("community_checks").document(cid).delete()
    be.delete_blob(poster_path(cid))
