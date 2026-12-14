"""OpenDataLoader PDF (Apache-2.0, Java) as a second reader inside document recovery.

Its local mode is deterministic, CPU-only and uses no AI model. Measured on our made-up documents, its
reading order and table finding are not better than our own rules on borderless tables and two-column
pages, so we don't replace our reader with it. We use it for the two things it does well:

1. Hidden text. Its safety filters drop text a reader can't see: low-contrast text found by rendering
   the page (white on white), text off the page, text too small to read and hidden layers (optional
   content). We run it with the filters on and off; text that only appears with them off is hidden. Hidden text is the usual way to
   slip instructions or fake terms into a shared PDF, so recovery never returns it.
2. Heading levels. Its headings carry a level (1 = top); we copy them onto our headings by text.

The PDF has to be a file for the Java reader: it is written to a private temporary folder (in memory
on Cloud Run) and deleted when the call returns.
"""

import json
import os
import re
import shutil
import subprocess
import tempfile
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field
from functools import lru_cache

TIMEOUT_S = float(os.environ.get("SC_ODL_TIMEOUT_S", "40"))


@lru_cache(maxsize=1)
def jar() -> str | None:
    """Path of the bundled OpenDataLoader jar when the package and a Java runtime are both installed."""
    if os.environ.get("SC_ODL") == "off" or not shutil.which("java"):
        return None
    try:
        import opendataloader_pdf
    except ImportError:
        return None
    path = os.path.join(os.path.dirname(opendataloader_pdf.__file__), "jar", "opendataloader-pdf-cli.jar")
    return path if os.path.isfile(path) else None


def available() -> bool:
    return jar() is not None


@dataclass
class OdlPage:
    headings: dict[str, int] = field(default_factory=dict)   # normalised heading text -> level
    texts: list[str] = field(default_factory=list)            # every text item, in reading order


def _norm(text: str) -> str:
    return re.sub(r"\W+", " ", text).strip().lower()


def _walk(node, pages: dict[int, OdlPage]) -> None:
    for kid in node.get("kids") or []:
        _item(kid, pages)
    for item in node.get("list items") or []:
        _item(item, pages)
    for row in node.get("rows") or []:
        for cell in row.get("cells") or []:
            _walk(cell, pages)


def _item(kid: dict, pages: dict[int, OdlPage]) -> None:
    page = kid.get("page number")
    content = kid.get("content")
    if isinstance(page, int) and isinstance(content, str) and content.strip():
        p = pages.setdefault(page, OdlPage())
        p.texts.append(content)
        if kid.get("type") == "heading" and isinstance(kid.get("heading level"), int):
            p.headings.setdefault(_norm(content), kid["heading level"])
    _walk(kid, pages)


def _run(pdf_path: str, out_dir: str, pages: str, safety: bool) -> dict:
    cmd = ["java", "-Xmx512m", "-jar", jar(), "-q", "-f", "json", "-o", out_dir, "--pages", pages]
    # With safety on, also render each page and drop low-contrast text (white on white): the costly check,
    # which can drop faint visible text too, so its result is only used to flag runs that are mostly hidden.
    cmd += ["--filter-hidden-text", "on"] if safety else ["--content-safety-off", "all"]
    subprocess.run(cmd + [pdf_path], check=True, capture_output=True, timeout=TIMEOUT_S)
    name = os.path.splitext(os.path.basename(pdf_path))[0] + ".json"
    with open(os.path.join(out_dir, name), encoding="utf-8") as f:
        return json.load(f)


def read(data: bytes, first_page: int, last_page: int) -> tuple[dict[int, OdlPage], dict[int, OdlPage]] | None:
    """Pages read with the safety filters on and off, or None when the reader is not available or fails."""
    if not available():
        return None
    with tempfile.TemporaryDirectory(prefix="odl-") as tmp:
        pdf_path = os.path.join(tmp, "doc.pdf")
        with open(pdf_path, "wb") as f:
            f.write(data)
        os.makedirs(os.path.join(tmp, "safe")); os.makedirs(os.path.join(tmp, "all"))
        pages = f"{first_page}-{last_page}"
        try:
            with ThreadPoolExecutor(2) as pool:
                safe_f = pool.submit(_run, pdf_path, os.path.join(tmp, "safe"), pages, True)
                all_f = pool.submit(_run, pdf_path, os.path.join(tmp, "all"), pages, False)
                safe_doc, all_doc = safe_f.result(), all_f.result()
        except (subprocess.SubprocessError, OSError, ValueError):
            return None
    safe: dict[int, OdlPage] = {}
    every: dict[int, OdlPage] = {}
    _walk(safe_doc, safe)
    _walk(all_doc, every)
    return safe, every


def hidden_words(safe: OdlPage | None, every: OdlPage | None) -> set[str]:
    """Words (lower case, 3+ letters) that appear on the page only when the safety filters are off."""
    if every is None:
        return set()
    seen = set(_words(" ".join(safe.texts))) if safe else set()
    return {w for w in _words(" ".join(every.texts)) if w not in seen}


def _words(text: str) -> list[str]:
    return [w for w in re.findall(r"[^\W\d_]{3,}|\d[\d,.]*", text.lower())]
