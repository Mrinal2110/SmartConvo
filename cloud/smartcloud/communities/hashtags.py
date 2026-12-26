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
from collections import Counter
from collections.abc import Iterable, Mapping
from functools import lru_cache
from pathlib import Path

from . import rules

MAX_ON_POST = 30  # phones before build 120 let people add this many; newer ones and the panel stop at PICKED
SUGGESTED = 3
PICKED = 7        # what is picked for a new post, for the person to take out or add to; and the most a new post carries
DARK = False   # the dark side (hashtags-dark.txt): off until the owner decides on a light and dark feed

# What a post is, not what it is about (Bru, 25 Dec): the server puts "code pin" on every post that has code in it and
# "article" on every article. Nobody adds or takes them off, and they are beside the PICKED a post carries. A person follows
# them like any other hashtag.
KINDS = ("code pin", "article")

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


@lru_cache(maxsize=1)
def _tree() -> tuple[dict[str, str], dict[str, str]]:
    """({hashtag: the one it falls under}, {group of the longer list: the same}), from hashtags-parents.txt."""
    own_line: dict[str, str] = {}
    by_group: dict[str, str] = {}
    for line in Path(__file__).with_name("hashtags-parents.txt").read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            top, _, under = line.partition(":")
            for t in (x.strip() for x in under.split(",")):
                (by_group if t.startswith("[") else own_line)[t.strip("[]")] = top.strip()
    return own_line, by_group


@lru_cache(maxsize=1)
def _parents() -> dict[str, str]:
    own_line, by_group = _tree()
    under = {t: by_group[name] for name, tags in more() if name in by_group for t in tags} | own_line
    return {t: p for t, p in under.items() if p != "none" and p != t}


def parent(tag: str) -> str | None:
    """The hashtag this one falls under ("cricket" -> "sports")."""
    return _parents().get(tag)


def group_parent(name: str) -> str | None:
    """The hashtag that a word an admin adds to this group falls under."""
    return _tree()[1].get(name)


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
    if rules.abusive(tag) or tag.replace(" ", "").startswith(("folenzo", "dore", "docre", "smartconvo")):
        return "choose a different hashtag"
    if off_limits(tag):
        return "this hashtag is not open yet; choose a different one"
    return None


def known(raw: str, added: Mapping[str, str] = {}) -> str | None:
    """The hashtag of the list a word or phrase stands for, or None. [added]: words an admin put in the list since
    ({hashtag: group}, tagstore.added)."""
    t = main_name(raw)
    if t in _by_words().values():
        return t
    letters = "".join(_words(raw))
    return next((a for a in added if "".join(_words(a)) == letters), None)


def own(raw: list[str], hidden: frozenset[str] | set[str] = frozenset(), added: Mapping[str, str] = {}) -> list[str]:
    """The hashtags the person posting confirmed or typed: the list's own spelling when it has one, none an admin hid, none of [KINDS], at
    most MAX_ON_POST. "#StudyNotes", "study-notes" and "study notes" are the same; one that can't be used is left out."""
    out: list[str] = []
    for r in raw:
        spaced = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", str(r).strip())
        t = known(spaced, added)
        if not t:
            typed = fold(str(r))
            t = None if problem(typed) else typed
        if t and t not in hidden and t not in out and t not in KINDS:
            out.append(t)
    return out[:MAX_ON_POST]


def topics(tags: Iterable[str]) -> list[str]:
    """The hashtags that say what a post is about, without the ones that say what it is ([KINDS])."""
    return [t for t in tags if t not in KINDS]


def kinds_of(p: dict) -> list[str]:
    """What a post is: "article" for a text written here, "code pin" when one of its files is code."""
    if p.get("kind") == "text":
        return ["article"]
    return ["code pin"] if any(m in CODE_MIME for m in [p.get("mime"), *(f.get("mime") for f in p.get("files") or [])]) else []


def _count(words: list[str], want: list[str]) -> int:
    n = len(want)
    return sum(words[i:i + n] == want for i in range(len(words) - n + 1)) if n else 0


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
         limit: int = SUGGESTED) -> list[str]:
    """Up to [limit] hashtags from the list that fit, best first: for a post that came without any, and for one file
    of a post. A word in the title or description counts most; the file's own text counts when it keeps coming back to the
    subject. On equal terms the short list goes first. A hashtag of the longer list that the title or description says
    brings the broader one it belongs under."""
    head = _words(f"{title} . {description}")
    body = _words(_LINK.sub(" ", "\n".join(str(b.get("text", "")) for b in blocks)))
    at: dict[str, list[int]] = {}
    for i, w in enumerate(body):
        at.setdefault(w, []).append(i)
    score: dict[str, float] = {}
    for _, tags in _list():
        for tag, hints in tags.items():
            if tag in KINDS:
                continue
            cues = list({tuple(h): h for h in hints if h}.values())
            score[tag] = 3 * sum(_count(head, h) > 0 for h in cues) + _about(body, at, cues)
    for _, tags in more():
        for tag in tags:
            cue = _words(tag)
            score[tag] = (3 if _count(head, cue) else 0) + _about(body, at, [cue])
            top = parent(tag)
            if top and score[tag] >= 3:
                score[top] = max(score[top], score[tag] - 0.01)
    return [t for t in sorted(score, key=lambda t: -score[t]) if score[t] > 0 and t not in hidden][:limit]


