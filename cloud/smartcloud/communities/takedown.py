"""Pages for people without an account: asking for something to be taken down, how to delete an account, and the child safety
standards. App stores ask for the last two; the first is what US law asks for (Take It Down Act: nude or sexual pictures of
somebody who didn't agree to them, gone within 48 hours of a request; DMCA: copyright notices).

A request hides nothing by itself, because anybody can send one about anything. It waits for staff in the panel, the most
urgent first, and rings the staff's phones. Someone with an account can report in the app, which hides the thing at once.

removal_requests/{number}: what the law asks a request to say, and what staff decided. Kept three years after the decision.
"""

import html
import re
import secrets
from datetime import timedelta
from urllib.parse import parse_qs

from fastapi import APIRouter, Request
from fastapi.responses import HTMLResponse

from . import backend, brand, legal
from .api import URGENT_HOURS, _fs, _now, tell_staff
from .sharepage import SAFE, STYLE

router = APIRouter()
KEEP_DAYS = 3 * 365
KINDS = {
    "intimate": "A nude or sexual picture or video of me, or of somebody I act for, shown without agreement. Made by a computer counts too",
    "child": "Something that harms or sexualises a child",
    "copyright": "A copy of my work, posted without permission",
    "other": "Something else",
}
LONGEST = {"kind": 10, "link": 500, "about": 2000, "name": 120, "email": 200, "address": 300, "phone": 40, "work": 1000, "signature": 120}
BODY_MAX = 32 * 1024
FORM_CSS = """
label,legend{display:block;margin:18px 0 6px;font-weight:600}fieldset{border:0;margin:0;padding:0}
input:not([type=radio],[type=checkbox]),textarea{box-sizing:border-box;width:100%;padding:12px;font:inherit;color:inherit;background:var(--card);
border:1px solid var(--mut);border-radius:10px}textarea{min-height:96px}
.pick{display:flex;gap:10px;margin:0;padding:11px 0;font-weight:400}.pick input{flex:none;width:20px;height:20px;margin:0}
.hint{margin:0 0 6px;color:var(--mut)}.wrong{padding:12px;border-radius:10px;background:var(--card);font-weight:600}
button{width:100%;margin-top:24px;min-height:52px;border:0;border-radius:15px;background:var(--fg);color:var(--on);font:600 15px Geist,system-ui,sans-serif}
h2{margin:26px 0 6px;font:700 18px/1.2 Headline,system-ui,sans-serif}a{color:inherit}
:focus-visible{outline:3px solid var(--fg);outline-offset:2px}
"""
HEADERS = {**SAFE, "Content-Security-Policy": SAFE["Content-Security-Policy"].replace("form-action 'none'", "form-action 'self'"), "Cache-Control": "no-store"}


def _page(title: str, body: str, status: int = 200) -> HTMLResponse:
    t = html.escape(f"{title} · {brand.name()}")
    return HTMLResponse(f'<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width">'
                        f"<title>{t}</title><style>{STYLE}{FORM_CSS}</style></head><body>{brand.svg()}<h1>{html.escape(title)}</h1>{body}</body></html>",
                        status, headers=HEADERS)


def _form(said: dict | None = None, wrong: str = "") -> str:
    said = said or {}

    def old(k: str) -> str:
        return html.escape(said.get(k, ""), quote=True)

    def field(k: str, label: str, hint: str = "", kind: str = "text", must: bool = True, auto: str = "off") -> str:
        note = f'<p class="hint" id="{k}-hint">{hint}</p>' if hint else ""
        by = f' aria-describedby="{k}-hint"' if hint else ""
        need = " required" if must else ""
        box = (f'<textarea id="{k}" name="{k}" maxlength="{LONGEST[k]}"{by}{need}>{old(k)}</textarea>' if kind == "long" else
               f'<input id="{k}" name="{k}" type="{kind}" maxlength="{LONGEST[k]}" autocomplete="{auto}" value="{old(k)}"{by}{need}>')
        return f'<label for="{k}">{label}</label>{note}{box}'

    def tick(k: str, text: str, must: bool = True) -> str:
        return (f'<label class="pick"><input type="checkbox" name="{k}" value="yes"{" required" if must else ""}'
                f'{" checked" if said.get(k) else ""}><span>{text}</span></label>')

    picks = "".join(f'<label class="pick"><input type="radio" name="kind" value="{k}" required{" checked" if said.get("kind") == k else ""}>'
                    f"<span>{v}</span></label>" for k, v in KINDS.items())
    return (
        f'<p>You don\'t need an account. A person reads every request. Nude or sexual pictures shown without agreement are gone within {URGENT_HOURS} hours.</p>'
        + (f'<p class="wrong" role="alert">{html.escape(wrong)}</p>' if wrong else "")
        + f'<form method="post" action="/remove-content"><fieldset><legend>What is it?</legend>{picks}</fieldset>'
        + field("link", "Where is it?", "The link to the post. No link? Write the person's @username and what the post is called.")
        + field("about", "What should be removed?", "For a post with several files, say which one.", "long")
        + field("name", "Your full name", auto="name")
        + field("email", "Your email", "We write to you here about this request only.", "email", auto="email")
        + "<h2>For copyright only</h2>"
        + field("work", "Your work that was copied", "What it is, and where the original can be seen.", "long", must=False)
        + field("address", "Your postal address", must=False, auto="street-address")
        + field("phone", "Your phone number", kind="tel", must=False, auto="tel")
        + tick("owner", "I own the copyright, or act for the owner. I say so under penalty of perjury.", must=False)
        + "<h2>Sign it</h2>"
        + tick("faith", "I honestly believe this was posted without agreement or permission, or breaks the law, and what I wrote is right.")
        + field("signature", "Your full name again, as your signature")
        + "<button>Send the request</button></form>")


