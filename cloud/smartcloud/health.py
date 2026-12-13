"""Offline health-topics pack from the MedlinePlus health topics XML (regenerated daily by NLM at
https://medlineplus.gov/xml.html).

Kept: English topics only, with title, also-called names, the plain-language summary, related topic
names and the topic URL. Per MedlinePlus reuse terms, health-topic summaries are U.S. government work
(public domain); credit is requested. Dropped: the <site> links (many lead to copyrighted material such as
A.D.A.M. or drug monographs), other-language handout links, images. Nothing copyrighted is copied.
"""

import html
import re
import xml.etree.ElementTree as ET
from collections.abc import Iterator

ATTRIBUTION = "Source: MedlinePlus, National Library of Medicine."
NOTE = "General health information, not medical advice. Not from your document."
_TAG = re.compile(r"<[^>]+>")


def _text(html_text: str, limit: int = 900) -> str:
    text = html.unescape(_TAG.sub(" ", html.unescape(html_text or "")))
    text = re.sub(r"\s+([.,;:!?)])", r"\1", " ".join(text.split()))
    if len(text) <= limit:
        return text
    cut = text[:limit]
    end = cut.rfind(". ")
    return cut[: end + 1] if end > 200 else cut.rstrip() + "..."


def read_topics(path: str) -> Iterator[dict]:
    """Stream <health-topic> elements (the file is tens of MB) and yield trimmed English topics."""
    for _, el in ET.iterparse(path, events=("end",)):
        if el.tag != "health-topic":
            continue
        if el.get("language", "English") == "English" and el.get("title"):
            yield {
                "title": el.get("title"),
                "url": el.get("url", ""),
                "also_called": [a.text.strip() for a in el.findall("also-called") if a.text and a.text.strip()],
                "summary": _text("".join(el.findtext("full-summary") or "")),
                "related": [r.text.strip() for r in el.findall("related-topic") if r.text][:8],
                "groups": [g.text.strip() for g in el.findall("group") if g.text][:4],
            }
        el.clear()


def build_health_pack(topics: list[dict]) -> tuple[dict, list[dict]]:
    """(pack data, synonym candidates: each also-called name <-> its topic title, for review)."""
    entries = {t["title"]: {k: v for k, v in t.items() if k != "title" and v} for t in topics if t["summary"]}
    candidates = []
    for title, t in entries.items():
        for name in t.get("also_called", []):
            if name.lower() != title.lower() and len(name) <= 40:
                candidates.append({"type": "synonym", "from": name.lower(), "to": title.lower(), "installs": 0,
                                   "source": "medlineplus", "examples": [], "approved": False})
    data = {"version": 1, "lang": "en", "licence": "Public domain (U.S. National Library of Medicine)",
            "attribution": ATTRIBUTION, "note": NOTE, "topics": entries}
    return data, candidates


def index_names(data: dict) -> dict[str, str]:
    """lower-case title or also-called name -> title, for lookups."""
    out = {}
    for title, t in data.get("topics", {}).items():
        out[title.lower()] = title
        for name in t.get("also_called", []):
            out.setdefault(name.lower(), title)
    return out
