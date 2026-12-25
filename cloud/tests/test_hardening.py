"""What a stranger with a script could try: huge calls, bombs inside files, throwaway accounts, words put where only a
passage's place belongs. The parts that need the Firebase emulators are skipped without them, as in test_communities.py.
"""

import io
import os
import struct
import zipfile

import pytest
from fastapi.testclient import TestClient

from smartcloud import admin_app
from smartcloud import app as appmod
from smartcloud.auth import MAX_BODY, MAX_FILE_BODY, MAX_PICTURE_BODY
from smartcloud.communities import rules
from test_communities import Account, env  # noqa: F401 - env is the shared fixture

emulators = pytest.mark.skipif(not os.environ.get("FIRESTORE_EMULATOR_HOST"), reason="Firebase emulators not running")
DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"


# ---------------------------------------------------------------- without Firebase

def _docx(xml: str, parts: int = 0) -> bytes:
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("word/document.xml", xml)
        for i in range(parts):
            z.writestr(f"p{i}", b"")
    return out.getvalue()


def test_a_word_file_still_reads():
    data = _docx('<w:document><w:p><w:r><w:t>Hello</w:t><w:t xml:space="preserve"> world</w:t></w:r></w:p><w:p/>'
                 "<w:tbl><w:tblPr/></w:tbl><w:p><w:t>Second</w:t></w:p><w:p></w:p><w:p><w:t>Third part</w:t></w:p></w:document>")
    assert rules.sniff(data, DOCX)
    assert [b["text"] for b in rules.extract_blocks(data, DOCX)] == ["Hello world Second", "Third part"]


def test_a_zip_with_a_huge_list_is_refused_before_it_is_opened(monkeypatch):
    data = _docx("<w:p/>", parts=30_000)
    monkeypatch.setattr(zipfile, "ZipFile", lambda *a, **k: pytest.fail("opened"))
    assert not rules.sniff(data, DOCX)
    # A second end record, saying the list is short, doesn't hide the first.
    assert not rules.sniff(data + b"PK\x05\x06" + struct.pack("<HHHHIIH", 0, 0, 1, 1, 60, 0, 0), DOCX)


