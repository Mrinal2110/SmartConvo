"""Hashtags: one shared list, the same for posting and for finding. The short part (hashtags.txt, each with the words
that suggest it) is always shown; the longer part (hashtags-more.txt, names only) can be searched when posting, and
readers see one of those once a post carries it. hashtags-dark.txt is never suggested ([DARK]). The phone suggests a few
for a post; the person posting takes some out or types their own (Mrinal, 23 Dec). hashtags-same.txt has the words that
mean one of the list, so #Tech and #Technology are one (Master, 23 Dec).

Hashtags are stored folded (lowercase, words joined by one space: "study notes"); the phone writes #StudyNotes.
The phone has the same list and the same rules (engine library/Hashtags.kt). Plain Python, no Firebase in it.
"""

from __future__ import annotations

import re
import unicodedata
from functools import lru_cache
from pathlib import Path

from . import rules

MAX_ON_POST = 30  # what the phone picked (up to 8) and plenty of the person's own
SUGGESTED = 3
PICKED = 8        # what is picked for a new post, for the person to take out or add to
DARK = False   # the dark side (hashtags-dark.txt): off until the owner decides on a light and dark feed

_WORD = re.compile(r"[a-z0-9]+")


def _singular(w: str) -> str:
    if len(w) > 4 and w.endswith("ies"):
        return w[:-3] + "y"
    if len(w) > 3 and w.endswith("s") and not w.endswith(("ss", "us", "is")):
        return w[:-1]
    return w


def _words(text: str) -> list[str]:
    folded = "".join(c for c in unicodedata.normalize("NFKD", text.lower()) if not unicodedata.combining(c))
    return [_singular(w) for w in _WORD.findall(folded)]


@lru_cache(maxsize=1)
def _list() -> list[tuple[str, dict[str, list[list[str]]]]]:
    """[(group, {hashtag: the words that suggest it})], in the order it is shown."""
    out: list[tuple[str, dict[str, list[list[str]]]]] = []
    for line in Path(__file__).with_name("hashtags.txt").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("["):
            out.append((line.strip("[]"), {}))
            continue
        tag, _, hints = line.partition(":")
        out[-1][1][tag.strip()] = [_words(w) for w in [tag, *hints.split(",")]]
    return out


def _names(file: str) -> list[tuple[str, list[str]]]:
    out: list[tuple[str, list[str]]] = []
    for line in Path(__file__).with_name(file).read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line.startswith("["):
            out.append((line, []))
        elif line and not line.startswith("#"):
            out[-1][1].extend(t.strip() for t in line.split(","))
    return out


def groups() -> list[tuple[str, list[str]]]:
    """The short list."""
    return [(name, list(tags)) for name, tags in _list()]


@lru_cache(maxsize=1)
def more() -> list[tuple[str, list[str]]]:
    """The longer list, and the dark one when it is on."""
    return [(name.strip("[]"), tags) for name, tags in _names("hashtags-more.txt")] + (dark() if DARK else [])


def dark() -> list[tuple[str, list[str]]]:
    return _names("hashtags-dark.txt")


def _run_together(tag: str) -> set[str]:
    """One word, singular, whether the tag came as "true crimes" or "truecrimes"."""
    return {"".join(_words(tag)), "".join(_words("".join(tag.split())))}


@lru_cache(maxsize=1)
def _deep_dark() -> frozenset[str]:
    return frozenset(w for name, tags in dark() if name.startswith("[deep dark]") for t in tags for w in _run_together(t))


# Groups of the longer list whose hashtags all belong under one of the short list ("cricket" -> "sports"). The other
# groups are too mixed.
BROADER = {"Art and drawing": "art", "Science": "science", "Maths": "maths", "Languages": "languages", "Business and work": "business",
           "Money": "money", "Health and wellbeing": "health", "Food": "recipes", "Sports and games": "sports"}


def off_limits(tag: str) -> bool:
    """A deep dark hashtag while the dark side is off: nobody can make one of their own either. "truecrime" is
    "true crime"."""
    return not DARK and bool(_run_together(tag) & _deep_dark())


