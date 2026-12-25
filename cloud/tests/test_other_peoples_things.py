"""Changing a link, an id or a number gets nobody at somebody else's things. Every address of the app's server is found in the
app and not from a list: one that takes an id has to stand below, or a test fails, so a new one can't be left out.

It is tried as a stranger without a sign-in, as another person, as a guest, and as somebody whose account was closed or
deleted, on a post that is up and on posts that aren't. After each try the whole database is compared with what it was.

Runs with the emulators, like test_admin.py.
"""

import hashlib
import itertools
import json
import os
import re
from datetime import datetime, timezone

import httpx
import pytest

from test_admin import Person, _auth_url, env, pytestmark  # noqa: F401

PNG = bytes.fromhex("89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c4890000000d49444154789c6360000002000001"
                    "e221bc330000000049454e44ae426082")
WORDS = b"The gate code is on the second page."
SECRET = "the secret plan"

# Only for whoever runs the page or community, or whose it is. Anybody else changes nothing and learns nothing.
THEIRS = {
    "POST /communities/{cid}/admins": {"uid": "{me}"},
    "DELETE /communities/{cid}/admins/{uid}": None,
    "GET /communities/{cid}/notes": None,
    "PUT /communities/{cid}/poster": PNG,
    "DELETE /communities/{cid}/poster": None,
    "POST /communities/{cid}/publications": {"title": "Not mine", "kind": "text", "text": "Hello.", "rights_confirmed": True},
    "POST /communities/{cid}/settings": {"description": "taken over"},
    "DELETE /discussions/{did}": None,
    "POST /me/publications/{pid}/again": {},
    "POST /notes/{nid}/reply": {"text": "not from the publisher"},
    "DELETE /publications/{pid}": None,
    "PUT /publications/{pid}/content": WORDS,
    "PUT /publications/{pid}/cover": PNG,
    "DELETE /publications/{pid}/files/{file}": None,
    "POST /publications/{pid}/publish": {"description": "taken over"},
    "PUT /publications/{pid}/supplies": WORDS,
    "DELETE /questions/{qid}": None,
    "POST /questions/{qid}/answer": {"text": "not from the publisher"},
    "POST /me/inbox/{item_id}/read": {},
}
# For any reader while the post is up, and for nobody else once it isn't.
WHILE_UP = {
    "GET /publications/{pid}": None, "GET /publications/{pid}/download": None, "GET /publications/{pid}/cover": None,
    "GET /publications/{pid}/supplies": None, "GET /publications/{pid}/passages": None, "GET /publications/{pid}/discussions": None,
    "POST /publications/{pid}/discussions": {"passage": "b1", "text": "Hello."},
    "POST /publications/{pid}/notes": {"question": "What is it?", "content_sha256": hashlib.sha256(WORDS).hexdigest()},
    "PUT /publications/{pid}/reactions": {"passage": "b1", "kind": "loved"},
    "PUT /publications/{pid}/repost": None, "DELETE /publications/{pid}/repost": None,
    "PUT /publications/{pid}/useful": None, "DELETE /publications/{pid}/useful": None,
    "PUT /publications/{pid}/save": None, "PUT /publications/{pid}/view": None,
}
# For any reader while the community is up.
WHILE_OPEN = {
    "GET /communities/{cid}", "GET /communities/{cid}/doubts", "GET /communities/{cid}/poster", "GET /communities/{cid}/publications",
    "GET /communities/{cid}/questions", "POST /communities/{cid}/questions", "GET /communities/{cid}/stats",
    "PUT /communities/{cid}/follow", "GET /handles/{handle}",
}
# They change only the caller's own list, or show what is on a person's public page.
OWN_SIDE = {
    "GET /app/backgrounds/{bid}/{theme}",  # the background in use, the same for everybody (test_backgrounds.py)
    "DELETE /communities/{cid}/follow", "DELETE /publications/{pid}/save", "POST /publications/{pid}/upload-error",
    "DELETE /me/followers/{username}", "DELETE /people/{username}/follow", "PUT /people/{username}/follow", "DELETE /people/{username}/friend",
    "PUT /people/{username}/block", "DELETE /people/{username}/block",
    "GET /people/{username}", "GET /people/{username}/photo", "GET /people/{username}/publications", "GET /usernames/{username}",
}
NO_SIGN_IN = {"GET /get", "GET /health", "GET /healthz", "GET /privacy", "GET /terms", "GET /p/{pid}", "GET /p/{pid}/still",
              "GET /u/{username}", "GET /p-font/{name}.woff2", "GET /v1/legal/{name}",
              "GET /child-safety", "GET /delete-account", "GET /remove-content", "POST /remove-content"}