def test_only_so_much_is_read_from_one_file():
    line = "word " * 500 + "\n\n"
    data = (line * (rules.MAX_FILE // len(line))).encode()
    assert sum(len(b["text"]) for b in rules.extract_blocks(data, "text/plain")) <= rules.TEXT_MAX
    # Cut in the middle of a letter of more than one byte: that letter goes, nothing fails.
    assert rules.extract_blocks("अ".encode() * rules.TEXT_MAX, "text/plain")


@pytest.mark.parametrize("name", ["dory", "dory_support", "dory_official", "dore_help"])
def test_nobody_can_call_themselves_folenzo(name):
    assert rules.handle_problem(name)
    assert rules.handle_problem(name, official=True) is None


def _limits(app) -> dict:
    """Every route that takes more than the usual body, with its limit."""
    found = {}

    def walk(routes):
        for r in routes:
            inner = getattr(r, "original_router", None) or getattr(r, "router", None)
            if inner is not None:
                walk(inner.routes)
            size = getattr(r, "max_body_size", None)
            if isinstance(size, int) and size > MAX_BODY:
                found[r.path] = size

    walk(app.routes)
    return found


def test_only_file_routes_take_big_bodies():
    limits = _limits(appmod.app)
    assert {p.removeprefix("/v1/c"): n for p, n in limits.items()} == {
        "/publications/{pid}/content": MAX_FILE_BODY, "/publications/{pid}/supplies": MAX_FILE_BODY, "/publications/{pid}/cover": MAX_PICTURE_BODY,
        "/communities/{cid}/poster": MAX_PICTURE_BODY, "/me/photo": MAX_PICTURE_BODY}


@pytest.mark.parametrize("app, path", [(appmod.app, "/v1/c/me/profile"), (admin_app.app, "/v1/admin/moderation")])
def test_a_huge_call_is_stopped_even_without_a_declared_length(app, path):
    client = TestClient(app, raise_server_exceptions=False)
    big = b'{"bio": "' + b"x" * (MAX_BODY + 10) + b'"}'
    kind = {"Content-Type": "application/json"}
    assert client.post(path, content=big, headers=kind).status_code == 413
    pulled = []

    def drip():
        for _ in range(200):
            pulled.append(1)
            yield b" " * 100_000

    assert client.post(path, content=drip(), headers=kind).status_code == 413


# ---------------------------------------------------------------- with the emulators

@pytest.fixture(scope="module")
def post(env):  # noqa: F811
    client, be, _ = env
    owner = Account(client, "hard_owner", old=True)
    cid = owner.post("/communities", {"name": "Hard To Break", "rights_confirmed": True}).json()["community"]["id"]

    def make() -> str:
        r = owner.post(f"/communities/{cid}/publications", {"kind": "text", "text": "Tides rise and fall."})
        pid = r.json()["publication"]["id"]
        assert owner.post(f"/publications/{pid}/publish").status_code == 200
        return pid

    return {"client": client, "be": be, "cid": cid, "make": make, "owner": owner}


@emulators
def test_new_accounts_cannot_take_a_post_down(post):
    pid = post["make"]()
    say = {"target": "publication", "id": pid, "reason": "spam"}
    for i in range(6):
        assert Account(post["client"], f"fresh{i}").post("/reports", say).status_code == 201
    row = post["be"].db.collection("publications").document(pid).get().to_dict()
    assert row["status"] == "ready" and row["reports"] == 6  # up, and staff see all six
    for i in range(5):
        assert Account(post["client"], f"settled{i}", old=True).post("/reports", say).status_code == 201
    assert post["be"].db.collection("publications").document(pid).get().to_dict()["status"] == "hidden"


@emulators
def test_an_unconfirmed_email_reads_but_counts_for_nothing(post, monkeypatch):
    pid = post["make"]()
    monkeypatch.delenv("SC_ALLOW_UNVERIFIED")
    a = Account(post["client"], "unconfirmed", old=True)
    for path, body in ((f"/publications/{pid}/useful", None), (f"/publications/{pid}/repost", None),
                       (f"/publications/{pid}/save", None), (f"/communities/{post['cid']}/follow", None),
                       (f"/publications/{pid}/reactions", {"passage": "b0", "kind": "loved"})):
        assert a.put(path, body).status_code == 403, path
    assert a.put(f"/publications/{pid}/view").json() == {"views": 0}
    assert a.get(f"/publications/{pid}").status_code == 200


@emulators
def test_no_words_of_your_own_where_a_passage_goes(post):
    pid = post["make"]()
    a = Account(post["client"], "advertiser", old=True)
    react, talk = f"/publications/{pid}/reactions", f"/publications/{pid}/discussions"
    assert a.put(react, {"passage": "BUY NOW", "kind": "loved"}).status_code == 422
    assert a.put(react, {"passage": "p12-b4", "kind": "loved", "label": "BUY NOW"}).status_code == 200
    assert a.get(f"/publications/{pid}/passages").json()["passages"]["p12-b4"]["label"] == ""
    assert a.post(talk, {"passage": "b0", "text": "ok", "quote": "you idiot"}).status_code == 422
    r = a.post(talk, {"passage": "b0", "text": "ok", "quote": "call 9876543210", "label": "x@example.com"})
    assert (r.json()["discussion"]["quote"], r.json()["discussion"]["label"]) == ("call [phone]", "[email]")


@emulators
def test_reactions_have_a_daily_limit(post, monkeypatch):
    from smartcloud.communities import social
    monkeypatch.setattr(social, "REACTIONS_A_DAY", 3)
    pid, a = post["make"](), Account(post["client"], "script", old=True)
    path = f"/publications/{pid}/reactions"
    codes = [a.put(path, {"passage": f"b{i}", "kind": "loved"}).status_code for i in range(4)]
    assert codes == [200, 200, 200, 429]
    assert a.put(path, {"passage": "b0", "kind": "loved", "on": False}).status_code == 200  # taking back always works


@emulators
def test_odd_ids_are_answered_not_crashed_on(post):
    a = Account(post["client"], "poker", old=True)
    for bad in ("", "a/b", "..", "\u0000"):
        assert a.post("/reports", {"target": "publication", "id": bad, "reason": "spam"}).status_code == 422
    assert a.post("/reports", {"target": "publication", "id": "__x__", "reason": "spam"}).status_code == 404
    assert a.get("/publications/__x__").status_code == 404
    assert a.get(f"/communities/{post['cid']}/publications", params={"before": "zzz"}).status_code == 422
    pin = {"kind": "text", "text": "Hello there", "pin_until": "2026-02-31"}
    assert post["owner"].post(f"/communities/{post['cid']}/publications", pin).status_code == 422
    half = post["client"].post("/v1/c/me/profile", headers={**a.h(), "Content-Type": "application/json"}, content=b'{"bio": "\\ud800"}')
    assert half.status_code == 422


@emulators
def test_a_post_is_not_refused_because_its_push_is_busy(post, monkeypatch):
    """Several posts at once reach for the same waiting pushes. Losing that race must not turn a saved post into an error."""
    from smartcloud.communities import api
    real = api._fs()

    class Busy:
        def __getattr__(self, name):
            return getattr(real, name)

        @staticmethod
        def transactional(run):
            def go(txn):
                if run.__name__ == "lease":
                    raise ValueError("Failed to commit transaction in 5 attempts.")
                return real.transactional(run)(txn)
            return go

    monkeypatch.setattr(api, "_fs", Busy)
    post["make"]()


def _pptx(slides: dict[int, str], extra: tuple[str, ...] = ()) -> bytes:
    raw = io.BytesIO()
    with zipfile.ZipFile(raw, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("ppt/presentation.xml", "<p:presentation/>")
        z.writestr("ppt/notesSlides/notesSlide1.xml", "<a:p><a:t>only for me</a:t></a:p>")
        for n, xml in slides.items():
            z.writestr(f"ppt/slides/slide{n}.xml", xml)
        for name in extra:
            z.writestr(name, b"x")
    return raw.getvalue()


def test_powerpoint_is_a_known_kind():
    kind = next(m for m, k in rules.MIME.items() if k == "pptx")
    data = _pptx({10: "<p:sld><a:p><a:t>Last</a:t></a:p></p:sld>",
                  1: "<p:sld><p:pic/><a:tbl></a:tbl><a:p><a:t>Tea</a:t><a:t> &amp; ginger</a:t></a:p><a:p><a:t>Ten days</a:t></a:p></p:sld>",
                  2: '<p:sld show="0"><a:p><a:t>Hidden slide</a:t></a:p></p:sld>'})
    assert rules.sniff(data, kind)
    # In the order of the slides, without the hidden one and without the speaker's notes.
    assert [(b["page"], b["text"]) for b in rules.extract_blocks(data, kind)] == [(1, "Tea & ginger"), (1, "Ten days"), (10, "Last")]
    assert rules.file_facts(data, kind) == {"tables": 1, "pictures": 1}
    assert not rules.sniff(_docx("<w:p/>"), kind)
    assert not rules.sniff(_pptx({1: "<p:sld/>"}, ("ppt/vbaProject.bin",)), kind)
    assert not rules.sniff(data, DOCX)
