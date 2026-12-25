"""Version 15 (Bru, 25 Dec): the Community page, community names while they are typed, the hashtags a person follows, and what a
post is (#CodePin, #Article). Same Firebase emulators as test_communities.py; skipped without them."""

import os
from datetime import timedelta

import pytest

from test_anyone_posts import PAGE, post
from test_communities import Account, env  # noqa: F401 - env is the shared fixture

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")
SEVEN = ["Technology", "#Code", "recipes", "exams", "science", "poems", "CodePin"]


@pytest.fixture()
def w(env):  # noqa: F811
    client, be, _ = env
    w = {n: Account(client, "c15" + n, old=True) for n in ("me", "ann", "ben", "cara", "dev")}
    for n, a in w.items():
        assert a.put("/me/profile", {"name": n.title() + " Rao", "username": f"{n}_{a.uid[:7].lower()}"}).status_code == 200
        a.at = f"{n}_{a.uid[:7].lower()}"
    w["be"] = be
    return w


def _moved(w, col, doc, **ago):
    from smartcloud.communities.api import _now
    w["be"].db.collection(col).document(doc).update({"created_at": _now() - timedelta(**ago)})


def test_who_joined_me_one_by_name_and_many_as_a_number(w):
    me = w["me"]
    assert me.get("/me/circle").json() == {"news": [], "people": []}
    made = me.post("/communities", {"name": f"Greenfield {me.uid[:6]}", "kind": "school", "rights_confirmed": True}).json()["community"]
    assert w["ann"].put(f"/people/{me.at}/follow").status_code == 200
    line = next(x for x in me.get("/me/inbox?every=true").json()["items"] if x["kind"] == "new_follower")
    assert line["who"] == {"username": w["ann"].at, "name": "Ann Rao"} and "by" not in line  # Activity names a single one too
    for n in ("ben", "cara"):
        assert w[n].put(f"/communities/{made['id']}/follow").status_code == 200
    got = me.get("/me/circle?tz=330").json()["news"]
    assert len(got) == 2
    alone = next(x for x in got if x["count"] == 1)
    many = next(x for x in got if x["count"] == 2)
    assert alone["person"] == {"username": w["ann"].at, "name": "Ann Rao"} and alone["community"] is None and alone["when"] == "today"
    assert many["person"] is None and many["community"] == {"id": made["id"], "name": made["name"]} and "Ben" not in str(many)
    # Older than yesterday, older than a week, and somebody blocked.
    _moved(w, "people_follows", f"{w['ann'].uid}_{me.uid}", days=3)
    assert next(x for x in me.get("/me/circle").json()["news"] if not x["community"])["when"] == "week"
    _moved(w, "people_follows", f"{w['ann'].uid}_{me.uid}", days=8)
    assert [x["count"] for x in me.get("/me/circle").json()["news"]] == [2]
    assert me.put(f"/people/{w['ben'].at}/block").status_code == 200
    from smartcloud.communities import blocks
    blocks._kept.clear()
    got = me.get("/me/circle").json()["news"]
    assert [x["count"] for x in got] == [1] and got[0]["person"]["name"] == "Cara Rao"


def test_people_who_post_about_the_same(w):
    me = w["me"]
    f = lambda t: (f"{t}.txt", "text/plain", b"A few words")  # noqa: E731
    post(me, f("Mine"), hashtags=["sundials", "knots"])
    post(w["ann"], f("One"), hashtags=["sundials"])
    newest, _ = post(w["ann"], f("Two"), hashtags=["sundials", "knots"])
    post(w["ben"], f("Three"), hashtags=["knots"])
    post(w["cara"], f("Four"), hashtags=["origami"])
    post(w["dev"], f("Five"), hashtags=["knots"])
    assert me.put(f"/people/{w['dev'].at}/follow").status_code == 200  # already subscribed to
    got = me.get("/me/circle").json()["people"]
    assert [p["name"] for p in got] == ["Ann Rao", "Ben Rao"] and got[0]["hashtags"] == ["sundials", "knots"] and got[0]["post"]["id"] == newest
    assert w["cara"].get("/me/circle").json()["people"] == []
    # Two people who both post code pins have nothing in common by that alone.
    a, b = Account(me.client, "c15pin1", old=True), Account(me.client, "c15pin2", old=True)
    for n, x in enumerate((a, b)):
        x.put("/me/profile", {"name": "Pin", "username": f"pin{n}_{x.uid[:7].lower()}"})
    pid, _ = post(a, ("a.html", "text/html", PAGE), hashtags=["sudoku"])
    post(b, ("b.html", "text/html", PAGE), hashtags=["chess"])
    assert a.get("/me/circle").json()["people"] == []


