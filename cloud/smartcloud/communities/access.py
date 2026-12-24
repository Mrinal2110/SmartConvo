"""Who gets in where: the details a person registers with, the lock on Home, and the permission for Community
("dore feed lock plan", 21 Dec; Bru 22 Dec: keep what Google gives, ask only for what is missing).

Everything here waits behind one switch, config/switches "premium_gate". Off: nobody is refused. On:
  Home       shows the newest posts, up to config/access "preview_posts", to anyone signed in; the rest opens once
             the person's details are complete (users/{uid}.registration)
  Posting    opens with the details too, on the person's own page (ownpage.py).
  Community  opens for dore's admins, and for people an admin allowed: one by one (users/{uid}.community_access), in a
             saved group (access_groups/{gid}), or by installing with the Community QR code. They give their details too.
             Running a community gives no way in (Bru, 22 Dec: "locked for everyone except admin").
My Space, the account and a person's own things always work. The server refuses, not only the app.
"""

import re
import threading
import time
from datetime import timedelta

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field

from ..auth import require_app
from . import backend, config, rules
from .api import Caller, _dore_admin, _fs, _now, _profile, caller

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

FIELDS = ("first_name", "last_name", "mobile", "country", "state", "city")
INDIA = "India"
STATES = (
    "Andaman and Nicobar Islands", "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chandigarh", "Chhattisgarh",
    "Dadra and Nagar Haveli and Daman and Diu", "Delhi", "Goa", "Gujarat", "Haryana", "Himachal Pradesh",
    "Jammu and Kashmir", "Jharkhand", "Karnataka", "Kerala", "Ladakh", "Lakshadweep", "Madhya Pradesh", "Maharashtra",
    "Manipur", "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Puducherry", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu",
    "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal")


# ---------------------------------------------------------------- the details

def clean_mobile(raw: str, country: str) -> str | None:
    """The number as it is kept ("+919876543210"), or None when it can't be one. India: ten digits starting 6 to 9,
    with or without +91 or a 0 in front, and at least three different digits. Elsewhere: 6 to 14 digits."""
    text = raw.strip()
    if not text or re.search(r"[^\d+\s().-]", text) or "+" in text[1:]:
        return None
    digits = re.sub(r"\D", "", text)
    if country == INDIA:
        if text.startswith("+") and not digits.startswith("91"):
            return None
        if len(digits) == 12 and digits.startswith("91"):
            digits = digits[2:]
        elif len(digits) == 11 and digits.startswith("0"):
            digits = digits[1:]
        if not re.fullmatch(r"[6-9]\d{9}", digits) or len(set(digits)) < 3:
            return None
        return "+91" + digits
    return ("+" if text.startswith("+") else "") + digits if 6 <= len(digits) <= 14 else None


def _state(raw: str) -> str | None:
    return next((s for s in STATES if s.casefold() == raw.casefold()), None)


def problems(d: dict) -> dict[str, str]:
    """What is still missing or wrong, by field, in words the panel can show under the box."""
    out = {}
    india = d.get("country") == INDIA
    if not d.get("first_name"):
        out["first_name"] = "Enter your first name"
    if not d.get("last_name"):
        out["last_name"] = "Enter your last name"
    if not d.get("country"):
        out["country"] = "Choose your country"
    # The number is the person's choice (round 4, 23 Dec); one they give has to be a number.
    if d.get("mobile") and not clean_mobile(d["mobile"], d.get("country") or INDIA):
        out["mobile"] = "Enter a 10-digit Indian mobile number" if india or not d.get("country") else "Enter your mobile number"
    if not d.get("state") or (india and not _state(d["state"])):
        out["state"] = "Choose your state" if india else "Enter your state"
    if not d.get("city"):
        out["city"] = "Enter your city"
    return out


def register(db, c: Caller, me: dict) -> dict:
    """The person's registration. Made the first time they are seen, from what the sign-in gives (name and email) and
    what they already told dore. The Google photo is not kept."""
    have = me.get("registration")
    if have:
        return have
    _profile(db, c.uid)  # when the account was made; Console lists people by it
    old = me.get("premium") or {}  # the sign-up of 20 Dec: name, mobile and city
    first, _, last = " ".join((old.get("name") or c.name or me.get("name") or "").split()).partition(" ")
    data = {"first_name": first[:40], "last_name": last[:40], "email": c.email, "country": INDIA,
            "mobile": clean_mobile(old.get("mobile") or "", INDIA) or "", "state": "", "city": old.get("city") or "",
            "source": c.provider, "created_at": _now(), "completed_at": None}
    db.collection("users").document(c.uid).set({"registration": data}, merge=True)
    return data


