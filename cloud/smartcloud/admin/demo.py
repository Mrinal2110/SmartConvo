"""Demo data from DoRe Console: count, load and remove the made-up Community data (cloud/tools/seed_demo.py).

Everything it makes is tagged demo=true and skipped by the learning loop. Big jobs run in steps of about 40
seconds: each call does what fits and says whether it is done, and the Console calls again until it is.
Admins only; every step is written to the audit log.
"""

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field

from ..communities import audit, backend
from .auth import Staff, admin_only, any_staff

router = APIRouter(prefix="/demo")
STEP_SECONDS = 40


class DemoIn(BaseModel):
    reason: str = Field(default="", max_length=300)


class AccountIn(BaseModel):
    username: str = Field(min_length=1, max_length=40, pattern=r"^@?[A-Za-z0-9_]+$")
    reason: str = Field(default="", max_length=300)


@router.post("/account/{action}")
def demo_account(action: str, body: AccountIn, s: Staff = Depends(admin_only)) -> dict:
    """Give one tester account the demo data: link = it follows every demo community and owns "My demo notes";
    people = 60 made-up people follow it and it follows 40 back (friends). Repeatable."""
    from tools import seed_demo
    name = body.username.lstrip("@").lower()
    if action == "link":
        out = seed_demo.link(name)
        ok = out.get("linked", False)
    elif action == "people":
        out = seed_demo.people(name)
        ok = out.get("people") is not False
    else:
        raise HTTPException(404, "unknown action")
    if not ok:
        raise HTTPException(404, f"no account with the username @{name}")
    audit.write(backend.get().db, s.uid, s.role, f"demo.{action}", "user", name, body.reason, before=None, after=out)
    return {"done": True, "result": out, "counts": seed_demo.status()}


@router.get("")
def demo_status(s: Staff = Depends(any_staff)) -> dict:
    from tools import seed_demo
    counts = seed_demo.status()
    return {"counts": counts, "plan": {
        "communities": len(seed_demo.COMMUNITIES) + len(seed_demo.MORE_COMMUNITIES) + len(seed_demo.crowd_plan()) + 1,
        "publications": sum(len(c[6]) for c in seed_demo.COMMUNITIES) + len(seed_demo.NOTICES)
                        + sum(len(c["posts"]) for c in seed_demo.crowd_plan())}}


@router.post("/{action}")
def demo_step(action: str, body: DemoIn | None = None, s: Staff = Depends(admin_only)) -> dict:
    from tools import seed_demo
    if action == "load":
        out = seed_demo.apply(seconds=STEP_SECONDS)
        if out["done"]:
            out = {"first": out, "crowd": seed_demo.crowd(seconds=STEP_SECONDS)}
            out["done"] = out["crowd"]["done"]
            if out["done"]:
                out["keywords"] = seed_demo.backfill_keywords()
    elif action == "remove":
        out = seed_demo.remove(seconds=STEP_SECONDS)
    else:
        raise HTTPException(404, "unknown action")
    audit.write(backend.get().db, s.uid, s.role, f"demo.{action}", "demo", "all", (body.reason if body else ""),
                before=None, after={"done": out["done"]})
    return {"done": out["done"], "counts": seed_demo.status()}
