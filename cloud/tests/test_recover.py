from smartcloud.recover import recover_image, recover_pdf


def _blocks(result, page=0):
    return result["pages"][page]["blocks"]


def test_typed_pdf_table_and_headings(fixtures):
    r = recover_pdf((fixtures / "typed.pdf").read_bytes())
    p1 = _blocks(r, 0)
    assert p1[0]["kind"] == "heading" and p1[0]["text"] == "RENTAL AGREEMENT"
    rows = [b for b in p1 if b["kind"] == "table_row"]
    assert rows[1]["cells"] == ["Monthly rent", "Rs 18,000", "5th of month"]
    assert rows[1]["header"] == ["Item", "Amount", "Due"]
    assert r["pages"][0]["source"] == "text"


def test_two_columns_read_in_order(fixtures):
    r = recover_pdf((fixtures / "typed.pdf").read_bytes(), first_page=2, last_page=2)
    paras = [b["text"] for b in _blocks(r) if b["kind"] == "para"]
    assert paras[0].startswith("Left column") and "passengers lean forward" in paras[0]
    assert paras[1].startswith("Right column")


def test_scanned_pdf_uses_ocr(fixtures):
    r = recover_pdf((fixtures / "scan.pdf").read_bytes())
    assert r["pages"][0]["source"] == "rapidocr"
    blocks = _blocks(r)
    fields = {b["cells"][0]: b["cells"][1] for b in blocks if b["kind"] == "field"}
    assert fields["Invoice No"] == "INV-2027-0042"
    rows = [b["cells"] for b in blocks if b["kind"] == "table_row"]
    assert ["GST 18%", "Rs 629.82"] in rows


def test_photo(fixtures):
    r = recover_image((fixtures / "scan.jpg").read_bytes())
    text = " ".join(b["text"] for b in _blocks(r))
    assert "INV-2027-0042" in text and "4,128.82" in text


import shutil
import unicodedata

import pytest

from smartcloud.recover import ocr_page


def _cer(ref: str, hyp: str) -> float:
    ref = unicodedata.normalize("NFC", "".join(ref.split()))
    hyp = unicodedata.normalize("NFC", "".join(hyp.split()))
    d = list(range(len(hyp) + 1))
    for i, r in enumerate(ref, 1):
        prev, d[0] = d[0], i
        for j, h in enumerate(hyp, 1):
            prev, d[j] = d[j], min(d[j] + 1, d[j - 1] + 1, prev + (r != h))
    return d[-1] / max(len(ref), 1)


@pytest.mark.parametrize("code", ["tel", "hin"])
def test_indian_script_scan_picks_tesseract(fixtures, code):
    if not shutil.which("tesseract") or not (fixtures / f"scan_{code}.png").exists():
        pytest.skip("tesseract or Noto fonts not installed")
    from PIL import Image
    segments, engine = ocr_page(Image.open(fixtures / f"scan_{code}.png"))
    text = " ".join(s.text for s in segments)
    assert engine == f"tesseract:{code}+eng"
    assert _cer((fixtures / f"scan_{code}.txt").read_text("utf-8"), text) < 0.05
    assert "18,000" in text  # digits checked against RapidOCR
