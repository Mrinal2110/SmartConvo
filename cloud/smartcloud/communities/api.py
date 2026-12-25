"""Communities endpoints, mounted under /v1/c on the helper's FastAPI app.

Every route reads the caller from a verified Firebase ID token (never from the request body), checks the
caller's role for the community on each call, and writes through Firestore transactions. Errors follow
one pattern: 401 not signed in, 403 signed in but not allowed, 404 missing or hidden (no existence
leaks), 409 conflict or duplicate, 422 invalid, 429 limit reached.
"""

import hashlib
import io
import json
import logging
import os
import uuid
import zipfile
from datetime import datetime, timedelta, timezone

from fastapi import APIRouter, Depends, Header, HTTPException, Path, Query, Request
from pydantic import BaseModel, Field

from ..auth import MAX_FILE_BODY, RateLimiter, require_app
from . import audit, backend, backs, brand, config, pdfread, pictures, rules, safety
from . import hashtags as tagrules

log = logging.getLogger("folenzo.communities")
router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])
jobs = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])  # called by Google's scheduler, not by a person

# Daily limits, the new-account window, strikes and the auto-hide threshold live in config.py (defaults there),
# so staff can change them from admin panel without a deploy.
REMOVED_HOLD_DAYS = 30    # a removed publication's file is kept this long, so a mistaken takedown can be undone
FEED_PAGE = 20
ID = r"^[A-Za-z0-9_-]+$"  # ids and usernames sent inside a call: never empty, no slash
NOTE_MAX = 600
# Reports from accounts younger than this still reach staff, but don't hide anything by themselves: otherwise a few
# accounts made this minute could take down any post.
URGENT = ("intimate", "minor")  # looked at first, within 48 hours (Take It Down Act), and hidden while it waits
URGENT_HOURS = 48
URGENT_HOURS_INDIA = 2  # for somebody in India who reports a nude or sexual picture (IT Rules, 3(2)(b), since 20 Feb 2026)
EVIDENCE_DAYS = 365       # what was taken down for harming a child is kept this long for the authorities (18 U.S.C. 2258A)
REPORTER_DAYS = 7  # also for break-out alarms (alarms.py)
REPLY_MAX = 2000


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _iso(value) -> str | None:
    return value.astimezone(timezone.utc).isoformat().replace("+00:00", "Z") if isinstance(value, datetime) else None


def _fs():
    from firebase_admin import firestore
    return firestore


# ---------------------------------------------------------------- caller

class Caller:
    def __init__(self, uid: str, anonymous: bool, moderator: bool, unverified: bool = False, official: bool = False, held: bool = False,
                 email: str = "", role: str = "", name: str = "", provider: str = "", signed_in: float = 0):
        self.uid, self.anonymous, self.moderator, self.unverified = uid, anonymous, moderator, unverified
        # Verified email and staff role claim, only used to recognise folenzo admins for admin-only app features.
        self.email, self.role = email, role
        # What the sign-in itself says: the account's name, and google.com or password.
        self.name, self.provider = name, provider
        self.signed_in = signed_in  # when, in seconds
        # Set only by the admin panel API (admin/official.py) for folenzo's own content: no daily limits.
        self.official = official
        # Posting as folenzo without being an admin: a file nobody could open still waits for staff.
        self.held = held


# Far above what a person does in the app; it only stops a script.
_per_account = RateLimiter(per_minute=float(os.environ.get("SC_ACCOUNT_PER_MINUTE", "300")), burst=int(os.environ.get("SC_ACCOUNT_BURST", "150")))


def caller(authorization: str | None = Header(default=None)) -> Caller:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(401, "sign in first")
    from firebase_admin import auth
    try:
        claims = auth.verify_id_token(authorization[7:], app=backend.get().app, check_revoked=True)
    except auth.UserDisabledError:
        raise HTTPException(403, "this account is blocked")
    except Exception:
        raise HTTPException(401, "sign-in expired, sign in again")
    if not _per_account.allow(claims["uid"]):
        raise HTTPException(429, "too many requests, try again in a minute")
    provider = (claims.get("firebase") or {}).get("sign_in_provider", "")
    # Google, or email and password (0.9.0); no guests. SC_SIGN_IN_PROVIDERS can narrow it.
    allowed = {p.strip() for p in os.environ.get("SC_SIGN_IN_PROVIDERS", "google.com,password").split(",") if p.strip()}
    if provider not in allowed:
        raise HTTPException(403, "sign in with Google or your email")
    unverified = (provider == "password" and not claims.get("email_verified", False)
                  and not os.environ.get("SC_ALLOW_UNVERIFIED"))
    email = str(claims.get("email") or "").lower() if claims.get("email_verified") else ""
    return Caller(claims["uid"], provider == "anonymous", _moderates(claims), unverified,
                  email=email, role=str(claims.get("role") or ""), name=str(claims.get("name") or ""), provider=provider,
                  signed_in=float(claims.get("auth_time", 0)))


def _moderates(claims: dict) -> bool:
    """The token's word is not enough: the panel's own checks decide (admin/auth.py), so taking a role away in the panel
    works here on the next call too."""
    if not claims.get("moderator"):
        return False
    from ..admin.auth import MODERATORS, staff_role
    try:
        return staff_role(claims) in MODERATORS
    except HTTPException:
        return False


def full_account(c: Caller = Depends(caller)) -> Caller:
    """Creating and publishing need a real account (phone or Google), not a guest one."""
    if c.anonymous:
        raise HTTPException(403, "sign in with your Google account or email to publish")
    # Email accounts take part in Community once the address is confirmed (keeps throwaway accounts out).
    if c.unverified:
        raise HTTPException(403, "confirm your email first: open the link we sent you")
    return c


def publishing_open() -> None:
    """Staff can pause new communities and publications from admin panel (config/switches)."""
    if config.get("switches")["publishing_paused"]:
        raise HTTPException(503, "publishing is paused for maintenance, try again later")


def moderator(c: Caller = Depends(caller)) -> Caller:
    if not c.moderator:
        raise HTTPException(403, "moderators only")
    from ..admin.auth import too_old
    if too_old(c.signed_in):
        raise HTTPException(401, "sign in again")
    return c


def _profile(db, uid: str) -> dict:
    """users/{uid}: account age (from Firebase Auth, read once) and strikes from upheld reports."""
    ref = db.collection("users").document(uid)
    snap = ref.get()
    have = snap.to_dict() or {}
    if have.get("created_at"):
        return have
    from firebase_admin import auth
    created = _now()
    try:
        ms = auth.get_user(uid, app=backend.get().app).user_metadata.creation_timestamp
        if ms:
            created = datetime.fromtimestamp(ms / 1000, timezone.utc)
    except Exception:
        pass
    data = {"created_at": created, "strikes": have.get("strikes", 0)}
    ref.set(data, merge=True)
    return {**have, **data}


OFFICIAL_LIMIT = 500  # folenzo's own content, posted by staff from the Console


def usernames(db, uids) -> dict[str, str | None]:
    """The @username each account has now, by uid. An account that is gone has none, so its old name is shown."""
    refs = [db.collection("users").document(u) for u in dict.fromkeys(uids)]
    return {s.id: (s.to_dict() or {}).get("username") for s in (db.get_all(refs) if refs else [])}


def shown_name(d: dict) -> str:
    """The name others see on a profile, comments and questions: the full one (Bru, 22 Dec; it was the first name)."""
    return " ".join((d.get("name") or "").split()) or "Reader"


def _limit_for(profile: dict, kind: str) -> int:
    created = profile.get("created_at") or _now()
    m = config.get("moderation")
    new = (_now() - created) < timedelta(days=m["new_account_days"]) or profile.get("strikes", 0) >= m["strict_after_strikes"]
    return (m["limits_new"] if new else m["limits_old"])[kind]


def _counter_ref(db, uid: str, kind: str):
    return db.collection("counters").document(f"{uid}_{kind}_{_now():%Y%m%d}")


def _take(txn, ref, snap, limit: int) -> None:
    """Inside a transaction (after all reads): count one more, or 429 when today's limit is used."""
    n = (snap.to_dict() or {}).get("n", 0) if snap.exists else 0
    if n >= limit:
        raise HTTPException(429, "daily limit reached, try again tomorrow")
    txn.set(ref, {"n": n + 1, "expire_at": _now() + timedelta(days=2)}, merge=True)


OPENED_MB = 3000  # what one person can fetch in a day, counted in MB; a small file counts as one


def _take_mb(db, uid: str, size: int | None) -> None:
    """Counts a file on its way to a phone against the person's day."""
    ref, mb = _counter_ref(db, uid, "opened"), 1 + (size or 0) // 1_000_000

    @_fs().transactional
    def run(txn) -> None:
        n = (ref.get(transaction=txn).to_dict() or {}).get("n", 0)
        if n + mb > OPENED_MB:
            raise HTTPException(429, "you have opened a great many files today, try again tomorrow")
        txn.set(ref, {"n": n + mb, "expire_at": _now() + timedelta(days=2)}, merge=True)

    run(db.transaction())


def _request_ref(db, uid: str, request_id: str | None):
    if not request_id:
        return None
    return db.collection("requests").document(hashlib.sha256(f"{uid}:{request_id}".encode()).hexdigest()[:40])


def _replay(snap) -> dict | None:
    return json.loads(snap.to_dict()["response"]) if snap is not None and snap.exists else None


def _remember(txn, ref, response: dict) -> dict:
    if ref is not None:
        txn.set(ref, {"response": json.dumps(response), "expire_at": _now() + timedelta(days=7)})
    return response


# ---------------------------------------------------------------- shapes

# A community's card: a colour and a drawn background, chosen from these (round 4, 23 Dec). The phone draws both.
CARD_COLOURS = ("rose", "apricot", "butter", "leaf", "sea", "sky", "lilac", "stone")
CARD_ART = ("plain", "leaves", "books", "hills", "waves", "sums", "letters", "town", "stars")
COLOUR_PATTERN = "^(" + "|".join(CARD_COLOURS) + ")$"
ART_PATTERN = "^(" + "|".join(CARD_ART) + ")$"


