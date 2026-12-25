"""How full Google's free amounts are, and how fast the server answers.

The counts come from Google Cloud Monitoring, read with this service's own account. Until that account may read them
(roles/monitoring.viewer, see deploy/setup-gcp.sh) the answer says so. A count nobody has is null, never a guess: the
console then says that it isn't measured. How many files were posted and how many people came are counted here.
"""

import logging
import os
import time
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, Query

from ..communities import backend
from .auth import Staff, admin_only

router = APIRouter()
log = logging.getLogger("smartcloud.capacity")
SERVICE = os.environ.get("SC_APP_SERVICE", "folenzo-api")
KEEP_SECONDS = 300
_kept: dict = {}
READS = ("storage.objects.get", "storage.objects.list", "ReadObject", "GetObject", "GetObjectMetadata", "ListObjects")


class NotConnected(Exception):
    """This service's account may not read Google's counts yet."""


def _fs():
    from firebase_admin import firestore
    return firestore


def _z(t: datetime) -> str:
    return t.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


class Monitoring:
    """The one call used here: a metric between two times, in steps of [step] seconds."""

    def __init__(self):
        import google.auth
        from google.auth.transport.requests import AuthorizedSession
        creds, _ = google.auth.default(scopes=["https://www.googleapis.com/auth/monitoring.read"])
        self.http = AuthorizedSession(creds)

    def series(self, metric: str, start: datetime, end: datetime, step: int, align: str, reduce: str, by: tuple = (),
               only: str = "") -> list[dict]:
        r = self.http.get(f"https://monitoring.googleapis.com/v3/projects/{backend.PROJECT}/timeSeries", timeout=15, params={
            "filter": f'metric.type="{metric}"{only}', "interval.startTime": _z(start), "interval.endTime": _z(end),
            "aggregation.alignmentPeriod": f"{step}s", "aggregation.perSeriesAligner": align,
            "aggregation.crossSeriesReducer": reduce, "aggregation.groupByFields": list(by)})
        if r.status_code in (401, 403):
            raise NotConnected
        if r.status_code != 200:
            log.warning("no numbers for %s: %s", metric, r.status_code)
            return []
        return r.json().get("timeSeries", [])


def _points(rows: list[dict]) -> list[tuple[str, float]]:
    """(end of the step, value), oldest first."""
    out = [(p["interval"]["endTime"], float(next(iter(p["value"].values())))) for r in rows for p in r.get("points", [])]
    return sorted(out)


def _starts(now: datetime) -> tuple[datetime, datetime]:
    """Google counts its days and months in Pacific time."""
    here = now.astimezone(ZoneInfo("America/Los_Angeles"))
    day = here.replace(hour=0, minute=0, second=0, microsecond=0)
    return day, day.replace(day=1)


