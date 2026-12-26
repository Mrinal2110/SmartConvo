"""What US law and the app stores ask for (Bru, 25 Dec): 18 and over, agreeing before anything opens, blocking, reports on
people and comments, sexual pictures gone within 48 hours, requests from people without an account, and an account deleted
completely. The same emulators as test_communities.py; here nobody has agreed yet."""

import json
import os
from datetime import datetime, timedelta, timezone

import pytest

from smartcloud.communities import agree, api, blocks, config, erase, legal, takedown
from test_communities import Account, env  # noqa: F401 - env is the shared fixture

emulated = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")


def test_the_texts_have_no_blank_once_the_owner_filled_them_in(monkeypatch):
    said = {"company": "Tide Labs LLC", "contact_email": "help@example.test", "law_state": "Texas", "effective": "January 5, 2027"}
    real = config.get
    monkeypatch.setattr(config, "get", lambda name, db=None: {**real(name, db), **said} if name == "legal" else real(name, db))
    for text in (legal.PRIVACY, legal.TERMS, takedown.DELETE_TEXT, takedown.CHILD_TEXT):
        got = legal.words(text, "https://example.test")
        assert "{" not in got and "[" not in got
    assert "sexual content of any kind" in legal.TERMS and "win money or prizes" in legal.TERMS and "copy on their phone" in legal.TERMS
    assert "18 and over" in legal.PRIVACY and "January 5, 2027" in legal.words(legal.PRIVACY)


def test_what_a_request_must_say():
    said = {"kind": "intimate", "link": "https://example.test/p/abcdefgh", "about": "The second picture", "name": "Ana Diaz",
            "email": "ana@example.test", "signature": "Ana Diaz", "faith": "yes"}
    assert takedown._wrong(said) == ""
    for k in said:
        assert takedown._wrong({**said, k: ""}), k
    assert "copyright" in takedown._wrong({**said, "kind": "copyright"})
    assert not takedown._wrong({**said, "kind": "copyright", "work": "My atlas", "address": "1 Main St", "phone": "555 0100", "owner": "yes"})


@pytest.fixture(scope="module")
def w(env):  # noqa: F811
    client, be, _ = env
    agree._known.clear()
    people = {n: Account(client, n, old=n != "fresh") for n in ("ann", "ben", "cat", "fresh", "mod")}
    db = be.db
    for n, p in people.items():
        assert p.put("/me/agree", {"adult": True, "terms": True}).json()["agreed"] is True
        assert p.put("/me/profile", {"name": f"{n.title()} Rivera", "username": f"{n}_rivera"}).status_code == 200
        assert p.put("/me/details", {"first_name": n.title(), "last_name": "Rivera", "country": "United States"}).status_code == 200
    db.collection("staff").document(people["mod"].uid).set({"role": "admin", "active": True})
    return {**people, "client": client, "be": be}


def _post(p, title="Tides") -> str:
    r = p.post("/me/publications", {"title": title, "kind": "text", "text": f"{title}: it rained all night.", "rights_confirmed": True})
    pid = r.json()["publication"]["id"]
    assert p.post(f"/publications/{pid}/publish").status_code == 200
    return pid


def _comment(p, pid, text) -> str:
    r = p.post(f"/publications/{pid}/discussions", {"passage": "b1", "quote": "", "label": "", "text": text})
    assert r.status_code in (200, 201), r.text
    return r.json()["discussion"]["id"]


def _doc(w, col, i):
    return w["be"].db.collection(col).document(i).get().to_dict()


# ---------------------------------------------------------------- 18 and over, and agreeing

@emulated
def test_nothing_opens_before_the_age_and_the_terms(w):
    new = Account(w["client"], "new")
    for r in (new.get("/posts"), new.get("/me/profile"), new.put("/me/details", {"first_name": "New"}), new.get("/feed")):
        assert r.status_code == 403 and r.json()["detail"]["code"] == "agree_first"
    assert new.get("/me/agree").json()["agreed"] is False and new.get("/app/look").status_code == 200
    assert new.put("/me/agree", {"adult": True}).status_code == 422  # the box was left empty
    assert new.put("/me/agree", {"adult": True, "terms": True}).json()["agreed"] is True
    assert new.get("/posts").status_code == 200
    kept = _doc(w, "users", new.uid)["agreement"]
    assert set(kept) == {"at", "adult_at", "terms", "privacy"}  # never a birth date
    assert "18 or over" in _doc(w, "legal_versions", kept["terms"])["text"]


