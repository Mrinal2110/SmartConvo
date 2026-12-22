"""Lab reference for the phone's Redactor: replace values with placeholders, keep the map locally."""
import re
RULES = [
    ("ID", r"\b(?=[A-Za-z0-9/-]*\d)(?=[A-Za-z0-9/-]*[A-Za-z])[A-Za-z0-9/-]{4,}\b"),
    ("DATE", r"\b\d{1,2}[/-]\d{1,2}[/-]\d{2,4}\b|\b\d{1,2} (?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]* \d{4}\b|\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]* \d{1,2},? \d{4}\b|\b(?:19|20)\d{2}\b"),
    ("PERCENT", r"\b\d+(?:\.\d+)?\s?%"),
    ("AMOUNT", r"(?:₹|rs\.?|inr|\$|£|€)\s?\d[\d,]*(?:\.\d+)?|\b\d[\d,]*(?:\.\d+)?\s?(?:rupees|dollars|lakh|crore)\b|\b\d{1,3}(?:,\d{2,3})+(?:\.\d+)?\b|\b\d{4,}(?:\.\d+)?\b"),
    ("NUM", r"\b\d+(?:\.\d+)?\b"),
    ("NAME", r"(?<!^)(?<![.?!]\s)\b[A-Z][a-z]+(?:\s+[A-Z][a-z]+)*"),
]

def redact(q: str):
    mapping, counts = {}, {}
    for kind, rx in RULES:
        def sub(m):
            counts[kind] = counts.get(kind, 0) + 1
            ph = f"[{kind}_{counts[kind]}]"
            mapping[ph] = m.group(0)
            return ph
        q = re.sub(rx, sub, q, flags=re.I if kind not in ("NAME",) else 0)
    return q, mapping