def details_out(d: dict) -> dict:
    wrong = problems(d)
    # An empty number is still a box to show, though it isn't needed.
    return {**{k: d.get(k) or "" for k in (*FIELDS, "email")}, "missing": [f for f in FIELDS if f in wrong or (f == "mobile" and not d.get(f))],
            "complete": bool(d.get("completed_at"))}


def place_of(me: dict) -> str | None:
    """City and country under the person's name on their posts, only when they turned it on themselves."""
    d = me.get("registration") or {}
    return ", ".join(x for x in (d.get("city"), d.get("country")) if x) or None if me.get("show_place") is True else None


@router.get("/me/details")
def my_details(c: Caller = Depends(caller)) -> dict:
    """"Open your feed": what dore already has, to confirm, and which boxes are still empty."""
    db = backend.get().db
    me = db.collection("users").document(c.uid).get().to_dict() or {}
    return {**details_out(register(db, c, me)), "states": list(STATES), "show_place": me.get("show_place") is True}


class PlaceIn(BaseModel):
    show: bool


@router.put("/me/place")
def show_place(body: PlaceIn, c: Caller = Depends(caller)) -> dict:
    """The person's own switch. The city and country were given to open the feed, so nobody else sees them until it is on."""
    backend.get().db.collection("users").document(c.uid).set({"show_place": body.show}, merge=True)
    return {"show_place": body.show}


class DetailsIn(BaseModel):
    """Only the fields sent change, so the panel can ask for just what is missing."""
    first_name: str | None = Field(default=None, max_length=40)
    last_name: str | None = Field(default=None, max_length=40)
    mobile: str | None = Field(default=None, max_length=24)
    country: str | None = Field(default=None, max_length=60)
    state: str | None = Field(default=None, max_length=60)
    city: str | None = Field(default=None, max_length=60)


@router.put("/me/details")
def set_details(body: DetailsIn, c: Caller = Depends(caller)) -> dict:
    """Saves the details; Home opens when all are there. 422 names each box that needs another look, and saves nothing."""
    db = backend.get().db
    ref = db.collection("users").document(c.uid)
    me = ref.get().to_dict() or {}
    d = dict(register(db, c, me))
    d.update({k: " ".join(v.split()) for k, v in body.model_dump(exclude_none=True).items()})
    wrong = problems(d)
    for k in ("first_name", "last_name", "city", "state"):
        if k not in wrong and (rules.abusive(d[k]) or not any(ch.isalpha() for ch in d[k])):
            wrong[k] = "Check this one"
    if wrong:
        raise HTTPException(422, detail={"code": "details", "message": next(iter(wrong.values())), "fields": wrong})
    now = _now()
    d.update(mobile=clean_mobile(d["mobile"], d["country"]), completed_at=d.get("completed_at") or now, updated_at=now)
    if d["country"] == INDIA:
        d["state"] = _state(d["state"])
    patch = {"registration": d}
    if not me.get("name"):  # the name others see, until the person writes another in their profile
        patch["name"] = f"{d['first_name']} {d['last_name']}"
    ref.set(patch, merge=True)
    if "name" in patch:
        from . import ownpage
        ownpage.rename(db, c.uid)
    return details_out(d)


# ---------------------------------------------------------------- the lock

_GROUPS_TTL = 15.0
_groups: tuple[float, dict] = (0.0, {})
_groups_lock = threading.Lock()


def groups(db, fresh: bool = False) -> dict[str, dict]:
    """The saved groups by id, without their people (users/{uid}.groups says who is in which). Kept for a few seconds."""
    global _groups
    with _groups_lock:
        at, kept = _groups
    if not fresh and at and time.monotonic() - at < _GROUPS_TTL:
        return kept
    kept = {s.id: s.to_dict() or {} for s in db.collection("access_groups").stream()}
    with _groups_lock:
        _groups = (time.monotonic(), kept)
    return kept


def allowed(me: dict, what: str, known: dict[str, dict]) -> bool:
    """Whether [me] was given [what] ("community"): by an admin directly, or by a group they are in."""
    return bool((me.get(f"{what}_access") or {}).get("on")) or any(known.get(g, {}).get(what) for g in me.get("groups") or [])


