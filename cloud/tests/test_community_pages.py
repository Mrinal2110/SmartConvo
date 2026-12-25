"""Round 3 (Bru, 21 Dec): posts made of a description and files, posters, header numbers, doubts, questions about a
community, own analytics, and who follows whom. Same Firebase emulators as test_communities.py; skipped without them.
"""

import hashlib
import os
from datetime import datetime, timedelta, timezone

import pytest

from test_communities import Account, env  # noqa: F401 - env is the shared fixture

pytestmark = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")

SCIENCE = ("Photosynthesis for class 9\n\nPhotosynthesis happens in the chloroplast. Chlorophyll absorbs sunlight.\n\n"
           "Photosynthesis needs carbon dioxide and water. The chloroplast makes glucose, and chlorophyll is green.\n\n"
           "Without chlorophyll there is no photosynthesis.")
PNG = b"\x89PNG\r\n\x1a\n" + b"\x00\x00\x00\rIHDR" + (1600).to_bytes(4, "big") + (900).to_bytes(4, "big") + b"0" * 40


def _publish(w, who, cid, text=SCIENCE, **body):
    data = text.encode()
    r = who.post(f"/communities/{cid}/publications",
                 {"kind": "file", "mime": "text/plain", "size": len(data), "sha256": hashlib.sha256(data).hexdigest(), **body})
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    w["be"].write_blob(f"communities/{cid}/publications/{pid}/original", data, "text/plain")
    r = who.post(f"/publications/{pid}/publish")
    assert r.status_code == 200, r.text
    return r.json()["publication"]


@pytest.fixture(scope="module")
def school(env):  # noqa: F811
    """A teacher with a science and a maths community; one student follows science, another follows the teacher."""
    client, be, _ = env
    w = {n: Account(client, n, old=True) for n in ("teacher", "sci_student", "fan", "visitor")}
    w["be"], w["client"] = be, client
    assert w["teacher"].put("/me/profile", {"name": "Meera Teacher", "username": "meera_teaches"}).status_code == 200
    for key, name in (("science", "Science with Meera"), ("maths", "Maths with Meera")):
        r = w["teacher"].post("/communities", {"name": name, "kind": "school", "role": "Class 9 teacher",
                                               "proof": "https://school.example.org/staff", "rights_confirmed": True})
        assert r.status_code == 201, r.text
        w[key] = r.json()["community"]["id"]
    assert w["sci_student"].put(f"/communities/{w['science']}/follow").status_code == 200
    assert w["fan"].put("/people/meera_teaches/follow").status_code == 200
    w["sci"] = _publish(w, w["teacher"], w["science"], file_name="photosynthesis_notes.pdf", description="Notes for class 9.")
    w["mat"] = _publish(w, w["teacher"], w["maths"], text="Fractions\n\nA fraction is part of a whole.", file_name="Fractions.txt")
    return w


def test_a_post_needs_only_a_description_and_a_file(school):
    p = school["sci"]
    assert p["title"] == "photosynthesis notes" and p["description"] == "Notes for class 9."
    assert p["allow_ask"] is True and p["allow_saving"] is False


def test_publishing_answers_with_the_words_it_found(school):
    assert school["sci"]["hashtags"] == ["science", "photosynthesis", "study notes"]  # from the shared list only
    assert school["sci"]["keywords"]
    found = school["visitor"].get("/posts", params={"keywords": "chlorophyll"}).json()["items"]
    assert school["sci"]["id"] in [i["id"] for i in found]


def test_a_text_update_is_titled_by_its_first_words(school):
    r = school["teacher"].post(f"/communities/{school['maths']}/publications", {"kind": "text", "text": "No class on Friday."})
    assert r.status_code == 201 and r.json()["publication"]["title"] == "No class on Friday."
    no_name = {"kind": "file", "mime": "text/plain", "size": 3, "sha256": "0" * 64}
    assert school["teacher"].post(f"/communities/{school['maths']}/publications", no_name).status_code == 422


def test_without_the_promise_each_post_still_has_to_confirm(school):
    r = school["visitor"].post("/communities", {"name": "Visitors Reading Room"})
    cid = r.json()["community"]["id"]
    assert r.json()["community"]["rights_confirmed"] is False
    post = {"kind": "text", "text": "Hello everyone"}
    assert school["visitor"].post(f"/communities/{cid}/publications", post).status_code == 422
    r = school["visitor"].post(f"/communities/{cid}/settings", {"rights_confirmed": True, "allow_saving": True, "allow_ask": False})
    assert r.json()["community"]["rights_confirmed"] is True
    p = school["visitor"].post(f"/communities/{cid}/publications", post).json()["publication"]
    assert p["allow_saving"] is True and p["allow_ask"] is False  # taken from the community
    p = school["visitor"].post(f"/communities/{cid}/publications", post | {"allow_saving": False}).json()["publication"]
    assert p["allow_saving"] is False
    assert school["fan"].post(f"/communities/{cid}/settings", {"allow_saving": False}).status_code == 403


def test_the_proof_is_never_shown_to_readers(school):
    raw = school["be"].db.collection("communities").document(school["science"]).get().to_dict()
    assert "proof" not in raw and "role" not in raw  # phones may read this record directly
    assert "example.org" not in school["visitor"].get(f"/communities/{school['science']}").text
    kept = school["be"].db.collection("community_checks").document(school["science"]).get().to_dict()
    assert kept["role"] == "Class 9 teacher" and "example.org" in kept["proof"]


