"""Nobody gets into the panel by calling the server themselves: every address of the panel's server, found in the app and
not from a list, so a new one can't be left open by accident; and the app's server asks for the same proof of a moderator.

Runs with the emulators, like test_admin.py.
"""

import re

import httpx
import pytest

from test_admin import Person, _auth_url, _make_staff, env, pytestmark, w  # noqa: F401

# What a moderator may call. Everything else is for admins; a new address counts as admins-only until it is added here.
MODERATOR = {
    "GET /me", "GET /overview", "GET /content", "GET /audience", "POST /moderation", "POST /moderation/hide", "GET /reports",
    "GET /library/communities", "POST /library/communities/{cid}/tick-later", "GET /library/publications",
    "GET /publications/{pid}/preview", "GET /settings", "GET /hashtags", "GET /hashtags/list", "GET /hashtags/backlog", "GET /audit",
    "GET /official", "GET /official/publications", "GET /demo", "GET /waiting-files", "POST /waiting-files/{pid}", "GET /removal-requests", "POST /removal-requests/{number}", "GET /ticks", "POST /ticks/{uid}",
    "GET /stats/posts", "GET /stats/hashtags", "GET /stats/communities",
}
# What a writer may call: posting in folenzo's communities, and their own posts. Nothing else, and never a new address by accident.
WRITER = {
    "GET /me", "GET /official", "GET /official/publications", "GET /hashtags/list", "POST /official/communities/{cid}/publications",
    "PUT /official/publications/{pid}/content", "PUT /official/publications/{pid}/supplies", "POST /official/publications/{pid}/publish",
    "DELETE /official/publications/{pid}", "POST /official/hashtags", "POST /official/bring",
}
JOBS = {"POST /internal/rollup", "POST /internal/purge"}  # only Google's scheduler


def addresses() -> set[str]:
    from smartcloud.admin_app import app
    found = set()

    def walk(routes):
        for r in routes:
            inner = getattr(r, "original_router", None)
            if inner is not None:
                walk(inner.routes)
            elif getattr(r, "methods", None):
                at = r.path if r.path == "/health" or r.path.startswith("/v1/admin/") else "/v1/admin" + r.path
                found.update(f"{m} {at}" for m in r.methods if m not in ("HEAD", "OPTIONS"))
    walk(app.routes)
    return found


def ask(p, address: str, headers=None):
    method, path = address.split(" ", 1)
    return p.api.request(method, re.sub(r"{\w+}", "x", path), headers=p.h() if headers is None else headers,
                         json=None if method == "GET" else {})


def test_every_address_of_the_panel_refuses_whoever_may_not_use_it(w):  # noqa: F811
    every = addresses()
    panel = {a for a in every if " /v1/admin/" in a}
    assert len(panel) > 50 and every - panel == {"GET /health"}
    short = {a.replace("/v1/admin", "", 1): a for a in panel}
    assert MODERATOR | JOBS | WRITER <= set(short)
    pen = Person(w["api"], w["app"], "door_pen")
    _make_staff(w["be"], pen, "writer")
    for name, a in short.items():
        no = 403 if name in JOBS else 401
        assert ask(w["user"], a, {}).status_code == no, a
        assert ask(w["user"], a, {"Authorization": "Bearer junk"}).status_code == no, a
        assert ask(w["user"], a).status_code == 403, a
        if name not in MODERATOR:
            assert ask(w["mod"], a).status_code == 403, a
        assert (ask(pen, a).status_code == 403) == (name not in WRITER), a
        if name in JOBS:
            assert ask(w["boss"], a).status_code == 403, a


def test_only_an_admin_changes_the_filter_and_the_community_limit(w):  # noqa: F811
    """With the very request that works for an admin: refused for everyone else, and nothing changes."""
    pen = Person(w["api"], w["app"], "settings_pen")
    _make_staff(w["be"], pen, "writer")
    now = w["boss"].get("/settings").json()
    want = {"home": {**now["home"], "hashtag_filter": False}, "moderation": {**now["moderation"], "communities_total": 7}, "reason": "test"}
    put = lambda p, body=want: p.api.put("/v1/admin/settings", headers=p.h(), json=body).status_code  # noqa: E731
    seen = lambda: (w["boss"].get("/settings").json()["home"]["hashtag_filter"],  # noqa: E731
                    w["boss"].get("/settings").json()["moderation"]["communities_total"])
    before = seen()
    assert before[0] is True
    for p in (w["user"], w["owner"], w["mod"], pen):
        assert put(p) == 403
        for path in ("/v1/c/settings", "/v1/c/app/look", "/v1/admin/settings"):  # the app's own server has no way in
            assert w["app"].put(path, headers=p.h(), json=want).status_code in (404, 405)
    assert seen() == before
    assert put(w["boss"]) == 200 and seen() == (False, 7)
    assert put(w["boss"], {"home": now["home"], "moderation": now["moderation"], "reason": "back"}) == 200 and seen() == before