@lru_cache(maxsize=1)
def _by_words() -> dict[str, str]:
    """Every hashtag that can be used, by its folded words."""
    return {" ".join(_words(t)): t for _, tags in [*groups(), *more()] for t in tags}


@lru_cache(maxsize=1)
def same() -> dict[str, str]:
    """{another word for it: hashtag}, from hashtags-same.txt, folded ("tech": "technology")."""
    out: dict[str, str] = {}
    for line in Path(__file__).with_name("hashtags-same.txt").read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            tag, _, others = line.partition(":")
            out.update((o.strip(), tag.strip()) for o in others.split(","))
    return out


@lru_cache(maxsize=1)
def _by_letters() -> dict[str, str]:
    """Every hashtag of the list by its letters alone, however it is spaced, and by the words that mean it."""
    out = {"".join(_words(o)): t for o, t in same().items()}
    return out | {w.replace(" ", ""): t for w, t in _by_words().items()}


def main_name(tag: str) -> str:
    """The hashtag a word stands for: "tech" is "technology", "studynotes" is "study notes". Any other stays as it is."""
    return _by_letters().get("".join(_words(tag))) or _by_letters().get("".join(_words("".join(tag.split())))) or tag


@lru_cache(maxsize=1)
def short() -> frozenset[str]:
    return frozenset(t for _, tags in _list() for t in tags)


def fold(raw: str) -> str:
    """How hashtags are kept: "#RaviComics", "ravi-comics" and "Ravi Comics" are all "ravi comics"."""
    text = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", raw.strip().lstrip("#"))
    text = "".join(ch for ch in unicodedata.normalize("NFKD", text.lower()) if not unicodedata.combining(ch))
    return " ".join(re.sub(r"[\s_-]+", " ", text).split())


def problem(tag: str) -> str | None:
    """Why a folded hashtag somebody typed can't be used, or None."""
    if not re.fullmatch(r"[a-z0-9]+( [a-z0-9]+){0,2}", tag) or not 2 <= len(tag) <= 24 or tag.replace(" ", "").isdigit():
        return "a hashtag is one to three words in English letters and numbers, up to 24 in all"  # search reads only these for now
    if rules.abusive(tag) or tag.replace(" ", "").startswith(("dore", "docre", "smartconvo")):
        return "choose a different hashtag"
    if off_limits(tag):
        return "this hashtag is not open yet; choose a different one"
    return None


def own(raw: list[str], hidden: frozenset[str] | set[str] = frozenset()) -> list[str]:
    """The hashtags the person posting confirmed or typed: the list's own spelling when it has one, none an admin hid, at
    most MAX_ON_POST. "#StudyNotes", "study-notes" and "study notes" are the same; one that can't be used is left out."""
    out: list[str] = []
    for r in raw:
        spaced = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", str(r).strip())
        t = main_name(spaced)
        if t not in _by_words().values():
            typed = fold(str(r))
            t = None if problem(typed) else typed
        if t and t not in hidden and t not in out:
            out.append(t)
    return out[:MAX_ON_POST]


def _count(words: list[str], want: list[str]) -> int:
    n = len(want)
    return sum(words[i:i + n] == want for i in range(len(words) - n + 1)) if n else 0


_BY_KIND = {"html": ("web pages",), "py": ("python", "code")}
SPREAD, ALONE, ALONE_SPREAD, SHORT = 300, 5, 150, 30
_LINK = re.compile(r"https?://\S+|www\.\S+|\S+\.html?\b", re.IGNORECASE)


def _about(body: list[str], at: dict[str, list[int]], cues: list[list[str]]) -> float:
    """How much a file is about a hashtag, 0 to 2.9: 0 unless its words come up three times and at least once in every
    SPREAD words. One word alone has to come up ALONE times, and twice as often, so a passing mention doesn't count.
    In a very short file (SHORT) three times is enough."""
    found = [n for n in (sum(body[i:i + len(c)] == c for i in at.get(c[0], [])) for c in cues) if n]
    n = sum(found)
    if n < 3 or n * SPREAD < len(body) or (len(found) == 1 and n * (SHORT if n < ALONE else ALONE_SPREAD) < len(body)):
        return 0.0
    return 1 + min(1.9, 60.0 * n / len(body))