def test_following_a_community_or_the_person(school):
    """Following science brings science only; following the teacher brings every community of theirs."""
    science_only = {i["community_id"] for i in school["sci_student"].get("/feed").json()["items"]}
    everything = {i["community_id"] for i in school["fan"].get("/feed").json()["items"]}
    assert science_only == {school["science"]}
    assert everything == {school["science"], school["maths"]}


def test_a_community_has_a_card(school):
    r = school["visitor"].post("/communities", {"name": "Card Makers Club", "colour": "sea", "art": "waves"})
    cid = r.json()["community"]["id"]
    assert r.json()["community"]["card"] == {"colour": "sea", "art": "waves"}
    assert school["visitor"].post("/communities", {"name": "Odd Card Club", "colour": "red"}).status_code == 422
    r = school["visitor"].post(f"/communities/{cid}/settings", {"colour": "lilac"})
    assert r.json()["community"]["card"] == {"colour": "lilac", "art": "waves"}
    assert school["fan"].post(f"/communities/{cid}/settings", {"art": "plain"}).status_code == 403
    old = school["fan"].get(f"/communities/{school['science']}").json()["card"]  # made before there were cards
    assert old == school["teacher"].get(f"/communities/{school['science']}").json()["card"] and old["colour"] and old["art"]


def test_the_top_of_a_post(school):
    of = {i["community_id"]: i for i in school["fan"].get("/posts").json()["items"]}
    assert of[school["science"]]["card"] == school["fan"].get(f"/communities/{school['science']}").json()["card"]
    assert "photo_at" not in of[school["science"]]


def test_the_numbers_beside_a_hashtag(school):
    from datetime import timedelta

    from smartcloud.communities.api import _now
    db = school["be"].db
    kept = db.collection("summaries").document("hashtags")
    kept.delete()
    ref = db.collection("publications").document(school["sci"]["id"])
    before = ref.get().to_dict()
    ref.update({"hashtags": ["numbers test"], "file_views": {"f0": 12}, "published_at": _now() - timedelta(days=2)})
    try:
        got = school["fan"].get("/hashtags/numbers").json()["tags"]["numbers test"]
        assert got["posts"] == 1 and got["people"] == 1 and got["reach"] == 12 and len(got["week"]) == 7 and sum(got["week"]) == 1
        assert got["week"][4] == 1  # two days ago; today is the last one
        ref.update({"file_views": {"f0": 99}})
        assert school["fan"].get("/hashtags/numbers").json()["tags"]["numbers test"]["reach"] == 12  # kept for a while
    finally:
        ref.update({k: before.get(k) for k in ("hashtags", "file_views", "published_at")})
        kept.delete()


def test_a_day_of_opening_files_has_an_end(school, monkeypatch):
    from smartcloud.communities import api
    at = f"/publications/{school['sci']['id']}/download"
    assert school["visitor"].get(at).status_code == 200
    monkeypatch.setattr(api, "OPENED_MB", 1)
    assert school["visitor"].get(at).status_code == 429
    monkeypatch.undo()
    assert school["visitor"].get(at).status_code == 200


def test_poster(school):
    cid, t, url = school["science"], school["teacher"], "/v1/c/communities/{}/poster"
    assert t.get(f"/communities/{cid}").json()["poster_at"] is None
    assert t.get(f"/communities/{cid}/poster").status_code == 404

    def send(who, data, mime="image/png"):
        return school["client"].put(url.format(cid), headers={**who.h(), "Content-Type": mime}, content=data)

    assert send(school["fan"], PNG).status_code == 403
    assert send(t, b"not an image").status_code == 422
    assert send(t, PNG, "application/pdf").status_code == 422
    assert send(t, PNG).status_code == 200
    seen = school["fan"].get(f"/communities/{cid}").json()
    assert seen["poster_at"] and seen["poster_ratio"] == 1.778  # wide: it goes across the top
    assert school["fan"].get(f"/communities/{cid}/poster").json()["mime"] == "image/png"
    assert t.delete(f"/communities/{cid}/poster").status_code == 200
    assert school["fan"].get(f"/communities/{cid}/poster").status_code == 404


def test_profile_photo(school):
    """There is none until the person adds one, and the Google account's photo is never used."""
    from firebase_admin import auth
    t, fan, db = school["teacher"], school["fan"], school["be"].db

    def send(data, mime="image/png"):
        return school["client"].put("/v1/c/me/photo", headers={**t.h(), "Content-Type": mime}, content=data)

    auth.update_user(t.uid, photo_url="https://lh3.example.org/a/abc=s96-c", app=school["be"].app)
    assert t.get("/me/photo").status_code == 404 and fan.get("/people/meera_teaches/photo").status_code == 404
    assert fan.post("/reports", {"target": "photo", "id": "meera_teaches", "reason": "abuse"}).status_code == 404

    assert send(b"not an image").status_code == 422
    assert send(PNG, "application/pdf").status_code == 422
    assert send(PNG).json()["photo_at"]
    assert fan.get("/people/meera_teaches/photo").status_code == 200
    assert school["be"].read_blob(f"people/{t.uid}/photo", 10_000) == PNG
    assert db.collection("users").document(t.uid).get().to_dict()["name"] == "Meera Teacher"

    assert t.delete("/me/photo").status_code == 200
    assert t.get("/me/photo").status_code == 404
    assert school["be"].read_blob(f"people/{t.uid}/photo", 10_000) is None
    assert fan.get("/people/nobody_here/photo").status_code == 404


