"""Small text helpers shared by search and verification. Plain rules, no models."""

import re
import unicodedata

STOPWORDS = frozenset("""
a an the and or but if of to in on at by for with from into onto over under about as is are was were be been
being am do does did done have has had having i me my we our you your he she it its they them their this that
these those what which who whom whose when where why how can could should would will shall may might must
there here than then so such not no nor only own same too very just also any all each every some more most
other s t don doesn isn aren wasn weren
""".split())

NEGATIONS = frozenset(["no", "not", "never", "none", "nothing", "cannot", "can't", "won't", "don't", "doesn't",
                       "isn't", "aren't", "wasn't", "weren't", "without", "neither", "nor", "excluded",
                       "excludes", "exclude", "prohibited", "forbidden", "non-refundable", "nonrefundable"])

_WORD = re.compile(r"[a-z0-9]+(?:['\-][a-z0-9]+)*")


def normalize(text: str) -> str:
    text = unicodedata.normalize("NFKC", text).lower()
    return text.replace("’", "'").replace("‘", "'")


def words(text: str) -> list[str]:
    return _WORD.findall(normalize(text))


def content_words(text: str) -> list[str]:
    return [w for w in words(text) if w not in STOPWORDS and len(w) > 1]


# Same meaning, different spelling on documents. Applied before stemming.
_CANON = {"monthly": "month", "yearly": "year", "annually": "year", "annual": "year", "annum": "year",
          "daily": "day", "weekly": "week", "inr": "rs", "rupees": "rs", "rupee": "rs", "\u20b9": "rs",
          "pct": "percent", "%": "percent", "amt": "amount", "qty": "quantity"}


def canon(word: str) -> str:
    return _CANON.get(word, word)


def stem(word: str) -> str:
    """Very light English suffix stripping, enough to match tenant/tenants, paid/pay is left alone."""
    for suffix in ("ingly", "edly", "ing", "ies", "ied", "es", "ed", "ly", "s"):
        if word.endswith(suffix) and len(word) - len(suffix) >= 3:
            base = word[: -len(suffix)]
            if suffix in ("ies", "ied"):
                return base + "y"
            return base
    return word


def stems(text: str) -> list[str]:
    """Content words, canonical spelling, light stemming; numbers left out (they are checked separately)."""
    return [stem(canon(w)) for w in content_words(text) if not w.replace(",", "").isdigit()]


# Numbers: "4,250.00", "1,00,000" (Indian grouping), "30", "2.5"
_NUMBER = re.compile(r"(?<![\w.])(\d{1,3}(?:,\d{2,3})+(?:\.\d+)?|\d+(?:\.\d+)?)(?![\w])")


def numbers(text: str) -> list[str]:
    """Numbers as canonical strings: grouping commas dropped, trailing .0 removed."""
    out = []
    for raw in _NUMBER.findall(normalize(text)):
        value = raw.replace(",", "")
        if "." in value:
            value = value.rstrip("0").rstrip(".")
        out.append(value)
    return out
