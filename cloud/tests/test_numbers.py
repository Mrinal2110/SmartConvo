"""Seen by, and what brought each subscriber (Master, 24 Dec). Same Firebase emulators as test_communities.py; skipped
without them."""

import hashlib
import os
from datetime import timedelta

import pytest

from test_communities import Account, env  # noqa: F401 - env is the shared fixture

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")


def _post(w, who, text, tags):
    data = text.encode()
    r = who.post("/me/publications", {"kind": "file", "mime": "text/plain", "size": len(data), "file_name": text.split(".")[0] + ".txt",
                                      "sha256": hashlib.sha256(data).hexdigest(), "hashtags": tags, "rights_confirmed": True})
    assert r.status_code == 201, r.text
    p = r.json()["publication"]
    w["be"].write_blob(f"communities/{p['community_id']}/publications/{p['id']}/original", data, "text/plain")
    assert who.post(f"/publications/{p['id']}/publish").status_code == 200
    w["be"].db.collection("publications").document(p["id"]).update({"hashtags": tags})
    return p["id"]


@pytest.fixture()
def w(env):  # noqa: F811
    client, be, _ = env
    w = {n: Account(client, n, old=True) for n in ("maker", "ann", "ben", "new")}
    w["be"], w["client"] = be, client
    w["at"] = "maker_" + w["maker"].uid[:6].lower()
    assert w["maker"].put("/me/profile", {"name": "Asha Maker", "username": w["at"]}).status_code == 200
    w["a"] = _post(w, w["maker"], "Times table clock. A clock for tables.", ["technology", "code"])
    w["b"] = _post(w, w["maker"], "Baking bread at home. Flour and water.", ["recipes"])
    return w


def _tag(w, tag):
    return next(t for t in w["maker"].get("/me/numbers").json()["hashtags"] if t["tag"] == tag)


def _doc(w, pid):
    return w["be"].db.collection("publications").document(pid).get().to_dict()


def test_a_new_account_has_zeros(w):
    assert w["new"].get("/me/numbers").json() == {"subscribers": 0, "week": 0, "other": 0, "other_week": 0, "updated_at": None, "hashtags": []}
    assert w["new"].get("/me/numbers/posts").json() == {
        "tag": None, "seen": 0, "opened": 0, "useful": 0, "comments": 0, "bookmarks": 0, "subscribers": 0, "updated_at": None, "items": []}
    assert w["new"].get("/me/numbers/posts?hashtag=code").json()["items"] == []


def test_each_person_counts_once(w):
    a, b = w["a"], w["b"]
    before = w["maker"].get("/me/numbers").json()
    assert {t["tag"] for t in before["hashtags"]} == {"technology", "code", "recipes"} and before["updated_at"] is None  # also with no subscribers
    assert w["ann"].post("/me/seen", {"ids": [a, b, a]}).json() == {"ok": True}
    assert w["ann"].post("/me/seen", {"ids": [a]}).status_code == 200
    assert w["ben"].post("/me/seen", {"ids": [a]}).status_code == 200
    assert w["maker"].post("/me/seen", {"ids": [a, b]}).status_code == 200  # their own screen doesn't count
    got = w["maker"].get("/me/numbers/posts").json()
    assert {i["id"]: i["numbers"]["seen"] for i in got["items"]} == {a: 2, b: 1} and got["seen"] == 3 and got["updated_at"]
    one = next(i for i in got["items"] if i["id"] == a)["numbers"]
    assert one["days"] == [0] * 13 + [2] and one["opened"] == 0
    assert _tag(w, "technology")["seen"] == 2 and _tag(w, "recipes")["seen"] == 1
    assert "seen" not in w["ann"].get(f"/publications/{a}").json()["publication"]  # only their maker gets the numbers
    assert w["ann"].get("/me/numbers/posts").json()["items"] == []


def test_what_is_sent_is_checked(w):
    a = w["a"]
    assert w["ann"].post("/me/seen", {"ids": ["nope", "a/b", "", "x" * 500, a]}).status_code == 200
    assert _doc(w, a)["seen"] == 1
    assert w["ann"].post("/me/seen", {"ids": [a] * 101}).status_code == 422
    w["be"].db.collection("publications").document(w["b"]).update({"status": "hidden"})
    assert w["ann"].post("/me/seen", {"ids": [w["b"]]}).status_code == 200 and "seen" not in _doc(w, w["b"])