def plan(me: dict, admin: bool = False, db=None) -> dict:
    """What is open for this person now."""
    gate = config.get("switches")["premium_gate"]
    given = bool((me.get("registration") or {}).get("completed_at"))
    home = not gate or given or admin
    community = not gate or admin or (given and allowed(me, "community", groups(db or backend.get().db)))
    return {"premium_gate": gate, "signed_up": given or bool((me.get("premium") or {}).get("signed_up_at")),
            "details": given or (gate and admin), "home": home, "community": community,
            # How many posts Home shows before the details are given (None: no limit).
            "preview_posts": None if home else config.get("access")["preview_posts"]}


def preview_limit(db, c: Caller) -> int | None:
    """For GET /posts: how many posts this person may see, or None for all of them."""
    if not config.get("switches")["premium_gate"]:
        return None
    limit = plan(db.collection("users").document(c.uid).get().to_dict() or {})["preview_posts"]
    return None if limit is None or _dore_admin(db, c) else limit


def take_preview(db, uid: str, pids: list[str], limit: int) -> set[str]:
    """Every post Home has shown this person before their details, after adding new ones from [pids] (newest first)
    while there is room. One limit in total: picking other hashtags gives no new posts (Bru, 22 Dec)."""
    ref = db.collection("previews").document(uid)
    fs = _fs()

    @fs.transactional
    def run(txn) -> set[str]:
        had = (ref.get(transaction=txn).to_dict() or {}).get("ids") or []
        new = [p for p in pids if p not in had][:max(0, limit - len(had))]
        if new:
            txn.set(ref, {"ids": had + new, "updated_at": _now()})
        return {*had, *new}
    return run(db.transaction())


def _shown(db, uid: str, pid: str) -> bool:
    return pid in ((db.collection("previews").document(uid).get().to_dict() or {}).get("ids") or [])


# Which lock each address is behind. A test fails when an address is in none of these lists, so a new one can't be
# left open by accident.
OPEN = {
    "GET /me/profile", "PATCH /me/profile", "POST /me/profile", "PUT /me/profile", "GET /usernames/{username}",
    "GET /me/details", "PUT /me/details", "PUT /me/place", "PUT /me/premium", "PUT /me/came-by", "GET /me/tick", "POST /me/tick", "GET /me/photo", "PUT /me/photo", "DELETE /me/photo",
    "DELETE /me", "GET /app/look", "GET /app/latest", "POST /me/push-token", "DELETE /me/push-token", "POST /me/usage",
    # What is already mine: saved files in My Space, my alerts and questions, my own numbers and people.
    "GET /me/saves", "GET /me/marks", "DELETE /publications/{pid}/save", "GET /me/inbox", "POST /me/inbox/{item_id}/read",
    "GET /me/questions", "GET /me/analytics", "GET /me/totals", "GET /me/numbers", "GET /me/numbers/posts", "PUT /me/space", "GET /me/people", "GET /me/following", "GET /me/subs", "DELETE /me/followers/{username}",
    # Letting go and taking down always work, also after Community was taken away.
    "DELETE /communities/{cid}/follow", "DELETE /people/{username}/follow", "DELETE /people/{username}/friend",
    "DELETE /publications/{pid}", "DELETE /publications/{pid}/files/{file}", "DELETE /questions/{qid}", "DELETE /discussions/{did}", "DELETE /publications/{pid}/useful",
    "DELETE /publications/{pid}/repost", "DELETE /communities/{cid}/poster",
    "POST /reports", "POST /blocked", "GET /me/publications", "GET /me/hashtags", "DELETE /me/hashtags/{tag}",
    # Staff only, checked on their own.
    "POST /moderation", "GET /moderation/reports", "GET /usage/summary",
}
# Before the details are given the person may only look at Home's first posts (Bru, 22 Dec; GET /posts keeps to the limit
# itself) and the pictures on them. Opening a file, saving, the bulb, Repost and comments all ask for the details.
PREVIEW = {"GET /posts", "POST /me/seen", "GET /hashtags", "GET /hashtags/find", "GET /hashtags/numbers"}
PREVIEW_POST = {"GET /publications/{pid}/cover"}
HOME = {
    "GET /feed", "GET /me/activity", "GET /publications/{pid}", "GET /publications/{pid}/download", "GET /publications/{pid}/supplies",
    "PUT /publications/{pid}/save", "PUT /publications/{pid}/view", "GET /publications/{pid}/passages",
    "GET /publications/{pid}/discussions", "PUT /publications/{pid}/useful", "PUT /publications/{pid}/repost",
    # Posting is open to everyone who gave their details (Mrinal, 23 Dec), on their own page; and a poster can be looked
    # up and followed.
    "POST /me/publications", "POST /me/publications/{pid}/again", "POST /me/hashtags", "GET /people/{username}/publications", "GET /people/{username}", "GET /people/{username}/photo", "PUT /people/{username}/follow",
    "PUT /publications/{pid}/reactions", "POST /publications/{pid}/discussions", "POST /publications/{pid}/notes",
}
# The steps after a post is started. On a person's own page they open with the details, in a community with Community.
FINISH = {
    "POST /publications/{pid}/upload-error", "PUT /publications/{pid}/content", "POST /publications/{pid}/publish",
    "PUT /publications/{pid}/cover", "PUT /publications/{pid}/supplies",
}
COMMUNITY = {
    "GET /discover", "GET /search", "POST /communities", "GET /communities/{cid}", "GET /handles/{handle}",
    "GET /communities/{cid}/publications", "GET /communities/{cid}/stats", "GET /communities/{cid}/doubts",
    "GET /communities/{cid}/questions", "POST /communities/{cid}/questions", "POST /questions/{qid}/answer",
    "PUT /communities/{cid}/follow", "POST /communities/{cid}/settings", "PUT /communities/{cid}/poster",
    "GET /communities/{cid}/poster", "POST /communities/{cid}/admins", "DELETE /communities/{cid}/admins/{uid}",
    "POST /communities/{cid}/publications", "GET /communities/{cid}/notes",
    "POST /notes/{nid}/reply", "GET /me/doubts", "GET /people",
}


