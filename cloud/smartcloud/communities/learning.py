"""Community check: learn from what publishers share and what readers ask about it.

Bru (18 Dec): documents published in Community may be used fully to learn, test and answer. This module turns
them into a test set for the phone's engine, with no user's private files involved:

- every ready publication's file (or text) is written to a folder,
- every private note (a question the phone could not answer from that publication) whose publisher replied
  becomes a test question, with the reply as the answer key ("=reply" in accuracy.tsv),
- for each such question, the server's own check is run twice, with and without the small reader model, so we
  can see whether the model finds answers plain word matching misses (the reader's TEST FIRST).

The engine then runs over the folder (`RealDocumentsTest` accuracy check, same scoring as the phone) and the
report goes to a private place in the project's bucket. Askers are never named: only the question is kept, and
it was already redacted (email, phone, Aadhaar, PAN, card numbers) when the note was made.

Run: python -m smartcloud.communities.learning <out_dir>   (needs read access to Firestore and the bucket)
"""

import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

from . import rules

EXT = {"pdf": "pdf", "txt": "txt", "docx": "docx", "jpg": "jpg", "png": "png"}
# The engine on a computer reads these; photos need the phone's OCR and are only counted.
ENGINE_READS = {"pdf", "txt", "docx"}


@dataclass
class Export:
    documents: int = 0
    photos: int = 0
    missing: int = 0
    questions: int = 0
    unanswered_notes: int = 0
    reader: dict = field(default_factory=lambda: {"notes": 0, "found_with_reader": 0, "found_without_reader": 0,
                                                  "reader_matches_reply": 0})
    rows: list[str] = field(default_factory=list)

    def summary(self) -> dict:
        return {k: v for k, v in self.__dict__.items() if k != "rows"}


def tsv_cell(s: str) -> str:
    """One line, no tabs: a cell of accuracy.tsv."""
    return " ".join(str(s or "").replace("\t", " ").split())


def figures(s: str) -> set[str]:
    return {f.replace(",", "") for f in re.findall(r"\d[\d,]*(?:\.\d+)?", s or "")}


def reply_supported(answer: str, reply: str) -> bool:
    """Does an answer agree with the publisher's reply? Either may add context the other lacks, so the figures of
    one must all be in the other (and they share at least one); without figures, most of the longer words of the
    shorter one must be in the other. The engine's AccuracyCheck uses the same rule."""
    if not (answer or "").strip() or not (reply or "").strip():
        return False
    a, r = figures(answer), figures(reply)
    if a and r:
        return a <= r or r <= a
    if a or r:
        return False
    wa = set(re.findall(r"[a-z]{4,}", answer.lower()))
    wr = set(re.findall(r"[a-z]{4,}", reply.lower()))
    small = min(len(wa), len(wr))
    return small > 0 and len(wa & wr) >= 0.6 * small


def build(publications: list[tuple[str, dict]], notes_by_pub: dict[str, list[dict]], read_file, read_blocks,
          out: Path, reader=None) -> Export:
    """Writes the documents and accuracy.tsv into [out]. [read_file](p) gives a publication's bytes (None if gone),
    [read_blocks](pid, p) the server's stored text blocks, [reader] the optional model reader."""
    exp = Export()
    out.mkdir(parents=True, exist_ok=True)
    exp.rows.append("# Community check: questions readers asked that the phone couldn't answer, with the publisher's reply as the key.")
    exp.rows.append("document\tquestion\tphrase\tpage")
    for pid, p in publications:
        if p.get("status") != "ready" or p.get("demo"):  # made-up seed data never feeds the learning loop
            continue
        if p.get("kind") == "text":
            kind, data = "txt", (p.get("text") or "").encode()
        else:
            kind = rules.MIME.get(p.get("mime") or "")
            data = read_file(p) if kind else None
        if not kind or not data:
            exp.missing += 1
            continue
        name = f"{pid}.{EXT[kind]}"
        (out / name).write_bytes(data)
        if kind not in ENGINE_READS:
            exp.photos += 1
            continue
        exp.documents += 1
        blocks = None
        for n in notes_by_pub.get(pid, []):
            reply, question = n.get("reply"), n.get("question")
            if not question:
                continue
            if not reply:
                exp.unanswered_notes += 1
                continue
            exp.questions += 1
            exp.rows.append(f"{name}\t{tsv_cell(question)}\t={tsv_cell(reply)}\t")
            # The reader's TEST FIRST: does the model find answers that plain word matching doesn't?
            if blocks is None:
                blocks = read_blocks(pid, p) or []
            exp.reader["notes"] += 1
            plain = rules.judge_question(question, p.get("title", ""), blocks, read=None)
            if plain.get("verdict") == "found":
                exp.reader["found_without_reader"] += 1
            if reader is not None:
                with_model = rules.judge_question(question, p.get("title", ""), blocks, read=reader)
                if with_model.get("verdict") == "found":
                    exp.reader["found_with_reader"] += 1
                    if reply_supported(with_model.get("answer", ""), reply):
                        exp.reader["reader_matches_reply"] += 1
    (out / "accuracy.tsv").write_text("\n".join(exp.rows) + "\n", encoding="utf-8")
    (out / "export-summary.json").write_text(json.dumps(exp.summary(), indent=2), encoding="utf-8")
    return exp


def main(out_dir: str) -> None:
    from . import backend
    be = backend.get()
    db = be.db
    pubs = [(s.id, s.to_dict()) for s in db.collection("publications").where("status", "==", "ready").stream()]
    notes: dict[str, list[dict]] = {}
    for s in db.collection("notes").stream():
        n = s.to_dict()
        notes.setdefault(n.get("publication_id"), []).append(n)

    def read_file(p: dict) -> bytes | None:
        return be.read_blob(p["storage_path"], rules.MAX_FILE) if p.get("storage_path") else None

    def read_blocks(pid: str, p: dict) -> list[dict]:
        raw = be.read_blob(f"communities/{p['community_id']}/publications/{pid}/blocks.json", 50 * 1024 * 1024)
        return json.loads(raw) if raw else []

    reader = None
    try:
        from .. import reader as model
        if model.available():
            reader = model.read
    except Exception:
        reader = None
    exp = build(pubs, notes, read_file, read_blocks, Path(out_dir), reader)
    # Numbers only: the documents and questions stay in the folder, never in logs.
    print(json.dumps(exp.summary()))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "community-check")
