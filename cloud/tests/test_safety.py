"""Files that wait for staff, and the break-out alarm, against the Firebase emulators (see test_admin.py)."""

import hashlib
import uuid
from datetime import datetime, timedelta, timezone

import pytest

from test_admin import Person, _make_staff, env, pytestmark  # noqa: F401

LOCKED = b"%PDF-1.7\nthis is no real PDF, so nothing can open it"


@pytest.fixture(scope="module")
def s(env):  # noqa: F811
    api, app, be = env
    s = {n: Person(api, app, n) for n in ("boss", "mod", "ann", "bob", "cat", "dan", "eve")}
    _make_staff(be, s["boss"], "admin")
    _make_staff(be, s["mod"], "moderator")
    for n in ("ann", "bob", "cat", "dan", "eve"):
        be.db.collection("users").document(s[n].uid).set(
            {"created_at": datetime.now(timezone.utc) - timedelta(days=90), "strikes": 0, "name": n.title()})
    s["be"] = be
    return s


def home_of(p: Person) -> str:
    if not hasattr(p, "cid"):
        r = p.c("POST", "/communities", {"name": f"{p.name} {uuid.uuid4().hex[:8]}", "rights_confirmed": True})
        assert r.status_code == 201, r.text
        p.cid = r.json()["community"]["id"]
    return p.cid


def post(s, p: Person, data: bytes = b"Mango pickle recipe. Mango pickle needs salt.", mime: str = "text/plain", **more):
    cid = home_of(p)
    r = p.c("POST", f"/communities/{cid}/publications", {
        "kind": "file", "file_name": "My file", "mime": mime, "size": len(data), "sha256": hashlib.sha256(data).hexdigest(),
        "hashtags": ["comics"], **more})
    if r.status_code != 201:
        return r
    pid = r.json()["publication"]["id"]
    s["be"].write_blob(f"communities/{cid}/publications/{pid}/original", data, mime)
    r = p.c("POST", f"/publications/{pid}/publish")
    assert r.status_code == 200, r.text
    return r.json()["publication"]


def page(s, p: Person):
    """A live post that runs code. The mime is set here, so this doesn't depend on which types posting accepts."""
    out = post(s, p)
    s["be"].db.collection("publications").document(out["id"]).update({"mime": "text/html"})
    return out


def report(p: Person, pid=None, kind="phone_files", **more):
    return p.c("POST", "/blocked", {"publication_id": pid, "kind": kind, "app_version": "0.9.95", **more})


def status(s, pid):
    return (s["be"].db.collection("publications").document(pid).get().to_dict() or {}).get("status")


def uses(s):
    return (s["be"].db.collection("hashtags").document("comics").get().to_dict() or {}).get("uses", 0)


def alarm(s, aid):
    return next((a for a in s["boss"].get("/alarms").json()["items"] if a["id"] == aid), None)


def waiting(s, who="mod"):
    return {x["id"]: x for x in s[who].get("/waiting-files").json()["items"]}


# ------------------------------------------------------------------ files that wait

def test_a_file_folenzo_understands_goes_live_at_once(s):
    assert post(s, s["ann"])["status"] == "ready"


def test_a_file_that_cant_be_opened_waits_and_only_its_poster_sees_it(s):
    ann, bob = s["ann"], s["bob"]
    before = uses(s)
    p = post(s, ann, LOCKED, "application/pdf")
    assert p["status"] == "waiting" and uses(s) == before
    assert ann.c("GET", f"/publications/{p['id']}").json()["publication"]["status"] == "waiting"
    assert bob.c("GET", f"/publications/{p['id']}").status_code == 404
    assert bob.c("GET", f"/publications/{p['id']}/download").status_code == 404
    assert p["id"] not in [x["id"] for x in bob.c("GET", "/posts").json()["items"]]
    assert ann.c("POST", f"/publications/{p['id']}/publish").json()["publication"]["status"] == "waiting"  # asking again changes nothing
    row = waiting(s)[p["id"]]
    assert row["reason"] == "cant_open" and row["author_name"] == "Ann" and "author_uid" not in row
    assert waiting(s, "boss")[p["id"]]["author_uid"] == ann.uid


