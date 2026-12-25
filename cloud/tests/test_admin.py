"""admin panel API against the Firebase emulators: every admin route checked for each kind of caller,
plus moderation (soft remove, restore, dismiss), settings, the rollup, the purge and account erasure.

Run:  cd cloud/firebase && firebase emulators:exec --only auth,firestore,storage \
        "cd .. && python -m pytest -q tests/test_admin.py"
Skipped when the emulators are not running.
"""

import itertools
import json
import os
import time
import uuid
from datetime import datetime, timedelta, timezone

import httpx
import pytest

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")

PROJECT = "demo-folenzo"
os.environ.setdefault("SC_FIREBASE_PROJECT", PROJECT)
os.environ.setdefault("SC_COMMUNITY_BUCKET", f"{PROJECT}.appspot.com")
os.environ["SC_COMMUNITIES"] = "1"


def _auth_url(path: str) -> str:
    return f"http://{os.environ['FIREBASE_AUTH_EMULATOR_HOST']}/identitytoolkit.googleapis.com/v1/{path}?key=fake"


class Person:
    """A Google account in the Auth emulator (fake Google provider), or a password account."""

    def __init__(self, api, app, name: str, google: bool = True):
        self.api, self.app, self.name, self.google = api, app, name, google
        self.email = f"{name}-{uuid.uuid4().hex[:6]}@example.test"
        self.sub = uuid.uuid4().hex
        self.sign_in()

    def sign_in(self):
        if self.google:
            token = json.dumps({"sub": self.sub, "email": self.email, "email_verified": True, "name": self.name})
            r = httpx.post(_auth_url("accounts:signInWithIdp"),
                           json={"postBody": f"id_token={token}&providerId=google.com", "requestUri": "http://localhost",
                                 "returnSecureToken": True, "returnIdpCredential": True}).json()
        else:
            r = httpx.post(_auth_url("accounts:signUp"), json={"email": self.email, "password": "secret123",
                                                               "returnSecureToken": True}).json()
        assert "idToken" in r, r
        self.uid, self.token = r["localId"], r["idToken"]
        return self

    def h(self):
        return {"Authorization": f"Bearer {self.token}"}

    def get(self, path, **kw):
        return self.api.get("/v1/admin" + path, headers=self.h(), **kw)

    def post(self, path, json=None):
        return self.api.post("/v1/admin" + path, headers=self.h(), json=json or {})

    def put(self, path, json=None):
        return self.api.put("/v1/admin" + path, headers=self.h(), json=json or {})

    def delete(self, path, json=None):
        return self.api.request("DELETE", "/v1/admin" + path, headers=self.h(), json=json or {})

    # the public app API, for setting the scene
    def c(self, method, path, json=None):
        return self.app.request(method, "/v1/c" + path, headers=self.h(), json=json)


@pytest.fixture(scope="module")
def env():
    from fastapi.testclient import TestClient

    from smartcloud.communities import backend, config
    backend.set_backend(backend.Backend(pusher=type("P", (), {"send_topic": lambda *a: None,
                                                              "send_tokens": lambda *a: []})()))
    host = os.environ["FIRESTORE_EMULATOR_HOST"]
    httpx.delete(f"http://{host}/emulator/v1/projects/{PROJECT}/databases/(default)/documents")
    httpx.delete(f"http://{os.environ['FIREBASE_AUTH_EMULATOR_HOST']}/emulator/v1/projects/{PROJECT}/accounts")
    config.invalidate()
    from smartcloud.admin import routes
    routes.LIMIT.burst, routes.LIMIT.rate = 10_000, 10_000.0  # one test client address for every caller
    from smartcloud import auth
    from smartcloud.admin_app import app as admin_app
    from smartcloud.app import app
    calls = itertools.count()
    with pytest.MonkeyPatch.context() as m:  # the limit for one address too: every call comes from an address of its own
        m.setattr(auth, "address", lambda request: f"test-{next(calls)}")
        yield TestClient(admin_app), TestClient(app), backend.get()


def _make_staff(be, p: Person, role: str):
    from smartcloud.admin.routes import set_role
    set_role(p.uid, role)
    be.db.collection("staff").document(p.uid).set({"email": p.email, "role": role, "active": True,
                                                   "granted_at": datetime.now(timezone.utc)})
    p.sign_in()


@pytest.fixture(scope="module")
def w(env):
    api, app, be = env
    w = {"api": api, "app": app, "be": be}
    for name in ("boss", "mod", "user", "owner", "victim"):
        w[name] = Person(api, app, name)
    w["pw"] = Person(api, app, "pw", google=False)
    _make_staff(be, w["boss"], "admin")
    _make_staff(be, w["mod"], "moderator")
    # old accounts so daily limits don't get in the way
    for n in ("owner", "user", "victim"):
        be.db.collection("users").document(w[n].uid).set(
            {"created_at": datetime.now(timezone.utc) - timedelta(days=90), "strikes": 0})
    r = w["owner"].c("POST", "/communities", {"handle": "oak_school", "name": "Oak School"})
    assert r.status_code == 201, r.text
    w["cid"] = r.json()["community"]["id"]
    r = w["owner"].c("POST", f"/communities/{w['cid']}/publications",
                     {"title": "Term dates", "kind": "text", "text": "Term starts 6 January.", "rights_confirmed": True})
    w["pid"] = r.json()["publication"]["id"]
    assert w["owner"].c("POST", f"/publications/{w['pid']}/publish").status_code == 200
    return w


# ------------------------------------------------------------------ who may call

ROUTES = [  # (method, path, body, roles allowed)
    ("GET", "/me", None, {"admin", "moderator"}),
    ("GET", "/overview", None, {"admin", "moderator"}),
    ("GET", "/reports", None, {"admin", "moderator"}),
    ("GET", "/library/communities", None, {"admin", "moderator"}),
    ("GET", "/library/publications", None, {"admin", "moderator"}),
    ("GET", "/audit", None, {"admin", "moderator"}),
    ("GET", "/settings", None, {"admin", "moderator"}),
    ("GET", "/official", None, {"admin", "moderator"}),
    ("GET", "/official/publications", None, {"admin", "moderator"}),
    ("GET", "/audience", None, {"admin", "moderator"}),
    ("GET", "/content", None, {"admin", "moderator"}),
    ("GET", "/demo", None, {"admin", "moderator"}),
    ("GET", "/users", None, {"admin"}),
    ("GET", "/staff", None, {"admin"}),
    ("PUT", "/settings", {}, {"admin"}),
    ("GET", "/access/options", None, {"admin"}),
    ("GET", "/access/groups", None, {"admin"}),
    ("GET", "/installs", None, {"admin"}),
    ("GET", "/waiting-files", None, {"admin", "moderator"}),
    ("GET", "/alarms", None, {"admin"}),
    ("GET", "/ticks", None, {"admin", "moderator"}),
    ("GET", "/capacity", None, {"admin"}),
    ("GET", "/hashtags/list", None, {"admin", "moderator"}),
    ("GET", "/hashtags/backlog", None, {"admin", "moderator"}),
    ("GET", "/speed", None, {"admin"}),
    ("POST", "/official/bring", {"addresses": ["https://example.com/a.js"]}, {"admin"}),
]


def test_no_token_is_401_everywhere(w):
    for method, path, body, _ in ROUTES:
        assert w["api"].request(method, "/v1/admin" + path, json=body).status_code == 401, path
        assert w["api"].request(method, "/v1/admin" + path, json=body,
                                headers={"Authorization": "Bearer junk"}).status_code == 401, path


