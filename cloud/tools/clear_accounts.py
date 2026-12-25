"""Clears the test data before real use (Bru, 22 Dec 2026): every account that isn't an admin of admin panel, with all it
made, and all made-up demo data. Admin accounts keep everything they made themselves.

    python -m tools.clear_accounts list          # counts only, changes nothing
    python -m tools.clear_accounts clear <code>  # deletes; <code> is the one "list" printed

"list" prints a short code made from exactly which accounts would go and which would stay. "clear" works out the same
code again and refuses when it differs, so nobody who signed up after the list was approved is deleted. The output is
numbers only: this repository's logs are public. Deleting can't be undone.
"""

import hashlib
import sys
from datetime import datetime, timedelta, timezone

COLLECTIONS = ("communities", "publications", "discussions", "community_questions", "notes", "saves", "follows", "people_follows")


def _accounts(be) -> tuple[list, list]:
    """(stay, go): Firebase sign-ins, split by who is an active admin in the staff list."""
    from firebase_admin import auth
    admins = {s.id for s in be.db.collection("staff").stream()
              if (s.to_dict() or {}).get("active") and (s.to_dict() or {}).get("role") == "admin"}
    people = list(auth.list_users(app=be.app).iterate_all())
    return [u for u in people if u.uid in admins], [u for u in people if u.uid not in admins]


def _code(stay: list, go: list) -> str:
    text = "|".join(sorted(u.uid for u in stay)) + "#" + "|".join(sorted(u.uid for u in go))
    return hashlib.sha256(text.encode()).hexdigest()[:12]


def plan(be) -> dict:
    from smartcloud.communities import erase  # noqa: F401 - fails here, not half-way, when the erase code can't load
    db = be.db
    stay, go = _accounts(be)
    keep = {u.uid for u in stay}
    now = datetime.now(timezone.utc)

    def seen(u, days: int) -> bool:
        ms = u.user_metadata.last_sign_in_timestamp if u.user_metadata else None
        return bool(ms) and datetime.fromtimestamp(ms / 1000, timezone.utc) > now - timedelta(days=days)

    google = [u for u in go if any(p.provider_id == "google.com" for p in u.provider_data)]
    mine = {s.id: s.to_dict() or {} for s in db.collection("communities").stream()}
    stays = {i for i, d in mine.items() if d.get("owner_uid") in keep and not d.get("demo")}
    posts = [s.to_dict() or {} for s in db.collection("publications").stream()]

    def files(rows) -> int:
        return sum(1 + len(p.get("files") or []) for p in rows)

    kept_posts = [p for p in posts if p.get("community_id") in stays and not p.get("demo")]
    gone_posts = [p for p in posts if not (p.get("community_id") in stays and not p.get("demo"))]
    staff = [s.to_dict() or {} for s in db.collection("staff").stream()]
    return {
        "code": _code(stay, go),
        "stay": {"admins": len(stay), "communities": len(stays), "posts": len(kept_posts), "files": files(kept_posts)},
        "go": {
            "accounts": len(go), "with_google": len(google), "with_email": len(go) - len(google),
            "signed_in_last_7_days": sum(seen(u, 7) for u in go), "signed_in_last_2_days": sum(seen(u, 2) for u in go),
            "used_the_app_with_a_phone": sum(1 for u in go if (db.collection("users").document(u.uid).get().to_dict() or {}).get("username")),
            "other_staff": sum(1 for d in staff if d.get("active") and d.get("role") != "admin"),
            "communities": len(mine) - len(stays), "made_up_communities": sum(1 for d in mine.values() if d.get("demo")),
            "posts": len(gone_posts), "files": files(gone_posts), "made_up_posts": sum(1 for p in gone_posts if p.get("demo")),
            "made_up_people": sum(1 for s in db.collection("users").stream() if (s.to_dict() or {}).get("demo")),
        },
        "rows_now": {c: sum(1 for _ in db.collection(c).select([]).stream()) for c in COLLECTIONS},
    }


def clear(be, code: str, seconds: float = 800) -> dict:
    """Deletes what "list" showed. Stops before the time limit and says so; running it again with a new list carries on."""
    from smartcloud.communities import erase
    from . import seed_demo
    stay, go = _accounts(be)
    if not stay:
        return {"done": False, "refused": "no admin account found, so nothing would be left"}
    if code != _code(stay, go):
        return {"done": False, "refused": "the accounts changed since the list was made; make a new list"}
    late = datetime.now(timezone.utc) + timedelta(seconds=seconds)
    demo = seed_demo.remove(be, seconds=seconds / 2)
    if not demo["done"]:
        return {"done": False, "accounts": 0, "demo": demo}
    n = 0
    for u in go:
        if datetime.now(timezone.utc) > late:
            return {"done": False, "accounts": n, "demo": demo}
        erase.everything(u.uid)
        n += 1
    return {"done": True, "accounts": n, "demo": demo}


def main(argv: list[str]) -> int:
    from smartcloud.communities import backend
    backend.set_backend(backend.Backend(pusher=type("P", (), {"send_topic": lambda *a: None, "send_tokens": lambda *a: []})()))
    be = backend.get()
    if argv[1:2] == ["clear"] and len(argv) == 3:
        out = clear(be, argv[2])
        print("clear", out)
        print("after", plan(be))
        return 0 if out["done"] else 1
    if argv[1:] in ([], ["list"]):
        print("list", plan(be))
        return 0
    print("say list, or clear and the code that list printed")
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
