"""Anybody posts (0.9.95): the page each person gets by itself, the lock, the new kinds of file, and what a hostile file
or a hostile person can't do."""

import hashlib
import io
import struct
import time
import tracemalloc
import zipfile
from datetime import datetime, timedelta, timezone
from urllib.parse import parse_qs, urlparse

import pytest

from smartcloud.communities import backend, config, rules

from test_communities import Account, env, pytestmark as emulated  # noqa: F401

GIVEN = {"first_name": "Ravi", "last_name": "Kumar", "country": "India"}
PAGE = (b"<!DOCTYPE html><html><head><title>Rain on glass</title><style>.hiddenstyle{color:red}</style></head>"
        b"<body><h1>Monsoon &amp; rain</h1><script>var secretword='<p>notshown</p>'</script><!-- <p>commented</p> -->"
        b"<p>Water drops run down the window.</p><img src=x><table><tr><td>One</td></tr></table></body></html>")


def webp(w=8, h=8) -> bytes:
    return b"RIFF" + struct.pack("<I", 22) + b"WEBPVP8X" + struct.pack("<I", 10) + bytes(4) + (w - 1).to_bytes(3, "little") + (h - 1).to_bytes(3, "little")


def gif(w=8, h=8) -> bytes:
    return b"GIF89a" + struct.pack("<HH", w, h) + bytes(20)


def png(w=8, h=8) -> bytes:
    return b"\x89PNG\r\n\x1a\n" + struct.pack(">I", 13) + b"IHDR" + struct.pack(">II", w, h) + bytes(20)


def zipped(*names, body=b"x") -> bytes:
    raw = io.BytesIO()
    with zipfile.ZipFile(raw, "w", zipfile.ZIP_DEFLATED) as z:
        for n in names:
            z.writestr(n, body)
    return raw.getvalue()


# ---------------------------------------------------------------- the rules on their own

def test_new_kinds_are_known_by_their_bytes():
    good = {"text/html": PAGE, "image/webp": webp(), "image/gif": gif(), "image/png": png(), "text/x-python": b"print('hi')\n",
            "text/javascript": b"let a = 1", "text/css": b"p{}", "application/json": b"{}", "text/markdown": b"# Hi",
            rules.UNKNOWN: zipped("sheet.xml")}
    for mime, data in good.items():
        assert rules.sniff(data, mime), mime
    program = b"MZ\x90\x00" + bytes(60)
    for mime in rules.MIME:
        assert not rules.sniff(program, mime), mime
    assert not rules.sniff(b"only words", "text/html")
    assert not rules.sniff(PAGE, "image/webp") and not rules.sniff(PAGE, "image/gif")


def test_a_small_picture_claiming_a_giant_size_is_refused():
    for make, mime, side in ((png, "image/png", 60_000), (gif, "image/gif", 60_000), (webp, "image/webp", 16_000)):
        assert rules.sniff(make(12_000, 16_000), mime)  # a 192-million-pixel phone photo is fine
        assert not rules.sniff(make(side, side), mime), mime


def test_programs_are_refused_also_inside_a_zip():
    bad = [b"\x7fELF" + bytes(20), b"dex\n035\x00", b"#!/bin/sh\nrm -rf /", b"\xca\xfe\xba\xbe" + bytes(9), zipped("AndroidManifest.xml", "classes.dex"),
           zipped("META-INF/MANIFEST.MF"), zipped("photos/cat.jpg", "photos/Setup.EXE"), zipped("a.exe. "), b"PK\x03\x04broken",
           zipped("zeros", body=bytes(rules.ZIP_MAX + 1))]
    for data in bad:
        assert not rules.sniff(data, rules.UNKNOWN), data[:12]
    assert rules.sniff(zipped("chapter1.xhtml", "META-INF/container.xml"), rules.UNKNOWN)


def test_a_web_page_gives_its_words_and_not_its_code():
    text = " ".join(b["text"] for b in rules.extract_blocks(PAGE, "text/html"))
    assert "Monsoon & rain" in text and "Water drops run down the window." in text
    for hidden in ("secretword", "notshown", "commented", "hiddenstyle"):
        assert hidden not in text
    assert rules.file_facts(PAGE, "text/html") == {"tables": 1, "pictures": 1}
    assert rules.extract_blocks(b"secret = 1", "text/x-python") == []


