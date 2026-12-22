"""Who has Community and the AI button, for many people at once (Bru, 22 Dec: "bulk access ... don't give a huge list").

An admin describes people (place, joined since, seen, has files), pastes a list, or searches a name; sees who matches;
and gives or takes access in one step that can be undone exactly for a day. Saved groups give access to everyone in them,
and one group fills itself: the people who installed with the Community QR code. Emails never leave here unmasked.
"""

import os
import random
import uuid
from datetime import datetime, timedelta, timezone
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel, Field

from ..communities import access, audit, backend
from .auth import Staff, admin_only

router = APIRouter()
MANY = 500          # people in one step
SCAN = 20000        # accounts read for one search
UNDO_HOURS = 24
What = Literal["community", "ai"]
KEPT = ("community_access", "ai_access", "groups", "groups_out")  # what a step may change on a person
FIELDS = ("name", "username", "registration", "created_at", "usage", "space", "publications", "came_by", "came_at", *KEPT)


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _iso(v):
    return v.astimezone(timezone.utc).isoformat().replace("+00:00", "Z") if isinstance(v, datetime) else None


def _fs():
    from firebase_admin import firestore
    return firestore


def everyone(db) -> list[tuple[str, dict]]:
    return [(s.id, s.to_dict() or {}) for s in db.collection("users").select(list(FIELDS)).limit(SCAN).stream()]


def admins(db) -> set[str]:
    return {s.id for s in db.collection("staff").stream()
            if (s.to_dict() or {}).get("active") and (s.to_dict() or {}).get("role") == "admin"}


def place(d: dict) -> str:
    return " ".join(((d.get("registration") or {}).get("city") or "").split()).title()


def person(uid: str, d: dict) -> dict:
    reg = d.get("registration") or {}
    return {"uid": uid, "name": d.get("name") or " ".join(x for x in (reg.get("first_name"), reg.get("last_name")) if x) or "",
            "username": d.get("username") or "", "place": place(d), "created_at": _iso(d.get("created_at")),
            "details": bool(reg.get("completed_at"))}


def last_seen(d: dict) -> datetime | None:
    """The last day the app reported use. Only people who share usage have one."""
    days = [u.get("last_seen") for u in (d.get("usage") or {}).values() if isinstance(u, dict)]
    return max((x for x in days if isinstance(x, datetime)), default=None)


def has_files(d: dict) -> bool:
    return any(int(x.get("files") or 0) for x in (d.get("space") or {}).values())


def named(d: dict, q: str) -> bool:
    """[q] starts the username, or any word of the name."""
    q = q.strip().lstrip("@").casefold()
    p = person("", d)
    words = p["name"].casefold()
    return bool(q) and (p["username"].casefold().startswith(q) or words.startswith(q) or f" {q}" in words)