def test_staff_post_it_and_then_everything_counts_once(s):
    ann = s["ann"]
    p = post(s, ann, LOCKED, "application/pdf")
    community = s["be"].db.collection("communities").document(ann.cid)
    n, before = community.get().to_dict()["publications"], uses(s)
    for action in ("restore", "dismiss"):  # no way round the list
        assert s["mod"].post("/moderation", {"target": "publication", "id": p["id"], "action": action}).status_code == 409
    assert ann.post(f"/waiting-files/{p['id']}", {"decision": "post"}).status_code == 403
    assert s["mod"].post(f"/waiting-files/{p['id']}", {"decision": "post"}).status_code == 200
    assert s["mod"].post(f"/waiting-files/{p['id']}", {"decision": "post"}).status_code == 409
    assert status(s, p["id"]) == "ready" and uses(s) == before + 1
    assert community.get().to_dict()["publications"] == n + 1
    assert p["id"] in [x["id"] for x in s["bob"].c("GET", "/posts").json()["items"]]
    assert "post_approved" in [x["kind"] for x in ann.c("GET", "/me/inbox?every=true").json()["items"]]
    assert p["id"] not in waiting(s)


def test_a_refused_file_never_shows_and_can_go_back_to_the_list(s):
    p = post(s, s["ann"], LOCKED, "application/pdf")
    assert s["mod"].post(f"/waiting-files/{p['id']}", {"decision": "refuse"}).status_code == 422  # say why
    assert s["mod"].post(f"/waiting-files/{p['id']}", {"decision": "refuse", "note": "Damaged"}).status_code == 200
    assert status(s, p["id"]) == "removed"
    assert "post_refused" in [x["kind"] for x in s["ann"].c("GET", "/me/inbox?every=true").json()["items"]]
    assert s["mod"].post("/moderation", {"target": "publication", "id": p["id"], "action": "restore"}).status_code == 200
    assert status(s, p["id"]) == "waiting"


def test_an_unknown_type_waits_and_a_known_one_does_not():
    from smartcloud.communities import safety
    pdf = {"kind": "file", "mime": "application/pdf"}
    assert safety.hold_reason(pdf, []) is None
    assert safety.hold_reason(pdf, ["f0"]) == "cant_open"
    assert safety.hold_reason({**pdf, "mime": safety.UNKNOWN}, []) == "unknown_type"
    assert safety.hold_reason({**pdf, "files": [{"mime": safety.UNKNOWN}]}, []) == "unknown_type"
    assert safety.hold_reason({"kind": "text", "mime": "text/plain"}, []) is None


def test_a_scan_with_no_words_is_not_held(s):
    import io

    from reportlab.pdfgen import canvas
    raw = io.BytesIO()
    c = canvas.Canvas(raw)
    c.rect(50, 50, 200, 200, fill=1)
    c.save()
    assert post(s, s["bob"], raw.getvalue(), "application/pdf")["status"] == "ready"


# ------------------------------------------------------------------ the alarm

