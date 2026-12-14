"""Knowledge lookups for hard words: free public sources, only the term is sent, results are cached
and always labelled as "not from your document".

Sources (all free, commercial use allowed with credit):
- Wiktionary definitions (CC BY-SA 4.0)
- Simple English Wikipedia, then English Wikipedia summaries (CC BY-SA 4.0)
- MedlinePlus health topics (U.S. National Library of Medicine, public domain text; credit asked)
"""

import html
import os
import re
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from urllib.parse import quote

import httpx

USER_AGENT = os.environ.get("SC_USER_AGENT", "SmartConvoCloud/0.1 (knowledge lookups; contact via app listing)")
CACHE_TTL_S = 7 * 24 * 3600
CACHE_MAX = 5000
_TERM = re.compile(r"^[A-Za-z][A-Za-z' \-]{0,58}[A-Za-z]$|^[A-Za-z]$")
_TAG = re.compile(r"<[^>]+>")


@dataclass
class Fact:
    term: str
    text: str
    source: str
    url: str
    licence: str
    note: str = ""

    def as_dict(self) -> dict:
        d = {"term": self.term, "text": self.text, "source": self.source, "url": self.url,
             "licence": self.licence, "from_document": False,
             "label": f"Not from your document. Source: {self.source}."}
        if self.note:
            d["note"] = self.note
        return d


def valid_term(term: str) -> bool:
    """Letters only, at most 5 words: keeps numbers, IDs and sentences from being sent out."""
    term = term.strip()
    return bool(_TERM.match(term)) and len(term.split()) <= 5


def _clean(text: str, limit: int = 600) -> str:
    text = " ".join(html.unescape(_TAG.sub("", text)).split())
    if len(text) <= limit:
        return text
    cut = text[:limit]
    end = cut.rfind(". ")
    return cut[: end + 1] if end > 100 else cut.rstrip() + "..."


DICTIONARY_FILE = os.environ.get("SC_DICTIONARY_FILE", "")  # built by `packtool dictionary`; empty = none
HEALTH_FILE = os.environ.get("SC_HEALTH_FILE", "")          # built by `packtool health`; empty = none


class Knowledge:
    def __init__(self, client: httpx.Client | None = None, dictionary_file: str = DICTIONARY_FILE,
                 health_file: str = HEALTH_FILE):
        self.client = client or httpx.Client(timeout=6.0, headers={"User-Agent": USER_AGENT}, follow_redirects=True)
        self.cache: dict[tuple[str, str], tuple[float, list[dict]]] = {}
        self.offline: dict[str, list[dict]] = {}
        if dictionary_file and os.path.exists(dictionary_file):
            import json
            with open(dictionary_file, encoding="utf-8") as f:
                self.offline = {w.lower(): v for w, v in json.load(f).get("entries", {}).items()}
        self.health: dict = {}
        self.health_names: dict[str, str] = {}
        if health_file and os.path.exists(health_file):
            import json

            from .health import index_names
            with open(health_file, encoding="utf-8") as f:
                self.health = json.load(f)
            self.health_names = index_names(self.health)

    def _offline_health(self, term: str) -> Fact | None:
        title = self.health_names.get(term.lower())
        if not title:
            return None
        from .health import NOTE
        topic = self.health["topics"][title]
        return Fact(term, topic["summary"], "MedlinePlus (U.S. National Library of Medicine)", topic.get("url", ""),
                    "Public domain (NLM); Source: MedlinePlus, National Library of Medicine", NOTE)

    def _offline(self, term: str) -> Fact | None:
        """The same Wiktionary text from the downloaded dictionary pack: no network call at all."""
        items = self.offline.get(term.lower())
        if not items:
            return None
        sense = items[0]["senses"][0]
        pos = items[0].get("pos", "")
        text = f"({pos}) {sense['gloss']}" if pos else sense["gloss"]
        return Fact(term, text, "Wiktionary", f"https://en.wiktionary.org/wiki/{quote(term)}", "CC BY-SA 4.0")

    def lookup(self, term: str, kind: str = "explain") -> list[dict]:
        term = " ".join(term.strip().split())
        key = (kind, term.lower())
        hit = self.cache.get(key)
        if hit and time.time() - hit[0] < CACHE_TTL_S:
            return hit[1]
        order = {"define": [self._offline, self._wiktionary, self._wikipedia],
                 "explain": [self._wikipedia, self._wiktionary],
                 "health": [self._offline_health, self._medlineplus, self._wikipedia]}.get(kind, [self._wikipedia])
        results: list[dict] = []
        for source in order:
            try:
                fact = source(term)
            except (httpx.HTTPError, ValueError, ET.ParseError, KeyError):
                fact = None  # one source failing never fails the lookup
            if fact:
                results.append(fact.as_dict())
                break
        if len(self.cache) >= CACHE_MAX:
            self.cache.pop(next(iter(self.cache)))
        self.cache[key] = (time.time(), results)
        return results

    def _wiktionary(self, term: str) -> Fact | None:
        r = self.client.get(f"https://en.wiktionary.org/api/rest_v1/page/definition/{quote(term)}")
        if r.status_code != 200:
            return None
        for entry in r.json().get("en", []):
            for d in entry.get("definitions", []):
                text = _clean(d.get("definition", ""))
                if text:
                    pos = entry.get("partOfSpeech", "").lower()
                    return Fact(term, f"({pos}) {text}" if pos else text, "Wiktionary",
                                f"https://en.wiktionary.org/wiki/{quote(term)}", "CC BY-SA 4.0")
        return None

    def _wikipedia(self, term: str) -> Fact | None:
        for host, name in (("simple.wikipedia.org", "Simple English Wikipedia"), ("en.wikipedia.org", "Wikipedia")):
            r = self.client.get(f"https://{host}/api/rest_v1/page/summary/{quote(term.replace(' ', '_'))}")
            if r.status_code != 200:
                continue
            data = r.json()
            if data.get("type") == "disambiguation" or not data.get("extract"):
                continue
            url = data.get("content_urls", {}).get("desktop", {}).get("page", f"https://{host}/wiki/{quote(term)}")
            return Fact(term, _clean(data["extract"]), name, url, "CC BY-SA 4.0")
        return None

    def _medlineplus(self, term: str) -> Fact | None:
        r = self.client.get("https://wsearch.nlm.nih.gov/ws/query",
                            params={"db": "healthTopics", "term": term, "retmax": 1})
        if r.status_code != 200:
            return None
        root = ET.fromstring(r.content)
        doc = root.find(".//document")
        if doc is None:
            return None
        parts = {c.get("name"): "".join(c.itertext()) for c in doc.findall("content")}
        summary = parts.get("FullSummary") or parts.get("snippet") or ""
        if not summary:
            return None
        from .health import NOTE
        return Fact(term, _clean(summary), "MedlinePlus (U.S. National Library of Medicine)", doc.get("url", ""),
                    "Public domain (NLM); Source: MedlinePlus, National Library of Medicine", NOTE)