def test_role_matrix(w):
    callers = {"admin": w["boss"], "moderator": w["mod"], "user": w["user"], "password": w["pw"]}
    for method, path, body, allowed in ROUTES:
        for role, p in callers.items():
            r = p.api.request(method, "/v1/admin" + path, headers=p.h(), json=body)
            want = 200 if role in allowed else 403
            assert r.status_code == want, (path, role, r.status_code, r.text)


def test_claim_without_staff_doc_is_refused(w):
    from smartcloud.admin.routes import set_role
    p = Person(w["api"], w["app"], "claimonly")
    set_role(p.uid, "admin")  # claim set, but no staff/{uid}
    p.sign_in()
    assert p.get("/me").status_code == 403


def test_password_account_with_role_is_refused(w):
    from smartcloud.admin.routes import set_role
    p = w["pw"]
    set_role(p.uid, "admin")
    w["be"].db.collection("staff").document(p.uid).set({"role": "admin", "active": True})
    p.token = httpx.post(_auth_url("accounts:signInWithPassword"),
                         json={"email": p.email, "password": "secret123", "returnSecureToken": True}).json()["idToken"]
    assert p.get("/me").status_code == 403
    w["be"].db.collection("staff").document(p.uid).set({"active": False}, merge=True)
    set_role(p.uid, None)


def test_me(w):
    assert w["boss"].get("/me").json()["role"] == "admin"
    assert w["mod"].get("/me").json()["role"] == "moderator"


# ------------------------------------------------------------------ moderation

def _report(w, pid, n=5):
    for i in range(n):
        p = Person(w["api"], w["app"], f"rep{i}")
        w["be"].db.collection("users").document(p.uid).set(
            {"created_at": datetime.now(timezone.utc) - timedelta(days=90), "strikes": 0})
        assert p.c("POST", "/reports", {"target": "publication", "id": pid, "reason": "spam",
                                        "detail": f"looks like spam {i}"}).status_code == 201


def test_reports_grouped_without_reporters(w):
    _report(w, w["pid"], 5)
    items = w["mod"].get("/reports").json()["items"]
    item = next(i for i in items if i["id"] == w["pid"])
    assert item["count"] == 5 and item["reasons"] == {"spam": 5} and item["auto_hidden"] is True
    assert item["title"] == "Term dates" and item["owner"] == w["owner"].uid[:8]
    assert "reporter_uid" not in json.dumps(items)


def test_dismiss_brings_auto_hidden_item_back(w):
    r = w["mod"].post("/moderation", {"target": "publication", "id": w["pid"], "action": "dismiss",
                                      "reason_code": "not_upheld"})
    assert r.status_code == 200 and r.json()["status"] == "ready" and r.json()["reports_closed"] == 5
    assert not any(i["id"] == w["pid"] for i in w["mod"].get("/reports").json()["items"])
    assert w["user"].c("GET", f"/publications/{w['pid']}").status_code == 200


def test_remove_needs_a_reason_then_restore(w):
    body = {"target": "publication", "id": w["pid"], "action": "remove"}
    assert w["mod"].post("/moderation", body).status_code == 422
    r = w["mod"].post("/moderation", {**body, "reason_code": "copyright", "strike": True})
    assert r.status_code == 200 and r.json()["status"] == "removed"
    assert w["user"].c("GET", f"/publications/{w['pid']}").status_code == 404
    owner = w["be"].db.collection("users").document(w["owner"].uid).get().to_dict()
    assert owner["strikes"] == 1
    r = w["mod"].post("/moderation", {"target": "publication", "id": w["pid"], "action": "restore",
                                      "reason_code": "other", "note": "mistake"})
    assert r.status_code == 200 and r.json()["status"] == "ready"
    assert w["user"].c("GET", f"/publications/{w['pid']}").status_code == 200


