"""Hashtags: the words and short phrases an upload is shown under on Home. Plain rules with no Firebase in
them, so they are tested on their own.

How many: a bigger file gets more, about 1 + 2.5 x the square root of its pages, at most 60 (3 for one page,
9 for ten, 26 for a hundred, 57 for five hundred). Files without pages count every 300 words as a page.

Which: words and two- or three-word phrases that the file uses a lot but everyday English uses little, so
"confidence interval" beats "students" and "shall" never wins. Title words count extra. Contractions, story
verbs ("nodded"), worked-example instructions ("find", "round"), web addresses and words that look like
scanner noise are skipped. A scan whose text came out as noise gets no hashtags at all rather than junk.

Hashtags are stored folded like search keywords (lowercase, accents off, words joined by one space), so a
reader's picked hashtags match through the same "keywords" search. The phone writes them as #CamelCase.
Tested on 10 real files on 18 Dec 2026 (experiments/hashtags in the project files).
"""

from __future__ import annotations

import importlib.resources
import math
import re
import unicodedata
from functools import lru_cache

from .rules import STOP as _BASE_STOP

MAX_TAGS = 60
WORDS_PER_PAGE = 300
MIN_SCORE = 0.45
RARE_POWER = 1.0
PHRASE_BOOST = 1.5  # "confidence interval" says more than "interval"

_TOKEN = re.compile(r"[a-z0-9]+")
_CONTRACTION = re.compile(r"\b[a-z]+['\u2019][a-z]+\b")
_JUNK = ("www", "http", "pdf", "edu", "com", "org", "inc", "ltd")

STOP = frozenset(_BASE_STOP) | frozenset("""also however therefore thus may shall will would could should must said
says say one two three four five six seven eight nine ten first second third use used using uses get got make made
take took see seen look looked know known want like just well back come came going went way time times thing things
lot new good great little much many even still really need needs year years day days part example examples following
figure table chapter page answer question questions problem problems section show shown let number numbers cannot
deck slide slides throughout via per within upon among across""".split())

# Story verbs and worked-example instructions: frequent in a file, never what it is about.
VERBS = frozenset("""thought asked replied answered nodded smiled sighed shouted whispered frowned laughed
subtract find calculate calculating compute round rounded reject multiply divide""".split())

# Words whose plural doesn't just drop an "s".
_SIS = frozenset({"hypothesis", "analysis", "thesis", "basis", "diagnosis", "synthesis", "emphasis", "crisis"})


def tag_count(pages: int) -> int:
    """How many hashtags a file of this many pages gets."""
    return min(MAX_TAGS, max(1, round(1 + 2.5 * math.sqrt(max(1, pages)))))


def pages_of(blocks: list[dict]) -> int:
    """The file's pages: its highest page number, or its words / 300 for files without pages."""
    numbered = [b.get("page") for b in blocks if isinstance(b.get("page"), int)]
    if numbered:
        return max(numbered)
    words = sum(len(str(b.get("text", "")).split()) for b in blocks)
    return max(1, round(words / WORDS_PER_PAGE))


def community_tag(handle: str) -> str:
    """A community's own hashtag: its @handle, folded like every other hashtag ("green_valley" -> "green valley")."""
    return " ".join(_TOKEN.findall(_fold(handle)))


@lru_cache(maxsize=1)
def _english() -> tuple[dict[str, int], float]:
    """Word counts of everyday English: symspellpy's frequency list (already a cloud dependency, MIT)."""
    path = importlib.resources.files("symspellpy") / "frequency_dictionary_en_82_765.txt"
    counts: dict[str, int] = {}
    with path.open(encoding="utf-8") as f:
        for line in f:
            parts = line.split()
            if len(parts) == 2 and parts[1].isdigit():
                counts[parts[0]] = int(parts[1])
    return counts, math.log10(sum(counts.values()))


def zipf(word: str) -> float:
    """How common a word is in everyday English, on the Zipf scale: about 7.6 for "the", 0 for unknown words."""
    counts, log_total = _english()
    n = counts.get(word)
    return math.log10(n) - log_total + 9 if n else 0.0


def _rare(term: str) -> float:
    """0 for everyday words up to 1 for rare ones; a phrase counts as its most common word."""
    z = min(zipf(p) for p in term.split())
    return max(0.0, min(1.0, (6.3 - z) / 4.0)) ** RARE_POWER


def _fold(text: str) -> str:
    t = unicodedata.normalize("NFKD", text.lower().replace("\u2019", "'").replace("\u2018", "'"))
    return "".join(c for c in t if not unicodedata.combining(c))


_BREAK = re.compile(r"[.!?;:,()\[\]{}|\n\"]+")


def _words(text: str) -> list[str]:
    """Folded words. "the" stands in for anything that must break a phrase (sentence ends, numbers,
    contractions, web addresses) because "the" is never a hashtag."""
    out = []
    for part in _BREAK.split(_CONTRACTION.sub(" the ", _fold(text))):
        for w in _TOKEN.findall(part):
            out.append("the" if w.isdigit() or any(j in w for j in _JUNK) else w)
        out.append("the")
    return out


def _singular(w: str) -> str:
    if w.endswith("ses") and len(w) > 5 and w[:-3] + "sis" in _SIS:
        return w[:-3] + "sis"
    if w.endswith("ies") and len(w) > 4:
        return w[:-3] + "y"
    if w.endswith("s") and not w.endswith(("ss", "us", "is")):
        return w[:-1]
    return w


def _verb(w: str) -> bool:
    return w in VERBS or (w.endswith("ed") and zipf(w) >= 3.3)


def _gerund(w: str) -> bool:
    """"dividing", "subtracting": instructions on their own, fine inside a phrase ("word counting")."""
    return w.endswith("ing") and zipf(w) >= 3.3