def _google(m, now: datetime) -> dict:
    day, month = _starts(now)
    run = f' AND resource.labels.service_name="{SERVICE}"'

    def total(metric: str, since: datetime, only: str = "") -> float | None:
        step = max(60, int((now - since).total_seconds()) // 60 * 60)
        got = _points(m.series(metric, now - timedelta(seconds=step), now, step, "ALIGN_DELTA", "REDUCE_SUM", only=only))
        return sum(v for _, v in got) if got else None

    def latest(metric: str) -> float | None:
        got = _points(m.series(metric, now - timedelta(days=3), now, 86400, "ALIGN_MEAN", "REDUCE_SUM"))
        return got[-1][1] if got else None

    step = max(60, int((now - month).total_seconds()) // 60 * 60)
    kinds = m.series("storage.googleapis.com/api/request_count", now - timedelta(seconds=step), now, step, "ALIGN_DELTA", "REDUCE_SUM", ("metric.labels.method",))
    gets = [sum(v for _, v in _points([r])) for r in kinds if r.get("metric", {}).get("labels", {}).get("method") in READS]
    puts = [sum(v for _, v in _points([r])) for r in kinds if r.get("metric", {}).get("labels", {}).get("method") in ("WriteObject", "storage.objects.insert")]
    return {
        "reads": total("firestore.googleapis.com/document/read_ops_count", day),
        "writes": total("firestore.googleapis.com/document/write_ops_count", day),
        "dbsize": latest("firestore.googleapis.com/storage/data_and_index_storage_bytes"),
        "down": total("storage.googleapis.com/network/sent_bytes_count", month),
        "store": latest("storage.googleapis.com/storage/total_bytes"),
        "dops": sum(gets) if gets else None, "uops": sum(puts) if puts else None,
        "cpu": total("run.googleapis.com/container/cpu/allocation_time", month),
        "req": total("run.googleapis.com/request_count", month, run)}


def _ours(db, now: datetime) -> dict:
    """What folenzo counts itself: posted files and how big they are, and different people who opened folenzo."""
    from firebase_admin import auth
    files = size = lately = 0
    for s in db.collection("publications").where(filter=_fs().FieldFilter("status", "in", ["ready", "hidden", "waiting", "private"])) \
            .select(["size", "files", "kind", "created_at"]).stream():
        d = s.to_dict() or {}
        if d.get("kind") != "file":
            continue
        each = [d.get("size") or 0, *((f.get("size") or 0) for f in d.get("files") or [])]
        files, size = files + len(each), size + sum(each)
        if d.get("created_at") and d["created_at"] > now - timedelta(days=30):
            lately += sum(each)
    month = _starts(now)[1].timestamp() * 1000
    people = accounts = 0
    for u in auth.list_users(app=backend.get().app).iterate_all():
        accounts += 1
        at = u.user_metadata
        # Google counts whoever signed in or had the sign-in renewed, which happens when the app is used.
        people += max(at.last_sign_in_timestamp or 0, at.last_refresh_timestamp or 0) >= month
    return {"files": files, "bytes": size, "bytes_30_days": lately, "people": people, "accounts": accounts}


def _keep(key, make):
    at, value = _kept.get(key, (0.0, None))
    if value is None or time.monotonic() - at > KEEP_SECONDS:
        value = make()
        _kept[key] = (time.monotonic(), value)
    return value


def _ask(make) -> dict | None:
    """[make] with Google's counts, or None when they can't be read."""
    from google.auth.exceptions import GoogleAuthError
    if backend.emulated():
        return None
    try:
        return make(Monitoring())
    except NotConnected:
        return None
    except (GoogleAuthError, OSError, ValueError) as e:
        log.warning("Google's counts can't be read: %s", type(e).__name__)
        return None


@router.get("/capacity")
def capacity(s: Staff = Depends(admin_only)) -> dict:
    """What is used of each free amount, null where nobody counts it. "connected": whether Google's counts can be read."""
    def make() -> dict:
        now = datetime.now(timezone.utc)
        day, month = _starts(now)
        used = _ask(lambda m: _google(m, now))
        return {"connected": used is not None, "google": used or {}, "ours": _ours(backend.get().db, now),
                "at": _z(now), "day_from": _z(day), "month_from": _z(month)}
    return _keep("capacity", make)


@router.get("/speed")
def speed(days: int = Query(default=7, ge=1, le=30), s: Staff = Depends(admin_only)) -> dict:
    """How long the server takes to answer the app, in milliseconds: usual (half of the calls) and slow (1 in 20 takes at
    least this long). A day is shown by hour, more by day. The wait on the phone itself isn't measured."""
    def make() -> dict:
        now = datetime.now(timezone.utc)
        step = 3600 if days == 1 else 86400
        run = f' AND resource.labels.service_name="{SERVICE}"'

        def ask(m) -> dict:
            wait = "run.googleapis.com/request_latencies"
            start, whole = now - timedelta(days=days), days * 86400

            def one(reduce: str) -> float | None:
                got = _points(m.series(wait, start, now, whole, "ALIGN_DELTA", reduce, only=run))
                return got[-1][1] if got else None
            usual = dict(_points(m.series(wait, start, now, step, "ALIGN_DELTA", "REDUCE_PERCENTILE_50", only=run)))
            slow = dict(_points(m.series(wait, start, now, step, "ALIGN_DELTA", "REDUCE_PERCENTILE_95", only=run)))
            calls = dict(_points(m.series("run.googleapis.com/request_count", start, now, step, "ALIGN_DELTA", "REDUCE_SUM", only=run)))
            return {"usual": one("REDUCE_PERCENTILE_50"), "slow": one("REDUCE_PERCENTILE_95"),
                    "steps": [{"at": t, "usual": usual.get(t), "slow": slow.get(t), "calls": round(calls.get(t, 0))}
                              for t in sorted({*usual, *calls})]}
        got = _ask(ask)
        return {"connected": got is not None, "days": days, **(got or {"usual": None, "slow": None, "steps": []})}
    return _keep(("speed", days), make)