def _wrong(said: dict) -> str:
    """What is missing, in words, or nothing."""
    if said.get("kind") not in KINDS:
        return "Choose what it is."
    for k, name in (("link", "where it is"), ("about", "what should be removed"), ("name", "your name"), ("signature", "your name as a signature")):
        if len(said.get(k, "")) < 2:
            return f"Write {name}."
    if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", said.get("email", "")):
        return "Write an email address we can answer."
    if not said.get("faith"):
        return "Tick the sentence above your signature."
    if said["kind"] == "copyright" and not (said.get("work") and said.get("address") and said.get("phone") and said.get("owner")):
        return "For copyright, US law also asks for the work that was copied, your address, your phone number and the ticked sentence."
    return ""


@router.get("/remove-content", response_class=HTMLResponse)
def ask_page() -> HTMLResponse:
    return _page("Ask us to remove something", _form())


@router.post("/remove-content", response_class=HTMLResponse)
async def ask(request: Request) -> HTMLResponse:
    from starlette.concurrency import run_in_threadpool
    raw = await request.body()
    if len(raw) > BODY_MAX:
        return _page("Ask us to remove something", _form(wrong="That is too long. Write it shorter."), 422)
    sent = parse_qs(raw.decode("utf-8", "replace"), max_num_fields=30)
    said = {k: v[0].strip()[:LONGEST.get(k, 3)] for k, v in sent.items() if k in LONGEST or k in ("owner", "faith")}
    wrong = _wrong(said)
    if wrong:
        return _page("Ask us to remove something", _form(said, wrong), 422)
    number = await run_in_threadpool(_save, said)
    urgent = said["kind"] in ("intimate", "child")
    return _page("We have your request", f"<p>Your number is <b>{number}</b>. Keep it.</p><p>"
                 + (f"We look at it first, and take it down within {URGENT_HOURS} hours if it is what you describe." if urgent else
                    "A person reads it and writes to your email.") + "</p>")


def _save(said: dict) -> str:
    db = backend.get().db
    number = f"R{_now():%y%m%d}-{secrets.token_hex(3).upper()}"
    urgent = said["kind"] in ("intimate", "child")
    found = re.search(r"/p/([A-Za-z0-9_-]{8,64})", said["link"]) or re.search(r"post/([A-Za-z0-9_-]{8,64})", said["link"])
    pid = found.group(1) if found and db.collection("publications").document(found.group(1)).get().exists else None
    db.collection("removal_requests").document(number).set({
        **{k: said.get(k, "") for k in LONGEST}, "owner": bool(said.get("owner")), "faith": True, "publication_id": pid,
        "status": "open", "urgent": urgent, "created_at": _now(), "due_at": _now() + timedelta(hours=URGENT_HOURS) if urgent else None})
    tell_staff(db, f"request_{number}")
    return number


def close(db, number: str, decision: str, note: str, by: str) -> dict:
    """What staff decided. Raises KeyError for a number that isn't there, ValueError when it was decided already."""
    ref = db.collection("removal_requests").document(number)

    @_fs().transactional
    def run(txn) -> dict:
        d = ref.get(transaction=txn).to_dict()
        if d is None:
            raise KeyError(number)
        if d["status"] != "open":
            raise ValueError("somebody already decided this one")
        txn.update(ref, {"status": decision, "note": note, "closed_by": by, "closed_at": _now(), "expire_at": _now() + timedelta(days=KEEP_DAYS)})
        return d

    return run(db.transaction())


def _words(text: str, request: Request) -> str:
    """A line starting with "# " is a heading, one with "- " a line of a list."""
    out = []
    for x in (line.strip() for line in legal.words(text, f"https://{request.url.netloc}").splitlines()):
        if x:
            out.append(f"<h2>{html.escape(x[2:])}</h2>" if x.startswith("# ") else f"<p>{html.escape(x.replace('- ', '• ', 1) if x.startswith('- ') else x)}</p>")
    return "".join(out)


DELETE_TEXT = """# In the app
Open {name}, then Settings, then Delete account. It is done at once.

# Without the app
Write to {contact_email} from the email you sign in with, and ask us to delete your account. We do it within 30 days and write back.

# What is deleted
Your name, email and username, your photo, your posts and their files, your comments and questions, who you follow and who follows you, your bookmarks, the people you blocked, and your phone's address for notifications.

# What stays, and for how long
- Safety copies of our servers: 30 days.
- Crash reports, which don't say who you are: 90 days.
- A record that an account was deleted, with a number instead of your name.
- Something we took down because it harms a child: one year, because the law asks for it.
- Files on your phone are yours. They go when you remove the app or delete them there."""

CHILD_TEXT = """# Our rule
{name} is only for people aged 18 and over. Nothing that sexualises, exploits or harms a child is allowed here: no pictures, videos, drawings, text or files made by a computer, and no attempt to contact a child for sex.

# How to tell us
In the app, open the menu of a post, comment, photo or person, choose Report, then "Harms a child". What you report is hidden while we look at it.
Without an account, use the page {site}/remove-content.
If a child is in danger now, call the police first: 911 in the United States, 112 in India.

# What we do
We take it down, close the account, and report it to the National Center for Missing & Exploited Children (NCMEC) as US law asks. We keep what the authorities may need for one year.

# Who to ask
Write to {contact_email} about child safety in {name}."""


@router.get("/delete-account", response_class=HTMLResponse)
def delete_page(request: Request) -> HTMLResponse:
    return _page("Delete your account", _words(DELETE_TEXT, request))


@router.get("/child-safety", response_class=HTMLResponse)
def child_page(request: Request) -> HTMLResponse:
    return _page("Child safety standards", _words(CHILD_TEXT, request))
