"""Document recovery: read a PDF or photo the phone could not read well, and return clean blocks.

Typed PDF pages are read from the PDF's own text (pdfium) with line positions. Pages with little or no
text (scans) are rendered and read with OCR (RapidOCR on ONNX Runtime, CPU). Lines are then grouped
into rows, table rows, two-column reading order, headings and paragraphs, all by position rules.

Nothing is stored: the file lives in memory for the length of the request.
"""

import io
import os
import re
import shutil
import statistics
import subprocess
import tempfile
import time
from dataclasses import dataclass, field
from functools import lru_cache

MIN_TEXT_CHARS = 25    # fewer characters than this on a page = treat as a scan
RENDER_SCALE = 200 / 72  # 200 dpi is enough for body text and keeps OCR fast on CPU


@dataclass
class Segment:
    text: str
    x0: float
    y0: float  # top, in page units growing downwards
    x1: float
    y1: float
    conf: float = 1.0

    @property
    def height(self) -> float:
        return self.y1 - self.y0

    @property
    def mid(self) -> float:
        return (self.y0 + self.y1) / 2


@dataclass
class RecoveredBlock:
    id: str
    kind: str  # heading | para | table_row | field (label: value)
    text: str
    bbox: list[float]
    cells: list[str] | None = None
    conf: float | None = None
    table: str | None = None          # rows of one table share this id
    header: list[str] | None = None   # that table's header cells, when it has a header row
    level: int | None = None          # heading level (1 = top) when a reader gave one

    def as_dict(self) -> dict:
        d = {"id": self.id, "kind": self.kind, "text": self.text, "bbox": [round(v, 1) for v in self.bbox]}
        if self.cells is not None:
            d["cells"] = self.cells
        if self.table is not None:
            d["table"] = self.table
        if self.header is not None:
            d["header"] = self.header
        if self.conf is not None:
            d["conf"] = round(self.conf, 3)
        if self.level is not None:
            d["level"] = self.level
        return d


@dataclass
class RecoveredPage:
    number: int
    source: str  # "text" | "rapidocr" | "tesseract:<langs>" | "empty"
    width: float
    height: float
    blocks: list[RecoveredBlock] = field(default_factory=list)
    hidden_dropped: int = 0  # text runs left out because a reader can't see them

    def as_dict(self) -> dict:
        d = {"page": self.number, "source": self.source, "width": round(self.width, 1),
             "height": round(self.height, 1), "blocks": [b.as_dict() for b in self.blocks]}
        if self.hidden_dropped:
            d["hidden_dropped"] = self.hidden_dropped
        return d


@lru_cache(maxsize=1)
def _ocr():
    from rapidocr_onnxruntime import RapidOCR
    return RapidOCR()


# Tesseract (Apache-2.0) reads Indian scripts that RapidOCR's model doesn't. Script name from Tesseract's
# own detection (OSD) -> language pack, always with English for mixed pages.
SCRIPT_LANGS = {"Telugu": "tel", "Tamil": "tam", "Kannada": "kan", "Bengali": "ben", "Devanagari": "hin"}
TESSERACT = shutil.which("tesseract")


def tesseract_langs() -> set[str]:
    if not TESSERACT:
        return set()
    out = subprocess.run([TESSERACT, "--list-langs"], capture_output=True, text=True, timeout=10).stdout
    return {line.strip() for line in out.splitlines()[1:] if line.strip()}


def detect_script(png_path: str) -> str | None:
    """Tesseract OSD: 'Telugu', 'Devanagari', 'Latin', ... or None when unsure."""
    if not TESSERACT:
        return None
    r = subprocess.run([TESSERACT, png_path, "-", "--psm", "0"], capture_output=True, text=True, timeout=30)
    script, conf = None, 0.0
    for line in r.stdout.splitlines():
        if line.startswith("Script:"):
            script = line.split(":", 1)[1].strip()
        elif line.startswith("Script confidence:"):
            conf = float(line.split(":", 1)[1])
    return script if script and conf >= 1.0 else None


