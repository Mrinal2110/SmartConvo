"""Opt-in usage analytics for every DoRe app (Android, iOS, Windows), one contract: design/analytics.json.

The apps send fixed event names only, and only after the person turns "Share usage stats" on. Each event
is kept for SC_USAGE_DAYS (Firestore TTL on expire_at), counted per day and platform in usage_daily, and
the account's users/{uid}.usage.{platform} keeps first and last seen. Windows has no Firebase Analytics
SDK, so its events are forwarded to GA4 through the Measurement Protocol when the secret is configured.
"""
import logging
import os
import time
from datetime import datetime, timedelta, timezone

import httpx
from fastapi import Depends, HTTPException
from pydantic import BaseModel, Field

from . import backend, config
from .api import Caller, _counter_ref, _fs, _now, caller, moderator, router

log = logging.getLogger("dore.usage")

# Same list, same order as design/analytics.json and the Android Event enum (checked by tests/test_usage.py).
EVENTS = (
    "beta_open", "beta_opt_in", "import_success", "reading_open", "source_open",
    "question_answered", "question_calculated", "question_clarification", "question_missing",
    "question_unsupported", "question_conflicting", "community_open", "community_follow",
    "community_create", "publication_open", "publication_publish", "note_sent", "note_replied",
    "listen_start", "listen_finish", "read_along_start", "bookmark_add", "find_in_file", "sleep_timer_set",
    "voice_chosen", "pronunciations_saved", "spotlight_answer", "source_changed", "import_failed",
)
# The only extra details an event may carry: fixed keys with fixed values (same as design/analytics.json "props").
# My Space file facts (Bru, 18 Dec): what kinds of files people bring and how they read, never names or text.
_FORMATS = ("pdf", "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub", "rtf", "doc", "xls", "ppt", "txt", "csv",
            "pasted", "other")
PROPS = {
    "import_success": {"format": _FORMATS, "pages": ("none", "1", "2-5", "6-20", "21-100", "101+"),
                       "scan": ("none", "some", "all")},
    "import_failed": {"format": _FORMATS,
                      "reason": ("unsupported", "too_large", "protected", "corrupt", "unread_scan", "limit", "other")},
}
# How an answer was reached, for the learning loop (Bru, 18 Dec): engine step, recovery, sureness, checks.
STEPS = ("age", "calculator", "claim", "doc", "exact", "expiry", "explain", "field_or_prose", "folder", "folder_hops",
         "follow_up", "holder", "label_intent", "library", "per_period", "percent", "plan", "range", "spec",
         "statement_field", "structure", "summary", "table", "table_engine", "tax_bill", "tenure", "timeline",
         "which_entity", "two_part", "small_talk", "none", "other")
_ANSWER = {"step": STEPS, "recovered": ("yes", "no"), "confidence": ("sure", "unsure", "none"),
           "check": ("passed", "failed", "none")}
for _q in ("question_answered", "question_calculated", "question_clarification", "question_missing",
           "question_unsupported", "question_conflicting"):
    PROPS[_q] = _ANSWER
PLATFORMS = ("android", "ios", "windows")
# One year: India's DPDP Rules 2025, rule 8(3), keep processing logs at least a year, then erase.
RETENTION_DAYS = int(os.environ.get("SC_USAGE_DAYS", "365"))
CALLS_PER_DAY = 300          # per account; clients batch, so a normal day is a few dozen
MAX_EVENTS = 50
CLOCK_SKEW = 300             # seconds an event may claim to be in the future
MAX_AGE = 7 * 86400          # older queued events are stamped "now" rather than trusted

# GA4 Measurement Protocol, for platforms without the Firebase Analytics SDK.
GA4_ID = os.environ.get("SC_GA4_MEASUREMENT_ID", "")
GA4_SECRET = os.environ.get("SC_GA4_API_SECRET", "")
GA4_PLATFORMS = {p for p in os.environ.get("SC_GA4_FORWARD_PLATFORMS", "windows").split(",") if p}
GA4_URL = "https://www.google-analytics.com/mp/collect"


class UsageEventIn(BaseModel):
    name: str = Field(max_length=40)
    at: float = 0.0
    props: dict[str, str] | None = Field(default=None, max_length=4)


def bad_props(name: str, props: dict[str, str] | None) -> str | None:
    """Why an event's props are refused, or None when every key and value is one the contract lists."""
    if not props:
        return None
    allowed = PROPS.get(name, {})
    for k, v in props.items():
        if k not in allowed:
            return f"{name} has no prop {k}"
        if v not in allowed[k]:
            return f"{name}.{k} can't be {v}"
    return None


class UsageIn(BaseModel):
    install: str = Field(min_length=8, max_length=64, pattern=r"^[A-Za-z0-9-]+$")
    platform: str = Field(max_length=10)
    app_version: str = Field(default="", max_length=20)
    events: list[UsageEventIn] = Field(min_length=1, max_length=MAX_EVENTS)


def _stamp(at: float, now: float) -> float:
    return at if now - MAX_AGE <= at <= now + CLOCK_SKEW else now


def forward_ga4(install: str, platform: str, app_version: str, events: list[tuple[str, float]], post=None) -> bool:
    """Best effort: a failure here never fails the call, the event is already stored."""
    if not (GA4_ID and GA4_SECRET) or platform not in GA4_PLATFORMS:
        return False
    post = post or httpx.post
    ok = True
    for i in range(0, len(events), 25):  # Measurement Protocol takes at most 25 events per request
        body = {"client_id": install, "non_personalized_ads": True,
                "user_properties": {"platform": {"value": platform}, "app_version": {"value": app_version}},
                "events": [{"name": n, "params": {"engagement_time_msec": 1}, "timestamp_micros": int(at * 1e6)}
                           for n, at in events[i:i + 25]]}
        try:
            r = post(GA4_URL, params={"measurement_id": GA4_ID, "api_secret": GA4_SECRET}, json=body, timeout=3.0)
            ok = ok and r.status_code < 300
        except Exception as e:  # network trouble: keep the request fast
            log.warning("ga4 forward failed: %s", e)
            ok = False
    return ok