@emulated
def test_somebody_under_18_can_only_leave(w):
    kid = Account(w["client"], "kid")
    assert kid.put("/me/agree", {"adult": False}).json() == {"agreed": False, "under_age": True, "at": None}
    assert kid.put("/me/agree", {"adult": True, "terms": True}).json()["agreed"] is False  # another date doesn't help
    assert kid.get("/posts").status_code == 403
    assert kid.delete("/me").status_code == 200 and _doc(w, "users", kid.uid) is None


@emulated
def test_what_was_asked_before_goes_when_an_old_account_agrees(w):
    old = Account(w["client"], "before", old=True)
    ref = w["be"].db.collection("users").document(old.uid)
    ref.set({"show_place": True, "registration": {"first_name": "Bo", "mobile": "+15550100", "state": "Texas", "city": "Waco"}}, merge=True)
    old.put("/me/agree", {"adult": True, "terms": True})
    d = ref.get().to_dict()
    assert "show_place" not in d and d["registration"] == {"first_name": "Bo"}


# ---------------------------------------------------------------- blocking

@emulated
def test_blocking_works_both_ways_and_can_be_undone(w):
    ann, ben = w["ann"], w["ben"]
    mine, theirs = _post(ann, "Harbor"), _post(ben, "Lighthouse")
    on_mine = _comment(w["cat"], mine, "Nice one")
    said = _comment(ben, mine, "I was there")
    assert ann.put("/people/ben_rivera/follow").status_code == 200
    assert [x["username"] for x in ann.get("/me/blocks/find", params={"q": "ben r"}).json()["items"]] == ["ben_rivera"]
    assert ann.get("/me/blocks/find", params={"q": "@Ben_"}).json()["items"][0]["name"] == "Ben Rivera"
    assert ann.put("/people/ben_rivera/block").json()["items"] == [{"username": "ben_rivera", "name": "Ben Rivera"}]
    try:
        for me, their_post, their_name in ((ann, theirs, "ben_rivera"), (ben, mine, "ann_rivera")):
            assert their_post not in [p["id"] for p in me.get("/posts").json()["items"]]
            for path in (f"/publications/{their_post}", f"/publications/{their_post}/download", f"/publications/{their_post}/discussions",
                         f"/people/{their_name}", f"/people/{their_name}/publications"):
                assert me.get(path).status_code == 404, path
            assert me.put(f"/people/{their_name}/follow").status_code == 404
            assert me.put(f"/publications/{their_post}/save?file=0").status_code == 404
        shown = [d["id"] for d in ann.get(f"/publications/{mine}/discussions").json()["items"]]
        assert on_mine in shown and said not in shown
        assert said in [d["id"] for d in w["cat"].get(f"/publications/{mine}/discussions").json()["items"]]  # only between the two
        assert ann.get("/me/people").json()["following"] == [] and ben.get("/me/blocks").json()["items"] == []
    finally:
        assert ann.delete("/people/ben_rivera/block").json()["items"] == []
    assert ann.get(f"/publications/{theirs}").status_code == 200


# ---------------------------------------------------------------- reports

@emulated
def test_a_sexual_picture_is_hidden_at_once_and_staff_are_told(w):
    ann, cat, mod = w["ann"], w["cat"], w["mod"]
    pid = _post(ann, "Sunset")
    assert w["fresh"].post("/reports", {"target": "publication", "id": pid, "reason": "intimate"}).status_code == 201
    assert _doc(w, "publications", pid)["status"] == "ready"  # an account made today can't take a post down by itself
    assert cat.post("/reports", {"target": "publication", "id": pid, "reason": "intimate"}).status_code == 201
    assert _doc(w, "publications", pid)["status"] == "hidden" and cat.get(f"/publications/{pid}").status_code == 404
    assert "staff_urgent" in [i["kind"] for i in mod.get("/me/inbox?every=true").json()["items"]]
    rows = [r.to_dict() for r in w["be"].db.collection("reports").stream() if r.to_dict()["target_id"] == pid]
    assert all(timedelta(hours=11) < r["due_at"] - datetime.now(timezone.utc) <= timedelta(hours=12) for r in rows)
    # Staff keep it: it is back, and the next such report waits for staff instead of hiding it again.
    api.apply_moderation("staff", "admin", api.ModerateIn(target="publication", id=pid, action="dismiss"), "test")
    assert _doc(w, "publications", pid)["status"] == "ready"
    assert w["ben"].post("/reports", {"target": "publication", "id": pid, "reason": "minor"}).status_code == 201
    assert _doc(w, "publications", pid)["status"] == "ready"
    api.apply_moderation("staff", "admin", api.ModerateIn(target="publication", id=pid, action="dismiss"), "test")  # Ben sees Ann again


