"""The picture check, the same file posted again, and what happens when nobody decides in 12 hours. Google's answer is made
up here (pictures._ask); everything else is real, against the Firebase emulators."""

import hashlib
import io
from datetime import datetime, timedelta, timezone

import pytest
from PIL import Image

from smartcloud.admin import overdue
from smartcloud.communities import audit, config, legal, pictures, takedown
from test_admin import Person, _make_staff, env, pytestmark  # noqa: F401
from test_safety import home_of, post, status, waiting

NOW = lambda: datetime.now(timezone.utc)  # noqa: E731


def picture(colour) -> bytes:
    b = io.BytesIO()
    Image.new("RGB", (900, 600), colour).save(b, "PNG")
    return b.getvalue()


@pytest.fixture(scope="module")
def s(env):  # noqa: F811
    api, app, be = env
    s = {n: Person(api, app, n) for n in ("boss", "mod", "ann", "bob", "cat")}
    _make_staff(be, s["boss"], "admin")
    _make_staff(be, s["mod"], "moderator")
    for n in ("ann", "bob", "cat"):
        be.db.collection("users").document(s[n].uid).set({"created_at": NOW() - timedelta(days=90), "strikes": 0, "name": n.title()})
    s["be"] = be
    r = s["boss"].put("/settings", {"switches": {"picture_check": True}, "reason": "test"})
    assert r.status_code == 200, r.text
    config.invalidate()
    yield s
    s["boss"].put("/settings", {"switches": {"picture_check": False}, "reason": "test"})
    config.invalidate()


@pytest.fixture(autouse=True)
def google(monkeypatch):
    """Red pictures are "nude", everything else is fine. sent: how many pictures each call held."""
    sent = []

    def ask(pics):
        sent.append(len(pics))
        out = []
        for p in pics:
            r, g, b = Image.open(io.BytesIO(p)).convert("RGB").resize((1, 1)).getpixel((0, 0))
            out.append({"safeSearchAnnotation": {"adult": "VERY_LIKELY" if r > 200 and g < 60 and b < 60 else "UNLIKELY", "racy": "VERY_LIKELY"}})
        return out
    monkeypatch.setattr(pictures, "_ask", ask)
    return sent


def doc(s, col, i):
    return s["be"].db.collection(col).document(i).get().to_dict()


def test_a_flagged_picture_waits_and_the_rest_goes_up(s, google):
    assert post(s, s["ann"], picture("blue"), "image/png")["status"] == "ready"
    assert google == [1]
    assert post(s, s["ann"])["status"] == "ready" and google == [1]  # plain text: nothing is sent
    bad = post(s, s["ann"], picture("red"), "image/png")
    assert bad["status"] == "waiting"
    row = waiting(s)[bad["id"]]
    assert row["reason"] == "flagged" and row["due_at"] > row["since"]
    r = s["mod"].post(f"/waiting-files/{bad['id']}", {"decision": "post"})
    assert r.status_code == 200 and status(s, bad["id"]) == "ready"


def test_pictures_inside_a_web_page_and_a_pdf(s):
    import base64
    page = b'<p>Hi</p><img src="data:image/png;base64,' + base64.b64encode(picture("red")) + b'">'
    assert post(s, s["ann"], page, "text/html")["status"] == "waiting"
    b = io.BytesIO()
    Image.new("RGB", (400, 400), "white").save(b, "PDF", save_all=True, append_images=[Image.new("RGB", (400, 400), "red")])
    assert post(s, s["ann"], b.getvalue(), "application/pdf")["status"] == "waiting"


def test_when_google_doesnt_answer_it_waits_with_no_clock(s, monkeypatch):
    monkeypatch.setattr(pictures, "_ask", lambda pics: 1 / 0)
    p = post(s, s["ann"], picture("navy"), "image/png")
    row = waiting(s)[p["id"]]
    assert row["reason"] == "not_checked" and row["due_at"] is None
    overdue.run(NOW() + timedelta(days=2))
    assert status(s, p["id"]) == "waiting"


def test_nobody_decides_for_12_hours(s):
    p = post(s, s["bob"], picture("#ff0101"), "image/png")
    overdue.run(NOW() + timedelta(hours=11))
    assert status(s, p["id"]) == "waiting"
    overdue.run(NOW() + timedelta(hours=12))
    assert status(s, p["id"]) == "removed"
    assert doc(s, "users", s["bob"].uid)["strikes"] == 0
    assert doc(s, "publications", p["id"])["removed_by"] == "scheduler"
    # Put back: it waits again, with 12 new hours, and the file isn't barred any more.
    s["be"].db.collection("publications").document(p["id"]).update({"waiting_since": NOW() - timedelta(hours=20)})
    assert s["mod"].post("/moderation", {"target": "publication", "id": p["id"], "action": "restore", "reason_code": "other"}).status_code == 200
    assert status(s, p["id"]) == "waiting"
    overdue.run(NOW())
    assert status(s, p["id"]) == "waiting"
    assert not pictures.blocked(s["be"].db, doc(s, "publications", p["id"]))


def test_copies_go_too_and_the_file_cant_come_back(s):
    data = picture("green")
    one, two, three = (post(s, s[n], data, "image/png")["id"] for n in ("ann", "bob", "cat"))
    r = s["mod"].post("/moderation", {"target": "publication", "id": one, "action": "remove", "reason_code": "intimate", "strike": True})
    assert r.status_code == 200, r.text
    assert [status(s, i) for i in (one, two, three)] == ["removed"] * 3
    assert doc(s, "users", s["ann"].uid)["strikes"] == 1 and doc(s, "users", s["cat"].uid)["strikes"] == 0
    again = post(s, s["cat"], data, "image/png")
    assert again["status"] == "waiting" and waiting(s)[again["id"]]["reason"] == "flagged"


