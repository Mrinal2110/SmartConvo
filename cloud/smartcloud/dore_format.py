"""Recovery results in the DoRe Document format (version 1), the one shape the phone stores every upload in.

The phone reads this with DoreJson.decode (engine/doc/DoreJson.kt): blocks in reading order with their
type, text, page, box (points, origin top left), heading level, table place, label/value span, origin
"cloud" and confidence. The phone works out lists, the outline and whole tables itself, so they are not
sent. Keep field names in step with DoreJson.kt.
"""

FORMAT_VERSION = 1


def to_dore(result: dict, name: str = "Document") -> dict:
    blocks: list[dict] = []
    table_ids: dict[str, int] = {}
    for page in result["pages"]:
        n = page["page"]
        rows_seen: dict[str, int] = {}
        for b in page["blocks"]:
            base = {"page": n, "box": b["bbox"], "origin": "cloud"}
            if b.get("conf") is not None:
                base["confidence"] = max(0.0, min(1.0, b["conf"]))
            kind = b["kind"]
            if kind == "table_row" and b.get("cells"):
                tid = b.get("table")
                if tid is None:
                    # A lone row with cells: its cells side by side as one line of text.
                    blocks.append({**base, "type": "paragraph", "text": " | ".join(b["cells"])})
                    continue
                t = table_ids.setdefault(tid, len(table_ids))
                row = rows_seen.get(tid, -1) + 1
                rows_seen[tid] = row
                header = b.get("header")
                is_header_row = row == 0 and header is None and _has_header(page["blocks"], tid)
                for col, cell in enumerate(b["cells"]):
                    if not cell.strip():
                        continue
                    cb = {**base, "type": "table_cell", "text": cell, "table": t, "row": row, "col": col}
                    if is_header_row:
                        cb["role"] = "HEADER"
                        cb["header"] = cell
                    elif header and col < len(header) and header[col].strip():
                        cb["header"] = header[col]
                    blocks.append(cb)
            elif kind == "field" and b.get("cells") and len(b["cells"]) == 2:
                label, value = b["cells"]
                text = f"{label}: {value}"
                blocks.append({**base, "type": "field", "text": text,
                               "fields": [{"label": label, "start": len(text) - len(value), "end": len(text)}]})
            elif kind == "heading":
                hb = {**base, "type": "heading", "text": b["text"]}
                if b.get("level"):
                    hb["level"] = b["level"]
                blocks.append(hb)
            else:
                blocks.append({**base, "type": "paragraph", "text": b["text"]})
    for i, b in enumerate(blocks):
        b["id"] = i
    pages = [{"page": p["page"], "source": "skipped" if p["source"] == "empty" else "cloud"} for p in result["pages"]]
    return {
        "dore": FORMAT_VERSION,
        "name": name,
        "format": "PDF",
        "page_count": result["page_count"],
        "pages": pages,
        "notes": {"skipped_pages": result.get("unreadable_pages", []), "uncertain_order_pages": [], "warnings": []},
        "blocks": blocks,
    }


def _has_header(page_blocks: list[dict], tid: str) -> bool:
    """A table has a header row when its later rows carry header cells."""
    return any(b.get("table") == tid and b.get("header") for b in page_blocks)