def test_one_stranger_only_raises_the_alarm_and_four_hide_the_post(s):
    bob = s["bob"]
    p = page(s, bob)
    before = uses(s)
    assert report(s["cat"], p["id"]).json() == {"ok": True, "stopped": False}
    assert report(s["cat"], p["id"]).json()["stopped"] is False  # the same person twice is still one person
    a = alarm(s, p["id"])
    assert a["people"] == 1 and not a["hidden"] and not a["paused"] and a["kinds"] == {"phone_files": 2}
    assert "by" not in a and s["cat"].uid not in str(a)
    assert status(s, p["id"]) == "ready"
    assert report(s["ann"], p["id"]).json()["stopped"] is False and report(s["eve"], p["id"]).json()["stopped"] is False
    assert status(s, p["id"]) == "ready"
    assert report(s["dan"], p["id"], "start_app").json()["stopped"] is True
    a = alarm(s, p["id"])
    assert a["people"] == 4 and a["hidden"] and not a["paused"] and a["poster_name"] == "Bob"
    assert status(s, p["id"]) == "hidden" and uses(s) == before - 1
    assert post(s, bob)["status"] == "ready"  # other people's reports hide a post; they never stop its maker
    # The people who opened it carry on.
    assert post(s, s["cat"])["status"] == "ready"
    for action in ("restore", "dismiss"):  # a moderator can't lift it another way
        assert s["mod"].post("/moderation", {"target": "publication", "id": p["id"], "action": action}).status_code == 409
    assert s["mod"].post(f"/alarms/{p['id']}", {"decision": "false_alarm"}).status_code == 403

    assert s["boss"].post(f"/alarms/{p['id']}", {"decision": "false_alarm"}).status_code == 200
    assert status(s, p["id"]) == "ready" and uses(s) == before + 2 and alarm(s, p["id"]) is None  # +2: Bob's and Cat's posts
    assert post(s, bob)["status"] == "ready"
    assert s["boss"].post(f"/alarms/{p['id']}", {"decision": "attack"}).status_code == 409
    # The same claim about the same file is settled; a new kind of attempt rings again, counting from nobody.
    assert report(s["eve"], p["id"]).json()["stopped"] is False and alarm(s, p["id"]) is None
    assert report(s["eve"], p["id"], "other_app_data").json()["stopped"] is False
    assert alarm(s, p["id"])["people"] == 1
    assert s["boss"].post(f"/alarms/{p['id']}", {"decision": "false_alarm"}).status_code == 200


def test_a_draft_made_before_the_pause_cant_go_live(s):
    dan = s["dan"]
    data = b"Notes on tides"
    r = dan.c("POST", f"/communities/{home_of(dan)}/publications", {
        "kind": "file", "file_name": "Tides", "mime": "text/plain", "size": len(data), "sha256": hashlib.sha256(data).hexdigest()})
    pid = r.json()["publication"]["id"]
    s["be"].write_blob(f"communities/{dan.cid}/publications/{pid}/original", data, "text/plain")
    assert report(dan).json()["stopped"] is True  # their own file, tried out before posting
    assert dan.c("POST", f"/publications/{pid}/publish").status_code == 403
    a = alarm(s, f"preview_{dan.uid}")
    assert a["own"] and a["paused"] and a["publication_id"] is None
    assert s["boss"].post(f"/alarms/{a['id']}", {"decision": "false_alarm"}).status_code == 200
    assert dan.c("POST", f"/publications/{pid}/publish").status_code == 200
    # Another try-out later is another file, so it rings again.
    assert report(dan).json()["stopped"] is True
    assert s["boss"].post(f"/alarms/{a['id']}", {"decision": "false_alarm"}).status_code == 200


def test_a_post_its_owner_took_down_meanwhile_stays_private(s):
    """Deleting one's own hashtag keeps the files but takes the posts down (kept_private); staff never undo that."""
    ann, posts = s["ann"], s["be"].db.collection("publications")
    before = uses(s)
    group = s["be"].db.collection("communities").document(home_of(ann))
    n = group.get().to_dict()["publications"]
    p = page(s, ann)
    assert report(ann, p["id"]).json()["stopped"] is True and uses(s) == before
    posts.document(p["id"]).update({"kept_private": True})
    assert s["boss"].post(f"/alarms/{p['id']}", {"decision": "false_alarm"}).status_code == 200
    assert status(s, p["id"]) == "private" and uses(s) == before
    assert group.get().to_dict()["publications"] == n
    assert s["bob"].c("GET", f"/publications/{p['id']}").status_code == 404
    assert post(s, ann)["status"] == "ready"  # and Ann can post again
    assert s["mod"].get("/library/publications?status=private").status_code == 200


def test_two_open_alarms_need_two_answers(s):
    cat = s["cat"]
    one, two = page(s, cat)["id"], page(s, cat)["id"]
    for pid in (one, two):
        assert report(cat, pid).json()["stopped"] is True
    assert s["boss"].post(f"/alarms/{one}", {"decision": "false_alarm"}).status_code == 200
    assert post(s, cat).status_code == 403
    assert s["boss"].post(f"/alarms/{two}", {"decision": "false_alarm"}).status_code == 200
    assert post(s, cat)["status"] == "ready"


