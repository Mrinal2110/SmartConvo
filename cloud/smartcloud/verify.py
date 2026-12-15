"""Answer verification: is a candidate answer supported by the evidence text?

Deterministic checks only (no model): numbers, dates, negation, exceptions/conditions, over-broad words,
and how many of the answer's content words appear in the evidence. The result says what failed and, where
the fix is safe (a dropped exception or condition), gives a corrected answer that keeps the document's words.
"""

import re
from dataclasses import dataclass, field

from .dates import find_dates, strip_dates
from .text import NEGATIONS, content_words, normalize, numbers, stem, stems, words

# Words that start an exception or condition clause in the evidence.
_CLAUSE_START = re.compile(
    r"(?:,|;|\(|\s)\s*(except(?: for)?|excluding|other than|unless|provided that|subject to|only if|if|"
    r"however|but|save for|apart from)\b(.*?)(?=[.;)]|$)", re.IGNORECASE)
_BROAD = frozenset(["all", "always", "every", "any", "never", "none", "entire", "completely", "fully"])


@dataclass
class Issue:
    kind: str
    detail: str


@dataclass
class Verdict:
    verdict: str  # "supported" | "partial" | "unsupported"
    score: float
    issues: list[Issue] = field(default_factory=list)
    corrected_answer: str | None = None
    evidence_used: int | None = None

    def as_dict(self) -> dict:
        return {
            "verdict": self.verdict,
            "score": round(self.score, 3),
            "issues": [{"kind": i.kind, "detail": i.detail} for i in self.issues],
            "corrected_answer": self.corrected_answer,
            "evidence_used": self.evidence_used,
        }


def _negated(text: str) -> bool:
    return any(w in NEGATIONS or w.endswith("n't") for w in words(text))


def _clauses(evidence: str) -> list[tuple[str, str]]:
    """(keyword, clause text) for each exception/condition clause in the evidence."""
    out = []
    for m in _CLAUSE_START.finditer(evidence):
        key = m.group(1).lower()
        body = m.group(2).strip(" ,")
        if key == "if" and len(content_words(body)) < 2:
            continue
        if content_words(body):
            out.append((key, f"{m.group(1)} {body}".strip()))
    return out


def _covered(clause: str, answer: str) -> bool:
    clause_stems, answer_stems = set(stems(clause)), set(stems(answer))
    if not clause_stems:
        return True
    return len(clause_stems & answer_stems) / len(clause_stems) >= 0.5


def _support(answer: str, evidence: str) -> float:
    a = set(stems(answer))
    if not a:
        return 1.0
    e = set(stems(evidence))
    return len(a & e) / len(a)


def _check_one(answer: str, evidence: str) -> Verdict:
    issues: list[Issue] = []

    evidence_numbers = set(numbers(strip_dates(evidence)))
    missing_numbers = [n for n in numbers(strip_dates(answer)) if n not in evidence_numbers]
    if missing_numbers:
        issues.append(Issue("number", "not in the document: " + ", ".join(missing_numbers)))

    answer_dates, evidence_dates = find_dates(answer), set(find_dates(evidence))
    missing_dates = [d for d in answer_dates if d not in evidence_dates]
    if missing_dates:
        issues.append(Issue("date", "not in the document: " + ", ".join(missing_dates)))

    if _negated(answer) != _negated(evidence):
        side = "answer" if _negated(answer) else "document"
        issues.append(Issue("negation", f"only the {side} says no/not"))

    dropped = [(key, clause) for key, clause in _clauses(evidence) if not _covered(clause, answer)]
    for key, clause in dropped:
        issues.append(Issue("exception" if key not in ("if", "only if", "provided that", "subject to")
                            else "condition", f"answer leaves out: {clause}"))

    broad = [w for w in words(answer) if w in _BROAD and w not in set(words(evidence))]
    if broad and dropped:
        issues.append(Issue("overbroad", "answer says " + ", ".join(sorted(set(broad))) +
                            " but the document has limits"))

    score = _support(answer, evidence)
    if score < 0.6:
        issues.append(Issue("support", f"only {round(score * 100)}% of the answer's key words are in the document"))

    hard = {"number", "date", "negation"}
    if any(i.kind in hard for i in issues) or score < 0.4:
        verdict = "unsupported"
    elif issues:
        verdict = "partial"
    else:
        verdict = "supported"

    corrected = None
    if verdict == "partial" and dropped and not any(i.kind in hard for i in issues):
        corrected = _with_clauses(answer, [c for _, c in dropped], broad)
    return Verdict(verdict, score, issues, corrected)


def _with_clauses(answer: str, clauses: list[str], broad: list[str]) -> str:
    text = answer.strip()
    for word in set(broad):
        if word in ("all", "every", "any", "always"):
            text = re.sub(rf"\b{word}\b\s*", "", text, count=1, flags=re.IGNORECASE)
    text = text[:1].upper() + text[1:]
    text = text.rstrip(". ")
    notes = []
    for clause in clauses:
        clause = clause.strip().rstrip(".")
        if clause.lower().startswith(("however", "but")):
            clause = clause.split(" ", 1)[1] if " " in clause else clause
        notes.append(clause[:1].lower() + clause[1:])
    return f"{text}, {'; '.join(notes)}."


def verify(answer: str, evidence: list[str]) -> Verdict:
    """Check the answer against each evidence passage and keep the best result."""
    if not answer.strip() or not evidence:
        return Verdict("unsupported", 0.0, [Issue("empty", "no answer or no evidence")])
    rank = {"supported": 2, "partial": 1, "unsupported": 0}
    best: Verdict | None = None
    for i, passage in enumerate(evidence):
        v = _check_one(answer, passage)
        v.evidence_used = i
        if best is None or (rank[v.verdict], v.score) > (rank[best.verdict], best.score):
            best = v
    # Numbers spread over several passages (e.g. a table row and its header) still count as found.
    joined = _check_one(answer, "\n".join(evidence))
    if rank[joined.verdict] > rank[best.verdict]:
        joined.evidence_used = None
        best = joined
    return best


def normalize_answer(text: str) -> str:
    return " ".join(normalize(text).split())