def test_reporting_a_profile_photo(school):
    from smartcloud.communities import api
    t, fan, db, be = school["teacher"], school["fan"], school["be"].db, school["be"]

    other = Account(school["client"], "looker", old=True)

    def send():
        return school["client"].put("/v1/c/me/photo", headers={**t.h(), "Content-Type": "image/png"}, content=PNG)

    def seen():
        return other.get("/people/meera_teaches/photo").status_code  # not who reported it: they stop seeing the person

    def staff(action):
        return api.apply_moderation("staff1", "moderator", api.ModerateIn(target="photo", id=t.uid, action=action), via="console")

    send()
    first = {"target": "photo", "id": "meera_teaches", "reason": "abuse"}
    assert fan.post("/reports", first).status_code == 201 and seen() == 200
    assert fan.post("/reports", first).json().get("duplicate")
    for i in range(4):  # enough people: hidden until staff look, and a new photo doesn't get round it
        assert Account(school["client"], f"reporter{i}", old=True).post("/reports", first).status_code == 201
    assert seen() == 404 and t.get("/me/photo").status_code == 200
    send()
    assert seen() == 404
    from smartcloud.admin.auth import Staff
    from smartcloud.admin.routes import reports
    row = next(r for r in reports(Staff("s", "", "admin"))["items"] if r["target"] == "photo")
    assert row["count"] == 5 and row["auto_hidden"] and row["photo_url"] and row["title"] == "Meera Teacher"
    assert staff("dismiss")["reports_closed"] == 5 and seen() == 200
    assert staff("remove")["status"] == "removed" and seen() == 404
    assert be.read_blob(f"people/{t.uid}/photo", 10_000) is None
    send()
    assert seen() == 200
    assert db.collection("users").document(t.uid).get().to_dict()["name"] == "Meera Teacher"
    t.delete("/me/photo")


def test_the_size_of_every_picture_kind_is_read():
    import io

    from PIL import Image

    from smartcloud.communities.pages import image_size
    for size in ((640, 360), (300, 450), (200, 200)):
        for kind, how in (("PNG", {}), ("JPEG", {}), ("JPEG", {"progressive": True}), ("WEBP", {}), ("WEBP", {"lossless": True})):
            out = io.BytesIO()
            Image.new("RGB", size, "teal").save(out, kind, **how)
            assert image_size(out.getvalue()) == size, (kind, how, size)
    for broken in (b"", b"hello", b"\xff\xd8\xff", b"\xff\xd8" + b"\xff" * 30, b"RIFF0000WEBPVP8X", b"\x89PNG\r\n\x1a\n"):
        assert image_size(broken) is None


def test_header_numbers_doubts_and_analytics(school):
    cid, pid, t, s = school["science"], school["sci"]["id"], school["teacher"], school["sci_student"]
    assert s.put(f"/publications/{pid}/useful").status_code == 200
    r = s.post(f"/publications/{pid}/discussions", {"passage": "b1", "label": "Page 1", "text": "Why is it green?"})
    first = r.json()["discussion"]["id"]
    assert s.post(f"/publications/{pid}/discussions", {"passage": "b2", "text": "Does it work at night?"}).status_code == 201
    assert t.post(f"/publications/{pid}/discussions",
                  {"passage": "b1", "text": "It reflects green light.", "reply_to": first}).status_code == 201
    assert s.get(f"/communities/{cid}/stats").json() == {"documents": 1, "followers": 1, "useful": 1, "doubts": 2}
    d = school["fan"].get(f"/communities/{cid}/doubts").json()
    assert d["total"] == 2 and d["answered"] == 1
    assert [x["answer"] for x in d["items"]] == [None, "It reflects green light."]
    assert d["items"][0]["title"] == "photosynthesis notes" and d["items"][0]["mine"] is False
    # Each community has its own numbers.
    assert s.get(f"/communities/{school['maths']}/stats").json()["doubts"] == 0
    a = t.get("/me/analytics").json()
    assert a["followers"] == {"total": 1, "this_week": 1, "last_week": 0}
    assert a["community_followers"]["total"] == 1 and a["useful"]["total"] == 1
    assert a["doubts"]["total"] == 2 and a["doubts"]["answered"] == 1
    assert a["top_documents"][0] == {"id": pid, "title": "photosynthesis notes", "useful": 1, "saves": 0, "doubts": 2}
    assert {c["name"] for c in a["communities"]} == {"Science with Meera", "Maths with Meera"}
    assert s.uid not in t.get("/me/analytics").text
    empty = school["fan"].get("/me/analytics").json()
    assert empty["documents"] == 0 and empty["communities"] == []


