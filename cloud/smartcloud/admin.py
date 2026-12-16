"""Kit 23: the Answer review page for moderators, served at /admin.

The page itself is public HTML with no data in it. It signs the moderator in with Google (Firebase Auth on the web)
and reads /v1/c/answer-reports with that sign-in, which the API only answers for accounts with the moderator
claim (cloud/deploy/make-moderator.sh). SC_WEB_API_KEY is the Firebase Web API key; without it the page says so.
"""
import json
import os
from pathlib import Path

from fastapi import APIRouter
from fastapi.responses import HTMLResponse

router = APIRouter()
_PAGE = (Path(__file__).parent / "static" / "admin.html").read_text(encoding="utf-8")


@router.get("/admin", response_class=HTMLResponse, include_in_schema=False)
def admin_page() -> HTMLResponse:
    project = os.environ.get("SC_FIREBASE_PROJECT", "")
    config = {"apiKey": os.environ.get("SC_WEB_API_KEY", ""), "authDomain": f"{project}.firebaseapp.com" if project else "", "projectId": project}
    html = _PAGE.replace("/*CONFIG*/null", json.dumps(config))
    return HTMLResponse(html, headers={
        "Cache-Control": "no-store", "X-Frame-Options": "DENY", "Referrer-Policy": "no-referrer",
        "Content-Security-Policy": "default-src 'self'; script-src 'self' 'unsafe-inline' https://www.gstatic.com https://apis.google.com; "
                                   "connect-src 'self' https://*.googleapis.com; frame-src https://*.firebaseapp.com https://accounts.google.com; "
                                   "style-src 'self' 'unsafe-inline'; img-src 'self' data: https://*.googleusercontent.com",
    })