@emulated
def test_a_comment_and_a_person_can_be_reported(w):
    ann, ben, cat = w["ann"], w["ben"], w["cat"]
    pid = _post(ann, "Ferry")
    did = _comment(ben, pid, "Something nasty")
    assert cat.post("/reports", {"target": "comment", "id": did, "reason": "intimate"}).status_code == 201
    count = lambda: _doc(w, "publications", pid)["discussions"]  # noqa: E731
    assert _doc(w, "discussions", did)["status"] == "hidden" and count() == 0
    act = lambda **k: api.apply_moderation("staff", "admin", api.ModerateIn(**k), "test")  # noqa: E731
    assert act(target="comment", id=did, action="dismiss")["status"] == "visible" and count() == 1
    assert act(target="comment", id=did, action="remove", strike=True)["status"] == "removed" and count() == 0
    assert act(target="comment", id=did, action="restore")["status"] == "visible" and count() == 1
    before = _doc(w, "users", ben.uid).get("strikes", 0)
    assert cat.post("/reports", {"target": "person", "id": "ben_rivera", "reason": "underage"}).json()["away"] is True
    assert cat.get("/people/ben_rivera").status_code == 404
    assert cat.post("/reports", {"target": "person", "id": "cat_rivera", "reason": "spam"}).status_code == 404  # not oneself
    assert act(target="person", id=ben.uid, action="remove", strike=False) == {"ok": True, "status": "strike", "reports_closed": 1}
    assert _doc(w, "users", ben.uid)["strikes"] == before + 1 and cat.get("/people/ben_rivera").status_code == 200


@emulated
def test_whoever_reports_somebody_stops_seeing_them_until_staff_decide(w):
    ann, ben, cat = w["ann"], w["ben"], w["cat"]
    db = w["be"].db
    mine, one, two = _post(cat, "Pier"), _post(ben, "Reef"), _post(ben, "Shoal")
    said = _comment(ben, mine, "Look at this")
    assert cat.put("/people/ben_rivera/follow").status_code == 200
    act = lambda **k: api.apply_moderation("staff", "admin", api.ModerateIn(**k), "test")  # noqa: E731

    def sees(me, on) -> None:
        for path in (f"/publications/{one}", f"/publications/{two}", f"/publications/{two}/download", "/people/ben_rivera", "/people/ben_rivera/publications"):
            assert me.get(path).status_code == (200 if on else 404), path
        listed = {"/posts": two, "/me/subs": "ben_rivera", "/me/people": "ben_rivera", "/people?q=ben_r": "ben_rivera",
                  "/discover": two, f"/publications/{mine}/discussions": said}
        for path, what in listed.items():
            assert (f'"{what}"' in me.get(path).text) is on, path

    sees(cat, True)
    try:
        sent = cat.post("/reports", {"target": "publication", "id": one, "reason": "abuse"}).json()
        assert sent == {"ok": True, "away": True, "username": "ben_rivera"}
        sees(cat, False)
        assert ann.get(f"/publications/{one}").status_code == 200  # nobody else's view changes
        assert ben.get(f"/publications/{mine}").status_code == 200 and ben.get("/people/cat_rivera").status_code == 200  # and Ben isn't told
        assert cat.get("/me/blocks").json()["items"] == [] and ben.get("/me/blocks").json()["items"] == []
        bell = lambda: len(cat.get("/me/inbox?every=true").json()["items"])  # noqa: E731
        before = bell()
        _comment(ben, mine, "Are you there?")
        assert bell() == before
        # A second report about Ben: he stays away until both are decided.
        assert cat.post("/reports", {"target": "person", "id": "ben_rivera", "reason": "spam"}).json()["away"] is True
        assert act(target="publication", id=one, action="dismiss")["reports_closed"] == 1
        sees(cat, False)
        act(target="person", id=ben.uid, action="dismiss")
        sees(cat, True)
        # Decided already: reporting it again hides nobody.
        assert cat.post("/reports", {"target": "publication", "id": one, "reason": "abuse"}).json()["away"] is False
        sees(cat, True)
        # Upheld: the post is gone, Ben is back.
        assert cat.post("/reports", {"target": "publication", "id": two, "reason": "abuse"}).json()["away"] is True
        act(target="publication", id=two, action="remove")
        assert cat.get(f"/publications/{two}").status_code == 404 and cat.get(f"/publications/{one}").status_code == 200
        # What was reported is deleted before staff looked: the report can still be closed, and Ben comes back.
        extra = _comment(ben, mine, "And this")
        assert cat.post("/reports", {"target": "comment", "id": extra, "reason": "abuse"}).json()["username"] == "ben_rivera"
        db.collection("discussions").document(extra).delete()
        assert cat.get("/people/ben_rivera").status_code == 404
        assert act(target="comment", id=extra, action="dismiss")["reports_closed"] == 1
        assert cat.get("/people/ben_rivera").status_code == 200
    finally:
        cat.delete("/people/ben_rivera/follow")
        db.collection("blocks").document(cat.uid).delete()
        blocks._forget(cat.uid)


