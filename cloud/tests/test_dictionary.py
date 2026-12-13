import json
from pathlib import Path

from smartcloud import dictionary, packs

SAMPLE = str(Path(__file__).parent / "data" / "kaikki_sample.jsonl")


def test_english_pack_trimmed_and_attributed():
    data, candidates = dictionary.build_dictionary(dictionary.read_jsonl(SAMPLE), "en",
                                                   ["inertia", "tenant", "child"], max_bytes=1_000_000)
    entries = data["entries"]
    assert set(entries) == {"inertia", "tenant", "child"}  # zymurgy not in vocab, German entry skipped
    assert data["licence"] == "CC BY-SA 4.0" and "Wiktionary" in data["attribution"]
    tenant = entries["tenant"][0]
    assert tenant["synonyms"] == ["renter", "lessee"]
    assert tenant["translations"] == {"hi": ["किरायेदार"], "te": ["అద్దెదారు"]}
    assert tenant["senses"][1]["example"] == "The tenant paid the rent on time."
    assert len(entries["inertia"][0]["senses"]) == 1  # obsolete sense dropped
    assert entries["child"][0]["forms"] == ["children"]
    pairs = {(c["type"], c["from"], c["to"]) for c in candidates}
    assert ("synonym", "tenant", "renter") in pairs and ("form", "children", "child") in pairs
    assert all(c["approved"] is False for c in candidates)


def test_size_cap_keeps_most_frequent_first():
    data, _ = dictionary.build_dictionary(dictionary.read_jsonl(SAMPLE), "en", ["child", "tenant", "inertia"], max_bytes=150)
    assert list(data["entries"]) == ["child"]


def test_hindi_pack_and_signature(tmp_path):
    data, _ = dictionary.build_dictionary(dictionary.read_jsonl(SAMPLE), "hi", None, max_bytes=1_000_000)
    assert list(data["entries"]) == ["किराया"]
    private, public = packs.new_keypair()
    out = packs.write_signed(tmp_path / "dict-hi", {"dictionary_hi.json": data}, 1, private, indent=None)
    assert packs.verify_pack(out, public)["files"][0]["name"] == "dictionary_hi.json"


def test_form_candidates_become_phrases(tmp_path):
    private, _ = packs.new_keypair()
    base = tmp_path / "base"
    base.mkdir()
    (base / "synonyms.json").write_text(json.dumps({"version": 1, "groups": [], "phrases": []}))
    out = packs.build(base, {"candidates": [{"type": "form", "from": "children", "to": "child", "approved": True}]},
                      tmp_path / "o", 5, private)
    assert {"from": "children", "to": "child"} in json.loads((out / "synonyms.json").read_text())["phrases"]