def addresses() -> set[str]:
    from smartcloud.app import app
    found = set()

    def walk(routes):
        for r in routes:
            inner = getattr(r, "original_router", None)
            if inner is not None:
                walk(inner.routes)
            elif getattr(r, "methods", None):
                found.update(f"{m} {r.path}" for m in r.methods if m not in ("HEAD", "OPTIONS"))
    walk(app.routes)
    return found


def call(p, address: str, ids: dict, body=None, headers=None):
    method, path = address.split(" ", 1)
    path = re.sub(r"{(\w+)}", lambda m: str(ids.get(m[1], "x")), path)
    headers = p.h() if headers is None else headers
    if isinstance(body, bytes):
        return p.app.request(method, "/v1/c" + path, headers={**headers, "Content-Type": "image/png"}, content=body)
    if isinstance(body, dict):
        body = json.loads(json.dumps(body).replace("{me}", p.uid))
    return p.app.request(method, "/v1/c" + path, headers=headers, json=body)


_calls = itertools.count()


def web(t, path: str):
    """A web page, as a browser without a sign-in; each call from another address, so the limit on calls isn't what answers."""
    n = next(_calls)
    return t["other"].app.get(path, headers={"X-Forwarded-For": f"10.1.{n // 250}.{n % 250}"})


def everything(db) -> dict:
    """The whole database, without what only counts calls."""
    out = {}

    def read(cols):
        for col in cols:
            if col.id in ("counters", "outbox", "config", "summaries"):
                continue
            for s in col.stream():
                out[s.reference.path] = s.to_dict()
                if col.id == "users":
                    read(s.reference.collections())
    read(db.collections())
    return out


@pytest.fixture(scope="module")
def t(env):  # noqa: F811
    from smartcloud.communities import api
    api._per_account.burst = api._per_account.rate = 10_000.0
    client, app, be = env
    db = be.db
    t = {n: Person(client, app, n) for n in ("owner", "other", "closed", "deleted")}
    for n, p in t.items():
        r = p.c("PUT", "/me/profile", {"name": f"{n.title()} Person", "username": f"{n}_person"})
        assert r.status_code == 200, r.text
        db.collection("users").document(p.uid).set({"created_at": datetime(2026, 1, 1, tzinfo=timezone.utc)}, merge=True)
    o = t["owner"]
    db.collection("users").document(o.uid).set({"registration": {"email": o.email, "mobile": "+13125550142", "first_name": "Owner",
                                                                 "last_name": "Person", "city": "Quietville"}}, merge=True)

    def post(where: str, title: str, live=True) -> str:
        r = o.c("POST", where, {"title": title, "kind": "file", "mime": "text/plain", "size": len(WORDS),
                                "sha256": hashlib.sha256(WORDS).hexdigest(), "rights_confirmed": True})
        assert r.status_code == 201, r.text
        pid = r.json()["publication"]["id"]
        assert o.app.put(f"/v1/c/publications/{pid}/content", headers=o.h(), content=WORDS).status_code == 200
        r = o.app.put(f"/v1/c/publications/{pid}/cover", headers={**o.h(), "Content-Type": "image/png"}, content=PNG)
        assert r.status_code == 200, r.text
        if live:
            r = o.c("POST", f"/publications/{pid}/publish")
            assert r.status_code == 200 and r.json()["publication"]["status"] == "ready", r.text
        return pid

    cid = o.c("POST", "/communities", {"handle": "quiet_house", "name": "Quiet House"}).json()["community"]["id"]
    assert o.app.put(f"/v1/c/communities/{cid}/poster", headers={**o.h(), "Content-Type": "image/png"}, content=PNG).status_code == 200
    here = f"/communities/{cid}/publications"
    pid = post(here, "Out for everyone")
    x = t["other"]
    assert x.c("PUT", f"/communities/{cid}/follow").status_code == 200
    did = o.c("POST", f"/publications/{pid}/discussions", {"passage": "b1", "text": "Mine."}).json()["discussion"]["id"]
    third = Person(client, app, "third")
    third.c("PUT", f"/communities/{cid}/follow")
    qid = third.c("POST", f"/communities/{cid}/questions", {"text": "When is it open?"}).json()["question"]["id"]
    nid = third.c("POST", f"/publications/{pid}/notes", {"question": SECRET, "content_sha256": hashlib.sha256(WORDS).hexdigest()}).json()["note"]["id"]
    db.collection("publications").document(pid).update({"supplies": {"f0": 10}})
    down = {"draft": post(here, "Draft " + SECRET, live=False)}
    for status in ("waiting", "private", "hidden", "removed", "withdrawn", "failed"):
        down[status] = post(here if status != "private" else "/me/publications", f"{status} {SECRET}")
        db.collection("publications").document(down[status]).update({"status": status})
    t["ids"] = {"cid": cid, "pid": pid, "did": did, "qid": qid, "nid": nid, "uid": o.uid, "file": 0, "username": "owner_person",
                "handle": "quiet_house", "item_id": f"n_{nid}", "tag": "secret-club"}
    assert o.c("POST", "/me/hashtags", {"tag": "secret club"}).status_code == 201
    return t | {"down": down, "db": db, "be": be, "third": third}


