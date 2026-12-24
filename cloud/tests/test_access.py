"""The details a person registers with, the lock on Home and the permission for Community (access.py). The first
tests need nothing; the rest use the same Firebase emulators as test_communities.py."""

import hashlib
import io
import os
import re
import zipfile

import pytest

from smartcloud.communities import access, config, rules
from test_communities import Account, env  # noqa: F401 - env is the shared fixture

emulated = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")

GIVEN = {"first_name": "Asha", "last_name": "Rao", "mobile": "98450 12367", "country": "India", "state": "karnataka", "city": "Mysuru"}


@pytest.mark.parametrize("raw,kept", [
    ("9845012367", "+919845012367"), ("98450 12367", "+919845012367"), ("+91 98450-12367", "+919845012367"),
    ("919845012367", "+919845012367"), ("09845012367", "+919845012367"), ("6000000001", "+916000000001"),
    ("5845012367", None), ("984501236", None), ("98450123678", None), ("9999999999", None), ("+1 9845012367", None),
    ("98450x2367", None), ("", None), ("98450+12367", None)])
def test_an_indian_mobile_number(raw, kept):
    assert access.clean_mobile(raw, "India") == kept


def test_a_number_from_elsewhere():
    assert access.clean_mobile("+44 20 7946 0958", "United Kingdom") == "+442079460958"
    assert access.clean_mobile("12345", "United Kingdom") is None


def test_official_links():
    for good in ("https://school.example.org/staff", "school.edu.in", "office@school.edu.in"):
        assert rules.official_link(good), good
    for bad in ("I am the principal", "school", "www", "javascript:alert(1)"):
        assert not rules.official_link(bad), bad


def test_facts_of_a_word_file():
    raw = io.BytesIO()
    with zipfile.ZipFile(raw, "w") as z:
        z.writestr("word/document.xml", '<w:document><w:tbl><w:tblPr/></w:tbl><w:tbl></w:tbl><a:blip r:embed="x"/></w:document>')
    docx = next(m for m, k in rules.MIME.items() if k == "docx")
    assert rules.file_facts(raw.getvalue(), docx) == {"tables": 2, "pictures": 1}
    assert rules.file_facts(b"plain", "text/plain") == {"tables": 0, "pictures": 0}


def test_facts_of_a_pdf():
    from PIL import Image
    from reportlab.lib.utils import ImageReader
    from reportlab.pdfgen import canvas
    raw = io.BytesIO()
    c = canvas.Canvas(raw)
    c.drawImage(ImageReader(Image.new("RGB", (8, 8), "red")), 50, 50, 90, 90)
    c.showPage()
    c.drawString(50, 50, "words")
    c.save()
    assert rules.file_facts(raw.getvalue(), "application/pdf") == {"tables": None, "pictures": 1}


def test_new_look_settings_are_checked():
    assert config.validate("chat", {"text_sp": 16})["text_sp"] == 16
    assert config.validate("files", {})["show_opened"] is True
    for name, bad in (("chat", {"text_sp": 40}), ("motion", {"delete_hold_ms": 100})):
        with pytest.raises(ValueError):
            config.validate(name, bad)


@emulated
def test_every_address_is_behind_one_of_the_locks(env):  # noqa: F811
    known = [access.OPEN, access.PREVIEW, access.PREVIEW_POST, access.HOME, access.FINISH, access.COMMUNITY]
    served = {f"{m.upper()} {path.removeprefix('/v1/c')}" for path, ways in env[0].app.openapi()["paths"].items()
              if path.startswith("/v1/c/") for m in ways} - {"POST /internal/outbox"}
    assert served == set().union(*known)
    assert sum(map(len, known)) == len(served)  # in one list only


@pytest.fixture(scope="module")
def town(env):  # noqa: F811
    client, be, _ = env
    w = {n: Account(client, n, old=True) for n in ("owner", "reader", "helper")}
    w["be"], w["client"] = be, client
    assert w["reader"].put("/me/profile", {"name": "Asha Devi Rao", "username": "asha_reads"}).status_code == 200
    r = w["owner"].post("/communities", {"name": "Lakeside Residents", "rights_confirmed": True, "role": "Staff"})
    w["cid"] = r.json()["community"]["id"]
    text = b"Water comes at six in the morning."
    r = w["owner"].post(f"/communities/{w['cid']}/publications", {
        "kind": "file", "file_name": "Water timings.txt", "mime": "text/plain", "size": len(text),
        "sha256": hashlib.sha256(text).hexdigest()})
    w["pid"] = r.json()["publication"]["id"]
    be.write_blob(f"communities/{w['cid']}/publications/{w['pid']}/original", text, "text/plain")
    assert w["owner"].post(f"/publications/{w['pid']}/publish").status_code == 200
    yield w
    be.db.collection("config").document("switches").delete()
    config.invalidate()


