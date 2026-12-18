"""Community check export: documents and replied notes become the engine's accuracy test, nothing else."""
import json

from smartcloud.communities import learning

LEASE = "Monthly rent is Rs 18,000. A late fee of Rs 500 applies after the 5th. Notice period is two months."


def pubs():
    return [
        ("p1", {"status": "ready", "kind": "text", "text": LEASE, "title": "Lease terms", "community_id": "c1"}),
        ("p2", {"status": "ready", "kind": "file", "mime": "image/jpeg", "storage_path": "x/p2", "title": "Photo", "community_id": "c1"}),
        ("p3", {"status": "withdrawn", "kind": "text", "text": "gone", "title": "Old", "community_id": "c1"}),
        ("p4", {"status": "ready", "kind": "file", "mime": "application/pdf", "storage_path": "x/p4", "title": "Lost", "community_id": "c1"}),
    ]


NOTES = {
    "p1": [
        {"question": "what\tis the late fee?", "reply": "It is Rs 500 after the 5th."},
        {"question": "is parking included?", "reply": None},
    ],
}


def test_build_writes_documents_questions_and_counts(tmp_path):
    files = {"x/p2": b"\xff\xd8\xff photo"}
    blocks = {"p1": [{"id": "b0", "text": LEASE, "page": None}]}
    exp = learning.build(pubs(), NOTES, lambda p: files.get(p["storage_path"]), lambda pid, p: blocks.get(pid, []), tmp_path)
    assert (tmp_path / "p1.txt").read_text() == LEASE
    assert (tmp_path / "p2.jpg").exists()
    assert not (tmp_path / "p3.txt").exists()
    assert (exp.documents, exp.photos, exp.missing, exp.questions, exp.unanswered_notes) == (1, 1, 1, 1, 1)
    rows = (tmp_path / "accuracy.tsv").read_text().splitlines()
    assert "p1.txt\twhat is the late fee?\t=It is Rs 500 after the 5th.\t" in rows
    assert json.loads((tmp_path / "export-summary.json").read_text())["questions"] == 1
    assert exp.reader["notes"] == 1


def test_reader_comparison_counts_answers_that_match_the_reply(tmp_path):
    def fake_reader(question, passages):
        return {"answer": {"text": "Rs 500", "passage": 0, "start": 0, "end": 6, "margin": 5.0}}
    blocks = {"p1": [{"id": "b0", "text": LEASE, "page": None}]}
    exp = learning.build(pubs()[:1], NOTES, lambda p: None, lambda pid, p: blocks[pid], tmp_path, reader=fake_reader)
    assert exp.reader["found_with_reader"] == 1
    assert exp.reader["reader_matches_reply"] == 1


def test_reply_supported():
    assert learning.reply_supported("Rs 500", "It is Rs 500 after the 5th.")
    assert not learning.reply_supported("Rs 18,000", "It is Rs 500 after the 5th.")
    assert learning.reply_supported("A late fee of Rs 500 applies after the 5th", "Rs 500")
    assert learning.reply_supported("two months", "Notice period is two months")
    assert not learning.reply_supported("two months", "Rs 500")
    assert not learning.reply_supported("anything", "")
