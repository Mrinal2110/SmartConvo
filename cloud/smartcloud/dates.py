"""Find dates in any common Indian/English format and return them as YYYY-MM-DD.

Day-first is assumed for all-number dates (15/01/2027), as on Indian documents.
"""

import re

from .text import normalize

MONTHS = {name: i for i, names in enumerate([
    ("jan", "january"), ("feb", "february"), ("mar", "march"), ("apr", "april"), ("may",), ("jun", "june"),
    ("jul", "july"), ("aug", "august"), ("sep", "sept", "september"), ("oct", "october"),
    ("nov", "november"), ("dec", "december")], start=1) for name in names}

_MONTH = r"(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\.?"
_DAY = r"(\d{1,2})(?:st|nd|rd|th)?"
_YEAR = r"(\d{4})"

_PATTERNS = [
    ("ymd", re.compile(r"\b(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})\b")),
    ("dmy", re.compile(r"\b(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})\b")),
    ("d_mon_y", re.compile(rf"\b{_DAY}\s+(?:of\s+)?{_MONTH},?\s+{_YEAR}\b")),
    ("mon_d_y", re.compile(rf"\b{_MONTH}\s+{_DAY},?\s+{_YEAR}\b")),
    ("d-mon-y", re.compile(rf"\b{_DAY}[-/]{_MONTH}[-/]{_YEAR}\b")),
]


def _month(name: str) -> int:
    return MONTHS[name.rstrip(".")[:3]]


def _iso(year: int, month: int, day: int) -> str | None:
    if 1 <= month <= 12 and 1 <= day <= 31 and 1900 <= year <= 2200:
        return f"{year:04d}-{month:02d}-{day:02d}"
    return None


def find_dates(text: str) -> list[str]:
    return [iso for _, _, iso in _date_spans(normalize(text))]


def strip_dates(text: str) -> str:
    """The text with every date replaced by a space, so date parts are not read as amounts."""
    text = normalize(text)
    for start, end, _ in reversed(_date_spans(text)):
        text = text[:start] + " " + text[end:]
    return text


def _date_spans(text: str) -> list[tuple[int, int, str]]:
    found: list[tuple[int, int, str]] = []
    taken: list[tuple[int, int]] = []
    for kind, pattern in _PATTERNS:
        for m in pattern.finditer(text):
            if any(s < m.end() and m.start() < e for s, e in taken):
                continue
            g = m.groups()
            if kind == "ymd":
                iso = _iso(int(g[0]), int(g[1]), int(g[2]))
            elif kind == "dmy":
                iso = _iso(int(g[2]), int(g[1]), int(g[0]))
            elif kind in ("d_mon_y", "d-mon-y"):
                iso = _iso(int(g[2]), _month(g[1]), int(g[0]))
            else:
                iso = _iso(int(g[2]), _month(g[0]), int(g[1]))
            if iso:
                found.append((m.start(), m.end(), iso))
                taken.append((m.start(), m.end()))
    return sorted(found)
