"""SmartConvo cloud helper: the "secondary intelligence". CPU only, no generative model.

The phone answers every question itself. It calls this service only when it could not (no answer,
answer failed its own checks, page unreadable, hard word), with the user's consent, sending the least
data that does the job. Nothing a user sends is stored, except scrubbed learning signals when the user
has also agreed to "learning".
"""

import os
import re
from pathlib import Path

from fastapi import Depends, FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field

from . import packs, reader
from .auth import RateLimiter, consent, limiter, require_app
from .expand import expand
from .knowledge import Knowledge, valid_term
from .recover import recover_image, recover_pdf
from .research import Block, research
from .signals import Signal, open_store
from .simplify import simplify
from .solve import OPS, solve
from .verify import verify

MAX_UPLOAD = int(os.environ.get("SC_MAX_UPLOAD_MB", "25")) * 1024 * 1024
MAX_PAGES_PER_CALL = int(os.environ.get("SC_MAX_PAGES_PER_CALL", "40"))
PUBLISHED_PACK = Path(os.environ.get("SC_PUBLISHED_PACK", Path(__file__).resolve().parent.parent / "packs" / "published"))

app = FastAPI(title="SmartConvo cloud helper", version="0.1.0", docs_url=None, redoc_url=None, openapi_url=None)
light = limiter(RateLimiter(per_minute=30, burst=10))
heavy = limiter(RateLimiter(per_minute=2, burst=3))  # document recovery: OCR is the costly part
knowledge = Knowledge()
_store = None


def store():
    global _store
    if _store is None:
        _store = open_store()
    return _store


class ExpandIn(BaseModel):
    question: str = Field(max_length=300)


class BlockIn(BaseModel):
    id: str = Field(max_length=40)
    text: str = Field(max_length=4000)
    page: int | None = None
    kind: str = Field(default="para", max_length=20)


class ResearchIn(BaseModel):
    question: str = Field(max_length=300)
    blocks: list[BlockIn] = Field(max_length=5000)
    top_k: int = Field(default=5, ge=1, le=20)
    nearby: int = Field(default=2, ge=0, le=5)
    read: bool = False  # also run the answer reader on the top hits


class ReadIn(BaseModel):
    question: str = Field(max_length=300)
    passages: list[str] = Field(max_length=10)


class VerifyIn(BaseModel):
    answer: str = Field(max_length=2000)
    evidence: list[str] = Field(max_length=20)


class SolveIn(BaseModel):
    op: str = Field(max_length=20)
    expression: str = Field(max_length=200)
    variable: str | None = Field(default=None, max_length=12)


class SimplifyIn(BaseModel):
    text: str = Field(max_length=5000)


class KnowledgeIn(BaseModel):
    term: str = Field(max_length=60)
    kind: str = Field(default="explain", pattern="^(define|explain|health)$")


class SignalIn(BaseModel):
    install: str = Field(max_length=64)
    kind: str = Field(max_length=20)
    question: str = Field(max_length=300)
    strategy: str = Field(default="", max_length=80)
    doc_kind: str = Field(default="other", max_length=20)
    lang: str = Field(default="en", max_length=8)
    app_version: int = 0
    intent: str = Field(default="", max_length=30)
    confidence: float = -1.0


if os.environ.get("SC_COMMUNITIES") == "1":  # DoRe Communities (Firebase); off until the project exists
    from .communities.api import router as communities_router
    app.include_router(communities_router)
    from .communities.social import router as social_router
    app.include_router(social_router)
    from .admin import router as admin_router  # kit 23: Answer review page for moderators
    app.include_router(admin_router)


# Cloud Run's front end answers 404 for paths ending in "z", so /health is the public one.
@app.get("/health")
@app.get("/healthz")
def health() -> dict:
    return {"ok": True}


@app.post("/v1/expand", dependencies=[Depends(require_app), Depends(light), Depends(consent("question"))])
def expand_route(body: ExpandIn) -> dict:
    """Other ways to ask the question. Only the question is sent; the phone searches again itself."""
    return {"variants": [v.as_dict() for v in expand(body.question)]}


@app.post("/v1/research", dependencies=[Depends(require_app), Depends(light), Depends(consent("document"))])
def research_route(body: ResearchIn) -> dict:
    """Search the blocks the phone sent, in every way expand() knows. Used for large books the phone
    cannot search deeply in its time budget."""
    if sum(len(b.text) for b in body.blocks) > 2_000_000:
        raise HTTPException(413, "too much text in one call")
    blocks = [Block(b.id, b.text, b.page, b.kind) for b in body.blocks]
    hits = research(body.question, blocks, top_k=body.top_k, nearby=body.nearby)
    out = {"hits": [h.as_dict() for h in hits]}
    if body.read and hits and reader.available():
        by_id = {b.id: b.text for b in blocks}
        result = reader.read(body.question, [by_id[h.block_id][:4000] for h in hits[:3]])
        if result["answer"]:
            result["answer"]["block_id"] = hits[result["answer"]["passage"]].block_id
        out["reader"] = result
    return out


