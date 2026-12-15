import httpx
import jwt
import pytest
from cryptography.hazmat.primitives.asymmetric import rsa
from fastapi.testclient import TestClient

from smartcloud import app as appmod
from smartcloud.auth import check_app
from smartcloud.knowledge import Knowledge, valid_term

client = TestClient(appmod.app)
DOC = {"X-SC-Consent": "document,question"}


def test_health():
    assert client.get("/healthz").json() == {"ok": True}
    assert client.get("/health").json() == {"ok": True}


def test_consent_required():
    r = client.post("/v1/verify", json={"answer": "a", "evidence": ["a"]})
    assert r.status_code == 403
    r = client.post("/v1/verify", json={"answer": "Rent is Rs 500", "evidence": ["Rent: Rs 500"]}, headers=DOC)
    assert r.json()["verdict"] == "supported"


def test_research_route():
    body = {"question": "how much does the tenant pay",
            "blocks": [{"id": "a", "text": "The lessee pays Rs 9,000 monthly"}, {"id": "b", "text": "Pets are not allowed"}]}
    r = client.post("/v1/research", json=body, headers=DOC)
    assert r.json()["hits"][0]["block_id"] == "a"


def test_recover_route(fixtures):
    files = {"file": ("x.pdf", (fixtures / "typed.pdf").read_bytes(), "application/pdf")}
    r = client.post("/v1/recover", files=files, data={"first_page": "1", "last_page": "1"},
                    headers={**DOC, "X-SC-Install": "recover-test-1"})
    assert r.status_code == 200
    assert r.json()["next_page"] == 2
    bad = client.post("/v1/recover", files={"file": ("x.txt", b"hello", "text/plain")},
                      headers={**DOC, "X-SC-Install": "recover-test-2"})
    assert bad.status_code == 415


def test_signal_needs_learning_consent():
    body = {"install": "abcdef123456", "kind": "recovered", "question": "rent for Priya?", "strategy": "wordnet:a->b"}
    assert client.post("/v1/signal", json=body, headers=DOC).status_code == 403
    assert client.post("/v1/signal", json=body, headers={"X-SC-Consent": "learning"}).status_code == 202
    stored = appmod.store().recent()[-1]
    assert stored.question == "rent for <name>?"


def test_rate_limit():
    codes = [client.post("/v1/expand", json={"question": "rent"}, headers={**DOC, "X-SC-Install": "rl-test"}).status_code
             for _ in range(15)]
    assert 429 in codes


def test_knowledge_only_sends_words():
    assert valid_term("inertia") and valid_term("security deposit")
    assert not valid_term("INV-2027-0042") and not valid_term("my account 1234")
    assert client.post("/v1/knowledge", json={"term": "acct 1234"}).status_code == 400


def test_knowledge_sources_and_fallback():
    def handler(request: httpx.Request) -> httpx.Response:
        if "wiktionary" in request.url.host:
            return httpx.Response(200, json={"en": [{"partOfSpeech": "Noun", "definitions": [
                {"definition": "The tendency of a body to <b>resist</b> change."}]}]})
        if request.url.host == "simple.wikipedia.org":
            return httpx.Response(503)
        if request.url.host == "en.wikipedia.org":
            return httpx.Response(200, json={"extract": "Inertia is a property of matter.",
                                             "content_urls": {"desktop": {"page": "https://en.wikipedia.org/wiki/Inertia"}}})
        if "nlm.nih.gov" in request.url.host:
            return httpx.Response(200, content=b'<nlmSearchResult><list><document url="https://medlineplus.gov/diabetes.html">'
                                               b'<content name="title">Diabetes</content><content name="FullSummary">'
                                               b'&lt;p&gt;Diabetes is a disease in which blood sugar is too high.&lt;/p&gt;</content>'
                                               b'</document></list></nlmSearchResult>')
        return httpx.Response(404)

    k = Knowledge(httpx.Client(transport=httpx.MockTransport(handler)))
    d = k.lookup("inertia", "define")[0]
    assert d["source"] == "Wiktionary" and "resist" in d["text"] and d["from_document"] is False
    e = k.lookup("inertia", "explain")[0]
    assert e["source"] == "Wikipedia"  # simple.wikipedia failed, fell back
    h = k.lookup("diabetes", "health")[0]
    assert h["source"].startswith("MedlinePlus") and "blood sugar" in h["text"]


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


def test_offline_dictionary_first(tmp_path):
    import json as _json
    path = tmp_path / "dictionary_en.json"
    path.write_text(_json.dumps({"entries": {"tenant": [{"pos": "noun", "senses": [{"gloss": "One who rents."}]}]}}))
    calls = []
    k = Knowledge(httpx.Client(transport=httpx.MockTransport(lambda r: calls.append(r) or httpx.Response(404))),
                  dictionary_file=str(path))
    assert k.lookup("Tenant", "define")[0]["text"] == "(noun) One who rents."
    assert calls == []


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