def test_the_two_servers_dont_serve_each_other(w):  # noqa: F811
    assert w["app"].get("/v1/admin/me", headers=w["boss"].h()).status_code == 404
    assert w["api"].get("/v1/c/me/profile", headers=w["boss"].h()).status_code == 404


def test_what_a_browser_can_send_doesnt_make_an_admin(w):  # noqa: F811
    """A person can change their own account at Google's sign-in service with the public key, but not their role."""
    p = Person(w["api"], w["app"], "sly")
    for extra in ({"customAttributes": '{"role":"admin","moderator":true}'}, {"displayName": "admin"}):
        httpx.post(_auth_url("accounts:update"), json={"idToken": p.token, "returnSecureToken": True, **extra})
    p.sign_in()
    assert p.get("/me").status_code == 403
    p.c("PUT", "/me/profile", {"name": "Sly", "username": "sly_one", "role": "admin", "staff": True, "active": True, "moderator": True})
    assert p.get("/me").status_code == 403 and p.c("GET", "/moderation/reports").status_code == 403
    assert not w["be"].db.collection("staff").document(p.uid).get().exists


def _app_doors(w, p):  # noqa: F811
    return [p.c("GET", "/moderation/reports").status_code, p.c("GET", "/usage/summary").status_code,
            p.c("POST", "/moderation", {"target": "community", "id": w["cid"], "action": "verify"}).status_code]


def test_the_app_server_asks_for_the_same_proof(w):  # noqa: F811
    db = w["be"].db
    p = Person(w["api"], w["app"], "helper")
    _make_staff(w["be"], p, "moderator")
    assert _app_doors(w, p) == [200] * 3
    db.collection("staff").document(p.uid).update({"active": False})  # taken away, the old sign-in still in hand
    assert p.get("/me").status_code == 403
    assert _app_doors(w, p) == [403] * 3
    pid = w["owner"].c("POST", f"/communities/{w['cid']}/publications",
                       {"title": "Not out yet", "kind": "text", "text": "Later.", "rights_confirmed": True}).json()["publication"]["id"]
    assert p.c("GET", f"/publications/{pid}").status_code == 404  # an unpublished post


def test_an_old_sign_in_moderates_nothing_from_the_app(w, monkeypatch):  # noqa: F811
    from smartcloud.admin import auth as staff_auth
    monkeypatch.setattr(staff_auth, "SESSION_HOURS", -1)
    assert w["mod"].get("/me").status_code == 401
    assert _app_doors(w, w["mod"]) == [401] * 3


def test_a_password_sign_in_is_no_moderator(w):  # noqa: F811
    p = Person(w["api"], w["app"], "pass", google=False)
    _make_staff_password(w, p)
    assert p.get("/me").status_code == 403
    assert _app_doors(w, p) == [403] * 3


def _make_staff_password(w, p):  # noqa: F811
    from smartcloud.admin.routes import set_role
    set_role(p.uid, "moderator")
    w["be"].db.collection("staff").document(p.uid).set({"email": p.email, "role": "moderator", "active": True})
    p.token = httpx.post(_auth_url("accounts:signInWithPassword"),
                         json={"email": p.email, "password": "secret123", "returnSecureToken": True}).json()["idToken"]


def test_a_role_isnt_given_to_an_unconfirmed_address(w):  # noqa: F811
    """Someone could put another person's address on their own account and wait for an admin to add it."""
    p = Person(w["api"], w["app"], "taker")
    wanted = f"new-colleague-{p.uid[:5].lower()}@example.test"
    from firebase_admin import auth
    auth.update_user(p.uid, email=wanted, email_verified=False, app=w["be"].app)
    r = w["boss"].post("/staff", {"email": wanted, "role": "admin"})
    assert r.status_code == 422, r.text
    assert not w["be"].db.collection("staff").document(p.uid).get().exists


def test_the_database_is_shut_to_a_browser(w):  # noqa: F811
    """Straight at the database and past the server, with a real sign-in: also an admin's."""
    import os
    at = f"http://{os.environ['FIRESTORE_EMULATOR_HOST']}/v1/projects/demo-folenzo/databases/(default)/documents"
    role = {"fields": {"role": {"stringValue": "admin"}, "active": {"booleanValue": True}}}
    for p in (w["user"], w["boss"]):
        assert httpx.get(f"{at}/staff/{w['boss'].uid}", headers=p.h()).status_code == 403
        assert httpx.patch(f"{at}/staff/{w['user'].uid}", headers=p.h(), json=role).status_code == 403