def test_every_address_with_an_id_is_known_here(t):
    ids = {a.replace("/v1/c", "", 1) for a in addresses() if "{" in a and " /v1/c/" in a}
    lists = [set(THEIRS), set(WHILE_UP), WHILE_OPEN, OWN_SIDE]
    assert ids == set().union(*lists), "a new address that takes an id: put it in one of the lists above"
    assert sum(map(len, lists)) == len(ids)
    assert {a for a in addresses() if " /v1/c/" not in a} == NO_SIGN_IN


def test_nothing_opens_without_a_working_sign_in(t):
    """No sign-in, a made-up one, a guest's, a closed account's and a deleted account's, on every address there is."""
    guest = httpx.post(_auth_url("accounts:signUp"), json={"returnSecureToken": True}).json()["idToken"]
    from firebase_admin import auth
    from smartcloud.admin.users import close_account
    assert close_account(t["be"], t["closed"].uid)
    auth.delete_user(t["deleted"].uid, app=t["be"].app)
    before = everything(t["db"])
    for a in sorted(addresses()):
        if " /v1/c/" not in a or a.endswith("/internal/outbox"):
            continue
        a = a.replace("/v1/c", "", 1)
        body = THEIRS.get(a) or WHILE_UP.get(a) or (None if a.startswith(("GET", "DELETE")) else {})
        for who, h, want in (("nobody", {}, (401,)), ("made up", {"Authorization": "Bearer junk"}, (401,)),
                             ("guest", {"Authorization": f"Bearer {guest}"}, (403,)), ("closed", t["closed"].h(), (401, 403)),
                             ("deleted", t["deleted"].h(), (401, 403))):
            r = call(t["other"], a, t["ids"], body, h)
            assert r.status_code in want, (a, who, r.status_code, r.text)
    assert everything(t["db"]) == before
    assert t["other"].app.post("/v1/c/internal/outbox", headers=t["owner"].h()).status_code == 403


@pytest.mark.parametrize("a", sorted(THEIRS))
def test_another_person_changes_and_reads_nothing_of_mine(t, a):
    before = everything(t["db"])
    posts = [t["ids"]["pid"], *t["down"].values()] if "{pid}" in a else [None]
    for pid in posts:
        r = call(t["other"], a, {**t["ids"], **({"pid": pid} if pid else {})}, THEIRS[a])
        assert r.status_code in (403, 404), (a, pid, r.status_code, r.text)
        assert SECRET not in r.text
    assert everything(t["db"]) == before


@pytest.mark.parametrize("a", sorted(WHILE_UP))
def test_a_post_that_isnt_up_is_not_there(t, a):
    before = everything(t["db"])
    for status, pid in t["down"].items():
        r = call(t["other"], a, {**t["ids"], "pid": pid}, WHILE_UP[a])
        assert r.status_code == 404, (a, status, r.status_code, r.text)
        assert SECRET not in r.text
    assert everything(t["db"]) == before