@emulated
def test_reporting_what_the_team_posts_hides_nothing_else(w):
    db = w["be"].db
    pid = _post(w["ann"], "Notice")
    db.collection("publications").document(pid).update({"author_uid": "folenzo-official", "personal": False})
    assert w["ben"].post("/reports", {"target": "publication", "id": pid, "reason": "other"}).json() == {"ok": True, "away": False, "username": None}
    # In a community the phone doesn't say who posted, so the answer doesn't either.
    db.collection("publications").document(pid).update({"author_uid": w["ann"].uid})
    try:
        assert w["cat"].post("/reports", {"target": "publication", "id": pid, "reason": "other"}).json() == {"ok": True, "away": True, "username": None}
    finally:
        api.apply_moderation("staff", "admin", api.ModerateIn(target="publication", id=pid, action="dismiss"), "test")


@emulated
def test_what_harms_a_child_is_kept_a_year_for_the_authorities(w):
    p = Account(w["client"], "leaver", old=True)
    p.put("/me/agree", {"adult": True, "terms": True})
    p.put("/me/profile", {"name": "Lee Voss", "username": "lee_voss"})
    p.put("/me/details", {"first_name": "Lee", "last_name": "Voss", "country": "United States"})
    pid, other = _post(p, "Bad"), _post(p, "Fine")
    api.apply_moderation("staff", "admin", api.ModerateIn(target="publication", id=pid, action="remove", reason="minor: seen"), "test")
    left = _doc(w, "publications", pid)["purge_after"] - datetime.now(timezone.utc)
    assert left > timedelta(days=360)
    assert p.delete("/me").status_code == 200
    assert _doc(w, "publications", pid)["evidence"] is True and _doc(w, "publications", other) is None
    from smartcloud.admin.routes import purge
    purge(datetime.now(timezone.utc) + timedelta(days=366))
    assert _doc(w, "publications", pid) is None


# ---------------------------------------------------------------- pages for people without an account

@emulated
def test_a_request_without_an_account(w):
    client, pid = w["client"], _post(w["ann"], "Pier")
    page = client.get("/remove-content")
    assert page.status_code == 200 and "form-action 'self'" in page.headers["content-security-policy"] and "<script" not in page.text
    said = {"kind": "intimate", "link": f"https://example.test/p/{pid}", "about": '<b>me</b>"', "name": "Ana Diaz",
            "email": "ana@example.test", "signature": "Ana Diaz"}
    again = client.post("/remove-content", data=said)
    assert again.status_code == 422 and "&lt;b&gt;me&lt;/b&gt;" in again.text and "<b>me" not in again.text  # what was typed is still there
    done = client.post("/remove-content", data={**said, "faith": "yes"})
    assert done.status_code == 200 and "48 hours" in done.text
    [row] = [(r.id, r.to_dict()) for r in w["be"].db.collection("removal_requests").stream()]
    number, d = row
    assert number in done.text and d["publication_id"] == pid and d["urgent"] and d["status"] == "open"
    assert _doc(w, "publications", pid)["status"] == "ready"  # a stranger's form hides nothing by itself
    takedown.close(w["be"].db, number, "removed", "It was her", "staff")
    with pytest.raises(ValueError):
        takedown.close(w["be"].db, number, "refused", "again", "staff")


@emulated
def test_the_pages_app_stores_ask_for(w):
    for path, words in (("/delete-account", "What stays"), ("/child-safety", "NCMEC"), ("/privacy", "Do Not Track"), ("/terms", "48 hours")):
        r = w["client"].get(path)
        assert r.status_code == 200 and words in r.text and "{" not in r.text.split("</style>")[1].split("<h1>")[1], path


