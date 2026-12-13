import httpx

from smartcloud import health
from smartcloud.knowledge import Knowledge

SAMPLE = "tests/data/mplus_sample.xml"


def test_english_topics_only_and_no_site_links():
    topics = list(health.read_topics(SAMPLE))
    assert [t["title"] for t in topics] == ["Diabetes", "Fever"]
    d = topics[0]
    assert d["also_called"] == ["DM", "Diabetes mellitus"]
    assert d["summary"].startswith("Diabetes is a disease in which your blood glucose")
    assert "<" not in d["summary"]
    assert d["related"] == ["Diabetes Type 1"]
    assert "A.D.A.M" not in str(d) and "example.org" not in str(d)


def test_pack_and_synonym_candidates():
    data, candidates = health.build_health_pack(list(health.read_topics(SAMPLE)))
    assert data["attribution"] == "Source: MedlinePlus, National Library of Medicine."
    assert ("pyrexia", "fever") in {(c["from"], c["to"]) for c in candidates}
    assert all(not c["approved"] for c in candidates)


def test_knowledge_uses_offline_health_pack(tmp_path):
    import json
    data, _ = health.build_health_pack(list(health.read_topics(SAMPLE)))
    path = tmp_path / "health_en.json"
    path.write_text(json.dumps(data))
    calls = []
    k = Knowledge(httpx.Client(transport=httpx.MockTransport(lambda r: calls.append(r) or httpx.Response(404))),
                  health_file=str(path))
    r = k.lookup("pyrexia", "health")[0]
    assert r["term"] == "pyrexia" and "higher than normal" in r["text"]
    assert r["source"].startswith("MedlinePlus") and "not medical advice" in r["note"]
    assert calls == []