def check(request: Request, c: Caller = Depends(caller)) -> None:
    """On every Community address (see app.py). Reads the person's record only while the switch is on."""
    if not config.get("switches")["premium_gate"]:
        return
    key = f"{request.method} {request.scope['route'].path.removeprefix('/v1/c')}"
    if key in OPEN or key in PREVIEW:
        return
    db = backend.get().db
    now = plan(db.collection("users").document(c.uid).get().to_dict() or {})
    if key in PREVIEW_POST and (now["details"] or _shown(db, c.uid, request.path_params["pid"])):
        return
    if now["details"] and (key in HOME or now["community"]) or _dore_admin(db, c):
        return
    if now["details"] and key in FINISH and (
            db.collection("publications").document(request.path_params["pid"]).get().to_dict() or {}).get("personal"):
        return
    if not now["details"]:
        raise HTTPException(403, detail={"code": "details_needed", "message": "open your feed first: a few details are missing"})
    raise HTTPException(403, detail={"code": "community_closed", "message": "Community isn't open for your account"})


def grant(me: dict, what: str, on: bool, by: str, known: dict[str, dict]) -> dict:
    """The change to users/{uid} that gives or takes [what]. Taking it also takes the person out of every group that gives
    it."""
    patch = {f"{what}_access": {"on": on, "by": by, "at": _now()}}
    if on:
        return patch
    mine = me.get("groups") or []
    out = [g for g in mine if known.get(g, {}).get(what)]
    return {**patch, "groups": [g for g in mine if g not in out], "groups_out": sorted({*(me.get("groups_out") or []), *out})}


def set_community(db, uid: str, on: bool, by: str) -> None:
    ref = db.collection("users").document(uid)
    ref.set(grant(ref.get().to_dict() or {}, "community", on, by, groups(db, fresh=True)), merge=True)


# ---------------------------------------------------------------- the QR code

class CameIn(BaseModel):
    code: str = Field(max_length=64)


@router.put("/me/came-by")
def came_by(body: CameIn, c: Caller = Depends(caller)) -> dict:
    """The app from the QR code says so after sign-in, only so installs can be counted, each person once. It opens
    nothing, whatever is sent: Community comes from an admin alone (Bru, 22 Dec: one QR code)."""
    db = backend.get().db
    if body.code != "plain":
        return {"came_by": None}
    me = _profile(db, c.uid)
    had = me.get("came_by")
    if not had and _now() - me["created_at"] < timedelta(days=1):  # an older account only updated its app
        had = "plain"
        db.collection("users").document(c.uid).set({"came_by": had, "came_at": _now()}, merge=True)
    return {"came_by": had}
