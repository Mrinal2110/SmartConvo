import json
import time

import pytest

from smartcloud import packs
from smartcloud.privacy import scrub
from smartcloud.signals import Signal, SqliteStore


def test_scrub_removes_personal_details():
    assert scrub("What is the rent Priya Nair pays for flat 12?") == "what is the rent <name> pays for flat <n>?"
    assert scrub("Is invoice INV-2027-0042 paid? call 98765 43210") == "is invoice <id> paid? call <phone>"
    assert scrub("mail a.b@x.com") == "mail <email>"
    assert scrub("word " * 30) is None


def test_signal_rejects_bad_input():
    with pytest.raises(ValueError):
        Signal.from_request({"install": "x", "kind": "miss", "question": "hi"})
    with pytest.raises(ValueError):
        Signal.from_request({"install": "abcdef12345", "kind": "delete-all", "question": "hi"})


def _sig(install, strategy, kind="recovered", q="amount payable by tenant"):
    return Signal(install, kind, q, strategy, "lease", "en", 1, time.time())


def test_propose_needs_many_phones_and_review(tmp_path):
    store = SqliteStore(":memory:")
    for i in range(5):
        store.add(_sig(f"install{i:04d}", "wordnet:amount->sum"))
    for i in range(2):
        store.add(_sig(f"other{i:04d}xx", "synonym:flat->apartment"))
    result = packs.propose(store.recent(), min_installs=5)
    assert [(c["from"], c["to"]) for c in result["candidates"]] == [("amount", "sum")]
    assert result["candidates"][0]["approved"] is False


def test_build_sign_verify(tmp_path):
    private, public = packs.new_keypair()
    base = tmp_path / "base"
    base.mkdir()
    (base / "synonyms.json").write_text(json.dumps({"version": 1, "groups": [{"words": ["amount", "total"]}], "phrases": []}))
    (base / "recovery.json").write_text(json.dumps({"version": 1, "max_retries": 2}))
    candidates = {"candidates": [
        {"type": "wordnet", "from": "amount", "to": "sum", "approved": True},
        {"type": "synonym", "from": "flat", "to": "apartment", "approved": False},
        {"type": "spelling", "from": "tennant", "to": "tenant", "approved": True},
    ]}
    out = packs.build(base, candidates, tmp_path / "out", 2, private)
    manifest = packs.verify_pack(out, public)
    assert manifest["pack_version"] == 2
    syn = json.loads((out / "synonyms.json").read_text())
    assert syn["version"] == 2
    assert {"words": ["amount", "sum", "total"]} in syn["groups"]
    assert all("apartment" not in g["words"] for g in syn["groups"])
    assert {"from": "tennant", "to": "tenant"} in syn["phrases"]
    # Tampering is caught.
    (out / "synonyms.json").write_text("{}")
    with pytest.raises(ValueError):
        packs.verify_pack(out, public)


def test_conceptnet_only_when_reviewed(tmp_path):
    private, public = packs.new_keypair()
    base = tmp_path / "base"
    base.mkdir()
    (base / "concepts.json").write_text(json.dumps({"version": 1, "concepts": [{"name": "inertia", "cues": ["bus stops"], "terms": ["inertia"]}]}))
    cn = {"attribution": "ConceptNet 5.7, CC BY-SA 4.0", "licence": "CC BY-SA 4.0", "concepts": [
        {"name": "inertia", "cues": [], "terms": ["inertia", "newton's first law"], "approved": True},
        {"name": "gratuity", "cues": [], "terms": ["gratuity", "tip"], "approved": False}]}
    (base / "conceptnet_concepts.json").write_text(json.dumps(cn))
    out = packs.build(base, {"candidates": []}, tmp_path / "out", 3, private)
    concepts = json.loads((out / "concepts.json").read_text())
    assert concepts["attribution"].startswith("ConceptNet")
    names = {c["name"]: c for c in concepts["concepts"]}
    assert "gratuity" not in names
    assert names["inertia"]["cues"] == ["bus stops"] and "newton's first law" in names["inertia"]["terms"]