def ocr_tesseract(image, langs: str) -> list[Segment]:
    """Tesseract word boxes (TSV), joined into line segments."""
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, "page.png")
        image.convert("RGB").save(path)
        r = subprocess.run([TESSERACT, path, "-", "-l", langs, "--psm", "3", "tsv"],
                           capture_output=True, text=True, timeout=120)
    lines: dict[tuple, list] = {}
    for row in r.stdout.splitlines()[1:]:
        cols = row.split("\t")
        if len(cols) < 12 or not cols[11].strip() or float(cols[10]) < 0:
            continue
        left, top, width, height = (int(cols[i]) for i in (6, 7, 8, 9))
        lines.setdefault((cols[2], cols[3], cols[4]), []).append((left, top, width, height, float(cols[10]), cols[11]))
    out = []
    for words in lines.values():
        words.sort()
        # Split a line at wide gaps so table cells stay separate cells.
        group = [words[0]]
        for w in words[1:]:
            prev = group[-1]
            if w[0] - (prev[0] + prev[2]) > 2.5 * max(prev[3], 1):
                out.append(_tess_segment(group))
                group = []
            group.append(w)
        out.append(_tess_segment(group))
    return out


def _tess_segment(words: list) -> Segment:
    return Segment(" ".join(w[5] for w in words), min(w[0] for w in words), min(w[1] for w in words),
                   max(w[0] + w[2] for w in words), max(w[1] + w[3] for w in words),
                   min(w[4] for w in words) / 100.0)


# Unicode blocks of the Indian scripts we have Tesseract packs for.
SCRIPT_RANGES = {"hin": (0x0900, 0x097F), "ben": (0x0980, 0x09FF), "tam": (0x0B80, 0x0BFF),
                 "tel": (0x0C00, 0x0C7F), "kan": (0x0C80, 0x0CFF)}
TRUST_RAPIDOCR = 0.85  # mean confidence above which a RapidOCR (Latin model) result is kept as is


def _dominant_indic(text: str) -> str | None:
    counts = {code: sum(1 for ch in text if lo <= ord(ch) <= hi) for code, (lo, hi) in SCRIPT_RANGES.items()}
    latin = sum(1 for ch in text if ch.isascii() and ch.isalpha())
    code, n = max(counts.items(), key=lambda kv: kv[1])
    return code if n > latin and n >= 5 else None


_DIGITS = re.compile(r"\d[\d,.]*\d|\d")


def _overlap(a: Segment, b: Segment) -> bool:
    dy = min(a.y1, b.y1) - max(a.y0, b.y0)
    dx = min(a.x1, b.x1) - max(a.x0, b.x0)
    return dy > 0.5 * min(a.height, b.height) and dx > 0


def reconcile_digits(tess: list[Segment], rapid: list[Segment]) -> list[Segment]:
    """Tesseract's Indian-script models misread Latin digits now and then (18,000 -> 78,000), and
    RapidOCR reads digits well even on those pages. Where both read the same number of amounts in
    the same place but disagree, use RapidOCR's digits and lower the confidence so the app can say "check"."""
    out = []
    for t in tess:
        t_nums = _DIGITS.findall(t.text)
        if t_nums:
            r_nums = [n for r in rapid if _overlap(t, r) for n in _DIGITS.findall(r.text)]
            if len(r_nums) == len(t_nums) and r_nums != t_nums:
                fixed = iter(r_nums)
                text = _DIGITS.sub(lambda _m: next(fixed), t.text)
                t = Segment(text, t.x0, t.y0, t.x1, t.y1, min(t.conf, 0.5))
        out.append(t)
    return out


