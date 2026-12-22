"""SmartConvo cloud helper: the "secondary intelligence". CPU only, no generative model.

0.9.3: the phone answers every question itself, from documents that never leave it. This service
interprets a redacted question into a plan the phone runs (/v1/interpret), takes scrubbed learning
signals (/v1/signal) and serves signed update packs. Communities routes load when enabled. Nothing
a user sends is stored, except scrubbed learning signals when the user has agreed to "learning".
"""

import os
from pathlib import Path

from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field

from . import packs
from .auth import RateLimiter, consent, limiter, require_app
from .interpret import OPERATIONS, NotRedacted, interpret
from .signals import Signal, open_store

PUBLISHED_PACK = Path(os.environ.get("SC_PUBLISHED_PACK", Path(__file__).resolve().parent.parent / "packs" / "published"))

app = FastAPI(title="SmartConvo cloud helper", version="0.9.4", docs_url=None, redoc_url=None, openapi_url=None)
light = limiter(RateLimiter(per_minute=30, burst=10))
_store = None


def store():
    global _store
    if _store is None:
        _store = open_store()
    return _store


class InterpretIn(BaseModel):
    schema_version: int = Field(ge=1, le=1)
    app_version: str = Field(max_length=20)
    locale: str = Field(default="en-IN", max_length=12)
    question: str = Field(min_length=1, max_length=300)
    supported_operations: list[str] = Field(default_factory=list, max_length=len(OPERATIONS))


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
    from .communities import access, api, config, legal, pages, people, social, tagstore
    app.include_router(api.jobs)
    for part in (api, access, social, people, pages, tagstore):
        app.include_router(part.router, dependencies=[Depends(access.check)])
    from .answer_review import router as admin_router  # kit 23: Answer review page for moderators
    app.include_router(admin_router)

    # The testers' QR code (Master, 20 Dec): scan, and the newest tester APK downloads straight away. No sign-in,
    # no GitHub: a redirect to a 10-minute link to the APK CI put in the Community bucket (app/latest.json).
    from fastapi.responses import RedirectResponse

    # /get is the normal app. /get/{print} is the app that opens Community (Bru, 22 Dec: two QR codes).
    @app.api_route("/get", methods=["GET", "HEAD"], dependencies=[Depends(light)])
    @app.api_route("/get/{code}", methods=["GET", "HEAD"], dependencies=[Depends(light)])
    def get_app(code: str = "") -> RedirectResponse:
        from .communities import backend as _backend
        from .communities.api import APP_LATEST, parse_latest
        be = _backend.get()
        latest = parse_latest(be.read_blob(APP_LATEST, 64 * 1024))
        if latest is None:
            raise HTTPException(404, "no tester build yet")
        path = latest["path"]
        if code:
            path = latest["community_path"]
            if not path or f"/get/{code}" != access.install_path(be, community=True):
                raise HTTPException(404, "this code doesn't work")
        return RedirectResponse(be.download_url(path), status_code=302, headers={"Cache-Control": "no-store"})


    # Read before anyone signs in, and by app stores: no sign-in here.
    from fastapi.responses import HTMLResponse

    @app.get("/v1/legal/{name}", dependencies=[Depends(light)])
    def legal_text(name: str) -> dict:
        if name not in legal.TITLES:
            raise HTTPException(404, "no such page")
        return {"title": legal.TITLES[name], "text": config.get("legal")[name]}

    @app.get("/privacy", response_class=HTMLResponse, dependencies=[Depends(light)])
    @app.get("/terms", response_class=HTMLResponse, dependencies=[Depends(light)])
    def legal_page(request: Request) -> str:
        name = request.url.path.strip("/")
        return legal.page(name, config.get("legal")[name])


# Cloud Run's front end answers 404 for paths ending in "z", so /health is the public one.
@app.get("/health")
@app.get("/healthz")
def health() -> dict:
    return {"ok": True}


@app.post("/v1/interpret", dependencies=[Depends(require_app), Depends(light), Depends(consent("question"))])
def interpret_route(body: InterpretIn) -> dict:
    """One call: operation plan, conditions, aliases, search variants and the checks the phone must run.
    Only a redacted question is accepted ([AMOUNT_1], [NAME_1], ...); nothing is stored or logged."""
    try:
        return interpret(body.question, body.supported_operations or None)
    except NotRedacted:
        raise HTTPException(422, "not_redacted")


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
