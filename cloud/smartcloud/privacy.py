"""Scrubbing for anything kept for shared learning. Only the shape of a question is kept, never a
person's details: numbers, IDs, emails, phone numbers, links and capitalised names are replaced."""

import re

_EMAIL = re.compile(r"\b[\w.+-]+@[\w-]+\.[\w.-]+\b")
_URL = re.compile(r"\bhttps?://\S+|\bwww\.\S+", re.IGNORECASE)
_PHONE = re.compile(r"(?:\+?\d[\d\s-]{7,}\d)")
_ID = re.compile(r"\b(?=[A-Za-z0-9/-]*\d)(?=[A-Za-z0-9/-]*[A-Za-z])[A-Za-z0-9/-]{4,}\b")  # INV-2027-42, ABCDE1234F
_NUMBER = re.compile(r"\d+(?:[.,]\d+)*")
_NAME = re.compile(r"(?<![.?!]\s)(?<!^)\b[A-Z][a-z]+(?:\s+[A-Z][a-z]+)*")
MAX_WORDS = 20


def scrub(text: str) -> str | None:
    """A safe-to-share version of a question, or None when too little would be left to be useful."""
    text = " ".join(text.split())[:300]
    text = _EMAIL.sub("<email>", text)
    text = _URL.sub("<link>", text)
    text = _ID.sub("<id>", text)
    text = _PHONE.sub("<phone>", text)
    text = _NUMBER.sub("<n>", text)
    text = _NAME.sub("<name>", text)
    words = text.lower().split()
    if not words or len(words) > MAX_WORDS:
        return None
    return " ".join(words)
