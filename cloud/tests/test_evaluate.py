from pathlib import Path

import smartcloud.research as research
from smartcloud.evaluate import evaluate

QRELS = Path(__file__).parent / "data" / "book_qrels.json"


def test_search_quality_floor():
    result = evaluate(QRELS)
    assert result["recall@3"] >= 0.95, result["misses"]
    assert result["mrr"] >= 0.85


def test_expansion_beats_plain_bm25(monkeypatch):
    full = evaluate(QRELS)
    monkeypatch.setattr(research, "expand", lambda q: [])
    monkeypatch.setattr(research, "rm3_terms", lambda *a, **k: [])
    plain = evaluate(QRELS)
    assert full["mrr"] > plain["mrr"]
