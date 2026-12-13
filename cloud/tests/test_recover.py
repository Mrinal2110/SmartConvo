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
    assert r["pages"][0]["source"] == "ocr"
    blocks = _blocks(r)
    fields = {b["cells"][0]: b["cells"][1] for b in blocks if b["kind"] == "field"}
    assert fields["Invoice No"] == "INV-2027-0042"
    rows = [b["cells"] for b in blocks if b["kind"] == "table_row"]
    assert ["GST 18%", "Rs 629.82"] in rows


def test_photo(fixtures):
    r = recover_image((fixtures / "scan.jpg").read_bytes())
    text = " ".join(b["text"] for b in _blocks(r))
    assert "INV-2027-0042" in text and "4,128.82" in text
