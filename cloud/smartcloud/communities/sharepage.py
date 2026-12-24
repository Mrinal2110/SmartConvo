"""The page a shared post opens in a browser, without the app (round 2, 22 Dec): a still picture, the words, the maker, the
first hashtag and "Open in dore".

Nothing posted runs here: the picture is the still the poster's phone made, everything a person typed is escaped, and
the page has no script. Only a published post has a page. A draft, a private, hidden or removed post answers like one
that never existed. Search engines are asked to leave it alone: a link is for the people it is sent to.
"""

import html
import re
from pathlib import Path
from urllib.parse import quote

from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import HTMLResponse, Response

from . import backend
from .api import _community, files_out
from .social import COVER_MAX, COVER_MIME

router = APIRouter()

PACKAGE = "app.smartconvo"
FONTS = ("headline", "regular", "semibold")
SAFE = {
    "Content-Security-Policy": "default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; font-src 'self'; base-uri 'none'; form-action 'none'; "
                               "frame-ancestors 'none'",
    "X-Content-Type-Options": "nosniff", "Referrer-Policy": "no-referrer", "X-Robots-Tag": "noindex",
}
KINDS = {
    "application/pdf": "PDF", "text/html": "Web page", "text/x-python": "Python", "text/javascript": "JavaScript", "text/css": "CSS",
    "application/json": "JSON", "text/markdown": "Markdown", "text/csv": "Table", "application/epub+zip": "Book",
}
LOGO = (
    '<svg class="logo" viewBox="6 6 268 101" role="img" aria-label="dore">'
    '<g transform="translate(4 2) scale(1)">'
    '<path fill="currentColor" fill-rule="evenodd" d="M52 45C48 41 43 40 39 40C17 40 2 60 2 82C2 96 10 103 22 103Q35 103 45 91Q45 103 57 103Q69 103 78 91L75 87Q64 97 67 82L81 22L66 4L46 8L45 13Q60 13 57 25ZM50 53L43 83Q37 93 31 93C17 93 29 47 43 47Q48 47 50 53Z"/>'
    '<path fill="#78CAFF" d="M66 4L81 22H62Z"/>'
    '<path fill="currentColor" fill-rule="evenodd" d="M105 40C83 40 69 56 69 77C69 94 80 103 98 103C120 103 135 86 135 66C135 49 123 40 105 40ZM108 46C119 46 108 97 97 97C85 97 96 46 108 46Z"/>'
    '<path fill="currentColor" fill-rule="evenodd" d="M130 47L131 42L164 40L161 56Q171 39 181 40C199 40 194 70 178 67Q171 65 172 56Q166 58 160 70L153 101L131 102L141 58Q144 47 130 47Z"/>'
    '<path fill="currentColor" fill-rule="evenodd" d="M208 77Q206 95 220 93Q229 92 238 83L242 87Q231 103 210 103C169 103 181 40 223 40C257 40 250 76 208 77ZM209 71C224 70 235 46 225 46Q216 46 209 71Z"/>'
    '<circle cx="257" cy="91" r="12" fill="currentColor"/>'
    '</g>'
    '</svg>'
)
STYLE = """
:root{color-scheme:light dark;--bg:#fafafa;--fg:#0a0a0a;--mut:#6b6b6b;--card:#f2f2f2;--on:#fff}
@media(prefers-color-scheme:dark){:root{--bg:#0b0b0b;--fg:#f5f5f5;--mut:#a0a0a0;--card:#1c1c1c;--on:#0a0a0a}}
@font-face{font-family:Headline;src:url(/p-font/headline.woff2) format("woff2");font-display:swap}
@font-face{font-family:Geist;font-weight:400;src:url(/p-font/regular.woff2) format("woff2");font-display:swap}
@font-face{font-family:Geist;font-weight:600;src:url(/p-font/semibold.woff2) format("woff2");font-display:swap}
body{font:14px/1.45 Geist,system-ui,sans-serif;max-width:420px;margin:0 auto;padding:4px 24px 32px;color:var(--fg);background:var(--bg)}
.logo{display:block;height:24px;width:auto;margin:20px 0 16px}
.still{display:grid;place-items:center;width:240px;height:320px;border-radius:14px;background:var(--card);object-fit:cover;
font-size:20px;font-weight:700;color:var(--mut)}
h1{margin:18px 0 10px;font:700 24px/1.12 Headline,system-ui,sans-serif;overflow-wrap:anywhere}
.by{display:flex;justify-content:space-between;gap:12px;margin:0}.by b{font-weight:600}.by span,.files,.note{color:var(--mut)}
.files{margin:4px 0 20px;overflow-wrap:anywhere}
.open{display:grid;place-items:center;min-height:52px;border-radius:15px;background:var(--fg);color:var(--on);font-weight:600;font-size:15px;
text-decoration:none}
"""


def _tag(folded: str) -> str:
    return "#" + "".join(w[:1].upper() + w[1:] for w in folded.split())


