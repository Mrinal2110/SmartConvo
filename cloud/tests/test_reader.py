import os

import pytest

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
