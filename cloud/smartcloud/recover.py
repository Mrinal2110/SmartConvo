"""Document recovery: read a PDF or photo the phone could not read well, and return clean blocks.

Typed PDF pages are read from the PDF's own text (pdfium) with line positions. Pages with little or no
text (scans) are rendered and read with OCR (RapidOCR on ONNX Runtime, CPU). Lines are then grouped
into rows, table rows, two-column reading order, headings and paragraphs, all by position rules.

Nothing is stored: the file lives in memory for the length of the request.
"""

import io
import statistics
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
        return d


@dataclass
class RecoveredPage:
    number: int
    source: str  # "text" | "ocr" | "empty"
    width: float
    height: float
    blocks: list[RecoveredBlock] = field(default_factory=list)

    def as_dict(self) -> dict:
        return {"page": self.number, "source": self.source, "width": round(self.width, 1),
                "height": round(self.height, 1), "blocks": [b.as_dict() for b in self.blocks]}


@lru_cache(maxsize=1)
def _ocr():
    from rapidocr_onnxruntime import RapidOCR
    return RapidOCR()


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


def recover_pdf(data: bytes, first_page: int = 1, last_page: int | None = None,
                time_budget_s: float = 50.0, force_ocr: bool = False) -> dict:
    import pypdfium2 as pdfium
    started = time.monotonic()
    pdf = pdfium.PdfDocument(io.BytesIO(data))
    try:
        total = len(pdf)
        last = min(last_page or total, total)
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
            if sum(len(s.text) for s in segments) < MIN_TEXT_CHARS:
                image = page.render(scale=RENDER_SCALE).to_pil()
                segments = [Segment(s.text, s.x0 / RENDER_SCALE, s.y0 / RENDER_SCALE, s.x1 / RENDER_SCALE,
                                    s.y1 / RENDER_SCALE, s.conf) for s in ocr_image(image)]
                source = "ocr" if segments else "empty"
            page.close()
            pages.append(RecoveredPage(n, source, width, height, _blocks(segments, n, width, source == "ocr")))
        return {"pages": [p.as_dict() for p in pages], "page_count": total, "next_page": next_page,
                "unreadable_pages": [p.number for p in pages if p.source == "empty"],
                "seconds": round(time.monotonic() - started, 2)}
    finally:
        pdf.close()


def recover_image(data: bytes) -> dict:
    from PIL import Image, ImageOps
    started = time.monotonic()
    image = ImageOps.exif_transpose(Image.open(io.BytesIO(data)))
    segments = ocr_image(image)
    page = RecoveredPage(1, "ocr" if segments else "empty", image.width, image.height,
                         _blocks(segments, 1, image.width, True))
    return {"pages": [page.as_dict()], "page_count": 1, "next_page": None,
            "unreadable_pages": [] if segments else [1], "seconds": round(time.monotonic() - started, 2)}