def test_questions_about_the_community(school):
    cid, t, v = school["maths"], school["teacher"], school["visitor"]
    r = v.post(f"/communities/{cid}/questions", {"text": "Is this for class 10 too? Call me on 9876543210"})
    assert r.status_code == 201 and "9876543210" not in r.text
    qid = r.json()["question"]["id"]
    assert v.post(f"/questions/{qid}/answer", {"text": "yes"}).status_code == 403
    assert t.get(f"/communities/{cid}/questions").json()["waiting"] == 1
    assert t.post(f"/questions/{qid}/answer", {"text": "Yes, from January."}).status_code == 200
    out = school["fan"].get(f"/communities/{cid}/questions").json()
    assert out["waiting"] == 0 and out["items"][0]["answer"] == "Yes, from January."
    assert school["fan"].delete(f"/questions/{qid}").status_code == 404
    assert v.delete(f"/questions/{qid}").status_code == 200
    assert t.get(f"/communities/{cid}/questions").json()["total"] == 0


def test_files_are_saved_and_counted_one_by_one(school):
    a, b = SCIENCE.encode(), b"Fractions\n\nA numerator sits above a denominator. The denominator names the parts. A numerator counts them."
    extra = {"name": "Fractions.txt", "mime": "text/plain", "size": len(b), "sha256": hashlib.sha256(b).hexdigest()}
    t, fan, cid = school["teacher"], school["fan"], school["science"]
    r = t.post(f"/communities/{cid}/publications", {"kind": "file", "mime": "text/plain", "size": len(a), "file_name": "Leaves.txt",
                                                    "sha256": hashlib.sha256(a).hexdigest(), "files": [extra]})
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    school["be"].write_blob(f"communities/{cid}/publications/{pid}/original", a, "text/plain")
    school["be"].write_blob(f"communities/{cid}/publications/{pid}/files/1", b, "text/plain")
    files = t.post(f"/publications/{pid}/publish").json()["publication"]["files"]
    assert [f["name"] for f in files] == ["Leaves", "Fractions.txt"]
    assert files[0]["keywords"] == ["science", "photosynthesis"] and files[1]["keywords"] == ["maths", "fractions"]  # each file's own, from the shared list

    def saves():
        return fan.get(f"/publications/{pid}").json()["publication"]["saves"]

    def mine():
        return next((i["saved_files"] for i in fan.get("/me/saves").json()["items"] if i["id"] == pid), None)

    # One file goes to My Space, not the post's other files.
    assert fan.put(f"/publications/{pid}/save?file=1").json() == {"saved": True, "files": [1]}
    assert mine() == [1] and saves() == 1
    assert fan.get("/me/marks").json()["saved_files"][pid] == [1]
    assert fan.put(f"/publications/{pid}/save?file=0").json()["files"] == [0, 1] and saves() == 1  # still one person
    assert fan.delete(f"/publications/{pid}/save?file=1").json() == {"saved": True, "files": [0]}
    assert fan.delete(f"/publications/{pid}/save?file=0").json() == {"saved": False, "files": []}
    assert mine() is None and saves() == 0
    assert fan.put(f"/publications/{pid}/save?file=2").status_code == 404
    # Today's app names no file: the whole post, as before. So does a save made before this change.
    assert fan.put(f"/publications/{pid}/save").json()["files"] == [0, 1]
    school["be"].db.collection("saves").document(f"{fan.uid}_{pid}").update({"files": None})
    assert mine() == [0, 1]
    assert fan.delete(f"/publications/{pid}/save").json()["saved"] is False and saves() == 0

    # Each person counts once for a file; the publisher doesn't count.
    assert fan.put(f"/publications/{pid}/view?file=1").json()["views"] == 1
    assert fan.put(f"/publications/{pid}/view?file=1").json()["views"] == 1
    assert t.put(f"/publications/{pid}/view?file=1").json()["views"] == 1
    assert school["visitor"].put(f"/publications/{pid}/view?file=1").json()["views"] == 2
    assert [f["views"] for f in fan.get(f"/publications/{pid}").json()["publication"]["files"]] == [0, 2]
    assert fan.put(f"/publications/{pid}/view?file=5").status_code == 404
    from smartcloud.communities import social
    social.erase(school["be"].db, school["visitor"].uid)
    assert [f["views"] for f in fan.get(f"/publications/{pid}").json()["publication"]["files"]] == [0, 1]


def test_the_picker_shows_the_shared_list_in_groups(school, monkeypatch):
    from types import SimpleNamespace
    from smartcloud.communities import hashtags, tagstore
    monkeypatch.setattr(tagstore, "time", SimpleNamespace(monotonic=lambda: 5.0))  # a server started 5 seconds ago
    db, fan = school["be"].db, school["fan"]
    db.collection("hashtags").document("recipes").set({"tag": "recipes", "pinned": True}, merge=True)
    db.collection("hashtags").document("games").set({"tag": "games", "hidden": True}, merge=True)
    db.collection("hashtags").document("cricket").set({"tag": "cricket", "uses": 1}, merge=True)
    tagstore.forget_hidden()
    groups = {g["kind"]: [t["tag"] for t in g["tags"]] for g in fan.get("/hashtags").json()["groups"]}
    assert list(groups)[:4] == [name for name, _ in hashtags.groups()]
    assert groups["Sports and games"] == ["cricket"]  # of the longer list, only what a post carries
    assert groups["Kinds of work"][0] == "recipes" and "games" not in groups["Kinds of work"]
    assert "uses" not in str(fan.get("/hashtags").json())  # the numbers stay in the console
    for t in ("recipes", "games", "cricket"):
        db.collection("hashtags").document(t).delete()
    tagstore.forget_hidden()


