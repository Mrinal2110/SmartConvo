import jwt
import pytest
from cryptography.hazmat.primitives.asymmetric import rsa
from fastapi.testclient import TestClient

from smartcloud import app as appmod
from smartcloud.auth import check_app

client = TestClient(appmod.app)
DOC = {"X-SC-Consent": "document,question"}


def test_health():
    assert client.get("/healthz").json() == {"ok": True}
    assert client.get("/health").json() == {"ok": True}


def test_consent_required():
    body = {"schema_version": 1, "app_version": "0.9.3", "question": "what is the total rent"}
    assert client.post("/v1/interpret", json=body).status_code == 403
    assert client.post("/v1/interpret", json=body, headers=DOC).json()["operation"] == "SUM"


def test_removed_routes_are_gone():
    for path in ("/v1/expand", "/v1/research", "/v1/read", "/v1/verify", "/v1/solve", "/v1/simplify", "/v1/recover", "/v1/knowledge"):
        assert client.post(path, json={}, headers=DOC).status_code == 404


def test_signal_needs_learning_consent():
    body = {"install": "abcdef123456", "kind": "recovered", "question": "rent for Priya?", "strategy": "wordnet:a->b"}
    assert client.post("/v1/signal", json=body, headers=DOC).status_code == 403
    assert client.post("/v1/signal", json=body, headers={"X-SC-Consent": "learning"}).status_code == 202
    stored = appmod.store().recent()[-1]
    assert stored.question == "rent for <name>?"


def test_rate_limit():
    codes = [client.post("/v1/interpret", json={"schema_version": 1, "app_version": "0.9.3", "question": "rent"},
                         headers={**DOC, "X-SC-Install": "rl-test"}).status_code
             for _ in range(15)]
    assert 429 in codes


def test_a_new_install_id_does_not_reset_the_limit():
    """The address the platform adds last counts, not what the caller writes before it."""
    def call(i, last):
        return client.post("/v1/interpret", json={"schema_version": 1, "app_version": "0.9.3", "question": "rent"},
                           headers={**DOC, "X-SC-Install": f"new-{i}", "X-Forwarded-For": f"10.0.0.{i % 250}, {last}"}).status_code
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
