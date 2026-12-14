#!/usr/bin/env python3
"""Reader scorer: how closely DoRe's own reading of each document agrees with Docling and OpenDataLoader.

There is no hand-made ground truth for our look-alike documents, so this measures agreement, not
correctness. Where both reference readers agree with each other and DoRe disagrees with both, DoRe's
reader is probably wrong; those spots are listed for a person to check.

Inputs (any reference may be missing):
  --dore DIR      <name>.dore.json from DoreDocTest (-Psmartconvo.doreOut=DIR)
  --odl DIR       <name>.json from `opendataloader-pdf -f json --table-method cluster`
  --docling DIR   <name>.json from DoclingDocument.export_to_dict()
  --out FILE      Markdown report (also printed)

Scores, each 0..1:
  text    words DoRe and the reference share (F1 over word counts): missing or extra text
  order   how much of the reference's word sequence DoRe reads in the same order
  heads   headings found by both (F1, fuzzy text match)
  cells   table cell texts found by both (F1 over cell texts), only where the reference found a table
  items   list items found by both (F1, fuzzy text match), only where the reference found a list
Standard library only.
"""

import argparse
import difflib
import json
import re
import sys
from collections import Counter
from pathlib import Path


def norm(text: str) -> str:
    return " ".join(re.findall(r"[^\W_]+", text.lower()))


def words(text: str) -> list[str]:
    return re.findall(r"[^\W_]+", text.lower())


class Reading:
    """What one reader saw: running text in reading order, headings, table cells, list items."""

    def __init__(self):
        self.sequence: list[str] = []
        self.headings: list[str] = []
        self.cells: list[str] = []
        self.items: list[str] = []
        self.tables = 0

    def add(self, kind: str, text: str):
        if not text or not text.strip():
            return
        self.sequence.append(text)
        if kind == "heading":
            self.headings.append(text)
        elif kind == "cell":
            self.cells.append(text)
        elif kind == "item":
            self.items.append(text)


# ---------------------------------------------------------------- readers

def read_dore(path: Path) -> Reading:
    d = json.loads(path.read_text())
    r = Reading()
    tables = set()
    for b in d["blocks"]:
        t = b["type"]
        if t == "furniture":
            continue
        kind = {"heading": "heading", "table_cell": "cell", "list_item": "item"}.get(t, "text")
        if t == "table_cell":
            tables.add(b.get("table"))
        r.add(kind, b["text"])
    r.tables = len(tables)
    return r


def read_odl(path: Path) -> Reading:
    d = json.loads(path.read_text())
    r = Reading()

    def walk(node):
        for k in node.get("kids") or []:
            item(k)

    def item(k):
        t = k.get("type")
        if t in ("header", "footer"):
            return
        if t == "table":
            r.tables += 1
            for row in k.get("rows") or []:
                for cell in row.get("cells") or []:
                    text = " ".join(collect(cell))
                    r.add("cell", text)
            return
        if t == "list":
            for li in k.get("list items") or []:
                r.add("item", li.get("content") or "")
                walk(li)
            return
        content = k.get("content")
        if isinstance(content, str):
            r.add("heading" if t == "heading" else "text", content)
        walk(k)

    def collect(node) -> list[str]:
        out = []
        for k in node.get("kids") or []:
            if isinstance(k.get("content"), str):
                out.append(k["content"])
            out += collect(k)
        return out

    walk(d)
    return r


def read_docling(path: Path) -> Reading:
    d = json.loads(path.read_text())
    r = Reading()
    by_ref = {}
    for key in ("texts", "tables", "groups", "pictures", "key_value_items", "form_items"):
        for i, it in enumerate(d.get(key) or []):
            by_ref[f"#/{key}/{i}"] = it

    def visit(ref: str):
        it = by_ref.get(ref)
        if it is None:
            return
        label = it.get("label", "")
        if ref.startswith("#/tables/"):
            r.tables += 1
            cells = sorted((it.get("data") or {}).get("table_cells") or [], key=lambda c: (c.get("start_row_offset_idx", 0), c.get("start_col_offset_idx", 0)))
            for c in cells:
                r.add("cell", c.get("text", ""))
            return
        if label in ("page_header", "page_footer"):
            return
        text = it.get("text")
        if isinstance(text, str):
            kind = "heading" if label in ("title", "section_header") else "item" if label == "list_item" else "text"
            r.add(kind, text)
        for child in it.get("children") or []:
            visit(child.get("$ref", ""))

    for child in (d.get("body") or {}).get("children") or []:
        visit(child.get("$ref", ""))
    return r


# ---------------------------------------------------------------- scores

def f1(a: Counter, b: Counter) -> float | None:
    if not a and not b:
        return None
    common = sum((a & b).values())
    if common == 0:
        return 0.0
    p, rc = common / sum(a.values()), common / sum(b.values())
    return 2 * p * rc / (p + rc)