def test_a_day_of_calls_has_an_end(w, monkeypatch):
    from smartcloud.communities import numbers
    monkeypatch.setattr(numbers, "SEEN_CALLS", 1)
    assert w["ann"].post("/me/seen", {"ids": [w["a"]]}).status_code == 200
    assert w["ann"].post("/me/seen", {"ids": [w["b"]]}).status_code == 429 and "seen" not in _doc(w, w["b"])


def test_opening_is_seeing(w):
    a = w["a"]
    for _ in range(2):
        assert w["ann"].put(f"/publications/{a}/view").status_code == 200
    assert w["ann"].post("/me/seen", {"ids": [a]}).status_code == 200
    assert _doc(w, a)["seen"] == 1
    # Opened by more people than were counted as seeing it, from before this was recorded.
    w["be"].db.collection("publications").document(a).update({"file_views": {"f0": 7}})
    t = _tag(w, "code")
    assert t["opened"] == 7 and t["seen"] == 7


def test_old_days_are_let_go(w):
    from smartcloud.communities.numbers import _day
    ref = w["be"].db.collection("publications").document(w["a"])
    ref.update({"seen": 9, "days": {_day(20): {"seen": 4}, _day(13): {"seen": 5, "useful": 1}}})
    assert w["ann"].post("/me/seen", {"ids": [w["a"]]}).status_code == 200
    assert _doc(w, w["a"])["days"] == {_day(13): {"seen": 5, "useful": 1}, _day(): {"seen": 1}} and _doc(w, w["a"])["seen"] == 10
    days = next(i for i in w["maker"].get("/me/numbers/posts?hashtag=Code").json()["items"])["numbers"]["days"]
    assert days == [5] + [0] * 12 + [1]


def test_what_brought_a_subscriber(w):
    a, at = w["a"], w["at"]
    assert w["ann"].put(f"/people/{at}/follow?post={a}&hashtag=Code").json()["you_follow"] is True
    assert w["ann"].put(f"/people/{at}/follow?post={w['b']}").status_code == 200  # already there: the first one stands
    assert w["ben"].put(f"/people/{at}/follow?post={a}&hashtag=cricket").status_code == 200  # not on the post: its first one
    assert w["new"].put(f"/people/{at}/follow?post=nope").status_code == 200  # never stops anybody
    n = w["maker"].get("/me/numbers").json()
    by = {t["tag"]: (t["subscribers"], t["week"]) for t in n["hashtags"]}
    assert by == {"code": (1, 1), "technology": (1, 1), "recipes": (0, 0)}
    assert (n["subscribers"], n["week"], n["other"], n["other_week"]) == (3, 3, 1, 1)
    assert w["maker"].get("/me/numbers/posts?hashtag=code").json()["subscribers"] == 1
    assert w["maker"].get("/me/numbers/posts").json()["subscribers"] == 2
    # Leaving takes the number back, whichever way they leave.
    assert w["ann"].delete(f"/people/{at}/follow").status_code == 200
    from smartcloud.communities import people
    people.erase(w["be"].db, w["ben"].uid)
    n = w["maker"].get("/me/numbers").json()
    assert all(t["subscribers"] == t["week"] == 0 for t in n["hashtags"]) and (n["subscribers"], n["other"], n["week"]) == (1, 1, 1)
    assert _doc(w, a)["subscribed"] == 0


def test_a_post_that_went_away(w):
    at, db = w["at"], w["be"].db
    assert w["ann"].put(f"/people/{at}/follow?post={w['b']}").status_code == 200
    db.collection("publications").document(w["b"]).delete()
    t = _tag(w, "recipes")
    assert t["posts"] == 0 and t["subscribers"] == 1  # they are still a subscriber
    assert w["ann"].delete(f"/people/{at}/follow").status_code == 200
    assert not db.collection("publications").document(w["b"]).get().exists  # and it isn't made again
    assert w["maker"].get("/me/numbers").json()["subscribers"] == 0


