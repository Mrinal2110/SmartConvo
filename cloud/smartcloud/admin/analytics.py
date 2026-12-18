"""Counts for the console's Overview page, and the nightly rollup that makes them cheap.

Sources (all written by communities/usage.py, only for people who turned "Share usage stats" on):
  usage/{auto}                   one document per event, deleted by TTL after 365 days
  usage_daily/{day}_{platform}   event counters per day and platform (no TTL: counts only)
  users/{uid}.usage.{platform}   first and last seen
The rollup reads one day's events once and keeps only counts in usage_rollup/{day}_{platform|all}: distinct
people, installs, people per event and people per app version. No uid or install id is copied there.

Breakdowns by app version or event never show a number of people under SMALL (shown as -1, "fewer than
SMALL"), so a small beta group can't be singled out. Event counts are not people and are shown as they are.
"""

import time
from datetime import datetime, timedelta, timezone

from ..communities import backend
from ..communities.usage import EVENTS, PLATFORMS

SMALL = 5
QUESTION_EVENTS = ("question_answered", "question_calculated", "question_clarification", "question_missing",
                   "question_unsupported", "question_conflicting")
COMMUNITY_EVENTS = ("community_open", "community_follow", "publication_open", "publication_publish",
                    "note_sent", "note_replied", "community_create")
_CACHE_SECONDS = 300
_cache: dict[tuple, tuple[float, dict]] = {}


def _fs():
    from firebase_admin import firestore
    return firestore


def _day(dt: datetime) -> str:
    return f"{dt:%Y%m%d}"


def _few(n: int) -> int:
    return n if n == 0 or n >= SMALL else -1


# ------------------------------------------------------------------ rollup

def rollup(day: str, db=None) -> dict:
    """Recount one UTC day (YYYYMMDD) from the raw events. Safe to run again: it overwrites that day."""
    db = db or backend.get().db
    fs = _fs()
    per: dict[str, dict] = {p: {"uids": set(), "installs": set(), "events": {}, "versions": {}} for p in PLATFORMS}
    every = {"uids": set(), "installs": set(), "events": {}, "versions": {}}
    n = 0
    for snap in db.collection("usage").where(filter=fs.FieldFilter("day", "==", day)).stream():
        d = snap.to_dict() or {}
        p, uid, name = d.get("platform"), d.get("uid"), d.get("name")
        if p not in per or not uid or name not in EVENTS:
            continue
        n += 1
        for bucket in (per[p], every):
            bucket["uids"].add(uid)
            bucket["installs"].add(d.get("install"))
            bucket["events"].setdefault(name, set()).add(uid)
        version = f"{p} {d.get('app_version') or 'unknown'}"
        per[p]["versions"].setdefault(version, set()).add(uid)
        every["versions"].setdefault(version, set()).add(uid)
    batch = db.batch()
    out = {}
    for key, b in list(per.items()) + [("all", every)]:
        doc = {"day": day, "platform": key, "people": len(b["uids"]), "installs": len(b["installs"]),
               "people_by_event": {k: len(v) for k, v in b["events"].items()},
               "people_by_version": {k: len(v) for k, v in b["versions"].items()},
               "computed_at": datetime.now(timezone.utc)}
        batch.set(db.collection("usage_rollup").document(f"{day}_{key}"), doc)
        out[key] = doc["people"]
    batch.commit()
    _cache.clear()
    return {"day": day, "events": n, "people": out}


# ------------------------------------------------------------------ overview

def _days(end: datetime, count: int) -> list[str]:
    return [_day(end - timedelta(days=i)) for i in range(count - 1, -1, -1)]


def _get_all(db, col: str, ids: list[str]) -> dict[str, dict]:
    refs = [db.collection(col).document(i) for i in ids]
    out = {}
    for i in range(0, len(refs), 300):
        for snap in db.get_all(refs[i:i + 300]):
            if snap.exists:
                out[snap.id] = snap.to_dict() or {}
    return out


def _opted_in(db, platform: str) -> int:
    fs = _fs()
    q = db.collection("users").where(filter=fs.FieldFilter(f"usage.{platform}.first_seen", ">=",
                                                           datetime(2020, 1, 1, tzinfo=timezone.utc)))
    try:
        res = q.count().get()
        return int(res[0][0].value)
    except Exception:
        return sum(1 for _ in q.select([]).limit(10000).stream())


