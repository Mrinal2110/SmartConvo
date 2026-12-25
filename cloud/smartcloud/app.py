"""folenzo's server: accounts, posts and files, hashtags, saving, following, comments and reports.

CPU only, no AI model. The files in My Space stay on the phone; only what a person posts comes here. Answering
questions about files is parked on the branch parked/question-answering, with its server parts.
"""

import logging
import os

from fastapi import Depends, FastAPI, HTTPException, Request

from .auth import MAX_BODY, RateLimiter, limiter

app = FastAPI(title="folenzo", version="0.9.4", docs_url=None, redoc_url=None, openapi_url=None,
              max_body_size=MAX_BODY)
light = limiter(RateLimiter(per_minute=30, burst=10))

if os.environ.get("SC_COMMUNITIES") == "1":  # folenzo Communities (Firebase); off until the project exists
    from .communities import access, agree, alarms, api, blocks, circle, config, legal, numbers, ownpage, pages, people, sharepage, social, tagstore, takedown, ticks
    app.include_router(api.jobs)
    for part in (api, agree, blocks, alarms, access, social, people, pages, ownpage, tagstore, ticks, numbers, circle):
        app.include_router(part.router, dependencies=[Depends(access.check)])

    app.include_router(sharepage.router, dependencies=[Depends(light)])  # a shared post in a browser: no sign-in
    app.include_router(takedown.router, dependencies=[Depends(light)])  # removal requests, deleting an account, child safety

    # An id the database itself refuses ("__x__") is a wrong address, not a fault of the server.
    from fastapi.responses import JSONResponse
    from google.api_core.exceptions import InvalidArgument

    @app.exception_handler(InvalidArgument)
    def wrong_id(request: Request, e: InvalidArgument) -> JSONResponse:
        logging.getLogger("smartcloud").warning("the database refused %s: %s", request.url.path, e.message)
        return JSONResponse({"detail": "not found"}, 404)

    @app.exception_handler(UnicodeEncodeError)
    def half_a_letter(request: Request, e: UnicodeEncodeError) -> JSONResponse:
        """Text with half a character in it ("\\ud800"), which no keyboard makes and the database can't store."""
        return JSONResponse({"detail": "that text has a broken character in it"}, 422)

    # The testers' QR code (Master, 20 Dec): scan, and the newest tester APK downloads straight away. No sign-in,
    # no GitHub: a redirect to a 10-minute link to the APK CI put in the Community bucket (app/latest.json).
    from fastapi.responses import RedirectResponse

    # One app for everyone (Bru, 22 Dec): nothing in it opens Community, only an admin does.
    @app.api_route("/get", methods=["GET", "HEAD"], dependencies=[Depends(light)])
    def get_app() -> RedirectResponse:
        from .communities import backend as _backend
        from .communities.api import APP_LATEST, parse_latest
        be = _backend.get()
        latest = parse_latest(be.read_blob(APP_LATEST, 64 * 1024))
        if latest is None:
            raise HTTPException(404, "no tester build yet")
        return RedirectResponse(be.download_url(latest["path"]), status_code=302, headers={"Cache-Control": "no-store"})


    # Read before anyone signs in, and by app stores: no sign-in here.
    from fastapi.responses import HTMLResponse

    @app.get("/v1/legal/{name}", dependencies=[Depends(light)])
    def legal_text(name: str, request: Request) -> dict:
        if name not in legal.TITLES:
            raise HTTPException(404, "no such page")
        return {"title": legal.TITLES[name], "text": legal.words(config.get("legal")[name], f"https://{request.url.netloc}")}

    @app.get("/privacy", response_class=HTMLResponse, dependencies=[Depends(light)])
    @app.get("/terms", response_class=HTMLResponse, dependencies=[Depends(light)])
    def legal_page(request: Request) -> str:
        name = request.url.path.strip("/")
        return legal.page(name, config.get("legal")[name], f"https://{request.url.netloc}")


# Cloud Run's front end answers 404 for paths ending in "z", so /health is the public one.
@app.get("/health")
@app.get("/healthz")
def health() -> dict:
    return {"ok": True}