@router.post("/me/usage", status_code=202)
def usage(body: UsageIn, c: Caller = Depends(caller)) -> dict:
    """Stores a batch of opt-in usage events from one app install."""
    if body.platform not in PLATFORMS:
        raise HTTPException(422, "unknown platform")
    unknown = sorted({e.name for e in body.events if e.name not in EVENTS})
    if unknown:
        raise HTTPException(422, f"unknown event: {', '.join(unknown)}")
    wrong = next((w for w in (bad_props(e.name, e.props) for e in body.events) if w), None)
    if wrong:
        raise HTTPException(422, f"unknown prop: {wrong}")
    if config.get("switches")["usage_paused"]:  # paused from DoRe Console: accept and drop, apps stay quiet
        return {"accepted": 0, "paused": True}
    db, fs = backend.get().db, _fs()
    now = time.time()
    events = [(e.name, _stamp(e.at, now)) for e in body.events]
    props = [dict(e.props or {}) for e in body.events]

    counter = _counter_ref(db, c.uid, "usage")
    snap = counter.get()
    if snap.exists and (snap.to_dict() or {}).get("n", 0) >= CALLS_PER_DAY:
        raise HTTPException(429, "daily limit reached, try again tomorrow")
    counter.set({"n": fs.Increment(1), "expire_at": _now() + timedelta(days=2)}, merge=True)

    expire = _now() + timedelta(days=RETENTION_DAYS)
    batch = db.batch()
    for (name, at), extra in zip(events, props):
        when = datetime.fromtimestamp(at, timezone.utc)
        batch.set(db.collection("usage").document(), {
            "uid": c.uid, "install": body.install, "platform": body.platform, "app_version": body.app_version,
            "name": name, "at": when, "day": f"{when:%Y%m%d}", "expire_at": expire, **({"props": extra} if extra else {})})
    per_day: dict[str, dict[str, int]] = {}
    for (name, at), extra in zip(events, props):
        day = f"{datetime.fromtimestamp(at, timezone.utc):%Y%m%d}"
        per_day.setdefault(day, {})
        # "import_success" plus one counter per detail, e.g. "import_success__format__pdf", for the Console's breakdown.
        for key in [name] + [f"{name}__{k}__{v.replace('-', '_').replace('+', 'plus')}" for k, v in sorted(extra.items())]:
            per_day[day][key] = per_day[day].get(key, 0) + 1
    for day, counts in per_day.items():
        batch.set(db.collection("usage_daily").document(f"{day}_{body.platform}"),
                  {"day": day, "platform": body.platform, **{k: fs.Increment(v) for k, v in counts.items()}},
                  merge=True)
    user = db.collection("users").document(c.uid)
    seen = ((user.get().to_dict() or {}).get("usage") or {}).get(body.platform) or {}
    batch.set(user, {"usage": {body.platform: {
        "app_version": body.app_version, "first_seen": seen.get("first_seen") or _now(), "last_seen": _now()}}},
        merge=True)
    batch.commit()

    learn_from(body.install, events, props)
    forward_ga4(body.install, body.platform, body.app_version, events)
    return {"accepted": len(events)}


def signal_of(install: str, name: str, at: float, props: dict[str, str]):
    """The learning loop's record for one answer event, or None when it teaches nothing: a miss, a check that
    failed, or an answer the recovery step rescued. Only the fixed words above, never a question."""
    from ..signals import Signal
    if not name.startswith("question_") or "step" not in props:
        return None
    recovered = props.get("recovered") == "yes"
    if name in ("question_answered", "question_calculated"):
        kind = "verify_fail" if props.get("check") == "failed" else "recovered" if recovered else None
    elif name == "question_missing":
        kind = "miss"
    else:
        kind = None
    if kind is None:
        return None
    step = props["step"]
    return Signal(install=install, kind=kind, question="", strategy=("recovered:" if recovered else "") + step,
                  doc_kind="other", lang="en", app_version=0, at=at, intent=step,
                  confidence={"sure": 0.9, "unsure": 0.5}.get(props.get("confidence", ""), -1.0))


def learn_from(install: str, events: list[tuple[str, float]], props: list[dict[str, str]]) -> int:
    """Best effort: answer events also feed the signal store River learns from (same retention, same switch)."""
    n = 0
    try:
        from ..app import store
        for (name, at), extra in zip(events, props):
            s = signal_of(install, name, at, extra)
            if s is not None:
                store().add(s)
                n += 1
    except Exception as e:  # never fail the usage call because of the learning store
        log.warning("learning store failed: %s", e)
    return n


@router.get("/usage/summary")
def usage_summary(days: int = 7, c: Caller = Depends(moderator)) -> dict:
    """Moderators: event counts per day and platform, newest first, from usage_daily."""
    days = max(1, min(days, 90))
    db = backend.get().db
    today = _now()
    out = []
    for d in range(days):
        day = f"{today - timedelta(days=d):%Y%m%d}"
        for p in PLATFORMS:
            snap = db.collection("usage_daily").document(f"{day}_{p}").get()
            if snap.exists:
                counts = {k: v for k, v in snap.to_dict().items() if k in EVENTS}
                out.append({"day": day, "platform": p, "events": counts, "total": sum(counts.values())})
    return {"days": out}