def overview(days: int, platform: str, now: datetime | None = None, db=None) -> dict:
    key = (days, platform, _day(now or datetime.now(timezone.utc)))
    hit = _cache.get(key)
    if hit and time.monotonic() - hit[0] < _CACHE_SECONDS and now is None:
        return hit[1]
    db = db or backend.get().db
    now = now or datetime.now(timezone.utc)
    cur_days = _days(now, days)
    prev_days = _days(now - timedelta(days=days), days)
    platforms = PLATFORMS if platform == "all" else (platform,)
    daily = _get_all(db, "usage_daily", [f"{d}_{p}" for d in prev_days + cur_days for p in PLATFORMS])
    roll = _get_all(db, "usage_rollup", [f"{d}_{p}" for d in prev_days + cur_days for p in PLATFORMS + ("all",)])

    def events_on(day: str, plats) -> dict[str, int]:
        out: dict[str, int] = {}
        for p in plats:
            for k, v in daily.get(f"{day}_{p}", {}).items():
                if k in EVENTS and isinstance(v, int):
                    out[k] = out.get(k, 0) + v
        return out

    def active_on(day: str, p: str) -> int | None:
        r = roll.get(f"{day}_{p}")
        return r.get("people") if r else None

    rkey = platform  # "all" or one platform
    series = []
    for d in cur_days:
        ev = events_on(d, platforms)
        series.append({"day": d, "active": active_on(d, rkey), "events": sum(ev.values()),
                       **{f"by_{p}": active_on(d, p) for p in PLATFORMS}})

    def totals(day_list) -> dict[str, int]:
        out: dict[str, int] = {}
        for d in day_list:
            for k, v in events_on(d, platforms).items():
                out[k] = out.get(k, 0) + v
        return out

    def avg_active(day_list, p) -> float | None:
        vals = [v for v in (active_on(d, p) for d in day_list) if v is not None]
        return round(sum(vals) / len(vals), 1) if vals else None

    cur, prev = totals(cur_days), totals(prev_days)
    questions = sum(cur.get(k, 0) for k in QUESTION_EVENTS)
    found = cur.get("question_answered", 0) + cur.get("question_calculated", 0)
    sent, replied = cur.get("note_sent", 0), cur.get("note_replied", 0)
    latest = next((d for d in reversed(cur_days) if f"{d}_{rkey}" in roll), None)
    versions = []
    people_by_event = {}
    if latest:
        r = roll[f"{latest}_{rkey}"]
        versions = sorted(({"version": k, "people": _few(v)} for k, v in r.get("people_by_version", {}).items()),
                          key=lambda x: -x["people"] if x["people"] >= 0 else 0)
    for d in cur_days:  # people per event, summed over days ("people-days"), for the getting-started steps
        r = roll.get(f"{d}_{rkey}") or {}
        for k, v in r.get("people_by_event", {}).items():
            people_by_event[k] = people_by_event.get(k, 0) + v
    result = {
        "range": {"days": days, "from": cur_days[0], "to": cur_days[-1], "platform": platform},
        "headline": {
            "active_avg": avg_active(cur_days, rkey), "active_avg_prev": avg_active(prev_days, rkey),
            "events": sum(cur.values()), "events_prev": sum(prev.values()),
            "questions": questions, "questions_prev": sum(prev.get(k, 0) for k in QUESTION_EVENTS),
            "found_rate": round(found / questions, 3) if questions else None,
            "found_rate_prev": (round((prev.get("question_answered", 0) + prev.get("question_calculated", 0))
                                      / sum(prev.get(k, 0) for k in QUESTION_EVENTS), 3)
                                if sum(prev.get(k, 0) for k in QUESTION_EVENTS) else None),
            "opted_in": {p: _opted_in(db, p) for p in platforms},
        },
        "series": series,
        "events": sorted(({"name": k, "count": cur.get(k, 0), "prev": prev.get(k, 0)} for k in EVENTS
                          if cur.get(k, 0) or prev.get(k, 0)), key=lambda x: -x["count"]),
        "outcomes": [{"name": k, "count": cur.get(k, 0),
                      "share": round(cur.get(k, 0) / questions, 3) if questions else 0} for k in QUESTION_EVENTS],
        "platforms": [{"platform": p, "active_avg": avg_active(cur_days, p),
                       "events": sum(totals_for_platform(daily, cur_days, p).values())} for p in PLATFORMS],
        "community": {**{k: cur.get(k, 0) for k in COMMUNITY_EVENTS},
                      "reply_rate": round(replied / sent, 3) if sent else None},
        "getting_started": [{"name": k, "people_days": _few(people_by_event.get(k, 0))}
                            for k in ("beta_opt_in", "import_success", "reading_open", "question_answered")],
        "versions": versions,
        "versions_day": latest,
        "small": SMALL,
    }
    _cache[key] = (time.monotonic(), result)
    return result


def totals_for_platform(daily: dict, day_list: list[str], p: str) -> dict[str, int]:
    out: dict[str, int] = {}
    for d in day_list:
        for k, v in daily.get(f"{d}_{p}", {}).items():
            if k in EVENTS and isinstance(v, int):
                out[k] = out.get(k, 0) + v
    return out