def test_a_hashtag_shows_from_its_first_live_post_until_its_last_one_goes(school):
    from smartcloud.communities import tagstore
    fan, teacher, db = school["fan"], school["teacher"], school["be"].db
    def shown():  # noqa: E306
        return {t["tag"] for g in fan.get("/hashtags?active=true").json()["groups"] for t in g["tags"]}
    db.collection("hashtags").document("travel").set({"tag": "travel", "pinned": True}, merge=True)
    tagstore.look_again(db)
    assert "travel" not in shown() and "astronomy" not in shown()  # pinned, and still empty
    def post():  # noqa: E306
        pid = teacher.post(f"/communities/{school['maths']}/publications", {
            "kind": "text", "text": "Look up tonight.", "hashtags": ["Astronomy", "Our Club Night"]}).json()["publication"]["id"]
        assert teacher.post(f"/publications/{pid}/publish").status_code == 200
        return pid
    one, two = post(), post()
    assert "astronomy" in shown() and "our club night" not in shown()  # a typed word waits for an admin
    assert "our club night" in fan.get("/hashtags/find?q=club").json()["tags"]
    assert teacher.delete(f"/publications/{one}").status_code == 200 and "astronomy" in shown()
    assert teacher.delete(f"/publications/{two}").status_code == 200 and "astronomy" not in shown()
    word = db.collection("hashtag_words").document("our-club-night").get().to_dict()
    assert word["typed"] == 2 and word["posts"] == 0
    assert "astronomy" not in {d.id for d in db.collection("hashtag_words").stream()}


def test_a_hashtag_somebody_typed_is_found_once_a_live_post_carries_it(school):
    from smartcloud.communities import tagstore
    db, fan = school["be"].db, school["fan"]
    rows = {"zebra-comics": {"tag": "zebra comics", "uses": 1}, "zebra-drafts": {"tag": "zebra drafts", "uses": 0},
            "zebra-hidden": {"tag": "zebra hidden", "uses": 3, "hidden": True}, "big-zebra": {"tag": "big zebra", "uses": 2},
            "zebra-murder": {"tag": "murder", "uses": 1}}
    tagstore.forget_hidden()
    find = lambda q: fan.get("/hashtags/find", params={"q": q}).json()["tags"]  # noqa: E731
    assert find("zebra") == []  # and the used list is cached from here on
    for i, d in rows.items():
        db.collection("hashtags").document(i).set(d, merge=True)
    assert find("#Zebra") == ["zebra comics"]  # at once, and not the hidden one
    tagstore.forget_hidden()
    assert find("zebra") == ["zebra comics", "big zebra"]
    assert find("zebracom") == ["zebra comics"] and find("murder") == [] and find("z") == []
    for i in rows:
        db.collection("hashtags").document(i).delete()
    tagstore.forget_hidden()


def test_each_file_of_a_post_has_its_own_comments_and_length(school):
    cid, t, fan = school["maths"], school["teacher"], school["fan"]
    data = [b"Shapes\n\nA square has four equal sides.", b"Angles\n\nA right angle is ninety degrees."]
    sums = [hashlib.sha256(d).hexdigest() for d in data]
    r = t.post(f"/communities/{cid}/publications", {
        "kind": "file", "mime": "text/plain", "size": len(data[0]), "sha256": sums[0], "file_name": "Shapes.txt",
        "files": [{"name": "Angles", "mime": "text/plain", "size": len(data[1]), "sha256": sums[1]}]})
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    for i, d in enumerate(data):
        put = school["client"].put(f"/v1/c/publications/{pid}/content?file={i}", headers={**t.h(), "Content-Type": "text/plain"}, content=d)
        assert put.status_code == 200, put.text
    assert [f["words"] for f in t.post(f"/publications/{pid}/publish").json()["publication"]["files"]] == [7, 7]

    def comments():
        return [f["comments"] for f in t.get(f"/publications/{pid}").json()["publication"]["files"]]

    assert fan.put(f"/communities/{cid}/follow").status_code == 200
    ids = []
    for passage in ("b1", "f1-b1", "f1-b0"):
        r = fan.post(f"/publications/{pid}/discussions", {"passage": passage, "text": "Is this in the exam?"})
        assert r.status_code == 201, r.text
        ids.append(r.json()["discussion"]["id"])
    assert comments() == [1, 2]
    assert fan.post(f"/publications/{pid}/discussions", {"passage": "f2-b1", "text": "No such file"}).status_code == 404
    named = {d["passage"]: d["title"] for d in t.get(f"/communities/{cid}/doubts").json()["items"] if d["publication_id"] == pid}
    assert named == {"b1": "Shapes", "f1-b1": "Angles", "f1-b0": "Angles"}
    assert fan.delete(f"/discussions/{ids[1]}").status_code == 200 and comments() == [1, 1]
    for i in (0, 2):
        fan.delete(f"/discussions/{ids[i]}")
    assert comments() == [0, 0] and t.delete(f"/publications/{pid}").status_code == 200