def pick(title: str, description: str, blocks: list[dict], hidden: frozenset[str] | set[str] = frozenset(),
         limit: int = SUGGESTED, kind: str = "") -> list[str]:
    """Up to [limit] hashtags from the list that fit, best first: for a post that came without any, and for one file
    of a post. A word in the title or description counts most; the file's own text counts when it keeps coming back to the
    subject. On equal terms the short list goes first. A hashtag of the longer list that the title or description says
    brings the broader one it belongs under. [kind], its ending ("html", "py"), speaks for itself."""
    head = _words(f"{title} . {description}")
    body = _words(_LINK.sub(" ", "\n".join(str(b.get("text", "")) for b in blocks)))
    at: dict[str, list[int]] = {}
    for i, w in enumerate(body):
        at.setdefault(w, []).append(i)
    score: dict[str, float] = {}
    for _, tags in _list():
        for tag, hints in tags.items():
            cues = list({tuple(h): h for h in hints if h}.values())
            score[tag] = 3 * sum(_count(head, h) > 0 for h in cues) + _about(body, at, cues) + (4 if tag in _BY_KIND.get(kind, ()) else 0)
    for group, tags in more():
        for tag in tags:
            cue = _words(tag)
            score[tag] = (3 if _count(head, cue) else 0) + _about(body, at, [cue])
            if group in BROADER and score[tag] >= 3:
                score[BROADER[group]] = max(score[BROADER[group]], score[tag] - 0.01)
    return [t for t in sorted(score, key=lambda t: -score[t]) if score[t] > 0 and t not in hidden][:limit]


def of_post(p: dict, blocks: list[dict], hidden: frozenset[str] | set[str] = frozenset()) -> list[str]:
    """A post's hashtags: the person's own one first ("my_hashtag", already folded and checked when it was made), then
    the ones they confirmed or typed, or dore's own picks from it when none were."""
    mine = p.get("my_hashtag")
    listed = own([t for t in p.get("own_hashtags") or [] if t != mine], hidden) or pick(p.get("title", ""), p.get("description", ""), blocks, hidden)
    # Their own #tech stays theirs, and the post is found under #technology as well.
    first = [t for t in (mine, main_name(mine)) if t not in hidden] if mine else []
    return list(dict.fromkeys(first + listed))[:MAX_ON_POST]


def search_words(words: list[str], tags: list[str]) -> list[str]:
    """What /posts searches: the post's words and its hashtags. A word that is also a hashtag of the short
    list counts only when the post carries that hashtag, so #History never brings up a post that merely says "history".
    Words of the longer list stay: there are too many, and a typed search for "india" should still find them."""
    return list(dict.fromkeys([w for w in words if w not in short() and same().get(w) not in short()] + tags))


def asked(words: list[str]) -> dict[str, list[str]]:
    """What a reader's hashtags or search words stand for in a post's keywords: {what to look for: the words they sent}. Older
    phones still send "tech", and it has to come back to them as "tech"."""
    out: dict[str, list[str]] = {}
    for w in words:
        out.setdefault(main_name(w) if main_name(w) in _by_words().values() else w, []).append(w)
    for w in words:  # a word may also stand in a post's own text, unless it is one of the short list
        if len(out) < 30 and w not in out and main_name(w) not in short():
            out[w] = [w]
    return out


@lru_cache(maxsize=1)
def _plain() -> frozenset[str]:
    lines = Path(__file__).with_name("hashtags-plain.txt").read_text(encoding="utf-8").splitlines()
    return frozenset(w for line in lines if not line.startswith("#") for w in line.split())


def _says_something(w: str) -> bool:
    return len(w) >= 4 and not any(c.isdigit() for c in w) and not {w, _singular(w)} & _plain()


_APART = re.compile(r"""[.!?;:,|()\[\]\n"]+""")
_MOST_READ = 200_000