def _gate(w, on):
    if on:  # running a community gives no way in, so an admin allowed this owner
        access.set_community(w["be"].db, w["owner"].uid, True, "staff")
    w["be"].db.collection("config").document("switches").set({"premium_gate": on})
    config.invalidate()


@emulated
def test_details_start_from_what_is_known_and_ask_for_the_rest(town):
    r = town["reader"]
    d = r.get("/me/details").json()
    assert d["first_name"] == "Asha" and d["last_name"] == "Devi Rao" and d["country"] == "India"
    assert d["missing"] == ["mobile", "state", "city"] and d["complete"] is False and "Karnataka" in d["states"]

    bad = r.put("/me/details", {"mobile": "1234567890", "state": "Atlantis", "city": "Mysuru"})
    assert bad.status_code == 422 and set(bad.json()["detail"]["fields"]) == {"mobile", "state"}
    assert r.get("/me/details").json()["city"] == ""  # nothing is half saved

    done = r.put("/me/details", {k: GIVEN[k] for k in ("mobile", "state", "city")})
    assert done.status_code == 200 and done.json()["complete"] and done.json()["missing"] == []
    assert done.json()["mobile"] == "+919845012367" and done.json()["state"] == "Karnataka"
    assert r.get("/me/profile").json()["name"] == "Asha Devi Rao"
    assert "9845012367" not in town["helper"].get("/people/asha_reads").text


@emulated
def test_the_place_shows_only_when_the_person_turns_it_on(town):
    from smartcloud.communities import api
    r, db = town["reader"], town["be"].db
    assert r.put("/me/details", GIVEN).status_code == 200
    me = lambda: db.collection("users").document(r.uid).get().to_dict()
    assert r.get("/me/details").json()["show_place"] is False and access.place_of(me()) is None
    assert r.put("/me/place", {"show": True}).json() == {"show_place": True}
    assert r.get("/me/details").json()["show_place"] is True
    assert access.place_of(me()) == f"{GIVEN['city']}, India"
    db.collection("communities").document("own_place").set({"status": "active", "personal": True, "owner_uid": r.uid})
    assert api._post_top(db, "own_place")["place"] == f"{GIVEN['city']}, India"
    r.put("/me/place", {"show": False})
    assert api._post_top(db, "own_place")["place"] is None
    db.collection("communities").document("own_place").delete()


@emulated
def test_the_google_name_and_email_are_kept(env):  # noqa: F811
    client, be, _ = env
    from smartcloud.communities.api import Caller
    who = Caller("g1", False, False, email="meera@example.test", name="Meera Joshi", provider="google.com")
    d = access.register(be.db, who, {})
    assert (d["first_name"], d["last_name"], d["email"], d["source"]) == ("Meera", "Joshi", "meera@example.test", "google.com")
    kept = be.db.collection("users").document("g1").get().to_dict()["registration"]
    assert kept["email"] == "meera@example.test" and "photo" not in " ".join(kept)


@emulated
def test_the_lock(town):
    owner, reader, helper, pid, cid = (town[k] for k in ("owner", "reader", "helper", "pid", "cid"))
    code = lambda r: (r.status_code, r.json()["detail"]["code"] if r.status_code == 403 else None)  # noqa: E731
    # Off: nothing changes for anyone.
    assert helper.get("/posts").status_code == 200 and helper.get("/discover").status_code == 200
    _gate(town, True)
    try:
        # No details: no posts, whatever the address. My own things still work.
        for path in ("/feed", "/me/activity", f"/publications/{pid}", f"/publications/{pid}/download", "/discover"):
            assert code(helper.get(path)) == (403, "details_needed"), path
        for path in ("/me/profile", "/me/saves", "/me/inbox", "/app/look", "/me/details"):
            assert helper.get(path).status_code == 200, path
        assert helper.get("/app/look").json()["plan"] == {"premium_gate": True, "signed_up": False, "details": False,
                                                          "home": False, "community": False, "preview_posts": 20}
        # Details given: Home is open at once, Community isn't.
        r = helper.put("/me/details", {k: v for k, v in GIVEN.items() if k != "mobile"})  # the number may stay empty
        assert r.status_code == 200 and r.json()["complete"] and r.json()["mobile"] == ""
        assert helper.get("/posts").status_code == 200 and helper.get(f"/publications/{pid}").status_code == 200
        assert helper.put(f"/publications/{pid}/save?file=0").status_code == 200
        for r in (helper.get("/discover"), helper.get(f"/communities/{cid}"), helper.put(f"/communities/{cid}/follow"),
                  helper.post("/communities", {"name": "Helpers"}), helper.get("/people?q=asha")):
            assert code(r) == (403, "community_closed")
        # An admin allows it, then takes it away.
        access.set_community(town["be"].db, helper.uid, True, "staff")
        assert helper.get("/discover").status_code == 200 and helper.put(f"/communities/{cid}/follow").status_code == 200
        access.set_community(town["be"].db, helper.uid, False, "staff")
        assert code(helper.get("/discover")) == (403, "community_closed")
        assert helper.delete(f"/communities/{cid}/follow").status_code == 200  # letting go always works
        # The owner was let in before the switch went on, and gives details like everyone.
        assert code(owner.get(f"/communities/{cid}")) == (403, "details_needed")
        assert owner.put("/me/details", GIVEN).status_code == 200
        assert owner.get(f"/communities/{cid}").json()["your_role"] == "Staff"
    finally:
        _gate(town, False)