def test_the_numbers_on_a_profile(school):
    t = school["teacher"]
    before = t.get("/me/profile").json()
    assert before["files"] >= 2 and before["since"] and 0 < before["posts_left"] < before["posts_limit"]
    r = t.post(f"/communities/{school['maths']}/publications", {"kind": "text", "text": "Maths club meets on Monday."})
    assert r.status_code == 201 and t.get("/me/profile").json()["posts_left"] == before["posts_left"] - 1
    assert t.client.post("/v1/c/me/profile", headers=t.h(), json={"bio": "Shares every set of notes.", "place": " Lake  Road "}).status_code == 200
    seen = school["visitor"].get("/people/meera_teaches").json()
    assert seen["place"] == "Lake Road" and seen["files"] == before["files"] and "posts_left" not in seen
    t.client.post("/v1/c/me/profile", headers=t.h(), json={"bio": "Notes."})  # today's app sends no place: it stays
    assert t.get("/me/profile").json()["place"] == "Lake Road"


def test_two_communities_cannot_have_the_same_name(school):
    for name in ("Science with Meera", "science  WITH meera", "Science, with Meera!"):
        r = school["fan"].post("/communities", {"name": name})
        assert r.status_code == 409 and "name" in r.json()["detail"], name
    # A community from before names were held is found by its name; a removed one gives its name back.
    db = school["be"].db
    old = db.collection("communities").document("oldroom")
    old.set({"name": "Old Room", "name_lc": "old room", "owner_uid": "x", "handle": "old", "status": "active"})
    assert school["fan"].post("/communities", {"name": "Old Room"}).status_code == 409
    old.delete()
    assert school["fan"].post("/communities", {"name": "Old Room"}).status_code == 201


def test_stopping_one_community_of_a_person_you_follow(school):
    fan, maths, science = school["fan"], school["maths"], school["science"]

    def seen():
        return {i["community_id"] for i in fan.get("/feed").json()["items"]}

    assert fan.put("/people/meera_teaches/follow").status_code == 200
    assert {maths, science} <= seen() and fan.get(f"/communities/{science}").json()["through_person"] is True
    assert fan.delete(f"/communities/{science}/follow").status_code == 200
    assert science not in seen() and maths in seen()
    assert fan.get(f"/communities/{science}").json()["through_person"] is False
    assert fan.get("/people/meera_teaches").json()["you_follow"] is True
    fan.put(f"/communities/{science}/follow")
    assert science in seen()
    fan.delete(f"/communities/{science}/follow")
    fan.delete("/people/meera_teaches/follow"), fan.put("/people/meera_teaches/follow")  # a fresh follow brings all
    assert {maths, science} <= seen()


def test_home_without_hashtags_shows_every_post_newest_first(school):
    items = school["visitor"].get("/posts").json()["items"]
    assert {school["sci"]["id"], school["mat"]["id"]} <= {i["id"] for i in items}
    when = [i["published_at"] for i in items]
    assert when == sorted(when, reverse=True)
    first = school["visitor"].get("/posts", params={"limit": 1}).json()
    assert len(first["items"]) == 1 and first["next_before"]


def test_deleting_the_account_removes_all_of_it(school):
    cid, t, db = school["science"], school["teacher"], school["be"].db
    school["client"].put(f"/v1/c/communities/{cid}/poster", headers={**t.h(), "Content-Type": "image/png"}, content=PNG)
    school["client"].put("/v1/c/me/photo", headers={**t.h(), "Content-Type": "image/png"}, content=PNG)
    assert school["be"].read_blob(f"people/{t.uid}/photo", 10_000) == PNG
    assert school["fan"].post(f"/communities/{cid}/questions", {"text": "Any holiday work?"}).status_code == 201
    assert t.delete("/me").status_code == 200
    assert not db.collection("community_checks").document(cid).get().exists
    assert not list(db.collection("community_questions").where("community_id", "==", cid).stream())
    assert school["be"].read_blob(f"communities/{cid}/poster", 10_000) is None
    assert school["be"].read_blob(f"people/{t.uid}/photo", 10_000) is None


# ---------------------------------------------------------------- Activity, totals, privacy (Bru, 22 Dec)

@pytest.fixture(scope="module")
def club(env):  # noqa: F811
    """Its own people: the tests above end by deleting theirs."""
    client, be, _ = env
    w = {"owner": Account(client, "club_owner", old=True), "reader": Account(client, "club_reader", old=True), "be": be, "client": client}
    r = w["owner"].post("/communities", {"name": "Science club", "kind": "club", "role": "Staff", "rights_confirmed": True})
    assert r.status_code == 201, r.text
    w["cid"] = r.json()["community"]["id"]
    assert w["reader"].put(f"/communities/{w['cid']}/follow").status_code == 200
    w["post"] = _publish(w, w["owner"], w["cid"], file_name="Leaves.txt", hashtags=["#Science"])
    return w


def _lines(who):
    r = who.get("/me/inbox", params={"every": "true"}).json()
    return r["show"], [(x["kind"], x.get("count")) for x in r["items"]]


