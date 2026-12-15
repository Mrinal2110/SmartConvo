"""Offline dictionary packs from Kaikki.org JSONL (Wiktionary data extracted by wiktextract).

The phone downloads a pack once and looks words up itself, so most "what does X mean" questions no
longer need a live lookup. Wiktionary text is CC BY-SA 4.0: the attribution travels inside the pack.

Per entry: part of speech, up to MAX_SENSES senses (gloss + one short example), synonyms, inflected
forms, and translations into Hindi and Telugu. English is trimmed to a frequency-ranked vocabulary;
every pack has a byte cap. Synonyms and forms also come out as *candidates* for synonyms.json, which
go through the usual review before they ship.
"""

import gzip
import io
import json
import urllib.request
from collections.abc import Iterable, Iterator

ATTRIBUTION = ("Definitions from Wiktionary (wiktionary.org), extracted by wiktextract / Kaikki.org (Tatu Ylonen), "
               "licensed CC BY-SA 4.0. Trimmed by SmartConvo.")
MAX_SENSES = 3
MAX_LIST = 6
TRANSLATE_TO = ("hi", "te")
SKIP_TAGS = {"obsolete", "archaic", "rare", "dated", "vulgar", "offensive", "derogatory", "slur"}


def read_jsonl(src: str) -> Iterator[dict]:
    raw = urllib.request.urlopen(src) if src.startswith("http") else open(src, "rb")
    stream = gzip.GzipFile(fileobj=raw) if src.endswith(".gz") else raw
    for line in io.TextIOWrapper(stream, encoding="utf-8"):
        line = line.strip()
        if line:
            try:
                yield json.loads(line)
            except json.JSONDecodeError:
                continue


def _clip(text: str, limit: int = 220) -> str:
    text = " ".join(str(text).split())
    return text if len(text) <= limit else text[: limit - 3].rstrip() + "..."


def trim_entry(e: dict) -> dict | None:
    senses = []
    for s in e.get("senses", []):
        if SKIP_TAGS & set(s.get("tags", [])) or not s.get("glosses"):
            continue
        sense = {"gloss": _clip(s["glosses"][-1])}
        examples = [x.get("text", "") for x in s.get("examples", []) if 0 < len(x.get("text", "")) <= 160]
        if examples:
            sense["example"] = _clip(examples[0], 160)
        senses.append(sense)
        if len(senses) == MAX_SENSES:
            break
    if not senses:
        return None
    word = e["word"]

    def words(items: Iterable[dict]) -> list[str]:
        out = []
        for item in items:
            w = item.get("word", "").strip()
            if w and w != word and w not in out and len(w) <= 40:
                out.append(w)
        return out[:MAX_LIST]

    syn = words(list(e.get("synonyms", [])) + [x for s in e.get("senses", []) for x in s.get("synonyms", [])])
    forms = []
    for f in e.get("forms", []):
        form = f.get("form", "").strip()
        if form and form != word and form not in forms and " " not in form and not ({"table-tags", "inflection-template"} & set(f.get("tags", []))):
            forms.append(form)
    translations: dict[str, list[str]] = {}
    for t in e.get("translations", []):
        code = t.get("lang_code") or t.get("code")
        w = t.get("word", "").strip()
        if code in TRANSLATE_TO and w and w not in translations.get(code, []) and len(translations.get(code, [])) < 3:
            translations.setdefault(code, []).append(w)
    out = {"pos": e.get("pos", ""), "senses": senses}
    if syn:
        out["synonyms"] = syn
    if forms:
        out["forms"] = forms[:MAX_LIST]
    if translations:
        out["translations"] = translations
    return out


def build_dictionary(entries: Iterable[dict], lang: str, vocab: list[str] | None, max_bytes: int) -> tuple[dict, list[dict]]:
    """(dictionary pack data, synonym/form candidates). vocab is frequency-ordered; None keeps all words."""
    rank = {w: i for i, w in enumerate(vocab)} if vocab is not None else None
    found: dict[str, list[dict]] = {}
    for e in entries:
        if e.get("lang_code") != lang or not e.get("word"):
            continue
        word = e["word"]
        key = word.lower()
        if rank is not None and key not in rank:
            continue
        trimmed = trim_entry(e)
        if trimmed:
            found.setdefault(word, []).append(trimmed)
    order = sorted(found, key=lambda w: (rank.get(w.lower(), 0) if rank else 0, w))
    kept: dict[str, list[dict]] = {}
    size = 0
    for word in order:
        cost = len(json.dumps({word: found[word]}, ensure_ascii=False).encode("utf-8"))
        if size + cost > max_bytes:
            break
        kept[word] = found[word]
        size += cost
    candidates = []
    for word, items in kept.items():
        for item in items:
            for s in item.get("synonyms", []):
                candidates.append({"type": "synonym", "from": word.lower(), "to": s.lower(), "installs": 0,
                                   "source": "wiktionary", "examples": [], "approved": False})
            for f in item.get("forms", []):
                candidates.append({"type": "form", "from": f.lower(), "to": word.lower(), "installs": 0,
                                   "source": "wiktionary", "examples": [], "approved": False})
    data = {"version": 1, "lang": lang, "licence": "CC BY-SA 4.0", "attribution": ATTRIBUTION, "entries": kept}
    return data, candidates
