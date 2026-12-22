"""Community and the AI button for many people at once, saved groups, undo, and the two QR codes (admin/grants.py and
access.came_by). Uses the same Firebase emulators as test_admin.py."""

import hashlib
import json
import os
from datetime import datetime, timedelta, timezone

import pytest

from smartcloud.communities import access, config
from test_admin import env, w  # noqa: F401 - shared fixtures

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")
CODE = "k" * 40
PRINT = hashlib.sha256(CODE.encode()).hexdigest()


@pytest.fixture(scope="module")
def crowd(w):  # noqa: F811
    """Thirty people: even ones in Mysuru, odd ones in Pune; the first ten joined this week and have files."""
    db, now = w["be"].db, datetime.now(timezone.utc)
    for i in range(30):
        db.collection("users").document(f"p{i:02d}").set({
            "name": f"Person{i:02d} Rao", "username": f"person_{i:02d}", "created_at": now - timedelta(days=i % 30, hours=1),
            "space": {"a" * 16: {"files": 2, "pages": 3}} if i < 10 else {},
            "registration": {"city": "mysuru" if i % 2 == 0 else "Pune", "email": f"p{i}@example.test", "completed_at": now}})
    yield w
    for i in range(30):
        db.collection("users").document(f"p{i:02d}").delete()
    for g in db.collection("access_groups").stream():
        g.reference.delete()
    db.collection("config").document("switches").delete()
    config.invalidate()
    access.groups(db, fresh=True)


def _match(w, **kw):  # noqa: F811
    r = w["boss"].post("/access/match", {"what": "community", "on": True, **kw})
    assert r.status_code == 200, r.text
    return r.json()


def _apply(w, **kw):  # noqa: F811
    return w["boss"].post("/access/apply", {"what": "community", "on": True, **kw})


def _has(w, uid, what="community"):  # noqa: F811
    db = w["be"].db
    return access.allowed(db.collection("users").document(uid).get().to_dict(), what, access.groups(db, fresh=True))


def test_describe_people(crowd):
    got = _match(crowd, place="Mysuru", joined_days=7, did="files")
    assert [p["uid"] for p in got["people"]] == ["p00", "p02", "p04", "p06"] and got["matches"] == 4
    assert [p["uid"] for p in _match(crowd, place="pune", order="old", limit=2)["people"]] == ["p29", "p27"]
    one, two = (_match(crowd, place="Pune", order="random", seed=n)["people"] for n in (1, 2))
    assert one != two and one == _match(crowd, place="Pune", order="random", seed=1)["people"]
    assert "example.test" not in json.dumps(got)
    assert set(crowd["boss"].get("/access/options").json()["places"]) == {"Mysuru", "Pune"}


def test_paste_a_list(crowd):
    got = _match(crowd, by="list", list=["P3@example.test", "@person_04", "person_04", crowd["victim"].email, "nobody@example.test", " "])
    assert [p["uid"] for p in got["people"]] == ["p03", "p04", crowd["victim"].uid] and got["missing"] == ["nobody@example.test"]
    assert [p["uid"] for p in _match(crowd, by="name", q="person1")["people"]] == [f"p{i}" for i in range(10, 20)]


def test_give_take_and_undo(crowd):
    r = _apply(crowd, uids=["p00", "p01", "gone", crowd["boss"].uid]).json()
    assert r["changed"] == 2 and _has(crowd, "p00")
    assert _match(crowd, by="list", list=["person_00"]) == {"people": [], "matches": 0, "already": 1, "missing": []}
    off = _apply(crowd, on=False, uids=["p00"]).json()
    assert off["changed"] == 1 and not _has(crowd, "p00")
    assert crowd["boss"].post("/access/undo", {"undo": off["undo"]}).status_code == 200 and _has(crowd, "p00")
    assert crowd["boss"].post("/access/undo", {"undo": off["undo"]}).status_code == 410
    crowd["boss"].post("/access/undo", {"undo": r["undo"]})
    d = crowd["be"].db.collection("users").document("p00").get().to_dict()
    assert not {"community_access", "groups"} & set(d)
    assert "access.apply" in [i["action"] for i in crowd["boss"].get("/audit?group=people").json()["items"]]


def test_saved_groups(crowd):
    boss = crowd["boss"]
    r = _apply(crowd, uids=["p05", "p06", "p07"], new_group="First testers").json()
    gid = r["group"]
    assert r["changed"] == 3 and _apply(crowd, uids=["p08"], new_group="first testers").status_code == 409
    assert [(g["name"], g["count"], g["code"]) for g in boss.get("/access/groups").json()["items"]] == [
        ("Community QR code", 0, {"on": True}), ("First testers", 3, None)]
    assert _apply(crowd, uids=["p08"], group=gid).json()["changed"] == 1
    assert len(boss.get(f"/access/groups/{gid}").json()["people"]) == 4
    # The AI button for one person of the group is that person's own, not everybody's.
    assert _apply(crowd, what="ai", uids=["p08"], group=gid).json()["changed"] == 1
    assert _has(crowd, "p08", "ai") and not _has(crowd, "p07", "ai")
    off = boss.put(f"/access/groups/{gid}", {"community": False}).json()
    assert not _has(crowd, "p05")
    boss.post("/access/undo", {"undo": off["undo"]})
    assert _has(crowd, "p05")
    out = boss.put(f"/access/groups/{gid}", {"remove_uids": ["p05"]}).json()
    assert not _has(crowd, "p05") and _has(crowd, "p06")
    boss.post("/access/undo", {"undo": out["undo"]})
    assert _has(crowd, "p05")
    assert _apply(crowd, on=False, uids=["p06"]).json()["changed"] == 1 and not _has(crowd, "p06")  # leaves the group too
    gone = boss.delete(f"/access/groups/{gid}").json()
    assert not _has(crowd, "p05")
    boss.post("/access/undo", {"undo": gone["undo"]})
    assert _has(crowd, "p05")
    assert boss.delete(f"/access/groups/{access.CODE_GROUP}").status_code == 409


