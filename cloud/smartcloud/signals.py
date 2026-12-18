"""Learning signals: what failed on phones and which strategy fixed it. Scrubbed, no document text,
deleted automatically after RETENTION_DAYS.

Two stores with the same methods: SQLite (local runs, a small VM) and Firestore (Cloud Run, where the
disk is not kept). Firestore deletes old records itself through a TTL policy on `expire_at`.
"""

import json
import os
import sqlite3
import time
from dataclasses import asdict, dataclass

from .privacy import scrub

# One year: India's DPDP Rules 2025, rule 8(3), keep processing logs at least a year, then erase.
RETENTION_DAYS = int(os.environ.get("SC_SIGNAL_DAYS", "365"))
KINDS = {"miss", "recovered", "verify_fail", "user_flag", "user_ok"}
DOC_KINDS = {"lease", "invoice", "statement", "textbook", "manual", "policy", "form", "letter", "other"}


@dataclass
class Signal:
    install: str      # random id made by the app for this purpose only, not a device or account id
    kind: str
    question: str     # already scrubbed
    strategy: str
    doc_kind: str
    lang: str
    app_version: int
    at: float
    intent: str = ""          # the phone's question type, e.g. "amount", "date", "definition"
    confidence: float = -1.0  # the phone's own score for the answer it gave (0..1), -1 = not sent

    @staticmethod
    def from_request(data: dict) -> "Signal":
        kind = str(data.get("kind", ""))
        if kind not in KINDS:
            raise ValueError("unknown kind")
        install = str(data.get("install", ""))
        if not (8 <= len(install) <= 64) or not install.replace("-", "").isalnum():
            raise ValueError("bad install id")
        question = scrub(str(data.get("question", "")))
        if question is None:
            raise ValueError("question too long or empty")
        strategy = str(data.get("strategy", ""))[:80]
        doc_kind = str(data.get("doc_kind", "other"))
        intent = str(data.get("intent", ""))[:30]
        if intent and not intent.replace("_", "").isalnum():
            raise ValueError("bad intent")
        confidence = float(data.get("confidence", -1.0))
        if confidence != -1.0 and not 0.0 <= confidence <= 1.0:
            raise ValueError("confidence must be 0..1")
        return Signal(install, kind, question, strategy, doc_kind if doc_kind in DOC_KINDS else "other",
                      str(data.get("lang", "en"))[:8], int(data.get("app_version", 0)), time.time(),
                      intent, confidence)


class SqliteStore:
    def __init__(self, path: str):
        self.db = sqlite3.connect(path, check_same_thread=False)
        self.db.execute("CREATE TABLE IF NOT EXISTS signals (at REAL, body TEXT)")
        self.db.execute("CREATE INDEX IF NOT EXISTS signals_at ON signals(at)")

    def add(self, s: Signal) -> None:
        self.db.execute("INSERT INTO signals VALUES (?, ?)", (s.at, json.dumps(asdict(s))))
        self.db.commit()

    def recent(self, days: int = RETENTION_DAYS) -> list[Signal]:
        since = time.time() - days * 86400
        rows = self.db.execute("SELECT body FROM signals WHERE at >= ? ORDER BY at", (since,))
        return [Signal(**json.loads(r[0])) for r in rows]

    def purge(self) -> int:
        cur = self.db.execute("DELETE FROM signals WHERE at < ?", (time.time() - RETENTION_DAYS * 86400,))
        self.db.commit()
        return cur.rowcount


class FirestoreStore:
    """Needs google-cloud-firestore and a TTL policy on signals.expire_at (see cloud/README.md)."""

    def __init__(self, client=None, collection: str = "signals"):
        if client is None:
            from google.cloud import firestore
            client = firestore.Client(database=os.environ.get("SC_FIRESTORE_DB", "(default)"))
        self.col = client.collection(collection)

    def add(self, s: Signal) -> None:
        from datetime import datetime, timezone
        body = asdict(s)
        body["expire_at"] = datetime.fromtimestamp(s.at + RETENTION_DAYS * 86400, tz=timezone.utc)
        self.col.add(body)

    def recent(self, days: int = RETENTION_DAYS) -> list[Signal]:
        since = time.time() - days * 86400
        out = []
        for doc in self.col.where("at", ">=", since).stream():
            body = doc.to_dict()
            body.pop("expire_at", None)
            out.append(Signal(**body))
        return out

    def purge(self) -> int:
        return 0  # Firestore's TTL policy deletes expired records


def open_store():
    backend = os.environ.get("SC_SIGNAL_STORE", "sqlite")
    if backend == "firestore":
        return FirestoreStore()
    return SqliteStore(os.environ.get("SC_SIGNAL_DB", "/tmp/smartconvo-signals.db"))