def card_of(cid: str, d: dict) -> dict:
    """The card its owner chose. One made before there were cards has the same card every time, by its id."""
    n = int(hashlib.sha256(cid.encode()).hexdigest()[:8], 16)
    return {"colour": d.get("card_colour") or CARD_COLOURS[n % len(CARD_COLOURS)],
            "art": d.get("card_art") or CARD_ART[1 + n // 8 % (len(CARD_ART) - 1)]}


def community_out(cid: str, d: dict, following: bool | None = None) -> dict:
    out = {"id": cid, "handle": d["handle"] or d.get("username") or "", "personal": bool(d.get("personal")),
           "name": d["name"], "description": d.get("description", ""),
           "kind": d.get("kind", "other"),
           "verified": bool(d.get("verified")), "followers": d.get("followers", 0),
           "publications": d.get("publications", 0), "created_at": _iso(d.get("created_at")),
           # The poster's upload time (None: no poster); GET /communities/{cid}/poster gives the picture.
           "poster_at": _iso(d.get("poster_at")), "poster_ratio": d.get("poster_ratio"),
           # What readers may do with new posts here, and whether the owner has promised the right to share.
           "allow_ask": d.get("allow_ask", True), "allow_saving": bool(d.get("allow_saving")),
           "rights_confirmed": bool(d.get("rights_confirmed_at")), "card": card_of(cid, d)}
    if following is not None:
        out["following"] = following
    return out


# The kinds of community (Bru, 22 Dec: today's list and the new design's together).
KINDS = ("school", "government", "company", "residents", "club", "books", "coaching", "society", "other")
KIND_PATTERN = "^(" + "|".join(KINDS) + ")$"
MAX_FILES = 5  # files in one post (Master, 20 Dec): the main file plus up to 4 more


def blob_paths(p: dict) -> list[str]:
    """Every stored file of an upload: the main file, then the extra files of a multi-file post."""
    return [x for x in [p.get("storage_path")] + [f.get("storage_path") for f in (p.get("files") or [])] if x]


def all_paths(pid: str, p: dict) -> list[str]:
    """Everything stored for a post: its files, the text read from them (blocks.json), the cover picture and what its web
    pages bring along (supplies)."""
    base = f"communities/{p['community_id']}/publications/{pid}"
    return list(dict.fromkeys([*blob_paths(p), f"{base}/blocks.json", p.get("cover_path") or f"{base}/cover",
                               *(f"{base}/supplies-{k[1:]}" for k in sorted(p.get("supplies") or {}))]))


def files_out(d: dict) -> list[dict]:
    """The post's files in order. File 0 is the main file (its name is the title); 1-4 are the extra files."""
    if d.get("kind") != "file":
        return []
    views, words = d.get("file_views") or {}, d.get("file_keywords") or {}
    rows = [{"name": d.get("title", ""), "mime": d.get("mime"), "size": d.get("size"), "pages": d.get("pages")}]
    rows += [{k: f.get(k, "" if k == "name" else None) for k in ("name", "mime", "size", "pages")} for f in d.get("files") or []]
    counted, talk = d.get("file_words") or {}, d.get("file_comments") or {}
    others = sum(max(0, n) for n in talk.values())  # the main file has the rest of the post's comments
    facts, kept = d.get("file_facts") or {}, d.get("file_saves")
    # views: how many people opened the file. keywords: that file's own, best first (empty for a scan).
    # words: how long it is (null: a scan, or a post from before they were counted). tables, pictures: null when not
    # known. saves: how many people have the file in My Space (every file of a post, for saves before 22 Dec).
    return [{"index": i, **f, "views": max(0, views.get(f"f{i}", 0)), "keywords": words.get(f"f{i}") or [],
             "words": counted.get(f"f{i}") or None,
             **{k: (facts.get(f"f{i}") or {}).get(k) for k in ("tables", "pictures")},
             "saves": max(0, d.get("saves", 0) if kept is None else kept.get(f"f{i}", 0)),
             "gone": f"f{i}" in (d.get("files_gone") or {}),  # the publisher deleted it; the post stays
             "comments": max(0, talk.get(f"f{i}", 0) if i else d.get("discussions", 0) - others)}
            for i, f in enumerate(rows)]


def still_there(p: dict, file: int) -> None:
    """A file its publisher deleted can't be opened, downloaded or saved any more, while the post stays (Bru, 22 Dec)."""
    if f"f{file}" in (p.get("files_gone") or {}):
        raise HTTPException(410, "this file is no longer available")


def publication_out(pid: str, d: dict) -> dict:
    return {"id": pid, "community_id": d["community_id"], "community_handle": d.get("community_handle"),
            "community_name": d.get("community_name"), "verified": bool(d.get("verified")),
            # Posted on the person's own page: the handle is their @username and the name is theirs.
            "personal": bool(d.get("personal")),
            "title": d["title"], "kind": d["kind"], "mime": d.get("mime"), "size": d.get("size"),
            "sha256": d.get("sha256"), "status": d["status"], "published_at": _iso(d.get("published_at")),
            "document_date": d.get("document_date"),
            # The publisher's choice: readers may keep a copy in their own library (offline). Off unless chosen.
            "allow_saving": bool(d.get("allow_saving")),
            # Readers may chat with it. On unless the publisher turned it off.
            "allow_ask": d.get("allow_ask", True),
            "category": d.get("category", "other"), "description": d.get("description", ""),
            "pages": d.get("pages"), "contents": d.get("contents") or [],
            "has_cover": bool(d.get("cover_path")), "allow_discussions": d.get("allow_discussions", True),
            "pinned_until": _iso(d.get("pinned_until")), "notify": d.get("notify", True),
            "discussions": d.get("discussions", 0), "saves": d.get("saves", 0),
            "reactions": d.get("reactions") or {},
            # The bulb (Useful) and Repost counts (round 1, 20 Dec).
            "useful": max(0, d.get("useful", 0)), "reposts": max(0, d.get("reposts", 0)),
            "files": files_out(d), "main_file": d.get("main_file", 0),
            "my_hashtag": d.get("my_hashtag"),  # the poster's own hashtag it was posted in, if any
            # The words the cloud found in the post (title, description, the document): search words.
            "keywords": (d.get("keywords") or [])[:12],
            # The post's hashtags (folded: "study notes"; the phone writes #StudyNotes).
            "hashtags": d.get("hashtags") or []}


def _community(db, cid: str, include_hidden: bool = False) -> dict:
    snap = db.collection("communities").document(cid).get()
    if not snap.exists:
        raise HTTPException(404, "community not found")
    d = snap.to_dict()
    if d.get("status") != "active" and not include_hidden:
        raise HTTPException(404, "community not found")
    return d


def still_up(db, rows: list[tuple[str, dict]]) -> list[tuple[str, dict]]:
    """[rows] (post id, post) without the posts of a community or page that staff took down: those stay "ready" themselves."""
    refs = [db.collection("communities").document(i) for i in {d["community_id"] for _, d in rows}]
    up = {s.id for s in (db.get_all(refs, ["status"]) if refs else []) if (s.to_dict() or {}).get("status") == "active"}
    return [r for r in rows if r[1]["community_id"] in up]


def _is_admin(d: dict, uid: str) -> bool:
    return uid == d.get("owner_uid") or uid in (d.get("admins") or [])


def _name_ref(db, name: str):
    """Where a community's name is held, so two can't have the same one. Capitals, spaces and punctuation don't make a
    name different."""
    plain = "".join(ch for ch in name.casefold() if ch.isalnum()) or name.casefold()
    return db.collection("community_names").document(hashlib.sha256(plain.encode()).hexdigest()[:32])


def _name_taken(db, name: str, holder: dict | None) -> bool:
    """[holder]: what [_name_ref] holds. A community that was removed gives its name back. Communities made before
    names were held are found by their name."""
    if holder:
        d = db.collection("communities").document(holder["community_id"]).get().to_dict() or {}
        if d.get("status") in ("active", "hidden"):
            return True
    same = db.collection("communities").where(filter=_fs().FieldFilter("name_lc", "==", name.lower())).limit(20).stream()
    return any((s.to_dict() or {}).get("status") in ("active", "hidden") for s in same)


def _name_free(db, name: str) -> bool:
    return not _name_taken(db, name, _name_ref(db, name).get().to_dict())


def _follows(db, uid: str, cid: str) -> bool:
    return db.collection("follows").document(f"{uid}_{cid}").get().exists


# ---------------------------------------------------------------- communities

class CommunityIn(BaseModel):
    handle: str = Field(default="", max_length=31)  # empty: made from the name (communities show only a name)
    name: str = Field(min_length=2, max_length=80)
    description: str = Field(default="", max_length=500)
    kind: str = Field(default="other", pattern=KIND_PATTERN)
    colour: str | None = Field(default=None, pattern=COLOUR_PATTERN)
    art: str | None = Field(default=None, pattern=ART_PATTERN)
    # Asked once when the community is made (round 3, 21 Dec), so a post needs only a description and files.
    role: str = Field(default="", max_length=80)    # who this person is in the group, e.g. "teacher"
    proof: str = Field(default="", max_length=200)  # official website or email, for staff to check
    allow_ask: bool = True
    allow_saving: bool = False
    rights_confirmed: bool = False                  # "I'll post only documents this group wrote or may share"
    request_id: str | None = Field(default=None, max_length=64)


def _verified_names(db) -> list[str]:
    names = []
    for s in db.collection("communities").where(filter=_fs().FieldFilter("verified", "==", True)).limit(500).stream():
        d = s.to_dict()
        names += [d["handle"], d["name"]]
    return names


@router.get("/community-names")
def community_name(name: str = Query(max_length=80), c: Caller = Depends(caller)) -> dict:
    """While a community's name is typed: "free", "taken" (with one that is free, when there is one), "near" a verified one, or
    "bad". The final say is still POST /communities."""
    name = " ".join(name.split())
    if len(name) < 2 or rules.abusive(name):
        return {"name": name, "state": "bad"}
    db = backend.get().db
    near = [] if c.moderator else _verified_names(db)
    if rules.imitates(name, near):
        return {"name": name, "state": "near"}
    if _name_free(db, name):
        return {"name": name, "state": "free"}
    place = (db.collection("users").document(c.uid).get().to_dict() or {}).get("place", "").split(",")[0].strip()
    for end in (place, str(_now().year), *map(str, range(2, 6))):
        other = f"{name} {end}"
        if end and len(other) <= 80 and not rules.imitates(other, near) and _name_free(db, other):
            return {"name": name, "state": "taken", "try": other}
    return {"name": name, "state": "taken"}


@router.post("/communities", status_code=201, dependencies=[Depends(publishing_open)])
def create_community(body: CommunityIn, c: Caller = Depends(full_account)) -> dict:
    db = backend.get().db
    named_only = not body.handle.strip()
    handle = rules.handle_from_name(body.name, uuid.uuid4().hex[:5]) if named_only else rules.clean_handle(body.handle)
    problem = rules.handle_problem(handle, official=c.official or named_only)
    if problem:
        raise HTTPException(422, problem)
    name = " ".join(body.name.split())
    if rules.abusive(name) or rules.abusive(body.description) or rules.abusive(body.role):
        raise HTTPException(422, "choose a different name")
    if body.proof.strip() and not rules.official_link(body.proof):
        raise HTTPException(422, "the official link is a website or an email address")
    if not c.moderator:
        copied = (not named_only and rules.imitates(handle, _verified_names(db))) or rules.imitates(name, _verified_names(db))
        if copied:
            raise HTTPException(409, "too close to a verified community's name")
    _profile(db, c.uid)
    # folenzo's own, made by staff, can be any number (Bru, 25 Dec). Everyone else has the panel's "Communities per person".
    limit = None if c.official else config.get("moderation")["communities_total"]
    cid = uuid.uuid4().hex[:20]
    handle_ref = db.collection("handles").document(handle)
    name_ref = _name_ref(db, name)
    community_ref = db.collection("communities").document(cid)
    req = _request_ref(db, c.uid, body.request_id)
    fs = _fs()

    @fs.transactional
    def run(txn):
        done = _replay(req.get(transaction=txn)) if req else None
        if done:
            return done
        if handle_ref.get(transaction=txn).exists:  # handles are never reused, even after deletion
            raise HTTPException(409, "this handle is taken")
        if _name_taken(db, name, name_ref.get(transaction=txn).to_dict()):
            raise HTTPException(409, "another community has this name, choose a different one")
        if limit is not None:
            # Also the ones that were taken down, so removing one doesn't give a new try.
            made = db.collection("communities").where(filter=fs.FieldFilter("owner_uid", "==", c.uid)).limit(limit + 2)
            if sum(1 for s in made.stream(transaction=txn) if not (s.to_dict() or {}).get("personal")) >= limit:
                raise HTTPException(429, f"you can make {limit} {'community' if limit == 1 else 'communities'} for now")
        now = _now()
        data = {"handle": handle, "name": name, "name_lc": name.lower(), "description": body.description.strip(),
                "search_words": rules.search_words(name, handle), "owner_uid": c.uid, "admins": [], "kind": body.kind,
                "verified": False, "followers": 0, "publications": 0, "reports": 0, "status": "active",
                "created_at": now, "allow_ask": body.allow_ask, "allow_saving": body.allow_saving}
        data.update({k: v for k, v in (("card_colour", body.colour), ("card_art", body.art)) if v})
        if body.rights_confirmed:
            data.update(rights_confirmed_at=now, rights_confirmed_by=c.uid)
        txn.set(handle_ref, {"community_id": cid, "created_at": now})
        txn.set(name_ref, {"community_id": cid, "created_at": now})
        txn.set(community_ref, data)
        if body.role.strip() or body.proof.strip():
            # Kept apart from the community's own record, which phones may read directly: only staff see these.
            txn.set(db.collection("community_checks").document(cid),
                    {"role": " ".join(body.role.split()), "proof": body.proof.strip(), "by": c.uid, "created_at": now})
        return _remember(txn, req, {"community": community_out(cid, data), "topic": f"c_{cid}"})

    return run(db.transaction())


@router.get("/communities/{cid}")
def get_community(cid: str, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    d = _community(db, cid)
    if d.get("personal") and d["owner_uid"] in blocks.hidden(db, c.uid):
        raise HTTPException(404, "community not found")
    out = community_out(cid, d, _follows(db, c.uid, cid))
    if _is_admin(d, c.uid):  # "You: Staff", only for the people who run it
        check = db.collection("community_checks").document(cid).get().to_dict() or {}
        out["your_role"] = check.get("role", "") if check.get("by") == c.uid else ""
    out["role"] = "owner" if c.uid == d["owner_uid"] else "admin" if c.uid in d.get("admins", []) else "reader"
    out["owner"] = None if d.get("personal") else usernames(db, [d["owner_uid"]]).get(d["owner_uid"])
    # Its posts come to me because I follow the person who owns it (and I haven't stopped this one).
    from .people import follows_through_owner
    out["through_person"] = follows_through_owner(db, c.uid, d["owner_uid"], cid)
    return out


@router.get("/handles/{handle}")
def by_handle(handle: str, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    snap = db.collection("handles").document(rules.clean_handle(handle)[:31]).get()
    if not snap.exists or "community_id" not in snap.to_dict():
        raise HTTPException(404, "community not found")
    return get_community(snap.to_dict()["community_id"], c)


@router.get("/search")
def search(q: str = Query(min_length=1, max_length=60), c: Caller = Depends(caller)) -> dict:
    """Firestore only: handle prefix, name prefix, and word-prefix match. Verified first, then followers."""
    db = backend.get().db
    fs = _fs()
    col = db.collection("communities")
    found: dict[str, dict] = {}
    term = rules.clean_handle(q)
    if term:
        for field, value in (("handle", term.replace(" ", "_")), ("name_lc", " ".join(q.lower().split()))):
            query = col.where(filter=fs.FieldFilter(field, ">=", value)).where(
                filter=fs.FieldFilter(field, "<", value + "")).limit(20)
            for s in query.stream():
                found[s.id] = s.to_dict()
    words = rules.query_words(q)
    if words:
        for s in col.where(filter=fs.FieldFilter("search_words", "array_contains", words[0])).limit(50).stream():
            d = s.to_dict()
            if all(w in d.get("search_words", []) for w in words[1:]):
                found[s.id] = d
    items = [(cid, d) for cid, d in found.items() if d.get("status") == "active"]
    items.sort(key=lambda x: (not x[1].get("verified"), -x[1].get("followers", 0), x[1]["handle"]))
    return {"results": [community_out(cid, d) for cid, d in items[:20]]}


class AdminIn(BaseModel):
    uid: str = Field(pattern=ID, max_length=128)


@router.post("/communities/{cid}/admins")
def add_admin(cid: str, body: AdminIn, c: Caller = Depends(full_account)) -> dict:
    db = backend.get().db
    d = _community(db, cid)
    if c.uid != d["owner_uid"]:
        raise HTTPException(403, "only the owner can add admins")
    if not _follows(db, body.uid, cid):
        raise HTTPException(422, "an admin must follow the community first")
    db.collection("communities").document(cid).update({"admins": _fs().ArrayUnion([body.uid])})
    return {"ok": True}


@router.delete("/communities/{cid}/admins/{uid}")
def remove_admin(cid: str, uid: str, c: Caller = Depends(full_account)) -> dict:
    db = backend.get().db
    d = _community(db, cid)
    if c.uid != d["owner_uid"] and c.uid != uid:
        raise HTTPException(403, "only the owner can remove admins")
    db.collection("communities").document(cid).update({"admins": _fs().ArrayRemove([uid])})
    return {"ok": True}


# ---------------------------------------------------------------- follow

class FollowIn(BaseModel):
    muted: bool = False


@router.put("/communities/{cid}/follow")
def follow(cid: str, body: FollowIn | None = None, c: Caller = Depends(full_account), post: str | None = None,
           hashtag: str | None = None) -> dict:
    """[post], [hashtag]: what brought them here (numbers.py)."""
    from . import numbers
    db = backend.get().db
    came = numbers.source(db, cid, post, hashtag)
    fs = _fs()
    cref = db.collection("communities").document(cid)
    fref = db.collection("follows").document(f"{c.uid}_{cid}")
    muted = bool(body and body.muted)

    @fs.transactional
    def run(txn):
        csnap = cref.get(transaction=txn)
        if not csnap.exists or csnap.to_dict().get("status") != "active":
            raise HTTPException(404, "community not found")
        if csnap.to_dict().get("personal"):
            raise HTTPException(422, "this is a person's own page: follow the person")
        fsnap = fref.get(transaction=txn)
        there = numbers.post_there(txn, db, came)
        txn.delete(db.collection("follow_skips").document(f"{c.uid}_{cid}"))
        if fsnap.exists:
            txn.update(fref, {"muted": muted})
        else:
            row = {"uid": c.uid, "community_id": cid, "muted": muted, "created_at": _now(), **came}
            txn.set(fref, row)
            txn.update(cref, {"followers": fs.Increment(1)})
            numbers.arrived(txn, db, cid, row, +1, there)
        return {"following": True, "muted": muted, "topic": f"c_{cid}"}

    return run(db.transaction())


@router.delete("/communities/{cid}/follow")
def unfollow(cid: str, c: Caller = Depends(caller)) -> dict:
    """Stops this community's posts, also when they come because I follow its owner: I keep following the person and
    their other communities."""
    db = backend.get().db
    from . import numbers
    from .people import skip_community
    skip_community(db, c.uid, cid)
    fs = _fs()
    cref = db.collection("communities").document(cid)
    fref = db.collection("follows").document(f"{c.uid}_{cid}")

    @fs.transactional
    def run(txn):
        fsnap = fref.get(transaction=txn)
        csnap = cref.get(transaction=txn)
        there = numbers.post_there(txn, db, fsnap.to_dict() or {})
        if fsnap.exists:
            txn.delete(fref)
            numbers.arrived(txn, db, cid, fsnap.to_dict(), -1, there)
            if csnap.exists:
                txn.update(cref, {"followers": fs.Increment(-1)})
            d = csnap.to_dict() or {}
            if c.uid in (d.get("admins") or []):
                txn.update(cref, {"admins": fs.ArrayRemove([c.uid])})
        return {"following": False, "topic": f"c_{cid}"}

    return run(db.transaction())


@router.get("/me/following")
def following(c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    out = []
    for s in db.collection("follows").where(filter=_fs().FieldFilter("uid", "==", c.uid)).limit(500).stream():
        f = s.to_dict()
        snap = db.collection("communities").document(f["community_id"]).get()
        if snap.exists and snap.to_dict().get("status") == "active":
            item = community_out(snap.id, snap.to_dict(), True)
            item["muted"] = f.get("muted", False)
            out.append(item)
    owned = [s for s in db.collection("communities").where(filter=_fs().FieldFilter("owner_uid", "==", c.uid)).limit(50).stream()
             if not s.to_dict().get("personal")]
    return {"following": out, "owned": [community_out(s.id, s.to_dict()) for s in owned
                                        if s.to_dict().get("status") == "active"],
            # "2 of 3": every community this account made counts, also ones that were taken down.
            "made": len(owned), "communities_total": config.get("moderation")["communities_total"]}


# ---------------------------------------------------------------- feed

@router.get("/feed")
def feed(before: str | None = Query(default=None, max_length=40), limit: int = Query(default=FEED_PAGE, ge=1, le=50),
         c: Caller = Depends(caller)) -> dict:
    """Built on read: no per-follower copies, so a big publisher costs the same to post as a small one."""
    db = backend.get().db
    fs = _fs()
    ids = [s.to_dict()["community_id"] for s in
           db.collection("follows").where(filter=fs.FieldFilter("uid", "==", c.uid)).limit(500).stream()]
    # People you follow bring their communities with them (0.9.6).
    from .people import followed_people_communities
    ids = list(dict.fromkeys(ids + followed_people_communities(db, c.uid)))
    cutoff = None
    if before:
        try:
            cutoff = datetime.fromisoformat(before.replace("Z", "+00:00"))
        except ValueError:
            raise HTTPException(422, "before must be an ISO time")
    items = []
    for i in range(0, len(ids), 30):  # Firestore "in" takes up to 30 values
        q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "in", ids[i:i + 30]))
             .where(filter=fs.FieldFilter("status", "==", "ready")))
        if cutoff:
            q = q.where(filter=fs.FieldFilter("published_at", "<", cutoff))
        q = q.order_by("published_at", direction=fs.Query.DESCENDING).limit(limit + 1)  # +1: is there more?
        items += [(s.id, s.to_dict()) for s in q.stream()]
    items.sort(key=lambda x: (x[1]["published_at"], x[0]), reverse=True)
    page = items[:limit]
    nxt = _iso(page[-1][1]["published_at"]) if len(items) > limit else None
    away = blocks.hidden(db, c.uid)
    return {"items": [publication_out(pid, d) for pid, d in still_up(db, page) if d.get("author_uid") not in away], "next_before": nxt}


KEYWORDS_EVERY = timedelta(hours=6)
_keywords_checked: list[datetime] = []


def _ensure_keywords(db) -> None:
    """Posts that have no search keywords yet (published before keyword search, or written straight into the
    database) get them, at most every few hours, in the background with the service's own access."""
    now = _now()
    if _keywords_checked and now - _keywords_checked[-1] < KEYWORDS_EVERY:
        return
    _keywords_checked.append(now)
    marker = db.collection("config").document("keywords_index")
    from . import reindex
    was = marker.get().to_dict() or {}
    if was.get("last_run") is not None and now - was["last_run"] < KEYWORDS_EVERY and was.get("rules") == reindex.RULES:
        return
    marker.set({"last_run": now, "rules": reindex.RULES}, merge=True)

    def run():
        try:
            log.info("keywords reindex: %s", reindex.run())
        except Exception as e:
            log.warning("keywords reindex failed: %s", e)
    import threading
    work = threading.Thread(target=run, daemon=True)
    work.start()
    if was.get("rules") != reindex.RULES:
        work.join(8)  # once after the rules change, so this very answer already has the older posts


def _post_top(db, cid: str) -> dict | None:
    """What the round face at the top of a post needs: the community's card, or when the person's photo changed (none: the
    phone writes their initials). None: the page or community isn't up."""
    d = db.collection("communities").document(cid).get().to_dict() or {}
    if d.get("status") != "active":
        return None
    if not d.get("personal"):
        return {"card": card_of(cid, d)}
    who = db.collection("users").document(d["owner_uid"]).get().to_dict() or {}
    return {"photo_at": None if who.get("photo_hidden") else _iso(who.get("photo_at"))}


@router.get("/posts")
def posts_by_keyword(keywords: str = Query(default="", max_length=900),
                     before: str | None = Query(default=None, max_length=40),
                     limit: int = Query(default=60, ge=1, le=60), c: Caller = Depends(caller)) -> dict:
    """Keyword (hashtag) search over every published post, not only popular or verified ones: newest first, each
    with the keywords it matched, a page at a time ([before]: the previous page's next_before). The keywords come
    from the person's own picks on the phone and are not stored. With no keywords sent: every post, newest first."""
    wanted = rules.keyword_list(keywords)
    if keywords.strip() and not wanted:
        return {"items": [], "next_before": None}
    look_for = tagrules.asked(wanted)

    def matched(d: dict) -> list[str]:
        have = set(d.get("keywords") or [])
        hit = {w for k, sent in look_for.items() if k in have for w in sent}
        return [k for k in wanted if k in hit]

    db = backend.get().db
    fs = _fs()
    from . import access
    free = access.preview_limit(db, c)
    if free is not None:
        if before:
            return {"items": [], "next_before": None, "locked": True}
        limit = free
    q = db.collection("publications").where(filter=fs.FieldFilter("status", "==", "ready"))
    if wanted:
        _ensure_keywords(db)
        q = q.where(filter=fs.FieldFilter("keywords", "array_contains_any", list(look_for)))
    if before:
        try:
            q = q.where(filter=fs.FieldFilter("published_at", "<", datetime.fromisoformat(before.replace("Z", "+00:00"))))
        except ValueError:
            raise HTTPException(422, "bad before")
    raw = list(q.order_by("published_at", direction=fs.Query.DESCENDING).limit(limit + 1).stream())
    nxt = _iso(raw[limit - 1].to_dict()["published_at"]) if len(raw) > limit else None
    raw = raw[:limit]
    items = []
    tops: dict[str, dict | None] = {}
    away = blocks.hidden(db, c.uid)
    for s in raw:
        d = s.to_dict()
        if d.get("author_uid") in away:
            continue
        if d["community_id"] not in tops:
            tops[d["community_id"]] = _post_top(db, d["community_id"])
        top = tops[d["community_id"]]
        if top is None:
            continue  # hidden or removed community
        items.append(publication_out(s.id, d) | {"matched": matched(d)} | top)
    if free is not None:  # "locked": there is more, and it opens with the details
        seen = access.take_preview(db, c.uid, [i["id"] for i in items], free)
        shown = [i for i in items if i["id"] in seen]
        cut = len(shown) < len(items) or nxt is not None
        # Newer posts may have pushed the ones they were already shown out of the page above: those stay.
        for pid in seen - {i["id"] for i in shown}:
            d = db.collection("publications").document(pid).get().to_dict() or {}
            if d.get("status") != "ready" or d.get("author_uid") in away or (wanted and not matched(d)):
                continue
            top = _post_top(db, d["community_id"])
            if top is not None:
                shown.append(publication_out(pid, d) | {"matched": matched(d)} | top)
        shown.sort(key=lambda i: i["published_at"] or "", reverse=True)
        return {"items": shown, "next_before": None, "locked": cut}
    return {"items": items, "next_before": nxt, "locked": False}


@router.get("/communities/{cid}/publications")
def community_publications(cid: str, before: str | None = Query(default=None, max_length=40),
                           c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    fs = _fs()
    d = _community(db, cid)
    q = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", cid))
         .where(filter=fs.FieldFilter("status", "==", "ready")))
    if before:
        try:
            q = q.where(filter=fs.FieldFilter("published_at", "<", datetime.fromisoformat(before.replace("Z", "+00:00"))))
        except ValueError:
            raise HTTPException(422, "before must be a time from a previous page")
    rows = [(s.id, s.to_dict()) for s in q.order_by("published_at", direction=fs.Query.DESCENDING).limit(FEED_PAGE + 1).stream()]
    now = _now()
    page = rows[:FEED_PAGE]
    if not before:  # a pinned notice leads the first page until its date passes
        page.sort(key=lambda r: not (r[1].get("pinned_until") and r[1]["pinned_until"] > now))
    away = blocks.hidden(db, c.uid)
    out = {"items": [publication_out(pid, p) for pid, p in page if p.get("author_uid") not in away],
           "next_before": _iso(rows[FEED_PAGE - 1][1]["published_at"]) if len(rows) > FEED_PAGE else None}  # noqa: E501
    if _is_admin(d, c.uid):  # drafts stay visible to the people who can finish them
        drafts = (db.collection("publications").where(filter=fs.FieldFilter("community_id", "==", cid))
                  .where(filter=fs.FieldFilter("status", "==", "draft")).limit(20).stream())
        out["drafts"] = [publication_out(s.id, s.to_dict()) for s in drafts]
    return out


# ---------------------------------------------------------------- publish

class ContentsIn(BaseModel):
    title: str = Field(min_length=1, max_length=120)
    page: int | None = Field(default=None, ge=1, le=5000)


class FileIn(BaseModel):
    """One extra file of a multi-file post (the first file is described by the post's own fields)."""
    name: str = Field(min_length=1, max_length=140)
    mime: str = Field(max_length=100)
    size: int = Field(ge=1)
    sha256: str = Field(pattern="^[0-9a-f]{64}$")
    pages: int | None = Field(default=None, ge=1, le=5000)


class PublicationIn(BaseModel):
    # Empty: the title comes from the file's name, or a text update's first words (round 3: a post asks only for a
    # description and files).
    title: str = Field(default="", max_length=140)
    file_name: str = Field(default="", max_length=200)
    kind: str = Field(pattern="^(file|text)$")
    text: str | None = Field(default=None, max_length=rules.MAX_TEXT_UPDATE)
    mime: str | None = Field(default=None, max_length=100)
    size: int | None = Field(default=None, ge=1)
    sha256: str | None = Field(default=None, pattern="^[0-9a-f]{64}$")
    document_date: str | None = Field(default=None, pattern=r"^\d{4}-\d{2}-\d{2}$")
    rights_confirmed: bool = False      # not needed when the community's owner has already promised it
    allow_saving: bool | None = None    # None: the community's own choice
    allow_ask: bool | None = None
    category: str = Field(default="other", pattern="^(book|notes|notice|form|other)$")
    description: str = Field(default="", max_length=600)
    pages: int | None = Field(default=None, ge=1, le=5000)
    contents: list[ContentsIn] = Field(default_factory=list, max_length=200)
    allow_discussions: bool = True
    notify: bool = True
    pin_until: str | None = Field(default=None, pattern=r"^\d{4}-\d{2}-\d{2}$")
    request_id: str | None = Field(default=None, max_length=64)
    # The hashtags the person posting confirmed: from the shared list (hashtags.txt) or their own words.
    hashtags: list[str] = Field(default_factory=list, max_length=30)
    # Up to 4 more files in the same post (Master, 20 Dec: at most 5 files per post).
    files: list[FileIn] = Field(default_factory=list, max_length=MAX_FILES - 1)
    # Which file opens first: the poster picks it when a post is code in several files (Mrinal, 23 Dec). 0 is the first.
    main_file: int = Field(default=0, ge=0, le=MAX_FILES - 1)
    # One of the person's own hashtags (ownpage.py), to post in it. Only on their own page.
    my_hashtag: str = Field(default="", max_length=60)


def _title_for(body: PublicationIn) -> str:
    """The title sent, or the file's name without its ending ("term_2-timetable.pdf" -> "term 2-timetable"), or a
    text update's first words."""
    given = rules.clean_name(body.title)
    if given:
        return given
    if body.kind == "text":
        text = " ".join((body.text or "").split())
        return text if len(text) <= 80 else text[:80].rsplit(" ", 1)[0]
    name = rules.clean_name(body.file_name)
    stem, dot, ending = name.rpartition(".")
    # "1.pdf" keeps its whole name: a title has at least two letters.
    return " ".join((stem if dot and len(stem) > 1 and len(ending) <= 5 else name).replace("_", " ").split())[:140].strip()


@router.post("/communities/{cid}/publications", status_code=201, dependencies=[Depends(publishing_open)])
def create_publication(cid: str, body: PublicationIn, c: Caller = Depends(full_account)) -> dict:
    """A draft. For a file, the reply carries a 10-minute signed upload link for exactly that file."""
    title = _title_for(body)
    if len(title) < 2:
        raise HTTPException(422, "send a title or the file's name")
    if body.kind == "file":
        if body.mime not in rules.MIME or not body.size or not body.sha256:
            raise HTTPException(422, f"send mime (a known one, or {rules.UNKNOWN}), size and sha256")
        if body.size > rules.MAX_FILE:
            raise HTTPException(413, "files up to 25 MB")
        for name in (body.file_name, *(f.name for f in body.files)):
            if rules.ending(rules.clean_name(name)) in rules.PROGRAMS:
                raise HTTPException(422, f"{rules.clean_name(name)}: programs can't be posted")
        for f in body.files:
            if f.mime not in rules.MIME:
                raise HTTPException(422, f"{f.name}: send mime as a known one, or {rules.UNKNOWN}")
            if f.size > rules.MAX_FILE:
                raise HTTPException(413, f"{f.name}: files up to 25 MB")
    elif not (body.text and body.text.strip()):
        raise HTTPException(422, "a text update needs text")
    elif body.files:
        raise HTTPException(422, "a text update can't carry files")
    if body.main_file > len(body.files):
        raise HTTPException(422, "the main file is one of the files in the post")
    if rules.abusive(title) or rules.abusive(body.description):
        raise HTTPException(422, "choose a different title")
    pin_until = None
    if body.pin_until:
        try:
            pin_until = datetime.fromisoformat(body.pin_until).replace(tzinfo=timezone.utc) + timedelta(days=1)
        except (ValueError, OverflowError):
            raise HTTPException(422, "that day doesn't exist")
        if not (_now() < pin_until <= _now() + timedelta(days=92)):
            raise HTTPException(422, "pin for up to three months")
    db = backend.get().db
    safety.refuse_paused(db, c.uid)
    be = backend.get()
    fs = _fs()
    d = _community(db, cid)
    if not _is_admin(d, c.uid):
        raise HTTPException(403, "only this community's owner or admins can publish")
    if not (body.rights_confirmed or d.get("rights_confirmed_at")):
        raise HTTPException(422, "confirm that you own this or have the right to share it")
    personal = bool(d.get("personal"))
    from . import ownpage
    my_hashtag = ownpage.held(db, c.uid, body.my_hashtag) if body.my_hashtag.strip() and personal else None
    if body.my_hashtag.strip() and not my_hashtag:
        raise HTTPException(422, "make this hashtag first, then post in it")
    allow_saving = True if personal else bool(d.get("allow_saving")) if body.allow_saving is None else body.allow_saving
    allow_ask = d.get("allow_ask", True) if body.allow_ask is None else body.allow_ask
    limit = OFFICIAL_LIMIT if c.official else _limit_for(_profile(db, c.uid), "publication")
    pid = uuid.uuid4().hex[:20]
    pref = db.collection("publications").document(pid)
    counter = _counter_ref(db, c.uid, "publication")
    req = _request_ref(db, c.uid, body.request_id)
    path = f"communities/{cid}/publications/{pid}/original"

    from . import tagstore
    own_hashtags = tagrules.own([h[:60] for h in body.hashtags], added=tagstore.added(db))

    @fs.transactional
    def run(txn):
        done = _replay(req.get(transaction=txn)) if req else None
        if done:
            return done
        _take(txn, counter, counter.get(transaction=txn), limit)
        now = _now()
        data = {"community_id": cid, "community_handle": d["handle"] or d.get("username") or "", "community_name": d["name"],
                "personal": personal, "file_name": rules.clean_name(body.file_name),
                "verified": bool(d.get("verified")), "title": title, "kind": body.kind,
                "mime": body.mime if body.kind == "file" else "text/plain", "size": body.size, "sha256": body.sha256,
                "storage_path": path if body.kind == "file" else None, "status": "draft",
                "document_date": body.document_date, "rights_confirmed": True, "rights_confirmed_by": c.uid if body.rights_confirmed else d.get("rights_confirmed_by"),
                "rights_confirmed_at": now if body.rights_confirmed else d.get("rights_confirmed_at"), "author_uid": c.uid, "created_at": now, "published_at": None,
                "reports": 0, "allow_saving": allow_saving, "allow_ask": allow_ask, "category": body.category,
                "description": " ".join(body.description.split()), "pages": body.pages,
                "contents": [x.model_dump() for x in body.contents], "allow_discussions": body.allow_discussions,
                "notify": body.notify, "pinned_until": pin_until, "discussions": 0, "saves": 0, "reactions": {},
                "own_hashtags": own_hashtags,
                "my_hashtag": my_hashtag, "main_file": body.main_file,
                "files": [{"name": rules.clean_name(f.name) or "file", "mime": f.mime, "size": f.size, "sha256": f.sha256,
                           "pages": f.pages, "storage_path": f"communities/{cid}/publications/{pid}/files/{i + 1}"}
                          for i, f in enumerate(body.files)] if body.kind == "file" else []}
        if body.kind == "text":
            text = body.text.strip()
            data.update(text=text, size=len(text.encode()), sha256=hashlib.sha256(text.encode()).hexdigest())
        data["marks"] = pictures.marks(data)  # finds the same file in other posts
        txn.set(pref, data)
        return _remember(txn, req, {"publication": publication_out(pid, data)})

    out = run(db.transaction())
    if body.kind == "file" and out["publication"]["status"] == "draft":
        try:
            url, headers = be.upload_url(path, body.mime, body.size)
            out["upload"] = {"url": url, "method": "PUT", "headers": headers, "expires_in": backend.SIGNED_URL_MINUTES * 60}
            # Multi-file post: one link per extra file, in order (file 1 is the second file).
            out["uploads"] = []
            for i, f in enumerate(body.files):
                fpath = f"communities/{cid}/publications/{out['publication']['id']}/files/{i + 1}"
                furl, fheaders = be.upload_url(fpath, f.mime, f.size)
                out["uploads"].append({"file": i + 1, "url": furl, "method": "PUT", "headers": fheaders,
                                       "expires_in": backend.SIGNED_URL_MINUTES * 60})
        except Exception as e:  # noqa: BLE001 - e.g. IAM signBlob refused; the app then uploads through PUT /content
            log.warning("signed upload url failed pid=%s: %s", pid, type(e).__name__)
            out.pop("uploads", None)
    return out


class UploadErrorIn(BaseModel):
    status: int = Field(ge=0, le=999)
    code: str = Field(default="", max_length=80)
    message: str = Field(default="", max_length=300)


@router.post("/publications/{pid}/upload-error", status_code=202)
def upload_error(pid: str, body: UploadErrorIn, c: Caller = Depends(full_account)) -> dict:
    """The phone reports why storage refused a signed upload (its XML error code), so the cause is in the logs."""
    log.warning("signed upload refused pid=%s status=%s code=%s message=%s", pid, body.status, body.code, body.message)
    return {"ok": True}


@router.put("/publications/{pid}/content", max_body_size=MAX_FILE_BODY)
async def upload_content(pid: str, request: Request, file: int = Query(default=0, ge=0, le=MAX_FILES - 1),
                         c: Caller = Depends(full_account)) -> dict:
    """Fallback when the signed upload link is refused: the file comes through the API and is written to the
    same storage path. Only the draft's own admins, only the declared size (Cloud Run takes up to 32 MB).
    ?file=N sends the Nth extra file of a multi-file post (0, the default, is the main file)."""
    be = backend.get()
    db = be.db
    snap = db.collection("publications").document(pid).get()
    if not snap.exists:
        raise HTTPException(404, "publication not found")
    p = snap.to_dict()
    if not _is_admin(_community(db, p["community_id"]), c.uid):
        raise HTTPException(404, "publication not found")
    if p["status"] != "draft" or p["kind"] != "file":
        raise HTTPException(409, "this publication isn't waiting for a file")
    target = p
    if file:
        extra = p.get("files") or []
        if file > len(extra):
            raise HTTPException(404, "this post has no such file")
        target = extra[file - 1]
    data = await request.body()
    if len(data) != target["size"] or hashlib.sha256(data).hexdigest() != target["sha256"]:
        raise HTTPException(422, "the file doesn't match what was declared")
    be.write_blob(target["storage_path"], data, backend.stored_type(target["mime"]))
    return {"ok": True}


SUPPLIES_MAX = 13 * 1024 * 1024
RUNS = {"text/html", "text/javascript", "application/javascript", "application/x-javascript"}


def _supplies_ok(data: bytes) -> bool:
    """The packet the app makes: a list and at most 300 files. Nothing here opens or runs what is in it; a phone does, in
    its sealed box, and only for the page it belongs to."""
    try:
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            rows = z.infolist()
            return ("list.json" in z.namelist() and len(rows) <= 301 and sum(r.file_size for r in rows) <= SUPPLIES_MAX
                    and all(r.filename == "list.json" or r.filename.isdigit() for r in rows))
    except (zipfile.BadZipFile, ValueError, NotImplementedError):
        return False


@router.put("/publications/{pid}/supplies", max_body_size=MAX_FILE_BODY)
async def put_supplies(pid: str, request: Request, file: int = Query(default=0, ge=0, le=MAX_FILES - 1),
                       c: Caller = Depends(full_account)) -> dict:
    """The common tools (design, fonts, charts) a web page in the post names, fetched once by its maker's phone, so readers'
    phones never go to those sites. The page itself stays as it was made. Only while the post is a draft."""
    be = backend.get()
    db = be.db
    ref = db.collection("publications").document(pid)
    p = ref.get().to_dict()
    if p is None or not _is_admin(_community(db, p["community_id"]), c.uid):
        raise HTTPException(404, "publication not found")
    if p["status"] != "draft" or p["kind"] != "file":
        raise HTTPException(409, "this publication isn't waiting for a file")
    extra = p.get("files") or []
    if file > len(extra):
        raise HTTPException(404, "this post has no such file")
    if (extra[file - 1] if file else p)["mime"] not in RUNS:
        raise HTTPException(422, "only a web page brings anything along")
    data = await request.body()
    if len(data) > SUPPLIES_MAX or not _supplies_ok(data):
        raise HTTPException(422, "that isn't what a page brings along")
    ref.update({f"supplies.f{file}": len(data)})  # first, so it is found again when the post is taken down
    be.write_blob(f"communities/{p['community_id']}/publications/{pid}/supplies-{file}", data, "application/zip")
    return {"ok": True}


@router.get("/publications/{pid}/supplies")
def get_supplies(pid: str, file: int = Query(default=0, ge=0, le=MAX_FILES - 1), c: Caller = Depends(caller)) -> dict:
    be = backend.get()
    _, p = _readable(be.db, pid, c)
    still_there(p, file)
    if f"f{file}" not in (p.get("supplies") or {}):
        raise HTTPException(404, "this file brings nothing along")
    _take_mb(be.db, c.uid, p["supplies"][f"f{file}"])
    return {"url": be.download_url(f"communities/{p['community_id']}/publications/{pid}/supplies-{file}"),
            "expires_in": backend.SIGNED_URL_MINUTES * 60}


class PublishIn(BaseModel):
    """What the person settled after the files went up. Left out: as the post was started with."""
    description: str | None = Field(default=None, max_length=600)
    hashtags: list[str] | None = Field(default=None, max_length=30)
    my_hashtag: str | None = Field(default=None, max_length=60)


@router.post("/publications/{pid}/publish", dependencies=[Depends(publishing_open)])
def publish(pid: str, c: Caller = Depends(full_account), body: PublishIn | None = None) -> dict:
    """Checks the uploaded file (size, SHA-256, real file type), reads its words for hashtags and search,
    marks it ready and tells followers once through the community's push topic. A file folenzo can't understand
    is marked waiting instead, for its poster and staff only, until staff decide (admin/safety.py)."""
    be = backend.get()
    db = be.db
    fs = _fs()
    pref = db.collection("publications").document(pid)
    snap = pref.get()
    if not snap.exists:
        raise HTTPException(404, "publication not found")
    p = snap.to_dict()
    d = _community(db, p["community_id"])
    if not _is_admin(d, c.uid):
        raise HTTPException(404, "publication not found")
    if p["status"] in ("ready", "waiting"):
        return {"publication": publication_out(pid, p)}
    if p["status"] != "draft":
        raise HTTPException(409, "this publication can't be published")
    safety.refuse_paused(db, c.uid)
    settled = {}
    if body and body.description is not None:
        settled["description"] = " ".join(body.description.split())
    if body and body.hashtags is not None:
        from . import tagstore
        settled["own_hashtags"] = tagrules.own([h[:60] for h in body.hashtags], added=tagstore.added(db))
    if body and body.my_hashtag and p.get("personal"):
        from . import ownpage
        settled["my_hashtag"] = ownpage.held(db, c.uid, body.my_hashtag)
        if not settled["my_hashtag"]:
            raise HTTPException(422, "make this hashtag first, then post in it")
    if settled:
        pref.update(settled)
        p.update(settled)
    unread: list[str] = []  # the files that couldn't be opened
    extra_blocks: list = []
    file_facts: dict[str, dict] = {}
    # What staff post is their own decision; a writer's post is looked at like anybody's.
    check = pictures.on() and not (c.official and not c.held)
    pics: list[bytes] = []
    unseen = False  # some picture couldn't be opened

    def look_at(key: str, content: bytes, mime: str) -> None:
        try:
            file_facts[key] = rules.file_facts(content, mime)
        except Exception:  # noqa: BLE001 - a file it can't look into: its details leave these out
            log.info("no facts pid=%s %s", pid, key)
        if check:
            nonlocal unseen
            try:
                pics.extend(pictures.of(content, mime))
            except pictures.NotChecked:
                unseen = True

    per_file: dict[str, tuple[str, list]] = {}
    if p["kind"] == "file":
        data = be.read_blob(p["storage_path"], rules.MAX_FILE)
        if data is None:
            raise HTTPException(409, "upload the file first")
        if (len(data) != p["size"] or hashlib.sha256(data).hexdigest() != p["sha256"]
                or not rules.sniff(data, p["mime"])):
            be.delete_blob(p["storage_path"])
            pref.update({"status": "failed"})
            raise HTTPException(422, "the uploaded file doesn't match what was declared")
        try:
            blocks = rules.extract_blocks(data, p["mime"])
        except pdfread.Busy:
            raise HTTPException(503, f"{brand.name()} is busy reading other files, try again in a minute")
        except Exception:  # noqa: BLE001 - damaged, or locked with a password
            blocks = []
            unread.append("f0")
        per_file["f0"] = (p.get("title", ""), blocks)
        look_at("f0", data, p["mime"])
        # Extra files of a multi-file post: each is checked the same way; their words feed hashtags and search
        # (the reader's blocks.json stays the main file's, so passage ids don't change).
        for i, f in enumerate(p.get("files") or []):
            fdata = be.read_blob(f["storage_path"], rules.MAX_FILE)
            if fdata is None:
                raise HTTPException(409, f"upload file {i + 2} first")
            if (len(fdata) != f["size"] or hashlib.sha256(fdata).hexdigest() != f["sha256"]
                    or not rules.sniff(fdata, f["mime"])):
                for path in blob_paths(p):
                    be.delete_blob(path)
                pref.update({"status": "failed"})
                raise HTTPException(422, f"file {i + 2} doesn't match what was declared")
            try:
                found = rules.extract_blocks(fdata, f["mime"])
            except pdfread.Busy:
                raise HTTPException(503, f"{brand.name()} is busy reading other files, try again in a minute")
            except Exception:  # noqa: BLE001 - damaged, or locked with a password
                found = []
                unread.append(f"f{i + 1}")
            extra_blocks += found
            per_file[f"f{i + 1}"] = (f.get("name", ""), found)
            look_at(f"f{i + 1}", fdata, f["mime"])
    else:
        blocks = rules.extract_blocks(p["text"].encode(), "text/plain")
    be.write_blob(f"communities/{p['community_id']}/publications/{pid}/blocks.json",
                  json.dumps(blocks).encode(), "application/json")
    from . import tagstore
    hidden = tagstore.hidden(db)
    words = blocks + extra_blocks
    tags = tagrules.of_post(p, words, hidden)
    # Hashtags join the search keywords, so a reader's picked hashtags find the upload through /posts.
    keywords = tagrules.search_words(rules.post_keywords(p.get("title", ""), p.get("description", ""), words), tags)
    # Each file's own keywords, for its details on Home.
    file_keywords = {k: tagrules.pick(name, "", found, hidden=hidden) if found else [] for k, (name, found) in per_file.items()}
    file_words = {k: sum(len(b["text"].split()) for b in found) for k, (_, found) in per_file.items()}
    # Words outside the list wait in the backlog for an admin, from the moment the post is live.
    new = tagstore.added(db)
    code = p.get("mime") in tagrules.CODE_MIME
    outside = {"words": [] if code else tagrules.outside("\n".join(str(b.get("text", "")) for b in words), new),
               "typed": [t for t in p.get("own_hashtags") or [] if t in tags and not tagrules.known(t, new)][:tagrules.PICKED]}
    read = {"outside": outside, "keywords": keywords, "hashtags": tags, "file_keywords": file_keywords, "file_words": file_words,
            "file_facts": file_facts}
    held = None if c.official and not c.held else safety.hold_reason(p, unread)
    if pictures.blocked(db, p) or p.get("cover_flagged"):
        held = "flagged"
    elif check:
        try:
            if pictures.sexual(pics):
                held = "flagged"
            elif unseen:
                held = held or "not_checked"
        except pictures.NotChecked:
            held = held or "not_checked"

    @fs.transactional
    def run(txn):
        cur = pref.get(transaction=txn).to_dict()
        if cur["status"] != "draft":
            return cur
        cur.update(read)
        if held:
            wait = {"status": "waiting", "waiting_since": _now(), "waiting_reason": held}
            txn.update(pref, {**read, **wait})
            return {**cur, **wait}
        return go_live(txn, db, pid, cur, d)

    out = run(db.transaction())
    if held == "flagged" and out.get("status") == "waiting":
        tell_staff(db, f"flagged_{pid}")
    drain_outbox(limit=5)
    return {"publication": publication_out(pid, out)}


def go_live(txn, db, pid: str, cur: dict, d: dict) -> dict:
    """Makes a checked post public, inside a transaction (after all reads): [cur] is the post with what was read from its
    files, [d] its community. Counts its hashtags and tells followers once."""
    from . import tagstore
    now = _now()
    live = {"status": "ready", "published_at": now, "verified": bool(d.get("verified")),
            **{k: cur[k] for k in ("keywords", "hashtags", "file_keywords", "file_words", "file_facts")}}
    txn.update(db.collection("publications").document(pid), live)
    tagstore.count(db, cur["hashtags"], d.get("kind", "other"), +1, batch=txn)
    out = cur.get("outside") or {}
    tagstore.waiting(db, out.get("words") or [], out.get("typed") or [], batch=txn)
    txn.update(db.collection("communities").document(cur["community_id"]),
               {"publications": _fs().Increment(1), "last_published_at": now})
    if cur.get("notify", True):
        txn.set(db.collection("outbox").document(f"pub_{pid}"), {
            "kind": "topic", "topic": f"c_{cur['community_id']}", "status": "pending", "attempts": 0,
            "title": d["name"], "body": cur["title"], "created_at": now,
            "data": {"type": "publication", "community_id": cur["community_id"], "publication_id": pid}})
    return {**cur, **live}


@router.get("/publications/{pid}")
def get_publication(pid: str, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    p = _readable(db, pid, c)[1]
    return {"publication": publication_out(pid, p)}


def alert(txn, db, uids: list[str], item_id: str, kind: str, community_id: str, title: str, **more) -> None:
    """One line in each person's Activity and a push that wakes their phone. Neither carries what was written.
    [more]: what the line opens (publication_id, passage)."""
    now = _now()
    for uid in uids:
        txn.set(db.collection("users").document(uid).collection("inbox").document(item_id),
                {"kind": kind, "community_id": community_id, "title": title, "created_at": now, "read": False, **more})
    txn.set(db.collection("outbox").document(item_id),
            {"kind": "users", "uids": uids, "status": "pending", "attempts": 0, "created_at": now,
             "data": {"type": kind, "inbox_id": item_id, "community_id": community_id, **more}})


def tell_staff(db, item_id: str) -> None:
    """Rings the phones of the admins and moderators: something waits in the panel that has to be decided within hours."""
    uids = [s.id for s in db.collection("staff").limit(200).stream()
            if (d := s.to_dict() or {}).get("active") and d.get("role") in ("admin", "moderator")][:20]
    if uids:
        batch = db.batch()
        alert(batch, db, uids, item_id, "staff_urgent", "", "something reported")
        batch.commit()
        drain_outbox(limit=5)


def tally(db, uids: list[str], item_id: str, kind: str, who: str, community_id: str, title: str, **more) -> None:
    """One quiet line in Activity that counts people until it is read ("5 people found Tides useful"); no push. Each person
    counts once, so tapping on and off adds nothing. Who they are is kept to count them; only a single new subscriber is named."""
    fs = _fs()
    for uid in uids:
        if uid == who:
            continue
        ref = db.collection("users").document(uid).collection("inbox").document(item_id)

        @fs.transactional
        def run(txn, ref=ref):
            old = ref.get(transaction=txn).to_dict() or {}
            seen = old.get("by") or []
            if who in seen:
                return
            waiting = [] if old.get("read", True) else seen
            txn.set(ref, {"kind": kind, "community_id": community_id, "title": title, "created_at": _now(), "read": False,
                          "count": (old.get("count", 0) if waiting else 0) + 1, "by": [*seen, who][-500:], **more})

        run(db.transaction())


def _readable(db, pid: str, c: Caller) -> tuple[dict, dict]:
    snap = db.collection("publications").document(pid).get()
    if not snap.exists:
        raise HTTPException(404, "publication not found")
    p = snap.to_dict()
    d = _community(db, p["community_id"], include_hidden=c.moderator)
    if _is_admin(d, c.uid) or c.moderator:
        return d, p
    if p["status"] != "ready" or p.get("author_uid") in blocks.hidden(db, c.uid):
        raise HTTPException(404, "publication not found")
    return d, p


@router.get("/publications/{pid}/download")
def download(pid: str, file: int = Query(default=0, ge=0, le=MAX_FILES - 1), c: Caller = Depends(caller)) -> dict:
    """A 10-minute signed link, for any signed-in reader of a ready upload. ?file=N is the Nth extra file of a
    multi-file post (the post sheet's Download (n) asks for each picked file)."""
    be = backend.get()
    db = be.db
    d, p = _readable(db, pid, c)  # any signed-in reader may open a ready upload (Bru, 19 Dec)
    if p["kind"] == "text":
        return {"kind": "text", "text": p["text"], "sha256": p["sha256"], "title": p["title"]}
    still_there(p, file)
    if file:
        extra = p.get("files") or []
        if file > len(extra):
            raise HTTPException(404, "this post has no such file")
        f = extra[file - 1]
        _take_mb(db, c.uid, f.get("size"))
        return {"kind": "file", "file": file, "url": be.file_url(f["storage_path"], f.get("name", ""), f["mime"]), "sha256": f["sha256"],
                "size": f["size"], "mime": f["mime"], "title": f.get("name", ""),
                "expires_in": backend.SIGNED_URL_MINUTES * 60}
    _take_mb(db, c.uid, p.get("size"))
    name = p["title"] if p["mime"] != rules.UNKNOWN else p.get("file_name") or p["title"]  # an unknown kind keeps its ending
    return {"kind": "file", "url": be.file_url(p["storage_path"], name, p["mime"]), "sha256": p["sha256"], "size": p["size"],
            "mime": p["mime"], "title": p["title"], "expires_in": backend.SIGNED_URL_MINUTES * 60}


@router.delete("/publications/{pid}")
def withdraw(pid: str, c: Caller = Depends(full_account)) -> dict:
    """Withdrawn: gone from feeds and downloads, no new notes; replies already sent stay with the askers."""
    be = backend.get()
    db = be.db
    snap = db.collection("publications").document(pid).get()
    if not snap.exists:
        raise HTTPException(404, "publication not found")
    p = snap.to_dict()
    d = _community(db, p["community_id"], include_hidden=True)
    if not _is_admin(d, c.uid):
        raise HTTPException(404, "publication not found")
    was_ready = p["status"] == "ready"
    db.collection("publications").document(pid).update({"status": "withdrawn", "withdrawn_at": _now()})
    if was_ready:
        db.collection("communities").document(p["community_id"]).update({"publications": _fs().Increment(-1)})
        from . import tagstore
        tagstore.count(db, p.get("hashtags") or [], d.get("kind", "other"), -1)
    for path in all_paths(pid, p):
        be.delete_blob(path)
    return {"ok": True}


@router.delete("/publications/{pid}/files/{file}")
def delete_file(pid: str, file: int, c: Caller = Depends(full_account)) -> dict:
    """The publisher deletes one file. The post, its comments and its other files stay (Bru, 22 Dec); the file and its text
    go, it leaves the My Space of everyone who saved it, and opening or downloading it answers 410."""
    be = backend.get()
    db = be.db
    fs = _fs()
    ref = db.collection("publications").document(pid)
    p = ref.get().to_dict()
    if p is None or not _is_admin(_community(db, p["community_id"], include_hidden=True), c.uid):
        raise HTTPException(404, "publication not found")
    if p["kind"] == "text":
        raise HTTPException(422, "a text post has no file; delete the post instead")
    extra = p.get("files") or []
    if not 0 <= file <= len(extra):
        raise HTTPException(404, "this post has no such file")
    base = f"communities/{p['community_id']}/publications/{pid}"
    ref.update({f"files_gone.f{file}": _now()})  # first: nothing hands out a link to a file that is going
    be.delete_blob(p["storage_path"] if file == 0 else extra[file - 1]["storage_path"])
    change = {f"{k}.f{file}": fs.DELETE_FIELD for k in ("file_words", "file_facts", "file_keywords", "file_saves", "supplies")
              if f"f{file}" in (p.get(k) or {})}
    if f"f{file}" in (p.get("supplies") or {}):
        be.delete_blob(f"{base}/supplies-{file}")
    if file == 0:  # its stored text and the picture of its first page go too
        be.delete_blob(f"{base}/blocks.json")
        if p.get("cover_path"):
            be.delete_blob(p["cover_path"])
        change |= {"cover_path": None, "contents": []}
    if change:
        ref.update(change)
    return {"publication": publication_out(pid, ref.get().to_dict())}


# ---------------------------------------------------------------- private notes

class NoteIn(BaseModel):
    question: str = Field(min_length=3, max_length=NOTE_MAX)
    content_sha256: str = Field(pattern="^[0-9a-f]{64}$")  # which version of the file the phone read
    phone_status: str = Field(default="RELEVANT_NOT_FOUND", pattern="^(RELEVANT_NOT_FOUND|PARTIAL)$")
    confirmed: bool = False  # sent by apps up to 0.9.95; nothing is checked against the file any more
    request_id: str | None = Field(default=None, max_length=64)


@router.post("/publications/{pid}/notes", status_code=201)
def create_note(pid: str, body: NoteIn, c: Caller = Depends(full_account)) -> dict:
    """A reader's private question to the publisher. Personal identifiers are removed before the publisher sees it."""
    db = backend.get().db
    fs = _fs()
    d, p = _readable(db, pid, c)
    if p["status"] != "ready":
        raise HTTPException(404, "publication not found")
    if not _follows(db, c.uid, p["community_id"]) and not _is_admin(d, c.uid):
        raise HTTPException(403, "follow this community to ask its publisher")
    if body.content_sha256 != p["sha256"]:
        raise HTTPException(409, "this publication has changed, open the latest version")
    if rules.abusive(body.question):
        raise HTTPException(422, "this question can't be sent")
    question = rules.redact(body.question)
    req = _request_ref(db, c.uid, body.request_id)
    if req is not None:
        done = _replay(req.get())
        if done:
            return done
    limit = _limit_for(_profile(db, c.uid), "note")
    counter = _counter_ref(db, c.uid, "note")
    nid = uuid.uuid4().hex[:20]
    nref = db.collection("notes").document(nid)
    recipients = [d["owner_uid"]] + [a for a in d.get("admins", []) if a != d["owner_uid"]]
    outbox = db.collection("outbox").document(f"note_{nid}")

    @fs.transactional
    def run(txn):
        done = _replay(req.get(transaction=txn)) if req else None
        if done:
            return done
        _take(txn, counter, counter.get(transaction=txn), limit)
        now = _now()
        txn.set(nref, {"community_id": p["community_id"], "publication_id": pid, "publication_title": p["title"],
                       "requester_uid": c.uid, "question": question, "phone_status": body.phone_status,
                       "status": "pending", "reply": None, "created_at": now, "replied_at": None})
        for uid in recipients:
            txn.set(db.collection("users").document(uid).collection("inbox").document(f"n_{nid}"),
                    {"kind": "new_note", "note_id": nid, "community_id": p["community_id"],
                     "title": p["title"], "created_at": now, "read": False})
        txn.set(outbox, {"kind": "users", "uids": recipients, "status": "pending", "attempts": 0, "created_at": now,
                         "data": {"type": "new_note", "inbox_id": f"n_{nid}"}})
        return _remember(txn, req, {"note": {"id": nid, "status": "pending", "question": question}})

    out = run(db.transaction())
    drain_outbox(limit=5)
    return out


def note_out(nid: str, n: dict) -> dict:
    # Never the asker's id: publishers see questions, not people.
    return {"id": nid, "publication_id": n["publication_id"], "publication_title": n.get("publication_title"),
           "community_id": n["community_id"], "question": n["question"], "status": n["status"],
           "reply": n.get("reply"), "created_at": _iso(n.get("created_at")), "replied_at": _iso(n.get("replied_at"))}


@router.get("/communities/{cid}/notes")
def community_notes(cid: str, status: str = Query(default="pending", pattern="^(pending|replied)$"),
                    c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    fs = _fs()
    d = _community(db, cid)
    if not _is_admin(d, c.uid):
        raise HTTPException(404, "community not found")
    q = (db.collection("notes").where(filter=fs.FieldFilter("community_id", "==", cid))
         .where(filter=fs.FieldFilter("status", "==", status))
         .order_by("created_at", direction=fs.Query.DESCENDING).limit(50))
    return {"notes": [note_out(s.id, s.to_dict()) for s in q.stream()]}


class ReplyIn(BaseModel):
    text: str = Field(min_length=1, max_length=REPLY_MAX)


@router.post("/notes/{nid}/reply")
def reply(nid: str, body: ReplyIn, c: Caller = Depends(full_account)) -> dict:
    """One private reply per note; only the asker receives it."""
    db = backend.get().db
    fs = _fs()
    nref = db.collection("notes").document(nid)
    snap = nref.get()
    if not snap.exists:
        raise HTTPException(404, "note not found")
    n = snap.to_dict()
    d = _community(db, n["community_id"], include_hidden=True)
    if not _is_admin(d, c.uid):
        raise HTTPException(404, "note not found")
    text = body.text.strip()
    outbox = db.collection("outbox").document(f"reply_{nid}")

    @fs.transactional
    def run(txn):
        cur = nref.get(transaction=txn).to_dict()
        if cur["status"] != "pending":
            raise HTTPException(409, "this note already has a reply")
        now = _now()
        txn.update(nref, {"status": "replied", "reply": text, "replied_at": now, "replied_by": c.uid})
        txn.set(db.collection("users").document(cur["requester_uid"]).collection("inbox").document(f"r_{nid}"),
                {"kind": "note_reply", "note_id": nid, "community_id": cur["community_id"],
                 "title": cur.get("publication_title"), "created_at": now, "read": False})
        txn.set(outbox, {"kind": "users", "uids": [cur["requester_uid"]], "status": "pending", "attempts": 0,
                         "created_at": now, "data": {"type": "note_reply", "inbox_id": f"r_{nid}"}})
        cur.update(status="replied", reply=text, replied_at=now)
        return cur

    out = run(db.transaction())
    drain_outbox(limit=5)
    return {"note": note_out(nid, out)}


@router.get("/me/questions")
def my_questions(c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    fs = _fs()
    q = (db.collection("notes").where(filter=fs.FieldFilter("requester_uid", "==", c.uid))
         .order_by("created_at", direction=fs.Query.DESCENDING).limit(100))
    return {"questions": [note_out(s.id, s.to_dict()) for s in q.stream()]}


OLD_ALERTS = ("new_note", "note_reply")


@router.get("/me/inbox")
def inbox(every: bool = False, c: Caller = Depends(caller)) -> dict:
    """Activity. [every]: also the kinds added on 22 Dec (questions, answers, comments and replies), which apps before
    it show wrongly. "show": whether this person has an Activity at all: something happened to them, or they run a
    community where something can (Bru, 22 Dec: not everybody needs one)."""
    db = backend.get().db
    q = (db.collection("users").document(c.uid).collection("inbox")
         .order_by("created_at", direction=_fs().Query.DESCENDING).limit(100))
    rows = [s for s in q.stream() if every or s.to_dict().get("kind") in OLD_ALERTS]
    items = [{"id": s.id, **{k: (_iso(v) if isinstance(v, datetime) else v) for k, v in s.to_dict().items() if k != "by"}}
             for s in rows]
    # One new subscriber is named (Bru, 25 Dec); more than one stays a number.
    alone = {s.id: d["by"][-1] for s in rows if (d := s.to_dict()).get("kind") == "new_follower" and d.get("count", 1) == 1 and d.get("by")}
    if alone:
        away = blocks.hidden(db, c.uid)
        who = {s.id: s.to_dict() or {} for s in db.get_all([db.collection("users").document(u) for u in {*alone.values()} - away])}
        for i in items:
            u = who.get(alone.get(i["id"], ""), {})
            if u.get("username"):
                i["who"] = {"username": u["username"], "name": shown_name(u)}
    from .pages import _run_by
    return {"items": items, "show": bool(items) or bool(_run_by(db, c.uid))}


@router.post("/me/inbox/{item_id}/read")
def inbox_read(item_id: str, c: Caller = Depends(caller)) -> dict:
    ref = backend.get().db.collection("users").document(c.uid).collection("inbox").document(item_id[:60])
    if not ref.get().exists:
        raise HTTPException(404, "not found")
    ref.update({"read": True})
    return {"ok": True}


class TokenIn(BaseModel):
    token: str = Field(min_length=20, max_length=4096)


@router.post("/me/push-token")
def push_token(body: TokenIn, c: Caller = Depends(caller)) -> dict:
    """A phone's FCM token belongs to the account signed in on it now (a shared phone moves it)."""
    db = backend.get().db
    db.collection("push_tokens").document(backend.token_id(body.token)).set(
        {"uid": c.uid, "token": body.token, "updated_at": _now(), "expire_at": _now() + timedelta(days=270)})
    return {"ok": True}


@router.delete("/me/push-token")
def drop_push_token(body: TokenIn, c: Caller = Depends(caller)) -> dict:
    db = backend.get().db
    ref = db.collection("push_tokens").document(backend.token_id(body.token))
    snap = ref.get()
    if snap.exists and snap.to_dict().get("uid") == c.uid:
        ref.delete()
    return {"ok": True}


# ---------------------------------------------------------------- reports and moderation

class ReportIn(BaseModel):
    target: str = Field(pattern="^(community|publication|photo|comment|person)$")  # photo and person: id = username
    id: str = Field(pattern=ID, max_length=40)
    # intimate: a nude or sexual picture of somebody who didn't agree to it. minor: harms a child. underage: the person
    # reported is under 18.
    reason: str = Field(pattern="^(copyright|impersonation|spam|abuse|privacy|other|intimate|minor|underage)$")
    detail: str = Field(default="", max_length=500)


def _reported(db, body: ReportIn, c: Caller) -> tuple[str, object, dict]:
    """The id, the record and its fields of what somebody reports, if it is up."""
    if body.target in ("photo", "person"):
        from .people import _uid_for
        uid = _uid_for(db, body.id)
        ref = db.collection("users").document(uid)
        d = ref.get().to_dict() or {}
        if uid == c.uid or (body.target == "photo" and (not d.get("photo_at") or d.get("photo_hidden"))):
            raise HTTPException(404, "not found")
        return uid, ref, d
    col = {"community": "communities", "publication": "publications", "comment": "discussions"}[body.target]
    ref = db.collection(col).document(body.id)
    d = ref.get().to_dict() or {}
    if d.get("status") not in ("active", "ready", "visible"):
        raise HTTPException(404, "not found")
    return body.id, ref, d


def _about(db, target: str, target_id: str, item: dict) -> tuple[str | None, str | None]:
    """Whose it is, and their @username where the phone shows it already. A community is nobody's, and neither is what staff
    post as {name}: hiding that would hide everything official. The name of who posts in a community stays unsaid."""
    from ..admin.official import OFFICIAL_UID
    uid = {"publication": item.get("author_uid"), "comment": item.get("uid"),
           "community": item.get("owner_uid") if item.get("personal") else None}.get(target, target_id)
    if not uid or uid == OFFICIAL_UID:
        return None, None
    told = target != "publication" or item.get("personal")
    return uid, usernames(db, [uid]).get(uid) if told else None


@router.post("/reports", status_code=201)
def report(body: ReportIn, c: Caller = Depends(full_account)) -> dict:
    """One report per person per item. Enough distinct reporters whose accounts aren't brand new hide the item until a
    moderator looks (REPORTER_DAYS). One such report is enough for an URGENT reason, unless staff already looked at an
    urgent report on this item and kept it, or this person's urgent reports were turned down before.
    Whoever reports stops seeing the person it is about until staff decide (blocks.py): "away", and "username" to block them."""
    db = backend.get().db
    fs = _fs()
    target_id, tref, item = _reported(db, body, c)
    photo, person = body.target == "photo", body.target == "person"
    me = _profile(db, c.uid)
    counts = _now() - me["created_at"] >= timedelta(days=REPORTER_DAYS)
    urgent = body.reason in URGENT
    fast = body.reason == "intimate" and (me.get("registration") or {}).get("country") == "India"
    hours = URGENT_HOURS_INDIA if fast else pictures.AUTO_HOURS  # by then it is decided, or taken down by itself (admin/overdue.py)
    limit = _limit_for(me, "report")
    counter = _counter_ref(db, c.uid, "report")
    rref = db.collection("reports").document(hashlib.sha256(f"{c.uid}:{body.target}:{target_id}".encode()).hexdigest()[:40])
    group = db.collection("communities").document(item["community_id"]).get().to_dict() or {} if body.target == "publication" else {}

    about, username = _about(db, body.target, target_id, item)
    away = {"away": True, "username": username} if about and about != c.uid else {"away": False, "username": None}

    @fs.transactional
    def run(txn):
        old = rref.get(transaction=txn).to_dict()
        if old and old["status"] != "open" and (person or photo):  # what was decided was about then; this is about now
            old = None
        # Somebody who reported it for another reason can still say it is urgent.
        if old and not (urgent and old["reason"] not in URGENT and old["status"] == "open"):
            if old["status"] != "open":  # decided already, so nothing is waiting
                return {"ok": True, "duplicate": True, "away": False, "username": None}
            if away["away"]:  # from before reports did this
                txn.update(rref, {"about_uid": about})
                blocks.pause(txn, db, c.uid, rref.id, about)
            return {"ok": True, "duplicate": True, **away}
        cur = tref.get(transaction=txn).to_dict() or {}
        _take(txn, counter, counter.get(transaction=txn), limit)
        now = _now()
        txn.set(rref, {"reporter_uid": c.uid, "target": body.target, "target_id": target_id, "reason": body.reason,
                       "detail": body.detail, "status": "open", "created_at": now,
                       **({"about_uid": about} if about else {}),
                       **({"urgent": True, "due_at": now + timedelta(hours=hours)} if urgent else {})})
        if away["away"]:
            blocks.pause(txn, db, c.uid, rref.id, about)
        if person:  # staff decide about a person; nothing is hidden by itself
            return {"ok": True, **away}
        prefix = "photo_reports" if photo else "reports"
        new = int(not old)
        many = counts and cur.get(f"{prefix}_counted", 0) + new >= config.get("moderation")["auto_hide_reports"]
        at_once = urgent and counts and body.target != "community" and not cur.get("urgent_kept") and me.get("urgent_refused", 0) < 2
        hide = (many or at_once) and not cur.get("verified")
        update = {prefix: fs.Increment(new), f"{prefix}_counted": fs.Increment(int(counts) * new)}
        if photo:
            txn.set(tref, {**update, **({"photo_hidden": "reports"} if hide else {})}, merge=True)
            return {"ok": True, **away}
        if hide and cur.get("status") in ("active", "ready", "visible"):
            update["status"] = "hidden"
            if body.target == "comment":
                from .social import comment_count
                comment_count(db, cur, -1, txn)
            elif cur.get("hashtags"):
                from . import tagstore
                tagstore.count(db, cur["hashtags"], group.get("kind", "other"), -1, batch=txn)
        txn.update(tref, update)
        return {"ok": True, **away}

    out = run(db.transaction())
    blocks.paused(c.uid)
    if urgent and not out.get("duplicate"):
        tell_staff(db, f"report_{rref.id[:20]}")
    return out


def hide_item(db, target: str, target_id: str) -> bool:
    """Hides a post, a comment or a photo until staff decide, as enough reports do. False when it wasn't up."""
    fs = _fs()
    if target == "photo":
        ref = db.collection("users").document(target_id)
        d = ref.get().to_dict() or {}
        if not d.get("photo_at") or d.get("photo_hidden"):
            return False
        ref.update({"photo_hidden": "reports"})
        return True
    ref = db.collection({"publication": "publications", "comment": "discussions"}[target]).document(target_id)

    @fs.transactional
    def run(txn) -> bool:
        cur = ref.get(transaction=txn).to_dict() or {}
        if cur.get("status") not in ("ready", "visible"):
            return False
        kind = "other"
        if target == "publication":
            kind = (db.collection("communities").document(cur["community_id"]).get(transaction=txn).to_dict() or {}).get("kind", "other")
        txn.update(ref, {"status": "hidden"})
        if target == "comment":
            from .social import comment_count
            comment_count(db, cur, -1, txn)
        elif cur.get("hashtags"):
            from . import tagstore
            tagstore.count(db, cur["hashtags"], kind, -1, batch=txn)
        return True

    return run(db.transaction())


def flag(db, target: str, target_id: str, about: str) -> None:
    """The picture check found something in a photo, or in a cover of a post that is up: hidden, and on the staff's list like
    an urgent report. Nobody reported it, so there is no reporter."""
    now = _now()
    rid = hashlib.sha256(f"check:{target}:{target_id}".encode()).hexdigest()[:40]
    db.collection("reports").document(rid).set({
        "reporter_uid": None, "target": target, "target_id": target_id, "reason": "flagged", "detail": "", "status": "open",
        "created_at": now, "about_uid": about, "urgent": True, "due_at": pictures.due(now)})
    hide_item(db, target, target_id)
    tell_staff(db, f"report_{rid[:20]}")


class ModerateIn(BaseModel):
    target: str = Field(pattern="^(community|publication|photo|comment|person)$")  # photo and person: id = the uid
    id: str = Field(pattern=ID, max_length=40)
    action: str = Field(pattern="^(remove|restore|dismiss|verify|unverify)$")
    strike: bool = False  # count against the owner: new-account limits come back
    reason: str = Field(default="", max_length=300)


def _moderate_photo(be, actor_uid: str, body: ModerateIn) -> tuple[str, str]:
    """remove: the photo is deleted; the person may put up a new one. dismiss and restore: shown again."""
    ref = be.db.collection("users").document(body.id)
    cur = ref.get().to_dict()
    if cur is None:
        raise HTTPException(404, "not found")
    if body.action in ("verify", "unverify"):
        raise HTTPException(422, "only communities carry the badge")
    before = "hidden" if cur.get("photo_hidden") else "shown"
    if body.action != "remove":
        ref.update({"photo_hidden": None, "photo_reports": 0, "photo_reports_counted": 0})
        return before, "shown"
    from .pages import photo_path
    if body.reason.startswith("minor"):  # the authorities may ask for it
        kept = f"evidence/{body.id}/{_now():%Y%m%d%H%M%S}"
        be.write_blob(kept, be.read_blob(photo_path(body.id), 2 * 1024 * 1024) or b"", "application/octet-stream")
        be.db.collection("evidence").add({"path": kept, "uid": body.id, "created_at": _now(),
                                          "purge_after": _now() + timedelta(days=EVIDENCE_DAYS)})
    ref.update({"photo_hidden": "staff", "photo_reports": 0, "photo_reports_counted": 0, "photo_at": None, "photo_removed_by": actor_uid})
    be.delete_blob(photo_path(body.id))
    if body.strike:
        ref.update({"strikes": _fs().Increment(1)})
    return before, "removed"


def _moderate_comment(db, actor_uid: str, body: ModerateIn) -> tuple[str, str]:
    """remove: gone for everybody, its answers stay. dismiss and restore: shown again, unless its writer deleted it."""
    from .social import comment_count
    fs = _fs()
    ref = db.collection("discussions").document(body.id)
    if body.action in ("verify", "unverify"):
        raise HTTPException(422, "only communities carry the badge")

    @fs.transactional
    def run(txn) -> tuple[dict, str]:
        cur = ref.get(transaction=txn).to_dict()
        if cur is None:
            raise HTTPException(404, "not found")
        before = cur["status"]
        if body.action == "remove":
            after = "removed"
            patch = {"removed_by": actor_uid, "removed_reason": body.reason, "removed_at": _now()}
        elif before == "removed" and not cur.get("removed_by"):
            if body.action == "restore":
                raise HTTPException(409, "the person who wrote it deleted it")
            after, patch = before, {}
        else:
            after = "visible" if body.action == "restore" or before == "hidden" else before
            patch = {"reports": 0, "reports_counted": 0, "removed_by": fs.DELETE_FIELD}
        if (before == "visible") != (after == "visible"):
            comment_count(db, cur, 1 if after == "visible" else -1, txn)
        txn.update(ref, {"status": after, **patch})
        return cur, after

    cur, after = run(db.transaction())
    if body.strike and body.action == "remove":
        db.collection("users").document(cur["uid"]).set({"strikes": fs.Increment(1)}, merge=True)
    return cur["status"], after


def _moderate_person(db, body: ModerateIn) -> tuple[str, str]:
    """A report about a person: "remove" means it was right, and is a strike. Closing the account is an admin's step."""
    ref = db.collection("users").document(body.id)
    if body.action not in ("remove", "dismiss"):
        raise HTTPException(422, "a report about a person is upheld or dismissed")
    if not ref.get().exists:
        raise HTTPException(404, "not found")
    if body.action == "remove":
        ref.update({"strikes": _fs().Increment(1)})
    return "reported", "strike" if body.action == "remove" else "kept"


def apply_moderation(actor_uid: str, role: str, body: ModerateIn, via: str) -> dict:
    """_decide, also for something that was deleted while its reports waited: they can still be closed, or whoever reported it
    would never see the person again."""
    try:
        return _decide(actor_uid, role, body, via)
    except HTTPException as e:
        db = backend.get().db
        if e.status_code != 404 or body.action not in ("remove", "dismiss") or not any(
                (r.to_dict() or {}).get("status") == "open" and r.to_dict()["target"] == body.target for r in
                db.collection("reports").where(filter=_fs().FieldFilter("target_id", "==", body.id)).stream()):
            raise
        return _close_reports(db, actor_uid, role, body, "deleted", "deleted", via)


def _decide(actor_uid: str, role: str, body: ModerateIn, via: str, copies: bool = True) -> dict:
    """Takedown, restore, dismiss and the verified badge, shared by the app endpoint and admin panel.

    remove: hidden from everyone at once; a publication's file is kept REMOVED_HOLD_DAYS and then purged by
    the daily job, so restore works within the hold. dismiss: the reports were not upheld; an auto-hidden
    item comes back and its report count starts again. Every action closes the item's open reports and is
    written to the audit log."""
    be = backend.get()
    db = be.db
    if body.target == "photo":
        before, after = _moderate_photo(be, actor_uid, body)
        return _close_reports(db, actor_uid, role, body, before, after, via)
    if body.target in ("comment", "person"):
        before, after = _moderate_comment(db, actor_uid, body) if body.target == "comment" else _moderate_person(db, body)
        return _close_reports(db, actor_uid, role, body, before, after, via)
    fs = _fs()
    col = "communities" if body.target == "community" else "publications"
    ref = db.collection(col).document(body.id)
    snap = ref.get()
    if not snap.exists:
        raise HTTPException(404, "not found")
    cur = snap.to_dict()
    # kept_private: its owner deleted the hashtag it was in meanwhile, so it doesn't come back in public (ownpage.py).
    live = "active" if body.target == "community" else "private" if cur.get("kept_private") else "ready"
    before = cur.get("status")
    after = before
    if body.action in ("restore", "dismiss") and (before == "waiting" or cur.get("hidden_by_alarm")):
        raise HTTPException(409, "decide this one under Waiting")
    if body.action in ("verify", "unverify"):
        if body.target != "community":
            raise HTTPException(422, "only communities carry the badge")
        ref.update({"verified": body.action == "verify"})
    elif body.action == "remove":
        update = {"status": "removed", "removed_at": _now(), "removed_by": actor_uid, "removed_reason": body.reason,
                  "status_before_removal": before, "removal_strike": body.strike}
        child = body.reason.startswith("minor")
        if body.target == "publication" and (cur.get("storage_path") or child):
            update["purge_after"] = _now() + timedelta(days=EVIDENCE_DAYS if child else REMOVED_HOLD_DAYS)
            if child:
                update["evidence"] = True
        ref.update(update)
        after = "removed"
        if body.target == "publication" and body.reason.startswith(("intimate", "minor")):
            pictures.block(db, cur, body.id)
            # The law asks for the copies too. Their posters may not know, so it is no strike.
            for other in pictures.copies(db, cur, body.id) if copies else []:
                _decide(actor_uid, role, body.model_copy(update={"id": other, "strike": False}), via, copies=False)
    elif body.action == "restore":
        if cur.get("purged_at"):
            raise HTTPException(409, "the file was already deleted after the 30-day hold")
        after = cur.get("status_before_removal") or live  # "waiting": back to the list, still not public
        if after in ("removed", "hidden"):
            after = live
        ref.update({"status": after, "purge_after": fs.DELETE_FIELD, "evidence": fs.DELETE_FIELD, "removal_strike": fs.DELETE_FIELD, "reports": 0,
                    "reports_counted": 0, **({"waiting_since": _now()} if after == "waiting" else {})})  # its 12 hours start again
        if body.target == "publication":
            pictures.unblock(db, cur)
        owner = cur.get("owner_uid") or cur.get("author_uid")
        if before == "removed" and cur.get("removal_strike") and owner:  # taken down by mistake: the strike goes too
            oref = db.collection("users").document(owner)
            oref.set({"strikes": max(0, int((oref.get().to_dict() or {}).get("strikes") or 0) - 1)}, merge=True)
    else:  # dismiss
        if before == "hidden":
            after = live
        ref.update({"status": after, "reports": 0, "reports_counted": 0})
    if body.target == "publication" and before == "hidden" and after == "private":  # hiding it had left it in the page's count
        db.collection("communities").document(cur["community_id"]).update({"publications": fs.Increment(-1)})
    if body.target == "publication" and (before == "ready") != (after == "ready") and cur.get("hashtags"):
        # Hashtag counts follow live uploads: down when one is taken down, up again when it's restored.
        from . import tagstore
        kind = (db.collection("communities").document(cur["community_id"]).get().to_dict() or {}).get("kind", "other")
        tagstore.count(db, cur["hashtags"], kind, +1 if after == "ready" else -1)
    if body.strike and body.action == "remove":
        owner = cur.get("owner_uid") or cur.get("author_uid")
        if owner:
            db.collection("users").document(owner).set({"strikes": fs.Increment(1)}, merge=True)
    return _close_reports(db, actor_uid, role, body, before, after, via)


def _close_reports(db, actor_uid: str, role: str, body: ModerateIn, before: str, after: str, via: str) -> dict:
    """Closes the item's open reports and writes the action to the audit log."""
    closed = 0
    fs = _fs()
    turned_down = []
    for r in db.collection("reports").where(filter=fs.FieldFilter("target_id", "==", body.id)).stream():
        d = r.to_dict() or {}
        if d.get("status") == "open" and d["target"] == body.target:  # a photo and its person share an id
            if d.get("urgent") and body.action in ("dismiss", "restore"):
                turned_down.append(d.get("reporter_uid"))
            r.reference.update({"status": "closed", "closed_by": actor_uid, "closed_at": _now(),
                                "outcome": body.action})
            blocks.decided(db, r.id, d.get("reporter_uid") if d.get("about_uid") else None)
            closed += 1
    if turned_down and body.target != "person" and after != "deleted":  # the next urgent report doesn't hide it again by itself (report())
        col = {"community": "communities", "publication": "publications", "comment": "discussions"}.get(body.target, "users")
        db.collection(col).document(body.id).set({"urgent_kept": True}, merge=True)
    for uid in filter(None, turned_down):
        db.collection("users").document(uid).set({"urgent_refused": fs.Increment(1)}, merge=True)
    audit.write(db, actor_uid, role, f"moderation.{body.action}", body.target, body.id, body.reason,
                before=before, after=after, extra={"strike": body.strike, "reports_closed": closed}, via=via)
    return {"ok": True, "status": after, "reports_closed": closed}


@router.post("/moderation")
def moderate(body: ModerateIn, c: Caller = Depends(moderator)) -> dict:
    """Moderators are Firebase accounts with the custom claim "moderator": true, set only from the Admin SDK
    (admin panel or cloud/deploy/make-admin.sh)."""
    return apply_moderation(c.uid, "moderator", body, via="app")


@router.get("/moderation/reports")
def open_reports(c: Caller = Depends(moderator)) -> dict:
    db = backend.get().db
    q = db.collection("reports").where(filter=_fs().FieldFilter("status", "==", "open")).limit(100)
    return {"reports": [{"id": s.id, **{k: (_iso(v) if isinstance(v, datetime) else v)
                                        for k, v in s.to_dict().items() if k not in ("reporter_uid", "about_uid")}}
                        for s in q.stream()]}


# ---------------------------------------------------------------- my name, and deleting my account

NAME_CHANGES = 5  # a day: each one rewrites the name on every post of that person


class ProfileIn(BaseModel):
    name: str = Field(min_length=1, max_length=60)
    username: str = Field(max_length=31)
    keep_files: str | None = Field(default=None, pattern="^(phone|cloud)$")


@router.put("/me/profile")
def set_profile(body: ProfileIn, c: Caller = Depends(caller)) -> dict:
    """The name and @username chosen on the setup page (allowed before an email address is confirmed: kit 19). Usernames share the handle namespace with communities,
    so a person can't take a community's handle or the other way round."""
    db = backend.get().db
    username = rules.clean_handle(body.username)
    problem = rules.handle_problem(username)
    if problem:
        raise HTTPException(422, problem.replace("Handles", "Usernames").replace("handle", "username"))
    name = " ".join(body.name.split())
    if rules.abusive(name) or rules.abusive(username):
        raise HTTPException(422, "choose a different name")
    user_ref = db.collection("users").document(c.uid)
    handle_ref = db.collection("handles").document(username)
    counter = _counter_ref(db, c.uid, "rename")
    fs = _fs()

    @fs.transactional
    def run(txn):
        held = handle_ref.get(transaction=txn)
        if held.exists and held.to_dict().get("user_uid") != c.uid:
            raise HTTPException(409, "this username is taken")
        me = user_ref.get(transaction=txn).to_dict() or {}
        old = me.get("username")
        if old and (me.get("name"), old) != (name, username):  # the first one is free; saving without a change too
            used = counter.get(transaction=txn)
            if ((used.to_dict() or {}).get("n", 0)) >= NAME_CHANGES:
                raise HTTPException(429, f"you can change your name {NAME_CHANGES} times a day, try again tomorrow")
            _take(txn, counter, used, NAME_CHANGES)
        if old and old != username:
            txn.delete(db.collection("handles").document(old))
        txn.set(handle_ref, {"user_uid": c.uid, "created_at": _now()})
        patch = {"name": name, "username": username}
        if body.keep_files:
            patch["keep_files"] = body.keep_files
        txn.set(user_ref, patch, merge=True)
        return {"name": name, "username": username}

    out = run(db.transaction())
    from . import ownpage
    ownpage.rename(db, c.uid)
    return out


@router.delete("/me")
def delete_me(c: Caller = Depends(caller)) -> dict:
    """Erases everything the server holds about this account, and the sign-in with it (erase.py)."""
    from . import erase
    erase.everything(c.uid)
    return {"ok": True}


# ---------------------------------------------------------------- push outbox

def drain_outbox(limit: int = 20) -> int:
    """Send pending pushes. Each row is leased in a transaction, so two instances never send it twice.
    The inbox is the record; a push is only a wake-up, so a failed push loses nothing."""
    be = backend.get()
    db = be.db
    fs = _fs()
    sent = 0
    pending = db.collection("outbox").where(filter=fs.FieldFilter("status", "==", "pending")).limit(limit).stream()
    for snap in pending:
        ref = snap.reference

        @fs.transactional
        def lease(txn):
            cur = ref.get(transaction=txn)
            d = cur.to_dict() or {}
            if d.get("status") != "pending" or (d.get("lease_until") and d["lease_until"] > _now()):
                return None
            txn.update(ref, {"lease_until": _now() + timedelta(minutes=2), "attempts": d.get("attempts", 0) + 1})
            return d

        try:
            row = lease(db.transaction())
        except Exception as e:  # noqa: BLE001 - another call is taking the same row: theirs. The post or comment is saved.
            log.info("push left to another call: %s", type(e).__name__)
            row = None
        if row is None:
            continue
        try:
            if row["kind"] == "topic":
                be.pusher.send_topic(row["topic"], row["data"], row.get("title", brand.name()), row.get("body", ""))
            else:
                tokens = []
                for uid in row["uids"][:20]:
                    tokens += [t.to_dict()["token"] for t in db.collection("push_tokens").where(
                        filter=fs.FieldFilter("uid", "==", uid)).limit(10).stream()]
                for dead in be.pusher.send_tokens(tokens, row["data"]):
                    db.collection("push_tokens").document(backend.token_id(dead)).delete()
            ref.update({"status": "sent", "sent_at": _now(), "expire_at": _now() + timedelta(days=7)})
            sent += 1
        except Exception as e:  # retried by the next drain; given up after 8 tries
            log.warning("push failed: %s", type(e).__name__)
            ref.update({"status": "failed" if row.get("attempts", 0) + 1 >= 8 else "pending",
                        "lease_until": _now() + timedelta(seconds=30 * 2 ** min(row.get("attempts", 0), 6))})
    return sent


SCHEDULER_AUDIENCE = os.environ.get("SC_SCHEDULER_AUDIENCE", "")
SCHEDULER_EMAIL = os.environ.get("SC_SCHEDULER_EMAIL", "")


@jobs.post("/internal/outbox")
def outbox_job(authorization: str | None = Header(default=None)) -> dict:
    """Retry job for Cloud Scheduler (every few minutes), authenticated with a Google OIDC token."""
    if not SCHEDULER_AUDIENCE or not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(403, "not allowed")
    from google.auth.transport.requests import Request as GRequest
    from google.oauth2 import id_token
    try:
        claims = id_token.verify_oauth2_token(authorization[7:], GRequest(), SCHEDULER_AUDIENCE)
    except Exception:
        raise HTTPException(403, "not allowed")
    if claims.get("email") != SCHEDULER_EMAIL or not claims.get("email_verified"):
        raise HTTPException(403, "not allowed")
    return {"sent": drain_outbox(50)}


# ---------------------------------------------------------------- tester updates

APP_LATEST = "app/latest.json"   # written by CI (communities-app.yml) next to the APK it uploads


def parse_latest(raw: bytes | None) -> dict | None:
    """The newest tester build CI uploaded, or None when there is none (or the file is unreadable)."""
    if not raw:
        return None
    try:
        d = json.loads(raw)
        build, path, sha = int(d["build"]), str(d["path"]), str(d["sha256"]).lower()
    except (ValueError, KeyError, TypeError):
        return None
    if build <= 0 or not path.startswith("app/") or ".." in path or len(sha) != 64:
        return None
    return {"build": build, "version_name": str(d.get("version_name", "")), "commit": str(d.get("commit", ""))[:12],
            "sha256": sha, "size": int(d.get("size") or 0), "notes": str(d.get("notes", ""))[:500], "path": path}


@router.get("/app/look")
def app_look(c: Caller = Depends(caller)) -> dict:
    """Home's look, set by admins in admin panel (config/home), and what is open for this person: "home" and
    "community" in plan (see access.py). The app asks for this before its first page."""
    from . import access
    db = backend.get().db
    me = db.collection("users").document(c.uid).get().to_dict() or {}
    access.register(db, c, me)
    admin = _folenzo_admin(db, c)
    return {"home": config.get("home"), "plan": access.plan(me, admin),
            "motion": config.get("motion"), "files": config.get("files"), "chat": config.get("chat"),
            "backgrounds": config.get("backgrounds"), "pictures": backs.for_phones(), "brand": brand.now()}


@router.get("/app/backgrounds/{bid}/{theme}")
def app_background(bid: str = Path(pattern="^[0-9a-f]{20}$"), theme: str = Path(pattern="^(light|dark)$"), c: Caller = Depends(caller)) -> dict:
    """A short link to a background in use, the same for everybody. Others an admin uploaded are not found."""
    d = backs.in_use().get(bid)
    if not d:
        raise HTTPException(404, "not found")
    return {"url": backend.get().download_url(d[theme]["path"]), "sha256": d[theme]["sha256"]}


def _folenzo_admin(db, c: Caller) -> bool:
    """A admin panel admin, however they signed in to the app: the same account (staff/{uid}), or another account
    with the same verified email as an active admin (e.g. Google in Console, email and password in the app)."""
    staff = db.collection("staff").document(c.uid).get().to_dict() or {}
    if staff.get("active") and staff.get("role") == "admin":
        return True
    if not c.email:
        return False
    from firebase_admin import firestore as fs
    hits = (db.collection("staff").where(filter=fs.FieldFilter("email", "==", c.email))
            .where(filter=fs.FieldFilter("active", "==", True)).limit(3).stream())
    return any((d.to_dict() or {}).get("role") == "admin" for d in hits)


@router.get("/app/latest")
def app_latest(c: Caller = Depends(caller)) -> dict:
    """Signed-in testers only: the newest build number and a short-lived download link, for Settings > Check for updates."""
    be = backend.get()
    latest = parse_latest(be.read_blob(APP_LATEST, 64 * 1024))
    if latest is None:
        raise HTTPException(404, "no tester build yet")
    path = latest.pop("path")
    return {**latest, "url": be.download_url(path), "expires_in": backend.SIGNED_URL_MINUTES * 60}


from . import usage as _usage  # noqa: E402,F401  registers /me/usage and /usage/summary (opt-in analytics)
from . import blocks  # noqa: E402  down here because it needs what is above