def test_share_links_show_only_what_is_up(t):
    assert web(t, f"/p/{t['ids']['pid']}").status_code == 200 and web(t, f"/p/{t['ids']['pid']}/still").status_code == 200
    for status, pid in t["down"].items():
        for path in (f"/p/{pid}", f"/p/{pid}/still"):
            r = web(t, path)
            assert r.status_code == 404 and SECRET not in r.text, (status, path)
    never = web(t, "/p/0123456789abcdef0123").text
    assert all(web(t, f"/p/{pid}").text == never for pid in t["down"].values())  # nobody can tell it ever existed


LISTS = ("/feed", "/posts", "/discover", "/search?q=quiet", "/people/owner_person", "/people/owner_person/publications", "/me/saves", "/me/subs",
         "/me/activity", "/me/following", "/people?q=owner", "/hashtags", "/communities/{cid}", "/communities/{cid}/publications",
         "/communities/{cid}/questions", "/communities/{cid}/doubts", "/communities/{cid}/stats", "/publications/{pid}",
         "/publications/{pid}/discussions", "/handles/quiet_house", "/me/inbox?every=true")


def test_lists_never_tell_who_or_what_is_kept_back(t):
    x, o = t["other"], t["owner"]
    assert x.c("PUT", "/people/owner_person/follow").status_code == 200
    assert x.c("PUT", f"/publications/{t['ids']['pid']}/save").status_code == 200
    for path in LISTS:
        r = x.c("GET", path.format(**t["ids"]))
        assert r.status_code == 200, (path, r.text)
        for kept in (o.uid, o.email, "5550142", "Quietville", SECRET, "storage_path", *t["down"].values()):
            assert kept not in r.text, (path, kept)


def test_other_peoples_ids_sent_along_are_ignored(t):
    """An id or a role written into a call doesn't make it somebody else's call."""
    x, o, db = t["other"], t["owner"], t["db"]
    mine = db.collection("users").document(o.uid).get().to_dict()
    sent = {"uid": o.uid, "owner_uid": o.uid, "author_uid": o.uid, "verified": True, "official": True, "strikes": 0, "admins": [x.uid]}
    for method, path, body in (("PUT", "/me/profile", {"name": "Other Person", "username": "other_person"}), ("PATCH", "/me/profile", {"bio": "hi"}),
                               ("PUT", "/me/details", {}), ("PUT", "/me/place", {"show": False})):
        x.c(method, path, body | sent)
    assert db.collection("users").document(o.uid).get().to_dict() == mine
    me = db.collection("users").document(x.uid).get().to_dict()
    assert not {"verified", "official", "admins", "owner_uid", "uid"} & set(me)
    r = x.c("POST", "/me/publications", {"title": "Hers?", "kind": "text", "text": "No.", "rights_confirmed": True} | sent)
    p = db.collection("publications").document(r.json()["publication"]["id"]).get().to_dict()
    assert p["author_uid"] == x.uid and not p["verified"]
    assert x.c("PUT", "/me/profile", {"name": "Owner Person", "username": "owner_person"}).status_code == 409


def test_a_helper_who_was_let_go_has_nothing_left(t):
    o, x, cid = t["owner"], t["third"], t["ids"]["cid"]
    assert o.c("POST", f"/communities/{cid}/admins", {"uid": x.uid}).status_code == 200
    assert x.c("GET", f"/communities/{cid}/notes").status_code == 200
    assert x.c("GET", f"/publications/{t['down']['draft']}").status_code == 200
    assert x.c("POST", f"/communities/{cid}/admins", {"uid": t["other"].uid}).status_code == 403  # only the owner adds helpers
    assert o.c("DELETE", f"/communities/{cid}/admins/{x.uid}").status_code == 200
    assert x.c("GET", f"/communities/{cid}/notes").status_code == 404
    assert x.c("GET", f"/publications/{t['down']['draft']}").status_code == 404
    assert x.c("DELETE", f"/publications/{t['ids']['pid']}").status_code == 404


