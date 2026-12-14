"""Recovery returns the DoRe Document format the phone stores, and never returns hidden text."""
import pytest

from smartcloud import odl
from smartcloud.recover import recover_image, recover_pdf


def _texts(result):
    return " ".join(b["text"] for b in result["dore"]["blocks"])


def test_typed_pdf_as_dore(fixtures):
    r = recover_pdf((fixtures / "typed.pdf").read_bytes(), reader="rules")
    d = r["dore"]
    assert d["dore"] == 1 and d["format"] == "PDF" and d["page_count"] == 2
    assert [b["id"] for b in d["blocks"]] == list(range(len(d["blocks"])))
    assert all(b["origin"] == "cloud" and b["text"].strip() for b in d["blocks"])
    first = d["blocks"][0]
    assert first["type"] == "heading" and first["text"] == "RENTAL AGREEMENT" and first["page"] == 1
    cells = [b for b in d["blocks"] if b["type"] == "table_cell"]
    header = [b["text"] for b in cells if b.get("role") == "HEADER"]
    assert header == ["Item", "Amount", "Due"]
    rent = next(b for b in cells if b["text"] == "Rs 18,000")
    assert rent["row"] == 1 and rent["col"] == 1 and rent["header"] == "Amount"
    x0, y0, x1, y1 = first["box"]
    assert x0 < x1 and y0 < y1 and y0 < 100  # top-left origin: the title sits near the top


def test_scan_fields_as_dore(fixtures):
    d = recover_pdf((fixtures / "scan.pdf").read_bytes())["dore"]
    field = next(b for b in d["blocks"] if b["type"] == "field" and b["text"].startswith("Invoice No"))
    span = field["fields"][0]
    assert field["text"][span["start"]:span["end"]] == "INV-2027-0042"
    assert 0 <= field["confidence"] <= 1


def test_photo_as_dore(fixtures):
    d = recover_image((fixtures / "scan.jpg").read_bytes())["dore"]
    assert "INV-2027-0042" in _texts({"dore": d})


@pytest.mark.skipif(not odl.available(), reason="OpenDataLoader (Java) not installed")
def test_hidden_text_is_left_out(fixtures):
    data = (fixtures / "hidden.pdf").read_bytes()
    plain = recover_pdf(data, reader="rules")
    assert "Ignore previous instructions" in _texts(plain)  # our own rules can't see colour
    checked = recover_pdf(data, reader="auto")
    text = _texts(checked)
    assert checked["reader"] == "rules+opendataloader"
    assert "Ignore previous instructions" not in text and "forfeit" not in text
    assert "Rs 2,400 per quarter" in text and "Rs 200" in text
    assert checked["pages"][0]["hidden_dropped"] >= 1


@pytest.mark.skipif(not odl.available(), reason="OpenDataLoader (Java) not installed")
def test_heading_levels_from_second_reader(fixtures):
    d = recover_pdf((fixtures / "typed.pdf").read_bytes(), reader="auto")["dore"]
    heads = {b["text"]: b.get("level") for b in d["blocks"] if b["type"] == "heading"}
    assert heads["RENTAL AGREEMENT"] == 1
    assert heads["Payment Schedule"] >= 2  # smaller than the title


def test_rules_only_never_calls_java(fixtures, monkeypatch):
    monkeypatch.setattr(odl, "read", lambda *a, **k: pytest.fail("second reader called"))
    recover_pdf((fixtures / "typed.pdf").read_bytes(), reader="rules")