@emulated
def test_home_shows_a_few_posts_before_the_details(town):
    """The newest ones, as many as Console allows; the server stops there, whatever the app asks for."""
    owner, cid, db = town["owner"], town["cid"], town["be"].db
    guest = Account(town["client"], "looker", old=True)
    for i in range(3):
        r = owner.post(f"/communities/{cid}/publications", {"kind": "text", "text": f"Parking notice number {i}"})
        assert owner.post(f"/publications/{r.json()['publication']['id']}/publish").status_code == 200
    db.collection("config").document("access").set({"preview_posts": 2})
    _gate(town, True)
    try:
        page = guest.get("/posts", params={"limit": 60}).json()
        assert [p["title"] for p in page["items"]] == ["Parking notice number 2", "Parking notice number 1"]
        assert page["locked"] is True and page["next_before"] is None
        older = page["items"][-1]["published_at"]
        assert guest.get("/posts", params={"before": older}).json() == {"items": [], "next_before": None, "locked": True}
        shown = page["items"][0]["id"]
        for tap in (guest.get(f"/publications/{shown}"), guest.get(f"/publications/{shown}/download"),
                    guest.put(f"/publications/{shown}/save"), guest.put(f"/publications/{shown}/useful")):
            assert tap.status_code == 403 and tap.json()["detail"]["code"] == "details_needed"
        assert guest.get(f"/publications/{shown}/cover").status_code == 404  # let through; a text post has no picture
        assert guest.post(f"/publications/{shown}/discussions", {"passage": "b0", "text": "Which side?"}).status_code == 403
        assert guest.get(f"/publications/{town['pid']}/cover").status_code == 403  # not one of the posts Home showed
        # Another hashtag gives nothing new, and a newer post doesn't push out the ones already shown.
        assert guest.get("/posts", params={"keywords": "hyderabad"}).json()["items"] == []
        r = owner.post(f"/communities/{cid}/publications", {"kind": "text", "text": "Parking notice number 3"})
        assert owner.post(f"/publications/{r.json()['publication']['id']}/publish").status_code == 200
        again = guest.get("/posts").json()
        assert [p["id"] for p in again["items"]] == [p["id"] for p in page["items"]] and again["locked"] is True
        assert guest.put("/me/details", GIVEN).status_code == 200
        rest = guest.get("/posts", params={"before": older}).json()
        assert rest["items"] and rest["locked"] is False
        r = guest.post(f"/publications/{shown}/discussions", {"passage": "b0", "text": "Which side?"})
        assert r.status_code == 201 and r.json()["discussion"]["name"] == f"{GIVEN['first_name']} {GIVEN['last_name']}"
    finally:
        db.collection("config").document("access").delete()
        _gate(town, False)


@emulated
def test_three_communities_in_all(town):
    who = Account(town["client"], "maker")
    made = [who.post("/communities", {"name": n, "kind": "club"}) for n in ("Hill Walkers", "Chess Evenings", "Lake Rowers", "Stamp Swap")]
    assert [r.status_code for r in made] == [201, 201, 201, 429]
    town["be"].db.collection("communities").document(made[0].json()["community"]["id"]).update({"status": "removed"})
    assert who.post("/communities", {"name": "Stamp Swap"}).status_code == 429


