import os

import pytest
from fastapi.testclient import TestClient

from smartcloud import reader

pytestmark = pytest.mark.skipif(not reader.available(), reason="reader model not downloaded (set SC_READER_DIR)")

LEASE = ["Monthly rent | Rs 18,000 | due by the 5th of each month.",
         "A late fee of Rs 500 applies if rent is paid after the due date.",
         "The lessee must give two months notice before vacating the flat."]


def test_finds_spans():
    assert reader.read("How much is the monthly rent?", LEASE)["answer"]["text"] == "Rs 18,000"
    assert reader.read("What is the late fee?", LEASE)["answer"]["text"] == "Rs 500"
    assert reader.read("How much notice before leaving?", LEASE)["answer"]["text"] == "two months"


def test_abstains_when_not_in_text():
    r = reader.read("Who is the landlord?", LEASE)
    assert r["abstain"] is True and r["answer"] is None


def test_research_with_reader():
    from smartcloud.app import app
    blocks = [{"id": f"b{i}", "text": t} for i, t in enumerate(LEASE)]
    r = TestClient(app).post("/v1/research", json={"question": "how much is the late fee", "blocks": blocks, "read": True},
                             headers={"X-SC-Consent": "document", "X-SC-Install": "reader-test"})
    out = r.json()["reader"]
    assert out["answer"]["block_id"] == "b1" and "500" in out["answer"]["text"]
