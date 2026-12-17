"""Console Audience panel: accounts, the questions-per-person spread and the Firebase Analytics report,
without Firebase (fakes for Auth, Firestore and the Analytics Data API)."""

from datetime import datetime, timedelta, timezone
from types import SimpleNamespace

from smartcloud.admin import audience

NOW = datetime(2026, 12, 17, 12, tzinfo=timezone.utc)


def _user(days_ago, disabled=False):
    ms = int((NOW - timedelta(days=days_ago)).timestamp() * 1000)
    return SimpleNamespace(disabled=disabled, user_metadata=SimpleNamespace(creation_timestamp=ms))


def test_accounts_counts_total_and_signups_per_day():
    users = [_user(0), _user(0), _user(3, disabled=True), _user(40)]
    out = audience.accounts(7, NOW, list_users=lambda: iter(users))
    assert out["total"] == 4 and out["disabled"] == 1 and out["new_in_range"] == 3
    days = {d["day"]: d["count"] for d in out["signups"]}
    assert len(days) == 7 and days["20261217"] == 2 and days["20261214"] == 1


class _Snap:
    def __init__(self, d):
        self._d = d

    def to_dict(self):
        return self._d


class _DB:
    def __init__(self, rows):
        self.rows = rows

    def collection(self, name):
        assert name == "usage"
        return self

    def where(self, filter=None):
        return self

    def select(self, fields):
        return self

    def stream(self):
        return (_Snap(r) for r in self.rows)


def test_questions_per_person_is_a_spread_with_no_ids(monkeypatch):
    monkeypatch.setattr(audience, "_fs", lambda: SimpleNamespace(FieldFilter=lambda *a: None))
    rows = []
    for i, n in enumerate([2, 3, 4, 10, 12, 30, 60]):
        rows += [{"uid": f"u{i}", "name": "question_answered"}] * n
    rows += [{"uid": "u0", "name": "reading_open"}] * 9  # not a question
    out = audience.questions_per_person(30, NOW, db=_DB(rows))
    assert out["people"] == 7 and out["median"] == 10 and out["average"] == round(121 / 7, 1)
    labels = {b["label"]: b["people"] for b in out["buckets"]}
    assert labels == {"1-5": -1, "6-20": -1, "21-50": -1, "51+": -1}  # each under 5 people: hidden
    assert "u0" not in str(out)


def test_questions_per_person_hides_a_tiny_group(monkeypatch):
    monkeypatch.setattr(audience, "_fs", lambda: SimpleNamespace(FieldFilter=lambda *a: None))
    out = audience.questions_per_person(30, NOW, db=_DB([{"uid": "a", "name": "question_missing"}]))
    assert out == {"people": -1, "buckets": [], "median": None, "average": None}


def test_ga4_not_configured(monkeypatch):
    monkeypatch.setattr(audience, "GA4_PROPERTY", "")
    monkeypatch.setattr(audience, "BQ_PROJECT", "")
    assert audience.ga4(30) == {"connected": False, "reason": "not_configured"}


class _Http:
    def __init__(self, datasets, rows=None, status=200):
        self.datasets, self.rows, self.status, self.sql = datasets, rows or [], status, None

    def get(self, url, headers, timeout):
        assert url.endswith("/projects/p1/datasets")
        return SimpleNamespace(status_code=self.status, json=lambda: {
            "datasets": [{"datasetReference": {"datasetId": d}} for d in self.datasets]})

    def post(self, url, headers, timeout, json):
        self.sql = json["query"]
        return SimpleNamespace(status_code=200, json=lambda: {
            "rows": [{"f": [{"v": str(c)} for c in r]} for r in self.rows]})


def test_bigquery_export(monkeypatch):
    monkeypatch.setattr(audience, "BQ_PROJECT", "p1")
    monkeypatch.setattr(audience, "BQ_DATASET", "")
    http = _Http(["other", "analytics_123"], rows=[["total", 49, 98, 29_400_000], ["India", 40, 0, 0],
                                                   ["United States", 6, 0, 0], ["Nepal", 3, 0, 0]])
    out = audience.bigquery(30, http=http, token="t")
    assert "`p1.analytics_123.events_*`" in http.sql
    assert out["connected"] and out["people"] == 49 and out["sessions"] == 98
    assert out["countries"] == [{"country": "India", "people": 40}, {"country": "United States", "people": 6},
                                {"country": "Other", "people": 3}]
    assert out["minutes_per_person"] == 10.0 and out["minutes_per_session"] == 5.0


def test_bigquery_without_export_or_access(monkeypatch):
    monkeypatch.setattr(audience, "BQ_PROJECT", "p1")
    monkeypatch.setattr(audience, "BQ_DATASET", "")
    assert audience.bigquery(30, http=_Http(["other"]), token="t") == {"connected": False, "reason": "no_export"}
    assert audience.bigquery(30, http=_Http([], status=403), token="t") == {"connected": False, "reason": "no_access"}


def test_ga4_report_folds_small_countries(monkeypatch):
    monkeypatch.setattr(audience, "GA4_PROPERTY", "123")
    calls = []

    def post(url, headers, json, timeout):
        calls.append(url)
        if "dimensions" in json:
            rows = [("India", 40), ("United States", 6), ("Nepal", 2), ("(not set)", 1)]
            body = {"rows": [{"dimensionValues": [{"value": c}], "metricValues": [{"value": str(n)}]} for c, n in rows]}
        else:
            body = {"rows": [{"metricValues": [{"value": "49"}, {"value": "98"}, {"value": "29400"}, {"value": "240"}]}]}
        return SimpleNamespace(status_code=200, json=lambda: body)

    out = audience.ga4(30, post=post, token="t")
    assert calls[0].endswith("/properties/123:runReport")
    assert out["connected"] and out["people"] == 49 and out["sessions"] == 98
    assert out["countries"] == [{"country": "India", "people": 40}, {"country": "United States", "people": 6},
                                {"country": "Other", "people": 3}]
    assert out["minutes_per_person"] == 10.0 and out["minutes_per_session"] == 4.0


def test_ga4_without_access_says_so(monkeypatch):
    monkeypatch.setattr(audience, "GA4_PROPERTY", "123")
    out = audience.ga4(30, post=lambda *a, **k: SimpleNamespace(status_code=403, json=lambda: {}), token="t")
    assert out == {"connected": False, "reason": "no_access"}
