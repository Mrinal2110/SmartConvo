"""Holding a file folenzo can't understand, and pausing a person whose posted code tried to leave its box.

Plain helpers with no routes in them, so api.py can use them: the phone's report is in alarms.py, and what staff decide
is in admin/safety.py.
"""

from fastapi import HTTPException

from . import brand, rules

UNKNOWN = "application/octet-stream"  # what a phone sends for a type it has no name for


def hold_reason(p: dict, unread: list[str]) -> str | None:
    """Why a post waits for staff, or None when it goes live. [unread]: the files that couldn't be opened. A scan or a
    comic opens and only has no words, so it isn't held."""
    types = [p.get("mime")] + [f.get("mime") for f in p.get("files") or []]
    if p.get("kind") == "file" and any(t == UNKNOWN or t not in rules.MIME for t in types):
        return "unknown_type"
    return "cant_open" if unread else None


def refuse_paused(db, uid: str) -> None:
    """An open alarm on something this person posted stops them from posting until an admin has looked."""
    if (db.collection("users").document(uid).get().to_dict() or {}).get("posting_paused"):
        raise HTTPException(403, detail={"code": "posting_paused",
                                         "message": f"you can't post for now: {brand.name()} is checking a file of yours"})