def test_an_attack_removes_the_post_and_closes_the_account(s):
    eve = s["eve"]
    p = page(s, eve)
    assert report(eve, p["id"]).json()["stopped"] is True
    assert s["boss"].post(f"/alarms/{p['id']}", {"decision": "attack"}).status_code == 200
    assert status(s, p["id"]) == "removed"
    assert eve.c("GET", "/posts").status_code == 403
    assert s["be"].db.collection("users").document(eve.uid).get().to_dict()["strikes"] == 1
    assert report(s["ann"], p["id"]).status_code == 404
    done = [x["action"] for x in s["boss"].get("/audit").json()["items"]]
    assert {"alarm.attack", "user.disable", "moderation.remove"} <= set(done)
    # A mistake can be taken back in full.
    assert s["boss"].post(f"/users/{eve.uid}/enable").status_code == 200
    assert s["boss"].post("/moderation", {"target": "publication", "id": p["id"], "action": "restore"}).status_code == 200
    eve.sign_in()
    assert status(s, p["id"]) == "ready" and post(s, eve)["status"] == "ready"


def test_staff_trying_hostile_files_are_not_locked_out(s):
    boss = s["boss"]
    p = page(s, boss)
    assert report(boss, p["id"]).json()["stopped"] is True
    a = alarm(s, p["id"])
    assert a["hidden"] and not a["paused"]
    assert boss.post(f"/alarms/{p['id']}", {"decision": "attack"}).status_code == 409  # nobody closes their own account
    assert boss.post(f"/alarms/{p['id']}", {"decision": "false_alarm"}).status_code == 200


def test_reports_that_make_no_sense_are_refused(s):
    p = page(s, s["ann"])
    assert report(s["bob"], p["id"], "internet").status_code == 422
    assert report(s["bob"], "0" * 20).status_code == 404
    assert report(s["bob"], "../users/x").status_code == 422
    assert report(s["bob"], p["id"], file=1).status_code == 404
    waits = post(s, s["ann"], LOCKED, "application/pdf")
    assert report(s["bob"], waits["id"]).status_code == 404  # never says that it exists
    assert s["ann"].api.get("/v1/admin/alarms").status_code == 401


def test_new_accounts_ring_the_alarm_but_stop_nothing(s):
    p = page(s, s["ann"])
    young = [Person(s["ann"].api, s["ann"].app, f"new{i}") for i in range(3)]
    for x in [*young, s["bob"]]:
        assert report(x, p["id"]).json()["stopped"] is False
    a = alarm(s, p["id"])
    assert a["people"] == 4 and not a["hidden"] and "counted" not in a and status(s, p["id"]) == "ready"
    for name in ("cat", "eve"):
        assert report(s[name], p["id"]).json()["stopped"] is False
    assert report(s["dan"], p["id"]).json()["stopped"] is True  # the fourth account over a week old
    assert s["boss"].post(f"/alarms/{p['id']}", {"decision": "false_alarm"}).status_code == 200


def test_a_file_that_runs_nothing_cant_ring(s):
    p = post(s, s["ann"])
    assert report(s["bob"], p["id"]).status_code == 422 and alarm(s, p["id"]) is None


def test_one_person_cant_flood_the_alarm(s, monkeypatch):
    from smartcloud.communities import alarms
    monkeypatch.setattr(alarms, "A_DAY", 1)
    x = Person(s["ann"].api, s["ann"].app, "flood")
    p = page(s, s["ann"])
    assert report(x, p["id"]).status_code == 200
    assert report(x, p["id"]).status_code == 429


def test_erasing_an_account_takes_its_alarms_and_reports_with_it(s):
    from smartcloud.communities import erase
    x, y = (Person(s["ann"].api, s["ann"].app, n) for n in ("xan", "yul"))
    p = page(s, s["ann"])
    report(x, p["id"])
    report(x)
    erase.everything(x.uid)
    db = s["be"].db
    assert not db.collection("alarms").document(f"preview_{x.uid}").get().exists
    assert db.collection("alarms").document(p["id"]).get().to_dict()["by"] == []
    assert report(y, p["id"]).json()["stopped"] is False