def test_activity_tells_the_poster_and_the_person_answered(club):
    owner, reader = club["owner"], club["reader"]
    p = _publish(club, owner, club["cid"], text="Tides\n\nThe moon pulls the sea.", file_name="Tides.txt")
    for text in ("Why twice a day?", "Does the sun pull too?"):
        r = reader.post(f"/publications/{p['id']}/discussions", {"passage": "b1", "text": text})
        assert r.status_code == 201, r.text
    mine = [x for x in owner.get("/me/inbox", params={"every": "true"}).json()["items"] if x.get("publication_id") == p["id"]]
    assert [(x["kind"], x["count"], x["title"], x["read"]) for x in mine] == [("new_comment", 2, "Tides", False)]
    assert "Why twice" not in str(mine)
    pushes = [d.to_dict() for d in club["be"].db.collection("outbox").stream() if (d.to_dict().get("data") or {}).get("publication_id") == p["id"]]
    assert sum(1 for d in pushes if d["data"]["type"] == "new_comment") == 1  # one push until it is read
    assert {d["data"]["passage"] for d in pushes if d["data"]["type"] == "new_comment"} == {"b1"}  # its tap opens that place
    owner.post(f"/me/inbox/{mine[0]['id']}/read")
    assert owner.post(f"/publications/{p['id']}/discussions", {"passage": "b1", "text": "The earth turns.", "reply_to": r.json()["discussion"]["id"]}).status_code == 201
    line = reader.get("/me/inbox", params={"every": "true"}).json()["items"][0]
    assert (line["kind"], line["title"], line["passage"]) == ("comment_reply", "Tides", "b1")
    assert all(x["kind"] in ("new_note", "note_reply") for x in reader.get("/me/inbox").json()["items"])  # older apps
    assert owner.delete(f"/publications/{p['id']}").status_code == 200


def test_only_people_with_something_to_see_have_an_activity(club):
    nobody = Account(club["client"], "nobody22", old=True)
    assert _lines(nobody) == (False, [])
    assert club["owner"].get("/me/inbox").json()["show"] is True


def test_my_space_sends_totals_and_nothing_else(club):
    a = Account(club["client"], "space22", old=True)
    row = {"device": "a" * 16, "files": 3, "pages": 40, "words": 9000, "pictures": 5, "tables": 2, "topics": 12}
    assert a.put("/me/space", row).status_code == 200
    assert a.put("/me/space", {**row, "files": 4}).json()["space"]["files"] == 4  # the same phone replaces its line
    assert a.put("/me/space", {**row, "device": "b" * 16}).json()["space"] == {k: v * 2 + (k == "files") for k, v in row.items() if k != "device"} | {"types": {}}
    assert a.put("/me/space", {**row, "names": ["Rent agreement.pdf"]}).status_code == 422
    assert a.put("/me/space", {**row, "files": -1}).status_code == 422
    assert a.put("/me/space", {**row, "types": {"Rent agreement": 1}}).status_code == 422
    assert a.put("/me/space", {**row, "types": {"pdf": 3}}).json()["space"]["types"] == {"pdf": 3}
    for i in range(12):
        r = a.put("/me/space", {**row, "device": f"{i:016x}"})
    assert r.json()["space"]["files"] == 3 * 14
    t = a.get("/me/totals").json()
    assert t["space"]["pages"] == 40 * 14 and t["community"]["files"] == 0 and t["communities_following"] == 0


def test_totals_count_what_is_up_in_my_communities(club):
    t = club["owner"].get("/me/totals").json()
    assert t["communities_run"] == 1 and t["community"]["files"] == 1
    assert t["community"]["words"] > 30 and t["community"]["topics"] > 0
    assert "photosynthesis" not in str(t).lower()
    s = club["reader"].get("/me/totals").json()
    assert s["communities_following"] == 1 and s["comments"] >= 1


def test_useful_and_followers_are_counted_quietly(club):
    owner, pid = club["owner"], club["post"]["id"]
    assert owner.put("/me/profile", {"name": "Club Owner", "username": "club_owner"}).status_code == 200
    pushes = len(list(club["be"].db.collection("outbox").stream()))
    fans = [Account(club["client"], f"fan{i}", old=True) for i in range(2)]
    for f in (*fans, fans[0]):
        assert f.put(f"/publications/{pid}/useful").status_code == 200
        assert f.delete(f"/publications/{pid}/useful").status_code == 200
        assert f.put("/people/club_owner/follow").status_code == 200
    owner.put(f"/publications/{pid}/useful")  # one's own bulb is no news
    r = owner.get("/me/inbox", params={"every": "true"}).json()
    lines = {x["kind"]: x for x in r["items"]}
    assert lines["useful"]["count"] == 2 and lines["new_follower"]["count"] == 2
    assert "by" not in lines["useful"] and fans[0].uid not in str(r)
    assert len(list(club["be"].db.collection("outbox").stream())) == pushes
    t = fans[0].get("/people/club_owner").json()["totals"]
    assert t["files"] == 1 and t["types"] == {"text": 1} and t["words"] > 10


def test_privacy_and_terms_are_public_and_editable(club):
    from smartcloud.communities import config
    client = club["client"]
    r = client.get("/v1/legal/privacy")
    assert r.status_code == 200 and r.json()["title"] == "Privacy policy" and "stay on your phone, and so does their text" in r.json()["text"]
    assert client.get("/v1/legal/other").status_code == 404
    db = club["be"].db
    db.collection("config").document("legal").set({"terms": "# Rules\n<script>x</script>"})
    config.invalidate()
    try:
        page = client.get("/terms").text
        assert "<h2>Rules</h2>" in page and "&lt;script&gt;" in page and "<script>" not in page
        assert "What this covers" in client.get("/privacy").text  # the other one keeps its text
    finally:
        db.collection("config").document("legal").delete()
        config.invalidate()


