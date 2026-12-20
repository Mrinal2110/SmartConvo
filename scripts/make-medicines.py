#!/usr/bin/env python3
"""Builds engine/src/main/resources/knowledge/medicines.tsv.gz from the Indian Medicine Dataset (MIT, JuniorAlive,
github.com/junioralive/Indian-Medicine-Dataset): brand name (form word dropped) -> what it contains, for medicines
still on sale. Usage: python3 scripts/make-medicines.py <path to DATA/indian_medicine_data.csv>"""
import csv, gzip, os, re, sys
FORM = re.compile(r"\s+(tablets?|capsules?|syrup|oral suspension|suspension|injection|infusion|eye drops?|ear drops?|nasal drops?|drops?|cream|gel|ointment|lotion|spray|solution|sachet|powder|granules|respules|inhaler|rotacaps?|soft gelatin capsule|liquid|expectorant|mouthwash|shampoo|soap|kit|vial|pfs|dry syrup|paediatric drops|oral solution|oral gel)\b.*$", re.I)
def comp(c):
    c = c.strip()
    if not c: return ""
    m = re.match(r"(.+?)\s*\((.+?)\)\s*$", c)
    return f"{m.group(1).strip()} {m.group(2).strip()}" if m else c
seen = {}
for r in csv.DictReader(open(sys.argv[1], encoding="utf-8")):
    if r["Is_discontinued"].strip().upper() != "FALSE": continue
    brand = FORM.sub("", r["name"]).strip()
    brand = re.sub(r"\s+", " ", brand)
    if len(brand) < 3: continue
    parts = [p for p in (comp(r["short_composition1"]), comp(r["short_composition2"])) if p]
    if not parts: continue
    seen.setdefault(brand.lower(), (brand, " + ".join(parts)))
out = os.path.join(os.path.dirname(__file__), "..", "engine", "src", "main", "resources", "knowledge", "medicines.tsv.gz")
with gzip.open(out, "wt", encoding="utf-8") as f:
    f.write("# brand\tcontains. From the Indian Medicine Dataset (MIT, Copyright (c) 2024 JuniorAlive); see medicines-NOTICE.txt.\n")
    for _, (b, c) in sorted(seen.items()): f.write(f"{b}\t{c}\n")
print(len(seen), "brands,", os.path.getsize(out), "bytes")
