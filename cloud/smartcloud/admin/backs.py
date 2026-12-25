"""Uploading backgrounds for Profile, Community and My Space. Admins only, like changing which one is in use (PUT /settings)."""

import secrets
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Path, Request
from pydantic import BaseModel, Field

from ..communities import audit, backend, backs
from .auth import Staff, admin_only

router = APIRouter()


@router.get("/backgrounds")
def list_backgrounds(s: Staff = Depends(admin_only)) -> dict:
    """Every background ever uploaded, newest first, with links that work for some minutes."""
    be = backend.get()
    found = [(d.id, d.to_dict()) for d in be.db.collection("backgrounds").limit(backs.MAX_KEPT * 2).stream()]
    rows = sorted((x for x in found if x[1].get("ready")), key=lambda x: x[1]["at"], reverse=True)
    return {"items": [{"id": i, "name": d["name"], "kind": d["kind"], "at": d["at"].astimezone(timezone.utc).isoformat().replace("+00:00", "Z"),
                       **{t: {"url": be.download_url(d[t]["path"]), "wide": d[t]["wide"], "high": d[t]["high"], "size": d[t]["size"]}
                          for t in backs.THEMES}} for i, d in rows]}


class NewIn(BaseModel):
    name: str = Field(min_length=1, max_length=60)


@router.post("/backgrounds")
def start_background(body: NewIn, s: Staff = Depends(admin_only)) -> dict:
    """An empty one; its light and dark files follow. Nobody sees it before both are there and it is published."""
    name = " ".join(body.name.split())
    if not name:
        raise HTTPException(422, "give it a name")
    col = backend.get().db.collection("backgrounds")
    if len(list(col.where("ready", "==", True).select([]).stream())) >= backs.MAX_KEPT:
        raise HTTPException(409, f"{backs.MAX_KEPT} backgrounds are kept, which is the most")
    bid = secrets.token_hex(10)
    col.document(bid).set({"name": name, "ready": False, "at": datetime.now(timezone.utc), "by": s.uid})
    return {"id": bid}


@router.put("/backgrounds/{bid}/{theme}", max_body_size=backs.MAX_MOVING + 1024)
async def put_background(request: Request, bid: str = Path(pattern="^[0-9a-f]{20}$"), theme: str = Path(pattern="^(light|dark)$"),
                         s: Staff = Depends(admin_only)) -> dict:
    db = backend.get().db
    ref = db.collection("backgrounds").document(bid)
    d = ref.get().to_dict()
    if not d:
        raise HTTPException(404, "not found")
    if d["ready"]:
        raise HTTPException(409, "this background is finished; upload a new one instead")
    data = await request.body()
    from starlette.concurrency import run_in_threadpool
    try:
        x = await run_in_threadpool(backs.checked, data)
    except backs.Refused as e:
        raise HTTPException(422, str(e))
    other = d.get("dark" if theme == "light" else "light")
    if other and d["kind"] != x["kind"]:
        raise HTTPException(422, "the light and the dark one must both be pictures or both be videos")
    kept = await run_in_threadpool(backs.keep, bid, theme, x)
    ref.update({theme: kept, "kind": x["kind"], "ready": bool(other)})
    if other:
        audit.write(db, s.uid, s.role, "background.upload", "background", bid, after={"name": d["name"], "kind": x["kind"]})
    return {"ok": True, "ready": bool(other), "kind": x["kind"]}