def test_a_deleted_file_leaves_the_post(club):
    """Bru, 22 Dec: the post stays, the file leaves everyone's My Space, and downloading it says it is gone."""
    owner, reader = club["owner"], club["reader"]
    data = [b"Tides rise twice a day.", b"The map of the harbour."]
    sums = [hashlib.sha256(x).hexdigest() for x in data]
    r = owner.post(f"/communities/{club['cid']}/publications", {
        "kind": "file", "file_name": "Tide table.txt", "mime": "text/plain", "size": len(data[0]), "sha256": sums[0],
        "files": [{"name": "Harbour", "mime": "text/plain", "size": len(data[1]), "sha256": sums[1]}]})
    pid = r.json()["publication"]["id"]
    base = f"communities/{club['cid']}/publications/{pid}"
    club["be"].write_blob(f"{base}/original", data[0], "text/plain")
    club["be"].write_blob(f"{base}/files/1", data[1], "text/plain")
    assert owner.post(f"/publications/{pid}/publish").status_code == 200
    assert reader.put(f"/publications/{pid}/save").json()["files"] == [0, 1]
    before = owner.get("/me/totals").json()["community"]["files"]

    assert reader.delete(f"/publications/{pid}/files/0").status_code == 404
    out = owner.delete(f"/publications/{pid}/files/0")
    assert out.status_code == 200, out.text
    assert [(f["name"], f["gone"]) for f in out.json()["publication"]["files"]] == [("Tide table", True), ("Harbour", False)]
    assert club["be"].read_blob(f"{base}/original", 1000) is None and club["be"].read_blob(f"{base}/blocks.json", 1000) is None
    saved = lambda: [i["saved_files"] for i in reader.get("/me/saves").json()["items"] if i["id"] == pid]  # noqa: E731
    assert saved() == [[1]]
    for gone in (reader.get(f"/publications/{pid}/download"), reader.put(f"/publications/{pid}/save?file=0"), reader.put(f"/publications/{pid}/view")):
        assert gone.status_code == 410 and gone.json()["detail"] == "this file is no longer available"
    assert reader.get(f"/publications/{pid}/download?file=1").status_code == 200
    assert reader.get(f"/publications/{pid}").status_code == 200  # the post is still there
    assert owner.get("/me/totals").json()["community"]["files"] == before - 1
    assert owner.delete(f"/publications/{pid}/files/1").status_code == 200 and saved() == []
    # My Space keeps the names for a day, with who removed them and when the row goes.
    leaving = lambda: {i["file"]: i for i in reader.get("/me/saves").json()["leaving"] if i["id"] == pid}  # noqa: E731
    assert {k: v["name"] for k, v in leaving().items()} == {0: "Tide table", 1: "Harbour"} and leaving()[1]["until"] > leaving()[1]["saved_at"]
    assert owner.get("/me/saves").json()["leaving"] == []  # only for the person who bookmarked them
    assert reader.delete(f"/publications/{pid}/save?file=0").status_code == 200 and list(leaving()) == [1]
    ref = club["be"].db.collection("publications").document(pid)
    ref.update({"files_gone.f1": ref.get().to_dict()["files_gone"]["f1"] - timedelta(hours=25)})
    assert leaving() == {}
    assert reader.get(f"/publications/{pid}").status_code == 200
    assert owner.delete(f"/publications/{pid}").status_code == 200  # and the whole post can still go


def _stored(club, pid: str) -> list[str]:
    return [b.name for b in club["be"].bucket.list_blobs(prefix=f"communities/{club['cid']}/publications/{pid}/")]


def test_nothing_of_a_deleted_post_stays_in_storage(club):
    """The files, the text read from them and the cover all go, whether the post, a takedown's hold or the account ends."""
    from smartcloud.admin.routes import purge
    owner, words = club["owner"], b"The lighthouse keeper's private notes."

    def post() -> str:
        r = owner.post(f"/communities/{club['cid']}/publications", {
            "kind": "file", "file_name": "Notes.txt", "mime": "text/plain", "size": len(words), "sha256": hashlib.sha256(words).hexdigest()})
        pid = r.json()["publication"]["id"]
        club["be"].write_blob(f"communities/{club['cid']}/publications/{pid}/original", words, "text/plain")
        assert owner.post(f"/publications/{pid}/publish").status_code == 200
        png = b"\x89PNG\r\n\x1a\n" + b"0" * 40
        assert owner.client.put(f"/v1/c/publications/{pid}/cover", headers={**owner.h(), "content-type": "image/png"}, content=png).status_code == 200
        assert len(_stored(club, pid)) == 3  # the file, its text, the cover
        return pid

    pid = post()
    assert owner.delete(f"/publications/{pid}").status_code == 200
    assert _stored(club, pid) == []

    pid = post()
    now = datetime.now(timezone.utc)
    club["be"].db.collection("publications").document(pid).update({"status": "removed", "purge_after": now})
    assert purge(now + timedelta(minutes=1)) >= 1
    assert _stored(club, pid) == []