def readable(text: str) -> bool:
    """Most lowercase words are real English words (capitalised ones may be names). Handwriting run through a
    scanner fails this."""
    ws = [w for w in re.findall(r"[A-Za-z]+", _CONTRACTION.sub(" ", text.replace("\u2019", "'")))
          if len(w) >= 3 and w[0].islower()]
    if len(ws) < 5:
        return True  # too little to judge
    return sum(zipf(_fold(w)) >= 3.3 for w in ws) / len(ws) >= 0.6


def _capitals(text: str) -> dict[str, list[int]]:
    """For each word: how often it appears and how often with a capital first letter."""
    out: dict[str, list[int]] = {}
    for w in re.findall(r"[A-Za-z]+", text):
        c = out.setdefault(w.lower(), [0, 0])
        c[0] += 1
        c[1] += w[0].isupper()
    return out


def _named(caps: dict[str, list[int]], word: str) -> bool:
    """A word the dictionary doesn't know is kept only when it is nearly always written with a capital (a name,
    a place); typos and scanner noise usually aren't."""
    n, cap = caps.get(word, (0, 0))
    return n >= 3 and cap >= 0.8 * n


def _candidates(text: str) -> tuple[dict[str, int], dict[str, int]]:
    ws = _words(text)
    ok = [w if len(w) >= 3 and w not in STOP else "" for w in ws]
    uni: dict[str, int] = {}
    for w in ok:
        if w:
            uni[w] = uni.get(w, 0) + 1
    bi: dict[str, int] = {}
    for a, b in zip(ok, ok[1:]):
        if a and b and a != b:
            bi[f"{a} {b}"] = bi.get(f"{a} {b}", 0) + 1
    # "students" counts as "student", "confidence intervals" as "confidence interval", when both are there.
    for d in (uni, bi):
        for w in list(d):
            head, _, last = w.rpartition(" ")
            one = (head + " " if head else "") + _singular(last)
            if one != w and one in d:
                d[one] += d.pop(w)
    bi = {k: n for k, n in bi.items()
          if n >= 2 and not any(p.endswith("ly") or _verb(p) for p in k.split())}
    # Three-word names ("central limit theorem"): when nearly every use of a pair sits in the same triple.
    tri: dict[str, int] = {}
    for a, b, c in zip(ok, ok[1:], ok[2:]):
        if a and b and c:
            tri[f"{a} {b} {c}"] = tri.get(f"{a} {b} {c}", 0) + 1
    for t, n in tri.items():
        if n < 3:
            continue
        p = t.split()
        pairs = [x for x in (f"{p[0]} {p[1]}", f"{p[1]} {p[2]}") if x in bi]
        if pairs and all(n >= 0.6 * bi[x] for x in pairs):
            bi[t] = n
            for x in pairs:
                bi.pop(x)
    return {k: n for k, n in uni.items() if not _verb(k) and not _gerund(k)}, bi


def own(raw: list[str], hidden: frozenset[str] | set[str] = frozenset(), limit: int = 30) -> list[str]:
    """The uploader's own hashtags, folded like dore's ("#StreetFood", "street-food" and "street food" all become
    "street food"): up to 3 words, letters and digits only, no repeats, none an admin hid."""
    out: list[str] = []
    for r in raw:
        t = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", str(r).strip().lstrip("#"))
        # Accents off like search keywords ("#Café" -> "cafe", not "caf"), so readers' searches find it.
        t = " ".join(re.sub(r"[^0-9a-z ]+", " ", _fold(t.replace("-", " ").replace("_", " "))).split())
        if not t or len(t) > 40 or len(t.split()) > 3 or t in hidden or t in out:
            continue
        out.append(t)
        if len(out) >= limit:
            break
    return out


def merge(mine: list[str], picked: list[str]) -> list[str]:
    """The uploader's hashtags first, then dore's that aren't already there."""
    return mine + [t for t in picked if t not in mine]


def pick(title: str, description: str, blocks: list[dict], pages: int | None = None,
         hidden: frozenset[str] | set[str] = frozenset()) -> list[str]:
    """The upload's hashtags, best first, folded ("central limit theorem"). [hidden]: hashtags an admin hid in
    Console, never picked again."""
    body = "\n".join(str(b.get("text", "")) for b in blocks)
    head = f"{title}\n{description}"
    n = tag_count(pages if pages is not None else pages_of(blocks))
    text = head + "\n" + body
    if body.strip() and not readable(body):
        text = head  # the file's text is noise: only the title and description can give hashtags
    uni, bi = _candidates(text)
    title_words = set(_words(head))
    caps = _capitals(text)
    scores: dict[str, float] = {}
    for t, count in list(uni.items()) + list(bi.items()):
        parts = t.split()
        if t in hidden or any(zipf(p) == 0 and p not in title_words and not _named(caps, p) for p in parts):
            continue
        boost = 1.6 if title_words.intersection(parts) else 1.0
        boost *= PHRASE_BOOST if len(parts) > 1 else 1.0
        scores[t] = math.log(1 + count) * _rare(t) * boost
    out: list[str] = []
    for t, s in sorted(scores.items(), key=lambda x: (-x[1], x[0])):
        if len(out) >= n or s < MIN_SCORE:
            break
        if " " not in t and any(t in o.split() or _singular(t) in o.split() for o in out):
            continue  # already inside a chosen phrase
        if any(sum(p in o.split() for o in out) >= 2 for p in t.split()):
            continue  # its words already sit in two chosen hashtags: "sas project", "sas programs", "system sas"...
        if " " in t:
            out = [o for o in out if not (o != t and set(o.split()) <= set(t.split()))]  # a phrase replaces its parts
        out.append(t)
    return out