def test_a_copyright_takedown_leaves_copies_alone(s):
    data = picture("yellow")
    one, two = (post(s, s[n], data, "image/png")["id"] for n in ("ann", "bob"))
    s["mod"].post("/moderation", {"target": "publication", "id": one, "action": "remove", "reason_code": "copyright"})
    assert status(s, one) == "removed" and status(s, two) == "ready"


def ask(s, pid, kind="intimate"):
    said = {"kind": kind, "link": f"https://example.test/p/{pid}", "about": "It", "name": "Ana Diaz", "email": "a@example.test",
            "signature": "Ana Diaz", "faith": "yes"}
    assert not takedown._wrong(said)
    return takedown._save(said)


def test_a_removal_request_is_decided_and_recorded(s):
    """It used to take the post down and then fail before writing it in Record."""
    for decision, after in (("removed", "removed"), ("refused", "ready")):
        pid = post(s, s["ann"], picture("purple" if decision == "removed" else "orange"), "image/png")["id"]
        number = ask(s, pid)
        r = s["mod"].post(f"/removal-requests/{number}", {"decision": decision, "note": "Looked at it"})
        assert r.status_code == 200, r.text
        assert status(s, pid) == after
        assert any(e["action"] == f"request.{decision}" and e["target_id"] == number for e in s["boss"].get("/audit").json()["items"])
        if decision == "refused":  # staff kept it: the next request doesn't take it down by itself
            ask(s, pid)
            overdue.run(NOW() + timedelta(hours=13))
            assert status(s, pid) == "ready"


def test_requests_nobody_answers(s):
    mine, child, copied = (post(s, s["ann"], picture(c), "image/png")["id"] for c in ("teal", "olive", "gray"))
    a, b, c = ask(s, mine), ask(s, child, "child"), takedown._save({"kind": "copyright", "link": f"/p/{copied}", "about": "x"})
    overdue.run(NOW() + timedelta(hours=11))
    assert status(s, mine) == "ready"
    overdue.run(NOW() + timedelta(hours=12))
    assert status(s, mine) == "removed" and doc(s, "removal_requests", a)["status"] == "removed"
    assert status(s, child) == "hidden" and doc(s, "removal_requests", b)["status"] == "open"  # a person has to look
    assert status(s, copied) == "ready" and doc(s, "removal_requests", c)["status"] == "open"


def test_reports_nobody_answers(s):
    pid = post(s, s["ann"], picture("pink"), "image/png")["id"]
    kid = post(s, s["ann"], picture("brown"), "image/png")["id"]
    spam = post(s, s["ann"], picture("cyan"), "image/png")["id"]
    for i, reason in ((pid, "intimate"), (kid, "minor"), (spam, "spam")):
        assert s["cat"].c("POST", "/reports", {"target": "publication", "id": i, "reason": reason}).status_code == 201
    overdue.run(NOW() + timedelta(hours=12))
    assert status(s, pid) == "removed" and status(s, kid) == "hidden" and status(s, spam) == "ready"
    open_ = {r["id"] for r in s["mod"].get("/reports").json()["items"]}
    assert kid in open_ and spam in open_ and pid not in open_



def test_covers_and_profile_photos(s):
    p = s["bob"]
    pid = post(s, p, picture("white"), "image/png")["id"]
    client = p.app
    h = {**p.h(), "Content-Type": "image/png"}
    assert client.put(f"/v1/c/publications/{pid}/cover", content=picture("black"), headers=h).status_code == 200
    assert status(s, pid) == "ready"
    assert client.put(f"/v1/c/publications/{pid}/cover", content=picture("red"), headers=h).status_code == 200
    assert status(s, pid) == "hidden"
    assert client.put("/v1/c/me/photo", content=picture("red"), headers=h).status_code == 200
    assert doc(s, "users", p.uid)["photo_hidden"] == "reports"
    rows = {(r["target"], r["id"]): r for r in s["mod"].get("/reports").json()["items"]}
    assert rows[("publication", pid)]["reasons"] == {"flagged": 1} and rows[("photo", p.uid)]["urgent"]
    overdue.run(NOW() + timedelta(hours=12))
    assert status(s, pid) == "removed" and not doc(s, "users", p.uid).get("photo_at")


def test_switched_off_nothing_is_sent(s, google):
    s["boss"].put("/settings", {"switches": {"picture_check": False}, "reason": "test"})
    config.invalidate()
    try:
        assert post(s, s["ann"], picture("#fe0000"), "image/png")["status"] == "ready" and not google
    finally:
        s["boss"].put("/settings", {"switches": {"picture_check": True}, "reason": "test"})
        config.invalidate()


def test_the_new_policy_replaces_only_an_unchanged_old_one(monkeypatch):
    monkeypatch.setattr(legal, "EARLIER", {hashlib.sha256(b"old words").hexdigest()})
    got = config._merge(config.DEFAULTS["legal"], {"privacy": "old words", "terms": "my own words", "company": "Tide Labs"})
    assert got["privacy"] == legal.PRIVACY and got["terms"] == "my own words" and got["company"] == "Tide Labs"
    assert "not anonymous" in legal.PRIVACY and "Google Analytics" in legal.PRIVACY


def test_spread_keeps_the_first_and_the_last():
    assert pictures.spread(list(range(100)))[0] == 0 and pictures.spread(list(range(100)))[-1] == 99
    assert len(pictures.spread(list(range(100)))) == pictures.MOST