@router.get("/access/options")
def options(s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    known, all_, staff = access.groups(db, fresh=True), everyone(db), admins(db)
    return {"places": sorted({place(d) for _, d in all_} - {""}), "accounts": len(all_),
            "in_community": sum(1 for u, d in all_ if u in staff or access.allowed(d, "community", known)),
            "sees_ai": sum(1 for u, d in all_ if u in staff or access.allowed(d, "ai", known))}


class MatchIn(BaseModel):
    what: What
    on: bool
    by: Literal["filter", "list", "name"] = "filter"
    place: str = Field(default="", max_length=60)
    joined_days: int | None = Field(default=None, ge=0, le=3650)  # None or 0: any time
    did: Literal["", "week", "files", "details"] = ""
    order: Literal["new", "active", "old", "random"] = "new"
    seed: int = 0
    limit: int = Field(default=MANY, ge=1, le=MANY)
    list_: list[str] = Field(default_factory=list, max_length=MANY, alias="list")
    q: str = Field(default="", max_length=60)


@router.post("/access/match")
def match(body: MatchIn, s: Staff = Depends(admin_only)) -> dict:
    """The people a step would change, before it is taken. matches counts all of them, people holds up to limit."""
    db = backend.get().db
    known, all_, staff = access.groups(db, fresh=True), everyone(db), admins(db)
    missing: list[str] = []
    if body.by == "list":
        names = {(d.get("username") or "").casefold(): u for u, d in all_ if d.get("username")}
        mails = {((d.get("registration") or {}).get("email") or "").casefold(): u for u, d in all_}
        by_uid, found = dict(all_), {}
        for raw in dict.fromkeys(x.strip()[:200] for x in body.list_):
            if not raw:
                continue
            key = raw.casefold()
            uid = mails.get(key) if "@" in key[1:] else names.get(key.lstrip("@"))
            if uid is None and "@" in key[1:]:  # an account that never opened Home has no email kept here
                from . import users
                rec = users.find(raw)
                uid = rec.uid if rec else None
            if uid is None:
                missing.append(raw)
            else:
                found[uid] = by_uid.get(uid, {})
        rows = list(found.items())
    elif body.by == "name":
        rows = [(u, d) for u, d in all_ if named(d, body.q)]
    else:
        since = _now() - timedelta(days=body.joined_days) if body.joined_days else None
        week = _now() - timedelta(days=7)
        want = body.place.strip().casefold()
        rows = [(u, d) for u, d in all_
                if (not want or place(d).casefold() == want)
                and (since is None or (d.get("created_at") or since) > since)
                and (body.did != "week" or (last_seen(d) or week) > week)
                and (body.did != "files" or has_files(d))
                and (body.did != "details" or (d.get("registration") or {}).get("completed_at"))]
    # Admins always have both, so no step here changes them.
    fits = [(u, d) for u, d in rows if u not in staff and access.allowed(d, body.what, known) != body.on]
    old = datetime.min.replace(tzinfo=timezone.utc)
    if body.by != "list":
        fits.sort(key=lambda r: r[0])
        if body.order == "random":
            random.Random(body.seed).shuffle(fits)
        elif body.order == "active":
            fits.sort(key=lambda r: last_seen(r[1]) or old, reverse=True)
        else:
            fits.sort(key=lambda r: r[1].get("created_at") or old, reverse=body.order == "new")
    return {"people": [person(u, d) for u, d in fits[:body.limit]], "matches": len(fits), "already": len(rows) - len(fits),
            "missing": missing}


# ------------------------------------------------------------------ steps, each with its undo

def _change(db, patches: dict[str, dict], befores: dict[str, dict], group: tuple[str, dict | None] | None = None) -> str:
    """Writes the changes together and keeps what was there before, so one undo puts back exactly that."""
    fs = _fs()
    batch = db.batch()
    for n, (uid, patch) in enumerate(patches.items()):
        batch.set(db.collection("users").document(uid), patch, merge=True)
        if n % 400 == 399:
            batch.commit()
            batch = db.batch()
    ref = db.collection("access_undo").document(uuid.uuid4().hex)
    batch.set(ref, {"people": [{"uid": u, "had": {k: v for k, v in befores[u].items() if k in patches[u]},
                                "new": [k for k in patches[u] if k not in befores[u]]} for u in patches],
                    "group": {"id": group[0], "had": group[1]} if group else None,
                    "at": _now(), "expire_at": _now() + timedelta(hours=UNDO_HOURS), "used": False})
    batch.commit()
    access.groups(db, fresh=True)
    return ref.id


def _people(db, uids: list[str]) -> dict[str, dict]:
    refs = [db.collection("users").document(u) for u in dict.fromkeys(uids)]
    return {x.id: x.to_dict() or {} for x in (db.get_all(refs) if refs else []) if x.exists}


class ApplyIn(BaseModel):
    what: What
    on: bool
    uids: list[str] = Field(min_length=1, max_length=MANY)
    group: str | None = Field(default=None, max_length=64)       # also add them to this saved group
    new_group: str | None = Field(default=None, max_length=60)   # or save them as a new one


@router.post("/access/apply")
def apply(body: ApplyIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    name = " ".join((body.new_group or "").split())
    if (body.group or name) and not body.on:
        raise HTTPException(422, "taking access away doesn't use a group")
    if body.group and name:
        raise HTTPException(422, "pick a group or make a new one, not both")
    known = access.groups(db, fresh=True)
    if body.group and body.group not in known:
        raise HTTPException(404, "no such group")
    gid, made = body.group, None
    if name:
        if any(g["name"].casefold() == name.casefold() for g in known.values()):
            raise HTTPException(409, "there is already a group with this name")
        gid = uuid.uuid4().hex[:12]
        made = (gid, None)
        db.collection("access_groups").document(gid).set(
            {"name": name, "community": body.what == "community", "ai": body.what == "ai", "created_at": _now(), "by": s.uid})
        known = access.groups(db, fresh=True)
    people, staff = _people(db, body.uids), admins(db)
    patches = {}
    for uid, d in people.items():
        if uid in staff:
            continue
        had, patch = access.allowed(d, body.what, known), {}
        if gid and gid not in (d.get("groups") or []):
            patch = {"groups": [*(d.get("groups") or []), gid], "groups_out": [g for g in d.get("groups_out") or [] if g != gid]}
        gives = bool(gid and known[gid].get(body.what))
        if had != body.on and not gives:
            patch |= access.grant(d, body.what, body.on, s.uid, known)
        elif gives and (d.get(f"{body.what}_access") or {}).get("on") is False:
            patch[f"{body.what}_access"] = _fs().DELETE_FIELD  # an earlier "no" is lifted
        if patch:
            patches[uid] = patch
    changed = sum(1 for u in patches if access.allowed(people[u], body.what, known) != body.on)
    undo = _change(db, patches, people, made)
    audit.write(db, s.uid, s.role, "access.apply", "group" if gid else "people", gid or "",
                after={"what": body.what, "on": body.on, "people": len(patches)}, extra={"uids": sorted(patches), "undo": undo})
    return {"changed": changed, "undo": undo, "group": gid}


class UndoIn(BaseModel):
    undo: str = Field(pattern="^[0-9a-f]{32}$")


@router.post("/access/undo")
def undo_step(body: UndoIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    fs = _fs()
    ref = db.collection("access_undo").document(body.undo)

    @fs.transactional
    def claim(txn) -> dict:
        d = ref.get(transaction=txn).to_dict()
        if d is None or d["used"] or d["expire_at"] < _now():
            raise HTTPException(410, "this can't be undone any more")
        txn.update(ref, {"used": True})
        return d
    d = claim(db.transaction())
    alive = _people(db, [p["uid"] for p in d["people"]])  # an account deleted since then must not come back
    batch, n = db.batch(), 0
    for p in d["people"]:
        if p["uid"] in alive:
            batch.update(db.collection("users").document(p["uid"]), {**p["had"], **{k: fs.DELETE_FIELD for k in p["new"]}})
            n += 1
            if n % 400 == 0:
                batch.commit()
                batch = db.batch()
    if d["group"]:
        g = db.collection("access_groups").document(d["group"]["id"])
        batch.set(g, d["group"]["had"]) if d["group"]["had"] is not None else batch.delete(g)
    batch.commit()
    access.groups(db, fresh=True)
    audit.write(db, s.uid, s.role, "access.undo", "undo", body.undo, after={"people": n})
    return {"ok": True, "people": n}


# ------------------------------------------------------------------ saved groups

def _members(db, gid: str, limit: int = SCAN):
    return db.collection("users").where(filter=_fs().FieldFilter("groups", "array_contains", gid)).select(list(FIELDS)).limit(limit).stream()


def _group(gid: str, g: dict, count: int) -> dict:
    return {"id": gid, "name": g.get("name", ""), "count": count, "community": bool(g.get("community")), "ai": bool(g.get("ai")),
            "code": {"on": bool(g.get("code_on", True))} if gid == access.CODE_GROUP else None}


@router.get("/access/groups")
def list_groups(s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    known = access.groups(db, fresh=True)
    counts: dict[str, int] = {}
    for _, d in everyone(db):
        for g in d.get("groups") or []:
            counts[g] = counts.get(g, 0) + 1
    order = sorted(known, key=lambda i: (i != access.CODE_GROUP, known[i].get("name", "").casefold()))
    return {"items": [_group(i, known[i], counts.get(i, 0)) for i in order]}


def _group_or_404(db, gid: str) -> dict:
    g = access.groups(db, fresh=True).get(gid)
    if g is None:
        raise HTTPException(404, "no such group")
    return g


@router.get("/access/groups/{gid}")
def get_group(gid: str, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    g = _group_or_404(db, gid)
    rows = sorted(((x.id, x.to_dict() or {}) for x in _members(db, gid)), key=lambda r: person(*r)["name"].casefold())
    return {**_group(gid, g, len(rows)), "people": [person(u, d) for u, d in rows[:MANY]]}


class GroupIn(BaseModel):
    community: bool | None = None
    ai: bool | None = None
    code_on: bool | None = None
    remove_uids: list[str] = Field(default_factory=list, max_length=MANY)


@router.put("/access/groups/{gid}")
def put_group(gid: str, body: GroupIn, s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    g = _group_or_404(db, gid)
    if body.code_on is not None and gid != access.CODE_GROUP:
        raise HTTPException(422, "this group has no code")
    new = {**g, **{k: v for k in ("community", "ai", "code_on") if (v := getattr(body, k)) is not None}}
    if new != g:
        db.collection("access_groups").document(gid).set(new)
    people = {u: d for u, d in _people(db, body.remove_uids).items() if gid in (d.get("groups") or [])}
    patches = {u: {"groups": [x for x in d["groups"] if x != gid], "groups_out": sorted({*(d.get("groups_out") or []), gid})}
               for u, d in people.items()}
    undo = _change(db, patches, people, (gid, g) if new != g else None)
    audit.write(db, s.uid, s.role, "access.group", "group", gid, before={k: g.get(k) for k in ("community", "ai", "code_on")},
                after={k: new.get(k) for k in ("community", "ai", "code_on")}, extra={"removed": sorted(patches), "undo": undo})
    return {"undo": undo}


@router.delete("/access/groups/{gid}")
def delete_group(gid: str, s: Staff = Depends(admin_only)) -> dict:
    """People keep what they have from elsewhere. Their record still names the group, so undo only has to put it back."""
    if gid == access.CODE_GROUP:
        raise HTTPException(409, "the QR code's group can't be deleted; switch the code off instead")
    db = backend.get().db
    g = _group_or_404(db, gid)
    db.collection("access_groups").document(gid).delete()
    undo = _change(db, {}, {}, (gid, g))
    audit.write(db, s.uid, s.role, "access.group_delete", "group", gid, before={"name": g.get("name")}, extra={"undo": undo})
    return {"undo": undo}


# ------------------------------------------------------------------ the two QR codes

@router.get("/installs")
def installs(days: int = Query(default=30, ge=1, le=90), s: Staff = Depends(admin_only)) -> dict:
    """How each code spreads: each person once, by the first code they came in through and the day they did."""
    be = backend.get()
    base = os.environ.get("SC_PUBLIC_URL", "https://dore-api-27191889478.us-central1.run.app").rstrip("/")
    today = _now().date()
    series = {(today - timedelta(days=i)).strftime("%Y%m%d"): {"plain": 0, "community": 0} for i in reversed(range(days))}
    total, in_range, places = {"plain": 0, "community": 0}, {"plain": 0, "community": 0}, {}
    for _, d in everyone(be.db):
        code = d.get("came_by")
        if code not in total:
            continue
        total[code] += 1
        day = d["came_at"].astimezone(timezone.utc).strftime("%Y%m%d")
        if day in series:
            series[day][code] += 1
            in_range[code] += 1
            places.setdefault(place(d), {"plain": 0, "community": 0})[code] += 1
    g = access.groups(be.db, fresh=True)[access.CODE_GROUP]

    def code_row(name: str) -> dict:
        path = access.install_path(be, name == "community")
        return {"url": base + path if path else None, "total": total[name], "in_range": in_range[name]}
    return {"codes": {"plain": code_row("plain"),
                      "community": {**code_row("community"), "on": bool(g.get("code_on", True)), "group_id": access.CODE_GROUP}},
            "series": [{"day": k, **v} for k, v in series.items()],
            "places": sorted(({"place": k, **v} for k, v in places.items()), key=lambda r: (-(r["plain"] + r["community"]), r["place"]))}