def test_a_community_keeps_what_brought_its_subscribers_too(w):
    r = w["maker"].post("/communities", {"name": "Clock Club " + w["maker"].uid[:4], "rights_confirmed": True})
    cid = r.json()["community"]["id"]
    ref = w["be"].db.collection("publications").document(w["a"])
    assert w["ann"].put(f"/communities/{cid}/follow?post={w['a']}").status_code == 200  # another page's post: left out
    ref.update({"community_id": cid})
    assert w["ben"].put(f"/communities/{cid}/follow?post={w['a']}&hashtag=code").json()["following"] is True
    assert _doc(w, w["a"])["subscribed_by"] == {"code": 1}
    assert w["ben"].delete(f"/communities/{cid}/follow").status_code == 200
    assert _doc(w, w["a"])["subscribed_by"] == {"code": 0}
    assert w["ann"].delete(f"/communities/{cid}/follow").status_code == 200


def test_deleting_an_account_takes_its_views_out(w):
    from smartcloud.communities import social
    assert w["ann"].post("/me/seen", {"ids": [w["a"], w["b"]]}).status_code == 200
    assert w["ben"].post("/me/seen", {"ids": [w["a"]]}).status_code == 200
    w["be"].db.collection("publications").document(w["b"]).delete()
    social.erase(w["be"].db, w["ann"].uid)
    assert _doc(w, w["a"])["seen"] == 1 and not w["be"].db.collection("publications").document(w["b"]).get().exists
    assert not [s for s in w["be"].db.collection("seen_posts").stream() if s.to_dict()["uid"] == w["ann"].uid]


def test_many_people_at_once(w):
    from concurrent.futures import ThreadPoolExecutor
    from smartcloud.communities import numbers
    from smartcloud.communities.api import Caller
    people = [Caller(f"crowd{i}", False, False) for i in range(12)]
    with ThreadPoolExecutor(6) as pool:
        list(pool.map(lambda c: numbers.add_seen(w["be"].db, c, [w["a"], w["b"]]), people))
    assert _doc(w, w["a"])["seen"] == 12 and _doc(w, w["b"])["seen"] == 12


def test_a_month_later_is_another_page_of_the_list(w):
    db = w["be"].db
    ref = db.collection("publications").document(w["b"])
    ref.update({"created_at": ref.get().to_dict()["created_at"] - timedelta(days=60)})
    for _ in range(2):
        assert w["ann"].post("/me/seen", {"ids": [w["a"], w["b"]]}).status_code == 200
    assert len([s for s in db.collection("seen_posts").stream() if s.to_dict()["uid"] == w["ann"].uid]) == 2
    assert _doc(w, w["b"])["seen"] == 1


def test_a_person_page_adds_up_their_work(w):
    page = w["ann"].get(f"/people/{w['at']}").json()
    assert page["work"] == {"posts": 2, "useful": 0, "hashtags": [{"tag": t, "posts": 1} for t in ("code", "recipes", "technology")]}
    about = w["ann"].get(f"/people/{w['at']}/publications?about=Recipes").json()["items"]
    assert [p["id"] for p in about] == [w["b"]]
    assert len(w["ann"].get(f"/people/{w['at']}/publications").json()["items"]) == 2


def test_subs_show_the_newest_post_of_each(w):
    ann = w["ann"]
    assert ann.get("/me/subs").json()["items"] == []
    assert ann.put(f"/people/{w['at']}/follow").status_code == 200
    items = ann.get("/me/subs").json()["items"]
    assert [(x["kind"], x["person"]["username"], x["last"]["id"]) for x in items] == [("person", w["at"], w["b"])]
    w["be"].db.collection("publications").document(w["b"]).update({"status": "hidden"})
    assert ann.get("/me/subs").json()["items"][0]["last"]["id"] == w["a"]  # never a post that was taken down
    w["be"].db.collection("publications").document(w["a"]).update({"status": "hidden"})
    assert ann.get("/me/subs").json()["items"][0]["last"] is None  # the person stays in the list


def _week(row, i):
    return {k: v[i] for k, v in row["weeks"].items()}


def _recorded_for(w, days):
    from smartcloud.communities.api import _now
    w["be"].db.collection("summaries").document("post_numbers").set({"since": _now() - timedelta(days=days)})