# ---------------------------------------------------------------- deleting an account

@emulated
def test_a_deleted_account_leaves_nothing_behind(w):
    p, ann, db = Account(w["client"], "gone", old=True), w["ann"], w["be"].db
    p.put("/me/agree", {"adult": True, "terms": True})
    p.put("/me/profile", {"name": "Gail Onno", "username": "gail_onno"})
    p.put("/me/details", {"first_name": "Gail", "last_name": "Onno", "country": "United States"})
    pid, theirs = _post(p, "Mine"), _post(ann, "Hers")
    _comment(p, theirs, "Hello")
    p.put("/people/ann_rivera/follow")
    p.put(f"/publications/{theirs}/save?file=0")
    p.put("/people/ben_rivera/block")
    w["cat"].put("/people/gail_onno/block")
    p.post("/reports", {"target": "publication", "id": theirs, "reason": "spam", "detail": "look"})
    assert p.delete("/me").status_code == 200
    assert _doc(w, "publications", pid) is None and _doc(w, "handles", "gail_onno") is None
    for col in db.collections():
        for s in col.stream():
            text = json.dumps(s.to_dict(), default=str)
            if col.id not in ("counters", "requests", "outbox", "admin_audit"):  # those delete themselves
                assert p.uid not in s.id and p.uid not in text, (col.id, s.id, text[:200])
    assert any(r.to_dict().get("detail") == "look" for r in db.collection("reports").stream())  # still looked at, without a name
    assert _doc(w, "publications", theirs)["saves"] == 0 and _doc(w, "publications", theirs)["discussions"] == 0
    assert erase.everything(p.uid)["publications"] == 0  # a second time finds nothing
    assert blocks.hidden(db, w["cat"].uid) == frozenset()


def test_only_admins_and_moderators_are_rung(monkeypatch):
    """Not staff who left, and not a role that may not open reports."""
    from types import SimpleNamespace as Fake
    from smartcloud.communities import api
    staff = {"a": ("admin", True), "m": ("moderator", True), "w": ("writer", True), "gone": ("admin", False)}
    rows = [Fake(id=k, to_dict=lambda v=v: {"role": v[0], "active": v[1]}) for k, v in staff.items()]
    found = Fake(limit=lambda n: Fake(stream=lambda: iter(rows)))
    rung = []
    monkeypatch.setattr(api, "alert", lambda batch, db, uids, *rest: rung.extend(uids))
    monkeypatch.setattr(api, "drain_outbox", lambda limit: None)
    api.tell_staff(Fake(collection=lambda name: found, batch=lambda: Fake(commit=lambda: None)), "report_1")
    assert rung == ["a", "m"]


# ------------------------------------------------------------------ friends in India (Bru, 25 Dec)

@emulated
def test_somebody_in_india_with_one_name_in_hindi_joins_and_is_found(w):
    p = Account(w["client"], "priya")
    p.put("/me/agree", {"adult": True, "terms": True})
    assert p.put("/me/profile", {"name": "\u092a\u094d\u0930\u093f\u092f\u093e", "username": "priya_in"}).status_code == 200
    r = p.put("/me/details", {"first_name": "\u092a\u094d\u0930\u093f\u092f\u093e", "last_name": "", "country": "India"})
    assert r.status_code == 200 and r.json()["complete"] is True and r.json()["country"] == "India"
    assert p.put("/me/details", {"country": "Atlantis"}).status_code == 422
    found = w["ann"].get("/me/blocks/find?q=\u092a\u094d\u0930").json()["items"]
    assert found == [{"username": "priya_in", "name": "\u092a\u094d\u0930\u093f\u092f\u093e"}]


@emulated
def test_a_complaint_from_india_about_a_nude_picture_has_two_hours(w):
    db = w["be"].db
    hours = {}
    for name, country in (("ben", "United States"), ("cat", "India")):
        assert w[name].put("/me/details", {"country": country}).status_code == 200
        assert w[name].post("/reports", {"target": "person", "id": "ann_rivera", "reason": "intimate"}).status_code == 201
        r = next(x.to_dict() for x in db.collection("reports").where("reporter_uid", "==", w[name].uid).stream() if x.to_dict()["target"] == "person" and x.to_dict()["reason"] == "intimate")
        hours[country] = round((r["due_at"] - r["created_at"]).total_seconds() / 3600)
    assert hours == {"United States": 12, "India": 2}
