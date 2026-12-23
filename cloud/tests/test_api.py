import jwt
import pytest
from cryptography.hazmat.primitives.asymmetric import rsa
from fastapi.testclient import TestClient

from smartcloud import app as appmod
from smartcloud.auth import RateLimiter, check_app, limiter

client = TestClient(appmod.app)


def test_health():
    assert client.get("/healthz").json() == {"ok": True}
    assert client.get("/health").json() == {"ok": True}


def test_removed_routes_are_gone():
    for path in ("/v1/expand", "/v1/research", "/v1/read", "/v1/verify", "/v1/solve", "/v1/simplify", "/v1/recover", "/v1/knowledge",
                 "/v1/interpret", "/v1/signal", "/v1/c/answer-reports"):
        assert client.post(path, json={}).status_code == 404
    for path in ("/admin", "/v1/packs/latest/manifest.json", "/v1/c/answer-reports"):
        assert client.get(path).status_code == 404


def _limited():
    """An address behind the same limit as the public pages (30 a minute, 10 at once)."""
    from fastapi import Depends, FastAPI
    app = FastAPI()
    app.get("/x", dependencies=[Depends(limiter(RateLimiter(per_minute=30, burst=10)))])(lambda: {"ok": True})
    return TestClient(app)


def test_rate_limit():
    c = _limited()
    codes = [c.get("/x", headers={"X-SC-Install": "rl-test"}).status_code for _ in range(15)]
    assert 429 in codes


def test_a_new_install_id_does_not_reset_the_limit():
    """The address the platform adds last counts, not what the caller writes before it."""
    c = _limited()

    def call(i, last):
        return c.get("/x", headers={"X-SC-Install": f"new-{i}", "X-Forwarded-For": f"10.0.0.{i % 250}, {last}"}).status_code
    codes = [call(i, "203.0.113.7") for i in range(140)]
    assert codes[0] != 429 and codes[-1] == 429
    assert call(1, "203.0.113.8") != 429


def test_word_text_is_read_in_one_pass():
    import io
    import time
    import zipfile

    from smartcloud.communities import rules
    word = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

    def docx(xml):
        out = io.BytesIO()
        with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
            z.writestr("word/document.xml", xml)
        return out.getvalue()
    good = docx('<w:p><w:pPr/><w:r><w:t xml:space="preserve">Late fee </w:t></w:r><w:r><w:t>is ten.</w:t></w:r></w:p><w:p w:x="1"><w:r><w:t>Pay by Friday.</w:t></w:r></w:p>')
    assert "Late fee is ten." in " ".join(b["text"] for b in rules.extract_blocks(good, word))
    began = time.monotonic()
    for xml in ("<w:p>" * 400_000, "<w:t " * 400_000, "<w:tbl" * 400_000):
        rules.extract_blocks(docx(xml), word)
        rules.file_facts(docx(xml), word)
    assert time.monotonic() - began < 5
    assert rules._word_xml(docx("a" * (rules.WORD_XML_MAX + 10))) == "a" * rules.WORD_XML_MAX


def test_app_check_token():
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)

    class FakeJwks:
        def get_signing_key_from_jwt(self, token):
            return type("K", (), {"key": key.public_key()})()

    good = jwt.encode({"iss": "https://firebaseappcheck.googleapis.com/123", "aud": ["projects/123"], "sub": "app"},
                      key, algorithm="RS256")
    assert check_app(good, "123", FakeJwks())["sub"] == "app"
    wrong = jwt.encode({"iss": "https://firebaseappcheck.googleapis.com/999", "aud": ["projects/999"]}, key,
                       algorithm="RS256")
    with pytest.raises(jwt.InvalidTokenError):
        check_app(wrong, "123", FakeJwks())


def test_appcheck_monitor_mode_lets_missing_tokens_through(monkeypatch):
    import asyncio

    import pytest
    from fastapi import HTTPException

    from smartcloud import auth
    monkeypatch.setattr(auth, "APPCHECK_PROJECT", "123")
    monkeypatch.setattr(auth, "APPCHECK_MODE", "enforce")
    with pytest.raises(HTTPException):
        asyncio.run(auth.require_app(None))
    monkeypatch.setattr(auth, "APPCHECK_MODE", "monitor")
    assert asyncio.run(auth.require_app(None)) is None
    assert asyncio.run(auth.require_app("not-a-token")) is None
