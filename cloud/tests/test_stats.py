"""The counts behind the panel's charts: they add up, narrow like the list does, and only staff see them.
Same Firebase emulators as test_admin.py; skipped without them."""

from datetime import datetime, timedelta, timezone

import pytest

from test_admin import Person, env, pytestmark, w  # noqa: F401

NOW = datetime.now(timezone.utc).replace(hour=0, minute=0, second=1, microsecond=0)
PDF, HTML, ODD = "application/pdf", "text/html", "application/octet-stream"
# (kind, mime, state, hashtags, days ago)
POSTS = [("file", PDF, "ready", ["science", "maths"], 0), ("file", PDF, "ready", ["science"], 3), ("file", HTML, "ready", ["code pin", "science"], 3),
         ("text", "text/plain", "ready", ["article"], 5), ("file", "text/plain", "ready", [], 40), ("file", ODD, "ready", [], 6),
         ("file", PDF, "hidden", ["science"], 1), ("file", "image/png", "waiting", [], 1), ("file", PDF, "removed", ["maths"], 2), ("file", PDF, "draft", ["maths"], 2)]


@pytest.fixture(scope="module")
def full(w):  # noqa: F811
    from smartcloud.admin import stats
    from smartcloud.communities import tagstore
    db = w["be"].db
    for col in ("publications", "communities", "hashtags"):
        for x in db.collection(col).stream():
            x.reference.delete()
    for i, (kind, mime, status, tags, ago) in enumerate(POSTS):
        db.collection("publications").document(f"stat{i}").set({"title": f"Post {i}", "kind": kind, "mime": mime, "status": status, "hashtags": tags,
                                                                "created_at": NOW - timedelta(days=ago), "author_uid": w["user"].uid})
        if status == "ready":
            tagstore.count(db, tags, "other", 1)
    tagstore.count(db, ["my very own word"], "other", 1)
    for i, x in enumerate([{"kind": "school"}, {"kind": "school", "verified": True, "followers": 9}, {"kind": "books", "status": "removed"},
                           {"kind": "person", "personal": True, "verified": True, "followers": 50}]):
        db.collection("communities").document(f"statc{i}").set({"name": f"C{i}", "status": "active", "created_at": NOW, **x})
    stats.forget()
    return w


def _posts(w, q=""):  # noqa: F811
    r = w["mod"].get("/stats/posts" + q)
    assert r.status_code == 200, r.text
    return r.json()


def _types(d):
    return {t["type"]: t["count"] for t in d["types"] if t["count"]}


def test_everything_adds_up(full):
    d = _posts(full)
    assert d["total"] == 6 and d["states"] == {"ready": 6, "waiting": 1, "hidden": 1, "removed": 1}  # a draft is nobody's post yet
    assert _types(d) == {"pdf": 2, "code": 1, "article": 1, "text": 1, "other": 1}
    assert len(d["days"]) == 30 and sum(x["count"] for x in d["days"]) == 5 and d["days"][-1]["count"] == 1 and d["before"] == 1
    assert {t["tag"]: t["count"] for t in d["hashtags"]} == {"science": 3, "article": 1, "code pin": 1, "maths": 1}
    weeks = _posts(full, "?days=90")["days"]
    assert len(weeks) == 13 and sum(x["count"] for x in weeks) == 6


def test_a_choice_narrows_the_other_charts_but_not_its_own(full):
    d = _posts(full, "?type=pdf")
    assert d["total"] == 2 and d["states"] == {"ready": 2, "waiting": 0, "hidden": 1, "removed": 1} and _types(d)["code"] == 1
    assert {t["tag"]: t["count"] for t in d["hashtags"]} == {"science": 2, "maths": 1}
    d = _posts(full, "?hashtag=science&status=ready")
    assert d["total"] == 3 and _types(d) == {"pdf": 2, "code": 1}
    day = (NOW - timedelta(days=3)).strftime("%Y%m%d")
    d = _posts(full, f"?first={day}&last={day}")
    assert d["total"] == 2 and _types(d) == {"pdf": 1, "code": 1} and sum(x["count"] for x in d["days"]) == 5


@pytest.mark.parametrize("q", ["type=pdf", "hashtag=science", "type=pdf&hashtag=science", "type=article", "type=code&status=ready"])
def test_the_list_behind_a_number_is_as_long_as_the_number(full, q):
    q = q if "status" in q else q + "&status=ready"
    assert len(full["mod"].get("/library/publications?" + q).json()["items"]) == _posts(full, "?" + q)["total"]


def test_a_wrong_choice_is_refused(full):
    for q in ("/stats/posts?type=film", "/stats/posts?status=draft", "/stats/posts?first=20261399", "/library/publications?type=pdf",
              "/library/publications?hashtag=science&status=ready&community_id=x"):
        assert full["mod"].get(q).status_code == 422, q


def test_a_change_counts_again(full):
    before = _posts(full)["total"]
    assert full["mod"].post("/moderation", {"target": "publication", "id": "stat5", "action": "remove", "reason_code": "spam", "note": ""}).status_code == 200
    d = _posts(full)
    assert d["total"] == before - 1 and d["states"]["removed"] == 2


def test_hashtags_by_group(full):
    d = full["mod"].get("/stats/hashtags").json()
    by = {g["name"]: g for g in d["groups"]}
    assert d["used"] == 5 and d["read"] == 5 and by["Subjects"]["uses"] == 4 and by["Subjects"]["tags"][0]["tag"] == "science"
    assert by["Kinds of post"]["count"] == 2 and by["People’s own"]["tags"][0]["tag"] == "my very own word"


def test_communities_by_kind_without_peoples_own_pages(full):
    d = full["mod"].get("/stats/communities").json()
    assert d["total"] == 2 and d["verified"] == 1 and d["removed"] == 1 and {k["kind"]: k["count"] for k in d["kinds"] if k["count"]} == {"school": 2}
    assert [c["id"] for c in d["top"]] == ["statc1", "statc0"] or [c["id"] for c in d["top"]] == ["statc1"]  # one without a count has no place in the order
    assert len(full["mod"].get("/library/communities?kind=school").json()["items"]) == 2


def test_people_are_for_admins(full):
    db = full["be"].db
    db.collection("users").document(full["user"].uid).set({"strikes": 2, "registration": {"country": "India", "completed_at": NOW}}, merge=True)
    assert full["mod"].get("/stats/people").status_code == 403
    d = full["boss"].get("/stats/people").json()
    assert d["strikes"] == 1 and {"place": "India", "count": 1} in d["places"] and sum(p["count"] for p in d["places"]) == d["read"]
    for q in ("show=strikes", "place=India"):
        assert [u["uid"] for u in full["boss"].get("/users?" + q).json()["items"]] == [full["user"].uid], q
