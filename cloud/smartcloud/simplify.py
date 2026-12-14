"""Explain simply: split long document sentences into short ones, each labelled with how it relates to
the main point (condition, exception, contrast, reason, time, extra detail).

The idea comes from discourse simplification (Lambda-3 DisSim: cue phrases mark clause boundaries
and the relation between them). DisSim itself is GPL-3 and needs Stanford CoreNLP (GPL-3, several GB
of RAM), so this is our own small rule set on cue words. It doesn't need a parser.

Safety rule: the split text must keep every number, date and negation of the original. Otherwise the
original sentence is returned unchanged. Nothing is reworded beyond cutting and capitalising.
"""

import re
from dataclasses import dataclass

from .dates import find_dates, strip_dates
from .text import NEGATIONS, numbers, words

_ABBREV = re.compile(r"(?:\b(?:rs|mr|mrs|ms|dr|no|nos|sr|jr|st|vs|etc|e\.g|i\.e|approx|dept|govt|ltd|pvt|co|inc|"
                     r"fig|sec|cl)|\b[a-z])\.$", re.IGNORECASE)
_SENT_END = re.compile(r"(?<=[.!?])\s+(?=[A-Z0-9(\"'])")

# (regex for the clause, relation, where the clause sits). Trailing clauses run to the end of the sentence.
_TRAILING = [
    (r",?\s+(?:except(?: for| that| when)?|excluding|other than|save for|apart from)\s+", "exception"),
    (r",?\s+unless\s+", "condition"),
    (r",?\s+(?:provided that|only if|as long as|subject to)\s+", "condition"),
    (r"(?:,|;)\s+(?:but|however,?|whereas|while|though|although)\s+", "contrast"),
    (r",?\s+(?:because|since|as a result of|due to)\s+", "reason"),
    (r",?\s+(?:so that|in order to)\s+", "purpose"),
    (r",\s+(?:after|before|until|once|when|within)\s+", "time"),
]
_LEADING = [
    (r"^(?:if|when|once|where)\s+", "condition"),
    (r"^(?:although|though|even though|while)\s+", "contrast"),
    (r"^(?:because|since|as)\s+", "reason"),
    (r"^(?:after|before|until)\s+", "time"),
]
_RELATIVE = re.compile(r"^(?P<head>.*?\b(?P<np>(?:the|a|an|this|that|your|our|their|his|her|its)\s+(?:\w+\s+){0,2}\w+)),\s+"
                       r"(?P<rel>which|who)\s+(?P<body>[^,]+),\s+(?P<tail>.+)$", re.IGNORECASE)


@dataclass
class Part:
    text: str
    relation: str  # main | condition | exception | contrast | reason | purpose | time | detail

    def as_dict(self) -> dict:
        return {"text": self.text, "relation": self.relation}


def sentences(text: str) -> list[str]:
    """Sentence split that does not cut after "Rs.", "Mr.", "No.", "e.g." or an initial."""
    out: list[str] = []
    for piece in _SENT_END.split(" ".join(text.split())):
        if out and _ABBREV.search(out[-1]):
            out[-1] = f"{out[-1]} {piece}"
        elif piece.strip():
            out.append(piece.strip())
    return out


def _sentence(text: str) -> str:
    text = text.strip(" ,;")
    if not text:
        return ""
    text = text[:1].upper() + text[1:]
    return text if text.endswith((".", "!", "?")) else text + "."


def _facts(text: str) -> tuple[list[str], list[str], int]:
    negs = sum(1 for w in words(text) if w in NEGATIONS or w.endswith("n't"))
    return sorted(numbers(strip_dates(text))), sorted(find_dates(text)), negs


def _split_one(sentence: str) -> list[Part]:
    body = sentence.strip().rstrip(".")
    parts: list[Part] = []

    m = _RELATIVE.match(body)
    if m:
        np = m.group("np")
        verb_body = m.group("body").strip()
        main = f"{m.group('head')} {m.group('tail')}"
        detail = f"{np} {verb_body}" if m.group("rel").lower() == "which" else f"{np} is someone who {verb_body}"
        return [Part(_sentence(main), "main"), Part(_sentence(detail), "detail")]

    for pattern, relation in _LEADING:
        lm = re.match(pattern, body, re.IGNORECASE)
        if lm and "," in body:
            clause, _, rest = body.partition(",")
            if len(rest.split()) >= 3:
                parts.append(Part(_sentence(rest), "main"))
                parts.append(Part(_sentence(clause), relation))
                return parts

    for pattern, relation in _TRAILING:
        tm = re.search(pattern, body, re.IGNORECASE)
        if tm and len(body[: tm.start()].split()) >= 3 and len(body[tm.end():].split()) >= 1:
            main = body[: tm.start()]
            clause = body[tm.start():].strip(" ,;")
            return [Part(_sentence(main), "main"), Part(_sentence(clause), relation)]
    return [Part(_sentence(body), "main")]


def simplify(text: str) -> list[dict]:
    """Per sentence: the short parts, or the original sentence when splitting would lose a fact."""
    out = []
    for s in sentences(text):
        parts = _split_one(s)
        kept = " ".join(p.text for p in parts)
        safe = _facts(s) == _facts(kept)
        if not safe or len(parts) == 1:
            parts = [Part(_sentence(s), "main")]
        out.append({"original": s, "parts": [p.as_dict() for p in parts], "split": len(parts) > 1})
    return out
