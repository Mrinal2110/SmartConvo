"""An app somebody bookmarked, after its maker removes or changes it (Bru, 25 Dec): 24 hours, and none when folenzo took it
down. And how many people use it. Same Firebase emulators as test_communities.py; skipped without them."""

import hashlib
import os
from datetime import timedelta

import pytest

from test_communities import Account, env  # noqa: F401 - env is the shared fixture

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")


def _post(w, name="Health tracker", body="<h1>one</h1>", mime="text/html") -> str:
    data = body.encode()
    r = w["maker"].post("/me/publications", {"kind": "file", "mime": mime, "size": len(data), "file_name": f"{name}.html", "title": name,
                                             "sha256": hashlib.sha256(data).hexdigest(), "hashtags": ["health"], "rights_confirmed": True})
    assert r.status_code == 201, r.text
    p = r.json()["publication"]
    w["be"].write_blob(f"communities/{p['community_id']}/publications/{p['id']}/original", data, mime)
    assert w["maker"].post(f"/publications/{p['id']}/publish").status_code == 200
    assert w["ann"].put(f"/publications/{p['id']}/save?file=0").status_code == 200
    return p["id"]


@pytest.fixture()
def w(env):  # noqa: F811
    client, be, _ = env
    w = {n: Account(client, n, old=True) for n in ("maker", "ann", "ben")} | {"be": be}
    assert w["maker"].put("/me/profile", {"name": "Asha Maker", "username": "maker_" + w["maker"].uid[:6].lower()}).status_code == 200
    return w


def _leaving(w, who="ann"):
    return {i["id"]: i for i in w[who].get("/me/saves").json()["leaving"]}


def _ref(w, pid):
    return w["be"].db.collection("publications").document(pid)


def test_a_removed_app_leaves_after_a_day(w):
    pid = _post(w)
    assert _leaving(w) == {}
    assert w["maker"].delete(f"/publications/{pid}").status_code == 200
    assert _leaving(w)[pid]["name"] == "Health tracker" and _leaving(w)[pid]["new_id"] is None and _leaving(w, "ben") == {}
    until = _leaving(w)[pid]["until"]
    assert w["maker"].delete(f"/publications/{pid}").status_code == 200
    assert _leaving(w)[pid]["until"] == until  # deleting it again doesn't start another day
    ref = _ref(w, pid)
    ref.update({"withdrawn_at": ref.get().to_dict()["withdrawn_at"] - timedelta(hours=25)})
    assert _leaving(w) == {}


def test_a_changed_app_names_the_new_one(w):
    old = _post(w)
    other = _post(w, "Budget")
    new = _post(w, body="<h1>two</h1>")
    assert w["maker"].delete(f"/publications/{old}").status_code == 200
    assert _leaving(w)[old]["new_id"] == new
    assert w["maker"].delete(f"/publications/{other}").status_code == 200
    assert _leaving(w)[other]["new_id"] is None  # nothing with its name came after it
    assert w["maker"].delete(f"/publications/{new}").status_code == 200
    assert _leaving(w)[old]["new_id"] is None and _leaving(w)[new]["new_id"] is None  # an older one isn't a change


@pytest.mark.parametrize("state", ["hidden", "removed", "waiting"])
def test_what_folenzo_took_down_gets_no_day(w, state):
    pid = _post(w)
    _ref(w, pid).update({"status": state})
    assert _leaving(w) == {}
    assert w["maker"].delete(f"/publications/{pid}").status_code == 200
    assert _leaving(w) == {}  # deleting it afterwards doesn't bring it back for a day


def test_a_takedown_ends_the_day_that_was_left(w):
    from smartcloud.communities.api import ModerateIn, apply_moderation
    pid = _post(w)
    assert w["maker"].delete(f"/publications/{pid}").status_code == 200 and pid in _leaving(w)
    apply_moderation("staff", "admin", ModerateIn(target="publication", id=pid, action="remove", reason="copyright"), via="console")
    assert _leaving(w) == {}


def test_a_granted_request_ends_it_too(w, monkeypatch):
    from smartcloud.admin import routes
    pid = _post(w)
    assert w["maker"].delete(f"/publications/{pid}").status_code == 200 and pid in _leaving(w)
    monkeypatch.setattr(routes.takedown, "close", lambda *a: {"publication_id": pid, "kind": "copyright"})
    monkeypatch.setattr(routes.audit, "write", lambda *a, **k: None)
    routes.decide_request("1", routes.RequestDecisionIn(decision="removed", note="granted"), type("S", (), {"uid": "s", "role": "admin"}))
    assert _leaving(w) == {}


def test_a_blocked_maker_s_app_goes_at_once(w):
    pid = _post(w)
    assert w["maker"].delete(f"/publications/{pid}").status_code == 200 and pid in _leaving(w)
    name = "maker_" + w["maker"].uid[:6].lower()
    assert w["ann"].put(f"/people/{name}/block").status_code == 200
    assert _leaving(w) == {}


def test_who_uses_it_this_week(w):
    pid = _post(w)

    def numbers():
        return next(i["numbers"] for i in w["maker"].get("/me/numbers/posts").json()["items"] if i["id"] == pid)

    assert numbers()["used"] == 0 and numbers()["bookmarks"] == 1
    assert w["ben"].put(f"/publications/{pid}/view").status_code == 200
    assert numbers()["used"] == 0 and numbers()["opened"] == 1  # looked at in the feed, not used
    for who in ("ann", "ann", "ben", "maker"):
        assert w[who].put(f"/publications/{pid}/view?used=true").status_code == 200
    assert numbers()["used"] == 2 and numbers()["opened"] == 2  # each once, and never its maker
    seen = w["be"].db.collection("file_views").document(f"{w['ann'].uid}_{pid}_f0")
    seen.update({"used_at": seen.get().to_dict()["used_at"] - timedelta(days=8)})
    assert w["ann"].put(f"/publications/{pid}/view?used=true").status_code == 200
    assert numbers()["used"] == 3 and numbers()["opened"] == 2  # back after a week (in life the first one is by then a week old)