def fuzzy_f1(ours: list[str], ref: list[str]) -> tuple[float | None, list[str], list[str]]:
    """F1 where two texts match when nearly the same; also the unmatched texts on each side."""
    if not ours and not ref:
        return None, [], []
    a = [norm(x) for x in ours]
    left = [norm(x) for x in ref]
    matched = 0
    missed_ours = []
    for i, x in enumerate(a):
        best = max(range(len(left)), key=lambda j: difflib.SequenceMatcher(None, x, left[j]).ratio(), default=None)
        if best is not None and difflib.SequenceMatcher(None, x, left[best]).ratio() >= 0.8:
            matched += 1
            left.pop(best)
        else:
            missed_ours.append(ours[i])
    if matched == 0:
        return 0.0, missed_ours, left
    p, rc = matched / len(a), matched / len(ref)
    return 2 * p * rc / (p + rc), missed_ours, left


def order(ours: Reading, ref: Reading) -> float | None:
    a = [w for t in ours.sequence for w in words(t)]
    b = [w for t in ref.sequence for w in words(t)]
    if not a or not b:
        return None
    sm = difflib.SequenceMatcher(None, a, b, autojunk=False)
    return sum(m.size for m in sm.get_matching_blocks()) / len(b)


def compare(ours: Reading, ref: Reading) -> dict:
    heads, extra_h, missing_h = fuzzy_f1(ours.headings, ref.headings)
    items = fuzzy_f1(ours.items, ref.items)[0] if ref.items else None
    cells = f1(Counter(norm(c) for c in ours.cells), Counter(norm(c) for c in ref.cells)) if ref.cells else None
    return {
        "text": f1(Counter(w for t in ours.sequence for w in words(t)), Counter(w for t in ref.sequence for w in words(t))),
        "order": order(ours, ref),
        "heads": heads,
        "cells": cells,
        "items": items,
        "tables": (ours.tables, ref.tables),
        "missing_heads": missing_h,
        "extra_heads": extra_h,
    }


def fmt(v) -> str:
    return "–" if v is None else f"{v:.2f}"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dore", required=True, type=Path)
    ap.add_argument("--odl", type=Path)
    ap.add_argument("--docling", type=Path)
    ap.add_argument("--out", type=Path)
    a = ap.parse_args()
    refs = {name: (d, reader) for name, d, reader in (("OpenDataLoader", a.odl, read_odl), ("Docling", a.docling, read_docling)) if d}
    lines = ["# Reader agreement: DoRe vs reference readers", "",
             "Agreement, not correctness: no hand-made ground truth. 1.00 = same as the reference. "
             "Tables column = tables DoRe found / tables the reference found.", ""]
    totals: dict[str, dict[str, list[float]]] = {}
    notes = []
    for dore_file in sorted(a.dore.glob("*.dore.json")):
        stem = dore_file.name[: -len(".dore.json")]
        ours = read_dore(dore_file)
        for ref_name, (ref_dir, reader) in refs.items():
            ref_file = ref_dir / f"{stem}.json"
            if not ref_file.exists():
                continue
            c = compare(ours, reader(ref_file))
            totals.setdefault(ref_name, {})
            for k in ("text", "order", "heads", "cells", "items"):
                if c[k] is not None:
                    totals[ref_name].setdefault(k, []).append(c[k])
            c["doc"] = stem
            totals[ref_name].setdefault("_rows", []).append(c)
    for ref_name, t in totals.items():
        lines += [f"## Against {ref_name}", "", "| Document | text | order | headings | table cells | list items | tables |", "|---|---|---|---|---|---|---|"]
        for c in t["_rows"]:
            lines.append(f"| {c['doc']} | {fmt(c['text'])} | {fmt(c['order'])} | {fmt(c['heads'])} | {fmt(c['cells'])} | {fmt(c['items'])} | {c['tables'][0]}/{c['tables'][1]} |")
        avg = {k: (sum(v) / len(v) if v else None) for k, v in t.items() if not k.startswith("_")}
        lines.append(f"| **Average** | {fmt(avg.get('text'))} | {fmt(avg.get('order'))} | {fmt(avg.get('heads'))} | {fmt(avg.get('cells'))} | {fmt(avg.get('items'))} | |")
        lines.append("")
    # Headings both references have and DoRe lacks: the likeliest real misses.
    if len(totals) == 2:
        rows = {name: {c["doc"]: c for c in t["_rows"]} for name, t in totals.items()}
        names = list(rows)
        for doc in sorted(set(rows[names[0]]) & set(rows[names[1]])):
            m0 = {norm(h) for h in rows[names[0]][doc]["missing_heads"]}
            m1 = {norm(h) for h in rows[names[1]][doc]["missing_heads"]}
            both = [h for h in rows[names[0]][doc]["missing_heads"] if norm(h) in m1 and norm(h) in m0]
            if both:
                notes.append(f"- {doc}: headings both references found and DoRe did not: " + "; ".join(f'"{h[:60]}"' for h in both[:6]))
    if notes:
        lines += ["## To check", ""] + notes + [""]
    report = "\n".join(lines)
    if a.out:
        a.out.write_text(report)
    print(report)
    return 0


if __name__ == "__main__":
    sys.exit(main())
