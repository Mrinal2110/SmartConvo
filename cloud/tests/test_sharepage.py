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
    assert crowd["be"].db.collection("publications").document(pid).get().to_dict()["community_name"] in r.text
    assert "2 files, starting with Rain" in r.text and "Web page" in r.text  # no picture yet: the kind stands there
    assert f"intent://post/{pid}#Intent;scheme=dore;package=app.smartconvo;" in r.text
    assert "intent:" not in web.get(f"/p/{pid}").text  # a computer or an iPhone can't open that
    assert "isn't on this device" in web.get(f"/p/{pid}?app=none").text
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