def ocr_page(image, lang_hint: str | None = None) -> tuple[list[Segment], str]:
    """Pick the OCR engine per page.

    1. The app's language hint (e.g. "tel+eng"), when those packs are installed: Tesseract.
    2. Tesseract's script detection (needs a fair amount of text on the page).
    3. RapidOCR; if it isn't confident, a quick Tesseract pass with all Indian packs decides the script,
       and the page is read again with just that script + English.
    """
    have = tesseract_langs()

    def tess(langs: str, rapid: list[Segment] | None = None) -> tuple[list[Segment], str]:
        return reconcile_digits(ocr_tesseract(image, langs), rapid if rapid is not None else ocr_image(image)), \
            f"tesseract:{langs}"

    if lang_hint and set(lang_hint.split("+")) <= have and lang_hint != "eng":
        return tess(lang_hint)
    indic = [c for c in SCRIPT_RANGES if c in have]
    eng = "+eng" if "eng" in have else ""
    if indic:
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "page.png")
            image.convert("RGB").save(path)
            code = SCRIPT_LANGS.get(detect_script(path) or "")
        if code in indic:
            return tess(code + eng)
    segments = ocr_image(image)
    confident = segments and statistics.mean(s.conf for s in segments) >= TRUST_RAPIDOCR
    if confident or not indic:
        return segments, "rapidocr"
    probe = ocr_tesseract(image, "+".join(indic) + eng)
    code = _dominant_indic(" ".join(s.text for s in probe))
    if code:
        return tess(code + eng, segments)
    return segments, "rapidocr"


def ocr_image(image) -> list[Segment]:
    """OCR a PIL image or numpy array into segments (pixel units)."""
    import numpy as np
    arr = np.asarray(image.convert("RGB")) if hasattr(image, "convert") else image
    result, _ = _ocr()(arr)
    out = []
    for box, text, conf in result or []:
        xs, ys = [p[0] for p in box], [p[1] for p in box]
        out.append(Segment(text.strip(), min(xs), min(ys), max(xs), max(ys), float(conf)))
    return [s for s in out if s.text]


def _pdf_segments(page) -> list[Segment]:
    """Text segments of a typed PDF page, from pdfium's text rectangles (one per run of text)."""
    textpage = page.get_textpage()
    height = page.get_height()
    out = []
    for i in range(textpage.count_rects()):
        left, bottom, right, top = textpage.get_rect(i)
        text = textpage.get_text_bounded(left, bottom, right, top).strip()
        if text:
            out.append(Segment(" ".join(text.split()), left, height - top, right, height - bottom))
    textpage.close()
    return out


def _rows(segments: list[Segment]) -> list[list[Segment]]:
    """Segments whose vertical middles line up form one row, left to right."""
    rows: list[list[Segment]] = []
    for s in sorted(segments, key=lambda s: (s.mid, s.x0)):
        if rows:
            last = rows[-1]
            tol = 0.5 * min(statistics.median(x.height for x in last), s.height)
            if abs(statistics.mean(x.mid for x in last) - s.mid) <= tol:
                last.append(s)
                continue
        rows.append([s])
    return [sorted(r, key=lambda s: s.x0) for r in rows]


def _merge_close(row: list[Segment]) -> list[Segment]:
    """Join pieces of one phrase split by small gaps; keep big gaps (table cells, columns) apart."""
    out: list[Segment] = []
    for s in row:
        if out:
            prev = out[-1]
            char_w = max((prev.x1 - prev.x0) / max(len(prev.text), 1), 1.0)
            if s.x0 - prev.x1 < 2.5 * char_w:
                out[-1] = Segment(f"{prev.text} {s.text}", prev.x0, min(prev.y0, s.y0), s.x1, max(prev.y1, s.y1),
                                  min(prev.conf, s.conf))
                continue
        out.append(s)
    return out