def _public(pid: str) -> dict:
    """The post, if anyone at all may see it."""
    db = backend.get().db
    if not re.fullmatch(r"[A-Za-z0-9_-]{8,64}", pid):
        raise HTTPException(404, "not found")
    p = db.collection("publications").document(pid).get().to_dict()
    if not p or p.get("status") != "ready":
        raise HTTPException(404, "not found")
    _community(db, p["community_id"])  # a page or community staff took down shows nothing
    return p


def _open_link(what: str, request: Request) -> str:
    """On Android the button opens the post or the person in the app; where dore isn't installed, or on another device, the same page
    says so."""
    without = f"{request.url.path}?app=none"
    if "android" not in request.headers.get("user-agent", "").lower():
        return without
    fallback = quote(f"https://{request.url.netloc}{without}", safe="")
    return f"intent://{what}#Intent;scheme=dore;package={PACKAGE};S.browser_fallback_url={fallback};end"


def _button(what: str, request: Request, app: str) -> str:
    if app == "none":
        return '<p class="note" role="status">dore isn\'t on this device yet. It is an Android app, and it isn\'t in the app store so far.</p>'
    return f'<a class="open" href="{html.escape(_open_link(what, request))}">Open in dore</a>'


def _html(title: str, body: str, head: str = "", status: int = 200) -> HTMLResponse:
    return HTMLResponse(f'<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width">'
                        f"<title>{title}</title>{head}<style>{STYLE}</style></head><body>{LOGO}{body}</body></html>", status, headers=SAFE)


@router.get("/p/{pid}", response_class=HTMLResponse)
def post_page(pid: str, request: Request, app: str = "") -> HTMLResponse:
    try:
        p = _public(pid)
    except HTTPException:
        return _html("dore", "<h1>This post isn't here</h1><p class=\"note\">It was taken down, or the link is wrong.</p>", status=404)
    say = html.escape
    files = [f for f in files_out(p) if not f["gone"]]
    words = say(p.get("description") or p["title"])
    maker = say(f"@{p['community_handle']}" if p.get("personal") and p.get("community_handle") else p.get("community_name") or "")
    tags = p.get("hashtags") or []
    kind = say(KINDS.get(p.get("mime"), "Picture" if (p.get("mime") or "").startswith("image/") else "File"))
    still = f"/p/{pid}/still"
    picture = (f'<img class="still" src="{still}" alt="" width="240" height="320">' if p.get("cover_path")
               else f'<div class="still">{kind}</div>')
    named = say(files[0]["name"]) if files else ""
    count = f"{len(files)} files, starting with {named}" if len(files) > 1 else named
    head = f'<meta property="og:title" content="{words}"><meta property="og:description" content="{maker} on dore">'
    if p.get("cover_path"):
        head += f'<meta property="og:image" content="https://{say(request.url.netloc)}{still}">'
    button = _button(f"post/{pid}", request, app)
    return _html(words, f'{picture}<h1>{words}</h1><p class="by"><b>{maker}</b>{f"<span>{say(_tag(tags[0]))}</span>" if tags else ""}</p>'
                        f'<p class="files">{count}</p>{button}', head)


@router.get("/u/{username}", response_class=HTMLResponse)
def person_page(username: str, request: Request, app: str = "") -> HTMLResponse:
    """The page a shared person opens: their @username, how much they posted, and "Open in dore". Never their name, and
    nothing at all for somebody who has no post up: a wrong @username and a quiet one answer the same."""
    from .numbers import own_posts
    from .people import _uid_for
    from .rules import HANDLE
    db = backend.get().db
    try:
        posts = len(own_posts(db, _uid_for(db, username))) if HANDLE.match(username) else 0
    except HTTPException:
        posts = 0
    if not posts:
        return _html("dore", "<h1>This page isn't here</h1><p class=\"note\">The link is wrong, or nothing is posted there yet.</p>", status=404)
    say = f"{posts} post{'' if posts == 1 else 's'} on dore"
    return _html(f"@{username} on dore", f'<h1>@{username}</h1><p class="files">{say}</p>{_button(f"person/{username}", request, app)}',
                 f'<meta property="og:title" content="@{username}"><meta property="og:description" content="{say}">')


@router.get("/p-font/{name}.woff2")
def page_font(name: str) -> Response:
    """The page's own type, so it needs no other site. The same files as in the app (docs/third-party)."""
    if name not in FONTS:
        raise HTTPException(404, "not found")
    return Response((Path(__file__).parent / "fonts" / f"{name}.woff2").read_bytes(), media_type="font/woff2",
                    headers={"Cache-Control": "public, max-age=31536000, immutable", "X-Content-Type-Options": "nosniff"})


@router.get("/p/{pid}/still")
def post_still(pid: str) -> Response:
    """The still picture itself, sent only as the picture it was checked to be."""
    p = _public(pid)
    data = backend.get().read_blob(p["cover_path"], COVER_MAX) if p.get("cover_path") else None
    if not data or p.get("cover_mime") not in COVER_MIME:
        raise HTTPException(404, "no picture")
    return Response(data, media_type=p["cover_mime"], headers={**SAFE, "Cache-Control": "public, max-age=300"})