def of_post(p: dict, blocks: list[dict], hidden: frozenset[str] | set[str] = frozenset()) -> list[str]:
    """A post's hashtags: the person's own one first ("my_hashtag", already folded and checked when it was made), then
    the ones they confirmed or typed, or folenzo's own picks from it when none were. What the post is comes last ([KINDS])."""
    mine = p.get("my_hashtag")
    listed = own([t for t in p.get("own_hashtags") or [] if t != mine], hidden) or pick(p.get("title", ""), p.get("description", ""), blocks, hidden)
    # Their own #tech stays theirs, and the post is found under #technology as well.
    first = [t for t in (mine, main_name(mine)) if t not in hidden] if mine else []
    return topics(dict.fromkeys(first + listed))[:MAX_ON_POST] + [t for t in kinds_of(p) if t not in hidden]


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


CODE_PIN = ("technology", "code")  # every code pin starts with these (Master, 23 Dec)
CODE = ("html", "py", "js")
CODE_MIME = {m for m, kind in rules.MIME.items() if kind in CODE}
_FIRST = {"html": CODE_PIN, "js": CODE_PIN, "py": (*CODE_PIN, "python")}
# The kind of post it is, where it isn't the subject: one place is kept for it, after what fits the content.
_KIND = {"html": "web pages", "pptx": "presentations", "ppsx": "presentations"}
_FEW, _HINT = 400, 2  # words of a short text; what the title or description adds


def _lines(text: str) -> list[tuple[str, int]]:
    """A text's lines, each with how much its words count: three times in a heading (a short line that says something, first of
    all or before a longer one). What comes back on page after page is read once."""
    lines = [x.strip() for x in _LINK.sub(" ", text[:_MOST_READ]).split("\n")]
    lines = [x for x in lines if x]
    same_but_numbers = [re.sub(r"[0-9]+", "", x) for x in lines]
    times = Counter(same_but_numbers)
    seen: set[str] = set()
    kept = []
    for x, key in zip(lines, same_but_numbers):
        if times[key] < 3 or key not in seen:
            kept.append(x)
            seen.add(key)

    def heading(i: int) -> bool:
        x = kept[i]
        said = rules._WORD.findall(rules._fold(x))
        return (len(said) <= 9 and len(x) <= 80 and x[-1] not in ".,;:?" and any(map(_says_something, said))
                and (i == 0 or i + 1 < len(kept) and len(kept[i + 1]) > len(x)))

    return [(x, 3 if heading(i) else 1) for i, x in enumerate(kept)]


@lru_cache(maxsize=1)
def _signs() -> list[tuple[str, list[list[str]], list[list[str]]]]:
    """[(hashtag, the words and phrases that mean it, those that only point to it)]: the second from hashtags.txt and
    hashtags-cues.txt ("cricket: wicket, innings"). Everyday words are no sign of a subject."""
    def signs(raw: Iterable[list[str]], but: Iterable[list[str]] = ()) -> list[list[str]]:
        no = {tuple(c) for c in but}
        return [list(c) for c in dict.fromkeys(map(tuple, raw)) if c and c not in no and not (len(c) == 1 and c[0] in _plain())]

    names = {t: [_words(t)] for _, tags in [*groups(), *more()] for t in tags if t not in KINDS}
    for other, t in same().items():
        names[t].append(_words(other))
    point: dict[str, list[list[str]]] = {t: [] for t in names}
    for _, tags in _list():
        for t, hints in tags.items():
            if t in point:
                point[t] += hints
    for line in Path(__file__).with_name("hashtags-cues.txt").read_text(encoding="utf-8").splitlines():
        if ":" in line and not line.startswith("#"):
            t, _, words = line.partition(":")
            point[t.strip()] += [_words(w) for w in words.split(",")]
    return [(t, signs(names[t]), signs(point[t], names[t])) for t in names]