def test_users_page(crowd):
    get = lambda **q: crowd["boss"].get("/users", params=q).json()  # noqa: E731
    assert get(q="person_1")["total"] == 10
    one = get(q="person_12")["items"][0]
    assert (one["name"], one["place"], one["community"], one["ai"], one["came_by"]) == ("Person12 Rao", "Mysuru", False, False, None)
    _apply(crowd, uids=["p12"])
    assert "p12" in [u["uid"] for u in get(show="community")["items"]] and get(q="person_12", show="none")["total"] == 0
    first = get()
    assert first["total"] >= 30 and len({u["uid"] for u in first["items"]}) == len(first["items"])


def test_the_two_codes(crowd):
    api, be, boss = crowd["api"], crowd["be"], crowd["boss"]
    be.write_blob("app/latest.json", json.dumps({
        "build": 9, "version_name": "1.0", "sha256": "a" * 64, "path": "app/dore-9.apk",
        "community_path": "app/dore-9-c.apk", "community_code": PRINT}).encode(), "application/json")
    codes = boss.get("/installs?days=7").json()["codes"]
    assert codes["plain"]["url"].endswith("/get") and codes["community"]["url"].endswith(f"/get/{PRINT[:16]}")
    app = crowd["user"]
    be.db.collection("config").document("switches").set({"premium_gate": True})
    config.invalidate()
    give = lambda p, code: p.c("PUT", "/me/came-by", {"code": code}).json()["came_by"]  # noqa: E731
    look = lambda p: p.c("GET", "/app/look").json()["plan"]["community"]  # noqa: E731
    details = {"first_name": "Asha", "last_name": "Rao", "mobile": "98450 12367", "country": "India", "state": "Karnataka", "city": "Hubli"}
    # Guessing opens nothing, nor does the part of the fingerprint printed in the QR code.
    for guess in ("community", PRINT, PRINT[:16], ""):
        assert give(app, guess) is None
    assert give(app, "plain") is None  # an old account that only updated the app
    assert app.c("PUT", "/me/details", details).status_code == 200 and look(app) is False
    assert give(app, CODE) == "community" and look(app) is True
    n = boss.get("/installs?days=7").json()
    assert n["codes"]["community"]["total"] == 1 and n["places"] == [{"place": "Hubli", "plain": 0, "community": 1}]
    assert len(n["series"]) == 7 and n["series"][-1]["community"] == 1
    # Taken out by an admin: installing again doesn't bring it back; giving it again does.
    _apply(crowd, on=False, uids=[app.uid])
    assert give(app, CODE) == "community" and look(app) is False
    _apply(crowd, uids=[app.uid])
    assert look(app) is True
    # Switched off: nobody new gets in; the people already in stay.
    boss.put(f"/access/groups/{access.CODE_GROUP}", {"code_on": False})
    v = crowd["victim"]
    assert v.c("PUT", "/me/details", details).status_code == 200
    assert give(v, CODE) == "community" and look(v) is False


def test_only_admins_skip_the_lock(crowd):
    """The switch is on from the test above. A moderator and an owner are locked out; an admin needs nothing."""
    crowd["be"].db.collection("config").document("switches").set({"premium_gate": True})
    config.invalidate()
    assert crowd["boss"].c("GET", "/discover").status_code == 200
    assert crowd["boss"].c("GET", "/app/look").json()["plan"]["community"] is True
    for who in ("mod", "owner"):
        assert crowd[who].c("GET", "/discover").status_code == 403, who


def test_library_search_ticks_and_strikes(crowd):
    boss, db, cid = crowd["boss"], crowd["be"].db, crowd["cid"]
    db.collection("community_checks").document(cid).set({"role": "Principal", "proof": "", "by": crowd["owner"].uid})
    row = boss.get("/library/communities?tick=asked&q=scho").json()["items"][0]
    assert row["id"] == cid and row["owner_uid"] == crowd["owner"].uid and row["check"]["role"] == "Principal"
    assert crowd["mod"].get("/library/communities?q=oak").json()["items"][0].get("owner_uid") is None
    assert boss.post(f"/library/communities/{cid}/tick-later").status_code == 200
    assert boss.get("/library/communities?tick=asked").json()["items"] == []
    assert boss.get("/library/publications?q=term").json()["items"][0]["id"] == crowd["pid"]
    assert boss.get("/library/publications?q=erm").json()["items"] == []
    strikes = lambda: db.collection("users").document(crowd["owner"].uid).get().to_dict()["strikes"]  # noqa: E731
    was = strikes()
    act = {"target": "publication", "id": crowd["pid"], "reason_code": "other", "note": "test"}
    boss.post("/moderation", {**act, "action": "remove", "strike": True})
    assert strikes() == was + 1
    for _ in range(2):
        boss.post("/moderation", {**act, "action": "restore"})
    assert strikes() == was
    assert boss.get("/content").json()["totals"]["space"]["files"] >= 20