def test_the_database_and_the_files_are_shut_to_a_phone(t):
    """Past the server, straight at Google's own addresses, with a real sign-in: also for one's own things."""
    fs = f"http://{os.environ['FIRESTORE_EMULATOR_HOST']}/v1/projects/{t['db'].project}/databases/(default)/documents"
    for p in (t["other"], t["owner"]):
        for path in (f"users/{t['owner'].uid}", f"publications/{t['ids']['pid']}", f"publications/{t['down']['draft']}", f"notes/{t['ids']['nid']}", "communities"):
            assert httpx.get(f"{fs}/{path}", headers=p.h()).status_code == 403, path
            assert httpx.get(f"{fs}/{path}").status_code == 403, path
        r = httpx.patch(f"{fs}/publications/{t['ids']['pid']}", headers=p.h(), json={"fields": {"title": {"stringValue": "Taken"}}})
        assert r.status_code == 403
    host = os.environ["FIREBASE_STORAGE_EMULATOR_HOST"]
    name = f"communities/{t['ids']['cid']}/publications/{t['ids']['pid']}/original".replace("/", "%2F")
    for h in ({}, t["other"].h(), t["owner"].h()):
        assert httpx.get(f"http://{host}/v0/b/{t['be'].bucket.name}/o/{name}?alt=media", headers=h).status_code == 403


def test_what_staff_took_down_shows_nowhere(t):
    """A community or page that staff hid takes its posts with it, in every list and on every link."""
    from smartcloud.communities.ownpage import page_id
    x, db, ids = t["other"], t["db"], t["ids"]
    own = t["owner"].c("POST", "/me/publications", {"title": "On my own page", "kind": "text", "text": "Hello all.", "rights_confirmed": True}).json()["publication"]["id"]
    assert t["owner"].c("POST", f"/publications/{own}/publish").status_code == 200
    assert x.c("PUT", f"/publications/{own}/save").status_code == 200
    shown = [p for p in LISTS if any(i in x.c("GET", p.format(**ids)).text for i in (ids["pid"], own))]
    assert {"/feed", "/posts", "/me/saves"} <= set(shown)
    places = (ids["cid"], page_id(t["owner"].uid))
    try:
        for status in ("hidden", "removed"):
            for i in places:
                db.collection("communities").document(i).update({"status": status})
            for a in sorted(WHILE_OPEN):
                r = call(x, a, ids, {"text": "Are you there?"} if a.endswith("questions") and a.startswith("POST") else None)
                assert r.status_code == 404, (a, status, r.status_code)
            for a in sorted(WHILE_UP):
                assert call(x, a, ids, WHILE_UP[a]).status_code == 404, (a, status)
            found = [p for p in (f"/p/{ids['pid']}", f"/p/{own}/still", "/u/owner_person") if web(t, p).status_code != 404]
            for p in LISTS:
                r = x.c("GET", p.format(**ids))
                if r.status_code == 200 and (ids["pid"] in r.text or own in r.text):
                    found.append(p)
            assert not found, status
    finally:
        for i in places:
            db.collection("communities").document(i).update({"status": "active"})


def test_a_deleted_file_is_gone_at_once_also_from_old_links(t):
    """Last: it deletes. A link that was handed out before (they work for ten minutes) finds nothing."""
    o, x, be = t["owner"], t["other"], t["be"]
    from smartcloud.communities import backend
    from smartcloud.communities.api import all_paths
    assert backend.SIGNED_URL_MINUTES <= 10
    pid = t["ids"]["pid"]
    p = t["db"].collection("publications").document(pid).get().to_dict()
    assert x.c("GET", f"/publications/{pid}/download").json()["expires_in"] <= 600
    assert be.bucket.blob(p["storage_path"]).exists()
    assert o.c("DELETE", f"/publications/{pid}/files/0").status_code == 200
    assert not be.bucket.blob(p["storage_path"]).exists()
    assert x.c("GET", f"/publications/{pid}/download").status_code == 410
    assert o.c("DELETE", f"/publications/{pid}").status_code == 200
    assert not [n for n in all_paths(pid, p) if be.bucket.blob(n).exists()]
    for a in sorted(WHILE_UP):
        assert call(x, a, t["ids"], WHILE_UP[a]).status_code == 404, a
    assert web(t, f"/p/{pid}").status_code == 404 and web(t, f"/p/{pid}/still").status_code == 404