@lru_cache(maxsize=1)
def _in_code() -> dict[str, list[list[str]]]:
    """{hashtag: the words that mean it in a code pin}, from hashtags-code.txt."""
    lines = Path(__file__).with_name("hashtags-code.txt").read_text(encoding="utf-8").splitlines()
    return {t.strip(): [_words(w) for w in words.split(",")]
            for t, colon, words in (line.partition(":") for line in lines if not line.startswith("#")) if colon}


@lru_cache(maxsize=1)
def _pointing() -> Counter[tuple[str, ...]]:
    """How many hashtags each word points to."""
    return Counter(tuple(c) for _, _, points in _signs() for c in points)


def _fitting(title: str, description: str, text: str, added: Mapping[str, str], code: bool = False) -> list[str]:
    """The hashtags of the list that a post is about, the best fit first. A hashtag counts when its own name comes up often
    enough for the length of the text, more in a heading, or when several different words that point to it do: one alone is not
    enough. In a short text its name once is enough when another one of its family is there too. The title and description are
    hints: they add, and never lead. [code]: the words of hashtags-code.txt count as a hashtag's name too."""
    body: list[str] = []
    weight: list[int] = []
    for line, counts in _lines(text):
        ws = _words(line)
        body += ws
        weight += [counts] * len(ws)
    at: dict[str, list[int]] = {}
    for i, w in enumerate(body):
        at.setdefault(w, []).append(i)
    head = _words(f"{title} . {description}")
    titled: set[str] = set()  # those the title or description names
    short_text = len(body) < _FEW
    least = 2 if short_text else max(3, len(body) // 1000)

    def hits(cue: list[str]) -> list[int]:
        return [i for i in at.get(cue[0], ()) if body[i:i + len(cue)] == cue]

    found: list[tuple[str, str, int, int, int, int, bool]] = []
    family: dict[str, int] = {}
    for tag, names, points in [*_signs(), *((t, [_words(t)], []) for t in added)]:
        if code:
            names = names + _in_code().get(tag, [])
        named = {i for c in names for i in hits(c)}
        there = [(c, h) for c in points if (h := hits(c))]
        # Words that point to other hashtags as well prove nothing without one that points only here.
        pointed = [h for _, h in there] if named or any(_pointing()[tuple(c)] == 1 for c, _ in there) else []
        if any(_count(head, c) for c in names):
            titled.add(tag)
        # A pointing word in the title helps only what the content points to as well, with its name or a second word
        # ("Shop opening" isn't #Chess).
        hint = tag in titled or bool(named or pointed) and any(_count(head, c) for c in points)
        if named or pointed or hint:
            top = parent(tag) or group_parent(added.get(tag, "")) or tag
            first = min([*named, *(h[0] for h in pointed)], default=len(body))
            found.append((tag, top, sum(weight[i] for i in named), sum(min(3, sum(weight[i] for i in h)) for h in pointed), len(pointed), first, hint))
            family[top] = family.get(top, 0) + (tag != top and bool(named))
    fits = [(n + p * (d > 1 or n > 0 or hint) + (d if d > 1 else 0) + _HINT * hint, first, tag) for tag, top, n, p, d, first, hint in found
            if n >= least or tag in titled or hint and (n or d > 1) or d >= (3 if short_text else 4) or n and (d or short_text and family[top] > 1)]
    best = max((n for n, _, _ in fits), default=0)
    return [tag for n, _, tag in sorted(fits, key=lambda x: (-x[0], x[1], x[2])) if n * 5 >= best or tag in titled]


def for_new(title: str, description: str, text: str, kind: str = "", hidden: frozenset[str] | set[str] = frozenset(),
            added: Mapping[str, str] = {}) -> list[str]:
    """Up to PICKED hashtags for a post being written, the same as in the app (Hashtags.pick; both are checked with
    testdata/hashtags-examples.txt). Only hashtags of the list and [added], fewer when fewer fit: the best fit first, each
    followed by the hashtag it falls under. [kind]: its file's ending, or "article". For code, [text] is rules.said_in_code."""
    out: list[str] = []
    last = _KIND.get(kind, "")

    def add(tag: str, most: int) -> None:
        for t in (tag, parent(tag) or group_parent(added.get(tag, ""))):
            if t and t not in hidden and t not in out and len(out) < most:
                out.append(t)

    for t in _FIRST.get(kind, ()):
        add(t, PICKED)
    for t in _fitting(title, description, text, added, kind in CODE):
        add(t, PICKED - (bool(last) and last not in hidden and last not in out))
    if last:
        add(last, PICKED)
    return out


def outside(text: str, added: Mapping[str, str] = {}) -> list[str]:
    """The words a text keeps using that are not in the list: they wait in the backlog for an admin (tagstore.waiting)."""
    return [t for t in _telling(text)[0] if not known(t, added) and own([t])][:5]