@emulated
def test_questions_and_answers_send_an_alert(town):
    owner, reader, cid = town["owner"], town["reader"], town["cid"]
    qid = reader.post(f"/communities/{cid}/questions", {"text": "When is the next meeting?"}).json()["question"]["id"]
    new = [i for i in owner.get("/me/inbox?every=true").json()["items"] if i["kind"] == "new_question"]
    assert [i["community_id"] for i in new] == [cid] and "meeting" not in str(new)
    assert not [i for i in owner.get("/me/inbox").json()["items"] if i["kind"] == "new_question"]  # apps before 22 Dec
    for text in ("On Sunday.", "On Sunday at ten."):
        assert owner.post(f"/questions/{qid}/answer", {"text": text}).status_code == 200
    got = [i for i in reader.get("/me/inbox?every=true").json()["items"] if i["kind"] == "question_answer"]
    assert len(got) == 1 and got[0]["title"] == "Lakeside Residents"
    assert "question_answer" in [d["type"] for d in _pushes(town)]


def _pushes(w):
    return [s.to_dict()["data"] for s in w["be"].db.collection("outbox").stream()]


@emulated
def test_doubts_and_numbers_on_your_own_profile(town):
    owner, reader, cid, pid = (town[k] for k in ("owner", "reader", "cid", "pid"))
    assert reader.put(f"/communities/{cid}/follow").status_code == 200
    before = owner.get("/me/doubts").json()["total"]
    r = reader.post(f"/publications/{pid}/discussions", {"passage": "b0", "text": "Is it six every day?"})
    assert r.status_code == 201
    at = reader.get("/me/profile").json().get("username")
    said = owner.get(f"/publications/{pid}/discussions").json()["items"]
    assert r.json()["discussion"]["username"] == at and said[-1]["username"] == at  # shown as @username
    mine = owner.get("/me/doubts").json()
    assert at and mine["items"][0]["username"] == at
    assert mine["total"] == before + 1 and mine["items"][0]["community_id"] == cid and mine["items"][0]["answer"] is None
    assert reader.get("/me/doubts").json()["items"] == []
    row = next(x for x in owner.get("/me/analytics").json()["communities"] if x["id"] == cid)
    assert row["joined"]["this_week"] == 1


@emulated
def test_saves_are_counted_for_each_file(town):
    reader, pid = town["reader"], town["pid"]
    file = lambda: reader.get(f"/publications/{pid}").json()["publication"]["files"][0]  # noqa: E731
    before = file()["saves"]
    assert (file()["tables"], file()["pictures"]) == (0, 0)
    for _ in range(2):
        assert reader.put(f"/publications/{pid}/save?file=0").status_code == 200
    assert file()["saves"] == before + 1
    assert reader.delete(f"/publications/{pid}/save?file=0").status_code == 200
    assert file()["saves"] == before


@emulated
def test_the_official_link_is_a_link(town):
    r = town["reader"].post("/communities", {"name": "Proofless Club", "proof": "trust me"})
    assert r.status_code == 422 and re.search("website", r.text)


def _nested_pdf(depth: int) -> bytes:
    """One page whose drawing holds itself many times over, a few levels deep."""
    n, objs = 3 + depth, [b"<</Type/Catalog/Pages 2 0 R>>", b"<</Type/Pages/Kids[3 0 R]/Count 1>>",
                          b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]/Contents 4 0 R/Resources<</XObject<</X 5 0 R>>>>>>",
                          b"<</Length 5>>stream\n/X Do\nendstream"]
    for i in range(depth):
        last = i == depth - 1
        body = b"BT /F 9 Tf (words) Tj ET " * 10 if last else b"/X Do " * 10
        res = b"<</Font<</F<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>>>>>" if last else b"<</XObject<</X %d 0 R>>>>" % (6 + i)
        objs.append(b"<</Type/XObject/Subtype/Form/BBox[0 0 200 200]/Resources%s/Length %d>>stream\n%s\nendstream" % (res, len(body), body))
    out = b"%PDF-1.4\n" + b"".join(b"%d 0 obj%s\nendobj\n" % (i + 1, o) for i, o in enumerate(objs))
    return out + b"trailer<</Root 1 0 R/Size %d>>\n%%%%EOF\n" % (n + 2)


def test_a_pdf_that_grows_without_end_is_stopped(monkeypatch):
    import time

    import pytest

    from smartcloud.communities import pdfread, rules
    assert "words" in rules.extract_blocks(_nested_pdf(2), "application/pdf")[0]["text"]
    start = time.time()
    with pytest.raises(ValueError):
        rules.extract_blocks(_nested_pdf(9), "application/pdf")
    assert time.time() - start < pdfread.WALL_SECONDS + 5
    assert rules.extract_blocks(_nested_pdf(2), "application/pdf")  # the next file is read as usual