def test_soft_removed_file_kept_until_purge(w):
    be = w["be"]
    owner = w["owner"]
    data = b"Bus timings: 3:30 pm from Gate 2."
    import hashlib
    r = owner.c("POST", f"/communities/{w['cid']}/publications",
                {"title": "Bus timings", "kind": "file", "mime": "text/plain", "size": len(data),
                 "sha256": hashlib.sha256(data).hexdigest(), "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    path = f"communities/{w['cid']}/publications/{pid}/original"
    be.write_blob(path, data, "text/plain")
    assert owner.c("POST", f"/publications/{pid}/publish").status_code == 200
    assert w["boss"].post("/moderation", {"target": "publication", "id": pid, "action": "remove",
                                          "reason_code": "spam"}).status_code == 200
    assert be.bucket.blob(path).exists()  # kept for the hold
    from smartcloud.admin.routes import purge
    assert purge() == 0  # not yet
    assert purge(datetime.now(timezone.utc) + timedelta(days=31)) == 1
    assert not be.bucket.blob(path).exists()
    r = w["boss"].post("/moderation", {"target": "publication", "id": pid, "action": "restore", "reason_code": "other",
                                       "note": "too late"})
    assert r.status_code == 409


def test_app_moderation_endpoint_still_works_and_is_audited(w):
    r = w["mod"].c("POST", "/moderation", {"target": "community", "id": w["cid"], "action": "verify"})
    assert r.status_code == 200, r.text
    entries = w["boss"].get("/audit", params={"action": "moderation.verify"}).json()["items"]
    assert entries and entries[0]["via"] == "app" and entries[0]["target_id"] == w["cid"]


def test_preview_is_logged(w):
    r = w["mod"].get(f"/publications/{w['pid']}/preview")
    assert r.status_code == 200 and r.json()["text"] == "Term starts 6 January."
    mine = w["mod"].get("/audit").json()["items"]
    assert any(e["action"] == "publication.preview" for e in mine)


def test_preview_opens_each_file_as_a_download(w):
    import hashlib
    page, notes = b"<!DOCTYPE html><p>Hello there</p>", b"Some notes to read"
    row = lambda name, mime, x: {"mime": mime, "size": len(x), "sha256": hashlib.sha256(x).hexdigest(), "name": name}  # noqa: E731
    r = w["owner"].c("POST", "/me/publications", {**row("", "text/html", page), "kind": "file", "file_name": "Hello.html", "rights_confirmed": True,
                                                  "files": [row("Notes.txt", "text/plain", notes)]})
    pid = r.json()["publication"]["id"]
    got = [w["mod"].get(f"/publications/{pid}/preview?file={i}") for i in range(3)]
    assert [x.status_code for x in got] == [200, 200, 404]
    assert [(x.json()["title"], x.json()["files"]) for x in got[:2]] == [("Hello", 2), ("Notes.txt", 2)]
    for x, name in zip(got, ("Hello.html", "Notes.txt")):
        assert f"attachment%3B+filename%3D%22{name}%22" in x.json()["url"] and "octet-stream" in x.json()["url"]


def test_moderators_see_only_their_own_audit_entries(w):
    actors = {e["actor"] for e in w["mod"].get("/audit").json()["items"]}
    assert actors == {w["mod"].uid[:8]}
    assert w["mod"].get("/audit", params={"actor": w["boss"].uid}).json()["items"] == [] or \
        {e["actor"] for e in w["mod"].get("/audit", params={"actor": w["boss"].uid}).json()["items"]} == {w["mod"].uid[:8]}


def test_library(w):
    pubs = w["mod"].get("/library/publications", params={"status": "ready"}).json()["items"]
    assert any(p["id"] == w["pid"] for p in pubs)
    assert "text" not in pubs[0] and "author_uid" not in pubs[0]
    comms = w["mod"].get("/library/communities").json()["items"]
    assert any(c["id"] == w["cid"] and c["verified"] for c in comms)


# ------------------------------------------------------------------ settings and switches

def test_settings_change_thresholds_and_pause_publishing(w):
    from smartcloud.communities import config
    s = w["mod"].get("/settings").json()
    assert s["editable"] is False and s["moderation"]["auto_hide_reports"] == 5
    assert w["boss"].put("/settings", {"moderation": {"auto_hide_reports": 1}}).status_code == 422
    assert w["boss"].put("/settings", {"switches": {"publishing_paused": True}, "reason": "test"}).status_code == 200
    config.invalidate()
    r = w["owner"].c("POST", "/communities", {"handle": "paused_club", "name": "Paused Club"})
    assert r.status_code == 503
    assert w["boss"].put("/settings", {"switches": {"publishing_paused": False}}).status_code == 200
    config.invalidate()
    assert w["owner"].c("POST", "/communities", {"handle": "paused_club", "name": "Paused Club"}).status_code == 201


def test_the_name_and_logo_change_everywhere_and_go_back(w):
    from smartcloud.communities import brand, config
    leaf = {k: brand.DEFAULT[k] for k in brand.KEYS}
    assert w["mod"].put("/settings", {"brand": {"name": "Other"}}).status_code == 403
    assert w["boss"].put("/settings", {"brand": {"path": "M0 0<script>"}}).status_code == 422
    new = {"name": "Other", "view": "0 0 9 9", "path": "M0 0h9v9z", "word_view": "", "word_path": ""}
    assert w["boss"].put("/settings", {"brand": new}).status_code == 200
    try:
        s = w["mod"].get("/settings").json()["brand"]
        assert {k: s[k] for k in leaf} == new and {k: s[f"old_{k}"] for k in leaf} == leaf
        assert w["user"].c("GET", "/app/look").json()["brand"] == new and w["mod"].get("/me").json()["brand"] == new
        # A stale "before" sent along doesn't count: the server keeps its own.
        assert w["boss"].put("/settings", {"brand": {**leaf, "old_name": "Never"}}).status_code == 200
        assert w["mod"].get("/settings").json()["brand"]["old_name"] == "Other"
    finally:
        config.invalidate()
    assert w["user"].c("GET", "/app/look").json()["brand"] == leaf


def test_usage_pause_drops_events(w):
    from smartcloud.communities import config
    w["boss"].put("/settings", {"switches": {"usage_paused": True}})
    config.invalidate()
    r = w["user"].c("POST", "/me/usage", {"install": "install-123456", "platform": "android",
                                          "events": [{"name": "beta_open"}]})
    assert r.status_code == 202 and r.json() == {"accepted": 0, "paused": True}
    w["boss"].put("/settings", {"switches": {"usage_paused": False}})
    config.invalidate()


# ------------------------------------------------------------------ analytics

def test_rollup_and_overview(w):
    from smartcloud.admin import analytics
    now = time.time()
    people = [Person(w["api"], w["app"], f"u{i}") for i in range(6)]
    for i, p in enumerate(people):
        platform = "android" if i < 5 else "windows"
        events = [{"name": "beta_open", "at": now}, {"name": "question_answered", "at": now}]
        if i == 0:
            events.append({"name": "question_missing", "at": now})
        r = p.c("POST", "/me/usage", {"install": f"install-{p.uid[:10]}", "platform": platform,
                                      "app_version": "1.2" if i < 4 else "1.1", "events": events})
        assert r.status_code == 202, r.text
    today = f"{datetime.now(timezone.utc):%Y%m%d}"
    out = analytics.rollup(today)
    assert out["people"]["android"] == 5 and out["people"]["windows"] == 1 and out["people"]["all"] == 6
    roll = w["be"].db.collection("usage_rollup").document(f"{today}_all").get().to_dict()
    assert "uids" not in roll and roll["people_by_event"]["question_answered"] == 6
    ov = w["boss"].get("/overview", params={"days": 7}).json()
    assert ov["headline"]["questions"] == 7 and ov["headline"]["found_rate"] == round(6 / 7, 3)
    assert ov["series"][-1]["active"] == 6
    versions = {v["version"]: v["people"] for v in ov["versions"]}
    assert versions["android 1.2"] == -1 or versions["android 1.2"] >= 5  # 4 people: shown as "fewer than 5"
    assert versions["android 1.2"] == -1 and versions["android 1.1"] == -1
    assert ov["headline"]["opted_in"]["android"] >= 5
    ov_win = w["boss"].get("/overview", params={"days": 7, "platform": "windows"}).json()
    assert ov_win["series"][-1]["active"] == 1


def test_jobs_need_the_scheduler_token(w):
    assert w["api"].post("/v1/admin/internal/rollup").status_code == 403
    assert w["api"].post("/v1/admin/internal/purge", headers=w["boss"].h()).status_code == 403


# ------------------------------------------------------------------ accounts and staff

def test_users_masked_and_reveal_is_logged(w):
    rows = w["boss"].get("/users").json()["items"]
    me = next(r for r in rows if r["uid"] == w["victim"].uid)
    assert "@" in me["email_masked"] and w["victim"].email not in json.dumps(rows)
    assert w["boss"].get("/users", params={"q": w["victim"].email}).json()["items"][0]["uid"] == w["victim"].uid
    assert w["boss"].get("/users", params={"q": "victim"}).json()["items"] == []  # exact only
    assert w["boss"].post(f"/users/{w['victim'].uid}/reveal-email").status_code == 422
    r = w["boss"].post(f"/users/{w['victim'].uid}/reveal-email", {"reason": "erasure request"})
    assert r.json()["email"] == w["victim"].email
    assert w["boss"].get("/audit", params={"action": "user.reveal_email"}).json()["items"]
    for on in (True, False):
        assert w["boss"].post(f"/users/{w['victim'].uid}/access", {"community": on, "reason": "tester"}).status_code == 200
    assert len(w["boss"].get("/audit", params={"action": "user.access"}).json()["items"]) == 2


def test_disable_and_enable(w):
    v = w["victim"]
    assert w["boss"].post(f"/users/{v.uid}/disable", {"reason": "abuse"}).status_code == 200
    assert v.c("GET", "/me/following").status_code in (401, 403)
    assert w["boss"].post(f"/users/{v.uid}/enable", {"reason": "appeal"}).status_code == 200
    assert w["boss"].post(f"/users/{w['boss'].uid}/disable", {"reason": "x"}).status_code == 409


def test_destructive_routes_need_a_fresh_sign_in(w, monkeypatch):
    from smartcloud.admin import auth as staff_auth
    monkeypatch.setattr(staff_auth, "FRESH_MINUTES", 0)
    r = w["boss"].delete(f"/users/{w['victim'].uid}", {"confirm": w["victim"].uid})
    assert r.status_code == 401 and r.json()["detail"] == "reauth"
    assert w["boss"].post("/staff", {"email": w["user"].email, "role": "moderator"}).json()["detail"] == "reauth"


def test_grant_and_revoke_roles(w):
    b = w["boss"]
    assert b.post("/staff", {"email": b.email, "role": "moderator"}).status_code == 409  # never your own
    assert b.delete(f"/staff/{b.uid}").status_code == 409
    r = b.post("/staff", {"email": w["user"].email, "role": "moderator"})
    assert r.status_code == 200, r.text
    w["user"].sign_in()
    assert w["user"].get("/me").json()["role"] == "moderator"
    assert b.delete(f"/staff/{w['user'].uid}").status_code == 200
    assert w["user"].get("/me").status_code in (401, 403)  # tokens revoked / staff doc inactive
    w["user"].sign_in()
    assert w["user"].get("/me").status_code == 403
    staff = b.get("/staff").json()["items"]
    assert any(s["uid"] == w["mod"].uid and s["active"] for s in staff)


def test_last_admin_stays(w):
    b = w["boss"]
    other = Person(w["api"], w["app"], "second")
    assert b.post("/staff", {"email": other.email, "role": "admin"}).status_code == 200
    other.sign_in()
    assert other.delete(f"/staff/{b.uid}").status_code == 200   # two admins: one may go
    b.sign_in()
    assert b.get("/me").status_code == 403
    assert other.post("/staff", {"email": b.email, "role": "admin"}).status_code == 200
    b.sign_in()
    assert b.delete(f"/staff/{other.uid}").status_code == 200
    from smartcloud.admin.routes import _keep_one_admin
    from fastapi import HTTPException
    with pytest.raises(HTTPException):
        _keep_one_admin(w["be"].db, b.uid)


def test_erase_account(w):
    be = w["be"]
    v = w["victim"].sign_in()  # tokens were revoked when the account was disabled
    r = v.c("POST", "/communities", {"handle": "victim_club", "name": "Victim Club"})
    cid = r.json()["community"]["id"]
    v.c("PUT", f"/communities/{w['cid']}/follow")
    v.c("POST", "/me/usage", {"install": "install-victim01", "platform": "ios", "events": [{"name": "beta_open"}]})
    assert w["boss"].delete(f"/users/{v.uid}", {"confirm": "wrong"}).status_code == 422
    r = w["boss"].delete(f"/users/{v.uid}", {"confirm": v.uid, "reason": "erasure request"})
    assert r.status_code == 200, r.text
    counts = r.json()["deleted"]
    assert counts["communities"] == 1 and counts["follows"] == 1 and counts["usage"] >= 1 and counts["auth"] == 1
    assert not be.db.collection("communities").document(cid).get().exists
    assert not be.db.collection("handles").document("victim_club").get().exists
    assert not be.db.collection("users").document(v.uid).get().exists
    assert w["boss"].get(f"/users/{v.uid}").status_code == 404
    entry = w["boss"].get("/audit", params={"action": "user.delete"}).json()["items"][0]
    assert entry["target_id"] == v.uid and v.email not in json.dumps(entry)


# ------------------------------------------------------------------ official content

def test_official_community_and_posts(w):
    import hashlib
    boss, mod, user = w["boss"], w["mod"], w["user"]
    body = {"handle": "folenzo_guides", "name": "folenzo guides", "description": "How to get the most out of folenzo.",
            "kind": "books"}
    assert mod.post("/official/communities", body).status_code == 403
    assert user.post("/official/communities", body).status_code == 403
    r = boss.post("/official/communities", body)
    assert r.status_code == 201, r.text
    com = r.json()["community"]
    assert com["verified"] and com["handle"] == "folenzo_guides"
    cid = com["id"]
    d = w["be"].db.collection("communities").document(cid).get().to_dict()
    assert d["owner_uid"] == "folenzo-official" and d["official"] is True

    # a text update is published at once
    r = boss.post(f"/official/communities/{cid}/publications",
                  {"title": "Welcome to folenzo", "kind": "text", "text": "Ask anything about your documents."})
    assert r.status_code == 201, r.text
    assert r.json()["publication"]["status"] == "ready"

    # a file: draft, bytes, publish (the same checks as the app)
    data = b"Getting started with folenzo.\nImport a file, then ask a question.\n"
    meta = {"title": "Getting started", "kind": "file", "mime": "text/plain", "size": len(data),
            "sha256": hashlib.sha256(data).hexdigest(), "category": "notes"}
    r = boss.post(f"/official/communities/{cid}/publications", meta)
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    assert r.json()["publication"]["status"] == "draft"
    bad = w["api"].put(f"/v1/admin/official/publications/{pid}/content", content=b"other", headers=boss.h())
    assert bad.status_code == 422
    ok = w["api"].put(f"/v1/admin/official/publications/{pid}/content", content=data, headers=boss.h())
    assert ok.status_code == 200, ok.text
    r = boss.post(f"/official/publications/{pid}/publish")
    assert r.status_code == 200, r.text
    assert r.json()["publication"]["status"] == "ready"

    # an ordinary community can't be posted into from here
    assert boss.post(f"/official/communities/{w['cid']}/publications",
                     {"title": "Nope", "kind": "text", "text": "x"}).status_code == 404

    listed = boss.get("/official").json()["items"]
    assert cid in [c["id"] for c in listed] and w["cid"] not in [c["id"] for c in listed]
    sent = boss.get("/official/publications").json()["items"]
    assert [p["title"] for p in sent if p["community_id"] == cid] == ["Getting started", "Welcome to folenzo"]

    # people see it: verified communities come first in Discover
    disc = user.c("GET", "/discover").json()
    assert disc["communities"][0]["id"] == cid
    actions = {e["action"] for e in boss.get("/audit").json()["items"]}
    assert {"official.community_create", "official.publish"} <= actions


def test_an_article_with_its_picture(w):
    """Many articles at once: each waits as a draft for its picture, and sending one again never posts it twice."""
    boss, api, db = w["boss"], w["api"], w["be"].db
    pen = Person(api, w["app"], "picture_pen")
    assert boss.post("/staff", {"email": pen.email, "role": "writer"}).status_code == 200
    pen.sign_in()
    cid = boss.post("/official/communities", {"name": "Starter shelf"}).json()["community"]["id"]
    body = {"title": "Old bridges", "kind": "text", "text": "## Wind\n\nThey hum.", "description": "They hum.", "hashtags": ["science"],
            "notify": False, "request_id": "a" * 40, "later": True}
    path = f"/official/communities/{cid}/publications"
    first = boss.post(path, body)
    assert first.status_code == 201, first.text
    pid = first.json()["publication"]["id"]
    assert first.json()["publication"]["status"] == "draft"
    assert w["user"].c("GET", f"/publications/{pid}").status_code == 404  # nobody sees it yet
    assert boss.post(path, body).json()["publication"]["id"] == pid

    picture = b"\xff\xd8\xff" + b"0" * 500
    put = lambda p, data=picture, mime="image/jpeg": api.put(  # noqa: E731
        f"/v1/admin/official/publications/{pid}/cover", content=data, headers={**p.h(), "Content-Type": mime}).status_code
    assert put(pen) == 404 and put(w["mod"]) == 403 and put(w["user"]) == 403
    assert put(boss, b"no picture") == 422 and put(boss, picture, "image/gif") == 422 and put(boss, picture + b"0" * 1_500_000) == 422
    assert put(boss) == 200

    out = boss.post(f"/official/publications/{pid}/publish").json()["publication"]
    assert out["status"] == "ready" and out["has_cover"] and out["description"] == "They hum." and "article" in out["hashtags"]
    seen = w["user"].c("GET", f"/publications/{pid}/cover")
    assert seen.status_code == 200 and seen.json()["mime"] == "image/jpeg"
    assert not db.collection("outbox").document(f"pub_{pid}").get().exists  # subscribers weren't told

    # the answer got lost and the panel sends everything again: still the one post
    assert boss.post(path, body).json()["publication"]["id"] == pid and put(boss) == 200
    assert boss.post(f"/official/publications/{pid}/publish").json()["publication"]["status"] == "ready"
    assert db.collection("communities").document(cid).get().get("publications") == 1
    mine = [e for e in db.collection("admin_audit").stream() if e.get("target_id") == pid and e.get("action") == "official.publication_create"]
    assert len(mine) == 1

    # taken down: the same request doesn't bring it back
    assert boss.delete(f"/official/publications/{pid}").status_code == 200
    assert boss.post(path, body).status_code == 201 and boss.post(f"/official/publications/{pid}/publish").status_code == 409


def test_staff_make_any_number_of_communities(w, monkeypatch):
    """More than one person may make, and more than the 50 the panel used to list. Only a name is needed."""
    from smartcloud.admin import official
    boss, db = w["boss"], w["be"].db
    before = {c["id"] for c in boss.get("/official").json()["items"]}
    made = []
    for i in range(55):
        r = boss.post("/official/communities", {"name": f"Shelf {i:02d}", "kind": "books"})
        assert r.status_code == 201, r.text
        made.append(r.json()["community"]["id"])
    assert boss.post("/official/communities", {"name": "SHELF  07"}).status_code == 409  # names stay unique
    assert {c["id"] for c in boss.get("/official").json()["items"]} - before == set(made)
    ours = boss.get("/library/communities?ours=true&q=shelf").json()["items"]
    assert ours and all(c["owner_uid"] == "folenzo-official" for c in ours)
    assert w["cid"] not in {c["id"] for c in ours}
    # a post in the last one, and what was posted comes in pages
    monkeypatch.setattr(official, "SENT_PAGE", 1)
    for t in ("Shelf one", "Shelf two"):
        assert boss.post(f"/official/communities/{made[-1]}/publications", {"title": t, "kind": "text", "text": "Hello."}).status_code == 201
    first = boss.get("/official/publications").json()
    assert [p["title"] for p in first["items"]] == ["Shelf two"] and first["items"][0]["created_at"]
    assert boss.get(f"/official/publications?cursor={first['next']}").json()["items"][0]["title"] == "Shelf one"
    for cid in made:
        db.collection("communities").document(cid).delete()


def test_an_admin_sets_how_many_communities_a_person_can_make(w):
    boss, p = w["boss"], Person(w["api"], w["app"], "maker")
    had = boss.get("/settings").json()["moderation"]
    make = lambda i: p.c("POST", "/communities", {"name": f"Maker club {i}"}).status_code  # noqa: E731
    try:
        assert boss.put("/settings", {"moderation": {**had, "communities_total": 1}}).status_code == 200
        assert make(1) == 201 and make(2) == 429
        assert w["mod"].put("/settings", {"moderation": {**had, "communities_total": 9}}).status_code == 403
        assert p.put("/settings", {"moderation": {**had, "communities_total": 9}}).status_code == 403
        for wrong in (0, 101):
            assert boss.put("/settings", {"moderation": {**had, "communities_total": wrong}}).status_code == 422
        assert boss.put("/settings", {"moderation": {**had, "communities_total": 2}}).status_code == 200
        assert make(2) == 201 and make(3) == 429
        following = p.c("GET", "/me/following").json()
        assert (following["made"], following["communities_total"]) == (2, 2)  # what the app shows
        # lowered under what someone has: they keep theirs and can't make more
        assert boss.put("/settings", {"moderation": {**had, "communities_total": 1}}).status_code == 200
        assert make(4) == 429 and p.c("GET", "/me/following").json()["made"] == 2
    finally:
        assert boss.put("/settings", {"moderation": had}).status_code == 200


def test_a_writer_only_posts(w):
    """Someone added just to post: in folenzo's communities, seeing and taking down only their own."""
    import hashlib
    boss, api, db = w["boss"], w["api"], w["be"].db
    pen, other = Person(api, w["app"], "pen"), Person(api, w["app"], "other_pen")
    for p in (pen, other):
        assert w["mod"].post("/staff", {"email": p.email, "role": "writer"}).status_code == 403
        assert boss.post("/staff", {"email": p.email, "role": "writer"}).status_code == 200
        p.sign_in()
    from firebase_admin import auth
    assert auth.get_user(pen.uid, app=w["be"].app).custom_claims == {"role": "writer"}  # no moderator claim
    assert pen.get("/me").json()["role"] == "writer"
    cid = boss.post("/official/communities", {"name": "Writers corner"}).json()["community"]["id"]
    seen = pen.get("/official").json()
    assert cid in [c["id"] for c in seen["items"]] and seen["me"] is None
    made = pen.post(f"/official/communities/{cid}/publications", {"title": "By a writer", "kind": "text", "text": "Hello.", "hashtags": ["science"]})
    assert made.status_code == 201 and made.json()["publication"]["status"] == "ready"
    pid = made.json()["publication"]["id"]
    assert pen.uid not in made.text  # nobody reads who it was
    assert w["user"].c("GET", f"/publications/{pid}").status_code == 200

    # not in someone else's community, not on a page of their own or of an admin
    text = {"title": "Nope", "kind": "text", "text": "x"}
    assert pen.post(f"/official/communities/{w['cid']}/publications", text).status_code == 404
    from smartcloud.communities import ownpage
    for uid in (pen.uid, boss.uid):
        assert pen.post(f"/official/communities/{ownpage.page_id(uid)}/publications", text).status_code == 404
    assert pen.post("/official/me/publications", text).status_code == 403
    assert pen.post("/official/communities", {"name": "Not yours"}).status_code == 403

    # a file, and nobody finishes another writer's draft
    data = b"Notes on rivers.\n"
    meta = {"title": "Rivers", "kind": "file", "mime": "text/plain", "size": len(data), "sha256": hashlib.sha256(data).hexdigest()}
    fid = pen.post(f"/official/communities/{cid}/publications", meta).json()["publication"]["id"]
    put = lambda p: api.put(f"/v1/admin/official/publications/{fid}/content", content=data, headers=p.h()).status_code  # noqa: E731
    assert put(other) == 404 and other.post(f"/official/publications/{fid}/publish").status_code == 404
    assert put(pen) == 200 and pen.post(f"/official/publications/{fid}/publish").json()["publication"]["status"] == "ready"
    # a file that can't be opened waits for staff
    bad = b"%PDF-1.4 broken"
    meta = {"title": "Broken", "kind": "file", "mime": "application/pdf", "size": len(bad), "sha256": hashlib.sha256(bad).hexdigest()}
    bid = pen.post(f"/official/communities/{cid}/publications", meta).json()["publication"]["id"]
    assert api.put(f"/v1/admin/official/publications/{bid}/content", content=bad, headers=pen.h()).status_code == 200
    assert pen.post(f"/official/publications/{bid}/publish").json()["publication"]["status"] == "waiting"
    assert pen.delete(f"/official/publications/{bid}").status_code == 409

    # their own list, and taking down
    assert [p["title"] for p in pen.get("/official/publications").json()["items"]] == ["Broken", "Rivers", "By a writer"]
    assert other.get("/official/publications").json() == {"items": [], "next": None}
    assert other.delete(f"/official/publications/{pid}").status_code == 404
    assert pen.delete(f"/official/publications/{w['pid']}").status_code == 404
    assert pen.delete(f"/official/publications/{pid}").status_code == 200
    assert w["user"].c("GET", f"/publications/{pid}").status_code in (404, 410)
    assert boss.post("/moderation", {"target": "publication", "id": pid, "action": "restore"}).status_code == 200

    # a moderator made a writer stops moderating at once, also with the sign-in from before
    assert boss.post("/staff", {"email": other.email, "role": "moderator"}).status_code == 200
    other.sign_in()
    assert other.c("GET", "/moderation/reports").status_code == other.get("/reports").status_code == 200
    assert boss.post("/staff", {"email": other.email, "role": "writer"}).status_code == 200
    assert other.c("GET", "/moderation/reports").status_code in (401, 403) and other.get("/reports").status_code in (401, 403)

    # in the app they are nobody special, and once taken away they are out on the next call
    assert pen.c("GET", "/moderation/reports").status_code == 403
    assert boss.delete(f"/staff/{pen.uid}").status_code == 200
    assert pen.get("/me").status_code in (401, 403)
    db.collection("publications").document(bid).update({"status": "removed"})


def test_audience_panel(w):
    out = w["boss"].get("/audience").json()
    assert out["accounts"]["total"] >= 5
    assert out["ga4"]["connected"] is False  # no Analytics export in the emulators
    assert "buckets" in out["questions_per_person"]


# ------------------------------------------------------------------ content totals + demo data page

def test_content_totals_and_demo_steps(w):
    r = w["mod"].get("/content")
    assert r.status_code == 200, r.text
    c = r.json()["totals"]
    assert c["communities"] >= 1 and c["publications"] >= 1
    assert any(t["handle"] == "oak_school" for t in r.json()["top"])
    # only admins may load or remove; a step reports done and the counts after it
    assert w["mod"].post("/demo/remove", {"reason": "x"}).status_code == 403
    assert w["boss"].post("/demo/bogus", {"reason": "x"}).status_code == 404
    r = w["boss"].post("/demo/remove", {"reason": "clean up"})
    assert r.status_code == 200, r.text
    assert r.json()["done"] is True and r.json()["counts"]["communities"] == 0
    # real content untouched
    assert w["mod"].get("/content").json()["totals"]["communities"] == c["communities"]
    # give one tester account the demo data: admins only, unknown names are refused, bad names rejected
    assert w["mod"].post("/demo/account/link", {"username": "anyone", "reason": "x"}).status_code == 403
    assert w["boss"].post("/demo/account/link", {"username": "nobody_here_x", "reason": "x"}).status_code == 404
    assert w["boss"].post("/demo/account/people", {"username": "nobody_here_x", "reason": "x"}).status_code == 404
    assert w["boss"].post("/demo/account/link", {"username": "bad name!", "reason": "x"}).status_code == 422
    assert w["boss"].post("/demo/account/bogus", {"username": "anyone", "reason": "x"}).status_code == 404


# ------------------------------------------------------------------ people: follow, friends, followers (0.9.6)

def test_people_follow_friends_and_feed(w):
    # fresh accounts: earlier tests block "victim" and change others
    owner, user = w["owner"], Person(w["api"], w["app"], "ravi")
    victim = Person(w["api"], w["app"], "meena")
    for p, u in ((owner, "oak_owner"), (user, "ravi_reader"), (victim, "meena_reader")):
        assert p.c("PUT", "/me/profile", {"name": p.name.title(), "username": u}).status_code == 200
    assert user.c("PUT", "/people/oak_owner/follow").json()["you_follow"] is True
    assert user.c("PUT", "/people/ravi_reader/follow").status_code == 422  # not yourself
    assert user.c("PUT", "/people/nobody_here/follow").status_code == 404
    # following the owner brings their community's posts into Home
    assert any(i["id"] == w["pid"] for i in user.c("GET", "/feed").json()["items"])
    # follow back = friends
    r = owner.c("PUT", "/people/ravi_reader/follow").json()
    assert r["friend"] is True and r["follows_you"] is True
    mine = owner.c("GET", "/me/people").json()
    assert [p["username"] for p in mine["friends"]] == ["ravi_reader"]
    assert [p["username"] for p in mine["followers"]] == ["ravi_reader"]
    victim.c("PUT", "/people/oak_owner/follow")
    prof = user.c("GET", "/people/oak_owner").json()
    assert prof["followers"] == 2 and prof["following"] == 1 and prof["friend"] is True
    assert "oak_school" in [x["handle"] for x in prof["communities"]] and w["pid"] in [x["id"] for x in prof["posts"]]
    # remove a follower, unfriend, unfollow
    assert owner.c("DELETE", "/me/followers/meena_reader").json()["follows_you"] is False
    r = user.c("DELETE", "/people/oak_owner/friend").json()
    assert r["friend"] is False and r["you_follow"] is False and r["follows_you"] is False
    mine = owner.c("GET", "/me/people").json()
    assert mine["followers"] == [] and mine["following"] == [] and mine["friends"] == []
    assert user.c("GET", "/people/oak_owner").json()["followers"] == 0
    assert "oak_owner" in [p["username"] for p in user.c("GET", "/people?q=oak").json()["people"]]


# ------------------------------------------------------------------ round 3: ticks, hide for now, posting code, capacity

def _verified(w, pid):
    return bool(w["be"].db.collection("publications").document(pid).get().to_dict().get("verified"))


def test_a_person_applies_and_only_staff_give_the_tick(w):
    db = w["be"].db
    p = Person(w["api"], w["app"], "asha")
    tick = lambda: p.c("GET", "/me/tick").json()["state"]  # noqa: E731
    ask = {"say": "I write the science page of our town's paper.", "proof": "https://example.test/asha"}
    assert tick() == "off"
    assert p.c("POST", "/me/tick", ask).status_code == 403  # no details yet: they are what staff check
    db.collection("users").document(p.uid).set({"name": "Asha Rao", "username": "asha_t", "registration": {
        "first_name": "Asha", "last_name": "Rao", "completed_at": datetime.now(timezone.utc)}}, merge=True)
    assert p.c("POST", "/me/tick", {**ask, "proof": "javascript:alert(1)"}).status_code == 422
    r = p.c("POST", "/me/publications", {"title": "Rain", "kind": "text", "text": "It rained all night.", "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    assert p.c("POST", f"/publications/{pid}/publish").status_code == 200
    assert p.c("POST", "/me/tick", ask).json() == {"state": "asked"} and tick() == "asked"
    row = next(x for x in w["mod"].get("/ticks").json()["items"] if x["uid"] == p.uid)
    assert (row["name"], row["say"], row["posts"]) == ("Asha Rao", ask["say"], 1) and "email" not in json.dumps(row)
    assert w["user"].get("/ticks").status_code == 403 and w["user"].post(f"/ticks/{p.uid}", {"decision": "give"}).status_code == 403

    assert w["mod"].post(f"/ticks/{p.uid}", {"decision": "later"}).status_code == 200
    assert tick() == "later" and p.c("POST", "/me/tick", ask).status_code == 429
    assert p.uid not in {x["uid"] for x in w["boss"].get("/ticks").json()["items"]}
    assert w["mod"].post(f"/ticks/{w['victim'].uid}", {"decision": "give"}).status_code == 403  # never asked: admins only
    assert not _verified(w, pid)

    assert w["boss"].post(f"/ticks/{p.uid}", {"decision": "give"}).status_code == 200
    assert tick() == "on" and _verified(w, pid)  # also on what was posted before
    assert p.c("POST", "/me/tick", ask).status_code == 409
    have = w["mod"].get("/ticks?show=on").json()["items"]
    assert have[0]["admin"] and p.uid in {x["uid"] for x in have}
    assert w["boss"].get(f"/users/{p.uid}").json()["tick"] == {"on": True, "asked": None}
    assert p.uid not in {c["owner_uid"] for c in w["boss"].get("/library/communities").json()["items"]}  # a person, not a community

    assert w["boss"].post(f"/ticks/{p.uid}", {"decision": "take"}).status_code == 200
    assert tick() == "off" and not _verified(w, pid)
    assert w["boss"].post(f"/ticks/{w['boss'].uid}", {"decision": "take"}).status_code == 409  # admins always have it
    assert w["boss"].c("GET", "/me/tick").json()["state"] == "on"


def test_a_communitys_tick_shows_on_older_posts(w):
    assert w["mod"].post("/moderation", {"target": "community", "id": w["cid"], "action": "verify"}).status_code == 200
    assert _verified(w, w["pid"])
    assert w["mod"].post("/moderation", {"target": "community", "id": w["cid"], "action": "unverify"}).status_code == 200
    assert not _verified(w, w["pid"])


def test_hide_for_now_keeps_the_report_open(w):
    r = w["owner"].c("POST", f"/communities/{w['cid']}/publications",
                     {"title": "Lost keys", "kind": "text", "text": "Keys found at the gate.", "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    assert w["owner"].c("POST", f"/publications/{pid}/publish").status_code == 200
    assert w["user"].c("POST", "/reports", {"target": "publication", "id": pid, "reason": "spam"}).status_code == 201
    body = {"target": "publication", "id": pid}
    assert w["user"].post("/moderation/hide", body).status_code == 403
    assert w["mod"].post("/moderation/hide", body).status_code == 200
    assert w["mod"].post("/moderation/hide", body).status_code == 409
    row = next(x for x in w["mod"].get("/reports").json()["items"] if x["id"] == pid)
    assert row["status"] == "hidden" and row["auto_hidden"] is False and "owner_uid" not in row
    assert w["user"].c("GET", f"/publications/{pid}").status_code == 404
    assert w["mod"].post("/moderation", {**body, "action": "dismiss"}).status_code == 200
    assert w["user"].c("GET", f"/publications/{pid}").status_code == 200
    assert "hidden_by" not in w["be"].db.collection("publications").document(pid).get().to_dict()


def test_an_admin_posts_code_as_themselves(w):
    import hashlib
    import io
    import zipfile
    boss, api = w["boss"], w["api"]
    page = b"<!doctype html><title>Ball</title><canvas></canvas><script src='https://cdn.example.test/a.js'></script>"
    meta = {"title": "Ball", "kind": "file", "mime": "text/html", "size": len(page), "sha256": hashlib.sha256(page).hexdigest(),
            "hashtags": ["Games", "physics"]}
    w["be"].db.collection("users").document(boss.uid).set({"username": "boss_t", "name": "Boss"}, merge=True)
    assert w["mod"].post("/official/me/publications", meta).status_code == 403
    assert boss.post("/official/me/publications", {**meta, "hashtags": ["a b"] * 9}).status_code == 422
    r = boss.post("/official/me/publications", meta)
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    packet = io.BytesIO()
    with zipfile.ZipFile(packet, "w") as z:
        z.writestr("list.json", '{"held":[]}')
    put = lambda what, data: api.put(f"/v1/admin/official/publications/{pid}/{what}", content=data, headers=boss.h()).status_code  # noqa: E731
    assert put("supplies", b"no packet") == 422 and put("supplies", packet.getvalue()) == 200 and put("content", page) == 200
    out = boss.post(f"/official/publications/{pid}/publish").json()["publication"]
    assert out["status"] == "ready" and out["verified"] and out["personal"] and out["community_handle"] == "boss_t"
    assert {"games", "physics"} <= set(out["hashtags"])
    assert boss.get("/official").json()["me"] == {"name": "Boss", "username": "boss_t"}
    assert boss.get("/official/publications").json()["items"][0]["title"] == "Ball"
    assert w["user"].c("GET", f"/publications/{pid}/supplies").json()["url"]


def _said(w, who, data, mime, **words):
    return w["api"].post("/v1/admin/official/hashtags", params={"mime": mime, **words}, content=data, headers=who.h())


def test_hashtags_are_picked_from_the_content(w):
    page = b"""<!doctype html><title>Explorer</title><h1>Planets</h1><p>Tap a planet to see its orbit.</p>
<script>const planets=[{info:"Smallest planet, closest orbit"}]; document.querySelector("div.chess")</script>"""
    got = _said(w, w["boss"], page, "text/html", title="My thing").json()["items"]
    assert got[:2] == ["technology", "code"] and {"planets", "science"} <= set(got) and "ai" not in got and len(got) <= 7
    talk = b"<h1>Ask the chatbot</h1><p>It uses artificial intelligence and machine learning.</p>"
    assert "ai" in _said(w, w["boss"], talk, "text/html").json()["items"]
    text = b"Mangroves protect the coast. Fish hide in the mangrove roots. When a storm comes, mangroves slow the waves."
    text += b" In the monsoon the forests shelter them."
    got = _said(w, w["boss"], text, "text/plain", title="Page one", article=True).json()["items"]
    assert {"forests", "nature"} <= set(got) and "article" not in got and "mangroves" not in got
    assert "chess" in _said(w, w["boss"], b"", "image/png", title="Chess for beginners").json()["items"]
    assert _said(w, w["boss"], b"%PDF-1.4 broken", "application/pdf", title="Chess").json()["items"][0] == "chess"
    assert _said(w, w["mod"], b"", "text/plain").status_code == 403


def test_an_old_tech_pin_is_found_by_who_follows_technology(w):
    import hashlib
    from smartcloud.communities import reindex
    from smartcloud.communities import hashtags as tagrules
    boss, api = w["boss"], w["api"]
    page = b"<!doctype html><h1>Ball</h1><p>Bounce</p>"
    post = lambda: boss.post("/official/me/publications", {"title": "Old ball", "kind": "file", "file_name": "ball.html", "mime": "text/html",  # noqa: E731
                             "size": len(page), "sha256": hashlib.sha256(page).hexdigest(), "hashtags": ["tech"], "notify": False}).json()["publication"]["id"]
    pids = [post(), post()]
    for pid in pids:
        assert api.put(f"/v1/admin/official/publications/{pid}/content", content=page, headers=boss.h()).status_code == 200
        assert boss.post(f"/official/publications/{pid}/publish").json()["publication"]["hashtags"] == ["technology", "code pin"]
    old, new = (w["be"].db.collection("publications").document(p) for p in pids)
    # As the first one was kept before today.
    from google.cloud import firestore as fs
    old.update({"hashtags": ["tech"], "keywords": ["ball", "tech"], "content_tags": fs.DELETE_FIELD})
    tags = w["be"].db.collection("hashtags")
    uses = lambda t: (tags.document(t).get().to_dict() or {}).get("uses", 0)  # noqa: E731
    tags.document("tech").set({"tag": "tech", "uses": 1})
    tags.document("technology").update({"uses": uses("technology") - 1})
    was = uses("technology")
    assert reindex.run()["renamed"] >= 1
    d = old.get().to_dict()
    assert d["hashtags"] == ["technology", "code", "code pin"] and "tech" not in d["keywords"]
    assert new.get().to_dict()["hashtags"] == ["technology", "code pin"]  # its maker left #code out
    assert uses("tech") == 0 and uses("technology") == was + 1
    reindex.run()
    assert uses("technology") == was + 1
    for word in ("tech", "technology", "#Tech"):
        items = w["user"].c("GET", f"/posts?keywords={word.strip('#')}").json()["items"]
        mine = [p for p in items if p["id"] == pids[0]]
        assert mine and mine[0]["matched"] == [word.strip("#").lower()]
    for typed in ("tech", "technology", "te"):
        assert "technology" in w["user"].c("GET", f"/hashtags/find?q={typed}").json()["tags"]
        assert "tech" not in w["user"].c("GET", f"/hashtags/find?q={typed}").json()["tags"]
    assert tagrules.main_name("tech") == "technology"


def test_a_word_waits_in_the_backlog_until_an_admin_puts_it_in_the_list(w):
    boss, mod, user, db = w["boss"], w["mod"], w["user"], w["be"].db
    text = "Mangroves at work\nThe mangroves hold the mud. Fish hide below, and the mangroves slow the waves."
    r = w["owner"].c("POST", f"/communities/{w['cid']}/publications", {"title": "Our shore", "kind": "text", "text": text, "hashtags": ["nature"], "rights_confirmed": True})
    assert w["owner"].c("POST", f"/publications/{r.json()['publication']['id']}/publish").status_code == 200
    waiting = lambda show="open": [x["tag"] for x in mod.get(f"/hashtags/backlog?show={show}").json()["items"]]  # noqa: E731
    assert "mangroves" in waiting() and "nature" not in waiting()
    put = lambda who, body: w["api"].put("/v1/admin/hashtags/backlog/mangroves", headers=who.h(), json=body).status_code  # noqa: E731
    assert put(mod, {"state": "ignored"}) == 403 and put(boss, {}) == 422 and put(boss, {"group": "No such"}) == 422
    assert put(boss, {"state": "ignored"}) == 200 and "mangroves" not in waiting() and "mangroves" in waiting("ignored")
    picked = lambda: _said(w, boss, text.encode(), "text/plain").json()["items"]  # noqa: E731
    assert "mangroves" not in picked()
    assert put(boss, {"group": "Farming and nature"}) == 200 and "mangroves" not in waiting() + waiting("ignored")
    assert picked()[0] == "mangroves"
    assert "mangroves" in [t for g in mod.get("/hashtags/list").json()["groups"] if g["name"] == "Farming and nature" for t in g["tags"]]
    out = user.c("GET", "/hashtags?active=true").json()
    assert {"tag": "mangroves", "group": "Farming and nature", "parent": "farming"} in out["added"]
    assert "mangroves" not in str(out["groups"])  # no post carries it yet
    assert put(boss, {"group": "Farming and nature"}) == 409
    assert put(boss, {"state": "open"}) == 200 and "mangroves" in waiting() and "mangroves" not in picked()
    db.collection("hashtag_words").document("mangroves").delete()


class _Monitoring:
    """Google's answers, in the shape its counts come in."""
    def series(self, metric, start, end, step, align, reduce, by=(), only=""):
        point = {"interval": {"endTime": "2026-12-23T00:00:00Z"}, "value": {"doubleValue": 5.0}}
        if metric.endswith("api/request_count"):
            return [{"metric": {"labels": {"method": m}}, "points": [point]} for m in ("ReadObject", "WriteObject", "GetBucketMetadata")]
        return [] if metric.endswith("total_bytes") else [{"points": [point, {**point, "value": {"int64Value": "3"}}]}]


def test_capacity_says_when_nobody_measures(w, monkeypatch):
    from smartcloud.admin import capacity
    capacity._kept.clear()
    assert w["mod"].get("/capacity").status_code == 403 and w["mod"].get("/speed").status_code == 403
    out = w["boss"].get("/capacity").json()
    assert out["connected"] is False and out["google"] == {} and out["ours"]["accounts"] >= 5
    assert w["boss"].get("/speed?days=1").json() == {"connected": False, "days": 1, "usual": None, "slow": None, "steps": []}
    monkeypatch.setattr(capacity, "_ask", lambda make: make(_Monitoring()))
    capacity._kept.clear()
    got = w["boss"].get("/capacity").json()["google"]
    assert got["reads"] == 8 and got["dops"] == 5 and got["uops"] == 5 and got["store"] is None
    assert w["boss"].get("/speed").json()["steps"][0]["calls"] in (3, 5)
    capacity._kept.clear()


def test_bring_fetches_only_from_the_listed_sites():
    """A code pin's page names the addresses, so the server must not follow them anywhere else."""
    import httpx

    from smartcloud.admin.official import BRING_MOST, _bring
    asked = []

    def site(r: httpx.Request) -> httpx.Response:
        asked.append(str(r.url))
        if r.url.path == "/moved":
            return httpx.Response(302, headers={"location": "/lib@1.js"})
        if r.url.path == "/inside":
            return httpx.Response(302, headers={"location": "http://169.254.169.254/token"})
        if r.url.path == "/big":
            return httpx.Response(200, content=b"x" * (BRING_MOST + 1))
        return httpx.Response(200, content=b"code", headers={"content-type": "text/javascript; charset=utf-8"})

    with httpx.Client(transport=httpx.MockTransport(site)) as c:
        got = _bring(c, "https://unpkg.com/moved")
        assert got == {"address": "https://unpkg.com/moved", "from": "https://unpkg.com/lib@1.js", "type": "text/javascript", "data": b"code"}
        assert _bring(c, "https://unpkg.com/big") is None
        assert _bring(c, "https://unpkg.com/inside") is None
        asked.clear()
        for bad in ("http://unpkg.com/a.js", "https://unpkg.com.evil.example/a.js", "https://me@unpkg.com/a.js", "https://unpkg.com:8443/a.js",
                    "https://localhost/a", "file:///etc/passwd", "https://[bad/a", ""):
            assert _bring(c, bad) is None, bad
        assert not asked


def test_the_two_backgrounds_change_and_the_originals_stay(w):
    from smartcloud.communities import config
    first = config.DEFAULTS["backgrounds"]
    assert w["user"].c("GET", "/app/look").json()["backgrounds"] == first
    assert w["mod"].put("/settings", {"backgrounds": {"you_count": 80}}).status_code == 403
    for bad in ({"you_count": 201}, {"you_ink": 60}, {"globe_beams": 7}, {"globe_size": 10}, {"you_icons": ""}, {"you_icons": "nothing"}):
        assert w["boss"].put("/settings", {"backgrounds": bad}).status_code == 422, bad
    new = {**first, "you_count": 80, "you_icons": "leaf,star,x", "you_tint": "colour", "you_hex": "#33aa66", "globe_on": False}
    try:
        assert w["boss"].put("/settings", {"backgrounds": new}).status_code == 200
        look = w["user"].c("GET", "/app/look").json()["backgrounds"]
        assert look == {**new, "you_icons": "star,leaf", "you_hex": "#33AA66"}
        s = w["mod"].get("/settings").json()
        assert s["backgrounds"] == look and s["backgrounds_first"] == first
        assert w["boss"].put("/settings", {"backgrounds": s["backgrounds_first"]}).status_code == 200
    finally:
        config.invalidate()
    assert w["user"].c("GET", "/app/look").json()["backgrounds"] == first
