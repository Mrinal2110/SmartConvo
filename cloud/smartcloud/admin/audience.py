"""Who uses dore, for the console's Audience panel: accounts, questions per person, countries, time in app.

Accounts come from Firebase Auth (everyone who signed in). Questions per person come from the opt-in usage
events (communities/usage.py) and are shown only as a spread: how many people asked 1-5, 6-20, 21-50 or more
questions, never per named person, because the app promises "anonymous usage stats". Countries and time in
app come from Firebase Analytics (GA4) through the Analytics Data API, for people who opted in; it needs
SC_GA4_PROPERTY_ID and the console's service account added as a Viewer on that GA4 property.
Any group under analytics.SMALL people is folded into "Other" or shown as "fewer than 5".
"""

import logging
import os
import time
from datetime import datetime, timedelta, timezone

import httpx

from ..communities import backend
from .analytics import QUESTION_EVENTS, SMALL

log = logging.getLogger("dore.audience")
GA4_PROPERTY = os.environ.get("SC_GA4_PROPERTY_ID", "").strip()
BUCKETS = ((1, 5), (6, 20), (21, 50), (51, None))
_CACHE_SECONDS = 300
_cache: dict[tuple, tuple[float, dict]] = {}


def _fs():
    from firebase_admin import firestore
    return firestore


def accounts(days: int, now: datetime, list_users=None) -> dict:
    """Total accounts and sign-ups per UTC day over the last `days` days."""
    if list_users is None:
        from firebase_admin import auth
        app = backend.get().app

        def list_users():
            page = auth.list_users(app=app)
            while page:
                yield from page.users
                page = page.get_next_page()
    start = (now - timedelta(days=days - 1)).date()
    per_day = {(start + timedelta(days=i)).strftime("%Y%m%d"): 0 for i in range(days)}
    total = disabled = 0
    for u in list_users():
        total += 1
        disabled += bool(getattr(u, "disabled", False))
        ms = getattr(getattr(u, "user_metadata", None), "creation_timestamp", None)
        if ms:
            day = datetime.fromtimestamp(ms / 1000, timezone.utc).strftime("%Y%m%d")
            if day in per_day:
                per_day[day] += 1
    return {"total": total, "disabled": disabled, "new_in_range": sum(per_day.values()),
            "signups": [{"day": d, "count": n} for d, n in per_day.items()]}


def questions_per_person(days: int, now: datetime, db=None) -> dict:
    """The spread of questions asked per person (opted-in people), with no identities in the answer."""
    db = db or backend.get().db
    fs = _fs()
    first = (now - timedelta(days=days - 1)).strftime("%Y%m%d")
    counts: dict[str, int] = {}
    for snap in db.collection("usage").where(filter=fs.FieldFilter("day", ">=", first)).select(["uid", "name"]).stream():
        d = snap.to_dict() or {}
        if d.get("name") in QUESTION_EVENTS and d.get("uid"):
            counts[d["uid"]] = counts.get(d["uid"], 0) + 1
    values = sorted(counts.values())
    people = len(values)
    if people < SMALL:
        return {"people": -1 if people else 0, "buckets": [], "median": None, "average": None}
    buckets = []
    for lo, hi in BUCKETS:
        n = sum(1 for v in values if v >= lo and (hi is None or v <= hi))
        buckets.append({"label": f"{lo}-{hi}" if hi else f"{lo}+", "people": n if n == 0 or n >= SMALL else -1})
    mid = people // 2
    median = values[mid] if people % 2 else (values[mid - 1] + values[mid]) / 2
    return {"people": people, "buckets": buckets, "median": median, "average": round(sum(values) / people, 1)}


def _ga4_token() -> str:
    import google.auth
    from google.auth.transport.requests import Request
    creds, _ = google.auth.default(scopes=["https://www.googleapis.com/auth/analytics.readonly"])
    creds.refresh(Request())
    return creds.token


def _report(body: dict, post=None, token=None) -> dict:
    post = post or httpx.post
    r = post(f"https://analyticsdata.googleapis.com/v1beta/properties/{GA4_PROPERTY}:runReport",
             headers={"Authorization": f"Bearer {token or _ga4_token()}"}, json=body, timeout=15.0)
    if r.status_code >= 300:
        raise RuntimeError(f"GA4 {r.status_code}")
    return r.json()


def ga4(days: int, post=None, token=None) -> dict:
    """Countries (people) and time in app from Firebase Analytics. {"connected": False} until it is set up."""
    if not GA4_PROPERTY:
        return {"connected": False, "reason": "not_configured"}
    span = [{"startDate": f"{days}daysAgo", "endDate": "today"}]
    try:
        by_country = _report({"dateRanges": span, "dimensions": [{"name": "country"}],
                              "metrics": [{"name": "activeUsers"}],
                              "orderBys": [{"metric": {"metricName": "activeUsers"}, "desc": True}], "limit": 50},
                             post, token)
        totals = _report({"dateRanges": span, "metrics": [{"name": "activeUsers"}, {"name": "sessions"},
                                                          {"name": "userEngagementDuration"},
                                                          {"name": "averageSessionDuration"}]}, post, token)
    except Exception as e:  # noqa: BLE001 - not set up yet, no access, API off: the panel says so
        log.warning("ga4 report failed: %s", e)
        return {"connected": False, "reason": "no_access"}
    countries, other = [], 0
    for row in by_country.get("rows", []):
        name, users = row["dimensionValues"][0]["value"], int(row["metricValues"][0]["value"])
        if users >= SMALL and name not in ("(not set)", ""):
            countries.append({"country": name, "people": users})
        else:
            other += users
    if other:
        countries.append({"country": "Other", "people": other})
    vals = [m["value"] for m in (totals.get("rows") or [{"metricValues": [{"value": "0"}] * 4}])[0]["metricValues"]]
    people, sessions, engaged, avg_session = int(vals[0]), int(vals[1]), float(vals[2]), float(vals[3])
    return {"connected": True, "people": people, "sessions": sessions, "countries": countries,
            "minutes_per_person": round(engaged / people / 60, 1) if people else None,
            "minutes_per_session": round(avg_session / 60, 1) if sessions else None}


def audience(days: int, now: datetime | None = None) -> dict:
    key = (days, (now or datetime.now(timezone.utc)).strftime("%Y%m%d%H"))
    hit = _cache.get(key)
    if hit and time.monotonic() - hit[0] < _CACHE_SECONDS and now is None:
        return hit[1]
    now = now or datetime.now(timezone.utc)
    out = {"days": days, "accounts": accounts(days, now), "questions_per_person": questions_per_person(days, now),
           "ga4": ga4(days), "small": SMALL}
    _cache[key] = (time.monotonic(), out)
    return out