def _columns(segments: list[Segment], page_width: float) -> list[list[Segment]]:
    """Split into left and right columns when a clear gutter runs down the middle of the page."""
    if len(segments) < 8:
        return [segments]
    best_gap, best_x = 0.0, None
    for x in [page_width * f / 100 for f in range(35, 66, 2)]:
        crossing = sum(1 for s in segments if s.x0 < x < s.x1)
        if crossing <= 0.1 * len(segments):
            left = sum(1 for s in segments if s.x1 <= x)
            right = sum(1 for s in segments if s.x0 >= x)
            if min(left, right) >= 0.25 * len(segments):
                score = min(left, right)
                if score > best_gap:
                    best_gap, best_x = score, x
    if best_x is None:
        return [segments]
    full = [s for s in segments if s.x0 < best_x < s.x1]
    left = [s for s in segments if s.x1 <= best_x]
    right = [s for s in segments if s.x0 >= best_x]
    # A table also has a gap down the middle, but its cells are short (a label, an amount).
    # Text columns are lines of running text, several words each.
    def words_per_line(side: list[Segment]) -> float:
        return statistics.mean(len(s.text.split()) for s in side)
    if min(words_per_line(left), words_per_line(right)) < 3.0:
        return [segments]
    # Full-width lines (titles) stay first; then the left column, then the right.
    return [full, left, right] if full else [left, right]


def _blocks(segments: list[Segment], page_no: int, page_width: float, ocr: bool) -> list[RecoveredBlock]:
    blocks: list[RecoveredBlock] = []
    if not segments:
        return blocks
    body_h = statistics.median(s.height for s in segments)

    def new_id() -> str:
        return f"p{page_no}b{len(blocks) + 1}"

    for column in _columns(segments, page_width):
        para: list[Segment] = []

        def flush() -> None:
            if para:
                text = " ".join(s.text for s in para)
                bbox = [min(s.x0 for s in para), min(s.y0 for s in para), max(s.x1 for s in para), max(s.y1 for s in para)]
                conf = min(s.conf for s in para) if ocr else None
                blocks.append(RecoveredBlock(new_id(), "para", text, bbox, conf=conf))
                para.clear()

        prev_bottom = None
        for row in _rows(column):
            cells = _merge_close(row)
            line_h = max(s.height for s in cells)
            gap = (cells[0].y0 - prev_bottom) if prev_bottom is not None else 0
            prev_bottom = max(s.y1 for s in cells)
            text = " ".join(c.text for c in cells)
            bbox = [cells[0].x0, min(c.y0 for c in cells), cells[-1].x1, max(c.y1 for c in cells)]
            conf = min(c.conf for c in cells) if ocr else None
            if len(cells) >= 2:
                flush()
                blocks.append(RecoveredBlock(new_id(), "table_row", " | ".join(c.text for c in cells), bbox,
                                             cells=[c.text for c in cells], conf=conf))
                continue
            label, sep, value = text.partition(":")
            if sep and value.strip() and 0 < len(label.split()) <= 5 and len(label) <= 40:
                flush()
                blocks.append(RecoveredBlock(new_id(), "field", text, bbox, cells=[label.strip(), value.strip()],
                                             conf=conf))
                continue
            words = text.split()
            looks_heading = (len(words) <= 10 and not text.rstrip().endswith((".", ",", ";"))
                             and (line_h >= 1.2 * body_h or text.isupper() or text.endswith(":")))
            if looks_heading:
                flush()
                blocks.append(RecoveredBlock(new_id(), "heading", text, bbox, conf=conf))
                continue
            if para and gap > 0.8 * body_h:
                flush()
            para.append(cells[0])
        flush()
    _group_tables(blocks, page_no)
    return blocks


def _group_tables(blocks: list[RecoveredBlock], page_no: int) -> None:
    """Consecutive table rows with the same number of cells are one table; a first row without
    digits is its header, and every row carries it so a single row can be read on its own."""
    run: list[RecoveredBlock] = []
    count = 0

    def close() -> None:
        nonlocal count
        if len(run) >= 2:
            count += 1
            first = run[0].cells or []
            header = first if not any(ch.isdigit() for ch in "".join(first)) else None
            for row in run:
                row.table = f"p{page_no}t{count}"
                if header and row is not run[0]:
                    row.header = header
        run.clear()

    for b in blocks:
        if b.kind == "table_row" and (not run or len(b.cells or []) == len(run[-1].cells or [])):
            run.append(b)
        else:
            close()
            if b.kind == "table_row":
                run.append(b)
    close()


