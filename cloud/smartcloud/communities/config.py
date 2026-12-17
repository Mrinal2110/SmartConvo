"""Settings staff can change from DoRe Console without a deploy: moderation thresholds and pause switches.

Stored in Firestore config/moderation and config/switches, written only by the admin API. Every instance
reads them at most once a minute; a missing document or field means the default below, so a fresh
project behaves exactly as the constants in api.py used to.
"""

import threading
import time

TTL_SECONDS = 60

DEFAULTS = {
    "moderation": {
        "auto_hide_reports": 5,      # distinct reporters before an item is hidden for review
        "new_account_days": 30,      # accounts younger than this get the lower daily limits
        "strict_after_strikes": 2,   # upheld reports before an account gets the lower limits again
        "limits_new": {"community": 1, "publication": 5, "note": 10, "report": 10},
        "limits_old": {"community": 3, "publication": 30, "note": 30, "report": 30},
    },
    "switches": {
        "usage_paused": False,       # analytics intake: accept and drop
        "publishing_paused": False,  # no new communities or publications
    },
}

# Allowed ranges, checked by the admin API before anything is written.
BOUNDS = {
    "auto_hide_reports": (2, 100),
    "new_account_days": (0, 365),
    "strict_after_strikes": (1, 50),
    "limit": (0, 1000),
}

_lock = threading.Lock()
_cache: dict[str, tuple[float, dict]] = {}


def _merge(default: dict, stored: dict) -> dict:
    out = {}
    for k, v in default.items():
        s = stored.get(k)
        if isinstance(v, dict):
            out[k] = _merge(v, s if isinstance(s, dict) else {})
        elif isinstance(v, bool):
            out[k] = s if isinstance(s, bool) else v
        elif isinstance(v, int):
            out[k] = s if isinstance(s, int) and not isinstance(s, bool) else v
        else:
            out[k] = v
    return out


def get(name: str, db=None) -> dict:
    """The merged settings document (defaults filled in), cached for TTL_SECONDS."""
    now = time.monotonic()
    with _lock:
        hit = _cache.get(name)
        if hit and now - hit[0] < TTL_SECONDS:
            return hit[1]
    stored = {}
    try:
        if db is None:
            from . import backend
            db = backend.get().db
        snap = db.collection("config").document(name).get()
        stored = (snap.to_dict() or {}) if snap.exists else {}
    except Exception:  # Firestore trouble: fall back to the defaults rather than fail the call
        stored = {}
    value = _merge(DEFAULTS[name], stored)
    with _lock:
        _cache[name] = (now, value)
    return value


def invalidate() -> None:
    with _lock:
        _cache.clear()


def validate(name: str, value: dict) -> dict:
    """A complete, checked settings document, or ValueError naming the first bad field."""
    if name not in DEFAULTS:
        raise ValueError("unknown settings")
    merged = _merge(DEFAULTS[name], value)
    if name == "moderation":
        for key in ("auto_hide_reports", "new_account_days", "strict_after_strikes"):
            lo, hi = BOUNDS[key]
            if not lo <= merged[key] <= hi:
                raise ValueError(f"{key} must be between {lo} and {hi}")
        lo, hi = BOUNDS["limit"]
        for group in ("limits_new", "limits_old"):
            for kind, n in merged[group].items():
                if not lo <= n <= hi:
                    raise ValueError(f"{group}.{kind} must be between {lo} and {hi}")
    return merged
