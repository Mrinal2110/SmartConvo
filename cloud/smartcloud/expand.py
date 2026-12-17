"""Question understanding: other ways to say the same question, so a missed answer can be searched again.

Sources, in order of trust: the reviewed knowledge pack (synonyms, phrases, concepts), then WordNet,
then spelling correction. No model is used. Each variant says which strategy produced it, so the app
can report back which strategy found the answer (that is what the learning step counts).
"""

import json
import os
import re
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

from .text import STOPWORDS, content_words, normalize, words

PACK_DIR = Path(os.environ.get("SC_PACK_DIR", Path(__file__).resolve().parent.parent / "packs" / "base"))


@dataclass
class Variant:
    query: str
    strategy: str
    weight: float

    def as_dict(self) -> dict:
        return {"query": self.query, "strategy": self.strategy, "weight": self.weight}


@dataclass
class Pack:
    groups: list[set[str]]
    phrases: list[tuple[str, str]]
    concepts: list[dict]


def load_pack(directory: Path = PACK_DIR) -> Pack:
    def read(name: str) -> dict:
        path = directory / name
        return json.loads(path.read_text("utf-8")) if path.exists() else {}

    syn = read("synonyms.json")
    groups = [{normalize(w) for w in g.get("words", [])} for g in syn.get("groups", [])]
    phrases = [(normalize(p["from"]), normalize(p["to"])) for p in syn.get("phrases", []) if "from" in p and "to" in p]
    concepts = read("concepts.json").get("concepts", [])
    return Pack(groups, phrases, concepts)


@lru_cache(maxsize=1)
def _pack() -> Pack:
    return load_pack()


@lru_cache(maxsize=1)
def _wordnet():
    try:
        from nltk.corpus import wordnet
        wordnet.ensure_loaded()
        return wordnet
    except Exception:  # data not installed: WordNet step is skipped
        return None


@lru_cache(maxsize=1)
def _speller():
    try:
        import importlib.resources

        from symspellpy import SymSpell
        sym = SymSpell(max_dictionary_edit_distance=2, prefix_length=7)
        path = importlib.resources.files("symspellpy") / "frequency_dictionary_en_82_765.txt"
        sym.load_dictionary(str(path), term_index=0, count_index=1)
        return sym
    except Exception:
        return None


def _usage(wn, word: str, pos: str) -> int:
    """How often the word is used in this part of speech (WordNet's tagged-corpus counts)."""
    base = wn.morphy(word, pos)
    if not base:
        return 0
    return sum(l.count() for s in wn.synsets(base, pos=pos) for l in s.lemmas() if l.name().lower() == base)


def wordnet_synonyms(word: str, limit: int = 2) -> list[str]:
    """Single-word synonyms from WordNet noun senses that real text actually uses.

    WordNet lists rare senses too (stop -> a card game), so a sense is kept only when the asked word is
    attested in it (tagged-corpus count > 0), and only synonyms that are themselves attested are returned.
    """
    wn = _wordnet()
    if wn is None or len(word) < 4:
        return []
    base = wn.morphy(word, wn.NOUN)
    if not base or _usage(wn, word, wn.VERB) > _usage(wn, word, wn.NOUN):
        return []  # mostly a verb ("fall", "stop", "pay"): its noun synonyms would change the meaning
    out: list[str] = []
    for synset in wn.synsets(base, pos=wn.NOUN)[:3]:
        own = [lemma for lemma in synset.lemmas() if lemma.name().lower() == base]
        if not own or own[0].count() == 0:
            continue
        for lemma in synset.lemmas():
            name = lemma.name()
            if name[0].isupper() or "_" in name or name.lower() in (word, base) or lemma.count() == 0:
                continue
            if name.lower() not in out and name.lower() not in STOPWORDS:
                out.append(name.lower())
    return out[:limit]


def _swap(text: str, word: str, other: str) -> str:
    return re.sub(rf"\b{re.escape(word)}\b", other, text)


def spell_fix(question: str) -> str:
    sym = _speller()
    if sym is None:
        return question
    from symspellpy import Verbosity
    fixed = []
    for w in words(question):
        if len(w) < 4 or any(c.isdigit() for c in w):
            fixed.append(w)
            continue
        hits = sym.lookup(w, Verbosity.TOP, max_edit_distance=2)
        fixed.append(hits[0].term if hits and hits[0].distance > 0 else w)
    return " ".join(fixed)


def expand(question: str, max_variants: int = 8, pack: Pack | None = None) -> list[Variant]:
    pack = pack or _pack()
    original = " ".join(words(question))
    variants: list[Variant] = []

    def add(query: str, strategy: str, weight: float) -> None:
        query = " ".join(query.split())
        if query and query != original and all(v.query != query for v in variants):
            variants.append(Variant(query, strategy, weight))

    q = spell_fix(question)
    if q != original:
        changed = [f"{a}->{b}" for a, b in zip(original.split(), q.split()) if a != b]
        add(q, "spelling:" + ",".join(changed) if len(original.split()) == len(q.split()) else "spelling", 0.95)

    for src, dst in pack.phrases:
        if src in q:
            add(q.replace(src, dst), f"phrase:{src}->{dst}", 0.9)

    for concept in pack.concepts:
        cues = [normalize(c) for c in concept.get("cues", [])]
        if any(c in q for c in cues) or normalize(concept.get("name", "")) in q.split():
            add(" ".join(concept.get("terms", [])), f"concept:{concept.get('name', '')}", 0.85)

    terms = content_words(q)
    pool: list[str] = []
    for word in terms:
        for group in pack.groups:
            if word in group:
                for other in sorted(group - {word}):
                    add(_swap(q, word, other), f"synonym:{word}->{other}", 0.8)
                    pool.append(other)

    for word in terms:
        for other in wordnet_synonyms(word):
            add(_swap(q, word, other), f"wordnet:{word}->{other}", 0.55)
            pool.append(other)

    # One wide keyword query: the question's key words plus every alternative found above.
    add(" ".join(dict.fromkeys(terms + pool)), "keywords+alternatives", 0.5)
    variants.sort(key=lambda v: -v.weight)
    return variants[:max_variants]