def _mostly_hidden(seg: Segment, hidden: set[str]) -> bool:
    """A text run whose words are mostly ones only a hidden-text reading has."""
    from .odl import _words
    words = _words(seg.text)
    return bool(words) and sum(w in hidden for w in words) >= max(1, 0.6 * len(words))


def recover_pdf(data: bytes, first_page: int = 1, last_page: int | None = None,
                time_budget_s: float = 50.0, force_ocr: bool = False, lang_hint: str | None = None,
                reader: str = "auto", name: str = "Document") -> dict:
    """[reader]: "auto" = our rules, checked by OpenDataLoader for hidden text and heading levels when it is
    installed; "rules" = our rules only."""
    import pypdfium2 as pdfium
    from . import odl
    from .dore_format import to_dore
    started = time.monotonic()
    pdf = pdfium.PdfDocument(io.BytesIO(data))
    try:
        total = len(pdf)
        last = min(last_page or total, total)
        second = odl.read(data, max(first_page, 1), last) if reader == "auto" and not force_ocr and last >= first_page else None
        pages: list[RecoveredPage] = []
        next_page = None
        for n in range(max(first_page, 1), last + 1):
            if time.monotonic() - started > time_budget_s:
                next_page = n
                break
            page = pdf[n - 1]
            width, height = page.get_width(), page.get_height()
            segments = [] if force_ocr else _pdf_segments(page)
            source = "text"
            dropped = 0
            if second is not None and segments:
                hidden = odl.hidden_words(second[0].get(n), second[1].get(n))
                if hidden:
                    kept = [s for s in segments if not _mostly_hidden(s, hidden)]
                    dropped = len(segments) - len(kept)
                    segments = kept
            if sum(len(s.text) for s in segments) < MIN_TEXT_CHARS and not dropped:
                image = page.render(scale=RENDER_SCALE).to_pil()
                found, engine = ocr_page(image, lang_hint)
                segments = [Segment(s.text, s.x0 / RENDER_SCALE, s.y0 / RENDER_SCALE, s.x1 / RENDER_SCALE,
                                    s.y1 / RENDER_SCALE, s.conf) for s in found]
                source = engine if segments else "empty"
            page.close()
            blocks = _blocks(segments, n, width, source != "text")
            if second is not None and n in second[0]:
                levels = second[0][n].headings
                for b in blocks:
                    if b.kind == "heading":
                        b.level = levels.get(odl._norm(b.text))
            pages.append(RecoveredPage(n, source, width, height, blocks, dropped))
        result = {"pages": [p.as_dict() for p in pages], "page_count": total, "next_page": next_page,
                  "unreadable_pages": [p.number for p in pages if p.source == "empty"],
                  "reader": "rules+opendataloader" if second is not None else "rules",
                  "seconds": round(time.monotonic() - started, 2)}
        result["dore"] = to_dore(result, name)
        return result
    finally:
        pdf.close()


def recover_image(data: bytes, lang_hint: str | None = None, name: str = "Photo") -> dict:
    from PIL import Image, ImageOps
    started = time.monotonic()
    image = ImageOps.exif_transpose(Image.open(io.BytesIO(data)))
    segments, engine = ocr_page(image, lang_hint)
    page = RecoveredPage(1, engine if segments else "empty", image.width, image.height,
                         _blocks(segments, 1, image.width, True))
    result = {"pages": [page.as_dict()], "page_count": 1, "next_page": None,
              "unreadable_pages": [] if segments else [1], "reader": "rules",
              "seconds": round(time.monotonic() - started, 2)}
    from .dore_format import to_dore
    result["dore"] = to_dore(result, name)
    return result