def test_what_a_post_is_comes_by_itself(w):
    me = w["me"]
    _, r = post(me, ("invite.html", "text/html", PAGE), hashtags=["birthdays", "code pin", "article"])
    assert r.json()["publication"]["hashtags"] == ["birthdays", "code pin"]
    seven = ["sundials", "knots", "birthdays", "recipes", "exams", "science", "poems"]
    _, r = post(me, ("words.txt", "text/plain", b"Some words"), ("page.html", "text/html", PAGE), hashtags=seven)
    assert r.json()["publication"]["hashtags"] == [*seven, "code pin"]  # beside the seven
    _, r = post(me, ("plain.txt", "text/plain", b"Some words"), hashtags=["#CodePin", "knots"])
    assert r.json()["publication"]["hashtags"] == ["knots"]
    a = me.post("/me/publications", {"kind": "text", "title": "On knots", "text": "Knots hold.\n\nMostly.", "hashtags": ["knots"], "rights_confirmed": True}).json()["publication"]
    a = me.post(f"/publications/{a['id']}/publish").json()["publication"]
    assert a["hashtags"] == ["knots", "article"]
    assert a["id"] in [p["id"] for p in me.get("/posts?keywords=article").json()["items"]]
    # Followed and found like any hashtag, but not a subject of mine.
    assert "Kinds of post" in [g["kind"] for g in me.get("/hashtags?active=true").json()["groups"]]
    assert not {"code pin", "article"} & {t["tag"] for t in me.get("/me/numbers").json()["hashtags"]}
    assert not {"code pin", "article"} & {t["tag"] for t in me.get(f"/people/{me.at}").json()["work"]["hashtags"]}


def test_older_posts_get_what_they_are(w):
    from smartcloud.communities import reindex
    db = w["be"].db
    pid, _ = post(w["me"], ("invite.html", "text/html", PAGE), hashtags=["birthdays"])
    db.collection("publications").document(pid).update({"hashtags": ["birthdays", "articles"], "keywords": ["birthdays", "articles"]})
    assert reindex.run()["renamed"] >= 1
    p = db.collection("publications").document(pid).get().to_dict()
    assert "code pin" in p["hashtags"] and "articles" not in p["hashtags"] and "code pin" in p["keywords"]
    # A community from before names were held keeps others from taking its name.
    db.collection("communities").document("old15").set({"name": "Old Mill Readers", "name_lc": "old mill readers", "status": "active", "owner_uid": "x", "handle": "oldmill"})
    reindex.run()
    assert w["me"].get("/community-names?name=OLD-MILL readers!").json()["state"] == "taken"


def test_a_name_is_checked_while_it_is_typed(w):
    me, tail = w["me"], w["me"].uid[:6].lower()
    ask = lambda n: me.get("/community-names", params={"name": n}).json()  # noqa: E731
    name = f"River Bend {tail}"
    assert ask(name)["state"] == "free" and ask("a")["state"] == "bad"
    assert w["ann"].post("/communities", {"name": name, "kind": "club", "rights_confirmed": True}).status_code == 201
    me.patch("/me/profile", {"bio": "", "place": "Pune, India"}) if hasattr(me, "patch") else me.post("/me/profile", {"bio": "", "place": "Pune, India"})
    got = ask(f"  river-bend  {tail.upper()} ")
    assert got["state"] == "taken" and got["try"].endswith("Pune") and ask(got["try"])["state"] == "free"
    assert me.post("/communities", {"name": f"RIVER BEND {tail}", "kind": "club", "rights_confirmed": True}).status_code == 409
    db = w["be"].db
    held = next(s for s in db.collection("communities").where("name", "==", name).stream())
    held.reference.update({"verified": True})
    assert ask(f"River Bendd {tail}")["state"] == "near"
    held.reference.update({"verified": False})


def test_the_hashtags_i_follow_are_kept_and_never_fewer_than_seven(w):
    me = w["me"]
    assert me.get("/me/profile").json()["home_hashtags"] == []
    assert me.put("/me/home-hashtags", {"hashtags": SEVEN[:6]}).status_code == 422
    assert me.put("/me/home-hashtags", {"hashtags": [*SEVEN[:6], "tech"]}).status_code == 422  # #Tech is #Technology
    assert me.put("/me/home-hashtags", {"hashtags": SEVEN}).json()["hashtags"] == ["technology", "code", "recipes", "exams", "science", "poems", "code pin"]
    assert len(me.get("/me/profile").json()["home_hashtags"]) == 7
    assert me.put("/me/home-hashtags", {"hashtags": [f"word {a}{b}" for a in "abcde" for b in "vwxyz"]}).json()["hashtags"][-1] == "word ez"[:0] + "word ev"
    assert "home_hashtags" not in w["ann"].get(f"/people/{me.at}").text  # nobody else sees them


def test_the_week_before_is_counted(w):
    from smartcloud.communities import tagstore
    from smartcloud.communities.api import _now
    db = w["be"].db
    pids = [post(w["me"], (f"P{i}.txt", "text/plain", b"Words"), hashtags=["weekly knots"])[0] for i in range(3)]
    for pid in pids[:2]:
        db.collection("publications").document(pid).update({"published_at": _now() - timedelta(days=9)})
    x = tagstore._add_up(db)["tags"]["weekly knots"]
    assert x["before"] == 2 and sum(x["week"]) == 1
