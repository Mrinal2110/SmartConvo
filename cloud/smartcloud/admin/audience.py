"""Who uses folenzo, for the console's Audience panel: accounts, questions per person, countries, time in app.

Accounts come from Firebase Auth (everyone who signed in). Questions per person come from the opt-in usage
events (communities/usage.py) and are shown only as a spread: how many people asked 1-5, 6-20, 21-50 or more
questions, never per named person, because the app promises "anonymous usage stats". Countries and time in
app come from Firebase Analytics, for people who opted in, read from its daily BigQuery export (Firebase >
Project settings > Integrations > BigQuery) with the console's own Google Cloud permissions (BigQuery Data
Viewer and Job User). SC_GA4_PROPERTY_ID switches to the Analytics Data API instead, which needs the service
account added on the GA4 property.
Any group under analytics.SMALL people is folded into "Other" or shown as "fewer than 5".
"""

import logging
import os
import time
from datetime import datetime, timedelta, timezone

import httpx

from ..communities import backend
from .analytics import QUESTION_EVENTS, SMALL

log = logging.getLogger("folenzo.audience")
GA4_PROPERTY = os.environ.get("SC_GA4_PROPERTY_ID", "").strip()
BQ_PROJECT = os.environ.get("SC_FIREBASE_PROJECT", "").strip()
BQ_DATASET = os.environ.get("SC_BQ_ANALYTICS_DATASET", "").strip()  # found by itself when empty: analytics_<id>
BQ = "https://bigquery.googleapis.com/bigquery/v2/projects"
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


def _ga4_token(scope: str = "https://www.googleapis.com/auth/analytics.readonly") -> str:
    import google.auth
    from google.auth.transport.requests import Request
    creds, _ = google.auth.default(scopes=[scope])
    creds.refresh(Request())
    return creds.token


def _report(body: dict, post=None, token=None) -> dict:
    post = post or httpx.post
    r = post(f"https://analyticsdata.googleapis.com/v1beta/properties/{GA4_PROPERTY}:runReport",
             headers={"Authorization": f"Bearer {token or _ga4_token()}"}, json=body, timeout=15.0)
    if r.status_code >= 300:
        raise RuntimeError(f"GA4 {r.status_code}")
    return r.json()


def _bq_rows(res: dict) -> list[list]:
    return [[c.get("v") for c in r["f"]] for r in res.get("rows", [])]


def bigquery(days: int, http=None, token=None) -> dict:
    """The same numbers from the Firebase Analytics export in BigQuery (one events_YYYYMMDD table a day)."""
    http = http or httpx
    if not BQ_PROJECT:
        return {"connected": False, "reason": "not_configured"}
    try:
        h = {"Authorization": f"Bearer {token or _ga4_token('https://www.googleapis.com/auth/bigquery.readonly')}"}
        dataset = BQ_DATASET
        if not dataset:
            r = http.get(f"{BQ}/{BQ_PROJECT}/datasets", headers=h, timeout=15.0)
            if r.status_code >= 300:
                raise RuntimeError(f"datasets {r.status_code}")
            names = sorted(d["datasetReference"]["datasetId"] for d in r.json().get("datasets", [])
                           if d["datasetReference"]["datasetId"].startswith("analytics_"))
            if not names:
                return {"connected": False, "reason": "no_export"}
            dataset = names[0]
        table = f"`{BQ_PROJECT}.{dataset}.events_*`"
        where = f"_TABLE_SUFFIX BETWEEN FORMAT_DATE('%Y%m%d', DATE_SUB(CURRENT_DATE(), INTERVAL {int(days)} DAY)) AND 'z'"
        sql = (f"WITH e AS (SELECT user_pseudo_id AS u, IFNULL(geo.country, '') AS country, "
               f"(SELECT value.int_value FROM UNNEST(event_params) WHERE key = 'ga_session_id') AS s, "
               f"IFNULL((SELECT value.int_value FROM UNNEST(event_params) WHERE key = 'engagement_time_msec'), 0) AS ms "
               f"FROM {table} WHERE {where}) "
               f"SELECT 'total' AS k, COUNT(DISTINCT u) AS people, COUNT(DISTINCT CONCAT(u, CAST(s AS STRING))) AS sessions, "
               f"SUM(ms) AS ms FROM e UNION ALL "
               f"SELECT country, COUNT(DISTINCT u), 0, 0 FROM e GROUP BY country")
        r = http.post(f"{BQ}/{BQ_PROJECT}/queries", headers=h, timeout=30.0,
                      json={"query": sql, "useLegacySql": False, "timeoutMs": 25000})
        if r.status_code >= 300:
            raise RuntimeError(f"query {r.status_code}")
        rows = _bq_rows(r.json())
    except Exception as e:  # noqa: BLE001 - no access or export not there yet: the panel says so
        log.warning("bigquery analytics failed: %s", e)
        return {"connected": False, "reason": "no_access"}
    total = next((x for x in rows if x[0] == "total"), ["total", "0", "0", "0"])
    people, sessions, ms = int(total[1] or 0), int(total[2] or 0), float(total[3] or 0)
    countries, other = [], 0
    for k, n, _, _ in sorted((x for x in rows if x[0] != "total"), key=lambda x: -int(x[1] or 0)):
        n = int(n or 0)
        if n >= SMALL and k not in ("", "(not set)"):
            countries.append({"country": k, "people": n})
        else:
            other += n
    if other:
        countries.append({"country": "Other", "people": other})
    return {"connected": True, "source": "bigquery", "people": people, "sessions": sessions, "countries": countries,
            "minutes_per_person": round(ms / people / 60000, 1) if people else None,
            "minutes_per_session": round(ms / sessions / 60000, 1) if sessions else None}


def ga4(days: int, post=None, token=None) -> dict:
    """Countries (people) and time in app from Firebase Analytics. {"connected": False} until it is set up."""
    if not GA4_PROPERTY:
        return bigquery(days)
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