def _telling(text: str) -> tuple[list[str], list[str]]:
    """(The words and pairs of words a text keeps using, most used first; the others that say something)."""
    # Words on two sides of a full stop don't belong together: "" keeps them apart.
    said = [w for part in _APART.split(_LINK.sub(" ", text[:_MOST_READ])) for w in [*rules._WORD.findall(rules._fold(part)), ""]]
    count: dict[str, int] = {}
    spelled: dict[str, dict[str, int]] = {}  # the way it is written most: "stories" or "story"
    pairs: dict[str, int] = {}
    for w, after in zip(said, [*said[1:], ""]):
        if len(w) > 18 or not _says_something(w):
            continue
        k = _singular(w)
        count[k] = count.get(k, 0) + 1
        ways = spelled.setdefault(k, {})
        ways[w] = ways.get(w, 0) + 1
        if after != w and len(after) <= 18 and _says_something(after) and len(w) + len(after) < 24:
            pairs[f"{w} {after}"] = pairs.get(f"{w} {after}", 0) + 1

    def word(k: str) -> str:
        return min(spelled[k], key=lambda w: (-spelled[k][w], w))

    # A word has to come up more often in a long text, so a passing one doesn't count.
    least = 2 if len(said) < 400 else 3 if len(said) < 3000 else 5
    together = {p: n for p, n in pairs.items() if n >= least and all(n * 2 >= count[_singular(w)] for w in p.split())}
    in_pairs = {_singular(w) for p in together for w in p.split()}
    often = [*together.items(), *((word(k), n) for k, n in count.items() if n >= least and k not in in_pairs)]
    once = [word(k) for k, n in count.items() if n < least and len(k) > 4] if len(said) < 400 else []
    return [w for w, _ in sorted(often, key=lambda x: -x[1])][:PICKED * 2], once


FROM_LIST, FROM_HEAD, OWN_WORDS, ENOUGH = 3, 2, 3, 5
CODE_PIN = ("technology", "code")  # every code pin starts with these (Master, 23 Dec)
CODE = ("html", "py", "js")
CODE_MIME = {m for m, kind in rules.MIME.items() if kind in CODE}
# What is true of any file of its kind. It only fills up what is left.
_KIND = {"py": ("python", "code"), "html": ("web pages",), "css": ("web pages",), "js": ("code",), "jpg": ("pictures",), "png": ("pictures",),
         "webp": ("pictures",), "gif": ("pictures",), "json": ("data",), "pptx": ("presentations",), "ppsx": ("presentations",)}


def for_new(title: str, description: str, text: str, kind: str = "", hidden: frozenset[str] | set[str] = frozenset()) -> list[str]:
    """Up to PICKED hashtags for a post being written, the same as in the app (Hashtags.pick; both are checked with
    testdata/hashtags-examples.txt). [kind]: its file's ending. For code, [text] is rules.said_in_code. The content leads: the
    list's hashtags it is about, then the words it keeps using; the title and description only add to them."""
    out: list[str] = []

    def add(raw: str, new: bool = False, most: int = PICKED) -> None:
        # A word already inside a hashtag ("pitch" beside #PitchDecks) adds nothing.
        if len(out) >= most or new and {w for t in out for w in _words(t)} & set(_words(raw)):
            return
        out.extend(t for t in own([raw], hidden) if t not in out)

    head = pick(title, description, [], hidden, PICKED, kind)
    said = [w for w in rules._WORD.findall(rules._fold(f"{title} {description}")) if _says_something(w)]
    often, once = _telling(text)
    for t in [*(CODE_PIN if kind in CODE else ()), *pick("", "", [{"text": text}], hidden, FROM_LIST)]:
        add(t)
    places = PICKED - min(FROM_HEAD, len({*head, *said}))
    for t in often:
        add(t, new=True, most=places)
    for t in head:
        add(t)
    inside = {w for t in out for w in _words(t)}
    for t in [w for w in said if not set(_words(w)) & inside][:OWN_WORDS]:
        add(t, new=True)
    for t in often:
        add(t, new=True)
    for t in once:
        add(t, new=True, most=ENOUGH)
    for t in _KIND.get(kind, ()):
        add(t)
    return out
