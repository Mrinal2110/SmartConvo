"""Who gets in where: the details a person registers with, the lock on Home, and the permission for Community
("folenzo feed lock plan", 21 Dec; Bru 22 Dec: keep what Google gives, ask only for what is missing).

Everything here waits behind one switch, config/switches "premium_gate". Off: nobody is refused. On:
  Home       shows the newest posts, up to config/access "preview_posts", to anyone signed in; the rest opens once
             the person's details are complete (users/{uid}.registration)
  Posting    opens with the details too, on the person's own page (ownpage.py).
  Community  opens with the details too, for everyone (Master, 24 Dec: "its all one app now"). Until then it needed an
             admin's yes; who had one is still kept (users/{uid}.community_access, access_groups/{gid}) and decides nothing.
My Space, the account and a person's own things always work. The server refuses, not only the app.
"""

import threading
import time
from datetime import timedelta
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field

from ..auth import require_app
from . import agree, backend, config, rules
from .api import Caller, _folenzo_admin, _fs, _now, _profile, caller

router = APIRouter(prefix="/v1/c", dependencies=[Depends(require_app)])

FIELDS = ("first_name", "last_name", "country")
# The public launch is US first, and friends in India test it too (Bru, 25 Dec): the country decides which rules a person has.
# Older accounts may have another country's name. No city, state or mobile number: nothing in the app needs them.
COUNTRIES = ("United States", "India", "Another country")


# ---------------------------------------------------------------- the details

def problems(d: dict) -> dict[str, str]:
    """What is still missing or wrong, by field, in words the panel can show under the box."""
    out = {}
    if not d.get("first_name"):
        out["first_name"] = "Enter your first name"  # the last name may stay empty: many people have one name
    if not d.get("country"):
        out["country"] = "Choose where you live"
    return out


def register(db, c: Caller, me: dict) -> dict:
    """The person's registration. Made the first time they are seen, from what the sign-in gives (name and email) and
    what they already told folenzo. The Google photo is not kept."""
    have = me.get("registration")
    if have:
        return have
    _profile(db, c.uid)  # when the account was made; Console lists people by it
    first, _, last = " ".join((c.name or me.get("name") or "").split()).partition(" ")
    data = {"first_name": first[:40], "last_name": last[:40], "email": c.email,
            "source": c.provider, "created_at": _now(), "completed_at": None}
    db.collection("users").document(c.uid).set({"registration": data}, merge=True)
    return data


def details_out(d: dict) -> dict:
    return {**{k: d.get(k) or "" for k in (*FIELDS, "email")}, "missing": list(problems(d)), "complete": bool(d.get("completed_at"))}


@router.get("/me/details")
def my_details(c: Caller = Depends(caller)) -> dict:
    """"Open your feed": what the app already has, to confirm, and which boxes are still empty."""
    db = backend.get().db
    return details_out(register(db, c, db.collection("users").document(c.uid).get().to_dict() or {}))


class DetailsIn(BaseModel):
    """Only the fields sent change, so the panel can ask for just what is missing."""
    first_name: str | None = Field(default=None, max_length=40)
    last_name: str | None = Field(default=None, max_length=40)
    country: Literal[COUNTRIES] | None = None


@router.put("/me/details")
def set_details(body: DetailsIn, c: Caller = Depends(caller)) -> dict:
    """Saves the details; Home opens when all are there. 422 names each box that needs another look, and saves nothing."""
    db = backend.get().db
    ref = db.collection("users").document(c.uid)
    me = ref.get().to_dict() or {}
    d = dict(register(db, c, me))
    d.update({k: " ".join(v.split()) for k, v in body.model_dump(exclude_none=True).items()})
    wrong = problems(d)
    for k in ("first_name", "last_name"):
        if k not in wrong and d.get(k) and (rules.abusive(d[k]) or not any(ch.isalpha() for ch in d[k])):
            wrong[k] = "Check this one"
    if wrong:
        raise HTTPException(422, detail={"code": "details", "message": next(iter(wrong.values())), "fields": wrong})
    now = _now()
    d.update(completed_at=d.get("completed_at") or now, updated_at=now)
    patch = {"registration": d}
    if not me.get("name"):  # the name others see, until the person writes another in their profile
        patch["name"] = f"{d['first_name']} {d.get('last_name') or ''}".strip()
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