def test_a_web_page_made_to_be_slow_is_read_quickly():
    start = time.time()
    for unit in (b"<", b"<!--", b"<script>", b"<a ", b"&amp", b"&#", b"</", b"<p>x"):
        rules.extract_blocks(unit * (5_000_000 // len(unit)), "text/html")
        rules.sniff(unit * 1_000_000, "text/html")
    assert time.time() - start < 40


def test_a_hostile_25_mb_file_does_not_use_up_the_memory():
    """The server has 1 GB for everybody. What reading one file takes on top of the file itself stays small."""
    full = rules.MAX_FILE
    pages = [unit * (full // len(unit)) for unit in (b"<p>x", b"<img ")]
    pages += ["😀".encode() + b"<p>" + b"a" * (full - 7)]
    # Half a million empty parts, by the zip's own list; the parts themselves don't matter to who reads the list.
    entry = b"PK\x01\x02" + bytes(24) + struct.pack("<H", 1) + bytes(16) + b"a"
    n = full // len(entry) - 1
    parts = b"PK\x03\x04" + entry * n + b"PK\x05\x06" + struct.pack("<HHHHIIH", 0, 0, n % 65536, n % 65536, n * len(entry), 4, 0)
    start = time.time()
    for mime, files in (("text/html", pages), (rules.UNKNOWN, [parts])):
        for data in files:
            tracemalloc.start()
            ok = rules.sniff(data, mime)
            if mime == "text/html":
                rules.extract_blocks(data, mime)
                rules.file_facts(data, mime)
            else:
                assert not ok
            most = tracemalloc.get_traced_memory()[1]
            tracemalloc.stop()
            assert most < 150_000_000, (data[:12], most)
    assert time.time() - start < 60


def test_the_words_of_a_very_long_page_stop_at_the_limit():
    assert rules.html_text(b"plain") == "plain" and rules.html_text(b"") == ""
    assert rules.html_text(b"a<SCRIPT>no</p></Script>b<svg/>c<!-- d --><b") .split() == ["a", "b", "c"]
    assert len(rules.html_text(b"<p>" + b"word " * 2_000_000)) <= rules.TEXT_MAX
    assert "नमस्ते" in rules.html_text("<p>नमस्ते</p>".encode())


def test_names_cannot_trick_the_person_downloading():
    assert rules.clean_name("Bill \u202efdp.exe\r\n\x00") == "Bill fdp.exe"
    assert rules.clean_name("क्\u200dष") == "क्\u200dष"  # joiners that Indian scripts need stay
    name = rules.download_name
    assert name("Rain", "text/html") == "Rain.html" and name("Rain.htm", "text/html") == "Rain.html"
    assert name("cat.jpeg", "image/jpeg") == "cat.jpg" and name("setup.exe", "text/html") == "setup.exe.html"
    assert name("../../etc/passwd", "text/plain") == "etc passwd.txt"
    assert name("Budget", rules.UNKNOWN, "Budget.xlsx") == "Budget.xlsx" and name("x", rules.UNKNOWN, "x.EXE") == "x.file"
    assert name("", "application/pdf") == "file.pdf" and len(name("a" * 500, "application/pdf")) == 104


def test_the_signed_link_itself_makes_a_page_a_download(monkeypatch):
    """The real signing, with a made-up key: the download order is inside the signature."""
    import google.auth
    from cryptography.hazmat.primitives import serialization
    from cryptography.hazmat.primitives.asymmetric import rsa
    from google.auth import credentials
    from google.cloud import storage
    from google.oauth2 import service_account
    key = rsa.generate_private_key(65537, 2048).private_bytes(
        serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()).decode()
    who = service_account.Credentials.from_service_account_info(
        {"client_email": "a@b.test", "token_uri": "https://x.test", "private_key": key})
    monkeypatch.delenv("STORAGE_EMULATOR_HOST", raising=False)

    class Fake:
        token = None
        service_account_email = None

        def refresh(self, _):
            pass
    monkeypatch.setattr(google.auth, "default", lambda scopes=None: (Fake(), "p"))
    monkeypatch.setattr(backend, "SIGNER_EMAIL", "")
    be = backend.Backend.__new__(backend.Backend)
    be.bucket = storage.Client(project="p", credentials=who).bucket("b")
    assert isinstance(who, credentials.Signing)
    q = parse_qs(urlparse(be.file_url("some/path", 'Rain "x"\r\nSet-Cookie: a.html', "text/html")).query)
    assert q["response-content-type"] == ["application/octet-stream"] and "X-Goog-Signature" in q
    order = q["response-content-disposition"][0]
    assert order.startswith('attachment; filename="') and "\r" not in order and "\n" not in order and order.count('"') == 2
    assert parse_qs(urlparse(be.file_url("p", "हिन्दी", "application/pdf")).query)["response-content-type"] == ["application/pdf"]
    url, headers = be.upload_url("some/path", "text/html", 10)
    assert headers["Content-Type"] == "application/octet-stream" and "content-type" in url.lower()


# ---------------------------------------------------------------- against the emulators

def start(who, *files, **more):
    """files: (name, mime, bytes). Returns the answer of POST /me/publications."""
    row = lambda f: {"mime": f[1], "size": len(f[2]), "sha256": hashlib.sha256(f[2]).hexdigest()}  # noqa: E731
    return who.post("/me/publications", {"kind": "file", "file_name": files[0][0], **row(files[0]),
                                         "files": [{"name": f[0], **row(f)} for f in files[1:]], **more})


def send(who, pid, *files):
    return [who.client.put(f"/v1/c/publications/{pid}/content?file={i}", headers=who.h(), content=f[2]).status_code for i, f in enumerate(files)]


def post(who, *files, **more):
    r = start(who, *files, rights_confirmed=True, **more)
    assert r.status_code == 201, r.text
    pid = r.json()["publication"]["id"]
    assert send(who, pid, *files) == [200] * len(files)
    return pid, who.post(f"/publications/{pid}/publish")


@pytest.fixture(scope="module")
def crowd(env):  # noqa: F811
    client, be, _ = env
    w = {n: Account(client, n, old=True) for n in ("ravi", "meena", "reader", "stranger")}
    w["be"], w["client"] = be, client
    for n in ("ravi", "meena"):
        assert w[n].put("/me/profile", {"name": n.title() + " Rao", "username": f"{n}_draws"}).status_code == 200
    yield w
    be.db.collection("config").document("switches").delete()
    config.invalidate()


def _gate(w, on):
    w["be"].db.collection("config").document("switches").set({"premium_gate": on})
    config.invalidate()


@emulated
def test_anyone_posts_once_their_details_are_given(crowd):
    ravi, reader = crowd["ravi"], crowd["reader"]
    file = ("Rain.html", "text/html", PAGE)
    _gate(crowd, True)
    try:
        r = start(ravi, file, rights_confirmed=True)
        assert r.status_code == 403 and r.json()["detail"]["code"] == "details_needed"
        for who in (ravi, reader):
            assert who.put("/me/details", GIVEN).status_code == 200
        pid, r = post(ravi, file, description="Rain you can watch")
        assert r.status_code == 200, r.text
        p = r.json()["publication"]
        assert p["status"] == "ready" and p["personal"] and p["title"] == "Rain" and p["mime"] == "text/html"
        assert (p["community_name"], p["community_handle"]) == ("Ravi Rao", "ravi_draws") and p["allow_saving"]
        cover = ravi.client.put(f"/v1/c/publications/{pid}/cover", headers={**ravi.h(), "Content-Type": "image/png"}, content=png())
        assert cover.status_code == 200
        # Others find it, open it, look the person up and follow them.
        assert pid in [i["id"] for i in reader.get("/posts").json()["items"]]
        assert reader.get(f"/publications/{pid}/download").status_code == 200
        page = reader.get("/people/ravi_draws").json()
        assert [i["id"] for i in page["posts"]] == [pid] and page["communities"] == [] and "9845012367" not in str(page)
        assert reader.put("/people/ravi_draws/follow").status_code == 200
        assert pid in [i["id"] for i in reader.get("/feed").json()["items"]]
        # And Community, like everything else, is open to them.
        for r in (reader.post("/communities", {"name": "Readers Club"}), ravi.get("/discover"), ravi.get("/people?q=mee")):
            assert r.status_code in (200, 201), r.text
    finally:
        _gate(crowd, False)


@emulated
def test_community_posts_are_finished_once_the_details_are_given(crowd):
    who = Account(crowd["client"], "helper", old=True)
    cid = who.post("/communities", {"name": "Terrace Garden Club"}).json()["community"]["id"]
    pid = who.post(f"/communities/{cid}/publications", {"kind": "text", "text": "Seeds on Sunday", "rights_confirmed": True}).json()["publication"]["id"]
    _gate(crowd, True)
    try:
        assert who.post(f"/publications/{pid}/publish").status_code == 403
        assert who.put("/me/details", GIVEN).status_code == 200
        assert who.post(f"/publications/{pid}/publish").status_code == 200
    finally:
        _gate(crowd, False)


@emulated
def test_every_kind_of_file_in_one_post(crowd):
    meena = crowd["meena"]
    files = [("Lamp.webp", "image/webp", webp()), ("Spin.gif", "image/gif", gif()), ("Rangoli.py", "text/x-python", b"print('Day 3')\n"),
             ("notes.md", "text/markdown", b"# Colours\n\nTurmeric yellow and indigo."), ("Rain.html", "text/html", PAGE)]
    pid, r = post(meena, *files)
    assert r.status_code == 200, r.text
    assert [f["mime"] for f in r.json()["publication"]["files"]] == [f[1] for f in files]
    for i, end in enumerate(("Lamp.webp", "Spin.gif", "Rangoli.py", "notes.md", "Rain.html")):
        d = crowd["reader"].get(f"/publications/{pid}/download?file={i}").json()
        q = parse_qs(urlparse(d["url"]).query)
        assert q["response_disposition"][0].startswith(f'attachment; filename="{end}"'), end
        assert q["response_type"] == [files[i][1] if files[i][1].startswith("image/") else "application/octet-stream"]
        assert d["sha256"] == hashlib.sha256(files[i][2]).hexdigest()
    blob = crowd["be"].bucket.get_blob(f"communities/{r.json()['publication']['community_id']}/publications/{pid}/files/4")
    assert blob.content_type == "application/octet-stream"  # never stored as a web page either


@emulated
def test_programs_cannot_be_posted(crowd):
    ravi = crowd["ravi"]
    for name in ("game.apk", "Setup.EXE", "photo.jpg.exe", "macro.docm", "x\u202egpj.exe"):
        assert start(ravi, (name, rules.UNKNOWN, b"abc"), rights_confirmed=True).status_code == 422, name
    assert start(ravi, ("a.txt", "text/plain", b"a"), ("b.scr", "text/plain", b"b"), rights_confirmed=True).status_code == 422
    assert start(ravi, ("a.exe", "application/x-msdownload", b"a"), rights_confirmed=True).status_code == 422
    # Renamed: the bytes give it away, the upload is deleted and nobody can open it.
    pid, r = post(ravi, ("Cat.pdf", rules.UNKNOWN, b"MZ\x90\x00" + bytes(50)))
    assert r.status_code == 422
    assert crowd["reader"].get(f"/publications/{pid}").status_code == 404
    page = crowd["be"].db.collection("publications").document(pid).get().to_dict()
    assert page["status"] == "failed" and crowd["be"].read_blob(page["storage_path"], 1000) is None


@emulated
def test_nobody_posts_or_changes_things_for_someone_else(crowd):
    ravi, stranger = crowd["ravi"], crowd["stranger"]
    pid, r = post(ravi, ("Mine.txt", "text/plain", b"My own words here"))
    cid = r.json()["publication"]["community_id"]
    draft = start(ravi, ("Next.txt", "text/plain", b"Not ready"), rights_confirmed=True).json()["publication"]["id"]
    body = {"kind": "text", "text": "As if I were Ravi", "rights_confirmed": True}
    assert stranger.post(f"/communities/{cid}/publications", body).status_code == 403
    assert send(stranger, draft, ("", "", b"Not ready")) == [404]
    for r in (stranger.post(f"/publications/{draft}/publish"), stranger.get(f"/publications/{draft}"), stranger.get(f"/publications/{draft}/download"),
              stranger.delete(f"/publications/{pid}"), stranger.delete(f"/publications/{pid}/files/0")):
        assert r.status_code == 404
    assert draft not in str(stranger.get("/me/publications").json()) and draft in str(ravi.get("/me/publications").json())
    assert send(ravi, pid, ("", "", b"My own words here")) == [409]  # a live file can't be swapped, not even by its owner
    # Nobody joins the page or becomes its helper.
    assert stranger.put(f"/communities/{cid}/follow").status_code == 422
    assert ravi.post(f"/communities/{cid}/admins", {"uid": stranger.uid}).status_code == 422


@emulated
def test_the_page_is_not_a_community_anywhere(crowd):
    ravi, reader = crowd["ravi"], crowd["reader"]
    post(ravi, ("One.txt", "text/plain", b"Some words to read"))
    assert ravi.get("/me/profile").json()["communities"] == [] and ravi.get("/me/profile").json()["files"] >= 1
    assert ravi.get("/me/following").json()["made"] == 0 and ravi.get("/me/following").json()["owned"] == []
    assert ravi.get("/me/totals").json()["communities_run"] == 0 and ravi.get("/me/analytics").json()["communities"] == []
    assert ravi.get("/me/analytics").json()["documents"] >= 1
    assert all(not c["personal"] for c in reader.get("/discover").json()["communities"])
    for q in ("Ravi Rao", "ravi_draws"):
        assert reader.get("/search", params={"q": q}).json()["results"] == []
    # All three communities can still be made, also one with the same name as a person.
    made = [ravi.post("/communities", {"name": n}).status_code for n in ("Ravi Rao", "Lamp Makers", "Kolam Circle", "Fourth One")]
    assert made == [201, 201, 201, 429]


@emulated
def test_a_new_name_shows_on_every_post(crowd):
    meena = crowd["meena"]
    pid, _ = post(meena, ("Two.txt", "text/plain", b"Two words more"))
    assert meena.put("/me/profile", {"name": "Meena K", "username": "meena_paints"}).status_code == 200
    p = crowd["reader"].get(f"/publications/{pid}").json()["publication"]
    assert (p["community_name"], p["community_handle"]) == ("Meena K", "meena_paints")


@emulated
def test_the_right_to_share_is_confirmed_once(crowd):
    who = Account(crowd["client"], "once", old=True)
    f = ("a.txt", "text/plain", b"Words of mine")
    assert start(who, f).status_code == 422
    assert start(who, f, rights_confirmed=True).status_code == 201
    assert start(who, f).status_code == 201


@emulated
def test_two_first_posts_at_once_make_one_page(crowd):
    from concurrent.futures import ThreadPoolExecutor
    who = Account(crowd["client"], "quick", old=True)
    with ThreadPoolExecutor(2) as pool:
        got = list(pool.map(lambda i: start(who, (f"{i}.txt", "text/plain", b"Words"), rights_confirmed=True), range(2)))
    assert [r.status_code for r in got] == [201, 201]
    assert len({r.json()["publication"]["community_id"] for r in got}) == 1


@emulated
def test_a_page_staff_took_down_takes_no_posts(crowd):
    from smartcloud.communities.api import ModerateIn, apply_moderation
    who = Account(crowd["client"], "blocked", old=True)
    pid, r = post(who, ("x.txt", "text/plain", b"Copied words"))
    apply_moderation("staff", "admin", ModerateIn(target="community", id=r.json()["publication"]["community_id"], action="remove"), via="test")
    assert crowd["reader"].get(f"/publications/{pid}").status_code == 404
    r = start(who, ("y.txt", "text/plain", b"More"))
    assert r.status_code == 403 and r.json()["detail"]["code"] == "page_closed"


@emulated
def test_unfinished_uploads_are_cleared_after_a_week(crowd):
    from smartcloud.admin.routes import purge_unfinished
    ravi, be = crowd["ravi"], crowd["be"]
    live, _ = post(ravi, ("Keep.txt", "text/plain", b"Keep these words"))
    pid = start(ravi, ("Left.txt", "text/plain", b"Left behind"), rights_confirmed=True).json()["publication"]["id"]
    assert send(ravi, pid, ("", "", b"Left behind")) == [200]
    path = be.db.collection("publications").document(pid).get().to_dict()["storage_path"]
    soon = datetime.now(timezone.utc)
    purge_unfinished(soon + timedelta(days=6))
    assert be.read_blob(path, 100)
    assert purge_unfinished(soon + timedelta(days=8)) >= 1
    assert be.read_blob(path, 100) is None and ravi.post(f"/publications/{pid}/publish").status_code == 409
    assert crowd["reader"].get(f"/publications/{live}").status_code == 200


@emulated
def test_deleting_the_account_takes_the_page_and_its_files(crowd):
    who, be = Account(crowd["client"], "leaver", old=True), crowd["be"]
    who.put("/me/profile", {"name": "Lee", "username": "lee_leaves"})
    pid, r = post(who, ("z.html", "text/html", PAGE))
    cid = r.json()["publication"]["community_id"]
    assert who.delete("/me").status_code == 200
    assert not be.db.collection("communities").document(cid).get().exists
    assert not be.db.collection("publications").document(pid).get().exists
    assert not list(be.bucket.list_blobs(prefix=f"communities/{cid}/"))


@emulated
def test_own_hashtags_up_to_five_and_posting_in_them(crowd):
    who, reader, stranger = Account(crowd["client"], "maker5", old=True), crowd["reader"], crowd["stranger"]
    who.put("/me/profile", {"name": "Tara", "username": "tara_makes"})
    make = lambda t: who.post("/me/hashtags", {"tag": t})  # noqa: E731
    assert [make(t).status_code for t in ("#TaraComics", "tara-comics", "Lamp Ideas", "kolam", "tiny games", "night sky")] == [201] * 6
    assert [i["tag"] for i in who.get("/me/hashtags").json()["items"]] == ["tara comics", "lamp ideas", "kolam", "tiny games", "night sky"]
    assert make("sixth").status_code == 429
    for bad in ("", "#", "a", "one two three four", "DoreOfficial", "<b>", "12345", "x" * 25, "a/b"):
        assert make(bad).status_code == 422, bad
    f = lambda i: (f"Page {i}.txt", "text/plain", b"Words for a comic page")  # noqa: E731
    first, r = post(who, f(1), my_hashtag="#TaraComics")
    second, _ = post(who, f(2), my_hashtag="tara comics")
    other, _ = post(who, f(3))
    p = r.json()["publication"]
    assert p["my_hashtag"] == "tara comics" and p["hashtags"][0] == "tara comics"
    assert start(who, f(4), rights_confirmed=True, my_hashtag="never made").status_code == 422
    # Someone else makes the same hashtag: finding it shows both.
    assert start(stranger, f(5), rights_confirmed=True, my_hashtag="tara comics").status_code == 422
    assert stranger.post("/me/hashtags", {"tag": "Tara Comics"}).status_code == 201
    theirs, _ = post(stranger, f(5), my_hashtag="tara comics")
    found = lambda: {i["id"] for i in reader.get("/posts", params={"keywords": "tara comics"}).json()["items"]}  # noqa: E731
    assert found() == {first, second, theirs}
    ids = lambda who, path: [i["id"] for i in who.get(path).json()["items"]]  # noqa: E731
    assert ids(reader, "/people/tara_makes/publications?hashtag=TaraComics") == [second, first] == ids(who, "/me/publications?hashtag=tara comics")
    assert ids(reader, "/people/tara_makes/publications") == [other, second, first]
    assert reader.get("/people/tara_makes").json()["hashtags"][0] == {"tag": "tara comics", "posts": 2}
    # A hashtag can't be deleted, so nothing takes its posts down in one go (Bru, 25 Dec).
    assert who.delete("/me/hashtags/tara comics").status_code in (404, 405) and found() == {first, second, theirs}
    # What a post is comes by itself: nobody makes one of these their own.
    assert make("CodePin").status_code == 422 and make("articles").status_code == 422
    assert who.delete("/me").status_code == 200
    from google.cloud.firestore import FieldFilter
    assert not list(crowd["be"].db.collection("own_hashtags").where(filter=FieldFilter("uid", "==", who.uid)).stream())


@emulated
def test_words_and_hashtags_are_settled_after_the_upload(crowd):
    meena, file = crowd["meena"], ("Lamp.txt", "text/plain", b"A brass lamp from my grandmother.")
    r = start(meena, file, rights_confirmed=True)
    pid = r.json()["publication"]["id"]
    assert send(meena, pid, file) == [200]
    typed = ["#BrassLamps", "Poem", "dore", "murder", *(f"lamp {w}" for w in ("one", "two", "three", "four", "five", "six", "seven"))]
    p = meena.post(f"/publications/{pid}/publish", {"description": "  My  lamp ", "hashtags": typed}).json()["publication"]
    assert p["description"] == "My lamp" and p["hashtags"][:3] == ["brass lamps", "poems", "lamp one"] and len(p["hashtags"]) == 9
    assert pid in [i["id"] for i in crowd["reader"].get("/posts?keywords=brass%20lamps").json()["items"]]
    assert meena.get("/me/hashtags").json()["items"] == []  # typing one on a post doesn't make it one of their five
    # Posting in one of their own; one they never made is refused and the post still waits.
    assert meena.post("/me/hashtags", {"tag": "MeenaLamps"}).status_code == 201
    pid = start(meena, file).json()["publication"]["id"]
    send(meena, pid, file)
    assert meena.post(f"/publications/{pid}/publish", {"my_hashtag": "NotMine"}).status_code == 422
    p = meena.post(f"/publications/{pid}/publish", {"hashtags": ["MeenaLamps", "art"], "my_hashtag": "MeenaLamps"}).json()["publication"]
    assert p["my_hashtag"] == "meena lamps" and p["hashtags"] == ["meena lamps", "art"]


@emulated
def test_a_deep_dark_word_cannot_be_an_own_hashtag_yet(crowd):
    who = Account(crowd["client"], "dark_maker", old=True)
    assert who.post("/me/hashtags", {"tag": "#TrueCrime"}).status_code == 422
    assert who.get("/me/hashtags").json()["items"] == []


@emulated
def test_two_hashtags_sent_at_once_still_stop_at_five(crowd):
    from concurrent.futures import ThreadPoolExecutor
    who = Account(crowd["client"], "rush", old=True)
    assert [who.post("/me/hashtags", {"tag": f"tag{i}x"}).status_code for i in range(4)] == [201] * 4
    with ThreadPoolExecutor(2) as pool:
        got = list(pool.map(lambda i: who.post("/me/hashtags", {"tag": f"last{i}x"}).status_code, range(2)))
    assert sorted(got) == [201, 429] and len(who.get("/me/hashtags").json()["items"]) == 5


@emulated
def test_the_poster_picks_the_main_file(crowd):
    files = [("style.css", "text/css", b"p{color:red}"), ("index.html", "text/html", PAGE)]
    pid, r = post(crowd["meena"], *files, main_file=1)
    assert r.json()["publication"]["main_file"] == 1
    assert start(crowd["meena"], *files, rights_confirmed=True, main_file=2).status_code == 422


@emulated
def test_posts_an_earlier_version_made_private_can_be_posted_again(crowd):
    from smartcloud.admin.routes import purge_unfinished
    from smartcloud.communities.api import ModerateIn, apply_moderation
    be, reader, stranger = crowd["be"], crowd["reader"], crowd["stranger"]
    who = Account(crowd["client"], "keeper", old=True)
    uses = lambda: (be.db.collection("hashtags").document("lamp-art").get().to_dict() or {}).get("uses", 0)  # noqa: E731
    act = lambda pid, action: apply_moderation("staff", "admin", ModerateIn(target="publication", id=pid, action=action), via="test")  # noqa: E731
    assert who.post("/me/hashtags", {"tag": "lamp art"}).status_code == 201
    pid, taken, hidden = (post(who, (f"Lamp {i}.html", "text/html", PAGE), my_hashtag="lamp art")[0] for i in range(3))
    reader.put(f"/publications/{pid}/save?file=0")
    act(taken, "remove")
    be.db.collection("publications").document(hidden).update({"status": "hidden"})
    assert uses() == 2
    # Until 0.9.96 deleting a hashtag did this to the posts in it.
    for x in (pid, taken, hidden):
        ref = be.db.collection("publications").document(x)
        now = ref.get().to_dict()["status"]
        ref.update({"my_hashtag": None, "own_hashtags": [], "kept_private": True,
                    **({"status": "private"} if now == "ready" else {"status_before_removal": "private"} if now == "removed" else {})})
    be.db.collection("own_hashtags").document(f"{who.uid}_lamp-art").delete()
    be.db.collection("hashtags").document("lamp-art").update({"uses": 1})
    # Gone for everyone else, also for someone who saved it; the owner still opens and downloads it.
    for path in ("", "/download", "/cover"):
        assert reader.get(f"/publications/{pid}{path}").status_code == 404
    assert reader.get("/me/saves").json()["items"] == [] or pid not in str(reader.get("/me/saves").json())
    assert who.get(f"/publications/{pid}/download").status_code == 200
    mine = {i["id"]: i["status"] for i in who.get("/me/publications").json()["items"]}
    assert mine == {pid: "private", taken: "removed", hidden: "hidden"}
    purge_unfinished(datetime.now(timezone.utc) + timedelta(days=30))
    assert be.read_blob(be.db.collection("publications").document(pid).get().to_dict()["storage_path"], 10_000) == PAGE
    # Staff putting something back never makes it public again.
    count = lambda: be.db.collection("communities").document(be.db.collection("publications").document(pid).get().to_dict()["community_id"]).get().to_dict()["publications"]  # noqa: E731
    had = count()
    act(taken, "restore"), act(hidden, "dismiss")
    assert count() == had - 1  # the hidden one had stayed in the page's count
    assert {be.db.collection("publications").document(x).get().to_dict()["status"] for x in (taken, hidden)} == {"private"}
    # Posting it again: only its owner, only in a hashtag they have.
    assert stranger.post(f"/me/publications/{pid}/again").status_code == 404
    assert who.post(f"/me/publications/{pid}/again", {"my_hashtag": "lamp art"}).status_code == 422
    assert who.post("/me/hashtags", {"tag": "rain"}).status_code == 201
    r = who.post(f"/me/publications/{pid}/again", {"my_hashtag": "rain"})
    assert r.status_code == 200 and r.json()["publication"]["status"] == "ready", r.text
    assert "rain" in r.json()["publication"]["hashtags"] and "lamp art" not in r.json()["publication"]["hashtags"]
    assert reader.get(f"/publications/{pid}").status_code == 200
    assert who.post(f"/me/publications/{pid}/again").status_code == 404
    # A failure on the way leaves it private, with its files.
    path = be.db.collection("publications").document(taken).get().to_dict()["storage_path"]
    be.delete_blob(path)
    assert who.post(f"/me/publications/{taken}/again").status_code == 409
    assert be.db.collection("publications").document(taken).get().to_dict()["status"] == "private"


@emulated
def test_a_name_changes_only_a_few_times_a_day(crowd):
    who = Account(crowd["client"], "nila", old=True)
    save = lambda name, username="nila_n": who.put("/me/profile", {"name": name, "username": username}).status_code  # noqa: E731
    assert save("Nila") == 200  # the first name is free
    assert [save("Nila") for _ in range(8)] == [200] * 8  # saving without a change is too
    assert [save(f"Nila {ch}") for ch in "ABCDE"] == [200] * 5
    assert save("Nila F") == 429 and save("Nila E", "nila_other") == 429
    assert who.get("/me/profile").json()["name"] == "Nila E"
    assert save("Nila E") == 200


@emulated
def test_a_page_brings_its_tools_along(crowd):
    ravi, meena, reader = crowd["ravi"], crowd["meena"], crowd["reader"]
    packet = zipped("list.json", "0")
    files = (("Tools.html", "text/html", PAGE + b"<!-- tools -->"), ("Words.txt", "text/plain", b"Rain on the roof, all night."))
    pid = start(ravi, *files, rights_confirmed=True).json()["publication"]["id"]
    put = lambda who, data, file=0, at=pid: who.client.put(f"/v1/c/publications/{at}/supplies?file={file}", headers=who.h(), content=data).status_code  # noqa: E731
    assert put(meena, packet) == 404                                # somebody else's post
    assert put(ravi, b"not a packet") == 422 and put(ravi, zipped("0")) == 422 and put(ravi, zipped("list.json", "../x")) == 422
    assert put(ravi, packet, 1) == 422 and put(ravi, packet, 2) == 404  # words bring nothing; no such file
    assert put(ravi, packet) == 200
    assert reader.get(f"/publications/{pid}/supplies").status_code == 404  # still a draft
    assert send(ravi, pid, *files) == [200, 200] and ravi.post(f"/publications/{pid}/publish").status_code == 200
    assert reader.get(f"/publications/{pid}/supplies").json()["url"] and reader.get(f"/publications/{pid}/supplies?file=1").status_code == 404
    assert put(ravi, packet) == 409                                 # a post that is out doesn't change
    be = crowd["be"]
    row = be.db.collection("publications").document(pid).get().to_dict()
    path = f"communities/{row['community_id']}/publications/{pid}/supplies-0"
    assert be.read_blob(path, 1 << 20) == packet
    assert ravi.delete(f"/publications/{pid}").status_code == 200 and be.read_blob(path, 1 << 20) is None