@app.post("/v1/read", dependencies=[Depends(require_app), Depends(light), Depends(consent("document"))])
def read_route(body: ReadIn) -> dict:
    """Second opinion: the exact answer span in the given passages, or abstain (no-answer wins)."""
    if not reader.available():
        raise HTTPException(503, "answer reader not installed")
    if sum(len(p) for p in body.passages) > 20_000:
        raise HTTPException(413, "too much text in one call")
    return reader.read(body.question, body.passages)


@app.post("/v1/verify", dependencies=[Depends(require_app), Depends(light), Depends(consent("document"))])
def verify_route(body: VerifyIn) -> dict:
    return verify(body.answer, body.evidence).as_dict()


@app.post("/v1/solve", dependencies=[Depends(require_app), Depends(light), Depends(consent("question"))])
def solve_route(body: SolveIn) -> dict:
    """Algebra and calculus beyond the phone's exact-decimal calculator (SymPy, 5 s limit per job)."""
    if body.op not in OPS:
        raise HTTPException(400, "op must be one of: " + ", ".join(OPS))
    return solve(body.op, body.expression, body.variable)


@app.post("/v1/simplify", dependencies=[Depends(require_app), Depends(light), Depends(consent("document"))])
def simplify_route(body: SimplifyIn) -> dict:
    """Split long passage sentences into short labelled ones ("explain simply"). Rule-based; a sentence
    is only split when every number, date and "not" survives."""
    return {"sentences": simplify(body.text)}


@app.post("/v1/recover", dependencies=[Depends(require_app), Depends(heavy), Depends(consent("document"))])
async def recover_route(file: UploadFile = File(...), first_page: int = Form(1), last_page: int | None = Form(None),
                        force_ocr: bool = Form(False), lang: str | None = Form(None),
                        reader: str = Form("auto")) -> dict:
    """Re-read a PDF or photo. Large books come in page ranges (MAX_PAGES_PER_CALL per call); the
    reply's next_page says where to continue. The reply also carries the same pages as a DoRe document
    ("dore"), the format the phone stores. The file is kept only in memory, except that the PDF reader
    for hidden text needs a temporary file, deleted before the reply."""
    if reader not in ("auto", "rules"):
        raise HTTPException(400, "reader is auto or rules")
    data = await file.read(MAX_UPLOAD + 1)
    if len(data) > MAX_UPLOAD:
        raise HTTPException(413, "file too large")
    if first_page < 1:
        raise HTTPException(400, "first_page starts at 1")
    if lang is not None and not re.fullmatch(r"[a-z]{3}(\+[a-z]{3}){0,3}", lang):
        raise HTTPException(400, "lang looks like tel+eng")
    if data[:5] == b"%PDF-":
        last = min(last_page or first_page + MAX_PAGES_PER_CALL - 1, first_page + MAX_PAGES_PER_CALL - 1)
        try:
            result = recover_pdf(data, first_page, last, force_ocr=force_ocr, lang_hint=lang, reader=reader)
        except Exception:
            raise HTTPException(422, "could not open this PDF")
        if result["next_page"] is None and last < result["page_count"]:
            result["next_page"] = last + 1
        return result
    if data[:3] == b"\xff\xd8\xff" or data[:8] == b"\x89PNG\r\n\x1a\n" or data[:4] == b"RIFF":
        try:
            return recover_image(data, lang_hint=lang)
        except Exception:
            raise HTTPException(422, "could not open this image")
    raise HTTPException(415, "send a PDF, JPEG, PNG or WebP")


@app.post("/v1/knowledge", dependencies=[Depends(require_app), Depends(light)])
def knowledge_route(body: KnowledgeIn) -> dict:
    """Meaning of a hard word. Only the word is sent out; results say they are not from the document."""
    if not valid_term(body.term):
        raise HTTPException(400, "send one word or a short term, letters only")
    return {"results": knowledge.lookup(body.term, body.kind)}


@app.post("/v1/signal", status_code=202,
          dependencies=[Depends(require_app), Depends(light), Depends(consent("learning"))])
def signal_route(body: SignalIn) -> dict:
    """What failed and what fixed it, scrubbed. Feeds the reviewed update packs."""
    try:
        s = Signal.from_request(body.model_dump())
    except ValueError as e:
        raise HTTPException(400, str(e))
    store().add(s)
    return {"accepted": True}


@app.get("/v1/packs/latest/{name}", dependencies=[Depends(light)])
def pack_file(name: str):
    """The current reviewed pack. Public data (no user content), signed; the app checks the signature."""
    if name not in packs.PACK_FILES + ("manifest.json", "manifest.sig"):
        raise HTTPException(404, "no such file")
    path = PUBLISHED_PACK / name
    if not path.exists():
        raise HTTPException(404, "no pack published yet")
    return FileResponse(path, media_type="application/json" if name.endswith(".json") else "text/plain",
                        headers={"Cache-Control": "public, max-age=3600"})