def plan(me: dict, admin: bool = False) -> dict:
    """What is open for this person now."""
    gate = config.get("switches")["premium_gate"]
    given = bool((me.get("registration") or {}).get("completed_at"))
    home = not gate or given or admin
    return {"premium_gate": gate, "signed_up": given,
            "details": given or (gate and admin), "home": home, "community": home,
            # How many posts Home shows before the details are given (None: no limit).
            "preview_posts": None if home else config.get("access")["preview_posts"]}


def preview_limit(db, c: Caller) -> int | None:
    """For GET /posts: how many posts this person may see, or None for all of them."""
    if not config.get("switches")["premium_gate"]:
        return None
    limit = plan(db.collection("users").document(c.uid).get().to_dict() or {})["preview_posts"]
    return None if limit is None or _folenzo_admin(db, c) else limit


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


# Which lock each address is behind. HOME, FINISH and COMMUNITY open together, with the details. A test fails when an address is in none of these lists, so a new one can't be
# left open by accident.
OPEN = {
    "GET /me/profile", "PATCH /me/profile", "POST /me/profile", "PUT /me/profile", "GET /usernames/{username}",
    "GET /me/details", "PUT /me/details", "GET /me/agree", "PUT /me/agree", "GET /me/blocks", "GET /me/blocks/find", "PUT /people/{username}/block", "DELETE /people/{username}/block",
    "PUT /me/came-by", "GET /me/tick", "POST /me/tick", "GET /me/photo", "PUT /me/photo", "DELETE /me/photo",
    "DELETE /me", "GET /app/look", "GET /app/backgrounds/{bid}/{theme}", "GET /app/latest", "POST /me/push-token", "DELETE /me/push-token", "POST /me/usage",
    # What is already mine: saved files in My Space, my alerts and questions, my own numbers and people.
    "GET /me/saves", "GET /me/marks", "DELETE /publications/{pid}/save", "GET /me/inbox", "POST /me/inbox/{item_id}/read",
    "GET /me/questions", "GET /me/analytics", "GET /me/totals", "GET /me/numbers", "GET /me/numbers/posts", "PUT /me/space", "GET /me/people", "GET /me/following", "GET /me/subs", "DELETE /me/followers/{username}",
    # Letting go and taking down always work, also after Community was taken away.
    "DELETE /communities/{cid}/follow", "DELETE /people/{username}/follow", "DELETE /people/{username}/friend",
    "DELETE /publications/{pid}", "DELETE /publications/{pid}/files/{file}", "DELETE /questions/{qid}", "DELETE /discussions/{did}", "DELETE /publications/{pid}/useful",
    "DELETE /publications/{pid}/repost", "DELETE /communities/{cid}/poster",
    "POST /reports", "POST /blocked", "GET /me/publications", "GET /me/hashtags", "PUT /me/home-hashtags",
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
# The steps after a post is started.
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
    "POST /notes/{nid}/reply", "GET /me/doubts", "GET /people", "GET /me/circle", "GET /community-names",
}


def check(request: Request, c: Caller = Depends(caller)) -> None:
    """On every Community address (see app.py): the age and the terms first, then the lock while its switch is on."""
    key = f"{request.method} {request.scope['route'].path.removeprefix('/v1/c')}"
    agree.check(key, c.uid)
    if not config.get("switches")["premium_gate"]:
        return
    if key in OPEN or key in PREVIEW:
        return
    db = backend.get().db
    now = plan(db.collection("users").document(c.uid).get().to_dict() or {})
    if key in PREVIEW_POST and (now["details"] or _shown(db, c.uid, request.path_params["pid"])):
        return
    if now["details"] or _folenzo_admin(db, c):
        return
    raise HTTPException(403, detail={"code": "details_needed", "message": "open your feed first: a few details are missing"})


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
    nothing, whatever is sent."""
    db = backend.get().db
    if body.code != "plain":
        return {"came_by": None}
    me = _profile(db, c.uid)
    had = me.get("came_by")
    if not had and _now() - me["created_at"] < timedelta(days=1):  # an older account only updated its app
        had = "plain"
        db.collection("users").document(c.uid).set({"came_by": had, "came_at": _now()}, merge=True)
    return {"came_by": had}
