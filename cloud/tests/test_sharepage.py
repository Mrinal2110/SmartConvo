"""A shared link in a browser: what anyone may see without the app, and what stays shut."""

import pytest

from test_anyone_posts import PAGE, crowd, emulated, png, post  # noqa: F401
from test_communities import env  # noqa: F401

ANDROID = {"User-Agent": "Mozilla/5.0 (Linux; Android 15; Pixel 8) Chrome/140"}


@pytest.fixture(autouse=True)
def calm(env):  # noqa: F811
    from smartcloud import app as server

    async def through() -> None: ...
    server.app.dependency_overrides[server.light] = through
    yield
    server.app.dependency_overrides.pop(server.light)


@emulated
def test_a_post_has_a_page_without_the_app(crowd):  # noqa: F811
    ravi, web = crowd["ravi"], crowd["client"]
    pid, r = post(ravi, ("Rain.html", "text/html", PAGE), ("more.html", "text/html", PAGE + b"<!-- 2 -->"), description='Rain <script>alert("x")</script> & glass')
    assert r.status_code == 200, r.text
    r = web.get(f"/p/{pid}", headers=ANDROID)
    assert r.status_code == 200 and "Rain &lt;script&gt;" in r.text and "<script" not in r.text and "javascript:" not in r.text
    assert "default-src 'none'" in r.headers["content-security-policy"] and r.headers["x-robots-tag"] == "noindex"
    p = crowd["be"].db.collection("publications").document(pid).get().to_dict()
    assert p["personal"] and f"<b>@{p['community_handle']}</b>" in r.text and p["community_name"] not in r.text  # a person: their @username
    assert "2 files, starting with Rain" in r.text and "Web page" in r.text  # no picture yet: the kind stands there
    assert f"intent://post/{pid}#Intent;scheme=folenzo;package=com.folenzo.app;" in r.text
    assert "intent:" not in web.get(f"/p/{pid}").text  # a computer or an iPhone can't open that
    assert "isn't on this device" in web.get(f"/p/{pid}?app=none").text
    font = web.get("/p-font/headline.woff2")  # the page's own type comes from here, not from another site
    assert font.content[:4] == b"wOF2" and font.headers["content-type"] == "font/woff2" and "https://fonts" not in r.text
    assert web.get("/p-font/other.woff2").status_code == 404
    # Nothing private is on it.
    assert ravi.uid not in r.text and "storage" not in r.text and "@example" not in r.text
    assert web.get(f"/p/{pid}/still").status_code == 404
    put = ravi.client.put(f"/v1/c/publications/{pid}/cover", headers={**ravi.h(), "Content-Type": "image/png"}, content=png())
    assert put.status_code == 200 and f'src="/p/{pid}/still"' in web.get(f"/p/{pid}").text
    still = web.get(f"/p/{pid}/still")
    assert still.content == png() and still.headers["content-type"] == "image/png" and still.headers["x-content-type-options"] == "nosniff"


@emulated
def test_only_a_published_post_has_a_page(crowd):  # noqa: F811
    db, ravi, web = crowd["be"].db, crowd["ravi"], crowd["client"]
    pid, r = post(ravi, ("Rain.html", "text/html", PAGE + b"<!-- 3 -->"))
    assert r.status_code == 200
    ravi.client.put(f"/v1/c/publications/{pid}/cover", headers={**ravi.h(), "Content-Type": "image/png"}, content=png())
    ref = db.collection("publications").document(pid)
    for status in ("draft", "waiting", "private", "hidden", "removed"):
        ref.update({"status": status})
        assert [web.get(f"/p/{pid}{x}").status_code for x in ("", "/still")] == [404, 404], status
    ref.update({"status": "ready"})
    page = db.collection("communities").document(ref.get().to_dict()["community_id"])
    page.update({"status": "hidden"})
    assert web.get(f"/p/{pid}").status_code == 404
    page.update({"status": "active"})
    assert web.get(f"/p/{pid}").status_code == 200
    for wrong in ("nosuchpost", "__x__", "a", "%2e%2e%2fsecret", "x" * 300):
        assert web.get(f"/p/{wrong}").status_code == 404


@emulated
def test_a_person_has_a_page_once_they_posted(crowd):  # noqa: F811
    db, ravi, web = crowd["be"].db, crowd["ravi"], crowd["client"]
    pid, r = post(ravi, ("Rain.html", "text/html", PAGE + b"<!-- 4 -->"))
    assert r.status_code == 200
    p = db.collection("publications").document(pid).get().to_dict()
    at = p["community_handle"]
    page = web.get(f"/u/{at}", headers=ANDROID)
    assert page.status_code == 200 and f"@{at}" in page.text and "on folenzo" in page.text
    assert f"intent://person/{at}#Intent;scheme=folenzo;" in page.text and page.headers["x-robots-tag"] == "noindex"
    assert p["community_name"] not in page.text and ravi.uid not in page.text and "@example" not in page.text  # the @username alone
    assert "isn't on this device" in web.get(f"/u/{at}?app=none").text
    for s in db.collection("publications").stream():
        s.reference.update({"status": "hidden"})
    assert [web.get(f"/u/{u}").status_code for u in (at, "nobody_here", "No<b>")] == [404, 404, 404]