def test_this_week_and_last_week(w):
    from smartcloud.communities.api import _now
    from smartcloud.communities.numbers import _day
    a, at = w["a"], w["at"]
    ref = w["be"].db.collection("publications").document(a)
    ann = w["ann"]
    zero = {"seen": 0, "opened": 0, "useful": 0, "subscribers": 0, "comments": 0, "bookmarks": 0}
    # Counted for a day only: nothing to compare with.
    _recorded_for(w, 1)
    ref.update({"published_at": _now() - timedelta(days=10)})
    assert set(_week(_tag(w, "code"), 1).values()) == {None}
    # Two whole weeks: a post from before this week has a last week, and it can be zero. One from this week has none.
    _recorded_for(w, 13)
    assert _week(_tag(w, "code"), 1) == zero and set(_week(_tag(w, "recipes"), 1).values()) == {None}
    ref.update({"seen": 9, "days": {_day(6): {"seen": 1}, _day(7): {"seen": 3, "opened": 2}, _day(13): {"seen": 5}}})
    assert ann.put(f"/publications/{a}/view").status_code == 200
    assert ann.put(f"/publications/{a}/useful").status_code == 200 and ann.put(f"/publications/{a}/repost").status_code == 200
    assert ann.put(f"/publications/{a}/save").status_code == 200
    r = ann.post(f"/publications/{a}/discussions", {"passage": "b1", "text": "Clear and short."})
    assert r.status_code in (200, 201), r.text
    assert ann.put(f"/people/{at}/follow?post={a}&hashtag=code").status_code == 200
    t = _tag(w, "code")
    assert _week(t, 0) == {"seen": 2, "opened": 1, "useful": 1, "subscribers": 1, "comments": 1, "bookmarks": 1}
    assert _week(t, 1) == {**zero, "seen": 8, "opened": 2}
    assert {k: t[k] for k in zero} == {"seen": 10, "opened": 1, "useful": 1, "subscribers": 1, "comments": 1, "bookmarks": 1}
    assert _tag(w, "technology")["weeks"]["subscribers"] == [0, 0]
    # What is taken back leaves the week too.
    did = ann.get(f"/publications/{a}/discussions").json()["items"][0]["id"]
    for path in (f"/publications/{a}/useful", f"/publications/{a}/save", f"/discussions/{did}", f"/people/{at}/follow"):
        assert ann.delete(path).status_code == 200
    assert _week(_tag(w, "code"), 0) == {**zero, "seen": 2, "opened": 1}


def test_a_late_change_of_mind_leaves_its_own_day(w):
    from smartcloud.communities.api import _now
    from smartcloud.communities.numbers import _day
    a, db = w["a"], w["be"].db
    for n, person in ((8, "ann"), (40, "ben")):
        assert w[person].put(f"/publications/{a}/useful").status_code == 200
        db.collection("marks").document(f"{w[person].uid}_{a}_useful").update({"created_at": _now() - timedelta(days=n)})
    db.collection("publications").document(a).update({"days": {_day(8): {"useful": 1}}})
    assert w["ann"].delete(f"/publications/{a}/useful").status_code == 200 and w["ben"].delete(f"/publications/{a}/useful").status_code == 200
    assert _doc(w, a)["days"] == {_day(8): {"useful": 0}}  # and no day from 40 days ago is made


def test_two_files_are_one_person(w):
    a, db = w["a"], w["be"].db
    ref = db.collection("publications").document(a)
    ref.update({"files": [{"name": "two.txt", "mime": "text/plain", "size": 3}], "file_views": {"f0": 4}})
    for f in (0, 1):
        assert w["ann"].put(f"/publications/{a}/view?file={f}").status_code == 200
    assert w["ben"].put(f"/publications/{a}/view?file=1").status_code == 200
    d = _doc(w, a)
    assert d["opened"] == 6 and d["file_views"] == {"f0": 5, "f1": 2} and [x["opened"] for x in d["days"].values()] == [2]
    from smartcloud.communities import social
    social.erase(db, w["ann"].uid)
    d = _doc(w, a)
    assert d["opened"] == 5 and [x["opened"] for x in d["days"].values()] == [1]
